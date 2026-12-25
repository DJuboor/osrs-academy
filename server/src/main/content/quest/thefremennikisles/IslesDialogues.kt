package content.quest.thefremennikisles

import content.data.Quests
import content.quest.thefremennikisles.FremennikIsles.Companion.ARMOUR
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_JESTED
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_ORE
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_SUPPLIES
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_TAX
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_TAXED
import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_VANLIGGA
import content.quest.thefremennikisles.FremennikIsles.Companion.BEARD_TAX
import content.quest.thefremennikisles.FremennikIsles.Companion.BRING_ORE
import content.quest.thefremennikisles.FremennikIsles.Companion.CAT_FED
import content.quest.thefremennikisles.FremennikIsles.Companion.COMPLETE
import content.quest.thefremennikisles.FremennikIsles.Companion.DECAPITATE
import content.quest.thefremennikisles.FremennikIsles.Companion.DECREE
import content.quest.thefremennikisles.FremennikIsles.Companion.FETCH_TUNA
import content.quest.thefremennikisles.FremennikIsles.Companion.GET_COSTUME
import content.quest.thefremennikisles.FremennikIsles.Companion.HEAD
import content.quest.thefremennikisles.FremennikIsles.Companion.KILL_KING
import content.quest.thefremennikisles.FremennikIsles.Companion.PERFORMED
import content.quest.thefremennikisles.FremennikIsles.Companion.PERFORMED_AGAIN
import content.quest.thefremennikisles.FremennikIsles.Companion.REPAIRING
import content.quest.thefremennikisles.FremennikIsles.Companion.REPORT_KING
import content.quest.thefremennikisles.FremennikIsles.Companion.ROPES
import content.quest.thefremennikisles.FremennikIsles.Companion.SHIELD
import content.quest.thefremennikisles.FremennikIsles.Companion.SLUG_BRIEFED
import content.quest.thefremennikisles.FremennikIsles.Companion.SLUG_BRIEFED_AGAIN
import content.quest.thefremennikisles.FremennikIsles.Companion.SPLIT_LOGS
import content.quest.thefremennikisles.FremennikIsles.Companion.SPY_AGAIN
import content.quest.thefremennikisles.FremennikIsles.Companion.SPY_REPORTED
import content.quest.thefremennikisles.FremennikIsles.Companion.STARTED
import content.quest.thefremennikisles.FremennikIsles.Companion.TO_JATIZSO
import content.quest.thefremennikisles.FremennikIsles.Companion.WINDOW_TAX
import content.quest.thefremennikisles.FremennikIsles.Companion.stage
import content.area.rellekka.RellekkaDestination
import content.area.rellekka.RellekkaUtils
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import core.game.world.repository.Repository

/**
 * Which part of the transcript each of the isles' people says at each stage, and what the transcript's conditions and
 * narration do on this world. Every line spoken is [IslesScript]'s.
 */
object IslesDialogues {
    private val S_ = IslesScript

    // ---- the merchants of Jatizso, one bit each for the window tax (per building) and the beard tax ----
    const val ARMOURY = 0    // Hring Hring and Raum Urda-Stein share it: 8 windows
    const val WEAPONS = 1    // Skuli Myrka: 6
    const val PUB = 2        // Vanligga Gastfrihet: 5
    const val FISH = 3       // Keepa Kettilon and Flosi Dalksson share it: 5
    val WINDOWS = intArrayOf(8000, 6000, 5000, 5000)
    val BEARDS = mapOf(NPCs.RAUM_URDA_STEIN_5485 to 0, NPCs.HRING_HRING_5483 to 1, NPCs.SKULI_MYRKA_5486 to 2, NPCs.FLOSI_DALKSSON_5484 to 3, NPCs.KEEPA_KETTILON_5487 to 4)
    fun building(npc: Int) = when (npc) {
        NPCs.HRING_HRING_5483, NPCs.RAUM_URDA_STEIN_5485 -> ARMOURY
        NPCs.SKULI_MYRKA_5486 -> WEAPONS
        NPCs.VANLIGGA_GASTFRIHET_5495 -> PUB
        else -> FISH
    }
    fun taxed(player: Player, bit: Int) = getAttribute(player, ATTR_TAXED, 0) and (1 shl bit) != 0
    fun windowsDone(player: Player) = getAttribute(player, ATTR_TAXED, 0) and 0b1111 == 0b1111
    fun beardsDone(player: Player) = getAttribute(player, ATTR_TAXED, 0) and 0b11111 == 0b11111

    fun hasTaxBag(player: Player) = FremennikIsles.TAX_BAGS.any { inInventory(player, it) }
    fun taxBagAnywhere(player: Player) = FremennikIsles.TAX_BAGS.any { inInventory(player, it) || inBank(player, it) }

    /** The bag that holds [coins]: empty, light, normal, hefty, bulging. */
    fun bagFor(coins: Int) = FremennikIsles.TAX_BAGS[when { coins <= 0 -> 0; coins < 10000 -> 1; coins < 20000 -> 2; coins < 29000 -> 3; else -> 4 }]

