package com.drdisagree.iconify.xposed.modules.extras.utils.misc

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.drdisagree.iconify.data.common.Const.SYSTEMUI_PACKAGE
import com.drdisagree.iconify.data.keys.XposedKey
import com.drdisagree.iconify.xposed.core.compose.ComposeToolkit
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.hook.hookMethodMatchPattern
import com.drdisagree.iconify.xposed.core.hook.proceedWithArgs
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getExtraFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.setExtraField
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ViewHelper.reAddView
import com.drdisagree.iconify.xposed.utils.XPrefs.Xprefs
import java.lang.ref.WeakReference
import java.lang.reflect.Method

object StatusBarComposeClock {

    private var installed = false
    private var clockRef: WeakReference<View>? = null
    private var hostRef: WeakReference<FrameLayout>? = null

    @Volatile
    private var stockVisibility = View.VISIBLE

    private val isNeeded: Boolean
        get() = Xprefs.getBoolean(XposedKey.STATUSBAR_CLOCK_CHIP) ||
                Xprefs.getBoolean(XposedKey.STATUSBAR_CLOCK_TEXT_SIZE_SWITCH) ||
                Xprefs.getBoolean(XposedKey.STATUSBAR_CLOCK_CLICKABLE) ||
                Xprefs.getBoolean(XposedKey.STATUSBAR_LINK_TO_CUSTOM_COLOR) ||
                isClockMoved

    private val isClockMoved: Boolean
        get() = Xprefs.getString(XposedKey.STATUSBAR_CLOCK_POSITION) != "0"

    private val isClockCentered: Boolean
        get() = Xprefs.getString(XposedKey.STATUSBAR_CLOCK_POSITION) == "1"

    var canMoveClock = true
        private set

    private val isHostActive: Boolean
        get() = hostRef?.get()?.isAttachedToWindow == true

    private val activeVisibility: Int
        get() = if (isClockMoved) stockVisibility else View.VISIBLE

    @SuppressLint("DiscouragedApi")
    fun install() {
        if (installed) return
        installed = true

        hookChipsMaxWidth()

        val clockComposableClass = findClass(CLOCK_KT_CLASS, suppressError = true) ?: return
        if (!ComposeViewHost.isAvailable) {
            canMoveClock = false
            return
        }

        findClass("$SYSTEMUI_PACKAGE.statusbar.phone.PhoneStatusBarView")
            .hookMethod("onFinishInflate")
            .runAfter { chain, _ ->
                val view = chain.thisObject as ViewGroup
                val id = view.resources.getIdentifier("clock", "id", SYSTEMUI_PACKAGE)
                view.findViewById<View>(id)?.let { clock ->
                    clockRef = WeakReference(clock)
                    guardClockState(clock)
                }
            }

        findClass(CLOCK_VISIBILITY_CLASS, suppressError = true)
            .hookMethod("invoke")
            .suppressError()
            .runAfter { _, result ->
                val visibility = result.getFieldSilently("visibility") as? Int
                    ?: return@runAfter
                if (visibility == stockVisibility) return@runAfter

                stockVisibility = visibility
                clockRef?.get()?.let { clock -> clock.post { applyClockState(clock) } }
            }

        clockComposableClass
            .hookMethodMatchPattern(CLOCK_METHOD_PATTERN)
            .suppressError()
            .intercept { chain ->
                if (!isNeeded || clockRef?.get() == null) return@intercept chain.proceed()

                val method = chain.executable as Method
                if (!method.isClockComposable()) return@intercept chain.proceed()
                if (!isCalledFromStatusBar()) return@intercept chain.proceed()

                val composer = chain.args.getOrNull(
                    ComposeToolkit.parameterIndex(method, ComposeToolkit.COMPOSER_CLASS)
                ) ?: return@intercept chain.proceed()
                val modifier = chain.args.getOrNull(
                    ComposeToolkit.parameterIndex(method, ComposeToolkit.MODIFIER_CLASS)
                )

                ComposeViewHost.emitInGroup(composer, GROUP_KEY, modifier) { createHost(it) }
                null
            }
    }

