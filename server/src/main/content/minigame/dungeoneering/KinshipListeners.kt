package content.minigame.dungeoneering

import content.area.daemonheim.Daemonheim
import content.area.daemonheim.DaemonheimEntrance
import content.system.groupfinder.Activities
import content.system.groupfinder.GroupFinderWindow
import content.skill.magic.TeleportMethod
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.event.TeleportEvent
import core.game.interaction.QueueStrength
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.END_DIALOGUE
import org.rs09.consts.Sounds

/**
 * Daemonheim's own people and the ring of kinship: the entrance's Climb-down ([Dungeoneering.climbDown]), the ring's
 * options, binding and unbinding, the tutor, Thok and the Rewards trader, and the party interfaces' clicks.
 */
class KinshipListeners : InteractionListener, InterfaceListener {
    override fun defineListeners() {
        if (Dg.locs.isEmpty()) return
        DaemonheimEntrance.enter = { p -> Dungeoneering.climbDown(p) }
        // the hall's barriers to the floor groups' rooms, where parties were found: the Group Finder's minigames
        // the hall's barriers to the waiting rooms (WaitingRooms); one that refuses its player opens the Group Finder instead
        DaemonheimEntrance.barrier = { p, group -> if (!WaitingRooms.pass(p, group)) GroupFinderWindow.open(p, Activities.MINIGAMES) }
        // a barrier is walked up to from its own side (601's are wall pieces, which the walk to an object never reached)
        setDest(IntType.SCENERY, Daemonheim.BARRIERS.keys.toIntArray(), "pass-through") { e, node ->
            WaitingRooms.of(Daemonheim.BARRIERS.getValue(node.id))?.let { r -> if (r.area.insideBorder(e.location)) r.inside else r.outside } ?: node.location
        }

        // the plain ring and its twelve class rings (KinshipClasses); 634's Customise for 601's Open journal
        val ring = intArrayOf(Dg.obj(Dungeon.RING_OF_KINSHIP)) + KinshipClasses.Kin.values().map { it.ring }
        on(ring, IntType.ITEM, "open party interface") { player, _ -> PartyPanel.open(player); true }
        on(ring, IntType.ITEM, "customise") { player, _ -> KinshipClasses.open(player); true }
        onUseWith(IntType.SCENERY, ring, Dg.loc(Provisions.FIRE)) { player, _, _ ->
            sendMessage(player, "Nothing interesting happens.")
            DaemonheimTasks.ringOnFire(player) // the Easy task Invisible Ink: the page says only that it must be a dungeon's fire
            true
        }
        on(ring, IntType.ITEM, "quick-switch") { player, _ -> KinshipClasses.quickSwitch(player); true }
        on(ring, IntType.ITEM, "teleport to daemonheim") { player, node -> teleport(player, node.asItem()); true }

        on(Binds.boundOf.keys.toIntArray(), IntType.ITEM, "bind") { player, node ->
            Binds.bind(player, node.asItem())?.let { sendMessage(player, it) }
            true
        }
        on(Binds.BOUND.toList().toIntArray(), IntType.ITEM, "destroy") { player, node ->
            player.dialogueInterpreter.sendDestroyItem(node.id, "The item will be unbound; you will have to bind it again.")
            addDialogueAction(player) { p, button -> if (button == 3) Binds.destroy(p, node.id) }
            true
        }

        on(TUTOR, IntType.NPC, "talk-to") { player, node -> openDialogue(player, TutorDialogue(), node as NPC); true }
        on(THOK, IntType.NPC, "talk-to") { player, node -> openDialogue(player, ThokDialogue(), node as NPC); true }
        on(TRADER, IntType.NPC, "talk-to") { player, node -> openDialogue(player, TraderDialogue(), node as NPC); true }
        on(TRADER, IntType.NPC, "shop") { player, _ -> Rewards.open(player); true }
        on(TRADER, IntType.NPC, "recharge") { player, node -> RewardItems.recharge(player, node as NPC); true }
        onUseWithWildcard(IntType.NPC, { _, with -> with == TRADER }) { player, _, _ ->
            sendNPCDialogue(player, TRADER, "No good! Take it away.", FacialExpression.WORRIED); true
        }
    }

    override fun defineInterfaceListeners() {
        on(PartyPanel.IFACE) { player, _, opcode, button, _, _ -> PartyPanel.click(player, button, opcode); true }
        on(FloorSelect.IFACE) { player, _, _, button, _, _ -> FloorSelect.click(player, button); true }
        on(ComplexitySelect.IFACE) { player, _, _, button, _, _ -> ComplexitySelect.click(player, button); true }
        on(EndScreen.IFACE) { player, _, opcode, button, _, _ -> EndScreen.click(player, button, opcode); true }
        onClose(EndScreen.IFACE) { player, _ -> EndScreen.closed(player); true }
        on(KinshipClasses.IFACE) { player, _, opcode, button, _, _ -> KinshipClasses.click(player, button, opcode); true }
        on(Rewards.IFACE) { player, _, _, button, _, _ -> Rewards.click(player, button); true }
        on(BindSetup.IFACE) { player, _, opcode, button, _, _ -> BindSetup.click(player, button, opcode); true }
    }

