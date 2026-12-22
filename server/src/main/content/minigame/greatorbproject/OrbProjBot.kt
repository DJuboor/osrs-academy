package content.minigame.greatorbproject

import content.minigame.greatorbproject.OrbProjUtils.guildStartLoc
import core.api.Container
import core.api.EquipmentSlot
import core.api.replaceSlot
import core.game.bots.AIPBuilder
import core.game.bots.AIPlayer
import core.game.bots.GeneralBotCreator
import core.game.bots.Script
import core.game.bots.ScriptAPI
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import kotlin.math.abs

/**
 * A bot for the Great Orb Project.
 */
class OrbProjBot : Script() {

    private var state = State.LOBBY
    private var gameCompleted = false

    // API for bot
    private val api by lazy { ScriptAPI(bot) }

    // flags to set if bots can repel orbs or place barriers
    private val canRepel = true
    private val canBarrier = true

    private var chatDelay = RandomFunction.random(100, 200)

    // ID for bots' equipment, set to specific team values
    private var attractorId = -1
    private var repellerId = -1
    private var barrierGenId = -1

    // sometimes the clanker is a slacker lmao
    private var roundTracker = -1
    private var isAlchingThisRound = false
    private var alchActionDelay = 0

    // how good a player it is: its pace, and how often it misjudges
    var competence = Competence.AVERAGE

    // the orb it is on, which way it is moving it, and where it stands for that
    private var target: OrbProjRound.StackedOrb? = null
    private var attracting = true
    private var spot: Location? = null
    private var stuck = 0
    private var age = 0
    private var lastOrbLocation: Location? = null
    private var pause = 0

    // ---------------------------------------------------------------------------
    // bot lifecycle tick
    // ---------------------------------------------------------------------------

    override fun tick() {
        val session = OrbProjSession.active

        // removes bot if game is done
        // In the lobby, session is null and gameCompleted is false.
        // During the game session is not null and gameCompleted is true.
        // After the last round, gameCompleted is true and session is null.
        // The session gets set to null if all the players leave and only bots are remaining.
        if (session == null && (gameCompleted || gameTerminated)) {
            this.running = false
            TARGETS.remove(bot)
            return
        }

        // alch delay counter
        if (alchActionDelay > 0) {
            alchActionDelay--
            return
        }

        // bot should run
        bot.walkingQueue.isRunning = true

        // set the bot equipment IDs
        if (attractorId == -1) setItemIds()

        // send messages from time to time
        if (chatDelay-- <= 0) {
            sayRandomLine()
            chatDelay = RandomFunction.random(200, 500)
        }

        // find what state the game is in
        state = when {
            session == null -> State.LOBBY
            session.isWaitingForNextRound -> State.FIND_PORTAL
            else -> {
                gameCompleted = true
                State.PLAYING
            }
        }

        // roll for a 2% chance the bot is useless this round
        if (session != null && session.currentAltarIndex != roundTracker) {
            roundTracker = session.currentAltarIndex
            forget()
            isAlchingThisRound = RandomFunction.random(100) < 2
        }

        // choose what to do
        when (state) {
            // loiter in lobby
            State.LOBBY -> { api.randomWalkTo(guildStartLoc, 4) }

            // go to next altar
            State.FIND_PORTAL -> {
                val portal = api.getNearestNode(NPCs.PORTAL_8019, false) ?: return
                api.interact(bot, portal, "enter")
            }

            // play game
            State.PLAYING -> {
                if (isAlchingThisRound) {
                    handleHighAlch()
                } else {
                    botAction(session!!)
                }
            }
        }
    }

    // ---------------------------------------------------------------------------
    // main bot logic for deciding what to do
    // ---------------------------------------------------------------------------

