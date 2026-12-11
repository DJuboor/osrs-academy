package content.quest.enakhraslament

import content.skill.magic.SpellListener
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS_2
import content.quest.enakhraslament.EnakhrasLament.Companion.AKTHANAKOS_WRAP
import content.quest.enakhraslament.EnakhrasLament.Companion.BIG_BONEGUARD
import content.quest.enakhraslament.EnakhrasLament.Companion.BONEGUARD
import content.quest.enakhraslament.EnakhrasLament.Companion.BONEGUARD_WRAP
import content.quest.enakhraslament.EnakhrasLament.Companion.CAMULET
import content.quest.enakhraslament.EnakhrasLament.Companion.COMPLETE
import content.quest.enakhraslament.EnakhrasLament.Companion.CRUMBLED
import content.quest.enakhraslament.EnakhrasLament.Companion.CRUST_OF_ICE
import content.quest.enakhraslament.EnakhrasLament.Companion.ENAKHRA
import content.quest.enakhraslament.EnakhrasLament.Companion.ENAKHRA_WRAP
import content.quest.enakhraslament.EnakhrasLament.Companion.FURNACE_GRATE
import content.quest.enakhraslament.EnakhrasLament.Companion.GRATE_WRAP
import content.quest.enakhraslament.EnakhrasLament.Companion.HEADS
import content.quest.enakhraslament.EnakhrasLament.Companion.HELPING
import content.quest.enakhraslament.EnakhrasLament.Companion.ICE_WRAP
import content.quest.enakhraslament.EnakhrasLament.Companion.IN_TEMPLE
import content.quest.enakhraslament.EnakhrasLament.Companion.KNIGHT
import content.quest.enakhraslament.EnakhrasLament.Companion.LAZIMS
import content.quest.enakhraslament.EnakhrasLament.Companion.PENTYN
import content.quest.enakhraslament.EnakhrasLament.Companion.PILE_OF_BONES
import content.quest.enakhraslament.EnakhrasLament.Companion.SANDSTONE
import content.quest.enakhraslament.EnakhrasLament.Companion.STARTED
import content.quest.enakhraslament.EnakhrasLament.Companion.TOP_FLOOR
import content.quest.enakhraslament.EnakhrasLament.Companion.isOn
import content.quest.enakhraslament.EnakhrasLament.Companion.set
import content.quest.enakhraslament.EnakhrasLament.Companion.stage as questStage
import content.quest.enakhraslament.EnakhrasLament.Companion.vb
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

class EnakhraListeners : InteractionListener {

