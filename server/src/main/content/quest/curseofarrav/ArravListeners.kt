package content.quest.curseofarrav

import content.quest.curseofarrav.ArravIds as I
import content.quest.curseofarrav.CurseOfArrav.Companion as Q
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import core.api.*
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.tools.RandomFunction

/**
 * The Curse of Arrav's places: Lamistard's tunnels under Trollweiss (rubble, Zemouregal's notes, the four tablets),
 * Zemouregal's fort (the tapestry) and the heist on his inner base under the Chaos Temple: the sewers and their
 * shocks, the familiar's look past the patrol, the chest, the tables, the keypad read with the decoder strips, the
 * fire rays and the heart.
 *
 * The keypad is a number typed in, not 575's decoder interface (not ported): the code key names four letters and the
 * strips read as lists of letter to digit, so the same four digits are found the same way.
 */
class ArravListeners : InteractionListener, core.api.StartupListener {

    override fun startup() {
        place(I.CAVE_ENTRANCE, I.CAVE_ENTRANCE_AT)
        ZoneBuilder.configure(BaseZone)
    }

    /** A loc the server adds to a 530 square: kept in the region's list so a square read again from the map keeps it. */
    private fun place(id: Int, at: Location) {
        if (getScenery(at)?.id == id) return
        RegionManager.forId(at.regionId).addSceneries.add(addScenery(id, at, 0, 10))
    }

