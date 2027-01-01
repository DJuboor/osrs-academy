package content.boss.zulrah

import content.skill.summoning.Familiar
import core.api.clearLogoutListener
import core.api.getAttribute
import core.api.addScenery
import core.api.lock
import core.api.registerLogoutListener
import core.api.removeAttribute
import core.api.removeScenery
import core.api.runWorldTask
import core.api.sendMessage
import core.api.setAttribute
import core.api.stun
import core.api.teleport
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import core.api.utils.WeightBasedTable
import content.boss.zulrah.ZulrahRotation.Act
import content.boss.zulrah.ZulrahRotation.Form
import kotlin.math.abs

/**
 * OSRS's Zulrah (2015), ported: the serpent of the poison waste, fought alone in the player's own copy of
 * its shrine. Zul-Andra (content.boss.zulrah.ZulAndra) is OSRS's village south of Port Tyras, ported where OSRS has it;
 * the sacrificial boat rows the player to the shrine, a per-player copy of OSRS's own (its
 * map squares 9007-9008 ported by server/tools/cache OsrsMap.kt to 7720-7721, off the world map, 320 west and 448
 * south of OSRS's): a U of land in the poison swamp.
 *
 * The fight follows OSRS's: Zulrah rises green in the middle, then plays one of four rotations ([ZulrahRotation]),
 * diving and resurfacing as another form at another spot round the island; green attacks with ranged, blue with magic
 * and ranged, red whips its tail at the player's tile (20-30 and a stun, unless the player moves away). It spits venom
 * clouds (1-5 a tick to anyone in their 3x3) and snakelings (1 hitpoint, up to 15, gone after 40 seconds or with
 * Zulrah). Its ranged and magic envenom unless they miss, even through a protection prayer. Damage to it caps at 50
 * (more becomes 45-50). 500 hitpoints across all forms; the forms' defences are their npc configs.
 *
 * A death in the shrine is OSRS's: what the player would have lost goes to Priestess Zul-Gwenwynig, who gives it back
 * (free for the first 50 kills, then 100,000 coins: a sink). Leaving is by teleport or the scroll a kill leaves, as OSRS's; logging out puts the
 * player back at Zul-Andra.
 */
object Zulrah {
    @JvmField val FORMS = intArrayOf(8720, 8721, 8722)
    const val SNAKELING_MELEE = 8723
    const val SNAKELING_MAGIC = 8724
    const val TOXIC_CLOUD = 44701
    const val EXIT_SCROLL = 44704

    /** The source map: the shrine's template, two map squares (7720-7721); [MIDDLE] is what [ZulrahRotation]'s spots are measured from. */
    private val SOURCE = ZoneBorders(1920, 2560, 1984, 2688)
    private const val BASE_X = 1920
    private const val BASE_Y = 2560
    val MIDDLE: Location = Location.create(1948, 2619, 0)
    /** Where the boat leaves the player: the middle of the U's base. */
    val ARRIVE: Location = Location.create(1948, 2621, 0)
    /** The U's bounds, source coordinates (clouds and snakelings land on its walkable tiles). */
    private val ISLAND_X = 1942..1954
    private val ISLAND_Y = 2620..2630

    /** The opening's clouds: the U's base and both arms (source coordinates, each a 3x3's south-west). */
    private val OPENING_CLOUDS = listOf(1942 to 2620, 1945 to 2620, 1948 to 2620, 1951 to 2620, 1942 to 2624, 1952 to 2624, 1942 to 2627, 1952 to 2627)

    const val MAX_DAMAGE_TAKEN = 50
    const val RANGED_MAX = 41
    const val MAGIC_MAX = 41
    val WHIP_DAMAGE = 20..30
    const val WHIP_STUN = 5
    const val SNAKELING_LIFE = 66 // 40 seconds
    const val CLOUD_LIFE = 30
    const val FREE_RECLAIMS = 50
    const val RECLAIM_FEE = 100_000

    private const val ATTR_FIGHT = "academy:zulrah:fight"
    private const val LOGOUT = "academy-zulrah"
    const val KC = "/save:academy:zulrah:kc"
    const val HELD = "/save:academy:zulrah:held"
    const val OFFERED = "/save:academy:zulrah:offered"
    const val VISITED = "/save:academy:zulrah:visited"

    private val RISE = Animation(11303)
    private val SURFACE = Animation(11305)
    const val VARP_PHASE = 3993
    private val DIVE = Animation(11304)
    private val ATTACK = Animation(11301)
    private val SPIT = Animation(11300)
    private val WHIPS = listOf(Animation(11307), Animation(11308))
    const val RANGED_ORB = 2040
    const val CLOUD_ORB = 2041
    const val MAGIC_BLAST = 2042
    const val SNAKELING_ORB = 2043

