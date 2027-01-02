package app.hamstr

import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals

/** Devices read numbers with a point (AirPlay's and MPD's seeking), whatever language Hamstr speaks. */
class RootFormatTest {
    @Test
    fun pointsInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("seekcur 12.500", rootFormat("seekcur %.3f", 12.5))
            assertEquals("/scrub?position=83.250000", rootFormat("/scrub?position=%.6f", 83.25))
        } finally {
            Locale.setDefault(before)
        }
    }
}
