package content

import MockSession
import TestUtils
import content.system.groupfinder.RlMembers
import core.game.ge.GEDB
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.drop.NPCDropTables
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.net.packet.PacketWriteQueue
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import java.io.File

/** LootShare's eligibility (NPCDropTables.sharesLoot): the member's rank in the channel against its "Who can LootShare", which "No-one" closes. */
class LootShareTest {
    companion object {
        private const val DB = "lootshare_test.db"
        init { TestUtils.preTestSetup(); File(DB).delete(); GEDB.init(DB) } // a shared drop is priced for LootShare's points
        @AfterAll @JvmStatic fun cleanup() { File(DB).delete() }
        private val AT: Location = Location.create(3222, 3218, 0)
    }

    private val made = ArrayList<Player>()

    @AfterEach fun after() {
        made.forEach { (it as AutoCloseable).close() }
        GroundItemManager.getItems().filter { it.location == AT }.forEach { GroundItemManager.destroy(it) }
    }

    /** A player (no staff rights: those rank as administrator in any channel) with LootShare on, in [clan], at the drop's tile. */
    private fun member(name: String, clan: ClanRepository) = TestUtils.getMockPlayer(name, rights = Rights.REGULAR_PLAYER).also {
        made.add(it)
        it.location = AT
        it.communication.clan = clan
        clan.enter(it)
        it.communication.isLootShare = true
    }

    private fun clan(owner: String, who: ClanRank) = ClanRepository(owner).also {
        it.name = owner; it.lootRequirement = who
        ClanRepository.getClans()[owner] = it
    }

    private fun monster() = NPC(NPCs.GREATER_DEMON_83, AT).also { it.properties.isMultiZone = true }

    private fun messages(p: Player): List<String> {
        PacketWriteQueue.flush()
        return (p.details.session as MockSession).getPacketsWithOpcode(70).map { String(it, Charsets.ISO_8859_1).filter { c -> c in ' '..'~' } }
    }

    @Test fun aSharedDropSendsNoDebugLine() {
        val c = clan("ls_debug", ClanRank.NONE)
        val a = member("ls_debug", c); member("ls_debug_b", c)
        val npc = monster()
        messages(a)
        NPCDropTables(npc.definition).createDrop(Item(Items.RUNE_SCIMITAR_1333), a, npc, AT)
        val said = messages(a)
        assertTrue(said.any { it.contains("received") }, "the LootShare line: $said")
        assertFalse(said.any { it.trim() == "true" || it.trim() == "false" }, "upstream's debug line: $said")
    }

    @Test fun aSharedDropLandsOnTheGroundForItsLooter() {
        val c = clan("ls_inv", ClanRank.NONE)
        val a = member("ls_inv", c); val b = member("ls_inv_b", c)
        for (p in listOf(a, b)) for (slot in 0 until 28) p.inventory.add(Item(Items.BRONZE_DAGGER_1205)) // full: nothing may be lost
        val npc = monster()
        NPCDropTables(npc.definition).createDrop(Item(Items.RUNE_SCIMITAR_1333), a, npc, AT)
        assertEquals(0, listOf(a, b).count { it.inventory.contains(Items.RUNE_SCIMITAR_1333, 1) }, "never into an inventory")
        val pile = GroundItemManager.getItems().filter { it.id == Items.RUNE_SCIMITAR_1333 && !it.isRemoved && it.location == AT }
        assertEquals(1, pile.size, "on the ground where it dropped")
        assertTrue(pile[0].droppedBy(a) || pile[0].droppedBy(b), "for one of the LootSharers")
    }

    @Test fun aHiredMembersValuableDropsStayItsOwnAndAPersonsOpenToAll() {
        platform.market.Values.apply()
        val person = TestUtils.getMockPlayer("ls_person", rights = Rights.REGULAR_PLAYER).also { made.add(it); it.location = AT }
        val hired = TestUtils.getMockPlayer("ls_hired", rights = Rights.REGULAR_PLAYER).also { made.add(it); it.location = AT }
        val group = content.system.groupfinder.GroupFinder.Group(9_001, content.system.groupfinder.Activities.get("graardor")!!, "ls_person", clan("ls_hired", ClanRank.NONE))
        RlMembers.runs[hired.name] = RlMembers.Run(group, hired.name).also { it.player = hired }
        try {
            val npc = monster()
            fun drop(to: Player, item: Item) = NPCDropTables(npc.definition).createDrop(item, to, npc, AT)
            for (p in listOf(person, hired)) { drop(p, Item(Items.BANDOS_TASSETS_11726)); drop(p, Item(Items.COINS_995, 200_000)); drop(p, Item(Items.BRONZE_DAGGER_1205)) }
            fun kept(p: Player) = GroundItemManager.getItems().filter { it.location == AT && it.droppedBy(p) && it.isRemainPrivate }.map { it.id }.toSet()
            assertEquals(setOf(Items.BANDOS_TASSETS_11726, Items.COINS_995), kept(hired), "its valuable drops are never everyone's; a cheap one opens as any")
            assertEquals(emptySet<Int>(), kept(person), "a person's drops open to all after their private time")
        } finally { RlMembers.runs.remove(hired.name) }
    }

