package com.drdisagree.iconify.xposed.modules.quicksettings

import android.annotation.SuppressLint
import android.app.Dialog
import android.app.Notification
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.widget.doAfterTextChanged
import com.drdisagree.iconify.data.common.Const.FRAMEWORK_PACKAGE
import com.drdisagree.iconify.data.common.Const.SYSTEMUI_PACKAGE
import com.drdisagree.iconify.data.keys.XposedKey
import com.drdisagree.iconify.xposed.ModPack
import com.drdisagree.iconify.xposed.core.PackageParam
import com.drdisagree.iconify.xposed.core.compose.ComposeToolkit
import com.drdisagree.iconify.xposed.core.hook.hookConstructor
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.hook.hookMethodMatchPattern
import com.drdisagree.iconify.xposed.core.hook.proceedWithArgs
import com.drdisagree.iconify.xposed.core.log.log
import com.drdisagree.iconify.xposed.core.reflect.callMethod
import com.drdisagree.iconify.xposed.core.reflect.callMethodSilently
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getAnyField
import com.drdisagree.iconify.xposed.core.reflect.getExtraFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.getField
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.setExtraField
import com.drdisagree.iconify.xposed.core.reflect.setField
import com.drdisagree.iconify.xposed.core.reflect.setFieldSilently
import com.drdisagree.iconify.xposed.core.resources.ResourceHookManager
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ComposeViewHost
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.DisplayUtils.isLandscape
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ViewHelper.applyBlur
import com.drdisagree.iconify.xposed.modules.extras.utils.misc.ViewHelper.hideView
import com.drdisagree.iconify.xposed.utils.XPrefs.Xprefs
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap

@SuppressLint("DiscouragedApi")
class QuickSettings(context: Context) : ModPack(context) {

    private var fixNotificationColor = true
    private var fixNotificationFooterButtonsColor = true
    private var fixNotificationExpandButtonColor = true
    private var hideSilentText = false
    private var hideFooterButtons = false
    private var hideCaughtUpMessage = false
    private var qqsTopMarginPort = 100
    private var qsTopMarginPort = 100
    private var qqsTopMarginLand = 0
    private var qsTopMarginLand = 0
    private var customQsMarginsEnabled = false
    private var compactMediaPlayerEnabled = false
    private var blurMediaPlayerArtwork = false
    private var blurMediaPlayerArtworkRadius = 15f
    private var coloredNotificationView = false
    private var shadeHeaderDimensionsClass: Class<*>? = null
    private var defaultExpandedHeaderHeight: Float? = null
    private var expandedHeaderHeightWritable = true
    private var expandedHeaderDepth = 0
    private val paddedToOriginalHeaderModifier = WeakHashMap<Any, Any>()
    private var footerButtonRefs: List<WeakReference<View>> = emptyList()
    private var silentTextContainerRef: WeakReference<ViewGroup>? = null

    override fun updatePrefs(vararg key: String) {
        Xprefs.apply {
            customQsMarginsEnabled = getBoolean(XposedKey.CUSTOM_QS_MARGINS)
            qqsTopMarginPort = getInt(XposedKey.QQS_TOP_MARGIN_PORTRAIT)
            qsTopMarginPort = getInt(XposedKey.QS_TOP_MARGIN_PORTRAIT)
            qqsTopMarginLand = getInt(XposedKey.QQS_TOP_MARGIN_LANDSCAPE)
            qsTopMarginLand = getInt(XposedKey.QS_TOP_MARGIN_LANDSCAPE)
            fixNotificationColor = getBoolean(XposedKey.FIX_NOTIFICATION_COLOR)
            fixNotificationFooterButtonsColor =
                getBoolean(XposedKey.FIX_NOTIFICATION_FOOTER_BUTTON_COLOR)
            fixNotificationExpandButtonColor =
                getBoolean(XposedKey.FIX_NOTIFICATION_EXPAND_BUTTON_COLOR)
            hideSilentText = getBoolean(XposedKey.HIDE_QS_SILENT_TEXT)
            hideFooterButtons = getBoolean(XposedKey.HIDE_QS_FOOTER_BUTTONS)
            hideCaughtUpMessage = getBoolean(XposedKey.HIDE_NOTIFICATION_CAUGHT_UP)
            compactMediaPlayerEnabled = getBoolean(XposedKey.COMPACT_MEDIA_PLAYER)
            blurMediaPlayerArtwork = getBoolean(XposedKey.BLUR_MEDIA_PLAYER_ARTWORK)
            blurMediaPlayerArtworkRadius =
                getFloat(XposedKey.BLUR_MEDIA_PLAYER_ARTWORK_RADIUS) / 100f * 25f
            coloredNotificationView = getBoolean(XposedKey.COLORED_NOTIFICATION_VIEW)
        }

        applyExpandedHeaderHeight()
        applyQsElementVisibility()
    }

