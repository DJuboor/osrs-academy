package content.quest.whileguthixsleeps

import content.data.Quests
import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location

/**
 * Who says what, when: every talk-to in the quest picks a transcript section by stage and plays it through
 * [WgsDialogue]; what a line does (an item handed over, a stage passed, a fight begun, a teleport) hangs on its text
 * here. NPCs other content already owns (Radimus, the slayer masters, the Warriors' Guild, Betty, the hunting expert,
 * the Khazard barman, Sir Tiffy, Hazelmere, Juna) call [answer] from one `// academy:` line in their own handler.
 */
object WgsTalk : WgsHooks {
    private const val CRUX = "The Crux Eqal"
    private const val MON = "Monitoring Movario"
    private const val FEL = "Forming a fellowship"
    private const val SPY = "$FEL/Capturing a spy"
    private const val SER = "$FEL/Making a replacement serum"
    private const val R1 = "$FEL/First Recruitment"
    private const val USE = "$FEL/Using the serum"
    private const val R2 = "$FEL/Second Recruitment"
    private const val SQ = "The Dark Squall"
    private const val CH = "Into the Chasm"
    private const val POST = "Post-quest dialogue"

    private val HEADS = mapOf(
        "Radimus Erkle" to W.RADIMUS, "Ivy Sophista" to W.IVY, "Ivy" to W.IVY, "Thaerisk" to W.THAERISK,
        "Thaerisk Cemphier" to W.THAERISK, "Khazard Launderer" to W.LAUNDERER, "Khazard launderer" to W.LAUNDERER,
        "Khazard Barman" to W.BARMAN, "Spectator" to 6512, "Hunting expert" to W.HUNTING_EXPERT, "Idria" to W.IDRIA,
        "Akrisae" to W.AKRISAE, "Silif" to W.SILIF_JAIL, "Shady stranger" to W.SPY_CELL_TALK, "Suspicious outsider" to W.OUTSIDER,
        "Betty" to W.BETTY, "Turael" to W.TURAEL, "Mazchna" to W.MAZCHNA, "Duradel" to W.DURADEL, "Cyrisus" to W.CYRISUS_CONTACT,
        "Ghommal" to W.GHOMMAL, "Harrallak Menarous" to W.HARRALLAK, "Harrallak" to W.HARRALLAK, "Sloane" to W.SLOANE,
        "Hazelmere" to W.HAZELMERE, "Druid" to 8444, "Elite Black Knight" to W.ELITE_KNIGHT_LADDER, "Dark Squall" to W.DARK_SQUALL,
        "Surok Magis" to W.SUROK_CAUGHT, "Surok" to W.SUROK_CAUGHT, "Lucien" to W.LUCIEN, "Movario" to W.MOVARIO,
        "Darve" to W.DARVE, "Cave goblin" to W.CAVE_GOBLIN, "Juna" to W.JUNA, "Sir Tiffy Cashien" to W.SIR_TIFFY,
        "Guardian of Armadyl" to W.GUARDIAN, "Aya" to 8296, "Achtryn" to 8287, "Kuradal" to 8288, "Balance Elemental" to 8281,
    )

    override fun speaker(name: String): Int = HEADS[name] ?: HEADS[name.substringBefore(" (")] ?: W.IDRIA

    fun play(player: Player, key: String, head: Int, from: String? = null, until: String? = null) {
        if (WgsTranscript.sections[key].isNullOrEmpty()) return
        openDialogue(player, WgsDialogue(key, this, from, until), NPC(head))
    }

    private fun stage(p: Player) = Q.stage(p)
    private fun once(p: Player, name: String): Boolean {
        if (Q.flag(p, name) != 0) return false
        Q.setFlag(p, name); return true
    }

