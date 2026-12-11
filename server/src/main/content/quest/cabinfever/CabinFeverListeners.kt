package content.quest.cabinfever

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.cabinfever.CabinFeverItems as I
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery

/**
 * Every object, NPC and item Cabin Fever touches: Bill Teach's five forms, the enemy crew, the Adventurous's gangplank
 * at Port Phasmatys, the two lockers and their screens (interfaces 501 and 502, the cache's own), the hull, the powder
 * kegs, the enemy's keg and fuse, the climbing nets and hoisted sails, the plunder and its storage, the cannon, and the
 * Book o' piracy. No other listener registers any of these ids (checked against the engine's dump of listeners).
 */
class CabinFeverListeners : InteractionListener, InterfaceListener {

    companion object {
        const val BILL_INN = 3155
        const val BILL_PORT_SHIP = 3157
        const val BILL_HARMLESS = 3159
        const val BILL_HARMLESS_SHIP = 3160
        val MOS_TRADERS = intArrayOf(3161, 3162, 3163, 3164, 3166) // Charley, Smith, Joe, Mama, Mike

        const val GANGPLANK = 11209
        const val CANNON = 11213
        val CANNON_LOADED = 11214
        val CANNON_BROKEN = intArrayOf(11215, 11216)
        const val CANNON_READY = 11217
        val HOLE_WRAPPERS = intArrayOf(11221, 11222, 11223)
        const val HULL_FILL = 11317
        const val HULL_WATERPROOF = 11318
        val CRATE = intArrayOf(11228, 11229)
        val CHEST = intArrayOf(11231, 11232)
        val BARREL = intArrayOf(11234, 11235)
        const val STORAGE = 11236
        const val ENEMY_KEG = 11237
        val ENEMY_KEG_SHOWN = intArrayOf(11238, 11239, 11240)
        val FUSES = intArrayOf(11241, 11242)
        const val NET_DOWN = 11244
        const val OWN_KEG = 11245
        const val REPAIR_LOCKER = 11246
        const val REPAIR_LOCKER_OPEN = 11247
        const val GUN_LOCKER = 11248
        const val GUN_LOCKER_OPEN = 11249
        const val NET = 11310
        val SAILS = intArrayOf(11297, 11294)
        const val GUN_LOCKER_IFACE = 501
        const val REPAIR_LOCKER_IFACE = 502

        /** The gangplank at Port Phasmatys's east dock (11209 in PortsObjectPlugin): true if Cabin Fever took the click. */
        @JvmStatic fun board(player: Player): Boolean {
            if (CabinFever.stage(player) == 0 && !CabinFever.canSailWithBill(player)) return false
            sendMessage(player, "You board the ship.")
            teleport(player, CabinFeverBattle.PORT_DECK)
            return true
        }

        fun ownsBook(player: Player) = inInventory(player, I.BOOK) || inBank(player, I.BOOK) || inEquipment(player, I.BOOK)

        /** Pirates' trade without the book. */
        fun needsBook(player: Player) = !inInventory(player, I.BOOK) &&
            !content.quest.rockingout.RockingOut.needsNoBook(player) // academy: Rocking Out lets you understand pirates without the book

        private const val LEFT = 55
        private const val RIGHT = 66
        private const val WIDTH = 26
        private const val LINES = 11

        /** The Little Book o' Piracy (OSRS Transcript:Book o' Piracy), wrapped to the eleven-line pages of book 49. */
        private val BOOK_TEXT = listOf(
            "The Little Book o' Piracy", "By Cap'n Hook-Hand Morrisane", "(an AMCE product)", "",
            "Chapter 1; So you've decided to become a pirate.", "",
            "Piracy; a life of adventure and romance. The stuff of legends and tales told all over the world. And you, humble reader, have decided to join these brave men and women in the exciting field of unlicensed privateering and wholesale plunder redistribution. I congratulate you on making the correct lifestyle choice.", "",
            "While many consider pirates to be unwashed, ignorant, thieving brigands, the truth is that they are a valued and important part of the economy. Without them, the architects that design sea-defences against their attacks would be unemployed. The guards in sea ports would be laid off, and the honest merchants that buy their second-hand goods would lose a small portion of their income. So you see, by living a life filled with adventure, thievery, romance, plundering, danger and stealing, they are adding to the happiness of the community as a whole. Surely these brave individuals have nothing to be ashamed of for selling their hard-earned loot to respectable merchants in exchange for a reasonable sum of gold. I would go as far as to say it is their duty to redistribute such wealth that they come across in this way, so as to uphold the noble, ancient and profitable honour of the pirates.", "",
            "Chapter 2; Looking like a pirate", "",
            "First, to be recognised as a pirate, you have to look like a pirate. If you look like an accountant, then people will be confused when you begin talking about 'briny deep' this and 'plundering' that. It also saves time explaining at parties and other social gatherings exactly what you do for a living, allowing precious extra hours of plundering and looting. Pirates must look nautical. This look can be achieved by wearing trousers made from old sails, usually striped. You can also wear an old, tattered naval uniform, as this makes you look like you have been trained by the navy before you left for your own, dark and grim reasons. I suggest you come up with at least two good reasons why you left, as customs and excise tend to alert naval officials to 'deserters'.", "",
            "Piracy is a dangerous profession, and can be hazardous to the pirates' extremities. Preventing such injuries with either a hand- covering hook or a patch to protect your eye is always a good plan. This also leaves you prepared for the eventual loss of the extremity, as you are already carrying a replacement around with you. Piratical accessories can also include (but are not limited to) cutlasses and scimitars, pirate hats, face masks, bandanas and flashy jewellery.", "",
            "Chapter 3; Pirate -> Gielinorian Phrasebook.", "",
            "Arr -> Good Morning/Hello/I agree.",
            "Scurvy -> 1.Disease contracted when sailing, caused by lack of fresh fruit and vegetables. Eg, 'Cap'n, the gunners be a bunch of scurvy dogs.'",
            "2.Inferior/untrustworthy. Eg, 'Cap'n, the gunners be a bunch of scurvy dogs.'",
            "Cap'n -> Captain.",
            "Plunder -> Anything of value that can be traded with any honest Al Kharidian merchants for a reasonable sum of money.",
            "Landlubber -> Non-Pirate.",
            "Garr! -> I am going to attack you/Take this!/It is time for fisticuffs and no mistake.",
            "I say we keelhaul 'em! -> I propose we do unpleasant things to them until they are dead, very sorry or both.",
            "Aye aye! -> I am in emphatic or otherwise exuberant agreement with your statement.",
            "Say that again and I'll kill ye! -> I deny the truth of your statement.",
            "Ye/Yer/Ye'll/Ye've -> You/Your/You'll/You've",
            "Want a sip of 'rum'? -> I would like to poison you.",
            "Grog -> Alcohol, with the exception of 'rum'.",
            "'Rum' -> 1.Anything poisonous/Acidic or caustic substance.",
            "2. The concentrated, liquid form of all that is foul.",
            "Go see Ali -> Travel to Al Kharid to sell loot and purchase top-quality products.",
            "Broadside -> 1.To fire all cannons on one side of the ship at the same time.",
            "2.A pirate of great size.",
            "I'm not a pirate, I'm a privateer -> I am a pirate, and I'm getting paid for it.",
            "Parle -> I have become tired of life, kill me at your leisure.",
            "Widdershins -> A debilitating disease caused by eating mouldy biscuits for a month. Symptoms include weakness in the limbs, spinning vision, spontaneous combustion and implosion of the earlobes.",
            "Forbye -> A common greeting said (be)for(e) (good)bye. 'Forbye, Cap'n! Lovely day!'",
            "Hornswaggle -> To swaggle (or cover with soft cloth) the ship's horn (or compass) to keep it safe and dry during storms.",
            "Drivelswigger -> Small metal implement used for removing weevils from hard tack rations.",
            "Abaft -> Direct polar opposite of avast.",
            "Binnacled -> Condition relating to the consumption of excessive quantities of cheap alcohol, or small quantities of 'rum'. 'Sound the alarm Mr Bosun, pirates off the starboard bow!' 'Not so loud Cap'n, I be feelin' a little binnacled.'",
            "Duffle -> Somewhat like a seafaring goblin, only not.",
            "Athwartships -> A period spent apprenticed to a pirate, learning piracy, getting drunk, and culminating in the loss of a leg, eye or hand.",
            "Davy's Grip -> Popular drinking game involving mangoes, a hammer, and all the corkscrews that players can get their hands on.",
        )

        fun wrap(text: String, width: Int): List<String> {
            if (text.isEmpty()) return listOf("")
            val out = ArrayList<String>()
            var line = StringBuilder()
            for (word in text.split(' ')) {
                if (line.isNotEmpty() && line.length + 1 + word.length > width) { out.add(line.toString()); line = StringBuilder() }
                if (line.isNotEmpty()) line.append(' ')
                line.append(word)
            }
            if (line.isNotEmpty()) out.add(line.toString())
            return out
        }

        val BOOK_PAGES: Array<PageSet> by lazy {
            val lines = BOOK_TEXT.flatMap { wrap(it, WIDTH) }
            val pages = lines.chunked(LINES)
            pages.chunked(2).map { pair ->
                fun page(first: Int, ls: List<String>?) = Page(*(ls ?: emptyList()).mapIndexed { i, l -> BookLine(l, first + i) }.toTypedArray())
                PageSet(page(LEFT, pair[0]), page(RIGHT, pair.getOrNull(1)))
            }.toTypedArray()
        }

        private fun inBattle(player: Player) = CabinFeverBattle.current(player) != null
    }

