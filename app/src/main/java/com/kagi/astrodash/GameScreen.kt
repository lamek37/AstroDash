package com.kagi.astrodash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

data class Obstacle(var lane: Int, var y: Float)

@Composable
fun GameScreen() {
    var playerLane by remember { mutableStateOf(1) }
    var score by remember { mutableStateOf(0) }
    var isGameOver by remember { mutableStateOf(false) }
    val obstacles = remember { mutableStateListOf<Obstacle>() }

    LaunchedEffect(isGameOver) {
        var frame = 0
        while (!isGameOver) {
            delay(16L)
            frame++

            obstacles.forEach { it.y += 12f }

            if (frame % 60 == 0) {
                obstacles.add(Obstacle(lane = Random.nextInt(0, 3), y = -100f))
            }

            val passed = obstacles.filter { it.y > 1800f }
            if (passed.isNotEmpty()) {
                score += passed.size
                obstacles.removeAll(passed)
            }

            val playerY = 1500f
            val collided = obstacles.any {
                it.lane == playerLane && it.y in (playerY - 80f)..(playerY + 80f)
            }
            if (collided) {
                isGameOver = true
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B2A))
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
        val laneWidthDp = maxWidth / 3
        val playerSizeDp = 90.dp

        Canvas(modifier = Modifier.fillMaxSize()) {
            val laneWidth = size.width / 3f

            for (i in 1..2) {
                drawLine(
                    color = Color(0x33FFFFFF),
                    start = Offset(laneWidth * i, 0f),
                    end = Offset(laneWidth * i, size.height),
                    strokeWidth = 2f
                )
            }
        }

            obstacles.forEach { obs ->
                Image(
                    painter = painterResource(id = R.drawable.ic_meteor),
                    contentDescription = null,
                    modifier = Modifier
                        .size(60.dp)
                        .offset(
                            x = laneWidthDp * obs.lane + (laneWidthDp - 60.dp) / 2,
                            y = with(androidx.compose.ui.platform.LocalDensity.current) { obs.y.toDp() } - 30.dp
                        )
                )
            }

        // Oyuncu görseli - şeride göre yatayda kayar, altta sabit dikey konumda durur
        Image(
            painter = painterResource(id = R.drawable.player_human),
            contentDescription = null,
            modifier = Modifier
                .size(playerSizeDp)
                .offset(
                    x = laneWidthDp * playerLane + (laneWidthDp - playerSizeDp) / 2,
                    y = maxHeight - 220.dp
                )
        )

        Text(
            text = "Skor: $score",
            color = Color.White,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 40.dp)
        )

        if (isGameOver) {
            Text(
                text = "OYUN BİTTİ - Skor: $score",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
