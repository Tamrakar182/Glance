package com.manjul.glance.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Unit tests run in the `app` directory. */
class CreditsTest {
    private fun asset(path: String) = File("src/main/assets/$path").readText()

    @Test fun everyBundledLicenceCanBeRead() {
        for (credit in Credits.all) credit.file?.let { assertTrue(it, Credits.paragraphs(asset(it)).size > 3) }
    }

    @Test fun appShowsTheLicenceOfTheRepository() = assertEquals(File("../LICENSE").readText(), asset("licences/MIT.txt"))

    @Test fun noticesFileNamesTheSameWorks() {
        val notices = File("../THIRD_PARTY_NOTICES.md").readText()
        for (credit in Credits.all.drop(1)) {
            assertTrue(credit.name, credit.name in notices)
            assertTrue(credit.url, credit.url in notices)
        }
    }

    @Test fun paragraphsAreJoinedAndNoWordIsLost() {
        assertEquals(listOf("One two", "Three"), Credits.paragraphs("  One\n  two\n\n-----\n  \nThree\n"))
        for (file in Credits.all.mapNotNull { it.file }) {
            val words = Regex("""\s+""")
            val rule = Regex("-+")
            assertEquals(
                asset(file).trim().split(words).filterNot(rule::matches),
                Credits.paragraphs(asset(file)).flatMap { it.split(words) }.filterNot(rule::matches),
            )
        }
    }

    @Test fun linksAreHttps() {
        for (credit in Credits.all) {
            assertTrue(credit.url.startsWith("https://"))
            assertFalse(credit.licenceUrl.startsWith("http://"))
        }
    }
}
