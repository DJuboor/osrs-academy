package content.quest.forgettabletale

import content.data.Quests
import content.data.consumables.Consumables
import content.quest.forgettabletale.ForgettableTale.Companion as Q
import content.quest.thegiantdwarf.DirectorDialogue
import content.quest.thegiantdwarf.TheGiantDwarf
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.timer.PersistTimer
import core.game.system.timer.RSTimer
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation

/** What the transcript's branches, stage directions and endings do. */
object Ft {
    const val VELDABAN = 2129
    const val DRUNKEN_DWARF = 2203
    const val ROWDY = 2187
    const val KHORVAK = 1842
    const val GAUSS = 2196
    const val RIND = 2170
    const val ELSTAN = 2323
    const val BARMAID = 2178
    const val BARMAN = 2179
    const val CONDUCTOR = 2182
    val LISTENED_TO = intArrayOf(2411, 2413, 2418)
    const val ATTR_ROWDY_ITEM = "/save:forgettable:rowdy-item"
    /** Which chasm box the cart last reached (1 or 2), and what was eaten and drunk for the ending. */
    const val ATTR_AT = "/save:forgettable:at"
    const val ATTR_ATE = "forgettable:ate"
    const val ATTR_DRANK = "forgettable:drank"
    val PUB = ZoneBorders(2908, 10186, 2919, 10197, 0)

    /** What the Rowdy dwarf may ask for (the 2009 list): amulet mould, acne potion, anchovy pizza, ashes, banana, bat
     *  bones, broken glass, burnt chicken, cabbage, eye patch, fake beard, flier, pink skirt, potato, red cape,
     *  studded chaps, toy horsey, vampire dust, spinning plate, ugthanki dung, king worm, swamp tar, white apron. */
    val ROWDY_ITEMS = intArrayOf(1595, 195, 2297, 592, 1963, 530, 1469, 2144, 1965, 1025, 4593, 956, 1013, 1942, 1007, 1097, 2520, 3325, 4613, 4601, 2162, 1939, 1005)

    fun who(player: Player) = player.username.replaceFirstChar { it.uppercase() }
    fun rowdyItem(player: Player): Int {
        var item = getAttribute(player, ATTR_ROWDY_ITEM, 0)
        if (item == 0) { item = ROWDY_ITEMS.random(); setAttribute(player, ATTR_ROWDY_ITEM, item) }
        return item
    }
    private fun article(name: String) = (if (name.endsWith("s") || name.startsWith("some")) "some " else if (name[0] in "aeiou") "an " else "a ") + name
    fun talk(player: Player, npc: NPC, label: String) =
        DialogueLabeller.open(player, FtTalk(label, who(player), article(getItemName(rowdyItem(player)).lowercase()), companyTitle(player)), npc)
    private fun seedsHeld(player: Player) = amountInInventory(player, Q.KELDA_SEED)
    private fun planted(player: Player) = getVarbit(player, Q.VB_PATCH) >= 4
    fun lostLetter(player: Player) = !inInventory(player, Q.LETTER)
    private fun vat(player: Player) = getVarbit(player, 736)
    private fun barrel(player: Player) = getVarbit(player, 738)

    /** Which of a group of conditions holds: the index of its branch in the transcript. */
    fun branch(player: Player, npc: NPC, group: String): Int = when (group) {
        "dd_beer/o1" -> if (inInventory(player, Q.BEER_ITEM)) 0 else 1
        "dd_seeds/o1" -> when {
            !planted(player) && seedsHeld(player) < Q.seedsOwed(player) -> 1
            seedsHeld(player) >= 4 || planted(player) -> 2
            else -> 0
        }
        "rowdy_again" -> if (inInventory(player, rowdyItem(player))) 0 else 1
        "khorvak/o1/o0" -> if (inInventory(player, Q.DWARVEN_STOUT)) 0 else 1
        "gauss" -> if (inInventory(player, Q.BEER_ITEM) || inInventory(player, Q.BEER_GLASS)) 0 else 1
        "barmaid2/o3" -> if (inInventory(player, Q.KELDA_STOUT) || Q.stage(player) != Q.GIVE_STOUT) 0 else 1
        "dd_stout/o1" -> if (inInventory(player, Q.KELDA_STOUT)) 1 else 0
        else -> 0
    }

