package content.quest.deathtothedorgeshuun

import content.data.LightSource
import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.quest.Quest
import core.game.node.entity.skill.Skills
import core.plugin.Initializable
import org.rs09.consts.Components

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **Store room guard posts (template tiles), from the quest helper's points, not checked against the map's
 *   walls:** guard 1 2570,5189; guard 2 2566,5192; the patrol 2567-2575,5195; guard 4 2577,5198; guard 5 2572,5202.
 *   Guards' facing and the "sight" lines (same row/column, short range) are my model of the quest helper's
 *   description.
 * - Crack crossing moves the player one tile north or south of the crack (2569,5190 / 2569,5194).
 * - **The mill copy:** Sigmund at 2000,5087 (the helper's tile); guard posts 2001,5089 / 2002,5086 / 2001,5084;
 *   arrival at 2023,5087; the copy's south end (local y ≤ 1) leads to the real corridor at 3245,9662. Post-quest
 *   real cellar arrival is 3239,9694.
 * - **NPC ids by name, models and level:**
 *   - Zanik 4339 follower, 4340 H.A.M. robes, 4341 crate, 4342 showdown.
 *   - Sigmund 4332/4333/4334/4335 by headicon (0 melee, 1 missiles, 2 magic; 4335 missiles against Zanik).
 *   - Store guards 4301-4305, plus 4306 at the door; mill guard 4336.
 *   - Mill dwarf 4316, members 4318/4320 (morph NPCs 4315/4317/4319 at varbit 7-9).
 * - **Stats and animations:**
 *   - Sigmund's stats (47/47/50, 60 HP) and the mill guards' (22s, 31 HP, from H.A.M. Guard 1712) are guesses.
 *   - Animations: bolt projectile 27, death 836, smash 401, pick-lock 2244, squeeze 2589, ladder 827/828.
 *   - The glow graphic 1035 is borrowed from the Tears' glow.
 * - **Places:**
 *   - City door destination is 2747,5374 and the bone door goes back to 3317,9603, both from the shortest-path
 *     transports in `server/data/academy/transports.json`.
 *   - Dartog's spawn is 3247,9646; Deacon 3166,9626; cutscene positions in Juna's cave, the meeting room (table at
 *     2571,5211-5213) and the mines.
 *   - Dartog's travel targets come from `transports.json`'s "Dartog" rows.
 *   - Lumbridge "edge" bounds are my rectangle.
 * - The post-quest real cellar arrival is 3238,9695 (3239,9694 is not a tile to stand on).
 */

/**
 * Death to the Dorgeshuun (2006): Mistag asks you to guide the first Dorgeshuun to visit the surface, Zanik. You show
 * her Lumbridge, take her into the H.A.M. hideout in disguise, sneak past the store room guards with her crossbow,
 * overhear the H.A.M. plot and are caught; Zanik is killed, Juna brings her back with the Tears of Guthix, and the two
 * of you stop Sigmund flooding Dorgesh-Kaan from the water mill cellar.
 *
 * Built by the content README's method without a 2004 script (the quest is from 2006): dialogue is the OSRS wiki transcript's,
 * word for word; steps and option labels are the OSRS quest helper's; ids, varbits and tiles are this cache's (the
 * quest's varbits 2258 to 2283 in varps 794 and 797 are laid out as OSRS lays them out, and the cache's own loc and NPC
 * morphs read them: Dartog appears and the tunnels open at 13, the mill's dwarf and H.A.M. members at 7 to 9, the
 * trapdoor in the hideout by varbit 2270, Zanik's body by 2271, Zanik in the cellar by 2264). Stages are the main
 * varbit's values, except that complete is 100 here and 13 in the varbit.
 */
@Initializable
class DeathToTheDorgeshuun : Quest(Quests.DEATH_TO_THE_DORGESHUUN, 43, 42, 1, VARP, VB_MAIN, 0, 1, VARBIT_COMPLETE) {

    companion object {
        const val VARP = 794
        const val VB_MAIN = 2258
        const val VARBIT_COMPLETE = 13
        const val VB_DUKE = 2259
        const val VB_PRIEST = 2260
        const val VB_GOBLINS = 2261
        const val VB_CITIZENS = 2262
        const val VB_SUN = 2263
        /** 1 shows Zanik waiting in the castle cellar (NPC 4338 shows 4337). */
        const val VB_IN_CELLAR = 2264
        const val VB_SHOP = 2265
        const val VB_EDGE_WARNED = 2266
        const val VB_HAM_CIVILIANS = 2267
        const val VB_DEACON = 2268
        const val VB_JOHANHUS = 2269
        /** The trapdoor south of the hideout's stage (loc 15766): 0 rubble, 1 hidden trapdoor, 2 open, 3 rubble. */
        const val VB_TRAPDOOR = 2270
        /** 1 shows Zanik's body outside the hideout (loc 15712 shows 15711). */
        const val VB_CORPSE = 2271
        const val VB_COLLECTING_TEARS = 2272
        const val VB_SIGMUND_PRESENT = 2273
        val VB_GUARD_WARNED = intArrayOf(2274, 2276, 0, 2279, 2281)
        val VB_GUARD_DEAD = intArrayOf(2275, 2277, 2278, 2280, 2282)
        const val VB_MILL_GUARDS = 2283

        const val NOT_STARTED = 0
        const val TALKED_MISTAG = 1
        const val MET_ZANIK = 2
        const val TOUR = 3
        const val HAM = 4
        const val STOREROOM = 5
        const val ZANIK_DEAD = 6
        const val TEARS = 7
        const val REVIVED = 8
        const val MILL = 9
        const val SIGMUND = 10
        const val MACHINE = 11
        const val TUNNEL = 12
        const val COMPLETE = 100

        // items
        const val HAM_SHIRT = 4298
        const val HAM_ROBE = 4300
        const val HAM_HOOD = 4302
        const val HAM_CLOAK = 4304
        const val HAM_LOGO = 4306
        const val HAM_GLOVES = 4308
        const val HAM_BOOTS = 4310
        val HAM_SET = intArrayOf(HAM_SHIRT, HAM_ROBE, HAM_HOOD, HAM_CLOAK, HAM_LOGO, HAM_GLOVES, HAM_BOOTS)
        const val ZANIK_BODY = 8870
        const val ZANIK_CRATE = 8871
        const val TORCH = 594

        fun stage(player: Player) = getQuestStage(player, Quests.DEATH_TO_THE_DORGESHUUN)
        fun setStage(player: Player, stage: Int) {
            if (stage(player) < stage) setQuestStage(player, Quests.DEATH_TO_THE_DORGESHUUN, stage)
        }
        fun vb(player: Player, varbit: Int) = getVarbit(player, varbit)
        fun setVb(player: Player, varbit: Int, value: Int) = setVarbit(player, varbit, value, true)

        fun wearsHam(player: Player) = HAM_SET.all { inEquipment(player, it) }
        fun hamCount(player: Player, id: Int) = amountInInventory(player, id) + (if (inEquipment(player, id)) 1 else 0)
        fun hasTwoSets(player: Player) = HAM_SET.all { hamCount(player, it) >= 2 }
        fun handsFull(player: Player) = player.equipment[3] != null || player.equipment[5] != null

        fun tourDone(player: Player) = intArrayOf(VB_DUKE, VB_CITIZENS, VB_PRIEST, VB_GOBLINS, VB_SHOP, VB_SUN).all { vb(player, it) == 1 }

        /**
         * The bone dagger's and the Dorgeshuun crossbow's special attacks are Zanik's to teach.
         */
        @JvmStatic fun maySpecial(player: Player): Boolean {
            if (isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN)) return true
            sendMessage(player, "You need to complete Death to the Dorgeshuun before you can use this special attack.")
            return false
        }
    }

    override fun start(player: Player) {
        player.questRepository.setStage(this, TALKED_MISTAG)
        player.questRepository.syncronizeTab(player)
        updateVarps(player)
    }

    override fun setStage(player: Player, stage: Int) {
        super.setStage(player, stage)
        updateVarps(player)
    }

    override fun updateVarps(player: Player) {
        val stage = stage(player)
        setVarbit(player, VB_MAIN, if (stage >= COMPLETE) VARBIT_COMPLETE else stage, true)
        // Mistag sends the player to Zanik in the Lumbridge cellar: she stands there from the start (nothing showed her
        // until the first cutscene, which is after meeting her)
        if (stage == TALKED_MISTAG) setVb(player, VB_IN_CELLAR, 1)
        if (stage >= COMPLETE) {
            setVb(player, VB_IN_CELLAR, 0)
            setVb(player, VB_CORPSE, 0)
            // the store room stays reachable through its hidden trapdoor
            if (vb(player, VB_TRAPDOOR) != 2) setVb(player, VB_TRAPDOOR, 1)
        }
    }

    override fun hasRequirements(player: Player) =
        isQuestComplete(player, Quests.THE_LOST_TRIBE) && getStatLevel(player, Skills.AGILITY) >= 23 && getStatLevel(player, Skills.THIEVING) >= 23

    override fun drawJournal(player: Player, stage: Int) {
        super.drawJournal(player, stage)
        var ln = 11
        val s = stage(player)
        if (s == NOT_STARTED) {
            line(player, "I can start this quest by speaking to !!Mistag?? in the !!Dorgeshuun??", ln++)
            line(player, "!!mines?? beneath !!Lumbridge Castle??.", ln++)
            ln++
            line(player, "To start this quest I need:", ln++)
            line(player, "To have completed The Lost Tribe", ln++, isQuestComplete(player, Quests.THE_LOST_TRIBE))
            line(player, "Level 23 Agility", ln++, getStatLevel(player, Skills.AGILITY) >= 23)
            line(player, "Level 23 Thieving", ln++, getStatLevel(player, Skills.THIEVING) >= 23)
            limitScrolling(player, ln, true)
            return
        }
        line(player, "!!Mistag?? asked me to act as a guide for a Dorgeshuun agent", ln++, s > TALKED_MISTAG)
        line(player, "visiting the surface. We both need !!H.A.M. robes?? as disguises.", ln++, s > TALKED_MISTAG)
        if (s >= MET_ZANIK) {
            line(player, "The agent is !!Zanik??. I need to bring her two full sets of", ln++, s > MET_ZANIK)
            line(player, "!!H.A.M. robes??: shirt, robe, hood, cloak, gloves, boots and logo.", ln++, s > MET_ZANIK)
        }
        if (s >= TOUR) {
            line(player, "I am showing Zanik around !!Lumbridge??.", ln++, s > TOUR)
            if (s == TOUR) {
                line(player, "The Duke of Lumbridge", ln++, vb(player, VB_DUKE) == 1)
                line(player, "The sky outside the castle", ln++, vb(player, VB_SUN) == 1)
                line(player, "Some of the townspeople", ln++, vb(player, VB_CITIZENS) == 1)
                line(player, "Someone who knows about the gods", ln++, vb(player, VB_PRIEST) == 1)
                line(player, "The goblins east of the river", ln++, vb(player, VB_GOBLINS) == 1)
                line(player, "A shop, for a souvenir", ln++, vb(player, VB_SHOP) == 1)
            }
        }
        if (s >= HAM) {
            line(player, "Zanik told me about the mark on her forehead. Now we are", ln++, s > HAM)
            line(player, "going into the !!H.A.M. hideout?? in disguise to find out", ln++, s > HAM)
            line(player, "what they are planning.", ln++, s > HAM)
        }
        if (s >= STOREROOM) {
            line(player, "Zanik found a hidden trapdoor. We must find where the", ln++, s > STOREROOM)
            line(player, "H.A.M. leaders make their plans without being caught.", ln++, s > STOREROOM)
        }
        if (s >= ZANIK_DEAD) {
            line(player, "We were caught. The H.A.M. killed Zanik, but the mark on", ln++, s > ZANIK_DEAD)
            line(player, "her forehead is glowing. I should take her to !!Juna??.", ln++, s > ZANIK_DEAD)
        }
        if (s >= TEARS) {
            line(player, "Juna will bring Zanik back to life if I collect twenty", ln++, s > TEARS)
            line(player, "!!Tears of Guthix?? with both hands free.", ln++, s > TEARS)
        }
        if (s >= REVIVED) {
            line(player, "Zanik is alive! The H.A.M. are digging a tunnel from the", ln++, s > REVIVED)
            line(player, "!!water mill?? cellar to flood the city. She is waiting for me", ln++, s > REVIVED)
            line(player, "in the !!castle cellar??.", ln++, s > REVIVED)
        }
        if (s >= MILL) {
            line(player, "I need to get Zanik into the water mill cellar unseen,", ln++, s > MILL)
            line(player, "wearing my !!H.A.M. robes??.", ln++, s > MILL)
        }
        if (s >= SIGMUND) line(player, "I must defeat !!Sigmund?? and his guards.", ln++, s > SIGMUND)
        if (s >= MACHINE) line(player, "Sigmund escaped. I must smash the !!drilling machine??.", ln++, s > MACHINE)
        if (s >= TUNNEL) line(player, "We can follow the tunnel south back to the mines.", ln++, s > TUNNEL)
        if (s >= COMPLETE) {
            ln++
            line(player, "%%QUEST COMPLETE!&&", ln++)
        }
        limitScrolling(player, ln, false)
    }

    override fun finish(player: Player) {
        var ln = 10
        super.finish(player)
        setInterfaceText(player, "You have completed Death to the Dorgeshuun!", Components.QUEST_COMPLETE_SCROLL_277, 4)
        sendItemZoomOnInterface(player, Components.QUEST_COMPLETE_SCROLL_277, 5, ZANIK_BODY, 230)
        drawReward(player, "1 Quest Point", ln++)
        drawReward(player, "2,000 Thieving XP", ln++)
        drawReward(player, "2,000 Ranged XP", ln++)
        drawReward(player, "Entry to Dorgesh-Kaan", ln++)
        drawReward(player, "Bone weapon special attacks", ln++)
        rewardXP(player, Skills.THIEVING, 2000.0)
        rewardXP(player, Skills.RANGE, 2000.0)
        if (LightSource.getActiveLightSource(player) == null) {
            addItemOrDrop(player, TORCH)
            sendItemDialogue(player, TORCH, "Zanik gives you a torch so you can see.")
        }
        updateVarps(player)
    }

    override fun reset(player: Player) {
        for (v in intArrayOf(VB_DUKE, VB_PRIEST, VB_GOBLINS, VB_CITIZENS, VB_SUN, VB_IN_CELLAR, VB_SHOP, VB_EDGE_WARNED, VB_HAM_CIVILIANS,
                VB_DEACON, VB_JOHANHUS, VB_TRAPDOOR, VB_CORPSE, VB_COLLECTING_TEARS, VB_SIGMUND_PRESENT, VB_MILL_GUARDS) + VB_GUARD_DEAD) setVb(player, v, 0)
        for (v in VB_GUARD_WARNED) if (v != 0) setVb(player, v, 0)
    }

    override fun newInstance(`object`: Any?): Quest = this
}
