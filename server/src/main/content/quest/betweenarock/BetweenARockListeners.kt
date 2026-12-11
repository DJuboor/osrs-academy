package content.quest.betweenarock

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.betweenarock.BetweenARock.Companion.AMMO_MOULD
import content.quest.betweenarock.BetweenARock.Companion.ATTR_PAGES
import content.quest.betweenarock.BetweenARock.Companion.BASE_SCHEMATICS
import content.quest.betweenarock.BetweenARock.Companion.BOOK
import content.quest.betweenarock.BetweenARock.Companion.COMPLETE
import content.quest.betweenarock.BetweenARock.Companion.DEFEATED
import content.quest.betweenarock.BetweenARock.Companion.DWARVEN_LORE
import content.quest.betweenarock.BetweenARock.Companion.DWARVEN_STOUT
import content.quest.betweenarock.BetweenARock.Companion.GOLD
import content.quest.betweenarock.BetweenARock.Companion.GOLD_BAR
import content.quest.betweenarock.BetweenARock.Companion.GOLD_CANNONBALL
import content.quest.betweenarock.BetweenARock.Companion.GOLD_HELMET
import content.quest.betweenarock.BetweenARock.Companion.GOLD_ORE
import content.quest.betweenarock.BetweenARock.Companion.HAMMER
import content.quest.betweenarock.BetweenARock.Companion.INSIDE
import content.quest.betweenarock.BetweenARock.Companion.ORE_FOR_WEAK
import content.quest.betweenarock.BetweenARock.Companion.ORE_TO_FIGHT
import content.quest.betweenarock.BetweenARock.Companion.PAGES
import content.quest.betweenarock.BetweenARock.Companion.PAGES_THREE
import content.quest.betweenarock.BetweenARock.Companion.PAGES_TWO
import content.quest.betweenarock.BetweenARock.Companion.PAGE_1
import content.quest.betweenarock.BetweenARock.Companion.RETURN
import content.quest.betweenarock.BetweenARock.Companion.ROLAD
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATICS
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATIC_ASSEMBLED
import content.quest.betweenarock.BetweenARock.Companion.SCHEMATIC_PARTS
import content.quest.betweenarock.BetweenARock.Companion.VB_FIRED_GOLD
import content.quest.betweenarock.BetweenARock.Companion.VB_GOLD_IDEA
import content.quest.betweenarock.BetweenARock.Companion.VB_INSIDE_VISITED
import content.quest.betweenarock.BetweenARock.Companion.VB_SCHEMATICS_SOLVED
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.event.ResourceProducedEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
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
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * Between a Rock...'s people, objects and items: the three pages in the Dwarven Mine, the book, the gold cannon ball,
 * the gold helmet, the schematics puzzle, the cannon, the inside of the rock and the avatar, and the ore boatman.
 * The lines are in [BetweenARockDialogues.kt].
 */
class BetweenARockListeners : InteractionListener, InterfaceListener, LoginListener, StartupListener {

