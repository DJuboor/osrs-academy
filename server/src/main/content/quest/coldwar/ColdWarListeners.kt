package content.quest.coldwar

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.coldwar.ColdWarIds as Ids
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Components

/** Getting about: Larry's own boat or his teleport to the iceberg. */
object ColdWarTravel {
    fun toIceberg(player: Player, byBoat: Boolean) {
        closeDialogue(player)
        if (byBoat) ColdWarBoatListener.travel(player, true) else ColdWarDialogues.fadeTo(player, Ids.ICEBERG_LANDING)
    }
}

/** The quest's items: the cowbell, the bongos, the suit, the book and the reports. */
object ColdWarItems {
    /** The crafting table's clockwork penguin, once Larry has handed over his book. */
    @JvmStatic
    fun canMakeSuit(player: Player) = ColdWar.stage(player) >= ColdWar.MAKE_SUIT || ColdWar.complete(player)

    /** Steal-cowbell on a dairy cow, called first by the cows' own handler; false leaves the old refusal to it. */
    @JvmStatic
    fun stealCowbell(player: Player, cow: Scenery): Boolean {
        if (ColdWar.stage(player) == 0) return false
        if (cow.id == Ids.ZANARIS_COW) {
            openDialogue(player, ZanarisCowDialogue(), NPC(COW_HEAD))
            return true
        }
        if (freeSlots(player) == 0) {
            sendMessage(player, "You don't have enough inventory space.")
            return true
        }
        lock(player, 3)
        animate(player, Ids.ANIM_STEAL)
        if (RandomFunction.random(100) < 50 + getStatLevel(player, Skills.THIEVING)) {
            addItemOrDrop(player, Ids.COWBELLS)
            sendMessage(player, "You steal a cowbell.")
            return true
        }
        sendMessage(player, "You fail to steal a cowbell.")
        sendMessage(player, "The cow kicks you and stuns you!")
        animate(player, Ids.ANIM_KICKED)
        impact(player, RandomFunction.random(1, 3))
        stun(player, content.skill.thieving.ThiefStun.ticks(5, 8), false)
        sendNPCDialogue(player, COW_HEAD, "MOO")
        return true
    }

    private const val COW_HEAD = 81

    private const val LEFT = 55
    private const val RIGHT = 66
    private fun page(first: Int, vararg lines: String) = Page(*lines.mapIndexed { i, line -> BookLine(line, first + i) }.toTypedArray())

    /** The clockwork book, from the OSRS item transcript (archive/online/osrs/items). */
    val BOOK = arrayOf(
        PageSet(
            page(LEFT, "Multi-rotation head for", "lifelike simulation", "", "A well-hidden clockwork", "system", "", "Making a clockwork toy is", "very simple and a good", "place to start for new", "crafters."),
            page(RIGHT, "Simply create a clockwork", "mechanism on your Crafting", "table, then use it and a", "wood plank to make a toy", "soldier or a doll. Wind", "them up and watch them go!")
        ),
        PageSet(
            page(LEFT, "The clockwork mechanism."),
            page(RIGHT, "It would be simple to alter", "the design by adding a", "piece of silk to the wooden", "frame and clockwork", "mechanism. You could make", "a suit that could be", "controlled from the inside.")
        )
    )

    /** The three mission reports, from the OSRS item transcripts. */
    fun report(player: Player, item: Int): Array<PageSet> = when (item) {
        Ids.REPORT_ARDOUGNE -> arrayOf(PageSet(
            page(LEFT, "Codename: Pop", "", "Day 420: A strange", "penguin has arrived at the", "enclosure. He looks like", "he's been in some sort of", "horrible accident."),
            page(RIGHT, "But he has revealed to me", "that he can fly! Further", "investigation is suggested.")))
        Ids.REPORT_LUMBRIDGE -> arrayOf(PageSet(
            page(LEFT, "Codenames: Paxton and", "Philbert", "", "Day 350: Our nemesis, the", "farmer, has again foiled", "our plans. These blasted", "humans keep attempting to"),
            page(RIGHT, "steal our disguise. Perhaps", "they wish to infiltrate the", "sheep as well? We must", "look into this further.")))
        else -> arrayOf(PageSet(
            page(LEFT, "Codename: ${if (player.isMale) "Peach" else "Pablo"}", "", "Day 10ish: I 'ave bin all", "ovr. I sawed lotsa stuff.", "Plez giv me a raise."),
            page(RIGHT)))
    }

