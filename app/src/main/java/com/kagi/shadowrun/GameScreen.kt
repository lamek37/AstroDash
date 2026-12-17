package com.kagi.shadowrun

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.play.core.review.ReviewManagerFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class ObstacleKind { NORMAL, BARRICADE_LOW, BARRICADE_HIGH, GIANT }

/** Resim doğarken seçilir; seviye atlayınca ekrandaki engel başka bir şeye dönüşmez. */
class Obstacle(
    val lane: Int,
    var y: Float,
    val kind: ObstacleKind,
    val resId: Int = 0,
    val proceduralType: Int = -1,
    /** Canavarın attıkları yoldan daha yavaş gelir, kaçmaya zaman kalır. */
    val speedMul: Float = 1f
)

enum class PowerType { BONUS, SUPER, MAGNET, DOUBLE, TRAP }
class PowerUp(val lane: Int, var y: Float, val type: PowerType)

/** [x] şerit cinsindendir; mıknatıs altını yana da çeker. */
class Coin(var x: Float, var y: Float)
class WeaponAmmo(val lane: Int, var y: Float)
class Bullet(val lane: Int, var y: Float)
class PowerUpEffect(
    val lane: Int,
    val y: Float,
    var radius: Float = 10f,
    var alpha: Float = 1f,
    val isSuperFlash: Boolean = false,
    val isFireworks: Boolean = false
)

/** Ekranda doğrudan gösterilmeyen, yalnızca oyun döngüsünün kullandığı sayaçlar. */
private class RunState {
    var frame = 0
    var spawnIn = 0
    var startScore = 0
    var lastSuperBonus = 0
    var lastWolfMilestone = 0
    var jumpTimer = 0
    var duckTimer = 0
    var slowMo = 1f
    var wolfChase = 0.25f
    var jumpOffset = 0f
    var roadOffset = 0f
    var step = 0f

    /** Şeritler arasında kayarak geçiş için ekrandaki konumlar (şerit cinsinden). */
    var playerX = 1f
    var wolfX = 1f
    var shake = 0f

    var magnetTicks = 0
    var doubleTicks = 0
    var trapTicks = 0
    var boss: Boss? = null

    /** Son tick'ten bu yana geçen süre (0..1). Çizimi akıcı yapmak için kullanılır. */
    var lead = 0f
}

private const val PREFS_NAME = "shadowrun_prefs"
private const val KEY_HIGH_SCORE = "high_score"
private const val KEY_CHECKPOINT = "checkpoint_level"
private const val KEY_SOUND = "sound_on"
private const val KEY_CHARACTER = "character"
private const val KEY_REVIEW_ASKED = "review_asked"
private const val KEY_COINS = "coins"
private const val KEY_OWNED = "owned_characters"
private const val KEY_TUTORIAL_DONE = "tutorial_done"

private const val BASE_SPEED = 22.0f
private const val BASE_SPAWN_INTERVAL = 95
private const val TICK_NANOS = 20_000_000L
private const val JUMP_TICKS = 30
private const val DUCK_TICKS = 34
private const val REVIEW_LEVEL = 5

/** Canavar bu süre içinde yenilmezse kaçar, oyuncu takılıp kalmaz (45 saniye). */
private const val BOSS_MAX_TICKS = 2250
private const val BOSS_COINS = 25

/** Güçlerin süresi: 8 saniye, mağazada seviye başına 2 saniye uzar. */
private const val POWER_TICKS = 400

private const val TUT_MOVE = 0
private const val TUT_JUMP = 1
private const val TUT_DUCK = 2
private const val TUT_FIRE = 3
private const val TUT_BONUS = 4
private const val TUT_OFF = -1

/** Oyundaki bütün ölçüler bu ekran yüksekliğine göre ayarlandı, diğer telefonlarda oranlanır. */
private const val REFERENCE_HEIGHT = 2400f

/** Bir bölümün uzunluğu (puan). */
private const val POINTS_PER_LEVEL = 1000

/** Mermi kutusundan çıkan mermi sayısı. */
private const val AMMO_PER_BOX = 6

/** Süper bonus her bu kadar puanda bir gelir. */
private const val SUPER_BONUS_EVERY = 200

private const val MISSION_SCORE_TARGET = 1000
private const val MISSION_GIANT_TARGET = 6
private const val MISSION_BONUS_TARGET = 10

private const val SPLASH_MILLIS = 2500L
private const val SPLASH_MAX_MILLIS = 6000L

private val giantSprites = listOf(R.drawable.obs_shaman_new, R.drawable.obs_vampire)

private fun normalSprites(level: Int): List<Int> = buildList {
    add(R.drawable.obs_grenade)
    add(R.drawable.obs_sword)
    add(R.drawable.obs_chainsaw)
    add(R.drawable.obs_rocket)
    if (level >= 2) {
        add(R.drawable.obs_jet1)
        add(R.drawable.obs_jet2)
    }
    if (level >= 3) add(R.drawable.obs_tank)
}

private fun speedFor(level: Int) = (BASE_SPEED + (level - 1)).coerceAtMost(BASE_SPEED + 10f)

/** İki engel dalgası arasındaki süre (tick). */
private fun spawnGapFor(level: Int) = (BASE_SPAWN_INTERVAL - (level - 1) * 5).coerceAtLeast(45)