    fun setBag(player: Player, coins: Int) {
        setAttribute(player, ATTR_TAX, coins)
        val held = FremennikIsles.TAX_BAGS.firstOrNull { inInventory(player, it) }
        val want = bagFor(coins)
        if (held == want) return
        if (held != null) removeItem(player, held)
        if (freeSlots(player) > 0) addItem(player, want) else for (i in S_.L1235().indices) IslesLines.say(player, S_.L1235(), i)
    }

    // ---- the menus "above" points back to ----
    private fun menu(nodes: List<N>): Sel? = nodes.lastOrNull { it is Sel } as? Sel
    private fun from(nodes: List<N>, test: (N) -> Boolean): List<N> = nodes.drop(nodes.indexOfFirst(test).coerceAtLeast(0))
    private fun saidFrom(nodes: List<N>, text: String) = from(nodes) { it is S && it.text == text }
    private fun boxFrom(nodes: List<N>, text: String) = from(nodes) { it is B && it.text == text }

    /** The trade menu Skuli, Raum and Hring end on. */
    private fun tradeTail(): List<N> = from(S_.L378()) { it is S && it.text == "Is there anything else I can help you with?" }

    // ---- who says what ----

    fun open(player: Player, npc: NPC) {
        val st = stage(player)
        val rules = Rules()
        val sections: List<List<N>> = when (npc.id) {
            NPCs.MORD_GUNNARS_5481 -> {
                rules.above = listOf(S_.L20())
                when {
                    st >= COMPLETE -> S_.L2126().let { listOf(it) }
                    else -> listOf(S_.L20())
                }
            }
            NPCs.MORD_GUNNARS_5482 -> {
                rules.above = listOf(S_.L95())
                when {
                    st >= COMPLETE -> listOf(S_.L2126())
                    st in WINDOW_TAX..BEARD_TAX -> listOf(S_.L1193())
                    st in GET_COSTUME..PERFORMED && FremennikIsles.wearingJester(player) -> listOf(S_.L391())
                    else -> listOf(S_.L95())
                }
            }
            NPCs.MARIA_GUNNARS_5508 -> {
                rules.above = listOf(S_.L452(), S_.L403())
                when {
                    st < GET_COSTUME -> listOf(S_.L7())
                    st in SLUG_BRIEFED..PERFORMED -> listOf(S_.L609())
                    st in SPY_REPORTED..REPAIRING -> listOf(S_.L783())
                    st == TO_JATIZSO -> listOf(S_.L1112())
                    else -> listOf(S_.L403())
                }
            }
            NPCs.MARIA_GUNNARS_5507 -> {
                rules.above = listOf(S_.L452())
                when (st) {
                    in SPY_REPORTED..REPAIRING -> listOf(S_.L804())
                    in TO_JATIZSO..BEARD_TAX -> listOf(S_.L1103())
                    else -> listOf(S_.L452())
                }
            }
            NPCs.KING_GJUKI_SORVOTT_IV_5478 -> when (st) {
                0, STARTED -> listOf(S_.L169())
                FETCH_TUNA -> listOf(S_.L231())
                CAT_FED -> listOf(saidFrom(S_.L231(), "Now, what was I saying?"))
                BRING_ORE -> listOf(S_.L293())
                in GET_COSTUME..REPAIRING -> listOf(S_.L365())
                TO_JATIZSO -> listOf(S_.L1124())
                WINDOW_TAX, BEARD_TAX -> when {
                    !taxBagAnywhere(player) -> listOf(S_.L1218())
                    !hasTaxBag(player) -> listOf(S_.L1225())
                    st == WINDOW_TAX && windowsDone(player) -> listOf(S_.L1410())
                    st == BEARD_TAX && beardsDone(player) -> listOf(S_.L1560())
                    st == WINDOW_TAX -> listOf(S_.L1173())
                    else -> listOf(S_.L1428())
                }
                SPY_AGAIN -> listOf(S_.L1576())
                SLUG_BRIEFED_AGAIN, PERFORMED_AGAIN -> listOf(S_.L1675())
                REPORT_KING -> listOf(S_.L1780())
                DECREE -> listOf(S_.L1823())
                ARMOUR, SHIELD -> listOf(S_.L1898())
                in KILL_KING..HEAD -> listOf(S_.L2083())
                else -> listOf(if (getAttribute(player, "/save:fremisles:gloated", false)) S_.L2209() else S_.L2106())
            }
            NPCs.THORKEL_SILKBEARD_5480 -> when (st) {
                0, STARTED -> listOf(S_.L165())
                FETCH_TUNA, CAT_FED -> listOf(S_.L207())
                BRING_ORE -> listOf(S_.L274(), boxFrom(S_.L293(), "Thorkel Silkbeard takes [six/seven/eight] lumps of [tin/coal/mithril]."))
                in GET_COSTUME..REPAIRING -> listOf(S_.L372())
                TO_JATIZSO -> listOf(S_.L1120())
                WINDOW_TAX -> listOf(if (windowsDone(player) && hasTaxBag(player)) S_.L1410() else S_.L1183())
                BEARD_TAX -> listOf(if (beardsDone(player) && hasTaxBag(player)) S_.L1560() else S_.L1433())
                else -> listOf(S_.L1585())
            }
            NPCs.KEEPA_KETTILON_5487 -> when (st) {
                WINDOW_TAX -> listOf(if (taxed(player, FISH)) S_.L1405() else S_.L1299())
                BEARD_TAX -> listOf(if (taxed(player, 4)) S_.L1555() else S_.L1534())
                in SPY_AGAIN..HEAD -> listOf(S_.L1626())
                else -> listOf(S_.L127())
            }
            NPCs.FLOSI_DALKSSON_5484 -> {
                rules.above = listOf(S_.L262())
                when (st) {
                    WINDOW_TAX -> listOf(if (taxed(player, FISH)) S_.L1405() else S_.L1275())
                    BEARD_TAX -> listOf(if (taxed(player, 3)) S_.L1555() else S_.L1477())
                    in SPY_AGAIN..HEAD -> listOf(S_.L1630())
                    else -> listOf(S_.L262())
                }
            }
            NPCs.VANLIGGA_GASTFRIHET_5495 -> when {
                st == WINDOW_TAX -> listOf(if (taxed(player, PUB)) S_.L1405() else S_.L1323())
                st == BEARD_TAX -> listOf(S_.L1405())
                st >= SPY_AGAIN && getAttribute(player, ATTR_VANLIGGA, 0) > 0 -> listOf(S_.L1590())
                else -> listOf(S_.L144())
            }
            NPCs.SKULI_MYRKA_5486, NPCs.RAUM_URDA_STEIN_5485, NPCs.HRING_HRING_5483 -> {
                rules.above = listOf(S_.L378())
                rules.alias = setOf("Raum Urda-Stein")
                when (st) {
                    WINDOW_TAX -> listOf(when {
                        taxed(player, building(npc.id)) -> S_.L1405()
                        npc.id == NPCs.SKULI_MYRKA_5486 -> S_.L1356()
                        else -> S_.L1381()
                    })
                    BEARD_TAX -> listOf(when {
                        taxed(player, BEARDS[npc.id]!!) -> S_.L1555()
                        npc.id == NPCs.SKULI_MYRKA_5486 -> S_.L1514()
                        npc.id == NPCs.HRING_HRING_5483 -> S_.L1492()
                        else -> S_.L1458()
                    })
                    in GET_COSTUME..PERFORMED -> listOf(S_.L378())
                    in SPY_REPORTED..TO_JATIZSO -> listOf(S_.L811())
                    in SPY_AGAIN..HEAD -> listOf(S_.L1630())
                    else -> if (npc.id == NPCs.HRING_HRING_5483) { player.dialogueInterpreter.open(npc.id, npc); return } else listOf(tradeTail())
                }
            }
            NPCs.ERIC_5499 -> when (st) {
                WINDOW_TAX -> listOf(S_.L1241())
                BEARD_TAX -> listOf(S_.L1444())
                else -> { player.dialogueInterpreter.open(npc.id, npc); return }
            }
            NPCs.BRENDT_5501 -> listOf(if (st > BRING_ORE) S_.L348() else S_.L152())
            NPCs.GRUNDT_5502 -> listOf(if (st > BRING_ORE) S_.L355() else from(S_.L152()) { it is S && it.who == "Grundt" })
            NPCs.MAGNUS_GRAM_5488 -> listOf(magnusTax())
            NPCs.MAWNIS_BUROWGAR_5503, NPCs.MAWNIS_BUROWGAR_5504, 5530 -> {
                if (getAttribute(player, CombatXpChoice.ATTR_LEFT, 0) > 0) { openDialogue(player, CombatXpChoice()); return }
                mawnis(player, st, rules)
            }
            NPCs.FRIDLEIF_SHIELDSON_5505 -> listOf(when (st) {
                in 0..PERFORMED -> S_.L522()
                SPY_REPORTED -> S_.L774()
                ROPES -> S_.L919()
                SPLIT_LOGS, REPAIRING -> S_.L992()
                in TO_JATIZSO..BEARD_TAX, REPORT_KING, DECREE -> S_.L1091()
                in SPY_AGAIN..PERFORMED_AGAIN -> if (FremennikIsles.wearingJester(player)) S_.L1667() else S_.L1091()
                ARMOUR, SHIELD -> S_.L1890()
                KILL_KING -> S_.L2017()
                DECAPITATE, HEAD -> S_.L2132()
                else -> S_.L2239()
            })
            NPCs.THAKKRAD_SIGMUNDSON_5506 -> listOf(when (st) {
                in 0..PERFORMED -> S_.L510()
                SPY_REPORTED -> S_.L774()
                ROPES -> S_.L919()
                SPLIT_LOGS -> S_.L962()
                REPAIRING -> S_.L996()
                in TO_JATIZSO..BEARD_TAX, REPORT_KING, DECREE -> S_.L1086()
                in SPY_AGAIN..PERFORMED_AGAIN -> S_.L1671()
                ARMOUR -> if (inInventory(player, Items.YAK_HIDE_10818)) S_.L1906() else S_.L1846()
                SHIELD -> if (inInventory(player, Items.YAK_HIDE_10818)) S_.L1906() else S_.L1846()
                KILL_KING -> S_.L2012()
                DECAPITATE, HEAD -> S_.L2132()
                else -> if (inInventory(player, Items.YAK_HIDE_10818)) S_.L1906() else S_.L2232()
            })
            NPCs.KJEDELIG_UPPSEN_5518, NPCs.TROGEN_KONUNGARDE_5519 -> listOf(when (st) {
                SLUG_BRIEFED -> if (FremennikIsles.wearingJester(player)) S_.L615() else S_.L497()
                PERFORMED -> S_.L696()
                SPY_REPORTED -> S_.L767()
                in ROPES..BEARD_TAX -> S_.L907()
                in SPY_AGAIN..PERFORMED_AGAIN -> if (FremennikIsles.wearingJester(player)) S_.L1659() else S_.L907()
                in REPORT_KING..HEAD -> S_.L1842()
                COMPLETE -> S_.L2225()
                else -> S_.L497()
            })
            NPCs.SLUG_HEMLIGSSEN_5520 -> when (st) {
                in 0 until GET_COSTUME -> { player.dialogueInterpreter.open(npc.id, npc); return }
                GET_COSTUME -> listOf(S_.L536())
                SLUG_BRIEFED -> listOf(S_.L604())
                PERFORMED -> listOf(S_.L703())
                SPY_REPORTED -> listOf(S_.L758())
                in ROPES..BEARD_TAX -> listOf(S_.L927())
                SPY_AGAIN, SLUG_BRIEFED_AGAIN -> listOf(S_.L1636())
                PERFORMED_AGAIN -> listOf(S_.L1720())
                else -> listOf(S_.L1775())
            }
            NPCs.BORK_SIGMUNDSON_5477 -> listOf(if (getAttribute(player, ATTR_SUPPLIES, 0) == 0b111) S_.L2079() else S_.L2053())
            in intArrayOf(NPCs.HONOUR_GUARD_5514, NPCs.HONOUR_GUARD_5515, NPCs.HONOUR_GUARD_5516) -> listOf(S_.L492())
            else -> return
        }
        openDialogue(player, IslesTalk(sections, rules), npc)
    }