    private fun botAction(session: OrbProjSession) {
        val team = bot.getAttribute(OrbProjUtils.ATTR_GOP_TEAM, Team.NONE)
        if (team == Team.NONE || attractorId == -1) return
        val round = session.currentRound ?: return
        val zone = session.altarScoreZones[session.currentAltarIndex] ?: return
        val center = Location.create((zone.northEastX + zone.southWestX) / 2, (zone.southWestY + zone.northEastY) / 2, 0)

        // its own speed: a novice stands a while between orbs, a sharp player is on the next one at once
        if (pause > 0) { pause--; return }

        // on with the orb in hand until it is home, taken, or going nowhere
        val orb = target
        if (orb != null) {
            val holder = round.holder(orb)
            val out = orb in round.orbsOf(if (attracting) team else other(team))
            val here = orb.primary.location
            if (here != lastOrbLocation) { stuck = 0; lastOrbLocation = here } else if (bot.location == spot) stuck++
            val beaten = !attracting && here.getDistance(center) > 9
            if (out && !beaten && (holder == null || holder == bot) && stuck < 6 && age++ < 40) { work(orb, zone, round); return }
            forget()
            pause = competence.reaction.random() - 1
            return
        }

        // now and then it wanders off, builds a barrier or breaks one instead
        val action = RandomFunction.random(100)
        val slip = (competence.mistakeRate * 100).toInt()
        when {
            action < slip -> { api.walkTo(center.transform(RandomFunction.random(-4, 4), RandomFunction.random(-4, 4), 0)); pause = 3; return }
            action < slip + 3 && canBarrier -> { api.interact(bot, bot.inventory.get(bot.inventory.getSlot(Item(barrierGenId))), "make-barrier"); pause = 2; return }
            action < slip + 6 && canBarrier -> {
                val theirs = if (team == Team.GREEN) Scenery.BARRIER_38378 else Scenery.BARRIER_38377
                val barrier = api.getNearestNode(theirs, true)
                if (barrier != null && barrier.location.withinDistance(bot.location, 6)) { api.interact(bot, barrier, "destroy"); pause = 2; return }
            }
        }

        // an orb of its own that nobody has a wand on and no other bot is after; with none left, or by choice now and then,
        // the enemy orb nearest home, to send it away
        val claimed = session.participants.filter { it !== bot }.mapNotNull { TARGETS[it] }
        fun free(of: Team) = round.orbsOf(of).filter { round.holder(it) == null && it !in claimed }
        val mine = free(team).minByOrNull { it.primary.location.getDistance(bot.location) }
        // in the last 30 seconds a wand works on its own team's orbs alone
        val theirs = if (canRepel && session.ticksRemaining >= 50) free(other(team)).minByOrNull { it.primary.location.getDistance(center) } else null
        val pick = if (theirs != null && (mine == null || RandomFunction.random(100) < 15)) theirs else mine ?: return
        forget()
        target = pick
        TARGETS[bot] = pick
        attracting = pick.team == team
        spot = null
        work(pick, zone, round)
    }

    private fun other(team: Team) = if (team == Team.GREEN) Team.YELLOW else Team.GREEN

    private fun forget() { target = null; spot = null; stuck = 0; age = 0; lastOrbLocation = null; TARGETS.remove(bot) }

    /** To the place the wand moves [orb] the right way from, and the wand on it. */
    private fun work(orb: OrbProjRound.StackedOrb, zone: ZoneBorders, round: OrbProjRound) {
        equipWand(if (attracting) attractorId else repellerId)
        if (round.holder(orb) == bot && stuck == 0) return // it is on its way
        val stand = spot?.takeIf { stuck < 4 } ?: standFor(orb.primary.location, zone).also { spot = it }
        if (stand == null) { forget(); return }
        if (bot.location != stand) { api.walkTo(stand); if (stuck >= 4) stuck = 0; return }
        api.interact(bot, if (attracting) orb.attract else orb.repel, if (attracting) "attract" else "repel")
    }

    /**
     * Where to stand for the orb at [at]: the nearest tile, by the walk and the pull together, that it can be seen from and
     * that takes it over the altar's zone (an orb moves a tile a tick straight at the wand, corner to corner first), or for
     * an enemy orb the nearest tile that sends it off. A poor player settles for the altar's other side by eye.
     */
    private fun standFor(at: Location, zone: ZoneBorders): Location? {
        val cx = (zone.northEastX + zone.southWestX) / 2; val cy = (zone.southWestY + zone.northEastY) / 2
        if (attracting && RandomFunction.random(100) < competence.mistakeRate * 200) {
            val guess = Location.create(cx + Integer.signum(cx - at.x) * RandomFunction.random(3, 5), cy + Integer.signum(cy - at.y) * RandomFunction.random(3, 5), 0)
            if (RegionManager.isTeleportPermitted(guess)) return guess
        }
        var best: Location? = null
        var least = Int.MAX_VALUE
        for (x in cx - 8..cx + 8) for (y in cy - 8..cy + 8) {
            val stand = Location.create(x, y, 0)
            val walk = maxOf(abs(x - bot.location.x), abs(y - bot.location.y))
            if (walk >= least || stand == at || stand.getDistance(at) > 9 || !RegionManager.isTeleportPermitted(stand)) continue
            val pull = moves(at, stand, zone) ?: continue
            if (walk + pull >= least || !CombatSwingHandler.isProjectileClipped(NPC(orbShape, stand), NPC(orbShape, at), false)) continue
            best = stand; least = walk + pull
        }
        return best
    }

