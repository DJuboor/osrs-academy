package content.quest.ratcatchers

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.wrapWords
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.skill.summoning.Pet
import content.skill.summoning.Pets
import content.quest.ratcatchers.Ratcatchers.CatKind
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.quest.ratcatchers.Ratcatchers.Companion as R

/** Cats: chasing rats, the rat pole, Felkrash's training and naming, the snake charmer's price. */
object RcCats {
    const val ATTR_NAME = "/save:ratcatchers:cat-name"
    val SEWERS = ZoneBorders(3151, 9855, 3290, 9919)
    val CAT_ITEMS: IntArray = Pets.values().filter { it.name.startsWith("CAT") || it == Pets.HELLCAT || it.name.startsWith("WILY_") }
        .flatMap { listOf(it.babyItemId, it.grownItemId, it.overgrownItemId) }.filter { it > 0 }.toIntArray()
    val MANSION_RATS = intArrayOf(2974, 2975, 2976, 2977, 2978, 2979) // the party rats: wrappers on VC_RATON_OFF1..6 showing rat 2980
    private val NOT_PREY = intArrayOf(NPCs.KING_RAT_2982) + (3007..3018).toList() + MANSION_RATS

    /** How often each cat catches what it chases (in a hundred). */
    fun catchChance(kind: CatKind) = when (kind) { CatKind.KITTEN -> 20; CatKind.CAT -> 60; CatKind.WILY -> 85; CatKind.LAZY -> 40; else -> 0 }

    /**
     * The cat's "Chase vermin" (KittenInteractDialogue): any rat near the cat, the mansion's party rats by their own
     * varbits. False when there is no rat in reach, so the old "cannot get to its prey" stands.
     */
    fun chase(player: Player): Boolean {
        val cat = R.cat(player) ?: return false
        val kind = R.kind(cat.itemId)
        val mansion = Mansion.GROUNDS.insideBorder(player)
        val at = cat.properties.teleportLocation ?: cat.location // just called to your side: where it lands this tick
        val rat = RegionManager.getLocalNPCs(player.location, 10).filter {
            it.isActive && it.location.z == at.z && it.location.getDistance(at) < 8 &&
                if (mansion) it.id in MANSION_RATS && getVarbit(player, R.MANSION_RAT[MANSION_RATS.indexOf(it.id)]) == 0
                else it.id !in NOT_PREY && it.name.lowercase().let { n -> n == "rat" || n == "giant rat" || n == "mouse" || n.endsWith(" rat") }
        }.minByOrNull { it.location.getDistance(at) } ?: return false
        if (kind == CatKind.OVERGROWN) { sendMessage(player, "Your cat is too fat and lazy to chase rats."); return true }
        cat.sendChat("Meeeoooooowwww!")
        Pathfinder.find(cat, rat).walk(cat)
        rat.sendChat("Eeek!")
        runTask(player, 5) {
            if (!rat.isActive || player.familiarManager.familiar != cat) return@runTask
            if (RandomFunction.random(100) >= catchChance(kind)) { cat.call(); sendMessage(player, "The rat manages to get away!"); return@runTask }
            caught(player, cat, rat, mansion)
        }
        return true
    }

    /**
     * A caught rat comes back 50 ticks later, as the world's own pulse: a task on the player died when they logged out
     * first, and poofClear's invisibility outlived init, so the sewers and Dave's basement emptied for good.
     */
    fun comeBack(rat: NPC) = submitWorldPulse(object : Pulse(50) {
        override fun pulse(): Boolean {
            if (!rat.isActive) { rat.isInvisible = false; rat.init() }
            return true
        }
    })

    private fun caught(player: Player, cat: Pet, rat: NPC, mansion: Boolean) {
        val total = getAttribute(player, R.ATTR_RATS_CAUGHT, 0) + 1
        setAttribute(player, R.ATTR_RATS_CAUGHT, total)
        if (mansion) {
            setVarbit(player, R.MANSION_RAT[MANSION_RATS.indexOf(rat.id)], 1, true)
            sendChat(player, "Hey well done puss, you got it!")
            cat.call()
            ratPole(player)
            if (R.MANSION_RAT.all { getVarbit(player, it) == 1 } && R.stage(player) == R.IN_MANSION) {
                R.setStage(player, R.MANSION_CLEAR)
                RcTalk.play(player, "Rat Catchers Mansion/Upon clearing out Rat Catchers Mansion")
            }
            return
        }
        val at = rat.location
        rat.sendChat("Squeak!")
        poofClear(rat)
        comeBack(rat)
        sendMessage(player, "Your cat catches the rat.")
        cat.call()
        if (R.kind(cat.itemId) == CatKind.LAZY && RandomFunction.random(5) == 0) {
            val wily = Pets.forId(cat.itemId)!!.babyItemId
            player.familiarManager.morphPet(Item(wily), false, cat.location, cat.details.hunger, 0.0)
            sendMessage(player, "Your cat is lean and keen to hunt again.")
        }
        if (R.stage(player) == R.CATCH_EIGHT && SEWERS.insideBorder(at)) {
            val n = getAttribute(player, R.ATTR_SEWER_RATS, 0) + 1
            setAttribute(player, R.ATTR_SEWER_RATS, n)
            if (n >= 8) { R.setStage(player, R.CAUGHT_EIGHT); RcTalk.play(player, "Varrock Sewers/Upon catching eight rats"); return }
        }
        ratPole(player)
    }

