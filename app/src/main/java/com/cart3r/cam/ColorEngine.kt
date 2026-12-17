package com.cart3r.cam

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Lightweight CPU colour pipeline. Runs on a worker thread from MainActivity.
 * LUT files use the standard .cube 3D layout (red axis changes fastest).
 */
object ColorEngine {
    data class Lut3D(val size: Int, val values: FloatArray)

    private data class Profile(
        val name: String,
        val saturation: Float = 1f,
        val contrast: Float = 1f,
        val warmth: Float = 0f,
        val fade: Float = 0f,
        val red: Float = 1f,
        val green: Float = 1f,
        val blue: Float = 1f
    )

    private val profiles = listOf(
        Profile("Tự nhiên"),
        Profile("OPPO Natural", 1.05f, 1.02f, 0.01f),
        Profile("Hasselblad", 1.08f, 1.04f, 0.025f, 0.01f),
        Profile("Zeiss Natural", 1.08f, 1.05f, 0f),
        Profile("Leica Standard", 1.12f, 1.08f, 0.01f),
        Profile("Leica Vivid", 1.28f, 1.12f, 0.015f),
        Profile("ARRI 2049", 1.08f, 0.96f, 0.015f, 0.035f, 1.02f, 1f, 0.98f),
        Profile("Kodak Gold 200", 1.15f, 1.04f, 0.07f, 0.025f, 1.04f, 1f, 0.94f),
        Profile("Kodak Portra 400", 0.94f, 0.96f, 0.035f, 0.06f, 1.03f, 1f, 0.98f),
        Profile("Kodak Ektar", 1.32f, 1.12f, 0.015f),
        Profile("Fuji Pro 400H", 0.94f, 0.98f, -0.015f, 0.055f, 0.98f, 1.02f, 1.03f),
        Profile("Fuji Velvia 50", 1.42f, 1.13f, 0.015f),
        Profile("Fuji Classic Chrome", 0.82f, 1.08f, -0.01f, 0.045f),
        Profile("Fuji Acros", 0f, 1.18f, 0f, 0.015f),
        Profile("CineStill 800T", 1.12f, 1.08f, -0.035f, 0.02f, 0.98f, 0.99f, 1.06f),
        Profile("Vision3 250D", 0.96f, 0.98f, 0.015f, 0.045f),
        Profile("Vision3 500T", 1.02f, 1.02f, -0.025f, 0.035f, 0.98f, 1f, 1.05f),
        Profile("Teal & Orange", 1.18f, 1.12f, 0f),
        Profile("Clean Cinema", 0.94f, 1.04f, 0f, 0.02f),
        Profile("Warm Cinema", 1.05f, 1.02f, 0.045f, 0.035f),
        Profile("Cold Cinema", 0.98f, 1.08f, -0.055f, 0.02f),
        Profile("Pastel Soft", 0.82f, 0.92f, 0.025f, 0.09f),
        Profile("Matte Film", 0.88f, 0.92f, 0.01f, 0.12f),
        Profile("Moody", 0.88f, 1.18f, -0.02f, 0.015f),
        Profile("Vivid", 1.38f, 1.12f),
        Profile("Deep Contrast", 1.08f, 1.28f),
        Profile("Golden Hour", 1.12f, 1.04f, 0.10f, 0.015f, 1.05f, 1f, 0.91f),
        Profile("Blue Hour", 1.02f, 1.08f, -0.08f, 0.015f, 0.94f, 1f, 1.08f),
        Profile("Sunset Glow", 1.18f, 1.08f, 0.12f, 0.015f, 1.08f, 1f, 0.88f),
        Profile("Forest Green", 1.08f, 1.08f, -0.01f, 0.015f, 0.98f, 1.04f, 0.96f),
        Profile("Ocean Blue", 1.12f, 1.08f, -0.045f, 0.01f, 0.96f, 1f, 1.07f),
        Profile("Portrait Soft", 0.92f, 0.96f, 0.025f, 0.045f),
        Profile("Portrait Rich", 1.08f, 1.06f, 0.02f),
        Profile("Food Pop", 1.28f, 1.10f, 0.035f),
        Profile("Street", 1.12f, 1.18f, -0.01f),
        Profile("Night City", 1.18f, 1.16f, -0.025f, 0.01f),
        Profile("Neon", 1.42f, 1.14f, -0.025f),
        Profile("Noir", 0f, 1.28f),
        Profile("Silver Gelatin", 0f, 1.12f, 0f, 0.025f),
        Profile("Sepia", 0.18f, 1.02f, 0.12f, 0.04f, 1.08f, 1f, 0.82f),
        Profile("Vintage Fade", 0.82f, 0.92f, 0.035f, 0.15f),
        Profile("Retro 70s", 1.05f, 0.96f, 0.075f, 0.12f, 1.06f, 1f, 0.88f),
        Profile("Retro 90s", 1.12f, 1.06f, 0.015f, 0.035f),
        Profile("Autumn", 1.12f, 1.04f, 0.075f, 0.02f),
        Profile("Spring", 1.08f, 0.98f, 0.035f, 0.035f),
        Profile("Winter", 0.98f, 1.10f, -0.065f, 0.015f),
        Profile("Summer", 1.18f, 1.04f, 0.055f),
        Profile("Desert", 1.08f, 1.04f, 0.085f, 0.035f, 1.05f, 1f, 0.9f),
        Profile("Nordic", 0.9f, 1.04f, -0.045f, 0.025f),
        Profile("Urban Grey", 0.72f, 1.14f, -0.015f),
        Profile("Cyan Shadows", 1.08f, 1.10f, -0.035f, 0.025f, 0.96f, 1f, 1.05f),
        Profile("Rose Gold", 1.08f, 1.02f, 0.055f, 0.025f, 1.05f, 0.99f, 1f),
        Profile("Amber", 1.12f, 1.04f, 0.10f, 0.02f, 1.08f, 1f, 0.9f),
        Profile("Teal", 1.12f, 1.08f, -0.035f, 0.02f, 0.95f, 1.02f, 1.05f),
        Profile("Bleach Bypass", 0.62f, 1.28f, -0.01f, 0.025f),
        Profile("Cross Process", 1.28f, 1.14f, 0.035f, 0.02f, 1.06f, 0.98f, 1.04f),
        Profile("Dreamy", 0.88f, 0.92f, 0.045f, 0.12f),
        Profile("High Key", 0.94f, 0.92f, 0.025f, 0.015f),
        Profile("Low Key", 0.92f, 1.22f, -0.015f),
        Profile("iPhone Style - Standard", 1.02f, 1.02f),
        Profile("iPhone Style - Rich Contrast", 1.04f, 1.20f),
        Profile("iPhone Style - Vibrant", 1.30f, 1.08f),
        Profile("iPhone Style - Warm", 1.04f, 1.02f, 0.065f),
        Profile("iPhone Style - Cool", 1.02f, 1.04f, -0.065f),
        Profile("iPhone Style - Amber", 1.08f, 1.04f, 0.09f),
        Profile("iPhone Style - Gold", 1.10f, 1.04f, 0.06f, 0.015f, 1.05f, 1f, 0.93f),
        Profile("iPhone Style - Rose", 1.04f, 1.02f, 0.035f, 0.02f, 1.04f, 0.98f, 1.02f)
    )

