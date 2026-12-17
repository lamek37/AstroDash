package com.kagi.shadowrun

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.sin

/** Her bölge üç bölüm sürer; lavdan sonra yeniden şehre dönülür. */
enum class Zone(val title: String, val road: Color, val side: Color, val line: Color) {
    CITY("NEON CITY", Color(0xFF15162E), Color(0xFF20234C), Color(0xFFFFD700)),
    DESERT("DESERT", Color(0xFF4A2E14), Color(0xFF7A4E20), Color(0xFFFFCF33)),
    ICE("ICE LAND", Color(0xFF0E3350), Color(0xFF2C86B8), Color(0xFFE0F7FF)),
    LAVA("LAVA FIELDS", Color(0xFF2B0C10), Color(0xFF5A1713), Color(0xFFFF7A1A))
}

const val LEVELS_PER_ZONE = 3

fun zoneOf(level: Int): Zone = Zone.entries[((level - 1) / LEVELS_PER_ZONE) % Zone.entries.size]

fun trianglePath(a: Offset, b: Offset, c: Offset) = Path().apply {
    moveTo(a.x, a.y)
    lineTo(b.x, b.y)
    lineTo(c.x, c.y)
    close()
}

/** Yolu, kenar süslerini ve şerit çizgilerini çizer. [offset] ilerledikçe her şey aşağı akar. */
fun DrawScope.drawRoad(zone: Zone, offset: Float, u: Float) {
    val w = size.width
    val h = size.height
    drawRect(zone.road)

    val spacing = 420f * u
    var y = offset % spacing - spacing
    while (y < h) {
        when (zone) {
            Zone.CITY -> {
                drawBuilding(0f, y, w * 0.10f, 330f * u, zone.side, u)
                drawBuilding(w * 0.89f, y + 150f * u, w * 0.11f, 240f * u, zone.side, u)
            }

            Zone.DESERT -> {
                drawDune(0f, y + 120f * u, w * 0.17f, zone.side, u)
                drawDune(w * 0.83f, y + 320f * u, w * 0.17f, zone.side, u)
                drawCactus(w * 0.04f, y + 330f * u, u)
                drawCactus(w * 0.96f, y + 130f * u, u)
            }

            Zone.ICE -> {
                drawCrystal(w * 0.05f, y + 260f * u, 1f, zone.side, u)
                drawCrystal(w * 0.95f, y + 90f * u, 1.2f, zone.side, u)
            }

            Zone.LAVA -> {
                drawLavaCrack(w * 0.05f, y, spacing, 1f, u)
                drawLavaCrack(w * 0.95f, y, spacing, -1f, u)
            }
        }
        y += spacing
    }

    // Havada uçuşan kar ya da kor
    if (zone == Zone.ICE || zone == Zone.LAVA) {
        val color = if (zone == Zone.ICE) Color(0xCCFFFFFF) else Color(0xCCFF9A3C)
        for (i in 0 until 26) {
            val drift = sin(offset / (180f * u) + i) * 26f * u
            val px = (i * 0.618f % 1f) * w + drift
            val fall = (i * 0.37f % 1f) * h + offset * (0.45f + i % 3 * 0.2f)
            drawCircle(color, radius = (3f + i % 3 * 2f) * u, center = Offset(px, fall % h))
        }
    }

    val dash = 120f * u
    val period = 420f * u
    val effect = PathEffect.dashPathEffect(floatArrayOf(dash, period - dash), period - offset % period)
    for (i in 1..2) {
        val x = w * i / 3f
        drawLine(zone.line.copy(alpha = 0.25f), Offset(x, 0f), Offset(x, h), 34f * u, pathEffect = effect)
        drawLine(zone.line, Offset(x, 0f), Offset(x, h), 14f * u, pathEffect = effect)
    }
}

private fun DrawScope.drawBuilding(x: Float, y: Float, w: Float, h: Float, color: Color, u: Float) {
    drawRect(color, Offset(x, y), Size(w, h))
    drawRect(Color(0xFF00E5FF).copy(alpha = 0.7f), Offset(x, y), Size(w, 6f * u))
    val cell = w / 3f
    val rows = (h / (46f * u)).toInt()
    for (row in 0 until rows) for (col in 0..1) {
        val lit = (row * 5 + col * 3) % 4 != 0
        drawRect(
            if (lit) Color(0xFFFFD54F).copy(alpha = 0.4f) else Color(0xFF101226),
            Offset(x + cell * (0.45f + col * 1.25f), y + (22f + row * 46f) * u),
            Size(cell * 0.8f, 22f * u)
        )
    }
}

