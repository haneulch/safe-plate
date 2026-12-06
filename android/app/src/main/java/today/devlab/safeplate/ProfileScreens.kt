@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package today.devlab.safeplate

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProfileGroup(m: PlateModel, group: String) {
    val prefix =
        when (group) {
            "langs" -> "lang"
            "nation" -> "nat"
            else -> group
        }
    Copy(m.t(prefix + "T"), 17, Ink, true)
    Copy(m.t(prefix + "D"), 13, Muted)
    if (group == "etc") {
        Input(m.profile.etc, m.t("etcPh")) {
            if (it.length <= 500) m.edit(m.profile.copy(etc = it))
        }
        return
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (option in m.catalog.data.rows(group)) {
            val id = option.getString("id")
            val isNation = group == "nation"
            val on = if (isNation) m.profile.nation == id else id in m.profile.values(group)
            Pill(
                (if (isNation) option.getString("flag") + " " else "") +
                    option.label("label", m.lang),
                on,
            ) {
                if (isNation) m.nation(if (on) null else id)
                else m.edit(m.profile.toggle(group, id))
            }
        }
    }
    if (group == "rel" || group == "nation") {
        val hint = m.catalog.item("nation", m.profile.nation)?.optString("suggest").orEmpty()
        if (hint.isNotEmpty())
            Note("💡 " + m.t(if (hint == "halal") "suggestHalal" else "suggestVegi"))
    }
}

@Composable
fun PrivacyPolicyLink(m: PlateModel) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Pill(m.t("privacyPolicy")) { uriHandler.openUri("https://haneulch.github.io/safe-plate/privacy/") }
}

@Composable
fun ProfilePage(m: PlateModel, ads: MenuAds) {
    val context = LocalContext.current
    Page {
        Lead(m.t("pfTitle"), m.t("pfSub"))
        PrivacyPolicyLink(m)
        if (ads.showPrivacyOptions) {
            val label = when (m.lang) {
                "ko" -> "광고 개인정보 설정"
                "ja" -> "広告のプライバシー設定"
                "zh" -> "广告隐私设置"
                "ar" -> "إعدادات خصوصية الإعلانات"
                else -> "Ad privacy settings"
            }
            Pill(label) { ads.openPrivacyOptions() }
        }
        if (Cloud.enabled)
            Panel {
                val user = m.session?.optJSONObject("user")
                if (user == null) {
                    Copy(m.t("pfSyncHint"), 13, Muted)
                    Action(m.t("pfSignIn")) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, m.loginUri()))
                    }
                } else {
                    Copy(m.t("pfSignedAs").replace("{name}", user.optString("email")))
                    Pill(m.t("pfSignOut")) { m.signOut() }
                }
                if (m.syncError)
                    Action(m.t("retry")) {
                        if (user != null) m.sync()
                        else context.startActivity(Intent(Intent.ACTION_VIEW, m.loginUri()))
                    }
            }
        if (m.profile.restrictions.isNotEmpty() || m.profile.etc.isNotBlank()) {
            CareCard(m)
            Copy(m.catalog.data.getJSONObject("hint").localized(m.lang), 12, Muted)
        }
        listOf("nation", "langs", "cond", "alg", "rel", "etc").forEach { group ->
            Spacer(Modifier.height(5.dp))
            ProfileGroup(m, group)
        }
    }
}

@Composable
fun CardPage(m: PlateModel, edit: () -> Unit) {
    var noteLang by rememberSaveable { mutableStateOf(if (m.lang == "ko") "en" else m.lang) }
    Page {
        if (m.profile.restrictions.isEmpty() && m.profile.etc.isBlank()) {
            Panel {
                Copy(m.t("cardEmpty"))
                Action(m.t("cardRegister"), onClick = edit)
            }
        } else {
            Copy(m.t("cardIntro"), 13, Muted)
            CareCard(m)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (id in listOf("en", "zh", "ja", "ar")) {
                    Pill(m.catalog.data.getJSONObject("careLangs").getString(id), noteLang == id) {
                        noteLang = id
                    }
                }
            }
            val note = m.catalog.strings(noteLang)
            Copy(note.getString("cardSub") + " " + note.getString("cardQ"), 13, Muted)
            Copy(m.t("cardHint"), 11, Muted)
        }
    }
}