    companion object {
        val DONDAKAN = intArrayOf(1837, 1838)
        const val ENGINEER = 1840
        const val ROLAD_NPC = 1841
        const val KHORVAK = 1842
        /** The ore boatman is NPC 1845, shown as 1846 once the quest's varbit reads complete. */
        val ORE_BOATMAN = intArrayOf(1845, 1846)
        val BROTHERS = intArrayOf(1847, 1848, 1849)
        const val BEING = 1859
        /** Avatars: Strength 1850, Ranging 1853, Magic 1856; each +1 is level 125 and +2 level 75. */
        val AVATARS = intArrayOf(1850, 1851, 1852, 1853, 1854, 1855, 1856, 1857, 1858)
        const val SCORPION = 107
        const val MINE_CART = 6045
        const val CANNON = 5975
        /** The cannonball that bounces off the rock (5963, hidden by varbit 313) and the gold one that does not (5965). */
        const val GOLD_BALL_OBJECT = 5965
        val OUTER_FLAMES = intArrayOf(5977, 5978)
        val INNER_FLAMES = intArrayOf(5979, 5980)
        const val IFACE_CANNON = 112
        const val IFACE_SCHEMATICS = 113
        const val IFACE_CONTROL = 114
        val ANVILS = intArrayOf(2782, 2783, 4306, 6150, 22725, 26817, 37622)
        /** Ores and bars Dondakan has already tried. */
        val TRIED = intArrayOf(436, 438, 440, 442, 447, 449, 451, 453, 2349, 2351, 2353, 2355, 2359, 2361, 2363)

        val BALL_TILE: Location = Location.create(2822, 10167, 0)
        /** Beside Dondakan, where the rock lets go of you. */
        val OUTSIDE: Location = Location.create(2825, 10167, 0)
        /** West of the centre of the rock, outside the first wall of flame. */
        val LANDING: Location = Location.create(2344, 4958, 0)
        val CENTRE: Location = Location.create(2367, 4959, 0)
        val ROCK = ZoneBorders(2304, 4928, 2431, 4991)
        val DWARVEN_MINE = ZoneBorders(2960, 9696, 3062, 9854)

        const val ATTR_AVATAR = "rock:avatar"
        const val ATTR_OWNER = "rock:owner"
        const val ATTR_TIMER = "rock:timer"
        const val HELMET_TICKS = 800
        val HELMET_LINES = mapOf(
            100 to "The helmet seems to become even heavier",
            250 to "You feel a headache coming on... oh wait, it's just your helmet.",
            400 to "You feel like you're being pushed into the ground by the weight of the golden helmet.",
            500 to "You stumble and nearly fall. You can only keep this helmet on for a few more minutes!",
            600 to "You fight the urge to take off your helmet. It's getting harder and harder to resist!",
            700 to "You don't think you can keep on this helmet for more than a minute. Whatever you want to accomplish here, do it fast!",
            750 to "Must... not... take... off... helmet!",
            775 to "The weight of the helmet is becoming unbearable. You can't keep it on for more than a few seconds now!"
        )
        val BEING_WARNINGS = arrayOf("Stop what you're doing or taste my wrath!", "Do not touch what is not yours!",
            "I would not do that again if I were you!", "You are bringing doom down on yourself!")
        val AVATAR_TAUNTS = arrayOf("Your puny efforts cannot harm me!", "Give up and resign yourself to your death!")

        fun inRock(player: Player) = ROCK.insideBorder(player.location)

        /** Hands an item over, or drops it at the player's feet with the transcript's line when the pack is full. */
        fun give(player: Player, item: Int, fullLine: String) {
            if (freeSlots(player) == 0) sendMessage(player, fullLine)
            addItemOrDrop(player, item)
        }

        fun clearPages(player: Player) {
            for (id in BetweenARock.PAGE_ITEMS) {
                val held = player.inventory.getAmount(id)
                if (held > 0) player.inventory.remove(Item(id, held))
            }
        }

        /** A lost page turns up: page 1 under a scorpion, page 2 in a mine cart, page 3 behind a mined rock. */
        fun findPage(player: Player, page: Int, line: String) {
            if (BetweenARock.stage(player) != PAGES) return
            var found = getAttribute(player, ATTR_PAGES, 0)
            if (BetweenARock.PAGE_ITEMS.none { hasAnItem(player, it).exists() }) found = 0
            val bit = 1 shl (page - 1)
            if (found and bit != 0) return
            found = found or bit
            setAttribute(player, ATTR_PAGES, found)
            val full = freeSlots(player) == 0 && BetweenARock.PAGE_ITEMS.none { inInventory(player, it) }
            clearPages(player)
            val item = when (Integer.bitCount(found)) { 1 -> PAGE_1 + page - 1; 2 -> PAGES_TWO; else -> PAGES_THREE }
            addItemOrDrop(player, item)
            sendItemDialogue(player, PAGE_1 + page - 1, line + if (full) " Unfortunately, you can't carry it and are forced to drop it on the ground." else "")
            if (found == 7) sendMessage(player, "You've found all three of Rolad's missing pages. Return them to him so he can put them back in his book.")
        }

        // ---- the gold cannon ball and the gold helmet ----

        /** A gold bar on a furnace (JewelleryCraftPlugin's pair): with a mould, once Dondakan has asked for the ball. */
        @JvmStatic
        fun goldOnFurnace(player: Player): Boolean {
            if (BetweenARock.stage(player) != GOLD || getVarbit(player, VB_GOLD_IDEA) == 0) return false
            if (!inInventory(player, AMMO_MOULD) || hasAnItem(player, GOLD_CANNONBALL).exists()) return false
            openDialogue(player, CannonballDialogue(), NPC(DONDAKAN[0]))
            return true
        }

        fun castCannonball(player: Player) {
            if (!removeItem(player, GOLD_BAR)) return
            lock(player, 4)
            animate(player, 3243)
            sendMessage(player, "You heat the gold bar")
            sendMessage(player, "...You heat the gold bar to a liquid state...")
            sendMessage(player, "...You pour it into your cannonball mould...")
            sendMessage(player, "...You then leave it to cool for a short while.")
            GameWorld.Pulser.submit(object : Pulse(3, player) {
                override fun pulse(): Boolean {
                    addItemOrDrop(player, GOLD_CANNONBALL)
                    sendMessage(player, "You make one beautiful golden cannonball.")
                    return true
                }
            })
        }

        /**
         * A gold bar on an anvil, called by Legends' Quest's listener, which owns the pair: the helmet once Dondakan has
         * asked for it, and a choice when the golden bowl can be made too.
         */
        @JvmStatic
        fun goldOnAnvil(player: Player, bowl: Boolean, forgeBowl: Runnable): Boolean {
            if (BetweenARock.stage(player) < SCHEMATICS) return false
            if (hasAnItem(player, GOLD_HELMET).exists()) {
                if (bowl) return false
                sendPlayerDialogue(player, "I think I'd better use this in a furnace.")
                return true
            }
            openDialogue(player, HelmetDialogue(bowl, forgeBowl), NPC(DONDAKAN[0]))
            return true
        }

        fun forgeHelmet(player: Player) {
            when {
                getDynLevel(player, Skills.SMITHING) < 50 -> sendDialogue(player, "You need a Smithing level of at least 50 to make a golden helmet.")
                !inInventory(player, HAMMER) -> sendDialogue(player, "You need a hammer to work the metal with.")
                amountInInventory(player, GOLD_BAR) < 3 -> sendDialogue(player, "You need three gold bars to make a golden helmet.")
                removeItem(player, Item(GOLD_BAR, 3)) -> {
                    animate(player, 898)
                    addItemOrDrop(player, GOLD_HELMET)
                    rewardXP(player, Skills.SMITHING, 30.0)
                    sendMessage(player, "You hammer the gold bars into a golden helmet.")
                }
            }
        }

        // ---- the cannon ----

        /** Dondakan fires the gold cannon ball: it goes through the rock, and the bouncing ball is seen no more. */
        fun fireGoldBall(player: Player) {
            closeDialogue(player)
            if (BetweenARock.stage(player) != GOLD || !removeItem(player, GOLD_CANNONBALL)) return
            lock(player, 8)
            val dondakan = findLocalNPC(player, DONDAKAN[0])
            submitWorldPulse(object : Pulse(1) {
                var counter = 0
                override fun pulse(): Boolean {
                    when (counter++) {
                        0 -> {
                            getScenery(Location.create(2821, 10165, 0))?.let { dondakan?.faceLocation(it.location); player.faceLocation(it.location) }
                            sendMessage(player, "Dondakan loads the golden cannonball into the cannon.")
                        }
                        2 -> {
                            getScenery(BALL_TILE)?.let { replaceScenery(it, GOLD_BALL_OBJECT, 4) }
                            player.faceLocation(BALL_TILE.transform(0, 6, 0))
                        }
                        6 -> {
                            setVarbit(player, VB_FIRED_GOLD, 1, true)
                            BetweenARock.setStage(player, BetweenARock.AFTER_SHOT)
                            unlock(player)
                            if (dondakan != null) DialogueLabeller.open(player, DondakanDialogue("seen"), dondakan)
                            return true
                        }
                    }
                    return false
                }
            })
        }

        /** The cannon's own screen (interface 112): the player sits in the barrel, Dondakan fires, and the rock takes them. */
        fun fireIntoRock(player: Player) {
            closeDialogue(player)
            if (BetweenARock.stage(player) < INSIDE) return
            if (!inEquipment(player, GOLD_HELMET)) {
                sendNPCDialogue(player, DONDAKAN[0], "You need to wear that golden helmet... unless you want to crack open your skull on the rock.", ChatAnim.OLD_NORMAL)
                return
            }
            val first = getVarbit(player, VB_INSIDE_VISITED) == 0
            val lines = if (first) listOf(
                "Dondakan: Right, sitting comfortably?", "${player.username}: Er, not really, no...",
                "Dondakan: Excellent, excellent, I'll get the cannon ready to fire then!", "${player.username}: I'm starting to get second thoughts about this!",
                "Dondakan: Just think of all that gold!", "${player.username}: I'm thinking of that demon...",
                "Dondakan: Don't worry, it'll all be over in a moment!", "${player.username}: That's what I'm afraid of."
            ) else listOf("Dondakan: Okay, here we go, hold on to your helmet!")
            val perLine = 4
            val fireAt = lines.size * perLine
            lock(player, fireAt + 8)
            openInterface(player, IFACE_CANNON)
            sendPlayerOnInterface(player, IFACE_CANNON, 3)
            setComponentVisibility(player, IFACE_CANNON, 9, true)
            submitWorldPulse(object : Pulse(1) {
                var counter = 0
                override fun pulse(): Boolean {
                    if (!player.isActive) return true
                    val tick = counter++
                    when {
                        tick < fireAt && tick % perLine == 0 -> setInterfaceText(player, lines[tick / perLine], IFACE_CANNON, 7)
                        tick == fireAt -> {
                            setInterfaceText(player, "", IFACE_CANNON, 7)
                            setComponentVisibility(player, IFACE_CANNON, 6, false)
                            animateInterface(player, IFACE_CANNON, 8, 1855)
                        }
                        tick == fireAt + 2 -> {
                            closeInterface(player)
                            openInterface(player, Components.FADE_TO_BLACK_120)
                        }
                        tick == fireAt + 4 -> teleport(player, landing())
                        tick == fireAt + 5 -> {
                            closeInterface(player)
                            openInterface(player, Components.FADE_FROM_BLACK_170)
                        }
                        tick >= fireAt + 7 -> {
                            closeInterface(player)
                            unlock(player)
                            arrive(player, first)
                            return true
                        }
                    }
                    return false
                }
            })
        }

        /** The nearest tile to [LANDING] that can be stood on. */
        fun landing(): Location {
            for (r in 0..6) for (dx in -r..r) for (dy in -r..r) {
                val l = LANDING.transform(dx, dy, 0)
                if (RegionManager.isTeleportPermitted(l) && !RegionManager.isClipped(l)) return l
            }
            return LANDING
        }

        private fun arrive(player: Player, first: Boolean) {
            setVarbit(player, VB_INSIDE_VISITED, 1, true)
            player.musicPlayer.unlock(373)
            if (BetweenARock.stage(player) != INSIDE) return
            startHelmetTimer(player)
            if (first) openDialogue(player, ArrivalDialogue(), NPC(BEING))
            else sendDialogue(player, "Your helmet starts to feel heavier and heavier! While you have the feeling it somehow keeps you in the rock, you think you can only keep it on for about eight more minutes.")
        }

        /** During the quest the helmet can be borne for 800 ticks, and the ground between the flames burns. */
        private fun startHelmetTimer(player: Player) {
            val token = GameWorld.ticks
            setAttribute(player, ATTR_TIMER, token)
            GameWorld.Pulser.submit(object : Pulse(1) {
                var ticks = 0
                override fun pulse(): Boolean {
                    if (!player.isActive || !inRock(player) || getAttribute(player, ATTR_TIMER, -1) != token) return true
                    ticks++
                    HELMET_LINES[ticks]?.let { sendMessage(player, it) }
                    if (ticks % 5 == 0 && avatarOf(player) == null && player.location.withinDistance(CENTRE, 11) && !player.location.withinDistance(CENTRE, 3)) {
                        impact(player, RandomFunction.random(1, 3))
                        if (ticks % 25 == 0) sendMessage(player, "The heat of the flames burns you!")
                    }
                    if (ticks >= HELMET_TICKS) {
                        sendMessage(player, "Just as you feel your neck is about to snap, you take off your helmet.")
                        if (freeSlots(player) > 0 && player.equipment.remove(Item(GOLD_HELMET))) player.inventory.add(Item(GOLD_HELMET))
                        leaveRock(player)
                        return true
                    }
                    return false
                }
            })
        }

        /** Out of the rock, beside Dondakan. What the rock keeps is settled by [RockZone] as the player leaves it. */
        fun leaveRock(player: Player) {
            if (!inRock(player)) return
            sendMessage(player, "The world turns black and you feel as if you're being sucked out of the rock.")
            teleport(player, OUTSIDE)
        }

        // ---- the avatar ----

        fun avatarOf(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_AVATAR, null)?.takeIf { it.isActive }

        /** 0 Strength, 1 Ranging, 2 Magic: the Being answers a warrior with magic, a ranger with might and a mage with arrows. */
        fun avatarStyle(player: Player): Int {
            val melee = maxOf(getStatLevel(player, Skills.ATTACK), getStatLevel(player, Skills.STRENGTH))
            val ranged = getStatLevel(player, Skills.RANGE)
            val magic = getStatLevel(player, Skills.MAGIC)
            return if (ranged > melee && ranged >= magic) 0 else if (magic > melee) 1 else 2
        }

        fun summonAvatar(player: Player) {
            if (BetweenARock.stage(player) != INSIDE || avatarOf(player) != null) return
            val weak = amountInInventory(player, GOLD_ORE) >= ORE_FOR_WEAK
            val avatar = NPC.create(1850 + avatarStyle(player) * 3 + if (weak) 2 else 1, player.location)
            avatar.isRespawn = false
            avatar.isWalks = true
            setAttribute(avatar, ATTR_OWNER, player.name)
            setAttribute(player, ATTR_AVATAR, avatar)
            avatar.init()
            animate(avatar, 1838)
            registerHintIcon(player, avatar)
            queueScript(player, 3, core.game.interaction.QueueStrength.SOFT) { _ ->
                if (avatar.isActive) avatar.attack(player)
                return@queueScript stopExecuting(player)
            }
        }

        fun avatarFell(player: Player) {
            clearHintIcon(player)
            removeAttribute(player, ATTR_AVATAR)
            if (BetweenARock.stage(player) != INSIDE) return
            BetweenARock.setStage(player, DEFEATED)
            sendMessage(player, "The avatar collapses into itself, and the whole rock shakes around you.")
            leaveRock(player)
        }

        // ---- the ore boatman ----

        /** His share of the gold: a fifth rounded up, a tenth for the ring of charos (a). */
        fun oreFee(ore: Int, charmed: Boolean): Int = if (ore <= 0) 0 else Math.ceil(ore * (if (charmed) 0.1 else 0.2)).toInt()

        fun deliverGold(player: Player, charmed: Boolean) {
            val ore = amountInInventory(player, GOLD_ORE)
            val fee = oreFee(ore, charmed && BetweenARock.charos(player))
            if (ore - fee <= 0 || !player.bank.hasSpaceFor(Item(GOLD_ORE, ore - fee))) return
            if (!player.inventory.remove(Item(GOLD_ORE, ore))) return
            player.bank.add(Item(GOLD_ORE, ore - fee))
        }

        /** The ore boatman's two options, also reached from The Giant Dwarf's listener, which owns NPC 1846. */
        @JvmStatic
        fun oreBoatman(player: Player, node: Node, deliver: Boolean): Boolean {
            DialogueLabeller.open(player, OreBoatmanDialogue(deliver), node as NPC)
            return true
        }

        // ---- the book ----

        const val LORE_TITLE = "The Arzinian Being of Bordanzan"
        private const val LORE = "...in such a way that the miners could no longer safely go down into the mines that were so important to them. " +
            "Thus the Elders, in their great wisdom, decided to harness the great power of the yellow stones and drive the spirit out of the area. " +
            "They knew that without the power of the stones, they would face a foe too powerful to beat. " +
            "So for three days and three nights the Arzinian was chased through the twisty passages, always eluding its hunters, until finally it was cornered inside a small tunnel. " +
            "On either side the brethren approached, their hands sparkling with yellow light, so attempting to banish the spirit back to Bordanzan from whence it came. " +
            "But lo! The roof did shake and the walls did crumble and the tunnel did collapse. " +
            "And all who were standing outside rushed inward to aid their fallen brothers, their yellow stones in hand. " +
            "Their combined power proved too much for the Arzinian Being and so it collapsed into itself as the tunnel had collapsed onto its hunters. " +
            "But instead of being driven out, the monstrous creature trapped into its Bordanzian essense, so that all stone and debris coalesced into a single rock. " +
            "Thus, trapped but not banished to the nightmare of the Bordanzan, set inside a rock filled with the yellow power stones, the Arzinian..."

        /** The book's text in the 11-line book's pages: 26 characters a line, left page lines 55 to 65, right 66 to 76. */
        val LORE_PAGES: Array<PageSet> by lazy {
            val lines = ArrayList<String>()
            var current = ""
            for (word in LORE.split(" ")) {
                if (current.isNotEmpty() && current.length + 1 + word.length > 26) { lines.add(current); current = word }
                else current = if (current.isEmpty()) word else "$current $word"
            }
            if (current.isNotEmpty()) lines.add(current)
            lines.chunked(22).map { set ->
                val left = Page(*set.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray())
                val right = Page(*set.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray())
                PageSet(left, right)
            }.toTypedArray()
        }

        fun readLore(player: Player) {
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { reader, page, _ ->
                BookInterface.pageSetup(reader, BookInterface.FANCY_BOOK_3_49, LORE_TITLE, LORE_PAGES)
                if (BookInterface.isLastPage(page, LORE_PAGES.size)) finishedLore(reader)
                true
            }
        }

        private fun finishedLore(player: Player) {
            when {
                BetweenARock.stage(player) == BOOK -> {
                    BetweenARock.setStage(player, RETURN)
                    sendItemDialogue(player, DWARVEN_LORE, "That certainly was an interesting read! You now have enough info for Dondakan. You should go back to him.")
                }
                BetweenARock.stage(player) == SCHEMATICS && !BetweenARock.solved(player) && !hasAnItem(player, BASE_SCHEMATICS).exists() ->
                    openDialogue(player, TearPageDialogue(), NPC(ROLAD_NPC))
            }
        }

        fun tearPage(player: Player) {
            if (!removeItem(player, DWARVEN_LORE)) return
            closeInterface(player)
            addItemOrDrop(player, BASE_SCHEMATICS)
            sendItemDialogue(player, BASE_SCHEMATICS, "You tear out the page and find what appears to be one of the schematics you've been looking for! You throw away the ruined book and tuck the schematic safely away.")
        }
    }

