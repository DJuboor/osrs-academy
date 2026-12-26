package content.quest.landofthegoblins

import content.data.Quests
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ATTR_ASKED_CRYPT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ATTR_DOOR_OPEN
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ATTR_TEST
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.COMPLETE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.CRYPT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.GRUBFOOT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.IN_CAVE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.IN_TEMPLE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.MACHINE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.OLDAK
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.PORTAL
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.RECIPE
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.REFUSED
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.STRONGBONES
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.Tribe
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ZANIK
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ZANIK_FREE
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.MovementPulse
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.NPCs

class LotgListeners : InteractionListener, InterfaceListener {

    companion object {
        /** Oldak in his lab while this quest is under way; false otherwise (Another Slice of H.A.M.'s Oldak then talks). */
        @JvmStatic fun oldak(player: core.game.node.entity.player.Player, npc: NPC): Boolean {
            val st = LandOfTheGoblins.stage(player)
            val dialogue = when {
                YubiuskArea.YUBIUSK.insideBorder(player.location) -> OldakYubiuskDialogue()
                st == MACHINE && player.location.withinDistance(LandOfTheGoblins.FUNGUS_RING, 10) -> OldakMachineDialogue()
                st > 0 && st < LandOfTheGoblins.COMPLETE -> OldakLotgDialogue()
                else -> return false
            }
            DialogueLabeller.open(player, dialogue, npc)
            return true
        }
        const val ATTR_HEMENSTER = "lotg:hemenster"
        const val RELAY = 624
        const val SELECT_GOBLIN = 625
        private val TARGET = intArrayOf(9, 4, 1)            // power in proportion to each ring's area: radii 3, 2, 1
        private val RING_NAME = arrayOf("outer", "second", "inner")
        private val GRAVES = intArrayOf(27283, 27284, 27285, 27286, 27287)   // SW, SE, NW, NE, N
        private val PRIEST_NAMES = arrayOf("Snothead", "Snailfeet", "Mosschin", "Redeyes", "Strongbones")
        val FIGHTERS = intArrayOf(6469, 6470, 6471, 6472, 6473)
        val TALKERS = intArrayOf(6474, 6475, 6476, 6477, 6478)
        val BONES = intArrayOf(11802, 11803, 11804, 11805, 11806)
        val GOBLIN_CAVE = ZoneBorders(2560, 9792, 2623, 9855)
        val HEMENSTER = ZoneBorders(2625, 3410, 2645, 3450)

        fun anyGoblinMail(player: Player): Int? =
            (intArrayOf(LandOfTheGoblins.GOBLIN_MAIL) + LandOfTheGoblins.COLOURED_MAIL).firstOrNull { it != LandOfTheGoblins.WHITE_MAIL && inInventory(player, it) }

        /** Aggie strips the dye: the mail, the fish and five coins for white goblin mail. */
        fun bleachMail(player: Player) {
            val mail = anyGoblinMail(player) ?: return
            if (removeItem(player, mail) && removeItem(player, LandOfTheGoblins.WHITEFISH) && removeItem(player, Item(LandOfTheGoblins.COINS, 5)))
                addItemOrDrop(player, LandOfTheGoblins.WHITE_MAIL)
        }

        fun sellSphere(player: Player, sphere: Int) {
            if (!(inInventory(player, LandOfTheGoblins.LAW_RUNE, 2) && inInventory(player, LandOfTheGoblins.MOLTEN_GLASS))) {
                sendNPCDialogue(player, OLDAK, "I'll need two law runes and a piece of molten glass to make a sphere.")
                return
            }
            if (removeItem(player, Item(LandOfTheGoblins.LAW_RUNE, 2)) && removeItem(player, LandOfTheGoblins.MOLTEN_GLASS)) addItemOrDrop(player, sphere)
        }

        fun teleportWithZanik(player: Player) {
            LandOfTheGoblins.setStage(player, IN_CAVE)
            teleport(player, LandOfTheGoblins.GOBLIN_CAVE_ARRIVAL, TeleportManager.TeleportType.NORMAL)
            runTask(player, 5) { if (LandOfTheGoblins.stage(player) == IN_CAVE) LotgCompanion.summon(player, ZANIK) }
        }

        fun zanikEntersTemple(player: Player) {
            LotgCompanion.dismiss(player, ZANIK)
            LandOfTheGoblins.setStage(player, REFUSED)
        }

        fun enterTemple(player: Player) {
            if (!LandOfTheGoblins.wearingOnlyGoblinMail(player)) {
                LandOfTheGoblins.revert(player)
                return
            }
            LandOfTheGoblins.setStage(player, IN_TEMPLE)
            teleport(player, LandOfTheGoblins.TEMPLE_ARRIVAL)
        }

        fun zanikTeleportsOut(player: Player, npc: NPC) {
            if (!removeItem(player, LandOfTheGoblins.DORGESH_KAAN_SPHERE)) return
            visualize(npc, Animation(7095), core.game.world.update.flag.context.Graphics(1284))   // academy: the sphere's break; ids guessed
            LandOfTheGoblins.setStage(player, ZANIK_FREE)
        }

        fun fadeAway(player: Player, npc: NPC) {
            npc.clear()
            removeAttribute(player, "lotg:priest")
        }

        /** Throw a player out to the guards before the temple stairs. */
        fun throwOut(player: Player, message: String = "You are caught and thrown out of the goblin temple.") {
            LandOfTheGoblins.revert(player, null)
            teleport(player, LandOfTheGoblins.GUARDS_TILE)
            sendMessage(player, message)
        }

        /** The Hemenster gate for a past contest winner after a whitefish (Fishing Contest's GateInteraction asks first). */
        @JvmStatic fun hemensterGate(player: Player, gate: Scenery): Boolean {
            if (!isQuestComplete(player, Quests.FISHING_CONTEST) || getVarbit(player, LandOfTheGoblins.VB_KNOW_FISH) != 1) return false
            if (getAttribute(player, ATTR_HEMENSTER, false)) {
                handleAutowalkDoor(player, gate)
                return true
            }
            val morris = findLocalNPC(player, 227) ?: return false
            DialogueLabeller.open(player, MorrisWhitefishDialogue(), morris)
            return true
        }

        /** A Hemenster fishing spot with slimy eels for bait catches the whitefish (Fishing Contest's FishingSpotInteraction asks first). */
        @JvmStatic fun fishWhitefish(player: Player, spot: NPC): Boolean {
            if (getVarbit(player, LandOfTheGoblins.VB_KNOW_FISH) != 1 || !getAttribute(player, ATTR_HEMENSTER, false) || !HEMENSTER.insideBorder(player.location)) return false
            if (!inInventory(player, 307)) { sendMessage(player, "You need a fishing rod to fish here."); return true }
            if (!inInventory(player, LandOfTheGoblins.SLIMY_EEL)) { sendMessage(player, "You have run out of slimy eels."); return true }
            if (getStatLevel(player, Skills.FISHING) < 40) { sendMessage(player, "You need a Fishing level of 40 to catch a Hemenster whitefish."); return true }
            player.pulseManager.run(object : MovementPulse(player, spot, Pathfinder.SMART) {
                override fun pulse(): Boolean {
                    player.faceLocation(spot.location)
                    player.pulseManager.run(object : Pulse(1, player) {
                        var ticks = 0
                        override fun pulse(): Boolean {
                            if (!inInventory(player, LandOfTheGoblins.SLIMY_EEL)) { sendMessage(player, "You have run out of slimy eels."); return true }
                            if (ticks++ % 4 == 0) animate(player, 622)
                            if (ticks > 3 && RandomFunction.random(100) < 20 + getStatLevel(player, Skills.FISHING) / 2) {
                                if (removeItem(player, LandOfTheGoblins.SLIMY_EEL)) {
                                    addItemOrDrop(player, LandOfTheGoblins.WHITEFISH)
                                    sendMessage(player, "You catch a Hemenster whitefish.")
                                }
                                return true
                            }
                            return false
                        }
                        override fun stop() { super.stop(); player.animator.reset() }
                    })
                    return true
                }
            })
            return true
        }
    }

