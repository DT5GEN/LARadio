package app.smradio.ui

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText

/** The drawn signs of the player buttons have no text: they are found by what the screen reader says. */
private val SIGNS = mapOf("▶" to "Играть", "⏸" to "Пауза", "⏮" to "Предыдущая", "⏭" to "Следующая")

/** A button by its text or, for "▶ ⏸ ⏮ ⏭", by its drawn sign. */
internal fun labelled(label: String, substring: Boolean = false): SemanticsMatcher =
    SIGNS[label]?.let { hasContentDescription(it) } ?: hasText(label, substring = substring)
