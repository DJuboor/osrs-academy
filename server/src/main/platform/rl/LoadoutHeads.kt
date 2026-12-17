package platform.rl

import content.boss.zulrah.ZulrahItems
import content.interfaces.CombatTabInterface
import content.item.BarrowsEquipment
import core.game.container.impl.EquipmentContainer
import core.game.interaction.Clocks
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.combat.equipment.Weapon
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.combat.spell.MagicStaff
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.net.packet.`in`.Packet
import org.rs09.consts.Items
import platform.agent.Agent
import kotlin.math.max
import kotlin.math.min

/**
 * A cave's fighter in a loadout of its own (env_reset's kits: a loadout's text a player, Duel.loadout's): what the Fight
 * Cave's and the Inferno's spaces (Caves, InfernoRl) add for one. The loadout heads, after a space's own and shut in its own
 * kit: gear sets, single items, food, karambwan, potions by kind, every spell of either book, the weapon's attack styles,
 * Smite or Soul Split, Vengeance. The `loadout` entry, what it wears and carries; and the `build` entry (BuildView) read
 * against the monster it fights. research/rl/kernel's loadout.rs is its copy.
 */
object LoadoutHeads {
    val HEADS = linkedMapOf("gear" to 5, "item" to 13, "food" to 2, "karambwan" to 2, "potion" to 7, "cast" to 16, "stance" to 5, "smite" to 3, "venge" to 2)
    const val ENTRY = "loadout"
    val COLUMNS: List<String> = listOf("hitpoints_most", "prayer_most", "food", "karambwans", "brew_doses", "restore_doses", "super_attack_doses", "super_strength_doses",
        "ranging_doses", "prayer_doses", "ammunition", "casts", "melee", "ranged", "magic", "speed", "reach", "two_handed", "special_cost", "special_on", "special",
        "stance1", "stance2", "stance3", "stance4", "attack_wait", "eat_wait", "drink_wait", "cast_wait", "venged", "venge_wait", "smite_on", "boost_on", "prayers_on") +
        (1..4).flatMap { k -> listOf("present", "worn", "melee", "ranged", "magic", "speed", "special_cost", "defence").map { "set${k}_$it" } } +
        (1..12).flatMap { k -> listOf("present", "worn", "special_cost").map { "item${k}_$it" } } +
        listOf("attack_now", "defence_now", "strength_now", "ranged_now", "magic_now")
    const val DOC = "what the player wears and carries, a loadout's (env_reset's kits; the fight's own kit without one, its heads shut): its full " +
        "hitpoints and prayer / 99; its food and karambwans / 20; each potion's doses / 40; its ammunition / 1000; the casts its runes " +
        "pay for of its hardest spell / 100; the weapon in hand: its style one-hot (a staff magic), its speed / 8, its reach / 10 (0 " +
        "beside), two-handed, its special's cost / 100; the special bar on, its energy / 100; which of the weapon's attack styles is " +
        "on; the ticks until it may attack / 8, eat, drink and cast / 4; Vengeance on, the ticks until its next cast / 50; Smite (Soul " +
        "Split on the curses) on; every boost prayer of the style in hand on; its prayers on / 8. Then each gear set: there, worn, its " +
        "weapon's style one-hot, speed / 8, special's cost / 100, its pieces' defence bonuses summed / 500; and each item: there, " +
        "worn, its special's cost / 100. Last its Attack, Defence, Strength, Ranged and Magic as they stand, boosted or drained, / 99"
    const val HEADS_DOC = "The loadout heads, open on a loadout alone: gear k puts on set k, item k its item k (each piece it holds and does not wear); " +
        "food 1 eats its food, karambwan 1 a karambwan (with the food in one tick), potion k drinks 1 a Saradomin brew, 2 a super " +
        "restore, 3 a super attack, 4 a super strength, 5 a ranging potion, 6 a prayer potion; cast k casts at the monster the attack " +
        "head names in place of the attack: 1 ice barrage, 2 blood barrage, 3-8 ice and blood blitz, burst, rush, 9-12 the strike, " +
        "bolt, blast, wave of the strongest element that goes out, 13-15 bind, snare, entangle (a burst and a barrage hit up to eight " +
        "more beside it); stance k takes the weapon's k-th attack style (a switch goes back to the first); smite 1 Smite or Soul Split " +
        "on, 2 off; venge 1 casts Vengeance. Boost 1 puts on the boost prayers of the style the choice attacks in. An attack under way " +
        "or asked for goes on through these heads' clicks"

