package platform.bots.minigames.shadesofmortton

import content.data.Quests
import content.minigame.shadesofmortton.MorttonTemple
import content.quest.shadesofmortton.ShadesOfMortton
import core.api.getScenery
import core.api.inInventory
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.NPCs
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.Levels
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.PopulationController
import platform.bots.minigames.Pvp
import platform.bots.minigames.RoleMix

/** What a helper came to the temple for. */
enum class TempleRole { BUILDER, GUARD }

/**
 * The Flamtaer temple's helpers: a few regulars (`minigame_bots_temple`) who are there while a person is, fewer the more
 * people there are, and gone when the last one leaves. Builders raise the walls section by section with their own hammer and
 * materials; a guard, and any builder a shade turns on, fights the Loar shades that come for the temple, but never one a
 * person is fighting. Each repair and kill earns the helper its own sanctity, as it would a player: a person's comes from
 * their own work, and the altar is left for them to light. A helper takes its own shades' remains, and goes home when its
 * materials or food are used up or its pack is full.
 */
object MorttonTempleBots : PopulationController("temple") {
    /** The path up from the town, south of the temple. */
    override val spawnArea = ZoneBorders(3498, 3300, 3507, 3304)
    /** The temple's grounds and a few steps about them. */
    private val GROUNDS = ZoneBorders(3482, 3298, 3528, 3333)
    /** On the grass before the south wall. */
    private val STAND = Location(3503, 3311, 0)
    private const val WALL = "temple:wall"

    val ROLES = RoleMix(listOf(TempleRole.BUILDER to 3, TempleRole.GUARD to 2))
    /** Sets of a beam, a brick and five paste a helper brings: 800 points of repair each. */
    const val BUILDER_SETS = 6
    /** The build total under which whole walls are reinforced as well, so the shades don't have one down at once. */
    private const val SOUND = MorttonTemple.MAX_BUILD * 9 / 10
    private val SHADES = setOf(NPCs.LOAR_SHADOW_1240, NPCs.LOAR_SHADE_1241)

    private fun visitors() = people().filter { it.location.z == 0 && GROUNDS.insideBorder(it) }

    override fun peopleAround() = visitors().isNotEmpty()

    /** The whole count for one person, one fewer for each more. */
    override fun population(): Int = visitors().size.let { if (it == 0) 0 else (MinigameBots.count(key) + 1 - it).coerceAtLeast(0) }

    fun role(bot: MinigameBot) = TempleRole.valueOf(bot.profile.role)

    override fun newProfile(): BotProfile {
        val around = visitors()
        val near = around.getOrNull(if (around.isEmpty()) 0 else bots.size % around.size)
        // a Loar shade is level 40 and they come by the dozen: helpers who can hold the place whoever they are helping
        val levels = Levels.build((Levels.matched(around, bots.size) ?: Levels.around(65, 25)).coerceAtLeast(60)).toMutableMap()
        levels[Skills.CRAFTING] = Levels.around(near?.skills?.getStaticLevel(Skills.CRAFTING) ?: 60, 20).coerceAtLeast(50) // from which a repair can go in at 35 and more
        return BotProfile(ROLES.next(bots.filter { !it.retiring }.map { role(it) }).name, levels,
            Levels.tierFor(levels.getValue(Skills.ATTACK), levels.getValue(Skills.DEFENCE)), 0.5, Competence.roll())
    }

    override fun dress(bot: MinigameBot) {
        val p = bot.player
        // one who has been through the quest: the temple asks it of a builder
        p.questRepository.getQuest(Quests.SHADES_OF_MORTTON)?.let { p.questRepository.setStageNonmonotonic(it, ShadesOfMortton.COMPLETE) }
        Gear.dress(p, bot.profile.gearTier, food = 8)
        if (role(bot) == TempleRole.BUILDER) p.inventory.add(Item(ShadesOfMortton.HAMMER), Item(ShadesOfMortton.TIMBER_BEAM, BUILDER_SETS),
            Item(ShadesOfMortton.LIMESTONE_BRICK, BUILDER_SETS), Item(ShadesOfMortton.SWAMP_PASTE, BUILDER_SETS * 5))
    }

    override fun committed(bot: MinigameBot) = false

    override fun recall(bot: MinigameBot, o: org.json.simple.JSONObject) = dress(bot) // for the quest it has done

    /** Nobody logs out with a shade on them, while anyone is there to see it. */
    override fun readyToLeave(bot: MinigameBot) = !bot.fighting() || !peopleAround()