    override fun defineListeners() {
        // --- Lamistard's tunnels ---
        on(I.CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, I.TUNNEL_IN)
            return@on true
        }
        on(I.TUNNEL_EXIT, IntType.SCENERY, "leave") { player, _ ->
            teleport(player, I.TROLLWEISS_OUT)
            return@on true
        }
        on(I.RUBBLE, IntType.SCENERY, "mine") { player, node ->
            mine(player, node as Scenery)
            return@on true
        }
        on(I.NOTES_BOOKCASE, IntType.SCENERY, "search") { player, _ ->
            if (hasAnItem(player, I.NOTES_AJ).container != null) sendMessage(player, "You search the bookcase but find nothing of interest.")
            else if (freeSlots(player) < 1) sendMessage(player, "You don't have enough inventory space.")
            else { addItem(player, I.NOTES_AJ); sendItemDialogue(player, I.NOTES_AJ, "You find some notes tucked between the books.") }
            return@on true
        }
        on(I.OTHER_BOOKCASES, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the bookcase but find nothing of interest.")
            return@on true
        }
        on(I.TUNNEL_STAIRS, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, I.FORT_ARRIVAL)
            return@on true
        }
        on(I.FORT_STAIRS_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, I.TUNNEL_STAIRS_FOOT)
            return@on true
        }

        // --- Zemouregal's fort ---
        on(I.ARRAV_TALK, IntType.NPC, "talk-to") { player, node ->
            if (!ArravTalk.answer(player, node as NPC)) sendMessage(player, "Arrav has nothing to say to you.")
            return@on true
        }
        on(I.TAPESTRY, IntType.SCENERY, "search") { player, _ ->
            val s = Q.stage(player)
            when {
                s < Q.ARRAV_FREED -> sendMessage(player, "You find nothing of interest behind the tapestry.")
                inInventory(player, I.BASE_PLANS) && inInventory(player, I.BASE_KEY) -> sendMessage(player, "There's nothing else behind the tapestry.")
                freeSlots(player) < 2 -> sendMessage(player, "You need two free inventory spaces to take what's behind the tapestry.")
                else -> ArravTalk.play(player, "Confronting Arrav/Searching the tapestry", null)
            }
            return@on true
        }

        // --- the readable things ---
        on(I.TABLETS.map { it.first }.toIntArray(), IntType.ITEM, "read") { player, node ->
            MahjarratBooks.read(player, node.name)
            return@on true
        }
        on(intArrayOf(I.NOTES_AJ, I.NOTES_KZ), IntType.ITEM, "read") { player, node ->
            MahjarratBooks.read(player, if (node.id == I.NOTES_AJ) "Notes (a-j)" else "Notes (k-z)")
            return@on true
        }
        on(I.CODE_KEY, IntType.ITEM, "read") { player, _ ->
            sendItemDialogue(player, I.CODE_KEY, "The card reads: <col=800000>${Heist.letters(player).toCharArray().joinToString(" ")}")
            return@on true
        }
        on(I.DECODER_STRIPS, IntType.ITEM, "read") { player, _ ->
            Heist.readStrips(player)
            return@on true
        }
        on(I.BASE_PLANS, IntType.ITEM, "read") { player, _ ->
            sendMessage(player, "The plans show Zemouregal's inner base, deep under the Chaos Temple.")
            return@on true
        }

        // --- Senliten's jar ---
        onUseWith(IntType.ITEM, I.SACRED_OIL, I.EMPTY_JAR) { player, used, _ ->
            val i = I.SACRED_OIL.indexOf(used.id)
            if (!removeItem(player, used.id) || !removeItem(player, I.EMPTY_JAR)) return@onUseWith true
            addItemOrDrop(player, if (i == I.SACRED_OIL.size - 1) I.VIAL else I.SACRED_OIL[i + 1])
            addItemOrDrop(player, I.OIL_JAR)
            sendItemDialogue(player, I.OIL_JAR, "You pour some of the sacred oil into the jar.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, I.DWELLBERRIES, I.OIL_JAR) { player, _, _ ->
            if (amountInInventory(player, I.DWELLBERRIES) < 3) { sendMessage(player, "You need three dwellberries to add to the jar."); return@onUseWith true }
            if (!removeItem(player, Item(I.DWELLBERRIES, 3)) || !removeItem(player, I.OIL_JAR)) return@onUseWith true
            addItemOrDrop(player, I.OIL_BERRIES_JAR)
            sendItemDialogue(player, I.OIL_BERRIES_JAR, ArravTalk.boxes("Talking to Senliten/Using dwellberries on oil in a canopic jar").last())
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, I.RING_OF_LIFE, I.OIL_BERRIES_JAR) { player, _, _ ->
            if (!removeItem(player, I.RING_OF_LIFE) || !removeItem(player, I.OIL_BERRIES_JAR)) return@onUseWith true
            addItemOrDrop(player, I.FULL_JAR)
            sendItemDialogue(player, I.FULL_JAR, ArravTalk.boxes("Talking to Senliten/Using a ring of life on oil and berries in a jar").last())
            return@onUseWith true
        }

        // --- the inner base ---
        on(I.INNER_DOORS, IntType.SCENERY, "open") { player, node ->
            handleAutowalkDoor(player, node as Scenery)
            return@on true
        }
        on(I.EXIT_DOOR, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "You slip back out to the base's entrance.")
            teleport(player, I.DOOR_TILE)
            return@on true
        }
        on(I.DETECTION_SPELL, IntType.SCENERY, "pass") { player, _ ->
            Heist.alarm(player, "The detection spell senses you!")
            return@on true
        }
        on(I.KITCHEN_PIPE, IntType.SCENERY, "enter") { player, _ ->
            val box = ArravTalk.boxes("Navigating the base/Entering the pipe into the sewers")
            teleport(player, I.SEWER_START)
            sendMessage(player, box.first())
            if (Heist.insulated(player)) sendMessage(player, box.last())
            return@on true
        }
        on(I.SEWER_IN_PIPE, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, I.KITCHEN_PIPE_OUT)
            return@on true
        }
        on(I.CAGE, IntType.SCENERY, "inspect") { player, _ ->
            sendDialogue(player, ArravTalk.boxes("Navigating the base/Inspecting the cage at the end of the sewers").first())
            return@on true
        }
        on(I.SEWER_END_PIPE, IntType.SCENERY, "enter") { player, _ ->
            if (ArravTalk.familiar(player) !in I.REMOTE_VIEWERS) {
                ArravTalk.play(player, "Navigating the base/Attempting to enter the pipe at the end of the sewers without a remote view familiar summoned", null)
            } else ArravTalk.play(player, "Navigating the base/Entering the pipe at the end of the sewers", null)
            return@on true
        }
        on(I.CORRIDOR_PIPE, IntType.SCENERY, "enter") { player, _ ->
            teleport(player, I.SEWER_END)
            return@on true
        }
        on(I.CHEST, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "The chest is locked.")
            return@on true
        }
        on(I.CHEST, IntType.SCENERY, "pick-lock") { player, _ ->
            val boxes = ArravTalk.boxes("Navigating the base/Searching the chest")
            when {
                hasAnItem(player, I.CODE_KEY).container != null -> sendDialogue(player, boxes.first())
                !hasLevelDyn(player, Skills.THIEVING, 66) -> sendMessage(player, "You need a Thieving level of 66 to pick this lock.")
                freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space.")
                else -> {
                    animate(player, 2246)
                    addItem(player, I.CODE_KEY)
                    sendItemDialogue(player, I.CODE_KEY, boxes.last())
                }
            }
            return@on true
        }
        on(I.STRIPS_TABLE, IntType.SCENERY, "search") { player, _ ->
            search(player, "Navigating the base/Searching the table with decoder strips", I.DECODER_STRIPS)
            return@on true
        }
        on(I.NOTES_TABLE, IntType.SCENERY, "search") { player, _ ->
            search(player, "Navigating the base/Searching the table with notes", I.NOTES_KZ)
            return@on true
        }
        on(I.BARE_TABLE, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You don't find anything interesting.")
            return@on true
        }
        on(I.KEYPAD, IntType.SCENERY, "operate") { player, _ ->
            Heist.keypad(player)
            return@on true
        }
        on(I.VAULT_DOORS, IntType.SCENERY, "open") { player, _ ->
            if (player.location.x > I.VAULT_DOOR_X) { teleport(player, I.VAULT_OUTSIDE); return@on true }
            if (!getAttribute(player, Heist.OPEN, false)) { sendMessage(player, "The door is locked. There's a keypad beside it."); return@on true }
            teleport(player, I.VAULT_INSIDE)
            return@on true
        }
        on(I.FIRE_TRAP, IntType.SCENERY, "pass") { player, _ ->
            Heist.burn(player)
            return@on true
        }
        on(intArrayOf(I.PIPE_WEST, I.PIPE_EAST), IntType.SCENERY, "grapple") { player, node ->
            Heist.grapple(player, if (node.id == I.PIPE_WEST) I.GRAPPLE_EAST else I.GRAPPLE_WEST)
            return@on true
        }
        on(I.HEART_PEDESTAL, IntType.SCENERY, "take", "search") { player, _ ->
            Heist.pedestal(player)
            return@on true
        }
    }

    private fun mine(player: Player, rubble: Scenery) {
        val pick = I.PICKAXES.lastOrNull { inInventory(player, it) || inEquipment(player, it) }
        when {
            pick == null -> sendMessage(player, "You need a pickaxe to clear this rubble.")
            !hasLevelDyn(player, Skills.MINING, 64) -> sendMessage(player, "You need a Mining level of 64 to clear this rubble.")
            else -> {
                lock(player, 3)
                animate(player, 625)
                runTask(player, 3) {
                    if (!rubble.isActive) return@runTask
                    removeScenery(rubble)
                    sendMessage(player, "You clear the rubble.")
                    runWorldTask(100) { if (getScenery(rubble.location) == null) addScenery(rubble) }
                }
            }
        }
    }

    /** A table in the base: its find once, then the transcript's "already" box. */
    private fun search(player: Player, key: String, item: Int) {
        val boxes = ArravTalk.boxes(key)
        when {
            hasAnItem(player, item).container != null -> sendDialogue(player, boxes.first())
            freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space.")
            else -> { addItem(player, item); sendItemDialogue(player, item, boxes.last()) }
        }
    }

    /**
     * The base's own rules, tile by tile: the detection spells' corridor, the sewers' current (insulated boots), the
     * patrolled corridor and the vault (out of the patrol's five-minute gap the zombies see you) and the fire rays.
     */
    object BaseZone : MapZone("zemouregal base", true) {
        override fun configure() {
            registerRegion(13212)
            registerRegion(13468)
        }

        override fun locationUpdate(e: Entity, last: Location) {
            val p = e as? Player ?: return
            if (p.getAttribute<Any?>("cutscene", null) != null || p.locks.isMovementLocked()) return
            val at = p.location
            when {
                I.SPELLS.insideBorder(at) -> Heist.alarm(p, "The detection spell senses you!")
                I.SEWERS.insideBorder(at) && !Heist.insulated(p) -> Heist.shock(p)
                I.FIRE_RAYS.any { it.insideBorder(at) } -> Heist.burn(p)
                I.PATROLLED.insideBorder(at) && !Heist.inWindow(p) -> Heist.alarm(p, "A patrolling zombie spots you!")
            }
        }
    }
}

