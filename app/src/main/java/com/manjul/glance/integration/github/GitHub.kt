package com.manjul.glance.integration.github

import com.manjul.glance.integration.network.Http
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

class Activity(val summary: String, val repository: String, val time: Long)
class Contribution(val date: LocalDate, val count: Int)
class GitHubState(val activity: List<Activity>, val contributions: List<Contribution>, val total: Int)

/** Public activity needs no account. The contribution calendar is only offered to signed-in callers, so it needs a token. */
object GitHub {
    private val USER = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})")

    fun isUser(name: String) = USER.matches(name)

    fun fetch(user: String, token: String?): String {
        require(isUser(user))
        val headers = buildMap {
            put("Accept", "application/vnd.github+json")
            if (token != null) put("Authorization", "Bearer $token")
        }
        val out = JSONObject().put("events", JSONArray(Http.request("https://api.github.com/users/$user/events/public?per_page=30", headers)))
        if (token != null) {
            val query = "query(\$user:String!){user(login:\$user){contributionsCollection{contributionCalendar{" +
                "totalContributions weeks{contributionDays{date contributionCount}}}}}}"
            val body = JSONObject().put("query", query).put("variables", JSONObject().put("user", user)).toString()
            out.put("calendar", JSONObject(Http.request("https://api.github.com/graphql", headers, body)))
        }
        return out.toString()
    }

    fun parse(text: String): GitHubState {
        val json = JSONObject(text)
        val events = json.getJSONArray("events")
        val activity = (0 until events.length()).mapNotNull { i ->
            val event = events.getJSONObject(i)
            val summary = summarize(event.getString("type"), event.optJSONObject("payload") ?: JSONObject()) ?: return@mapNotNull null
            Activity(summary, event.getJSONObject("repo").getString("name"), Instant.parse(event.getString("created_at")).toEpochMilli())
        }
        val calendar = json.optJSONObject("calendar") ?: return GitHubState(activity, emptyList(), 0)
        val user = calendar.optJSONObject("data")?.optJSONObject("user") ?: throw JSONException("No such user")
        val collection = user.getJSONObject("contributionsCollection").getJSONObject("contributionCalendar")
        val weeks = collection.getJSONArray("weeks")
        val days = (0 until weeks.length()).flatMap { w ->
            val list = weeks.getJSONObject(w).getJSONArray("contributionDays")
            (0 until list.length()).map { d ->
                list.getJSONObject(d).let { Contribution(LocalDate.parse(it.getString("date")), it.getInt("contributionCount")) }
            }
        }
        return GitHubState(activity, days, collection.getInt("totalContributions"))
    }

    private fun summarize(type: String, payload: JSONObject): String? = when (type) {
        "PushEvent" -> "Pushed to ${payload.optString("ref").substringAfterLast('/').ifEmpty { "a branch" }}"
        "PullRequestEvent" -> "${verb(payload)} a pull request"
        "PullRequestReviewEvent" -> "Reviewed a pull request"
        "IssuesEvent" -> "${verb(payload)} an issue"
        "IssueCommentEvent", "PullRequestReviewCommentEvent", "CommitCommentEvent" -> "Commented"
        "CreateEvent" -> "Created a ${payload.optString("ref_type").ifEmpty { "repository" }}"
        "ReleaseEvent" -> "Published a release"
        "WatchEvent" -> "Starred"
        "ForkEvent" -> "Forked"
        "PublicEvent" -> "Made public"
        else -> null
    }

    private fun verb(payload: JSONObject) =
        payload.optString("action").ifEmpty { "updated" }.replace('_', ' ').replaceFirstChar(Char::uppercase)
}
