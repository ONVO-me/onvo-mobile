package me.onvo.feature.player.host

/**
 * Hardware-aware WebGL / Canvas rendering budget for Android game WebViews.
 *
 * High-density mid-range Android devices (e.g. 1080x2400 @ 480dpi / 3.0x DPR on Mali-G51 or
 * Adreno 5xx/61x) otherwise allocate 2.59M-pixel MSAA framebuffers (500-750 MB GL VRAM, <10 FPS).
 * Capping the JS `window.devicePixelRatio` and disabling default WebGL MSAA on constrained GPUs
 * cuts fragment fill-rate and VRAM by 4x-8x while keeping HTML/CSS text and HUD vector-crisp.
 */
data class GamePerformanceProfile(
    /** Maximum `window.devicePixelRatio` exposed to game WebGL/Canvas code. */
    val maxPixelRatio: Float,
    /** Forces `antialias: false` on WebGL contexts when true to cut tile-GPU MSAA bandwidth. */
    val disableWebGlAntialias: Boolean,
) {
    companion object {
        fun resolve(
            isLowRam: Boolean,
            totalRamBytes: Long,
            sdkInt: Int,
            density: Float,
        ): GamePerformanceProfile = when {
            // Budget / 4 GB RAM phones (e.g., Kirin 710 / Mali-G51): 1.0x WebGL canvas + no MSAA
            // cuts 3.0x DPR fragment fill-rate by 9x while keeping CSS/HTML HUD native-DPI crisp.
            isLowRam || totalRamBytes <= 4_500_000_000L ->
                GamePerformanceProfile(maxPixelRatio = 1.0f, disableWebGlAntialias = true)
            // Mid-range / older SoCs (5-6.5 GB RAM or Android <= 11):
            // 1.25x WebGL canvas cuts 3.0x DPR pixel count by 5.7x while staying sharp.
            totalRamBytes <= 6_500_000_000L || sdkInt <= 30 ->
                GamePerformanceProfile(maxPixelRatio = 1.25f, disableWebGlAntialias = true)
            // Upper-mid modern Android (7-10 GB RAM, Android 12+):
            totalRamBytes <= 10_500_000_000L || sdkInt <= 32 ->
                GamePerformanceProfile(maxPixelRatio = 1.5f, disableWebGlAntialias = false)
            // Flagship Android (12+ GB RAM, Android 13+): cap at 2.0x to avoid wasteful 3x-4x fill.
            else ->
                GamePerformanceProfile(maxPixelRatio = minOf(density.coerceAtLeast(1f), 2.0f), disableWebGlAntialias = false)
        }
    }
}