    /** "Do you want to add a rat to the pole?" (RS transcript, "Caught a rat with a rat pole"). */
    fun ratPole(player: Player) {
        val pole = R.RAT_POLES.firstOrNull { inInventory(player, it) && it != Items.RAT_POLE_6779 } ?: return
        openDialogue(player, object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> { options("Yes.", "No.", title = "Do you want to add a rat to the pole?"); stage = 1 }
                    1 -> {
                        end()
                        if (buttonID == 1 && removeItem(player!!, pole)) {
                            addItem(player!!, pole + 1)
                            sendMessage(player!!, "You add a rat to the pole.")
                            if (pole + 1 == Items.RAT_POLE_6779) player!!.achievementDiaryManager.finishTask(player!!, DiaryType.VARROCK, 1, 3)
                        }
                    }
                }
            }
        })
    }

    /** Felkrash trains an overgrown cat (on the ground, or in the backpack) into a wily cat. */
    fun trainWily(player: Player) {
        val cat = R.cat(player)
        if (cat != null && R.kind(cat.itemId) == CatKind.OVERGROWN) {
            val wily = wilyFor(cat.itemId)
            player.familiarManager.addDetails(wily, cat.details)
            player.familiarManager.morphPet(Item(wily), false, cat.location, cat.details.hunger, 0.0)
            sendChat(player.familiarManager.familiar, "Meeow Meeeoow!")
            return
        }
        val item = player.inventory.toArray().filterNotNull().firstOrNull { R.kind(it.id) == CatKind.OVERGROWN } ?: return
        if (removeItem(player, item.id)) addItem(player, wilyFor(item.id))
    }

    private fun wilyFor(overgrown: Int): Int {
        val pet = Pets.forId(overgrown)
        if (pet == Pets.HELLCAT) return Items.WILY_HELLCAT_7585
        val colour = Pets.values().filter { it.name.startsWith("CAT") }.indexOf(pet).coerceIn(0, 5)
        return Items.WILY_CAT_6555 + colour
    }

    /** A name of up to six letters for a wily or lazy cat (Felkrash, after the quest). */
    fun rename(player: Player) {
        val cat = R.cat(player)
        val owns = (cat != null && R.kind(cat.itemId) in arrayOf(CatKind.WILY, CatKind.LAZY)) || player.inventory.toArray().filterNotNull().any { R.kind(it.id) in arrayOf(CatKind.WILY, CatKind.LAZY) }
        if (!owns) { openDialogue(player, RcTalk.Lines(NPCs.FELKRASH_2951, "I'll only help you name wily or lazy cats. Bring me one and I'll help you out.")); return }
        sendInputDialogue(player, InputType.STRING_SHORT, "Enter a name for your cat (up to six letters):") { value ->
            val name = value.toString().filter { it.isLetter() }.take(6).lowercase().replaceFirstChar { it.uppercase() }
            if (name.isEmpty()) return@sendInputDialogue
            setAttribute(player, ATTR_NAME, name)
            if (R.cat(player) != null && R.catspeak(player))
                openDialogue(player, RcTalk.Lines(-1, "C:Hey ${player.username.replaceFirstChar { it.uppercase() }}, you finally got around to naming me.", "P:Sorry I took so long, $name, it took a while to come up with a name for you."))
            else if (R.cat(player) != null) openDialogue(player, RcTalk.Lines(-1, "P:So cat, what do you think of the name?", "C:Miaaow!"))
        }
    }

    /** The snake charmer sells the flute and the music: the music always, the flute unless one is already owned. */
    fun buyTune(player: Player, price: Int) {
        if (!removeItem(player, Item(Items.COINS_995, price))) { sendMessage(player, "You don't have enough coins."); return }
        addItemOrDrop(player, Items.MUSIC_SCROLL_6769)
        if (!hasAnItem(player, Items.SNAKE_CHARM_4605).exists()) addItemOrDrop(player, Items.SNAKE_CHARM_4605)
        R.setStage(player, R.HAVE_TUNE)
    }
}

