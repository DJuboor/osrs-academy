package content.skill.skillcapes

import core.api.sendMessage
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import content.item.ItemOps
import content.skill.slayer.SuperiorItems
import org.rs09.consts.Items

/**
 * OSRS's Max cape and hood (objs 14663 and 14664, new in server/tools/cache Edits.kt with OSRS's models): 99 in every
 * skill to wear, 2,277,000 coins with the hood from the Wise Old Man in Draynor, who sells the Quest point cape. The
 * cape has every skillcape's functions as SkillcapeFunctions has them, without Boost (OSRS's has none), and their
 * passive effects (SkillcapeFunctions.wears). Worn and in the backpack alike its options ([options]) are sub-menus the
 * academy client fans out: Teleport, every teleport under its category's header ([TELEPORTS]), then Spellbook, Ring of
 * Life, Scrolls and Recolour, which swaps the cape and hood for another of [COLOURS]. A fire cape used on the cape,
 * with the hood in the backpack, makes OSRS's Fire max cape and hood (14690 and 14691, OSRS's models) in the cape's
 * colour ([FIRE_COLOURS]): every Max cape function, Recolour among the fire ones (the lava kept), and Remove fire cape,
 * which gives the fire cape back and leaves the Max cape and hood in that colour ([extinguish]). Every cape and hood has best-in-slot bonuses ([CAPE_BONUS], [HOOD_BONUS]); the cape counts
 * as a fire cape (FightPits' double tokkul), Ava's accumulator (SkillcapeFunctions.wears, the Ranging cape's) and an
 * imbued god cape (its magic bonuses), the hood as a slayer helmet once one is fitted in it ([MaxHood]). OSRS's Farming
 * Guild, Hunter Guild, black chinchompas, Hosidius, Aldarin and Prifddinas portals and stamina boost aren't in 530.
 *
 * Where the preset's power is off (platform.scaling.Power) the cape has 2009's trimmed skillcape's bonuses and the hood
 * none, as a skillcape's hood, and the cape does nothing but be recoloured and give back what was fused into it.
 */
object MaxCape {
    const val CAPE = 14663
    const val HOOD = 14664
    const val FIRE_CAPE = 14690
    const val FIRE_HOOD = 14691
    const val PRICE = 2_277_000

    /** The cape in each colour (Edits.kt MAX_COLOURS); its hood is the next obj. Red is OSRS's own. */
    val COLOURS: Map<String, Int> = linkedMapOf("Red" to CAPE, "Blue" to 14692, "Green" to 14694, "Black" to 14696, "Rainbow" to 14698)
    /** The Fire max cape in each colour (Edits.kt fireMaxCapeObjs): OSRS's lava kept, the rest recoloured as [COLOURS]; Red is OSRS's own. */
    val FIRE_COLOURS: Map<String, Int> = linkedMapOf("Red" to FIRE_CAPE, "Blue" to 14717, "Green" to 14719, "Black" to 14721, "Rainbow" to 14723)
    val CAPES: IntArray = (COLOURS.values + FIRE_COLOURS.values).toIntArray()
    val HOODS: IntArray = CAPES.map { it + 1 }.toIntArray()

    @JvmStatic
    fun isCape(id: Int): Boolean = id in CAPES

    /**
     * Every cape's bonuses, best in slot: each at least the best 530 cape's (the fire cape's attack, defence and
     * strength, the Saradomin cape's magic attack, Ava's accumulator's ranged attack, the trimmed skillcapes' prayer)
     * and OSRS's imbued god cape's (+15 magic attack and defence, +2% magic damage). Order as ItemConfigParser.BONUS:
     * stab, slash, crush, magic, ranged attack; stab, slash, crush, magic, ranged defence; summoning defence,
     * strength, prayer, magic damage, ranged strength.
     */
    val CAPE_BONUS = intArrayOf(4, 4, 4, 15, 4, 12, 12, 12, 15, 12, 12, 8, 4, 2, 0) // the infernal cape's melee and defences, so the Inferno's cape never beats it
    /** Every hood's bonuses: each the best helmet's (Statius's full helm, Morrigan's coif, the class 5 hat, the Torva full helm's strength and others). */
    val HOOD_BONUS = intArrayOf(5, 5, 6, 8, 13, 65, 70, 63, 50, 71, 50, 8, 5, 0, 1)

    /** 99 in every skill, as OSRS asks. */
    fun qualifies(player: Player): Boolean = (0 until Skills.NUM_SKILLS).all { player.skills.getStaticLevel(it) >= 99 } // Dungeoneering among them

    private fun skillcape(skill: Int, name: String): (Player) -> Unit = SkillcapeFunctions.options(skill).first { ItemOps.name(it.first) == ItemOps.name(name) }.second // a cape's one teleport isn't in a sub-menu

