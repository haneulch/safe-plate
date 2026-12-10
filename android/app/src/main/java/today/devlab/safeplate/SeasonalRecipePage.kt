package today.devlab.safeplate

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
private fun RecipePhoto(id: String, modifier: Modifier) {
    val assets = LocalContext.current.assets
    val photo by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            assets.open("seasonal/$id.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() }
        }
    }
    Box(modifier.background(Mist), contentAlignment = Alignment.Center) {
        photo?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
    }
}

@Composable
internal fun SeasonalPanel(model: PlateModel, recipes: List<JSONObject>, onRecipe: (String) -> Unit) {
    val names = model.journal.getJSONObject("seasonal").getJSONObject("ingredientNames")
    Column(Modifier.fillMaxWidth().background(Tint, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Copy(model.journalText("seasonalTitle"), 18, Dark, true, true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (recipe in recipes) {
                val id = recipe.getString("recipeId")
                Column(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(White)
                    .clickable { onRecipe(id) }) {
                    RecipePhoto(id, Modifier.fillMaxWidth().aspectRatio(1.4f))
                    Column(Modifier.padding(6.dp)) {
                        Copy(recipe.getJSONObject("name").getString(model.lang), 14, Ink, true)
                        Copy(names.getJSONObject(recipe.getString("season")).getString(model.lang), 12, Brand)
                    }
                }
            }
            if (recipes.size < 3) Spacer(Modifier.weight((3 - recipes.size).toFloat()))
        }
        Copy(model.journalText("seasonalSource"), 11, Muted)
    }
}

@Composable
internal fun SeasonalRecipePage(model: PlateModel, recipe: JSONObject, back: () -> Unit, onJournal: (String) -> Unit) {
    val seasonal = model.journal.getJSONObject("seasonal")
    val names = seasonal.getJSONObject("ingredientNames")
    val units = seasonal.getJSONObject("units")
    val uri = LocalUriHandler.current
    Page {
        TextButton(onClick = back) { Copy(model.journalText("title"), 13, Brand, true) }
        Copy(recipe.getJSONObject("name").getString(model.lang), 22, Dark, true, true)
        Copy(names.getJSONObject(recipe.getString("season")).getString(model.lang), 14, Brand)
        RecipePhoto(recipe.getString("recipeId"), Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp)))
        Panel {
            Copy(model.journalText("ingredients"), 18, Dark, true)
            if (recipe.has("servings")) Copy(model.journalText("servings").fmt(recipe.getInt("servings")), 13, Muted)
            val ingredients = recipe.getJSONArray("ingredients")
            for (index in 0 until ingredients.length()) {
                val row = ingredients.getJSONArray(index)
                val unitId = row.getString(2)
                val unit = units.getJSONObject(unitId).getString(model.lang)
                val amount = formatRecipeAmount(row.getString(1), unitId, unit, model.lang)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) { Copy(names.getJSONObject(row.getString(0)).getString(model.lang), 14, Ink) }
                    Copy(amount, 14, Dark, true)
                }
            }
        }
        Panel {
            Copy(model.journalText("directions"), 18, Dark, true)
            for ((index, step) in recipe.getJSONObject("steps").ids(model.lang).withIndex()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Copy((index + 1).toString(), 14, Brand, true)
                    Copy(step, 14, Ink)
                }
            }
        }
        recipe.optString("journalDishId").takeIf { it.isNotEmpty() }?.let { id ->
            Action(model.journalText("journalEntry")) { onJournal(id) }
        }
        TextButton(onClick = {
            uri.openUri("https://www.nongsaro.go.kr/mfood/kfi/foodMonth/view?menuId=PS03599&tabCode=1&dtlCode=3&cntntsNo=" + recipe.getString("sourceId"))
        }) { Copy(model.journalText("recipeSource"), 12, Brand) }
    }
}

internal fun formatRecipeAmount(quantity: String, unitId: String, unit: String, lang: String): String {
    if (quantity.isEmpty()) return unit
    if (unit.isEmpty()) return quantity
    if (lang == "ja" && unitId in setOf("tbsp", "tsp")) return unit + quantity
    if (lang in setOf("ko", "ja", "zh")) return quantity + unit
    if (lang == "en" && quantity.first() in '1'..'9' && quantity != "1" &&
        unitId in setOf("cup", "sheet", "root", "stalk", "bowl", "head", "clove", "handful", "block")) {
        return "$quantity ${unit}s"
    }
    return "$quantity $unit"
}
