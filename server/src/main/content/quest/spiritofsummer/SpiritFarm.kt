package content.quest.spiritofsummer

import content.skill.farming.FarmingPatch
import content.skill.farming.Plantable
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DISCS
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DOLL
import content.quest.spiritofsummer.SpiritOfSummer.Companion.DRESSED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.FED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.FREED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.HELPING
import content.quest.spiritofsummer.SpiritOfSummer.Companion.RINGS
import content.quest.spiritofsummer.SpiritOfSummer.Companion.SUMMER
import content.quest.spiritofsummer.SpiritOfSummer.Companion.TRAPPED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.WASHED
import content.quest.spiritofsummer.SpiritOfSummer.Companion.WOLF
import content.quest.spiritofsummer.SpiritOfSummer.Companion.WYRM
import core.api.*
import core.api.utils.PlayerCamera
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The Spirit Realm's farm during Spirit of Summer: each player's own copy of the realm farm and the cave under it
 * (regions 44-46 x 66-67), with the girl in her father's rings, the emote conversation that frees her, Summer and the
 * elders, the altar that wakes Jallek's discs, and the Spirit Beast patrolling north of the farm until three newly
 * summoned familiars, given up on the discs as it steps on, shock it into the elders' trap. Also the real cave under
 * the farm (its own copy: bones and a skull on its altar crumble), and the little scenes the transcript marks.
 */
object SpiritFarm {
    private const val OX = 2816
    private const val OY = 4224
    private const val ATTR = "sos:farm"
    private const val ATTR_CAVE = "sos:real-cave"
    private const val LOGOUT = "sos-farm"

    const val GIRL_RINGED = NPCs.SPIRIT_7963
    val RINGS = intArrayOf(NPCs.SPIRIT_7976, NPCs.SPIRIT_7977, NPCs.SPIRIT_7978, NPCs.SPIRIT_7979, NPCs.SPIRIT_7980)
    const val GIRL_FREE = NPCs.SPIRIT_7981
    const val ERIK_SPIRIT = NPCs.SPIRIT_7987
    const val JALLEK_SPIRIT = NPCs.SPIRIT_7990
    const val MERANEK_SPIRIT = NPCs.SPIRIT_7992
    const val SUMMER_NPC = NPCs.SUMMER_BONDE_7986
    const val ERIK = NPCs.ERIK_BONDE_7989
    const val JALLEK = NPCs.JALLEK_LENKIN_7991
    const val MERANEK = NPCs.MERANEK_THANATOS_7993
    const val BEAST = NPCs.SPIRIT_BEAST_7995
    const val BEAST_TRAPPED = NPCs.SPIRIT_BEAST_7997

    // The farm's people (realm coordinates; the real farm's by (+287, -550))
    private val GIRL_AT = Location.create(2949, 4291, 0)
    private val ERIK_AT = Location.create(2952, 4291, 0)
    private val JALLEK_AT = Location.create(2945, 4294, 0)
    private val MERANEK_AT = Location.create(2947, 4294, 0)
    private val TRAPDOOR_TOP = Location.create(2962, 4288, 0)
    private val CAVE_SUMMER = Location.create(2839, 4317, 0)
    private val ALTAR = Location.create(2842, 4315, 0)
    private const val ALTAR_WRAPPER = 37913
    private const val ALTAR_PLAIN = 37901

    // The Beast's beat: anticlockwise round the north of the farm (its south-west tile; it is five tiles wide)
    private val BEAT = listOf(Location.create(2958, 4314, 0), Location.create(2926, 4314, 0), Location.create(2926, 4298, 0), Location.create(2958, 4298, 0))

    /** A disc: its tiles (scenery ids from the map, removed until it wakes), the familiar it takes, its stage. */
    class Disc(val sw: Location, val w: Int, val h: Int, val firstId: Int, val familiars: IntArray, val stage: Int) {
        fun contains(l: Location) = l.x in sw.x until sw.x + w && l.y in sw.y until sw.y + h
    }

