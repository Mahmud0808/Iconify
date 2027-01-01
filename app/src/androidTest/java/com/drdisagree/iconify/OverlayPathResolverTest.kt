package com.drdisagree.iconify

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.drdisagree.iconify.data.common.OverlayPathResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OverlayPathResolverTest {
    private val legacy = "/system/product/overlay"
    private val product = "/product/overlay"
    private val probe = "IconifyComponentAMGC.apk"

    @Test
    fun legacyLayoutIsPreserved() {
        val files = setOf("$legacy/$probe")
        assertEquals(legacy, OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(legacy, OverlayPathResolver.runtimeDirectory(files::contains))
    }

    @Test
    fun splitProductLayoutIsRecognized() {
        val files = setOf("$product/$probe", "$legacy/AndroidBlackTheme.apk")
        assertEquals(product, OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(product, OverlayPathResolver.runtimeDirectory(files::contains))
    }

    @Test
    fun legacyLayoutWinsWhenBothPathsExist() {
        val files = setOf("$legacy/$probe", "$product/$probe")
        assertEquals(legacy, OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(legacy, OverlayPathResolver.runtimeDirectory(files::contains))
    }

    @Test
    fun missingProbeDoesNotCountAsInstalled() {
        val files = setOf("$legacy/AndroidBlackTheme.apk", "$product/OtherOverlay.apk")
        assertNull(OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(legacy, OverlayPathResolver.runtimeDirectory(files::contains))
    }

    @Test
    fun pathIsReevaluatedAfterInstallation() {
        val files = mutableSetOf<String>()
        assertNull(OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(legacy, OverlayPathResolver.runtimeDirectory(files::contains))
        files.add("$product/$probe")
        assertEquals(product, OverlayPathResolver.installedDirectory(files::contains))
        assertEquals(product, OverlayPathResolver.runtimeDirectory(files::contains))
    }
}
