package content.quest.ratcatchers

import content.data.Quests
import content.skill.summoning.Pet
import content.quest.ratcatchers.Ratcatchers.CatKind
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.quest.ratcatchers.Ratcatchers.Companion as R

/**
 * The Rat Pits (board m-rat-pits): four underground betting rings, each for one kind of cat (Ardougne kittens, Varrock
 * grown cats, Keldagrim overgrown cats, Port Sarim wily cats), opened one by one by Ratcatchers. Two owners bet the
 * same stake (100 to 20,000 coins) and set their cats on the pit's rats; the first to the pit's number of kills wins
 * both stakes, a tired pair is judged on kills, an equal count is a draw. A cat told to be careful leaves a losing
 * fight alive; one told nothing (no catspeak amulet) or to be aggressive fights to the death, and a dead cat is gone
 * (the RatPits manual). Winning matures a kitten or cat by about fifteen minutes, losing alive by half that (OSRS wiki
 * "Rat Pits").
 *
 * Opponents: the pit's gamblers take wagers. Two owners in one pit who ask a gambler for the same stake are matched
 * against each other; with no one waiting, the gambler's own cat takes the fight, so the pits are open to one player.
 */
object RatPits {
    enum class Pit(val owner: Int, val kind: CatKind, val surface: Location, val landing: Location, val ladder: Location, val exit: Location,
                   val arena: Location, val kills: Int, val rats: IntArray, val opens: Int, val gamblerCat: Int) {
        ARDOUGNE(NPCs.JIMMY_DAZZLER_2949, CatKind.KITTEN, Location(2561, 3320, 0), Location(2661, 9640, 0), Location(2661, 9641, 0), Location(2562, 3320, 0),
            Location(2652, 9638, 0), 5, intArrayOf(3013, 3014, 3015), R.SEE_JACK, NPCs.KITTEN_761),
        VARROCK(NPCs.HOOKNOSED_JACK_2948, CatKind.CAT, Location(3267, 3400, 0), Location(2896, 5097, 0), Location(2895, 5097, 0), Location(3266, 3400, 0),
            Location(2908, 5086, 0), 6, intArrayOf(3010, 3011, 3012), R.SEE_JOE, NPCs.CAT_768),
        KELDAGRIM(NPCs.SMOKIN_JOE_2952, CatKind.OVERGROWN, Location(2914, 10188, 0), Location(1943, 4705, 1), Location(1943, 4703, 1), Location(2915, 10189, 0),
            Location(1953, 4705, 0), 7, intArrayOf(3016, 3017, 3018), R.SEE_FELKRASH, 774),
        PORT_SARIM(NPCs.THE_FACE_2950, CatKind.WILY, Location(3018, 3232, 0), Location(2962, 9650, 0), Location(2962, 9651, 0), Location(3018, 3231, 0),
            Location(2987, 9636, 0), 8, intArrayOf(3007, 3008, 3009), R.SEE_FELKRASH, NPCs.WILY_CAT_2668);

        val area: ZoneBorders get() = ZoneBorders(arena.x - 30, arena.y - 30, arena.x + 30, arena.y + 30)
    }

    /** Rat stats per pit (OSRS wiki "Rat (Rat Pits)"): hitpoints, attack, strength, defence, one row per rat type. */
    private val RAT_STATS = mapOf(
        Pit.ARDOUGNE to arrayOf(intArrayOf(1, 1, 1, 1), intArrayOf(1, 1, 1, 1), intArrayOf(1, 1, 1, 1)),
        Pit.VARROCK to arrayOf(intArrayOf(2, 1, 1, 1), intArrayOf(1, 2, 1, 1), intArrayOf(1, 1, 2, 1)),
        Pit.KELDAGRIM to arrayOf(intArrayOf(3, 1, 1, 1), intArrayOf(1, 3, 2, 1), intArrayOf(2, 2, 1, 2)),
        Pit.PORT_SARIM to arrayOf(intArrayOf(4, 1, 1, 4), intArrayOf(2, 4, 4, 1), intArrayOf(2, 1, 4, 3)))

    fun pitAt(loc: Location): Pit? = Pit.values().firstOrNull { it.area.insideBorder(loc) }

    fun open(player: Player, pit: Pit): Boolean = R.stage(player) >= pit.opens

    // ---- ways in and out ----------------------------------------------------------------------------------------------

