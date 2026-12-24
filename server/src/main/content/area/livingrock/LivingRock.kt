package content.area.livingrock

import content.data.skill.SkillingTool
import core.api.*
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The Living Rock Caverns, as 2009-2010 had them (17 September 2009; ids from server/tools/cache/src/LivingRock575.kt):
 * the rope down from the Dwarven Mine, the concentrated coal and gold deposits that collapse and reopen, the remains the
 * creatures leave for 73 Mining, the pulley lift (a deposit box) and the ropes. The creatures are [LivingRockCreature].
 */
object LivingRock {
    const val LIVING_MINERALS = 16524
    const val PROTECTOR = 8950
    const val STRIKER = 8951
    const val PATRIARCH = 8952
    val REMAINS = mapOf(PROTECTOR to 8953, STRIKER to 8954, PATRIARCH to 8955)

    const val COAL_DEPOSIT = 62000
    const val GOLD_DEPOSIT = 62001
    const val ROPE_DOWN = 62002
    const val COLLAPSED_COAL = 62003
    const val COLLAPSED_GOLD = 62004
    const val ROPE_UP = 62005
    const val PULLEY_LIFT = 62006

    /** The rope down, placed by the server: 575's tile (3012,9831) is solid rock in 530's map (open floor starts at
     *  x 3014), so it hangs on the first open tile beside that rock face and the landing is the next one east. */
    val ROPE_DOWN_AT: Location = Location.create(3014, 9831, 0)
    val MINE_LANDING: Location = Location.create(3015, 9831, 0)
    val CAVERN_LANDING: Location = Location.create(3651, 5122, 0)

    /** Farli's camp, where the creatures leave a person be (the 2010 wiki: "a small, invisible barrier"). */
    val CAMP = ZoneBorders(3646, 5110, 3659, 5123)

    /** A deposit: its ore, the collapsed loc, the level, the ore's XP, and the rock its swings are rolled as. */
    enum class Deposit(val id: Int, val collapsed: Int, val ore: Int, val level: Int, val xp: Double, val rollLevel: Int, val rate: Double, val armour: Int, val armourChance: Int) {
        COAL(COAL_DEPOSIT, COLLAPSED_COAL, Items.COAL_453, 77, 50.0, 30, 0.4, 0, 4),
        GOLD(GOLD_DEPOSIT, COLLAPSED_GOLD, Items.GOLD_ORE_444, 80, 65.0, 40, 0.6, 1, 3);

        companion object { fun forId(id: Int) = values().firstOrNull { it.id == id } }
    }

    /** The twelve deposits, as 575's map places them (8 coal, 4 gold). */
    val DEPOSITS: List<Location> = listOf(
        3615 to 5090, 3625 to 5107, 3637 to 5094, 3647 to 5142, 3629 to 5148, 3664 to 5090,
        3674 to 5098, 3687 to 5107, 3667 to 5075, 3690 to 5125, 3690 to 5146, 3677 to 5160,
    ).map { (x, y) -> Location.create(x, y, 0) }

    /** A deposit stands 2-5 minutes, then lies collapsed 30-90 seconds (2010: "collapsing and reopening at random"). */
    fun standing() = RandomFunction.random(200, 500)
    fun collapsedFor() = RandomFunction.random(50, 150)

    const val REMAINS_KILLER = "lrc:killer"
    const val REMAINS_OPEN_AT = "lrc:open-at"
    /** Another person mines a kill's remains a minute after it fell (2010); the remains go after two. */
    const val REMAINS_PRIVATE_TICKS = 100
    const val REMAINS_TICKS = 200

    /** The remains [self] leaves where it fell, its killer's for a minute. */
    fun leaveRemains(self: NPC, killer: Entity) {
        val remains = NPC.create(REMAINS[self.id] ?: return, self.location)
        remains.isWalks = false
        remains.isNeverWalks = true
        remains.isRespawn = false
        setAttribute(remains, REMAINS_KILLER, (killer as? Player)?.username ?: "")
        setAttribute(remains, REMAINS_OPEN_AT, getWorldTicks() + REMAINS_PRIVATE_TICKS)
        remains.init()
        submitWorldPulse(object : Pulse(REMAINS_TICKS) {
            override fun pulse(): Boolean { if (remains.isActive) remains.clear(); return true }
        })
    }

    /** Whether [player] may mine [remains] now. */
    fun mayMine(player: Player, remains: NPC): Boolean =
        getAttribute(remains, REMAINS_KILLER, "") == player.username || getWorldTicks() >= getAttribute(remains, REMAINS_OPEN_AT, 0)

    /** A swing's success, rolled as MiningListener rolls a rock of [level] and [rate]. */
    fun success(player: Player, level: Int, rate: Double, tool: SkillingTool): Boolean {
        val lvl = 1 + getDynLevel(player, Skills.MINING) + getFamiliarBoost(player, Skills.MINING)
        val host = Math.random() * (100.0 * rate)
        val client = Math.random() * ((lvl - level) * (1.0 + tool.ratio))
        return host < client * core.ServerConstants.SKILL_SUCCESS_MULTIPLIER
    }
}

class LivingRockListeners : InteractionListener, StartupListener {
    override fun startup() {
        addLastingScenery(Scenery(LivingRock.ROPE_DOWN, LivingRock.ROPE_DOWN_AT, 22, 0))
        for (at in LivingRock.DEPOSITS) submitWorldPulse(object : Pulse(LivingRock.standing()) {
            override fun pulse(): Boolean {
                val deposit = getScenery(at)
                val kind = deposit?.let { LivingRock.Deposit.forId(it.id) }
                val down = LivingRock.collapsedFor()
                if (deposit != null && kind != null && deposit.isActive) replaceScenery(deposit, kind.collapsed, down)
                delay = down + LivingRock.standing()
                return false
            }
        })
    }

