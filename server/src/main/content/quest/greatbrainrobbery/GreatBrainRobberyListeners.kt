package content.quest.greatbrainrobbery

import content.data.Quests
import content.skill.construction.NailType
import content.quest.greatbrainrobbery.GreatBrainRobbery.Companion as Q
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.interaction.Option
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.game.component.Component
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Items

/** The quest's items (cache ids, named by RuneLite's ItemID) and what the player holds of them. */
object BrainItems {
    const val FUSE = 10884
    const val DECK_KEG = 10885          // the keg lying on the ship's deck
    const val ANCHOR = 10887
    const val BROKEN_ANCHOR = 10888
    const val BLESSED_LAMP = 10889
    const val PRAYER_BOOK = 10890
    const val WOODEN_CAT = 10891
    const val CRANIAL_CLAMP = 10893
    const val BRAIN_TONGS = 10894
    const val BELL_JAR = 10895
    const val WOLF_WHISTLE = 10896
    const val SHIPPING_ORDER = 10897
    const val KEG = 10898
    const val CRATE_PART = 10899
    const val SKULL_STAPLE = 10904
    const val HOLY_SYMBOL = Items.HOLY_SYMBOL_1718
    const val FISHBOWL = Items.FISHBOWL_HELMET_7534
    const val APPARATUS = Items.DIVING_APPARATUS_7535
    val CHAROS = intArrayOf(Items.RING_OF_CHAROS_4202, Items.RING_OF_CHAROSA_6465)
    const val REPAIR_COST = 230000

    const val ATTR_PARTS = "/save:brain:parts"
    const val ATTR_TOOL_KILLS = "brain:tool-kills"

    fun wearingDivingGear(player: Player) = inEquipment(player, FISHBOWL) && inEquipment(player, APPARATUS)
    fun wearingCharos(player: Player) = CHAROS.any { inEquipment(player, it) }
    fun owns(player: Player, id: Int) = inEquipmentOrInventory(player, id) || inBank(player, id)
    fun ownsAnchor(player: Player) = owns(player, ANCHOR) || owns(player, BROKEN_ANCHOR)
    fun lampLost(player: Player) = Q.vb(player, Q.VB_LAMP_USED) == 0 && !owns(player, BLESSED_LAMP)
    fun whistleLost(player: Player) = Q.vb(player, Q.VB_CRATE) < 5 && !owns(player, WOLF_WHISTLE)
    fun partsLost(player: Player) = Q.vb(player, Q.VB_CRATE) < 2 && amountInInventory(player, CRATE_PART) + player.bank.getAmount(CRATE_PART) < 6

    fun jarsNeeded(player: Player) = Q.JARS_NEEDED - Q.vb(player, Q.VB_JARS)
    fun staplesNeeded(player: Player) = Q.STAPLES_NEEDED - Q.vb(player, Q.VB_STAPLES)
    fun hasAnyTool(player: Player) = (Q.vb(player, Q.VB_HAMMER) == 0 && inInventory(player, Items.HAMMER_2347)) ||
        (staplesNeeded(player) > 0 && inInventory(player, SKULL_STAPLE)) ||
        (Q.vb(player, Q.VB_CLAMP) == 0 && inInventory(player, CRANIAL_CLAMP)) ||
        (Q.vb(player, Q.VB_TONGS) == 0 && inInventory(player, BRAIN_TONGS)) ||
        (jarsNeeded(player) > 0 && inInventory(player, BELL_JAR))
    fun allGiven(player: Player) = Q.vb(player, Q.VB_HAMMER) == 1 && Q.vb(player, Q.VB_CLAMP) == 1 && Q.vb(player, Q.VB_TONGS) == 1 &&
        jarsNeeded(player) <= 0 && staplesNeeded(player) <= 0

    fun giveHammer(player: Player): Boolean {
        if (Q.vb(player, Q.VB_HAMMER) == 1 || !removeItem(player, Item(Items.HAMMER_2347))) return false
        Q.setVb(player, Q.VB_HAMMER, 1)
        return true
    }
    fun giveOne(player: Player, id: Int, varbit: Int): Boolean {
        if (Q.vb(player, varbit) == 1 || !removeItem(player, Item(id))) return false
        Q.setVb(player, varbit, 1)
        return true
    }
    fun giveStaples(player: Player): Boolean {
        val n = minOf(staplesNeeded(player), amountInInventory(player, SKULL_STAPLE))
        if (n <= 0 || !removeItem(player, Item(SKULL_STAPLE, n))) return false
        Q.setVb(player, Q.VB_STAPLES, Q.vb(player, Q.VB_STAPLES) + n)
        return true
    }
    fun giveJars(player: Player): Int {
        val n = minOf(jarsNeeded(player), amountInInventory(player, BELL_JAR))
        if (n <= 0 || !removeItem(player, Item(BELL_JAR, n))) return 0
        Q.setVb(player, Q.VB_JARS, Q.vb(player, Q.VB_JARS) + n)
        return n
    }

