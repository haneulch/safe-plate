package today.devlab.safeplate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

fun JSONObject.rows(key: String) = optJSONArray(key).objects()

fun JSONObject.ids(key: String) = optJSONArray(key).strings()

fun JSONObject.localized(lang: String) = optString(lang, optString("en", optString("ko")))

fun JSONObject.label(key: String, lang: String) = optJSONObject(key)?.localized(lang).orEmpty()

fun String.fmt(vararg args: Any) =
    args.foldIndexed(this) { i, out, arg -> out.replace("{" + i + "}", arg.toString()) }

data class Profile(
    val nation: String? = null,
    val langs: List<String> = emptyList(),
    val cond: List<String> = emptyList(),
    val alg: List<String> = emptyList(),
    val rel: List<String> = emptyList(),
    val etc: String = "",
    val onboarded: Boolean = false,
) {
    val restrictions
        get() = alg + rel + cond

    fun values(group: String) =
        when (group) {
            "alg" -> alg
            "rel" -> rel
            "cond" -> cond
            else -> langs
        }

    fun toggle(group: String, id: String): Profile {
        val current = values(group)
        val next = if (id in current) current - id else current + id
        return when (group) {
            "alg" -> copy(alg = next)
            "rel" -> copy(rel = next)
            "cond" -> copy(cond = next)
            else -> copy(langs = next)
        }
    }

    fun json() =
        JSONObject()
            .put("nation", nation ?: JSONObject.NULL)
            .put("langs", JSONArray(langs))
            .put("cond", JSONArray(cond))
            .put("alg", JSONArray(alg))
            .put("rel", JSONArray(rel))
            .put("etc", etc)
            .put("onboarded", onboarded)

    companion object {
        fun from(j: JSONObject) =
            Profile(
                if (j.isNull("nation")) null else j.getString("nation"),
                j.ids("langs"),
                j.ids("cond"),
                j.ids("alg"),
                j.ids("rel"),
                j.optString("etc"),
                j.optBoolean("onboarded"),
            )
    }
}

class Catalog(context: Context) {
    val data =
        JSONObject(context.assets.open("catalog.json").bufferedReader().use { it.readText() })

    fun item(group: String, id: String?) = data.rows(group).find { it.optString("id") == id }

    fun strings(lang: String) = data.getJSONObject("strings").getJSONObject(lang)

    fun care(p: Profile, group: String): List<String> =
        p.restrictions
            .flatMap { data.getJSONObject("care").optJSONObject(it)?.ids(group).orEmpty() }
            .distinct()
}

data class Reason(val level: String, val code: String, val tag: String = "")

data class Verdict(val level: String, val reasons: List<Reason>)

fun judge(p: Profile, menu: JSONObject): Verdict {
    val reasons = mutableListOf<Reason>()
    val tags = menu.ids("tags").toSet()
    val land = tags.any { it in setOf("pork", "beef", "chicken", "meat") }
    val sea = tags.any { it in setOf("fish", "shellfish", "mollusk") }
    val vegan = menu.optBoolean("veganOk")
    val vegi = vegan || menu.optBoolean("vegiOk")
    fun add(level: String, code: String) {
        reasons += Reason(level, code)
    }
    p.alg.forEach { allergen ->
        when {
            allergen in tags && allergen in menu.ids("adjustable") ->
                reasons += Reason("y", "adjust", allergen)
            allergen in tags -> reasons += Reason("r", "contain", allergen)
            allergen in menu.ids("cross") -> reasons += Reason("y", "cross", allergen)
        }
    }
    if ("halal" in p.rel)
        when {
            "pork" in tags || "alcohol" in tags -> add("r", "pork")
            menu.optBoolean("halalOk") -> add("g", "halalOk")
            land -> add("y", "halalCheck")
        }
    if ("kosher" in p.rel)
        when {
            tags.any { it in setOf("pork", "shellfish", "mollusk") } -> add("r", "koNo")
            land && "milk" in tags -> add("r", "koMix")
            land -> add("y", "koCheck")
        }
    if ("hindu" in p.rel)
        when {
            "beef" in tags -> add("r", "hindu")
            "meat" in tags -> add("y", "hinduCheck")
        }
    if ("buddhist" in p.rel)
        when {
            land || sea -> add("r", "flesh")
            "pungent" in tags -> add("r", "pungent")
            vegan -> add("g", "vegiOk")
            else -> add("y", "pungentCheck")
        }
    if ("vegan" in p.rel)
        when {
            land || sea -> add("r", "flesh")
            "egg" in tags || "milk" in tags -> add("r", "veganNo")
            vegan -> add("g", "veganOk")
            else -> add("y", "vegiCheck")
        }
    if ("vegi" in p.rel)
        when {
            land || sea -> add("r", "flesh")
            vegi -> add("g", "vegiOk")
            else -> add("y", "vegiCheck")
        }
    if ("pesco" in p.rel)
        when {
            land -> add("r", "pescoNo")
            !sea && !vegi -> add("y", "vegiCheck")
        }
    for ((id, hi, lo) in
        listOf(Triple("sodium", "naHigh", "naLow"), Triple("sugar", "suHigh", "suLow"))) {
        if (id in p.cond)
            when (menu.optString(id)) {
                "high" -> add("y", hi)
                "low" -> add("g", lo)
            }
    }
    for ((id, key) in listOf("gout" to "purine", "lipid" to "fat", "gerd" to "spicy")) {
        if (id in p.cond && menu.optString(key) == "high") add("y", key)
    }
    if ("gluten" in p.cond)
        when {
            "wheat" in tags -> add("r", "glu")
            "soy" in tags -> add("y", "gluSoy")
        }
    if (
        menu.has("inference") &&
            menu.optJSONObject("inference")?.optString("confidence") != "high" &&
            p.restrictions.isNotEmpty() &&
            reasons.none { it.level != "g" }
    )
        add("y", "lowConfidence")
    if (reasons.isEmpty()) add("g", "none")
    return Verdict(
        if (reasons.any { it.level == "r" }) "r"
        else if (reasons.any { it.level == "y" }) "y" else "g",
        reasons,
    )
}
