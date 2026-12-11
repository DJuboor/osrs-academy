package content.quest.eyesofglouphrie

import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.BRIMSTAIL
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.BRIMSTAIL_SCENE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GLOUPHRIE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GNOME_SOLDIERS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.GOBLINS
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HAZELMERE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HAZELMERE_SCENE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HEALTHORG
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.HEALTHORG_TORTOISE
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.OAKNOCK
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.SABOTAGED
import content.quest.eyesofglouphrie.EyesOfGlouphrie.Companion.SABOTEUR
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Direction
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components
import org.rs09.consts.NPCs

/**
 * A cutscene written as a list of beats: each beat either shows one dialogue box (continuing moves to the next beat)
 * or does something and waits a few ticks.
 */
abstract class EyesBeats(player: Player) : Cutscene(player) {
    private val beats = ArrayList<() -> Unit>()

    fun say(npcId: Int, text: String, colour: String = "") {
        for (b in boxes(text, colour)) beats.add { dialogueLinesUpdate(npcId, FacialExpression.NEUTRAL, *b) }
    }
    fun me(text: String, colour: String = "") {
        for (chunk in splitLines(text, 54).toList().chunked(4))
            beats.add { playerDialogueUpdate(FacialExpression.NEUTRAL, colour + chunk.joinToString(" ")) }
    }
    fun box(text: String) {
        for (b in boxes(text)) beats.add { dialogueLinesUpdate(*b) }
    }
    fun act(ticks: Int, block: () -> Unit) {
        beats.add { block(); timedUpdate(ticks) }
    }
    fun last(block: () -> Unit) { beats.add(block) }

    fun npcAt(id: Int, x: Int, y: Int, dir: Direction = Direction.SOUTH): NPC? {
        addNPC(id, x, y, dir)
        return getNPCs(id).lastOrNull()
    }
    fun overhead(id: Int, text: String) { getNPC(id)?.let { sendChat(it, text) } }
    fun anim(id: Int, anim: Int) { getNPC(id)?.animate(Animation(anim)) }
    fun swapScenery(x: Int, y: Int, to: Int) {
        val old = getObject(x, y) ?: return
        SceneryBuilder.replace(old, Scenery(to, old.location, old.type, old.rotation))
    }

    override fun runStage(stage: Int) {
        beats.getOrNull(stage)?.invoke()
    }
}

private const val MIND = "<col=181682>"

/**
 * Hazelmere's memories: the battle of Atarisundri and Glouphrie's illusory tortoises, the death of Argento the silver
 * spirit tree, and Oaknock's machine laying bare Glouphrie's lie before King Healthorg. Played in copies of the
 * cache's own sets: region 8525 holds the gnome and goblin crowds and their standards, region 9525 Argento.
 */
class MemoriesCutscene(player: Player, private val hazelmere: NPC) : EyesBeats(player) {
    private fun h(text: String) = say(HAZELMERE, text, MIND)

    // Argento's place in region 9525 (2423, 3399), and his three looks (guessed, see the report): whole, struck, dead
    private val treeX = 55
    private val treeY = 7