    override fun startup() {
        ZoneBuilder.configure(RockZone)
    }

    override fun login(player: Player) {
        player.hook(Event.NPCKilled, PageKillHook)
        player.hook(Event.ResourceProduced, MiningHook)
        if (inRock(player)) player.properties.teleportLocation = OUTSIDE
    }

    override fun defineListeners() {
        on(DONDAKAN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, DondakanDialogue(), node as NPC); return@on true }
        on(ENGINEER, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, EngineerDialogue(), node as NPC); return@on true }
        on(KHORVAK, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.forgettabletale.ForgettableTaleKhorvak.answer(player, node as NPC)) return@on true // Forgettable Tale's seed
            DialogueLabeller.open(player, KhorvakDialogue(), node as NPC); return@on true
        }
        on(BROTHERS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BrothersDialogue(), node as NPC); return@on true }
        on(ROLAD_NPC, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.catapultconstruction.CatapultConstructionDialogues.answerRolad(player, node as NPC)) return@on true // academy: Catapult Construction's metal parts
            // before the engineer has named him, Rolad keeps the lines he always had (RoladDialogue)
            if (BetweenARock.stage(player) >= ROLAD) DialogueLabeller.open(player, RoladQuestDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(ORE_BOATMAN[0], IntType.NPC, "talk-to") { player, node -> oreBoatman(player, node, false) }
        on(ORE_BOATMAN[0], IntType.NPC, "deliver-gold") { player, node -> oreBoatman(player, node, true) }

        onUseWith(IntType.NPC, intArrayOf(GOLD_BAR, GOLD_ORE), *DONDAKAN) { player, _, with ->
            val label = when {
                BetweenARock.stage(player) != GOLD -> null
                getVarbit(player, VB_GOLD_IDEA) == 0 -> "gold-idea"
                else -> "gold-again"
            }
            if (label == null) sendNPCDialogue(player, with.id, "What am I supposed to do with that?", ChatAnim.OLD_NORMAL)
            else DialogueLabeller.open(player, DondakanDialogue(label), with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, GOLD_CANNONBALL, *DONDAKAN) { player, _, with ->
            if (BetweenARock.stage(player) == GOLD) DialogueLabeller.open(player, DondakanDialogue("ball"), with as NPC)
            else sendNPCDialogue(player, with.id, "What am I supposed to do with that?", ChatAnim.OLD_NORMAL)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, TRIED, *DONDAKAN) { player, _, with ->
            sendNPCDialogue(player, with.id, "Tried that, didn't work.", ChatAnim.OLD_NORMAL)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, DWARVEN_STOUT, KHORVAK) { player, _, with ->
            if (content.quest.forgettabletale.ForgettableTaleKhorvak.answer(player, with as NPC, true)) return@onUseWith true
            DialogueLabeller.open(player, KhorvakDialogue(true), with as NPC)
            return@onUseWith true
        }
        on(CANNON, IntType.SCENERY, "fire") { player, _ ->
            sendPlayerDialogue(player, "I'd better leave his expensive dwarven cannon alone.")
            return@on true
        }

        // The Dwarven Mine's pages
        on(MINE_CART, IntType.SCENERY, "search") { player, _ ->
            val wants = BetweenARock.stage(player) == PAGES && (getAttribute(player, ATTR_PAGES, 0) and 2 == 0 || BetweenARock.PAGE_ITEMS.none { hasAnItem(player, it).exists() })
            if (wants && RandomFunction.random(3) == 0) findPage(player, 2, "At the bottom of the cart you find a missing page of Rolad's book!")
            else sendMessage(player, "You search the mine cart but find nothing of interest.")
            return@on true
        }

        // The book and the schematics
        on(DWARVEN_LORE, IntType.ITEM, "read") { player, _ -> readLore(player); return@on true }
        on(SCHEMATIC_PARTS, IntType.ITEM, "assemble") { player, _ ->
            if (SCHEMATIC_PARTS.all { inInventory(player, it) }) SchematicPuzzle.open(player)
            else sendDialogue(player, "You don't have all the parts of the schematics yet: these make no sense on their own.")
            return@on true
        }

        // Inside the rock
        on(OUTER_FLAMES, IntType.SCENERY, "jump-through") { player, node ->
            val f = node.location
            val dx = Integer.signum(f.x - player.location.x)
            val dy = Integer.signum(f.y - player.location.y)
            val dest = listOf(f.transform(dx, dy, 0), f.transform(dx * 2, dy * 2, 0)).firstOrNull { (dx != 0 || dy != 0) && RegionManager.isTeleportPermitted(it) && !RegionManager.isClipped(it) }
            if (dest == null) { sendMessage(player, "You can't jump through the flames from here."); return@on true }
            forceMove(player, player.location, dest, 0, 60, null, 741) {
                impact(player, RandomFunction.random(1, 4))
                sendMessage(player, "You leap through the wall of flame, and it burns you as you pass.")
            }
            return@on true
        }
        on(INNER_FLAMES, IntType.SCENERY, "jump-through") { player, _ ->
            sendMessage(player, "These flames burn far too fiercely to jump through.")
            return@on true
        }
        on(INNER_FLAMES, IntType.SCENERY, "talk-to") { player, _ ->
            openDialogue(player, FlameDialogue(), NPC(BEING))
            return@on true
        }
        onUnequip(GOLD_HELMET) { player, _ ->
            leaveRock(player)
            return@onUnequip true
        }
    }

    override fun defineInterfaceListeners() {
        on(IFACE_CONTROL) { player, _, _, buttonID, _, _ -> SchematicPuzzle.click(player, buttonID); return@on true }
        onClose(IFACE_SCHEMATICS) { player, _ -> player.interfaceManager.closeSingleTab(); return@onClose true }
    }

    /** A scorpion in the Dwarven Mine had page 1. */
    object PageKillHook : EventHook<NPCKillEvent> {
        override fun process(entity: Entity, event: NPCKillEvent) {
            val player = entity as? Player ?: return
            if (event.npc.id != SCORPION || !DWARVEN_MINE.insideBorder(event.npc.location) || BetweenARock.stage(player) != PAGES) return
            if (RandomFunction.random(2) == 0) findPage(player, 1, "You turn over the corpse of the scorpion and find a missing page of Rolad's book!")
        }
    }

    /** Page 3 lies behind a rock in the Dwarven Mine; inside Dondakan's rock the Being resents every piece of gold taken. */
    object MiningHook : EventHook<ResourceProducedEvent> {
        override fun process(entity: Entity, event: ResourceProducedEvent) {
            val player = entity as? Player ?: return
            if (event.source !is core.game.node.scenery.Scenery) return
            if (BetweenARock.stage(player) == PAGES && DWARVEN_MINE.insideBorder(player.location)) {
                if (RandomFunction.random(4) == 0) findPage(player, 3, "You see something lying just behind the rock you just mined... it's a missing page of Rolad's book!")
            } else if (event.itemId == GOLD_ORE && BetweenARock.stage(player) == INSIDE && inRock(player) && RandomFunction.random(6) == 0) {
                sendMessage(player, "<col=7f0000>Arzinian Being of Bordanzan: ${BEING_WARNINGS[RandomFunction.random(BEING_WARNINGS.size)]}</col>")
            }
        }
    }

    /**
     * The inside of the rock. A death here is a safe one: the rock puts you out beside Dondakan with everything but
     * its gold. Leaving by any road ends the avatar, and until the avatar is beaten the rock keeps its gold ore.
     */
    object RockZone : MapZone("arzinian mine", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun configure() {
            register(ROCK)
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            player.properties.teleportLocation = OUTSIDE
            sendMessage(player, "The world turns black and you feel as if you're being sucked out of the rock.")
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            avatarOf(player)?.clear()
            clearHintIcon(player)
            removeAttribute(player, ATTR_AVATAR)
            removeAttribute(player, ATTR_TIMER)
            if (logout) player.location = OUTSIDE
            val stage = BetweenARock.stage(player)
            val ore = player.inventory.getAmount(GOLD_ORE)
            if (stage in 1 until DEFEATED && ore > 0 && player.inventory.remove(Item(GOLD_ORE, ore)) && !logout) {
                sendDialogue(player, "You suddenly notice all the gold in your inventory has disappeared! It must have been absorbed into the rock!")
            }
            return true
        }
    }
}

