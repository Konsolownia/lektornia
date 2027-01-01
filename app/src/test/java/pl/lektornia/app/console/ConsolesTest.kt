package pl.lektornia.app.console

import com.google.gson.Gson
import com.metallic.chiaki.lib.DiscoveryHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.lektornia.app.psn.PsnConsole

class ConsolesTest {
    private fun paired(mac: String, account: String?) = PairedConsole(mac, "PS5", true, ByteArray(16), ByteArray(16), null, account)
    private val second = paired("aa", "2")
    private val main = paired("bb", "1")
    private val old = paired("cc", null)

    /** Keys of another account would log the wrong user in and take the controller away from the player. */
    @Test fun onlyPairingsOfTheSignedInAccountCount() {
        assertEquals(listOf(second, old), Consoles.usable(listOf(second, main, old), "2"))
        assertEquals(listOf(second, main, old), Consoles.usable(listOf(second, main, old), null))
    }

    @Test fun oneConsoleFromThreeSources() {
        val host = DiscoveryHost(DiscoveryHost.State.READY, 997u, "192.168.0.5", null, "00030010", "PS5", "PS5", "AA", null, "Resident Evil 2")
        val one = Consoles.merge(listOf(second), listOf(host), listOf(PsnConsole("PS5", "0".repeat(64), true))).single()
        assertEquals("192.168.0.5", one.address)
        assertEquals("Resident Evil 2", one.runningGame)
        assertEquals(second, one.paired)
    }

    @Test fun withoutOwnPairingTheConsoleAsksForOne() {
        val host = DiscoveryHost(DiscoveryHost.State.READY, 997u, "192.168.0.5", null, "00030010", "PS5", "PS5", "BB", null, null)
        assertNull(Consoles.merge(Consoles.usable(listOf(main), "2"), listOf(host), emptyList()).single().paired)
    }

    /** Phones updated from 1.0.1 already went through the switch of users, so they must not be told about it again. */
    @Test fun aPairingSavedByAnOlderVersionIsNotFresh() {
        val saved = Gson().toJsonTree(paired("aa", "2")).asJsonObject.apply { remove("fresh") }
        assertFalse(Gson().fromJson(saved, PairedConsole::class.java).fresh)
    }

    /** On weak Wi-Fi the broadcast goes unanswered while the console still answers at its address. */
    @Test fun aConsoleHeardTwiceIsOneAndTheDirectAnswerCounts() {
        fun host(state: DiscoveryHost.State, id: String) = DiscoveryHost(state, 997u, "192.168.0.5", null, "00030010", "PS5", "PS5", id, null, null)
        val awake = host(DiscoveryHost.State.READY, "AA")
        val asleep = host(DiscoveryHost.State.STANDBY, "AA")
        val other = host(DiscoveryHost.State.READY, "BB")
        assertEquals(listOf(awake, other), Consoles.together(mapOf("" to listOf(asleep, other), "192.168.0.5" to listOf(awake))))
        assertEquals(listOf(awake), Consoles.together(mapOf("" to emptyList(), "192.168.0.5" to listOf(awake))))
    }

    @Test fun aFreshPairingDiffersFromAUsedOne() = assertNotEquals(second, second.copy(fresh = true))
}
