package content.quest.deathtothedorgeshuun

import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MACHINE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.SIGMUND
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TUNNEL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_MILL_GUARDS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SIGMUND_PRESENT
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_CRATE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.stage
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.vb
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.setVb
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Sounds
import core.tools.RandomFunction
import kotlin.math.abs

/**
 * The cellar under the water mill (stages 10 to 12), in a copy for each player: Sigmund, three guards and the drilling
 * machine. All four set on you at once, and only Sigmund has to fall. He prays against whatever hit him last, and against
 * missiles for good once the guards are down and Zanik shoots at him, so melee and magic win. He escapes by
 * ring of life. The copy's south end leads into the real tunnel to the mines.
 *
 * Multicombat: no source says so in words. In the wikis' pictures of the fight a guard is fought by you and
 * Zanik at once with Sigmund beside him, the guides have all of them attack you together and have you line the guards up,
 * and OSRS lets you go for Sigmund while his guards are on you, which single combat would refuse.
 */
object DttdMill {
    const val REGION = 8015
    private const val ATTR = "dttd:mill"
    private const val LOGOUT_KEY = "dttd-mill"
    const val GUARD = 4336
    const val SIGMUND_WAITING = 4331
    const val SIGMUND_MELEE = 4332
    const val SIGMUND_RANGED = 4333
    const val SIGMUND_MAGIC = 4334
    const val SIGMUND_VS_ZANIK = 4335
    const val MACHINE_BREAKING = 15714
    const val MACHINE_BROKEN = 15715

    // global tiles of region 8015, the copy's template
    val ARRIVAL: Location = Location.create(2023, 5087, 0)
    val SIGMUND_SPOT: Location = Location.create(2000, 5087, 0)
    val GUARD_SPOTS = arrayOf(Location.create(2001, 5089, 0), Location.create(2002, 5086, 0), Location.create(2001, 5084, 0))
    /** The east edge of the west room, in the copy. */
    private const val WEST_ROOM = 2007 - 1984
    val MACHINE_SPOT: Location = Location.create(1997, 5087, 0)
    val TRAPDOOR_OUTSIDE: Location = Location.create(3230, 3287, 0)
    /** The tunnel south of the cellar, outside the copy: the real corridor by the blocked tunnel to the mines. */
    val CORRIDOR: Location = Location.create(3245, 9662, 0)
    val REAL_CELLAR: Location = Location.create(3238, 9695, 0) // tile: 3239,9694 is not a tile to stand on

    class State(val base: Location) {
        var sigmund: SigmundNPC? = null
        var zanik: NPC? = null
        val guards = ArrayList<NPC>()
        /** Sigmund has seen you, and the fight is on. */
        var confronted = false
        /** You have been down here before, and he has had his say. */
        var returning = false
        var warnedSouth = false
        /** The tick Zanik's crossbow is ready again. */
        var nextShot = 0
        fun foes(): List<NPC> = (guards + listOfNotNull(sigmund)).filter { it.isActive && it.skills.lifepoints > 0 }
    }

    fun state(player: Player): State? = getAttribute<State?>(player, ATTR, null)
    fun inside(player: Player): Boolean { val s = state(player) ?: return false; return player.location.regionId == s.base.regionId }
    fun local(s: State, global: Location): Location = s.base.transform(global.x - 1984, global.y - 5056, 0)