private fun DrawScope.drawDune(x: Float, y: Float, w: Float, color: Color, u: Float) {
    drawPath(trianglePath(Offset(x, y + 90f * u), Offset(x + w * 0.5f, y), Offset(x + w, y + 90f * u)), color)
    drawPath(
        trianglePath(Offset(x + w * 0.5f, y), Offset(x + w, y + 90f * u), Offset(x + w * 0.55f, y + 90f * u)),
        Color(0x33000000)
    )
}

private fun DrawScope.drawCactus(cx: Float, y: Float, u: Float) {
    val green = Color(0xFF3FA34D)
    val round = androidx.compose.ui.geometry.CornerRadius(10f * u)
    drawRoundRect(green, Offset(cx - 10f * u, y), Size(20f * u, 90f * u), round)
    drawRoundRect(green, Offset(cx - 34f * u, y + 22f * u), Size(14f * u, 36f * u), round)
    drawRoundRect(green, Offset(cx - 30f * u, y + 46f * u), Size(26f * u, 12f * u), round)
    drawRoundRect(green, Offset(cx + 20f * u, y + 14f * u), Size(14f * u, 36f * u), round)
    drawRoundRect(green, Offset(cx + 4f * u, y + 38f * u), Size(26f * u, 12f * u), round)
}

private fun DrawScope.drawCrystal(cx: Float, y: Float, scale: Float, color: Color, u: Float) {
    val s = u * scale
    drawPath(trianglePath(Offset(cx - 62f * s, y), Offset(cx - 34f * s, y - 110f * s), Offset(cx - 6f * s, y)), color)
    drawPath(trianglePath(Offset(cx - 34f * s, y), Offset(cx, y - 180f * s), Offset(cx + 34f * s, y)), Color(0xFF6FD3F7))
    drawPath(trianglePath(Offset(cx, y), Offset(cx, y - 180f * s), Offset(cx + 34f * s, y)), color)
    drawPath(trianglePath(Offset(cx + 14f * s, y), Offset(cx + 40f * s, y - 90f * s), Offset(cx + 64f * s, y)), Color(0xFFB8ECFF))
}

private fun DrawScope.drawLavaCrack(cx: Float, y: Float, length: Float, dir: Float, u: Float) {
    val path = Path().apply {
        moveTo(cx, y)
        lineTo(cx + 34f * u * dir, y + length * 0.22f)
        lineTo(cx - 22f * u * dir, y + length * 0.45f)
        lineTo(cx + 26f * u * dir, y + length * 0.74f)
        lineTo(cx, y + length)
    }
    val stroke = { width: Float -> androidx.compose.ui.graphics.drawscope.Stroke(width * u) }
    drawPath(path, Color(0x55FF3D00), style = stroke(64f))
    drawPath(path, Color(0xFFFF5A1F), style = stroke(22f))
    drawPath(path, Color(0xFFFFD54F), style = stroke(7f))
}

/** Bölüm sonu canavarı. [x] piksel, can sıfırlanınca bölüm biter. */
class Boss(val resId: Int, val maxHp: Int, var x: Float, var y: Float) {
    var hp = maxHp
    var targetLane = 1
    var age = 0
    var hitFlash = 0
}

fun DrawScope.drawBossBar(boss: Boss, top: Float, u: Float) {
    val w = size.width * 0.62f
    val left = (size.width - w) / 2f
    val round = androidx.compose.ui.geometry.CornerRadius(14f * u)
    drawRoundRect(Color(0xCC000000), Offset(left - 6f * u, top - 6f * u), Size(w + 12f * u, 40f * u), round)
    drawRoundRect(
        Brush.horizontalGradient(listOf(Color(0xFFFF1744), Color(0xFFFF9100)), left, left + w),
        Offset(left, top), Size(w * boss.hp / boss.maxHp, 28f * u), round
    )
}

/** Toz, kıvılcım ve patlama parçası. */
class Particle(
    var x: Float, var y: Float, var vx: Float, var vy: Float,
    val radius: Float, val color: Color, var life: Float = 1f, val fade: Float = 0.05f
)