    /** True when the quest had something to say to this NPC (owners call it first and stop when it answers). */
    @JvmStatic
    fun answer(player: Player, npc: NPC): Boolean {
        val s = stage(player)
        val id = if (npc.id in W.AT_THE_CHASM) npc.getShownNPC(player).id else npc.id
        val key: String = when (id) {
            W.RADIMUS -> when {
                s == 0 && WhileGuthixSleeps().hasRequirements(player) -> "RS:Something Fishy"
                s in 1 until Q.COMPLETE -> "RS:Something Fishy/Speaking to Radimus again after accepting the quest"
                else -> return false
            }
            W.HUNTING_EXPERT -> when {
                s !in Q.FIND_MOVARIO..Q.TRACK_MOVARIO -> return false
                inInventory(player, W.UNCONSCIOUS_BROAV) -> "$MON/Talking to the hunting expert with a broav"
                Q.flag(player, "expert") == 0 -> "$MON/Talking to the hunting expert"
                else -> "$MON/Talking to the hunting expert/Talking to the hunting expert again"
            }
            W.BARMAN -> if (s == Q.FIND_MOVARIO || s == Q.GET_BROAV) "$MON/Talking to the Khazard Barman" else return false
            W.BETTY -> when {
                s != Q.ENRICHED_SEED -> return false
                inInventory(player, W.ENRICHED_SEED) -> "$SER/Talking to Betty after taking the enriched seed"
                Q.flag(player, "seed-enriched") != 0 -> "$SER/Talking to Betty after creating the enriched seed"
                Q.flag(player, "seed-on-counter") == 0 -> "$SER/Talking to Betty"
                else -> "$SER/Talking to Betty/Talking to Betty again"
            }
            W.TURAEL -> recruit(player, "turael", "$R1/Talking to Turael", s, Q.RECRUIT_ONE) ?: return false
            W.MAZCHNA -> recruit(player, "mazchna", "$R1/Talking to Mazchna", s, Q.RECRUIT_ONE) ?: return false
            W.DURADEL -> recruit(player, "duradel", "$R1/Talking to Duradel", s, Q.RECRUIT_ONE) ?: return false
            W.GHOMMAL -> recruit(player, "ghommal", "$R2/Talking to Ghommal", s, Q.RECRUIT_TWO) ?: return false
            W.HARRALLAK -> recruit(player, "harrallak", "$R2/Talking to Harrallak Menarous", s, Q.RECRUIT_TWO, "Talking to Harrallak again") ?: return false
            W.SLOANE -> recruit(player, "sloane", "$R2/Talking to Sloane", s, Q.RECRUIT_TWO) ?: return false
            W.HAZELMERE -> if (s == Q.BRIEFING) "$R2/Talking to Hazelmere" else return false
            // what he says of it once, up to the menu: the menu itself is his own (his armour, jobs and respawns)
            W.SIR_TIFFY -> {
                if (s < Q.COMPLETE || !once(player, "tiffy")) return false
                val news = WgsDialogue("$POST/Talking to Sir Tiffy Cashien", this, until = "Select an option")
                news.after = { openDialogue(player, content.area.falador.SirTiffyCashienAfterRecruitmentDriveQuestDialogueFile(), npc) }
                openDialogue(player, news, npc)
                return true
            }
            W.JUNA -> when (s) {
                Q.FIND_ENTRANCE -> if (once(player, "juna")) "$CH/Talking to Juna" else "$CH/Talking to Juna again"
                else -> return false
            }
            else -> mine(player, id, s) ?: return false
        }
        play(player, key, id)
        return true
    }

    /** Whether the player gathers the first four recruits, Cyrisus among them: NPC Contact's window lists him then. */
    @JvmStatic
    fun recruitsCyrisus(player: Player) = Q.stage(player) == Q.RECRUIT_ONE

    /** NPC Contact: Cyrisus can only be recruited this way; the slayer masters answer it as in person. */
    @JvmStatic
    fun contact(player: Player, id: Int): Boolean {
        if (id == 432 && recruitsCyrisus(player)) {
            play(player, if (Q.flag(player, "recruit-cyrisus") == 0) "$R1/Talking to Cyrisus" else "$R1/Talking to Cyrisus/Talking to Cyrisus in Falador", W.CYRISUS_CONTACT)
            return true
        }
        if (id == W.TURAEL || id == W.MAZCHNA || id == W.DURADEL) return answer(player, NPC(id))
        return false
    }

    private fun recruit(p: Player, who: String, base: String, s: Int, at: Int, again: String? = null): String? {
        if (s != at) return null
        if (Q.flag(p, "recruit-$who") != 0) return "$base/${again ?: "Talking to ${base.substringAfterLast("Talking to ")} again"}"
        return base
    }

