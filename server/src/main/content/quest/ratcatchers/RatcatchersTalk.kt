package content.quest.ratcatchers

import content.data.Quests
import content.quest.TranscriptDialogue
import content.quest.TranscriptHooks
import content.quest.ratcatchers.Ratcatchers.Companion.ATTR_HEARD_STORY
import content.quest.ratcatchers.Ratcatchers.Companion.ATTR_RATS_CAUGHT
import content.quest.ratcatchers.Ratcatchers.Companion.ATTR_SEWER_RATS
import content.quest.ratcatchers.Ratcatchers.Companion.CAT_KNOWS_DRILL
import content.quest.ratcatchers.Ratcatchers.Companion.RATHOLE
import content.quest.ratcatchers.Ratcatchers.Companion.RAT_POLES
import content.quest.ratcatchers.Ratcatchers.Companion.catspeak
import content.quest.ratcatchers.Ratcatchers.Companion.stage
import content.quest.ratcatchers.Ratcatchers.Companion.setStage
import content.quest.ratcatchers.Ratcatchers.CatKind
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.quest.ratcatchers.Ratcatchers.Companion as R

/**
 * Who says what, and when: every conversation of the quest is a section of the transcript (RcBook), picked here from
 * the quest stage; the hooks below answer its conditions, fill its placeholders and carry out what its lines do.
 * Gertrude, the Apothecary, Hooknosed Jack and the snake charmer already have DialoguePlugins: their talk-to listeners
 * here return false when the quest has nothing to say, so the old dialogue runs as before.
 */
object RcTalk : TranscriptHooks {
    private const val FELKRASH_COND = "ratcatchers:felkrash-cond"
    val ARDOUGNE = ZoneBorders(2420, 3200, 2750, 3400)
    val PORT_SARIM = ZoneBorders(3005, 3185, 3060, 3260)

    fun play(player: Player, key: String, npc: NPC? = null, from: String? = null, until: String? = null, book: RcBook = RcBook.QUEST) {
        if (book.sections[key] == null) return
        val d = TranscriptDialogue(book, key, this, from, until)
        if (npc != null) openDialogue(player, d, npc) else openDialogue(player, d)
    }

    fun npcs(player: Player, key: String, npc: NPC? = null, from: String? = null) = play(player, key, npc, from, book = RcBook.NPCS)

    override fun speaker(player: Player, name: String): Int = when {
        name.startsWith("Gertrude") -> NPCs.GERTRUDE_780
        name.startsWith("Grime") -> NPCs.GRIMESQUIT_2946
        name.startsWith("Ph") -> NPCs.PHINGSPET_2947
        name.startsWith("Jimmy") -> NPCs.JIMMY_DAZZLER_2949
        name.startsWith("Hooknosed") -> NPCs.HOOKNOSED_JACK_2948
        name.startsWith("Apothecary") -> NPCs.APOTHECARY_638
        name.startsWith("Pox") -> NPCs.POX_2943
        name.startsWith("King") -> NPCs.KING_RAT_2982
        name.startsWith("Smokin") -> NPCs.SMOKIN_JOE_2952
        name.startsWith("The Face") || name.startsWith("The Fa") -> NPCs.THE_FACE_2950
        name.startsWith("Felkrash") -> NPCs.FELKRASH_2951
        name.startsWith("Badir") || name.startsWith("Ali") -> NPCs.ALI_THE_SNAKE_CHARMER_1872
        name.startsWith("Guard") -> NPCs.GUARD_2962
        else -> -1 // the cat, "Kitty"
    }

    private fun has(player: Player, vararg ids: Int) = ids.all { inInventory(player, it) }
    private fun poisonIngredients(player: Player) = has(player, Items.CLEAN_KWUARM_263, Items.RED_SPIDERS_EGGS_223, Items.VIAL_229)
    private fun cureIngredients(player: Player) = intArrayOf(Items.BUCKET_OF_MILK_1927, Items.UNICORN_HORN_DUST_235, Items.CLEAN_MARRENTILL_251).count { inInventory(player, it) }
    private fun holes(player: Player) = RATHOLE.count { getVarbit(player, it) == 1 }
    private fun ownsCat(player: Player, vararg kinds: CatKind): Boolean {
        val out = R.cat(player)?.let { R.kind(it.itemId) }
        return (out != null && out in kinds) || player.inventory.toArray().filterNotNull().any { R.kind(it.id) in kinds }
    }

