package platform.bots.minigames.soulwars

import content.minigame.soulwars.Graveyard
import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsListeners
import content.minigame.soulwars.SoulWarsTeam
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import platform.bots.minigames.Competence
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import platform.bots.minigames.Scan
import platform.bots.minigames.Tactics
import platform.bots.minigames.castlewars.CwCalls
import kotlin.random.Random

/**
 * How a bot plays Soul Wars. First what every player does: bandages, prayer, a fight with whoever is on it or close by (whom
 * and how well by its skill: [Pvp], [Tactics]). Then its job of the moment ([SwPlan]): the enemy avatar in a group, the
 * obelisk, fragments, a graveyard, bones, or home about its own avatar. An activity bar that runs low sends anyone after
 * something to fight, as the game puts the idle out.
 */
object SwBrains {
    fun play(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (SoulWarsGame.isGhost(p)) { bot.task = "a ghost"; return }
        if (p.skills.lifepoints <= 0 || p.locks.isMovementLocked) return
        rearm(p)
        // out of a spawn room or a graveyard pen first; a life that begins at home begins at the supply tables
        if (team.spawnRoom.insideBorder(p.location)) { newLife(bot); bot.memory["stock"] = bot.now; SoulWarsListeners.passBaseBarrier(p, team); return }
        Graveyard.values().firstOrNull { it.pen.insideBorder(p.location) }?.let { newLife(bot); SoulWarsListeners.passGraveBarrier(p, it); return }

        val plan = SwPlan.of(team)
        leaveBe(bot)
        val let = if (bot.now < (bot.memory["leaveUntil"] as? Int ?: 0)) bot.memory["leave"] else null
        val foes = plan.enemies().filter { it !== let && bot.canAttack(it) }
        val on = Pvp.attackers(bot, foes).firstOrNull()
        // the avatar only ever strikes with its fists, and a boost is worth most on something so well armoured
        val avatar = p.properties.combatPulse.let { it.isAttacking && it.getVictim() === SoulWarsGame.avatars[team.other] } && team.other.avatarPen.insideBorder(p.location)
        if (on == null && avatar) Pvp.raise(bot, Pvp.Style.MELEE) else Pvp.pray(bot, on)
        if (Tactics.heal(bot, SoulWars.BANDAGES, bot.profile.competence.eatAt)) { bot.task = "bandaging myself"; return }
        if (barred(bot, team)) return
        if (bot.busy() && !bot.fighting() && on == null) return
        if (!bot.fighting() && bot.fumble()) return

        val job = plan.job(bot)
        val storming = job == SwJob.PUSH && team.other.base.insideBorder(p.location)
        if (!storming && (on == null && loot(bot) || deliver(bot, team))) return
        // one without the Slayer for any creature has only the enemy to keep its activity bar up with, and starts in time to find them
        val bar = SoulWarsGame.activity(p)
        if (!bot.fighting() && (bar < SoulWarsGame.ACTIVITY_MAX / 3 || bar < SoulWarsGame.ACTIVITY_MAX / 2 && prey(bot, 64) == null) && reinforce(bot, team, foes)) return
        // a guard meets the enemy in its base before anything else, its activity bar included
        if (job == SwJob.GUARD && defend(bot, team, plan)) return
        if (react(bot, team, plan, job, foes, on)) return
        // the activity bar: a bot whose job has had nothing to do keeps it up as a player does, on a creature, else off to
        // where the creatures roam
        if (bar < SoulWarsGame.ACTIVITY_MAX / 2) { if (!hitting(bot) && !reinforce(bot, team, foes)) hunt(bot); return }
        if (stock(bot, team, job)) return
        when (job) {
            SwJob.PUSH -> push(bot, team, plan)
            SwJob.OBELISK -> hold(bot, SoulWars.OBELISK_AREA, "holding the obelisk")
            SwJob.HUNT -> slay(bot, team)
            SwJob.GRAVE -> hold(bot, wanted(team).area, "taking the ${wanted(team).name.lowercase()} graveyard")
            SwJob.GUARD -> guard(bot, team)
            SwJob.BURY -> bury(bot, team)
        }
    }

    private fun newLife(bot: MinigameBot) { for (k in listOf("stock", "round", "pvp:target", "fallback")) bot.memory.remove(k) }

