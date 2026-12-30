package content.skill.slayer

import content.skill.slayer.SlayerManager
import core.api.sendItemOnInterface
import core.api.sendMessage
import core.api.setInterfaceText
import core.api.setVarp
import core.game.component.Component
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

private fun Int.fmt() = "%,d".format(this)
private fun white(s: Any) = "<col=ffffff>$s</col>"
private fun red(s: Any) = "<col=ff0000>$s</col>"
private const val GREEN = "<col=0dc10d>"

/**
 * The points a rewards window spends: Slayer's (SlayerManager) or the Skilling master's (content.skill). The containers'
 * and belts' tiers cost the same in either and are one tier (GearTiers.unlock).
 */
enum class Points(val label: String) {
    SLAYER("Slayer"), SKILLING("skilling");

    fun balance(player: Player): Int = when (this) {
        SLAYER -> SlayerManager.getInstance(player).slayerPoints
        SKILLING -> content.skill.SkillingTasks.of(player).points
    }

    /** Whether [n] more points stay under the most a player can hold. */
    fun fits(player: Player, n: Int): Boolean = balance(player) + n <= content.skill.SkillingTasks.MAX_POINTS

    /** Pays [n] points back (HandBack). */
    fun give(player: Player, n: Int) = when (this) {
        SLAYER -> SlayerManager.getInstance(player).slayerPoints = balance(player) + n
        SKILLING -> {
            content.skill.SkillingTasks.of(player).points = balance(player) + n
            content.skill.SkillingTaskVarps.send(player)
        }
    }

    /** Spends [cost] points, or says how many are needed; true if spent. */
    fun spend(player: Player, cost: Int): Boolean {
        val have = balance(player)
        if (have < cost) {
            sendMessage(player, "You need ${cost.fmt()} $label points for that; you have ${have.fmt()}.")
            return false
        }
        when (this) {
            SLAYER -> SlayerManager.getInstance(player).slayerPoints = have - cost
            SKILLING -> {
                content.skill.SkillingTasks.of(player).points = have - cost
                content.skill.SkillingTaskVarps.send(player)
            }
        }
        return true
    }
}

/** A one-off unlock on the Unlock tab: Slayer's [Capability]s, the Skilling master's (content.skill.SkillingUnlock). */
interface OneOff {
    val label: String
    val icon: Int
    /** The confirm box's text; [cell] the panel's two lines. */
    val text: String
    val cell: String
    val cost: Int
    /** Whether it sits in the Gear section. */
    val gear: Boolean
    val points: Points
    fun has(player: Player): Boolean
    /** Spends the points and unlocks it; returns the message to show. */
    fun buy(player: Player): String
}

/**
 * The assignments the Tasks tab works on: the Slayer master's ([SlayerRewardsInterface.SlayerBoard]) or the Skilling
 * master's (content.skill.SkillingBoard). Cancel, block and unblock behave the same for both.
 */
interface TaskBoard {
    val points: Points
    /** "Slayer" or "skilling", in messages. */
    val noun: String
    /** The current task's name, null when there is none. */
    fun task(player: Player): String?
    fun amount(player: Player): Int
    fun cancel(player: Player)
    fun blocked(player: Player): List<String>
    /** Blocks the current task and clears it; returns its name. */
    fun block(player: Player): String
    /** Unblocks the [i]th blocked task; returns its name, or null. */
    fun unblock(player: Player, i: Int): String?
}

/** An item on the Buy tab: [amount] of [obj] for [cost] points each time, bought 1, 5, 10 or 50 times at once. */
class Buy(
    val obj: Int,
    val amount: Int,
    val name: String,
    val description: String,
    val cost: Int,
    /** Spends the points and gives it once; returns a refusal, or null when bought. */
    val buy: (Player) -> String?,
)

