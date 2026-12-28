package com.omnivault.explorer.core

/**
 * Pure-Kotlin responsive layout & accessibility constants for phones, foldables,
 * tablets, and Android TV displays (zero Android framework deps).
 */
enum class WindowWidthClass {
    COMPACT,  // < 600dp (phones)
    MEDIUM,   // 600..839dp (small tablets, foldables unfolded)
    EXPANDED  // >= 840dp (tablets, desktops, TVs)
}

object ResponsiveLayout {
    const val MIN_TOUCH_TARGET_DP = 48
    const val STREAMING_BUFFER_BYTES = 64 * 1024 // 64 KB bounded buffer across file/vault/backup I/O
    const val ANALYZER_MAX_DIRS = 12_000
    const val ANALYZER_MAX_FILES = 40_000

    fun widthClass(widthDp: Int): WindowWidthClass = when {
        widthDp >= 840 -> WindowWidthClass.EXPANDED
        widthDp >= 600 -> WindowWidthClass.MEDIUM
        else -> WindowWidthClass.COMPACT
    }

    fun gridColumns(widthDp: Int): Int = when (widthClass(widthDp)) {
        WindowWidthClass.COMPACT -> 2
        WindowWidthClass.MEDIUM -> 3
        WindowWidthClass.EXPANDED -> 4
    }

    fun contentHorizontalPaddingDp(widthDp: Int): Int = when (widthClass(widthDp)) {
        WindowWidthClass.COMPACT -> 12
        WindowWidthClass.MEDIUM -> 20
        WindowWidthClass.EXPANDED -> 28
    }
}