    fun enter(player: Player, at: Location) {
        val pit = Pit.values().firstOrNull { it.surface == at } ?: return
        if (!open(player, pit)) {
            val owner = findLocalNPC(player, pit.owner)
            when (pit) {
                Pit.VARROCK -> RcTalk.npcs(player, "Hooknosed Jack: Attempting to go down the manhole before finishing Ratcatchers", owner)
                Pit.PORT_SARIM -> RcTalk.npcs(player, "The Face: Historical dialogue/Attempting to enter the manhole before Smokin' Joe tells the player about The Face in Ratcatchers", owner)
                Pit.ARDOUGNE -> RcTalk.npcs(player, "Jimmy Dazzler: Standard dialogue/Trying to go down the nearby ladder into the Rat Pits", owner)
                Pit.KELDAGRIM -> sendMessage(player, "You have no business in the cellar of the Laughing Miner yet.")
            }
            return
        }
        ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, pit.landing)
        if (pit == Pit.PORT_SARIM) player.achievementDiaryManager.finishTask(player, DiaryType.FALADOR, 1, 11)
    }

    fun leave(player: Player, at: Location) {
        val pit = Pit.values().firstOrNull { it.ladder == at } ?: return
        if (Match.of(player) != null) { sendMessage(player, "You can't leave while your cat is fighting."); return }
        ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, pit.exit)
    }

    // ---- wagers -------------------------------------------------------------------------------------------------------

    private class Waiting(val player: Player, val stake: Int, val careful: Int)
    private val waiting = HashMap<Pit, Waiting>()

    /** The player's cat for [pit]: on the ground, of the pit's kind. Lazy cats are barred from every pit. */
    fun fighter(player: Player, pit: Pit): Pet? = R.cat(player)?.takeIf { R.kind(it.itemId) == pit.kind }

    fun gambler(player: Player, npc: NPC) {
        val pit = pitAt(player.location) ?: return
        openDialogue(player, GamblerDialogue(pit), npc)
    }

    /** Tactics: 0 none (no catspeak), 1 very defensive, 2 less defensive, 3 less aggressive, 4 very aggressive. */
    fun wager(player: Player, pit: Pit, stake: Int, tactic: Int) {
        val cat = fighter(player, pit) ?: return
        if (Match.of(player) != null) return
        if (!removeItem(player, core.game.node.item.Item(Items.COINS_995, stake))) { sendMessage(player, "You don't have that much money."); return }
        val other = waiting[pit]
        if (other != null && other.player != player && other.stake == stake && other.player.isActive && pitAt(other.player.location) == pit && fighter(other.player, pit) != null && Match.of(other.player) == null) {
            waiting.remove(pit)
            Match(pit, stake, Side(player, cat, tactic), Side(other.player, fighter(other.player, pit)!!, other.careful)).start()
            return
        }
        if (other != null && other.player == player) { platform.market.CoinFlow.pay(player, "activities", other.stake); waiting.remove(pit) }
        if (other == null && RandomFunction.random(2) == 0) {
            // a second owner may answer: the gambler holds the stake a moment
            val mine = Waiting(player, stake, tactic)
            waiting[pit] = mine
            sendMessage(player, "The gambler calls for anyone with a cat to match your wager of $stake coins.")
            runTask(player, 8) {
                // this wager, not a later one
                if (waiting[pit] === mine) { waiting.remove(pit); houseMatch(player, pit, stake, tactic) }
            }
            return
        }
        houseMatch(player, pit, stake, tactic)
    }

    private fun houseMatch(player: Player, pit: Pit, stake: Int, tactic: Int) {
        val cat = fighter(player, pit) ?: run { platform.market.CoinFlow.pay(player, "activities", stake); return }
        sendMessage(player, "The gambler puts his own cat up against yours.")
        // the gambler's cat is of the same kind and fights the same way, so a bet against the house is even: with tactics drawn at
        // random, a cat always told to go berserk won about 14% more than it was bet
        Match(pit, stake, Side(player, cat, tactic), Side(null, null, tactic)).start()
    }

    class Side(val player: Player?, val pet: Pet?, val tactic: Int) {
        var npc: NPC? = null
        var kills = 0
        var hp = 0
        var stats = intArrayOf(1, 1, 0, 4)
        var out = false   // fled or died
        var died = false
    }

    /** One fight: two cats in the pit's arena, each against its own stream of rats. */
    class Match(val pit: Pit, val stake: Int, val a: Side, val b: Side) {
        companion object {
            private val running = ArrayList<Match>()
            fun of(player: Player) = running.firstOrNull { it.a.player == player || it.b.player == player }
            fun inPit(pit: Pit) = running.firstOrNull { it.pit == pit }
        }

        private val rats = HashMap<Side, NPC>()
        private var ticks = 0

        private fun stats(side: Side): IntArray {
            val kind = side.pet?.let { R.kind(it.itemId) } ?: pit.kind
            val s = KingRat.stats(kind).copyOf()
            when (side.tactic) { // the manual's tactics, Felkrash's four strategies
                1 -> { s[2] += 4; s[3] += 4; s[0] = (s[0] - 2).coerceAtLeast(1); s[1] = (s[1] - 2).coerceAtLeast(1) }
                2 -> { s[2] += 2; s[3] += 2; s[0] = (s[0] - 1).coerceAtLeast(1); s[1] = (s[1] - 1).coerceAtLeast(1) }
                3 -> { s[0] += 2; s[1] += 2; s[2] = (s[2] - 1).coerceAtLeast(0); s[3] = (s[3] - 1).coerceAtLeast(2) }
                4 -> { s[0] += 4; s[1] += 4; s[2] = 0; s[3] = (s[3] - 2).coerceAtLeast(2) }
            }
            return s
        }

        fun start() {
            running.add(this)
            listOf(a, b).forEachIndexed { i, side ->
                side.stats = stats(side); side.hp = side.stats[3]
                val at = pit.arena.transform(if (i == 0) -2 else 2, 0, 0)
                side.pet?.let { it.isInvisible = true }
                side.npc = NPC(side.pet?.id ?: pit.gamblerCat, at).also { it.isRespawn = false; it.isWalks = false; it.init() }
                rats[side] = rat(at.transform(0, 1, 0))
            }
            listOf(a.player, b.player).filterNotNull().forEach { sendMessage(it, "The fight begins! First cat to ${pit.kills} kills wins.") }
            GameWorld.Pulser.submit(object : Pulse(2) {
                override fun pulse(): Boolean {
                    ticks++
                    for (side in listOf(a, b)) if (!side.out) round(side)
                    val winner = when {
                        a.kills >= pit.kills && b.kills >= pit.kills -> null // both at once: a draw, not the first owner's
                        a.kills >= pit.kills || b.out && !a.out -> a
                        b.kills >= pit.kills || a.out && !b.out -> b
                        a.out && b.out -> null
                        ticks >= 60 -> if (a.kills > b.kills) a else if (b.kills > a.kills) b else null // the cats tire
                        else -> return false
                    }
                    finish(winner); return true
                }
            })
        }

        private fun rat(at: Location): NPC {
            val type = RandomFunction.random(3)
            val st = RAT_STATS[pit]!![type]
            return NPC(pit.rats[type], at).also {
                it.isRespawn = false; it.isWalks = false; it.init()
                it.skills.setStaticLevel(Skills.HITPOINTS, st[0]); it.skills.setLevel(Skills.HITPOINTS, st[0])
                it.setAttribute("rp:stats", st)
            }
        }

        private fun round(side: Side) {
            val cat = side.npc ?: return
            val rat = rats[side] ?: return
            val st = rat.getAttribute<IntArray>("rp:stats") ?: intArrayOf(1, 1, 1, 1)
            animate(cat, 315)
            if (RandomFunction.random(side.stats[0] + 8) > RandomFunction.random(st[3] + 8)) {
                val hit = RandomFunction.random(1, 1 + side.stats[1] / 3 + 1).coerceAtMost(rat.skills.lifepoints)
                rat.impactHandler.manualHit(cat, hit, HitsplatType.NORMAL)
                if (rat.skills.lifepoints - hit <= 0) {
                    side.kills++
                    runTask(cat, 2) { if (rat.isActive) rat.clear(); if (!side.out) rats[side] = rat(cat.location.transform(0, 1, 0)) }
                    rats.remove(side)
                    return
                }
            }
            animate(rat, 2705)
            if (RandomFunction.random(st[1] + 8) > RandomFunction.random(side.stats[2] + 8)) {
                val hit = RandomFunction.random(1, 1 + st[2] / 2 + 1)
                cat.impactHandler.manualHit(rat, hit.coerceAtMost(side.hp), HitsplatType.NORMAL)
                side.hp -= hit
                if (side.tactic in 1..2 && side.hp <= side.stats[3] / 4) { side.out = true; cat.sendChat("Hisss!"); side.player?.let { sendMessage(it, "Your cat flees from the pit, barely escaping with its life.") } }
                else if (side.hp <= 0) { side.out = true; side.died = true; animate(cat, 320) }
            }
        }

        private fun finish(winner: Side?) {
            running.remove(this)
            for (side in listOf(a, b)) {
                rats[side]?.let { if (it.isActive) it.clear() }
                side.npc?.let { if (it.isActive) runTask(it, 2) { it.clear() } }
                side.pet?.isInvisible = false
                val p = side.player ?: continue
                when {
                    winner == null -> { platform.market.CoinFlow.pay(p, "activities", stake); sendMessage(p, "Both cats have killed the same number of rats. The match is a draw.") }
                    winner == side -> { platform.market.CoinFlow.pay(p, "activities", stake * 2); sendMessage(p, "Your cat wins the fight! You win ${stake * 2} coins.") }
                    else -> sendMessage(p, "Your cat loses the fight.")
                }
                val pet = side.pet ?: continue
                if (side.died) {
                    sendMessage(p, "Your cat has passed away.")
                    p.familiarManager.dismiss()
                    try { p.familiarManager.removeDetails(pet.itemId) } catch (_: Exception) {}
                    continue
                }
                // pit training matures a kitten or cat: about fifteen minutes for a win, half for a loss
                val kind = R.kind(pet.itemId)
                if (kind == CatKind.KITTEN || kind == CatKind.CAT) pet.details.updateGrowth(if (winner == side) 23.0 else 11.5)
                if (kind == CatKind.WILY || kind == CatKind.LAZY) setAttribute(p, "/save:ratcatchers:pit-wins", getAttribute(p, "/save:ratcatchers:pit-wins", 0) + if (winner == side) 1 else 0)
            }
        }
    }

    /** A gambler's wager: no transcript exists for the pits' gamblers, so these lines are written for the activity. */
    class GamblerDialogue(private val pit: Pit) : DialogueFile() {
        private var stake = 0
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> {
                    if (fighter(p, pit) == null) {
                        npcl(FacialExpression.NEUTRAL, "This pit is for ${when (pit.kind) { CatKind.KITTEN -> "kittens"; CatKind.CAT -> "grown cats"; CatKind.OVERGROWN -> "overgrown cats"; else -> "wily cats" }} only. Bring one here, put it down, and I'll take your wager.")
                        stage = 99
                    } else if (Match.inPit(pit) != null) {
                        npcl(FacialExpression.NEUTRAL, "There's a fight on. Wait until it's over."); stage = 99
                    } else { npcl(FacialExpression.HAPPY, "Fancy a wager on that cat of yours? A hundred coins at the least, twenty thousand at the most."); stage = 1 }
                }
                1 -> { options("Yes, I'll place a bet.", "No thanks."); stage = 2 }
                2 -> if (buttonID == 1) {
                    end()
                    sendInputDialogue(p, InputType.AMOUNT, "How much will you wager? (100 - 20,000)") { value ->
                        val amount = (value as? Int) ?: value.toString().toIntOrNull() ?: 0
                        if (amount !in 100..20000) { sendMessage(p, "Wagers in the pits are between 100 and 20,000 coins."); return@sendInputDialogue }
                        if (!inInventory(p, Items.COINS_995, amount)) { sendMessage(p, "You don't have that much money."); return@sendInputDialogue }
                        if (!R.catspeak(p)) { wager(p, pit, amount, 0); return@sendInputDialogue }
                        openDialogue(p, TacticDialogue(pit, amount))
                    }
                } else end()
                else -> end()
            }
        }
    }

    /** With a catspeak amulet the cat is told how to fight (Felkrash's four strategies). */
    class TacticDialogue(private val pit: Pit, private val stake: Int) : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> { options("Just be careful in there cat.", "Stay in for as long as you can.", "No guts, no glory!", "Go berserk!", title = "Tell your cat how to fight"); stage = 1 }
                else -> { end(); wager(player!!, pit, stake, when (buttonID) { 1 -> 1; 2 -> 2; 3 -> 3; else -> 4 }) }
            }
        }
    }
}

/** The pits' gamblers and the rat walls you can watch a fight over. */
class RatPitsListener : InteractionListener {
    override fun defineListeners() {
        on((2998..3006).filter { it != 3000 }.toIntArray(), IntType.NPC, "talk-to") { player, node -> RatPits.gambler(player, node as NPC); true }
        on(intArrayOf(10335, 10336, 10342, 10343), IntType.SCENERY, "spectate") { player, _ ->
            val pit = RatPits.pitAt(player.location)
            val m = pit?.let { RatPits.Match.inPit(it) }
            if (m == null) sendMessage(player, "There's no fight in the pit at the moment.")
            else sendMessage(player, "You watch the cats fight: ${m.a.kills} kills to ${m.b.kills}.")
            true
        }
    }
}
