package platform.bots

import core.game.node.entity.player.Player
import platform.live.Live
import core.game.node.entity.skill.Skills
import core.game.world.GameWorld
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.net.packet.PacketRepository
import core.net.packet.context.ContactContext
import core.net.packet.context.MessageContext
import core.net.packet.out.CommunicationMessage
import core.net.packet.out.ContactPackets
import platform.bots.minigames.BotBudget
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.random.Random

/**
 * Bots answer (rule A4). A scripted bot (any [MinigameBot]: the minigames' players and crowds, the
 * world's residents) answers a person who speaks to it:
 * - in public chat: a line with its name in it, a greeting from someone within two tiles facing it (or beside it), or
 *   one of a small table of things people ask ([Intent]: trade?, buying?, selling?, what level, where is X, gl, gf, ty,
 *   noob, team?, duel?) from someone close;
 * - a private message to it, from the same table (and a bot added as a friend shows online while it is logged in);
 * - a line in a clan chat it is in.
 * The answer comes a few ticks later (longer for a longer line), fits what the bot is doing, holds and is (its stock,
 * its levels, where it stands), is never the line it said last, and is spelt a little differently each time. One bot
 * answers a line; a bot answers at most once every [BOT_GAP] ticks and all of them at most [BURST] times in
 * [BURST_TICKS], so a crowd doesn't echo. Lines come from tables and templates here: nothing is generated.
 */
object BotTalk {
    const val SELF = "bot:self"
    const val HOME = "bot:home"
    const val BOT_GAP = 8
    const val BURST = 4
    const val BURST_TICKS = 10

    enum class Intent { WHERE, LEVEL, SELLING, BUYING, TRADE, DUEL, TEAM, NOOB, GF, GL, TY, GREET, NAME }
    enum class Channel { PUBLIC, PRIVATE, CLAN }

    private val PATTERNS = listOf(
        Intent.WHERE to Regex("""\b(?:where(?:'?s| is| are| r)?|how do (?:i|u|you) get to|which way (?:is|to)) (?:the |a )?([a-z' ]{2,24}?)\s*\??$"""),
        Intent.LEVEL to Regex("""\b(?:what(?:'?s| is)?|wats|whats) (?:ur |your |u )?(?:\w+ )?(?:lvl|level|cmb|combat)\b|\b(?:lvl|level|cmb)\s*\?"""),
        Intent.SELLING to Regex("""\bselling\s*\?|what(?:'?s| r| are)? ?(?:u|you) sell|\b(?:u|you) selling\b|\bwhat.* for sale\b|\bwts\s*\?"""),
        Intent.BUYING to Regex("""\bbuying\s*\?|what(?:'?s| r| are)? ?(?:u|you) buy|\b(?:u|you) buying\b|\bwtb\s*\?"""),
        Intent.TRADE to Regex("""\btrade\s*\?|^trade(?: me)?$|\b(?:wanna|want to|can (?:i|we|u)) trade\b"""),
        Intent.DUEL to Regex("""\bduel\s*\?|^duel(?: me)?$|\bwanna duel\b|\bfight me\b|\b1v1\s*\?"""),
        Intent.TEAM to Regex("""\bteam\s*\?|\bteam up\b|\bwanna team\b"""),
        Intent.NOOB to Regex("""\b(?:noob|nub|n00b|newb|nab)s?\b"""),
        Intent.GF to Regex("""\b(?:gf|gg|ggs|good fight)\b"""),
        Intent.GL to Regex("""\b(?:gl|good luck)\b"""),
        Intent.TY to Regex("""\b(?:ty|tyvm|thx|thanks|thank you|cheers)\b"""),
        Intent.GREET to Regex("""^(?:hi|hey|hello|yo|sup|hiya|heya|hai|hey there|hi there|wassup|whats up|what's up|hi all|hey all)\b"""),
    )

    fun intent(text: String): Intent? { val t = text.lowercase().trim(); return PATTERNS.firstOrNull { it.second.containsMatchIn(t) }?.first }

