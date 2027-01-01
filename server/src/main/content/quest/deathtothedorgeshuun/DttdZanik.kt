package content.quest.deathtothedorgeshuun

import content.data.Quests
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.HAM
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.HAM_SET
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MACHINE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MET_ZANIK
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MILL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.NOT_STARTED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.REVIVED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.SIGMUND
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.STOREROOM
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TALKED_MISTAG
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TEARS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TOUR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TUNNEL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_CITIZENS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_CORPSE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_DEACON
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_DUKE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_EDGE_WARNED
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_GOBLINS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_HAM_CIVILIANS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_IN_CELLAR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_JOHANHUS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_PRIEST
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SHOP
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_SUN
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_TRAPDOOR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_BODY
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_DEAD
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_CRATE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.stage
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.vb
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.setVb
import core.api.*
import core.game.interaction.MovementPulse
import core.game.node.entity.combat.BattleState
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder

/**
 * Zanik at the player's side. She is a private NPC for one player: she follows, catches up when left behind (stairs,
 * ladders, trapdoors), can be told to wait in the store rooms, and goes back to the castle cellar when dismissed or
 * when the player logs out. Her presence also drives what the tour and the hideout notice as you walk about.
 */
class ZanikFollower(id: Int, val owner: Player) : NPC(id) {
    /** Told to wait, she stops where she is: the follow (which never ends of itself) and its walk end with it. */
    var waiting = false
        set(value) {
            field = value
            if (value && !inCombat()) { pulseManager.clear(PulseType.STANDARD); walkingQueue.reset() }
        }
    /** A scene moves her: she neither follows nor waits until it lets her go. */
    var scripted = false
        set(value) {
            field = value
            if (value) { pulseManager.clear(PulseType.STANDARD); walkingQueue.reset() }
        }
    /** A tile she keeps to of her own accord while she follows you (out of a guard's sight). */
    var post: Location? = null
    /** What she does in a fight, a tick at a time: true while it keeps her from following. */
    var battle: (() -> Boolean)? = null
    var ticks = 0

    init {
        isWalks = false
        isRespawn = false
        properties.isRetaliating = false // she picks her own shots
    }

    /** Those who strike at her hurt her, and she flinches and cries out, but her death is not in this story. */
    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        if (state.estimatedHit >= skills.lifepoints) state.estimatedHit = maxOf(0, skills.lifepoints - 1)
    }

    override fun tick() {
        super.tick()
        if (!owner.isActive || owner.getAttribute<ZanikFollower?>(DttdZanik.ATTR, null) !== this) {
            clear()
            return
        }
        ticks++
        if (scripted) return
        if (battle?.invoke() == true) return
        post?.takeIf { !waiting }?.let { at ->
            pulseManager.clear(PulseType.STANDARD)
            if (location == at) face(owner) else if (!walkingQueue.hasPath()) forceWalk(this, at, "smart")
            return
        }
        val far = owner.location.z != location.z || !owner.location.withinDistance(location, 12)
        if (!waiting && far) {
            pulseManager.clear(PulseType.STANDARD)
            properties.teleportLocation = RegionManager.getSpawnLocation(owner, this) ?: owner.location
        } else if (!waiting && !pulseManager.hasPulseRunning() && !inCombat()) {
            pulseManager.run(object : MovementPulse(this, owner, Pathfinder.SMART) {
                override fun pulse(): Boolean { face(owner); return false }
            }, PulseType.STANDARD)
        } else if (waiting) {
            face(owner)
        }
        if (ticks % 2 == 0) DttdZanik.notice(owner, this)
    }
}

object DttdZanik {
    const val ATTR = "dttd:zanik"
    private const val ATTR_EDGE = "dttd:edge"
    private const val ATTR_KITCHEN = "dttd:kitchen"
    private const val LOGOUT_KEY = "dttd-zanik"

    const val FOLLOWER = 4339
    const val FOLLOWER_HAM = 4340
    const val FOLLOWER_CRATE = 4341
    const val FOLLOWER_SHOWDOWN = 4342