    private fun open(player: Player, file: DialogueLabeller, node: Node) = DialogueLabeller.open(player, file, node as NPC)

    override fun defineListeners() {
        // ---- Bill Teach ----
        on(intArrayOf(BILL_INN, BILL_HARMLESS), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.rockingout.RockingOut.answer(player, node as core.game.node.entity.npc.NPC)) return@on true // academy: Rocking Out
            open(player, BillTeachInnDialogue(), node); true
        }
        on(intArrayOf(BILL_PORT_SHIP, BILL_HARMLESS_SHIP), IntType.NPC, "talk-to") { player, node -> open(player, BillTeachShipDialogue(), node); true }
        on(CabinFeverBattle.BILL, IntType.NPC, "talk-to") { player, node -> open(player, BillTeachBattleDialogue(), node); true }
        on(CabinFeverBattle.BILL, IntType.NPC, "return-home") { player, node -> open(player, BillReturnHomeDialogue(), node); true }

        // ---- the enemy crew: their battle cries aboard; elsewhere (the same ids walk Mos Le'Harmless) the default talk ----
        on(CabinFeverBattle.PIRATES, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (getAttribute<String?>(npc, CabinFeverBattle.ATTR_OWNER, null) != null) open(player, EnemyPirateDialogue(npc.id - 3188 + 8), npc)
            else if (!content.area.morytania.MosLeHarmlessTownsfolk.answer(player, npc)) content.stubs.DefaultTalk.talk(player, npc) // academy: x-areas, the island's pirate talk
            true
        }

