package content.quest.rumdeal

import content.data.Quests
import content.quest.rumdeal.RumDeal.Companion.BLINDWEED_IN
import content.quest.rumdeal.RumDeal.Companion.DONNIE_DRANK
import content.quest.rumdeal.RumDeal.Companion.FETCH_SLUGS
import content.quest.rumdeal.RumDeal.Companion.FETCH_SPIDER
import content.quest.rumdeal.RumDeal.Companion.FETCH_WATER
import content.quest.rumdeal.RumDeal.Companion.FIGHT_SPIRIT
import content.quest.rumdeal.RumDeal.Companion.GROW_BLINDWEED
import content.quest.rumdeal.RumDeal.Companion.HAVE_WATER
import content.quest.rumdeal.RumDeal.Companion.PICKED
import content.quest.rumdeal.RumDeal.Companion.PLANTED
import content.quest.rumdeal.RumDeal.Companion.PRESSURISED
import content.quest.rumdeal.RumDeal.Companion.SERVE_DONNIE
import content.quest.rumdeal.RumDeal.Companion.SHOWN_BLINDWEED
import content.quest.rumdeal.RumDeal.Companion.SPIDER_IN
import content.quest.rumdeal.RumDeal.Companion.VARBIT_BARREL
import content.quest.rumdeal.RumDeal.Companion.VARBIT_CONTROLS
import content.quest.rumdeal.RumDeal.Companion.VARBIT_PATCH
import content.quest.rumdeal.RumDeal.Companion.WATER_IN
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import core.tools.secondsToTicks
import core.game.interaction.QueueStrength
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Rum Deal's objects, items and the talk-to options of its people: the basement cupboard, the blindweed and trashed
 * patches, 50% Luke's gate, the stagnant lake, the intake hopper, the pressure barrel and lever, the brewing controls,
 * the output tap, the squid fishing spots, the fishbowl and net, and the item-on-NPC lines. Messages are the
 * transcript's. No other listener takes these ids (checked against dump.json's listeners).
 */
class RumDealListeners : InteractionListener {

