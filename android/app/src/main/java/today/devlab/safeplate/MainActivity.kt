package today.devlab.safeplate

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.*
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[PlateModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        model.callback(intent.data)
        setContent {
            MaterialTheme(
                colorScheme =
                    lightColorScheme(
                        primary = Brand,
                        secondary = Dark,
                        background = Mist,
                        surface = White,
                    )
            ) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides
                        if (model.lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    SafePlate(model, this@MainActivity)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        model.callback(intent.data)
    }

    override fun onResume() {
        super.onResume()
        model.sync()
    }

    override fun onStop() {
        model.sync()
        super.onStop()
    }
}

@Composable
private fun SafePlate(m: PlateModel, activity: MainActivity) {
    val ads = remember(activity) { MenuAds(activity) }
    var ready by rememberSaveable { mutableStateOf(false) }
    if (!ready) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(1100)
            ready = true
        }
        Column(
            Modifier.fillMaxSize().background(Mist).safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(
                androidx.compose.ui.res.painterResource(R.drawable.ic_safeplate),
                null,
                Modifier.size(88.dp),
            )
            Spacer(Modifier.height(14.dp))
            Copy("SafePlate  KOREA", 24, Dark, true, true)
            Copy("Eat safely in Korea", 13, Muted)
            Spacer(Modifier.height(18.dp))
            CircularProgressIndicator(Modifier.size(24.dp), color = Brand)
        }
        return
    }
    var tab by rememberSaveable { mutableIntStateOf(if (m.profile.onboarded) 0 else 3) }
    var detailId by rememberSaveable { mutableStateOf("") }
    var service by rememberSaveable { mutableStateOf("") }
    var step by rememberSaveable { mutableIntStateOf(-1) }
    BackHandler(
        detailId.isNotBlank() ||
            (!m.profile.onboarded && step >= 0) ||
            (m.profile.onboarded && tab != 0)
    ) {
        when {
            detailId.isNotBlank() -> detailId = ""
            !m.profile.onboarded -> step--
            else -> tab = 0
        }
    }
    Column(Modifier.fillMaxSize().background(Mist).safeDrawingPadding().imePadding()) {
        if (!m.profile.onboarded) {
            Onboarding(m, step, { step = it }) {
                m.finishOnboarding()
                tab = 3
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Copy("SafePlate", 20, Dark, true, true)
                    Copy("KOREA", 11, Muted)
                }
                val nation = m.catalog.item("nation", m.profile.nation)
                val tags =
                    listOfNotNull(
                        nation?.let { it.getString("flag") + " " + it.label("label", m.lang) }
                    ) +
                        listOf("cond", "alg", "rel").flatMap { g ->
                            m.profile.values(g).map {
                                m.label(g, it).substringBefore(" (").substringBefore("（")
                            }
                        }
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    for (t in tags.ifEmpty { listOf(m.t("empty")) }) Badge(t, "g")
                }
            }
            HorizontalDivider(color = Line)
            Box(Modifier.weight(1f)) {
                key(tab, detailId) {
                    when (tab) {
                        0 ->
                            if (detailId.isEmpty())
                                Explore(m) { id, svc ->
                                    detailId = id
                                    service = svc
                                }
                            else Restaurant(m, detailId, service) { detailId = "" }
                        1 -> Column(Modifier.fillMaxSize()) {
                            Box(Modifier.weight(1f)) { Dishes(m) }
                            MenuBanner(activity, ads)
                        }
                        2 -> Scan(m)
                        3 -> CardPage(m) { tab = 4 }
                        4 -> ProfilePage(m, ads)
                    }
                }
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().background(White)) {
                m.s.ids("nav").forEachIndexed { i, name ->
                    Column(
                        Modifier.weight(1f)
                            .clickable {
                                tab = i
                                detailId = ""
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        NavGlyph(i, if (i == tab) Brand else Muted)
                        Copy(name, 11, if (i == tab) Dark else Muted, i == tab)
                    }
                }
            }
        }
    }
}

@Composable
private fun Onboarding(m: PlateModel, step: Int, go: (Int) -> Unit, finish: () -> Unit) {
    key(step) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            if (step < 0) {
                Column(
                    Modifier.fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(Dark, Brand, androidx.compose.ui.graphics.Color(0xff4e9583))
                            )
                        )
                        .padding(start = 26.dp, top = 60.dp, end = 26.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Copy("SAFEPLATE KOREA", 11, Gold, true)
                    Copy(m.t("welcomeTitle"), 34, White, true, true)
                    Copy(m.t("welcomeSub"), 14, White)
                }
                Column(
                    Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Copy(m.t("welcomeQ"), 15, Ink, true)
                    Copy(m.t("welcomeNote"), 12, Muted)
                    PrivacyPolicyLink(m)
                    for (row in m.catalog.data.rows("nation").chunked(3)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (n in row) {
                                val on = m.profile.nation == n.getString("id")
                                Surface(
                                    onClick = { m.nation(n.getString("id")) },
                                    modifier = Modifier.weight(1f),
                                    color = if (on) Brand else White,
                                    shape =
                                        androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, Line),
                                ) {
                                    Column(
                                        Modifier.padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Copy(n.getString("flag"), 22)
                                        Copy(
                                            n.label("label", m.lang),
                                            12,
                                            if (on) White else Ink,
                                            true,
                                        )
                                    }
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (m.profile.nation != null) Note(m.t("welcomeGreet"))
                    Action(m.t("continueBtn"), m.profile.nation != null) { go(0) }
                }
            } else {
                val group = listOf("langs", "cond", "alg", "rel", "etc")[step]
                Column(
                    Modifier.fillMaxWidth().padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        repeat(5) {
                            Box(
                                Modifier.weight(1f)
                                    .height(5.dp)
                                    .background(if (it <= step) Brand else Line)
                            )
                        }
                        Copy((step + 1).toString() + " / 5", 12, Muted)
                    }
                    ProfileGroup(m, group)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        if (step > 0) Pill(m.t("backBtn")) { go(step - 1) }
                        else Spacer(Modifier.width(1.dp))
                        Action(m.t(if (step == 4) "start" else "nextBtn")) {
                            if (step == 4) finish() else go(step + 1)
                        }
                    }
                }
            }
        }
    }
}
