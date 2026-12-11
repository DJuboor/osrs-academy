package content.boss

import content.skill.magic.SpellListener
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation

/**
 * The Dragon Forge of the Ancient Cavern, as the 2009 wiki has it: the two halves of a strange key are
 * fused on a mithril dragon into the dragonkin key, the key opens the mithril door upstairs, Fire Wave on each of the
 * three dragon heads behind it lights the orb, and the forge up the rough hewn steps then runs with lava; there the
 * three ruined dragon armour pieces and a blast fusion hammer (1,000,000 coins from the Blast Furnace foreman, used up)
 * make a dragon platebody at 92 Smithing. The key halves come from Movario's base in While Guthix Sleeps.
 */
object DragonForge {
    const val KEY_LOOP = 14469
    const val KEY_TEETH = 14470
    const val DRAGONKIN_KEY = 14471
    const val LUMP = 14472
    const val SLICE = 14474
    const val SHARD = 14476
    const val HAMMER = 14478
    const val PLATEBODY = 14479
    val PIECES = intArrayOf(LUMP, SLICE, SHARD)

    const val SMITHING = 92
    const val XP = 2000.0
    const val HAMMER_PRICE = 1_000_000

    const val MITHRIL_DRAGON = 5363
    val HEADS = intArrayOf(8425, 8426, 8427)
    const val FIRE_WAVE = 55
    const val CAVERN_DOOR = 25341
    const val ORB_ROOM_DOOR = 40208
    const val STEPS_UP = 25337
    const val STEPS_DOWN = 39468
    const val COLD_ANVIL = 39458
    const val LIT_ANVIL = 40200

    val ORB_ROOM: Location = Location.create(1823, 5273, 0)
    val CAVERN_SIDE: Location = Location.create(1759, 5342, 1)
    val COLD_FORGE: Location = Location.create(1694, 5296, 1)
    val LIT_FORGE: Location = Location.create(1744, 5321, 1)
    val STEPS_FOOT: Location = Location.create(1746, 5323, 0)

    /** Bit i is set once dragon head i has been lit by this account; all three light the forge for good. */
    const val HEADS_ATTR = "/save:dragonforge:heads"

    @JvmStatic fun lit(player: Player): Boolean = player.getAttribute(HEADS_ATTR, 0) == 7

    /** Fuses the three pieces with a hammer. False, with the reason sent, when something is missing. */
    @JvmStatic fun fuse(player: Player): Boolean {
        if (!hasLevelDyn(player, Skills.SMITHING, SMITHING)) {
            sendMessage(player, "You need a Smithing level of $SMITHING to work dragon metal.")
            return false
        }
        if (PIECES.any { !inInventory(player, it) }) {
            sendMessage(player, "You need a ruined dragon armour lump, slice and shard to make a platebody.")
            return false
        }
        if (!inInventory(player, HAMMER)) {
            sendMessage(player, "Only a blast fusion hammer can work metal this hot.")
            return false
        }
        if (!player.inventory.remove(Item(LUMP), Item(SLICE), Item(SHARD), Item(HAMMER))) return false
        player.inventory.add(Item(PLATEBODY))
        animate(player, Animation(898))
        rewardXP(player, Skills.SMITHING, XP)
        sendItemDialogue(player, PLATEBODY, "You fuse the three pieces into a dragon platebody. The blast fusion hammer shatters with the last blow.")
        return true
    }

    /** Sells one hammer. False when the player can't pay or carry it. */
    @JvmStatic fun buyHammer(player: Player): Boolean {
        if (!inInventory(player, 995, HAMMER_PRICE) || player.inventory.freeSlots() < 1) return false
        if (!removeItem(player, Item(995, HAMMER_PRICE))) return false
        player.inventory.add(Item(HAMMER))
        return true
    }

    @JvmStatic fun isHead(node: Node?) = node is NPC && node.id in HEADS
}

class DragonForgeListeners : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.NPC, intArrayOf(DragonForge.KEY_LOOP, DragonForge.KEY_TEETH), DragonForge.MITHRIL_DRAGON) { player, _, _ ->
            if (!inInventory(player, DragonForge.KEY_LOOP) || !inInventory(player, DragonForge.KEY_TEETH)) {
                sendMessage(player, "You need both halves of the key.")
                return@onUseWith true
            }
            if (player.inventory.remove(Item(DragonForge.KEY_LOOP), Item(DragonForge.KEY_TEETH))) {
                player.inventory.add(Item(DragonForge.DRAGONKIN_KEY))
                sendItemDialogue(player, DragonForge.DRAGONKIN_KEY, "The dragon's breath fuses the two halves into a single key.")
            }
            return@onUseWith true
        }
        on(DragonForge.CAVERN_DOOR, IntType.SCENERY, "open") { player, _ ->
            if (!inInventory(player, DragonForge.DRAGONKIN_KEY)) sendMessage(player, "The door is locked. Its keyhole is shaped like nothing you have seen.")
            else { sendMessage(player, "The dragonkin key turns and the door swings open."); teleport(player, DragonForge.ORB_ROOM) }
            return@on true
        }
        on(DragonForge.ORB_ROOM_DOOR, IntType.SCENERY, "open") { player, _ -> teleport(player, DragonForge.CAVERN_SIDE); true }
        on(DragonForge.STEPS_UP, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, if (DragonForge.lit(player)) DragonForge.LIT_FORGE else DragonForge.COLD_FORGE); true
        }
        on(DragonForge.STEPS_DOWN, IntType.SCENERY, "climb-down") { player, _ -> teleport(player, DragonForge.STEPS_FOOT); true }
        onUseWith(IntType.SCENERY, DragonForge.PIECES + DragonForge.HAMMER, DragonForge.LIT_ANVIL) { player, _, _ -> DragonForge.fuse(player); true }
        onUseWith(IntType.SCENERY, DragonForge.PIECES + DragonForge.HAMMER, DragonForge.COLD_ANVIL) { player, _, _ ->
            sendMessage(player, "The forge is cold. No lava has run here for an age.")
            true
        }
    }
}

/** Fire Wave on the three dragon heads behind the mithril door (PacketProcessor skips the combat cast for them). */
class DragonForgeSpells : SpellListener("modern") {
    override fun defineListeners() {
        onCast(DragonForge.FIRE_WAVE, NPC, *DragonForge.HEADS) { player, node ->
            val head = node as NPC
            val bit = 1 shl DragonForge.HEADS.indexOf(head.id)
            val heads = player.getAttribute(DragonForge.HEADS_ATTR, 0)
            if (heads and bit != 0) { sendMessage(player, "Fire already burns in this head's mouth."); return@onCast }
            if (player.getAttribute("magic:delay", -1) > GameWorld.ticks) return@onCast
            val spell = SpellBookManager.SpellBook.MODERN.getSpell(DragonForge.FIRE_WAVE) as? CombatSpell ?: return@onCast
            requires(player, spell.level, spell.castRunes)
            removeRunes(player)
            player.faceLocation(head.location)
            spell.visualize(player, head)
            spell.visualizeImpact(player, head, BattleState(player, head).apply { estimatedHit = 0 })
            addXP(player, spell.experience)
            player.setAttribute("magic:delay", GameWorld.ticks + 5)
            player.setAttribute(DragonForge.HEADS_ATTR, heads or bit)
            if (DragonForge.lit(player)) sendMessage(player, "Fire leaps from the third head to the orb. Far below, lava begins to flow: the forge is lit.")
            else sendMessage(player, "Fire catches in the dragon head's mouth.")
        }
    }
}