/** The scenes: the fade of the directions and The Face's story, and the rats walking into the sea at Port Sarim. */
object RcScenes {
    val MANSION_START = Location(2847, 5066, 0)
    val DOCK = Location(3028, 3229, 0)

    fun fade(player: Player, then: (() -> Unit)? = null) {
        lock(player, 4)
        openInterface(player, Components.FADE_TO_BLACK_120)
        runTask(player, 3) {
            then?.invoke()
            openInterface(player, Components.FADE_FROM_BLACK_170)
        }
    }

    /** "Rats start appearing out of nowhere, seemingly drawn to your music." (RS transcript, "A little melody"). */
    fun charm(player: Player) {
        lock(player, 18)
        animate(player, 2903) // RATCATCHER_WALK_WITH_FLUTE
        sendMessage(player, "Rats start appearing out of nowhere, seemingly drawn to your music.")
        val rats = (1..8).map {
            val at = getPathableRandomLocalCoordinate(player, 6, player.location)
            NPC(NPCs.RAT_2980, at).also { r -> r.isRespawn = false; r.isWalks = false; r.init() }
        }
        runWorldTask(2) {
            forceWalk(player, DOCK, "smart")
            rats.forEach { r -> forceWalk(r, DOCK.transform(RandomFunction.random(-1, 2), RandomFunction.random(-2, 3), 0), "smart") }
        }
        rats.forEachIndexed { i, r ->
            runWorldTask(9 + i) {
                animate(r, 2894) // RAT_PIER_DEATH
                sendGraphics(Graphics(68), r.location) // water splash
                runWorldTask(2) { r.clear() }
            }
        }
        runWorldTask(18) {
            sendMessage(player, "Each rat in turn throws itself into the water and drowns.")
            animate(player, -1)
            R.setStage(player, R.RATS_DROWNED)
        }
    }
}

/** The quest's objects and items. */
class RatcatchersListeners : InteractionListener {

