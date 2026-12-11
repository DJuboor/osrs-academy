package content.quest.cabinfever

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.requirement.QuestRequirements
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Bill forms by OSRS gameval order: 3155 inn (FEVER_TEACH), 3156 cutscene, 3157 Phasmatys ship, 3158 battle (has
 *   Return-Home: confirmed), 3159 Mos inn, 3160 Mos ship; Mama cutscene 3165; enemy crew 3187-3196 (vislevel 57
 *   confirms); gull 3197.
 * - Items: canister 7149 (7118 accepted too), cannon ball 7119 (7147 accepted), repair plank 7148 (7121 accepted),
 *   per RuneLite gameval names.
 * - Varbit meanings beyond the helper: 1741 value 2 = burst by a bad load (helper only names 1 and 3), 1745 set with
 *   the fuse, 1760 = holes proofed count; 1748 (accuracy, 15 bits) unused.
 * - Spot anims 543/544 as cannonball/canister projectiles (both unnamed); 542 explosion, 545/546/547 named in
 *   gfxs.txt. Animations 3133-3137 named in the dump; 733 for lighting.
 * - Rope-swing fall chance (25% at 42 Agility down to 5%), fuse failure 1 in 4, cannonball hit 2 in 3, restock
 *   75/150/250 ticks, locker limits (5 fuses/canisters/balls, 4 ropes): no source gives numbers.
 * - Tiles: all landing, arrival and spawn tiles checked against the cache clipping map (decks plane 1, holds plane
 *   0, sail platforms plane 2); cutscene positions in The Other Inn from OSRS spawns and the clip map.
 */

/**
 * Cabin Fever (2006): Bill Teach's crew deserted him in Port Phasmatys, and the captain he quarrelled with waits off the
 * coast to sink the Adventurous. The player sails as his only hand: blows up the enemy's cannon from their own deck,
 * patches the three holes in the hull, plunders the enemy hold, repairs the Adventurous's cannon, shoots the enemy crew
 * with canister and holes their hull three times with cannonballs. Bill lands at Mos Le'Harmless, gives the Book o'
 * piracy and, afterwards, 10,000 coins and a free ferry between the two ports.
 *
 * No 2004 script exists (the quest is from 2006). Stages and the ship's varbits are the OSRS quest helper's (the cache's
 * own: varp 655 for the quest, 656 to 658 for the ship, every multiloc of the battle map keyed on them); dialogue is the
 * OSRS transcript, with the 2009-era lines from the RS transcript where OSRS added later text (the Pandemonium).
 *
 * The quest's config runs 0 to 140 in tens (the client's quest list reads above 130 as complete). This engine reads a
 * stage of 100 or more as complete, so a stage here is the config halved: 5 is the config's 10, 65 its 130.
 */
