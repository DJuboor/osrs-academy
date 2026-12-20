package content.event.random

import org.rs09.consts.Items
import content.event.random.MysteriousOldManNPC
import content.event.random.CerterNPC
import content.event.random.SergeantDamienNPC
import content.event.random.DrunkenDwarfNPC
import content.event.random.EvilBobNPC
import content.event.random.EvilChickenNPC
import content.event.random.FreakyForesterNPC
import content.event.random.MazeNPC
import content.event.random.GenieNPC
import content.event.random.PiousPeteNPC
import content.event.random.MimeKidnap
import content.event.random.PilloryNPC
import content.event.random.RickTurpentineNPC
import content.event.random.RiverTrollRENPC
import content.event.random.RockGolemRENPC
import content.event.random.QuizMasterNPC
import content.event.random.SandwichLadyRENPC
import content.event.random.ShadeRENPC
import content.event.random.StrangePlantNPC
import content.event.random.SwarmNPC
import content.event.random.TreeSpiritRENPC
import content.event.random.ZombieRENPC
import content.event.random.CaptArnavNPC // academy: the twelve random events of branch r-events
import content.event.random.BeekeeperNPC // academy
import content.event.random.CapnHandNPC // academy
import content.event.random.EntRENPC // academy
import content.event.random.MollyNPC // academy
import content.event.random.GravediggerNPC // academy
import content.event.random.DrJekyllNPC // academy
import content.event.random.KissTheFrogNPC // academy
import content.event.random.PinballNPC // academy
import content.event.random.PrisonPeteNPC // academy
import content.event.random.SecurityGuardNPC // academy
import content.event.random.OldManGiftNPC // academy
import content.event.random.StrangeBoxNPC // academy
import core.ServerConstants

import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import core.game.node.entity.skill.Skills

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - Strange box: which shapes and numbers each of the six box models (comps 1-6, models 3678-3680, 11031-11033)
 *   shows. The FACES table in `strangebox/StrangeBox.kt` is a guess; if it does not match the models, answers will
 *   look wrong. Needs eyes on the six models.
 * - Beekeeper iface 420: which arrow is which (1 left, 2 up, 4 down, 5 right), parts 10-13 as top-to-bottom order,
 *   target positions and tolerance (12 px).
 * - Pinball: even post id = lit; player start, troll and knock-back tiles inside region 7758.
 * - Evil Twin: Molly k matches suspect 3852+k and caged 3872+k; Molly's spot, arrival tile, pen bounds (1866-1875,
 *   5124-5131), cage tile; claw grab anim 4041 and floor-mark graphic 1243 are guesses.
 * - Beekeeper field tiles (1927,5045) and keeper tile; bees graphic 1171, keeper tele-other anim 1818.
 * - Hyde combat stats/animations; Security Guard defence 80; Cap'n Hand 2539 over 3354.
 * - Ent: lasts 100 ticks; messages are written (no source).
 * - Kidnapper for Pinball is the Mysterious Old Man (2009 article), not Flippa (OSRS).
 */