/**
 * OSRS's Slayer Rewards window (interface 426), which the academy client draws over 530's Buy tab (164, the client's
 * AcademySlayerRewards) once this world says it handles it ([VARP]): the Unlock, Extend, Buy and Tasks tabs, the reward
 * points, and the confirm box the unlocks and tasks ask through.
 *
 * Unlock lists Gear (the one-off gear unlocks and the tiered [Gear]: containers and belts) and Capabilities (the other
 * [Capability]s), an entry each, which the world sends as one text the client lays out (see [entryData]). The Skilling
 * master opens the same window in its skilling mode ([openSkilling], the SKILLING bit): skilling points, the same
 * tiered Gear (one tier, whichever points bought it), its own unlocks, cosmetics and tasks (content.skill).
 * Buy sells 530's consumables; Tasks cancels, blocks and unblocks, on the mode's [TaskBoard].
 * The client adds its components to 164 after 530's 49; their ids are below and the same in the client (164, 165 and
 * 167 are held, unused).
 */
object SlayerRewardsInterface {
    const val IFACE = 164
    /** Bits 0-1 the tab, 2 the confirm box, 8 that this world handles the window, 11 the skilling mode (bit 9 was the Tool Leprechaun's coins, 10 Task storage). */
    const val VARP = 3445
    const val HANDLED = 0x100
    const val CONFIRMING = 4
    const val SKILLING = 0x800
    const val UNLOCK_TAB = 0
    const val EXTEND_TAB = 1
    const val BUY_TAB = 2

    const val CLOSE = 49
    const val TAB = 50 // 50..53: Unlock, Extend, Buy, Tasks
    const val POINTS = 54 // text: "Reward points: n", the open mode's
    const val CONFIRM_TEXT = 55
    const val BACK = 56
    const val CONFIRM = 57
    const val ENTRIES = 24
    const val ENTRY = 58 // 58..81: an Unlock entry (op "Unlock")
    const val ENTRY_DATA = 82 // 82..105: its text ([entryData]); empty hides it
    const val RECLAIM = 106 // 106..129: its Reclaim button
    const val BUYS = 10
    const val BUY = 130 // 130..139: a Buy item (Value, Buy-1, Buy-5, Buy-10, Buy-50)
    const val BUY_ICON = 140 // 140..149: its obj and amount
    const val BUY_PRICE = 150 // 150..159: its price; empty hides it
    const val TASK = 160 // text: the current assignment
    const val CANCEL = 161
    const val BLOCK = 162
    const val BLOCK_SKILL = 163 // the skilling mode's: every task of the current one's skill
    const val TASK_INFO = 166 // text: what the buttons do and cost
    const val BLOCKS = 8 // each behind a quest point requirement ([blockRequirement])
    const val BLOCKED = 168 // 168..175: a blocked task's row (op "Unblock")
    const val BLOCKED_NAME = 176 // 176..183: its task, Empty, or what it needs

    /** The packet opcodes of a component's ops 1-5. */
    const val OP1 = 155
    const val OP2 = 196
    const val OP3 = 124
    const val OP4 = 199
    const val OP5 = 234
    private val TIMES = mapOf(OP2 to 1, OP3 to 5, OP4 to 10, OP5 to 50)

    /** 2009's 30 and 100 on every preset: two and about seven of Duradel's tasks there. */
    const val CANCEL_PRICE = 30
    const val BLOCK_PRICE = 100
    /** Block skill, the Skilling master's: two and a half blocks. */
    const val BLOCK_SKILL_PRICE = 250

    private const val TAB_ATTR = "academy:slayer-rewards-tab"
    private const val CONFIRM_ATTR = "academy:slayer-rewards-confirm"
    private const val SKILLING_ATTR = "academy:slayer-rewards-skilling"

    private fun slayer(p: Player) = SlayerManager.getInstance(p)

    /** Spends [cost] Slayer points, or says how many are needed; true if spent. */
    fun spend(player: Player, cost: Int): Boolean = Points.SLAYER.spend(player, cost)

    /** An Unlock entry: a tiered [Gear] or a one-off ([Capability], or the Skilling master's); [extend] an Extend tab's. */
    class Entry(val gear: Gear? = null, val capability: OneOff? = null, val extend: Boolean = false) {
        val inGear get() = gear != null || capability?.gear == true
    }

    /**
     * The open tab's entries, in the Unlock list's slots: Unlock's, or on Extend the skilling mode's extends
     * (content.skill.SkillingExtend; Slayer has none, and the client says so).
     */
    fun shown(player: Player): List<Entry> = when {
        tab(player) != EXTEND_TAB -> entries(skilling(player))
        skilling(player) -> content.skill.SkillingExtend.shown().map { Entry(capability = it, extend = true) }
        else -> emptyList()
    }

