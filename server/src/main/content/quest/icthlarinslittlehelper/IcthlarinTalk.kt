package content.quest.icthlarinslittlehelper

import content.data.Quests
import content.quest.TranscriptDialogue
import content.quest.TranscriptHooks
import content.quest.WikiTranscript
import content.quest.ratcatchers.Ratcatchers
import content.quest.therestlessghost.RestlessGhost
import core.ServerConstants
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import java.io.File
import content.quest.icthlarinslittlehelper.IcthlarinsLittleHelper.Companion as I

/**
 * The quest's dialogue, word for word: the Old School wiki's transcript of the quest and of its townspeople, and the
 * RuneScape wiki's where that one marks a gap. The faces are the live game's, where they are on record (the .faces file
 * beside it: an expression, then the lines said with it).
 */
object IlhBook : WikiTranscript("icthlarins_little_helper.wikitext") {
    private val faces: Map<String, FacialExpression> by lazy {
        val out = HashMap<String, FacialExpression>()
        val configs = File(ServerConstants.CONFIG_PATH ?: "data/configs/")
        val file = File(configs.absoluteFile.parentFile ?: File("data"), "academy/transcripts/icthlarins_little_helper.faces")
        var face = FacialExpression.NEUTRAL
        if (file.exists()) for (row in file.readLines()) when {
            row.startsWith("#") || row.isBlank() -> {}
            row.startsWith("=") -> face = FacialExpression.valueOf(row.drop(1).trim())
            else -> out[row.substringAfter("|")] = face
        }
        out
    }

    override fun name(player: Player, text: String) = text.replace("[he/she]", if (player.isMale) "he" else "she")
        .replace("[player name]", player.username.replaceFirstChar { it.uppercase() })

    override fun expression(text: String): FacialExpression = faces[text] ?: when {
        text.endsWith("?") -> FacialExpression.HALF_ASKING
        else -> FacialExpression.NEUTRAL
    }
}

/** Who says what, and when, and what each line does. */
object IcthlarinTalk : TranscriptHooks {
    private const val START = "Starting Out/"
    private const val CITY = "City of the Dead"
    private const val WORK = "Figuring out what on Gielinor is going on/"
    private const val RIGHT = "Putting Things Right/"
    private const val PREP = "Ceremony Preparations/"
    private const val TOMB = "Reconsecrating the Tomb/"
    private const val DEVOURER = "The Devourer revealed/"
    private const val AFTER = "The townspeople afterwards/"
    private const val RS = "From the RuneScape transcript/"

    const val TENT = START + "Entering the Wanderer's tent"
    const val HYPNOSIS = START + "When the player has all the supplies"
    const val ARRIVAL = CITY
    const val GATE = "$CITY/Talking to a Priest/Attempting to open a nearby gate"
    const val FLASHBACK_1 = WORK + "Flashback 1: Touching the door of Klenter's pyramid"
    const val LADDER = "$FLASHBACK_1/Attempting to climb up the ladder during the flashback"
    const val TIRED = "$FLASHBACK_1/Trying to jump the gap without enough run energy"
    const val SOLVED = "$FLASHBACK_1/Solving the puzzle"
    const val LOCKED = WORK + "Trying to enter the pyramid again"
    const val ENTER = RIGHT + "Entering Klenter's pyramid"
    const val ENTER_AGAIN = "$ENTER/Entering the pyramid again after leaving"
    const val ENTER_CEREMONY = TOMB + "Entering Klenter's pyramid to attend the ceremony"
    const val FLASHBACK_2 = RIGHT + "Flashback 2: Jumping over the pit"
    const val WRONG_JAR = "$FLASHBACK_2/Attempting to take the wrong jar"
    const val TAKE_JAR = "$FLASHBACK_2/Taking the jar after defeating the apparition"
    const val REMEMBERED_JAR = "$FLASHBACK_2/Leaving through the western hallway"
    const val RETURN_JAR = RIGHT + "Returning the jar"
    const val ANOTHER_JAR = RIGHT + "Attempting to take a jar again"
    const val GRAVE_ROBBING = RIGHT + "Attempting to loot the sarcophagus"
    const val SUNTRAP = PREP + "Aiding the Embalmer/Using the suntrap"
    const val FLASHBACK_3 = TOMB + "Flashback 3: Jumping over the pit after the ceremony has begun"
    const val NO_JUMP = "$FLASHBACK_3/Attempting to jump over the pit"
    const val TABLE = "$FLASHBACK_3/Attempting to hide the symbol under the table"
    const val HIDE = "$FLASHBACK_3/Hiding the symbol in a sarcophagus"
    const val CEREMONY = DEVOURER + "Opening the door to the eastern chamber"
    const val SAVED = DEVOURER + "Talking to the High Priest after saving the ceremony"
    const val FLASHBACK_4 = DEVOURER + "Flashback 4: Leaving the ceremonial room"
    const val STAY_OUT = "Finishing Up/Trying to enter the pyramid after the quest"
    const val WOKEN = RS + "Leaving a memory by the ladder"
    const val FULL = RS + "No room for a jar"
    const val FIGHTING = RS + "A jar during the fight"
    const val KEEP_SYMBOL = RS + "Dropping the unholy symbol"
    const val CHEST = RS + "The closed chest"
    const val NO_SYMBOL = RS + "The pyramid without the holy symbol"
    const val JAMMED = RS + "The west room once the jar is back"
    const val SALT = RS + "The suntrap with salt in it"
    const val SARCOPHAGUS = RS + "A sarcophagus in the third flashback"
    const val PROTECT = RS + "Protect us"
    const val CAT_TENT = RS + "The cat's story, the tent"
    private const val STORY = RS + "The cat's story, "

