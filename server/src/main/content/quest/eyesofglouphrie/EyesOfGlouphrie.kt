package content.quest.eyesofglouphrie

import content.data.Quests
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Argento's looks** in the memories: 17273 whole, 17274 struck, 17275 dead. 17275 is the one placed in the world
 *   at 2423,3399; the cache gives no names that tell the variants apart.
 * - **Animations and graphics**: Hazelmere's mind spell uses anim 711 with the confuse projectile 103 and hit 104.
 *   Also guessed: Glouphrie's cast 711, Oaknock's operate 832, the saboteur's smash 422, the illusion sparkle gfx
 *   86, the repair anim 3676.
 * - **Tortoise**: the illusory tortoises use NPC 3808.
 * - **Machine in the council scene**: 17241, placed beside the tree.
 * - **Cutscene positions** inside regions 8525, 9525 and 9625 come from the crowd placements; no tile was checked.
 * - **Crystal saw charges = 28**: the cache has Check-charges and varbit 2514 (5 bits), but no source gives the
 *   count.
 * - **Varbit-2 creature child**: the creatures' third child is 1957, assumed invisible, carried over from the
 *   earlier start.
 * - **Monkey Madness branch**: MM stage 55 or later counts as "far enough" for the Karam line.
 */

/**
 * The Eyes of Glouphrie (2006): Brimstail has found Oaknock's anti-illusion machine in the cave behind his own.
 * Hazelmere shows the player, mind to mind, how Glouphrie the Untrusted was exiled; an invisible saboteur breaks the
 * machine; the player glues it back together, opens its lock and starts it with Oaknock's crystal discs, and the
 * Stronghold's cute creatures are revealed as Glouphrie's spies, six to be killed for King Narnode.
 *
 * Built by the content README's method for a quest with no 2004 script: dialogue verbatim from the OSRS transcript
 * (`archive/online/osrs/transcripts-quests`), structure and stage numbers the OSRS quest helper's (they are this
 * cache's own varbit 2497 values: the quest list's script reads 60 as complete), ids and tiles this cache's and
 * `dump.json`'s, requirements and rewards the 2009 wiki's.
 */