    override fun think(bot: MinigameBot) {
        val p = bot.player
        if (!bot.ready()) return
        bot.acted()
        if (Pvp.sustain(bot, *Gear.FOOD)) return
        if (bot.retiring) { if (bot.fighting()) bot.flee(spawnArea.randomWalkableLoc); return }
        // fallen, and woken far away; or nothing left to go on with
        if (!GROUNDS.insideBorder(p) || spent(bot)) { bot.retiring = true; return }
        if (p.properties.combatPulse.isAttacking) return
        val shades = shades(bot)
        shades.firstOrNull { it.properties.combatPulse.getVictim() === p }?.let { drop(bot); bot.attack(it); return }
        if (role(bot) == TempleRole.BUILDER && build(bot)) return
        if (bot.busy()) return
        remains(bot)?.let { bot.pickUp(it); return }
        if (bot.fumble()) return
        if (role(bot) == TempleRole.GUARD) shades.filter { MorttonTemple.ZONE.insideBorder(it) }.minByOrNull { it.location.getDistance(p.location) }?.let { bot.attack(it); return }
        bot.task = "standing guard"
        bot.idleAround(STAND, 3)
    }

    private fun spent(bot: MinigameBot): Boolean {
        val p = bot.player
        if (p.inventory.freeSlots() == 0 && !inInventory(p, ShadesOfMortton.TIMBER_BEAM)) return true
        if (Gear.FOOD.none { inInventory(p, it) } && bot.hp * 2 < bot.maxHp) return true
        return role(bot) == TempleRole.BUILDER && MorttonTemple.resources(p) <= 100 && !inInventory(p, ShadesOfMortton.TIMBER_BEAM)
    }

    // ---- the walls ----

    /** The temple's fifteen sections: the ring two tiles about its altar. */
    fun sections(): List<Scenery> = (-2..2).flatMap { x -> (-2..2).mapNotNull { y -> getScenery(MorttonTemple.ALTAR.transform(x, y, 0)) } }
        .filter { it.id in MorttonTemple.WALLS }

    private fun drop(bot: MinigameBot) { bot.memory.remove(WALL) }

    /** At a wall, or on its way to one: true. False when every section is whole and the temple sound. */
    private fun build(bot: MinigameBot): Boolean {
        val p = bot.player
        val mine = bot.memory[WALL] as? Location
        val low = sections().filter { MorttonTemple.level(it) < 10 }
        if (mine == null && bot.busy()) return true
        val taken = bots.filter { it !== bot }.map { it.memory[WALL] }
        val free = low.filter { it.location !in taken }
        // a repair goes on by itself until the click after it: it is left for another wall once this one is whole and another
        // is not, or once the temple is sound
        if (mine != null && p.pulseManager.hasPulseRunning() && (low.any { it.location == mine } || free.isEmpty() && MorttonTemple.build < SOUND)) return true
        val open = free.ifEmpty { if (MorttonTemple.build < SOUND) sections().filter { it.location !in taken } else emptyList() }
        val people = visitors()
        val wall = open.filter { w -> people.none { it.location.withinMaxnormDistance(w.location, 1) } }.ifEmpty { open }
            .minByOrNull { it.location.getDistance(p.location) }
        if (wall == null) {
            if (mine != null) { p.pulseManager.clear(); drop(bot) }
            return false
        }
        bot.closeInterfaces()
        bot.memory[WALL] = wall.location
        bot.task = "repairing the temple"
        return bot.interact(wall, "repair")
    }

    // ---- the shades ----

    /** The shades about the temple the bot may fight: none a person is fighting. */
    private fun shades(bot: MinigameBot): List<NPC> = RegionManager.getLocalNPCs(MorttonTemple.ALTAR, 16)
        .filter { it.id in SHADES && it.isActive && !persons(it) && bot.canAttack(it) }

    private fun persons(shade: NPC): Boolean = isPerson(shade.properties.combatPulse.getVictim() as? Player) ||
        visitors().any { it.properties.combatPulse.getVictim() === shade }

    /** Remains of a shade of its own, near enough to go for. */
    private fun remains(bot: MinigameBot): GroundItem? {
        val p = bot.player
        if (p.inventory.freeSlots() == 0) return null
        return GroundItemManager.getItems().firstOrNull { it.id == ShadesOfMortton.LOAR_REMAINS && it.isActive && !it.isRemoved && it.droppedBy(p) && it.location.withinDistance(p.location, 15) }
    }
}