/** The avatar belongs to the one who woke it, cannot be harmed without the rock's gold, and ends the quest's fight when it falls. */
class AvatarBehavior : NPCBehavior(*BetweenARockListeners.AVATARS) {
    private val ranged = MultiSwingHandler(true, SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(1841, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, 16, 40, 30, 50, 50, 14, 255)))
    private val magic = MultiSwingHandler(true, SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(1844, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, 130, 40, 30, 50, 50, 14, 255)))

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, BetweenARockListeners.ATTR_OWNER, ""))

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        if (player == null || !player.isActive || !BetweenARockListeners.inRock(player)) self.clear()
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = attacker as? Player ?: return false
        if (player != owner(self)) { if (shouldSendMessage) sendMessage(player, "This avatar has not come for you."); return false }
        if (amountInInventory(player, BetweenARock.GOLD_ORE) < ORE_TO_FIGHT) {
            if (shouldSendMessage) sendChat(self, BetweenARockListeners.AVATAR_TAUNTS[RandomFunction.random(BetweenARockListeners.AVATAR_TAUNTS.size)])
            return false
        }
        return true
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = when (self.id) {
        1853, 1854, 1855 -> ranged
        1856, 1857, 1858 -> magic
        else -> original
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        BetweenARockListeners.avatarFell(player)
    }
}