    companion object {
        const val STATUE = 10952
        val STATUE_IDS = intArrayOf(STATUE) + (10954..10961).toList().toIntArray()
        val FALLEN_STATUE = intArrayOf(10970) + (10971..10986).toList().toIntArray()
        val PEDESTAL = intArrayOf(10987) + (10988..11004).toList().toIntArray()
        val BRAZIERS = intArrayOf(11011, 11012, 11013, 11014, 11015, 11016) + (11017..11025).toList().toIntArray()
        val WALLS = intArrayOf(11026, 11027) + (11028..11039).toList().toIntArray()
        const val SAND_PILE = 10950
        const val LADDER_UP = 11041
        const val LADDER_DOWN = 11042
        const val STONE_LADDER_UP = 11043
        const val STONE_LADDER_DOWN = 11044
        val BOULDERS = intArrayOf(11045, 11046, 11047, 11048, 11050)
        const val BARRIER = 11005
        const val RUBBLE = 11040
        val PICKAXES = intArrayOf(Items.BRONZE_PICKAXE_1265, Items.IRON_PICKAXE_1267, Items.STEEL_PICKAXE_1269, Items.MITHRIL_PICKAXE_1273, Items.ADAMANT_PICKAXE_1271, Items.RUNE_PICKAXE_1275)

        /** The four secret entrances on the surface (N, E, S, W): each boulder's tile, where Climb-down lands, and the sand pile below. */
        val SURFACE = arrayOf(Location.create(3148, 2937, 0), Location.create(3194, 2925, 0), Location.create(3189, 2888, 0), Location.create(3146, 2908, 0))
        val SURFACE_LANDING = arrayOf(Location.create(3148, 2938, 0), Location.create(3194, 2926, 0), Location.create(3189, 2889, 0), Location.create(3146, 2909, 0))
        val PILES = arrayOf(Location.create(3087, 9333, 1), Location.create(3124, 9329, 1), Location.create(3120, 9289, 1), Location.create(3081, 9306, 1))
        val PILE_LANDING = arrayOf(Location.create(3086, 9333, 1), Location.create(3124, 9328, 1), Location.create(3120, 9288, 1), Location.create(3080, 9306, 1))

        /** Ladder tile to landing tile, both directions (the OSRS crossings in data/academy/transports.json). */
        val LADDERS: Map<Location, Location> = mapOf(
            Location.create(3127, 9329, 0) to Location.create(3127, 9330, 1), Location.create(3127, 9329, 1) to Location.create(3127, 9330, 0),
            Location.create(3121, 9286, 0) to Location.create(3122, 9286, 1), Location.create(3121, 9286, 1) to Location.create(3122, 9286, 0),
            Location.create(3087, 9336, 0) to Location.create(3088, 9336, 1), Location.create(3087, 9336, 1) to Location.create(3088, 9336, 0),
            Location.create(3079, 9306, 0) to Location.create(3079, 9307, 1), Location.create(3079, 9306, 1) to Location.create(3079, 9307, 0),
            Location.create(3104, 9309, 0) to Location.create(3104, 9310, 1), Location.create(3104, 9309, 1) to Location.create(3104, 9310, 0),
            Location.create(3104, 9332, 1) to Location.create(3105, 9332, 2), Location.create(3104, 9332, 2) to Location.create(3105, 9332, 1),
        )

        /** Limb doors: north (right arm), north-west (left leg), south-west (left arm), south-east (right leg). */
        val LIMB_DOORS = intArrayOf(11066, 11068, 11064, 11070)
        val DOOR_LIMBS = intArrayOf(Items.STONE_RIGHT_ARM_6998, Items.STONE_LEFT_LEG_6999, Items.STONE_LEFT_ARM_6997, Items.STONE_RIGHT_LEG_7000)
        val DOOR_LOCKS = intArrayOf(EnakhrasLament.VB_RIGHT_ARM_LOCK, EnakhrasLament.VB_LEFT_LEG_LOCK, EnakhrasLament.VB_LEFT_ARM_LOCK, EnakhrasLament.VB_RIGHT_LEG_LOCK)
        val DOOR_LIMB_NAMES = arrayOf("arm", "leg", "arm", "leg")
        /** Sigil doors of the centre room: south (Z), west (M), north (R), east (K), and the pedestal each sigil sits on. */
        val SIGIL_DOORS = intArrayOf(11051, 11053, 11055, 11057)
        val SIGILS = intArrayOf(Items.Z_SIGIL_6993, Items.M_SIGIL_6994, Items.R_SIGIL_6995, Items.K_SIGIL_6996)
        val SIGIL_LOCKS = intArrayOf(EnakhrasLament.VB_Z_DOOR, EnakhrasLament.VB_M_DOOR, EnakhrasLament.VB_R_DOOR, EnakhrasLament.VB_K_DOOR)
        val SIGIL_PEDESTALS = intArrayOf(11060, 11061, 11062, 11063)
        val PEDESTAL_SIGIL = intArrayOf(Items.Z_SIGIL_6993, Items.M_SIGIL_6994, Items.R_SIGIL_6995, Items.K_SIGIL_6996)

        /** Braziers by tile: SW logs, S oak, SE willow, NW maple, N lit candle, NE coal (the answer the room asks for). */
        val BRAZIER_TILES = arrayOf(Location.create(3114, 9306, 1), Location.create(3116, 9306, 1), Location.create(3118, 9306, 1),
            Location.create(3114, 9309, 1), Location.create(3116, 9309, 1), Location.create(3118, 9309, 1))
        val BRAZIER_FUEL = intArrayOf(Items.LOGS_1511, Items.OAK_LOGS_1521, Items.WILLOW_LOGS_1519, Items.MAPLE_LOGS_1517, Items.LIT_CANDLE_33, Items.COAL_453)
        val BRAZIER_LEVEL = intArrayOf(1, 15, 30, 45, 1, 1)
        val BRAZIER_SEEN = arrayOf("a normal log fire", "an oak fire", "a willow log fire", "a maple log fire", "a candle", "a coal fire")
        val BRAZIER_LIT = arrayOf("You place the logs in the brazier, and carefully light them.", "You place the oak logs in the brazier, and carefully light them.",
            "You place the willow logs in the brazier, and carefully light them.", "You place the maple logs in the brazier, and carefully light them.",
            "You place the lit candle carefully in the brazier.", "You place the coal in the brazier, and carefully light it.")

        private fun nearest(l: Location, of: Array<Location>) = of.indices.minByOrNull { of[it].getDistance(l) }!!

        /** A Boneguard swings at the player: the big one only lands on a player without Protect from Melee. */
        fun boneguardStrike(npc: NPC, player: Player, big: Boolean) {
            face(npc, player, 2)
            npc.animate(npc.properties.attackAnimation)
            val hit = if (big && player.prayer.get(PrayerType.PROTECT_FROM_MELEE)) 0 else RandomFunction.random(if (big) 4 else 1, if (big) 12 else 6)
            impact(player, hit)
            if (big && hit > 0) sendChat(npc, "Someone so easy to hit isn't worth my time!")
        }

        /** The wall shields Akthanakos: the Boneguard becomes Akthanakos. */
        fun freeAkthanakos(player: Player, npc: NPC) {
            set(player, EnakhrasLament.VB_AKTHANAKOS_FORM, 1)
        }

        fun talkLazim(player: Player, npc: NPC) {
            val where = vb(player, EnakhrasLament.VB_LAZIM_WHERE)
            DialogueLabeller.open(player, if (questStage(player) <= STARTED && where == 0) LazimStatueDialogue() else LazimTempleDialogue(), npc)
        }
    }

