package content.minigame.dungeoneering

import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager

/**
 * The statue rooms' stone weapons (wiki, Dungeoneering/puzzles: three and ten statue weapon): mine the crumbling wall
 * for a stone block (a pickaxe; a failed swing hurts), carve it with the chisel lying in the room and a hammer into a
 * sword, bow or staff (Crafting; "a hilarious accident might destroy the block and cause damage"), give it to an unarmed
 * statue. Blocks and weapons carry from one statue room to another. The statues are 601's still ones (each class
 * unarmed with Arm, and armed: a fan server's table of which is which); ours the levels asked (the room's) and the hurt
 * (a tenth of life points).
 */
object StoneWeapons {
    const val BLOCK = 17415
    /** The stone sword, bow and staff: melee, ranged and magic. */
    val WEAPONS = listOf(17416, 17418, 17420)
    val NAMES = listOf("sword", "bow", "staff")
    const val CHISEL = 17444
    const val WALL = 49647
    /** 601's still statues of each class (melee, ranged, magic), unarmed (with Arm) and armed. */
    val UNARMED = listOf(11036, 11039, 11042)
    val ARMED = listOf(11051, 11045, 11048)
    const val CARVE = 6684
    const val ARM = 832
    private const val BLOCKED = 0x100

    /** The weapon that wins against [w] in the combat triangle: the sword the bow, the bow the staff, the staff the sword. */
    fun beats(w: Int) = (w + 2) % 3

    /** [room]'s crumbling wall mined by [p]: a stone block, or a fall of rock. */
    fun mine(room: PuzzleRoom, p: Player) {
        if (!room.can(p, Skills.MINING, "mine this wall") || !room.pickaxe(p)) return
        if (freeSlots(p) == 0) { sendMessage(p, "Not enough space in your inventory."); return }
        lock(p, 3)
        if (!room.succeeds(p, Skills.MINING)) {
            sendMessage(p, "You fail to mine the wall, and some rocks fall on you.")
            impact(p, p.skills.maximumLifepoints / 10)
            return
        }
        addItem(p, Dg.obj(BLOCK))
        room.xp(p, Skills.MINING)
        sendMessage(p, "You mine a stone block from the wall.")
    }

    /** [p] carves a stone block into weapon [w] (0 sword, 1 bow, 2 staff). */
    fun carve(p: Player, w: Int) {
        val d = Dungeon.of(p) ?: return
        // the level of the puzzle room carved in, else the floor's first statue room's
        val room = d.puzzleAt(p.location) ?: d.puzzles.values.firstOrNull { it is ThreeStatueWeapon || it is TenStatueWeapon } ?: return
        if (!inInventory(p, Dg.obj(BLOCK))) return
        if (!Dg.hasTool(p, CHISEL)) { sendMessage(p, "You need a chisel to carve the block."); return }
        if (!room.has(p, "Hammer", "carve the block") || !room.can(p, Skills.CRAFTING, "carve the block")) return
        animate(p, CARVE)
        lock(p, 3)
        removeItem(p, Dg.obj(BLOCK))
        if (!room.succeeds(p, Skills.CRAFTING)) {
            sendMessage(p, "You have a hilarious accident with the hammer and chisel, destroying the block in the process.")
            impact(p, p.skills.maximumLifepoints / 10)
            return
        }
        addItem(p, Dg.obj(WEAPONS[w]))
        room.xp(p, Skills.CRAFTING)
        sendMessage(p, "You carve the block into a stone ${NAMES[w]}.")
    }

    /** The carving choice, asked when a block is carved. */
    fun ask(p: Player) {
        sendDialogueOptions(p, "What would you like to carve?", "Stone sword.", "Stone bow.", "Stone staff.")
        addDialogueAction(p) { _, button -> if (button in 2..4) carve(p, button - 2) }
    }

    /** A still statue [id601] standing on [at] (its south-west tile), blocking its two by two tiles. */
    fun statue(id601: Int, at: Location, theme: Theme): NPC {
        val n = NPC(Dg.npc(id601, theme), at)
        n.isWalks = false
        n.isNeverWalks = true
        n.init()
        for (dx in 0..1) for (dy in 0..1) RegionManager.addClippingFlag(n.location.transform(dx, dy, 0), false, BLOCKED)
        return n
    }

    /** The chisel the statue rooms have in their middle. */
    fun chisel(room: PuzzleRoom) = DungeonDrops.place(Dg.obj(CHISEL), 1, room.tile(7, 7))

    /** The template's statue places [id] (two by two), removed for their statues: their south-west tiles, in template order. */
    fun placeholders(room: PuzzleRoom, id: Int): List<Location> = room.locs(id).map { SceneryBuilder.remove(it); it.location }
}

/**
 * Three statue weapon: three statues of the combat triangle, two armed and one not; carve the weapon neither armed one
 * holds and arm the third (wiki). The statues stand on the template's three statue places, melee, ranged and magic from
 * the west (a fan server's); which is unarmed is random.
 */
