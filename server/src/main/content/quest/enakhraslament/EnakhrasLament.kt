package content.quest.enakhraslament

import content.data.Quests
import core.api.*
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Head item order 6989-6992 = Lazim, Zamorak, Icthlarin, camel (RuneLite gameval names; statue multilocs
 *   10958-10961 named in the same order).
 * - Spawn facings (0) and walk flags (stationary).
 * - Landing tile after the fall (3127,9327,0, checked against clipping at run time with a neighbour fallback);
 *   Camulet teleport lands at 3194,2926,0 (the OSRS east sand-pile landing).
 * - Animations and graphics: push 832, chisel 1309, cast 811, death 836, kill gfx 76, freeze gfx 369, teleport gfx
 *   110, climb-over 839, light 733: generic ids, not the quest's own.
 * - Boneguard damage (first 1-6, second 4-12 without the prayer): not in any source.
 * - Rubble gives Sandstone (5kg) (the helper's sandstone5 for the wall).
 * - Brazier Investigate levels 1/15/30/45 for logs/oak/willow/maple, 1 for candle and coal.
 * - Wall complete at varbit 1602 = 3 (helper's finishedWall), each load sets 1620 then trimming adds one.
 */

/**
 * Enakhra's Lament (2005): Lazim, a "sculptor" in the quarry south of the desert Bandit Camp, has you build a statue
 * that drops through the ground into Enakhra's temple. Its limbs open the bottom floor's doors, sigils the centre, a
 * camel head the pedestal; four elemental rooms open the barrier; Crumble Undead frees the first Boneguard; with
 * Protect from Melee the second, Akthanakos, asks you to finish the wall that seals Enakhra in. He gives the Camulet.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005): steps from the OSRS quest helper, dialogue
 * from the OSRS transcript (the RS one where OSRS has gaps), ids, varbits and tiles from this cache and map. Stages are
 * the quest's own varbit 1560 (varp 641) values, which the cache's Boneguard reads; complete is 100 here and 70 in the
 * varbit. Every other piece of state is the cache's own varbit for it, so the objects redraw themselves.
 */
@Initializable
class EnakhrasLament : Quest(Quests.ENAKHRAS_LAMENT, 54, 53, 2, VARP, VARBIT, 0, 10, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 641
        const val VARBIT = 1560
        const val VARBIT_COMPLETE = 70

        const val STARTED = 10      // build Lazim's statue
        const val IN_TEMPLE = 20    // fallen into the temple: limbs, sigils, the pedestal
        const val PUZZLES = 30      // the camel head is in the pedestal: four elemental rooms
        const val TOP_FLOOR = 40    // the barrier is open: the first Boneguard
        const val CRUMBLED = 50     // the first Boneguard is bones: the second one
        const val HELPING = 60      // Akthanakos asked you to finish his wall
        const val REWARDED = 65     // the Camulet is given: Enakhra and Akthanakos leave
        const val COMPLETE = 100    // varbit 70

        // Varbits (varp 641 to 643), named as the cache's quest helper names them.
        const val VB_BODY_BLURB = 1562      // Lazim asked for the body
        const val VB_HEAD_BLURB = 1563      // Lazim asked whose head
        const val VB_SMACKDOWN = 1564       // Lazim has heard "my head" once
        const val VB_REALLY_A_MAGE = 1566   // Lazim explained the temple
        const val VB_HANDED_HEAD = 1567     // Lazim gave back the statue's head
        const val VB_SEEN_BONEGUARD = 1570
        const val VB_SEEN_LARGER = 1571
        const val VB_HELPS = 1572
        const val VB_QUESTEND = 1573        // Lazim's first post-quest talk is done
        const val VB_CAMULET_USED = 1574    // teleports used of the four (all Camulets share them)
        const val VB_BLOOD = 1576           // Pentyn fed
        const val VB_ICE = 1577             // fountain melted (also hides the Crust of ice)
        const val VB_SMOKE = 1578           // furnace cleared (also hides the grate)
        const val VB_SHADOW = 1579          // six braziers lit
        const val VB_PEDESTAL_HEAD = 1580   // camel head in the pedestal
        val VB_BRAZIERS = intArrayOf(1581, 1582, 1583, 1584, 1585, 1586)
        const val VB_FALLEN = 1587          // 3 + the four limb bits: the fallen statue's look
        const val VB_LEFT_ARM = 1589
        const val VB_RIGHT_ARM = 1590
        const val VB_LEFT_LEG = 1591
        const val VB_RIGHT_LEG = 1592
        const val VB_STATUE = 1593          // 0 flat, 1 base, 2 body, 3 chiselled, 4 + head, falling 12/20 + head, 28 hole
        val VB_BOULDERS = intArrayOf(1598, 1599, 1600, 1601) // N, E, S, W: 1 is the secret entrance
        const val VB_WALL = 1602            // 0 to 3 layers added
        const val VB_LAZIM_WHERE = 1604     // 0 quarry, 1 bottom floor, 2 middle floor, 3 top floor
        const val VB_ENAKHRA_FORM = 1605    // 0 at the wall, 1 skeleton, 2 gone
        const val VB_AKTHANAKOS_FORM = 1606 // 0 Boneguard, 1 and 2 Akthanakos, 3 gone
        const val VB_LEFT_ARM_LOCK = 1607
        const val VB_RIGHT_ARM_LOCK = 1608
        const val VB_LEFT_LEG_LOCK = 1609
        const val VB_RIGHT_LEG_LOCK = 1610
        const val VB_Z_DOOR = 1611
        const val VB_M_DOOR = 1612
        const val VB_R_DOOR = 1613
        const val VB_K_DOOR = 1614
        const val VB_HEAD_CHOICE = 1615     // 0 Lazim, 1 Zamorak, 2 Icthlarin, 3 camel (valid once VB_HEAD_BLURB is 1)
        const val VB_CARRYING = 1617        // kg of sandstone Lazim holds
        const val VB_SEEN_PEDESTAL = 1618
        const val VB_WRONG_HEAD = 1619
        const val VB_WALL_TRIM = 1620       // a stone is on the wall, untrimmed

        /** Lazim checked the head the player carved and it is the one chosen: using it on the statue drops it. */
        const val ATTR_HEAD_OK = "/save:enakhra:head-ok"

        val HEADS = intArrayOf(Items.STONE_HEAD_6989, Items.STONE_HEAD_6990, Items.STONE_HEAD_6991, Items.STONE_HEAD_6992)
        val HEAD_NAMES = arrayOf("Lazim's", "Zamorak's", "Icthlarin's", "a camel's")
        val SANDSTONE = intArrayOf(Items.SANDSTONE_1KG_6971, Items.SANDSTONE_2KG_6973, Items.SANDSTONE_5KG_6975, Items.SANDSTONE_10KG_6977)
        val SANDSTONE_KG = intArrayOf(1, 2, 5, 10)
        const val CAMULET = Items.CAMULET_6707
        const val CAMULET_CHARGES = 4
        const val LAMENT_MUSIC = 542

        // NPCs (wrappers spawn; the cache shows the child by varbit)
        const val LAZIM_QUARRY = 3143
        const val LAZIM_BOTTOM = 3144
        const val LAZIM_MIDDLE = 3145
        const val LAZIM_TOP = 3146
        const val LAZIM = 3147
        val LAZIMS = intArrayOf(LAZIM_QUARRY, LAZIM_BOTTOM, LAZIM_MIDDLE, LAZIM_TOP, LAZIM)
        const val PENTYN = 3126
        const val BONEGUARD_WRAP = 3128
        const val BONEGUARD = 3129
        const val PILE_OF_BONES = 3130
        const val ICE_WRAP = 3132
        const val CRUST_OF_ICE = 3133
        const val GRATE_WRAP = 3134
        const val FURNACE_GRATE = 3135
        const val ENAKHRA_WRAP = 3136
        const val ENAKHRA = 3137
        const val ENAKHRA_STILL = 3138
        const val AKTHANAKOS_WRAP = 3139
        const val BIG_BONEGUARD = 3140
        const val AKTHANAKOS = 3141
        const val AKTHANAKOS_2 = 3142
        const val ENAKHRA_SKELETON = 3148
        const val AKTHANAKOS_SKELETON = 3149
        const val KNIGHT = 3150
        const val SKELETON = 3151

        /** Where the Camulet's Rub lands: the surface beside the temple's east secret entrance (OSRS's landing tile). */
        val CAMULET_DEST: Location = Location.create(3194, 2926, 0)
        /** Where the falling statue drops the player, beside the fallen statue and Lazim. */
        val TEMPLE_LANDING: Location = Location.create(3127, 9327, 0)

        fun stage(player: Player) = getQuestStage(player, Quests.ENAKHRAS_LAMENT)
        fun setStage(player: Player, stage: Int) { if (EnakhrasLament.stage(player) < stage) setQuestStage(player, Quests.ENAKHRAS_LAMENT, stage) }
        fun vb(player: Player, id: Int) = getVarbit(player, id)
        fun set(player: Player, id: Int, value: Int) = setVarbit(player, id, value, true)
        fun isOn(player: Player, id: Int) = getVarbit(player, id) != 0

        fun choice(player: Player) = vb(player, VB_HEAD_CHOICE)
        fun chosenHead(player: Player) = HEADS[choice(player)]
        fun carvedHead(player: Player): Int? = HEADS.firstOrNull { inInventory(player, it) }

        /** The four rooms of the middle floor are solved: the barrier opens and the pedestal's globes all shine. */
        fun roomsSolved(player: Player) = isOn(player, VB_BLOOD) && isOn(player, VB_ICE) && isOn(player, VB_SMOKE) && isOn(player, VB_SHADOW)

        fun allLocks(player: Player) = isOn(player, VB_LEFT_ARM_LOCK) && isOn(player, VB_RIGHT_ARM_LOCK) && isOn(player, VB_LEFT_LEG_LOCK) && isOn(player, VB_RIGHT_LEG_LOCK)
        fun allSigils(player: Player) = isOn(player, VB_Z_DOOR) && isOn(player, VB_M_DOOR) && isOn(player, VB_R_DOOR) && isOn(player, VB_K_DOOR)

        /** Called when one room is solved: the fourth opens the barrier and sends Lazim to the top floor. */
        fun roomSolved(player: Player) {
            if (!roomsSolved(player) || EnakhrasLament.stage(player) >= TOP_FLOOR) return
            sendMessage(player, "You hear a click from the magic barrier to the north.")
            setStage(player, TOP_FLOOR)
            set(player, VB_LAZIM_WHERE, 3)
        }

        /** Spells on these NPCs are the quest's (PacketProcessor skips the combat cast for them). */
        @JvmStatic fun isSpellTarget(node: Node?) = node is NPC && node.id in intArrayOf(BONEGUARD_WRAP, BONEGUARD, ICE_WRAP, CRUST_OF_ICE, GRATE_WRAP, FURNACE_GRATE)

        /** [l] if a player can stand there, else the first free neighbour. */
        fun free(l: Location): Location =
            listOf(l, l.transform(0, -1, 0), l.transform(1, 0, 0), l.transform(-1, 0, 0), l.transform(0, 1, 0)).firstOrNull { !RegionManager.isClipped(it) } ?: l

        fun camuletCharges(player: Player) = (CAMULET_CHARGES - vb(player, VB_CAMULET_USED)).coerceAtLeast(0)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = EnakhrasLament.stage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Lazim?? in the !!quarry??", ln++)
            line(player, "!!south of the Bandit Camp?? in the !!Kharidian Desert??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 50 Crafting", ln++, getStatLevel(player, Skills.CRAFTING) >= 50)
            line(player, "Level 45 Firemaking", ln++, getStatLevel(player, Skills.FIREMAKING) >= 45)
            line(player, "Level 43 Prayer", ln++, getStatLevel(player, Skills.PRAYER) >= 43)
            line(player, "Level 39 Magic", ln++, getStatLevel(player, Skills.MAGIC) >= 39)
            line(player, "I will need to be able to mine !!sandstone?? and !!granite??, or bring", ln++)
            line(player, "!!52 kg of sandstone?? and !!two 5 kg pieces of granite??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Lazim, a sculptor in the desert quarry, asked me to help him", ln++, stage > STARTED)
        line(player, "build a statue.", ln++, stage > STARTED)
        if (stage == STARTED) {
            ln++
            val statue = vb(player, VB_STATUE)
            when {
                statue == 0 -> {
                    line(player, "I need to bring Lazim !!32 kg of sandstone?? for the statue's", ln++)
                    line(player, "base, then !!chisel?? it and place it on the !!flat ground??.", ln++)
                    if (vb(player, VB_CARRYING) > 0) line(player, "He is holding !!${vb(player, VB_CARRYING)} kg?? of it so far.", ln++)
                }
                statue == 1 -> {
                    line(player, "The base is in place. Lazim needs !!20 kg of sandstone?? for the", ln++)
                    line(player, "statue's !!body??, which I should chisel and add to the base.", ln++)
                    if (vb(player, VB_CARRYING) > 0) line(player, "He is holding !!${vb(player, VB_CARRYING)} kg?? of it so far.", ln++)
                }
                statue == 2 -> line(player, "The body is on the base. I should !!chisel the statue??.", ln++)
                !isOn(player, VB_HEAD_BLURB) -> line(player, "The statue needs a head. I should ask !!Lazim?? about it.", ln++)
                else -> {
                    line(player, "I chose !!${HEAD_NAMES[choice(player)]} head?? for the statue. I need to carve it", ln++)
                    line(player, "from a !!5 kg piece of granite?? and put it on the statue.", ln++)
                }
            }
            limitScrolling(player, ln, false)
            return
        }
        line(player, "When I put the head on it, the statue fell through the ground", ln++, stage > IN_TEMPLE)
        line(player, "into an ancient temple, and Lazim pushed me in after it.", ln++, stage > IN_TEMPLE)
        if (stage == IN_TEMPLE) {
            ln++
            line(player, "Lazim says the treasure is at the top of the temple.", ln++)
            line(player, "The doors here take !!stone limbs?? from the fallen statue,", ln++, allLocks(player))
            line(player, "and the centre room's doors take the !!metal sigils??.", ln++, allSigils(player))
            if (isOn(player, VB_SEEN_PEDESTAL)) {
                line(player, "Upstairs a !!pedestal?? has a recess for a head. The statue's", ln++)
                line(player, "head doesn't fit: I need a !!mould?? of the recess and a new", ln++)
                line(player, "head carved from !!granite??.", ln++)
            }
            limitScrolling(player, ln, false)
            return
        }
        line(player, "A camel head opened the way to the middle floor's rooms.", ln++, stage > PUZZLES)
        if (stage == PUZZLES) {
            ln++
            line(player, "A !!magic barrier?? blocks the way north. Lazim thinks the four", ln++)
            line(player, "rooms on this floor hold puzzles that will open it:", ln++)
            line(player, "the !!knight?? to the north-west", ln++, isOn(player, VB_BLOOD))
            line(player, "the !!frozen fountain?? to the south-west", ln++, isOn(player, VB_ICE))
            line(player, "the !!smoky furnace?? to the north-east", ln++, isOn(player, VB_SMOKE))
            line(player, "the !!dark room?? to the south-east", ln++, isOn(player, VB_SHADOW))
            limitScrolling(player, ln, false)
            return
        }
        line(player, "I solved the four rooms and passed the barrier.", ln++, stage > TOP_FLOOR)
        if (stage == TOP_FLOOR) {
            ln++
            line(player, "A huge !!Boneguard?? blocks the way on the top floor. I may be", ln++)
            line(player, "able to free whatever is trapped in it with !!Crumble Undead??.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "Below the top floor, a second Boneguard tried to attack me.", ln++, stage > CRUMBLED)
        if (stage == CRUMBLED) {
            ln++
            line(player, "I should talk to the !!second Boneguard??, though perhaps with", ln++)
            line(player, "!!Protect from Melee?? on.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "It is Akthanakos, a mage Enakhra trapped in bone. He asked", ln++, stage > HELPING)
        line(player, "me to finish his wall and seal her in the temple.", ln++, stage > HELPING)
        if (stage == HELPING) {
            ln++
            if (vb(player, VB_WALL) >= 3) line(player, "The wall is built. I should talk to the !!Boneguard??.", ln++)
            else {
                line(player, "I need to take !!sandstone?? from the rubble, put it on the !!wall??", ln++)
                line(player, "and trim it with a !!chisel??: ${3 - vb(player, VB_WALL)} more load${if (3 - vb(player, VB_WALL) == 1) "" else "s"}.", ln++)
            }
            limitScrolling(player, ln, false)
            return
        }
        if (stage == REWARDED) {
            ln++
            line(player, "Akthanakos is free and gave me his amulet. I should talk to", ln++)
            line(player, "him again.", ln++)
            limitScrolling(player, ln, false)
            return
        }
        line(player, "The wall is built and Akthanakos is free. He gave me the", ln++, true)
        line(player, "Camulet, and he and Enakhra left to fight in the north.", ln++, true)
        ln++
        line(player, "!!QUEST COMPLETE!", ln++)
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Enakhra's Lament!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, CAMULET, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "7,000 Crafting XP", ln++)
        drawReward(player, "7,000 Mining XP", ln++)
        drawReward(player, "7,000 Firemaking XP", ln++)
        drawReward(player, "7,000 Magic XP", ln++)
        drawReward(player, "The Camulet", ln++)
        rewardXP(player, Skills.CRAFTING, 7000.0)
        rewardXP(player, Skills.MINING, 7000.0)
        rewardXP(player, Skills.FIREMAKING, 7000.0)
        rewardXP(player, Skills.MAGIC, 7000.0)
        set(player, VB_ENAKHRA_FORM, 2)
        set(player, VB_AKTHANAKOS_FORM, 3)
        set(player, VB_LAZIM_WHERE, 3)
    }

    override fun hasRequirements(player: Player) =
        getStatLevel(player, Skills.CRAFTING) >= 50 && getStatLevel(player, Skills.FIREMAKING) >= 45 &&
            getStatLevel(player, Skills.PRAYER) >= 43 && getStatLevel(player, Skills.MAGIC) >= 39

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The cache reads the stage itself: the first Boneguard turns to a pile of bones from 50. */
    override fun updateVarps(player: Player) {
        val stage = EnakhrasLament.stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
