package platform.agent

import content.minigame.theatreofblood.Theatre
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * Fixtures that stage a player at a boss in a named 2009 kit, through setup's `fightCaves` and `corp` keys (the same
 * fixture maps as platform.rl.Boss's kits): the TzHaar Fight Cave at a chosen wave (63 is TzTok-Jad), and the Corporeal
 * Beast's lair. Each kit is one of the 2009 wiki's own setups for that fight (TzHaar_Fight_Cave~1802's "Ranged-only
 * Setup", Corporeal_Beast~258722's warriors' and rangers' lists), on 99 combat stats and Prayer.
 */
object BossStage {
    private val STATS = mapOf("Attack" to 99, "Strength" to 99, "Defence" to 99, "Hitpoints" to 99, "Prayer" to 99, "Ranged" to 99, "Magic" to 99)

    private fun worn(vararg ids: Int) = ids.map { mapOf("id" to it) }
    private fun pack(vararg items: Pair<Int, Int>) = items.map { (id, n) -> mapOf("id" to id, "count" to n) }

    private val CAVE_RANGED_WORN = worn(Items.VERACS_HELM_4753, Items.AMULET_OF_FURY_6585, Items.AVAS_ACCUMULATOR_10499, Items.BLACK_DHIDE_BODY_2503,
        Items.VERACS_PLATESKIRT_4759, Items.RUNE_CROSSBOW_9185, Items.DRAGONFIRE_SHIELD_11283, Items.GLOVES_7462, Items.RANGER_BOOTS_2577, Items.ARCHERS_RING_6733) +
        listOf(mapOf("id" to Items.DIAMOND_BOLTS_E_9243, "count" to 1000))

    /** The quests the cave kit's worn items need (ItemQuestRequirementListener: Ava's accumulator, the gloves): a login
     *  re-runs every worn item's equip hook (LoginConfiguration), and without them both went to the bank, so a staged
     *  character that logged out and in spent a bolt a shot and ran dry near wave 55. */
    private val CAVE_QUESTS = mapOf("Animal Magnetism" to 100, "Recipe for Disaster" to 100)

    /** The Fight Cave's kits. ranged: the 2009 wiki's ranged-only setup (one ranging potion, nine Saradomin brews, eighteen
     *  super restores). blood: the same on the Ancient book with the runes for 200 Blood Barrages in three restores' place,
     *  to heal on the small monsters. */
    val CAVE_KITS: Map<String, Map<String, Any?>> = mapOf(
        "ranged" to mapOf("stats" to STATS, "worn" to CAVE_RANGED_WORN, "quests" to CAVE_QUESTS, "bank" to emptyList<Any>(), "prayerPoints" to 99, "spellbook" to "modern",
            "inventory" to pack(Items.RANGING_POTION4_2444 to 1, Items.SARADOMIN_BREW4_6685 to 9, Items.SUPER_RESTORE4_3024 to 18)),
        "blood" to mapOf("stats" to STATS, "worn" to CAVE_RANGED_WORN, "quests" to CAVE_QUESTS, "bank" to emptyList<Any>(), "prayerPoints" to 99, "spellbook" to "ancient",
            "inventory" to pack(Items.SOUL_RUNE_566 to 200, Items.BLOOD_RUNE_565 to 800, Items.DEATH_RUNE_560 to 800,
                Items.RANGING_POTION4_2444 to 1, Items.SARADOMIN_BREW4_6685 to 9, Items.SUPER_RESTORE4_3024 to 15)))

    /** The Corporeal Beast's kits. melee: a Zamorakian spear (its stab lands whole), the 2009 warriors' list. ranged: a rune
     *  crossbow with ruby bolts (e), the rangers' list. */
    val CORP_KITS: Map<String, Map<String, Any?>> = mapOf(
        "melee" to mapOf("stats" to STATS, "bank" to emptyList<Any>(), "prayerPoints" to 99, "specialEnergy" to 100, "spellbook" to "modern",
            "attributes" to mapOf(content.quest.kingsransom.KnightWaves.ATTR_DONE to true), // Piety open
            "worn" to worn(Items.ZAMORAKIAN_SPEAR_11716, Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570, Items.FIGHTER_TORSO_10551,
                Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
            "inventory" to pack(Items.SUPER_ATTACK4_2436 to 1, Items.SUPER_STRENGTH4_2440 to 1, Items.SUPER_DEFENCE4_2442 to 1, Items.PRAYER_POTION4_2434 to 6,
                Items.SARADOMIN_BREW4_6685 to 4, Items.SUPER_RESTORE4_3024 to 2, Items.SHARK_385 to 13)),
        "ranged" to mapOf("stats" to STATS, "bank" to emptyList<Any>(), "prayerPoints" to 99, "spellbook" to "modern",
            "worn" to worn(Items.RUNE_CROSSBOW_9185, Items.DRAGONFIRE_SHIELD_11283, Items.ARCHER_HELM_3749, Items.AMULET_OF_FURY_6585, Items.AVAS_ACCUMULATOR_10499,
                Items.BLACK_DHIDE_BODY_2503, Items.BLACK_DHIDE_CHAPS_2497, Items.GLOVES_7462, Items.SNAKESKIN_BOOTS_6328, Items.RING_OF_RECOIL_2550) +
                listOf(mapOf("id" to Items.RUBY_BOLTS_E_9242, "count" to 500)),
            "inventory" to pack(Items.RANGING_POTION4_2444 to 2, Items.PRAYER_POTION4_2434 to 6, Items.SARADOMIN_BREW4_6685 to 4, Items.SUPER_RESTORE4_3024 to 2,
                Items.SHARK_385 to 14)))

    /** Inside the lair's west passage, four tiles in as the passage puts a player (CorporealBeastWarningInterface). */
    val CORP_LAIR: Location = Location.create(2974, 4384, 2)

    /** Where a staged Fight Cave run stands, from the cave's corner: its middle. */
    const val CAVE_X = 32
    const val CAVE_Y = 32

    /** [spec]'s kit: one of [kits] by its name, or a loadout (env_reset's kits: its build, or its text as Duel.loadout reads one). */
    private fun kit(kits: Map<String, Map<String, Any?>>, spec: Map<*, *>, fight: String): Pair<String, Map<String, Any?>> {
        val build = spec["kit"] as? platform.rl.Duel.Build ?: spec["kit"]?.toString()?.takeIf { '=' in it }?.let { platform.rl.Duel.loadout(it) ?: throw ToolError("kit: no loadout: $it") }
        if (build != null) return "loadout" to platform.rl.LoadoutHeads.fixture(build)
        val name = spec["kit"]?.toString() ?: kits.keys.first()
        return name to (kits[name] ?: throw ToolError("no $fight kit \"$name\"; kits: ${kits.keys.joinToString()}"))
    }

    /** Stages [p] in a Fight Cave of its own at [spec]'s wave (1-63, 63 TzTok-Jad; default 63) in its kit: the wave comes
     *  in 16 ticks, as after a logout between waves. */
    fun fightCaves(p: Player, spec: Map<*, *>): List<String> {
        val wave = (spec["wave"] as? Number)?.toInt() ?: 63
        if (wave !in 1..63) throw ToolError("a Fight Cave wave is 1 to 63 (63: TzTok-Jad)")
        val (name, kit) = kit(CAVE_KITS, spec, "Fight Cave")
        if (name == "loadout") p.equipment.clear() // another set of it may be on since the last run
        val done = Fixtures.setup(p, kit, test = true) // test: a Beta test's kit too (Fixtures gates it on the player Beta sets up)
        if (name == "loadout") platform.rl.LoadoutHeads.ready(p)
        for (a in listOf("fc_wave", "fc_offset", "fc_rotation", "fc_practice_jad", "fc_safe_logout")) p.removeAttribute(a)
        p.setAttribute("/save:fc_wave", wave - 1)
        p.setAttribute("fc_offset", (CAVE_X shl 8) or CAVE_Y)
        ActivityManager.start(p, "fight caves", true)
        return done + "Fight Cave wave $wave in the $name kit (the wave comes in 16 ticks)"
    }

    /** The Inferno's kit: the scripted test's (InfernoTest), on 99 combat stats and Prayer with Rigour read: Morrigan's
     *  coif, body and chaps, zaryte vambraces, the zaryte crossbow with ruby dragon bolts (e) and an elysian, a toxic blowpipe with dragon darts to switch to,
     *  twelve Saradomin brews, ten super restores and four ranging potions; Summer's End done, which the elysian asks. */
    val INFERNO_KITS: Map<String, Map<String, Any?>> = mapOf(
        "zcb" to mapOf("stats" to STATS + mapOf("Agility" to 99), "quests" to mapOf("Summer's End" to 100), "bank" to emptyList<Any>(), "prayerPoints" to 99, "specialEnergy" to 100, "spellbook" to "modern",
            "attributes" to mapOf("/save:prayer:rigor" to true, "/save:academy:zulrah:blowpipe-darts" to "11230:16383"),
            "worn" to worn(13876, 13870, 13873, content.boss.nex.NexIds.ZARYTE_CROSSBOW, Items.AMULET_OF_FURY_6585, Items.AVAS_ACCUMULATOR_10499,
                16013, Items.RANGER_BOOTS_2577, Items.ARCHERS_RING_6733, 13742) + listOf(mapOf("id" to 16038, "count" to 2000)),
            "inventory" to pack(platform.rl.InfernoRl.BLOWPIPE to 1, Items.SARADOMIN_BREW4_6685 to 12, Items.SUPER_RESTORE4_3024 to 10, Items.RANGING_POTION4_2444 to 4)))

    /** The blowpipe in [p]'s pack, if there is one, full of scales. */
    private fun fillBlowpipe(p: Player) {
        val slot = p.inventory.getSlot(core.game.node.item.Item(platform.rl.InfernoRl.BLOWPIPE))
        if (slot >= 0) p.inventory.replace(core.game.node.item.Item(platform.rl.InfernoRl.BLOWPIPE, 1, content.boss.zulrah.ZulrahItems.MAX_BLOWPIPE_SCALES), slot)
    }

    /** Stages [p] in an Inferno of its own at [spec]'s wave (1-69, 69 TzKal-Zuk; default 69) in its kit, the blowpipe full of
     *  scales. */
    fun inferno(p: Player, spec: Map<*, *>): List<String> {
        val wave = (spec["wave"] as? Number)?.toInt() ?: content.minigame.inferno.InfernoWaves.ZUK_WAVE
        if (wave !in 1..content.minigame.inferno.InfernoWaves.ZUK_WAVE) throw ToolError("an Inferno wave is 1 to 69 (69: TzKal-Zuk)")
        val (name, kit) = kit(INFERNO_KITS, spec, "Inferno")
        if (name == "loadout") p.equipment.clear() // another set of it may be on since the last run
        val done = Fixtures.setup(p, kit, test = true) // test: a Beta test's kit too (Fixtures gates it on the player Beta sets up)
        fillBlowpipe(p)
        if (name == "loadout") platform.rl.LoadoutHeads.ready(p)
        content.minigame.inferno.Inferno.enter(p, wave)
        return done + "Inferno wave $wave in the $name kit"
    }

    /** Stages [p] in the Corporeal Beast's lair in its kit. */
    fun corp(p: Player, spec: Map<*, *>): List<String> {
        val (name, kit) = kit(CORP_KITS, spec, "Corporeal Beast")
        val done = Fixtures.setup(p, kit, test = true) // test: a Beta test's kit too (Fixtures gates it on the player Beta sets up)
        p.properties.teleportLocation = CORP_LAIR
        return done + "Corporeal Beast's lair in the $name kit"
    }

    // ---- the King Black Dragon, the Dagannoth Kings, the Kalphite Queen and the Chaos Elemental

    private val MELEE_WORN = worn(Items.ABYSSAL_WHIP_4151, Items.RUNE_DEFENDER_8850, Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
        Items.FIGHTER_TORSO_10551, Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737)
    private val SUPERS = arrayOf(Items.SUPER_ATTACK4_2436 to 1, Items.SUPER_STRENGTH4_2440 to 1, Items.SUPER_DEFENCE4_2442 to 1)

    private fun melee(worn: List<Map<String, Any>>, vararg pack: Pair<Int, Int>) = mapOf("stats" to STATS, "bank" to emptyList<Any>(), "prayerPoints" to 99,
        "specialEnergy" to 100, "spellbook" to "modern", "worn" to worn, "inventory" to pack(*pack))

    /** A boss's lair and its kits, each the 2009 wiki's advice for that fight, on 99 combat stats and Prayer. */
    class Lair(val boss: String, val at: Location, val kits: Map<String, Map<String, Any?>>)

    /** The King Black Dragon: a one-handed weapon and the anti-dragon shield, protect from melee (2009 wiki's "Suggestions for
     *  Fighting": shield, antifire, antipoison, prayer potions, a super set, sharks). Inside the lever's landing. */
    val KBD = Lair("King Black Dragon", Location.create(2272, 4680, 0), mapOf("melee" to melee(
        worn(Items.ABYSSAL_WHIP_4151, Items.ANTI_DRAGON_SHIELD_1540, Items.HELM_OF_NEITIZNOT_10828, Items.AMULET_OF_FURY_6585, Items.FIRE_CAPE_6570,
            Items.FIGHTER_TORSO_10551, Items.BANDOS_TASSETS_11726, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
        *SUPERS, Items.ANTIFIRE_POTION4_2452 to 2, Items.SUPER_ANTIPOISON4_2448 to 1, Items.PRAYER_POTION4_2434 to 4, Items.SHARK_385 to 17)))

    /** The Dagannoth Kings' lair, where boss_pvm fights them. Melee (every style hurts every king here). */
    val DKS = Lair("Dagannoth Kings", Location.create(2899, 4450, 0), mapOf("melee" to melee(MELEE_WORN,
        *SUPERS, Items.PRAYER_POTION4_2434 to 6, Items.SARADOMIN_BREW4_6685 to 3, Items.SUPER_RESTORE4_3024 to 2, Items.SHARK_385 to 13)))

    /** The Kalphite Queen's lair, where boss_pvm fights her: Verac's (2009 wiki: weak to crush; her prayers only harden her). */
    val KQ = Lair("Kalphite Queen", Location.create(3508, 9493, 0), mapOf("verac" to melee(
        worn(Items.VERACS_FLAIL_100_4982, Items.VERACS_HELM_100_4976, Items.VERACS_TOP_100_4988, Items.VERACS_SKIRT_100_4994, Items.AMULET_OF_FURY_6585,
            Items.FIRE_CAPE_6570, Items.GLOVES_7462, Items.DRAGON_BOOTS_11732, Items.BERSERKER_RING_6737),
        *SUPERS, Items.SUPER_ANTIPOISON4_2448 to 1, Items.PRAYER_POTION4_2434 to 6, Items.SARADOMIN_BREW4_6685 to 3, Items.SUPER_RESTORE4_3024 to 2, Items.SHARK_385 to 12)))

    /** The Chaos Elemental, north of the Rogues' Castle, where boss_pvm fights it: melee, with free slots for Madness. */
    val CHAOS = Lair("Chaos Elemental", Location.create(3263, 3915, 0), mapOf("melee" to melee(MELEE_WORN,
        *SUPERS, Items.PRAYER_POTION4_2434 to 4, Items.SARADOMIN_BREW4_6685 to 2, Items.SHARK_385 to 12)))

    /** Stages [p] at [lair] in [spec]'s kit. */
    fun lair(p: Player, lair: Lair, spec: Map<*, *>): List<String> {
        val (name, kit) = kit(lair.kits, spec, lair.boss)
        val done = Fixtures.setup(p, kit, test = true) // test: a Beta test's kit too (Fixtures gates it on the player Beta sets up)
        p.properties.teleportLocation = lair.at
        return done + "${lair.boss} in the $name kit"
    }

    /** The Theatre of Blood's kits. melee: the lairs' melee kit with prayer potions for the protection prayers, on the Ancient
     *  book with the runes for 50 Ice Barrages, and a staff and robes to change into for them (the Maiden's Matomenos are held
     *  before they reach her). three: the same with a toxic blowpipe for the Nylocas that only ranged hurts, and for poisoning
     *  Verzik's purple one; the staff's Ice Barrage is for those that only magic hurts. */
    private val THEATRE_KITS = mapOf("melee" to melee(MELEE_WORN,
        Items.WATER_RUNE_555 to 300, Items.BLOOD_RUNE_565 to 100, Items.DEATH_RUNE_560 to 200,
        *SUPERS, Items.PRAYER_POTION4_2434 to 6, Items.SARADOMIN_BREW4_6685 to 3, Items.SUPER_RESTORE4_3024 to 2, Items.SHARK_385 to 8,
        Items.ANCIENT_STAFF_4675 to 1, Items.AHRIMS_ROBETOP_4712 to 1, Items.AHRIMS_ROBESKIRT_4714 to 1) +
        mapOf("spellbook" to "ancient", "quests" to mapOf("The Fremennik Isles" to 100, "Recipe for Disaster" to 100)),
        "three" to melee(MELEE_WORN,
            Items.WATER_RUNE_555 to 1200, Items.BLOOD_RUNE_565 to 400, Items.DEATH_RUNE_560 to 800, platform.rl.InfernoRl.BLOWPIPE to 1,
            Items.ANCIENT_STAFF_4675 to 1, Items.AHRIMS_ROBETOP_4712 to 1, Items.AHRIMS_ROBESKIRT_4714 to 1,
            *SUPERS, Items.RANGING_POTION4_2444 to 1, Items.PRAYER_POTION4_2434 to 6, Items.SARADOMIN_BREW4_6685 to 4, Items.SUPER_RESTORE4_3024 to 3, Items.SHARK_385 to 3) +
            mapOf("spellbook" to "ancient", "attributes" to mapOf("/save:academy:zulrah:blowpipe-darts" to "11230:16383"),
                "quests" to mapOf("The Fremennik Isles" to 100, "Recipe for Disaster" to 100)))

    /** Stages [p] in a room of the Theatre of Blood, outside its barrier, in [spec]'s room (the first by default), mode (entry, or normal) and kit. */
    fun theatre(p: Player, spec: Map<*, *>): List<String> {
        val mode = Theatre.Mode.values().firstOrNull { it.name.equals(spec["mode"]?.toString() ?: "entry", true) } ?: throw ToolError("no mode \"${spec["mode"]}\": entry or normal")
        val place = Theatre.PLACES.let { all -> spec["room"]?.let { r -> all.firstOrNull { it.key == r } ?: throw ToolError("no room \"$r\": ${all.joinToString { it.key }}") } ?: all.first() }
        val (name, kit) = kit(THEATRE_KITS, spec, "Theatre of Blood")
        val done = Fixtures.setup(p, kit, test = true) // test: a Beta test's kit too (Fixtures gates it on the player Beta sets up)
        fillBlowpipe(p)
        val room = Theatre.enter(p, mode, place)
        (spec["team"] as? Number)?.let { room.raid.countAs(it.toInt()) }
        (spec["wave"] as? Number)?.let { ((room as? content.minigame.theatreofblood.Nylocas.Fight) ?: throw ToolError("only the nylocas room has waves")).startAt(it.toInt()) }
        return done + "${place.title}'s room, ${mode.name.lowercase()} mode, in the $name kit"
    }
}
