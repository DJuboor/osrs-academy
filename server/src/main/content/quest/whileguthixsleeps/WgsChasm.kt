package content.quest.whileguthixsleeps

import content.skill.magic.SpellListener
import content.skill.magic.Modern
import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location

/**
 * The chasm under the Tears of Guthix cave, the Ancient Guthix Temple, the Stone of Jas and Lucien's demons. The
 * chasm's floor follows the OSRS transcript (remains, rocks, braziers, recesses, mechanisms) on this cache's 2008
 * objects: the recesses are the square holes, the elemental blocks are the Air, Water, Earth and Fire keys, the
 * mechanisms sit in the skulls' nose cavities, and the stone cube opens the skull's way up to the temple. Owns what
 * `content.boss.GuthixChasm` stood in for.
 */
object WgsChasm {
    private const val CH = "Into the Chasm"
    private const val ST = "RS:The mysterious stone"
    private val ORB_OF = mapOf("air" to W.AIR_ORB, "water" to W.WATER_ORB, "earth" to W.EARTH_ORB, "fire" to W.FIRE_ORB)
    private val KEY_OF = mapOf("air" to W.AIR_KEY, "water" to W.WATER_KEY, "earth" to W.EARTH_KEY, "fire" to W.FIRE_KEY)
    private val HOLE_OF = mapOf(W.SQUARE_HOLES[0] to "air", W.SQUARE_HOLES[1] to "water", W.SQUARE_HOLES[2] to "earth", W.SQUARE_HOLES[3] to "fire")
    /** The three lower skulls' cavities: west air, middle water, east earth; the fire recess sits above the stone cube. */
    private val CAVITY_OF = mapOf(40275 to "air", 40274 to "water", 40273 to "earth")

    fun inserted(p: Player, el: String) = Q.flag(p, "mech-$el") != 0
    fun skullOpen(p: Player) = listOf("air", "water", "earth", "fire").all { inserted(p, it) }

    /** May the player take the light creature down and the skull's walls up: the quest's chasm stage. */
    @JvmStatic
    fun chasmOpen(p: Player): Boolean = Q.stage(p) >= Q.FIND_ENTRANCE

    /** May the player climb through the skull's cave opening into the temple. */
    @JvmStatic
    fun templeOpen(p: Player): Boolean {
        if (Q.stage(p) >= Q.COMPLETE || Q.stage(p) >= Q.TEMPLE) return true
        sendMessage(p, "The way into the skull is sealed.")
        return false
    }

    fun light(p: Player) {
        if (Q.stage(p) == Q.FIND_ENTRANCE) Q.setStage(p, Q.INTO_CHASM)
        if (Q.stage(p) == Q.INTO_CHASM) {
            Q.setStage(p, Q.CHASM_PUZZLE)
            runTask(p, 2) { WgsTalk.play(p, "$CH/Arriving at the bottom of the chasm", W.MOVARIO) }
        }
    }

    fun remains(p: Player, id: Int) {
        if (id == W.REMAINS[0]) {
            if (!inInventory(p, W.SPADE)) addItemOrDrop(p, W.SPADE)
            if (!inInventory(p, W.DRUID_POUCH)) { addItemOrDrop(p, W.SICKLE_BLESSED); addItemOrDrop(p, W.DRUID_POUCH) }
            WgsTalk.play(p, "$CH/Searching the skeletal remains (spade)", W.MOVARIO)
        } else WgsTalk.play(p, "$CH/Searching the skeletal remains (hammer and chisel)", W.MOVARIO)
    }

    fun rocks(p: Player, id: Int) = WgsTalk.play(p, if (id == W.ROCKS[0]) "$CH/Searching the rocks (fire orb)" else "$CH/Searching the rocks (earth orb)", W.MOVARIO)

    fun brazier(p: Player, id: Int) {
        val el = if (id == W.BRAZIERS[0] || id == W.BRAZIERS[2]) "air" else "water"
        WgsTalk.play(p, "$CH/Inspecting the $el orb brazier", W.MOVARIO)
    }

    fun hole(p: Player, id: Int) = WgsTalk.play(p, "$CH/Inspecting the ${HOLE_OF[id]} recess", W.MOVARIO)