    private val BREW = listOf(Items.SARADOMIN_BREW4_6685, Items.SARADOMIN_BREW3_6687, Items.SARADOMIN_BREW2_6689, Items.SARADOMIN_BREW1_6691)
    /** The potion head's kinds, as duel_macro's: brew, super restore, super attack, super strength, ranging, prayer. */
    private val POTIONS = listOf(BREW,
        listOf(Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE3_3026, Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE1_3030),
        listOf(Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149),
        listOf(Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161),
        listOf(Items.RANGING_POTION4_2444, Items.RANGING_POTION3_169, Items.RANGING_POTION2_171, Items.RANGING_POTION1_173),
        listOf(Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143))
    private val ANCIENT = SpellBook.ANCIENT
    /** Cast option k's spells, the first that would go out cast: the barrages, then duel_macro's arms (DuelMacro.CASTS). */
    private val CASTS: List<Pair<SpellBook, List<Int>>> = listOf(ANCIENT to listOf(3), ANCIENT to listOf(7)) + DuelMacro.CASTS
    private const val VENGE_BUTTON = 14

    /** A fighter's loadout over its episode, and the monster its attack goes back to at the step's end. */
    class Kit(build: Duel.Build, /** the cave's own kit: worn from start to end */ val steady: Boolean = false) {
        val build = worn(build)
        /** its boost prayers by the style they boost: melee, ranged, magic */
        val boosts: List<List<PrayerType>>
        var again: NPC? = null
        init {
            val by = List(3) { ArrayList<PrayerType>() }
            for (p in build.boosts) by[style(p)].add(p)
            for (p in build.styleBoosts) by[style(p)].let { if (it.isEmpty()) it.add(p) }
            boosts = by.map { it.take(2) }
        }
        private fun style(p: PrayerType) = when {
            p.bonuses.any { it.skillId == Skills.RANGE } || p == PrayerType.LEECH_RANGED || p == PrayerType.SAP_RANGER -> 1
            p.bonuses.any { it.skillId == Skills.MAGIC } || p == PrayerType.LEECH_MAGIC || p == PrayerType.SAP_MAGE -> 2
            else -> 0
        }
        /** the first set whose weapon is of a style */
        fun set(style: Int) = build.sets.firstOrNull { s -> s.firstOrNull { Duel.slot(it) == 3 }?.let { kind(it) } == style }
        val casts = build.spellbook != "lunar" && build.runes.isNotEmpty()
    }

    /** [b] with its Barrows pieces as their first use leaves them ("100", as good as new): a piece that changed id in the fight
     *  would leave its set, which the gear head puts on by id. */
    private fun worn(b: Duel.Build): Duel.Build {
        fun id(i: Int) = BarrowsEquipment.getDefinition(i)?.takeIf { it.repairedId == i }?.degradationStates?.get(1) ?: i
        if ((b.sets.flatten() + b.items).none { id(it) != it }) return b
        return Duel.Build(b.name, b.stats, b.sets.map { it.map(::id) }, b.food, b.foods, b.combo, b.combos, b.potions, b.boosts, quests = b.quests, spellbook = b.spellbook,
            steps = b.steps, ammo = b.ammo, runes = b.runes, arenaRules = b.arenaRules, smite = b.smite, styleBoosts = b.styleBoosts, items = b.items.map(::id),
            attributes = b.attributes, ring = b.ring, curses = b.curses)
    }

    /** What [p] wears and carries as a cave's own kit reads in the loadout entry ([boost] its prayer; [steady]: it never changes
     *  gear): one set, no head open. */
    fun own(p: Player, boost: PrayerType, steady: Boolean = false): Kit = Kit(Duel.Build("own", emptyMap(), listOf((0..12).mapNotNull { p.equipment[it]?.id }), Items.SHARK_385, 0, Items.COOKED_KARAMBWAN_3144, 0,
        emptyList(), listOf(boost)), steady)