    /** The quest's own NPCs (registered in [WgsListeners]). */
    fun mine(p: Player, id: Int, s: Int): String? = when (id) {
        W.IVY -> when {
            s == Q.STARTED -> "RS:Crux Eqal/Ivy Sophista"
            s >= Q.COMPLETE -> "$POST/Talking to Ivy Sophista"
            s >= Q.MEET_THAERISK && s < Q.NOTES_TO_THAERISK -> "RS:Crux Eqal/Ivy Sophista/Speaking to Ivy again"
            s >= Q.NOTES_TO_THAERISK -> "$FEL/Talking to Ivy Sophista"
            else -> "$CRUX/Talking to Ivy Sophista/Talking to Ivy again"
        }
        W.THAERISK -> when (s) {
            0, Q.STARTED -> "RS:Crux Eqal/Speaking to Thaerisk before giving the passphrase to Ivy"
            Q.MEET_THAERISK -> "RS:Crux Eqal/Thaerisk Cemphier"
            Q.ASSASSINS -> { WgsFights.assassins(p); null }
            Q.FIND_MOVARIO -> if (once(p, "briefed")) "$CRUX/Talking to Thaerisk after killing the assassins"
                else "$CRUX/Talking to Thaerisk after killing the assassins/Talking to Thaerisk again"
            in Q.GET_BROAV until Q.GOT_NOTES -> "$CRUX/Talking to Thaerisk after killing the assassins/Talking to Thaerisk again"
            Q.GOT_NOTES -> if (inInventory(p, W.NOTES_1) && inInventory(p, W.NOTES_2)) "$FEL/Talking to Thaerisk with Movario's notes"
                else "$FEL/Talking to Thaerisk without Movario's notes"
            Q.NOTES_TO_THAERISK -> "$FEL/Talking to Thaerisk with Movario's notes/Talking to Thaerisk again"
            else -> if (s >= Q.COMPLETE) "$POST/Talking to Thaerisk" else null
        }
        W.THAERISK_CASTLE -> castle(p, s, "Thaerisk")
        W.IDRIA, W.IDRIA_CASTLE -> if (s == Q.MERCENARIES || s == Q.MEET_IDRIA) "$FEL/Talking to Idria" else castle(p, s, "Idria")
        W.AKRISAE -> castle(p, s, "Akrisae")
        W.LAUNDERER -> when {
            s < Q.FIND_MOVARIO -> null
            inInventory(p, W.DIRTY_LAUNDRY) || Q.flag(p, "laundry") != 0 -> "$MON/Talking to the Khazard Launderer/Talking to the Khazard Launderer again"
            else -> "$MON/Talking to the Khazard Launderer"
        }
        in W.SPECTATORS -> if (s == Q.FIND_MOVARIO || s == Q.GET_BROAV) "$MON/Talking to a spectator" else null
        W.SPY_DRAYNOR -> if (s == Q.PLANT_TELEORB) "$SPY/Talking to a shady stranger" else null
        W.OUTSIDER -> if (s == Q.PLANT_TELEORB) "$SPY/Talking to a suspicious outsider" else null
        W.SPY_CELL, W.SPY_CELL_TALK -> when {
            s == Q.SERUM_BROKE || s == Q.ENRICHED_SEED -> "$SPY/Talking to the shady stranger after the truth serum breaks"
            s == Q.SKETCH && inInventory(p, W.SKETCH) -> "$USE/Talking to the shady stranger while inside the cell with the serum/Talking to the shady stranger again after sketching the suspect"
            s == Q.SKETCH && inInventory(p, W.CHARCOAL) && inInventory(p, W.PAPYRUS) -> "$USE/Talking to the shady stranger while inside the cell with the serum/Talking to the shady stranger again with the materials to make a sketch"
            s == Q.SKETCH -> "$USE/Talking to the shady stranger while inside the cell with the serum/Talking to the shady stranger again without the materials to make a sketch"
            else -> null
        }
        in W.SILIF -> silif(p, s)
        W.ELITE_KNIGHT_LADDER -> if (s == Q.CATACOMBS) "$SQ/Talking to the Elite Black Knight by the ladder" else null
        W.MOVARIO -> when {
            !WgsChasm.atTheChasm(p) -> null
            wearingSquall(p) -> if (Q.flag(p, "movario") == 0) "$CH/Talking to Movario in disguise" else "$CH/Talking to Movario in disguise/Talking to him again in disguise"
            Q.flag(p, "movario") == 0 -> "$CH/Talking to Movario in disguise/Talking to him undisguised"
            else -> "$CH/Talking to Movario in disguise/Talking to him again undisguised"
        }
        W.DARVE -> if (WgsChasm.atTheChasm(p)) "$CH/Talking to Darve" else null
        W.CAVE_GOBLIN -> if (WgsChasm.atTheChasm(p)) "$CH/Talking to a cave goblin" else null
        W.MOVARIO_STONE -> if (s == Q.STONE_OF_JAS) "RS:The mysterious stone/After defeating the Balance Elemental and searching the mysterious stone/Talking to Movario, if the above conversation was interrupted" else null
        W.DARVE_STONE -> if (s == Q.STONE_OF_JAS) "RS:The mysterious stone/After defeating the Balance Elemental and searching the mysterious stone/Talking to Darve, if the above conversation was interrupted" else null
        W.SUROK_CAUGHT -> if (s >= Q.COMPLETE) "$POST/Talking to Surok" else null
        else -> null
    }