    /** The transcript's stage directions. */
    fun act(player: Player, npc: NPC, at: String, what: String) {
        when {
            at == "v_start/o0/o1/o0" -> { startQuest(player, Quests.FORGETTABLE_TALE); OpeningCutscene(player).start() }
            at == "dd_beer/o1/c0" && what.contains("gives") -> { removeItem(player, Q.BEER_ITEM); setVarbit(player, Q.VB_BEER_GIVEN, 1, true) }
            at == "dd_beer/o1/c0" -> { addItemOrDrop(player, Q.KELDA_SEED); Q.setStage(player, Q.SEEDS) }
            at == "dd_seeds/o1/c1" -> addItemOrDrop(player, Q.KELDA_SEED, Q.seedsOwed(player) - seedsHeld(player))
            at == "rowdy_again/c0" && what.contains("gives") -> removeItem(player, rowdyItem(player))
            at == "rowdy_again/c0" -> seed(player, Q.VB_SEED_ROWDY)
            at == "khorvak/o1/o0/c0" && what.contains("gives") -> removeItem(player, Q.DWARVEN_STOUT)
            at.startsWith("khorvak/") -> seed(player, Q.VB_SEED_KHORVAK)
            at == "gauss/c0" && what.startsWith("qact") -> {
                animate(player, Animation(829)); animate(npc, Animation(829))
                if (removeItem(player, Q.BEER_ITEM)) addItem(player, Q.BEER_GLASS)
            }
            at == "gauss/c0" -> seed(player, Q.VB_SEED_GAUSS)
            at == "rind_again/o0" -> { addItemOrDrop(player, Q.LETTER); setVarbit(player, Q.VB_LETTER, 1, true) }
            at == "rind_letter/o1" -> { removeItem(player, Q.LETTER); setVarbit(player, Q.VB_LETTER, 4, true) }
            at == "elstan" -> { removeItem(player, Q.LETTER); setVarbit(player, Q.VB_LETTER, 2, true) }
            at == "rind_delivered" -> { addItemOrDrop(player, 5292, 2); setVarbit(player, Q.VB_LETTER, 3, true) }
            at == "rind_lost" -> addItemOrDrop(player, Q.KELDA_HOPS)
            at == "barmaid2/o3/c1" -> addItemOrDrop(player, Q.KELDA_STOUT)
            at == "dd_stout/o1/c1" && what.contains("gives") -> { if (removeItem(player, Q.KELDA_STOUT)) Q.setStage(player, Q.TALE) }
            at == "dd_stout/o1/c1" -> { openInterface(player, 120); runTask(player, 3) { closeInterface(player); openInterface(player, 170) } }
        }
    }

    private fun seed(player: Player, varbit: Int) {
        if (getVarbit(player, varbit) == 1) return
        setVarbit(player, varbit, 1, true)
        addItemOrDrop(player, Q.KELDA_SEED)
    }

    /** Runs before the last line of a branch that ends the conversation. */
    fun done(player: Player, npc: NPC, at: String) {
        when (at) {
            "dd_first/o1" -> Q.setStage(player, Q.BEER)
            "rowdy_first" -> setVarbit(player, Q.VB_TOLD_ROWDY, 1, true)
            "khorvak/o1" -> setVarbit(player, Q.VB_TOLD_KHORVAK, 1, true)
            "rind_first" -> { Q.setStage(player, Q.GROW); getOrStartTimer<KeldaGrowth>(player) }
            "rind_letter/o2" -> addItemOrDrop(player, Q.LETTER)
            "dd_stout/o1/c1" -> Q.setStage(player, Q.CONDUCTOR)
            "cond1/o0" -> Q.setStage(player, Q.DIRECTOR)
            "director/o2" -> Q.setStage(player, Q.TUNNEL)
            "listen" -> setVarbit(player, Q.VB_LISTENED, 1, true)
            "v_report" -> Q.setStage(player, Q.KEBAB)
        }
    }

    /** An option that is not the quest's: hand the conversation back to whoever owns the NPC. */
    fun other(player: Player, npc: NPC, section: String) {
        val company = TheGiantDwarf.Company.ofNpc(npc.id)
        when {
            company != null -> DialogueLabeller.open(player, DirectorDialogue(company), npc)
            npc.id == KHORVAK -> sendNPCDialogue(player, KHORVAK, "I've got nothing to shay about that right now.", core.game.dialogue.FacialExpression.OLD_DRUNK_LEFT)
            else -> player.dialogueInterpreter.open(npc.id, npc)
        }
    }