    override fun defineListeners() {
        // --- People ---
        on(intArrayOf(LandOfTheGoblins.GRUBFOOT_WAITING, GRUBFOOT), IntType.NPC, "talk-to") { player, node ->
            if (LotgCompanion.isCompanion(node) && LotgCompanion.ownerOf(node) != player) return@on true
            DialogueLabeller.open(player, GrubfootLotgDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(LandOfTheGoblins.ZANIK_LAB, ZANIK, LandOfTheGoblins.ZANIK_MACHINE), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (LotgCompanion.isCompanion(npc) && LotgCompanion.ownerOf(npc) != player) return@on true
            val s = LandOfTheGoblins.stage(player)
            val dialogue = when {
                npc.id == LandOfTheGoblins.ZANIK_MACHINE || (s == MACHINE && player.location.withinDistance(LandOfTheGoblins.FUNGUS_RING, 10)) -> ZanikMachineDialogue()
                player.location.z == 1 && YubiuskArea.YUBIUSK.insideBorder(player.location) -> ZanikYubiuskDialogue()
                GOBLIN_CAVE.insideBorder(player.location) -> ZanikCaveDialogue()
                else -> ZanikLabDialogue()
            }
            DialogueLabeller.open(player, dialogue, npc)
            return@on true
        }
        on(LandOfTheGoblins.ZANIK_PRISON, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ZanikPrisonDialogue(), node as NPC)
            return@on true
        }
        // Oldak in his Dorgesh-Kaan lab (6392) talks through Another Slice of H.A.M. (SliceListeners), which asks oldak() first
        on(intArrayOf(LandOfTheGoblins.OLDAK_LAB, LandOfTheGoblins.OLDAK_MACHINE), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            val dialogue = when {
                npc.id == LandOfTheGoblins.OLDAK_MACHINE -> OldakMachineDialogue()
                YubiuskArea.YUBIUSK.insideBorder(player.location) -> OldakYubiuskDialogue()
                LandOfTheGoblins.stage(player) == MACHINE && player.location.withinDistance(LandOfTheGoblins.FUNGUS_RING, 10) -> OldakMachineDialogue()
                else -> OldakLotgDialogue()
            }
            DialogueLabeller.open(player, dialogue, npc)
            return@on true
        }
        on(intArrayOf(LandOfTheGoblins.GOBLIN_GUARD_1, LandOfTheGoblins.GOBLIN_GUARD_2), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GoblinGuardsDialogue(), node as NPC)
            return@on true
        }
        on(LandOfTheGoblins.TEMPLE_GOBLINS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TempleGoblinDialogue(), node as NPC)
            return@on true
        }
        on(LandOfTheGoblins.HIGH_PRIEST, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, HighPriestDialogue(), node as NPC)
            return@on true
        }
        on(Tribe.values().map { it.priest }.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TribePriestDialogue(Tribe.forPriest(node.id)!!), node as NPC)
            return@on true
        }
        on(Tribe.values().map { it.guard }.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            val tribe = Tribe.forGuard(node.id)!!
            if (LandOfTheGoblins.admitted(player, tribe)) sendNPCDialogue(player, node.id, "Pass, ${LandOfTheGoblins.brotherSister(player)}!")
            else sendNPCDialogue(player, node.id, "You go away! Only ${tribe.tribe} tribe come in here!", FacialExpression.ANGRY)
            return@on true
        }
        on(Tribe.values().map { it.priest }.toIntArray(), IntType.NPC, "pickpocket") { player, node ->
            pickpocketKey(player, node as NPC, Tribe.forPriest(node.id)!!)
            return@on true
        }
        on(TALKERS, IntType.NPC, "talk-to") { player, node ->
            if (getAttribute<NPC?>(player, "lotg:priest", null) != node) return@on true
            DialogueLabeller.open(player, DeadPriestDialogue(TALKERS.indexOf(node.id)), node as NPC)
            return@on true
        }

        // --- The temple ---
        on(27543, IntType.SCENERY, "climb-down") { player, _ ->
            val guard = findLocalNPC(player, LandOfTheGoblins.GOBLIN_GUARD_2) ?: findLocalNPC(player, LandOfTheGoblins.GOBLIN_GUARD_1)
            if (guard == null) { sendMessage(player, "Halt intruder!"); return@on true }
            DialogueLabeller.open(player, GoblinGuardsDialogue(), guard)
            return@on true
        }
        on(27332, IntType.SCENERY, "open") { player, _ ->
            teleport(player, LandOfTheGoblins.GUARDS_TILE)
            return@on true
        }
        on(27333, IntType.SCENERY, "open") { player, _ ->
            val s = LandOfTheGoblins.stage(player)
            when {
                getAttribute(player, ATTR_DOOR_OPEN, false) -> enterCrypt(player)
                s < ZANIK_FREE -> sendMessage(player, "You should find Zanik before you explore beyond that door.")
                !LandOfTheGoblins.haveAllKeys(player) -> sendMessage(player, "The door is locked by six locks.")
                else -> {
                    LandOfTheGoblins.KEYS.forEach { removeItem(player, it) }
                    setAttribute(player, ATTR_DOOR_OPEN, true)
                    LandOfTheGoblins.setStage(player, CRYPT)
                    sendMessage(player, "The centre of the door recesses inwards, rotates, and the door begins retracting upwards.")
                    sendMessage(player, "The door opens.")
                    enterCrypt(player)
                }
            }
            return@on true
        }
        on(27560, IntType.SCENERY, "open") { player, _ ->
            if (LandOfTheGoblins.isGoblin(player)) teleport(player, LandOfTheGoblins.CRYPT_DOOR_OUTSIDE) else throwOut(player)
            return@on true
        }
        on(27305, IntType.SCENERY, "search") { player, _ ->
            if (LandOfTheGoblins.stage(player) == IN_TEMPLE && !inInventory(player, LandOfTheGoblins.DORGESH_KAAN_SPHERE)) {
                addItemOrDrop(player, LandOfTheGoblins.DORGESH_KAAN_SPHERE)
                setVarbit(player, LandOfTheGoblins.VB_FOUND_SPHERE, 1, true)
                sendMessage(player, "You find Oldak's Marvellous Moving-Over-Distance Sphere.")
            } else sendMessage(player, "You find nothing of interest.")
            return@on true
        }
        on(27525, IntType.SCENERY, "talk-through") { player, _ ->
            val zanik = findLocalNPC(player, LandOfTheGoblins.ZANIK_PRISON)
            if (LandOfTheGoblins.stage(player) == IN_TEMPLE && zanik != null) DialogueLabeller.open(player, ZanikPrisonDialogue(), zanik)
            else sendMessage(player, "There is no one in the cell.")
            return@on true
        }
        on(GRAVES, IntType.SCENERY, "say-name") { player, node ->
            sayName(player, node as Scenery)
            return@on true
        }

        // --- The fungus ring, the machine and Yu'biusk ---
        on(intArrayOf(27563, 27320), IntType.SCENERY, "adjust") { player, _ ->
            val s = LandOfTheGoblins.stage(player)
            if (s == PORTAL) { LotgYubiusk.arrive(player); return@on true }   // the portal still holds
            if (s != MACHINE) { sendMessage(player, "Nothing interesting happens."); return@on true }
            if (!getAttribute(player, "/save:lotg:machine-explained", false)) {
                val oldak = findLocalNPC(player, LandOfTheGoblins.OLDAK_MACHINE)
                if (oldak != null) { DialogueLabeller.open(player, OldakMachineDialogue(), oldak); return@on true }
            }
            LandOfTheGoblins.VB_POWER.forEach { setVarbit(player, it, getVarbit(player, it)) }
            openInterface(player, RELAY)
            return@on true
        }
        on(27654, IntType.SCENERY, "open") { player, _ ->
            if (LandOfTheGoblins.stage(player) == PORTAL) LotgYubiusk.openBox(player)
            else sendMessage(player, "The box won't open.")
            return@on true
        }

        // --- Items ---
        on(LandOfTheGoblins.GOBLIN_POTION, IntType.ITEM, "drink") { player, node ->
            drinkPotion(player, node as Item)
            return@on true
        }
        // the Dorgesh-Kaan and Goblin Village spheres break through Another Slice of H.A.M.'s listener
        on(LandOfTheGoblins.PLAIN_OF_MUD_SPHERE, IntType.ITEM, "break") { player, node -> breakSphere(player, node as Item, LandOfTheGoblins.GOBLIN_CAVE_ARRIVAL) }
    }

    override fun defineInterfaceListeners() {
        on(RELAY) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                21, 23, 25 -> adjustRing(player, (buttonID - 21) / 2, 1)
                22, 24, 26 -> adjustRing(player, (buttonID - 22) / 2, -1)
                69 -> { closeInterface(player); activate(player) }
            }
            return@on true
        }
        on(SELECT_GOBLIN) { player, _, _, buttonID, _, _ ->
            when (buttonID) {
                70, 73, 76, 79, 82, 85 -> setAttribute(player, "lotg:form", 1 + (buttonID - 70) / 3)
                106 -> {
                    closeInterface(player)
                    LandOfTheGoblins.becomeGoblin(player, getAttribute(player, "lotg:form", 1))
                    sendMessage(player, "You turn into a goblin.")
                }
            }
            return@on true
        }
    }

    private fun adjustRing(player: Player, ring: Int, by: Int) {
        val vb = LandOfTheGoblins.VB_POWER[ring]
        setVarbit(player, vb, (getVarbit(player, vb) + by).coerceIn(0, 15), true)
    }

    /** Oldak activates the fungus ring: the ring drawing most power for its area overloads unless all three are right. */
    private fun activate(player: Player) {
        val power = LandOfTheGoblins.VB_POWER.map { getVarbit(player, it) }
        sendMessage(player, "Oldak activates the fairy ring.")
        if (power == TARGET.toList()) {
            sendNPCDialogue(player, ZANIK, "Oldak! It's working!", FacialExpression.HAPPY)
            sendMessage(player, "A portal opens.")
            LandOfTheGoblins.setStage(player, PORTAL)
            runTask(player, 3) { LotgYubiusk.arrive(player) }
            return
        }
        val worst = (0..2).maxByOrNull { power[it].toDouble() / TARGET[it] }!!
        sendNPCDialogue(player, OLDAK, "The ${RING_NAME[worst]} ring overloaded. You'll need to decrease power to that one, or increase power to one of the other two.")
    }

    private fun pickpocketKey(player: Player, npc: NPC, tribe: Tribe) {
        if (LandOfTheGoblins.stage(player) < IN_TEMPLE || getAttribute(player, ATTR_DOOR_OPEN, false) || inInventory(player, tribe.key)) {
            sendMessage(player, "You find nothing of interest in the priest's pockets.")
            return
        }
        if (getStatLevel(player, Skills.THIEVING) < 45) { sendMessage(player, "You need a Thieving level of 45 to pick the priest's pocket."); return }
        animate(player, 881)
        if (RandomFunction.random(100) < 40 + getStatLevel(player, Skills.THIEVING) / 2) {
            addItemOrDrop(player, tribe.key)
            sendMessage(player, "You steal a strange key from the priest's pocket.")
        } else {
            sendMessage(player, "You fail to pick the priest's pocket.")
            npc.face(player)
            stun(player, 4)
        }
    }

    private fun enterCrypt(player: Player) {
        teleport(player, LandOfTheGoblins.CRYPT_ARRIVAL)
    }

    /** Say a high priest's name over a grave: the right name over the right grave, in order, raises him. */
    private fun sayName(player: Player, grave: Scenery) {
        val index = GRAVES.indexOf(grave.id)
        if (LandOfTheGoblins.stage(player) < CRYPT) return
        player.dialogueInterpreter.sendOptions("Select an Option", *PRIEST_NAMES)
        addDialogueAction(player) { p, button ->
            val said = button - 2
            if (said !in PRIEST_NAMES.indices) return@addDialogueAction
            sendPlayerDialogue(p, "${PRIEST_NAMES[said]}!")
            val s = LandOfTheGoblins.stage(p)
            val known = s >= CRYPT + index
            if (said != index || !known || getAttribute<NPC?>(p, "lotg:priest", null)?.isActive == true) {
                sendMessage(p, "Nothing happens.")
                return@addDialogueAction
            }
            sendMessage(p, "An undead goblin priest rises from the grave...")
            val priest = NPC(FIGHTERS[index], grave.location.transform(0, -1, 0))
            priest.setAttribute("lotg:owner", p)
            priest.isRespawn = false
            priest.init()
            setAttribute(p, "lotg:priest", priest)
            priest.attack(p)
        }
    }

    private fun drinkPotion(player: Player, item: Item) {
        val underground = GOBLIN_CAVE.insideBorder(player.location) || LandOfTheGoblins.TEMPLE.insideBorder(player.location) || LandOfTheGoblins.CRYPT_AREA.insideBorder(player.location)
        if (!underground) { sendMessage(player, "The potion would wear off at once in direct sunlight."); return }
        if (!LandOfTheGoblins.wearingOnlyGoblinMail(player)) { sendMessage(player, "You should take off anything a goblin wouldn't wear before you drink this."); return }
        if (player.familiarManager.hasFamiliar()) { sendMessage(player, "Your follower would give you away."); return }
        val dose = LandOfTheGoblins.GOBLIN_POTION.indexOf(item.id)
        val next = if (dose == 3) 229 else LandOfTheGoblins.GOBLIN_POTION[dose + 1]
        if (!removeItem(player, item.id)) return
        addItemOrDrop(player, next)
        animate(player, 829)
        sendMessage(player, "You drink some goblin transmogrification potion.")
        val left = 3 - dose
        sendMessage(player, if (left > 0) "You have $left dose${if (left > 1) "s" else ""} of goblin transmogrification potion left." else "You have finished your goblin transmogrification potion.")
        setAttribute(player, "lotg:form", 1)
        openInterface(player, SELECT_GOBLIN)
    }

    private fun breakSphere(player: Player, item: Item, to: Location): Boolean {
        if (!removeItem(player, item.id)) return true
        sendMessage(player, "You break the sphere.")
        teleport(player, to, TeleportManager.TeleportType.NORMAL)
        return true
    }
}

