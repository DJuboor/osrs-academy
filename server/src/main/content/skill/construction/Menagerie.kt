package content.skill.construction

import content.skill.construction.BuildHotspot
import content.skill.construction.HouseManager
import content.skill.construction.RoomProperties
import content.skill.summoning.Pet
import content.skill.summoning.Pets
import core.api.addDialogueAction
import core.api.addItem
import core.api.freeSlots
import core.api.getAttribute
import core.api.getItemName
import core.api.sendDialogueLines
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.api.setAttribute
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import org.rs09.consts.Items

/**
 * OSRS's menagerie, the outdoor one (RoomProperties.MENAGERIE). Its pet house (six tiers, built and upgraded as [Tiers])
 * keeps pets: any of the world's pets (content.skill.summoning.Pets, every stage), up to 3, 5, 7, 9 and 12
 * by tier and any number in the nature house. Store puts in every pet carried and the one following; View lists them,
 * and picking one takes it back. While the house stands outside building mode the owner's pets roam the menagerie, as
 * OSRS's do: those kept, then those carried and banked (not the one following), [ROAMING] at most and [BIG_ROAMING] of
 * them bigger than a tile, each kept to the room's inside, clear of its edge and so of its doors. A pet feeder feeds the
 * pet following the owner whenever it grows hungry in the house; the pet list reads the owner's pets; the scratching
 * posts are for show. The pets keep their growth and hunger, which the player's familiar manager holds by pet item as
 * it does for any pet put away.
 */
object Menagerie {
    const val HOUSE_FIRST = 42251
    val FEEDERS = 42257..42259
    const val PET_LIST = 44002

    /** The most pets roaming a menagerie at once (OSRS shows them all), and of those the most bigger than a tile. */
    const val ROAMING = 10
    const val BIG_ROAMING = 2

    @JvmField val HOUSES = Tiers(HOUSE_FIRST, "house", listOf("Oak", "Teak", "Mahogany", "Consecrated", "Desecrated", "Nature"),
        listOf( // OSRS's oak house, then each upgrade
            listOf(Item(Items.OAK_PLANK_8778, 4)),
            listOf(Item(Items.TEAK_PLANK_8780, 4)),
            listOf(Item(Items.MAHOGANY_PLANK_8782, 4)),
            listOf(Item(Items.MAHOGANY_PLANK_8782, 4), Item(Items.MAGIC_STONE_8788)),
            listOf(Item(Items.MAHOGANY_PLANK_8782), Item(Items.LIMESTONE_BRICK_3420)),
            listOf(Item(Items.MAHOGANY_PLANK_8782), Item(Items.BUCKET_OF_WATER_1929, 2), Item(Items.SUPERCOMPOST_6034, 3)),
        ),
        listOf(240, 360, 560, 1560, 160, 158),
        { BuildHotspot.PET_HOUSE_SPACE }, { BuildHotspot.PET_HOUSE_SPACE.decorations.toList() })

    /** Pets each house tier keeps. */
    val CAPACITY = listOf(3, 5, 7, 9, 12, Int.MAX_VALUE)

    /** The kept pets' items, "|"-separated. */
    private const val KEPT = "/save:academy:pet-house"

    fun kept(player: Player): MutableList<Int> =
        getAttribute(player, KEPT, "").split("|").mapNotNull { it.toIntOrNull() }.toMutableList()

    private fun keep(player: Player, pets: List<Int>) = setAttribute(player, KEPT, pets.joinToString("|"))

    fun isPet(item: Int) = Pets.forId(item) != null

    /** Store: every pet carried and the one following, while the house at [house] (a pet house loc) has room. */
    fun store(player: Player, house: Int) {
        val capacity = CAPACITY[house - HOUSE_FIRST]
        if ((player.familiarManager.familiar as? Pet) != null) player.familiarManager.pickup()
        val pets = kept(player)
        var stored = 0
        for (item in player.inventory.toArray().filterNotNull().filter { isPet(it.id) }) {
            if (pets.size >= capacity) {
                sendMessage(player, "Your pet house can't keep any more pets.")
                break
            }
            if (player.inventory.remove(Item(item.id, 1))) {
                pets += item.id
                stored++
            }
        }
        keep(player, pets)
        sendMessage(player, if (stored == 0) "You have no pets to put in the house." else "You put $stored ${if (stored == 1) "pet" else "pets"} in the house.")
    }

    /** View: the kept pets, a page at a time; picking one takes it back. */
    fun view(player: Player, from: Int = 0) {
        val pets = kept(player)
        if (pets.isEmpty()) {
            sendMessage(player, "Your pet house is empty.")
            return
        }
        val start = if (from < pets.size) from else 0
        val more = pets.size > 5
        val shown = pets.drop(start).take(if (more) 4 else 5)
        val options = shown.map { getItemName(it) } + if (more) listOf(if (start + shown.size < pets.size) "More..." else "Back...") else emptyList()
        sendDialogueOptions(player, "Take which pet?", *options.toTypedArray())
        addDialogueAction(player) { p, button ->
            val i = button - 2
            when {
                more && i == shown.size -> view(p, if (start + shown.size < pets.size) start + shown.size else 0)
                i in shown.indices -> take(p, start + i)
            }
        }
    }

