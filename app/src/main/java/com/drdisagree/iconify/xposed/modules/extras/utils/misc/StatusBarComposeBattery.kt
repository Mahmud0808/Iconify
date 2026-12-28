package com.drdisagree.iconify.xposed.modules.extras.utils.misc

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.drdisagree.iconify.data.common.Const.SYSTEMUI_PACKAGE
import com.drdisagree.iconify.xposed.core.compose.ComposeToolkit
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.reflect.findClass
import java.lang.reflect.Constructor
import java.lang.reflect.Method

object StatusBarComposeBattery {

    private class Battery(val method: Method, val args: Array<Any?>) {
        private val composerIndex =
            ComposeToolkit.parameterIndex(method, ComposeToolkit.COMPOSER_CLASS)

        fun draw(composer: Any?) {
            val callArgs = args.copyOf()
            callArgs[composerIndex] = composer
            callArgs[composerIndex + 1] = 0
            method.invoke(null, *callArgs)
        }

        fun hasSameContent(other: Battery): Boolean =
            args.take(composerIndex) == other.args.take(composerIndex)
    }

    private var installed = false
    private var isDrawing = false
    private var battery: Battery? = null
    private var batteryView: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val viewConstructor: Constructor<*>? by lazy {
        try {
            ComposeToolkit.loadClass(COMPOSE_VIEW_CLASS)?.getConstructor(Context::class.java)
        } catch (_: Throwable) {
            null
        }
    }

    private val setContentMethod: Method? by lazy {
        ComposeToolkit.loadClass(COMPOSE_VIEW_CLASS)?.methods?.firstOrNull {
            it.name == "setContent" &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0].name == ComposeToolkit.FUNCTION2_CLASS
        }
    }

    private val isAvailable: Boolean
        get() = viewConstructor != null && setContentMethod != null

    fun install(isSeparated: () -> Boolean, onBatteryAvailable: () -> Unit) {
        if (installed) return
        installed = true
        if (!isAvailable) return

        findClass(UNIFIED_BATTERY_CLASS, suppressError = true)
            .hookMethod("UnifiedBattery")
            .suppressError()
            .intercept { chain ->
                if (isDrawing || !isSeparated() || !isCalledFromStatusBar()) {
                    return@intercept chain.proceed()
                }

                val method = chain.executable as Method
                val composer = chain.args.getOrNull(
                    ComposeToolkit.parameterIndex(method, ComposeToolkit.COMPOSER_CLASS)
                ) ?: return@intercept chain.proceed()

                val newBattery = Battery(method, chain.args.toTypedArray())
                if (battery?.hasSameContent(newBattery) != true) {
                    battery = newBattery
                    mainHandler.post {
                        batteryView?.let(::updateContent)
                        onBatteryAvailable()
                    }
                }

                ComposeToolkit.inGroup(composer, GROUP_KEY) {}
                null
            }
    }

    fun getView(context: Context): View? {
        if (battery == null) return null

        return batteryView ?: createView(context)?.also {
            it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            updateContent(it)
            batteryView = it
        }
    }

    private fun createView(context: Context): View? = try {
        viewConstructor?.newInstance(context) as? View
    } catch (_: Throwable) {
        null
    }

    fun setVisible(visible: Boolean) {
        batteryView?.let {
            it.post { it.visibility = if (visible) View.VISIBLE else View.GONE }
        }
    }

    fun releaseView() {
        batteryView = null
    }

    private fun updateContent(view: View) {
        val current = battery ?: return
        val content = ComposeToolkit.function2("IconifyStatusBarBattery") { composer, _ ->
            isDrawing = true
            try {
                current.draw(composer)
            } finally {
                isDrawing = false
            }
        } ?: return
        val lambda = ComposeToolkit.loadClass(ComposeToolkit.COMPOSABLE_LAMBDA_CLASS)
            ?.let { ComposeToolkit.fitSlot(it, content) }

        setContentMethod?.invoke(view, lambda ?: content)
    }

    private fun isCalledFromStatusBar(): Boolean =
        Thread.currentThread().stackTrace.any { it.className.startsWith(STATUS_BAR_ROOT_CLASS) }

    private const val COMPOSE_VIEW_CLASS = "androidx.compose.ui.platform.ComposeView"
    private const val STATUS_BAR_ROOT_CLASS =
        "$SYSTEMUI_PACKAGE.statusbar.pipeline.shared.ui.composable.StatusBarRootKt"
    private const val UNIFIED_BATTERY_CLASS =
        "$SYSTEMUI_PACKAGE.statusbar.pipeline.battery.ui.composable.UnifiedBatteryKt"
    private const val GROUP_KEY = 0x1C0BBA78
}
