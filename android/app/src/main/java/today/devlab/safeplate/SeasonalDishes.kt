package today.devlab.safeplate

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone

internal data class SeasonalPicks(val featured: List<JSONObject>, val recommended: Set<String>)

private fun JSONObject.translation(key: String, lang: String): String? =
    (optJSONObject(key)?.opt(lang) as? String)?.takeIf { it.isNotBlank() }

private fun JSONObject.hasRecipeTranslation(lang: String, names: JSONObject, units: JSONObject): Boolean {
    if (translation("name", lang) == null || names.translation(getString("season"), lang) == null) return false
    val steps = optJSONObject("steps")?.optJSONArray(lang) ?: return false
    if (steps.length() == 0 || (0 until steps.length()).any { (steps.opt(it) as? String).isNullOrBlank() }) return false
    val ingredients = optJSONArray("ingredients") ?: return false
    return ingredients.length() > 0 && (0 until ingredients.length()).all {
        val row = ingredients.getJSONArray(it)
        val unit = row.getString(2)
        val text = units.optJSONObject(unit)?.opt(lang) as? String
        names.translation(row.getString(0), lang) != null && text != null &&
            (text.isNotBlank() || (unit == "count" && lang in listOf("en", "ar")))
    }
}

internal fun seasonalPicks(journal: JSONObject, month: Int, ingredients: List<String>, lang: String): SeasonalPicks {
    val seasonal = journal.getJSONObject("seasonal")
    val aliases = seasonal.getJSONObject("aliases")
    val names = seasonal.getJSONObject("ingredientNames")
    val units = seasonal.getJSONObject("units")
    fun canonical(name: String): String {
        val compact = name.filterNot(Char::isWhitespace)
        return aliases.optString(compact, compact)
    }
    val inSeason = ingredients.filter { names.translation(it, lang) != null }.map(::canonical).toSet()
    val recommended = journal.rows("foods")
        .filter { food -> food.ids("ingredients").any { canonical(it) in inSeason } }
        .map { it.getString("id") }.toSet()
    val (thisMonth, otherMonths) = seasonal.rows("recipes").partition { it.getInt("month") == month }
    val featured = (thisMonth + otherMonths).filter {
        canonical(it.getString("season")) in inSeason && it.hasRecipeTranslation(lang, names, units)
    }
    return SeasonalPicks(featured.take(3), recommended)
}

@Composable
internal fun rememberSeasonalPicks(model: PlateModel): SeasonalPicks {
    val context = LocalContext.current.applicationContext
    val calendar = remember { Calendar.getInstance(TimeZone.getTimeZone("Asia/Seoul")) }
    fun period(): Int {
        calendar.timeInMillis = System.currentTimeMillis()
        return calendar.get(Calendar.YEAR) * 100 + calendar.get(Calendar.MONTH) + 1
    }
    val current by produceState(period()) {
        while (true) { value = period(); delay(60000) }
    }
    val month = current % 100
    val journal = model.journal
    val baseline = remember(journal, month) {
        journal.getJSONObject("seasonal").getJSONArray("months").getJSONArray(month - 1).strings()
    }
    val cache = remember { context.getSharedPreferences("seasonal-ingredients", Context.MODE_PRIVATE) }
    return key(current) {
        val saved = remember {
            cache.getString("names-$current", null)?.let {
                runCatching { JSONArray(it).strings() }.getOrNull()
            }
        }
        var ingredients by remember { mutableStateOf(saved ?: if (Cloud.enabled) emptyList() else baseline) }
        LaunchedEffect(current) {
            if (Cloud.enabled && (saved == null || System.currentTimeMillis() - cache.getLong("time-$current", 0) !in 0L until 86400000L)) {
                try {
                    val result = Cloud.query("seasonal?month=$month")
                    require(result.getInt("month") == month)
                    val fresh = result.getJSONArray("ingredients").strings().filter { it.isNotBlank() }
                    ingredients = fresh
                    cache.edit().putString("names-$current", JSONArray(fresh).toString())
                        .putLong("time-$current", System.currentTimeMillis()).apply()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { ingredients = saved ?: baseline }
            }
        }
        remember(journal, ingredients, model.lang) {
            seasonalPicks(journal, month, ingredients, model.lang)
        }
    }
}