    init {
        act(7) { fadeToBlack() }
        act(4) {
            loadRegion(BATTLE_REGION)
            teleport(player, 33, 20)
            npcAt(HEALTHORG_TORTOISE, 33, 38)
            npcAt(GLOUPHRIE, 31, 37)
            npcAt(OAKNOCK, 35, 37)
            npcAt(HAZELMERE_SCENE, 37, 37)
            GNOME_SOLDIERS.forEachIndexed { i, id -> npcAt(id, 27 + i * 3, 35) }
            GOBLINS.forEachIndexed { i, id -> npcAt(id, 26 + i * 3, 27, Direction.NORTH) }
            moveCamera(33, 18, 900, 100)
            rotateCamera(33, 36, 300, 100)
            fadeFromBlack()
        }
        h("Let us travel back in time, to the time you humans call the Fourth Age. King Healthorg had become King. The elves mysteriously decided to travel west, leaving most of Kandarin open for conquest. The humans weren't here yet, only King Healthorg and the gnomes to the north, and a collection of Goblin tribes to the south.")
        act(4) {
            // the two armies' flags advance on the map
            GNOME_SOLDIERS.forEachIndexed { i, id -> getNPC(id)?.let { n -> move(n, 27 + i * 3, 33) } }
            GOBLINS.forEachIndexed { i, id -> getNPC(id)?.let { n -> move(n, 26 + i * 3, 30) } }
        }
        h("Both armies moved to claim the lands, and were of course destined to meet in battle...")
        act(2) { moveCamera(33, 24, 400, 60); rotateCamera(33, 32, 200, 60) }
        h("And so it came to pass the Goblins and Gnome armies met at the battle of Atarisundri.")
        h("Both sides faced each other on the Battlefield. A bloody battle was in prospect, our gnomes were brave, but we were no match for the mass of brute goblin stupidity...")
        h("... but Glouphrie and King Healthorg had devised a plan...")
        h("... If you don't lead an invincible army - pretend you do...")
        act(3) {
            moveCamera(31, 31, 350, 60); rotateCamera(31, 37, 150, 60)
            anim(GLOUPHRIE, CAST_ANIM)
            overhead(GLOUPHRIE, "Em Gal lauf rei!")
        }
        act(3) {
            anim(GLOUPHRIE, CAST_ANIM)
            overhead(GLOUPHRIE, "Emeto Laufolly egramentos umesco lamiten gan!")
        }
        act(4) {
            // the illusory giant tortoises rise up behind the gnomes
            for (i in 0 until 6) npcAt(NPCs.TORTOISE_3808, 25 + i * 3, 48)
            getNPCs(NPCs.TORTOISE_3808).forEach { it.graphics(core.game.world.update.flag.context.Graphics(ILLUSION_GFX)) }
            moveCamera(33, 22, 700, 80); rotateCamera(33, 44, 200, 80)
        }
        h("And so, Glouphrie created an army of illusory Giant tortoises, knowing that goblins would be scared of anything bigger than they were.")
        say(GOBLINS[0], "Big Boss didn' say nuffin 'bout de nomiez havin' monsta tortisses!")
        say(GOBLINS[1], "Dey be huges! Tortisses too scary and pointy. We runz away!")
        act(3) {
            getNPC(GOBLINS[0])?.let { move(it, 26, 4) }
            getNPC(GOBLINS[1])?.let { move(it, 29, 4) }
        }
        act(5) {
            overhead(GOBLINS[2], "Scarey tortisses! Runz!")
            overhead(GOBLINS[3], "Runz away!")
            GOBLINS.drop(2).forEachIndexed { i, id -> getNPC(id)?.let { move(it, 32 + i * 3, 4) } }
        }
        act(7) { fadeToBlack() }
        act(4) {
            // back to Hazelmere's hut for a moment: the player's own thoughts
            clearNPCs()
            fadeFromBlack()
        }
        me("Hey! Was that you next to the tortoise? You look so handsome!", MIND)
        h("Handsome! Hmph! That was a long time ago...")
        h("Anyway, where was I? Oh yes...")
        h("Sadly, the golden times were not destined to last for long...")
        h("There was once a very special Spirit Tree in the Stronghold. Silver as a birch, old and wise - I considered him a friend. I called him Argento, his true name was unpronouncable.")
        h("He was the first Spirit Tree I had befriended, and the one I knew the best. I would sometimes travel, visiting and finding other Spirit trees, and during one such trip, I was filled with a great sense of foreboding...")
        act(7) { fadeToBlack() }
        act(4) {
            loadRegion(ARGENTO_REGION)
            teleport(player, treeX - 6, treeY - 4)
            swapScenery(treeX, treeY, ARGENTO_WHOLE)
            moveCamera(treeX - 8, treeY - 6, 500, 100)
            rotateCamera(treeX, treeY, 300, 100)
            fadeFromBlack()
        }
        h("I felt a shadow pass over me, and a tingling in the air, even though the weather was fine and dry.")
        act(4) {
            // the shadow passes over the tree
            player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
            rotateCameraBy(4, 0, 0, 20)
        }
        act(2) { player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170)) }
        h("Then I felt a sudden pain, as if the Anima Mundi was crying out with the loss of a favoured child...")
        act(4) {
            // a bolt of lightning splits Argento in two
            player.interfaceManager.openOverlay(Component(Components.LIGHTNING_FLASH_180))
            shakeCamera(CameraShakeType.TRUCK, 4, 6, 20, 4)
            swapScenery(treeX, treeY, ARGENTO_STRUCK)
        }
        act(1) { closeOverlay(); resetCamera(); moveCamera(treeX - 8, treeY - 6, 500, 100); rotateCamera(treeX, treeY, 300, 100) }
        h("And I knew that one of the Old Ones had died, and I had lost a friend.")
        act(7) { fadeToBlack() }
        act(4) {
            swapScenery(treeX, treeY, ARGENTO_WHOLE) // the illusion: Argento seems to stand
            fadeFromBlack()
        }
        h("I rushed straight back to the Grand Tree, only to find that no-one had noticed anything, and that Argento was still standing and seemed alive. But I knew something was wrong. He refused to talk to me and his aura was")
        h("no longer present.  Someone had hidden his death.  I talked to Oaknock and he was incensed.  He immediately blamed Glouphrie, and although Oaknock could be rather irrational when it came to Glouphrie -")
        h("they never saw eye to eye - I knew he was right this time.  Glouphrie had used his magicks to hide the truth from all of us.")
        h("Oaknock had made a machine - an anti-illusion machine, with some help from the elves.  He prepared it, and summoned the advisors to Argento..")
        act(4) {
            // the council before the apparently whole tree, the machine beside them
            npcAt(HEALTHORG, treeX - 3, treeY - 3, Direction.NORTH)
            npcAt(OAKNOCK, treeX - 5, treeY - 2, Direction.EAST)
            npcAt(GLOUPHRIE, treeX - 1, treeY - 4, Direction.NORTH)
            npcAt(HAZELMERE_SCENE, treeX + 1, treeY - 3, Direction.NORTH)
            SceneryBuilder.add(Scenery(EyesOfGlouphrie.MACHINE_WHOLE, base.transform(treeX - 6, treeY - 1, 0), 10, 0))
            moveCamera(treeX - 4, treeY - 9, 400, 100)
            rotateCamera(treeX - 3, treeY - 2, 200, 100)
        }
        say(HEALTHORG, "Why have you summoned us here?")
        say(OAKNOCK, "You'll see sire. Switch the machine on!")
        act(4) {
            anim(OAKNOCK, OPERATE_ANIM)
            shakeCamera(CameraShakeType.PEDESTAL, 2, 3, 20, 4)
        }
        act(3) {
            resetCamera(); moveCamera(treeX - 4, treeY - 9, 400, 100); rotateCamera(treeX, treeY, 250, 100)
            swapScenery(treeX, treeY, ARGENTO_DEAD)
        }
        say(HEALTHORG, "What is the meaning of this?")
        say(OAKNOCK, "The Silver Spirit Tree is dead!")
        say(OAKNOCK, "Glouphrie has been using his foul arts to mask the truth! What other secrets has he been keeping?")
        act(2) { getNPC(HEALTHORG)?.let { h -> getNPC(GLOUPHRIE)?.let { g -> face(h, g) } } }
        say(HEALTHORG, "Explain yourself!")
        say(GLOUPHRIE, "I live to serve you sire. I work for the good of us all.")
        say(HEALTHORG, "How can lying to your fellow gnomes be 'Good'?")
        say(GLOUPHRIE, "Some things are best kept secret...")
        say(HEALTHORG, "Even from your King!?")
        say(GLOUPHRIE, "Occasionally.")
        say(HEALTHORG, "Enough! How can I trust a gnome who hides things from me?")
        say(GLOUPHRIE, "No gnome can blame you for what you do not know.")
        say(HEALTHORG, "That is NOT how I rule.")
        say(HEALTHORG, "Glouphrie. You are no longer my advisor. Leave this place.")
        say(GLOUPHRIE, "Only the naive believe they can rule without someone like me.")
        say(GLOUPHRIE, "Your empire will crack and the gnomes will become but a joke.")
        say(HEALTHORG, "Sarko!")
        say(GLOUPHRIE, "So be it. I'll be watching.")
        act(5) { getNPC(GLOUPHRIE)?.let { move(it, treeX - 14, treeY - 4) } }
        h("And so Glouphrie left and travelled with some companions to a place they called Arposandra. We have heard nothing but rumours about them since...")
        last {
            end {
                val hut = hazelmere
                DialogueLabeller.open(player, HazelmereAfterDialogue(), hut)
            }
        }
    }

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
    }

    companion object {
        const val BATTLE_REGION = 8525
        const val ARGENTO_REGION = 9525
        const val ARGENTO_WHOLE = 17273
        const val ARGENTO_STRUCK = 17274
        const val ARGENTO_DEAD = 17275
        const val CAST_ANIM = 711
        const val OPERATE_ANIM = 832
        /** The illusions shimmer into being: the teleport sparkle. */
        const val ILLUSION_GFX = 86
    }
}

