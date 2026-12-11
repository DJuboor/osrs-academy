package platform.scaling

import content.data.Quests
import content.area.barcrawl.BarcrawlManager
import content.quest.barbariantraining.BarbarianTraining
import core.api.LoginListener
import core.api.addItemOrBank
import core.api.getAttribute
import core.api.getVarp
import core.api.isQuestComplete
import core.api.runTask
import core.api.setAttribute
import core.api.setVarp
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * Errands: with the preset's skip_errands on, miniquests that only unlock something count as done
 * for every character at login: Alfred Grimhand's Barcrawl (the Barbarian Outpost course), Enter the Abyss (the Abyss,
 * with the small pouch; its XP is not given), the Mage Arena's duel with Kolodion (the god cape and staff are still
 * chosen at the statues and the Chamber Guardian), and Barbarian Training (spear and hasta once Tai Bwo Wannai Trio is
 * done, as Otto asks). Each can still be played; nothing is taken back if the dial goes off.
 */
class Errands : LoginListener {
    // login listeners run before the save is read, so this waits for it
    override fun login(player: Player) {
        if (Preset.dials["skip_errands"] != true || player.isArtificial) return
        runTask(player, 2) { complete(player) }
    }

    fun complete(player: Player) {
        // Alfred Grimhand's Barcrawl: ten bars and not started, as the Outpost gates check
        BarcrawlManager.getInstance(player).let { bc -> for (i in bc.bars.indices) bc.bars[i] = true; bc.setStarted(false) }
        // Enter the Abyss: the Zamorak mage's stage 4, once Rune Mysteries opens him
        if (isQuestComplete(player, Quests.RUNE_MYSTERIES) && getVarp(player, ABYSS_VARP) < 4) {
            setVarp(player, ABYSS_VARP, 4, true)
            addItemOrBank(player, Items.SMALL_POUCH_5509)
        }
        // the Mage Arena: Kolodion beaten
        player.savedData.activityData.let { if (it.kolodionStage < 2) it.setKolodionStage(2) }
        // Barbarian Training: each part done (3)
        val spear = isQuestComplete(player, Quests.TAI_BWO_WANNAI_TRIO)
        for (key in TRAININGS + if (spear) SPEAR else emptyList())
            if (getAttribute(player, key, 0) < 3) setAttribute(player, key, 3)
    }

    companion object {
        const val ABYSS_VARP = 492
        private val TRAININGS = listOf(BarbarianTraining.attributeRod, BarbarianTraining.attributeFist, BarbarianTraining.attributeHerblore,
            BarbarianTraining.attributeBowFire, BarbarianTraining.attributePyreShip)
        private val SPEAR = listOf(BarbarianTraining.attributeSpear, BarbarianTraining.attributeHasta)
    }
}