    fun orbOnHole(p: Player, orb: Int, hole: Int) {
        val el = HOLE_OF[hole] ?: return
        if (ORB_OF[el] != orb) { WgsTalk.play(p, "$CH/Using an orb on the wrong recess", W.MOVARIO); return }
        if (!removeItem(p, orb)) return
        addItemOrDrop(p, KEY_OF[el]!!)
        WgsTalk.play(p, "$CH/Using the $el orb on the $el recess", W.MOVARIO)
    }

    fun cavity(p: Player, id: Int) {
        val el = CAVITY_OF[id] ?: return
        if (p.equipment.get(3) != null || p.equipment.get(5) != null) {
            WgsTalk.play(p, "$CH/Crawling into a cavity", W.MOVARIO); return
        }
        WgsTalk.play(p, "$CH/Searching the $el mechanism", W.MOVARIO)
    }

    fun keyInto(p: Player, key: Int, el: String) {
        val wanted = KEY_OF[el]
        if (key != wanted) { WgsTalk.play(p, "$CH/Inserting an elemental block into the wrong mechanism", W.MOVARIO); return }
        if (inserted(p, el) || !removeItem(p, key)) return
        Q.setFlag(p, "mech-$el")
        WgsTalk.play(p, "$CH/Inserting the $el block into the $el mechanism", W.MOVARIO)
    }

    fun cube(p: Player) {
        if (!skullOpen(p)) { sendMessage(p, "The stone cube doesn't move."); return }
        WgsTalk.play(p, "$CH/Inspecting the stone cube", W.MOVARIO)
        if (Q.stage(p) == Q.CHASM_PUZZLE) Q.setStage(p, Q.TEMPLE)
    }

    // ---- the temple: the druid spirits, the statues' bowls, the dolmens and the stone table

    fun spirit(p: Player, npc: NPC) {
        if (Q.stage(p) != Q.TEMPLE) { sendMessage(p, "The spirit drifts, unaware of you."); return }
        if (!inInventory(p, W.DRUID_POUCH)) { sendMessage(p, "You'll need a druid pouch to free this spirit."); return }
        val freed = Q.flag(p, "spirits")
        val i = W.DRUID_SPIRITS.indexOf(npc.id).coerceAtLeast(0)
        if (freed and (1 shl i) != 0) return
        Q.setFlag(p, "spirits", freed or (1 shl i))
        WgsTalk.play(p, "RS:The Ancient Guthix Temple/Freeing a druid spirit", npc.id)
        // each freed spirit leaves two dolmens' worth of ingredients; the statues take them and give up a dolmen each
        for (j in 0..1) { val d = W.DOLMENS[i * 2 + j]; if (!inInventory(p, d)) addItemOrDrop(p, d) }
        if (npc.isActive && WgsFights.ownedBy(npc, p)) npc.clear()
    }

    fun dolmenOnTable(p: Player, dolmen: Int) {
        if (!removeItem(p, dolmen)) return
        val placed = Q.flag(p, "dolmens") or (1 shl W.DOLMENS.indexOf(dolmen))
        Q.setFlag(p, "dolmens", placed)
        if (Integer.bitCount(placed) >= 8) {
            WgsTalk.play(p, "RS:The Ancient Guthix Temple/Upon placing all eight dolmens on the stone table", W.MOVARIO)
            Q.setStage(p, Q.BALANCE)
        } else WgsTalk.play(p, "RS:The Ancient Guthix Temple/Placing a dolmen on the stone table", W.MOVARIO)
    }

    fun mysteriousStone(p: Player, node: Node) {
        when (Q.stage(p)) {
            Q.BALANCE -> if (Q.flag(p, "balance-beaten") == 0) {
                WgsTalk.play(p, "$ST/Searching the mysterious stone", W.BALANCE_ELEMENTAL[0])
            } else {
                Q.setStage(p, Q.STONE_OF_JAS)
                WgsTalk.play(p, "$ST/After defeating the Balance Elemental and searching the mysterious stone", W.MOVARIO_STONE)
            }
            Q.STONE_OF_JAS -> WgsTalk.play(p, "$ST/After defeating the Balance Elemental and searching the mysterious stone", W.MOVARIO_STONE)
            else -> sendMessage(p, "A large stone, humming with power.")
        }
    }

    // ---- hooks the dialogue router passes on