/** The heist's state on the player: the code, the keypad's tries, the open vault and the patrol's gap. */
object Heist {
    const val OPEN = "coa:vault-open"
    private const val TRIES = "coa:keypad-tries"
    private const val WINDOW = "coa:window"
    private const val SEED = "/save:coa:code-seed"
    private const val LETTERS = "ABCDEFGHIJ"

    /** Five minutes of the patrol's gap from the moment the player is through the sewers' far pipe. */
    const val GAP_TICKS = 500

    private fun seed(p: Player): Int {
        var s = getAttribute(p, SEED, 0)
        if (s == 0) { s = RandomFunction.random(1, 1_000_000); setAttribute(p, SEED, s) }
        return s
    }

    /** The code key's four letters, this player's own. */
    fun letters(p: Player): String {
        var s = seed(p)
        return (0 until 4).joinToString("") { s = s * 31 + 7; LETTERS[Math.floorMod(s, LETTERS.length)].toString() }
    }

    /** What strip [n] (0-3) shows through its hole when laid on [letter]. */
    fun digit(p: Player, n: Int, letter: Char) = Math.floorMod(seed(p) / (n + 1) + (letter - 'A') * (2 * n + 3), 10)

    fun code(p: Player): Int = letters(p).mapIndexed { n, c -> digit(p, n, c) }.fold(0) { acc, d -> acc * 10 + d }

