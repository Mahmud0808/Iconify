package com.drdisagree.iconify.data.common

import androidx.annotation.StringRes
import com.drdisagree.iconify.R

enum class MaterialColorGroup(@param:StringRes val label: Int) {
    PRIMARY(R.string.material_group_primary),
    SECONDARY(R.string.material_group_secondary),
    TERTIARY(R.string.material_group_tertiary),
    SURFACE(R.string.material_group_surface)
}
