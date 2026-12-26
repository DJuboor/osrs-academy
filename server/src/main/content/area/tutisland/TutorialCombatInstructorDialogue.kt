package content.area.tutisland

import core.game.node.entity.npc.NPC
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import content.area.tutisland.TutorialStage
import content.area.tutisland.sendStageDialog
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.item.Item

class CombatInstructorDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.COMBAT_INSTRUCTOR_944, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CombatInstructorDialogueFile(), node as NPC)
            return@on true
        }
    }
}

class CombatInstructorDialogueFile : InstructorDialogue() {
    private var note = emptyArray<String>()

    fun lostWeapon(player: Player, id: Int): Boolean {
        return !inInventory(player, id) && !inEquipment(player, id)
    }

    override fun addConversation() {
        assignToIds(NPCs.COMBAT_INSTRUCTOR_944)

        exec { player, _ ->
            when (val stage = getAttribute(player, "tutorial:stage", 0)) {
                44 -> loadLabel(player, "hello")
                45, 46 -> meanwhile(player, "Let's get started by teaching you to wield a weapon.")
                47 -> loadLabel(player, "butter")
                48, 49, 50, 51, 52 -> when {
                    lostWeapon(player, Items.BRONZE_SWORD_1277) -> loadLabel(player, "lost sword")
                    lostWeapon(player, Items.WOODEN_SHIELD_1171) -> loadLabel(player, "lost shield")
                    else -> meanwhile(player, when (stage) {
                        48 -> "Let's get you equipped."
                        49 -> "You should check out the combat interface."
                        else -> "Time for some actual combat! Head into the pen and kill one of those rats."
                    })
                }
                53 -> loadLabel(player, "killed rat")
                54 -> when {
                    lostWeapon(player, Items.SHORTBOW_841) -> loadLabel(player, "lost bow")
                    lostWeapon(player, Items.BRONZE_ARROW_882) -> loadLabel(player, "lost arrows")
                    else -> meanwhile(player, "Use your bow and arrows to kill one of those rats from outside the pen.")
                }
                else -> loadLabel(player, if (stage > 54) "again" else "nowhere")
            }
        }

        label("hello")
        player(ChatAnim.FRIENDLY, "Hi! My name's ${player?.username}.", unclosable = true)
        npc(ChatAnim.ANGRY, "Do I look like I care? To me you're just another newcomer who thinks they're ready to fight.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "I'm Vannaka, the greatest swordsman alive.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "Let's get started by teaching you to wield a weapon.", unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 45)
        }

        label("butter")
        npc(ChatAnim.FRIENDLY, "Very good, but that little butter knife isn't going to protect you much. Here, take these.", unclosable = true)
        exec { player, _ ->
            note = handOver(player, Item(Items.BRONZE_SWORD_1277), Item(Items.WOODEN_SHIELD_1171))
        }
        item(Item(Items.BRONZE_SWORD_1277), Item(Items.WOODEN_SHIELD_1171), "The Combat Guide gives you a <col=08088A>bronze sword</col> and a", "<col=08088A>wooden shield</col>!", *note, unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 48)
        }
        goto("nowhere")

        label("lost sword")
        exec { player, _ -> note = handOver(player, Item(Items.BRONZE_SWORD_1277)) }
        item(Item(Items.BRONZE_SWORD_1277), "The Combat Guide gives you a spare sword.", *note, unclosable = true)
        exec { player, _ -> if (lostWeapon(player, Items.WOODEN_SHIELD_1171)) loadLabel(player, "lost shield") }
        goto("nowhere")

        label("lost shield")
        exec { player, _ -> note = handOver(player, Item(Items.WOODEN_SHIELD_1171)) }
        item(Item(Items.WOODEN_SHIELD_1171), "The Combat Guide gives you a spare shield.", *note, unclosable = true)
        goto("nowhere")

