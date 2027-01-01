package tests.knowledge

import TestUtils
import MockSession
import content.data.Quests
import content.skill.cooking.CookableItems
import content.skill.cooking.DairyProduct
import content.skill.cooking.PieListener
import content.skill.cooking.PizzaListener
import content.skill.cooking.PotatoListener
import content.skill.cooking.StewListener
import content.skill.cooking.ToppingListener
import content.skill.crafting.BattlestaffListener
import content.skill.crafting.StuddedArmourPlugin
import content.skill.crafting.LeatherCrafting
import content.skill.crafting.SnakeSkin
import content.skill.crafting.Gems
import content.skill.crafting.GlassProduct
import content.skill.crafting.JewelleryCrafting
import content.skill.crafting.PotteryItem
import content.skill.crafting.SilverProduct
import content.skill.crafting.SpinningItem
import content.skill.fletching.Feathers
import content.skill.fletching.ArrowCraftInfo
import content.skill.fletching.ArrowListeners
import content.skill.fletching.BoltCraftInfo
import content.skill.fletching.UnfinishedCrossbowCraftInfo
import content.skill.fletching.DartCraftInfo
import content.skill.fletching.GemBoltsCraftInfo
import content.skill.fletching.LogCraftInfo
import content.skill.fletching.StringableCraftInfo
import content.skill.herblore.BarbarianPotion
import content.skill.herblore.FinishedPotion
import content.skill.herblore.GrindingItem
import content.skill.herblore.Herbs
import content.skill.herblore.Tars
import content.skill.herblore.UnfinishedPotion
import content.skill.smithing.Bars
import content.skill.smithing.Bar
import org.rs09.consts.Items
import content.skill.fishing.FishingSpot
import content.skill.prayer.Bones
import content.skill.mining.MiningNode
import content.skill.woodcutting.WoodcuttingNode
import core.cache.Cache
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.interaction.InteractionListeners
import core.game.interaction.UseWithHandler
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.requirement.QPReq
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.game.requirement.Requirement
import core.game.requirement.SkillReq
import core.game.node.entity.skill.Skills
import core.game.system.config.ItemConfigParser
import core.plugin.ClassScanner
import core.net.packet.PacketWriteQueue
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * academy: the engine half of the knowledge store (wiki/knowledge/build.py is the other half). It loads the world the way
 * GameWorld.prompt does (cache, configs, every content class and legacy plugin) and writes what only the engine knows:
 * cache names and options, where every named object is placed (decoded from the map squares, with the loader's
 * bridge rule), which options and use-with pairs content handles, the registered quests with their requirements and
 * journal text per stage, and the world map's labels. Runs only when -Dknowledge.out=<file> is given (`just knowledge`).
 */
class KnowledgeDumpTest {
    @Test
    fun dump() {
        val out = System.getProperty("knowledge.out")
        assumeTrue(out != null, "set -Dknowledge.out to dump")
        TestUtils.preTestSetup()
        ClassScanner.scanClasspath()
        ClassScanner.loadPureInterfaces()
        ClassScanner.loadSideEffectfulPlugins()
        // the engine's own values, then the remapped ones the server sets at startup (platform.market.Values)
        engineValues = ItemDefinition.getDefinitions().mapValues { it.value.value }
        platform.market.Values.apply()

        val root = JSONObject()
        root["items"] = items()
        root["npcs"] = npcs()
        root["scenery"] = scenery()
        root["placements"] = placements()
        root["listeners"] = listeners()
        root["quests"] = quests()
        root["labels"] = labels()
        root["skilling"] = skilling()
        root["recipes"] = recipes()
        root["shops"] = codeShops()
        root["dungeonDrops"] = dungeonDrops()
        val made = (root["recipes"] as JSONArray).map { it as JSONObject }
        assertTrue(made.any { it["product"] == Items.STEEL_BAR_2353 && it["level"] == 30 && it["station"] == "furnace" }, "steel bar is smelted at 30")
        assertTrue(made.any { it["product"] == Items.RUNE_PLATEBODY_1127 && (it["inputs"] as JSONArray).toString() == "[[${Items.RUNITE_BAR_2363},5]]" }, "rune platebody takes 5 bars")
        val worn = (root["items"] as JSONArray).map { it as JSONObject }.associate { it["id"] to it["config"] as JSONObject? }
        assertTrue(worn[content.item.Defenders.DRAGON]?.get("bonuses") == "25,24,23,-3,-2,25,24,23,-3,-2,10,6,0,0,0", "the dragon defender's stats, set at startup")
        assertTrue(worn[content.skill.skillcapes.MaxCape.FIRE_CAPE]?.get("requirements") != null, "the Fire max cape's 99s, set at startup")
        File(out!!).apply { parentFile?.mkdirs() }.writeText(root.toJSONString())
    }

