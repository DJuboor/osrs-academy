package content.skill.skillcapes

import content.data.EnchantedJewellery
import content.data.Quests
import content.skill.construction.HouseLocation
import core.ServerStore
import core.ServerStore.Companion.getInt
import core.api.hasRequirement
import core.api.addItemOrDrop
import core.api.sendMessage
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueFile
import core.game.event.SpellbookChangeEvent
import core.game.global.Skillcape
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager.SpellBook
import core.game.node.entity.player.link.SpellBookManager.SpellbookChangeSource
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.item.ItemOps
import core.api.hasAnItem
import core.tools.RandomFunction
import content.item.JewelleryOptions
import content.item.PvpRules
import content.skill.slayer.SlayerItems
import org.rs09.consts.Items

/**
 * The OSRS skillcapes' extra functions, where the place or feature exists in 530, and the academy's own extras (the
 * owner's list). Each cape's [options] are a menu like the Max cape's, the same worn and in the backpack (the
 * cache's params, server/tools/cache Edits.kt; Boost leads worn, [wornMenu]; the academy client leaves out 530's Operate):
 * teleports in a Teleport sub-menu, each feature its own option. Passive effects are hooks in the engine that ask
 * [wears], [chance] or [extra], so the Max cape has them all. Independent of the upstream `skillcape_perks` switch,
 * whose 2009scape inventions stay behind it. Where the preset's power is off (platform.scaling.Power) the Defence cape's
 * ring of life and the Magic cape's spellbook swap do nothing, and a Max cape is no skillcape ([isMax]).
 */
object SkillcapeFunctions {
    const val MAGIC_SWAPS_PER_DAY = 5
    private const val DEFENCE_EFFECT_OFF = "/save:academy:defence-cape-effect-off"
    private const val MAGIC_STORE = "daily-academy-magic-cape"
    private const val PRAYER_DAY = "/save:academy:prayer-cape-restored"
    private const val SUMMONING_DAY = "/save:academy:summoning-cape-renewed"
    private const val DEFENCE_SEARCH_DAY = "/save:academy:defence-cape-searched"
    private const val RANGE_GRAPPLE_DAY = "/save:academy:range-cape-grappled"

    /** The skill (Skills index) a skillcape or trimmed skillcape is for, or -1. */
    @JvmStatic
    fun skillOf(capeId: Int): Int = Skillcape.SKILLCAPES.indexOfFirst { capeId == it || capeId == it + 1 }

    @JvmStatic
    fun wears(player: Player, skill: Int): Boolean {
        val cape = player.equipment[EquipmentContainer.SLOT_CAPE] ?: return false
        return skillOf(cape.id) == skill || isMax(cape.id) // the Max capes have every cape's effects
    }

    /**
     * The owner's call: a cape's Effect option swaps this world's extra for its 2009scape perk
     * ([SkillcapePerks]) and back, the choice kept in the save. Only capes whose perk is no copy of an OSRS function (the
     * Magic cape's swaps, the Runecraft cape's way into the Abyss) and no value from nothing (the Farming cape's daily
     * seeds: rule E1); a Max cape keeps this world's set whatever was chosen on a cape.
     */
    val SWAPPABLE: Map<Int, SkillcapePerks> = mapOf(
        Skills.ATTACK to SkillcapePerks.PRECISION_STRIKES, Skills.STRENGTH to SkillcapePerks.FINE_ATTUNEMENT,
        Skills.DEFENCE to SkillcapePerks.GRAND_BULLWARK, Skills.RANGE to SkillcapePerks.ACCURATE_MARKSMAN,
        Skills.PRAYER to SkillcapePerks.DIVINE_FAVOR, Skills.HITPOINTS to SkillcapePerks.DAMAGE_SPONG,
        Skills.AGILITY to SkillcapePerks.MARATHON_RUNNER, Skills.HERBLORE to SkillcapePerks.BREWMASTER,
        Skills.SLAYER to SkillcapePerks.TRICKS_OF_THE_TRADE, Skills.MINING to SkillcapePerks.PRECISION_MINER,
        Skills.SMITHING to SkillcapePerks.BAREFISTED_SMITHING, Skills.FISHING to SkillcapePerks.GREAT_AIM,
        Skills.FIREMAKING to SkillcapePerks.CONSTANT_GLOW, Skills.WOODCUTTING to SkillcapePerks.NEST_HUNTER,
        Skills.SUMMONING to SkillcapePerks.PET_MASTERY,
    )
    private const val PERK = "/save:academy:cape-perk:"

