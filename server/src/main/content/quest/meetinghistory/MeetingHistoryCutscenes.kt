package content.quest.meetinghistory

import content.quest.makinghistory.MakingHistoryScript
import content.quest.meetinghistory.MeetingHistory.Companion.ALL_TOLD
import content.quest.meetinghistory.MeetingHistory.Companion.BABY_SARAH
import content.quest.meetinghistory.MeetingHistory.Companion.FIRST_HUMANS
import content.quest.meetinghistory.MeetingHistory.Companion.GUTHIX
import content.quest.meetinghistory.MeetingHistory.Companion.JACK
import content.quest.meetinghistory.MeetingHistory.Companion.JACK_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_B
import content.quest.meetinghistory.MeetingHistory.Companion.LAURA_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.RESEARCHED
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_A
import content.quest.meetinghistory.MeetingHistory.Companion.ROGER_DONE
import content.quest.meetinghistory.MeetingHistory.Companion.STORY_REGION
import content.quest.meetinghistory.MeetingHistory.Companion.stage
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.dialogue.FacialExpression.*
import core.game.node.entity.player.Player
import core.game.world.map.Direction

/**
 * The family's three stories, told over a scene on the map of the portal the first humans came through (region 13650,
 * the portal at local 28,24): Roger's arrival through the portal, Jack's runes of Guthix, Laura's meetings with Guthix.
 * Each line is a beat; a line longer than one box is split over as many beats as it needs. The scene's people come
 * in on the beats where the transcript says they do. After the scene the teller's closing lines are spoken where the
 * story began, and the story counts as heard.
 */
class StoryCutscene(player: Player, private val kind: Int) : Cutscene(player) {
    companion object {
        const val ROGER = 0
        const val JACK = 1
        const val LAURA = 2
        private const val PLAYER = -1
    }

    private class Beat(val who: Int, val expr: FacialExpression, val text: String, val action: (StoryCutscene) -> Unit = {})

    private val beats = mutableListOf<Beat>()

    private fun line(who: Int, text: String, expr: FacialExpression = NEUTRAL, action: (StoryCutscene) -> Unit = {}) {
        val chunks = splitLines(text).toList().chunked(4).map { it.joinToString(" ") }
        chunks.forEachIndexed { i, c -> beats.add(Beat(who, expr, c, if (i == 0) action else { _ -> })) }
    }