    private const val EMBALMER = PREP + "Aiding the Embalmer"
    private const val CARPENTER = PREP + "Aiding the Carpenter"
    private const val ACCUSED = WORK + "Being accused of robbing a grave after answering the Sphinx's riddle"
    private const val WAIT_SYMBOL = "$CARPENTER/Talking to the Carpenter after handing in the logs and before aiding the Embalmer"

    private const val TMP_TOPIC = "icthlarin:topic"
    private const val TMP_GAVE = "icthlarin:gave"
    private const val TMP_ROLL = "icthlarin:roll"

    private val SEWERS = ZoneBorders(3135, 9855, 3300, 9920)

    fun play(player: Player, key: String, npc: NPC? = null, from: String? = null, until: String? = null) {
        removeAttributes(player, TMP_TOPIC, TMP_GAVE)
        setAttribute(player, TMP_ROLL, (1..8).random())
        val d = TranscriptDialogue(IlhBook, key, this, from, until)
        if (npc != null) openDialogue(player, d, npc) else openDialogue(player, d)
    }

    /**
     * Lines that belong to a scene, which goes on with [then] when the last is read. Anything that shuts the chatbox
     * (a poison's last bite) ends the lines too: nobody is left standing in a scene that waits for a click.
     */
    fun scene(player: Player, key: String, from: String? = null, until: String? = null, then: () -> Unit) {
        var over = false
        val end = { if (!over) { over = true; then() } }
        val d = TranscriptDialogue(IlhBook, key, this, from, until)
        d.after = end
        openDialogue(player, d)
        fun watch(shut: Int) {
            runWorldTask(2) {
                if (over || !player.isActive) return@runWorldTask
                val gone = player.interfaceManager.chatbox == null || player.interfaceManager.chatbox.id == core.game.node.entity.player.link.InterfaceManager.DEFAULT_CHATBOX
                if (gone && shut >= 2) end() else watch(if (gone) shut + 1 else 0)
            }
        }
        watch(0)
    }

    /** The items of a section, for the lines a scene or a message needs by themselves. */
    fun lines(key: String) = IlhBook.sections[key].orEmpty()

    private fun has(player: Player, attr: String) = getAttribute(player, attr, false)
    private fun owns(player: Player, id: Int) = hasAnItem(player, id).exists()
    private fun hasSupplies(player: Player) = inInventory(player, I.TINDERBOX) && inInventory(player, I.WATERSKIN_4)
    private fun wearsCatspeak(player: Player) = CatTalkListener.wearingAmulet(player)
    private fun contactDone(player: Player) = isQuestComplete(player, Quests.CONTACT)
    private fun salt(player: Player) = inInventory(player, I.PILE_OF_SALT) || inInventory(player, I.BAG_OF_SALT)
    private fun refresh(player: Player) = player.questRepository.getQuest(Quests.ICTHLARINS_LITTLE_HELPER).updateVarps(player)

