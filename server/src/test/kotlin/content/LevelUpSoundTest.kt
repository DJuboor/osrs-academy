package content

import MockSession
import TestUtils
import core.ServerConstants
import core.api.playJingle
import core.game.node.entity.skill.LevelUp
import core.game.node.entity.skill.Skills
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** With world.level_up_sound_effect a level up's jingle says it is a sound effect (its packet's first number 0); no other does. */
class LevelUpSoundTest {
    companion object { init { TestUtils.preTestSetup() } }

    @AfterEach fun off() { ServerConstants.LEVEL_UP_SOUND_EFFECT = false }

    /** The first number and the id of the jingles [act] sends. */
    private fun jingles(name: String, act: (core.game.node.entity.player.Player) -> Unit): List<Pair<Int, Int>> = TestUtils.getMockPlayer(name).use { p ->
        p.setAttribute("tutorial:complete", true)
        TestUtils.advanceTicks(2, false)
        val session = p.session as MockSession
        session.receivedPackets.clear()
        act(p)
        TestUtils.advanceTicks(1, false)
        session.receivedPackets.filter { it.opcode == 208 }.map { b ->
            val d = b.payload.map { it.toInt() and 0xFF }
            (d[0] shl 16 or (d[1] shl 8) or d[2]) to (d[4] shl 8 or d[3])
        }
    }

    @Test fun aLevelUpIsASoundEffectWhereTheWorldSaysSo() {
        ServerConstants.LEVEL_UP_SOUND_EFFECT = true
        assertEquals(listOf(0 to 28), jingles("lvlfx") { LevelUp.levelup(it, Skills.AGILITY, 1) })
    }

    @Test fun elsewhereItGoesByTheMusic() = assertEquals(listOf(255 to 28), jingles("lvlmusic") { LevelUp.levelup(it, Skills.AGILITY, 1) })

    @Test fun anotherJingleStaysTheMusics() {
        ServerConstants.LEVEL_UP_SOUND_EFFECT = true
        assertEquals(listOf(255 to 152), jingles("questjingle") { playJingle(it, 152) })
    }
}
