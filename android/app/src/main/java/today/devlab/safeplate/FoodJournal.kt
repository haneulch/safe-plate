package today.devlab.safeplate

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal val PlateModel.journal get() = catalog.data.getJSONObject("journal")
internal fun PlateModel.journalText(key: String) = journal.getJSONObject("copy").label(key, lang)

@Composable
internal fun DishesTab(model: PlateModel, banner: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var dish by rememberSaveable { mutableStateOf<String?>(null) }
    if (!open) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                Dishes(model) { selected ->
                    dish = selected
                    open = true
                }
            }
            banner()
        }
        return
    }
    val back = { if (dish != null) dish = null else open = false }
    BackHandler(onBack = back)
    val context = LocalContext.current.applicationContext
    val store = remember(context) { JournalStore(context) }
    val foods = remember(model) { model.journal.rows("foods") }
    val picks = rememberSeasonalPicks(model)
    val selected = foods.find { it.getString("id") == dish }
    val gridState = rememberLazyGridState()
    var stampedOnly by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val counts by produceState<Map<String, Int>?>(null, revision) {
        value = withContext(Dispatchers.IO) { store.counts() }
    }

    if (selected != null) {
        key(dish) {
            DishMemories(model, selected, store, revision, back) { revision++ }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            TextButton(onClick = back) { Copy(model.t("back"), 13, Brand, true) }
            Panel {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Copy(model.journalText("title"), 22, Dark, true, true) }
                    counts?.let { Copy("${it.count { (_, n) -> n > 0 }} / ${foods.size}", 16, Brand, true) }
                }
                Copy(model.journalText("local"), 12, Muted)
            }
            val current = counts
            LazyVerticalGrid(
                columns = GridCells.Adaptive(100.dp),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
            ) {
                item(key = "seasonal", span = { GridItemSpan(maxLineSpan) }) {
                    SeasonalPanel(model, picks.featured) { dish = it }
                }
                item(key = "filters", span = { GridItemSpan(maxLineSpan) }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(model.journalText("all"), !stampedOnly) { stampedOnly = false }
                        Pill(model.journalText("collected"), stampedOnly) { stampedOnly = true }
                    }
                }
                if (current == null) {
                    item { CircularProgressIndicator() }
                } else if (stampedOnly && current.values.none { it > 0 }) {
                    item(span = { GridItemSpan(maxLineSpan) }) { Note(model.journalText("empty")) }
                } else {
                    for (group in model.journal.rows("groups")) {
                        val groupId = group.getString("id")
                        val rows = foods.filter { it.getString("group") == groupId &&
                            (!stampedOnly || current.getOrDefault(it.getString("id"), 0) > 0) }
                        if (rows.isEmpty()) continue
                        item(key = "group-$groupId", span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.padding(top = 8.dp)) { Copy(group.label("name", model.lang), 16, Ink, true, true) }
                        }
                        items(rows, key = { it.getString("id") }) { food ->
                            val id = food.getString("id")
                            StampTile(model, food, current.getOrDefault(id, 0), id in picks.recommended) { dish = id }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeasonalPanel(model: PlateModel, picks: List<SeasonalDish>, onDish: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Tint, RoundedCornerShape(14.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Copy(model.journalText("seasonalTitle"), 18, Dark, true, true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (pick in picks) {
                val id = pick.food.optString("id")
                val card = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(White)
                Column((if (id.isEmpty()) card else card.clickable { onDish(id) }).padding(8.dp)) {
                    Copy(pick.food.label("name", model.lang), 14, Ink, true)
                    Copy(pick.ingredient, 12, Brand)
                }
            }
        }
        Copy(model.journalText("seasonalSource"), 11, Muted)
    }
}

@Composable
private fun StampTile(model: PlateModel, food: JSONObject, visits: Int, recommended: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(White).border(1.dp, if (visits > 0) Brand else Line, shape)
            .clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            StampArt(food.getString("id"), visits)
            if (recommended) Box(Modifier.align(Alignment.TopStart).background(Brand, RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp)) {
                Copy(model.journalText("recommended"), 10, White, true)
            }
        }
        Copy(food.label("name", "ko"), 14, Ink, true)
        if (model.lang != "ko") Copy(food.label("name", model.lang), 11, Muted)
    }
}

@Composable
private fun StampArt(id: String, visits: Int) {
    Box(contentAlignment = Alignment.BottomEnd) {
        val assets = LocalContext.current.assets
        val art by produceState<ImageBitmap?>(null, id) {
            value = withContext(Dispatchers.IO) {
                assets.open("stamps/$id.webp").use { BitmapFactory.decodeStream(it).asImageBitmap() }
            }
        }
        val gray = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) }) }
        Box(Modifier.size(74.dp)) {
            art?.let { image ->
                Image(image, null, Modifier.fillMaxSize(), alpha = if (visits > 0) 1f else .47f,
                    colorFilter = if (visits == 0) gray else null)
            }
        }
        if (visits > 0) Box(Modifier.background(Dark, CircleShape).padding(horizontal = 6.dp, vertical = 2.dp)) {
            Copy("✓ $visits", 11, White, true)
        }
    }
}

@Composable
private fun DishMemories(
    model: PlateModel, food: JSONObject, store: JournalStore, revision: Int,
    back: () -> Unit, onSaved: () -> Unit,
) {
    val id = food.getString("id")
    var editorId by rememberSaveable { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val result by produceState<Result<List<MealMemory>>?>(null, revision, retry) {
        value = withContext(Dispatchers.IO) { runCatching { store.memories(id) } }
    }
    val memories = result?.getOrNull().orEmpty()
    val date = remember(model.lang) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.forLanguageTag(model.lang))
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = back) { Copy(model.journalText("title"), 13, Brand, true) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.background(White, CircleShape).padding(6.dp)) { StampArt(id, memories.size) }
                    Column(Modifier.weight(1f)) {
                        Copy(food.label("name", "ko"), 24, Dark, true, true)
                        if (model.lang != "ko") Copy(food.label("name", model.lang), 15, Muted)
                    }
                }
                Action(model.journalText("add")) { editorId = UUID.randomUUID().toString() }
            }
        }
        item {
            when {
                result == null -> CircularProgressIndicator()
                result?.isFailure == true -> {
                    Note(model.journalText("error"))
                    Action(model.t("retry")) { retry++ }
                }
                memories.isEmpty() -> Note(model.journalText("first"))
                else -> Copy(model.journalText("memories") + " · " + memories.size, 16, Ink, true)
            }
        }
        items(memories, key = { it.photo.path }) { memory ->
            Panel {
                JournalPhoto(memory.photo, model.journalText("error"))
                Copy(date.format(Date(memory.savedAt)), 12, Muted)
                if (memory.note.isNotEmpty()) Text(memory.note, color = Ink)
            }
        }
    }
    editorId?.let { entryId ->
        key(entryId) {
            JournalEditor(model, store, id, entryId, onCancel = { editorId = null }) {
                editorId = null
                onSaved()
            }
        }
    }
}

@Composable
internal fun JournalPhoto(file: File, error: String) {
    val result by produceState<Result<android.graphics.Bitmap>?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching { requireNotNull(BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 2 })) }
        }
    }
    Box(Modifier.fillMaxWidth().height(184.dp).clip(RoundedCornerShape(10.dp)).background(Mist),
        contentAlignment = Alignment.Center) {
        val bitmap = result?.getOrNull()
        when {
            bitmap != null -> Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            result == null -> CircularProgressIndicator()
            else -> Copy(error, 12, Muted)
        }
    }
}