    /** The fixture that dresses a player in [b] (Fixtures.setup): its own, a full bar, Rigour read when it prays it, and a toxic
     *  blowpipe's darts loaded ([ready] fills its scales). */
    fun fixture(b: Duel.Build): Map<String, Any?> {
        val f = worn(b).fixture(core.game.world.map.Location.create(0, 0, 0))
        val attrs = HashMap((f["attributes"] as? Map<String, Any?>) ?: emptyMap())
        if (PrayerType.RIGOR in b.boosts) attrs["/save:prayer:rigor"] = true
        attrs["/save:academy:zulrah:blowpipe-darts"] = "11230:${ZulrahItems.MAX_DARTS}"
        return f - setOf("x", "y", "z") + mapOf("stats" to b.stats + mapOf("Agility" to 99), "attributes" to attrs)
    }
    /** [p] dressed, made ready: what the run before left gone (the eating, drinking, spell, Vengeance and attack clocks, the
     *  attack style, the curses' drains and boosts), a toxic weapon it wears or carries filled to last the run. */
    fun ready(p: Player) {
        for (c in listOf(Clocks.NEXT_EAT, Clocks.NEXT_DRINK, Clocks.NEXT_CONSUME)) p.clocks[c] = 0
        for (a in listOf("magic-delay", "entangleDelay", "vengeance", "vengeance_delay")) p.removeAttribute(a)
        p.properties.combatPulse.setNextAttack(0)
        content.skill.prayer.AncientCurses.state(p).clear()
        p.settings.toggleAttackStyleIndex(0)
        stances(p).firstOrNull()?.let { p.properties.attackStyle = it }
        for ((id, n) in listOf(ZulrahItems.BLOWPIPE to ZulrahItems.MAX_BLOWPIPE_SCALES, ZulrahItems.TRIDENT to 1_000_000)) for (c in listOf(p.equipment, p.inventory))
            c.getSlot(Item(id)).takeIf { it >= 0 }?.let { c.replace(Item(id, 1, n), it) }
    }

    /** The player walks to a monster stuck on its way in a stepped world too (MovementPulse.checkAllowMovement; env_reset's close_in). */
    const val CLOSE_IN = "rl:close_in"
    /** An episode's dials on [p]: [CLOSE_IN], its rune_saving, and a loadout's XP rate (env_reset's xp, none without: its levels are the run's). */
    fun begin(e: Episodes.Episode, p: Player) {
        if (e.params["close_in"] == true) p.setAttribute(CLOSE_IN, true) else p.removeAttribute(CLOSE_IN)
        Env.runes(p, e)
        p.skills.experienceMultiplier = if (e.kit == null) 1.0 else e.params["xp"] as? Double ?: 0.0
    }

    // ---- what it reads ----