    /** Down the trapdoor with Zanik in the crate, or back down to her. */
    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        val s = State(region.baseLocation)
        setAttribute(player, ATTR, s)
        registerMapZone(MillZone(s), getRegionBorders(region.id))
        region.toggleMulticombat()
        registerLogoutListener(player, LOGOUT_KEY) { p -> p.location = TRAPDOOR_OUTSIDE; cleanup(p) }
        // with no guard down yet he has his say (again): before 2027 the cellar stood empty, and some came this far without meeting him
        val returning = stage(player) > SIGMUND || vb(player, VB_MILL_GUARDS) > 0
        if (inEquipment(player, ZANIK_CRATE)) removeItem(player, Item(ZANIK_CRATE), Container.EQUIPMENT)
        DeathToTheDorgeshuun.setStage(player, SIGMUND)
        teleport(player, local(s, ARRIVAL))
        val zanik = DttdZanik.summon(player, DttdZanik.FOLLOWER_SHOWDOWN, local(s, ARRIVAL).transform(-1, 0, 0))
        if (stage(player) == SIGMUND) {
            setVb(player, VB_MILL_GUARDS, 0) // leave, or die, and all of them stand here again
            val sig = SigmundNPC(SIGMUND_WAITING, local(s, SIGMUND_SPOT), player)
            sig.init()
            s.sigmund = sig
            setVb(player, VB_SIGMUND_PRESENT, 1)
            for (i in 0 until 3) {
                val g = MillGuard(local(s, GUARD_SPOTS[i]), player)
                g.init()
                s.guards.add(g)
            }
        }
        if (stage(player) >= TUNNEL) breakMachine(s, instant = true)
        s.zanik = zanik
        zanik.battle = { zanikFights(player, s, zanik) }
        s.returning = returning
        runTask(player, 2) {
            if (!returning) openDialogue(player, MillTalk(player.username, "arrive"), zanik)
            else DttdZanik.open(player, "reenter", zanik)
        }
    }

    fun cleanup(player: Player) {
        val s = state(player) ?: return
        s.sigmund?.clear()
        s.guards.forEach { it.clear() }
        removeAttribute(player, ATTR)
        clearLogoutListener(player, LOGOUT_KEY)
        DttdZanik.leave(player, toCellar = false)
    }

    /**
     * Sigmund, his guards and the machine are in the room to the west, 23 tiles from the ladder and out of sight of it:
     * they have their say, and attack, when you walk in on them.
     */
    private fun confront(player: Player, s: State) {
        if (s.confronted || stage(player) != SIGMUND) return
        s.confronted = true
        if (s.returning) return unleash(player)
        player.walkingQueue.reset()
        openDialogue(player, MillTalk(player.username, "confront"), s.sigmund ?: return)
    }

    /** Sigmund and the guards are set on you once he has spoken. */
    fun unleash(player: Player) {
        val s = state(player) ?: return
        s.guards.filter { it.isActive }.forEach { it.attack(player) }
        s.sigmund?.fight()
    }

    fun guardDown(player: Player) {
        val s = state(player) ?: return
        if (s.sigmund == null) return // he is gone, and they with him
        setVb(player, VB_MILL_GUARDS, minOf(3, vb(player, VB_MILL_GUARDS) + 1))
    }

    /**
     * Zanik's part, a tick at a time: the guards first, then Sigmund. She picks a tile with a clear shot, out of arm's
     * reach and nobody's but hers, keeps to it while the shot stays clear, and follows you again when there is nobody
     * left to shoot. A guard at her own throat she shoots where she stands. False when there is nothing for her to do.
     */
    private fun zanikFights(player: Player, s: State, zanik: ZanikFollower): Boolean {
        if (state(player) !== s || !s.confronted || stage(player) != SIGMUND) return false
        if (s.sigmund?.fighting != true || !player.location.withinDistance(zanik.location, 14)) return false
        val foes = s.foes()
        val target = s.guards.firstOrNull { it in foes } ?: s.sigmund?.takeIf { it in foes } ?: return false
        zanik.pulseManager.clear(PulseType.STANDARD) // the walk after you
        if (zanik.walkingQueue.isMoving) return true
        val cornered = target.properties.combatPulse.getVictim() === zanik
        if (!shootsFrom(zanik.location, target, foes, if (cornered) 1 else 2)) {
            val to = stand(player, zanik, target, foes)
            if (to != null) { forceWalk(zanik, to, "smart"); return true }
            if (!shootsFrom(zanik.location, target, foes, 1)) return false // no clear shot to be had: after you, till there is
        }
        zanik.face(target)
        if (GameWorld.ticks < s.nextShot) return true
        s.nextShot = GameWorld.ticks + SHOOT_SPEED
        animate(zanik, Animation(SHOOT_ANIM))
        val lands = DttdStoreroom.bolt(zanik, target, SHOOT_RELEASE)
        later(lands / 30 + 1) { if (state(player) === s && target in s.foes()) shotByZanik(player, zanik, target) }
        return true
    }

    /** Not runTask: on the player it would end their own attack. */
    fun later(ticks: Int, act: () -> Unit) = GameWorld.Pulser.submit(object : Pulse(ticks) {
        override fun pulse(): Boolean { act(); return true }
    })

    private fun shootsFrom(at: Location, target: NPC, foes: List<NPC>, reach: Int): Boolean =
        gap(at, target.location) in reach..SHOOT_RANGE && foes.none { it.location == at } && clearShot(at, target.location)

    private fun gap(a: Location, b: Location) = maxOf(abs(a.x - b.x), abs(a.y - b.y))
    private fun clearShot(from: Location, to: Location) =
        Pathfinder.PROJECTILE.find(from, 1, to, 1, 1, 0, 0, 0, false, RegionManager::getClippingFlag).isSuccessful

    /** The nearest tile to shoot [target] from, two tiles off everyone who fights, and rather three. */
    private fun stand(player: Player, zanik: NPC, target: NPC, foes: List<NPC>): Location? {
        val at = zanik.location
        return (-6..6).flatMap { x -> (-6..6).map { y -> at.transform(x, y, 0) } }
            .filter { it != player.location && it != at && RegionManager.isTeleportPermitted(it) && shootsFrom(it, target, foes, 2) }
            .map { it to foes.minOf { f -> gap(it, f.location) } }.filter { it.second >= 2 }
            .sortedBy { (to, room) -> to.getDistance(at) + if (room >= 3) 0 else 3 }.take(12)
            .firstOrNull { (to, _) ->
                val path = Pathfinder.find(zanik, to)
                path.isSuccessful && !path.isMoveNear && !crosses(at, path, foes)
            }?.first
    }

    /** Whether a walk from [from] goes over a tile one of [foes] stands on. */
    private fun crosses(from: Location, path: core.game.world.map.path.Path, foes: List<NPC>): Boolean {
        var x = from.x; var y = from.y
        for (p in path.points) while (x != p.x || y != p.y) {
            x += p.x.compareTo(x); y += p.y.compareTo(y)
            if (foes.any { it.location.x == x && it.location.y == y }) return true
        }
        return false
    }

    /** Her bolt lands: what is hit cries out and flinches. A guard you are not fighting turns on her. */
    private fun shotByZanik(player: Player, zanik: ZanikFollower, target: NPC) {
        val hit = if (target is SigmundNPC && target.praysMissiles()) 0 else RandomFunction.random(0, 7)
        animate(target, target.properties.defenceAnimation)
        if (hit > 0) target.getAudio(1)?.let { playGlobalAudio(target.location, it.id) }
        impact(target, hit)
        if (target is SigmundNPC) target.shotByZanik()
        else if (target is MillGuard && GameWorld.ticks - target.struck > 8 && target.properties.combatPulse.getVictim() !== zanik) target.attack(zanik)
    }

    fun sigmundDown(player: Player) {
        val s = state(player) ?: return
        s.sigmund = null
        s.guards.forEach { it.clear() } // his guards go with him
        setVb(player, VB_SIGMUND_PRESENT, 0)
        DeathToTheDorgeshuun.setStage(player, MACHINE)
        openDialogue(player, MillTalk(player.username, "defeated"), DttdZanik.current(player) ?: return)
    }

    /** Smash on the drilling machine. */
    fun smash(player: Player, node: Scenery) {
        val s = state(player)
        when {
            s == null || stage(player) < SIGMUND -> sendMessage(player, "Nothing interesting happens.")
            stage(player) == SIGMUND -> sendDialogue(player, "You should deal with Sigmund first.")
            stage(player) == MACHINE -> {
                lock(player, 4)
                animate(player, Animation(SMASH_ANIM))
                playAudio(player, Sounds.SMASH_MACHINE_1093)
                runTask(player, 2) {
                    breakMachine(s, instant = false)
                    DeathToTheDorgeshuun.setStage(player, TUNNEL)
                    sendNPCDialogue(player, Z, "Now let's get back to Dorgesh-Kaan to tell them what happened! We can go south along the tunnel Sigmund has dug.", ChatAnim.OLD_HAPPY)
                }
            }
            else -> sendMessage(player, "The machine is broken beyond repair.")
        }
    }

    private fun breakMachine(s: State, instant: Boolean) {
        val machine = getScenery(local(s, MACHINE_SPOT)) ?: return
        if (instant) { replaceScenery(machine, MACHINE_BROKEN, -1); return }
        replaceScenery(machine, MACHINE_BREAKING, -1)
        // it shakes, then flies apart (its own animation: 170 cycles)
        val middle = machine.location.transform(1, 1, 0)
        sendGraphics(Graphics(SMOKE_GFX, 0, 75), middle)
        for ((i, to) in listOf(middle.transform(3, 1, 0), middle.transform(2, -3, 0), middle.transform(3, -1, 0)).withIndex())
            spawnProjectile(middle, to, PART_GFX + i, 40, 0, 75, 110, 30)
        GameWorld.Pulser.submit(object : Pulse(6) {
            override fun pulse(): Boolean {
                getScenery(local(s, MACHINE_SPOT))?.let { replaceScenery(it, MACHINE_BROKEN, -1) }
                return true
            }
        })
    }

    /** Climb-up on the cellar's ladder. */
    fun ladder(player: Player) {
        if (!inside(player)) return climb(player, TRAPDOOR_OUTSIDE)
        if (stage(player) in SIGMUND..TUNNEL) return openDialogue(player, MillTalk(player.username, if (stage(player) == TUNNEL) "ladder_done" else "ladder_fight"), DttdZanik.current(player) ?: NPC(Z, player.location))
        climb(player, TRAPDOOR_OUTSIDE)
    }

    fun climb(player: Player, to: Location) {
        animate(player, Animation(828))
        lock(player, 2)
        runTask(player, 1) {
            cleanup(player)
            teleport(player, to)
        }
    }

    /** Walking in the copy: its west room is Sigmund's, its south end the way to the tunnel. */
    fun step(player: Player) {
        val s = state(player) ?: return
        if (inside(player) && player.location.x - s.base.x <= WEST_ROOM) confront(player, s)
        if (player.location.y - s.base.y > 1) return
        when (stage(player)) {
            SIGMUND, MACHINE -> if (!s.warnedSouth) {
                s.warnedSouth = true
                openDialogue(player, MillTalk(player.username, if (stage(player) == SIGMUND) "tunnel_early" else "tunnel_machine"), DttdZanik.current(player) ?: NPC(Z, player.location))
            }
            TUNNEL -> {
                cleanup(player)
                teleport(player, CORRIDOR)
                DttdZanik.summon(player, DttdZanik.FOLLOWER_SHOWDOWN, CORRIDOR.transform(0, 1, 0))
            }
        }
    }

    /** Unblock on the tunnel to the mines. */
    fun unblock(player: Player) {
        when (stage(player)) {
            TUNNEL -> {
                DttdZanik.leave(player, toCellar = false)
                DttdCutscenes.finale(player)
            }
            SIGMUND, MACHINE -> openDialogue(player, MillTalk(player.username, if (stage(player) == SIGMUND) "tunnel_early" else "tunnel_machine"), DttdZanik.current(player) ?: NPC(Z, player.location))
            else -> sendMessage(player, "The tunnel is blocked.")
        }
    }

    const val SMASH_ANIM = 401
    const val SHOOT_ANIM = 5998 // dttd_zanik_firing_crossbow (drawn already, where the store rooms' draws it)
    const val SHOOT_RELEASE = 41 // the cycle it kicks back
    const val SHOOT_SPEED = 4
    const val SHOOT_RANGE = 8
    const val VANISH_GFX = 691 // dttd_sigmund_vanish
    const val SMOKE_GFX = 700 // dttd_drill_machine_smashing_smoke
    const val PART_GFX = 701 // to 703, dttd_drill_machine_broken_parts_proj_1 to 3
}