private fun qr(text: String): Bitmap {
    val matrix =
        QRCodeWriter()
            .encode(
                text,
                BarcodeFormat.QR_CODE,
                360,
                360,
                mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"),
            )
    val pixels =
        IntArray(matrix.width * matrix.height) { i ->
            if (matrix[i % matrix.width, i / matrix.width]) 0xff123b32.toInt()
            else android.graphics.Color.WHITE
        }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

@Composable
fun CareCard(m: PlateModel) {
    val p = m.profile
    val nat = m.catalog.item("nation", p.nation)
    val no = m.catalog.care(p, "no")
    val caution = m.catalog.care(p, "caution")
    val payload =
        listOfNotNull(
                "SafePlate 식이 제약",
                no.takeIf { it.isNotEmpty() }?.let { "먹을 수 없어요: " + it.joinToString() },
                caution.takeIf { it.isNotEmpty() }?.let { "주의: " + it.joinToString() },
                p.etc.trim().takeIf { it.isNotEmpty() }?.let { "기타: " + it },
            )
            .joinToString("\n")
    val image = remember(payload) { qr(payload).asImageBitmap() }
    val hash =
        (p.nation.orEmpty() + p.restrictions.joinToString("")).fold(7) { h, c ->
            (h * 31 + c.code) % 9973
        }
    val issued = remember { SimpleDateFormat("yyyy.MM.dd", Locale.ROOT).format(Date()) }
    var enlarged by remember { mutableStateOf(false) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            Modifier.fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(androidx.compose.ui.graphics.Color(0xff123b32), Dark, Brand)
                    ),
                    RoundedCornerShape(18.dp),
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Copy("식이 제약 안내 카드", 18, White, true, true)
                    Copy("DIETARY CARE CARD · SAFEPLATE KOREA", 10, Gold, true)
                }
                Copy("SP", 18, Gold, true, true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Copy(nat?.optString("flag") ?: "🌏", 32)
                    Copy(p.nation?.uppercase() ?: "INTL", 10, White, true)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Copy("국적 / NATIONALITY", 10, Gold, true)
                    Copy(
                        nat?.let { it.label("label", "ko") + " · " + it.label("label", "en") }
                            ?: "—",
                        14,
                        White,
                        true,
                    )
                    if (p.langs.isNotEmpty()) {
                        Copy("대화 가능 언어 / LANGUAGES", 10, Gold, true)
                        Copy(
                            p.langs
                                .mapNotNull { m.catalog.item("langs", it)?.optString("ko") }
                                .joinToString(" · "),
                            13,
                            White,
                            true,
                        )
                    }
                    Copy("먹을 수 없어요 / CANNOT EAT", 10, Gold, true)
                    if (no.isEmpty()) Copy("—", 13, White)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        no.forEach {
                            Box(
                                Modifier.background(White, RoundedCornerShape(6.dp)).padding(4.dp)
                            ) {
                                Copy("✕ " + it, 13, shade("r"), true)
                            }
                        }
                    }
                    if (caution.isNotEmpty()) {
                        Copy("주의가 필요해요 / PLEASE BE CAREFUL", 10, Gold, true)
                        Copy(caution.joinToString("   ") { "! " + it }, 13, Gold, true)
                    }
                }
            }
            if (p.etc.isNotBlank()) {
                Copy("기타 요청 / OTHER NOTES", 10, Gold, true)
                Copy(p.etc, 13, White)
            }
            Copy("사장님, 위 재료가 들어가는지 확인 부탁드립니다. 감사합니다 🙏", 15, White, true, true)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Copy(
                    "NO. SP-2026-" +
                        (1000 + hash % 9000) +
                        "\nISSUED " +
                        issued +
                        " · VALID WITH TRAVELER",
                    10,
                    White,
                )
                Image(image, "QR", Modifier.size(60.dp).clickable { enlarged = true })
            }
        }
        if (enlarged)
            androidx.compose.ui.window.Dialog(onDismissRequest = { enlarged = false }) {
                Image(
                    image,
                    "QR",
                    Modifier.fillMaxWidth().aspectRatio(1f).clickable { enlarged = false },
                )
            }
    }
}