    /**
     * The Teleport sub-menu, each "category>place": the academy client lists the place under a header for its category
     * (rt4.AcademySubmenu), which takes no option of the 32 ItemOps has. The house portals sit with Home.
     */
    val TELEPORTS: List<Pair<String, (Player) -> Unit>> = listOf("Home & POH>Home" to skillcape(Skills.CONSTRUCTION, "Teleport>Home")) +
        SkillcapeFunctions.PORTAL_NAMES.mapIndexed { i, name ->
            "Home & POH>$name" to { p: Player -> SkillcapeFunctions.teleport(p, SkillcapeFunctions.PORTALS[i].exitLocation); Unit }
        } + listOf(
            "Guilds>Warriors' Guild" to skillcape(Skills.STRENGTH, "Teleport>Warriors' Guild"),
            "Guilds>Fishing Guild" to skillcape(Skills.FISHING, "Teleport>Fishing Guild"),
            "Guilds>Crafting Guild" to skillcape(Skills.CRAFTING, "Teleport>Crafting Guild"),
            "Guilds>Mining Guild" to skillcape(Skills.MINING, "Teleport>Mining Guild"),
            "Skilling areas>Otto's Grotto" to skillcape(Skills.FISHING, "Teleport>Otto's Grotto"),
            "Skilling areas>Catherby patches" to skillcape(Skills.FARMING, "Teleport>Catherby patches"),
            "Skilling areas>Carnivorous chinchompas" to skillcape(Skills.HUNTER, "Teleport>Carnivorous chinchompas"),
            "Misc>Wizards' Tower" to skillcape(Skills.MAGIC, "Teleport>Wizards' Tower"),
        )
    /** The features, each its own option or sub-menu: Spellbook's swaps straight to the book and says the swaps left. */
    val FEATURES: List<Pair<String, (Player) -> Unit>> = listOf(
        "Spellbook>Standard" to { p -> SkillcapeFunctions.spellbookTo(p, SpellBook.MODERN) },
        "Spellbook>Ancient" to { p -> SkillcapeFunctions.spellbookTo(p, SpellBook.ANCIENT) },
        "Spellbook>Lunar" to { p -> SkillcapeFunctions.spellbookTo(p, SpellBook.LUNAR) },
        "Ring of Life" to skillcape(Skills.DEFENCE, "Ring of Life"),
        "Scrolls>Fill" to ScrollStore::fill,
        "Scrolls>Check" to ScrollStore::check,
        // an imbued heart used on the cape (content.skill.slayer.SuperiorItems.setHeart): the heart's boost, and the heart back
        "Invigorate" to { p -> SuperiorItems.capeInvigorate(p) },
        "Remove heart" to { p -> SuperiorItems.removeHeart(p) },
    )

    fun isFire(id: Int): Boolean = id in FIRE_COLOURS.values

    /** Cape [id]'s colour: its key in [COLOURS] or [FIRE_COLOURS]. */
    private fun colourOf(id: Int): String = (COLOURS.entries + FIRE_COLOURS.entries).first { it.value == id }.key

    /** Cape [id]'s options as the cache lists them (Edits.kt maxCape), worn and in the backpack: a Fire max cape's Remove fire cape, and Recolour offers the other colours. */
    fun options(id: Int): List<String> =
        TELEPORTS.map { "Teleport>${it.first}" } + FEATURES.map { it.first } + (if (isFire(id)) listOf("Remove fire cape") else emptyList()) +
            (COLOURS.keys - colourOf(id)).map { "Recolour>$it" }

    /**
     * Swaps [cape], where it is, for [to], and the hood of [from]'s colours (worn, the first in the backpack and the first in each bank) for
     * [to]'s hood, keeping any slayer helmet in it. With no such hood anywhere, a Max hood of the other kind is swapped instead, so a
     * hood left fire or plain apart from its cape follows the cape again.
     */
    private fun swap(player: Player, cape: Item, from: Collection<Int>, to: Int) {
        (if (ItemOps.isWorn(player, cape)) player.equipment else player.inventory).replace(Item(to), cape.slot)
        if (!swapHood(player, from.map { it + 1 }, to + 1)) swapHood(player, HOODS.filter { it != to + 1 }, to + 1)
    }

    private fun swapHood(player: Player, hoods: Collection<Int>, to: Int): Boolean {
        var found = false
        player.equipment[EquipmentContainer.SLOT_HAT]?.takeIf { it.id in hoods }?.let { player.equipment.replace(Item(to, 1, it.charge), EquipmentContainer.SLOT_HAT); found = true }
        for (container in listOf(player.inventory, player.bankPrimary, player.bankSecondary)) {
            container.toArray().firstOrNull { it != null && it.amount > 0 && it.id in hoods }?.let { container.replace(Item(to, it.amount, it.charge), it.slot); found = true }
        }
        return found
    }

    /** Swaps the cape, where it is, for [colour]'s, fire or not as it is, and the hood with it, worn, in the backpack or banked. */
    fun recolour(player: Player, cape: Item, colour: String) {
        val family = if (isFire(cape.id)) FIRE_COLOURS else COLOURS
        val to = family.getValue(colour)
        if (cape.id == to) return
        swap(player, cape, family.values, to)
        sendMessage(player, "Your cape is now ${colour.lowercase()}.")
    }

