package content.quest.spiritofsummer

import content.quest.spiritofsummer.SpiritOfSummer.Companion.DOLL
import content.quest.spiritofsummer.SpiritOfSummer.Companion.FREED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.TRAPPED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.VB_BARREL
import content.quest.spiritofsummer.SpiritOfSummer.Companion.VB_LOG
import content.quest.spiritofsummer.SpiritOfSummer.Companion.VB_TRAPDOOR
import content.quest.spiritofsummer.SpiritOfSummer.Companion.VB_WARDROBE
import content.quest.spiritofsummer.SpiritOfSummer.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Spirit of Summer's people, things and places: the spirit at the real farm and in the real village, the realm's
 * girl, her father and Summer, the elders, the barrel, the hollow log, the wardrobe, the crates, the trapdoors and the
 * altar, and Jennica's ring. Nothing here was registered before (checked against dump.json's listeners and every
 * quest branch); the realm's own things that will not move are its zone's ([SpiritRealm.RealmZone]).
 */
class SpiritOfSummerListeners : InteractionListener {
    companion object {
        val GIRLS = intArrayOf(NPCs.SPIRIT_7963, NPCs.SPIRIT_7976, NPCs.SPIRIT_7977, NPCs.SPIRIT_7978, NPCs.SPIRIT_7979, NPCs.SPIRIT_7980,
            NPCs.SPIRIT_7981, NPCs.SPIRIT_7982, NPCs.SPIRIT_7983, NPCs.SPIRIT_7984, NPCs.SPIRIT_7985, NPCs.SUMMER_BONDE_7986)
        private val VILLAGE_GIRL = intArrayOf(NPCs.SPIRIT_7982, NPCs.SPIRIT_7983, NPCs.SPIRIT_7984, NPCs.SPIRIT_7985)
        private val SPIRITS = intArrayOf(NPCs.SPIRIT_7987, NPCs.SPIRIT_7988, NPCs.SPIRIT_7990, NPCs.SPIRIT_7992)
        private val ELDERS = intArrayOf(NPCs.ERIK_BONDE_7989, NPCs.JALLEK_LENKIN_7991, NPCs.MERANEK_THANATOS_7993)
        private val REAL_BARREL = intArrayOf(37827, 37825, 37826)
        private val REALM_BARREL = 37828
        private val REAL_WARDROBE = intArrayOf(37838, 37835, 37836)
        private val REALM_WARDROBE = intArrayOf(37839, 37834, 37837)
        private const val REAL_LOG = 37832
        private val REAL_LOG_AT = Location.create(2967, 3698, 0)
        private val REALM_LOG_AT = Location.create(2647, 4398, 0)
        private val VILLAGE_CRATES = intArrayOf(37809, 37810, 37811)
        private const val VILLAGE_SACK = 37812
        private val TRAPDOORS = intArrayOf(37747, 37748, 37745, 37746)
        private const val CAVE_LADDER = 37900
        private val ALTARS = (37901..37913).toList().toIntArray()

        /** The crate in the north-east building holds the limpwurt seed; the south-east building's, the nails. */
        private val SEED_CRATE = Location.create(2998, 3706, 0)
        private val NAIL_CRATES = listOf(Location.create(2985, 3683, 0), Location.create(2985, 3684, 0), Location.create(2990, 3683, 0), Location.create(2993, 3686, 0))

        /** The hollow log by the statue, picked (FieldPickingPlugin hands 37830 here with one `// academy:` line). */
        @JvmStatic
        fun pickLog(player: Player, log: Scenery): Boolean {
            if (log.location == REALM_LOG_AT || SpiritRealm.inRealm(player)) {
                sendMessage(player, "You find yourself unable to interact with the log.")
                return true
            }
            if (log.location != REAL_LOG_AT || stage(player) !in FREED until DOLL) return false
            if (freeSlots(player) < 3) {
                sendMessage(player, "You don't have enough inventory space to pick up the mushrooms.")
                return true
            }
            animate(player, 2282)
            addItem(player, Items.BUTTON_MUSHROOM_13563, 3)
            sendMessage(player, "You pick the button mushrooms from the log.")
            setVarbit(player, VB_LOG, 1, true)
            return true
        }

        private fun near(player: Player, l: Location, d: Int = 24) = player.location.z == l.z && player.location.withinDistance(l, d)
    }

