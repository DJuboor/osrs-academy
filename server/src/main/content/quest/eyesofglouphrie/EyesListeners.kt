package content.quest.eyesofglouphrie

import content.data.Quests
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ASSESS_DAMAGE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ATTR_BOWL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ATTR_MACHINE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.ATTR_SAW
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.BOWL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.BRIMSTAIL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CAVE_ENTRANCE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CAVE_EXITS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.COMPLETE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CREATURES
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CRYSTAL_SAW
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.CRYSTAL_SEED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.EXCHANGER
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.EXCHANGER_BROKEN
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.EXCHANGER_USE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.FRONT
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.FRONT_BROKEN
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.FRONT_LOCKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.FRONT_OPERATE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GOT_DISCS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GROUND_MUD
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.INSIDE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.INSPECTED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.LOOKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.MACHINE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.MACHINE_BROKEN
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.MAGIC_GLUE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.OPERATIONAL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.OUTSIDE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.PANEL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.PLANT
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.REPAIRED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.SABOTAGED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.STARTED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.UNLOCKED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable
import org.rs09.consts.Items

/** Brimstail's cave and Oaknock's workshop: the people, the machine, the glue, the bowl and the crystal saw. */
class EyesListeners : InteractionListener {

    companion object {
        /** The workshop's table-top bowl of drips (the "Take-bowl" table). */
        const val TABLE = 17235
        /** The workshop is region 9625; the other placed machine panel (2009, 5538) is not this quest's. */
        const val WORKSHOP_REGION = 9625
        const val REPAIR_ANIM = 3676
        /** Where the singing bowl (2388,9813) is used from: the rim east of its pit, which the cave's floor reaches. */
        val BOWL_RIM: Location = Location.create(2391, 9813, 0)

        /** The last disc goes in and the machine's glamour washes over the cave: Izzie stops being cute. */
        fun reveal(player: Player) {
            val brimstail = findLocalNPC(player, BRIMSTAIL)
            val cam = core.api.utils.PlayerCamera(player)
            val izzie = EyesOfGlouphrie.CREATURE_TILES[0]
            cam.panTo(izzie.x - 4, izzie.y - 4, 400, 100)
            cam.rotateTo(izzie.x, izzie.y, 150, 100)
            if (brimstail == null) {
                cam.reset()
                return
            }
            DialogueLabeller.open(player, RevealDialogue(), brimstail)
        }

        fun lookedAround(player: Player) {
            if (stage(player) == STARTED && getAttribute(player, ATTR_BOWL, false) && getAttribute(player, ATTR_MACHINE, false))
                EyesOfGlouphrie.setStage(player, LOOKED)
            EyesOfGlouphrie.refresh(player)
        }

        /** Repairing (or first looking at the damage to) the machine, the lock or the exchanger: all one job. */
        fun repair(player: Player): Boolean {
            when (val s = stage(player)) {
                SABOTAGED, ASSESS_DAMAGE -> {
                    sendDialogueLines(player, *boxes("You look at the damage done.   There are two main wooden parts that need to be repaired. It looks as if you'll need two types of wood; maple and oak, to complete the repairs. It also looks as if everything was stuck together by some sort of resin based glue that smells of pine, and contains flecks of grey powder that glint and sparkle in a magical way.")[0])
                    player.dialogueInterpreter.addAction { p, _ ->
                        sendDialogueLines(p, *boxes("You think that you'll need some skill in construction (level 5) and the standard construction tools to repair the machine.")[0])
                    }
                    EyesOfGlouphrie.setStage(player, INSPECTED)
                }
                INSPECTED -> {
                    val missing = when {
                        !inInventory(player, MAGIC_GLUE) -> "You need something to stick all the bits together."
                        !inInventory(player, Items.OAK_LOGS_1521) -> "You need some oak logs to repair this."
                        !inInventory(player, Items.MAPLE_LOGS_1517) -> "You need some maple logs to repair this."
                        !inInventory(player, Items.SAW_8794) && !inInventory(player, CRYSTAL_SAW) -> "You need a saw to repair this machine."
                        !inInventory(player, Items.HAMMER_2347) -> "You need a hammer to repair this machine."
                        getStatLevel(player, Skills.CONSTRUCTION) < 5 -> "You need a Construction level of 5 to repair this machine."
                        else -> null
                    }
                    if (missing != null) {
                        sendMessage(player, missing)
                        return true
                    }
                    lock(player, 4)
                    player.animate(Animation(REPAIR_ANIM))
                    sendMessage(player, "You start repairing the machine.")
                    runTask(player, 3) {
                        if (stage(player) != INSPECTED) return@runTask
                        if (!removeItem(player, MAGIC_GLUE) || !removeItem(player, Items.OAK_LOGS_1521) || !removeItem(player, Items.MAPLE_LOGS_1517)) return@runTask
                        addItemOrDrop(player, Items.BUCKET_1925)
                        EyesOfGlouphrie.setStage(player, REPAIRED)
                        sendMessage(player, "You've fixed it! It seems to be working now, though it does appear to be locked.")
                    }
                }
                else -> if (s >= REPAIRED) sendMessage(player, "The machine doesn't need repairing.") else return false
            }
            return true
        }
    }

