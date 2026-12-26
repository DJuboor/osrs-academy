package content.skill.slayer

import content.item.EnchantedGemDialogue
import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import core.api.getDynLevel
import core.api.getStatLevel
import core.api.openDialogue
import core.api.removeAttribute
import core.api.sendMessage
import core.api.setTempLevel
import core.api.setVarp
import core.api.teleport
import core.cache.def.impl.ItemDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.MaxHood

/**
 * The superior slayer monsters' own drop ([Superiors.unique]), new objs added by server/tools/cache (Edits.kt NEW_OBJS):
 * OSRS's imbued heart (Invigorate: Magic up by 1 + 10%, every [HEART_COOLDOWN] minutes) and eternal gem (the enchanted gem's
 * Activate, Check and Get new task, and Teleport to the master who gave the task, every [GEM_COOLDOWN] minutes).
 * A slayer helmet with a ring of slaying in it, or a hood holding one, has Teleport > Task master ([helmetTeleport]) on the
 * same cooldown; the gem used on any helmet is set in it ([setGem]), gives it that teleport with no cooldown, and Remove gem
 * gives it back. The heart used on a
 * Max cape is fused into it ([setHeart]): every Max cape offers Invigorate, on the heart's own cooldown, and Remove
 * heart. Either is the player's, kept in a saved attribute ([GEM_SET], [HEART_SET]), not the item's; [VARP] tells the
 * client which is set, so it lists Remove gem, Invigorate and Remove heart only then. Where the preset's power is off
 * (platform.scaling.Power) the heart's boost and the gem's teleport do nothing, loose or set; either can still be taken out.
 */
object SuperiorItems {
    const val IMBUED_HEART = 14700
    const val ETERNAL_GEM = 14701
    /**
     * OSRS's eternal slayer ring: the gem, a gold bar and a ring mould at a furnace, as a ring of slaying is made
     * (JewelleryCrafting.ETERNAL_SLAYER_RING: Ring bling and Crafting 75). It has the ring of slaying's Check, Get new
     * task and four places, and its teleports use no charge ([ringTeleport]). The gem does not come back out.
     */
    const val ETERNAL_RING = 14709
    const val HEART_COOLDOWN = 7 // minutes
    const val GEM_COOLDOWN = 10

    // when each is ready again, as wall-clock time in the save: counted in ticks and unsaved, a relog cleared it
    private const val HEART_READY = "/save:academy:imbued-heart-ready"
    private const val GEM_READY = "/save:academy:eternal-gem-ready"
    const val GEM_SET = "/save:academy:eternal-gem-set"
    /** [GEM_BIT] while the gem is set, [HEART_BIT] while the heart is: the client lists Remove gem, and Invigorate and Remove heart, only then (rt4.AcademyItemOps). */
    const val VARP = 3428
    const val GEM_BIT = 1
    const val HEART_BIT = 2
    // 4: content.skill.Satchel.BIT, the satchel set in the Skilling master's cape
    /** While a hood the player has (worn, carried or banked) holds a slayer helmet (content.skill.skillcapes.MaxHood): the
     *  client lists a hood's helmet options only then. */
    const val HOOD_BIT = 8
    /** While new tasks come only from the masters (world.tasks_in_person): the client lists no item's Get new task. */
    const val IN_PERSON_BIT = 16
    const val HEART_SET = "/save:academy:imbued-heart-set"

    /** What the gem goes into: every slayer helmet, ringed or not, and every hood that takes one (MaxHood.HOODS, once it holds a helmet). */
    val GEM_HOLDERS = intArrayOf(*SlayerItems.HELMETS, SlayerHelmetRing.HELM, *MaxHood.HOODS)

    /** Where each master stands (npc_spawns.json). */
    private val MASTERS = mapOf(
        Master.TURAEL to Location(2931, 3536, 0),
        Master.MAZCHNA to Location(3514, 3513, 0),
        Master.VANNAKA to Location(3147, 9914, 0),
        Master.CHAELDAR to Location(2447, 4429, 0),
        Master.SUMONA to Location(3358, 2993, 0),
        Master.DURADEL to Location(2869, 2982, 1),
    )

    /** The minutes until [key]'s cooldown ends, or 0. */
    private fun minutesLeft(player: Player, key: String): Int {
        val left = player.getAttribute(key, 0L) - platform.clock.GameClock.millis()
        return if (left <= 0) 0 else ((left + 59_999) / 60_000).toInt()
    }