    /** The group in the White Knights' Castle: Thaerisk, Idria and Akrisae, from Idria's arrival to the end. */
    private fun castle(p: Player, s: Int, who: String): String? = when (s) {
        Q.AKRISAE -> "$SPY/Talking to Thaerisk, Idria, or Akrisae"
        Q.PLANT_TELEORB -> "$SPY/Talking to $who after receiving the teleorb"
        Q.SERUM_BROKE -> if (Q.flag(p, "cutscene-serum") == 0) "$SPY/Talking to the group after planting a teleorb"
            else "$SPY/Talking to $who after the truth serum breaks"
        Q.ENRICHED_SEED -> if (who == "Thaerisk" && inInventory(p, W.ENRICHED_SEED)) "$SER/Talking to Thaerisk with the enriched seed" else "$SPY/Talking to $who after the truth serum breaks"
        Q.PLANT_SEED -> if (who == "Thaerisk") (if (inInventory(p, W.ENRICHED_SEED)) "$SER/Talking to Thaerisk with the enriched seed" else "$SER/Talking to Thaerisk after planting the enriched seed") else null
        Q.RECRUIT_ONE -> when (who) {
            "Idria" -> if (recruitedOne(p)) "$USE/Talking to Idria after recruiting the first set of heroes" else "$R1/Talking to Idria after planting the seed"
            "Thaerisk" -> if (recruitedOne(p)) "$USE/Talking to Thaerisk after speaking to Idria" else "$SER/Talking to Thaerisk after planting the enriched seed"
            else -> if (recruitedOne(p)) "$USE/Talking to Akrisae after speaking to Idria" else null
        }
        Q.HARVEST -> when (who) {
            "Thaerisk" -> if (inInventory(p, W.ENRICHED_SNAPDRAGON)) "$USE/Talking to Thaerisk with the herb" else "$USE/Talking to Thaerisk after speaking to Idria"
            "Idria" -> "$USE/Talking to Idria after speaking to Thaerisk"
            else -> "$USE/Talking to Akrisae after speaking to Idria"
        }
        Q.MAKE_SERUM -> when {
            inInventory(p, W.SUPER_SERUM) -> "$USE/Talking to $who with the serum"
            else -> "$USE/Talking to $who after receiving the truth serum"
        }
        Q.SKETCH -> "$USE/Talking to $who before making the sketch"
        Q.SKETCH_TO_IDRIA -> if (who == "Idria" && inInventory(p, W.SKETCH)) "$R2/Talking to the group after talking to the spy"
            else "$USE/Talking to $who before making the sketch"
        Q.RECRUIT_TWO -> when {
            recruitedTwo(p) && who == "Idria" -> "$R2/Talking to Idria after recruiting the second set of heroes"
            recruitedTwo(p) && who == "Thaerisk" -> "$R2/Talking to Thaerisk after recruiting the second set of heroes"
            recruitedTwo(p) -> "$R2/Talking to the Akrisae after all the heroes are assembled"
            who == "Akrisae" -> "$R2/Talking to Akrisae after getting the second recruitment task but before finishing recruitment"
            else -> "$R2/Talking to $who after getting the second recruitment task"
        }
        Q.BRIEFING, Q.CHARGE_TILE, Q.CATACOMBS -> if (s == Q.BRIEFING && who == "Akrisae") "$R2/Talking to the Akrisae after all the heroes are assembled"
            else "$R2/Talking to the Akrisae after all the heroes are assembled/Talking to $who again"
        Q.SUROK_CAUGHT -> "$SQ/After to the group after planting the teleorb on Surok"
        Q.SQUALL_DISGUISE -> "$SQ/Talking to $who again"
        Q.AFTER_TEMPLE -> "$CH/Talking to the group"
        Q.FIND_ENTRANCE -> "$CH/Talking to $who"
        Q.INTO_CHASM, Q.CHASM_PUZZLE, Q.TEMPLE, Q.BALANCE -> "$CH/Talking to $who after entering the chasm"
        Q.STONE_OF_JAS -> if (who == "Idria") "RS:The mysterious stone/After defeating the Balance Elemental and searching the mysterious stone/Talking to Idria at this point, after touching the Stone of Jas but interrupting the above conversation" else "$CH/Talking to $who after entering the chasm"
        Q.DEMONS -> when {
            who != "Idria" -> "$CH/Talking to $who before killing the tormented demons"
            Q.flag(p, "demons-beaten") != 0 -> "RS:Finishing up/Speaking to Idria after defeating the tormented demons"
            else -> "RS:The mysterious stone/After defeating the Balance Elemental and searching the mysterious stone/Talking to Idria at this point, after touching the Stone of Jas but interrupting the above conversation"
        }
        Q.RETURN_IDRIA -> if (who == "Idria") "RS:Finishing up/Speaking to Idria back at the White Knights' Castle" else "$CH/Talking to $who before killing the tormented demons"
        else -> if (s >= Q.COMPLETE) when (who) {
            "Idria" -> if (getAttribute(p, Q.XP_CLAIMS, 0) < 4) "RS:Post-quest/Idria/Having not received all the 100,000 XP rewards yet" else "RS:Post-quest/Idria"
            "Akrisae" -> "RS:Post-quest/Akrisae"
            else -> "RS:Post-quest/Thaerisk"
        } else null
    }