    @JvmStatic fun killCount(player: Player): Int = getAttribute(player, KC, 0)

    @JvmStatic fun fight(player: Player): Fight? = getAttribute<Fight?>(player, ATTR_FIGHT, null)

    /** One player's fight in their copy of the shrine. */
    class Fight(val player: Player, val base: Location, val regionIds: Set<Int>, private val drawRotation: () -> Int) {
        var rotation = drawRotation()
            private set
        var phase = 0
        /** Whole rotations played. */
        var cycles = 0
        var zulrah: NPC? = null
        val snakelings = ArrayList<NPC>()
        val clouds = ArrayList<Pair<Scenery, Int>>()
        /** Steps left in the phase, and ticks till the next. */
        private val steps = ArrayDeque<() -> Int>()
        private var wait = 0
        var diving = false
        /** Opening cloud tiles used this rotation. */
        private var openingClouds = 0
        var started = 0
        var over = false

        fun local(x: Int, y: Int): Location = base.transform(x - BASE_X, y - BASE_Y, 0)
        fun local(source: Location): Location = local(source.x, source.y)
        fun inShrine(entity: Entity): Boolean = entity.location.regionId in regionIds

        fun spot(s: ZulrahRotation.Spot): Location = local(MIDDLE.x + s.dx, MIDDLE.y + s.dy)

        // Player actions replace their individual pulse. Dives, spawns and impacts belong to the
        // encounter and must survive a walk, attack, or auto-retaliation during the delay.
        private fun ongoing() = !over && player.isActive && fight(player) === this && inShrine(player)

        /** Rises in the middle, green, and plays the rotation. */
        fun begin() {
            val z = NPC.create(Form.GREEN.npc, spot(ZulrahRotation.Spot.MIDDLE))
            z.setRespawn(false)
            z.setWalks(false)
            z.setNeverWalks(true)
            z.properties.isRetaliating = false
            setAttribute(z, ATTR_FIGHT, this)
            z.init()
            zulrah = z
            started = GameWorld.ticks
            z.animate(RISE)
            z.face(player)
            wait = 5
            queuePhase()
        }

        private fun queuePhase() {
            // Low nibble identifies possible rotations from visible forms, high nibble the current phase.
            val choices = when {
                phase == 0 -> 15
                rotation < 2 && phase < 3 -> 3
                else -> 1 shl rotation
            }
            core.api.setVarp(player, VARP_PHASE, (phase shl 4) or choices)
            val p = ZulrahRotation.ROTATIONS[rotation][phase]
            for (act in p.acts) when (act) {
                is Act.Ranged -> repeat(act.n) { steps.add { attack(CombatStyle.RANGE) } }
                is Act.Mixed -> repeat(act.n) { steps.add { attack(if (RandomFunction.random(4) == 0) CombatStyle.RANGE else CombatStyle.MAGIC) } }
                is Act.Jad -> repeat(act.n) { i -> steps.add { attack(if ((i % 2 == 0) == act.rangedFirst) CombatStyle.RANGE else CombatStyle.MAGIC) } }
                is Act.Melee -> repeat(act.n) { i -> steps.add { whip(i) } }
                is Act.Clouds -> repeat(act.n) { steps.add { clouds() } }
                is Act.Snakelings -> repeat(act.n) { steps.add { snakelingOrb() } }
                is Act.CloudsAndSnakelings -> repeat(act.n) { i -> steps.add { if (i % 2 == 0) clouds() else snakelingOrb() } }
            }
            steps.add { dive() }
        }

        /** Each tick, from Zulrah's behaviour. */
        fun tick() {
            if (over) return
            val z = zulrah ?: return
            expire()
            if (!player.isActive || !inShrine(player)) { end(); return }
            if (z.skills.lifepoints <= 0) return
            if (!diving) z.face(player)
            if (wait > 0) { wait--; return }
            val step = steps.removeFirstOrNull() ?: return
            wait = step()
        }

        private fun target(): Location = player.location