    /** Furs a wooden cat takes (2009: bear or grey wolf fur, or the plain fur; no Hunter furs). */
    val FURS = intArrayOf(Items.FUR_6814, Items.BEAR_FUR_948, Items.GREY_WOLF_FUR_958)

    /** Wooden cats come to the clockmaker's bench once Rufus has asked for a crate of cats, and stay. */
    @JvmStatic fun canMakeCats(player: Player) = Q.stage(player) > Q.FETCH_FENK || (Q.stage(player) == Q.FETCH_FENK && Q.vb(player, Q.VB_FENK) >= 3)

    /** A plank and a fur make a wooden cat at any clockmaker's bench, for 15 Crafting XP; returns the bench's message. */
    @JvmStatic fun makeWoodenCat(player: Player): String {
        if (getStatLevel(player, Skills.CRAFTING) < 16) return "You need level 16 crafting to make that."
        val fur = FURS.firstOrNull { inInventory(player, it) }
        if (!inInventory(player, Items.PLANK_960) || fur == null) return "You need a plank and some fur to make that!"
        if (!removeItem(player, Item(Items.PLANK_960)) || !removeItem(player, Item(fur))) return "You need a plank and some fur to make that!"
        rewardXP(player, Skills.CRAFTING, 15.0)
        addItem(player, WOODEN_CAT)
        player.animate(Animation(3676))
        return "You made a Wooden cat!"
    }

    /** What a sorebones carries that the doctor still needs, one kind a kill, only while the player needs it. */
    fun toolDrop(player: Player): Item? {
        if (Q.stage(player) !in Q.GET_TOOLS until Q.OPERATED) return null
        val heldJars = amountInInventory(player, BELL_JAR) + player.bank.getAmount(BELL_JAR)
        val heldStaples = amountInInventory(player, SKULL_STAPLE) + player.bank.getAmount(SKULL_STAPLE)
        return when {
            Q.vb(player, Q.VB_CLAMP) == 0 && !owns(player, CRANIAL_CLAMP) -> Item(CRANIAL_CLAMP)
            Q.vb(player, Q.VB_TONGS) == 0 && !owns(player, BRAIN_TONGS) -> Item(BRAIN_TONGS)
            jarsNeeded(player) - heldJars > 0 -> Item(BELL_JAR, jarsNeeded(player) - heldJars)
            staplesNeeded(player) - heldStaples > 0 -> Item(SKULL_STAPLE, staplesNeeded(player) - heldStaples)
            else -> null
        }
    }
}

/** Brother Tranquility's teleport spell, the gas and the monks' blessing. */
object BrainTravel {
    val GAS_OVERLAY = 515
    val WATER_OVERLAY = 448
    const val GAS_COLLAPSE = 5862
    const val PRAY = 5864

    fun toHarmony(player: Player) {
        teleport(player, Q.HARMONY_ARRIVE, TeleportManager.TeleportType.NORMAL)
    }
    fun toMos(player: Player) {
        dropTheGunpowder(player)
        teleport(player, Q.MOS_ARRIVE, TeleportManager.TeleportType.NORMAL)
    }

    /** "For the sake of safety, you have to leave the gunpowder behind when you teleport." */
    fun dropTheGunpowder(player: Player) {
        val keg = inInventory(player, BrainItems.KEG) && removeItem(player, Item(BrainItems.KEG, amountInInventory(player, BrainItems.KEG)))
        val fuse = inInventory(player, BrainItems.FUSE) && removeItem(player, Item(BrainItems.FUSE, amountInInventory(player, BrainItems.FUSE)))
        when {
            keg -> sendMessage(player, "For the sake of safety, you have to leave the gunpowder behind when you teleport.")
            fuse -> sendMessage(player, "For the sake of safety, you have to leave the fuse behind when you teleport.")
        }
    }

    fun bless(player: Player, monk: NPC) {
        monk.animate(Animation(PRAY))
        player.graphics(Graphics(BLESSING_GFX))
        player.skills.setPrayerPoints(player.skills.getStaticLevel(Skills.PRAYER).toDouble())
        Q.setVb(player, Q.VB_BLESSED, 1)
    }
    /** The symbol of Saradomin over the player's head: the Saradomin altar's prayer-recharge spot (530 spotanim 1305? unknown), so the plain holy light. */
    const val BLESSING_GFX = 1177

    /** Outside the granary without the diving helmet and apparatus while the gas is out: the player collapses and wakes inside. */
    fun collapse(player: Player) {
        if (getAttribute(player, "brain:collapsing", false)) return
        setAttribute(player, "brain:collapsing", true)
        lock(player, 8)
        player.walkingQueue.reset()
        player.animate(Animation(GAS_COLLAPSE))
        player.interfaceManager.openOverlay(Component(GAS_OVERLAY))
        runTask(player, 5) {
            teleport(player, Q.HARMONY_ARRIVE)
            player.interfaceManager.closeOverlay()
            player.animate(Animation(-1))
            removeAttribute(player, "brain:collapsing")
            DialogueLabeller.open(player, DraggedBackDialogue(), NPC(5616))
        }
    }
}

class DraggedBackDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Are you alright? We dragged you back inside as quickly as we could.")
        player("Woah...that gas is pretty potent... I'll need to wear my diving gear outside so that I don't get knocked out again.")
        npc("So long as you are unharmed, that is the main thing.")
    }
}

/** Mi-Gor and the sorebones, overheard through the secret room's peephole (stage STARTED). */
class PeepholeDialogue : DialogueLabeller() {
    private fun red(s: String) = "<col=800000>$s</col>"
    private fun blue(s: String) = "<col=000080>$s</col>"
    override fun addConversation() {
        line(blue("You look through the peephole in the wall into the main body of the monastery and overhear the following conversation:"))
        npc(MIGOR, "*Wheeze* " + red("I have received a summons to attend to the Captain and so will be 'down below' for a while."))
        line(blue("That voice can't help but make you shudder. It sounds like the speaker is trying to talk through a throat filled with mud."))
        npc(MIGOR, "*Wheeze* " + red("How is the gas production progressing?"))
        npc(SOREBONES, red("Arr, it be progressin' well..."))
        npc(MIGOR, "*Wheeze* " + red("What is it? I can smell your lie, whelp."))
        npc(SOREBONES, red("No, no! 'Tis just that we need more ingredients fer enough te blanket the island!"))
        npc(SOREBONES, red("If ye'd just let us storm the granary we'd be able te take them monks out real easy like."))
        npc(SOREBONES, red("Why, that thing of yers could hammer the wall down..."))
        npc(MIGOR, "*Wheeze!* " + red("Silence! I will not be questioned by underlings!"))
        npc(MIGOR, "*Wheeze* " + red("If you or the others do not consider yourselves capable of carrying out Rabid Jack's orders, then perhaps you need to spend some time in 'The Box'!"))
        player("Rabid Jack! That name again...")
        line(blue("You peer back through the peep-hole."))
        npc(SOREBONES, "Please, no! Not 'The Box'!")
        npc(SOREBONES, "The sleeping gas will be ready as planned, Surgeon General. Those monks will be takin' a nap for a week when they get a whiff of it, and the experiments will not stand a chance.")
        npc(MIGOR, "*Wheeze* " + red("Excellent...the gas will leave the brain intact for the next stage."))
        npc(MIGOR, "*Wheeze* " + red("This time there will be no rebellion amongst the subjects."))
        npc(MIGOR, "*Wheeze* " + red("Rabid Jack will have his crew of enhanced zombies and I will have as many test subjects as I can vivisect!"))
        exec { player, _ -> Q.setStage(player, Q.SPIED) }
        npc(MIGOR, "*Wheeze* " + red("Hekhekhekhek!"))
        player("Sleeping gas! I have to tell the monks about this right now! I only hope I have time...")
    }
    companion object { const val SOREBONES = 5627 }
}

class GreatBrainRobberyListeners : InteractionListener {