    /** The player chose [skill]'s 2009scape perk over its extra. */
    @JvmStatic
    fun perkChosen(player: Player, skill: Int): Boolean = skill in SWAPPABLE && player.getAttribute(PERK + skill, false)

    /** [skill]'s extra (this world's own) is on: its cape or a Max cape worn, and not swapped for its perk on that cape. */
    @JvmStatic
    fun extraOn(player: Player, skill: Int): Boolean {
        val cape = player.equipment[EquipmentContainer.SLOT_CAPE] ?: return false
        return wears(player, skill) && !(skillOf(cape.id) == skill && perkChosen(player, skill))
    }

    /** Effect: the cape's extra swapped for its 2009scape perk, or back; worn, the change takes at once. */
    private fun effect(player: Player, skill: Int) {
        val perk = SWAPPABLE[skill] ?: return
        val now = !perkChosen(player, skill)
        player.setAttribute(PERK + skill, now)
        sendMessage(player, if (now) "Your cape now has its 2009scape effect: ${PERK_TEXT[perk]}" else "Your cape has this world's extra effect again.")
        SkillcapeEquipmentPlugin.updateCapePerks(player, player.equipment, EquipmentContainer.SLOT_CAPE)
    }

    /** Each perk in a line, as the wiki's Skillcape page has them. */
    val PERK_TEXT: Map<SkillcapePerks, String> = mapOf(
        SkillcapePerks.PRECISION_STRIKES to "your melee attacks are more accurate.",
        SkillcapePerks.FINE_ATTUNEMENT to "your weapon's strength bonus is a fifth higher.",
        SkillcapePerks.GRAND_BULLWARK to "with a shield, your defence bonuses are a fifth higher.",
        SkillcapePerks.ACCURATE_MARKSMAN to "your ranged accuracy is a tenth higher.",
        SkillcapePerks.DIVINE_FAVOR to "one prayer drain in ten costs nothing.",
        SkillcapePerks.DAMAGE_SPONG to "your hitpoints are 11 higher.",
        SkillcapePerks.MARATHON_RUNNER to "running drains your energy a quarter more slowly.",
        SkillcapePerks.BREWMASTER to "some of the potions you mix come out with four doses.",
        SkillcapePerks.TRICKS_OF_THE_TRADE to "a slayer helmet stored in it protects you as one worn.",
        SkillcapePerks.PRECISION_MINER to "you mine ore more often.",
        SkillcapePerks.BAREFISTED_SMITHING to "you smith without a hammer.",
        SkillcapePerks.GREAT_AIM to "you sometimes catch a second fish.",
        SkillcapePerks.CONSTANT_GLOW to "it lights dark places.",
        SkillcapePerks.NEST_HUNTER to "birds' nests go straight into your pack.",
        SkillcapePerks.PET_MASTERY to "your pets never grow hungry.",
    )

    /** A Max cape, where the preset's power is on: off, it has no cape's effects. */
    private fun isMax(id: Int) = MaxCape.isCape(id) && platform.scaling.Power.on

    /** OSRS's Boost: the cape's skill one above its level, only from exactly its level: a lowered stat is never restored. */
    fun boost(player: Player, skill: Int) {
        val skills = player.skills
        val current = when (skill) {
            Skills.HITPOINTS -> skills.lifepoints
            Skills.PRAYER -> skills.prayerPoints.toInt()
            else -> skills.getLevel(skill)
        }
        val target = skills.getStaticLevel(skill) + 1
        if (current == target - 1) skills.setLevel(skill, target)
    }

