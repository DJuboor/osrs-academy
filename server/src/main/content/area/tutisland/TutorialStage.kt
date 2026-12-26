package content.area.tutisland

import core.api.*
import core.game.component.Component
import content.area.tutisland.CharacterDesign
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.HintIconManager
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import org.rs09.consts.Components
import core.game.world.GameWorld.Pulser
import core.game.world.repository.Repository
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Loads stage-relevant tutorial data
 * @author Ceikry
 * @author Player Name
 */
object TutorialStage {
    /** The stages that wait for what the player has just begun, each with the stage that asks for it. */
    private val WAITING = mapOf(7 to 6, 9 to 8, 13 to 12, 36 to 35, 42 to 41, 52 to 51)
    /** Those that wait for a tree, a fishing spot and a rock. */
    private val GATHERING = setOf(7, 13, 36)

    /** Takes a player who walked away from the tree, spot or rock before it gave anything back to the step that asks for it. */
    fun backIfLeft(player: Player) {
        val stage = getAttribute(player, "tutorial:stage", 0)
        if (stage !in GATHERING || player.scripts.working() || player.dialogueInterpreter.dialogue != null) return
        setAttribute(player, "tutorial:stage", WAITING.getValue(stage))
        load(player, WAITING.getValue(stage))
    }

    /** Takes [player] on to [step] and shows it. A step passed stays passed: whatever asks for an earlier one shows the player's own again. */
    fun reach(player: Player, step: Int) {
        val now = maxOf(step, getAttribute(player, "tutorial:stage", 0))
        setAttribute(player, "/save:tutorial:stage", now)
        load(player, now)
    }