    /** Unlock's entries: Gear first (the gear unlocks, then the tiered gear), then Capabilities; the skilling mode's own one-offs after the same gear. */
    fun entries(skilling: Boolean): List<Entry> {
        val ones: List<OneOff> = if (skilling) content.skill.SkillingUnlock.sold() else Capability.values().toList()
        val caps = ones.map { Entry(capability = it) }
        return caps.filter { it.inGear } + Gear.values().filter { RewardHomes.sells(if (skilling) Points.SKILLING else Points.SLAYER, it) }.map { Entry(gear = it) } + caps.filterNot { it.inGear }
    }

    private fun price(tier: Tier) = "${tier.cost.fmt()} points"

    /**
     * An entry as the client lays it out: fields split by "|": section (G or C, or E for an Extend tab's, under no header); icon (a one-off's "obj:0", or a tiered
     * gear's "g<Gear ordinal>:<tier>", which the client draws as that tier's own icon, the client's AcademyObjIcons); name;
     * description (two lines, the panel's); tiers (0 for a one-off); how many are unlocked; flags (c a checkbox, d dark
     * with Reclaim, g greyed); for tiered gear the hover's tiers, split by "~", each "g<ordinal>:<tier>^name^text^price";
     * and the price, on a line of its own at the cell's foot.
     */
    fun entryData(player: Player, e: Entry): String {
        val section = if (e.extend) "E" else if (e.inGear) "G" else "C" // E: no header (the client's Extend tab)
        e.capability?.let { c ->
            val has = c.has(player)
            return listOf(section, "${c.icon}:0", c.label, c.cell, "0", if (has) "1" else "0", "c", "",
                if (has) "${GREEN}Unlocked</col>" else red("${c.cost.fmt()} points")).joinToString("|")
        }
        val g = e.gear!!
        val t = GearTiers.tier(player, g)
        val icon = "g${g.ordinal}:${maxOf(t, 1)}"
        val name = g.tiers[maxOf(t, 1) - 1].name
        val lost = GearTiers.lost(player, g)
        val refusal = if (t < g.max) GearTiers.refusal(player, g) else null
        val text = when {
            lost -> "You no longer have it. Reclaim it here."
            t >= g.max -> g.tiers.last().cell
            else -> (if (t > 0) "Next: " else "") + g.tiers[t].cell
        }
        val cost = when {
            lost -> ""
            t >= g.max -> "${GREEN}Fully upgraded</col>"
            else -> red(price(g.tiers[t]))
        }
        val flags = (if (lost) "d" else "") + (if (!lost && t == 0 && refusal != null && g == Gear.CHARM_COLLECTOR) "g" else "")
        val hover = g.tiers.withIndex().joinToString("~") { (i, tier) -> "g${g.ordinal}:${i + 1}^${tier.name}^${tier.text}^${price(tier)}" }
        return listOf(section, icon, name, text, g.max.toString(), t.toString(), flags, hover, cost).joinToString("|")
    }

    /** A Buy of [items]: room for them, then the points, then the items (given first, a buy without the points kept them). */
    private fun bundle(obj: Int, amount: Int, name: String, text: String, cost: Int, vararg items: Item) =
        Buy(obj, amount, name, text, cost) { p ->
            when {
                !p.inventory.hasSpaceFor(*items) -> "You don't have enough inventory space."
                !spend(p, cost) -> ""
                else -> { items.forEach { p.inventory.add(Item(it.id, it.amount)) }; null }
            }
        }

