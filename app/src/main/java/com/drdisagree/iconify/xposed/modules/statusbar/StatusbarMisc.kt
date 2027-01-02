package com.drdisagree.iconify.xposed.modules.statusbar

import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.StateListAnimator
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.provider.AlarmClock
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnLayout
import com.drdisagree.iconify.data.common.Const.SYSTEMUI_PACKAGE
import com.drdisagree.iconify.data.common.Preferences.ICONIFY_SB_CENTER_CLOCK_CONTAINER_TAG
import com.drdisagree.iconify.data.common.XposedConst.STATUSBAR_BACKGROUND_FILE
import com.drdisagree.iconify.data.keys.XposedKey
import com.drdisagree.iconify.xposed.ModPack
import com.drdisagree.iconify.xposed.core.PackageParam
import com.drdisagree.iconify.xposed.core.compose.ComposeToolkit
import com.drdisagree.iconify.xposed.core.hook.hookConstructor
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.hook.hookMethodMatchPattern
import com.drdisagree.iconify.xposed.core.hook.intercept
import com.drdisagree.iconify.xposed.core.hook.proceedWithArgs
import com.drdisagree.iconify.xposed.core.hook.runAfter
import com.drdisagree.iconify.xposed.core.layout.hookLayout
import com.drdisagree.iconify.xposed.core.log.log
import com.drdisagree.iconify.xposed.core.reflect.callMethod
import com.drdisagree.iconify.xposed.core.reflect.callStaticMethod
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getExtraFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.getField
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.setExtraField
import com.drdisagree.iconify.xposed.core.reflect.setField
import com.drdisagree.iconify.xposed.core.resources.ResourceHookManager
import com.drdisagree.iconify.xposed.modules.extras.SettingsLibUtils
import com.drdisagree.iconify.xposed.modules.extras.callbacks.BootCallback
import com.drdisagree.iconify.xposed.modules.extras.callbacks.KeyguardShowingCallback
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.StatusBarClock.getCenterClockView
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.StatusBarClock.getLeftClockView
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.StatusBarClock.getRightClockView
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.StatusBarClock.setClockGravity
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.StatusBarComposeClock
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ViewHelper.reAddView
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ViewHelper.toPx
import com.drdisagree.iconify.xposed.modules.extras.views.AlphaOptimizedLinearLayout
import com.drdisagree.iconify.xposed.utils.XPrefs.Xprefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.ceil
import kotlin.math.sqrt

@SuppressLint("DiscouragedApi")
class StatusbarMisc(context: Context) : ModPack(context) {

