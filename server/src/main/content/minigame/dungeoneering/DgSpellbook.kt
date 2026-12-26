package content.minigame.dungeoneering

import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import content.skill.magic.SpellUtils
import content.skill.magic.homeTeleport
import core.api.addItem
import core.api.addItemOrDrop
import core.api.freeSlots
import core.api.inInventory
import core.api.isQuestComplete
import core.api.itemDefinition
import core.api.openDialogue
import core.api.removeItem
import core.api.sendMessage
import core.api.setComponentVisibility
import core.cache.def.impl.IfaceDefinition
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.equipment.WeaponInterface.WeaponInterfaces
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.combat.spell.SpellType
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.plugin.Plugin
import content.data.Quests
import org.rs09.consts.Items
import org.rs09.consts.Sounds
import java.util.WeakHashMap

/**
 * Daemonheim's spellbook (12 April 2010; 634's interface 950, ours 1170, DgSpellbook634.kt), open while a player is
 * in a dungeon in place of their own, which comes back as they leave:
 *  - it holds standard and lunar spells ([MODERN], [LUNAR]: cast as those books' own, the lunar ones only after Lunar
 *    Diplomacy and those Dream Mentor teaches after it too), cast with Daemonheim's runes ([RUNES]) and staves ([STAVES]);
 *    a combat spell's base XP is a tenth of the surface's ([baseXp]), and alchemy pays the Smuggler's coins, high
 *    alchemy twice what he pays ([alch]);
 *  - its own: Dungeon Home Teleport (to the start room), Create Gatestone (a stone to drop and teleport back to once;
 *    one at a time), Gatestone Teleport, and Group Gatestone Teleport (to the party's group gatestone, its carrier, or
 *    the leader, as the start room's portal does free; the leader carries it from complexity 5), and the four surges
 *    ([SurgeSpell], 634's casts and graphics at seqs 13580-13587 and spots 3170-3182);
 *  - its buttons: Defensive Casting (magic hits' XP shared with Defence), four filters (combat, teleport, spells
 *    lacking runes, spells above your level: each hides its spells and the rest close up), and Autocast on each
 *    autocastable spell (a staff wielded; its frame on the spell). A staff's Spell buttons on the combat tab open the same
 *    spells as a list ([AUTOCAST]).
 * A gatestone carried at a death drops where you died; leaving the dungeon loses it.
 */
object DgSpellbook {
    const val IFACE = 1170
    /** The list a staff's Spell buttons open on the combat tab, and the book's component of each of its spells (DgSpellbook634.kt). */
    const val AUTOCAST = 1179
    private val AUTOCAST_SPELLS = listOf(25, 27, 28, 30, 32, 36, 37, 41, 42, 43, 45, 47, 48, 49, 54, 58, 61, 62, 63, 66)
    const val GATESTONE = 18889
    const val GROUP_GATESTONE = 20328

    const val HOME = 24
    const val CREATE = 38
    const val TELEPORT = 39
    const val GROUP = 40
    private const val LOW_ALCH = 35
    private const val HIGH_ALCH = 46
    private const val DEFENSIVE_BUTTON = 2
    private const val FRAME = 68
    private val FILTERS = intArrayOf(7, 9, 11, 13) // combat, teleport, lacking runes, above your level
    private val SPELLS = 24..66

    /** Its standard spells: our component to the standard book's. */
    val MODERN = mapOf(
        25 to 1, 26 to 2, 27 to 4, 28 to 6, 29 to 7, 30 to 8, 31 to 9, 32 to 10, 33 to 11, 34 to 12, 35 to 13, 36 to 14,
        37 to 17, 41 to 20, 42 to 24, 43 to 27, 44 to 30, 45 to 33, 46 to 34, 47 to 38, 48 to 45, 49 to 48, 50 to 50,
        54 to 52, 56 to 53, 58 to 55, 59 to 56, 60 to 57,
    )

    /** Its lunar spells: Monster Examine, Cure Other, Humidify, Cure Me, Cure Group, Vengeance Other, Vengeance. */
    val LUNAR = mapOf(51 to 6, 52 to 1, 53 to 7, 55 to 23, 57 to 3, 64 to 19, 65 to 14)