    /** Shops the content runs itself, not shops.json, in shops.json's shape with their currency named and a price each: the Dungeoneering Rewards trader's. */
    private fun codeShops(): JSONArray = JSONArray().apply {
        val stock = content.minigame.dungeoneering.Rewards.STOCK.filter { it.id != content.minigame.dungeoneering.Rewards.XP }
        add(JSONObject().apply {
            this["id"] = "dungeoneering-rewards"; this["title"] = "Dungeoneering rewards"
            this["npcs"] = content.minigame.dungeoneering.KinshipListeners.TRADER.toString()
            this["currency_name"] = "Dungeoneering tokens"
            this["stock"] = stock.joinToString("") { "{${it.id},1,0}" }
            this["prices"] = JSONObject().apply { stock.forEach { this[it.id.toString()] = "%,d (Dungeoneering %d)".format(it.cost, it.level) } }
        })
    }

    /** What Daemonheim's monsters drop, a table per name and span of levels (content.minigame.dungeoneering.DungeonDrops), each drop [item, amount, rate]. */
    private fun dungeonDrops(): JSONArray = JSONArray().apply {
        content.minigame.dungeoneering.DungeonDrops.tables().forEach { t ->
            add(JSONObject().apply {
                this["name"] = t.name; this["levels"] = t.levels
                this["ids"] = JSONArray().apply { addAll(t.ids) }
                this["drops"] = JSONArray().apply { t.drops.forEach { d -> add(JSONArray().apply { add(d.id); add(d.amount); add(d.rate) }) } }
            })
        }
    }

    private fun strings(a: Array<String?>?): JSONArray = JSONArray().apply { a?.filterNotNull()?.filter { it != "null" && it.isNotBlank() }?.forEach { add(it) } }
    /** The legacy plugins' handled options, option -> handler class. */
    private fun handled(handlers: Map<String, Any?>): JSONObject = JSONObject().apply { handlers.filterKeys { it.startsWith("option:") }.forEach { (k, v) -> this[k.removePrefix("option:")] = owner(v) } }

    /** Item values before the academy's remap (server/tools/market/values.py reads them as the engine's own). */
    private var engineValues: Map<Int, Int> = emptyMap()

    private fun items(): JSONArray {
        val list = JSONArray()
        for ((id, d) in ItemDefinition.getDefinitions().toSortedMap()) {
            if (d.name == null || d.name == "null") continue
            list.add(JSONObject().apply {
                this["id"] = id
                this["name"] = d.name
                this["members"] = d.isMembersOnly
                this["value"] = d.value
                engineValues[id]?.let { if (it != d.value) this["engineValue"] = it }
                if (id in platform.scaling.Batching.made) this["batched"] = true // a making action makes the world's batch of it from as many sets
                this["stackable"] = d.isStackable
                if (d.isTradeable) this["tradeable"] = true // the server's own, with items its code makes tradeable (content.item.DragonPickaxe)
                if (d.isUnnoted) this["botKind"] = platform.market.Classes.kind(id).name // the bots' own class (shops, rare flags, exchange sets), for the wiki's money pages
                if (!d.isUnnoted) this["noteOf"] = d.noteId
                if (d.lendTemplateId >= 0) this["lentOf"] = d.lendId
                if (d.recolourTemplateId >= 0) this["recolourOf"] = d.recolourId
                this["options"] = strings(d.inventoryOptions)
                this["ground"] = strings(d.groundOptions)
                this["handled"] = handled(d.handlers)
                config(d.handlers)?.let { this["config"] = it }
            })
        }
        return list
    }

    /**
     * A worn item's config as the world holds it after the listeners load, in item_configs' own format, for build.py to
     * read over item_configs.json: the items whose stats are set at startup (content.item.Defenders.configure, the Max and
     * Fire max capes' content.skill.skillcapes.MaxCape.configure) have none or stale ones there. Null for an item not worn.
     */
    private fun config(h: Map<String, Any?>): JSONObject? {
        val slot = h[ItemConfigParser.EQUIP_SLOT] as? Int ?: return null
        return JSONObject().apply {
            this[ItemConfigParser.EQUIP_SLOT] = slot.toString()
            (h[ItemConfigParser.BONUS] as? IntArray)?.let { this[ItemConfigParser.BONUS] = it.joinToString(",") }
            @Suppress("UNCHECKED_CAST")
            (h[ItemConfigParser.REQUIREMENTS] as? Map<Int, Int>)?.takeIf { it.isNotEmpty() }?.let { r ->
                this[ItemConfigParser.REQUIREMENTS] = r.entries.sortedBy { it.key }.joinToString("-") { "{${it.key},${it.value}}" }
            }
            (h[ItemConfigParser.EXAMINE] as? String)?.let { this[ItemConfigParser.EXAMINE] = it }
            (h[ItemConfigParser.WEIGHT] as? Double)?.let { this[ItemConfigParser.WEIGHT] = it.toString() }
        }
    }