    val HAM_STAGE = Location.create(3166, 9625, 0)
    val HAM_RUBBLE = Location.create(3166, 9622, 0)
    val MILL_SPOT = Location.create(3230, 3285, 0)

    fun current(player: Player): ZanikFollower? = player.getAttribute<ZanikFollower?>(ATTR, null)?.takeIf { it.isActive }
    fun following(player: Player) = current(player) != null
    fun isWaiting(player: Player) = current(player)?.waiting == true
    fun setWaiting(player: Player, waiting: Boolean) { current(player)?.waiting = waiting }

    fun start(player: Player): Boolean {
        val quest = player.questRepository.getQuest(Quests.DEATH_TO_THE_DORGESHUUN)
        if (!quest.hasRequirements(player)) return false
        quest.start(player)
        return true
    }

    /** The follower for the quest's stage. */
    fun summonForStage(player: Player) {
        summon(player, when (stage(player)) {
            HAM, STOREROOM -> FOLLOWER_HAM
            in SIGMUND..TUNNEL -> FOLLOWER_SHOWDOWN
            else -> FOLLOWER
        })
    }

    fun summon(player: Player, id: Int, at: Location? = null): ZanikFollower {
        current(player)?.let { it.clear() }
        val npc = ZanikFollower(id, player)
        npc.location = at ?: RegionManager.getSpawnLocation(player, npc) ?: player.location
        npc.init()
        setAttribute(player, ATTR, npc)
        setVb(player, VB_IN_CELLAR, 0)
        registerLogoutListener(player, LOGOUT_KEY) { p -> leave(p, toCellar = true) }
        return npc
    }

    /** Zanik leaves the player's side; at the stages she waits in the castle cellar, she is shown there. */
    fun leave(player: Player, toCellar: Boolean) {
        current(player)?.clear()
        removeAttribute(player, ATTR)
        clearLogoutListener(player, LOGOUT_KEY)
        val s = stage(player)
        if (toCellar && (s in TOUR..STOREROOM || s in REVIVED..MILL)) setVb(player, VB_IN_CELLAR, 1)
    }

    fun dismiss(player: Player) = leave(player, toCellar = true)

    fun takeRobes(player: Player) {
        for (id in HAM_SET) {
            if (amountInInventory(player, id) > 0) removeItem(player, Item(id, 1)) else removeItem(player, Item(id, 1), Container.EQUIPMENT)
        }
        sendMessage(player, "Zanik takes a set of H.A.M. robes from you.")
        DeathToTheDorgeshuun.setStage(player, TOUR)
        summon(player, FOLLOWER)
    }

    fun toured(player: Player, varbit: Int) = setVb(player, varbit, 1)

    fun layBody(player: Player) {
        removeItem(player, Item(ZANIK_BODY, amountInInventory(player, ZANIK_BODY)))
        DeathToTheDorgeshuun.setStage(player, TEARS)
    }

    /** A body lost on a death lies outside the hideout again: nobody else has one, and Juna answers only to it. */
    fun bodyBack(player: Player) {
        if (stage(player) == ZANIK_DEAD && !hasAnItem(player, ZANIK_BODY, true).exists()) setVb(player, VB_CORPSE, 1)
    }

    /** Lumbridge, for the tour: the town and its fields from the swamp to the Al Kharid gate, the castle, and the cellar. */
    fun inLumbridge(player: Player): Boolean {
        val l = player.location
        if (l.y > 6400) return l.x in 3136..3330 && l.y in 9530..9700
        return l.x in 3136..3266 && l.y in 3136..3330
    }

    /** Under the castle keep's roof. Its courtyard is open sky, and OSRS's scene plays there, a step out of the front door. */
    private fun inKeep(l: Location) = l.x in 3204..3216 && l.y in 3207..3230
    private fun inHamBase(l: Location) = l.x in 3140..3190 && l.y in 9600..9655
    private fun busy(player: Player) = player.interfaceManager.hasChatbox() || player.interfaceManager.isOpened() || player.locks.isMovementLocked

    fun open(player: Player, label: String, npc: NPC? = null) {
        val n = npc ?: current(player) ?: NPC(FOLLOWER, player.location)
        openDialogue(player, ZanikDialogue(player.username).also { it.forced = label }, n)
    }

