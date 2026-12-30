package content.skill.slayer

import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import core.api.sendMessage
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * The Slayer Rewards' one-off unlocks: 530's three (Learn: broad ammunition, rings of slaying, the Slayer helmet, under
 * OSRS's names, kept in SlayerFlags) and OSRS's that this world has the content for (kept by name in
 * SlayerRewards.unlocks). [gear] is true for the two that sit in the Gear section. [tasks] are the assignments an unlock
 * lets masters give (SlayerUtils.canBeAssigned asks [allows]).
 */
enum class Capability(override val label: String, override val icon: Int, private val line: String, private val price: Int,
    override val gear: Boolean = false, val tasks: List<Tasks> = emptyList()) : OneOff {
    RING_BLING("Ring bling", Items.RING_OF_SLAYING8_13281, "Learn to craft rings of slaying and gatherer's rings (75 Crafting).", 300, gear = true),
    MALEVOLENT_MASQUERADE("Malevolent masquerade", Items.SLAYER_HELMET_13263, "Learn to assemble a Slayer helmet (55 Crafting).", 400, gear = true),
    BROADER_FLETCHING("Broader fletching", Items.BROAD_ARROWS_4172, "Learn to fletch broad arrows (52 Fletching) and broad bolts (55 Fletching).", 300),
    GARGOYLE_SMASHER("Gargoyle smasher", Items.ROCK_HAMMER_4162, "Automatically smash gargoyles when they're on critical health, if you have a rock hammer.", 120),
    SLUG_SALTER("Slug salter", Items.BAG_OF_SALT_4161, "Automatically salt rock slugs when they're on critical health, if you have salt.", 10),
    REPTILE_FREEZER("Reptile freezer", Items.ICE_COOLER_6696, "Automatically freeze desert lizards when they're on critical health, if you have an ice cooler.", 10),
    SHROOM_SPRAYER("'Shroom sprayer", Items.FUNGICIDE_SPRAY_10_7421, "Automatically spray mutated zygomites when they're on critical health, if you have a fungicide spray.", 110),
    DULY_NOTED("Duly noted", Items.MITHRIL_BAR_2360, "Mithril dragons drop mithril bars as banknotes while you're on task.", 200),
    GOLD_ACCUMULATOR("Gold accumulator", Items.COINS_995, "Coins your kills drop go straight into your inventory, without being picked up.", 150),
    SEEING_RED("Seeing red", Items.RED_DRAGONHIDE_1749, "Slayer masters may assign red dragons.", 50, tasks = listOf(Tasks.RED_DRAGONS)),
    BASILOCKED("Basilocked", Items.MIRROR_SHIELD_4156, "Slayer masters may assign basilisks.", 80, tasks = listOf(Tasks.BASILISKS)),
    ACTUAL_VAMPYRE_SLAYER("Actual vampyre slayer", Items.STAKE_1549, "Slayer masters may assign vampyres.", 80, tasks = listOf(Tasks.VAMPIRES)),
    WARPED_REALITY("Warped reality", Items.CRYSTAL_CHIME_11749, "Slayer masters may assign warped creatures.", 60,
        tasks = listOf(Tasks.WARPED_TERROR_BIRD, Tasks.WARPED_TORTOISE)),
    BIGGER_AND_BADDER("Bigger and badder", Items.SLAYERS_STAFF_4170, "Superior slayer monsters may appear while you're on task.", 150),
    // 3 March 2010's, at its price: without a fire cape, Duradel assigns ice strykewyrms only to those who bought this
    ICE_STRYKEWYRMS("Ice strykewyrms", Items.FIRE_CAPE_6570, "Duradel may assign ice strykewyrms though you own no fire cape.", 2000);

    override val cost: Int get() = if (this == RING_BLING && RewardHomes.on) HOME_RING_PRICE else price
    override val text: String get() = when {
        this == RING_BLING && RewardHomes.on -> "Learn to craft rings of slaying (75 Crafting)."
        this == GOLD_ACCUMULATOR && RewardHomes.noAutoLoot -> "Coins your kills drop go straight into your inventory while you wear a ring of wealth."
        else -> line
    }
    /** The panel's two lines ([text] is the confirm box's). */
    override val cell: String get() = when {
        this == RING_BLING && RewardHomes.on -> text
        this == GOLD_ACCUMULATOR && RewardHomes.noAutoLoot -> "A ring of wealth you wear picks up your kills' coins."
        else -> CELLS[this] ?: text
    }
    override val points: Points get() = Points.SLAYER

    override fun has(player: Player): Boolean {
        val flags = SlayerManager.getInstance(player).flags
        return when (this) {
            RING_BLING -> RewardHomes.knowsSlaying(player)
            MALEVOLENT_MASQUERADE -> flags.isHelmUnlocked()
            BROADER_FLETCHING -> flags.isBroadsUnlocked()
            else -> name in SlayerRewards.of(player).unlocks
        }
    }

    /** Spends the points and unlocks it; returns the message to show. */
    override fun buy(player: Player): String = when {
        has(player) -> "You have already unlocked $label."
        this in POWER && !platform.scaling.Power.on -> "$label has no power in this world."
        !SlayerRewardsInterface.spend(player, cost) -> ""
        else -> {
            val flags = SlayerManager.getInstance(player).flags
            when (this) {
                RING_BLING -> {
                    flags.unlockRing()
                    if (RewardHomes.on) SlayerRewards.of(player).unlocks.add(RewardHomes.SLAYING_ONLY)
                }
                MALEVOLENT_MASQUERADE -> flags.unlockHelm()
                BROADER_FLETCHING -> flags.unlockBroads()
                else -> SlayerRewards.of(player).unlocks.add(name)
            }
            "You have unlocked $label."
        }
    }

    companion object {
        /** Ring bling where each master teaches their own ring (RewardHomes): OSRS's price. */
        const val HOME_RING_PRICE = 150

        /** The unlocks behind the preset's power dial (platform.scaling.Power): the four finishing blows, the superiors and the Gold accumulator. */
        private val POWER by lazy { setOf(GARGOYLE_SMASHER, SLUG_SALTER, REPTILE_FREEZER, SHROOM_SPRAYER, BIGGER_AND_BADDER, GOLD_ACCUMULATOR) }

        private val CELLS: Map<Capability, String> by lazy { mapOf(
            RING_BLING to "Learn to craft rings of slaying and gatherer's rings (75 Crafting).",
            MALEVOLENT_MASQUERADE to "Learn to assemble a Slayer helmet (55 Crafting).",
            BROADER_FLETCHING to "Learn to fletch broad arrows and bolts (52, 55 Fletching).",
            GARGOYLE_SMASHER to "Gargoyles are smashed at critical health, with a rock hammer.",
            SLUG_SALTER to "Rock slugs are salted at critical health, with salt.",
            REPTILE_FREEZER to "Desert lizards are frozen at critical health, with an ice cooler.",
            SHROOM_SPRAYER to "Zygomites are sprayed at critical health, with fungicide spray.",
            DULY_NOTED to "Mithril dragons drop noted bars while you're on task.",
            GOLD_ACCUMULATOR to "Coins your kills drop go straight into your inventory.",
            SEEING_RED to "Slayer masters may assign red dragons.",
            BASILOCKED to "Slayer masters may assign basilisks.",
            ACTUAL_VAMPYRE_SLAYER to "Slayer masters may assign vampyres.",
            WARPED_REALITY to "Slayer masters may assign warped creatures.",
            BIGGER_AND_BADDER to "Superior slayer monsters may appear while you're on task.",
            ICE_STRYKEWYRMS to "Ice strykewyrm tasks without a fire cape.",
        ) }

        /** Whether a master may assign [task] to [player]: the tasks an unlock adds wait for it, as OSRS's. */
        @JvmStatic fun allows(player: Player, task: Tasks): Boolean = values().none { task in it.tasks && !it.has(player) }

        /**
         * A finishing blow the player has unlocked ([unlock]): the monster dies at once when a hit would leave it at
         * critical health, if the player carries [item] (or the Slayer belt holds it; consumed when [consumed]). Called
         * from the monsters' own caps on their last hit point (GargoyleNPC, RockSlug, DesertLizardPlugin, Zygomites). True when it
         * finishes the monster. Never where the preset's power is off: the monster is finished by hand, as 2009's.
         */
        @JvmStatic fun finish(player: Player?, unlock: Capability, item: Int, consumed: Boolean, message: String): Boolean {
            if (player == null || !platform.scaling.Power.on || !unlock.has(player)) return false
            val carried = player.inventory.getAmount(item) > 0
            if (!carried && !content.item.Toolbelt.beltHas(player, item)) return false
            if (consumed) {
                if (carried) { if (!player.inventory.remove(Item(item))) return false }
                else if (!content.item.Toolbelt.beltTake(player, item)) return false
            }
            sendMessage(player, message)
            return true
        }

        /**
         * Gold accumulator: the coins a kill drops go into the killer's inventory when it has room for all of them
         * (NPCDropTables.createDrop); true when taken. Bought from either master (content.skill.SkillingUnlock sells the
         * same unlock for skilling points, unless each reward has one home). Where looting is by hand, a worn ring of wealth's work.
         */
        @JvmStatic fun coins(player: Player, item: Item): Boolean = item.id == Items.COINS_995 && platform.scaling.Power.on &&
            GOLD_ACCUMULATOR.has(player) && RewardHomes.takesCoins(player) && player.inventory.hasSpaceFor(item) && player.inventory.add(item)

        /** Duly noted: a mithril dragon's bars drop noted while the killer is on task (NPCDropTables.createDrop). */
        @JvmStatic fun drop(player: Player, npc: NPC, item: Item): Item {
            if (item.id != Items.MITHRIL_BAR_2359 || npc.id !in Tasks.MITHRIL_DRAGONS.npcs || !DULY_NOTED.has(player)) return item
            if (SlayerManager.getInstance(player).task != Tasks.MITHRIL_DRAGONS) return item
            return Item(Items.MITHRIL_BAR_2360, item.amount)
        }
    }
}
