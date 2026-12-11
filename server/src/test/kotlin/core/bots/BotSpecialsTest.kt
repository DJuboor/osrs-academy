package core.bots

import TestUtils
import core.game.container.impl.EquipmentContainer
import core.game.global.action.EquipHandler
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.Rights
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.plugin.ClassScanner
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.rs09.consts.Items
import platform.bots.minigames.BotProfile
import platform.bots.minigames.Competence
import platform.bots.minigames.Gear
import platform.bots.minigames.MinigameBot

/** The minigame bots' kits and special switches: the engine slips the kernel copied. */
class BotSpecialsTest {
    companion object {
        init {
            TestUtils.preTestSetup()
            ClassScanner.loadContentInterface(EquipHandler())
            ClassScanner.loadContentInterface(content.item.ItemQuestRequirementListener())
        }
    }

    private fun bot(p: Player) = MinigameBot(p, BotProfile("PKER", emptyMap(), 0, 0.5, Competence.SKILLED))

    private fun levels(p: Player, attack: Int, defence: Int = attack) {
        p.skills.setStaticLevel(Skills.ATTACK, attack); p.skills.setLevel(Skills.ATTACK, attack)
        p.skills.setStaticLevel(Skills.DEFENCE, defence); p.skills.setLevel(Skills.DEFENCE, defence)
    }

    /** A fight's tick, enough of them for the bot's one-in-three habit on a hurt target to come round. */
    private fun spec(bot: MinigameBot, foe: Player, ticks: Int = 60) {
        bot.player.properties.combatPulse.setVictim(foe)
        foe.skills.lifepoints = 1
        repeat(ticks) { bot.specials() }
    }

    @Test fun aNewKitWithoutASpecialForgetsTheLastOnes() {
        TestUtils.getMockPlayer("bot-kit-spec", rights = Rights.REGULAR_PLAYER).use { p ->
            levels(p, 1)
            p.setAttribute(Gear.SPEC, Items.DRAGON_CLAWS_14484)
            Gear.dress(p, 1)
            assertNull(p.getAttribute<Int>(Gear.SPEC, null))
        }
    }

    @Test fun aTierFiveBotGetsNoDaggerItCannotWield() {
        TestUtils.getMockPlayer("bot-kit-dds", rights = Rights.REGULAR_PLAYER).use { p ->
            levels(p, 45)
            repeat(60) {
                p.inventory.clear(); p.equipment.clear()
                Gear.dress(p, 5)
                assertFalse(p.inventory.containsItem(Item(Items.DRAGON_DAGGER_1215)), "a dragon dagger at 45 Attack")
            }
        }
    }

    @Test fun aSpecialItCannotWieldLeavesTheBarOffAndTheMainInHand() {
        TestUtils.getMockPlayer("bot-spec-refused", rights = Rights.REGULAR_PLAYER).use { p ->
            TestUtils.getMockPlayer("bot-spec-refused-foe").use { foe ->
                levels(p, 1)
                p.equipment.replace(Item(Items.RUNE_SCIMITAR_1333), EquipmentContainer.SLOT_WEAPON)
                p.inventory.add(Item(Items.DRAGON_DAGGER_1215))
                p.setAttribute(Gear.MAIN, Items.RUNE_SCIMITAR_1333); p.setAttribute(Gear.SPEC, Items.DRAGON_DAGGER_1215)
                p.settings.specialEnergy = 100
                spec(bot(p), foe)
                assertEquals(Items.RUNE_SCIMITAR_1333, p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id)
                assertFalse(p.settings.isSpecialToggled, "the bar on with the main in hand")
            }
        }
    }

    @Test fun aQuestLockedMainIsTakenBackAfterTheSpecial() {
        TestUtils.getMockPlayer("bot-spec-back", rights = Rights.REGULAR_PLAYER).use { p ->
            TestUtils.getMockPlayer("bot-spec-back-foe").use { foe ->
                levels(p, 99)
                // Given a bot just after its special: the dagger in hand, its scimitar in the pack, the energy spent
                p.equipment.replace(Item(Items.DRAGON_DAGGER_1215), EquipmentContainer.SLOT_WEAPON)
                p.inventory.add(Item(Items.DRAGON_SCIMITAR_4587))
                p.setAttribute(Gear.MAIN, Items.DRAGON_SCIMITAR_4587); p.setAttribute(Gear.SPEC, Items.DRAGON_DAGGER_1215)
                p.settings.specialEnergy = 0
                // When it goes back to its main: the scimitar, which Wield refuses without Monkey Madness
                spec(bot(p), foe, 1)
                assertEquals(Items.DRAGON_SCIMITAR_4587, p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id)
                assertEquals(1, p.inventory.getAmount(Items.DRAGON_DAGGER_1215))
            }
        }
    }
}
