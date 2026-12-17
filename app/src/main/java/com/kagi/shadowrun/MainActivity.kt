package com.kagi.shadowrun

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private var isAdShowing = false

    companion object {
        // Açılış reklamı uygulama her açıldığında yalnızca bir kez istenir
        private var appOpenAdRequested = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Koyu ekranda saat ve pil simgeleri beyaz görünsün
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        // 1. Bildirim Kanalını Kur
        setupNotificationChannel()

        // 2. Android 13+ Bildirim İzni İste
        requestNotificationPermission()

        // 3. 24 Saatlik Geri Çağırma Bildirimini Kur
        scheduleDailyReminder()

        setContent {
            GameScreen()
            // Açılış reklamı ancak onay işlemi bitince istenir
            LaunchedEffect(Consent.adsReady) {
                if (Consent.adsReady && !appOpenAdRequested) {
                    appOpenAdRequested = true
                    loadAndShowAppOpenAd()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // İnternet yokken açıldıysa, oyuna her dönüşte yeniden denenir
        Consent.check(this)
    }

    private fun setupNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channelId = "shadowrun_daily_channel"
            val channelName = "Daily Reminders"
            val channelDescription = "Daily mission reminders"
            val importance = NotificationManager.IMPORTANCE_DEFAULT

            val channel = NotificationChannel(channelId, channelName, importance).apply {
                description = channelDescription
            }

            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    1001
                )
            }
        }
    }

    private fun scheduleDailyReminder() {
        // Her açılışta baştan kurulur: bildirim, son oynayıştan 24 saat sonra gelir
        val dailyWorkRequest = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(24, TimeUnit.HOURS)
            .build()

        WorkManager.getInstance(applicationContext).enqueueUniquePeriodicWork(
            "ShadowRunDailyReminder",
            ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            dailyWorkRequest
        )
    }

    private fun loadAndShowAppOpenAd() {
        val request = AdRequest.Builder().build()
        AppOpenAd.load(
            this,
            Ads.appOpenId(this),
            request,
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    showAppOpenAd(ad)
                }

                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    // Reklam yuklenemezse oyun normal akisinda devam eder
                }
            }
        )
    }

    private fun showAppOpenAd(ad: AppOpenAd) {
        // Oyun başladıysa ya da ekran önde değilse reklam gösterme
        if (isAdShowing || Ads.isPlaying) return
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isAdShowing = false
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                isAdShowing = false
            }

            override fun onAdShowedFullScreenContent() {
                isAdShowing = true
            }
        }

        ad.show(this)
    }
}