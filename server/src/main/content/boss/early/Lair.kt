package content.boss.early

import content.boss.early.EarlyBosses.anim
import content.data.BossKillCounter
import core.api.*
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import org.rs09.consts.Components

/**
 * The two giants' lairs, as OSRS's: each behind a gate in the Edgeville or Varrock dungeon that its key opens once (the key
 * is kept, and the gate opens without one from then on), a private copy of the lair for each visit, and a chest the key
 * is spent on after a kill. The boss stays dead until the chest is clicked: then it returns in [RETURNS] ticks, key or not.
 * A death leaves its grave outside the gate (content.boss.graveOutside); logging out, or a teleport, ends the visit.
 */
enum class Lair(val title: String, val boss: Int, val counter: BossKillCounter, val key: Int, val squareX: Int, val squareY: Int,
                val gates: IntArray, val exits: IntArray, val outside: Location, val inside: Location, val spawn: Location,
                val chest: Int, val chestOpen: Int, val loot: Location, val song: Int, val fades: Boolean, val locked: String, val stirs: String) {
    OBOR("Obor", EarlyBosses.OBOR, BossKillCounter.OBOR, EarlyBosses.GIANT_KEY, 3072, 9792,
        intArrayOf(59604, 59605), intArrayOf(59606, 59607), Location.create(3095, 9833, 0), Location.create(3091, 9815, 0), Location.create(3092, 9799, 0),
        59609, 59610, Location.create(3085, 9798, 0), 26, true, "The gate is locked shut.", "You hear the ground rumble..."),
    BRYOPHYTA("Bryophyta", EarlyBosses.BRYOPHYTA, BossKillCounter.BRYOPHYTA, EarlyBosses.MOSSY_KEY, 3200, 9920,
        intArrayOf(59611), intArrayOf(59612), Location.create(3174, 9900, 0), Location.create(3214, 9937, 0), Location.create(3220, 9933, 0),
        59614, 59615, Location.create(3228, 9934, 0), 431, false, "It's locked!", "You hear the leaves stir...");

    /** Saved: the key has opened this lair's gate. */
    val unlocked = "/save:academy:lair:${name.lowercase()}"
    fun opened(p: Player): Int = p.savedData.globalData.bossCounters[counter.ordinal]

    /** One player's visit, in their own copy of the lair's map square. */
    class Visit(val player: Player, val lair: Lair, val base: Location, val regions: Set<Int>) {
        var boss: NPC? = null; private set
        /** A kill whose chest has not been opened yet. */
        var spoils = false; private set
        private var returning = false
        var over = false; private set
        val helpers = ArrayList<NPC>()

        fun at(x: Int, y: Int): Location = base.transform(x - lair.squareX, y - lair.squareY, 0)
        fun at(l: Location): Location = at(l.x, l.y)
        fun has(e: Entity): Boolean = e.location.regionId in regions
        fun here(): Boolean = !over && player.isActive && has(player)

        fun spawnBoss() {
            if (over) return
            returning = false; spoils = false
            val n = NPC.create(lair.boss, at(lair.spawn))
            n.isRespawn = false
            setAttribute(n, VISIT, this)
            n.init()
            boss = n
        }

        fun killed(n: NPC) {
            if (n !== boss) return
            boss = null
            spoils = true
            for (h in helpers) if (h.isActive) h.clear()
            helpers.clear()
        }

        fun alive(): Boolean = boss.let { it != null && it.isActive && it.skills.lifepoints > 0 }

        fun end() {
            if (over) return
            over = true
            boss?.let { if (it.isActive) it.clear() }
            for (h in helpers) if (h.isActive) h.clear()
            helpers.clear()
            if (of(player) === this) { removeAttribute(player, VISIT); clearLogoutListener(player, LOGOUT) }
            content.boss.release(regions)
        }

        /** The chest: the ground stirs and the boss is on its way back; after a kill, the key buys what is in it. */
        fun openChest(chest: Scenery) {
            if (alive()) { sendMessage(player, "You can't loot the chest whilst ${lair.title} is still attacking you!"); return }
            if (!returning) {
                returning = true
                sendMessage(player, lair.stirs)
                runWorldTask(RETURNS) { spawnBoss() }
            }
            if (!spoils) return
            val key = ItemNames.of(lair.key)
            if (!inInventory(player, lair.key)) { sendMessage(player, "You need a $key to open this chest."); return }
            if (!removeItem(player, lair.key)) return
            spoils = false
            lock(player, 1)
            animate(player, 536)
            playAudio(player, 52)
            runWorldTask(1) {
                if (!here()) { addItemOrDrop(player, lair.key); return@runWorldTask }
                sendMessage(player, "The loot spills out as you open the chest.")
                BossKillCounter.opened(player, lair.counter)
                val items = CHESTS.getValue(lair).roll(player)
                for (i in items) {
                    if (i.definition.isStackable || i.amount == 1) drop(i) else repeat(i.amount) { drop(Item(i.id, 1)) }
                }
                content.system.CollectionLog.obtain(player, items, true)
                for (i in items) announceIfRare(player, i)
                content.boss.UniqueDrop.got(player, items)
                SceneryBuilder.replace(chest, chest.transform(lair.chestOpen), OPEN)
            }
        }

        private fun drop(i: Item) = GroundItemManager.create(GroundItem(i, at(lair.loot), player))
    }

    companion object {
        private const val VISIT = "academy:lair:visit"
        private const val LOGOUT = "academy-lair"
        const val RETURNS = 15
        const val OPEN = 19

        @JvmStatic fun of(p: Entity): Visit? = getAttribute<Visit?>(p, VISIT, null)

        private var zoned = false

        fun enter(p: Player, lair: Lair, keyed: Boolean) {
            if (platform.live.Update.refuse(p, "boss fights")) return
            of(p)?.end()
            if (keyed) setAttribute(p, lair.unlocked, true)
            val x = lair.squareX; val y = lair.squareY
            val copy = DynamicRegion.create(ZoneBorders(x, y, x + 64, y + 64))
            val ids = copy.map { it.id }.toSet()
            if (!zoned) { ZoneBuilder.configure(LairZone); zoned = true }
            for (r in copy) { LairZone.registerRegion(r.id); r.setMusicId(lair.song) }
            // the square's own monsters (the dungeon's, north of the lair) come along with a copy: none belongs here
            for (n in Repository.npcs.toTypedArray()) if (n.location.regionId in ids) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }
            val visit = Visit(p, lair, copy.minByOrNull { it.x * 4096 + it.y }!!.baseLocation, ids)
            setAttribute(p, VISIT, visit)
            registerLogoutListener(p, LOGOUT) { it.location = lair.outside; of(it)?.end() }
            val arrive = {
                teleport(p, visit.at(lair.inside))
                visit.spawnBoss()
                runWorldTask(1) {
                    if (visit.here()) {
                        p.musicPlayer.unlock(lair.song, true)
                        if (keyed) sendMessage(p, "Your key fits the gate, causing it to swing open.")
                        if (lair == BRYOPHYTA) visit.boss?.attack(p)
                    }
                }
                Unit
            }
            if (lair.fades) fade(p, arrive) else { lock(p, 2); arrive() }
        }

        /** Out by the gate: the screen goes dark, as OSRS's does for both lairs. */
        fun leave(p: Player) {
            val visit = of(p) ?: return
            fade(p) { teleport(p, visit.lair.outside) }
        }

        /** The screen to black and back, [then] in the dark two ticks on. */
        fun fade(p: Player, then: () -> Unit) {
            lock(p, 4)
            openOverlay(p, Components.FADE_TO_BLACK_120)
            runWorldTask(2) {
                if (!p.isActive) return@runWorldTask
                then()
                openOverlay(p, Components.FADE_FROM_BLACK_170)
                runWorldTask(3) { if (p.isActive) closeOverlay(p) }
            }
        }

        private fun i(id: Int, amount: Int = 1, max: Int = amount, weight: Int) = WeightedItem(id, amount, max, weight.toDouble(), false)
        private fun noted(id: Int, amount: Int, weight: Int) = i(Item(id).noteChange, amount, weight = weight)

        /** What the chests hold, out of 118, as OSRS's wiki has them; a pair that comes together is rolled as its first ([WITH]). */
        private val CHESTS: Map<Lair, Chest> by lazy {
            mapOf(
                OBOR to Chest(EarlyBosses.GIANT_KEY, listOf(
                    i(EarlyBosses.HILL_GIANT_CLUB, weight = 1), i(1201, weight = 3), i(1163, weight = 5), i(1147, weight = 6), i(1113, weight = 3),
                    i(1079, weight = 3), i(1093, weight = 3), i(1373, weight = 4), i(1303, weight = 5), i(1319, weight = 3),
                    i(563, 50, 99, 12), i(564, 60, 119, 12), i(562, 100, 199, 10), i(560, 40, 79, 10), i(561, 40, 79, 7),
                    i(995, 10_000, 15_000, 6), i(995, 12_000, 20_000, 4), noted(225, 20, 8), noted(532, 50, 8), noted(1619, 5, 5)),
                    mapOf(1619 to (1617 to 5))),
                BRYOPHYTA to Chest(EarlyBosses.MOSSY_KEY, listOf(
                    i(1303, weight = 6), i(1147, 2, weight = 6), i(1113, weight = 6), i(1093, weight = 6), i(1079, weight = 6), i(1185, weight = 6),
                    i(1289, 2, weight = 5), noted(1123, 5, 3), noted(1391, 3, 3), i(1199, 3, weight = 1),
                    i(561, 100, weight = 8), i(564, 100, weight = 6), i(563, 100, weight = 6), i(560, 100, weight = 5), i(562, 200, weight = 6), i(562, 100, weight = 5), i(565, 100, weight = 1),
                    i(890, 100, weight = 1), i(HERBS, weight = 5), i(SEEDS, weight = 6), i(2363, 2, weight = 6), noted(1619, 5, 4), noted(2353, 25, 3),
                    i(995, 10_000, weight = 5), i(995, 8_000, weight = 2), i(EarlyBosses.BRYOPHYTAS_ESSENCE, weight = 1)),
                    mapOf(1619 to (1617 to 5))),
            )
        }
        fun chest(lair: Lair): Chest = CHESTS.getValue(lair)
        private const val HERBS = 14424
        private const val SEEDS = 14422
    }

    class Chest(val key: Int, val rows: List<WeightedItem>, private val with: Map<Int, Pair<Int, Int>>) {
        private val table = WeightBasedTable().also { t -> rows.forEach(t::add) }

        fun roll(p: Player): ArrayList<Item> {
            val out = table.roll(p)
            for (i in out.toList()) with[if (i.definition.isUnnoted) i.id else i.noteChange]?.let { (id, n) -> out.add(Item(Item(id).noteChange, n)) }
            if (platform.scaling.Drops.roll(16)) out.add(Item(key))
            return out
        }
    }

    object LairZone : MapZone("giant's lair", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun ignoreMultiBoundaries(attacker: Entity, victim: Entity): Boolean {
            val visit = of(attacker as? Player ?: victim as? Player ?: return false) ?: return false
            return visit.has(attacker) && visit.has(victim)
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val p = e as? Player ?: return true
            val visit = of(p) ?: return true
            if (!logout) runWorldTask(1) { if (of(p) === visit && !visit.has(p)) visit.end() }
            return true
        }
    }
}

