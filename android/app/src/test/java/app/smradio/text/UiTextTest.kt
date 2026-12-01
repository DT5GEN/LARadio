package app.smradio.text

import org.junit.Assert.assertEquals
import org.junit.Test

/** Texts made by logic without a Context; a fake resolver stands in for Android resources. */
class UiTextTest {
    private val strings = mapOf(1 to "Сохранено: %1\$s", 2 to "ВЫС", 3 to "Не добавлено: %1\$s")
    private fun UiText.text() = resolve { id, args -> String.format(strings.getValue(id), *args) }

    @Test fun `a ready string stays as it is`() = assertEquals("POWER 106", UiText.Raw("POWER 106").text())

    @Test fun `a resource gets its arguments`() = assertEquals("Сохранено: Umbrella", UiText.res(1, "Umbrella").text())

    @Test fun `an argument that is itself a text is resolved first`() =
        assertEquals("Не добавлено: Сохранено: x", UiText.res(3, UiText.res(1, "x")).text())

    @Test fun `parts are joined and empty ones skipped`() =
        assertEquals("128K · ВЫС", UiText.Join(listOf(UiText.Raw("128K"), UiText.Raw(""), UiText.res(2)), " · ").text())

    @Test fun `equal texts are equal, so state flows and tests can compare them`() =
        assertEquals(UiText.res(1, "a"), UiText.res(1, "a"))
}