    /** The gathering tables the skills read: each rock and tree by scenery id, each fishing spot's NPC ids and options. */
    internal fun skilling(): JSONObject = JSONObject().apply {
        this["mining"] = JSONArray().apply {
            MiningNode.values().forEach { n -> add(JSONObject().apply { this["id"] = n.id; this["level"] = n.level; this["xp"] = n.experience; this["reward"] = n.reward; this["node"] = n.name }) }
            // the Living Rock Caverns' deposits (content.area.livingrock)
            content.area.livingrock.LivingRock.Deposit.values().forEach { d -> add(JSONObject().apply { this["id"] = d.id; this["level"] = d.level; this["xp"] = d.xp; this["reward"] = d.ore; this["node"] = d.name }) }
        }
        this["woodcutting"] = JSONArray().apply {
            WoodcuttingNode.values().forEach { n -> add(JSONObject().apply { this["id"] = n.id; this["level"] = n.level; this["xp"] = n.experience; this["reward"] = n.reward; this["node"] = n.name }) }
        }
        this["bones"] = JSONArray().apply {
            Bones.values().forEach { b -> add(JSONObject().apply { this["id"] = b.itemId; this["xp"] = b.experience }) }
        }
        this["fishing"] = JSONArray().apply {
            FishingSpot.values().forEach { spot ->
                add(JSONObject().apply {
                    this["spot"] = spot.name
                    this["npcs"] = JSONArray().apply { spot.ids.forEach { add(it) } }
                    this["options"] = JSONArray().apply {
                        spot.options.forEach { o ->
                            add(JSONObject().apply {
                                this["option"] = o.option; this["level"] = o.level; this["tool"] = o.tool
                                this["bait"] = JSONArray().apply { o.bait?.forEach { add(it) } }
                                this["fish"] = JSONArray().apply { o.fish.forEach { f -> add(JSONObject().apply { this["id"] = f.id; this["level"] = f.level; this["xp"] = f.experience }) } }
                            })
                        }
                    }
                })
            }
        }
    }

