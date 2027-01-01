package content.quest.thefeud

import content.data.Quests
import content.quest.thefeud.TheFeud.Companion as F
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.appearance.Gender
import core.game.node.entity.skill.Skills
import core.game.node.entity.player.link.quest.QuestRepository
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * What The Feud's transcript lines do. [FeudChat] is the transcript itself, generated; it calls back here at each
 * condition ("If the player has a full inventory:"), each action box ("Ali the Operator hands you a set of keys."),
 * each varbit change the transcript's editors recorded, and each option picked. Keys are the generated ones
 * (section, kind, transcript line): regenerate with the same transcript and they stay the same.
 *
 * [talk] chooses which section a person says, by stage, the way the transcript's headings place them.
 */
object FeudHooks {

    const val ALI_MORRISANE = 1862
    const val DRUNKEN_ALI = 1863
    const val BARMAN = 1864
    const val CAMEL_MAN = 1867
    const val URCHIN = 1868
    const val URCHIN_2 = 6357
    const val MAYOR = 1870
    const val HAG = 1871
    const val BANDIT_LEADER = 1878
    const val BANDIT = 1880
    const val COWARDLY_BANDIT = 1886
    const val CHAMPION = 1885
    const val MENAPHITE_LEADER = 1901
    const val OPERATOR = 1902
    const val THUG = 1904
    const val TOUGH_GUY = 1906
    const val RUG_MERCHANT = 2294
    val VILLAGERS = intArrayOf(1888, 1889, 1890, 1892, 1893, 1894, 1896, 1897, 1898)
    val THUGS = intArrayOf(1904, 1905)
    val BANDITS = intArrayOf(1880, 1881, 6388)

    const val ATTR_FIGHTER = "feud:fighter"
    const val ATTR_MARK = "feud:mark"           // the villager the urchin is distracting
    const val ATTR_DISTRACTED = "feud:distracted" // on that villager: the tick the distraction ends
    const val ATTR_CHARMED = "feud:charmed"
    const val ATTR_FAILED_AGAIN = "feud:urchin-failed"

    private val HEADS = mapOf(
        "Ali Morrisane" to ALI_MORRISANE, "Ali the Barman" to BARMAN, "Ali the Camel Man" to CAMEL_MAN,
        "Ali the Hag" to HAG, "Ali the Mayor" to MAYOR, "Hakeem the Mayor" to MAYOR, "Ali the Operator" to OPERATOR,
        "Bandit Leader" to BANDIT_LEADER, "Bandit" to BANDIT, "Cowardly Bandit" to COWARDLY_BANDIT,
        "Drunken Ali" to DRUNKEN_ALI, "Menaphite Leader" to MENAPHITE_LEADER, "Menaphite Thug" to THUG,
        "Rug Merchant" to RUG_MERCHANT, "Street urchin" to URCHIN, "Villager" to 1888, "Bandit champion" to CHAMPION,
        "Tough Guy" to TOUGH_GUY,
    )

    fun stage(p: Player) = F.stage(p)
    private fun vb(p: Player, id: Int) = getVarbit(p, id)
    private fun setVb(p: Player, id: Int, v: Int) = setVarbit(p, id, v, true)
    private fun shown(p: Player?, n: NPC?): NPC? = if (p == null || n == null) n else n.getShownNPC(p)
    private fun same(name: String?, who: String) = name != null && name.equals(who, true)

    /** The chat head for [who]: the person being talked to when it is them (a villager's own face), else theirs. */
    fun head(d: DialogueLabeller, who: String): Int {
        val n = shown(d.player, d.npc)
        if (n != null && (same(n.name, who) || (who == "Villager" && getAttribute(d.player!!, "feud:luring", false))))
            return n.id
        return HEADS[who] ?: n?.id ?: OPERATOR
    }

    fun sir(p: Player?) = if (p?.appearance?.gender == Gender.FEMALE) "ma'am" else "sir"