    private fun startCooldown(player: Player, key: String, minutes: Int) = player.setAttribute(key, platform.clock.GameClock.millis() + minutes * 60_000L)

    fun invigorate(player: Player) {
        if (platform.scaling.Power.off(player, "The heart")) return
        // not where players fight: a duel with drinks off is one such place (content.item.PvpRules), and the heart is a drink
        if (content.item.PvpRules.inPvpZone(player)) return sendMessage(player, "The heart's power can't be used here.")
        val wait = minutesLeft(player, HEART_READY)
        if (wait > 0) {
            sendMessage(player, "The heart is still drained of its power. It will be ready in around $wait minute${if (wait == 1) "" else "s"}.")
            return
        }
        val base = getStatLevel(player, Skills.MAGIC)
        val boosted = base + 1 + base / 10
        if (getDynLevel(player, Skills.MAGIC) < boosted) setTempLevel(player, Skills.MAGIC, boosted)
        startCooldown(player, HEART_READY, HEART_COOLDOWN)
        sendMessage(player, "Your Magic has been boosted.")
    }

    /**
     * To the master who gave the current task, or the last master, or Sumona if there has been none; every
     * [GEM_COOLDOWN] minutes unless [cooldown] is false (a helmet with the gem set in it). The flags read Turael (master
     * 0) until a first task, so none yet is flags all clear and no task done.
     */
    fun teleportToMaster(player: Player, cooldown: Boolean = true) {
        val slayer = SlayerManager.getInstance(player)
        val none = slayer.flags.taskFlags == 0 && slayer.flags.completedTasks == 0
        val to = (if (none) null else MASTERS[slayer.master]) ?: MASTERS.getValue(Master.SUMONA)
        val wait = if (cooldown) minutesLeft(player, GEM_READY) else 0
        if (wait > 0) {
            sendMessage(player, "You can teleport to your Slayer master again in around $wait minute${if (wait == 1) "" else "s"}.")
            return
        }
        if (teleport(player, to, TeleportManager.TeleportType.NORMAL) && cooldown) startCooldown(player, GEM_READY, GEM_COOLDOWN)
    }

    /** The eternal ring to the ring of slaying's place [index] (JewelleryOptions.PLACES): its teleport and rules, no charge used. */
    fun ringTeleport(player: Player, ring: Item, index: Int) {
        if (platform.scaling.Power.off(player, "The ring")) return
        player.pulseManager.clear(core.game.node.entity.impl.PulseType.STANDARD)
        content.data.EnchantedJewellery.RING_OF_SLAYING.attemptTeleport(player, Item(SlayerItems.RINGS[0]), index, false, content.item.ItemOps.isWorn(player, ring))
    }

    private fun holdsHelmet(item: Item): Boolean = !MaxHood.isHood(item.id) || MaxHood.helmet(item) != null

    /** The gem used on [helmet] (a slayer helmet, or a Max hood holding one): set in it. */
    fun setGem(player: Player, gem: Item, helmet: Item): Boolean {
        if (!holdsHelmet(helmet)) return sendMessage(player, "Your ${helmet.name} holds no slayer helmet.").let { true }
        if (player.getAttribute(GEM_SET, false)) return sendMessage(player, "Your slayer helmet already holds an eternal gem.").let { true }
        if (!player.inventory.remove(gem, gem.slot, true)) return false
        player.setAttribute(GEM_SET, true)
        sendHeld(player)
        sendMessage(player, "You set the eternal gem into your slayer helmet.")
        return true
    }

    fun removeGem(player: Player) {
        if (!player.getAttribute(GEM_SET, false)) return sendMessage(player, "Your slayer helmet holds no eternal gem.")
        if (player.inventory.freeSlots() < 1) return sendMessage(player, "You need a free inventory space to take the gem out.")
        removeAttribute(player, GEM_SET)
        sendHeld(player)
        player.inventory.add(Item(ETERNAL_GEM))
        sendMessage(player, "You take the eternal gem out of your slayer helmet.")
    }

    /** Tells the client whether the gem, the heart, the Skilling master's satchel (content.skill.Satchel) and a hood's helmet are set ([VARP]): at login (GearLogin) and when one goes in or out. */
    @JvmStatic fun sendHeld(player: Player) = setVarp(player, VARP,
        (if (player.getAttribute(GEM_SET, false)) GEM_BIT else 0) or (if (player.getAttribute(HEART_SET, false)) HEART_BIT else 0) or
            (if (content.skill.Satchel.isSet(player)) content.skill.Satchel.BIT else 0) or
            (if (content.skill.skillcapes.MaxHood.anyHelmet(player)) HOOD_BIT else 0) or
            (if (core.ServerConstants.TASKS_IN_PERSON) IN_PERSON_BIT else 0))