/** Grubfoot and Zanik following the player: a private NPC each, gone when the player walks off or logs out. */
class LotgCompanion(id: Int, location: Location, val owner: Player) : NPC(id, location) {
    companion object {
        private fun key(id: Int) = "lotg:companion:$id"
        fun of(player: Player, id: Int): LotgCompanion? = getAttribute<LotgCompanion?>(player, key(id), null)?.takeIf { it.isActive }
        fun isCompanion(node: core.game.node.Node) = node is LotgCompanion
        fun ownerOf(node: core.game.node.Node) = (node as? LotgCompanion)?.owner

        fun summon(player: Player, id: Int) {
            of(player, id)?.let { it.follow(); return }
            val npc = LotgCompanion(id, player.location.transform(0, 1, 0), player)
            npc.isRespawn = false
            npc.init()
            npc.follow()
            setAttribute(player, key(id), npc)
            registerLogoutListener(player, key(id)) { p -> dismiss(p, id) }
            LandOfTheGoblins.quest(player).updateVarps(player)
        }

        fun dismiss(player: Player, id: Int) {
            of(player, id)?.clear()
            removeAttribute(player, key(id))
            LandOfTheGoblins.quest(player).updateVarps(player)
        }

        private val COUNCIL = intArrayOf(NPCs.UR_ZEK_5770, NPCs.UR_VASS_5771, NPCs.UR_TAAL_5772, NPCs.UR_MEG_5773)

        /** Talk-to on [npc], one of Dorgesh-Kaan's people, with Grubfoot along on his way to Zanik: what they make of him; whether it was. */
        fun talk(player: Player, npc: NPC): Boolean {
            if (LandOfTheGoblins.stage(player) != LandOfTheGoblins.STARTED || !LandOfTheGoblins.DORGESH_KAAN_CITY.insideBorder(npc.location)) return false
            if (of(player, GRUBFOOT)?.location?.withinDistance(npc.location, 10) != true) return false
            val label = when {
                npc.id in COUNCIL -> "council"
                npc.name == "Guard" -> "guard" + RandomFunction.random(1, 4)
                npc.name == "Cave goblin" -> "citizen" + RandomFunction.random(1, 4)
                else -> return false
            }
            DialogueLabeller.open(player, GrubfootInCityDialogue(label), npc)
            return true
        }

        /** Grubfoot breaks Oldak's sphere and goes home to Goblin Village. */
        fun sendHome(player: Player) {
            of(player, GRUBFOOT)?.let { visualize(it, Animation(7095), core.game.world.update.flag.context.Graphics(1284)) }   // academy: ids guessed
            runTask(player, 2) { dismiss(player, GRUBFOOT) }
        }
    }