        // ---- the island's traders want the book from players who never had the island without it ----
        on(MOS_TRADERS, IntType.NPC, "trade") { player, node ->
            val npc = node as NPC
            if (needsBook(player)) open(player, PirateWithoutBookDialogue(), npc)
            else if (!openNpcShop(player, npc.id)) content.stubs.DefaultTalk.noShop(player, npc)
            true
        }

        // ---- the lockers in the hold ----
        on(REPAIR_LOCKER, IntType.SCENERY, "open") { player, node -> animate(player, 536); replaceScenery(node as Scenery, REPAIR_LOCKER_OPEN, -1); true }
        on(REPAIR_LOCKER_OPEN, IntType.SCENERY, "close") { player, node -> animate(player, 535); replaceScenery(node as Scenery, REPAIR_LOCKER, -1); true }
        on(REPAIR_LOCKER_OPEN, IntType.SCENERY, "search") { player, _ -> openInterface(player, REPAIR_LOCKER_IFACE); true }
        on(GUN_LOCKER, IntType.SCENERY, "open") { player, node -> animate(player, 536); replaceScenery(node as Scenery, GUN_LOCKER_OPEN, -1); true }
        on(GUN_LOCKER_OPEN, IntType.SCENERY, "close") { player, node -> animate(player, 535); replaceScenery(node as Scenery, GUN_LOCKER, -1); true }
        on(GUN_LOCKER_OPEN, IntType.SCENERY, "search") { player, _ -> openInterface(player, GUN_LOCKER_IFACE); true }

