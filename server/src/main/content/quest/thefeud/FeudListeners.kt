package content.quest.thefeud

import content.data.Quests
import content.skill.thieving.Pickpockets
import content.quest.thefeud.TheFeud.Companion as F
import core.api.*
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InteractionListeners
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The Feud's things to do in Pollnivneach: talking to the people with no dialogue of their own, Drunken Ali's beers,
 * the disguise, the mayor's house (cactus, door, desk, bed, landscape and the safe's dial), the snake, the camel dung,
 * the poisoned drink, and blackjacking (Lure, Knock-Out, and the two sure pickpockets of an unconscious mark), which
 * stays the town's thieving method after the quest.
 *
 * Lines that are not in any transcript (the knock-out and dung messages, the note's reading) are marked where they stand.
 */
class FeudListeners : InteractionListener {

    companion object {
        /** The Feud's hot sauce in a camel trough (the dung for the camel race); false when the quest isn't at that step. */
        @JvmStatic fun hotSauce(player: core.game.node.entity.player.Player, used: core.game.node.Node): Boolean {
            if (F.stage(player) != F.SNAKE_GIVEN) return false
            removeItem(player, used.asItem())
            setVarbit(player, F.VB_USED_SAUCE, 1, true)
            sendMessage(player, "You pour the red hot sauce over the camels' feed.") // not in the transcript
            pourSauce(player)
            GameWorld.Pulser.submit(object : Pulse(SAUCE_TICKS) {
                var dung: Scenery? = null
                override fun pulse(): Boolean {
                    if (dung == null) {
                        dung = addScenery(DUNG_OBJ, DUNG_AT, 0, 10)
                        sendMessage(player, "The camel eats its fiery dinner and promptly leaves a steaming pile of dung.") // not in the transcript
                        delay = 200
                        return false
                    }
                    if (getScenery(DUNG_AT)?.id == DUNG_OBJ) removeScenery(dung!!)
                    return true
                }
            })
            return true
        }
        /** Ticks from the sauce in the trough to the dung, as on a live OSRS recording. */
        const val SAUCE_TICKS = 26
        private const val CAMEL = 1873
        private val CAMEL_EATS_AT: Location = Location.create(3342, 2962, 0)
        private val TROUGH_AT: Location = Location.create(3342, 2960, 0)

        /** The sauce goes in (feud_hot_sauce_poisoning), and a camel comes to the trough and eats (camel_eats_from_trough). */
        @JvmStatic fun pourSauce(player: Player) {
            animate(player, 1895)
            var ticks = 0
            submitWorldPulse(object : Pulse(1) { // the nearest camel each tick, as one can stand in another's way
                override fun pulse(): Boolean {
                    if (++ticks > SAUCE_TICKS / 2) return true
                    val camel = findLocalNPCs(CAMEL_EATS_AT, 8).filter { it.id == CAMEL }.minByOrNull { it.location.getDistance(CAMEL_EATS_AT) } ?: return true
                    val near = kotlin.math.abs(camel.location.x - CAMEL_EATS_AT.x) <= 1 && kotlin.math.abs(camel.location.y - CAMEL_EATS_AT.y) <= 1
                    if (camel.location != CAMEL_EATS_AT && !(near && ticks >= 8)) { // two camels can block each other beside the trough
                        if (!camel.walkingQueue.isMoving) forceWalk(camel, CAMEL_EATS_AT, "smart")
                        return false
                    }
                    stopWalk(camel)
                    lock(camel, 2) // it stays
                    if (ticks < 5) return false
                    lock(camel, 7) // the animation is 184 cycles
                    face(camel, TROUGH_AT)
                    animate(camel, 1896)
                    return true
                }
            })
        }

        const val ATTR_SAFE_RESULT = "feud:safe"
        private const val ATTR_SAFE_DIGITS = "feud:safe-digits"
        private const val ATTR_KO_BY = "feud:ko-by"
        private const val ATTR_KO_UNTIL = "feud:ko-until"
        private const val ATTR_CHARMED_UNTIL = "feud:charmed-until"
        private const val ATTR_KO_PICKS = "feud:ko-picks"
        const val ATTR_LURED_BY = "feud:lured-by"
        const val ATTR_LURED_UNTIL = "feud:lured-until"
        /** Ticks a lured mark follows. */
        private const val LURE_TICKS = 25
        const val SAFE_IFACE = 330
        const val NOTE_IFACE = 331
        // Jagex's own names: cudgel, drips, snakehiss
        const val CUDGEL = 1842
        const val DRIPS = 1843
        const val SNAKE_HISS = 1847
        private const val PICK = 2581
        /** What each villager says as they come round; a bandit or a thug, "Arghh my head." */
        private val WAKES = mapOf(1890 to "My head hurts.", 1894 to "Ow, my poor head.", 1898 to "Ouch, my head.")
        private const val CHARM_JINGLE = 176
        private const val CHARM_TICKS = 10
        private const val CAUGHT_TICKS = 3
        private const val SNAKE_RESPAWN = 30
        val COMBINATION = listOf(1, 1, 2, 3, 5, 8)

        private const val CACTUS = 6277
        private val MAYORS_DOORS = intArrayOf(6238, 6240)
        private const val DESK = 6275
        private const val BED = 6274
        private const val LANDSCAPE = 6276
        private const val DUNG_OBJ = 6257
        private const val POISON_TABLE = 6246
        private const val DESERT_SNAKE = 1874
        private val DUNG_AT: Location = Location.create(3344, 2961, 0)

        /** People with no dialogue class of their own; the rest call [FeudHooks.talk] from theirs. */
        private val TALKERS = intArrayOf(FeudHooks.DRUNKEN_ALI, FeudHooks.BARMAN, FeudHooks.URCHIN, 1880, 1881,
            FeudHooks.COWARDLY_BANDIT, FeudHooks.BANDIT_LEADER, FeudHooks.MENAPHITE_LEADER, *FeudHooks.THUGS, *FeudHooks.VILLAGERS)
        private val MARKS = intArrayOf(*FeudHooks.VILLAGERS, 1905, 1881, 6388)

        /** Anything but the poison put on Traitorous Ali's table once his drink is poisoned (TableListener asks first). */
        @JvmStatic
        fun onTable(p: Player, table: Node): Boolean {
            if (table.id != POISON_TABLE || F.stage(p) !in F.POISONED until F.COMPLETE) return false
            FeudHooks.play(p, "s80", NPC(FeudHooks.BARMAN))
            return true
        }

        private fun mayorsDoorOpen(p: Player) = getVarbit(p, F.VB_MAYORS_DOOR) == 1 || F.done(p)

        /**
         * Through the mayor's front door, which shuts again behind the player. Its open leaves are the cache's own 6239 and 6241
         * (feud_open_door_left and _right): the shut ones have the arch round the door in their model.
         */
        private fun goThroughMayorsDoor(p: Player, door: Scenery) =
            DoorActionHandler.walkThrough(p, door, DoorActionHandler.getEndLocation(p, door), { it + 1 }, false)

        fun openSafe(p: Player) {
            setAttribute(p, ATTR_SAFE_DIGITS, ArrayList<Int>())
            setVarbit(p, F.VB_SAFE_DIGITS, 0)
            setVarbit(p, F.VB_SAFE_ON, 0)
            openInterface(p, SAFE_IFACE)
        }

        private fun group(id: Int): IntArray = when (id) {
            in FeudHooks.VILLAGERS -> FeudHooks.VILLAGERS
            in FeudHooks.THUGS -> FeudHooks.THUGS
            else -> FeudHooks.BANDITS
        }

        /** Another of [mark]'s kind within 6 tiles of [at] sees it (Knock-Out is refused there). */
        fun watched(p: Player, mark: NPC, at: Location): Boolean {
            val kin = group(mark.getShownNPC(p).id)
            return findLocalNPCs(at, 6).any { it !== mark && it.getShownNPC(p).id in kin &&
                Pathfinder.PROJECTILE.find(it.location, 1, at, 1, 1, 0, 0, 0, false, core.game.world.map.RegionManager::getClippingFlag).isSuccessful }
        }

        /** The villager this player lured who still follows them, or null. */
        fun luredBy(p: Player): NPC? = findLocalNPCs(p, FeudHooks.VILLAGERS, 16).firstOrNull {
            getAttribute<Player?>(it, ATTR_LURED_BY, null) === p && getWorldTicks() < getAttribute(it, ATTR_LURED_UNTIL, 0) }

        /**
         * The quest helper's blackjack step (puzzle feud-blackjack): Knock-Out the villager following you where no other
         * villager sees him; else lead him to the nearest tile, a short walk off, where none would see him or the tiles
         * round it (he stops a step short of you); once the lure has run out, Lure the nearest villager again.
         */
        fun blackjackMove(p: Player): Map<String, Any>? {
            if (F.stage(p) != F.LURED) return null
            fun target(name: String, l: Location) = linkedMapOf<String, Any>("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
            val mark = luredBy(p) ?: return findLocalNPCs(p, FeudHooks.VILLAGERS, 16).filter { !it.inCombat() }
                .minByOrNull { it.location.getDistance(p.location) }
                ?.let { mapOf("action" to mapOf("option" to "Lure"), "target" to target(it.getShownNPC(p).name, it.location)) }
            if (!watched(p, mark, mark.location)) return mapOf("action" to mapOf("option" to "Knock-Out"), "target" to target(mark.getShownNPC(p).name, mark.location))
            fun hidden(l: Location) = (-1..1).all { dx -> (-1..1).all { dy -> !watched(p, mark, l.transform(dx, dy, 0)) } }
            // breadth first over the walkable tiles from the player, as far as the lure's time allows
            val seen = hashSetOf(p.location); var ring = listOf(p.location)
            repeat(HIDE_RADIUS) {
                val next = ArrayList<Location>()
                for (l in ring) for (d in arrayOf(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST)) {
                    val n = l.transform(d.stepX, d.stepY, 0)
                    if (n in seen || !d.canMoveFrom(l.z, l.x, l.y) { z, x, y -> core.game.world.map.RegionManager.getClippingFlag(z, x, y) }) continue
                    seen.add(n); next.add(n)
                }
                next.firstOrNull { hidden(it) }?.let { return mapOf("action" to mapOf("travel" to true), "target" to target("a quiet spot", it) + ("exact" to true)) }
                ring = next
            }
            return null
        }
        private const val HIDE_RADIUS = 10

        fun knockedOutBy(npc: NPC, p: Player): Boolean =
            getAttribute<Player?>(npc, ATTR_KO_BY, null) === p && getWorldTicks() < getAttribute(npc, ATTR_KO_UNTIL, 0) &&
                getAttribute(npc, ATTR_KO_PICKS, 0) > 0

        /** Pollnivneach villagers (not in the transcript's numbers: level 30 as the quest asks, a small purse). */
        private fun villagerPurse() = listOf(Item(Items.COINS_995, RandomFunction.random(5, 25)))
    }

    override fun defineListeners() {
        on(TALKERS, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (!FeudHooks.talk(player, npc)) sendMessage(player, "${npc.getShownNPC(player).name} doesn't seem interested in talking.")
            return@on true
        }

        // Ali the barman stands behind his bar (the pumps along x 3362), on floor nothing leads onto: he is spoken to across it
        setDest(IntType.NPC, intArrayOf(FeudHooks.BARMAN), "talk-to", "use") { _, node -> Location.create(3361, node.location.y.coerceIn(2955, 2958), 0) }

        // ---- Drunken Ali's three beers
        onUseWith(IntType.NPC, Items.BEER_1917, FeudHooks.DRUNKEN_ALI) { player, used, with ->
            val beers = getVarbit(player, F.VB_BEERS)
            if (F.stage(player) != F.STARTED || beers >= 3) {
                FeudHooks.play(player, "s16", with as NPC)
                return@onUseWith true
            }
            if (!removeItem(player, used.asItem())) return@onUseWith true
            setVarbit(player, F.VB_BEERS, beers + 1, true)
            animate(with as NPC, 1327) // he drinks it
            FeudHooks.play(player, listOf("s10", "s12", "s14")[beers], with)
            return@onUseWith true
        }
        onUseAnyWith(IntType.NPC, FeudHooks.DRUNKEN_ALI) { player, _, with ->
            FeudHooks.play(player, "s16", with as NPC)
            return@onUseAnyWith true
        }

        // ---- The disguise (the line is not in the transcript)
        onUseWith(IntType.ITEM, F.HEADPIECE, F.BEARD) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, F.DISGUISE)
                sendMessage(player, "You fit the fake beard to the headpiece to make a desert disguise.")
            }
            return@onUseWith true
        }

        // ---- The mayor's house
        on(CACTUS, IntType.SCENERY, "hide-behind") { player, _ ->
            FeudHooks.play(player, "s53", NPC(FeudHooks.OPERATOR))
            return@on true
        }
        on(MAYORS_DOORS, IntType.SCENERY, "open") { player, node ->
            // locked from the street only: whoever is inside can always leave
            if (mayorsDoorOpen(player) || player.location.x > node.location.x) goThroughMayorsDoor(player, node as Scenery)
            else sendDialogue(player, "The door is locked.")
            return@on true
        }
        onUseWith(IntType.SCENERY, F.KEYS, *MAYORS_DOORS) { player, _, with ->
            when {
                mayorsDoorOpen(player) -> goThroughMayorsDoor(player, with as Scenery)
                F.stage(player) < F.COAST_CLEAR -> sendDialogue(player, "I had better stake the place out first, the mayor or his family might be in.")
                else -> {
                    FeudHooks.play(player, "s56", NPC(FeudHooks.OPERATOR))
                    goThroughMayorsDoor(player, with as Scenery) // it opens on the next tick, after the click
                }
            }
            return@onUseWith true
        }
        setDest(IntType.SCENERY, MAYORS_DOORS, "open", "use") { player, node -> DoorActionHandler.getDestination(player, node as Scenery) }
        on(DESK, IntType.SCENERY, "search") { player, _ ->
            if (F.stage(player) >= F.COAST_CLEAR && !inInventory(player, F.NOTE_NUMBERS)) FeudHooks.play(player, "s58", NPC(FeudHooks.OPERATOR))
            else sendDialogue(player, "You find nothing on the desk.")
            return@on true
        }
        on(BED, IntType.SCENERY, "search") { player, _ ->
            if (F.stage(player) >= F.COAST_CLEAR && !inInventory(player, F.NOTE_FIB)) FeudHooks.play(player, "s59", NPC(FeudHooks.OPERATOR))
            else sendDialogue(player, "You find nothing under the mattress.")
            return@on true
        }
        on(LANDSCAPE, IntType.SCENERY, "search") { player, _ ->
            if (F.stage(player) == F.COAST_CLEAR) FeudHooks.play(player, "s60", NPC(FeudHooks.OPERATOR))
            else sendDialogue(player, "On the wall hangs a rather nondescript picture.")
            return@on true
        }
        on(F.NOTE_NUMBERS, IntType.ITEM, "read") { player, _ ->
            // Transcript:Note (numbers), on the cache's own scrap of paper
            openInterface(player, NOTE_IFACE)
            setInterfaceText(player, "These numbers contained within,", NOTE_IFACE, 2)
            setInterfaceText(player, "A sequence age old begin,", NOTE_IFACE, 4)
            setInterfaceText(player, "Have a look,", NOTE_IFACE, 5)
            setInterfaceText(player, "Where do they fit in?", NOTE_IFACE, 6)
            setInterfaceText(player, "1,1,2,3,5....", NOTE_IFACE, 3)
            return@on true
        }
        on(F.NOTE_FIB, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "The piece of paper has the word 'Fibonacci' scrawled on it.")
            return@on true
        }

        // ---- Snake, dung, poison
        onUseWith(IntType.NPC, F.SNAKE_CHARM, DESERT_SNAKE) { player, _, with ->
            charmSnake(player, with as NPC)
            return@onUseWith true
        }
        // the snake charm's Play belongs to Ratcatchers (its flute window)
        // the camels' troughs, the dung and the bucket belong to My Arm's Big Adventure (UgthankiDungListener), which asks hotSauce() first
        onUseWith(IntType.SCENERY, F.POISON_ITEM, POISON_TABLE) { player, _, with ->
            if (F.stage(player) == F.POISON) pourPoison(player, with as Scenery)
            else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        on(POISON_TABLE, IntType.SCENERY, "take-beer") { player, _ ->
            if (F.stage(player) in F.POISONED until F.COMPLETE) FeudHooks.play(player, "s80", NPC(FeudHooks.BARMAN))
            else sendMessage(player, "That beer belongs to someone else.") // not in the transcript
            return@on true
        }

        // ---- Blackjacking
        on(2548, IntType.NPC, "trade") { player, node ->
            if (!FeudHooks.seller(player, arrayOf(node))) sendNPCDialogue(player, 2548, "I'm not interested in selling to you. Not yet...")
            return@on true
        }
        on(MARKS, IntType.NPC, "lure") { player, node -> lure(player, node as NPC); return@on true }
        on(MARKS, IntType.NPC, "knock-out") { player, node -> knockOut(player, node as NPC); return@on true }
        on(FeudHooks.VILLAGERS, IntType.NPC, "pickpocket") { player, node -> pickVillager(player, node as NPC); return@on true }
        on(intArrayOf(1880, 1881, 1905, 6388), IntType.NPC, "pickpocket") { player, node ->
            val npc = node as NPC
            if (knockedOutBy(npc, player)) {
                surePick(player, npc, Pickpockets.forID(npc.getShownNPC(player).id)?.let { it.table.roll(player) to it.experience })
                return@on true
            }
            InteractionListeners.get("pickpocket", IntType.NPC.ordinal)?.invoke(player, node) ?: false
        }
    }

    /** The vial goes into the beer, which bubbles (feud_poisoning_beer, green_beer_glows) and stays green (green_beer_ready). */
    private fun pourPoison(p: Player, table: Scenery) {
        face(p, table.location)
        lock(p, 4)
        animate(p, 1894)
        animateScenery(p, table, 1876)
        playAudio(p, DRIPS)
        runWorldTask(4) {
            if (p.isActive && F.stage(p) == F.POISON) {
                animateScenery(p, table, 1875)
                FeudHooks.play(p, "s79", NPC(FeudHooks.BARMAN))
            }
        }
    }

    /**
     * The snake charm played to a desert snake. Ticks, animations and the jingle as on live OSRS recordings: a snake that
     * won't have it is held a moment and the box says so; else the player plays, the snake dances, and it goes into the basket
     * (or, with no basket, turns on the player). The odds are the wiki's chart from Jagex: 100 to 230 in 256, by Agility level.
     */
    private fun charmSnake(p: Player, snake: NPC) {
        val basket = inInventory(p, F.SNAKE_BASKET)
        if (basket && F.stage(p) != F.TRAITOR_FOUND) { sendMessage(p, "Nothing interesting happens."); return }
        if (p.inCombat() || snake.inCombat() || getWorldTicks() < getAttribute(snake, ATTR_CHARMED_UNTIL, 0)) { sendMessage(p, "You can't do that right now."); return } // not in any source
        fun hold(ticks: Int) {
            stopWalk(snake)
            lock(snake, ticks)
            setAttribute(snake, ATTR_CHARMED_UNTIL, getWorldTicks() + ticks)
            lock(p, ticks)
        }
        face(p, snake.location)
        face(snake, p.location)
        if (basket && RandomFunction.randomDouble(100.0) >= RandomFunction.getSkillSuccessChance(100.0, 230.0, getDynLevel(p, Skills.AGILITY))) {
            hold(2)
            runWorldTask(2) {
                if (!p.isActive) return@runWorldTask
                setAttribute(p, FeudHooks.ATTR_CHARMED, false)
                FeudHooks.play(p, "s73", snake)
            }
            return
        }
        hold(CHARM_TICKS + CAUGHT_TICKS)
        animate(p, 1878) // charming_loop
        snake.graphics(Graphics(349)) // snake_zeds
        animate(snake, 1900) // snake_charmed
        playJingle(p, CHARM_JINGLE)
        runWorldTask(CHARM_TICKS) {
            if (!snake.isActive) return@runWorldTask
            if (!p.isActive || !inInventory(p, F.SNAKE_BASKET)) {
                animate(snake, -1)
                snake.unlock()
                if (!p.isActive) return@runWorldTask
                animate(p, -1)
                p.unlock()
                sendMessage(p, "You have nowhere to put the snake.")
                playAudio(p, SNAKE_HISS)
                snake.attack(p)
                return@runWorldTask
            }
            animate(snake, 1901) // snake_outof_charm
            animate(p, -1)
        }
        if (basket) runWorldTask(CHARM_TICKS + CAUGHT_TICKS) {
            if (!p.isActive || !snake.isActive || !removeItem(p, F.SNAKE_BASKET)) return@runWorldTask
            addItem(p, F.SNAKE_BASKET_FULL)
            animate(p, 895)
            snake.respawnTick = getWorldTicks() + SNAKE_RESPAWN // in the basket: another comes
            setAttribute(p, FeudHooks.ATTR_CHARMED, true)
            FeudHooks.play(p, "s73", snake)
        }
    }

    private fun lure(p: Player, npc: NPC) {
        if (p.inCombat() || npc.inCombat()) {
            sendMessage(p, "You can't do that during combat.")
            return
        }
        setAttribute(p, "feud:luring", true)
        openDialogue(p, FeudChat("s48"), npc)
        removeAttribute(p, "feud:luring")
        setAttribute(npc, ATTR_LURED_BY, p)
        setAttribute(npc, ATTR_LURED_UNTIL, getWorldTicks() + LURE_TICKS + 1)
        runTask(npc, 1, LURE_TICKS) {
            if (npc.isActive && !npc.inCombat() && npc.location.getDistance(p.location) > 1.0 && p.isActive)
                Pathfinder.find(npc, p.location).walk(npc)
        }
    }

    private fun knockOut(p: Player, npc: NPC) {
        val name = npc.getShownNPC(p).name.lowercase()
        when {
            !F.mayBlackjack(p) -> { sendMessage(p, "You don't know how to use a blackjack like that yet."); return }
            F.BLACKJACKS.none { inEquipment(p, it) } -> { sendMessage(p, "You need to wield a blackjack to do that."); return }
            p.inCombat() || npc.inCombat() -> { sendMessage(p, "You can't knock-out the $name during combat."); return }
            getWorldTicks() < getAttribute(npc, ATTR_KO_UNTIL, 0) -> { sendMessage(p, "I can't do that. They're unconscious."); return }
        }
        if (watched(p, npc, npc.location)) {
            sendMessage(p, "Perhaps I shouldn't do this here, I think another $name will see me.")
            return
        }
        face(p, npc)
        animate(p, 401) // human_blunt_pound
        playAudioNearby(p, CUDGEL)
        // 31% at level 1 rising evenly to 94% at 99, whatever the blackjack or the mark (Mod Ash, 2015)
        val level = getDynLevel(p, Skills.THIEVING).coerceIn(1, 99)
        val chance = 0.31 + (0.94 - 0.31) * (level - 1) / 98.0
        if (RandomFunction.randomDouble(1.0) < chance) {
            setAttribute(npc, ATTR_KO_BY, p)
            val out = platform.scaling.Scaling.waits(8)
            setAttribute(npc, ATTR_KO_UNTIL, getWorldTicks() + out)
            setAttribute(npc, ATTR_KO_PICKS, 2)
            stopWalk(npc)
            lock(npc, out)
            rewardXP(p, Skills.THIEVING, 10.0)
            sendMessage(p, "You smack the $name over the head and render them unconscious.")
            val wakes = WAKES[npc.getShownNPC(p).id] ?: "Arghh my head."
            runWorldTask(1) { if (npc.isActive) { animate(npc, 838); sendChat(npc, "Zzzzzz") } }
            runWorldTask(out) {
                if (!npc.isActive || npc.skills.lifepoints <= 0) return@runWorldTask
                animate(npc, 808)
                sendChat(npc, wakes)
            }
            if (npc.getShownNPC(p).id in FeudHooks.VILLAGERS && F.stage(p) in F.PICKED..F.LURED) F.setStage(p, F.KNOCKED_OUT)
        } else {
            sendMessage(p, "Your blow only glances off the $name's head.")
            sendChat(npc, "I'll kill you for that!")
            runWorldTask(1) { if (npc.isActive && p.isActive && npc.skills.lifepoints > 0) npc.attack(p) }
        }
    }

    private fun surePick(p: Player, npc: NPC, loot: Pair<List<Item>, Double>?) {
        loot ?: return
        if (freeSlots(p) == 0 && loot.first.any { !inInventory(p, it.id) }) {
            sendMessage(p, "You don't have enough inventory space to do that.")
            return
        }
        setAttribute(npc, ATTR_KO_PICKS, getAttribute(npc, ATTR_KO_PICKS, 0) - 1)
        animate(p, 827)
        playAudioNearby(p, PICK)
        loot.first.forEach { addItemOrDrop(p, it.id, it.amount) }
        rewardXP(p, Skills.THIEVING, loot.second)
        sendMessage(p, "You pick the ${npc.getShownNPC(p).name.lowercase()}'s pocket.")
    }

    private fun pickVillager(p: Player, npc: NPC) {
        val stage = F.stage(p)
        if (knockedOutBy(npc, p)) {
            surePick(p, npc, villagerPurse() to 30.0)
            if (stage == F.KNOCKED_OUT) F.setStage(p, F.BLACKJACKED)
            return
        }
        if (p.inCombat()) { sendMessage(p, "You can't pickpocket while in combat."); return }
        val distracted = getWorldTicks() < getAttribute(npc, FeudHooks.ATTR_DISTRACTED, 0)
        if (stage == F.DISTRACTED && distracted) {
            animate(p, 881)
            playAudioNearby(p, PICK)
            platform.market.CoinFlow.pay(p, "quests", RandomFunction.random(5, 25))
            sendMessage(p, "You pick the villager's pocket.")
            removeAttribute(npc, FeudHooks.ATTR_DISTRACTED)
            removeAttribute(p, FeudHooks.ATTR_MARK)
            F.setStage(p, F.PICKED)
            return
        }
        if (F.done(p)) {
            if (getStatLevel(p, Skills.THIEVING) < 30) { sendMessage(p, "You need a Thieving level of 30 to do that."); return }
            animate(p, 881)
            val level = getDynLevel(p, Skills.THIEVING)
            if (RandomFunction.random(100) < 40 + level / 2) {
                playAudioNearby(p, PICK)
                villagerPurse().forEach { addItemOrDrop(p, it.id, it.amount) }
                rewardXP(p, Skills.THIEVING, 30.0)
                sendMessage(p, "You pick the villager's pocket.")
                return
            }
        }
        // Caught: "I know your tricks, thief." Before the lesson this is how the Operator's first job goes.
        animate(p, 881)
        setAttribute(p, "feud:pocket", npc)
        FeudHooks.play(p, "s38", npc)
        if (stage == F.JOINED) F.setStage(p, F.CAUGHT)
    }
}

class FeudSafeInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(FeudListeners.SAFE_IFACE) { player, _, _, buttonID, _, _ ->
            @Suppress("UNCHECKED_CAST")
            val digits = getAttribute(player, "feud:safe-digits", ArrayList<Int>()) as ArrayList<Int>
            when (buttonID) {
                in 4..12 -> {
                    digits.add(buttonID - 3)
                    setAttribute(player, "feud:safe-digits", digits)
                    setVarbit(player, TheFeud.VB_SAFE_ON, 1)
                    setVarbit(player, TheFeud.VB_SAFE_DIGITS, digits.size.coerceAtMost(15))
                    if (digits.size >= FeudListeners.COMBINATION.size) {
                        val right = digits == FeudListeners.COMBINATION
                        setAttribute(player, FeudListeners.ATTR_SAFE_RESULT, if (right) "open" else "fail")
                        closeInterface(player)
                        FeudHooks.play(player, if (right) "s60_c3" else "s60_c1", NPC(FeudHooks.OPERATOR))
                    }
                }
                13 -> {
                    setAttribute(player, FeudListeners.ATTR_SAFE_RESULT, "reset")
                    FeudListeners.openSafe(player)
                    sendMessage(player, "Clank!! That must be the safe resetting itself.")
                }
            }
            return@on true
        }
    }
}