    fun take(player: Player, index: Int) {
        val pets = kept(player)
        val item = pets.getOrNull(index) ?: return
        if (freeSlots(player) == 0) {
            sendMessage(player, "You don't have enough room in your inventory.")
            return
        }
        pets.removeAt(index)
        keep(player, pets)
        addItem(player, item)
    }

    /** The owner's pets' items: those kept in the pet house, then those carried, then those banked. */
    fun owned(player: Player): List<Int> =
        kept(player) + (player.inventory.toArray() + player.bank.toArray()).filterNotNull().filter { isPet(it.id) }.flatMap { item -> List(item.amount) { item.id } }

    /** The pets that roam: [owned]'s first [ROAMING], passing over any bigger than a tile past the first [BIG_ROAMING]. */
    fun roaming(player: Player): List<Int> {
        var big = 0
        return owned(player).filter { item ->
            val npc = Pets.forId(item)?.getNpcId(item) ?: return@filter false
            val size = core.cache.def.impl.NPCDefinition.forId(npc).size
            size <= 1 || big++ < BIG_ROAMING
        }.take(ROAMING)
    }

    /**
     * A roof saved over an outdoor room goes (HouseManager.parse): a menagerie built while the room was an indoor one
     * was given a roof on the floor above, as any chamber is, and the save kept it when the room became the outdoor one.
     */
    @JvmStatic fun unroof(house: HouseManager) {
        for (x in 0 until 8) for (y in 0 until 8) {
            if (house.rooms[0][x][y]?.properties?.isLand != true) continue
            for (z in 1..2) if (house.rooms[z][x][y]?.properties?.isRoof == true) house.rooms[z][x][y] = null
        }
    }

    /** The house's menageries' roaming pets and its feeder's round; HouseGuards.spawn calls this. */
    @JvmStatic fun spawn(house: HouseManager) {
        val owner = Repository.players.firstOrNull { it.houseManager === house } ?: return
        val state = Poh.state(house)
        var feeder = false
        val pets = roaming(owner)
        for (z in 0 until 3) for (x in 0 until 8) for (y in 0 until 8) {
            val room = house.rooms[z][x][y] ?: continue
            if (room.properties != RoomProperties.MENAGERIE) continue
            if (room.isBuilt(BuildHotspot.PET_FEEDER_SPACE)) feeder = true
            val corner = house.houseRegion.baseLocation.transform(x * 8, y * 8, z)
            for (item in pets) {
                val npc = Roamer(Pets.forId(item)!!.getNpcId(item), corner)
                npc.init()
                state.npcs.add(npc)
            }
        }
        if (feeder) GameWorld.Pulser.submit(object : Pulse(10) {
            override fun pulse(): Boolean {
                if (!house.isLoaded || !owner.isActive) return true
                if (house.isInHouse(owner)) feed(owner)
                return false
            }
        })
    }

    /** The pet list: how many pets the owner has, kept and in all, and which roam. */
    fun read(player: Player) {
        val owned = owned(player)
        val roaming = roaming(player)
        val names = roaming.distinct().map { getItemName(it) }
        sendDialogueLines(player, "Pets kept in your house: ${kept(player).size}. Pets you own: ${owned.size}.",
            if (roaming.isEmpty()) "None roam your menagerie." else "Roaming: " + names.take(4).joinToString(", ") + if (names.size > 4) " and ${names.size - 4} more." else ".")
    }

    /** The feeder: a hungry pet following the owner eats. */
    fun feed(owner: Player) {
        val pet = owner.familiarManager.familiar as? Pet ?: return
        if (pet.hunger < 75.0) return
        pet.details.updateHunger(-pet.hunger)
        pet.hasWarned = 0
        sendMessage(owner, "Your pet eats from the pet feeder.")
    }
}

/**
 * A pet roaming its menagerie, [corner] its room's south-west tile: it starts and walks only to tiles of the room's inside
 * (rows 1-6, the edge rows holding the doors) that its whole body fits, a free one to start.
 */
private class Roamer(id: Int, private val corner: Location) : NPC(id, corner) {
    init {
        isWalks = true
        walkRadius = 8 // never "too far from its spawn" inside the room
        val free = inside().filter { l -> (0 until size()).all { dx -> (0 until size()).all { dy -> RegionManager.getClippingFlag(l.transform(dx, dy, 0)) and 0x1280100 == 0 } } }
        location = (free.ifEmpty { inside() }).random()
        properties.spawnLocation = location
    }

    private fun inside() = (1..7 - size()).flatMap { x -> (1..7 - size()).map { y -> corner.transform(x, y, 0) } }

    override fun getMovementDestination(): Location = inside().random()
}

class MenagerieListener : InteractionListener {
    private val houses = (Menagerie.HOUSE_FIRST..Menagerie.HOUSES.last).toList().toIntArray()

    override fun defineListeners() {
        on(houses, IntType.SCENERY, "store") { player, node -> Menagerie.store(player, node.id); true }
        on(houses, IntType.SCENERY, "view") { player, _ -> Menagerie.view(player); true }
        on(Menagerie.PET_LIST, IntType.SCENERY, "read") { player, _ -> Menagerie.read(player); true }
        on(houses.dropLast(1).toIntArray(), IntType.SCENERY, "upgrade") { player, node ->
            Menagerie.HOUSES.openUpgradeMenu(player, node as core.game.node.scenery.Scenery)
            true
        }
    }
}
