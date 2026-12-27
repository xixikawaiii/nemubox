package io.nekohasekai.sagernet.ui

import kotlin.math.roundToInt

internal object NodePresentation {
    fun protocol(label: String) = label.removeSuffix(" · Reality")

    // Approved design: centered glass capsule occupies approximately 437/587 of the safe screen.
    fun dockWidthDp(available: Int, scale: Float): Int =
        (available * .745f * scale.coerceIn(1f, 1.12f)).roundToInt().coerceIn(206, 420)
            .coerceAtMost((available - 22).coerceAtLeast(1))

    // The launch button's horizontal center aligns with the capsule's right edge.
    // On narrow screens clamp so the full button always stays inside the safe dock.
    fun launchRightMargin(dockWidth: Int, tabWidth: Int, serviceRowWidth: Int): Int =
        ((dockWidth - tabWidth - serviceRowWidth) / 2).coerceAtLeast(0)

    const val FAB_DIAMETER_DP = 56
    const val FAB_RING_DP = 4
    const val SERVICE_ROW_WIDTH_DP = 64
    const val DOCK_HEIGHT_DP = 52
    const val DOCK_BOTTOM_GAP_DP = 2
    const val NODE_SCROLL_CLEARANCE_DP = 154
    // A single palette supplies both icon and text ink, with a luminance inversion on selection.
    data class TabPalette(val inactiveInk: Int, val activeFill: Int, val activeInk: Int, val glassColor: Int? = null)

    fun tabPalette(dark: Boolean): TabPalette = if (dark) {
        TabPalette(0xFFBBC9D2.toInt(), 0xFF8CE8DF.toInt(), 0xFF073B46.toInt())
    } else {
        TabPalette(0xFF53616B.toInt(), 0xFF07647D.toInt(), 0xFFF5FFFF.toInt())
    }


    fun simple(mode: Int) = mode != 0

    fun keepConnectedMeasurement(wasConnected: Boolean, previousId: Long, nextId: Long) =
        wasConnected && previousId > 0 && previousId == nextId

    fun showStoredTestResult(simple: Boolean, hasLiveStatus: Boolean, hasStoredResult: Boolean) =
        hasStoredResult && (!simple || !hasLiveStatus)

    fun showStats(row: Long, connected: Long, selected: Boolean, choosing: Boolean) =
        row > 0 && row == connected && selected && !choosing
}
