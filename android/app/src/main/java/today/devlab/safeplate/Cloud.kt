package today.devlab.safeplate

import android.net.Uri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class HttpFailure(val status: Int) : IOException("HTTP " + status)

object Cloud {
    val enabled
        get() = BuildConfig.SUPABASE_URL.isNotBlank()

    const val callback = "today.devlab.safeplate://auth/callback"
    private val edge = "/functions/v1/safeplate/"

    fun authorize(challenge: String): Uri =
        Uri.parse(BuildConfig.SUPABASE_URL + "/auth/v1/authorize")
            .buildUpon()
            .appendQueryParameter("provider", "google")
            .appendQueryParameter("redirect_to", callback)
            .appendQueryParameter("code_challenge", challenge)
            .appendQueryParameter("code_challenge_method", "s256")
            .build()

    suspend fun request(
        path: String,
        method: String = "GET",
        body: JSONObject? = null,
        token: String? = null,
    ): JSONObject =
        withContext(Dispatchers.IO) {
            val conn = URL(BuildConfig.SUPABASE_URL + path).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 8000
                conn.readTimeout = 14000
                conn.instanceFollowRedirects = false
                conn.requestMethod = method
                conn.setRequestProperty("apikey", BuildConfig.PUBLIC_KEY)
                if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token)
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                if (conn.responseCode !in 200..299) throw HttpFailure(conn.responseCode)
                val result = conn.inputStream.bufferedReader().use { it.readText() }
                if (result.isBlank()) JSONObject() else JSONObject(result)
            } finally {
                conn.disconnect()
            }
        }

    suspend fun query(path: String) = request(edge + path)

    suspend fun profile(token: String, value: Profile? = null) =
        request(
            edge + "profile",
            if (value == null) "GET" else "PUT",
            value?.let { JSONObject().put("profile", it.json()) },
            token,
        )

    suspend fun stats(p: Profile) {
        val body =
            p.json().apply {
                remove("etc")
                remove("onboarded")
                put("hasEtc", p.etc.isNotBlank())
                put("v", 1)
            }
        request(edge + "stats", "POST", body)
    }
}