    private fun arrive(id: Int, toX: Int, toY: Int) {
        addNPC(id, 28, 23, Direction.SOUTH)
        getNPCs(id).lastOrNull()?.let { move(it, toX, toY) }
    }

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
        loadRegion(STORY_REGION)
        when (kind) {
            ROGER -> {
                line(ROGER_A, "When we first arrived to this plane, we travelled from the east over some white mountains. It was a long journey, and we saw no other humans and few animals.")
                line(PLAYER, "I'm sorry, you said 'arrived on this plane'?", ASKING)
                line(ROGER_A, "Through the portal, of course.", action = { it.arrive(FIRST_HUMANS[0], 26, 19) })
                line(PLAYER, "Sorry, bad memory, what portal?", HALF_GUILTY)
                line(ROGER_A, "Have you hit your head? We're the first humans to come to RuneScape. We came from another plane.", ASKING, { it.arrive(FIRST_HUMANS[1], 30, 19) })
                line(ROGER_A, "On our plane, there are a great many people, and the creatures and the scientific laws seem far less strange.")
                line(PLAYER, "Amazing. So you're the only family to visit RuneScape?", AMAZED)
                line(ROGER_A, "Oh no, there are a great many humans that came through the portal, from all corners of our home plane. We're spread out, some in larger groups, but our family decided to travel a bit further afield. From time to time we see others, and we've arranged to meet up once a year to the east and share our experiences.", action = { it.arrive(FIRST_HUMANS[2], 25, 17) })
                line(PLAYER, "The start of humans inhabiting RuneScape. That's great to hear.", HAPPY, { it.arrive(FIRST_HUMANS[3], 31, 17) })
                line(BABY_SARAH, "Goo boo baba?", CHILD_FRIENDLY)
                line(ROGER_A, "Ah, it seems we're disturbing my daughter, you'll have to excuse me. I've also got to attend to Snowy; it's time for his feed.")
            }
            JACK -> {
                line(JACK, "When I was a kid, some druids discovered runes, apparently created by Guthix himself, for us to use.")
                line(PLAYER, "By Guthix?", AMAZED)
                line(JACK, "Yes, he's created countless numbers of them, storing them all over the place; so, soon after their discovery, the world was dubbed RuneScape.")
                line(JACK, "We've long since returned to calling it Gielinor, but like many things of importance, different people call it by different names.")
                line(PLAYER, "I suppose magic has developed over the years?", ASKING)
                line(JACK, "Vastly! Many spells have been discovered and we keep finding different types of runes. Researchers have even started writing what they call 'spellbooks' - grouping together different types and categories of spells. The druids are becoming more commonly known as wizards, and are choosing to wear robes and pointy hats. It'll never catch on; it's a silly look.", HAPPY)
            }
            LAURA -> {
                line(LAURA_B, "I don't know everything, but I picked up a lot about the gods. Years ago we were greeted by Guthix. He was the god that introduced us humans to RuneScape, though he was always keen to point out he didn't create us. I'm sure he chose his appearance so as not to intimidate us and to remain as neutral as possible. Yet, you could sense his power – you could practically feel it when he was near.")
                line(PLAYER, "Amazing! How many times did you see him? What of the other gods, Zamorak and Saradomin?", AMAZED)
                line(LAURA_B, "Other gods? I've not heard those names before. Guthix appeared frequently to us back in those days. I suppose he wanted to ensure balance and that he wasn't introducing something to this world to upset that balance.", THINKING)
                line(PLAYER, "So, what did he say to you?", ASKING)
                line(LAURA_B, "He said very little. I think he just wanted us to be aware that he existed and to give us some understanding in those first days. He spoke a lot about balance and encouraging us to live in harmony with our surroundings - to feel free to use our environment, but not to abuse it. It seems that he had not created this world, and spoke of 'elder gods' that existed in a time before he could remember; of this he said little.")
                line(PLAYER, "Did he mention other races?", ASKING)
                line(LAURA_B, "He spoke briefly of 'short folks of varying kinds' already existing here, but we've yet to see them. There's not much else I can tell you, I'm afraid.")
            }
        }
    }

    /** The scene before the first line: the portal for Roger, Guthix for Jack, Guthix among the first humans for Laura. */
    private fun scene() {
        teleport(player, 28, 13)
        when (kind) {
            ROGER -> {
                moveCamera(22, 12, 450, 100)
                rotateCamera(28, 24, 200, 100)
            }
            JACK -> {
                addNPC(GUTHIX, 28, 20, Direction.SOUTH)
                moveCamera(28, 13, 400, 100)
                rotateCamera(28, 20, 250, 100)
            }
            LAURA -> {
                addNPC(GUTHIX, 28, 20, Direction.SOUTH)
                addNPC(FIRST_HUMANS[0], 26, 16, Direction.NORTH)
                addNPC(FIRST_HUMANS[1], 30, 16, Direction.NORTH)
                addNPC(FIRST_HUMANS[2], 27, 15, Direction.NORTH)
                addNPC(FIRST_HUMANS[3], 29, 15, Direction.NORTH)
                moveCamera(22, 10, 500, 100)
                rotateCamera(28, 19, 250, 100)
            }
        }
    }

    override fun runStage(stage: Int) {
        when {
            stage == 0 -> {
                fadeToBlack()
                timedUpdate(5)
            }
            stage == 1 -> {
                scene()
                fadeFromBlack()
                timedUpdate(3)
            }
            stage - 2 < beats.size -> {
                val beat = beats[stage - 2]
                beat.action(this)
                if (beat.who == PLAYER) playerDialogueUpdate(beat.expr, beat.text)
                else dialogueUpdate(beat.who, beat.expr, beat.text)
            }
            else -> end { openDialogue(player, AfterStory(kind)) }
        }
    }
}

/** What is said once the scene ends, and the story counted; the last of the three sends the player to Jorral. */
class AfterStory(private val kind: Int) : MakingHistoryScript() {
    override fun script() {
        val p = player!!
        when (kind) {
            StoryCutscene.ROGER -> {
                by(ROGER_A, "Take care, traveller.", HAPPY)
                me("You too.")
                act { MeetingHistory.setRoger(p, ROGER_DONE) }
            }
            StoryCutscene.JACK -> {
                me("That's very interesting. Thank you!", HAPPY)
                act { MeetingHistory.setJack(p, JACK_DONE) }
            }
            else -> {
                me("That's okay. That's already much more than I previously knew. Thank you.", HAPPY)
                act { MeetingHistory.setLaura(p, LAURA_DONE) }
            }
        }
        later {
            if (stage(p) in RESEARCHED until ALL_TOLD && MeetingHistory.allTold(p)) {
                me("Excellent. I think I have all the information I need now. Jorral should be most pleased to hear from me.", HAPPY)
                act { MeetingHistory.setStage(p, ALL_TOLD) }
            }
        }
    }
}