internal object ItemNames { fun of(id: Int): String = core.cache.def.impl.ItemDefinition.forId(id).name }

class LairListener : InteractionListener {
    override fun defineListeners() {
        for (lair in Lair.values()) {
            on(lair.gates, IntType.SCENERY, "open") { p, _ -> gate(p, lair); true }
            on(lair.exits, IntType.SCENERY, "open", "clamber") { p, _ ->
                ask(p, "Are you sure you want to leave ${lair.title}'s Lair?", "Exit the lair.", "Stay.") { Lair.leave(p) }
                true
            }
            on(lair.exits, IntType.SCENERY, "quick-exit") { p, _ -> Lair.leave(p); true }
            on(lair.chest, IntType.SCENERY, "open") { p, node -> Lair.of(p)?.openChest(node.asScenery()); true }
        }
        on(Lair.BRYOPHYTA.gates, IntType.SCENERY, "check-count") { p, _ ->
            val text = "You have opened Bryophyta's chest a total of ${Lair.BRYOPHYTA.opened(p)} times."
            sendMessage(p, text)
            sendDialogue(p, text)
            true
        }
        on(intArrayOf(EarlyBosses.GIANT_BONES, EarlyBosses.BULL_BONES), IntType.GROUNDITEM, "take") { p, _ -> sendMessage(p, "I don't think those will fit in my backpack..."); true }
        on(intArrayOf(EarlyBosses.GIANT_BONES, EarlyBosses.BULL_BONES), IntType.GROUNDITEM, "bury") { p, node ->
            val bones = node as? GroundItem ?: return@on true
            // his blows would close the question before it was answered
            if (getAttribute(p, BURY_ASKED, false) || Brutus.Field.of(p)?.boss != null) { bury(p, bones); return@on true }
            sendDialogueOptions(p, "Bury the bones? (This grants Prayer XP)", "Yes.", "Yes, and don't ask again.", "No.")
            addDialogueAction(p) { pl, button ->
                if (button == 3) setAttribute(pl, BURY_ASKED, true)
                if (button == 2 || button == 3) bury(pl, bones)
            }
            true
        }
    }

