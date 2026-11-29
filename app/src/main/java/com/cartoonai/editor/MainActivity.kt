package com.cartoonai.editor

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { CartoonEditor() } }
    }
}

@Composable
fun CartoonEditor() {
    val context = LocalContext.current
    var original by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<Bitmap?>(null) }
    var strength by remember { mutableFloatStateOf(0.65f) }
    var saturation by remember { mutableFloatStateOf(1.25f) }
    var style by remember { mutableStateOf("Мультфильм") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            context.contentResolver.openInputStream(it)?.use { stream ->
                BitmapFactory.decodeStream(stream)?.let { bmp ->
                    original = bmp.copy(Bitmap.Config.ARGB_8888, true)
                    result = cartoonize(bmp, strength, saturation, style)
                }
            }
        }
    }
    fun apply() { original?.let { result = cartoonize(it, strength, saturation, style) } }

    Column(Modifier.fillMaxSize().background(UiColor(0xFFF7F4FF)).verticalScroll(rememberScrollState()).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Cartoon AI", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = UiColor(0xFF5636A5))
        Text("Преврати фото в мультфильм", color = UiColor.DarkGray)
        Spacer(Modifier.height(18.dp))
        Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("Выбрать фото") }
        Spacer(Modifier.height(14.dp))
        val shown = result ?: original
        if (shown != null) {
            Image(shown.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 420.dp), alignment = Alignment.Center)
        } else {
            Box(Modifier.fillMaxWidth().height(260.dp).background(UiColor(0xFFE9E2F8), RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
                Text("Здесь появится ваше фото", color = UiColor(0xFF6D5A8D))
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Стиль", fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Мультфильм", "Аниме", "Комикс", "Скетч").forEach { item ->
                FilterChip(selected = style == item, onClick = { style = item; apply() }, label = { Text(item, fontSize = 11.sp) })
            }
        }
        Text("Сила эффекта: ${(strength * 100).roundToInt()}%")
        Slider(value = strength, onValueChange = { strength = it }, onValueChangeFinished = { apply() })
        Text("Насыщенность: ${saturation.roundToInt()}")
        Slider(value = saturation, valueRange = 0.5f..2f, onValueChange = { saturation = it }, onValueChangeFinished = { apply() })
        Button(onClick = { apply() }, enabled = original != null, modifier = Modifier.fillMaxWidth()) { Text("Применить эффект") }
        OutlinedButton(onClick = {
            result?.let { bitmap ->
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "cartoon_${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CartoonAI")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) context.contentResolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Toast.makeText(context, "Сохранено в галерею", Toast.LENGTH_SHORT).show()
            }
        }, enabled = result != null, modifier = Modifier.fillMaxWidth()) { Text("Сохранить в галерею") }
        Spacer(Modifier.height(18.dp))
        Text("Обработка выполняется на телефоне. Это художественный фильтр, не облачная генерация ИИ.", fontSize = 12.sp, color = UiColor.Gray)
    }
}

private fun cartoonize(source: Bitmap, strength: Float, saturation: Float, style: String): Bitmap {
    val w = source.width.coerceAtMost(1600)
    val h = (source.height * (w.toFloat() / source.width)).roundToInt().coerceAtLeast(1)
    val input = Bitmap.createScaledBitmap(source, w, h, true)
    val output = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val levels = when (style) { "Аниме" -> 5; "Комикс" -> 4; "Скетч" -> 7; else -> 6 }
    val pixels = IntArray(w * h)
    input.getPixels(pixels, 0, w, 0, 0, w, h)
    for (i in pixels.indices) {
        val c = pixels[i]
        var r = Color.red(c).toFloat(); var g = Color.green(c).toFloat(); var b = Color.blue(c).toFloat()
        val gray = (0.299f*r + 0.587f*g + 0.114f*b)
        if (style == "Скетч") {
            val v = (255f - gray * (0.65f + strength * 0.35f)).coerceIn(0f,255f)
            r = 255f-v; g = 255f-v; b = 255f-v
        } else {
            val avg = (r+g+b)/3f
            r = avg + (r-avg)*saturation; g = avg + (g-avg)*saturation; b = avg + (b-avg)*saturation
            val step = 256f / levels
            r = ((r/step).roundToInt()*step).coerceIn(0f,255f)
            g = ((g/step).roundToInt()*step).coerceIn(0f,255f)
            b = ((b/step).roundToInt()*step).coerceIn(0f,255f)
            val mix = strength.coerceIn(0f,1f)
            r = Color.red(c)*(1-mix)+r*mix; g = Color.green(c)*(1-mix)+g*mix; b = Color.blue(c)*(1-mix)+b*mix
        }
        pixels[i] = Color.rgb(r.roundToInt().coerceIn(0,255), g.roundToInt().coerceIn(0,255), b.roundToInt().coerceIn(0,255))
    }
    output.setPixels(pixels,0,w,0,0,w,h)
    return output
}