    /** Ticks for the orb at [from] to score (or, repelled, to be six tiles further off) with the wand at [stand]; null when it doesn't. */
    private fun moves(from: Location, stand: Location, zone: ZoneBorders): Int? {
        var at = from
        for (n in 1..14) {
            val way = if (attracting) 1 else -1
            val next = at.transform(way * Integer.signum(stand.x - at.x), way * Integer.signum(stand.y - at.y), 0)
            if (next == at || next == stand || !RegionManager.isTeleportPermitted(next)) return null
            if (zone.insideBorder(next)) return if (attracting) n else null
            at = next
            if (!attracting && n >= 4) return n
        }
        return null
    }

    // ---------------------------------------------------------------------------
    // helper functions, etc.
    // ---------------------------------------------------------------------------

    // send a chat message. 100 lines of bespoke artisanal text!
    private fun sayRandomLine() {
        val lines = listOf(
            "Go green team!",
            "Yellow FTW!",
            "Vief is my daddy.",
            "C'mon, work harder everyone.",
            "Don't let them score!",
            "Just grinding out tokens ig.",
            "O R B   I S   L O V E",
            "Can't wait for the nat altar",
            "Are we blind?! Deploy the barriers!",
            "I use arch btw",
            "Shit I just spilled cool ranch doritos all over my desk.",
            "I am recording this for youtube. Say hi!",
            "Do you even know how to play this game?",
            "Runecrafting is my favourite skill.",
            "Someone tell Thrumbo to join my team pls.",
            "Ugh I have so much homework to do.",
            "I can't believe I'm doing this bad.",
            "Gonna run some laws later.",
            "Guys I can't see my cat just hopped up.",
            "Gonna play some Halo 3 later.",
            "You just lost the game.",
            "Split this game 50:50 pls, I need the tokens.",
            "I just love the little rc sparkle sound.",
            "I died in the abyss last week :(",
            "Pwned",
            "My mom is gonna drive me to the mall later.",
            "What is your favourite runecrafting altar?",
            "Help I am trapped in this game.",
            "Can't wait until they add dungeoneering :)",
            "Wtfffff get out of my way noob",
            "My cousin's acc got hacked last week ._.",
            "I'm going to sell these runes to buy more spirit shards.",
            "A q p",
            "     W",
            "Yo I'm selling some ess in the ge, please buy it.",
            "Why does the rune ess mine look like ice cream?",
            "When is next star?",
            "Anyone know where last star dropped?",
            "Remember to get your penguins for the week, guys!",
            "Fishing in Catherby is such nostalgia.",
            "Man, New Year's Eve 2008 party was wild.",
            "You think they'll ever make a Halo 4?",
            "Go check the gitlab and do some testing!",
            "Hit me up on myspace.",
            "Just set up a geocities weblog last week",
            "So how long you all been playing this game?",
            "Buying gf",
            "So random xd",
            "Green team just stooooop a moment.",
            "It's killing me how bad you are at this game.",
            "Go back to Slayer, bruh. You plainly aren't smart enough for this game.",
            "Oops wc",
            "Join my clan chat!",
            "I have a picture of Andrew Gower hung up in my living room.",
            "I can't believe it's 2009 already",
            "Who wants to go gwd later?",
            "Nothing interesting happens.",
            "I've only got a few more minutes here so let's pick up the pace.",
            "I'm playing on the library computers!",
            "Anyone got a spare fish, my kitten needs feeding",
            "B sale",
            "Stop touching my orb!",
            "Just score the points, how hard can it be?",
            "Can't believe it takes so much ess to get 99 on this skill.",
            "Gonna go questing later.",
            "Brb the pizza rolls just warmed up",
            "I've never lost a game of orb proj!",
            "I am undefeated at this!",
            "69. Nice.",
            "Can't believe my grandma just friended me on facebook.",
            "The best summoning familiar is the Spirit Guthatrice. Any other opinion is wrong.",
            "What y'all drinking today. Baja Blast mtdew ftw.",
            ":D",
            "God save the queen.",
            "What monster would trade a cat for death runes????",
            "1v1 me deep wildy, bro.",
            "Gonna take my dog on a walk later.",
            "Reported",
            "You think they'll ever get wgs added to this game?",
            "Have you seen kpop demon hunters that shit is insane.",
            "Chop chop!",
            "Yum!",
            "New season of Game of Thrones coming out soon!",
            "What is even up with these orbs?",
            "When this game ends I'll just be banished back to the void :(",
            "Lets go play Castle Wars!",
            "Join my cc, it's where the cool kids hang out.",
            "Y2k was actually only 9 years ago.",
            "I swear if you put up another barrier there...",
            "Git gud",
            "Ugh",
            "Acantha could really just lighten up, you know.",
            "Press F to pay respects.",
            "I spend all my tokens on mind talismans. I'm hoping it makes me smarter.",
            "That is some sick drip you got on.",
            "Wake me up when this round is over. I just want those tokens.",
            "Someone pls lend me sgs.",
            "Abyssal Whip is overrated.",
            "Dark Mystic? More like Dank Mystic.",
            "So how many cats do you all have?",
            "I'm alive! I'm aliiiiive!!!!!!!!11",
        )
        api.sendChat(lines.random())
    }