    private fun mawnis(player: Player, st: Int, rules: Rules): List<List<N>> {
        val jester = FremennikIsles.wearingJester(player)
        rules.above = listOf(S_.L996())
        return when {
            st >= COMPLETE -> listOf(S_.L2173())
            st == SLUG_BRIEFED && jester -> listOf(S_.L629())
            st == SLUG_BRIEFED_AGAIN && jester -> listOf(S_.L1681())
            st == PERFORMED && jester -> listOf(S_.L691())
            st < SPY_REPORTED -> listOf(S_.L503())
            st == SPY_REPORTED -> listOf(S_.L820())
            st == ROPES -> listOf(if (amountInInventory(player, Items.ROPE_954) >= 8) S_.L933() else S_.L911())
            st == SPLIT_LOGS -> listOf(S_.L962())
            st == REPAIRING -> listOf(if (FremennikIsles.bridgesMended(player)) S_.L1039() else S_.L1011())
            st == TO_JATIZSO -> listOf(S_.L1081())
            st in WINDOW_TAX..BEARD_TAX -> listOf(S_.L1204())
            st in SPY_AGAIN..REPORT_KING -> listOf(S_.L1081())
            st == DECREE -> listOf(S_.L1851())
            st == ARMOUR -> {
                val body = hasItem(player, Items.YAK_HIDE_ARMOUR_10822)
                val legs = hasItem(player, Items.YAK_HIDE_ARMOUR_10824)
                when {
                    body && legs && hasItem(player, Items.FREMENNIK_ROUND_SHIELD_10826) -> listOf(S_.L1968(), S_.L1990())
                    body && legs -> listOf(S_.L1968())
                    body || legs -> listOf(S_.L1954())
                    inInventory(player, Items.YAK_HIDE_10818) -> listOf(S_.L1906())
                    else -> listOf(S_.L1882())
                }
            }
            st == SHIELD -> listOf(if (hasItem(player, Items.FREMENNIK_ROUND_SHIELD_10826)) S_.L1990() else S_.L1981())
            else -> listOf(S_.L2136())
        }
    }

