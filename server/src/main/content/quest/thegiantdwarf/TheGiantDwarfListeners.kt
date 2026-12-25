package content.quest.thegiantdwarf

import content.data.Quests
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_CLOTHES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_DIR_DECLINED
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_DIR_TASKS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_SEC_TASKS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_TASK_AMOUNT
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_TASK_DUE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_TASK_ITEM
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_THURGO_RETURN
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.ATTR_WORK
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_RESTORED
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_RUSTY
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_SAPPHIRES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.AXE_SHARP
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.BOOK
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.CLOTHES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.COAL
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.COINS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.GATHER
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.LEFT_BOOT
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.LOGS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MEETING_NOTES
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MODEL_AXE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.MODEL_BOOTS
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.RIGHT_BOOT
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.SAPPHIRE
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.TINDERBOX
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_BOOK_GIVEN
import content.quest.thegiantdwarf.TheGiantDwarf.Companion.VB_COMPANY
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import org.rs09.consts.Components

/**
 * The Giant Dwarf's people, objects and items: the boat ride that breaks the statue, the library's bookcases,
 * Vermundi's spinning machine, Dromund's two boots, the sapphires for the axe's hilt, Thurgo's way back, and the
 * meeting that ends the quest. The lines are in [TheGiantDwarfDialogues.kt].
 */
class TheGiantDwarfListeners : InteractionListener {

    companion object {
        const val BOATMAN = 2205
        const val ORE_BOATMAN = 1846
        const val VELDABAN = 2129
        const val BLASIDAR = 2141
        const val VERMUNDI = 2162
        const val LIBRARIAN = 2165
        const val SARO = 2153
        const val DROMUND = 2169
        const val SANTIRI = 2152
        const val THURGO = 604
        const val TRADE_REFEREE = 2127
        const val RED_AXE_SECRETARY = 2099
        const val RED_AXE_DIRECTOR = 2107
        const val DROMUNDS_CAT = 2140
        const val ASSISTANT = 2166
        const val CUSTOMER = 2167
        const val HUMAN_CUSTOMER = 2168
        val RELDO = intArrayOf(2660, 2661)
        /** Riki is NPC 2142, shown as one of 2143 to 2150 by what he has been given. */
        val RIKI = intArrayOf(2142, 2143, 2144, 2145, 2146, 2147, 2148, 2149, 2150)
        const val SPINNING_MACHINE = 6080
        const val CLIMBABLE_BOOKCASE = 6092
        const val MAX_CLIMB_WEIGHT = 30.0

        /** In front of Commander Veldaban, in the Black Guard's headquarters. */
        val VELDABAN_TILE: Location = Location.create(2828, 10214, 0)
        /** Outside Blasidar's workshop, where Thurgo's trick lands you. */
        val SCULPTOR_TILE: Location = Location.create(2905, 10207, 0)
        /** The left boot is on the table by Dromund's door, the right on the table at his north window. */
        val LEFT_BOOT_TILE: Location = Location.create(2838, 10220, 0)
        val RIGHT_BOOT_TILE: Location = Location.create(2836, 10226, 0)

        /** Accounts that reached Keldagrim before the quest existed still ride without it. */
        fun ridesWithoutQuest(player: Player): Boolean = getAttribute(player, "keldagrim-visited", false)

        /** The first trip to Keldagrim: the cutscene down the Kelda, in which the ship hits the statue. */
        fun boatRide(player: Player) {
            closeDialogue(player)
            if (!TheGiantDwarf.meetsSkills(player) || TheGiantDwarf.stage(player) != 0) return
            BoatRideCutscene(player).start()
        }

        /** Veldaban's escort to the Consortium's meeting, which ends the quest. */
        fun meeting(player: Player) {
            closeDialogue(player)
            if (TheGiantDwarf.stage(player) != TheGiantDwarf.MEETING) return
            ConsortiumMeetingCutscene(player).start()
        }

        /** Thurgo's one free trip back, offered when he has worked on the axe. */
        fun thurgoReturn(player: Player) {
            closeDialogue(player)
            if (!getAttribute(player, ATTR_THURGO_RETURN, false)) return
            removeAttribute(player, ATTR_THURGO_RETURN)
            teleport(player, SCULPTOR_TILE)
            sendMessage(player, "Thurgo mutters something in an old tongue, and you find yourself in Keldagrim.")
        }

        private fun wantsBoots(player: Player) = TheGiantDwarf.stage(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_BOOTS) && !hasAnItem(player, BOOTS).exists()

        /** Dromund paces between his two boots: he sees a boot being taken when he stands within two tiles of it. */
        private fun dromundWatches(player: Player, boot: Location): Boolean {
            val dromund = findLocalNPC(player, DROMUND) ?: return false
            if (!dromund.location.withinDistance(boot, 2)) return false
            sendNPCDialogue(player, DROMUND, "Hey! Hands off my boots, you thieving human!", FacialExpression.OLD_ANGRY1)
            return true
        }

        /** Both boots in the pack make the pair. */
        fun combineBoots(player: Player) {
            if (inInventory(player, LEFT_BOOT) && inInventory(player, RIGHT_BOOT) && removeItem(player, LEFT_BOOT) && removeItem(player, RIGHT_BOOT)) {
                addItem(player, BOOTS)
                sendItemDialogue(player, BOOTS, "You now have both boots: an exquisite pair, fit for a king.")
            }
        }

        /**
         * Telekinetic Grab on the right boot, called by the spell in place of its line-of-sight check (the window
         * table blocks projectiles in this engine): from outside the house, at the north window, when Dromund is away.
         */
        @JvmStatic
        fun telegrabBoot(player: Player, item: GroundItem): Boolean {
            val l = player.location
            when {
                !wantsBoots(player) || hasAnItem(player, RIGHT_BOOT).exists() -> sendMessage(player, "You have no reason to take that.")
                l.y <= RIGHT_BOOT_TILE.y -> sendMessage(player, "Dromund would see you take it from in here. Perhaps from outside, through the window.")
                !l.withinDistance(item.location, 3) || Math.abs(l.x - item.location.x) > 1 -> sendMessage(player, "I can't reach that.")
                dromundWatches(player, item.location) -> {}
                getStatLevel(player, Skills.THIEVING) < 14 -> sendMessage(player, "You need a Thieving level of 14 to steal the boot.")
                else -> {
                    GameWorld.Pulser.submit(object : Pulse(6, player) {
                        override fun pulse(): Boolean {
                            combineBoots(player)
                            return true
                        }
                    })
                    return true
                }
            }
            return false
        }
    }

