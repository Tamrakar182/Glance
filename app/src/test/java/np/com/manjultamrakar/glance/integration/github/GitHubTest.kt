package np.com.manjultamrakar.glance.integration.github

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubTest {
    private val event = """{"type":"PushEvent","repo":{"name":"a/b"},"payload":{"ref":"refs/heads/main"},"created_at":"2026-12-24T10:00:00Z"}"""

    @Test fun readsPublicActivityAndSkipsUnknownKinds() {
        val state = GitHub.parse("""{"events":[$event,{"type":"NewKind","repo":{"name":"c"},"created_at":"2026-12-24T10:00:00Z"}]}""")
        assertEquals("Pushed to main", state.activity.single().summary)
        assertTrue(state.contributions.isEmpty())
    }

    @Test fun readsContributions() {
        val state = GitHub.parse(
            """{"events":[],"calendar":{"data":{"user":{"contributionsCollection":{"contributionCalendar":{"totalContributions":7,
            "weeks":[{"contributionDays":[{"date":"2026-12-23","contributionCount":3},{"date":"2026-12-24","contributionCount":4}]}]}}}}}}""",
        )
        assertEquals(7, state.total)
        assertEquals(listOf(3, 4), state.contributions.map { it.count })
    }

    @Test fun missingUserIsAnError() {
        assertThrows(JSONException::class.java) { GitHub.parse("""{"events":[],"calendar":{"data":{"user":null}}}""") }
    }

    @Test fun onlyRealUserNamesReachTheUrl() {
        assertTrue(GitHub.isUser("octo-cat1"))
        for (bad in listOf("", "-a", "a/b", "a?b", "a b", "../x")) assertFalse(bad, GitHub.isUser(bad))
    }
}