    /** Commander Veldaban: true when this quest has something to say (called from The Giant Dwarf's listener). */
    @JvmStatic fun veldaban(player: Player, npc: NPC): Boolean {
        if (!isQuestComplete(player, Quests.THE_GIANT_DWARF)) return false
        val label = when (val stage = Q.stage(player)) {
            0 -> when {
                !isQuestComplete(player, Quests.FISHING_CONTEST) -> "nofish"
                Q.meets(player) -> "v_start"
                else -> return false
            }
            in Q.TALK_DRUNK..Q.TALE -> "v_again"
            Q.CONDUCTOR -> "v_story"
            Q.DIRECTOR -> "v_cond"
            in Q.TUNNEL..Q.FINALE -> "v_dir"
            Q.REPORT -> "v_report"
            Q.KEBAB -> "v_report2"
            else -> if (stage >= Q.COMPLETE) "v_post" else return false
        }
        talk(player, npc, label)
        return true
    }

    /** The player's own director, asked about the tunnel (called from The Giant Dwarf's listener). */
    @JvmStatic fun director(player: Player, npc: NPC): Boolean {
        if (Q.stage(player) != Q.DIRECTOR) return false
        val mine = TheGiantDwarf.company(player)
        if (mine != null && mine.director != npc.id) return false
        talk(player, npc, "director")
        return true
    }

    fun drunkenDwarf(player: Player, npc: NPC) {
        val label = when (Q.stage(player)) {
            Q.TALK_DRUNK -> "dd_first"
            Q.BEER -> "dd_beer"
            Q.SEEDS, Q.GROW -> "dd_seeds"
            Q.BREW -> if (inInventory(player, Q.KELDA_STOUT)) "dd_stout" else "dd_hops"
            Q.GIVE_STOUT -> "dd_stout"
            Q.TALE -> { Q.setStage(player, Q.CONDUCTOR); "dd_after" }
            in Q.CONDUCTOR..Q.KEBAB -> "dd_after"
            else -> { player.dialogueInterpreter.open(npc.id, npc); return }
        }
        talk(player, npc, label)
    }

    fun rind(player: Player, npc: NPC) {
        val stage = Q.stage(player)
        val label = when {
            stage == Q.SEEDS && seedsHeld(player) >= 4 -> "rind_first"
            stage == Q.GROW -> when (getVarbit(player, Q.VB_LETTER)) {
                0 -> "rind_again"
                1 -> "rind_letter"
                2 -> "rind_delivered"
                else -> "rind_after"
            }
            stage == Q.BREW && vat(player) in 69..70 -> "rind_brewing"
            stage == Q.BREW && (vat(player) == 71 || barrel(player) == 3) -> "rind_brewed"
            stage == Q.BREW && vat(player) < 68 && !inInventory(player, Q.KELDA_HOPS) -> "rind_lost"
            stage == Q.BREW -> "rind_harvested"
            getVarbit(player, Q.VB_LETTER) == 2 -> "rind_delivered"
            else -> "rind_after"
        }
        talk(player, npc, label)
    }
}

/** The Kelda patch's clock: weeds come back into an empty patch, seeds grow through four stages, five farming minutes each. */
class KeldaGrowth : PersistTimer(50, "forgettable:kelda", isSoft = true) {
    override fun run(entity: Entity): Boolean {
        val player = entity as? Player ?: return false
        KeldaPatch.tick(player)
        return true
    }
    override fun getTimer(vararg args: Any): RSTimer = KeldaGrowth()
}

object KeldaPatch {
    const val PATCH = 8877
    val STATES = intArrayOf(8861, 8862, 8863, 8864, 8865, 8866, 8867, 8868, 8869)
    private const val ATTR_NEXT = "/save:forgettable:kelda-next"
    private fun now() = (platform.clock.GameClock.millis() / 60000L).toInt() // academy: game clock
    private fun step() = maxOf(1, (platform.scaling.Scaling.farmMillis(5L) / 60000L).toInt())
    fun state(player: Player) = getVarbit(player, Q.VB_PATCH)
    fun set(player: Player, state: Int) {
        setVarbit(player, Q.VB_PATCH, state, true)
        setAttribute(player, ATTR_NEXT, now() + step())
        getOrStartTimer<KeldaGrowth>(player)
    }
    fun tick(player: Player) {
        val state = state(player)
        if (state == 0 || state == 8 || now() < getAttribute(player, ATTR_NEXT, 0)) return
        if (state >= 4) {
            set(player, state + 1)
            if (state + 1 == 8) sendMessage(player, "Perhaps I should take a look and see if my Kelda hops have grown...")
        } else set(player, state - 1)
    }
}

