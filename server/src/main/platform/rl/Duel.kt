package platform.rl

import core.game.interaction.Clocks
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.net.packet.`in`.Packet
import platform.agent.Agent
import org.rs09.consts.Items
import kotlin.math.max

/**
 * The duel task: two characters dressed and stocked for a PvP build stand side by side in a fight zone and fight
 * until one dies. A pair is two consecutive players of a shared world's set (0 and 1, 2 and 3, ...); each sees the
 * fight from its own side, and both of a pair end on the same step: a death, or the budget.
 *
 * The zone lets a player attack only its partner, and a death there ends the fight without the death sequence (no
 * drop, no respawn): the character stays where it fell with 0 hitpoints until the episode starts over.
 *
 * Actions are one integer per head, all applied in one tick in the order a player's hands would: gear, single items, food, drink,
 * combo food, prayers, the special bar, a step, a spell, attack. Eating and drinking go through the client's own item click, so the game's food and
 * potion clocks rule them; the rest call what the client's buttons call.
 *
 * Reward: the survivor gets 1 + MARGIN x its share of hitpoints left (not food, prayer or doses: counted, they paid
 * the policy for dying with its sharks uneaten); the one who died -1; both on one tick or the budget 0. Damage dealt and
 * taken come in info for a trainer's own (annealed) shaping.
 */
object Duel {
    /** Open sand east of the Duel Arena, north of the desert's heat (DesertZone ends at y 3115): no zone registered within
     *  15 tiles, no NPC spawn within 20 (the nearest, hunter birds, 24 off), every tile within 6 walkable. */
    val ANCHOR: Location = Location.create(3440, 3140, 0)
    /** The fight zone's reach from [ANCHOR] either way. Out of it a player is out of the fight: neither side can attack. */
    const val RING = 12
    /** The play area (PlayArea) a duel set fights in, a pair a copy, when its world is started with it. */
    const val PLAY_AREA = "duel"
    const val MARGIN = 0.3

    /** A PvP build: stats, worn gear, the gear sets a switch puts on, foods, potions and the build's prayers. */
    class Build(
        val name: String,
        val stats: Map<String, Int>,
        /** What a switch to set i wears, by item id; set 0 is what the fight starts in. */
        val sets: List<List<Int>>,
        /** the inventory besides the other sets' gear: food, combo food, potions */
        val food: Int, val foods: Int, val combo: Int, val combos: Int,
        /** potion kinds, each (its ids from 4 doses to 1, how many 4-dose potions) */
        val potions: List<Pair<List<Int>, Int>>,
        val boosts: List<PrayerType>,
        /** quests the build's gear needs done (a dragon weapon: Lost City), by name, set complete */
        val quests: List<String> = emptyList(),
        /** the spellbook it fights on (the fixture sets it: a character keeps its book from fight to fight) */
        val spellbook: String = "modern",
        /** whether the move head is open (the pure fights without it, so its trained policies see the masks they had) */
        val steps: Boolean = false,
        /** worn in the ammo slot from the start, whatever set is on (id to count) */
        val ammo: Pair<Int, Int>? = null,
        /** runes in the inventory, one stack each (id to count) */
        val runes: List<Pair<Int, Int>> = emptyList(),
        /** the rules a Duel Arena match of this build is fought under */
        val arenaRules: Array<content.minigame.duel.DuelRule> = emptyArray(),
        /** whether the protect head's Smite is open (the pure has the level but fights without it, as it was trained) */
        val smite: Boolean = false,
        /** the boost head's options from 3 on, one prayer each (Eagle Eye, Mystic Might); the game puts off what one conflicts with */
        val styleBoosts: List<PrayerType> = emptyList(),
        /** what the item heads click, in the heads' order (item1 the first, at most [ITEMS]): any part of a switch in one tick */
        val items: List<Int> = emptyList(),
        /** attributes the fixture sets (the main's: the Knight Waves done, which Piety asks for) */
        val attributes: Map<String, Any?> = emptyMap(),
        /** a duel_mixed draw whose kit went a tier down ([vary]) */
        val tierDown: Boolean = false,
        /** whether its steps stay inside the fight zone ([RING]): a walk past its edge stops there (duel_mixed's draws) */
        val ring: Boolean = false,
        /** a wall tier's ([tier]): its own click budget a tick over env_reset's (0: env_reset's) */
        val clicks: Int = 0,
        /** a wall tier's ([tier]): the kit it is a tier of, [MIXED]'s by name (a challenger who takes the champion's kit gets this) */
        val tierOf: String? = null,
        /** whether it prays the Ancient Curses (the fixture opens that book): its boosts are curses (Turmoil, the leeches),
         *  its style boosts Leech Ranged and Leech Magic, and the prayer head's overheads the Deflects and Soul Split */
        val curses: Boolean = false,
    ) {
        /** the prayer head's options 1-3 on its book: protect from magic, missiles, melee, or their Deflects */
        val overheads: List<PrayerType> get() = if (curses) listOf(PrayerType.DEFLECT_MAGIC, PrayerType.DEFLECT_MISSILES, PrayerType.DEFLECT_MELEE)
            else listOf(PrayerType.PROTECT_FROM_MAGIC, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MELEE)
        /** the prayer head's option 4 on its book: Smite, or Soul Split */
        val smitePrayer: PrayerType get() = if (curses) PrayerType.SOUL_SPLIT else PrayerType.SMITE
        /** the ranged and magic style boosts on its book: Eagle Eye and Mystic Might, or Leech Ranged and Leech Magic */
        val eaglePrayer: PrayerType get() = if (curses) PrayerType.LEECH_RANGED else PrayerType.EAGLE_EYE
        val mysticPrayer: PrayerType get() = if (curses) PrayerType.LEECH_MAGIC else PrayerType.MYSTIC_MIGHT

        /** What the build carries, in the gear, item and drink heads' own numbers: a duellist's own backpack, told to whoever
         *  plays or writes for the task (the first written bots wore "set 4, the highest", the crossbow, to cast in). */
        fun kit(): String {
            fun n(id: Int) = core.cache.def.impl.ItemDefinition.forId(id).name
            val gear = sets.withIndex().joinToString("; ") { (i, s) -> "gear ${i + 1}: ${s.joinToString(", ") { n(it) }}" }
            val pots = potions.withIndex().filter { it.value.second > 0 }.joinToString(", ") { (i, p) -> "${i + 1}: ${n(p.first[0])} x${p.second}" }
            return "The fight starts in gear 1. $gear" + (ammo?.let { " (${it.second} ${n(it.first)} in the ammo slot whatever is worn)" } ?: "") +
                (if (items.isEmpty()) "" else ". Single items by their own heads: ${items.withIndex().joinToString(", ") { (i, id) -> "item${i + 1}: ${n(id)}" }}") +
                ". Food: $foods ${n(food)}; combo food: $combos ${n(combo)}. Potions by the drink head's number: $pots." +
                (if (runes.isEmpty()) "" else " Runes: ${runes.joinToString(", ") { "${it.second} ${n(it.first)}" }}.") +
                " Stats: ${stats.entries.joinToString(", ") { "${it.key} ${it.value}" }}."
        }

        fun fixture(at: Location): Map<String, Any?> = mapOf(
            "stats" to stats,
            "quests" to quests.associateWith { 100 },
            // straight into its slots: the equip handler wants a free slot each
            "worn" to sets[0].map { mapOf("id" to it) } + listOfNotNull(ammo?.let { (id, n) -> mapOf("id" to id, "count" to n) }),
            "inventory" to (sets.drop(1).flatten() + items).filter { it !in sets[0] }.distinct().map { mapOf("id" to it) } +
                potions.filter { it.second > 0 }.map { (ids, k) -> mapOf("id" to ids[0], "count" to k) } + runes.map { (id, n) -> mapOf("id" to id, "count" to n) } +
                listOf(food to foods, combo to combos).filter { it.second > 0 }.map { (id, n) -> mapOf("id" to id, "count" to n) }, // the F2P kit carries no karambwans
            "spellbook" to spellbook, "prayerBook" to if (curses) "curses" else "standard",
            "bank" to emptyList<Any>(), "specialEnergy" to 100, "prayerPoints" to (stats["Prayer"] ?: 1),
            "x" to at.x, "y" to at.y, "z" to at.z) + (if (attributes.isEmpty()) emptyMap() else mapOf("attributes" to attributes))

        /** What duel_mixed's info tells of a side's draw. */
        fun info(): Map<String, Any?> = linkedMapOf("build" to name, "stats" to stats, "tier_down" to tierDown, "food" to foods, "combo" to combos)
    }

