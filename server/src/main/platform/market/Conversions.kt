package platform.market

import content.area.wiztower.SplitbarkWizardDialogue.SplitBark
import content.data.ChargedItem
import content.interfaces.FurClothingInterface
import content.interfaces.SawmillPlankInterface.Plank
import content.item.EnchantJewelleryTabListener
import content.item.FruitCuttingListener.Fruit
import content.item.PoisonedWeaponListeners.PoisonSets
import content.item.WaterSourceListener.WaterVessel
import content.minigame.shadesofmortton.MorttonPyres
import content.quest.shadesofmortton.ShadesOfMortton
import content.skill.construction.ClockmakersBenchPlugin.Craftable
import content.skill.construction.CrestType
import content.skill.construction.Decoration
import content.skill.construction.LecternPlugin.TeleTabButton
import content.skill.cooking.CalquatDecant
import content.skill.cooking.DairyProduct
import content.skill.cooking.DoughMakingListener
import content.skill.cooking.MixScript
import content.skill.cooking.PieListener.PieProduct
import content.skill.cooking.PizzaListener.PizzaProduct
import content.skill.cooking.PotatoListener.PotatoProduct
import content.skill.cooking.SkeweredFoodListener
import content.skill.cooking.StewListener.StewProduct
import content.skill.cooking.ToppingListener.ToppingProduct
import content.skill.crafting.HeraldicProduct
import content.skill.crafting.PotteryItem
import content.skill.crafting.SnelmCraftPlugin
import content.skill.crafting.StuddedArmourPlugin.StuddedArmour
import content.skill.crafting.WeaveOptionPlugin.WeavingItem
import content.skill.fletching.KebbitBoltListener
import content.skill.herblore.BarbarianPotion
import content.skill.magic.ChargeOrbData
import content.skill.magic.PlankType
import content.skill.runecrafting.CombinationRune
import content.skill.runecrafting.Rune
import content.skill.runecrafting.UltraPouch
import content.skill.smithing.BarbSpearListener
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import platform.market.Recipes.Batch
import platform.market.Recipes.Recipe
import platform.market.Recipes.Stack
import platform.scaling.Preset

/**
 * The ways the game turns items into others by hand: an item used on another, a bench, an altar, a tradesman's fee; a
 * set at a time, or a batch of sets where the skill's action takes one (Batch.PROCESS, as [Recipes]). Read from the handlers' own tables where they have one; where a handler
 * spells its items out in code, so does the line here, naming it. [ValueChain] prices their inputs as it does a recipe's;
 * the market makers' flows (Flows) are the skills' recipes alone. What one gives back (a bucket, a pot) is an output too.
 *
 * The ticks are the handler's, one where a click does it at once; a whole pack a click is a tenth of one. What is made
 * only at a place away from a bank takes its share of a trip there, at OSRS's pace ([TRIP]).
 */
object Conversions {
    /**
     * A trip from a bank to an altar and back, in ticks: 55 an hour of 600 ms ticks (the OSRS Wiki's Money making guide,
     * Crafting nature runes through the Abyss, captured 2026-12-16).
     */
    const val TRIP = 6000.0 / 55

    /** A spell's runes: kept at the rune_saving dial's share. */
    private val RUNES = setOf(Items.FIRE_RUNE_554, Items.WATER_RUNE_555, Items.AIR_RUNE_556, Items.EARTH_RUNE_557, Items.LAW_RUNE_563,
        Items.COSMIC_RUNE_564, Items.NATURE_RUNE_561, Items.ASTRAL_RUNE_9075)

    /** The essence one trip takes at Runecrafting [level]: 24 slots beside the four pouches, the pouches the level fills at the preset's size (PouchManager), the Ultra pouch where the world has it. */
    private fun essence(level: Int): Double = 24 + Preset.double("pouch_capacity").coerceAtLeast(1.0) *
        listOf(1 to 3, 25 to 6, 50 to 9, 75 to 12).sumOf { (at, n) -> if (level >= at) n else 0 } +
        (if (Preset.dials["ultra_pouch"] == true && level >= UltraPouch.LEVEL) UltraPouch.CAPACITY else 0)