    /* ---- which conversation an NPC has ---- */

    fun wanderer(player: Player, npc: NPC) {
        val stage = I.stage(player)
        when {
            stage == 0 && (!I.catFollows(player) || !isQuestComplete(player, Quests.GERTRUDES_CAT)) -> play(player, START + "Meeting the wanderer without having a cat with you", npc)
            stage == 0 -> play(player, START + "Meeting the wanderer while having a cat with you", npc)
            stage == I.STARTED -> play(player, START + "Talking to the Wanderer, or using a full waterskin or tinderbox on her", npc)
            stage == I.HYPNOTISED -> play(player, HYPNOSIS, npc) // a player who left while she was at it
            else -> sendMessage(player, "The Wanderer ignores you.")
        }
    }

    fun klenter(player: Player, npc: NPC? = null) =
        play(player, if (I.stage(player) >= I.JAR_RETURNED) AFTER + "Klenter" else "$CITY/Talking to Klenter", npc ?: NPC(IcthlarinListeners.KLENTER))

    fun sphinx(player: Player, npc: NPC) {
        // a cat she kept before this was known to be for good
        val kept = getAttribute(player, I.ATTR_SPHINX_CAT, 0)
        if (kept != 0) {
            removeAttribute(player, I.ATTR_SPHINX_CAT)
            addItemOrDrop(player, kept)
            sendMessage(player, "Your cat returns to you.")
        }
        val stage = I.stage(player)
        val withCat = I.hasCat(player)
        play(player, when {
            stage == I.SEE_PRIEST && !has(player, I.ATTR_TOKEN_GIVEN) -> WORK + "Talking to the Sphinx after receiving the Sphinx's token"
            stage == I.SEE_SPHINX -> WORK + "Asking the Sphinx for help"
            !withCat -> AFTER + "Sphinx without a cat"
            stage in I.AWOKE..I.FLASHBACK_1 && !has(player, I.ATTR_MET_SPHINX) -> "$CITY/Talking to the Sphinx"
            stage in I.AWOKE..I.FLASHBACK_1 -> "$CITY/Talking to the Sphinx/Talking to the Sphinx again"
            stage in I.SEE_PRIEST until I.COMPLETE -> RIGHT + "Talking to the Sphinx after being told to return the jar"
            else -> AFTER + "Sphinx"
        }, npc)
    }

    /** The High Priest, in his temple or at the ceremony. */
    fun highPriest(player: Player, npc: NPC) {
        val stage = I.stage(player)
        if (PyramidMemory.inPyramid(player)) {
            when {
                stage < I.PRIEST_DEAD -> play(player, PROTECT, npc)
                stage == I.PRIEST_DEAD -> play(player, SAVED, npc)
                else -> play(player, SAVED, npc, from = "We have a few things to finish here")
            }
            return
        }
        play(player, when {
            stage < I.SEE_PRIEST -> "$CITY/Talking to the High Priest"
            stage == I.SEE_PRIEST -> WORK + "Talking to the High Priest after receiving the Sphinx's token"
            stage < I.JAR_RETURNED -> RIGHT + "Talking to the High Priest after being told to return the jar"
            stage == I.JAR_RETURNED -> RIGHT + "Informing the High Priest of the jar's return"
            stage < I.FREED -> PREP + "Talking to the High Priest after being asked to help with the ceremony"
            else -> "Finishing Up/Speaking with the High Priest at the temple"
        }, npc)
    }

    /** The temple's priests, and Jex in his own temple until the quest is over. */
    fun priest(player: Player, npc: NPC) {
        val stage = I.stage(player)
        val tile = npc.location
        when {
            PyramidMemory.inPyramid(player) -> if (stage < I.PRIEST_DEAD) play(player, PROTECT, npc) else play(player, DEVOURER + "Talking to a priest in the temple after saving the ceremony", npc, from = "You have surprised me")
            npc.id == 1989 -> play(player, when {
                stage >= I.COMPLETE -> AFTER + if (tile.x > 3322) "Priest outside the south-eastern gate" else "Priest at a gate"
                stage >= I.PREPARE -> PREP + "Talking to a priest by a gate"
                else -> "$CITY/Talking to a Priest/Talking to a priest by a gate"
            }, npc)
            else -> play(player, when {
                stage >= I.COMPLETE -> AFTER + "Priest at the temple"
                stage >= I.PRIEST_DEAD -> DEVOURER + "Talking to a priest in the temple after saving the ceremony"
                stage >= I.JAR_RETURNED -> RIGHT + "Talking to a priest after returning the jar"
                stage >= I.RETURN_JAR -> RIGHT + "Talking to a priest in the temple after being told to return the jar"
                stage >= I.SEE_PRIEST -> WORK + "Talking to a priest after receiving the Sphinx's token"
                else -> "$CITY/Talking to a Priest/Talking to a priest in the temple"
            }, npc)
        }
    }