class ThreeStatueWeapon(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "The statue takes the weapon, and you hear a click. All the doors in the room are now unlocked."
    val statues = ArrayList<NPC>()
    var unarmed = -1; private set
    override val once get() = listOf(Dg.obj(StoneWeapons.CHISEL))

    override fun start() {
        unarmed = rnd.nextInt(3)
        StoneWeapons.placeholders(this, PLACE).take(3).forEachIndexed { i, at ->
            statues += StoneWeapons.statue(if (i == unarmed) StoneWeapons.UNARMED[i] else StoneWeapons.ARMED[i], at, dungeon.theme)
        }
        StoneWeapons.chisel(this)
    }

    override fun use(p: Player, s: Scenery, option: String) = StoneWeapons.mine(this, p)

    /** [p] arms statue [n]. */
    fun arm(p: Player, n: NPC) {
        val i = statues.indexOf(n)
        if (i != unarmed || solved) return
        if (!removeItem(p, Dg.obj(StoneWeapons.WEAPONS[i]))) { sendMessage(p, "You do not have the correct weapon to arm the statue with."); return }
        animate(p, StoneWeapons.ARM)
        sendMessage(p, "You put the weapon into the statue's hands.")
        n.transform(Dg.npc(StoneWeapons.ARMED[i], dungeon.theme))
        solve()
    }

    companion object {
        /** The template's statue places ("Statue.", two by two). */
        const val PLACE = 49653
    }
}

/**
 * Ten statue weapon: two rows of five statues, one row armed; arm each unarmed statue with the weapon that beats the one
 * facing it (wiki: sword beats bow, bow beats staff, staff beats sword). Once the row is armed they battle: the right
 * ones keep their weapons, the wrong ones lose theirs. The rows stand on the template's two rows of places; which row
 * is armed, with what, and each unarmed statue's class are random (ours); the battle is told, not shown (no source
 * gives the fighting statues' weapons).
 */
class TenStatueWeapon(dungeon: Dungeon, room: Int) : PuzzleRoom(dungeon, room) {
    override val solvedMessage = "Every statue holds its ground, and you hear a click. All the doors in the room are now unlocked."
    val armed = ArrayList<NPC>()
    val unarmed = ArrayList<NPC>()
    /** The armed row's weapons, the unarmed row's class, and the weapon each unarmed statue was given (-1 none). */
    val weapons = IntArray(5)
    val classes = IntArray(5)
    val given = IntArray(5) { -1 }
    override val once get() = listOf(Dg.obj(StoneWeapons.CHISEL))

    override fun start() {
        val rows = listOf(StoneWeapons.placeholders(this, NORTH).take(5), StoneWeapons.placeholders(this, SOUTH).take(5))
        val armedRow = rnd.nextInt(2)
        for (c in 0 until 5) {
            weapons[c] = rnd.nextInt(3); classes[c] = rnd.nextInt(3)
            armed += StoneWeapons.statue(StoneWeapons.ARMED[weapons[c]], rows[armedRow][c], dungeon.theme)
            unarmed += StoneWeapons.statue(StoneWeapons.UNARMED[classes[c]], rows[1 - armedRow][c], dungeon.theme)
        }
        StoneWeapons.chisel(this)
    }

    override fun use(p: Player, s: Scenery, option: String) = StoneWeapons.mine(this, p)

    /** [p] arms unarmed statue [n]: with the one stone weapon carried, or the one asked for. */
    fun arm(p: Player, n: NPC) {
        val c = unarmed.indexOf(n)
        if (c < 0 || given[c] >= 0 || solved) return
        val carried = (0 until 3).filter { inInventory(p, Dg.obj(StoneWeapons.WEAPONS[it])) }
        when (carried.size) {
            0 -> sendMessage(p, "You have no stone weapon to arm the statue with.")
            1 -> arm(p, c, carried[0])
            else -> {
                sendDialogueOptions(p, "Which weapon?", *carried.map { "Stone ${StoneWeapons.NAMES[it]}." }.toTypedArray())
                addDialogueAction(p) { _, button -> carried.getOrNull(button - 2)?.let { arm(p, c, it) } }
            }
        }
    }

    fun arm(p: Player, c: Int, w: Int) {
        if (given[c] >= 0 || !removeItem(p, Dg.obj(StoneWeapons.WEAPONS[w]))) return
        animate(p, StoneWeapons.ARM)
        given[c] = w
        unarmed[c].transform(Dg.npc(StoneWeapons.ARMED[w], dungeon.theme))
        if (given.any { it < 0 }) return
        // the battle
        for (k in 0 until 5) if (given[k] != StoneWeapons.beats(weapons[k])) {
            given[k] = -1
            unarmed[k].transform(Dg.npc(StoneWeapons.UNARMED[classes[k]], dungeon.theme))
        }
        if (given.all { it >= 0 }) solve()
        else party().forEach { sendMessage(it, "The statues battle; those with the wrong weapons lose them.") }
    }

    companion object {
        /** The template's two rows of statue places ("Nothing", two by two), north and south. */
        const val NORTH = 49628
        const val SOUTH = 49631
    }
}
