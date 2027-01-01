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
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Sounds
import core.tools.RandomFunction

/**
 * The cellar under the water mill (stages 10 to 12), in a copy for each player: Sigmund, three senior guards and the
 * drilling machine. Sigmund prays against whatever hit him last, and against missiles while Zanik shoots at him, so
 * melee and magic win; at half his life he keeps protect from missiles for good. He escapes by ring of life. The
 * copy's south end leads into the real tunnel to the mines.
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
        val guards = ArrayList<NPC>()
        /** Sigmund has seen you, and the fight is on. */
        var confronted = false
        /** You have been down here before, and he has had his say. */
        var returning = false
        var warnedSouth = false
    }

    fun state(player: Player): State? = getAttribute<State?>(player, ATTR, null)
    fun inside(player: Player): Boolean { val s = state(player) ?: return false; return player.location.regionId == s.base.regionId }
    fun local(s: State, global: Location): Location = s.base.transform(global.x - 1984, global.y - 5056, 0)

    /** Down the trapdoor with Zanik in the crate, or back down to her. */
    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        val s = State(region.baseLocation)
        setAttribute(player, ATTR, s)
        registerMapZone(MillZone(), getRegionBorders(region.id))
        registerLogoutListener(player, LOGOUT_KEY) { p -> p.location = TRAPDOOR_OUTSIDE; cleanup(p) }
        // with no guard down yet he has his say (again): before 2027 the cellar stood empty, and some came this far without meeting him
        val returning = stage(player) > SIGMUND || vb(player, VB_MILL_GUARDS) > 0
        if (inEquipment(player, ZANIK_CRATE)) removeItem(player, Item(ZANIK_CRATE), Container.EQUIPMENT)
        DeathToTheDorgeshuun.setStage(player, SIGMUND)
        teleport(player, local(s, ARRIVAL))
        val zanik = DttdZanik.summon(player, DttdZanik.FOLLOWER_SHOWDOWN, local(s, ARRIVAL).transform(-1, 0, 0))
        if (stage(player) == SIGMUND) {
            val sig = SigmundNPC(SIGMUND_WAITING, local(s, SIGMUND_SPOT), player)
            sig.init()
            s.sigmund = sig
            setVb(player, VB_SIGMUND_PRESENT, 1)
            for (i in vb(player, VB_MILL_GUARDS) until 3) {
                val g = MillGuard(local(s, GUARD_SPOTS[i]), player)
                g.init()
                s.guards.add(g)
            }
        }
        if (stage(player) >= TUNNEL) breakMachine(s, instant = true)
        GameWorld.Pulser.submit(object : Pulse(4) {
            override fun pulse(): Boolean {
                if (state(player) !== s || !player.isActive) return true
                zanikShoots(player, s)
                return false
            }
        })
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

    /** The guards are set on you once Sigmund has spoken. */
    fun unleash(player: Player) {
        val s = state(player) ?: return
        s.guards.filter { it.isActive }.forEach { it.attack(player) }
        if (s.guards.none { it.isActive }) s.sigmund?.fight()
    }

    fun guardDown(player: Player) {
        val s = state(player) ?: return
        setVb(player, VB_MILL_GUARDS, minOf(3, vb(player, VB_MILL_GUARDS) + 1))
        if (vb(player, VB_MILL_GUARDS) >= 3) s.sigmund?.fight()
    }

    /** Zanik shoots a guard fighting you, or Sigmund once he fights. */
    private fun zanikShoots(player: Player, s: State) {
        val zanik = DttdZanik.current(player) ?: return
        if (!s.confronted || stage(player) != SIGMUND) return
        val target: NPC = s.guards.firstOrNull { it.isActive && it.skills.lifepoints > 0 } ?: s.sigmund?.takeIf { it.fighting } ?: return
        if (!zanik.location.withinDistance(target.location, 10) || !core.game.node.entity.combat.CombatSwingHandler.isProjectileClipped(zanik, target, false)) return // not through the rock
        zanik.faceLocation(target.location)
        animate(zanik, Animation(SHOOT_ANIM))
        DttdStoreroom.bolt(zanik, target, SHOOT_RELEASE)
        if (target is SigmundNPC) target.shotByZanik()
        else impact(target, RandomFunction.random(0, 7))
    }

    fun sigmundDown(player: Player) {
        val s = state(player) ?: return
        s.sigmund?.let { sendGraphics(Graphics(VANISH_GFX), it.location) }
        s.sigmund = null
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

    private fun stats() {
        for ((skill, level) in listOf(Skills.ATTACK to 47, Skills.STRENGTH to 47, Skills.DEFENCE to 50, Skills.HITPOINTS to 60, Skills.MAGIC to 1, Skills.RANGE to 1)) {
            skills.setStaticLevel(skill, level)
            skills.setLevel(skill, level)
        }
    }

    override fun init() {
        super.init()
        stats()
        skills.lifepoints = 60
    }

    fun fight() {
        if (fighting || !isActive) return
        fighting = true
        pray(DttdMill.SIGMUND_MELEE, null)
        attack(owner)
    }

    private fun pray(id: Int, chat: String?) {
        if (this.id == id) return
        val lp = skills.lifepoints
        transform(id)
        stats()
        skills.lifepoints = lp
        if (chat != null) sendChat(this, chat)
    }

    private fun secondPhase() = skills.lifepoints <= 30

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
        if (secondPhase()) return
        when (style) {
            CombatStyle.MELEE -> pray(DttdMill.SIGMUND_MELEE, "Saradomin protect me from melee!")
            CombatStyle.MAGIC -> pray(DttdMill.SIGMUND_MAGIC, "Saradomin protect me from magic!")
            CombatStyle.RANGE -> pray(DttdMill.SIGMUND_RANGED, "Saradomin protect me from ranged!")
        }
    }

    override fun finalizeDeath(killer: Entity?) {
        super.finalizeDeath(killer)
        clear()
        DttdMill.sigmundDown(owner)
    }
}

/** A senior guard in the cellar. */
class MillGuard(location: Location, val owner: Player) : NPC(DttdMill.GUARD, location) {
    init {
        isWalks = false
        isRespawn = false
    }

    override fun init() {
        super.init()
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) { skills.setStaticLevel(skill, 22); skills.setLevel(skill, 22) }
        skills.setStaticLevel(Skills.HITPOINTS, 31); skills.setLevel(Skills.HITPOINTS, 31); skills.lifepoints = 31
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

class MillZone : MapZone("Water mill cellar", true, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS) {
    override fun locationUpdate(e: Entity, last: Location?) { // null for an NPC's first step: not allowed for, it threw as Zanik was summoned in, and the cellar stood empty
        if (e is Player) DttdMill.step(e)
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
