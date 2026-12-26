package content

import TestUtils
import content.minigame.fistofguthix.*
import content.minigame.fistofguthix.FistOfGuthix as Fog
import core.api.amountInInventory
import core.api.inInventory
import core.api.setAttribute
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.ClassScanner
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Levels
import platform.bots.minigames.fistofguthix.FistOfGuthixBots
import platform.bots.minigames.fistofguthix.FogRole
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Fist of Guthix: the stone's charges and the hunter's fight, and a solo player's whole game against a bot. */
class FistOfGuthixTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            GameWorld.settings?.enable_fist_of_guthix = true
            for (content in listOf(FogLobbyPlugin(), FogWaitingRoomPlugin(), FogListeners(), FogShopListeners(), platform.bots.minigames.MinigameBotsTicker()))
                ClassScanner.loadContentInterface(content)
        }
    }

    @AfterEach
    fun tidy() {
        FistOfGuthixBots.clear()
        platform.bots.minigames.MinigameBots.enabledOverride = null
        GameWorld.settings?.minigames_solo = false
        FogLobby.waiting.clear()
    }

    /** People first: the waiting room's limit counts only people against a person. */
    @Test fun aRoomFullOfBotsStillTakesAPerson() {
        val bots = listOf("fog-bot-a", "fog-bot-b").map { TestUtils.getMockPlayer(it, isBot = true) }
        try {
            TestUtils.getMockPlayer("fog-first").use { p ->
                FogLobby.waiting.addAll(bots)
                org.junit.jupiter.api.Assertions.assertFalse(FogLobby.full(p, limit = 2), "two bots filled the room for a person")
                org.junit.jupiter.api.Assertions.assertTrue(FogLobby.full(bots[0], limit = 2), "a bot went into a full room")
                TestUtils.getMockPlayer("fog-first-b").use { a -> TestUtils.getMockPlayer("fog-first-c").use { b ->
                    FogLobby.waiting.addAll(listOf(a, b))
                    org.junit.jupiter.api.Assertions.assertTrue(FogLobby.full(p, limit = 2), "two people fill it")
                } }
            }
        } finally { FogLobby.waiting.clear(); bots.forEach { (it as AutoCloseable).close() } }
    }

    /** What the game hands out is the game's: no bank takes it. */
    @Test fun theGamesThingsStayOutOfTheBank() {
        TestUtils.getMockPlayer("fog-bank").use { p ->
            p.bank.clear()
            for (id in Fog.GAME_ITEMS) {
                p.inventory.clear(); p.inventory.add(Item(id, 1))
                assertEquals(0, p.bank.addItem(0, 1), "${Item(id).name} went into the bank")
                assertTrue(inInventory(p, id))
            }
        }
    }

    /** Lets the world turn, landing any teleport the way the client's update would. */
    private fun settle(vararg ps: Player, ticks: Int = 1) {
        repeat(ticks) {
            TestUtils.advanceTicks(1, false)
            for (p in ps) p.properties.teleportLocation?.let { p.location = it; p.properties.teleportLocation = null }
        }
    }

    private fun strong(p: Player) {
        for (s in 0 until Skills.NUM_SKILLS) { p.skills.setStaticLevel(s, 99); p.skills.setLevel(s, 99) }
        p.skills.updateCombatLevel()
    }

    private fun wieldStone(p: Player) {
        assertTrue(p.inventory.remove(Item(Fog.STONE)), "${p.username} has no stone to wield")
        p.equipment.replace(Item(Fog.STONE), EquipmentContainer.SLOT_WEAPON)
    }

    /** Runs a match's countdown out, so the round is being played. */
    private fun play(m: FogMatch, vararg ps: Player) {
        var n = 0
        while (m.phase != FogMatch.Phase.PLAYING && n++ < 20) settle(*ps)
        assertEquals(FogMatch.Phase.PLAYING, m.phase)
    }

    @Test
    fun the_stone_charges_by_the_fist_hurts_its_holder_and_the_hunter_fights_the_weakened_hunted() {
        TestUtils.getMockPlayer("fog-a").use { a -> TestUtils.getMockPlayer("fog-b").use { b -> TestUtils.getMockPlayer("fog-c").use { c ->
            for (p in listOf(a, b)) { strong(p); p.location = Fog.WAITING_ARRIVAL }
            val m = FogLobby.start(a, b)
            settle(a, b)
            assertTrue(Fog.ARENA.insideBorder(a.location) && Fog.ARENA.insideBorder(b.location), "the match didn't take them to the arena")
            play(m, a, b)
            val hunted = m.hunted; val hunter = m.hunter

            // Given the hunted holds a stone at the Fist
            assertFalse(FogListeners().takeStone(hunter), "the hunter took a stone")
            assertTrue(FogListeners().takeStone(hunted))
            wieldStone(hunted)
            hunted.location = Fog.FIST
            // When a packet lands: 28 charges at the centre, and attack and defence drained by 60% (strength untouched)
            m.packet()
            assertEquals(28, m.charges(hunted))
            assertEquals(39, hunted.skills.getLevel(Skills.DEFENCE))
            assertEquals(39, hunted.skills.getLevel(Skills.ATTACK))
            assertEquals(99, hunted.skills.getLevel(Skills.STRENGTH))
            // the sixth packet hurts: 2 for packets over 15 charges
            val hp = hunted.skills.lifepoints
            repeat(5) { m.packet() }
            assertEquals(6 * 28, m.charges(hunted))
            assertEquals(hp - 2, hunted.skills.lifepoints)
            // at the edge a packet is 3 charges
            hunted.location = Location(1626 + 2, 5697, 0)
            m.packet()
            assertEquals(6 * 28 + 3, m.charges(hunted))
            // nothing is gathered without the stone in hand
            hunted.equipment.replace(null, EquipmentContainer.SLOT_WEAPON)
            m.packet()
            assertEquals(6 * 28 + 3, m.charges(hunted))
            hunted.equipment.replace(Item(Fog.STONE), EquipmentContainer.SLOT_WEAPON)

            // Then only the two of them fight: the hunter can attack the hunted, the stone-holder may hit back
            // (a spell or the stone as a fist, as 2009's hunted did), and a stranger can't join in
            hunted.location = Fog.FIST; hunter.location = Fog.FIST.transform(1, 0, 0)
            settle(a, b)
            assertTrue(FogMatch.Arena.continueAttack(hunter, hunted, CombatStyle.MELEE, false))
            assertTrue(hunted.isAttackable(hunter, CombatStyle.MELEE, false), "the hunted couldn't be attacked")
            hunted.properties.combatPulse.attack(hunter)
            assertTrue(FogMatch.Arena.continueAttack(hunted, hunter, CombatStyle.MAGIC, false), "the hunted couldn't cast at its hunter")
            assertTrue(hunter.isAttackable(hunted, CombatStyle.MELEE, false), "the hunted couldn't punch back")
            hunted.properties.combatPulse.stop()
            c.location = Fog.FIST.transform(0, 1, 0)
            assertFalse(FogMatch.Arena.continueAttack(c, hunted, CombatStyle.MELEE, false), "a stranger could attack the hunted")

            // and the hunter's blows land on the weakened hunted until the round ends with the hunted's death
            hunted.skills.lifepoints = 15
            hunter.attack(hunted)
            var n = 0
            while (m.round == 1 && n++ < 200) settle(a, b)
            assertTrue(m.round == 2 || m.phase == FogMatch.Phase.BREAK, "the hunter never killed the hunted (hp ${hunted.skills.lifepoints})")
            assertTrue(Fog.ARENA.insideBorder(hunted.location), "the dead hunted left the arena")
            // round two swaps the roles and restores every stat
            while (m.round == 1 && n++ < 220) settle(a, b)
            assertSame(hunter, m.hunted)
            assertEquals(99, hunted.skills.getLevel(Skills.DEFENCE))
            assertFalse(m.holdsStone(hunted))

            // a house shelters the hunted (with charges enough) from the hunter
            play(m, a, b)
            val second = m.hunted
            assertNotNull(m.canEnterHouse(second), "an empty stone let the hunted into a house")
            FogListeners().takeStone(second); wieldStone(second)
            second.location = Fog.FIST; repeat(2) { m.packet() }
            val house = Fog.HOUSES[0]
            second.location = house.transform(3, 0, 0)
            assertTrue(FogListeners().pass(second, core.game.node.scenery.Scenery(Fog.ENERGY_BARRIER, house.transform(2, 0, 0))))
            settle(a, b)
            assertTrue(m.inHouse(second))
            assertFalse(FogMatch.Arena.continueAttack(m.hunter, second, CombatStyle.MELEE, false), "the hunter reached into a house")
            val before = m.charges(second)
            m.packet()
            assertEquals(before, m.charges(second), "the stone gathered inside a house")
            m.forfeit(m.hunter)
            settle(a, b)
            assertEquals(FogMatch.Phase.OVER, m.phase)
        } } }
    }

    /** Two who stand still: the lobby's games end such a round early, one with its stall off (platform.rl.Fog's) at its time. */
    @Test
    fun a_round_stood_out_ends_at_its_stall_or_with_none_at_its_time() {
        for ((stall, lasts) in listOf(10 to 10, Int.MAX_VALUE to 40)) TestUtils.getMockPlayer("fog-still-a").use { a -> TestUtils.getMockPlayer("fog-still-b").use { b ->
            val m = FogMatch(a, b, 40, stall)
            m.start()
            play(m, a, b)
            var n = 0
            while (m.phase == FogMatch.Phase.PLAYING && n < 60) { settle(a, b); n++ }
            assertTrue(n in lasts - 1..lasts + 1, "a stall of $stall: the round ran $n ticks")
            m.finish(null)
        } }
    }

    @Test
    fun a_solo_player_is_matched_with_a_bot_plays_both_rounds_earns_tokens_and_buys_a_reward() {
        platform.rl.Seed.seed(1) // the bot's fight and gathering are rolls: one seed makes every run of this test the same game
        GameWorld.settings?.minigames_solo = true
        platform.bots.minigames.MinigameBots.enabledOverride = false   // only the solo rule brings the opponent here
        TestUtils.getMockPlayer("fog-solo").use { p ->
            strong(p)
            p.location = Fog.LOBBY_PASSAGE.transform(-1, 0, 0)
            // Fiara first, then the passage hands out the supplies
            assertFalse(FogLobby.enterWaitingRoom(p), "the waiting room opened before Fiara spoke")
            setAttribute(p, Fog.MET_FIARA, true)
            p.inventory.add(Item(Items.LOBSTER_379))
            assertFalse(FogLobby.enterWaitingRoom(p), "food went into the arena")
            p.inventory.clear()
            assertTrue(FogLobby.enterWaitingRoom(p))
            assertEquals(5, amountInInventory(p, Fog.BANDAGES))
            assertEquals(1000, amountInInventory(p, Fog.ELEMENTAL_RUNE))
            assertTrue(inInventory(p, Fog.TELE_ORB))

            // a bot comes to play (it walks in from the lobby: how long depends on its rolls)
            var m: FogMatch? = null
            var n = 0
            while (m == null && n++ < 300) { settle(p, *FistOfGuthixBots.bots.map { it.player }.toTypedArray()); m = FogMatch.of(p) }
            assertNotNull(m, "nobody came to play the solo player")
            m!!
            val bot = m.opponent(p)
            assertTrue(bot.isArtificial)
            for (s in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.RANGE)) { bot.skills.setStaticLevel(s, 1); bot.skills.setLevel(s, 1) }

            for (round in 1..2) {
                play(m, p, bot)
                m.ticks = 900
                if (m.hunted === p) {
                    // the player gathers by the Fist, bandaging as needed
                    assertTrue(FogListeners().takeStone(p)); wieldStone(p)
                    p.location = Fog.FIST
                    while (m.round == round && m.phase == FogMatch.Phase.PLAYING && n++ < 3000) {
                        if (p.skills.lifepoints < 50) p.skills.heal(40)
                        p.location = Fog.FIST
                        settle(p, bot)
                    }
                    assertTrue(m.charges(p) >= 3000, "the player stored only ${m.charges(p)} charges")
                } else {
                    // the bot gathers; the player hunts it down
                    p.properties.combatPulse.stop()
                    var hits = 0
                    while (m.round == round && m.phase == FogMatch.Phase.PLAYING && hits++ < 1500) {
                        if (!p.properties.combatPulse.isAttacking && !m.inHouse(bot)) { p.location = bot.location.transform(1, 0, 0); p.attack(bot) }
                        if (m.inHouse(bot)) p.location = Fog.FIST
                        settle(p, bot)
                    }
                }
                while (m.round == round && m.phase != FogMatch.Phase.OVER && n++ < 4000) settle(p, bot)
            }
            while (m.phase != FogMatch.Phase.OVER && n++ < 4000) settle(p, bot)
            settle(p, bot)
            val result = m.result!!
            assertSame(p, result.winner, "the solo player lost ${m.charges(p)} to ${m.charges(bot)}")
            // the game is on the spectator page's rail: the charges each stored, the winner, and that a bot played
            val line = platform.live.Lines.since(0).last { it["event"] == "game_result" && it["match"] == m.id }
            assertEquals(listOf(listOf(m.charges(m.first), m.charges(m.second)), p.username, listOf("bot", "person")), listOf(line["score"], line["winner"], line["actors"]))
            val tokens = amountInInventory(p, Fog.TOKEN)
            assertEquals(result.tokens[p], tokens)
            assertTrue(tokens >= 15, "only $tokens tokens for ${m.charges(p)} charges")
            assertTrue(Fog.rating(p) > 0)
            assertFalse(Fog.GAME_ITEMS.any { inInventory(p, it) }, "the game's supplies left the arena")
            assertTrue(Fog.LOBBY.insideBorder(p.location), "the player was not sent back to the lobby")

            // and Reggie sells bronze gauntlets for 15 tokens
            assertEquals(1, FogShop.buy(p, 75, 1))
            assertTrue(inInventory(p, Items.BRONZE_GAUNTLETS_12985))
            assertEquals(tokens - 15, amountInInventory(p, Fog.TOKEN))
        }
    }

    @Test
    fun two_bots_matched_with_nobody_watching_play_the_round_and_the_hunted_gathers_charges() {
        // every bot-only game on the dev world ended 0 to 0, a tie on the rail each: the hunted never got its stone
        platform.bots.minigames.MinigameBots.enabledOverride = true
        platform.bots.minigames.MinigameBots.countOverride["fog"] = 0
        try {
            val a = FistOfGuthixBots.spawn(Fog.LOBBY_EXIT); val b = FistOfGuthixBots.spawn(Fog.LOBBY_EXIT)
            val m = FogLobby.start(a.player, b.player)
            play(m, a.player, b.player)
            val hunted = m.hunted
            var n = 0
            while (m.round == 1 && m.phase == FogMatch.Phase.PLAYING && m.charges(hunted) == 0 && n++ < 600) settle(a.player, b.player)
            assertTrue(m.charges(hunted) > 0, "the hunted bot gathered nothing in $n ticks (phase ${m.phase}, holds a stone ${m.holdsStone(hunted)}, at ${hunted.location})")
        } finally {
            platform.bots.minigames.MinigameBots.countOverride.remove("fog")
            for (m in FogLobby.matches.toList()) m.forfeit(m.first)
        }
    }

    @Test
    fun a_house_hugger_and_an_elite_run_on_until_they_are_hurt_and_a_brawler_never_shelters() {
        // inside a house the stone gathers nothing: sheltering at full health, the best bots stored the fewest charges
        platform.bots.minigames.MinigameBots.enabledOverride = true
        platform.bots.minigames.MinigameBots.countOverride["fog"] = 0
        try {
            fun bot(role: FogRole, able: Competence) = FistOfGuthixBots.spawn(Fog.LOBBY_EXIT).also {
                FistOfGuthixBots.refit(it, BotProfile(role.name, Levels.combat(75, 0), 5, 0.8, able)); it.player.fullRestore() }
            val runner = bot(FogRole.RUNNER, Competence.AVERAGE); val elite = bot(FogRole.TANK, Competence.ELITE); val brawler = bot(FogRole.BRAWLER, Competence.SKILLED)
            for (b in listOf(runner, elite, brawler)) assertFalse(FistOfGuthixBots.shelters(b), "${b.profile.role} hides unhurt")
            for (b in listOf(runner, elite, brawler)) b.player.skills.lifepoints = b.maxHp * 2 / 5
            assertTrue(FistOfGuthixBots.shelters(runner)); assertTrue(FistOfGuthixBots.shelters(elite)); assertFalse(FistOfGuthixBots.shelters(brawler))
        } finally { platform.bots.minigames.MinigameBots.countOverride.remove("fog") }
    }

    @Test
    fun with_minigame_bots_on_bots_come_and_one_near_the_persons_level_steps_in_for_them() {
        platform.bots.minigames.MinigameBots.enabledOverride = true
        platform.bots.minigames.MinigameBots.countOverride["fog"] = 2
        TestUtils.getMockPlayer("fog-person").use { p ->
            setAttribute(p, Fog.MET_FIARA, true)
            p.location = Fog.LOBBY_PASSAGE.transform(-1, 0, 0)
            // the bots come while a person is in the cave
            var n = 0
            while (FistOfGuthixBots.bots.size < 2 && n++ < 40) settle(p)
            assertTrue(FistOfGuthixBots.bots.size >= 2, "the cave's bots never came")
            assertTrue(FistOfGuthixBots.bots.all { it.player.isArtificial })
            // and one is matched with the person soon after they go through
            assertTrue(FogLobby.enterWaitingRoom(p))
            var m: FogMatch? = null
            while (m == null && n++ < 80) { settle(p, *FistOfGuthixBots.bots.map { it.player }.toTypedArray()); m = FogMatch.of(p) }
            assertNotNull(m, "no bot stepped in for the waiting person")
            assertTrue(m!!.opponent(p).isArtificial)
            assertTrue(Math.abs(FogLobby.level(m.opponent(p)) - FogLobby.level(p)) <= FogRules.MATCH_LEVELS * 2, "matched far off the person's level")
            m.forfeit(p)
            settle(p)
        } 
        platform.bots.minigames.MinigameBots.countOverride.remove("fog")
    }

    @Test
    fun most_of_the_bots_are_in_a_game_or_waiting_for_one_and_the_rest_stay_in_the_lobby() {
        platform.bots.minigames.MinigameBots.enabledOverride = true
        platform.bots.minigames.MinigameBots.countOverride["fog"] = 20
        try {
            assertEquals(17, FistOfGuthixBots.wantCommitted())
            var n = 0
            while (n++ < 200 && FistOfGuthixBots.bots.count { FistOfGuthixBots.committed(it) } < 12) settle(*FistOfGuthixBots.bots.map { it.player }.toTypedArray())
            val committed = FistOfGuthixBots.bots.count { FistOfGuthixBots.committed(it) }
            assertTrue(committed >= 12, "only $committed of 20 bots were in a game or queued")
            assertTrue(committed <= 17, "$committed of 20 bots left the lobby: it should keep a few")
        } finally {
            platform.bots.minigames.MinigameBots.countOverride.remove("fog")
            for (m in FogLobby.matches.toList()) m.forfeit(m.first)
        }
    }

    @Test
    fun a_hunted_bot_circles_on_its_own_ring_and_never_picks_a_tile_someone_is_on() {
        TestUtils.getMockPlayer("fog-tile-a").use { a -> TestUtils.getMockPlayer("fog-tile-b").use { b ->
            val spot = Fog.freeNear(Fog.FIST.transform(6, 0, 0), 3)
            a.location = spot
            assertEquals(spot, FistOfGuthixBots.openTile(spot, a), "its own tile counted as taken")
            assertNotEquals(spot, FistOfGuthixBots.openTile(spot, b), "a tile someone stands on was offered")
            val bot = FistOfGuthixBots.spawn()
            assertTrue(FistOfGuthixBots.ring(bot) in 2..16, "a ring outside the 15-charge circle")
            assertEquals(FistOfGuthixBots.ring(bot), FistOfGuthixBots.ring(bot), "the ring changed between decisions")
        } }
    }

    @Test
    fun rigor_and_augury_are_unlocked_by_reggies_scrolls_and_replace_the_older_boosts() {
        TestUtils.getMockPlayer("fog-scroll").use { p ->
            strong(p)
            p.skills.rechargePrayerPoints()
            val rigor = core.game.node.entity.player.link.prayer.PrayerType.RIGOR
            val augury = core.game.node.entity.player.link.prayer.PrayerType.AUGURY
            val eagle = core.game.node.entity.player.link.prayer.PrayerType.EAGLE_EYE
            val steel = core.game.node.entity.player.link.prayer.PrayerType.STEEL_SKIN
            // not without the scroll, and the scroll costs tokens
            assertFalse(p.prayer.toggle(rigor), "Rigor without its scroll")
            assertFalse(FogShop.buyGood(p, FogShop.SCROLLS[0]), "a scroll for nothing")
            p.inventory.add(Item(Fog.TOKEN, FogShop.SCROLL_COST * 2))
            assertTrue(FogShop.buyGood(p, FogShop.SCROLLS[0])); assertTrue(FogShop.buyGood(p, FogShop.SCROLLS[1]))
            assertEquals(0, amountInInventory(p, Fog.TOKEN))
            assertTrue(content.skill.prayer.ScrollPrayers.read(p, Item(content.skill.prayer.ScrollPrayers.DEXTEROUS_SCROLL)))
            assertTrue(content.skill.prayer.ScrollPrayers.read(p, Item(content.skill.prayer.ScrollPrayers.ARCANE_SCROLL)))
            assertFalse(inInventory(p, content.skill.prayer.ScrollPrayers.DEXTEROUS_SCROLL), "the scroll was kept")
            // Rigor: 20% ranged attack, 23% ranged strength, 25% defence, and Eagle Eye and Steel Skin go off
            p.prayer.toggle(eagle); p.prayer.toggle(steel)
            assertTrue(p.prayer.toggle(rigor))
            assertEquals(listOf(rigor), p.prayer.active.toList())
            assertEquals(0.2, p.prayer.getSkillBonus(Skills.RANGE), 1e-9)
            assertEquals(0.23, p.prayer.rangedStrengthBonus, 1e-9)
            assertEquals(0.25, p.prayer.getSkillBonus(Skills.DEFENCE), 1e-9)
            // Augury takes Rigor's place: 25% magic (attack and magic defence read the same bonus) and 25% defence
            assertTrue(p.prayer.toggle(augury))
            assertEquals(listOf(augury), p.prayer.active.toList())
            assertEquals(0.25, p.prayer.getSkillBonus(Skills.MAGIC), 1e-9)
            assertEquals(0.25, p.prayer.getSkillBonus(Skills.DEFENCE), 1e-9)
            p.prayer.reset()
        }
    }

    @Test
    fun the_waiting_room_pairs_by_combat_level_and_widens_with_the_wait() {
        TestUtils.getMockPlayer("fog-a").use { a -> TestUtils.getMockPlayer("fog-b").use { b -> TestUtils.getMockPlayer("fog-c").use { c ->
            strong(a); strong(c)
            // Given a 138, a level-3 and another 138 waiting in that order
            for (p in listOf(a, b, c)) FogLobby.queue(p)
            // Then the two 138s are paired and the level 3 waits
            assertEquals(listOf(a to c), FogLobby.pairs())
            FogLobby.waiting.clear()
        } } }
    }

    @Test
    fun a_bot_built_for_a_level_lands_near_it() {
        for (target in intArrayOf(40, 90, 126, 138)) for (role in platform.bots.minigames.fistofguthix.FogRole.values()) {
            val cb = FistOfGuthixBots.combatOf(FistOfGuthixBots.levelsNear(target, role))
            assertTrue(Math.abs(cb - target) <= 6, "a $role built for $target came out level $cb")
        }
    }

    @Test
    fun a_result_against_a_bot_moves_the_rating_a_quarter_as_much() {
        assertEquals(2, FogRules.againstBot(FogRules.ratingWon(0), true))       // 10 -> 2
        assertEquals(12, FogRules.againstBot(FogRules.ratingWon(9_000), true))  // 50 -> 12
        assertEquals(1, FogRules.againstBot(3, true), "a win is worth at least 1")
        assertEquals(-1, FogRules.againstBot(-FogRules.ratingLost(0), false))   // -5 -> -1, toward zero
        assertEquals(0, FogRules.againstBot(-FogRules.TIE_RATING, false))
        assertEquals(-10, FogRules.againstBot(-FogRules.FORFEIT_RATING, false))
    }

    @Test
    fun what_carries_or_stands_in_for_a_banned_thing_is_banned_too() {
        TestUtils.getMockPlayer("fog-pouch").use { p ->
            assertNull(Fog.banned(p))
            for (id in content.skill.slayer.RewardItems.POUCHES + content.skill.slayer.SuperiorItems.IMBUED_HEART + content.skill.herblore.Overload.IDS) {
                p.inventory.add(Item(id))
                assertEquals(id, Fog.banned(p)?.id, "item $id went into the arena")
                p.inventory.clear()
            }
            // a Max cape is fine until an imbued heart is fused into it
            p.equipment.replace(Item(content.skill.skillcapes.MaxCape.CAPES[0]), EquipmentContainer.SLOT_CAPE)
            assertNull(Fog.banned(p))
            setAttribute(p, content.skill.slayer.SuperiorItems.HEART_SET, true)
            assertEquals(content.skill.skillcapes.MaxCape.CAPES[0], Fog.banned(p)?.id)
        }
    }
}
