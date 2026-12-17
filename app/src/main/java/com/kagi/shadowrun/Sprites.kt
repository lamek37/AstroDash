package com.kagi.shadowrun

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Oyunda kullanılan bütün resimler. Açılış ekranında bir kez yüklenir, oyun sırasında takılma olmaz. */
val ALL_SPRITES: List<Int> = listOf(
    R.drawable.obs_grenade,
    R.drawable.obs_sword,
    R.drawable.obs_chainsaw,
    R.drawable.obs_rocket,
    R.drawable.obs_jet1,
    R.drawable.obs_jet2,
    R.drawable.obs_tank,
    R.drawable.obs_hurdle_low,
    R.drawable.obs_hurdle_high,
    R.drawable.obs_shaman_new,
    R.drawable.obs_vampire,
    R.drawable.player_run_x,
    R.drawable.player_run_y,
    R.drawable.player_bayan_back_3,
    R.drawable.player_blaze_x,
    R.drawable.player_blaze_y,
    R.drawable.player_gold_x,
    R.drawable.player_gold_y,
    R.drawable.player_crimson,
    R.drawable.player_ice,
    R.drawable.wolf_run_a,
    R.drawable.wolf_run_b
)

fun loadSprite(context: Context, resId: Int): ImageBitmap? =
    BitmapFactory.decodeResource(context.resources, resId)?.asImageBitmap()

/** Renk canlılığı: [saturation] renkleri doygunlaştırır, [gain] parlatır. Beyaz patlama yapmayacak kadar hafif. */
private fun colorBoost(saturation: Float, gain: Float, offset: Float): ColorFilter {
    val r = 0.213f * (1 - saturation)
    val g = 0.715f * (1 - saturation)
    val b = 0.072f * (1 - saturation)
    return ColorFilter.colorMatrix(
        ColorMatrix(
            floatArrayOf(
                (r + saturation) * gain, g * gain, b * gain, 0f, offset,
                r * gain, (g + saturation) * gain, b * gain, 0f, offset,
                r * gain, g * gain, (b + saturation) * gain, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
    )
}

/** Engeller, canavarlar ve erkek karakter. */
val vividFilter: ColorFilter = colorBoost(saturation = 1.35f, gain = 1.15f, offset = 4f)

/** Canavar vurulunca bir an parlar. */
val flashFilter: ColorFilter = colorBoost(saturation = 0.4f, gain = 1.8f, offset = 90f)

/** Koyu renkli karakterler (kurt, kız) koyu yolda seçilsin diye biraz daha parlak. */
val softBrightFilter: ColorFilter = colorBoost(saturation = 1.4f, gain = 1.35f, offset = 16f)

/** Resmi, oranını bozmadan (cx, cy) merkezli kare bir kutuya sığdırarak çizer. */
fun DrawScope.drawSprite(
    image: ImageBitmap?,
    cx: Float,
    cy: Float,
    box: Float,
    mirrored: Boolean = false,
    colorFilter: ColorFilter? = null
) {
    if (image == null) return
    val ratio = minOf(box / image.width, box / image.height)
    val w = image.width * ratio
    val h = image.height * ratio
    scale(scaleX = if (mirrored) -1f else 1f, scaleY = 1f, pivot = Offset(cx, cy)) {
        drawImage(
            image = image,
            dstOffset = IntOffset((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt()),
            dstSize = IntSize(w.roundToInt(), h.roundToInt()),
            colorFilter = colorFilter,
            filterQuality = FilterQuality.Medium
        )
    }
}

const val PROCEDURAL_TYPE_COUNT =
    5 // 0: sivri kaya, 1: kaktüs, 2: diken çalısı, 3: kum girdabı, 4: kırık sütun

fun DrawScope.drawZone2ProceduralObstacle(type: Int) {
    val w = size.width
    val h = size.height
    when (type) {
        0 -> {
            // Sivri kaya / kum tepesi - üç üst üste binen üçgen
            val rockColor = Color(0xFF8A6248)
            val rockDark = Color(0xFF5E4230)
            drawPath(Path().apply {
                moveTo(w * 0.10f, h)
                lineTo(w * 0.38f, h * 0.15f)
                lineTo(w * 0.60f, h)
                close()
            }, color = rockDark)
            drawPath(Path().apply {
                moveTo(w * 0.35f, h)
                lineTo(w * 0.65f, h * 0.05f)
                lineTo(w * 0.95f, h)
                close()
            }, color = rockColor)
        }

        1 -> {
            // Kaktüs
            val cactusColor = Color(0xFF3E8E4F)
            drawRoundRect(
                color = cactusColor,
                topLeft = Offset(w * 0.40f, h * 0.15f),
                size = Size(w * 0.20f, h * 0.85f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.10f)
            )
            drawRoundRect(
                color = cactusColor,
                topLeft = Offset(w * 0.12f, h * 0.35f),
                size = Size(w * 0.16f, h * 0.45f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f)
            )
            drawRoundRect(
                color = cactusColor,
                topLeft = Offset(w * 0.72f, h * 0.45f),
                size = Size(w * 0.16f, h * 0.4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.08f)
            )
        }

        2 -> {
            // Yuvarlanan diken çalısı (tumbleweed)
            val bushColor = Color(0xFF6B4A2A)
            drawCircle(
                color = bushColor,
                radius = w * 0.42f,
                center = Offset(w / 2f, h / 2f),
                style = Stroke(width = w * 0.05f)
            )
            for (i in 0 until 6) {
                val angle = i * (Math.PI / 3.0)
                val x1 = (w / 2f + (w * 0.42f) * kotlin.math.cos(angle)).toFloat()
                val y1 = (h / 2f + (w * 0.42f) * kotlin.math.sin(angle)).toFloat()
                val x2 = (w / 2f - (w * 0.42f) * kotlin.math.cos(angle)).toFloat()
                val y2 = (h / 2f - (w * 0.42f) * kotlin.math.sin(angle)).toFloat()
                drawLine(
                    color = bushColor,
                    start = Offset(x1, y1),
                    end = Offset(x2, y2),
                    strokeWidth = w * 0.025f
                )
            }
        }

        3 -> {
            // Kum girdabı - spiral
            val vortexColor = Color(0xFFE0A030)
            val path = Path()
            val turns = 3
            val steps = 60
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val angle = t * turns * 2 * Math.PI
                val radius = t * (w * 0.46f)
                val x = (w / 2f + radius * kotlin.math.cos(angle)).toFloat()
                val y = (h / 2f + radius * kotlin.math.sin(angle)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = vortexColor, style = Stroke(width = w * 0.06f))
        }

        4 -> {
            // Kırık antik sütun
            val stoneColor = Color(0xFFB8AFA0)
            val stoneDark = Color(0xFF8A8070)
            drawRoundRect(
                color = stoneColor,
                topLeft = Offset(w * 0.32f, h * 0.30f),
                size = Size(w * 0.36f, h * 0.70f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.04f)
            )
            val brokenTop = Path().apply {
                moveTo(w * 0.32f, h * 0.30f)
                lineTo(w * 0.45f, h * 0.10f)
                lineTo(w * 0.55f, h * 0.22f)
                lineTo(w * 0.68f, h * 0.02f)
                lineTo(w * 0.68f, h * 0.30f)
                close()
            }
            drawPath(brokenTop, color = stoneDark)
            for (i in 1..3) {
                val gy = h * 0.30f + i * (h * 0.16f)
                drawLine(
                    color = stoneDark,
                    start = Offset(w * 0.32f, gy),
                    end = Offset(w * 0.68f, gy),
                    strokeWidth = w * 0.015f
                )
            }
        }
    }
}