    /** The surface's runes as Daemonheim's. */
    val RUNES = mapOf(
        Items.AIR_RUNE_556 to 19180, Items.WATER_RUNE_555 to 19181, Items.EARTH_RUNE_557 to 19182, Items.FIRE_RUNE_554 to 19183,
        Items.MIND_RUNE_558 to 19184, Items.CHAOS_RUNE_562 to 19185, Items.DEATH_RUNE_560 to 19186, Items.BLOOD_RUNE_565 to 19187,
        Items.BODY_RUNE_559 to 19188, Items.COSMIC_RUNE_564 to 19189, Items.ASTRAL_RUNE_9075 to 19190, Items.NATURE_RUNE_561 to 19191,
        Items.LAW_RUNE_563 to 19192, Items.SOUL_RUNE_566 to 19193,
    )

    /** Daemonheim's elemental staves (plain and empowered), endless runes of their element. */
    // plain, empowered, then their bound copies ("Water staff (b)", 601's 16163-16170): a staff bound to its player is the same staff
    val STAVES = mapOf(19180 to intArrayOf(18409, 18411, 17569, 17570), 19181 to intArrayOf(18397, 18399, 17563, 17564),
        19182 to intArrayOf(18401, 18403, 17565, 17566), 19183 to intArrayOf(18405, 18407, 17567, 17568))

    private const val BEFORE = "/save:dg:book-before"
    private const val DEFENSIVE = "dg:defensive-casting"
    private const val FILTERED = "dg:book-filters"
    private const val STONE = "dg:gatestone"
    private const val QUICK = "dg:quick-cast"
    private const val STONE_TICKS = 1_000_000
    private val groupStones = WeakHashMap<Dungeon, GroundItem>()

    @JvmStatic fun inBook(p: Player) = p.spellBookManager.spellBook == IFACE

    /** [p] comes into [d]: the book opens; the leader of a complexity 5 floor or more carries the group gatestone. */
    fun enter(d: Dungeon, p: Player) {
        if (!inBook(p)) p.setAttribute(BEFORE, p.spellBookManager.spellBook)
        p.properties.autocastSpell = null
        p.spellBookManager.setSpellBook(SpellBook.DUNGEONEERING)
        p.spellBookManager.update(p)
        redraw(p)
        if (d.players.firstOrNull() == p && d.settings.complexity >= 5) addItemOrDrop(p, GROUP_GATESTONE)
    }

    /** [p] leaves: their own book back, their gatestone gone. */
    fun leave(p: Player) {
        stone(p)?.let { GroundItemManager.destroy(it) }
        for (k in listOf(STONE, DEFENSIVE, FILTERED, QUICK)) p.removeAttribute(k)
        if (!inBook(p)) return
        p.getExtension<WeaponInterface>(WeaponInterface::class.java)?.selectAutoSpell(-1, true, true)
        p.properties.autocastSpell = null
        p.spellBookManager.setSpellBook(SpellBook.forInterface(p.getAttribute(BEFORE, SpellBook.MODERN.interfaceId)) ?: SpellBook.MODERN)
        p.removeAttribute(BEFORE)
        p.spellBookManager.update(p)
    }

    /** A death in [p]'s dungeon: the gatestones they carry drop where they fell. */
    fun died(p: Player) {
        for (id in intArrayOf(GATESTONE, GROUP_GATESTONE)) if (inInventory(p, id)) drop(p, id)
    }

    // ---- runes, staves, XP (SpellUtils, MagicSpell) ----

    /** [runes] as [p]'s book takes them: Daemonheim's in its book. */
    @JvmStatic fun runes(p: Player, runes: Array<Item>): Array<Item> =
        if (!inBook(p)) runes else Array(runes.size) { i -> runes[i].let { r -> RUNES[r.id]?.let { Item(it, r.amount) } ?: r } }

    /** Whether a wielded Daemonheim staff gives [rune] (null: not one of Daemonheim's elemental runes). */
    @JvmStatic fun staff(p: Player, rune: Int): Boolean? {
        val staves = STAVES[rune] ?: return null
        val weapon = p.equipment[3] ?: return false
        return weapon.id in staves
    }

    /** [spell]'s base XP: a tenth for a combat spell cast from this book (the 2010 wiki). */
    @JvmStatic fun baseXp(e: Entity, spell: MagicSpell, xp: Double): Double = if (e is Player && inBook(e) && spell is CombatSpell) xp / 10 else xp

    @JvmStatic fun defensive(e: Entity): Boolean = e is Player && inBook(e) && e.getAttribute(DEFENSIVE, false)

    // ---- the spells it holds (SpellListeners.run, MagicSpell.castSpell) ----