    fun build(): List<Recipe> {
        val out = ArrayList<Recipe>()
        fun addAt(skill: Int, name: String, inputs: List<Item>, outputs: List<Item>, level: Int, spell: Boolean, xp: Double = 0.0, batch: Batch = Batch.NONE, ticks: () -> Double) {
            if ((inputs + outputs).any { it.id <= 0 }) return
            out.add(Recipe(name, inputs.map { Stack(it.id, it.amount, spell && it.id in RUNES) }, outputs.map { Stack(it.id, it.amount) }, ticks, level, batch, skill, xp))
        }
        fun add(skill: Int, name: String, inputs: List<Item>, outputs: List<Item>, level: Int, ticks: Number, spell: Boolean = false, xp: Double = 0.0, batch: Batch = Batch.NONE) =
            addAt(skill, name, inputs, outputs, level, spell, xp, batch) { ticks.toDouble() }
        fun one(skill: Int, name: String, vararg inputs: Int, to: Int, level: Int, ticks: Number, xp: Double = 0.0, batch: Batch = Batch.NONE) = add(skill, name, inputs.map { Item(it) }, listOf(Item(to)), level, ticks, xp = xp, batch = batch)
        val none = ValueChain.NO_SKILL

        // Cooking: MixScript's two ticks, the containers it gives back (containerIngredient)
        fun mix(name: String, a: Int, b: Int, to: Int, level: Int, n: Int = 1, xp: Double = 0.0) = add(Skills.COOKING, name, listOf(Item(a), Item(b, n)), listOf(Item(to)) + listOf(a, b).mapNotNull {
            when (it) { Items.BUCKET_OF_WATER_1929, Items.COMPOST_6032 -> Item(Items.BUCKET_1925); Items.FRIED_MUSHROOMS_7082 -> Item(Items.BOWL_1923); else -> null }
        }, level, 2, xp = xp, batch = if (to == MixScript.ONE_AT_A_TIME) Batch.NONE else Batch.PROCESS)
        for (p in PieProduct.values()) mix("fill ${p.name}", p.base, p.added, p.product, p.minimumLevel)
        for (p in PizzaProduct.values()) mix("top ${p.name}", p.added, p.base, p.product, p.minimumLevel, xp = p.experience)
        for (s in StewProduct.values()) mix("stew ${s.name}", s.base, s.added, s.product, s.minimumLevel)
        for (t in ToppingProduct.values()) mix("topping ${t.name}", t.base, t.added, t.product, t.minimumLevel, xp = t.experience)
        mix("butter a potato", Items.BAKED_POTATO_6701, Items.PAT_OF_BUTTER_6697, Items.POTATO_WITH_BUTTER_6703, 39, xp = 40.5) // PotatoListener
        for (p in PotatoProduct.values()) mix("top ${p.name}", Items.POTATO_WITH_BUTTER_6703, p.added, p.product, p.minimumLevel, xp = p.experience)
        mix("pie shell", Items.PIE_DISH_2313, Items.PASTRY_DOUGH_1953, Items.PIE_SHELL_2315, 1) // PieShellListener
        mix("spice a curry", Items.UNCOOKED_STEW_2001, Items.SPICE_2007, Items.UNCOOKED_CURRY_2009, 60) // CurryListener
        mix("leaf a curry", Items.UNCOOKED_STEW_2001, Items.CURRY_LEAF_5970, Items.UNCOOKED_CURRY_2009, 60, 3)
        for (c in listOf(Items.CHOCOLATE_BAR_1973, Items.CHOCOLATE_DUST_1975)) mix("ice a cake", Items.CAKE_1891, c, Items.CHOCOLATE_CAKE_1897, 50, xp = 30.0) // ChocolateCakeListener
        mix("wrap an oomlie", Items.RAW_OOMLIE_2337, Items.PALM_LEAF_2339, Items.WRAPPED_OOMLIE_2341, 50) // OomlieWrapListener
        for ((full, empty) in DoughMakingListener.FULL_WATER_CONTAINERS_TO_EMPTY_CONTAINERS) for (d in DoughMakingListener.DoughProduct.values())
            add(Skills.COOKING, "knead ${d.name}", listOf(Item(Items.POT_OF_FLOUR_1933), Item(full)), listOf(Item(d.itemId), Item(Items.EMPTY_POT_1931), Item(empty)), d.requiredCookingLevel, 2, batch = Batch.PROCESS)
        add(Skills.COOKING, "mix a cake", listOf(Items.EGG_1944, Items.BUCKET_OF_MILK_1927, Items.POT_OF_FLOUR_1933, Items.CAKE_TIN_1887).map { Item(it) },
            listOf(Item(Items.UNCOOKED_CAKE_1889), Item(Items.EMPTY_POT_1931), Item(Items.BUCKET_1925)), 40, 1) // CakeListener
        for ((meat, skewered) in SkeweredFoodListener().skewerMap) one(Skills.COOKING, "skewer", meat, Items.IRON_SPIT_7225, to = skewered, level = 11, ticks = 1)
        for (k in listOf(Items.KEBAB_1971, Items.UGTHANKI_KEBAB_1883, Items.UGTHANKI_KEBAB_1885)) one(none, "sauce a kebab", k, Items.RED_HOT_SAUCE_4610, to = Items.SUPER_KEBAB_4608, level = 1, ticks = 1) // SaucyKebabListener
        one(Skills.COOKING, "chocolate milk", Items.BUCKET_OF_MILK_1927, Items.CHOCOLATE_DUST_1975, to = Items.CHOCOLATEY_MILK_1977, level = 4, ticks = 1) // HangoverRecipe
        one(none, "hangover cure", Items.CHOCOLATEY_MILK_1977, Items.SNAPE_GRASS_231, to = Items.HANGOVER_CURE_1504, level = 1, ticks = 1)
        one(Skills.COOKING, "ferment wine", Items.GRAPES_1987, Items.JUG_OF_WATER_1937, to = Items.JUG_OF_WINE_1993, level = 35, ticks = 1, xp = 200.0) // WineFermentListener
        for (d in DairyProduct.values()) for (i in d.inputs) add(Skills.COOKING, "churn ${d.name}", listOf(i), // DairyChurnPulse
            listOf(d.product) + (if (i.id == Items.BUCKET_OF_MILK_1927) listOf(Item(Items.BUCKET_1925)) else emptyList()), d.level, 8, xp = d.experience)
        // FishCuttingPulse: half the fish give roe or caviar, about half of those offcuts too
        for ((fish, roe) in listOf(Items.LEAPING_TROUT_11328 to Items.ROE_11324, Items.LEAPING_SALMON_11330 to Items.ROE_11324, Items.LEAPING_STURGEON_11332 to Items.CAVIAR_11326))
            add(Skills.COOKING, "cut a leaping fish", listOf(Item(fish, 4)), listOf(Item(roe, 2), Item(Items.FISH_OFFCUTS_11334)), 1, 4)

        // at a click, no skill
        for (f in Fruit.values()) { // FruitCuttingDialogue
            if (f.chunk > 0) one(none, "dice ${f.name}", f.fruit, to = f.chunk, level = 1, ticks = 2)
            add(none, "slice ${f.name}", listOf(Item(f.fruit)), listOf(f.slice), 1, 2)
        }
        for (v in WaterVessel.values()) for (i in v.inputs) one(none, "fill ${v.name}", i, to = v.output, level = 1, ticks = 1)
        one(none, "open a coconut", Items.COCONUT_5974, to = Items.COCONUT_5976, level = 1, ticks = 1) // CoconutListener
        add(none, "coconut milk", listOf(Item(Items.COCONUT_5976), Item(Items.VIAL_229)), listOf(Item(Items.COCONUT_MILK_5935), Item(Items.COCONUT_SHELL_5978)), 1, 1)
        for ((full, empty) in DoughMakingListener.FULL_WATER_CONTAINERS_TO_EMPTY_CONTAINERS) add(none, "soften clay", listOf(Item(Items.CLAY_434), Item(full)), listOf(Item(Items.SOFT_CLAY_1761), Item(empty)), 1, 2) // SoftclayPlugin
        for (s in PoisonSets.values()) for (p in listOf(s.p, s.pp, s.ppp)) add(none, "wipe ${s.name}", listOf(Item(p, 5)), listOf(Item(s.base, 5)), 1, 1) // five a cloth
        for (s in PoisonSets.values()) for ((poison, p) in listOf(Items.WEAPON_POISON_187 to s.p, Items.WEAPON_POISON_PLUS_5937 to s.pp, Items.WEAPON_POISON_PLUS_PLUS_5940 to s.ppp))
            add(none, "poison ${s.name}", listOf(Item(s.base, 5), Item(poison)), listOf(Item(p, 5), Item(Items.VIAL_229)), 1, 1) // five a vial, the vial given back
        for (k in CalquatDecant.calquatDrinks.values) for ((keg, pint) in listOf(
            listOf(k.oneDose, k.twoDose, k.threeDose, k.fourDose) to k.glass, listOf(k.oneMature, k.twoMature, k.threeMature, k.fourMature) to k.matureGlass))
            for ((i, g) in keg.withIndex()) add(none, "pour a keg", listOf(Item(g), Item(Items.BEER_GLASS_1919, i + 1)), listOf(Item(pint, i + 1), Item(k.emptyKeg)), 1, i + 1)
        // CalquatDecant.combineKegs: two part-filled kegs of one drink into a fuller one, and the rest or an empty keg
        for (k in CalquatDecant.calquatDrinks.values) for (keg in listOf(listOf(k.oneDose, k.twoDose, k.threeDose, k.fourDose), listOf(k.oneMature, k.twoMature, k.threeMature, k.fourMature)))
            for (a in 1..3) for (b in a..3) add(none, "combine kegs", listOf(Item(keg[a - 1]), Item(keg[b - 1])),
                listOf(Item(keg[minOf(a + b, 4) - 1]), Item(if (a + b > 4) keg[a + b - 5] else k.emptyKeg)), 1, 1)
        add(none, "split granite (2kg)", listOf(Item(Items.GRANITE_2KG_6981)), listOf(Item(Items.GRANITE_500G_6979, 4)), 1, 1) // GraniteSplittingPlugin
        add(none, "split granite (5kg)", listOf(Item(Items.GRANITE_5KG_6983)), listOf(Item(Items.GRANITE_2KG_6981, 2), Item(Items.GRANITE_500G_6979, 2)), 1, 1)
        for (p in Plank.values()) add(none, "saw ${p.name}", listOf(p.log, Item(Items.COINS_995, p.price)).map { Item(it.id, if (it.id == Items.COINS_995) it.amount else 1) }, listOf(Item(p.plank.id)), 1, TRIP / 27)
        for ((dye, from) in listOf(Items.RED_DYE_1763 to Item(Items.REDBERRIES_1951, 3), Items.YELLOW_DYE_1765 to Item(Items.ONION_1957, 2), Items.BLUE_DYE_1767 to Item(Items.WOAD_LEAF_1793, 2)))
            add(none, "dye", listOf(from, Item(Items.COINS_995, 5)), listOf(Item(dye)), 1, 4) // AggieDialogue
        for (f in FurClothingInterface.FUR_CLOTHING.values()) add(none, "tailor ${f.name}", listOf(f.requiredFur, Item(Items.COINS_995, f.price)), listOf(f.product), 1, 0.1)
        for (s in SplitBark.values()) add(none, "splitbark ${s.name}", listOf(Item(Items.BARK_3239, s.amt), Item(Items.FINE_CLOTH_3470, s.amt), Item(Items.COINS_995, s.cost)), listOf(Item(s.itemId)), 1, 0.1)
        // ImpJarCreatePlugin: repellent from oil and a flower; a jar and a lamp filled at the still
        for (f in (Items.FLOWERS_2460..Items.FLOWERS_2476 step 2) + listOf(Items.MARIGOLDS_6010, Items.NASTURTIUMS_6012)) one(none, "imp repellent", Items.ANCHOVY_OIL_11264, f, to = Items.IMP_REPELLENT_11262, level = 1, ticks = 1)
        one(none, "impling jar", Items.IMP_REPELLENT_11262, Items.BUTTERFLY_JAR_10012, to = Items.IMPLING_JAR_11260, level = 1, ticks = 2)
        for ((empty, full) in listOf(4525 to 4522, 4535 to 4537, 4546 to 4548, 4700 to 4701)) one(none, "oil a lamp", empty, Items.SWAMP_TAR_1939, to = full, level = 1, ticks = 2 + TRIP / 14)
        add(none, "slice a watermelon", listOf(Item(Items.WATERMELON_5982)), listOf(Item(Items.WATERMELON_SLICE_5984, 3)), 1, 1) // WatermelonSliceListener
        one(none, "pull a toad's legs", Items.SWAMP_TOAD_2150, to = Items.TOADS_LEGS_2152, level = 1, ticks = 1) // SwampToadPlugin
        add(none, "plant mithril seeds", listOf(Item(Items.MITHRIL_SEEDS_299, 6006)), (Items.FLOWERS_2462..Items.FLOWERS_2472 step 2).map { Item(it, 898) } +
            listOf(Item(Items.FLOWERS_2460, 600), Item(Items.FLOWERS_2476, 12), Item(Items.FLOWERS_2474, 6)), 1, 3 * 6006) // MithrilSeedsListener's odds over 6,006 seeds
        one(none, "crystal key", Items.LOOP_HALF_OF_A_KEY_987, Items.TOOTH_HALF_OF_A_KEY_985, to = Items.CRYSTAL_KEY_989, level = 1, ticks = 1) // CrystalKeyCreateListener
        for (c in ChargedItem.values()) for ((more, less) in c.ids.toList().zipWithNext()) one(none, "use a charge of ${c.name}", more, to = less, level = 1, ticks = 5)
        for (c in listOf(ChargedItem.AMULET_OF_GLORY, ChargedItem.AMULET_OF_GLORYT, ChargedItem.SKILLS_NECKLACE, ChargedItem.COMBAT_BRACELET)) for (worn in c.ids.drop(1)) // HeroGuildPlugin: at no trip, a geyser titan does glories beside a bank
            one(none, "recharge ${c.name}", worn, to = c.ids.first(), level = 1, ticks = 1)
        // RechargeSceptre: the Guardian mummy fills a Pharaoh's sceptre for 24 clay or ivory artefacts, 12 stone or 6 gold, a trip into the pyramid
        for (sceptre in listOf(9046, 9048, 9050)) for ((artefact, n) in listOf(9026 to 24, 9032 to 24, 9036 to 24, 9042 to 12, 9030 to 12, 9038 to 12, 9040 to 6, 9028 to 6, 9034 to 6))
            add(none, "recharge a sceptre", listOf(Item(sceptre), Item(artefact, n)), listOf(Item(9044)), 1, TRIP)
        for ((tablet, jewels) in EnchantJewelleryTabListener().TAB_MAPPING) for ((from, to) in jewels) one(none, "enchant by tablet", tablet, from, to = to, level = 1, ticks = 2)

        // Crafting
        for (p in PotteryItem.values()) {
            add(Skills.CRAFTING, "shape ${p.name}", listOf(Item(Items.SOFT_CLAY_1761)), listOf(p.unfinished), p.level, 5, xp = p.exp, batch = Batch.PROCESS)
            add(Skills.CRAFTING, "fire ${p.name}", listOf(p.unfinished), listOf(p.product), p.level, 5, xp = p.fireExp, batch = Batch.PROCESS)
        }
        for (w in WeavingItem.values()) add(Skills.CRAFTING, "weave ${w.name}", listOf(w.required), listOf(w.product), w.level, 5, xp = w.experience, batch = Batch.PROCESS)
        for (s in StuddedArmour.values()) add(Skills.CRAFTING, "stud ${s.name}", listOf(s.item, Item(Items.STEEL_STUDS_2370)), listOf(s.studded), s.level, 5, xp = s.experience, batch = Batch.PROCESS)
        for ((shell, snelm) in SnelmCraftPlugin.DATA.map { it[0] to it[1] }) one(Skills.CRAFTING, "snelm", shell, to = snelm, level = 15, ticks = 1, xp = 32.5, batch = Batch.PROCESS)
        one(Skills.CRAFTING, "limestone brick", Items.LIMESTONE_3211, to = Items.LIMESTONE_BRICK_3420, level = 12, ticks = 2, xp = 6.0, batch = Batch.PROCESS) // ShadesOfMorttonListeners.carveLimestone
        for ((vamb, spiky) in listOf(1063 to 10077, 1065 to 10079, 2487 to 10081, 2489 to 10083, 2491 to 10085)) one(Skills.CRAFTING, "spike vambraces", vamb, Items.KEBBIT_CLAWS_10113, to = spiky, level = 32, ticks = 1, batch = Batch.PROCESS) // SpikyVambraces
        for ((a, b, lantern) in listOf(Triple(4527, 36, 4529), Triple(4527, 38, 4532), Triple(4525, 4540, 4535), Triple(4544, 4542, 4546), Triple(4544, Items.SAPPHIRE_1607, 4700)))
            one(none, "lantern", a, b, to = lantern, level = 1, ticks = 1) // LanternCrafting
        for (c in Craftable.values()) add(Skills.CRAFTING, "clockmaker's ${c.name}", c.materials.map { Item(it.id) }, listOf(Item(c.itemId)), c.craftingLevel, 4) // its menus
        for (h in HeraldicProduct.values()) for (c in CrestType.values()) if (c != CrestType.NULL) // EaselListener: at a house's easel, in the house's crest
            add(Skills.CRAFTING, "heraldic ${h.name}", listOfNotNull(Item(h.primaryMaterialId), h.secondaryMaterialId?.let { Item(it) }), listOf(Item(h.productForCrest(c))), h.craftingReq, 2)

        // Fletching, Smithing, Herblore
        for (b in KebbitBoltListener.HuntingBolt.values()) add(Skills.FLETCHING, "bolts ${b.name}", listOf(Item(b.spike)), listOf(Item(b.bolts, KebbitBoltListener.PER_SPIKE)), b.level, KebbitBoltListener.DELAY, xp = b.xp, batch = Batch.PROCESS)
        one(Skills.FLETCHING, "grapple", Items.MITHRIL_BOLTS_9142, Items.MITH_GRAPPLE_TIP_9416, to = Items.MITH_GRAPPLE_9418, level = 59, ticks = 3) // GrappleListeners
        one(Skills.FLETCHING, "rope a grapple", Items.MITH_GRAPPLE_9418, Items.ROPE_954, to = Items.MITH_GRAPPLE_9419, level = 59, ticks = 3)
        for (b in BarbSpearListener.SPEARS) for (made in listOf(b.spearId, b.hastaId)) one(Skills.SMITHING, "barbarian smithing", b.barId, b.logId, to = made, level = b.level, ticks = 4, batch = Batch.PROCESS)
        one(Skills.SMITHING, "dragon sq shield", Items.SHIELD_LEFT_HALF_2366, Items.SHIELD_RIGHT_HALF_2368, to = Items.DRAGON_SQ_SHIELD_1187, level = 60, ticks = 5) // DragonShieldDialogue
        val (hilts, blade) = listOf(11702 to 11694, 11704 to 11696, 11706 to 11698, 11708 to 11700) to 11690 // GodswordDialogue
        add(Skills.SMITHING, "godsword blade", listOf(11710, 11712, 11714).map { Item(it) }, listOf(Item(blade)), 80, 5)
        for ((hilt, sword) in hilts) one(none, "godsword", blade, hilt, to = sword, level = 1, ticks = 1)
        for (b in BarbarianPotion.values()) for (fish in listOfNotNull(Items.CAVIAR_11326, Items.ROE_11324.takeIf { b.isBoth() })) // BarbarianMixListener
            one(Skills.HERBLORE, "barbarian ${b.name}", b.getItem(), fish, to = b.getProduct(), level = b.getLevel(), ticks = 1, batch = Batch.PROCESS)

        // MorttonPyres: sacred oil by the four-dose vial, four logs at a time; a part-filled vial oils one where it holds the log's doses, what is left given back
        for (l in MorttonPyres.LOGS) {
            add(Skills.FIREMAKING, "oil logs", listOf(Item(l.log, 4), Item(Items.SACRED_OIL4_3430, l.doses)), listOf(Item(l.pyreLog, 4)), l.level, 4)
            for (n in l.doses..3) add(Skills.FIREMAKING, "oil a log", listOf(Item(l.log), Item(ShadesOfMortton.SACRED_OIL[4 - n])),
                listOf(Item(l.pyreLog), Item(if (n == l.doses) Items.VIAL_229 else ShadesOfMortton.SACRED_OIL[4 - n + l.doses])), l.level, 1)
        }
        // MorttonTemple.sanctifyOil: olive oil into sacred oil dose for dose, for 27 sanctity a dose; a repair of the temple adds 7 to 10, a
        // try every three ticks that succeeds about half the time at 50 Crafting (its timber, paste and bricks left out, which only add to the cost)
        for ((i, oil) in ShadesOfMortton.OLIVE_OIL.withIndex()) add(none, "sanctify oil", listOf(Item(oil)), listOf(Item(ShadesOfMortton.SACRED_OIL[i])), 1, (4 - i) * 27 * 3 / (8.5 * 0.5))

        // Magic: a lectern's tablets, six ticks each, by a staff's elemental runes or bought ones; orbs at an obelisk; Plank Make
        for (t in TeleTabButton.values()) add(Skills.MAGIC, "tablet ${t.name}", t.requiredItems.toList().filter { it.id !in Items.FIRE_RUNE_554..Items.EARTH_RUNE_557 }, listOf(Item(t.tabItem.id)), t.level, 6, batch = Batch.PROCESS)
        for (o in ChargeOrbData.values()) add(Skills.MAGIC, o.name, o.requiredRunes.toList(), listOf(Item(o.chargedOrb)), o.level, 6 + TRIP / 27, spell = true)
        for (p in PlankType.values()) add(Skills.MAGIC, "Plank Make ${p.name}", listOf(p.log, Item(Items.COINS_995, p.price), Item(Items.ASTRAL_RUNE_9075, 2), Item(Items.NATURE_RUNE_561), Item(Items.EARTH_RUNE_557, 15)),
            listOf(p.plank), 86, 3, spell = true)

        // Construction: a workbench's flatpacks, which take their materials (never their nails) even where building is free (WorkbenchListeners)
        for (d in Decoration.values()) if (d.flatpackItemID > 0)
            add(Skills.CONSTRUCTION, "flatpack ${d.name}", d.items.toList(), listOf(Item(d.flatpackItemID)), d.level, 3)

        // Runecrafting: an essence into its rune, as many as the level binds (RuneCraftPulse.getMultiplier), at a trip's share
        for (r in Rune.values()) for ((i, at) in (r.multiple?.toList().orEmpty().ifEmpty { listOf(1) }).withIndex()) {
            val level = maxOf(at, r.level)
            if (level > 99) continue
            for (from in listOfNotNull(Items.PURE_ESSENCE_7936, Items.RUNE_ESSENCE_1436.takeIf { r.isNormal }))
                addAt(Skills.RUNECRAFTING, "bind ${r.name} x${i + 1}", listOf(Item(from)), listOf(Item(r.rune.id, i + 1)), level, false) { TRIP / essence(level) }
        }
        // CombinationRunePlugin: pure essence and an elemental rune into a combination rune at the other element's altar, one for one in a
        // binding necklace (the talisman a trip and the necklace's charges left out, which only add to the cost)
        for (c in CombinationRune.values()) for (r in c.runes)
            addAt(Skills.RUNECRAFTING, "combine ${c.name}", listOf(Item(Items.PURE_ESSENCE_7936), Item(r.rune.id)), listOf(Item(c.rune.id)), c.level, false) { TRIP / essence(c.level) }
        return out
    }
}