    val WOLF_DISC = Disc(Location.create(2953, 4307, 0), 5, 5, 37752, intArrayOf(NPCs.SPIRIT_WOLF_6829, NPCs.SPIRIT_WOLF_6830), DISCS)
    val WYRM_DISC = Disc(Location.create(2944, 4312, 0), 5, 5, 37777, intArrayOf(NPCs.DESERT_WYRM_6831, NPCs.DESERT_WYRM_6832), WOLF)
    val SCORPION_DISC = Disc(Location.create(2922, 4303, 0), 3, 3, 37798, intArrayOf(NPCs.SPIRIT_SCORPION_6837, NPCs.SPIRIT_SCORPION_6838), WYRM)
    private val DISC_LIST = listOf(WOLF_DISC, WYRM_DISC, SCORPION_DISC)

    /** The man's gesture and the answers that please him (the quest page's table; Think repeats it). */
    val ANSWERS: Map<Emotes, Set<Emotes>> = mapOf(
        Emotes.YES to setOf(Emotes.NO, Emotes.ANGRY, Emotes.WAVE),
        Emotes.NO to setOf(Emotes.ANGRY, Emotes.WAVE, Emotes.CHEER),
        Emotes.BOW to setOf(Emotes.YES, Emotes.NO, Emotes.ANGRY, Emotes.SHRUG),
        Emotes.ANGRY to setOf(Emotes.BOW, Emotes.SHRUG, Emotes.CHEER),
        Emotes.WAVE to setOf(Emotes.ANGRY, Emotes.BOW, Emotes.SHRUG),
        Emotes.SHRUG to setOf(Emotes.YES, Emotes.NO, Emotes.WAVE, Emotes.CHEER),
        Emotes.CHEER to setOf(Emotes.YES, Emotes.BOW, Emotes.WAVE),
    )

    // Animations and spot animations: 530 ids by skeleton and the gfx list (guessed, see the report)
    private const val ANIM_GIRL_WASH = 10032
    private const val ANIM_GIRL_EAT = 10033
    private const val ANIM_GIRL_CLOTHES = 10036
    private const val ANIM_GIRL_DOLL = 10037
    private const val ANIM_BEAST_DEVOUR = 10057
    private const val ANIM_BEAST_SHOVE = 10058
    private const val ANIM_BEAST_SHOCKED = 10059
    private const val ANIM_BEAST_BREAK = 10065
    private const val GFX_DEVOUR = 1738
    private const val GFX_SHOCK = 1740
    private const val GFX_SOUL = 1737
    private const val GFX_CAGE = 1744

    class Farm(val base: Location, val regionIds: List<Int>, val owner: Player) {
        fun at(l: Location): Location = base.transform(l.x - OX, l.y - OY, l.z)
        fun local(l: Location): Location = Location.create(l.x - base.x + OX, l.y - base.y + OY, l.z)
        val npcs = ArrayList<NPC>()
        val rings = ArrayList<NPC>()
        var girl: NPC? = null
        var erik: NPC? = null
        var summer: NPC? = null
        var beast: NPC? = null
        val elders = ArrayList<NPC>()
        val hiddenDiscs = HashMap<Disc, List<Scenery>>()
        var manEmote: Emotes? = null
        var answered = true
        val used = HashSet<Emotes>()
        var beatIndex = 0
        var devouring = false
        var portalAsked = false
        var busy = false
    }

    fun current(player: Player): Farm? = getAttribute<Farm?>(player, ATTR, null)
    fun inside(player: Player): Boolean = current(player)?.let { player.location.regionId in it.regionIds } ?: false

    // ------------------------------------------------------------------ in and out

    /** Into the player's own realm farm, at the portal (or [arrive], in realm coordinates). */
    fun enter(player: Player, arrive: Location = SpiritRealm.REALM_FARM_ARRIVE, then: ((Farm) -> Unit)? = null) {
        leave(player)
        val regions = DynamicRegion.create(ZoneBorders(OX, OY, OX + 192, OY + 128))
        val farm = Farm(regions[0].baseLocation, regions.map { it.id }, player)
        regions.forEach { SpiritRealm.RealmZone.registerRegion(it.id) }
        setAttribute(player, ATTR, farm)
        registerLogoutListener(player, LOGOUT) { p -> leave(p); p.location = SpiritRealm.REAL_FARM_ARRIVE }
        populate(player, farm)
        SpiritRealm.travel(player, farm.at(arrive)) {
            GameWorld.Pulser.submit(FarmPulse(player, farm)) // once there: to it, a player still fading out has left the farm
            SpiritRealm.unlockMusic(player, "Troubled Spirit")
            then?.invoke(farm)
        }
    }