    override fun defineListeners() {
        // ---- Brimstail -----------------------------------------------------------------------------------------
        on(BRIMSTAIL, IntType.NPC, "talk-to") { player, npc ->
            DialogueLabeller.open(player, BrimstailDialogue(), npc as core.game.node.entity.npc.NPC)
            return@on true
        }
        on(BRIMSTAIL, IntType.NPC, "teleport") { player, npc ->
            if (!isQuestComplete(player, Quests.RUNE_MYSTERIES)) {
                sendMessage(player, "You need to have completed the Rune Mysteries Quest to use this feature.")
                return@on true
            }
            content.travel.EssenceTeleport.teleport(npc as core.game.node.entity.npc.NPC, player)
            return@on true
        }

        // ---- the way in and out ----------------------------------------------------------------------------------
        on(CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            player.animate(Animation(827))
            teleport(player, INSIDE)
            return@on true
        }
        on(CAVE_EXITS, IntType.SCENERY, "exit") { player, _ ->
            teleport(player, OUTSIDE)
            return@on true
        }

        // ---- the workshop ----------------------------------------------------------------------------------------
        // the bowl sits in a pit the map gives no way into: it is used from the pit's east rim
        setDest(IntType.SCENERY, BOWL) { _, _ -> BOWL_RIM }
        on(BOWL, IntType.SCENERY, "inspect") { player, _ ->
            sendDialogueLines(player, *boxes("This is a beautiful and elegant looking crystal bowl. It is clearly of elvish origin, and reminds you of a large crystal drinking glass. Every now and then you're sure you can hear the bowl resonate with sounds echoing around the cave, giving off a keening noise that makes you think for a moment that it's calling home.")[0])
            if (stage(player) == STARTED) {
                setAttribute(player, ATTR_BOWL, true)
                lookedAround(player)
            }
            return@on true
        }
        on(BOWL, IntType.SCENERY, "sing-glass") { player, _ ->
            singSaw(player)
            return@on true
        }
        on(BOWL, IntType.SCENERY, "revert-crystal") { player, _ ->
            if (!inInventory(player, CRYSTAL_SAW)) {
                sendMessage(player, "You have nothing for the bowl to sing back into a seed.")
                return@on true
            }
            if (removeItem(player, CRYSTAL_SAW)) {
                addItemOrDrop(player, CRYSTAL_SEED)
                sendMessage(player, "The bowl's song unwinds the saw back into a small crystal seed.")
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, CRYSTAL_SEED, BOWL) { player, _, _ ->
            singSaw(player)
            return@onUseWith true
        }
        on(TABLE, IntType.SCENERY, "take-bowl") { player, _ ->
            sendDialogue(player, "You reach over to pick up the bowl of water...")
            player.dialogueInterpreter.addAction { p, _ ->
                sendNPCDialogue(p, BRIMSTAIL, "Hey! Leave the bowl alone. Where would all the drips go? All over my books that's where.")
            }
            return@on true
        }
        on(PLANT, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "Gronda Gronda!")
            return@on true
        }
        on(PANEL, IntType.SCENERY, "look-at") { player, node ->
            if (node.location.regionId != WORKSHOP_REGION) return@on false
            sendMessage(player, "The picture has 7 columns that are: red, orange, yellow, green, blue, indigo and violet. The number of boxes in each column goes up progressively from red to violet. Maybe it's a clue.")
            sendDialogueLines(player, *boxes("The panel shows a diagram of boxes stacked on top of each other. The stacks are split into seven columns, with each column being taller than the previous. Each column is also a different colour. From left to right, the colours are: red, orange, yellow, green, blue, indigo and violet.")[0])
            return@on true
        }

        // ---- Oaknock's machine: the lock, the open front, the exchanger and the body ----------------------------
        on(FRONT_LOCKED, IntType.SCENERY, "unlock") { player, _ ->
            val s = stage(player)
            when {
                s >= REPAIRED && s < UNLOCKED -> OaknockMachine.open(player, OaknockMachine.LOCK)
                s == STARTED && !getAttribute(player, ATTR_MACHINE, false) -> {
                    sendDialogueLines(player, *boxes("You look at the machine. It's an impressive piece of work, though it looks like it was made using a strange combination of materials. There seem to be two parts with apparently differing functions. It is made from maple and oak wood with crystal all stuck together with a strange glue. You have no idea how it works or what it does.")[0])
                    setAttribute(player, ATTR_MACHINE, true)
                    lookedAround(player)
                }
                else -> sendMessage(player, "You still have no idea what this machine does or how to use it.")
            }
            return@on true
        }
        on(intArrayOf(FRONT_BROKEN, MACHINE_BROKEN, EXCHANGER_BROKEN), IntType.SCENERY, "repair") { player, _ ->
            return@on repair(player)
        }
        onUseWith(IntType.SCENERY, MAGIC_GLUE, MACHINE, FRONT, EXCHANGER) { player, _, _ ->
            return@onUseWith repair(player)
        }
        on(FRONT_OPERATE, IntType.SCENERY, "operate") { player, _ ->
            when {
                stage(player) >= OPERATIONAL -> sendMessage(player, "The machine is now working, you don't need to do anything to it any more.")
                stage(player) == UNLOCKED -> OaknockMachine.open(player, OaknockMachine.OPERATE)
                else -> sendMessage(player, "You still have no idea what this machine does or how to use it.")
            }
            return@on true
        }
        on(EXCHANGER_USE, IntType.SCENERY, "use") { player, _ ->
            val s = stage(player)
            when {
                s >= REPAIRED && s < OPERATIONAL -> OaknockMachine.open(player, OaknockMachine.EXCHANGER)
                s >= OPERATIONAL -> sendMessage(player, "The machine is now working, you don't need to do anything to it any more.")
                else -> sendMessage(player, "You still have no idea what this machine does or how to use it.")
            }
            return@on true
        }

        // ---- the glue (a pestle and mortar grinds the mud rune in herblore's GrindingItem) ---------------------------
        onUseWith(IntType.ITEM, GROUND_MUD, Items.BUCKET_OF_SAP_4687) { player, _, _ ->
            if (removeItem(player, GROUND_MUD) && removeItem(player, Items.BUCKET_OF_SAP_4687)) {
                addItemOrDrop(player, MAGIC_GLUE)
                sendMessage(player, "You mix the mud rune powder into the tree sap. It looks sticky.")
            }
            return@onUseWith true
        }

        // ---- the crystal saw -----------------------------------------------------------------------------------------
        on(CRYSTAL_SAW, IntType.ITEM, "check-charges") { player, _ ->
            val n = getAttribute(player, ATTR_SAW, 0)
            sendMessage(player, "Your crystal saw has $n charge${if (n == 1) "" else "s"} left.")
            return@on true
        }
    }