    private fun weapon(p: Player) = p.equipment[EquipmentContainer.SLOT_WEAPON]?.id ?: 0
    private fun first(id: Int) = WeaponInterface.getWeaponInterface(if (id > 0) Item(id) else null).attackStyles.first()
    /** The style a weapon fights in: 0 melee, 1 ranged, 2 magic (a staff's spells). */
    fun kind(id: Int) = if (id == ZulrahItems.TRIDENT || Duel.itemStyle(id) == 2) 2 else if (id > 0 && Duel.slot(id) == 3 && first(id).bonusType == WeaponInterface.BONUS_RANGE) 1 else 0
    /** The attack styles of the combat tab of the weapon in hand, a spell's left out. */
    private fun stances(p: Player) = WeaponInterface.getWeaponInterface(weapon(p).let { if (it > 0) Item(it) else null }).attackStyles.filter { it.bonusType != WeaponInterface.BONUS_MAGIC }.take(4)
    private fun cost(id: Int) = Duel.macroCost(id) ?: -1
    private fun cstyle(p: Player) = when { p.properties.spell != null -> 2; p.properties.attackStyle.bonusType == WeaponInterface.BONUS_RANGE -> 1; else -> 0 }
    private fun worn(p: Player, id: Int) = p.equipment.containsItem(Item(id))
    private fun held(p: Player, id: Int) = p.inventory.contains(id, 1)
    private fun toWear(p: Player, set: List<Int>): Int = if (set.any { !worn(p, it) && !held(p, it) }) -1 else set.count { !worn(p, it) }
    private fun doses(p: Player, ids: List<Int>) = ids.withIndex().sumOf { (i, id) -> p.inventory.getAmount(id) * (4 - i) }
    private fun smite(k: Kit) = k.build.smitePrayer
    fun unlocked(p: Player, t: PrayerType) = p.skills.getStaticLevel(Skills.PRAYER) >= t.level && p.skills.getStaticLevel(Skills.DEFENCE) >= t.defenceReq &&
        (t != PrayerType.PIETY || content.quest.kingsransom.KnightWaves.done(p)) && (t != PrayerType.RIGOR || p.getAttribute("/save:prayer:rigor", false))
    /** [book]'s [id] goes out from [p] now: the book open, the level, the runes, a binding spell's wait, the spell clock. */
    private fun castable(p: Player, book: SpellBook, id: Int, clock: Boolean = true): Boolean {
        val spell = book.getSpell(id) as? CombatSpell ?: return false
        return p.spellBookManager.spellBook == book.interfaceId && p.skills.getLevel(Skills.MAGIC) >= spell.levelRequirement() &&
            content.skill.magic.SpellUtils.hasRunes(p, spell.castRunes) == null && (!clock ||
                (spell !is content.skill.magic.BindSpell || p.getAttribute("entangleDelay", 0) <= GameWorld.ticks) && p.getAttribute("magic-delay", 0) <= GameWorld.ticks)
    }
    fun castOf(p: Player, k: Kit, option: Int): Pair<SpellBook, Int>? = if (!k.casts) null else CASTS.getOrNull(option - 1)?.let { (book, ids) -> ids.firstOrNull { castable(p, book, it) }?.let { book to it } }
    private fun impact(p: Player, s: CombatSpell) = s.getMaximumImpact(p, p, core.game.node.entity.combat.BattleState(p, p))
    /** The hardest-hitting spell its levels, book and runes cast, the spell clock aside. */
    private fun best(p: Player, k: Kit): CombatSpell? = if (!k.casts) null else CASTS.take(12).flatMap { (book, ids) -> ids.filter { castable(p, book, it, false) }.map { book.getSpell(it) as CombatSpell } }
        .let { l -> l.maxOfOrNull { impact(p, it) }?.let { m -> l.last { impact(p, it) == m } } }
    private fun usingStaff(p: Player, rune: Int) = MagicStaff.values().any { it.runeId == rune && weapon(p) in it.staves }
    private fun casts(p: Player, s: CombatSpell) = s.castRunes.minOfOrNull { if (usingStaff(p, it.id)) 1_000_000 else p.inventory.getAmount(it.id) / max(1, it.amount) } ?: 0
    /** The blood barrages its runes pay for. */
    fun barrages(p: Player, k: Kit) = if (k.casts && k.build.spellbook == "ancient") casts(p, ANCIENT.getSpell(7) as CombatSpell) else 0
    /** The swing handlers' distance: 0 beside, else its reach past the halves of both sizes. */
    private fun reach(p: Player): Int {
        val w = weapon(p); val type = RangeWeapon.get(w)?.weaponType
        return when {
            cstyle(p) == 0 -> 0
            cstyle(p) == 2 || type == Weapon.WeaponType.DOUBLE_SHOT || type == Weapon.WeaponType.DEGRADING -> 10
            else -> 7 - (if (WeaponInterface.getWeaponInterface(Item(w)).interfaceId == 91) 2 else 0) + (if (p.properties.attackStyle.style == WeaponInterface.STYLE_LONG_RANGE) 2 else 0) +
                (if (w == core.game.node.entity.combat.equipment.BoltEffect.ZARYTE_CROSSBOW) 1 else 0)
        }
    }
    /** How far it attacks from now, for the terrain entry: a staff's the spells'. */
    fun range(p: Player, k: Kit) = if (k.casts && kind(weapon(p)) == 2) 10 else reach(p)
    /** The food and karambwans it carries. */
    fun foods(p: Player, k: Kit) = p.inventory.getAmount(k.build.food) + p.inventory.getAmount(Items.COOKED_KARAMBWAN_3144)
    fun eats(p: Player, k: Kit) = Duel.canEat(p) && held(p, k.build.food) || Duel.canCombo(p) && held(p, Items.COOKED_KARAMBWAN_3144)
    fun specials(p: Player) = weapon(p).let { w -> w > 0 && cost(w) >= 0 && p.settings.specialEnergy >= cost(w) && !p.settings.isSpecialToggled }
    /** The style a choice attacks in: a cast's magic, a set's or item's weapon's, else the weapon in hand's. */
    fun styleOf(p: Player, k: Kit, head: (String) -> Int): Int {
        if (head("cast") > 0) return 2
        val w = k.build.items.getOrNull(head("item") - 1)?.takeIf { Duel.slot(it) == 3 } ?: k.build.sets.getOrNull(head("gear") - 1)?.firstOrNull { Duel.slot(it) == 3 }
        return if (w != null && !worn(p, w)) kind(w) else if (kind(weapon(p)) == 2) 2 else min(cstyle(p), 1)
    }
    /** Whether a boost prayer of [style] is one its levels reach, and whether every one of those is on. */
    fun boost(p: Player, k: Kit, style: Int): Pair<Boolean, Boolean> = k.boosts[style].filter { unlocked(p, it) }.let { l -> l.isNotEmpty() to (l.isNotEmpty() && l.all { p.prayer.get(it) }) }
    fun boosting(p: Player, k: Kit) = boost(p, k, styleOf(p, k) { 0 }).second

