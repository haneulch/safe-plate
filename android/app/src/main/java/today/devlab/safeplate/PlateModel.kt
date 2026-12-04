package today.devlab.safeplate

import android.app.Application
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class PlateModel(app: Application) : AndroidViewModel(app) {
    val catalog = Catalog(app)
    private val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    private val prefs =
        EncryptedSharedPreferences.create(
            app,
            "safeplate-native",
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    var profile by mutableStateOf(Profile.from(JSONObject(prefs.getString("profile", "{}")!!)))
        private set

    var lang by mutableStateOf(prefs.getString("lang", "en")!!)
        private set

    val s
        get() = catalog.strings(lang)

    fun t(id: String) = s.optString(id)

    fun label(group: String, id: String?) = catalog.item(group, id)?.label("label", lang).orEmpty()

    var session by mutableStateOf(prefs.getString("session", null)?.let(::JSONObject))
        private set

    var syncError by mutableStateOf(false)
        private set

    private val mutex = Mutex()
    private var debounce: Job? = null
    private var epoch = 0

    private fun save(p: Profile, dirty: Boolean) {
        profile = p
        prefs.edit().putString("profile", p.json().toString()).putBoolean("dirty", dirty).apply()
    }

    fun edit(p: Profile) {
        save(p, session != null)
        if (session != null) {
            debounce?.cancel()
            debounce =
                viewModelScope.launch {
                    delay(500)
                    sync()
                }
        }
    }

    fun nation(id: String?) {
        val next = catalog.item("nation", id)?.optString("lang")
        if (next != null) {
            lang = next
            prefs.edit().putString("lang", lang).apply()
        }
        edit(profile.copy(nation = id))
    }

    fun finishOnboarding() {
        edit(profile.copy(onboarded = true))
        val snapshot = profile
        if (Cloud.enabled) viewModelScope.launch { runCatching { Cloud.stats(snapshot) } }
    }

    private fun base64(bytes: ByteArray) =
        Base64.encodeToString(bytes, Base64.NO_PADDING or Base64.NO_WRAP or Base64.URL_SAFE)

    fun loginUri(): Uri {
        val verifier = base64(ByteArray(48).apply { SecureRandom().nextBytes(this) })
        prefs
            .edit()
            .putString("verifier", verifier)
            .putLong("loginAt", System.currentTimeMillis())
            .apply()
        return Cloud.authorize(
            base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        )
    }

    private fun persistSession(value: JSONObject) {
        value.put(
            "expires_at",
            System.currentTimeMillis() / 1000 + value.optLong("expires_in", 3600),
        )
        session = value
        prefs.edit().putString("session", value.toString()).apply()
    }

    fun callback(uri: Uri?) {
        if (
            uri == null ||
                uri.scheme != "today.devlab.safeplate" ||
                uri.host != "auth" ||
                uri.path != "/callback"
        )
            return
        val verifier = prefs.getString("verifier", null) ?: return
        val code = uri.getQueryParameter("code") ?: return
        prefs.edit().remove("verifier").apply()
        if (System.currentTimeMillis() - prefs.getLong("loginAt", 0) > 600000L) {
            syncError = true
            return
        }
        val attempt = ++epoch
        viewModelScope.launch {
            try {
                val token =
                    Cloud.request(
                        "/auth/v1/token?grant_type=pkce",
                        "POST",
                        JSONObject().put("auth_code", code).put("code_verifier", verifier),
                    )
                if (epoch != attempt) return@launch
                val newUser = token.getJSONObject("user").getString("id")
                val previousUser = prefs.getString("profileOwner", null)
                if (previousUser != null && previousUser != newUser) {
                    save(Profile(onboarded = profile.onboarded), false)
                }
                prefs.edit().putString("profileOwner", newUser).apply()
                persistSession(token)
                prefs.edit().putBoolean("dirty", false).apply()
                sync()
            } catch (e: Exception) {
                if (epoch == attempt) syncError = true
            }
        }
    }

    fun signOut() {
        val token = session?.optString("access_token")
        epoch++
        session = null
        debounce?.cancel()
        prefs.edit().remove("session").remove("verifier").putBoolean("dirty", false).apply()
        syncError = false
        if (token != null)
            viewModelScope.launch {
                runCatching { Cloud.request("/auth/v1/logout?scope=local", "POST", token = token) }
            }
    }

    fun sync() {
        if (session == null) return
        val attempt = epoch
        viewModelScope.launch {
            mutex.withLock {
                if (attempt != epoch) return@withLock
                try {
                    var auth = session ?: return@withLock
                    if (auth.getLong("expires_at") < System.currentTimeMillis() / 1000 + 90) {
                        auth =
                            Cloud.request(
                                "/auth/v1/token?grant_type=refresh_token",
                                "POST",
                                JSONObject().put("refresh_token", auth.getString("refresh_token")),
                            )
                        if (epoch != attempt) return@withLock
                        persistSession(auth)
                    }
                    val token = auth.getString("access_token")
                    val before = profile
                    if (!prefs.getBoolean("dirty", false)) {
                        val remote = Cloud.profile(token).optJSONObject("profile")
                        if (attempt != epoch || before != profile) return@withLock
                        if (remote != null) {
                            save(Profile.from(remote), false)
                            syncError = false
                            return@withLock
                        }
                    }
                    Cloud.profile(token, before)
                    if (epoch == attempt && before == profile) {
                        prefs.edit().putBoolean("dirty", false).apply()
                        syncError = false
                    }
                } catch (e: Exception) {
                    if (epoch == attempt) syncError = true
                }
            }
        }
    }
}