    override fun defineListeners() {
        // ---- people ----
        on(LAZIMS, IntType.NPC, "talk-to") { player, node -> talkLazim(player, node as NPC); true }
        onUseWith(IntType.NPC, SANDSTONE + HEADS + intArrayOf(Items.SANDSTONE_32KG_6986, Items.SANDSTONE_20KG_6985), *LAZIMS) { player, _, with ->
            if (questStage(player) == STARTED) DialogueLabeller.open(player, LazimStatueDialogue(), with as NPC) else sendMessage(player, "Nothing interesting happens.")
            true
        }
        on(PENTYN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, PentynDialogue(), node as NPC); true }
        onUseAnyWith(IntType.NPC, PENTYN) { player, used, with ->
            if (questStage(player) < EnakhrasLament.PUZZLES || isOn(player, EnakhrasLament.VB_BLOOD)) { sendMessage(player, "Nothing interesting happens."); return@onUseAnyWith true }
            DialogueLabeller.open(player, PentynDialogue(used.id), with as NPC)
            true
        }
        on(intArrayOf(BONEGUARD_WRAP, BONEGUARD), IntType.NPC, "talk-to") { player, node ->
            if (questStage(player) >= CRUMBLED) return@on true
            DialogueLabeller.open(player, BoneguardDialogue(), node as NPC)
            true
        }
        on(intArrayOf(BONEGUARD_WRAP, PILE_OF_BONES), IntType.NPC, "climb-over") { player, _ ->
            if (questStage(player) < CRUMBLED) return@on true
            val dest = if (player.location.y >= 9307) Location.create(3104, 9306, 2) else Location.create(3104, 9308, 2)
            lock(player, 2)
            animate(player, 839)
            runTask(player, 1) { teleport(player, dest) }
            true
        }
        on(intArrayOf(AKTHANAKOS_WRAP, BIG_BONEGUARD, AKTHANAKOS, AKTHANAKOS_2), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, AkthanakosDialogue(), node as NPC); true
        }
        on(intArrayOf(ENAKHRA_WRAP, ENAKHRA), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, EnakhraDialogue(), node as NPC); true }
        on(intArrayOf(ICE_WRAP, CRUST_OF_ICE), IntType.NPC, "melt") { player, _ ->
            sendMessage(player, "The ice is far too hard to chip away. Perhaps magic could melt it."); true
        }
        on(intArrayOf(GRATE_WRAP, FURNACE_GRATE), IntType.NPC, "clear") { player, _ ->
            sendMessage(player, "Something is blocking the furnace deep inside. A strong wind might clear it."); true
        }

        // ---- the statue at the quarry ----
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.SANDSTONE_32KG_6986) { player, _, with ->
            if (replaceSlot(player, (with as core.game.node.item.Item).slot, core.game.node.item.Item(Items.SANDSTONE_BASE_6988)) != null) {
                animate(player, 1309)
                sendMessage(player, "You chisel away at the block of sandstone, and form the statue's base and legs.")
            }
            true
        }
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.SANDSTONE_20KG_6985) { player, _, with ->
            if (replaceSlot(player, (with as core.game.node.item.Item).slot, core.game.node.item.Item(Items.SANDSTONE_BODY_6987)) != null) {
                animate(player, 1309)
                sendMessage(player, "You chisel away at the block of sandstone, and form the statue's body.")
            }
            true
        }
        // Lazim: "If your blocks are too big, break them with a chisel or a pick."
        onUseWith(IntType.ITEM, intArrayOf(Items.CHISEL_1755) + PICKAXES, Items.SANDSTONE_10KG_6977, Items.SANDSTONE_5KG_6975, Items.SANDSTONE_2KG_6973) { player, _, with ->
            val parts = when (with.id) {
                Items.SANDSTONE_10KG_6977 -> intArrayOf(Items.SANDSTONE_5KG_6975, Items.SANDSTONE_5KG_6975)
                Items.SANDSTONE_5KG_6975 -> intArrayOf(Items.SANDSTONE_2KG_6973, Items.SANDSTONE_2KG_6973, Items.SANDSTONE_1KG_6971)
                else -> intArrayOf(Items.SANDSTONE_1KG_6971, Items.SANDSTONE_1KG_6971)
            }
            if (freeSlots(player) < parts.size - 1) { sendMessage(player, "You don't have enough room to split the block."); return@onUseWith true }
            if (!removeItem(player, with.id)) return@onUseWith true
            parts.forEach { addItemOrDrop(player, it) }
            animate(player, 1309)
            sendMessage(player, "You split the block of sandstone into smaller pieces.")
            true
        }
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.GRANITE_5KG_6983) { player, _, _ ->
            when {
                questStage(player) >= IN_TEMPLE && inInventory(player, Items.CAMEL_MOULD_P_7001) -> {
                    if (removeItem(player, Items.GRANITE_5KG_6983)) {
                        animate(player, 1309)
                        addItemOrDrop(player, Items.STONE_HEAD_7002)
                        sendMessage(player, "You carefully chisel the granite block to match the mould you made.")
                    }
                }
                questStage(player) == STARTED && isOn(player, EnakhrasLament.VB_HEAD_BLURB) -> openDialogue(player, HeadCarvingDialogue())
                else -> splitGranite(player, Items.GRANITE_5KG_6983, intArrayOf(Items.GRANITE_2KG_6981, Items.GRANITE_2KG_6981, Items.GRANITE_500G_6979, Items.GRANITE_500G_6979))
            }
            true
        }
        // Granite splits too (the toolbelt's Split): 2 kg into four 500 g pieces.
        onUseWith(IntType.ITEM, Items.CHISEL_1755, Items.GRANITE_2KG_6981) { player, _, _ ->
            splitGranite(player, Items.GRANITE_2KG_6981, IntArray(4) { Items.GRANITE_500G_6979 }); true
        }
        onUseWith(IntType.SCENERY, Items.SANDSTONE_BASE_6988, *STATUE_IDS) { player, used, _ ->
            if (questStage(player) != STARTED || vb(player, EnakhrasLament.VB_STATUE) != 0) return@onUseWith false
            if (removeItem(player, used.id)) { set(player, EnakhrasLament.VB_STATUE, 1); sendMessage(player, "You place the base on the flat ground.") }
            true
        }
        onUseWith(IntType.SCENERY, Items.SANDSTONE_BODY_6987, *STATUE_IDS) { player, used, _ ->
            if (questStage(player) != STARTED || vb(player, EnakhrasLament.VB_STATUE) != 1) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.id)) { set(player, EnakhrasLament.VB_STATUE, 2); sendMessage(player, "You place the body on the statue's base.") }
            true
        }
        onUseWith(IntType.SCENERY, Items.CHISEL_1755, *STATUE_IDS) { player, _, _ ->
            if (questStage(player) != STARTED || vb(player, EnakhrasLament.VB_STATUE) != 2) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            animate(player, 1309)
            set(player, EnakhrasLament.VB_STATUE, 3)
            sendMessage(player, "You chisel the statue's body and base together.")
            true
        }
        onUseWith(IntType.SCENERY, HEADS, *STATUE_IDS) { player, used, _ ->
            if (questStage(player) != STARTED || vb(player, EnakhrasLament.VB_STATUE) != 3 || !isOn(player, EnakhrasLament.VB_HEAD_BLURB)) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            val lazim = findLocalNPC(player, EnakhrasLament.LAZIM_QUARRY)
            if (getAttribute(player, EnakhrasLament.ATTR_HEAD_OK, false) && used.id == EnakhrasLament.chosenHead(player)) StatueFallCutscene(player).start()
            else if (lazim != null) DialogueLabeller.open(player, LazimStatueDialogue(fromStatue = true), lazim)
            true
        }

        // ---- getting in and out of the temple ----
        on(BOULDERS, IntType.SCENERY, "climb-down") { player, node ->
            val i = nearest(node.location, SURFACE)
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, PILE_LANDING[i])
            player.musicPlayer.unlock(EnakhrasLament.LAMENT_MUSIC)
            true
        }
        on(SAND_PILE, IntType.SCENERY, "climb") { player, node ->
            val i = nearest(node.location, PILES)
            EnakhrasLament.VB_BOULDERS.forEach { set(player, it, 1) }
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, SURFACE_LANDING[i])
            true
        }
        on(LADDER_UP, IntType.SCENERY, "climb-up") { player, node -> ladder(player, node, true); true }
        on(LADDER_DOWN, IntType.SCENERY, "climb-down") { player, node -> ladder(player, node, false); true }
        on(STONE_LADDER_UP, IntType.SCENERY, "climb-up") { player, node ->
            val l = node.location
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, Location.create(l.x, if (l.y >= 9300) 9301 else 9284, 2))
            true
        }
        on(STONE_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, node ->
            val l = node.location
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, Location.create(l.x, if (l.y >= 9300) 9299 else 9286, 1))
            true
        }

        // ---- bottom floor: limbs, sigils ----
        onUseWith(IntType.SCENERY, intArrayOf(Items.CHISEL_1755) + PICKAXES, *FALLEN_STATUE) { player, _, _ -> takeLimb(player); true }
        on(SIGIL_PEDESTALS, IntType.SCENERY, "take-sigil") { player, node ->
            val i = SIGIL_PEDESTALS.indexOf(node.id)
            val sigil = PEDESTAL_SIGIL[i]
            val lock = SIGIL_LOCKS[SIGILS.indexOf(sigil)]
            when {
                questStage(player) < IN_TEMPLE -> sendMessage(player, "Nothing interesting happens.")
                isOn(player, lock) || inInventory(player, sigil) -> sendMessage(player, "There is nothing on the pedestal.")
                freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space.")
                else -> { addItem(player, sigil); sendMessage(player, "You take the metal sigil. It's cold to the touch.") }
            }
            true
        }
        on(LIMB_DOORS, IntType.SCENERY, "open") { player, node -> limbDoor(player, node as Scenery); true }
        onUseWith(IntType.SCENERY, DOOR_LIMBS, *LIMB_DOORS) { player, _, with -> limbDoor(player, with as Scenery); true }
        on(SIGIL_DOORS, IntType.SCENERY, "open") { player, node -> sigilDoor(player, node as Scenery); true }
        onUseWith(IntType.SCENERY, SIGILS, *SIGIL_DOORS) { player, _, with -> sigilDoor(player, with as Scenery); true }

        // ---- middle floor: the pedestal and four rooms ----
        onUseWith(IntType.SCENERY, Items.SOFT_CLAY_1761, *PEDESTAL) { player, used, _ ->
            when {
                questStage(player) < IN_TEMPLE -> sendMessage(player, "Nothing interesting happens.")
                !isOn(player, EnakhrasLament.VB_PEDESTAL_HEAD) -> if (removeItem(player, used.id)) {
                    addItemOrDrop(player, Items.CAMEL_MOULD_P_7001)
                    sendDialogue(player, "You press the soft clay into the hollow, and make a positive mould of it.")
                }
                questStage(player) >= COMPLETE -> if (removeItem(player, used.id)) {
                    addItemOrDrop(player, Items.CAMEL_MASK_7003)
                    sendDialogue(player, "You press the soft clay against the camel head, and make a mask of it.")
                }
                else -> sendMessage(player, "The head already fills the hollow.")
            }
            true
        }
        onUseWith(IntType.SCENERY, HEADS, *PEDESTAL) { player, _, _ ->
            set(player, EnakhrasLament.VB_WRONG_HEAD, 1)
            sendMessage(player, "The head is slightly too small to fit the hollow in the pedestal.")
            true
        }
        onUseWith(IntType.SCENERY, Items.STONE_HEAD_7002, *PEDESTAL) { player, used, _ ->
            if (isOn(player, EnakhrasLament.VB_PEDESTAL_HEAD) || !removeItem(player, used.id)) return@onUseWith true
            set(player, EnakhrasLament.VB_PEDESTAL_HEAD, 1)
            openDialogue(player, PedestalHeadDialogue())
            true
        }
        on(BRAZIERS, IntType.SCENERY, "investigate") { player, node ->
            val i = nearest(node.location, BRAZIER_TILES)
            when {
                isOn(player, EnakhrasLament.VB_BRAZIERS[i]) -> sendMessage(player, "The brazier is burning brightly.")
                getStatLevel(player, Skills.FIREMAKING) < BRAZIER_LEVEL[i] -> sendMessage(player, "You need a Firemaking level of ${BRAZIER_LEVEL[i]} to tell what was burning here.")
                else -> sendMessage(player, "It looks like there was once ${BRAZIER_SEEN[i]} burning here.")
            }
            true
        }
        onUseWith(IntType.SCENERY, BRAZIER_FUEL, *BRAZIERS) { player, used, with ->
            val i = nearest(with.location, BRAZIER_TILES)
            when {
                questStage(player) < EnakhrasLament.PUZZLES || isOn(player, EnakhrasLament.VB_BRAZIERS[i]) || used.id != BRAZIER_FUEL[i] -> sendMessage(player, "Nothing interesting happens.")
                used.id != Items.LIT_CANDLE_33 && !inInventory(player, Items.TINDERBOX_590) -> sendMessage(player, "You need a tinderbox to light it.")
                removeItem(player, used.id) -> {
                    animate(player, 733)
                    set(player, EnakhrasLament.VB_BRAZIERS[i], 1)
                    sendMessage(player, BRAZIER_LIT[i])
                    if (EnakhrasLament.VB_BRAZIERS.all { isOn(player, it) }) {
                        set(player, EnakhrasLament.VB_SHADOW, 1)
                        sendMessage(player, "The room is filled with light.")
                        EnakhrasLament.roomSolved(player)
                    }
                }
            }
            true
        }
        on(BARRIER, IntType.SCENERY, "pass-through") { player, node ->
            if (questStage(player) < TOP_FLOOR) { sendMessage(player, "The barrier won't let you through."); return@on true }
            val dest = Location.create(node.location.x, if (player.location.y <= node.location.y) node.location.y + 1 else node.location.y - 1, 1)
            lock(player, 1)
            runTask(player, 1) { teleport(player, dest) }
            sendMessage(player, "You walk through the barrier easily.")
            true
        }

        // ---- top floor: the wall ----
        on(RUBBLE, IntType.SCENERY, "take-rock") { player, _ ->
            when {
                questStage(player) != HELPING || vb(player, EnakhrasLament.VB_WALL) >= 3 -> sendMessage(player, "You have no reason to take any of the rubble.")
                freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space.")
                else -> { animate(player, 827); addItem(player, Items.SANDSTONE_5KG_6975); sendMessage(player, "You take a block of sandstone from the rubble.") }
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.SANDSTONE_5KG_6975, *WALLS) { player, used, _ ->
            when {
                questStage(player) != HELPING || vb(player, EnakhrasLament.VB_WALL) >= 3 -> sendMessage(player, "Nothing interesting happens.")
                isOn(player, EnakhrasLament.VB_WALL_TRIM) -> sendMessage(player, "You need to trim the stone you added before you add another.")
                removeItem(player, used.id) -> { animate(player, 832); set(player, EnakhrasLament.VB_WALL_TRIM, 1); sendMessage(player, "You add the stone to the wall.") }
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.CHISEL_1755, *WALLS) { player, _, _ ->
            if (questStage(player) != HELPING || !isOn(player, EnakhrasLament.VB_WALL_TRIM)) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            animate(player, 1309)
            set(player, EnakhrasLament.VB_WALL_TRIM, 0)
            set(player, EnakhrasLament.VB_WALL, vb(player, EnakhrasLament.VB_WALL) + 1)
            sendMessage(player, "You trim the stone that was added to the wall.")
            if (vb(player, EnakhrasLament.VB_WALL) >= 3) sendNPCDialogue(player, ENAKHRA, "No! What have you done?", FacialExpression.ANGRY)
            true
        }

        // ---- the Camulet ----
        on(CAMULET, IntType.ITEM, "rub") { player, _ -> rubCamulet(player); true }
        on(CAMULET, IntType.ITEM, "check-charge") { player, _ ->
            val left = EnakhrasLament.camuletCharges(player)
            sendMessage(player, if (left == 0) "Your Camulet has no charges left. Use a bucket of Ugthanki dung on it to recharge it."
                else "Your Camulet has $left teleport charge${if (left == 1) "" else "s"} left.")
            true
        }
        onUseWith(IntType.ITEM, Items.UGTHANKI_DUNG_4601, CAMULET) { player, used, _ ->
            if (vb(player, EnakhrasLament.VB_CAMULET_USED) == 0) { sendMessage(player, "Your Camulet is already fully charged."); return@onUseWith true }
            if (replaceSlot(player, (used as core.game.node.item.Item).slot, core.game.node.item.Item(Items.BUCKET_1925)) != null) {
                set(player, EnakhrasLament.VB_CAMULET_USED, 0)
                sendMessage(player, "You rub the dung on the Camulet. It now has ${EnakhrasLament.CAMULET_CHARGES} charges.")
            }
            true
        }
        on(intArrayOf(80, 2814, 840), IntType.NPC, "talk-to") { player, node ->
            if (!CamuletCamels.talk(player, node as NPC)) {
                sendPlayerDialogue(player, CamuletCamels.insult(), FacialExpression.HALF_GUILTY)
                sendMessage(player, CamuletCamels.response())
            }
            true
        }
    }

    private fun splitGranite(player: Player, block: Int, parts: IntArray) {
        if (freeSlots(player) < parts.size - 1) { sendMessage(player, "You don't have enough room to split the block."); return }
        if (!removeItem(player, block)) return
        parts.forEach { addItemOrDrop(player, it) }
        animate(player, 1309)
        sendMessage(player, "You split the block of granite into smaller pieces.")
    }

    private fun ladder(player: Player, node: Node, up: Boolean) {
        val dest = LADDERS[node.location] ?: node.location.transform(0, 0, if (up) 1 else -1)
        if (up && node.location == Location.create(3104, 9309, 0)) set(player, EnakhrasLament.VB_SEEN_PEDESTAL, 1)
        ClimbActionHandler.climb(player, if (up) ClimbActionHandler.CLIMB_UP else ClimbActionHandler.CLIMB_DOWN, dest)
    }

    private fun takeLimb(player: Player) {
        if (questStage(player) < IN_TEMPLE) { sendMessage(player, "Nothing interesting happens."); return }
        val bits = intArrayOf(EnakhrasLament.VB_LEFT_ARM, EnakhrasLament.VB_RIGHT_ARM, EnakhrasLament.VB_LEFT_LEG, EnakhrasLament.VB_RIGHT_LEG)
        val items = intArrayOf(Items.STONE_LEFT_ARM_6997, Items.STONE_RIGHT_ARM_6998, Items.STONE_LEFT_LEG_6999, Items.STONE_RIGHT_LEG_7000)
        val names = arrayOf("left arm", "right arm", "left leg", "right leg")
        val left = bits.indices.filter { !isOn(player, bits[it]) }
        if (left.isEmpty()) { sendMessage(player, "There's nothing left to take from the statue."); return }
        if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space."); return }
        fun take(p: Player, i: Int) {
            if (isOn(p, bits[i]) || freeSlots(p) < 1) return
            animate(p, 1309)
            set(p, bits[i], 1)
            addItem(p, items[i])
            sendDialogue(p, "You carefully remove the statue's ${names[i]}. It's very heavy.")
        }
        if (left.size == 1) return take(player, left[0]) // a choice box needs two options: one opens nothing
        sendDialogueOptions(player, "Select an Option", *left.map { "Remove the statue's ${names[it]}" }.toTypedArray())
        addDialogueAction(player) { p, button -> left.getOrNull(button - 2)?.let { take(p, it) } }
    }

    private fun limbDoor(player: Player, door: Scenery) {
        val i = LIMB_DOORS.indexOf(door.id)
        if (isOn(player, DOOR_LOCKS[i])) { walkThrough(player, door); return }
        if (questStage(player) < IN_TEMPLE || !inInventory(player, DOOR_LIMBS[i])) {
            sendMessage(player, "The door is locked. Its lock is shaped like a large stone ${DOOR_LIMB_NAMES[i]}.")
            return
        }
        removeItem(player, DOOR_LIMBS[i])
        set(player, DOOR_LOCKS[i], 1)
        openDialogue(player, LimbLockDialogue(i))
    }

    private fun sigilDoor(player: Player, door: Scenery) {
        val i = SIGIL_DOORS.indexOf(door.id)
        if (EnakhrasLament.allSigils(player)) { walkThrough(player, door); return }
        if (isOn(player, SIGIL_LOCKS[i])) { sendMessage(player, "The door won't open until every lock holds its sigil."); return }
        if (!inInventory(player, SIGILS[i])) { sendMessage(player, "The door is locked. Its lock is shaped like a letter of some sort."); return }
        removeItem(player, SIGILS[i])
        set(player, SIGIL_LOCKS[i], 1)
        sendDialogue(player, "You place the sigil in the lock. It fits exactly.")
    }

    private fun walkThrough(player: Player, door: Scenery) {
        DoorActionHandler.handleAutowalkDoorWithLocation(player, door, DoorActionHandler.getEndLocation(player, door))
    }

    private fun rubCamulet(player: Player) {
        if (EnakhrasLament.camuletCharges(player) <= 0) {
            sendMessage(player, "Your Camulet has no charges left. Use a bucket of Ugthanki dung on it to recharge it.")
            return
        }
        if (teleport(player, EnakhrasLament.CAMULET_DEST, TeleportManager.TeleportType.NORMAL)) {
            set(player, EnakhrasLament.VB_CAMULET_USED, vb(player, EnakhrasLament.VB_CAMULET_USED) + 1)
            val left = EnakhrasLament.camuletCharges(player)
            sendMessage(player, if (left == 0) "Your Camulet has run out of charges." else "Your Camulet has $left teleport charge${if (left == 1) "" else "s"} left.")
        }
    }
}

