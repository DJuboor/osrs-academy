package content.quest.holygrail

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * Holy Grail (2002): King Arthur sends his new knight after the Grail. Merlin points at Entrana and at Galahad; the
 * crone on Entrana names the six heads and the whistles; Galahad's napkin makes the whistles in Draynor Manor
 * visible; a whistle blown under the tower on Karamja crosses to the Fisher King's realm, where the Black Knight
 * Titan falls only to Excalibur and a bell opens the castle. The Fisher King wants his son: Arthur's golden feather
 * points at a sack in the Goblin Village, Percival takes a whistle home, the land heals and the Grail can be taken.
 *
 * Built by the content README's method. Stages, object and item logic and dialogue are the 2004 script
 * (`archive/LostCity/.../quest_grail` and the Camelot, Seers and Entrana area scripts); the step order is the OSRS
 * quest helper's; the stage numbers are the quest's own config values (varp 5), so the helper's steps key on them
 * unchanged.
 */
@Initializable
class HolyGrail : Quest(Quests.HOLY_GRAIL, 76, 75, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        /** The quest's config: the stage itself while in progress, 10 when complete. */
        const val VARP = 5
        const val VARP_COMPLETE = 10

        const val STARTED = 2             // Arthur: speak to Merlin in his workshop
        const val SPOKEN_MERLIN = 3       // Merlin: a holy island, and Galahad
        const val SPOKEN_CRONE = 4        // the crone: the six heads and the whistles
        const val FAILED_TITAN = 7        // the titan would not die: a weapon is needed
        const val FINDING_PERCIVAL = 8    // the Fisher King asks for his son
        const val GIVEN_WHISTLE = 9       // Percival has a whistle: the land is healed and the Grail can be taken
        const val COMPLETE = 100

        // Items. 2004's ids, unchanged in this cache.
        const val NAPKIN = 15
        const val WHISTLE = 16
        const val BELL = 17
        const val FEATHER = 18
        const val GRAIL = 19
        const val EXCALIBUR = 35
        const val TEA = 1978

        // People
        const val GRAIL_MAIDEN = 210
        const val SIR_PERCIVAL = 211
        const val KING_PERCIVAL = 212
        const val MERLIN = 213            // Merlin in his workshop (249 is Merlin fresh out of the crystal)
        const val UNHAPPY_PEASANT = 214
        const val HAPPY_PEASANT = 215
        const val HIGH_PRIEST = 216
        const val CRONE = 217
        const val GALAHAD = 218
        const val FISHERMAN = 219
        const val FISHER_KING = 220
        const val TITAN = 221
        const val KING_ARTHUR = 251

        // Objects, each confirmed by tile
        const val WHISTLE_DOOR = 22       // Draynor Manor top floor, 3106,3361,2
        const val SACKS = 23              // Goblin Village, 2962,3505,0
        const val MERLIN_DOOR = 24        // Camelot upstairs, 2764,3503,1

        /** The Fisher King's realm: the dying land is the east copy, the healed land the west. */
        val UNDER_TOWER: Location = Location.create(2742, 3236, 0)
        val DYING_REALM: Location = Location.create(2806, 4715, 0)
        val HEALED_REALM: Location = Location.create(2678, 4715, 0)
        val WHISTLE_TABLE: Location = Location.create(3107, 3359, 2)
        val BELL_SPOT: Location = Location.create(2762, 4694, 0)
        val INSIDE_CASTLE: Location = Location.create(2761, 4692, 0)
        val SACK: Location = Location.create(2962, 3505, 0)
        val TITAN_TILE: Location = Location.create(2791, 4722, 0)

        fun underTower(l: Location) = l.z == 0 && l.x in 2740..2743 && l.y in 3234..3237
        fun inRealm(l: Location) = l.x in 2624..2815 && l.y in 4672..4735
        fun inDyingRealm(l: Location) = l.x in 2752..2815 && l.y in 4672..4735

        fun stage(player: Player) = getQuestStage(player, Quests.HOLY_GRAIL)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.HOLY_GRAIL, stage) }
        fun inProgress(player: Player) = stage(player) in STARTED until COMPLETE
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!King Arthur?? at", ln++)
            line(player, "!!Camelot Castle??, just !!North West of Catherby??", ln++)
            line(player, "", ln++)
            line(player, "To complete this quest I need:", ln++)
            line(player, "To have completed !!Merlin's Crystal??", ln++, isQuestComplete(player, Quests.MERLINS_CRYSTAL))
            line(player, "!!Level 20 Attack?? to wield !!Excalibur??", ln++, getStatLevel(player, Skills.ATTACK) >= 20)
            line(player, "To be able to defeat a !!Level 120 Black Knight Titan??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        if (stage == STARTED) {
            line(player, "!!King Arthur?? has sent me questing for the !!Holy Grail?? of", ln++)
            line(player, "legend. I should start my quest by speaking to !!Merlin?? in !!his??", ln++)
            line(player, "!!study next to the Camelot library?? for directions to it.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I started my Quest for the Holy Grail in Camelot Castle.", ln++, true)
        line(player, "King Arthur sent me to Merlin for advice on locating it.", ln++, true)
        if (stage == SPOKEN_MERLIN) {
            line(player, "!!Merlin?? suggested two things to help find the !!Grail??:", ln++)
            line(player, "Speak to !!Galahad?? who lives !!West?? of !!McGrubor's Wood??.", ln++)
            line(player, "Talk to someone on a '!!Holy Island??' he can't remember.", ln++)
        }
        if (stage == SPOKEN_CRONE) {
            line(player, "According to a Crone on !!Entrana?? I need to go to where the", ln++)
            line(player, "'!!Six Heads' face?? and blow a !!magic whistle?? there.", ln++)
            line(player, "To get the !!Magic Whistle?? I need to carry something from", ln++)
            line(player, "the !!Realm of the Fisher King?? to a !!Haunted House??...", ln++)
        }
        if (stage >= FAILED_TITAN) {
            line(player, "I spoke to Galahad in his shack West of McGrubor's Wood.", ln++, true)
            line(player, "Galahad gave me a napkin from the Realm of the Fisher", ln++, true)
            line(player, "King.", ln++, true)
            line(player, "I used the napkin to find a holy whistle that could teleport", ln++, true)
            line(player, "me to the Realm of the Fisher King.", ln++, true)
            line(player, "I blew the Whistle at the correct location and was", ln++, true)
            line(player, "teleported to the Realm of the Fisher King. The path to", ln++, true)
            line(player, "the Fisher King's castle was blocked by a mighty warrior", ln++, true)
            line(player, "called the Black Knight Titan who seemed invincible!", ln++, true)
            if (stage == FAILED_TITAN) {
                line(player, "I need to find a !!weapon?? that can defeat him somehow.", ln++)
            }
        }
        if (stage > FAILED_TITAN) {
            line(player, "I defeated the Black Knight Titan with Excalibur's", ln++, true)
            line(player, "power. Once past the Titan I entered the Grail Castle.", ln++, true)
            line(player, "The Fisher King couldn't give me the Grail, but legends say", ln++, true)
            line(player, "that the person who restores the land could claim the", ln++, true)
            line(player, "Grail.", ln++, true)
            if (stage == FINDING_PERCIVAL) {
                line(player, "The !!Fisher King?? is very sick. He has asked me to find his", ln++)
                line(player, "son !!Sir Percival??, a !!Knight of the Round Table??.", ln++)
                if (inInventory(player, FEATHER)) {
                    line(player, "!!King Arthur?? gave me a !!magic golden feather?? to help locate", ln++)
                    line(player, "!!Sir Percival?? - I should use it to find him!", ln++)
                }
            }
        }
        if (stage >= GIVEN_WHISTLE) {
            line(player, "I honoured the Fisher King's request to find his son, and", ln++, true)
            line(player, "used a Magic Golden Feather to track him down. When he", ln++, true)
            line(player, "heard of his father's illness he rushed back to the Grail", ln++, true)
            line(player, "Castle using a Magic Whistle that I gave him.", ln++, true)
            if (stage == GIVEN_WHISTLE) {
                if (inInventory(player, GRAIL)) {
                    line(player, "Now I have the !!Grail?? with me. I should take it to !!Arthur??.", ln++)
                } else {
                    line(player, "I should follow him to the !!Castle?? to get the !!Holy Grail??.", ln++)
                }
            }
        }
        if (stage >= COMPLETE) {
            line(player, "I returned to the Grail Castle to find that the land had", ln++, true)
            line(player, "been renewed with Percival as the new King there. Out of", ln++, true)
            line(player, "gratitude he allowed me to take the Grail, which I took to", ln++, true)
            line(player, "King Arthur to prove my prowess as a Knight.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Holy Grail Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, GRAIL, 220)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "11,000 Prayer XP", ln++)
        drawReward(player, "15,300 Defence XP", ln++)
        drawReward(player, "Access to the Fisher Realm", ln++)
        rewardXP(player, Skills.PRAYER, 11000.0)
        rewardXP(player, Skills.DEFENCE, 15300.0)
    }

    /** Quest.start would set stage 10; this quest's stages are its config values, so it starts at 2. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.MERLINS_CRYSTAL) && getStatLevel(player, Skills.ATTACK) >= 20

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarp(player, VARP, if (stage >= COMPLETE) VARP_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