    companion object {
        // animations (the cache's own names for them: DEAL_* in the OSRS gamevals, same ids in 530)
        const val SMITE_CONTROL = 2810
        const val WRENCH_FLOURISH = 2811
        const val FILL_STAGNANT = 2812
        const val BOWL_FISH = 2813
        const val DEAL_SPOTANIM = 465
        const val DRINK_RUM = 1327
        const val RAKE = 2273
        const val DIBBER = 2291
        const val PICK_HERB = 2282
        const val PULL_LEVER = 2140

        const val CUPBOARD = 10162
        const val CUPBOARD_OPEN = 10163
        const val TRASHED_PATCH = 10103
        /** The blindweed patch (10096) shows 10097-10102 by varbit 1366. */
        val PATCH_STATES = intArrayOf(10097, 10098, 10099, 10100, 10101, 10102)
        const val STAGNANT_LAKE = 10105
        const val HOPPER = 10170
        const val PRESSURE_BARREL = 10171
        /** The pressure lever (10164) shows 10166 until five creatures are in, then 10165. */
        val LEVERS = intArrayOf(10165, 10166)
        /** The brewing controls (10104): 10142 still, 10143 possessed, 10144 brewing. */
        val CONTROLS = intArrayOf(10142, 10143, 10144)
        const val OUTPUT_TAP = 10148
        const val LUKES_GATE = 10172
        val LUKES_GATE_TILE: Location = Location.create(2120, 5098, 0)

        val SWABS = intArrayOf(NPCs.ZOMBIE_SWAB_2843, NPCs.ZOMBIE_SWAB_2844, NPCs.ZOMBIE_SWAB_2845, NPCs.ZOMBIE_SWAB_2846, NPCs.ZOMBIE_SWAB_2847, NPCs.ZOMBIE_SWAB_2848)
        val PROTESTERS = intArrayOf(NPCs.ZOMBIE_PROTESTER_2831, NPCs.ZOMBIE_PROTESTER_2832, NPCs.ZOMBIE_PROTESTER_2833, NPCs.ZOMBIE_PROTESTER_2834, NPCs.ZOMBIE_PROTESTER_2835, NPCs.ZOMBIE_PROTESTER_2836)
        val BREWERS = (NPCs.BREWER_2851..NPCs.BREWER_2858).toList().toIntArray()

        /** The seed takes five minutes. */
        const val GROW_MS = 5 * 60 * 1000L

        /** Moves a planted patch on to grown once five minutes have passed. */
        fun growCheck(player: Player) {
            if (getVarbit(player, VARBIT_PATCH) != 4) return
            val at = getAttribute(player, RumDeal.ATTR_PLANTED_AT, 0L)
            if (platform.clock.GameClock.millis() - at < GROW_MS) return // academy: game clock
            setVarbit(player, VARBIT_PATCH, 5, true)
            sendMessage(player, "I wonder how my Blindweed is coming along...")
        }

        /** academy: looks at a planted patch once it is due to have grown, set again at each login (platform.relay.Passage: it keeps nobody from an update's next server). */
        fun growLater(player: Player) {
            if (getVarbit(player, VARBIT_PATCH) != 4) return
            val left = getAttribute(player, RumDeal.ATTR_PLANTED_AT, 0L) + GROW_MS - platform.clock.GameClock.millis()
            queueScript(player, secondsToTicks((left / 1000).toInt() + 1).coerceAtLeast(1)) { growCheck(player); return@queueScript stopExecuting(player) }
        }

        /** Through 50% Luke's gate (the door handler swings it and walks the player across). */
        fun passLukesGate(player: Player) {
            val gate = RegionManager.getObject(LUKES_GATE_TILE) ?: return
            handleAutowalkDoor(player, gate)
        }

        /** The gate from the brewery side: too early he spots you; from the water errand on, a distraction works. */
        fun lukesGate(player: Player, gate: Scenery) {
            val luke = findLocalNPC(player, NPCs.LUKE_50PERCENT_2828) ?: NPC(NPCs.LUKE_50PERCENT_2828)
            // the side the door handler would walk you to tells which side you stand on: walking south means north
            val north = core.game.global.action.DoorActionHandler.getEndLocation(player, gate).y < player.location.y
            when {
                north -> DialogueLabeller.open(player, FiftyPercentLukeDialogue("north_side"), luke)
                RumDeal.stage(player) < FETCH_WATER && !mayLeaveCompound(player) -> DialogueLabeller.open(player, FiftyPercentLukeDialogue("too_early"), luke)
                else -> {
                    lock(player, 4)
                    sendNPCDialogue(player, NPCs.LUKE_50PERCENT_2828, "Arr! Tryin' ter get away eh? Well ye'll never sneak past me, I'm the best lookout this crew has ever seen!", core.game.dialogue.FacialExpression.ANGRY)
                    addDialogueAction(player) { p, _ ->
                        sendPlayerDialogue(p, DISTRACTIONS[RandomFunction.random(DISTRACTIONS.size)], core.game.dialogue.FacialExpression.HALF_GUILTY)
                        addDialogueAction(p) { p2, _ ->
                            closeDialogue(p2)
                            sendChat(luke, "Where?")
                            face(luke, luke.location.transform(0, -3, 0))
                            passLukesGate(p2)
                        }
                    }
                }
            }
        }

        /** After the quest the lookout is no obstacle worth a quest stage; accounts the soft gate let in pass as well. */
        private fun mayLeaveCompound(player: Player) = RumDeal.stage(player) >= RumDeal.COMPLETE

        val DISTRACTIONS = arrayOf(
            "Who's that making faces behind you?",
            "That is the most amazing thing I have ever seen!",
            "Is that your distraction?",
            "Who is that behind you?",
            "Hey you! Look over there!",
            "Oh my! Is that a genuine 3rd Age Diversion?"
        )

        /** The cupboard's four choices (transcript: "Searching the basement cupboard for farming supplies"). */
        fun takeTool(player: Player, choice: Int) {
            val tools = arrayOf(Items.RAKE_5341 to "rake", Items.SEED_DIBBER_5343 to "seed dibber", Items.WATERING_CAN_5331 to "watering can")
            if (choice == 3) {
                val missing = tools.filter { !inInventory(player, it.first) }
                when {
                    missing.isEmpty() -> sendDialogue(player, "The remaining stuff seems fused together in a lump of spiky, tetanus-inducing rust. Best leave it alone for now.")
                    freeSlots(player) < missing.size -> sendDialogue(player, "You do not have any free space for all of these items.")
                    else -> { missing.forEach { addItem(player, it.first) }; sendDialogue(player, "You help yourself to what you need.") }
                }
                return
            }
            val (id, name) = tools[choice]
            when {
                freeSlots(player) == 0 -> sendDialogue(player, "You do not have any free space for the $name.")
                inInventory(player, id) -> sendDialogue(player, when (id) {
                    Items.RAKE_5341 -> "You can't find another rake. Good job you already have one."
                    Items.SEED_DIBBER_5343 -> "The only dibber you find has a bent dibbing bit. You should use the one you have."
                    else -> "You can't find any watering cans without holes in them, so you decide to use your own."
                })
                else -> { addItem(player, id); sendDialogue(player, if (id == Items.RAKE_5341) "You take an old rake." else "You take an old $name.") }
            }
        }
    }