    /** A fire cape on the Max cape, the hood in the backpack too: OSRS's Fire max cape and hood, in the cape's colour. */
    fun ignite(player: Player, fireCape: Item, cape: Item) {
        val hood = player.inventory.toArray().firstOrNull { it != null && it.id in HOODS } // a Fire max hood whose cape lost its fire is taken too
        if (hood == null) {
            sendMessage(player, "You need your Max hood with you as well.")
            return
        }
        val to = FIRE_COLOURS.getValue(colourOf(cape.id))
        if (player.inventory.remove(fireCape, cape, hood)) {
            player.inventory.add(Item(to), Item(to + 1, 1, hood.charge))
            sendMessage(player, "You fuse the fire cape into your Max cape and hood.")
        }
    }

    /** Remove fire cape: the fire cape back, the cape (where it is) and its hood (worn, carried or banked) the Max cape and hood in their colour. */
    fun extinguish(player: Player, cape: Item) {
        if (player.inventory.freeSlots() < 1) return sendMessage(player, "You need a free inventory space to take the fire cape out.")
        swap(player, cape, FIRE_COLOURS.values, COLOURS.getValue(colourOf(cape.id)))
        player.inventory.add(Item(Items.FIRE_CAPE_6570))
        sendMessage(player, "You take the fire cape out of your Max cape and hood.")
    }

    /** A cape's bonuses here: [CAPE_BONUS], or 2009's trimmed skillcape's (+9 every defence, +4 Prayer) where the preset's power is off. */
    fun capeBonus(): IntArray = if (platform.scaling.Power.on) CAPE_BONUS.copyOf()
        else ItemDefinition.forId(Items.ATTACK_CAPET_9748).getConfiguration<IntArray?>(ItemConfigParser.BONUS, null)?.copyOf() ?: IntArray(15)

    /** A hood's bonuses here: [HOOD_BONUS], or none, as a skillcape's hood, where the preset's power is off. */
    fun hoodBonus(): IntArray = if (platform.scaling.Power.on) HOOD_BONUS.copyOf() else IntArray(15)

    /**
     * The items' data (the cape and head slots, every 99, untradeable, the best-in-slot bonuses in every colour and fire)
     * is item_configs.json's. Where the preset's power is off, the 2009 bonuses ([capeBonus], [hoodBonus]) and the inert examine.
     */
    fun configure() {
        if (platform.scaling.Power.on) return
        for (id in CAPES) ItemDefinition.forId(id).handlers.apply {
            this[ItemConfigParser.BONUS] = capeBonus()
            this[ItemConfigParser.EXAMINE] = platform.scaling.Power.examine("A cape worn by those who've overachieved.")
        }
        for (id in HOODS) ItemDefinition.forId(id).handlers[ItemConfigParser.BONUS] = hoodBonus()
    }

    /** The Wise Old Man's sale: the cape and hood for [PRICE], to a player with every 99. */
    class Purchase : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            when (stage) {
                0 -> player("I've reached the top in every skill. Could I have a", "Max cape?").also { stage++ }
                1 -> npc(FacialExpression.HAPPY, "You have indeed. The cape and its hood are yours for", "2,277,000 coins.").also { stage++ }
                2 -> options("Okay, here you go.", "No, thanks.").also { stage++ }
                3 -> if (buttonID == 1) sell() else end()
                4 -> end()
            }
        }

        private fun sell() {
            val p = player!!
            stage = 4
            when {
                !qualifies(p) -> npc("Come back when you have 99 in every skill.")
                p.inventory.freeSlots() < 2 -> player("I don't seem to have enough inventory space.")
                !p.inventory.contains(Items.COINS_995, PRICE) -> player("I don't seem to have enough coins with", "me at this time.")
                p.inventory.remove(Item(Items.COINS_995, PRICE)) && p.inventory.add(Item(CAPE), Item(HOOD)) -> npc("Wear it well.")
                else -> end()
            }
        }
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            configure()
            // behind the preset's power, but for Remove heart, which only gives the heart back
            for ((name, run) in TELEPORTS + FEATURES) on(CAPES, IntType.ITEM, ItemOps.name(name)) { player, _ ->
                if (name == "Remove heart" || !platform.scaling.Power.off(player, "Your Max cape")) run(player)
                true
            }
            for (colour in COLOURS.keys) on(CAPES, IntType.ITEM, colour) { player, node -> recolour(player, node.asItem(), colour); true }
            on(FIRE_COLOURS.values.toIntArray(), IntType.ITEM, "remove fire cape") { player, node -> extinguish(player, node.asItem()); true }
            onUseWith(IntType.ITEM, Items.FIRE_CAPE_6570, *COLOURS.values.toIntArray()) { player, used, with ->
                if (used.id == Items.FIRE_CAPE_6570) ignite(player, used.asItem(), with.asItem()) else ignite(player, with.asItem(), used.asItem())
                true
            }
            onUseWith(IntType.ITEM, ScrollStore.SCROLLS.toIntArray(), *CAPES) { player, used, _ ->
                ScrollStore.store(player, used.id, used.asItem().amount)
                true
            }
        }
    }
}