    companion object {
        const val FLUTE = 282          // ratcatcher_flute
        const val MUSIC = 283          // ratcatcher_flute_music
        val NOTE_FINGERS = intArrayOf(63, 62, 60, 56, 48, 32, 1, 24) // the eight holes' values on VC_FINGERS_CURRENT, buttons 13..20
        /** The music scroll's tune, page by page (interface 283): D, G, E, F#, high D, B, C#, A. */
        val TUNE = intArrayOf(0, 3, 1, 2, 0, 5, 6, 4)
        val TUNE_HIGH = booleanArrayOf(false, false, false, false, true, false, false, false)
        /** Each note's sound, low and an octave up (Jagex's charmflute_ names); the last two holes have no higher one. */
        val NOTE_LOW = intArrayOf(1836, 1837, 1838, 1841, 1831, 1832, 1821, 1822)
        val NOTE_HIGH = intArrayOf(1824, 1825, 1826, 1829, 1819, 1820, -1, -1)
        const val ATTR_PAGE = "ratcatchers:flute-page"
        const val ATTR_NOTES = "ratcatchers:flute-notes"

        val KING_RAT_TILE = Location(3271, 3379, 1)
        val CAT_TILE = Location(3272, 3379, 1)
        val WAREHOUSE = ZoneBorders(3263, 3375, 3274, 3386, 1)
        val KELDAGRIM_HOLE = Location(2933, 10212, 0)
        val FISH = intArrayOf(Items.SHRIMPS_315, Items.ANCHOVIES_319, Items.SARDINE_325, Items.SALMON_329, Items.TROUT_333, Items.COD_339,
            Items.HERRING_347, Items.PIKE_351, Items.MACKEREL_355, Items.TUNA_361, Items.BASS_365, Items.SWORDFISH_373, Items.LOBSTER_379, Items.RAW_KARAMBWANJI_3150)

        private val MANUAL = arrayOf(
            "Disclaimer/Warning:", "Rat pit fighting is dangerous for the ill prepared. Lots of cats have died taking part in the past and many more will surely die in the future. This needless death can be avoided completely by adopting the correct precautions.",
            "Objective:", "The aim of rat pit fighting is to train your cat in a fun and profitable manner. Rules vary from pit to pit.", "Each pit allows a certain type of cat fight there e.g. the Ardougne pit only permits kittens to fight in it.",
            "How to challenge:", "To compete you must have the correct type of cat for the pit and have some spare change. If you have both of these, you can then challenge another cat trainer.", "The player you challenge must also possess the correct type of cat and some money.", "Before you proceed to the bidding stage tactics should be discussed with your cat.",
            "Tactics:", "A player should tell their cat what sort of strategy they should adopt. To do this competitors should wear an amulet of catspeak when initiating a fight and accepting a challenge.", "Cautious tactics should be adopted by those who are unwilling to part with their cat.", "Using these tactics will aid the cat in terms of increased defence bonuses but penalise them as their cats will get out of the pits faster rather than risking death.", "Using no tactics or aggressive tactics will result in your cat fighting to the death. Aggressive tactics increase your cat's attack levels.",
            "Bidding:", "Once a challenge has been accepted and both cats advised on tactics the bidding takes place.", "Both owners can place a small wager on the outcome of the match. This wager must be the same for both sides.",
            "Winning and losing:", "Rules differ for each pit, in the kitten pits of Ardougne the first cat to kill 5 rats is declared the winner, this number varies throughout other pits.", "If your cat dies during a fight or runs away your opponent is declared the winner.", "Cats tire quickly and after a certain period of time become too exhausted to continue fighting, in this case the cat with the largest number of kills is declared the winner.", "If both cats have killed the same number of rats, the match is declared a draw.",
            "Benefits:", "Winning a rat pit fight increases cats' happiness, matures them faster, improves their hunting skills and keeps them more active.", "Even losing in a fight will benefit your cat (provided it doesn't die). As with everything in life, it's the taking part which matters.")

        /** The manual (OSRS wiki Transcript:Book (Ratpits)), wrapped onto the 11-line pages of book 49. */
        val MANUAL_PAGES: Array<PageSet> by lazy {
            val pages = MANUAL.flatMap { wrapWords(it, 27) + "" }.chunked(11)
            pages.chunked(2).map { pair ->
                PageSet(*pair.mapIndexed { side, page -> Page(*page.mapIndexed { i, t -> BookLine(t, 55 + side * 11 + i) }.toTypedArray()) }.toTypedArray())
            }.toTypedArray()
        }

        fun portSarimDocks(player: Player) = inBorders(player, RcTalk.PORT_SARIM) && player.location.z == 0

        fun notes(player: Player): IntArray = getAttribute<IntArray?>(player, ATTR_NOTES, null) ?: IntArray(16) { -1 }.also { setAttribute(player, ATTR_NOTES, it) }

        fun showPage(player: Player) {
            val page = getAttribute(player, ATTR_PAGE, 0)
            val n = notes(player)
            setInterfaceText(player, "Page ${page + 1} of 8", FLUTE, 11)
            setVarbit(player, R.FLUTE_FINGERS, if (n[page] >= 0) NOTE_FINGERS[n[page]] else 0)
            setVarbit(player, R.FLUTE_HIGH, if (n[page + 8] == 1) 1 else 0)
        }
    }

