package today.devlab.safeplate

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeasonalPicksTest {
    private val journal = javaClass.getResourceAsStream("/catalog.json")!!.bufferedReader().use {
        JSONObject(it.readText()).getJSONObject("journal")
    }
    private val seasonal = journal.getJSONObject("seasonal")

    @Test fun eachMonthHasThreeDistinctRecipesIncludingDishesOutsideTheJournal() {
        val months = seasonal.getJSONArray("months")
        val recipes = seasonal.rows("recipes")
        val names = seasonal.getJSONObject("ingredientNames")
        val units = seasonal.getJSONObject("units")
        assertEquals(36, recipes.distinctBy { it.getString("recipeId") }.size)
        for (month in 1..12) {
            val ingredients = months.getJSONArray(month - 1).strings()
            val picks = seasonalPicks(journal, month, ingredients, "en")
            assertEquals(3, picks.featured.distinctBy { it.getString("recipeId") }.size)
            assertTrue(picks.featured.any { !it.has("journalDishId") })
            assertEquals(3, recipes.count { it.getInt("month") == month })
            for (ingredient in ingredients) assertTrue(names.has(ingredient))
        }
        for (recipe in recipes) {
            for (lang in listOf("ko", "en", "ja", "zh", "ar")) {
                assertTrue(recipe.getJSONObject("name").getString(lang).isNotBlank())
                assertTrue(names.getJSONObject(recipe.getString("season")).getString(lang).isNotBlank())
                val steps = recipe.getJSONObject("steps").getJSONArray(lang).strings()
                assertTrue(steps.size >= 2 && steps.all { it.isNotBlank() })
                val rows = recipe.getJSONArray("ingredients")
                assertTrue(rows.length() > 0)
                for (index in 0 until rows.length()) {
                    val row = rows.getJSONArray(index)
                    assertTrue(names.getJSONObject(row.getString(0)).getString(lang).isNotBlank())
                    assertTrue(units.getJSONObject(row.getString(2)).has(lang))
                    assertTrue(row.getString(1).isNotBlank() || row.getString(2) in listOf("asNeeded", "little"))
                }
            }
        }
    }

    @Test fun unmatchedOrUntranslatedApiNamesAreOmitted() {
        for (lang in listOf("ko", "en", "ja", "zh", "ar")) {
            for (names in listOf(emptyList(), listOf("새로 추가된 재료"))) {
                val picks = seasonalPicks(journal, 12, names, lang)
                assertTrue(picks.featured.isEmpty())
                assertTrue(picks.recommended.isEmpty())
            }
            val partial = seasonalPicks(journal, 12, listOf("팥", "새로 추가된 재료"), lang)
            assertEquals(listOf("595"), partial.featured.map { it.getString("recipeId") })
            val december = seasonalPicks(journal, 12, listOf("팥", "시금치", "도토리"), lang)
            assertEquals(listOf("595", "198", "564"), december.featured.map { it.getString("recipeId") })
        }
    }

    @Test fun missingTranslationsNeverFallBackAndDoNotHideOtherLanguages() {
        val recipe = seasonal.rows("recipes").first { it.getString("recipeId") == "595" }
        val names = seasonal.getJSONObject("ingredientNames")
        for (field in listOf(recipe.getJSONObject("name"), recipe.getJSONObject("steps"),
            names.getJSONObject("팥"), names.getJSONObject("찰수수"), seasonal.getJSONObject("units").getJSONObject("g"))) {
            val original = field.remove("ja")
            val ja = seasonalPicks(journal, 12, listOf("팥", "시금치"), "ja")
            assertFalse(ja.featured.any { it.getString("recipeId") == "595" })
            if (field === names.getJSONObject("팥")) assertFalse("patjuk" in ja.recommended)
            assertTrue(seasonalPicks(journal, 12, listOf("팥"), "ar").featured.isNotEmpty())
            field.put("ja", original)
        }
    }

    @Test fun matchesIngredientsBeyondFeaturedDishesAndAvoidsSubstringMatches() {
        val radish = seasonalPicks(journal, 11, listOf("무", "쇠고기"), "en")
        assertTrue(radish.recommended.containsAll(listOf("kkakdugi", "dongchimi", "sogogi-muguk", "bulgogi")))
        assertTrue(radish.recommended.size > radish.featured.size)
        assertFalse("kkakdugi" in seasonalPicks(journal, 9, listOf("무화과"), "en").recommended)
        assertTrue("hobakjuk" in seasonalPicks(journal, 11, listOf("늙은 호박"), "en").recommended)
        assertTrue("japchae" in seasonalPicks(journal, 3, listOf("당면(전분식품)"), "en").recommended)
    }
}
