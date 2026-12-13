/*
 * Copyright (C) 2012 The Android Open Source Project
 * Copyright (C) 2018 The Dirty Unicorns Project
 * Copyright (C) 2022 The Potato Open Sauce Project
 * Copyright (C) 2026 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.drdisagree.iconify.xposed.modules.extras.utils.screenoff

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.UserHandle
import android.view.Display
import android.view.Surface
import com.drdisagree.iconify.data.common.Const.SYSTEMUI_PACKAGE
import com.drdisagree.iconify.xposed.core.log.log
import com.drdisagree.iconify.xposed.core.reflect.callMethod
import com.drdisagree.iconify.xposed.core.reflect.callStaticMethod
import com.drdisagree.iconify.xposed.core.reflect.findClass
import com.drdisagree.iconify.xposed.core.reflect.getField
import com.drdisagree.iconify.xposed.core.reflect.getFieldSilently
import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

class ScreenOffRenderer(private val colorFade: Any) {

    private val attachEglContextMethod: Method = colorFade.javaClass
        .getDeclaredMethod("attachEglContext")
        .apply { isAccessible = true }
    private val detachEglContextMethod: Method = colorFade.javaClass
        .getDeclaredMethod("detachEglContext")
        .apply { isAccessible = true }
    private val showSurfaceMethod: Method = colorFade.javaClass
        .getDeclaredMethod("showSurface", Float::class.javaPrimitiveType)
        .apply { isAccessible = true }

    var isActive = false
        private set

    private var style = STYLE_NONE
    private var displayId = Display.DEFAULT_DISPLAY
    private var displayWidth = 0
    private var displayHeight = 0
    private var swapAxes = false
    private var powerButtonY = -1f
    private var cachedPowerButtonDisplayHeight = -1
    private var accentColor = DEFAULT_ACCENT_COLOR

    private var texNames = IntArray(1)
    private var texMatrix = FloatArray(16)
    private var projMatrix = FloatArray(16)
    private val screenToTexMatrix = FloatArray(16)
    private val screenRotMatrix = FloatArray(16)
    private val vertexBuffer = createNativeFloatBuffer(8)
    private val texCoordBuffer = createNativeFloatBuffer(8)

    private var texProgram = 0
    private var texPosLoc = 0
    private var texUvLoc = 0
    private var texProjLoc = 0
    private var texMatrixLoc = 0
    private var texUnitLoc = 0
    private var brightnessLoc = 0
    private var saturationLoc = 0
    private var irisCenterLoc = 0
    private var irisRadiusLoc = 0
    private var irisFeatherLoc = 0

    private var solidProgram = 0
    private var solidPosLoc = 0
    private var solidProjLoc = 0
    private var solidColorLoc = 0

    private var blackholeProgram = 0
    private var bhPosLoc = 0
    private var bhProjLoc = 0
    private var bhResLoc = 0
    private var bhScreenToTexLoc = 0
    private var bhTexUnitLoc = 0
    private var bhAnchorLoc = 0
    private var bhMinDimLoc = 0
    private var bhMaxRLoc = 0
    private var bhCollapseLoc = 0
    private var bhSuctionLoc = 0
    private var bhSwirlLoc = 0
    private var bhChromaLoc = 0
    private var bhHorizonLoc = 0
    private var bhGlowLoc = 0
    private var bhFeatherLoc = 0
    private var bhBrightnessLoc = 0

    private var burnProgram = 0
    private var burnPosLoc = 0
    private var burnProjLoc = 0
    private var burnResLoc = 0
    private var burnScreenToTexLoc = 0
    private var burnTexUnitLoc = 0
    private var burnAnchorLoc = 0
    private var burnMinDimLoc = 0
    private var burnMaxRLoc = 0
    private var burnFrontLoc = 0
    private var burnTimeLoc = 0
    private var burnAccentLoc = 0
    private var burnBrightnessLoc = 0

    private var particleProgram = 0
    private var ptPosLoc = 0
    private var ptProjLoc = 0
    private var ptResLoc = 0
    private var ptScreenToTexLoc = 0
    private var ptTexUnitLoc = 0
    private var ptAnchorLoc = 0
    private var ptTiltLoc = 0
    private var ptSRangeLoc = 0
    private var ptGrainLoc = 0
    private var ptMinDimLoc = 0
    private var ptTLoc = 0
    private var ptBrightnessLoc = 0

    private var grainProgram = 0
    private var grCellLoc = 0
    private var grProjLoc = 0
    private var grResLoc = 0
    private var grScreenToTexLoc = 0
    private var grTexUnitLoc = 0
    private var grAnchorLoc = 0
    private var grTiltLoc = 0
    private var grSRangeLoc = 0
    private var grGrainLoc = 0
    private var grMinDimLoc = 0
    private var grTLoc = 0
    private var grLifeLoc = 0
    private var grWindLoc = 0
    private var grDriftLoc = 0
    private var grBrightnessLoc = 0
    private val grainVbo = IntArray(1)
    private var grainCount = 0
    private var grainSize = 0f

    private var fxProgram = 0
    private var fxPosLoc = 0
    private var fxProjLoc = 0
    private var fxResLoc = 0
    private var fxScreenToTexLoc = 0
    private var fxTexUnitLoc = 0
    private var fxAnchorLoc = 0
    private var fxMinDimLoc = 0
    private var fxMaxRLoc = 0
    private var fxTLoc = 0
    private var fxAccentLoc = 0
    private var fxCornerLoc = 0
    private var fxDirLoc = 0
    private var fxFrontLoc = 0
    private var fxRadiusLoc = 0

    private var shatterProgram = 0
    private var shPosLoc = 0
    private var shCenterLoc = 0
    private var shRandLoc = 0
    private var shEdgeLoc = 0
    private var shProjLoc = 0
    private var shResLoc = 0
    private var shScreenToTexLoc = 0
    private var shTexUnitLoc = 0
    private var shAnchorLoc = 0
    private var shMinDimLoc = 0
    private var shMaxRLoc = 0
    private var shTLoc = 0
    private var shAccentLoc = 0
    private val shatterVbo = IntArray(1)
    private var shatterVertexCount = 0

    private var isWake = false
    private var wakeProgram = 0
    private var wkPosLoc = 0
    private var wkProjLoc = 0
    private var wkAnchorLoc = 0
    private var wkMinDimLoc = 0
    private var wkMaxRLoc = 0
    private var wkTLoc = 0
    private var wkModeLoc = 0
    private var wkFeatherLoc = 0
    private var wkAccentLoc = 0
    private var wkCornerLoc = 0
    private var wkDirLoc = 0
    private var wkFrontLoc = 0
    private var wkRadiusLoc = 0
    private var wkResLoc = 0
    private var wkCollapseLoc = 0
    private var wkSuctionLoc = 0
    private var wkSwirlLoc = 0
    private var wkHorizonLoc = 0
    private var wkGlowLoc = 0
    private var wkBrightnessLoc = 0

    fun prepare(context: Context, style: Int, isWake: Boolean): Boolean {
        release()
        if (isWake && !supportsWake(style)) return false
        this.style = style
        this.isWake = isWake

        return try {
            displayId = colorFade.getField("mDisplayId") as Int
            val displayInfo = colorFade.getField("mDisplayManagerInternal")
                .callMethod("getDisplayInfo", displayId) ?: return false
            val rotation = displayInfo.getField("rotation") as Int

            displayWidth = colorFade.getField("mDisplayWidth") as Int
            displayHeight = colorFade.getField("mDisplayHeight") as Int
            swapAxes = rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270
            texNames = colorFade.getField("mTexNames") as IntArray
            texMatrix = colorFade.getField("mTexMatrix") as FloatArray
            projMatrix = colorFade.getField("mProjMatrix") as FloatArray

            if (displayWidth <= 0 || displayHeight <= 0 || texNames[0] == 0) return false

            if (style >= STYLE_BLACKHOLE) {
                resolvePowerButtonY(context, displayInfo)
            }
            if (style >= STYLE_BURN && style != STYLE_PARTICLE && style != STYLE_THERMAL) {
                accentColor = resolveAccentColor(context)
            }

            if (!attachEglContext()) return false
            val glOk = try {
                if (isWake) {
                    initWakeShaders() && !checkGlErrors("prepare")
                } else {
                    setupScreenshotTexture(rotation)
                    initGLShaders() && !checkGlErrors("prepare")
                }
            } finally {
                detachEglContext()
            }

            if (!glOk) {
                release()
                return false
            }

            isActive = true
            repeat(DEJANK_FRAMES) { draw(if (isWake) 0f else 1f) }
            if (!isActive) release()
            isActive
        } catch (throwable: Throwable) {
            log(this, throwable)
            release()
            false
        }
    }

    fun draw(level: Float): Boolean? {
        if (!isActive) return null

        return try {
            if (colorFade.getField("mPrepared") != true) return false
            val eglDisplay = colorFade.getField("mEglDisplay") as EGLDisplay
            val eglSurface = colorFade.getField("mEglSurface") as EGLSurface

            if (!attachEglContext()) return false
            try {
                GLES20.glClearColor(0f, 0f, 0f, 1f)
                GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

                if (isWake) {
                    drawWake(level.coerceIn(0.0f, 1.0f))
                } else when (style) {
                    STYLE_CRT -> {
                        if (level < HSTRETCH_DURATION) {
                            drawHStretch(1.0f - (level / HSTRETCH_DURATION))
                        } else {
                            drawVStretch(1.0f - ((level - HSTRETCH_DURATION) / VSTRETCH_DURATION))
                        }
                    }

                    STYLE_SCALE -> drawScaled(level)
                    STYLE_IRIS -> drawIris(level)
                    STYLE_DESATURATE -> drawDesaturate(level)
                    STYLE_SHUTTER -> drawShutter(level)
                    STYLE_BLACKHOLE -> drawBlackhole(level)
                    STYLE_BURN -> drawBurn(level)
                    STYLE_PARTICLE -> drawParticle(level)
                    STYLE_SHATTER -> drawShatter(level)
                    else -> drawFx(level)
                }

                if (checkGlErrors("drawFrame")) return false

                EGL14.eglSwapBuffers(eglDisplay, eglSurface)
            } finally {
                detachEglContext()
            }

            showSurfaceMethod.invoke(colorFade, 1.0f) as Boolean
        } catch (throwable: Throwable) {
            log(this, throwable)
            isActive = false
            null
        }
    }

    fun release() {
        isActive = false

        val hasGlObjects = texProgram != 0 || solidProgram != 0 || blackholeProgram != 0 ||
                burnProgram != 0 || particleProgram != 0 || grainProgram != 0 ||
                grainVbo[0] != 0 || fxProgram != 0 || shatterProgram != 0 ||
                shatterVbo[0] != 0 || wakeProgram != 0

        if (hasGlObjects) {
            try {
                if (colorFade.getFieldSilently("mEglSurface") != null && attachEglContext()) {
                    try {
                        destroyGLShaders()
                    } finally {
                        detachEglContext()
                    }
                }
            } catch (throwable: Throwable) {
                log(this, throwable)
            }
        }

        texProgram = 0
        solidProgram = 0
        blackholeProgram = 0
        burnProgram = 0
        particleProgram = 0
        grainProgram = 0
        grainVbo[0] = 0
        grainCount = 0
        fxProgram = 0
        shatterProgram = 0
        shatterVbo[0] = 0
        shatterVertexCount = 0
        wakeProgram = 0
    }

    private fun attachEglContext(): Boolean =
        attachEglContextMethod.invoke(colorFade) as Boolean

    private fun detachEglContext() {
        detachEglContextMethod.invoke(colorFade)
    }

    private fun setupScreenshotTexture(rotation: Int) {
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texNames[0])
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MAG_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_MIN_FILTER,
            GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_S,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glTexParameteri(
            GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
            GLES20.GL_TEXTURE_WRAP_T,
            GLES20.GL_CLAMP_TO_EDGE
        )
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        val indexDelta = when (rotation) {
            Surface.ROTATION_90 -> 2
            Surface.ROTATION_180 -> 4
            Surface.ROTATION_270 -> 6
            else -> 0
        }

        texCoordBuffer.put(indexDelta, 0f)
        texCoordBuffer.put(indexDelta + 1, 0f)
        texCoordBuffer.put((indexDelta + 2) % 8, 0f)
        texCoordBuffer.put((indexDelta + 3) % 8, 1f)
        texCoordBuffer.put((indexDelta + 4) % 8, 1f)
        texCoordBuffer.put((indexDelta + 5) % 8, 1f)
        texCoordBuffer.put((indexDelta + 6) % 8, 1f)
        texCoordBuffer.put((indexDelta + 7) % 8, 0f)

        val rotMat = screenRotMatrix
        Matrix.setIdentityM(rotMat, 0)
        when (rotation) {
            Surface.ROTATION_90 -> {
                rotMat[0] = 0f; rotMat[4] = -1f; rotMat[12] = 1f
                rotMat[1] = 1f; rotMat[5] = 0f; rotMat[13] = 0f
            }

            Surface.ROTATION_180 -> {
                rotMat[0] = -1f; rotMat[4] = 0f; rotMat[12] = 1f
                rotMat[1] = 0f; rotMat[5] = -1f; rotMat[13] = 1f
            }

            Surface.ROTATION_270 -> {
                rotMat[0] = 0f; rotMat[4] = 1f; rotMat[12] = 0f
                rotMat[1] = -1f; rotMat[5] = 0f; rotMat[13] = 1f
            }
        }
        Matrix.multiplyMM(screenToTexMatrix, 0, texMatrix, 0, rotMat, 0)
    }

    private fun initGLShaders(): Boolean {
        when (style) {
            STYLE_BLACKHOLE -> return initBlackholeShader()
            STYLE_BURN -> return initBurnShader()
            STYLE_PARTICLE -> return initParticleShaders()
            STYLE_SHATTER -> return initShatterShader()
        }

        fxFragmentShader(style)?.let { return initFxShader(it) }

        texProgram = createProgram(
            ScreenOffShaders.TEX_VERTEX_SHADER,
            ScreenOffShaders.TEX_FRAGMENT_SHADER
        )
        solidProgram = createProgram(
            ScreenOffShaders.SOLID_VERTEX_SHADER,
            ScreenOffShaders.SOLID_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (texProgram == 0 || solidProgram == 0) return false

        texPosLoc = GLES20.glGetAttribLocation(texProgram, "a_pos")
        texUvLoc = GLES20.glGetAttribLocation(texProgram, "a_uv")
        texProjLoc = GLES20.glGetUniformLocation(texProgram, "u_proj")
        texMatrixLoc = GLES20.glGetUniformLocation(texProgram, "u_tex")
        texUnitLoc = GLES20.glGetUniformLocation(texProgram, "u_texture")
        brightnessLoc = GLES20.glGetUniformLocation(texProgram, "u_brightness")
        saturationLoc = GLES20.glGetUniformLocation(texProgram, "u_saturation")
        irisCenterLoc = GLES20.glGetUniformLocation(texProgram, "u_iris_center")
        irisRadiusLoc = GLES20.glGetUniformLocation(texProgram, "u_iris_radius")
        irisFeatherLoc = GLES20.glGetUniformLocation(texProgram, "u_iris_feather")

        solidPosLoc = GLES20.glGetAttribLocation(solidProgram, "a_pos")
        solidProjLoc = GLES20.glGetUniformLocation(solidProgram, "u_proj")
        solidColorLoc = GLES20.glGetUniformLocation(solidProgram, "u_color")

        GLES20.glUseProgram(texProgram)
        GLES20.glUniform1i(texUnitLoc, 0)
        GLES20.glUseProgram(0)
        return true
    }

    private fun initBlackholeShader(): Boolean {
        blackholeProgram = createProgram(
            ScreenOffShaders.BLACKHOLE_VERTEX_SHADER,
            ScreenOffShaders.BLACKHOLE_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (blackholeProgram == 0) return false

        bhPosLoc = GLES20.glGetAttribLocation(blackholeProgram, "a_pos")
        bhProjLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_proj")
        bhResLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_res")
        bhScreenToTexLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_screen_to_tex")
        bhTexUnitLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_texture")
        bhAnchorLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_anchor")
        bhMinDimLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_min_dim")
        bhMaxRLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_max_r")
        bhCollapseLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_collapse")
        bhSuctionLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_suction")
        bhSwirlLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_swirl")
        bhChromaLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_chroma")
        bhHorizonLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_horizon")
        bhGlowLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_glow")
        bhFeatherLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_feather")
        bhBrightnessLoc = GLES20.glGetUniformLocation(blackholeProgram, "u_brightness")

        GLES20.glUseProgram(blackholeProgram)
        GLES20.glUniform1i(bhTexUnitLoc, 0)
        GLES20.glUseProgram(0)
        return true
    }

    private fun initBurnShader(): Boolean {
        burnProgram = createProgram(
            ScreenOffShaders.BLACKHOLE_VERTEX_SHADER,
            ScreenOffShaders.BURN_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (burnProgram == 0) return false

        burnPosLoc = GLES20.glGetAttribLocation(burnProgram, "a_pos")
        burnProjLoc = GLES20.glGetUniformLocation(burnProgram, "u_proj")
        burnResLoc = GLES20.glGetUniformLocation(burnProgram, "u_res")
        burnScreenToTexLoc = GLES20.glGetUniformLocation(burnProgram, "u_screen_to_tex")
        burnTexUnitLoc = GLES20.glGetUniformLocation(burnProgram, "u_texture")
        burnAnchorLoc = GLES20.glGetUniformLocation(burnProgram, "u_anchor")
        burnMinDimLoc = GLES20.glGetUniformLocation(burnProgram, "u_min_dim")
        burnMaxRLoc = GLES20.glGetUniformLocation(burnProgram, "u_max_r")
        burnFrontLoc = GLES20.glGetUniformLocation(burnProgram, "u_front")
        burnTimeLoc = GLES20.glGetUniformLocation(burnProgram, "u_time")
        burnAccentLoc = GLES20.glGetUniformLocation(burnProgram, "u_accent")
        burnBrightnessLoc = GLES20.glGetUniformLocation(burnProgram, "u_brightness")

        GLES20.glUseProgram(burnProgram)
        GLES20.glUniform1i(burnTexUnitLoc, 0)
        GLES20.glUseProgram(0)
        return true
    }

    private fun initParticleShaders(): Boolean {
        particleProgram = createProgram(
            ScreenOffShaders.BLACKHOLE_VERTEX_SHADER,
            ScreenOffShaders.PARTICLE_FRAGMENT_SHADER
        )
        grainProgram = createProgram(
            ScreenOffShaders.GRAIN_VERTEX_SHADER,
            ScreenOffShaders.GRAIN_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (particleProgram == 0 || grainProgram == 0) return false

        ptPosLoc = GLES20.glGetAttribLocation(particleProgram, "a_pos")
        ptProjLoc = GLES20.glGetUniformLocation(particleProgram, "u_proj")
        ptResLoc = GLES20.glGetUniformLocation(particleProgram, "u_res")
        ptScreenToTexLoc = GLES20.glGetUniformLocation(particleProgram, "u_screen_to_tex")
        ptTexUnitLoc = GLES20.glGetUniformLocation(particleProgram, "u_texture")
        ptAnchorLoc = GLES20.glGetUniformLocation(particleProgram, "u_anchor")
        ptTiltLoc = GLES20.glGetUniformLocation(particleProgram, "u_tilt")
        ptSRangeLoc = GLES20.glGetUniformLocation(particleProgram, "u_s_range")
        ptGrainLoc = GLES20.glGetUniformLocation(particleProgram, "u_grain")
        ptMinDimLoc = GLES20.glGetUniformLocation(particleProgram, "u_min_dim")
        ptTLoc = GLES20.glGetUniformLocation(particleProgram, "u_t")
        ptBrightnessLoc = GLES20.glGetUniformLocation(particleProgram, "u_brightness")

        grCellLoc = GLES20.glGetAttribLocation(grainProgram, "a_cell")
        grProjLoc = GLES20.glGetUniformLocation(grainProgram, "u_proj")
        grResLoc = GLES20.glGetUniformLocation(grainProgram, "u_res")
        grScreenToTexLoc = GLES20.glGetUniformLocation(grainProgram, "u_screen_to_tex")
        grTexUnitLoc = GLES20.glGetUniformLocation(grainProgram, "u_texture")
        grAnchorLoc = GLES20.glGetUniformLocation(grainProgram, "u_anchor")
        grTiltLoc = GLES20.glGetUniformLocation(grainProgram, "u_tilt")
        grSRangeLoc = GLES20.glGetUniformLocation(grainProgram, "u_s_range")
        grGrainLoc = GLES20.glGetUniformLocation(grainProgram, "u_grain")
        grMinDimLoc = GLES20.glGetUniformLocation(grainProgram, "u_min_dim")
        grTLoc = GLES20.glGetUniformLocation(grainProgram, "u_t")
        grLifeLoc = GLES20.glGetUniformLocation(grainProgram, "u_life")
        grWindLoc = GLES20.glGetUniformLocation(grainProgram, "u_wind")
        grDriftLoc = GLES20.glGetUniformLocation(grainProgram, "u_drift")
        grBrightnessLoc = GLES20.glGetUniformLocation(grainProgram, "u_brightness")

        GLES20.glUseProgram(particleProgram)
        GLES20.glUniform1i(ptTexUnitLoc, 0)
        GLES20.glUseProgram(grainProgram)
        GLES20.glUniform1i(grTexUnitLoc, 0)
        GLES20.glUseProgram(0)

        val minDim = max(1.0f, min(displayWidth, displayHeight).toFloat())
        grainSize = max(2.0f, (minDim / PARTICLE_GRAIN_DIVISOR).roundToInt().toFloat())
        val cols = ceil(displayWidth / grainSize).toInt()
        val rows = ceil(displayHeight / grainSize).toInt()
        val cells = createNativeFloatBuffer(cols * rows * 2)
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                cells.put(x.toFloat())
                cells.put(y.toFloat())
            }
        }
        cells.position(0)
        GLES20.glGenBuffers(1, grainVbo, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, grainVbo[0])
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            cols * rows * 2 * 4,
            cells,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        grainCount = cols * rows
        return grainVbo[0] != 0
    }

    private fun initFxShader(fragmentShader: String): Boolean {
        fxProgram = createProgram(ScreenOffShaders.BLACKHOLE_VERTEX_SHADER, fragmentShader)
        GLES20.glReleaseShaderCompiler()
        if (fxProgram == 0) return false

        fxPosLoc = GLES20.glGetAttribLocation(fxProgram, "a_pos")
        fxProjLoc = GLES20.glGetUniformLocation(fxProgram, "u_proj")
        fxResLoc = GLES20.glGetUniformLocation(fxProgram, "u_res")
        fxScreenToTexLoc = GLES20.glGetUniformLocation(fxProgram, "u_screen_to_tex")
        fxTexUnitLoc = GLES20.glGetUniformLocation(fxProgram, "u_texture")
        fxAnchorLoc = GLES20.glGetUniformLocation(fxProgram, "u_anchor")
        fxMinDimLoc = GLES20.glGetUniformLocation(fxProgram, "u_min_dim")
        fxMaxRLoc = GLES20.glGetUniformLocation(fxProgram, "u_max_r")
        fxTLoc = GLES20.glGetUniformLocation(fxProgram, "u_t")
        fxAccentLoc = GLES20.glGetUniformLocation(fxProgram, "u_accent")
        fxCornerLoc = GLES20.glGetUniformLocation(fxProgram, "u_corner")
        fxDirLoc = GLES20.glGetUniformLocation(fxProgram, "u_dir")
        fxFrontLoc = GLES20.glGetUniformLocation(fxProgram, "u_front")
        fxRadiusLoc = GLES20.glGetUniformLocation(fxProgram, "u_radius")

        GLES20.glUseProgram(fxProgram)
        GLES20.glUniform1i(fxTexUnitLoc, 0)
        GLES20.glUseProgram(0)
        return true
    }

    private fun initWakeShaders(): Boolean {
        solidProgram = createProgram(
            ScreenOffShaders.SOLID_VERTEX_SHADER,
            ScreenOffShaders.SOLID_FRAGMENT_SHADER
        )
        wakeProgram = createProgram(
            ScreenOffShaders.BLACKHOLE_VERTEX_SHADER,
            ScreenOffShaders.WAKE_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (solidProgram == 0 || wakeProgram == 0) return false

        solidPosLoc = GLES20.glGetAttribLocation(solidProgram, "a_pos")
        solidProjLoc = GLES20.glGetUniformLocation(solidProgram, "u_proj")
        solidColorLoc = GLES20.glGetUniformLocation(solidProgram, "u_color")

        wkPosLoc = GLES20.glGetAttribLocation(wakeProgram, "a_pos")
        wkProjLoc = GLES20.glGetUniformLocation(wakeProgram, "u_proj")
        wkAnchorLoc = GLES20.glGetUniformLocation(wakeProgram, "u_anchor")
        wkMinDimLoc = GLES20.glGetUniformLocation(wakeProgram, "u_min_dim")
        wkMaxRLoc = GLES20.glGetUniformLocation(wakeProgram, "u_max_r")
        wkTLoc = GLES20.glGetUniformLocation(wakeProgram, "u_t")
        wkModeLoc = GLES20.glGetUniformLocation(wakeProgram, "u_mode")
        wkFeatherLoc = GLES20.glGetUniformLocation(wakeProgram, "u_feather")
        wkAccentLoc = GLES20.glGetUniformLocation(wakeProgram, "u_accent")
        wkCornerLoc = GLES20.glGetUniformLocation(wakeProgram, "u_corner")
        wkDirLoc = GLES20.glGetUniformLocation(wakeProgram, "u_dir")
        wkFrontLoc = GLES20.glGetUniformLocation(wakeProgram, "u_front")
        wkRadiusLoc = GLES20.glGetUniformLocation(wakeProgram, "u_radius")
        wkResLoc = GLES20.glGetUniformLocation(wakeProgram, "u_res")
        wkCollapseLoc = GLES20.glGetUniformLocation(wakeProgram, "u_collapse")
        wkSuctionLoc = GLES20.glGetUniformLocation(wakeProgram, "u_suction")
        wkSwirlLoc = GLES20.glGetUniformLocation(wakeProgram, "u_swirl")
        wkHorizonLoc = GLES20.glGetUniformLocation(wakeProgram, "u_horizon")
        wkGlowLoc = GLES20.glGetUniformLocation(wakeProgram, "u_glow")
        wkBrightnessLoc = GLES20.glGetUniformLocation(wakeProgram, "u_brightness")
        return true
    }

    private fun initShatterShader(): Boolean {
        shatterProgram = createProgram(
            ScreenOffShaders.SHATTER_VERTEX_SHADER,
            ScreenOffShaders.SHATTER_FRAGMENT_SHADER
        )
        GLES20.glReleaseShaderCompiler()
        if (shatterProgram == 0) return false

        shPosLoc = GLES20.glGetAttribLocation(shatterProgram, "a_pos")
        shCenterLoc = GLES20.glGetAttribLocation(shatterProgram, "a_center")
        shRandLoc = GLES20.glGetAttribLocation(shatterProgram, "a_rand")
        shEdgeLoc = GLES20.glGetAttribLocation(shatterProgram, "a_edge")
        shProjLoc = GLES20.glGetUniformLocation(shatterProgram, "u_proj")
        shResLoc = GLES20.glGetUniformLocation(shatterProgram, "u_res")
        shScreenToTexLoc = GLES20.glGetUniformLocation(shatterProgram, "u_screen_to_tex")
        shTexUnitLoc = GLES20.glGetUniformLocation(shatterProgram, "u_texture")
        shAnchorLoc = GLES20.glGetUniformLocation(shatterProgram, "u_anchor")
        shMinDimLoc = GLES20.glGetUniformLocation(shatterProgram, "u_min_dim")
        shMaxRLoc = GLES20.glGetUniformLocation(shatterProgram, "u_max_r")
        shTLoc = GLES20.glGetUniformLocation(shatterProgram, "u_t")
        shAccentLoc = GLES20.glGetUniformLocation(shatterProgram, "u_accent")

        GLES20.glUseProgram(shatterProgram)
        GLES20.glUniform1i(shTexUnitLoc, 0)
        GLES20.glUseProgram(0)

        val anchorY = powerButtonAnchorY()
        val farthest = hypot(
            displayWidth.toFloat(),
            max(anchorY, displayHeight - anchorY)
        )
        val mesh = buildShatterMesh(displayWidth.toFloat(), anchorY, farthest)
        GLES20.glGenBuffers(1, shatterVbo, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, shatterVbo[0])
        GLES20.glBufferData(
            GLES20.GL_ARRAY_BUFFER,
            mesh.capacity() * 4,
            mesh,
            GLES20.GL_STATIC_DRAW
        )
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        shatterVertexCount = mesh.capacity() / SHATTER_STRIDE
        return shatterVbo[0] != 0
    }

    private fun destroyGLShaders() {
        if (texProgram != 0) GLES20.glDeleteProgram(texProgram)
        if (solidProgram != 0) GLES20.glDeleteProgram(solidProgram)
        if (blackholeProgram != 0) GLES20.glDeleteProgram(blackholeProgram)
        if (burnProgram != 0) GLES20.glDeleteProgram(burnProgram)
        if (particleProgram != 0) GLES20.glDeleteProgram(particleProgram)
        if (grainProgram != 0) GLES20.glDeleteProgram(grainProgram)
        if (grainVbo[0] != 0) GLES20.glDeleteBuffers(1, grainVbo, 0)
        if (fxProgram != 0) GLES20.glDeleteProgram(fxProgram)
        if (shatterProgram != 0) GLES20.glDeleteProgram(shatterProgram)
        if (shatterVbo[0] != 0) GLES20.glDeleteBuffers(1, shatterVbo, 0)
        if (wakeProgram != 0) GLES20.glDeleteProgram(wakeProgram)
        checkGlErrors("glDeleteProgram")
    }

    private fun drawScaled(level: Float) {
        val s = scurve(level, 8.0f)
        val w = displayWidth * s
        val h = displayHeight * s
        setQuad(vertexBuffer, (displayWidth - w) * 0.5f, (displayHeight - h) * 0.5f, w, h)
        drawTexturedQuad(s)
    }

    private fun drawIris(level: Float) {
        val feather = max(2.0f, min(displayWidth, displayHeight) * IRIS_FEATHER_FRACTION)
        val halfDiagonal = 0.5f * hypot(displayWidth.toFloat(), displayHeight.toFloat())
        val radius = (halfDiagonal + feather) * level
        setQuad(vertexBuffer, 0f, 0f, displayWidth.toFloat(), displayHeight.toFloat())
        drawTexturedQuad(1.0f, 1.0f, radius, feather)
    }

    private fun drawDesaturate(level: Float) {
        val saturation = smoothstep(DESATURATE_SATURATION_END, 1.0f, level)
        val brightness = smoothstep(0.0f, DESATURATE_FADE_START, level)
        setQuad(vertexBuffer, 0f, 0f, displayWidth.toFloat(), displayHeight.toFloat())
        drawTexturedQuad(brightness, saturation, -1.0f, 0.0f)
    }

    private fun drawShutter(level: Float) {
        val width = displayWidth.toFloat()
        val height = displayHeight.toFloat()
        val userH = if (swapAxes) width else height
        val panel = ceil(userH * 0.5f * (1.0f - level))

        setQuad(vertexBuffer, 0f, 0f, width, height)
        drawTexturedQuad(SHUTTER_MIN_BRIGHTNESS + (1.0f - SHUTTER_MIN_BRIGHTNESS) * level)

        if (panel <= 0.0f) return

        if (swapAxes) {
            setQuad(vertexBuffer, 0f, 0f, panel, height)
            drawSolidQuad(0f, 0f, 0f, 1f)
            setQuad(vertexBuffer, width - panel, 0f, panel, height)
            drawSolidQuad(0f, 0f, 0f, 1f)
        } else {
            setQuad(vertexBuffer, 0f, 0f, width, panel)
            drawSolidQuad(0f, 0f, 0f, 1f)
            setQuad(vertexBuffer, 0f, height - panel, width, panel)
            drawSolidQuad(0f, 0f, 0f, 1f)
        }
    }

    private fun drawBlackhole(level: Float) {
        val t = 1.0f - level.coerceIn(0.0f, 1.0f)
        val collapse = t * (0.65f + 0.35f * t)
        val suction = smoothstep(0.0f, 0.75f, t)
        val swirl = 0.85f * smoothstep(0.0f, 0.85f, t)
        val chroma = 0.025f * sin(t * PI).toFloat()
        val horizon = 0.045f * smoothstep(0.15f, 0.90f, t)
        val glow = 0.25f * sin(t * PI).toFloat() *
                smoothstep(0.0f, 0.20f, t) * (1.0f - smoothstep(0.75f, 0.96f, t))
        val feather = 0.003f * smoothstep(0.0f, 0.05f, t)
        val brightness = 1.0f - smoothstep(0.68f, 0.98f, t)

        val anchorX = displayWidth.toFloat()
        val anchorY = powerButtonAnchorY()
        val minDim = max(1.0f, min(displayWidth, displayHeight).toFloat())

        setQuad(vertexBuffer, 0f, 0f, displayWidth.toFloat(), displayHeight.toFloat())

        GLES20.glUseProgram(blackholeProgram)
        GLES20.glUniformMatrix4fv(bhProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(bhResLoc, displayWidth.toFloat(), displayHeight.toFloat())
        GLES20.glUniformMatrix4fv(bhScreenToTexLoc, 1, false, screenToTexMatrix, 0)
        GLES20.glUniform2f(bhAnchorLoc, anchorX, anchorY)
        GLES20.glUniform1f(bhMinDimLoc, minDim)
        GLES20.glUniform1f(bhMaxRLoc, anchorMaxR(anchorY, minDim))
        GLES20.glUniform1f(bhCollapseLoc, collapse)
        GLES20.glUniform1f(bhSuctionLoc, suction)
        GLES20.glUniform1f(bhSwirlLoc, swirl)
        GLES20.glUniform1f(bhChromaLoc, chroma)
        GLES20.glUniform1f(bhHorizonLoc, horizon)
        GLES20.glUniform1f(bhGlowLoc, glow)
        GLES20.glUniform1f(bhFeatherLoc, feather)
        GLES20.glUniform1f(bhBrightnessLoc, brightness)

        drawFullScreenQuad(bhPosLoc)
    }

    private fun drawBurn(level: Float) {
        val t = 1.0f - level.coerceIn(0.0f, 1.0f)
        val front = -0.28f + 1.6f * t
        val brightness = 1.0f - smoothstep(0.92f, 1.0f, t)

        val anchorX = displayWidth.toFloat()
        val anchorY = powerButtonAnchorY()
        val minDim = max(1.0f, min(displayWidth, displayHeight).toFloat())

        setQuad(vertexBuffer, 0f, 0f, displayWidth.toFloat(), displayHeight.toFloat())

        GLES20.glUseProgram(burnProgram)
        GLES20.glUniformMatrix4fv(burnProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(burnResLoc, displayWidth.toFloat(), displayHeight.toFloat())
        GLES20.glUniformMatrix4fv(burnScreenToTexLoc, 1, false, screenToTexMatrix, 0)
        GLES20.glUniform2f(burnAnchorLoc, anchorX, anchorY)
        GLES20.glUniform1f(burnMinDimLoc, minDim)
        GLES20.glUniform1f(burnMaxRLoc, anchorMaxR(anchorY, minDim))
        GLES20.glUniform1f(burnFrontLoc, front)
        GLES20.glUniform1f(burnTimeLoc, t * 0.4f)
        setAccentUniform(burnAccentLoc)
        GLES20.glUniform1f(burnBrightnessLoc, brightness)

        drawFullScreenQuad(burnPosLoc)
    }

    private fun drawParticle(level: Float) {
        val t = 1.0f - level.coerceIn(0.0f, 1.0f)
        val brightness = 1.0f - smoothstep(0.97f, 1.0f, t)

        val anchorX = displayWidth.toFloat()
        val anchorY = powerButtonAnchorY()
        val minDim = max(1.0f, min(displayWidth, displayHeight).toFloat())
        val up = (displayHeight - anchorY) * PARTICLE_TILT_UP
        val down = anchorY * PARTICLE_TILT_DOWN
        val sRange = max(1.0f, hypot(displayWidth.toFloat(), max(up, down)))
        val drift = 0.16f * minDim

        setQuad(vertexBuffer, 0f, 0f, displayWidth.toFloat(), displayHeight.toFloat())

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texNames[0])

        GLES20.glUseProgram(particleProgram)
        GLES20.glUniformMatrix4fv(ptProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(ptResLoc, displayWidth.toFloat(), displayHeight.toFloat())
        GLES20.glUniformMatrix4fv(ptScreenToTexLoc, 1, false, screenToTexMatrix, 0)
        GLES20.glUniform2f(ptAnchorLoc, anchorX, anchorY)
        GLES20.glUniform2f(ptTiltLoc, PARTICLE_TILT_UP, PARTICLE_TILT_DOWN)
        GLES20.glUniform1f(ptSRangeLoc, sRange)
        GLES20.glUniform1f(ptGrainLoc, grainSize)
        GLES20.glUniform1f(ptMinDimLoc, minDim)
        GLES20.glUniform1f(ptTLoc, t)
        GLES20.glUniform1f(ptBrightnessLoc, brightness)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(ptPosLoc)
        GLES20.glVertexAttribPointer(ptPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)
        GLES20.glDisableVertexAttribArray(ptPosLoc)

        if (grainCount > 0 && t > 0.0f && brightness > 0.0f) {
            GLES20.glUseProgram(grainProgram)
            GLES20.glUniformMatrix4fv(grProjLoc, 1, false, projMatrix, 0)
            GLES20.glUniform2f(grResLoc, displayWidth.toFloat(), displayHeight.toFloat())
            GLES20.glUniformMatrix4fv(grScreenToTexLoc, 1, false, screenToTexMatrix, 0)
            GLES20.glUniform2f(grAnchorLoc, anchorX, anchorY)
            GLES20.glUniform2f(grTiltLoc, PARTICLE_TILT_UP, PARTICLE_TILT_DOWN)
            GLES20.glUniform1f(grSRangeLoc, sRange)
            GLES20.glUniform1f(grGrainLoc, grainSize)
            GLES20.glUniform1f(grMinDimLoc, minDim)
            GLES20.glUniform1f(grTLoc, t)
            GLES20.glUniform1f(grLifeLoc, PARTICLE_LIFE)
            GLES20.glUniform2f(grWindLoc, 0.0f, PARTICLE_LIFT)
            GLES20.glUniform1f(grDriftLoc, drift)
            GLES20.glUniform1f(grBrightnessLoc, brightness)

            GLES20.glEnable(GLES20.GL_BLEND)
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, grainVbo[0])
            GLES20.glEnableVertexAttribArray(grCellLoc)
            GLES20.glVertexAttribPointer(grCellLoc, 2, GLES20.GL_FLOAT, false, 0, 0)
            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, grainCount)
            GLES20.glDisableVertexAttribArray(grCellLoc)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
            GLES20.glDisable(GLES20.GL_BLEND)
        }

        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    private fun drawFx(level: Float) {
        val t = 1.0f - level.coerceIn(0.0f, 1.0f)
        val width = displayWidth.toFloat()
        val height = displayHeight.toFloat()
        val anchorY = powerButtonAnchorY()
        val minDim = max(1.0f, min(width, height))

        setQuad(vertexBuffer, 0f, 0f, width, height)

        GLES20.glUseProgram(fxProgram)
        GLES20.glUniformMatrix4fv(fxProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(fxResLoc, width, height)
        GLES20.glUniformMatrix4fv(fxScreenToTexLoc, 1, false, screenToTexMatrix, 0)
        GLES20.glUniform2f(fxAnchorLoc, width, anchorY)
        GLES20.glUniform1f(fxMinDimLoc, minDim)
        GLES20.glUniform1f(fxMaxRLoc, anchorMaxR(anchorY, minDim))
        GLES20.glUniform1f(fxTLoc, t)
        setAccentUniform(fxAccentLoc)

        if (style == STYLE_PEEL) {
            val cornerY = if (anchorY >= height * 0.5f) height else 0f
            val dx = -width
            val dy = height - 2f * cornerY
            val span = max(1.0f, hypot(dx, dy))
            val radius = max(2.0f, PEEL_RADIUS_FRACTION * minDim)
            val start = -2.5f * radius - 1.0f
            GLES20.glUniform2f(fxCornerLoc, width, cornerY)
            GLES20.glUniform2f(fxDirLoc, dx / span, dy / span)
            GLES20.glUniform1f(fxRadiusLoc, radius)
            GLES20.glUniform1f(fxFrontLoc, start + (span + radius + 1.0f - start) * t)
        }

        drawFullScreenQuad(fxPosLoc)
    }

    private fun drawWake(level: Float) {
        when (style) {
            STYLE_CRT -> drawWakeCrt(level)
            STYLE_SHUTTER -> drawWakeShutter(level)
            STYLE_IRIS -> drawWakeMask(WAKE_MODE_IRIS, level)
            STYLE_BLACKHOLE -> drawWakeMask(WAKE_MODE_HOLE, level)
            STYLE_PEEL -> drawWakeMask(WAKE_MODE_PEEL, level)
            STYLE_RIPPLE -> drawWakeMask(WAKE_MODE_RIPPLE, level)
        }
    }

    private fun drawWakeCrt(level: Float) {
        if (level < HSTRETCH_DURATION) {
            val ag = scurve(1.0f - (level / HSTRETCH_DURATION), 8.0f)
            if (ag < 1.0f) {
                setHStretchQuad(ag)
                val c = 1.0f - ag * 0.75f
                drawSolidQuad(c, c, c, 1.0f)
            }
        } else {
            val ag = scurve(1.0f - ((level - HSTRETCH_DURATION) / VSTRETCH_DURATION), 8.0f)
            val userW = (if (swapAxes) displayHeight else displayWidth).toFloat()
            val userH = (if (swapAxes) displayWidth else displayHeight).toFloat()
            setCenteredUserQuad(userW, max(1.0f, userH - (userH * ag)))
            drawSolidQuad(ag, ag, ag, ag)
        }
    }

    private fun drawWakeShutter(level: Float) {
        val width = displayWidth.toFloat()
        val height = displayHeight.toFloat()
        val panel = ceil((if (swapAxes) width else height) * 0.5f * (1.0f - level))
        val dim = 1.0f - (SHUTTER_MIN_BRIGHTNESS + (1.0f - SHUTTER_MIN_BRIGHTNESS) * level)

        if (swapAxes) {
            setQuad(vertexBuffer, panel, 0f, width - 2f * panel, height)
        } else {
            setQuad(vertexBuffer, 0f, panel, width, height - 2f * panel)
        }
        drawSolidQuad(0f, 0f, 0f, dim)
    }

    private fun drawWakeMask(mode: Float, level: Float) {
        val width = displayWidth.toFloat()
        val height = displayHeight.toFloat()
        val minDim = max(1.0f, min(width, height))
        val anchorY = powerButtonAnchorY()
        val t = 1.0f - level

        setQuad(vertexBuffer, 0f, 0f, width, height)

        GLES20.glUseProgram(wakeProgram)
        GLES20.glUniformMatrix4fv(wkProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(wkResLoc, width, height)
        GLES20.glUniform1f(wkMinDimLoc, minDim)
        GLES20.glUniform1f(wkMaxRLoc, anchorMaxR(anchorY, minDim))
        GLES20.glUniform1f(wkTLoc, t)
        GLES20.glUniform1f(wkModeLoc, mode)
        setAccentUniform(wkAccentLoc)

        when (mode) {
            WAKE_MODE_IRIS -> {
                val feather = max(2.0f, minDim * IRIS_FEATHER_FRACTION)
                GLES20.glUniform2f(wkAnchorLoc, width * 0.5f, height * 0.5f)
                GLES20.glUniform1f(wkFeatherLoc, feather)
                GLES20.glUniform1f(
                    wkFrontLoc,
                    (0.5f * hypot(width, height) + feather) * level
                )
            }

            WAKE_MODE_PEEL -> {
                val cornerY = if (anchorY >= height * 0.5f) height else 0f
                val dx = -width
                val dy = height - 2f * cornerY
                val span = max(1.0f, hypot(dx, dy))
                val radius = max(2.0f, PEEL_RADIUS_FRACTION * minDim)
                val start = -2.5f * radius - 1.0f
                GLES20.glUniform2f(wkAnchorLoc, width, anchorY)
                GLES20.glUniform2f(wkCornerLoc, width, cornerY)
                GLES20.glUniform2f(wkDirLoc, dx / span, dy / span)
                GLES20.glUniform1f(wkRadiusLoc, radius)
                GLES20.glUniform1f(wkFrontLoc, start + (span + radius + 1.0f - start) * t)
            }

            WAKE_MODE_HOLE -> {
                GLES20.glUniform2f(wkAnchorLoc, width, anchorY)
                GLES20.glUniform1f(wkCollapseLoc, t * (0.65f + 0.35f * t))
                GLES20.glUniform1f(wkSuctionLoc, smoothstep(0.0f, 0.75f, t))
                GLES20.glUniform1f(wkSwirlLoc, 0.85f * smoothstep(0.0f, 0.85f, t))
                GLES20.glUniform1f(wkHorizonLoc, 0.045f * smoothstep(0.15f, 0.90f, t))
                GLES20.glUniform1f(
                    wkGlowLoc,
                    0.25f * sin(t * PI).toFloat() *
                            smoothstep(0.0f, 0.20f, t) * (1.0f - smoothstep(0.75f, 0.96f, t))
                )
                GLES20.glUniform1f(wkFeatherLoc, 0.003f * smoothstep(0.0f, 0.05f, t))
                GLES20.glUniform1f(wkBrightnessLoc, 1.0f - smoothstep(0.68f, 0.98f, t))
            }

            else -> GLES20.glUniform2f(wkAnchorLoc, width, anchorY)
        }

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(wkPosLoc)
        GLES20.glVertexAttribPointer(wkPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)

        GLES20.glDisableVertexAttribArray(wkPosLoc)
        GLES20.glUseProgram(0)
    }

    private fun drawShatter(level: Float) {
        val t = 1.0f - level.coerceIn(0.0f, 1.0f)
        val anchorY = powerButtonAnchorY()
        val minDim = max(1.0f, min(displayWidth, displayHeight).toFloat())

        GLES20.glUseProgram(shatterProgram)
        GLES20.glUniformMatrix4fv(shProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform2f(shResLoc, displayWidth.toFloat(), displayHeight.toFloat())
        GLES20.glUniformMatrix4fv(shScreenToTexLoc, 1, false, screenToTexMatrix, 0)
        GLES20.glUniform2f(shAnchorLoc, displayWidth.toFloat(), anchorY)
        GLES20.glUniform1f(shMinDimLoc, minDim)
        GLES20.glUniform1f(shMaxRLoc, anchorMaxR(anchorY, minDim))
        GLES20.glUniform1f(shTLoc, t)
        setAccentUniform(shAccentLoc)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texNames[0])

        val stride = SHATTER_STRIDE * 4
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, shatterVbo[0])
        GLES20.glEnableVertexAttribArray(shPosLoc)
        GLES20.glVertexAttribPointer(shPosLoc, 2, GLES20.GL_FLOAT, false, stride, 0)
        GLES20.glEnableVertexAttribArray(shCenterLoc)
        GLES20.glVertexAttribPointer(shCenterLoc, 2, GLES20.GL_FLOAT, false, stride, 8)
        GLES20.glEnableVertexAttribArray(shRandLoc)
        GLES20.glVertexAttribPointer(shRandLoc, 2, GLES20.GL_FLOAT, false, stride, 16)
        GLES20.glEnableVertexAttribArray(shEdgeLoc)
        GLES20.glVertexAttribPointer(shEdgeLoc, 3, GLES20.GL_FLOAT, false, stride, 24)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, shatterVertexCount)

        GLES20.glDisableVertexAttribArray(shPosLoc)
        GLES20.glDisableVertexAttribArray(shCenterLoc)
        GLES20.glDisableVertexAttribArray(shRandLoc)
        GLES20.glDisableVertexAttribArray(shEdgeLoc)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    private fun drawVStretch(stretch: Float) {
        val ar = scurve(stretch, 7.5f)
        val ag = scurve(stretch, 8.0f)
        val ab = scurve(stretch, 8.5f)

        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)

        setVStretchQuad(ar)
        GLES20.glColorMask(true, false, false, true)
        drawTexturedQuad(1.0f)

        setVStretchQuad(ag)
        GLES20.glColorMask(false, true, false, true)
        drawTexturedQuad(1.0f)

        setVStretchQuad(ab)
        GLES20.glColorMask(false, false, true, true)
        drawTexturedQuad(1.0f)

        GLES20.glColorMask(true, true, true, true)

        drawSolidQuad(ag, ag, ag, 1.0f)

        GLES20.glDisable(GLES20.GL_BLEND)
    }

    private fun drawHStretch(stretch: Float) {
        val ag = scurve(stretch, 8.0f)

        if (stretch < 1.0f) {
            setHStretchQuad(ag)
            val c = 1.0f - ag * 0.75f
            drawSolidQuad(c, c, c, 1.0f)
        }
    }

    private fun drawTexturedQuad(brightness: Float) {
        drawTexturedQuad(brightness, 1.0f, -1.0f, 0.0f)
    }

    private fun drawTexturedQuad(
        brightness: Float,
        saturation: Float,
        irisRadius: Float,
        irisFeather: Float
    ) {
        GLES20.glUseProgram(texProgram)
        GLES20.glUniformMatrix4fv(texProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniformMatrix4fv(texMatrixLoc, 1, false, texMatrix, 0)
        GLES20.glUniform1f(brightnessLoc, brightness)
        GLES20.glUniform1f(saturationLoc, saturation)
        GLES20.glUniform2f(irisCenterLoc, displayWidth * 0.5f, displayHeight * 0.5f)
        GLES20.glUniform1f(irisRadiusLoc, irisRadius)
        GLES20.glUniform1f(irisFeatherLoc, irisFeather)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texNames[0])

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        vertexBuffer.position(0)
        texCoordBuffer.position(0)
        GLES20.glEnableVertexAttribArray(texPosLoc)
        GLES20.glVertexAttribPointer(texPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)
        GLES20.glEnableVertexAttribArray(texUvLoc)
        GLES20.glVertexAttribPointer(texUvLoc, 2, GLES20.GL_FLOAT, false, 0, texCoordBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)

        GLES20.glDisableVertexAttribArray(texPosLoc)
        GLES20.glDisableVertexAttribArray(texUvLoc)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    private fun drawSolidQuad(r: Float, g: Float, b: Float, a: Float) {
        GLES20.glUseProgram(solidProgram)
        GLES20.glUniformMatrix4fv(solidProjLoc, 1, false, projMatrix, 0)
        GLES20.glUniform4f(solidColorLoc, r, g, b, a)

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(solidPosLoc)
        GLES20.glVertexAttribPointer(solidPosLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)

        GLES20.glDisableVertexAttribArray(solidPosLoc)
        GLES20.glUseProgram(0)
    }

    private fun drawFullScreenQuad(posLoc: Int) {
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texNames[0])

        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        vertexBuffer.position(0)
        GLES20.glEnableVertexAttribArray(posLoc)
        GLES20.glVertexAttribPointer(posLoc, 2, GLES20.GL_FLOAT, false, 0, vertexBuffer)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_FAN, 0, 4)

        GLES20.glDisableVertexAttribArray(posLoc)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)
        GLES20.glUseProgram(0)
    }

    private fun setAccentUniform(location: Int) {
        GLES20.glUniform3f(
            location,
            Color.red(accentColor) / 255f,
            Color.green(accentColor) / 255f,
            Color.blue(accentColor) / 255f
        )
    }

    private fun setVStretchQuad(a: Float) {
        val userW = (if (swapAxes) displayHeight else displayWidth).toFloat()
        val userH = (if (swapAxes) displayWidth else displayHeight).toFloat()
        setCenteredUserQuad(userW + (userW * a), userH - (userH * a))
    }

    private fun setHStretchQuad(a: Float) {
        val userW = (if (swapAxes) displayHeight else displayWidth).toFloat()
        setCenteredUserQuad(2 * userW * (1.0f - a), 1.0f)
    }

    private fun setCenteredUserQuad(userExtentW: Float, userExtentH: Float) {
        val w = if (swapAxes) userExtentH else userExtentW
        val h = if (swapAxes) userExtentW else userExtentH
        setQuad(vertexBuffer, (displayWidth - w) * 0.5f, (displayHeight - h) * 0.5f, w, h)
    }

    private fun powerButtonAnchorY(): Float =
        if (powerButtonY >= 0f) powerButtonY
        else displayHeight * (1.0f - DEFAULT_POWER_BUTTON_Y_FRACTION)

    private fun anchorMaxR(anchorY: Float, minDim: Float): Float {
        val maxDy = max(anchorY, displayHeight - anchorY)
        return max(1.0f, hypot(displayWidth.toFloat(), maxDy) / minDim)
    }

    private fun resolveAccentColor(context: Context): Int = try {
        val activityManagerInternal = findClass(
            "android.app.ActivityManagerInternal",
            suppressError = true
        )?.let { amiClass ->
            findClass("com.android.server.LocalServices", suppressError = true)
                .callStaticMethod("getService", amiClass)
        }
        val userContext = activityManagerInternal
            ?.callMethod("getCurrentUserId")
            ?.let { userId ->
                context.callMethod(
                    "createContextAsUser",
                    UserHandle::class.java.callStaticMethod("of", userId),
                    0
                ) as? Context
            } ?: context

        userContext.getColor(android.R.color.system_accent1_500) or 0xFF000000.toInt()
    } catch (_: Throwable) {
        DEFAULT_ACCENT_COLOR
    }

    @SuppressLint("DiscouragedApi")
    private fun resolvePowerButtonY(context: Context, displayInfo: Any) {
        if (cachedPowerButtonDisplayHeight == displayHeight && powerButtonY >= 0f) return

        var yFromTop = displayHeight * DEFAULT_POWER_BUTTON_Y_FRACTION

        if (displayId == Display.DEFAULT_DISPLAY) {
            try {
                val sysUiRes = context.packageManager.getResourcesForApplication(SYSTEMUI_PACKAGE)
                val resId = sysUiRes.getIdentifier(
                    "physical_power_button_center_screen_location_y",
                    "dimen",
                    SYSTEMUI_PACKAGE
                )
                if (resId != 0) {
                    val dimenPx = sysUiRes.getDimension(resId) * getResolutionScale(displayInfo)
                    if (dimenPx > displayHeight * 0.05f && dimenPx < displayHeight * 0.95f) {
                        yFromTop = dimenPx
                    }
                }
            } catch (_: Throwable) {
            }
        }

        powerButtonY = displayHeight - yFromTop
        cachedPowerButtonDisplayHeight = displayHeight
    }

    private fun getResolutionScale(displayInfo: Any): Float {
        var maxPhysicalHeight = 0
        (displayInfo.getField("supportedModes") as? Array<*>)?.forEach { mode ->
            if (mode is Display.Mode) {
                maxPhysicalHeight = max(
                    maxPhysicalHeight,
                    max(mode.physicalWidth, mode.physicalHeight)
                )
            }
        }
        val naturalLong = max(displayWidth, displayHeight)
        if (maxPhysicalHeight <= 0 || naturalLong >= maxPhysicalHeight) return 1.0f
        return naturalLong.toFloat() / maxPhysicalHeight
    }

    companion object {
        const val STYLE_NONE = 0
        const val STYLE_CRT = 1
        const val STYLE_SCALE = 2
        const val STYLE_IRIS = 3
        const val STYLE_DESATURATE = 4
        const val STYLE_SHUTTER = 5
        const val STYLE_BLACKHOLE = 6
        const val STYLE_BURN = 7
        const val STYLE_PARTICLE = 8
        const val STYLE_SHATTER = 9
        const val STYLE_NEON = 10
        const val STYLE_HALFTONE = 11
        const val STYLE_FLASH = 12
        const val STYLE_THERMAL = 13
        const val STYLE_PEEL = 14
        const val STYLE_RIPPLE = 15

        private const val WAKE_MODE_IRIS = 0f
        private const val WAKE_MODE_HOLE = 1f
        private const val WAKE_MODE_PEEL = 2f
        private const val WAKE_MODE_RIPPLE = 3f
        private val WAKE_STYLES = setOf(
            STYLE_CRT,
            STYLE_IRIS,
            STYLE_SHUTTER,
            STYLE_BLACKHOLE,
            STYLE_PEEL,
            STYLE_RIPPLE
        )

        fun supportsWake(style: Int): Boolean = style in WAKE_STYLES

        private const val HSTRETCH_DURATION = 0.5f
        private const val VSTRETCH_DURATION = 1.0f - HSTRETCH_DURATION
        private const val DEJANK_FRAMES = 3
        private const val DESATURATE_SATURATION_END = 0.35f
        private const val DESATURATE_FADE_START = 0.65f
        private const val IRIS_FEATHER_FRACTION = 0.03f
        private const val SHUTTER_MIN_BRIGHTNESS = 0.6f
        private const val DEFAULT_POWER_BUTTON_Y_FRACTION = 0.38f
        private const val DEFAULT_ACCENT_COLOR = 0xFFFF6E40.toInt()
        private const val PARTICLE_GRAIN_DIVISOR = 216f
        private const val PARTICLE_LIFE = 0.22f
        private const val PARTICLE_TILT_UP = 0.75f
        private const val PARTICLE_TILT_DOWN = 1.35f
        private const val PARTICLE_LIFT = 0.7f
        private const val SHATTER_RINGS = 8
        private const val SHATTER_SECTORS = 16
        private const val SHATTER_STRIDE = 9
        private const val PEEL_RADIUS_FRACTION = 0.07f

        private fun fxFragmentShader(style: Int): String? = when (style) {
            STYLE_NEON -> ScreenOffShaders.NEON_FRAGMENT_SHADER
            STYLE_HALFTONE -> ScreenOffShaders.HALFTONE_FRAGMENT_SHADER
            STYLE_FLASH -> ScreenOffShaders.FLASH_FRAGMENT_SHADER
            STYLE_THERMAL -> ScreenOffShaders.THERMAL_FRAGMENT_SHADER
            STYLE_PEEL -> ScreenOffShaders.PEEL_FRAGMENT_SHADER
            STYLE_RIPPLE -> ScreenOffShaders.RIPPLE_FRAGMENT_SHADER
            else -> null
        }

        private fun loadShader(type: Int, source: String): Int {
            var shader = GLES20.glCreateShader(type)
            if (shader == 0) {
                log(this, "glCreateShader failed for type $type")
                return 0
            }
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)

            val compiled = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
            if (compiled[0] == 0) {
                log(this, "Could not compile shader $type: ${GLES20.glGetShaderInfoLog(shader)}")
                GLES20.glDeleteShader(shader)
                shader = 0
            }
            return shader
        }

        private fun createProgram(vertexSource: String, fragmentSource: String): Int {
            val vertexShader = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource)
            val fragmentShader = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
            if (vertexShader == 0 || fragmentShader == 0) {
                if (vertexShader != 0) GLES20.glDeleteShader(vertexShader)
                if (fragmentShader != 0) GLES20.glDeleteShader(fragmentShader)
                return 0
            }

            var program = GLES20.glCreateProgram()
            GLES20.glAttachShader(program, vertexShader)
            GLES20.glAttachShader(program, fragmentShader)
            GLES20.glLinkProgram(program)
            GLES20.glDeleteShader(vertexShader)
            GLES20.glDeleteShader(fragmentShader)

            val linked = IntArray(1)
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
            if (linked[0] == 0) {
                log(this, "Could not link program: ${GLES20.glGetProgramInfoLog(program)}")
                GLES20.glDeleteProgram(program)
                program = 0
            }
            return program
        }

        private fun buildShatterMesh(cx: Float, cy: Float, farthest: Float): FloatBuffer {
            val sectors = SHATTER_SECTORS
            val rings = SHATTER_RINGS
            val vx = FloatArray((rings + 1) * sectors)
            val vy = FloatArray((rings + 1) * sectors)

            for (k in 1..rings) {
                for (j in 0 until sectors) {
                    val outer = k == rings
                    val angleJitter = if (outer) 0f else (hash01(k, j, 1) - 0.5f) * 0.6f
                    val radius = if (outer) {
                        1.25f * farthest
                    } else {
                        (k.toFloat() / rings).pow(1.6f) *
                                (1f + (hash01(k, j, 2) - 0.5f) * 0.16f) * farthest
                    }
                    val angle = (j + angleJitter) * 2.0 * PI / sectors
                    vx[k * sectors + j] = cx + radius * cos(angle).toFloat()
                    vy[k * sectors + j] = cy + radius * sin(angle).toFloat()
                }
            }

            val triangles = sectors * (2 * rings - 1)
            val mesh = createNativeFloatBuffer(triangles * 3 * SHATTER_STRIDE)
            var shard = 0

            for (j in 0 until sectors) {
                val b = sectors + j
                val c = sectors + (j + 1) % sectors
                putShard(mesh, cx, cy, vx[b], vy[b], vx[c], vy[c], shard++)
            }

            for (k in 1 until rings) {
                for (j in 0 until sectors) {
                    val a = k * sectors + j
                    val b = k * sectors + (j + 1) % sectors
                    val c = (k + 1) * sectors + (j + 1) % sectors
                    val d = (k + 1) * sectors + j
                    if (hash01(k, j, 3) < 0.5f) {
                        putShard(mesh, vx[a], vy[a], vx[b], vy[b], vx[c], vy[c], shard++)
                        putShard(mesh, vx[a], vy[a], vx[c], vy[c], vx[d], vy[d], shard++)
                    } else {
                        putShard(mesh, vx[a], vy[a], vx[b], vy[b], vx[d], vy[d], shard++)
                        putShard(mesh, vx[b], vy[b], vx[c], vy[c], vx[d], vy[d], shard++)
                    }
                }
            }

            mesh.position(0)
            return mesh
        }

        private fun putShard(
            mesh: FloatBuffer,
            ax: Float,
            ay: Float,
            bx: Float,
            by: Float,
            cx: Float,
            cy: Float,
            shard: Int
        ) {
            val mx = (ax + bx + cx) / 3f
            val my = (ay + by + cy) / 3f
            val r0 = hash01(shard, 7, 4)
            val r1 = hash01(shard, 11, 5)
            val area2 = abs((bx - ax) * (cy - ay) - (by - ay) * (cx - ax))
            val ha = area2 / max(hypot(cx - bx, cy - by), 0.001f)
            val hb = area2 / max(hypot(ax - cx, ay - cy), 0.001f)
            val hc = area2 / max(hypot(bx - ax, by - ay), 0.001f)
            mesh.put(ax).put(ay).put(mx).put(my).put(r0).put(r1).put(ha).put(0f).put(0f)
            mesh.put(bx).put(by).put(mx).put(my).put(r0).put(r1).put(0f).put(hb).put(0f)
            mesh.put(cx).put(cy).put(mx).put(my).put(r0).put(r1).put(0f).put(0f).put(hc)
        }

        private fun hash01(a: Int, b: Int, c: Int): Float {
            var h = (a * 73856093) xor (b * 19349663) xor (c * 83492791)
            h = h xor (h ushr 13)
            h *= 0x5bd1e995
            h = h xor (h ushr 15)
            return (h and 0xFFFFFF) / 0x1000000.toFloat()
        }

        private fun scurve(value: Float, s: Float): Float {
            val x = value - 0.5f
            val y = sigmoid(x, s) - 0.5f
            val v = sigmoid(0.5f, s) - 0.5f
            return y / v * 0.5f + 0.5f
        }

        private fun sigmoid(x: Float, s: Float): Float = 1.0f / (1.0f + exp(-x * s))

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0f, 1.0f)
            return t * t * (3.0f - 2.0f * t)
        }

        private fun setQuad(vtx: FloatBuffer, x: Float, y: Float, w: Float, h: Float) {
            vtx.put(0, x)
            vtx.put(1, y)
            vtx.put(2, x)
            vtx.put(3, y + h)
            vtx.put(4, x + w)
            vtx.put(5, y + h)
            vtx.put(6, x + w)
            vtx.put(7, y)
        }

        private fun checkGlErrors(func: String): Boolean {
            var hadError = false
            var error = GLES20.glGetError()
            while (error != GLES20.GL_NO_ERROR) {
                log(this, "$func failed: error $error")
                hadError = true
                error = GLES20.glGetError()
            }
            return hadError
        }

        private fun createNativeFloatBuffer(size: Int): FloatBuffer =
            ByteBuffer.allocateDirect(size * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
    }
}
