package core.live

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import platform.live.Access
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A large body (a bug report) is read by a few requests at once, fewer of them unsigned: the rest are told to come back. */
class UploadGateTest {
    @Test fun unsignedUploadsPastTwoAtOnceAreTurnedAwayAndSignedOnesStillRun() {
        val inside = CountDownLatch(2)
        val release = CountDownLatch(1)
        val held = (1..2).map { i -> thread { Access.gated(false, "10.0.0.$i") { inside.countDown(); release.await(10, TimeUnit.SECONDS) } } }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        var ran = false
        assertFalse(Access.gated(false, "10.0.0.3") { ran = true }, "a third unsigned body while two are being read")
        assertFalse(ran)
        assertTrue(Access.gated(true, "10.0.0.3") { ran = true }, "a signed one has its own places")
        assertTrue(ran)
        release.countDown()
        held.forEach { it.join(10_000) }
        assertTrue(Access.gated(false, "10.0.0.3") { }, "a place freed is taken again")
    }

    /** One address holds two places at most, signed or not; the others stay free for everyone else. */
    @Test fun oneAddressHoldsTwoUploadPlacesAtMost() {
        val inside = CountDownLatch(2)
        val release = CountDownLatch(1)
        val held = (1..2).map { thread { Access.gated(true, "203.0.113.7") { inside.countDown(); release.await(10, TimeUnit.SECONDS) } } }
        assertTrue(inside.await(10, TimeUnit.SECONDS))
        assertFalse(Access.gated(true, "203.0.113.7") { }, "a third from the same address")
        assertTrue(Access.gated(true, "203.0.113.8") { }, "another address still gets in")
        release.countDown()
        held.forEach { it.join(10_000) }
        assertTrue(Access.gated(true, "203.0.113.7") { }, "its places freed, the address gets in again")
    }
}
