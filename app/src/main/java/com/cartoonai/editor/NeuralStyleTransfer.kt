package com.cartoonai.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.Interpreter
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

object NeuralStyleTransfer {
    private const val SIZE = 256
    private const val BASE_URL = "https://huggingface.co/litert-community/Fast-Neural-Style-LiteRT/resolve/main/"

    private val modelNames = mapOf(
        "Candy" to "style_candy_fp16.tflite",
        "Mosaic" to "style_mosaic_fp16.tflite",
        "Rain Princess" to "style_rain_princess_fp16.tflite",
        "Udnie" to "style_udnie_fp16.tflite"
    )

    fun styles(): List<String> = modelNames.keys.toList()

    fun apply(context: Context, source: Bitmap, style: String): Bitmap {
        val fileName = modelNames[style] ?: error("Unknown AI style")
        val modelFile = File(context.filesDir, fileName)
        if (!modelFile.exists() || modelFile.length() < 500_000L) {
            downloadModel(fileName, modelFile)
        }

        val square = centerCrop(source, SIZE)
        val pixels = IntArray(SIZE * SIZE)
        square.getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)

        val input = ByteBuffer.allocateDirect(4 * 3 * SIZE * SIZE).order(ByteOrder.nativeOrder())
        for (channel in 0..2) {
            for (y in 0 until SIZE) {
                for (x in 0 until SIZE) {
                    val color = pixels[y * SIZE + x]
                    val value = when (channel) {
                        0 -> Color.red(color)
                        1 -> Color.green(color)
                        else -> Color.blue(color)
                    }
                    input.putFloat(value.toFloat())
                }
            }
        }
        input.rewind()

        val output = Array(1) { Array(3) { Array(SIZE) { FloatArray(SIZE) } } }
        val options = Interpreter.Options().setNumThreads(4)
        Interpreter(modelFile, options).use { interpreter ->
            interpreter.run(input, output)
        }

        val outPixels = IntArray(SIZE * SIZE)
        for (y in 0 until SIZE) {
            for (x in 0 until SIZE) {
                val r = output[0][0][y][x].roundToInt().coerceIn(0, 255)
                val g = output[0][1][y][x].roundToInt().coerceIn(0, 255)
                val b = output[0][2][y][x].roundToInt().coerceIn(0, 255)
                outPixels[y * SIZE + x] = Color.rgb(r, g, b)
            }
        }
        return Bitmap.createBitmap(outPixels, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    private fun centerCrop(source: Bitmap, size: Int): Bitmap {
        val side = minOf(source.width, source.height)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        return Bitmap.createBitmap(source, left, top, side, side).let {
            Bitmap.createScaledBitmap(it, size, size, true)
        }
    }

    private fun downloadModel(name: String, destination: File) {
        val temp = File(destination.parentFile, name + ".download")
        val connection = (URL(BASE_URL + name).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "CartoonAI-Android")
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Не удалось загрузить AI-модель: HTTP " + connection.responseCode }
            connection.inputStream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            check(temp.length() > 500_000L) { "Файл AI-модели загружен не полностью" }
            if (destination.exists()) destination.delete()
            check(temp.renameTo(destination)) { "Не удалось сохранить AI-модель" }
        } finally {
            connection.disconnect()
            if (temp.exists()) temp.delete()
        }
    }
}