        label("killed rat")
        player(ChatAnim.FRIENDLY, "I did it! I killed a giant rat!", unclosable = true)
        npc(ChatAnim.FRIENDLY, "I saw, ${player?.username}. You seem better at this than I thought. Now that you have grasped basic swordplay, let's move on.", unclosable = true)
        npc(ChatAnim.FRIENDLY, "Let's try some ranged attacking, with this you can kill foes from a distance. Also, foes unable to reach you are as good as dead. You'll be able to attack the rats, without entering the pit.", unclosable = true)
        exec { player, _ ->
            note = handOver(player, Item(Items.SHORTBOW_841), Item(Items.BRONZE_ARROW_882, 30))
        }
        item(Item(Items.SHORTBOW_841), Item(Items.BRONZE_ARROW_882), "The Combat Guide gives you some <col=08088A>bronze arrows</col> and", "a <col=08088A>shortbow</col>!", *note, unclosable = true)
        exec { player, _ ->
            TutorialStage.reach(player, 54)
        }
        goto("nowhere")

        label("lost bow")
        exec { player, _ -> note = handOver(player, Item(Items.SHORTBOW_841)) }
        item(Item(Items.SHORTBOW_841), "The Combat Guide gives you a spare bow.", *note, unclosable = true)
        goto("nowhere")

        label("lost arrows")
        exec { player, _ -> note = handOver(player, Item(Items.BRONZE_ARROW_882, 10)) }
        item(Item(Items.BRONZE_ARROW_882), "You receive some spare arrows.", *note, unclosable = true)
        goto("nowhere")

        label("again")
        npc(ChatAnim.FRIENDLY, "What now?")
        recap(listOf(
            Lesson("Tell me about combat stats.", "Tell me about combat stats again.",
                "Certainly. You have three main combat stats: Strength, Defence and Attack.",
                "Strength determines the maximum hit you will be able to deal with your blows, Defence determines the amount of damage you will be able to defend and Attack determines the accuracy of your blows.",
                "Other stats are used in combat such as Prayer, Hitpoints, Magic and Ranged. All of these stats can go towards determining your combat level, which is shown near the top of your combat interface screen.",
                "You will find out on the mainland that certain items can also affect your stats. There are potions that can be drunk that can alter your stats temporarily, such as raising Strength.",
                "You will also raise your Defence and Attack values by using different weapons and armours.",
                "Before going into combat with an opponent it is wise to put the mouse over them and see what combat level they are.",
                "Green coloured writing usually means it will be an easy fight for you, red means you will probably lose, yellow means they are around your level and orange means they are slightly stronger.",
                "Sometimes things will go your way, sometimes they won't. There is no such thing as a guaranteed win, but if the odds are on your side, you stand the best chance of walking away victorious.",
                "Now, was there something else you wanted to hear about again?"),
            Lesson("Tell me about melee combat again.", "Tell me about melee combat again.",
                "Ah, my speciality. Close combat fighting, which is also known as melee fighting, covers all combat done at close range to your opponent.",
                "Melee fighting depends entirely upon your three basic combat stats: Attack, Defence and Strength.",
                "Also, of course, it depends on the quality of your armour and weaponry. A high-levelled fighter with good armour and weapons will be deadly up close.",
                "If this is the path you wish to take, remember your success depends on getting as close to your enemy as quickly as possible.",
                "Personally, I consider the fine art of melee combat to be the only combat method worth using.",
                "Now, did you want to hear anything else?"),
            Lesson("Tell me about ranged combat again.", "Tell me about ranged combat again.",
                "Thinking of being a ranger, eh? Well, okay. I don't enjoy it myself, but I can see the appeal.",
                "Ranging employs a lot of different weapons as a skill, not just the shortbow you have there. Spears, throwing knives, and crossbows are all used best at a distance from your enemy.",
                "Now, those rats were easy pickings, but on the mainland you will be very lucky if you can find a spot where you can shoot at your enemies without them being able to retaliate.",
                "At close range, rangers often do badly in combat. Your best tactic as a ranger is to hit and run, keeping your foe at a distance.",
                "Your effectiveness as a ranger is almost entirely dependent on your Ranged stat. As with all skills, the more you train it, the more powerful it will become.",
                "Anything else you wanted to know?")), "Nope, I'm ready to move on!", "Ok then, ${player?.username}.")
    }
}