@Initializable
class EyesOfGlouphrie : Quest(Quests.THE_EYES_OF_GLOUPHRIE, 56, 55, 2, VARP, VARBIT, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 844
        const val VARBIT = 2497
        const val VARBIT_COMPLETE = 60

        const val STARTED = 1            // look around Oaknock's workshop (the bowl, then the machine)
        const val LOOKED = 2             // both seen: tell Brimstail
        const val SEE_HAZELMERE = 5      // Brimstail: ask Hazelmere about the machine and Glouphrie
        const val HAZEL_LINKED = 10      // Hazelmere's mind link made: his story is under way
        const val HEARD_HAZELMERE = 15   // the story told, the violet pentagon given: back to Brimstail
        const val SABOTAGED = 20         // the saboteur broke the machine while Brimstail listened
        const val ASSESS_DAMAGE = 21     // Brimstail: look at the damage
        const val INSPECTED = 22         // the damage seen: oak, maple, magic glue, a hammer and a saw
        const val REPAIRED = 25          // fixed, but locked: tell Brimstail
        const val GOT_DISCS = 30         // Brimstail's red square and yellow triangle: open the lock
        const val UNLOCKED = 35          // the front panel is open: three slots to fill
        const val OPERATIONAL = 36       // the machine runs: Izzie is not so cute
        const val HUNT = 40              // Brimstail: kill the creatures and tell the King
        const val TOLD_KING = 45         // Narnode: find them all
        const val ALL_KILLED = 50        // six dead: tell the King
        const val COMPLETE = 100

        // varbits of varp 844/845/848 (this cache's): the machine (0 locked, 1 broken, 2 unlocked), the six creatures
        // (0 cute, 1 evil, 2 gone), the four target numbers, the saw's charges, the two looked-at flags, the values in
        const val VB_MACHINE = 2502
        val VB_CREATURE = intArrayOf(2504, 2505, 2506, 2507, 2508, 2509)
        val VB_TARGET = intArrayOf(2510, 2511, 2512, 2513)
        const val VB_SAW_CHARGES = 2514
        const val VB_BOWL_SEEN = 2515
        const val VB_MACHINE_SEEN = 2516

        const val ATTR_BOWL = "/save:eyes:bowl"
        const val ATTR_MACHINE = "/save:eyes:machine"
        const val ATTR_KILLED = "/save:eyes:killed"             // bit i: creature i+1 is dead
        const val ATTR_EXTRA_DISCS = "/save:eyes:extra-discs"   // Brimstail has rooted out his three extra discs
        const val ATTR_HAZEL_INTRO = "/save:eyes:hazel-intro"   // Hazelmere's 'blah' already heard once
        const val ATTR_SAW = "/save:eyes:saw-charges"
        const val ATTR_TARGETS = "/save:eyes:targets"          // the four numbers, comma separated

        // NPCs (this cache's)
        const val BRIMSTAIL = 171
        const val BRIMSTAIL_SCENE = 4610
        const val SABOTEUR = 4611
        const val HAZELMERE = 669
        const val HAZELMERE_SCENE = 4647
        const val NARNODE = 670
        const val OAKNOCK = 4644
        const val GLOUPHRIE = 4645
        const val HEALTHORG = 4646
        const val HEALTHORG_TORTOISE = 4643
        val GNOME_SOLDIERS = intArrayOf(4638, 4639, 4640, 4641, 4642)
        val GOBLINS = intArrayOf(4633, 4634, 4635, 4636, 4637)
        /** The six spies: the spawned NPC, the cute and the evil form its varbit shows. */
        val CREATURES = intArrayOf(4613, 4616, 4619, 4622, 4625, 4628)
        val CUTE = intArrayOf(4614, 4617, 4620, 4623, 4626, 4629)
        val EVIL = intArrayOf(4615, 4618, 4621, 4624, 4627, 4630)
        /** Where each lives (the OSRS quest helper's tiles): by Brimstail, by Narnode, the Grand Tree's top, the
         *  tortoise pen, the Stronghold gate, the Spirit Tree. */
        val CREATURE_TILES = arrayOf(
            Location.create(2408, 9819, 0), Location.create(2465, 3494, 0), Location.create(2466, 3496, 3),
            Location.create(2422, 3526, 0), Location.create(2461, 3388, 0), Location.create(2462, 3443, 0))

        // Items (this cache's; the OSRS ids 9592-9627 are the same)
        const val MAGIC_GLUE = Items.MAGIC_GLUE_9592
        const val WEIRD_GLOOP = Items.WEIRD_GLOOP_9593
        const val GROUND_MUD = Items.GROUND_MUD_RUNES_9594
        const val CRYSTAL_SAW = Items.CRYSTAL_SAW_9625
        const val CRYSTAL_SEED = Items.SMALL_CRYSTAL_SEED_9626
        const val HANDWRITTEN_BOOK = Items.A_HANDWRITTEN_BOOK_9627
        const val VIOLET_PENTAGON = Items.VIOLET_PENTAGON_9624
        const val RED_SQUARE = Items.RED_SQUARE_9599
        const val YELLOW_TRIANGLE = Items.YELLOW_TRIANGLE_9606

        // Objects
        const val CAVE_ENTRANCE = 17209
        val CAVE_EXITS = intArrayOf(17222, 17223)
        const val DRAWERS = 17232
        const val PLANT = 17238
        const val BOWL = 17239
        const val PANEL = 17272
        const val MACHINE = 17280          // the big machine: 17241 whole, 17240 broken (Repair)
        const val COGS = 17281
        const val FRONT = 17282            // the lock: 17247 Unlock, 17246 broken (Repair), 17245 Operate
        const val EXCHANGER = 17283        // 17248 Use, 17249 broken (Repair)
        const val MACHINE_BROKEN = 17240
        const val MACHINE_WHOLE = 17241
        const val FRONT_LOCKED = 17247
        const val FRONT_BROKEN = 17246
        const val FRONT_OPERATE = 17245
        const val EXCHANGER_USE = 17248
        const val EXCHANGER_BROKEN = 17249

        // Hazelmere's mind spell: a caster's animation and the confuse spell's travelling and landing graphics
        // (this cache has no graphic named for the quest; guessed, see the report)
        const val MIND_SPELL_ANIM = 711
        const val MIND_SPELL_GFX = 103
        const val MIND_SPELL_HIT = 104

        val OUTSIDE = Location.create(2402, 3419, 0)
        val INSIDE = Location.create(2409, 9812, 0)
        val BRIMSTAIL_TILE = Location.create(2409, 9817, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.THE_EYES_OF_GLOUPHRIE)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.THE_EYES_OF_GLOUPHRIE, stage)
        }

        fun killed(player: Player) = getAttribute(player, ATTR_KILLED, 0)
        fun killedCount(player: Player) = Integer.bitCount(killed(player) and 0x3f)
        fun isKilled(player: Player, i: Int) = killed(player) and (1 shl i) != 0

        /** The machine's look for this player: 0 locked (whole), 1 broken, 2 unlocked. */
        fun machineState(stage: Int) = when {
            stage in SABOTAGED until REPAIRED -> 1
            stage >= UNLOCKED -> 2
            else -> 0
        }

        fun refresh(player: Player) {
            val stage = stage(player)
            setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage)
            setVarbit(player, VB_MACHINE, machineState(stage))
            for (i in 0 until 6) {
                setVarbit(player, VB_CREATURE[i], when {
                    stage >= COMPLETE || isKilled(player, i) -> 2
                    stage >= OPERATIONAL -> 1
                    else -> 0
                })
            }
            setVarbit(player, VB_BOWL_SEEN, if (getAttribute(player, ATTR_BOWL, false)) 1 else 0)
            setVarbit(player, VB_MACHINE_SEEN, if (getAttribute(player, ATTR_MACHINE, false)) 1 else 0)
            setVarbit(player, VB_SAW_CHARGES, getAttribute(player, ATTR_SAW, 0).coerceIn(0, 31))
            OaknockMachine.refresh(player)
        }

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.THE_GRAND_TREE) &&
                getStatLevel(player, Skills.CONSTRUCTION) >= 5 && getStatLevel(player, Skills.MAGIC) >= 46

        /** Brimstail's three extra discs: once, and again whenever the player has run out of discs altogether. */
        fun owedDiscs(player: Player) = !getAttribute(player, ATTR_EXTRA_DISCS, false) ||
            player.inventory.toArray().none { it != null && OaknockMachine.isDisc(it.id) }

        /** Hazelmere reaches into the player's head: his cast, the camera closing in, and the chime of the spell. */
        fun mindSpell(player: Player, npc: NPC) {
            face(npc, player)
            npc.animate(core.game.world.update.flag.context.Animation(MIND_SPELL_ANIM))
            spawnProjectile(npc, player, MIND_SPELL_GFX)
            player.graphics(core.game.world.update.flag.context.Graphics(MIND_SPELL_HIT))
            val cam = core.api.utils.PlayerCamera(player)
            cam.panTo(player.location.x, player.location.y, 200, 100)
            cam.rotateTo(npc.location.x, npc.location.y, 150, 100)
            runTask(player, 6) { cam.reset() }
        }

        /** The machine's last disc clicks home: the creatures stop looking cute. */
        fun creatureKilled(player: Player, index: Int) {
            if (stage(player) !in OPERATIONAL until COMPLETE || isKilled(player, index)) return
            setAttribute(player, ATTR_KILLED, killed(player) or (1 shl index))
            refresh(player)
            val n = killedCount(player)
            if (n >= 6) {
                setStage(player, ALL_KILLED)
                sendDialogue(player, "You've killed all the creatures now, you'd better tell the King...")
            } else {
                sendMessage(player, "I've killed $n spying creature${if (n == 1) "" else "s"} so far, maybe there are more to find...")
            }
        }

        /**
         * The quest's turn at an NPC another listener owns (Hazelmere and Narnode belong to The Grand Tree's
         * listener): true when this quest had something to say.
         */
        fun answer(player: Player, npc: NPC): Boolean {
            val stage = stage(player)
            return when (npc.id) {
                HAZELMERE -> if (stage in SEE_HAZELMERE until SABOTAGED) { core.game.dialogue.DialogueLabeller.open(player, HazelmereEyesDialogue(), npc); true } else false
                NARNODE -> if (stage in HUNT until COMPLETE && player.location.regionId == 9782) { core.game.dialogue.DialogueLabeller.open(player, NarnodeEyesDialogue(), npc); true } else false
                else -> false
            }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Brimstail?? in his cave in", ln++)
            line(player, "the south-west of the !!Tree Gnome Stronghold??.", ln++)
            line(player, "", ln++)
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed !!The Grand Tree??", ln++, isQuestComplete(player, Quests.THE_GRAND_TREE))
            line(player, "Level 5 !!Construction??", ln++, getStatLevel(player, Skills.CONSTRUCTION) >= 5)
            line(player, "Level 46 !!Magic??", ln++, getStatLevel(player, Skills.MAGIC) >= 46)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Brimstail has shown me a mystery in the cave behind his own.", ln++, stage > STARTED)
        if (stage == STARTED) {
            line(player, "I should have a careful look at everything in the !!next cave??", ln++)
            line(player, "and come back and tell !!Brimstail?? what I find.", ln++)
        }
        if (stage == LOOKED) line(player, "I've had a look around: I should tell !!Brimstail?? what I found.", ln++)
        if (stage >= SEE_HAZELMERE) {
            ln++
            line(player, "The machine was built by Oaknock the Engineer.", ln++, stage >= HEARD_HAZELMERE)
            if (stage in SEE_HAZELMERE until HEARD_HAZELMERE) {
                line(player, "Brimstail wants me to ask !!Hazelmere??, on his island east of", ln++)
                line(player, "!!Yanille??, about Oaknock's machine and about !!Glouphrie??.", ln++)
            }
        }
        if (stage >= HEARD_HAZELMERE) {
            line(player, "Hazelmere showed me how Glouphrie was exiled, and gave me", ln++, stage > HEARD_HAZELMERE)
            line(player, "a crystal disc for the machine.", ln++, stage > HEARD_HAZELMERE)
            if (stage == HEARD_HAZELMERE) line(player, "I should tell !!Brimstail?? everything Hazelmere told me.", ln++)
        }
        if (stage >= SABOTAGED) {
            ln++
            line(player, "While we talked someone sabotaged the machine!", ln++, stage >= REPAIRED)
            if (stage == SABOTAGED) line(player, "I should talk to !!Brimstail?? about it.", ln++)
            if (stage == ASSESS_DAMAGE) line(player, "I should have a look at the !!damage?? to the machine.", ln++)
            if (stage == INSPECTED) {
                line(player, "To repair it I need !!oak logs??, !!maple logs??, a !!hammer??, a !!saw??", ln++)
                line(player, "and some !!glue?? like Oaknock's: amber, smelling of pine, with", ln++)
                line(player, "flecks of glinting grey powder in it.", ln++)
            }
        }
        if (stage >= REPAIRED) {
            line(player, "I've repaired the machine, but it is locked.", ln++, stage > REPAIRED)
            if (stage == REPAIRED) line(player, "I should tell !!Brimstail?? I've fixed it.", ln++)
        }
        if (stage == GOT_DISCS) {
            line(player, "Brimstail gave me some more crystal discs. The lock has a", ln++)
            line(player, "slot for a disc and shows a !!number??. The !!machine panel?? and the", ln++)
            line(player, "!!exchanger?? beside it may help me find the right disc.", ln++)
        }
        if (stage >= UNLOCKED) line(player, "I've opened the machine's front panel.", ln++, stage > UNLOCKED)
        if (stage == UNLOCKED) line(player, "Now three numbers need !!discs??: one, then two, then three.", ln++)
        if (stage >= OPERATIONAL) {
            ln++
            line(player, "The machine works: Izzie, Brimstail's pet, is an evil creature!", ln++, stage > OPERATIONAL)
            if (stage == OPERATIONAL) line(player, "I should talk to !!Brimstail??.", ln++)
        }
        if (stage in HUNT until COMPLETE) {
            line(player, "The creatures are spies for the Arposandrans.", ln++)
            if (stage == HUNT) line(player, "I should tell !!King Narnode?? what is going on.", ln++)
            if (stage >= TOLD_KING) line(player, "King Narnode wants them all found and killed.", ln++, stage >= ALL_KILLED)
            line(player, "I have killed ${killedCount(player)} of them.", ln++)
            if (stage == ALL_KILLED) line(player, "I've killed all six: I should tell !!King Narnode??.", ln++)
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "I killed all six spies and told King Narnode. He gave me", ln++, true)
            line(player, "a small crystal seed that belonged to Oaknock.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed The Eyes of Glouphrie!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, CRYSTAL_SEED, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "12,000 Magic XP", ln++)
        drawReward(player, "2,500 Woodcutting XP", ln++)
        drawReward(player, "6,000 Runecrafting XP", ln++)
        drawReward(player, "250 Construction XP", ln++)
        drawReward(player, "A small crystal seed", ln++)
        rewardXP(player, Skills.MAGIC, 12000.0)
        rewardXP(player, Skills.WOODCUTTING, 2500.0)
        rewardXP(player, Skills.RUNECRAFTING, 6000.0)
        rewardXP(player, Skills.CONSTRUCTION, 250.0)
        refresh(player)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        refresh(player)
    }

    override fun updateVarps(player: Player) = refresh(player)

    override fun reset(player: Player) {
        removeAttributes(player, ATTR_BOWL, ATTR_MACHINE, ATTR_KILLED, ATTR_EXTRA_DISCS, ATTR_HAZEL_INTRO, ATTR_TARGETS)
        OaknockMachine.clear(player)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
