package content.quest.dreammentor

import content.quest.dreammentor.DreamMentor.Companion.DREAM
import content.quest.dreammentor.DreamMentor.Companion.WON
import content.quest.lunardiplomacy.LunarDiplomacyListeners
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * Cyrisus's dream (2009 wiki): a private copy of the arena (plane 2 of region 7248, 1806-1840 x 5135-5167, the lectern
 * "Our lives" at its north) for each pair of dreamers. His four fears come one after another, each rising where the
 * last fell: the Inadequacy (melee, and ranged from out of reach, calling up Doubts), the Everlasting, the Untouchable
 * and the Illusive (which burrows away after two hits). Prayer does nothing there and nothing teleports out but the
 * lectern. Cyrisus follows, heals, casts Vengeance on the player, teleports clear of the fears, and joins in once the
 * player's fighting has filled his courage; the Illusive is his to stomp. A death in the dream is a safe death: the
 * dreamer wakes beside the brazier with everything, and the fight starts again next time.
 */
object DreamFight {
    const val REGION = 7248
    const val LECTERN = 11398   // "Our lives": Read, Leave
    val START: Location = Location.create(1822, 5162, 2)
    val CYRISUS_START: Location = Location.create(1826, 5162, 2)
    val FIRST_FEAR: Location = Location.create(1823, 5149, 2)
    const val ARENA_X0 = 1808; const val ARENA_X1 = 1838; const val ARENA_Y0 = 5137; const val ARENA_Y1 = 5163
    const val ATTR_RUN = "dream:fight"
    const val ATTR_OWNER = "dream:owner"
    const val COURAGE_DAMAGE = 200   // the player's damage to the fears that fills Cyrisus's courage

    val FEARS = intArrayOf(DreamNpcs.INADEQUACY, DreamNpcs.EVERLASTING, DreamNpcs.UNTOUCHABLE, DreamNpcs.ILLUSIVE)
    // spawn animation and spotanim of each fear, and the spotanim of each turning into the next (gameval DREAM_*)
    val SPAWN_ANIM = intArrayOf(6354, 6356, 6332, 6348)
    val SPAWN_GFX = intArrayOf(1065, 1071, 1069, 1073)
    val TRANSFORM_GFX = intArrayOf(1068, 1072, 1070, -1)

    class Run(val base: Location, val owner: String) {
        var cyrisus: NPC? = null
        var fear: NPC? = null
        var index = 0
        var damage = 0
        var ending = false
        val doubts = ArrayList<NPC>()
        fun local(g: Location): Location = base.transform(g.x - 1792, g.y - 5120, g.z)
        fun player(): Player? = Repository.getPlayerByName(owner)
    }