    val profileNames: List<String> = profiles.map { it.name }

    fun parseCube(text: String): Lut3D {
        var size = 0
        var reading3dData = false
        val values = ArrayList<Float>()
        text.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"))
            when (parts[0].uppercase()) {
                "TITLE", "DOMAIN_MIN", "DOMAIN_MAX", "LUT_1D_SIZE" -> Unit
                "LUT_3D_SIZE" -> {
                    size = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    reading3dData = true
                }
                else -> {
                    // Ignore optional 1D LUT samples; this parser consumes the 3D cube.
                    if (reading3dData && parts.size >= 3) {
                        val r = parts[0].toFloatOrNull()
                        val g = parts[1].toFloatOrNull()
                        val b = parts[2].toFloatOrNull()
                        if (r != null && g != null && b != null &&
                            r.isFinite() && g.isFinite() && b.isFinite()
                        ) {
                            values.add(r.coerceIn(0f, 1f))
                            values.add(g.coerceIn(0f, 1f))
                            values.add(b.coerceIn(0f, 1f))
                        }
                    }
                }
            }
        }
        require(size in 2..64) { "LUT_3D_SIZE phải từ 2 đến 64" }
        require(values.size == size * size * size * 3) {
            "Số điểm LUT không khớp kích thước khai báo"
        }
        return Lut3D(size, values.toFloatArray())
    }

    fun apply(
        source: Bitmap,
        profileName: String,
        strength: Int,
        tone: Int,
        color: Int,
        effect: String,
        lut: Lut3D?,
        saturationAdjust: Float,
        contrastAdjust: Float,
        exposure: Float,
        temperature: Float,
        tint: Float
    ): Bitmap {
        val width = source.width
        val height = source.height
        val input = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)
        val output = IntArray(input.size)
        val profile = profiles.firstOrNull { it.name == profileName } ?: profiles[0]
        val amount = (strength.coerceIn(0, 200) / 100f).coerceIn(0f, 2f)
        val sat = (1f + (profile.saturation - 1f) * amount) * saturationAdjust *
            (1f + color.coerceIn(-100, 100) / 300f)
        val contrast = (1f + (profile.contrast - 1f) * amount) * contrastAdjust *
            (1f + tone.coerceIn(-100, 100) / 250f)
        val warm = profile.warmth * amount + temperature * 0.08f
        val fade = profile.fade * amount
        val isNtsc = effect.contains("NTSC")
        val isVhs = effect.contains("VHS")
        val isMinecraft = effect.contains("MINECRAFT")
        val minecraftBlock = max(5, width / 240)
        val chromaShift = if (isVhs) 2 else if (isNtsc) 1 else 0
        val lutSample = FloatArray(3)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                val pixel = if (isMinecraft) {
                    val sampleX = ((x / minecraftBlock) * minecraftBlock + minecraftBlock / 2).coerceAtMost(width - 1)
                    val sampleY = ((y / minecraftBlock) * minecraftBlock + minecraftBlock / 2).coerceAtMost(height - 1)
                    input[sampleY * width + sampleX]
                } else input[index]
                var r = Color.red(pixel) / 255f
                var g = Color.green(pixel) / 255f
                var b = Color.blue(pixel) / 255f

                r = (r - 0.5f) * contrast + 0.5f + exposure * 0.20f + warm
                g = (g - 0.5f) * contrast + 0.5f + exposure * 0.20f + tint * 0.025f
                b = (b - 0.5f) * contrast + 0.5f + exposure * 0.20f - warm

                r *= profile.red
                g *= profile.green
                b *= profile.blue

                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * sat
                g = luma + (g - luma) * sat
                b = luma + (b - luma) * sat

                if (fade > 0f) {
                    r = r * (1f - fade) + 0.5f * fade
                    g = g * (1f - fade) + 0.5f * fade
                    b = b * (1f - fade) + 0.5f * fade
                }

                if (lut != null) {
                    sampleLut(lut, r, g, b, lutSample)
                    val lutMix = amount.coerceAtMost(1f)
                    r = r * (1f - lutMix) + lutSample[0] * lutMix
                    g = g * (1f - lutMix) + lutSample[1] * lutMix
                    b = b * (1f - lutMix) + lutSample[2] * lutMix
                }

                if (isNtsc || isVhs) {
                    val jitter = if (isVhs && y % 47 < 2) 2 else 0
                    val shift = chromaShift + jitter
                    val leftX = (x - shift).coerceIn(0, width - 1)
                    val rightX = (x + shift).coerceIn(0, width - 1)
                    val left = input[y * width + leftX]
                    val right = input[y * width + rightX]
                    val bleed = if (isVhs) 0.34f else 0.16f
                    r = r * (1f - bleed) + (Color.red(left) / 255f) * bleed
                    b = b * (1f - bleed) + (Color.blue(right) / 255f) * bleed

                    if (isVhs) {
                        val scan = if (y % 3 == 0) 0.88f else 1f
                        val noiseSeed = ((x * 73856093) xor (y * 19349663)) and 255
                        val noise = ((noiseSeed / 255f) - 0.5f) * 0.055f
                        r = r * scan + noise
                        g = g * scan + noise
                        b = b * scan + noise
                        val vignetteX = (x - width / 2f) / max(1f, width / 2f)
                        val vignetteY = (y - height / 2f) / max(1f, height / 2f)
                        val vignette = (1f - 0.12f * (vignetteX * vignetteX + vignetteY * vignetteY))
                        r *= vignette
                        g *= vignette
                        b *= vignette
                    }
                }

                if (isMinecraft) {
                    // Chunky pixel blocks and a reduced colour palette create a Minecraft-inspired look.
                    r = ((r.coerceIn(0f, 1f) * 4f + 0.5f).toInt() / 4f)
                    g = ((g.coerceIn(0f, 1f) * 4f + 0.5f).toInt() / 4f)
                    b = ((b.coerceIn(0f, 1f) * 4f + 0.5f).toInt() / 4f)
                }

                output[index] = Color.argb(
                    Color.alpha(pixel),
                    (r.coerceIn(0f, 1f) * 255f).toInt(),
                    (g.coerceIn(0f, 1f) * 255f).toInt(),
                    (b.coerceIn(0f, 1f) * 255f).toInt()
                )
            }
        }

        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            it.setPixels(output, 0, width, 0, 0, width, height)
        }
    }

    private fun sampleLut(
        lut: Lut3D,
        red: Float,
        green: Float,
        blue: Float,
        result: FloatArray
    ) {
        val n = lut.size
        val rx = red.coerceIn(0f, 1f) * (n - 1)
        val gx = green.coerceIn(0f, 1f) * (n - 1)
        val bx = blue.coerceIn(0f, 1f) * (n - 1)
        val r0 = rx.toInt()
        val g0 = gx.toInt()
        val b0 = bx.toInt()
        val r1 = min(n - 1, r0 + 1)
        val g1 = min(n - 1, g0 + 1)
        val b1 = min(n - 1, b0 + 1)
        val fr = rx - r0
        val fg = gx - g0
        val fb = bx - b0

        fun at(r: Int, g: Int, b: Int, channel: Int): Float {
            val index = ((b * n + g) * n + r) * 3 + channel
            return lut.values[index]
        }

        for (c in 0..2) {
            val c000 = at(r0, g0, b0, c)
            val c100 = at(r1, g0, b0, c)
            val c010 = at(r0, g1, b0, c)
            val c110 = at(r1, g1, b0, c)
            val c001 = at(r0, g0, b1, c)
            val c101 = at(r1, g0, b1, c)
            val c011 = at(r0, g1, b1, c)
            val c111 = at(r1, g1, b1, c)
            val c00 = c000 * (1f - fr) + c100 * fr
            val c10 = c010 * (1f - fr) + c110 * fr
            val c01 = c001 * (1f - fr) + c101 * fr
            val c11 = c011 * (1f - fr) + c111 * fr
            val c0 = c00 * (1f - fg) + c10 * fg
            val c1 = c01 * (1f - fg) + c11 * fg
            result[c] = c0 * (1f - fb) + c1 * fb
        }
    }
}
