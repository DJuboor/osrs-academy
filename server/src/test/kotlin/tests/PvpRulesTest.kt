package tests

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import content.item.PvpRules
import content.skill.skillcapes.SkillcapeFunctions
import content.skill.slayer.SuperiorItems
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.rs09.consts.Items

/** Rule Q3: the perks that are escapes or power stand down where players fight. */
class PvpRulesTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Test fun theImbuedHeartDoesNothingInAPvpZone() = TestUtils.getMockPlayer("pvp-heart").use { p ->
        p.skills.setStaticLevel(Skills.MAGIC, 99)
        p.skills.setLevel(Skills.MAGIC, 99)
        p.skullManager.isWilderness = true
        SuperiorItems.invigorate(p)
        assertEquals(99, p.skills.getLevel(Skills.MAGIC))
        p.skullManager.isWilderness = false
        SuperiorItems.invigorate(p)
        assertEquals(109, p.skills.getLevel(Skills.MAGIC), "and no cooldown was spent on the refusal")
    }

    @Test fun theDefenceCapeSavesNobodyInAPvpZone() = TestUtils.getMockPlayer("pvp-defcape").use { p ->
        p.skills.setStaticLevel(Skills.HITPOINTS, 99)
        p.equipment.replace(Item(content.skill.skillcapes.MaxCape.CAPE), EquipmentContainer.SLOT_CAPE) // every cape's effects
        p.skills.lifepoints = 5
        p.skullManager.isWilderness = true
        assertFalse(SkillcapeFunctions.defenceCapeSaves(p))
    }
}