class ForgettableTaleListeners : InteractionListener, InterfaceListener, StartupListener {
    companion object {
        val CONTROL_ROOM: Location = Location.create(1863, 4956, 1)
        val STATION: Location = Location.create(2919, 10165, 0)
        val LISTENING_ROOM: Location = Location.create(1868, 4983, 2)
        val LIBRARY: Location = Location.create(1898, 4965, 2)
        val CAVERN: Location = Location.create(1863, 4940, 2)
        val SMALL: Location = Location.create(1897, 4985, 3)
        val MEDIUM: Location = Location.create(1906, 4986, 3)
        const val KELDAGRIM_CART = 7028
        const val CART = 8924
        const val RETURN_CART = 8925
        const val BOX = 8879
        const val MACHINERY = 8878
        /** Interface, first junction component and junction count for each chasm. */
        val BOARDS = arrayOf(intArrayOf(128, 27, 8), intArrayOf(129, 38, 12), intArrayOf(130, 59, 19))
        /** Green and yellow stones in the start box and the two boxes across each chasm. */
        val STONES = arrayOf(
            arrayOf(1 to 1, 1 to 0, 0 to 1),
            arrayOf(1 to 2, 1 to 0, 1 to 0),
            arrayOf(2 to 2, 1 to 1, 1 to 1)
        )
        val BOX_TEXT = arrayOf(
            arrayOf("You find a green stone and a yellow stone in the storage box. You wonder what you can use these for...",
                "You search the box and find another stone with a green marking on it. Perhaps you should take the cart back to the start and see what you can do with it?",
                "You search the box and find another stone with a yellow marking on it."),
            arrayOf("You find a green stone and two yellow stones in the storage box.",
                "You search the box and find another stone with a green marking on it.",
                "You search the box and find yet another stone with a green marking on it."),
            arrayOf("You find two green stones and two yellow stones in the storage box.",
                "You search the box and find another two stones with markings on them: one green, one yellow.",
                "You search the box and find another two stones with markings on them. Well, you know what to do with those by now...")
        )
        /** The quest helper's answers: junction number to stone (1 green, 2 yellow), for the first box, the second box and the way on. */
        val ANSWERS = arrayOf(
            arrayOf(mapOf(1 to 2, 3 to 1), mapOf(1 to 1, 2 to 2, 5 to 1), mapOf(1 to 2, 3 to 2, 6 to 1, 7 to 1)),
            arrayOf(mapOf(1 to 1, 2 to 2, 5 to 2), mapOf(1 to 2, 3 to 2, 6 to 1, 11 to 1), mapOf(1 to 1, 2 to 1, 4 to 2, 10 to 1, 12 to 2)),
            arrayOf(mapOf(1 to 1, 2 to 1, 4 to 2, 6 to 2), mapOf(1 to 2, 3 to 2, 5 to 2, 7 to 1, 9 to 1, 12 to 1),
                mapOf(1 to 1, 2 to 1, 4 to 2, 6 to 1, 8 to 2, 11 to 1, 14 to 2, 17 to 2))
        )
        /** Where each chasm's two boxes stand: the small platform or the medium one. */
        val PLATFORM = arrayOf(arrayOf(SMALL, SMALL), arrayOf(SMALL, MEDIUM), arrayOf(MEDIUM, SMALL))

        fun room(player: Player) = when (Q.stage(player)) { Q.ROOM1 -> 0; Q.ROOM2 -> 1; Q.ROOM3 -> 2; else -> -1 }
        fun junctions(player: Player, room: Int): Map<Int, Int> =
            (1..BOARDS[room][2]).associateWith { getVarbit(player, Q.VB_JUNCTION + it - 1) }.filterValues { it != 0 }
        fun counts(player: Player) {
            setVarbit(player, Q.VB_GREEN, amountInInventory(player, Q.STONE_GREEN))
            setVarbit(player, Q.VB_YELLOW, amountInInventory(player, Q.STONE_YELLOW))
        }
        /** A new chasm: the board is bare, the boxes full and the last room's stones stay behind. */
        fun resetRoom(player: Player) {
            for (v in Q.VB_JUNCTION..Q.VB_JUNCTION + 18) setVarbit(player, v, 0, true)
            for (v in Q.VB_BOX..Q.VB_BOX + 5) setVarbit(player, v, 0, true)
            removeAll(player, Q.STONE_GREEN); removeAll(player, Q.STONE_YELLOW)
            removeAttribute(player, Ft.ATTR_AT)
            counts(player)
        }
        /** A cart ride: black out, move, fade back in. */
        fun ride(player: Player, to: Location, after: () -> Unit = {}) {
            lock(player, 6)
            openInterface(player, 120)
            player.appearance.rideCart(true); player.appearance.sync()
            runTask(player, 3) {
                teleport(player, to)
                player.appearance.rideCart(false); player.appearance.sync()
                closeInterface(player); openInterface(player, 170)
                runTask(player, 2) { closeInterface(player); after() }
            }
        }
        fun say(player: Player, text: String) = sendPlayerDialogue(player, text)

        /** Into the tunnel from Keldagrim: to wherever the player has got to. */
        fun enterTunnel(player: Player) {
            when (val stage = Q.stage(player)) {
                Q.TUNNEL, Q.ROOM1, Q.ROOM2, Q.ROOM3 -> {
                    if (stage == Q.TUNNEL) { Q.setStage(player, Q.ROOM1); resetRoom(player) }
                    ride(player, CONTROL_ROOM) { firstLook(player) }
                }
                Q.LISTEN -> ride(player, LISTENING_ROOM) { chatter(player) }
                Q.LIBRARY -> ride(player, LIBRARY)
                Q.FINALE -> ride(player, CAVERN) { RedAxeCutscene(player).start() }
            }
        }
        /** The first sight of each chasm: the camera pans across the railroad and the player says a line. */
        fun firstLook(player: Player) {
            val room = room(player)
            if (room < 0 || getVarbit(player, Q.VB_PAN1 + room) == 1) return
            setVarbit(player, Q.VB_PAN1 + room, 1, true)
            ChasmCutscene(player, arrayOf("I'm deep underground now, but how am I supposed to get across here?", "Looks like another chasm I need to cross.",
                "What the Guthix is this? Another chasm? And even more tracks!")[room]).start()
        }
        fun chatter(player: Player) {
            val lines = arrayOf("Blah blah...", "Yak yak...", "Yadda yadda...")
            Ft.LISTENED_TO.forEachIndexed { i, id -> findLocalNPC(player, id)?.let { sendChat(it, lines[i]) } }
        }
        /** The cart at the controls: where the junctions send it. */
        fun rideCart(player: Player) {
            val room = room(player)
            if (room < 0) { enterTunnel(player); return }
            val set = junctions(player, room)
            if (set.isEmpty()) { say(player, "This junction is blocked. I'd better go back to the start and find some way to make it go left or right."); return }
            when (val answer = ANSWERS[room].indexOfFirst { it == set }) {
                0, 1 -> { setAttribute(player, Ft.ATTR_AT, answer + 1); ride(player, PLATFORM[room][answer]) }
                2 -> {
                    Q.setStage(player, arrayOf(Q.LISTEN, Q.LIBRARY, Q.FINALE)[room])
                    resetRoom(player)
                    enterTunnel(player)
                }
                else -> ride(player, CONTROL_ROOM) { say(player, "I've come to a dead end. I'd better get back to the start.") }
            }
        }
        fun searchBox(player: Player, index: Int) {
            val room = room(player)
            if (room < 0 || index !in 0..2 || getVarbit(player, Q.VB_BOX + index) == 1) { sendDialogue(player, "There is nothing more inside this box."); return }
            setVarbit(player, Q.VB_BOX + index, 1, true)
            val (green, yellow) = STONES[room][index]
            if (green > 0) addItemOrDrop(player, Q.STONE_GREEN, green)
            if (yellow > 0) addItemOrDrop(player, Q.STONE_YELLOW, yellow)
            sendDialogue(player, BOX_TEXT[room][index])
        }
        fun ask(player: Player, title: String, yes: () -> Unit) {
            openDialogue(player, object : DialogueFile() {
                override fun handle(componentID: Int, buttonID: Int) {
                    when (stage) {
                        0 -> { interpreter!!.sendOptions(title, "Yes.", "No."); stage = 1 }
                        else -> { end(); if (buttonID == 1) yes() }
                    }
                }
            })
        }
        /** A paper of the library on the journal scroll. */
        fun read(player: Player, title: String, text: Array<String>) {
            openInterface(player, 275)
            for (i in 0..310) setInterfaceText(player, "", 275, i)
            setInterfaceText(player, "<col=8A0808>$title</col>", 275, 2)
            var ln = 11
            for (paragraph in text) {
                for (l in splitLines(paragraph, 60)) setInterfaceText(player, l, 275, ln++)
                ln++
            }
        }
        /** A kebab and a beer in the Laughing Miner end the quest. */
        fun feast(player: Player, attr: String) {
            if (Q.stage(player) != Q.KEBAB || !Ft.PUB.insideBorder(player)) return
            setAttribute(player, attr, true)
            if (getAttribute(player, Ft.ATTR_ATE, false) && getAttribute(player, Ft.ATTR_DRANK, false)) PubCutscene(player).start()
        }
    }