    /** The lunar spells want Lunar Diplomacy. */
    private fun lunar(p: Player, tell: Boolean): Boolean {
        if (isQuestComplete(p, Quests.LUNAR_DIPLOMACY)) return true
        if (tell) sendMessage(p, "You need to complete Lunar Diplomacy to cast this spell.")
        return false
    }

    /** The book and button of the listener spell at [button], or null for this book's own (alchemy is its own too). */
    fun listener(p: Player, button: Int): Pair<Int, String>? {
        if (button == LOW_ALCH || button == HIGH_ALCH) return null
        MODERN[button]?.let { return it to "modern" }
        LUNAR[button]?.let { return it to if (lunar(p, true)) "lunar" else "none" }
        return null
    }

    /** The standard or lunar MagicSpell at [button], if it is one. */
    @JvmStatic fun spell(p: Player, button: Int): MagicSpell? {
        MODERN[button]?.let { return SpellBook.MODERN.getSpell(it) }
        LUNAR[button]?.let { return if (lunar(p, false)) SpellBook.LUNAR.getSpell(it) else null }
        return null
    }

    /** The combat spell at [c], its own or the standard book's. */
    fun combat(c: Int): CombatSpell? =
        (SpellBook.DUNGEONEERING.getSpell(c) ?: MODERN[c]?.let { SpellBook.MODERN.getSpell(it) }) as? CombatSpell

    private fun componentOf(spell: CombatSpell): Int? =
        if (spell.book == SpellBook.DUNGEONEERING) spell.spellId
        else MODERN.entries.firstOrNull { spell.book == SpellBook.MODERN && it.value == spell.spellId }?.key

    // ---- its buttons (MagicTabInterface) ----

    /** A button of the book that is not a cast: true if handled. */
    fun button(p: Player, opcode: Int, c: Int): Boolean {
        when (c) {
            DEFENSIVE_BUTTON -> {
                val on = !p.getAttribute(DEFENSIVE, false)
                p.setAttribute(DEFENSIVE, on)
                sendMessage(p, if (on) "Defensive casting is on: your spells' hits train Defence as well as Magic." else "Defensive casting is off.")
                return true
            }
            in FILTERS -> {
                val off = filters(p).toMutableSet()
                if (!off.remove(c)) off.add(c)
                p.setAttribute(FILTERED, off)
                redraw(p)
                return true
            }
            CREATE -> {
                if (opcode != 196) return false
                p.setAttribute(QUICK, true)
                SpellListeners.run(CREATE, SpellListener.NONE, "dungeoneering", p)
                p.removeAttribute(QUICK)
                return true
            }
        }
        val spell = combat(c) ?: return false
        autocast(p, spell)
        return true
    }

    private fun autocast(p: Player, spell: CombatSpell) {
        val staff = p.getExtension<WeaponInterface>(WeaponInterface::class.java)
        if (p.properties.autocastSpell === spell) {
            staff.selectAutoSpell(-1, true, true)
        } else {
            val weapon = p.equipment[3]
            if (weapon == null || WeaponInterface.getWeaponInterface(weapon) != WeaponInterfaces.STAFF) {
                sendMessage(p, "You need to wield a staff to autocast."); return
            }
            if (p.skills.getLevel(Skills.MAGIC) < spell.levelRequirement()) {
                sendMessage(p, "You need a Magic level of ${spell.levelRequirement()} to cast this spell."); return
            }
            staff.selectAutoSpell(-1, false, true) // the last one's icon off the combat tab
            if (p.settings.attackStyleIndex < 3) staff.setAttackStyle(5) // casting, or defensive casting as the tab has it
            val onTab = if (spell.book == SpellBook.MODERN) staff.getAutospellId(spell.spellId) else -1 // the tab has no icon of a surge
            if (onTab >= 0) staff.selectAutoSpell(onTab, true, false) else p.properties.autocastSpell = spell
        }
        p.properties.combatPulse.updateStyle() // the fight measures a spell's range from now on, not the staff's reach
        frame(p)
    }

    /** A press on the combat tab's list: a spell to autocast, or Cancel. */
    @JvmStatic fun pick(p: Player, button: Int) {
        val spell = AUTOCAST_SPELLS.getOrNull(button)?.let { combat(it) }
        if (spell != null && p.properties.autocastSpell !== spell) autocast(p, spell)
        if (p.properties.autocastSpell == null) p.getExtension<WeaponInterface>(WeaponInterface::class.java).setAttackStyle(3)
    }

