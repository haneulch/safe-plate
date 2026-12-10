@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package today.devlab.safeplate

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import org.json.JSONObject

private const val LAT = 37.5636
private const val LNG = 126.9838

@SuppressLint("MissingPermission")
private suspend fun position(context: Context): Location? {
    val locations = context.getSystemService(LocationManager::class.java)
    val providers =
        locations.getProviders(true).filter {
            it == LocationManager.GPS_PROVIDER || it == LocationManager.NETWORK_PROVIDER
        }
    val last =
        providers
            .mapNotNull { runCatching { locations.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    if (last != null && System.currentTimeMillis() - last.time in 0..120000L) return last
    return withTimeoutOrNull(8500) {
        suspendCancellableCoroutine { cont ->
            val listener =
                object : LocationListener {
                    override fun onLocationChanged(value: Location) {
                        locations.removeUpdates(this)
                        if (cont.isActive) cont.resume(value)
                    }

                    override fun onProviderDisabled(provider: String) {}

                    override fun onProviderEnabled(provider: String) {}

                    @Deprecated("Android platform callback")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                }
            cont.invokeOnCancellation { locations.removeUpdates(listener) }
            val registered =
                providers.map {
                    runCatching {
                            locations.requestLocationUpdates(
                                it,
                                0L,
                                0f,
                                listener,
                                Looper.getMainLooper(),
                            )
                        }
                        .isSuccess
                }
            if (registered.none { it } && cont.isActive) cont.resume(null)
        }
    }
}

private fun distances(m: PlateModel, lat: Double, lng: Double): List<JSONObject> =
    m.catalog.data
        .rows("restaurants")
        .map { row ->
            val result = FloatArray(1)
            Location.distanceBetween(lat, lng, row.getDouble("lat"), row.getDouble("lng"), result)
            JSONObject(row.toString()).put("distanceM", result[0].toInt())
        }
        .sortedBy { it.getInt("distanceM") }

private fun summary(m: PlateModel, menus: List<JSONObject>): Pair<String, String>? {
    if (menus.isEmpty()) return null
    val levels = menus.map { judge(m.profile, it).level }
    val g = levels.count { it == "g" }
    val y = levels.count { it == "y" }
    return when {
        g > 0 ->
            "g" to
                m.s
                    .getJSONArray("vSafe")
                    .getString((if (g > 1) 2 else 0) + (if (y > 0) 1 else 0))
                    .fmt(g, y)
        y > 0 -> "y" to m.s.getJSONArray("vCond").getString(if (y > 1) 1 else 0).fmt(y)
        else -> "r" to m.t("vNone")
    }
}

@Composable
fun Explore(m: PlateModel, open: (String, String) -> Unit) {
    val ctx = LocalContext.current
    val perms =
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    var granted by remember {
        mutableStateOf(
            perms.any { ctx.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        )
    }
    var asked by rememberSaveable { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            granted = it.values.any { allowed -> allowed }
            asked = true
        }
    LaunchedEffect(Unit) { if (!granted && !asked) permission.launch(perms) }
    var list by remember { mutableStateOf<List<JSONObject>?>(null) }
    var demo by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var here by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("") }
    val details = remember { mutableStateMapOf<String, JSONObject>() }
    LaunchedEffect(granted, asked, reload, m.lang) {
        if (!granted && !asked) return@LaunchedEffect
        list = null
        failed = false
        details.clear()
        val location = if (granted) position(ctx) else null
        here = location != null
        val lat = location?.latitude ?: LAT
        val lng = location?.longitude ?: LNG
        val fallback = distances(m, lat, lng)
        var items = fallback
        demo = true
        if (Cloud.enabled) {
            try {
                val result =
                    Cloud.query(
                        "restaurants?lat=" + lat + "&lng=" + lng + "&radius=2000&lang=" + m.lang
                    )
                items = result.rows("restaurants")
                demo = result.optString("source") == "mock"
                failed = result.optBoolean("degraded")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed = true
            }
        }
        list = items
        if (filter.isNotEmpty() && items.none { it.optString("foodCat") == filter }) filter = ""
        if (demo) fallback.forEach { details[it.getString("id")] = it }
        else
            items.take(8).chunked(3).forEach { group ->
                coroutineScope {
                    group.forEach { row ->
                        launch {
                            val id = row.getString("id")
                            try {
                                details[id] =
                                    Cloud.query(
                                            "restaurants/" +
                                                id +
                                                "?lang=" +
                                                m.lang +
                                                "&svc=" +
                                                row.optString("svcLang", m.lang)
                                        )
                                        .getJSONObject("restaurant")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
    }
    Page {
        val nat = m.catalog.item("nation", m.profile.nation)
        if (nat != null && nat.getString("id") != "kr") {
            Copy(
                m.t("recoTitle").fmt(nat.getString("flag"), nat.label("label", m.lang)),
                13,
                Muted,
                true,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                nat.rows("dishes")
                    .ifEmpty { m.catalog.data.rows("globalPicks") }
                    .forEachIndexed { i, menu ->
                        Column(Modifier.width(148.dp)) {
                            Copy(m.t("recoRank").fmt(i + 1), 11, Muted)
                            Dish(m, menu, 1)
                        }
                    }
            }
            Copy(m.t("recoSrc"), 11, Muted)
        }
        if (list != null && !here) Note("📍 " + m.t("locationFallback"))
        if (failed) {
            Note(m.t("loadError") + " · " + m.t("demoDataBadge"))
            Pill(m.t("retry")) { reload++ }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            m.s.ids("legend").forEachIndexed { i, v ->
                Box(Modifier.weight(1f)) { Badge(v, listOf("g", "y", "r")[i]) }
            }
        }
        val rows = list
        if (rows == null) {
            Copy(m.t("locating"))
            CircularProgressIndicator()
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (cat in
                    m.catalog.data.ids("foodFilters").filter { k ->
                        rows.any { it.optString("foodCat") == k }
                    }) {
                    Pill(
                        m.catalog.data.getJSONObject("foodNames").label(cat, m.lang),
                        filter == cat,
                    ) {
                        filter = if (filter == cat) "" else cat
                    }
                }
            }
            val filtered = rows.filter { filter.isEmpty() || it.optString("foodCat") == filter }
            val areas =
                mapOf(
                    "ko" to ("현재 위치" to "서울 명동"),
                    "en" to ("you" to "Myeongdong"),
                    "ja" to ("現在地" to "ソウル明洞"),
                    "zh" to ("当前位置" to "首尔明洞"),
                    "ar" to ("موقعك" to "ميونغدونغ"),
                )
            val area = areas.getValue(m.lang)
            Copy(
                m.t("restCount").fmt(if (here) area.first else area.second, filtered.size),
                14,
                Muted,
                true,
            )
            if (demo) Badge(m.t("demoDataBadge"), "y")
            for (row in filtered) {
                val id = row.getString("id")
                Box(Modifier.clickable { open(id, row.optString("svcLang", m.lang)) }) {
                    Panel {
                        val verdict = summary(m, details[id]?.rows("menus").orEmpty())
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val color = shade(verdict?.first.orEmpty())
                            Box(
                                Modifier.size(46.dp)
                                    .background(
                                        color.copy(alpha = .11f),
                                        androidx.compose.foundation.shape.CircleShape,
                                    )
                                    .border(
                                        2.dp,
                                        color.copy(alpha = .28f),
                                        androidx.compose.foundation.shape.CircleShape,
                                    ),
                                contentAlignment = androidx.compose.ui.Alignment.Center,
                            ) {
                                Copy(
                                    when (verdict?.first) {
                                        "g" -> "✓"
                                        "y" -> "!"
                                        "r" -> "✕"
                                        else -> "···"
                                    },
                                    18,
                                    color,
                                    true,
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Copy(row.label("name", m.lang), 16, Ink, true)
                                if (row.optBoolean("halalCert")) Badge("HALAL", "g")
                                val meters = row.optInt("distanceM", -1)
                                val distance =
                                    when {
                                        meters < 0 -> ""
                                        meters < 1000 -> " · " + meters + "m"
                                        else ->
                                            String.format(Locale.ROOT, " · %.1fkm", meters / 1000.0)
                                    }
                                Copy(row.label("cat", m.lang) + distance, 12, Muted)
                                verdict?.let { Copy(it.second, 12, shade(it.first), true) }
                                Copy(m.t("srcTour"), 11, Muted)
                            }
                        }
                    }
                }
            }
        }
        Copy(m.t("exploreNote"), 11, Muted)
    }
}

@Composable
fun Restaurant(m: PlateModel, id: String, svc: String, back: () -> Unit) {
    var detail by remember { mutableStateOf<JSONObject?>(null) }
    var fail by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(id, svc, attempt) {
        fail = false
        val mock = m.catalog.data.rows("restaurants").find { it.getString("id") == id }
        try {
            detail =
                mock
                    ?: Cloud.query("restaurants/" + id + "?lang=" + m.lang + "&svc=" + svc)
                        .getJSONObject("restaurant")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            fail = true
        }
    }
    Page {
        Pill(m.t("back"), onClick = back)
        val row = detail
        if (fail) {
            Note(m.t("loadError"))
            Action(m.t("retry")) { attempt++ }
        } else if (row == null) CircularProgressIndicator()
        else {
            Lead(
                row.label("name", m.lang),
                row.label("cat", m.lang) +
                    " · " +
                    (if (row.has("address")) m.t("detailSub").fmt(row.label("address", m.lang))
                    else m.t("srcTour")),
            )
            if (row.optString("tel").isNotBlank()) Copy("☎ " + row.getString("tel"))
            val menus = row.rows("menus")
            summary(m, menus)?.let { Badge(it.second, it.first) }
            if (
                menus.any {
                    it.has("inference") &&
                        it.getJSONObject("inference").optString("confidence") != "high"
                }
            )
                Note(m.t("r_lowConfidence"))
            if (row.optString("source") == "mock") Badge(m.t("demoDataBadge"), "y")
            if (menus.isEmpty()) Note(m.t("menuUnknown"))
            menus.forEach { Dish(m, it) }
            Copy(m.t("detailNote"), 11, Muted)
        }
    }
}

@Composable
fun Dishes(m: PlateModel, openJournal: (String?) -> Unit) {
    var safeOnly by rememberSaveable { mutableStateOf(false) }
    val data = m.catalog.data
    Page {
        Lead(m.t("dishesTitle"), m.t("dishesSub"))
        Action(m.journalText("title")) { openJournal(null) }
        val stamps = remember(m) { m.journal.rows("foods").associateBy { it.label("name", "ko") } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(m.t("dishesAll"), !safeOnly) { safeOnly = false }
            Pill(m.t("dishesSafeOnly"), safeOnly) { safeOnly = true }
        }
        val dishes =
            data
                .rows("dishes")
                .map { it to judge(m.profile, it).level }
                .filter { !safeOnly || it.second == "g" }
        for (cat in data.ids("categories")) {
            val group =
                dishes
                    .filter { it.first.getString("cat") == cat }
                    .sortedBy { listOf("g", "y", "r").indexOf(it.second) }
            if (group.isNotEmpty())
                Copy(data.getJSONObject("categoryNames").label(cat, m.lang), 17, Ink, true)
            group.forEach { (menu, _) ->
                val stamp = stamps[menu.label("name", "ko")]
                Dish(m, menu, 3) {
                    if (stamp != null) Pill(m.journalText("memories")) { openJournal(stamp.getString("id")) }
                }
            }
        }
        if (dishes.isEmpty()) Note(m.t("dishesEmpty"))
    }
}