    private fun silif(p: Player, s: Int): String? = when (s) {
        Q.AKRISAE, Q.PLANT_TELEORB -> "$FEL/Talking to Silif"
        Q.CATACOMBS -> when {
            Q.flag(p, "silif-cell") == 0 -> if (once(p, "silif-talk")) "$SQ/Talking to Silif" else "$SQ/Talking to Silif/Talking to Silif again"
            Q.flag(p, "silif-map") != 0 -> "$SQ/Talking to Silif by the map board"
            WgsSilif.of(p) != null -> when {
                p.location.z != W.SQUALL_MAPS.z || p.location.y < 10080 -> "$SQ/Talking to Silif while following the player"
                p.location.withinDistance(W.SQUALL_MAPS, 5) -> "$SQ/Leaving Silif by the map board"
                else -> "$SQ/Talking to Silif at the inner base"
            }
            Q.flag(p, "silif-armoured") != 0 -> "$SQ/Talking to Silif after he returns to his cell"
            Q.flag(p, "silif-fed") != 0 && Q.flag(p, "silif-restored") != 0 -> "$SQ/Talking to Silif after he has been restored and fed"
            else -> "$SQ/Talking to Silif after unlocking his cell"
        }
        Q.SUROK_CAUGHT, Q.SQUALL_DISGUISE -> "$SQ/Talking to Silif after rescuing him"
        else -> if (s >= Q.COMPLETE) "$POST/Talking to Silif" else null
    }

    fun recruitedOne(p: Player) = listOf("turael", "mazchna", "duradel", "cyrisus").all { Q.flag(p, "recruit-$it") != 0 }
    fun recruitedTwo(p: Player) = listOf("ghommal", "harrallak", "sloane").all { Q.flag(p, "recruit-$it") != 0 }
    fun wearingSquall(p: Player) = inEquipment(p, W.SQUALL_TOP) && inEquipment(p, W.SQUALL_BOTTOM)
    private fun hasElite(p: Player) = W.ELITE.all { inInventory(p, it) }
    fun wearingElite(p: Player) = inEquipment(p, W.ELITE_HELM) && inEquipment(p, W.ELITE_BODY) && inEquipment(p, W.ELITE_LEGS)

    /** Silif, fed and restored, is handed the second suit; before that he is too weak to think of it. */
    fun armour(p: Player) {
        val key = silif(p, stage(p)) ?: return
        if (key != "$SQ/Talking to Silif after he has been restored and fed") return play(p, key, W.SILIF_JAIL)
        play(p, "$SQ/Talking to Silif after unlocking his cell", W.SILIF_JAIL, from = "If the player has an extra set of elite black armour")
    }

    private fun food(p: Player) = p.inventory.toArray().firstOrNull { it != null && content.data.consumables.Consumables.getConsumableById(it.id)?.consumable is core.game.consumable.Food }
    private fun restore(p: Player) = W.RESTORES.any { inInventory(p, it) }

    // ---- hooks

    override fun visible(player: Player, key: String, label: String, cond: String): Boolean = when {
        label == "Ask about the chest." || label == "Ask about herself." -> false
        label.startsWith("Not Right Now") -> false
        else -> true
    }

