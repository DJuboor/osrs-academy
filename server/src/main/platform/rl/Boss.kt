package platform.rl

import content.item.tier90.Tier90
import content.skill.summoning.BurdenBeast
import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import content.skill.summoning.SummoningPouch
import core.api.isPoisoned
import core.game.interaction.Clocks
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.config.NPCSpawner
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.repository.Repository
import core.net.packet.`in`.Packet
import org.rs09.consts.Items
import platform.agent.Agent
import platform.agent.Agents
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.log10
import kotlin.math.ln
import kotlin.math.sign

/**
 * The God Wars Dungeon's generals as PvM tasks. boss_graardor: one player kitted for a 2009
 * Bandos trip stands in General Graardor's chamber (the gwd-bandos play area) with the boss and his three sergeants at full
 * health, run by their own AI (GodwarsBossNPC, GWDGraardorSwingHandler, GodWarsMinionNPC: melee or a ranged slam on
 * everyone in the chamber; the sergeants melee, mage and range, aggressive in the multi-combat dungeon). The other three
 * likewise: Commander Zilyana (gwd-saradomin), Kree'arra (gwd-armadyl) and K'ril Tsutsaroth (gwd-zamorak),
 * each in its own chamber with its three bodyguards and their own AI ([General]), each with a 2009 kit that can kill it
 * ([Kit]), and boss_gwd, whose every episode draws one of the four, so one net plays them all; boss_pvm draws from eight
 * (the generals, the Kalphite Queen, the Dagannoth Kings together, the Giant Mole, the Chaos Elemental). boss_kbd
 * is the King Black Dragon alone in boss_pvm's space, its `general` one-hot all zeros (research/rl/kernel ports it
 * there). The episode ends when the boss dies (success), the player dies, or the budget runs out.
 *
 * Two spaces ([Layout]), both DuelMacro's kind (whole decisions, masks, a dependency): `boss` (boss_graardor's, as it was
 * first built: its columns name Graardor's sergeants and the Bandos kit) and `boss_gwd` (the four generals' tasks:
 * the same heads with a potion head for every kit's potions, a `general` entry naming the boss and its styles, columns
 * named by role). attack (none, the kit's main set, its special weapon's special) then target (none, the boss, each
 * bodyguard), the overhead, the kit's boost prayer, a potion, food, a move to a tactical tile. The observation is
 * engineered (each NPC's health, place, attack timer, last swing and its style, whom it fights; the hits on their way to
 * the player; supplies), names every column, and leaves the exact hitpoints to the privileged block.
 *
 * In a play-area world holding a general's chamber each agent fights in its own copy of it (PlayArea.copy, [anchor]): the
 * boss reads its chamber from where it stands (GodwarsBossNPC moves its borders and its bodyguards' spawns with it; the
 * ranged slam, Kree'arra's attacks and knock-back, Zilyana's magic read the boss's own), and the copy keeps the dungeon's
 * multi-combat. Elsewhere (a full world) the chamber is the real one, one fight a world. Between episodes a fight's
 * chamber is put back in place ([resetChamber]: its NPCs removed, the minions the boss's init made with them, its spawns
 * made again, its drops cleared), with no logout. A death in a chamber starts no death sequence ([Chamber]): no drop, no
 * grave, no trip to Lumbridge; the player stays at 0 hitpoints until the reset.
 */
object Boss {
    const val SPACE = "boss"
    const val TASK = "boss_graardor"
    const val PLAY_AREA = "gwd-bandos"
    /** The God Wars space: boss_gwd and the single-general tasks in it. */
    const val GWD_SPACE = "boss_gwd"
    const val GWD_TASK = "boss_gwd"
    /** The PvM generalist's space and draw: the four generals and the Kalphite Queen (boss_pvm). */
    const val PVM_SPACE = "boss_pvm"
    const val PVM_TASK = "boss_pvm"
    /** boss_pvm as boss-pvm-1 trained on it: the generals and the Kalphite Queen (PVM1_LAYOUT), so its checkpoints play. */
    const val PVM1_SPACE = "boss_pvm1"
    const val PVM1_TASK = "boss_pvm1"

    /** The chamber as GodwarsBossNPC and GWDGraardorSwingHandler read it in the game (absolute tiles, plane 2); a copy's
     *  is moved by the copy's offset ([Fight.chamber]). */
    val CHAMBER = ZoneBorders(2864, 5351, 2876, 5369, 2)
    /** Where the player starts: inside the door on the chamber's west side, as a party comes in. */
    val START: Location = Location.create(2866, 5357, 2)
    const val BOSS = 6260
    /** The sergeants in the NPC table's order: Strongstack (melee), Steelwill (magic), Grimspike (ranged). */
    val MINIONS = listOf(6261, 6263, 6265)
    const val BUDGET = 1000

    // ---- the kits ----

    /** The potion kinds every kit's potions are of, each its ids from 4 doses to 1; boss_graardor's space knows the first six. */
    private val POTION_IDS = listOf(
        listOf(Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149),
        listOf(Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161),
        listOf(Items.SUPER_DEFENCE4_2442, Items.SUPER_DEFENCE3_163, Items.SUPER_DEFENCE2_165, Items.SUPER_DEFENCE1_167),
        listOf(Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143),
        listOf(Items.SARADOMIN_BREW4_6685, Items.SARADOMIN_BREW3_6687, Items.SARADOMIN_BREW2_6689, Items.SARADOMIN_BREW1_6691),
        listOf(Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE3_3026, Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE1_3030),
        listOf(Items.RANGING_POTION4_2444, Items.RANGING_POTION3_169, Items.RANGING_POTION2_171, Items.RANGING_POTION1_173),
        listOf(Items.SUPER_ANTIPOISON4_2448, Items.SUPER_ANTIPOISON3_181, Items.SUPER_ANTIPOISON2_183, Items.SUPER_ANTIPOISON1_185))
    private val POTION_NAMES = listOf("super_attack", "super_strength", "super_defence", "prayer", "brew", "restore", "ranging", "antipoison")
    private const val FOOD = Items.SHARK_385
    private const val COMBO = Items.COOKED_KARAMBWAN_3144
    private val STATS = mapOf("Attack" to 99, "Strength" to 99, "Defence" to 99, "Hitpoints" to 99, "Prayer" to 99, "Ranged" to 99, "Magic" to 99)

    /**
     * A 2009 kit: [main] the items of the main attack's set (the first its weapon), [special] the special's (the first its
     * weapon, two-handed: the shield goes to the pack), what the special costs, the boost prayer, [potions] the 4-dose
     * potions of each kind ([POTION_NAMES]' order), food and karambwans, what is worn from the start (the main set
     * among it), and [ammo] worn with a count. [eats] the food the food head eats, best first, and [drinks] each potion
     * kind's variants (each from 4 doses to 1, the strongest first): a trained kit's are its own sharks (and the floor's
     * manta rays) and potions; a seat's ([own]) whatever the player carries of each. [stats]: the character's levels
     * (the 99s, or a tier's of [KITS]); its prayer points start at its Prayer. [spell]: the Ancient spell its staff autocasts
     * (its id in the book: Blood Barrage 7), -1 none (the barrage kit at the Kings).
     */
    class Kit(val key: String, val ranged: Boolean, val main: List<Int>, val special: List<Int>, val specCost: Int, val boost: PrayerType,
              val potions: List<Int>, val foods: Int, val combos: Int, val worn: List<Int>, val ammo: Pair<Int, Int>? = null,
              val packed: List<Pair<Int, Int>> = emptyList(), val text: String,
              val eats: List<Int> = listOf(FOOD, MANTA), val drinks: List<List<List<Int>>> = POTION_IDS.map { listOf(it) }, val stats: Map<String, Int> = STATS,
              val second: List<Pair<Int, Int>> = emptyList(), val switch: Boolean = false, val spell: Int = -1, laid: Map<String, Any?>? = null) {
        /** [second] is a second set (its weapon first, with counts: the Queen's phase-2 crossbow and bolts), packed
         *  and its `set` head open only in the kit a run that asks for the switch fights in ([switched]: [switch] true). */
        val secondIds: List<Int> get() = second.map { it.first }
        /** This kit as a switch run carries it: the second set packed after the rest of [packed], a shark less for each of
         *  its items (the pack's free slots as they were); itself when it has no second set. */
        fun switched() = if (second.isEmpty() || switch) this else
            Kit(key, ranged, main, special, specCost, boost, potions, foods - second.size, combos, worn, ammo, packed + second, text, eats, drinks, stats, second, true, spell)
        /** The kit as a task's fixture: worn, then the pack (the special's items, the potions, the food; a slot left free
         *  for the shield the two-handed special weapon takes off), or as a loadout lays it ([brought]). */
        val fixture: Map<String, Any?> = laid ?: (mapOf(
            "stats" to stats,
            "worn" to worn.map { mapOf("id" to it) } + listOfNotNull(ammo?.let { (id, n) -> mapOf("id" to id, "count" to n) }),
            "inventory" to listOf(mapOf("id" to special[0])) + packed.map { (id, n) -> mapOf("id" to id, "count" to n) } +
                potions.withIndex().filter { it.value > 0 }.map { (k, n) -> mapOf("id" to POTION_IDS[k][0], "count" to n) } +
                listOf(mapOf("id" to FOOD, "count" to foods), mapOf("id" to COMBO, "count" to combos)),
            "bank" to emptyList<Any>(), "specialEnergy" to 100, "prayerPoints" to stats.getValue("Prayer"),
            "attributes" to mapOf(content.quest.kingsransom.KnightWaves.ATTR_DONE to true)) + // Piety asks for the Knight Waves
            (if (DDS in special) mapOf("quests" to mapOf("Lost City" to 100)) else emptyMap()) + // the dragon dagger asks for Lost City
            (if (spell >= 0) mapOf("spellbook" to "ancient", "autocast" to spell) else emptyMap())) // the staff autocasts the kit's spell
        val doses: Int get() = potions.sum() * 4
        /** This kit with [id] (its weapon alone) as its special, at its handler's cost (the specials check). */
        fun withSpecial(id: Int) = Kit(key, ranged, main, listOf(id), SPECIAL_COST.getValue(id), boost, potions, foods, combos, worn, ammo, packed, text, eats, drinks, stats, second, switch, spell)
    }

