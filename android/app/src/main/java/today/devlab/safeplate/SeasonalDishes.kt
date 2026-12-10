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

internal data class SeasonalDish(val food: JSONObject, val ingredient: String)
internal data class SeasonalPicks(val featured: List<SeasonalDish>, val recommended: Set<String>)

internal fun seasonalPicks(journal: JSONObject, ingredients: List<String>): SeasonalPicks {
    val seasonal = journal.getJSONObject("seasonal")
    val aliases = seasonal.getJSONObject("aliases")
    val names = ingredients.associateBy { name ->
        val compact = name.filterNot { it.isWhitespace() }
        aliases.optString(compact, compact)
    }
    val extras = seasonal.rows("extraDishes").mapNotNull { dish ->
        names[dish.getString("ingredient")]?.let { SeasonalDish(dish, it) }
    }
    val foods = journal.rows("foods").mapNotNull { food ->
        val tags = food.ids("ingredients")
        val index = tags.indexOfFirst(names::containsKey)
        if (index < 0) null else index to SeasonalDish(food, names.getValue(tags[index]))
    }.sortedBy { it.first }.map { it.second }
    val candidates = extras.take(1) + foods + extras.drop(1)
    val diverse = candidates.distinctBy { it.ingredient }
    return SeasonalPicks((diverse + candidates).distinctBy { it.food.label("name", "ko") }.take(3),
        foods.map { it.food.getString("id") }.toSet())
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
        val saved = remember { runCatching { JSONArray(cache.getString("names-$month", "[]")).strings() }.getOrDefault(emptyList()) }
        var ingredients by remember { mutableStateOf(saved.ifEmpty { baseline }) }
        LaunchedEffect(current) {
            if (Cloud.enabled && (saved.isEmpty() || System.currentTimeMillis() - cache.getLong("time-$month", 0) !in 0L until 86400000L)) {
                try {
                    val result = Cloud.query("seasonal?month=$month")
                    val fresh = result.ids("ingredients").filter { it.isNotBlank() }
                    if (result.getInt("month") == month && fresh.isNotEmpty()) {
                        ingredients = fresh
                        cache.edit().putString("names-$month", JSONArray(fresh).toString())
                            .putLong("time-$month", System.currentTimeMillis()).apply()
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Keep the last available list for this month. */ }
            }
        }
        remember(journal, ingredients, baseline) {
            val picks = seasonalPicks(journal, ingredients)
            if (picks.featured.size == 3) picks else seasonalPicks(journal, (ingredients + baseline).distinct())
        }
    }
}
