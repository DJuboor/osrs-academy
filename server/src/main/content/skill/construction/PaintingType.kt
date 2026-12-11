package content.skill.construction

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.QuestRepository
import org.rs09.consts.Items

/**
 * Enumerates the various paintings the player can purchase for the Construction skill, as well as their requirements.
 * @author Bishop
 */

enum class PaintingType(val paintingId: Int, val cost: Int = 1000, private val requirement: (Player) -> Boolean = { true }) {

    // academy: the quest checks go through done() below
    ARTHUR(Items.ARTHUR_PORTRAIT_7995,
        requirement = { done(it, Quests.HOLY_GRAIL) }),
    ELENA(Items.ELENA_PORTRAIT_7996,
        requirement = { done(it, Quests.PLAGUE_CITY) }),
    ALVIS(Items.KELDAGRIM_PORTRAIT_7997,
        requirement = { done(it, Quests.THE_GIANT_DWARF) }),
    MISC(Items.MISC_PORTRAIT_7998,
        requirement = { done(it, Quests.THRONE_OF_MISCELLANIA) }),
    DESERT(Items.DESERT_PAINTING_7999,
        cost = 2000,
        requirement = { done(it, Quests.THE_FEUD) && done(it, Quests.THE_GOLEM) &&
                done(it, Quests.THE_TOURIST_TRAP)}),
    ISAFDAR(Items.ISAFDAR_PAINTING_8000,
        cost = 2000,
        requirement = { done(it, Quests.ROVING_ELVES) }),
    KARAMJA(Items.KARAMJA_PAINTING_8001,
        cost = 2000,
        requirement = { done(it, Quests.PIRATES_TREASURE) && done(it, Quests.SHILO_VILLAGE) &&
                done(it, Quests.TAI_BWO_WANNAI_TRIO) }),
    LUMBRIDGE(Items.LUMBRIDGE_PAINTING_8002,
        cost = 2000,
        requirement = { done(it, Quests.COOKS_ASSISTANT) && done(it, Quests.RUNE_MYSTERIES) &&
                done(it, Quests.THE_RESTLESS_GHOST) }),
    MORYTANIA(Items.MORYTANIA_PAINTING_8003,
        cost = 2000,
        requirement = { done(it, Quests.CREATURE_OF_FENKENSTRAIN) && done(it, Quests.GHOSTS_AHOY) &&
                done(it, Quests.HAUNTED_MINE) && done(it, Quests.SHADES_OF_MORTTON) }),
    MAP_SMALL(Items.SMALL_MAP_8004,
        requirement = { getQuestPoints(it) > 50 }),
    MAP_MEDIUM(Items.MEDIUM_MAP_8005,
        requirement = { getQuestPoints(it) > 100 }),
    MAP_LARGE(Items.LARGE_MAP_8006,
        // academy: more than 150 quest points, or every point this world's quests can give when that is fewer
        requirement = { getQuestPoints(it) > 150 || getQuestPoints(it) >= it.questRepository.availablePoints });

    fun eligible(player: Player): Boolean = requirement(player)
}

/**
 * academy: a painting's quest counts as done when the quest isn't implemented here (Holy Grail, The Giant Dwarf, Throne of
 * Miscellania, The Feud, Tai Bwo Wannai Trio, Ghosts Ahoy, Shades of Mort'ton and others), so its painting can be bought;
 * once the quest is added the real requirement applies again.
 */
private fun done(player: Player, quest: Quests): Boolean =
    QuestRepository.getQuests()[quest] == null || isQuestComplete(player, quest)