    /** Out of the farm copy, to [dest] (with a fade) or nowhere (a death or logout moves the player itself). */
    fun leave(player: Player, dest: Location? = null) {
        val farm = current(player) ?: return run { if (dest != null) SpiritRealm.travel(player, dest) }
        removeAttribute(player, ATTR)
        clearLogoutListener(player, LOGOUT)
        farm.npcs.forEach { if (it.isActive) it.clear() }
        farm.npcs.clear()
        farm.regionIds.forEach { SpiritRealm.RealmZone.unregisterRegion(it) }
        if (dest != null) SpiritRealm.travel(player, dest)
    }

    private fun spawn(farm: Farm, id: Int, at: Location, walks: Boolean = false): NPC {
        val n = NPC.create(id, farm.at(at))
        n.isRespawn = false
        n.isWalks = walks
        n.init()
        farm.npcs.add(n)
        return n
    }

    private fun populate(player: Player, farm: Farm) {
        val s = SpiritOfSummer.stage(player)
        // the altar shows its slots (the map's altar is the plain one); the discs sleep until the altar wakes them
        getScenery(farm.at(ALTAR))?.let { if (it.id == ALTAR_PLAIN) { removeScenery(it); addScenery(ALTAR_WRAPPER, it.location, it.rotation, it.type) } }
        for (d in DISC_LIST) if (s < d.stage) hideDisc(farm, d)
        when {
            s < FREED -> {
                farm.girl = spawn(farm, GIRL_RINGED, GIRL_AT)
                for (id in RINGS) farm.rings.add(spawn(farm, id, GIRL_AT))
            }
            s < SUMMER -> farm.girl = spawn(farm, GIRL_FREE, GIRL_AT)
            s < TRAPPED -> farm.summer = spawn(farm, SUMMER_NPC, if (s >= HELPING) CAVE_SUMMER else GIRL_AT)
        }
        if (s < TRAPPED) {
            farm.erik = spawn(farm, ERIK_SPIRIT, ERIK_AT)
            spawn(farm, JALLEK_SPIRIT, JALLEK_AT)
            spawn(farm, MERANEK_SPIRIT, MERANEK_AT)
            farm.beast = spawn(farm, BEAST, BEAT[0])
        } else {
            val b = spawn(farm, BEAST_TRAPPED, SCORPION_DISC.sw.transform(-1, -1, 0))
            farm.beast = b
            if (s == TRAPPED) spawnElders(farm)
            else farm.summer = spawn(farm, SUMMER_NPC, SCORPION_DISC.sw.transform(3, -3, 0))
        }
        farm.erik?.let { face(it, farm.at(GIRL_AT)) }
    }

    private fun spawnElders(farm: Farm) {
        val c = SCORPION_DISC.sw
        for ((id, at) in listOf(ERIK to c.transform(-3, 1, 0), JALLEK to c.transform(4, 1, 0), MERANEK to c.transform(1, -4, 0))) {
            val n = spawn(farm, id, at)
            farm.beast?.let { b -> face(n, b) }
            farm.elders.add(n)
        }
    }

    private fun hideDisc(farm: Farm, d: Disc) {
        val gone = ArrayList<Scenery>()
        for (x in 0 until d.w) for (y in 0 until d.h) {
            val sc = getScenery(farm.at(d.sw.transform(x, y, 0))) ?: continue
            if (sc.id in 37752..37806) { gone.add(sc); removeScenery(sc) }
        }
        farm.hiddenDiscs[d] = gone
    }

    private fun showDisc(farm: Farm, d: Disc) {
        farm.hiddenDiscs.remove(d)?.forEach { addScenery(Scenery(it.id, it.location, it.type, it.rotation)) }
    }

    // ------------------------------------------------------------------ the farm each tick

    private class FarmPulse(val player: Player, val farm: Farm) : Pulse(1) {
        var tick = 0
        override fun pulse(): Boolean {
            if (!player.isActive || SpiritFarm.current(player) !== farm) { farm.npcs.forEach { if (it.isActive) it.clear() }; return true }
            if (!SpiritFarm.inside(player)) { SpiritFarm.leave(player); return true }
            tick++
            SpiritFarm.portal(player, farm)
            SpiritFarm.beast(player, farm, tick)
            return false
        }
    }

