package tests

import TestUtils
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.plugin.ClassScanner
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/**
 * An item used on an NPC runs the listener on the spawned NPC's own id first, then on the form the player is shown; that
 * form is built with no tile (NPC.children), so a listener on it alone walks the player toward nothing. Every use-with
 * listener on a shown form of a spawned multi-NPC is registered on the spawn's id too (A Tail of Two Cats' Unferth).
 */
class UseOnShownNpcTest {
    @Suppress("UNCHECKED_CAST")
    private fun keys(name: String): Set<String> =
        (InteractionListeners.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(InteractionListeners) as Map<String, Any?>).keys

    @Test
    fun every_use_on_a_shown_npc_also_answers_its_spawn() {
        TestUtils.preTestSetup()
        ClassScanner.scanClasspath()
        ClassScanner.loadPureInterfaces()
        ClassScanner.loadSideEffectfulPlugins()
        val npc = IntType.NPC.ordinal.toString()
        // (item used, or -1 for any) on an NPC id
        val listened = keys("useWithListeners").map { it.split(':') }.filter { it[2] == npc }.map { it[0].toInt() to it[1].toInt() } +
            keys("useAnyWithListeners").map { it.split(':') }.filter { it[1] == npc }.map { -1 to it[0].toInt() }
        val on = listened.toSet()
        val spawned = (JSONParser().parse(File("data/configs/npc_spawns.json").readText()) as JSONArray)
            .map { ((it as JSONObject)["npc_id"] as String).toInt() }.toSortedSet()
        val missing = spawned.flatMap { spawn ->
            val shown = NPCDefinition.forId(spawn).childNPCIds?.filter { it >= 0 && it != spawn }.orEmpty()
            on.filter { (used, id) -> id in shown && (used to spawn) !in on && (-1 to spawn) !in on }
                .map { (used, id) -> "use ${if (used < 0) "any" else used} on $id, shown by spawn $spawn" }
        }.sorted()
        assertEquals(emptyList<String>(), missing)
    }
}
