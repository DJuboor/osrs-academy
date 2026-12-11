package content.quest.spiritofsummer

import content.data.Quests
import core.api.*
import core.game.component.Component
import core.game.interaction.Option
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.music.MusicEntry
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * The Spirit Realm, shared by Spirit of Summer and Summer's End: the realm's own areas (the village west of the
 * mountains, the cemetery and the axe hut's copies, the farm), its overlay (interface 775, "sum1 spooky overlay"),
 * the rules for being there (nothing can be dropped, the realm's things cannot be moved, a death there is safe),
 * travel between the worlds and Jennica's ring on the portals.
 *
 * The realm is the real Wilderness moved: the west ruins by (-320, +700), the farm by (-287, +550) (the statue,
 * cursed magic tree and portal tiles in `dump.json` placements agree). The farm during Spirit of Summer is the
 * player's own copy ([SpiritFarm]); after it the shared farm is the realm's.
 */
object SpiritRealm {
    const val OVERLAY = 775
    const val OVERLAY_WHITE = 776

    // ---- places
    val REAL_FARM_SPIRIT: Location = Location.create(3240, 3740, 0)
    val REAL_FARM_PORTAL: Location = Location.create(3232, 3736, 0)
    val REAL_FARM_ARRIVE: Location = Location.create(3232, 3737, 0) // tile: 3233,3738 is not a tile to stand on
    val REAL_VILLAGE_SPIRIT: Location = Location.create(2991, 3691, 0)
    val REAL_VILLAGE_ARRIVE: Location = Location.create(2990, 3692, 0)
    val REALM_VILLAGE_GIRL: Location = Location.create(2671, 4391, 0)
    val REALM_VILLAGE_ARRIVE: Location = Location.create(2670, 4392, 0)
    /** "The spirit transports the players to the west side of the village." */
    val REALM_VILLAGE_WEST: Location = Location.create(2638, 4395, 0)
    val REAL_TRAPDOOR: Location = Location.create(3249, 3737, 0)
    val REAL_TRAPDOOR_TOP: Location = Location.create(3249, 3738, 0)
    val CAVE_ARRIVE: Location = Location.create(2835, 4317, 0)
    val REALM_FARM_PORTAL: Location = Location.create(2945, 4286, 0)
    val REALM_FARM_ARRIVE: Location = Location.create(2945, 4288, 0)

    val VILLAGE = ZoneBorders(2624, 4352, 2687, 4415)
    val WEST = ZoneBorders(2752, 4288, 2815, 4415)
    val FARM = ZoneBorders(2816, 4224, 3007, 4351)

    /**
     * A portal Jennica's ring opens: real side, realm side, and the experience its first use gives at [level]. A
     * [blessed] portal (the weak and the invisible ones) lets the ring through, and gives its experience, only once
     * Summer has blessed the ring at the end of Summer's End ([SummersEnd.ringBlessed]); the farm's own portal passes
     * from Spirit of Summer on, and gives its experience only after the blessing too.
     */
    class Portal(val real: Location, val realm: Location, val skill: Int, val xp: Double, val key: String, val level: Int = 50, val blessed: Boolean = false)

    /*
     * The weak portals (2009 wiki, Spirit Realm: "Weak portals"): the cache places the weak portal (loc 37926, shown as
     * 37924 by varbit 5046) at the Chaos Temple (3243,3609) and the castle ruins east of the Demonic Ruins (3373,3895),
     * the wiki's coordinates to the tile; their realm sides are the other two placements, paired by the copied map
     * (the Chaos Temple's altar 37990 at 3239,3608 and 3295,4186). The invisible ones have no loc in the real world:
     * their realm sides are loc 38843 at 2848,4382 (the Dark Warriors' Fortress copied by -182,+751) and 2723,4324
     * (Rogues' Castle, -567,+385, "3 steps east of the broom"), and their real tiles are those moved back.
     */
    val PORTALS = listOf(
        Portal(Location.create(2991, 3695, 0), Location.create(2671, 4395, 0), Skills.FARMING, 10000.0, "west-ruins"),
        Portal(Location.create(2981, 3756, 0), Location.create(2787, 4330, 0), Skills.PRAYER, 10000.0, "cemetery"),
        Portal(Location.create(3190, 3955, 0), Location.create(2786, 4383, 0), Skills.ATTACK, 7500.0, "axe-hut"),
        Portal(REAL_FARM_PORTAL, REALM_FARM_PORTAL, Skills.FARMING, 5000.0, "farm"),
        Portal(Location.create(3243, 3609, 0), Location.create(3299, 4187, 0), Skills.PRAYER, 5000.0, "chaos-temple", blessed = true),
        Portal(Location.create(3373, 3895, 0), Location.create(3235, 4195, 0), Skills.SMITHING, 5000.0, "castle-ruins", blessed = true),
        Portal(Location.create(3030, 3631, 0), Location.create(2848, 4382, 0), Skills.DEFENCE, 10000.0, "dark-warriors", level = 80, blessed = true),
        Portal(Location.create(3290, 3939, 0), Location.create(2723, 4324, 0), Skills.THIEVING, 10000.0, "rogues-castle", level = 60, blessed = true),
    )

    /** The realm's copies round the weak and invisible portals (the copied locs' extent, to whole chunks). */
    val WEAK_COPIES = listOf(
        ZoneBorders(3280, 4176, 3311, 4199), ZoneBorders(3216, 4176, 3247, 4199),
        ZoneBorders(2824, 4368, 2871, 4399), ZoneBorders(2704, 4304, 2735, 4335),
    )

    /**
     * Summer's End and anything after Spirit of Summer that talks to the farm's spirit: each hook returns true when it
     * took the conversation. The real farm's spirit (NPC 7981) belongs to [SpiritOfSummerListeners].
     */
    val afterQuestTalk = ArrayList<(Player, NPC) -> Boolean>()

    private var configured = false

    fun configure() {
        if (configured) return
        configured = true
        ZoneBuilder.configure(RealmZone)
        RealmZone.register(VILLAGE)
        RealmZone.register(WEST)
        RealmZone.register(FARM)
        WEAK_COPIES.forEach { RealmZone.register(it) }
    }

    fun inRealm(player: Player): Boolean =
        VILLAGE.insideBorder(player) || WEST.insideBorder(player) || FARM.insideBorder(player) || SpiritFarm.inside(player) ||
            WEAK_COPIES.any { it.insideBorder(player) }

    fun unlockMusic(player: Player, name: String) {
        MusicEntry.getSongs().values.firstOrNull { it.name.equals(name, true) }?.let { player.musicPlayer.unlock(it.id, true) }
    }

    /**
     * The screen fades out, [action] runs, and it fades back in; then [after]. (A task queued inside [action] would be
     * replaced by the fade-in's own: the player's pulse manager runs one at a time.)
     */
    fun fade(player: Player, after: (() -> Unit)? = null, action: () -> Unit) {
        lock(player, 7)
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        runTask(player, 3) {
            action()
            player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
            runTask(player, 3) {
                player.interfaceManager.closeOverlay()
                if (inRealm(player)) openOverlay(player, OVERLAY)
                after?.invoke()
            }
        }
    }

    /** Between the worlds with the screen fading, as when the girl takes the player; [then] once it has faded back in. */
    fun travel(player: Player, dest: Location, then: (() -> Unit)? = null) {
        fade(player, then) { teleport(player, dest) }
    }

    /** Jennica's ring, operated by one of the realm's portals: through it either way. */
    fun operateRing(player: Player) {
        if (!isQuestComplete(player, Quests.SPIRIT_OF_SUMMER)) return sendMessage(player, "Nothing happens.")
        val here = player.location
        val blessed = content.quest.summersend.SummersEnd.ringBlessed(player)
        for (p in PORTALS) {
            if (p.blessed && !blessed) continue
            if (here.withinDistance(p.real, 2)) {
                travel(player, p.realm.transform(0, 1, 0)) { portalXp(player, p) }
                return
            }
            if (here.withinDistance(p.realm, 2)) {
                travel(player, p.real.transform(0, 1, 0))
                return
            }
        }
        sendMessage(player, "Nothing happens.")
    }

    /**
     * The first pass through each portal at its level or more (the quest pages' post-quest rewards); the farm's and the
     * weak portals' only after Summer's End (the 2009 wiki's Spirit Realm: "Experience is only given after Summer's End").
     */
    private fun portalXp(player: Player, p: Portal) {
        if (p.skill < 0) return
        if ((p.blessed || p.key == "farm") && !content.quest.summersend.SummersEnd.ringBlessed(player)) return
        val key = "/save:sos:portal-xp:${p.key}"
        if (getAttribute(player, key, false) || !hasLevelStat(player, p.skill, p.level)) return
        setAttribute(player, key, true)
        rewardXP(player, p.skill, p.xp)
    }

    private val CRATES = intArrayOf(37376, 37809, 37810, 37811)
    private val SACKS = intArrayOf(37377, 37812)
    private val GATES = intArrayOf(37352, 37354)
    private const val FURNACE = 11666

    /** Being in the realm: its overlay, no dropping, its things will not move, and a death there is safe. */
    object RealmZone : MapZone("spirit realm", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun enter(e: Entity): Boolean {
            if (e is Player) {
                openOverlay(e, OVERLAY)
                unlockMusic(e, "Shining Spirit")
            }
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player) runTask(e, 1) { if (!inRealm(e)) e.interfaceManager.closeOverlay() }
            return true
        }

        override fun interact(e: Entity, target: Node, option: Option): Boolean {
            val player = e as? Player ?: return false
            val opt = option.name.lowercase()
            if (target is Item && target !is GroundItem && opt == "drop") {
                sendMessage(player, "As you place your object on the ground, it starts fading into nothing, so you quickly pick it up again to avoid losing it.")
                return true
            }
            if (target is GroundItem && opt == "take" && (target.id == Items.SKULL_964 || SpiritFarm.inside(player))) {
                sendMessage(player, "You pick up the object, but all of a sudden realise that it's still lying there.")
                return true
            }
            if (target !is Scenery) return false
            val id = target.id
            when {
                id in GATES && opt == "open" -> sendMessage(player, "The gate doesn't seem to be locked or stuck, but you can't get it open.")
                id in CRATES && opt == "search" -> sendMessage(player, "You can't get the crate open. It doesn't appear to have been nailed shut, but for some reason it just won't budge.")
                id in SACKS && opt == "search" -> sendMessage(player, "For some strange reason, you can't get the sack open. It feels as if you're moving it around, but it's still just lying there.")
                id == FURNACE -> sendMessage(player, "You find yourself unable to interact with the furnace.")
                else -> return false
            }
            return true
        }

        override fun handleUseWith(player: Player, used: Item, with: Node): Boolean {
            if (with is NPC && with.id in SpiritOfSummerListeners.GIRLS) {
                sendMessage(player, "You find yourself unable to physically interact with the spirit of the little girl.")
                return true
            }
            return false
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            SpiritFarm.leave(player)
            player.fullRestore()
            player.properties.teleportLocation = REAL_FARM_ARRIVE
            sendMessage(player, "You wake in the real world.")
            return true
        }
    }
}