    /** Standing on the portal, or running to the realm's edge: back to the real world? */
    private fun portal(player: Player, farm: Farm) {
        val l = farm.local(player.location)
        val onPortal = l.x == SpiritRealm.REALM_FARM_PORTAL.x && l.y == SpiritRealm.REALM_FARM_PORTAL.y
        val atEdge = l.x >= 2900 && (l.x < 2914 || l.x > 2976 || l.y < 4272 || l.y > 4324)
        if (!(onPortal || atEdge)) { farm.portalAsked = false; return }
        if (farm.portalAsked || farm.busy || player.dialogueInterpreter.dialogue != null) return
        farm.portalAsked = true
        openDialogue(player, LeaveRealmPrompt())
    }

    private fun footprintNear(b: NPC, l: Location, pad: Int): Boolean {
        val s = b.size()
        return l.x >= b.location.x - pad && l.x < b.location.x + s + pad && l.y >= b.location.y - pad && l.y < b.location.y + s + pad
    }

    private fun beast(player: Player, farm: Farm, tick: Int) {
        val b = farm.beast ?: return
        if (!b.isActive || b.id == BEAST_TRAPPED || farm.busy) return
        val s = SpiritOfSummer.stage(player)
        // too close: shoved out of its way (30-80 life points then: 3-8 here)
        if (player.location.z == b.location.z && footprintNear(b, player.location, 1) && tick % 2 == 0) {
            animate(b, ANIM_BEAST_SHOVE)
            impact(player, RandomFunction.random(3, 9))
            sendMessage(player, "The Beast isn't interested in fighting you, and shoves you out of its way.")
            val c = b.location.transform(b.size() / 2, b.size() / 2, 0)
            val dx = Integer.signum(player.location.x - c.x).let { if (it == 0) 1 else it }
            val dy = Integer.signum(player.location.y - c.y)
            forceWalk(player, player.location.transform(dx * 3, dy * 3, 0), "clip")
            return
        }
        val fam = player.familiarManager.familiar
        if (fam != null && player.familiarManager.hasFamiliar() && fam.isActive && fam.location.regionId in farm.regionIds && s in DISCS..WYRM) {
            if (footprintNear(b, fam.location, 1)) return devour(player, farm, b, fam)
            val disc = DISC_LIST.first { it.stage == s }
            if (!getAttribute(player, SpiritOfSummer.ATTR_BEAST_SEEN, false) && farm.local(b.location).withinDistance(disc.sw, 8)) {
                setAttribute(player, SpiritOfSummer.ATTR_BEAST_SEEN, true)
                firstApproach(player, farm, b, disc)
            }
            if (tick % 2 == 0) Pathfinder.find(b, fam.location).walk(b)
            return
        }
        if (!b.walkingQueue.isMoving) {
            val target = farm.at(BEAT[farm.beatIndex])
            if (b.location.withinDistance(target, 1)) farm.beatIndex = (farm.beatIndex + 1) % BEAT.size
            Pathfinder.find(b, farm.at(BEAT[farm.beatIndex])).walk(b)
        }
    }

    /** The first time it comes near a disc with a familiar out: a look at it, the player keeps control. */
    private fun firstApproach(player: Player, farm: Farm, b: NPC, disc: Disc) {
        val cam = PlayerCamera(player)
        val d = farm.at(disc.sw)
        cam.panTo(d.x - 6, d.y - 6, 900, 100)
        cam.rotateTo(b.location.x + 2, b.location.y + 2, 200, 100)
        runTask(player, 4) { cam.reset() }
    }

    private fun devour(player: Player, farm: Farm, b: NPC, fam: NPC) {
        face(b, fam)
        animate(b, ANIM_BEAST_DEVOUR)
        sendGraphics(Graphics(GFX_DEVOUR), fam.location)
        farm.devouring = true
        try { player.familiarManager.dismiss() } finally { farm.devouring = false }
        sendMessage(player, "The Spirit Beast has devoured your familiar!")
        sendNPCDialogue(player, SUMMER_NPC, "${SpiritOfSummer.name(player)}, you must give up the spirit to the disc before the Beast devours it, otherwise the energy is lost. But make sure that the Beast is still close enough to be hit by the disc's power!")
    }