private fun todayDateString(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

@Composable
fun GameScreen() {
    val context = LocalContext.current
    val density = LocalDensity.current
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    val dailyPrefs = remember { context.getSharedPreferences("shadowrun_daily", Context.MODE_PRIVATE) }

    var showSplash by remember { mutableStateOf(true) }
    var splashProgress by remember { mutableIntStateOf(0) }
    var sprites by remember { mutableStateOf<Map<Int, ImageBitmap>>(emptyMap()) }

    var hasStarted by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var isGameOver by remember { mutableStateOf(false) }
    var caughtByWolf by remember { mutableStateOf(false) }

    var playerLane by remember { mutableIntStateOf(1) }
    var score by remember { mutableIntStateOf(0) }
    var level by remember { mutableIntStateOf(1) }
    var ammoCount by remember { mutableIntStateOf(0) }
    var bonusProgress by remember { mutableFloatStateOf(0f) }
    var isDucking by remember { mutableStateOf(false) }

    var bannerTitle by remember { mutableStateOf<String?>(null) }
    var bannerSubtitle by remember { mutableStateOf<String?>(null) }
    var bannerId by remember { mutableIntStateOf(0) }
    var tutorialStep by remember { mutableIntStateOf(TUT_OFF) }
    var showShop by remember { mutableStateOf(false) }
    var showGameOver by remember { mutableStateOf(false) }
    var inForeground by remember { mutableStateOf(true) }
    var magnetSeconds by remember { mutableIntStateOf(0) }
    var doubleSeconds by remember { mutableIntStateOf(0) }
    var trapSeconds by remember { mutableIntStateOf(0) }
    var runCoins by remember { mutableIntStateOf(0) }
    var popupText by remember { mutableStateOf<String?>(null) }
    var popupId by remember { mutableIntStateOf(0) }

    var isSoundOn by remember { mutableStateOf(prefs.getBoolean(KEY_SOUND, true)) }
    var character by remember { mutableStateOf(GameCharacter.byId(prefs.getString(KEY_CHARACTER, "boy"))) }
    var ownedCharacters by remember {
        mutableStateOf(prefs.getStringSet(KEY_OWNED, emptySet())?.toSet() ?: emptySet())
    }
    var wallet by remember { mutableIntStateOf(prefs.getInt(KEY_COINS, 0)) }
    val upgrades = remember {
        mutableStateMapOf<Upgrade, Int>().apply { Upgrade.entries.forEach { put(it, prefs.getInt(it.key, 0)) } }
    }
    var highScore by remember { mutableIntStateOf(prefs.getInt(KEY_HIGH_SCORE, 0)) }
    var savedCheckpoint by remember { mutableIntStateOf(prefs.getInt(KEY_CHECKPOINT, 1)) }

    val run = remember { RunState() }
    val obstacles = remember { mutableListOf<Obstacle>() }
    val powerUps = remember { mutableListOf<PowerUp>() }
    val coins = remember { mutableListOf<Coin>() }
    val particles = remember { mutableListOf<Particle>() }
    val weaponAmmos = remember { mutableListOf<WeaponAmmo>() }
    val bullets = remember { mutableListOf<Bullet>() }
    val effects = remember { mutableListOf<PowerUpEffect>() }

    // Her karede artar; yalnızca oyun alanının yeniden çizilmesini sağlar.
    var drawTick by remember { mutableIntStateOf(0) }

    fun popup(text: String) {
        popupText = text
        popupId++
    }

    fun banner(title: String, subtitle: String? = null) {
        bannerTitle = title
        bannerSubtitle = subtitle
        bannerId++
    }

    fun addScore(points: Int) {
        score += if (run.doubleTicks > 0) points * 2 else points
    }

    fun saveWallet() = prefs.edit().putInt(KEY_COINS, wallet).apply()

    /** Kalkanın bir darbede kaybettiği enerji. */
    fun shieldCost() = 0.35f - 0.04f * (upgrades[Upgrade.SHIELD] ?: 0)

    // ===== AÇILIŞ: resimler burada yüklenir =====
    LaunchedEffect(Unit) {
        val start = System.currentTimeMillis()
        val loaded = HashMap<Int, ImageBitmap>()
        ALL_SPRITES.forEachIndexed { index, id ->
            withContext(Dispatchers.Default) { loadSprite(context, id) }?.let { loaded[id] = it }
            splashProgress = (index + 1) * 50 / ALL_SPRITES.size
        }
        sprites = loaded
        while (true) {
            val elapsed = System.currentTimeMillis() - start
            // Onay penceresi gelecekse menüden önce gelsin diye kısa bir süre daha beklenir
            if (elapsed >= SPLASH_MILLIS && (!Consent.isChecking || elapsed >= SPLASH_MAX_MILLIS)) break
            splashProgress = maxOf(splashProgress, (elapsed * 100 / SPLASH_MILLIS).toInt()).coerceAtMost(100)
            delay(30L)
        }
        showSplash = false
    }

    // ===== SES VE TİTREŞİM =====
    val vibrator = remember {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    /** Çarpma için uzun, toplama ve ateş için kısa titreşim. */
    fun vibrate(millis: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(millis, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(millis)
        }
    }

    val soundPool = remember {
        SoundPool.Builder()
            .setMaxStreams(8)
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
    val coinSoundId = remember { soundPool.load(context, R.raw.coin_sound, 1) }

    val music = remember {
        MediaPlayer.create(context, R.raw.music_loop)?.apply {
            isLooping = true
            setVolume(0.3f, 0.3f)
        }
    }
    DisposableEffect(Unit) { onDispose { music?.release() } }
    LaunchedEffect(isSoundOn, inForeground, isPaused, isGameOver) {
        if (isSoundOn && inForeground && !isPaused && !isGameOver) music?.start()
        else if (music?.isPlaying == true) music.pause()
    }
    DisposableEffect(Unit) { onDispose { soundPool.release() } }

    fun playSound(id: Int) {
        if (isSoundOn) soundPool.play(id, 1f, 1f, 1, 0, 1f)
    }

    // ===== GÜNLÜK GÖREVLER =====
    var dailyDate by remember { mutableStateOf("") }
    var dailyScoreBest by remember { mutableIntStateOf(0) }
    var dailyGiantKills by remember { mutableIntStateOf(0) }
    var dailyBonusCollected by remember { mutableIntStateOf(0) }
    var m1Claimed by remember { mutableStateOf(false) }
    var m2Claimed by remember { mutableStateOf(false) }
    var m3Claimed by remember { mutableStateOf(false) }
    var dailyReviveClaimed by remember { mutableStateOf(false) }
    var pendingStartScore by remember { mutableIntStateOf(0) }
    var pendingStartShield by remember { mutableStateOf(false) }

    fun saveDailyState() {
        dailyPrefs.edit()
            .putString("date", dailyDate)
            .putInt("score_best", dailyScoreBest)
            .putInt("giant_kills", dailyGiantKills)
            .putInt("bonus_collected", dailyBonusCollected)
            .putBoolean("m1_claimed", m1Claimed)
            .putBoolean("m2_claimed", m2Claimed)
            .putBoolean("m3_claimed", m3Claimed)
            .putInt("pending_score", pendingStartScore)
            .putBoolean("pending_shield", pendingStartShield)
            .putBoolean("daily_revive_claimed", dailyReviveClaimed)
            .apply()
    }

    /** Gün değiştiyse görevleri sıfırlar. Kazanılmış ama kullanılmamış ödüller silinmez. */
    fun refreshDay() {
        val today = todayDateString()
        if (dailyDate == today) return
        dailyDate = today
        dailyScoreBest = 0
        dailyGiantKills = 0
        dailyBonusCollected = 0
        m1Claimed = false
        m2Claimed = false
        m3Claimed = false
        dailyReviveClaimed = false
        saveDailyState()
    }

    LaunchedEffect(Unit) {
        dailyDate = dailyPrefs.getString("date", "") ?: ""
        dailyScoreBest = dailyPrefs.getInt("score_best", 0)
        dailyGiantKills = dailyPrefs.getInt("giant_kills", 0)
        dailyBonusCollected = dailyPrefs.getInt("bonus_collected", 0)
        m1Claimed = dailyPrefs.getBoolean("m1_claimed", false)
        m2Claimed = dailyPrefs.getBoolean("m2_claimed", false)
        m3Claimed = dailyPrefs.getBoolean("m3_claimed", false)
        dailyReviveClaimed = dailyPrefs.getBoolean("daily_revive_claimed", false)
        pendingStartScore = dailyPrefs.getInt("pending_score", 0)
        pendingStartShield = dailyPrefs.getBoolean("pending_shield", false)
        refreshDay()
    }

    fun checkMissions() {
        if (!m1Claimed && dailyScoreBest >= MISSION_SCORE_TARGET) {
            m1Claimed = true
            pendingStartScore += 100
            popup("MISSION COMPLETE! +100 NEXT RUN")
        }
        if (!m2Claimed && dailyGiantKills >= MISSION_GIANT_TARGET) {
            m2Claimed = true
            pendingStartShield = true
            popup("MISSION COMPLETE! SHIELD NEXT RUN")
        }
        if (!m3Claimed && dailyBonusCollected >= MISSION_BONUS_TARGET) {
            m3Claimed = true
            pendingStartScore += 150
            popup("MISSION COMPLETE! +150 NEXT RUN")
        }
        saveDailyState()
    }

    // ===== OYUNU BAŞLATMA VE DEVAM ETTİRME =====
    var adReviveUsed by remember { mutableStateOf(false) }

    fun resetMoves() {
        run.jumpTimer = 0
        run.duckTimer = 0
        run.jumpOffset = 0f
        run.slowMo = 1f
        isDucking = false
    }

    fun startGame(startLevel: Int) {
        refreshDay()
        obstacles.clear()
        powerUps.clear()
        weaponAmmos.clear()
        bullets.clear()
        effects.clear()
        coins.clear()
        particles.clear()
        resetMoves()
        run.boss = null
        run.magnetTicks = 0
        run.doubleTicks = 0
        run.trapTicks = 0
        run.shake = 0f
        run.playerX = 1f
        run.wolfX = 1f
        runCoins = 0
        tutorialStep = TUT_OFF

        score = (startLevel - 1) * POINTS_PER_LEVEL + pendingStartScore
        level = maxOf(startLevel, score / POINTS_PER_LEVEL + 1)
        ammoCount = (if (startLevel > 1) 5 else 0) + 2 * (upgrades[Upgrade.AMMO] ?: 0)
        bonusProgress = if (startLevel > 1 || pendingStartShield) 1f else 0f
        pendingStartScore = 0
        pendingStartShield = false
        saveDailyState()

        run.frame = 0
        run.spawnIn = 45
        run.startScore = score
        run.lastSuperBonus = score / SUPER_BONUS_EVERY
        run.lastWolfMilestone = score / 25
        run.wolfChase = 0.25f
        playerLane = 1

        bannerTitle = null
        popupText = null
        adReviveUsed = false
        caughtByWolf = false
        isPaused = false
        isGameOver = false
        hasStarted = true
    }

    fun startTutorial() {
        startGame(1)
        tutorialStep = TUT_MOVE
    }

    fun finishTutorial() {
        tutorialStep = TUT_OFF
        prefs.edit().putBoolean(KEY_TUTORIAL_DONE, true).apply()
        obstacles.clear()
        run.spawnIn = 45
        run.wolfChase = 0.25f
        run.lastWolfMilestone = score / 25
        banner("LEVEL $level", zoneOf(level).title)
    }

    fun revive(message: String) {
        obstacles.clear()
        bullets.clear()
        resetMoves()
        run.spawnIn = 45
        run.wolfChase = 0.2f
        run.lastWolfMilestone = score / 25
        bonusProgress = 1f
        caughtByWolf = false
        isPaused = false
        isGameOver = false
        popup(message)
    }

    // ===== ÖDÜLLÜ REKLAM =====
    var rewardedAd by remember { mutableStateOf<RewardedAd?>(null) }
    var isAdLoading by remember { mutableStateOf(false) }

    fun loadRewardedAd() {
        // Reklam, onay işlemi bitmeden istenmez
        if (!Consent.adsReady || isAdLoading || rewardedAd != null) return
        isAdLoading = true
        RewardedAd.load(
            context,
            Ads.rewardedId(context),
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    isAdLoading = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    isAdLoading = false
                }
            }
        )
    }

    fun showReviveAd() {
        val ad = rewardedAd ?: return
        val activity = context as? Activity ?: return
        var earned = false
        rewardedAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            // Oyun ancak reklam kapanınca devam eder; yoksa reklamın arkasında oynanırdı.
            override fun onAdDismissedFullScreenContent() {
                if (earned) {
                    adReviveUsed = true
                    ammoCount = maxOf(ammoCount, 5)
                    revive("REVIVED! KEEP RUNNING!")
                }
                loadRewardedAd()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                loadRewardedAd()
            }
        }
        ad.show(activity) { earned = true }
    }

    LaunchedEffect(Consent.adsReady) { loadRewardedAd() }

    // Onay penceresi açılışta, menüde ya da oyun bitince çıkar; koşuyu bölmez.
    LaunchedEffect(Consent.pendingForm, hasStarted, showGameOver) {
        if (!hasStarted || showGameOver) (context as? Activity)?.let { Consent.showPendingForm(it) }
    }

    // ===== EKRAN DURUMUNA BAĞLI İŞLER =====
    SideEffect { Ads.isPlaying = hasStarted }

    // Telefon çalınca ya da uygulamadan çıkınca oyun kendiliğinden durur.
    DisposableEffect(Unit) {
        val lifecycle = (context as? ComponentActivity)?.lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                inForeground = false
                if (hasStarted && !isGameOver) isPaused = true
                saveWallet()
            }
            if (event == Lifecycle.Event.ON_RESUME) inForeground = true
            if (event == Lifecycle.Event.ON_RESUME && !hasStarted && dailyDate.isNotEmpty()) refreshDay()
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    BackHandler(enabled = hasStarted || showShop) {
        when {
            showShop -> showShop = false
            isGameOver -> hasStarted = false
            else -> isPaused = !isPaused
        }
    }

    LaunchedEffect(level) {
        val candidate = (level / 5) * 5
        if (candidate > savedCheckpoint) {
            savedCheckpoint = candidate
            prefs.edit().putInt(KEY_CHECKPOINT, candidate).apply()
        }
    }

    // Puanlama penceresi oyunun ortasında değil, 5. bölümü gören oyuncu menüye dönünce bir kez sorulur.
    LaunchedEffect(hasStarted) {
        if (!hasStarted && level >= REVIEW_LEVEL && !prefs.getBoolean(KEY_REVIEW_ASKED, false)) {
            prefs.edit().putBoolean(KEY_REVIEW_ASKED, true).apply()
            val activity = context as? Activity ?: return@LaunchedEffect
            val manager = ReviewManagerFactory.create(context)
            manager.requestReviewFlow().addOnCompleteListener { task ->
                if (task.isSuccessful) manager.launchReviewFlow(activity, task.result)
            }
        }
    }

    LaunchedEffect(bannerId) {
        if (bannerTitle != null) {
            delay(1500L)
            bannerTitle = null
        }
    }
    LaunchedEffect(popupId) {
        if (popupText != null) {
            delay(900L)
            popupText = null
        }
    }
    // Çarpınca önce ekran sarsılır, sonuç ekranı yarım saniye sonra gelir.
    LaunchedEffect(isGameOver) {
        showGameOver = false
        if (isGameOver) {
            repeat(30) {
                withFrameNanos { }
                run.shake *= 0.9f
                drawTick++
            }
            run.shake = 0f
            drawTick++
            showGameOver = true
        }
    }

    LaunchedEffect(isGameOver) {
        if (isGameOver) {
            playSound(gameoverSoundId)
            saveWallet()
            loadRewardedAd()
            if (score > highScore) {
                highScore = score
                prefs.edit().putInt(KEY_HIGH_SCORE, highScore).apply()
            }
            // Görev, kayıtlı bölümden gelen puanı değil bu koşuda kazanılanı sayar
            val earned = score - run.startScore
            if (earned > dailyScoreBest) {
                dailyScoreBest = earned
                checkMissions()
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val laneWidthPx = with(density) { maxWidth.toPx() } / 3f
        val playerSizePx = minOf(with(density) { 130.dp.toPx() }, laneWidthPx)
        val playerY = screenHeightPx - with(density) { 380.dp.toPx() }
        // Çarpışma, oyuncunun başıyla değil gövdesinin ortasıyla hesaplanır.
        val playerCenterY = playerY + playerSizePx / 2f
        val u = screenHeightPx / REFERENCE_HEIGHT

        // ----- Engel üretimi -----
        fun addObstacle(lane: Int, kind: ObstacleKind, resId: Int = 0, procedural: Int = -1) {
            obstacles.add(Obstacle(lane, -190f * u, kind, resId, procedural))
            // Altınlar geçilemeyen engelin içinde kalmasın
            if (kind == ObstacleKind.GIANT) coins.removeAll { it.x.toInt() == lane && it.y < 30f * u }
        }

        fun burst(x: Float, y: Float, color: Color, count: Int, power: Float) {
            if (particles.size > 140) return
            repeat(count) {
                val angle = Random.nextFloat() * 2f * Math.PI.toFloat()
                val speed = power * u * (0.3f + Random.nextFloat())
                particles.add(
                    Particle(
                        x, y, cos(angle) * speed, sin(angle) * speed,
                        (4f + Random.nextFloat() * 8f) * u, color, fade = 0.03f + Random.nextFloat() * 0.04f
                    )
                )
            }
        }

        fun laneX(lane: Float) = laneWidthPx * (lane + 0.5f)
        val feetY = playerY + playerSizePx

        fun dust(count: Int) = burst(laneX(run.playerX), feetY, Color(0xAACCCCCC), count, 5f)

        /** Öğreticide üç şeride aynı engel konur, oyuncu doğru hareketi yapana kadar beklenir. */
        fun tutorialWall(kind: ObstacleKind) {
            for (lane in 0..2) addObstacle(
                lane, kind,
                when (kind) {
                    ObstacleKind.BARRICADE_LOW -> R.drawable.obs_hurdle_low
                    ObstacleKind.BARRICADE_HIGH -> R.drawable.obs_hurdle_high
                    else -> giantSprites[lane % 2]
                }
            )
        }

        fun spawnWave() {
            val roll = Random.nextFloat()
            when {
                level >= 3 && roll < 0.25f -> {
                    // Üç canavar yan yana yalnızca mermi varken gelir, yoksa bir şerit hep açık kalır.
                    val canShoot = ammoCount > 0 && obstacles.none { it.kind == ObstacleKind.GIANT }
                    val openLane = if (canShoot) -1 else Random.nextInt(3)
                    for (lane in 0..2) {
                        if (lane != openLane) addObstacle(lane, ObstacleKind.GIANT, giantSprites[lane % 2])
                    }
                }

                level >= 2 && roll < 0.47f -> {
                    addObstacle(0, ObstacleKind.BARRICADE_LOW, R.drawable.obs_hurdle_low)
                    addObstacle(1, ObstacleKind.BARRICADE_HIGH, R.drawable.obs_hurdle_high)
                    addObstacle(2, ObstacleKind.BARRICADE_LOW, R.drawable.obs_hurdle_low)
                }

                else -> {
                    val lane = Random.nextInt(3)
                    val type = Random.nextInt(3)
                    when {
                        type == 0 && Random.nextBoolean() ->
                            addObstacle(lane, ObstacleKind.BARRICADE_LOW, R.drawable.obs_hurdle_low)

                        type == 0 ->
                            addObstacle(lane, ObstacleKind.BARRICADE_HIGH, R.drawable.obs_hurdle_high)

                        type == 1 && level >= 2 ->
                            addObstacle(lane, ObstacleKind.GIANT, giantSprites.random())

                        zoneOf(level) == Zone.DESERT && Random.nextFloat() < 0.55f ->
                            addObstacle(
                                lane, ObstacleKind.NORMAL,
                                procedural = Random.nextInt(PROCEDURAL_TYPE_COUNT)
                            )

                        else -> addObstacle(lane, ObstacleKind.NORMAL, normalSprites(level).random())
                    }
                }
            }
        }

        /** Ödüller, üstünde yeni bir engel olmayan şeride konur. */
        fun freeLane(): Int {
            val lanes = (0..2).filter { lane -> obstacles.none { it.lane == lane && it.y < 150f * u } }
            return if (lanes.isEmpty()) Random.nextInt(3) else lanes.random()
        }

        fun endRun(byWolf: Boolean) {
            caughtByWolf = byWolf
            run.shake = 1f
            if (!byWolf) burst(laneX(run.playerX), playerCenterY, Color(0xFFFF5252), 30, 14f)
            vibrate(180)
            isGameOver = true
        }

        fun startBoss() {
            val zoneEnd = level % LEVELS_PER_ZONE == 0
            val hp = (4 + level * 2).coerceAtMost(20) + if (zoneEnd) 5 else 0
            val sprite = listOf(R.drawable.obs_vampire, R.drawable.obs_shaman_new, R.drawable.obs_tank)[(level - 1) % 3]
            run.boss = Boss(sprite, hp, laneX(1f), -300f * u)
            banner("BOSS!", "SHOOT IT DOWN!")
            vibrate(120)
        }

        fun finishLevel() {
            val oldZone = zoneOf(level)
            run.boss = null
            obstacles.clear()
            run.spawnIn = 60
            run.lastSuperBonus = score / SUPER_BONUS_EVERY
            run.lastWolfMilestone = score / 25
            run.wolfChase = 0.2f
            level++
            val zone = zoneOf(level)
            banner("LEVEL $level", if (zone != oldZone) "WELCOME TO ${zone.title}" else null)
        }

        fun bossDefeated(boss: Boss) {
            burst(boss.x, boss.y, Color(0xFFFFD700), 50, 22f)
            burst(boss.x, boss.y, Color(0xFFFF5722), 40, 16f)
            run.shake = 0.8f
            vibrate(150)
            playSound(collisionSoundId)
            addScore(200)
            wallet += BOSS_COINS
            runCoins += BOSS_COINS
            saveWallet()
            bonusProgress = 1f
            dailyGiantKills++
            checkMissions()
            finishLevel()
            popup("BOSS DEFEATED! +$BOSS_COINS COINS")
        }

        fun tickBoss(boss: Boss) {
            boss.age++
            if (boss.hitFlash > 0) boss.hitFlash--
            val restY = 720f * u
            if (boss.y < restY) {
                boss.y = minOf(restY, boss.y + 14f * u)
                return
            }
            if (boss.age % 80 == 0) boss.targetLane = Random.nextInt(3)
            val dx = laneX(boss.targetLane.toFloat()) - boss.x
            boss.x += dx.coerceIn(-9f * u, 9f * u)

            // Atışlar hep en az bir şeridi boş bırakır, üstünden de atlanabilir.
            val gap = (85 - level * 3).coerceAtLeast(50)
            if (boss.age % gap == 0) {
                val lane = ((boss.x / laneWidthPx).toInt()).coerceIn(0, 2)
                val lanes = if (level >= 4 && Random.nextFloat() < 0.35f) listOf(lane, (lane + 1) % 3) else listOf(lane)
                lanes.forEach {
                    obstacles.add(
                        Obstacle(it, boss.y + 60f * u, ObstacleKind.NORMAL, R.drawable.obs_grenade, speedMul = 0.65f)
                    )
                }
            }
            if (boss.age % 130 == 0 && weaponAmmos.isEmpty()) weaponAmmos.add(WeaponAmmo(freeLane(), -100f * u))
            if (boss.age > BOSS_MAX_TICKS) {
                finishLevel()
                popup("THE BOSS ESCAPED!")
            }
        }

        fun givePower(type: PowerType) {
            val ticks = POWER_TICKS + 100 * (upgrades[Upgrade.POWER] ?: 0)
            when (type) {
                PowerType.MAGNET -> {
                    run.magnetTicks = ticks
                    popup("MAGNET!")
                }

                PowerType.DOUBLE -> {
                    run.doubleTicks = ticks
                    popup("DOUBLE SCORE!")
                }

                PowerType.TRAP -> {
                    run.trapTicks = ticks
                    run.wolfChase = 0.2f
                    popup("WOLF TRAPPED!")
                }

                PowerType.SUPER -> {
                    bonusProgress = 1f
                    addScore(50)
                    popup("SUPER BONUS: FULL SHIELD!")
                }

                PowerType.BONUS -> {
                    bonusProgress = (bonusProgress + 0.35f).coerceAtMost(1f)
                    addScore(25)
                    popup("+${if (run.doubleTicks > 0) 50 else 25} BONUS & SHIELD!")
                }
            }
        }

        /** Öğretici adımlarını ilerletir. Dünya oyuncuyu beklerken true döner. */
        fun tickTutorial(): Boolean {
            val jumping = run.jumpTimer > 0
            val ducking = run.duckTimer > 0
            val nearest = obstacles.filter { it.y < playerCenterY - 60f * u }.maxOfOrNull { it.y }
            val distance = if (nearest == null) Float.MAX_VALUE else playerCenterY - nearest
            return when (tutorialStep) {
                TUT_JUMP -> {
                    if (obstacles.isEmpty()) {
                        tutorialStep = TUT_DUCK
                        tutorialWall(ObstacleKind.BARRICADE_HIGH)
                    }
                    distance < 260f * u && !jumping
                }

                TUT_DUCK -> {
                    if (obstacles.isEmpty()) {
                        tutorialStep = TUT_FIRE
                        ammoCount = maxOf(ammoCount, 5)
                        tutorialWall(ObstacleKind.GIANT)
                    }
                    distance < 260f * u && !ducking
                }

                TUT_FIRE -> {
                    if (ammoCount == 0) ammoCount = 5
                    if (obstacles.isEmpty()) {
                        tutorialStep = TUT_BONUS
                        run.frame = 0
                        for (lane in 0..2) powerUps.add(PowerUp(lane, -100f * u, PowerType.BONUS))
                    }
                    distance < 700f * u && obstacles.any { it.lane == playerLane && it.y < playerCenterY }
                }

                TUT_BONUS -> {
                    if (run.frame > 200) finishTutorial()
                    false
                }

                else -> false
            }
        }

        // ----- Oyunun bir adımı (saniyede 50 kez) -----
        fun tick() {
            run.frame++
            val inTutorial = tutorialStep != TUT_OFF
            val holding = inTutorial && tickTutorial()

            if (run.jumpTimer > 0) {
                run.jumpTimer--
                if (run.jumpTimer == 0) {
                    resetMoves()
                    dust(10)
                }
            } else if (run.duckTimer > 0) {
                run.duckTimer--
                if (run.duckTimer % 4 == 0) dust(2)
                if (run.duckTimer == 0) resetMoves()
            } else if (run.frame % 12 == 0) {
                dust(2)
            }

            // Karakter ve kurt yeni şeride kayarak geçer
            run.playerX += (playerLane - run.playerX) * 0.30f
            run.wolfX += (playerLane - run.wolfX) * 0.14f
            run.shake *= 0.86f

            if (run.magnetTicks > 0) run.magnetTicks--
            if (run.doubleTicks > 0) run.doubleTicks--
            if (run.trapTicks > 0) run.trapTicks--
            magnetSeconds = (run.magnetTicks + 49) / 50
            doubleSeconds = (run.doubleTicks + 49) / 50
            trapSeconds = (run.trapTicks + 49) / 50

            val step = if (holding) 0f else speedFor(level) * run.slowMo * u
            run.step = step
            run.roadOffset += step
            obstacles.forEach { it.y += step * it.speedMul }
            powerUps.forEach { it.y += step }
            weaponAmmos.forEach { it.y += step }
            coins.forEach { it.y += step }
            bullets.forEach { it.y -= 40f * u }
            effects.forEach { eff ->
                eff.radius += (if (eff.isFireworks) 18f else if (eff.isSuperFlash) 24f else 12f) * u
                eff.alpha -= if (eff.isFireworks) 0.05f else if (eff.isSuperFlash) 0.04f else 0.07f
            }
            effects.removeAll { it.alpha <= 0f }
            particles.forEach {
                it.x += it.vx
                it.y += it.vy + step * 0.5f
                it.life -= it.fade
            }
            particles.removeAll { it.life <= 0f }

            // Kurt yavaş yavaş yaklaşır, her 25 puanda geri düşer. Tuzakta ve canavarla savaşırken durur.
            if (run.trapTicks == 0 && run.boss == null && !inTutorial) {
                run.wolfChase = (run.wolfChase + speedFor(level) * run.slowMo / 18000f).coerceAtMost(0.95f)
            }
            val milestone = score / 25
            if (milestone > run.lastWolfMilestone) {
                val passed = milestone - run.lastWolfMilestone
                run.lastWolfMilestone = milestone
                run.wolfChase = (run.wolfChase - 0.18f * passed).coerceAtLeast(0.2f)
            }
            if (run.wolfChase >= 0.94f) {
                if (bonusProgress > 0f) {
                    run.wolfChase = 0.35f
                    bonusProgress = (bonusProgress - shieldCost()).coerceAtLeast(0f)
                    run.shake = 0.4f
                    popup("WOLF BLOCKED!")
                } else {
                    endRun(byWolf = true)
                    return
                }
            }

            val boss = run.boss
            if (boss != null) {
                tickBoss(boss)
            } else if (!inTutorial) {
                if (--run.spawnIn <= 0) {
                    spawnWave()
                    run.spawnIn = spawnGapFor(level)
                }
                if (run.frame % (if (level > 3) 180 else 90) == 0) {
                    powerUps.add(PowerUp(freeLane(), -100f * u, PowerType.BONUS))
                }
                if (level >= 2 && run.frame % 180 == 0) {
                    val taken = powerUps.lastOrNull()?.takeIf { it.y < 0f }?.lane
                    val lane = freeLane().let { if (it == taken) (it + 1) % 3 else it }
                    weaponAmmos.add(WeaponAmmo(lane, -100f * u))
                }
                if (score / SUPER_BONUS_EVERY > run.lastSuperBonus) {
                    run.lastSuperBonus = score / SUPER_BONUS_EVERY
                    powerUps.add(PowerUp(freeLane(), -300f * u, PowerType.SUPER))
                }
                if (run.frame % 600 == 400) {
                    val type = listOf(PowerType.MAGNET, PowerType.DOUBLE, PowerType.TRAP).random()
                    powerUps.add(PowerUp(freeLane(), -250f * u, type))
                }
                if (run.frame % 150 == 75) {
                    val lane = freeLane().toFloat()
                    repeat(5) { coins.add(Coin(lane, (-120f - it * 105f) * u)) }
                }
            }

            // Mermiler
            val bulletIter = bullets.iterator()
            var bossKilled = false
            while (bulletIter.hasNext()) {
                val b = bulletIter.next()
                val hit = obstacles.filter { it.lane == b.lane && abs(b.y - it.y) < 45f * u }
                    .maxByOrNull { it.y }
                if (hit != null) {
                    bulletIter.remove()
                    obstacles.remove(hit)
                    if (hit.kind == ObstacleKind.GIANT) {
                        bonusProgress = (bonusProgress + 0.40f).coerceAtMost(1f)
                        addScore(50)
                        popup("MONSTER DESTROYED! +50")
                        dailyGiantKills++
                        checkMissions()
                    } else {
                        addScore(10)
                        popup("OBSTACLE HIT! +10")
                    }
                    effects.add(PowerUpEffect(hit.lane, hit.y, 30f * u, isFireworks = true))
                    burst(laneX(hit.lane.toFloat()), hit.y, Color(0xFFFF9100), 16, 12f)
                    vibrate(40)
                } else if (boss != null && boss.hp > 0 && b.y < boss.y + 130f * u &&
                    abs(laneX(b.lane.toFloat()) - boss.x) < laneWidthPx * 0.75f
                ) {
                    bulletIter.remove()
                    boss.hp--
                    boss.hitFlash = 6
                    burst(laneX(b.lane.toFloat()), boss.y + 110f * u, Color(0xFFFFEB3B), 10, 10f)
                    vibrate(30)
                    if (boss.hp == 0) bossKilled = true
                } else if (b.y < -50f * u) {
                    bulletIter.remove()
                }
            }
            if (bossKilled && boss != null) bossDefeated(boss)

            // Ekrandan çıkanlar
            val bottom = screenHeightPx + 200f * u
            val passed = obstacles.count { it.y > bottom }
            if (passed > 0) {
                obstacles.removeAll { it.y > bottom }
                addScore(passed)
                playSound(pointSoundId)
            }
            powerUps.removeAll { it.y > bottom }
            weaponAmmos.removeAll { it.y > bottom }
            coins.removeAll { it.y > bottom }

            // Altınlar
            val coinIter = coins.iterator()
            while (coinIter.hasNext()) {
                val coin = coinIter.next()
                if (run.magnetTicks > 0 && coin.y > playerCenterY - 1000f * u && coin.y < playerCenterY + 200f * u) {
                    coin.x += (run.playerX - coin.x) * 0.22f
                    coin.y += (playerCenterY - coin.y) * 0.10f
                }
                if (abs(coin.x - run.playerX) > 0.45f || abs(coin.y - playerCenterY) > 80f * u) continue
                coinIter.remove()
                wallet++
                runCoins++
                burst(laneX(coin.x), coin.y, Color(0xFFFFD700), 5, 7f)
                playSound(coinSoundId)
            }

            // Toplananlar
            val puIter = powerUps.iterator()
            while (puIter.hasNext()) {
                val pu = puIter.next()
                if (pu.lane != playerLane || abs(pu.y - playerCenterY) > 90f * u) continue
                puIter.remove()
                effects.add(PowerUpEffect(pu.lane, pu.y, 20f * u, isSuperFlash = pu.type != PowerType.BONUS))
                givePower(pu.type)
                playSound(pointSoundId)
                vibrate(25)
                dailyBonusCollected++
                checkMissions()
            }
            val ammoIter = weaponAmmos.iterator()
            while (ammoIter.hasNext()) {
                val box = ammoIter.next()
                if (box.lane != playerLane || abs(box.y - playerCenterY) > 90f * u) continue
                ammoIter.remove()
                ammoCount += AMMO_PER_BOX
                // Canavar savaşı uzatılarak puan toplanmasın
                if (run.boss == null) addScore(50)
                popup("+$AMMO_PER_BOX AMMO!")
                playSound(pointSoundId)
                vibrate(25)
            }

            // Çarpışma
            val jumping = run.jumpTimer > 0
            val ducking = run.duckTimer > 0
            val obsIter = obstacles.iterator()
            while (obsIter.hasNext()) {
                if (inTutorial) break
                val obs = obsIter.next()
                if (obs.lane != playerLane || abs(obs.y - playerCenterY) > 60f * u) continue
                val collided = when (obs.kind) {
                    ObstacleKind.BARRICADE_LOW -> !jumping
                    ObstacleKind.BARRICADE_HIGH -> !ducking
                    ObstacleKind.GIANT -> true
                    ObstacleKind.NORMAL -> !jumping && !ducking
                }
                if (!collided) continue
                if (bonusProgress > 0f) {
                    obsIter.remove()
                    addScore(15)
                    bonusProgress = (bonusProgress - shieldCost()).coerceAtLeast(0f)
                    popup("SHIELD BLOCKED! +15")
                    burst(laneX(run.playerX), playerCenterY, Color(0xFF40C4FF), 20, 12f)
                    run.shake = 0.5f
                    playSound(pointSoundId)
                    vibrate(80)
                } else {
                    playSound(collisionSoundId)
                    endRun(byWolf = false)
                    return
                }
            }

            // Bölüm puanı dolunca canavar gelir; yenilince sonraki bölüm başlar.
            if (!inTutorial && run.boss == null && score >= level * POINTS_PER_LEVEL) startBoss()
        }

        fun jump() {
            if (run.jumpTimer > 0) return
            resetMoves()
            run.jumpTimer = JUMP_TICKS
            run.slowMo = 0.55f
            dust(8)
            playSound(jumpSoundId)
        }

        fun duck() {
            if (run.duckTimer > 0) return
            resetMoves()
            run.duckTimer = DUCK_TICKS
            run.slowMo = 0.60f
            isDucking = true
        }

        fun moveLane(dir: Int) {
            val target = (playerLane + dir).coerceIn(0, 2)
            if (target == playerLane) return
            playerLane = target
            dust(6)
            if (tutorialStep == TUT_MOVE) {
                tutorialStep = TUT_JUMP
                tutorialWall(ObstacleKind.BARRICADE_LOW)
            }
        }

        LaunchedEffect(hasStarted, isGameOver, isPaused, screenHeightPx) {
            if (!hasStarted || isGameOver || isPaused) return@LaunchedEffect
            var last = withFrameNanos { it }
            var pending = 0L
            while (!isGameOver) {
                val now = withFrameNanos { it }
                pending += (now - last).coerceIn(0L, 100_000_000L)
                last = now
                while (pending >= TICK_NANOS && !isGameOver) {
                    pending -= TICK_NANOS
                    tick()
                }
                run.lead = if (isGameOver) 0f else pending.toFloat() / TICK_NANOS
                run.jumpOffset = if (run.jumpTimer > 0) {
                    val progress = (JUMP_TICKS - run.jumpTimer + run.lead) / JUMP_TICKS
                    -380f * u * sin(progress.coerceIn(0f, 1f) * Math.PI).toFloat()
                } else 0f
                drawTick++
            }
        }

        val swipeThreshold = with(density) { 14.dp.toPx() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(hasStarted, isGameOver, isPaused) {
                    // Her kaydırma tek hareket yapar: yavaş kaydırma da algılanır, hızlısı iki şerit atlatmaz.
                    var dragX = 0f
                    var dragY = 0f
                    var handled = false
                    detectDragGestures(
                        onDragStart = {
                            dragX = 0f
                            dragY = 0f
                            handled = false
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragX += amount.x
                            dragY += amount.y
                            val active = hasStarted && !isGameOver && !isPaused
                            if (active && !handled && maxOf(abs(dragX), abs(dragY)) > swipeThreshold) {
                                handled = true
                                if (abs(dragX) > abs(dragY)) {
                                    moveLane(if (dragX > 0) 1 else -1)
                                } else if (dragY < 0) {
                                    if (tutorialStep != TUT_DUCK) jump()
                                } else {
                                    if (tutorialStep != TUT_JUMP) duck()
                                }
                            }
                        }
                    )
                }
        ) {
            if (showSplash) {
                SplashContent(splashProgress)
            } else if (showShop) {
                ShopScreen(
                    coins = wallet,
                    selected = character,
                    owned = ownedCharacters,
                    upgradeLevels = upgrades,
                    sprites = sprites,
                    onCharacter = { c ->
                        val isOwned = c.price == 0 || c.id in ownedCharacters
                        if (isOwned || wallet >= c.price) {
                            if (!isOwned) {
                                wallet -= c.price
                                ownedCharacters = ownedCharacters + c.id
                            }
                            character = c
                            prefs.edit()
                                .putInt(KEY_COINS, wallet)
                                .putStringSet(KEY_OWNED, ownedCharacters)
                                .putString(KEY_CHARACTER, c.id)
                                .apply()
                            playSound(pointSoundId)
                        }
                    },
                    onUpgrade = { upgrade ->
                        val current = upgrades[upgrade] ?: 0
                        val price = UPGRADE_PRICES.getOrNull(current)
                        if (price != null && wallet >= price) {
                            wallet -= price
                            upgrades[upgrade] = current + 1
                            prefs.edit().putInt(KEY_COINS, wallet).putInt(upgrade.key, current + 1).apply()
                            playSound(pointSoundId)
                        }
                    },
                    onBack = { showShop = false }
                )
            } else if (!hasStarted) {
                Canvas(Modifier.fillMaxSize()) {
                    val scale = size.height / REFERENCE_HEIGHT
                    drawRoad(zoneOf(savedCheckpoint), 0f, scale)
                    drawRect(Color(0xB3000000))
                }
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("KAGİ STUDİO PRESENTS", color = Color.LightGray, fontSize = 14.sp, letterSpacing = 2.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("SHADOW RUN", color = Color.Yellow, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                    if (highScore > 0) {
                        Text("High Score: $highScore", color = Color.White, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    CoinText(wallet, 20)
                    Canvas(Modifier.padding(top = 12.dp).size(150.dp)) {
                        drawGlow(Color(0x6600FFFF), size.width / 2f, size.height / 2f, size.width * 0.6f)
                        drawSprite(
                            sprites[character.frames[0]], size.width / 2f, size.height / 2f, size.height,
                            colorFilter = if (character.dark) softBrightFilter else vividFilter
                        )
                    }
                    Text(character.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = {
                            if (prefs.getBoolean(KEY_TUTORIAL_DONE, false) || highScore > 0) startGame(savedCheckpoint)
                            else startTutorial()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Yellow)
                    ) {
                        Text(
                            if (savedCheckpoint > 1) "START GAME (LVL $savedCheckpoint)" else "START GAME",
                            color = Color.Black,
                            fontSize = 18.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ActionButton("🛒 SHOP", Color(0xFF00C853), Color.White) { showShop = true }
                        ActionButton("HOW TO PLAY", Color(0xFF3949AB), Color.White) { startTutorial() }
                    }
                    Spacer(Modifier.height(24.dp))
                    DailyMissions(
                        dailyScoreBest, dailyGiantKills, dailyBonusCollected,
                        m1Claimed, m2Claimed, m3Claimed, pendingStartScore, pendingStartShield
                    )
                    if (Consent.privacyOptionsRequired) {
                        Spacer(Modifier.height(16.dp))
                        ActionButton("🔒 Ad Privacy Options", Color.DarkGray, Color.White) {
                            (context as? Activity)?.let { Consent.showPrivacyOptions(it) }
                        }
                    }
                }
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    drawTick // her karede yeniden çiz
                    val step = run.step * run.lead
                    val shakeX = sin(run.frame * 2.1f + drawTick * 1.7f) * run.shake * 26f * u
                    val shakeY = cos(run.frame * 1.7f + drawTick * 2.3f) * run.shake * 18f * u
                    drawRoad(zoneOf(level), run.roadOffset + step, u)

                    translate(shakeX, shakeY) {
                    // Kurt
                    val caught = isGameOver && caughtByWolf
                    val chase = run.wolfChase.coerceIn(0.2f, 0.95f)
                    val wolfSize = if (caught) 150.dp.toPx() else (100.dp + 25.dp * chase).toPx()
                    val wolfGap = when {
                        caught -> (-15).dp.toPx()
                        run.trapTicks > 0 -> 75.dp.toPx()
                        else -> 45.dp.toPx() * (1f - chase)
                    }
                    val wolfX = laneX(run.wolfX)
                    val wolfCy = playerY + playerSizePx + wolfGap + wolfSize / 2f
                    drawGlow(if (run.trapTicks > 0) Color(0x9940C4FF) else Color(0x99FF2222), wolfX, wolfCy, wolfSize * 0.8f)
                    drawSprite(
                        sprites[if (run.frame / 11 % 2 == 0) R.drawable.wolf_run_a else R.drawable.wolf_run_b],
                        wolfX, wolfCy, wolfSize, colorFilter = softBrightFilter
                    )
                    if (run.trapTicks > 0) {
                        drawCircle(
                            Color(0xFF40C4FF), wolfSize * 0.5f, Offset(wolfX, wolfCy), style = Stroke(6f * u)
                        )
                    }

                    coins.forEach { drawCoin(laneX(it.x), it.y + step, run.frame, u) }
                    powerUps.forEach { drawPowerUp(it, laneWidthPx, it.y + step, u) }
                    weaponAmmos.forEach { drawAmmoBox(laneWidthPx * (it.lane + 0.5f), it.y + step, u) }
                    obstacles.forEach { obs ->
                        val size = minOf(
                            when (obs.kind) {
                                ObstacleKind.BARRICADE_LOW -> 95.dp
                                ObstacleKind.BARRICADE_HIGH -> 105.dp
                                ObstacleKind.GIANT -> 140.dp
                                ObstacleKind.NORMAL -> 75.dp
                            }.toPx(),
                            laneWidthPx
                        )
                        val cx = laneWidthPx * (obs.lane + 0.5f)
                        val cy = obs.y + step * obs.speedMul
                        val glow = when {
                            obs.resId == R.drawable.obs_shaman_new -> Color(0x8800E5FF)
                            obs.resId == R.drawable.obs_vampire -> Color(0x99FF0055)
                            obs.kind == ObstacleKind.NORMAL -> Color(0x7700FFFF)
                            else -> Color(0x77FF3B30)
                        }
                        drawGlow(glow, cx, cy, size * 0.75f)
                        if (obs.proceduralType >= 0) {
                            val left = cx - size / 2f
                            val top = cy - size / 2f
                            inset(left, top, this.size.width - left - size, this.size.height - top - size) {
                                drawZone2ProceduralObstacle(obs.proceduralType)
                            }
                        } else {
                            drawSprite(sprites[obs.resId], cx, cy, size, colorFilter = vividFilter)
                        }
                    }
                    run.boss?.let { boss ->
                        val bossSize = minOf(laneWidthPx * 1.35f, 190.dp.toPx())
                        val bob = sin(run.frame * 0.08f) * 14f * u
                        drawGlow(Color(0xAAFF1744), boss.x, boss.y + bob, bossSize * 0.8f)
                        drawSprite(
                            sprites[boss.resId], boss.x, boss.y + bob, bossSize,
                            colorFilter = if (boss.hitFlash > 0) flashFilter else vividFilter
                        )
                        drawBossBar(boss, 500f * u, u)
                    }
                    bullets.forEach { b ->
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFF00E5FF), Color(0xFFFF00FF), Color(0xFFFFD700)),
                                startY = b.y - 20f * u, endY = b.y + 20f * u
                            ),
                            topLeft = Offset(laneWidthPx * (b.lane + 0.5f) - 6f * u, b.y - 20f * u),
                            size = Size(12f * u, 40f * u),
                            cornerRadius = CornerRadius(4f * u)
                        )
                    }

                    // Oyuncu
                    val size = if (isDucking) playerSizePx * 0.7f else playerSizePx
                    val px = laneX(run.playerX)
                    val feet = feetY + run.jumpOffset
                    val py = feet - size / 2f
                    val height = (-run.jumpOffset / (380f * u)).coerceIn(0f, 1f)
                    val shadowW = size * (0.55f - 0.25f * height)
                    drawOval(
                        Color.Black.copy(alpha = 0.55f - 0.3f * height),
                        Offset(px - shadowW / 2f, feetY - 16f * u), Size(shadowW, 30f * u)
                    )
                    drawGlow(if (bonusProgress > 0f) Color(0xFFFF4500) else Color(0x6600FFFF), px, py, size * 0.6f)
                    val stride = run.frame / 6 % 2 == 0
                    val frames = character.frames
                    // Şerit değiştirirken gittiği yana hafifçe yatar
                    rotate((playerLane - run.playerX) * 16f, Offset(px, feet)) {
                        drawSprite(
                            sprites[if (stride) frames.first() else frames.last()], px, py, size,
                            mirrored = frames.size == 1 && stride,
                            colorFilter = if (character.dark) softBrightFilter else vividFilter
                        )
                    }
                    particles.forEach {
                        drawCircle(
                            it.color.copy(alpha = it.color.alpha * it.life.coerceIn(0f, 1f)),
                            it.radius * (0.4f + 0.6f * it.life.coerceIn(0f, 1f)), Offset(it.x, it.y)
                        )
                    }

                    effects.forEach { drawEffect(it, laneWidthPx * (it.lane + 0.5f), u) }
                    }
                }

                // ÜST BİLGİ PANELİ
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        Modifier
                            .background(Color(0x99000000), RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Text("Score: $score", color = Color.Yellow, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("Level: $level", color = Color.Cyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("AMMO: $ammoCount", color = Color(0xFF00FF66), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (bonusProgress > 0f) "🛡️ SHIELD ACTIVE" else "NO SHIELD",
                            color = if (bonusProgress > 0f) Color(0xFFFF7043) else Color.Gray,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(3.dp))
                        LinearProgressIndicator(
                            progress = { bonusProgress },
                            modifier = Modifier.size(140.dp, 8.dp),
                            color = when {
                                bonusProgress > 0.6f -> Color(0xFF00FF66)
                                bonusProgress > 0.3f -> Color(0xFFFFD700)
                                else -> Color(0xFFFF3B30)
                            },
                            trackColor = Color.DarkGray
                        )
                        if (magnetSeconds > 0) PowerTimer("MAGNET", magnetSeconds, Color(0xFFFF5252))
                        if (doubleSeconds > 0) PowerTimer("2X SCORE", doubleSeconds, Color(0xFFFFD700))
                        if (trapSeconds > 0) PowerTimer("WOLF TRAPPED", trapSeconds, Color(0xFF40C4FF))
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .padding(end = 10.dp)
                            .background(Color(0x99000000), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) { CoinText(wallet, 18) }
                    Button(
                        onClick = {
                            isSoundOn = !isSoundOn
                            prefs.edit().putBoolean(KEY_SOUND, isSoundOn).apply()
                        },
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSoundOn) Color(0xFF00E5FF) else Color.DarkGray
                        ),
                        modifier = Modifier.size(54.dp, 40.dp)
                    ) {
                        Text(if (isSoundOn) "🔊" else "🔇", fontSize = 16.sp)
                    }
                }

                // ATEŞ BUTONU
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 220.dp)
                        .size(54.dp)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    if (ammoCount > 0 && !isPaused && !isGameOver) {
                                        ammoCount--
                                        bullets.add(Bullet(playerLane, playerY))
                                        playSound(pointSoundId)
                                        vibrate(25)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val hasAmmo = ammoCount > 0
                    Canvas(Modifier.fillMaxSize()) {
                        drawPath(
                            trianglePath(
                                Offset(size.width / 2f, 0f),
                                Offset(size.width, size.height),
                                Offset(0f, size.height)
                            ),
                            color = if (hasAmmo) Color(0xFF00C853) else Color(0xFFD50000)
                        )
                    }
                    Text(
                        "Fire",
                        color = if (hasAmmo) Color.White else Color(0xFFFFD700),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 14.dp)
                    )
                }

                // DURDUR BUTONU
                Button(
                    onClick = { if (!isGameOver) isPaused = true },
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00C853)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 150.dp)
                        .size(50.dp)
                ) {
                    Canvas(Modifier.size(16.dp)) {
                        val bar = Size(size.width * 0.32f, size.height)
                        drawRect(Color.White, topLeft = Offset.Zero, size = bar)
                        drawRect(Color.White, topLeft = Offset(size.width - bar.width, 0f), size = bar)
                    }
                }

                popupText?.let { text ->
                    Text(
                        text,
                        color = Color(0xFF00E5FF),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 170.dp)
                    )
                }

                bannerTitle?.let {
                    Banner(it, bannerSubtitle, if (it.startsWith("BOSS")) Color(0xFFFF1744) else Color.Cyan)
                }

                if (tutorialStep != TUT_OFF && !isPaused) {
                    TutorialHint(tutorialStep) { finishTutorial() }
                }

                if (isPaused && !isGameOver) {
                    Overlay(0.75f) {
                        Text("GAME PAUSED", color = Color.Yellow, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(20.dp))
                        ActionButton("RESUME", Color(0xFF00E5FF), Color.Black) { isPaused = false }
                        Spacer(Modifier.height(12.dp))
                        ActionButton("💡 Feedback & Suggestions", Color(0xFFFF9800), Color.White) {
                            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:kemalcebeci1@gmail.com"))
                                .putExtra(Intent.EXTRA_SUBJECT, "Shadow Run - Feedback & Suggestions")
                            try {
                                context.startActivity(intent)
                            } catch (_: android.content.ActivityNotFoundException) {
                                // Telefonda e-posta uygulaması yok
                            }
                        }
                    }
                }

                if (isGameOver && showGameOver) {
                    Overlay(0.85f) {
                        Text("GAME OVER", color = Color.Red, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        if (caughtByWolf) {
                            Text("The wolf caught you! Collect bonuses to slow it down.", color = Color.LightGray, fontSize = 13.sp)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Total Score: $score", color = Color.White, fontSize = 20.sp)
                        Text("High Score: $highScore", color = Color.Yellow, fontSize = 18.sp)
                        Spacer(Modifier.height(6.dp))
                        CoinText(runCoins, 20)
                        Spacer(Modifier.height(14.dp))
                        DailyMissions(
                            dailyScoreBest, dailyGiantKills, dailyBonusCollected,
                            m1Claimed, m2Claimed, m3Claimed, pendingStartScore, pendingStartShield
                        )
                        Spacer(Modifier.height(20.dp))

                        if (!adReviveUsed) {
                            val ready = rewardedAd != null
                            ActionButton(
                                when {
                                    ready -> "📺 Watch Ad & Continue"
                                    isAdLoading -> "Ad loading..."
                                    else -> "No ad available"
                                },
                                Color(0xFF00C853), Color.White, enabled = ready
                            ) { showReviveAd() }
                            Spacer(Modifier.height(12.dp))
                        } else if (level >= 9 && pendingStartShield) {
                            ActionButton("⚡ Use Shield Reward to Revive", Color(0xFFFF5722), Color.White) {
                                pendingStartShield = false
                                saveDailyState()
                                ammoCount = maxOf(ammoCount, 5)
                                revive("SHIELD USED! KEEP RUNNING!")
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        if (!dailyReviveClaimed) {
                            ActionButton("🎁 Free Daily Revive (+150 Score)", Color(0xFFFF9800), Color.White) {
                                dailyReviveClaimed = true
                                saveDailyState()
                                score += 150
                                revive("DAILY REVIVE! +150")
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        ActionButton("PLAY AGAIN (LVL 1)", Color.Yellow, Color.Black) { startGame(1) }
                        Spacer(Modifier.height(12.dp))
                        ActionButton("MENU", Color.DarkGray, Color.White) { hasStarted = false }
                    }
                }
            }
        }
    }
}

// ===================== EKRAN PARÇALARI =====================

@Composable
private fun SplashContent(progress: Int) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("KAGİ STUDİO", color = Color.Yellow, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("LOADING... $progress%", color = Color.Cyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(20.dp))
        LinearProgressIndicator(
            progress = { progress / 100f },
            modifier = Modifier.size(240.dp, 10.dp),
            color = Color.Yellow,
            trackColor = Color.DarkGray
        )
    }
}

@Composable
private fun DailyMissions(
    scoreBest: Int,
    giantKills: Int,
    bonusCollected: Int,
    scoreDone: Boolean,
    giantsDone: Boolean,
    bonusDone: Boolean,
    pendingScore: Int,
    pendingShield: Boolean
) {
    Text("📋 DAILY MISSIONS", color = Color(0xFF00E5FF), fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    MissionLine("Earn $MISSION_SCORE_TARGET points in one run", scoreBest, MISSION_SCORE_TARGET, scoreDone)
    MissionLine("Defeat $MISSION_GIANT_TARGET monsters", giantKills, MISSION_GIANT_TARGET, giantsDone)
    MissionLine("Collect $MISSION_BONUS_TARGET bonuses", bonusCollected, MISSION_BONUS_TARGET, bonusDone)
    if (pendingScore > 0 || pendingShield) {
        val reward = listOfNotNull(
            "+$pendingScore score".takeIf { pendingScore > 0 },
            "shield".takeIf { pendingShield }
        ).joinToString(" & ")
        Spacer(Modifier.height(6.dp))
        Text("🎁 Next run: $reward", color = Color(0xFFFFD700), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MissionLine(label: String, value: Int, target: Int, done: Boolean) {
    Text(
        (if (done) "✅ " else "🎯 ") + "$label (${value.coerceAtMost(target)}/$target)",
        color = if (done) Color(0xFF00FF66) else Color.LightGray,
        fontSize = 13.sp
    )
}

@Composable
private fun PowerTimer(label: String, seconds: Int, color: Color) {
    Text("$label ${seconds}s", color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun TutorialHint(step: Int, onSkip: () -> Unit) {
    val (icon, text) = when (step) {
        TUT_MOVE -> "⬅️ ➡️" to "SWIPE LEFT OR RIGHT\nTO CHANGE LANE"
        TUT_JUMP -> "⬆️" to "SWIPE UP\nTO JUMP OVER LOW BARS"
        TUT_DUCK -> "⬇️" to "SWIPE DOWN\nTO SLIDE UNDER HIGH BARS"
        TUT_FIRE -> "🎯" to "TAP THE FIRE BUTTON\nTO DESTROY MONSTERS"
        else -> "🐺" to "COLLECT BONUSES\nTO KEEP THE WOLF AWAY"
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 240.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier
                .background(Color(0xCC000000), RoundedCornerShape(16.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(icon, fontSize = 34.sp)
            Text(
                text, color = Color.White, fontSize = 18.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            ActionButton("SKIP", Color.DarkGray, Color.White, onClick = onSkip)
        }
    }
}

@Composable
private fun Banner(title: String, subtitle: String?, color: Color) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 160.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, color = color, fontSize = 42.sp, fontWeight = FontWeight.Black)
        if (subtitle != null) {
            Text(subtitle, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Oyunun üstünü kaplayan karartma. Altındaki düğmelere dokunulmasını da engeller. */
@Composable
private fun Overlay(alpha: Float, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = alpha))
            .pointerInput(Unit) { detectTapGestures { } },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) { content() }
}

@Composable
private fun ActionButton(
    text: String,
    color: Color,
    textColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = color, disabledContainerColor = Color.DarkGray)
    ) {
        Text(text, color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

// ===================== ÇİZİMLER =====================

private fun DrawScope.drawGlow(color: Color, cx: Float, cy: Float, radius: Float) {
    val center = Offset(cx, cy)
    drawCircle(
        brush = Brush.radialGradient(listOf(color, Color.Transparent), center = center, radius = radius),
        center = center,
        radius = radius
    )
}

private val bonusLabelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
    color = android.graphics.Color.rgb(255, 215, 0)
    textAlign = android.graphics.Paint.Align.CENTER
    typeface = android.graphics.Typeface.DEFAULT_BOLD
}

private fun DrawScope.drawCoin(cx: Float, cy: Float, frame: Int, u: Float) {
    // Altın kendi etrafında dönüyormuş gibi daralıp genişler
    val turn = 0.35f + 0.65f * abs(cos(frame * 0.09f))
    val r = 30f * u
    drawOval(Color(0xFFB26A00), Offset(cx - r * turn, cy - r), Size(r * 2f * turn, r * 2f))
    drawOval(Color(0xFFFFD700), Offset(cx - r * turn * 0.8f, cy - r * 0.8f), Size(r * 1.6f * turn, r * 1.6f))
    drawOval(Color(0xFFFFF3B0), Offset(cx - r * turn * 0.45f, cy - r * 0.5f), Size(r * 0.4f * turn, r * 0.8f))
}

private fun DrawScope.drawPowerUp(pu: PowerUp, laneWidth: Float, cy: Float, u: Float) {
    val cx = laneWidth * (pu.lane + 0.5f)
    val center = Offset(cx, cy)
    val color = when (pu.type) {
        PowerType.BONUS -> Color(0xFF1E90FF)
        PowerType.SUPER -> Color(0xFFFF6D00)
        PowerType.MAGNET -> Color(0xFFFF1744)
        PowerType.DOUBLE -> Color(0xFFAA00FF)
        PowerType.TRAP -> Color(0xFF00B0FF)
    }
    val r = (if (pu.type == PowerType.BONUS) 46f else 60f) * u
    drawGlow(color.copy(alpha = 0.7f), cx, cy, r * 1.8f)
    drawCircle(Color(0xFF10122A), r, center)
    drawCircle(color, r, center, style = Stroke(8f * u))
    when (pu.type) {
        PowerType.BONUS, PowerType.SUPER -> {
            // Yıldız
            val star = Path()
            for (i in 0 until 10) {
                val rr = r * if (i % 2 == 0) 0.72f else 0.32f
                val a = (-90f + i * 36f) * (Math.PI.toFloat() / 180f)
                val x = cx + rr * cos(a)
                val y = cy + rr * sin(a)
                if (i == 0) star.moveTo(x, y) else star.lineTo(x, y)
            }
            star.close()
            drawPath(star, if (pu.type == PowerType.SUPER) Color(0xFFFFD700) else Color(0xFF80D8FF))
        }

        PowerType.MAGNET -> {
            drawArc(
                color, 180f, 180f, false, Offset(cx - r * 0.42f, cy - r * 0.5f), Size(r * 0.84f, r * 0.84f),
                style = Stroke(r * 0.28f)
            )
            for (side in listOf(-1f, 1f)) {
                val x = cx + side * r * 0.42f - r * 0.14f
                drawRect(color, Offset(x, cy - r * 0.08f), Size(r * 0.28f, r * 0.28f))
                drawRect(Color.White, Offset(x, cy + r * 0.2f), Size(r * 0.28f, r * 0.22f))
            }
        }

        PowerType.DOUBLE -> {
            bonusLabelPaint.textSize = r * 0.95f
            drawContext.canvas.nativeCanvas.drawText("2X", cx, cy + r * 0.34f, bonusLabelPaint)
        }

        PowerType.TRAP -> {
            // Kapan dişleri
            for (i in -2..2) {
                val x = cx + i * r * 0.24f
                drawPath(
                    trianglePath(
                        Offset(x - r * 0.12f, cy + r * 0.3f), Offset(x, cy - r * 0.25f), Offset(x + r * 0.12f, cy + r * 0.3f)
                    ),
                    Color(0xFFE0F7FF)
                )
            }
            drawRect(color, Offset(cx - r * 0.62f, cy + r * 0.26f), Size(r * 1.24f, r * 0.16f))
        }
    }
    bonusLabelPaint.textSize = 34f * u
    val label = when (pu.type) {
        PowerType.BONUS -> "BONUS"
        PowerType.SUPER -> "SUPER BONUS"
        PowerType.MAGNET -> "MAGNET"
        PowerType.DOUBLE -> "DOUBLE"
        PowerType.TRAP -> "WOLF TRAP"
    }
    drawContext.canvas.nativeCanvas.drawText(label, cx, cy + r + 40f * u, bonusLabelPaint)
}

private fun DrawScope.drawAmmoBox(cx: Float, cy: Float, u: Float) {
    drawCircle(Color(0x66FF5252), radius = 62f * u, center = Offset(cx, cy - 12f * u))
    drawPath(
        trianglePath(
            Offset(cx - 20f * u, cy - 20f * u), Offset(cx + 20f * u, cy - 20f * u), Offset(cx, cy - 56f * u)
        ),
        Color(0xFFD32F2F)
    )
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFFE53935), Color(0xFF8E0000)), startY = cy - 20f * u, endY = cy + 26f * u
        ),
        topLeft = Offset(cx - 20f * u, cy - 20f * u),
        size = Size(40f * u, 46f * u)
    )
    drawLine(
        Color(0xFF3B0000), Offset(cx - 20f * u, cy + 14f * u), Offset(cx + 20f * u, cy + 14f * u),
        strokeWidth = 5f * u
    )
}

private fun DrawScope.drawEffect(eff: PowerUpEffect, cx: Float, u: Float) {
    val alpha = eff.alpha.coerceIn(0f, 1f)
    if (eff.isFireworks) {
        for (i in 0 until 8) {
            val angle = i * (Math.PI / 4.0)
            drawCircle(
                Color(0xFFFFD700).copy(alpha = alpha),
                radius = 8f * u,
                center = Offset(
                    cx + (eff.radius * 1.5f * cos(angle)).toFloat(),
                    eff.y + (eff.radius * 1.5f * sin(angle)).toFloat()
                )
            )
        }
    } else {
        drawCircle(
            (if (eff.isSuperFlash) Color(0xFFFFD700) else Color(0xFF00E5FF)).copy(alpha = alpha),
            radius = eff.radius,
            center = Offset(cx, eff.y),
            style = Stroke(width = (if (eff.isSuperFlash) 14f else 8f) * u)
        )
    }
}