    private fun singSaw(player: Player) {
        if (stage(player) < COMPLETE || !inInventory(player, CRYSTAL_SEED)) {
            sendMessage(player, "You sing to the bowl, but nothing happens.")
            return
        }
        if (removeItem(player, CRYSTAL_SEED)) {
            addItemOrDrop(player, CRYSTAL_SAW)
            setAttribute(player, ATTR_SAW, CrystalSaw.CHARGES)
            EyesOfGlouphrie.refresh(player)
            sendMessage(player, "The bowl sings, and the small crystal seed grows into a crystal saw.")
        }
    }
}

/** The machine runs: Izzie shows his true face (the transcript's "Unlocking the machine"). */
class RevealDialogue : EyesDialogue() {
    override fun addConversation() {
        player("Huzzah! It's working!")
        say(BRIMSTAIL, "Well done ${player?.username ?: ""}! I knew you'd work it out. I'll make a mage out of you yet...")
        say(BRIMSTAIL, "Wait... What's happening... Eek!")
        exec { p, _ -> EyesOfGlouphrie.refresh(p) }
        player("What on earth!?")
        say(BRIMSTAIL, "Izzie! No! There's something very wrong going on here...")
        exec { p, _ -> core.api.utils.PlayerCamera(p).reset() }
    }
}

