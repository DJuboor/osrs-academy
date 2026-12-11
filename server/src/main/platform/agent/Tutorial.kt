package platform.agent

import content.area.tutisland.*
import core.api.closeOverlay
import core.api.getAttribute
import core.api.setAttribute
import core.api.setVarbit
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items

/**
 * Takes an agent's new account off Tutorial Island, as the magic tutor's "Yes, I'm ready" does
 * (TutorialMagicTutorDialogueFile, label leave:yes): tutorial complete, the starter pack and bank, Lumbridge. Agents
 * and alts start where the world is (a bank and a town nearby), as LostCity's did; a human's new account still gets
 * the island, because only the agent layer's login calls this.
 */
object Tutorial {
    private val STARTER_PACK = arrayOf(
        Item(Items.BRONZE_AXE_1351), Item(Items.TINDERBOX_590), Item(Items.SMALL_FISHING_NET_303), Item(Items.SHRIMPS_315),
        Item(Items.BUCKET_1925), Item(Items.EMPTY_POT_1931), Item(Items.BREAD_2309), Item(Items.BRONZE_PICKAXE_1265),
        Item(Items.BRONZE_DAGGER_1205), Item(Items.BRONZE_SWORD_1277), Item(Items.WOODEN_SHIELD_1171), Item(Items.SHORTBOW_841),
        Item(Items.BRONZE_ARROW_882, 25), Item(Items.AIR_RUNE_556, 25), Item(Items.MIND_RUNE_558, 15), Item(Items.WATER_RUNE_555, 6),
        Item(Items.EARTH_RUNE_557, 4), Item(Items.BODY_RUNE_559, 2),
    )
    private val STARTER_BANK = arrayOf(Item(Items.COINS_995, 25))
    val LUMBRIDGE: Location = Location.create(3233, 3230, 0)

    fun done(p: Player): Boolean = getAttribute(p, "tutorial:complete", false)

    fun skip(p: Player) {
        if (done(p)) return
        setAttribute(p, "/save:tutorial:complete", true)
        setAttribute(p, "/save:tutorial:stage", 73)
        setVarbit(p, 3756, 0)
        setVarp(p, 281, 1000, true)
        closeOverlay(p)
        p.interfaceManager.closeChatbox()
        p.setAttribute("char-design:accepted", true) // the designer refuses to close until accepted: its default look is kept
        p.interfaceManager.close()
        p.inventory.clear()
        p.bank.clear()
        p.equipment.clear()
        p.interfaceManager.restoreTabs()
        p.interfaceManager.setViewedTab(3)
        p.inventory.add(*STARTER_PACK)
        p.bank.add(*STARTER_BANK)
        platform.scaling.StartingCoins.grant(p) // academy: the starting_coins dial, banked once the tutorial's own bank reset is done (before it, the reset wiped them)
        content.quest.QuestsComplete.complete(p) // academy: the quests_complete dial, as the tutorial ends
        content.system.MusicUnlocks.login(p) // academy: the automatic tracks, held back on the island
        p.interfaceManager.openInfoBars() // the run orb, if skipped before the run step showed it
        TutorialStage.removeHintIcon(p)
        p.unhook(TutorialKillReceiver)
        p.unhook(TutorialFireReceiver)
        p.unhook(TutorialResourceReceiver)
        p.unhook(TutorialUseWithReceiver)
        p.unhook(TutorialInteractionReceiver)
        p.unhook(TutorialButtonReceiver)
        p.unhook(TutorialDialogPreserver)
        p.unlock()
        p.properties.teleportLocation = LUMBRIDGE
    }
}