    private var sbClockSizeSwitch = false
    private var sbClockSize = 14
    private var mClockView: TextView? = null
    private var mCenterClockView: TextView? = null
    private var mRightClockView: TextView? = null
    private var mLeftClockSize = 14
    private var mCenterClockSize = 14
    private var mRightClockSize = 14
    private var hideLockscreenCarrier = false
    private var hideLockscreenStatusbar = false
    private var clockPosition = 0
    private var show4GInsteadOfLTE = false
    private var notifIconsLimit = -1
    private var dualStatusbarEnabled = false
    private var linkToCustomColor = false
    private var statusbarColors = Color.WHITE to Color.BLACK
    private var darkIconDispatcherImplInstance: Any? = null

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            sbClockSizeSwitch = getBoolean(XposedKey.STATUSBAR_CLOCK_TEXT_SIZE_SWITCH)
            sbClockSize = getInt(XposedKey.STATUSBAR_CLOCK_TEXT_SIZE)
            hideLockscreenCarrier = getBoolean(XposedKey.HIDE_LOCKSCREEN_CARRIER)
            hideLockscreenStatusbar = getBoolean(XposedKey.HIDE_LOCKSCREEN_STATUSBAR)
            clockPosition = getString(XposedKey.STATUSBAR_CLOCK_POSITION).toInt()
            show4GInsteadOfLTE = getBoolean(XposedKey.SHOW_4G_INSTEAD_OF_LTE)
            notifIconsLimit = getInt(XposedKey.NOTIFICATION_ICONS_LIMIT)
            dualStatusbarEnabled = getBoolean(XposedKey.DUAL_STATUSBAR)
            mClockClickable = getBoolean(XposedKey.STATUSBAR_CLOCK_CLICKABLE)
            linkToCustomColor = getBoolean(XposedKey.STATUSBAR_LINK_TO_CUSTOM_COLOR)
        }

        when (key.firstOrNull()) {
            in setOf(
                XposedKey.STATUSBAR_CLOCK_TEXT_SIZE_SWITCH.name,
                XposedKey.STATUSBAR_CLOCK_TEXT_SIZE.name
            ) -> setClockSize()

            in setOf(
                XposedKey.HIDE_LOCKSCREEN_CARRIER.name,
                XposedKey.HIDE_LOCKSCREEN_STATUSBAR.name
            ) -> hideLockscreenCarrierOrStatusbar()

            XposedKey.STATUSBAR_LINK_TO_CUSTOM_COLOR.name,
            XposedKey.STATUSBAR_CUSTOM_COLOR_CHANGED.name -> {
                statusbarColors = getStatusbarColors(mContext)
                applyIconTint()
            }
        }
    }

    override fun handleLoadPackage(packageParam: PackageParam) {
        StatusBarComposeClock.install()
        hideLockscreenCarrierOrStatusbar()
        applyClockSize()
        setClockPosition()
        show4GInsteadOfLTE()
        notificationIconsLimit()
        clickableClockView()
        setStatusbarColor()
    }

    private fun hideLockscreenCarrierOrStatusbar() {

        hookLayout()
            .packageName(SYSTEMUI_PACKAGE)
            .resource("layout", "keyguard_status_bar")
            .suppressError()
            .run { liparam ->
                if (hideLockscreenCarrier) {
                    try {
                        liparam.view.findViewById<TextView>(
                            liparam.res.getIdentifier(
                                "keyguard_carrier_text",
                                "id",
                                mContext.packageName
                            )
                        ).apply {
                            layoutParams.height = 0
                            visibility = View.INVISIBLE
                            requestLayout()
                        }
                    } catch (_: Throwable) {
                    }
                }

                if (hideLockscreenStatusbar) {
                    try {
                        liparam.view.findViewById<LinearLayout>(
                            liparam.res.getIdentifier(
                                "status_icon_area",
                                "id",
                                mContext.packageName
                            )
                        ).apply {
                            layoutParams.height = 0
                            visibility = View.INVISIBLE
                            requestLayout()
                        }
                    } catch (_: Throwable) {
                    }

                    try {
                        liparam.view.findViewById<TextView>(
                            liparam.res.getIdentifier(
                                "keyguard_carrier_text",
                                "id",
                                mContext.packageName
                            )
                        ).apply {
                            layoutParams.height = 0
                            visibility = View.INVISIBLE
                            requestLayout()
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
    }

    private fun applyClockSize() {
        val textChangeListener = object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence,
                start: Int,
                count: Int,
                after: Int
            ) {
            }

            override fun onTextChanged(
                s: CharSequence,
                start: Int,
                before: Int,
                count: Int
            ) {
            }

            override fun afterTextChanged(s: Editable) {
                setClockSize()
            }
        }

        fun addClockTextListener() {
            mClockView?.addTextChangedListener(textChangeListener)
            mCenterClockView?.addTextChangedListener(textChangeListener)
            mRightClockView?.addTextChangedListener(textChangeListener)
        }

        fun removeClockTextListener() {
            mClockView?.removeTextChangedListener(textChangeListener)
            mCenterClockView?.removeTextChangedListener(textChangeListener)
            mRightClockView?.removeTextChangedListener(textChangeListener)
        }

        fun updateClockTextSize() {
            mLeftClockSize = mClockView?.textSize?.toInt() ?: 14
            mCenterClockSize = mCenterClockView?.textSize?.toInt() ?: 14
            mRightClockSize = mRightClockView?.textSize?.toInt() ?: 14

            setClockSize()
            addClockTextListener()
        }

        val collapsedStatusBarFragment = findClass(
            "$SYSTEMUI_PACKAGE.statusbar.phone.CollapsedStatusBarFragment",
            "$SYSTEMUI_PACKAGE.statusbar.phone.fragment.CollapsedStatusBarFragment",
            suppressError = true
        )

        collapsedStatusBarFragment
            .hookMethod("onViewCreated")
            .parameters(
                View::class.java,
                Bundle::class.java
            )
            .runAfter { chain, _ ->
                mClockView = getLeftClockView(mContext, chain.thisObject) as? TextView
                mCenterClockView = getCenterClockView(mContext, chain.thisObject) as? TextView
                mRightClockView = getRightClockView(mContext, chain.thisObject) as? TextView

                updateClockTextSize()
            }

        val phoneStatusBarViewControllerClass = findClass(
            "com.android.systemui.statusbar.phone.PhoneStatusBarViewController",
            suppressError = true
        )

        phoneStatusBarViewControllerClass
            .hookMethod("onViewAttached")
            .runAfter { chain, _ ->
                mClockView = chain.thisObject.getField("clock") as TextView
                mCenterClockView = chain.thisObject.getFieldSilently("clockCenter") as? TextView
                mRightClockView = chain.thisObject.getFieldSilently("clockRight") as? TextView

                updateClockTextSize()
            }

        phoneStatusBarViewControllerClass
            .hookMethod("onViewDetached")
            .runBefore { _ -> removeClockTextListener() }
    }

    @SuppressLint("RtlHardcoded")
    private fun setClockSize() {
        val leftClockSize = if (sbClockSizeSwitch) sbClockSize else mLeftClockSize
        val centerClockSize = if (sbClockSizeSwitch) sbClockSize else mCenterClockSize
        val rightClockSize = if (sbClockSizeSwitch) sbClockSize else mRightClockSize
        val unit = if (sbClockSizeSwitch) TypedValue.COMPLEX_UNIT_SP else TypedValue.COMPLEX_UNIT_PX

        mClockView?.let {
            it.setTextSize(unit, leftClockSize.toFloat())

            if (sbClockSizeSwitch) {
                setClockGravity(it, Gravity.LEFT or Gravity.CENTER)
            }
        }

        mCenterClockView?.let {
            it.setTextSize(unit, centerClockSize.toFloat())

            if (sbClockSizeSwitch) {
                setClockGravity(it, Gravity.CENTER)
            }
        }

        mRightClockView?.let {
            it.setTextSize(unit, rightClockSize.toFloat())

            if (sbClockSizeSwitch) {
                setClockGravity(it, Gravity.RIGHT or Gravity.CENTER)
            }
        }
    }

    private fun setClockPosition() {
        val phoneStatusBarViewClass =
            findClass("$SYSTEMUI_PACKAGE.statusbar.phone.PhoneStatusBarView")
        val shadeHeaderControllerClass =
            findClass("$SYSTEMUI_PACKAGE.shade.ShadeHeaderController")

        var phoneStatusBarViewParam: ViewGroup? = null

        fun ViewGroup?.moveStatusBarClock() {
            if (this == null) return

            val statusBarContents = findViewById<ViewGroup>(
                mContext.resources.getIdentifier(
                    "status_bar_contents",
                    "id",
                    mContext.packageName
                )
            )
            val statusBarClock = findViewById<View>(
                mContext.resources.getIdentifier(
                    "clock",
                    "id",
                    mContext.packageName
                )
            )
            val startPadding = mContext.resources.getDimensionPixelSize(
                mContext.resources.getIdentifier(
                    "status_bar_left_clock_starting_padding",
                    "dimen",
                    mContext.packageName
                )
            )
            val endPadding = mContext.resources.getDimensionPixelSize(
                mContext.resources.getIdentifier(
                    "status_bar_left_clock_end_padding",
                    "dimen",
                    mContext.packageName
                )
            )

            if (!dualStatusbarEnabled) {
                when (clockPosition) {
                    0 -> { // Left
                        // do nothing, clock is on the left by default
                    }

                    1 -> { // Center
                        val container =
                            findViewWithTag<LinearLayout>(ICONIFY_SB_CENTER_CLOCK_CONTAINER_TAG)
                                ?: AlphaOptimizedLinearLayout(mContext).apply {
                                    tag = ICONIFY_SB_CENTER_CLOCK_CONTAINER_TAG
                                    gravity = Gravity.CENTER
                                    orientation = LinearLayout.HORIZONTAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT,
                                        LinearLayout.LayoutParams.MATCH_PARENT
                                    )
                                    setPadding(
                                        0,
                                        mContext.resources.getDimensionPixelSize(
                                            mContext.resources.getIdentifier(
                                                "status_bar_padding_top",
                                                "dimen",
                                                mContext.packageName
                                            )
                                        ),
                                        0,
                                        0
                                    )
                                }
                        container.reAddView(statusBarClock)
                        reAddView(container)
                        statusBarClock?.setPaddingRelative(0, 0, 0, 0)
                        (statusBarClock?.layoutParams as? ViewGroup.MarginLayoutParams)
                            ?.setMargins(0, 0, 0, 0)
                        (statusBarClock?.layoutParams as? LinearLayout.LayoutParams)?.gravity =
                            Gravity.CENTER
                    }

                    2 -> { // Right
                        statusBarContents?.reAddView(statusBarClock)
                        statusBarClock?.setPaddingRelative(0, 0, 0, 0)
                        (statusBarClock?.layoutParams as? ViewGroup.MarginLayoutParams)
                            ?.setMargins(endPadding, 0, startPadding, 0)
                        (statusBarClock?.layoutParams as? LinearLayout.LayoutParams)?.gravity =
                            Gravity.CENTER_VERTICAL or Gravity.END
                    }
                }
            }
        }

        fun ViewGroup.keepStatusBarClockPosition() {
            if (getExtraFieldSilently(CLOCK_POSITION_GUARD_FIELD) == true) return
            setExtraField(CLOCK_POSITION_GUARD_FIELD, true)

            val clockId = mContext.resources.getIdentifier("clock", "id", mContext.packageName)
            val contentsId = mContext.resources.getIdentifier(
                "status_bar_contents",
                "id",
                mContext.packageName
            )
            var movePending = false
            var clockView: View? = null
            var expectedParent: View? = null
            var expectedPosition = -1

            val preDrawListener = ViewTreeObserver.OnPreDrawListener {
                if (dualStatusbarEnabled || clockPosition == 0 || movePending) {
                    return@OnPreDrawListener true
                }

                val clock = clockView ?: findViewById<View?>(clockId)
                    ?.also { clockView = it }
                    ?: return@OnPreDrawListener true

                if (expectedParent == null || expectedPosition != clockPosition) {
                    expectedPosition = clockPosition
                    expectedParent = if (clockPosition == 1) {
                        findViewWithTag(ICONIFY_SB_CENTER_CLOCK_CONTAINER_TAG)
                    } else {
                        findViewById(contentsId)
                    }
                }

                if (clock.parent !== expectedParent) {
                    movePending = true
                    expectedParent = null
                    post {
                        movePending = false
                        moveStatusBarClock()
                    }
                }
                true
            }

            addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.viewTreeObserver.addOnPreDrawListener(preDrawListener)
                }

                override fun onViewDetachedFromWindow(v: View) {
                    v.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                }
            })
            if (isAttachedToWindow) viewTreeObserver.addOnPreDrawListener(preDrawListener)
        }

        phoneStatusBarViewClass
            .hookMethod("onFinishInflate")
            .runAfter { chain, _ ->
                val bar = chain.thisObject as ViewGroup
                phoneStatusBarViewParam = bar
                applyStatusbarBackground(bar)

                phoneStatusBarViewParam.moveStatusBarClock()
                phoneStatusBarViewParam?.keepStatusBarClockPosition()
            }

        shadeHeaderControllerClass
            .hookMethod("updateQQSPaddings")
            .suppressError()
            .runAfter { _, _ -> phoneStatusBarViewParam.moveStatusBarClock() }
    }

    private fun applyStatusbarBackground(bar: ViewGroup) {
        if (!Xprefs.getBoolean(XposedKey.STATUSBAR_BACKGROUND_COPIED) ||
            Xprefs.getString(XposedKey.STATUSBAR_BACKGROUND_FILE_URI).isEmpty()
        ) return

        var background: StatusbarBackgroundDrawable? = null

        fun updateBackground() {
            val isKeyguardShowing = KeyguardShowingCallback.getInstance().isKeyguardShowing
            bar.background = if (isKeyguardShowing) null else background
            (background?.drawable as? AnimatedImageDrawable)?.apply {
                if (isKeyguardShowing) stop() else start()
            }
        }

        BootCallback.registerBootListener {
            bar.doOnLayout {
                val displayMetrics = bar.resources.displayMetrics
                val requiredWidth = maxOf(displayMetrics.widthPixels, displayMetrics.heightPixels)

                CoroutineScope(Dispatchers.Main).launch {
                    val drawable = withContext(Dispatchers.IO) {
                        decodeStatusbarBackground(requiredWidth)
                    } ?: return@launch

                    background = StatusbarBackgroundDrawable(drawable)
                    updateBackground()
                }
            }
        }

        KeyguardShowingCallback.getInstance().registerKeyguardShowingListener(
            object : KeyguardShowingCallback.KeyguardShowingListener {
                override fun onKeyguardShown() {
                    bar.post { updateBackground() }
                }

                override fun onKeyguardDismissed() {
                    bar.post { updateBackground() }
                }
            }
        )
    }

    private fun decodeStatusbarBackground(requiredWidth: Int): Drawable? = runCatching {
        val file = STATUSBAR_BACKGROUND_FILE
        if (!file.canRead()) return null
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val size = info.size
            val pixels = size.width.toDouble() * size.height
            val sampleSize = ceil(sqrt(pixels / MAX_DECODED_PIXELS)).toInt().coerceAtLeast(1)
            val width = minOf(size.width / sampleSize, requiredWidth).coerceAtLeast(1)
            val height = (size.height.toLong() * width / size.width).toInt().coerceAtLeast(1)
            val visibleHeight = minOf(height, width)
            val top = (height - visibleHeight) / 2
            decoder.setTargetSize(width, height)
            decoder.crop = Rect(0, top, width, top + visibleHeight)
        }.apply {
            if (this is AnimatedImageDrawable) repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
    }.getOrNull()

    private fun show4GInsteadOfLTE() {
        val mobileMappingsConfigClass =
            findClass($$"com.android.settingslib.mobile.MobileMappings$Config")

        mobileMappingsConfigClass
            .hookMethod("readConfig")
            .runAfter { _, result ->
                result.setField("show4gForLte", show4GInsteadOfLTE)
            }
    }

    private fun notificationIconsLimit() {
        ResourceHookManager
            .hookInteger()
            .forPackageName(SYSTEMUI_PACKAGE)
            .whenCondition { notifIconsLimit != -1 }
            .addResource("max_notif_static_icons") { notifIconsLimit }
            .addResource("max_notif_icons_on_lockscreen") { notifIconsLimit }
            .apply()
    }

    private fun clickableClockView() {
        val phoneStatusBarViewControllerClass = findClass(
            "com.android.systemui.statusbar.phone.PhoneStatusBarViewController",
            suppressError = true
        )

        phoneStatusBarViewControllerClass
            .hookMethod("onViewAttached")
            .runAfter { chain, _ ->
                mClockView = chain.thisObject.getField("clock") as TextView
                mCenterClockView = chain.thisObject.getFieldSilently("clockCenter") as? TextView
                mRightClockView = chain.thisObject.getFieldSilently("clockRight") as? TextView

                listOf(
                    mClockView,
                    mCenterClockView,
                    mRightClockView
                ).forEach { clockView ->
                    if (mClockClickable && clockView != null) {
                        // Add click animation for Clock Chip
                        setClockChipClickable(mContext, clockView, ClockChip.cornerRadii)

                        clockView.setOnClickListener {
                            try {
                                // First try to open the clock app via ACTION_SHOW_ALARMS
                                mContext.startActivity(
                                    Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            } catch (_: Throwable) {
                                try {
                                    // Fallback: Open the Google Clock app directly
                                    mContext.startActivity(
                                        Intent(Intent.ACTION_MAIN).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            component = ComponentName(
                                                "com.google.android.deskclock",
                                                "com.android.deskclock.DeskClock"
                                            )
                                        }
                                    )
                                } catch (_: Throwable) {
                                    try {
                                        // Second fallback: Try AOSP Clock app
                                        mContext.startActivity(
                                            Intent(Intent.ACTION_MAIN).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                component = ComponentName(
                                                    "com.android.deskclock",
                                                    "com.android.deskclock.DeskClock"
                                                )
                                            }
                                        )
                                    } catch (throwable: Throwable) {
                                        log(
                                            this@StatusbarMisc,
                                            "Could not open any clock app: $throwable"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }

    private fun setStatusbarColor() {
        val darkIconDispatcherImplClass =
            findClass("$SYSTEMUI_PACKAGE.statusbar.phone.DarkIconDispatcherImpl")

        fun updateStatusbarColor(dispatcher: Any?) {
            if (!linkToCustomColor) return

            val (statusbarColorLight, statusbarColorDark) = getStatusbarColors(mContext)

            dispatcher.apply {
                setField("mLightModeIconColorSingleTone", statusbarColorLight)
                setField("mDarkModeIconColorSingleTone", statusbarColorDark)
                setField("mLightModeContrastColor", statusbarColorLight)
                setField("mDarkModeContrastColor", statusbarColorDark)
            }
        }

        darkIconDispatcherImplClass
            .hookConstructor()
            .runAfter { chain, _ ->
                darkIconDispatcherImplInstance = chain.thisObject
                updateStatusbarColor(chain.thisObject)
                if (linkToCustomColor) applyIconTint()
            }

        darkIconDispatcherImplClass
            .hookMethod(
                "addDarkReceiver",
                "applyDark",
                "applyDarkIntensity",
                "applyIconTint"
            )
            .runBefore { chain ->
                darkIconDispatcherImplInstance = chain.thisObject
                updateStatusbarColor(chain.thisObject)
            }

        findClass(SYSTEM_STATUS_ICONS_KT_CLASS, suppressError = true)
            .hookMethodMatchPattern("SystemStatusIcons(-.*)?")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args -> args.tintSystemStatusIcons(chain.executable as Method) }
            }

        statusbarColors = getStatusbarColors(mContext)
        hookBatteryColors()
        applyIconTint()
    }

    private fun Array<Any?>.tintSystemStatusIcons(method: Method) {
        if (!linkToCustomColor) return

        val colorIndex = method.parameterTypes
            .indexOfFirst { it == Long::class.javaPrimitiveType }
        if (colorIndex == -1) return

        val isLightIcon = when (this[colorIndex] as? Long) {
            ComposeToolkit.colorOf(Color.WHITE) -> true
            ComposeToolkit.colorOf(Color.BLACK) -> false
            else -> return
        }

        val isStatusBar = Thread.currentThread().stackTrace.any {
            it.className in SYSTEM_STATUS_ICONS_CALLERS
        }
        if (!isStatusBar) return

        val (statusbarColorLight, statusbarColorDark) = statusbarColors
        this[colorIndex] = ComposeToolkit.colorOf(
            if (isLightIcon) statusbarColorLight else statusbarColorDark
        )
    }

    private fun applyIconTint() {
        if (darkIconDispatcherImplInstance == null) return

        val (statusbarColorLight, statusbarColorDark) = getStatusbarColors(mContext)

        val mDarkIntensity = darkIconDispatcherImplInstance.getField("mDarkIntensity") as Float
        val argbEvaluator = ArgbEvaluator::class.java.callStaticMethod("getInstance")

        val mIconTint = argbEvaluator.callMethod(
            "evaluate",
            mDarkIntensity,
            statusbarColorLight,
            statusbarColorDark
        ).callMethod("intValue")
        val mContrastTint = argbEvaluator.callMethod(
            "evaluate",
            mDarkIntensity,
            statusbarColorLight,
            statusbarColorDark
        ).callMethod("intValue")

        darkIconDispatcherImplInstance.apply {
            setField("mIconTint", mIconTint)
            setField("mContrastTint", mContrastTint)
            callMethod("applyIconTint")
        }
    }

    private fun hookBatteryColors() {
        val getterPattern = Regex(BATTERY_COLOR_GETTER_PATTERN)

        BATTERY_THEME_CLASSES
            .mapNotNull { findClass(it, suppressError = true) }
            .flatMap { it.declaredMethods.asList() }
            .filter { getterPattern.matches(it.name) && !Modifier.isAbstract(it.modifiers) }
            .forEach { getter ->
                getter.intercept { chain ->
                    var result = chain.proceed()
                    if (!linkToCustomColor) return@intercept result

                    val color = result as? Long ?: return@intercept result
                    val (statusbarColorLight, statusbarColorDark) = statusbarColors
                    val isLightTheme = getter.declaringClass.name.contains(LIGHT_THEME_MARKER)

                    result = ComposeToolkit.colorOf(
                        ColorUtils.setAlphaComponent(
                            if (isLightTheme) statusbarColorDark else statusbarColorLight,
                            (color ushr 56).toInt()
                        )
                    )

                    result
                }
            }
    }

    companion object {

        private const val MAX_DECODED_PIXELS = 4096 * 4096
        private const val CLOCK_POSITION_GUARD_FIELD = "iconifyClockPositionGuard"
        private const val SYSTEM_STATUS_ICONS_KT_CLASS =
            "$SYSTEMUI_PACKAGE.statusbar.systemstatusicons.ui.compose.SystemStatusIconsKt"
        private const val BATTERY_COLORS_CLASS =
            "$SYSTEMUI_PACKAGE.statusbar.pipeline.battery.shared.ui.BatteryColors"
        private val BATTERY_THEME_CLASSES = listOf(
            $$"$$BATTERY_COLORS_CLASS$LightTheme",
            $$"$$BATTERY_COLORS_CLASS$LightTheme$Default",
            $$"$$BATTERY_COLORS_CLASS$DarkTheme",
            $$"$$BATTERY_COLORS_CLASS$DarkTheme$Default"
        )
        private const val BATTERY_COLOR_GETTER_PATTERN =
            "get(Fill|BackgroundOnly|BackgroundWithGlyph)(-.*)?"
        private const val LIGHT_THEME_MARKER = $$"$LightTheme"
        private val SYSTEM_STATUS_ICONS_CALLERS = setOf(
            "$SYSTEMUI_PACKAGE.statusbar.pipeline.shared.ui.composable.StatusBarRootKt",
            "$SYSTEMUI_PACKAGE.keyguard.ui.composable.elements.StatusBarElementProviderKt"
        )

        private var mClockClickable = false

        fun setClockChipClickable(
            mContext: Context,
            clockView: View,
            cornerRadius: FloatArray
        ) {
            if (mClockClickable && clockView.background != null) {
                clockView.isClickable = true
                clockView.isFocusable = true

                // Add a ripple effect
                val rippleColor = ColorStateList.valueOf(
                    ColorUtils.setAlphaComponent(
                        Color.WHITE,
                        102 // 0.4f
                    )
                )

                val pixelCornerRadii = cornerRadius.map {
                    mContext.toPx(it.toInt()).toFloat()
                }.toFloatArray()
                val mask = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = pixelCornerRadii
                    setColor(Color.WHITE)
                }
                val rippleDrawable = RippleDrawable(
                    rippleColor,
                    clockView.background, mask
                )
                clockView.background = rippleDrawable

                // Add a StateListAnimator for scaling animation
                val stateListAnimator = StateListAnimator()

                // Animation for pressed state: Scale to 90%
                val pressedAnim = ObjectAnimator.ofPropertyValuesHolder(
                    clockView,
                    PropertyValuesHolder.ofFloat("scaleX", 0.9f),
                    PropertyValuesHolder.ofFloat("scaleY", 0.9f)
                ).apply {
                    duration = 100
                    interpolator = AccelerateDecelerateInterpolator()
                }

                // Animation for normal state: Scale back to 100%
                val defaultAnim = ObjectAnimator.ofPropertyValuesHolder(
                    clockView,
                    PropertyValuesHolder.ofFloat("scaleX", 1.0f),
                    PropertyValuesHolder.ofFloat("scaleY", 1.0f)
                ).apply {
                    duration = 200
                    interpolator = AccelerateDecelerateInterpolator()
                }

                // Add the animations to the StateListAnimator
                stateListAnimator.addState(
                    intArrayOf(android.R.attr.state_pressed),
                    pressedAnim
                )
                stateListAnimator.addState(
                    intArrayOf(android.R.attr.state_focused),
                    pressedAnim
                )
                stateListAnimator.addState(intArrayOf(), defaultAnim)

                clockView.stateListAnimator = stateListAnimator
            }
        }

        fun getStatusbarColors(context: Context): Pair<Int, Int> {
            val statusbarColorLight = SettingsLibUtils.getColorStateListDefaultColor(
                context,
                context.resources.getIdentifier(
                    "light_mode_icon_color_single_tone",
                    "color",
                    SYSTEMUI_PACKAGE
                )
            )
            val statusbarColorDark = SettingsLibUtils.getColorStateListDefaultColor(
                context,
                context.resources.getIdentifier(
                    "dark_mode_icon_color_single_tone",
                    "color",
                    SYSTEMUI_PACKAGE
                )
            )

            return Pair(statusbarColorLight, statusbarColorDark)
        }
    }
}

internal class StatusbarBackgroundDrawable(drawable: Drawable) : DrawableWrapper(drawable) {
    private val sourceWidth = drawable.intrinsicWidth
    private val sourceHeight = drawable.intrinsicHeight

    override fun getIntrinsicWidth() = -1

    override fun getIntrinsicHeight() = -1

    override fun onBoundsChange(bounds: Rect) {
        val scale = maxOf(
            bounds.width().toFloat() / sourceWidth,
            bounds.height().toFloat() / sourceHeight
        )
        val width = ceil(sourceWidth * scale).toInt()
        val height = ceil(sourceHeight * scale).toInt()
        val left = bounds.left + (bounds.width() - width) / 2
        val top = bounds.top + (bounds.height() - height) / 2
        drawable?.setBounds(left, top, left + width, top + height)
    }

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipRect(bounds)
        super.draw(canvas)
        canvas.restoreToCount(save)
    }
}
