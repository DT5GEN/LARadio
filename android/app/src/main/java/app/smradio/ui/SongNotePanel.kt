package app.smradio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.smradio.R
import app.smradio.ai.SongPrompts
import app.smradio.text.asString

/**
 * "The meaning of the song" / "the detailed analysis" in place of the lyrics: the answer (selectable, so a phrase
 * can be copied), its sources as links, which service answered; "↻" asks again, "✕" goes back to the lyrics.
 */
@Composable
fun SongNotePanel(state: NoteState, onAgain: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (state.kind == SongPrompts.Kind.DEEP) R.string.ai_deep else R.string.ai_gist),
                color = Sand, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f),
            )
            if (!state.busy) FilterChip(stringResource(R.string.ai_again), false, Sand, onAgain)
            Text(
                "✕", color = Sand, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClose).padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 10.dp)) {
            when {
                state.busy -> Text(
                    stringResource(if (state.kind == SongPrompts.Kind.DEEP) R.string.ai_thinking_deep else R.string.ai_thinking),
                    color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
                )
                state.error != null -> Text(state.error.asString(), color = ErrorRed, fontSize = 13.sp, lineHeight = 19.sp)
                state.note != null -> {
                    val note = state.note
                    val text = remember(note.text) { markdown(note.text) }
                    SelectionContainer { Text(text, color = TextMain, fontSize = 15.sp, lineHeight = 23.sp) }
                    if (note.sources.isNotEmpty()) {
                        Text(
                            stringResource(R.string.ai_sources), color = Muted, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                        )
                        note.sources.forEachIndexed { i, s ->
                            Text(
                                "${i + 1}. " + s.title.ifBlank { s.url }, color = Sand, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                textDecoration = TextDecoration.Underline,
                                modifier = Modifier.fillMaxWidth().clickable { runCatching { uri.openUri(s.url) } }.padding(vertical = 5.dp),
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.ai_answered_by, note.service, note.model) +
                            if (state.kind == SongPrompts.Kind.DEEP) "" else "\n" + stringResource(R.string.ai_gist_caution),
                        color = Muted.copy(alpha = 0.7f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 14.sp,
                        modifier = Modifier.padding(top = 14.dp, bottom = 10.dp),
                    )
                }
            }
        }
    }
}

/** The little Markdown the models write: headings, **bold**, lists and [links](…) as plain styled text. */
private fun markdown(src: String): AnnotatedString = buildAnnotatedString {
    val bold = Regex("""\*\*(.+?)\*\*""")
    val link = Regex("""\[([^\]]+)]\((https?://[^)]+)\)""")
    src.lines().forEachIndexed { n, raw ->
        if (n > 0) append('\n')
        val line = raw.trimEnd()
        val heading = Regex("^#{1,6}\\s+").find(line)
        if (heading != null) {
            withStyle(SpanStyle(color = Sand, fontWeight = FontWeight.Bold, fontSize = 16.sp)) { append(line.substring(heading.range.last + 1).replace("**", "")) }
            return@forEachIndexed
        }
        var body = line.replace(link) { it.groupValues[1] }
        body = Regex("^(\\s*)[-*]\\s+").replace(body) { it.groupValues[1] + "• " }
        var at = 0
        for (m in bold.findAll(body)) {
            append(body.substring(at, m.range.first))
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Hot)) { append(m.groupValues[1]) }
            at = m.range.last + 1
        }
        append(body.substring(at))
    }
}
