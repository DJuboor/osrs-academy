package content.quest.toweroflife

import content.data.Quests
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items

/**
 * Creature Creation, under the Tower of Life after the quest: each of the six Symbol of life altars takes one each of
 * two ingredients (never noted); Activate has the Homunculus make that altar's creature, which fights you. The altars,
 * ingredients and creatures are the OSRS wiki's Creature Creation page; the creatures' stats and drops (bones, their
 * ingredient, their satchel, a tea flask) are already this world's (npc_configs, drop_tables). An altar keeps what you
 * placed on it until you activate it. The satchels the creatures drop hold a cake, a banana and a square sandwich
 * (the 2009 wiki) and turn the beckon emote into the builder's whistle (Emotes.BECKON).
 */
class CreatureCreation : InteractionListener {

    companion object {
        const val ALTAR = 21893

        class Altar(val x: Int, val y: Int, val creature: Int, val first: Int, val second: Int)
        val ALTARS = listOf(
            Altar(3058, 4410, 5597, Items.EYE_OF_NEWT_221, Items.FEATHER_314),            // north-east: Newtroost
            Altar(3018, 4410, 5603, Items.COWHIDE_1739, Items.UNICORN_HORN_237),          // north-west: Unicow
            Altar(3043, 4361, 5594, Items.RED_SPIDERS_EGGS_223, Items.RAW_SARDINE_327),   // south-east: Spidine
            Altar(3034, 4361, 5595, Items.RAW_SWORDFISH_371, Items.RAW_CHICKEN_2138),     // south-west: Swordchick
            Altar(3066, 4380, 5596, Items.RAW_JUBBLY_7566, Items.RAW_LOBSTER_377),        // east: Jubster
            Altar(3012, 4380, 5593, Items.RAW_CAVE_EEL_5001, Items.GIANT_FROG_LEGS_4517), // west: Frogeel
        )
        val INGREDIENTS = ALTARS.flatMap { listOf(it.first, it.second) }.toIntArray()

        fun altarAt(loc: Location) = ALTARS.firstOrNull { it.x == loc.x && it.y == loc.y }
        private fun key(a: Altar) = "/save:tol:altar:${ALTARS.indexOf(a)}"
        /** What is on an altar: bit 0 its first ingredient, bit 1 its second. */
        fun placed(player: Player, a: Altar) = getAttribute(player, key(a), 0)

        // Satchels: plain, green, red, black, gold, rune
        val SATCHELS = intArrayOf(Items.PLAIN_SATCHEL_10877, Items.GREEN_SATCHEL_10878, Items.RED_SATCHEL_10879, Items.BLACK_SATCHEL_10880, Items.GOLD_SATCHEL_10881, Items.RUNE_SATCHEL_10882)
        val FOODS = intArrayOf(Items.CAKE_1891, Items.BANANA_1963, Items.SQUARE_SANDWICH_6965)
        private fun food(player: Player, satchel: Int) = getAttribute(player, "/save:tol:satchel:$satchel", 0)
    }

    override fun defineListeners() {
        on(ALTAR, IntType.SCENERY, "inspect") { player, node ->
            val a = altarAt(node.location) ?: return@on true
            sendDoubleItemDialogue(player, a.first, a.second, "You see ${getItemName(a.first).lowercase()} and ${getItemName(a.second).lowercase()} carved into the altar.")
            return@on true
        }

        onUseWith(IntType.SCENERY, INGREDIENTS, ALTAR) { player, used, with ->
            val a = altarAt(with.location) ?: return@onUseWith true
            if (!isQuestComplete(player, Quests.TOWER_OF_LIFE)) { sendMessage(player, "Nothing happens."); return@onUseWith true }
            val bit = when (used.id) { a.first -> 1; a.second -> 2; else -> 0 }
            when {
                bit == 0 -> sendMessage(player, "This altar doesn't take that.")
                (placed(player, a) and bit) != 0 -> sendMessage(player, "There is already ${getItemName(used.id).lowercase()} on the altar.")
                removeItem(player, Item(used.id, 1)) -> {
                    setAttribute(player, key(a), placed(player, a) or bit)
                    player.animate(Animation(832))
                    sendMessage(player, "You place the ${getItemName(used.id).lowercase()} on the altar.")
                }
            }
            return@onUseWith true
        }

        on(ALTAR, IntType.SCENERY, "activate") { player, node ->
            val a = altarAt(node.location) ?: return@on true
            if (!isQuestComplete(player, Quests.TOWER_OF_LIFE)) { sendMessage(player, "Nothing happens."); return@on true }
            if (placed(player, a) != 3) {
                sendNPCDialogue(player, TolNpc.HOMUNCULUS, "You no haveee the two materials need.")
                return@on true
            }
            setAttribute(player, key(a), 0)
            sendNPCDialogue(player, TolNpc.HOMUNCULUS, "You haveee materials need. Here goes!")
            animateScenery(player, node as core.game.node.scenery.Scenery, TolAnim.LIFESYMBOL_GLOW)
            lock(player, 2)
            runTask(player, 2) { create(player, a) }
            return@on true
        }

        on(SATCHELS, IntType.ITEM, "inspect") { player, node ->
            val f = food(player, node.id)
            val names = FOODS.filterIndexed { i, _ -> (f and (1 shl i)) != 0 }.map { getItemName(it).lowercase() }
            sendMessage(player, if (names.isEmpty()) "The satchel is empty." else "The satchel holds: ${names.joinToString(", ")}.")
            return@on true
        }
        on(SATCHELS, IntType.ITEM, "empty") { player, node ->
            val f = food(player, node.id)
            if (f == 0) { sendMessage(player, "The satchel is empty."); return@on true }
            for ((i, id) in FOODS.withIndex()) if ((f and (1 shl i)) != 0) {
                if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); break }
                addItem(player, id)
                setAttribute(player, "/save:tol:satchel:${node.id}", food(player, node.id) and (1 shl i).inv())
            }
            return@on true
        }
        onUseWith(IntType.ITEM, FOODS, *SATCHELS) { player, used, with ->
            val bit = 1 shl FOODS.indexOf(used.id)
            if ((food(player, with.id) and bit) != 0) { sendMessage(player, "The satchel already holds ${getItemName(used.id).lowercase()}."); return@onUseWith true }
            if (removeItem(player, Item(used.id, 1))) {
                setAttribute(player, "/save:tol:satchel:${with.id}", food(player, with.id) or bit)
                sendMessage(player, "You put the ${getItemName(used.id).lowercase()} in the satchel.")
            }
            return@onUseWith true
        }
    }

    /** The altar's creature, beside it, after you. It is yours alone and leaves if you leave it. */
    private fun create(player: Player, a: Altar) {
        val spot = core.game.world.map.RegionManager.getSpawnLocation(player, NPC(a.creature)) ?: Location.create(a.x + 1, a.y - 1, 0)
        val npc = NPC(a.creature, spot)
        npc.isRespawn = false
        npc.setAttribute("tol:owner", player.username)
        npc.init()
        npc.graphics(Graphics(TolAnim.GFX_MAGIC))
        npc.attack(player)
        runWorldTask(500) { if (npc.isActive && !npc.inCombat()) npc.clear() }
    }
}

/** The beckon emote turns into the builder's whistle in any piece of the builder's costume or with a satchel worn. */
object TowerOfLifeEmote {
    @JvmStatic
    fun enhancesBeckon(player: Player): Boolean =
        TowerOfLife.COSTUME.any { inEquipment(player, it) } || Items.HARD_HAT_10883.let { inEquipment(player, it) } ||
            CreatureCreation.SATCHELS.any { inEquipment(player, it) }
}
