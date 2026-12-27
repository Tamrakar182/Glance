package np.com.manjultamrakar.glance.feature.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotesTest {
    @Test fun roundTrips() {
        val notes = listOf(Note(2, "Line one\n\"two\""), Note(1, "चिया"))
        assertEquals(notes, Notes.decode(Notes.encode(notes)))
    }

    @Test fun damageIsReportedNotHidden() {
        assertNull(Notes.decode("[{\"id\":1}]"))
        assertNull(Notes.decode("nope"))
    }
}