    private val MELEE_WORN = listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850, Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
        Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737)
    private const val MELEE_TEXT = "A 2009 main at 99 Attack, Strength, Defence, Hitpoints and Prayer (99 Ranged and Magic, unused) on a Bandos trip: " +
        "abyssal whip and rune defender (the best defender of 2009), helm of neitiznot, amulet of fury, fire cape, Bandos chestplate and tassets, " +
        "Barrows gloves, dragon boots, berserker ring; a Bandos godsword for its special (Warstrike: 100% energy, drains the boss's Defence by " +
        "the damage); one super attack, strength and defence, five prayer potions, three Saradomin brews, two super restores, ten sharks, " +
        "three karambwans; one slot free for the defender the godsword takes off. Piety is open (the Knight Waves done)."

    /** boss_graardor's kit, as it was first built. */
    val BANDOS = Kit("bandos", false, listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850), listOf(Items.BANDOS_GODSWORD_11696), 100, PrayerType.PIETY,
        listOf(1, 1, 1, 5, 3, 2, 0, 0), 10, 3, MELEE_WORN, text = MELEE_TEXT)
    /** Zilyana's: the melee kit (her melee is most of her swings and protect from melee stops it; her magic comes through). */
    val SARADOMIN = Kit("saradomin", false, BANDOS.main, BANDOS.special, 100, PrayerType.PIETY, BANDOS.potions, 10, 3, MELEE_WORN,
        text = "$MELEE_TEXT Against Commander Zilyana, whose melee is most of her swings: protect from melee stops it, her magic comes through.")
    /** K'ril's: the melee kit with a super antipoison in a shark's place (his melee poisons). */
    val ZAMORAK = Kit("zamorak", false, BANDOS.main, BANDOS.special, 100, PrayerType.PIETY, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3, MELEE_WORN,
        text = MELEE_TEXT.replace("ten sharks", "a super antipoison, nine sharks") + " Against K'ril Tsutsaroth, whose melee poisons and whose special slams through protect from melee, draining prayer.")
    /** Kree'arra's: ranged (he flies out of melee's reach), the rune crossbow with diamond bolts (e), the dark bow's special. */
    val ARMADYL = Kit("armadyl", true, listOf(Items.RUNE_CROSSBOW_9185, Items.DIAMOND_BOLTS_E_9243, Items.DRAGONFIRE_SHIELD_11283),
        listOf(Items.DARK_BOW_11235, Items.DRAGON_ARROW_11212), 55, PrayerType.EAGLE_EYE, listOf(0, 0, 1, 5, 3, 2, 1, 0), 10, 3,
        listOf(Items.RUNE_CROSSBOW_9185, Items.DRAGONFIRE_SHIELD_11283, Items.ARMADYL_HELMET_11718, Items.AMULET_OF_FURY_6585, Items.AVAS_ACCUMULATOR_10499,
            Items.ARMADYL_CHESTPLATE_11720, Items.ARMADYL_PLATESKIRT_11722, Items.GLOVES_7462, Items.RANGER_BOOTS_2577, Items.ARCHERS_RING_6733),
        ammo = Items.DIAMOND_BOLTS_E_9243 to 300, packed = listOf(Items.DRAGON_ARROW_11212 to 60),
        text = "A 2009 main at 99 Ranged, Defence, Hitpoints and Prayer (99 Attack, Strength and Magic, unused) on an Armadyl trip: rune crossbow with " +
            "300 diamond bolts (e) and a dragonfire shield, Armadyl helmet, chestplate and plateskirt, amulet of fury, Ava's accumulator, Barrows gloves, " +
            "ranger boots, archers' ring; a dark bow and 60 dragon arrows for its special (Descent of Darkness: 55% energy, two arrows of at least 8 " +
            "each; the bow is two-handed and takes the arrows: the shield comes off, the bolts swap with the arrows); one ranging potion and one super " +
            "defence, five prayer potions, three Saradomin brews, two super restores, ten sharks, three karambwans; one slot free for the shield. " +
            "Eagle Eye is the boost. Against Kree'arra, who flies out of melee's reach.")
    /** The Kalphite Queen's: Verac's (the flail's hits go through her second form's protection from melee), worn at 100
     *  (a fresh piece turns into it on the first hit, and the kit's sets are named by item), with the rune defender (the
     *  flail is one-handed, as in the game: item_configs, be47cbe7), the melee kit's rest. */
    val KALPHITE = Kit("kalphite", false, listOf(Items.VERACS_FLAIL_100_4982, Items.RUNE_DEFENDER_8850), BANDOS.special, 100, PrayerType.PIETY, BANDOS.potions, 10, 3,
        listOf(Items.VERACS_FLAIL_100_4982, Items.RUNE_DEFENDER_8850, Items.VERACS_HELM_100_4976, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
            Items.VERACS_TOP_100_4988, Items.VERACS_SKIRT_100_4994, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
        text = "A 2009 main at 99 Attack, Strength, Defence, Hitpoints and Prayer (99 Ranged and Magic, unused) on a Kalphite Queen trip: Verac's " +
            "helm, brassard, plateskirt and flail (the set's effect: a hit now and then goes through protection prayers, as the Queen's second form " +
            "protects from melee) with a rune defender, amulet of fury, fire cape, Barrows gloves, dragon boots, berserker ring; " +
            "a Bandos godsword for its special (Warstrike: 100% energy, drains the Queen's Defence by the damage); one super attack, strength and " +
            "defence, five prayer potions, three Saradomin brews, two super restores, ten sharks, three karambwans; one slot free for the defender " +
            "the godsword takes off. Piety is open. Against the Kalphite Queen: her first form protects from missiles and magic, her second (she rises " +
            "again at full health when the first dies) from melee.")
    /** The Dagannoth Kings': the melee kit. In this world a player's every style hurts every king (DagannothKingNPC:
     *  the academy's rule), so a whip reaches all three; what is left of the trio is whom to kill first and which overhead to keep. */
    val DAGANNOTH = Kit("dagannoth", false, BANDOS.main, BANDOS.special, 100, PrayerType.PIETY, BANDOS.potions, 10, 3, MELEE_WORN,
        text = "$MELEE_TEXT Against the Dagannoth Kings, all three at once: Prime's magic (up to 61), Supreme's ranged (30) and Rex's melee (28); " +
            "in this world every style hurts every king.")
    /** The Giant Mole's: the melee kit (her melee is all she does; she digs away when hurt). */
    val MOLE_KIT = Kit("mole", false, BANDOS.main, BANDOS.special, 100, PrayerType.PIETY, BANDOS.potions, 10, 3, MELEE_WORN,
        text = "$MELEE_TEXT Against the Giant Mole, who fights in melee and, hurt below 100 hitpoints, now and then digs into the ground " +
            "and comes up elsewhere in her lair.")
    /** The King Black Dragon's: the 2009 wiki's "Suggestions for Fighting" as BossStage.KBD stages it, a whip
     *  and the anti-dragon shield, protect from melee, a super set, prayer potions and an antipoison; its antifire potions
     *  are left out (no head drinks them: the shield takes most of the fire). */
    val KBD_KIT = Kit("kbd", false, listOf(Items.ABYSSAL_WHIP_4151, Items.ANTI_DRAGON_SHIELD_1540), BANDOS.special, 100, PrayerType.PIETY,
        listOf(1, 1, 1, 4, 0, 0, 0, 1), 14, 3, MELEE_WORN.map { if (it == Items.RUNE_DEFENDER_8850) Items.ANTI_DRAGON_SHIELD_1540 else it },
        text = MELEE_TEXT.replace("rune defender (the best defender of 2009)", "the anti-dragon shield").replace("five prayer potions, three Saradomin brews, two super restores, ten sharks",
            "four prayer potions, a super antipoison, fourteen sharks") + " Against the King Black Dragon, whose melee is his close attack and whose " +
            "four breaths (fire, poison, shock, ice) come at any range; the shield takes most of the fire, the others reach through it.")
    /** The Corporeal Beast's: BossStage's melee kit, a Zamorakian spear (its stab lands whole), the godsword's
     *  special for his Defence. */
    val CORP_KIT = Kit("corp", false, listOf(Items.ZAMORAKIAN_SPEAR_11716), BANDOS.special, 100, PrayerType.PIETY, listOf(1, 1, 1, 6, 4, 2, 0, 0), 9, 3,
        listOf(Items.ZAMORAKIAN_SPEAR_11716, Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570, Items.BANDOS_CHESTPLATE_11724,
            Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
        text = "A 2009 main at 99 Attack, Strength, Defence, Hitpoints and Prayer on a Corporeal Beast trip: a Zamorakian spear (its stab lands " +
            "whole on him), helm of neitiznot, amulet of fury, fire cape, Bandos chestplate and tassets, Barrows gloves, dragon boots, berserker " +
            "ring; a Bandos godsword for its special; one super attack, strength and defence, six prayer potions, four Saradomin brews, two super " +
            "restores, nine sharks, three karambwans. Piety is open. Against the Corporeal Beast: his melee, his magic and draining magic, the " +
            "splash on a tile, the stomp under him, and the dark energy core that leeches to heal him.")
    /** The Chaos Elemental's: the melee kit (its three primary styles come in turn; its specials teleport the player and take
     *  off a worn item). */
    val CHAOS_KIT = Kit("chaos", false, BANDOS.main, BANDOS.special, 100, PrayerType.PIETY, BANDOS.potions, 10, 3, MELEE_WORN,
        text = "$MELEE_TEXT Against the Chaos Elemental, whose blasts come as melee, ranged or magic, and whose two magic specials teleport " +
            "the player a few tiles and take a worn item off into the pack (the attack puts the weapon and defender back; nothing else does).")

    // ---- each boss's kits at three tiers (env_reset's boss_kit) ----

    private const val GLORY = 1712 // amulet of glory(4)
    private const val TORSO = 10551 // fighter torso
    private const val RUNE_GLOVES = 7460 // Recipe for Disaster's rune gloves
    private const val CLIMBING = 3105 // climbing boots
    private const val KITE = 1201 // rune kiteshield
    // the specials (at bosses the DDS is much less common than dragon claws or a godsword)
    private const val DDS = 1215 // dragon dagger (unpoisoned: the kernel's lairs do not poison an NPC)
    private const val CLAWS = 14484 // dragon claws
    private const val SGS = 11698 // Saradomin godsword
    private const val AHRIM_STAFF = 4862 // Ahrim's staff 100 (the barrage kit)
    private const val ZGS = 11700 // Zamorak godsword
    private const val AGS = 11694 // Armadyl godsword
    /** What each special weapon's handler drains of the bar (its SPECIAL_ENERGY). */
    val SPECIAL_COST = mapOf(Items.BANDOS_GODSWORD_11696 to 100, SGS to 50, ZGS to 60, AGS to 50, CLAWS to 50, DDS to 25, Items.DARK_BOW_11235 to 55,
        Items.DRAGON_LONGSWORD_1305 to 25, Items.DRAGON_MACE_1434 to 25)
    /** A test's special weapon in place of every kit's (KernelBossSpecialsGoldenTest: the specials no kit carries); null none. */
    @JvmStatic var forcedSpecial: Int? = null
    /** A test's boss whose boss_kit tier every boss is fought in (KernelBossSpecialsGoldenTest: a ranged kit at the
     *  Kings, which no tier of theirs is); null each boss's own. */
    @JvmStatic var forcedKitOf: String? = null
    /** The barrage measure: every boss fight's player spell casts by how many they hit (index: targets, 1-9), since the
     *  last clear (KernelBarrageGoldenTest reads and clears it a run). */
    @JvmField val CASTS = LongArray(10)
    private val NAMES = mapOf(10828 to "helm of neitiznot", 6568 to "obsidian cape", GLORY to "amulet of glory", 4151 to "abyssal whip", TORSO to "fighter torso",
        8850 to "rune defender", 1079 to "rune platelegs", RUNE_GLOVES to "rune gloves", CLIMBING to "climbing boots", 6570 to "fire cape", 6585 to "amulet of fury",
        11724 to "Bandos chestplate", 11726 to "Bandos tassets", 7462 to "Barrows gloves", 11732 to "dragon boots", 6737 to "berserker ring", 1169 to "coif",
        10499 to "Ava's accumulator", 9185 to "rune crossbow", 9243 to "diamond bolts (e)", 2503 to "black d'hide body", KITE to "rune kiteshield", 2497 to "black d'hide chaps",
        2491 to "black d'hide vambraces", 6328 to "snakeskin boots", 11718 to "Armadyl helmet", 11720 to "Armadyl chestplate", 11722 to "Armadyl plateskirt",
        2577 to "ranger boots", 11283 to "dragonfire shield", 6733 to "archers' ring", 4976 to "Verac's helm", 4982 to "Verac's flail", 4988 to "Verac's brassard",
        4994 to "Verac's plateskirt", 1540 to "anti-dragon shield", 11716 to "Zamorakian spear", 1127 to "rune platebody", 1163 to "rune full helm",
        11696 to "a Bandos godsword", 11235 to "a dark bow and 60 dragon arrows", DDS to "a dragon dagger", CLAWS to "dragon claws",
        SGS to "a Saradomin godsword", ZGS to "a Zamorak godsword", AGS to "an Armadyl godsword")
    private fun lv(a: Int, s: Int, d: Int, h: Int, p: Int, r: Int, m: Int) = mapOf("Attack" to a, "Strength" to s, "Defence" to d, "Hitpoints" to h, "Prayer" to p, "Ranged" to r, "Magic" to m)

    /** One of [KITS]: [boss]'s kit at [tier], at its character's [stats]; a ranged kit (the rune crossbow its main weapon)
     *  wears 300 diamond bolts (e) and packs the dark bow's 60 dragon arrows, as Kree'arra's does; a melee kit's special
     *  is [spec] (the one the sources bring there; the Bandos godsword where they name none). */
    private fun tierKit(boss: String, tier: String, title: String, stats: Map<String, Int>, main: List<Int>, boost: PrayerType, worn: List<Int>,
                        potions: List<Int>, foods: Int, combos: Int, note: String = "", spec: Int = Items.BANDOS_GODSWORD_11696, second: List<Pair<Int, Int>> = emptyList()): Kit {
        val ranged = main[0] == Items.RUNE_CROSSBOW_9185
        val special = if (ranged) listOf(Items.DARK_BOW_11235, Items.DRAGON_ARROW_11212) else listOf(spec)
        val supplies = (potions.withIndex().filter { it.value > 0 }.map { (k, n) -> "$n ${POTION_NAMES[k]}" } + "$foods sharks" + "$combos karambwans").joinToString(", ")
        val text = "The $tier kit against $title: ${stats.entries.joinToString(", ") { "${it.value} ${it.key}" }}; worn: ${worn.joinToString(", ") { NAMES.getValue(it) }}" +
            "${if (ranged) " with 300 diamond bolts (e)" else ""}; ${NAMES.getValue(special[0])} for its special; ${boost.name.lowercase().replace('_', ' ')} the boost; " +
            "$supplies.${if (note.isEmpty()) "" else " $note"}" +
            (if (second.isEmpty()) "" else " A second set for a run that asks for the switch: ${second.joinToString(" and ") { (id, n) -> if (n > 1) "$n ${NAMES.getValue(id)}" else NAMES.getValue(id) }}, packed in ${second.size} sharks' place.")
        return Kit("${boss}_$tier", ranged, main, special, SPECIAL_COST.getValue(special[0]), boost, potions, foods, combos, worn,
            ammo = if (ranged) Items.DIAMOND_BOLTS_E_9243 to 300 else null, packed = if (ranged) listOf(Items.DRAGON_ARROW_11212 to 60) else emptyList(), text = text, stats = stats,
            second = second)
    }

    /**
     * The Dagannoth Kings' Blood Barrage kit (on Express, Blood Barrage in a full
     * Ahrim's set kills them all, and Ahrim's staff casts the Ancients): their best-in-slot tier at this world's presets. Ahrim's set worn at 100 (a fresh piece turns into it on the
     * first swing or hit, and the staff's autocast is kept by its id: WeaponInterface.restoreAutocast), the staff
     * autocasting Blood Barrage on the Ancient book (academy: Ahrim's staff casts both books), which hits each king
     * standing about the one it is cast at in the multi-combat lair and heals a quarter of each hit; runes for 500 casts
     * (Express saves nine casts in ten: rune_saving). The Saradomin godsword's heal for the special, as the sources bring
     * it to the Kings (the staff is two-handed: no shield to swap). Mystic Might the boost.
     */
    val DKS_BARRAGE = Kit("dks_bis", false, listOf(AHRIM_STAFF), listOf(SGS), 50, PrayerType.MYSTIC_MIGHT, listOf(0, 0, 1, 6, 4, 2, 0, 0), 8, 3,
        listOf(4856, 2412, Items.AMULET_OF_FURY_6585, AHRIM_STAFF, 4868, 4874, Items.GLOVES_7462, 6920, 6731),
        packed = listOf(566 to 500, 565 to 2000, 560 to 2000),
        text = "A main at 99 in every combat skill on a Dagannoth Kings trip in Express's way: Ahrim's hood, robe top, robe skirt and staff (the " +
            "staff autocasts Blood Barrage on the Ancient book: each king within a tile of the one it is cast at is hit, a quarter of each hit " +
            "heals), Saradomin cape, amulet of fury, Barrows gloves, infinity boots, seers' ring; 500 soul runes and 2,000 each of blood and " +
            "death runes; a Saradomin godsword for its special (Healing Blade: 50% energy); one super defence, six prayer potions, four " +
            "Saradomin brews, two super restores, eight sharks, three karambwans. Mystic Might is the boost.",
        stats = STATS, spell = 7)

    /** The tiers env_reset's boss_kit names: three, and the max tier past best in slot (the tier-90 gear). */
    val TIERS = listOf("budget", "mid", "bis", "max")
    internal val WD = listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850)
    private val RANGED_MAIN = listOf(Items.RUNE_CROSSBOW_9185, Items.DIAMOND_BOLTS_E_9243, KITE)
    internal val BUDGET_MELEE = listOf(Items.HELM_OF_NEITIZNOT_10828, Items.OBSIDIAN_CAPE_6568, GLORY, Items.ABYSSAL_WHIP_4151, TORSO, Items.RUNE_DEFENDER_8850,
        Items.RUNE_PLATELEGS_1079, RUNE_GLOVES, CLIMBING)
    internal val MID_MELEE = listOf(Items.HELM_OF_NEITIZNOT_10828, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Items.ABYSSAL_WHIP_4151, Items.BANDOS_CHESTPLATE_11724,
        Items.RUNE_DEFENDER_8850, Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732)
    private val BUDGET_RANGED = listOf(Items.COIF_1169, Items.AVAS_ACCUMULATOR_10499, GLORY, Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_BODY_2503, KITE,
        Items.BLACK_DHIDE_CHAPS_2497, Items.BLACK_DHIDE_VAMB_2491, Items.SNAKESKIN_BOOTS_6328)
    private val MID_RANGED = listOf(Items.ARMADYL_HELMET_11718, Items.AVAS_ACCUMULATOR_10499, Items.AMULET_OF_FURY_6585, Items.RUNE_CROSSBOW_9185, Items.ARMADYL_CHESTPLATE_11720,
        KITE, Items.ARMADYL_PLATESKIRT_11722, Items.GLOVES_7462, Items.RANGER_BOOTS_2577)
    /** The phase-2 switch at the Queen (her second form protects from melee): a rune crossbow (one-handed, the defender
     *  stays) and 100 diamond bolts (e), at every tier. */
    private val KQ_SECOND = listOf(Items.RUNE_CROSSBOW_9185 to 1, Items.DIAMOND_BOLTS_E_9243 to 100)
    private val U = PrayerType.ULTIMATE_STRENGTH
    private val P = PrayerType.PIETY
    private val E = PrayerType.EAGLE_EYE

    /**
     * Different bosses need different resources and kits: each boss's
     * kit at budget, mid and best-in-slot tiers and the max tier past them ([maxKit]), worn gear, levels and
     * supplies in full, by boss key then tier;
     * env_reset's boss_kit picks a tier for every boss an episode fights (absent: the boss's own kit, as every task had it).
     * The kernel reads the same table (KernelBossKitsGoldenTest writes it to boss_kits.txt). Mapped to what the fights
     * can play: a ranged player and the specials the sources carry there (the King Black Dragon's
     * and the Chaos Elemental's ranged budgets, the dagger at the Queen's and the Mole's budget, the claws at the Mole's
     * mid, the Saradomin godsword at the Kings'; the Bandos godsword where no source names one); a tier a source does not have is the next one up (the Dagannoth Kings' budget, Rex by Iban Blast, and their
     * tribrid wait on a second style; Corp had no solo budget kit in 2009; the Chaos Elemental and KBD have one tier past
     * the budget); no antifire (a ninth potion kind widens every seat checkpoint's potion head), crystal shield
     * (degrades: a rune kiteshield) or rock cake (no head eats it, so Dharok's at the Mole goes without it). A budget
     * melee kit's boost is Ultimate Strength (Piety wants 70 Prayer and Defence), a ranged one's Eagle Eye.
     */
    val KITS: Map<String, Map<String, Kit>> by lazy {
        val dksMid = tierKit("dks", "mid", "the Dagannoth Kings", lv(80, 80, 75, 80, 70, 70, 75), WD, P,
            listOf(Items.HELM_OF_NEITIZNOT_10828, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Items.ABYSSAL_WHIP_4151, TORSO, Items.RUNE_DEFENDER_8850,
                Items.RUNE_PLATELEGS_1079, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732), listOf(1, 1, 1, 6, 3, 3, 0, 0), 8, 3,
            "The sources' tribrid (70 melee, 70 Ranged, 75 Magic) in melee alone; also the budget tier (Rex by Iban Blast). " +
                "The Saradomin godsword's heal, as the sources bring it here.", spec = SGS)
        val corpMid = tierKit("corp", "mid", "the Corporeal Beast", lv(90, 90, 90, 90, 70, 70, 70), listOf(Items.ZAMORAKIAN_SPEAR_11716), P,
            listOf(Items.ZAMORAKIAN_SPEAR_11716, Items.HELM_OF_NEITIZNOT_10828, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Items.BANDOS_CHESTPLATE_11724,
                Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732), listOf(1, 1, 1, 6, 4, 2, 0, 0), 9, 3,
            "A duo's 90+ melee, here alone; also the budget tier (2009: a team of ten or more, no solo budget kit).")
        val kbdBis = tierKit("kbd", "bis", "the King Black Dragon", STATS, listOf(Items.ABYSSAL_WHIP_4151, Items.ANTI_DRAGON_SHIELD_1540), P,
            KBD_KIT.worn, listOf(1, 1, 1, 6, 0, 0, 0, 1), 13, 3, "Two more prayer potions than the task's own kit; also the mid tier (the sources list one).")
        val zilyanaBis = tierKit("zilyana", "bis", "Commander Zilyana", STATS, ARMADYL.main, E, ARMADYL.worn, listOf(0, 0, 0, 4, 9, 3, 1, 0), 8, 0)
        val kqBis = tierKit("kq", "bis", "the Kalphite Queen", STATS, KALPHITE.main, P, KALPHITE.worn, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3, second = KQ_SECOND)
        val moleBis = tierKit("mole", "bis", "the Giant Mole", STATS, WD, P, MELEE_WORN, listOf(1, 1, 1, 8, 2, 2, 0, 0), 8, 3)
        mapOf(
            "graardor" to mapOf(
                "budget" to tierKit("graardor", "budget", "General Graardor", lv(77, 82, 75, 80, 43, 70, 70), WD, U, BUDGET_MELEE, listOf(1, 1, 1, 6, 0, 0, 0, 0), 14, 3),
                "mid" to tierKit("graardor", "mid", "General Graardor", lv(85, 85, 85, 85, 70, 70, 70), WD, P, MID_MELEE, listOf(1, 1, 1, 5, 3, 2, 0, 0), 10, 3),
                "bis" to BANDOS, "max" to maxKit("graardor", BANDOS, Tier90.LONGSWORD)),
            "zilyana" to mapOf(
                "budget" to tierKit("zilyana", "budget", "Commander Zilyana", lv(70, 70, 70, 80, 44, 80, 70), RANGED_MAIN, E, BUDGET_RANGED, listOf(0, 0, 0, 4, 9, 3, 1, 0), 8, 0,
                    "Ranged, as every source has her (brews to restores 3:1)."),
                "mid" to tierKit("zilyana", "mid", "Commander Zilyana", lv(70, 70, 90, 90, 70, 90, 70), RANGED_MAIN, E, MID_RANGED, listOf(0, 0, 0, 4, 9, 3, 1, 0), 8, 0),
                "bis" to zilyanaBis, "max" to maxKit("zilyana", zilyanaBis, null)),
            "kreearra" to mapOf(
                "budget" to tierKit("kreearra", "budget", "Kree'arra", lv(70, 70, 80, 80, 44, 75, 70), RANGED_MAIN, E, BUDGET_RANGED, listOf(0, 0, 1, 5, 3, 2, 1, 0), 10, 3),
                "mid" to tierKit("kreearra", "mid", "Kree'arra", lv(70, 70, 85, 85, 70, 85, 70), RANGED_MAIN, E, MID_RANGED, listOf(0, 0, 1, 5, 3, 2, 1, 0), 10, 3),
                "bis" to ARMADYL, "max" to maxKit("kreearra", ARMADYL, null)),
            "kril" to mapOf(
                "budget" to tierKit("kril", "budget", "K'ril Tsutsaroth", lv(80, 80, 80, 70, 43, 70, 80), WD, U,
                    BUDGET_MELEE.map { if (it == TORSO) Items.BLACK_DHIDE_BODY_2503 else it }, listOf(1, 1, 1, 6, 0, 1, 0, 1), 12, 3,
                    "A black d'hide body for magic defence (the sources' Karil's top: Barrows ids change in a fight)."),
                "mid" to tierKit("kril", "mid", "K'ril Tsutsaroth", lv(85, 85, 85, 85, 70, 70, 70), WD, P, MID_MELEE, listOf(1, 1, 1, 5, 3, 2, 0, 1), 9, 3),
                "bis" to ZAMORAK, "max" to maxKit("kril", ZAMORAK, Tier90.LONGSWORD)),
            "kq" to mapOf(
                "budget" to tierKit("kq", "budget", "the Kalphite Queen", lv(75, 75, 75, 75, 43, 70, 70), KALPHITE.main, U,
                    listOf(Items.VERACS_HELM_100_4976, Items.OBSIDIAN_CAPE_6568, GLORY, Items.VERACS_FLAIL_100_4982, Items.VERACS_TOP_100_4988, Items.RUNE_DEFENDER_8850,
                        Items.VERACS_SKIRT_100_4994, RUNE_GLOVES, CLIMBING), listOf(1, 1, 1, 6, 0, 1, 0, 2), 11, 3,
                    "The sources' dragon dagger, unpoisoned (the kernel's lairs do not poison an NPC).", spec = DDS, second = KQ_SECOND),
                "mid" to tierKit("kq", "mid", "the Kalphite Queen", lv(85, 85, 85, 85, 70, 70, 70), KALPHITE.main, P,
                    listOf(Items.VERACS_HELM_100_4976, Items.FIRE_CAPE_6570, Items.AMULET_OF_FURY_6585, Items.VERACS_FLAIL_100_4982, Items.VERACS_TOP_100_4988,
                        Items.RUNE_DEFENDER_8850, Items.VERACS_SKIRT_100_4994, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732), listOf(1, 1, 1, 5, 3, 2, 0, 2), 8, 3,
                    second = KQ_SECOND),
                "bis" to kqBis, "max" to maxKit("kq", kqBis, Tier90.MACE)),
            "dks" to mapOf("budget" to dksMid, "mid" to dksMid, "bis" to DKS_BARRAGE, "max" to DKS_BARRAGE),
            "mole" to mapOf(
                "budget" to tierKit("mole", "budget", "the Giant Mole", lv(75, 75, 70, 75, 43, 50, 50), WD, U, BUDGET_MELEE, listOf(1, 1, 1, 8, 0, 0, 0, 0), 13, 2,
                    "The sources' Dharok's goes without its rock cake (no head eats the cake); its dragon dagger unpoisoned.", spec = DDS),
                "mid" to tierKit("mole", "mid", "the Giant Mole", lv(85, 85, 85, 85, 70, 70, 70), WD, P,
                    MID_MELEE.map { when (it) { Items.BANDOS_CHESTPLATE_11724 -> TORSO; Items.BANDOS_TASSETS_11726 -> Items.RUNE_PLATELEGS_1079; else -> it } },
                    listOf(1, 1, 1, 8, 0, 2, 0, 0), 11, 2, "Dragon claws, the sources' special at her (the dagger at the budget).", spec = CLAWS),
                "bis" to moleBis, "max" to maxKit("mole", moleBis, Tier90.RAPIER)),
            "chaos" to mapOf(
                "budget" to tierKit("chaos", "budget", "the Chaos Elemental", lv(60, 60, 70, 75, 44, 80, 60), RANGED_MAIN, E,
                    listOf(Items.VERACS_HELM_100_4976, GLORY, Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_BODY_2503, KITE, Items.VERACS_SKIRT_100_4994,
                        Items.BLACK_DHIDE_VAMB_2491, Items.SNAKESKIN_BOOTS_6328), listOf(0, 0, 0, 4, 0, 0, 1, 1), 15, 3,
                    "The sources' ranged method (80 Ranged, 44 Prayer); a black d'hide body for Karil's top, a rune kiteshield for the crystal shield."),
                "mid" to CHAOS_KIT, "bis" to CHAOS_KIT, "max" to maxKit("chaos", CHAOS_KIT, Tier90.LONGSWORD)),
            "kbd" to mapOf(
                "budget" to tierKit("kbd", "budget", "the King Black Dragon", lv(60, 60, 60, 70, 44, 70, 50),
                    listOf(Items.RUNE_CROSSBOW_9185, Items.DIAMOND_BOLTS_E_9243, Items.ANTI_DRAGON_SHIELD_1540), E,
                    BUDGET_RANGED.map { if (it == KITE) Items.ANTI_DRAGON_SHIELD_1540 else it }, listOf(0, 0, 0, 0, 0, 4, 1, 1), 17, 2,
                    "The sources' ranged budget (61-70 Ranged; 44 Prayer for Eagle Eye); its antifire no head drinks."),
                "mid" to kbdBis, "bis" to kbdBis, "max" to maxKit("kbd", kbdBis, Tier90.RAPIER, dual = false)),
            "corp" to mapOf("budget" to corpMid, "mid" to corpMid, "bis" to CORP_KIT, "max" to maxKit("corp", CORP_KIT, null)))
    }

    // ---- the max tier (the Kalphite King's and the Six's tier-90 gear as an option for some of its training) ----

    private val OFF_HAND = mapOf(Tier90.RAPIER to Tier90.OFF_RAPIER, Tier90.LONGSWORD to Tier90.OFF_LONGSWORD, Tier90.MACE to Tier90.OFF_MACE)
    private val TIER90_NAMES = mapOf(Tier90.RAPIER to "drygore rapier", Tier90.LONGSWORD to "drygore longsword", Tier90.MACE to "drygore mace",
        Tier90.OFF_RAPIER to "off-hand drygore rapier", Tier90.OFF_LONGSWORD to "off-hand drygore longsword", Tier90.OFF_MACE to "off-hand drygore mace",
        Tier90.MERCILESS_KITESHIELD to "merciless kiteshield", Tier90.HELM to "malevolent helm", Tier90.CUIRASS to "malevolent cuirass", Tier90.GREAVES to "malevolent greaves")

    /**
     * [kit] (its boss's best in slot) at the max tier: [hand], a drygore by the boss's weakest melee defence, in hand with
     * its off-hand (or with the kit's shield where [dual] is false: the King Black Dragon's anti-dragon shield), and the
     * malevolent helm, cuirass and greaves over its helm, body and legs; a ranged kit keeps its Armadyl and crossbow with the
     * merciless kiteshield in its shield's place. Its special, supplies and second set stay. Every piece asks 90 Attack or
     * Defence: the best-in-slot kits are 99s.
     */
    private fun maxKit(boss: String, kit: Kit, hand: Int?, dual: Boolean = true): Kit {
        val swap = HashMap<Int, Int>()
        if (kit.ranged) swap[5] = Tier90.MERCILESS_KITESHIELD else {
            swap[0] = Tier90.HELM; swap[4] = Tier90.CUIRASS; swap[7] = Tier90.GREAVES
            if (hand != null) { swap[3] = hand; if (dual) swap[5] = OFF_HAND.getValue(hand) }
        }
        val put = { ids: List<Int> -> ids.map { swap[Duel.slot(it)] ?: it } }
        val worn = put(kit.worn).let { w -> w + swap.filterKeys { s -> w.none { Duel.slot(it) == s } }.values } // an off-hand where a two-hander left the slot free
        val text = "${kit.text} The max tier: ${worn.filter { it in TIER90_NAMES }.joinToString(", ") { TIER90_NAMES.getValue(it) }} in place of the best in slot's " +
            "(the Kalphite King's and the Six's tier-90 gear; ${if (hand != null && dual) "dual-wielded, one roll split two to one" else "worn as it comes"})."
        return Kit("${boss}_max", kit.ranged, put(kit.main), kit.special, kit.specCost, kit.boost, kit.potions, kit.foods, kit.combos, worn, kit.ammo, kit.packed,
            text, kit.eats, kit.drinks, kit.stats, kit.second, kit.switch, kit.spell)
    }

    /** The kit [g] is fought in: the player's own loadout ([LOADOUT]), else env_reset's boss_kit tier of [KITS], else its own. */
    fun kit(g: General, params: Map<String, Any?>): Kit = (params[LOADOUT] as? Duel.Build)?.let(::brought) ?: ((params["boss_kit"] as? String)?.let { (g.kits ?: KITS.getValue(forcedKitOf ?: g.key)).getValue(it) } ?: g.kit)
        .let { k -> forcedSpecial?.let { k.withSpecial(it) } ?: k }.let { k -> if (params["switch"] == true) k.switched() else k }

    // ---- a loadout (env_reset's kits at a boss task) ----

    /** An episode's params entry that holds its player's parsed loadout (a [Duel.Build]), its familiar beside it as
     *  env_reset's familiar ("none" for none). */
    const val LOADOUT = "loadout"
    /** The staves the kit's Ancient spell, Blood Barrage (its id in the book), is cast from. */
    private val STAVES = setOf(Items.ANCIENT_STAFF_4675, AHRIM_STAFF)
    private const val BLOOD_BARRAGE = 7
    /** Each style's boost prayers, best first. */
    private val BOOSTS = mapOf(CombatStyle.MELEE to listOf(PrayerType.PIETY, PrayerType.CHIVALRY, PrayerType.ULTIMATE_STRENGTH, PrayerType.SUPERHUMAN_STRENGTH, PrayerType.BURST_OF_STRENGTH),
        CombatStyle.RANGE to listOf(PrayerType.EAGLE_EYE, PrayerType.HAWK_EYE, PrayerType.SHARP_EYE), CombatStyle.MAGIC to listOf(PrayerType.MYSTIC_MIGHT, PrayerType.MYSTIC_LORE, PrayerType.MYSTIC_WILL))

    /** A Barrows piece as a fight wears it: a new one turns into this at its first use (EquipmentDegrader). */
    internal fun used(id: Int) = content.item.EquipmentDegrader.setList.firstOrNull { it.size > 2 && it[0] == id }?.get(1) ?: id

    /**
     * A loadout (Duel.loadout) as a boss's kit, as research/rl/kernel's kits.rs reads it: the main set the first set's weapon
     * with its shield and ammunition; the special the second set's weapon (else the first's) where it has one of
     * [SPECIAL_COST]'s, with its shield or the ammunition it shoots, else none (the Bandos godsword it does not hold, at a cost
     * the bar never reaches, as [own] has it); the boost head's prayer the one its boosts name, else the best of the main
     * attack's style its levels reach; a Barrows piece in its worn state, as a fight leaves it; the pack the second set, the
     * runes, the potions by kind, the food and the karambwans, in that order.
     */
    fun brought(b: Duel.Build): Kit {
        val sets = b.sets.map { s -> s.filter { it > 0 }.map(::used) }
        val worn = sets[0]
        fun at(ids: List<Int>, slot: Int) = ids.firstOrNull { Duel.slot(it) == slot }
        fun shoots(id: Int) = core.game.node.entity.combat.equipment.RangeWeapon.get(id) != null
        val weapon = at(worn, 3) ?: throw IllegalArgumentException("a boss's loadout wears a weapon")
        val ranged = shoots(weapon)
        val ammo = b.ammo?.takeIf { it.second > 0 }
        val other = sets.getOrElse(1) { emptyList() }.filter { it !in worn }
        val hand = (if (sets.size > 1) at(sets[1], 3) else weapon)?.takeIf { it in SPECIAL_COST }
        val special = if (hand == null) BANDOS.special else listOfNotNull(hand, if (shoots(hand)) ammo?.first else at(other, 5))
        val runes = b.runes.filter { it.second > 0 }.groupBy({ it.first }, { it.second }).map { (id, ns) -> id to ns.sum() }
        val spell = if (b.spellbook == "ancient" && weapon in STAVES) BLOOD_BARRAGE else -1
        val stats = STATS + b.stats.filterKeys { it in STATS }
        val style = BOOSTS.getValue(if (ranged) CombatStyle.RANGE else if (spell >= 0) CombatStyle.MAGIC else CombatStyle.MELEE)
        val boost = b.boosts.firstOrNull() ?: style.firstOrNull { stats.getValue("Prayer") >= it.level && stats.getValue("Defence") >= (if (it == PrayerType.PIETY) 70 else if (it == PrayerType.CHIVALRY) 65 else 1) } ?: style.last()
        val pots = b.potions.map { it.second }
        val potions = listOf(pots[0], pots[1], 0, pots[2], pots[4], pots[5], pots[3], 0)
        val fixture = mapOf("stats" to stats,
            "worn" to worn.map { mapOf("id" to it) } + listOfNotNull(ammo?.let { (id, n) -> mapOf("id" to id, "count" to n) }),
            "inventory" to other.map { mapOf("id" to it) } + (runes + potions.mapIndexed { k, n -> POTION_IDS[k][0] to n } + (b.food to b.foods) + (COMBO to b.combos))
                .filter { it.second > 0 }.map { (id, n) -> mapOf("id" to id, "count" to n) },
            "bank" to emptyList<Any>(), "specialEnergy" to 100, "prayerPoints" to stats.getValue("Prayer"), "quests" to b.quests.associateWith { 100 },
            "attributes" to mapOf(content.quest.kingsransom.KnightWaves.ATTR_DONE to true), "spellbook" to b.spellbook) +
            (if (spell >= 0) mapOf("autocast" to spell) else emptyMap())
        // its food as a seat's own is counted ([own]), the familiar's sharks with it: at least 1 where the observation divides by it
        return Kit("own", ranged, listOfNotNull(weapon, at(worn, 5), if (ranged) ammo?.first else null), special, if (hand == null) 101 else SPECIAL_COST.getValue(hand), boost,
            potions, max(1, b.foods), max(1, b.combos), worn, ammo, runes, "the loadout the player brings", eats = listOf(FOOD, MANTA, b.food).distinct(), stats = stats, spell = spell, laid = fixture)
    }

    // ---- the generals ----

    /**
     * One general's fight: its boss and three bodyguards (melee, magic, ranged: the NPC block's order), its chamber as the
     * game reads it (and its spawns' plane), where the player starts (inside the door, as a party comes in), the boss's
     * styles (melee, ranged, magic), whether melee can reach it, the kit, and the chamber's spawn ids (the boss, its
     * bodyguards and the markers npc_spawns.json stands there), and the boss's forms (the Kalphite Queen rises again in a
     * second: the fight is won when the last dies), and the styles in which the boss goes at every player in reach (its
     * handler's: the ranged slam's targets, Kree'arra's, Zilyana's and the Queen's magic), and the most its hits do by
     * style where its own code caps them below its levels' max (Kree'arra's sendImpact, the Queen's handler and sendImpact,
     * each Dagannoth King's). [kings]: how many of the NPCs from the boss on must each die once for the kill (the Dagannoth
     * Kings: three; they respawn, as in the game, and a king down once stays counted), each of [hp] hitpoints (its
     * npc_configs lifepoints: the share the damage term and boss_left are of). [where] and [door] say where the fight is and
     * starts, for the task's text.
     */
    class General(val key: String, val title: String, val task: String, val area: String, val boss: Int, val minions: List<Int>, val minionNames: List<String>,
                  val chamber: ZoneBorders, val start: Location, val styles: List<Boolean>, val meleeable: Boolean, val kit: Kit, val ids: IntRange, val doc: String,
                  val forms: List<Int> = listOf(boss), val areaStyles: Set<CombatStyle> = emptySet(), val caps: Map<CombatStyle, Int> = emptyMap(),
                  val kings: Int = 1, val hp: Int = 255, val where: String = "chamber in the God Wars Dungeon", val door: String = "chamber's door",
                  /** A team fight the content stages itself ([Team]): its instances, NPCs, kill and marks are the stage's. */
                  val stage: Team.Stage? = null,
                  /** Its own budget, mid and bis kits, where [KITS] (the kernel's table) does not hold it. */
                  val kits: Map<String, Kit>? = null) {
        val all = listOf(boss) + minions
        /** The NPC ids whose deaths make the kill (a boss's forms, the kings). */
        val killIds: Set<Int> = (forms + minions.take(kings - 1)).toSet()
        /** The hitpoints the kill takes off in all: each king's, each form's. */
        val whole: Int = hp * kings * forms.size
        /** The chamber's borders checking the plane (Zilyana's is on plane 0, whose ZoneBorders take any plane). */
        val floor = ZoneBorders(chamber.southWestX, chamber.southWestY, chamber.northEastX, chamber.northEastY, start.z, true)
        val centre: Location = Location.create((chamber.southWestX + chamber.northEastX) / 2, (chamber.southWestY + chamber.northEastY) / 2, start.z)
    }

    val GRAARDOR = General("graardor", "General Graardor", TASK, PLAY_AREA, BOSS, MINIONS, listOf("Sergeant Strongstack", "Sergeant Steelwill", "Sergeant Grimspike"),
        CHAMBER, START, listOf(true, true, false), true, BANDOS, 6260..6266,
        "General Graardor (melee, and a ranged slam on everyone in the chamber) and his sergeants Strongstack (melee), Steelwill (magic) and Grimspike (ranged)",
        areaStyles = setOf(CombatStyle.RANGE))
    val ZILYANA = General("zilyana", "Commander Zilyana", "boss_zilyana", "gwd-saradomin", 6247, listOf(6248, 6250, 6252), listOf("Starlight", "Growler", "Bree"),
        ZoneBorders(2889, 5258, 2907, 5276), Location.create(2905, 5265, 0), listOf(true, false, true), true, SARADOMIN, 6247..6253,
        "Commander Zilyana (quick melee, and magic on everyone near her) and her bodyguards Starlight (melee), Growler (magic) and Bree (ranged)", areaStyles = setOf(CombatStyle.MAGIC))
    val KREEARRA = General("kreearra", "Kree'arra", "boss_kreearra", "gwd-armadyl", 6222, listOf(6227, 6223, 6225), listOf("Flight Kilisa", "Wingman Skree", "Flockleader Geerin"),
        ZoneBorders(2824, 5296, 2842, 5308), Location.create(2839, 5298, 2), listOf(true, true, true), false, ARMADYL, 6222..6228,
        "Kree'arra (melee up close; ranged or magic at everyone in the chamber, the ranged knocking back; out of melee's reach, he and his " +
            "bodyguards fly) and his bodyguards Flight Kilisa (melee), Wingman Skree (magic) and Flockleader Geerin (ranged)",
        areaStyles = setOf(CombatStyle.RANGE, CombatStyle.MAGIC), caps = mapOf(CombatStyle.MELEE to 26, CombatStyle.RANGE to 71, CombatStyle.MAGIC to 21))
    val KRIL = General("kril", "K'ril Tsutsaroth", "boss_kril", "gwd-zamorak", 6203, listOf(6204, 6208, 6206), listOf("Tstanon Karlak", "Balfrug Kreeyath", "Zakl'n Gritch"),
        ZoneBorders(2918, 5318, 2936, 5331), Location.create(2925, 5329, 2), listOf(true, false, true), true, ZAMORAK, 6203..6209,
        "K'ril Tsutsaroth (poisoning melee, magic, and a special that slams through protect from melee and drains prayer by half its damage) and " +
            "his bodyguards Tstanon Karlak (melee), Balfrug Kreeyath (magic) and Zakl'n Gritch (ranged)")
    /** The Kalphite Queen in her lair under the desert (the kq-lair play area, a copy an agent), with the four
     *  Kalphite Guardians that stand there: her first form protects from missiles and magic, her second from melee. */
    val KQ = General("kq", "Kalphite Queen", "boss_kq", "kq-lair", 1158, List(4) { 1157 }, List(4) { "Kalphite Guardian" },
        ZoneBorders(3465, 9482, 3508, 9517), Location.create(3508, 9493, 0), listOf(true, true, true), true, KALPHITE, 1157..1161,
        "The Kalphite Queen (melee; ranged at every player near her target; magic that leaps from player to player; her first form protects " +
            "from missiles and magic, and when it dies she rises again at full health in a second that protects from melee) and four Kalphite " +
            "Guardians (melee)", forms = listOf(1158, 1160), areaStyles = setOf(CombatStyle.RANGE, CombatStyle.MAGIC),
        caps = CombatStyle.values().associateWith { 31 }, where = "lair under the Kharidian Desert", door = "lair, at the foot of the tunnel")
    /** The Dagannoth Kings in their lair at the bottom of the Waterbirth Island dungeon (dk-lair, a copy an
     *  agent): Prime (magic), Supreme (ranged) and Rex (melee), all three at once, each capped as DagannothKingNPC caps it;
     *  the kill is each king down once. The two other NPCs a fight sees are two of the lair's eight Spinolyps. */
    val DKS = General("dks", "Dagannoth Kings", "boss_dks", "dk-lair", 2882, listOf(2881, 2883, 2894, 2894),
        listOf("Dagannoth Supreme", "Dagannoth Rex", "Spinolyp", "Spinolyp"), ZoneBorders(2892, 4435, 2932, 4464), Location.create(2899, 4450, 0),
        listOf(true, true, true), true, DAGANNOTH, 2881..2883,
        "The Dagannoth Kings, all three at once: Dagannoth Prime (magic), Dagannoth Supreme (ranged) and Dagannoth Rex (melee), each " +
            "respawning a while after it dies, and the lair's Spinolyps (magic and ranged from the water's edge)",
        caps = mapOf(CombatStyle.MAGIC to 61, CombatStyle.RANGE to 30, CombatStyle.MELEE to 28), kings = 3,
        where = "lair at the bottom of the Waterbirth Island dungeon", door = "lair, at the foot of the ladder down")
    /** The Giant Mole in her lair under Falador Park (mole-lair, a copy an agent): melee, and a dig to another
     *  of her holes when hurt (GiantMoleNPC: its holes moved with her in a copy). The fight starts by her central hole: from
     *  where the hole from the park drops in (1752, 5237), 55 tiles off, an attack on her never starts. */
    val MOLE = General("mole", "Giant Mole", "boss_mole", "mole-lair", 3340, emptyList(), emptyList(), ZoneBorders(1728, 5120, 1791, 5247),
        Location.create(1759, 5191, 0), listOf(true, false, false), true, MOLE_KIT, 3340..3343,
        "The Giant Mole (melee; below 100 of her 200 hitpoints she now and then digs away and comes up at another hole of her lair) among " +
            "the baby moles", hp = 200, where = "lair under Falador Park", door = "lair, by her central hole")
    /** The Chaos Elemental in the deep Wilderness (chaos-elemental, a copy an agent: no Wilderness there, no
     *  other players): its blasts' three styles, its teleport and its disarm; every hit capped at 28 (its sendImpact). */
    val CHAOS = General("chaos", "Chaos Elemental", "boss_chaos", "chaos-elemental", 3200, emptyList(), emptyList(), ZoneBorders(3200, 3904, 3327, 3967),
        Location.create(3263, 3915, 0), listOf(true, true, true), true, CHAOS_KIT, 3200..3200,
        "The Chaos Elemental (blasts of melee, ranged or magic; a magic special that teleports its target a few tiles and another that " +
            "takes a worn item off into the pack)", caps = CombatStyle.values().associateWith { 28 }, hp = 250,
        where = "roaming ground in the deep Wilderness, west of the Rogues' Castle", door = "ground, south of where it roams")
    /** The King Black Dragon in his lair beneath the Lava Maze (kbd-lair, a copy an agent), where its lever
     *  lands a player (BossStage.KBD): his melee and his four breaths. */
    val KBD = General("kbd", "King Black Dragon", "boss_kbd", "kbd-lair", 50, emptyList(), emptyList(), ZoneBorders(2256, 4680, 2287, 4711),
        Location.create(2272, 4680, 0), listOf(true, true, false), true, KBD_KIT, 50..50,
        "The King Black Dragon (melee up close; fire, poison, shock and ice breaths at any range, the fire mostly taken by an anti-dragon shield)",
        hp = 240, where = "lair beneath the Lava Maze", door = "lair, where its lever lands")
    /** The Corporeal Beast in his lair (corp-lair, a copy an agent: CorpAreaController's real lair is not the
     *  copy's), inside its west passage (BossStage.CORP_LAIR), with the dark energy core he sends out. */
    val CORP = General("corp", "Corporeal Beast", "boss_corp", "corp-lair", 8133, listOf(8127), listOf("Dark energy core"),
        ZoneBorders(2974, 4369, 3007, 4400), Location.create(2974, 4384, 2), listOf(true, false, true), true, CORP_KIT, 8133..8133,
        "The Corporeal Beast (melee, magic and a draining magic, a splash on a tile and four near it, a stomp under him) and the dark energy " +
            "core he sends out to leech hitpoints for him", hp = 2000, where = "lair beyond his cave's passages", door = "lair, inside its west passage")
    /** In the `general` entry's order. */
    val GENERALS = listOf(GRAARDOR, ZILYANA, KREEARRA, KRIL)
    /** boss_pvm's, in its `general` entry's order: the generals, the Kalphite Queen, then the Dagannoth Kings, the Giant Mole
     *  and the Chaos Elemental (boss-pvm-2's widening). */
    val BOSSES = GENERALS + KQ + DKS + MOLE + CHAOS
    /** boss_seat_hour's bosses past boss_seat's five, their columns at the end of its `general` entry. */
    val HOUR_MORE = listOf(DKS, MOLE, CHAOS, KBD, CORP)
    /** Every boss a task fights (boss_pvm's and the seat hour's). */
    val ALL = BOSSES + KBD + CORP
    fun general(key: String): General? = ALL.firstOrNull { it.key == key } ?: Team.general(key)
    /** A boss's kits by tier, by its key ([KITS]; a team fight's, by its key or the Group Finder's: Team.KITS). */
    fun kits(key: String): Map<String, Kit>? = KITS[key] ?: Team.general(key)?.let { Team.KITS }

    /** The generals a task's episodes draw from (boss_gwd: the four generals, boss_pvm: every boss, a general's task: its own). */
    fun generals(task: Episodes.Task): List<General> = when (task.name) { GWD_TASK -> GENERALS; PVM_TASK -> BOSSES; PVM1_TASK, TRIP_TASK, SEAT_TASK -> GENERALS + KQ; SEAT_HOUR_TASK -> GENERALS + KQ + HOUR_MORE; HOUR_TASK -> listOf(GRAARDOR, KRIL); else -> listOf((ALL + Team.GENERALS).first { it.task == task.name }) }
    /** Whether [task] is one of these. */
    fun owns(task: Episodes.Task) = task.space == SPACE || task.space == GWD_SPACE || task.space == PVM_SPACE || task.space == PVM1_SPACE || task.space == TRIP_SPACE || task.space == HOUR_SPACE || task.space == SEAT_SPACE || task.space == SEAT_HOUR_SPACE || task.space == Team.SPACE

    // ---- reward (the owner's scale) ----

    /** The kill. */
    const val KILL = 1.0
    /** Dying. */
    const val DEATH = -1.0
    /** Damage dealt to the boss, a share of its hitpoints: the whole boss pays this much (shaping, small beside the kill). */
    const val DAMAGE = 0.25
    /** Each piece of food eaten and each potion dose drunk. */
    const val SUPPLY = -0.005
    /** Each tick: a fight that runs out the budget pays 1000 x this. */
    const val TIME = -0.0002
    /** boss_hour: a tick of the hour spent outside the fight, at what it could have killed: the carried policy's rate,
     *  about a kill every 400 fight ticks (boss-hour-2 u0; boss-hour-3 learnt to leave after every kill
     *  when a leave cost [TIME] a tick, a fifth of a kill) */
    const val HOUR_TICK = -KILL / 400
    /** boss_hour: the most kills a death's lost coins cost. Uncapped (boss-hour-5) a death's 35-75 kills
     *  took the reward normaliser's return deviation from 0.91 to 10.5, a kill's reward shrank 11-fold and kills fell;
     *  capped, a death still costs 6 kills against a leave's 0.15. */
    const val LOST_CAP = 5.0
    /** boss_trip: a death's lost coins in kills of the boss's mean drop, priced in full up to this and log-compressed above
     *  ([lostPrice]): the drawn characters span a rune kit's handful of kills to a seat-like kit's dozens, and an uncapped
     *  price took boss-hour-5's reward normaliser from 0.91 to 10.5. */
    const val SOFT_LOST = 30.0
    /** [kills] of loss as the trip's death prices it: in full to [SOFT_LOST], then SOFT_LOST * (1 + ln(kills / SOFT_LOST)). */
    fun lostPrice(kills: Double) = if (kills <= SOFT_LOST) kills else SOFT_LOST * (1 + ln(kills / SOFT_LOST))
    /** boss_trip's leave head: a standard spellbook teleport is gone this many ticks after the cast
     *  (TeleportManager.NORMAL moves the player on its third tick), hits on their way landing meanwhile. */
    const val TELEPORT_TICKS = 3

    /** An item's guide price, as the residents' scorecard prices it (Prices' guide: the world's price index for a
     *  tradeable item, else nothing; coins at 1). With no Grand Exchange (a test's world) its high alchemy. */
    private val guides = java.util.concurrent.ConcurrentHashMap<Int, Long>()
    fun guide(id: Int): Long = guides.getOrPut(id) {
        val def = core.cache.def.impl.ItemDefinition.forId(id)
        val u = if (def.isUnnoted) id else def.noteId
        if (u == Items.COINS_995) 1L
        else runCatching { if (core.game.ge.PriceIndex.canTrade(u)) core.game.ge.PriceIndex.getValue(u).toLong() else 0L }
            .getOrElse { core.cache.def.impl.ItemDefinition.forId(u).getAlchemyValue(true).toLong() }
    }

    /** boss_hour: a kill's mean drop in guide coins, from [key]'s boss's 2009 table (its always drops and its main
     *  table's weights, each at its mean amount; the rare, gem and clue slots and the untradeable charms at nothing). */
    private val drops = java.util.concurrent.ConcurrentHashMap<String, Double>()
    fun dropValue(key: String): Double = drops.getOrPut(key) {
        val g = general(key)!!
        if (g.stage != null) return@getOrPut 1.0 // a staged fight's death is safe: nothing is priced in its drops
        fun worth(w: core.api.utils.WeightedItem) = (w.minAmt + w.maxAmt) / 2.0 * guide(w.id)
        (listOf(g.boss) + g.minions.take(g.kings - 1)).sumOf { id -> // the Dagannoth Kings' kill: each king's own drop
            val t = core.cache.def.impl.NPCDefinition.forId(id).dropTables.table
            t.guaranteedItems.sumOf { worth(it) } + t.sumOf { it.weight / t.totalWeight * worth(it) }
        }
    }

    // ---- a trip (env_reset's trip) ----

    /** A trip's budget in ticks (30 minutes of game time): fights back to back on one inventory until a death or this. */
    const val TRIP = 3000
    /** Whether [e] is a trip (an hour from a bank is trips back to back). */
    fun trip(e: Episodes.Episode) = e.params["trip"] == true || layout(e.task.space).hour

    // ---- an hour from a bank (boss_hour) ----

    /** boss_hour: boss_trip's trips inside a game hour from a bank: the kit withdrawn, the way to the boss, the fight, the
     *  way back when the policy leaves (its `leave` head) or dies, a new kit from what the bank still holds, until the
     *  hour is out. Graardor and K'ril; kills an hour, travel and banking in, is the measure. */
    const val HOUR_SPACE = "boss_hour"
    const val HOUR_TASK = "boss_hour"
    /** A game hour in ticks (0.6 s). */
    const val HOUR = 6000

    /**
     * What a trip costs outside the fight, in game ticks, as rs_rl.route timed it on a world with the whole map (the agent
     * tools walking it: travel_to's planner, cast_spell, interact, the bank tools): [inbound] from the bank's booth to inside
     * the boss door (Trollheim Teleport, the walk to the dungeon past the thrower trolls, the rope, the walk to the
     * stronghold, the 40 followers of the killcount at the rate timed, the door), [out] from the room to the booth (a ring
     * of dueling to Castle Wars, the steps to the chest), [bank] the kit withdrawn, [death] a death's way back to a bank
     * (Lumbridge's respawn, the walk to its bank, the kit worn again). The hour charges them: the fight is played in the
     * room's copy, the legs are not walked again. [kits]: how many kits the bank holds (an account's supplies).
     */
    data class Legs(val inbound: Int, val out: Int, val bank: Int, val death: Int, val kits: Int, val spares: Int = SPARES) {
        companion object {
            /** env_reset's `legs` object over [base]: inbound, out, bank, death, kits, spares. */
            fun of(m: Map<*, *>?, base: Legs): Legs {
                fun n(k: String, d: Int) = (m?.get(k) as? Number)?.toInt() ?: d
                return Legs(n("inbound", base.inbound), n("out", base.out), n("bank", base.bank), n("death", base.death), n("kits", base.kits), n("spares", base.spares))
            }
        }
    }
    /** The spare sets of the kit's gear the bank holds besides the one worn: a death's lost gear comes out of them, and
     *  when a lost piece has none left the hour ends (no kit can be made). */
    const val SPARES = 2
    // rs_rl.route's timings (rl-runs/route-1 and route-2/legs.jsonl, the dev world): the way in is
    // Trollheim Teleport to the dungeon's rope (Graardor's run 328 ticks, K'ril's 268), the floors to the door walked by
    // travel_to over data/academy/crossings.json (Bandos's big door: 99 and 105, 102; the ice bridge: 65 and 69, 67), 40
    // followers at the rate they died to the kit (21.2 and 27.4 ticks a kill: 848 and 1096; the dev world respawns them
    // twice as fast as 2009, 12 ticks to 25, which does not bind: 125 and 132 spawns against a kill every 21-27 ticks) and
    // the door (2); out is a ring of dueling to Castle Wars and the chest (33, 30); a kit is ten withdrawals (27); a death
    // is Lumbridge's respawn to its bank (35), a kit and the worn set again (27 + 10)
    private const val LEG_IN_GRAARDOR = 1280
    private const val LEG_IN_KRIL = 1433
    // rl-runs/route-4, two walks each on the dev world, a god item of each other faction worn as a tripper
    // wears them: Zilyana's way in is Trollheim Teleport to the rope (277, 316), the floors and her two roped rocks (83, 84),
    // 40 followers at 27.9 and 33.7 ticks a kill and the door (1478, 1750); Kree'arra's the rope (209, 198), the floors and
    // the pillar crossed on a mithril grapple (80, 82), 40 aviansies and spiritual creatures to the crossbow at 43.0 and 42.3
    // (2011, 1974); the Kalphite Queen's a ring of dueling to the Duel Arena and the run through the Shantay Pass (145, 150),
    // the two tunnels roped and climbed down, the upper lair between (140, 180), no killcount (285, 330). Each the mean;
    // the way out is the generals' (a ring of dueling to Castle Wars from the room: 21-28 ticks timed)
    private const val LEG_IN_ZILYANA = 1614
    private const val LEG_IN_KREEARRA = 1992
    private const val LEG_IN_KQ = 308
    // rl-runs/route-5 and route-6, the dev world: the Dagannoth Kings' way in is Camelot Teleport and the run to
    // Jarvald, his boat (232, 237), the island's cave, the first floor and its pressure-pad door (a pet rock on one pad, the player
    // on the other) to the door-supports (223, 261), the supports counted (6: the tools do not break them; crossed by setup) and
    // the iron ladder, the lower floors and the ladder down to the kings (493, 399): 954, 903; the Giant Mole's Falador Teleport,
    // a molehill dug, her central hole (83, 85); the Chaos Elemental's Ardougne Teleport, the lever to the Deserted Keep, its web
    // slashed, the walk to its ground (236, 234; out: to level 30 and a glory to Edgeville's bank, 135, 135); the King Black
    // Dragon's the lever, the web, the Lava Maze's ladder and the spiders' lever (430, 463, 430; out: a glory, 31; two more out
    // walks died to him before it went); the Corporeal Beast's a games necklace and his cave's two passages (115, 106). Each the mean
    private const val LEG_IN_DKS = 928
    private const val LEG_IN_MOLE = 84
    private const val LEG_IN_CHAOS = 235
    private const val LEG_IN_KBD = 441
    private const val LEG_IN_CORP = 110
    private const val LEG_OUT_CHAOS = 135
    private const val LEG_OUT_KBD = 31
    private const val LEG_OUT = 32
    private const val LEG_BANK = 27
    private const val LEG_DEATH = 72
    /** Each boss's legs as rs_rl.route timed them (rl-runs/route-1 to route-4). */
    val LEGS = mapOf("graardor" to LEG_IN_GRAARDOR, "zilyana" to LEG_IN_ZILYANA, "kreearra" to LEG_IN_KREEARRA, "kril" to LEG_IN_KRIL, "kq" to LEG_IN_KQ,
        "dks" to LEG_IN_DKS, "mole" to LEG_IN_MOLE, "chaos" to LEG_IN_CHAOS, "kbd" to LEG_IN_KBD, "corp" to LEG_IN_CORP)
        .mapValues { (k, inbound) -> Legs(inbound, mapOf("chaos" to LEG_OUT_CHAOS, "kbd" to LEG_OUT_KBD)[k] ?: LEG_OUT, LEG_BANK, LEG_DEATH, 10) }
    fun legs(e: Episodes.Episode, g: General): Legs = Legs.of(e.params["legs"] as? Map<*, *>, LEGS[g.key] ?: LEGS.values.first())

    // ---- a tripper's familiar and pack (boss_trip) ----

    /** boss_trip: boss_pvm1's five bosses, kits and columns, with a 2009 tripper's familiar and the pack's upkeep (two more
     *  heads and a `familiar` entry after the others, so boss-pvm-1's weights carry over: rs_rl.boss.transplant). */
    const val TRIP_SPACE = "boss_trip"
    const val TRIP_TASK = "boss_trip"
    /** boss_seat: boss_trip's trips as a seat on a person's own character plays them, with nothing scripted
     *  around the policy: a teleport head (leave) and what a death now would lose (the risk entry). Its own space so
     *  boss_trip's (rs_rl.entity's union reads it) stays as it is. */
    const val SEAT_SPACE = "boss_seat"
    const val SEAT_TASK = "boss_seat"
    /** boss_seat_hour: boss_seat's character in boss_hour's hour from a bank, so a leave costs the way out, the
     *  bank and the way in (leg_ticks) and a death its real coins: kills an hour, not a trip, is what pays. */
    const val SEAT_HOUR_SPACE = "boss_seat_hour"
    const val SEAT_HOUR_TASK = "boss_seat_hour"

    /** A kind of supply a beast of burden carries and the withdraw options take out one at a time: its ids (a potion's
     *  from 4 doses to 1) and how many the pack yak carries. */
    class Stock(val name: String, val ids: List<Int>, val carried: Int) { val potion = ids.size > 1 }
    val STOCK = listOf(Stock("shark", listOf(Items.SHARK_385), 12), Stock("prayer", POTION_IDS[3], 6), Stock("brew", POTION_IDS[4], 6),
        Stock("restore", POTION_IDS[5], 6))

    /**
     * A familiar a trip brings, as the 2009 wiki (snapshot 2009-02-01, archive/wiki-2009-local) and the server's own code
     * (content/skill/summoning) agree on it: summoned at the door with one pouch, a spare pouch packed (a shark's slot),
     * [scrolls] of its scroll packed (another shark's slot), what a beast of burden carries ([stock]), and [special]: what
     * its scroll special does ([ticks]: how long it stays; [cost]: what a special takes of its 60 points).
     *  - The pack yak (96 Summoning): a beast of burden of 30 slots for 58 minutes (PackYakNPC: 5800 ticks, 30, the summon
     *    costing 10 points); its special, Winter Storage, banks an item, nothing to a trip that never banks: no scrolls.
     *  - The unicorn stallion (88): Healing Aura heals 15% of the summoner's hitpoints for 20 special points
     *    (UnicornStallionNPC; 54 minutes, 9 points to summon); it fights only when attacked (a peaceful pouch).
     *  - The steel titan (99): a combat familiar (SteelTitanNPC: 750 hitpoints, a random style of ranged, magic and melee
     *    each swing, 64 minutes in the server, 54 on the wiki: the server's here) that joins its owner's fight in a multi-way
     *    room, its damage credited to the owner; Steel of Legends (a scroll and 12 special points) makes its next swing
     *    hit four times (ChargedSpecial: a charge lapses after 10 ticks); 50 scrolls packed.
     *  - The war tortoise (67): a beast of burden of 18 slots for 43 minutes (WarTortoiseNPC: 4300 ticks, 7 points to
     *    summon, a peaceful pouch), loaded with the pack yak's kinds in its proportion; Testudo (a scroll and 20 special
     *    points) raises Defence by 9, to at most 9 over its level (the server's 9; the wiki's 8); 50 scrolls packed.
     *  - The bunyip (68): heals its summoner 2 hitpoints every 26 ticks (BunyipNPC: its next heal 25 ticks on, due once the
     *    world's clock is past it) for 44 minutes (4400 ticks, 7 points to summon, a peaceful pouch); its special, Swallow
     *    Whole, eats a raw fish, which no kit carries: no scrolls.
     * The other combat familiars (the iron, fire, moss, ice, lava, swamp and geyser titans, the wolpertinger, ...) fight as
     * the steel titan does and want a combat port of their own in the kernel; the spirit terrorbird is a smaller pack yak.
     */
    enum class Special { NONE, HEAL, CHARGE, DEFENCE }
    class Summon(val key: String, val title: String, val pouch: Int, val scroll: Int, val scrolls: Int, val special: Special, val cost: Int, val ticks: Int,
                 val stock: List<Pair<Stock, Int>>, val text: String) {
        val summonCost: Int get() = SummoningPouch.get(pouch).summonCost
        /** the sharks the pack gives up for the spare pouch and the scrolls */
        val sharks = 1 + (if (scrolls > 0) 1 else 0)
    }
    val YAK = Summon("yak", "pack yak", Items.PACK_YAK_POUCH_12093, Items.WINTER_STORAGE_SCROLL_12435, 0, Special.NONE, 12, 5800,
        STOCK.map { it to it.carried }, "A pack yak (99 Summoning) summoned at the door, carrying 12 sharks, 6 prayer potions, 6 Saradomin brews and " +
            "6 super restores (4 doses each) to withdraw one at a time; a spare pack yak pouch in a shark's place.")
    val UNICORN = Summon("unicorn", "unicorn stallion", Items.UNICORN_STALLION_POUCH_12039, Items.HEALING_AURA_SCROLL_12434, 50, Special.HEAL, 20, 5400,
        emptyList(), "A unicorn stallion (99 Summoning) summoned at the door, its Healing Aura (a scroll and 20 of its 60 special points, which " +
            "come back 15 every 30 seconds) healing 15% of the summoner's hitpoints; 50 healing aura scrolls and a spare unicorn stallion pouch " +
            "in two sharks' places.")
    val TITAN = Summon("titan", "steel titan", Items.STEEL_TITAN_POUCH_12790, Items.STEEL_OF_LEGENDS_SCROLL_12825, 50, Special.CHARGE, 12, 6400,
        emptyList(), "A steel titan (99 Summoning) summoned at the door, fighting beside this player in a multi-way room (750 hitpoints; " +
            "ranged, magic or melee each swing, drawn at random); its Steel of Legends (a scroll and 12 of its 60 special points) makes its next " +
            "swing hit four times; 50 Steel of Legends scrolls and a spare steel titan pouch in two sharks' places.")
    val TORTOISE = Summon("tortoise", "war tortoise", Items.WAR_TORTOISE_POUCH_12031, Items.TESTUDO_SCROLL_12439, 50, Special.DEFENCE, 20, 4300,
        STOCK.zip(listOf(6, 4, 4, 4)), "A war tortoise (99 Summoning) summoned at the door, carrying 6 sharks, 4 prayer potions, 4 Saradomin brews " +
            "and 4 super restores (4 doses each) to withdraw one at a time; its Testudo (a scroll and 20 of its 60 special points) raises Defence " +
            "by 9, to at most 9 over its level; 50 Testudo scrolls and a spare war tortoise pouch in two sharks' places.")
    val BUNYIP = Summon("bunyip", "bunyip", Items.BUNYIP_POUCH_12029, Items.SWALLOW_WHOLE_SCROLL_12438, 0, Special.NONE, 3, 4400,
        emptyList(), "A bunyip (99 Summoning) summoned at the door, healing this player 2 hitpoints every 26 ticks while it is out; its " +
            "Swallow Whole eats a raw fish, which the kit has none of; a spare bunyip pouch in a shark's place.")
    /** the familiars (the steel titan's, the war tortoise's and the bunyip's one-hots are the familiar entry's last columns:
     *  they came after the others) */
    val SUMMONS = listOf(YAK, UNICORN, TITAN, TORTOISE, BUNYIP)
    /** the familiars a trip draws where env_reset names none */
    private val DRAWN = listOf(YAK, UNICORN, TITAN)

    /** A trip's familiar (game thread, from the world's generator when it draws): env_reset's `familiar` where given
     *  ("none": none; weights such as "none=0.7,yak=0.15,unicorn=0.15": drawn by them), else one of [DRAWN] drawn. */
    fun drawSummon(params: Map<String, Any?>): Summon? = when (val k = params["familiar"] as? String) {
        null -> DRAWN[core.tools.RandomFunction.RANDOM.nextInt(DRAWN.size)]
        "none" -> null
        else -> if ('=' in k) familiarWeights(k).let { w ->
            var x = core.tools.RandomFunction.RANDOM.nextDouble() * w.values.sum()
            w.entries.first { (_, p) -> x -= p; x <= 0 }.key.let { key -> SUMMONS.firstOrNull { it.key == key } }
        } else SUMMONS.firstOrNull { it.key == k } ?: throw IllegalArgumentException("familiar: none or one of ${SUMMONS.joinToString { it.key }}")
    }

    /** env_reset's familiar weights ("none=0.7,yak=0.15,unicorn=0.15"), each of none and [SUMMONS]' keys. */
    fun familiarWeights(k: String): Map<String, Double> = k.split(",").associate { part ->
        val (key, w) = part.split("=").takeIf { it.size == 2 } ?: throw IllegalArgumentException("familiar: key=weight,...")
        if (key != "none" && SUMMONS.none { it.key == key }) throw IllegalArgumentException("familiar: none or one of ${SUMMONS.joinToString { it.key }}")
        key to (w.toDoubleOrNull()?.takeIf { it >= 0 } ?: throw IllegalArgumentException("familiar: a weight 0 or more"))
    }.also { if (it.values.sum() <= 0) throw IllegalArgumentException("familiar: the weights sum to more than 0") }

    // ---- an account (env_reset's account) ----

    /** env_reset's `account`: a character other than the kits' 99s in their best gear, so which boss pays best differs by
     *  account (rs_rl.plan_rl's prompts). [stats] levels over the kit's (prayer points follow Prayer); [gear] "rune" puts
     *  the kit's armour, cape, amulet and ring at a mid-level account's ([MID_GEAR]: never the main set or the special's
     *  items, which the attack head wields by id); [supplies] (0-1] of the food, karambwans and potions, each rounded. */
    class Account(val stats: Map<String, Int>, val gear: String, val supplies: Double, val worn: List<Map<String, Any?>>? = null,
                  val inventory: List<Map<String, Any?>>? = null, val draw: Boolean = false, val food: Int? = null, val variants: Boolean = false,
                  val overload: Boolean = false) {
        /** The fight reads its kit off the character as a seat does ([own]): a given gear and pack, or a drawn character. */
        val owns get() = draw || worn != null || inventory != null

        companion object {
            /** An item list's {id, count} entries. */
            private fun items(v: Any?, key: String): List<Map<String, Any?>>? = (v as? List<*>)?.map { e ->
                val m = e as? Map<*, *> ?: throw IllegalArgumentException("$key: {id, count} items")
                val id = (m["id"] as? Number)?.toInt() ?: throw IllegalArgumentException("$key: an item's id")
                mapOf("id" to id, "count" to ((m["count"] as? Number)?.toInt() ?: 1))
            }

            /** A seat-like character drawn for each episode (seat training): 75-99 Attack (the godsword's
             *  75), 70-99 Strength, Defence (Bandos's 65) and Hitpoints, 43-99 Prayer (a protection prayer), the kit's
             *  or a rune armour set, 40-100% of the supplies, the food a shark, lobster, swordfish, monkfish or manta ray,
             *  on half the draws the regular potions in the super ones' places, and on a third an overload(4) besides. */
            fun drawn(r: java.util.Random): Account {
                fun lvl(lo: Int) = lo + r.nextInt(100 - lo)
                return Account(mapOf("Attack" to lvl(75), "Strength" to lvl(70), "Defence" to lvl(70), "Hitpoints" to lvl(70), "Prayer" to lvl(43)),
                    listOf("kit", "rune", "seat")[r.nextInt(3)], 0.4 + 0.6 * r.nextDouble(), food = FOODS[r.nextInt(FOODS.size)], variants = r.nextBoolean(),
                    overload = r.nextInt(3) == 0)
            }

            fun of(m: Map<*, *>): Account {
                val stats = ((m["stats"] as? Map<*, *>) ?: emptyMap<Any, Any>()).entries.associate { (k, v) ->
                    val n = (v as? Number)?.toInt()?.takeIf { it in 1..99 } ?: throw IllegalArgumentException("stats: levels 1-99")
                    (STATS.keys.firstOrNull { it.equals(k.toString(), true) } ?: throw IllegalArgumentException("stats: of ${STATS.keys.joinToString()}")) to n
                }
                val gear = m["gear"]?.toString() ?: "kit"
                if (gear !in listOf("kit", "rune", "seat")) throw IllegalArgumentException("gear: kit, rune or seat")
                val supplies = (m["supplies"] as? Number)?.toDouble() ?: 1.0
                if (supplies <= 0.0 || supplies > 1.0) throw IllegalArgumentException("supplies: (0-1]")
                return Account(stats, gear, supplies, items(m["worn"], "worn"), items(m["inventory"], "inventory"), m["draw"] == true)
            }
        }
    }

    /** gear "rune": each kit's armour at a mid-level 2009 account's (null: none worn). */
    private val MID_GEAR: Map<Int, Int?> = mapOf(
        Items.HELM_OF_NEITIZNOT_10828 to Items.RUNE_FULL_HELM_1163, Items.VERACS_HELM_100_4976 to Items.RUNE_FULL_HELM_1163, Items.ARMADYL_HELMET_11718 to Items.COIF_1169,
        Items.BANDOS_CHESTPLATE_11724 to Items.RUNE_PLATEBODY_1127, Items.VERACS_TOP_100_4988 to Items.RUNE_PLATEBODY_1127, Items.ARMADYL_CHESTPLATE_11720 to Items.BLACK_DHIDE_BODY_2503,
        Items.BANDOS_TASSETS_11726 to Items.RUNE_PLATELEGS_1079, Items.VERACS_SKIRT_100_4994 to Items.RUNE_PLATELEGS_1079, Items.ARMADYL_PLATESKIRT_11722 to Items.BLACK_DHIDE_CHAPS_2497,
        Items.AMULET_OF_FURY_6585 to Items.AMULET_OF_POWER_1731, Items.FIRE_CAPE_6570 to Items.OBSIDIAN_CAPE_6568, Items.AVAS_ACCUMULATOR_10499 to Items.CAPE_OF_LEGENDS_1052,
        Items.GLOVES_7462 to Items.BLACK_DHIDE_VAMB_2491, Items.DRAGON_BOOTS_11732 to Items.RUNE_BOOTS_4131, Items.RANGER_BOOTS_2577 to Items.SNAKESKIN_BOOTS_6328,
        Items.BERSERKER_RING_6737 to null, Items.ARCHERS_RING_6733 to null)

    /** gear "seat": the dearest kit a drawn character wears, a seat-like main's (the owner's own carries a godsword and a
     *  dragonfire shield's worth): the kit's with a dragonfire shield in the defender's place, so a death on it loses
     *  dozens of kills' worth. (The owner's own worn gear has level-locked capes a drawn character cannot wear.) */
    private val SEAT_WORN = MELEE_WORN.map { if (it == Items.RUNE_DEFENDER_8850) Items.DRAGONFIRE_SHIELD_11283 else it }

    /** The food a drawn account carries in the sharks' place, and the regular potions it may carry in the super ones'. */
    private val FOODS = listOf(Items.SHARK_385, Items.LOBSTER_379, Items.SWORDFISH_373, Items.MONKFISH_7946, Items.MANTA_RAY_391)
    private val REGULAR = mapOf(Items.SUPER_ATTACK4_2436 to Items.ATTACK_POTION4_2428, Items.SUPER_STRENGTH4_2440 to 113, // strength potion(4)
        Items.SUPER_DEFENCE4_2442 to 2432, Items.SUPER_RESTORE4_3024 to 2430) // defence potion(4), restore potion(4)

    /** [k]'s fixture for [a]: its levels, gear and supplies; a given gear and pack in place of the kit's; a drawn
     *  character's food and potions. */
    private fun fixture(k: Kit, a: Account): Map<String, Any?> {
        if (a.draw) return fixture(k, Account.drawn(core.tools.RandomFunction.RANDOM))
        if (a.owns) return k.fixture + mapOf("stats" to k.stats + a.stats, "prayerPoints" to (a.stats["Prayer"] ?: k.stats.getValue("Prayer")), "specialEnergy" to 100) +
            listOfNotNull(a.worn?.let { "worn" to it }, a.inventory?.let { "inventory" to it })
        val f = k.fixture
        val keep = (k.main + k.special).toSet()
        val supplies = POTION_IDS.map { it[0] }.toSet() + FOOD + COMBO
        @Suppress("UNCHECKED_CAST")
        fun items(key: String, swap: (Map<String, Any?>) -> Map<String, Any?>?) = (f[key] as List<Map<String, Any?>>).mapNotNull(swap)
        return f + mapOf(
            "stats" to k.stats + a.stats,
            "prayerPoints" to (a.stats["Prayer"] ?: k.stats.getValue("Prayer")),
            "worn" to if (a.gear == "seat") SEAT_WORN.map { mapOf("id" to it) } else items("worn") { w -> val id = w["id"] as Int
                if (a.gear == "kit" || id in keep || id !in MID_GEAR) w else MID_GEAR[id]?.let { w + ("id" to it) } },
            "inventory" to items("inventory") { s -> val n = s["count"] as? Int
                if (n == null || s["id"] as Int !in supplies) s else Math.round(n * a.supplies).toInt().takeIf { it > 0 }?.let { s + ("count" to it) } }
                .map { s -> val id = s["id"] as Int
                    when { id == FOOD && a.food != null -> s + ("id" to a.food); a.variants && id in REGULAR -> s + ("id" to REGULAR[id]); else -> s } } +
                if (a.overload) listOf(mapOf("id" to OVERLOAD[0], "count" to 1)) else emptyList())
    }
    private const val MANTA = Items.MANTA_RAY_391
    private const val VIAL = Items.VIAL_229
    /** The seat eats what a player eats there: the bosses' floor food the food head eats after a kit's
     *  own, best heal first (Consumables: tuna potato 22, mushroom potato 20, monkfish 16, chilli potato and swordfish
     *  14, bass 13, lobster 12, half a summer pie, a summer pie and an egg potato 11; a pie is two bites, its half
     *  first). Not eaten: a kebab (KebabEffect's random heal), beer and the strange fruit. */
    val FLOOR_EATS = listOf(7060, 7058, Items.MONKFISH_7946, 7054, Items.SWORDFISH_373, 365, Items.LOBSTER_379, 7220, 7218, 7056)
    /** A combat potion, 4 doses to 1: drunk on the super attack's head after its super attacks (as [VARIANTS] has it). */
    private val COMBAT = listOf(9739, 9741, 9743, 9745)
    /** What [kit]'s food head eats: its own food, then the floor's. */
    private fun eats(kit: Kit) = (kit.eats + FLOOR_EATS).distinct()
    /** What [kit]'s potion head [k] drinks: its kind's variants, with a combat potion on the super attack's. */
    private fun drinks(kit: Kit, k: Int) = if (k == 0 && COMBAT !in kit.drinks[0]) kit.drinks[0] + listOf(COMBAT) else kit.drinks[k]
    /** [e]'s budget: the task's for one fight, [TRIP] for a trip. */
    fun budget(e: Episodes.Episode) = if (layout(e.task.space).hour && e.params["one_trip"] != true) HOUR else if (trip(e)) TRIP else e.task.budget

    // ---- a curriculum's start (env_reset's `boss`) ----

    /** Where a fight starts when a curriculum makes it easier: the boss at [bossHp] of his hitpoints, only the bodyguards
     *  [sergeants] says (melee, magic, ranged: Strongstack, Steelwill, Grimspike for Graardor) in the chamber, every hit at
     *  this player [hitScale] of what it rolled. The default is the real fight. Kept over the set's restarts in place (the
     *  episode's params). */
    data class Start(val bossHp: Double = 1.0, val sergeants: List<Boolean> = listOf(true, true, true), val hitScale: Double = 1.0) {
        companion object {
            /** env_reset's `boss` object: boss_hp (0-1], sergeants (three booleans, or how many from Strongstack on), hit_scale [0-1]. */
            fun of(m: Map<*, *>): Start {
                val hp = (m["boss_hp"] as? Number)?.toDouble() ?: 1.0
                val sg = when (val v = m["sergeants"]) {
                    null -> listOf(true, true, true)
                    is Number -> (0 until 3).map { it < v.toInt() }
                    is List<*> -> v.map { it == true || (it is Number && it.toInt() != 0) }
                    else -> throw IllegalArgumentException("sergeants: three booleans or a count")
                }
                val scale = (m["hit_scale"] as? Number)?.toDouble() ?: 1.0
                require(hp > 0.0 && hp <= 1.0) { "boss_hp: (0, 1]" }
                require(sg.size == 3) { "sergeants: three, Strongstack, Steelwill, Grimspike" }
                require(scale in 0.0..1.0) { "hit_scale: [0, 1]" }
                return Start(hp, sg, scale)
            }
        }
    }

    // ---- the spaces ----

    private val OVERHEADS = listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE)
    private val STYLES = listOf("melee", "ranged", "magic")

    /**
     * A space of the generals' tasks: `boss` (boss_graardor's, unchanged since it was built: [gwd] false) or `boss_gwd`
     * ([gwd]: the potion head over every kind a kit carries, the columns named by role, a `general` entry and a few more
     * columns at the end of `self` and of each NPC's).
     */
    class Layout(val space: String, val gwd: Boolean, val pvm: Boolean = false, val five: Boolean = false, val trip: Boolean = false, val hour: Boolean = false,
                 val seat: Boolean = false, val more: List<General> = emptyList(),
                 /** boss_team ([Team]): seven NPCs a fight, two more columns an NPC, and the `team` and `hazard` entries after the others. */
                 val team: Boolean = false) {
        /** The bosses its `general` entry names, and the NPCs it sees: the boss and its three bodyguards, in boss_pvm four
         *  (the Kalphite Queen's guardians). [five]: boss_pvm as boss-pvm-1 trained on it (the generals and the Queen, no
         *  kill_needed column), kept so its checkpoints play (trips). */
        val bosses = if (five) GENERALS + KQ else if (pvm) BOSSES else GENERALS
        val slots = if (team) Team.SLOTS else if (pvm) 5 else 4
        /** The NPCs the privileged block holds: the seat's five, whatever the space sees (a union's block keeps its width). */
        val privSlots = kotlin.math.min(slots, 5)
        /** attack (none, the kit's main set, its special weapon's special with the bar on); target (none, the boss, the melee,
         *  magic and ranged bodyguard; boss_pvm: the boss and guards 1-4); prayer (keep, protect from magic, missiles, melee,
         *  the overheads off); boost (keep, the kit's boost prayer on, off); potion (none, each kind); food (none, shark,
         *  karambwan, both in one tick); move (none, the chamber's nearest corner, 5 tiles away from the boss, under the
         *  boss, the door). Append-only. */
        val potions = if (gwd) POTION_NAMES.size else 6
        val heads: Map<String, Int> = linkedMapOf("attack" to 3, "target" to 1 + slots, "prayer" to 5, "boost" to 3, "potion" to 1 + potions, "food" to 4, "move" to 5) +
            (if (trip) linkedMapOf("familiar" to 3 + STOCK.size, "inventory" to 4) else emptyMap()) + (if (hour || seat) linkedMapOf("leave" to 2) else emptyMap()) +
            (if (seat) linkedMapOf("tile" to Terrain.HEAD) else emptyMap()) + // last: a net from before it reads the heads before it as they were
            (if (seat) linkedMapOf("set" to 3) else emptyMap()) // keep, the main set, the second set (a switch run's)
        /** Naton1's format, as DuelMacro.DEPENDENCIES: target 0 when attack is 0, and only then. */
        val dependencies: Map<String, Map<Int, Map<String, List<Pair<String, Int>>>>> =
            linkedMapOf("target" to (0..slots).associateWith { k -> mapOf((if (k == 0) "require_all" else "require_none") to listOf("attack" to 0)) })
        val npcNames = if (pvm) listOf("boss") + (1 until slots).map { "guard_$it" } else if (gwd) listOf("boss", "melee_guard", "magic_guard", "ranged_guard")
            else listOf("boss", "strongstack", "steelwill", "grimspike")
        /** boss_pvm's columns of a swing (an NPC's last, the next hit on its way): a special (K'ril's slam, Kree'arra's
         *  knock-back), an area attack (it goes at every player in reach: Graardor's ranged slam, Kree'arra's ranged and
         *  magic, Zilyana's magic, the Queen's ranged and leaping magic), through protection prayers (K'ril's slam), its
         *  attacker's max hit in that style / 99. */
        val swingCols = listOf("special", "area", "through_prayer", "max_hit")
        val selfCols = listOf("hitpoints", "max_hitpoints", "prayer", "prayer_base", "special_energy", "special_bar_on", "ticks_to_next_attack",
            "ticks_to_next_eat", "ticks_to_next_combo_eat", "ticks_to_next_drink", "attacking") + (listOf("none") + npcNames).map { "target_$it" } +
            listOf("protect_magic", "protect_missiles", "protect_melee", if (gwd) "boost_on" else "piety_on", "attack_level", "strength_level", "defence_level",
                "attack_boost", "strength_boost", "defence_boost", if (gwd) "wearing_main" else "wearing_whip", if (gwd) "wearing_special" else "wearing_godsword",
                "x", "y", "moving", if (gwd) "food" else "sharks", if (gwd) "combo_food" else "karambwans") +
            POTION_NAMES.take(potions).map { "${it}_doses" } + listOf("free_slots", "incoming_ticks") + STYLES.map { "incoming_$it" } +
            listOf("incoming_count", "dealt_boss_total", "taken_total", "fight_progress") +
            (if (gwd) listOf("ranged_level", "ranged_boost", "poisoned", "special_cost") else emptyList()) +
            (if (pvm) swingCols.map { "incoming_$it" } else emptyList())
        val npcCols = listOf("alive", "hitpoints", "hitpoints_abs", "dx", "dy", "distance", "in_reach", "attacking_me", "ticks_to_next_attack",
            "swung") + STYLES.map { "swing_$it" } + listOf("ticks_since_swing", "respawn_ticks", "defence_drained") + (if (gwd) listOf("in_range") else emptyList()) +
            (if (pvm) swingCols.map { "swing_$it" } + listOf("protects_melee", "protects_ranged", "protects_magic", "form") + (if (five) emptyList() else listOf("kill_needed")) else emptyList()) +
            (if (team) Team.NPC_COLS else emptyList())
        val eventCols = listOf("dealt_boss", "dealt_minions", "taken", "minion_kills", "ate", "drank", "step_ticks")
        val generalCols = bosses.map { it.key } + STYLES.map { "boss_$it" } + listOf("boss_meleeable", "kit_ranged") + more.map { it.key }
        /** boss_trip's `familiar` entry: the trip's familiar, its state, what a beast of burden still carries, the pack's
         *  upkeep (picked-up mantas, empty vials) and what lies on the floor, and the step's familiar and pickup events. */
        val familiarCols = SUMMONS.take(2).map { "with_${it.key}" } + listOf("out", "hitpoints", "distance", "attacked", "summoning_points", "special_points",
            "time_left", "scrolls", "pouches") + STOCK.map { "bob_${it.name}" } + listOf("bob_free", "mantas", "empty_vials", "floor_supplies",
            "supply_dx", "supply_dy", "supply_distance", "floor_loot", "loot_value", "loot_distance", "loot_carried", "withdrew", "took", "healed") +
            SUMMONS.drop(2).map { "with_${it.key}" }
        val hourCols = listOf("hour_left", "kits_left", "trips", "leg_ticks")
        val bankCols = listOf("gear_spares", "gp_lost")
        val riskCols = listOf("at_risk")
        private val familiarDoc = "the trip's familiar (one-hot ${SUMMONS.size}: ${SUMMONS.joinToString { it.title }}, the last three in the entry's last columns; zeros: none), it is out (summoned, " +
            "in the world), its health fraction, its distance / 16, an NPC is attacking it, this player's summoning points / 99, its special points / 60, " +
            "its time left / its whole time, scrolls carried / the kit's, spare pouches carried; what a beast of burden still carries (" +
            STOCK.joinToString { if (it.potion) "${it.name} doses / ${4 * it.carried}" else "${it.name}s / ${it.carried}" } + "), its free slots / 30; " +
            "manta rays carried / 4 (picked up: food 1 eats them after the sharks), empty vials carried / 4; on the floor of this fight's room: " +
            "supplies the kit uses (food, doses of its potions' kinds) / 8, the nearest's dx and dy from this player / 16 and distance / 16, other " +
            "items / 8, the most valuable's worth (log10(1 + coins) / 6) and distance / 16; the worth of the other items carried (log10(1 + coins) / 6); " +
            "since the last step: items withdrawn from the familiar, items taken from the floor, hitpoints its special healed / 20; with a steel titan, a war tortoise, a bunyip"

        private val selfDoc = if (!gwd) "hitpoints / 99, max hitpoints / 99, prayer / 99, its base / 99, special energy / 100, special bar on, " +
            "ticks to the next attack / 8, to the next eat, combo eat and drink / 3, attacking; whom it attacks (one-hot 5: none, the boss, " +
            "Strongstack, Steelwill, Grimspike); protect from magic, missiles, melee on, Piety on; attack, strength, defence now / 99 and each's boost " +
            "over its base / 20 (negative when drained); wearing the whip, the godsword; where it stands from the chamber's south-west corner (x, y) / 16; " +
            "moving; sharks / 10, karambwans / 3; each potion kind's doses / (4 x carried), in the potion head's order; free slots / 28; the next hit on " +
            "its way to this player (an attack seen going out: its animation or projectile): ticks until it lands / 8 (0: none), its style (one-hot 3: " +
            "melee, ranged, magic), hits on their way / 4; damage dealt to the boss this fight / 255, taken / 200; ticks into the fight / budget"
            else "hitpoints / 99, max hitpoints / 99, prayer / 99, its base / 99, special energy / 100, special bar on, " +
            "ticks to the next attack / 8, to the next eat, combo eat and drink / 3, attacking; whom it attacks (one-hot 5: none, the boss, " +
            "the melee, magic, ranged bodyguard); protect from magic, missiles, melee on, the kit's boost prayer on (Piety, Eagle Eye); attack, strength, " +
            "defence now / 99 and each's boost over its base / 20 (negative when drained); wearing the main set's weapon, the special's weapon; where it " +
            "stands from the chamber's south-west corner (x, y) / 16; moving; sharks / the kit's, karambwans / the kit's; each potion kind's doses / (4 x " +
            "carried; 0 when the kit has none), in the potion head's order; free slots / 28; the next hit on its way to this player (an attack seen going " +
            "out: its animation or projectile): ticks until it lands / 8 (0: none), its style (one-hot 3: melee, ranged, magic), hits on their way / 4; " +
            "damage dealt to the boss this fight / 255, taken / 200; ticks into the fight / budget; ranged now / 99 and its boost / 20; poisoned; the " +
            "special's cost / 100" + (if (pvm) "; the next hit on its way: a special (K'ril's slam through protect from melee, Kree'arra's knock-back), " +
            "an area attack (it went at every player in reach), through protection prayers, its attacker's max hit in that style / 99" else "")
        private val npcDoc = (if (!gwd) "for the boss, Strongstack (melee), Steelwill (magic) and Grimspike (ranged), in that order, "
            else if (pvm) "for the boss and four others in its room (a general's melee, magic and ranged bodyguard and none; the Kalphite Queen's four " +
                "guardians; the Dagannoth Kings: Prime, then Supreme, Rex and two of the lair's Spinolyps; none for the Giant Mole and the Chaos " +
                "Elemental), in that order, "
            else "for the boss and its melee, magic and ranged bodyguard, in that order, ") +
            "${npcCols.size} each: alive (not dying, not waiting to respawn), health fraction (its health bar), hitpoints / 255, dx and dy from this " +
            "player / 16, distance / 16, this player's melee reaches it now, it is attacking this player, ticks to its next attack / 8, it attacked " +
            "since this player's last step, its last attack's style (one-hot 3: melee, ranged, magic; " +
            (if (!gwd) "the boss's ranged slam hits everyone in the chamber), " else "a boss's ranged or magic may hit everyone in the chamber), ") +
            "ticks since that attack / 16 (1: none or long ago), ticks until it respawns / 50 (0: alive), defence drained (1 - defence now / " +
            "its base: a godsword special's work)" + (if (gwd) "; this player's main attack reaches it now (melee: next to it; ranged: 1-7 tiles off its footprint)" else "") +
            (if (pvm) "; its last attack a special, an area attack, through protection prayers, its max hit in that style / 99 (as the self entry's " +
                "incoming hit's); it protects from melee, missiles, magic (the Kalphite Queen: missiles and magic in her first form, melee in her " +
                "second); it is in a later form than it started in (the Queen risen); its death is still needed for the kill (the boss until it dies in " +
                "its last form; each Dagannoth King until it is down once: a king that respawns after that is not)" else "") +
            (if (team) "; " + Team.NPC_DOC else "")
        internal val obs = listOfNotNull(
            if (gwd) Duel.Entry("general", generalCols.size, "which " + (if (pvm) "boss this fight is (one-hot ${bosses.size}: ${bosses.joinToString { it.title }})" else "general this fight is (one-hot 4: General Graardor, Commander Zilyana, Kree'arra, " +
                "K'ril Tsutsaroth)") + ", the boss's styles (melee, ranged, magic), whether melee reaches it (Kree'arra flies), whether the kit is ranged" +
                (if (more.isNotEmpty()) "; then which of ${more.joinToString { it.title }} this fight is (one-hot ${more.size}, after the others: the entry grew)" else ""), generalCols) else null,
            Duel.Entry("self", selfCols.size, selfDoc, selfCols),
            Duel.Entry("npcs", slots * npcCols.size, npcDoc, npcNames.flatMap { n -> npcCols.map { "${n}_$it" } }),
            Duel.Entry("events", eventCols.size, "since the last step: damage dealt to the boss / 50, to the " + (if (gwd) "bodyguards" else "sergeants") +
                " / 50, damage taken / 50, " + (if (gwd) "bodyguards" else "sergeants") + " killed, food eaten (count), potion doses drunk, the step's ticks / 8", eventCols),
            if (trip) Duel.Entry("familiar", familiarCols.size, familiarDoc, familiarCols) else null,
            if (hour) Duel.Entry("hour", hourCols.size, "the hour from the bank: its share still to go, the kits the bank still holds / its kits, " +
                "trips begun / 10, the ticks the way back and the way in again cost / 1000 (a leave's price)", hourCols) else null,
            if (hour) Duel.Entry("bank", bankCols.size, "what deaths have cost the bank: the fewest spares of any gear piece left / the spares " +
                "it started with (a death loses all but the three most valuable things carried; with no spare of a lost piece the hour ends), " +
                "the coins' worth the deaths lost (log10(1 + gp) / 8)", bankCols) else null,
            if (seat) Duel.Entry("risk", riskCols.size, "what a death now would lose (DeathTask's lost items and a beast of burden's " +
                "load, at guide prices) in kills of the boss's mean drop, log10(1 + kills) / 2 (0 nothing, 0.5 nine kills, 1 ninety-nine)", riskCols) else null,
            // the last entry: a net from before it is widened with its columns' weights at zero (rs_rl.ego.widen)
            if (seat) Duel.Entry("terrain", Terrain.COLUMNS.size, "the ground around the player against the boss (Terrain): " + Terrain.DOC, Terrain.COLUMNS) else null,
            if (team) Duel.Entry("team", Team.TEAM_COLS.size, Team.TEAM_DOC, Team.TEAM_COLS) else null,
            if (team) Duel.Entry("hazard", Team.HAZARD_COLS.size, Team.HAZARD_DOC, Team.HAZARD_COLS) else null,
            if (seat) Duel.Entry("mates", BuildView.MATE_COLUMNS.size, BuildView.MATES_DOC, BuildView.MATE_COLUMNS) else null,
            if (seat) Duel.Entry(BuildView.ENTRY, BuildView.COLUMNS.size, BuildView.DOC, BuildView.COLUMNS) else null)
        internal val privileged = Duel.Entry("privileged", privSlots + 4 + (if (pvm) 1 else 0), "for a critic only: the boss's hitpoints / 255, each " +
            (if (gwd) "bodyguard" else "sergeant") + "'s / 150, the boss's defence / 250, the damage the hits on their way to this player will do / 100, " +
            "ticks into the fight / budget, " + (if (gwd) "bodyguards" else "sergeants") + " killed this fight / 3" + (if (pvm) ", the deaths the kill still needs (the boss's forms still to beat, this one too; the Dagannoth Kings not yet down) / 3" else ""))

        fun contract(): Map<String, Any?> = linkedMapOf(
            "observation" to obs.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) +
                // an entry grown at its end (rs_rl.boss.transplant carries a net from its narrower self)
                (if (it.name == "general" && more.isNotEmpty()) mapOf("grown_from" to it.n - more.size) else emptyMap()) },
            "privileged" to listOf(linkedMapOf("name" to privileged.name, "shape" to listOf(privileged.n), "doc" to privileged.doc)),
            "actions" to linkedMapOf("heads" to heads.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
                "dependencies" to dependencies.mapValues { (_, opts) -> opts.entries.associate { (k, req) -> k.toString() to req.mapValues { (_, l) -> l.map { listOf(it.first, it.second) } } } },
                "doc" to if (!gwd) "act is one integer per head, applied in the order: the attack's weapon, food, potion, the overhead, Piety, the special bar, a move, " +
                    "the attack. attack 1: wield the whip and the defender (where not worn) and attack the target with the bar off; attack 2: wield the " +
                    "Bandos godsword and attack the target with its special (open with 100% energy, the godsword carried and a slot for the defender). " +
                    "target 1-4: the boss, Strongstack, Steelwill, Grimspike (each open while it is alive); an attack already on that target goes on, " +
                    "on another it switches. Dependency: target is 0 when attack is 0, and only then; attack 0 leaves what is under way as it is. " +
                    "prayer 1-3: protect from magic, missiles, melee on (the book puts the other overheads off), 4: every overhead off, 0: as it is. " +
                    "boost 1: Piety on, 2: off. potion 1-6: a dose of super attack, super strength, super defence, prayer potion, Saradomin brew, " +
                    "super restore, the emptiest first (open when it would raise something and the drink clock allows). food 1: a shark, 2: a " +
                    "karambwan, 3: both in one tick (open below max hitpoints with the eat clock ready). move 1: the chamber's nearest corner, 2: the " +
                    "tile 5 away from the boss on the line through this player (held inside the chamber), 3: under the boss (its south-west tile), " +
                    "4: the door's tile where the fight starts; a move breaks an attack off (the weapon and prayers still go on, nothing goes out)."
                else "act is one integer per head, applied in the order: the attack's weapon, food, potion, the overhead, the boost, the special bar, a move, " +
                    "the attack. attack 1: wield the kit's main set (where not worn: the whip and defender, or the rune crossbow, its bolts and the shield) " +
                    "and attack the target with the bar off; attack 2: wield the special's weapon (the Bandos godsword, or the dark bow and its arrows) and " +
                    "attack the target with its special (open with the energy it costs, the weapon carried and a slot for the shield it takes off). " +
                    (if (pvm) "target 1-5: the boss, the four others the npcs entry names " else "target 1-4: the boss, its melee, magic, ranged bodyguard ") +
                    "(each open while it is alive and the kit can hit it: melee does not reach Kree'arra's flyers); an attack already on that target goes on, on another it switches. Dependency: target is 0 when attack is 0, and " +
                    "only then; attack 0 leaves what is under way as it is. prayer 1-3: protect from magic, missiles, melee on (the book puts the other " +
                    "overheads off), 4: every overhead off, 0: as it is. boost 1: the kit's boost prayer on (Piety, Eagle Eye), 2: off. potion 1-8: a dose " +
                    "of super attack, super strength, super defence, prayer potion, Saradomin brew, super restore, ranging potion, super antipoison, the " +
                    "emptiest first (open when the kit carries it, it would raise something or cure the poison, and the drink clock allows). food 1: a " +
                    "shark, 2: a karambwan, 3: both in one tick (open below max hitpoints with the eat clock ready). move 1: the chamber's nearest corner, " +
                    "2: the tile 5 away from the boss on the line through this player (held inside the chamber), 3: under the boss (its south-west tile), " +
                    "4: the door's tile where the fight starts; a move breaks an attack off (the weapon and prayers still go on, nothing goes out)." +
                    (if (trip) " familiar 1: the familiar's scroll special (the unicorn stallion's Healing Aura on this player, open when it would heal; " +
                        "the steel titan's Steel of Legends at its fight, open with a fight to fire into and no charge waiting; the war tortoise's Testudo, " +
                        "open while Defence is under 9 over its level; each with the special " +
                        "points and a scroll there and the familiar within 15 tiles), 2: summon the spare pouch (open with no familiar out " +
                        "and the points it costs), 3-${2 + STOCK.size}: withdraw one ${STOCK.joinToString { it.name }} from the beast of burden (open " +
                        "when it carries one, stands near and a slot is free). inventory 1: drop an empty vial, 2: take the nearest supply the kit uses " +
                        "from the floor (walks there: it breaks an attack off), 3: take the most valuable other item from the floor (each open with a " +
                        "slot free). Applied after the potion and before the overhead." else "") +
                    (if (hour) " leave 1: leave the room for the bank (open with a kit left there): the way out, the bank and the way back in are " +
                        "charged to the hour as the hour entry's leg_ticks says, and the next trip starts at the door on a new kit." +
                        (if (seat) " A death costs the coins it loses (Boss.lostPrice); the risk entry shows them." else "") else if (seat)
                        " leave 1: teleport out (a standard spellbook teleport: gone $TELEPORT_TICKS ticks after the cast, hits on their way " +
                        "landing meanwhile, nothing else done then): the trip ends there with its kills and no death (info.fight.teleported). " +
                        "A death costs the coins it loses (DeathTask's lost items at guide prices), as kills of the boss's mean drop on top " +
                        "of the death's own: in full up to $SOFT_LOST, log-compressed past it (Boss.lostPrice); the risk entry shows it." else "") +
                    (if (seat) " tile 1-8 (R30): a step to the tile next to this player toward north, north-east, east, south-east, south, " +
                        "south-west, west, north-west (open where the step is, when env_reset's tiles asks for the head; shut otherwise), " +
                        "taken as a move is when move is 0, and like one it breaks an attack off; the terrain entry shows the ground." else "") +
                    (if (team) " " + Team.ACTIONS_DOC else "")),
            "masks" to heads.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) },
        )

        /** The floats and mask bytes one step carries (Env.packAll). */
        val sizes: Pair<Int, Int> get() = (obs.sumOf { it.n } + privileged.n) to heads.values.sum()
    }

    val BOSS_LAYOUT = Layout(SPACE, false)
    val GWD_LAYOUT = Layout(GWD_SPACE, true)
    val PVM_LAYOUT = Layout(PVM_SPACE, true, pvm = true)
    /** boss_pvm as boss-pvm-1 trained on it (five bosses): its checkpoints play trips here (boss_pvm1). */
    val PVM1_LAYOUT = Layout(PVM1_SPACE, true, pvm = true, five = true)
    /** boss_pvm1's with a familiar and the pack's upkeep (boss_trip). */
    val TRIP_LAYOUT = Layout(TRIP_SPACE, true, pvm = true, five = true, trip = true)
    /** boss_trip's with the leave head and the hour entry (boss_hour). */
    val HOUR_LAYOUT = Layout(HOUR_SPACE, true, pvm = true, five = true, trip = true, hour = true)
    /** boss_trip's with a leave head (a teleport) and a risk entry after its others (boss_seat). */
    val SEAT_LAYOUT = Layout(SEAT_SPACE, true, pvm = true, five = true, trip = true, seat = true)
    /** boss_hour's with boss_seat's risk entry after its others (boss_seat_hour): its leave the hour's, its death priced whole. */
    val SEAT_HOUR_LAYOUT = Layout(SEAT_HOUR_SPACE, true, pvm = true, five = true, trip = true, hour = true, seat = true, more = HOUR_MORE)
    fun layout(space: String) = when (space) { GWD_SPACE -> GWD_LAYOUT; PVM_SPACE -> PVM_LAYOUT; PVM1_SPACE -> PVM1_LAYOUT; TRIP_SPACE -> TRIP_LAYOUT; HOUR_SPACE -> HOUR_LAYOUT; SEAT_SPACE -> SEAT_LAYOUT; SEAT_HOUR_SPACE -> SEAT_HOUR_LAYOUT; Team.SPACE -> Team.LAYOUT; else -> BOSS_LAYOUT }

    // boss_graardor's names, as the tests and Space read them
    val HEADS: Map<String, Int> get() = BOSS_LAYOUT.heads
    fun contract(): Map<String, Any?> = BOSS_LAYOUT.contract()
    val sizes: Pair<Int, Int> get() = BOSS_LAYOUT.sizes
    val KIT = BANDOS.text

    private fun desc(g: General) = "${g.doc} in ${if (g in GENERALS) (if (g === GRAARDOR) "his " else if (g === ZILYANA) "her " else "its ") else if (g === KQ || g === MOLE) "her " else "the "}" +
        "${g.where}, at full health and run by their own AI, one player against them: ${g.kit.text} " +
        "The fight starts inside the ${g.door}. Ends at the boss's death (${if (g.kings > 1) "each king's once; " else ""}success), this player's death, or $BUDGET ticks. Pays $KILL for the kill, $DAMAGE x the " +
        "share of the boss's hitpoints taken off (shaping), $DEATH for dying, $SUPPLY a piece of food or potion dose used, ${"%.4f".format(TIME)} a tick " +
        "(info.parts has each term a step). In a ${g.area} play-area world each player fights in its own copy of the ${if (g in GENERALS) "chamber" else "place"}."

    val task = Episodes.Task(TASK, "General Graardor and his three sergeants (Strongstack melee, Steelwill magic, Grimspike ranged) in his " +
        "chamber in the God Wars Dungeon, at full health and run by their own AI, one player against them: $KIT The fight starts by the " +
        "chamber's door. Ends at the boss's death (success), this player's death, or $BUDGET ticks. Pays $KILL for the kill, $DAMAGE x the " +
        "share of the boss's hitpoints taken off (shaping), $DEATH for dying, $SUPPLY a piece of food or potion dose used, ${"%.4f".format(TIME)} a tick " +
        "(info.parts has each term a step). In a gwd-bandos play-area world each player fights in its own copy of the chamber. The space is `boss` (macro heads, a dependency).",
        START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SPACE)

    private fun single(g: General, space: String = GWD_SPACE) = Episodes.Task(g.task, desc(g) + " The space is `$space` (macro heads, a dependency; its `general` entry names the boss).",
        g.start, 16, BUDGET, g.kit.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = space)

    /** The generals' tasks in the God Wars space: one a general (Graardor's own stays boss_graardor in `boss`), and boss_gwd. */
    val gwdTasks: List<Episodes.Task> = listOf(ZILYANA, KREEARRA, KRIL).map(::single) + Episodes.Task(GWD_TASK,
        "One of the God Wars Dungeon's four generals, drawn each episode (env_reset's `general` fixes one, kept over restarts): each with its three " +
            "bodyguards in its chamber at full health and run by their own AI, one player against them, in the kit for that general (the `general` " +
            "entry names the boss, its styles and the kit's): " + GENERALS.joinToString(" ") { "${it.title}: ${it.doc}; ${it.kit.text}" } +
            " The fight starts inside the drawn chamber's door. Ends at the boss's death (success), this player's death, or $BUDGET ticks. Pays $KILL for " +
            "the kill, $DAMAGE x the share of the boss's hitpoints taken off (shaping), $DEATH for dying, $SUPPLY a piece of food or potion dose used, " +
            "${"%.4f".format(TIME)} a tick (info.parts has each term a step; info.fight.general names the boss). In a play-area world holding the four " +
            "chambers (gwd-bandos, gwd-saradomin, gwd-armadyl, gwd-zamorak) each player fights in its own copy of the drawn one. The space is `boss_gwd`.",
        START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = GWD_SPACE)

    /** The PvM generalist's tasks: boss_kq, boss_dks, boss_mole and boss_chaos, each boss alone, and boss_pvm,
     *  which draws one of the eight bosses each episode, all in `boss_pvm`; boss_kbd and boss_corp (the fast
     *  path's ports: their `general` one-hot is all zeros, the entry names the eight; their styles and NPC slots name them),
     *  each alone in the same space. */
    val pvmTasks: List<Episodes.Task> = listOf(KQ, DKS, MOLE, CHAOS, KBD, CORP).map { single(it, PVM_SPACE) } + Episodes.Task(PVM_TASK,
        "One of eight bosses, drawn each episode (env_reset's `general` fixes one, kept over restarts): the God Wars Dungeon's four generals, each with " +
            "its three bodyguards in its chamber, the Kalphite Queen with the four Kalphite Guardians in her lair, the three Dagannoth Kings together in " +
            "theirs, the Giant Mole in hers and the Chaos Elemental in the deep Wilderness, at full health and run by their own " +
            "AI, one player against them, in the kit for that boss (the `general` entry names the boss, its styles and the kit's): " +
            BOSSES.joinToString(" ") { "${it.title}: ${it.doc}; ${it.kit.text}" } + " The fight starts inside the drawn chamber's door (the Queen's: the " +
            "foot of the tunnel into her lair; the kings': the foot of the ladder; the Mole's: by her central hole). Ends at the boss's death (the " +
            "Queen's second; each Dagannoth King's once; success), this player's death, or $BUDGET ticks. Pays $KILL " +
            "for the kill, $DAMAGE x the share of the boss's hitpoints taken off (over all its forms and kings; shaping), $DEATH for dying, $SUPPLY a piece of food " +
            "or potion dose used, ${"%.4f".format(TIME)} a tick (info.parts has each term a step; info.fight.general names the boss). In a play-area world " +
            "holding the eight (gwd-bandos, gwd-saradomin, gwd-armadyl, gwd-zamorak, kq-lair, dk-lair, mole-lair, chaos-elemental) each player fights in " +
            "its own copy of the drawn one. The space is `boss_pvm`: boss_gwd's with eight bosses, five NPCs a fight, what a swing is (a special, an area " +
            "attack, through prayer, its max hit), whom each NPC's prayers protect from, and whose death the kill still needs.",
        START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = PVM_SPACE) +
        Episodes.Task(PVM1_TASK, "boss_pvm as boss-pvm-1 trained on it: one of five bosses drawn each episode, the God Wars Dungeon's four generals " +
            "and the Kalphite Queen, as boss_pvm has them; the space is `boss_pvm1` (boss_pvm's with the five in its `general` entry and no " +
            "kill_needed column), kept so boss-pvm-1's checkpoints play (a trip: env_reset's trip).",
            START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = PVM1_SPACE) +
        Episodes.Task(TRIP_TASK, "boss_pvm1's five bosses and kits (the God Wars Dungeon's four generals and the Kalphite Queen, one drawn each " +
            "episode) with a 2009 tripper's familiar, one of the first three drawn each episode (env_reset's `familiar` fixes any of them, or none): " + SUMMONS.joinToString(" ") { it.text } +
            " The kit gives up a shark for each item the familiar brings into the pack. Its scroll special, a summon from the spare pouch and " +
            "withdrawals are the familiar head; dropping empty vials and taking supplies or loot from the floor (the bosses and their bodyguards " +
            "drop as the game's drop tables have them) the inventory head. Pays as boss_pvm1, a scroll used counting as a supply. Meant for trips " +
            "(env_reset's trip). The space is `boss_trip`: boss_pvm1's with those two heads and a `familiar` entry after its others.",
            START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = TRIP_SPACE) +
        Episodes.Task(HOUR_TASK, "A game hour ($HOUR ticks) of General Graardor or K'ril Tsutsaroth (one drawn each episode; env_reset's `general` fixes " +
            "one) from a bank, as boss_trip's trips: a kit and its familiar (drawn as boss_trip draws it) from the bank, the way to the boss's door, " +
            "the fight on that kit, and when this player leaves (the leave head) or dies, the way back to the bank, a new kit from what it still holds " +
            "and the way in again, each leg's game ticks charged to the hour as rs_rl.route timed them on a world with the whole map (env_reset's " +
            "`legs` sets them, and the bank's kits). Ends when the hour is out, or at a death with no kit left. Pays as boss_trip. The space is " +
            "`boss_hour`: boss_trip's with a leave head and an `hour` entry after its others.",
            START, 16, HOUR, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = HOUR_SPACE) +
        Episodes.Task(SEAT_TASK, "boss_trip's trips as a seat on a person's own character plays them, nothing scripted around the policy: it eats, " +
            "prays and leaves by its own heads. The leave head casts a standard teleport, the risk entry shows what a death now would lose, " +
            "and a death costs those coins (Boss.lostPrice). Meant for trips (env_reset's trip) on seat-like characters (env_reset's account). " +
            "The space is `boss_seat`: boss_trip's with a leave head and a `risk` entry after its others.",
            START, 16, BUDGET, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SEAT_SPACE) +
        Episodes.Task(SEAT_HOUR_TASK, "boss_hour's game hour from a bank (the four God Wars generals, the Kalphite Queen, the Dagannoth Kings, the " +
            "Giant Mole, the Chaos Elemental, the King Black Dragon and the Corporeal Beast, each by its own way in) " +
            "on a seat-like character, nothing " +
            "scripted around the policy: a leave is the way back to the bank, a new kit and the way in, charged to the hour; a death costs " +
            "the coins it loses (Boss.lostPrice), which the risk entry shows. The space is `boss_seat_hour`: boss_hour's with a `risk` entry " +
            "after its others.",
            START, 16, HOUR, BANDOS.fixture, success = { _, _ -> false }, failure = { false }, reward = { _, _, _ -> 0.0 }, spaceName = SEAT_HOUR_SPACE)

    /** A task's kit text for the contract. */
    fun kitText(task: Episodes.Task): String = if (generals(task).size > 1) generals(task).joinToString(" ") { "${it.title}: ${it.kit.text}" } else generals(task)[0].kit.text

    // ---- the fight ----

    private const val FIGHT = "rl:boss"
    private const val DEAD = "rl:boss-dead"
    private const val SWING = "rl:boss-swing" // on an NPC: its last swing at the player
    private const val INCOMING = "rl:boss-incoming" // on the player: the swings whose hits are still on their way
    /** on the player: the step's swings at it by source, style and the overhead at the swing ("graardor:melee:prayed"), each
     *  [hit, swings] as it goes out (info.taken_by, a step's: where a trip's hitpoints go) */
    private const val TAKEN_BY = "rl:boss-taken-by"
    private const val PRAYED = "rl:boss-prayed" // on the player: the step's prayer correctness, the fight's weight protected and in all
    private const val SCALE = "rl:boss-hit-scale" // on the player: a curriculum's share of each hit at it
    private const val SEAT = "rl:boss-seat" // on the player: seated in its own kit on a world of people (env_seat): its death is the game's

    /** A swing of a chamber NPC at the player as it goes out: tick, style (0 melee, 1 ranged, 2 magic), the tick it
     *  lands, its damage as rolled (after the player's protection); a special, an area attack, through protection prayers,
     *  its attacker's max hit in that style (boss_pvm's swing columns: Layout.swingCols). */
    class Swing(val tick: Int, val style: Int, val lands: Int, val damage: Int, val special: Boolean = false, val area: Boolean = false,
                val through: Boolean = false, val max: Int = 0)

    /** One episode's fight, on [Episodes.Episode.fight]: [g]'s, in the chamber whose door is [at], in [kit] (the general's,
     *  or a seated player's own: [own]). */
    class Fight(val g: General = GRAARDOR, at: Location = g.start, val kit: Kit = g.kit) {
        /** where this fight's chamber lies from the real one (0, 0 there; a copy's offset) */
        val dx = at.x - g.start.x; val dy = at.y - g.start.y
        val chamber = chamberAt(g, at)
        val start: Location = g.start.transform(dx, dy, 0)
        /** the boss and the others in its room ([General.minions]' order) */
        val npcs = arrayOfNulls<NPC>(1 + g.minions.size)
        /** hitpoints each NPC had at the last step (dealt damage is their fall) */
        val hp = IntArray(npcs.size)
        /** the boss's form ([General.forms]): the fight is won when the last dies */
        var form = 0
        /** the kings ([General.kings] > 1) down once this fight: the fight is won when all are */
        val downed = BooleanArray(npcs.size)
        /** a trip's kills so far; after one, the boss is waiting to respawn (no kill counted until it stands again) */
        var kills = 0
        var respawning = false
        /** whether NPC [i]'s death is still needed for the kill */
        fun needed(i: Int) = i < g.kings && !downed[i]
        var dealtBoss = 0; var taken = 0; var minionKills = 0
        /** Rooms: the chamber is shared ([shared]), and [own] is the boss's damage this player dealt (its impact log,
         *  [ownLast] the log's count at the last step, boss by boss (a staged fight's each count): a new boss starts its log over) */
        var shared = false; var own = 0; val ownLast = IntArray(8)
        var food = 0; var doses = 0
        var reattack: NPC? = null
        /** The second set is the one the attack head's main option wields (a switch run's set head) */
        var second = false
        var respec = false
        /** the sergeants a curriculum's start took out: not looked for again */
        val gone = BooleanArray(npcs.size)
        /** the tick the last step ended on */
        var since = GameWorld.ticks
        /** food and doses eaten and drunk this fight (a trip: the whole trip), the supplies a kill reads */
        var ateAll = 0; var drankAll = 0
        /** boss_trip: the trip's familiar, the food and doses this step's withdrawals added (not eaten), and the trip's
         *  scrolls carried, withdrawals, items taken from the floor (asked for), hitpoints healed; the step's own */
        var summon: Summon? = null
        var gainFood = 0; var gainDoses = 0
        var scrolls = 0; var scrollsUsed = 0
        var withdrew = 0; var took = 0; var healed = 0
        var stepWithdrew = 0; var stepTook = 0; var stepHealed = 0
        /** boss_hour: the kits the bank still holds, trips begun, how many ended by leaving and by dying, the ticks the
         *  legs outside the fight cost the hour, and a leave asked for this step */
        var kitsLeft = 0; var trips = 0; var leaves = 0; var deaths = 0; var legTicks = 0
        /** boss_trip: the tick the leave head's teleport takes the player out (-1: none cast); a live seat's: the tick it was cast */
        var teleportAt = -1
        /** a person's own character seated through env_seat (Episode.seat): its leave is its own teleport ([WayOut]), the
         *  way the leave head takes now ([way]: null, the head shut), the ways the place refused, and the way it left by */
        var live = false; var way: WayOut.Way? = null; val barred = HashSet<String>(); var leftBy: String? = null
        /** a character's own (env_reset's account): its levels, worn gear and pack as the hour started, what each restock
         *  lays out again (null: the general's kit) */
        var loadout: Map<String, Any?>? = null
        /** boss_hour: the spares the bank holds of each gear piece (Legs.spares at the start), and what deaths lost (gp, Item.value) */
        val spares = HashMap<Int, Int>(); var gpLost = 0L
        var leaving = false
        /** env_reset's tiles: the tile head open */
        var tiles = false
        /** a one-life fight's seat that died in it (Team.Stage.oneLife): outside, every head shut, until the fight ends */
        var benched = false
        /** a team fight's seat stood as its fight was won (env_reset's carry) */
        var won = false
        /** A staged fight's instance (its [Team.Stage]'s own: the King's lair, the Six's fight). */
        var stage: Any? = null
    }

    private fun style(s: CombatStyle?) = when (s) { CombatStyle.RANGE -> 1; CombatStyle.MAGIC -> 2; else -> 0 }

    /** A chamber NPC's swing at a player in a boss fight, as it goes out (CombatPulse.swing, after the battle state's
     *  prayers): kept on the NPC (what the player sees it do) and on the player (the hit on its way). A curriculum's start
     *  scales its hit here ([SCALE]). Its prayer correctness, Naton1's term for a boss: + when the player's overhead
     *  protects from its style, - when not, weighed by the attacker's max hit in that style / 99 (the boss's melee counts
     *  for more than a sergeant's), summed over the step ([PRAYED]: info.shape.protected) and over the fight. The style is
     *  the player's own state's (Kree'arra rolls ranged or magic for each target of one swing). A swing through protection
     *  prayers (K'ril's slam, which comes only at a player praying melee) is in neither: no overhead meets it. */
    @JvmStatic fun swung(e: Entity?, v: Entity?, state: BattleState, delay: Int) {
        if (e is Player && state.spell != null && e.getAttribute(FIGHT, false)) CASTS[min(9, state.targets?.size ?: 1)]++
        if (e !is NPC || v !is Player || !v.getAttribute(FIGHT, false)) return
        val mine = state.targets?.firstOrNull { it?.victim === v } ?: state
        val scale = v.getAttribute(SCALE, 1.0)
        if (scale < 1.0) {
            if (mine.estimatedHit > 0) mine.estimatedHit = (mine.estimatedHit * scale).toInt()
            if (mine.secondaryHit > 0) mine.secondaryHit = (mine.secondaryHit * scale).toInt()
        }
        val cs = mine.style ?: state.style ?: CombatStyle.MELEE
        // what kind of swing it is, as its handler made it: K'ril's slam through protect from melee (its handler's last swing,
        // this one), Kree'arra's knock-back (his ranged at the whole chamber pushes a target a tile back 8 times in 10; his
        // magic does not: the 2009 wiki's Kree'arra page, GWDKreeArraSwingHandler), the Chaos Elemental's teleport and
        // disarm (its magic specials), an attack at every player in reach (the handler's targets; the Queen's magic leaps from
        // player to player as it lands)
        val slam = e.id == KRIL.boss && (e.getSwingHandler(false) as? content.area.trollheim.GWDTsutsarothSwingHandler)?.isSpecial == true
        val chaos = e.id == CHAOS.boss && (e.getSwingHandler(false) as? content.area.wilderness.ChaosElementalNPC.ChaosCombatHandler)?.isSpecial == true
        val boss = ALL.firstOrNull { e.id in it.killIds }
        val area = boss != null && cs in boss.areaStyles
        val calc = cs.swingHandler.calculateHit(e, v, 1.0)
        val most = min((calc * (if (slam) 1.08 else 1.0)).toInt(), boss?.caps?.get(cs) ?: Int.MAX_VALUE)
        val hit = max(0, mine.estimatedHit) + max(0, mine.secondaryHit)
        // the King Black Dragon's breaths go out as ranged, but only protect from magic meets them (calculateDragonfireMaxHit)
        val overhead = if (e.id == KBD.boss && cs == CombatStyle.RANGE) PrayerType.PROTECT_FROM_MAGIC else cs.protectionPrayer
        // a swing whose overhead counts as it lands (Graardor's slam: e.isIgnoreProtection at the swing) is scored by [landed]
        if (!e.isIgnoreProtection(cs)) account(e, v, cs, hit, if (slam) null else v.prayer.get(overhead), most)
        val sw = Swing(GameWorld.ticks, style(cs), GameWorld.ticks + delay, hit,
            special = slam || chaos || (e.id == KREEARRA.boss && cs == CombatStyle.RANGE), area = area, through = slam, max = most)
        e.setAttribute(SWING, sw)
        v.getAttribute<MutableList<Swing>?>(INCOMING, null)?.add(sw) ?: v.setAttribute(INCOMING, mutableListOf(sw))
    }

    /** A hit a staged boss rolls outside the combat pulse (content.boss.BossHits: the King's specials, the Six's) as it goes
     *  out at [v]: seen as a swing is, a special; one of no style (a marked tile's burst, a spear) is on its way to the player
     *  alone, through every prayer. */
    internal fun struck(e: NPC, v: Player, cs: CombatStyle?, hit: Int, delay: Int, most: Int) {
        if (!v.getAttribute(FIGHT, false)) return
        if (cs != null) account(e, v, cs, hit, v.prayer.get(cs.protectionPrayer), most)
        val sw = Swing(GameWorld.ticks, style(cs), GameWorld.ticks + delay, hit, special = true, through = cs == null, max = most)
        if (cs != null) e.setAttribute(SWING, sw)
        v.getAttribute<MutableList<Swing>?>(INCOMING, null)?.add(sw) ?: v.setAttribute(INCOMING, mutableListOf(sw))
    }

    /** A swing at [v] into the fight's prayer correctness ([PRAYED], weighed by [most] / 99) and its damage split ([TAKEN_BY]):
     *  [prayed] whether the overhead met it, null for one through protection prayers (in neither). */
    private fun account(e: NPC, v: Player, cs: CombatStyle, hit: Int, prayed: Boolean?, most: Int) {
        if (prayed != null) {
            val w = most / 99.0
            val pr = v.getAttribute<DoubleArray?>(PRAYED, null) ?: DoubleArray(3).also { v.setAttribute(PRAYED, it) }
            pr[0] += if (prayed) w else -w; if (prayed) pr[1] += w; pr[2] += w
        }
        val boss = ALL.firstOrNull { e.id in it.killIds }
        val who = if (boss != null && boss.kings == 1) boss.key else e.name.lowercase().replace(' ', '_')
        val key = "$who:${listOf("melee", "ranged", "magic")[style(cs)]}:${when (prayed) { null -> "through"; true -> "prayed"; false -> "unprayed" }}"
        val by = v.getAttribute<HashMap<String, IntArray>?>(TAKEN_BY, null) ?: HashMap<String, IntArray>().also { v.setAttribute(TAKEN_BY, it) }
        by.getOrPut(key) { IntArray(2) }.let { it[0] += hit; it[1]++ }
    }

    /** A swing whose overhead counts as it lands (Graardor's slam), as it lands on [v]: scored then, with the overhead on then. */
    @JvmStatic fun landed(e: Entity?, v: Entity?, cs: CombatStyle, hit: Int, prayed: Boolean) {
        if (e !is NPC || v !is Player || !v.getAttribute(FIGHT, false)) return
        account(e, v, cs, hit, prayed, e.getAttribute<Swing?>(SWING, null)?.max ?: hit)
    }

    private fun incoming(p: Player): List<Swing> {
        val all = p.getAttribute<MutableList<Swing>?>(INCOMING, null) ?: return emptyList()
        all.removeAll { it.lands < GameWorld.ticks }
        return all.sortedBy { it.lands }
    }

    fun dead(p: Player) = p.getAttribute<Int?>(DEAD, null) != null

    /** The chambers' death rule for an RL fight: the player falls at 0 hitpoints with no death sequence, and the chamber's
     *  NPCs stop attacking it. Any other death in a chamber is the game's own. */
    object Chamber : MapZone("rl boss chamber", true) {
        override fun configure() { for (g in ALL) register(g.floor) } // a copy's: [anchor]
        override fun startDeath(e: Entity, killer: Entity?): Boolean {
            if (e !is Player || !e.getAttribute(FIGHT, false) || e.getAttribute(SEAT, false)) return true
            if (!dead(e)) e.setAttribute(DEAD, GameWorld.ticks)
            e.properties.combatPulse.stop(); e.pulseManager.clear()
            for (n in RegionManager.getLocalNPCs(e.location, 20)) if (n.properties.combatPulse.getVictim() === e) n.properties.combatPulse.stop()
            return false
        }
    }

    private var zoned = false
    /** Registers [Chamber] once (a lean world has no class scan to find it). */
    fun zone() { if (!zoned) { ZoneBuilder.configure(Chamber); zoned = true } }

    /** Each general's chamber spawns from npc_spawns.json, in its order. */
    private val spawns: Map<General, List<NPCSpawner.Spawn>> by lazy { val all = NPCSpawner.spawns(); ALL.associateWith { g -> all.filter { g.floor.insideBorder(it.location) } } }

    private fun shift(b: ZoneBorders, dx: Int, dy: Int, z: Int) = ZoneBorders(b.southWestX + dx, b.southWestY + dy, b.northEastX + dx, b.northEastY + dy, z, true)

    /** [g]'s chamber of the fight whose door is [at]: the real one, or a copy's moved by its offset. */
    fun chamberAt(g: General, at: Location): ZoneBorders = if (at.x == g.start.x && at.y == g.start.y) g.chamber else shift(g.chamber, at.x - g.start.x, at.y - g.start.y, g.start.z)

    /** Whether this world gives each agent its own copy of [g]'s chamber: a play-area world holding its area. */
    fun copies(g: General = GRAARDOR): Boolean = g.stage != null || PlayArea.on && g.area in PlayArea.names && PlayArea.registry[g.area]!!.copies

    /** The copies made so far, by their fight's start. */
    private val copies = HashMap<Location, PlayArea.Copy>()
    private val generalAt = HashMap<Location, General>()
    /** Each copy's room (anchor's [i]), by its fight's start. */
    private val roomAt = HashMap<Location, Int>()

    /** Where the set's [i]th agent starts a fight with [g] (game thread): the door of its own copy of the chamber (made on
     *  first ask, with its boss, bodyguards and death rule), or the real chamber's door in a world without copies. */
    fun anchor(i: Int, g: General = GRAARDOR): Location {
        g.stage?.let { return it.outside } // a staged fight is entered from outside (Boss.begin): its instance is its team's
        if (!copies(g)) return g.start
        val c = PlayArea.copy(g.area, i)
        val at = c.at(g.start)
        if (copies.put(at, c) == null) { zone(); Chamber.register(shift(g.chamber, c.dx, c.dy, g.start.z)); generalAt[at] = g; roomAt[at] = i }
        return at
    }

    /** Every chamber the set's [i]th agent of [task] may fight in, made now (before the seed: making a copy makes its NPCs). */
    fun anchors(task: Episodes.Task, i: Int) { for (g in generals(task)) anchor(i, g) }

    /** The general a new episode of [task] fights (game thread, from the world's generator when it draws): env_reset's
     *  `general` where given, the task's own, or boss_gwd's draw. */
    fun draw(task: Episodes.Task, params: Map<String, Any?>, rng: java.util.Random = core.tools.RandomFunction.RANDOM): General {
        val gs = generals(task)
        (params["general"] as? String)?.let { k -> return gs.firstOrNull { it.key == k } ?: throw IllegalArgumentException("general: one of ${gs.joinToString { it.key }}") }
        return if (gs.size == 1) gs[0] else gs[rng.nextInt(gs.size)]
    }

    /** [g]'s fixture at the door [at], in the kit [params] (env_reset's) pick. */
    fun fixture(g: General, at: Location, account: Account? = null, params: Map<String, Any?> = emptyMap()): Map<String, Any?> =
        kit(g, params).let { k -> (account?.let { fixture(k, it) } ?: k.fixture) + mapOf("x" to at.x, "y" to at.y, "z" to at.z) +
            (g.stage?.quests?.takeIf { it.isNotEmpty() }?.let { mapOf("quests" to ((k.fixture["quests"] as? Map<*, *>) ?: emptyMap<Any, Any>()) + it) } ?: emptyMap()) }

    private fun remove(n: NPC) { n.isRespawn = false; n.clear(); Repository.npcs.remove(n); Repository.removeRenderableNPC(n) }

    private fun clearDrops(chamber: ZoneBorders) {
        for (g in GroundItemManager.getItems().toTypedArray()) if (chamber.insideBorder(g.location)) {
            GroundItemManager.getItems().remove(g); RegionManager.getRegionChunk(g.location).remove(g)
        }
    }

    /** Every chamber's NPCs out of the world for good (game thread), but those a copy keeps (PlayArea.clearCopies removes
     *  them): those standing in a real chamber and the bosses' and their bodyguards' ids wherever they are (the bodyguards
     *  are made by the boss's init, not by a spawn, so an area reset that removes spawns leaves them behind), and the drops
     *  on every chamber's floor; of the generals [gs] (the set's tasks'). The rooms [keep] (another set's, Env's keys) and
     *  their players [players] stand as they are. */
    fun clearChamber(gs: List<General> = listOf(GRAARDOR), keep: Set<Int> = emptySet(), players: Set<String> = emptySet()) {
        val kept = copies.values.flatMapTo(HashSet()) { it.npcs }
        val held = held(keep)
        for (n in Repository.npcs.toTypedArray()) if (n !in kept && n.location.regionId !in held && gs.any { g -> n.id in g.ids || g.floor.insideBorder(n.location) }) remove(n)
        for (g in gs) clearDrops(g.floor)
        for (g in gs) g.stage?.reset(keep, players)
        for ((at, c) in copies) { val g = generalAt[at]!!; if (g in gs && roomAt[at] !in keep) clearDrops(shift(g.chamber, c.dx, c.dy, g.start.z)) }
    }

    /** The regions of the rooms [keep]: their chambers' copies and their staged fights' instances. */
    fun held(keep: Set<Int>): Set<Int> = if (keep.isEmpty()) emptySet() else
        copies.keys.filter { roomAt[it] in keep }.flatMapTo(HashSet()) { chamberAt(generalAt[it]!!, it).getRegionIds() } +
            Team.GENERALS.mapNotNull { it.stage }.flatMap { it.held(keep) }

    /** The chamber of the fight with [g] that starts at [at] as the world loaded it: cleared, its spawns made again (the
     *  boss's init makes its bodyguards); in a copy, only that copy's. */
    fun resetChamber(at: Location = START, g: General = GRAARDOR) {
        if (g.stage != null) return // its instance ends with its last player (Boss.clear) and is made anew on entry
        val c = copies[at]
        if (c == null) {
            if (g === GRAARDOR) clearChamber()
            else for (n in Repository.npcs.toTypedArray()) if (n.id in g.ids || g.floor.insideBorder(n.location)) remove(n)
            clearDrops(g.floor)
            for (s in spawns[g]!!) s.spawn()
        }
        else {
            val chamber = shift(g.chamber, c.dx, c.dy, g.start.z)
            val region = chamber.getRegionIds()
            for (n in Repository.npcs.toTypedArray()) if (n !in c.npcs && n.location.regionId in region && (n.id in g.ids || chamber.insideBorder(n.location))) remove(n)
            clearDrops(chamber)
            PlayArea.repopulate(c)
        }
        Repository.RENDERABLE_NPCS.sortWith(compareBy { it.index })
    }

    /** [p] out of any fight, as a new episode's fixture wants it (Duel.clear's kind). */
    fun clear(p: Player) {
        p.properties.combatPulse.stop()
        p.impactHandler.impactQueue.clear()
        // who hurt it: the game clears these at a death, which a chamber's death rule skips, so they held every boss and
        // bodyguard of every fight (the boss worlds' heap leak: 61 KB a tick at 192 agents, out of 3 GB by tick ~33k)
        p.impactHandler.npcImpactLog.clear(); p.impactHandler.playerImpactLog.clear()
        p.pulseManager.clear()
        p.walkingQueue.reset()
        p.fullRestore()
        p.equipment.clear()
        p.prayer.reset()
        if (p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
        for (c in listOf(Clocks.NEXT_EAT, Clocks.NEXT_CONSUME, Clocks.NEXT_DRINK, Clocks.NEXT_ATTACK)) p.clocks[c] = 0
        p.properties.combatPulse.setNextAttack(0)
        p.removeAttribute("combat-attacker"); p.removeAttribute("combat-time")
        if (isPoisoned(p)) core.api.removeTimer<core.game.system.timer.impl.Poison>(p)
        for (k in listOf(DEAD, INCOMING, FIGHT, PRAYED, SCALE, TAKEN_BY)) p.removeAttribute(k)
        Team.clear(p)
        dismiss(p)
    }

    /** env_reset's walk_back: the tick each member of a party that died or left is back at the door (its legs: a death's way to
     *  the bank or the way out, the bank, the way in); till then it stands [OUTSIDE], every head shut (Fight.benched). */
    private val away = HashMap<String, Int>()
    private val OUTSIDE: Location = Location.create(3222, 3218, 0)
    private fun walking(p: Player) = GameWorld.ticks < (away[p.username] ?: 0)
    /** Where [p]'s next episode stands it in the room at [at]: its door, or outside while it walks back. */
    fun place(p: Player, at: Location): Location = if (walking(p)) OUTSIDE else at
    /** Where [p] stands from [f]'s chamber's south-west corner as a view reads it: a party's member on its way back off every
     *  lair's ground at (-4096, -4096), the same wherever its room's copy lies (the kernel's OUTSIDE). */
    fun seen(f: Fight, p: Player): Pair<Int, Int> =
        if (f.benched && f.g.stage == null) -4096 to -4096 else (p.location.x - f.chamber.southWestX) to (p.location.y - f.chamber.southWestY)
    /** No seat of [players] walks back any more (a new set's world). */
    fun rested(players: List<String>) { away.keys.removeIf { k -> players.any { it.equals(k, true) || it.equals(k.replace(' ', '_'), true) } } }

    /** [p]'s levels, worn gear and pack in a fixture's terms (Fixtures.setup): what a restock lays out again. */
    private fun loadout(p: Player): Map<String, Any?> = mapOf(
        "stats" to STATS.keys.associateWith { n -> p.skills.getStaticLevel(Skills.SKILL_NAME.indexOfFirst { it.equals(n, true) }) },
        "prayerPoints" to p.skills.getStaticLevel(Skills.PRAYER), "specialEnergy" to 100,
        "worn" to (0 until 14).mapNotNull { p.equipment[it] }.map { mapOf("id" to it.id, "count" to it.amount) },
        "inventory" to p.inventory.toArray().filterNotNull().map { mapOf("id" to it.id, "count" to it.amount) })

    /** [p]'s familiar gone, what a beast of burden carries with it (its dismissal would drop it on the floor). */
    private fun dismiss(p: Player) {
        val fm = p.familiarManager
        if (!fm.hasFamiliar() || fm.hasPet()) return
        (fm.familiar as? BurdenBeast)?.container?.clear()
        fm.dismiss()
    }

    /** A trip's familiar into [f] (game thread, the fixture just landed): drawn ([drawSummon]); the pack gives up a shark for
     *  the spare pouch and one for the scrolls, a pouch summons it at the door (Summoning 99, the summon's points spent as
     *  the game spends them), and a beast of burden is loaded as at a bank. */
    private fun summon(e: Episodes.Episode, f: Fight, p: Player) {
        dismiss(p)
        val s = drawSummon(e.params) ?: return
        f.summon = s
        // a loadout's pack has the room for the spare pouch and the scrolls, and its Summoning is the familiar's level
        val brought = e.params[LOADOUT] != null
        p.skills.setStaticLevel(Skills.SUMMONING, if (brought) SummoningPouch.get(s.pouch).levelRequired else 99)
        if (!brought) repeat(s.sharks) { p.inventory.remove(Item(FOOD)) }
        if (s.scrolls > 0) p.inventory.add(Item(s.scroll, s.scrolls))
        repeat(if (brought) 1 else 2) { p.inventory.add(Item(s.pouch)) }
        p.familiarManager.summon(Item(s.pouch), false)
        if (brought) p.inventory.add(Item(s.pouch))
        val bob = p.familiarManager.familiar as? BurdenBeast
        for ((k, n) in s.stock) repeat(n) { bob?.container?.add(Item(k.ids[0])) }
        f.scrolls = Duel.count(p, s.scroll)
    }

    // ---- a seat (env_seat): a player of the world in their own kit ----

    /** The general whose chamber [p] stands in, of [task]'s. */
    fun chamberOf(p: Player, task: Episodes.Task): General? = generals(task).firstOrNull { g -> g.stage?.let { it.instance(p) != null } ?: inChamber(p, g) }

    /** The private instance of [g]'s room [p] stands in (content.boss.instances), or null: the real room. */
    fun instanceOf(p: Player, g: General) = content.boss.instances.BossInstances.of(p)?.takeIf { it.room.key == g.key }

    /** Whether [p] stands in [g]'s chamber: the real one, or a private instance's copy of it. */
    fun inChamber(p: Player, g: General): Boolean = instanceOf(p, g)?.let { g.floor.insideBorder(p.location.transform(-it.dx, -it.dy, 0)) } ?: g.floor.insideBorder(p.location)

    /** Where [p]'s fight with [g] starts: the real chamber's start, or its private instance's (a [Fight]'s anchor). */
    fun anchorOf(p: Player, g: General): Location = instanceOf(p, g)?.let { g.start.transform(it.dx, it.dy, 0) } ?: g.start

    /**
     * [p]'s own kit, read from what they wear and carry, in a kit's terms (the policy's heads click the kit's items): the
     * main set their worn weapon (with the shield, and for a bow or crossbow the ammo), the special a kit's special weapon
     * when they carry one (else a cost the bar never reaches: the head stays closed), the best boost prayer of the style
     * the player has unlocked, each potion kind's 4-dose equivalents over its variants ([VARIANTS]: a regular attack
     * potion drinks on super attack's head), every food carried by its heal, best first, on the food head (a lobster or a
     * monkfish as a shark), and the karambwans (at least 1 each: the observation divides by them).
     */
    fun own(p: Player): Kit {
        val worn = (0 until 14).mapNotNull { p.equipment[it]?.id }
        val weapon = p.equipment[3]
        val ranged = weapon?.name?.lowercase()?.contains("bow") == true
        val main = listOfNotNull(weapon?.id, p.equipment[5]?.id, if (ranged) p.equipment[13]?.id else null)
        val spec = BOSSES.map { it.kit }.firstOrNull { k -> k.special[0] != weapon?.id && has(p, k.special[0]) }
        val potions = VARIANTS.map { groups -> (groups.sumOf { Duel.doses(p, it) } + 3) / 4 }
        val eats = carriedFood(p)
        val boosts = if (ranged) listOf(PrayerType.EAGLE_EYE, PrayerType.HAWK_EYE, PrayerType.SHARP_EYE)
            else listOf(PrayerType.PIETY, PrayerType.CHIVALRY, PrayerType.ULTIMATE_STRENGTH, PrayerType.SUPERHUMAN_STRENGTH, PrayerType.BURST_OF_STRENGTH)
        val boost = boosts.firstOrNull { unlocked(p, it) } ?: boosts.last()
        // with no weapon (or no special) a kit's item stands in that they do not hold: the head's mask stays closed
        return Kit("own", ranged, main.ifEmpty { BANDOS.main }, spec?.special ?: BANDOS.special, spec?.specCost ?: 101,
            boost, potions, max(1, eats.sumOf { Duel.count(p, it) }), max(1, Duel.count(p, COMBO)), worn,
            text = "the player's own: " + worn.joinToString { Item(it).name }, eats = eats, drinks = VARIANTS)
    }

    /** An overload's doses (content.skill.herblore.Overload, 4 to 1): drunk on the super attack's head, the strongest of
     *  its kind (it boosts Attack, Strength and Defence and more, for 50 hitpoints over its first hits). */
    private val OVERLOAD = content.skill.herblore.Overload.IDS.toList()

    /** Each potion kind's variants a seat drinks on that kind's head, the strongest first ([POTION_IDS]' order). */
    private val VARIANTS: List<List<List<Int>>> = POTION_IDS.mapIndexed { k, ids -> (if (k == 0) listOf(OVERLOAD) else emptyList()) + listOf(ids) + when (k) {
        0 -> listOf(listOf(2428, 121, 123, 125), listOf(9739, 9741, 9743, 9745)) // attack potion, combat potion
        1 -> listOf(listOf(113, 115, 117, 119)) // strength potion
        2 -> listOf(listOf(2432, 133, 135, 137)) // defence potion
        5 -> listOf(listOf(2430, 127, 129, 131)) // restore potion
        7 -> listOf(listOf(5952, 5954, 5956, 5958), listOf(5943, 5945, 5947, 5949), listOf(2446, 175, 177, 179)) // antipoison++, +, plain
        else -> emptyList()
    } }

    /** The food [p] carries (karambwans aside: the combo head eats them), by what each heals them, best first. */
    private fun carriedFood(p: Player): List<Int> = p.inventory.toArray().filterNotNull().map { it.id }.distinct().mapNotNull { id ->
        if (id == COMBO) return@mapNotNull null
        val c = content.data.consumables.Consumables.getConsumableById(id)?.consumable as? core.game.consumable.Food ?: return@mapNotNull null
        c.getHealthEffectValue(p).takeIf { it > 0 }?.let { id to it }
    }.sortedByDescending { it.second }.map { it.first }

    /** Whether [p] could pray [t] now: its Prayer and Defence levels and, for Chivalry and Piety, the Knight Waves done. */
    private fun unlocked(p: Player, t: PrayerType): Boolean = p.skills.getStaticLevel(Skills.PRAYER) >= t.level &&
        (t != PrayerType.PIETY || p.skills.getStaticLevel(Skills.DEFENCE) >= 70) && (t != PrayerType.CHIVALRY || p.skills.getStaticLevel(Skills.DEFENCE) >= 65) &&
        (t != PrayerType.PIETY && t != PrayerType.CHIVALRY || content.quest.kingsransom.KnightWaves.prayersUnlocked(p, false))

    /** Why [p] in [kit] should not be seated, or null: no food at all, or no protection prayer (Protect from Magic, 37). */
    fun unsafe(p: Player, kit: Kit): String? = when {
        kit.eats.none { Duel.count(p, it) > 0 } && Duel.count(p, COMBO) == 0 -> "you carry no food the policy can eat"
        p.skills.getStaticLevel(Skills.PRAYER) < PrayerType.PROTECT_FROM_MAGIC.level -> "your Prayer is below 37: no protection prayer, and the policy fights behind one"
        else -> null
    }

    /** A live seat's teleport lands within its lock (TeleportManager's 12 ticks); past it, it did not go. */
    private const val LEAVE_TICKS = 12

    /** [f]'s way out now (a live seat's: [WayOut]), kept on it for env_seat's and the fight session's answer. */
    private fun way(p: Player, f: Fight): WayOut.Way? = WayOut.of(p, f.barred).also { f.way = it }

    /** What a live seat's leave head would take now, or that it has none ([WayOut.NONE]); null: [e]'s space has no leave head. */
    fun wayOut(e: Episodes.Episode): String? = e.fight?.takeIf { it.live && "leave" in layout(e.task.space).heads }?.let { it.way?.what ?: WayOut.NONE }

    /** Whether [p] is still in [f]'s chamber (a staged fight's instance). */
    private fun inside(p: Player, f: Fight): Boolean = f.g.stage?.let { it.instance(p) != null } ?: inChamber(p, f.g)

    /** Marks [p] as seated: a death in the chamber is the game's own, not the RL fight's fall at 0. */
    fun seat(p: Player) = p.setAttribute(SEAT, true)

    /** A seat's fight attributes off [p] (game thread): nothing else is touched, unlike [clear] (no gear off, no restore). */
    fun release(p: Player) { for (k in listOf(FIGHT, DEAD, INCOMING, PRAYED, SCALE, SEAT, TAKEN_BY)) p.removeAttribute(k) }

    /** [e]'s fight so far, in settle's info.fight terms (a seat ended before its fight was). */
    fun summary(e: Episodes.Episode, p: Player?): Map<String, Any?> {
        val f = e.fight ?: return emptyMap()
        return linkedMapOf("killed" to (f.kills > 0), "kills" to f.kills, "trip" to trip(e), "died" to false, "timeout" to true, "ticks" to e.ticks,
            "boss_left" to remaining(f), "dealt_boss" to f.dealtBoss, "taken" to f.taken, "minion_kills" to f.minionKills,
            "hitpoints_left" to p?.skills?.lifepoints, "general" to f.g.key, "food_used" to f.ateAll, "doses_used" to f.drankAll,
            // what a fight that ends on its own reports: a seat ended early (an escape, max_ticks) was missing it
            "prayed_right" to (p?.getAttribute<DoubleArray?>(PRAYED, null)?.takeIf { it[2] > 0 }?.let { it[1] / it[2] } ?: 0.0)) +
            (if (f.shared) mapOf("dealt_own" to f.own) else emptyMap())
    }

    /** Starts [e]'s fight for [p] (game thread, after the fixture has landed): its first observation. */
    fun begin(e: Episodes.Episode, p: Player, stepTicks: Int = 0): Map<String, Any?> {
        zone()
        p.removeAttribute(DEAD); p.removeAttribute(INCOMING); p.removeAttribute(PRAYED); p.removeAttribute(SCALE); p.removeAttribute(TAKEN_BY)
        p.setAttribute(FIGHT, true)
        // a new fight's monsters are as aggressive as on arrival: a restart in place keeps the player in its region, whose
        // tolerance clock (Region.isTolerated: ten minutes there) otherwise turned the Dagannoth Kings and the Kalphite
        // Guardians passive for every fight after the first ten minutes of a world
        p.location?.region?.tolerances?.put(p.name, platform.clock.GameClock.millis())
        // a seat's player keeps their own attack speed (a seat names none: taking it off put a check's player at 2009's swings)
        if (!e.seat) { if (e.attackSpeed > 0.0) p.setAttribute(platform.scaling.Scaling.ATTACK_SPEED, e.attackSpeed) else p.removeAttribute(platform.scaling.Scaling.ATTACK_SPEED); Env.runes(p, e); Env.bolts(p, e) }
        val owns = (e.params["account"] as? Account)?.owns == true // a seat-like character: its kit read as a seat's is
        // a staged team fight: into its team's instance (a new one when it has none open), the fight anchored on it; a seat
        // sits in the fight its player is in already (its group's own)
        if (e.general === Team.SIX) Team.Six.day = e.params["six_day"] as? Long
        val staged = e.general?.stage?.let { st -> if (e.seat) st.adopt(p) ?: throw IllegalStateException("${p.username} is in no ${e.general!!.title} fight") else st.enter(e.team, budget(e), p) }
            ?.also { e.anchor = it.base }
        val f = (e.general ?: GRAARDOR).let { g -> Fight(g, e.anchor, e.bossKit ?: if (owns) own(p) else kit(g, e.params)) }.also { e.fight = it; it.stage = staged }
        f.benched = if (staged != null) e.general!!.stage!!.benched(staged, p) else walking(p)
        f.tiles = e.params["tiles"] == true || staged != null // a staged fight's marked tiles are stepped off: its tile head is open
        f.shared = e.seat || ((e.params["room"] as? Int) ?: 1) > 1 || staged != null // a seat stands in a world of people: its chamber is anyone's
        f.live = e.seat
        if (owns && layout(e.task.space).hour) f.loadout = loadout(p) // before the familiar takes its share of the pack
        // a seat's player keeps their own familiar and pack; a staged fight has a familiar only where env_reset names one
        if (layout(e.task.space).trip && !e.seat && (staged == null || e.params["familiar"] != null) && e.wonFight == null) summon(e, f, p)
        e.wonFight?.let { f.summon = it.summon; f.scrolls = it.scrolls } // on into the next fight beside the familiar it has
        if (layout(e.task.space).hour) { // the hour starts at the bank: the first kit and the way in are charged
            val l = legs(e, f.g)
            f.kitsLeft = l.kits - 1; f.trips = 1; f.legTicks = if (f.benched) 0 else l.bank + l.inbound; e.ticks += f.legTicks // one walking back walks them tick by tick
            for (id in gear(f.kit)) f.spares[id] = l.spares
        }
        look(f)
        // a party's member on its way back is out of the room once its teleport has landed: no monster there stays after it,
        // and it fights nothing (a hit still on its way from the room does not draw it back in) till it comes in again
        if (f.benched && staged == null) { for (n in f.npcs) n?.properties?.combatPulse?.takeIf { it.getVictim() === p }?.stop(); p.locks.lockInteractions(1 shl 20) }
        (e.params["boss"] as? Start)?.let { start(f, p, it) }
        // what the first step counts from: each NPC's hitpoints while it stands (settle's own rule), and a boss not standing
        // (a room joined while he dies or waits to respawn) is a kill only once he stands again
        for (i in f.npcs.indices) f.hp[i] = stood(f, i)
        if (staged == null) f.npcs[0]?.let { if (!alive(it)) f.respawning = true }
        f.food = food(p, f.kit); f.doses = doses(p, f)
        return arrays(e, f, p, DoubleArray(BOSS_LAYOUT.eventCols.size).also { it[6] = stepTicks / 8.0 })
    }

    /** The chamber's NPCs, found again where one is gone (a reset made them anew), but those a curriculum took out; each
     *  once (the Queen's four guardians share an id), the boss in any of its forms. */
    private fun look(f: Fight) {
        f.g.stage?.let { it.npcs(f); return }
        if (f.npcs.indices.all { f.gone[it] || f.npcs[it]?.isActive == true }) return
        val near = RegionManager.getLocalNPCs(if (f.g === GRAARDOR) Location.create(2870 + f.dx, 5360 + f.dy, 2) else f.g.centre.transform(f.dx, f.dy, 0),
            max(16, max(f.chamber.northEastX - f.chamber.southWestX, f.chamber.northEastY - f.chamber.southWestY) / 2 + 8))
        for ((i, id) in f.g.all.withIndex()) if (!f.gone[i] && f.npcs[i]?.isActive != true)
            f.npcs[i] = near.firstOrNull { n -> (n.id == id || (i == 0 && n.id in f.g.forms)) && n.isActive && f.npcs.none { it === n } }
    }

    /** A curriculum's start [s] on [f] (game thread, the chamber just reset): the boss's hitpoints lowered, the sergeants
     *  it leaves out removed for this fight (the chamber's reset makes them again), the hit scale on the player. */
    private fun start(f: Fight, p: Player, s: Start) {
        f.npcs[0]?.let { it.skills.lifepoints = max(1, Math.round(s.bossHp * it.skills.maximumLifepoints).toInt()) }
        for (i in 1 until min(4, f.npcs.size)) if (!s.sergeants[i - 1]) { f.npcs[i]?.let(::remove); f.npcs[i] = null; f.gone[i] = true }
        if (s.hitScale < 1.0) p.setAttribute(SCALE, s.hitScale)
    }

    /** NPC [i]'s hitpoints as a step counts them: 0 while it does not stand; a staged fight's boss, what the kill still
     *  has to take off it (one not yet risen: all of them). */
    private fun stood(f: Fight, i: Int): Int = f.g.stage?.takeIf { i < f.g.kings }?.left(f, i) ?: f.npcs[i]?.takeIf { alive(it) }?.skills?.lifepoints ?: 0

    internal fun alive(n: NPC?) = n != null && n.isActive && !DeathTask.isDead(n) && n.respawnTick <= GameWorld.ticks && n.skills.lifepoints > 0

    /** food carried: the kit's (sharks, and manta rays taken from a floor), the floor's ([FLOOR_EATS]) and karambwans */
    private fun food(p: Player, kit: Kit) = edible(p, kit) + Duel.count(p, COMBO)
    /** the kit's own food carried (the observation's) */
    private fun fish(p: Player, kit: Kit) = kit.eats.sumOf { Duel.count(p, it) }
    /** every food the food head eats carried */
    private fun edible(p: Player, kit: Kit) = eats(kit).sumOf { Duel.count(p, it) }
    private fun kindDoses(p: Player, kit: Kit, k: Int) = drinks(kit, k).sumOf { Duel.doses(p, it) }
    private fun doses(p: Player, f: Fight) = f.kit.potions.indices.sumOf { if (f.kit.potions[it] > 0) kindDoses(p, f.kit, it) else 0 }
    /** [n] of a kit's [of] carried, 0 when the kit packs none (a tier with no karambwans: 0/0 put a NaN in the row). */
    private fun per(n: Int, of: Int) = if (of > 0) n.toDouble() / of else 0.0
    private fun has(p: Player, id: Int) = p.equipment.containsItem(Item(id)) || p.inventory.containsItem(Item(id))
    private fun cheb(a: Location, b: Location) = max(abs(a.x - b.x), abs(a.y - b.y))
    private fun b(v: Boolean) = if (v) 1.0 else 0.0

    /** Whether [p]'s melee reaches [n] now: next to its footprint, not diagonally, not under it. */
    private fun reach(p: Player, n: NPC): Boolean {
        val s = n.size(); val x = p.location.x; val y = p.location.y; val nx = n.location.x; val ny = n.location.y
        val inX = x in nx until nx + s; val inY = y in ny until ny + s
        return (inX && (y == ny - 1 || y == ny + s)) || (inY && (x == nx - 1 || x == nx + s))
    }

    /** Whether the kit's main attack reaches [n] from where [p] stands: melee next to it, ranged 1-7 tiles off its footprint,
     *  a spell 1-10. */
    private fun inRange(p: Player, n: NPC, f: Fight): Boolean {
        val magic = f.kit.spell >= 0 && !f.second
        if (!rangedSet(f) && !magic) return reach(p, n)
        if (f.g === Team.SIX && !CombatSwingHandler.isProjectileClipped(p, n, false)) return false
        val s = n.size()
        val dx = max(0, max(n.location.x - p.location.x, p.location.x - (n.location.x + s - 1)))
        val dy = max(0, max(n.location.y - p.location.y, p.location.y - (n.location.y + s - 1)))
        return max(dx, dy) in 1..(if (magic) 10 else 7)
    }

    /** Whether the set the attack head wields is ranged: the kit's, or a switch run's second set. */
    private fun rangedSet(f: Fight) = f.kit.ranged || (f.second && f.kit.second.isNotEmpty() && core.game.node.entity.combat.equipment.RangeWeapon.get(f.kit.second[0].first) != null)

    /** Whether the kit can hit [n] at all (melee does not reach Kree'arra's flyers). */
    private fun hittable(f: Fight, i: Int) = f.kit.ranged || f.g.meleeable

    // ---- moves ----

    private fun inside(c: ZoneBorders, x: Int, y: Int, z: Int) = Location.create(x.coerceIn(c.southWestX, c.northEastX), y.coerceIn(c.southWestY, c.northEastY), z)
    private fun corners(c: ZoneBorders, z: Int) = listOf(Location.create(c.southWestX, c.southWestY, z), Location.create(c.northEastX, c.southWestY, z),
        Location.create(c.southWestX, c.northEastY, z), Location.create(c.northEastX, c.northEastY, z))

    /** Where move [m] walks to, or null: no move, the boss gone (2, 3), or already there. */
    fun destination(p: Player, f: Fight, m: Int): Location? {
        f.g.stage?.let { return it.destination(p, f, m) }
        val boss = f.npcs[0]?.takeIf { alive(it) }
        val z = f.start.z
        return when (m) {
            1 -> corners(f.chamber, z).minByOrNull { cheb(p.location, it) }
            2 -> boss?.let { val dx = (p.location.x - it.location.x).sign.takeIf { d -> d != 0 || p.location.y != it.location.y } ?: 1
                val dy = (p.location.y - it.location.y).sign; inside(f.chamber, it.location.x + 5 * dx, it.location.y + 5 * dy, z) }
            3 -> boss?.location
            4 -> f.start
            else -> null
        }?.takeIf { it.x != p.location.x || it.y != p.location.y }
    }

    // ---- masks and actions ----

    /** Whether a dose of each potion kind would do something now (a restore: a drained Ranged counts for a ranged kit). */
    private fun useful(p: Player, kit: Kit): List<Boolean> {
        fun now(s: Int) = p.skills.getLevel(s)
        fun st(s: Int) = p.skills.getStaticLevel(s)
        fun superMost(s: Int) = st(s) + floor(st(s) * 0.15).toInt() + 5
        return listOf(now(Skills.ATTACK) + 1 < superMost(Skills.ATTACK), now(Skills.STRENGTH) + 1 < superMost(Skills.STRENGTH),
            now(Skills.DEFENCE) + 1 < superMost(Skills.DEFENCE), p.skills.prayerPoints < st(Skills.PRAYER),
            p.skills.lifepoints < p.skills.maximumLifepoints,
            (listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE) + (if (kit.ranged) listOf(Skills.RANGE) else emptyList())).any { now(it) < st(it) } || p.skills.prayerPoints < st(Skills.PRAYER),
            now(Skills.RANGE) + 1 < st(Skills.RANGE) + floor(st(Skills.RANGE) * 0.10).toInt() + 4,
            isPoisoned(p))
    }

    private fun specOk(p: Player, kit: Kit) = p.settings.specialEnergy >= kit.specCost && kit.special.all { has(p, it) } &&
        (p.equipment[5] == null || p.equipment[3]?.id == kit.special[0] || p.inventory.freeSlots() > 0)

    fun masks(p: Player, f: Fight, L: Layout = BOSS_LAYOUT): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        look(f)
        val live = !dead(p)
        val kit = f.kit
        val targets = (0 until L.slots).map { live && alive(f.npcs.getOrNull(it)) && hittable(f, it) && (f.g.stage?.reachable(f, p, it) ?: true) }
        val free = f.g.stage?.held(f, p) != true // a staged fight holds a player in place (goo, a pin, a stun): no step then
        val any = targets.any { it }
        val pts = p.skills.prayerPoints > 0
        val good = useful(p, kit)
        val hurt = p.skills.lifepoints < p.skills.maximumLifepoints
        val boost = p.skills.getStaticLevel(Skills.PRAYER) >= kit.boost.level && (kit.boost != PrayerType.PIETY || p.skills.getStaticLevel(Skills.DEFENCE) >= 70)
        return (linkedMapOf(
            "attack" to listOf(1, i(any && kit.main.all { has(p, it) }), i(any && specOk(p, kit))),
            "target" to listOf(1) + targets.map { i(it) },
            "prayer" to listOf(1) + OVERHEADS.map { i(live && pts && !p.prayer.get(it)) } + i(OVERHEADS.any { p.prayer.get(it) }),
            "boost" to listOf(1, i(live && pts && boost && !p.prayer.get(kit.boost)), i(p.prayer.get(kit.boost))),
            "potion" to listOf(1) + (0 until L.potions).map { k -> i(live && kit.potions[k] > 0 && Duel.canDrink(p) && good[k] && kindDoses(p, kit, k) > 0) },
            "food" to listOf(1, i(live && hurt && edible(p, kit) > 0 && Duel.canEat(p)), i(live && hurt && Duel.count(p, COMBO) > 0 && Duel.canCombo(p)),
                i(live && hurt && edible(p, kit) > 0 && Duel.count(p, COMBO) > 0 && Duel.canEat(p))),
            "move" to listOf(1) + (1..4).map { i(live && free && destination(p, f, it) != null) }) + (if (L.trip) tripMasks(p, f, live) else emptyMap()) +
            (if (L.hour || L.seat) mapOf("leave" to listOf(1, i(live && (if (f.live) f.teleportAt < 0 && way(p, f) != null else if (L.hour) f.kitsLeft > 0 else f.teleportAt < 0)))) else emptyMap()) +
            // a staged fight's tile head only off a marked tile: a step breaks the attack off, and r42-teamh-s1's open head
            // stepped half its ticks and never hurt the King
            (if (L.seat) mapOf("tile" to Terrain.masks(p.location, live && f.tiles && free && f.g.stage?.marks(f)?.any { it.covers(p.location) } != false)) else emptyMap()) +
            (if (L.seat) mapOf("set" to listOf(1, i(live && kit.switch && f.second), i(live && kit.switch && !f.second))) else emptyMap()))
            .let { m -> if (f.benched) m.mapValues { (_, v) -> listOf(1) + List(v.size - 1) { 0 } } else m }
    }

    /** Applies [act] (one integer per head); on the game thread. Returns what it did. */
    fun act(a: Agent, p: Player, f: Fight, act: List<Int>, L: Layout = BOSS_LAYOUT): String {
        if (dead(p)) return "dead"
        if (f.benched) return "benched"
        look(f)
        val kit = f.kit
        val h = L.heads.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        if (f.live && (L.hour || L.seat)) { // a person's own character: its own teleport ([WayOut]), then nothing until it lands (settle)
            if (f.teleportAt >= 0) return "teleporting"
            if (head("leave") == 1) {
                val w = way(p, f) ?: return "no way out"
                p.properties.combatPulse.stop()
                if (!WayOut.take(p, w)) return "leave failed: ${w.what}"
                f.teleportAt = GameWorld.ticks; f.leftBy = w.what
                return "teleport: ${w.what}"
            }
        }
        if (L.hour && !f.live && head("leave") == 1 && f.kitsLeft > 0) { f.leaving = true; return "leave" } // settled at the step's end (restock)
        if (L.seat && !L.hour && !f.live) { // the seat's teleport: cast, then nothing until it goes off (settled at the step's end)
            if (f.teleportAt >= 0) return "teleporting"
            if (head("leave") == 1) { f.teleportAt = GameWorld.ticks + TELEPORT_TICKS; p.properties.combatPulse.stop(); p.pulseManager.clear(); return "teleport" }
        }
        val did = ArrayList<String>()
        val attack = head("attack").takeIf { it in 1..2 } ?: 0
        val target = if (attack > 0) f.npcs.getOrNull(head("target") - 1)?.takeIf { alive(it) && hittable(f, head("target") - 1) } else null
        var wielded = false
        // the set head picks the set the attack head's main option wields; without an attack, its items now (an
        // attack under way starts again at the step's end, as a wield clears it)
        val set = if (L.seat && kit.switch) head("set") else 0
        if (set in 1..2 && (set == 2) != f.second) {
            f.second = set == 2
            if (target == null) for (id in if (f.second) kit.secondIds else kit.main)
                if (!p.equipment.containsItem(Item(id)) && Duel.click(a, p, listOf(id), "Wield", "Wear")) wielded = true
        }
        val switching = wielded
        if (target != null) for (id in if (attack == 2) kit.special else if (f.second) kit.secondIds else kit.main)
            if (!p.equipment.containsItem(Item(id)) && Duel.click(a, p, listOf(id), "Wield", "Wear")) wielded = true
        val food = head("food")
        if ((food == 1 || food == 3) && Duel.click(a, p, eats(kit), "Eat")) did.add("eat")
        (head("potion") - 1).takeIf { it in 0 until L.potions && kit.potions[it] > 0 }?.let { k -> if (Duel.click(a, p, drinks(kit, k).flatMap { it.reversed() }, "Drink")) did.add("drink ${head("potion")}") }
        if ((food == 2 || food == 3) && Duel.click(a, p, listOf(COMBO), "Eat")) did.add("karambwan")
        val taking = L.trip && tripAct(a, p, f, head("familiar"), head("inventory"), did)
        when (val pr = head("prayer")) {
            // the policy's standard-book choice as the player's open book has it (a Deflect on the curses)
            in 1..3 -> content.skill.prayer.AncientCurses.inOpenBook(p, OVERHEADS[pr - 1]).let { if (!p.prayer.get(it) && p.skills.prayerPoints > 0) p.prayer.toggle(it) }
            4 -> OVERHEADS.map { content.skill.prayer.AncientCurses.inOpenBook(p, it) }.filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
        }
        if (head("prayer") > 0) did.add("prayer ${head("prayer")}")
        val boost = content.skill.prayer.AncientCurses.inOpenBook(p, kit.boost) // Turmoil or a leech on the curses
        when (head("boost")) {
            1 -> if (!p.prayer.get(boost) && p.skills.prayerPoints > 0) p.prayer.toggle(boost)
            2 -> if (p.prayer.get(boost)) p.prayer.toggle(boost)
        }
        if (head("boost") > 0) did.add("boost ${head("boost")}")
        if (target != null) {
            // the special bar: on for the special's weapon (once its wield has gone through: a wield puts the bar off), off for the main set
            if (attack == 2 && !p.settings.isSpecialToggled) { if (wielded) f.respec = true else if (specOk(p, kit)) p.settings.toggleSpecialBar() }
            else if (attack == 1 && p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
            did.add("attack $attack target ${head("target")}")
        }
        if (taking) return did.joinToString(", ") // a take walks to the item: it breaks an attack off, as a move does
        val to = destination(p, f, head("move")) ?: (if (L.seat && f.tiles) Terrain.tile(p.location, head("tile")) else null)
        if (to != null && f.g.stage?.move(a, p, f, head("move")) == true) { did.add("move ${head("move")}"); return did.joinToString(", ") } // a move the stage makes itself (the Six's portal)
        if (to != null) {
            a.send(Packet.WorldspaceWalk(p, to.x, to.y, false))
            did.add("move ${head("move")}")
            return did.joinToString(", ") // the step breaks an attack off
        }
        if (target != null) {
            val pc = p.properties.combatPulse
            if (wielded) f.reattack = target // the wield clears the attack: started again at the step's end
            else if (!(pc.isAttacking && pc.getVictim() === target)) p.attack(target)
        } else if (switching) (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { p.properties.combatPulse.isAttacking && alive(it) }?.let { f.reattack = it }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }

    // ---- a trip's familiar and pack (boss_trip) ----

    /** [p]'s familiar while one is out (no pet). */
    private fun familiar(p: Player): Familiar? = p.familiarManager.takeIf { it.hasFamiliar() && !it.hasPet() }?.familiar?.takeIf { it.isActive }
    /** Whether [fam] stands where its owner can reach into its pack (the summoning tab's check: in sight, near). */
    private fun near(p: Player, fam: Familiar) = !fam.isInvisible && fam.location.withinDistance(p.location)

    /** The supplies [kit] uses, as the floor's pickups read them: food (its own, the floor's, karambwans) and every dose
     *  of its potions' kinds. */
    private fun supplies(kit: Kit): Set<Int> = (eats(kit) + COMBO + kit.potions.indices.filter { kit.potions[it] > 0 }.flatMap { drinks(kit, it).flatten() }).toSet()

    /** Whether a steel titan's Steel of Legends would fire (SteelTitanNPC.specialMove, ChargedSpecial.target and
     *  canCombatSpecial's checks, without their messages): no charge waiting, and a fight to fire into (the titan's own,
     *  else the owner's opponent) standing that canCombatSpecial allows (within 8 tiles of the titan, the owner or the
     *  titan fighting, the last special's 3 ticks past). */
    private fun titanReady(p: Player, fam: Familiar): Boolean {
        if (fam !is content.skill.summoning.SteelTitanNPC || fam.charging()) return false
        val t = fam.properties.combatPulse.getVictim() ?: content.skill.summoning.SummoningOrb.opponent(p, fam) ?: return false
        return t.isActive && !DeathTask.isDead(t) && fam.canCombatSpecial(t, false)
    }

    /** What a trip brought: its kit's items and supplies, the familiar's pouch and scroll, empty vials. */
    private fun kitItems(f: Fight): Set<Int> = supplies(f.kit) + f.kit.main + f.kit.special + f.kit.worn + f.kit.packed.map { it.first } +
        listOfNotNull(f.kit.ammo?.first, f.summon?.pouch, f.summon?.scroll, VIAL)

    /** What lies on the floor of [f]'s room for [p] to take: its chunks' items inside the room, not gone, not another's
     *  private drop (the bosses' and bodyguards' drops are their killer's). */
    private fun floor(f: Fight, p: Player): List<GroundItem> {
        val c = f.chamber; val z = f.start.z; val out = ArrayList<GroundItem>()
        for (cx in (c.southWestX shr 3)..(c.northEastX shr 3)) for (cy in (c.southWestY shr 3)..(c.northEastY shr 3))
            for (g in RegionManager.getRegionChunk(Location.create(cx shl 3, cy shl 3, z)).items)
                if (!g.isRemoved && GameWorld.ticks < g.decayTime && g.location.z == z && c.insideBorder(g.location) && (!g.isPrivate || g.droppedBy(p))) out.add(g)
        return out
    }

    private fun tripMasks(p: Player, f: Fight, live: Boolean): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val s = f.summon; val fam = familiar(p); val bob = fam as? BurdenBeast
        val free = p.inventory.freeSlots() > 0
        val hurt = p.skills.lifepoints < p.skills.maximumLifepoints
        // the special open where it would do something: a heal while hurt, a titan's charge with a fight to fire into, Testudo
        // while Defence is under the 9 over its level it raises it to (Skills.updateLevel's cap)
        val does = fam != null && when (s?.special) { Special.HEAL -> hurt; Special.CHARGE -> titanReady(p, fam)
            Special.DEFENCE -> p.skills.getLevel(Skills.DEFENCE) < p.skills.getStaticLevel(Skills.DEFENCE) + 9; else -> false }
        val special = live && s != null && fam != null && does && fam.getSpecialPoints() >= s.cost && Duel.count(p, s.scroll) > 0 &&
            fam.location.getDistance(p.location) <= 15
        val again = live && s != null && fam == null && Duel.count(p, s.pouch) > 0 && p.skills.getLevel(Skills.SUMMONING) >= s.summonCost
        val withdraw = STOCK.map { k -> live && bob != null && free && near(p, bob) && k.ids.any { bob.container.contains(it, 1) } }
        val items = if (live && free) floor(f, p) else emptyList()
        val kinds = supplies(f.kit)
        return linkedMapOf("familiar" to listOf(1, i(special), i(again)) + withdraw.map(::i),
            "inventory" to listOf(1, i(live && Duel.count(p, VIAL) > 0), i(items.any { it.id in kinds }), i(items.any { it.id !in kinds && it.id != VIAL })))
    }

    /** boss_trip's familiar and inventory heads (game thread): what they did into [did]; whether a take was sent (it walks). */
    private fun tripAct(a: Agent, p: Player, f: Fight, familiar: Int, inventory: Int, did: MutableList<String>): Boolean {
        val s = f.summon
        val fam = familiar(p)
        when {
            familiar == 1 && s != null && fam != null -> {
                val before = p.skills.lifepoints
                if (fam.executeSpecialMove(FamiliarSpecial(p))) { f.stepHealed += max(0, p.skills.lifepoints - before); did.add("special") }
            }
            familiar == 2 && s != null && fam == null && Duel.count(p, s.pouch) > 0 -> { p.familiarManager.summon(Item(s.pouch), false); did.add("summon") }
            familiar in 3 until 3 + STOCK.size && fam is BurdenBeast && near(p, fam) && p.inventory.freeSlots() > 0 -> {
                val k = STOCK[familiar - 3]
                val c = fam.container
                val item = (0 until c.capacity()).firstNotNullOfOrNull { c.get(it)?.takeIf { x -> x.id in k.ids } }
                if (item != null) {
                    val had = p.inventory.getAmount(item.id)
                    fam.transfer(item, 1, true)
                    if (p.inventory.getAmount(item.id) > had) {
                        if (k.potion) f.gainDoses += 4 - k.ids.indexOf(item.id) else f.gainFood++
                        f.withdrew++; f.stepWithdrew++; did.add("withdraw ${k.name}")
                    }
                }
            }
        }
        // an empty vial to the floor where the player stands, as DropListener drops it but without its save of the account
        // (a disk write on the game thread for every vial of 192 trips a world)
        if (inventory == 1) p.inventory.toArray().firstOrNull { it?.id == VIAL }?.let { v ->
            if (p.inventory.replace(null, v.slot) === v) { GroundItemManager.create(Item(VIAL), p.location, p); did.add("drop vial") } }
        if (inventory !in 2..3 || p.inventory.freeSlots() == 0) return false
        val kinds = supplies(f.kit)
        val items = floor(f, p)
        val g = if (inventory == 2) items.filter { it.id in kinds }.minByOrNull { cheb(it.location, p.location) }
            else items.filter { it.id !in kinds && it.id != VIAL }.maxByOrNull { it.value } ?: return false
        g ?: return false
        val opt = g.interaction.options.indexOfFirst { it?.name.equals("Take", true) }.takeIf { it >= 0 } ?: return false
        a.send(Packet.GroundItemAction(p, opt, g.id, g.location.x, g.location.y))
        f.took++; f.stepTook++; did.add("take ${g.id}")
        return true
    }

    /** boss_trip's `familiar` entry (Layout.familiarCols). */
    private fun familiarObs(f: Fight, p: Player): List<Double> {
        val s = f.summon; val fam = familiar(p); val bob = fam as? BurdenBeast
        val kinds = supplies(f.kit)
        val items = floor(f, p)
        val sup = items.filter { it.id in kinds }; val loot = items.filter { it.id !in kinds && it.id != VIAL }
        val ns = sup.minByOrNull { cheb(it.location, p.location) }; val best = loot.maxByOrNull { it.value }
        fun worth(v: Long) = kotlin.math.log10(1.0 + v) / 6.0
        val mine = kitItems(f)
        val carried = p.inventory.toArray().filterNotNull().filter { it.id !in mine }.sumOf { it.value }
        val bobCols = STOCK.map { k -> if (bob == null) 0.0 else k.ids.withIndex().sumOf { (d, id) -> bob.container.getAmount(id) * (if (k.potion) 4 - d else 1) } /
            (if (k.potion) 4.0 * k.carried else k.carried.toDouble()) }
        return SUMMONS.take(2).map { b(it === s) } + listOf(b(fam != null), fam?.let { it.skills.lifepoints.toDouble() / max(1, it.skills.maximumLifepoints) } ?: 0.0,
            fam?.let { cheb(it.location, p.location) / 16.0 } ?: 0.0,
            b(fam != null && f.npcs.any { n -> n != null && alive(n) && n.properties.combatPulse.isAttacking && n.properties.combatPulse.getVictim() === fam }),
            p.skills.getLevel(Skills.SUMMONING) / 99.0, (fam?.getSpecialPoints() ?: 0) / 60.0, if (fam != null && s != null) fam.getTicks().toDouble() / s.ticks else 0.0,
            if (s != null && s.scrolls > 0) Duel.count(p, s.scroll).toDouble() / s.scrolls else 0.0, if (s != null) Duel.count(p, s.pouch).toDouble() else 0.0) +
            bobCols + listOf((bob?.container?.freeSlots() ?: 0) / 30.0, Duel.count(p, MANTA) / 4.0, Duel.count(p, VIAL) / 4.0, min(sup.size, 8) / 8.0,
                ns?.let { (it.location.x - p.location.x) / 16.0 } ?: 0.0, ns?.let { (it.location.y - p.location.y) / 16.0 } ?: 0.0,
                ns?.let { cheb(it.location, p.location) / 16.0 } ?: 0.0, min(loot.size, 8) / 8.0, best?.let { worth(it.value) } ?: 0.0,
                best?.let { cheb(it.location, p.location) / 16.0 } ?: 0.0, worth(carried), f.stepWithdrew.toDouble(), f.stepTook.toDouble(), f.stepHealed / 20.0) + SUMMONS.drop(2).map { b(it === s) }
    }

    // ---- a step's end ----

    /** The step's result (Env.settle's for this space): reward, ends, observation. On the game thread. */
    fun settle(e: Episodes.Episode, p: Player?, stepTicks: Int, did: String, taken: Int, kinds: List<String>): Map<String, Any?> {
        val f = e.fight!!
        val kit = f.kit
        e.steps++; e.ticks += stepTicks
        val info = linkedMapOf<String, Any?>("did" to did, "steps" to e.steps, "ticks" to e.ticks, "events" to kinds)
        if (p == null) { e.done = true; return linkedMapOf("tick" to GameWorld.ticks, "reward" to 0.0, "terminated" to true, "truncated" to false, "info" to info + mapOf("offline" to true, "success" to false, "return" to e.returned)) }
        look(f)
        // one life: a benched seat waits outside, paid nothing, till the fight it died in ends (truncated: the team goes on)
        // a seat back from the bank comes in to the fight still going (Team.Stage.back), its first step counted from there
        if (f.benched && f.g.stage == null) { // a party's member on its way back: in at the door once its legs are walked
            if (!walking(p)) {
                f.benched = false
                p.properties.teleportLocation = f.start; p.walkingQueue.updateTeleport(); p.locks.unlockInteraction()
                p.removeAttribute(PlayArea.LEFT) // its way out was the fixture's placing, not a leave of the room
                p.properties.combatPulse.updateStyle() // the kit's autocast measures its reach, not the staff's (the fixture set it after the staff)
                // and its familiar with it at once: left where it waited, a lean world ticks it no more (Lean.ticks) and it never follows
                familiar(p)?.let { if (it.call()) it.walkingQueue.updateTeleport() }
                f.respawning = f.npcs[0]?.let { !alive(it) } == true
            }
            look(f); for (i in f.npcs.indices) f.hp[i] = stood(f, i)
            f.food = food(p, kit); f.doses = doses(p, f)
            info["benched"] = true; info["success"] = false; info["return"] = e.returned
            val out = linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, f, p, DoubleArray(BOSS_LAYOUT.eventCols.size))
            f.since = GameWorld.ticks
            return out + linkedMapOf("reward" to 0.0, "terminated" to false, "truncated" to false, "info" to info)
        }
        if (f.benched && !f.g.stage!!.ended(f, budget(e)) && f.g.stage!!.back(f, p)) { f.benched = false; look(f); for (i in f.npcs.indices) f.hp[i] = stood(f, i) }
        if (f.benched) {
            val end = f.g.stage!!.ended(f, budget(e))
            e.done = end
            info["benched"] = true; info["success"] = false; info["return"] = e.returned
            return linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, f, p, DoubleArray(BOSS_LAYOUT.eventCols.size)) +
                linkedMapOf("reward" to 0.0, "terminated" to false, "truncated" to end, "info" to info)
        }
        // what the step's wields left to do: the special bar, the attack again
        if (!dead(p)) {
            if (f.respec) { f.respec = false; if (!p.settings.isSpecialToggled && p.equipment[3]?.id == kit.special[0] && p.settings.specialEnergy >= kit.specCost) p.settings.toggleSpecialBar() }
            f.reattack?.let { t -> f.reattack = null; if (alive(t)) p.attack(t) }
        }
        val ev = DoubleArray(BOSS_LAYOUT.eventCols.size)
        // damage dealt is each NPC's fall in hitpoints over the step (an NPC's own regeneration a few points back is not counted against it); a kill is a fall to 0
        var dealtBoss = 0; var dealtMinions = 0; var kills = 0
        // the boss's form: the Queen's first dies and she rises in her second at full health (no damage, no kill)
        // a trip: after a kill the boss waits to respawn as the game respawns it (its first form again), and no kill counts until it stands
        f.npcs[0]?.let { n -> if (f.respawning) { if (alive(n) && n.id == f.g.forms[0]) f.respawning = false } else f.form = max(f.form, f.g.forms.indexOf(n.id)) }
        // the Dagannoth Kings: each king's fall counts until it is down once (a respawned king's does not), and the kill is all down
        for (i in f.npcs.indices) {
            val now = stood(f, i)
            val fell = max(0, f.hp[i] - now)
            // a staged fight's bosses each count, and a heal or a brother risen again takes it back: no damage is paid twice
            if (f.g.stage != null && i < f.g.kings) dealtBoss += f.hp[i] - now
            else if (f.g.kings > 1 && i < f.g.kings) { if (!f.downed[i]) { dealtBoss += fell; if (f.hp[i] > 0 && now == 0) f.downed[i] = true } }
            else if (i == 0) dealtBoss = fell else { dealtMinions += fell; if (f.hp[i] > 0 && now == 0) kills++ }
            f.hp[i] = now
        }
        f.dealtBoss += dealtBoss; f.minionKills += kills; f.taken += taken
        if (f.shared) for (i in 0 until (if (f.g.stage != null) f.g.kings else 1)) f.npcs[i]?.let { n ->
            val now = n.impactHandler.playerImpactLog[p.details.uid] ?: 0; f.own += if (now >= f.ownLast[i]) now - f.ownLast[i] else now; f.ownLast[i] = now }
        // what was eaten and drunk: the fall in food and doses carried, the step's withdrawals added back (a take from the
        // floor that lands on the tick of an eat hides that eat from the count: the supplies term only)
        val food = food(p, f.kit); val doses = doses(p, f)
        val ate = max(0, f.food + f.gainFood - food); val drank = max(0, f.doses + f.gainDoses - doses)
        f.food = food; f.doses = doses; f.gainFood = 0; f.gainDoses = 0
        f.ateAll += ate; f.drankAll += drank
        val scrolls = f.summon?.let { Duel.count(p, it.scroll) } ?: 0
        val read = max(0, f.scrolls - scrolls); f.scrolls = scrolls; f.scrollsUsed += read; f.healed += f.stepHealed
        val died = dead(p) || "died" in kinds
        // a staged fight lets its dead go (it stops going for them, and ends with its last), here and not as the hit lands:
        // a fight's own hit can kill while it walks its list of players
        if (died && f.g.stage != null && !e.seat) Team.clear(p) // a seat's death is the game's own: the content takes it out
        val killed = !died && (f.g.stage?.won(f) ?: if (f.g.kings > 1) (0 until f.g.kings).all { f.downed[it] } else f.npcs[0] != null && f.hp[0] == 0 && f.form == f.g.forms.size - 1 && !f.respawning)
        val trip = trip(e)
        if (killed && trip) { // the next fight in the same chamber on what is left: the boss (each king) respawns as the game has it
            f.kills++; f.form = 0; f.downed.fill(false); f.respawning = f.g.kings == 1
        }
        val left = PlayArea.on && PlayArea.left(p) || (!died && f.g.stage?.out(f, p) == true)
        // a live seat's teleport: out once it has landed outside the chamber; one that never went (an interrupted cast)
        // opens the leave head again after the teleport's lock
        val teleported = !died && f.teleportAt >= 0 && (if (f.live) !inside(p, f) else GameWorld.ticks >= f.teleportAt)
        if (f.live && !died && f.teleportAt >= 0 && !teleported && GameWorld.ticks > f.teleportAt + LEAVE_TICKS) { info["leave_failed"] = f.leftBy; f.teleportAt = -1; f.leftBy = null }
        val hour = layout(e.task.space).hour
        if (hour && died) f.deaths++
        // the hour: a leave, or a death with a kit left, is the way back, the bank and the way in, charged, and the next trip
        val legsBefore = f.legTicks
        // a death's loss (2009's: what DeathTask does not keep) priced at the kills its coins would take ([dropValue])
        val lostBefore = f.gpLost
        val refit = !died || f.g.stage != null || lose(f, p) // a staged fight's death is safe; every death's loss counted (gp_lost); only the hour's spares refit
        // the hour caps it (LOST_CAP); a trip prices it whole, compressed past SOFT_LOST ([lostPrice]): the policy sees what is at
        // risk (the risk entry) and the drawn kits span cheap to dear, so its leave learns the real price
        val lostKills = if (!trip) 0.0 else ((f.gpLost - lostBefore) / dropValue(f.g.key)).let { if (hour && !layout(e.task.space).seat) min(LOST_CAP, it) else lostPrice(it) }
        val one = e.params["one_trip"] == true // the hour's one trip: a leave or a death ends it
        val restocked = hour && !f.live && !one && (died || f.leaving) && f.kitsLeft > 0 && refit && restock(e, f, p, died) // a person's own death is the game's
        val gone = one && f.leaving
        f.leaving = false
        info["ticks"] = e.ticks
        val share = dealtBoss.toDouble() / whole(f)
        // boss_hour: the hour's ticks a leave or a death spends outside the fight, and those a death with no kit or spare
        // left takes from it, priced at the kills they could have been ([HOUR_TICK]: charged when they are spent, so a
        // discounted return still sees what a leave costs)
        // a staged fight: a death or a leave is the way back in (Team.LEG), at the hour's price
        if (died) (f.stage as? Team.Room)?.fallen?.add(p.username)
        // env_reset's legs: a death or a leave walks back from the bank before it comes in again (Team.Stage.away)
        if ((died || teleported || left) && e.params["legs"] != null) f.g.stage?.away(p, legs(e, f.g).let { (if (died) it.death else it.out) + it.bank + it.inbound })
        if ((died || teleported || gone) && e.params["walk_back"] == true && f.g.stage == null)
            away[p.username] = GameWorld.ticks + legs(e, f.g).let { (if (died) it.death else it.out) + it.bank + it.inbound }
        f.won = killed && f.g.stage != null
        val spent = if (f.g.stage != null) (if (died || teleported) Team.LEG else 0)
            else if (!hour) 0 else (f.legTicks - legsBefore) + (if (died && !restocked) max(0, HOUR - e.ticks) else 0)
        val parts = linkedMapOf("kill" to if (killed) KILL else 0.0, "damage" to DAMAGE * share,
            "death" to (if (died) DEATH else 0.0) - KILL * lostKills, "supplies" to SUPPLY * (ate + drank + read), "time" to TIME * stepTicks + HOUR_TICK * spent)
        val r = parts.values.sum()
        val terminated = (killed && !trip) || (died && !restocked) || left || teleported || gone
        val truncated = !terminated && (e.ticks >= budget(e) || f.g.stage?.expired(f, budget(e)) == true)
        e.done = terminated || truncated
        e.returned += r
        ev[0] = dealtBoss / 50.0; ev[1] = dealtMinions / 50.0; ev[2] = taken / 50.0; ev[3] = kills.toDouble(); ev[4] = ate.toDouble(); ev[5] = drank.toDouble(); ev[6] = stepTicks / 8.0
        info["success"] = killed; info["return"] = e.returned; info["parts"] = parts
        info["dealt"] = dealtBoss; info["dealt_share"] = share; info["taken"] = taken
        // the boss's hitpoints left as a share every step, as the kernel's info[10] (a team's trip outlasts its seats' episodes: its
        // score reads the boss standing at the trip's end, rs_rl.confirm.score)
        info["boss_left"] = remaining(f)
        // what a trainer's dense terms read (rs_rl.boss: --prayer-reward, --damage-scale, --taken-scale): the step's prayer correctness
        val pr = p.getAttribute<DoubleArray?>(PRAYED, null)
        info["shape"] = linkedMapOf("protected" to (pr?.get(0) ?: 0.0))
        pr?.set(0, 0.0)
        p.getAttribute<HashMap<String, IntArray>?>(TAKEN_BY, null)?.takeIf { it.isNotEmpty() }?.let { by ->
            info["taken_by"] = by.mapValues { (_, v) -> listOf(v[0], v[1]) }; by.clear() }
        if (left) info["left_area"] = true
        // a trip's result is its kills (killed: at least one); a fight's, 1 or 0
        if (e.done) info["fight"] = linkedMapOf("killed" to (if (trip) f.kills > 0 else killed), "kills" to (if (trip) f.kills else if (killed) 1 else 0), "trip" to trip,
            "died" to died, "timeout" to truncated, "ticks" to e.ticks,
            "boss_left" to remaining(f), "dealt_boss" to f.dealtBoss, "taken" to f.taken, "minion_kills" to f.minionKills,
            "food_used" to f.ateAll, "doses_used" to f.drankAll, "hitpoints_left" to p.skills.lifepoints,
            "prayed_right" to (pr?.takeIf { it[2] > 0 }?.let { it[1] / it[2] } ?: 0.0)) + (if (e.task.space != SPACE) mapOf("general" to f.g.key) else emptyMap()) +
            (if (f.shared) mapOf("dealt_own" to f.own) else emptyMap()) +
            (f.g.stage?.let { mapOf("fight_ticks" to it.age(f), "team" to e.team) } ?: emptyMap()) + // a team's fight: how old it is at this seat's end
            (if (layout(e.task.space).trip) mapOf("familiar" to (f.summon?.key ?: "none"), "familiar_out" to (familiar(p) != null), "withdrew" to f.withdrew,
                "took" to f.took, "healed" to f.healed, "scrolls_used" to f.scrollsUsed,
                "loot_gp" to kitItems(f).let { mine -> p.inventory.toArray().filterNotNull().filter { it.id !in mine }.sumOf { it.value } },
                "gp_lost" to f.gpLost, "drop_gp" to dropValue(f.g.key).toLong(), "teleported" to teleported) else emptyMap()) +
            (if (f.live && teleported) mapOf("left_by" to f.leftBy) else emptyMap()) +
            (if (hour) mapOf("hour" to true, "trips" to f.trips, "leaves" to f.leaves, "deaths" to f.deaths, "leg_ticks" to f.legTicks,
                "kits_left" to f.kitsLeft, "kills_hour" to f.kills * HOUR.toDouble() / max(e.ticks, HOUR),
                "spares_left" to (f.spares.values.minOrNull() ?: 0)) else emptyMap())
        val out = linkedMapOf<String, Any?>("tick" to GameWorld.ticks) + arrays(e, f, p, ev) // the swings of the step: those since the last one
        f.since = GameWorld.ticks; f.stepWithdrew = 0; f.stepTook = 0; f.stepHealed = 0
        return out + linkedMapOf("reward" to r, "terminated" to terminated, "truncated" to truncated, "info" to info)
    }

    /** boss_hour's way back and in again (game thread, at a step's end): what the room did to [p] undone (a death's too:
     *  its respawn and regear are the death leg), a new kit from the bank as the fixture lays it at the door, a new
     *  familiar, the room put back as a new arrival finds it, the legs charged to the hour. Whether it went. */
    private fun restock(e: Episodes.Episode, f: Fight, p: Player, died: Boolean): Boolean {
        val l = legs(e, f.g)
        val prayed = p.getAttribute<DoubleArray?>(PRAYED, null) // the hour's prayer correctness, over all its trips
        clear(p)
        // the character's own kit again (an account's), else the general's
        platform.agent.Fixtures.setup(p, fixture(f.g, f.start, params = e.params) + (f.loadout ?: emptyMap()), arenaCharacter = !platform.agent.Fixtures.enabled)
        prayed?.let { p.setAttribute(PRAYED, it) }
        resetChamber(f.start, f.g)
        f.npcs.fill(null); f.gone.fill(false); f.form = 0; f.downed.fill(false); f.respawning = false; f.reattack = null; f.respec = false; f.second = false
        p.setAttribute(FIGHT, true)
        summon(e, f, p)
        look(f)
        for (i in f.npcs.indices) f.hp[i] = f.npcs[i]?.skills?.lifepoints ?: 0
        f.food = food(p, f.kit); f.doses = doses(p, f)
        f.kitsLeft--; f.trips++; if (!died) f.leaves++
        val cost = (if (died) l.death else l.out) + l.bank + l.inbound
        f.legTicks += cost; e.ticks += cost
        return true
    }

    /** The kit's gear: what a death can cost the bank a spare of. */
    private fun gear(kit: Kit): Set<Int> = (kit.worn + kit.main + kit.special + (if (kit.switch) kit.secondIds else emptyList())).toSet()

    /**
     * A death in the room as 2009 has it (game thread, before the restock): the three most valuable things carried kept
     * (four under Protect Item; DeathTask.getContainers, the game's own choice), the rest dropped at the gravestone in
     * the room, and lost: the way back in is the inbound leg with a new killcount (Graardor's 1,280 ticks), far past the
     * longest gravestone's minutes, so nothing is fetched back; a beast of burden's pack is lost with it. Each lost gear
     * piece takes a spare from the bank; whether one was left for every piece (no: the hour ends).
     */
    /** What a death now would lose at guide prices: DeathTask's lost container (all but the three most valuable things
     *  carried) and a beast of burden's load. */
    private fun atRisk(f: Fight, p: Player): Long {
        val bob = (familiar(p) as? BurdenBeast)?.container?.toArray()?.filterNotNull() ?: emptyList()
        return (DeathTask.getContainers(p, false)[1].toArray().filterNotNull() + bob).sumOf { guide(it.id) * it.amount }
    }

    private fun lose(f: Fight, p: Player): Boolean {
        val lost = DeathTask.getContainers(p, false)[1]
        val bob = (familiar(p) as? BurdenBeast)?.container?.toArray()?.filterNotNull() ?: emptyList()
        f.gpLost += (lost.toArray().filterNotNull() + bob).sumOf { guide(it.id) * it.amount }
        val pieces = lost.toArray().filterNotNull().filter { it.id in f.spares }.flatMap { i -> List(i.amount) { i.id } }
        var refit = true
        for (id in pieces) { val n = f.spares[id] ?: 0; if (n > 0) f.spares[id] = n - 1 else refit = false }
        return refit
    }

    /** boss_hour's `bank` entry (Layout.bankCols): the fewest spares of any gear piece / the start's, gp the deaths lost (log10(1 + gp) / 8). */
    private fun bankObs(e: Episodes.Episode, f: Fight): List<Double> =
        listOf((f.spares.values.minOrNull() ?: 0).toDouble() / max(1, legs(e, f.g).spares), kotlin.math.log10(1.0 + f.gpLost) / 8.0)

    /** boss_hour's `hour` entry (Layout.hourCols). */
    private fun hourObs(e: Episodes.Episode, f: Fight): List<Double> {
        val l = legs(e, f.g)
        return listOf(max(0.0, 1.0 - e.ticks.toDouble() / HOUR), f.kitsLeft.toDouble() / max(1, l.kits), f.trips / 10.0, (l.out + l.bank + l.inbound) / 1000.0)
    }

    /** The hitpoints of [f]'s whole kill: a staged fight's are its players' attack speed's. */
    private fun whole(f: Fight): Int = f.g.stage?.whole(f) ?: f.g.whole

    /** The share of the kill's hitpoints still to take off: the boss's and its forms still to come, or the kings' not yet down. */
    private fun remaining(f: Fight): Double =
        if (f.g.stage != null) (0 until f.g.kings).sumOf { f.hp[it] }.toDouble() / whole(f)
        else if (f.g.kings > 1) (0 until f.g.kings).sumOf { if (f.downed[it]) 0 else f.hp[it] }.toDouble() / f.g.whole
        else (f.hp[0] + f.g.hp.toDouble() * (f.g.forms.size - 1 - f.form)) / f.g.whole

    private fun arrays(e: Episodes.Episode, f: Fight, p: Player, ev: DoubleArray): Map<String, Any?> = layout(e.task.space).let { L ->
        linkedMapOf("obs" to observe(e, f, p, ev, L), "mask" to masks(p, f, L), "privileged" to privileged(e, f, p, L)) }

    // ---- what it sees ----

    private fun wait(t: Int, n: Int) = max(0, t - GameWorld.ticks) / n.toDouble()

    fun observe(e: Episodes.Episode, f: Fight, p: Player, ev: DoubleArray, L: Layout = BOSS_LAYOUT): Map<String, List<Double>> {
        val kit = f.kit
        val me = seen(f, p)
        val pc = p.properties.combatPulse
        val victim = pc.getVictim()?.takeIf { pc.isAttacking }
        val target = f.npcs.indexOfFirst { it != null && it === victim } + 1
        fun lvl(s: Int) = p.skills.getLevel(s)
        fun boost(s: Int) = (p.skills.getLevel(s) - p.skills.getStaticLevel(s)) / 20.0
        val inc = incoming(p)
        val self = listOf(p.skills.lifepoints / 99.0, p.skills.maximumLifepoints / 99.0, p.skills.prayerPoints / 99.0, p.skills.getStaticLevel(Skills.PRAYER) / 99.0,
            p.settings.specialEnergy / 100.0, b(p.settings.isSpecialToggled), wait(pc.getNextAttack(), 8), wait(p.clocks[Clocks.NEXT_EAT] + 1, 3),
            wait(p.clocks[Clocks.NEXT_CONSUME] + 1, 3), wait(p.clocks[Clocks.NEXT_DRINK] + 1, 3), b(victim != null)) +
            Duel.oneHot(target, 1 + L.slots) + OVERHEADS.map { b(p.prayer.get(it)) } + b(p.prayer.get(kit.boost)) +
            listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).map { lvl(it) / 99.0 } + listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).map { boost(it) } +
            listOf(b(p.equipment[3]?.id == kit.main[0]), b(p.equipment[3]?.id == kit.special[0]), me.first / 16.0, me.second / 16.0,
                b(p.walkingQueue.isMoving), per(if (kit.key == "own") fish(p, kit) else Duel.count(p, FOOD), kit.foods), per(Duel.count(p, COMBO), kit.combos)) +
            (0 until L.potions).map { k -> if (kit.potions[k] > 0) kindDoses(p, kit, k) / (4.0 * kit.potions[k]) else 0.0 } + listOf(p.inventory.freeSlots() / 28.0) +
            (inc.firstOrNull()?.let { s -> listOf((s.lands - GameWorld.ticks + 1) / 8.0) + Duel.oneHot(s.style, 3) } ?: List(4) { 0.0 }) +
            listOf(min(inc.size, 4) / 4.0, f.dealtBoss / 255.0, f.taken / 200.0, e.ticks.toDouble() / budget(e)) +
            (if (L.gwd) listOf(lvl(Skills.RANGE) / 99.0, boost(Skills.RANGE), b(isPoisoned(p)), kit.specCost / 100.0) else emptyList()) +
            (if (L.pvm) kind(inc.firstOrNull()) else emptyList())
        val npcs = (0 until L.slots).flatMap { i -> val n = f.npcs.getOrNull(i)
            if (n == null) return@flatMap List(L.npcCols.size) { 0.0 }
            val up = alive(n); val nc = n.properties.combatPulse
            val sw = n.getAttribute<Swing?>(SWING, null)
            val def = n.skills.getStaticLevel(Skills.DEFENCE).coerceAtLeast(1)
            val dx = n.location.x - f.chamber.southWestX - me.first; val dy = n.location.y - f.chamber.southWestY - me.second
            listOf(b(up), if (up) n.skills.lifepoints.toDouble() / max(1, n.skills.maximumLifepoints) else 0.0, (if (up) n.skills.lifepoints else 0) / 255.0,
                dx / 16.0, dy / 16.0, max(abs(dx), abs(dy)) / 16.0,
                b(up && reach(p, n)), b(up && nc.isAttacking && nc.getVictim() === p), if (up) wait(nc.getNextAttack(), 8) else 0.0,
                b(sw != null && sw.tick >= f.since)) + Duel.oneHot(sw?.style ?: -1, 3) +
                listOf(sw?.let { min(16, GameWorld.ticks - it.tick) / 16.0 } ?: 1.0, if (up) 0.0 else min(1.0, wait(n.respawnTick, 50)),
                    1.0 - n.skills.getLevel(Skills.DEFENCE).toDouble() / def) +
                (if (L.gwd) listOf(b(up && inRange(p, n, f))) else emptyList()) +
                (if (L.pvm) kind(sw) + listOf(CombatStyle.MELEE, CombatStyle.RANGE, CombatStyle.MAGIC).map { b(up && n.hasProtectionPrayer(it)) } +
                    b(n === f.npcs[0] && f.form > 0) + (if (L.five) emptyList() else listOf(b(if (f.g.kings > 1) f.needed(i) else i == 0))) else emptyList()) +
                (if (L.team) listOf(b(up && f.g.stage?.shielded(f, p, i) == true), b(up && f.g.stage?.reachable(f, p, i) != false)) else emptyList())
        }
        val out = linkedMapOf<String, List<Double>>()
        if (L.gwd) out["general"] = L.bosses.map { b(it === f.g) } + (f.g.stage?.styles(f) ?: f.g.styles).map { b(it) } + listOf(b(f.g.meleeable), b(kit.ranged)) + L.more.map { b(it === f.g) }
        out["self"] = self; out["npcs"] = npcs; out["events"] = ev.toList()
        if (L.trip) out["familiar"] = familiarObs(f, p)
        if (L.hour) out["hour"] = hourObs(e, f)
        if (L.hour) out["bank"] = bankObs(e, f)
        if (L.seat) out["risk"] = listOf(if (f.g.stage != null) 0.0 else log10(1.0 + atRisk(f, p) / dropValue(f.g.key)) / 2.0)
        if (L.seat) out["terrain"] = Terrain.view(p.location, terrainFoe(f, p)?.let { it.location to it.size() }, if (rangedSet(f)) 7 else 0)
        if (L.team) f.g.stage?.let { st -> out["team"] = st.team(f, p); out["hazard"] = st.hazard(f, p) }
        if (L.seat) {
            val mates = mates(e, f, p).take(BuildView.MATES).flatMap { m -> BuildView.mate(m, sets(m, bring(m)).map { it != null }) }
            out["mates"] = mates + List(BuildView.MATE_COLUMNS.size - mates.size) { 0.0 }
            out[BuildView.ENTRY] = BuildView.of(p, arms(f, p), freeze = false, heal = false)
        }
        return out
    }

    /** [p]'s teammates in their order: a team fight's others as they came in, else its room's, else (a person's seat) whoever
     *  else stands in the chamber. */
    private fun mates(e: Episodes.Episode, f: Fight, p: Player): List<Player> = f.g.stage?.mates(f, p)
        ?: if (e.room.isNotEmpty()) e.room.filter { it != e.player }.mapNotNull { Agents.get(it)?.player }
        else if (e.seat) RegionManager.getLocalPlayers(f.start, 32).filter { it !== p && f.chamber.insideBorder(it.location) } else emptyList()

    /** The kit [p] is in the room with: its fight's, its loadout's before its fight has begun, else what it wears and carries. */
    private fun bring(p: Player): Kit = Env.episode(platform.live.Live.key(p)).let { e -> e?.fight?.kit ?: (e?.params?.get(LOADOUT) as? Duel.Build)?.let(::brought) } ?: own(p)

    /** The set [p] would attack with in melee, ranged and magic in [kit]: the main set, else the special's; null for a style it
     *  has no weapon or spell for, or where a piece of the set is gone. */
    private fun sets(p: Player, kit: Kit): List<List<Int>?> {
        fun shoots(set: List<Int>) = core.game.node.entity.combat.equipment.RangeWeapon.get(set[0]) != null
        fun held(set: List<Int>) = set.all { has(p, it) }
        val out = arrayOfNulls<List<Int>>(3)
        if (kit.spell >= 0) { if (p.skills.getLevel(Skills.MAGIC) >= 92 && BARRAGE.all { (id, n) -> Duel.count(p, id) >= n } && held(kit.main)) out[2] = kit.main }
        else if (held(kit.main)) out[if (shoots(kit.main)) 1 else 0] = kit.main
        val k = if (shoots(kit.special)) 1 else 0
        if (out[k] == null && held(kit.special)) out[k] = kit.special
        return out.toList()
    }
    /** Blood Barrage's runes: 1 soul, 4 blood, 4 death; its most. */
    private val BARRAGE = listOf(566 to 1, 565 to 4, 560 to 4)
    private const val BARRAGE_MAX = 29

    /** [p]'s hit chance and max hit in each style against the monster it attacks, else the nearest standing: the duels' own
     *  numbers (DuelMacro.attackRoll, maxHit: no stance, no set effect), the kit's boost prayer on where its levels reach it. */
    private fun arms(f: Fight, p: Player): List<Pair<Double, Int>> {
        val pc = p.properties.combatPulse
        val me = seen(f, p) // the nearest where the view stands it (a member on its way back: off every lair's ground)
        val foe = (pc.getVictim() as? NPC)?.takeIf { pc.isAttacking && it in f.npcs } ?: f.npcs.filterNotNull().filter { alive(it) }
            .minByOrNull { max(abs(it.location.x - f.chamber.southWestX - me.first), abs(it.location.y - f.chamber.southWestY - me.second)) }
            ?: return List(3) { 0.0 to 0 }
        val open = p.skills.getStaticLevel(Skills.PRAYER) >= f.kit.boost.level && p.skills.getStaticLevel(Skills.DEFENCE) >= (if (f.kit.boost == PrayerType.PIETY) 70 else if (f.kit.boost == PrayerType.CHIVALRY) 65 else 1)
        fun mult(s: Int) = if (open) DuelMacro.boost(listOf(f.kit.boost), s) else 0.0
        return sets(p, f.kit).mapIndexed { k, set ->
            if (set == null) return@mapIndexed 0.0 to 0
            val bonus = DuelMacro.bonusesWith(p, set)
            val type = when (k) { 0 -> core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(Item(set[0])).attackStyles[0].bonusType; 1 -> 4; else -> 3 }
            val skill = listOf(Skills.ATTACK, Skills.RANGE, Skills.MAGIC)[k]; val strength = listOf(Skills.STRENGTH, Skills.RANGE, Skills.MAGIC)[k]
            val roll = (if (k == 2) CombatStyle.MAGIC.swingHandler.calculateDefence(foe, p) else (foe.skills.getLevel(Skills.DEFENCE) + 9) * (foe.properties.bonuses[type + 5] + 64)).toDouble()
            DuelMacro.chance(DuelMacro.attackRoll(p.skills.getLevel(skill), mult(skill), bonus[type]), roll) to
                (if (k == 2) BARRAGE_MAX else DuelMacro.maxHit(p.skills.getLevel(strength), mult(strength), bonus[if (k == 0) 11 else 14]).toInt())
        }
    }

    /** The terrain view's foe: the boss; at the Kings the king the player attacks, else the nearest (the first among
     *  equals), as the cave's view. */
    private fun terrainFoe(f: Fight, p: Player): NPC? {
        if (f.g.kings == 1) return f.npcs[0]?.takeIf { alive(it) }
        val kings = (0 until f.g.kings).mapNotNull { f.npcs.getOrNull(it)?.takeIf { n -> alive(n) } }
        return (p.properties.combatPulse.getVictim() as? NPC)?.takeIf { it in kings } ?: kings.minByOrNull { cheb(it.location, p.location) }
    }

    /** A swing's kind (boss_pvm: Layout.swingCols), zeros for none. */
    private fun kind(s: Swing?): List<Double> = if (s == null) List(4) { 0.0 } else listOf(b(s.special), b(s.area), b(s.through), s.max / 99.0)

    fun privileged(e: Episodes.Episode, f: Fight, p: Player, L: Layout = BOSS_LAYOUT): List<Double> {
        fun hp(i: Int) = f.npcs.getOrNull(i)?.takeIf { alive(it) }?.skills?.lifepoints ?: 0
        return listOf(hp(0) / 255.0) + (1 until L.privSlots).map { hp(it) / 150.0 } + listOf((f.npcs[0]?.skills?.getLevel(Skills.DEFENCE) ?: 0) / 250.0,
            incoming(p).sumOf { it.damage } / 100.0, e.ticks.toDouble() / budget(e), f.minionKills / 3.0) +
            (if (L.five) listOf((f.g.forms.size - f.form) / 2.0) else if (L.pvm) listOf((if (f.g.kings > 1) (0 until f.g.kings).count { f.needed(it) } else f.g.forms.size - f.form) / 3.0) else emptyList())
    }
}