    // ---- fighting ---------------------------------------------------------------------------------------------------

    /** A fight with whoever is about, before the job: true when the bot is in one (or has something to do for its side in it). */
    private fun react(bot: MinigameBot, team: SoulWarsTeam, plan: SwPlan, job: SwJob, foes: List<Player>, on: Player?): Boolean {
        val p = bot.player
        val mates = SoulWarsGame.playing.getValue(team).filter { SwPlan.alive(it) && it.location.withinDistance(p.location, 14) }
        val about = foes.filter { it.location.withinDistance(p.location, 12) }
        if (Tactics.spread(bot, mates, about)) return true
        // on a push it goes on: a death there costs a few seconds, a group that turns back costs the push
        if (job != SwJob.PUSH && Tactics.outmatched(bot, mates.count { it.location.withinDistance(p.location, 8) }, about.count { it.location.withinDistance(p.location, 8) })) {
            // back toward its own side of the field, to fight beside others there
            p.properties.combatPulse.stop()
            bot.task = "falling back to my team"
            SwRoutes.go(bot, SwPlan.centre(SwPlan.home(team)))
            return true
        }
        if (about.isEmpty() && Tactics.knows(bot, Competence.AVERAGE) && Tactics.tend(bot, SoulWars.BANDAGES, mates)) return true
        // on a push the ones who can hurt the avatar run past everyone and stay on it; the others see to its defenders
        if (job == SwJob.PUSH && plan.able(p) && (team.other.base.insideBorder(p.location) || on == null)) {
            if (p.properties.combatPulse.let { it.isAttacking && it.getVictim() is Player }) p.properties.combatPulse.stop()
            return false
        }
        val notice = when (job) { SwJob.OBELISK, SwJob.GRAVE, SwJob.GUARD -> 12; SwJob.PUSH -> 7; SwJob.HUNT, SwJob.BURY -> 4 }
        val near = (about.filter { it.location.withinDistance(p.location, notice) } + listOfNotNull(on)).distinct()
        if (near.isEmpty()) return false
        val current = Pvp.target(bot)?.takeIf { it in near }
        if (current == null && on == null && Random.nextDouble() >= 0.4 + bot.profile.aggression * 0.6) return false
        val allies = SoulWarsBots.bots.filter { it !== bot && it.player in mates }
        val pick = Tactics.clump(bot, near) ?: Pvp.choose(bot, near, allies) ?: return false
        Pvp.engage(bot, pick)
        return true
    }

    /** Someone it stands and can't get at (rocks, a barricade) is let be for a while. */
    private fun leaveBe(bot: MinigameBot) {
        val pulse = bot.player.properties.combatPulse
        val foe = pulse.getVictim() as? Player ?: return
        if (!pulse.isAttacking || !Tactics.stalled(bot, foe)) return
        bot.memory["leave"] = foe; bot.memory["leaveUntil"] = bot.now + 20
        pulse.stop()
    }

    /** Attacks a creature, an avatar or a barricade with its own style. */
    private fun strike(bot: MinigameBot, target: Entity) {
        if (Pvp.kit(bot) == Pvp.Style.MAGIC && bot.near(target.location, 10) && Pvp.cast(bot, target)) return
        if (bot.player.properties.combatPulse.let { it.getVictim() !== target || !it.isAttacking }) bot.attack(target)
    }

    /** Held up beside a barricade: the enemy's is blown up or hit down, its own side's stepped round. */
    private fun barred(bot: MinigameBot, team: SoulWarsTeam): Boolean {
        val p = bot.player
        val at = p.location
        if (bot.memory["stoodAt"] != at || p.properties.combatPulse.let { it.isAttacking && it.getVictim() is Player }) { bot.memory["stoodAt"] = at; bot.memory["stoodSince"] = bot.now }
        val walls = RegionManager.getLocalNPCs(at, 1).filter { it.isActive && (it.id == team.barricade || it.id == team.other.barricade) }
        val theirs = walls.firstOrNull { it.id == team.other.barricade }
        if (theirs != null && bot.canAttack(theirs)) {
            bot.task = "breaking a barricade"
            if (!p.inventory.contains(SoulWars.EXPLOSIVE_POTION, 1) || !bot.useItemOn(SoulWars.EXPLOSIVE_POTION, theirs)) strike(bot, theirs)
            return true
        }
        if (walls.isEmpty() || p.properties.combatPulse.isAttacking || bot.now - (bot.memory["stoodSince"] as Int) < 3) return false
        bot.memory["stoodSince"] = bot.now
        bot.task = "stepping round our barricade"
        SwRoutes.go(bot, at.transform(Random.nextInt(-3, 4), Random.nextInt(-3, 4), 0))
        return true
    }

