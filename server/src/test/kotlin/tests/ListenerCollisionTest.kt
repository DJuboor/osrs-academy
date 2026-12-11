package tests

import TestUtils
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import java.io.ByteArrayOutputStream
import java.io.PrintStream

/** The boot's content load logs no LISTENER COLLISION: where two handlers claim one id, the generic one gives it up. */
class ListenerCollisionTest {
    @Test fun loading_every_content_class_as_the_boot_does_logs_no_listener_collision() {
        TestUtils.preTestSetup()
        val err = ByteArrayOutputStream()
        val was = System.err
        System.setErr(PrintStream(err, true))
        try { ClassScanner.scanClasspath(); ClassScanner.loadPureInterfaces() } finally { System.setErr(was) }
        val collisions = err.toString().lines().filter { "LISTENER COLLISION" in it }
        assertEquals(emptyList<String>(), collisions)
        // the quests' handlers own the ids the generic ones gave up
        val read = InteractionListeners.get(Items.IORWERTHS_MESSAGE_3207, IntType.ITEM.ordinal, "read")!!
        assertTrue(read::class.java.name.startsWith("content.quest.regicide."), read::class.java.name)
        val empty = InteractionListeners.get(Items.MILKY_MIXTURE_7471, IntType.ITEM.ordinal, "empty")!!
        assertTrue(empty::class.java.name.startsWith("content.quest.recipefordisaster."), empty::class.java.name)
    }
}