    fun overhead(p: Player, n: NPC, who: String, text: String) {
        if (who == "Player") { sendChat(p, text); return }
        val speaker: NPC? = when {
            who == "Tough Guy" || who == "Bandit champion" -> getAttribute<NPC?>(p, ATTR_FIGHTER, null)
            who == "Villager" && getAttribute<NPC?>(p, ATTR_MARK, null) != null -> getAttribute<NPC?>(p, ATTR_MARK, null)
            n.isActive && same(shown(p, n)?.name, who) -> n
            else -> nearest(p, who)
        }
        speaker?.let { sendChat(it, text) }
    }

    fun nearest(p: Player, name: String, distance: Int = 15): NPC? =
        findLocalNPCs(p.location, distance).filter { same(it.getShownNPC(p).name, name) }.minByOrNull { it.location.getDistance(p.location) }

    fun villagerNear(p: Player): NPC? =
        findLocalNPCs(p.location, 8).filter { it.getShownNPC(p).id in VILLAGERS }.minByOrNull { it.location.getDistance(p.location) }

    /** Options the transcript marks as conditional. */
    fun show(p: Player, n: NPC, key: String): Boolean = when (key) {
        "s0.o32" -> (getStatLevel(p, Skills.THIEVING) >= 30).also { if (!it) sendMessage(p, "You need a Thieving level of 30 to start The Feud.") }
        "s116.o1675", "s31.o637" -> stage(p) in F.STARTED until F.COMPLETE
        else -> true
    }

    fun picked(p: Player, n: NPC, key: String) {
        when (key) {
            "s0.o32" -> startQuest(p, Quests.THE_FEUD)
            "s43.o767", "s128.o1806" -> removeItem(p, Item(Items.COINS_995, 10))
        }
    }

    private fun receipts(p: Player) = amountInInventory(p, F.RECEIPT)

    fun cond(p: Player, n: NPC, key: String): Boolean = when (key) {
        "s0.c29" -> p.properties.currentCombatLevel < 40
        "s21.c452", "s21.c469" -> freeSlots(p) < 2
        "s21.c455" -> !inInventory(p, Items.COINS_995, 500)
        "s21.c472" -> !inInventory(p, Items.COINS_995, 1000)
        "s23.c494" -> receipts(p) + given(p) >= 2
        "s23.c497" -> freeSlots(p) < 2 - receipts(p) - given(p)
        "s24.c533", "s25.c549" -> receipts(p) == 0
        "s40.c725" -> villagerNear(p) == null
        "s45.c795", "s129.c1832" -> villagerNear(p) == null
        "s44.c781", "s128.c1826" -> !inInventory(p, Items.COINS_995, 20)
        "s44.c783", "s128.c1822" -> inInventory(p, Items.COINS_995, 20)
        "s47.c830", "s50.c876" -> freeSlots(p) == 0
        "s47.c834" -> F.BLACKJACKS.any { inInventory(p, it) || inEquipment(p, it) }
        "s52.c894", "s55.c937" -> !inInventory(p, F.KEYS) && !inBank(p, F.KEYS)
        "s53.c915" -> stage(p) != F.HEIST
        "s53.c918" -> !wearingGloves(p)
        "s53.c922" -> !inEquipment(p, F.DISGUISE)
        "s58.c965", "s59.c973", "s60.c989" -> freeSlots(p) == 0
        "s60.c983" -> getAttribute(p, FeudListeners.ATTR_SAFE_RESULT, "") == "fail"
        "s60.c986" -> getAttribute(p, FeudListeners.ATTR_SAFE_RESULT, "") == "reset"
        "s60.c988" -> getAttribute(p, FeudListeners.ATTR_SAFE_RESULT, "") == "open"
        "s63.c1010" -> !inInventory(p, F.JEWELS_ITEM)
        "s73.c1141" -> !getAttribute(p, ATTR_CHARMED, false)
        "s73.c1144" -> getAttribute(p, ATTR_CHARMED, false)
        "s78.c1204" -> inInventory(p, F.POISON_ITEM)
        "s86.c1274" -> false // Beneath Cursed Sands is an OSRS quest of 2023: never completed here
        "s128.c1792" -> vb(p, F.VB_URCHIN) == 0
        "s128.c1818" -> vb(p, F.VB_URCHIN) == 2
        // "Otherwise:" and every other first-of-two condition
        else -> true
    }