    /** What Zanik says when talked to. */
    fun zanikLabel(player: Player): String {
        val following = following(player)
        val l = player.location
        return when (stage(player)) {
            TALKED_MISTAG -> "meet"
            MET_ZANIK -> "disguises"
            TOUR -> if (!following) "tour_cellar" else if (l.y > 6400) "remark11" else if (DeathToTheDorgeshuun.tourDone(player)) "tour_menu_done" else
                if (intArrayOf(VB_DUKE, VB_CITIZENS, VB_PRIEST, VB_GOBLINS, VB_SHOP, VB_SUN).none { vb(player, it) == 1 }) "given" else remark(player)
            HAM, STOREROOM -> when {
                !following -> "ham_cellar"
                DttdStoreroom.inside(player) -> DttdStoreroom.zanikLabel(player)
                !DeathToTheDorgeshuun.wearsHam(player) -> "ham_undisguised"
                inHamBase(l) -> if (vb(player, VB_JOHANHUS) == 1 || vb(player, VB_HAM_CIVILIANS) == 1) "ham_talked" else "ham_inside"
                else -> "ham_ready"
            }
            REVIVED -> "mill_cellar"
            MILL -> if (!following) "mill_dismissed" else if (l.withinDistance(MILL_SPOT, 16)) "at_mill" else "mill_cellar"
            SIGMUND -> "fight"
            MACHINE -> "smash"
            TUNNEL -> "smashed"
            else -> "end"
        }
    }

    private fun remark(player: Player): String {
        val pool = listOf(
            if (vb(player, VB_DUKE) == 1) 2 else 1,
            if (vb(player, VB_CITIZENS) == 1) 4 else 3,
            if (vb(player, VB_SHOP) == 1) 6 else 5,
            if (vb(player, VB_GOBLINS) == 1) 8 else 7,
            if (vb(player, VB_PRIEST) == 1) 10 else 9
        )
        return "remark" + pool.random()
    }

    /** What happens around Zanik as the two of you walk: run every other tick while she follows. */
    fun notice(player: Player, zanik: ZanikFollower) {
        if (busy(player) || zanik.waiting) return
        val l = player.location
        when (stage(player)) {
            TOUR -> {
                if (l.x in 3205..3212 && l.y in 3212..3217 && l.z == 0 && vb(player, VB_SUN) == 0 && !getAttribute(player, ATTR_KITCHEN, false)) {
                    setAttribute(player, ATTR_KITCHEN, true)
                    return open(player, "kitchen")
                }
                if (l.y < 6400 && l.z == 0 && inLumbridge(player) && !inKeep(l) && vb(player, VB_SUN) == 0) {
                    return DttdCutscenes.sun(player)
                }
                if (l.y < 6400 && !inLumbridge(player)) {
                    if (!getAttribute(player, ATTR_EDGE, false)) {
                        setAttribute(player, ATTR_EDGE, true)
                        setVb(player, VB_EDGE_WARNED, 1)
                        return open(player, "edge")
                    }
                } else removeAttribute(player, ATTR_EDGE)
                if (vb(player, VB_GOBLINS) == 0 && l.y < 6400) {
                    val goblin = RegionManager.getLocalNPCs(l, 4).firstOrNull { it.name == "Goblin" && !it.inCombat() }
                    if (goblin != null) return openDialogue(player, DttdTalk(player.username, "goblin"), goblin)
                }
            }
            HAM -> {
                if (!inHamBase(l) || !DeathToTheDorgeshuun.wearsHam(player)) return
                if (vb(player, VB_DEACON) == 0 && l.withinDistance(HAM_STAGE, 4)) {
                    setVb(player, VB_DEACON, 1)
                    return open(player, "deacon")
                }
                if (vb(player, VB_DEACON) == 1 && vb(player, VB_JOHANHUS) == 1 && l.withinDistance(HAM_RUBBLE, 2)) {
                    DeathToTheDorgeshuun.setStage(player, STOREROOM)
                    setVb(player, VB_TRAPDOOR, 1)
                    return open(player, "rubble")
                }
            }
        }
    }

