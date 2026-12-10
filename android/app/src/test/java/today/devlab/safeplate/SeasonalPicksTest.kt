package today.devlab.safeplate

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SeasonalPicksTest {
    private val journal = javaClass.getResourceAsStream("/catalog.json")!!.bufferedReader().use {
        JSONObject(it.readText()).getJSONObject("journal")
    }

    @Test fun everyMonthOffersThreeDistinctDishesAndIncludesFoodOutsideTheJournal() {
        val months = journal.getJSONObject("seasonal").getJSONArray("months")
        assertEquals(12, months.length())
        for (month in 0 until 12) {
            val ingredients = months.getJSONArray(month).strings()
            val picks = seasonalPicks(journal, ingredients)
            assertEquals(3, picks.featured.distinctBy { it.food.label("name", "ko") }.size)
            assertTrue(picks.featured.any { !it.food.has("id") })
            assertTrue(picks.featured.all { it.ingredient in ingredients })
        }
    }

    @Test fun matchesIngredientsBeyondFeaturedDishesAndAvoidsSubstringMatches() {
        val radish = seasonalPicks(journal, listOf("무", "쇠고기"))
        assertTrue(radish.recommended.containsAll(listOf("kkakdugi", "dongchimi", "sogogi-muguk", "bulgogi")))
        assertTrue(radish.recommended.size > radish.featured.size)
        assertFalse("kkakdugi" in seasonalPicks(journal, listOf("무화과")).recommended)
        assertTrue("hobakjuk" in seasonalPicks(journal, listOf("늙은 호박")).recommended)
        assertTrue("japchae" in seasonalPicks(journal, listOf("당면(전분식품)")).recommended)
    }
}
