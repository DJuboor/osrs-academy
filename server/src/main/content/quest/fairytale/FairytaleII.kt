package content.quest.fairytale

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.plugin.Initializable
import org.rs09.consts.Components
import org.rs09.consts.Items

/**
 * Fairytale II - Cure a Queen (2006): Martin's crops still fail. Fairy Nuff's grotto has been ransacked and she and
 * the Queen are gone; the back of her healing certificate, read against the Cosmic Altar's sign, gives four fairy
 * ring codes. The Godfather lets you use the rings (the whole network, from that moment), and AIR, DLR, DJQ, AJS with
 * the certificate in hand lead to the hideout. The Godfather is the villain: his pocket holds the Queen's secateurs,
 * and when they are not enough Nuff asks for magic essence (a star flower from the Cosmic Being's plane, a gorak's
 * claw) to pour on the Queen.
 *
 * Built by the content README's method without a 2004 script: steps are the OSRS quest helper's, ids, varbits and tiles this
 * cache's, requirements and the certificate's text the 2009 wiki's. Stages are the quest's own varbit values (varbit
 * 2326 in varp 810: the cache's hideout people, the ransacked grotto and the sleeping Queen all read it), except that
 * complete is 100 here and 90 in the varbit.
 */
@Initializable
class FairytaleII : Quest(Quests.FAIRYTALE_II_CURE_A_QUEEN, 58, 57, 2, VARP, VARBIT, 0, 20, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 810
        const val VARBIT = 2326
        const val VARBIT_COMPLETE = 90
        /** 1 puts the fallen certificate on the grotto floor to Take; 2 once it has been taken. */
        const val VB_CERTIFICATE = 2327
        /** 1 hides Fairy Nuff from her grotto. */
        const val VB_NUFF_GONE = 2332

        const val STARTED = 20          // Martin: the crops still fail; see what happened in Zanaris
        const val DECODED = 30          // the certificate's back is read: AIR, DLR, DJQ, AJS
        const val PERMISSION = 40       // the Godfather's leave to use the fairy rings: the network is open
        const val FOUND_HIDEOUT = 45    // arrived in the hideout
        const val PICKPOCKET = 50       // Nuff and Fairy Very Wise: take the secateurs from the Godfather's pocket
        const val GOT_SECATEURS = 60    // picked
        const val GAVE_SECATEURS = 65   // handed to Nuff; they are not enough
        const val MAKE_POTION = 70      // magic essence: star flower, gorak claw powder
        const val QUEEN_AWAKE = 80      // the potion is poured; talk to the Queen
        const val COMPLETE = 100        // varbit 90

        const val ATTR_SIGN = "/save:fairy2:sign"
        const val ATTR_STUDIED = "/save:fairy2:studied"
        /** How far along AIR, DLR, DJQ the last dials were (0..3); AJS at 3 with the certificate is the hideout. */
        const val ATTR_SEQUENCE = "fairy2:sequence"

        val HIDEOUT_RING: Location = Location.create(2328, 4426, 0)
        private val SEQUENCE = arrayOf("AIR", "DLR", "DJQ", "AJS")
        val ESSENCE = intArrayOf(Items.MAGIC_ESSENCE1_9024, Items.MAGIC_ESSENCE2_9023, Items.MAGIC_ESSENCE3_9022, Items.MAGIC_ESSENCE4_9021)

        fun stage(player: Player) = getQuestStage(player, Quests.FAIRYTALE_II_CURE_A_QUEEN)
        fun setStage(player: Player, stage: Int) { if (stage(player) < stage) setQuestStage(player, Quests.FAIRYTALE_II_CURE_A_QUEEN, stage) }

        fun meetsRequirements(player: Player) =
            isQuestComplete(player, Quests.FAIRYTALE_I_GROWING_PAINS) && getStatLevel(player, Skills.THIEVING) >= 40 &&
                getStatLevel(player, Skills.FARMING) >= 49 && getStatLevel(player, Skills.HERBLORE) >= 57

        /** The fairy ring network: open from the Godfather's permission (2009's rule). */
        @JvmStatic fun ringsUnlocked(player: Player): Boolean = stage(player) >= PERMISSION

        /** A fairy ring in a house: the same. */
        @JvmStatic fun houseRingUnlocked(player: Player): Boolean = stage(player) >= PERMISSION

        /** Magic essence: mixed from the moment Nuff asks for it, and after the quest. */
        @JvmStatic fun canMakeEssence(player: Player): Boolean =
            stage(player) >= MAKE_POTION || hasRequirement(player, Quests.FAIRYTALE_II_CURE_A_QUEEN, false)

        /**
         * Every dialled code passes through here. AIR, DLR, DJQ in a row and then AJS, holding Nuff's certificate,
         * lands in the hideout instead of among the penguins; anything else is the ring's own destination (null).
         */
        @JvmStatic fun dial(player: Player, code: String): Location? {
            val at = getAttribute(player, ATTR_SEQUENCE, 0)
            if (code == SEQUENCE[3] && at == 3) {
                setAttribute(player, ATTR_SEQUENCE, 0)
                if (stage(player) < PERMISSION) return null
                if (!inInventory(player, Items.NUFFS_CERTIFICATE_9025)) {
                    sendMessage(player, "Maybe you should bring that certificate with you.")
                    return null
                }
                setStage(player, FOUND_HIDEOUT)
                return HIDEOUT_RING
            }
            setAttribute(player, ATTR_SEQUENCE, when (code) {
                SEQUENCE[at.coerceAtMost(2)] -> at + 1
                SEQUENCE[0] -> 1
                else -> 0
            })
            return null
        }

        /** The next button on the ring's screen toward the code still to dial: a dial turned once, or 21 to confirm. */
        @JvmStatic fun ringClick(player: Player): Int {
            val code = SEQUENCE[getAttribute(player, ATTR_SEQUENCE, 0)].lowercase()
            val dials = listOf(content.interfaces.FairyRingInterface.RING_1 to content.interfaces.FairyRingInterface.VB_RING_1,
                content.interfaces.FairyRingInterface.RING_2 to content.interfaces.FairyRingInterface.VB_RING_2,
                content.interfaces.FairyRingInterface.RING_3 to content.interfaces.FairyRingInterface.VB_RING_3)
            dials.forEachIndexed { i, (letters, varbit) -> if (letters[getVarbit(player, varbit)] != code[i]) return 23 + 2 * i }
            return 21
        }

        /** The quest helper's clicks while the ring's screen is open (the dials turn one notch a click). */
        fun puzzleClicks(player: Player): List<Map<String, Any>>? {
            if (player.interfaceManager.opened?.id != content.interfaces.FairyRingInterface.RINGS_IFACE) return null
            val button = ringClick(player)
            return listOf(linkedMapOf("interface" to content.interfaces.FairyRingInterface.RINGS_IFACE, "component" to button,
                "option" to if (button == 21) "Teleport" else "Turn dial"))
        }

        fun hasEssence(player: Player) = ESSENCE.any { inInventory(player, it) }
    }

    /** The quest starts when Martin's second answer is accepted, at its own first value. */
    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Martin the Master??", ln++)
            line(player, "!!Gardener?? in !!Draynor Village?? market, once he has had", ln++)
            line(player, "time to grow something.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Fairytale I - Growing Pains??", ln++, isQuestComplete(player, Quests.FAIRYTALE_I_GROWING_PAINS))
            line(player, "!!Level 40 Thieving??", ln++, getStatLevel(player, Skills.THIEVING) >= 40)
            line(player, "!!Level 49 Farming??", ln++, getStatLevel(player, Skills.FARMING) >= 49)
            line(player, "!!Level 57 Herblore??", ln++, getStatLevel(player, Skills.HERBLORE) >= 57)
            line(player, "I must be able to defeat a !!level 145 Gorak??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "Martin's crops are still failing, so the Fairy Queen cannot", ln++, true)
        line(player, "be well. I said I would find out what went wrong.", ln++, true)
        if (stage == STARTED) {
            ln++
            if (!inInventory(player, Items.NUFFS_CERTIFICATE_9025) && getVarbit(player, VB_CERTIFICATE) < 2) {
                line(player, "I should visit !!Fairy Nuff's grotto?? in the north-west of", ln++)
                line(player, "!!Zanaris?? and see how the Queen is.", ln++)
            } else {
                line(player, "Fairy Nuff's grotto has been ransacked and she and the", ln++)
                line(player, "Queen are gone. I found !!Nuff's certificate??: its back is", ln++)
                line(player, "covered in strange marks. I should !!study?? it and compare it", ln++)
                line(player, "with the !!sign?? by the !!Cosmic Altar?? ruins in the south of", ln++)
                line(player, "Zanaris, then study it again.", ln++)
            }
            line(player, "I could also ask the !!Fairy Godfather?? where the Queen is.", ln++)
        }
        if (stage >= DECODED && getAttribute(player, ATTR_STUDIED, false)) {
            line(player, "The back of Nuff's certificate reads: the Godfather attacked", ln++, true)
            line(player, "us; find us by the co-ordinates AIR, DLR, DJQ, AJS.", ln++, true)
            if (stage == DECODED) {
                ln++
                line(player, "Those are fairy ring codes. I need the !!Fairy Godfather's??", ln++)
                line(player, "permission to use the rings: I should ask him where the", ln++)
                line(player, "Queen could have been taken.", ln++)
            }
        }
        if (stage >= PERMISSION) {
            line(player, "The Fairy Godfather has let me use the fairy rings.", ln++, true)
            if (stage == PERMISSION) {
                ln++
                if (!getAttribute(player, ATTR_STUDIED, false)) {
                    line(player, "I still need to work out the back of !!Nuff's certificate??", ln++)
                    line(player, "(from her grotto) with the !!sign?? by the Cosmic Altar ruins.", ln++)
                } else {
                    line(player, "Carrying !!Nuff's certificate?? and wielding my !!Dramen staff??,", ln++)
                    line(player, "I should dial !!AIR??, !!DLR??, !!DJQ?? and then !!AJS?? at the fairy", ln++)
                    line(player, "ring in Zanaris, returning there between each.", ln++)
                }
            }
        }
        if (stage >= FOUND_HIDEOUT) {
            line(player, "I found the fairies' hideout.", ln++, true)
            if (stage == FOUND_HIDEOUT) {
                ln++
                line(player, "I should speak to !!Fairy Nuff?? in the hideout.", ln++)
            }
        }
        if (stage >= PICKPOCKET) {
            line(player, "The Godfather struck the Queen down and kept her secateurs.", ln++, true)
            if (stage == PICKPOCKET) {
                ln++
                line(player, "I should !!pick the Fairy Godfather's pocket?? in Zanaris for", ln++)
                line(player, "the !!Queen's secateurs??.", ln++)
            }
        }
        if (stage >= GOT_SECATEURS) {
            line(player, "I picked the Godfather's pocket.", ln++, true)
            if (stage == GOT_SECATEURS) {
                ln++
                line(player, "I should take the !!Queen's secateurs?? to !!Fairy Nuff?? in the", ln++)
                line(player, "hideout (AIR, DLR, DJQ, AJS with her certificate).", ln++)
            }
        }
        if (stage >= GAVE_SECATEURS) {
            line(player, "I gave Nuff the secateurs, but the Queen did not wake.", ln++, true)
            if (stage == GAVE_SECATEURS) {
                ln++
                line(player, "I should ask !!Fairy Nuff?? what else can be done.", ln++)
            }
        }
        if (stage >= MAKE_POTION) {
            line(player, "Nuff asked me to make a potion of magic essence.", ln++, true)
            if (stage == MAKE_POTION) {
                ln++
                if (hasEssence(player)) {
                    line(player, "I have the !!magic essence??. I should use it on the !!Fairy??", ln++)
                    line(player, "!!Queen?? in the hideout.", ln++)
                } else {
                    line(player, "A !!star flower?? (fairy ring !!CKP??, Farming 49 to pick) in a", ln++, inInventory(player, Items.MAGIC_ESSENCEUNF_9019))
                    line(player, "!!vial of water??, then !!gorak claws?? (fairy ring !!DIR??) ground", ln++)
                    line(player, "with a !!pestle and mortar?? and added. Herblore 57.", ln++)
                }
            }
        }
        if (stage >= QUEEN_AWAKE) {
            line(player, "I poured the magic essence on the Fairy Queen and she woke.", ln++, true)
            if (stage == QUEEN_AWAKE) {
                ln++
                line(player, "I should speak to the !!Fairy Queen??.", ln++)
            }
        }
        if (stage >= COMPLETE) {
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Fairytale II - Cure a Queen!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, Items.MAGIC_ESSENCE4_9021, 250)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "3,500 Herblore XP", ln++)
        drawReward(player, "2,500 Thieving XP", ln++)
        drawReward(player, "An antique lamp: 2,500 XP in a", ln++)
        drawReward(player, "skill of level 30 or more", ln++)
        rewardXP(player, Skills.HERBLORE, 3500.0)
        rewardXP(player, Skills.THIEVING, 2500.0)
    }

    override fun hasRequirements(player: Player) = meetsRequirements(player)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The grotto empties and the certificate falls when the quest starts; the hideout's people follow the stage. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VARBIT, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        if (stage >= STARTED) {
            setVarbit(player, VB_NUFF_GONE, 1, true)
            if (getVarbit(player, VB_CERTIFICATE) == 0) setVarbit(player, VB_CERTIFICATE, 1, true)
        }
        if (stage >= PICKPOCKET && getVarbit(player, FairytaleI.VB_GODFATHER) != 2) setVarbit(player, FairytaleI.VB_GODFATHER, 2, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