    companion object {
        /** The Rewards trader, the tutor and Thok: 601's 9711-9713. */
        val TRADER = Dg.npc(9711); val TUTOR = Dg.npc(9712); val THOK = Dg.npc(9713)
        /** 601's Dungeoneering cape, its trimmed copy and the hood (18508-18510). */
        val CAPE = Dg.obj(18508); val CAPE_T = Dg.obj(18509); val HOOD = Dg.obj(18510)
        const val CAPE_PRICE = 99_000
        /** The Dungeoneering master cape, 2010's at 120 (19 August; build 634's 19709), for 120,000 from Thok. */
        const val MASTER_CAPE = 20300
        const val MASTER_CAPE_PRICE = 120_000

        /** The ring's cast, 601's seq 13652: 300 client cycles, ten ticks, before the player lands. */
        const val TELEPORT_TICKS = 10

        /**
         * The ring's Teleport to Daemonheim (601's option, 12 April 2010): to the castle's front, by its bank, on 601's own
         * cast and arrival (seqs 13652 and 13654 with spots 2602 and 2603; the 2010 wiki: blocks falling about the player,
         * "the old teleportation sound"). Not from a dungeon, "over Level 20 Wilderness, or while in combat" (the wiki,
         * 2010-11; the zones' rule for a teleport holds the Wilderness one); once begun nothing stops it, a hit included.
         * The combat message is ours: the wiki quotes none.
         */
        fun teleport(p: Player, ring: Item) {
            if (Dungeon.of(p) != null) { sendMessage(p, "You can't teleport out of Daemonheim."); return }
            if (p.inCombat()) { sendMessage(p, "You can't teleport while you're in combat."); return }
            if (p.locks.isTeleportLocked || !p.zoneMonitor.teleport(1, ring)) return
            closeAllInterfaces(p)
            p.walkingQueue.reset()
            p.pulseManager.clear()
            lock(p, TELEPORT_TICKS)
            visualize(p, Dg.seq(13652), Dg.spot(2602))
            playGlobalAudio(p.location, Sounds.TELEPORT_ALL_200)
            queueScript(p, TELEPORT_TICKS, QueueStrength.SOFT) { _ ->
                p.properties.combatPulse.stop()
                core.api.teleport(p, Daemonheim.ENTRANCE_RETURN)
                visualize(p, Dg.seq(13654), Dg.spot(2603))
                unlock(p)
                p.dispatch(TeleportEvent(TeleportManager.TeleportType.NORMAL, TeleportMethod.JEWELRY, ring, Daemonheim.ENTRANCE_RETURN))
                stopExecuting(p)
            }
        }

        /**
         * The tutor's ring of kinship, for one who has none (nor a class's) carried, worn or banked: whether one was given.
         * Its classes are the player's, not the ring's: a new ring has them all (2011: "The ring will not lose its upgrade").
         */
        fun giveRing(p: Player): Boolean {
            if ((p.inventory.toArray() + p.equipment.toArray() + p.bank.toArray()).any { it != null && KinshipClasses.isRing(it.id) }) return false
            addItemOrDrop(p, Dg.obj(Dungeon.RING_OF_KINSHIP))
            return true
        }
    }
}

/** The tutor by the entrance: the ring of kinship, the way Daemonheim works, and the journals kept ([Journals]). The wiki quotes one line of his. */
class TutorDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> { npcl(FacialExpression.NEUTRAL, "Greetings, adventurer. I'm your contact for forming parties in Daemonheim."); stage = 1 }
            1 -> { options("What can I do here?", "I need a ring of kinship.", "Show me my journals.", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.NEUTRAL, "Below this castle lie the dungeons of Daemonheim. Bank everything but your ring of kinship before you go down: we cannot risk you taking items in or out of Daemonheim."); stage = 10 }
                2 -> if (!KinshipListeners.giveRing(p)) {
                    npcl(FacialExpression.NEUTRAL, "You already have one. Its party interface lets you form a party and pick your floor."); stage = 1
                } else {
                    npcl(FacialExpression.HAPPY, "Here you are. It ties you to your allies: use it to form a party, or to come back here."); stage = 1
                }
                3 -> { end(); Journals.open(p) }
                else -> { end(); stage = END_DIALOGUE }
            }
            10 -> { npcl(FacialExpression.NEUTRAL, "Each floor is built anew when you enter. Find the boss, kill it and climb its ladder; the deeper the floor and the more of it you explore, the more you learn."); stage = 1 }
        }
    }
}