    /**
     * A cape's options, worn and in the backpack alike, as the Max cape's (the cache lists them from Edits.kt skillcape's
     * params; Operate is left out): the teleports in a "Teleport" sub-menu ("Teleport>place" runs as "place",
     * content.item.ItemOps), or a cape's one teleport its own option named for the place, the features each its own option, OSRS's first and the academy's after. Worn, Boost leads ([wornMenu]).
     */
    fun options(skill: Int): List<Pair<String, (Player) -> Unit>> = baseOptions(skill) +
        (if (skill in SWAPPABLE) listOf<Pair<String, (Player) -> Unit>>("Effect" to { p -> effect(p, skill) }) else emptyList())

    private fun baseOptions(skill: Int): List<Pair<String, (Player) -> Unit>> = when (skill) {
        Skills.ATTACK -> places("Cyclopes" to CYCLOPES)
        Skills.STRENGTH -> places("Warriors' Guild" to WARRIORS_GUILD)
        Skills.DEFENCE -> listOf("Ring of Life" to ::toggleDefenceEffect, "Search" to { p -> if (extraOption(p, Skills.DEFENCE)) handOut(p, DEFENCE_SEARCH_DAY, Items.ANTI_DRAGON_SHIELD_1540) })
        Skills.RANGE -> listOf("Grapple" to { p -> if (extraOption(p, Skills.RANGE)) handOut(p, RANGE_GRAPPLE_DAY, Items.MITH_GRAPPLE_9419, Items.MITH_CROSSBOW_9181) })
        Skills.PRAYER -> listOf("Restore" to { p -> if (extraOption(p, Skills.PRAYER)) restorePrayer(p) })
        Skills.MAGIC -> listOf<Pair<String, (Player) -> Unit>>("Spellbook" to ::spellbook, "Check" to ::checkSwaps) +
            places("Mage Training Arena" to MAGE_TRAINING_ARENA, "Wizards' Tower" to WIZARDS_TOWER)
        Skills.COOKING -> places("Cooking Guild" to COOKING_GUILD)
        Skills.FLETCHING -> places("Seers' Village" to SEERS_VILLAGE)
        Skills.FISHING -> places("Fishing Guild" to FISHING_GUILD, "Otto's Grotto" to OTTOS_GROTTO)
        Skills.CRAFTING -> places("Crafting Guild" to CRAFTING_GUILD)
        Skills.MINING -> places("Mining Guild" to MINING_GUILD)
        Skills.AGILITY -> places("Gnome Course" to GNOME_COURSE, "Brimhaven Arena" to BRIMHAVEN_ARENA)
        Skills.THIEVING -> places("Ardougne Market" to ARDOUGNE_MARKET, "Rogues' Den" to ROGUES_DEN)
        Skills.SLAYER -> listOf<Pair<String, (Player) -> Unit>>("Check" to { p -> if (extraOption(p, Skills.SLAYER)) SlayerItems.check(p) },
            "Get new task" to { p -> if (extraOption(p, Skills.SLAYER)) SlayerItems.newTask(p) }) +
            places(*JewelleryOptions.PLACES.getValue(EnchantedJewellery.RING_OF_SLAYING).zip(EnchantedJewellery.RING_OF_SLAYING.locations).toTypedArray())
        Skills.FARMING -> places("Catherby patches" to CATHERBY_PATCHES)
        Skills.RUNECRAFTING -> places("Mage of Zamorak" to MAGE_OF_ZAMORAK, "Wizards' Tower" to WIZARDS_TOWER)
        Skills.HUNTER -> places("Carnivorous chinchompas" to CARNIVOROUS_CHINCHOMPAS)
        Skills.CONSTRUCTION -> listOf<Pair<String, (Player) -> Unit>>("Teleport>Home" to ::teleToHouse) +
            places(*PORTAL_NAMES.zip(PORTALS.map { it.exitLocation }).toTypedArray())
        Skills.SUMMONING -> listOf("Scrolls>Fill" to ScrollStore::fill, "Scrolls>Check" to ScrollStore::check, "Renew" to { p -> if (extraOption(p, Skills.SUMMONING)) renew(p) })
        else -> emptyList()
    }