/**
 * The crystal saw: a saw that counts as one, and builds as if Construction were three levels higher, for anything a
 * saw builds. Each build that needed the three levels spends a charge; out of charges it is a seed again.
 */
object CrystalSaw {
    const val CHARGES = 28
    const val BONUS = 3

    private fun charged(player: Player) = inInventory(player, CRYSTAL_SAW) && getAttribute(player, ATTR_SAW, 0) > 0

    /** The levels the crystal saw adds for something built with [tools]. */
    fun bonus(player: Player, tools: IntArray): Int = if (Items.SAW_8794 in tools && charged(player)) BONUS else 0

    /** Whether the crystal saw stands in for [tool]. */
    fun stands(player: Player, tool: Int) = tool == Items.SAW_8794 && inInventory(player, CRYSTAL_SAW)

    /** Spends a charge when a build of [level] needed the saw's levels. */
    fun spend(player: Player, tools: IntArray, level: Int) {
        if (bonus(player, tools) == 0 || getDynLevel(player, Skills.CONSTRUCTION) >= level) return
        val left = getAttribute(player, ATTR_SAW, 0) - 1
        setAttribute(player, ATTR_SAW, left.coerceAtLeast(0))
        if (left <= 0 && removeItem(player, CRYSTAL_SAW)) {
            addItemOrDrop(player, CRYSTAL_SEED)
            sendMessage(player, "Your crystal saw has run out of charges and reverts to a small crystal seed.")
        }
        EyesOfGlouphrie.refresh(player)
    }
}

/** The six spies: one hitpoint each, counted for the player who kills them. */
@Initializable
class EvilCreatureNPC(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = EvilCreatureNPC(id, location)

    override fun getIds(): IntArray = CREATURES

    override fun init() {
        super.init()
        skills.setStaticLevel(Skills.HITPOINTS, 1)
        skills.setLevel(Skills.HITPOINTS, 1)
        skills.lifepoints = 1
    }

    override fun finalizeDeath(killer: Entity?) {
        if (killer is Player) EyesOfGlouphrie.creatureKilled(killer, CREATURES.indexOf(id))
        super.finalizeDeath(killer)
    }
}
