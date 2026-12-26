package platform.bots.minigames.clanwars

import content.skill.summoning.SummoningScroll
import content.skill.summoning.FamiliarSpecial
import content.minigame.clanwars.CWChallengeOption
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsSetup
import core.ServerConstants
import core.api.addDialogueAction
import core.api.sendDialogueOptions
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.net.packet.PacketRepository
import core.net.packet.context.MessageContext
import core.net.packet.out.CommunicationMessage
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Crowd
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix
import platform.bots.minigames.Scan
import platform.bots.minigames.Footwork
import platform.bots.minigames.Tactics
import platform.bots.minigames.pick
import java.util.WeakHashMap
import kotlin.random.Random

/** Clan Wars roles. */
enum class CwarRole {
    /** a bot clan's owner: challenges other clans, accepts a challenge, gathers the clan, calls the pile, leads the charge */
    LEADER,
    /** into the thick of it: the nearest enemy */
    BRAWLER,
    /** picks off the weakest enemy in reach */
    PICKER,
    /** stays with the leader and fights whoever fights it */
    GUARD,
    /** no clan: the hall's crowd (see [Crowd]) */
    CROWD,
}

/** What a clan member fights with. */
enum class CwarKit { MELEE, RANGED, MAGE }

/** How a clan's members are built and dressed. */
enum class CwarBuild {
    /** levels around the clan's centres, the best gear they allow */
    MAIN,
    /** 1 Defence: a scimitar or a magic shortbow, robes and chaps */
    PURE,
    /** free-to-play kit: rune, maple shortbows and green d'hide, wizard robes; no specials, no familiars */
    F2P,
}

/**
 * A bot clan as the table has it: its [name] (the clan chat's), how many it keeps in the hall ([size]), the level its
 * members' combat skills are rolled around ([centres]; combat level comes out about 1.23 times that), how many are
 * [maxed] (the leader first), how many carry a [familiars], and the share (of 100) who range or mage ([casters]).
 */
class ClanSpec(val name: String, val size: Int, val centres: IntRange, val maxed: Int, val familiars: Int, val casters: Int, val build: CwarBuild)

/** One bot clan in the hall: everything that is the clan's own (rule M3: nothing here is the world's). */
class BotClan(val spec: ClanSpec) {
    /** its clan chat, owned by its leader */
    var repo: ClanRepository? = null
    var leader: MinigameBot? = null
    /** the tick its leader last challenged a person */
    var lastChallenge = -1000
    /** the tick from which it is ready to war another bot clan */
    var nextWar = 0
    /** the bot clan it has challenged aloud, and the tick that war begins unless a person's challenge came first */
    var challenging: BotClan? = null
    var declareAt = 0
    /** the war it is in, as last seen, and the tick it was first seen */
    var war: ClanWarsActivityPlugin? = null
    var warSince = 0
    /** the enemy its leader last called, while the call stands */
    val pile: Player? get() = repo?.let { r -> war?.let { w -> ClanWarsBots.call(w, w.clans.indexOfFirst { it === r }) } }
    /** what has been said once in this war */
    val said = HashSet<String>()
}

/**
 * Clan Wars bots: several bot clans in the Challenge Hall ([TABLE]: a twenty-man main clan, a five-man pure clan, a
 * mid-level clan, a low-level free-to-play clan and a clan of mages and rangers), each a [BotClan] with its own leader,
 * clan chat, size and levels (the free-to-play clan is the one a beginner can war), and around them a crowd ([Crowd], `minigame_bots_clanwars_crowd`) of clanless players who
 * stand about the hall and its doors, run to the banker, chat, advertise and trade.
 *
 * A person can war any clan that is not in a war: a challenge to any member goes to its leader ([answerer]), who takes
 * it up within a few seconds by challenging back; a clan in a war says so ([intercept]). The person picks the arena,
 * the rule and the size, and the bot clan fields that many, its best first ([field]); the person's side is made up to
 * the same number by bots from the crowd and from idle clans who join the person's clan chat for the war ([evenUp]),
 * if it lets anyone in, each of them the match of one the other clan fields ([fitted]). A person with no clan who challenges a clan member is offered a place in that clan's chat for
 * its next war. Leaders also challenge clan captains in the hall, and when no person is asking, two idle clans war each
 * other every few minutes ([botWars]). In a war the leader gathers the clan, calls the charge when the wall falls and
 * calls targets in clan chat; members pile them until the call runs out ([call]). On a person's side the call is whoever
 * the person is on. Wars are safe, so gear comes back untouched.
 */
object ClanWarsBots : PopulationController("clanwars") {
    override val spawnArea = ZoneBorders(3265, 3676, 3278, 3692)
    private val HALL = ClanWarsChallengeRoom.clanWarsChallengeRoomBorders
    private const val PORTAL = 28213
    private val NEAR = ZoneBorders(3250, 3660, 3295, 3710)
    /** members a clan has in the hall before it wars anyone */
    const val GATHERED = 3

    /** The clans, in the order they fill when the population (`minigame_bots_clanwars`) is short of the whole table. */
    val TABLE = listOf(
        ClanSpec("Dark Legion", 20, 84..94, maxed = 3, familiars = 3, casters = 30, build = CwarBuild.MAIN),
        ClanSpec("Pure Ownage", 5, 0..0, maxed = 0, familiars = 0, casters = 40, build = CwarBuild.PURE),
        ClanSpec("Midlvl Mafia", 10, 60..78, maxed = 0, familiars = 1, casters = 30, build = CwarBuild.MAIN),
        ClanSpec("F2P Warlords", 8, 28..48, maxed = 0, familiars = 0, casters = 25, build = CwarBuild.F2P),
        ClanSpec("Barrage Inc", 8, 76..90, maxed = 0, familiars = 1, casters = 90, build = CwarBuild.MAIN),
    )
    val clans = TABLE.map { BotClan(it) }

    /** seconds a clan rests between wars with other bot clans, and a bot-only war's longest (tests shorten them) */
    var botWarEverySeconds = 120..300
    var botWarMaxSeconds = 600

    val ROLES = RoleMix(listOf(CwarRole.BRAWLER to 45, CwarRole.PICKER to 30, CwarRole.GUARD to 25))

    /** the familiars carried, strongest first, by the Summoning level they need */
    private val FAMILIARS = listOf(99 to 12790, 95 to 12822, 4 to 12043) // steel titan, iron titan, dreadfowl
    private val EMOTES = intArrayOf(855, 858, 861, 862, 863, 866)
    private val LINES = listOf("anyone up for a war?", "gl all", "who's next?", "we need more mages",
        "ffa after?", "brb banking", "nice gear", "lol", "rematch anyone?", "ready when you are", "wall's coming down soon", "classic or plateau?")