    /** Places people ask the way to: names, and a tile at each. */
    private class Place(val x: Int, val y: Int, vararg val names: String)
    private val PLACES = listOf(
        Place(3164, 3487, "ge", "grand exchange", "g e"), Place(3212, 3428, "varrock", "varock"), Place(3222, 3218, "lumbridge", "lumby", "lumb"),
        Place(3093, 3244, "draynor"), Place(2965, 3380, "falador", "fally"), Place(3093, 3493, "edgeville", "edge"), Place(3293, 3174, "al kharid", "al-kharid", "alkharid"),
        Place(3316, 3235, "duel arena"), Place(3082, 3420, "barbarian village", "barb village"), Place(3100, 3525, "wilderness", "wildy", "wild"),
        Place(2442, 3090, "castle wars", "cw"), Place(2757, 3478, "camelot", "seers"), Place(2809, 3436, "catherby"), Place(2662, 3305, "ardougne", "ardy"),
        Place(3023, 3208, "port sarim", "sarim"), Place(2957, 3214, "rimmington"), Place(2895, 3455, "taverley", "tav"), Place(3271, 3684, "clan wars"),
        Place(3160, 3680, "bounty hunter", "bh"), Place(3253, 3420, "varrock east bank", "east bank"), Place(3185, 3436, "varrock west bank", "west bank"),
    )
    private val BANKS = listOf(Place(3185, 3436), Place(3253, 3420), Place(3208, 3220), Place(3093, 3244), Place(3013, 3355), Place(2946, 3368), Place(3094, 3491), Place(3269, 3167), Place(3164, 3487))

    // ---- who is a bot -----------------------------------------------------------------------------------------------

    private val byName = ConcurrentHashMap<String, MinigameBot>()

    /** A bot has logged in at [home] (its controller's key). */
    fun register(bot: MinigameBot, home: String) {
        bot.player.setAttribute(SELF, bot)
        bot.player.setAttribute(HOME, home)
        byName[Live.key(bot.name)] = bot
    }

    /** A bot has logged out: it leaves people's friend lists' online column. */
    fun unregister(bot: MinigameBot) {
        if (byName.remove(Live.key(bot.name)) == null) return
        for (p in Repository.players) {
            if (p == null || p.isArtificial || !p.isActive) continue
            val c = p.communication.contacts[Live.key(bot.name)] ?: continue
            c.worldId = 0
            PacketRepository.send(ContactPackets::class.java, ContactContext(p, Live.key(bot.name), 0))
        }
    }

    fun of(p: Player?): MinigameBot? = p?.getAttribute(SELF, null as MinigameBot?)
    fun named(name: String): MinigameBot? = byName[Live.key(name)]?.takeIf { it.player.isActive }
    /** A bot of this name is logged in (the friend list's online column). */
    @JvmStatic fun online(name: String): Boolean = named(name) != null

    // ---- hearing ----------------------------------------------------------------------------------------------------

    /** A person's public chat line. */
    @JvmStatic
    fun heard(speaker: Player, text: String) {
        if (speaker.isArtificial || byName.isEmpty()) return
        val near = RegionManager.getLocalPlayers(speaker.location, 10).mapNotNull { if (it.isArtificial && it.isActive) of(it) else null }
        if (near.isEmpty()) return
        val t = text.lowercase().trim()
        fun gap(b: MinigameBot) = maxOf(abs(b.player.location.x - speaker.location.x), abs(b.player.location.y - speaker.location.y))
        for (b in near) if (gap(b) <= 5) BotTrade.mentioned(b, t)
        val called = near.filter { calls(it, t) }.minByOrNull { gap(it) }
        val intent = intent(t)
        val bot = called ?: when (intent) {
            null -> null
            Intent.GREET -> near.filter { gap(it) <= 1 || (gap(it) <= 2 && facing(speaker, it)) }.minByOrNull { gap(it) }
            Intent.GL, Intent.GF, Intent.TY, Intent.NOOB -> near.filter { gap(it) <= 5 }.minByOrNull { gap(it) }?.takeIf { Random.nextInt(3) != 0 }
            Intent.TRADE, Intent.SELLING, Intent.BUYING -> near.filter { gap(it) <= 5 && BotTrade.trader(it) }.minByOrNull { gap(it) } ?: near.filter { gap(it) <= 3 }.minByOrNull { gap(it) }
            else -> near.filter { gap(it) <= 4 }.minByOrNull { gap(it) }
        } ?: return
        answer(bot, speaker, intent ?: Intent.NAME, t, Channel.PUBLIC)
    }

