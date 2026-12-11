package content.minigame.stealingcreation

import content.minigame.stealingcreation.StealingCreation.Kind
import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.node.item.Item
import core.plugin.Initializable

/**
 * The clay familiars (the 2009 wiki: Clay familiar, Summoning Pouch and Summoning Scroll (Stealing Creation), and the
 * Stealing Creation article). A pouch is shaped at the kiln from one clay of its class, with 1, 20, 40, 60 or 80
 * Summoning points left (the points, not the level), and summons, in the arena only and not from inside a fog bank, a
 * beast of burden that also fights: combat 25, 37, 58, 93, 139, room for 1, 6, 12, 18, 24 items. It stays until the game
 * ends or it is slain, and what it carries can't be pickpocketed. A clay deposit scroll (a class-n clay makes n) sends
 * everything it carries to the team's base, scoring as depositing it there would.
 */
object StealingCreationFamiliars {
    /** class 1's familiar (8240); each class two ids on, its combat form (shown Attack) the next id */
    const val FIRST_NPC = 8240
    const val SCROLL = 14421
    val CAPACITY = intArrayOf(1, 6, 12, 18, 24)

    fun npcFor(clazz: Int) = FIRST_NPC + 2 * (clazz - 1)
    fun classOfNpc(id: Int) = (id - FIRST_NPC) / 2 + 1

    /** A pouch's Summon: true when it was handled (pouches exist only in the arena). */
    fun summon(player: Player, pouch: Item): Boolean {
        val game = StealingCreationGame.of(player) ?: return false
        val clazz = Kind.POUCH.classOf(pouch.id).takeIf { it > 0 } ?: return false
        val level = StealingCreation.levelFor(clazz)
        when {
            game.inFog(player.location) -> sendMessage(player, "You can't summon from inside the fog.")
            player.familiarManager.hasFamiliar() -> sendMessage(player, "You already have a follower.")
            getStatLevel(player, Skills.SUMMONING) < level -> sendMessage(player, "You need a Summoning level of $level to summon this familiar.")
            getDynLevel(player, Skills.SUMMONING) < level -> sendMessage(player, "You need at least $level Summoning points to summon this familiar.")
            else -> {
                val familiar = ClayFamiliar(player, npcFor(clazz))
                if (familiar.spawnLocation == null) { sendMessage(player, "There isn't enough room for your familiar here."); return true }
                if (!player.inventory.remove(Item(pouch.id, 1))) return true
                player.familiarManager.familiar = familiar
                player.familiarManager.spawnFamiliar()
                familiar.transform() // its combat form: the other team sees Attack
            }
        }
        return true
    }

    /**
     * Where [owner]'s clay familiar (2 by 2) is set down, on a summon and a call: RegionManager.getSpawnLocation's ways
     * round the owner (north, east, south, west, then the diagonals), the first whose four tiles are open and from
     * whose corner the owner is in sight, else the first open one; open by the tiles' clipping alone. The arena is an
     * instance, whose landscape flags DynamicRegion.replaceChunk takes from the template's chunk at each chunk's place
     * (not its own piece's) and whose instance spot adds its own, so isTeleportPermitted refused open arena ground at
     * random ("There isn't enough room for your familiar here").
     */
    fun spawnTile(owner: Player): Location? {
        fun open(l: Location): Boolean {
            val f = RegionManager.getClippingFlag(l)
            return f != -1 && (f and 0x12c0102 == 0 || f and 0x12c0108 == 0 || f and 0x12c0120 == 0 || f and 0x12c0180 == 0)
        }
        var walled: Location? = null
        for (i in 0..7) {
            val dir = Direction.get(i)
            val l = owner.location.transform(if (dir.stepX < 0) dir.stepX - 1 else dir.stepX, if (dir.stepY < 0) dir.stepY - 1 else dir.stepY, 0)
            if (!(0..1).all { x -> (0..1).all { y -> open(l.transform(x, y, 0)) } }) continue
            if (!CombatSwingHandler.isProjectileClipped(l, owner, false)) { if (walled == null) walled = l; continue }
            return l
        }
        return walled
    }

    /** Takes [player]'s clay familiar away (out of the arena, game over); whatever it held was stripped first. */
    fun dismiss(player: Player) {
        (player.familiarManager.familiar as? ClayFamiliar)?.let { it.container.clear(); it.dismiss() }
    }
}