    private fun hookChipsMaxWidth() {
        findClass(STATUS_BAR_ROOT_CLASS, suppressError = true)
            .hookMethod("chipsMaxWidth")
            .suppressError()
            .intercept { chain ->
                if (!isClockMoved || !canMoveClock) return@intercept chain.proceed()

                chain.proceedWithArgs { args -> excludeClockFromStartSide(args) }
            }
    }

    private fun excludeClockFromStartSide(args: Array<Any?>) {
        val containerIndex = args.indexOfFirst { it is Rect }
        val clockIndex = args.indexOfLast { it is Rect }
        if (containerIndex == clockIndex) return

        val container = Rect(args[containerIndex] as Rect)
        val clock = args[clockIndex] as Rect
        val isRtl = args.any { it == true }

        if (isClockCentered && !clock.isEmpty) {
            if (!isRtl && clock.left > container.centerX()) {
                container.right = minOf(container.right, clock.left)
            } else if (isRtl && clock.right < container.centerX()) {
                container.left = maxOf(container.left, clock.right)
            }
        }

        val edge = if (isRtl) container.right else container.left
        args[containerIndex] = container
        args[clockIndex] = Rect(edge, container.top, edge, container.bottom)
    }

    private fun guardClockState(clock: View) {
        if (clock.getExtraFieldSilently(GUARD_FIELD) == true) return
        clock.setExtraField(GUARD_FIELD, true)

        ComposeViewHost.runBeforeEachDraw(clock) { applyClockState(clock) }
    }

    private fun applyClockState(clock: View) {
        if (!isNeeded) return

        if (isHostActive) {
            val visibility = activeVisibility
            if (clock.visibility != visibility) clock.visibility = visibility
            if (clock.alpha != 1f) clock.alpha = 1f
        } else if (clock.visibility != View.GONE) {
            clock.visibility = View.GONE
        }
    }

    private fun Method.isClockComposable(): Boolean =
        parameterTypes.any { it.name == ComposeToolkit.COMPOSER_CLASS } &&
                parameterTypes.any { it.name.endsWith(CLOCK_VIEW_MODEL_SUFFIX) }

    private fun isCalledFromStatusBar(): Boolean =
        Thread.currentThread().stackTrace.any { it.className.startsWith(STATUS_BAR_ROOT_CLASS) }

    private fun createHost(context: Context): View = FrameLayout(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        clipChildren = false
        clipToPadding = false

        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val host = v as FrameLayout
                hostRef = WeakReference(host)

                host.post {
                    if (hostRef?.get() !== host || !host.isAttachedToWindow) return@post
                    val clock = clockRef?.get() ?: return@post

                    if (!isClockMoved) host.reAddView(clock)
                    applyClockState(clock)
                    guardClockState(clock)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (hostRef?.get() === v) hostRef = null
            }
        })
    }

    private const val CLOCK_KT_CLASS = "$SYSTEMUI_PACKAGE.clock.ui.composable.ClockKt"
    private const val CLOCK_VISIBILITY_CLASS =
        $$"$$SYSTEMUI_PACKAGE.statusbar.pipeline.shared.ui.viewmodel.HomeStatusBarViewModelImpl$isClockVisible$1"
    private const val CLOCK_METHOD_PATTERN = "Clock(-.+)?"
    private const val CLOCK_VIEW_MODEL_SUFFIX = ".ClockViewModel"
    private const val STATUS_BAR_ROOT_CLASS =
        "$SYSTEMUI_PACKAGE.statusbar.pipeline.shared.ui.composable.StatusBarRootKt"
    private const val GROUP_KEY = 0x1C0B1C30
    private const val GUARD_FIELD = "iconifyComposeClockGuard"
}