    fun run(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)

    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        DreamFightZone.ensure()
        DreamFightZone.registerRegion(region.id)
        val run = Run(region.baseLocation, player.username)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, ATTR_RUN) { p -> end(p); p.location = brazier() }
        sendMessage(player, "You drink the Potion of Shared Dreaming and breathe in the brazier's smoke...")
        teleport(player, run.local(START), TeleportManager.TeleportType.LUNAR)
        setVarbit(player, DreamMentor.VB_DAMAGE, 0, true)
        runTask(player, 4) {
            if (run(player) !== run) return@runTask
            val c = NPC.create(DreamNpcs.FIGHTER[DreamMentor.combatType(player)], run.local(CYRISUS_START))
            c.isRespawn = false
            c.init()
            setAttribute(c, ATTR_OWNER, player.username)
            run.cyrisus = c
            openOverlay(player, Components.DREAM_TITLE_524)
            courage(player, run)
            if (getVarbit(player, DreamMentor.VB_DREAM_SEEN) == 0) {
                setVarbit(player, DreamMentor.VB_DREAM_SEEN, 1, true)
                spawnFear(player, run, run.local(FIRST_FEAR), -1)
                DreamTalk.open(player, intro(c.id))
            } else spawnFear(player, run, run.local(FIRST_FEAR), -1)
        }
    }

    private fun intro(c: Int) = script(c) {
        p("Arrghhh!!!", "What on Gielinor is that?", "...", "Cyrisus?", "Cyrisus...")
        n("That lectern is rather pretty."); p("Cyrisus."); n("Yes?"); p("Turn.", "Around."); n("Huh?", "Arghh!", "What's that?")
        p("Don't ask me, it's your dream!", "You must really be afraid of combat!"); n("Why?")
        p("What do you mean 'why'? This huge creature must symbolise your fears!"); n("I'm guessing we're going to be fighting my fears.")
        p("Cyrisus. Let's do this!"); n("I'm still scared. Show me how you fight, and I should gain courage.")
    }

    fun spawnFear(player: Player, run: Run, at: Location, previous: Int) {
        val id = FEARS[run.index]
        if (previous >= 0 && TRANSFORM_GFX[previous] != -1) sendGraphics(Graphics(TRANSFORM_GFX[previous]), at)
        val fear = NPC.create(id, at)
        fear.isRespawn = false
        fear.isAggressive = true
        fear.init()
        setAttribute(fear, ATTR_OWNER, player.username)
        run.fear = fear
        animate(fear, SPAWN_ANIM[run.index], true)
        sendGraphics(Graphics(SPAWN_GFX[run.index]), at)
        if (id == DreamNpcs.INADEQUACY) sendChat(fear, "Graaaaarrr!")
        runTask(fear, 3) { if (fear.isActive && player.isActive) fear.attack(player) }
    }

    /** A fear fell: the next rises where it stood. */
    fun fearDied(fear: NPC) {
        val player = Repository.getPlayerByName(getAttribute(fear, ATTR_OWNER, "")) ?: return
        val run = run(player) ?: return
        if (run.fear !== fear) return
        val previous = run.index
        run.index++
        if (run.index >= FEARS.size) return
        val at = fear.location
        runTask(player, 2) { if (run(player) === run) spawnFear(player, run, at, previous) }
    }

    fun courage(player: Player, run: Run) {
        val pct = minOf(100, run.damage * 100 / COURAGE_DAMAGE)
        setVarbit(player, DreamMentor.VB_DAMAGE, pct, true)
        setInterfaceText(player, "Cyrisus' Courage", Components.DREAM_TITLE_524, 1)
        setInterfaceText(player, "$pct%", Components.DREAM_TITLE_524, 2)
    }

    fun brave(player: Player) = minOf(100, (run(player)?.damage ?: 0) * 100 / COURAGE_DAMAGE) >= 100

    fun inArena(run: Run, l: Location): Location {
        val x = (l.x - run.base.x + 1792).coerceIn(ARENA_X0, ARENA_X1)
        val y = (l.y - run.base.y + 5120).coerceIn(ARENA_Y0, ARENA_Y1)
        return run.local(Location.create(x, y, 2))
    }

    fun randomTile(run: Run): Location =
        run.local(Location.create(RandomFunction.random(ARENA_X0, ARENA_X1), RandomFunction.random(ARENA_Y0, ARENA_Y1 - 4), 2))

    /** The Illusive at its last: Cyrisus stomps it, and the dream is over. */
    fun stomp(player: Player, run: Run, illusive: NPC) {
        if (run.ending) return
        run.ending = true
        illusive.lock(30)
        illusive.impactHandler.setDisabledTicks(30)
        animate(illusive, 6350, true)
        player.pulseManager.clear()
        val c = run.cyrisus
        val steps = script(c?.id ?: DreamNpcs.FIGHTER[0]) {
            p("Now, now, now! Cyrisus! Get it!"); n("Okay! Take this!")
            act { _ ->
                if (c != null) { c.walkingQueue.reset(); c.faceLocation(illusive.location); animate(c, 6301, true) }
                animate(illusive, 6351, true)
                sendGraphics(Graphics(1075), illusive.location)
            }
            p("You did it!"); n("I did! Yes! Thanks!"); p("I knew you'd do it."); n("What now?")
            p("Back to reality, I suppose, and on to the Oneiromancer!"); n("See you there!"); p("Okay!")
            act { pl -> won(pl) }
        }
        DreamTalk.open(player, steps)
    }

    fun won(player: Player) {
        DreamMentor.setStage(player, WON)
        setVarbit(player, DreamMentor.VB_CYRISUS, DreamMentor.cyrisusForm(DreamMentor.combatType(player)), true)
        end(player)
        teleport(player, brazier(), TeleportManager.TeleportType.LUNAR)
    }

    fun brazier(): Location = LunarDiplomacyListeners.near(LunarDiplomacyListeners.BRAZIER_TILE)

    /** Ends this player's dream: its people go, the overlay closes. */
    fun end(player: Player) {
        val run = run(player) ?: return
        removeAttribute(player, ATTR_RUN)
        clearLogoutListener(player, ATTR_RUN)
        for (n in listOfNotNull(run.cyrisus, run.fear) + run.doubts) if (n.isActive) poofClear(n)
        player.interfaceManager.closeOverlay()
    }

    fun leave(player: Player) {
        end(player)
        teleport(player, brazier(), TeleportManager.TeleportType.LUNAR)
        sendMessage(player, "You wake beside the brazier.")
    }
}