/**
 * The schematics screen (interface 113, with its controls on 114 in place of the inventory): three drawings lie over
 * the base, each to be turned and slid until it fits. A piece is a layer (2 to 4) holding a model (12 to 14) whose
 * four animations are its four turns, with an outline (layer 6 to 8, model 15 to 17) shown while it is selected.
 * The cache draws every piece where it belongs, so a piece is solved at no offset and its first turn.
 */
object SchematicPuzzle {
    const val STEP = 5
    private const val ATTR = "rock:puzzle"
    /** What to press next, for the quest guide ({attr:rock:puzzle-next}) and whoever follows it. */
    const val ATTR_NEXT = "/save:rock:puzzle-next"
    private val START = intArrayOf(-40, 25, 1, 35, -20, 3, 20, 30, 2)   // x, y and turn of each piece when first laid out
    private val SELECT = intArrayOf(24, 25, 26)
    private val SHOW = intArrayOf(27, 28, 29)
    const val ROTATE = 30
    const val UP = 31
    const val RIGHT = 32
    const val LEFT = 33
    const val DOWN = 34

    class State(val at: IntArray = START.clone(), val selected: BooleanArray = BooleanArray(3), val shown: BooleanArray = BooleanArray(3) { true })

    fun state(player: Player): State {
        var s = getAttribute<State?>(player, ATTR, null)
        if (s == null) { s = State(); setAttribute(player, ATTR, s) }
        return s
    }