    /** The autocast frame on [p]'s autocast spell, or hidden. */
    @JvmStatic fun frame(p: Player) {
        if (!inBook(p)) return
        val at = p.properties.autocastSpell?.let { componentOf(it) }?.let { layout(p)[it] }
        if (at == null) { setComponentVisibility(p, IFACE, FRAME, true); return }
        p.packetDispatch.sendRepositionOnInterface(IFACE, FRAME, at.first - 2, at.second - 2)
        setComponentVisibility(p, IFACE, FRAME, false)
    }

    private fun filters(p: Player): Set<Int> = p.getAttribute(FILTERED, emptySet<Int>())

    private fun args(c: Int): Array<Any>? = IfaceDefinition.forId(IFACE, c)?.scripts?.unknown?.args

    /** The spell's level, from the book's own tooltip script. */
    fun level(c: Int): Int = args(c)?.getOrNull(4) as? Int ?: 0

    private fun name(c: Int): String = args(c)?.getOrNull(5) as? String ?: ""

    /** The runes the book says [c] takes (Daemonheim's). */
    fun bookRunes(c: Int): List<Item> {
        val a = args(c) ?: return emptyList()
        return (7..13 step 2).mapNotNull { i -> (a.getOrNull(i) as? Int)?.takeIf { it >= 0 }?.let { Item(it, a[i + 1] as Int) } }
    }

    private fun lacksRunes(p: Player, c: Int) =
        bookRunes(c).any { !SpellUtils.usingStaff(p, it.id) && content.skill.slayer.RunePouchSpells.available(p, it.id) < it.amount }

    /** Whether [c] shows under [p]'s filters. */
    fun shown(p: Player, c: Int): Boolean {
        val off = filters(p)
        return !(7 in off && combat(c) != null) && !(9 in off && "Teleport" in name(c)) &&
            !(11 in off && lacksRunes(p, c)) && !(13 in off && level(c) > p.skills.getStaticLevel(Skills.MAGIC))
    }

    /** The book's spells in their order (634's grid, row by row). */
    private val order: List<Int> by lazy {
        SPELLS.sortedWith(compareBy({ IfaceDefinition.forId(IFACE, it).baseY }, { IfaceDefinition.forId(IFACE, it).baseX }))
    }

    /** Where each spell [p] sees stands: the shown ones close up in 634's seven-column grid. */
    fun layout(p: Player): Map<Int, Pair<Int, Int>> =
        order.filter { shown(p, it) }.withIndex().associate { (i, c) -> c to (13 + 24 * (i % 7) to 12 + 24 * (i / 7)) }

    fun redraw(p: Player) {
        val at = layout(p)
        for (c in SPELLS) {
            val xy = at[c]
            setComponentVisibility(p, IFACE, c, xy == null)
            if (xy != null) p.packetDispatch.sendRepositionOnInterface(IFACE, c, xy.first, xy.second)
        }
        frame(p)
    }

    // ---- gatestones ----

    /** [p]'s gatestone on the floor, if it is still there. */
    fun stone(p: Player): GroundItem? = p.getAttribute<GroundItem?>(STONE, null)?.takeIf { live(it) }

    private fun live(g: GroundItem) = !g.isRemoved && GroundItemManager.getItems().contains(g)

    /** [p] puts down a gatestone ([id]): theirs is seen by them alone; the group's by the party. */
    fun drop(p: Player, id: Int) {
        if (!removeItem(p, id)) return
        if (id == GATESTONE) {
            stone(p)?.let { GroundItemManager.destroy(it) }
            p.setAttribute(STONE, GroundItemManager.create(GroundItem(Item(id), p.location, STONE_TICKS, p)))
        } else {
            val g = GroundItem(Item(id), p.location, STONE_TICKS, null).also { it.forceVisible = true }
            GroundItemManager.create(g)
            Dungeon.of(p)?.let { groupStones[it] = g }
        }
    }

    /** Where the party's group gatestone is: on the floor, with whoever carries it, or else with the leader. */
    fun groupStone(d: Dungeon): Location? {
        groupStones[d]?.takeIf { live(it) }?.let { return it.location }
        return (d.players.firstOrNull { inInventory(it, GROUP_GATESTONE) } ?: d.players.firstOrNull())?.location
    }