    /** Jex will not speak with a grave robber: true while that is you. */
    fun jex(player: Player, npc: NPC): Boolean {
        if (I.stage(player) !in I.HYPNOTISED until I.PREPARE) return false
        play(player, "$CITY/Talking to Jex", npc)
        return true
    }
    /** Nor let one down his ladder. */
    fun jexLadder(player: Player) = play(player, "$CITY/Talking to Jex/Attempting to climb down the nearby ladder", NPC(JEX))
    private const val JEX = 5279

    /** The city's gates: shut for the quarantine until the High Priest has use for you outside. */
    @JvmStatic
    fun throughGate(player: Player): Boolean {
        if (I.stage(player) >= I.PREPARE) return true
        play(player, GATE)
        return false
    }

    fun embalmer(player: Player, npc: NPC) {
        val stage = I.stage(player)
        play(player, when {
            stage >= I.COMPLETE -> AFTER + if (contactDone(player)) "Embalmer after Contact!" else "Embalmer"
            stage > I.PREPARE -> PREP + "Talking to the Embalmer after aiding both him and the Carpenter"
            stage < I.PREPARE -> "$CITY/Talking to the Embalmer"
            !has(player, I.ATTR_MET_EMBALMER) -> EMBALMER
            !I.embalmerDone(player) -> "$EMBALMER/Talking to the Embalmer again"
            else -> "$EMBALMER/Talking to the Embalmer after handing in all the items and before aiding the Carpenter"
        }, npc)
    }

    fun carpenter(player: Player, npc: NPC) {
        val stage = I.stage(player)
        play(player, when {
            stage >= I.COMPLETE -> AFTER + if (contactDone(player)) "Carpenter after Contact!" else "Carpenter"
            stage > I.FLASHBACK_3_OVER -> AFTER + "Carpenter"
            stage > I.PREPARE -> PREP + "Talking to the Carpenter after aiding both him and the Embalmer"
            stage < I.PREPARE -> "$CITY/Talking to the Carpenter"
            has(player, I.ATTR_LOGS) && I.embalmerDone(player) -> "$CARPENTER/Talking to the Carpenter after handing in the logs and after aiding the Embalmer"
            has(player, I.ATTR_LOGS) -> WAIT_SYMBOL
            has(player, I.ATTR_MET_CARPENTER) -> "$CARPENTER/Talking to the Carpenter again"
            else -> CARPENTER
        }, npc)
    }

    fun raetul(player: Player, npc: NPC) {
        val stage = I.stage(player)
        play(player, when {
            stage >= I.COMPLETE -> AFTER + "Raetul"
            stage < I.PREPARE -> "$CITY/Talking to Raetul"
            has(player, I.ATTR_MET_EMBALMER) && !has(player, I.ATTR_LINEN) && !owns(player, I.LINEN) -> "$EMBALMER/Buying linen from Raetul"
            !has(player, I.ATTR_MET_EMBALMER) -> RS + "Raetul before the Embalmer is met"
            else -> AFTER + "Raetul"
        }, npc)
    }

    fun siamun(player: Player, npc: NPC) = play(player, if (I.stage(player) < I.PREPARE) "$CITY/Talking to Siamun" else AFTER + "Siamun", npc)

    fun worker(player: Player, npc: NPC) = play(player, AFTER + if (contactDone(player)) "Worker after Contact!" else "Worker", npc)

    /** Your cat, through the amulet of catspeak. */
    fun cat(player: Player, npc: NPC) = play(player, RS + "Talking to your cat", npc)
    private fun storyTold(player: Player) = maxOf(getAttribute(player, I.ATTR_STORY, 0), if (has(player, I.ATTR_CAT_SCENE)) 1 else 0)