    fun hasItem(player: Player, id: Int) = inInventory(player, id) || inEquipment(player, id)

    /** Magnus's banker menu is the banker's own; the transcript's branch is the tax talk under "More options...". */
    private fun magnusTax(): List<N> {
        val more = (S_.L1246()[0] as Sel).opts.first { it.text == "More options..." }.body[0] as Sel
        return more.opts.first { it.text == "I need to talk to you about tax." }.body
    }

    /** The guard at the door of the King's hall (a Guard 5491 spawned there; the gates' pairs keep their own talk). */
    val THRONE_GUARD: core.game.world.map.Location = core.game.world.map.Location.create(2408, 3806, 0)

    @JvmStatic fun throneGuard(player: Player, npc: NPC): Boolean {
        if (npc.properties.spawnLocation != THRONE_GUARD) return false
        val st = stage(player)
        openDialogue(player, IslesTalk(listOf(when (st) {
            FETCH_TUNA, CAT_FED -> S_.L202()
            in SPY_REPORTED..COMPLETE -> S_.L816()
            else -> S_.L161()
        }), Rules()), npc)
        return true
    }

    /** Whether talking to the Jatizso banker should be the tax talk (only while the window tax is on, as in 2009). */
    @JvmStatic fun magnusTaxes(player: Player) = stage(player) == WINDOW_TAX

