package com.drdisagree.iconify.data.common

/** Resolves installed overlays independently of the module's on-disk layout. */
object OverlayPathResolver {
    private const val LEGACY_DIRECTORY = "/system/product/overlay"
    private const val PRODUCT_DIRECTORY = "/product/overlay"
    private const val PROBE_APK = "IconifyComponentAMGC.apk"

    fun installedDirectory(fileExists: (String) -> Boolean): String? = when {
        fileExists("$LEGACY_DIRECTORY/$PROBE_APK") -> LEGACY_DIRECTORY
        fileExists("$PRODUCT_DIRECTORY/$PROBE_APK") -> PRODUCT_DIRECTORY
        else -> null
    }

    fun runtimeDirectory(fileExists: (String) -> Boolean): String =
        installedDirectory(fileExists) ?: LEGACY_DIRECTORY
}