    /** Receipts already handed to the gangs. */
    private fun given(p: Player) = Integer.bitCount(vb(p, F.VB_COMP_GANGS))

    /** Leather gloves and their kin: anything worn on the hands that is a glove (vambraces leave prints). */
    fun wearingGloves(p: Player): Boolean {
        val hands = p.equipment.get(EquipmentSlot.HANDS.ordinal) ?: return false
        return hands.name.contains("glove", true)
    }

    fun act(p: Player, n: NPC, key: String) {
        when (key) {
            "s0.a23", "s0.a42", "s0.a51", "s0.a53", "s2.a65" -> runTask(p, 1) { findNPC(ALI_MORRISANE)?.openShop(p) }
            "s7.a257", "s111.a1540" -> runTask(p, 1) { n.openShop(p) }
            "s21.b463" -> { removeItem(p, Item(Items.COINS_995, 500)); addItemOrDrop(p, F.RECEIPT, 2) }
            "s21.b480" -> { removeItem(p, Item(Items.COINS_995, 1000)); addItemOrDrop(p, F.RECEIPT, 2) }
            "s23.a502" -> addItemOrDrop(p, F.RECEIPT, (2 - receipts(p) - given(p)).coerceAtLeast(0))
            "s24.b538", "s25.b554" -> removeItem(p, F.RECEIPT)
            "s38.a696" -> {
                val mark = getAttribute<NPC?>(p, "feud:pocket", null) ?: n
                playAudio(p, 519, 20) // human_hit_2, as the punch lands
                animate(mark, 422)
                p.impactHandler.manualHit(mark, 2, ImpactHandler.HitsplatType.NORMAL)
                stun(p, 8)
            }
            "s47.b838" -> addItemOrDrop(p, F.OAK_BLACKJACK)
            "s50.b881", "s52.b896", "s55.b940" -> addItemOrDrop(p, F.KEYS)
            "s53.b927" -> { animate(p, 1897); F.setStage(p, F.COAST_CLEAR) }
            "s58.a968" -> addItem(p, F.NOTE_NUMBERS)
            "s59.a976" -> addItem(p, F.NOTE_FIB)
            "s60.a981" -> runTask(p, 1) { FeudListeners.openSafe(p) }
            "s60.b996" -> addItem(p, F.JEWELS_ITEM)
            "s63.b1018" -> removeItem(p, F.JEWELS_ITEM)
            "s74.b1167" -> removeItem(p, F.SNAKE_BASKET_FULL)
            "s76.b1193" -> { removeItem(p, F.DUNG); addItemOrDrop(p, F.POISON_ITEM) }
            "s78.a1213" -> addItemOrDrop(p, F.POISON_ITEM)
            "s79.m1223" -> removeItem(p, F.POISON_ITEM)
            "s86.a1286" -> runTask(p, 1) { FeudFights.toughGuy(p) }
            "s87.a1291", "s91.a1324", "s122.a1721", "s105.a1472" -> runTask(p, 1) { n.attack(p) }
            "s89.a1309" -> FeudFights.leaderLeaves(p)
            "s100.a1428", "s101.a1432" -> FeudFights.champion(p)
            "s111.b1563" -> addItemOrDrop(p, Items.BEER_1917)
            // "Ali Morrisane gives you 500 coins." (s114.b1616): among the quest's rewards (TheFeud.finish), whichever way he is answered
            "s114.a1640" -> finishQuest(p, Quests.THE_FEUD)
            "s114.a1642" -> { setAttribute(p, F.ATTR_WARES, true); finishQuest(p, Quests.THE_FEUD) }
            "s128.a1823" -> removeItem(p, Item(Items.COINS_995, 20))
        }
    }