    override fun defineListeners() {
        // The boatmen
        on(BOATMAN, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, DwarvenBoatmanDialogue(), node as NPC)
            return@on true
        }
        // academy: the ore boatman's lines and his gold service are Between a Rock...'s (quest/betweenarock)
        on(ORE_BOATMAN, IntType.NPC, "talk-to") { player, node -> content.quest.betweenarock.BetweenARockListeners.oreBoatman(player, node, false) }
        on(ORE_BOATMAN, IntType.NPC, "deliver-gold") { player, node -> content.quest.betweenarock.BetweenARockListeners.oreBoatman(player, node, true) }

        // The quest's people. Shopkeepers offer their shop when the quest has no business with them.
        on(VELDABAN, IntType.NPC, "talk-to") { player, node -> if (!content.quest.forgettabletale.Ft.veldaban(player, node as NPC)) DialogueLabeller.open(player, VeldabanDialogue(), node as NPC); return@on true } // academy: Forgettable Tale speaks first when it has something to say
        on(BLASIDAR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BlasidarDialogue(), node as NPC); return@on true }
        on(RIKI, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, RikiDialogue(), node as NPC); return@on true }
        on(VERMUNDI, IntType.NPC, "talk-to") { player, node ->
            // the quest comes first; otherwise the shopkeeper may have a minitask
            if (TheGiantDwarf.stage(player) == GATHER) DialogueLabeller.open(player, VermundiDialogue(), node as NPC)
            else DialogueLabeller.open(player, MinitaskDialogue(MinitaskGiver.of(VERMUNDI)!!) { p, n -> DialogueLabeller.open(p, VermundiDialogue(), n) }, node as NPC)
            return@on true
        }
        on(LIBRARIAN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LibrarianDialogue(), node as NPC); return@on true }
        on(SARO, IntType.NPC, "talk-to") { player, node ->
            // the quest comes first; otherwise the shopkeeper may have a minitask
            if (TheGiantDwarf.stage(player) == GATHER) DialogueLabeller.open(player, SaroDialogue(), node as NPC)
            else DialogueLabeller.open(player, MinitaskDialogue(MinitaskGiver.of(SARO)!!) { p, n -> DialogueLabeller.open(p, SaroDialogue(), n) }, node as NPC)
            return@on true
        }
        on(DROMUND, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, DromundDialogue(), node as NPC); return@on true }
        on(SANTIRI, IntType.NPC, "talk-to") { player, node ->
            // the quest comes first; otherwise the shopkeeper may have a minitask
            if (TheGiantDwarf.stage(player) == GATHER) DialogueLabeller.open(player, SantiriDialogue(), node as NPC)
            else DialogueLabeller.open(player, MinitaskDialogue(MinitaskGiver.of(SANTIRI)!!) { p, n -> DialogueLabeller.open(p, SantiriDialogue(), n) }, node as NPC)
            return@on true
        }
        on(TRADE_REFEREE, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, TradeRefereeDialogue(), node as NPC); return@on true }
        on(THURGO, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.defenderofvarrock.DefenderListeners.answer(player, node as NPC)) return@on true // academy: Defender of Varrock
            val axeWork = TheGiantDwarf.stage(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_AXE) &&
                (inInventory(player, AXE_RUSTY) || inInventory(player, AXE_SAPPHIRES))
            if (axeWork) DialogueLabeller.open(player, ThurgoAxeDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(RELDO, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.defenderofvarrock.DefenderListeners.answer(player, node as NPC)) return@on true // academy: Defender of Varrock
            if (content.quest.tailoftwocats.TwoCatsListeners.reldo(player, node as NPC)) return@on true // academy: A Tail of Two Cats
            // his own handler tells of the Imcando while The Knight's Sword is at that point; the axe's errand needs it at any time
            val axeErrand = TheGiantDwarf.stage(player) == GATHER && !TheGiantDwarf.hasGiven(player, MODEL_AXE) &&
                getAttribute(player, TheGiantDwarf.ATTR_AXE, 0) == 1 && !hasAnItem(player, AXE_RESTORED).exists() &&
                getQuestStage(player, Quests.THE_KNIGHTS_SWORD) != 10
            if (axeErrand) DialogueLabeller.open(player, ReldoImcandoDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(DROMUNDS_CAT, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, DROMUNDS_CAT, "Hssss!", FacialExpression.CHILD_NORMAL)
            sendMessage(player, "The cat does not take its eyes off you, or off the boot in the window.")
            return@on true
        }
        on(ASSISTANT, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LibraryFolkDialogue(0), node as NPC); return@on true }
        on(CUSTOMER, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LibraryFolkDialogue(1), node as NPC); return@on true }
        on(HUMAN_CUSTOMER, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, LibraryFolkDialogue(2), node as NPC); return@on true }
        for (company in TheGiantDwarf.Company.values()) {
            on(company.secretary, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, SecretaryDialogue(company), node as NPC); return@on true }
            on(company.director, IntType.NPC, "talk-to") { player, node -> if (!content.quest.forgettabletale.Ft.director(player, node as NPC)) DialogueLabeller.open(player, DirectorDialogue(company), node as NPC); return@on true } // academy: Forgettable Tale: the boarded-up tunnel
        }
        on(RED_AXE_SECRETARY, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, RED_AXE_SECRETARY, "The Red Axe has no work for outsiders, and no time for them. Leave.", FacialExpression.OLD_NORMAL)
            return@on true
        }
        on(RED_AXE_DIRECTOR, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, RED_AXE_DIRECTOR, "I am Hreidmar, director of the Red Axe, and I do not speak with humans. My secretary will show you out.", FacialExpression.OLD_NORMAL)
            return@on true
        }

        // The library: the book on costumes is on a top shelf, and the shelves do not bear much weight
        on(CLIMBABLE_BOOKCASE, IntType.SCENERY, "climb") { player, _ ->
            val looking = TheGiantDwarf.stage(player) == GATHER && getAttribute(player, ATTR_CLOTHES, 0) == 2 &&
                getVarbit(player, VB_BOOK_GIVEN) == 0 && !hasAnItem(player, BOOK).exists()
            when {
                player.settings.weight > MAX_CLIMB_WEIGHT -> sendMessage(player, "The bookcase creaks under you. You are carrying too much to climb it.")
                !looking -> sendMessage(player, "You climb up and look along the top shelf, but find nothing of interest.")
                !addItem(player, BOOK) -> sendMessage(player, "You see an old book on the top shelf, but have no room to carry it.")
                else -> {
                    animate(player, 828) // climbing
                    sendItemDialogue(player, BOOK, "You climb the bookcase and find a book on dwarven costumes on the top shelf.")
                }
            }
            return@on true
        }

        // Vermundi's spinning machine: coal and logs in the firebox, then a tinderbox
        onUseWith(IntType.SCENERY, LOGS + intArrayOf(COAL, TINDERBOX), SPINNING_MACHINE) { player, used, _ ->
            val step = if (TheGiantDwarf.stage(player) == GATHER) getAttribute(player, ATTR_CLOTHES, 0) else 0
            val log = LOGS.firstOrNull { inInventory(player, it) }
            when {
                step < 3 -> sendMessage(player, "You have no reason to meddle with Vermundi's machine.")
                step >= 5 -> sendMessage(player, "The spinning machine is already running.")
                used.id == TINDERBOX && step == 3 -> sendMessage(player, "There is nothing in the firebox to light. The machine needs coal and logs.")
                used.id == TINDERBOX -> {
                    if (getStatLevel(player, Skills.FIREMAKING) < 16) {
                        sendMessage(player, "You need a Firemaking level of 16 to get the machine going.")
                    } else {
                        setAttribute(player, ATTR_CLOTHES, 5)
                        animate(player, 733) // lighting a fire
                        sendMessage(player, "You light the fuel in the firebox...")
                        sendMessage(player, "...and successfully start the engine!")
                    }
                }
                step == 4 -> sendMessage(player, "The firebox is full. It needs to be lit with a tinderbox.")
                log == null || !inInventory(player, COAL) -> sendMessage(player, "The machine needs both coal and logs in its firebox.")
                removeItem(player, COAL) && removeItem(player, log ?: 0) -> {
                    setAttribute(player, ATTR_CLOTHES, 4)
                    animate(player, 832) // reaching into the firebox
                    sendMessage(player, "You load the spinning machine with coal and logs.")
                }
            }
            return@onUseWith true
        }

        // Dromund's boots: the left by hand when he is away from it, the right only by Telekinetic Grab (see telegrabBoot)
        on(LEFT_BOOT, IntType.GROUNDITEM, "take") { player, node ->
            val item = node as GroundItem
            if (item.location != LEFT_BOOT_TILE) return@on PickupHandler.take(player, item)
            when {
                !wantsBoots(player) || hasAnItem(player, LEFT_BOOT).exists() -> sendMessage(player, "You have no reason to take that.")
                dromundWatches(player, item.location) -> {}
                getStatLevel(player, Skills.THIEVING) < 14 -> sendMessage(player, "You need a Thieving level of 14 to steal the boot.")
                else -> {
                    PickupHandler.take(player, item)
                    if (getAttribute(player, ATTR_BOOTS, 0) < 2) setAttribute(player, ATTR_BOOTS, 2)
                    combineBoots(player)
                }
            }
            return@on true
        }
        on(RIGHT_BOOT, IntType.GROUNDITEM, "take") { player, node ->
            val item = node as GroundItem
            if (item.location != RIGHT_BOOT_TILE) {
                PickupHandler.take(player, item)
                combineBoots(player)
            } else sendMessage(player, "The boot stands in the window, right under Dromund's nose. You would never get a hand to it unseen.")
            return@on true
        }
        onUseWith(IntType.ITEM, LEFT_BOOT, RIGHT_BOOT) { player, _, _ ->
            combineBoots(player)
            return@onUseWith true
        }

        // Three cut sapphires for the hilt of the king's axe
        onUseWith(IntType.ITEM, SAPPHIRE, AXE_RUSTY, AXE_SHARP) { player, used, with ->
            val axe = if (used.id == SAPPHIRE) with.id else used.id
            when {
                getStatLevel(player, Skills.CRAFTING) < 12 -> sendMessage(player, "You need a Crafting level of 12 to set the sapphires.")
                amountInInventory(player, SAPPHIRE) < 3 -> sendMessage(player, "The hilt has settings for three sapphires. You need all three.")
                removeItem(player, Item(SAPPHIRE, 3)) && removeItem(player, axe) -> {
                    if (axe == AXE_SHARP) {
                        addItem(player, AXE_RESTORED)
                        sendMessage(player, "You set the three sapphires into the hilt. The axe is fit for a king!")
                    } else {
                        addItem(player, AXE_SAPPHIRES)
                        sendMessage(player, "You set the three sapphires into the hilt.")
                        sendMessage(player, "Great, all it needs now is a little sharpening!")
                    }
                }
            }
            return@onUseWith true
        }

        // None of it is for wearing
        onEquip(intArrayOf(AXE_RUSTY, AXE_SHARP, AXE_SAPPHIRES, AXE_RESTORED)) { player, _ ->
            sendMessage(player, "The axe is five hundred years old. You dare not swing it for fear of breaking it.")
            return@onEquip false
        }
        onEquip(intArrayOf(LEFT_BOOT, RIGHT_BOOT, BOOTS, CLOTHES)) { player, _ ->
            sendMessage(player, "These were made for a dwarf, and a king at that. They would never fit you.")
            return@onEquip false
        }
        on(MEETING_NOTES, IntType.ITEM, "read") { player, _ ->
            sendDialogueLines(player, "Minutes of the Consortium of Keldagrim. Resolved, after long debate:",
                "that the statue of King Alvis be rebuilt by Blasidar the sculptor,", "and that it bear the head of a director, as the human proposed.",
                "The Red Axe abstained.")
            return@on true
        }
    }
}