/** Sigmund in the cellar. */
class SigmundNPC(id: Int, location: Location, val owner: Player) : NPC(id, location) {
    var fighting = false

    init {
        isWalks = false
        isRespawn = false
    }

    fun fight() {
        if (fighting || !isActive) return
        fighting = true
        pray(DttdMill.SIGMUND_MELEE, null)
        attack(owner)
    }

    /** Nor does he give up, though his guards stand in his way. */
    override fun tick() {
        super.tick()
        if (fighting && isActive && properties.combatPulse.getVictim() == null && skills.lifepoints > 0) attack(owner)
    }

    private fun pray(id: Int, chat: String?) {
        if (this.id == id) return
        transformWithHpCarryover(id)
        if (chat != null) sendChat(this, chat)
    }

    fun praysMissiles() = id == DttdMill.SIGMUND_RANGED || id == DttdMill.SIGMUND_VS_ZANIK

    fun shotByZanik() {
        if (!fighting) return
        pray(DttdMill.SIGMUND_VS_ZANIK, if (id != DttdMill.SIGMUND_VS_ZANIK) "Saradomin protect me from this foul goblin!" else null)
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        if (!fighting) { state.neutralizeHits(); return }
        if (state.attacker !is Player) return
        val style = state.style ?: state.attacker.properties.combatPulse.style
        val protects = when (id) {
            DttdMill.SIGMUND_MELEE -> CombatStyle.MELEE
            DttdMill.SIGMUND_MAGIC -> CombatStyle.MAGIC
            else -> CombatStyle.RANGE
        }
        if (style == protects) { state.neutralizeHits(); return }
        if (id == DttdMill.SIGMUND_VS_ZANIK) return // out of spite for her he prays against nothing else from then on
        when (style) {
            CombatStyle.MELEE -> pray(DttdMill.SIGMUND_MELEE, "Saradomin protect me from melee!")
            CombatStyle.MAGIC -> pray(DttdMill.SIGMUND_MAGIC, "Saradomin protect me from magic!")
            CombatStyle.RANGE -> pray(DttdMill.SIGMUND_RANGED, "Saradomin protect me from ranged!")
        }
    }

