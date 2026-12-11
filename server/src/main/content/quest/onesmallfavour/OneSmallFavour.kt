package content.quest.onesmallfavour

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.plugin.Initializable
import org.rs09.consts.Components

/**
 * One Small Favour (2005): Yanni Salika of Shilo Village wants one red mahogany log. The jungle forester who has it
 * wants his axe sharpened, Brian in Port Sarim wants a character witness, Aggie wants her apprentice back from the
 * H.A.M. cult, and so on through twenty-odd people across the world to a gnome in the Feldip Hills who, at last, wants
 * nothing; then back through every one of them.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2005): the chain, its order and every option
 * label are the OSRS quest helper's, ids, varbits and tiles are this cache's, requirements, prices and rewards are the
 * 2009 wiki's. Dialogue is written for this world from the walkthrough, not copied from a transcript.
 *
 * The quest's own config (varp 416) runs from 5 to 285 and this engine reads a stage of 100 or more as complete, so
 * the stages here are the chain's steps counted from 1; each constant names the config value it stands for. The varp
 * is sent as 1 while the quest runs and 285 when it is done (what the quest list reads).
 */
@Initializable
class OneSmallFavour : Quest(Quests.ONE_SMALL_FAVOUR, 97, 96, 2, VARP, 0, 1, VARP_COMPLETE) {