    /**
     * The Buy tab: 530's (Slayer XP, the ring, Slayer Dart runes, broad bolts and arrows); the containers are unlocks.
     * At 2009's 400, 75 and 35 points on every preset: a x20 scaling made a lamp 52,000 points.
     */
    val BUY_LIST: List<Buy> get() {
        val xp = 400
        val ammo = 35
        return listOf(
            Buy(Items.ANTIQUE_LAMP_4447, 1, "Slayer XP", "Buy 10,000 Slayer XP.", xp) { p ->
                if (!spend(p, xp)) "" else { p.skills.addExperienceAsListed(Skills.SLAYER, 10000.0); null }
            },
            bundle(Items.RING_OF_SLAYING8_13281, 1, "Ring of slaying", "A ring which enables teleports to Slayer locations (8 charges).", 75,
                Item(Items.RING_OF_SLAYING8_13281)),
            bundle(Items.DEATH_RUNE_560, 250, "Slayer Dart runes", "Runes for 250 casts of Slayer Dart: 1,000 mind runes and 250 death runes.", ammo,
                Item(Items.MIND_RUNE_558, 1000), Item(Items.DEATH_RUNE_560, 250)),
            bundle(Items.BROAD_TIPPED_BOLTS_13280, 250, "Broad bolts", "250 broad bolts.", ammo, Item(Items.BROAD_TIPPED_BOLTS_13280, 250)),
            bundle(Items.BROAD_ARROWS_4172, 250, "Broad arrows", "250 broad arrows.", ammo, Item(Items.BROAD_ARROWS_4172, 250)),
        )
    }

    fun tab(player: Player): Int = player.getAttribute(TAB_ATTR, UNLOCK_TAB)
    fun skilling(player: Player): Boolean = player.getAttribute(SKILLING_ATTR, false)
    /** The open mode's tasks. */
    fun board(player: Player): TaskBoard = if (skilling(player)) content.skill.SkillingBoard else SlayerBoard
    fun buyList(player: Player): List<Buy> = if (skilling(player)) content.skill.SkillingRewards.BUY_LIST else BUY_LIST

    /** Opens the window on the tab the player last had open. */
    @JvmStatic fun open(player: Player) {
        player.removeAttribute(SKILLING_ATTR)
        show(player)
    }

    /** The Skilling master's: the same window, for skilling points. */
    @JvmStatic fun openSkilling(player: Player) {
        player.setAttribute(SKILLING_ATTR, true)
        show(player)
    }

    private fun show(player: Player) {
        player.removeAttribute(CONFIRM_ATTR)
        player.interfaceManager.open(Component(IFACE))
        refresh(player)
    }

    /** Sends everything the window shows and its state. */
    fun refresh(player: Player) {
        val skilling = skilling(player)
        val board = board(player)
        val confirming = player.getAttribute<Any?>(CONFIRM_ATTR, null) != null
        setVarp(player, VARP, HANDLED or tab(player) or (if (confirming) CONFIRMING else 0) or (if (skilling) SKILLING else 0))
        setInterfaceText(player, "Reward points: ${board.points.balance(player).fmt()}", IFACE, POINTS)
        val entries = shown(player)
        for (i in 0 until ENTRIES) {
            setInterfaceText(player, entries.getOrNull(i)?.let { entryData(player, it) } ?: "", IFACE, ENTRY_DATA + i)
        }
        val buys = buyList(player)
        for (i in 0 until BUYS) {
            val b = buys.getOrNull(i)
            setInterfaceText(player, b?.let { "${it.cost.fmt()}" } ?: "", IFACE, BUY_PRICE + i)
            if (b != null) sendItemOnInterface(player, IFACE, BUY_ICON + i, b.obj, b.amount)
        }
        val task = board.task(player)
        setInterfaceText(player, if (task == null) "none" else "${board.amount(player)} x $task", IFACE, TASK)
        setInterfaceText(player, "You may spend points to ${white("Cancel")} or ${white("Block")} your current task.<br>" +
            "If you ${white("cancel")} it, you may be assigned that target again in future. ${red("($CANCEL_PRICE points)")}<br>" +
            "If you ${white("block")} it, you will not get that assignment again. ${red("($BLOCK_PRICE points)")}<br>" +
            // the skilling mode's fourth line is Block skill's, in the box's four
            (if (skilling) "If you ${white("block its skill")}, you will get no task of that skill again. ${red("($BLOCK_SKILL_PRICE points)")}"
            else "${white("Neither")} option will reset your current tally of completed ${board.noun} tasks."),
            IFACE, TASK_INFO)
        val open = blockSlots(player)
        val blocked = board.blocked(player)
        for (i in 0 until BLOCKS) {
            val text = blocked.getOrNull(i)
                ?: if (i < open) "<col=9f9f9f>Empty</col>" else "<col=9f9f9f>Requires ${blockRequirement(i + 1, maxQuestPoints())} quest points</col>"
            setInterfaceText(player, text, IFACE, BLOCKED_NAME + i)
        }
    }

