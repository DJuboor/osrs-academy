package content.boss.early

import content.skill.summoning.FamiliarChat
import content.skill.summoning.Pet
import content.system.CollectionLog
import core.api.*
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items
import kotlin.math.min

/**
 * The cowbell amulet, which Brutus drops here (OSRS's quest gives it) and Gillie Groats replaces: it rings (and hurries Brutus), takes up to [MAX] air runes, a teleport to Lumbridge's
 * cows each, and a dairy cow fills a bottomless bucket quicker for its wearer (MilkBucket.milkingTicks).
 */
object Cowbell {
    const val EMPTY = 16744
    const val CHARGED = 16745
    const val MAX = 1000
    private const val RING = 2192
    private const val SPLASH = 3727
    private val COWS = Location.create(3259, 3276, 0)

    private fun charges(amulet: Item) = if (amulet.id == CHARGED) amulet.charge else 0
    private fun many(n: Int, what: String) = "${"%,d".format(n)} $what${if (n == 1) "" else "s"}"

    private fun holds(p: Player, amulet: Item): Boolean = p.inventory[amulet.slot] === amulet || p.equipment[amulet.slot] === amulet

    /** Leaves [n] charges in the amulet, carried or worn. */
    private fun set(p: Player, amulet: Item, n: Int) {
        val now = if (n > 0) Item(CHARGED, 1, n) else Item(EMPTY)
        if (p.equipment[amulet.slot] === amulet) p.equipment.replace(now, amulet.slot) else if (p.inventory[amulet.slot] === amulet) replaceSlot(p, amulet.slot, now)
    }

    fun ring(p: Player, amulet: Item) {
        for (delay in intArrayOf(0, 8, 16)) playAudio(p, RING, delay)
        val field = Brutus.Field.of(p)
        sendItemDialogue(p, CHARGED, when { // OSRS shows the charged one for either
            field == null -> "You ring the bell."
            field.ring() -> "You ring the bell... and hear something approaching."
            else -> "You ring the bell... but nothing happens."
        })
    }

    fun check(p: Player, amulet: Item) = sendMessage(p, "The amulet has ${many(charges(amulet), "charge")}.")

    fun charge(p: Player, amulet: Item) {
        val room = MAX - charges(amulet)
        if (room <= 0) { sendMessage(p, "The amulet is already fully charged."); return }
        val most = min(room, amountInInventory(p, Items.AIR_RUNE_556))
        if (most <= 0) { sendMessage(p, "You don't have any Air Runes to charge the amulet with."); return }
        sendInputDialogue(p, true, "How many charges do you want to apply? (Up to ${"%,d".format(most)})") { value ->
            val n = min((value as? Int) ?: 0, min(room, amountInInventory(p, Items.AIR_RUNE_556)))
            if (n <= 0 || !holds(p, amulet) || !removeItem(p, Item(Items.AIR_RUNE_556, n))) return@sendInputDialogue
            val now = charges(amulet) + n
            set(p, amulet, now)
            playAudio(p, 30)
            sendItemDialogue(p, CHARGED, "You add ${many(n, "air rune")} to your amulet. It now has ${many(now, "charge")}.")
        }
    }

    fun uncharge(p: Player, amulet: Item) {
        val n = charges(amulet)
        if (!p.inventory.hasSpaceFor(Item(Items.AIR_RUNE_556, n))) { sendMessage(p, "You don't have enough inventory space."); return }
        set(p, amulet, 0)
        addItem(p, Items.AIR_RUNE_556, n)
        playAudio(p, 2968)
        sendDoubleItemDialogue(p, EMPTY, Items.AIR_RUNE_556, "You uncharge your amulet by removing ${many(n, "air rune")} from it.")
    }

    fun teleport(p: Player, amulet: Item): Boolean {
        val had = charges(amulet)
        if (had <= 0 || p.locks.isTeleportLocked || !p.zoneMonitor.teleport(1, amulet)) return false
        if (p.isTeleBlocked) { sendMessage(p, "A magical force has stopped you from teleporting."); return false }
        p.walkingQueue.reset()
        p.pulseManager.clear()
        p.scripts.delay = GameWorld.ticks + 6
        val to = COWS.transform(RandomFunction.random(3) - 1, RandomFunction.random(3) - 1, 0)
        queueScript(p, 0, QueueStrength.SOFT) { stage ->
            when (stage) {
                0 -> {
                    lock(p, 6)
                    closeAllInterfaces(p)
                    p.impactHandler.disabledTicks = 6
                    set(p, amulet, had - 1)
                    animate(p, 14742, true)
                    p.graphics(Graphics(SPLASH))
                    playAudio(p, 1658, 50)
                    return@queueScript delayScript(p, 3)
                }
                1 -> {
                    teleport(p, to)
                    p.graphics(Graphics(SPLASH))
                    playAudio(p, 11286, 57)
                    return@queueScript delayScript(p, 2)
                }
                else -> {
                    resetAnimator(p)
                    unlock(p)
                    findLocalNPCs(p.location, 6).filter { it.name == "Cow" || it.name == "Cow calf" }.minByOrNull { it.location.getDistance(p.location) }
                        ?.let { sendChat(it, if (it.name == "Cow") "Moo?" else "M-Moo?") }
                    val left = had - 1
                    if (left == 0) sendMessage(p, "<col=ff0000>Your amulet has run out of charges.</col>")
                    else if (left % 50 == 0 || left == 5 || left == 1) sendMessage(p, "Your amulet has ${many(left, "charge")} left.")
                    return@queueScript stopExecuting(p)
                }
            }
        }
        return true
    }

