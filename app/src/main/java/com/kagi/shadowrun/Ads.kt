package com.kagi.shadowrun

import android.content.Context
import android.content.pm.ApplicationInfo

/**
 * Reklam kimlikleri. Android Studio'dan çalıştırılan deneme (debug) sürümünde Google'ın test
 * reklamları, mağaza (release) sürümünde gerçek reklamlar kullanılır.
 */
object Ads {
    private const val APP_OPEN = "ca-app-pub-7390154207264947/3266591420"
    private const val REWARDED = "ca-app-pub-7390154207264947/5246419369"
    private const val TEST_APP_OPEN = "ca-app-pub-3940256099942544/9257395921"
    private const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"

    /** Oyun oynanırken true olur; açılış reklamı oyunun üstüne çıkmasın diye bakılır. */
    @Volatile
    var isPlaying = false

    fun appOpenId(context: Context) = if (isDebug(context)) TEST_APP_OPEN else APP_OPEN
    fun rewardedId(context: Context) = if (isDebug(context)) TEST_REWARDED else REWARDED

    private fun isDebug(context: Context) =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
}