    /** Production recipes from the skills' own tables: each makes `amount` of `product` from `inputs` ([id, amount]
     * pairs) for `xp` base experience at `level`, with `tools` kept in the inventory and a `station` when the code
     * needs one. A choice of inputs (dairy, roe or caviar, chocolate) is one recipe per choice; feathers are the
     * standard one. Grinding has no skill (""). The few products whose numbers live in a listener's code rather than
     * a table are listed at the end, as that code has them. */
    internal fun recipes(): JSONArray {
        val list = JSONArray()
        fun rec(skill: String, product: Int, amount: Int, level: Int, xp: Double, inputs: List<Pair<Int, Int>>, tools: List<Int> = listOf(), station: String? = null, amountMax: Int? = null) {
            list.add(JSONObject().apply {
                this["skill"] = skill; this["product"] = product; this["amount"] = amount; this["level"] = maxOf(level, 1); this["xp"] = xp
                if (amountMax != null) this["amountMax"] = amountMax
                this["inputs"] = JSONArray().apply { inputs.forEach { (id, n) -> add(JSONArray().apply { add(id); add(n) }) } }
                if (tools.isNotEmpty()) this["tools"] = JSONArray().apply { addAll(tools) }
                if (station != null) this["station"] = station
            })
        }
        val hammer = Items.HAMMER_2347; val knife = Items.KNIFE_946; val chisel = Items.CHISEL_1755; val pestle = Items.PESTLE_AND_MORTAR_233
        val needle = Items.NEEDLE_1733; val thread = Items.THREAD_1734; val feather = Feathers.STANDARD
        // smithing
        Bar.values().forEach { b -> rec("Smithing", b.product.id, b.product.amount, b.level, b.experience, b.ores.map { it.id to it.amount }, station = "furnace") }
        Bars.values().forEach { b ->
            val n = b.smithingType.required
            rec("Smithing", b.product, b.smithingType.productAmount, b.level, b.barType.experience * n, listOf(b.barType.barType to n), listOf(hammer), "anvil")
        }
        // cooking: each raw food the engine looks up (its first entry per raw id). Range only: what CookingRewrite
        // refuses on a fire, sinew (made only on a range), and foods whose fire chances are zero (always burn)
        CookableItems.values().filter { it.raw > 0 && CookableItems.forId(it.raw) == it }.forEach { c ->
            val sinew = c == CookableItems.SINEW
            val product = if (sinew) c.burnt else c.cooked
            val range = sinew || (c.low == 0 && c.high == 0) || c.raw == Items.BREAD_DOUGH_2307 || c.raw == Items.UNCOOKED_CAKE_1889
            rec("Cooking", product, 1, c.level, c.experience, listOf((if (sinew) Items.RAW_BEEF_2132 else c.raw) to 1), station = if (range) "range" else "fire or range")
        }
        DairyProduct.values().forEach { d -> d.inputs.forEach { i -> rec("Cooking", d.product.id, d.product.amount, d.level, d.experience, listOf(i.id to 1), station = "dairy churn") } }
        PieListener.PieProduct.values().forEach { p -> rec("Cooking", p.product, 1, p.minimumLevel, 0.0, listOf(p.base to 1, p.added to 1)) }
        PizzaListener.PizzaProduct.values().forEach { p -> rec("Cooking", p.product, 1, p.minimumLevel, p.experience, listOf(p.base to 1, p.added to 1)) }
        StewListener.StewProduct.values().forEach { p -> rec("Cooking", p.product, 1, p.minimumLevel, 0.0, listOf(p.base to 1, p.added to 1)) }
        ToppingListener.ToppingProduct.values().forEach { p -> rec("Cooking", p.product, 1, p.minimumLevel, p.experience, listOf(p.base to 1, p.added to 1), if (p.cut_name != "") listOf(knife) else listOf()) }
        PotatoListener.PotatoProduct.values().forEach { p -> rec("Cooking", p.product, 1, p.minimumLevel, p.experience, listOf(Items.POTATO_WITH_BUTTER_6703 to 1, p.added to 1)) }
        // fletching
        LogCraftInfo.values().forEach { l ->
            val (n, max) = if (l == LogCraftInfo.OGRE_ARROW_SHAFT) 2 to 6 else l.amount to null
            val inputs = mutableListOf(l.logItemId to 1).apply { if (l == LogCraftInfo.OGRE_COMP_BOW) add(Items.WOLF_BONES_2859 to 1) }
            rec("Fletching", l.finishedItemId, n, l.level, l.experience, inputs, listOf(knife), amountMax = max)
        }
        StringableCraftInfo.values().forEach { s -> rec("Fletching", s.strungItemId, 1, s.level, s.experience, listOf(s.unstrungItemId to 1, (if (s.isCrossbow) Items.CROSSBOW_STRING_9438 else Items.BOW_STRING_1777) to 1)) }
        rec("Fletching", Items.HEADLESS_ARROW_53, 1, 1, 1.0, listOf(Items.ARROW_SHAFT_52 to 1, feather to 1))
        rec("Fletching", Items.FLIGHTED_OGRE_ARROW_2865, 1, ArrowListeners.FLIGHTED_OGRE_ARROW_LEVEL, 1.0, listOf(Items.OGRE_ARROW_SHAFT_2864 to 1, feather to 4))
        ArrowCraftInfo.values().forEach { a -> rec("Fletching", a.arrowItemId, 1, a.level, a.experience, listOf(Items.HEADLESS_ARROW_53 to 1, a.tipItemId to 1)) }
        BoltCraftInfo.values().forEach { b -> rec("Fletching", b.finishedItemId, 1, b.level, b.experience, listOf(b.unfinishedBoltItemId to 1, feather to 1)) }
        DartCraftInfo.values().forEach { d -> rec("Fletching", d.dartItemId, 1, d.level, d.experience, listOf(d.tipItemId to 1, feather to 1)) }
        GemBoltsCraftInfo.values().forEach { g ->
            val tips = when (g) { GemBoltsCraftInfo.PEARLS, GemBoltsCraftInfo.ONYX -> 24; GemBoltsCraftInfo.PEARL -> 6; else -> 12 }
            rec("Fletching", g.tipItemId, tips, g.level, g.experience, listOf(g.gemItemId to 1), listOf(chisel))
            if (g != GemBoltsCraftInfo.PEARLS) rec("Fletching", g.tippedBoltItemId, 1, g.level, g.experience, listOf(g.untippedBoltItemId to 1, g.tipItemId to 1))
        }
        UnfinishedCrossbowCraftInfo.values().forEach { u -> rec("Fletching", u.unstrungCrossbowItemId, 1, u.level, u.experience, listOf(u.stockItemId to 1, u.limbItemId to 1)) }
        // crafting
        Gems.values().forEach { g -> rec("Crafting", g.gem.id, 1, g.level, g.exp, listOf(g.uncut.id to 1), listOf(chisel)) }
        GlassProduct.values().forEach { g -> rec("Crafting", g.producedItemId, g.amount, g.minimumLevel, g.experience, listOf(Items.MOLTEN_GLASS_1775 to 1), listOf(Items.GLASSBLOWING_PIPE_1785)) }
        JewelleryCrafting.JewelleryItem.values().forEach { j ->
            val mould = JewelleryCrafting.mouldFor(ItemDefinition.forId(j.sendItem).name)
            rec("Crafting", j.sendItem, 1, j.level, j.experience, j.items.map { it to 1 }, if (mould > 0) listOf(mould) else listOf(), "furnace")
        }
        SilverProduct.values().forEach { s -> rec("Crafting", s.producedItemId, s.amountProduced, s.minimumLevel, s.xpReward, listOf(Items.SILVER_BAR_2355 to 1), listOf(s.requiredItemId), "furnace") }
        PotteryItem.values().forEach { p ->
            rec("Crafting", p.unfinished.id, 1, p.level, p.exp, listOf(Items.SOFT_CLAY_1761 to 1), station = "potter's wheel")
            rec("Crafting", p.product.id, 1, p.level, p.fireExp, listOf(p.unfinished.id to 1), station = "pottery oven")
        }
        SpinningItem.values().distinctBy { it.button }.forEach { s -> rec("Crafting", s.product, 1, s.level, s.exp, listOf(s.need to 1), station = "spinning wheel") }
        LeatherCrafting.SoftLeather.values().forEach { l -> rec("Crafting", l.product.id, 1, l.level, l.experience, listOf(LeatherCrafting.LEATHER to 1), listOf(needle, thread)) }
        LeatherCrafting.DragonHide.values().forEach { d -> rec("Crafting", d.product, 1, d.level, d.experience, listOf(d.leather to d.amount), listOf(needle, thread)) }
        SnakeSkin.values().forEach { s -> rec("Crafting", s.product.id, 1, s.level, s.experience, listOf(Items.SNAKESKIN_6289 to s.requiredAmount), listOf(needle, thread)) }
        StuddedArmourPlugin.StuddedArmour.values().forEach { s -> rec("Crafting", s.studded.id, 1, s.level, s.experience, listOf(s.item.id to 1, Items.STEEL_STUDS_2370 to 1)) }
        BattlestaffListener.BattlestaffProduct.values().forEach { b -> rec("Crafting", b.producedItemId, b.amountProduced, b.minimumLevel, b.experience, listOf(Items.BATTLESTAFF_1391 to 1, b.requiredOrbItemId to 1)) }
        // herblore
        Herbs.values().forEach { h -> rec("Herblore", h.product.id, 1, h.level, h.experience, listOf(h.herb.id to 1)) }
        UnfinishedPotion.values().forEach { u -> rec("Herblore", u.potion.id, 1, u.level, 0.0, listOf(u.base.id to 1, u.ingredient.id to u.ingredient.amount)) }
        FinishedPotion.values().forEach { f -> rec("Herblore", f.potion.id, 1, f.level, f.experience, listOf(f.unfinished.id to 1, f.ingredient.id to f.ingredient.amount)) }
        BarbarianPotion.values().forEach { b ->
            rec("Herblore", b.getProduct(), 1, b.getLevel(), b.getExp(), listOf(b.getItem() to 1, Items.CAVIAR_11326 to 1))
            if (b.isBoth()) rec("Herblore", b.getProduct(), 1, b.getLevel(), b.getExp(), listOf(b.getItem() to 1, Items.ROE_11324 to 1))
        }
        Tars.values().forEach { t -> rec("Herblore", t.tar.id, 15, t.level, t.experience, listOf(t.ingredient.id to 1, Items.SWAMP_TAR_1939 to 15), listOf(pestle)) }
        GrindingItem.values().forEach { g -> g.items.forEach { i -> rec("", g.product.id, 1, 1, 0.0, listOf(i.id to 1), listOf(pestle)) } }
        // made in a listener's code: OSRS's overload (Overload), anti-venom and the Zulrah items (ZulrahItems), the
        // malevolent armour (Tier90)
        for (dose in 1..4) rec("Herblore", content.skill.herblore.Overload.id(dose), 1, content.skill.herblore.Overload.LEVEL, content.skill.herblore.Overload.XP,
            listOf(Items.TORSTOL_POTIONUNF_111 to 1) + content.skill.herblore.Overload.INGREDIENTS.map { it.consumable.ids[4 - dose] to 1 })
        val zulrah = content.boss.zulrah.ZulrahItems
        for (dose in 1..4) rec("Herblore", content.boss.zulrah.AntiVenom.DOSES[4 - dose], 1, 87, 30.0 * dose, listOf(zulrah.ANTIDOTE_PP[4 - dose] to 1, zulrah.SCALES to 5 * dose))
        rec("Herblore", content.boss.zulrah.AntiVenom.PLUS_DOSES[0], 1, 94, 125.0, listOf(content.boss.zulrah.AntiVenom.DOSES[0] to 1, zulrah.TORSTOL to 1))
        rec("Fletching", zulrah.BLOWPIPE_EMPTY, 1, 78, 120.0, listOf(zulrah.TANZANITE_FANG to 1), listOf(chisel))
        rec("Crafting", zulrah.HELM_UNCHARGED, 1, 52, 120.0, listOf(zulrah.VISAGE to 1), listOf(chisel))
        rec("Crafting", zulrah.TRIDENT_UNCHARGED, 1, 59, 0.0, listOf(zulrah.MAGIC_FANG to 1, zulrah.MYSTIC_WATER_STAFF to 1), listOf(chisel))
        // the totem settles unstable energy (Tier90.settle) and is kept; Enchant Crossbow Bolt, ten bolts a cast, each gem's and its dragon bolts (BoltEnchantingInterface)
        rec("", content.item.tier90.Tier90.ENERGY, 1, 1, 0.0, listOf(content.item.tier90.Tier90.UNSTABLE_ENERGY to 1), listOf(content.item.tier90.Tier90.TOTEM))
        // the early bosses': three shards of a kind at the Volcanic Forge, and an essence on a battlestaff
        content.boss.early.RewardsListener.WARDS.forEach { (ward, shards) -> rec("", ward, 1, 1, 0.0, shards.map { it to 1 }, station = "volcanic forge") }
        rec("", content.boss.early.EarlyBosses.STAFF_UNCHARGED, 1, 1, 0.0, listOf(content.boss.early.EarlyBosses.BRYOPHYTAS_ESSENCE to 1, Items.BATTLESTAFF_1391 to 1))
        content.interfaces.BoltEnchantingInterface.Bolts.values().forEach { b ->
            for ((bolt, enchanted) in listOf(b.bolt to b.enchanted, b.dragon to b.dragonEnchanted))
                rec("Magic", enchanted, 10, b.level, b.exp, listOf(bolt to 10) + b.runes.map { it.id to it.amount })
        }
        content.item.tier90.Tier90.RECIPES.forEach { r -> rec("Smithing", r.id, 1, r.level, r.xp, listOf(content.item.tier90.Tier90.ENERGY to r.energy, content.item.tier90.Tier90.REINFORCING_PLATE to r.plates), listOf(hammer), "anvil") }
        // the Polypore Dungeon's flake armour sewn on its webs (PolyporeArmour.sew) and its staff grown on a stick (PolyporeItems.grow)
        content.area.polypore.PolyporeArmour.PIECES.forEach { p -> rec("Crafting", p.whole, 1, p.level, p.xp, listOf(p.web to 1, p.flake to p.flakes, thread to 1), listOf(needle)) }
        // the prayer urns (content.skill.prayer.PrayerUrns): shaped at a wheel, fired in an oven, the fired (nr) urn the one that trades
        content.skill.prayer.PrayerUrns.KINDS.forEach { k -> rec("Crafting", k.nr, 1, k.level, k.formXp + k.fireXp, listOf(Items.SOFT_CLAY_1761 to content.skill.prayer.PrayerUrns.CLAY_PER_URN), station = "potter's wheel, then pottery oven") }
        content.area.polypore.PolyporeItems.let { s -> val p = content.area.polypore.Polypore
            rec("Farming", p.STAFF, 1, s.STAFF_LEVEL, s.STAFF_XP, listOf(p.STICK to 1, p.SPORE to s.STAFF_CHARGES, p.FIRE_RUNE to s.STAFF_CHARGES * s.RUNES_A_CHARGE)) }
        // the godsword blade from its three shards (GodswordDialogue, 100 xp a join) and the ancient godsword on it (NexItems);
        // coconut milk (CoconutListener: a hammer cracks the coconut, a vial takes its milk)
        rec("Smithing", content.boss.nex.NexItems.GODSWORD_BLADE, 1, 80, 200.0, listOf(Items.GODSWORD_SHARD_1_11710 to 1, Items.GODSWORD_SHARD_2_11712 to 1, Items.GODSWORD_SHARD_3_11714 to 1), listOf(hammer), "anvil")
        rec("", content.boss.nex.NexIds.ANCIENT_GODSWORD, 1, 1, 0.0, listOf(content.boss.nex.NexIds.ANCIENT_HILT to 1, content.boss.nex.NexItems.GODSWORD_BLADE to 1))
        rec("", Items.COCONUT_5976, 1, 1, 0.0, listOf(Items.COCONUT_5974 to 1), listOf(hammer))
        rec("", Items.COCONUT_MILK_5935, 1, 1, 0.0, listOf(Items.COCONUT_5976 to 1, Items.VIAL_229 to 1))
        // numbers that live in listener code: GlassMakePulse, HardCraftPulse, CakeListener, PieShellListener,
        // ChocolateCakeListener, PotatoListener (butter), CurryListener, OomlieWrapListener, DoughMakingListener
        rec("Crafting", Items.MOLTEN_GLASS_1775, 1, 1, 20.0, listOf(Items.SODA_ASH_1781 to 1, Items.BUCKET_OF_SAND_1783 to 1), station = "furnace")
        rec("Crafting", Items.HARDLEATHER_BODY_1131, 1, 28, 35.0, listOf(LeatherCrafting.HARD_LEATHER to 1), listOf(needle, thread))
        rec("Cooking", Items.UNCOOKED_CAKE_1889, 1, 40, 0.0, listOf(Items.EGG_1944 to 1, Items.BUCKET_OF_MILK_1927 to 1, Items.POT_OF_FLOUR_1933 to 1, Items.CAKE_TIN_1887 to 1))
        rec("Cooking", Items.PIE_SHELL_2315, 1, 1, 0.0, listOf(Items.PIE_DISH_2313 to 1, Items.PASTRY_DOUGH_1953 to 1))
        for (chocolate in listOf(Items.CHOCOLATE_BAR_1973, Items.CHOCOLATE_DUST_1975)) rec("Cooking", Items.CHOCOLATE_CAKE_1897, 1, 50, 30.0, listOf(Items.CAKE_1891 to 1, chocolate to 1))
        rec("Cooking", Items.POTATO_WITH_BUTTER_6703, 1, 39, 40.5, listOf(Items.BAKED_POTATO_6701 to 1, Items.PAT_OF_BUTTER_6697 to 1))
        rec("Cooking", Items.UNCOOKED_CURRY_2009, 1, 60, 0.0, listOf(Items.UNCOOKED_STEW_2001 to 1, Items.SPICE_2007 to 1))
        rec("Cooking", Items.UNCOOKED_CURRY_2009, 1, 60, 0.0, listOf(Items.UNCOOKED_STEW_2001 to 1, Items.CURRY_LEAF_5970 to 3))
        rec("Cooking", Items.WRAPPED_OOMLIE_2341, 1, 50, 0.0, listOf(Items.RAW_OOMLIE_2337 to 1, Items.PALM_LEAF_2339 to 1))
        for ((dough, level) in listOf(Items.BREAD_DOUGH_2307 to 1, Items.PASTRY_DOUGH_1953 to 1, Items.PIZZA_BASE_2283 to 35, Items.PITTA_DOUGH_1863 to 58))
            rec("Cooking", dough, 1, level, 0.0, listOf(Items.POT_OF_FLOUR_1933 to 1, Items.BUCKET_OF_WATER_1929 to 1))
        return list
    }