/** Thok, who says he has mastered Dungeoneering and sells its cape at 99 (2010-2011 wiki: Thok, Master of Dungeoneering). */
class ThokDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> { npcl(FacialExpression.HAPPY, "Thok master of Dungeoneering! Thok best!"); stage = 1 }
            1 -> { options("Why don't you wear your cape?", "Can I buy a Dungeoneering cape?", "Can I buy a master cape?", "Daemonheim Tasks.", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.SAD, "No one believe Thok master Dungeoneering. So cape stay on stand."); stage = 1 }
                2 -> if (p.skills.getStaticLevel(Skills.DUNGEONEERING) < 99) {
                    npcl(FacialExpression.ANNOYED, "You not master! Come back when you have 99 Dungeoneering."); stage = 1
                } else { npcl(FacialExpression.HAPPY, "Cape cost ${"%,d".format(KinshipListeners.CAPE_PRICE)} coins. You want?"); stage = 20 }
                3 -> if (p.skills.getStaticLevel(Skills.DUNGEONEERING) < 120) {
                    npcl(FacialExpression.ANNOYED, "Master cape only for true master! Come back when you have 120 Dungeoneering."); stage = 1
                } else { npcl(FacialExpression.HAPPY, "You true master, like Thok! Master cape cost ${"%,d".format(KinshipListeners.MASTER_CAPE_PRICE)} coins. You want?"); stage = 30 }
                4 -> { npcl(FacialExpression.HAPPY, "Thok set tasks for Daemonheim! Do them, get aura. Thok best aura."); stage = 40 }
                else -> { end(); stage = END_DIALOGUE }
            }
            40 -> { options("Show me the tasks.", "I've finished a set.", "I'm owed experience.", "Never mind."); stage = 41 }
            41 -> {
                end(); stage = END_DIALOGUE
                when (buttonID) {
                    1 -> DaemonheimTasks.journal(p)
                    2 -> if (!DaemonheimTasks.claim(p)) sendNPCDialogue(p, KinshipListeners.THOK, if (DaemonheimTasks.aura(p) >= 4) "You have all of Thok's aura! Nothing more." else "You not finished! Do all ${DaemonheimTasks.SETS[DaemonheimTasks.aura(p)].lowercase()} tasks first.", FacialExpression.ANNOYED)
                    3 -> if (DaemonheimTasks.lamps(p).isEmpty()) sendNPCDialogue(p, KinshipListeners.THOK, "Thok owe you nothing.", FacialExpression.ANNOYED) else DaemonheimTasks.rubLamp(p)
                }
            }
            30 -> { options("Yes, please.", "No, thanks."); stage = 31 }
            31 -> {
                end(); stage = END_DIALOGUE
                if (buttonID != 1) return
                if (freeSlots(p) < 1) { sendMessage(p, "You need a free inventory space."); return }
                if (!removeItem(p, Item(995, KinshipListeners.MASTER_CAPE_PRICE))) { sendMessage(p, "You need ${"%,d".format(KinshipListeners.MASTER_CAPE_PRICE)} coins."); return }
                addItem(p, KinshipListeners.MASTER_CAPE) // one cape: it has no trimmed copy, nor (in 2010) a hood
            }
            20 -> { options("Yes, please.", "No, thanks."); stage = 21 }
            21 -> {
                end(); stage = END_DIALOGUE
                if (buttonID != 1) return
                if (freeSlots(p) < 2) { sendMessage(p, "You need two free inventory spaces."); return }
                if (!removeItem(p, Item(995, KinshipListeners.CAPE_PRICE))) { sendMessage(p, "You need ${"%,d".format(KinshipListeners.CAPE_PRICE)} coins."); return }
                // untrimmed whatever else is 99 (as remembered from play, and the wiki's trivia; its main text says trimmed then)
                addItem(p, KinshipListeners.CAPE); addItem(p, KinshipListeners.HOOD)
            }
        }
    }
}

/** The Rewards trader (the wiki's 2010 page: "They called me Ma...", tokens only, "No good! Take it away."); his shop is [Rewards]. */
class TraderDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> { npcl(FacialExpression.WORRIED, "Oh! H-hello. Are you here to trade your tokens?"); stage = 1 }
            1 -> { options("What's your name?", "What can I buy?", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { npcl(FacialExpression.WORRIED, "They called me Ma..."); stage = 3 }
                2 -> { end(); stage = END_DIALOGUE; Rewards.open(p) }
                else -> { end(); stage = END_DIALOGUE }
            }
            3 -> { playerl(FacialExpression.HALF_GUILTY, "Ma... Maverick? Marvin? Marmaduke?"); stage = 4 }
            4 -> { npcl(FacialExpression.WORRIED, "Never mind. Did you want to trade?"); stage = 1 }
        }
    }
}