    /** Called by Familiar.dismiss (one `// academy:` line): a familiar given up on its awake disc as the Beast steps on. */
    @JvmStatic
    fun dismissed(owner: Player, familiar: NPC) {
        val farm = current(owner) ?: return
        if (farm.devouring || farm.busy) return
        val s = SpiritOfSummer.stage(owner)
        val disc = DISC_LIST.firstOrNull { it.stage == s } ?: return
        val b = farm.beast ?: return
        if (familiar.id !in disc.familiars || !disc.contains(farm.local(familiar.location))) return
        val bl = farm.local(b.location)
        val touches = bl.x - 1 < disc.sw.x + disc.w && bl.x + b.size() + 1 > disc.sw.x && bl.y - 1 < disc.sw.y + disc.h && bl.y + b.size() + 1 > disc.sw.y
        if (!touches) return
        sendGraphics(Graphics(GFX_SOUL), familiar.location)
        shock(owner, farm, b, disc)
    }

    /** The dismiss option asks nothing here: a quick hand is the whole trick (quest guide). */
    @JvmStatic
    fun quickDismiss(player: Player): Boolean = current(player) != null && SpiritOfSummer.stage(player) in DISCS..WYRM && player.familiarManager.hasFamiliar()

    private fun shock(player: Player, farm: Farm, b: NPC, disc: Disc) {
        farm.busy = true
        b.walkingQueue.reset()
        visualize(b, ANIM_BEAST_SHOCKED, Graphics(GFX_SHOCK))
        val next = DISC_LIST.getOrNull(DISC_LIST.indexOf(disc) + 1)
        SpiritOfSummer.setStage(player, disc.stage + 5)
        val cam = PlayerCamera(player)
        lock(player, 12)
        GameWorld.Pulser.submit(object : Pulse(1) {
            var t = 0
            override fun pulse(): Boolean {
                when (t++) {
                    1 -> { cam.panTo(b.location.x - 8, b.location.y - 8, 1100, 100); cam.rotateTo(b.location.x + 2, b.location.y + 2, 200, 100) }
                    4 -> if (next != null) {
                        val d = farm.at(next.sw)
                        cam.panTo(d.x - 7, d.y - 7, 1100, 60); cam.rotateTo(d.x + next.w / 2, d.y + next.h / 2, 200, 60)
                    } else {
                        // the three elders appear and trap the Beast on the last disc
                        val at = b.location
                        b.clear(); farm.npcs.remove(b)
                        val trapped = spawn(farm, BEAST_TRAPPED, farm.local(at))
                        farm.beast = trapped
                        spawnElders(farm)
                        sendGraphics(Graphics(GFX_CAGE), trapped.location.transform(2, 2, 0))
                    }
                    6 -> if (next != null) showDisc(farm, next)
                    10 -> { cam.reset(); farm.busy = false; return true }
                }
                return false
            }
        })
    }

    // ------------------------------------------------------------------ the rings

    fun manGesture(player: Player): Emotes? {
        val farm = current(player) ?: return null
        val erik = farm.erik ?: return null
        if (farm.manEmote == null || farm.answered) {
            farm.manEmote = ANSWERS.keys.filter { (ANSWERS[it]!! - farm.used).isNotEmpty() }.random()
            farm.answered = false
        }
        face(erik, player)
        animate(erik, farm.manEmote!!.animation)
        return farm.manEmote
    }

    /** Called by the emote tab (one `// academy:` line in Emotes.handle): an answer to the man's gesture. */
    @JvmStatic
    fun emoted(player: Player, emote: Emotes) {
        val farm = current(player) ?: return
        if (SpiritOfSummer.stage(player) != SpiritOfSummer.RINGS || farm.rings.isEmpty()) return
        val erik = farm.erik ?: return
        if (!player.location.withinDistance(erik.location, 12)) return
        val man = farm.manEmote
        if (emote == Emotes.THINK) {
            if (man == null) return
            animate(erik, man.animation)
            sendMessage(player, "The spirit appears to be repeating himself.")
            return
        }
        if (man == null || farm.answered || emote !in ANSWERS.keys) {
            sendMessage(player, "For some reason, it doesn't look like he understood the gesture.")
            return
        }
        farm.answered = true
        if (emote in ANSWERS[man]!! && emote !in farm.used) {
            farm.used.add(emote)
            farm.rings.removeAt(farm.rings.size - 1).let { it.clear(); farm.npcs.remove(it) }
            sendMessage(player, "<col=00ff00>The spirit somehow seems pleased with your response and one of the rings around the little girl disappears...</col>")
            if (farm.rings.isEmpty()) freeGirl(player, farm)
        } else {
            farm.used.clear()
            while (farm.rings.size < RINGS.size) farm.rings.add(spawn(farm, RINGS[farm.rings.size], GIRL_AT))
            sendMessage(player, "<col=eb2f2f>The spirit somehow seems displeased with your response and all of the rings suddenly reappear around the little girl.</col>")
        }
    }