    // sets equipment IDs based on the team. used to swap wands and create barriers
    private fun setItemIds() {
        val team = bot.getAttribute(OrbProjUtils.ATTR_GOP_TEAM, Team.NONE)
        if (team == Team.GREEN) {
            attractorId  = Items.GREEN_ATTRACTOR_13645
            repellerId   = Items.GREEN_REPELLER_13646
            barrierGenId = Items.GREEN_BARRIER_GENERATOR_13647
        } else if (team == Team.YELLOW) {
            attractorId  = Items.YELLOW_ATTRACTOR_13643
            repellerId   = Items.YELLOW_REPELLER_13644
            barrierGenId = Items.YELLOW_BARRIER_GENERATOR_13648
        }
    }

    // makes sure the correct wand is equipped for the action
    private fun equipWand(wantedId: Int) {
        replaceSlot(bot, EquipmentSlot.WEAPON.ordinal, Item(wantedId), container = Container.EQUIPMENT)
    }

    // sometimes the bot just wants to afk the game and alch
    private fun handleHighAlch() {
        bot.visualize(Animation(ALCH_ANIM), Graphics(ALCH_GFX))
        // random excuse
        if (RandomFunction.random(15) == 0) {
            val excuses = listOf(
                "Hold on I gotta alch these bows.",
                "Lag",
                "One sec mom is calling me.",
                "Brb",
                "You guys got this!",
                "Hold on",
                "Y'all got this round for me."
            )
            api.sendChat(excuses.random())
        }
        alchActionDelay = 6
    }

    override fun newInstance(): Script = OrbProjBot()

    // states the bot can have
    internal enum class State {
        LOBBY,
        FIND_PORTAL,
        PLAYING
    }