    private var greetedCity = false

    fun follow() {
        pulseManager.run(object : MovementPulse(this, owner, core.game.interaction.DestinationFlag.FOLLOW_ENTITY) {
            override fun pulse(): Boolean = false
        })
    }

    override fun tick() {
        super.tick()
        if (!owner.isActive || getAttribute<LotgCompanion?>(owner, "lotg:companion:$id", null) != this) { clear(); return }
        if (location.z != owner.location.z || !location.withinDistance(owner.location, 14)) {
            // between the mines and the city Grubfoot goes where his escort goes: the city's gate and stairs move the
            // player far in one step, and he was left behind at the gate (Zanik then sent the player back for him)
            if (id == GRUBFOOT && (LandOfTheGoblins.DORGESH_KAAN_CITY.insideBorder(owner.location) || LandOfTheGoblins.DORGESH_MINES.insideBorder(owner.location))) {
                properties.teleportLocation = owner.location
                follow()
                return
            }
            if (id == GRUBFOOT) sendNPCDialogue(owner, GRUBFOOT, "I want go into Dorgesh-city, not go that way. I meet you back at Dorgesh-mines.")
            dismiss(owner, id)
            return
        }
        if (id == GRUBFOOT && !greetedCity && owner.dialogueInterpreter.dialogue == null && LandOfTheGoblins.DORGESH_KAAN_CITY.insideBorder(location)) {
            greetedCity = true
            openDialogue(owner, GrubfootLotgDialogue("city"), this) // not DialogueLabeller.open, which would stop him following
        }
    }
}