    // ---- the transcript's conditions and narration on this world ----

    class Rules : IslesRules() {
        var above: List<List<N>> = emptyList()
        var alias: Set<String> = emptySet()
        var lastChosen: String? = null

        override fun cond(player: Player, npc: NPC?, cond: String): Boolean {
            val st = stage(player)
            val kind = FremennikIsles.oreKind(player)
            val ore = FremennikIsles.oreId(kind)
            val need = FremennikIsles.oreAmount(kind)
            val rope = amountInInventory(player, Items.ROPE_954)
            return when (cond) {
                "Before starting the quest:" -> st == 0
                "After starting the quest:" -> st > 0
                "If the player doesn't have the raw tuna:" -> !inInventory(player, Items.RAW_TUNA_359)
                "If the player doesn't have the ore:" -> amountInInventory(player, ore) < need && amountInInventory(player, ore + 1) < need
                "If the player has the ore unnoted:" -> amountInInventory(player, ore) >= need
                "If the player has the ore noted:" -> amountInInventory(player, ore) < need && amountInInventory(player, ore + 1) >= need
                "If not wearing the full jester outfit or holding something:", "If not wearing the outfit and with something in hands:",
                "If not wearing the jester outfit or with something equipped in hands:" -> !(FremennikIsles.wearingJester(player) && FremennikIsles.handsFree(player))
                "If wearing the full jester outfit and not holding anything:", "With the jester outfit equipped and nothing in hands:",
                "If wearing the jester outfit with nothing equipped in hands:" -> FremennikIsles.wearingJester(player) && FremennikIsles.handsFree(player)
                "If the player is holding something:" -> !FremennikIsles.handsFree(player)
                "If the player's hands are free:" -> FremennikIsles.handsFree(player)
                "First performance:" -> if (st == SLUG_BRIEFED_AGAIN) getAttribute(player, ATTR_JESTED + "2", 0) == 0 else getAttribute(player, ATTR_JESTED, 0) == 0
                "Subsequent performances:" -> if (st == SLUG_BRIEFED_AGAIN) getAttribute(player, ATTR_JESTED + "2", 0) > 0 else getAttribute(player, ATTR_JESTED, 0) > 0
                "After giving Slug the info but before being tasked with gaining the trust of Mawnis:" -> st == PERFORMED
                "After giving Slug the info and tasked with gaining the trust of Mawnis:" -> st >= SPY_REPORTED
                "If the player has at least 8 ropes in their inventory:" -> rope >= 8
                "If the player has at least 8 noted ropes in their inventory:" -> rope < 8 && amountInInventory(player, Items.ROPE_955) >= 8
                "If the player has at least 8 ropes in their bank:" -> rope < 8 && amountInInventory(player, Items.ROPE_955) < 8 && amountInBank(player, Items.ROPE_954) >= 8
                "If the player doesn't have 8 ropes in the inventory or bank:" -> rope < 8 && amountInInventory(player, Items.ROPE_955) < 8 && amountInBank(player, Items.ROPE_954) < 8
                "If speaking to Mawnis:" -> npc?.id != NPCs.THAKKRAD_SIGMUNDSON_5506
                "If speaking to Thakkrad:" -> npc?.id == NPCs.THAKKRAD_SIGMUNDSON_5506
                "With the items in your inventory:" -> amountInInventory(player, Items.SPLIT_LOG_10812) >= 8
                "Without the items in your inventory:" -> amountInInventory(player, Items.SPLIT_LOG_10812) < 8
                "Inputting too low an amount:" -> (amount ?: 0) < WINDOWS[building(npc?.id ?: 0)]
                "Inputting too high an amount:" -> (amount ?: 0) > WINDOWS[building(npc?.id ?: 0)]
                "Inputting the right amount:" -> amount == WINDOWS[building(npc?.id ?: 0)]
                "If the player collected tax from Vanligga:" -> getAttribute(player, ATTR_VANLIGGA, 0) == 1
                "If the player paid the tax for Vanligga:" -> getAttribute(player, ATTR_VANLIGGA, 0) >= 2
                "If the player has the decree:", "If the player has the royal decree:" -> inInventory(player, Items.ROYAL_DECREE_10830)
                "If the decree was lost:", "If the royal decree was lost:" -> !inInventory(player, Items.ROYAL_DECREE_10830)
                "If the player doesn't have enough money for all hides:" -> !inInventory(player, Items.COINS_995, 5 * amountInInventory(player, Items.YAK_HIDE_10818))
                "With the ice troll king head:" -> inInventory(player, Items.DECAPITATED_HEAD_10842)
                "Without the ice troll king head:" -> !inInventory(player, Items.DECAPITATED_HEAD_10842)
                "If the player does not have any helms of Neitiznot in their inventory or bank:" -> !hasItem(player, Items.HELM_OF_NEITIZNOT_10828) && !inBank(player, Items.HELM_OF_NEITIZNOT_10828)
                "If the player does have a helm of Neitiznot in their inventory or bank:" -> hasItem(player, Items.HELM_OF_NEITIZNOT_10828) || inBank(player, Items.HELM_OF_NEITIZNOT_10828)
                "If the player doesn't have 50,000 coins in their inventory:" -> !inInventory(player, Items.COINS_995, 50000)
                "If buying 1 helm:" -> true
                "If buying more than 1 helm:" -> false
                else -> super.cond(player, npc, cond)
            }
        }