    /** Whether Gillie Groats has another for [p]: one who got theirs (Brutus's drop) and has none about any more. */
    fun due(p: Player): Boolean = EarlyBosses.on && getAttribute(p, GIVEN, false) && intArrayOf(EMPTY, CHARGED).none { hasAnItem(p, it).exists() }

    const val GIVEN = "/save:academy:cowbell:given"
}

/** The pets of Brutus, Scorpia and the Chaos Fanatic, and what they say. */
object EarlyPets {
    const val OFFSPRING = 16735
    const val BEEF = 16736
    const val CHAOS = 16751
    private val PETS = intArrayOf(OFFSPRING, BEEF, CHAOS)

    /** The pet out of [drops], given as OSRS does: at its owner's heel, or in the pack when something follows them already. */
    fun claim(p: Player?, drops: ArrayList<Item>) {
        for (d in drops.filter { it.id in PETS }) {
            if (p == null) return
            if (!p.familiarManager.hasFamiliar()) {
                drops.remove(d)
                sendMessage(p, "<col=ff0000>You have a funny feeling like you're being followed.</col>")
                p.familiarManager.summon(Item(d.id), true, false)
                CollectionLog.obtain(p, d.id)
                announceIfRare(p, Item(d.id))
                content.boss.UniqueDrop.got(p, listOf(d))
            } else if (freeSlots(p) > 0) {
                drops.remove(d)
                addItem(p, d.id)
                sendMessage(p, "<col=ff0000>You feel something weird sneaking into your backpack.</col>")
                CollectionLog.obtain(p, d.id)
                announceIfRare(p, Item(d.id))
                content.boss.UniqueDrop.got(p, listOf(d))
            } // with no room for it at all it lies with the rest of the drop: nobody here keeps lost pets
        }
    }

    private fun l(who: String, text: String) = FamiliarChat.Line(who, listOf(text), emptyList())
    private val SCORPION = listOf(l("player", "At night time, if I were to hold ultraviolet light over you, would you glow?"), l("npc", "Two things wrong there, human."),
        l("player", "Oh?"), l("npc", "One, When has it ever been night time here?"), l("npc", "Two, When have you ever seen ultraviolet light around here?"),
        l("player", "Hm..."), l("npc", "In answer to your question though. Yes I, like every scorpion, would glow."))
    private val SQUISHY = listOf(l("player", "Is it true a level 3 skiller caught one of your siblings?"), l("npc", "Yes, they killed my mummy, kidnapped my brother, smiled about it and went to sleep."),
        l("player", "Aww, well you have me now! I shall call you Squishy and you shall be mine and you shall be my Squishy."), l("player", "Come on, Squishy come on, little Squishy!"))
    private val COW = listOf(
        listOf(l("player", "You are legendairyily cute."), l("npc", "moo."), l("player", "I love moo."), l("npc", "moo.")),
        listOf(l("player", "Hello there!"), l("npc", "moo."), l("player", "You doing okay?"), l("npc", "moo."), l("player", "I can't speak cow."), l("npc", "..."),
            l("player", "Okay, one moo for yes, two moo's for no. Got it?"), l("npc", "moo.")))

    fun talk(p: Player, pet: NPC) = openDialogue(p, FamiliarChat.Talk(when (pet.id) { EarlyBosses.BEEF_PET -> COW.random(); EarlyBosses.CHAOS_PET -> SQUISHY; else -> SCORPION }), pet)