    /**
     * Talk-to on anyone while Zanik is with you (NPCTalkListener asks first). True when the quest had something to
     * say. Mistag also starts the quest here.
     */
    @JvmStatic fun intercept(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        val n = player.username
        if (npc.id == MISTAG && s == NOT_STARTED && isQuestComplete(player, Quests.THE_LOST_TRIBE)) {
            openDialogue(player, DttdTalk(n, "mistag_start"), npc); return true
        }
        if (s == ZANIK_DEAD && npc.id in HAM_GUARDS) { openDialogue(player, DttdTalk(n, "ham_guard_after"), npc); return true }
        if (s == ZANIK_DEAD && npc.id == JIMMY) { openDialogue(player, DttdTalk(n, "jimmy"), npc); return true }
        val z = current(player) ?: return false
        if (!z.location.withinDistance(npc.location, 10)) return false
        val label = when (s) {
            TOUR -> when {
                npc.name == "Man" || npc.name == "Woman" ->
                    if (vb(player, VB_CITIZENS) == 0) "citizen_first" else "citizen" + (1..6).random()
                else -> TOUR_TALK[npc.id]
            }
            HAM, STOREROOM -> if (npc.id in HAM_GUARDS && DeathToTheDorgeshuun.wearsHam(player)) "ham_guard" else null
            REVIVED, MILL -> if (npc.id == KAZGAR) "kazgar_mill" else null
            else -> null
        } ?: return false
        openDialogue(player, DttdTalk(n, label), npc)
        return true
    }

    /** One Small Favour owns Johanhus; it asks here first. */
    @JvmStatic fun johanhus(player: Player, npc: NPC): Boolean {
        val label = when (stage(player)) {
            HAM, STOREROOM -> if (following(player) && DeathToTheDorgeshuun.wearsHam(player)) "johanhus" else null
            ZANIK_DEAD -> "johanhus_after"
            else -> null
        } ?: return false
        openDialogue(player, DttdTalk(player.username, label), npc)
        return true
    }

    /** The trapdoor into the hideout (HamHideoutPlugin asks first): Zanik will not go down before the tour is over. */
    @JvmStatic fun blocksHideout(player: Player): Boolean {
        if (!following(player)) return false
        return when (stage(player)) {
            TOUR -> { open(player, "hideout_tour"); true }
            in REVIVED..MILL -> { open(player, "hideout_mill"); true }
            else -> false
        }
    }

    /** Carrying Zanik in the crate: she objects when carried away from the mill. */
    fun watchCrate(player: Player) {
        submitIndividualPulse(player, object : Pulse(3) {
            var warned = false
            override fun pulse(): Boolean {
                if (!inEquipment(player, ZANIK_CRATE)) return true
                val away = !player.location.withinDistance(MILL_SPOT, 12)
                if (away && !warned && !busy(player)) {
                    warned = true
                    sendNPCDialogue(player, Z, "Why are we going away from the mill? We should get down there and save my city!", core.game.dialogue.FacialExpression.OLD_DISTRESSED)
                } else if (!away) warned = false
                return false
            }
        })
    }

    const val MISTAG = 2084
    const val KAZGAR = 2086
    const val JIMMY = 1718
    val HAM_GUARDS = intArrayOf(1710, 1711, 1712)
    val TOUR_TALK: Map<Int, String> = mapOf(
        741 to "duke", 278 to "cook", 0 to "hans", 2244 to "lumbridge_guide", 519 to "bob", 456 to "aereck",
        520 to "shop", 521 to "shop", 2237 to "gee", 2238 to "gee", 4900 to "cadmus", 4906 to "wilfred",
        4904 to "feoras", 705 to "harlan", 4902 to "monlum", 4901 to "finlay", 4907 to "banker", 4707 to "mikasi",
        1861 to "ranged", 4903 to "prayer", 4899 to "cooking", 758 to "fred", 3806 to "millie", 458 to "urhney",
        1834 to "candle", 925 to "border", MISTAG to "mistag_tour", KAZGAR to "kazgar_tour"
    )
}
