package app.smradio.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Up to three country tabs, at least one; the screen explains a refused tap instead of ignoring it. */
class CountryTabsTest {
    @Test fun `a fourth country is refused with a reason`() =
        assertEquals(CountryTabs.Toggle.TooMany, CountryTabs.toggle(listOf("la", "es", "se"), "ua"))

    @Test fun `the last country cannot be removed`() =
        assertEquals(CountryTabs.Toggle.LastOne, CountryTabs.toggle(listOf("la"), "la"))

    @Test fun `a country is added while there is room`() =
        assertEquals(CountryTabs.Toggle.Changed(listOf("la", "ua")), CountryTabs.toggle(listOf("la"), "ua"))

    @Test fun `a chosen country is removed`() =
        assertEquals(CountryTabs.Toggle.Changed(listOf("la", "se")), CountryTabs.toggle(listOf("la", "es", "se"), "es"))

    @Test fun `the hint names the country that was tapped`() =
        assertEquals(
            "Во вкладках может быть только 3 страны. Уберите одну из выбранных, чтобы добавить «Украина».",
            CountryTabs.tooManyHint("Украина"),
        )
}