/** Fire on the frozen fountain, wind through the furnace, Crumble Undead on the first Boneguard. */
class EnakhraSpells : SpellListener("modern") {
    companion object {
        val FIRE = intArrayOf(20, 38, 55)   // Fire Bolt, Blast, Wave
        val WIND = intArrayOf(10, 24, 45)   // Wind Bolt, Blast, Wave
        const val CRUMBLE_UNDEAD = 22
    }

    override fun defineListeners() {
        for (id in FIRE) onCast(id, NPC, ICE_WRAP, CRUST_OF_ICE) { player, node ->
            if (isOn(player, EnakhrasLament.VB_ICE) || !cast(player, node as NPC, id)) return@onCast
            set(player, EnakhrasLament.VB_ICE, 1)
            sendMessage(player, "With a hiss of steam, the ice melts away from the fountain.")
            EnakhrasLament.roomSolved(player)
        }
        for (id in WIND) onCast(id, NPC, GRATE_WRAP, FURNACE_GRATE) { player, node ->
            if (isOn(player, EnakhrasLament.VB_SMOKE) || !cast(player, node as NPC, id)) return@onCast
            set(player, EnakhrasLament.VB_SMOKE, 1)
            sendMessage(player, "Wind rushes through the furnace, clearing away what's blocking it.")
            sendMessage(player, "The smoke clears from the room.")
            EnakhrasLament.roomSolved(player)
        }
        onCast(CRUMBLE_UNDEAD, NPC, BONEGUARD_WRAP, BONEGUARD) { player, node ->
            if (questStage(player) != TOP_FLOOR || !cast(player, node as NPC, CRUMBLE_UNDEAD)) return@onCast
            EnakhrasLament.setStage(player, CRUMBLED)
            openDialogue(player, FreedSpiritDialogue())
        }
    }