    override fun startup() {
        // the carts and boxes the cache leaves to the server: Keldagrim's southern track, and the two platforms across the chasms
        addLastingScenery(Scenery(KELDAGRIM_CART, Location.create(2919, 10164, 0), 10, 1))
        addLastingScenery(Scenery(BOX, Location.create(1898, 4985, 3), 10, 0))
        addLastingScenery(Scenery(RETURN_CART, Location.create(1897, 4987, 3), 10, 0))
        addLastingScenery(Scenery(BOX, Location.create(1905, 4985, 3), 10, 0))
        addLastingScenery(Scenery(RETURN_CART, Location.create(1906, 4984, 3), 10, 0))
    }

    override fun defineListeners() {
        on(Ft.DRUNKEN_DWARF, IntType.NPC, "talk-to") { player, node -> Ft.drunkenDwarf(player, node as NPC); return@on true }
        on(Ft.RIND, IntType.NPC, "talk-to") { player, node -> Ft.rind(player, node as NPC); return@on true }
        on(Ft.ROWDY, IntType.NPC, "talk-to") { player, node ->
            if (Q.stage(player) == Q.SEEDS && getVarbit(player, Q.VB_SEED_ROWDY) == 0)
                Ft.talk(player, node as NPC, if (getVarbit(player, Q.VB_TOLD_ROWDY) == 0) "rowdy_first" else "rowdy_again")
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(Ft.GAUSS, IntType.NPC, "talk-to") { player, node ->
            if (Q.stage(player) == Q.SEEDS && getVarbit(player, Q.VB_SEED_GAUSS) == 0) {
                Ft.talk(player, node as NPC, if (getVarbit(player, Q.VB_TOLD_GAUSS) == 0) "gauss" else "gauss_again")
                setVarbit(player, Q.VB_TOLD_GAUSS, 1, true)
            } else sendNPCDialogue(player, Ft.GAUSS, "A good day to you, sir!", core.game.dialogue.FacialExpression.OLD_HAPPY)
            return@on true
        }
        on(Ft.BARMAID, IntType.NPC, "talk-to") { player, node ->
            when (Q.stage(player)) {
                in Q.BEER..Q.GROW -> Ft.talk(player, node as NPC, "barmaid")
                Q.BREW, Q.GIVE_STOUT -> Ft.talk(player, node as NPC, "barmaid2")
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(Ft.BARMAN, IntType.NPC, "talk-to") { player, node ->
            when (Q.stage(player)) {
                in Q.BEER..Q.GROW -> Ft.talk(player, node as NPC, "barman")
                Q.BREW, Q.GIVE_STOUT -> Ft.talk(player, node as NPC, if (inInventory(player, Q.KELDA_STOUT)) "barman2" else "barman")
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        on(Ft.CONDUCTOR, IntType.NPC, "talk-to") { player, node ->
            when (Q.stage(player)) {
                Q.CONDUCTOR -> Ft.talk(player, node as NPC, "cond1")
                Q.DIRECTOR -> Ft.talk(player, node as NPC, "cond2")
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        onUseWith(IntType.NPC, Q.LETTER, Ft.ELSTAN) { player, _, with ->
            if (getVarbit(player, Q.VB_LETTER) == 1) Ft.talk(player, with as NPC, "elstan")
            return@onUseWith true
        }
        on(Q.LETTER, IntType.ITEM, "read") { player, _ -> sendMessage(player, "The letter is sealed. It is addressed to Elstan, south of Falador."); return@on true }
        on(Q.KELDA_STOUT, IntType.ITEM, "drink") { player, _ ->
            say(player, "This stout seems absolutely vile and disgusting. Besides, I'm supposed to bring it to my drunken, kebab obsessed friend.")
            return@on true
        }
        on(intArrayOf(Q.STONE_GREEN, Q.STONE_YELLOW), IntType.ITEM, "drop") { player, _ -> sendDialogue(player, "You'd better hang on to this, it looks important."); return@on true }
        on(Q.KEBAB_ITEM, IntType.ITEM, "eat") { player, node ->
            Consumables.getConsumableById(node.id)?.consumable?.consume(node as Item, player)
            feast(player, Ft.ATTR_ATE)
            return@on true
        }
        on(Q.BEER_ITEM, IntType.ITEM, "drink") { player, node ->
            Consumables.getConsumableById(node.id)?.consumable?.consume(node as Item, player)
            feast(player, Ft.ATTR_DRANK)
            return@on true
        }

        // the Kelda patch in the palace garden
        val patch = intArrayOf(KeldaPatch.PATCH) + KeldaPatch.STATES
        onUseWith(IntType.SCENERY, intArrayOf(5341, Q.KELDA_SEED, 6032, 6034, 952), *patch) { player, used, _ ->
            val state = KeldaPatch.state(player)
            when (used.id) {
                5341 -> when {
                    Q.stage(player) < Q.GROW -> say(player, "I'd better ask the gardener for permission to use this patch first.")
                    state >= 3 -> sendMessage(player, "This patch doesn't need weeding right now.")
                    else -> {
                        animate(player, Animation(2273)); lock(player, 3)
                        runTask(player, 3) { KeldaPatch.set(player, state + 1); addItemOrDrop(player, 6055); rewardXP(player, Skills.FARMING, 4.0) }
                    }
                }
                Q.KELDA_SEED -> when {
                    Q.stage(player) < Q.GROW -> say(player, "I'd better ask the gardener for permission to use this patch first.")
                    state < 3 -> sendMessage(player, "This patch needs weeding first.")
                    state > 3 -> sendMessage(player, "There is already something growing in this patch.")
                    !inInventory(player, 5343) -> sendMessage(player, "You need a seed dibber to plant seeds.")
                    amountInInventory(player, Q.KELDA_SEED) < 4 -> sendMessage(player, "You need 4 seeds to plant a hops patch.")
                    else -> {
                        removeItem(player, Item(Q.KELDA_SEED, 4))
                        animate(player, Animation(2291)); lock(player, 3)
                        KeldaPatch.set(player, 4)
                        sendMessage(player, "You plant 4 Kelda seeds in the hops patch.")
                    }
                }
                952 -> harvest(player)
                else -> sendMessage(player, "The soil in this patch is very rich - it's doesn't need compost.")
            }
            return@onUseWith true
        }
        on(patch, IntType.SCENERY, "inspect") { player, _ ->
            sendMessage(player, if (KeldaPatch.state(player) == 8) "This is a hops patch. The soil has not been treated. The patch (Crop) is fully grown."
                else "This is a hops patch. The soil has not been treated. The patch has something growing in it.")
            return@on true
        }
        on(patch, IntType.SCENERY, "harvest") { player, _ -> harvest(player); return@on true }

        // Keldagrim's southern track and the tunnels
        on(KELDAGRIM_CART, IntType.SCENERY, "ride") { player, _ ->
            when {
                Q.stage(player) < Q.TUNNEL -> sendMessage(player, "The tunnel this track leads into is boarded up.")
                Q.stage(player) >= Q.REPORT -> sendMessage(player, "You can't remember why you would want to go down there.")
                player.equipment[3] != null || player.equipment[5] != null -> sendMessage(player, "You need both hands free to ride this cart.")
                else -> enterTunnel(player)
            }
            return@on true
        }
        on(CART, IntType.SCENERY, "ride") { player, _ -> rideCart(player); return@on true }
        on(CART, IntType.SCENERY, "return") { player, _ -> ask(player, "Return to Keldagrim?") { ride(player, STATION) }; return@on true }
        on(8881, IntType.SCENERY, "go-through") { player, _ -> ask(player, "Return to Keldagrim?") { ride(player, STATION) }; return@on true }
        on(RETURN_CART, IntType.SCENERY, "ride") { player, _ ->
            ride(player, CONTROL_ROOM) { sendDialogue(player, "You take the minecart back to the start point.") }
            return@on true
        }
        on(BOX, IntType.SCENERY, "search") { player, node ->
            searchBox(player, if (node.location.z == 1) 0 else getAttribute(player, Ft.ATTR_AT, 0).let { if (it == 0) -1 else it })
            return@on true
        }
        on(MACHINERY, IntType.SCENERY, "control") { player, _ ->
            val room = room(player)
            if (room < 0) return@on true
            if (junctions(player, room).isEmpty() && !inInventory(player, Q.STONE_GREEN) && !inInventory(player, Q.STONE_YELLOW))
                sendDialogue(player, "You look at the strange machinery and feel as if you're missing something... perhaps something to put into those strange holes in the stone slab?")
            else { counts(player); openInterface(player, BOARDS[room][0]) }
            return@on true
        }
        on(Ft.LISTENED_TO, IntType.NPC, "listen-to") { player, node -> Ft.talk(player, node as NPC, "listen"); return@on true }
        // the caves between the rooms: 8883 leads back to the controls, 8884 onward
        on(8883, IntType.SCENERY, "enter") { player, _ -> ride(player, CONTROL_ROOM); return@on true }
        on(8884, IntType.SCENERY, "enter") { player, node ->
            when {
                node.location.y > 4975 -> if (getVarbit(player, Q.VB_LISTENED) == 0) say(player, "I should stay and listen for a bit longer...") else {
                    Q.setStage(player, Q.ROOM2); resetRoom(player); ride(player, CONTROL_ROOM) { firstLook(player) }
                }
                node.location.y > 4950 -> if (getVarbit(player, Q.VB_BOOKCASE) + getVarbit(player, Q.VB_PAPER1) + getVarbit(player, Q.VB_PAPER2) < 3)
                    say(player, "I should explore this room fully before moving on. I should be able to find out a little bit more.")
                else ask(player, "Move deeper into the mines?") { Q.setStage(player, Q.ROOM3); resetRoom(player); ride(player, CONTROL_ROOM) { firstLook(player) } }
                else -> sendMessage(player, "The Red Axe's soldiers are that way.")
            }
            return@on true
        }
        // the library
        on(8910, IntType.SCENERY, "search") { player, node ->
            if (node.location != Location.create(1904, 4967, 2)) { sendDialogue(player, "You thoroughly search the bookcase but find no other books about the Red Axe."); return@on true }
            sendMessage(player, if (getVarbit(player, Q.VB_BOOKCASE) == 0) "You find an interesting book that seems to contain a lot of data about Red Axe employees. You should read it fully before continuing."
                else "You take the Red Axe Employee Records book from its shelf again.")
            setVarbit(player, Q.VB_BOOKCASE, 1, true)
            read(player, "Red Axe Employee Records", FtPapers.EMPLOYEE_RECORDS)
            return@on true
        }
        on(8914, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You find a copy of a letter, addressed to the boatman that brought you to Keldagrim a while back.")
            setVarbit(player, Q.VB_PAPER1, 1, true)
            read(player, "Letter", FtPapers.BOATMAN_LETTER)
            return@on true
        }
        on(8915, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You find something that seems to shed some light on what happened to the drunken dwarf in Keldagrim. You should read it carefully before moving on.")
            setVarbit(player, Q.VB_PAPER2, 1, true)
            read(player, "Report on Intruder", FtPapers.INTRUDER_REPORT)
            return@on true
        }
        on(8916, IntType.SCENERY, "search") { player, _ ->
            say(player, "Statistical data, salary structures, shopping lists... no, I don't think there's anything interesting here.")
            return@on true
        }
    }

    private fun harvest(player: Player) {
        when {
            KeldaPatch.state(player) != 8 -> sendMessage(player, "There is nothing to harvest here.")
            !inInventory(player, 952) -> sendMessage(player, "You need a spade to do that.")
            freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space to do that.")
            else -> {
                animate(player, Animation(830)); lock(player, 2)
                KeldaPatch.set(player, 3)
                addItem(player, Q.KELDA_HOPS)
                sendMessage(player, "You harvest the Kelda hops.")
                if (Q.stage(player) == Q.GROW) Q.setStage(player, Q.BREW)
            }
        }
    }

    override fun defineInterfaceListeners() {
        for ((room, board) in BOARDS.withIndex()) {
            onOpen(board[0]) { player, _ -> counts(player); return@onOpen true }
            on(board[0]) { player, _, _, buttonID, _, _ ->
                val junction = buttonID - board[1]
                if (junction !in 0 until board[2] || room(player) != room) return@on true
                val varbit = Q.VB_JUNCTION + junction
                // one click a green stone, a second yellow, a third takes the stone out
                when (getVarbit(player, varbit)) {
                    0 -> when {
                        removeItem(player, Q.STONE_GREEN) -> setVarbit(player, varbit, 1, true)
                        removeItem(player, Q.STONE_YELLOW) -> setVarbit(player, varbit, 2, true)
                        else -> sendMessage(player, "You have no stones left to place.")
                    }
                    1 -> { addItem(player, Q.STONE_GREEN); setVarbit(player, varbit, if (removeItem(player, Q.STONE_YELLOW)) 2 else 0, true) }
                    else -> { addItem(player, Q.STONE_YELLOW); setVarbit(player, varbit, 0, true) }
                }
                counts(player)
                return@on true
            }
        }
    }
}

/** Khorvak's talk-to, apart from the rest so that another quest's claim on him cannot take the tunnels down with it. */
/** Khorvak's options belong to Between a Rock... (BetweenARockListeners), which asks this first. */
object ForgettableTaleKhorvak {
    /** True when Forgettable Tale has his seed to give: talk-to, or a dwarven stout handed over ([stout]). */
    @JvmStatic fun answer(player: Player, npc: NPC, stout: Boolean = false): Boolean {
        if (Q.stage(player) != Q.SEEDS || getVarbit(player, Q.VB_SEED_KHORVAK) != 0) return false
        Ft.talk(player, npc, if (stout) "khorvak/o1/o0/c0" else if (getVarbit(player, Q.VB_TOLD_KHORVAK) == 0) "khorvak" else "khorvak_again")
        return true
    }
}