/**
 * Brimstail takes notes while an invisible saboteur slips past behind his drawers and wrecks Oaknock's machine; the
 * banging sends them both running to the workshop. Played in the cave itself (region 9625).
 */
class SabotageCutscene(player: Player) : EyesBeats(player) {
    private fun b(text: String) = say(BRIMSTAIL, text)

    init {
        act(2) {
            // the saboteur, barely there, steps out from behind the drawers and heads for the workshop
            npcAt(SABOTEUR, 44, 27, Direction.WEST)
            getNPC(SABOTEUR)?.let { move(it, 22, 33) }
            moveCamera(38, 20, 500, 100)
            rotateCamera(42, 26, 200, 100)
        }
        b("So the machine emits an anti-illusion glamour?")
        me("Glamour? What's that?")
        b("Don't you know anything? *sigh* A glamour is a type of enchantment or magical effect.")
        me("Oh yes it does have such a glamour. It seems to use crystal discs to work in some way.")
        box("You show Brimstail the disc Hazelmere gave you.")
        b("Oh, crystal discs? I may have a few of those in a drawer somewhere.")
        me("What's that? Something just moved behind you...")
        act(4) {
            // the saboteur goes to work on the machine
            getNPC(SABOTEUR)?.let { teleport(it, 22, 32); it.faceLocation(base.transform(22, 33, 0)) }
            anim(SABOTEUR, SMASH_ANIM)
            moveCamera(24, 28, 500, 100); rotateCamera(22, 34, 200, 100)
            EyesOfGlouphrie.setStage(player, SABOTAGED)
            shakeCamera(CameraShakeType.PEDESTAL, 2, 4, 20, 4)
        }
        act(2) { getNPC(SABOTEUR)?.let { move(it, 6, 33) }; resetCamera(); moveCamera(38, 20, 500, 100); rotateCamera(42, 26, 200, 100) }
        b("Really? Wait - what's that banging noise?")
        act(6) {
            // Brimstail and the player hurry up to the other room
            npcAt(BRIMSTAIL_SCENE, 41, 25)
            getNPC(BRIMSTAIL_SCENE)?.let { move(it, 24, 30) }
            move(player, 23, 30)
            moveCamera(27, 25, 500, 80); rotateCamera(22, 33, 200, 80)
        }
        say(BRIMSTAIL_SCENE, "What's happened to the machine? It's broken!")
        me("Hmm, something is afoot.  I sense sabotage....")
        last { end() }
    }

    override fun setup() {
        setExit(player.location.transform(0, 0, 0))
    }

    companion object {
        const val SMASH_ANIM = 422
    }
}