    override fun defineListeners() {
        // Jimmy's directions
        on(Items.DIRECTIONS_6770, IntType.ITEM, "read") { player, _ ->
            if (Mansion.GROUNDS.insideBorder(player)) openDialogue(player, RcTalk.Lines(0, "P:Directions to... here, actually! I'd better hold onto them until I complete Jimmy's task."))
            else RcTalk.play(player, "Ardougne/Reading directions")
            true
        }

        // The mansion: the gates out, the trellis up to the balcony
        on(Scenery_GATES, IntType.SCENERY, "open") { player, _ ->
            openDialogue(player, object : DialogueFile() {
                override fun handle(componentID: Int, buttonID: Int) {
                    when (stage) {
                        0 -> { options("Yes, let's get out of here!", "No I've changed my mind.", title = "Do you want to leave the grounds?"); stage = 1 }
                        else -> { end(); if (buttonID == 1) RcScenes.fade(player!!) { teleport(player!!, Mansion.ARDOUGNE_RETURN) } }
                    }
                }
            })
            true
        }
        on(Scenery_TRELLIS, IntType.SCENERY, "climb-up") { player, node ->
            Mansion.reached(player, 2)
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, Location(node.location.x, 5104, 1))
            true
        }
        on(Scenery_TRELLIS, IntType.SCENERY, "look-up") { player, _ -> sendMessage(player, "The trellis leads up to a balcony."); true }
        on(Scenery_TRELLIS_TOP, IntType.SCENERY, "climb-down") { player, node ->
            if (R.stage(player) >= R.MANSION_CLEAR && R.stage(player) < R.SEE_JACK) RcScenes.fade(player) { teleport(player, Mansion.ARDOUGNE_RETURN) }
            else ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, Location(node.location.x, 5106, 0))
            true
        }

        // Jack's warehouse: poisoned cheese on the four rat holes
        onUseWith(IntType.ITEM, Items.RAT_POISON_24, Items.CHEESE_1985) { player, _, cheese ->
            if (removeItem(player, cheese.asItem())) { addItem(player, Items.POISONED_CHEESE_6768); sendMessage(player, "You pour a tiny drop of rat poison on the cheese.") }
            true
        }
        on(Items.POISONED_CHEESE_6768, IntType.ITEM, "eat") { player, _ ->
            openDialogue(player, RcTalk.Lines(0, "P:Um... let me think about this one.", "P:No! That would be stupid.")); true
        }
        onUseAnyWith(IntType.SCENERY, *RATHOLES) { player, used, hole ->
            val i = RATHOLES.indexOf(hole.id)
            when {
                getVarbit(player, R.RATHOLE[i]) == 1 -> openDialogue(player, RcTalk.Lines(0, "P:Putting things in poisoned rat holes isn't my idea of fun."))
                used.id == Items.CHEESE_1985 -> if (removeItem(player, used.asItem())) {
                    sendMessage(player, "You place the cheese near the rat hole.")
                    sendMessage(player, "You hear the scuttling of little animal feet, followed quickly by the sounds of something devouring the cheese.")
                }
                used.id != Items.POISONED_CHEESE_6768 -> openDialogue(player, RcTalk.Lines(0, "P:Putting random things in rat holes isn't my idea of fun."))
                R.stage(player) != R.POISON_HOLES -> sendMessage(player, "Nothing interesting happens.")
                removeItem(player, used.asItem()) -> {
                    setVarbit(player, R.RATHOLE[i], 1, true)
                    RcTalk.play(player, "Poisoning the rat holes/Poisoning one hole")
                    if (R.RATHOLE.all { getVarbit(player, it) == 1 }) R.setStage(player, R.HOLES_POISONED)
                }
            }
            true
        }

        // The King rat, through the hole in the wall
        onUseAnyWith(IntType.SCENERY, Scenery_HOLE_IN_WALL) { player, used, _ ->
            when {
                used.id in RcCats.CAT_ITEMS -> {
                    if (R.stage(player) != R.KILL_KING_RAT) { sendMessage(player, "Your cat has no reason to go in there."); return@onUseAnyWith true }
                    if (KingRat.fighting(player)) return@onUseAnyWith true
                    setAttribute(player, "ratcatchers:cat-for-fight", used.id)
                    RcTalk.play(player, "Going after the king rat")
                }
                used.id in FISH -> KingRat.feed(player, used.id)
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            true
        }

        // Smokin' Joe's rat hole
        onUseWith(IntType.ITEM, Items.WEEDS_6055, Items.EMPTY_POT_1931) { player, weeds, pot ->
            if (removeItem(player, weeds.asItem()) && removeItem(player, pot.asItem())) { addItem(player, Items.POT_OF_WEEDS_6771); sendMessage(player, "You stuff the weeds into the pot.") }
            true
        }
        onUseWith(IntType.ITEM, Items.TINDERBOX_590, Items.POT_OF_WEEDS_6771) { player, _, pot ->
            if (removeItem(player, pot.asItem())) { addItem(player, Items.SMOULDERING_POT_6772); sendMessage(player, "You light the weeds in the pot. They start to smoulder.") }
            true
        }
        onUseAnyWith(IntType.SCENERY, Scenery_KELDAGRIM_RATHOLE) { player, used, hole ->
            when {
                used.id != Items.SMOULDERING_POT_6772 -> sendMessage(player, "Nothing interesting happens.")
                hole.location != KELDAGRIM_HOLE -> sendMessage(player, "There is a draught blowing out of this rat hole.")
                R.stage(player) != R.SMOKE_RATS -> sendMessage(player, "Nothing interesting happens.")
                else -> Smoke.smoke(player, hole.location)
            }
            true
        }

        // The snake charm, its music, the manual, the rat pole
        on(Items.SNAKE_CHARM_4605, IntType.ITEM, "play") { player, _ ->
            setAttribute(player, ATTR_PAGE, 0)
            setAttribute(player, ATTR_NOTES, IntArray(16) { -1 }) // a fresh sheet each time the flute is lifted
            openInterface(player, FLUTE)
            showPage(player)
            true
        }
        on(Items.MUSIC_SCROLL_6769, IntType.ITEM, "read") { player, _ -> openInterface(player, MUSIC); true }
        on(Items.BOOK_6767, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "The RatPits Manual", MANUAL_PAGES); true }
            true
        }
        on(R.RAT_POLES.drop(1).toIntArray(), IntType.ITEM, "remove-rat") { player, pole ->
            if (removeItem(player, pole.asItem())) { addItem(player, pole.id - 1); sendMessage(player, "You remove a rat from the pole and throw it away.") }
            true
        }

        // The rat pits' ways in and out
        on(intArrayOf(Scenery_MANHOLE, Scenery_ARDOUGNE_LADDER, Scenery_KELDAGRIM_STAIRS), IntType.SCENERY, "climb-down") { player, node -> RatPits.enter(player, node.location); true }
        on(Scenery_PIT_LADDER, IntType.SCENERY, "climb-up") { player, node ->
            // 32015 is a common ladder: only the three pits' copies are this quest's; the rest go to the ladder's own
            // handler (WizardTowerPlugin owns the id: the Wizards' Tower basement, the Wilderness dungeons), which falls
            // back to the plain climb. Calling the plain climb here left the tower's basement ladder leading nowhere.
            if (RatPits.Pit.values().none { it.ladder == node.location }) core.cache.def.impl.SceneryDefinition.getOptionHandler(node.id, "climb-up").handle(player, node, "climb-up")
            else RatPits.leave(player, node.location)
            true
        }
        on(Scenery_KELDAGRIM_PIT_STAIRS, IntType.SCENERY, "climb-up") { player, node -> RatPits.leave(player, node.location); true }
    }

}