    private fun npcs(): JSONArray {
        val list = JSONArray()
        for ((id, d) in NPCDefinition.getDefinitions().toSortedMap()) {
            val children = d.childNPCIds?.filter { it >= 0 } ?: listOf()
            if ((d.name == null || d.name == "null") && children.isEmpty()) continue
            list.add(JSONObject().apply {
                this["id"] = id
                this["name"] = d.name
                this["level"] = d.combatLevel
                this["options"] = strings(d.options)
                this["handled"] = handled(d.handlers)
                if (children.isNotEmpty()) this["children"] = JSONArray().apply { addAll(children) }
            })
        }
        return list
    }

    private fun scenery(): JSONArray {
        val list = JSONArray()
        for ((id, d) in SceneryDefinition.getDefinitions().toSortedMap()) {
            val children = d.childrenIds?.filter { it >= 0 } ?: listOf()
            if ((d.name == null || d.name == "null") && children.isEmpty()) continue
            list.add(JSONObject().apply {
                this["id"] = id
                this["name"] = d.name
                this["options"] = strings(d.options)
                this["handled"] = handled(d.handlers)
                if (children.isNotEmpty()) this["children"] = JSONArray().apply { addAll(children.distinct()) }
            })
        }
        return list
    }

    /** Object id -> flat [x, y, z, ...] for every square in the cache (tests.MapSquares); what a square decoded
     * before an error is kept. Only ids with a name, or with a named variant, are kept. */
    private fun placements(): JSONObject {
        val defs = SceneryDefinition.getDefinitions()
        val keep = HashSet<Int>()
        for ((id, d) in defs) if ((d.name != null && d.name != "null") || (d.childrenIds?.any { it >= 0 && defs[it]?.name?.let { n -> n != "null" } == true } == true)) keep.add(id)
        val at = HashMap<Int, ArrayList<Int>>()
        for (square in tests.MapSquares.all) {
            val o = square.objects
            for (i in o.indices step 4) if (o[i] in keep) at.getOrPut(o[i]) { ArrayList() }.apply { add(o[i + 1]); add(o[i + 2]); add(o[i + 3]) }
        }
        val out = JSONObject()
        for ((id, pts) in at) out[id.toString()] = JSONArray().apply { addAll(pts) }
        return out
    }