    fun open(player: Player) {
        if (BetweenARock.solved(player)) { sendMessage(player, "You have already made sense of the schematics."); return }
        openInterface(player, BetweenARockListeners.IFACE_SCHEMATICS)
        openSingleTab(player, BetweenARockListeners.IFACE_CONTROL)
        draw(player)
    }

    fun solved(s: State) = s.at.all { it == 0 }

    /** The next press that brings the first unsolved piece home, as the OSRS quest helper works it out. */
    fun next(s: State): String {
        val piece = (0..2).firstOrNull { s.at[it * 3] != 0 || s.at[it * 3 + 1] != 0 || s.at[it * 3 + 2] != 0 } ?: return "done"
        for (other in 0..2) if (other != piece && s.selected[other]) return "untick Select for Schematic ${other + 1} (button ${SELECT[other]})"
        if (!s.selected[piece]) return "tick Select for Schematic ${piece + 1} (button ${SELECT[piece]})"
        val (x, y, turn) = Triple(s.at[piece * 3], s.at[piece * 3 + 1], s.at[piece * 3 + 2])
        return when {
            turn != 0 -> "Rotate (button $ROTATE)"
            x < 0 -> "Move-right (button $RIGHT)"
            x > 0 -> "Move-left (button $LEFT)"
            y > 0 -> "Move-up (button $UP)"
            else -> "Move-down (button $DOWN)"
        }
    }

