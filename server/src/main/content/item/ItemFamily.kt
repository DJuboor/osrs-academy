package content.item

import content.boss.zulrah.ZulrahItems
import content.boss.early.Cowbell
import content.boss.early.EarlyBosses
import content.boss.early.MilkBucket
import content.item.BarrowsEquipment
import content.item.CrystalEquipmentRegister
import core.game.global.Skillcape
import content.skill.skillcapes.MaxCape
import content.skill.slayer.SlayerHelmetRing
import content.skill.slayer.SlayerItems
import org.rs09.consts.Items

/**
 * Items that are one item in different variants: a recolour, a trim, or something fitted into it changes the obj id but
 * not what the player owns. The bank's placeholders (BankContainer.deposit) and bank presets (content.interfaces.BankPresets)
 * treat a family as one item, so a recoloured Max cape fills its placeholder and loads where the old colour was saved.
 * Families: every Max cape colour and the Fire max cape in each; every Max hood; a skillcape and its trimmed one; the Slayer
 * helmet, (e), (charged) and (ring); the Skilling master's cape and its trimmed one; the looting bag open and closed; a Barrows piece's degrade states
 * (repaired, 100, 75, 50, 25 and broken) and the crystal bow's and shield's charges (new, full, 9/10 .. 1/10), each ranked
 * from the least worn so presets take the best one owned; Zulrah's blowpipe, trident and each serpentine helm, the
 * dragonfire shield, Bryophyta's staff, the bottomless milk bucket and the cowbell amulet, charged and empty (the charged one first). The client's AcademyBankPresets.family mirrors every family.
 */
object ItemFamily {
    private const val SKILLING_MASTER_CAPE = 14702

    /** A degrading family's members by wear: 0 the least worn. Unranked families' members are all 0. */
    private val RANK = HashMap<Int, Int>()

    private val ROOT: Map<Int, Int> = HashMap<Int, Int>().apply {
        fun degrading(states: List<Int>) = states.forEachIndexed { i, id -> put(id, states[0]); RANK[id] = i }
        MaxCape.CAPES.forEach { put(it, MaxCape.CAPE) }
        MaxCape.HOODS.forEach { put(it, MaxCape.HOOD) }
        Skillcape.SKILLCAPES.forEach { put(it + 1, it) } // the trimmed cape is the untrimmed one's next obj
        (SlayerItems.HELMETS + SlayerHelmetRing.HELM).forEach { put(it, SlayerItems.HELMETS[0]) }
        put(SKILLING_MASTER_CAPE + 1, SKILLING_MASTER_CAPE)
        put(content.system.CollectorItems.LOOTING_BAG_OPEN, content.system.CollectorItems.LOOTING_BAG) // open or closed, one bag
        // the ring of kinship is another obj for each class it is set to (a placeholder of one is every one's)
        content.minigame.dungeoneering.KinshipClasses.Kin.values().forEach { put(it.ring, content.minigame.dungeoneering.KinshipClasses.PLAIN) }
        BarrowsEquipment.getAllEquipmentSets().forEach { degrading(it.toList()) }
        degrading(listOf(ZulrahItems.BLOWPIPE, ZulrahItems.BLOWPIPE_EMPTY))
        degrading(listOf(ZulrahItems.TRIDENT, ZulrahItems.TRIDENT_UNCHARGED))
        ZulrahItems.CHARGED_HELMS.zip(ZulrahItems.UNCHARGED_HELMS).forEach { (charged, empty) -> degrading(listOf(charged, empty)) }
        degrading(listOf(Items.DRAGONFIRE_SHIELD_11283, Items.DRAGONFIRE_SHIELD_11284))
        degrading(listOf(EarlyBosses.STAFF, EarlyBosses.STAFF_UNCHARGED))
        degrading(listOf(MilkBucket.FILLED, MilkBucket.EMPTY))
        degrading(listOf(Cowbell.CHARGED, Cowbell.EMPTY))
        CrystalEquipmentRegister().run { listOf(bow, shield) }.forEach { degrading(it.dropLast(1)) } // less the crystal seed
    }

    /** The id standing for [id]'s family: its own if it has none. */
    @JvmStatic
    fun of(id: Int): Int = ROOT[id] ?: id

    /** How worn [id] is within its family: 0 the least (and for any item of an unranked family). */
    @JvmStatic
    fun rank(id: Int): Int = RANK[id] ?: 0

    @JvmStatic
    fun same(a: Int, b: Int): Boolean = of(a) == of(b)
}
