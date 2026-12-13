package com.drdisagree.iconify.xposed.modules.misc

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.view.Display
import com.drdisagree.iconify.data.keys.XposedKey
import com.drdisagree.iconify.xposed.ModPack
import com.drdisagree.iconify.xposed.core.PackageParam
import com.drdisagree.iconify.xposed.core.hook.hookMethod
import com.drdisagree.iconify.xposed.core.hook.proceedWithArgs
import com.drdisagree.iconify.xposed.core.log.log
import com.drdisagree.iconify.xposed.core.reflect.callMethod
import com.drdisagree.iconify.xposed.core.reflect.callMethodSilently
import com.drdisagree.iconify.xposed.core.reflect.callStaticMethodSilently
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getField
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import com.drdisagree.iconify.xposed.core.reflect.setField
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
    private var powerManagerService: Any? = null
    private var requestedDozeAfterScreenOff: Boolean? = null
    private var screenOnAnimation = false
    private var wakeDisplayPowerState: Any? = null
    private var isWakeLevelHeld = false
    private var wakeDuration = DEFAULT_WAKE_DURATION
    private var isWakePreparing = false
    private var wakeAnimator: ValueAnimator? = null

    override fun updatePrefs(vararg key: String) {
        animationStyle = Xprefs.getString(XposedKey.SCREEN_OFF_ANIMATION).toIntOrNull()
            ?: ScreenOffRenderer.STYLE_NONE
        screenOnAnimation = Xprefs.getBoolean(XposedKey.SCREEN_ON_ANIMATION)

        applyDozeAfterScreenOff()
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

        findClass(
            "com.android.server.display.DisplayPowerController",
            suppressError = true
        )
            .hookMethod("animateScreenStateChange")
            .suppressError()
            .intercept { chain -> handleScreenStateChange(chain) }

        findClass(
            "com.android.server.power.PowerManagerService",
            suppressError = true
        )
            .hookMethod("setDozeAfterScreenOffInternal")
            .parameters(Boolean::class.javaPrimitiveType)
            .suppressError()
            .intercept { chain ->
                val requested = chain.args[0] as? Boolean
                    ?: return@intercept chain.proceed()

                powerManagerService = chain.thisObject
                requestedDozeAfterScreenOff = requested

                chain.proceedWithArgs { args ->
                    args[0] = requested || animationStyle != ScreenOffRenderer.STYLE_NONE
                }
            }

        powerManagerService = findClass("android.os.ServiceManager", suppressError = true)
            .callStaticMethodSilently("getService", "power")
            .getFieldSilently("this\$0")
        applyDozeAfterScreenOff()

        displayPowerStateClass
            .hookMethod("prepareColorFade")
            .parameters(Context::class.java, Int::class.javaPrimitiveType)
            .runBefore { chain ->
                pendingScreenState = chain.thisObject.getFieldSilently("mScreenState") as? Int
                    ?: Display.STATE_UNKNOWN
            }

        displayPowerStateClass
            .hookMethod("setColorFadeLevel")
            .parameters(Float::class.javaPrimitiveType)
            .intercept { chain ->
                if (wakeDisplayPowerState != null &&
                    chain.thisObject === wakeDisplayPowerState &&
                    chain.args[0] == 1f
                ) {
                    isWakeLevelHeld = true
                    null
                } else {
                    chain.proceed()
                }
            }

        displayPowerStateClass
            .hookMethod("dismissColorFade")
            .intercept { chain ->
                val displayPowerState = chain.thisObject
                if (displayPowerState == null || displayPowerState !== wakeDisplayPowerState) {
                    return@intercept chain.proceed()
                }

                wakeDisplayPowerState = null
                isWakeLevelHeld = false
                startWakeAnimation(displayPowerState)
                null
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

    private fun applyDozeAfterScreenOff() {
        val powerManagerService = powerManagerService ?: return

        try {
            synchronized(powerManagerService.getField("mLock")) {
                val requested = requestedDozeAfterScreenOff
                    ?: (powerManagerService.getField("mDozeAfterScreenOff") as Boolean)
                        .also { requestedDozeAfterScreenOff = it }

                powerManagerService.setField(
                    "mDozeAfterScreenOff",
                    requested || animationStyle != ScreenOffRenderer.STYLE_NONE
                )
            }
        } catch (throwable: Throwable) {
            log(this, throwable)
        }
    }

    private fun handleScreenStateChange(chain: XposedInterface.Chain): Any? {
        val target = chain.args.firstOrNull()

        wakeAnimator?.let { animator ->
            if (target == Display.STATE_ON) return null
            animator.end()
        }

        if (target == Display.STATE_ON) {
            val displayPowerState = try {
                getWakeDisplayPowerState(chain.thisObject)
            } catch (throwable: Throwable) {
                log(this, throwable)
                null
            } ?: return chain.proceed()

            wakeDisplayPowerState = displayPowerState
            isWakeLevelHeld = false
            return try {
                chain.proceed()
            } finally {
                wakeDisplayPowerState = null
                if (isWakeLevelHeld) {
                    isWakeLevelHeld = false
                    displayPowerState.callMethodSilently("setColorFadeLevel", 1f)
                }
            }
        }

        if (animationStyle == ScreenOffRenderer.STYLE_NONE || target != Display.STATE_OFF) {
            return chain.proceed()
        }

        val transitionIndex = try {
            val parameterTypes = chain.executable.parameterTypes
            val index = parameterTypes.indexOfLast { it == Boolean::class.javaPrimitiveType }

            if (index > 0 && chain.args[index] == false &&
                shouldForceScreenOffTransition(chain.thisObject)
            ) index else -1
        } catch (throwable: Throwable) {
            log(this, throwable)
            -1
        }

        if (transitionIndex < 0) return chain.proceed()

        return chain.proceedWithArgs { args -> args[transitionIndex] = true }
    }

    private fun getWakeDisplayPowerState(displayPowerController: Any?): Any? {
        if (!screenOnAnimation || !ScreenOffRenderer.supportsWake(animationStyle)) return null
        if (displayPowerController.getFieldSilently("mDisplayId") != Display.DEFAULT_DISPLAY) {
            return null
        }

        val policy = displayPowerController
            .getFieldSilently("mPowerRequest")
            .getFieldSilently("policy") as? Int ?: return null
        if (policy != POLICY_DIM && policy != POLICY_BRIGHT) return null

        if (displayPowerController
                .getFieldSilently("mDisplayPowerProximityStateController")
                .callMethodSilently("isScreenOffBecauseOfProximity") == true
        ) {
            return null
        }

        val displayPowerState = displayPowerController.getFieldSilently("mPowerState")
            ?: return null
        if (displayPowerState.callMethodSilently("getColorFadeLevel") != 0f) return null

        wakeDuration = (displayPowerController
            .getFieldSilently("mColorFadeOffAnimator") as? Animator)
            ?.duration
            ?.takeIf { it > 0 }
            ?: DEFAULT_WAKE_DURATION

        return displayPowerState
    }

    private fun startWakeAnimation(displayPowerState: Any) {
        val started = try {
            isWakePreparing = true
            val prepared = try {
                displayPowerState.callMethod(
                    "prepareColorFade",
                    mContext,
                    MODE_WARM_UP
                ) == true
            } finally {
                isWakePreparing = false
            }

            if (prepared) {
                wakeAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = wakeDuration
                    addUpdateListener { animator ->
                        displayPowerState.callMethodSilently(
                            "setColorFadeLevel",
                            animator.animatedValue as Float
                        )
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            wakeAnimator = null
                            displayPowerState.callMethodSilently("setColorFadeLevel", 1f)
                            displayPowerState.callMethodSilently("dismissColorFade")
                        }
                    })
                    start()
                }
            }

            prepared
        } catch (throwable: Throwable) {
            log(this, throwable)
            false
        }

        if (!started) {
            wakeAnimator = null
            displayPowerState.callMethodSilently("setColorFadeLevel", 1f)
            displayPowerState.callMethodSilently("dismissColorFade")
        }
    }

    private fun shouldForceScreenOffTransition(displayPowerController: Any?): Boolean {
        val policy = displayPowerController
            .getFieldSilently("mPowerRequest")
            .getFieldSilently("policy") as? Int ?: return false
        if (policy != POLICY_OFF && policy != POLICY_DOZE) return false

        val screenState = displayPowerController
            .getFieldSilently("mPowerState")
            .callMethodSilently("getScreenState") as? Int
        if (screenState != Display.STATE_ON) return false

        return displayPowerController
            .getFieldSilently("mDisplayPowerProximityStateController")
            .callMethodSilently("isScreenOffBecauseOfProximity") != true
    }

    private fun handlePrepare(chain: XposedInterface.Chain): Any? {
        val screenState = pendingScreenState
        pendingScreenState = Display.STATE_UNKNOWN

        var renderer: ScreenOffRenderer? = null
        var context: Context? = null
        var isWaking = false
        val shouldAnimate = try {
            val colorFade = chain.thisObject
            val mode = chain.args[1] as Int
            val style = animationStyle
            context = chain.args[0] as? Context

            renderer = colorFade?.let { renderers.getOrPut(it) { ScreenOffRenderer(it) } }
            renderer?.release()

            val isTurningOff = mode == MODE_COOL_DOWN ||
                    (mode == MODE_FADE && screenState == Display.STATE_ON)
            isWaking = isWakePreparing && mode == MODE_WARM_UP

            renderer != null && context != null && style != ScreenOffRenderer.STYLE_NONE &&
                    (isTurningOff || isWaking) && !hasColorLayerSurface(colorFade)
        } catch (throwable: Throwable) {
            log(this, throwable)
            false
        }

        if (!shouldAnimate) return if (isWaking) false else chain.proceed()

        val prepared = chain.proceedWithArgs { args -> args[1] = MODE_COOL_DOWN }
        if (prepared == true) {
            if (!renderer!!.prepare(context!!, animationStyle, isWaking) &&
                isWaking
            ) {
                return false
            }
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
        private const val POLICY_OFF = 0
        private const val POLICY_DOZE = 1
        private const val POLICY_DIM = 2
        private const val POLICY_BRIGHT = 3
        private const val MODE_WARM_UP = 0
        private const val MODE_COOL_DOWN = 1
        private const val MODE_FADE = 2
        private const val DEFAULT_WAKE_DURATION = 400L
    }
}