    /** A person's private message to [to]. */
    @JvmStatic
    fun pm(speaker: Player, to: String, text: String) {
        if (speaker.isArtificial) return
        val bot = named(to) ?: return
        answer(bot, speaker, intent(text) ?: Intent.NAME, text.lowercase().trim(), Channel.PRIVATE)
    }

    /** A person's line in their clan chat: a bot in it that is named answers, or one of them now and then. */
    @JvmStatic
    fun clan(speaker: Player, text: String) {
        if (speaker.isArtificial) return
        val repo = speaker.communication.clan ?: return
        val bots = repo.players.mapNotNull { e -> e.player?.takeIf { it.isArtificial && it.isActive && it.communication.clan === repo }?.let { of(it) } }
        if (bots.isEmpty()) return
        val t = text.lowercase().trim()
        val intent = intent(t)
        val bot = bots.firstOrNull { calls(it, t) } ?: bots.random().takeIf { Random.nextInt(100) < (if (intent != null) 60 else 15) } ?: return
        answer(bot, speaker, intent ?: Intent.NAME, t, Channel.CLAN)
    }

    /** A person added [name] to their friend list: a bot of that name shows online at once. */
    @JvmStatic
    fun friended(player: Player, name: String) {
        if (named(name) == null) return
        val world = GameWorld.settings?.worldId ?: return
        val contact = player.communication.contacts[name] ?: player.communication.contacts[Live.key(name)] ?: return
        contact.worldId = world
        PacketRepository.send(ContactPackets::class.java, ContactContext(player, name, world))
    }

    /** The line has the bot's name in it: all of it, or its first word when that is four letters or more. */
    private fun calls(bot: MinigameBot, t: String): Boolean {
        val name = bot.name.lowercase()
        if (t.contains(name)) return true
        val first = name.substringBefore(' ').trimEnd { it.isDigit() }
        return first.length >= 4 && Regex("""\b${Regex.escape(first)}\b""").containsMatchIn(t)
    }

    private fun facing(speaker: Player, bot: MinigameBot): Boolean {
        val d = speaker.direction ?: return false
        return d.stepX * (bot.player.location.x - speaker.location.x) + d.stepY * (bot.player.location.y - speaker.location.y) > 0
    }

    // ---- answering --------------------------------------------------------------------------------------------------

    private class Pending(val bot: MinigameBot, val to: Player, val text: String, val at: Int, val channel: Channel)
    private val pending = ArrayList<Pending>()
    private val recent = ArrayDeque<Int>()

    /** Queues [bot]'s answer, if it and the crowd haven't just spoken. True when one was queued. */
    fun answer(bot: MinigameBot, speaker: Player, intent: Intent, text: String, channel: Channel): Boolean {
        val now = GameWorld.ticks
        if (now < (bot.memory["talk:next"] as? Int ?: 0)) return false
        while (recent.isNotEmpty() && now - recent.first() >= BURST_TICKS) recent.removeFirst()
        if (recent.size >= BURST) return false
        if (pending.any { it.to === speaker && it.channel == channel }) return false
        val last = bot.memory["talk:last"] as? String
        val pool = lines(bot, speaker, intent, text)
        val line = spell(pool.filter { it != last }.randomOrNull() ?: return false, bot.profile.competence)
        bot.memory["talk:last"] = pool.firstOrNull { spell(it, null) == spell(line, null) } ?: line
        bot.memory["talk:next"] = now + BOT_GAP
        recent.addLast(now)
        pending.add(Pending(bot, speaker, line.take(80), now + Random.nextInt(2, 5) + line.length / 12, channel))
        return true
    }