/** The snake charm's flute screen (interface 282, ratcatcher_flute): one note per page, eight pages. */
class RatcatchersFlute : InterfaceListener {
    companion object {
        val TUNE = RatcatchersListeners.TUNE
        val TUNE_HIGH = RatcatchersListeners.TUNE_HIGH
        const val FLUTE = RatcatchersListeners.FLUTE
        const val ATTR_PAGE = RatcatchersListeners.ATTR_PAGE
        const val ATTR_NOTES = RatcatchersListeners.ATTR_NOTES
        fun showPage(player: Player) = RatcatchersListeners.showPage(player)
        fun notes(player: Player) = RatcatchersListeners.notes(player)
        fun portSarimDocks(player: Player) = RatcatchersListeners.portSarimDocks(player)

        /**
         * The tune for quest_helper (puzzle "ratcatchers-flute"): from page one, each page's note, the octave button on
         * the fifth, Next between pages, then PLAY. Null unless the tune is still to be played.
         */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (R.stage(player) != R.HAVE_TUNE) return null
            val out = ArrayList<Map<String, Any>>()
            for (page in 0 until 8) {
                if (page > 0) out.add(linkedMapOf("interface" to FLUTE, "component" to 25, "option" to "Next"))
                out.add(linkedMapOf("interface" to FLUTE, "component" to 13 + TUNE[page], "option" to "Play"))
                if (TUNE_HIGH[page]) out.add(linkedMapOf("interface" to FLUTE, "component" to 12, "option" to "Up Octave"))
            }
            out.add(linkedMapOf("interface" to FLUTE, "component" to 21, "option" to "Play"))
            return out
        }
    }
    // ---- the flute (interface 282) --------------------------------------------------------------------------------



    override fun defineInterfaceListeners() {
        on(FLUTE) { player, _, _, button, _, _ ->
            val page = getAttribute(player, ATTR_PAGE, 0)
            val n = notes(player)
            when (button) {
                12 -> { n[page + 8] = if (n[page + 8] == 1) 0 else 1; showPage(player) }
                in 13..20 -> {
                    val note = button - 13
                    n[page] = note
                    showPage(player)
                    val high = n[page + 8] == 1
                    if (high && RatcatchersListeners.NOTE_HIGH[note] < 0) sendMessage(player, "I just can't hit that high note.")
                    playAudio(player, if (high && RatcatchersListeners.NOTE_HIGH[note] >= 0) RatcatchersListeners.NOTE_HIGH[note] else RatcatchersListeners.NOTE_LOW[note])
                }
                25 -> { setAttribute(player, ATTR_PAGE, (page + 1).coerceAtMost(7)); showPage(player) }
                26 -> { setAttribute(player, ATTR_PAGE, (page - 1).coerceAtLeast(0)); showPage(player) }
                21 -> { closeInterface(player); play(player, n) }
                24 -> closeInterface(player)
            }
            true
        }
    }

    private fun play(player: Player, n: IntArray) {
        val right = (0 until 8).all { p ->
            // the fifth note is the high D: the low D raised an octave, or the eighth hole (itself a high D)
            if (TUNE_HIGH[p]) (n[p] == 0 && n[p + 8] == 1) || (n[p] == 7 && n[p + 8] != 1) else n[p] == TUNE[p] && n[p + 8] != 1
        }
        animate(player, 2903)
        // the tune, a page a tick (a high note the flute hasn't is silent)
        for (page in 0 until 8) {
            val sound = if (n[page] < 0) -1 else (if (n[page + 8] == 1) RatcatchersListeners.NOTE_HIGH else RatcatchersListeners.NOTE_LOW)[n[page]]
            if (sound < 0) continue
            if (page == 0) playAudio(player, sound) else runWorldTask(page) { if (player.isActive) playAudio(player, sound) }
        }
        when {
            !right -> sendMessage(player, "You play a tune on the snake charm, but nothing happens.")
            R.stage(player) == R.HAVE_TUNE && portSarimDocks(player) -> RcScenes.charm(player)
            R.stage(player) == R.HAVE_TUNE -> openDialogue(player, RcTalk.Lines(0, "P:I don't think I should play that tune here."))
            else -> sendMessage(player, "You play the rat charming tune, but there are no rats left to charm here.")
        }
    }
}