    /** The varbit changes the transcript's editors saw, applied as the cache keeps them. */
    fun varbit(p: Player, n: NPC, id: Int, from: Int, to: Int) {
        when (id) {
            F.VARBIT -> when {
                from == F.DRUNK_TOLD || from == F.CAMELS_BOUGHT -> Unit // both gangs first: see 315 and 316
                from == F.PICKED && shown(p, n)?.id.let { it == null || it !in VILLAGERS } -> Unit // the lesson is a villager
                from == F.DISTRACTED -> Unit // the pocket is picked by the player, not said (FeudListeners)
                from == F.CAUGHT && stage(p) in F.CAUGHT..F.DISTRACTED -> {
                    F.setStage(p, F.DISTRACTED)
                    getAttribute<NPC?>(p, ATTR_MARK, null)?.let { setAttribute(it, ATTR_DISTRACTED, getWorldTicks() + platform.scaling.Scaling.waits(25)) }
                }
                stage(p) == from -> F.setStage(p, to)
            }
            F.VB_TALK_GANGS -> {
                val v = vb(p, id) or (if (from == 0 && to == 1) 1 else 2)
                setVb(p, id, v)
                if (v == 3 && stage(p) == F.DRUNK_TOLD) F.setStage(p, F.GANGS_ASKED)
            }
            F.VB_COMP_GANGS -> {
                val v = vb(p, id) or (if (to == 2) 2 else 1)
                setVb(p, id, v)
                if (v == 3 && stage(p) == F.CAMELS_BOUGHT) F.setStage(p, F.CAMELS_GIVEN)
            }
            F.VB_URCHIN -> {
                if (from == 2 && to == 1) removeItem(p, Item(Items.COINS_995, 20))
                setVb(p, id, to)
            }
            F.VB_NPC_MULTI, F.VB_BOSS_VIS, F.VB_BOSS_VIS2, F.VB_BANDIT_BOSS_VIS, F.VB_MAYOR_INVIS -> Unit // drawn from the stage
            else -> if (id < 1000) setVb(p, id, to) // 14604 is OSRS's own, not in this cache
        }
        QuestRepository.getQuests()[Quests.THE_FEUD]?.updateVarps(p)
    }