    /** Once a tick: the answers whose typing time is up are said. */
    fun tick() {
        if (pending.isEmpty()) return
        val now = GameWorld.ticks
        val due = pending.filter { now >= it.at }
        pending.removeAll(due)
        for (a in due) {
            if (!a.bot.player.isActive || !a.to.isActive) continue
            when (a.channel) {
                Channel.PUBLIC -> { if (!a.bot.fighting() && !a.bot.player.walkingQueue.isMoving) a.bot.player.faceLocation(a.to.location); a.bot.say(a.text) }
                Channel.PRIVATE -> PacketRepository.send(CommunicationMessage::class.java, MessageContext(a.to, Live.key(a.bot.name), 0, MessageContext.RECIEVE_MESSAGE, a.text))
                Channel.CLAN -> a.bot.player.communication.clan?.let { repo ->
                    for (e in repo.players) e.player?.takeIf { !it.isArtificial }?.let { PacketRepository.send(CommunicationMessage::class.java, MessageContext(it, a.bot.player, MessageContext.CLAN_MESSAGE, a.text)) }
                }
            }
        }
    }

    /** Answers waiting to be said. */
    fun queued(): Int = pending.size

    /** Tests: nothing queued, nobody rate-limited. */
    fun reset() { pending.clear(); recent.clear() }

    /** What the bot could say to this, given what it is doing and holds. */
    fun lines(bot: MinigameBot, speaker: Player, intent: Intent, text: String): List<String> {
        val busy = bot.fighting()
        val who = speaker.username.substringBefore(' ').lowercase()
        return when (intent) {
            Intent.GREET -> if (busy) listOf("hey, bit busy", "hi, 1 sec", "yo, fighting") else listOf("hi", "hey", "hello", "yo", "heya", "hi $who", "hey $who", "sup")
            Intent.NAME -> if (busy) listOf("sec", "busy", "1 sec") else listOf("?", "yeah?", "sup", "what", "hm?", "yes?")
            Intent.GL -> listOf("ty u too", "thx gl", "gl", "u too", "cheers gl")
            Intent.GF -> listOf("gf", "gf m8", "ggs", "gf :)", "good fight")
            Intent.TY -> listOf("np", "no prob", "yw", "np m8", "anytime")
            Intent.NOOB -> listOf("lol ok", "says u", "ok m8", "haha", "if u say so", "lol")
            Intent.TEAM -> if (bot.player.getAttribute(HOME, "") in TEAM_GAMES) listOf("if ur on my side yeah", "sure", "k", "yeah ok") else listOf("solo atm", "nah im good", "not rn sry")
            Intent.DUEL -> if (bot.player.getAttribute(HOME, "") == "duel") listOf("challenge me", "send a challenge", "sure, challenge me") else listOf("not here", "duel arena m8", "nah", "not rn")
            Intent.LEVEL -> level(bot, text)
            Intent.WHERE -> where(bot, text)
            Intent.TRADE -> when {
                !BotTrade.trader(bot) || busy -> listOf("not trading rn", "nah sry", "cant atm")
                BotBudget.TRADE.left <= 0 -> listOf("im broke atm", "broke atm sry")
                else -> listOf("sure trade me", "yeah send a trade", "ok trade me", "k, trade") + (BotTrade.pitch(bot, false)?.let { listOf("sure, got $it") } ?: emptyList())
            }
            Intent.SELLING -> BotTrade.pitch(bot, false)?.takeIf { !busy }?.let { listOf(it, "selling $it", "got $it") } ?: listOf("nothing atm", "not selling", "nah nothing")
            Intent.BUYING -> BotTrade.pitch(bot, true)?.takeIf { !busy }?.let { listOf(it, "buying $it", "ill take $it") } ?: listOf("not buying atm", "nah", "nothing rn")
        }
    }

    private val TEAM_GAMES = setOf("cw", "sc", "clanwars", "bh", "sw", "ft", "temple")

