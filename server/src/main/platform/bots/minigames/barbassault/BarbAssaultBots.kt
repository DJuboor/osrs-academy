package platform.bots.minigames.barbassault

import content.minigame.barbassault.BALobby
import content.minigame.barbassault.BASession
import content.minigame.barbassault.BASessions
import content.minigame.barbassault.BarbAssault
import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import content.minigame.barbassault.Kind
import core.api.getScenery
import core.api.inInventory
import core.api.teleport
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.PopulationController
import kotlin.random.Random

/**
 * Barbarian Assault's barbarians: bots who wait in the lobby and fill every role a team leaves empty, so one person can
 * play a whole wave (a person always takes the role first, the bot gets what is left). Each plays its role
 * through the same clicks a player makes (horn options, machines, bait dropped by hand, food used on a healer, the
 * launcher), acting on what its partner CALLED it: a person who never calls leaves their bot partner guessing, as in
 * the real game. A sharper bot calls sooner and fumbles less ([Competence]).
 */
object BarbAssaultBots : PopulationController("ba") {
    override val spawnArea = ZoneBorders(2590, 5261, 2596, 5265)
    private val LOBBY_CENTRE = Location(2593, 5263, 0)
    private const val DRAFTED = "ba:drafted"
    private const val CALLED_AT = "ba:called-at"

    override fun peopleAround(): Boolean = people().any { BASessions.of(it) != null || it.location.regionId == 10322 }

    override fun newProfile(): BotProfile {
        val levels = Levels.combat(Random.nextInt(60, 90), 10)
        return BotProfile("barbarian", levels, Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.5, Competence.roll())
    }

    // melee kit, nothing else: food, runes and arrows aren't allowed down, and the arena hands out its own
    override fun dress(bot: MinigameBot) = Gear.dress(bot.player, bot.profile.gearTier, helm = true, food = 0, runes = false)

    override fun committed(bot: MinigameBot): Boolean =
        BASessions.of(bot.player) != null || BALobby.teamOf(bot.player) != null || bot.memory[DRAFTED] == true

    /** A bot for [role]: an idle one from the lobby, or a fresh one logged in at [near]. Works with the world's bots off. */
    fun draft(role: Role, near: Location): Player? {
        val bot = bots.firstOrNull { !it.retiring && !committed(it) } ?: spawn(near)
        bot.memory[DRAFTED] = true
        bot.side = role
        bot.task = "drafted as ${role.title.lowercase()}"
        return bot.player
    }

    /** The team is done with [p]: back to the lobby to wait for the next team. */
    fun release(p: Player) {
        val bot = bots.firstOrNull { it.player === p } ?: return
        bot.memory.remove(DRAFTED)
        bot.side = null
        bot.gamesPlayed++
        bot.task = "idle"
        if (BASessions.of(p) == null) teleport(p, spawnArea.randomWalkableLoc)
    }

    override fun think(bot: MinigameBot) {
        val p = bot.player
        val s = BASessions.of(p)
        if (s == null) {
            if (BALobby.teamOf(p) != null || bot.memory[DRAFTED] == true) return // waiting with its team for the next wave
            if (bot.ready() && !bot.busy()) { bot.idleAround(LOBBY_CENTRE, 3); bot.acted(Random.nextInt(4, 12)) }
            return
        }
        bot.memory.remove(DRAFTED)
        val role = s.role(p) ?: return
        if (!bot.ready()) return
        if (call(bot, s, role)) return
        if (bot.hp < bot.maxHp * 0.35 && !s.medicUntil.containsKey(p)) { horn(bot, "medic"); return }
        if (bot.fumble()) return
        when (role) {
            Role.ATTACKER -> attacker(bot, s)
            Role.COLLECTOR -> collector(bot, s)
            Role.DEFENDER -> defender(bot, s)
            Role.HEALER -> healer(bot, s)
        }
    }

    // ---- calling -----------------------------------------------------------------------------------------------------

    private val OPTIONS = mapOf(
        Role.ATTACKER to arrayOf("tell-red", "tell-green", "tell-blue"),
        Role.COLLECTOR to arrayOf("tell-style1", "tell-style2", "tell-style3", "tell-style4"),
        Role.HEALER to arrayOf("tell-tofu", "tell-worms", "tell-crackers"),
        Role.DEFENDER to arrayOf("tell-tofu", "tell-worms", "tell-meat"))