        override var amount: Int? = null

        override fun fillSpeaker(npc: NPC?, who: String): String = if (who in alias && npc != null) npc.name else who

        override fun chose(player: Player, npc: NPC?, text: String) {
            lastChosen = text
            when (text) {
                "Yes." -> if (stage(player) == 0 && npc?.id == NPCs.MORD_GUNNARS_5481) startQuest(player, Quests.THE_FREMENNIK_ISLES)
                "I suppose I could pay the tax for you." -> if (removeItem(player, Item(Items.COINS_995, 5000))) {
                    setAttribute(player, ATTR_VANLIGGA, 2)
                    collect(player, PUB, 5000)
                }
                "Do you know what? I'll give you a refund." -> if (removeItem(player, Item(Items.COINS_995, 5000))) setAttribute(player, ATTR_VANLIGGA, 3)
                "Cure all my hides." -> cure(player, amountInInventory(player, Items.YAK_HIDE_10818))
                "Cure one hide." -> cure(player, 1)
                "Take the jester's hat." -> take(player, Items.SILLY_JESTER_HAT_10836)
                "Take the jester's top." -> take(player, Items.SILLY_JESTER_TOP_10837)
                "Take the jester's tights." -> take(player, Items.SILLY_JESTER_TIGHTS_10838)
                "Take the jester's boots." -> take(player, Items.SILLY_JESTER_BOOTS_10839)
                "Very well, I accept." -> {}
            }
        }

        private fun take(player: Player, id: Int) {
            if (FremennikIsles.wearingJester(player) || inInventory(player, id) || inEquipment(player, id)) return
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough room in your inventory."); return }
            addItem(player, id)
        }

        private fun cure(player: Player, n: Int) {
            var count = 0
            while (count < n && inInventory(player, Items.COINS_995, 5) && removeItem(player, Items.YAK_HIDE_10818)) {
                removeItem(player, Item(Items.COINS_995, 5))
                addItem(player, Items.CURED_YAK_HIDE_10820)
                count++
            }
        }

        private fun collect(player: Player, bit: Int, coins: Int) {
            setAttribute(player, ATTR_TAXED, getAttribute(player, ATTR_TAXED, 0) or (1 shl bit))
            setBag(player, getAttribute(player, ATTR_TAX, 0) + coins)
        }

        override fun box(player: Player, npc: NPC?, text: String) {
            val st = stage(player)
            val kind = FremennikIsles.oreKind(player)
            val coins = Regex("hands you (\\d+) coins").find(text)?.groupValues?.get(1)?.toIntOrNull()
            val tax = Regex("puts (\\d+)gp into the tax bag").find(text)?.groupValues?.get(1)?.toIntOrNull()
            when {
                text == "You feed Hrafn the tuna." || text == "Hopefully Hrafn won't disturb your discussion with the King now." -> {
                    removeItem(player, Items.RAW_TUNA_359)
                    if (text.startsWith("Hopefully")) FremennikIsles.setStage(player, CAT_FED)
                }
                text.startsWith("Thorkel Silkbeard takes") -> {
                    val ore = FremennikIsles.oreId(kind); val need = FremennikIsles.oreAmount(kind)
                    if (!removeItem(player, Item(ore, need))) removeItem(player, Item(ore + 1, need))
                }
                text.startsWith("Thorkel Silkbeard hands you") && text.contains("coins") -> {
                    platform.market.CoinFlow.pay(player, "quests", FremennikIsles.oreReward(kind))
                    FremennikIsles.setStage(player, GET_COSTUME)
                }
                text.startsWith("Thorkel Silkbeard hands you an empty money bag") -> {
                    setAttribute(player, ATTR_TAX, 0); setAttribute(player, ATTR_TAXED, 0)
                    addItemOrDrop(player, Items.EMPTY_TAX_BAG_10831)
                    FremennikIsles.setStage(player, WINDOW_TAX)
                }
                tax != null && npc != null -> {
                    val bit = if (st == BEARD_TAX) BEARDS[npc.id] ?: 0 else building(npc.id)
                    collect(player, bit, tax)
                    if (npc.id == NPCs.VANLIGGA_GASTFRIHET_5495) setAttribute(player, ATTR_VANLIGGA, 1)
                }
                text.startsWith("Chancellor Silkbeard checks the bag a second time") -> {
                    for (b in FremennikIsles.TAX_BAGS) if (inInventory(player, b)) removeItem(player, b)
                    setAttribute(player, ATTR_TAX, 0); setAttribute(player, ATTR_TAXED, 0)
                    FremennikIsles.setStage(player, SPY_AGAIN)
                }
                text == "Chancellor Silkbeard checks the bag." -> {
                    setAttribute(player, ATTR_TAXED, 0)
                    FremennikIsles.setStage(player, BEARD_TAX)
                }
                text == "Slug Hemligssen hands you 2500 coins." -> { platform.market.CoinFlow.pay(player, "quests", 2500); FremennikIsles.setStage(player, SPY_REPORTED) }
                text == "The Spymaster hands you 2500 coins." -> { platform.market.CoinFlow.pay(player, "quests", 2500); FremennikIsles.setStage(player, REPORT_KING) }
                coins != null && text.startsWith("Thakkrad") -> {
                    // shown the rope when first asked: the Burgher goes straight on to the split logs (L933's rest)
                    if (st == SPY_REPORTED) talk?.push(saidFrom(S_.L933(), "Good work, we will need that rope later. Put it somewhere safe for the time being would you?"))
                    platform.market.CoinFlow.pay(player, "quests", coins)
                    FremennikIsles.setStage(player, when (st) { SPY_REPORTED, ROPES -> SPLIT_LOGS; SPLIT_LOGS -> REPAIRING; else -> TO_JATIZSO })
                }
                text.startsWith("King Sorvott hands you a") -> { addItemOrDrop(player, Items.ROYAL_DECREE_10830); FremennikIsles.setStage(player, DECREE) }
                text.startsWith("You hand King Sorvott's document") -> { removeItem(player, Items.ROYAL_DECREE_10830); FremennikIsles.setStage(player, ARMOUR) }
                text == "You hold aloft the Troll King's head." -> animate(player, 5777)
                text == "You hand the Troll King's head to Mawnis Burowgar." -> removeItem(player, Items.DECAPITATED_HEAD_10842)
                text == "The Burgher hands you his crown." -> addItemOrDrop(player, Items.HELM_OF_NEITIZNOT_10828)
                text == "The Burgher hands you his helm." -> if (removeItem(player, Item(Items.COINS_995, 50000))) addItemOrDrop(player, Items.HELM_OF_NEITIZNOT_10828)
            }
        }

