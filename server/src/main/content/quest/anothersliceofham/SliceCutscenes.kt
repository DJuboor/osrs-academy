package content.quest.anothersliceofham

import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.IN_VILLAGE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.KIDNAPPED
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MACE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MOSSFISTS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SLIMETOES
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SNIPERS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.URTAG_CUTSCENE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.ZANIK_CUTSCENE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.dismiss
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.followMe
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.name
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.setStage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.unlockMusic
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.player.Player
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics

private val GOB = FacialExpression.OLD_NORMAL
private const val WARTFACE = 3724     // the generals, Grubfoot and the goblins as the cutscenes show them (3723-3726)
private const val BENTNOZE = 3723
private const val GRUBFOOT = 3725
private const val GOBLIN = 3726
private const val SIGMUND = 3713
private const val HOSTAGE = 5862      // "Sigmund and Zanik": his sword at her throat
private const val HOSTAGE_WALK = 6151

/** Oldak's spheres: Zanik lands in the Goblin Village first, the player a little later and from a height. */
class VillageArrivalCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(SliceInstances.VILLAGE)
        loadRegion(11830)
        addNPC(ZANIK_CUTSCENE, 14, 50, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { animate(player, SliceInstances.SPHERE_BREAK); timedUpdate(2) }
            1 -> { fadeToBlack(); timedUpdate(4) }
            2 -> { teleport(player, 1, 1); moveCamera(14, 45, 400); rotateCamera(14, 50); timedUpdate(1) }
            3 -> { fadeFromBlack(); timedUpdate(3) }
            4 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "Ow, my eyes...")
            5 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "So this is the Goblin Village! It's so different from Dorgesh-Kaan, isn't it, ${name(player)}?")
            6 -> { face(getNPC(ZANIK_CUTSCENE)!!, base.transform(10, 50, 0)); dialogueUpdate(ZANIK_CUTSCENE, GOB, "${name(player)}, where are you?") }
            7 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "${name(player)}?")
            8 -> { teleport(player, 13, 50); animate(player, 4367); sendGraphics(Graphics(1039), base.transform(13, 50, 0)); timedUpdate(2) }
            9 -> playerDialogueUpdate(FacialExpression.SCARED, "Aaaah!")
            10 -> { face(getNPC(ZANIK_CUTSCENE)!!, player.location); dialogueUpdate(ZANIK_CUTSCENE, GOB, "Sorry about that, ${name(player)}! Oldak's calculations aren't always exact!") }
            11 -> end {
                setStage(player, IN_VILLAGE)
                unlockMusic(player, "Slice of Silent Movie")
                followMe(player, SliceInstances.VILLAGE.transform(1, 0, 0))
            }
        }
    }
}

/**
 * The generals meet Zanik in their hut; Grubfoot's dream; Zanik speaks to the gathered village until the snipers on the
 * tower open fire. The scene runs in the quest's copy of the village (region 9812), and the player is left there,
 * hidden behind a building, with the snipers to deal with.
 */
class GeneralsCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        dismiss(player)
        loadRegion(9812)
        setExit(base.transform(6, 53, 0))
        addNPC(WARTFACE, 13, 57, Direction.SOUTH)
        addNPC(BENTNOZE, 14, 57, Direction.SOUTH)
        addNPC(GRUBFOOT, 11, 58, Direction.SOUTH)
        addNPC(ZANIK_CUTSCENE, 14, 54, Direction.NORTH)
    }

    private fun gob(i: Int) = getNPCs(GOBLIN).getOrNull(i)

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> { teleport(player, 13, 54); face(player, base.transform(13, 57, 0)); moveCamera(16, 51, 350); rotateCamera(13, 56); timedUpdate(1) }
            2 -> { fadeFromBlack(); timedUpdate(3) }
            3 -> dialogueUpdate(WARTFACE, GOB, "Who you?")
            4 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "I'm Zanik of the Dorgeshuun!")
            5 -> dialogueUpdate(WARTFACE, GOB, "Lost tribe?")
            6 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "That's right! We've been cut off from the outside world for thousands of years but now we're back!")
            7 -> dialogueUpdate(BENTNOZE, GOB, "So legend true!")
            8 -> dialogueUpdate(WARTFACE, GOB, "What you want?")
            9 -> playerDialogueUpdate(FacialExpression.ASKING, "Can you tell us anything about this mace?")
            10 -> dialogueUpdate(BENTNOZE, GOB, "That holy mace of Big High War God.")
            11 -> dialogueUpdate(WARTFACE, GOB, "In time of great war, strongest goblin warriors carry maces like this.")
            12 -> dialogueUpdate(BENTNOZE, GOB, "They use them to take favour of gods away from enemy. If another god protecting enemy, goblin warrior use this mace and favour of god is stolen away!")
            13 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_SAD, "Oh. A holy mace of the War God.")
            14 -> dialogueUpdate(WARTFACE, GOB, "You not look very happy.")
            15 -> dialogueUpdate(BENTNOZE, FacialExpression.OLD_ANGRY1, "You should praise Big High War God for giving you holy mace!")
            16 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "The Dorgeshuun don't have quite the same attitude to the gods as you on the surface do.")
            17 -> dialogueUpdate(WARTFACE, FacialExpression.OLD_ANGRY1, "All goblins worship Big High War God! Without him we nothing!")
            18 -> dialogueUpdate(BENTNOZE, FacialExpression.OLD_ANGRY1, "You not real goblin! You filthy human!")
            19 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_ANGRY1, "I am a goblin!")
            20 -> dialogueUpdate(BENTNOZE, FacialExpression.OLD_ANGRY1, "You not even look like goblin! You have big eyes and wrong colour skin!")
            21 -> { move(getNPC(GRUBFOOT)!!, 12, 56); dialogueUpdate(GRUBFOOT, GOB, "She is goblin!") }
            22 -> dialogueUpdate(BENTNOZE, FacialExpression.OLD_ANGRY1, "Shut up Grubfoot!")
            23 -> dialogueUpdate(WARTFACE, GOB, "No let him speak.")
            24 -> dialogueUpdate(GRUBFOOT, GOB, "She is goblin. And she more than that...")
            25 -> dialogueUpdate(GRUBFOOT, GOB, "Last night I have dream. I see this new goblin come into village, holding up holy mace.")
            26 -> dialogueUpdate(GRUBFOOT, GOB, "All goblins gather around her. Not just from village, from all over world. She is Chosen Commander!")
            27 -> playerDialogueUpdate(FacialExpression.ASKING, "Chosen Commander?")
            28 -> dialogueUpdate(WARTFACE, GOB, "That story from goblin holy book. We not had Commander of all goblins since time of great war.")
            29 -> dialogueUpdate(WARTFACE, GOB, "Holy book say someday Big High War God send Chosen Commander to lead us to victory over whole world.")
            30 -> dialogueUpdate(GRUBFOOT, GOB, "That what I see in dream. It her destiny.")
            31 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_DISTRESSED, "My destiny...")
            32 -> dialogueUpdate(BENTNOZE, FacialExpression.OLD_ANGRY1, "That not true! She cannot be Chosen Commander! She not proper goblin! She not worship Big High War God!")
            33 -> dialogueUpdate(WARTFACE, GOB, "But what if she is? If we ignore her, Big High War God strike us down!")
            34 -> dialogueUpdate(BENTNOZE, GOB, "All right. I not believe you Chosen Commander. But we let you talk to people in village.")
            35 -> dialogueUpdate(WARTFACE, GOB, "Grubfoot! Tell people in village to gather around! Dorgesh goblin will speak to us all!")
            36 -> { fadeToBlack(); timedUpdate(4) }
            37 -> {
                // The village gathers in the open, under the tower.
                teleport(getNPC(WARTFACE)!!, 13, 50); teleport(getNPC(BENTNOZE)!!, 15, 50); teleport(getNPC(ZANIK_CUTSCENE)!!, 14, 48)
                teleport(player, 11, 48)
                for ((i, t) in listOf(11 to 45, 13 to 44, 15 to 44, 17 to 45, 12 to 46, 16 to 46).withIndex()) addNPC(GOBLIN, t.first, t.second, Direction.NORTH)
                moveCamera(14, 40, 450); rotateCamera(14, 47)
                timedUpdate(2)
            }
            38 -> { fadeFromBlack(); timedUpdate(3) }
            39 -> dialogueUpdate(WARTFACE, GOB, "Goblins listen up! This Zanik, she from Dorgeshuun tribe!")
            40 -> dialogueUpdate(BENTNOZE, GOB, "She say she Chosen Commander!")
            41 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_DISTRESSED, "No, I-")
            42 -> dialogueUpdate(WARTFACE, GOB, "We not know what she have to say. But in case she Chosen Commander, we let her speak. Speak, Zanik!")
            43 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_DISTRESSED, "Help, ${name(player)}! What should I say?")
            44 -> playerDialogueUpdate(FacialExpression.WORRIED, "I don't know!")
            45 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "Goblins... goblins of the Goblin Village. I'm Zanik of the Dorgeshuun. You may know the legend of the Dorgeshuun, but let me tell you our own version.")
            46 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "Thousands of years ago, the Big High War God forced all goblins to fight in a terrible war.")
            47 -> {
                getNPCs(GOBLIN).forEach { animate(it, CHEER) }
                dialogueUpdate(GOBLIN, FacialExpression.OLD_HAPPY, "Big High War God! Big High War God!")
            }
            48 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_ANGRY1, "No! Listen! The god commanded the Dorgeshuun to fight a battle they could not win!")
            49 -> dialogueUpdate(GOBLIN, FacialExpression.OLD_ANGRY1, "You weak! You hide instead of fight!")
            50 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_ANGRY1, "You don't need to think in those terms! We've lived for centuries without war, and without gods, and-")
            51 -> {
                // A fire spell from the tower top scorches one goblin, an arrow drops another.
                gob(0)?.let { spawnProjectile(base.transform(15, 41, 2), it.location, 130, 80, 20, 0, 60, 15); runTask(it, 2) { sendGraphics(Graphics(131, 92), it.location); animate(it, 836) } }
                timedUpdate(3)
            }
            52 -> dialogueUpdate(GOBLIN, FacialExpression.OLD_DISTRESSED, "Aaaargh!")
            53 -> {
                gob(0)?.clear()
                gob(0)?.let { spawnProjectile(base.transform(13, 42, 2), it.location, 10, 80, 20, 0, 50, 15); runTask(it, 2) { animate(it, 836) } }
                timedUpdate(3)
            }
            54 -> dialogueUpdate(GOBLIN, FacialExpression.OLD_DISTRESSED, "Unk!")
            55 -> { gob(0)?.clear(); dialogueUpdate(BENTNOZE, FacialExpression.OLD_DISTRESSED, "We under attack!") }
            56 -> dialogueUpdate(WARTFACE, FacialExpression.OLD_DISTRESSED, "Scatter!")
            57 -> {
                getNPCs(GOBLIN).forEachIndexed { i, g -> move(g, if (i % 2 == 0) 4 else 24, 50) }
                move(getNPC(WARTFACE)!!, 13, 56); move(getNPC(BENTNOZE)!!, 14, 56)
                dialogueUpdate("The goblins scatter into buildings.")
            }
            58 -> { fadeToBlack(); timedUpdate(4) }
            59 -> {
                clearNPCs()
                addNPC(ZANIK_CUTSCENE, 22, 49, Direction.WEST)
                teleport(player, 6, 53)
                moveCamera(10, 47, 500); rotateCamera(13, 41, 300)
                timedUpdate(2)
            }
            60 -> { fadeFromBlack(); timedUpdate(3) }
            61 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "The shots came from the top of that tower, ${name(player)}! Can you see anything?")
            62 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "There are two snipers up there.")
            63 -> dialogueUpdate(ZANIK_CUTSCENE, GOB, "I can't get anywhere without coming into their line of fire, but I think you could get around the side of the buildings to the ladder.")
            64 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Okay.")
            65 -> {
                val b = base
                end(fade = false) {
                    setStage(player, SNIPERS)
                    SliceInstances.enterVillage(player, b)
                }
            }
        }
    }

    companion object { const val CHEER = 862 }
}