    /** The cape's teleports: a "Teleport" sub-menu for two or more, the place itself for one. */
    private fun places(vararg places: Pair<String, Location>): List<Pair<String, (Player) -> Unit>> =
        places.map { (name, to) -> (if (places.size == 1) name else "Teleport>$name") to { p: Player -> teleport(p, to); Unit } }

    /** The worn options the cache lists (params 451-458, then 9460-9475): Boost (OSRS's Agility cape has none), then [options]. */
    fun wornMenu(skill: Int): List<String> = (if (skill == Skills.AGILITY) emptyList() else listOf("Boost")) + options(skill).map { it.first }

    // Teleport spots: the skills necklace's and combat bracelet's where 530 has them (EnchantedJewellery).
    val WARRIORS_GUILD: Location = Location.create(2878, 3546, 0)
    val CRAFTING_GUILD: Location = Location.create(2935, 3280, 0)   // beside the guild's bank chest (object_overrides.json), as OSRS's
    val FISHING_GUILD: Location = Location.create(2611, 3392, 0)
    val OTTOS_GROTTO: Location = Location.create(2501, 3492, 0)       // outside Otto Godblessed's hut
    val CATHERBY_PATCHES: Location = Location.create(2805, 3462, 0)   // no Farming Guild in 530
    val CARNIVOROUS_CHINCHOMPAS: Location = Location.create(2557, 2914, 0) // Feldip hunter area
    val CYCLOPES: Location = Location.create(2844, 3540, 2)           // the guild's top floor, outside the cyclopes' door (CyclopesRoom)
    val MAGE_TRAINING_ARENA: Location = Location.create(3363, 3316, 0)
    val WIZARDS_TOWER: Location = Location.create(3109, 3159, 0)      // where the Wizards' Guild portal leaves you
    val GNOME_COURSE: Location = Location.create(2474, 3436, 0)       // the log balance
    val BRIMHAVEN_ARENA: Location = Location.create(2809, 3193, 0)    // the arena's hut
    val ARDOUGNE_MARKET: Location = Location.create(2662, 3304, 0)
    val ROGUES_DEN: Location = Location.create(2906, 3537, 0)         // the Toad and Chicken, by the den's trapdoor
    val SEERS_VILLAGE: Location = Location.create(2726, 3485, 0)
    val MINING_GUILD: Location = EnchantedJewellery.SKILLS_NECKLACE.locations[1]
    val COOKING_GUILD: Location = EnchantedJewellery.SKILLS_NECKLACE.locations[3]
    val MAGE_OF_ZAMORAK: Location = Location.create(3105, 3556, 0)    // beside the mage who teleports you into the Abyss

    fun teleport(player: Player, to: Location): Boolean = player.teleporter.send(to, TeleportType.NORMAL, 1)

    // The academy's passives: the engine's hooks ask these.
    /** True, for a player wearing [skill]'s cape, [percent]% of the time. */
    @JvmStatic
    fun chance(player: Player, skill: Int, percent: Int): Boolean = extraOn(player, skill) && RandomFunction.random(100) < percent

    /** The 0-99 roll [saved] makes; a test pins it. */
    var saveRoll: () -> Int = { RandomFunction.random(100) }

    /** True if [player] wears or carries [skill]'s cape or a Max cape. */
    fun carries(player: Player, skill: Int): Boolean = !(perkChosen(player, skill) && !wearsMax(player)) &&
        (wears(player, skill) || player.inventory.toArray().any { it != null && (skillOf(it.id) == skill || isMax(it.id)) })

    private fun wearsMax(player: Player) = player.equipment[EquipmentContainer.SLOT_CAPE]?.let { isMax(it.id) } == true