    private fun talk(ids: IntArray, make: () -> DialogueLabeller) {
        on(ids, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.rockingout.RockingOut.answer(player, node.asNpc())) return@on true // academy: Rocking Out (Braindeath, Donnie)
            DialogueLabeller.open(player, make(), node.asNpc())
            return@on true
        }
    }

    private fun braindeathLine(player: Player, npc: NPC, label: String) = DialogueLabeller.open(player, CaptainBraindeathDialogue(label), npc)

    override fun defineListeners() {
        // ---- People ----
        talk(intArrayOf(NPCs.PIRATE_PETE_2825, NPCs.PIRATE_PETE_2826)) { PiratePeteDialogue() }
        talk(intArrayOf(NPCs.CAPTAIN_BRAINDEATH_2827)) { CaptainBraindeathDialogue() }
        talk(intArrayOf(NPCs.LUKE_50PERCENT_2828)) { FiftyPercentLukeDialogue() }
        talk(intArrayOf(NPCs.DAVEY_2829)) { DaveyDialogue() }
        talk(intArrayOf(NPCs.CAPTAIN_DONNIE_2830)) { CaptainDonnieDialogue() }
        talk(PROTESTERS) { ZombieProtesterDialogue() }
        talk(BREWERS) { BrewerDialogue() }
        on(SWABS, IntType.NPC, "talk-to") { player, _ ->
            sendDialogue(player, "I don't think he wants to talk to you.")
            return@on true
        }
        on(SWABS, IntType.NPC, "intimidate") { player, node ->
            if (RumDealNPCs.isIntimidated(player, node.id)) {
                sendMessage(player, "I don't think he will be causing any more trouble.")
            } else {
                DialogueLabeller.open(player, ZombieSwabIntimidateDialogue(), node.asNpc())
            }
            return@on true
        }

        // Items shown to the captain, Donnie and Luke
        onUseWith(IntType.NPC, Items.BLINDWEED_SEED_6710, NPCs.CAPTAIN_BRAINDEATH_2827) { player, _, with ->
            braindeathLine(player, with.asNpc(), "use_seed"); return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.SLUGLINGS_6715, NPCs.CAPTAIN_BRAINDEATH_2827) { player, _, with ->
            braindeathLine(player, with.asNpc(), "use_slugs"); return@onUseWith true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.KARAMTHULHU_6716, Items.KARAMTHULHU_6717), NPCs.CAPTAIN_BRAINDEATH_2827) { player, _, with ->
            braindeathLine(player, with.asNpc(), "use_karamthulhu"); return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.FEVER_SPIDER_BODY_6718, NPCs.CAPTAIN_BRAINDEATH_2827) { player, _, with ->
            braindeathLine(player, with.asNpc(), "use_spider_body"); return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.HOLY_WRENCH_6714, NPCs.CAPTAIN_BRAINDEATH_2827) { player, _, with ->
            braindeathLine(player, with.asNpc(), "use_holy_wrench"); return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.UNSANITARY_SWILL_6719, NPCs.CAPTAIN_DONNIE_2830) { player, _, with ->
            DialogueLabeller.open(player, CaptainDonnieDialogue(), with.asNpc()); return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.TINDERBOX_590, NPCs.LUKE_50PERCENT_2828) { player, _, with ->
            DialogueLabeller.open(player, FiftyPercentLukeDialogue("burn"), with.asNpc()); return@onUseWith true
        }

        // ---- The basement cupboard ----
        on(CUPBOARD, IntType.SCENERY, "open") { _, node ->
            replaceScenery(node.asScenery(), CUPBOARD_OPEN, -1)
            return@on true
        }
        on(CUPBOARD_OPEN, IntType.SCENERY, "shut") { _, node ->
            replaceScenery(node.asScenery(), CUPBOARD, -1)
            return@on true
        }
        on(CUPBOARD_OPEN, IntType.SCENERY, "search") { player, _ ->
            sendDialogueLines(player, "There is a tangle of rusty old farming equipment in here.", "What would you like to take?")
            addDialogueAction(player) { p, _ ->
                sendDialogueOptions(p, "Select an Option", "A rake", "A seed dibber", "A watering can", "All of the above!")
                addDialogueAction(p) { p2, button -> takeTool(p2, (button - 2).coerceIn(0, 3)) }
            }
            return@on true
        }

        // ---- The patches south of the brewery ----
        on(TRASHED_PATCH, IntType.SCENERY, "inspect") { player, _ ->
            sendMessage(player, "The soil here is too poor to farm on.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.RAKE_5341, TRASHED_PATCH) { player, _, _ ->
            sendMessage(player, "You will probably have a hard time raking that.")
            return@onUseWith true
        }
        on(PATCH_STATES, IntType.SCENERY, "inspect") { player, _ ->
            growCheck(player)
            when (getVarbit(player, VARBIT_PATCH)) {
                4 -> sendMessage(player, "This is a blindweed patch. The soil has not been treated. The patch has something growing in it.")
                5 -> sendMessage(player, "This is a blindweed patch. The soil has not been treated. The patch (Crop) is fully grown.")
                3 -> sendDialogue(player, "This is a blindweed patch. The soil has not been treated. The patch is empty and weeded.")
                else -> sendDialogue(player, "This is a blindweed patch. The soil has not been treated. The patch needs weeding.")
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.RAKE_5341, *PATCH_STATES) { player, _, _ ->
            val state = getVarbit(player, VARBIT_PATCH)
            if (state >= 3 || RumDeal.stage(player) < GROW_BLINDWEED) {
                sendMessage(player, "This patch doesn't need weeding right now.")
                return@onUseWith true
            }
            lock(player, 4)
            animate(player, RAKE)
            queueScript(player, 3) {
                setVarbit(player, VARBIT_PATCH, state + 1, true)
                addItemOrDrop(player, Items.WEEDS_6055)
                rewardXP(player, Skills.FARMING, 4.0)
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.BLINDWEED_SEED_6710, *PATCH_STATES) { player, _, _ ->
            when {
                getVarbit(player, VARBIT_PATCH) < 3 -> sendMessage(player, "This patch needs weeding first.")
                getVarbit(player, VARBIT_PATCH) > 3 -> sendMessage(player, "This patch already has something growing in it.")
                !hasLevelStat(player, Skills.FARMING, 40) -> sendDialogue(player, "You must be a Level 40 Farmer to plant those.")
                !inInventory(player, Items.SEED_DIBBER_5343) -> sendMessage(player, "You need a seed dibber to plant seeds.")
                removeItem(player, Items.BLINDWEED_SEED_6710) -> {
                    lock(player, 3)
                    animate(player, DIBBER)
                    setVarbit(player, VARBIT_PATCH, 4, true)
                    setAttribute(player, RumDeal.ATTR_PLANTED_AT, platform.clock.GameClock.millis()) // academy: game clock
                    RumDeal.setStage(player, PLANTED)
                    sendDialogue(player, "You plant a seed in the blindweed patch.")
                    growLater(player)
                }
            }
            return@onUseWith true
        }
        on(PATCH_STATES, IntType.SCENERY, "pick") { player, _ ->
            growCheck(player)
            if (getVarbit(player, VARBIT_PATCH) != 5) return@on true
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            lock(player, 3)
            animate(player, PICK_HERB)
            setVarbit(player, VARBIT_PATCH, 3, true)
            addItem(player, Items.BLINDWEED_6711)
            sendMessage(player, "You pick some Blindweed.")
            RumDeal.setStage(player, PICKED)
            return@on true
        }

        // ---- 50% Luke's gate and the volcano's lake ----
        on(LUKES_GATE, IntType.SCENERY, "open") { player, node ->
            lukesGate(player, node.asScenery())
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, STAGNANT_LAKE) { player, used, _ ->
            val stage = RumDeal.stage(player)
            if (stage < FETCH_WATER || stage >= WATER_IN) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            lock(player, 3)
            animate(player, FILL_STAGNANT)
            if (removeItem(player, used.asItem())) {
                addItem(player, Items.BUCKET_OF_WATER_6712)
                RumDeal.setStage(player, HAVE_WATER)
                sendDialogue(player, "You scoop up a bucket of stagnant water.")
            }
            return@onUseWith true
        }

        // ---- The intake hopper (attic) ----
        onUseWith(IntType.SCENERY, Items.BLINDWEED_6711, HOPPER) { player, used, _ ->
            val stage = RumDeal.stage(player)
            if (stage != PICKED && stage != SHOWN_BLINDWEED) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                RumDeal.setStage(player, BLINDWEED_IN)
                sendMessage(player, "You stuff the Blindweed into the Hopper.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.BUCKET_OF_WATER_6712, HOPPER) { player, used, _ ->
            val stage = RumDeal.stage(player)
            if (stage != HAVE_WATER && stage != FETCH_WATER) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                addItem(player, Items.BUCKET_1925)
                RumDeal.setStage(player, WATER_IN)
                sendMessage(player, "You dump the water into the hopper.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.FEVER_SPIDER_BODY_6718, HOPPER) { player, used, _ ->
            if (RumDeal.stage(player) != FETCH_SPIDER) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                RumDeal.setStage(player, SPIDER_IN)
                sendMessage(player, "You cram the diseased Fever Spider body into the hopper.")
            }
            return@onUseWith true
        }

        // ---- The pressure barrel and its lever ----
        onUseWith(IntType.SCENERY, RumDeal.SEA_CREATURES, PRESSURE_BARREL) { player, used, _ ->
            if (RumDeal.stage(player) != FETCH_SLUGS) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            val count = getVarbit(player, VARBIT_BARREL)
            if (count >= 5) { sendMessage(player, "You don't think you can stuff any more Sluglings in there."); return@onUseWith true }
            if (removeItem(player, used.asItem())) {
                setVarbit(player, VARBIT_BARREL, count + 1, true)
                sendMessage(player, if (used.id == Items.SLUGLINGS_6715) "You stuff the squirming Sluglings into the barrel." else "You stuff the squirming Karamthultu into the barrel.")
            }
            return@onUseWith true
        }
        on(PRESSURE_BARREL, IntType.SCENERY, "count") { player, _ ->
            val count = if (RumDeal.stage(player) >= PRESSURISED) 5 else getVarbit(player, VARBIT_BARREL)
            sendMessage(player, "There ${if (count == 1) "is" else "are"} $count sea creature${if (count == 1) "" else "s"} in the barrel.")
            return@on true
        }
        on(LEVERS, IntType.SCENERY, "pull") { player, node ->
            if (RumDeal.stage(player) != FETCH_SLUGS) { sendMessage(player, "Nothing interesting happens."); return@on true }
            if (getVarbit(player, VARBIT_BARREL) < 5) {
                sendMessage(player, "You do not yet have five sea creatures in the barrel!")
                return@on true
            }
            lock(player, 3)
            animate(player, PULL_LEVER)
            animateScenery(player, node.asScenery(), 2808)
            RumDeal.setStage(player, PRESSURISED)
            setVarbit(player, VARBIT_BARREL, 0, true)
            sendDialogue(player, "You pressurise the asserted sea creatures.")
            return@on true
        }

        // ---- The brewing controls ----
        onUseWith(IntType.SCENERY, Items.WRENCH_6713, *CONTROLS) { player, _, _ ->
            if (RumDeal.stage(player) != FIGHT_SPIRIT) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            sendChat(player, "Come out and face me!")
            sendDialogue(player, "Well, it seems that this wrench is just not holy enough to work. You should go and get it blessed.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.HOLY_WRENCH_6714, *CONTROLS) { player, _, with ->
            if (RumDeal.stage(player) != FIGHT_SPIRIT) { sendMessage(player, "Nothing interesting happens."); return@onUseWith true }
            if (RumDealNPCs.spiritOf(player) != null) { sendMessage(player, "The Evil Spirit has already manifested!"); return@onUseWith true }
            lock(player, 4)
            animate(player, SMITE_CONTROL)
            sendMessage(player, "You raise your wrench on high and smite the controls mightily!")
            sendChat(player, "The power of Guthix compels you!")
            queueScript(player, 3) {
                sendMessage(player, "The Evil Spirit is forced from the controls!")
                RumDealNPCs.summonSpirit(player, with.location)
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // ---- The output tap ----
        on(OUTPUT_TAP, IntType.SCENERY, "turn") { player, _ -> outputTap(player); return@on true }
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, OUTPUT_TAP) { player, _, _ -> outputTap(player); return@onUseWith true }

        // ---- Squid fishing ----
        on(NPCs.FISHING_SPOT_2859, IntType.NPC, "fish") { player, node -> fish(player, node.asNpc()); return@on true }

        // The fishbowl tangled in a big net comes apart and goes back together
        on(Items.FISHBOWL_AND_NET_6673, IntType.ITEM, "untangle") { player, node ->
            if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough inventory space."); return@on true }
            if (removeItem(player, node.asItem())) {
                addItem(player, Items.FISHBOWL_6667)
                addItem(player, Items.BIG_FISHING_NET_305)
                sendMessage(player, "You untangle the fishbowl from the net.")
            }
            return@on true
        }
        onUseWith(IntType.ITEM, Items.FISHBOWL_6667, Items.BIG_FISHING_NET_305) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, Items.FISHBOWL_AND_NET_6673)
                sendMessage(player, "You tangle the fishbowl in the net.")
            }
            return@onUseWith true
        }
    }

    private fun outputTap(player: Player) {
        val stage = RumDeal.stage(player)
        when {
            stage >= DONNIE_DRANK -> sendDialogue(player, "You thankfully have no need to do that any more.")
            stage != SERVE_DONNIE || !inInventory(player, Items.BUCKET_1925) -> sendMessage(player, "Nothing interesting happens.")
            removeItem(player, Items.BUCKET_1925) -> {
                addItem(player, Items.UNSANITARY_SWILL_6719)
                sendDialogue(player, "You carefully fill the bucket with the foul-smelling swill.")
            }
        }
    }

    /** Dunk the bowl until the inventory is full: sluglings mostly, a karamthulhu now and then; no Fishing XP. */
    private fun fish(player: Player, spot: NPC) {
        when {
            RumDeal.stage(player) != FETCH_SLUGS -> { sendMessage(player, "You have no need to do that any more."); return }
            !inInventory(player, Items.FISHBOWL_AND_NET_6673) -> { sendMessage(player, "You do not have the correct equipment to fish here."); return }
            !hasLevelStat(player, Skills.FISHING, 50) -> { sendDialogue(player, "You must be a Level 40 Fisherman to fish here."); return }
            freeSlots(player) == 0 -> { sendMessage(player, "You do not have any free space for anything that you will catch!"); return }
        }
        face(player, spot)
        queueScript(player, 1, QueueStrength.WEAK) { stage ->
            if (freeSlots(player) == 0 || RumDeal.stage(player) != FETCH_SLUGS || !inInventory(player, Items.FISHBOWL_AND_NET_6673)) {
                if (freeSlots(player) == 0) sendMessage(player, "You do not have any free space for anything that you will catch!")
                return@queueScript stopExecuting(player)
            }
            if (stage % 2 == 0) {
                animate(player, BOWL_FISH)
                sendMessage(player, "You dunk the bowl in the water...")
                return@queueScript delayScript(player, 4)
            }
            if (RandomFunction.random(5) == 0) {
                addItem(player, Items.KARAMTHULHU_6716)
                sendMessage(player, "...and you catch a Karamthulhu!")
            } else {
                addItem(player, Items.SLUGLINGS_6715)
                sendMessage(player, "...and you catch some Sluglings!")
            }
            return@queueScript delayScript(player, 1)
        }
    }
}

/** A blindweed seed planted before logging out may have grown meanwhile. */
class RumDealLogin : LoginListener {
    override fun login(player: Player) {
        runTask(player, 2) { RumDealListeners.growCheck(player); RumDealListeners.growLater(player) }
    }
}
