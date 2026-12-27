package tests

import TestUtils
import com.moandjiezana.toml.Toml
import core.ServerConstants
import core.game.system.config.ServerConfigParser
import platform.market.BotMarket
import platform.scaling.Preset
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** World presets (data/academy/presets.json): Authentic is upstream 2009scape, a config key overrides its dial. */
class PresetTest {
    companion object { init { TestUtils.preTestSetup() } }

    /** Apply [conf], then the test config's preset again. */
    private fun <T> with(conf: String, block: () -> T): T =
        try { Preset.apply(Toml().read(conf)); block() } finally { Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun everyPresetSetsEveryDial() {
        val t = Preset.table()
        val dials = (t["dials"] as Map<*, *>).keys
        assertEquals(listOf("authentic", "classic", "express", "research"), (t["presets"] as Map<*, *>).keys.toList()) // the file's order
        for ((name, p) in t["presets"] as Map<*, *>) assertEquals(dials, ((p as Map<*, *>)["dials"] as Map<*, *>).keys, "$name")
    }

    /** free_construction is Express's alone: there a chair needs no planks and a nexus destination no runes. */
    @Test fun constructionCostsNothingOnExpressOnly() {
        val on = listOf("authentic", "classic", "express", "research").associateWith { p -> with("[world]\npreset = \"$p\"") { platform.scaling.Scaling.freeConstruction } }
        assertEquals(mapOf("authentic" to false, "classic" to false, "express" to true, "research" to false), on)
        TestUtils.getMockPlayer("freebuild").use { player ->
            val chair = content.skill.construction.Decoration.CRUDE_CHAIR
            val varrock = content.skill.construction.PortalNexus.byId(1)!!
            fun materials() = content.skill.construction.PohBuild.hasLevelAndMaterials(player, chair)
            fun destination() = content.skill.construction.PortalNexus.add(player, content.skill.construction.PortalNexus.MARBLE, varrock)
            // Given the tools and the levels, but no planks and no runes
            player.inventory.clear()
            player.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.HAMMER_2347), core.game.node.item.Item(org.rs09.consts.Items.SAW_8794))
            player.skills.setStaticLevel(core.game.node.entity.skill.Skills.MAGIC, 99)
            // Then under this world's preset (2009 rates) neither can be built, and under Express both can
            assertEquals(listOf(false, false), listOf(materials(), destination()))
            assertEquals(listOf(true, true), with("[world]\npreset = \"express\"") { listOf(materials(), destination()) })
            // and the best portal nexus: built outright and upgraded for nothing on Express, by upgrading for its materials elsewhere
            val crystal = content.skill.construction.Decoration.CRYSTALLINE_PORTAL_NEXUS
            player.skills.setStaticLevel(core.game.node.entity.skill.Skills.CONSTRUCTION, 99)
            assertEquals(false, content.skill.construction.ConstructionInterface.buildable(crystal))
            assertTrue(content.skill.construction.PortalNexus.upgradeRefusal(player, crystal)!!.startsWith("You need 2 x"))
            with("[world]\npreset = \"express\"") {
                assertEquals(true, content.skill.construction.ConstructionInterface.buildable(crystal))
                assertEquals(null, content.skill.construction.PortalNexus.upgradeRefusal(player, crystal))
            }
        }
    }

    /** skill_xp and smithing_ticks are Express's alone: there Smithing, Firemaking and Hunter earn 3x the XP an action
     *  that any other skill earns at the world's rate, and an anvil or a furnace takes a tick. */
    @Test fun smithingFiremakingAndHunterGoFasterOnExpressOnly() {
        for (p in listOf("authentic", "classic", "research")) with("[world]\npreset = \"$p\"") {
            assertEquals(listOf(1.0, 1.0, 1.0), listOf(core.game.node.entity.skill.Skills.SMITHING, core.game.node.entity.skill.Skills.FIREMAKING, core.game.node.entity.skill.Skills.HUNTER).map { slot -> platform.scaling.Scaling.skillXp(slot) }, p)
            assertEquals(4, platform.scaling.Scaling.smithingTicks(4), p)
        }
        with("[world]\npreset = \"express\"") {
            assertEquals(1, platform.scaling.Scaling.smithingTicks(4)); assertEquals(1, platform.scaling.Scaling.smithingTicks(5))
            TestUtils.getMockPlayer("xpfast").use { player ->
                player.skills.addExperience(core.game.node.entity.skill.Skills.WOODCUTTING, 10.0, true)
                player.skills.addExperience(core.game.node.entity.skill.Skills.FIREMAKING, 10.0, true)
                assertEquals(3.0, player.skills.getExperience(core.game.node.entity.skill.Skills.FIREMAKING) / player.skills.getExperience(core.game.node.entity.skill.Skills.WOODCUTTING), 0.01)
            }
        }
    }

    /** The anvil makes what it is asked for at either pace: on Express (one tick an item) as on 2009's (four). */
    @Test fun anAnvilSmithsOnExpressAndAtTwoThousandNinesPace() {
        for ((preset, ticks) in listOf("express" to 6, "authentic" to 20)) with("[world]\npreset = \"$preset\"") {
            TestUtils.getMockPlayer("anvil$preset").use { player ->
                player.skills.setStaticLevel(core.game.node.entity.skill.Skills.SMITHING, 99)
                player.inventory.clear()
                player.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.HAMMER_2347), core.game.node.item.Item(org.rs09.consts.Items.BRONZE_BAR_2349, 3))
                val dagger = content.skill.smithing.Bars.BRONZE_DAGGER
                player.pulseManager.run(content.skill.smithing.SmithingPulse(player, core.game.node.item.Item(dagger.product, 3), dagger, 3))
                TestUtils.advanceTicks(ticks, false)
                assertEquals(3, platform.scaling.Batching.held(player, dagger.product), "three daggers, a batch's extras noted, on $preset in $ticks ticks")
                assertEquals(0, player.inventory.getAmount(org.rs09.consts.Items.BRONZE_BAR_2349))
            }
        }
    }

    /** gwd_calm is Express's alone: there a God Wars follower does not pick an unprotected player as its target. */
    @Test fun godWarsFollowersLeaveAPlayerBeOnExpressOnly() {
        val on = listOf("authentic", "classic", "express", "research").associateWith { p -> with("[world]\npreset = \"$p\"") { platform.scaling.Scaling.gwdCalm } }
        assertEquals(mapOf("authentic" to false, "classic" to false, "express" to true, "research" to false), on)
        TestUtils.getMockPlayer("gwdcalm").use { player ->
            player.equipment.clear() // no god's item worn: every faction's enemy
            fun attacked() = content.area.trollheim.GodWarsFaction.values().map { content.area.trollheim.GodWarsNPC.attacksFirst(it, player) }
            assertEquals(List(4) { true }, attacked())
            assertEquals(List(4) { false }, with("[world]\npreset = \"express\"") { attacked() })
        }
    }

    /** abyss_aggressive is Express's alone: there the Abyss's creatures attack a maxed player, whom a leech and a guardian leave be elsewhere. */
    @Test fun theAbyssAttacksEveryCombatLevelOnExpressOnly() {
        val spot = core.game.world.map.Location(3040, 4842, 0)
        TestUtils.getMockPlayer("abyssmaxed", rights = core.game.node.entity.player.info.Rights.REGULAR_PLAYER).use { player ->
            for (skill in 0..6) player.skills.setStaticLevel(skill, 99)
            player.skills.updateCombatLevel()
            player.location = spot
            fun attackers() = listOf(2263, 2264, 2265).filter { id ->
                val npc = content.skill.runecrafting.AbyssalNPC(id, spot)
                npc.init()
                npc.aggressiveHandler.chanceRatio = 10
                npc.aggressiveHandler.selectTarget().also { npc.clear() }
            }
            assertEquals(listOf(2265), attackers(), "2009's rule: only the walker, level 81, reaches up to 126")
            assertEquals(listOf(2263, 2264, 2265), with("[world]\npreset = \"express\"") { attackers() })
        }
    }

    /** Daemonheim's dials are Express's alone: a floor's XP 5 times, its tokens 10 times, and floors open by level. */
    @Test fun daemonheimPaysMoreAndOpensFloorsByLevelOnExpressOnly() {
        val set = listOf("authentic", "classic", "express", "research").associateWith { p ->
            with("[world]\npreset = \"$p\"") { platform.scaling.Scaling.run { Triple(dgXp, dgTokens, dgFloorsByLevel) } }
        }
        val plain = Triple(1.0, 1.0, false)
        assertEquals(mapOf("authentic" to plain, "classic" to plain, "express" to Triple(5.0, 10.0, true), "research" to plain), set)
    }

    /** Where a Fight Caves run starts later than wave 1 (Express: 31), TzHaar-Mej-Jal says so; at wave 1 nothing is added. */
    @Test fun theFightCavesKeeperSaysWhereTheFightStarts() {
        assertEquals(null, content.area.tzhaar.TzhaarFightCavesPlugin.startLine())
        assertEquals("Here the fight starts at wave 31 of 63.", with("[world]\npreset = \"express\"") { content.area.tzhaar.TzhaarFightCavesPlugin.startLine() })
    }

    /** Where the dial completes an account's quests (Express), Herblore starts at 5, as Druidic Ritual starts the skill; a higher level stays. */
    @Test fun questsCompleteStartsHerbloreAtFive() {
        val herblore = core.game.node.entity.skill.Skills.HERBLORE
        TestUtils.getMockPlayer("herbfive").use { player ->
            player.setAttribute("tutorial:complete", true)
            player.skills.setStaticLevel(herblore, 1)
            content.quest.QuestsComplete().login(player)
            assertEquals(1, player.skills.getStaticLevel(herblore), "this world's preset leaves it")
            val atFive = with("[world]\npreset = \"express\"") { content.quest.QuestsComplete().login(player); player.skills.getExperienceByLevel(5).toDouble() }
            assertEquals(5, player.skills.getStaticLevel(herblore))
            assertEquals(atFive, player.skills.getExperience(herblore), 0.5) // level 5's experience on Express's curve
            player.skills.setStaticLevel(herblore, 40)
            with("[world]\npreset = \"express\"") { content.quest.QuestsComplete().login(player) }
            assertEquals(40, player.skills.getStaticLevel(herblore))
        }
    }

    /**
     * Plague City's scroll teaches the Ardougne Teleport, The Giant Dwarf's end lets the Keldagrim carts take you, and The
     * Temple at Senntisten's hymnal, read, opens the curses; where the dial completes the quests all three are had at login.
     */
    @Test fun questsCompleteTeachesTheArdougneTeleportAndOpensTheKeldagrimCarts() {
        val learnt = content.quest.plaguecity.PlagueCityListeners.ARDOUGNE_TELE_ATTRIBUTE
        TestUtils.getMockPlayer("ardytele").use { player ->
            player.setAttribute("tutorial:complete", true)
            content.quest.QuestsComplete().login(player)
            assertTrue(!core.api.getAttribute(player, learnt, false), "this world's preset leaves it")
            with("[world]\npreset = \"express\"") { content.quest.QuestsComplete().login(player) }
            assertTrue(core.api.getAttribute(player, learnt, false))
            assertTrue(content.quest.thegiantdwarf.TheGiantDwarfListeners.ridesWithoutQuest(player), "the carts still say visit Keldagrim first")
            assertTrue(content.skill.prayer.AncientCurses.canCurse(player), "the hymnal read: the Altar of Zaros gives the curses")
        }
    }

    /** Where the dial completes Shield of Arrav, the account joins one gang at random, so that hideout's door opens; a gang joined stays. */
    @Test fun questsCompleteJoinsOneShieldOfArravGang() {
        TestUtils.getMockPlayer("arravgang").use { player ->
            player.setAttribute("tutorial:complete", true)
            content.quest.QuestsComplete().login(player)
            assertTrue(!content.quest.shieldofarrav.ShieldofArrav.isPhoenix(player) && !content.quest.shieldofarrav.ShieldofArrav.isBlackArm(player), "this world's preset leaves it")
            with("[world]\npreset = \"express\"") { content.quest.QuestsComplete().login(player) }
            val phoenix = content.quest.shieldofarrav.ShieldofArrav.isPhoenix(player)
            assertTrue(phoenix != content.quest.shieldofarrav.ShieldofArrav.isBlackArm(player), "exactly one gang")
            repeat(5) { with("[world]\npreset = \"express\"") { content.quest.QuestsComplete().login(player) } }
            assertEquals(phoenix, content.quest.shieldofarrav.ShieldofArrav.isPhoenix(player), "the gang stays at later logins")
            assertTrue(phoenix != content.quest.shieldofarrav.ShieldofArrav.isBlackArm(player))
        }
    }

    @Test fun authenticIsUpstream() = with("[world]\npreset = \"authentic\"") {
        assertEquals("authentic", Preset.name)
        assertEquals(600L, ServerConstants.TICK_MS)
        assertEquals(1.0, ServerConstants.XP_MULTIPLIER)
        assertEquals(7.0, ServerConstants.XP_CURVE_DIVISOR)
        assertEquals(1.0, ServerConstants.SKILL_SUCCESS_MULTIPLIER)
        assertEquals(false, ServerConstants.RANDOM_EVENTS) // off in every preset until residents handle them; a player opts in
        assertEquals(0, BotMarket.bid(org.rs09.consts.Items.COAL_453)) // the bots only sell
        assertEquals(500_000, BotMarket.PAYOUT_CAP) // no shop pays over the cap, on Authentic too (rule E5)
        assertEquals(1.0, platform.scaling.Scaling.slayerPoints) // 2009's points
        assertTrue(Preset.overrides.isEmpty())
    }

    @Test fun theOwnersChoiceWinsFromTheNextStart() = try {
        assertThrows(IllegalArgumentException::class.java) { Preset.save("fast", emptyMap<String, Any>()) }
        assertThrows(IllegalArgumentException::class.java) { Preset.save("classic", mapOf("random_events" to 1L)) }
        val saved = Preset.save("classic", mapOf("xp_multiplier" to 12.0, "xp_curve_divisor" to 9L)) // the second is the preset's own
        assertEquals(mapOf("xp_multiplier" to 12.0), saved["overrides"])
        with("[world]\npreset = \"express\"\nxp_multiplier = 5.0") {
            assertEquals("classic" to "owner", Preset.name to Preset.source)
            assertEquals(12.0, ServerConstants.XP_MULTIPLIER)
            assertEquals(400L, ServerConstants.TICK_MS) // the owner's preset's tick, not the config's
            assertEquals(mapOf("xp_multiplier" to 12.0), Preset.overrides)
        }
        // the minigame switches (the staff portal's): the owner's beat the config's from the next start, a save without them keeps them
        assertThrows(IllegalArgumentException::class.java) { Preset.save("classic", emptyMap<String, Any>(), flags = mapOf("enable_castle_wars" to 1L)) }
        Preset.save("classic", emptyMap<String, Any>(), flags = mapOf("enable_castle_wars" to false))
        Preset.save("classic", mapOf("xp_multiplier" to 12.0))
        with("[world]\nenable_castle_wars = true\nenable_fist_of_guthix = true") {
            assertEquals(false, Preset.flag("enable_castle_wars", Toml().read("[world]\nenable_castle_wars = true"), true))
            assertEquals(true, Preset.flag("enable_fist_of_guthix", Toml().read("[world]\nenable_fist_of_guthix = true"), false), "a switch the owner left is the config's")
        }
    } finally { Preset.forget(); Preset.apply(ServerConfigParser.tomlData!!) }

    @Test fun onlyAWorldOwnerMaySave() {
        assertEquals(emptyList<String>(), platform.live.WorldPreset.owners) // the test world names none
        assertEquals(false, platform.live.WorldPreset.owner("owner", "anything"))
    }

    /**
     * The owner's client asks /api/world/staff with its session key and login secret, never the password:
     * an owner's session gets the owners, a player's is refused, and so is the key without the secret.
     * The world tells only the owner's client that it is one (varp 3998), so no other client asks at all.
     */
    @Test fun theStaffRouteTakesAnOwnersSessionWithoutThePassword() {
        val conf = ServerConfigParser.tomlData
        val file = java.io.File.createTempFile("operator", ".token").apply { writeText("s3cret") }
        val (wasFile, wasOpen) = platform.live.Access.file to platform.live.Access.open
        val boss = TestUtils.getMockPlayer("staffboss")
        val pleb = TestUtils.getMockPlayer("staffpleb")
        val store = try { core.auth.Auth.storageProvider } catch (e: UninitializedPropertyAccessException) { null }
        try {
            core.auth.Auth.storageProvider = core.storage.InMemoryStorageProvider() // the owners' answer lists the staff
            ServerConfigParser.tomlData = Toml(conf).read("[world]\nowners = [\"staffboss\"]")
            platform.live.Access.file = { file }; platform.live.Access.open = { false }
            platform.agent.Mcp.start(0)
            platform.agent.Mcp.context("/api/world/staff") { platform.live.WorldPreset.staff(it) }
            val secret = "0123456789abcdef0123456789abcdef"
            boss.session.loginSecret = secret; pleb.session.loginSecret = secret
            val bossKey = platform.live.Access.issue(boss)
            val plebKey = platform.live.Access.issue(pleb)
            assertEquals(1, core.api.getVarp(boss, platform.live.Access.VARP_OWNER))
            assertEquals(0, core.api.getVarp(pleb, platform.live.Access.VARP_OWNER))
            // a client's config is one world's: the world played says its own tick and level curve
            assertEquals(core.ServerConstants.TICK_MS.toInt(), core.api.getVarp(pleb, platform.live.Access.VARP_TICK))
            assertEquals((core.ServerConstants.XP_CURVE_DIVISOR * 100).toInt(), core.api.getVarp(pleb, platform.live.Access.VARP_CURVE))
            fun post(name: String, key: String?, secret: String?): Int {
                val c = java.net.URL("http://127.0.0.1:${platform.agent.Mcp.port}/api/world/staff").openConnection() as java.net.HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true
                key?.let { c.setRequestProperty(platform.live.Access.KEY_HEADER, it) }
                secret?.let { c.setRequestProperty(platform.live.Access.LOGIN_HEADER, it) }
                c.outputStream.use { it.write("""{"username":"$name"}""".toByteArray()) }
                return c.responseCode
            }
            assertEquals(200, post("staffboss", bossKey, secret))
            assertEquals(401, post("staffboss", bossKey, "f".repeat(32)), "the key without the login's secret")
            assertEquals(403, post("staffpleb", plebKey, secret), "a player who is not an owner")
            // the public proxy passes the route (deploy/config.py PUBLIC_PATHS): nothing but an owner's login opens it
            assertEquals(403, post("staffboss", null, null), "an owner's name and nothing else")
            assertEquals(403, post("staffboss", bossKey, null), "the key without the login header falls to the password path")
            assertEquals(401, post("staffboss", null, secret), "the login header without the key")
        } finally {
            platform.live.Access.revoke(boss); platform.live.Access.revoke(pleb)
            platform.live.Access.file = wasFile; platform.live.Access.open = wasOpen; file.delete(); ServerConfigParser.tomlData = conf
            store?.let { core.auth.Auth.storageProvider = it }
        }
    }

    /** A report is a line of the reports file, and the staff route's list shows the newest first. */
    @Test fun aReportLandsInTheReportsFile() {
        val file = java.io.File.createTempFile("reports", ".jsonl").also { it.delete() }
        try {
            platform.live.Reports.add("alice", "spammer", "ADVERISTING", false, file)
            platform.live.Reports.add("bob", "scammer", "ITEM_SCAMMING", true, file)
            val latest = platform.live.Reports.latest(file).map { it as Map<*, *> }
            assertEquals(listOf("scammer", "spammer"), latest.map { it["target"] })
            assertEquals(listOf("bob", "ITEM_SCAMMING", true), listOf(latest[0]["reporter"], latest[0]["rule"], latest[0]["muted"]))
        } finally { file.delete() }
    }

    /** An owner's name is never registered from the network: the agent layer's first use of it is refused, and so is the register screen. */
    @Test fun anOwnersNameIsNeverAutoRegistered() {
        val conf = ServerConfigParser.tomlData
        val auto = ServerConstants.AUTO_REGISTER
        val was = try { core.auth.Auth.authenticator } catch (e: UninitializedPropertyAccessException) { null }
        try {
            ServerConfigParser.tomlData = Toml().read("[world]\nowners = [\"Big Boss\"]")
            ServerConstants.AUTO_REGISTER = true
            assertTrue(platform.live.WorldPreset.ownerName("big_boss") && !platform.live.WorldPreset.ownerName("bigboss"))
            val store = core.storage.InMemoryStorageProvider()
            core.auth.Auth.authenticator = core.auth.ProductionAuthenticator().also { it.configureFor(store) }
            assertEquals(core.auth.AuthResponse.InvalidCredentials, platform.agent.Agents.credentials("big_boss", "first-come").first)
            assertEquals(false, store.checkUsernameTaken("big_boss"))
            assertEquals(core.auth.AuthResponse.Success, platform.agent.Agents.credentials("someone", "a-password").first) // anyone else still registers
        } finally { ServerConfigParser.tomlData = conf; ServerConstants.AUTO_REGISTER = auto; was?.let { core.auth.Auth.authenticator = it } }
    }

    /** Wrong guesses are counted per address and in all; a blocked address is free again once they age out. */
    @Test fun wrongGuessesAreLimitedPerAddressAndInAll() {
        var now = 0L
        val g = platform.live.Guesses(perAddress = 2, inAll = 3, windowMs = 1000) { now }
        g.wrong("a"); assertEquals(false, g.blocked("a"))
        g.wrong("a"); assertEquals(true, g.blocked("a")); assertEquals(false, g.blocked("b"))
        g.wrong("b"); assertEquals(true, g.blocked("c"), "the cap in all")
        now = 1001; assertEquals(false, g.blocked("a"))
    }

    @Test fun aConfigKeyOverridesItsDial() = with("[world]\npreset = \"express\"\nxp_multiplier = 5.0\ntick_ms = 600") {
        assertEquals(5.0, ServerConstants.XP_MULTIPLIER)
        assertEquals(10.0, ServerConstants.XP_CURVE_DIVISOR)
        assertEquals(600L, ServerConstants.TICK_MS)
        assertEquals(mapOf("xp_multiplier" to 5.0, "tick_ms" to 600L), Preset.overrides)
    }
}
