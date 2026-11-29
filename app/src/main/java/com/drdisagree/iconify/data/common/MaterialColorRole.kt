package com.drdisagree.iconify.data.common

import android.os.Build
import androidx.annotation.StringRes
import com.drdisagree.iconify.R

enum class MaterialColorRole(
    val id: String,
    val group: MaterialColorGroup,
    @param:StringRes val label: Int,
    private val lightFallback: String,
    private val darkFallback: String
) {
    PRIMARY("primary", MaterialColorGroup.PRIMARY, R.string.material_role_primary, "system_accent1_600", "system_accent1_200"),
    ON_PRIMARY("on_primary", MaterialColorGroup.PRIMARY, R.string.material_role_on_primary, "system_accent1_0", "system_accent1_800"),
    PRIMARY_CONTAINER("primary_container", MaterialColorGroup.PRIMARY, R.string.material_role_primary_container, "system_accent1_100", "system_accent1_700"),
    ON_PRIMARY_CONTAINER("on_primary_container", MaterialColorGroup.PRIMARY, R.string.material_role_on_primary_container, "system_accent1_900", "system_accent1_100"),
    SECONDARY("secondary", MaterialColorGroup.SECONDARY, R.string.material_role_secondary, "system_accent2_600", "system_accent2_200"),
    ON_SECONDARY("on_secondary", MaterialColorGroup.SECONDARY, R.string.material_role_on_secondary, "system_accent2_0", "system_accent2_800"),
    SECONDARY_CONTAINER("secondary_container", MaterialColorGroup.SECONDARY, R.string.material_role_secondary_container, "system_accent2_100", "system_accent2_700"),
    ON_SECONDARY_CONTAINER("on_secondary_container", MaterialColorGroup.SECONDARY, R.string.material_role_on_secondary_container, "system_accent2_900", "system_accent2_100"),
    TERTIARY("tertiary", MaterialColorGroup.TERTIARY, R.string.material_role_tertiary, "system_accent3_600", "system_accent3_200"),
    ON_TERTIARY("on_tertiary", MaterialColorGroup.TERTIARY, R.string.material_role_on_tertiary, "system_accent3_0", "system_accent3_800"),
    TERTIARY_CONTAINER("tertiary_container", MaterialColorGroup.TERTIARY, R.string.material_role_tertiary_container, "system_accent3_100", "system_accent3_700"),
    ON_TERTIARY_CONTAINER("on_tertiary_container", MaterialColorGroup.TERTIARY, R.string.material_role_on_tertiary_container, "system_accent3_900", "system_accent3_100"),
    SURFACE("surface", MaterialColorGroup.SURFACE, R.string.material_role_surface, "system_neutral1_10", "system_neutral1_900"),
    ON_SURFACE("on_surface", MaterialColorGroup.SURFACE, R.string.material_role_on_surface, "system_neutral1_900", "system_neutral1_100"),
    SURFACE_VARIANT("surface_variant", MaterialColorGroup.SURFACE, R.string.material_role_surface_variant, "system_neutral2_100", "system_neutral2_700"),
    ON_SURFACE_VARIANT("on_surface_variant", MaterialColorGroup.SURFACE, R.string.material_role_on_surface_variant, "system_neutral2_700", "system_neutral2_200"),
    SURFACE_CONTAINER_LOWEST("surface_container_lowest", MaterialColorGroup.SURFACE, R.string.material_role_surface_container_lowest, "system_neutral1_0", "system_neutral1_1000"),
    SURFACE_CONTAINER_LOW("surface_container_low", MaterialColorGroup.SURFACE, R.string.material_role_surface_container_low, "system_neutral1_50", "system_neutral1_900"),
    SURFACE_CONTAINER("surface_container", MaterialColorGroup.SURFACE, R.string.material_role_surface_container, "system_neutral1_100", "system_neutral1_800"),
    SURFACE_CONTAINER_HIGH("surface_container_high", MaterialColorGroup.SURFACE, R.string.material_role_surface_container_high, "system_neutral2_100", "system_neutral2_800"),
    SURFACE_CONTAINER_HIGHEST("surface_container_highest", MaterialColorGroup.SURFACE, R.string.material_role_surface_container_highest, "system_neutral2_200", "system_neutral2_700");

    fun resourceNames(dark: Boolean): List<String> = listOfNotNull(
        "system_${id}_${if (dark) "dark" else "light"}".takeIf {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        },
        if (dark) darkFallback else lightFallback
    )
}
