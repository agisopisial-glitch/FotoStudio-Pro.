package com.fotostudio.pro

import android.graphics.Bitmap
import org.json.JSONObject
import java.util.Random
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.*

/**
 * Tiled, multi-core native image processor.
 *
 * Each worker processes a small row band with a one-row halo. This avoids
 * allocating a full-image scratch buffer for every processing stage and
 * keeps peak working memory bounded for high-resolution photos.
 */
object NativeImageEngine {
    private val workerCount = minOf(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
    private val workers = Executors.newFixedThreadPool(workerCount)

    fun process(input: Bitmap, p: JSONObject): Bitmap {
        GpuImageProcessor.tryProcess(input, p)?.let { return it }
        return processCpu(input, p)
    }

    private fun processCpu(input: Bitmap, p: JSONObject): Bitmap {
        val w = input.width
        val h = input.height
        require(w > 0 && h > 0) { "Foto kosong atau tidak valid" }

        val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        output.density = input.density
        output.setHasAlpha(input.hasAlpha())

        val exposure = p.optDouble("exposure", 0.0).coerceIn(-100.0, 100.0)
        val brightness = p.optDouble("brightness", 0.0).coerceIn(-100.0, 100.0)
        val contrast = (1.0 + p.optDouble("contrast", 0.0).coerceIn(-100.0, 150.0) / 100.0).coerceIn(0.0, 2.5)
        val saturation = (1.0 + p.optDouble("saturation", 0.0).coerceIn(-100.0, 150.0) / 100.0).coerceIn(0.0, 2.5)
        val temperature = p.optDouble("temperature", 0.0).coerceIn(-100.0, 100.0) * 0.42
        val tint = p.optDouble("tint", 0.0).coerceIn(-100.0, 100.0) * 0.28
        val highlights = p.optDouble("highlights", 0.0).coerceIn(-100.0, 100.0)
        val shadows = p.optDouble("shadows", 0.0).coerceIn(-100.0, 100.0)
        val vignette = p.optDouble("vignette", 0.0).coerceIn(0.0, 100.0) / 100.0
        val grain = p.optDouble("grain", 0.0).coerceIn(0.0, 50.0)
        val sharp = p.optDouble("sharpness", 0.0).coerceIn(0.0, 100.0) / 100.0

        val gain = 2.0.pow(exposure / 100.0)
        val cx = (w - 1) / 2.0
        val cy = (h - 1) / 2.0
        val maxDistance = hypot(cx, cy).coerceAtLeast(1.0)
        val chunkRows = maxOf(128, (h + workerCount * 2 - 1) / (workerCount * 2))
        val tasks = ArrayList<Callable<Unit>>()

        try {
            for (startY in 0 until h step chunkRows) {
                val endY = minOf(h, startY + chunkRows)
                tasks += Callable {
                    val readStart = maxOf(0, startY - 1)
                    val readEnd = minOf(h, endY + 1)
                    val readRows = readEnd - readStart
                    val pixels = IntArray(w * readRows)
                    input.getPixels(pixels, 0, w, 0, readStart, w, readRows)

                    val random = Random(0x46535455L xor startY.toLong())
                    for (localY in 0 until readRows) {
                        val y = readStart + localY
                        val dy = y - cy
                        for (x in 0 until w) {
                            val i = localY * w + x
                            val color = pixels[i]
                            val alpha = color ushr 24
                            var r = (color shr 16 and 255).toDouble()
                            var g = (color shr 8 and 255).toDouble()
                            var b = (color and 255).toDouble()

                            val luminance = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
                            val tone = shadows * (1.0 - luminance * 2.0).coerceIn(0.0, 1.0) * 0.55 +
                                highlights * ((luminance - 0.5) * 2.0).coerceIn(0.0, 1.0) * 0.55

                            r = ((r * gain + brightness * 1.25 + tone - 128.0) * contrast + 128.0)
                            g = ((g * gain + brightness * 1.25 + tone - 128.0) * contrast + 128.0)
                            b = ((b * gain + brightness * 1.25 + tone - 128.0) * contrast + 128.0)

                            val gray = 0.2126 * r + 0.7152 * g + 0.0722 * b
                            r = gray + (r - gray) * saturation + temperature + tint
                            g = gray + (g - gray) * saturation - tint * 0.45
                            b = gray + (b - gray) * saturation - temperature

                            if (vignette > 0.0) {
                                val distance = hypot(x - cx, dy) / maxDistance
                                val factor = (1.0 - vignette * distance.pow(1.7) * 0.82).coerceAtLeast(0.0)
                                r *= factor
                                g *= factor
                                b *= factor
                            }
                            if (grain > 0.0) {
                                val noise = (random.nextDouble() - 0.5) * grain * 1.25
                                r += noise
                                g += noise
                                b += noise
                            }

                            pixels[i] = (alpha shl 24) or
                                (r.roundToInt().coerceIn(0, 255) shl 16) or
                                (g.roundToInt().coerceIn(0, 255) shl 8) or
                                b.roundToInt().coerceIn(0, 255)
                        }
                    }

                    if (sharp > 0.0 && w >= 3 && h >= 3) {
                        val source = pixels.copyOf()
                        val amount = sharp * 1.35
                        val firstLocalRow = startY - readStart
                        for (y in startY until endY) {
                            if (y == 0 || y == h - 1) continue
                            val row = y - readStart
                            for (x in 1 until w - 1) {
                                val i = row * w + x
                                val center = source[i]
                                val up = source[i - w]
                                val down = source[i + w]
                                val left = source[i - 1]
                                val right = source[i + 1]

                                fun channel(v: Int, shift: Int) = (v shr shift) and 255
                                val rr = (channel(center, 16) + (channel(center, 16) -
                                    (channel(up, 16) + channel(down, 16) + channel(left, 16) + channel(right, 16)) / 4.0) * amount).roundToInt().coerceIn(0, 255)
                                val gg = (channel(center, 8) + (channel(center, 8) -
                                    (channel(up, 8) + channel(down, 8) + channel(left, 8) + channel(right, 8)) / 4.0) * amount).roundToInt().coerceIn(0, 255)
                                val bb = (channel(center, 0) + (channel(center, 0) -
                                    (channel(up, 0) + channel(down, 0) + channel(left, 0) + channel(right, 0)) / 4.0) * amount).roundToInt().coerceIn(0, 255)
                                pixels[i] = (center and -0x1000000) or (rr shl 16) or (gg shl 8) or bb
                            }
                        }
                    }

                    val outputOffset = (startY - readStart) * w
                    output.setPixels(pixels, outputOffset, w, 0, startY, w, endY - startY)
                }
            }

            workers.invokeAll(tasks).forEach { it.get() }
            return output
        } catch (t: Throwable) {
            output.recycle()
            throw t
        }
    }
}
