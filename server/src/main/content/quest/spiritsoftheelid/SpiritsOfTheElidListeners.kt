package content.quest.spiritsoftheelid

import content.data.Quests
import content.data.skill.SkillingTool
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.BALLAD
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.BALLAD_ITEM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.CHANNELS
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.CREVICE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.DEAL
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.HAVE_KEY
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.IN_CAVES
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.KEY
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.ROBE_BOTTOM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.ROBE_TOP
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.SHOES
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.SOLE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.STATUETTE
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.STATUETTE_ITEM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.TORN_BOTTOM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.TORN_TOP
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_BLACK_GOLEM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_GREY_GOLEM
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_MINING_CHANNEL
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_RANGING_CHANNEL
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_THIEVING_CHANNEL
import content.quest.spiritsoftheelid.SpiritsOfTheElid.Companion.VB_WHITE_GOLEM
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.equipment.RangeWeapon
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.plugin.Initializable

/**
 * Spirits of the Elid's objects, items and people: the shrine's cupboard and the robes, the ballad, the root over the
 * waterfall, the robed doors, the three golem doors and their channels, the target, the lake doors, the crevice and its
 * rope, the shoes and the sole, and the statuette's plinth. Ids are this cache's, each confirmed against its tile in
 * server/target/knowledge/dump.json; the cache's multilocs give the channel and plinth children.
 */
class SpiritsOfTheElidListeners : InteractionListener {