    /** Which section a person says now, or null for their own everyday dialogue. */
    fun entry(p: Player, base: NPC): String? {
        val n = base.getShownNPC(p)
        val s = stage(p)
        return when (n.id) {
            ALI_MORRISANE -> when (s) { 0 -> "s0"; in 1..26 -> "s2"; 27 -> "s114"; else -> null }
            MAYOR -> when {
                s == 0 -> "s118"; s in 1..4 -> "s3"; s in 5..14 -> "s27"; s in 15..24 -> "s62"; s == 25 -> "s93"
                s == 26 -> "s108"; s == 27 -> "s110"; else -> "s119"
            }
            CAMEL_MAN -> when (s) { 1, 2 -> "s4"; 3 -> "s21"; 4 -> "s23"; in 5..26 -> "s28"; 27 -> "s113"; else -> null }
            URCHIN, URCHIN_2 -> when {
                s == 0 -> "s127"
                s in 1..6 -> "s6"
                s in F.CAUGHT..F.DISTRACTED -> "s40" // until a pocket is picked: a distraction that ran out is asked for again
                s in 9..24 -> urchinAfter(p)
                s in 25..27 -> "s92"
                else -> when { vb(p, F.VB_URCHIN) == 1 && getAttribute(p, ATTR_FAILED_AGAIN, false) -> "s130"; vb(p, F.VB_URCHIN) == 1 -> "s129"; else -> "s128" }
            }
            BARMAN -> when {
                s == F.TRAITOR_FOUND && vb(p, F.VB_DRINK_FOUND) == 0 -> "s70"
                s >= F.MAYOR_THANKED && vb(p, F.VB_REPORT_DRINK) < 2 -> "s111"
                s >= F.MAYOR_THANKED -> "s112"
                else -> "s7"
            }
            DRUNKEN_ALI -> when (vb(p, F.VB_BEERS)) { 0 -> "s9"; 1 -> "s11"; 2 -> "s13"; else -> "s15" }
            in BANDITS, COWARDLY_BANDIT -> {
                val coward = n.id == COWARDLY_BANDIT
                when {
                    s <= 1 -> "s124"; s in 2..3 -> "s18"; s == 4 -> "s25"; s == 5 -> "s29"
                    s in 6..24 -> if (coward) "s35" else "s34"
                    s == 25 && vb(p, F.VB_TALK_VILLAGER) >= 1 -> if (coward) "s95" else "s99"
                    s == 25 -> if (coward) "s95" else "s94"
                    s in 26..27 -> if (coward) "s106" else "s105"
                    else -> if (coward) "s106" else "s125"
                }
            }
            in THUGS -> when {
                s <= 1 -> "s121"; s in 2..3 -> "s19"; s == 4 -> "s24"; s == 5 -> "s30"; s == 16 -> "s66"
                s in 6..23 -> "s36"; s == 24 -> "s87"; s in 25..27 -> "s91"; else -> "s122"
            }
            OPERATOR -> when (s) {
                5 -> "s31"; 6 -> "s33"; 7 -> "s39"; in 8..11 -> "s47"; 12 -> "s50"; 13 -> "s52"
                14 -> if (vb(p, F.VB_MAYORS_DOOR) == 1) "s57" else "s55"
                15 -> "s63"; 16 -> if (vb(p, F.VB_FOUND_TRAIT) == 1) "s67" else "s65"
                in 17..22 -> "s69"; 23 -> "s83"; 24 -> "s85"; in 25..27 -> "s96"
                else -> "s116"
            }
            HAG -> when {
                s == F.TRAITOR_FOUND && vb(p, F.VB_HAG) == 0 -> "s71"
                s == F.TRAITOR_FOUND && inInventory(p, F.SNAKE_BASKET_FULL) -> "s74"
                s == F.TRAITOR_FOUND -> "s72"
                s == F.SNAKE_GIVEN && inInventory(p, F.DUNG) -> "s76"
                s == F.SNAKE_GIVEN -> "s75"
                s == F.POISON -> "s78"
                s in F.POISONED..27 -> "s82"
                else -> null
            }
            MENAPHITE_LEADER -> if (s == F.LEADER) (if (FeudFights.alive(p, TOUGH_GUY)) "s88" else "s86") else null
            BANDIT_LEADER -> when (s) { 25 -> if (FeudFights.alive(p, CHAMPION)) "s101" else "s100"; 26, 27 -> "s104"; else -> null }
            in VILLAGERS -> when {
                s == F.TOUGH_GUY_DEAD && vb(p, F.VB_TALK_VILLAGER) == 0 -> "s97"
                s == F.CHAMPION_DEAD && vb(p, F.VB_TALK_VILLAGER) <= 1 -> "s107"
                else -> "s132"
            }
            else -> null
        }
    }

    private fun urchinAfter(p: Player) = when (vb(p, F.VB_URCHIN)) {
        0 -> "s43"
        2 -> "s44"
        else -> if (getAttribute(p, ATTR_FAILED_AGAIN, false)) "s46" else "s45"
    }

    /** Opens [section] with [npc] (a stand-in NPC for things said at objects). */
    fun play(p: Player, section: String, npc: NPC) {
        removeAttribute(p, "feud:luring")
        openDialogue(p, FeudChat(section), npc)
    }

    /** Talk-to for The Feud's people: true when the quest had something to say. Stand-in dialogues call this first. */
    @JvmStatic
    fun talk(p: Player, npc: NPC): Boolean {
        val section = entry(p, npc) ?: return false
        if (section == "s45") setAttribute(p, ATTR_FAILED_AGAIN, true)
        if (section == "s40" || section == "s45" || section == "s129") villagerNear(p)?.let { setAttribute(p, ATTR_MARK, it) }
        face(npc, p, 3)
        play(p, section, npc)
        return true
    }

    /** The blackjack seller trades once blackjacking is taught. */
    @JvmStatic
    fun seller(p: Player, args: Array<out Any?>): Boolean {
        val npc = args.firstOrNull() as? NPC ?: return false
        if (!F.mayBlackjack(p)) return false
        npc.openShop(p)
        return true
    }
}
