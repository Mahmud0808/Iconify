package com.drdisagree.iconify.xposed.modules.misc

import android.content.Context
import android.view.Display
import com.drdisagree.iconify.data.keys.XposedKey
import com.drdisagree.iconify.xposed.ModPack
import com.drdisagree.iconify.xposed.core.PackageParam
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.hook.proceedWithArgs
import com.drdisagree.iconify.xposed.core.log.log
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import com.drdisagree.iconify.xposed.modules.extras.utils.screenoff.ScreenOffRenderer
import com.drdisagree.iconify.xposed.utils.XPrefs.Xprefs
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap

class ScreenOffAnimation(context: Context) : ModPack(context) {

    private var animationStyle = ScreenOffRenderer.STYLE_NONE
    private var pendingScreenState = Display.STATE_UNKNOWN
    private val renderers: MutableMap<Any, ScreenOffRenderer> =
        Collections.synchronizedMap(WeakHashMap())

    override fun updatePrefs(vararg key: String) {
        animationStyle = Xprefs.getString(XposedKey.SCREEN_OFF_ANIMATION).toIntOrNull()
            ?: ScreenOffRenderer.STYLE_NONE
    }

    override fun handleLoadPackage(packageParam: PackageParam) {
        val colorFadeClass = findClass(
            "com.android.server.display.ColorFade",
            suppressError = true
        ) ?: return
        val displayPowerStateClass = findClass(
            "com.android.server.display.DisplayPowerState",
            suppressError = true
        ) ?: return

        if (!isSupported(colorFadeClass)) {
            log(this, "ColorFade is not supported on this device")
            return
        }

        displayPowerStateClass
            .hookMethod("prepareColorFade")
            .parameters(Context::class.java, Int::class.javaPrimitiveType)
            .runBefore { chain ->
                pendingScreenState = chain.thisObject.getFieldSilently("mScreenState") as? Int
                    ?: Display.STATE_UNKNOWN
            }

        colorFadeClass
            .hookMethod("prepare")
            .parameters(Context::class.java, Int::class.javaPrimitiveType)
            .intercept { chain -> handlePrepare(chain) }

        colorFadeClass
            .hookMethod("draw")
            .parameters(Float::class.javaPrimitiveType)
            .intercept { chain ->
                val renderer = chain.thisObject?.let { renderers[it] }
                val level = chain.args[0] as? Float

                if (renderer == null || level == null || !renderer.isActive) {
                    chain.proceed()
                } else {
                    renderer.draw(level) ?: chain.proceed()
                }
            }

        colorFadeClass
            .hookMethod("dismissResources")
            .runBefore { chain ->
                chain.thisObject?.let { renderers[it] }?.release()
            }
    }

    private fun handlePrepare(chain: XposedInterface.Chain): Any? {
        val screenState = pendingScreenState
        pendingScreenState = Display.STATE_UNKNOWN

        var renderer: ScreenOffRenderer? = null
        var context: Context? = null
        val shouldAnimate = try {
            val colorFade = chain.thisObject
            val mode = chain.args[1] as Int
            val style = animationStyle
            context = chain.args[0] as? Context

            renderer = colorFade?.let { renderers.getOrPut(it) { ScreenOffRenderer(it) } }
            renderer?.release()

            val isTurningOff = mode == MODE_COOL_DOWN ||
                    (mode == MODE_FADE && screenState == Display.STATE_ON)

            renderer != null && context != null && style != ScreenOffRenderer.STYLE_NONE &&
                    isTurningOff && !hasColorLayerSurface(colorFade)
        } catch (throwable: Throwable) {
            log(this, throwable)
            false
        }

        if (!shouldAnimate) return chain.proceed()

        val prepared = chain.proceedWithArgs { args -> args[1] = MODE_COOL_DOWN }
        if (prepared == true) {
            renderer!!.prepare(context!!, animationStyle)
        }
        return prepared
    }

    private fun hasColorLayerSurface(colorFade: Any?): Boolean =
        colorFade.getFieldSilently("mSurfaceControl") != null &&
                colorFade.getFieldSilently("mBLASTSurfaceControl") == null

    private fun isSupported(colorFadeClass: Class<*>): Boolean = try {
        val booleanType = Boolean::class.javaPrimitiveType
        val floatType = Float::class.javaPrimitiveType

        colorFadeClass.getDeclaredMethod(
            "prepare",
            Context::class.java,
            Int::class.javaPrimitiveType
        ).returnType == booleanType &&
                colorFadeClass.getDeclaredMethod("draw", floatType).returnType == booleanType &&
                colorFadeClass.getDeclaredMethod("showSurface", floatType).returnType == booleanType &&
                colorFadeClass.getDeclaredMethod("attachEglContext").returnType == booleanType &&
                colorFadeClass.getDeclaredMethod("detachEglContext") != null &&
                colorFadeClass.getDeclaredMethod("dismissResources") != null
    } catch (_: Throwable) {
        false
    }

    companion object {
        private const val MODE_COOL_DOWN = 1
        private const val MODE_FADE = 2
    }
}