    private fun level(bot: MinigameBot, text: String): List<String> {
        val skill = Skills.SKILL_NAME.indices.firstOrNull { s -> text.contains(Skills.SKILL_NAME[s].lowercase()) || SHORT[s]?.let { Regex("""\b$it\b""").containsMatchIn(text) } == true }
        if (skill != null) { val lv = bot.player.skills.getStaticLevel(skill); val n = (SHORT[skill] ?: Skills.SKILL_NAME[skill].lowercase()); return listOf("$lv $n", "$n $lv", "$lv") }
        val cmb = bot.player.properties.currentCombatLevel
        val best = bot.profile.levels.maxByOrNull { it.value }
        return listOf("$cmb cmb", "cmb $cmb", "lvl $cmb", "$cmb") + (best?.takeIf { it.value >= 30 }?.let { listOf("$cmb, ${it.value} ${SHORT[it.key] ?: Skills.SKILL_NAME[it.key].lowercase()}") } ?: emptyList())
    }

    private val SHORT = mapOf(Skills.ATTACK to "att", Skills.STRENGTH to "str", Skills.DEFENCE to "def", Skills.HITPOINTS to "hp", Skills.RANGE to "range", Skills.MAGIC to "mage",
        Skills.WOODCUTTING to "wc", Skills.FISHING to "fishing", Skills.MINING to "mining", Skills.PRAYER to "prayer")

    private fun where(bot: MinigameBot, text: String): List<String> {
        val asked = PATTERNS.first { it.first == Intent.WHERE }.second.find(text)?.groupValues?.get(1)?.trim() ?: return listOf("where what?")
        val here = bot.player.location
        val place = (if (asked == "bank" || asked == "nearest bank") BANKS.minByOrNull { abs(it.x - here.x) + abs(it.y - here.y) }
            else PLACES.firstOrNull { p -> p.names.any { it == asked } } ?: PLACES.firstOrNull { p -> p.names.any { it.length >= 4 && asked.contains(it) } })
            ?: return listOf("dunno sry", "no idea", "not sure m8", "dunno")
        // underground, upstairs or inside a game's own copy (DynamicRegion: west or east of the map, so not by x): it can't
        // point the way from here
        if (here.z != 0 || here.y > 4000 || here.region is core.game.world.map.build.DynamicRegion) return listOf("dunno from in here", "not from here, ask outside")
        val dx = place.x - here.x; val dy = place.y - here.y
        val far = maxOf(abs(dx), abs(dy))
        if (far < 15) return listOf("right here", "ur at it", "this is it lol")
        val ns = if (abs(dy) * 2 >= abs(dx)) (if (dy > 0) "north" else "south") else ""
        val ew = if (abs(dx) * 2 >= abs(dy)) (if (dx > 0) "east" else "west") else ""
        val dir = listOf(ns, ew).filter { it.isNotEmpty() }.joinToString(" ")
        return when {
            far < 60 -> listOf("just $dir of here", "$dir, close", "$dir a bit")
            far < 250 -> listOf("$dir of here", "head $dir", "$dir, bit of a walk")
            else -> listOf("way $dir", "$dir, long walk", "far $dir of here, tele if u can")
        }
    }

    /** The same line as different people type it: a capital, a stretched letter, a "lol", "you" for "u". [by] null gives the plain line. */
    fun spell(line: String, by: Competence?): String {
        if (by == null) return line.lowercase().trimEnd('!', '.').replace(Regex("(.)\\1+$"), "$1").removeSuffix(" lol").replace("you", "u")
        var s = line
        when (Random.nextInt(10)) {
            0 -> if (s.last().isLetter() && s.length <= 6) s += s.last()
            1 -> if (by == Competence.NOVICE || by == Competence.AVERAGE) s += " lol"
            2, 3 -> if (by == Competence.SKILLED || by == Competence.ELITE) s = s.replaceFirstChar { it.uppercase() }
            4 -> s = s.replace(Regex("\\bu\\b"), "you").replace(Regex("\\bur\\b"), "your")
            5 -> if (s.last().isLetter()) s += if (Random.nextBoolean()) "." else "!"
        }
        return s
    }
}