    /**
     * Performs stage actions for the player
     * @param player the player to perform the actions on
     * @param stage the stage to load
     */
    fun load(player: Player, stage: Int, login: Boolean = false) {
        if (login) {
            WAITING[stage]?.let { // what the wait was for ended with the logout
                setAttribute(player, "tutorial:stage", it)
                return load(player, it, true)
            }
            player.hook(Event.ButtonClicked, TutorialButtonReceiver)
            player.hook(Event.Interacted, TutorialInteractionReceiver)
            player.hook(Event.ResourceProduced, TutorialResourceReceiver)
            player.hook(Event.UsedWith, TutorialUseWithReceiver)
            player.hook(Event.FireLit, TutorialFireReceiver)
            player.hook(Event.NPCKilled, TutorialKillReceiver)
            player.hook(Event.DialogueClosed, TutorialDialogPreserver)
            player.hook(Event.Tick, TutorialTargetArrow)
            openOverlay(player, Components.TUTORIAL_PROGRESS_371)
            player.packetDispatch.sendInterfaceConfig(371, 4, true)
        }
        updateProgressBar(player)

        when(stage) {
            0 -> {
                lock(player, 10)
                teleport(player, Location.create(3094, 3107, 0))
                hideTabs(player, login)
                CharacterDesign.open(player)
                sendStageDialog(player, stage)
            }
            1 -> {
                hideTabs(player, login)
                player.interfaceManager.openTab(Component(Components.OPTIONS_261))
                setVarbit(player, 3756, 12)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            2 -> {
                setVarbit(player, 3756, 0)
                hideTabs(player, login)
                registerHintIcon(player, Repository.findNPC(NPCs.RUNESCAPE_GUIDE_945)!!)
                sendStageDialog(player, stage)
            }
            3 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3098, 3107, 0), 125)
                sendStageDialog(player, stage)
            }
            4 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.SURVIVAL_EXPERT_943)!!)
                sendStageDialog(player, stage)
            }
            5 -> {
                hideTabs(player, login)
                player.interfaceManager.openTab(Component(Components.INVENTORY_149))
                setVarbit(player, 3756, 4)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            6 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                sendStageDialog(player, stage)
            }
            7 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            8 -> {
                hideTabs(player, login)
                sendStageDialog(player, stage)
            }
            9 -> {
                hideTabs(player, login)
                sendStageDialog(player, stage)
            }
            10 -> {
                hideTabs(player, login)
                player.interfaceManager.openTab(Component(Components.STATS_320))
                setVarbit(player, 3756, 2)
                sendStageDialog(player, stage)
            }
            11 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Repository.findNPC(NPCs.SURVIVAL_EXPERT_943)!!)
                sendStageDialog(player, stage)
            }
            12 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.FISHING_SPOT_952)!!)
                sendStageDialog(player, stage)
            }
            13 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            14 -> {
                hideTabs(player, login)
                sendStageDialog(player, stage)
            }
            15 -> {
                hideTabs(player, login)
                sendStageDialog(player, stage)
            }
            16 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3089, 3091, 0), 75)
                sendStageDialog(player, stage)
            }
            17 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3079, 3084, 0), 125)
                sendStageDialog(player, stage)
            }
            18 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.MASTER_CHEF_942)!!)
                sendStageDialog(player, stage)
            }
            19 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            20 -> {
                hideTabs(player, login)
                registerHintIcon(player, Location.create(3076, 3081, 0), 75)
                sendStageDialog(player, stage)
            }
            21 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(Components.MUSIC_V3_187))
                setVarbit(player, 3756, 14)
                sendStageDialog(player, stage)
            }
            22 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Location.create(3073, 3090, 0), 125)
                sendStageDialog(player, stage)
            }
            23 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 13)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(Components.EMOTES_464))
                stopWalk(player)
                player.locks.lockMovement(100000)
                sendStageDialog(player, stage)
            }
            24 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                player.locks.lockMovement(100000)
                sendStageDialog(player, stage)
            }
            25 -> {
                hideTabs(player, login)
                player.interfaceManager.openInfoBars() // the run orb, kept off the screen until this step (runLocked)
                sendStageDialog(player, stage)
            }
            26 -> {
                hideTabs(player, login)
                registerHintIcon(player, Location.create(3086, 3126, 0), 125)
                player.locks.unlockMovement()
                sendStageDialog(player, stage)
            }
            27 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.QUEST_GUIDE_949)!!)
                sendStageDialog(player, stage)
            }
            28 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.QUEST_GUIDE_949)!!)
                sendStageDialog(player, stage)
            }
            29 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Location.create(3088, 3119, 0), 15)
                sendStageDialog(player, stage)
            }
            30 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Repository.findNPC(NPCs.MINING_INSTRUCTOR_948)!!)
                sendStageDialog(player, stage)
            }
            31 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3076, 9504, 0), 50)
                sendStageDialog(player, stage)
            }
            32 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
                Pulser.submit(object : Pulse(3) {
                    override fun pulse(): Boolean {
                        reach(player, 33)
                        return true
                    }
                })
            }
            33 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, if (copperFirst(player)) Location.create(3076, 9504, 0) else Location.create(3086, 9501, 0), 50)
                sendStageDialog(player, stage)
            }
            34 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.MINING_INSTRUCTOR_948)!!)
                sendStageDialog(player, stage)
            }
            35 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3076, 9504), 50)
                sendStageDialog(player, stage)
            }
            36 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            37 -> {
                hideTabs(player, login)
                registerHintIcon(player, Location.create(3086, 9501), 50)
                sendStageDialog(player, stage)
            }
            38 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3079, 9496), 75)
                sendStageDialog(player, stage)
            }
            39 -> {
                sendStageDialog(player, stage)
            }
            40 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.MINING_INSTRUCTOR_948)!!)
                sendStageDialog(player, stage)
            }
            41 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3083, 9499), 50)
                sendStageDialog(player, stage)
            }
            42 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            43 -> {
                hideTabs(player, login)
                registerHintIcon(player, Location.create(3095, 9502), 75)
                sendStageDialog(player, stage)
            }
            44 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.COMBAT_INSTRUCTOR_944)!!)
                sendStageDialog(player, stage)
            }
            45 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(Components.WORNITEMS_387))
                setVarbit(player, 3756, 5)
                sendStageDialog(player, stage)
            }
            46 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                sendStageDialog(player, stage)
            }
            47 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.COMBAT_INSTRUCTOR_944)!!)
                sendStageDialog(player, stage)
            }
            48 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                sendStageDialog(player, stage)
            }
            49 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 1)
                var wepInter = player.getExtension<WeaponInterface>(WeaponInterface::class.java)
                if (wepInter == null) {
                    wepInter = WeaponInterface(player)
                    player.addExtension(WeaponInterface::class.java, wepInter)
                }
                player.interfaceManager.openTab(wepInter)
                sendStageDialog(player, stage)
            }
            50 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Location.create(3111,9518,0), 75)
                sendStageDialog(player, stage)
            }
            51 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                pointAtTarget(player)
                sendStageDialog(player, stage)
            }
            52 -> {
                hideTabs(player, login)
                pointAtTarget(player)
                sendStageDialog(player, stage)
            }
            53 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.COMBAT_INSTRUCTOR_944)!!)
                sendStageDialog(player, stage)
            }
            54 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                pointAtTarget(player)
                sendStageDialog(player, stage)
            }
            55 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3111,9526), 50)
                sendStageDialog(player, stage)
            }
            56 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3122,3124), 50)
                sendStageDialog(player, stage)
            }
            57 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3125, 3124), 75)
                sendStageDialog(player, stage)
            }
            58 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.FINANCIAL_ADVISOR_947)!!)
                sendStageDialog(player, stage)
            }
            59 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3130, 3124, 0), 75)
                sendStageDialog(player, stage)
            }
            60 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.BROTHER_BRACE_954)!!)
                sendStageDialog(player, stage)
            }
            61 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(Components.PRAYER_271))
                setVarbit(player, 3756, 6)
                sendStageDialog(player, stage)
            }
            62 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.BROTHER_BRACE_954)!!)
                sendStageDialog(player, stage)
            }
            63 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(Components.FRIENDS2_550))
                setVarbit(player, 3756, 9)
                sendStageDialog(player, stage)
            }
            64 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 10)
                player.interfaceManager.openTab(Component(Components.IGNORE2_551))
                player.interfaceManager.openTab(Component(Components.CLANJOIN_589))
                sendStageDialog(player, stage)
            }
            65 -> {
                hideTabs(player, login)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Repository.findNPC(NPCs.BROTHER_BRACE_954)!!)
                sendStageDialog(player, stage)
            }
            66 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Location.create(3122,3102), 75)
                sendStageDialog(player, stage)
            }
            67 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                registerHintIcon(player, Repository.findNPC(NPCs.MAGIC_INSTRUCTOR_946)!!)
                sendStageDialog(player, stage)
            }
            68 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                player.interfaceManager.openTab(Component(player.spellBookManager.spellBook))
                setVarbit(player, 3756, 7)
                sendStageDialog(player, stage)
            }
            69 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                setVarbit(player, 3756, 0)
                registerHintIcon(player, Repository.findNPC(NPCs.MAGIC_INSTRUCTOR_946)!!)
                sendStageDialog(player, stage)
            }
            70 -> {
                hideTabs(player, login)
                removeHintIcon(player)
                pointAtTarget(player)
                sendStageDialog(player, stage)
            }
            71 -> {
                removeHintIcon(player)
                setVarbit(player, 3756, 0) // Skippy's skip leaves from any step, a flashing tab's included
                player.interfaceManager.restoreTabs()
                player.interfaceManager.openInfoBars() // Skippy's skip lands here from before the run step: the run orb too
                registerHintIcon(player, Repository.findNPC(NPCs.MAGIC_INSTRUCTOR_946)!!)
                sendStageDialog(player, stage)
            }
        }
    }

    /** academy: running is taught at stage 25, in the Quest Guide's area; before it the run orb is not shown and the run buttons do nothing, as in 2009. */
    @JvmStatic fun runLocked(player: Player): Boolean =
        !getAttribute(player, "tutorial:complete", false) && getAttribute(player, "tutorial:stage", 0) < 25

    /** academy: equipping is taught at stage 46 (the dagger); before it nothing is worn, as OSRS's island has it. */
    @JvmStatic fun equipLocked(player: Player): Boolean =
        !player.isArtificial && !getAttribute(player, "tutorial:complete", false) && getAttribute(player, "tutorial:stage", 0) < 46

    /** Whether [player] prospected the brown rocks before the grey ones. */
    fun copperFirst(player: Player): Boolean = getAttribute(player, "tutorial:copper-first", false)

    /** academy: the island's anvil makes the dagger it teaches and nothing else. */
    @JvmStatic fun smithingLocked(player: Player, product: Int): Boolean =
        !player.isArtificial && !getAttribute(player, "tutorial:complete", false) && product != Items.BRONZE_DAGGER_1205

    /**
     * academy: the Magic Instructor's chickens, as in 2006: the first cast has no effect and the second lands and ends the
     * step. Whether [entity]'s cast at [victim] lands, or null where the usual roll says so.
     */
    @JvmStatic fun castLands(entity: Entity, victim: Entity): Boolean? {
        if (entity !is Player || victim !is NPC || victim.id != NPCs.CHICKEN_41 || getAttribute(entity, "tutorial:stage", 0) != 70) return null
        if (getAttribute(entity, "tutorial:splashed", false)) {
            reach(entity, 71)
            return true
        }
        setAttribute(entity, "/save:tutorial:splashed", true)
        sendStageDialog(entity)
        return false
    }

    @JvmStatic
    fun hideTabs(player: Player, login: Boolean)
    {
        val stage = getAttribute(player, "tutorial:stage", 0)
        if(login && player.interfaceManager.tabs.isNotEmpty())
            player.interfaceManager.removeTabs(*(0..13).toIntArray())

        if(stage > 2)
            player.interfaceManager.openTab(Component(Components.OPTIONS_261))
        if(stage > 5)
            player.interfaceManager.openTab(Component(Components.INVENTORY_149))
        if(stage > 10)
            player.interfaceManager.openTab(Component(Components.STATS_320))
        if(stage > 21)
            player.interfaceManager.openTab(Component(Components.MUSIC_V3_187))
        if(stage > 23)
            player.interfaceManager.openTab(Component(Components.EMOTES_464))
        if(stage > 27)
            player.interfaceManager.openTab(Component(Components.QUESTJOURNAL_V2_274))
        if(stage > 45)
            player.interfaceManager.openTab(Component(Components.WORNITEMS_387))
        if(stage > 46){
            var wepInter = player.getExtension<WeaponInterface>(WeaponInterface::class.java)
            if (wepInter == null) {
                wepInter = WeaponInterface(player)
                player.addExtension(WeaponInterface::class.java, wepInter)
            }
            if(stage > 49)
                player.interfaceManager.openTab(wepInter)
        }
        if(stage > 61)
            player.interfaceManager.openTab(Component(Components.PRAYER_271))
        if(stage > 63)
            player.interfaceManager.openTab(Component(Components.FRIENDS2_550))
        if(stage > 64){
            player.interfaceManager.openTab(Component(Components.IGNORE2_551))
            player.interfaceManager.openTab(Component(Components.CLANJOIN_589))
        }
        if(stage > 68)
            player.interfaceManager.openTab(Component(player.spellBookManager.spellBook))
    }

    private fun updateProgressBar(player: Player)
    {
        val stage = getAttribute(player, "tutorial:stage", 0)
        val percent = if(stage == 0) 0 else ((stage.toDouble() / 72.0) * 100.0).toInt() // the last step is leaving, which takes the bar away
        val barPercent = if(stage == 0) 0 else (((percent.toDouble() / 100.0) * 20.0).toInt() + 1)
        setVarp(player, 406, barPercent)
        setInterfaceText(player, "$percent% Done", 371, 1)
    }

    fun removeHintIcon(player: Player) {
        val slot = player.getAttribute("tutorial:hinticon", -1)
        if (slot < 0 || slot >= HintIconManager.MAXIMUM_SIZE) {
            return
        }
        player.removeAttribute("tutorial:hinticon")
        HintIconManager.removeHintIcon(player, slot)
    }

    /**
     * The steps that send the player to fight keep their arrow over what they fight, else over the nearest one that
     * nobody else fights: the one pointed at stays so until somebody else takes it.
     * https://www.youtube.com/watch?v=FGQ2BZrJIug
     */
    fun pointAtTarget(player: Player) {
        val id = when (getAttribute(player, "tutorial:stage", 0)) {
            51, 52, 54 -> NPCs.GIANT_RAT_86
            70 -> NPCs.CHICKEN_41
            else -> return
        }
        val slot = player.getAttribute("tutorial:hinticon", -1)
        val shown = if (slot < 0) null else player.hintIconManager.getIcon(slot)?.takeIf { it.targetType == 1 }?.index
        val taken = RegionManager.getLocalPlayers(player.location).filter { it !== player }.map { it.properties.combatPulse.getVictim() }
        val free = findLocalNPCs(player, intArrayOf(id)).filter { !it.isInvisible && !DeathTask.isDead(it) && it !in taken }
        val target = player.properties.combatPulse.getVictim()?.takeIf { it is NPC && it.id == id }
            ?: free.firstOrNull { it.index == shown }
            ?: free.minByOrNull { it.location.getDistance(player.location) }
        if (target != null && target.index == shown) return
        removeHintIcon(player)
        if (target != null) registerHintIcon(player, target)
    }

    private fun registerHintIcon(player: Player, node: Node)
    {
        setAttribute(player, "tutorial:hinticon", HintIconManager.registerHintIcon(player, node))
    }

    private fun registerHintIcon(player: Player, location: Location, height: Int)
    {
        setAttribute(player, "tutorial:hinticon", HintIconManager.registerHintIcon(player, location, 1, -1, player.hintIconManager.freeSlot(), height, 3))
    }
}