        /** One ranged or magic attack: its damage decided now, as OSRS's is, landing when the projectile does. */
        private fun attack(style: CombatStyle): Int {
            val z = zulrah ?: return 3
            z.animate(ATTACK)
            val magic = style == CombatStyle.MAGIC
            Projectile.create(z, player, if (magic) MAGIC_BLAST else RANGED_ORB, 85, 31, 30, 50).send()
            val delay = 2 + (z.location.getDistance(player.location) / 6).toInt()
            val accurate = style.swingHandler.isAccurateImpact(z, player, style)
            val prayer = if (magic) PrayerType.PROTECT_FROM_MAGIC else PrayerType.PROTECT_FROM_MISSILES
            val hit = if (!accurate || player.prayer.get(prayer)) 0 else RandomFunction.random((if (magic) MAGIC_MAX else RANGED_MAX) + 1)
            player.impactHandler.manualHit(z, hit, HitsplatType.NORMAL, delay)
            if (accurate) runWorldTask(delay) { if (ongoing()) Venom.apply(player, z) }
            return 3
        }

        /** The tail whip: Zulrah stares at the player's tile, then strikes it; anyone within a tile of it is hit and stunned. */
        private fun whip(i: Int): Int {
            val z = zulrah ?: return 3
            val at = target()
            z.face(player)
            z.animate(WHIPS[i % 2])
            runWorldTask(5) {
                if (!ongoing() || z.skills.lifepoints <= 0) return@runWorldTask
                if (abs(player.location.x - at.x) <= 1 && abs(player.location.y - at.y) <= 1) {
                    player.impactHandler.manualHit(z, RandomFunction.random(WHIP_DAMAGE.first, WHIP_DAMAGE.last + 1), HitsplatType.NORMAL)
                    stun(player, WHIP_STUN)
                }
            }
            return 7
        }

        /** A barrage: two clouds, on fixed tiles in the opening and otherwise one on the player and one anywhere on the island. */
        private fun clouds(): Int {
            val z = zulrah ?: return 3
            z.animate(SPIT)
            // the opening's and the closing's barrages (green in the middle) fill the island but its tips, two tiles a barrage
            val tiles = if (phase == 0 || phase == ZulrahRotation.ROTATIONS[rotation].lastIndex) {
                val n = OPENING_CLOUDS.size
                val at = openingClouds
                openingClouds += 2
                listOf(OPENING_CLOUDS[at % n], OPENING_CLOUDS[(at + 1) % n]).map { local(it.first, it.second) }
            } else listOf(player.location.transform(-1, -1, 0), randomIslandTile().transform(-1, -1, 0))
            for (t in tiles) {
                Projectile.create(z.centerLocation, t.transform(1, 1, 0), CLOUD_ORB, 85, 0, 30, 70, 16, 0).send()
                runWorldTask(3) { if (ongoing()) cloudAt(t) }
            }
            return 3
        }

        private fun cloudAt(sw: Location) {
            if (clouds.any { it.first.location == sw }) return
            clouds += addScenery(TOXIC_CLOUD, sw, 0, 10) to GameWorld.ticks + CLOUD_LIFE
        }

        /** A white orb that lands on the island as a snakeling, melee or magic. */
        private fun snakelingOrb(): Int {
            val z = zulrah ?: return 3
            z.animate(SPIT)
            val t = randomIslandTile()
            Projectile.create(z.centerLocation, t, SNAKELING_ORB, 85, 0, 30, 70, 16, 0).send()
            runWorldTask(3) {
                if (!ongoing()) return@runWorldTask
                val s = NPC.create(if (RandomFunction.random(2) == 0) SNAKELING_MELEE else SNAKELING_MAGIC, t)
                s.setRespawn(false)
                setAttribute(s, ATTR_FIGHT, this)
                setAttribute(s, "academy:zulrah:dies-at", GameWorld.ticks + SNAKELING_LIFE)
                s.init()
                snakelings += s
                s.attack(player)
            }
            return 3
        }

        fun randomIslandTile(): Location {
            repeat(10) {
                val t = local(RandomFunction.random(ISLAND_X.first, ISLAND_X.last + 1), RandomFunction.random(ISLAND_Y.first, ISLAND_Y.last + 1))
                if (core.game.world.map.RegionManager.isTeleportPermitted(t)) return t
            }
            return local(ARRIVE)
        }

        /** Down into the swamp; up again at the next phase's spot in its form. */
        private fun dive(): Int {
            val z = zulrah ?: return 3
            diving = true
            z.animate(DIVE)
            val nextPhase = ZulrahRotation.next(rotation, phase)
            runWorldTask(3) {
                if (!ongoing() || z.skills.lifepoints <= 0) return@runWorldTask
                // The green closing barrage doubles as the next opener. A fresh draw can repeat.
                if (nextPhase <= phase) {
                    cycles++
                    rotation = drawRotation()
                }
                openingClouds = 0
                phase = nextPhase
                val p = ZulrahRotation.ROTATIONS[rotation][phase]
                if (z.id != p.form.npc) z.transformWithHpCarryover(p.form.npc)
                teleport(z, spot(p.spot))
                z.animate(SURFACE)
                diving = false
                queuePhase()
            }
            return 6
        }

