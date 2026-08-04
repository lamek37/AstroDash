package com.kagi.shadowrun

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.ui.graphics.Brush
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

enum class ObstacleKind { NORMAL, BARRICADE_LOW, BARRICADE_HIGH }
data class Obstacle(var lane: Int, var y: Float, val variant: Int, val kind: ObstacleKind = ObstacleKind.NORMAL)
data class DustParticle(var x: Float, var y: Float, var speed: Float, var radius: Float)
data class PowerUp(var lane: Int, var y: Float)

private const val PREFS_NAME = "shadowrun_prefs"
private const val KEY_HIGH_SCORE = "high_score"
private const val BASE_SPEED = 9f
private const val BASE_SPAWN_INTERVAL = 150

@Composable
fun GameScreen() {
    var hasStarted by remember { mutableStateOf(false) }
    var playerLane by remember { mutableStateOf(1) }
    var score by remember { mutableStateOf(0) }
    var isGameOver by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(BASE_SPEED) }
    var spawnInterval by remember { mutableStateOf(BASE_SPAWN_INTERVAL) }
    var isJumping by remember { mutableStateOf(false) }
    var jumpOffset by remember { mutableStateOf(0f) }
    var isDucking by remember { mutableStateOf(false) }
    var isSoundOn by remember { mutableStateOf(true) }
    var isShielded by remember { mutableStateOf(false) }
    val obstacles = remember { mutableStateListOf<Obstacle>() }
    val powerUps = remember { mutableStateListOf<PowerUp>() }
    val dust = remember { mutableStateListOf<DustParticle>() }
    var sceneInitialized by remember { mutableStateOf(false) }

    // Kasaba temalı engel görselleri + palyaço-yaratık (4 farklı poz, eski tek koşan görsel yerine)
    val obstacleDrawables = listOf(
        R.drawable.obs_lamp,
        R.drawable.obs_tire,
        R.drawable.obs_rocks,
        R.drawable.obs_barrier,
        R.drawable.obs_trashbin,
        R.drawable.ic_creature_1,
        R.drawable.ic_creature_2,
        R.drawable.ic_creature_3,
        R.drawable.ic_creature_4
    )

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var highScore by remember { mutableStateOf(prefs.getInt(KEY_HIGH_SCORE, 0)) }

    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            manager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
    }

    fun vibrate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(200)
        }
    }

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

    var jumpFrame by remember { mutableStateOf(R.drawable.jump_1_crouch) }
    LaunchedEffect(isJumping) {
        if (isJumping) {
            playSound(jumpSoundId)
            val steps = 30
            for (i in 0 until steps) {
                val progress = i / steps.toFloat()
                jumpOffset = -220f * kotlin.math.sin(progress * Math.PI).toFloat()
                jumpFrame = when {
                    progress < 0.15f -> R.drawable.jump_1_crouch
                    progress < 0.45f -> R.drawable.jump_2_rise
                    progress < 0.65f -> R.drawable.jump_3_peak
                    progress < 0.85f -> R.drawable.jump_2_rise
                    else -> R.drawable.jump_4_land
                }
                delay(12L)
            }
            jumpOffset = 0f
            isJumping = false
        }
    }

    var duckFrame by remember { mutableStateOf(R.drawable.duck_half) }
    LaunchedEffect(isDucking) {
        if (isDucking) {
            duckFrame = R.drawable.duck_half
            delay(150L)
            duckFrame = R.drawable.duck_full
            delay(250L)
            duckFrame = R.drawable.duck_half
            delay(100L)
            isDucking = false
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

    // Uçuşan toz/kağıt parçacıkları (kasaba atmosferi)
    LaunchedEffect(Unit) {
        while (true) {
            delay(16L)
            dust.forEach { particle ->
                particle.y += particle.speed
            }
        }
    }

    // Kurt adam - takip eden rakip, yaklaşıp uzaklaşan mesafe efekti
    val wolfRunFrames = listOf(
        R.drawable.wolf_run_1,
        R.drawable.wolf_run_2,
        R.drawable.wolf_run_3,
        R.drawable.wolf_run_4,
        R.drawable.wolf_run_5
    )
    var wolfFrameIndex by remember { mutableStateOf(0) }
    var wolfChase by remember { mutableStateOf(0f) }
    var lastWolfMilestone by remember { mutableStateOf(0) }
    var wolfWobble by remember { mutableStateOf(0f) }

    LaunchedEffect(hasStarted, isGameOver) {
        if (!hasStarted) return@LaunchedEffect
        while (!isGameOver) {
            delay(90L)
            wolfFrameIndex = (wolfFrameIndex + 1) % wolfRunFrames.size
        }
    }
    // Hafif organik sallanma - kurt tamamen sabit durmasın
    LaunchedEffect(hasStarted, isGameOver) {
        if (!hasStarted) return@LaunchedEffect
        var t = 0f
        while (!isGameOver) {
            delay(16L)
            t += 0.05f
            wolfWobble = kotlin.math.sin(t) * 0.06f
        }
    }

    // Oyuncu koşu animasyonu (6 kare arasında döngü)
    val runFrames = listOf(
        R.drawable.player_run_1,
        R.drawable.player_run_2,
        R.drawable.player_run_3,
        R.drawable.player_run_4,
        R.drawable.player_run_5,
        R.drawable.player_run_6
    )
    var currentFrameIndex by remember { mutableStateOf(0) }
    LaunchedEffect(hasStarted, isGameOver) {
        if (!hasStarted) return@LaunchedEffect
        while (!isGameOver) {
            delay(90L)
            currentFrameIndex = (currentFrameIndex + 1) % runFrames.size
        }
    }

    LaunchedEffect(hasStarted, isGameOver) {
        if (!hasStarted) return@LaunchedEffect
        var frame = 0
        while (!isGameOver) {
            delay(16L)
            frame++

            obstacles.forEach { it.y += speed }
            powerUps.forEach { it.y += speed }

            if (frame % 350 == 0) {
                speed += 0.8f
                if (spawnInterval > 70) spawnInterval -= 5
            }

            // Kurt adam: oyun hızlandıkça (zorlaştıkça) yaklaşır; oyuncu belirli
            // skor aralıklarını geçince mesafe kazanmış gibi kurt biraz geri çekilir
            wolfChase = (wolfChase + speed / 6000f).coerceAtMost(1f)
            val wolfMilestone = score / 12
            if (wolfMilestone > lastWolfMilestone) {
                lastWolfMilestone = wolfMilestone
                wolfChase *= 0.35f
            }

            if (frame % spawnInterval == 0) {
                val isBarricadeTurn = Random.nextInt(0, 4) == 0
                if (isBarricadeTurn) {
                    val low = Random.nextBoolean()
                    obstacles.add(
                        Obstacle(
                            lane = Random.nextInt(0, 3),
                            y = -100f,
                            variant = 0,
                            kind = if (low) ObstacleKind.BARRICADE_LOW else ObstacleKind.BARRICADE_HIGH
                        )
                    )
                } else {
                    obstacles.add(
                        Obstacle(
                            lane = Random.nextInt(0, 3),
                            y = -100f,
                            variant = Random.nextInt(0, obstacleDrawables.size)
                        )
                    )
                }
            }

            if (frame % 500 == 0) {
                powerUps.add(PowerUp(lane = Random.nextInt(0, 3), y = -100f))
            }

            val passed = obstacles.filter { it.y > 1800f }
            if (passed.isNotEmpty()) {
                score += passed.size
                obstacles.removeAll(passed)
                playSound(pointSoundId)
            }
            powerUps.removeAll { it.y > 1800f }

            val playerY = 1500f

            val collectedShield = powerUps.any {
                it.lane == playerLane && it.y in (playerY - 40f)..(playerY + 40f)
            }
            if (collectedShield) {
                powerUps.removeAll {
                    it.lane == playerLane && it.y in (playerY - 40f)..(playerY + 40f)
                }
                isShielded = true
                playSound(pointSoundId)
            }

            val collided = obstacles.any { obs ->
                val inRange = obs.lane == playerLane && obs.y in (playerY - 30f)..(playerY + 30f)
                if (!inRange) return@any false
                when (obs.kind) {
                    ObstacleKind.BARRICADE_LOW -> !isJumping
                    ObstacleKind.BARRICADE_HIGH -> !isDucking
                    ObstacleKind.NORMAL -> !isJumping && !isDucking
                }
            }
            if (collided) {
                if (isShielded) {
                    isShielded = false
                    obstacles.removeAll {
                        it.lane == playerLane && it.y in (playerY - 30f)..(playerY + 30f)
                    }
                } else {
                    playSound(collisionSoundId)
                    vibrate()
                    isGameOver = true
                }
            }
        }
    }

    fun restartGame() {
        playerLane = 1
        score = 0
        isGameOver = false
        speed = BASE_SPEED
        spawnInterval = BASE_SPAWN_INTERVAL
        isJumping = false
        jumpOffset = 0f
        isShielded = false
        wolfChase = 0f
        lastWolfMilestone = 0
        obstacles.clear()
        powerUps.clear()
        hasStarted = true
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF5B6B9E),
                        Color(0xFFE8967A),
                        Color(0xFFF4B872),
                        Color(0xFFF8D896)
                    )
                )
            )
            .pointerInput(hasStarted, isGameOver) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (hasStarted && !isGameOver) {
                        if (dragAmount.x > 20 && playerLane < 2) playerLane++
                        if (dragAmount.x < -20 && playerLane > 0) playerLane--
                        if (dragAmount.y < -20 && !isJumping) isJumping = true
                        if (dragAmount.y > 20 && !isDucking && !isJumping) isDucking = true
                    }
                }
            }
    ) {
        val laneWidthDp = maxWidth / 3
        val playerSizeDp = 90.dp
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        if (!sceneInitialized && widthPx > 0f && heightPx > 0f) {
            repeat(18) {
                dust.add(
                    DustParticle(
                        x = Random.nextFloat() * widthPx,
                        y = Random.nextFloat() * heightPx,
                        speed = Random.nextFloat() * 2f + 0.5f,
                        radius = Random.nextFloat() * 3f + 1f
                    )
                )
            }
            sceneInitialized = true
        }

        // Terkedilmiş kasaba sahnesi: silüet renkli binalar + uçuşan toz
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val horizonY = h * 0.35f

            // Güneş
            drawCircle(
                color = Color(0xFFFFF2C8),
                radius = w * 0.12f,
                center = Offset(w * 0.5f, horizonY * 0.6f)
            )

            // Renkli silüet binalar (pencere ve çatı detaylı)
            val buildingColors = listOf(
                Color(0xFFA8443A), Color(0xFF7A4A8A), Color(0xFFC98A3A), Color(0xFF3A7A5C)
            )
            val roofColors = listOf(
                Color(0xFF6A2820), Color(0xFF4A2A54), Color(0xFF8A5A20), Color(0xFF1A3A28)
            )
            val buildingWidth = w / 4f
            for (i in 0..3) {
                val bH = horizonY * (0.4f + (i % 2) * 0.18f)
                val bx = i * buildingWidth
                val bTop = horizonY - bH

                // Çatı
                drawRect(
                    color = roofColors[i % roofColors.size],
                    topLeft = Offset(bx, bTop - 10f),
                    size = androidx.compose.ui.geometry.Size(buildingWidth - 4f, 10f)
                )
                // Bina gövdesi
                drawRect(
                    color = buildingColors[i % buildingColors.size],
                    topLeft = Offset(bx, bTop),
                    size = androidx.compose.ui.geometry.Size(buildingWidth - 4f, bH)
                )
                // Pencereler (2x3 grid)
                val winW = (buildingWidth - 4f) * 0.16f
                val winH = bH * 0.12f
                for (row in 0..2) {
                    for (col in 0..1) {
                        val wx = bx + (buildingWidth - 4f) * (0.22f + col * 0.4f)
                        val wy = bTop + bH * (0.18f + row * 0.28f)
                        drawRect(
                            color = if ((row + col + i) % 3 == 0) Color(0xFFFFD888) else Color(0xFF2A1F1A),
                            topLeft = Offset(wx, wy),
                            size = androidx.compose.ui.geometry.Size(winW, winH)
                        )
                    }
                }
                // Kapı
                drawRect(
                    color = Color(0xFF2A1F1A),
                    topLeft = Offset(bx + (buildingWidth - 4f) * 0.4f, bTop + bH - bH * 0.16f),
                    size = androidx.compose.ui.geometry.Size((buildingWidth - 4f) * 0.2f, bH * 0.16f)
                )
            }

            // Uçuşan toz/kağıt parçacıkları
            dust.forEach { particle ->
                if (particle.y > h) particle.y = 0f
                drawCircle(
                    color = Color(0x66FFFFFF),
                    radius = particle.radius,
                    center = Offset(particle.x, particle.y)
                )
            }

            // Yol şeritleri
            val laneWidth = w / 3f
            for (i in 1..2) {
                drawLine(
                    color = Color(0x33000000),
                    start = Offset(laneWidth * i, horizonY),
                    end = Offset(laneWidth * i, h),
                    strokeWidth = 2f
                )
            }
        }

        if (hasStarted) {
            // Kurt adam - oyuncunun ARKASINDA (altında); hız arttıkça yaklaşır,
            // oyuncu skor aralığını geçince mesafe kazanmış gibi geri çekilir
            val wolfDistance = (wolfChase + wolfWobble).coerceIn(0f, 1f)
            val wolfSizeDp = 60.dp + (50.dp * wolfDistance)
            // uzakken alt kenara yakın (geride), yaklaşınca oyuncuya doğru yükselir (yaklaşır)
            val wolfYOffset = 90.dp - (70.dp * wolfDistance)
            Image(
                painter = painterResource(id = wolfRunFrames[wolfFrameIndex]),
                contentDescription = null,
                modifier = Modifier
                    .size(wolfSizeDp)
                    .offset(
                        x = laneWidthDp * playerLane + (laneWidthDp - wolfSizeDp) / 2,
                        y = maxHeight - wolfYOffset - wolfSizeDp
                    )
            )

            Canvas(modifier = Modifier.fillMaxSize()) {
                val laneWidth = size.width / 3f
                powerUps.forEach { pu ->
                    val centerX = laneWidth * pu.lane + laneWidth / 2f
                    drawCircle(
                        color = Color(0xFFFFD23F),
                        radius = 35f,
                        center = Offset(centerX, pu.y)
                    )
                    drawCircle(
                        color = Color(0x55FFFFFF),
                        radius = 48f,
                        center = Offset(centerX, pu.y)
                    )
                }
            }

            obstacles.forEach { obs ->
                when (obs.kind) {
                    ObstacleKind.BARRICADE_LOW -> {
                        val bSize = 55.dp
                        Image(
                            painter = painterResource(id = R.drawable.obs_barricade),
                            contentDescription = null,
                            modifier = Modifier
                                .size(bSize)
                                .offset(
                                    x = laneWidthDp * obs.lane + (laneWidthDp - bSize) / 2,
                                    y = with(density) { obs.y.toDp() } - (bSize / 2)
                                )
                        )
                    }
                    ObstacleKind.BARRICADE_HIGH -> {
                        val bSize = 110.dp
                        Image(
                            painter = painterResource(id = R.drawable.obs_barricade),
                            contentDescription = null,
                            modifier = Modifier
                                .size(bSize)
                                .offset(
                                    x = laneWidthDp * obs.lane + (laneWidthDp - bSize) / 2,
                                    y = with(density) { obs.y.toDp() } - (bSize * 0.75f)
                                )
                        )
                    }
                    ObstacleKind.NORMAL -> {
                        Image(
                            painter = painterResource(id = obstacleDrawables[obs.variant]),
                            contentDescription = null,
                            modifier = Modifier
                                .size(65.dp)
                                .offset(
                                    x = laneWidthDp * obs.lane + (laneWidthDp - 65.dp) / 2,
                                    y = with(density) { obs.y.toDp() } - 32.dp
                                )
                        )
                    }
                }
            }

            val effectiveSize = when {
                isDucking -> playerSizeDp * 0.7f
                isShielded -> playerSizeDp + 20.dp
                else -> playerSizeDp
            }
            val displayedFrame = when {
                isJumping -> jumpFrame
                isDucking -> duckFrame
                else -> runFrames[currentFrameIndex]
            }
            Image(
                painter = painterResource(id = displayedFrame),
                contentDescription = null,
                modifier = Modifier
                    .size(effectiveSize)
                    .offset(
                        x = laneWidthDp * playerLane + (laneWidthDp - effectiveSize) / 2,
                        y = maxHeight - 220.dp + with(density) { jumpOffset.toDp() } + (if (isDucking) playerSizeDp * 0.3f else 0.dp)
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

            if (isShielded) {
                Text(
                    text = "KALKAN AKTİF",
                    color = Color(0xFFFFD23F),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = 70.dp)
                )
            }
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
                    text = "SHADOW RUN",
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