        // ---- the hull ----
        on(intArrayOf(HULL_FILL, HULL_WATERPROOF), IntType.SCENERY, "fill", "waterproof") { player, node ->
            CabinFeverShip.holeAt(node.location)?.let { CabinFeverShip.repairHole(player, it) }
            true
        }
        onUseWith(IntType.SCENERY, I.PLANKS + I.SWAMP_PASTE + I.TACKS + I.HAMMER, *HOLE_WRAPPERS) { player, _, with ->
            CabinFeverShip.holeAt(with.location)?.let { CabinFeverShip.repairHole(player, it) }
            true
        }

        // ---- the enemy's keg and its fuse ----
        onUseWith(IntType.SCENERY, I.FUSE, ENEMY_KEG) { player, _, _ -> CabinFeverShip.fuseOnKeg(player); true }
        onUseWith(IntType.SCENERY, I.FLAMES + I.BULLSEYES, ENEMY_KEG) { player, _, _ -> CabinFeverShip.flameOnKeg(player); true }
        onUseWith(IntType.SCENERY, I.FLAMES + I.BULLSEYES, *FUSES) { player, used, _ ->
            if (CabinFeverShip.lightFuse(player, used.id)) CabinFeverBattle.burnFuse(player)
            true
        }
        on(ENEMY_KEG_SHOWN, IntType.SCENERY, "take-powder") { player, _ ->
            if (getVarbit(player, CabinFeverShip.VB_KEG) == 1) sendMessage(player, "There's nothing left of the barrel.")
            else takePowder(player)
            true
        }
        on(OWN_KEG, IntType.SCENERY, "take-powder") { player, _ -> takePowder(player); true }

        // ---- the rigging ----
        on(NET, IntType.SCENERY, "climb") { player, node -> CabinFeverBattle.climbNet(player, node.location); true }
        on(NET_DOWN, IntType.SCENERY, "climb-down") { player, node -> CabinFeverBattle.climbDownNet(player, node.location); true }
        onUseWith(IntType.SCENERY, I.ROPES, *SAILS) { player, used, _ ->
            if (inBattle(player)) CabinFeverBattle.swing(player, used.id) else sendMessage(player, "Nothing interesting happens.")
            true
        }