/**
 * One clay familiar. Its timer follows the game's clock, so it never runs out before the game does; it joins its owner's
 * fights with the other team (the transcript: "Fear not, master, for I will protect you!"); its special sends its load
 * home for a clay deposit scroll.
 */
@Initializable
class ClayFamiliar @JvmOverloads constructor(owner: Player? = null, id: Int = StealingCreationFamiliars.FIRST_NPC) : BurdenBeast(
    owner, id, LIFETIME, Kind.POUCH.item(StealingCreationFamiliars.classOfNpc(id)), 0,
    StealingCreationFamiliars.CAPACITY[StealingCreationFamiliars.classOfNpc(id) - 1], WeaponInterface.STYLE_ACCURATE
) {
    override fun construct(owner: Player, id: Int): Familiar = ClayFamiliar(owner, id)

    override fun getIds(): IntArray = IntArray(5) { StealingCreationFamiliars.npcFor(it + 1) }

    override fun specialMove(special: FamiliarSpecial): Boolean = false

    /** Set down where the arena's ground is open (StealingCreationFamiliars.spawnTile), on its summon and each call. */
    override fun getSpawnLocation(): Location? = StealingCreationFamiliars.spawnTile(owner)

    /** Clay Deposit: a scroll sends everything it carries to the team's base. */
    override fun executeSpecialMove(special: FamiliarSpecial): Boolean {
        val game = StealingCreationGame.of(owner) ?: return false
        if (!owner.inventory.contains(StealingCreationFamiliars.SCROLL, 1)) { sendMessage(owner, "You need a clay deposit scroll to do that."); return false }
        if (container.isEmpty) { sendMessage(owner, "Your familiar isn't carrying anything."); return false }
        if (!owner.inventory.remove(Item(StealingCreationFamiliars.SCROLL, 1))) return false
        visualizeSpecialMove()
        game.depositFrom(owner, container)
        return true
    }

    /** Only the arena's own items: nothing else is in the arena. */
    override fun isAllowed(owner: Player, item: Item): Boolean {
        if (StealingCreation.isArenaItem(item.id)) return true
        sendMessage(owner, "You can't store ${item.name.lowercase()} in this familiar.")
        return false
    }

    override fun handleFamiliarTick() {
        val game = StealingCreationGame.of(owner)
        if (game == null || !game.active) { StealingCreationFamiliars.dismiss(owner); return }
        // the details tab's minutes, and never down to the one-minute warning (Familiar warns at 100 and 50 ticks left)
        ticks = game.secondsLeft() * 100 / 60 + 102
        if (isInvisible || properties.combatPulse.isAttacking) return
        val foe = (owner.properties.combatPulse.getVictim() ?: owner.getAttribute<Entity?>("combat-attacker", null)) as? Player ?: return
        if (!owner.inCombat() && !owner.properties.combatPulse.isAttacking) return
        if (opponents(game, foe) && !game.inFog(location)) properties.combatPulse.attack(foe)
    }

    override fun isAttackable(entity: Entity, style: CombatStyle?, message: Boolean): Boolean {
        val game = StealingCreationGame.of(owner)
        val attacker = entity as? Player
        if (game != null && attacker != null) {
            val why = when {
                game.teamOf(attacker) == null -> ""
                game.teamOf(attacker) == game.teamOf(owner) -> "You can't attack your own team's familiar."
                game.inFog(attacker.location) || game.inFog(location) -> "You can't attack in the fog."
                game.teamAt(location) != null -> "It is safe inside its base."
                else -> null
            }
            if (why != null) { if (message && why.isNotEmpty()) sendMessage(attacker, why); return false }
        }
        return super.isAttackable(entity, style, message)
    }

    private fun opponents(game: StealingCreationGame, other: Player): Boolean {
        val mine = game.teamOf(owner); val theirs = game.teamOf(other)
        return mine != null && theirs != null && mine != theirs && !game.inFog(other.location) && game.teamAt(other.location) == null
    }

    companion object {
        /** the infobox's 30 minutes, in the familiar timer's ticks (100 a minute); the game's clock takes over at once */
        const val LIFETIME = 3000
    }
}