    @Suppress("UNCHECKED_CAST")
    private fun field(name: String): Map<String, Any?> {
        val f = InteractionListeners::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(InteractionListeners) as Map<String, Any?>
    }

    private fun owner(handler: Any?): String = handler?.javaClass?.name?.substringBefore('$') ?: ""

    /** The content's own handler tables: `options` "id:type:option" (type is IntType's ordinal: item, scenery, npc,
     * ground item, player) and "type:option" for any id; `useWith` "used:with:type"; `useAny` "with:type";
     * `legacyUseWith` the old plugins' item -> target pairs; `genericOptions` the legacy per-option handlers. Each
     * value is the class that handles it. */
    private fun listeners(): JSONObject {
        val out = JSONObject()
        out["options"] = JSONObject().apply { for ((k, v) in field("listeners")) this[k] = owner(v) }
        out["interactions"] = JSONObject().apply { for ((k, v) in field("interactions")) this[k] = owner((v as? Any)?.let { m -> m.javaClass.getDeclaredField("handler").apply { isAccessible = true }.get(m) }) }
        out["useWith"] = JSONObject().apply { for ((k, v) in field("useWithListeners")) this[k] = owner(v) }
        out["useWithMeta"] = JSONObject().apply { for ((k, v) in field("useWithInteractions")) this[k] = owner(v?.let { m -> m.javaClass.getDeclaredField("handler").apply { isAccessible = true }.get(m) }) }
        out["useAny"] = JSONObject().apply { for ((k, v) in field("useAnyWithListeners")) this[k] = owner(v) }
        val legacy = JSONArray()
        val hf = UseWithHandler::class.java.getDeclaredField("HANDLERS").apply { isAccessible = true }
        val af = UseWithHandler::class.java.getDeclaredField("allowedNodes").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        for ((key, handlers) in hf.get(null) as Map<Int, List<UseWithHandler>>) for (h in handlers) {
            val used = (af.get(h) as IntArray?) ?: continue
            legacy.add(JSONObject().apply { this["target"] = key and 0xFFFF; this["type"] = key shr 16; this["used"] = JSONArray().apply { addAll(used.toList()) }; this["by"] = owner(h) })
        }
        out["legacyUseWith"] = legacy
        out["genericOptions"] = JSONObject().apply {
            this["npc"] = JSONArray().apply { addAll(NPCDefinition.getOptionHandlers().keys.sorted()) }
            this["scenery"] = JSONArray().apply { @Suppress("UNCHECKED_CAST") addAll((SceneryDefinition::class.java.getDeclaredField("OPTION_HANDLERS").apply { isAccessible = true }.get(null) as Map<String, Any?>).keys.sorted()) }
            this["item"] = JSONArray().apply { addAll(ItemDefinition.getOptionHandlers().keys.sorted()) }
        }
        return out
    }