    companion object {
        const val GENIE = 3022
        const val NIRRIE = 3023
        const val TIRRIE = 3024
        const val HALLAK = 3025
        const val BLACK_GOLEM = 3026
        const val WHITE_GOLEM = 3027
        const val GREY_GOLEM = 3028
        const val USI = 3031
        const val NKUKU = 3032
        const val GARAI = 3033
        val HMZ = intArrayOf(3034, 3035, 3036) // Habibah, Meskhenet, Zahra
        const val AWUSAH = 3040
        const val SHIRATTI = 3044
        /** The target in the black golem's room as it stands (3049 is its varbit wrapper, 3048 its fallen form). */
        const val TARGET = 3047

        const val CUPBOARD_SHUT = 10382
        const val CUPBOARD_OPEN = 10383
        const val ROBE_CUPBOARD_SHUT = 10384
        const val ROBE_CUPBOARD_OPEN = 10385
        const val ROOT = 6382
        const val CAVE_EXIT = 10417
        val ROBE_DOORS = intArrayOf(10427, 10429)
        val LAKE_DOORS = intArrayOf(10423, 10425)
        const val BLACK_DOOR = 10419
        const val WHITE_DOOR = 10420
        const val GREY_DOOR = 10421
        /** Children of the multilocs 10399 (white room) and 10396 (grey room) while blocked. */
        const val SPIKE_CHANNEL = 10407
        const val ROCK_CHANNEL = 10405
        const val CREVICE_ENTRY = 10416
        const val CREVICE_ROPE = 10434
        /** The empty plinth, child of 10389 below stage 60. */
        const val PLINTH = 10438

        const val ROPE = 954
        const val NEEDLE = 1733
        const val THREAD = 1734
        val KNIVES = intArrayOf(946, 5605)

        val CAVE_LANDING: Location = Location.create(3349, 9536, 0)
        val WATERFALL: Location = Location.create(3371, 3129, 0)
        val CREVICE_LANDING: Location = Location.create(3374, 9305, 0)
        val CREVICE_TOP: Location = Location.create(3375, 2904, 0)

        /** The quest helper's rooms, door tile included (each door is on its room's edge). */
        val WHITE_ROOM = ZoneBorders(3360, 9535, 3369, 9542)
        val GREY_ROOM = ZoneBorders(3374, 9543, 3381, 9550)
        val BLACK_ROOM = ZoneBorders(3372, 9553, 3380, 9561)
        /** Awusah's house: he will not see his shoes cut inside it (helper's "outside" is west of x 3435). */
        val AWUSAH_HOUSE = ZoneBorders(3436, 2906, 3450, 2920)

        const val ATTR_CREVICE_ROPE = "/save:elid:crevice-rope"

        enum class Golem(val npc: Int, val door: Int, val room: ZoneBorders, val beaten: Int, val channel: Int, val weakness: Int) {
            WHITE(WHITE_GOLEM, WHITE_DOOR, WHITE_ROOM, VB_WHITE_GOLEM, VB_THIEVING_CHANNEL, WeaponInterface.BONUS_STAB),
            GREY(GREY_GOLEM, GREY_DOOR, GREY_ROOM, VB_GREY_GOLEM, VB_MINING_CHANNEL, WeaponInterface.BONUS_SLASH),
            BLACK(BLACK_GOLEM, BLACK_DOOR, BLACK_ROOM, VB_BLACK_GOLEM, VB_RANGING_CHANNEL, WeaponInterface.BONUS_CRUSH);
            companion object {
                fun forDoor(id: Int) = values().first { it.door == id }
                fun forNpc(id: Int) = values().firstOrNull { it.npc == id }
            }
        }

        fun robed(player: Player) = inEquipment(player, ROBE_TOP) && inEquipment(player, ROBE_BOTTOM)

        /** Stage 25 is reached with the robes repaired and the key in hand. */
        fun checkKit(player: Player) {
            if (SpiritsOfTheElid.stage(player) == BALLAD && inInventory(player, KEY) &&
                SpiritsOfTheElid.owns(player, ROBE_TOP) && SpiritsOfTheElid.owns(player, ROBE_BOTTOM)) {
                SpiritsOfTheElid.setStage(player, HAVE_KEY)
            }
        }

        /** A channel ran clear: the journal ticks it, and with all three the quest moves on. */
        fun channelCleared(player: Player, varbit: Int, message: String) {
            setVarbit(player, varbit, 1, true)
            sendMessage(player, message)
            sendMessage(player, "The water flows into the hole.")
            sendMessage(player, "You hear the whirr of machinery.")
            if (SpiritsOfTheElid.channelsCleared(player)) SpiritsOfTheElid.setStage(player, CHANNELS)
        }

        val BALLAD_LINES = listOf(
            "<col=08088A>The Ballad of Jareesh</col>", "",
            "Clad all in the robes for She", "we travelled north expediently.", "",
            "Go beseech the guardians we were sent,", "so to the river's source we went.", "",
            "Through the cave we had to travel.", "There was mystery to unravel.", "",
            "We came upon a great stone door", "but our priestess knew the score.", "",
            "She used the great ancestral key.", "We passed through very easily.", "",
            "Three great men all hewn of rock,", "three small chambers they did block.", "",
            "The first all made of rock quite black,", "our fighting men went to attack.", "",
            "They went with arrow, blade and spell,", "but the man they could not fell", "",
            "Many men did fall that day,", "while others turned and ran away", "",
            "I had little hope at all,", "as I watched my kinsmen fall.", "",
            "My warhammer I boldy heft", "and struck a blow which while was deft,", "",
            "should give scant harm to one so strong", "or so I thought, nay I was wrong.", "",
            "The rockman fell down with a crash,", "which sent up clouds of dust and ash.", "",
            "Just myself left and alas,", "two more rockmen left to pass.", "",
            "Still buoyed on by my first success", "onwards bravely I did press.", "",
            "Next man was of rock hued grey", "and this one next I planned to slay", "",
            "Crushing blows I rained on him,", "but things were looking very grim", "",
            "Not a scratch could I make", "Anon my limbs began to ache.", "",
            "The rockman gave a mighty roar", "so fierce I made fast for the door.", "",
            "How to beat that second man", "to this day I have no plan.", "",
            "My hammer never left a dent.", "I never reached whence I was sent.",
        )

        val BALLAD_PAGES: Array<PageSet> by lazy {
            BALLAD_LINES.chunked(22).map { spread ->
                PageSet(
                    Page(*spread.take(11).mapIndexed { i, l -> BookLine(l, 55 + i) }.toTypedArray()),
                    Page(*spread.drop(11).mapIndexed { i, l -> BookLine(l, 66 + i) }.toTypedArray()),
                )
            }.toTypedArray()
        }
    }