    /** The pyramid's door with a cat at hand; the jar is found again by it when it is lost. */
    fun openPyramid(player: Player) = play(player, when {
        I.stage(player) >= I.PREPARE -> ENTER_CEREMONY
        has(player, I.ATTR_BEEN_IN) -> ENTER_AGAIN
        else -> ENTER
    })

    /* ---- the transcript's hooks ---- */

    override fun speaker(player: Player, name: String): Int = when (name) {
        "Wanderer", "Amascut" -> IcthlarinListeners.WANDERER
        "Klenter" -> IcthlarinListeners.KLENTER
        "Sphinx" -> IcthlarinListeners.SPHINX
        "High Priest" -> IcthlarinListeners.HIGH_PRIEST
        "Priest" -> 1988
        "Possessed Priest" -> IcthlarinListeners.POSSESSED_PRIEST
        "Embalmer" -> IcthlarinListeners.EMBALMER
        "Carpenter" -> IcthlarinListeners.CARPENTER
        "Raetul" -> IcthlarinListeners.RAETUL
        "Siamun" -> IcthlarinListeners.SIAMUN
        "Worker" -> IcthlarinListeners.WORKER
        "Icthlarin" -> IcthlarinListeners.ICTHLARIN
        "Jex" -> JEX
        else -> I.catNpc(player)
    }

    override fun cond(player: Player, key: String, text: String): Boolean = when (val t = text.trimEnd(':', ' ')) {
        "If there is no room for the cat" -> freeSlots(player) < 1
        "If the player already has a full waterskin and a tinderbox", "If the player has a full waterskin and a tinderbox" -> hasSupplies(player)
        "If the player does not", "If the player does not have a full waterskin or a tinderbox" -> !hasSupplies(player)
        "If the player has a cat follower" -> I.catFollows(player)
        "If the player does not have a cat follower" -> !I.catFollows(player)
        "If the player has a cat follower or in the inventory" -> I.hasCat(player)
        "If the player does not have a cat follower or in the inventory" -> !I.hasCat(player)
        "If a ghostspeak amulet is worn" -> RestlessGhost.wearsGhostspeak(player)
        "If not", "If an amulet of ghostspeak is not worn", "If the player does not have a ghostspeak amulet equipped" -> !RestlessGhost.wearsGhostspeak(player)
        "If a catspeak amulet is worn" -> wearsCatspeak(player)
        "If a catspeak amulet is not worn" -> !wearsCatspeak(player)
        "If inside the city" -> IcthlarinListeners.insideSophanem(player.location)
        "Initially" -> !has(player, I.ATTR_BEGGED_SPHINX)
        "Subsequently" -> has(player, I.ATTR_BEGGED_SPHINX)
        "If the Sphinx previously stole the player's cat" -> has(player, I.ATTR_LOST_CAT)
        "If the player lost the token" -> !owns(player, I.SPHINX_TOKEN)
        "If player does not have the token" -> !has(player, I.ATTR_TOKEN_GIVEN) && !inInventory(player, I.SPHINX_TOKEN)
        "If the player has the token" -> has(player, I.ATTR_TOKEN_GIVEN) || inInventory(player, I.SPHINX_TOKEN)
        "If the player does not have the canopic jar" -> I.stage(player) in I.AWOKE..I.DOOR_OPEN && !I.hasJar(player)
        "If the player has the jar" -> !has(player, TMP_GAVE)
        "If the player has a bucket of sap", "If the player has a bucket of sap and the Embalmer still needs sap" -> !has(player, I.ATTR_SAP) && inInventory(player, I.BUCKET_OF_SAP)
        "If the player has salt", "If the player has salt and the Embalmer still needs salt" -> !has(player, I.ATTR_SALT) && salt(player)
        "If the player has linen", "If the player has linen and the Embalmer still needs linen" -> !has(player, I.ATTR_LINEN) && inInventory(player, I.LINEN)
        "If the player gave an item to the Embalmer" -> has(player, TMP_GAVE)
        "If the Embalmer now has all the items" -> I.embalmerDone(player)
        "If the player gave an item but the Embalmer still needs more" -> has(player, TMP_GAVE) && !I.embalmerDone(player)
        "If the player did not have any items the Embalmer needs" -> !has(player, TMP_GAVE)
        "If the player does not have 30 coins" -> !inInventory(player, I.COINS, 30)
        "If the player has 30 coins" -> inInventory(player, I.COINS, 30)
        "If the player has willow logs" -> inInventory(player, I.WILLOW_LOGS)
        "If the player does not have willow logs" -> !inInventory(player, I.WILLOW_LOGS)
        "If the Embalmer still needs help" -> !I.embalmerDone(player)
        "If the player still has the holy symbol" -> inInventory(player, I.HOLY_SYMBOL)
        "If the player lost the holy symbol" -> !inInventory(player, I.HOLY_SYMBOL)
        "If the player has a bucket of saltwater" -> inInventory(player, I.SALT_WATER)
        "If the player does not have a bucket of saltwater" -> !inInventory(player, I.SALT_WATER)
        "Before earning the cat training medal" -> !owns(player, Items.CAT_TRAINING_MEDAL_1575)
        "After earning the cat training medal" -> owns(player, Items.CAT_TRAINING_MEDAL_1575)
        "Standard dialogue" -> !nearlyOvergrown(player)
        "When getting close to being overgrown" -> nearlyOvergrown(player)
        "When not in the Varrock Sewers" -> !inBorders(player, SEWERS)
        "When in the Varrock Sewers" -> inBorders(player, SEWERS)
        else -> t == "Dialogue ${getAttribute(player, TMP_ROLL, 1)}"
    }