    /** Calls to its partner once the new call is up, after its reaction time; now and then calls wrong and corrects. */
    private fun call(bot: MinigameBot, s: BASession, role: Role): Boolean {
        val ch = role.calls.ordinal
        if (s.called[ch] == s.correct[ch]) return false
        val last = bot.memory[CALLED_AT] as? Int ?: 0
        if (bot.now - last < 3) return false
        val opts = OPTIONS.getValue(role)
        val choice = if (Random.nextDouble() < bot.profile.competence.mistakeRate) Random.nextInt(opts.size) else s.correct[ch]
        bot.memory[CALLED_AT] = bot.now
        horn(bot, opts[choice])
        bot.acted()
        return true
    }

    private fun horn(bot: MinigameBot, option: String) {
        val id = BarbAssault.hornOf(bot.player) ?: return
        val slot = bot.player.inventory.getSlot(Item(id))
        if (slot >= 0) bot.interact(bot.player.inventory.get(slot), option)
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------

    private fun item(p: Player, id: Int): Item? = p.inventory.getSlot(Item(id)).takeIf { it >= 0 }?.let { p.inventory.get(it) }

    private fun obj(s: BASession, rx: Int, ry: Int): Scenery? = getScenery(s.at(rx, ry))

    private fun nearestObj(bot: MinigameBot, s: BASession, tiles: List<Pair<Int, Int>>): Scenery? =
        tiles.mapNotNull { obj(s, it.first, it.second) }.minByOrNull { it.location.getDistance(bot.player.location) }

    private fun use(bot: MinigameBot, itemId: Int, target: core.game.node.Node): Boolean {
        val ok = bot.useItemOn(itemId, target)
        bot.acted()
        return ok
    }

    /** Fires the launcher at [kind] (or the queen) with [egg], walking up to it first, as clicking interface 495 does. */
    private fun fire(bot: MinigameBot, s: BASession, egg: Int, kind: Kind?): Boolean {
        val l = nearestObj(bot, s, LAUNCHERS) ?: return false
        if (!bot.near(l.location, 2)) { bot.walkTo(l.location.transform(0, -1, 0)); bot.acted(); return true }
        s.fire(bot.player, egg, kind)
        bot.acted(1)
        return true
    }

    /** Hands [itemId] to whoever holds [role] in the omega-egg chain. */
    private fun pass(bot: MinigameBot, s: BASession, itemId: Int, role: Role): Boolean {
        val to = s.player(role) ?: return false
        if (to === bot.player) return false
        return use(bot, itemId, to)
    }

    private fun queenWork(bot: MinigameBot, s: BASession): Boolean {
        if (!s.queenOut) return false
        if (s.stock[3] > 0 && s.penance.none { it.isActive && it.id != BarbAssault.QUEEN && it.id != BarbAssault.QUEEN_SPAWN }) return fire(bot, s, 3, null)
        return false
    }

    // ---- attacker ----------------------------------------------------------------------------------------------------

    private fun attacker(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (s.wave == 10 && s.queenOut) {
            if (inInventory(p, BarbAssault.SPIKED_EGG)) { pass(bot, s, BarbAssault.SPIKED_EGG, Role.DEFENDER); return }
            if (inInventory(p, BarbAssault.POISONED_EGG)) {
                if (!inInventory(p, BarbAssault.SPIKES)) { nearestObj(bot, s, MUSHROOMS)?.let { bot.interact(it, "get-spikes"); bot.acted() }; return }
                item(p, BarbAssault.POISONED_EGG)?.let { use(bot, BarbAssault.SPIKES, it) }
                return
            }
            if (!inInventory(p, BarbAssault.SPIKES)) { nearestObj(bot, s, MUSHROOMS)?.let { bot.interact(it, "get-spikes"); bot.acted() }; return }
            if (queenWork(bot, s)) return
        }
        val heard = s.heard(p)
        if (heard < 0) {
            // no call yet: a sensible attacker stops rather than wrong-hitting
            if (bot.fighting()) p.properties.combatPulse.stop()
            if (!bot.busy()) bot.walkTo(s.at(20 + Random.nextInt(-2, 3), 38 + Random.nextInt(-2, 3)))
            bot.acted(2)
            return
        }
        val want = intArrayOf(WeaponInterface.STYLE_CONTROLLED, WeaponInterface.STYLE_ACCURATE, WeaponInterface.STYLE_AGGRESSIVE, WeaponInterface.STYLE_DEFENSIVE)[heard]
        val current = p.properties.attackStyle
        if (current == null || current.style != want) {
            p.properties.combatPulse.stop()
            // as clicking the style button: the weapon's bonus type stays
            p.properties.attackStyle = WeaponInterface.AttackStyle(want, current?.bonusType ?: WeaponInterface.BONUS_SLASH)
            bot.acted()
            return
        }
        if (bot.fighting()) return
        val target = (s.alive(Kind.RANGER) + s.alive(Kind.FIGHTER)).minByOrNull { it.location.getDistance(p.location) }
        if (target != null) { bot.attack(target); bot.acted(); return }
        // nothing left of its own: help with the launcher at the runners and healers
        if (s.stock[0] > 0 && s.alive(Kind.RUNNER).isNotEmpty()) { fire(bot, s, 0, Kind.RUNNER); return }
        if (s.stock[0] > 0 && s.alive(Kind.HEALER).isNotEmpty()) { fire(bot, s, 0, Kind.HEALER); return }
        if (s.stock[1] > 0 && s.alive(Kind.HEALER).isNotEmpty()) { fire(bot, s, 1, Kind.HEALER); return }
    }

    // ---- collector ---------------------------------------------------------------------------------------------------

    private fun collector(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (inInventory(p, BarbAssault.YELLOW_EGG)) { pass(bot, s, BarbAssault.YELLOW_EGG, Role.HEALER); return }
        if (inInventory(p, BarbAssault.OMEGA_EGG)) { load(bot, s, BarbAssault.OMEGA_EGG); return }
        if (s.wave == 10 && s.queenOut) {
            val y = s.eggs.filter { it.isActive && it.id == BarbAssault.YELLOW_EGG }.minByOrNull { it.location.getDistance(p.location) }
            if (y != null && p.inventory.freeSlots() > 0) { bot.interact(y, "take"); bot.acted(); return }
            if (queenWork(bot, s)) return
        }
        if (bot.busy()) return
        // a pack of eggs goes into the launcher
        for (e in intArrayOf(BarbAssault.RED_EGG, BarbAssault.GREEN_EGG)) {
            val slot = if (e == BarbAssault.RED_EGG) 0 else 1
            if (s.stock[slot] < 5 && p.inventory.getAmount(Item(e)) >= 3) { load(bot, s, e); return }
        }
        if (inInventory(p, BarbAssault.BLUE_EGG)) { p.inventory.remove(Item(BarbAssault.BLUE_EGG)); bot.acted(); return } // blue eggs are binned, never fired
        val heard = s.heard(p)
        if (heard >= 0 && p.inventory.freeSlots() > 0) {
            val egg = s.eggs.filter { it.isActive && it.id == BarbAssault.EGGS[heard] }.minByOrNull { it.location.getDistance(p.location) }
            if (egg != null) { bot.interact(egg, "take"); bot.acted(); return }
        }
        // nothing to pick up: shoot what it has loaded at the runners and healers, or follow the attacker
        if (s.stock[0] > 0 && s.alive(Kind.RUNNER).isNotEmpty()) { fire(bot, s, 0, Kind.RUNNER); return }
        if (s.stock[1] > 0 && s.alive(Kind.HEALER).isNotEmpty()) { fire(bot, s, 1, Kind.HEALER); return }
        s.player(Role.ATTACKER)?.let { if (!bot.near(it.location, 4)) bot.walkTo(it.location.transform(Random.nextInt(-2, 3), Random.nextInt(-2, 3), 0)) }
        bot.acted(2)
    }

    private fun load(bot: MinigameBot, s: BASession, egg: Int) {
        val l = nearestObj(bot, s, LAUNCHERS) ?: return
        use(bot, egg, l)
    }

    // ---- defender ----------------------------------------------------------------------------------------------------

    private fun defender(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (inInventory(p, BarbAssault.OMEGA_EGG)) { pass(bot, s, BarbAssault.OMEGA_EGG, Role.COLLECTOR); return }
        if (inInventory(p, BarbAssault.SPIKED_EGG)) { nearestObj(bot, s, LAVA)?.let { bot.interact(it, "dunk"); bot.acted() }; return }
        if (queenWork(bot, s)) return
        if (bot.busy()) return
        val heard = s.heard(p)
        val baitHeld = BarbAssault.BAIT.sumOf { p.inventory.getAmount(Item(it)) }
        if (baitHeld < 3) {
            val m = obj(s, 34, 14) ?: return
            bot.interact(m, "stock-up"); bot.acted(); return
        }
        val runners = s.alive(Kind.RUNNER)
        if (runners.isEmpty()) { bot.acted(3); return }
        // the trap the runners are nearer, east by default (they come out of the north-east caves)
        val east = s.at(45, 34); val west = s.at(15, 33)
        val trapIdx = if (runners.sumOf { it.location.getDistance(west) } < runners.sumOf { it.location.getDistance(east) }) 0 else 1
        val trap = if (trapIdx == 0) west else east
        if (s.trapCharges[trapIdx] == 0) { getScenery(trap)?.let { bot.interact(it, "fix") }; bot.acted(); return }
        val spot = trap.transform(0, 1, 0)
        if (!bot.near(spot, 0)) { bot.walkTo(spot); bot.acted(); return }
        if (heard < 0) { bot.acted(2); return } // no call: dropping now would be guessing
        val good = BarbAssault.BAIT[heard]
        val baitNear = s.baits.any { it.good && it.item.isActive && it.item.location.withinDistance(trap, 1) }
        val runnerClose = runners.any { it.location.withinDistance(trap, 10) }
        if (runnerClose && !baitNear) {
            item(p, good)?.let { bot.interact(it, "drop") } ?: run { obj(s, 34, 14)?.let { bot.interact(it, "stock-up") } }
            bot.acted(2)
            return
        }
        // a runner about to escape: lay bait in its way
        val escaping = runners.firstOrNull { it.location.withinDistance(s.at(29, 13), 6) }
        if (escaping != null) { bot.walkTo(escaping.location.transform(0, -1, 0)); item(p, good)?.let { bot.interact(it, "drop") }; bot.acted(2) }
    }

    // ---- healer ------------------------------------------------------------------------------------------------------

    private fun healer(bot: MinigameBot, s: BASession) {
        val p = bot.player
        if (inInventory(p, BarbAssault.POISONED_EGG)) { pass(bot, s, BarbAssault.POISONED_EGG, Role.ATTACKER); return }
        if (inInventory(p, BarbAssault.YELLOW_EGG)) { nearestObj(bot, s, POISON)?.let { use(bot, BarbAssault.YELLOW_EGG, it) }; return }
        if (queenWork(bot, s)) return
        if (bot.busy()) return
        val machine = obj(s, 35, 14)
        val vial = BarbAssault.VIALS.firstOrNull { inInventory(p, it) }
        if (vial == null) { machine?.let { bot.interact(it, "take-vial") }; bot.acted(); return }
        // a teammate who called for a medic, or is badly hurt, comes first
        val hurt = s.members.keys.filter { it !== p && (s.medicUntil.containsKey(it) || it.skills.lifepoints < it.skills.maximumLifepoints / 2) }
            .minByOrNull { it.skills.lifepoints }
        if (hurt != null) {
            if (vial == BarbAssault.VIALS[0]) { obj(s, 26, 14)?.let { bot.interact(it, "take-from") }; bot.acted(); return }
            use(bot, vial, hurt); return
        }
        val heard = s.heard(p)
        if (heard < 0) { bot.acted(2); return }
        val food = BarbAssault.POISON_FOOD[heard]
        if (!inInventory(p, food)) { machine?.let { bot.interact(it, "stock-up") }; bot.acted(); return }
        // keep every Penance healer poisoned, the least poisoned first
        val target: NPC = s.alive(Kind.HEALER).minByOrNull { (s.poison[it] ?: 0) * 10 + it.location.getDistance(p.location) } ?: run { bot.acted(3); return }
        use(bot, food, target)
    }

    // the arena's fixed objects, relative to its region's south-west corner (dump.json placements)
    private val LAUNCHERS = listOf(Pair(21, 34), Pair(40, 34))
    private val MUSHROOMS = listOf(Pair(13, 29), Pair(13, 34), Pair(14, 37), Pair(17, 21), Pair(18, 41), Pair(20, 19), Pair(23, 17),
        Pair(36, 17), Pair(40, 20), Pair(43, 25), Pair(44, 21), Pair(46, 28), Pair(47, 39), Pair(49, 32))
    private val LAVA = listOf(Pair(12, 35), Pair(15, 25), Pair(16, 19), Pair(16, 43), Pair(45, 43), Pair(49, 27), Pair(50, 34),
        Pair(11, 27), Pair(14, 39), Pair(38, 17), Pair(45, 40), Pair(50, 30))
    private val POISON = listOf(Pair(10, 30), Pair(12, 25), Pair(12, 38), Pair(18, 18), Pair(41, 17), Pair(44, 24), Pair(45, 38),
        Pair(51, 32), Pair(10, 32), Pair(14, 22), Pair(46, 25), Pair(48, 36))
}