        override fun message(player: Player, npc: NPC?, text: String): Boolean {
            val supplies = getAttribute(player, ATTR_SUPPLIES, 0)
            fun give(bit: Int, id: Int, n: Int) {
                if (supplies and (1 shl bit) != 0) return
                setAttribute(player, ATTR_SUPPLIES, supplies or (1 shl bit))
                repeat(minOf(n, freeSlots(player))) { addItem(player, id) }
            }
            when (text) {
                "Leaving Rellekka for Jatizso." -> { if (FerryGate.mayFerryJatizso(player)) { RellekkaUtils.sail(player, RellekkaDestination.RELLEKKA_TO_JATIZSO); playJingle(player, 171) }; return false }
                "Leaving Jatizso for Rellekka." -> { RellekkaUtils.sail(player, RellekkaDestination.JATIZSO_TO_RELLEKKA); playJingle(player, 171); return false }
                "Leaving Rellekka for Neitiznot." -> { if (FerryGate.mayFerryNeitiznot(player)) { RellekkaUtils.sail(player, RellekkaDestination.RELLEKKA_TO_NEITIZNOT); playJingle(player, 171) }; return false }
                "Leaving Neitiznot for Rellekka." -> { RellekkaUtils.sail(player, RellekkaDestination.NEITIZNOT_TO_RELLEKKA); playJingle(player, 171); return false }
                "Bork Sigmundson hands you some Tuna." -> give(0, Items.TUNA_361, 10)
                "Bork Sigmundson hands you some Strength potions." -> give(1, Items.STRENGTH_POTION4_113, 4)
                "Bork Sigmundson hands you some Prayer potions." -> give(2, Items.PRAYER_POTION3_139, 4)
                "You are not wearing the jester's hat." -> return !inEquipment(player, Items.SILLY_JESTER_HAT_10836)
                "You are not wearing the jester's shirt." -> return !inEquipment(player, Items.SILLY_JESTER_TOP_10837)
                "You are not wearing the jester's leggings." -> return !inEquipment(player, Items.SILLY_JESTER_TIGHTS_10838)
                "You are not wearing the jester's boots." -> return !inEquipment(player, Items.SILLY_JESTER_BOOTS_10839)
                "You still have items in your hands." -> return !FremennikIsles.handsFree(player)
            }
            return true
        }

        override fun said(player: Player, npc: NPC?, who: String, text: String) {
            val st = stage(player)
            when {
                who == "Slug Hemligssen" && text.startsWith("You're ready to entertain the Burgher") && st == GET_COSTUME -> FremennikIsles.setStage(player, SLUG_BRIEFED)
                who == "Slug Hemligssen" && text == "I am sure you know what I require of you by now." && st == SPY_AGAIN -> FremennikIsles.setStage(player, SLUG_BRIEFED_AGAIN)
                who == "King Sorvott IV" && text == "Hrafn will only eat raw tuna." -> { if (st < FETCH_TUNA) { if (st == 0) startQuest(player, Quests.THE_FREMENNIK_ISLES); FremennikIsles.setStage(player, FETCH_TUNA) } }
                who == "Thorkel Silkbeard" && text.startsWith("We need [six/seven/eight]") -> {
                    setAttribute(player, ATTR_ORE, FremennikIsles.oreKind(player))
                    FremennikIsles.setStage(player, BRING_ORE)
                }
                who == "Thorkel Silkbeard" && text.startsWith("Thanks, [Fremennik name], you are the first person") -> setAttribute(player, "/save:fremisles:gloated", true)
                who == "Mawnis Burowgar" && text.startsWith("Thakkrad, which tasks remain?") -> {}
                who == "Mawnis Burowgar" && text == "I hearby appoint [Fremennik name] as Champion of Neitiznot." -> FremennikIsles.setStage(player, KILL_KING)
                who == "Mawnis Burowgar" && text == "Excellent news. Now you have just one more item to craft and I can appoint you as leader of my warband; then you may lead our raid against the trolls." -> FremennikIsles.setStage(player, SHIELD)
                who == "Thakkrad Sigmundson" && text.startsWith("There are a few building projects") -> {}
            }
        }

