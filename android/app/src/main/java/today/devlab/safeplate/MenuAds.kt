package today.devlab.safeplate

import android.app.Activity
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.banner.AdSize
import com.google.android.libraries.ads.mobile.sdk.banner.AdView
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAd
import com.google.android.libraries.ads.mobile.sdk.banner.BannerAdRequest
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MenuAds(private val activity: Activity) {
    private val consent = UserMessagingPlatform.getConsentInformation(activity)
    private var requested = false
    var canLoad by mutableStateOf(false)
        private set
    var showPrivacyOptions by mutableStateOf(privacyOptionsRequired())
        private set

    fun requestConsent() {
        if (requested) return
        requested = true
        consent.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            {
                if (!activity.isDestroyed && !activity.isFinishing) {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { refresh() }
                }
            },
            {
                requested = false
                refresh()
            },
        )
    }

    fun openPrivacyOptions() {
        canLoad = false
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { refresh() }
    }

    private fun refresh() {
        canLoad = consent.canRequestAds()
        showPrivacyOptions = privacyOptionsRequired()
    }

    private fun privacyOptionsRequired() =
        consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
}

private var initialized = false

@Synchronized
private fun initializeAds(activity: Activity) {
    if (initialized) return
    MobileAds.initialize(
        activity.applicationContext,
        InitializationConfig.Builder(activity.getString(R.string.admob_app_id)).build(),
    ) {}
    initialized = true
}

@Composable
fun MenuBanner(activity: Activity, ads: MenuAds) {
    LaunchedEffect(ads) { ads.requestConsent() }
    if (!ads.canLoad) return
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(activity) {
        withContext(Dispatchers.IO) { initializeAds(activity) }
        ready = true
    }
    if (!ready) return
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = maxWidth.value.toInt()
        if (width <= 0) return@BoxWithConstraints
        key(width) {
            var loaded by remember { mutableStateOf(false) }
            AndroidView(
                modifier = Modifier.padding(vertical = if (loaded) 8.dp else 0.dp),
                factory = { context ->
                    AdView(context).apply {
                        val size = AdSize.getLargeAnchoredAdaptiveBannerAdSize(context, width)
                        loadAd(
                            BannerAdRequest.Builder(BuildConfig.MENU_BANNER_ID, size).build(),
                            object : AdLoadCallback<BannerAd> {
                                override fun onAdLoaded(ad: BannerAd) {
                                    post { loaded = true }
                                }

                                override fun onAdFailedToLoad(adError: LoadAdError) {
                                    Log.d("MenuBanner", "Banner unavailable: " + adError.code)
                                }
                            },
                        )
                    }
                },
                onRelease = { it.destroy() },
                update = {},
            )
        }
    }
}