    private fun requirement(r: Requirement): JSONObject = JSONObject().apply {
        when (r) {
            is SkillReq -> { this["skill"] = Skills.SKILL_NAME[r.skillId]; this["level"] = r.level; if (r.soft) this["boostable"] = true }
            is QuestReq -> { this["quest"] = r.questReq.quest.questName; if (r.stageRequired != 100) this["stage"] = r.stageRequired }
            is QPReq -> this["questPoints"] = r.amount
            else -> this["other"] = r.javaClass.simpleName
        }
    }

    /** Every quest in the enum, whether content implements it, its requirements, and the journal text at each stage
     * where it changes (drawn for a mock player at stages 0..100, as the quest tab would). */
    private fun quests(): JSONArray {
        val reqs = QuestRequirements.values().groupBy { it.quest }
        val list = JSONArray()
        val player = TestUtils.getMockPlayer("knowledge")
        val session = player.details.session as MockSession
        for (q in Quests.values()) {
            val quest = QuestRepository.getQuests()[q]
            list.add(JSONObject().apply {
                this["name"] = q.questName
                this["enum"] = q.name
                this["implemented"] = quest != null
                this["requirements"] = JSONArray().apply { reqs[q]?.firstOrNull()?.requirements?.forEach { add(requirement(it)) } }
                if (quest == null) return@apply
                this["class"] = quest.javaClass.name
                this["questPoints"] = quest.questPoints
                val stages = JSONArray()
                var last: String? = null
                for (stage in 0..100) {
                    val text = try {
                        player.questRepository.setStageNonmonotonic(quest, stage)
                        PacketWriteQueue.flush()
                        session.receivedPackets.clear()
                        quest.drawJournal(player, stage)
                        PacketWriteQueue.flush()
                        journal(session)
                    } catch (e: Throwable) { null } ?: continue
                    if (text != last && text.isNotBlank()) stages.add(JSONObject().apply { this["stage"] = stage; this["text"] = text })
                    last = text
                }
                this["stages"] = stages
            })
        }
        return list
    }