/** The five dead high priests: no combat experience (the skoblins come back forever), their bones, and their talk after. */
class DeadPriestBehavior : NPCBehavior(*LotgListeners.FIGHTERS) {
    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = 0.0
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean =
        attacker == self.getAttribute<Player?>("lotg:owner", null)
    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (attacker is Player) LandOfTheGoblins.revert(attacker)   // fighting is too strenuous for the disguise
    }
    override fun onCreation(self: NPC) {
        if (self.id == 6473) repeat(4) { summonSkoblin(self) }
    }
    override fun tick(self: NPC): Boolean {
        val owner = self.getAttribute<Player?>("lotg:owner", null)
        if (owner == null || !owner.isActive || !LandOfTheGoblins.CRYPT_AREA.insideBorder(owner.location)) { self.clear(); return true }
        if (self.id == 6473 && self.getAttribute("lotg:skoblins", 0) < 4) summonSkoblin(self)
        return true
    }
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.clear()
        drops.add(Item(LotgListeners.BONES[LotgListeners.FIGHTERS.indexOf(self.id)]))
    }
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = self.getAttribute<Player?>("lotg:owner", null) ?: return
        val index = LotgListeners.FIGHTERS.indexOf(self.id)
        self.getAttribute<List<NPC>?>("lotg:skoblin-list", null)?.forEach { it.clear() }
        val ghost = NPC.create(LotgListeners.TALKERS[index], self.location)
        ghost.isRespawn = false
        ghost.init()
        setAttribute(player, "lotg:priest", ghost)
        DialogueLabeller.open(player, DeadPriestDialogue(index), ghost)
    }

    private fun summonSkoblin(self: NPC) {
        val owner = self.getAttribute<Player?>("lotg:owner", null) ?: return
        val skoblin = NPC.create(LandOfTheGoblins.SKOBLIN, self.location.transform(RandomFunction.random(-2, 3), RandomFunction.random(-2, 3), 0))
        skoblin.isRespawn = false
        skoblin.setAttribute("lotg:owner", owner)
        skoblin.setAttribute("lotg:summoner", self)
        skoblin.init()
        skoblin.attack(owner)
        self.setAttribute("lotg:skoblins", self.getAttribute("lotg:skoblins", 0) + 1)
        val list = self.getAttribute<ArrayList<NPC>?>("lotg:skoblin-list", null) ?: ArrayList<NPC>().also { self.setAttribute("lotg:skoblin-list", it) }
        list.add(skoblin)
    }
}