    fun readStrips(p: Player) {
        val lines = mutableListOf<String>()
        for (n in 0 until 4) {
            lines.add("<col=800000>Strip ${n + 1}")
            LETTERS.chunked(5).forEach { row -> lines.add(row.map { "$it: ${digit(p, n, it)}" }.joinToString("  ")) }
            lines.add("")
        }
        val left = Page(*lines.take(11).mapIndexed { i, s -> BookLine(s, 55 + i) }.toTypedArray())
        val right = Page(*lines.drop(11).take(11).mapIndexed { i, s -> BookLine(s, 66 + i) }.toTypedArray())
        val contents = arrayOf(PageSet(left, right))
        val show = { pl: Player, _: Int, _: Int -> BookInterface.pageSetup(pl, BookInterface.FANCY_BOOK_3_49, "Decoder strips", contents); true }
        setAttribute(p, BookInterface.CALLBACK_ATTRIBUTE, show)
        setAttribute(p, BookInterface.CURRENT_PAGE_ATTRIBUTE, 0)
        show(p, 0, 0)
    }

    fun keypad(p: Player) {
        sendInputDialogue(p, true, "Enter the four-digit code:") { value ->
            val typed = (value as? Int) ?: value.toString().toIntOrNull() ?: -1
            if (typed == code(p)) {
                setAttribute(p, OPEN, true)
                removeAttribute(p, TRIES)
                sendMessage(p, "You hear a latch open.")
            } else {
                val tries = getAttribute(p, TRIES, 0) + 1
                setAttribute(p, TRIES, tries)
                if (tries > 2) alarm(p, "The keypad buzzes angrily.") else sendMessage(p, "The keypad buzzes. That isn't the right code.")
            }
        }
    }

