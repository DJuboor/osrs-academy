package content.activity.courtcases

import core.api.*
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player

/**
 * Court Cases' two interfaces, 634's own (Drops2011.kt ports them): the jury (987, ours 1191), on which a closing
 * statement is aimed at one of twelve jurors, and the fingerprint match (986, ours 1190), on which the culprit's print is
 * magnified beside each suspect's. A ring of charos (a) shows a juror's background as they are chosen (the 2012 page).
 * The prints are 634's: its scripts 3437-3440 give a case's print [n] (1-10) and each suspect's, the culprit's being
 * 3438's; each fingerprint case takes the [n] whose matching suspect is its culprit.
 */
object CourtInterfaces {
    const val FINGERPRINTS = 1190
    const val JURY = 1191
    private const val THEN = "court:iface-then"
    private const val PICK = "court:iface-pick"
    private const val PRINTS = "court:iface-prints"
    const val RING_OF_CHAROS_A = 6465

    // 634's scripts 3438, 3439 and 3440: print n (1-10) -> model (ours at 161850 on: Drops2011.kt's COURT_634_MODELS)
    private val S3438 = intArrayOf(57722, 57740, 57744, 57742, 57748, 57745, 57738, 57743, 57747, 57744)
    private val S3439 = intArrayOf(57740, 57744, 57722, 57745, 57742, 57748, 57743, 57747, 57738, 57740)
    private val S3440 = intArrayOf(57747, 57743, 57738, 57744, 57740, 57722, 57745, 57748, 57742, 57747)
    private fun model(m: Int) = 161850 + 1 + (m - 57722)

    /** Suspect [s] (0-2)'s print in case print [n] (script 3437's choice of 3438-3440). */
    fun suspectPrint(n: Int, s: Int): Int {
        val f = when {
            n < 3 -> arrayOf(S3438, S3439, S3440)
            n < 6 || n == 10 -> arrayOf(S3439, S3440, S3438)
            else -> arrayOf(S3440, S3438, S3439)
        }
        return model(f[s][n - 1])
    }
    fun culpritPrint(n: Int) = model(S3438[n - 1])

    /** Each case's print: the one whose matching suspect is its culprit. */
    val CASE_PRINT = mapOf(3 to 6, 4 to 3, 5 to 1, 10 to 7, 13 to 4)

    /** A fingerprint report: [suspects] by name, [n] the case's print; a culprit of -1 matches no one (the gravestone). */
    class Report(val suspects: List<String>, val n: Int, val culprit: Int)

    fun report(case: CourtCase): Report? {
        val p = case.prints ?: return null
        return Report(p.suspects, CASE_PRINT.getValue(case.id), p.culprit)
    }

    fun fingerprints(player: Player, report: Report?, then: () -> Unit) {
        val r = report ?: CourtCases.current(player)?.let { report(it) } ?: return then()
        setAttribute(player, PRINTS, r); setAttribute(player, THEN, then); removeAttribute(player, PICK)
        openInterface(player, FINGERPRINTS)
        val culprit = if (r.culprit < 0) culpritPrint(5) else culpritPrint(r.n)
        player.packetDispatch.sendModelOnInterface(culprit, FINGERPRINTS, 1, 0)
        player.packetDispatch.sendModelOnInterface(culprit, FINGERPRINTS, 3, 0)
        setComponentVisibility(player, FINGERPRINTS, 5, true)
        for (s in 0..2) {
            val name = r.suspects.getOrNull(s)
            setComponentVisibility(player, FINGERPRINTS, 6 + 3 * s, name == null)
            if (name == null) continue
            player.packetDispatch.sendModelOnInterface(suspectPrint(r.n, s), FINGERPRINTS, 7 + 3 * s, 0)
            sendString(player, name.replace('_', ' '), FINGERPRINTS, 8 + 3 * s)
        }
    }

    fun jury(player: Player, then: () -> Unit) {
        setAttribute(player, THEN, then); removeAttribute(player, PICK)
        openInterface(player, JURY)
        setComponentVisibility(player, JURY, 30, true)
    }

    private fun done(player: Player) {
        val then = getAttribute<(() -> Unit)?>(player, THEN, null)
        removeAttribute(player, THEN)
        closeInterface(player)
        then?.invoke()
    }

    private val CARD_X = intArrayOf(95, 16, 174, 253, 332, 411, 16, 95, 174, 253, 332, 411)
    private val CARD_Y = intArrayOf(28, 28, 28, 28, 28, 28, 161, 161, 161, 161, 161, 161)

    class Listeners : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(JURY) { player, _, _, button, _, _ ->
                when (button) {
                    in 18..29 -> {
                        val juror = Juror.values()[29 - button]
                        setAttribute(player, PICK, juror.ordinal)
                        setComponentVisibility(player, JURY, 30, false)
                        player.packetDispatch.sendRepositionOnInterface(JURY, 30, CARD_X[button - 18], CARD_Y[button - 18])
                        if (inEquipment(player, RING_OF_CHAROS_A)) sendMessage(player, "${juror.title}: ${juror.background}")
                    }
                    13, 95 -> {
                        val pick = getAttribute(player, PICK, -1)
                        if (pick < 0) { sendMessage(player, "Choose a member of the Jury first."); return@on true }
                        CourtTalk.trial(player)?.juror = Juror.values()[pick]
                        done(player)
                    }
                    1 -> { removeAttribute(player, THEN); closeInterface(player) }
                }
                true
            }
            on(FINGERPRINTS) { player, _, _, button, _, _ ->
                val r = getAttribute<Report?>(player, PRINTS, null) ?: return@on true
                when (button) {
                    7, 10, 13 -> {
                        val s = (button - 7) / 3
                        setAttribute(player, PICK, s)
                        player.packetDispatch.sendModelOnInterface(suspectPrint(r.n, s), FINGERPRINTS, 3, 0)
                        setComponentVisibility(player, FINGERPRINTS, 5, false)
                        player.packetDispatch.sendRepositionOnInterface(FINGERPRINTS, 5, intArrayOf(30, 112, 196)[s], 205)
                    }
                    16, 19 -> {
                        val pick = getAttribute(player, PICK, -1)
                        if (pick < 0) { sendMessage(player, "Magnify a suspect's fingerprint first."); return@on true }
                        val match = pick == r.culprit
                        if (r.culprit >= 0 || CourtCases.current(player)?.prints != null) setAttribute(player, CourtCases.MATCHED, if (match) 1 else 2)
                        done(player)
                    }
                    20 -> { removeAttribute(player, THEN); closeInterface(player) }
                }
                true
            }
        }
    }
}