/** Strongbones's skoblins: no experience, and each one killed is replaced. */
class SkoblinBehavior : NPCBehavior(LandOfTheGoblins.SKOBLIN) {
    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = 0.0
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val summoner = self.getAttribute<NPC?>("lotg:summoner", null) ?: return
        summoner.setAttribute("lotg:skoblins", (summoner.getAttribute("lotg:skoblins", 1) - 1).coerceAtLeast(0))
    }
    override fun tick(self: NPC): Boolean {
        val summoner = self.getAttribute<NPC?>("lotg:summoner", null)
        if (summoner == null || !summoner.isActive) self.clear()
        return true
    }
}

/** The preacher at the altar, expounding the word of the Big High War God (23 lines, in a loop). */
class PreacherBehavior : NPCBehavior(LandOfTheGoblins.PREACHER) {
    private val sermon = arrayOf("You goblins listen!", "This is what Big High War God say:", "Slay enemies of Big High War God!", "Enemies must die!",
        "Not to run from battle!", "Cowards must die!", "Not to show mercy!", "Merciful must die!", "Not to doubt Big High War God!", "Doubters must die!",
        "Not to make own plans!", "Thinkers must die!", "In beginning, goblins weak.", "Big High War God make us strong!",
        "In beginning, goblins have no commander.", "Big High War God send commander!", "In time of great war...", "He send commander to lead us.",
        "Now we have no commander.", "But some day he send new commander!", "New commander lead goblins to victory!", "Goblins conquer all of world!",
        "Then Big High War God return!")
    override fun tick(self: NPC): Boolean {
        val t = self.getAttribute("lotg:sermon-tick", 0) + 1
        self.setAttribute("lotg:sermon-tick", t)
        if (t % 5 == 0) sendChat(self, sermon[(t / 5) % sermon.size])
        return true
    }
}