    /**
     * No teleport, the home one among them, leaves the luminescent icefiend's room (wiki, 2011-10 to 2013-05) or any boss's in hard mode (2013-09 on), and
     * Yk'Lagor's only from behind one of its pillars (2010-08-27 on).
     */
    internal fun held(p: Player, d: Dungeon): Boolean {
        if (d.map.roomAt(p.location) != d.layout.boss) return false
        val yk = d.bossMonster?.takeIf { it.isActive }?.fight as? YkLagor
        if (!d.settings.hard && d.boss != Boss.LUMINESCENT_ICEFIEND && (yk == null || yk.hidden(p))) return false
        sendMessage(p, if (yk != null) "You can't teleport here." else "You cannot teleport here.")
        return true
    }

    private fun teleport(p: Player, to: Location) = p.teleporter.send(to, TeleportType.NORMAL, -1)

    /** The group gatestone portal's Enter: as the spell, free. */
    fun portal(p: Player) {
        val d = Dungeon.of(p) ?: return
        groupStone(d)?.let { teleport(p, it) }
    }

    private val COINS get() = Smuggler.COINS

    class Spells : SpellListener("dungeoneering") {
        override fun defineListeners() {
            SpellBook.DUNGEONEERING.register(61, SurgeSpell(1, 81, 75.0, Sounds.WINDWAVE_CAST_AND_FIRE_222, 13580, 13581, 3170, listOf(3171), 3172, Item(Items.AIR_RUNE_556, 7), Item(Items.BLOOD_RUNE_565), Item(Items.DEATH_RUNE_560)))
            SpellBook.DUNGEONEERING.register(62, SurgeSpell(2, 85, 80.0, Sounds.WATERWAVE_CAST_AND_FIRE_213, 13582, 13583, 3173, listOf(3174), 3175, Item(Items.WATER_RUNE_555, 10), Item(Items.AIR_RUNE_556, 7), Item(Items.BLOOD_RUNE_565), Item(Items.DEATH_RUNE_560)))
            SpellBook.DUNGEONEERING.register(63, SurgeSpell(3, 90, 85.0, Sounds.EARTHWAVE_CAST_AND_FIRE_134, 13584, 13585, 3176, listOf(3177), 3178, Item(Items.EARTH_RUNE_557, 10), Item(Items.AIR_RUNE_556, 7), Item(Items.BLOOD_RUNE_565), Item(Items.DEATH_RUNE_560)))
            SpellBook.DUNGEONEERING.register(66, SurgeSpell(4, 95, 90.0, Sounds.FIREWAVE_CAST_AND_FIRE_162, 13586, 13587, 3179, listOf(3181, 3180), 3182, Item(Items.FIRE_RUNE_554, 10), Item(Items.AIR_RUNE_556, 7), Item(Items.BLOOD_RUNE_565), Item(Items.DEATH_RUNE_560)))

            // the book's home teleport is the home teleport's own channel to the start room: no cast delay around it (a
            // delay set after it cancelled its queued walk-out, so the button moved no one)
            onCast(HOME, NONE) { player, _ ->
                val d = Dungeon.of(player) ?: return@onCast
                if (held(player, d)) return@onCast
                homeTeleport(player, d.home)
            }
            onCast(CREATE, NONE) { player, _ -> create(player) }
            onCast(TELEPORT, NONE) { player, _ ->
                val d = Dungeon.of(player) ?: return@onCast
                val g = stone(player) ?: return@onCast sendMessage(player, "You don't have a gatestone to teleport to.")
                if (held(player, d)) return@onCast
                val fled = d.map.roomAt(player.location) == d.layout.boss
                if (!teleport(player, g.location)) return@onCast
                if (fled) DaemonheimTasks.complete(player, DaemonheimTasks.Task.TACTICAL_RETREAT) // from the boss room, alive or dead
                GroundItemManager.destroy(g) // it shatters
                player.removeAttribute(STONE)
            }
            onCast(GROUP, NONE) { player, _ ->
                val d = Dungeon.of(player) ?: return@onCast
                requires(player, 64, arrayOf(Item(Items.LAW_RUNE_563, 3)))
                if (held(player, d)) return@onCast
                val to = groupStone(d) ?: return@onCast
                if (teleport(player, to)) removeRunes(player)
            }
            onCast(LOW_ALCH, ITEM) { player, node ->
                val item = node?.asItem() ?: return@onCast
                requires(player, 21, arrayOf(Item(Items.FIRE_RUNE_554, 3), Item(Items.NATURE_RUNE_561)))
                alch(player, item, false)
            }
            onCast(HIGH_ALCH, ITEM) { player, node ->
                val item = node?.asItem() ?: return@onCast
                requires(player, 55, arrayOf(Item(Items.FIRE_RUNE_554, 5), Item(Items.NATURE_RUNE_561)))
                alch(player, item, true)
            }
        }

