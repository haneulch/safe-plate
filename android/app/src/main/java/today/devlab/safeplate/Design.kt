package today.devlab.safeplate

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import org.json.JSONObject

val Brand = Color(0xff2f7a68)
val Dark = Color(0xff1e5347)
val Ink = Color(0xff17241f)
val Muted = Color(0xff53675f)
val Mist = Color(0xfff4f7f5)
val Tint = Color(0xffe7f1ee)
val Line = Color(0xffd6e1dc)
val Gold = Color(0xffead9ac)
val White = Color.White

fun shade(level: String) =
    when (level) {
        "g" -> Brand
        "y" -> Color(0xff925f0c)
        "r" -> Color(0xffae3730)
        else -> Muted
    }

fun String.plain() = replace(Regex("<br\\s*/?>"), "\n").replace("<b>", "").replace("</b>", "")

private val displayFont =
    FontFamily(androidx.compose.ui.text.font.Font(R.font.gowun_batang_bold, FontWeight.Bold))
private val uiFont =
    FontFamily(
        androidx.compose.ui.text.font.Font(R.font.plex_kr_regular),
        androidx.compose.ui.text.font.Font(R.font.plex_kr_bold, FontWeight.Bold),
    )

@Composable
fun Copy(
    value: String,
    size: Int = 13,
    color: Color = Ink,
    bold: Boolean = false,
    serif: Boolean = false,
) {
    Text(
        value.plain(),
        color = color,
        fontSize = size.sp,
        lineHeight = (size * 1.43).sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = if (serif) displayFont else uiFont,
    )
}

@Composable
fun Lead(title: String, sub: String) {
    Copy(title, 22, Ink, true, true)
    Copy(sub, 13, Muted)
}

@Composable
fun Pill(value: String, selected: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) Brand else White,
        border = BorderStroke(1.dp, if (selected) Brand else Line),
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Copy(value, 13, if (selected) White else Ink, selected)
        }
    }
}

@Composable
fun Action(value: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Brand),
    ) {
        Copy(value, 14, if (enabled) White else Muted, true)
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .background(White, RoundedCornerShape(14.dp))
            .border(1.dp, Line, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        content = content,
    )
}

@Composable
fun Note(value: String) {
    Box(Modifier.fillMaxWidth().background(Tint, RoundedCornerShape(10.dp)).padding(11.dp)) {
        Copy(value, 12, Dark)
    }
}

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
fun Input(value: String, hint: String, number: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(
        value,
        onChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Copy(hint, 13, Muted) },
        singleLine = number,
        minLines = if (number) 1 else 3,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions =
            KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text),
    )
}

@Composable
fun Badge(text: String, level: String) {
    val color = shade(level)
    Box(
        Modifier.background(color.copy(alpha = .10f), RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Copy(text, 11, color, true)
    }
}

@Composable
fun Dish(model: PlateModel, menu: JSONObject, limit: Int = Int.MAX_VALUE, action: @Composable () -> Unit = {}) {
    val verdict = judge(model.profile, menu)
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Copy(menu.label("name", "ko"), 15, Ink, true)
                val name = menu.label("name", model.lang)
                if (model.lang != "ko" && name != menu.label("name", "ko")) Copy(name, 12, Muted)
                if (menu.has("price")) Copy(menu.getString("price"), 12, Muted)
            }
            Badge(model.s.getJSONObject("badge").getString(verdict.level), verdict.level)
        }
        for (reason in verdict.reasons.take(limit)) {
            val tag = model.catalog.data.getJSONObject("tags").label(reason.tag, model.lang)
            Copy("· " + model.t("r_" + reason.code).fmt(tag), 12, shade(reason.level))
        }
        action()
    }
}

@Composable
fun NavGlyph(index: Int, tint: Color) {
    val icon =
        listOf(
            R.drawable.ic_explore,
            R.drawable.ic_dishes,
            R.drawable.ic_scan,
            R.drawable.ic_card,
            R.drawable.ic_profile,
        )[index]
    Icon(androidx.compose.ui.res.painterResource(icon), null, Modifier.size(22.dp), tint)
}