    /** The ring of life takes him: no fall and no cry, his own puff of light with the sound of a teleport (his config's third). */
    override fun commenceDeath(killer: Entity?) {
        super.commenceDeath(killer)
        sendGraphics(Graphics(DttdMill.VANISH_GFX), location)
        DttdMill.later(1) { isInvisible = true }
    }

    override fun finalizeDeath(killer: Entity?) {
        super.finalizeDeath(killer)
        clear()
        DttdMill.sigmundDown(owner)
    }
}

/** A guard in the cellar. */
class MillGuard(location: Location, val owner: Player) : NPC(DttdMill.GUARD, location) {
    /** The tick you last struck at him: a guard you leave alone goes for Zanik when she shoots him. */
    var struck = -100

    init {
        isWalks = false
        isRespawn = false
    }

    /** He does not give up, though the others stand in his way. */
    override fun tick() {
        super.tick()
        if (isActive && DttdMill.state(owner)?.let { it.sigmund?.fighting == true } == true && properties.combatPulse.getVictim() == null && skills.lifepoints > 0) attack(owner)
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        if (state.attacker !is Player) return
        struck = GameWorld.ticks
        if (properties.combatPulse.getVictim() !== state.attacker) attack(state.attacker)
    }

    override fun finalizeDeath(killer: Entity?) {
        super.finalizeDeath(killer)
        clear()
        DttdMill.guardDown(owner)
    }
}