/** The dream, every copy of it. */
object DreamFightZone : MapZone("dream mentor dream", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS) {
    private var configured = false
    fun ensure() { if (!configured) { ZoneBuilder.configure(this); configured = true } }

    override fun enter(e: Entity): Boolean {
        if (e is Player) noPrayer(e)
        return super.enter(e)
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        if (e is Player && e.skills.prayerPoints > 0) noPrayer(e)
    }

    private fun noPrayer(p: Player) {
        p.prayer.reset()
        p.skills.setPrayerPoints(0.0)
    }

    override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
        if (e is Player && DreamFight.run(e) != null) {
            sendMessage(e, "A magical force stops you from teleporting.")
            return false
        }
        return super.teleport(e, type, node)
    }

    /** Nobody dies of this dream: the dreamer wakes beside the brazier with everything they carried. */
    override fun death(e: Entity, killer: Entity?): Boolean {
        val player = e as? Player ?: return false
        if (DreamFight.run(player) == null) return false
        DreamFight.end(player)
        player.properties.teleportLocation = DreamFight.brazier()
        sendMessage(player, "You wake with a start beside the brazier. It was only a dream.")
        return true
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        val player = e as? Player ?: return true
        val run = DreamFight.run(player) ?: return true
        if (!logout) runTask(player, 1) { if (DreamFight.run(player) === run && player.location.regionId != run.base.regionId) DreamFight.end(player) }
        return true
    }
}

/** The four fears and the Doubts: each fights only its dreamer, and every hit they take builds Cyrisus's courage. */
class DreamFearBehavior : NPCBehavior(*DreamFight.FEARS, DreamNpcs.DOUBT, DreamNpcs.ILLUSIVE_HIDDEN) {
    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, DreamFight.ATTR_OWNER, ""))

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self.id == DreamNpcs.ILLUSIVE_HIDDEN) return false
        val owner = owner(self) ?: return true
        if (attacker is Player && attacker != owner) return false
        if (attacker is NPC && attacker != DreamFight.run(owner)?.cyrisus) return false
        return true
    }

    override fun canSelectTarget(self: NPC, target: Entity): Boolean = target == owner(self)

    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        val run = DreamFight.run(owner)
        if (run == null) { if (self.isActive) poofClear(self); return true }
        if (self.id == DreamNpcs.INADEQUACY && self.skills.lifepoints > 0) inadequacy(self, owner, run)
        return true
    }

    /** From out of reach it spits at the dreamer, and now and then calls up a Doubt. */
    private fun inadequacy(self: NPC, owner: Player, run: DreamFight.Run) {
        val t = getWorldTicks()
        if (t % 5 == 0 && !self.location.withinDistance(owner.location, 1) && self.location.withinDistance(owner.location, 10)) {
            self.faceTemporary(owner, 2)
            animate(self, 6325, true)
            sendGraphics(Graphics(1066), self.location)
            spawnProjectile(self, owner, 1067)
            runTask(owner, 2) { if (run.fear === self && owner.isActive) impact(owner, RandomFunction.random(0, 22)) }
        }
        run.doubts.removeAll { !it.isActive || it.skills.lifepoints <= 0 }
        if (t % 25 == 0 && run.doubts.size < 2) {
            val at = DreamFight.inArena(run, self.location.transform(RandomFunction.random(-3, 3), RandomFunction.random(-3, 3), 0))
            animate(self, 6319, true)
            val doubt = NPC.create(DreamNpcs.DOUBT, at)
            doubt.isRespawn = false
            doubt.isAggressive = true
            doubt.init()
            setAttribute(doubt, DreamFight.ATTR_OWNER, owner.username)
            animate(doubt, 6314, true)
            sendGraphics(Graphics(1064), at)
            run.doubts.add(doubt)
            runTask(doubt, 2) { if (doubt.isActive) doubt.attack(owner) }
        }
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id != DreamNpcs.ILLUSIVE) return
        val owner = owner(self) ?: return
        val run = DreamFight.run(owner) ?: return
        // the Illusive is not the player's to kill: at its last it waits for Cyrisus's stomp
        if (state.estimatedHit >= self.skills.lifepoints) {
            state.estimatedHit = maxOf(0, self.skills.lifepoints - 1)
            DreamFight.stomp(owner, run, self)
        }
    }

    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val owner = owner(self) ?: return
        val run = DreamFight.run(owner) ?: return
        if (attacker == owner && self.id != DreamNpcs.DOUBT) {
            run.damage += maxOf(0, state.estimatedHit)
            DreamFight.courage(owner, run)
        }
        if (self.id == DreamNpcs.ILLUSIVE && attacker == owner && !run.ending && state.estimatedHit > 0) {
            val hits = getAttribute(self, "dream:hits", 0) + 1
            setAttribute(self, "dream:hits", hits)
            if (hits >= 2) { setAttribute(self, "dream:hits", 0); burrow(self, owner, run) }
        }
    }

    /** Two hits and the Illusive digs down, to come up somewhere else in the arena. */
    private fun burrow(self: NPC, owner: Player, run: DreamFight.Run) {
        self.pulseManager.clear()
        owner.pulseManager.clear()
        sendGraphics(Graphics(1057), self.location)
        val hp = self.skills.lifepoints
        self.transform(DreamNpcs.ILLUSIVE_HIDDEN)
        runTask(self, 3) {
            if (DreamFight.run(owner) !== run || run.ending) return@runTask
            val to = DreamFight.randomTile(run)
            self.teleport(to)
            self.reTransform()
            self.skills.lifepoints = hp
            sendGraphics(Graphics(1058), to)
            runTask(self, 1) { if (self.isActive) self.attack(owner) }
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (self.id in DreamFight.FEARS) DreamFight.fearDied(self)
    }
}