    private fun nearlyOvergrown(player: Player): Boolean {
        val cat = Ratcatchers.cat(player) ?: return false
        return Ratcatchers.kind(cat.itemId) == Ratcatchers.CatKind.CAT && cat.details.growth >= 90.0
    }

    override fun visible(player: Player, key: String, label: String, cond: String): Boolean {
        val topic = getAttribute(player, TMP_TOPIC, "")
        return when {
            cond == "first" -> topic.isEmpty()
            cond == "asked" -> topic.isNotEmpty()
            label == topic && key.contains("token") || label == topic && key == ACCUSED -> false
            cond == "If the Embalmer still needs tree sap" -> !has(player, I.ATTR_SAP)
            cond == "If the Embalmer still needs salt" -> !has(player, I.ATTR_SALT)
            cond == "If the Embalmer still needs linen" -> !has(player, I.ATTR_LINEN)
            cond.startsWith("If the player lost the amulet of catspeak") -> intArrayOf(I.CATSPEAK_AMULET, 6544).none { owns(player, it) }
            cond.startsWith("story ") -> isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) && cond.last().digitToInt() == storyTold(player) + 1
            else -> true
        }
    }

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? {
        if (label == "Tell me about yourself." || label == "What's going on in this city?") setAttribute(player, TMP_TOPIC, label)
        return null
    }

    override fun boxItem(player: Player, key: String, pic: String): Int = when {
        pic.startsWith("Canopic") -> I.jar(player)
        pic.startsWith("Sphinx") -> I.SPHINX_TOKEN
        pic.startsWith("Bucket") -> I.BUCKET_OF_SAP
        pic.startsWith("Pile") -> I.PILE_OF_SALT
        pic.startsWith("Linen") -> I.LINEN
        pic.startsWith("Willow") -> I.WILLOW_LOGS
        pic.startsWith("Holy") -> I.HOLY_SYMBOL
        pic.startsWith("Unholy") -> I.UNHOLY_SYMBOL
        pic.startsWith("Catspeak") -> I.CATSPEAK_AMULET
        else -> 0
    }

    override fun overhead(player: Player, name: String, text: String) {
        val who = if (name == "Cat") Ratcatchers.cat(player) else findLocalNPC(player, speaker(player, name))
        if (who != null) sendChat(who, text)
    }

    override fun event(dialogue: TranscriptDialogue, text: String) {
        val p = dialogue.who
        when {
            // the Wanderer
            text == "You pick up your cat." -> pickUpCat(p)
            text == "do=start" -> startQuest(p, Quests.ICTHLARINS_LITTLE_HELPER)
            text == "do=supplies" -> dialogue.after = { play(p, HYPNOSIS, dialogue.npc) }
            text == "The screen fades to black" -> dialogue.after = { IcthlarinListeners.hypnotise(p) }
            text == "do=klenter gone" -> { setAttribute(p, I.ATTR_KLENTER_GONE, true); playAudio(p, IcthlarinSounds.SPECTRE_REMOVE); refresh(p) }
            // the Sphinx
            text.startsWith("Then I suggest you find something to remind you") -> setAttribute(p, I.ATTR_MET_SPHINX, true)
            text == "Can you help me? Please?" -> setAttribute(p, I.ATTR_BEGGED_SPHINX, true)
            text == "Meow." && I.hasCat(p) -> playAudio(p, IcthlarinSounds.MEOW)
            text == "do=losecat" -> loseCat(p)
            text == "do=accused" -> dialogue.after = { play(p, ACCUSED, dialogue.npc) }
            text == "The Sphinx gives you a token." -> { addItemOrDrop(p, I.SPHINX_TOKEN); I.setStage(p, I.SEE_PRIEST) }
            text == "The Sphinx gives you another token." -> addItemOrDrop(p, I.SPHINX_TOKEN)
            text == "The Sphinx hands you an amulet of catspeak." -> addItemOrDrop(p, I.CATSPEAK_AMULET)
            // the High Priest
            text == "You hand the token to the High Priest." -> { removeItem(p, I.SPHINX_TOKEN); setAttribute(p, I.ATTR_TOKEN_GIVEN, true) }
            text == "I see. I guess that makes sense." -> I.setStage(p, I.RETURN_JAR)
            text == "The High Priest gives you a burial jar." -> { setAttribute(p, TMP_GAVE, true); giveJar(p) }
            text.startsWith("You notice an oddly familiar decorative jar") -> giveJar(p)
            text.startsWith("That's right. We need the carpenter to create") -> I.setStage(p, I.PREPARE)
            text == "You give the holy symbol to the High Priest." -> while (removeItem(p, I.HOLY_SYMBOL)) { /* every copy */ }
            text.startsWith("We have a few things to finish here") -> I.setStage(p, I.LEAVE_CHAMBER)
            text == "receives=amulet of catspeak" -> dialogue.after = { if (I.stage(p) == I.FREED) finishQuest(p, Quests.ICTHLARINS_LITTLE_HELPER) }
            // the pyramid's door
            text == "Meeeow." -> playAudio(p, IcthlarinSounds.HAPPY_MEOW)
            text == "The player enters the pyramid" -> dialogue.after = { PyramidScenes.enterPyramid(p) }
            // the Embalmer, Raetul and the Carpenter
            text.startsWith("That's right. I need three things") -> setAttribute(p, I.ATTR_MET_EMBALMER, true)
            text == "You hand a bucket of sap to the embalmer." -> hand(p, I.ATTR_SAP, I.BUCKET_OF_SAP)
            text == "You hand some salt to the embalmer." -> hand(p, I.ATTR_SALT, if (inInventory(p, I.PILE_OF_SALT)) I.PILE_OF_SALT else I.BAG_OF_SALT)
            text == "You hand a sheet of linen to the embalmer." -> hand(p, I.ATTR_LINEN, I.LINEN)
            text.startsWith("The merchant takes your money") -> if (removeItem(p, Item(I.COINS, 30))) addItemOrDrop(p, I.LINEN)
            text.startsWith("Ah yes, it needs to be made from willow") -> setAttribute(p, I.ATTR_MET_CARPENTER, true)
            text == "You give the carpenter some willow logs." -> if (removeItem(p, I.WILLOW_LOGS)) setAttribute(p, I.ATTR_LOGS, true)
            text == "do=symbol later" -> dialogue.after = { play(p, WAIT_SYMBOL, dialogue.npc, from = "I'm still working on that symbol") }
            text == "The carpenter gives you a holy symbol." -> { addItemOrDrop(p, I.HOLY_SYMBOL); I.setStage(p, I.HAVE_SYMBOL) }
            text.startsWith("You pour the water into the suntrap") -> if (removeItem(p, I.SALT_WATER)) {
                animate(p, IcthlarinListeners.POUR)
                addItem(p, I.BUCKET)
                addItemOrDrop(p, I.PILE_OF_SALT)
            }
            text == "do=scrape" -> if (has(p, I.ATTR_SUNTRAP)) { removeAttribute(p, I.ATTR_SUNTRAP); addItemOrDrop(p, I.PILE_OF_SALT) }
            text == "do=shop" -> dialogue.npc?.id?.let { id -> dialogue.after = { openNpcShop(p, id) } }
            // inside
            text == "The flashback ends early" -> dialogue.after = { PyramidScenes.outOfMemory(p) { play(p, WOKEN) } }
            text == "(The wanderer teleports into the chamber)" -> Ceremony.wandererComes(p)
            text.startsWith("You! Priest of the dog lord") -> Ceremony.possession(p)
            text == "(The Devourer teleports away)" -> Ceremony.wandererGoes(p)
            text == "do=chest" -> IcthlarinListeners.takeChest(p)
            text == "do=hide" -> dialogue.after = { IcthlarinListeners.hideSymbol(p) }
            text == "do=search" -> dialogue.after = { Sarcophagi.search(p) }
            // the cat
            text == "do=cat scene" -> dialogue.after = { setAttribute(p, I.ATTR_STORY, 1); CatspeakCutscene(p).start() }
            text == "do=story 1" -> dialogue.after = { play(p, STORY + "first time", dialogue.npc) }
            text == "do=story 2" -> dialogue.after = { setAttribute(p, I.ATTR_STORY, 2); play(p, STORY + "second time", dialogue.npc) }
            text == "do=story 3" -> dialogue.after = { play(p, STORY + "after that", dialogue.npc) }
        }
    }

    private fun hand(player: Player, attr: String, item: Int) {
        if (!removeItem(player, item)) return
        setAttribute(player, attr, true)
        setAttribute(player, TMP_GAVE, true)
    }

    /** Your cat off the ground and into the backpack; false when it will not fit. */
    fun pickUpCat(player: Player): Boolean {
        if (!I.catFollows(player)) return true
        if (freeSlots(player) < 1) return false
        player.familiarManager.pickup()
        playAudio(player, IcthlarinSounds.PICK_UP)
        return true
    }

    /** The Sphinx's bargain: a wrong answer costs the cat, wherever it is, for good. */
    private fun loseCat(player: Player) {
        if (I.catFollows(player)) player.familiarManager.dismiss()
        else Ratcatchers.catItem(player)?.let { removeItem(player, it) }
        playAudio(player, IcthlarinSounds.SAD_MEOW)
        setAttribute(player, I.ATTR_LOST_CAT, true)
    }

    /** The jar of the Wanderer's choosing, if it is not there. */
    fun giveJar(player: Player) {
        IcthlarinListeners.chooseJar(player)
        if (!I.hasJar(player)) addItemOrDrop(player, I.jar(player))
    }
}