    /** The journal lines (interface 275) a draw sent, in line order, tags stripped. */
    private fun journal(session: MockSession): String {
        val lines = sortedMapOf<Int, String>()
        for (p in session.getPacketsWithOpcode(171)) {
            val iface = ((p[1].toInt() and 0xFF) shl 8) or (p[0].toInt() and 0xFF)
            if (iface != 275) continue
            val line = ((p[3].toInt() and 0xFF) shl 8) or (p[2].toInt() and 0xFF)
            var end = 4
            while (end < p.size && p[end].toInt() != 0) end++
            val s = String(p, 4, end - 4, Charsets.ISO_8859_1).replace(Regex("<br>"), " ").replace(Regex("<[^>]*>"), "").trim()
            if (line > 2 && s.isNotEmpty()) lines[line] = s
        }
        return lines.values.joinToString("\n")
    }

    /** The world map's labels (cache index 23): per map in `details`, its `<group>_labels` files, each a name, flags,
     * x and y. */
    private fun labels(): JSONArray {
        val idx = Cache.getIndexes()[23]
        val list = JSONArray()
        val details = idx.getArchiveId("details")
        val groups = LinkedHashMap<String, String>()
        if (details >= 0) for (f in idx.getFileIds(details)) {
            val b = ByteBuffer.wrap(idx.getFileData(details, f) ?: continue)
            groups[str(b)] = str(b)
        }
        for ((group, mapName) in groups) {
            val g = idx.getArchiveId("${group}_labels")
            if (g < 0) continue
            for (f in idx.getFileIds(g)) {
                val b = ByteBuffer.wrap(idx.getFileData(g, f) ?: continue)
                val name = str(b)
                val flags = b.get().toInt()
                val x = b.short.toInt() and 0xFFFF
                val y = b.short.toInt() and 0xFFFF
                list.add(JSONObject().apply { this["map"] = mapName; this["name"] = name; this["flags"] = flags; this["x"] = x; this["y"] = y })
            }
        }
        return list
    }

    private fun str(b: ByteBuffer): String {
        val sb = StringBuilder()
        while (b.hasRemaining()) {
            val c = b.get().toInt() and 0xFF
            if (c == 0) break
            sb.append(c.toChar())
        }
        return sb.toString()
    }
}