    override fun cond(player: Player, key: String, text: String): Boolean {
        val t = text.lowercase()
        val s = stage(player)
        return when {
            t.contains("does not meet the requirements") -> !WhileGuthixSleeps().hasRequirements(player)
            t.contains("meets the requirements") -> WhileGuthixSleeps().hasRequirements(player)
            t.contains("not received the armadyl communiqu") -> !inInventory(player, 14085) && !inBank(player, 14085)
            t.contains("read the armadyl communiqu") -> inInventory(player, 14085) || inBank(player, 14085)
            t.contains("sided with lucien") -> Q.sidedWithLucien(player)
            t.contains("sided with the guardians") -> !Q.sidedWithLucien(player)
            t.contains("does not have 500 coins") -> !inInventory(player, W.COINS, 500)
            t.contains("has 500 coins") -> inInventory(player, W.COINS, 500)
            t.contains("does not have 20 coins") -> !inInventory(player, W.COINS, 20)
            t.contains("inventory is full") || t.contains("no free inventory space") || t.contains("without space in backpack") -> freeSlots(player) == 0
            t.contains("sufficient inventory space") -> freeSlots(player) > 0
            t.contains("not planted the teleorb on the spy") -> s <= Q.PLANT_TELEORB
            t.contains("planted the teleorb on the spy") -> s > Q.PLANT_TELEORB
            t.contains("not used the one free teleport") -> Q.flag(player, "draynor-teleport") == 0
            t.contains("already used the one free teleport") -> Q.flag(player, "draynor-teleport") != 0
            t.contains("not received a snapdragon seed") -> Q.flag(player, "seed-given") == 0
            t.contains("already received a snapdragon seed") -> Q.flag(player, "seed-given") != 0
            t.contains("does not have a snapdragon seed") -> !inInventory(player, W.SNAPDRAGON_SEED)
            t.contains("has a snapdragon seed") -> inInventory(player, W.SNAPDRAGON_SEED)
            t.contains("does not have a lens") -> !inInventory(player, W.LENS) && !inInventory(player, W.ROSE_LENS)
            t.contains("has a lens") -> inInventory(player, W.LENS)
            t.contains("has a rose tinted lens") -> inInventory(player, W.ROSE_LENS)
            t.contains("does not have charcoal and papyrus") -> !(inInventory(player, W.CHARCOAL) && inInventory(player, W.PAPYRUS))
            t.contains("has charcoal and papyrus") -> inInventory(player, W.CHARCOAL) && inInventory(player, W.PAPYRUS)
            t.contains("does not have the sketch") -> !inInventory(player, W.SKETCH)
            t.contains("has the sketch") -> inInventory(player, W.SKETCH)
            t.contains("first time talking to silif") && t.contains("not the first") -> Q.flag(player, "silif-first") != 0
            t.contains("first time talking to silif") -> Q.flag(player, "silif-first") == 0 // told when the talk ends
            t.contains("has food and a restoration potion") -> food(player) != null && restore(player)
            t.contains("has food but no restoration") -> food(player) != null && !restore(player)
            t.contains("restoration potion but no food") -> food(player) == null && restore(player)
            t.contains("not wearing a disguise") -> !wearingElite(player)
            t.contains("wearing a disguise") -> wearingElite(player)
            t.contains("extra set of elite black armour") || t.contains("has the elite black armour") ->
                hasElite(player)
            t.contains("does not have the elite black armour") -> !hasElite(player)
            t.contains("restoration potion to silif before feeding") || t.contains("feeds the food to silif before") -> Q.flag(player, "silif-fed") + Q.flag(player, "silif-restored") == 1
            t.contains("restoration potion to silif after feeding") || t.contains("feeds the food to silif after") -> Q.flag(player, "silif-fed") + Q.flag(player, "silif-restored") == 2
            t.contains("not wearing the dark squall") -> !wearingSquall(player)
            t.contains("wearing the dark squall") -> wearingSquall(player)
            t.contains("wearing the elite black armour") -> wearingElite(player)
            t.contains("not yet planted the teleorb on surok") -> Q.flag(player, "surok-orb") == 0
            t.contains("already planted the teleorb on surok") -> Q.flag(player, "surok-orb") != 0
            t.contains("strange teleorb in their inventory") -> inInventory(player, W.STRANGE_TELEORB)
            t.contains("not searched the table with the strange teleorb") -> Q.flag(player, "strange-orb") == 0
            t.contains("not completed dragon slayer ii") -> true
            t.contains("completed dragon slayer ii") -> false
            t.contains("not yet talked to movario") && t.contains("not wearing") -> !wearingSquall(player) || Q.flag(player, "movario") == 0
            t.contains("not yet talked to movario") -> Q.flag(player, "movario") == 0
            t.contains("has found the stone of jas") -> s >= Q.BALANCE
            t.contains("reached the ancient guthix temple") -> s >= Q.TEMPLE && s < Q.BALANCE
            t.contains("has entered the chasm") -> s < Q.TEMPLE
            t.contains("ruined dragon armour lump") -> getAttribute(player, Q.REWARD_PIECE, 0) == W.LUMP
            t.contains("ruined dragon armour shard") -> getAttribute(player, Q.REWARD_PIECE, 0) == W.SHARD
            t.contains("ruined dragon armour slice") -> getAttribute(player, Q.REWARD_PIECE, 0) == W.SLICE
            t.contains("cutscene has already been watched") -> Q.flag(player, "dragonkin") != 0
            t.contains("cutscene hasn't been watched") -> Q.flag(player, "dragonkin") == 0
            else -> WgsChasm.cond(player, t)
        }
    }

    /** The heroes gathered and Hazelmere's coming: one talk, after which the player is off to the fortress, by Akrisae's teleport or on foot. */
    private const val ASSEMBLED = "$R2/Talking to the Akrisae after all the heroes are assembled"

    override fun chosen(player: Player, key: String, label: String): (() -> Unit)? = when {
        key == "RS:Something Fishy" && label == "Accept Quest" -> {
            { player.questRepository.getQuest(Quests.WHILE_GUTHIX_SLEEPS).start(player); play(player, key, W.RADIMUS, from = "Accept Quest") }
        }
        key == "RS:Something Fishy" && label.startsWith("Yes, I'm interested") -> {
            { openDialogue(player, WgsDialogue(key, this, from = "Accept Quest"), NPC(W.RADIMUS)); player.questRepository.getQuest(Quests.WHILE_GUTHIX_SLEEPS).start(player) }
        }
        key == ASSEMBLED && label == "Yes." -> {
            { Q.setStage(player, Q.CHARGE_TILE); teleport(player, Location.create(3016, 3513, 0), core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL) }
        }
        else -> null
    }