    override fun handleLoadPackage(packageParam: PackageParam) {
        setQsMargin()
        fixNotificationColor()
        manageQsElementVisibility()
        compactMediaPlayer()
        blurMediaPlayerArtwork()
    }

    private fun getQqsMargin() = if (mContext.isLandscape) qqsTopMarginLand else qqsTopMarginPort

    private fun getQsMargin() = if (mContext.isLandscape) qsTopMarginLand else qsTopMarginPort

    private val isAndroid17Qpr1OrLater: Boolean
        get() = Build.VERSION.SDK_INT >= 37 && (Build.VERSION.SDK_INT > 37 ||
                Build.getMinorSdkVersion(Build.VERSION.SDK_INT_FULL) >= 1)

    private fun setQsMargin() {
        ResourceHookManager
            .hookDimen()
            .whenCondition { customQsMarginsEnabled }
            .forPackageName(SYSTEMUI_PACKAGE)
            .addResource("large_screen_shade_header_height") { getQqsMargin() }
            .addResource("qs_panel_padding_top") {
                if (isAndroid17Qpr1OrLater) {
                    TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP,
                        getQsMargin().toFloat(),
                        mContext.resources.displayMetrics
                    )
                } else {
                    getQsMargin().toFloat()
                }
            }
            .apply()