/** The orders the companies hand out: ore for a secretary, bars for a director, each against the clock. */
object TradeTasks {
    private const val OFFER_ITEM = "giantdwarf:offer-item"
    private const val OFFER_AMOUNT = "giantdwarf:offer-amount"
    private const val LAST_ORDER = "giantdwarf:last-order"

    private fun minuteNow() = (platform.clock.GameClock.millis() / 60000L).toInt() // academy: game clock

    /** The Yellow Fortune takes only women, the Brown Engine only men. */
    fun admits(player: Player, company: TheGiantDwarf.Company) = when (company) {
        TheGiantDwarf.Company.YELLOW_FORTUNE -> !player.appearance.isMale
        TheGiantDwarf.Company.BROWN_ENGINE -> player.appearance.isMale
        else -> true
    }

    /** The NPC a townsfolk minitask is for; 0 while the order in hand is a company's. */
    const val ATTR_TASK_NPC = "/save:giantdwarf:task-npc"

    /** A company's order in hand (a shopkeeper's minitask is not one). */
    fun hasTask(player: Player) = getAttribute(player, ATTR_TASK_ITEM, 0) > 0 && getAttribute(player, ATTR_TASK_NPC, 0) == 0
    fun fromDirector(player: Player) = getAttribute(player, ATTR_TASK_ITEM, 0) in TheGiantDwarf.BARS
    fun late(player: Player) = minuteNow() > getAttribute(player, ATTR_TASK_DUE, 0)
    fun last(player: Player): String = getAttribute(player, LAST_ORDER, "Your delivery")