    /** Stage 1: the 1-defence melee pure (whip and a dragon dagger's specials, sharks and karambwans, super sets). */
    val PURE = Build("pure",
        mapOf("Attack" to 75, "Strength" to 99, "Defence" to 1, "Hitpoints" to 90, "Prayer" to 52, "Ranged" to 1, "Magic" to 1),
        listOf(listOf(Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568, Items.MONKS_ROBE_544, Items.MONKS_ROBE_542,
            Items.LEATHER_GLOVES_1059, Items.CLIMBING_BOOTS_3105), listOf(Items.DRAGON_DAGGERP_PLUS_PLUS_5698)),
        Items.SHARK_385, 19, Items.COOKED_KARAMBWAN_3144, 4,
        listOf(listOf(Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149) to 1,
            listOf(Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161) to 1,
            listOf(Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143) to 2),
        listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES),
        quests = listOf("Lost City"),
        arenaRules = arrayOf(content.minigame.duel.DuelRule.NO_RANGE, content.minigame.duel.DuelRule.NO_MAGIC))

    /** Stage 2: the 1-defence tribrid on the Ancient spellbook. Nothing it wears asks for Defence. Set 1, worn at the start:
     *  the mage set (ancient staff, Zamorak cape, amulet of magic; Zamorak robes, leather gloves and climbing boots stay on
     *  through every switch), diamond bolts (e) in the ammo slot throughout; set 2 melee (whip, amulet of strength,
     *  obsidian cape); set 3 the dragon dagger(p++) with the same amulet and cape; set 4 range (rune crossbow, amulet of
     *  glory). A switch is at most three clicks. Runes for 20 ice barrages and 10 blood barrages; potions super attack,
     *  super strength, two prayer, ranging (the fourth kind), two Saradomin brews and a super restore (kinds 5 and 6,
     *  taking three of the sharks' slots); 7 sharks and 3 karambwans fill the 28 slots. Smite (52 Prayer) is open on the
     *  protect head. Left out on purpose: Piety (70 Prayer, 70 Defence and King's Ransom, which a 1-defence build cannot
     *  have), Vengeance (Lunar and 40 Defence; this build is on Ancients: a Lunar build would be a stage of its own) and
     *  Teleblock (nothing to block in a closed ring). */
    val TRIBRID = Build("tribrid",
        mapOf("Attack" to 75, "Strength" to 99, "Defence" to 1, "Hitpoints" to 90, "Prayer" to 52, "Ranged" to 99, "Magic" to 94),
        listOf(listOf(Items.ANCIENT_STAFF_4675, Items.ZAMORAK_CAPE_2414, Items.AMULET_OF_MAGIC_1727, Items.ZAMORAK_ROBE_1035, Items.ZAMORAK_ROBE_1033,
            Items.LEATHER_GLOVES_1059, Items.CLIMBING_BOOTS_3105),
            listOf(Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568),
            listOf(Items.DRAGON_DAGGERP_PLUS_PLUS_5698, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568),
            listOf(Items.RUNE_CROSSBOW_9185, Items.AMULET_OF_GLORY4_1712)),
        Items.SHARK_385, 7, Items.COOKED_KARAMBWAN_3144, 3,
        listOf(listOf(Items.SUPER_ATTACK4_2436, Items.SUPER_ATTACK3_145, Items.SUPER_ATTACK2_147, Items.SUPER_ATTACK1_149) to 1,
            listOf(Items.SUPER_STRENGTH4_2440, Items.SUPER_STRENGTH3_157, Items.SUPER_STRENGTH2_159, Items.SUPER_STRENGTH1_161) to 1,
            listOf(Items.PRAYER_POTION4_2434, Items.PRAYER_POTION3_139, Items.PRAYER_POTION2_141, Items.PRAYER_POTION1_143) to 2,
            listOf(Items.RANGING_POTION4_2444, Items.RANGING_POTION3_169, Items.RANGING_POTION2_171, Items.RANGING_POTION1_173) to 1,
            listOf(Items.SARADOMIN_BREW4_6685, Items.SARADOMIN_BREW3_6687, Items.SARADOMIN_BREW2_6689, Items.SARADOMIN_BREW1_6691) to 2,
            listOf(Items.SUPER_RESTORE4_3024, Items.SUPER_RESTORE3_3026, Items.SUPER_RESTORE2_3028, Items.SUPER_RESTORE1_3030) to 1),
        listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES),
        quests = listOf("Lost City", "Desert Treasure"), spellbook = "ancient", steps = true, ammo = Items.DIAMOND_BOLTS_E_9243 to 100, smite = true,
        // ice barrage: 2 blood, 4 death, 6 water; blood barrage: 1 soul, 4 blood, 4 death
        runes = listOf(Items.DEATH_RUNE_560 to 120, Items.BLOOD_RUNE_565 to 80, Items.WATER_RUNE_555 to 120, Items.SOUL_RUNE_566 to 10))

    /** Stage 4: the 1-defence NH tribrid, [TRIBRID]'s stats, book, runes and food with a kit switched item by item. Worn at
     *  the start: ancient staff, Zamorak cape, amulet of glory, Zamorak robes, leather gloves, climbing boots, diamond
     *  bolts (e). Carried: whip, rune crossbow, granite maul, Armadyl godsword, dragon claws, black d'hide chaps, amulet of
     *  strength, obsidian cape. The item heads click, in this order: the six weapons (staff, whip, crossbow, maul,
     *  godsword, claws), the chaps and the robe bottom, the glory and the amulet of strength, the Zamorak and the obsidian
     *  cape. The gear head's sets stay for whole switches: 1 magic, 2 melee, 3 the godsword (the special the engine plays
     *  through an ordinary swing: the maul's goes out on the bar's click, the claws' four hits land on one tick), 4 range
     *  (crossbow and chaps). The potion kinds keep [TRIBRID]'s numbers, so kind 3 (prayer) is carried 0 times: the super
     *  restore is its prayer. Eagle Eye and Mystic Might are the boost head's options 3 and 4. */
    val NH = Build("nh", TRIBRID.stats,
        listOf(listOf(Items.ANCIENT_STAFF_4675, Items.ZAMORAK_CAPE_2414, Items.AMULET_OF_GLORY4_1712, Items.ZAMORAK_ROBE_1035, Items.ZAMORAK_ROBE_1033,
            Items.LEATHER_GLOVES_1059, Items.CLIMBING_BOOTS_3105),
            listOf(Items.ABYSSAL_WHIP_4151, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568),
            listOf(Items.ARMADYL_GODSWORD_11694, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568),
            listOf(Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_CHAPS_2497)),
        TRIBRID.food, 7, TRIBRID.combo, 3,
        TRIBRID.potions.mapIndexed { k, (ids, n) -> ids to (if (k == 2) 0 else n) },
        TRIBRID.boosts,
        quests = listOf("Desert Treasure"), spellbook = "ancient", steps = true, ammo = TRIBRID.ammo, smite = true, runes = TRIBRID.runes,
        styleBoosts = listOf(PrayerType.EAGLE_EYE, PrayerType.MYSTIC_MIGHT),
        items = listOf(Items.ANCIENT_STAFF_4675, Items.ABYSSAL_WHIP_4151, Items.RUNE_CROSSBOW_9185, Items.GRANITE_MAUL_4153, Items.ARMADYL_GODSWORD_11694,
            Items.DRAGON_CLAWS_14484, Items.BLACK_DHIDE_CHAPS_2497, Items.ZAMORAK_ROBE_1033, Items.AMULET_OF_GLORY4_1712, Items.AMULET_OF_STRENGTH_1725,
            Items.ZAMORAK_CAPE_2414, Items.OBSIDIAN_CAPE_6568))

    /** Worn through every switch of the [MAIN]: helm of neitiznot, amulet of fury, fire cape, Barrows gloves, dragon boots, berserker ring. */
    private val MAIN_WORN = listOf(Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570, Items.GLOVES_7462,
        Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737)

    /** A 2009 main, 99 in every combat stat and Prayer, on the Ancient spellbook with Piety
     *  (King's Ransom's prayer: the fixture marks the Knight Waves done). Nothing it switches degrades (no Barrows: their
     *  ids change in a fight, the item heads click by id). Set 1, worn at the start: ancient staff, infinity top and
     *  bottoms, mage's book, with [MAIN_WORN] on throughout and diamond bolts (e) in the ammo slot; set 2 melee (whip,
     *  Bandos chestplate and tassets, dragonfire shield); set 3 the Armadyl godsword (two-handed: the shield comes off) in
     *  the Bandos; set 4 range (rune crossbow, black d'hide body and chaps, dragonfire shield). The item heads click, in
     *  this order: staff, whip, crossbow, godsword, infinity top, infinity bottoms, Bandos chestplate, tassets, black d'hide
     *  body, chaps, dragonfire shield, mage's book. [TRIBRID]'s runes and potion kinds (super attack, super strength, no
     *  prayer potion, ranging, two brews, a super restore), 6 sharks and 3 karambwans: 27 slots, one free for the shield
     *  a godsword takes off. Eagle Eye and Mystic Might are the boost head's 3 and 4, Smite is open. */
    val MAIN = Build("main",
        mapOf("Attack" to 99, "Strength" to 99, "Defence" to 99, "Hitpoints" to 99, "Prayer" to 99, "Ranged" to 99, "Magic" to 99),
        listOf(listOf(Items.ANCIENT_STAFF_4675, Items.INFINITY_TOP_6916, Items.INFINITY_BOTTOMS_6924, Items.MAGES_BOOK_6889) + MAIN_WORN,
            listOf(Items.ABYSSAL_WHIP_4151, Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726, Items.DRAGONFIRE_SHIELD_11283),
            listOf(Items.ARMADYL_GODSWORD_11694, Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726),
            listOf(Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497, Items.DRAGONFIRE_SHIELD_11283)),
        TRIBRID.food, 6, TRIBRID.combo, 3,
        TRIBRID.potions.mapIndexed { k, (ids, _) -> ids to listOf(1, 1, 0, 1, 2, 1)[k] },
        listOf(PrayerType.PIETY),
        quests = listOf("Desert Treasure"), spellbook = "ancient", steps = true, ammo = TRIBRID.ammo, smite = true, runes = TRIBRID.runes,
        styleBoosts = listOf(PrayerType.EAGLE_EYE, PrayerType.MYSTIC_MIGHT),
        items = listOf(Items.ANCIENT_STAFF_4675, Items.ABYSSAL_WHIP_4151, Items.RUNE_CROSSBOW_9185, Items.ARMADYL_GODSWORD_11694,
            Items.INFINITY_TOP_6916, Items.INFINITY_BOTTOMS_6924, Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726,
            Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497, Items.DRAGONFIRE_SHIELD_11283, Items.MAGES_BOOK_6889),
        attributes = mapOf(content.quest.kingsransom.KnightWaves.ATTR_DONE to true))

    val builds = listOf(PURE, TRIBRID, NH, MAIN).associateBy { it.name }

    // ---- more builds: kits a lesson fixes a side to (env_reset kit, kits), never in duel_mixed's draw ----

    /** [TRIBRID]'s potion kinds at [n] 4-dose potions each (super attack, super strength, prayer, ranging, brew, restore). */
    private fun pots(vararg n: Int) = TRIBRID.potions.mapIndexed { k, (ids, _) -> ids to n[k] }
    private fun stats(att: Int, str: Int, def: Int, hp: Int, prayer: Int, ranged: Int, magic: Int) =
        mapOf("Attack" to att, "Strength" to str, "Defence" to def, "Hitpoints" to hp, "Prayer" to prayer, "Ranged" to ranged, "Magic" to magic)
    private val MELEE_BOOSTS = listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES)
    private val DBOLTS = Items.DIAMOND_BOLTS_E_9243 to 100
    /** Vengeance's runes on the Lunar kits, for 20 casts (4 astral, 2 death, 10 earth a cast). */
    val VENGE_RUNES = listOf(Items.ASTRAL_RUNE_9075 to 80, Items.DEATH_RUNE_560 to 40, Items.EARTH_RUNE_557 to 200)

    /** A 2009 berserker (45 Defence) at three tiers, on Lunar with Vengeance's runes (in three sharks' room,
     *  so a kit keeps its free slot for a two-handed special). Budget at its lowest levels (60 Attack, 43 Prayer):
     *  berserker helm, fighter torso, rune legs, boots and gloves, rune defender, ring of recoil, dragon scimitar, the
     *  dragon dagger's special. Mid (75 Attack, 52 Prayer): the whip, Barrows gloves, fury and fire cape, climbing boots (dragon boots ask 60 Defence), the ring of
     *  recoil, the godsword's and the maul's specials. Best in slot (55 Prayer, the spirit shield's): corrupt Vesta's
     *  longsword, spirit shield, berserker ring (recoil stays with the budget and mid kits), a rune crossbow switch
     *  (70 Ranged, Eagle Eye), the claws' and maul's specials. */
    val ZERKER_BUDGET = Build("zerker_budget", stats(60, 99, 45, 90, 43, 1, 94),
        listOf(listOf(Items.DRAGON_SCIMITAR_4587, Items.BERSERKER_HELM_3751, Items.FIGHTER_TORSO_10551, Items.RUNE_PLATELEGS_1079, Items.RUNE_BOOTS_4131,
            Items.GLOVES_7460, Items.RUNE_DEFENDER_8850, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568, Items.RING_OF_RECOIL_2550)),
        Items.SHARK_385, 13, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 2, 0, 2, 1), MELEE_BOOSTS,
        quests = listOf("Lost City", "Monkey Madness"), spellbook = "lunar", steps = true, runes = VENGE_RUNES, items = listOf(Items.DRAGON_DAGGERP_PLUS_PLUS_5698), ring = true)
    private val ZERKER_WORN = listOf(Items.FIGHTER_TORSO_10551, Items.RUNE_PLATELEGS_1079, Items.CLIMBING_BOOTS_3105, Items.GLOVES_7462)
    val ZERKER_MID = Build("zerker_mid", stats(75, 99, 45, 95, 52, 1, 94),
        listOf(listOf(Items.ABYSSAL_WHIP_4151, Items.BERSERKER_HELM_3751) + ZERKER_WORN + listOf(Items.RUNE_DEFENDER_8850, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
            Items.RING_OF_RECOIL_2550)),
        Items.SHARK_385, 11, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 2, 0, 2, 1), MELEE_BOOSTS,
        spellbook = "lunar", steps = true, smite = true, runes = VENGE_RUNES, items = listOf(Items.ARMADYL_GODSWORD_11694, Items.GRANITE_MAUL_4153), ring = true)
    private fun bis(name: String, helm: Int) = Build(name, stats(75, 99, if (helm == Items.BERSERKER_HELM_3751) 45 else 40, 99, 55, 70, 94),
        listOf(listOf(Items.CORRUPT_VESTAS_LONGSWORD_13923, helm) + ZERKER_WORN + listOf(Items.SPIRIT_SHIELD_13734, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
            Items.BERSERKER_RING_6737), listOf(Items.RUNE_CROSSBOW_9185)),
        Items.SHARK_385, 9, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 2, 1, 2, 1), MELEE_BOOSTS,
        quests = listOf("Summer's End"), // the spirit shield's, put back on after the claws or maul
        spellbook = "lunar", steps = true, ammo = DBOLTS, smite = true, styleBoosts = listOf(PrayerType.EAGLE_EYE), runes = VENGE_RUNES,
        items = listOf(Items.DRAGON_CLAWS_14484, Items.GRANITE_MAUL_4153), ring = true)
    val ZERKER_BIS = bis("zerker_bis", Items.BERSERKER_HELM_3751)

    /** A 2009 rune pure (40 Defence), Lunar too with Vengeance's runes: budget in rune armour with the dragon scimitar
     *  and dagger and a ring of recoil; mid with the whip, fighter torso, Barrows gloves, glory, the ring of recoil, the
     *  maul's and dagger's specials; best in slot the berserker's without the helm (a rune full helm: the berserker helm
     *  asks 45). */
    val RUNEPURE_BUDGET = Build("runepure_budget", stats(60, 99, 40, 85, 43, 1, 94),
        listOf(listOf(Items.DRAGON_SCIMITAR_4587, Items.RUNE_FULL_HELM_1163, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.RUNE_BOOTS_4131,
            Items.GLOVES_7460, Items.RUNE_DEFENDER_8850, Items.AMULET_OF_STRENGTH_1725, Items.OBSIDIAN_CAPE_6568, Items.RING_OF_RECOIL_2550)),
        Items.SHARK_385, 13, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 2, 0, 2, 1), MELEE_BOOSTS,
        quests = listOf("Lost City", "Monkey Madness"), spellbook = "lunar", steps = true, runes = VENGE_RUNES, items = listOf(Items.DRAGON_DAGGERP_PLUS_PLUS_5698), ring = true)
    val RUNEPURE_MID = Build("runepure_mid", stats(70, 99, 40, 90, 52, 1, 94),
        listOf(listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_FULL_HELM_1163) + ZERKER_WORN + listOf(Items.RUNE_DEFENDER_8850, Items.AMULET_OF_GLORY4_1712, Items.OBSIDIAN_CAPE_6568,
            Items.RING_OF_RECOIL_2550)),
        Items.SHARK_385, 11, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 2, 0, 2, 1), MELEE_BOOSTS,
        quests = listOf("Lost City"), spellbook = "lunar", steps = true, smite = true, runes = VENGE_RUNES, items = listOf(Items.GRANITE_MAUL_4153, Items.DRAGON_DAGGERP_PLUS_PLUS_5698), ring = true)
    val RUNEPURE_BIS = bis("runepure_bis", Items.RUNE_FULL_HELM_1163)

    /** A 2009 med (70 Defence, 75 Attack, 70 Prayer for Piety, 70 Ranged, 94 Magic). Budget: melee in rune with the
     *  whip, a black d'hide and rune crossbow switch, the maul's special. Mid: a hybrid on Ancients, the mage set
     *  (ancient staff, mystic) worn with neitiznot, fury, fire cape, Barrows gloves, dragon boots and rune defender
     *  throughout, melee (whip, rune body and legs), range (crossbow, black d'hide), the godsword's and maul's
     *  specials. Best in slot: infinity and mage's book, corrupt Vesta's longsword in Bandos, the godsword and claws.
     *  Barrows armour is left out (its pieces change id in a fight, and a set switches by id). The budget kit, which
     *  casts nothing else, fights on Lunar with Vengeance's runes and a ring of recoil (the main budget kit, which is the
     *  med's); mid and best in slot stay on Ancients for the barrages. */
    private val MED_WORN = listOf(Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732)
    private val RANGE_SET = listOf(Items.RUNE_CROSSBOW_9185, Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497)
    val MED_BUDGET = Build("med_budget", stats(75, 99, 70, 99, 70, 70, 94),
        listOf(listOf(Items.ABYSSAL_WHIP_4151, Items.HELM_OF_NEITIZNOT_10828, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.DRAGON_BOOTS_11732,
            Items.GLOVES_7462, Items.RUNE_DEFENDER_8850, Items.AMULET_OF_GLORY4_1712, Items.OBSIDIAN_CAPE_6568, Items.RING_OF_RECOIL_2550), RANGE_SET),
        Items.SHARK_385, 9, Items.COOKED_KARAMBWAN_3144, 4, pots(1, 1, 1, 1, 2, 1), listOf(PrayerType.PIETY),
        quests = listOf("Dragon Slayer"), spellbook = "lunar", steps = true, ammo = DBOLTS, smite = true, styleBoosts = listOf(PrayerType.EAGLE_EYE), runes = VENGE_RUNES,
        items = listOf(Items.GRANITE_MAUL_4153), attributes = MAIN.attributes, ring = true)
    val MED_MID = Build("med_mid", stats(75, 99, 70, 99, 70, 70, 94),
        listOf(listOf(Items.ANCIENT_STAFF_4675, Items.MYSTIC_ROBE_TOP_4091, Items.MYSTIC_ROBE_BOTTOM_4093) + MED_WORN + Items.RUNE_DEFENDER_8850,
            listOf(Items.ABYSSAL_WHIP_4151, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079), RANGE_SET),
        Items.SHARK_385, 6, Items.COOKED_KARAMBWAN_3144, 3, pots(1, 1, 0, 1, 2, 1), listOf(PrayerType.PIETY),
        quests = listOf("Desert Treasure", "Dragon Slayer"), spellbook = "ancient", steps = true, ammo = DBOLTS, runes = TRIBRID.runes, smite = true,
        styleBoosts = listOf(PrayerType.EAGLE_EYE, PrayerType.MYSTIC_MIGHT), items = listOf(Items.ARMADYL_GODSWORD_11694, Items.GRANITE_MAUL_4153),
        attributes = MAIN.attributes, ring = true)
    val MED_BIS = Build("med_bis", stats(75, 99, 70, 99, 70, 70, 94),
        listOf(listOf(Items.ANCIENT_STAFF_4675, Items.INFINITY_TOP_6916, Items.INFINITY_BOTTOMS_6924, Items.MAGES_BOOK_6889) + MED_WORN + Items.BERSERKER_RING_6737,
            listOf(Items.CORRUPT_VESTAS_LONGSWORD_13923, Items.BANDOS_CHESTPLATE_11724, Items.BANDOS_TASSETS_11726, Items.RUNE_DEFENDER_8850),
            RANGE_SET + Items.RUNE_DEFENDER_8850),
        Items.SHARK_385, 6, Items.COOKED_KARAMBWAN_3144, 3, pots(1, 1, 0, 0, 2, 1), listOf(PrayerType.PIETY),
        quests = listOf("Desert Treasure"), spellbook = "ancient", steps = true, ammo = DBOLTS, runes = TRIBRID.runes, smite = true,
        styleBoosts = listOf(PrayerType.EAGLE_EYE, PrayerType.MYSTIC_MIGHT), items = listOf(Items.ARMADYL_GODSWORD_11694, Items.DRAGON_CLAWS_14484),
        attributes = MAIN.attributes, ring = true)

    /** A 2009 void ranger (42 in each combat stat, 22 Prayer; 70 Ranged for the crossbow, 50 Attack and Strength for the
     *  maul): void top, robe, gloves and ranger helm (the set's effect: a tenth more ranged accuracy and strength), rune
     *  crossbow with diamond bolts (e), Ava's accumulator, a rune kiteshield; a rune scimitar set for the maul's special.
     *  22 Prayer reaches no protection prayer and no Eagle Eye: Superhuman Strength and Improved Reflexes. */
    val VOID = Build("void", stats(50, 50, 42, 70, 22, 70, 42),
        listOf(listOf(Items.RUNE_CROSSBOW_9185, Items.VOID_RANGER_HELM_11664, Items.VOID_KNIGHT_TOP_8839, Items.VOID_KNIGHT_ROBE_8840, Items.VOID_KNIGHT_GLOVES_8842,
            Items.AMULET_OF_GLORY4_1712, Items.AVAS_ACCUMULATOR_10499, Items.CLIMBING_BOOTS_3105, Items.RUNE_KITESHIELD_1201),
            listOf(Items.RUNE_SCIMITAR_1333, Items.AMULET_OF_STRENGTH_1725)),
        Items.SHARK_385, 15, Items.COOKED_KARAMBWAN_3144, 4, pots(0, 1, 0, 1, 2, 1), listOf(PrayerType.SUPERHUMAN_STRENGTH, PrayerType.IMPROVED_REFLEXES),
        steps = true, ammo = DBOLTS, items = listOf(Items.GRANITE_MAUL_4153), ring = true)

    /** A 2009 free-to-play fighter (40 Attack and Defence, 31 Prayer): rune armour and kiteshield, rune scimitar, amulet
     *  of strength, a maple shortbow with adamant arrows; swordfish. No specials, Smite, Ancients, karambwans or
     *  members' potions (the potion head's kinds are all members'), and 31 Prayer reaches no protection prayer:
     *  Ultimate Strength and Improved Reflexes. */
    val F2P = Build("f2p", stats(40, 90, 40, 80, 31, 40, 1),
        listOf(listOf(Items.RUNE_SCIMITAR_1333, Items.RUNE_FULL_HELM_1163, Items.RUNE_PLATEBODY_1127, Items.RUNE_PLATELEGS_1079, Items.RUNE_KITESHIELD_1201,
            Items.AMULET_OF_STRENGTH_1725, Items.LEATHER_GLOVES_1059), listOf(Items.MAPLE_SHORTBOW_853)),
        Items.SWORDFISH_373, 26, Items.COOKED_KARAMBWAN_3144, 0, pots(0, 0, 0, 0, 0, 0), listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.IMPROVED_REFLEXES),
        steps = true, ammo = Items.ADAMANT_ARROW_890 to 100, ring = true)

    /** These kits in the kernel's order (kit ids 5-15: 0-3 are [MIXED]'s, 4 none of them). */
    val MORE = listOf(ZERKER_BUDGET, ZERKER_MID, ZERKER_BIS, RUNEPURE_BUDGET, RUNEPURE_MID, RUNEPURE_BIS, MED_BUDGET, MED_MID, MED_BIS, VOID, F2P)

    /** [NH] with the best-in-slot NH range, the dark bow (Descent of Darkness) and dragon arrows in place of the
     *  rune crossbow and its bolts (one ammo slot: a crossbow and a bow cannot share it), for duel_macro's stack options
     *  (env_reset `stack`: attack 5, the ranged set's special; melee 6, the granite maul's special twice in one tick).
     *  Kernel kit id 16. */
    val NH_DBOW = Build("nh_dbow", NH.stats,
        NH.sets.take(3) + listOf(listOf(Items.DARK_BOW_11235, Items.BLACK_DHIDE_CHAPS_2497)),
        NH.food, NH.foods, NH.combo, NH.combos, NH.potions, NH.boosts,
        quests = NH.quests, spellbook = NH.spellbook, steps = true, ammo = Items.DRAGON_ARROW_11212 to 100, smite = true, runes = NH.runes,
        styleBoosts = NH.styleBoosts, items = NH.items.map { if (it == Items.RUNE_CROSSBOW_9185) Items.DARK_BOW_11235 else it }, ring = true)
    /** The stack options' kits (kernel ids from 16), kept out of [MORE] so files written with [MORE] read as they did. */
    val STACK = listOf(NH_DBOW)
    // ---- duel_mixed: a build drawn per side per episode ----

    /** The builds duel_mixed draws from, evenly. */
    val MIXED = listOf(PURE, TRIBRID, NH, MAIN)
    /** Every kit a side can be fixed to by name. */
    val KITS = MIXED + MORE + STACK
    /** The share of draws whose kit goes a tier down. */
    const val TIER_DOWN_SHARE = 0.25
    /** A tier down: each piece of a kit that has one swaps for the piece a step below it, sets and item heads alike (a
     *  piece with none stays: the specials' weapons, the staff and crossbow the spells and bolts need). */
    val TIER_DOWN = mapOf(
        Items.ABYSSAL_WHIP_4151 to Items.DRAGON_SCIMITAR_4587,
        Items.BANDOS_CHESTPLATE_11724 to Items.DRAGON_CHAINBODY_3140, Items.BANDOS_TASSETS_11726 to Items.DRAGON_PLATELEGS_4087,
        Items.INFINITY_TOP_6916 to Items.MYSTIC_ROBE_TOP_4091, Items.INFINITY_BOTTOMS_6924 to Items.MYSTIC_ROBE_BOTTOM_4093,
        Items.BLACK_DHIDE_BODY_2503 to Items.RED_DHIDE_BODY_2501, Items.BLACK_DHIDE_CHAPS_2497 to Items.RED_DHIDE_CHAPS_2495,
        Items.DRAGONFIRE_SHIELD_11283 to Items.RUNE_DEFENDER_8850, Items.AMULET_OF_FURY_6585 to Items.AMULET_OF_GLORY4_1712,
        Items.AMULET_OF_GLORY4_1712 to Items.AMULET_OF_POWER_1731, Items.FIRE_CAPE_6570 to Items.OBSIDIAN_CAPE_6568,
        Items.HELM_OF_NEITIZNOT_10828 to Items.RUNE_FULL_HELM_1163, Items.DRAGON_BOOTS_11732 to Items.RUNE_BOOTS_4131)
    /** The stats a draw varies, each by up to [SPREAD] either way. */
    private val VARIED = listOf("Attack", "Strength", "Defence", "Hitpoints", "Ranged", "Magic", "Prayer")
    const val SPREAD = 10

    /** duel_mixed's draw for one side: one of [MIXED], varied ([vary]); from [rng] (the world's generator, which a
     *  lockstep reset seeds: each episode its own draw, the same again from the same seed). */
    fun draw(rng: java.util.Random): Build = vary(MIXED[rng.nextInt(MIXED.size)], rng)

    /** A mixed-build task's side fixed to one of [MIXED] by [name] (pure, tribrid, nh, main), null for another: the kit
     *  as a draw gives it with nothing moved (its own stats, food and tier; steps and Smite open, as every draw's), fought
     *  under that kit's own rules, as its stretch of the champions' wall is (env_reset kit: a wall champion, a live match).
     *  One of [MORE] by its name: the kit as defined (its own Smite; steps open, inside the fight zone). */
    fun kit(name: String): Build? = tier(name) ?: (if ('=' in name) loadout(name, fought = true) else null) ?: (MORE + STACK).firstOrNull { it.name == name } ?: Roles.kit(name) ?: MIXED.firstOrNull { it.name == name }?.let { b ->
        Build(b.name, b.stats, b.sets, b.food, b.foods, b.combo, b.combos, b.potions, b.boosts, quests = b.quests,
            spellbook = b.spellbook, steps = true, ammo = b.ammo, runes = b.runes, arenaRules = b.arenaRules, smite = true,
            styleBoosts = b.styleBoosts, items = b.items, attributes = b.attributes, ring = true)
    }

    /** What a food heals (the kernel's table, research/rl/kernel duel::gear::heal: the kits' and the bots' foods), 0 for another. */
    internal val HEALS = mapOf(Items.SHARK_385 to 20, Items.SWORDFISH_373 to 14, Items.LOBSTER_379 to 12, Items.TROUT_333 to 7, Items.COOKED_KARAMBWAN_3144 to 18)

    /** A loadout as the kernel's wide gear draw writes it (research/rl/kernel duel::gear, Build::text): stats (attack, defence,
     *  strength, hitpoints, ranged, prayer, magic), sets (set 0 worn, "/" between sets), items, food and karambwans (id x n),
     *  each potion kind's 4-dose potions ([TRIBRID]'s kinds), the melee boosts (PrayerType ordinals), Eagle Eye, Mystic
     *  Might, Smite, the ammunition, the barrages' runes, the book and the quests its pieces ask, then the Ancient Curses
     *  when it prays them (curses=1: the boosts are curses, Eagle Eye, Mystic Might and Smite stand for Leech Ranged, Leech
     *  Magic and Soul Split) and (the arms) its other runes when it carries any (more_runes: id x count each), ";" between fields. Named
     *  "drawn" (none of the kit entry's builds), fought as a draw is (steps open, inside the fight zone); with Piety the
     *  Knight Waves done, as [MAIN]'s. Null for text that is no loadout. [fought]: its PvP armour (Vesta's, Statius's,
     *  Zuriel's, Morrigan's) as a fight leaves it, its "(deg)" twin, which fights the same for an hour of combat: a piece
     *  turns into it at its first use (EquipmentDegrader), and the heads, which find a set's pieces by id, would lose it. */
    fun loadout(text: String, fought: Boolean = false): Build? = try {
        fun worn(id: Int) = if (!fought) id else content.item.EquipmentDegrader.setList.firstOrNull { it.size == 2 && it[0] == id }?.get(1) ?: id
        val f = text.split(';').map { it.split('=', limit = 2) }.filter { it.size == 2 }.associate { it[0] to it[1] }
        fun ints(k: String) = f.getValue(k).let { v -> if (v.isEmpty()) emptyList() else v.split(',').map { it.toInt() } }
        fun pair(k: String) = f.getValue(k).split('x').let { it[0].toInt() to it[1].toInt() }
        val st = ints("stats").also { require(it.size == 7) }
        val stats = linkedMapOf("Attack" to st[0], "Defence" to st[1], "Strength" to st[2], "Hitpoints" to st[3], "Ranged" to st[4], "Prayer" to st[5], "Magic" to st[6])
        // a Stealing Creation loadout's skills, in the game's order (Sc.SKILLS)
        f["skills"]?.split(',')?.map { it.toInt() }?.also { require(it.size == Sc.SKILLS.size) }?.forEachIndexed { k, v -> stats[Skills.SKILL_NAME[Sc.SKILLS[k]]] = v }
        val sets = f.getValue("sets").split('/').map { s -> if (s.isEmpty()) emptyList() else s.split(',').map { worn(it.toInt()) } }
        val (food, foods) = pair("food"); val (combo, combos) = pair("combo")
        val boosts = ints("boosts").map { PrayerType.values()[it] }
        val book = f.getValue("book")
        val curses = f["curses"] == "1"
        Build(DRAWN, stats, sets, food, foods, combo, combos, pots(*ints("pots").toIntArray()), boosts,
            quests = f["quests"]?.split(',')?.filter { it.isNotEmpty() } ?: emptyList(), spellbook = book, steps = true, ammo = pair("ammo").takeIf { it.first > 0 },
            runes = (if (f["runes"] == "1") TRIBRID.runes else emptyList()) + (if (book == "lunar") VENGE_RUNES else emptyList()) +
                (f["more_runes"]?.split(',')?.map { r -> r.split('x').let { it[0].toInt() to it[1].toInt() } } ?: emptyList()), arenaRules = TRIBRID.arenaRules,
            smite = f["smite"] == "1", styleBoosts = listOfNotNull((if (curses) PrayerType.LEECH_RANGED else PrayerType.EAGLE_EYE).takeIf { f["eagle"] == "1" },
                (if (curses) PrayerType.LEECH_MAGIC else PrayerType.MYSTIC_MIGHT).takeIf { f["mystic"] == "1" }),
            items = ints("items").map(::worn), attributes = if (PrayerType.PIETY in boosts) MAIN.attributes else emptyMap(), ring = true, curses = curses)
    } catch (x: RuntimeException) { null }

    /** [p]'s loadout as it stands (env_seat's duel: a player or bot seated in its own gear, nothing changed): what
     *  it wears is set 0; each weapon it carries of a style no set has yet (a staff, a ranged weapon, a melee weapon that is
     *  no special's) a set of its own with the carried pieces whose attack bonuses favour that style, at most four sets;
     *  the specials' weapons and the other carried pieces its items (at most [ITEMS]); the food it carries most of, its
     *  karambwans, each potion kind's potions, its runes and book; its levels; the melee boosts, Eagle Eye, Mystic Might
     *  and Smite its Prayer reaches (Piety with 70 Defence and the Knight Waves done). Named "own": none of the kit
     *  entry's builds, as a challenger in its own gear is ([own]). */
    fun read(p: Player): Build {
        val lv = { s: Int -> p.skills.getStaticLevel(s) }
        val stats = linkedMapOf("Attack" to lv(Skills.ATTACK), "Defence" to lv(Skills.DEFENCE), "Strength" to lv(Skills.STRENGTH), "Hitpoints" to lv(Skills.HITPOINTS),
            "Ranged" to lv(Skills.RANGE), "Prayer" to lv(Skills.PRAYER), "Magic" to lv(Skills.MAGIC))
        fun aims(id: Int): Int { val b = bonuses(id); val m = maxOf(b[0], b[1], b[2])
            return if (maxOf(m, b[3], b[4]) <= 0) -1 else if (m >= b[3] && m >= b[4]) 0 else if (b[4] >= b[3]) 1 else 2 }
        val worn = (0 until 13).mapNotNull { p.equipment[it]?.id }
        val held = p.inventory.toArray().filterNotNull().map { it.id }.distinct().filter { slot(it) in 0..12 }
        val sets = mutableListOf(worn)
        val styles = mutableSetOf(p.equipment[3]?.id?.let { itemStyle(it) } ?: 0)
        for (w in held.filter { slot(it) == 3 && it !in DuelMacro.SPECS }) {
            val st = itemStyle(w)
            if (st in styles || sets.size >= 4) continue
            styles.add(st)
            sets.add(listOf(w) + held.filter { slot(it) != 3 && aims(it) == st }.groupBy { slot(it) }.values.map { it.first() })
        }
        val items = held.filter { id -> sets.none { id in it } }.take(ITEMS)
        val food = held.filter { (HEALS[it] ?: 0) > 0 && it != Items.COOKED_KARAMBWAN_3144 }.maxByOrNull { count(p, it) } ?: Items.SHARK_385
        val prayer = lv(Skills.PRAYER)
        val piety = prayer >= 70 && lv(Skills.DEFENCE) >= 70 && p.getAttribute(content.quest.kingsransom.KnightWaves.ATTR_DONE, false) == true
        val boosts = when { piety -> listOf(PrayerType.PIETY); prayer >= 34 -> listOf(PrayerType.ULTIMATE_STRENGTH, PrayerType.INCREDIBLE_REFLEXES)
            prayer >= 16 -> listOf(PrayerType.SUPERHUMAN_STRENGTH, PrayerType.IMPROVED_REFLEXES); prayer >= 7 -> listOf(PrayerType.BURST_OF_STRENGTH, PrayerType.CLARITY_OF_THOUGHT); else -> emptyList() }
        val book = when (p.spellBookManager.spellBook) { SpellBookManager.SpellBook.ANCIENT.interfaceId -> "ancient"; SpellBookManager.SpellBook.LUNAR.interfaceId -> "lunar"; else -> "modern" }
        val runes = p.inventory.toArray().filterNotNull().filter { it.id in 554..566 || it.id == Items.ASTRAL_RUNE_9075 }.map { it.id to it.amount }
        return Build("own", stats, sets, food, count(p, food), Items.COOKED_KARAMBWAN_3144, count(p, Items.COOKED_KARAMBWAN_3144),
            TRIBRID.potions.map { (ids, _) -> ids to ids.sumOf { count(p, it) } }, boosts, spellbook = book, steps = true,
            ammo = p.equipment[13]?.let { it.id to it.amount }, runes = runes, smite = prayer >= 52,
            styleBoosts = listOfNotNull(PrayerType.EAGLE_EYE.takeIf { prayer >= 44 }, PrayerType.MYSTIC_MIGHT.takeIf { prayer >= 45 }), items = items)
    }

    /** A challenger in their own gear as a champion's side records it: none of the draw's builds (the kit entry's one-hot
     *  all 0, the opponent known by its levels and worn gear alone), counted by [b]'s food and doses. With the
     *  champion's own build, a pure champion would read a 99 resident as a pure. */
    fun own(b: Build): Build = Build("own", b.stats, b.sets, b.food, b.foods, b.combo, b.combos, b.potions, b.boosts, quests = b.quests,
        spellbook = b.spellbook, steps = b.steps, ammo = b.ammo, runes = b.runes, arenaRules = b.arenaRules, smite = b.smite,
        styleBoosts = b.styleBoosts, items = b.items, attributes = b.attributes, ring = b.ring, curses = b.curses)

    /** [b] varied: a tier down ([TIER_DOWN_SHARE] of the time); each stat in [VARIED] moved by up to [SPREAD] either way
     *  within its caps, 99 above and below the highest its kit's pieces ask, its prayers' levels (Prayer), the cast
     *  head's spells' levels for a build that carries their runes (Magic: ice barrage's 94; below it a caster lost its
     *  freeze, the one answer to a side that walks away), 10 (Hitpoints); a stat at 1 (a pure's Defence, Ranged, Magic)
     *  stays 1, as an account that never trained it; 0 to 3 of its food and 0 or 1 of its combo food left out. Fought
     *  under the tribrid's rules (all styles), with every build's steps and Smite open: one policy for every build, so
     *  none keeps the pure's closed heads; its steps stay inside the fight zone ([Build.ring]). */
    fun vary(b: Build, rng: java.util.Random): Build {
        val down = rng.nextDouble() < TIER_DOWN_SHARE
        fun swap(id: Int) = if (down) TIER_DOWN[id] ?: id else id
        val sets = b.sets.map { s -> s.map(::swap) }
        val items = b.items.map(::swap)
        val kit = (sets.flatten() + items).distinct()
        val stats = b.stats.mapValues { (skill, v) ->
            if (skill !in VARIED || v <= 1) return@mapValues v
            (v + rng.nextInt(2 * SPREAD + 1) - SPREAD).coerceIn(minOf(floor(b, kit, skill), 99), 99)
        }
        val foods = max(1, b.foods - rng.nextInt(4))
        val combos = max(0, b.combos - rng.nextInt(2))
        return Build(b.name, stats, sets, b.food, foods, b.combo, combos, b.potions, b.boosts,
            quests = b.quests + (if (Items.DRAGON_SCIMITAR_4587 in kit) listOf("Monkey Madness") else emptyList()),
            spellbook = b.spellbook, steps = true, ammo = b.ammo, runes = b.runes, arenaRules = TRIBRID.arenaRules, smite = true,
            styleBoosts = b.styleBoosts, items = items, attributes = b.attributes, tierDown = down, ring = true)
    }

    /** The lowest [skill] of [b] may go with [kit]'s pieces ([vary], [tier]): what its pieces ask, 10 Hitpoints, its
     *  highest prayer's level, ice barrage's Magic for a build that carries the barrages' runes. */
    private fun floor(b: Build, kit: List<Int>, skill: String): Int {
        val i = Skills.SKILL_NAME.indexOfFirst { it.equals(skill, true) }
        val prayers = b.boosts + b.styleBoosts + PROTECT + PrayerType.SMITE
        return maxOf(kit.maxOf { core.cache.def.impl.ItemDefinition.forId(it).getRequirement(i) },
            if (i == Skills.HITPOINTS) 10 else 1, if (i == Skills.PRAYER) prayers.maxOf { it.level } else 1,
            if (i == Skills.MAGIC && b.runes.isNotEmpty()) SPELLS.maxOf { SpellBookManager.SpellBook.ANCIENT.getSpell(it)?.level ?: 1 } else 1)
    }

    /** A wall tier (Elo tiers by click budget, levels and gear choice; rs_rl.arena TIER_KNOBS, the
     *  kernel's rsk_tier): "<kit>;levels=<n>;down=<0|1>;clicks=<n>", one of [MIXED] as [kit] fixes it, each trained stat
     *  [levels] lower held at its floor ([floor]), a tier down ([TIER_DOWN]) with down=1, its own click budget a tick
     *  (0: env_reset's). Still that kit by name (its stretch, its label, its rules, the kit entry's one-hot). Null for any
     *  other text. */
    fun tier(text: String): Build? {
        val parts = text.split(';')
        if (parts.size < 2) return null
        val b = MIXED.firstOrNull { it.name == parts[0] }?.let { kit(it.name) } ?: return null
        val f = parts.drop(1).map { it.split('=', limit = 2) }.filter { it.size == 2 }.associate { it[0] to it[1] }
        val levels = f["levels"]?.toIntOrNull() ?: 0
        val down = f["down"] == "1"
        fun swap(id: Int) = if (down) TIER_DOWN[id] ?: id else id
        val sets = b.sets.map { s -> s.map(::swap) }
        val items = b.items.map(::swap)
        val kit = (sets.flatten() + items).distinct()
        val stats = b.stats.mapValues { (skill, v) -> if (skill !in VARIED || v <= 1) v else (v - levels).coerceIn(minOf(floor(b, kit, skill), 99), 99) }
        return Build(b.name, stats, sets, b.food, b.foods, b.combo, b.combos, b.potions, b.boosts,
            quests = b.quests + (if (Items.DRAGON_SCIMITAR_4587 in kit) listOf("Monkey Madness") else emptyList()),
            spellbook = b.spellbook, steps = true, ammo = b.ammo, runes = b.runes, arenaRules = b.arenaRules, smite = true,
            styleBoosts = b.styleBoosts, items = items, attributes = b.attributes, tierDown = down, ring = true,
            clicks = f["clicks"]?.toIntOrNull() ?: 0, tierOf = b.name)
    }

    // ---- the zone ----

    private const val DEAD = "rl:duel-dead"
    private const val PARTNER = "rl:duel-partner"

    /** The fight zone: a player in it may attack only its partner; a death sets [DEAD] and nothing more. */
    object Arena : MapZone("rl duel arena", true) {
        override fun configure() { register(ZoneBorders(ANCHOR.x - RING, ANCHOR.y - RING, ANCHOR.x + RING, ANCHOR.y + RING)) }

        override fun enter(e: Entity): Boolean {
            if (e is Player) e.skullManager.isWilderness = true // what the PvP minigames set: players may fight players
            return super.enter(e)
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player) e.skullManager.isWilderness = false
            return super.leave(e, logout)
        }

        override fun continueAttack(e: Entity, target: Node, style: CombatStyle, message: Boolean): Boolean =
            e !is Player || target !is Player || (partner(e) === target && !dead(e) && !dead(target))

        override fun startDeath(e: Entity, killer: Entity?): Boolean {
            if (e !is Player) return true
            if (!dead(e)) e.setAttribute(DEAD, GameWorld.ticks)
            for (p in listOfNotNull(e, partner(e))) { p.properties.combatPulse.stop(); p.pulseManager.clear() }
            return false
        }
    }

    private var zoned = false
    private val rings = HashSet<Location>()
    /** Registers [Arena] once (a lean world has no class scan to find it), and its ring around [at] once (a play area's
     *  copy of the fight zone: PlayArea.copy). */
    fun zone(at: Location = ANCHOR) {
        if (!zoned) { ZoneBuilder.configure(Arena); zoned = true; rings.add(ANCHOR) }
        if (rings.add(at)) Arena.register(ZoneBorders(at.x - RING, at.y - RING, at.x + RING, at.y + RING))
    }

    private const val AT = "rl:duel-anchor"
    /** A side that roams (a duel seat's: [begin]'s roam): its fight zone is wherever it stands now. */
    const val ROAM = "rl:duel-roam"
    /** The middle of [p]'s fight zone: [ANCHOR], or its pair's copy of it in a play-area world. In a Duel Arena duel (a
     *  champion's, a live match) the arena's walls hold the fight: the zone is wherever [p] stands, so the macro space's
     *  moves are not held toward the RL fight zone across the map; so too for a side that roams ([ROAM]: a duel
     *  seat in a minigame or the open world), its moves relative to where it stands now. */
    fun anchor(p: Player): Location =
        if (p.getAttribute(ROAM, false) || p.getExtension<Any?>(content.minigame.duel.DuelSession::class.java) != null) p.location else p.getAttribute(AT, ANCHOR)

    /** The name of a [loadout]'s build. */
    private const val DRAWN = "drawn"
    private const val HELD = "rl:duel-held"
    /** Whether [p] fights in a loadout written out ([loadout]): its levels are the ones the text names to the fight's end, no
     *  experience raising them (Skills.addExperience); its boosts and drains are as any side's. */
    @JvmStatic fun holdsLevels(p: Player) = p.getAttribute(HELD, false)
    /** A boss, cave or Inferno player's likewise, while its set plays it in its loadout (Env). */
    fun holdLevels(p: Player, on: Boolean) { if (on) p.setAttribute(HELD, true) else p.removeAttribute(HELD) }

    private const val HITS = "rl:duel-hits"

    /** A hit on [e] (0: a miss) as the impact handler takes it: kept for its side's next step when [e] is in a duel. */
    @JvmStatic fun hit(e: Entity, damage: Int) {
        if (e !is Player || e.getAttribute<Player?>(PARTNER, null) == null) return
        e.getAttribute<MutableList<Int>?>(HITS, null)?.add(damage) ?: e.setAttribute(HITS, mutableListOf(damage))
    }

    /** The hits [p] took since the last call, in the order they landed. */
    fun hits(p: Player): List<Int> = p.getAttribute<MutableList<Int>?>(HITS, null)?.toList().also { p.removeAttribute(HITS) } ?: emptyList()

    private const val SWING = "rl:duel-swing" // on the attacker: its last swing
    private const val INCOMING = "rl:duel-incoming" // on the victim: the swings whose hits are still on their way

    /** A swing as it goes out: its tick, its style (0 melee, 1 ranged, 2 magic, as [style]), whether it is the weapon's
     *  special attack, and the tick its hit lands; for duel_macro's opponent modelling (DuelMacro) also the victim's
     *  protect prayer then (its style, -1 none: the engine applies protection as the swing goes out), the attacker's
     *  attack speed in ticks, its attack bonus type and accuracy roll as the engine computed them, and once the hit is
     *  rolled ([swung]) its damage and max hit. */
    class Swing(val tick: Int, val style: Int, val special: Boolean, val lands: Int, val prayer: Int = -1, val speed: Int = 4,
                val bonusType: Int = 0, val roll: Int = 0) {
        var damage = 0; var max = 0
    }

    private const val LOG = "rl:duel-log" // on the attacker: every swing of its fight at its partner, in order

    /** The swings [p] sent at its partner this fight, oldest first. */
    fun log(p: Player): List<Swing> = p.getAttribute<MutableList<Swing>?>(LOG, null) ?: emptyList()

    /** The overhead [p] has on, as the style it protects from (0 melee, 1 missiles, 2 magic), or -1 for none (Smite too). */
    fun overhead(p: Player) = PROTECT.indexOfFirst { p.prayer.get(it) }

    /** A swing of [e] at [v] going out, its hit [delay] ticks off (CombatPulse.swing; 0: the granite maul's, landed on the
     *  bar's click): kept on both when they are a duel's pair, for [v]'s hit on its way and for what it sees of [e]. The
     *  engine keeps a hit in flight only inside a pulse of its own, so this is where it can be seen. */
    @JvmStatic fun swing(e: Entity, v: Entity?, h: core.game.node.entity.combat.CombatSwingHandler, delay: Int) {
        if (e !is Player || v !is Player || partner(e) !== v) return
        val style = h.type?.ordinal ?: 0
        val speed = if (style == 2) 5 else e.equipment[3]?.let { def(it.id).getConfiguration(core.game.system.config.ItemConfigParser.ATTACK_SPEED, 4) } ?: 4
        val sw = Swing(GameWorld.ticks, style, h.type?.swingHandler?.getSpecial(e.equipment.getNew(3).id) === h, GameWorld.ticks + delay,
            overhead(v), speed, if (style == 2) 3 else e.properties.attackStyle?.bonusType ?: 0, h.calculateAccuracy(e))
        e.setAttribute(SWING, sw)
        DuelMacro.swung(e) // a swing on the tick of a Vengeance cast hides it
        e.getAttribute<MutableList<Swing>?>(LOG, null)?.add(sw) ?: e.setAttribute(LOG, mutableListOf(sw))
        if (delay > 0) v.getAttribute<MutableList<Swing>?>(INCOMING, null)?.add(sw) ?: v.setAttribute(INCOMING, mutableListOf(sw))
    }

    /** [e]'s swing at [v] rolled (CombatPulse.swing, after the battle state's prayers and effects): its damage and max hit
     *  go on the swing [swing] kept this tick. */
    @JvmStatic fun swung(e: Entity, v: Entity?, state: core.game.node.entity.combat.BattleState) {
        if (e !is Player || v !is Player || partner(e) !== v) return
        val sw = e.getAttribute<Swing?>(SWING, null)?.takeIf { it.tick == GameWorld.ticks } ?: return
        sw.damage = state.totalDamage; sw.max = state.spell?.getMaximumImpact(e, v, state) ?: maxOf(0, state.maximumHit) // a spell's most is its own: the magic swing puts it on no state of the attacker's
    }

    /** The damage of [p]'s hits on its way to its partner, still to land. */
    fun pending(p: Player): Int = partner(p)?.getAttribute<MutableList<Swing>?>(INCOMING, null)?.filter { it.lands >= GameWorld.ticks && it in log(p) }?.sumOf { it.damage } ?: 0

    /** Ticks until [p]'s next hit on its way to its partner lands (0: none; 1: in the coming tick), as [incoming] for the other side. */
    fun landing(p: Player): Int = partner(p)?.let { incoming(it) }?.takeIf { it in log(p) }?.let { it.lands - GameWorld.ticks + 1 } ?: 0

    /** The next hit on its way to [p]: a swing gone out whose hit has not landed (it lands in the tick numbered [Swing.lands]). */
    internal fun incoming(p: Player): Swing? {
        val all = p.getAttribute<MutableList<Swing>?>(INCOMING, null) ?: return null
        all.removeAll { it.lands < GameWorld.ticks }
        return all.minByOrNull { it.lands }
    }

    fun dead(p: Player) = p.getAttribute<Int?>(DEAD, null) != null

    /** A seat's side or its opponent dead by the game's own death (a duel seat: outside [Arena] nothing else sets [DEAD]). */
    fun fell(p: Player) { if (!dead(p)) p.setAttribute(DEAD, GameWorld.ticks) }

    /** A death in the Duel Arena's own fight (DuelArea.startDeath): a duel there ends on it, as one in [Arena] does. */
    @JvmStatic fun died(p: Player) {
        if (partner(p) != null && !dead(p)) p.setAttribute(DEAD, GameWorld.ticks)
        // an arena duellist falls back to the lobby, not to its new character's spawn in Lumbridge (it is kitted again there)
        if (arenaCharacter(p)) p.properties.spawnLocation = Location.create(3366, 3268, 0)
    }

    /** A death in a match between two RL duellists (both [arenaCharacter]s, in one DuelSession): the match ends where
     *  they stand, the loser falls (the death animation) at 0 hitpoints with no death sequence and no trip to the lobby,
     *  and both stop fighting (poison too: its ticks would open new fights); the next env_reset (rearm) kits them in place and starts the next match in the same ring.
     *  False for any other death (a person or a bot against the champion dies as the arena does it). */
    @JvmStatic fun ringOut(p: Player): Boolean {
        val s = p.getExtension<content.minigame.duel.DuelSession>(content.minigame.duel.DuelSession::class.java) ?: return false
        val o = s.getOpposite(p) ?: return false
        if (!arenaCharacter(p) || !arenaCharacter(o)) return false
        if (platform.live.Ladder.matchOf(p.username) != null) return false // a Ladder match between two champions (a tournament's) ends as any duel does
        if (!dead(p)) p.setAttribute(DEAD, GameWorld.ticks)
        for (x in listOf(p, o)) { x.properties.combatPulse.stop(); x.impactHandler.impactQueue.clear(); x.timers.removeTimer("poison") }
        p.animate(core.game.world.update.flag.context.Animation(836))
        return true
    }

    /** Names the RL arena's characters carry on a world that is not a fixtures world (the live world). */
    val ARENA_NAME = Regex("rl_[a-z0-9_]{1,9}")

    /** Whether an environment character on the live world may go by [name]: an rl_ name (the pool worlds' and the
     *  arena's matches) or a gallery champion's first name from Gallery's fixed list. A person may own an account of a
     *  listed name; that stays safe because env_reset also logs in with the environment's own password first, so such
     *  an account is refused there (and the champion takes the next name), never kitted. */
    fun arenaName(name: String): Boolean = ARENA_NAME.matches(name) || Gallery.listed(name)

    /** Whether [p] is one of the RL arena's characters (marked at its env_reset): it plays as a bot (the actor filters, the
     *  fights' tags) and is quiet on the rail. */
    fun arenaCharacter(p: Player) = p.getAttribute(ARENA, false)
    const val ARENA = "rl:arena"
    fun partner(p: Player): Player? = p.getAttribute<Player?>(PARTNER, null)

    // ---- an episode's fight ----

    /** One side of a fight: its build and what it started with; [opp]: the build its opponent's food, potions and worn
     *  items are counted by (its own, but in duel_mixed, where each side draws its own). */
    class Side(val build: Build, val foodStart: Int, val prayerStart: Double, val dosesStart: Int, var opp: Build = build) {
        var dealt = 0; var taken = 0
        /** damage dealt and taken this fight so far */
        var dealtTotal = 0; var takenTotal = 0
        var oppAte = 0; var oppDrank = 0; var oppSwitched = 0
        var lastOpp: Snapshot? = null
        /** what the opponent carried when the fight began: food, combo food, potion doses (what it has used is what is gone) */
        var oppFood = 0; var oppCombo = 0; var oppDoses = 0
        /** the opponent's swing since this side's last step, and the tick that step ended on */
        var oppSwing: Swing? = null; var since = GameWorld.ticks
        /** the tick the step before the last ended on: the last step's swings went out from it ([watch]) */
        var last = 0
        /** Attack once this tick's clicks have gone through: after a wield or a step in [act] (the engine's item click clears
         *  the attack), in duel_macro after the wield of a special, whose bar goes on first. */
        var reattack = false
        /** Forced engagement (env_reset's `engage`, [masks]): while its attack is due this side must attack, and its steps
         *  stay inside the fight zone as duel_mixed's do. */
        var engage = false
        /** duel_macro's venge head open (env_reset's `venge`, DuelMacro.masks): shut, a net trained without it plays as before. */
        var venge = false
        /** duel_macro: turn the special bar on once this tick's wield has gone through (a wield puts the bar off). */
        var respec = false
        /** duel_macro's melee 6: the granite maul's special a second time once the first has gone out. */
        var respec2 = false
        /** The tank and stack options (env_reset `tank`, `stack`): duel_macro's attack 4 (tank) and the stack options (attack 5,
         *  melee 6) open; shut otherwise, so a run without them has the masks it had. */
        var tank = false; var stack = false
        /** The arms (env_reset `arms`, a duel seat's): duel_macro's melee 7-29, mage 3-15 and attack 5 open; shut
         *  otherwise, so a run without them has the masks it had. */
        var arms = false
        /** duel_macro's clicks a tick (env_reset's `clicks`, 0: no budget), and its last choice's clicks still to go (DuelMacro.act). */
        var clicks = 0
        val carried = ArrayDeque<DuelMacro.Click>()
        /** duel_macro: each side's ticks left frozen at the last step, for the freeze a step added. */
        var frozeMe = 0; var frozeOpp = 0
    }

    /** What a side can see of its opponent change from step to step. */
    class Snapshot(val food: Int, val doses: Int, val weapon: Int)

    internal fun count(p: Player, id: Int) = p.inventory.getAmount(id)
    /** doses of a potion kind (ids from 4 doses to 1) */
    internal fun doses(p: Player, ids: List<Int>) = ids.withIndex().sumOf { (i, id) -> p.inventory.getAmount(id) * (4 - i) }
    private fun food(p: Player, b: Build) = count(p, b.food) + count(p, b.combo)
    private fun allDoses(p: Player, b: Build) = b.potions.sumOf { doses(p, it.first) }
    private fun snap(p: Player, b: Build) = Snapshot(food(p, b), allDoses(p, b), p.equipment[3]?.id ?: 0)

    /** Starts [p]'s side of a fight with [o] (on the game thread, after the fixture has settled). */
    /** [s]'s partner from now on [o] (the Fight Pit's target head, platform.rl.Pit): what [begin] takes of an opponent, from [o] as it stands. */
    fun refocus(p: Player, s: Side, o: Player, ob: Build) {
        p.setAttribute(PARTNER, o)
        s.opp = ob; s.lastOpp = snap(o, ob); s.oppFood = count(o, ob.food); s.oppCombo = count(o, ob.combo); s.oppDoses = allDoses(o, ob)
    }

    fun begin(p: Player, o: Player, b: Build, ob: Build = b, at: Location = ANCHOR, roam: Boolean = false): Side {
        p.setAttribute(PARTNER, o)
        p.setAttribute(AT, at)
        if (roam) p.setAttribute(ROAM, true) else p.removeAttribute(ROAM)
        if (b.name == DRAWN) p.setAttribute(HELD, true) else p.removeAttribute(HELD)
        for (k in listOf(DEAD, HITS, SWING, INCOMING, LOG)) p.removeAttribute(k)
        return Side(b, food(p, b), p.skills.prayerPoints, allDoses(p, b), ob).also {
            it.lastOpp = snap(o, ob); it.oppFood = count(o, ob.food); it.oppCombo = count(o, ob.combo); it.oppDoses = allDoses(o, ob)
        }
    }

    /** An RL side's kit as new: no Vengeance on or waiting from the last fight, a ring of recoil's 40 charges
     *  (GlobalData keeps what a ring had left from fight to fight; the kit puts on a new one). */
    fun fresh(p: Player) {
        p.removeAttribute("vengeance"); p.removeAttribute("vengeance_delay")
        p.savedData.globalData.recoilDamage = 40
    }

    /** Puts [p] back as a fight's start would have it, before its fixture: no fight, no prayers, no clocks, alive (a
     *  player in combat or at 0 hitpoints cannot log out either). */
    fun clear(p: Player) {
        p.properties.combatPulse.stop()
        p.impactHandler.impactQueue.clear()
        p.impactHandler.playerImpactLog.clear() // nobody has hurt it yet in this fight (Backstab and Snipe ask)
        p.fullRestore()
        p.removeAttribute(DEAD)
        p.equipment.clear()
        p.prayer.reset()
        content.skill.prayer.AncientCurses.state(p).clear(); p.removeAttribute("curses:attacker") // no drain, boost or curser left from the last fight
        if (p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
        for (c in listOf(Clocks.NEXT_EAT, Clocks.NEXT_CONSUME, Clocks.NEXT_DRINK, Clocks.NEXT_ATTACK)) p.clocks[c] = 0
        p.properties.combatPulse.setNextAttack(0)
        p.removeAttribute("combat-attacker"); p.removeAttribute("combat-time")
        p.timers.removeTimer("frozen"); p.timers.removeTimer("frozen:immunity")
        p.removeAttribute("magic-delay"); p.removeAttribute("magic:delay"); p.properties.spell = null
    }

    /** The share of its food (food and combo food) [p] has left, 0 to 1: what a side died with uneaten, or left its killer to finish. */
    fun foodLeft(p: Player, s: Side): Double = if (s.foodStart <= 0) 0.0 else (food(p, s.build).toDouble() / s.foodStart).coerceIn(0.0, 1.0)

    /** Whether [l] is inside the fight zone ([Arena]): out of it neither side can attack. */
    internal fun inRing(l: Location, at: Location = ANCHOR) = maxOf(kotlin.math.abs(l.x - at.x), kotlin.math.abs(l.y - at.y)) <= RING

    /** The share of what [p] has left, 0 to 1: hitpoints 0.35, food 0.35, prayer 0.2, potion doses 0.1. */
    fun left(p: Player, s: Side): Double {
        fun frac(a: Double, b: Double) = if (b <= 0) 1.0 else (a / b).coerceIn(0.0, 1.0)
        return 0.35 * frac(p.skills.lifepoints.toDouble(), p.skills.maximumLifepoints.toDouble()) +
            0.35 * frac(food(p, s.build).toDouble(), s.foodStart.toDouble()) +
            0.2 * frac(p.skills.prayerPoints, s.prayerStart) + 0.1 * frac(allDoses(p, s.build).toDouble(), s.dosesStart.toDouble())
    }

    /** The step's outcome for [p]: (terminated, reward, won). */
    fun outcome(p: Player, s: Side): Triple<Boolean, Double, Boolean> {
        val o = partner(p)
        val me = dead(p); val them = o == null || dead(o) || !o.isActive // a challenger who logged out has lost
        return when {
            me && them -> Triple(true, 0.0, false)
            them -> Triple(true, 1.0 + MARGIN * p.skills.lifepoints / p.skills.maximumLifepoints.toDouble(), true)
            me -> Triple(true, -1.0, false)
            else -> Triple(false, 0.0, false)
        }
    }

    /** [p]'s step's end, once its partner is settled: counts the damage it [dealt] and has [taken] in the step and over the
     *  fight, and what the step showed of the opponent: food eaten, potions drunk, a weapon changed, an attack begun. */
    fun watch(p: Player, s: Side, dealt: Int, taken: Int) {
        s.dealt = dealt; s.taken = taken; s.dealtTotal += dealt; s.takenTotal += taken
        val o = partner(p) ?: return
        s.oppSwing = o.getAttribute<Swing?>(SWING, null)?.takeIf { it.tick >= s.since }; s.last = s.since; s.since = GameWorld.ticks
        val now = snap(o, s.opp); val was = s.lastOpp
        if (was != null) {
            s.oppAte = max(0, was.food - now.food); s.oppDrank = max(0, was.doses - now.doses); s.oppSwitched = if (was.weapon != now.weapon) 1 else 0
        }
        s.lastOpp = now
    }

    // ---- the space ----

    val PROTECT = listOf(PrayerType.PROTECT_FROM_MELEE, PrayerType.PROTECT_FROM_MISSILES, PrayerType.PROTECT_FROM_MAGIC)
    /** The item heads, and the worn-item columns of each side: a build clicks at most this many single items. */
    const val ITEMS = 12
    /** heads: attack (none, attack the partner), spec (none, bar on), gear (none, set 1..4), eat (none, food, combo, both: the combo eat),
     *  drink (none, potion kind 1..6: the tribrid's 5 and 6 are the Saradomin brew and the super restore), protect (keep,
     *  off, melee, missiles, magic, Smite), boost (keep, off, on, Eagle Eye on, Mystic Might on), move (none, a step away
     *  from the opponent, a step toward it, a step under it onto its tile, a walk to casting distance), cast (none, ice
     *  barrage, blood barrage, ice blitz on the opponent), item1..item12 (none, click that item of the build's [Build.items]).
     *  Piety, Vengeance and Teleblock are not here: see [TRIBRID].
     *  Append-only: a trained network is widened by index, so options and heads only ever go at the end. */
    val HEADS: Map<String, Int> = linkedMapOf("attack" to 2, "spec" to 2, "gear" to 5, "eat" to 4, "drink" to 7, "protect" to 6, "boost" to 5, "move" to 5, "cast" to 4) +
        (1..ITEMS).associate { "item$it" to 2 }

    /** The tiles a farcast walk keeps from the opponent: inside a barrage's 10, out of a melee step's reach. */
    const val FARCAST = 7

    /** The cast head's spells, by their buttons on the Ancient spellbook: ice barrage, blood barrage, ice blitz. */
    val SPELLS = listOf(3, 7, 1)

    /** Stage 5's levels, in the order its columns give them. */
    private val LEVELS = listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE, Skills.MAGIC, Skills.PRAYER)
    private val LEVEL_NAMES = listOf("attack", "strength", "defence", "hitpoints", "ranged", "magic", "prayer")
    /** The equipment slots an item's slot one-hot names (hands, feet, ring and ammo: none of them). */
    private val ITEM_SLOTS = listOf(0, 1, 2, 3, 4, 5, 7)
    /** What stage 5 tells of a weapon ([weapon]), of an item head's item ([itemCols]) and of a gear set ([setCols]). */
    private val WEAPON_COLS = listOf("melee", "ranged", "magic", "speed", "accuracy", "strength", "spec_cost", "two_handed")
    private val ITEM_COLS = listOf("present") + WEAPON_COLS + "defence" + listOf("head", "cape", "neck", "weapon", "body", "shield", "legs").map { "slot_$it" }
    private val SET_COLS = listOf("present") + WEAPON_COLS + "defence"

    /** [columns]: a name for each number, in order (a reader's index into the row; the scales are in [doc]). */
    internal class Entry(val name: String, val n: Int, val doc: String, val columns: List<String> = emptyList())
    internal val OBS = listOf(
        Entry("self", 64 + 7 + ITEMS * ITEM_COLS.size + 4 * SET_COLS.size + 1, "hitpoints / 99, max hitpoints / 99, prayer / 99, special energy / 100, special bar on, ticks to the next attack / 8, " +
            "ticks to the next eat / 3, to the next combo eat / 3, to the next drink / 3, attacking the opponent, protect from melee, missiles, magic on, " +
            "the build's boosts on, the gear set worn (one-hot 4: 0 none of them), food left / 28, combo food left / 28, each potion kind's doses / 8 (3), " +
            "attack, strength, defence levels / 99 (boosted); appended (stage 2): the gear set 4 worn (the one-hot's fifth), potion kind 4's doses / 8, " +
            "magic, ranged levels / 99 (boosted), ticks left frozen / 32, casts left of ice barrage, blood barrage, ice blitz / 28 (from the runes carried), " +
            "on the Ancient spellbook, the worn weapon's style (one-hot 3: melee, ranged, magic); appended (stage 3): potion kind 5's (Saradomin brew) " +
            "and kind 6's (super restore) doses / 8, Smite on, standing on the opponent's tile (under it), defence level / 99 (boosted: a brew raises it); " +
            "appended (stage 4): ticks until the next hit already on its way lands on this player / 8 (0: none; 1: in the coming tick) and that hit's style " +
            "(one-hot 3: melee, ranged, magic), this player's attack runs before the opponent's within a tick (it began its attack, or began it again after a switch, " +
            "the earlier: its swing goes out first, and of two hits sent on one tick with one delay its own lands first; 0 while it is not attacking), " +
            "damage dealt and taken this fight so far / 200, Eagle Eye on, Mystic Might on (on the Ancient Curses, the kit's curses=1, this and Smite on are its book's: Leech Ranged, Leech Magic, Soul Split; a protection prayer is on while its Deflect is), each of the build's single items worn (12, in the item heads' order; 0 for a build without them); " +
            "appended (stage 5: what this player is): its static attack, strength, defence, hitpoints, ranged, magic, prayer levels / 99; for each item head's item " +
            "(12, ${ITEM_COLS.size} each; 0 for a build without them): present, its style (one-hot 3: melee, ranged, magic; 0 for a piece that is no weapon), " +
            "attack speed in ticks / 8 (weapons), accuracy / 150 (a weapon's attack bonus in its style, a piece's best attack bonus), strength / 150 (melee " +
            "strength; a ranged weapon's ranged strength with the worn ammo's; a magic weapon's magic damage), its special's energy / 100 (0: none), two-handed, " +
            "defence / 100 (the mean of its five defence bonuses), its slot (one-hot 7: head, cape, neck, weapon, body, shield, legs; 0 for any other); " +
            "for each gear set of the gear head (4, ${SET_COLS.size} each): present, its weapon's style, speed, accuracy, strength, special's energy and " +
            "two-handed as above, the set's defence (its pieces' summed) / 100; the defence of all it wears now / 100",
            listOf("hitpoints", "max_hitpoints", "prayer", "special_energy", "special_bar_on", "ticks_to_next_attack", "ticks_to_next_eat", "ticks_to_next_combo_eat", "ticks_to_next_drink", "attacking_opponent", "protect_melee", "protect_missiles", "protect_magic", "boosts_on", "gear_none", "gear_set_1", "gear_set_2", "gear_set_3", "food", "combo_food", "potion_1_doses", "potion_2_doses") +
                listOf("potion_3_doses", "attack_level", "strength_level", "defence_level", "gear_set_4", "potion_4_doses", "magic_level", "ranged_level", "frozen_ticks", "ice_barrage_casts", "blood_barrage_casts", "ice_blitz_casts", "on_ancients", "weapon_melee", "weapon_ranged", "weapon_magic", "potion_5_doses", "potion_6_doses", "smite_on", "under_opponent", "defence_level_now") +
                listOf("incoming_ticks", "incoming_melee", "incoming_ranged", "incoming_magic", "acts_first", "dealt_total", "taken_total", "eagle_eye_on", "mystic_might_on") + (1..ITEMS).map { "worn_item_$it" } +
                LEVEL_NAMES.map { "${it}_base" } + (1..ITEMS).flatMap { k -> ITEM_COLS.map { "item_${k}_$it" } } +
                (1..4).flatMap { k -> SET_COLS.map { "set_${k}_$it" } } + "worn_defence"),
        Entry("opponent", 41 + 2 * 7 + 6, "what a player sees of the opponent: hitpoints fraction, protect from melee, missiles, magic on, the gear set it wears " +
            "(one-hot 4), attacking this player, dx, dy / 10, distance / 10, dead, special bar shown (its weapon's spec animation pending: 0 here); " +
            "appended (stage 2): the gear set 4 worn (the one-hot's fifth), ticks left frozen / 32 (the ice shows), its worn weapon's style (one-hot 3: melee, ranged, magic); " +
            "appended (stage 3): Smite on (its overhead shows); appended (stage 4): it began an attack since this player's last step (its attack animation shows) " +
            "and that attack's style (one-hot 3: melee, ranged, magic), that attack was its weapon's special (the special's animation shows), ticks to its next attack / 8, " +
            "what it has used this fight so far: food eaten / 28, combo food eaten / 28, potion doses drunk / 24, each of the build's single items it wears " +
            "(12, in the item heads' order of its own build; 0 for a build without them); appended (stage 5: what the opponent is): its static attack, strength, " +
            "defence, hitpoints, ranged, magic, prayer levels / 99, then the same levels now / 99 (hitpoints and prayer points left, the rest as boosted or " +
            "drained), its worn weapon's attack speed / 8, accuracy / 150, strength / 150, special's energy / 100 and two-handed (as the self entry's items; " +
            "its style is weapon_melee, weapon_ranged, weapon_magic), the defence of all it wears / 100",
            listOf("hitpoints", "protect_melee", "protect_missiles", "protect_magic", "gear_none", "gear_set_1", "gear_set_2", "gear_set_3", "attacking_you", "dx", "dy", "distance", "dead", "special_bar_shown", "gear_set_4", "frozen_ticks", "weapon_melee", "weapon_ranged", "weapon_magic", "smite_on") +
                listOf("attacked", "attack_melee", "attack_ranged", "attack_magic", "special", "ticks_to_next_attack", "ate_total", "combo_total", "doses_total") + (1..ITEMS).map { "worn_item_$it" } +
                LEVEL_NAMES.map { "${it}_base" } + LEVEL_NAMES.map { "${it}_now" } + WEAPON_COLS.drop(3).map { "weapon_$it" } + "worn_defence"),
        Entry("events", 7, "since the last step: damage dealt / 50, damage taken / 50, the opponent ate (count), drank (doses), switched weapon, " +
            "this player's step ticks / 8, ticks into the fight / budget",
            listOf("damage_dealt", "damage_taken", "opponent_ate", "opponent_drank", "opponent_switched_weapon", "step_ticks", "fight_progress")),
    )
    internal val PRIVILEGED = Entry("privileged", 21, "for a critic only: the opponent's exact hitpoints / 99, prayer / 99, special energy / 100, " +
        "ticks to its next attack / 8, food left / 28, combo food / 28, potion doses / 24, its boosts on, special bar on, ticks to its next eat / 3, " +
        "its attack and strength levels / 99; appended (stage 2): its magic and ranged levels / 99, its ticks left frozen / 32, its casts left of ice barrage, " +
        "blood barrage, ice blitz / 28; appended (stage 3): its Saradomin brew and super restore doses / 8, its defence level / 99")

    fun contract(): Map<String, Any?> = linkedMapOf(
        "observation" to OBS.map { linkedMapOf("name" to it.name, "shape" to listOf(it.n), "id_columns" to emptyList<Int>(), "partial" to true, "doc" to it.doc, "columns" to it.columns) },
        "privileged" to listOf(linkedMapOf("name" to PRIVILEGED.name, "shape" to listOf(PRIVILEGED.n), "doc" to PRIVILEGED.doc)),
        "actions" to linkedMapOf("heads" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "n" to n) },
            "doc" to "act is one integer per head, every head read each step, applied in the order gear, items, food, drink, combo food, protect, boost, spec, move, cast, attack. " +
                "attack 1: attack the opponent (a no-op while already attacking it). spec 1: turn the special bar on (open with the energy the worn weapon's special costs on a build with item heads, " +
                "25 on the others; the bar is for the weapon in hand, and a wield on the same step puts it off again; a granite maul's special goes out on this click while its wearer is attacking " +
                "the opponent from beside it). gear k: wear set k's items (an attack under way goes on through the switch). " +
                "eat 1: the build's food, 2: its combo food, 3: both in one tick (food first). drink k: a dose of potion kind k (the tribrid's 5: Saradomin brew, 6: super restore). " +
                "protect 1: off (Smite too), 2-4: melee, missiles, magic, 5: Smite (open with 52 Prayer on a build that fights with it). boost 1: off, 2: on " +
                "(the build's melee boosts), 3: Eagle Eye on, 4: Mystic Might on (on a build that has them; the game puts off the boosts one conflicts with). " +
                "move 1: a step to the tile directly away from the opponent, 2: a step toward it, 3: a step under it (onto its tile, where it cannot melee without stepping off), " +
                "4: a walk to the tile $FARCAST away from it on the line through this player (farcasting; the walk goes on over the next ticks unless another step or an attack comes). " +
                "Every move is masked while frozen (3 also while already under); a frozen player still eats, drinks, switches, prays and casts. A step breaks off an attack under way unless attack 1 comes with it. " +
                "In duel_mixed a move's tile is held inside the fight zone ($RING tiles from its middle either way): out of the zone neither side can attack. " +
                "cast 1-3: ice barrage, blood barrage, ice blitz on the opponent, as the client's spell-on-player click (open on the Ancient spellbook with the level, the runes, " +
                "the spell clock and the opponent within 10 tiles); a cast that goes out is this tick's click on the opponent, in place of attack. " +
                "item1-item12, 1: the Wield or Wear click on that single item of the build's kit (the task's kit names them; open while it is in the inventory), " +
                "so any part of a switch is one step; an attack under way goes on through it, as through gear."),
        "masks" to HEADS.map { (k, n) -> linkedMapOf("name" to k, "shape" to listOf(n)) },
    )

    /** A champion's step while it waits for a challenge: zeros, and only each head's "nothing" open. */
    fun waiting(): Map<String, Any?> = linkedMapOf("obs" to OBS.associate { it.name to List(it.n) { 0.0 } }, "privileged" to List(PRIVILEGED.n) { 0.0 },
        "mask" to HEADS.mapValues { (_, n) -> List(n) { if (it == 0) 1 else 0 } })

    /** [o] (a challenger, not the environment's) fought [p]: it is put back as it was before (no partner, no record). */
    fun release(o: Player?) { o ?: return; for (k in listOf(PARTNER, DEAD, HITS, SWING, INCOMING, LOG, ROAM, HELD)) o.removeAttribute(k) }

    /** [challenger] takes on the champion [p]: it is marked as [p]'s partner so its hits and its death are seen. */
    fun challenger(challenger: Player, p: Player) { challenger.setAttribute(PARTNER, p); for (k in listOf(DEAD, HITS, SWING, INCOMING, LOG)) challenger.removeAttribute(k) }

    /** The floats and mask bytes one duel step carries. */
    val sizes: Pair<Int, Int> = (OBS.sumOf { it.n } + PRIVILEGED.n) to HEADS.values.sum()

    internal fun b(v: Boolean) = if (v) 1.0 else 0.0
    internal fun wait(t: Int, n: Int) = max(0, t - GameWorld.ticks) / n.toDouble()
    private fun setWorn(p: Player, build: Build): Int {
        val w = p.equipment[3]?.id ?: return 0
        return 1 + (build.sets.indexOfFirst { w in it }.takeIf { it >= 0 } ?: return 0)
    }
    internal fun oneHot(i: Int, n: Int) = List(n) { b(it == i) }
    /** ticks until [p] can move again (0: not frozen) */
    internal fun frozen(p: Player) = p.timers.getTimer("frozen")?.let { max(0, it.nextExecution - GameWorld.ticks) } ?: 0
    /** casts of the cast head's spell [k] the runes [p] carries pay for */
    internal fun casts(p: Player, k: Int): Int {
        val spell = SpellBookManager.SpellBook.ANCIENT.getSpell(SPELLS[k]) ?: return 0
        return spell.castRunes.minOf { p.inventory.getAmount(it.id) / it.amount }
    }
    /** doses of the build's potion kind [k] (0: the build has no such kind) */
    private fun kind(p: Player, b: Build, k: Int) = b.potions.getOrNull(k)?.let { doses(p, it.first) } ?: 0
    internal fun under(p: Player, o: Player) = p.location == o.location
    /** Whether [p]'s attack runs before [o]'s within a tick. The engine has no PID and shuffles nothing. A tick
     *  (MajorUpdateWorker) reads the clicks' packets in the order they came, then runs every pulse of the world's one
     *  queue (PulseRunner: a player's combat pulse is one, and so is each hit in flight), then each player's own tick
     *  (movement, timers, prayer drain) in login order. So swings and hits are ordered by the queue alone: a pulse that
     *  stays goes back to its end, which keeps two fighters in the order their attacks were started, and an attack begun
     *  again (a wield or a step cleared it) goes behind the other's. In the fight zone it decides whose hit lands first,
     *  not who wins: a death there starts no death sequence, so a hit already sent still lands, and both can die. */
    private fun first(p: Player, o: Player) = GameWorld.Pulser.runsBefore(p.properties.combatPulse, o.properties.combatPulse)
    /** each of the build's single items, whether [p] wears it ([ITEMS] wide) */
    private fun worn(p: Player, bd: Build) = List(ITEMS) { k -> b(bd.items.getOrNull(k)?.let { p.equipment.containsItem(Item(it)) } == true) }
    private fun ancient(p: Player) = p.spellBookManager.spellBook == SpellBookManager.SpellBook.ANCIENT.interfaceId
    /** the worn weapon's style, one-hot: melee, ranged, magic */
    internal fun style(p: Player) = oneHot(platform.bots.minigames.Pvp.kit(p).ordinal, 3)

    internal fun def(id: Int) = core.cache.def.impl.ItemDefinition.forId(id)
    internal fun slot(id: Int) = def(id).getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
    internal fun bonuses(id: Int): IntArray = def(id).getConfiguration(core.game.system.config.ItemConfigParser.BONUS, IntArray(15))
    /** A weapon's style by its name, as [platform.bots.minigames.Pvp.kit] reads one held: 0 melee, 1 ranged, 2 magic; -1 for a piece that is no weapon. */
    internal fun itemStyle(id: Int): Int {
        if (slot(id) != 3) return -1
        val n = def(id).name.lowercase()
        return when { listOf("bow", "dart", "knife", "javelin", "thrownaxe").any { it in n } -> 1; "staff" in n || "wand" in n -> 2; else -> 0 }
    }
    /** [WEAPON_COLS] of [id] (zeros for none); a ranged weapon's strength counts [ammo]'s. */
    private fun weapon(id: Int?, ammo: Int?): List<Double> {
        if (id == null || id <= 0) return List(WEAPON_COLS.size) { 0.0 }
        val bo = bonuses(id); val st = itemStyle(id)
        val acc = when (st) { 0 -> maxOf(bo[0], bo[1], bo[2]); 1 -> bo[4]; 2 -> bo[3]; else -> (0..4).maxOf { bo[it] } }
        val str = when (st) { 1 -> bo[14] + (ammo?.let { bonuses(it)[14] } ?: 0); 2 -> bo[13]; else -> bo[11] }
        return oneHot(st, 3) + listOf(if (st >= 0) def(id).getConfiguration(core.game.system.config.ItemConfigParser.ATTACK_SPEED, 4) / 8.0 else 0.0,
            acc / 150.0, str / 150.0, (SPECIALS[id] ?: 0) / 100.0, b(def(id).getConfiguration(core.game.system.config.ItemConfigParser.TWO_HANDED, false) == true))
    }
    /** a piece's defence: the mean of its five defence bonuses / 100 */
    private fun defence(id: Int) = bonuses(id).let { bo -> (5..9).sumOf { bo[it] } } / 500.0
    /** [ITEM_COLS] of an item head's item (zeros for none) */
    private fun itemCols(id: Int?, ammo: Int?): List<Double> = if (id == null) List(ITEM_COLS.size) { 0.0 } else
        listOf(1.0) + weapon(id, ammo) + defence(id) + oneHot(ITEM_SLOTS.indexOf(slot(id)), ITEM_SLOTS.size)
    /** [SET_COLS] of a gear set (zeros for none) */
    private fun setCols(set: List<Int>?, ammo: Int?): List<Double> = if (set == null) List(SET_COLS.size) { 0.0 } else
        listOf(1.0) + weapon(set.firstOrNull { slot(it) == 3 }, ammo) + set.sumOf { defence(it) }
    private fun wornDefence(p: Player) = (0 until 14).sumOf { s -> p.equipment[s]?.let { defence(it.id) } ?: 0.0 }
    private fun ammo(p: Player) = p.equipment[13]?.id
    private fun baseLevels(p: Player) = LEVELS.map { p.skills.getStaticLevel(it) / 99.0 }
    private fun levelsNow(p: Player) = LEVELS.map { when (it) {
        Skills.HITPOINTS -> p.skills.lifepoints.toDouble(); Skills.PRAYER -> p.skills.prayerPoints; else -> p.skills.getLevel(it).toDouble() } / 99.0 }
    /** The arms: whether [p]'s cast of [book]'s spell [id] on [o] would go out now: the book, the level, the runes or
     *  the staff in hand (SpellUtils.hasRunes), a binding spell's wait since the last (its entangleDelay), the spell clock,
     *  in range. */
    internal fun castableSpell(p: Player, o: Player, book: SpellBookManager.SpellBook, id: Int): Boolean {
        val spell = book.getSpell(id) as? core.game.node.entity.combat.spell.CombatSpell ?: return false
        return payable(p, book, spell) && (spell !is content.skill.magic.BindSpell || p.getAttribute("entangleDelay", 0) <= GameWorld.ticks) &&
            p.getAttribute("magic-delay", 0) <= GameWorld.ticks && p.getAttribute("magic:delay", -1) <= GameWorld.ticks &&
            p.location.withinDistance(o.location, 10)
    }

    /** Whether [p] has [book]'s [spell]'s book open, its level and its runes or the staff for them. */
    internal fun payable(p: Player, book: SpellBookManager.SpellBook, spell: core.game.node.entity.combat.spell.CombatSpell) =
        p.spellBookManager.spellBook == book.interfaceId && p.skills.getLevel(Skills.MAGIC) >= spell.levelRequirement() &&
            content.skill.magic.SpellUtils.hasRunes(p, spell.castRunes) == null

    /** The cast head's spell [k] for [p] now, where it has the book, the level and the runes; else null. */
    internal fun payable(p: Player, k: Int): core.game.node.entity.combat.spell.CombatSpell? =
        (SpellBookManager.SpellBook.ANCIENT.getSpell(SPELLS[k]) as? core.game.node.entity.combat.spell.CombatSpell)
            ?.takeIf { ancient(p) && p.skills.getLevel(Skills.MAGIC) >= it.level && casts(p, k) > 0 }

    /** Whether [p]'s cast of spell [k] on [o] would go out now: the book, the level, the runes, the spell clock, in range. */
    internal fun castable(p: Player, o: Player, k: Int): Boolean {
        return payable(p, k) != null &&
            p.getAttribute("magic-delay", 0) <= GameWorld.ticks && p.getAttribute("magic:delay", -1) <= GameWorld.ticks &&
            p.location.withinDistance(o.location, 10)
    }

    /**
     * The step's end for [p]'s side, after its ticks: the attack kept for it starts ([Side.reattack]) and a
     * special's bar goes on ([Side.respec]; a granite maul's lands at once). On the game thread, for every side of a step
     * before any side's outcome is read: a kill here, read after one side's outcome, ended its partner alone.
     */
    fun stepEnd(p: Player, s: Side) {
        val o = partner(p)
        if (s.reattack) {
            s.reattack = false
            if (o != null && !dead(p) && !dead(o)) p.attack(o)
        }
        if (s.respec) {
            s.respec = false
            if (o != null && !dead(p) && !dead(o) && !p.settings.isSpecialToggled && p.settings.specialEnergy >= (macroCost(p.equipment[3]?.id) ?: Int.MAX_VALUE)) {
                p.settings.toggleSpecialBar(); content.interfaces.CombatTabInterface.instantSpec(p)
            }
        }
        if (s.respec2) { // the maul's second, at once after the first
            s.respec2 = false
            if (o != null && !dead(p) && !dead(o) && !p.settings.isSpecialToggled && p.equipment[3]?.id == Items.GRANITE_MAUL_4153 && p.settings.specialEnergy >= 50) {
                p.settings.toggleSpecialBar(); content.interfaces.CombatTabInterface.instantSpec(p)
            }
        }
    }

    fun observe(p: Player, s: Side, e: Episodes.Episode, stepTicks: Int): Map<String, List<Double>> {
        val o = partner(p)
        val bd = s.build
        val pc = p.properties.combatPulse
        val self = listOf(p.skills.lifepoints / 99.0, p.skills.maximumLifepoints / 99.0, p.skills.prayerPoints / 99.0, p.settings.specialEnergy / 100.0,
            b(p.settings.isSpecialToggled), wait(pc.getNextAttack(), 8), wait(p.clocks[Clocks.NEXT_EAT] + 1, 3), wait(p.clocks[Clocks.NEXT_CONSUME] + 1, 3),
            wait(p.clocks[Clocks.NEXT_DRINK] + 1, 3), b(pc.isAttacking && pc.getVictim() === o)) +
            PROTECT.map { b(p.prayer.get(it)) } + listOf(b(bd.boosts.isNotEmpty() && bd.boosts.all { p.prayer.get(it) })) +
            oneHot(setWorn(p, bd), 4) + listOf(count(p, bd.food) / 28.0, count(p, bd.combo) / 28.0) +
            (0 until 3).map { k -> bd.potions.getOrNull(k)?.let { doses(p, it.first) / 8.0 } ?: 0.0 } +
            listOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE).map { p.skills.getLevel(it) / 99.0 } +
            listOf(b(setWorn(p, bd) == 4), bd.potions.getOrNull(3)?.let { doses(p, it.first) / 8.0 } ?: 0.0,
                p.skills.getLevel(Skills.MAGIC) / 99.0, p.skills.getLevel(Skills.RANGE) / 99.0, frozen(p) / 32.0) +
            SPELLS.indices.map { casts(p, it) / 28.0 } + listOf(b(ancient(p))) + style(p) +
            listOf(kind(p, bd, 4) / 8.0, kind(p, bd, 5) / 8.0, b(p.prayer.get(bd.smitePrayer)), b(o != null && under(p, o)), p.skills.getLevel(Skills.DEFENCE) / 99.0) +
            incoming(p).let { h -> listOf(if (h == null) 0.0 else (h.lands - GameWorld.ticks + 1) / 8.0) + oneHot(h?.style ?: -1, 3) } +
            listOf(b(o != null && first(p, o)), s.dealtTotal / 200.0, s.takenTotal / 200.0,
                b(p.prayer.get(bd.eaglePrayer)), b(p.prayer.get(bd.mysticPrayer))) + worn(p, bd) +
            baseLevels(p) + (0 until ITEMS).flatMap { k -> itemCols(bd.items.getOrNull(k), ammo(p)) } + (0 until 4).flatMap { k -> setCols(bd.sets.getOrNull(k), ammo(p)) } +
            listOf(wornDefence(p))
        val ob = s.opp
        val opp = if (o == null) List(OBS[1].n) { 0.0 } else {
            val oc = o.properties.combatPulse
            listOf(o.skills.lifepoints.toDouble() / max(1, o.skills.maximumLifepoints)) + PROTECT.map { b(o.prayer.get(it)) } + oneHot(setWorn(o, ob), 4) +
                listOf(b(oc.isAttacking && oc.getVictim() === p), (o.location.x - p.location.x) / 10.0, (o.location.y - p.location.y) / 10.0,
                    p.location.getDistance(o.location) / 10.0, b(dead(o)), 0.0) +
                listOf(b(setWorn(o, ob) == 4), frozen(o) / 32.0) + style(o) + listOf(b(o.prayer.get(ob.smitePrayer))) +
                listOf(b(s.oppSwing != null)) + oneHot(s.oppSwing?.style ?: -1, 3) + listOf(b(s.oppSwing?.special == true), wait(oc.getNextAttack(), 8),
                    max(0, s.oppFood - count(o, ob.food)) / 28.0, max(0, s.oppCombo - count(o, ob.combo)) / 28.0, max(0, s.oppDoses - allDoses(o, ob)) / 24.0) + worn(o, ob) +
                baseLevels(o) + levelsNow(o) + weapon(o.equipment[3]?.id, ammo(o)).drop(3) + listOf(wornDefence(o))
        }
        val events = listOf(s.dealt / 50.0, s.taken / 50.0, s.oppAte.toDouble(), s.oppDrank.toDouble(), s.oppSwitched.toDouble(), stepTicks / 8.0, e.ticks.toDouble() / e.task.budget)
        return linkedMapOf("self" to self, "opponent" to opp, "events" to events)
    }

    fun privileged(p: Player, s: Side): List<Double> {
        val o = partner(p) ?: return List(PRIVILEGED.n) { 0.0 }
        val bd = s.opp
        return listOf(o.skills.lifepoints / 99.0, o.skills.prayerPoints / 99.0, o.settings.specialEnergy / 100.0, wait(o.properties.combatPulse.getNextAttack(), 8),
            count(o, bd.food) / 28.0, count(o, bd.combo) / 28.0, allDoses(o, bd) / 24.0, b(bd.boosts.isNotEmpty() && bd.boosts.all { o.prayer.get(it) }),
            b(o.settings.isSpecialToggled), wait(o.clocks[Clocks.NEXT_EAT] + 1, 3), o.skills.getLevel(Skills.ATTACK) / 99.0, o.skills.getLevel(Skills.STRENGTH) / 99.0,
            o.skills.getLevel(Skills.MAGIC) / 99.0, o.skills.getLevel(Skills.RANGE) / 99.0, frozen(o) / 32.0) + SPELLS.indices.map { casts(o, it) / 28.0 } +
            listOf(kind(o, bd, 4) / 8.0, kind(o, bd, 5) / 8.0, o.skills.getLevel(Skills.DEFENCE) / 99.0)
    }

    internal fun canEat(p: Player) = p.clocks[Clocks.NEXT_CONSUME] < GameWorld.ticks && p.clocks[Clocks.NEXT_EAT] < GameWorld.ticks
    internal fun canCombo(p: Player) = p.clocks[Clocks.NEXT_CONSUME] < GameWorld.ticks
    internal fun canDrink(p: Player) = p.clocks[Clocks.NEXT_CONSUME] < GameWorld.ticks && p.clocks[Clocks.NEXT_DRINK] < GameWorld.ticks
    /** Whether [p] wears every piece of [set] it still has ([DuelMacro.holds]: a ring of recoil may have shattered). */
    private fun wearing(p: Player, set: List<Int>) = set.all { p.equipment.containsItem(Item(it)) || it == Items.RING_OF_RECOIL_2550 && !p.inventory.containsItem(Item(it)) }

    /** What the special attacks of the builds' weapons cost (the engine keeps each inside its handler). */
    internal val SPECIALS = mapOf(Items.DRAGON_DAGGERP_PLUS_PLUS_5698 to 25, Items.ABYSSAL_WHIP_4151 to 50, Items.GRANITE_MAUL_4153 to 50,
        Items.ARMADYL_GODSWORD_11694 to 50, Items.DRAGON_CLAWS_14484 to 50, Items.DRAGON_SCIMITAR_4587 to 55)
    /** What duel_macro's bar asks of the worn weapon: [SPECIALS], and the stack kit's dark bow (kept out of [SPECIALS], which
     *  the rows read: a scripted side's dark bow shows as it did). */
    internal fun macroCost(id: Int?) = SPECIALS[id] ?: MORE_COSTS[id]
    /** The arms: every other special's cost by its weapons, as its handler drains it (kept out of [SPECIALS] too; Liquefy
     *  drains none away from water). The kernel's specials table (research/rl/kernel duel::engine::specials) holds the same. */
    private val MORE_COSTS: Map<Int, Int> = listOf(
        10 to listOf(805), // Chain-hit
        0 to listOf(11037), // Liquefy
        25 to listOf(1215, 1231, 5680, 13465, 13466, 13467, 13468, 1434, 13479, 13899, 13901, 3101, 1305, 13475, 1249, 1263, 3176, 5716, 5730, 11716, 14662),
        30 to listOf(3204), // Sweep
        35 to listOf(13902, 13904, 859, 10284), // Smash, Powershot
        50 to listOf(13879, 13880, 13881, 13882, 13450, 14486, 13883, 13452, 13905, 13907, 6746, 10887, 16015, 11694, 11698, 14484, 4151, 4153) + (13117..13146),
        55 to listOf(4587, 13477, 861, 11235, 13405, 14803, 14804, 14805, 14806), // Sever, Snapshot, Descent of Darkness
        60 to listOf(7158, 11700, 13453, 16590), // Powerstab, Ice Cleave, Disrupt
        75 to listOf(8872, 8874, 8876, 8878, 8880, 16012), // Backstab, Snipe, Evoke
        100 to listOf(35, 14632, 11061, 11696, 13451, 1377, 6739, 6724, 11730, 16329), // Sanctuary, the ancient mace's, Warstrike, Rampage, Clobber, Soulshot, Saradomin's Lightning, Power of Light
    ).flatMap { (cost, ids) -> ids.map { it to cost } }.toMap()
    /** The energy the spec head asks of [p]: the worn weapon's special's cost on a build with item heads (none without a
     *  special: a staff, a crossbow); the builds before them keep the 25 they were trained under, whatever is worn. */
    private fun specCost(p: Player, bd: Build) = if (bd.items.isEmpty()) 25 else SPECIALS[p.equipment[3]?.id] ?: Int.MAX_VALUE

    /** The action masks. With [Side.engage] (a stalling fix after Naton1's PvP agents): while both sides
     *  are alive in the fight zone and this side's next attack is due (ticks_to_next_attack 0), attack 0 (none) and the
     *  steps that leave (move 1, away; move 4, farcast) are closed and attack 1 is open (while already attacking it is a
     *  no-op, and with a step it keeps the attack going); every way of attacking (styles, casts, the special) stays as
     *  it was, and each head keeps at least one option open. Between attacks the masks are as without it. */
    fun masks(p: Player, s: Side): Map<String, List<Int>> {
        val m = masks0(p, s)
        val o = partner(p) ?: return m
        if (!s.engage || dead(p) || dead(o) || !inRing(p.location, anchor(p)) || !inRing(o.location, anchor(p)) || p.properties.combatPulse.getNextAttack() > GameWorld.ticks) return m
        return LinkedHashMap(m).apply {
            this["attack"] = listOf(0, 1)
            this["move"] = m["move"]!!.mapIndexed { k, v -> if (k == 1 || k == 4) 0 else v }
        }
    }

    private fun masks0(p: Player, s: Side): Map<String, List<Int>> {
        fun i(v: Boolean) = if (v) 1 else 0
        val o = partner(p); val bd = s.build
        val alive = !dead(p) && o != null && !dead(o)
        val pc = p.properties.combatPulse
        val prayer = p.skills.prayerPoints > 0
        val level = p.skills.getStaticLevel(Skills.PRAYER)
        return linkedMapOf(
            "attack" to listOf(1, i(alive && !(pc.isAttacking && pc.getVictim() === o))),
            "spec" to listOf(1, i(alive && !p.settings.isSpecialToggled && p.settings.specialEnergy >= specCost(p, bd))),
            "gear" to listOf(1) + (0 until 4).map { k -> bd.sets.getOrNull(k)?.let { i(alive && DuelMacro.holds(p, it) && !wearing(p, it)) } ?: 0 },
            "eat" to listOf(1, i(alive && count(p, bd.food) > 0 && canEat(p)), i(alive && count(p, bd.combo) > 0 && canCombo(p)),
                i(alive && count(p, bd.food) > 0 && count(p, bd.combo) > 0 && canEat(p))),
            "drink" to listOf(1) + (0 until 6).map { k -> bd.potions.getOrNull(k)?.let { i(alive && doses(p, it.first) > 0 && canDrink(p)) } ?: 0 },
            "protect" to listOf(1, i(PROTECT.any { p.prayer.get(it) } || p.prayer.get(PrayerType.SMITE))) + PROTECT.map { i(alive && prayer && level >= it.level && !p.prayer.get(it)) } +
                listOf(i(alive && bd.smite && prayer && level >= PrayerType.SMITE.level && !p.prayer.get(PrayerType.SMITE))),
            "boost" to listOf(1, i((bd.boosts + bd.styleBoosts).any { p.prayer.get(it) }), i(alive && prayer && bd.boosts.isNotEmpty() && bd.boosts.all { level >= it.level } && !bd.boosts.all { p.prayer.get(it) })) +
                List(2) { k -> i(bd.styleBoosts.getOrNull(k)?.let { alive && prayer && level >= it.level && !p.prayer.get(it) } == true) },
            "move" to listOf(1) + List(2) { i(alive && bd.steps && frozen(p) == 0) } +
                listOf(i(alive && bd.steps && frozen(p) == 0 && !under(p, o!!)), i(alive && bd.steps && frozen(p) == 0)),
            "cast" to listOf(1) + SPELLS.indices.map { k -> i(alive && castable(p, o!!, k)) },
        ) + (0 until ITEMS).associate { k -> "item${k + 1}" to listOf(1, i(alive && bd.items.getOrNull(k)?.let { p.inventory.containsItem(Item(it)) } == true)) }
    }

    /** A dose drunk of the first kind carried ([ids] four a kind, 4 doses to 1), from its emptiest potion, as players do. */
    internal fun sip(a: Agent, p: Player, ids: List<Int>): Boolean = click(a, p, ids.chunked(4).flatMap { it.reversed() }, "Drink")

    /** The client's item click on the first slot holding one of [ids], by its option named [option]. */
    internal fun click(a: Agent, p: Player, ids: List<Int>, vararg option: String): Boolean {
        for (id in ids) {
            val slot = p.inventory.getSlot(Item(id)); if (slot < 0) continue
            val item = p.inventory[slot] ?: continue
            val opt = item.interaction.options.indexOfFirst { o -> option.any { o?.name.equals(it, true) } }.takeIf { it >= 0 } ?: continue
            a.send(Packet.ItemAction(p, opt, id, slot, 149, 0))
            return true
        }
        return false
    }

    /** Applies [act] (one integer per head); on the game thread. Returns what it did. */
    fun act(a: Agent, p: Player, s: Side, act: List<Int>): String {
        val o = partner(p) ?: return "no opponent"
        if (dead(p) || dead(o)) return "the fight is over"
        val h = HEADS.keys.toList()
        fun head(n: String) = act.getOrElse(h.indexOf(n)) { 0 }
        val bd = s.build
        val did = ArrayList<String>()
        // a switch is a switch and a click on the opponent, as players do it: the engine's item click clears what the
        // player was doing, the attack included, which left the policy standing idle after most switches
        val fighting = p.properties.combatPulse.let { it.isAttacking && it.getVictim() === o }
        var wielded = false
        bd.sets.getOrNull(head("gear") - 1)?.let { set ->
            for (id in set) if (!p.equipment.containsItem(Item(id)) && click(a, p, listOf(id), "Wield", "Wear")) wielded = true
            did.add("gear ${head("gear")}")
        }
        // single items: any part of a switch, each the same click
        for ((k, id) in bd.items.withIndex()) if (head("item${k + 1}") == 1 && click(a, p, listOf(id), "Wield", "Wear")) { wielded = true; did.add("item ${k + 1}") }
        // the triple eat's order: food, potion, combo food (a karambwan first would bar the other two this tick)
        val eat = head("eat")
        if ((eat == 1 || eat == 3) && click(a, p, listOf(bd.food), "Eat")) did.add("eat")
        bd.potions.getOrNull(head("drink") - 1)?.let { (ids, _) ->
            if (click(a, p, ids.reversed(), "Drink")) did.add("drink ${head("drink")}") // the emptiest first, as players do
        }
        if ((eat == 2 || eat == 3) && click(a, p, listOf(bd.combo), "Eat")) did.add("combo")
        when (val pr = head("protect")) {
            1 -> (PROTECT + PrayerType.SMITE).filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
            in 2..4 -> PROTECT[pr - 2].let { if (!p.prayer.get(it)) p.prayer.toggle(it) }
            5 -> if (bd.smite && !p.prayer.get(PrayerType.SMITE)) p.prayer.toggle(PrayerType.SMITE) // one overhead at a time: it puts a protect prayer off
        }
        if (head("protect") > 0) did.add("protect ${head("protect")}")
        when (val bo = head("boost")) {
            1 -> (bd.boosts + bd.styleBoosts).filter { p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
            2 -> bd.boosts.filter { !p.prayer.get(it) }.forEach { p.prayer.toggle(it) }
            3, 4 -> bd.styleBoosts.getOrNull(bo - 3)?.let { if (!p.prayer.get(it)) p.prayer.toggle(it) } // the prayer book's own toggle puts off what it conflicts with
        }
        if (head("boost") > 0) did.add("boost ${head("boost")}")
        if (head("spec") == 1 && !p.settings.isSpecialToggled) {
            p.settings.toggleSpecialBar(); did.add("spec")
            content.interfaces.CombatTabInterface.instantSpec(p) // the combat tab's bar: a granite maul's special goes out on the click
        }
        // a step: the client's walk click on the next tile directly away from the opponent, toward it, onto its tile, or
        // on the tile FARCAST away from it on the line through this player
        val move = head("move")
        val moved = move in 1..4 && bd.steps && frozen(p) == 0 && !(move == 3 && under(p, o))
        if (moved) {
            var dx = Integer.signum(p.location.x - o.location.x); val dy = Integer.signum(p.location.y - o.location.y)
            if (dx == 0 && dy == 0) dx = 1
            var (x, y) = when (move) {
                1 -> p.location.x + dx to p.location.y + dy
                2 -> p.location.x - dx to p.location.y - dy
                3 -> o.location.x to o.location.y
                else -> o.location.x + FARCAST * dx to o.location.y + FARCAST * dy
            }
            // the ring's edge: a side that walked out of the zone was out of reach for the rest of the fight
            if (bd.ring || s.engage) { val at = anchor(p); x = x.coerceIn(at.x - RING, at.x + RING); y = y.coerceIn(at.y - RING, at.y + RING) }
            a.send(Packet.WorldspaceWalk(p, x, y, false))
            did.add("move $move")
        }
        // a spell: the client's spell-on-player click on the Ancient book, which the engine reads after the clicks above
        val spell = head("cast")
        val cast = spell in 1..SPELLS.size && castable(p, o, spell - 1)
        if (cast) { a.send(Packet.ComponentPlayerAction(p, o.index, SpellBookManager.SpellBook.ANCIENT.interfaceId, SPELLS[spell - 1])); did.add("cast $spell") }
        // the wield and the step are packets the engine reads after this, and they clear the attack: one asked for, or
        // one under way through a wield (a step away is meant to break it off), is started again at the tick's end
        // ([observe]), as a client clicks the opponent right behind its switch; the swing's timer is untouched, so no
        // swing is lost. A cast going out is this tick's click on the opponent.
        if (cast) return did.joinToString(", ")
        if ((wielded || moved) && (head("attack") == 1 || (fighting && !moved))) { s.reattack = true; did.add("attack") }
        else if (head("attack") == 1) { val pc = p.properties.combatPulse; if (!(pc.isAttacking && pc.getVictim() === o)) p.attack(o); did.add("attack") }
        return if (did.isEmpty()) "noop" else did.joinToString(", ")
    }
}