    fun insulated(p: Player) = inEquipment(p, I.INSULATED_BOOTS)

    fun inWindow(p: Player) = getWorldTicks() < getAttribute(p, WINDOW, 0)

    /** Through the sewers' far pipe: the patrol has moved on, for five minutes. */
    fun throughPipe(p: Player) {
        teleport(p, I.CORRIDOR_OUT)
        val gap = platform.scaling.Scaling.waits(GAP_TICKS)
        val until = getWorldTicks() + gap
        setAttribute(p, WINDOW, until)
        runWorldTask(gap) {
            if (p.isActive && getAttribute(p, WINDOW, 0) == until && I.PATROLLED.insideBorder(p.location)) alarm(p, "The zombies return and spot you!")
        }
    }

    fun shock(p: Player) {
        lock(p, 2)
        impact(p, 15)
        sendMessage(p, "A surge of electricity runs through the water and into you!")
        runTask(p, 1) { teleport(p, I.SEWER_START) }
    }

    fun burn(p: Player) {
        impact(p, 20)
        alarm(p, "You touch the fire ray, and it burns you!")
    }

    /** The alarm: gas fills the base and the player wakes at its entrance. */
    fun alarm(p: Player, why: String) {
        if (p.locks.isMovementLocked()) return
        lock(p, 5)
        sendMessage(p, why)
        sendMessage(p, "The alarm sounds and gas fills the area!")
        removeAttribute(p, OPEN)
        removeAttribute(p, TRIES)
        removeAttribute(p, WINDOW)
        runTask(p, 3) {
            teleport(p, I.BASE_ENTRANCE)
            sendMessage(p, "You wake up at the entrance to the base.")
        }
    }

    fun grapple(p: Player, to: Location) {
        when {
            !inEquipment(p, I.MITH_GRAPPLE) || !anyInEquipment(p, *I.CROSSBOWS) ->
                sendDialogue(p, "You need a mithril grapple and a crossbow equipped to cross the fire rays.")
            !hasLevelDyn(p, Skills.AGILITY, 61) || !hasLevelDyn(p, Skills.RANGE, 64) || !hasLevelDyn(p, Skills.STRENGTH, 64) ->
                sendDialogue(p, "You need 61 Agility, 64 Ranged and 64 Strength to swing across the fire rays.")
            else -> {
                lock(p, 4)
                animate(p, 4455)
                runTask(p, 3) { teleport(p, to) }
            }
        }
    }

    /** The heart: into the full jar, or the transcript's box once it is gone. */
    fun pedestal(p: Player) {
        val s = Q.stage(p)
        val needHeart = s in Q.PLAN..Q.HEART && hasAnItem(p, I.HEART_JAR).container == null
        when {
            needHeart && inInventory(p, I.FULL_JAR) -> {
                removeItem(p, I.FULL_JAR)
                addItemOrDrop(p, I.HEART_JAR)
                setVarbit(p, I.VB_HEART, 1, true)
                Q.setStage(p, Q.HEART)
                ArravTalk.play(p, "Navigating the base/Taking the heart", null)
            }
            needHeart -> sendMessage(p, "Simply removing the heart would kill Arrav. You need something to keep it alive in.")
            getVarbit(p, I.VB_HEART) == 1 -> sendDialogue(p, ArravTalk.boxes("Navigating the base/Searching the pedestal after taking the heart").first())
            else -> sendMessage(p, "You'd better not touch that.")
        }
    }
}
