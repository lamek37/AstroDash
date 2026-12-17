package com.kagi.shadowrun

import android.app.Activity
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Avrupa (GDPR) reklam onayı. Mesajın kendisi AdMob'daki "Gizlilik ve mesajlaşma"
 * bölümünden gelir; gerekmeyen ülkelerde hiçbir şey gösterilmez.
 * Reklamlar ancak onay işlemi bitince ve onay durumu izin verince başlatılır.
 */
object Consent {
    private const val TAG = "ShadowRun"

    /** Gösterilmeyi bekleyen onay penceresi. Koşunun ortasında gösterilmez. */
    var pendingForm by mutableStateOf<ConsentForm?>(null)
        private set

    /** true olunca reklam yüklenebilir. */
    var adsReady by mutableStateOf(false)
        private set

    /** true ise oyuncuya seçimini değiştirebileceği bir düğme göstermek zorunludur. */
    var privacyOptionsRequired by mutableStateOf(false)
        private set

    private var checking = false
    private var checked = false
    private var adsStarted = false

    /** Onay durumu sorulurken true; açılış ekranı pencereyi kısa bir süre bekler. */
    val isChecking get() = checking

    /** Onay durumunu sorar. Başarısız olursa (ör. internet yok) sonraki çağrıda yeniden dener. */
    fun check(activity: Activity) {
        if (checked || checking) return
        checking = true
        val info = UserMessagingPlatform.getConsentInformation(activity)
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                if (info.consentStatus == ConsentInformation.ConsentStatus.REQUIRED) loadForm(activity)
                else finish(activity, success = true)
            },
            { error ->
                Log.w(TAG, "Onay durumu alınamadı: ${error.message}")
                finish(activity, success = false)
            }
        )
    }

    private fun loadForm(activity: Activity) {
        UserMessagingPlatform.loadConsentForm(
            activity,
            { form ->
                checking = false
                checked = true
                pendingForm = form
            },
            { error ->
                Log.w(TAG, "Onay penceresi yüklenemedi: ${error.message}")
                finish(activity, success = false)
            }
        )
    }

    fun showPendingForm(activity: Activity) {
        val form = pendingForm ?: return
        pendingForm = null
        form.show(activity) { error ->
            if (error != null) Log.w(TAG, "Onay penceresi gösterilemedi: ${error.message}")
            finish(activity, success = error == null)
        }
    }

    /** Oyuncunun önceki seçimini değiştirebildiği pencere. */
    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Gizlilik seçenekleri açılamadı: ${error.message}")
            finish(activity, success = true)
        }
    }

    private fun finish(activity: Activity, success: Boolean) {
        checking = false
        checked = success
        val info = UserMessagingPlatform.getConsentInformation(activity)
        privacyOptionsRequired =
            info.privacyOptionsRequirementStatus == PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds() && !adsStarted) {
            adsStarted = true
            MobileAds.initialize(activity.applicationContext) {
                activity.runOnUiThread { adsReady = true }
            }
        }
    }
}