    /** the hall's crowd: inside the hall and about its doors; the bank is the banker walking about the hall */
    val crowd = Crowd(Location(3271, 3684, 0), { List(6) { spawnArea.randomWalkableLoc } + List(4) { NEAR.randomWalkableLoc } }, Location(3271, 3684, 0),
        chat = listOf("anyone up for a war?", "who's warring today?", "classic or plateau?", "need a clan", "lol", "gl all",
            "what clan is that?", "that clan is huge", "anyone know a pure clan?", "my clan is offline", "is the wall down yet?",
            "safe wars are the best", "ffa portal anyone?", "how do you challenge?", "nice cape", "our clan won 3 in a row",
            "brb bank", "watching the war", "wars at 8?", "i need mages for wars"),
        adverts = listOf("Clan recruiting! 80+ cmb, join cc", "Pure clan recruiting, join cc", "Mid level clan, all welcome, cc",
            "F2p clan looking for members", "War anyone? 10v10 classic", "Looking for a clan, 90+ cmb", "Anyone warring tonight?",
            "Rematch on plateau, who's in?", "Skill clan recruiting, join cc", "Need 3 more for our war, cc"))

    override fun population() = MinigameBots.count(key) + Crowd.size("clanwars_crowd", 20)

    /** the clan and kit of the bot being logged in, from [newProfile] to [dress] */
    private var joining: Pair<BotClan, CwarKit>? = null
    /** familiar specials the bots have cast (for the record, and tests) */
    var specialsCast = 0

    private fun ticks(seconds: Int) = (seconds * 1000L / ServerConstants.TICK_MS).toInt()

    /** The bot clan whose chat [repo] is. */
    fun clanOf(repo: ClanRepository?): BotClan? = if (repo == null) null else clans.firstOrNull { it.repo === repo }

    /** [clan]'s own members (wherever they are fighting this minute). */
    fun members(clan: BotClan) = bots.filter { it.side === clan && !it.retiring }

    private fun mercenary(bot: MinigameBot) = bot.memory["mercenary"] == true

    private fun combat(bot: MinigameBot) = bot.player.properties.currentCombatLevel

    override fun peopleAround() = people().any { NEAR.insideBorder(it) || it.communication.clan?.clanWar is ClanWarsActivityPlugin }

    override fun newProfile(): BotProfile {
        joining = null
        var left = MinigameBots.count(key)
        for (c in clans) {
            val quota = minOf(c.spec.size, left)
            // a clan of one or two is no clan: what is left of a short population stands in the crowd
            if (quota < minOf(GATHERED, c.spec.size)) break
            left -= quota
            val have = members(c)
            if (have.size < quota) return memberProfile(c, have)
        }
        val levels = HashMap(Levels.combat(Random.nextInt(20, 99), 10))
        return BotProfile(CwarRole.CROWD.name, levels, Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.0, Competence.roll())
    }

    private fun maxed(bot: MinigameBot) = bot.profile.levels[Skills.ATTACK] == 99 && bot.profile.levels[Skills.DEFENCE] == 99

