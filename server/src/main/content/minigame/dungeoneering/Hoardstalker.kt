package content.minigame.dungeoneering

import core.game.world.map.path.Pathfinder
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder

/**
 * Enigmatic hoardstalker: the hoardstalker asks a riddle (a summoning bond: it needs summoning points, no level), and
 * lets the party on when shown the item it names; a wrong one hurts, up to about 400 life points. The item lies in the
 * room's side rooms behind locked doors (Thieving): on the tables by the chest, in the chest, on the bare floor of
 * another, or in a food barrel by the range and patch; one brought from elsewhere does as well (wiki: its riddles,
 * items and where each lies). Ours: the hoardstalker's place, the tiles the items lie on, which barrel, ten summoning
 * points an asking, the unholy symbol's riddle left out (no dungeon has one), the door opened turned a quarter.
 */
class Hoardstalker(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The hoardstalker steps aside, and you hear a click. All the doors in the room are now unlocked."
    lateinit var riddle: Riddle; private set
    /** Whether the party has heard the riddle. */
    var told = false; private set
    lateinit var stalker: NPC
    /** The barrel holding the item, where it is a barrel's (its template tile). */
    var barrel: Pair<Int, Int>? = null; private set
    private var chestFull = false
    override val once get() = listOf(Dg.obj(riddle.objs[0]))

    enum class Where { TABLE, CHEST, FLOOR, BARREL }

    /** A riddle; the 601 objs that answer it (the first is the one the room holds); where in the room it lies. */
    class Riddle(val text: String, val where: Where, vararg val objs: Int)

    override fun start() {
        riddle = RIDDLES[rnd.nextInt(RIDDLES.size)]
        stalker = NPC(Dg.npc634(STALKER), tile(STALKER_AT.first, STALKER_AT.second))
        stalker.isWalks = false
        stalker.init()
        val item = Dg.obj(riddle.objs[0])
        when (riddle.where) {
            Where.TABLE -> DungeonDrops.place(item, 1, tile(TABLE_AT.first, TABLE_AT.second))
            Where.FLOOR -> DungeonDrops.place(item, 1, tile(FLOOR_AT.first, FLOOR_AT.second))
            Where.CHEST -> chestFull = true
            // one that can be walked to from inside its side room: others and the range box some in
            Where.BARREL -> barrel = locs(FOOD_BARREL).filter { b -> Pathfinder.find(tile(11, 4), b).let { it.isSuccessful && !it.isMoveNear } }
                .map { local(it.location)!! }.filter { it in BARRELS }.ifEmpty { BARRELS }.let { it[rnd.nextInt(it.size)] }
        }
    }

    override fun use(p: Player, s: Scenery, option: String) {
        when (Dg.loc601(s.id)) {
            LOCKED_DOOR -> pick(p, s)
            CHEST -> {
                animate(p, SEARCH)
                if (!chestFull) { sendMessage(p, "You search the chest, but find nothing."); return }
                if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
                chestFull = false
                addItem(p, Dg.obj(riddle.objs[0]))
                sendMessage(p, "You search the chest and find something.")
            }
            FOOD_BARREL -> {
                animate(p, SEARCH)
                if (barrel == null || local(s.location) != barrel) { sendMessage(p, "You search the barrel, but find nothing."); return }
                if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
                barrel = null
                addItem(p, Dg.obj(riddle.objs[0]))
                sendMessage(p, "You search the barrel and find something.")
            }
        }
    }

    private fun pick(p: Player, s: Scenery) {
        if (!can(p, Skills.THIEVING, "pick this lock")) return
        animate(p, PICK)
        lock(p, 2)
        xp(p, Skills.THIEVING)
        SceneryBuilder.replace(s, Scenery(loc(OPEN_DOOR), s.location, s.type, (s.rotation + 1) and 3))
        sendMessage(p, "You pick the lock.")
    }

    /** [p] asks for the riddle. */
    fun ask(p: Player) {
        if (solved) { sendNPCDialogue(p, stalker.id, "Go on, then.", FacialExpression.NEUTRAL); return }
        val points = p.skills.getLevel(Skills.SUMMONING)
        if (points <= 0) { sendMessage(p, "You need summoning points to commune with the hoardstalker."); return }
        p.skills.setLevel(Skills.SUMMONING, maxOf(0, points - POINTS))
        told = true
        sendNPCDialogue(p, stalker.id, riddle.text, FacialExpression.THINKING)
    }

    /** [p] shows the hoardstalker [obj] (ours). */
    fun show(p: Player, obj: Int) {
        if (solved) return
        if (riddle.objs.none { Dg.obj(it) == obj }) {
            sendNPCDialogue(p, stalker.id, "That is not what I seek!", FacialExpression.ANGRY)
            impact(p, rnd.nextInt(p.skills.maximumLifepoints * 4 / 10 + 1))
            return
        }
        removeItem(p, obj)
        sendNPCDialogue(p, stalker.id, "Yes... that is what I seek.", FacialExpression.HAPPY)
        solve()
    }

    companion object {
        /** 601's: the side rooms' locked door and the door opened, the chest, the food barrel; 634's: the hoardstalker. */
        const val LOCKED_DOOR = 49600; const val OPEN_DOOR = 49603; const val CHEST = 49594; const val FOOD_BARREL = 49597
        const val STALKER = 11011
        const val POINTS = 10
        private const val SEARCH = 832
        private const val PICK = 2246
        /** Template tiles: the hoardstalker, the item on the tables by the chest, the item on the bare floor. */
        val STALKER_AT = 7 to 10
        val TABLE_AT = 5 to 2
        val FLOOR_AT = 12 to 13
        /** The food barrels by the range and the patch (the template's) but the one their side room's door shuts in as it opens (14, 5). */
        val BARRELS = listOf(10 to 3, 10 to 4, 13 to 1, 13 to 2, 14 to 2)

        /** The wiki's riddles but the unholy symbol's, with the dungeon's own objs (601's). */
        val RIDDLES = listOf(
            Riddle("Without me, a deathslinger is merely a gorajo with a stick.", Where.TABLE, 17752),
            Riddle("Though I'm light, I can not illuminate the dark.", Where.TABLE, 17796),
            Riddle("The blunt force I provide is surprisingly constructive.", Where.TABLE, 17883),
            Riddle("Completed I can make you dead, but currently I have no head.", Where.TABLE, 17747),
            Riddle("From your veins I flow, from essence did I grow.", Where.CHEST, 17787),
            Riddle("I can get you almost anything you want, but with no one to accept me, I am worthless.", Where.CHEST, 18201),
            Riddle("I pluck the denizens of the sea, to serve a salty sailor's tea.", Where.CHEST, 17794),
            Riddle("I am cursed with but one eye. And from Haystacks I will spy.", Where.CHEST, 17446),
            Riddle("Born through fire, I'm lost in winds and muddied in water.", Where.FLOOR, 17680),
            Riddle("Sticks and stones may break me, exercise may ache me.", Where.FLOOR, 17670),
            Riddle("Though my friends fly high, I was always destined to protect.", Where.FLOOR, 17341),
            Riddle("Remove my yellow skin, and dine on me within.", Where.BARREL, 18199),
            Riddle("I am water that brings fire to your heart.", Where.BARREL, 17536),
            Riddle("While many call me mould, some call me savoury.", Where.BARREL, 17819),
            Riddle("Without me you would perish, but fill a room with me and you would surely die.", Where.BARREL, 17492),
            Riddle("The slowest of assassins, I'm at home on your blade or in your drink.", Where.BARREL, 17596),
            Riddle("A serpent am I, yet on land I would die.", Where.BARREL, 18163, 18167, 18173))
        /** Every obj that answers a riddle (ours). */
        val ANSWERS: IntArray get() = RIDDLES.flatMap { r -> r.objs.map { Dg.obj(it) } }.distinct().toIntArray()
    }
}