// The quest's scenery (this cache's ids, confirmed by tile in dump.json placements)
const val Scenery_GATES = 10318                 // VC_ORNATERAILING, the mansion gates (2847,5064) and (2848,5064)
const val Scenery_TRELLIS = 10323               // (2844,5105) and (2851,5105)
const val Scenery_TRELLIS_TOP = 10319           // (2844,5104,1) and (2851,5104,1)
const val Scenery_HOLE_IN_WALL = 10320          // the warehouse's corner hole, (3270,3379,1) and (3271,3380,1)
const val Scenery_KELDAGRIM_RATHOLE = 10350     // (2933,10212) beside Joe and (2932,10207) its other end
const val Scenery_MANHOLE = 10321               // Varrock (3267,3400) and Port Sarim (3018,3232)
const val Scenery_ARDOUGNE_LADDER = 10322       // Jimmy's house (2561,3320)
const val Scenery_KELDAGRIM_STAIRS = 10288      // the Laughing Miner (2914,10188)
const val Scenery_KELDAGRIM_PIT_STAIRS = 10287  // (1943,4703,1)
const val Scenery_PIT_LADDER = 32015            // Ardougne (2661,9641), Varrock (2895,5097), Port Sarim (2962,9651)
val RATHOLES = intArrayOf(10346, 10347, 10348, 10349) // (3265,3378) (3273,3377) (3273,3381) (3271,3384), plane 1

/**
 * Smokin' Joe's rats: smoked out alone, they run out of the far hole and straight back in; smoked out again with the
 * cat on the ground, the cat (if it can be talked to) offers to wait at the far hole, and catches them.
 */
object Smoke {
    private val OTHER_END = Location(2932, 10207, 0)
    private var rats: List<NPC> = emptyList()

    fun smoke(player: Player, hole: Location) {
        lock(player, 5)
        animate(player, 2902) // RATCATCHER_CREATE_SMOKE
        sendGraphics(Graphics(484), hole) // RATCATCHER_SMOKE
        rats = (1..3).map { NPC(NPCs.RAT_2980, OTHER_END.transform(it - 2, 0, 0)).also { r -> r.isRespawn = false; r.isWalks = false; r.init() } }
        val mine = rats
        runTask(player, 3) {
            if (!getAttribute(player, R.ATTR_SMOKED_ONCE, false) || R.cat(player) == null) {
                setAttribute(player, R.ATTR_SMOKED_ONCE, true)
                mine.forEach { it.clear() }
                RcTalk.play(player, "Keldagrim/After smoking out the rats")
            } else {
                if (R.catspeak(player)) setVarbit(player, R.CAT_KNOWS_DRILL, 1, true)
                RcTalk.play(player, "Keldagrim/Trying smoking again")
                runWorldTask(30) { mine.forEach { if (it.isActive) it.clear() } }
            }
        }
    }

    /** "Hey cat, you know the drill, get going." The cat catches the rats as they come out. */
    fun success(player: Player) {
        val cat = R.cat(player) ?: return
        val mine = rats.filter { it.isActive }
        if (mine.isNotEmpty()) Pathfinder.find(cat, mine[0]).walk(cat)
        runTask(player, 3) {
            mine.forEach { animate(it, 2707); runWorldTask(2) { if (it.isActive) it.clear() } }
            cat.call()
            R.setStage(player, R.RATS_SMOKED)
            RcTalk.play(player, "Keldagrim/Successfully catching the rats with the cat")
        }
    }
}

/** The King rat: the player's cat fights it in the warehouse's walled-off corner; fish through the hole heals the cat. */
object KingRat {
    private const val ATTR_FIGHT = "ratcatchers:king-rat-fight"