enum class RandomEvents(val npc: RandomEventNPC, val loot: WeightBasedTable? = null, val skillIds: IntArray = intArrayOf(), val type: String = "") {
    SANDWICH_LADY(npc = SandwichLadyRENPC()),
    GENIE(npc = GenieNPC()),
    CANDLELIGHT(npc = PiousPeteNPC(), skillIds = intArrayOf(Skills.PRAYER)),
    CERTER(npc = CerterNPC(), loot = WeightBasedTable.create(
        WeightedItem(Items.UNCUT_SAPPHIRE_1623,1,1,3.4),
        WeightedItem(Items.KEBAB_1971,1,1,1.7),
        WeightedItem(Items.UNCUT_EMERALD_1621,1,1,1.7),
        WeightedItem(Items.SPINACH_ROLL_1969,1,1,1.5),
        WeightedItem(Items.COINS_995,80,80,1.1),
        WeightedItem(Items.COINS_995,160,160,1.1),
        WeightedItem(Items.COINS_995,320,320,1.1),
        WeightedItem(Items.COINS_995,480,480,1.1),
        WeightedItem(Items.COINS_995,640,640,1.1),
        WeightedItem(Items.UNCUT_RUBY_1619,1,1,0.86),
        WeightedItem(Items.COINS_995,240,240,0.65),
        WeightedItem(Items.COSMIC_TALISMAN_1454,1,1,0.43),
        WeightedItem(Items.UNCUT_DIAMOND_1617,1,1,0.22),
        WeightedItem(Items.TOOTH_HALF_OF_A_KEY_985,1,1,0.1),
        WeightedItem(Items.LOOP_HALF_OF_A_KEY_987,1,1,0.1)
    )),
    MAZE(npc = MazeNPC()),
    MIME(MimeKidnap()),
    DRILL_DEMON(npc = SergeantDamienNPC()),
    EVIL_CHICKEN(npc = EvilChickenNPC()),
    STRANGE_PLANT(npc = StrangePlantNPC()),
    SWARM(npc = SwarmNPC()),
    EVIL_BOB(npc = EvilBobNPC(), skillIds = intArrayOf(Skills.FISHING, Skills.MAGIC)),
    DRUNKEN_DWARF(npc = DrunkenDwarfNPC()),
    RICK_TURPENTINE(npc = RickTurpentineNPC(), loot = CERTER.loot),
    SURPRISE_EXAM(npc = MysteriousOldManNPC(), type = "sexam"),
    FREAKY_FORESTER(npc = FreakyForesterNPC(), skillIds = intArrayOf(Skills.WOODCUTTING)),
    PILLORY(npc = PilloryNPC(), skillIds = intArrayOf(Skills.THIEVING)),
    TREE_SPIRIT(npc = TreeSpiritRENPC(), skillIds = intArrayOf(Skills.WOODCUTTING)),
    QUIZ_MASTER(npc = QuizMasterNPC()),
    RIVER_TROLL(RiverTrollRENPC(), skillIds = intArrayOf(Skills.FISHING)),
    ROCK_GOLEM(RockGolemRENPC(), skillIds = intArrayOf(Skills.MINING)),
    SHADE(ShadeRENPC(), skillIds = intArrayOf(Skills.PRAYER)),
    ZOMBIE(ZombieRENPC(), skillIds = intArrayOf(Skills.PRAYER)),
    GRAVEDIGGER(npc = GravediggerNPC(), skillIds = intArrayOf(Skills.PRAYER)), // academy: r-events
    KISS_THE_FROG(npc = KissTheFrogNPC()), // academy
    PRISON_PETE(npc = PrisonPeteNPC()), // academy
    CAPT_ARNAV(npc = CaptArnavNPC(), skillIds = intArrayOf(Skills.FARMING)), // academy
    JEKYLL(npc = DrJekyllNPC()), // academy
    STRANGE_BOX(npc = StrangeBoxNPC()), // academy: the Mysterious Old Man's box
    OLD_MAN_GIFT(npc = OldManGiftNPC()), // academy: the Mysterious Old Man who only wants a word
    PINBALL(npc = PinballNPC()), // academy
    BEEKEEPER(npc = BeekeeperNPC()), // academy
    ENT(npc = EntRENPC(), skillIds = intArrayOf(Skills.WOODCUTTING)), // academy
    EVIL_TWIN(npc = MollyNPC()), // academy
    CAPN_HAND(npc = CapnHandNPC(), loot = CapnHandNPC.LOOT), // academy
    SECURITY_GUARD(npc = SecurityGuardNPC(), loot = SecurityGuardNPC.LOOT); // academy

    companion object {
        @JvmField
        val randomIDs = values().map { it.npc.id }.toList()
        val skillMap = HashMap<Int, ArrayList<RandomEvents>>()
        val nonSkillList = ArrayList<RandomEvents>()

        init { populateMappings() }

        fun getSkillBasedRandomEvent (skill: Int) : RandomEvents? {
            return skillMap[skill]?.random()
        }

        fun getNonSkillRandom() : RandomEvents {
            return nonSkillList.filter { it != STRANGE_BOX || ServerConstants.STRANGE_BOX }.random() // academy: world.strange_box
        }

        private fun populateMappings() {
            for (event in values()) {
                if (!ServerConstants.INAUTHENTIC_CANDLELIGHT_RANDOM && event == CANDLELIGHT) {
                    continue
                }
                if (event == BEEKEEPER) {
                    continue // its hive screen can't be played yet: players could not finish it or leave
                }
                for (id in event.skillIds) {
                    val list = skillMap[id] ?: ArrayList<RandomEvents>().also { skillMap[id] = it }
                    list.add (event)
                }
                if (event.skillIds.isEmpty())
                    nonSkillList.add (event)
            }
        }
    }
}