        /** Clouds and snakelings past their time go. */
        private fun expire() {
            val now = GameWorld.ticks
            clouds.removeAll { (s, until) -> if (now >= until) { removeScenery(s); true } else false }
            snakelings.removeAll { s ->
                if (!s.isActive) return@removeAll true
                if (now >= getAttribute(s, "academy:zulrah:dies-at", now)) { s.clear(); true } else false
            }
            // a cloud's 1-5 each tick to the player standing in it
            for ((s, _) in clouds) {
                val l = s.location
                if (player.location.x - l.x in 0..2 && player.location.y - l.y in 0..2) {
                    player.impactHandler.manualHit(zulrah ?: player, RandomFunction.random(1, 6), HitsplatType.POISON)
                }
            }
        }

        /** The scroll a kill leaves, as OSRS's: it can't be picked up, and takes the player back to Zul-Andra ([ZulAndra]). None where world.zulrah_exit_scroll is off. */
        private var scroll: core.game.node.scenery.Scenery? = null

        /** Zulrah's death: its snakelings and clouds go with it, and the kill is counted. */
        fun killed() {
            if (over) return
            over = true
            for (s in snakelings) if (s.isActive) s.clear()
            snakelings.clear()
            for ((s, _) in clouds) removeScenery(s)
            clouds.clear()
            core.api.setVarp(player, VARP_PHASE, 0)
            if (core.ServerConstants.ZULRAH_EXIT_SCROLL) {
                val beside = core.game.world.map.Direction.values().map { player.location.transform(it) }.firstOrNull { core.game.world.map.RegionManager.isTeleportPermitted(it) }
                scroll = addScenery(EXIT_SCROLL, beside ?: player.location, 0, 10)
            }
            val kc = killCount(player) + 1
            setAttribute(player, KC, kc)
            platform.agent.Copilot.killed(player, "Zulrah")
            val seconds = (GameWorld.ticks - started) * 3 / 5
            sendMessage(player, "Fight duration: <col=ff0000>${seconds / 60}:${"%02d".format(seconds % 60)}</col>.")
            sendMessage(player, "Your Zulrah kill count is: <col=ff0000>$kc</col>.")
        }

        /** The fight's end: Zulrah and what it made go; the player's link to it too. */
        fun end() {
            over = true
            for (s in snakelings) if (s.isActive) s.clear()
            snakelings.clear()
            for ((s, _) in clouds) removeScenery(s)
            clouds.clear()
            scroll?.let { removeScenery(it) }
            zulrah?.let { if (it.isActive) it.clear() }
            if (fight(player) === this) {
                core.api.setVarp(player, VARP_PHASE, 0)
                removeAttribute(player, ATTR_FIGHT)
                clearLogoutListener(player, LOGOUT)
            }
        }
    }

    private var zoneConfigured = false

    /** The boat's crossing: a fresh shrine for [player], Zulrah rising a few ticks after they land. */
    @JvmStatic fun enter(player: Player) = enter(player) { RandomFunction.random(ZulrahRotation.ROTATIONS.size) }

    internal fun enter(player: Player, drawRotation: () -> Int) {
        fight(player)?.end()
        val regions = DynamicRegion.create(SOURCE)
        if (!zoneConfigured) { ZoneBuilder.configure(ShrineZone); zoneConfigured = true }
        regions.forEach { ShrineZone.registerRegion(it.id) }
        val fight = Fight(player, regions.first().baseLocation, regions.map { it.id }.toSet(), drawRotation)
        setAttribute(player, ATTR_FIGHT, fight)
        val first = !getAttribute(player, VISITED, false)
        setAttribute(player, VISITED, true)
        registerLogoutListener(player, LOGOUT) { p -> fight(p)?.end(); p.location = ZulAndra.SHORE }
        lock(player, 4)
        teleport(player, fight.local(ARRIVE))
        sendMessage(player, "The priestess rows you to Zulrah's shrine, then hurriedly paddles away.")
        if (first) sendMessage(player, "The client's Zulrah Helper plugin marks where to stand and which prayer to use.")
        runWorldTask(3) { if (fight(player) === fight && player.isActive && fight.inShrine(player)) fight.begin() }
    }

