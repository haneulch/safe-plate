package today.devlab.safeplate

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

@Composable
fun Scan(m: PlateModel) {
    var input by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    fun lookup(value: String) {
        val digits = value.filter { it in '0'..'9' }
        if (digits != value || digits.length !in 8..14) {
            code = ""
            result = null
            loading = false
            message = "scanNotFound"
            return
        }
        input = digits
        code = digits
        attempt++
    }
    val scanner =
        rememberLauncherForActivityResult(ScanContract()) {
            it.contents?.let { value -> lookup(value) }
        }
    LaunchedEffect(attempt, code) {
        if (code.isEmpty()) return@LaunchedEffect
        result = null
        message = ""
        loading = true
        try {
            val mock =
                m.catalog.data.rows("products").find {
                    it.getJSONObject("product").getString("barcode") == code
                }
            result = mock ?: if (Cloud.enabled) Cloud.query("products/" + code) else null
            if (result == null) message = "scanNotFound"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = if (e is HttpFailure && e.status == 404) "scanNotFound" else "retry"
        } finally {
            loading = false
        }
    }
    Page {
        Lead(m.t("scanTitle"), m.t("scanSub"))
        if (!Cloud.enabled) Badge(m.t("demoDataBadge"), "y")
        Action(m.t("scanCameraBtn")) {
            scanner.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats("EAN_13", "EAN_8", "CODE_128")
                    .setOrientationLocked(false)
                    .setBeepEnabled(false)
                    .setPrompt(m.t("scanTitle"))
            )
        }
        Input(input, m.t("scanManualPh"), true) {
            input = it.filter { c -> c in '0'..'9' }.take(14)
        }
        Action(m.t("scanBtn"), input.length in 8..14) { lookup(input) }
        Copy(m.t("scanDemoHint"), 11, Muted)
        if (loading) CircularProgressIndicator()
        if (message == "retry") Action(m.t("retry")) { attempt++ }
        else if (message.isNotBlank()) Note(m.t(message))
        result?.let {
            val p = it.getJSONObject("product")
            Copy(
                listOf("maker", "category", "barcode")
                    .map { k -> p.optString(k) }
                    .filter { v -> v.isNotEmpty() }
                    .joinToString(" · "),
                12,
                Muted,
            )
            Dish(m, it.getJSONObject("menu"))
            Copy(m.t("scanIngredientsT"), 14, Ink, true)
            Copy(p.optString("ingredients").ifBlank { m.t("scanNoInfo") })
            if (it.optString("source") == "mock") Badge(m.t("demoDataBadge"), "y")
        }
    }
}