/** What A Tail of Two Cats falls back on: the Sphinx's own conversation. */
class SphinxDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        val sphinx = npc ?: NPC(IcthlarinListeners.SPHINX)
        end()
        IcthlarinTalk.sphinx(p, sphinx)
    }
}
/** Selling to the Embalmer (sap, 30 each) and the Carpenter (willow logs, 40 each) once the quest is done. */
class SophanemBuyerDialogue(private val item: Int, private val price: Int, private val noun: String) : DialogueLabeller() {
    private fun sell(player: Player, amount: Int) {
        val n = minOf(amount, amountInInventory(player, item))
        if (n > 0 && removeItem(player, Item(item, n))) {
            addItemOrDrop(player, I.COINS, n * price)
            sendMessage(player, "You sell $n $noun for ${n * price} coins.")
        }
    }

    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER) -> "closed"
                !inInventory(player, item) -> "none"
                else -> "sell"
            })
        }

        label("closed")
            npc("Sorry, adventurer, I have nothing to trade with you.")

        label("none")
            npc("I pay $price coins each for $noun. Bring me some.")

        label("sell")
            npc("I pay $price coins each for $noun. How many will you sell?")
            options(
                DialogueOption("s1", "1", skipPlayer = true),
                DialogueOption("s5", "5", skipPlayer = true),
                DialogueOption("s10", "10", skipPlayer = true),
                DialogueOption("s20", "20", skipPlayer = true)
            )

        label("s1")
            exec { player, _ -> sell(player, 1) }
            npc("A pleasure.")
        label("s5")
            exec { player, _ -> sell(player, 5) }
            npc("A pleasure.")
        label("s10")
            exec { player, _ -> sell(player, 10) }
            npc("A pleasure.")
        label("s20")
            exec { player, _ -> sell(player, 20) }
            npc("A pleasure.")
    }
}