    /** quest_helper's puzzle hook: the company order in hand as the step's items (fetched from the bank), or null. */
    fun orderItems(player: Player): List<Map<String, Any?>>? {
        if (!hasTask(player)) return null
        val item = getAttribute(player, ATTR_TASK_ITEM, 0)
        return listOf(mapOf("item" to getItemName(item), "id" to item, "count" to getAttribute(player, ATTR_TASK_AMOUNT, 0)))
    }

    /** Picks an order to put to the player: two to five of an ore, or of a bar from a director. */
    fun offer(player: Player, company: TheGiantDwarf.Company, director: Boolean) {
        val pool = if (director) TheGiantDwarf.BARS else TheGiantDwarf.ORES
        setAttribute(player, OFFER_ITEM, pool.random())
        setAttribute(player, OFFER_AMOUNT, (2..5).random())
    }

    fun offered(player: Player): String {
        val item = getAttribute(player, OFFER_ITEM, 0)
        return if (item <= 0) "nothing just now" else "${getAttribute(player, OFFER_AMOUNT, 0)} x ${getItemName(item).lowercase()}"
    }

    fun clearOffer(player: Player) = removeAttributes(player, OFFER_ITEM, OFFER_AMOUNT)

    fun accept(player: Player, company: TheGiantDwarf.Company, director: Boolean) {
        val item = getAttribute(player, OFFER_ITEM, 0)
        if (item <= 0) return
        setAttribute(player, ATTR_WORK, company.id)
        setAttribute(player, ATTR_TASK_ITEM, item)
        setAttribute(player, ATTR_TASK_AMOUNT, getAttribute(player, OFFER_AMOUNT, 2))
        setAttribute(player, ATTR_TASK_DUE, minuteNow() + TheGiantDwarf.TASK_MINUTES)
        clearOffer(player)
    }