/** The goblin cave, the temple and the crypt: the disguise holds only here, and only goblins may be in the temple. */
class LotgUndergroundArea : core.api.MapArea {
    override fun defineAreaBorders() = arrayOf(LotgListeners.GOBLIN_CAVE, LandOfTheGoblins.TEMPLE, LandOfTheGoblins.CRYPT_AREA)
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity !is Player) return
        if (logout) { LandOfTheGoblins.revert(entity, null); return }
        val l = entity.location
        if (!(LotgListeners.GOBLIN_CAVE.insideBorder(l) || LandOfTheGoblins.TEMPLE.insideBorder(l) || LandOfTheGoblins.CRYPT_AREA.insideBorder(l)))
            LandOfTheGoblins.revert(entity)
    }
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (LandOfTheGoblins.isGoblin(player) && !LandOfTheGoblins.wearingOnlyGoblinMail(player)) {
            LandOfTheGoblins.revert(player)
            if (!LotgListeners.GOBLIN_CAVE.insideBorder(location)) LotgListeners.throwOut(player)
            return
        }
        if (!LandOfTheGoblins.TEMPLE.insideBorder(location)) return
        if (!LandOfTheGoblins.isGoblin(player)) {
            findLocalNPCs(player, LandOfTheGoblins.TEMPLE_GOBLINS, 8).firstOrNull()?.let { sendChat(it, "Halt intruder!") }
            LotgListeners.throwOut(player)
            return
        }
        val tribe = Tribe.at(location) ?: return
        if (LandOfTheGoblins.admitted(player, tribe)) return
        val guard = findLocalNPC(player, tribe.guard)
        if (Tribe.at(lastLocation) == tribe) {
            teleport(player, tribe.outside)
            sendMessage(player, "You are thrown out of the ${tribe.tribe} enclave.")
        } else {
            teleport(player, lastLocation)
            if (guard != null) sendChat(guard, "You go away! Only ${tribe.tribe} tribe come in here!")
        }
    }
}