    fun click(player: Player, button: Int) {
        if (BetweenARock.solved(player)) return
        val s = state(player)
        when (button) {
            in SELECT -> s.selected[button - SELECT[0]] = !s.selected[button - SELECT[0]]
            in SHOW -> s.shown[button - SHOW[0]] = !s.shown[button - SHOW[0]]
            else -> for (piece in 0..2) if (s.selected[piece]) when (button) {
                ROTATE -> s.at[piece * 3 + 2] = (s.at[piece * 3 + 2] + 1) % 4
                UP -> s.at[piece * 3 + 1] -= STEP
                DOWN -> s.at[piece * 3 + 1] += STEP
                LEFT -> s.at[piece * 3] -= STEP
                RIGHT -> s.at[piece * 3] += STEP
            }
        }
        draw(player)
        if (solved(s)) finish(player)
    }

    private fun draw(player: Player) {
        val s = state(player)
        val iface = BetweenARockListeners.IFACE_SCHEMATICS
        for (piece in 0..2) {
            val (x, y, turn) = Triple(s.at[piece * 3], s.at[piece * 3 + 1], s.at[piece * 3 + 2])
            for (layer in intArrayOf(2 + piece, 6 + piece)) PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, iface, layer, x, y))
            for (model in intArrayOf(12 + piece, 15 + piece)) sendAnimationOnInterface(player, 1856 + piece * 4 + turn, iface, model)
            setComponentVisibility(player, iface, 2 + piece, !s.shown[piece])
            setComponentVisibility(player, iface, 6 + piece, !(s.shown[piece] && s.selected[piece]))
            setVarp(player, 261 + piece, if (s.selected[piece]) 1 else 0)
            setVarp(player, 264 + piece, if (s.shown[piece]) 1 else 0)
        }
        setAttribute(player, ATTR_NEXT, next(s))
    }

    private fun finish(player: Player) {
        for (part in SCHEMATIC_PARTS) removeItem(player, part)
        addItemOrDrop(player, SCHEMATIC_ASSEMBLED)
        setVarbit(player, VB_SCHEMATICS_SOLVED, 1, true)
        removeAttribute(player, ATTR)
        for (layer in 6..8) setComponentVisibility(player, BetweenARockListeners.IFACE_SCHEMATICS, layer, true)
        setComponentVisibility(player, BetweenARockListeners.IFACE_SCHEMATICS, 9, false)
        sendMessage(player, "That's it, it all makes sense now! If you were a dwarf, that is...")
    }
}