        override fun act(player: Player, npc: NPC?, act: String, talk: IslesTalk): Boolean {
            when {
                act == "above" -> {
                    val opts = above.flatMap { sec -> sec.filterIsInstance<Sel>().flatMap { it.opts } }
                    val same = opts.firstOrNull { it.text == lastChosen && it.body.isNotEmpty() }
                    if (same != null && lastChosen != null) { lastChosen = null; talk.push(same.body); return true }
                    val sel = above.flatMap { it.filterIsInstance<Sel>() }.firstOrNull() ?: return true
                    talk.show(sel); return false
                }
                act == "other" -> { talk.show(IslesScript.L9000()[0] as Sel); return false }
                act.startsWith("opens=") || act == "Trade interface opens" -> {
                    talk.stop(); talk.end()
                    val shop = when (act) {
                        "opens=Contraband yak produce." -> NPCs.VANLIGGA_GASTFRIHET_5495
                        "opens=Keepa Kettilon's store" -> NPCs.KEEPA_KETTILON_5487
                        "opens=Flosi's Fishmongers" -> NPCs.FLOSI_DALKSSON_5484
                        else -> npc?.id ?: return false
                    }
                    openNpcShop(player, shop)
                    return false
                }
                act == "receives=a cabbage" -> addItemOrDrop(player, Items.CABBAGE_1965)
                act == "The screen fades to black..." -> {
                    // the rest is said in the hall, before the show
                    val rest = talk.rest().filter { it !is A }
                    talk.stop(); talk.end()
                    JesterShow.start(player, stage(player) == SLUG_BRIEFED_AGAIN, rest)
                    return false
                }
                act == "Reclaim interface opens" -> {}
                act == "Congratulations! Quest complete!" -> {
                    talk.stop(); talk.end()
                    if (!isQuestComplete(player, Quests.THE_FREMENNIK_ISLES)) {
                        setAttribute(player, CombatXpChoice.ATTR_LEFT, 2)
                        finishQuest(player, Quests.THE_FREMENNIK_ISLES)
                        openDialogue(player, CombatXpChoice())
                    }
                    return false
                }
                act.startsWith("(Same as Mord Gunnars") -> { talk.push((S_.L20().last() as Sel).opts[0].body); return true }
            }
            return true
        }

        override fun done(player: Player, talk: IslesTalk) {
            val st = stage(player)
            // Thakkrad asked for the ropes: from now the Burgher waits for them
            if (st == SPY_REPORTED && (talk.npc?.id ?: -1) in intArrayOf(NPCs.MAWNIS_BUROWGAR_5503, NPCs.MAWNIS_BUROWGAR_5504, 5530)
                && !FremennikIsles.wearingJester(player)) FremennikIsles.setStage(player, ROPES)
        }
    }
}

/** The ferries' quest gates. */
object FerryGate {
    @JvmStatic fun mayFerryJatizso(player: Player): Boolean {
        if (!hasRequirement(player, Quests.THE_FREMENNIK_TRIALS)) return false
        if (stage(player) > 0) return true
        sendNPCDialogue(player, NPCs.MORD_GUNNARS_5481, "Hello, are you ${FremennikIsles.fremennikName(player)}? You should talk to me before we set sail.")
        return false
    }

    @JvmStatic fun mayFerryNeitiznot(player: Player): Boolean {
        if (!hasRequirement(player, Quests.THE_FREMENNIK_TRIALS)) return false
        if (stage(player) >= GET_COSTUME) return true
        sendNPCDialogue(player, NPCs.MARIA_GUNNARS_5508, "You should speak with my husband.")
        return false
    }
}

/** The reward's two lots of 10,000 combat experience: Attack, Strength, Defence or Hitpoints, the same one twice if wished. */
class CombatXpChoice : DialogueFile() {
    companion object { const val ATTR_LEFT = "/save:fremisles:xp-left" }
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { if (getAttribute(player!!, ATTR_LEFT, 0) <= 0) { end(); return }; options("Attack", "Strength", "Defence", "Hitpoints", title = "Choose a skill for 10,000 experience"); stage = 1 }
            1 -> {
                val skill = when (buttonID) { 1 -> Skills.ATTACK; 2 -> Skills.STRENGTH; 3 -> Skills.DEFENCE; else -> Skills.HITPOINTS }
                val left = getAttribute(player!!, ATTR_LEFT, 0)
                if (left <= 0) { end(); return }
                setAttribute(player!!, ATTR_LEFT, left - 1)
                rewardXP(player!!, skill, 10000.0)
                end()
                if (left > 1) openDialogue(player!!, CombatXpChoice())
            }
        }
    }
}