/** The snipers are dead: Sigmund takes Zanik, and the generals send the player after them. */
class KidnapCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(SliceInstances.VILLAGE)
        addNPC(ZANIK_CUTSCENE, 14, 48, Direction.SOUTH)
        addNPC(SIGMUND, 14, 51, Direction.SOUTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(4) }
            1 -> { teleport(player, 11, 46); face(player, base.transform(14, 49, 0)); moveCamera(9, 42, 400); rotateCamera(14, 49); timedUpdate(1) }
            2 -> { fadeFromBlack(); getNPC(SIGMUND)?.let { face(it, getNPC(ZANIK_CUTSCENE)!!); animate(it, 451) }; timedUpdate(3) }
            3 -> playerDialogueUpdate(FacialExpression.ANGRY, "Sigmund!")
            4 -> dialogueUpdate(SIGMUND, FacialExpression.EVIL_LAUGH, "You can never defeat me! I've been training my Combat by killing goblins around Lumbridge!")
            5 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_ANGRY1, "You... you murderer!")
            6 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_ANGRY1, "Quick, ${name(player)}! Shoot him while I have him distracted!")
            7 -> {
                // The flashbang.
                sendGraphics(Graphics(FLASH), base.transform(14, 49, 0))
                timedUpdate(2)
            }
            8 -> dialogueUpdate(ZANIK_CUTSCENE, FacialExpression.OLD_DISTRESSED, "Aaaaah! My eyes!")
            9 -> {
                getNPC(ZANIK_CUTSCENE)?.clear(); getNPC(SIGMUND)?.clear()
                addNPC(HOSTAGE, 14, 49, Direction.SOUTH)
                timedUpdate(1)
            }
            10 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "Don't even think about it, ${name(player)}! Make one move and I'll slit her throat!")
            11 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "Your little goblin friend has a role in my plan! I'm taking her to the tunnel we've built from the Lumbridge Swamp Caves to the new dwarven train track.")
            12 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "When the cave goblins find that the dwarven train has killed their hero, there will be war between them! Saradomin's chosen children can watch as two vile underground races wipe each another out!")
            13 -> dialogueUpdate(SIGMUND, FacialExpression.EVIL_LAUGH, "A-ha-ha-ha-ha-haaa!")
            14 -> { getNPC(HOSTAGE)?.let { animate(it, HOSTAGE_WALK); move(it, 14, 60) }; timedUpdate(6) }
            15 -> {
                getNPC(HOSTAGE)?.clear()
                addNPC(WARTFACE, 13, 56, Direction.SOUTH); addNPC(BENTNOZE, 15, 56, Direction.SOUTH)
                move(getNPC(WARTFACE)!!, 12, 48); move(getNPC(BENTNOZE)!!, 13, 49)
                timedUpdate(5)
            }
            16 -> dialogueUpdate(WARTFACE, GOB, "Are they gone?")
            17 -> dialogueUpdate(BENTNOZE, GOB, "What happen?")
            18 -> playerDialogueUpdate(FacialExpression.WORRIED, "Sigmund has kidnapped Zanik!")
            19 -> dialogueUpdate(WARTFACE, FacialExpression.OLD_ANGRY1, "He kidnap Chosen Commander? You must rescue her!")
            20 -> dialogueUpdate(BENTNOZE, GOB, "Human will need help. You take our best warrior, Sergeant Mossfists.")
            21 -> dialogueUpdate(WARTFACE, FacialExpression.OLD_ANGRY1, "No! Sergeant Slimetoes best warrior! Take him!")
            22 -> playerDialogueUpdate(FacialExpression.ANGRY, "We don't have time for this! Why don't I take both warriors?")
            23 -> dialogueUpdate(BENTNOZE, GOB, "Okay.")
            24 -> dialogueUpdate(BENTNOZE, GOB, "Grubfoot! Fetch Mossfists and Slimetoes and tell them to meet ${name(player)} in Lumbridge Swamp!")
            25 -> dialogueUpdate(BENTNOZE, GOB, "You take ancient goblin mace. Maybe it be useful.")
            26 -> dialogueUpdate(WARTFACE, GOB, "You rescue Chosen Commander and she lead us all to glory!")
            27 -> end {
                setStage(player, KIDNAPPED)
                if (!inInventory(player, MACE) && !inEquipment(player, MACE) && !inBank(player, MACE)) addItemOrDrop(player, MACE)
            }
        }
    }

    companion object { const val FLASH = 1052 }    // guessed: a white flash; the mace's own special graphic
}