    override fun defineListeners() {
        // People.
        on(intArrayOf(NIRRIE, TIRRIE, HALLAK), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ElidSpiritsDialogue(), node as NPC)
            return@on true
        }
        on(GENIE, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CreviceGenieDialogue(), node as NPC)
            return@on true
        }
        on(SHIRATTI, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ShirattiDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(USI, GARAI, *HMZ), IntType.NPC, "talk-to") { player, node ->
            return@on TownspersonDialogue.answer(player, node as NPC)
        }
        onUseWith(IntType.NPC, KNIVES, AWUSAH) { player, _, with ->
            if (SpiritsOfTheElid.stage(player) < DEAL) return@onUseWith false
            DialogueLabeller.open(player, AwusahDialogue("knife"), with as NPC)
            return@onUseWith true
        }

        // The ballad.
        on(BALLAD_ITEM, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49) { p, _, _ ->
                BookInterface.pageSetup(p, BookInterface.FANCY_BOOK_3_49, "Ballad", BALLAD_PAGES); true
            }
            return@on true
        }

        // The shrine's cupboards: the north-west one holds the torn robes.
        on(intArrayOf(CUPBOARD_SHUT, ROBE_CUPBOARD_SHUT), IntType.SCENERY, "open") { player, node ->
            animate(player, 536)
            replaceScenery(node as Scenery, if (node.id == CUPBOARD_SHUT) CUPBOARD_OPEN else ROBE_CUPBOARD_OPEN, -1)
            return@on true
        }
        on(intArrayOf(CUPBOARD_OPEN, ROBE_CUPBOARD_OPEN), IntType.SCENERY, "shut") { player, node ->
            animate(player, 535)
            replaceScenery(node as Scenery, if (node.id == CUPBOARD_OPEN) CUPBOARD_SHUT else ROBE_CUPBOARD_SHUT, -1)
            return@on true
        }
        on(intArrayOf(CUPBOARD_OPEN, ROBE_CUPBOARD_OPEN), IntType.SCENERY, "search") { player, node ->
            val top = node.id == ROBE_CUPBOARD_OPEN && !SpiritsOfTheElid.owns(player, TORN_TOP) && !SpiritsOfTheElid.owns(player, ROBE_TOP)
            val bottom = node.id == ROBE_CUPBOARD_OPEN && !SpiritsOfTheElid.owns(player, TORN_BOTTOM) && !SpiritsOfTheElid.owns(player, ROBE_BOTTOM)
            when {
                top && bottom -> {
                    addItemOrDrop(player, TORN_TOP); addItemOrDrop(player, TORN_BOTTOM)
                    sendItemDialogue(player, TORN_TOP, "You find a torn robe top.")
                    queueScript(player, 2, QueueStrength.SOFT) { sendItemDialogue(player, TORN_BOTTOM, "You find some torn robe bottoms."); stopExecuting(player) }
                }
                top -> { addItemOrDrop(player, TORN_TOP); sendItemDialogue(player, TORN_TOP, "You find a torn robe top.") }
                bottom -> { addItemOrDrop(player, TORN_BOTTOM); sendItemDialogue(player, TORN_BOTTOM, "You find some torn robe bottoms.") }
                // not in the transcript: an empty cupboard
                else -> sendMessage(player, "You search the cupboard but find nothing of interest.")
            }
            return@on true
        }

        // Needle and thread mend the torn robes (not in the transcript: the messages).
        onUseWith(IntType.ITEM, NEEDLE, TORN_TOP, TORN_BOTTOM) { player, _, with ->
            if (!inInventory(player, THREAD)) {
                sendMessage(player, "You need some thread to repair the robe.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(THREAD, 1)) || !removeItem(player, with.asItem())) return@onUseWith true
            addItem(player, if (with.id == TORN_TOP) ROBE_TOP else ROBE_BOTTOM)
            sendMessage(player, "You repair the robe with your needle and thread.")
            checkKit(player)
            return@onUseWith true
        }

        // The root above the waterfall and the cave's exit.
        onUseWith(IntType.SCENERY, ROPE, ROOT) { player, _, _ ->
            checkKit(player)
            lock(player, 3)
            animate(player, 828)
            sendMessage(player, "You tie the rope to the root and climb down behind the waterfall.")
            queueScript(player, 2, QueueStrength.SOFT) { teleport(player, CAVE_LANDING); stopExecuting(player) }
            return@onUseWith true
        }
        // the root hangs over the falls with no floor beside it: the rope is thrown from the ledge the cave's exit leads back to
        setDest(IntType.SCENERY, intArrayOf(ROOT), "use") { _, _ -> WATERFALL }
        on(CAVE_EXIT, IntType.SCENERY, "leave") { player, _ ->
            teleport(player, WATERFALL)
            return@on true
        }

        // The doors to the source open to the ancestral key, for one clad in the robes for She.
        on(ROBE_DOORS, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val entering = DoorActionHandler.getEndLocation(player, door).y > door.location.y ||
                player.location.y < door.location.y
            if (!entering) { handleAutowalkDoor(player, door); return@on true }
            if (!inInventory(player, KEY)) {
                // not in the transcript: no key at all
                sendMessage(player, "The doors are locked.")
                return@on true
            }
            if (!robed(player)) {
                openDialogue(player, ForgottenRobesDialogue())
                return@on true
            }
            sendMessage(player, "You use your ancestral key to unlock the doors.")
            if (SpiritsOfTheElid.stage(player) >= BALLAD) SpiritsOfTheElid.setStage(player, IN_CAVES)
            handleAutowalkDoor(player, door)
            return@on true
        }

        // The three golems keep their doors until beaten; each comes back once its door is passed outwards.
        on(intArrayOf(WHITE_DOOR, GREY_DOOR, BLACK_DOOR), IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val golem = Golem.forDoor(door.id)
            val entering = golem.room.insideBorder(DoorActionHandler.getEndLocation(player, door)) && !golem.room.insideBorder(player.location)
            if (!entering) {
                setVarbit(player, golem.beaten, 0, true)
                handleAutowalkDoor(player, door)
                return@on true
            }
            if (getVarbit(player, golem.beaten) == 1 || getVarbit(player, golem.channel) == 1) {
                handleAutowalkDoor(player, door)
                return@on true
            }
            if (findLocalNPCs(player, intArrayOf(golem.npc), 12).any { it is ElidGolemNPC && it.owner == player && it.isActive }) return@on true
            val spot = RegionManager.getSpawnLocation(player, player) ?: player.location
            val npc = ElidGolemNPC(golem.npc, spot)
            npc.owner = player
            npc.isRespawn = false
            npc.init()
            sendChat(npc, "You may not pass!")
            npc.attack(player)
            return@on true
        }

        // White golem's room: Thieving lifts the spiked block.
        on(SPIKE_CHANNEL, IntType.SCENERY, "clear") { player, _ ->
            if (getVarbit(player, VB_THIEVING_CHANNEL) == 1) return@on true
            if (!hasLevelDyn(player, Skills.THIEVING, 37)) {
                sendMessage(player, "You need a Thieving level of 37 to remove the block safely.") // not in the transcript
                return@on true
            }
            lock(player, 3)
            animate(player, 2244)
            queueScript(player, 2, QueueStrength.SOFT) {
                channelCleared(player, VB_THIEVING_CHANNEL, "You use your your Thieving skills to remove the block without triggering the spikes.")
                stopExecuting(player)
            }
            return@on true
        }

        // Grey golem's room: a pickaxe clears the rocks.
        on(ROCK_CHANNEL, IntType.SCENERY, "clear") { player, _ ->
            if (getVarbit(player, VB_MINING_CHANNEL) == 1) return@on true
            val pick = SkillingTool.getPickaxe(player)
            if (pick == null) {
                sendMessage(player, "You need a pickaxe to clear the rocks.") // not in the transcript
                return@on true
            }
            if (!hasLevelDyn(player, Skills.MINING, 37)) {
                sendMessage(player, "You need a Mining level of 37 to clear the rocks.") // not in the transcript
                return@on true
            }
            lock(player, 4)
            animate(player, pick.animation)
            queueScript(player, 3, QueueStrength.SOFT) {
                channelCleared(player, VB_MINING_CHANNEL, "You manage to clear the channel of rocks.")
                stopExecuting(player)
            }
            return@on true
        }

        // Black golem's room: the target across the channel is shot from where the player stands.
        setDest(IntType.NPC, intArrayOf(TARGET), "shoot") { entity, _ -> entity.location }
        on(TARGET, IntType.NPC, "shoot") { player, node ->
            if (getVarbit(player, VB_RANGING_CHANNEL) == 1) return@on true
            if (!BLACK_ROOM.insideBorder(player.location)) return@on true
            if (!hasLevelDyn(player, Skills.RANGE, 37)) {
                sendMessage(player, "You need a Ranged level of 37 to hit the target.") // not in the transcript
                return@on true
            }
            val weapon = player.equipment.get(3)?.let { RangeWeapon.get(it.id) }
            if (weapon == null) {
                sendMessage(player, "You need a ranged weapon to shoot the target.") // not in the transcript
                return@on true
            }
            val ammoSlot = weapon.ammunitionSlot
            val ammo = player.equipment.get(ammoSlot)
            if (ammo == null || (ammoSlot != 3 && !weapon.ammunition.contains(ammo.id))) {
                sendMessage(player, "You have no ammunition to shoot with.") // not in the transcript
                return@on true
            }
            lock(player, 3)
            face(player, node)
            animate(player, weapon.animation)
            player.equipment.remove(Item(ammo.id, 1))
            Projectile.create(player, node as NPC, 10).send()
            queueScript(player, 2, QueueStrength.SOFT) {
                channelCleared(player, VB_RANGING_CHANNEL, "You manage to shoot down the target.")
                stopExecuting(player)
            }
            return@on true
        }

        // The doors north to the lake open once the water flows.
        on(LAKE_DOORS, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            if (player.location.y < door.location.y && !SpiritsOfTheElid.channelsCleared(player)) {
                sendMessage(player, "The doors won't open.") // not in the transcript
                return@on true
            }
            handleAutowalkDoor(player, door)
            return@on true
        }

        // The crevice west of Nardah: a rope tied once stays (the bugs inside are DarkZone's).
        onUseWith(IntType.SCENERY, ROPE, CREVICE_ENTRY) { player, used, _ ->
            if (!getAttribute(player, ATTR_CREVICE_ROPE, false)) {
                if (!removeItem(player, used.asItem())) return@onUseWith true
                setAttribute(player, ATTR_CREVICE_ROPE, true)
                sendMessage(player, "You tie the rope securely and lower it into the crevice.") // not in the transcript
            }
            climbDown(player)
            return@onUseWith true
        }
        on(CREVICE_ENTRY, IntType.SCENERY, "climb-down") { player, _ ->
            if (!getAttribute(player, ATTR_CREVICE_ROPE, false)) {
                sendMessage(player, "The crevice is too deep to climb down without a rope.") // not in the transcript
                return@on true
            }
            climbDown(player)
            return@on true
        }
        on(CREVICE_ROPE, IntType.SCENERY, "climb") { player, _ ->
            lock(player, 2)
            animate(player, 828)
            queueScript(player, 1, QueueStrength.SOFT) { teleport(player, CREVICE_TOP); stopExecuting(player) }
            return@on true
        }

        // The mayor's shoes give up their soles to a knife, out of his sight.
        onUseWith(IntType.ITEM, KNIVES, SHOES) { player, _, with ->
            if (AWUSAH_HOUSE.insideBorder(player.location)) {
                val awusah = findLocalNPC(player, AWUSAH)
                if (awusah != null) DialogueLabeller.open(player, AwusahDialogue("shoes"), awusah)
                else sendNPCDialogue(player, AWUSAH, "Hey, leave my shoes alone!")
                return@onUseWith true
            }
            if (!removeItem(player, with.asItem())) return@onUseWith true
            addItem(player, SOLE)
            sendItemDialogue(player, SOLE, "You remove the soles from the shoes.")
            return@onUseWith true
        }

        // The statuette back on its plinth ends the curse.
        onUseWith(IntType.SCENERY, STATUETTE_ITEM, PLINTH) { player, used, _ ->
            if (SpiritsOfTheElid.stage(player) != STATUETTE) return@onUseWith false
            if (!removeItem(player, used.asItem())) return@onUseWith true
            animate(player, 832)
            finishQuest(player, Quests.SPIRITS_OF_THE_ELID)
            return@onUseWith true
        }
    }

    private fun climbDown(player: Player) {
        lock(player, 2)
        animate(player, 827)
        queueScript(player, 1, QueueStrength.SOFT) { teleport(player, CREVICE_LANDING); stopExecuting(player) }
    }
}