    /**
     * How many of [amount] secondaries a player wearing or carrying [skill]'s cape keeps, each 10% of the time: the
     * Herblore cape's potion secondaries (HerblorePulse, content.skill.herblore.Overload), the Fletching cape's feathers, tips and
     * bowstrings (the fletching scripts).
     */
    @JvmStatic
    fun saved(player: Player, skill: Int, amount: Int): Int = if (!carries(player, skill)) 0 else (0 until amount).count { saveRoll() < 10 }

    /** Gives back the [saved] share of [amount] [item] just used, saying so. */
    @JvmStatic
    fun keep(player: Player, skill: Int, item: Int, amount: Int) {
        val kept = saved(player, skill, amount)
        if (kept == 0) return
        addItemOrDrop(player, item, kept)
        val noun = Item(item).name.lowercase().let { if (kept == 1 || it.endsWith("s")) it else it + "s" }
        sendMessage(player, "Your cape saves you $kept $noun.")
    }

    /** The extra [fraction] of [amount] a player wearing [skill]'s cape gets, its fractional part a chance of one more; else 0.
     *  The chance is drawn in the player's rolls (platform.rl.Rolls: an academy seat's own generator, so a replay's eats heal
     *  alike whatever else the world drew; nothing changes for a player without them). */
    @JvmStatic
    fun extra(player: Player, skill: Int, amount: Int, fraction: Double): Int {
        if (!extraOn(player, skill)) return 0
        val bonus = amount * fraction
        val t = platform.rl.Rolls.enter(player)
        try { return bonus.toInt() + if (RandomFunction.RANDOM.nextDouble() < bonus % 1) 1 else 0 } finally { platform.rl.Rolls.exit(t) }
    }

    /** Strength: Warriors' Guild tokens earned, half again. */
    @JvmStatic
    fun tokens(player: Player, amount: Int): Int = amount + extra(player, Skills.STRENGTH, amount, 0.5)

    /** Attack: a cyclops's defender drop, 1 in [oneIn], twice as likely. */
    @JvmStatic
    fun defenderOneIn(player: Player, oneIn: Int): Int = if (extraOn(player, Skills.ATTACK)) maxOf(1, oneIn / 2) else oneIn

    /** Construction: 5% of builds give one of their planks back. */
    @JvmStatic
    fun savePlank(player: Player, materials: Array<Item>) {
        val plank = materials.firstOrNull { it.id in PLANKS } ?: return
        if (!chance(player, Skills.CONSTRUCTION, 5)) return
        player.inventory.add(Item(plank.id))
        sendMessage(player, "Your cape saves you a plank.")
    }

    private val PLANKS = intArrayOf(Items.PLANK_960, Items.OAK_PLANK_8778, Items.TEAK_PLANK_8780, Items.MAHOGANY_PLANK_8782)

    /** The items, unless the player has the first already anywhere, a bank included: one at a time, once a day ([key]). */
    /** False, saying so, when [skill]'s cape has its 2009scape perk instead of the extra an option is. */
    private fun extraOption(player: Player, skill: Int): Boolean {
        if (!perkChosen(player, skill) || wearsMax(player)) return true
        sendMessage(player, "Your cape has its 2009scape effect instead. Use Effect to have this one back.")
        return false
    }

    private fun handOut(player: Player, key: String, vararg items: Int) {
        if (hasAnItem(player, items.first(), true).container != null) {
            sendMessage(player, "You already have one.")
            return
        }
        if (player.inventory.freeSlots() < items.size) {
            sendMessage(player, "You don't have enough inventory space.")
            return
        }
        if (!daily(player, key)) {
            sendMessage(player, "Your cape has nothing more for you today.")
            return
        }
        for (id in items) player.inventory.add(Item(id))
    }

    /** True the first time today, which it records in [key]: the once-a-day effects. */
    private fun daily(player: Player, key: String): Boolean {
        val today = platform.clock.GameClock.localDate().toString()
        if (player.getAttribute(key, "") == today) return false
        player.setAttribute(key, today)
        return true
    }

