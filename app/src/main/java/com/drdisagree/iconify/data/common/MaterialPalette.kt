package com.drdisagree.iconify.data.common

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.content.res.Resources
import androidx.core.graphics.toColorInt
import java.util.concurrent.ConcurrentHashMap

object MaterialPalette {

    const val SYSTEM = "system"
    const val INHERIT = "inherit"
    private const val ROLE_PREFIX = "@"

    fun roleValue(role: MaterialColorRole): String = ROLE_PREFIX + role.id

    fun roleOf(value: String?): MaterialColorRole? {
        if (value == null || !value.startsWith(ROLE_PREFIX)) return null
        val id = value.removePrefix(ROLE_PREFIX)
        return MaterialColorRole.entries.firstOrNull { it.id == id }
    }

    fun isCustom(value: String?): Boolean = value?.startsWith("#") == true

    fun isDark(resources: Resources): Boolean =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun effectiveValue(darkValue: String, lightValue: String, dark: Boolean): String =
        if (dark || lightValue == INHERIT) darkValue else lightValue

    private val resourceIds = ConcurrentHashMap<String, Int>()

    @SuppressLint("DiscouragedApi")
    private fun resourceId(role: MaterialColorRole, dark: Boolean): Int =
        resourceIds.getOrPut("${role.id}_$dark") {
            val system = Resources.getSystem()
            role.resourceNames(dark).firstNotNullOfOrNull { name ->
                system.getIdentifier(name, "color", "android").takeIf { it != 0 }
            } ?: 0
        }

    fun resolve(resources: Resources, role: MaterialColorRole, dark: Boolean): Int? {
        val id = resourceId(role, dark).takeIf { it != 0 } ?: return null
        return runCatching { resources.getColor(id, null) }.getOrNull()
    }

    fun resolveValue(resources: Resources, value: String?, dark: Boolean): Int? {
        if (value == null || value == SYSTEM || value == INHERIT) return null
        roleOf(value)?.let { return resolve(resources, it, dark) }
        return runCatching { value.toColorInt() }.getOrNull()
    }
}
