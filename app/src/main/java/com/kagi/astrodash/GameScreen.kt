package com.kagi.astrodash

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.random.Random

data class Obstacle(var lane: Int, var y: Float)
data class Star(var x: Float, var y: Float, var speed: Float, var radius: Float)

private const val PREFS_NAME = "astrodash_prefs"
private const val KEY_HIGH_SCORE = "high_score"

@Composable
fun GameScreen() {
    var hasStarted by remember { mutableStateOf(false) }
    var playerLane by remember { mutableStateOf(1) }
    var score by remember { mutableStateOf(0) }
    var isGameOver by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(10f) }
    var isJumping by remember { mutableStateOf(false) }
    var jumpOffset by remember { mutableStateOf(0f) }
    var isSoundOn by remember { mutableStateOf(true) }
    val obstacles = remember { mutableStateListOf<Obstacle>() }
    val stars = remember { mutableStateListOf<Star>() }
    var starsInitialized by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var highScore by remember { mutableStateOf(prefs.getInt(KEY_HIGH_SCORE, 0)) }

    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
    }
    val jumpSoundId = remember { soundPool.load(context, R.raw.jump_sound, 1) }
    val collisionSoundId = remember { soundPool.load(context, R.raw.collision_sound, 1) }
    val pointSoundId = remember { soundPool.load(context, R.raw.point_sound, 1) }
    val gameoverSoundId = remember { soundPool.load(context, R.raw.gameover_sound, 1) }

    fun playSound(id: Int) {
        if (isSoundOn) {
            soundPool.play(id, 1f, 1f, 1, 0, 1f)
        }
    }

    DisposableEffect(Unit) {
        onDispose { soundPool.release() }
    }

    LaunchedEffect(isJumping) {
        if (isJumping) {
            playSound(jumpSoundId)
            val steps = 30
            for (i in 0 until steps) {
                val progress = i / steps.toFloat()
                jumpOffset = -220f * kotlin.math.sin(progress * Math.PI).toFloat()
                delay(12L)
            }
            jumpOffset = 0f
            isJumping = false
        }
    }

    LaunchedEffect(isGameOver) {
        if (isGameOver) {
            playSound(gameoverSoundId)
            if (score > highScore) {
                highScore = score
                prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            delay(16L)
            stars.forEach { star ->
                star.y += star.speed
            }
        }
    }

    LaunchedEffect(hasStarted, isGameOver) {
        if (!hasStarted) return@LaunchedEffect
        var frame = 0
        while (!isGameOver) {
            delay(16L)
            frame++

            obstacles.forEach { it.y += speed }

            if (frame % 400 == 0) {
                speed += 1f
            }

            if (frame % 130 == 0) {
                obstacles.add(Obstacle(lane = Random.nextInt(0, 3), y = -100f))
            }

            val passed = obstacles.filter { it.y > 1800f }
            if (passed.isNotEmpty()) {
                score += passed.size
                obstacles.removeAll(passed)
                playSound(pointSoundId)
            }

            val playerY = 1500f
            val collided = obstacles.any {
                it.lane == playerLane &&
                        it.y in (playerY - 30f)..(playerY + 30f) &&
                        !isJumping
            }
            if (collided) {
                playSound(collisionSoundId)
                isGameOver = true
            }
        }
    }

    fun restartGame() {
        playerLane = 1
        score = 0
        isGameOver = false
        speed = 10f
        isJumping = false
        jumpOffset = 0f
        obstacles.clear()
        hasStarted = true
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B2A))
            .pointerInput(hasStarted, isGameOver) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (hasStarted && !isGameOver) {
                        if (dragAmount.x > 20 && playerLane < 2) playerLane++
                        if (dragAmount.x < -20 && playerLane > 0) playerLane--
                        if (dragAmount.y < -20 && !isJumping) isJumping = true
                    }
                }
            }
    ) {
        val laneWidthDp = maxWidth / 3
        val playerSizeDp = 90.dp
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        if (!starsInitialized && widthPx > 0f && heightPx > 0f) {
            repeat(40) {
                stars.add(
                    Star(
                        x = Random.nextFloat() * widthPx,
                        y = Random.nextFloat() * heightPx,
                        speed = Random.nextFloat() * 3f + 1f,
                        radius = Random.nextFloat() * 3f + 1f
                    )
                )
            }
            starsInitialized = true
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            stars.forEach { star ->
                if (star.y > size.height) star.y = 0f
                drawCircle(
                    color = Color(0x88FFFFFF),
                    radius = star.radius,
                    center = Offset(star.x, star.y)
                )
            }
        }

        if (hasStarted) {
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
                            y = with(density) { obs.y.toDp() } - 30.dp
                        )
                )
            }

            Image(
                painter = painterResource(id = R.drawable.player_human),
                contentDescription = null,
                modifier = Modifier
                    .size(playerSizeDp)
                    .offset(
                        x = laneWidthDp * playerLane + (laneWidthDp - playerSizeDp) / 2,
                        y = maxHeight - 220.dp + with(density) { jumpOffset.toDp() }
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
        }

        Text(
            text = if (isSoundOn) "🔊" else "🔇",
            fontSize = 28.sp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-20).dp, y = 40.dp)
                .clickable { isSoundOn = !isSoundOn }
        )

        if (!hasStarted) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "ASTRODASH",
                    color = Color.White,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "En iyi skor: $highScore",
                    color = Color(0xFFFFD23F),
                    fontSize = 18.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Button(
                    onClick = { restartGame() },
                    modifier = Modifier.padding(top = 24.dp)
                ) {
                    Text("BAŞLA")
                }
            }
        }

        if (isGameOver) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "OYUN BİTTİ - Skor: $score",
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "En iyi skor: $highScore",
                    color = Color(0xFFFFD23F),
                    fontSize = 18.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Button(
                    onClick = { restartGame() },
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text("TEKRAR OYNA")
                }
            }
        }
    }
}