    // Prayer: a full restore once a day.
    private fun restorePrayer(player: Player) {
        if (!daily(player, PRAYER_DAY)) {
            sendMessage(player, "Your cape has already restored your prayer today.")
            return
        }
        player.skills.rechargePrayerPoints()
        sendMessage(player, "Your cape restores your prayer.")
    }

    // Summoning: summoning points and the familiar's timer renewed, once a day.
    private fun renew(player: Player) {
        if (!daily(player, SUMMONING_DAY)) {
            sendMessage(player, "Your cape has already renewed you today.")
            return
        }
        val skills = player.skills
        if (skills.getLevel(Skills.SUMMONING) < skills.getStaticLevel(Skills.SUMMONING)) skills.setLevel(Skills.SUMMONING, skills.getStaticLevel(Skills.SUMMONING))
        if (player.familiarManager.hasFamiliar()) player.familiarManager.familiar.refreshTimer()
        sendMessage(player, "Your cape renews your summoning points${if (player.familiarManager.hasFamiliar()) " and your familiar" else ""}.")
    }

    // Defence: the ring of life's effect, on unless toggled off; the cape is kept. Not where players fight (content.item.PvpRules:
    // an escape that costs nothing); no cooldown elsewhere.
    fun defenceEffectOn(player: Player): Boolean = !player.getAttribute(DEFENCE_EFFECT_OFF, false)

    private fun toggleDefenceEffect(player: Player) {
        if (platform.scaling.Power.off(player, "Your cape's ring of life")) return
        if (defenceEffectOn(player)) player.setAttribute(DEFENCE_EFFECT_OFF, true) else player.removeAttribute(DEFENCE_EFFECT_OFF.removePrefix("/save:"))
        sendMessage(player, "The ring of life effect of your cape is now ${if (defenceEffectOn(player)) "enabled" else "disabled"}.")
    }

    /** ImpactHandler's ring of life check, for the Defence cape: teleports a player at 10% hitpoints or less home. */
    @JvmStatic
    fun defenceCapeSaves(player: Player): Boolean {
        if (!platform.scaling.Power.on || !wears(player, Skills.DEFENCE) || !defenceEffectOn(player) || PvpRules.inPvpZone(player)) return false
        if (player.skills.lifepoints > (player.skills.getStaticLevel(Skills.HITPOINTS) * 0.10).toInt()) return false
        // unlike the ring, the cape stays: one save per teleport, however many hits land before it
        if (player.getAttribute("academy:defence-cape-saving", 0) > core.game.world.GameWorld.ticks) return true
        player.setAttribute("academy:defence-cape-saving", core.game.world.GameWorld.ticks + 6)
        EnchantedJewellery.RING_OF_LIFE.attemptTeleport(player, Item(Items.RING_OF_LIFE_2570), 0, false, true)
        return true
    }

    // Magic: OSRS's spellbook swap, five a day; the swap lasts until changed again.
    fun swapsLeft(player: Player): Int = MAGIC_SWAPS_PER_DAY - ServerStore.getArchive(MAGIC_STORE).getInt(player.name, 0)

    private fun checkSwaps(player: Player) {
        val left = swapsLeft(player)
        sendMessage(player, "Your cape has $left spellbook swap${if (left == 1) "" else "s"} left today.")
    }

    /** Not in a PvP zone or any minigame (content.item.PvpRules): a second spellbook mid-fight is power, not convenience. */
    private fun swapRefused(player: Player): Boolean {
        if (platform.scaling.Power.off(player, "Your cape's spellbook swap")) return true
        if (!PvpRules.inPvpZoneOrMinigame(player)) return false
        sendMessage(player, "Your cape can't swap your spellbook here.")
        return true
    }