    // ---- the heads ----

    /** The loadout heads' masks; all but each 0 shut for a cave's own kit ([k] null) and the dead. */
    fun masks(p: Player, k: Kit?, dead: Boolean, target: Boolean): Map<String, List<Int>> {
        if (k == null || dead) return HEADS.mapValues { (_, n) -> listOf(1) + List(n - 1) { 0 } }
        fun i(v: Boolean) = if (v) 1 else 0
        val stances = stances(p)
        return linkedMapOf("gear" to listOf(1) + (0..3).map { s -> i(k.build.sets.getOrNull(s)?.let { toWear(p, it) > 0 } == true) },
            "item" to listOf(1) + (0..11).map { s -> i(k.build.items.getOrNull(s)?.let { !worn(p, it) && held(p, it) } == true) },
            "food" to listOf(1, i(Duel.canEat(p) && held(p, k.build.food))), "karambwan" to listOf(1, i(Duel.canCombo(p) && held(p, Items.COOKED_KARAMBWAN_3144))),
            "potion" to listOf(1) + POTIONS.map { i(Duel.canDrink(p) && doses(p, it) > 0) },
            "cast" to listOf(1) + (1..15).map { i(target && castOf(p, k, it) != null) },
            "stance" to listOf(1) + (0..3).map { s -> i(stances.getOrNull(s)?.let { it.style != p.properties.attackStyle.style || it.bonusType != p.properties.attackStyle.bonusType } == true) },
            "smite" to listOf(1, i(k.build.smite && p.skills.prayerPoints > 0 && unlocked(p, smite(k))), i(p.prayer.get(smite(k)))),
            "venge" to listOf(1, i(DuelMacro.vengeReady(p))))
    }

    /** The item clicks of a choice, then its stance, before the prayers; whether a click of them takes an attack off. */
    fun outfit(a: Agent, p: Player, k: Kit, head: (String) -> Int, did: MutableList<String>): Boolean {
        var clicked = false
        fun click(ids: List<Int>, vararg option: String) { if (Duel.click(a, p, ids, *option)) clicked = true }
        k.build.sets.getOrNull(head("gear") - 1)?.let { set -> for (id in set) if (!worn(p, id)) click(listOf(id), "Wield", "Wear"); did.add("gear ${head("gear")}") }
        k.build.items.getOrNull(head("item") - 1)?.let { id -> if (!worn(p, id)) click(listOf(id), "Wield", "Wear"); did.add("item ${head("item")}") }
        if (head("food") == 1) click(listOf(k.build.food), "Eat")
        POTIONS.getOrNull(head("potion") - 1)?.let { click(it, "Drink"); did.add("potion ${head("potion")}") }
        if (head("karambwan") == 1) click(listOf(Items.COOKED_KARAMBWAN_3144), "Eat")
        stances(p).getOrNull(head("stance") - 1)?.let { p.properties.attackStyle = WeaponInterface.AttackStyle(it.style, it.bonusType); did.add("stance ${head("stance")}") }
        return clicked
    }