    /** The next member of [c], which has [have]: its leader first, its strongest and its familiars next. */
    private fun memberProfile(c: BotClan, have: List<MinigameBot>): BotProfile {
        val s = c.spec
        val leading = have.none { role(it) == CwarRole.LEADER }
        val role = if (leading) CwarRole.LEADER else ROLES.roll()
        val top = s.maxed > 0 && (leading || have.count { maxed(it) } < s.maxed)
        val kit = when { Random.nextInt(100) >= s.casters -> CwarKit.MELEE; Random.nextBoolean() -> CwarKit.RANGED; else -> CwarKit.MAGE }
        val levels = HashMap(when {
            s.build == CwarBuild.PURE -> pure(leading)
            top -> Levels.combat(99, 0) + (Skills.PRAYER to 95)
            leading -> Levels.combat(s.centres.last + 4, 2)
            else -> Levels.combat(s.centres.random(), 6)
        })
        if (kit == CwarKit.RANGED) levels[Skills.RANGE] = maxOf(levels.getValue(Skills.RANGE), levels.getValue(Skills.ATTACK))
        if (kit == CwarKit.MAGE) levels[Skills.MAGIC] = maxOf(levels.getValue(Skills.MAGIC), levels.getValue(Skills.ATTACK))
        if (have.count { Skills.SUMMONING in it.profile.levels } < s.familiars)
            levels[Skills.SUMMONING] = if (top) Levels.around(96, 6).coerceAtLeast(95) else Levels.around(60, 20)
        val tier = Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)).coerceAtMost(if (s.build == CwarBuild.F2P) 5 else 7)
        val aggression = when (role) { CwarRole.BRAWLER -> 0.9; CwarRole.PICKER -> 0.7; CwarRole.GUARD -> 0.4; CwarRole.LEADER -> 0.6; CwarRole.CROWD -> 0.0 }
        joining = c to kit
        // a leader plays well enough to pick a target worth calling, and nobody maxed is a beginner
        return BotProfile(role.name, levels, tier, aggression, if (leading || top) listOf(Competence.SKILLED, Competence.ELITE).random() else Competence.roll())
    }

    /** A 1 Defence build, combat about 44 to 71: Strength well over Attack, Ranged and Magic to match, little Prayer. */
    private fun pure(top: Boolean): Map<Int, Int> {
        val attack = if (top) 60 else intArrayOf(40, 40, 50, 60).random()
        val strength = attack + Random.nextInt(15, 26)
        return mapOf(Skills.ATTACK to attack, Skills.STRENGTH to strength, Skills.DEFENCE to 1, Skills.RANGE to strength - Random.nextInt(0, 10),
            Skills.MAGIC to Random.nextInt(50, strength + 1), Skills.HITPOINTS to (attack + strength) / 2 + Random.nextInt(2, 8),
            Skills.PRAYER to intArrayOf(1, 13, 31).random())
    }

    fun role(bot: MinigameBot) = CwarRole.valueOf(bot.profile.role)

    override fun dress(bot: MinigameBot) {
        val p = bot.player
        (bot.memory["as"] as? Pair<*, *>)?.let { (build, kit) -> return kitOut(bot, build as CwarBuild, kit as CwarKit, 5) }
        val (c, kit) = joining ?: run {
            Gear.dress(p, bot.profile.gearTier, ranged = bot.level(Skills.RANGE) > bot.level(Skills.ATTACK) + 5); return
        }
        joining = null
        bot.side = c
        kitOut(bot, c.spec.build, kit, if (role(bot) == CwarRole.GUARD) 8 else 5)
        summon(bot)
        if (role(bot) == CwarRole.LEADER) found(c, bot) else enlist(bot, c)
    }

    private fun kitOut(bot: MinigameBot, build: CwarBuild, kit: CwarKit, food: Int) {
        when (build) {
            CwarBuild.MAIN -> Gear.dress(bot.player, bot.profile.gearTier, ranged = kit == CwarKit.RANGED, mage = kit == CwarKit.MAGE, food = food)
            CwarBuild.PURE -> dressPure(bot, kit, food)
            CwarBuild.F2P -> dressF2p(bot, kit, food)
        }
        // (the second styles are members' weapons, and a policy fights with what it was trained in)
        if (build != CwarBuild.F2P && !platform.rl.Seats.rl(bot, key)) Gear.swaps(bot)
    }

    private fun kitOf(bot: MinigameBot) = when (Pvp.kit(bot)) { Pvp.Style.MELEE -> CwarKit.MELEE; Pvp.Style.RANGED -> CwarKit.RANGED; Pvp.Style.MAGIC -> CwarKit.MAGE }

    /** A pure wears nothing that asks for Defence: robes and chaps, a strength amulet, the best scimitar or a magic shortbow. */
    private fun dressPure(bot: MinigameBot, kit: CwarKit, food: Int) {
        val p = bot.player
        if (kit == CwarKit.MAGE) return Gear.dress(p, 4, mage = true, food = food)                  // a staff and wizard robes
        fun wear(id: Int, slot: Int) = p.equipment.replace(Item(id), slot)
        val weapon = if (kit == CwarKit.RANGED) 861 else if (bot.level(Skills.ATTACK) >= 60) 4587 else 1333 // magic shortbow, dragon / rune scimitar
        wear(weapon, EquipmentContainer.SLOT_WEAPON)
        if (kit == CwarKit.RANGED) { p.equipment.replace(Item(890, 200), EquipmentContainer.SLOT_ARROWS); wear(1169, EquipmentContainer.SLOT_HAT); p.setAttribute(Gear.SPEC, weapon) } // adamant arrows, coif
        else if (bot.level(Skills.ATTACK) >= 60) { p.inventory.add(Item(5698)); p.setAttribute(Gear.SPEC, 5698) } // dragon dagger (p++)
        wear(544, EquipmentContainer.SLOT_CHEST); wear(1099, EquipmentContainer.SLOT_LEGS)             // monk's robe top, green d'hide chaps
        wear(1725, EquipmentContainer.SLOT_AMULET); wear(1065, EquipmentContainer.SLOT_HANDS)          // strength amulet, green d'hide vambraces
        wear(1061, EquipmentContainer.SLOT_FEET)                                                       // leather boots
        p.setAttribute(Gear.MAIN, weapon)
        p.inventory.add(Item(Gear.FOOD[2], food))
    }

    /** Free-to-play kit: up to rune with a kiteshield and a strength amulet, a maple shortbow in green d'hide, or wizard robes. */
    private fun dressF2p(bot: MinigameBot, kit: CwarKit, food: Int) {
        val p = bot.player
        if (kit != CwarKit.MELEE) return Gear.dress(p, bot.profile.gearTier.coerceAtMost(4), ranged = kit == CwarKit.RANGED, mage = kit == CwarKit.MAGE, food = food)
        Gear.dress(p, bot.profile.gearTier.coerceAtMost(5), food = food)
        // the rune tier's members' pieces come off: the defender, the glory, the dragon dagger
        if (p.equipment.get(EquipmentContainer.SLOT_SHIELD)?.id == 8850) p.equipment.replace(Item(1201), EquipmentContainer.SLOT_SHIELD)
        p.equipment.replace(Item(1725), EquipmentContainer.SLOT_AMULET)
        if (p.inventory.remove(Item(1215))) p.removeAttribute(Gear.SPEC)
    }

    /** [bot] leads [c]: a clan chat of its own that anyone may join, and whoever was in the last leader's follows. */
    private fun found(c: BotClan, bot: MinigameBot) {
        val old = c.repo
        val r = ClanRepository(bot.player.name)
        r.name = c.spec.name
        r.joinRequirement = ClanRank.NONE
        ClanRepository.getClans()[bot.player.name] = r
        c.repo = r
        c.leader = bot
        c.nextWar = now + ticks(botWarEverySeconds.random())
        enlist(bot, c)
        if (old == null) return
        for (m in members(c)) if (m !== bot && m.player.communication.clan === old) { old.leave(m.player, true); enlist(m, c) }
        for (q in old.players.mapNotNull { it.player }.filter { isPerson(it) && it.communication.clan === old }) {
            old.leave(q, true)
            if (r.enter(q)) { q.communication.clan = r; q.sendMessage("${c.spec.name} has a new leader, ${bot.name}; you are in its clan chat.") }
        }
        ClanRepository.getClans().remove(old.owner)
    }

    private fun enlist(bot: MinigameBot, c: BotClan) {
        val r = c.repo ?: return
        bot.player.communication.clan = r
        r.enter(bot.player)
        if (role(bot) != CwarRole.LEADER) r.rank(bot.player.name, ClanRank.RECRUIT)
    }

    /** Back to its own clan's chat (a crowd bot, to none). */
    private fun home(bot: MinigameBot) {
        val p = bot.player
        val mine = (bot.side as? BotClan)?.repo
        if (p.communication.clan === mine) return
        p.communication.clan?.leave(p, true)
        p.communication.clan = mine
        mine?.enter(p)
    }

    override fun leaving(bot: MinigameBot) { bot.player.communication.clan?.leave(bot.player, true) }

    /** A bot with Summoning summons the strongest familiar it can, with scrolls for its special. */
    private fun summon(bot: MinigameBot) {
        val level = bot.profile.levels[Skills.SUMMONING] ?: return
        val pouch = FAMILIARS.firstOrNull { level >= it.first }?.second ?: return
        val scroll = SummoningScroll.forPouch(pouch) ?: return
        bot.player.inventory.add(Item(scroll.itemId, 10), Item(pouch)) // the pouch too: summoning takes it from the pack
        bot.player.familiarManager.summon(Item(pouch), false, false)
    }

    /** Who answers a challenge to [target]: a bot clan member who can't accept passes it to its own clan's leader. */
    fun answerer(target: Player): Player {
        val c = clanOf(target.communication.clan) ?: return target
        val l = c.leader?.player ?: return target
        if (!target.isArtificial || !l.isActive) return target
        return if (c.repo!!.getRank(target).ordinal >= ClanRank.CAPTAIN.ordinal) target else l
    }

    private fun busy(repo: ClanRepository?) = repo != null && (repo.clanWar != null || ClanWarsSetup.isPending(repo))

    /**
     * A person's Challenge click on a bot clan's member, before it becomes a challenge. True when it was dealt with
     * here: a person with no clan chat is offered a place in the clan for its next war; a clan in a war, or agreeing
     * one, says so (its leader in the hall's chat, and a game message in case the leader is in the arena).
     */
    fun intercept(player: Player, node: Player): Boolean {
        if (player.isArtificial || !node.isArtificial) return false
        val c = clanOf(node.communication.clan) ?: return false
        val lead = c.leader ?: return false
        val mine = player.communication.clan
        if (mine === c.repo) return false
        if (mine == null || mine.isDefault) { offer(player, c, lead); return true }
        if (!busy(c.repo)) return false
        val foe = c.war?.clans?.firstOrNull { it != null && it !== c.repo }?.name
        lead.say(if (foe != null) "we're at war with $foe atm, challenge us after" else "1 sec, sorting a war out")
        player.sendMessage("${c.spec.name} is ${if (foe != null) "at war with $foe" else "agreeing a war"}; ${lead.name} will take a challenge when it is over.")
        return true
    }

    private fun offer(player: Player, c: BotClan, lead: MinigameBot) {
        val atWar = busy(c.repo)
        lead.say(if (atWar) "we're mid war ${player.username}, join cc and come watch, ur in the next one" else "we need one more for our next war ${player.username}, you in?")
        player.dialogueInterpreter.actions.clear()
        sendDialogueOptions(player, "Join ${c.spec.name} (${lead.name}'s clan chat) for its next war?", "Yes, I'm in.", "No thanks.")
        addDialogueAction(player) { p, button -> if (button == 2) recruit(p, c) }
    }

    /** [p] takes the place offered: into the clan's chat, and the clan's next war is soon. */
    private fun recruit(p: Player, c: BotClan) {
        val repo = c.repo ?: return
        if (p.communication.clan === repo) return
        p.communication.clan?.leave(p, true)
        if (!repo.enter(p)) return
        p.communication.clan = repo
        p.sendMessage("You are in ${c.spec.name}'s clan chat. Step through the purple portal when its war is declared: you fight on its side.")
        if (repo.clanWar != null) p.sendMessage("${c.spec.name} is at war now: the purple portal takes you to it.")
        c.nextWar = minOf(c.nextWar, now + ticks(15))
        c.leader?.let { cc(it, "welcome ${p.username}. war soon, purple portal when i call it") }
    }

    /** A line in the bot's clan chat, to the people in it. */
    private fun cc(bot: MinigameBot, text: String) {
        val repo = bot.player.communication.clan ?: return
        for (e in repo.players) {
            val q = e.player ?: continue
            if (isPerson(q)) PacketRepository.send(CommunicationMessage::class.java, MessageContext(q, bot.player, MessageContext.CLAN_MESSAGE, text))
        }
    }

    private fun tell(repo: ClanRepository, text: String) { for (e in repo.players) e.player?.takeIf { isPerson(it) }?.sendMessage(text) }

    /** In the hall or about its doors, or fighting in [war]. */
    private fun present(p: Player, war: ClanWarsActivityPlugin?) = NEAR.insideBorder(p.location) || (war != null && war.fighters.any { p in it })

    private fun peopleOf(repo: ClanRepository, war: ClanWarsActivityPlugin?) = repo.players.mapNotNull { it.player }.filter { isPerson(it) && present(it, war) }

    override fun committed(bot: MinigameBot) = busy(bot.player.communication.clan)

    /** A clan's leader before the rest: its chat is there for them to be in. */
    override fun written() = super.written().sortedByDescending { it["leads"] == true }

    override fun remember(bot: MinigameBot, o: org.json.simple.JSONObject) {
        val c = bot.side as? BotClan ?: return
        o["clan"] = c.spec.name; o["leads"] = c.leader === bot; o["chat"] = c.repo?.owner
        o["familiar"] = bot.player.familiarManager.hasFamiliar()
    }

    override fun recall(bot: MinigameBot, o: org.json.simple.JSONObject) {
        val c = clans.firstOrNull { it.spec.name == o["clan"] } ?: return
        bot.side = c
        if (o["leads"] == true) {
            if (c.leader !== bot) found(c, bot)
            (o["chat"] as? String)?.let { ClanRepository.getClans()[it] = c.repo } // the people in it find it by the name it had there
        } else if (bot.player.communication.clan !== c.repo) enlist(bot, c)
        if (o["familiar"] == true && !bot.player.familiarManager.hasFamiliar()) summon(bot)
    }

    override fun organise() {
        for (c in clans) {
            val war = c.repo?.clanWar as? ClanWarsActivityPlugin
            // the leader logged out: the next bot into the clan leads it, and its chat's members follow ([found])
            if (c.leader?.player?.isActive != true && war == null) c.leader = null
            if (war != null && war !== c.war) muster(c, war)
            if (war == null && c.war != null) { c.war = null; c.nextWar = now + ticks(botWarEverySeconds.random()) }
            if (war != null) { evenUp(c, war); callTime(c, war) }
        }
        botWars()
        for (b in bots) {
            val atWar = (b.player.communication.clan?.clanWar) != null
            if ((b.memory["atWar"] == true || mercenary(b)) && !atWar) {
                // a leader stays with its clan; everyone else moves on after a few wars
                if (b.memory["atWar"] == true && role(b) != CwarRole.LEADER) b.gamesPlayed++
                b.player.fullRestore()
                b.closeInterfaces()
                Pvp.forget(b)
                own(b)
                if (Random.nextInt(3) == 0) b.say(listOf("gg", "gf", "good fight", "rematch?").random())
                home(b)
                restock(b)
                b.memory.clear()
            }
            b.memory["atWar"] = atWar
        }
    }

    /** After a war a clan member has food, arrows and its familiar again: a leader stays for many wars. */
    private fun restock(bot: MinigameBot) {
        if (bot.side !is BotClan) return
        val p = bot.player
        val food = Gear.FOOD.sumOf { p.inventory.getAmount(it) }
        if (food < 5) p.inventory.add(Item(Gear.foodFor(bot.profile.gearTier), 5 - food))
        Tactics.refill(bot)
        if (!p.familiarManager.hasFamiliar()) summon(bot)
    }

    // ---- the person's side ------------------------------------------------------------------------------------------

    /**
     * One who fights for a person's clan goes into the arena as the match of the enemy it is there for: that one's build,
     * kit and competence, and the combat level [evenUp] gave it. It is refitted as it comes out of the portal, and is
     * itself again when the war is over ([own]).
     */
    private fun fitted(bot: MinigameBot) {
        val match = bot.memory["match"] as? MinigameBot ?: return
        if (bot.memory["own"] != null) return
        val build = (match.side as? BotClan)?.spec?.build ?: CwarBuild.MAIN
        bot.memory["own"] = bot.profile to kitOf(bot)
        bot.memory["as"] = build to kitOf(match)
        bot.player.familiarManager.dismiss()
        val role = if (role(match) == CwarRole.LEADER) CwarRole.BRAWLER.name else match.profile.role
        val levels = Levels.tuned(match.profile.levels - Skills.SUMMONING, bot.memory["level"] as Int)
        val lead = levels.getValue(when (kitOf(match)) { CwarKit.MELEE -> Skills.ATTACK; CwarKit.RANGED -> Skills.RANGE; CwarKit.MAGE -> Skills.MAGIC })
        val tier = if (build == CwarBuild.MAIN) Levels.tierFor(lead, levels.getValue(Skills.DEFENCE)) else match.profile.gearTier
        refit(bot, match.profile.copy(role = role, levels = levels, gearTier = tier))
    }

    /** [bot]'s own levels and kit back after a war it fought as another's match. */
    private fun own(bot: MinigameBot) {
        val (profile, kit) = bot.memory["own"] as? Pair<*, *> ?: return
        bot.memory.remove("as")
        (bot.side as? BotClan)?.let { joining = it to kit as CwarKit }
        refit(bot, profile as BotProfile)
    }

    /**
     * The bots of [c] in [war] whom nobody on the other side matches yet, strongest first: each person there stands for
     * the one nearest their level. Second, the levels the rest must make up between them for people who are weaker (or
     * stronger) than the one they stand for.
     */
    private fun unmatched(war: ClanWarsActivityPlugin, side: Int, theirs: ClanRepository): Pair<List<MinigameBot>, Int> {
        val left = field(war, side).sortedByDescending { combat(it) }.toMutableList()
        for (b in bots) if (b.player.communication.clan === theirs) left.remove(b.memory["match"])
        var short = 0
        for (p in peopleOf(theirs, war)) {
            val level = p.properties.currentCombatLevel
            val foe = left.minByOrNull { Math.abs(combat(it) - level) } ?: break
            left.remove(foe)
            short += combat(foe) - level
        }
        return left to short
    }

    // ---- calls ------------------------------------------------------------------------------------------------------

    /** What one side of a war is told to hit: [target] until the tick [until], and no new call before [next]. */
    private class Call(var target: Player? = null, var until: Int = 0, var next: Int = 0)
    private val calls = WeakHashMap<ClanWarsActivityPlugin, List<Call>>()
    private fun callOf(war: ClanWarsActivityPlugin, side: Int) = calls.getOrPut(war) { listOf(Call(), Call()) }[side]

    /** ticks a call stands, and tiles from which it is worth crossing the field for */
    private const val CALL_TICKS = 20
    private const val CALL_REACH = 12

    /** The enemy [side] of [war] is told to hit now: null once they are down or the call has run out. */
    fun call(war: ClanWarsActivityPlugin, side: Int): Player? =
        if (side !in 0..1) null else callOf(war, side).let { c -> c.target?.takeIf { now < c.until && it.skills.lifepoints > 0 && it in war.fighters[1 - side] } }

    /**
     * Who calls for a side: its clan's leader while standing, then the ablest left. Where people fight, whoever a person
     * is on is the call and no bot makes another.
     */
    private fun caller(war: ClanWarsActivityPlugin, side: Int, lead: MinigameBot?): MinigameBot? =
        lead ?: bots.filter { it.player in war.fighters[side] && it.profile.competence.ordinal >= Competence.SKILLED.ordinal }.maxByOrNull { it.profile.competence.ordinal }

    /** [bot]'s side hears of [foe]: named in clan chat as it is called, and called again when that has run out. */
    private fun callOut(bot: MinigameBot, war: ClanWarsActivityPlugin, side: Int, foe: Player) {
        val c = callOf(war, side)
        if (foe === call(war, side) || now < c.next) return
        c.target = foe; c.until = now + CALL_TICKS; c.next = now + 10
        cc(bot, "pile ${foe.username}")
    }

    /** A person's own fight is their side's call, for as long as they are on it. */
    private fun follow(war: ClanWarsActivityPlugin, side: Int) {
        val foe = war.fighters[side].firstOrNull { isPerson(it) && it.properties.combatPulse.isAttacking }?.properties?.combatPulse?.getVictim() as? Player ?: return
        val c = callOf(war, side)
        c.target = foe; c.until = now + 5
    }

    /** Whether [bot] goes with this call, decided once a call: a novice never hears it, an elite player never misses it. */
    private fun heeds(bot: MinigameBot, called: Player): Boolean {
        (bot.memory["heard"] as? Pair<*, *>)?.let { (who, goes) -> if (who === called) return goes as Boolean }
        val goes = Random.nextInt(100) < when (bot.profile.competence) { Competence.NOVICE -> 0; Competence.AVERAGE -> 60; Competence.SKILLED -> 90; Competence.ELITE -> 100 }
        bot.memory["heard"] = called to goes
        return goes
    }

    /** [c]'s war has been declared: its leader (already in the arena) calls the clan in, and a member says so in the hall. */
    private fun muster(c: BotClan, war: ClanWarsActivityPlugin) {
        c.war = war
        c.warSince = now
        c.said.clear()
        c.challenging = null
        val foe = war.clans.firstOrNull { it != null && it !== c.repo }?.name ?: "them"
        c.leader?.let { cc(it, "war vs $foe on ${war.settings.arena.title}, ${war.settings.sizeTitle.lowercase()}. purple portal now") }
        members(c).firstOrNull { role(it) != CwarRole.LEADER && HALL.insideBorder(it.player.location) }?.say("${c.spec.name} vs $foe! thru the portal")
    }

    /** A war of bots alone that has run [botWarMaxSeconds] goes to the side with more left standing, so both clans are free again. */
    private fun callTime(c: BotClan, war: ClanWarsActivityPlugin) {
        if (now - c.warSince < ticks(botWarMaxSeconds) && !platform.relay.Crossing.leaving || (war.fighters[0] + war.fighters[1] + war.viewers).any { !it.isArtificial }) return
        val a = war.fighters[0].size; val b = war.fighters[1].size
        if (a == b) war.finish(null, 2, 2) else war.finish(if (a > b) 0 else 1, 6, 10)
    }

    /** A clan that could go to war this minute: led, gathered in the hall, in no war, and no person waiting on its answer. */
    private fun free(c: BotClan): Boolean {
        val l = c.leader?.player ?: return false
        return l.isActive && HALL.insideBorder(l.location) && !busy(c.repo) && members(c).count { it.player.communication.clan === c.repo } >= minOf(GATHERED, c.spec.size) &&
            people().none { it.requestManager.target === l && HALL.insideBorder(it.location) && captain(it) }
    }

    /** How many [c] could put through the portal: its bots in its own chat, and the people in it who are in the hall. */
    private fun strength(c: BotClan): Int {
        val repo = c.repo ?: return 0
        return members(c).count { it.player.communication.clan === repo } + peopleOf(repo, null).size
    }

    /**
     * Bot clans war each other: a clan whose rest is over challenges another free clan aloud in the hall, and a few
     * ticks later, if no person's challenge reached either meanwhile, the war is on (next arena in rotation, knock-out,
     * as many a side as the smaller clan has). A clan a person has joined goes first and need not wait for the other's rest.
     */
    private fun botWars() {
        if (platform.relay.Crossing.leaving) return // back in the hall before the next server takes them
        for (c in clans) {
            val foe = c.challenging ?: continue
            if (now < c.declareAt) continue
            c.challenging = null
            if (!free(c) || !free(foe)) continue
            foe.leader!!.say("ok ${c.spec.name}, ur on")
            ClanWarsSetup.accepted(foe.leader!!.player, c.leader!!.player, minOf(strength(c), strength(foe)).coerceAtLeast(1))
        }
        if (now % 10 != 0) return
        val open = clans.filter { c -> c.challenging == null && clans.none { it.challenging === c } && free(c) }
        // a clan is kept free for every captain in the hall who is not yet at war (a bot clan per challenger):
        // two clans never start a war of their own that would leave a person with nobody to challenge
        if (open.size - 2 < people().count { HALL.insideBorder(it.location) && captain(it) }) return
        val due = open.filter { now >= it.nextWar }
        val a = due.firstOrNull { peopleOf(it.repo!!, null).isNotEmpty() } ?: due.randomOrNull() ?: return
        val hurry = peopleOf(a.repo!!, null).isNotEmpty()
        val b = open.filter { it !== a && (hurry || now >= it.nextWar) }.randomOrNull() ?: return
        val n = minOf(strength(a), strength(b)).coerceAtLeast(1)
        a.challenging = b
        a.declareAt = now + 8
        a.leader!!.say("${b.spec.name}! war? ${n}v$n knock-out")
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        if (role(bot) == CwarRole.CROWD && !mercenary(bot)) return crowd.think(bot, this, bots.filter { role(it) == CwarRole.CROWD && !mercenary(it) })
        if (bot.fighting()) special(bot)
        val myClan = p.communication.clan
        val war = myClan?.clanWar as? ClanWarsActivityPlugin
        val inHall = HALL.insideBorder(p.location)
        // in the arena a fight is not "busy": the bot keeps deciding through it (whom to hit, when to eat, what to pray)
        if (war != null && !inHall) { fitted(bot); if (bot.ready() && !p.locks.isMovementLocked) { bot.closeInterfaces(); fight(bot, war); bot.acted() }; return }
        if (!bot.ready() || bot.busy()) return
        bot.closeInterfaces()
        val home = bot.side as? BotClan
        when {
            war != null && !wanted(bot, war) -> { bot.task = "sitting this war out"; mill(bot) }
            war != null -> { bot.task = "going to war"; portal()?.let { bot.interact(it, it.definition.options?.firstOrNull { o -> o != null && o != "null" } ?: "Enter") } }
            ClanWarsSetup.isPending(myClan) -> { bot.task = "waiting for the terms"; bot.idleAround(if (spawnArea.insideBorder(p.location)) p.location else spawnArea.randomLoc, 2) }
            role(bot) == CwarRole.LEADER && home != null && !mercenary(bot) -> challenge(bot, home)
            else -> mill(bot)
        }
        bot.acted()
    }

    /**
     * The bots a side fields in [war], best first: every bot in that clan's chat for a war of everyone, else the
     * agreed size less the side's people in the hall or the arena (rule M4: a person's place is kept), the leader
     * first and then by combat level.
     */
    fun field(war: ClanWarsActivityPlugin, side: Int): List<MinigameBot> {
        val repo = war.clans[side] ?: return emptyList()
        val ours = bots.filter { it.player.communication.clan === repo }
        val size = war.settings.size
        if (size <= 0) return ours
        return ours.sortedWith(compareBy({ it.player !== war.leaders[side] }, { -combat(it) })).take((size - peopleOf(repo, war).size).coerceAtLeast(0))
    }

    /** Whether [bot] goes through the portal for [war]: if it is one of those its side fields. Once the battle has begun nobody new goes in. */
    private fun wanted(bot: MinigameBot, war: ClanWarsActivityPlugin): Boolean {
        val side = war.sideOf(bot.player) ?: return false
        return !war.started && bot in field(war, side)
    }

    /** Between wars: walking about the hall, now and then a word or an emote. */
    private fun mill(bot: MinigameBot) {
        val p = bot.player
        bot.task = "waiting in the hall"
        if (!HALL.insideBorder(p.location)) return bot.walkTo(spawnArea.randomLoc)
        when (Random.nextInt(40)) {
            0 -> bot.say(LINES.random())
            // true, and how a person finds the chat to join: a clan chat goes by its owner's name
            1 -> (bot.side as? BotClan)?.takeIf { !mercenary(bot) && Random.nextInt(4) == 0 }?.let { c -> c.leader?.let { bot.say("${c.spec.name} cc: ${it.name}. join to watch our wars") } }
            2, 3 -> p.animate(Animation(EMOTES.random()))
            else -> bot.idleAround(if (spawnArea.insideBorder(p.location)) p.location else spawnArea.randomLoc, 3)
        }
    }

    /**
     * The leader takes up a person's challenge at once (dropping a war it had only proposed to another bot clan), or
     * makes one to a clan captain nobody has asked lately: the same click, Challenge, either way.
     */
    private fun challenge(bot: MinigameBot, c: BotClan) {
        val p = bot.player
        if (!HALL.insideBorder(p.location)) return bot.walkTo(spawnArea.randomLoc)
        val captains = RegionManager.getLocalPlayers(p.location, 14).filter { isPerson(it) && HALL.insideBorder(it.location) && captain(it) }
        val asking = captains.firstOrNull { it.requestManager.target === p }
        val proposing = c.challenging != null || clans.any { it.challenging === c }
        val gathered = members(c).size >= minOf(GATHERED, c.spec.size)
        val target = asking ?: captains.firstOrNull { gathered && !proposing && bot.now - c.lastChallenge > 250 && bot.now - it.getAttribute(ASKED, -1000) > 250 } ?: return mill(bot)
        if (asking != null) { c.challenging = null; clans.forEach { if (it.challenging === c) it.challenging = null } }
        target.setAttribute(ASKED, bot.now)
        bot.task = "challenging ${target.username}'s clan"
        c.lastChallenge = bot.now
        CWChallengeOption.OPTION.handler.handle(p, target, "challenge")
    }

    /** on a person: the tick a bot clan last challenged them, so five leaders don't ask at once */
    private const val ASKED = "clanwars:asked"

    /** combat levels at most that a side's bots stand above the enemies they match, to make up for a weaker person */
    private const val MAKE_UP = 10
    /** levels more for those who fight the free-to-play clan: at its own level beside a beginner they won one war in four */
    private const val BEGINNERS_HELP = 4

    private fun captain(p: Player): Boolean {
        val c = p.communication.clan ?: return false
        return !c.isDefault && c.clanWar == null && !ClanWarsSetup.isPending(c) && c.getRank(p).ordinal >= ClanRank.CAPTAIN.ordinal
    }

    /**
     * While the sides form, a person's clan short of what [c] fields (which is fewer than the war's size when [c] has no
     * more: eight met ten, and never won) gets bots who join its chat for the war: the hall's crowd first, then members of clans not in a war, each to go in as
     * the match of one [c] fields ([fitted]). A chat that does not let anyone in can't be joined: the leader says so once, in a game message as well,
     * and looks again every few ticks until the battle begins, so the person can open it or fight short-handed.
     */
    private fun evenUp(c: BotClan, war: ClanWarsActivityPlugin) {
        if (war.started || now % 5 != 0) return
        val side = war.clans.indexOfFirst { it === c.repo }
        val theirs = war.clans.getOrNull(1 - side) ?: return
        if (side < 0 || clanOf(theirs) != null) return
        val target = field(war, side).size + (c.repo?.let { peopleOf(it, war).size } ?: 0)
        val have = peopleOf(theirs, war).size + bots.count { it.player.communication.clan === theirs }
        val gap = target - have
        if (gap <= 0) return
        if (theirs.joinRequirement != ClanRank.NONE) {
            if (c.said.add("closed")) {
                tell(theirs, "<col=ff0000>${c.leader?.name ?: c.spec.name}: your clan chat doesn't let anyone in, so the $gap who would even the sides can't join you.")
                tell(theirs, "<col=ff0000>Set 'Who can enter chat?' to Anyone in Clan Setup before the battle begins, or fight short-handed.")
            }
            return
        }
        // (people fight for bot clans too: once every bot of theirs has its match, the next to join match them over again)
        val (left, short) = unmatched(war, side, theirs)
        val foes = left.ifEmpty { field(war, side) }.ifEmpty { return }
        val level = foes[foes.size / 2].let { combat(it) }
        val pool = bots.filter { b ->
            val home = (b.side as? BotClan)
            val idle = if (home == null) b.player.communication.clan == null
                else home !== c && role(b) != CwarRole.LEADER && !busy(home.repo) && home.challenging == null && b.player.communication.clan === home.repo
            idle && !b.retiring && !mercenary(b) && b.memory["crowd:partner"] == null && NEAR.insideBorder(b.player.location)
        }.sortedWith(compareBy({ it.side != null }, { Math.abs(combat(it) - level) }))
        var joined = 0
        for (b in pool) {
            if (joined >= gap) break
            val p = b.player
            p.communication.clan?.leave(p, true)
            p.communication.clan = theirs
            if (!theirs.enter(p)) { p.communication.clan = null; home(b); continue }
            b.memory["mercenary"] = true
            val match = foes[joined % foes.size]
            b.memory["match"] = match
            b.memory["level"] = (combat(match) + (short / gap).coerceIn(-MAKE_UP, MAKE_UP) + if (c.spec.build == CwarBuild.F2P) BEGINNERS_HELP else 0).coerceIn(3, 126)
            if (Gear.FOOD.none { p.inventory.containsItem(Item(it)) }) p.inventory.add(Item(Gear.foodFor(b.profile.gearTier), 5))
            joined++
        }
        if (joined > 0) tell(theirs, "$joined ${if (joined == 1) "fighter has" else "fighters have"} joined your clan chat for this war, to make your side up to $target.")
        else if (c.said.add("nobody")) tell(theirs, "Nobody in the hall is free to join your side for this war.")
    }

    /** One approach per war, including a small trailing wave. Sign is relative to the clan's start. */
    internal fun formation(seat: Int, phase: Int): Pair<Int, Int> {
        val pos = (seat * 7 + phase) % 20
        return ((pos % 10) * 3 - 13 + pos / 10) to (pos / 10 * 2 + pos % 3)
    }

    private fun manoeuvre(bot: MinigameBot, war: ClanWarsActivityPlugin, side: Int, allies: List<MinigameBot>, foes: List<Player>): Boolean {
        val p = bot.player
        if (!war.started || p.locks.isMovementLocked || foes.isEmpty()) return false
        val here = p.location
        val nearest = foes.minByOrNull { it.location.getDistance(here) } ?: return false
        val seat = war.fighters[side].indexOf(p).coerceAtLeast(0)
        val (wing, delay) = formation(seat, System.identityHashCode(war) % 20 + 20 + side)
        val opened = bot.memory.getOrPut("war:opened") { bot.now } as Int
        val distance = nearest.location.getDistance(here)
        if (distance > 12 && bot.now - opened < 16 && role(bot) != CwarRole.GUARD) {
            bot.task = "taking the flank"
            if (bot.now - opened < delay) return true
            val arena = war.settings.arena
            val start = war.box(if (side == 0) arena.southStart else arena.northStart)
            val end = war.box(if (side == 0) arena.northStart else arena.southStart)
            val x = (start.southWestX + end.southWestX) / 2
            val y = (start.southWestY + end.southWestY) / 2
            val sign = if (side == 0) 1 else -1
            if ((y - here.y) * sign > 2) {
                p.settings.isRunToggled = true
                bot.walkTo(Location(x + sign * wing, y, here.z))
                return true
            }
        }
        if (bot.now < (bot.memory["war:spread"] as? Int ?: 0) || allies.none { it.near(here, 1) } ||
            bot.profile.competence == Competence.NOVICE || foes.none { it.location.withinDistance(here, 10) && Pvp.styleOf(it) == Pvp.Style.MAGIC }) return false
        val field = war.box(war.settings.arena.copy)
        val options = listOf(2 to 0, -2 to 0, 0 to 2, 0 to -2, 2 to 2, -2 to 2, 2 to -2, -2 to -2)
        val to = options.shuffled().map { (dx, dy) -> here.transform(dx, dy, 0) }.firstOrNull { tile ->
            field.insideBorder(tile.x, tile.y) && allies.none { it.near(tile, 1) } && RegionManager.isTeleportPermitted(tile)
        } ?: return false
        bot.memory["war:spread"] = bot.now + 6
        Pvp.pray(bot, nearest)
        if (!Pvp.sustain(bot, *Gear.FOOD)) {
            bot.task = "spacing out against barrage"
            bot.walkTo(to)
        }
        return true
    }

    private fun fight(bot: MinigameBot, war: ClanWarsActivityPlugin) {
        val p = bot.player
        val side = war.sideOf(p) ?: return
        if (p !in war.fighters[side]) {
            bot.task = "watching the war"
            // out of the hall and not in the arena (it had wandered out of the door): back in
            if (!war.box(war.settings.arena.copy).insideBorder(p.location.x, p.location.y) && !bot.busy()) bot.walkTo(spawnArea.randomLoc)
            return
        }
        // the bot clan this side is, and its leader while still in the fight (a person's side has neither)
        val clan = clanOf(war.clans[side])
        val lead = clan?.leader?.takeIf { it.player.isActive && it.player in war.fighters[side] }
        // whom a guard keeps to: the leader, or on a person's side the person
        val ward = lead?.player ?: war.fighters[side].firstOrNull { isPerson(it) }
        if (lead === bot && clan != null) {
            if (!war.started && clan.said.add("gather")) cc(bot, "gather on me, wait for the wall")
            if (war.started && clan.said.add("charge")) { cc(bot, "wall's down - CHARGE"); bot.say("charge!") }
        }
        if (Footwork.isAway(bot)) { Pvp.pray(bot, Pvp.target(bot)); return } // out of reach to eat; it goes back in healed
        if (bot.fumble()) return
        // everyone fighting for the other clan, wherever they stand in the arena
        val foes = war.fighters[1 - side].filter { it.isActive && it.location.z == p.location.z }
        val enemies = foes.filter { it.location.withinDistance(p.location, 40) && bot.canAttack(it) }
        // a guard keeps to the leader: only those near the leader, or on top of it, are its business
        val reach = if (role(bot) == CwarRole.GUARD) enemies.filter { it.location.withinDistance(ward?.location ?: p.location, 6) || it.location.withinDistance(p.location, 4) } else enemies
        // this war's fighters on this side and nobody else's: another war's bots are not allies
        val allies = bots.filter { it !== bot && it.player in war.fighters[side] }
        if (manoeuvre(bot, war, side, allies, foes)) return
        // A third melee fighter on a victim gives a barrage too many free hits.
        val candidates = if (war.started && Pvp.kit(bot) == Pvp.Style.MELEE && reach.size > 1) {
            val committed = allies.filter { Pvp.kit(it) == Pvp.Style.MELEE }.mapNotNull { Pvp.target(it) }.groupingBy { it }.eachCount()
            reach.filter { (committed[it] ?: 0) < 2 }.ifEmpty { reach }
        } else reach
        follow(war, side)
        val calling = caller(war, side, lead) === bot
        // the call, for those near enough to answer it and awake enough to hear it
        val called = call(war, side)?.takeIf { calling || (it in candidates && it.location.withinDistance(p.location, CALL_REACH) && heeds(bot, it)) }
        if (Pvp.fight(bot, candidates, allies, picks = Tactics.picks(bot, candidates, allies, called))) {
            if (calling && war.started) Pvp.target(bot)?.let { callOut(bot, war, side, it) }
            return
        }
        if (Pvp.beaten(bot, *Gear.FOOD)) { val away = foes.minByOrNull { it.location.getDistance(p.location) }; if (away != null) { bot.task = "backing off"; bot.walkTo(p.location.transform(Integer.signum(p.location.x - away.location.x) * 6, Integer.signum(p.location.y - away.location.y) * 6, 0)); return } }
        // nobody to hit yet: gathered on the leader until the wall falls, then across the field toward the other clan
        val l = ward?.takeIf { it !== p }?.location
        val foe = foes.minByOrNull { it.location.getDistance(p.location) }
        bot.task = if (!war.started) "gathering" else if (foe == null) "waiting for the enemy" else "advancing on ${foe.username}"
        when {
            !war.started -> if (l != null && !bot.near(l, 4)) bot.walkTo(l) else bot.idleAround(p.location, 2)
            l != null && role(bot) == CwarRole.GUARD -> bot.walkTo(l)
            foe != null -> bot.walkTo(foe.location)
            else -> bot.idleAround(p.location, 4)
        }
    }

    /** In a fight with a familiar out, its special scroll now and then (the familiar's own cooldown and points permitting). */
    private fun special(bot: MinigameBot) {
        val p = bot.player
        if (!p.familiarManager.hasFamiliar() || bot.now < (bot.memory["nextSpecial"] as? Int ?: 0)) return
        val victim = p.properties.combatPulse.getVictim() ?: return
        bot.memory["nextSpecial"] = bot.now + 25
        if (p.familiarManager.familiar.executeSpecialMove(FamiliarSpecial(victim))) specialsCast++
    }

    /** The purple portal, at the hall's south end: looked for from the hall's middle, as a bot at the north end is more than 20 tiles from it. */
    private fun portal(): Scenery? = Scan.nearest(Location(3271, 3684, 0), 16, PORTAL)
}
