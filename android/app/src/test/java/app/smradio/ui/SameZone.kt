package app.smradio.ui

import org.junit.rules.ExternalResource
import java.util.TimeZone

/** The zone the kept pictures were made in ([Golden]), for the time of one test: on GitHub the clock of the computer shows UTC. */
class SameZone(private val id: String = ID) : ExternalResource() {
    private lateinit var was: TimeZone

    override fun before() { was = TimeZone.getDefault(); TimeZone.setDefault(TimeZone.getTimeZone(id)) }
    override fun after() = TimeZone.setDefault(was)

    companion object { const val ID = "Asia/Bishkek" }
}