    /** Beef's Interact: a moo, answered by a cow nearby, or its emote, once in a while a whirlwind. */
    fun interact(p: Player, pet: NPC) {
        sendDialogueOptions(p, "Select an option", "Moo.", "Emote.")
        addDialogueAction(p) { _, button ->
            if (!pet.isActive) return@addDialogueAction
            if (button == 2) {
                sendChat(pet, "moo")
                findLocalNPCs(pet.location, 10).filter { it.name == "Cow" }.randomOrNull()?.let { sendChat(it, "Moo") }
            } else if (button == 3) {
                val whirl = EarlyBosses.oneIn(WHIRLWIND_ONE_IN)
                pet.walkingQueue.reset()
                pet.animate(EarlyBosses.anim(if (whirl) 14746 else 14745))
                if (whirl) pet.graphics(Graphics(3728))
            }
        }
    }

    private const val WHIRLWIND_ONE_IN = 20
}

/** The Wilderness bosses' shards, forged into a ward at the Volcanic Forge, and the rest of what the six leave. */
class RewardsListener : InteractionListener {
    override fun defineListeners() {
        for ((ward, shards) in WARDS) onUseWith(IntType.SCENERY, shards, FORGE) { p, _, _ ->
            if (!shards.all { inInventory(p, it) }) return@onUseWith false
            lock(p, 4)
            animate(p, 898)
            runWorldTask(2) {
                if (!p.isActive || !shards.all { inInventory(p, it) }) return@runWorldTask
                for (s in shards) removeItem(p, s)
                addItem(p, ward)
                animate(p, 14725)
                sendMessage(p, "You forge the shield pieces together in the chambers of fire and are blown back by the intense heat.")
            }
            true
        }
        onUseWith(IntType.SCENERY, Items.GOLD_RING_1635, FORGE) { p, ring, forge ->
            if (removeItem(p, ring.asItem())) {
                val goblin = core.game.node.entity.npc.AbstractNPC.create(100, p.location.transform(-1, 0, 0))
                goblin.init()
                goblin.face(p)
                sendChat(goblin, "My Precious!!! NOOOOO!!!")
                runWorldTask(5) { goblin.clear() }
            }
            true
        }

        val bells = intArrayOf(Cowbell.EMPTY, Cowbell.CHARGED)
        on(bells, IntType.ITEM, "ring") { p, node -> Cowbell.ring(p, node.asItem()); true }
        on(bells, IntType.ITEM, "charge") { p, node -> Cowbell.charge(p, node.asItem()); true }
        on(bells, IntType.ITEM, "check") { p, node -> Cowbell.check(p, node.asItem()); true }
        on(Cowbell.CHARGED, IntType.ITEM, "uncharge") { p, node -> Cowbell.uncharge(p, node.asItem()); true }
        on(Cowbell.CHARGED, IntType.ITEM, "teleport") { p, node -> Cowbell.teleport(p, node.asItem()); true }
        onUseWith(IntType.ITEM, Items.AIR_RUNE_556, *bells) { p, _, with -> Cowbell.charge(p, with.asItem()); true }

        on(16734, IntType.ITEM, "tip") { p, _ -> animate(p, 14744); true }

        on(SLIPPERS, IntType.ITEM, "swap") { p, node ->
            if (node.id != SLIPPERS.last()) { swap(p, node.asItem()); return@on true }
            sendDialogueOptions(p, "Swap from these slippers?", "Yes.", "No.")
            addDialogueAction(p) { pl, button -> if (button == 2) swap(pl, node.asItem()) }
            true
        }

        val pets = intArrayOf(EarlyBosses.OFFSPRING_PET, EarlyBosses.BEEF_PET, EarlyBosses.CHAOS_PET)
        on(pets, IntType.NPC, "talk-to") { p, node -> mine(p, node as NPC) { EarlyPets.talk(p, node) }; true }
        on(EarlyBosses.BEEF_PET, IntType.NPC, "interact") { p, node -> mine(p, node as NPC) { EarlyPets.interact(p, node) }; true }
    }

    private fun mine(p: Player, pet: NPC, then: () -> Unit) {
        if ((pet as? Pet)?.owner === p) then() else sendMessage(p, "This isn't your pet!")
    }

    /** The next of the three common styles, or now and then the fourth. */
    private fun swap(p: Player, worn: Item) {
        val at = SLIPPERS.indexOf(worn.id)
        val next = Item(if (at < 3 && EarlyBosses.oneIn(RARE_ONE_IN)) SLIPPERS[3] else SLIPPERS[if (at == 3) 0 else (at + 1) % 3])
        if (p.equipment[worn.slot] === worn) p.equipment.replace(next, worn.slot) else if (p.inventory[worn.slot] === worn) replaceSlot(p, worn.slot, next)
    }

    companion object {
        private const val FORGE = 59624
        internal val WARDS = mapOf(16733 to intArrayOf(16726, 16727, 16728), 16732 to intArrayOf(16729, 16730, 16731))
        private val SLIPPERS = intArrayOf(16738, 16739, 16740, 16741)
        private const val RARE_ONE_IN = 50
    }
}