    override fun defineListeners() {
        on(LivingRock.ROPE_DOWN, IntType.SCENERY, "climb") { player, _ ->
            ClimbActionHandler.climb(player, Animation(827), LivingRock.CAVERN_LANDING)
            return@on true
        }
        on(LivingRock.ROPE_UP, IntType.SCENERY, "climb") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), LivingRock.MINE_LANDING)
            return@on true
        }
        on(LivingRock.PULLEY_LIFT, IntType.SCENERY, "deposit") { player, _ ->
            openDepositBox(player)
            return@on true
        }
        val deposits = LivingRock.Deposit.values().map { it.id }.toIntArray()
        defineInteraction(IntType.SCENERY, deposits, "mine", persistent = true, allowedDistance = 1, handler = ::mineDeposit)
        on(deposits, IntType.SCENERY, "prospect") { player, node ->
            prospect(player, "This rock contains ${getItemName(LivingRock.Deposit.forId(node.id)!!.ore).lowercase().removeSuffix(" ore")}.")
            return@on true
        }
        val remains = LivingRock.REMAINS.values.toIntArray()
        defineInteraction(IntType.NPC, remains, "mine", persistent = true, allowedDistance = 1, handler = ::mineRemains)
        on(remains, IntType.NPC, "prospect") { player, _ ->
            prospect(player, "These remains contain living minerals.")
            return@on true
        }
    }

    private fun prospect(player: Player, found: String) {
        sendMessage(player, "You examine the rock for ores...")
        queueScript(player, 3) { sendMessage(player, found); return@queueScript stopExecuting(player) }
    }

    private fun ready(player: Player, level: Int, what: String, product: Int, node: Node): SkillingTool? {
        val tool = SkillingTool.getPickaxe(player)
        when {
            getDynLevel(player, Skills.MINING) < level -> sendMessage(player, "You need a Mining level of $level to mine this rock.")
            tool == null -> sendMessage(player, "You do not have a pickaxe to use.")
            !platform.scaling.Batching.mayGather(player, product) && !(what == "living minerals" && inInventory(player, LivingRock.LIVING_MINERALS)) ->
                sendDialogue(player, "Your inventory is too full to hold any more $what.")
            !node.isActive -> {}
            else -> return tool
        }
        return null
    }

    private fun swing(player: Player, tool: SkillingTool) {
        if (animationFinished(player)) animate(player, tool.animation)
    }

    private fun mineDeposit(player: Player, node: Node, state: Int): Boolean {
        val deposit = LivingRock.Deposit.forId(node.id) ?: return clearScripts(player)
        if (!finishedMoving(player)) return restartScript(player)
        val name = getItemName(deposit.ore).lowercase()
        val tool = ready(player, deposit.level, name, deposit.ore, node) ?: return clearScripts(player)
        swing(player, tool)
        if (state == 0) {
            sendMessage(player, "You swing your pickaxe at the rock.")
            return delayScript(player, platform.scaling.Scaling.miningTicks(player, 4))
        }
        if (LivingRock.success(player, deposit.rollLevel, deposit.rate, tool)) {
            var ore = 1
            if (RandomFunction.roll(4)) ore++ // two ores at once (2010; the chance is not recorded)
            if (player.achievementDiaryManager.getDiary(DiaryType.VARROCK).level != -1 && player.achievementDiaryManager.armour >= deposit.armour &&
                RandomFunction.random(100) < deposit.armourChance) {
                ore++
                sendMessage(player, "The Varrock armour allows you to mine an additional ore.")
            }
            sendMessage(player, "You manage to mine some ${name.removeSuffix(" ore")}.")
            val rest = content.system.MiningBag.collect(player, deposit.ore, content.skill.Satchel.collect(player, deposit.ore, ore))
            if (rest > 0) platform.scaling.Batching.gather(player, deposit.ore, rest)
            platform.scaling.Batching.gathered(player, deposit.ore, ore)
            content.skill.SkillingTasks.gathered(player, content.skill.Kind.MINE, deposit.ore, ore, node)
            rewardXP(player, Skills.MINING, deposit.xp * ore)
        }
        return delayScript(player, platform.scaling.Scaling.miningTicks(player, 4))
    }

    private fun mineRemains(player: Player, node: Node, state: Int): Boolean {
        val remains = node as? NPC ?: return clearScripts(player)
        if (!finishedMoving(player)) return restartScript(player)
        val tool = ready(player, 73, "living minerals", LivingRock.LIVING_MINERALS, node) ?: return clearScripts(player)
        if (!LivingRock.mayMine(player, remains)) {
            sendMessage(player, "These remains are not yours to mine yet.")
            return clearScripts(player)
        }
        swing(player, tool)
        if (state == 0) {
            sendMessage(player, "You swing your pickaxe at the remains.")
            return delayScript(player, platform.scaling.Scaling.miningTicks(player, 4))
        }
        if (!LivingRock.success(player, 1, 0.6, tool)) return delayScript(player, platform.scaling.Scaling.miningTicks(player, 4))
        val minerals = RandomFunction.random(5, 25) // 5-24 (2010)
        remains.clear()
        sendMessage(player, "You manage to mine some living minerals.")
        addItemOrDrop(player, LivingRock.LIVING_MINERALS, minerals)
        rewardXP(player, Skills.MINING, 25.0)
        return clearScripts(player)
    }
}