    private fun cast(player: Player, target: NPC, id: Int): Boolean {
        if (player.getAttribute("magic:delay", -1) > GameWorld.ticks) return false
        val spell = SpellBookManager.SpellBook.MODERN.getSpell(id) as? CombatSpell ?: return false
        requires(player, spell.level, spell.castRunes)
        removeRunes(player)
        player.faceLocation(target.location)
        spell.visualize(player, target)
        spell.visualizeImpact(player, target, BattleState(player, target).apply { estimatedHit = 0 })
        addXP(player, spell.experience)
        player.setAttribute("magic:delay", GameWorld.ticks + 5)
        return true
    }
}

/** Chisel on granite (5kg) while building the statue: which head to carve. */
class HeadCarvingDialogue : DialogueFile() {
    private var pick = 0
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { player(FacialExpression.THINKING, "Hmm. Which head did I decide to use for the statue?"); stage = 1 }
            1 -> { options("The head of Lazim, the sculptor", "The head of the god Zamorak", "The head of the god Icthlarin", "The head of a camel"); stage = 2 }
            2 -> {
                pick = (buttonID - 1).coerceIn(0, 3)
                if (!removeItem(p, Items.GRANITE_5KG_6983)) { end(); return }
                animate(p, 1309)
                addItemOrDrop(p, HEADS[pick])
                removeAttribute(p, EnakhrasLament.ATTR_HEAD_OK)
                if (pick == EnakhrasLament.choice(p)) player(FacialExpression.HAPPY, "There, that looks good.")
                else player(FacialExpression.HALF_GUILTY, "Was it supposed to look like that?")
                stage = 3
            }
            3 -> {
                sendDialogue(p, "You carefully chisel the granite block into the likeness of " +
                    arrayOf("Lazim.", "Zamorak.", "Icthlarin.", "a camel.")[pick])
                stage = 4
            }
            else -> end()
        }
    }
}