    /** Teleport > Task master on a helmet or a hood holding one: [teleportToMaster], for a ring in the helmet or the gem set, with no cooldown for the gem. */
    fun helmetTeleport(player: Player, helmet: Item) {
        if (!holdsHelmet(helmet)) return sendMessage(player, "Your ${helmet.name} holds no slayer helmet.")
        val gem = player.getAttribute(GEM_SET, false) && platform.scaling.Power.on
        val ring = helmet.id == SlayerHelmetRing.HELM || (MaxHood.helmet(helmet) ?: 0) > 0
        if (!gem && !ring) return sendMessage(player, "Your slayer helmet needs a ring of slaying or an eternal gem in it to teleport.")
        teleportToMaster(player, cooldown = !gem)
    }

    /** The heart used on a Max cape: fused into it. */
    fun setHeart(player: Player, heart: Item): Boolean {
        if (player.getAttribute(HEART_SET, false)) return sendMessage(player, "Your Max cape already holds an imbued heart.").let { true }
        if (!player.inventory.remove(heart, heart.slot, true)) return false
        player.setAttribute(HEART_SET, true)
        sendHeld(player)
        sendMessage(player, "You fuse the imbued heart into your Max cape.")
        return true
    }

    fun removeHeart(player: Player) {
        if (!player.getAttribute(HEART_SET, false)) return sendMessage(player, "Your Max cape holds no imbued heart.")
        if (player.inventory.freeSlots() < 1) return sendMessage(player, "You need a free inventory space to take the heart out.")
        removeAttribute(player, HEART_SET)
        sendHeld(player)
        player.inventory.add(Item(IMBUED_HEART))
        sendMessage(player, "You take the imbued heart out of your Max cape.")
    }

    /** Invigorate on a Max cape: the heart's, if the heart is in it. */
    fun capeInvigorate(player: Player) {
        if (!player.getAttribute(HEART_SET, false)) return sendMessage(player, "Your Max cape holds no imbued heart.")
        invigorate(player)
    }

    class Listener : InteractionListener {
        override fun defineListeners() {
            if (!platform.scaling.Power.on) { // their examine is item_configs.json's; the inert one where the preset's power is off
                ItemDefinition.forId(IMBUED_HEART).handlers["examine"] = platform.scaling.Power.examine("It sets my Magic ablaze.")
                ItemDefinition.forId(ETERNAL_GEM).handlers["examine"] = platform.scaling.Power.examine("Contact your Slayer master, and travel to them, with this.")
            }
            on(IMBUED_HEART, IntType.ITEM, "invigorate") { player, _ -> invigorate(player); true }
            on(ETERNAL_GEM, IntType.ITEM, "activate") { player, _ -> openDialogue(player, EnchantedGemDialogue()); true }
            on(ETERNAL_GEM, IntType.ITEM, "check") { player, _ -> SlayerItems.check(player); true }
            on(ETERNAL_GEM, IntType.ITEM, "get new task") { player, _ -> SlayerItems.newTask(player); true }
            on(ETERNAL_RING, IntType.ITEM, "check") { player, _ -> SlayerItems.check(player); true }
            on(ETERNAL_RING, IntType.ITEM, "get new task") { player, _ -> SlayerItems.newTask(player); true }
            for ((index, place) in content.item.JewelleryOptions.PLACES.getValue(content.data.EnchantedJewellery.RING_OF_SLAYING).withIndex()) {
                on(ETERNAL_RING, IntType.ITEM, place) { player, node -> ringTeleport(player, node.asItem(), index); true }
            }
            on(ETERNAL_GEM, IntType.ITEM, "teleport") { player, _ -> if (!platform.scaling.Power.off(player, "The gem")) teleportToMaster(player); true }
            // either way round: the gem on the helmet, or the helmet on the gem
            onUseWith(IntType.ITEM, ETERNAL_GEM, *GEM_HOLDERS) { player, used, with ->
                if (used.id == ETERNAL_GEM) setGem(player, used.asItem(), with.asItem()) else setGem(player, with.asItem(), used.asItem())
            }
            onUseWith(IntType.ITEM, IMBUED_HEART, *MaxCape.CAPES) { player, used, with -> setHeart(player, (if (used.id == IMBUED_HEART) used else with).asItem()) }
        }
    }
}