    private fun ask(p: Player, question: String, yes: String, no: String, then: () -> Unit) {
        sendDialogueOptions(p, question, yes, no)
        addDialogueAction(p) { _, button -> if (button == 2) then() }
    }

    private fun gate(p: Player, lair: Lair) {
        val known = getAttribute(p, lair.unlocked, false)
        val key = inInventory(p, lair.key)
        if (!EarlyBosses.on || !known && !key) { sendMessage(p, lair.locked); return }
        val go = { Lair.enter(p, lair, !known) }
        if (lair == Lair.OBOR) { ask(p, "Enter Obor's Lair?", "Yes.", "No.", go); return }
        sendDialogueLines(p, "<col=7f0000>Warning!</col>", "You're about to enter an instanced area. Anything left on the ground", "when you leave will be lost. Would you like to continue?")
        addDialogueAction(p) { _, _ -> ask(p, "Are you sure you wish to open it?", "Yes, let's go!", "I don't think I'm quite ready yet.", go) }
    }

    /** The bones are buried where they lie: 150 Prayer experience for a giant's, 40 for Brutus's. */
    private fun bury(p: Player, bones: GroundItem) {
        if (!bones.isActive || bones !in GroundItemManager.getItems()) return
        lock(p, 2)
        animate(p, 827)
        playAudioNearby(p, 2738)
        runWorldTask(1) {
            if (!p.isActive || bones !in GroundItemManager.getItems()) return@runWorldTask
            GroundItemManager.destroy(bones)
            rewardXP(p, Skills.PRAYER, EarlyBosses.bonesXp(bones.id))
        }
    }

    companion object {
        const val BURY_ASKED = "/save:academy:giant-bones:asked"
    }
}