/** "Do you wish to make a golden cannonball?", asked at the furnace. */
class CannonballDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("yes", "Yes.", skipPlayer = true),
            DialogueOption("no", "No.", skipPlayer = true),
            title = "Do you wish to make a golden cannonball?"
        )
        label("yes")
            exec { player, _ -> closeDialogue(player); BetweenARockListeners.castCannonball(player) }
        label("no")
            exec { player, _ -> closeDialogue(player); content.skill.crafting.JewelleryCrafting.open(player) }
    }
}

/** A gold bar on an anvil: the helmet, or the choice between it and Legends' Quest's golden bowl. */
class HelmetDialogue(private val bowl: Boolean, private val forgeBowl: Runnable) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, if (bowl) "choose" else "confirm") }
        label("choose")
            options(
                DialogueOption("bowl", "Golden bowl.", skipPlayer = true),
                DialogueOption("helmet", "Golden helmet.", skipPlayer = true),
                title = "What would you like to make?"
            )
        label("confirm")
            options(
                DialogueOption("helmet", "Yes.", skipPlayer = true),
                DialogueOption("end", "No.", skipPlayer = true),
                title = "Do you want to make a golden helmet?"
            )
        label("helmet")
            exec { player, _ -> closeDialogue(player); BetweenARockListeners.forgeHelmet(player) }
        label("bowl")
            exec { player, _ -> closeDialogue(player); forgeBowl.run() }
        label("end")
    }
}

/** The book's last page, once the schematics are wanted. */
class TearPageDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("As you finish reading the book, you notice the last page has a very peculiar picture drawn on it.")
        options(
            DialogueOption("tear", "Yes.", skipPlayer = true),
            DialogueOption("end", "No.", skipPlayer = true),
            title = "Tear out the page?"
        )
        label("tear")
            exec { player, _ -> closeDialogue(player); BetweenARockListeners.tearPage(player) }
        label("end")
    }
}

/** The first moments inside the rock. */
class ArrivalDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.HALF_ASKING, "Where... where am I?")
        player(ChatAnim.HALF_ASKING, "What is this place?")
        line("You hear muffled sounds through the rock wall.")
        player("Dondakan said there was supposed to be a river behind the rock... but I don't see a river here.")
        line("You start to feel a little claustrophobic in here...")
        player(ChatAnim.WORRIED, "I think... I think... I think I may be...")
        player(ChatAnim.AMAZED, "...inside the rock!")
        npc(ChatAnim.NEUTRAL, BetweenARockListeners.BEING, "You are in my domain now! Begone lest you wish to be destroyed!")
        player(ChatAnim.SCARED, "What? What was that?")
        player("Ow, my poor head... this helmet seems heavier than ever!")
        line("Your helmet starts to feel heavier and heavier! While you have the feeling it somehow keeps you in the rock, you think you can only keep it on for about eight more minutes.")
    }
}