/** A limb in its lock: "Ow, my head...", the lock takes it, and a vision of the past plays. */
class LimbLockDialogue(private val door: Int) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { player(FacialExpression.WORRIED, "Ow, my head..."); stage = 1 }
            1 -> { sendDialogue(p, "You place the ${EnakhraListeners.DOOR_LIMB_NAMES[door]} in the lock. It fits exactly."); stage = 2 }
            else -> { end(); FlashbackCutscene(p, door).start() }
        }
    }
}

/** The camel head in the pedestal's hollow, then Enakhra's betrayal. */
class PedestalHeadDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { sendDialogue(p, "You place the stone head into the hollow. It fits exactly."); stage = 1 }
            1 -> { player(FacialExpression.WORRIED, "Ow, not another headache..."); stage = 2 }
            else -> { end(); PedestalCutscene(p).start() }
        }
    }
}

/** The spirit Crumble Undead frees from the first Boneguard. */
class FreedSpiritDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { npc(KNIGHT, "Freed Spirit", FacialExpression.HAPPY, "Thank you, kind ${if (p.isMale) "sir" else "lady"}... now I am free from my imprisonment."); stage = 1 }
            1 -> { npc(KNIGHT, "Freed Spirit", FacialExpression.NEUTRAL, "I no longer need these bones - take them, please, and bury what you can."); stage = 2 }
            2 -> { sendDialogue(p, "The spirit disappears with a soft sigh."); stage = 3 }
            else -> end()
        }
    }
}