    /**
     * Something that counts, for a bar that runs low: a hurt ally, an enemy in sight, a graveyard to take, and with all of
     * those wanting the place the enemy comes back into the game. False when there is a creature about for it instead.
     */
    private fun reinforce(bot: MinigameBot, team: SoulWarsTeam, foes: List<Player>): Boolean {
        val p = bot.player
        if (Tactics.tend(bot, SoulWars.BANDAGES, SoulWarsGame.playing.getValue(team).filter { SwPlan.alive(it) })) return true
        val enemy = foes.filter { it.location.withinDistance(p.location, 20) }.minByOrNull { it.location.getDistance(p.location) }
        if (enemy != null) {
            if (bot.near(enemy.location, 10)) Pvp.engage(bot, enemy) else SwRoutes.go(bot, enemy.location)
            bot.task = "intercepting ${enemy.username}"
            return true
        }
        if (prey(bot, 64) != null) return false
        val open = Graveyard.values().filter { SoulWarsGame.owner(it) != team }
        if (open.isNotEmpty()) { hold(bot, open[p.index % open.size].area, "contesting a graveyard"); return true }
        bot.task = "looking for a fight at their base"
        if (bot.near(team.other.baseOut, 6)) rounds(bot, team.other.baseOut, 5) else SwRoutes.go(bot, team.other.baseOut)
        return true
    }

    // ---- home -------------------------------------------------------------------------------------------------------

    /** A raider in its own base, the one nearest the avatar first unless a good player sees better: true when there is one. */
    private fun defend(bot: MinigameBot, team: SoulWarsTeam, plan: SwPlan): Boolean {
        val avatar = SoulWarsGame.avatars[team]?.location ?: team.avatarSpawn
        val raiders = plan.raiders().filter { bot.canAttack(it) }
        val first = raiders.minByOrNull { it.location.getDistance(avatar) } ?: return false
        if (Tactics.spread(bot, SoulWarsGame.playing.getValue(team), raiders)) return true
        val pick = Pvp.choose(bot, raiders.filter { it.location.withinDistance(bot.player.location, 10) }, SoulWarsBots.bots.filter { it !== bot && SoulWarsGame.teamOf(it.player) == team }) ?: first
        if (bot.near(pick.location, 14)) Pvp.engage(bot, pick) else SwRoutes.go(bot, pick.location)
        if (Random.nextInt(8) == 0) CwCalls.say(bot, listOf("Def avatar!", "They're on our avatar!", "Need help at base!", "Raid in our base!").random())
        bot.task = "defending the ${team.avatarName}"
        return true
    }

    /** Rounds about its own avatar, a barricade set in the way to it now and then. */
    private fun guard(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (p.inventory.contains(SoulWars.BARRICADE, 1)) {
            val spot = bot.memory.getOrPut("cadeSpot") { cadeSpot(team) } as Location
            val since = bot.memory.getOrPut("cadeSince") { bot.now } as Int
            bot.task = "setting up a barricade"
            if (p.location != spot && bot.now - since < 40) { SwRoutes.go(bot, spot); return }
            bot.memory.remove("cadeSpot"); bot.memory.remove("cadeSince")
            bot.interact(p.inventory.get(p.inventory.getSlot(Item(SoulWars.BARRICADE))), "set-up")
            bot.memory["cadeNext"] = bot.now + Random.nextInt(60, 120)
            return
        }
        if (Tactics.knows(bot, Competence.AVERAGE) && bot.now >= (bot.memory["cadeNext"] as? Int ?: 0) && SoulWarsGame.barricades.getValue(team).size < CADES && team.base.insideBorder(p.location)) {
            if (fetch(bot, team, team.barricadeTable, "a barricade")) return
        }
        hold(bot, team.avatarPen, "guarding the ${team.avatarName}")
    }
    /** Barricades a side's guards keep up, of the ten it may have. */
    private const val CADES = 4