class MillTalk(val n: String, val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }
        label("arrive")
            npc(ChatAnim.OLD_HAPPY, Z, "It worked! Now we've just got to deal with Sigmund!")
        label("confront")
            npc(ChatAnim.ANGRY, DttdMill.SIGMUND_WAITING, "$n! You and your goblin friend have interfered for the last time! Guards, kill them!")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "I won't let you destroy my home, Sigmund!")
            exec { player, _ -> DttdMill.unleash(player) }
        label("defeated")
            npc(ChatAnim.ANGRY, DttdMill.SIGMUND_MELEE, "Curse you, $n, and your goblin friend! You win this time, but we will meet again!")
            npc(ChatAnim.OLD_DISTRESSED, Z, "What happened? He vanished!")
            player("He must have had a ring of life! It looks like he got away from us this time, Zanik.")
            npc(ChatAnim.OLD_HAPPY, Z, "The important thing is we stopped him! Now let's smash that machine and then get back to Dorgesh-Kaan!")
        label("ladder_fight")
            npc(ChatAnim.OLD_DISTRESSED, Z, "Don't leave me, $n! I can't defeat Sigmund without you!")
            goto("ladder_menu")
        label("ladder_done")
            npc(ChatAnim.OLD_NORMAL, Z, "There's no need to go that way, $n! We can go south along the tunnel to the Dorgeshuun mine.")
            goto("ladder_menu")
        label("ladder_menu")
            options(DialogueOption("stay", "Okay, I'll stay!"), DialogueOption("back", "Don't worry, I'll be back!"))
        label("stay")
            exec { _, _ -> }
        label("back")
            npc(ChatAnim.OLD_DISTRESSED, Z, "Hurry, $n!")
            exec { player, _ -> DttdMill.climb(player, DttdMill.TRAPDOOR_OUTSIDE) }
        label("tunnel_early")
            npc(ChatAnim.OLD_NORMAL, Z, "This must lead to the Dorgeshuun mines! Sigmund must mean the water to run through here and flood the city!")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "We've got to stop him, $n!")
        label("tunnel_machine")
            npc(ChatAnim.OLD_NORMAL, Z, "We can't just leave that machine there for someone else to complete! We should smash it beyond repair before returning home!")
    }
}

class MillZone(val s: DttdMill.State) : MapZone("Water mill cellar", true, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS) {
    override fun locationUpdate(e: Entity, last: Location?) { // null for an NPC's first step: not allowed for, it threw as Zanik was summoned in, and the cellar stood empty
        if (e is Player) DttdMill.step(e)
    }

    /** Sigmund, his guards and Zanik walk through nobody: not each other, and not her. */
    override fun move(e: Entity, from: Location, to: Location): Boolean = when {
        !s.confronted || e !is SigmundNPC && e !is MillGuard && e !== s.zanik -> true
        else -> s.foes().none { it !== e && it.location == to } && s.zanik?.takeIf { it !== e && it.isActive }?.location != to
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player && !logout && DttdMill.state(e) != null && !DttdMill.inside(e)) DttdMill.cleanup(e)
        return super.leave(e, logout)
    }

    /** The quest's own fight: nothing is lost, and the player wakes outside the mill. */
    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player) return false
        DttdMill.cleanup(e)
        e.properties.teleportLocation = DttdMill.TRAPDOOR_OUTSIDE
        return true
    }
}