        setSceneContainerQsMargin()
    }

    private fun setSceneContainerQsMargin() {
        shadeHeaderDimensionsClass = findClass(
            $$"$$SYSTEMUI_PACKAGE.shade.ui.composable.ShadeHeader$Dimensions",
            suppressError = true
        ) ?: return
        val shadeHeaderClass = findClass(
            "$SYSTEMUI_PACKAGE.shade.ui.composable.ShadeHeaderKt",
            suppressError = true
        ) ?: return
        val paddingMethod = ComposeToolkit.modifierFunction(
            "androidx.compose.foundation.layout.PaddingKt",
            "padding",
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType,
            Float::class.javaPrimitiveType
        )

        shadeHeaderClass
            .hookMethod("ExpandedShadeHeader")
            .suppressError()
            .intercept { chain ->
                expandedHeaderDepth++
                applyExpandedHeaderHeight()

                try {
                    chain.proceed()
                } finally {
                    expandedHeaderDepth--
                }
            }

        findClass("androidx.compose.foundation.layout.SizeKt", suppressError = true)
            .hookMethodMatchPattern("defaultMinSize-.*\\\$default")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args ->
                    if (expandedHeaderDepth <= 0 || !customQsMarginsEnabled) return@proceedWithArgs
                    val defaultHeight = defaultExpandedHeaderHeight ?: return@proceedWithArgs
                    if (args.getOrNull(2) as? Float != defaultHeight) return@proceedWithArgs

                    args[2] = getQsMargin().toFloat()
                }
            }

        if (paddingMethod == null) return

        shadeHeaderClass
            .hookMethod("CollapsedShadeHeader")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args ->
                    val index = (chain.executable as Method).parameterTypes.indexOfFirst {
                        it.name == COMPOSE_MODIFIER_CLASS
                    }
                    if (index == -1) return@proceedWithArgs

                    val modifier = args[index] ?: return@proceedWithArgs
                    val original = paddedToOriginalHeaderModifier[modifier] ?: modifier
                    args[index] = original

                    if (!customQsMarginsEnabled) return@proceedWithArgs

                    val statusBarHeightPx = args
                        .firstOrNull { it?.javaClass?.simpleName == "ShadeHeaderViewModel" }
                        .getFieldSilently($$"statusBarHeightPx$delegate")
                        .callMethodSilently("getValue") as? Number ?: return@proceedWithArgs
                    val density = mContext.resources.displayMetrics.density
                    val extraDp = getQqsMargin() - statusBarHeightPx.toFloat() / density
                    if (extraDp <= 0f) return@proceedWithArgs

                    val padded = try {
                        paddingMethod.invoke(null, original, 0f, 0f, 0f, extraDp)
                    } catch (_: Throwable) {
                        null
                    } ?: return@proceedWithArgs

                    paddedToOriginalHeaderModifier[padded] = original
                    args[index] = padded
                }
            }
    }

    private fun applyExpandedHeaderHeight() {
        val dimensionsClass = shadeHeaderDimensionsClass ?: return

        try {
            val field = dimensionsClass.getDeclaredField(EXPANDED_HEADER_HEIGHT).apply {
                isAccessible = true
            }
            val defaultHeight = defaultExpandedHeaderHeight
                ?: field.getFloat(null).also { defaultExpandedHeaderHeight = it }
            if (!expandedHeaderHeightWritable) return

            val height = if (customQsMarginsEnabled) getQsMargin().toFloat() else defaultHeight
            if (field.getFloat(null) != height) field.setFloat(null, height)
        } catch (_: Throwable) {
            expandedHeaderHeightWritable = false
        }
    }

    private fun fixNotificationColor() {
        val activatableNotificationViewClass =
            findClass("$SYSTEMUI_PACKAGE.statusbar.notification.row.ActivatableNotificationView")
        val notificationBackgroundViewClass =
            findClass("$SYSTEMUI_PACKAGE.statusbar.notification.row.NotificationBackgroundView")
        val footerViewClass = findClass(
            "$SYSTEMUI_PACKAGE.statusbar.notification.footer.ui.view.FooterView",
            "$SYSTEMUI_PACKAGE.statusbar.notification.row.FooterView"
        )
        val notificationBuilderClass = findClass($$"android.app.Notification$Builder")

        activatableNotificationViewClass
            .hookMethod("setBackgroundTintColor", "updateBackgroundTint")
            .runBefore { chain ->
                if (!fixNotificationColor) return@runBefore

                val notificationBackgroundView = chain.thisObject.getFieldSilently(
                    "mBackgroundNormal"
                ) as? View

                if (chain.args.size > 0 && chain.args[0] is Int) {
                    chain.thisObject.setFieldSilently("mCurrentBackgroundTint", chain.args[0])
                }

                notificationBackgroundView?.setFieldSilently("mTintColor", 0)
            }
            .runAfter { chain, _ ->
                if (!fixNotificationColor) return@runAfter

                val notificationBackgroundView = chain.thisObject.getFieldSilently(
                    "mBackgroundNormal"
                ) as? View

                notificationBackgroundView?.callMethodSilently("setColorFilter", 0)

                try {
                    (notificationBackgroundView.getFieldSilently("mBackground") as? Drawable)
                        ?.colorFilter = null
                } catch (_: Throwable) {
                }

                notificationBackgroundView?.setFieldSilently("mTintColor", 0)

                Handler(Looper.getMainLooper()).post {
                    notificationBackgroundView?.invalidate()
                }
            }

        activatableNotificationViewClass
            .hookMethod("calculateBgColor")
            .intercept { chain ->
                if (!fixNotificationColor) return@intercept chain.proceed()

                try {
                    chain.thisObject.getField("mCurrentBackgroundTint")
                } catch (_: Throwable) {
                    chain.proceed()
                }
            }

        notificationBackgroundViewClass
            .hookMethodMatchPattern("setCustomBackground.*")
            .runBefore { chain ->
                if (!fixNotificationColor) return@runBefore

                chain.thisObject.setField("mTintColor", 0)
            }

        notificationBackgroundViewClass
            .hookMethod("onDraw")
            .runBefore { chain ->
                if (!fixNotificationColor) return@runBefore

                val background = chain.thisObject.getFieldSilently("mBackground")
                        as? LayerDrawable ?: return@runBefore
                if (background.numberOfLayers <= STOCK_NOTIFICATION_BACKGROUND_LAYERS) return@runBefore

                background.tintedLayers().forEach { layer ->
                    if (layer.color?.defaultColor != Color.TRANSPARENT) {
                        layer.setColor(Color.TRANSPARENT)
                    }
                }
            }

        notificationBackgroundViewClass
            .hookMethod("setTint")
            .suppressError()
            .intercept { chain ->
                if (!fixNotificationColor) return@intercept chain.proceed()

                val background = chain.thisObject.getFieldSilently("mBackground")
                        as? LayerDrawable ?: return@intercept chain.proceed()

                val savedColors = background.tintedLayers().map { layer ->
                    Triple(layer, layer.color, layer.colors)
                }

                try {
                    chain.proceed()
                } finally {
                    savedColors.forEach { (layer, color, colors) ->
                        when {
                            color != null -> layer.color = color
                            colors != null -> layer.colors = colors
                        }
                    }
                }
            }

        footerViewClass
            .hookMethodMatchPattern("updateColors.*")
            .runAfter { chain, _ ->
                if (!fixNotificationFooterButtonsColor) return@runAfter

                val mClearAllButton = chain.thisObject.getField("mClearAllButton") as Button
                val mHistoryButton = chain.thisObject.getField("mHistoryButton") as Button
                val mSettingsButton = chain.thisObject.getField("mSettingsButton") as Button

                listOf(mClearAllButton, mHistoryButton, mSettingsButton).forEach { button ->
                    button.background?.mutate()?.let {
                        it.colorFilter = null
                        it.setTintList(null)
                        it.setTintMode(null)
                        it.alpha = 255
                    }
                    button.backgroundTintList = null
                    button.backgroundTintMode = null
                }

                Handler(Looper.getMainLooper()).post {
                    mClearAllButton.invalidate()
                    mHistoryButton.invalidate()
                    mSettingsButton.invalidate()
                }
            }

        notificationBuilderClass
            .hookConstructor()
            .parameters(
                Context::class.java,
                Notification::class.java
            )
            .runAfter { chain, _ ->
                if (!fixNotificationExpandButtonColor || coloredNotificationView) return@runAfter

                val builder = chain.thisObject as Notification.Builder

                val mParams = builder.getField("mParams")
                builder.callMethod("getColors", mParams)

                val mColors = builder.getField("mColors")
                val mPrimaryTextColor = mColors.getAnyField(
                    "mPrimaryTextColor",
                    "mTextColor"
                ) as Int
                val mBackgroundColor = mColors.getField("mBackgroundColor") as Int

                mColors.setField(
                    "mProtectionColor",
                    ColorUtils.blendARGB(mPrimaryTextColor, mBackgroundColor, 0.9f)
                )
            }

        val actionsDialogLiteClass = findClass(
            $$"$$SYSTEMUI_PACKAGE.globalactions.GlobalActionsDialogLite$ActionsDialogLite",
            suppressError = true
        )
        val actionsDialogLiteDelegateClass = findClass(
            $$"$$SYSTEMUI_PACKAGE.globalactions.GlobalActionsDialogLite$ActionsDialogLiteDelegate",
            suppressError = true
        )
        val singlePressActionClass =
            findClass($$"$$SYSTEMUI_PACKAGE.globalactions.GlobalActionsDialogLite$SinglePressAction")

        fun Dialog.clearActionListTint() {
            if (!fixNotificationColor) return

            findViewById<View>(
                mContext.resources.getIdentifier(
                    "list",
                    "id",
                    FRAMEWORK_PACKAGE
                )
            )?.backgroundTintList = null
        }

        actionsDialogLiteClass
            .hookMethod("onCreate")
            .parameters(Bundle::class.java)
            .runAfter { chain, _ -> (chain.thisObject as Dialog).clearActionListTint() }

        actionsDialogLiteDelegateClass
            .hookMethod("onCreate")
            .parameters(Dialog::class.java, Bundle::class.java)
            .runAfter { chain, _ -> (chain.args[0] as? Dialog)?.clearActionListTint() }

        if (actionsDialogLiteClass == null && actionsDialogLiteDelegateClass == null) {
            log(this@QuickSettings, "Power menu dialog class not found")
        }

        singlePressActionClass
            .hookMethod("create")
            .runAfter { chain, _ ->
                if (!fixNotificationColor) return@runAfter

                val mIconView = chain.thisObject.getField("mIconView") as View
                mIconView.backgroundTintList = null
            }
    }

    private fun applyQsElementVisibility() {
        val footerButtons = footerButtonRefs.mapNotNull { it.get() }
        val silentTextContainer = silentTextContainerRef?.get()
        if (footerButtons.isEmpty() && silentTextContainer == null) return

        Handler(Looper.getMainLooper()).post {
            if (hideFooterButtons) footerButtons.forEach { it.hideView() }
            if (hideSilentText) silentTextContainer.hideView()
        }
    }

    private fun manageQsElementVisibility() {
        val footerViewClass = findClass(
            "$SYSTEMUI_PACKAGE.statusbar.notification.footer.ui.view.FooterView",
            "$SYSTEMUI_PACKAGE.statusbar.notification.row.FooterView"
        )

        footerViewClass
            .hookMethod("onFinishInflate")
            .runAfter { chain, _ ->
                val view = chain.thisObject as View

                val footerButtons = listOf(
                    "dismiss_text",
                    "settings_button",
                    "history_button",
                    "manage_text"
                ).mapNotNull {
                    val id = mContext.resources.getIdentifier(it, "id", SYSTEMUI_PACKAGE)
                    if (id == 0) null else view.findViewById<View?>(id)
                }

                if (footerButtons.isNotEmpty()) {
                    footerButtonRefs = footerButtons.map { WeakReference(it) }
                    if (hideFooterButtons) footerButtons.forEach { it.hideView() }
                } else {
                    log(this, "Footer buttons not found")
                }
            }

        val sectionHeaderViewClass =
            findClass("$SYSTEMUI_PACKAGE.statusbar.notification.stack.SectionHeaderView")

        sectionHeaderViewClass
            .hookMethod("onFinishInflate")
            .runAfter { chain, _ ->
                val mSilentTextContainer = chain.thisObject as ViewGroup
                silentTextContainerRef = WeakReference(mSilentTextContainer)

                if (hideSilentText) mSilentTextContainer.hideView()
            }

        hideCaughtUpMessage()
    }

    @SuppressLint("DiscouragedApi")
    private fun hideCaughtUpMessage() {
        val caughtUpText by lazy {
            runCatching {
                mContext.getString(
                    mContext.resources.getIdentifier(
                        "caught_up_shade_text",
                        "string",
                        SYSTEMUI_PACKAGE
                    )
                )
            }.getOrNull()
        }

        findClass(
            "$SYSTEMUI_PACKAGE.notifications.stack.emptyshade.ui.composable.EmptyShadeContentImplKt",
            suppressError = true
        )
            .hookMethod("EmptyShadeContent")
            .suppressError()
            .intercept { chain ->
                if (!hideCaughtUpMessage) return@intercept chain.proceed()

                val text = chain.args.getOrNull(0) as? String ?: return@intercept chain.proceed()
                if (text == caughtUpText) ComposeViewHost.proceedHidingModifier(chain) else chain.proceed()
            }

        findClass(
            "$SYSTEMUI_PACKAGE.statusbar.notification.emptyshade.ui.view.EmptyShadeIconView",
            suppressError = true
        )
            .hookMethod("onFinishInflate")
            .suppressError()
            .runAfter { chain, _ ->
                val textView = chain.thisObject.getFieldSilently("textView") as? TextView
                    ?: return@runAfter
                val iconView = chain.thisObject.getFieldSilently("iconView") as? View

                fun updateVisibility() {
                    val hide = hideCaughtUpMessage && textView.text?.toString() == caughtUpText
                    val alpha = if (hide) 0f else 1f

                    if (textView.alpha != alpha) textView.alpha = alpha
                    if (iconView != null && iconView.alpha != alpha) iconView.alpha = alpha
                }

                textView.doAfterTextChanged { updateVisibility() }
                updateVisibility()
            }
    }

    private fun compactMediaPlayer() {
        val mediaViewControllerClass =
            findClass(
                "$SYSTEMUI_PACKAGE.media.controls.ui.controller.MediaViewController",
                "$SYSTEMUI_PACKAGE.media.controls.ui.MediaViewController"
            )

        mediaViewControllerClass
            .hookMethod("obtainViewState")
            .runBefore { chain ->
                if (!compactMediaPlayerEnabled) return@runBefore

                val mediaHostState = chain.args[0] ?: return@runBefore

                val mediaHostStateClass = mediaHostState.javaClass

                if (mediaHostStateClass.getExtraFieldSilently("hooked") == true) return@runBefore

                mediaHostStateClass.setExtraField("hooked", true)

                // For a14 and above
                mediaHostStateClass
                    .hookMethod("getExpansion")
                    .suppressError()
                    .intercept { mediaChain ->
                        if (compactMediaPlayerEnabled) 0f else mediaChain.proceed()
                    }

                // For some a13 and below ROMs
                mediaHostStateClass
                    .hookConstructor()
                    .runAfter { chain, _ ->
                        if (!compactMediaPlayerEnabled) return@runAfter

                        chain.thisObject.setFieldSilently("expansion", 0f)
                    }
            }

        val mediaPresentationStyleClass = findClass(
            "$SYSTEMUI_PACKAGE.media.remedia.ui.compose.MediaPresentationStyle",
            suppressError = true
        ) ?: return
        val compressedStyle = mediaPresentationStyleClass.enumConstants
            ?.firstOrNull { (it as Enum<*>).name == "Compressed" } ?: return

        val collapsedExpansion = ComposeToolkit.function0("IconifyCompactMediaExpansion") { 0f }

        fun Array<Any?>.pinMediaExpansion(parameterTypes: Array<Class<*>>) {
            val locationIndex = parameterTypes.indexOfFirst { it.name == MEDIA_LOCATION_CLASS }
            if (locationIndex == -1) return

            val expansionIndex = locationIndex + 1
            if (parameterTypes.getOrNull(expansionIndex)?.name != ComposeToolkit.FUNCTION0_CLASS) return
            if (this[expansionIndex] == null) return

            collapsedExpansion?.let { this[expansionIndex] = it }
        }

        findClass("$SYSTEMUI_PACKAGE.media.remedia.ui.compose.MediaKt", suppressError = true)
            .hookMethod("Media")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args ->
                    if (!compactMediaPlayerEnabled) return@proceedWithArgs

                    args.forEachIndexed { index, arg ->
                        if (arg is Enum<*> && arg.javaClass == mediaPresentationStyleClass && arg.name == "Default") {
                            args[index] = compressedStyle
                        }
                    }
                    args.pinMediaExpansion((chain.executable as Method).parameterTypes)
                }
            }

        findClass("$SYSTEMUI_PACKAGE.qs.composefragment.QSFragmentComposeKt", suppressError = true)
            .hookMethod("MediaObject")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args ->
                    if (!compactMediaPlayerEnabled) return@proceedWithArgs

                    args.pinMediaExpansion((chain.executable as Method).parameterTypes)
                }
            }
    }

    private fun blurComposeMediaArtwork() {
        val loadedIconClass = findClass(
            $$"$$SYSTEMUI_PACKAGE.common.shared.model.Icon$Loaded",
            suppressError = true
        ) ?: return
        val loadedIconConstructor = loadedIconClass.declaredConstructors
            .firstOrNull { it.parameterTypes.size == 4 && it.parameterTypes[3] == String::class.java }
            ?.apply { isAccessible = true } ?: return
        val blurredIcons = WeakHashMap<Drawable, Pair<Float, Any>>()

        findClass("$SYSTEMUI_PACKAGE.media.remedia.ui.compose.MediaKt", suppressError = true)
            .hookMethod("CardBackground")
            .suppressError()
            .intercept { chain ->
                chain.proceedWithArgs { args ->
                    if (!blurMediaPlayerArtwork) return@proceedWithArgs

                    val icon = args.getOrNull(0) ?: return@proceedWithArgs
                    if (!loadedIconClass.isInstance(icon)) return@proceedWithArgs
                    val drawable = icon.getFieldSilently("drawable") as? Drawable ?: return@proceedWithArgs

                    val cached = blurredIcons[drawable]
                    args[0] = if (cached != null && cached.first == blurMediaPlayerArtworkRadius) {
                        cached.second
                    } else {
                        val blurredIcon = runCatching {
                            loadedIconConstructor.newInstance(
                                drawable.applyBlur(mContext, blurMediaPlayerArtworkRadius),
                                icon.getFieldSilently("contentDescription"),
                                icon.getFieldSilently("resId"),
                                icon.getFieldSilently("packageName")
                            )
                        }.getOrNull() ?: return@proceedWithArgs

                        blurredIcons[drawable] = blurMediaPlayerArtworkRadius to blurredIcon
                        blurredIcon
                    }
                }
            }
    }

    private fun blurMediaPlayerArtwork() {
        blurComposeMediaArtwork()

        val mediaControlPanelClass = findClass(
            "$SYSTEMUI_PACKAGE.media.controls.ui.controller.MediaControlPanel",
            "$SYSTEMUI_PACKAGE.media.controls.ui.MediaControlPanel",
            "$SYSTEMUI_PACKAGE.media.MediaControlPanel"
        )

        try {
            mediaControlPanelClass
                .hookMethod("getScaledBackground", "scaleDrawable")
                .throwError()
                .intercept { chain ->
                    var result = chain.proceed()
                    if (!blurMediaPlayerArtwork) return@intercept result

                    val artwork = result as? Drawable

                    if (artwork != null) {
                        result = artwork.applyBlur(mContext, blurMediaPlayerArtworkRadius)
                    }

                    result
                }
        } catch (_: Throwable) {
            mediaControlPanelClass
                .hookMethod("addGradientToPlayerAlbum")
                .intercept { chain ->
                    var result = chain.proceed()
                    if (!blurMediaPlayerArtwork) return@intercept result

                    val playerAlbumDrawable = result as? LayerDrawable
                    val artwork = playerAlbumDrawable?.getDrawable(0)

                    if (artwork != null) {
                        val blurredArtwork = artwork.applyBlur(
                            mContext,
                            blurMediaPlayerArtworkRadius
                        )
                        playerAlbumDrawable.setDrawable(0, blurredArtwork)
                        result = playerAlbumDrawable
                    }

                    result
                }
        }
    }

    private fun LayerDrawable.tintedLayers(): List<GradientDrawable> =
        (0 until minOf(numberOfLayers, 2)).mapNotNull { index ->
            val layer = getDrawable(index)
            val target = if (layer is DrawableWrapper) layer.drawable else layer
            target?.mutate() as? GradientDrawable
        }

    companion object {
        private const val COMPOSE_MODIFIER_CLASS = ComposeToolkit.MODIFIER_CLASS
        private const val EXPANDED_HEADER_HEIGHT = "ExpandedHeight"
        private const val MEDIA_LOCATION_CLASS =
            $$"$$SYSTEMUI_PACKAGE.media.remedia.ui.compose.Media$Location"
        private const val STOCK_NOTIFICATION_BACKGROUND_LAYERS = 2
    }
}