package content.minigame.dungeoneering

import core.game.world.update.flag.context.Animation
import org.rs09.consts.Sounds as S

/**
 * What each forgotten warrior fights with, and so how his swing looks and sounds. 601 gives its 231 armed ones one of
 * eight weapons each, as a worn model: told by the item that wears the same model or, for the models only npcs have, by
 * its shape (none holds a mace: a maul or a warhammer looks like one).
 *
 * Swords and mauls swing with Daemonheim's own seqs (601's 13048, 13049, 13052 and 13055), which carry Jagex's sounds
 * frame by frame, so the server plays none ([sound] null). The other four's swings name no sound in any build: theirs is
 * the one Jagex's 2004 obj configs give that weapon for that swing (LostCityRS: baxe_crush, warhammer_crush,
 * stabsword_stab, staff_stab). An axe and a hammer keep the kind's own overhead swing (601's 401: 2004's
 * human_blunt_pound, those two's crush); a dagger and a spear stab as a player's of Daemonheim do (item_configs).
 */
enum class ForgottenWeapon(private val swing: (() -> Animation)?, val sound: Int?, private val ids601: IntArray) {
    LONGSWORD({ Animation(Dg.seq(13048)) }, null, intArrayOf(
        10249, 10253, 10266, 10271, 10275, 10281, 10289, 10294, 10299, 10306, 10403, 10404, 10415, 10424, 10425, 10436,
        10445, 10450, 10454, 10508, 10517, 10522, 10529, 10538, 10542, 10849, 10851, 10860, 10868, 10871, 10879, 10888,
        10892, 10905
    )),
    RAPIER({ Animation(Dg.seq(13049)) }, null, intArrayOf(
        10247, 10257, 10260, 10267, 10277, 10284, 10291, 10295, 10305, 10410, 10414, 10418, 10428, 10432, 10440, 10449,
        10453, 10513, 10514, 10521, 10528, 10536, 10545, 10843, 10853, 10857, 10870, 10875, 10878, 10886, 10898, 10903
    )),
    TWO_HANDED_SWORD({ Animation(Dg.seq(13052)) }, null, intArrayOf(
        10248, 10258, 10272, 10283, 10300, 10402, 10413, 10430, 10441, 10451, 10512, 10516, 10533, 10537, 10848, 10852,
        10866, 10876, 10894, 10904
    )),
    MAUL({ Animation(Dg.seq(13055)) }, null, intArrayOf(
        10255, 10265, 10269, 10279, 10293, 10297, 10304, 10409, 10416, 10420, 10427, 10444, 10455, 10519, 10523, 10530,
        10547, 10855, 10859, 10869, 10880, 10890, 10901
    )),
    BATTLEAXE(null, S.BAXE_CRUSH_2497, intArrayOf(
        10252, 10259, 10261, 10268, 10280, 10282, 10292, 10301, 10303, 10401, 10407, 10411, 10422, 10426, 10438, 10443,
        10447, 10457, 10511, 10515, 10527, 10534, 10539, 10543, 10847, 10854, 10858, 10865, 10877, 10889, 10896, 10900
    )),
    WARHAMMER(null, S.WARHAMMER_CRUSH_2567, intArrayOf(
        10250, 10254, 10264, 10273, 10278, 10285, 10296, 10308, 10400, 10405, 10417, 10421, 10429, 10433, 10442, 10446,
        10459, 10510, 10518, 10525, 10532, 10541, 10546, 10844, 10856, 10861, 10864, 10872, 10881, 10891, 10893, 10899
    )),
    DAGGER({ Animation(400) }, S.STABSWORD_STAB_2549, intArrayOf(
        10246, 10256, 10263, 10270, 10274, 10287, 10288, 10298, 10302, 10397, 10398, 10399, 10408, 10412, 10419, 10431,
        10435, 10439, 10452, 10456, 10507, 10520, 10524, 10531, 10535, 10548, 10846, 10850, 10863, 10867, 10874, 10882,
        10884, 10885, 10895, 10902
    )),
    SPEAR({ Animation(428) }, S.STAFF_STAB_2562, intArrayOf(
        10251, 10262, 10276, 10286, 10290, 10307, 10406, 10423, 10434, 10437, 10448, 10458, 10509, 10526, 10540, 10544,
        10845, 10862, 10873, 10883, 10887, 10897
    ));

    /** Its swing, or null to keep the kind's own (npc_configs). */
    val animation: Animation? get() = swing?.invoke()

    companion object {
        private val byNpc: Map<Int, ForgottenWeapon> by lazy { values().flatMap { w -> w.ids601.map { Dg.npc(it) to w } }.toMap() }
        /** The weapon of our npc [id], or null for any but an armed forgotten warrior. */
        fun of(id: Int): ForgottenWeapon? = byNpc[id]
    }
}
