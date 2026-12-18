package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Poltergeist: a sarcophagus with four censers round it and a ghost circling them. Its inscription names a herb; pick
 * that herb from the patch four times (Herblore; a wrong one hurts), consecrate them (Prayer), put them in the censers
 * and light them (Firemaking and a tinderbox), and open the sarcophagus (Thieving) (wiki). The ghost (634's), its round,
 * the inscription's words, the hurt (three tenths of life points) and four herbs to a patch are a fan server's.
 */
class Poltergeist(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "You hear a clunk as the doors unlock."
    lateinit var herb: Herb; private set
    var lit = 0; private set
    private var herbsLeft = HERBS_IN_PATCH
    lateinit var ghost: NPC
    override val once get() = listOf(Dg.obj634(herb.obj), Dg.obj634(CONSECRATED))

    enum class Herb(val obj: Int, val title: String) {
        CORIANGER(19653, "Corianger"), EXPLOSEMARY(19654, "Explosemary"), PARSLAY(19655, "Parslay"),
        CARDAMAIM(19656, "Cardamaim"), PAPREAPER(19657, "Papreaper"), SLAUGHTERCRESS(19658, "Slaughtercress")
    }

    override fun start() {
        herb = Herb.values()[rnd.nextInt(Herb.values().size)]
        val corners = listOf(tile(5, 5), tile(5, 10), tile(10, 10), tile(10, 5))
        ghost = NPC(Dg.npc634(GHOST), corners[0])
        ghost.isWalks = false
        ghost.init()
        var next = 1
        GameWorld.Pulser.submit(object : Pulse(1) {
            override fun pulse(): Boolean {
                if (!ghost.isActive) return true
                if (!ghost.walkingQueue.isMoving) {
                    ghost.walkingQueue.addPath(corners[next].x, corners[next].y)
                    next = (next + 1) % corners.size
                }
                return false
            }
        })
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            SARCOPHAGUS -> if (option == "read") read(p) else open(p, s)
            PATCH -> pick(p)
            CENSER -> sendMessage(p, "This censer would be ideal for burning something in.")
            CENSER_FULL -> light(p, s)
        }
    }

    fun read(p: Player) = sendDialogue(p, "The inscription reads: 'Here lies Leif, posthumously honoured with the discovery of ${herb.title}.'")

    /** The patch's herbs to choose from. */
    private fun pick(p: Player) {
        if (!can(p, Skills.HERBLORE, "harvest these herbs")) return
        if (herbsLeft == 0) { sendMessage(p, "The patch has no herbs left worth picking."); return }
        KinshipClasses.pick(p, "Which herb?", Herb.values().map { it.title }) { take(p, Herb.values()[it]) }
    }

    /** [p] picks [h] from the patch: the inscription's herb, or a sting. */
    fun take(p: Player, h: Herb) {
        if (herbsLeft == 0) return
        if (h != herb) {
            sendMessage(p, "The herb stings you as you pull at it.")
            impact(p, p.skills.maximumLifepoints * 3 / 10)
            return
        }
        if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
        lock(p, 1)
        animate(p, PICK)
        addItem(p, Dg.obj634(h.obj))
        xp(p, Skills.HERBLORE)
        herbsLeft--
        sendMessage(p, "With great care, you pick a clump of the herb.")
    }

    /** [p] consecrates a herb of the patch's (any, as the fan server: only the inscription's can be picked). */
    fun consecrate(p: Player, obj: Int) {
        if (!can(p, Skills.PRAYER, "consecrate the herbs")) return
        if (!removeItem(p, obj)) return
        lock(p, 2)
        animate(p, BLESS)
        playAudio(p, org.rs09.consts.Sounds.BONES_DOWN_2738) // consecrating sounds as burying bones does (BoneBuryListener)
        addItem(p, Dg.obj634(CONSECRATED))
        xp(p, Skills.PRAYER)
        sendMessage(p, "You consecrate the herbs.")
    }

    /** [p] piles consecrated herbs into censer [s]. */
    fun fill(p: Player, s: Scenery) {
        if (Dg.loc601(s.id) != CENSER || !removeItem(p, Dg.obj634(CONSECRATED))) return
        lock(p, 1)
        playAudio(p, HERB_SOUND) // herbs handled sound as cleaning a herb does (HerbCleanListener)
        SceneryBuilder.replace(s, s.transform(loc(CENSER_FULL)))
        sendMessage(p, "You pile the herbs into the censer.")
    }

    private fun light(p: Player, s: Scenery) {
        if (!has(p, "Tinderbox", "light a censer") || !can(p, Skills.FIREMAKING, "light this")) return
        lock(p, 1)
        content.skill.firemaking.FireCatch.strike(p) // the tinderbox's loop stops once it is lit, with the fire's sound
        xp(p, Skills.FIREMAKING)
        SceneryBuilder.replace(s, s.transform(loc(CENSER_LIT)))
        if (++lit == 4) ghost.clear()
    }

    private fun open(p: Player, s: Scenery) {
        if (lit < 4) { sendMessage(p, "The sarcophagus won't budge while the poltergeist haunts it."); return }
        if (!can(p, Skills.THIEVING, "open the sarcophagus")) return
        animate(p, BLESS)
        xp(p, Skills.THIEVING)
        sendMessage(p, "You successfully open the sarcophagus.")
        SceneryBuilder.replace(s, s.transform(loc(SARCOPHAGUS_OPEN)))
        solve()
    }

    companion object {
        /** 634's: the sarcophagus and opened, the herb patch, the censer empty, filled and lit; the poltergeist; the consecrated herb. */
        const val SARCOPHAGUS = 54078; const val SARCOPHAGUS_OPEN = 54082; const val PATCH = 54074
        const val CENSER = 54094; const val CENSER_FULL = 54098; const val CENSER_LIT = 54102
        const val GHOST = 11245
        const val CONSECRATED = 19659
        const val HERBS_IN_PATCH = 4
        private const val PICK = 2282
        private const val BLESS = 827
        private const val HERB_SOUND = 5153 // the surface's herb-cleaning sound (HerbCleanListener)
    }
}
