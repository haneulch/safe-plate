package today.devlab.safeplate

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class VerdictParityTest {
    @Test
    fun matchesWebEngineForEveryFixture() {
        val data =
            JSONObject(
                javaClass.getResourceAsStream("/verdict.json")!!.bufferedReader().use {
                    it.readText()
                }
            )
        val menus = data.rows("menus")
        data.rows("profiles").forEachIndexed { pi, input ->
            val profile = Profile.from(input)
            menus.forEachIndexed { mi, menu ->
                val want = data.getJSONArray("expected").getJSONArray(pi).getJSONObject(mi)
                val expected =
                    Verdict(
                        want.getString("level"),
                        want.rows("reasons").map {
                            val reason = it.getJSONObject("reason")
                            Reason(
                                it.getString("level"),
                                reason.getString("code"),
                                reason.optString("tag"),
                            )
                        },
                    )
                assertEquals("profile " + pi + ", menu " + mi, expected, judge(profile, menu))
            }
        }
    }
}