    private fun spellbook(player: Player) {
        if (swapRefused(player)) return
        if (swapsLeft(player) <= 0) {
            sendMessage(player, "Your cape has no spellbook swaps left today.")
            return
        }
        val books = listOf(SpellBook.MODERN, SpellBook.ANCIENT, SpellBook.LUNAR).filter { it.interfaceId != player.spellBookManager.spellBook }
        player.dialogueInterpreter.open(object : DialogueFile() {
            override fun handle(componentID: Int, buttonID: Int) {
                when (stage) {
                    0 -> options(*books.map { if (it == SpellBook.MODERN) "Standard" else it.name.lowercase().replaceFirstChar(Char::uppercase) }.toTypedArray()).also { stage++ }
                    1 -> { end(); books.getOrNull(buttonID - 1)?.let { swapTo(player, it) } }
                }
            }
        })
    }

    /** The Max cape's Spellbook > Standard, Ancient or Lunar: straight to [book], a swap used, the swaps left said. */
    fun spellbookTo(player: Player, book: SpellBook) {
        when {
            swapRefused(player) -> {}
            swapsLeft(player) <= 0 -> sendMessage(player, "Your cape has no spellbook swaps left today.")
            book.interfaceId == player.spellBookManager.spellBook -> sendMessage(player, "You're already using that spellbook.")
            else -> { swapTo(player, book); checkSwaps(player) }
        }
    }

    private fun swapTo(player: Player, book: SpellBook) {
        if (book == SpellBook.ANCIENT && !hasRequirement(player, Quests.DESERT_TREASURE)) return
        if (book == SpellBook.LUNAR && !hasRequirement(player, Quests.LUNAR_DIPLOMACY)) return
        val weaponInterface = player.getExtension<WeaponInterface>(WeaponInterface::class.java)
        if (weaponInterface != null && player.properties.autocastSpell != null) weaponInterface.selectAutoSpell(-1, true, true)
        player.dispatch(SpellbookChangeEvent(SpellBook.forInterface(player.spellBookManager.spellBook), book, SpellbookChangeSource.MAGIC_CAPE_PERK))
        player.spellBookManager.setSpellBook(book)
        player.interfaceManager.openTab(Component(book.interfaceId))
        val store = ServerStore.getArchive(MAGIC_STORE)
        store[player.name] = store.getInt(player.name, 0) + 1
    }

    // Construction: OSRS's house portal teleports (Hosidius, Aldarin and Prifddinas are not in 530) and Home, into your house.
    val PORTALS = listOf(HouseLocation.RIMMINGTON, HouseLocation.TAVERLY, HouseLocation.POLLNIVNEACH,
        HouseLocation.RELLEKKA, HouseLocation.BRIMHAVEN, HouseLocation.YANILLE)
    val PORTAL_NAMES = listOf("Rimmington", "Taverley", "Pollnivneach", "Rellekka", "Brimhaven", "Yanille")

    private fun teleToHouse(player: Player) {
        if (player.houseManager.location?.exitLocation == null) {
            sendMessage(player, "You do not have a house you can teleport to.")
            return
        }
        if (player.teleporter.send(content.skill.construction.HouseOptions.teleportTarget(player), TeleportType.NORMAL, 1)) content.skill.construction.HouseOptions.arrived(player) // in, or at the portal with Teleport inside off
    }

    // Runecraft: the cape is an omni tiara (MysteriousRuinListener); its altar varp follows the cape.
    @JvmStatic
    fun capeChanged(player: Player) {
        content.skill.runecrafting.MysteriousRuinListener().updateVarbits(player)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            for (skill in Skillcape.SKILLCAPES.indices) {
                val capes = intArrayOf(Skillcape.SKILLCAPES[skill], Skillcape.SKILLCAPES[skill] + 1)
                // each option by its listener name (a sub-menu's child alone, content.item.ItemOps), worn and in the backpack
                for ((name, run) in options(skill) + ("Boost" to { p: Player -> boost(p, skill) })) {
                    on(capes, IntType.ITEM, ItemOps.name(name)) { player, _ -> run(player); true }
                }
            }
            onUseWith(IntType.ITEM, ScrollStore.SCROLLS.toIntArray(), Items.SUMMONING_CAPE_12169, Items.SUMMONING_CAPET_12170) { player, used, _ ->
                ScrollStore.store(player, used.id, used.asItem().amount)
                true
            }
        }
    }
}