    fun cond(p: Player, t: String): Boolean = when {
        t.contains("neither a hammer nor a chisel") -> !inInventory(p, W.HAMMER) && !inInventory(p, W.CHISEL)
        t.contains("chisel but not a hammer") -> inInventory(p, W.CHISEL) && !inInventory(p, W.HAMMER)
        t.contains("hammer but not a chisel") -> inInventory(p, W.HAMMER) && !inInventory(p, W.CHISEL)
        t.contains("does not have both a hammer and chisel") -> !(inInventory(p, W.HAMMER) && inInventory(p, W.CHISEL))
        t.contains("has both a hammer and chisel") || t.contains("has a hammer and chisel") -> inInventory(p, W.HAMMER) && inInventory(p, W.CHISEL)
        t.contains("does not have a spade") -> !inInventory(p, W.SPADE)
        t.contains("has a spade") -> inInventory(p, W.SPADE)
        t.contains("does not have both hands free") -> p.equipment.get(3) != null || p.equipment.get(5) != null
        t.contains("weapons equipped") -> p.equipment.get(3) != null
        t.contains("familiar or pet out") -> p.familiarManager.hasFamiliar()
        t.startsWith("before the") && t.contains("block has been inserted") -> !inserted(p, t.substringAfter("before the ").substringBefore(" "))
        t.startsWith("after the") && t.contains("block has been inserted") -> inserted(p, t.substringAfter("after the ").substringBefore(" "))
        t.contains("fire block is the last") -> listOf("air", "water", "earth").all { inserted(p, it) }
        t.contains("fire block is not the last") -> !listOf("air", "water", "earth").all { inserted(p, it) }
        else -> false
    }

    fun event(d: WgsDialogue, text: String) {
        val p = d.who
        when {
            text.startsWith("You search the skeleton and find a hammer and a chisel") -> { addItemOrDrop(p, W.HAMMER); addItemOrDrop(p, W.CHISEL) }
            text.startsWith("You search the skeleton and find a hammer") -> addItemOrDrop(p, W.HAMMER)
            text.startsWith("You search the skeleton and find a chisel") -> addItemOrDrop(p, W.CHISEL)
            text.startsWith("You search the skeleton and find a spade") -> if (!inInventory(p, W.SPADE)) addItemOrDrop(p, W.SPADE)
            text.startsWith("You manage to release the fire orb") -> addItemOrDrop(p, W.FIRE_ORB)
            text.startsWith("You manage to release the earth orb") -> addItemOrDrop(p, W.EARTH_ORB)
            text.startsWith("You manage to release the air orb") ->
                addItemOrDrop(p, if (d.key.contains("water")) W.WATER_ORB else W.AIR_ORB)
            text.startsWith("You place your hands on the strange cube") -> if (Q.stage(p) == Q.CHASM_PUZZLE) Q.setStage(p, Q.TEMPLE)
            text.contains("The Balance Elemental attacks the player") || text.contains("Balance Elemental spawns") ->
                d.after = { WgsFights.balance(p, p.location.transform(0, 2, 0)) }
            text.contains("Lucien spawns in two tormented demons") || text.contains("summons two Tormented Demons") -> {
                Q.setStage(p, Q.DEMONS)
                d.after = { WgsFights.demons(p, p.location) }
            }
            else -> {}
        }
    }

    fun ended(p: Player, key: String) {
        when {
            key.endsWith("Talking to Silif after he has been restored and fed") -> Q.setFlag(p, "silif-following")
            key.endsWith("Leaving Silif by the map board") || key.endsWith("Talking to Silif at the inner base") -> Q.setFlag(p, "silif-map")
            key == "$ST/After defeating the Balance Elemental and searching the mysterious stone" ->
                WgsTalk.play(p, "$ST/Lucien arrives", W.LUCIEN)
            key == "$ST/Lucien arrives" && Q.stage(p) == Q.STONE_OF_JAS -> { Q.setStage(p, Q.DEMONS); WgsFights.demons(p, p.location) }
            else -> {}
        }
    }
}