    override fun cond(player: Player, key: String, text: String): Boolean = when (text.trimEnd(':', ' ')) {
        "If the cat is outside" -> R.cat(player) != null
        "If the cat is in the backpack" -> R.cat(player) == null
        "Before catching any rats" -> getAttribute(player, ATTR_SEWER_RATS, 0) == 0
        "Before catching eight rats" -> getAttribute(player, ATTR_SEWER_RATS, 0) in 1..7
        "If the player is wearing a catspeak amulet" -> catspeak(player)
        "If the player is not wearing a catspeak amulet" -> !catspeak(player)
        "When rat pits were still available", "When the rat pits were available" -> true
        "Otherwise" -> key.startsWith("Keldagrim") && catspeak(player)
        "If player does not go through the dialogue with Jimmy Dazzler" -> stage(player) !in R.HAVE_DIRECTIONS..R.IN_MANSION
        "If player is outside Ardougne" -> !inBorders(player, ARDOUGNE)
        "If player has all ingredients", "If player has enough ingredients" -> poisonIngredients(player)
        "If player has not enough ingredients" -> !poisonIngredients(player)
        "If not all holes are poisoned" -> holes(player) < 4
        "If all holes are poisoned" -> holes(player) == 4
        "If player has enough ingredient" -> cureIngredients(player) == 3
        "If player has not enough ingredient" -> cureIngredients(player) < 3
        "If player has no ingredients" -> cureIngredients(player) == 0
        "If player has only unicorn horn dust in the backpack" -> cureIngredients(player) == 1 && inInventory(player, Items.UNICORN_HORN_DUST_235)
        "If player has only a bucket of milk in the backpack" -> cureIngredients(player) == 1 && inInventory(player, Items.BUCKET_OF_MILK_1927)
        "If player has only clean marrentill in the backpack" -> cureIngredients(player) == 1 && inInventory(player, Items.CLEAN_MARRENTILL_251)
        "If player has missed one of ingredients in the backpack" -> cureIngredients(player) == 2
        "If player does not lose the cat anti-poison potion" -> hasAnItem(player, Items.CAT_ANTIPOISON_6766).exists()
        "If player lost the cat anti-poison potion" -> !hasAnItem(player, Items.CAT_ANTIPOISON_6766).exists()
        "If player does not equip the catspeak amulet" -> !catspeak(player)
        "Before getting the info" -> !getAttribute(player, ATTR_HEARD_STORY, false)
        "After getting the info" -> getAttribute(player, ATTR_HEARD_STORY, false) && stage(player) < R.RATS_DROWNED
        "After playing the notes" -> stage(player) >= R.RATS_DROWNED
        "Without beer" -> !inInventory(player, Items.BEER_1917)
        "With beer" -> inInventory(player, Items.BEER_1917)
        "With a Snake charm" -> hasAnItem(player, Items.SNAKE_CHARM_4605).exists()
        "If the player does not have a Rat Pits manual in their inventory", "If the player does not have a copy of Book (Ratpits)",
        "If the player does not have a book in their inventory" -> !inInventory(player, Items.BOOK_6767)
        // Felkrash, once the rats are gone: the transcript's three conditions in order (its own labels repeat)
        "If the player does not have a lazy cat", "Unknown condition}}" -> {
            val n = getAttribute(player, FELKRASH_COND, 0); setAttribute(player, FELKRASH_COND, n + 1)
            when (n) { 0 -> !ownsCat(player, CatKind.OVERGROWN, CatKind.WILY, CatKind.LAZY); 1 -> ownsCat(player, CatKind.WILY, CatKind.LAZY); else -> ownsCat(player, CatKind.OVERGROWN) }
        }
        "If the player has an overgrown cat" -> ownsCat(player, CatKind.OVERGROWN)
        "If the player has a wily cat" -> ownsCat(player, CatKind.WILY)
        "If the player does not have a wily or overgrown cat", "If the player does not have a wily or lazy cat" ->
            if (key.contains("After Ratcatchers") && text.contains("overgrown")) !ownsCat(player, CatKind.OVERGROWN, CatKind.WILY) else !ownsCat(player, CatKind.WILY, CatKind.LAZY)
        "If the player has a wily or lazy cat" -> ownsCat(player, CatKind.WILY, CatKind.LAZY)
        else -> false
    }