    @Test fun aSharedCoinPileGoesIntoTheLootersInventoryWhenTheirGoldAccumulatorIsOn() {
        val c = clan("ls_gold", ClanRank.NONE)
        val a = member("ls_gold", c); val b = member("ls_gold_b", c)
        for (p in listOf(a, b)) content.skill.slayer.SlayerRewards.of(p).unlocks.add(content.skill.slayer.Capability.GOLD_ACCUMULATOR.name)
        val npc = monster()
        repeat(4) { NPCDropTables(npc.definition).createDrop(Item(Items.COINS_995, 30_000), a, npc, AT) }
        assertTrue(GroundItemManager.getItems().none { it.id == Items.COINS_995 && !it.isRemoved && it.location == AT }, "no coins on the ground")
        assertTrue(listOf(a, b).sumOf { it.inventory.getAmount(Items.COINS_995) } > 0, "in the looters' inventories")
    }

    @Test fun eligibilityIsTheRankInThisChannel() {
        val c = clan("ls_rank", ClanRank.CAPTAIN)
        val owner = member("ls_rank", c)
        val captain = member("ls_rank_captain", c).also { c.ranks[it.name] = ClanRank.CAPTAIN }
        val guest = member("ls_rank_guest", c) // their own channel's setting (No-one by default) no longer lets them in
        assertEquals(ClanRank.ADMINISTRATOR, guest.communication.lootRequirement)
        val npc = monster()
        val sharers = NPCDropTables.lootSharers(owner, npc).distinct()
        assertTrue(owner in sharers && captain in sharers, "owner and captain: ${sharers.map { it.name }}")
        assertFalse(guest in sharers, "an unranked guest under Captain+")
    }

    @Test fun noOneStopsLootShare() {
        val c = clan("ls_noone", ClanRank.ADMINISTRATOR)
        val a = member("ls_noone", c); val b = member("ls_noone_b", c)
        val npc = monster()
        assertFalse(NPCDropTables.lootShares(a, npc, Item(Items.RUNE_SCIMITAR_1333)))
        assertTrue(NPCDropTables.lootSharers(a, npc).isEmpty())
        assertEquals(a, NPCDropTables(npc.definition).getLooter(a, npc, Item(Items.RUNE_SCIMITAR_1333)), "the drop stays the killer's")
        c.lootRequirement = ClanRank.NONE
        assertTrue(NPCDropTables.lootShares(b, npc, Item(Items.RUNE_SCIMITAR_1333)), "Anyone opens it again")
    }

    @Test fun aValuableDropsLinesAreRedForTheLooterAndTheGroupAndACheapOnesAreNot() {
        platform.market.Values.apply() // the world's item values, as the world sets them at start
        assertEquals("<plain>", platform.scaling.Drops.dropColour(Item(Items.COINS_995, 75_870), "<plain>"), "a boss's coin pile is never red (75,870 coins)")
        assertEquals(platform.scaling.Drops.VALUABLE_COLOUR, platform.scaling.Drops.dropColour(Item(Items.SARADOMIN_SWORD_11730), "<plain>"), "the Saradomin sword is")
        val c = clan("ls_red", ClanRank.NONE)
        val a = member("ls_red", c); val b = member("ls_red_b", c)
        val npc = monster()
        messages(a); messages(b)
        NPCDropTables(npc.definition).getLooter(a, npc, Item(Items.ARMADYL_GODSWORD_11694))
        for (p in listOf(a, b)) {
            val said = messages(p).filter { "received" in it }
            assertTrue(said.isNotEmpty() && said.all { platform.scaling.Drops.VALUABLE_COLOUR in it }, "${p.username}'s lines: $said")
        }
        (a.details.session as MockSession).clear(); (b.details.session as MockSession).clear()
        NPCDropTables(npc.definition).getLooter(a, npc, Item(Items.BRONZE_DAGGER_1205))
        for (p in listOf(a, b)) {
            val said = messages(p).filter { "received" in it }
            assertTrue(said.isNotEmpty() && said.none { platform.scaling.Drops.VALUABLE_COLOUR in it }, "${p.username}'s cheap lines: $said")
        }
    }
}