    /** Where a barricade slows a raid: on the side of the avatar's pen that faces the field. */
    private fun cadeSpot(team: SoulWarsTeam): Location {
        val pen = team.avatarPen
        val x = if (team == SoulWarsTeam.BLUE) pen.northEastX + 1 else pen.southWestX - 1
        val near = { Location(x + Random.nextInt(-1, 2), Random.nextInt(pen.southWestY, pen.northEastY + 1), 0) }
        // apart from each other: a closed row would shut its own side in
        return (1..10).map { near() }.firstOrNull { t -> (-1..1).all { RegionManager.isTeleportPermitted(t.transform(0, it, 0)) } && SoulWarsGame.barricades.getValue(team).none { it.location.withinDistance(t, 3) } } ?: near()
    }

    /** Bandages it wants with it, by its skill. */
    private fun bandages(bot: MinigameBot) = when (bot.profile.competence) { Competence.NOVICE -> 1; Competence.AVERAGE -> 3; Competence.SKILLED -> 5; Competence.ELITE -> 7 }

    /**
     * To the tables by its avatar's den, at the start of a life at home and, for a good player hurt and out of bandages not far
     * from home, in between: bandages, and for one going on a push an explosive potion for the barricades there.
     */
    private fun stock(bot: MinigameBot, team: SoulWarsTeam, job: SwJob): Boolean {
        val p = bot.player
        if (bot.fighting()) return false
        val out = !p.inventory.contains(SoulWars.BANDAGES, 1)
        if (bot.memory["stock"] == null && out && (job == SwJob.GUARD || Tactics.knows(bot, Competence.SKILLED) && bot.hp < bot.maxHp * 0.6) &&
            p.location.withinDistance(team.avatarSpawn, 45) && bot.now >= (bot.memory["stockNext"] as? Int ?: 0)) bot.memory["stock"] = bot.now
        val since = bot.memory["stock"] as? Int ?: return false
        val potion = (job == SwJob.PUSH || SoulWarsBots.role(bot) == SwRole.FIGHTER) && Tactics.knows(bot, Competence.SKILLED) && !p.inventory.contains(SoulWars.EXPLOSIVE_POTION, 1)
        if (bot.now - since < 80 && p.inventory.freeSlots() > 4) {
            if (p.inventory.getAmount(SoulWars.BANDAGES) < bandages(bot)) { if (fetch(bot, team, team.bandageTable, "bandages") { SoulWarsListeners.take(p, SoulWars.BANDAGES, bandages(bot) - p.inventory.getAmount(SoulWars.BANDAGES)) }) return true }
            else if (potion && fetch(bot, team, team.potionTable, "an explosive potion")) return true
        }
        bot.memory.remove("stock"); bot.memory["stockNext"] = bot.now + 100
        return false
    }

    private fun fetch(bot: MinigameBot, team: SoulWarsTeam, id: Int, what: String, take: ((Scenery) -> Unit)? = null): Boolean {
        val table = tables.getOrPut(id) { team.base.let { b -> Scan.objects(b.southWestX, b.southWestY, b.northEastX, b.northEastY, 0) { it.id == id }.firstOrNull() } } ?: return false
        bot.task = "taking $what"
        // Take-X for a number of them, else Take-from
        if (bot.near(table.location, 2)) { if (take != null) take(table) else bot.interact(table, "take-from") } else SwRoutes.go(bot, table.location)
        return true
    }
    private val tables = HashMap<Int, Scenery?>()

    // ---- the field --------------------------------------------------------------------------------------------------

