package content

import TestUtils
import content.minigame.clanwars.CWChallengeOption
import content.minigame.clanwars.ClanWarsActivityPlugin
import content.minigame.clanwars.ClanWarsChallengeRoom
import content.minigame.clanwars.ClanWarsSetup
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.communication.ClanRank
import core.game.system.communication.ClanRepository
import core.game.world.map.Location
import core.net.packet.PacketProcessor
import core.net.packet.`in`.Packet
import core.plugin.ClassScanner
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import platform.bots.minigames.MinigameBots
import platform.bots.minigames.clanwars.ClanWarsBots

/** A person's side of a clan war: as strong as the clan they picked, whatever their own level, and its calls. */
class ClanWarsSidesTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            core.game.ge.GEDB.init("ge_test.db")
            for (s in listOf(content.skill.magic.IceSpells(), content.skill.magic.BloodSpells(), content.skill.magic.FireSpell(), content.skill.magic.WaterSpell(), content.skill.magic.AirSpell(), content.skill.magic.EarthSpell(), content.skill.magic.SmokeSpells(), content.skill.magic.ShadowSpells())) s.newInstance(null)
            ActivityManager.register(ClanWarsActivityPlugin())
            ClassScanner.definePlugin(ClanWarsChallengeRoom())
        }
    }

    @AfterEach fun off() {
        for (c in ClanWarsBots.clans) (c.repo?.clanWar as? ClanWarsActivityPlugin)?.finish(null, 2, 2)
        TestUtils.advanceTicks(3, false)
        MinigameBots.enabledOverride = false; MinigameBots.countOverride.clear()
        ClanWarsBots.clear()
        ClanWarsBots.botWarEverySeconds = 120..300
        ClanWarsActivityPlugin.countdownSeconds = 120
    }

    private fun until(max: Int, what: String, cond: () -> Boolean) {
        for (i in 0 until max) { if (cond()) return; ClanWarsBots.tick(); TestUtils.advanceTicks(1, false) }
        fail<Unit>("not within $max ticks: $what")
    }

    private fun Player.combat() = properties.currentCombatLevel

    @Test fun a_level_fifty_person_has_a_clan_to_war_and_a_side_as_strong_as_it() {
        platform.rl.Seed.seed(1)
        MinigameBots.enabledOverride = true
        for (k in MinigameBots.DEFAULTS.keys) MinigameBots.countOverride[k] = 0
        MinigameBots.countOverride["clanwars"] = 43
        MinigameBots.countOverride["clanwars_crowd"] = 10
        ClanWarsBots.botWarEverySeconds = 10_000..10_000
        ClanWarsActivityPlugin.countdownSeconds = 60
        TestUtils.getMockPlayer("cws-mid").use { me ->
            for (s in 0 until Skills.NUM_SKILLS) { me.skills.setStaticLevel(s, 40); me.skills.setLevel(s, 40) }
            me.skills.updateCombatLevel()
            val mine = ClanRepository(me.name).also { it.name = "Mids"; it.joinRequirement = ClanRank.NONE; ClanRepository.getClans()[me.name] = it }
            me.communication.clan = mine; mine.enter(me); me.location = Location(3271, 3684, 0)
            until(400, "every clan in the hall") { ClanWarsBots.bots.size == 53 && ClanWarsBots.clans.take(4).all { it.leader != null } }
            // Given the free-to-play clan, near the person's level
            val clan = ClanWarsBots.clans.single { it.spec.name == "F2P Warlords" }
            val levels = ClanWarsBots.members(clan).map { it.player.combat() }
            assertTrue(levels.all { it <= me.combat() + 20 } && levels.count { Math.abs(it - me.combat()) <= 15 } >= 4, "a level ${me.combat()} person's clan to war: $levels")
            // When the person wars it ten a side, and it has eight
            var asked = 0
            until(180, "the challenge taken") {
                if (asked++ % 60 == 0 && !ClanWarsSetup.isPending(mine)) CWChallengeOption.OPTION.handler.handle(me, clan.leader!!.player, "challenge")
                ClanWarsSetup.isPending(mine)
            }
            for (button in intArrayOf(2, 2, 4)) { PacketProcessor.enqueue(Packet.ContinueOption(me, 234, button, -1, 0)); ClanWarsBots.tick(); TestUtils.advanceTicks(1, false) }
            val war = mine.clanWar as ClanWarsActivityPlugin
            val my = war.sideOf(me)!!
            until(90, "eight a side in the arena: ${war.fighters.map { it.size }}") { war.fighters.all { it.size == 8 } }
            until(2, "refitted") { war.fighters[my].none { p -> p !== me && ClanWarsBots.bots.any { it.player === p && it.memory["own"] == null } } }
            // Then the two sides are as strong as each other
            val sides = listOf(war.fighters[my], war.fighters[1 - my]).map { s -> s.map { it.combat() } }
            assertTrue(Math.abs(sides[0].average() - sides[1].average()) <= 4, "sides of $sides")
            val helpers = ClanWarsBots.bots.filter { it.player in war.fighters[my] }
            // and the enemy the person is on is their side's call, for as long as they are on it
            until(150, "the battle begins") { war.started }
            val foe = war.fighters[1 - my].first()
            foe.location = me.location.transform(1, 0, 0)
            me.properties.combatPulse.attack(foe)
            until(10, "the person's target called") { ClanWarsBots.call(war, my) === foe }
            me.properties.combatPulse.stop(); me.location = Location(3271, 3684, 0).also { war.fighters[my].remove(me) }
            until(60, "the call has run out") { ClanWarsBots.call(war, my) !== foe }
            // and everyone is themselves again after it
            war.finish(null, 2, 2)
            until(20, "the war is over") { mine.clanWar == null }
            until(5, "their own levels back") { helpers.all { it.memory["own"] == null && it.profile.levels.getValue(Skills.ATTACK) == it.player.skills.getStaticLevel(Skills.ATTACK) } }
        }
    }
}