@Initializable
class CabinFever : Quest(Quests.CABIN_FEVER, 37, 36, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 655
        const val VARP_COMPLETE = 140

        const val STARTED = 5            // Bill in the inn: meet him on the Adventurous at the east dock
        const val BOARDED = 10           // "Ye came!": ready to sail
        const val SAILED = 15            // under attack: blow up the enemy's cannon
        const val SABOTAGED = 20         // their cannon is gone: tell Bill
        const val REPAIR_HULL = 25       // plank and paste the three holes
        const val HULL_REPAIRED = 30     // tell Bill
        const val PLUNDER = 35           // ten loads of plunder into the chest in the hold
        const val PLUNDERED = 40         // tell Bill
        const val FIX_CANNON = 45        // a new barrel from the gun locker on the broken cannon
        const val CANNON_FIXED = 50      // tell Bill
        const val SHOOT_CREW = 55        // canister at the enemy crew
        const val CREW_SHOT = 60         // tell Bill
        const val SINK = 65              // three cannonball holes in their hull
        const val COMPLETE = 100

        /** The coins Bill hands over when asked after the quest (the transcript's "Can I have that gold now?"). */
        const val ATTR_GOLD_CLAIMED = "/save:cabinfever:gold"
        /** The player left the battle: Bill's next lines say so (cleared when they sail again). */
        const val ATTR_RAN_AWAY = "/save:cabinfever:ran"

        fun stage(player: Player) = getQuestStage(player, Quests.CABIN_FEVER)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.CABIN_FEVER, stage) }
        fun configValue(stage: Int) = if (stage >= COMPLETE) VARP_COMPLETE else stage * 2
        fun lad(player: Player) = if (player.isMale) "lad" else "lass"

        /** Pirate's Treasure, Rum Deal and the four skills, as Requirement.kt lists them (an unbuilt Rum Deal is met by its own requirements). */
        fun canStart(player: Player) = QuestRequirements.CABIN_FEVER.requirements.all { it.evaluate(player).first }

        /** Mos Le'Harmless and Bill's ferry: the quest done. */
        fun canSailWithBill(player: Player) = isQuestComplete(player, Quests.CABIN_FEVER)

        /** Everything the ship's lockers and kegs hand out stays aboard. Rope, tinderbox, hammer and swamp paste are ordinary and stay with the player. */
        val SHIP_ITEMS = intArrayOf(
            CabinFeverItems.GUNPOWDER, CabinFeverItems.FUSE, CabinFeverItems.CANISTER, CabinFeverItems.CANISTER_ALT,
            CabinFeverItems.CANNON_BALL, CabinFeverItems.CANNON_BALLS, CabinFeverItems.RAMROD, CabinFeverItems.PLANK,
            CabinFeverItems.PLANK_ALT, CabinFeverItems.PLUNDER, CabinFeverItems.BARREL, CabinFeverItems.BROKEN_CANNON,
            CabinFeverItems.TACKS, CabinFeverItems.SHIP_ROPE, CabinFeverItems.SHIP_TINDERBOX,
        )

        fun stripShipItems(player: Player) {
            for (id in SHIP_ITEMS) {
                for (container in arrayOf(player.inventory, player.equipment)) {
                    val n = container.getAmount(id)
                    if (n > 0) container.remove(Item(id, n))
                }
            }
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = stage(player)
        if (s == 0) {
            line(player, "I can start this quest by speaking to !!Bill Teach?? in the !!inn?? at", ln++)
            line(player, "!!Port Phasmatys??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "Level 42 Agility", ln++, getStatLevel(player, Skills.AGILITY) >= 42)
            line(player, "Level 45 Crafting", ln++, getStatLevel(player, Skills.CRAFTING) >= 45)
            line(player, "Level 50 Smithing", ln++, getStatLevel(player, Skills.SMITHING) >= 50)
            line(player, "Level 40 Ranged", ln++, getStatLevel(player, Skills.RANGE) >= 40)
            line(player, "To have completed !!Pirate's Treasure??", ln++, isQuestComplete(player, Quests.PIRATES_TREASURE))
            line(player, "To have completed !!Rum Deal??", ln++, isQuestComplete(player, Quests.RUM_DEAL))
            ln++
            line(player, "I must be able to survive pirates of level 57 attacking me.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Bill Teach's crew deserted him after another captain vowed", ln++, true)
        line(player, "to sink his ship. I agreed to sail with him to Mos Le'Harmless.", ln++, true)
        ln++
        fun step(at: Int, until: Int, todo: Array<String>, done: Array<String>) {
            if (s < at) return
            if (s < until) {
                for (l in todo) line(player, l, ln++)
            } else {
                for (l in done) line(player, l, ln++, true)
                ln++
            }
        }
        step(STARTED, SAILED, arrayOf("I should meet !!Bill?? aboard the !!Adventurous?? at the !!east dock?? of", "Port Phasmatys and tell him when I'm ready to sail."),
            arrayOf("We set sail, and the enemy ship found us at once."))
        step(SAILED, SABOTAGED, arrayOf("Their cannon holed us and destroyed ours. I must take a", "!!fuse?? from the !!gun locker?? and !!rope?? from the !!repair locker??,",
            "swing over from the sails and blow up their !!powder barrel??."),
            arrayOf("I blew up their powder barrel and their cannon with it."))
        step(SABOTAGED, REPAIR_HULL, arrayOf("I should tell !!Bill?? their cannon is gone."), arrayOf())
        step(REPAIR_HULL, HULL_REPAIRED, arrayOf("The hold is taking on water. Each of the !!three holes?? needs", "two !!repair planks?? and ten !!tacks?? hammered over it, then",
            "!!swamp paste?? to seal it. The !!repair locker?? has them."),
            arrayOf("I nailed planks over the three holes and sealed them."))
        step(HULL_REPAIRED, PLUNDER, arrayOf("I should tell !!Bill?? the holes are plugged."), arrayOf())
        step(PLUNDER, PLUNDERED, arrayOf("Bill wants !!ten loads of plunder?? from the enemy hold put in", "the !!plunder storage?? in our hold. The pirates restock their",
            "chest, crate and barrel as the fight goes on.", "Loads stored: ${getVarbit(player, CabinFeverShip.VB_STORED)} of 10."),
            arrayOf("I stored ten loads of their plunder in our hold."))
        step(PLUNDERED, FIX_CANNON, arrayOf("I should tell !!Bill?? the plunder is stored."), arrayOf())
        step(FIX_CANNON, CANNON_FIXED, arrayOf("I must replace our cannon's broken barrel with a new one", "from the !!gun locker??."),
            arrayOf("I fitted our cannon with a new barrel."))
        step(CANNON_FIXED, SHOOT_CREW, arrayOf("I should tell !!Bill?? the cannon is ready."), arrayOf())
        step(SHOOT_CREW, CREW_SHOT, arrayOf("I must fire !!canister?? at their crew: powder from the keg, tamp", "it with the !!ramrod??, a canister round, a !!fuse??, then light it.",
            "Clean the barrel with the ramrod after every shot."),
            arrayOf("I fired canister into their crew."))
        step(CREW_SHOT, SINK, arrayOf("I should tell !!Bill?? I've hit their crew."), arrayOf())
        step(SINK, COMPLETE, arrayOf("I must hole their hull !!three times?? with !!cannonballs?? from the", "gun locker, loading the cannon the same way.",
            "Holes so far: ${getVarbit(player, CabinFeverShip.VB_ENEMY_HULL)} of 3."),
            arrayOf("I sank the enemy ship and we made it to Mos Le'Harmless."))
        if (s >= COMPLETE) {
            line(player, "Bill gave me a Book o' piracy and a share of the loot. He", ln++, true)
            line(player, "will sail me between Port Phasmatys and Mos Le'Harmless.", ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed the Cabin Fever Quest!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, CabinFeverItems.BOOK, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "7,000 Smithing XP", ln++)
        drawReward(player, "7,000 Crafting XP", ln++)
        drawReward(player, "7,000 Agility XP", ln++)
        drawReward(player, "The Book o' piracy", ln++)
        drawReward(player, "Access to Mos Le'Harmless", ln++)
        drawReward(player, "Charter ship prices halved", ln++)
        rewardXP(player, Skills.SMITHING, 7000.0)
        rewardXP(player, Skills.CRAFTING, 7000.0)
        rewardXP(player, Skills.AGILITY, 7000.0)
        stripShipItems(player)
        addItemOrDrop(player, CabinFeverItems.BOOK)
    }

    /** Quest.start would set stage 10; Bill's yes leaves it at the config's 10, which is stage 5 here. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) = canStart(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        setVarp(player, VARP, configValue(stage(player)), true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}

/** The quest's items: the cache's own (OSRS gameval names in brackets). */
object CabinFeverItems {
    const val GUNPOWDER = 7108       // FEVER_GUNPOWDER
    const val FUSE = 7109            // FEVER_FUSE
    const val CANISTER_ALT = 7118    // FEVER_CANNISTER_LOAD
    const val CANNON_BALL = 7119     // FEVER_CANNON_BALL
    const val RAMROD = 7120          // FEVER_CANNON_PROD
    const val PLANK_ALT = 7121       // FEVER_NAIL_PLANK
    const val PLUNDER = 7143
    const val BOOK = 7144            // Book o' piracy
    const val BARREL = 7145          // FEVER_CANNON: the cannon barrel
    const val BROKEN_CANNON = 7146
    const val CANNON_BALLS = 7147
    const val PLANK = 7148           // FEVER_REPAIR_PLANK
    const val CANISTER = 7149        // FEVER_CANNISTER
    const val TACKS = 7150
    const val SHIP_ROPE = 7155       // FEVER_ROPE: the one lying on the enemy deck
    const val SHIP_TINDERBOX = 7156  // FEVER_TINDERBOX: the one lying in the hold
    const val ROPE = 954
    const val TINDERBOX = 590
    const val HAMMER = 2347
    const val SWAMP_PASTE = 1941
    const val STEEL_CANNONBALL = 2
    const val COINS = 995

    val ROPES = intArrayOf(ROPE, SHIP_ROPE)
    val PLANKS = intArrayOf(PLANK, PLANK_ALT)
    val CANISTERS = intArrayOf(CANISTER, CANISTER_ALT)
    val BALLS = intArrayOf(CANNON_BALL, CANNON_BALLS)
    /** "A tinderbox, candle or any sort of flame will do." */
    val FLAMES = intArrayOf(TINDERBOX, SHIP_TINDERBOX, 33, 32, 594, 4524, 4531, 4539, 5013, 7053)
    /** Bullseye lanterns: the flame is shuttered away. */
    val BULLSEYES = intArrayOf(4550, 4702)
}