    /** Working for another company starts from nothing there. */
    fun switchTo(player: Player, company: TheGiantDwarf.Company) {
        drop(player)
        setAttribute(player, ATTR_WORK, company.id)
        setAttribute(player, ATTR_SEC_TASKS, 0)
        setAttribute(player, ATTR_DIR_TASKS, 0)
        setAttribute(player, ATTR_DIR_DECLINED, 0)
    }

    fun drop(player: Player) = removeAttributes(player, ATTR_TASK_ITEM, ATTR_TASK_AMOUNT, ATTR_TASK_DUE, ATTR_TASK_NPC)

    /**
     * Hands the order in and counts it towards the secretary's five or the director's two. A minitask pays, by the
     * 2009 wiki, "several hundred coins or 500-1000 experience" in the skill of the goods: Mining for ore and clay,
     * Smithing for bars.
     */
    fun deliver(player: Player): Boolean {
        val item = getAttribute(player, ATTR_TASK_ITEM, 0)
        val amount = getAttribute(player, ATTR_TASK_AMOUNT, 0)
        if (item <= 0 || amount <= 0 || amountInInventory(player, item) < amount || !removeItem(player, Item(item, amount))) return false
        val director = fromDirector(player)
        val counter = if (director) ATTR_DIR_TASKS else ATTR_SEC_TASKS
        setAttribute(player, counter, getAttribute(player, counter, 0) + 1)
        setAttribute(player, LAST_ORDER, "$amount x ${getItemName(item).lowercase()}")
        if ((0..1).random() == 0) {
            val coins = (200..600).random()
            platform.market.CoinFlow.pay(player, "quests", coins)
            sendMessage(player, "You are paid $coins coins.")
        } else {
            val xp = (500..1000).random()
            rewardXP(player, if (director) Skills.SMITHING else Skills.MINING, xp.toDouble())
            sendMessage(player, "You are rewarded with $xp ${if (director) "Smithing" else "Mining"} experience.")
        }
        drop(player)
        return true
    }