    /**
     * A death in the shrine: what the player would lose (DeathTask's lost container, as a death in the open) goes to
     * the priestess ([HELD]); they keep the rest and wake at Zul-Andra.
     */
    fun died(player: Player) {
        fight(player)?.end()
        val lost = DeathTask.getContainers(player, false)[1].toArray().filterNotNull()
        val held = heldItems(player).toMutableList()
        for (item in lost) {
            val from = if (player.inventory.containsItem(item)) player.inventory else player.equipment
            if (from.remove(item)) held += Item(item.id, item.amount, item.charge)
        }
        setHeld(player, held)
        player.properties.teleportLocation = ZulAndra.SHORE
        if (held.isNotEmpty()) sendMessage(player, "Priestess Zul-Gwenwynig will hold what you dropped at the shrine.")
    }

    fun heldItems(player: Player): List<Item> = getAttribute(player, HELD, "").split("|").filter { it.isNotBlank() }.map {
        val (id, amount, charge) = it.split(":").map(String::toInt)
        Item(id, amount, charge)
    }

    fun setHeld(player: Player, items: List<Item>) {
        if (items.isEmpty()) removeAttribute(player, HELD)
        else setAttribute(player, HELD, items.joinToString("|") { "${it.id}:${it.amount}:${it.charge}" })
    }

    object ShrineZone : MapZone("zulrah's shrine", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        // A snakeling hitting the player must not lock their next attack to that snake. The player's familiar fights as they do.
        override fun ignoreMultiBoundaries(attacker: Entity, victim: Entity): Boolean {
            if (attacker is Familiar) return attacker.owner !== victim && ignoreMultiBoundaries(attacker.owner, victim)
            val player = attacker as? Player ?: victim as? Player ?: return false
            val other = if (player === attacker) victim else attacker
            val f = fight(player) ?: return false
            return !f.over && f.player === player && f.inShrine(player) && f.inShrine(other) &&
                other is NPC && getAttribute<Fight?>(other, ATTR_FIGHT, null) === f
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (fight(player) == null) return false
            died(player)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val f = fight(player) ?: return true
            if (!logout) runWorldTask(1) { if (fight(player) === f && !f.inShrine(player)) f.end() }
            return true
        }
    }

    /** Zulrah's three forms: driven by its fight, never by the combat pulse. */
    class Behavior : NPCBehavior(*FORMS) {
        private fun fight(self: NPC): Fight? = getAttribute<Fight?>(self, ATTR_FIGHT, null)

        override fun tick(self: NPC): Boolean {
            val f = fight(self)
            if (f == null || f.zulrah !== self || (f.over && self.skills.lifepoints > 0)) {
                if (self.isActive && self.skills.lifepoints > 0) self.clear()
                return false
            }
            f.tick()
            return true
        }

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val f = fight(self) ?: return false
            if (attacker !== f.player && (attacker as? Familiar)?.owner !== f.player) {
                if (attacker is Player && shouldSendMessage) sendMessage(attacker, "This isn't your fight.")
                return false
            }
            return !f.diving
        }

        /** OSRS's cap: a hit over 50 lands as 45-50. */
        override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
            if (state.estimatedHit > MAX_DAMAGE_TAKEN) state.estimatedHit = RandomFunction.random(45, MAX_DAMAGE_TAKEN + 1)
            if (state.secondaryHit > MAX_DAMAGE_TAKEN) state.secondaryHit = RandomFunction.random(45, MAX_DAMAGE_TAKEN + 1)
        }

        override fun onDeathStarted(self: NPC, killer: Entity) {
            fight(self)?.killed()
        }

        /**
         * Two rolls on the table, as OSRS's (the second on its weighted part alone), and the loot on the player's tile
         * rather than Zulrah's in the swamp.
         */
        override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
            val player = killer as? Player ?: return
            val all = ArrayList(drops)
            all.addAll(secondRoll(self).roll(player))
            drops.clear()
            content.system.CollectionLog.obtain(player, all, true)
            for (item in all) self.definition.dropTables.createDrop(item, player, self, player.location)
        }
    }

    private var second: WeightBasedTable? = null

    /** Zulrah's weighted table without its always and tertiary drops, for the second roll. */
    private fun secondRoll(self: NPC): WeightBasedTable = second ?: WeightBasedTable().also { t ->
        for (w in self.definition.dropTables.table) t.add(w)
        second = t
    }

    /** The snakelings: melee or magic (their npc configs), 1 hitpoint, envenoming, gone after 40 seconds or with Zulrah. */
    class SnakelingBehavior : NPCBehavior(SNAKELING_MELEE, SNAKELING_MAGIC) {
        override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
            if (state.estimatedHit > 0) Venom.apply(victim, self)
        }

        override fun tick(self: NPC): Boolean {
            val f = getAttribute<Fight?>(self, ATTR_FIGHT, null)
            if (f == null || f.over) { if (self.isActive) self.clear(); return false }
            return true
        }
    }
}