    override fun visible(player: Player, key: String, label: String, cond: String): Boolean = when {
        cond.contains("ring of charos", true) -> inEquipment(player, Items.RING_OF_CHAROSA_6465)
        label == "I want to talk to you about animal charming." -> stage(player) >= R.SEE_CHARMER
        else -> true
    }

    override fun text(player: Player, key: String, text: String): String = text
        .replace("[number]", getAttribute(player, ATTR_SEWER_RATS, 0).toString())
        .replace("[total coins in the money pouch + 1]", (amountInInventory(player, Items.COINS_995) + 1).toString())
        .replace("[a bucket of milk/some ground unicorn horn/some marrentill]", when {
            !inInventory(player, Items.BUCKET_OF_MILK_1927) -> "a bucket of milk"
            !inInventory(player, Items.UNICORN_HORN_DUST_235) -> "some ground unicorn horn"
            else -> "some marrentill"
        })
        .replace("[cat name]", getAttribute(player, RcCats.ATTR_NAME, "puss"))

    override fun overhead(player: Player, name: String, text: String) {
        val who = when {
            name == "Player" -> player
            speaker(player, name) == -1 -> player.familiarManager.familiar
            else -> findLocalNPC(player, speaker(player, name))
        }
        if (who != null) sendChat(who, text)
    }

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
        val npc = { id: Int -> findLocalNPC(player, id) }
        return when {
            // Gertrude's and the Apothecary's own business stays theirs
            label.startsWith("Do you have any more kittens") || label.startsWith("Can you tell me how to look") ->
                { -> player.dialogueInterpreter.open(NPCs.GERTRUDE_780, npc(NPCs.GERTRUDE_780)) }
            key.contains("pothecary") && (label.startsWith("Can you make a strength") || label.startsWith("Do you know a potion") || label.startsWith("Have you got any good") || label.startsWith("Can you make a potion that")) ->
                { -> player.dialogueInterpreter.open(NPCs.APOTHECARY_638, npc(NPCs.APOTHECARY_638)) }
            label.startsWith("Wow, a snake charmer") -> { -> player.dialogueInterpreter.open(NPCs.ALI_THE_SNAKE_CHARMER_1872, true) }
            label == "Not Right Now" -> { -> }
            label == "Accept Quest" -> { player.questRepository.getQuest(Quests.RATCATCHERS).start(player); null }
            label == "Can you rename my cat?" -> { -> RcCats.rename(player) }
            label == "Be careful in there, cat!" -> { setAttribute(player, R.ATTR_TACTIC, 1); null }
            label == "Go get that nasty rat!" -> { setAttribute(player, R.ATTR_TACTIC, 2); null }
            else -> null
        }
    }

    override fun event(dialogue: TranscriptDialogue, text: String) {
        val p = dialogue.who
        when {
            // Gertrude
            text == "sewers underneath Varrock" -> dialogue.after = { play(p, "Talking to Gertrude", npc(p, NPCs.GERTRUDE_780), from = "They generally are") }
            // the sisters
            text == "receives=rat pole" -> if (RAT_POLES.none { hasAnItem(p, it).exists() }) addItemOrDrop(p, Items.RAT_POLE_6773)
            text.startsWith("You have the feeling that they'll get no end of fun") -> dialogue.after = { sendDialogue(p, text) }
            // Jimmy
            text == "receives=Directions" -> if (!hasAnItem(p, Items.DIRECTIONS_6770).exists()) addItemOrDrop(p, Items.DIRECTIONS_6770)
            text.startsWith("Without another word Jimmy waves his hands") -> setStage(p, R.HAVE_DIRECTIONS)
            text.startsWith("You are handed a manual concerning the ratpits") || text.startsWith("receives=Book") || text == "receives=a book" ->
                if (!inInventory(p, Items.BOOK_6767)) addItemOrDrop(p, Items.BOOK_6767)
            // Jack's rat poison
            text == "receives=rat poison" -> if (removeItemsIfPlayerHasEnough(p, Item(Items.CLEAN_KWUARM_263), Item(Items.RED_SPIDERS_EGGS_223), Item(Items.VIAL_229))) addItemOrDrop(p, Items.RAT_POISON_24)
            text == "Go quickly!" -> setStage(p, R.SEE_APOTHECARY)
            text == "receives=cat anti-poison" -> makeAntipoison(p)
            text == "make cat anti-posion" -> if (makeAntipoison(p)) dialogue.after = { play(p, "An unforeseen development/The apothecary", npc(p, NPCs.APOTHECARY_638), from = "The apothecary carefully mixes") }
            text.startsWith("The apothecary carefully mixes") -> sendMessage(p, text)
            text.startsWith("removes=Cat antipoison") -> { if (removeItem(p, Items.CAT_ANTIPOISON_6766)) setStage(p, R.POX_CURED) }
            text == "You didn't quite finish that job I set you." -> setStage(p, R.POX_CURED)
            text == "hang on jack" -> dialogue.after = { play(p, "One more task/Talking to Hooknosed Jack", npc(p, NPCs.HOOKNOSED_JACK_2948), from = "You didn't quite finish") }
            // Jimmy's directions: the fade, and the mansion's gates
            text.startsWith("Screen fades out and in. Player arrived at a mansion") && stage(p) in R.HAVE_DIRECTIONS..R.IN_MANSION && inBorders(p, ARDOUGNE) -> {
                R.setStage(p, R.IN_MANSION)
                Mansion.reached(p, 0)
                RcScenes.fade(p) { teleport(p, RcScenes.MANSION_START) }
            }
            // Keldagrim
            text == "After smoking out the rats" -> dialogue.after = { play(p, "Keldagrim/After smoking out the rats") }
            text == "Successfully catching the rats with the cat" -> dialogue.after = { Smoke.success(p) }
            // Port Sarim
            text == "The screen fades out and in." || text == "The camera fades briefly to black and back." -> RcScenes.fade(p)
            text.startsWith("The snakecharmer of Pollnivneach") -> { setAttribute(p, ATTR_HEARD_STORY, true); setStage(p, R.SEE_CHARMER) }
            text == "Badir the Snake Charmer" -> dialogue.after = { play(p, "Port Sarim/Badir the Snake Charmer", npc(p, NPCs.ALI_THE_SNAKE_CHARMER_1872)) }
            text == "Badir the Snake Charmer's money pot" -> dialogue.after = { play(p, "Port Sarim/Badir the Snake Charmer's money pot") }
            text == "removes=one coin." -> removeItem(p, Item(Items.COINS_995, 1))
            text == "removes=beer" -> removeItem(p, Items.BEER_1917)
            text.startsWith("You see the snake charmer's resolve visibly crumble") -> RcCats.buyTune(p, 50)
            text == "receives=a music scroll and a snake charm" -> RcCats.buyTune(p, 100)
            // Felkrash's wily cat
            text == "Your overgrown cat has grown into a lean mean hunting cat." -> { RcCats.trainWily(p); dialogue.after = { sendDialogue(p, text) } }
        }
    }

    override fun ended(player: Player, key: String) {
        removeAttribute(player, FELKRASH_COND)
        when (key) {
            "Varrock Sewers/Grimesquit and Phingspet" -> setStage(player, R.CATCH_EIGHT)
            "Varrock Sewers/Who is the fool?" -> setStage(player, R.SEE_JIMMY)
            "Rat Catchers Mansion/Speaking to Jimmy again" -> setStage(player, R.SEE_JACK)
            "Poisoning the rat holes/Hooknosed Jack" -> setStage(player, R.POISON_HOLES)
            "An unforeseen development" -> setStage(player, R.POX_SICK)
            "An unforeseen development/The apothecary" -> if (stage(player) < R.HAVE_ANTIPOISON) setStage(player, R.GET_INGREDIENTS)
            "One more task/Talking to Hooknosed Jack" -> if (stage(player) >= R.POX_CURED) setStage(player, R.KILL_KING_RAT)
            "Going after the king rat/Going back to Hooknosed Jack" -> setStage(player, R.SEE_JOE)
            "Keldagrim/Talkin' to Smokin' Joe" -> setStage(player, R.SEE_FELKRASH)
            "Port Sarim/A difficult task" -> setStage(player, R.ONE_STROKE)
            "Going after the king rat" -> getAttribute(player, R.ATTR_TACTIC, 0).let { if (it != 0) { removeAttribute(player, R.ATTR_TACTIC); KingRat.start(player, it == 1) } }
            "Felkrash: Historical dialogue/During Ratcatchers/Once the rats have been taken care of" ->
                if (stage(player) in R.RATS_DROWNED until R.COMPLETE) player.questRepository.getQuest(Quests.RATCATCHERS).finish(player)
        }
    }

    private fun npc(player: Player, id: Int): NPC? = findLocalNPC(player, id)

    private fun makeAntipoison(p: Player): Boolean {
        if (!removeItemsIfPlayerHasEnough(p, Item(Items.BUCKET_OF_MILK_1927), Item(Items.UNICORN_HORN_DUST_235), Item(Items.CLEAN_MARRENTILL_251))) return false
        addItemOrDrop(p, Items.BUCKET_1925)
        addItemOrDrop(p, Items.CAT_ANTIPOISON_6766)
        setStage(p, R.HAVE_ANTIPOISON)
        return true
    }

    // ---- who to play, by stage --------------------------------------------------------------------------------------

    /** Gertrude: the quest's start, its reminders, and the cat training medal (her own plugin otherwise). */
    fun gertrude(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        if (getAttribute(player, ATTR_RATS_CAUGHT, 0) >= 100 && !hasAnItem(player, Items.CAT_TRAINING_MEDAL_1575).exists() && R.cat(player) != null) {
            openDialogue(player, MedalDialogue(), npc); return true
        }
        when {
            s == 0 && isQuestComplete(player, Quests.GERTRUDES_CAT) && isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) -> play(player, "Talking to Gertrude", npc)
            s in R.STARTED until R.SEE_JIMMY -> play(player, "Talking to Gertrude/Afterwards", npc)
            s in R.SEE_JIMMY until R.COMPLETE -> play(player, "Varrock Sewers/Talking to the Gertrude afterwards", npc)
            else -> return false
        }
        return true
    }

    fun sisters(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s < R.STARTED -> return false
            s == R.STARTED && R.cat(player) == null && R.catItem(player) == null ->
                openDialogue(player, Lines(npc.id, "P:They're not going to be able to sniff whether I was successful or not unless I bring my cat with me."), npc)
            s == R.STARTED -> play(player, "Varrock Sewers/Grimesquit and Phingspet", npc)
            s == R.CATCH_EIGHT -> play(player, "Varrock Sewers/Before catching eight rats", npc)
            s == R.CAUGHT_EIGHT -> play(player, "Varrock Sewers/Who is the fool?", npc)
            else -> {
                // a lost rat pole is replaced, empty (2009)
                if (RAT_POLES.none { hasAnItem(player, it).exists() }) addItemOrDrop(player, Items.RAT_POLE_6773)
                play(player, "Varrock Sewers/Who is the fool?/Talking to Grimesquit and Phnigspet again", npc)
            }
        }
        return true
    }

    fun jimmy(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s < R.SEE_JIMMY -> npcs(player, "Jimmy Dazzler: Historical dialogue/Before starting Ratcatchers", npc)
            s == R.SEE_JIMMY -> play(player, "Ardougne/Jimmy Dazzler", npc)
            s < R.MANSION_CLEAR -> {
                if (!hasAnItem(player, Items.DIRECTIONS_6770).exists()) addItemOrDrop(player, Items.DIRECTIONS_6770)
                play(player, "Ardougne/Jimmy Dazzler", npc, from = "Well let's get on with things")
            }
            s == R.MANSION_CLEAR -> play(player, "Rat Catchers Mansion/Speaking to Jimmy again", npc)
            else -> npcs(player, "Jimmy Dazzler: Historical dialogue/After completing Ratcatchers", npc)
        }
        return true
    }

    fun jack(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s < R.SEE_JACK -> npcs(player, "Hooknosed Jack: Historical dialogue/Before starting Ratcatchers", npc)
            s == R.SEE_JACK -> play(player, "Poisoning the rat holes/Hooknosed Jack", npc)
            s == R.POISON_HOLES -> play(player, "Poisoning the rat holes/Talking to Hooknosed Jack afterwards", npc)
            s == R.HOLES_POISONED -> play(player, "An unforeseen development", npc)
            s == R.POX_SICK -> play(player, "An unforeseen development", npc, from = "Select an option")
            s == R.SEE_APOTHECARY -> play(player, "An unforeseen development/Talking to Hooknosed Jack afterwards", npc)
            s == R.GET_INGREDIENTS -> play(player, "An unforeseen development/The apothecary/Talking to Hooknosed Jack afterwards", npc)
            s == R.HAVE_ANTIPOISON && hasAnItem(player, Items.CAT_ANTIPOISON_6766).exists() -> play(player, "One more task/Talking to Hooknosed Jack", npc)
            s == R.HAVE_ANTIPOISON -> play(player, "An unforeseen development/The apothecary/Talking to Hooknosed Jack afterwards", npc)
            s == R.POX_CURED -> play(player, "One more task/Talking to Hooknosed Jack", npc, from = "You didn't quite finish")
            s == R.KILL_KING_RAT -> play(player, "One more task/Talking to Hooknosed Jack afterwards", npc)
            s == R.KING_RAT_DEAD -> play(player, "Going after the king rat/Going back to Hooknosed Jack", npc)
            else -> npcs(player, "Hooknosed Jack: Historical dialogue/After completing Ratcatchers", npc)
        }
        return true
    }

    fun pox(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s in R.HOLES_POISONED until R.POX_CURED -> play(player, "An unforeseen development/Talking to Pox", npc)
            s >= R.POX_CURED -> play(player, "One more task/Talking to Pox again", npc)
            else -> return false
        }
        return true
    }

    fun apothecary(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s == R.SEE_APOTHECARY -> play(player, "An unforeseen development/The apothecary", npc)
            s == R.GET_INGREDIENTS -> play(player, "An unforeseen development/The apothecary/Talking to Apothecary afterwards", npc)
            s == R.HAVE_ANTIPOISON -> play(player, "One more task/Talking to Apothecary afterwards", npc)
            s in R.POX_CURED until R.COMPLETE -> play(player, "One more task/Talking to the apothecary Jack afterwards", npc)
            else -> return false
        }
        return true
    }

    fun joe(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s < R.SEE_JOE -> npcs(player, "Smokin' Joe: Historical dialogue/Before starting Ratcatchers", npc)
            s == R.SEE_JOE -> play(player, "Keldagrim/Smokin' Joe", npc)
            s == R.SMOKE_RATS -> play(player, "Keldagrim/Talking to Smokin' Joe again", npc)
            s == R.RATS_SMOKED -> play(player, "Keldagrim/Talkin' to Smokin' Joe", npc)
            else -> npcs(player, "Smokin' Joe: Historical dialogue/After completing Ratcatchers", npc)
        }
        return true
    }

    fun face(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s < R.SEE_FELKRASH -> npcs(player, "The Face: Historical dialogue/Before Ratcatchers", npc)
            s == R.SEE_FELKRASH -> play(player, "Port Sarim/Meeting the Face", npc)
            s < R.RATS_DROWNED -> play(player, "Port Sarim/Mission possible", npc)
            s < R.COMPLETE -> play(player, "Port Sarim/Returning to the face", npc)
            else -> npcs(player, "The Face: Historical dialogue/After Ratcatchers", npc)
        }
        return true
    }

    fun felkrash(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        when {
            s == R.SEE_FELKRASH -> play(player, "Port Sarim/A difficult task", npc)
            s == R.ONE_STROKE -> play(player, "Port Sarim/Task incomplete", npc)
            s in R.SEE_CHARMER until R.RATS_DROWNED -> play(player, "Port Sarim/Talking to Felkrash after this info", npc)
            s == R.RATS_DROWNED -> { removeAttribute(player, FELKRASH_COND); npcs(player, "Felkrash: Historical dialogue/During Ratcatchers/Once the rats have been taken care of", npc) }
            s >= R.COMPLETE -> npcs(player, "Felkrash: Historical dialogue/After Ratcatchers", npc)
            else -> npcs(player, "Felkrash: Historical dialogue/During Ratcatchers/Before ridding the port of rats", npc)
        }
        return true
    }

    /** The snake charmer: ignored until a coin is in his pot (the quest's way; his old basket costs three coins). */
    fun charmer(player: Player): Boolean {
        val s = stage(player)
        if (s < R.SEE_CHARMER) return false
        if (s >= R.HAVE_TUNE && (!hasAnItem(player, Items.SNAKE_CHARM_4605).exists() || !hasAnItem(player, Items.MUSIC_SCROLL_6769).exists())) {
            openDialogue(player, ReclaimDialogue()); return true
        }
        play(player, "Port Sarim/Trying to talk to Badir the Snake Charmer")
        return true
    }

    /** A coin in the money pot. */
    fun moneyPot(player: Player): Boolean {
        if (stage(player) < R.SEE_CHARMER) return false
        if (!inInventory(player, Items.COINS_995)) { sendMessage(player, "You need a coin to throw into the pot."); return true }
        play(player, "Port Sarim/Badir the Snake Charmer's money pot")
        return true
    }

    /** A few lines with no transcript section of their own: "P:" the player, otherwise [npcId]. */
    class Lines(private val npcId: Int, private vararg val lines: String) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val line = lines.getOrNull(stage++) ?: return end()
            val cat = player!!.familiarManager.familiar
            when {
                line.startsWith("P:") -> playerl(FacialExpression.NEUTRAL, line.removePrefix("P:"))
                line.startsWith("B:") -> sendDialogue(player!!, line.removePrefix("B:"))
                line.startsWith("C:") && cat != null -> npcl(cat.id, FacialExpression.CHILD_NORMAL, line.removePrefix("C:"))
                line.startsWith("C:") -> sendDialogue(player!!, "Your cat: " + line.removePrefix("C:"))
                else -> npcl(npcId, FacialExpression.NEUTRAL, line)
            }
        }
    }

    /** Gertrude's medal for a hundred rats (OSRS wiki Transcript:Gertrude). */
    class MedalDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage++) {
                0 -> playerl(FacialExpression.HAPPY, "Hello again Gertrude!")
                1 -> npcl(NPCs.GERTRUDE_780, FacialExpression.HAPPY, "Well, hello adventurer! How are you?")
                2 -> playerl(FacialExpression.HAPPY, "My cat has caught 100 rats!")
                3 -> if (p.inventory.freeSlots() == 0) npcl(NPCs.GERTRUDE_780, FacialExpression.HAPPY, "Well well! You are good with cats! I'd give you a little present if you had space to take it.")
                     else npcl(NPCs.GERTRUDE_780, FacialExpression.HAPPY, "Well well! You are good with cats! Here, I have a little present for you...")
                4 -> if (p.inventory.freeSlots() == 0) { stage = 9; playerl(FacialExpression.NEUTRAL, "That's very kind of you - I'll come back again when I've got more space.") }
                     else { addItem(p, Items.CAT_TRAINING_MEDAL_1575); p.achievementDiaryManager.finishTask(p, core.game.node.entity.player.link.diary.DiaryType.VARROCK, 1, 18); sendDialogue(p, "Gertrude shows you a small medal.") }
                5 -> playerl(FacialExpression.HAPPY, "Hey, thanks Gertrude.")
                else -> end()
            }
        }
    }

    /** A lost flute or music (OSRS transcript, "Reclaiming the snake charm if lost"). */
    class ReclaimDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            val flute = !hasAnItem(p, Items.SNAKE_CHARM_4605).exists()
            val music = !hasAnItem(p, Items.MUSIC_SCROLL_6769).exists()
            when (stage++) {
                0 -> sendDialogue(p, "The snake charmer snaps out of his trance and directs his full attention to you.")
                1 -> playerl(FacialExpression.NEUTRAL, "I want to talk to you about animal charming.")
                2 -> playerl(FacialExpression.NEUTRAL, "I've lost some of the gear you gave me.")
                3 -> npcl(NPCs.ALI_THE_SNAKE_CHARMER_1872, FacialExpression.NEUTRAL, "What do you need?")
                4 -> playerl(FacialExpression.NEUTRAL, if (flute && music) "I need a new flute and some music." else if (flute) "I've lost the flute." else "I've lost the music.")
                5 -> {
                    if (flute) addItemOrDrop(p, Items.SNAKE_CHARM_4605)
                    if (music) addItemOrDrop(p, Items.MUSIC_SCROLL_6769)
                    npcl(NPCs.ALI_THE_SNAKE_CHARMER_1872, FacialExpression.NEUTRAL, "There you go. Now if you don't mind, I'm busy performing.")
                }
                else -> end()
            }
        }
    }
}

