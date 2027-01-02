package me.onvo.feature.player.host

import me.onvo.play.contract.GraphicsValue

/**
 * Hardware-aware WebGL / Canvas rendering budget for Android game WebViews.
 *
 * High-density constrained Android devices (e.g. 1080x2400 @ 480dpi / 3.0x DPR on Kirin 710 /
 * Mali-G51, Helio G/P, or Adreno 5xx/61x) otherwise allocate 2.59M-pixel backbuffers, 8x
 * anisotropic PBR texture taps, and hundreds of MB of 1K-2K RGBA textures (<10 FPS, 700-850 MB
 * GL mtrack). Scaling WebGL pixel ratio, anisotropy, texture cap, and default graphics quality by
 * device tier cuts GPU fill-rate and VRAM by 3x-16x while keeping HTML/CSS HUD native-DPI crisp.
 */
data class GamePerformanceProfile(
    /** Maximum `window.devicePixelRatio` exposed to 2D Canvas / general game code. */
    val maxPixelRatio: Float,
    /** Maximum `window.devicePixelRatio` once a WebGL / WebGL2 context is created. */
    val maxWebGlPixelRatio: Float = maxPixelRatio,
    /** Forces `antialias: false` on WebGL contexts while keeping `getContextAttributes()` consistent. */
    val disableWebGlAntialias: Boolean,
    /** Maximum anisotropic filtering level exposed to WebGL (`0` = hardware default). */
    val maxWebGlAnisotropy: Int = 0,
    /** Maximum texture dimension exposed to WebGL and WebGL `createImageBitmap` (`0` = unlimited). */
    val maxWebGlTextureSize: Int = 0,
    /** Defaults Onvo game graphics switches (`resolution`, `reflections`, `rain`) to low on constrained GPUs. */
    val preferLowGraphics: Boolean = false,
) {
    /** Default Onvo graphics overrides applied only when the player has not saved a custom choice. */
    val defaultGraphics: Map<String, GraphicsValue>
        get() =
            if (preferLowGraphics) {
                mapOf(
                    "resolution" to GraphicsValue.Choice("low"),
                    "reflections" to GraphicsValue.Choice("off"),
                    "rain" to GraphicsValue.Flag(false),
                )
            } else {
                emptyMap()
            }

    companion object {
        private val constrainedSocMarkers =
            listOf(
                "kirin710",
                "kirin65",
                "kirin62",
                "hi6250",
                "hi3660",
                "mt676",
                "mt677",
                "mt678",
                "sdm4",
                "sdm6",
                "msm89",
                "sm6115",
                "sm6125",
                "sm6225",
                "bengal",
                "trinket",
                "exynos7",
                "exynos850",
                "exynos961",
                "sc9863",
                "ums9230",
                "ums512",
                "unisoc",
            )

        internal fun isConstrainedSoc(
            hardware: String,
            socModel: String = "",
        ): Boolean {
            val combined = "${hardware.lowercase()} ${socModel.lowercase()}"
            return constrainedSocMarkers.any { it in combined }
        }

        fun resolve(
            isLowRam: Boolean,
            totalRamBytes: Long,
            sdkInt: Int,
            density: Float,
            hardware: String = "",
            socModel: String = "",
        ): GamePerformanceProfile = when {
            // Budget / constrained mobile GPUs (<= 4.5 GB RAM, <= 6.5 GB on Android <= 11, Android <= 10,
            // or known entry/mid SoCs like Kirin 710 / Mali-G51, Helio G/P, Snapdragon 4xx/6xx):
            // Keep both 2D Canvas and 3D WebGL sharp at 1.0x (9x fewer pixels than 3.0x native without
            // sub-1x blockiness), with 1x anisotropy, 512px texture cap, and low default graphics.
            isLowRam ||
                totalRamBytes <= 4_500_000_000L ||
                sdkInt <= 29 ||
                (totalRamBytes <= 6_500_000_000L && sdkInt <= 30) ||
                isConstrainedSoc(hardware, socModel) ->
                GamePerformanceProfile(
                    maxPixelRatio = 1.0f,
                    maxWebGlPixelRatio = 1.0f,
                    disableWebGlAntialias = true,
                    maxWebGlAnisotropy = 1,
                    maxWebGlTextureSize = 512,
                    preferLowGraphics = true,
                )
            // Mid-range / older Android 11-12 devices (<= 6.5 GB RAM or Android <= 11):
            totalRamBytes <= 6_500_000_000L || sdkInt <= 30 ->
                GamePerformanceProfile(
                    maxPixelRatio = 1.25f,
                    maxWebGlPixelRatio = 1.0f,
                    disableWebGlAntialias = true,
                    maxWebGlAnisotropy = 2,
                    maxWebGlTextureSize = 1024,
                    preferLowGraphics = false,
                )
            // Upper-mid modern Android (7-10 GB RAM, Android 12+):
            totalRamBytes <= 10_500_000_000L || sdkInt <= 32 ->
                GamePerformanceProfile(
                    maxPixelRatio = 1.5f,
                    maxWebGlPixelRatio = 1.5f,
                    disableWebGlAntialias = false,
                    maxWebGlAnisotropy = 4,
                    maxWebGlTextureSize = 2048,
                    preferLowGraphics = false,
                )
            // Flagship Android (12+ GB RAM, Android 13+): cap at 2.0x to avoid wasteful 3x-4x fill.
            else -> {
                val capped = minOf(density.coerceAtLeast(1f), 2.0f)
                GamePerformanceProfile(
                    maxPixelRatio = capped,
                    maxWebGlPixelRatio = capped,
                    disableWebGlAntialias = false,
                    maxWebGlAnisotropy = 8,
                    maxWebGlTextureSize = 0,
                    preferLowGraphics = false,
                )
            }
        }
    }
}