        private val cost = arrayOf(Item(Items.COSMIC_RUNE_564, 3))

        /** Create Gatestone: one in the pack is pointless; one on the floor goes, asked first unless Quick-cast. */
        private fun create(p: Player) {
            requires(p, 32, cost)
            if (inInventory(p, GATESTONE)) return sendMessage(p, "You already have a gatestone in your pack. Making another would be pointless.")
            if (freeSlots(p) < 1) return sendMessage(p, "You don't have enough inventory space.")
            if (stone(p) == null || p.getAttribute(QUICK, false)) return make(p)
            openDialogue(p, object : DialogueFile() {
                override fun handle(componentID: Int, buttonID: Int) {
                    when (stage) {
                        0 -> { options("Yes, destroy my other gatestone.", "No.", title = "Destroy your other gatestone?"); stage = 1 }
                        1 -> { end(); if (buttonID == 1) make(p) }
                    }
                }
            })
        }

        private fun make(p: Player) {
            if (SpellUtils.hasRunes(p, cost) != null) return sendMessage(p, "You don't have enough cosmic runes to cast this spell.")
            stone(p)?.let { GroundItemManager.destroy(it) }
            p.removeAttribute(STONE)
            removeRunes(p)
            visualizeSpell(p, Animation(9631), Graphics(1691))
            addItem(p, GATESTONE)
            addXP(p, 43.5)
            setDelay(p, false)
        }

        /** The surface's alchemy in the Smuggler's coins: what he would take, high alchemy twice what he pays. */
        private fun alch(p: Player, item: Item, high: Boolean) {
            if (item.id == COINS) return sendMessage(p, "You can't alchemize something that's already gold!")
            if (Smuggler.pays(item.id) < 0) return sendMessage(p, "You can't cast this spell on something like that.")
            val coins = maxOf(1, itemDefinition(item.id).value * (if (high) 6 else 4) / 10)
            if (item.amount > 1 && !p.inventory.hasSpaceFor(Item(COINS, coins))) return sendMessage(p, "Not enough space in your inventory!")
            if (!removeItem(p, Item(item.id, 1))) return
            addItem(p, COINS, coins)
            visualizeSpell(p, Animation(if (high) 9631 else 9623), Graphics(if (high) 1691 else 763))
            removeRunes(p)
            addXP(p, if (high) 65.0 else 31.0)
            showMagicTab(p)
            setDelay(p, 5)
        }
    }

    class Stones : InteractionListener {
        override fun defineListeners() {
            on(intArrayOf(GATESTONE, GROUP_GATESTONE), IntType.ITEM, "drop") { player, node -> drop(player, node.id); true }
            on(Dg.locs(53124), IntType.SCENERY, "enter") { player, _ -> portal(player); true }
        }
    }
}

/**
 * A surge (634's, Daemonheim's book): wind, water, earth and fire at 81, 85, 90 and 95, hitting up to 22 to 28; cast
 * with a staff it is a staff's cast ([staffSeq]). Fire's throws two bolts.
 */
class SurgeSpell(
    private val element: Int, level: Int, xp: Double, sound: Int, private val seq: Int, private val staffSeq: Int,
    cast: Int, shots: List<Int>, end: Int, vararg runes: Item,
) : CombatSpell(SpellType.SURGE, SpellBook.DUNGEONEERING, level, xp, sound, sound + 1, Animation(seq, Priority.HIGH), Graphics(cast), shot(shots[0]), Graphics(end, 96), *runes) {
    private val more = shots.drop(1).map { shot(it) }

    override fun getMaximumImpact(entity: Entity, victim: Entity, state: BattleState?): Int = type.getImpactAmount(entity, victim, element)

    override fun visualize(entity: Entity, target: Node) {
        super.visualize(entity, target)
        if (entity is Player) {
            val weapon = entity.equipment[3]
            entity.animate(Animation(if (weapon != null && WeaponInterface.getWeaponInterface(weapon) == WeaponInterfaces.STAFF) staffSeq else seq, Priority.HIGH))
        }
        if (target is Entity) for (p in more) p.transform(entity, target, entity is NPC, 58, 10).send()
    }

    override fun newInstance(arg: SpellType?): Plugin<SpellType> = this

    private companion object {
        fun shot(id: Int): Projectile = Projectile.create(null as Entity?, null, id, 40, 36, 52, 75, 15, 11)
    }
}