    companion object {
        // People
        val TRANQUILITY = intArrayOf(5667, 5668, 5616, 5617)
        val GRANARY_ZOMBIES = intArrayOf(5669, 5670, 5671, 5672, 5623, 5624, 5625, 5626)
        val GRANARY_MONKS = intArrayOf(5608, 5609, 5610, 5611)
        val BRAINLESS = intArrayOf(5673, 5674, 5675, 5676, 5677, 5618, 5619, 5620, 5621, 5622)
        const val FENKENSTRAIN = 1670
        const val RUFUS = 1038
        const val SMITH = 3162

        // Harmony's objects (dump.json placements; wrappers' children from server/dumps/530/config/dump.loc)
        const val STATUE_PULL = 22353
        const val STATUE_HOLE = 22354
        const val ENTRANCE_LADDER = 22371     // 3784,9254: up to the statue
        const val ENTRANCE_STAIRS = 22365     // 3788,9254: down into the water
        const val WATER_STAIRS_WEST = 22367   // 3785,9254,1: up to the statue room
        const val BROKEN_STEPS = 22368        // 3829,9254,1 (wrapper 22370): Repair / Climb
        const val REPAIRED_STEPS = 22369
        const val EXIT_STAIRS = 22366         // 3827,9254: back down into the water
        const val EXIT_LADDER = 22372         // 3831,9254: up into the secret room
        const val SECRET_LADDER = 22164       // 3819,2843: down to the flooded tunnel
        const val PEEPHOLE = 22097
        const val GRANARY_DOWN = 22173
        const val GRANARY_UP = 22172
        const val LOCKER = 22298
        const val LOCKER_OPEN = 22299
        const val SHIP_LADDER_BOTTOM = 22274
        const val SHIP_LADDER_TOP = 22275
        val DOORS = intArrayOf(22113, 22114, 22115, 22116, 22117, 22118)
        const val DOOR_BARRED = 22113
        const val DOOR_KEG = 22115
        val FUSES = intArrayOf(22483, 22484)
        const val BOOKCASE = 30817
        const val CRATE_BUILD = 22457
        const val CRATE_BOTTOM = 22453
        const val CRATE_FILL = 22454
        const val CRATE_FULL = 22455
        const val CRATE_FENK = 22456

        val STATUE: Location = Location.create(3795, 2844, 0)
        val BY_STATUE: Location = Location.create(3797, 2844, 0)
        val ENTRANCE_ROOM: Location = Location.create(3786, 9254, 0)
        val WATER_WEST: Location = Location.create(3787, 9254, 1)
        val WATER_EAST: Location = Location.create(3828, 9254, 1)
        val EXIT_ROOM: Location = Location.create(3829, 9254, 0)
        val SECRET_ROOM: Location = Location.create(3818, 2844, 0)
        val BASEMENT: Location = Location.create(3788, 9226, 0)
        val GRANARY_TOP: Location = Location.create(3788, 2826, 0)
        val SHIP_DECK: Location = Location.create(3803, 2873, 1)
        val SHIP_HOLD: Location = Location.create(3803, 2873, 0)
        val DOOR: Location = Location.create(3805, 2844, 0)
        val OUTSIDE_DOOR: Location = Location.create(3804, 2844, 0)
        val INSIDE_DOOR: Location = Location.create(3806, 2844, 0)
        val BOOKCASE_TILE: Location = Location.create(3049, 3483, 0)
        val FENK_ROOM = ZoneBorders(3544, 3549, 3555, 3559, 2, false)
        val CRATE_TILE: Location = Location.create(3550, 3554, 2)

        val NAILS = intArrayOf(Items.BRONZE_NAILS_4819, Items.IRON_NAILS_4820, Items.STEEL_NAILS_1539, Items.MITHRIL_NAILS_4822, Items.ADAMANTITE_NAILS_4823, Items.RUNE_NAILS_4824)
        val BUILD_ANIM = Animation(3676)

        fun climb(player: Player, to: Location, up: Boolean) {
            player.animate(Animation(if (up) 828 else 827))
            lock(player, 2)
            runTask(player, 1) { teleport(player, to) }
        }

        /** Nails knocked in one at a time, some of them bending (the house's nail rule); false if they ran out first. */
        fun hammerIn(player: Player, nails: Int, then: () -> Unit) {
            val type = NailType.get(player, 1)
            if (type == null) { sendMessage(player, "You don't have enough nails left."); return }
            lock(player, 3)
            player.animate(BUILD_ANIM)
            var left = nails
            player.pulseManager.run(object : core.game.system.task.Pulse(2, player) {
                override fun pulse(): Boolean {
                    val nail = NailType.get(player, 1)
                    if (nail == null) { sendMessage(player, "You don't have enough nails left."); return true }
                    removeItem(player, Item(nail.itemId, 1))
                    if (nail.isBend) sendMessage(player, "You accidently bend a nail.") else left--
                    player.animate(BUILD_ANIM)
                    if (left > 0) return false
                    then()
                    return true
                }
            })
        }

        fun hasNails(player: Player, amount: Int) = NAILS.sumOf { amountInInventory(player, it) } >= amount
    }