/**
 * Camels with the Camulet worn (the 2009 wiki: camels answer insults with "How can you say such cruel things?", Al
 * the Camel speaks of his love for Elly, Cam talks about dung). The camels' own transcripts are not in the archive.
 */
object CamuletCamels {
    private val INSULTS = arrayOf("Mmm... looks like that camel would make a nice kebab.", "I wonder if that camel has fleas...",
        "If I go near that camel, it'll probably bite my hand off.")
    private val RESPONSES = arrayOf("The camel tries to stamp on your foot, but you pull it back quickly.", "The camel turns its head and glares at you.",
        "The camel spits at you, and you jump back hurriedly.")
    fun insult() = INSULTS[RandomFunction.random(INSULTS.size)]
    fun response() = RESPONSES[RandomFunction.random(RESPONSES.size)]

    /** True when the player wears the Camulet and the camel answered; callers keep their own talk otherwise. */
    @JvmStatic fun talk(player: Player, npc: NPC): Boolean {
        if (!inEquipment(player, CAMULET)) return false
        openDialogue(player, CamelSpeakDialogue(npc.id), npc)
        return true
    }
}

class CamelSpeakDialogue(private val camel: Int) : DialogueFile() {
    private val insult = CamuletCamels.insult()
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { player(FacialExpression.HALF_GUILTY, insult); stage = 1 }
            1 -> { npc(camel, FacialExpression.SAD, "How can you say such cruel things?"); stage = if (camel == 2809 || camel == 2812) 2 else 9 }
            2 -> if (camel == 2809) { npc(camel, FacialExpression.SAD, "If only Elly would notice me. I love her so; I have even written poems for her."); stage = 9 }
                 else { options("Talk about dung.", "Goodbye."); stage = 3 }
            3 -> if (buttonID == 1) { player(FacialExpression.HALF_GUILTY, "Could you spare me some dung?"); stage = 4 } else end()
            4 -> {
                if (inInventory(p, Items.BUCKET_1925) && removeItem(p, Items.BUCKET_1925)) {
                    addItemOrDrop(p, Items.UGTHANKI_DUNG_4601)
                    sendDialogue(p, "After a while the camel obliges, and you scoop the dung into your bucket.")
                } else sendDialogue(p, "After a while the camel obliges, but you have no bucket to collect it in.")
                stage = 9
            }
            else -> end()
        }
    }
}