    override fun defineListeners() {
        SpiritRealm.configure()

        // ---- the spirits
        on(NPCs.SPIRIT_7981, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            when {
                SpiritFarm.inside(player) -> DialogueLabeller.open(player, FreedGirlDialogue(), npc)
                SpiritRealm.VILLAGE.insideBorder(npc) -> DialogueLabeller.open(player, VillageGirlDialogue(), npc)
                near(player, SpiritRealm.REAL_VILLAGE_SPIRIT) -> DialogueLabeller.open(player, RealVillageGirlDialogue(), npc)
                stage(player) >= SpiritOfSummer.COMPLETE && SpiritRealm.afterQuestTalk.any { it(player, npc) } -> {}
                else -> DialogueLabeller.open(player, FarmSpiritDialogue(), npc)
            }
            return@on true
        }
        on(VILLAGE_GIRL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, VillageGirlDialogue(), node as NPC)
            return@on true
        }
        on(SpiritFarm.RINGS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RingedGirlDialogue(), node as NPC)
            return@on true
        }
        on(SPIRITS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ManDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.SUMMER_BONDE_7986, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (!SpiritFarm.inside(player)) return@on SpiritRealm.afterQuestTalk.any { it(player, npc) }
            DialogueLabeller.open(player, SummerDialogue(), npc)
            return@on true
        }
        on(ELDERS, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (SpiritFarm.inside(player) && stage(player) == TRAPPED) DialogueLabeller.open(player, EndingDialogue(npc.id), npc)
            else return@on SpiritRealm.afterQuestTalk.any { it(player, npc) }
            return@on true
        }

        // ---- the wishes, granted in the real world
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, *REAL_BARREL) { player, used, _ ->
            if (SpiritRealm.inRealm(player)) return@onUseWith run { sendMessage(player, "You find yourself unable to interact with the barrel."); true }
            if (getVarbit(player, VB_BARREL) == 1) return@onUseWith run { sendMessage(player, "The barrel is empty."); true }
            if (!removeItem(player, used.asItem())) return@onUseWith true
            addItem(player, Items.BUCKET_OF_WATER_1929)
            animate(player, 832)
            sendMessage(player, "You fill the bucket with water from the barrel.")
            setVarbit(player, VB_BARREL, 1, true)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.BUCKET_OF_WATER_1929, *REAL_BARREL) { player, used, _ ->
            if (SpiritRealm.inRealm(player)) return@onUseWith run { sendMessage(player, "You find yourself unable to interact with the barrel."); true }
            if (getVarbit(player, VB_BARREL) == 0) return@onUseWith run { sendMessage(player, "The barrel is already full."); true }
            if (!removeItem(player, used.asItem())) return@onUseWith true
            addItem(player, Items.BUCKET_1925)
            animate(player, 832)
            sendMessage(player, "You empty the bucket into the water barrel.")
            setVarbit(player, VB_BARREL, 0, true)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.BUCKET_1925, Items.BUCKET_OF_WATER_1929), REALM_BARREL) { player, _, _ ->
            sendMessage(player, "You find yourself unable to interact with the barrel.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.PLANK_960, Items.STEEL_NAILS_1539), *REAL_WARDROBE) { player, _, _ ->
            if (getVarbit(player, VB_WARDROBE) == 1) return@onUseWith run { sendMessage(player, "The old wardrobe has already been repaired."); true }
            if (!inInventory(player, Items.HAMMER_2347) || amountInInventory(player, Items.PLANK_960) < 2 || amountInInventory(player, Items.STEEL_NAILS_1539) < 4) {
                sendMessage(player, "You need a hammer, two regular planks, and four steel nails to repair the old wardrobe.")
                return@onUseWith true
            }
            if (!hasLevelStat(player, Skills.CONSTRUCTION, 40)) {
                sendMessage(player, "You need a Construction level of 40 to repair the old wardrobe.")
                return@onUseWith true
            }
            if (!removeItemsIfPlayerHasEnough(player, Item(Items.PLANK_960, 2), Item(Items.STEEL_NAILS_1539, 4))) return@onUseWith true
            animate(player, 898)
            lock(player, 3)
            sendMessage(player, "You repair the old wardrobe.")
            setVarbit(player, VB_WARDROBE, 1, true)
            return@onUseWith true
        }
        on(REALM_WARDROBE, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "The old wardrobe is sealed shut and you can't get it open.")
            return@on true
        }
        on(REAL_LOG, IntType.SCENERY, "pick") { player, node ->
            if (pickLog(player, node as Scenery)) return@on true
            sendMessage(player, "You find nothing on the log.")
            return@on true
        }
        on(Items.BUTTON_MUSHROOM_13563, IntType.ITEM, "eat") { player, node ->
            if (!removeItem(player, node.asItem())) return@on true
            animate(player, 829)
            sendMessage(player, "You eat the button mushroom.")
            return@on true
        }
        on(VILLAGE_CRATES, IntType.SCENERY, "search") { player, node ->
            val at = node.location
            val s = stage(player)
            when {
                at == SEED_CRATE && SpiritOfSummer.patchOpen(player) && !inInventory(player, Items.LIMPWURT_SEED_5100) && s < SpiritOfSummer.COMPLETE -> {
                    addItemOrDrop(player, Items.LIMPWURT_SEED_5100)
                    sendMessage(player, "You find a limpwurt seed in the crate.")
                }
                at in NAIL_CRATES && s in FREED until SpiritOfSummer.COMPLETE && amountInInventory(player, Items.STEEL_NAILS_1539) < 4 -> {
                    addItemOrDrop(player, Items.STEEL_NAILS_1539, 4 - amountInInventory(player, Items.STEEL_NAILS_1539))
                    sendMessage(player, "You find some steel nails in the crate.")
                }
                else -> sendMessage(player, "You search the crate but find nothing.")
            }
            return@on true
        }
        on(VILLAGE_SACK, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the sack but find nothing.")
            return@on true
        }

        // ---- the farm's trapdoor, the cave and its altar
        on(TRAPDOORS, IntType.SCENERY, "open", "climb-down") { player, _ ->
            if (SpiritFarm.inside(player) && getVarbit(player, VB_TRAPDOOR) == 0) {
                sendMessage(player, "You can't get the hatch open. It doesn't appear to be locked, but it simply refuses to budge.")
                return@on true
            }
            SpiritFarm.climbDown(player)
            return@on true
        }
        on(TRAPDOORS, IntType.SCENERY, "close") { player, _ ->
            sendMessage(player, "You can't get the hatch closed.")
            return@on true
        }
        on(CAVE_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            SpiritFarm.climbUp(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.BONES_526, Items.SKULL_964), *ALTARS) { player, used, _ ->
            SpiritFarm.useOnAltar(player, used.asItem())
        }

        // ---- Jennica's ring
        on(Items.JENNICAS_RING_13566, IntType.ITEM, "operate") { player, _ ->
            SpiritRealm.operateRing(player)
            return@on true
        }
    }
}