    /** Shows the confirm box with [text]; Confirm runs [action] and shows its message. */
    private fun ask(player: Player, text: String, action: (Player) -> String) {
        player.setAttribute(CONFIRM_ATTR, action)
        setInterfaceText(player, text, IFACE, CONFIRM_TEXT)
        refresh(player)
    }

    /** The most quest points a player can have on this world: every quest it has, done. */
    fun maxQuestPoints() = core.game.node.entity.player.link.quest.QuestRepository.getQuests().values.sumOf { it.questPoints }

    /**
     * The quest points block slot [slot] (1-8) needs: 530's 50, 100, 150 and 200 for the first four, then four more
     * evenly spaced up to [max]. On a world whose max is under 400 the first four steps shrink to max / 8 each, so
     * every slot can be reached and the eighth needs every quest.
     */
    fun blockRequirement(slot: Int, max: Int): Int {
        val step = minOf(50.0, max / 8.0)
        val req = if (slot <= 4) step * slot else 4 * step + (max - 4 * step) * (slot - 4) / 4
        return Math.round(req).toInt()
    }

    /** How many tasks [qp] quest points let a player block, on a world whose max is [max]. */
    fun blockSlots(qp: Int, max: Int) = (1..BLOCKS).count { qp >= blockRequirement(it, max) }

    /** How many tasks the player may block (admins have every slot). */
    fun blockSlots(player: Player) = if (player.isAdmin) BLOCKS else blockSlots(player.questRepository.points, maxQuestPoints())

    /** The message for a task block, or null when the player may block another. */
    fun blockRefusal(player: Player, on: TaskBoard = board(player)): String? {
        val blocked = on.blocked(player).size
        return when {
            on.task(player) == null -> "You don't have a ${on.noun} task."
            blocked >= BLOCKS -> "You can't block any more tasks."
            blocked >= blockSlots(player) -> "You need ${blockRequirement(blocked + 1, maxQuestPoints())} quest points to block ${if (blocked == 0) "a task" else "${blocked + 1} tasks"}."
            else -> null
        }
    }

    /** The Slayer master's tasks, for the Tasks tab. */
    object SlayerBoard : TaskBoard {
        override val points = Points.SLAYER
        override val noun = "Slayer"
        override fun task(player: Player): String? = slayer(player).activeTask?.getName()
        override fun amount(player: Player): Int = slayer(player).amount
        override fun cancel(player: Player) { slayer(player).clear() }
        override fun blocked(player: Player): List<String> = slayer(player).removed.map { it.getName() }
        override fun block(player: Player): String {
            val t = slayer(player).activeTask!!
            slayer(player).flags.removed.add(t)
            slayer(player).clear()
            return t.getName()
        }
        override fun unblock(player: Player, i: Int): String? {
            val t = slayer(player).removed.getOrNull(i) ?: return null
            return if (slayer(player).flags.removed.remove(t)) t.getName() else null
        }
    }