    private fun freeGirl(player: Player, farm: Farm) {
        val old = farm.girl ?: return
        val at = farm.local(old.location)
        old.clear(); farm.npcs.remove(old)
        farm.girl = spawn(farm, GIRL_FREE, at)
        SpiritOfSummer.setStage(player, FREED)
    }

    /** quest_helper's answer: the emote that removes the next ring (after talking to the man for his gesture). */
    @JvmStatic
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        val farm = current(player) ?: return null
        val man = farm.manEmote ?: return null
        if (farm.answered) return null
        val answer = (ANSWERS[man]!! - farm.used).firstOrNull() ?: return null
        return listOf(linkedMapOf("interface" to 464, "component" to answer.buttonId, "option" to answer.name.lowercase().replaceFirstChar { it.uppercase() }))
    }

    // ------------------------------------------------------------------ Summer, the altar and the elders

    /** "Follow me." Summer goes ahead to the trapdoor, it opens, and she waits by the altar below. */
    fun summerLeads(player: Player) {
        val farm = current(player) ?: return
        val s = farm.summer ?: return
        Pathfinder.find(s, farm.at(TRAPDOOR_TOP)).walk(s)
        runTask(player, 6) {
            setVarbit(player, SpiritOfSummer.VB_TRAPDOOR, 1, true)
            if (current(player) !== farm) return@runTask
            s.clear(); farm.npcs.remove(s)
            farm.summer = spawn(farm, SUMMER_NPC, CAVE_SUMMER)
        }
    }

    fun climbDown(player: Player) {
        val farm = current(player)
        animate(player, 827)
        lock(player, 2)
        if (farm != null && inside(player)) {
            runTask(player, 1) { teleport(player, farm.at(SpiritRealm.CAVE_ARRIVE)); sendMessage(player, "You climb down the ladder.") }
            return
        }
        // the real farm's cave: a copy of its own, outside the realm
        val cave = DynamicRegion.create(11331)
        setAttribute(player, ATTR_CAVE, cave.baseLocation)
        runTask(player, 1) {
            teleport(player, cave.baseLocation.transform(SpiritRealm.CAVE_ARRIVE.x - OX, SpiritRealm.CAVE_ARRIVE.y - 4288, 0))
            sendMessage(player, "You climb down the ladder.")
        }
    }

    fun climbUp(player: Player) {
        val farm = current(player)
        animate(player, 828)
        lock(player, 2)
        runTask(player, 1) {
            if (farm != null && inside(player)) teleport(player, farm.at(TRAPDOOR_TOP))
            else { removeAttribute(player, ATTR_CAVE); teleport(player, SpiritRealm.REAL_TRAPDOOR_TOP) }
            sendMessage(player, "You climb up the ladder.")
        }
    }

    /** Bones and the skull on the altar: slots in the realm, ashes in the real world. */
    fun useOnAltar(player: Player, item: Item): Boolean {
        val bones = item.id == Items.BONES_526
        if (current(player) == null || !inside(player)) {
            if (!removeItem(player, Item(item.id, 1))) return true
            addItem(player, Items.ASHES_592)
            sendMessage(player, if (bones) "You place the bones in one of the slots on the altar, and they immediately crumble to dust." else "You place the skull in the slot on the altar, and it immediately crumbles to dust.")
            return true
        }
        val farm = current(player)!!
        val v = getVarbit(player, SpiritOfSummer.VB_ALTAR)
        var placed = v % 6
        var skull = v >= 6
        if (SpiritOfSummer.stage(player) != HELPING) return run { sendMessage(player, "Nothing interesting happens."); true }
        if (bones) {
            if (placed >= 5) return run { sendMessage(player, "There are no open slots left to place the bones in."); true }
            if (!removeItem(player, Item(item.id, 1))) return true
            placed++
            sendMessage(player, "You place the bones in one of the slots on the altar.")
        } else {
            if (skull) return run { sendMessage(player, "There are no open slots left to place the skull in."); true }
            if (!removeItem(player, Item(item.id, 1))) return true
            skull = true
            sendMessage(player, "You place the skull in the slot on the altar.")
        }
        animate(player, 896)
        setVarbit(player, SpiritOfSummer.VB_ALTAR, placed + if (skull) 6 else 0, true)
        if (placed == 5 && skull) discsWake(player, farm)
        return true
    }

    /** "A disc with a spirit wolf symbol appears outside." */
    private fun discsWake(player: Player, farm: Farm) {
        SpiritOfSummer.setStage(player, DISCS)
        farm.busy = true
        val back = player.location
        val d = farm.at(WOLF_DISC.sw)
        SpiritRealm.fade(player) {
            teleport(player, d.transform(-4, -6, 0))
            val cam = PlayerCamera(player)
            cam.panTo(d.x - 6, d.y - 7, 800, 100)
            cam.rotateTo(d.x + 2, d.y + 2, 150, 100)
            runWorldTask(2) { showDisc(farm, WOLF_DISC) }
            runWorldTask(6) {
                SpiritRealm.fade(player) { cam.reset(); teleport(player, back); farm.busy = false }
            }
        }
    }

    /** "Summer appears." */
    fun summerAppears(player: Player) {
        val farm = current(player) ?: return
        if (farm.summer == null) farm.summer = spawn(farm, SUMMER_NPC, farm.local(player.location).transform(1, 0, 0))
        farm.summer?.let { face(it, player) }
    }

    /** "Erik Bonde, Meranek Thanatos, and Jallek Lenkin disappear." */
    fun eldersLeave(player: Player) {
        val farm = current(player) ?: return
        farm.elders.forEach { it.clear(); farm.npcs.remove(it) }
        farm.elders.clear()
        SpiritOfSummer.setStage(player, SpiritOfSummer.ELDERS_GONE)
        summerAppears(player)
    }

    /** The Beast breaks loose; the world turns white; back in the real world, the quest is done. */
    fun beastBreaksFree(player: Player) {
        val farm = current(player)
        farm?.beast?.let { animate(it, ANIM_BEAST_BREAK) }
        PlayerCamera(player).shake(0, 4, 4, 128, 4)
    }

    fun finale(player: Player) {
        lock(player, 10)
        openOverlay(player, SpiritRealm.OVERLAY_WHITE)
        runTask(player, 5) {
            PlayerCamera(player).reset()
            leave(player)
            teleport(player, SpiritRealm.REAL_FARM_ARRIVE)
            player.interfaceManager.closeOverlay()
            finishQuest(player, content.data.Quests.SPIRIT_OF_SUMMER)
            runTask(player, 2) { PlayerCamera(player).shake(0, 2, 2, 128, 3); runTask(player, 4) { PlayerCamera(player).reset() } }
        }
    }

    // ------------------------------------------------------------------ the start, and the village's scenes

    /** "Accept Quest": she leads the way to the farm's portal, and the realm pulls at the player. */
    fun followToPortal(player: Player) {
        setVarbit(player, SpiritOfSummer.VB_FARM_PORTAL, 1, true)
        val guide = NPC.create(GIRL_RINGED, SpiritRealm.REAL_FARM_SPIRIT.transform(-1, 0, 0))
        guide.isRespawn = false
        guide.isWalks = false
        guide.init()
        Pathfinder.find(guide, SpiritRealm.REAL_FARM_PORTAL).walk(guide)
        Pathfinder.find(player, SpiritRealm.REAL_FARM_PORTAL.transform(1, 1, 0)).walk(player)
        runTask(player, 8) {
            guide.clear()
            openDialogue(player, EnterRealmPrompt())
        }
    }

    /** "Ok": into the realm; the first time the spirits gesture and her father binds her. */
    fun enterFromPrompt(player: Player) {
        val first = SpiritOfSummer.stage(player) < SpiritOfSummer.RINGS
        if (first) SpiritOfSummer.setStage(player, SpiritOfSummer.RINGS)
        enter(player) { farm -> if (first) introScene(player, farm) }
    }

    private fun introScene(player: Player, farm: Farm) {
        farm.busy = true
        lock(player, 14)
        val cam = PlayerCamera(player)
        val g = farm.at(GIRL_AT)
        farm.rings.forEach { it.isInvisible = true }
        val talkers = farm.npcs.filter { it.id == JALLEK_SPIRIT || it.id == MERANEK_SPIRIT }
        GameWorld.Pulser.submit(object : Pulse(1) {
            var t = 0
            override fun pulse(): Boolean {
                when (t++) {
                    0 -> { cam.panTo(g.x - 5, g.y - 6, 700, 100); cam.rotateTo(g.x, g.y + 1, 150, 100) }
                    2 -> talkers.forEachIndexed { i, n -> animate(n, if (i == 0) Emotes.YES.animation else Emotes.BOW.animation) }
                    4 -> talkers.forEachIndexed { i, n -> animate(n, if (i == 0) Emotes.WAVE.animation else Emotes.CHEER.animation) }
                    6 -> farm.erik?.let { face(it, farm.girl ?: it); animate(it, Emotes.ANGRY.animation) }
                    in 7..11 -> farm.rings.getOrNull(t - 8)?.isInvisible = false
                    13 -> { farm.rings.forEach { it.isInvisible = false }; cam.reset(); farm.busy = false; return true }
                }
                return false
            }
        })
    }

    /** Whether the real patch has a limpwurt growing in it, and whether it is grown. */
    private fun limpwurt(player: Player): Pair<Boolean, Boolean> {
        val p = FarmingPatch.WILDERNESS_FLOWER.getPatchFor(player, false)
        val has = p.plantable == Plantable.LIMPWURT_SEED && !p.isDead
        return has to (has && p.isGrown())
    }

    /** From the real village to the realm's: then each wish already granted plays out, in order. */
    fun toRealmVillage(player: Player) {
        val (planted, grown) = limpwurt(player)
        setVarbit(player, SpiritOfSummer.VB_PATCH, if (planted && !grown) 1 else 0, true)
        SpiritRealm.travel(player, SpiritRealm.REALM_VILLAGE_ARRIVE) { wishes(player) }
    }

    fun wishes(player: Player) {
        val girl = findLocalNPC(player, NPCs.SPIRIT_7985) ?: return
        val s = SpiritOfSummer.stage(player)
        val (_, grown) = limpwurt(player)
        when {
            s == FREED && getVarbit(player, SpiritOfSummer.VB_BARREL) == 1 -> villageScene(player, girl, ANIM_GIRL_WASH, Location.create(2668, 4389, 0), WASHED) {
                sendPlayerDialogue(player, "Wow, that's strange. When I emptied the barrel in the real world, it filled up in here.")
            }
            s == WASHED && getVarbit(player, SpiritOfSummer.VB_LOG) == 1 -> villageScene(player, girl, ANIM_GIRL_EAT, Location.create(2648, 4397, 0), FED, null)
            s == FED && getVarbit(player, SpiritOfSummer.VB_WARDROBE) == 1 -> villageScene(player, girl, ANIM_GIRL_CLOTHES, Location.create(2655, 4391, 0), DRESSED, null)
            s == DRESSED && grown -> villageScene(player, girl, ANIM_GIRL_DOLL, Location.create(2665, 4391, 0), DOLL, null)
        }
    }

    private fun villageScene(player: Player, girl: NPC, anim: Int, spot: Location, next: Int, said: (() -> Unit)?) {
        lock(player, 12)
        val cam = PlayerCamera(player)
        GameWorld.Pulser.submit(object : Pulse(1) {
            var t = 0
            override fun pulse(): Boolean {
                when (t++) {
                    0 -> { cam.panTo(spot.x - 4, spot.y - 5, 600, 100); cam.rotateTo(spot.x, spot.y, 150, 100); Pathfinder.find(girl, spot).walk(girl) }
                    4 -> { face(girl, spot.transform(0, -1, 0)); animate(girl, anim) }
                    9 -> {
                        SpiritOfSummer.setStage(player, next)
                        if (next == DOLL) setVarbit(player, SpiritOfSummer.VB_PATCH, 0, true)
                        SpiritRealm.fade(player) {
                            cam.reset()
                            girl.properties.teleportLocation = SpiritRealm.REALM_VILLAGE_GIRL
                            runTask(player, 4) { said?.invoke(); if (said == null) wishes(player) }
                        }
                        return true
                    }
                }
                return false
            }
        })
    }
}