/** Cyrisus in his dream: at the player's side, afraid until the player's fighting gives him courage. */
class DreamCyrisusBehavior : NPCBehavior(*DreamNpcs.FIGHTER) {
    val AFRAID = arrayOf("Oh, I can't attack. I'm too afraid!", "I'm building up my courage. I'll attack soon.", "Fight to give me courage.", "I don't know if I can do this.")

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, DreamFight.ATTR_OWNER, ""))

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean) = false

    override fun tick(self: NPC): Boolean {
        val owner = owner(self) ?: return true
        val run = DreamFight.run(owner)
        if (run == null || run.cyrisus !== self) { if (self.isActive) poofClear(self); return true }
        if (run.ending) return true
        val t = getWorldTicks()
        val fear = run.fear?.takeIf { it.isActive && it.skills.lifepoints > 0 }
        // clear of the fears: "You shall never get me!"
        if (fear != null && fear.location.withinDistance(self.location, 1) && t % 3 == 0) {
            sendChat(self, "You shall never get me!")
            animate(self, 6304, true)
            val to = DreamFight.randomTile(run)
            runTask(self, 2) { if (self.isActive) self.teleport(to) }
            return true
        }
        if (!self.location.withinDistance(owner.location, 3)) forceWalk(self, owner.location, "smart")
        val hp = owner.skills.lifepoints
        if (hp > 0 && hp < owner.skills.maximumLifepoints * 4 / 10 && t % 20 == 0) {
            sendChat(self, "Hope you're okay, ${owner.username.replaceFirstChar { it.uppercase() }}")
            animate(self, 4411, true)
            owner.skills.heal(owner.skills.maximumLifepoints / 5)
            return true
        }
        if (t % 60 == 30 && !getAttribute(owner, "vengeance", false)) {
            sendChat(self, "Have vengeance!")
            animate(self, 4411, true)
            sendGraphics(Graphics(725, 96), owner.location)
            setAttribute(owner, "vengeance", true)
            return true
        }
        if (!DreamFight.brave(owner)) {
            if (t % 15 == 0) sendChat(self, AFRAID[RandomFunction.random(AFRAID.size)])
            return true
        }
        if (fear != null && fear.id != DreamNpcs.ILLUSIVE_HIDDEN && t % 4 == 0) {
            if (!getAttribute(self, "dream:joined", false)) { setAttribute(self, "dream:joined", true); sendChat(self, "Take this!") }
            self.faceTemporary(fear, 2)
            animate(self, when (self.id) { DreamNpcs.FIGHT_MELEE -> 422; DreamNpcs.FIGHT_RANGER -> 426; else -> 711 }, true)
            if (fear.id != DreamNpcs.ILLUSIVE || fear.skills.lifepoints > 15) impact(fear, RandomFunction.random(0, 15))
        }
        return true
    }
}

class DreamFightListeners : InteractionListener {
    override fun defineListeners() {
        on(DreamFight.LECTERN, IntType.SCENERY, "leave") { player, _ ->
            if (DreamFight.run(player) == null) return@on true
            val steps = script(PLAYER) {
                choose("You'll have to fight from the beginning.") {
                    option("Leave") { act { p -> DreamFight.leave(p) } }
                    option("Stay") {}
                }
            }
            DreamTalk.open(player, steps)
            return@on true
        }
        on(DreamFight.LECTERN, IntType.SCENERY, "read") { player, _ ->
            sendMessage(player, "The lectern holds a book called 'Our lives'.")
            return@on true
        }
    }
}