    /** Lazy, wily, kitten, cat, overgrown: Attack, Strength, Defence, Hitpoints (Mod Ash, OSRS wiki "Lazy cat"). */
    fun stats(kind: CatKind): IntArray = when (kind) {
        CatKind.KITTEN -> intArrayOf(1, 1, 0, 4); CatKind.CAT -> intArrayOf(4, 3, 0, 6); CatKind.OVERGROWN -> intArrayOf(3, 5, 0, 10)
        CatKind.LAZY -> intArrayOf(6, 6, 2, 14); CatKind.WILY -> intArrayOf(12, 8, 2, 12); else -> intArrayOf(1, 1, 0, 4)
    }

    fun fighting(player: Player) = getAttribute<Any?>(player, ATTR_FIGHT, null) != null

    /** Called when the "Be careful" or "Go get that nasty rat" lines are done. */
    fun start(player: Player, careful: Boolean) {
        val itemId = getAttribute(player, "ratcatchers:cat-for-fight", -1)
        if (itemId < 0 || !removeItem(player, itemId)) return
        val st = stats(R.kind(itemId)).copyOf()
        if (careful) { st[2] += 3; st[0] = (st[0] - 1).coerceAtLeast(1) } else { st[0] += 2; st[1] += 1 }
        val cat = NPC(R.catNpc(itemId), RatcatchersListeners.CAT_TILE).also { it.isRespawn = false; it.isWalks = false; it.init() }
        val rat = NPC(NPCs.KING_RAT_2982, RatcatchersListeners.KING_RAT_TILE).also { it.isRespawn = false; it.isWalks = false; it.init() }
        cat.skills.setStaticLevel(Skills.HITPOINTS, st[3]); cat.skills.setLevel(Skills.HITPOINTS, st[3])
        rat.skills.setStaticLevel(Skills.HITPOINTS, 10); rat.skills.setLevel(Skills.HITPOINTS, 10)
        face(cat, rat); face(rat, cat)
        setAttribute(player, ATTR_FIGHT, cat)
        var tick = 0
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                tick++
                if (!player.isActive || !RatcatchersListeners.WAREHOUSE.insideBorder(player)) { end(player, cat, rat, itemId, "withdraw"); return true }
                val catTurn = tick % 2 == 1
                val (att, def) = if (catTurn) cat to rat else rat to cat
                animate(att, if (catTurn) 315 else 2705) // CAT_ATTACK, the rat's attack
                val hit = if (catTurn) roll(st[0] + 8, 1 + 8) * RandomFunction.random(0, 1 + st[1] / 3 + 1) else roll(1 + 8, st[2] + 8) * RandomFunction.random(0, 2)
                def.impactHandler.manualHit(att, hit.coerceAtMost(def.skills.lifepoints), HitsplatType.NORMAL)
                animate(def, if (catTurn) 2706 else 316)
                if (rat.skills.lifepoints <= 0) { end(player, cat, rat, itemId, "won"); return true }
                if (cat.skills.lifepoints <= 0) { end(player, cat, rat, itemId, "died"); return true }
                return false
            }
        })
    }


    private fun roll(attack: Int, defence: Int) = if (RandomFunction.random(attack) > RandomFunction.random(defence)) 1 else 0

    fun feed(player: Player, fish: Int) {
        val cat = getAttribute<NPC?>(player, ATTR_FIGHT, null) ?: run { sendMessage(player, "Nothing interesting happens."); return }
        if (!removeItem(player, fish)) return
        animate(player, 827)
        sendMessage(player, "You drop some supplies through the broken wall to help your cat.")
        sendChat(cat, "Meoow!")
        cat.skills.heal(if (fish == Items.RAW_KARAMBWANJI_3150) 1 else 3)
    }

    private fun end(player: Player, cat: NPC, rat: NPC, itemId: Int, how: String) {
        removeAttribute(player, ATTR_FIGHT)
        when (how) {
            "won" -> {
                sendMessage(player, "The rat is dead!")
                sendChat(player, "Come here kitty.")
                sendChat(cat, "Miaow!")
                addItemOrDrop(player, itemId)
                R.setStage(player, R.KING_RAT_DEAD)
            }
            "died" -> {
                sendMessage(player, "Your cat has passed away.")
                try { player.familiarManager.removeDetails(itemId) } catch (_: Exception) {}
            }
            else -> { addItemOrDrop(player, itemId); setVarbit(player, 1403, 1) } // RATCATCH_WITHDRAWFROM_KINGRAT
        }
        runTask(player, 2) { if (cat.isActive) cat.clear(); if (rat.isActive) rat.clear() }
    }
}