class WgsChasmListeners : InteractionListener {
    override fun defineListeners() {
        on(W.REMAINS, IntType.SCENERY, "search") { p, n -> WgsChasm.remains(p, n.id); true }
        on(W.REMAINS + W.SKELETON, IntType.SCENERY, "look-at") { p, _ -> sendMessage(p, "Someone came down here long before you, and did not leave."); true }
        on(W.SKELETON, IntType.SCENERY, "search") { p, _ -> WgsTalk.play(p, "Into the Chasm/Searching the skeleton", W.MOVARIO); true }
        on(W.ROCKS, IntType.SCENERY, "search") { p, n -> WgsChasm.rocks(p, n.id); true }
        on(W.ROCKS, IntType.SCENERY, "look-at") { p, _ -> sendMessage(p, "A pile of rocks."); true }
        on(W.BRAZIERS, IntType.SCENERY, "search") { p, n -> WgsChasm.brazier(p, n.id); true }
        on(W.BRAZIERS, IntType.SCENERY, "look-at") { p, n -> WgsChasm.brazier(p, n.id); true }
        on(W.SQUARE_HOLES, IntType.SCENERY, "search") { p, n -> WgsChasm.hole(p, n.id); true }
        on(W.SQUARE_HOLES, IntType.SCENERY, "look-at") { p, n -> WgsChasm.hole(p, n.id); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.AIR_ORB, W.WATER_ORB, W.EARTH_ORB, W.FIRE_ORB), *W.SQUARE_HOLES) { p, used, with -> WgsChasm.orbOnHole(p, used.id, with.id); true }
        on(W.LOWER_CAVITIES, IntType.SCENERY, "enter") { p, n -> WgsChasm.cavity(p, n.id); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.AIR_KEY, W.WATER_KEY, W.EARTH_KEY, W.FIRE_KEY), 40275) { p, used, _ -> WgsChasm.keyInto(p, used.id, "air"); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.AIR_KEY, W.WATER_KEY, W.EARTH_KEY, W.FIRE_KEY), 40274) { p, used, _ -> WgsChasm.keyInto(p, used.id, "water"); true }
        onUseWith(IntType.SCENERY, intArrayOf(W.AIR_KEY, W.WATER_KEY, W.EARTH_KEY, W.FIRE_KEY), 40273) { p, used, _ -> WgsChasm.keyInto(p, used.id, "earth"); true }
        onUseWith(IntType.NPC, intArrayOf(W.AIR_KEY, W.WATER_KEY, W.EARTH_KEY, W.FIRE_KEY), W.STONE_CUBE) { p, used, _ -> WgsChasm.keyInto(p, used.id, "fire"); true }
        on(W.STONE_CUBE, IntType.NPC, "push") { p, _ -> WgsChasm.cube(p); true }
        on(W.DRUID_SPIRITS, IntType.NPC, "talk-to") { p, n -> WgsChasm.spirit(p, n as NPC); true }
        onUseWith(IntType.NPC, W.DRUID_POUCH, *W.DRUID_SPIRITS) { p, _, with -> WgsChasm.spirit(p, with as NPC); true }
        onUseWith(IntType.SCENERY, W.DOLMENS, W.STONE_TABLE) { p, used, _ -> WgsChasm.dolmenOnTable(p, used.id); true }
        on(W.MYSTERIOUS_STONE + W.STONE_OF_JAS, IntType.SCENERY, "search") { p, n -> WgsChasm.mysteriousStone(p, n); true }
        on(W.MYSTERIOUS_STONE + W.STONE_OF_JAS, IntType.SCENERY, "look-at") { p, _ ->
            sendDialogue(p, WgsTranscript.box("RS:The mysterious stone/Looking at the mysterious stone").ifEmpty { "A large stone, humming with power." }); true
        }
    }
}

/** A charge orb spell cast on the carved tile under the Black Knights' Fortress opens the way to the catacombs. */
class WgsSpells : SpellListener("modern") {
    override fun defineListeners() {
        for (spell in intArrayOf(Modern.CHARGE_WATER_ORB, Modern.CHARGE_EARTH_ORB, Modern.CHARGE_FIRE_ORB, Modern.CHARGE_AIR_ORB)) {
            onCast(spell, OBJECT, W.CARVED_TILE, range = 3) { player, _ ->
                requires(player, 56, arrayOf(Item(564, 3)))
                removeRunes(player)
                animate(player, 726)
                if (!WgsCatacombs.charged(player)) sendDialogue(player, "The orb shatters with the power of the magic, but nothing else happens.")
            }
        }
    }
}