    /** The boost head's click: the prayers of the style the choice attacks in on (1), or every boost off (2). */
    fun pray(p: Player, k: Kit, style: Int, on: Boolean) {
        for (t in k.boosts[style]) if (p.prayer.get(t) != on && (!on || p.skills.prayerPoints > 0 && unlocked(p, t))) p.prayer.toggle(t)
    }

    /** The choice past the prayers: Smite, the special bar (an instant special goes out with it), Vengeance. */
    fun extras(a: Agent, p: Player, k: Kit, head: (String) -> Int, did: MutableList<String>) {
        when (head("smite")) {
            1 -> if (k.build.smite && p.skills.prayerPoints > 0 && !p.prayer.get(smite(k))) { p.prayer.toggle(smite(k)); did.add("smite") }
            2 -> if (p.prayer.get(smite(k))) { p.prayer.toggle(smite(k)); did.add("smite off") }
        }
        if (head("special") == 1 && specials(p)) { p.settings.setSpecialToggled(true); CombatTabInterface.instantSpec(p); did.add("special") }
        if (head("venge") == 1) { a.send(Packet.IfAction(p, 155, 0, SpellBook.LUNAR.interfaceId, VENGE_BUTTON, -1)); did.add("venge") }
    }

    /** The cast head's (or the Fight Cave's own blood barrage's) click on [n]; whether the choice was a cast. */
    fun cast(a: Agent, p: Player, k: Kit, option: Int, n: NPC?, did: MutableList<String>): Boolean {
        if (option < 1 || n == null) return false
        castOf(p, k, min(option, 15))?.let { (book, id) -> a.send(Packet.ComponentNpcAction(p, book.interfaceId, id, n.index)); did.add("cast $option") }
        return true
    }

    /** The step's end: an attack a loadout head's click took off starts again. */
    fun settle(p: Player, k: Kit, dead: Boolean) {
        val n = k.again ?: return
        k.again = null
        if (!dead && n.isActive && !core.game.node.entity.combat.DeathTask.isDead(n) && n.skills.lifepoints > 0 && !p.properties.combatPulse.let { it.isAttacking && it.getVictim() === n }) p.attack(n)
    }

    // ---- the entries ----