    override fun event(dialogue: WgsDialogue, text: String) {
        val p = dialogue.who
        val s = stage(p)
        when {
            // Taverley
            text.startsWith("Good, I'm glad you've arrived") -> Q.setStage(p, Q.MEET_THAERISK)
            text.startsWith("Assassins! Attack") || text.contains("Two assassins appear") -> { Q.setStage(p, Q.ASSASSINS); dialogue.after = { WgsFights.assassins(p) } }
            // Khazard
            text.startsWith("You give 500 coins") -> removeItem(p, Item(W.COINS, 500))
            text.startsWith("The launderer gives you a dirty shirt") -> { addItemOrDrop(p, W.DIRTY_LAUNDRY); Q.setFlag(p, "laundry"); Q.setStage(p, Q.GET_BROAV) }
            text.startsWith("The hunter expert hands you some fungus") -> { addItemOrDrop(p, W.MORT_MYRE_FUNGUS); Q.setFlag(p, "expert") }
            text.startsWith("Some time passes") -> if (removeItem(p, W.UNCONSCIOUS_BROAV)) { addItemOrDrop(p, W.BROAV); Q.setStage(p, Q.TRACK_MOVARIO) }
            // Taverley with the notes
            text.startsWith("You show the research notes to Thaerisk") -> Q.setStage(p, Q.NOTES_TO_THAERISK)
            text.startsWith("I will be departing shortly") -> Q.setStage(p, Q.NOTES_TO_THAERISK)
            text.contains("mercenary axemen and a mercenary mage attack") -> dialogue.after = { WgsFights.mercenaries(p) }
            text == "Idria departs." -> { Q.setStage(p, Q.AKRISAE) }
            // the castle
            text.startsWith("Akrisae gives you the teleorb") -> { addItemOrDrop(p, W.TELEORB); Q.setStage(p, Q.PLANT_TELEORB) }
            text == "The player is teleported." && key(dialogue).contains("Capturing a spy") -> {
                Q.setFlag(p, "draynor-teleport"); dialogue.after = { teleport(p, W.DRAYNOR, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL) }
            }
            text.startsWith("You plant the teleorb on the stranger") -> { removeItem(p, W.TELEORB); Q.setStage(p, Q.SERUM_BROKE) }
            text.startsWith("The cutscene ends") && key(dialogue).contains("after planting a teleorb") -> { Q.setFlag(p, "cutscene-serum"); Q.setStage(p, Q.ENRICHED_SEED) }
            text.startsWith("Thaerisk gives you a snapdragon seed") -> { addItemOrDrop(p, W.SNAPDRAGON_SEED); Q.setFlag(p, "seed-given") }
            text == "The player is teleported." && key(dialogue).contains("truth serum breaks") -> dialogue.after = { teleport(p, W.BETTY_DOORWAY, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL) }
            text.startsWith("You give Betty the snapdragon seed") -> { removeItem(p, W.SNAPDRAGON_SEED); Q.setFlag(p, "seed-on-counter"); WgsCastle.show(p) }
            text.startsWith("Thaerisk") && text.contains("gives you") && s == Q.MAKE_SERUM -> {}
            // recruitment
            text.contains("I'll meet you in Falador") || text.contains("meet you at the White Knights' Castle") || text.contains("see you in Falador") -> recruitFrom(p, dialogue)
            // the Dark Squall
            text.startsWith("Silif gives you a teleorb") -> { Q.setFlag(p, "silif-map"); addItemOrDrop(p, W.TELEORB) }
            text.startsWith("Very well. I'm right behind you") -> WgsSilif.lead(p)
            text.startsWith("You sneak the teleorb into Surok") -> { removeItem(p, W.TELEORB); Q.setFlag(p, "surok-orb") }
            text.startsWith("Silif quickly changes into the armour") -> {
                if (removeItem(p, W.ELITE_HELM) && removeItem(p, W.ELITE_BODY) && removeItem(p, W.ELITE_LEGS)) Q.setFlag(p, "silif-armoured")
            }
            text.startsWith("You carefully feed the food to Silif") -> { food(p)?.let { removeItem(p, Item(it.id, 1)) }; Q.setFlag(p, "silif-fed") }
            text.startsWith("You carefully administer the potion to Silif") -> { W.RESTORES.firstOrNull { inInventory(p, it) }?.let { removeItem(p, it) }; Q.setFlag(p, "silif-restored") }
            text.startsWith("Silif gives you some Dark Squall robes") || text.startsWith("You search the wardrobe and find some Dark Squall robes") -> {
                for (id in intArrayOf(W.SQUALL_HAT, W.SQUALL_TOP, W.SQUALL_BOTTOM)) if (!inInventory(p, id) && !inEquipment(p, id)) addItemOrDrop(p, id)
            }
            key(dialogue).endsWith("Lucien's wrath") && text.startsWith("The cutscene ends") -> Q.setStage(p, Q.AFTER_TEMPLE)
            // the chasm onward
            text == "Congratulations! Quest complete!" -> dialogue.after = { WgsFinish.complete(p) }
            text.startsWith("Idria hands over a lump of twisted metal") -> {}
            text.startsWith("The player is teleported back to the White Knights' Castle") -> { Q.setStage(p, Q.RETURN_IDRIA); dialogue.after = { teleport(p, W.CASTLE_GROUP) } }
            else -> WgsChasm.event(dialogue, text)
        }
    }

