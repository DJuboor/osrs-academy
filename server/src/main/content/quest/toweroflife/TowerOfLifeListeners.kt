package content.quest.toweroflife

import content.data.Quests
import content.quest.toweroflife.TowerOfLife.Companion.BUILDER
import content.quest.toweroflife.TowerOfLife.Companion.ENTERED
import content.quest.toweroflife.TowerOfLife.Companion.FIXED
import content.quest.toweroflife.TowerOfLife.Companion.SCARED
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.END_DIALOGUE
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Tower of Life's objects and items: the builders' clothes (Black-eye's quiz, The Guns's beer, Gummy's trousers in a
 * plant, No fingers's boots by pickpocket), the tower door Bonafido keeps for builders, the supply crates, the three
 * machines (their puzzles are [TowerOfLifePuzzles]), the trapdoor and ladder of the dungeon. Talk-to for the quest's
 * people is here too; their lines are in [TowerOfLifeDialogues.kt]. Creature Creation is [CreatureCreation].
 */
class TowerOfLifeListeners : InteractionListener {

    companion object {
        const val DOOR = 21814
        const val TRAPDOOR = 21944
        const val TRAPDOOR_SHUT = 21921
        const val TRAPDOOR_OPEN = 21922
        const val PLANT = 21924
        const val PRESSURE_MACHINE = 21873
        const val PIPE_MACHINE = 21943
        const val PIPE_MACHINE_BROKEN = 21880
        const val CAGE = 21941
        const val CAGE_BROKEN = 21870

        val DOOR_TILE: Location = Location.create(2649, 3225, 0)
        val TRAPDOOR_TILE: Location = Location.create(2647, 3213, 0)
        /** Down the trapdoor beside the dungeon's ladder, and up the ladder beside the trapdoor. */
        val DUNGEON_ARRIVAL: Location = Location.create(3038, 4376, 0)
        val DUNGEON_LADDER: Location = Location.create(3038, 4375, 0)
        val TOWER_ARRIVAL: Location = Location.create(2648, 3214, 0)

        /** The supply crates on the ground floor and what each holds (the OSRS quest helper's crate per tile). */
        val CRATES = mapOf(
            21913 to Items.METAL_SHEET_10873,     // 2643,3219
            21914 to Items.COLOURED_BALL_10874,   // 2644,3216
            21912 to Items.VALVE_WHEEL_10875,     // 2655,3217
            21909 to Items.PIPE_10871,            // 2648,3222
            21910 to Items.PIPE_RING_10872,       // 2652,3222
            21911 to Items.RIVETS_10866,          // 2654,3220
            21917 to Items.METAL_BAR_10876,       // 2650,3212
            21915 to Items.BINDING_FLUID_10870,   // 2651,3213
            21908 to -1,                          // 2647,3223: nothing the quest needs
            21916 to -1,                          // 2654,3216: nothing the quest needs
        )

        /** The plants around the tower (south-west tiles of the 2x2 objects); Gummy's trousers are in one of them. */
        val PLANTS = listOf(
            2641 to 3212, 2643 to 3205, 2643 to 3208, 2644 to 3210, 2645 to 3208, 2654 to 3209,
            2654 to 3225, 2655 to 3212, 2655 to 3223, 2656 to 3215, 2657 to 3225
        )
        const val ATTR_PLANT = "/save:tol:trousers-plant"

        /** What each machine needs, in the order its dialogue names them. */
        class Machine(val name: String, val needs: List<Pair<Int, Int>>, val description: String, val progress: Int, val iface: Int)
        val PRESSURE = Machine("machine", listOf(Items.COLOURED_BALL_10874 to 4, Items.METAL_SHEET_10873 to 3, Items.VALVE_WHEEL_10875 to 4),
            "4 coloured balls, 3 pieces of metal sheeting and 4 valve wheels.", TowerOfLife.VB_PRES_PROG, TowerOfLifePuzzles.PRESSURE_IFACE)
        val PIPES = Machine("machine", listOf(Items.RIVETS_10866 to 6, Items.PIPE_10871 to 4, Items.PIPE_RING_10872 to 5),
            "6 rivets, 4 metal pipes and 5 metal rings.", TowerOfLife.VB_PIPE_PROG, TowerOfLifePuzzles.PIPE_IFACE)
        val CAGE_PARTS = Machine("cage", listOf(Items.METAL_BAR_10876 to 5, Items.BINDING_FLUID_10870 to 4),
            "5 metal bars and 4 bottles of binding fluid.", TowerOfLife.VB_CAGE_PROG, TowerOfLifePuzzles.CAGE_IFACE)

        /** The plant holding this player's trousers, chosen once ("x,y", read by the guide as {attr:tol:trousers-plant}). */
        fun trousersPlant(player: Player): String {
            getAttribute<String?>(player, ATTR_PLANT, null)?.let { return it }
            val (x, y) = PLANTS.random()
            return "$x,$y".also { setAttribute(player, ATTR_PLANT, it) }
        }

        fun beerForShirt(player: Player) {
            if (!removeItem(player, Items.BEER_1917)) return
            addItemOrDrop(player, TowerOfLife.SHIRT)
            sendMessage(player, "Try the beckon emote while wearing an item of builders' clothing!")
        }

        /**
         * Inside the tower: from the step Bonafido passes you until the quest is done, only in the full outfit.
         */
        fun mayEnter(player: Player): Boolean {
            val stage = TowerOfLife.stage(player)
            return isQuestComplete(player, Quests.TOWER_OF_LIFE) || (stage >= BUILDER && TowerOfLife.dressed(player))
        }

        /** After a machine works: the last of the three sends you to Effigy. */
        fun machineWorking(player: Player, cage: Boolean) {
            sendMessage(player, if (cage) "The cage is complete!" else "The machine is working!")
            if (TowerOfLife.towerFixed(player) && TowerOfLife.stage(player) == ENTERED)
                sendDialogueLines(player, if (cage) "The cage is complete!" else "The machine is working!", "The tower should be in working order now! Best go and tell Effigy!")
            else sendDialogue(player, if (cage) "The cage is complete!" else "The machine is working!")
        }
    }

    override fun defineListeners() {
        // People
        talk(intArrayOf(TolNpc.EFFIGY, TolNpc.EFFIGY_MULTI)) { EffigyDialogue() }
        talk(intArrayOf(TolNpc.TRANSMUTE, TolNpc.TRANSMUTE_MULTI)) { TransmuteDialogue() }
        talk(intArrayOf(TolNpc.CURRENCY, TolNpc.CURRENCY_MULTI)) { CurrencyDialogue() }
        talk(intArrayOf(TolNpc.BONAFIDO)) { BonafidoDialogue() }
        talk(intArrayOf(TolNpc.BLACK_EYE)) { BlackEyeDialogue() }
        talk(intArrayOf(TolNpc.THE_GUNS)) { TheGunsDialogue() }
        talk(intArrayOf(TolNpc.GUMMY)) { GummyDialogue() }
        talk(intArrayOf(TolNpc.NO_FINGERS)) { NoFingersDialogue() }
        talk(intArrayOf(TolNpc.HOMUNCULUS_TOP, TolNpc.HOMUNCULUS_TOP_MULTI)) { HomunculusTopDialogue() }
        talk(intArrayOf(TolNpc.HOMUNCULUS, TolNpc.HOMUNCULUS_OUT_MULTI)) { HomunculusDungeonDialogue() }

        // The builders' pockets: only No fingers's hold anything, his boots, once he has refused you them
        on(intArrayOf(TolNpc.BLACK_EYE, TolNpc.NO_FINGERS, TolNpc.GUMMY, TolNpc.THE_GUNS), IntType.NPC, "pickpocket") { player, node ->
            lock(player, 3)
            player.animate(Animation(TolAnim.PICKPOCKET))
            sendMessage(player, "You attempt to pick the man's pocket.")
            queueScript(player, 2) {
                if (node.id == TolNpc.NO_FINGERS && getVarbit(player, TowerOfLife.VB_NOFINGERS_ASKED) == 1 && !hasAnItem(player, TowerOfLife.BOOTS).exists()) {
                    addItemOrDrop(player, TowerOfLife.BOOTS)
                    sendMessage(player, "You pick the man's pocket...and find some boots!")
                    sendMessage(player, "Try the beckon emote while wearing an item of builders' clothing!")
                } else sendMessage(player, "You find nothing of interest.")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // The Guns: a beer for his shirt; other drinks he turns down
        onUseWith(IntType.NPC, Items.BEER_1917, TolNpc.THE_GUNS) { player, _, with ->
            if (hasAnItem(player, TowerOfLife.SHIRT).exists()) DialogueLabeller.open(player, TheGunsDrinkDialogue("again"), with as NPC)
            else DialogueLabeller.open(player, TheGunsDialogue(), with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, Items.BEER_1918, TolNpc.THE_GUNS) { player, _, with ->
            DialogueLabeller.open(player, TheGunsDrinkDialogue("noted"), with as NPC); return@onUseWith true
        }
        // Asgarnian ale, Wizard's mind bomb, Greenman's ale, Dragon bitter, Dwarven stout, Grog, Moonlight mead,
        // Bandit's brew, Axeman's folly, Chef's delight, Slayer's respite, Cider
        onUseWith(IntType.NPC, intArrayOf(1905, 1907, 1909, 1911, 1913, 1915, 2955, 4627, 5751, 5755, 5759, 5763), TolNpc.THE_GUNS) { player, _, with ->
            DialogueLabeller.open(player, TheGunsDrinkDialogue("ale"), with as NPC); return@onUseWith true
        }
        // A beer tankard (3803) or a keg of beer
        onUseWith(IntType.NPC, intArrayOf(3803, Items.KEG_OF_BEER_3801), TolNpc.THE_GUNS) { player, _, with ->
            DialogueLabeller.open(player, TheGunsDrinkDialogue("keg"), with as NPC); return@onUseWith true
        }

        // Gummy's trousers in one of the plants around the tower
        on(PLANT, IntType.SCENERY, "search") { player, node ->
            sendMessage(player, "You search the plant...")
            player.animate(Animation(TolAnim.RUMMAGE))
            lock(player, 2)
            queueScript(player, 2) {
                val here = "${node.location.x},${node.location.y}"
                if (!hasAnItem(player, TowerOfLife.TROUSERS).exists() && trousersPlant(player) == here) {
                    addItemOrDrop(player, TowerOfLife.TROUSERS)
                    sendItemDialogue(player, TowerOfLife.TROUSERS, "Aha! You find some trousers!")
                    sendMessage(player, "Try the beckon emote while wearing an item of builders' clothing!")
                } else sendMessage(player, "Nope, nothing here.")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // The tower door: builders only while the work is on, anyone who finished the quest after
        on(DOOR, IntType.SCENERY, "open") { player, node ->
            val inside = player.location.y < DOOR_TILE.y
            if (!inside && !mayEnter(player)) {
                sendNPCDialogue(player, TolNpc.BONAFIDO, "Only builders are allowed in there, like. You don't look like much ov a builder to me.")
                return@on true
            }
            handleAutowalkDoor(player, node as Scenery)
            if (!inside && TowerOfLife.stage(player) == BUILDER) {
                TowerOfLife.setStage(player, ENTERED)
                runTask(player, 2) { sendPlayerDialogue(player, "Wow, this place looks special. Best I look around for something to fix.") }
            }
            return@on true
        }

        // The supply crates
        on(CRATES.keys.toIntArray(), IntType.SCENERY, "search") { player, node ->
            lock(player, 3)
            player.animate(Animation(TolAnim.RUMMAGE))
            player.graphics(Graphics(TolAnim.GFX_RUMMAGE))
            queueScript(player, 3) {
                val item = CRATES[node.id] ?: -1
                if (item == -1 || RandomFunction.random(3) == 0) {
                    sendMessage(player, "You didn't find anything that time.")
                    emote(player, core.game.node.entity.player.link.emote.Emotes.NO)
                } else if (addItem(player, item)) {
                    sendMessage(player, "You found something!")
                    emote(player, core.game.node.entity.player.link.emote.Emotes.YES)
                } else sendMessage(player, "You don't have enough inventory space.")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // The three machines
        on(PRESSURE_MACHINE, IntType.SCENERY, "fix") { player, _ -> fix(player, PRESSURE); true }
        on(intArrayOf(PIPE_MACHINE, PIPE_MACHINE_BROKEN), IntType.SCENERY, "fix") { player, _ -> fix(player, PIPES); true }
        on(intArrayOf(CAGE, CAGE_BROKEN), IntType.SCENERY, "fix") { player, _ -> fix(player, CAGE_PARTS); true }

        // The trapdoor down to the dungeon, open once the Homunculus has gone below
        on(intArrayOf(TRAPDOOR, TRAPDOOR_SHUT), IntType.SCENERY, "open") { player, _ ->
            if (TowerOfLife.stage(player) < SCARED) {
                sendMessage(player, "The trapdoor is locked.")
                return@on true
            }
            player.animate(Animation(827))
            setVarbit(player, TowerOfLife.VB_TRAPDOOR, 1, true)
            return@on true
        }
        on(intArrayOf(TRAPDOOR, TRAPDOOR_OPEN), IntType.SCENERY, "close") { player, _ ->
            player.animate(Animation(827))
            setVarbit(player, TowerOfLife.VB_TRAPDOOR, 0, true)
            return@on true
        }
        on(intArrayOf(TRAPDOOR, TRAPDOOR_OPEN), IntType.SCENERY, "climb-down") { player, _ ->
            lock(player, 2)
            player.animate(Animation(827))
            queueScript(player, 1) {
                teleport(player, DUNGEON_ARRIVAL)
                player.musicPlayer.unlock(TowerOfLifeAreas.MUTANT_MEDLEY, true)
                return@queueScript stopExecuting(player)
            }
            return@on true
        }
        addClimbDest(DUNGEON_LADDER, TOWER_ARRIVAL)
    }

    private fun talk(ids: IntArray, dialogue: () -> DialogueLabeller) {
        on(ids, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, dialogue(), node as NPC)
            return@on true
        }
    }

    /** "Fix": build it from the crates' materials, then calibrate it in its interface. */
    private fun fix(player: Player, m: Machine) {
        when (getVarbit(player, m.progress)) {
            0 -> openDialogue(player, BuildMachineDialogue(m))
            1 -> TowerOfLifePuzzles.open(player, m.iface)
            else -> sendMessage(player, if (m === CAGE_PARTS) "The cage is complete!" else "The machine is working!")
        }
    }
}

/** A machine's materials, "Construct it?", and building it (the transcript's boxes). */
class BuildMachineDialogue(private val m: TowerOfLifeListeners.Companion.Machine) : DialogueFile() {
    private val cage = m === TowerOfLifeListeners.CAGE_PARTS

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player ?: return
        when (stage) {
            0 -> { dialogue(if (cage) "The cage appears unfinished. You're going to need some materials:" else "The machine appears unfinished. You're going to need some materials:"); stage++ }
            1 -> { dialogue(m.description); stage++ }
            2 -> { options("Yes", "No", title = "Construct it?"); stage++ }
            3 -> {
                if (buttonID != 1) { end(); stage = END_DIALOGUE; return }
                val missing = m.needs.filter { (id, n) -> amountInInventory(p, id) < n } +
                    listOf(Items.HAMMER_2347 to 1, Items.SAW_8794 to 1).filter { (id, _) -> !inInventory(p, id) }
                if (missing.isNotEmpty()) {
                    dialogue("You need ${missing.joinToString(", ") { (id, n) -> "$n ${getItemName(id).lowercase()}" }} to fix the ${m.name}.")
                    stage = END_DIALOGUE
                    return
                }
                for ((id, n) in m.needs) removeItem(p, core.game.node.item.Item(id, n))
                lock(p, 3)
                p.animate(Animation(TolAnim.FIX_MACHINE))
                setVarbit(p, m.progress, 1, true)
                dialogue(if (cage) "You built the cage!" else "You built the machine! It still needs calibrating, though.")
                stage++
            }
            4 -> {
                when {
                    cage -> { dialogue("Some of the bars need to be completed - you need to get the sizes correct, though."); stage++ }
                    m === TowerOfLifeListeners.PRESSURE -> { dialogue("The pressure seems to be affected by holes in the pipes. Perhaps you can block them up with the balls."); stage++ }
                    else -> { end(); TowerOfLifePuzzles.open(p, m.iface) }
                }
            }
            5 -> { end(); TowerOfLifePuzzles.open(p, m.iface) }
        }
    }
}

/**
 * The tower's floors and its dungeon: their music (the quest's four tracks, where the OSRS quest page says each unlocks)
 * and, at the top, the alchemists' creation of the Homunculus the first time you arrive after they ran up.
 */
class TowerOfLifeAreas : core.api.MapArea {
    companion object {
        const val WORK_WORK_WORK = 237
        const val MAGIC_MAGIC_MAGIC = 235
        const val MUTANT_MEDLEY = 236
        const val CREATURE_CRUELTY = 234
        val DUNGEON = ZoneBorders(3008, 4352, 3070, 4414, 0)
    }

    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(
        ZoneBorders(2640, 3208, 2657, 3228, 1), ZoneBorders(2640, 3208, 2657, 3228, 2), ZoneBorders(2640, 3208, 2657, 3228, 3), DUNGEON
    )

    override fun areaEnter(entity: Entity) {
        if (entity !is Player) return
        if (DUNGEON.insideBorder(entity)) { entity.musicPlayer.unlock(MUTANT_MEDLEY, false); return }
        val stage = TowerOfLife.stage(entity)
        entity.musicPlayer.unlock(MAGIC_MAGIC_MAGIC, false)
        if (stage in BUILDER until 100) entity.musicPlayer.unlock(WORK_WORK_WORK, false)
        if (stage > FIXED) entity.musicPlayer.unlock(CREATURE_CRUELTY, false)
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity is Player && location.z == 3 && TowerOfLife.stage(entity) == FIXED && getAttribute(entity, "tol:creation", false) == false) {
            setAttribute(entity, "tol:creation", true)
            entity.musicPlayer.unlock(CREATURE_CRUELTY, true)
            CreationCutscene(entity).start()
        }
    }
}