    fun read(player: Player, title: String, pages: Array<PageSet>) {
        BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, title, pages); true }
    }
}

/** Larry lets a player out of the suit when asked through Tuxedo-time. */
class TuxedoOffDialogue : DialogueLabeller() {
    override fun addConversation() {
        player("Okay, I'm ready to be big again! Please get me out of this.")
        npc(Ids.LARRY_ZOO, "All right, keep calm. One growth spurt coming up.")
        exec { player, _ -> if (PenguinSuit.inOutpost(player.location)) PenguinSuit.leaveOutpost(player) else PenguinSuit.suitDown(player) }
    }
}

/**
 * Cold War's people, places and items outside the agility course (ColdWarCourse): Larry's three options, the
 * penguins' and the outpost's talk, the bird hide, the zoo pen, the avalanche and the outpost's doors, the war room,
 * the Ice Lords' pen and the chasm, the instruments, the suit as a clockwork toy, and the penguin emote tab.
 */
class ColdWarListeners : InteractionListener, InterfaceListener {

    override fun defineListeners() {
        // People
        on(intArrayOf(Ids.LARRY_LUMBRIDGE, Ids.LARRY_ZOO, Ids.LARRY_RELLEKKA, Ids.LARRY_ICE), IntType.NPC, "talk-to") { player, node ->
            ColdWarDialogues.open(player, LarryDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(Ids.LARRY_LUMBRIDGE, Ids.LARRY_ZOO, Ids.LARRY_ICE), IntType.NPC, "tuxedo-time") { player, node ->
            val npc = node as NPC
            when {
                PenguinSuit.isPenguin(player) -> ColdWarDialogues.open(player, TuxedoOffDialogue(), npc)
                ColdWar.stage(player) < ColdWar.ZOO_TEST && !ColdWar.complete(player) -> ColdWarDialogues.open(player, LarryDialogue(), npc)
                else -> ColdWarDialogues.open(player, LarryDialogue("penguin_time"), npc)
            }
            return@on true
        }
        on(Ids.LARRY_RELLEKKA, IntType.NPC, "travel") { player, node ->
            val stage = ColdWar.stage(player)
            if (stage >= ColdWar.OBSERVE || ColdWar.complete(player)) ColdWarBoatListener.travel(player, true)
            else ColdWarDialogues.open(player, LarryDialogue(), node as NPC)
            return@on true
        }
        on(Ids.LARRY_ICE, IntType.NPC, "travel") { player, _ ->
            if (PenguinSuit.blocked(player, "Larry won't take a penguin on his boat. Ask him to get you out of the suit first.")) return@on true
            ColdWarBoatListener.travel(player, false)
            return@on true
        }
        on(Ids.ZOO_PENGUIN, IntType.NPC, "talk-to") { player, node ->
            if (node.location.regionId != ZOO_REGION) sendMessage(player, "The penguin waddles about, ignoring you.")
            else ColdWarDialogues.open(player, ZooPenguinDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Ids.RAW_COD, Ids.ZOO_PENGUIN) { player, _, with ->
            if (with.location.regionId == ZOO_REGION) ColdWarDialogues.open(player, ZooPenguinDialogue(), with as NPC)
            return@onUseWith true
        }
        on(Ids.THE_THING, IntType.NPC, "talk-to") { player, node ->
            ColdWarDialogues.open(player, SheepDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(Ids.KGP_ENTRANCE, Ids.KGP_BOOTH, Ids.KGP_AGENT), IntType.NPC, "talk-to") { player, node ->
            ColdWarDialogues.open(player, KgpDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(Ids.NOODLE_MULTI, Ids.NOODLE), IntType.NPC, "talk-to") { player, node ->
            ColdWarDialogues.open(player, NoodleDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(Ids.PING, Ids.PONG), IntType.NPC, "talk-to") { player, node ->
            if (!PenguinSuit.isPenguin(player)) sendPlayerDialogue(player, "I can't speak to the penguins when I'm not in my disguise.")
            else ColdWarDialogues.open(player, BardsDialogue(), node as NPC)
            return@on true
        }
        on(Ids.PENGUIN_OUTPOST, IntType.NPC, "talk-to") { player, _ ->
            if (!PenguinSuit.isPenguin(player)) sendPlayerDialogue(player, "I can't speak to the penguins when I'm not in my disguise.")
            else sendMessage(player, "The penguin is too busy to talk.")
            return@on true
        }
        on(Ids.AGILITY_INSTRUCTOR, IntType.NPC, "talk-to") { player, node ->
            if (ColdWar.stage(player) == ColdWar.AGILITY && getAttribute(player, ColdWarCourse.ATTR_LAP, false)) ColdWar.setStage(player, ColdWar.ARMY)
            ColdWarDialogues.open(player, InstructorDialogue(), node as NPC)
            return@on true
        }
        on(Ids.ARMY_COMMANDER, IntType.NPC, "talk-to") { player, node ->
            ColdWarDialogues.open(player, CommanderDialogue(), node as NPC)
            return@on true
        }

        // The bird hide on the iceberg's ridge
        onUseWith(IntType.SCENERY, Ids.OAK_PLANK, Ids.HIDE_MULTI) { player, _, _ ->
            if (ColdWar.stage(player) != ColdWar.STARTED || getVarbit(player, Ids.VARBIT_HIDE) != 0) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            val hammer = inInventory(player, Ids.HAMMER) || content.item.Toolbelt.usable(player, Ids.HAMMER)
            if (amountInInventory(player, Ids.OAK_PLANK) < 10 || amountInInventory(player, Ids.STEEL_NAILS) < 10 || !hammer) {
                sendMessage(player, "You need 10 oak planks, 10 steel nails and a hammer to build the bird hide.")
                return@onUseWith true
            }
            lock(player, 3)
            animate(player, Ids.ANIM_BUILD)
            removeItem(player, Item(Ids.OAK_PLANK, 10))
            removeItem(player, Item(Ids.STEEL_NAILS, 10))
            setVarbit(player, Ids.VARBIT_HIDE, 1, true)
            sendMessage(player, "You create the bird hide structure.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Ids.SPADE, Ids.HIDE_MULTI) { player, _, _ ->
            if (ColdWar.stage(player) != ColdWar.STARTED || getVarbit(player, Ids.VARBIT_HIDE) != 1) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            coverHide(player)
            return@onUseWith true
        }
        on(Ids.HIDE_FORMS, IntType.SCENERY, "use") { player, _ ->
            val stage = ColdWar.stage(player)
            when {
                getVarbit(player, Ids.VARBIT_HIDE) == 3 || stage >= ColdWar.MAKE_SUIT ->
                    sendPlayerDialogue(player, "The hide was destroyed. It's too damaged to rebuild, so we can't use it to observe penguins any more.")
                stage in ColdWar.OBSERVE..ColdWar.OBSERVED -> {
                    val larry = findLocalNPCs(player, intArrayOf(Ids.LARRY_ICE), 20).firstOrNull()
                    if (larry != null) ColdWarDialogues.open(player, LarryDialogue("observe"), larry)
                    else ObservationCutscene(player).start()
                }
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            return@on true
        }

        // The Zoo's penguin pen
        on(Ids.ZOO_GATE, IntType.SCENERY, "open") { player, _ ->
            // the keepers stop a person going in; one already inside (the suit taken off beside Larry) walks out
            val inside = player.location.y >= Ids.ZOO_PEN_INSIDE.y
            if (!inside && !PenguinSuit.isPenguin(player)) {
                sendMessage(player, "The zoo keepers would stop you going in there.")
                return@on true
            }
            teleport(player, if (inside) Ids.ZOO_PEN_OUTSIDE else Ids.ZOO_PEN_INSIDE)
            return@on true
        }

        // The avalanche and the outpost
        on(Ids.AVALANCHE, IntType.SCENERY, "use") { player, _ ->
            val stage = ColdWar.stage(player)
            when {
                !PenguinSuit.isPenguin(player) -> caught(player)
                stage >= ColdWar.ENTER || ColdWar.complete(player) -> {
                    teleport(player, Ids.OUTPOST_INSIDE)
                    sendMessage(player, "You enter the secret lair.")
                    player.musicPlayer.unlock(Ids.MUSIC_ESPIONAGE, true)
                }
                else -> sendNPCDialogue(player, Ids.KGP_AGENT, "No ID, no entry!", ChatAnim.PENGUIN_IDLE)
            }
            return@on true
        }
        on(Ids.OUTPOST_EXIT, IntType.SCENERY, "open") { player, _ ->
            teleport(player, Ids.OUTPOST_OUTSIDE)
            return@on true
        }
        on(intArrayOf(Ids.DEBRIEF_DOOR, Ids.BARD_DOOR), IntType.SCENERY, "open") { player, node ->
            through(player, node as Scenery)
            return@on true
        }
        on(Ids.COURSE_CORRIDOR_DOOR, IntType.SCENERY, "open") { player, node ->
            if (ColdWar.stage(player) < ColdWar.AGILITY && !ColdWar.complete(player)) {
                sendNPCDialogue(player, Ids.KGP_AGENT, "Agent! Report to the debriefing room before you go anywhere.", ChatAnim.PENGUIN_IDLE)
                return@on true
            }
            through(player, node as Scenery)
            return@on true
        }
        on(Ids.COURSE_DOOR, IntType.SCENERY, "open") { player, _ ->
            if (ColdWar.stage(player) < ColdWar.AGILITY && !ColdWar.complete(player)) {
                sendMessage(player, "The door is locked.")
                return@on true
            }
            if (!hasLevelDyn(player, Skills.AGILITY, 30)) {
                sendMessage(player, "You need an Agility level of at least 30 to use the agility course.")
                return@on true
            }
            teleport(player, Ids.COURSE_START)
            if (!getAttribute(player, ColdWar.ATTR_SEEN_ARMY, false)) queueScript(player, 1, QueueStrength.SOFT) { _ ->
                ArmyCutscene(player).start()
                return@queueScript stopExecuting(player)
            }
            return@on true
        }
        on(Ids.COURSE_RETURN_DOOR, IntType.SCENERY, "open") { player, _ ->
            teleport(player, Ids.COURSE_RETURN)
            return@on true
        }
        on(Ids.COURSE_GATE, IntType.SCENERY, "open") { player, node ->
            through(player, node as Scenery)
            return@on true
        }

        // The war room
        on(Ids.CONTROL_PANEL, IntType.SCENERY, "use") { player, _ ->
            val stage = ColdWar.stage(player)
            if (stage < ColdWar.DOORS || ColdWar.complete(player)) {
                val booth = findLocalNPCs(player, intArrayOf(Ids.KGP_BOOTH), 6).firstOrNull()
                if (booth != null && stage < ColdWar.DOORS) ColdWarDialogues.open(player, KgpDialogue("booth"), booth)
                else sendMessage(player, "The controls don't respond.")
                return@on true
            }
            setAttribute(player, ATTR_DOORS_OPEN, true)
            sendMessage(player, "You press the controls and the large doors open.")
            return@on true
        }
        on(Ids.BLAST_DOOR, IntType.SCENERY, "open") { player, node ->
            if (player.location.y > node.location.y) {
                teleport(player, Ids.BLAST_DOOR_OUTSIDE)
                return@on true
            }
            if (ColdWar.stage(player) != ColdWar.DOORS || !getAttribute(player, ATTR_DOORS_OPEN, false)) {
                sendMessage(player, "The doors are firmly shut.")
                return@on true
            }
            teleport(player, Ids.BLAST_DOOR_INSIDE)
            watchWarRoom(player)
            return@on true
        }
        on(Ids.BIG_BUTTON, IntType.SCENERY, "use") { player, _ ->
            teleport(player, Ids.BLAST_DOOR_OUTSIDE)
            return@on true
        }
        on(Ids.ICELORD_ROOM_DOOR, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "The door is locked.")
            return@on true
        }

        // The Ice Lords' pen, the chasm and the crack
        on(Ids.ICELORD_PEN_DOOR, IntType.SCENERY, "open") { player, node ->
            if (player.location.x > node.location.x) {
                val kills = getAttribute(player, ColdWar.ATTR_ICELORD_KILLS, 0)
                if (ColdWar.stage(player) == ColdWar.CAUGHT && kills < getAttribute(player, ColdWar.ATTR_ICELORDS_NEEDED, 1)) {
                    sendMessage(player, "The Ice Lords prevent your escape.")
                    return@on true
                }
                teleport(player, Ids.PIT_OUTSIDE)
            } else {
                teleport(player, node.location.transform(1, 0, 0))
            }
            return@on true
        }
        on(Ids.CHASM, IntType.SCENERY, "use") { player, _ ->
            if (ColdWar.stage(player) == ColdWar.CAUGHT) ColdWar.setStage(player, ColdWar.ESCAPED)
            teleport(player, Ids.CRACK_ARRIVAL)
            return@on true
        }
        on(intArrayOf(Ids.CRACK_MULTI, Ids.CRACK), IntType.SCENERY, "use") { player, _ ->
            if (ColdWar.stage(player) < ColdWar.ESCAPED && !ColdWar.complete(player)) {
                sendMessage(player, "Nothing interesting happens.")
                return@on true
            }
            if (PenguinSuit.blocked(player, "You can't fit through the crack in the suit.")) return@on true
            teleport(player, Ids.CHASM_ARRIVAL)
            return@on true
        }

        // Items
        on(Ids.CLOCKWORK_BOOK, IntType.ITEM, "read") { player, _ ->
            ColdWarItems.read(player, "Clockwork Toys", ColdWarItems.BOOK)
            return@on true
        }
        on(intArrayOf(Ids.REPORT_ARDOUGNE, Ids.REPORT_LUMBRIDGE, Ids.REPORT_FAKE), IntType.ITEM, "read") { player, node ->
            ColdWarItems.read(player, "Mission report", ColdWarItems.report(player, node.id))
            return@on true
        }
        on(Ids.BONGOS, IntType.ITEM, "play") { player, _ ->
            animate(player, Ids.ANIM_BONGO)
            return@on true
        }
        on(Ids.COWBELLS, IntType.ITEM, "play") { player, _ ->
            animate(player, Ids.ANIM_COWBELL)
            return@on true
        }
        onUseWith(IntType.ITEM, Ids.MAHOGANY_PLANK, Ids.LEATHER) { player, _, _ ->
            if (ColdWar.stage(player) < ColdWar.ARMY && !ColdWar.complete(player)) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            if (removeItem(player, Item(Ids.MAHOGANY_PLANK)) && removeItem(player, Item(Ids.LEATHER))) {
                addItemOrDrop(player, Ids.BONGOS)
                sendMessage(player, "You use the leather and plank to create penguin bongos.")
            }
            return@onUseWith true
        }
        on(Ids.CLOCKWORK_SUIT, IntType.ITEM, "wind") { player, node ->
            if (removeItem(player, node.asItem())) {
                addItemOrDrop(player, Ids.CLOCKWORK_SUIT_WOUND)
                sendMessage(player, "You wind up the clockwork suit.")
            }
            return@on true
        }
        on(Ids.CLOCKWORK_SUIT_WOUND, IntType.ITEM, "release") { player, node ->
            if (!removeItem(player, node.asItem())) return@on true
            val suit = NPC(Ids.SUIT_NPC, player.location)
            suit.isWalks = true
            suit.isRespawn = false
            suit.init()
            setAttribute(suit, ATTR_OWNER, player.username)
            sendMessage(player, "You release the clockwork suit and it waddles off.")
            runWorldTask(100) {
                if (suit.isActive) {
                    suit.clear()
                    if (player.isActive) addItemOrDrop(player, Ids.CLOCKWORK_SUIT)
                }
            }
            return@on true
        }
        on(Ids.SUIT_NPC, IntType.NPC, "pick-up") { player, node ->
            val suit = node as NPC
            if (getAttribute(suit, ATTR_OWNER, "") != player.username) {
                sendMessage(player, "That isn't yours.")
                return@on true
            }
            suit.clear()
            addItemOrDrop(player, Ids.CLOCKWORK_SUIT)
            return@on true
        }
    }

    override fun defineInterfaceListeners() {
        on(Components.PENG_EMOTE_223) { player, _, _, buttonID, _, _ ->
            Greeting.emote(player, buttonID)
            return@on true
        }
    }

    companion object {
        const val ZOO_REGION = 10291
        const val ATTR_DOORS_OPEN = "coldwar:doors-open"
        const val ATTR_OWNER = "coldwar:suit-owner"

        fun coverHide(player: Player) {
            lock(player, 3)
            animate(player, Ids.ANIM_DIG)
            setVarbit(player, Ids.VARBIT_HIDE, 2, true)
            ColdWar.setStage(player, ColdWar.OBSERVE)
            sendMessage(player, "You finish the bird hide.")
        }

        /** Through a door with no open state of its own: to the tile beyond it. */
        fun through(player: Player, door: Scenery) {
            teleport(player, DoorActionHandler.getEndLocation(player, door))
        }

        /** A human at the avalanche: the KGP knocks them down and leaves them by Larry. */
        fun caught(player: Player) {
            sendMessage(player, "The KGP thinks you are a threat.")
            val agent = NPC(Ids.KGP_AGENT, player.location.transform(1, 0, 0))
            agent.isRespawn = false
            agent.init()
            agent.faceTemporary(player, 3)
            sendChat(agent, "There's been a breach! Red alert!")
            lock(player, 4)
            animate(player, Ids.ANIM_FALL_OVER)
            queueScript(player, 3, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> {
                        agent.clear()
                        teleport(player, Ids.LARRY_ICE_SPAWN.transform(-1, 0, 0))
                        return@queueScript delayScript(player, 2)
                    }
                    else -> {
                        sendChat(player, "Urrrrrgh!")
                        return@queueScript stopExecuting(player)
                    }
                }
            }
        }

        /** Through the large doors at stage 120: a few steps east into the war room and the security has the player. */
        fun watchWarRoom(player: Player) {
            submitIndividualPulse(player, object : Pulse(1) {
                override fun pulse(): Boolean {
                    if (!player.isActive || ColdWar.stage(player) != ColdWar.DOORS || player.location.y < 10410) return true
                    if (player.location.x >= 2667) {
                        removeAttribute(player, ATTR_DOORS_OPEN)
                        CaptureCutscene(player).start()
                        return true
                    }
                    return false
                }
            })
        }
    }
}

/** The Ice Lords: 40 Attack experience for each one killed while caught, and the icicle-thrower's ranged attack. */
class IcelordBehavior : NPCBehavior(*Ids.ICELORDS) {
    private val icicle = MultiSwingHandler(true, SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(Ids.ANIM_ICELORD_RANGED, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, Ids.GFX_ICELORD_ICICLE, 40, 30, 50, 50, 14, 255)))

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler =
        if (self.id == Ids.ICELORD_RANGED) icicle else original

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer !is Player || ColdWar.stage(killer) != ColdWar.CAUGHT) return
        setAttribute(killer, ColdWar.ATTR_ICELORD_KILLS, getAttribute(killer, ColdWar.ATTR_ICELORD_KILLS, 0) + 1)
        rewardXP(killer, Skills.ATTACK, 40.0)
    }
}

/** The iceberg: a player still owed to the Ice Lords who teleports out is sent back to their pen on arrival. */
class IcebergArea : MapArea {
    override fun defineAreaBorders() = arrayOf(ZoneBorders.forRegion(10558), ZoneBorders.forRegion(10559))

    override fun areaEnter(entity: Entity) {
        if (entity !is Player || ColdWar.stage(entity) != ColdWar.CAUGHT) return
        queueScript(entity, 1, QueueStrength.SOFT) { _ ->
            teleport(entity, Ids.ICELORD_PIT)
            return@queueScript stopExecuting(entity)
        }
    }
}

/** After a login: back into the suit if the spell can still hold, out of it if not. */
class ColdWarLogin : LoginListener {
    override fun login(player: Player) {
        if (!PenguinSuit.isPenguin(player)) return
        queueScript(player, 2, QueueStrength.SOFT) { _ ->
            if (PenguinSuit.onIce(player.location)) PenguinSuit.transform(player) else PenguinSuit.suitDown(player, null)
            return@queueScript stopExecuting(player)
        }
    }
}