    companion object {
        var gameTerminated = false

        /** The orb each bot is after: two on a side don't run for the same one. */
        private val TARGETS = java.util.WeakHashMap<Player, OrbProjRound.StackedOrb>()
        private const val orbShape = NPCs.GREEN_ORB_8026
        const val ALCH_ANIM = 713
        const val ALCH_GFX = 113

        // makes a new bot
        fun newBot(team: Team, competence: Competence = Competence.roll(), combat: Int? = null, runecrafting: Int = 99){
            val bot = spawn(guildStartLoc, competence, combat, runecrafting)
            OrbProjLobby.joinLobby(bot, team)
        }

        // various outfits. possible that some bots might not roll the stats to use them all
        private val botOutfits = listOf(
            intArrayOf(Items.MYSTIC_ROBE_BOTTOM_4104, Items.MYSTIC_ROBE_TOP_4101, Items.MYSTIC_BOOTS_4107, Items.MYSTIC_GLOVES_4105, Items.MAGIC_CAPE_9762), // dark mystic robes
            intArrayOf(Items.MYSTIC_ROBE_BOTTOM_4093, Items.MYSTIC_ROBE_TOP_4091, Items.MYSTIC_BOOTS_4097, Items.MYSTIC_GLOVES_4095, Items.MAGIC_CAPET_9763), // light mystic robes
            intArrayOf(Items.MYSTIC_ROBE_BOTTOM_4113, Items.MYSTIC_ROBE_TOP_4111, Items.MYSTIC_BOOTS_4117, Items.MYSTIC_GLOVES_4115, Items.MAGIC_CAPE_9762), // white mystic robes
            intArrayOf(Items.MONKS_ROBE_542, Items.MONKS_ROBE_544, Items.HOLY_SYMBOL_1718), // monk
            intArrayOf(Items.WIZARD_ROBE_577, Items.BLUE_SKIRT_1011, Items.CAPE_1007, Items.WIZARD_BOOTS_2579, Items.CHAOS_GAUNTLETS_777), // blue wizard
            intArrayOf(Items.PRIEST_GOWN_426, Items.PRIEST_GOWN_428, Items.LEATHER_GLOVES_1059, Items.LEATHER_BOOTS_1061, Items.CAPE_1019),
            intArrayOf(Items.RUNECRAFTER_ROBE_13614, Items.RUNECRAFTER_SKIRT_13617, Items.RUNECRAFTER_GLOVES_13618, Items.RUNECRAFT_CAPE_9765), // yellow runecrafter robes
            intArrayOf(Items.RUNECRAFTER_ROBE_13619, Items.RUNECRAFTER_SKIRT_13622, Items.RUNECRAFTER_GLOVES_13623, Items.RUNECRAFT_CAPET_9766), // yellow runecrafter robes
            intArrayOf(Items.GHOSTLY_ROBE_6107, Items.GHOSTLY_ROBE_6108, Items.GHOSTLY_BOOTS_6106, Items.GHOSTLY_GLOVES_6110, Items.GHOSTLY_CLOAK_6111), // ghostly robes
            intArrayOf(Items.SPLITBARK_BODY_3387, Items.SPLITBARK_LEGS_3389, Items.SPLITBARK_BOOTS_3393, Items.SPLITBARK_GAUNTLETS_3391, Items.TEAM_15_CAPE_4343), // splitbark
            intArrayOf(Items.LUNAR_AMULET_9102, Items.LUNAR_BOOTS_9100, Items.LUNAR_CAPE_9101, Items.LUNAR_GLOVES_9099, Items.LUNAR_LEGS_9098, Items.LUNAR_TORSO_9097), // lunar
            intArrayOf(Items.WIZARD_ROBE_G_7390, Items.BLUE_SKIRT_G_7386, Items.BOOTS_OF_LIGHTNESS_88, Items.CAPE_OF_LEGENDS_1052), // wizard g
            intArrayOf(Items.ZURIELS_ROBE_BOTTOM_13861, Items.ZURIELS_ROBE_TOP_13858, Items.AMULET_OF_FURY_6585), // zuriel
            intArrayOf(Items.BRONZE_PLATEBODY_1117, Items.BRONZE_PLATELEGS_1075, Items.BRONZE_BOOTS_4119, Items.CAPE_1027), // bronze armor lol
            intArrayOf(Items.THIRD_AGE_AMULET_10344, Items.THIRD_AGE_ROBE_10340, Items.THIRD_AGE_ROBE_TOP_10338, Items.DRAGON_BOOTS_11732, Items.ADAMANT_GAUNTLETS_13000, Items.SLAYER_CAPE_9786), // 3a mage
            intArrayOf(Items.ENCHANTED_ROBE_7398, Items.ENCHANTED_TOP_7399, Items.ICE_GLOVES_1580, Items.AMULET_OF_MAGIC_1727), // enchanted
            intArrayOf(Items.AHRIMS_ROBESKIRT_4714, Items.AHRIMS_ROBETOP_4712, Items.AMULET_OF_ACCURACY_1478), // ahrim
            intArrayOf(Items.SHADE_ROBE_546, Items.SHADE_ROBE_548, Items.AMULET_OF_MAGICT_10366), // shade robes
        )

        fun spawn(loc: Location, competence: Competence = Competence.roll(), combat: Int? = null, runecrafting: Int = 99) : AIPlayer {
            // create the bot
            val bot = AIPBuilder.create(loc)
            bot.isHighPriority = true

            // create the script
            val script = OrbProjBot()

            // set script skills: about the person's own, the guild's Runecrafting at least
            script.competence = competence
            script.skills.putAll(Levels.combat(combat?.let { Levels.centreFor(it) } ?: RandomFunction.random(10, 99)))
            script.skills[Skills.RUNECRAFTING] = Levels.around(runecrafting, 15).coerceAtLeast(50)

            // set script equipment
            val outfit = botOutfits.random()
            for (itemId in outfit) {
                script.equipment.add(Item(itemId))
            }

            // put the bot in the bot constructor
            GeneralBotCreator(script, bot)

            // return the bot so we can record all its personal info and sell ads based on the data (actually just to de-register the bot later)
            return bot
        }
    }
}