/** The robed doors tried without the robes on. */
class ForgottenRobesDialogue : core.game.dialogue.DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { dialogue("The ancestral key seems to fit the lock perfectly, but for some reason the doors still won't open."); stage++ }
            1 -> { player("That's odd. I wonder what I can have forgotten."); stage = core.tools.END_DIALOGUE }
            else -> end()
        }
    }
}

/**
 * A guardian golem (3026 black, 3027 white, 3028 grey), summoned for one player when a door is tried. Only melee of
 * its one weak attack type hurts it; it fades when its owner leaves and, beaten, opens its door until it is passed.
 */
@Initializable
class ElidGolemNPC(id: Int = 0, location: Location? = null) : AbstractNPC(id, location) {
    var owner: Player? = null

    override fun construct(id: Int, location: Location, vararg objects: Any): AbstractNPC = ElidGolemNPC(id, location)

    override fun getIds(): IntArray = intArrayOf(
        SpiritsOfTheElidListeners.BLACK_GOLEM, SpiritsOfTheElidListeners.WHITE_GOLEM, SpiritsOfTheElidListeners.GREY_GOLEM,
    )

    override fun isAttackable(entity: Entity, style: CombatStyle, message: Boolean): Boolean {
        if (owner != null && entity is Player && entity != owner) return false
        return super.isAttackable(entity, style, message)
    }

    override fun checkImpact(state: BattleState) {
        super.checkImpact(state)
        val golem = SpiritsOfTheElidListeners.Companion.Golem.forNpc(id) ?: return
        val attacker = state.attacker
        val weak = state.style == CombatStyle.MELEE && attacker is Player &&
            attacker.properties.attackStyle.bonusType == golem.weakness
        if (!weak) state.neutralizeHits()
    }

    override fun handleTickActions() {
        super.handleTickActions()
        val p = owner
        if (p == null || !p.isActive || p.location.getDistance(location) > 16) clear()
    }

    override fun finalizeDeath(killer: Entity?) {
        val p = owner
        val golem = SpiritsOfTheElidListeners.Companion.Golem.forNpc(id)
        if (p != null && golem != null) {
            setVarbit(p, golem.beaten, 1, true)
            sendMessage(p, "The Golem disappears, but will be back to defend his door.")
        }
        super.finalizeDeath(killer)
        clear()
    }
}