/** The guard at the foot of the H.A.M. ladder runs for help when he sees the sergeants. */
class BaseArrivalCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location)
        addNPC(AnotherSliceOfHam.GUARD, 29, 48, Direction.NORTH)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { moveCamera(29, 44, 350); rotateCamera(29, 52); timedUpdate(2) }
            1 -> dialogueUpdate(AnotherSliceOfHam.GUARD, FacialExpression.SCARED, "Oh no! Goblins!")
            2 -> { move(getNPC(AnotherSliceOfHam.GUARD)!!, 33, 30); fadeToBlack(); timedUpdate(4) }
            3 -> { getNPC(AnotherSliceOfHam.GUARD)?.clear(); resetCamera(); fadeFromBlack(); timedUpdate(2) }
            4 -> dialogueUpdate(MOSSFISTS, FacialExpression.OLD_LAUGH1, "Ha ha! Puny human scared of me!")
            5 -> dialogueUpdate(SLIMETOES, FacialExpression.OLD_ANGRY1, "No he scared of me!")
            6 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "He's probably just gone to get reinforcements. He'll be back in a few moments with more guards.")
            7 -> end(fade = false) { SliceInstances.startPatrol(player) }
        }
    }
}

/** Sigmund has Zanik tied to the tracks. */
class ShowdownCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(player.location)
        addNPC(SIGMUND, 47, 9, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { moveCamera(50, 4, 400); rotateCamera(46, 9); timedUpdate(2) }
            1 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "At last I have defeated you, you filthy goblin!")
            2 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "Any moment now the first dwarf train will come thundering down this tunnel and crush you! And then the goblins and the dwarves will go to war!")
            3 -> dialogueUpdate(SIGMUND, FacialExpression.EVIL_LAUGH, "Ha ha ha ha ha!")
            4 -> dialogueUpdate(AnotherSliceOfHam.ZANIK, FacialExpression.OLD_ANGRY1, "You monster!")
            5 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "No, YOU'RE the monster! That's why you and all your filthy species must die!")
            6 -> { face(getNPC(SIGMUND)!!, player); dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "We meet again, ${name(player)}!") }
            7 -> dialogueUpdate(SIGMUND, FacialExpression.ANGRY, "This time your goblin friend cannot help you. You are on your own and have no way to overcome my prayers!")
            8 -> dialogueUpdate(AnotherSliceOfHam.ZANIK, FacialExpression.OLD_DISTRESSED, "Help! Help!")
            9 -> end(fade = false) { SliceInstances.spawnSigmund(player) }
        }
    }
}