/** The quest's people. A listener's answer is final (InteractionListeners never falls back), so Gertrude, the Apothecary and the snake charmer open their own plugins when the quest is silent. */
class RatcatchersTalkListener : InteractionListener {
    override fun defineListeners() {
        // Gertrude (A Tail of Two Cats) and the Apothecary (One Small Favour) ask RcTalk.gertrude/apothecary first
        on(intArrayOf(NPCs.GRIMESQUIT_2946, NPCs.PHINGSPET_2947), IntType.NPC, "talk-to") { player, node -> RcTalk.sisters(player, node as NPC) }
        on(NPCs.JIMMY_DAZZLER_2949, IntType.NPC, "talk-to") { player, node -> RcTalk.jimmy(player, node as NPC) }
        on(NPCs.HOOKNOSED_JACK_2948, IntType.NPC, "talk-to") { player, node -> RcTalk.jack(player, node as NPC) }
        on(intArrayOf(NPCs.POX_2943, NPCs.POX_2944), IntType.NPC, "talk-to") { player, node -> if (!RcTalk.pox(player, node as NPC)) sendChat(node, "Miaow!"); true }
        on(NPCs.SMOKIN_JOE_2952, IntType.NPC, "talk-to") { player, node -> RcTalk.joe(player, node as NPC) }
        on(NPCs.THE_FACE_2950, IntType.NPC, "talk-to") { player, node -> RcTalk.face(player, node as NPC) }
        on(NPCs.FELKRASH_2951, IntType.NPC, "talk-to") { player, node -> RcTalk.felkrash(player, node as NPC) }
        on(NPCs.ALI_THE_SNAKE_CHARMER_1872, IntType.NPC, "talk-to") { player, node -> if (!RcTalk.charmer(player)) player.dialogueInterpreter.open(node.id, node); true }
    }
}
