package app.smradio.playback

import app.smradio.playback.SessionButtons.Button
import app.smradio.playback.SessionButtons.Rec
import app.smradio.playback.SessionButtons.Txt
import org.junit.Assert.assertEquals
import org.junit.Test

/** The buttons next to play/pause in the notification and on the lock screen: at most two, by the situation. */
class SessionButtonsTest {
    @Test fun `ready to record and a song with lyrics — REC and TXT`() =
        assertEquals(listOf(Button.REC, Button.TXT), SessionButtons.layout(Rec.IDLE, Txt.READY))

    @Test fun `while recording REC becomes stop`() =
        assertEquals(listOf(Button.REC_STOP, Button.TXT_SAVED), SessionButtons.layout(Rec.RECORDING, Txt.SAVED))

    @Test fun `waiting for the next song — record now and cancel, the lyrics button gives way`() =
        assertEquals(listOf(Button.REC_NOW, Button.REC_CANCEL), SessionButtons.layout(Rec.ARMED, Txt.READY))

    @Test fun `a stream that cannot be recorded and no song title — no buttons`() =
        assertEquals(emptyList<Button>(), SessionButtons.layout(Rec.NONE, Txt.NONE))

    @Test fun `lyrics being looked up or not found keep their own button`() {
        assertEquals(listOf(Button.TXT_BUSY), SessionButtons.layout(Rec.NONE, Txt.BUSY))
        assertEquals(listOf(Button.REC, Button.TXT_MISSING), SessionButtons.layout(Rec.IDLE, Txt.MISSING))
    }

    @Test fun `the recorder state maps to the REC button`() {
        assertEquals(Rec.NONE, SessionButtons.recOf(canRecord = false, recording = false, armed = false, backgroundHere = false))
        assertEquals(Rec.IDLE, SessionButtons.recOf(canRecord = true, recording = false, armed = false, backgroundHere = false))
        assertEquals(Rec.ARMED, SessionButtons.recOf(canRecord = true, recording = false, armed = true, backgroundHere = false))
        assertEquals(Rec.RECORDING, SessionButtons.recOf(canRecord = true, recording = true, armed = false, backgroundHere = false))
        // a song of this station is being finished in the background: REC stops it, as in the app
        assertEquals(Rec.RECORDING, SessionButtons.recOf(canRecord = true, recording = false, armed = false, backgroundHere = true))
    }

    @Test fun `without the network the recordings take a free place and push nothing out`() {
        assertEquals(listOf(Button.RECORDINGS), SessionButtons.layout(Rec.NONE, Txt.NONE, offline = true))
        assertEquals(listOf(Button.TXT_SAVED, Button.RECORDINGS), SessionButtons.layout(Rec.NONE, Txt.SAVED, offline = true))
        assertEquals(listOf(Button.REC, Button.TXT), SessionButtons.layout(Rec.IDLE, Txt.READY, offline = true))
        assertEquals(listOf(Button.REC_NOW, Button.REC_CANCEL), SessionButtons.layout(Rec.ARMED, Txt.NONE, offline = true))
    }
}