        // ---- plunder ----
        fun loot(stash: CabinFeverShip.Stash): (Player, Node) -> Boolean = { player, _ ->
            if (!inBattle(player)) sendMessage(player, "There's nothing of value in here.")
            else if (CabinFeverShip.loot(player, stash)) CabinFeverBattle.restockLater(player, stash)
            true
        }
        // academy: the enemy hold's chest (31,40) has no front the engine's walk reaches: stand on the open tile beside it nearest you
        setDest(IntType.SCENERY, CHEST + CRATE + BARREL, "plunder", "loot", "ransack") { player, node ->
            val at = node.location
            listOf(at.transform(1, 0, 0), at.transform(-1, 0, 0), at.transform(0, 1, 0), at.transform(0, -1, 0))
                .filter { !core.game.world.map.RegionManager.isClipped(it) }.minByOrNull { it.getDistance(player.location) } ?: at
        }
        on(CHEST, IntType.SCENERY, "plunder", handler = loot(CabinFeverShip.Stash.CHEST))
        on(CRATE, IntType.SCENERY, "loot", handler = loot(CabinFeverShip.Stash.CRATE))
        on(BARREL, IntType.SCENERY, "ransack", handler = loot(CabinFeverShip.Stash.BARREL))
        on(STORAGE, IntType.SCENERY, "store-plunder") { player, _ -> CabinFeverShip.storePlunder(player); true }
        on(STORAGE, IntType.SCENERY, "count-plunder") { player, _ -> CabinFeverShip.countPlunder(player); true }
        onUseWith(IntType.SCENERY, I.PLUNDER, STORAGE) { player, _, _ -> CabinFeverShip.storePlunder(player); true }

        // ---- the Adventurous's cannon ----
        on(CANNON_BROKEN, IntType.SCENERY, "repair") { player, _ -> CabinFeverShip.repairCannon(player); true }
        on(CANNON_LOADED, IntType.SCENERY, "inspect") { player, _ -> CabinFeverShip.inspect(player); true }
        on(CANNON_LOADED, IntType.SCENERY, "empty-out") { player, _ -> CabinFeverShip.emptyOut(player); true }
        on(CANNON_READY, IntType.SCENERY, "fire!") { player, _ -> CabinFeverBattle.fire(player); true }
        onUseWith(IntType.SCENERY, I.BARREL, CANNON) { player, _, _ -> CabinFeverShip.repairCannon(player); true }
        onUseWith(IntType.SCENERY, I.GUNPOWDER, CANNON) { player, _, _ -> CabinFeverShip.loadPowder(player); true }
        onUseWith(IntType.SCENERY, I.RAMROD, CANNON) { player, _, _ -> CabinFeverShip.ramrod(player); true }
        onUseWith(IntType.SCENERY, I.CANISTERS + I.BALLS + I.STEEL_CANNONBALL, CANNON) { player, used, _ -> CabinFeverShip.loadAmmo(player, used.id); true }
        onUseWith(IntType.SCENERY, I.FUSE, CANNON) { player, _, _ -> CabinFeverShip.fuseCannon(player); true }
        onUseWith(IntType.SCENERY, I.FLAMES + I.BULLSEYES, CANNON) { player, _, _ ->
            if (getVarbit(player, CabinFeverShip.VB_CANNON) == CabinFeverShip.CANNON_READY) CabinFeverBattle.fire(player)
            else sendMessage(player, "The cannon has no fuse to light.")
            true
        }

        // ---- the book ----
        on(I.BOOK, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ -> BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "Book o' piracy", BOOK_PAGES); true }
            true
        }
    }

    private fun takePowder(player: Player) {
        val s = CabinFever.stage(player)
        when {
            s < CabinFever.SHOOT_CREW || s >= CabinFever.COMPLETE -> sendMessage(player, "You don't need any gunpowder right now.")
            amountInInventory(player, I.GUNPOWDER) >= 5 -> sendMessage(player, "You already have enough gunpowder.")
            freeSlots(player) < 1 -> sendMessage(player, "You don't have enough inventory space.")
            else -> { animate(player, CabinFeverShip.ANIM_GRAB); addItem(player, I.GUNPOWDER); sendMessage(player, "You take some gunpowder") }
        }
    }

    override fun defineInterfaceListeners() {
        on(GUN_LOCKER_IFACE) { player, _, _, buttonID, _, _ ->
            if (buttonID == 13) closeInterface(player) else CabinFeverShip.gunLocker(player, buttonID)
            true
        }
        on(REPAIR_LOCKER_IFACE) { player, _, _, buttonID, _, _ ->
            if (buttonID == 13) closeInterface(player) else CabinFeverShip.repairLocker(player, buttonID)
            true
        }
    }
}