    /**
     * The enemy avatar: the group meets short of its base, then goes in together. Those with the Slayer for it are on it;
     * the rest stand by them for whoever comes to defend it ([react]).
     */
    private fun push(bot: MinigameBot, team: SoulWarsTeam, plan: SwPlan) {
        val p = bot.player
        val den = team.other.avatarSpawn
        val meet = SwPlan.centre(SwPlan.home(team.other)).let { Location((it.x + SoulWars.OBELISK_TILE.x) / 2, (it.y + SoulWars.OBELISK_TILE.y) / 2, 0) }
        if (bot.now - plan.pushSince < MEET_TICKS && !team.other.base.insideBorder(p.location)) {
            val here = SoulWarsGame.playing.getValue(team).count { SwPlan.alive(it) && it.location.withinDistance(meet, 9) }
            if (here < 6) { bot.task = "gathering for the avatar"; if (bot.near(meet, 6)) rounds(bot, meet, 4) else SwRoutes.go(bot, meet); return }
        }
        val avatar = SoulWarsGame.avatars[team.other]?.takeIf { it.isActive && it.skills.lifepoints > 0 }
        bot.task = "attacking the ${team.other.avatarName}"
        if (avatar == null || !bot.near(avatar.location, 9)) { SwRoutes.go(bot, avatar?.location ?: den); return }
        if (plan.able(p)) { strike(bot, avatar); bot.task = "attacking the ${team.other.avatarName}" }
        else { bot.task = "covering the ones on the avatar"; rounds(bot, avatar.location, 6) }
    }
    private const val MEET_TICKS = 60

    /** Fragments worth the walk to the obelisk: a novice runs over with each, a good player saves some up. */
    private fun load(bot: MinigameBot) = when (bot.profile.competence) { Competence.NOVICE -> 1; Competence.AVERAGE -> 2; else -> 3 }

    /** Hitting something that is still alive: what lies about a dead creature doesn't wait for the fight to be forgotten. */
    private fun hitting(bot: MinigameBot) = bot.player.properties.combatPulse.let { it.isAttacking && (it.getVictim()?.skills?.lifepoints ?: 0) > 0 }

    /** The fragments of what it has just killed, whatever its job. */
    private fun loot(bot: MinigameBot) = !hitting(bot) && pickUp(bot, SoulWars.SOUL_FRAGMENT, 5)

    /** Whoever carries a load, or a few and passes by, offers them while the obelisk is its side's. */
    private fun deliver(bot: MinigameBot, team: SoulWarsTeam): Boolean {
        val n = bot.player.inventory.getAmount(SoulWars.SOUL_FRAGMENT)
        if (n == 0 || SoulWarsGame.obeliskOwner != team || n < load(bot) && !bot.near(SoulWars.OBELISK_TILE, 20) && SoulWarsGame.ticksLeft >= 120) return false
        bot.task = "offering fragments"
        if (bot.near(SoulWars.OBELISK_TILE, 2)) SoulWarsGame.offerFragments(bot.player) else SwRoutes.go(bot, SoulWars.OBELISK_TILE)
        return true
    }

    /** Creatures for fragments; with a load in hand and the obelisk not its side's, off to take that. */
    private fun slay(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        val n = p.inventory.getAmount(SoulWars.SOUL_FRAGMENT)
        // with the obelisk in the enemy's hands a creature at hand comes before the walk there to fight for it
        if (n >= load(bot) && SoulWarsGame.obeliskOwner != team && (n >= 6 || prey(bot, 8) == null)) {
            if (Random.nextInt(12) == 0) CwCalls.say(bot, listOf("$n frags, take the ob!", "Need the obelisk!", "Everyone to the ob!").random())
            hold(bot, SoulWars.OBELISK_AREA, "taking the obelisk")
            return
        }
        if (hitting(bot)) return
        if (pickUp(bot, SoulWars.SOUL_FRAGMENT)) return
        hunt(bot)
    }

    /** The nearest jelly or pyrefiend it has the Slayer for, however far; with every one taken, the obelisk, where the enemy comes. */
    private fun hunt(bot: MinigameBot, vararg kinds: Int = intArrayOf(SoulWars.JELLY, SoulWars.PYREFIEND)) {
        val creature = prey(bot, 64, *kinds) ?: return hold(bot, SoulWars.OBELISK_AREA, "holding the obelisk")
        if (bot.near(creature.location, 14)) strike(bot, creature) else SwRoutes.go(bot, creature.location)
        bot.task = "hunting ${creature.name.lowercase()}s"
    }