    companion object {
        const val VARP = 416
        const val VARP_COMPLETE = 285

        const val STARTED = 1              // config 5. Yanni: a red mahogany log from a jungle forester
        const val GOT_AXE = 2              // 10. the forester's blunt axe: Captain Shanks, or Brian in Port Sarim
        const val SHANKS_TOLD = 3          // 15. Shanks: Brian is the man
        const val SEE_AGGIE = 4            // 20. Brian wants Aggie as a character witness
        const val FIND_JIMMY = 5           // 25 to 40. Aggie's apprentice is held by H.A.M.: Johanhus Ulsbrecht
        const val SEE_FRED = 6             // 45. Johanhus wants chickens: Fred the Farmer
        const val SEE_SETH = 7             // 50. Fred has none to spare: Seth Groats
        const val SEE_HORVIK = 8           // 55. Seth needs chicken cages: three steel bars to Horvik
        const val SEE_APOTHECARY = 9       // 60. Horvik is ill: the Apothecary
        const val SEE_TASSIE = 10          // 65. the Apothecary needs an airtight pot: Tassie Slipcast
        const val SEE_HAMMERSPIKE = 11     // 70. Tassie is being leaned on by Hammerspike Stoutbeard
        const val SEE_SANFEW = 12          // 75. Hammerspike wants to be a druid
        const val MAKE_TEA = 13            // 80 to 84. Sanfew: Guthix rest for Captain Bleemadge
        const val ASK_TEA = 14             // 86. Bleemadge has the tea
        const val SEE_ARHEIN = 15          // 88. Bleemadge needs T.R.A.S.H. from Arhein
        const val SEE_PHANTUWTI = 16       // 90. Arhein wants a weather report
        const val SEARCH_SCULPTURE = 17    // 95. Phantuwti's vision: a girl in the rock of the goblin cave
        const val SEE_CROMPERTY = 18       // 100. the sculpture names Wizard Cromperty
        const val SEE_TINDEL = 19          // 105. Cromperty needs iron oxide from Tindel Marchant
        const val SEE_RANTZ = 20           // 110. Tindel wants his mattress stuffed: Rantz
        const val SEE_GNORMADIUM = 21      // 115. Rantz's chompies are scared off by a gnome
        const val FIX_LIGHTS = 22          // 120. Gnormadium's eight landing lights
        const val LIGHTS_FIXED = 23        // 125
        const val RETURN_RANTZ = 24        // 130
        const val RETURN_TINDEL = 25       // 135. comfy mattress
        const val RETURN_CROMPERTY = 26    // 140. iron oxide
        const val FREE_PETRA = 27          // 145, 150. animate rock scroll: the Slagilith
        const val SLAGILITH_DEAD = 28      // 152, 155. read the scroll again
        const val PETRA_FREED = 29         // 160 to 170. back to Phantuwti
        const val SEARCH_VANE = 30         // 175. his weathervane is broken
        const val HIT_VANE = 31            // 176. it is stuck: a hammer
        const val TAKE_VANE = 32           // 177. search it again for the three parts
        const val MEND_VANE = 33           // 180. smith the parts and put them back
        const val VANE_FIXED = 34          // 185. Phantuwti's weather report
        const val RETURN_ARHEIN = 35       // 190
        const val RETURN_BLEEMADGE = 36    // 195
        const val RETURN_SANFEW = 37       // 200
        const val RETURN_HAMMERSPIKE = 38  // 205
        const val KILL_GANG = 39           // 210 to 220. three dwarf gang members
        const val GANG_DEAD = 40           // 225
        const val RETURN_TASSIE = 41       // 230
        const val MAKE_POT = 42            // 235. pot lid, airtight pot, to the Apothecary
        const val RETURN_HORVIK = 43       // 240. herbal tincture and breathing salts
        const val PIGEON_CAGES = 44        // 245. five pigeon cages
        const val RETURN_SETH = 45         // 250. five chicken cages
        const val RETURN_JOHANHUS = 46     // 255
        const val RETURN_AGGIE = 47        // 260
        const val RETURN_BRIAN = 48        // 265
        const val RETURN_FORESTER = 49     // 270. sharpened axe
        const val RETURN_YANNI = 50        // 275. red mahogany log
        const val COMPLETE = 100           // 285

        /** The landing lights: bit i of varbit 244 is light i mended (varbits 236 to 243), 245 to 252 its gem taken out. */
        const val VB_LIGHT_FIXED = 236
        const val VB_LIGHT_TAKEN = 245
        const val VB_LIGHTS = 244
        /** 1 makes all eight landing lights flash (the cache's objects 5820 to 5823). */
        const val VB_LIGHTS_FLASH = 256
        /** The weathervane's ornament, directionals and pillar put back, and the mended vane itself (object 5811). */
        const val VB_ORNAMENT = 253
        const val VB_DIRECTIONALS = 254
        const val VB_PILLAR = 255
        const val VB_VANE_FIXED = 258

        const val ATTR_GANG = "/save:favour:gang"

        fun stage(player: Player) = getQuestStage(player, Quests.ONE_SMALL_FAVOUR)
        fun setStage(player: Player, stage: Int) { if (stage(player) in 1 until stage) setQuestStage(player, Quests.ONE_SMALL_FAVOUR, stage) }

        /** What the quest unlocks, for an account that finished it. */
        fun unlocked(player: Player) = stage(player) >= COMPLETE

        /** The journal: for each stage, what was done to reach it and what to do now. */
        private val JOURNAL = listOf(
            STARTED to ("Yanni Salika asked me for one small favour: a red mahogany log." to "I should talk to a !!jungle forester?? south of !!Shilo Village??."),
            GOT_AXE to ("The forester will trade a log for a sharp axe and gave me his blunt one." to "I should ask !!Captain Shanks??, west of Shilo Village, or !!Brian?? in the !!Port Sarim?? axe shop to sharpen the !!blunt axe??."),
            SHANKS_TOLD to ("Captain Shanks says Brian in Port Sarim sharpens axes." to "I should take the !!blunt axe?? to !!Brian?? in the !!Port Sarim?? axe shop."),
            SEE_AGGIE to ("Brian kept the axe. He will sharpen it if Aggie stands as a character witness for his friend." to "I should talk to !!Aggie?? the witch in !!Draynor Village??."),
            FIND_JIMMY to ("Aggie will do it if I find her apprentice, Jimmy the Chisel." to "I should talk to !!Johanhus Ulsbrecht?? in the south of the !!H.A.M. hideout??, under the trapdoor west of Lumbridge."),
            SEE_FRED to ("Johanhus will let Jimmy go for a supply of chickens." to "I should talk to !!Fred the Farmer?? north of !!Lumbridge??."),
            SEE_SETH to ("Fred has no chickens to spare." to "I should talk to !!Seth Groats?? at the farm across the river, north-east of !!Lumbridge??."),
            SEE_HORVIK to ("Seth will send chickens if he gets five chicken cages from Horvik." to "I should take !!3 steel bars?? to !!Horvik?? in his armour shop in !!Varrock??."),
            SEE_APOTHECARY to ("Horvik took the steel but is too ill to work." to "I should ask the !!Apothecary?? in south-west !!Varrock?? for something for him."),
            SEE_TASSIE to ("The Apothecary gave me a herbal tincture and smashed his last airtight pot." to "I should talk to !!Tassie Slipcast?? in the pottery of the !!Barbarian Village??."),
            SEE_HAMMERSPIKE to ("Tassie can't work while Hammerspike Stoutbeard's gang threatens her." to "I should talk to !!Hammerspike Stoutbeard?? in the west of the !!Dwarven Mine??."),
            SEE_SANFEW to ("Hammerspike only ever wanted to be a druid." to "I should talk to !!Sanfew??, upstairs in the herblore shop in !!Taverley??."),
            MAKE_TEA to ("Sanfew will take the dwarf if Captain Bleemadge gets his Guthix rest tea and flies him to the Feldip Hills." to "I should make !!Guthix rest??: a !!bowl of hot water?? on an !!empty cup??, then !!2 guam??, a !!marrentill?? and a !!harralander??, and take it to !!Captain Bleemadge?? on !!White Wolf Mountain??."),
            ASK_TEA to ("I gave Captain Bleemadge his tea." to "I should ask !!Captain Bleemadge?? how the tea was."),
            SEE_ARHEIN to ("Bleemadge can't fly Sanfew without T.R.A.S.H. from Arhein." to "I should talk to !!Arhein?? on the dock in !!Catherby??."),
            SEE_PHANTUWTI to ("Arhein won't ship anything without a weather report." to "I should talk to !!Phantuwti Fanstuwi Farsight?? in the south-west house of !!Seers' Village??."),
            SEARCH_SCULPTURE to ("Phantuwti is distracted by visions of a girl held in the rock of a goblin cave." to "I should !!search the sculpture?? in the north-east of the !!cave south-east of the Fishing Guild??."),
            SEE_CROMPERTY to ("The sculpture is Petra Fiyed, turned to rock. Scratched beside her is the name of Wizard Cromperty." to "I should talk to !!Wizard Cromperty?? in north-east !!Ardougne??."),
            SEE_TINDEL to ("Cromperty can make an animate rock scroll if he has iron oxide." to "I should talk to !!Tindel Marchant?? on the dock at !!Port Khazard??."),
            SEE_RANTZ to ("Tindel will trade iron oxide for a comfortable mattress and gave me his stodgy one." to "I should take the !!stodgy mattress?? to !!Rantz?? the ogre in the east of the !!Feldip Hills??."),
            SEE_GNORMADIUM to ("Rantz can't get chompy feathers while a gnome scares the birds." to "I should talk to !!Gnormadium Avlafrim?? at the landing strip west of !!Rantz??."),
            FIX_LIGHTS to ("Gnormadium will be quiet once his landing lights work." to "I should !!search?? each of the eight !!landing lights?? for its gem, !!cut?? it with a !!chisel?? and !!put it back??."),
            LIGHTS_FIXED to ("All eight landing lights are flashing." to "I should tell !!Gnormadium Avlafrim??."),
            RETURN_RANTZ to ("Gnormadium is done. He wants no favour at all!" to "I should take the !!stodgy mattress?? back to !!Rantz??."),
            RETURN_TINDEL to ("Rantz stuffed the mattress with chompy feathers." to "I should take the !!comfy mattress?? to !!Tindel Marchant?? at !!Port Khazard??."),
            RETURN_CROMPERTY to ("Tindel gave me iron oxide." to "I should take the !!iron oxide?? to !!Wizard Cromperty?? in !!Ardougne??."),
            FREE_PETRA to ("Cromperty gave me an animate rock scroll." to "I should !!read the scroll?? beside the !!sculpture?? in the goblin cave, ready to fight what wakes. A !!pickaxe?? hurts it most."),
            SLAGILITH_DEAD to ("The rock woke as a Slagilith and I killed it." to "I should !!read the scroll again?? beside the !!sculpture??."),
            PETRA_FREED to ("Petra Fiyed is free." to "I should go back to !!Phantuwti?? in !!Seers' Village??."),
            SEARCH_VANE to ("Phantuwti can see again, but his weathervane is broken." to "I should climb to the !!roof?? of the long house in Seers' Village (up the ladder, then the ladder at the east end) and !!search the weathervane??."),
            HIT_VANE to ("The weathervane is rusted solid." to "I should use a !!hammer?? on the !!weathervane??."),
            TAKE_VANE to ("A good knock shook the weathervane loose." to "I should !!search the weathervane?? again, with !!3 free spaces??."),
            MEND_VANE to ("I have the three broken parts of the weathervane." to "I should mend them on an !!anvil?? with a !!hammer??: a !!bronze bar?? for the ornament, a !!steel bar?? for the directionals, an !!iron bar?? for the pillar; then use each on the !!weathervane??."),
            VANE_FIXED to ("The weathervane turns again." to "I should tell !!Phantuwti??."),
            RETURN_ARHEIN to ("Phantuwti gave me a weather report." to "I should take the !!weather report?? to !!Arhein?? in !!Catherby??."),
            RETURN_BLEEMADGE to ("Arhein has sent the T.R.A.S.H. up the mountain." to "I should talk to !!Captain Bleemadge?? on !!White Wolf Mountain??."),
            RETURN_SANFEW to ("Bleemadge will fly Sanfew to the Feldip Hills." to "I should tell !!Sanfew?? in !!Taverley??."),
            RETURN_HAMMERSPIKE to ("Sanfew will take a dwarf as an initiate." to "I should tell !!Hammerspike Stoutbeard?? in the !!Dwarven Mine??."),
            KILL_GANG to ("Hammerspike has changed his mind about druids and set his gang on me." to "I should kill !!three dwarf gang members??."),
            GANG_DEAD to ("I beat three of Hammerspike's gang." to "I should talk to !!Hammerspike Stoutbeard?? again."),
            RETURN_TASSIE to ("Hammerspike will leave Tassie alone." to "I should tell !!Tassie Slipcast?? in the !!Barbarian Village??."),
            MAKE_POT to ("Tassie showed me how to make pot lids." to "I should spin !!soft clay?? into a !!pot lid??, fire it, use it on a !!pot?? and take the !!airtight pot?? to the !!Apothecary??."),
            RETURN_HORVIK to ("The Apothecary gave me breathing salts." to "I should take the !!herbal tincture?? and !!breathing salts?? to !!Horvik??."),
            PIGEON_CAGES to ("Horvik is well enough to work." to "I should bring !!Horvik?? !!5 pigeon cages??. There is one behind a house in the middle of !!East Ardougne??."),
            RETURN_SETH to ("Horvik made five chicken cages." to "I should take the !!5 chicken cages?? to !!Seth Groats??."),
            RETURN_JOHANHUS to ("Seth is sending chickens to the H.A.M. hideout." to "I should talk to !!Johanhus Ulsbrecht?? in the !!H.A.M. hideout??."),
            RETURN_AGGIE to ("Johanhus let Jimmy the Chisel go." to "I should tell !!Aggie?? in !!Draynor Village??."),
            RETURN_BRIAN to ("Aggie will be a character witness." to "I should tell !!Brian?? in !!Port Sarim??."),
            RETURN_FORESTER to ("Brian sharpened the axe." to "I should take the !!sharpened axe?? to a !!jungle forester?? south of !!Shilo Village??."),
            RETURN_YANNI to ("The forester gave me a red mahogany log." to "I should take the !!red mahogany log?? to !!Yanni Salika?? in !!Shilo Village??."),
        )

        /** Breaks a journal sentence into lines the scroll can show, keeping `!!`..`??` highlights whole on each line. */
        fun wrap(text: String, width: Int = 50): List<String> {
            val lines = ArrayList<String>()
            var current = StringBuilder()
            var visible = 0
            var open = false
            for (word in text.split(" ")) {
                val length = word.replace("!!", "").replace("??", "").length
                if (visible > 0 && visible + 1 + length > width) {
                    if (open) current.append("??")
                    lines.add(current.toString())
                    current = StringBuilder(if (open) "!!" else "")
                    visible = 0
                }
                if (visible > 0) { current.append(' '); visible++ }
                current.append(word)
                visible += length
                if (word.lastIndexOf("!!") > word.lastIndexOf("??")) open = true
                else if (word.contains("??")) open = false
            }
            if (visible > 0) lines.add(current.toString())
            return lines
        }
    }

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val stage = getStage(player)
        if (stage == 0) {
            line(player, "I can start this quest by speaking to !!Yanni Salika?? in his", ln++)
            line(player, "antiques shop in !!Shilo Village??.", ln++)
            ln++
            line(player, "To complete this quest I need:", ln++)
            line(player, "!!Rune Mysteries??", ln++, isQuestComplete(player, Quests.RUNE_MYSTERIES))
            line(player, "!!Shilo Village??", ln++, isQuestComplete(player, Quests.SHILO_VILLAGE))
            line(player, "!!Druidic Ritual??", ln++, isQuestComplete(player, Quests.DRUIDIC_RITUAL))
            line(player, "!!Level 36 Agility??", ln++, getStatLevel(player, core.game.node.entity.skill.Skills.AGILITY) >= 36)
            line(player, "!!Level 25 Crafting??", ln++, getStatLevel(player, core.game.node.entity.skill.Skills.CRAFTING) >= 25)
            line(player, "!!Level 18 Herblore??", ln++, getStatLevel(player, core.game.node.entity.skill.Skills.HERBLORE) >= 18)
            line(player, "!!Level 30 Smithing??", ln++, getStatLevel(player, core.game.node.entity.skill.Skills.SMITHING) >= 30)
            line(player, "I must be able to defeat a !!level 92 Slagilith?? and three", ln++)
            line(player, "!!level 49 dwarf gang members??.", ln++)
            limitScrolling(player, ln, true)
            return
        }
        for ((at, text) in JOURNAL) {
            if (stage < at) break
            for (l in wrap(text.first)) line(player, l, ln++, true)
            if (stage == at) {
                ln++
                for (l in wrap(text.second)) line(player, l, ln++)
            }
        }
        if (stage >= COMPLETE) {
            for (l in wrap("Yanni's customer had already bought a chair elsewhere, but he rewarded me all the same.")) line(player, l, ln++, true)
            ln++
            line(player, "!!QUEST COMPLETE!", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed One Small Favour!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, FavourListeners.KEY_RING, 230)
        drawReward(player, "2 Quest Points", ln++)
        drawReward(player, "Two antique lamps: 10,000 XP each in a", ln++)
        drawReward(player, "skill of level 30 or more", ln++)
        drawReward(player, "A steel key ring", ln++)
        drawReward(player, "The gnome glider route to the Feldip Hills", ln++)
        drawReward(player, "You can make Guthix rest tea and pot lids", ln++)
        addItemOrDrop(player, FavourListeners.LAMP, 2)
        addItemOrDrop(player, FavourListeners.KEY_RING, 1)
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, STARTED)
        player.questRepository.syncronizeTab(player)
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.RUNE_MYSTERIES) && isQuestComplete(player, Quests.SHILO_VILLAGE) && isQuestComplete(player, Quests.DRUIDIC_RITUAL)

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    /** The lights flash once all eight are mended, and the mended vane stands once its three parts are back. */
    override fun updateVarps(player: Player) {
        val stage = stage(player)
        if (stage >= LIGHTS_FIXED) {
            setVarbit(player, VB_LIGHTS, 255, true)
            setVarbit(player, VB_LIGHTS_FLASH, 1, true)
        }
        if (stage >= VANE_FIXED) setVarbit(player, VB_VANE_FIXED, 1, true)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
