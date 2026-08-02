package com.kagi.astrodash

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import kotlinx.coroutines.delay
import kotlin.random.Random

// Basit engel veri modeli
data class Obstacle(var lane: Int, var y: Float)

@Composable
fun GameScreen() {
    // Oyuncunun bulunduğu şerit: 0 = sol, 1 = orta, 2 = sağ
    var playerLane by remember { mutableStateOf(1) }
    var score by remember { mutableStateOf(0) }
    var isGameOver by remember { mutableStateOf(false) }
    val obstacles = remember { mutableStateListOf<Obstacle>() }

    // Oyun döngüsü
    LaunchedEffect(isGameOver) {
        var frame = 0
        while (!isGameOver) {
            delay(16L) // ~60 FPS
            frame++

            // Engelleri aşağı kaydır
            obstacles.forEach { it.y += 12f }

            // Belirli aralıklarla yeni engel ekle
            if (frame % 60 == 0) {
                obstacles.add(Obstacle(lane = Random.nextInt(0, 3), y = -100f))
            }

            // Ekrandan çıkan engelleri temizle ve skor ekle
            val passed = obstacles.filter { it.y > 1800f }
            if (passed.isNotEmpty()) {
                score += passed.size
                obstacles.removeAll(passed)
            }

            // Çarpışma kontrolü (oyuncu sabit bir y konumunda kabul edilir)
            val playerY = 1500f
            val collided = obstacles.any {
                it.lane == playerLane && it.y in (playerY - 80f)..(playerY + 80f)
            }
            if (collided) {
                isGameOver = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B2A)) // koyu uzay rengi
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (!isGameOver) {
                        if (dragAmount.x > 20 && playerLane < 2) playerLane++
                        if (dragAmount.x < -20 && playerLane > 0) playerLane--
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val laneWidth = size.width / 3f

            // Şeritleri çiz (silüet tarzı ince çizgiler)
            for (i in 1..2) {
                drawLine(
                    color = Color(0x33FFFFFF),
                    start = Offset(laneWidth * i, 0f),
                    end = Offset(laneWidth * i, size.height),
                    strokeWidth = 2f
                )
            }

            // Engelleri çiz (silüet - koyu kırmızı kare)
            obstacles.forEach { obs ->
                val centerX = laneWidth * obs.lane + laneWidth / 2f
                drawCircle(
                    color = Color(0xFFFF5555),
                    radius = 40f,
                    center = Offset(centerX, obs.y)
                )
            }

            // Oyuncuyu çiz (silüet - beyaz daire)
            val playerCenterX = laneWidth * playerLane + laneWidth / 2f
            drawCircle(
                color = Color.White,
                radius = 45f,
                center = Offset(playerCenterX, 1500f)
            )
        }

        // Skor göstergesi
        Text(
            text = "Skor: $score",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 40.dp)
        )

        // Oyun bitti ekranı
        if (isGameOver) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("OYUN BİTTİ", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("Skor: $score", color = Color.White, fontSize = 20.sp)
            }
        }
    }
}