    private fun key(d: WgsDialogue) = d.key

    private fun recruitFrom(p: Player, d: WgsDialogue) {
        val k = d.key
        for (who in listOf("Turael", "Mazchna", "Duradel", "Cyrisus", "Ghommal", "Harrallak", "Sloane")) {
            if (k.contains("Talking to $who")) { Q.setFlag(p, "recruit-${who.lowercase()}"); break }
        }
    }

    override fun ended(player: Player, key: String) {
        val s = stage(player)
        when {
            key.endsWith("Talking to Turael") || key.endsWith("Talking to Mazchna") || key.endsWith("Talking to Duradel") || key.endsWith("Talking to Cyrisus") ->
                if (s == Q.RECRUIT_ONE) Q.setFlag(player, "recruit-" + key.substringAfterLast("Talking to ").lowercase())
            key.endsWith("Talking to Ghommal") || key.endsWith("Talking to Sloane") || key.endsWith("Talking to Harrallak Menarous") ->
                if (s == Q.RECRUIT_TWO) Q.setFlag(player, "recruit-" + key.substringAfterLast("Talking to ").substringBefore(" ").lowercase())
            key == "$CRUX/Talking to Thaerisk after killing the assassins" -> Q.setStage(player, Q.FIND_MOVARIO)
            key == "$FEL/Talking to Thaerisk with Movario's notes" && s == Q.NOTES_TO_THAERISK -> {
                teleport(player, W.MCGRUBORS); Q.setStage(player, Q.MERCENARIES); WgsFights.mercenaries(player)
            }
            key == "$SQ/Climbing up the ladder in the inner base" -> WgsFights.surok(player)
            key == "$FEL/Talking to Idria" && s == Q.MEET_IDRIA -> Q.setStage(player, Q.AKRISAE)
            key == "$SER/Talking to Thaerisk with the enriched seed" -> Q.setStage(player, Q.PLANT_SEED)
            key == "$R1/Talking to Idria after planting the seed" -> {}
            key == "$USE/Talking to Idria after recruiting the first set of heroes" && s == Q.RECRUIT_ONE -> Q.setStage(player, Q.HARVEST)
            key == "$USE/Talking to Thaerisk with the herb" -> { // the herb stays with the player, who adds it to the serum
                addItemOrDrop(player, W.TRUTH_SERUM); Q.setStage(player, Q.MAKE_SERUM)
            }
            key == "$USE/Talking to Thaerisk after receiving the truth serum" -> if (!inInventory(player, W.TRUTH_SERUM)) {
                addItemOrDrop(player, W.TRUTH_SERUM); sendItemDialogue(player, W.TRUTH_SERUM, "Thaerisk gives you some truth serum.")
            }
            key.endsWith("again after sketching the suspect") -> {}
            key == "$R2/Talking to the group after talking to the spy" -> { removeItem(player, W.SKETCH); Q.setStage(player, Q.RECRUIT_TWO) }
            key == "$R2/Talking to Hazelmere" -> Q.setStage(player, Q.CHARGE_TILE)
            key == ASSEMBLED && (s == Q.RECRUIT_TWO || s == Q.BRIEFING) -> Q.setStage(player, Q.CHARGE_TILE)
            key == "$SQ/Talking to Silif after unlocking his cell" -> Q.setFlag(player, "silif-first")
            key == "$SQ/Talking to Silif after he has been restored and fed" -> if (hasElite(player)) armour(player)
            key == "$SQ/Talking to Silif after he returns to his cell" -> WgsSilif.lead(player)
            key == "$SQ/Talking to Silif by the map board" -> if (!inInventory(player, W.TELEORB)) {
                addItemOrDrop(player, W.TELEORB); sendItemDialogue(player, W.TELEORB, "Silif gives you another teleorb.")
            }
            key == "$SQ/After to the group after planting the teleorb on Surok" -> Q.setStage(player, Q.SQUALL_DISGUISE)
            key == "$CH/Talking to the group" -> Q.setStage(player, Q.FIND_ENTRANCE)
            key.startsWith("$CH/Talking to Movario in disguise") && wearingSquall(player) -> Q.setFlag(player, "movario")
            key == "RS:Finishing up/Speaking to Idria after defeating the tormented demons" -> { Q.setStage(player, Q.RETURN_IDRIA); teleport(player, W.CASTLE_GROUP) }
            key == "RS:Finishing up/Speaking to Idria back at the White Knights' Castle" && s == Q.RETURN_IDRIA -> WgsFinish.complete(player)
            key.startsWith("RS:Post-quest/Idria") && s >= Q.COMPLETE -> WgsFinish.offerXp(player)
            else -> WgsChasm.ended(player, key)
        }
    }
}