/** Zanik untied just before the train; then the grand opening at Dorgesh-Kaan station. */
class GrandOpeningCutscene(player: Player) : Cutscene(player) {
    override fun setup() {
        setExit(Location.create(2486, 5537, 0))
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { animate(player, 827); timedUpdate(2) }
            1 -> {
                // The train thunders past as they jump clear.
                shakeCamera(core.api.utils.CameraShakeType.values()[0], 0, 4, 128, 4)
                playAudio(player, 2400)
                timedUpdate(4)
            }
            2 -> { fadeToBlack(); timedUpdate(4) }
            3 -> {
                SliceInstances.leaveBase(player)
                loadRegion(9814)
                addNPC(URTAG_CUTSCENE, 52, 39, Direction.SOUTH)
                addNPC(ZANIK_CUTSCENE, 54, 39, Direction.SOUTH)
                for ((i, id) in AnotherSliceOfHam.BUILDERS.withIndex()) addNPC(id, 49 + i * 2, 34, Direction.NORTH)
                for ((i, id) in intArrayOf(5873, 5874, 5875).withIndex()) addNPC(id, 50 + i * 2, 33, Direction.NORTH)
                teleport(player, 53, 37)
                resetCamera(); moveCamera(53, 30, 450); rotateCamera(53, 38)
                timedUpdate(2)
            }
            4 -> { fadeFromBlack(); dialogueUpdate("<col=800000>~ The grand opening of the Dorgesh-Kaan - Keldagrim train line ~</col>") }
            5 -> {
                (getNPCs(5873) + getNPCs(5874) + getNPCs(5875) + AnotherSliceOfHam.BUILDERS.flatMap { getNPCs(it) }).forEach { animate(it, GeneralsCutscene.CHEER) }
                dialogueUpdate(URTAG_CUTSCENE, GOB, "It gives me great pleasure to declare this new train link open!")
            }
            6 -> dialogueUpdate(URTAG_CUTSCENE, GOB, "${name(player)}, Zanik has told me about your exploits. It seems that all the Dorgeshuun owe you our lives once again.")
            7 -> playerDialogueUpdate(FacialExpression.HAPPY, "All in a day's work for an adventurer like me!")
            8 -> dialogueUpdate(URTAG_CUTSCENE, GOB, "As a reward, I suggest you keep the ancient goblin mace that you helped to excavate.")
            9 -> dialogueUpdate(URTAG_CUTSCENE, GOB, "Most of the Dorgeshuun would be happy if such a war-like artefact was kept outside the city, and I am sure you will keep it in safe hands.")
            10 -> playerDialogueUpdate(FacialExpression.HAPPY, "Thank you, Ur-tag!")
            11 -> end { finishQuest(player, AnotherSliceOfHam.QUEST) }
        }
    }
}
