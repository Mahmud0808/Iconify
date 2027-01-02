package com.drdisagree.iconify

import android.graphics.Canvas
import android.graphics.Color
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.drdisagree.iconify.xposed.modules.statusbar.StatusbarBackgroundDrawable
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatusbarBackgroundTest {
    @Test
    fun sameDrawableCenterCropsAfterHeightAndOrientationChanges() {
        val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources
        val source = createBitmap(8, 8)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                source.setPixel(x, y, Color.rgb(x * 32, y * 32, 0))
            }
        }
        val background = StatusbarBackgroundDrawable(source.toDrawable(resources))

        fun checkCrop(width: Int, height: Int) {
            val output = createBitmap(width, height)
            background.setBounds(0, 0, width, height)
            background.draw(Canvas(output))
            val left = (source.width - width) / 2
            val top = (source.height - height) / 2
            for (y in 0 until height) {
                for (x in 0 until width) {
                    assertEquals(source.getPixel(left + x, top + y), output.getPixel(x, y))
                }
            }
        }

        checkCrop(8, 2)
        checkCrop(8, 4)
        checkCrop(4, 8)
    }
}