    override fun defineListeners() {
        // ---- People ----
        on(TRANQUILITY, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.rockingout.RockingOut.answer(player, node as NPC)) return@on true // academy: Rocking Out (the letter for Frank)
            DialogueLabeller.open(player, TranquilityDialogue(), shown(player, node))
            return@on true
        }
        on(TRANQUILITY, IntType.NPC, "transport") { player, _ ->
            val stage = Q.stage(player)
            when {
                stage < Q.STARTED -> sendMessage(player, "Brother Tranquility has no reason to take you anywhere.")
                onHarmony(player) -> BrainTravel.toMos(player)
                else -> BrainTravel.toHarmony(player)
            }
            return@on true
        }
        on(GRANARY_ZOMBIES, IntType.NPC, "talk-to") { player, node ->
            val zombie = Q.vb(player, Q.VB_MONKS) == 0
            DialogueLabeller.open(player, GranaryMonkDialogue(zombie, node.location.z == 2), shown(player, node))
            return@on true
        }
        on(GRANARY_MONKS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GranaryMonkDialogue(false, false), node as NPC)
            return@on true
        }
        on(BRAINLESS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, BrainlessMonkDialogue(), shown(player, node))
            return@on true
        }
        on(FENKENSTRAIN, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            when {
                npc.location.y > 9000 -> DialogueLabeller.open(player, FenkHarmonyDialogue(), NPC(FENKENSTRAIN))
                Q.stage(player) == Q.FETCH_FENK && Q.vb(player, Q.VB_CRATE) < 5 -> DialogueLabeller.open(player, FenkCastleDialogue(), NPC(FENKENSTRAIN))
                else -> player.dialogueInterpreter.open(FENKENSTRAIN, npc)
            }
            return@on true
        }
        on(RUFUS, IntType.NPC, "talk-to") { player, node ->
            if (Q.stage(player) == Q.FETCH_FENK && Q.vb(player, Q.VB_FENK) >= 2) DialogueLabeller.open(player, RufusShipmentDialogue(), node as NPC)
            else player.dialogueInterpreter.open(RUFUS, node)
            return@on true
        }
        onUseWith(IntType.NPC, BrainItems.BROKEN_ANCHOR, SMITH) { player, _, with ->
            DialogueLabeller.open(player, SmithAnchorDialogue(), with as NPC)
            return@onUseWith true
        }
        on(MIGOR, IntType.NPC, "confront") { player, node ->
            if (!BarrelchestFight.inFight(player)) return@on true
            DialogueLabeller.open(player, MiGorDialogue(), node as NPC)
            return@on true
        }

        // ---- The statue and the flooded tunnel ----
        on(STATUE_PULL, IntType.SCENERY, "pull") { player, node ->
            lock(player, 4)
            player.animate(Animation(5860))
            Q.setVb(player, Q.VB_STATUE, 1)
            animateScenery(player, node as Scenery, 5861)
            runTask(player, 3) {
                Q.setVb(player, Q.VB_STATUE, 2)
                sendMessage(player, "You pull the statue, revealing the hole underneath...")
            }
            return@on true
        }
        on(STATUE_HOLE, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, ENTRANCE_ROOM, false)
            sendMessage(player, "You climb down into a dank, cramped cavern.")
            if (Q.wearingDivingGear(player) && Q.vb(player, Q.VB_FLOOD) == 0) {
                Q.setVb(player, Q.VB_FLOOD, 1)
                runTask(player, 2) { sendDoubleItemDialogue(player, BrainItems.APPARATUS, BrainItems.FISHBOWL, "It seems this area is flooded. Good job you have your diving equipment!") }
            }
            return@on true
        }
        on(ENTRANCE_LADDER, IntType.SCENERY, "climb") { player, _ ->
            climb(player, BY_STATUE, true)
            return@on true
        }
        on(intArrayOf(ENTRANCE_STAIRS, EXIT_STAIRS), IntType.SCENERY, "descend") { player, node ->
            if (!Q.wearingDivingGear(player)) {
                sendMessage(player, "You cannot go diving without your diving helmet and diving apparatus!")
                return@on true
            }
            if (player.familiarManager.hasFamiliar() || player.familiarManager.hasPet()) {
                sendMessage(player, "You cannot take your follower diving with you.")
                return@on true
            }
            teleport(player, if (node.id == ENTRANCE_STAIRS) WATER_WEST else WATER_EAST)
            return@on true
        }
        on(WATER_STAIRS_WEST, IntType.SCENERY, "climb") { player, _ ->
            teleport(player, ENTRANCE_ROOM)
            return@on true
        }
        on(BROKEN_STEPS, IntType.SCENERY, "repair") { player, _ ->
            if (!inInventory(player, Items.HAMMER_2347) || !hasNails(player, 10) || amountInInventory(player, Items.PLANK_960) < 4) {
                sendMessage(player, "You need a hammer, 10 nails and 4 normal planks to repair the broken stairs.")
                return@on true
            }
            hammerIn(player, 10) {
                if (removeItem(player, Item(Items.PLANK_960, 4))) {
                    Q.setVb(player, Q.VB_STEPS, 1)
                    sendMessage(player, "You repair the steps.")
                }
            }
            return@on true
        }
        on(BROKEN_STEPS, IntType.SCENERY, "climb") { player, _ ->
            sendMessage(player, "You cannot climb these until you have repaired them.")
            return@on true
        }
        on(REPAIRED_STEPS, IntType.SCENERY, "climb") { player, _ ->
            teleport(player, EXIT_ROOM)
            return@on true
        }
        on(EXIT_LADDER, IntType.SCENERY, "climb") { player, _ ->
            climb(player, SECRET_ROOM, true)
            return@on true
        }
        on(SECRET_LADDER, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, EXIT_ROOM, false)
            return@on true
        }
        on(PEEPHOLE, IntType.SCENERY, "peer-through") { player, _ ->
            if (Q.stage(player) == Q.STARTED && player.location.x > 3816) DialogueLabeller.open(player, PeepholeDialogue(), NPC(MIGOR))
            else sendMessage(player, "You do not think there will be anything interesting to see through that.")
            return@on true
        }
        // "If you remove that, how will you get back to the other side of the flooded tunnel?"
        for (gear in intArrayOf(BrainItems.FISHBOWL, BrainItems.APPARATUS)) onUnequip(gear) { player, _ ->
            if (BrainZones.pastTheWater(player)) {
                sendMessage(player, "If you remove that, how will you get back to the other side of the flooded tunnel?")
                return@onUnequip false
            }
            return@onUnequip true
        }

        // ---- The granary ----
        on(GRANARY_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, BASEMENT, false)
            return@on true
        }
        on(GRANARY_UP, IntType.SCENERY, "climb-up") { player, _ ->
            climb(player, GRANARY_TOP, true)
            return@on true
        }

        // ---- The prayer book ----
        on(BOOKCASE, IntType.SCENERY, "search") { player, node ->
            if (node.location != BOOKCASE_TILE || Q.stage(player) < Q.GET_BOOK) {
                sendMessage(player, "You search the books...")
                sendMessage(player, "You find nothing to interest you.")
                return@on true
            }
            if (inInventory(player, BrainItems.PRAYER_BOOK)) {
                sendMessage(player, "You find a gap in the shelves where the book of prayers would go.")
                sendMessage(player, "As it is in your backpack you know that it is unlikely to be hidden on the shelf again.")
                return@on true
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "You don't have enough inventory space.")
                return@on true
            }
            addItem(player, BrainItems.PRAYER_BOOK)
            sendMessage(player, "You have found the book of prayers!")
            return@on true
        }
        on(BrainItems.PRAYER_BOOK, IntType.ITEM, "read") { player, _ ->
            Q.setVb(player, Q.VB_READ, 1)
            sendDialogue(player, "The book details a prayer to Saradomin for aid against poisons. The caster must wear a blessed symbol of Saradomin or the prayer will fail.")
            return@on true
        }
        on(BrainItems.PRAYER_BOOK, IntType.ITEM, "recite-prayer") { player, _ ->
            recite(player)
            return@on true
        }

        // ---- The crate in Fenkenstrain's tower ----
        on(CRATE_BUILD, IntType.SCENERY, "build") { player, _ ->
            if (!inInventory(player, Items.HAMMER_2347) || !hasNails(player, 20) || amountInInventory(player, BrainItems.CRATE_PART) < 6) {
                sendMessage(player, "You need a hammer, 20 nails and all 6 parts of the crate that Rufus gave you before you can do that.")
                return@on true
            }
            hammerIn(player, 20) {
                if (removeItem(player, Item(BrainItems.CRATE_PART, 6))) {
                    Q.setVb(player, Q.VB_CRATE, 2)
                    sendMessage(player, "You build the crate.")
                }
            }
            return@on true
        }
        on(CRATE_BOTTOM, IntType.SCENERY, "add-bottom") { player, _ ->
            if (!inInventory(player, Items.HAMMER_2347) || !hasNails(player, 8) || amountInInventory(player, Items.PLANK_960) < 4) {
                sendMessage(player, "You need a hammer, 8 nails and 4 normal planks to construct the false bottom of the crate.")
                return@on true
            }
            hammerIn(player, 8) {
                if (removeItem(player, Item(Items.PLANK_960, 4))) {
                    Q.setVb(player, Q.VB_CRATE, 3)
                    sendMessage(player, "You build a false bottom into the crate.")
                }
            }
            return@on true
        }
        on(CRATE_FILL, IntType.SCENERY, "fill") { player, _ ->
            fillCrate(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(BrainItems.WOODEN_CAT, BrainItems.WOODEN_CAT + 1), CRATE_FILL) { player, _, _ ->
            fillCrate(player)
            return@onUseWith true
        }
        on(BrainItems.WOLF_WHISTLE, IntType.ITEM, "blow") { player, _ ->
            when {
                inEquipment(player, BrainItems.FISHBOWL) -> sendMessage(player, "You should take your diving helmet off before you try to blow the whistle.")
                !BrainItems.wearingCharos(player) -> sendMessage(player, "You will have a hard time convincing Rufus that these cats are real if you are not wearing the Ring of Charos.")
                Q.vb(player, Q.VB_CRATE) != 4 || !inBorders(player, FENK_ROOM) -> {
                    player.animate(Animation(5863))
                    playAudio(player, 1156)
                }
                else -> WhistleCutscene(player).start()
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, BrainItems.SHIPPING_ORDER, CRATE_FENK) { player, _, _ ->
            if (!removeItem(player, Item(BrainItems.SHIPPING_ORDER))) return@onUseWith true
            Q.setVb(player, Q.VB_CRATE, 6)
            Q.setVb(player, Q.VB_HARMLESS_CRATE, 1)
            Q.setStage(player, Q.FENK_ARRIVED)
            sendMessage(player, "You paste the shipping order to the crate and it vanishes!")
            sendPlayerDialogue(player, "It teleported...but didn't he say he was allergic...")
            runTask(player, 1) { DialogueLabeller.open(player, AllergicDialogue(), NPC(FENKENSTRAIN)) }
            return@onUseWith true
        }

        // ---- The ship: fuse, keg and tinderbox ----
        on(LOCKER, IntType.SCENERY, "open") { player, node ->
            replaceScenery(node as Scenery, LOCKER_OPEN, 50)
            return@on true
        }
        on(LOCKER_OPEN, IntType.SCENERY, "close") { player, node ->
            replaceScenery(node as Scenery, LOCKER, -1)
            return@on true
        }
        on(LOCKER_OPEN, IntType.SCENERY, "search") { player, _ ->
            when {
                Q.stage(player) !in Q.GET_TOOLS until Q.OPERATED || Q.vb(player, Q.VB_BARREL) >= 3 -> sendMessage(player, "You do not need some fuse from there right now.")
                inInventory(player, BrainItems.FUSE) -> sendMessage(player, "You already have some fuse. You do not need any more.")
                freeSlots(player) < 1 -> sendMessage(player, "You do not have enough free inventory space to take any fuse.")
                else -> { addItem(player, BrainItems.FUSE); sendMessage(player, "You take some fuse.") }
            }
            return@on true
        }
        on(SHIP_LADDER_BOTTOM, IntType.SCENERY, "climb") { player, _ ->
            climb(player, SHIP_DECK, true)
            return@on true
        }
        on(SHIP_LADDER_TOP, IntType.SCENERY, "climb") { player, _ ->
            climb(player, SHIP_HOLD, false)
            return@on true
        }

        // ---- The monastery's front door ----
        on(DOORS, IntType.SCENERY, "open") { player, _ ->
            frontDoor(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, BrainItems.KEG, DOOR_BARRED) { player, _, _ ->
            if (Q.vb(player, Q.VB_BARREL) == 1 && removeItem(player, Item(BrainItems.KEG))) {
                Q.setVb(player, Q.VB_BARREL, 2)
                sendMessage(player, "You wedge the keg of gunpowder against the door.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, BrainItems.FUSE, DOOR_KEG) { player, _, _ ->
            if (player.location.x > DOOR.x || player.location.getDistance(DOOR) > 2) {
                sendMessage(player, "I should put the keg where I want to detonate it before I attach the fuse.")
                return@onUseWith true
            }
            if (removeItem(player, Item(BrainItems.FUSE))) {
                playAudio(player, 1423)
                Q.setVb(player, Q.VB_BARREL, 3)
                Q.setVb(player, Q.VB_FUSE_1, 1)
                Q.setVb(player, Q.VB_FUSE_2, 1)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, BrainItems.FUSE, DOOR_BARRED) { player, _, _ ->
            sendMessage(player, "I should put the keg where I want to detonate it before I attach the fuse.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, *FUSES) { player, _, _ ->
            if (Q.vb(player, Q.VB_BARREL) == 3) lightFuse(player)
            return@onUseWith true
        }
    }

    private fun shown(player: Player, node: Node): NPC {
        val npc = node as NPC
        return NPC(npc.getShownNPC(player).id).also { it.location = npc.location }
    }

    /** Recite-prayer: on Harmony with the gas out it wards the granary; anywhere else it is the prayer book's poison cure. */
    private fun recite(player: Player) {
        if (Q.vb(player, Q.VB_READ) == 0) { sendMessage(player, "You will need to read the book first."); return }
        if (!inEquipment(player, BrainItems.HOLY_SYMBOL)) { sendMessage(player, "You need to be wearing a blessed symbol of Saradomin for the prayer to work."); return }
        player.animate(Animation(BrainTravel.PRAY))
        if (Q.stage(player) == Q.GASSED && inBorders(player, Q.GRANARY)) {
            sendMessage(player, "You recite the prayer and the monks chant along with you.")
            sendMessage(player, "The smell of gas vanishes; the granary has been warded against the knockout effect.")
            Q.setStage(player, Q.WARDED)
            return
        }
        if (!isPoisoned(player)) {
            sendMessage(player, "You recite the prayer even though you are unpoisoned.")
            return
        }
        val points = player.skills.prayerPoints
        if (points < 1) { sendMessage(player, "You recite the prayer even though you have no prayer points."); return }
        sendMessage(player, "You recite the prayer...")
        // 2009: "Sometimes the poison will only be partially healed": the cure costs prayer points, and a short purse cures less
        val cost = minOf(points, 10.0)
        player.skills.decrementPrayerPoints(cost)
        if (cost >= 10.0 || RandomFunction.random(10) < cost) {
            curePoison(player)
            sendMessage(player, "...and the power of Saradomin cures you of poison.")
        }
    }

    private fun fillCrate(player: Player) {
        val have = amountInInventory(player, BrainItems.WOODEN_CAT)
        if (have <= 0) { sendMessage(player, "Nothing interesting happens."); return }
        val inCrate = Q.vb(player, Q.VB_CATS)
        val add = minOf(have, Q.CATS_NEEDED - inCrate)
        if (add <= 0 || !removeItem(player, Item(BrainItems.WOODEN_CAT, add))) return
        val now = inCrate + add
        Q.setVb(player, Q.VB_CATS, now)
        if (now >= Q.CATS_NEEDED) {
            Q.setVb(player, Q.VB_CRATE, 4)
            sendMessage(player, "You fill the crate with fake cats.")
        } else {
            sendMessage(player, "You add a few fake cats to the crate, but not enough to cover the false bottom.")
            sendMessage(player, "You think ${Q.CATS_NEEDED - now} more will cover it.")
        }
    }

    private fun frontDoor(player: Player) {
        val stage = Q.stage(player)
        val barrel = Q.vb(player, Q.VB_BARREL)
        when {
            BarrelchestFight.inFight(player) -> BarrelchestFight.leave(player)
            barrel < 5 -> sendMessage(player, "You cannot go in there now; it would probably give away the monks' plan.")
            (stage == Q.CONFRONT || (stage == Q.BARRELCHEST_DEAD && !BrainItems.ownsAnchor(player))) && player.location.x < DOOR.x -> BarrelchestFight.enter(player)
            else -> {
                sendMessage(player, "You can't open these doors any further without destroying the front of the building.")
                sendMessage(player, "However, you can walking through the hole quite easily.")
                teleport(player, if (player.location.x < DOOR.x) INSIDE_DOOR else OUTSIDE_DOOR)
            }
        }
    }

    private fun lightFuse(player: Player) {
        sendMessage(player, "You light the fuse...")
        Q.setVb(player, Q.VB_FUSE_1, 2)
        Q.setVb(player, Q.VB_FUSE_2, 2)
        playAudio(player, 1488)
        lock(player, 6)
        forceWalk(player, Location.create(3800, 2844, 0), "smart")
        runTask(player, 4) {
            Q.setVb(player, Q.VB_FUSE_1, 0)
            Q.setVb(player, Q.VB_FUSE_2, 0)
            Q.setVb(player, Q.VB_BARREL, 4)
            playAudio(player, 1487)
            getScenery(DOOR)?.let { animateScenery(player, it, 5902) }
            player.packetDispatch.sendPositionedGraphics(Graphics(1028), DOOR)
            runTask(player, 2) {
                Q.setVb(player, Q.VB_BARREL, 5)
                Q.setStage(player, Q.DOOR_BLOWN)
            }
        }
    }
}

class AllergicDialogue : DialogueLabeller() {
    override fun addConversation() {
        player(core.game.dialogue.ChatAnim.WORRIED, "Oh dear, I do hope the doctor's reaction is not too violent.")
    }
}

/**
 * Harmony's zones: the gas outside the granary, the water overlay and the far side of the flooded tunnel, the ship's
 * keg and tinderbox (taken only when the doors need blowing), and gunpowder left behind on teleporting.
 */
@Initializable
class BrainZones : MapZone("Harmony Island", true), Plugin<Any> {
    companion object {
        val WATER = ZoneBorders(3777, 9242, 3835, 9267, 1, false)
        val TUNNEL_EXIT = ZoneBorders(3822, 9251, 3833, 9258, 0, false)
        val SECRET_ROOM = ZoneBorders(3817, 2842, 3821, 2846, 0, false)
        val KEG_TILE: Location = Location.create(3806, 2874, 1)
        val TINDERBOX_TILE: Location = Location.create(3806, 2872, 1)
        fun pastTheWater(player: Player) = WATER.insideBorder(player) || TUNNEL_EXIT.insideBorder(player) || SECRET_ROOM.insideBorder(player)
    }

    override fun newInstance(arg: Any?): Plugin<Any> {
        ZoneBuilder.configure(this)
        return this
    }
    override fun fireEvent(identifier: String?, vararg args: Any?): Any? = null

    override fun configure() {
        register(ZoneBorders(3771, 2813, 3840, 2881))
        register(ZoneBorders(3776, 9216, 3839, 9279))
    }

    override fun enter(e: Entity): Boolean {
        if (e is Player) check(e)
        return true
    }
    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player && !logout) e.interfaceManager.closeOverlay()
        return true
    }
    override fun locationUpdate(e: Entity, last: Location) {
        if (e is Player) check(e)
    }

    private fun check(player: Player) {
        val inWater = WATER.insideBorder(player)
        if (inWater && !getAttribute(player, "brain:water", false)) {
            setAttribute(player, "brain:water", true)
            player.interfaceManager.openOverlay(Component(BrainTravel.WATER_OVERLAY))
        } else if (!inWater && getAttribute(player, "brain:water", false)) {
            removeAttribute(player, "brain:water")
            player.interfaceManager.closeOverlay()
        }
        val surface = player.location.y < 3000
        if (surface && Q.gassed(player) && !Q.GRANARY.insideBorder(player) && !Q.wearingDivingGear(player)) BrainTravel.collapse(player)
    }

    override fun interact(e: Entity, target: Node, option: Option): Boolean {
        val player = e as? Player ?: return false
        if (target !is GroundItem || !option.name.equals("take", true)) return false
        val keg = target.id == BrainItems.DECK_KEG
        val tinder = target.id == Items.TINDERBOX_590 && target.location == TINDERBOX_TILE
        if (!keg && !tinder) return false
        val needed = Q.stage(player) in Q.GET_TOOLS until Q.DOOR_BLOWN && Q.vb(player, Q.VB_BARREL) < 4
        when {
            !needed -> sendMessage(player, "You do not need one of those at the moment.")
            keg && (inInventory(player, BrainItems.KEG) || Q.vb(player, Q.VB_BARREL) >= 2) -> sendMessage(player, "You already have a barrel of gunpowder. You do not need another.")
            freeSlots(player) < 1 -> sendMessage(player, "You do not have enough free inventory space to take that.")
            keg -> addItem(player, BrainItems.KEG)
            else -> addItem(player, Items.TINDERBOX_590)
        }
        return true
    }

    override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
        if (e is Player) BrainTravel.dropTheGunpowder(e)
        return true
    }
}