    /** The `loadout` entry of [p] in [k] (its own kit: the cave's, as a loadout). */
    fun view(p: Player, k: Kit): List<Double> {
        val w = weapon(p); val b = k.build; val t = GameWorld.ticks
        fun i(v: Boolean) = if (v) 1.0 else 0.0
        fun wait(at: Int, n: Int) = max(0, at - t) / n.toDouble()
        val style = if (kind(w) == 2) 2 else cstyle(p)
        val at = stances(p).indexOfFirst { it.style == p.properties.attackStyle.style && it.bonusType == p.properties.attackStyle.bonusType }
        val clocks = p.clocks
        fun clock(c: Int) = max(clocks[c], clocks[Clocks.NEXT_CONSUME]) + 1
        return listOf(p.skills.maximumLifepoints / 99.0, p.skills.getStaticLevel(Skills.PRAYER) / 99.0, p.inventory.getAmount(b.food) / 20.0, p.inventory.getAmount(Items.COOKED_KARAMBWAN_3144) / 20.0) +
            POTIONS.map { doses(p, it) / 40.0 } + listOf((p.equipment[if (RangeWeapon.get(w)?.ammunitionSlot == 3) 3 else 13]?.amount ?: 0) / 1000.0,
                (best(p, k)?.let { min(casts(p, it), 1000) } ?: 0) / 100.0) + (0..2).map { i(it == style) } +
            listOf(p.properties.attackSpeed / 8.0, reach(p) / 10.0, i(w > 0 && Duel.def(w).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false)), max(0, cost(w)) / 100.0,
                i(p.settings.isSpecialToggled), p.settings.specialEnergy / 100.0) + (0..3).map { i(it == at) } +
            listOf(wait(p.properties.combatPulse.getNextAttack(), 8), wait(clock(Clocks.NEXT_EAT), 4), wait(clock(Clocks.NEXT_DRINK), 4),
                wait(p.getAttribute("magic-delay", 0), 4), i(p.getAttribute("vengeance", false)), wait(p.getAttribute("vengeance_delay", -1), 50), i(p.prayer.get(smite(k))), i(boosting(p, k)), p.prayer.active.size / 8.0) +
            (0..3).flatMap { s -> b.sets.getOrNull(s)?.let { set -> val sw = set.firstOrNull { Duel.slot(it) == 3 } ?: 0
                listOf(1.0, i(k.steady || toWear(p, set) == 0)) + (0..2).map { i(sw > 0 && kind(sw) == it) } + listOf(if (sw > 0) speed(sw) / 8.0 else 0.0, max(0, cost(sw)) / 100.0, set.sumOf { id -> Duel.bonuses(id).let { bo -> (5..9).sumOf { bo[it] } } } / 500.0) } ?: List(8) { 0.0 } } +
            (0..11).flatMap { s -> b.items.getOrNull(s)?.let { id -> listOf(1.0, i(worn(p, id)), max(0, cost(id)) / 100.0) } ?: List(3) { 0.0 } } +
            listOf(Skills.ATTACK, Skills.DEFENCE, Skills.STRENGTH, Skills.RANGE, Skills.MAGIC).map { p.skills.getLevel(it) / 99.0 }
    }
    private fun speed(id: Int) = Duel.def(id).getConfiguration(core.game.system.config.ItemConfigParser.ATTACK_SPEED, 4)

    /** The `build` entry of [p] in [k] against [foe] (none: no style is read). */
    fun build(p: Player, k: Kit, foe: NPC?): List<Double> {
        val spell = best(p, k)
        val styles = (0..2).map { style ->
            val g = foe?.let { gear(p, k, style, spell != null) } ?: return@map 0.0 to 0
            fun mult(skill: Int) = k.boosts[style].filter { unlocked(p, it) }.sumOf { t -> t.bonuses.filter { it.skillId == skill }.sumOf { it.bonus } }
            fun now(skill: Int) = p.skills.getLevel(skill)
            val skill = listOf(Skills.ATTACK, Skills.RANGE, Skills.MAGIC)[style]
            val type = when (style) { 0 -> (0..2).maxByOrNull { g[it] }!!; 1 -> 4; else -> 3 }
            val defence = (foe.skills.getLevel(if (style == 2) Skills.MAGIC else Skills.DEFENCE) + 9) * (foe.properties.bonuses[type + 5] + 64)
            val most = when (style) { 0 -> DuelMacro.maxHit(now(Skills.STRENGTH), mult(Skills.STRENGTH), g[11]).toInt(); 1 -> DuelMacro.maxHit(now(Skills.RANGE), mult(Skills.RANGE), g[14]).toInt(); else -> impact(p, spell!!) }
            DuelMacro.chance(DuelMacro.attackRoll(now(skill), mult(skill), g[type]), defence.toDouble()) to most
        }
        val freeze = k.casts && listOf(1, 3, 5, 7).any { castOf(p, k, it) != null }
        return BuildView.of(p, styles, freeze, false)
    }

    /** The bonuses [p] attacks with in [style]: its set of that style put on over what it wears, else what it wears when the
     *  weapon in hand is of it; null where it has neither. */
    private fun gear(p: Player, k: Kit, style: Int, casts: Boolean): IntArray? {
        if (style == 2 && !casts) return null
        val on = IntArray(14) { p.equipment[it]?.id ?: 0 }
        val set = k.set(style)
        if (set != null) for (id in set) {
            val s = Duel.slot(id); on[s] = id
            fun two(w: Int) = w > 0 && Duel.def(w).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false)
            if (s == 3 && two(id)) on[5] = 0 else if (s == 5 && two(on[3])) on[3] = 0
        } else if (style < 2 && kind(on[3]) != style) return null
        val g = IntArray(15)
        for (id in on) if (id > 0) Duel.bonuses(id).forEachIndexed { i, v -> if (i < 15) g[i] += v }
        if (style == 1 && (on[3] == ZulrahItems.BLOWPIPE || RangeWeapon.get(on[3])?.ammunitionSlot == 3) && on[13] > 0) g[14] -= Duel.bonuses(on[13])[14]
        if (on[3] == ZulrahItems.BLOWPIPE) g[14] += ZulrahItems.loadedDart(p)?.let { Duel.bonuses(it.first)[14] } ?: 0
        return g
    }
}