    /** A click on the window; true when it was one of the client's components. */
    fun click(player: Player, opcode: Int, button: Int): Boolean {
        val board = board(player)
        when (button) {
            CLOSE -> { player.interfaceManager.close(); return true }
            in TAB until TAB + 4 -> {
                player.setAttribute(TAB_ATTR, button - TAB)
                player.removeAttribute(CONFIRM_ATTR)
            }
            BACK -> player.removeAttribute(CONFIRM_ATTR)
            CONFIRM -> {
                @Suppress("UNCHECKED_CAST")
                val action = player.getAttribute<Any?>(CONFIRM_ATTR, null) as? (Player) -> String ?: return true
                player.removeAttribute(CONFIRM_ATTR)
                val message = action(player)
                if (message.isNotEmpty()) sendMessage(player, message)
            }
            in ENTRY until ENTRY + ENTRIES -> {
                val e = shown(player).getOrNull(button - ENTRY) ?: return true
                e.capability?.let { c ->
                    if (c.has(player)) sendMessage(player, "You have already unlocked ${c.label}.")
                    else ask(player, "Unlock ${white(c.label)} for ${white(c.cost.fmt())} points?<br><br>${c.text}") { p -> c.buy(p) }
                    return true
                }
                val g = e.gear!!
                val refusal = GearTiers.refusal(player, g)
                if (refusal != null) {
                    sendMessage(player, refusal)
                    return true
                }
                val next = g.tiers[GearTiers.tier(player, g)]
                ask(player, "Unlock the ${white(next.name)} for ${white(price(next))}?<br><br>${next.text}") { p -> GearTiers.unlock(p, g, board.points) }
                return true
            }
            in RECLAIM until RECLAIM + ENTRIES -> {
                val g = shown(player).getOrNull(button - RECLAIM)?.gear ?: return true
                sendMessage(player, GearTiers.reclaim(player, g))
            }
            // a Buy item, or its picture: an AI reading the window's components finds the picture (the item's options are
            // the client script's), so a press there buys as the item's own does
            in BUY until BUY + BUYS, in BUY_ICON until BUY_ICON + BUYS -> {
                val b = buyList(player).getOrNull((button - BUY) % BUYS) ?: return true
                if (opcode == OP1) {
                    sendMessage(player, "${b.name}: ${b.cost.fmt()} points. ${b.description}")
                    return true
                }
                val times = TIMES[opcode] ?: return true
                for (n in 0 until times) {
                    val refusal = b.buy(player)
                    if (refusal != null) {
                        if (refusal.isNotEmpty()) sendMessage(player, refusal)
                        break
                    }
                }
            }
            CANCEL -> {
                val task = board.task(player)
                if (task == null) {
                    sendMessage(player, "You don't have a ${board.noun} task.")
                    return true
                }
                ask(player, "Cancel your task, ${white(task)}, for ${white(CANCEL_PRICE)} points?<br><br>You may be assigned it again.") { p ->
                    when {
                        board.task(p) == null -> "You don't have a ${board.noun} task."
                        board.points.spend(p, CANCEL_PRICE) -> { board.cancel(p); "Your task has been cancelled." }
                        else -> ""
                    }
                }
                return true
            }
            BLOCK -> {
                val refusal = blockRefusal(player, board)
                if (refusal != null) {
                    sendMessage(player, refusal)
                    return true
                }
                ask(player, "Block ${white(board.task(player)!!)} for ${white(BLOCK_PRICE)} points?<br><br>You will not be assigned it again unless you unblock it.") { p ->
                    val again = blockRefusal(p, board)
                    when {
                        again != null -> again
                        board.points.spend(p, BLOCK_PRICE) -> "You will no longer be assigned ${board.block(p)}."
                        else -> ""
                    }
                }
                return true
            }
            BLOCK_SKILL -> {
                if (!skilling(player)) return true
                val refusal = blockRefusal(player, board)
                if (refusal != null) {
                    sendMessage(player, refusal)
                    return true
                }
                val skill = Skills.SKILL_NAME[content.skill.SkillingTasks.of(player).active!!.kind.skill]
                ask(player, "Block every ${white(skill)} task for ${white(BLOCK_SKILL_PRICE)} points?<br><br>You will not be assigned a $skill task again unless you unblock it.") { p ->
                    val again = blockRefusal(p, board)
                    when {
                        again != null -> again
                        board.points.spend(p, BLOCK_SKILL_PRICE) -> "You will no longer be assigned ${content.skill.SkillingBoard.blockSkill(p)} tasks."
                        else -> ""
                    }
                }
                return true
            }
            in BLOCKED until BLOCKED + BLOCKS -> {
                val i = button - BLOCKED
                val task = board.blocked(player).getOrNull(i) ?: return true
                ask(player, "Unblock ${white(task)}?<br><br>You may be assigned it again. The points you paid are not refunded.") { p ->
                    board.unblock(p, i)?.let { "You may be assigned $it again." } ?: ""
                }
                return true
            }
            else -> return false
        }
        refresh(player)
        return true
    }
}

class SlayerRewardsInterfaceListener : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(SlayerRewardsInterface.IFACE) { player, _, opcode, button, _, _ -> SlayerRewardsInterface.click(player, opcode, button) }
    }
}