    /** The nearest creature of [kinds] about, one nobody of its side is on before any other. */
    private fun prey(bot: MinigameBot, within: Int = 14, vararg kinds: Int = intArrayOf(SoulWars.JELLY, SoulWars.PYREFIEND)): NPC? {
        val taken = SoulWarsBots.bots.filter { it !== bot }.mapNotNull { b -> b.player.properties.combatPulse.takeIf { it.isAttacking }?.getVictim() }.toSet()
        return RegionManager.getLocalNPCs(bot.player.location, within).filter { it.id in kinds && it.skills.lifepoints > 0 && bot.canAttack(it) }
            .minByOrNull { it.location.getDistance(bot.player.location) + (if (it in taken) 25 else 0) - (if (it.id == SoulWars.JELLY) 10 else 0) } // a jelly holds two fragments
    }

    /**
     * Bones, to its own graveyard while its side holds it, else its base. With none lying about it gets them from the
     * pyrefiends once its avatar has lost levels to win back; until then it holds the graveyard.
     */
    private fun bury(bot: MinigameBot, team: SoulWarsTeam) {
        val p = bot.player
        if (hitting(bot)) return
        val bones = p.inventory.getAmount(SoulWars.BONES)
        val lying = if (bones < 4) pickUp(bot, SoulWars.BONES) else false
        if (lying) return
        if (bones > 0) {
            val area = Graveyard.values().filter { SoulWarsGame.owner(it) == team }.minByOrNull { SwPlan.centre(it).getDistance(p.location) }?.area ?: team.base
            if (area.insideBorder(p.location)) { bot.task = "burying bones"; SoulWarsGame.buryBones(p, Item(SoulWars.BONES)) }
            else { bot.task = "taking bones home"; SwRoutes.go(bot, area.randomWalkableLoc) }
            return
        }
        if (p.inventory.getAmount(SoulWars.SOUL_FRAGMENT) >= load(bot) && SoulWarsGame.obeliskOwner == team || pickUp(bot, SoulWars.SOUL_FRAGMENT)) { if (p.inventory.getAmount(SoulWars.SOUL_FRAGMENT) > 0) slay(bot, team); return }
        if (SoulWarsGame.avatarLevel.getValue(team) < SoulWars.START_SLAYER_LEVEL && bot.level(Skills.SLAYER) >= 30) return hunt(bot, SoulWars.PYREFIEND)
        hold(bot, SwPlan.home(team).area, "holding the graveyard")
    }

    /** The graveyard its side should have and has not: the one on its own side of the field first. */
    private fun wanted(team: SoulWarsTeam) = SwPlan.home(team).takeIf { SoulWarsGame.owner(it) != team } ?: SwPlan.home(team.other)

    /** A ground item of [id] in sight that the bot may take. */
    private fun pickUp(bot: MinigameBot, id: Int, within: Int = 10): Boolean {
        val p = bot.player
        val item = GroundItemManager.getItems().filter { it.id == id && it.isActive && it.location.withinDistance(p.location, within) && (!it.isPrivate || it.droppedBy(p)) }
            .minByOrNull { it.location.getDistance(p.location) } ?: return false
        bot.pickUp(item)
        bot.task = "picking up ${item.name.lowercase()}"
        return true
    }

    /** Takes or keeps a place: on its feet about it, from one spot to the next. */
    private fun hold(bot: MinigameBot, area: ZoneBorders, what: String) {
        bot.task = what
        if (bot.fighting()) return
        if (!area.insideBorder(bot.player.location)) { SwRoutes.go(bot, bot.memory.getOrPut("to:$area") { area.randomWalkableLoc } as Location); return }
        bot.memory.remove("to:$area")
        if (bot.now < (bot.memory["round"] as? Int ?: 0)) return
        bot.memory["round"] = bot.now + Random.nextInt(6, 16)
        SwRoutes.go(bot, area.randomWalkableLoc)
    }

    /** A few steps about [centre] now and then. */
    private fun rounds(bot: MinigameBot, centre: Location, r: Int) {
        if (bot.now < (bot.memory["round"] as? Int ?: 0)) return
        bot.memory["round"] = bot.now + Random.nextInt(8, 20)
        SwRoutes.go(bot, centre.transform(Random.nextInt(-r, r + 1), Random.nextInt(-r, r + 1), 0))
    }

    /** The next stack from the pack when the quiver runs low, as an archer carried spares. */
    private fun rearm(p: Player) {
        p.equipment.get(EquipmentContainer.SLOT_ARROWS)?.let { if (it.amount < 20) p.equipment.replace(Item(it.id, 200), EquipmentContainer.SLOT_ARROWS) }
    }
}