    /** A director who is turned down three times sends you back to his secretary for one more order. */
    fun declineDirector(player: Player): Boolean {
        clearOffer(player)
        val declined = getAttribute(player, ATTR_DIR_DECLINED, 0) + 1
        if (declined < 3) {
            setAttribute(player, ATTR_DIR_DECLINED, declined)
            return false
        }
        setAttribute(player, ATTR_DIR_DECLINED, 0)
        setAttribute(player, ATTR_SEC_TASKS, TheGiantDwarf.SECRETARY_TASKS - 1)
        return true
    }

    fun join(player: Player, company: TheGiantDwarf.Company) {
        drop(player)
        setAttribute(player, ATTR_WORK, company.id)
        setVarbit(player, VB_COMPANY, company.id, true)
    }
}

/**
 * Dromund walks a square round the table in the middle of his house (the 2009 wiki: "he walks in a square around his
 * house if you don't block his way"), so each boot is out of his sight for half the round.
 */
class DromundBehavior : NPCBehavior(TheGiantDwarfListeners.DROMUND) {
    companion object {
        const val PACE = 8
        val CORNERS = arrayOf(Location.create(2835, 10221, 0), Location.create(2840, 10221, 0), Location.create(2840, 10225, 0), Location.create(2835, 10225, 0))
    }

    override fun onCreation(self: NPC) { self.isWalks = false }

    override fun tick(self: NPC): Boolean {
        if (self.dialoguePlayer == null && GameWorld.ticks % PACE == 0) {
            Pathfinder.find(self, CORNERS[(GameWorld.ticks / PACE) % CORNERS.size]).walk(self)
        }
        return true
    }
}
