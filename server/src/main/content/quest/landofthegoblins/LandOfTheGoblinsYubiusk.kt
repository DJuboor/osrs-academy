package content.quest.landofthegoblins

import content.data.Quests
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.GRUBFOOT
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.OLDAK
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.PORTAL
import content.quest.landofthegoblins.LandOfTheGoblins.Companion.ZANIK
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics

/**
 * Grubfoot's dream, and the visit to Yu'biusk: through the portal with Oldak and Zanik, the warning as the portal
 * weakens, the strange box that takes Zanik, and the way home. Lines are the RS transcript's.
 */
object LotgYubiusk {
    private const val ATTR_OLDAK = "lotg:yubiusk-oldak"
    const val ATTR_WARNED = "lotg:yubiusk-warned"

    fun dream(player: Player, zanik: NPC) {
        lock(player, 2)
        DialogueLabeller.open(player, GrubfootDreamDialogue(), zanik)
    }

    fun arrive(player: Player) {
        if (LandOfTheGoblins.stage(player) != PORTAL) return
        teleport(player, LandOfTheGoblins.YUBIUSK_ARRIVAL, TeleportManager.TeleportType.INSTANT)
        runTask(player, 2) {
            val oldak = NPC.create(OLDAK, LandOfTheGoblins.YUBIUSK_ARRIVAL.transform(1, 1, 0))
            oldak.isRespawn = false
            oldak.isWalks = false
            oldak.init()
            setAttribute(player, ATTR_OLDAK, oldak)
            registerLogoutListener(player, ATTR_OLDAK) { p -> leave(p) }
            LotgCompanion.summon(player, ZANIK)
            DialogueLabeller.open(player, ArrivalDialogue(), oldak)
        }
    }

    /** Close to the box: Oldak calls out that the portal is closing. */
    fun warn(player: Player) {
        if (getAttribute(player, ATTR_WARNED, false)) return
        setAttribute(player, ATTR_WARNED, true)
        val oldak = getAttribute<NPC?>(player, ATTR_OLDAK, null) ?: return
        DialogueLabeller.open(player, WarningDialogue(), oldak)
    }

    fun openBox(player: Player) {
        val zanik = LotgCompanion.of(player, ZANIK)
        if (zanik == null) {
            sendMessage(player, "You can't shift the lid on your own.")
            return
        }
        DialogueLabeller.open(player, BoxDialogue(), zanik)
    }

    fun leave(player: Player) {
        getAttribute<NPC?>(player, ATTR_OLDAK, null)?.clear()
        removeAttribute(player, ATTR_OLDAK)
        removeAttribute(player, ATTR_WARNED)
        LotgCompanion.dismiss(player, ZANIK)
    }

    class GrubfootDreamDialogue : DialogueLabeller() {
        override fun addConversation() {
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I have dream of far-off land. It like no land I ever see, but somehow I know it.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "It cool and wet. Ground is soft, big plants everywhere, red water bubbling.")
            npc(ChatAnim.HAPPY, GRUBFOOT, "I see goblins, many goblins. Goblins of all tribes, but they not fight. They have no weapons. They live in peace.")
            npc(ChatAnim.HAPPY, GRUBFOOT, "Then I see Chosen Commander. She stand at entrance to new land. She show way in. She lead all goblins on long journey to new land.")
            npc(ChatAnim.NEUTRAL, GRUBFOOT, "I never see land before. I see it only in dream. But somehow I know what it is. It Yu'biusk, Land of the Goblins.")
            exec { player, npc ->
                setAttribute(player, "lotg:after-dream", true)
                closeDialogue(player)
                DialogueLabeller.open(player, ZanikLabDialogue(), npc)
            }
        }
    }

    class ArrivalDialogue : DialogueLabeller() {
        override fun addConversation() {
            npc(ChatAnim.WORRIED, OLDAK, "Something must have gone wrong. This isn't what Grubfoot described.")
            npc(ChatAnim.NEUTRAL, ZANIK, "No, this is the place. I can sense it.")
            npc(ChatAnim.WORRIED, OLDAK, "But it's so barren. What happened here?")
            npc(ChatAnim.SAD, ZANIK, "The Big High War God happened.")
            npc(ChatAnim.ASKING, ZANIK, "${player!!.username}, how long ago did the goblins come from Yu'biusk?")
            player("The high priests didn't know exactly. Thousands of years.")
            npc(ChatAnim.SAD, ZANIK, "That vision that Grubfoot had – it was of Yu'biusk thousands of years ago.")
            npc(ChatAnim.SAD, ZANIK, "This is what happens when the god of war has his way with a place for thousands of years.")
            npc(ChatAnim.NEUTRAL, OLDAK, "You two should explore. See if you can find any more information. I'll stay here and shout if the portal starts to close.")
        }
    }

    class WarningDialogue : DialogueLabeller() {
        override fun addConversation() {
            npc(ChatAnim.WORRIED, OLDAK, "Zanik! ${player!!.username}! The portal is starting to close! You don't have much longer!")
            npc(ChatAnim.ASKING, ZANIK, "What's that? Quickly, ${player!!.username}, we can look at it before the portal closes.")
        }
    }

    class BoxDialogue : DialogueLabeller() {
        override fun addConversation() {
            npc(ChatAnim.WORRIED, ZANIK, "Help me get this open, ${player!!.username}! There's something important in here, I'm sure of it!")
            exec { player, _ -> player.faceLocation(LandOfTheGoblins.STRANGE_BOX); animate(player, 2572) }   // academy: the push; animation guessed
            line("You and Zanik push at the strange box's lid.")
            npc(ChatAnim.WORRIED, ZANIK, "What's happening?")
            npc(ChatAnim.WORRIED, ZANIK, "${player!!.username}!")
            exec { player, npc -> visualize(npc, Animation(-1), Graphics(1284)); runTask(player, 1) { LotgCompanion.dismiss(player, ZANIK) } }   // academy: the white light; gfx guessed
            npc(ChatAnim.WORRIED, OLDAK, "The portal is closing! You've got to get back NOW!")
            exec { player, _ -> leave(player); teleport(player, LandOfTheGoblins.FUNGUS_RING.transform(1, -1, 0)) }
            npc(ChatAnim.WORRIED, OLDAK, "${player!!.username}! What happened? Where's Zanik?")
            player(ChatAnim.WORRIED, "I don't know! She just vanished!")
            npc(ChatAnim.SAD, OLDAK, "There is no time to find her. The portal will close any second.")
            line("You and Oldak leave Yu'biusk.")
            player(ChatAnim.ANGRY, "We've got to get back there. We've got to rescue Zanik!")
            npc(ChatAnim.SAD, OLDAK, "There's no way to rescue her, ${player!!.username}. I'm sorry.")
            npc(ChatAnim.SAD, OLDAK, "When the portal closed, it was as if the fungus ring was becoming resistant to my machine. Opening the portal again now would take more power than there is in the whole of Dorgesh-Kaan.")
            npc(ChatAnim.SAD, OLDAK, "If you can find some other way to use the fairy rings, maybe you could look for Zanik. But even then you might not be able to find her.")
            npc(ChatAnim.SAD, OLDAK, "Whatever's happened to Zanik, wherever she is...she's on her own.")
            exec { player, _ -> if (!isQuestComplete(player, Quests.LAND_OF_THE_GOBLINS)) finishQuest(player, Quests.LAND_OF_THE_GOBLINS) }
        }
    }
}

/** Yu'biusk, plane 1: Oldak's warning as the player nears the strange box; leaving ends the visit. */
class YubiuskArea : core.api.MapArea {
    companion object { val YUBIUSK = ZoneBorders(2176, 4224, 2239, 4287, 1) }
    override fun defineAreaBorders() = arrayOf(YUBIUSK)
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (LandOfTheGoblins.stage(player) == PORTAL && location.withinDistance(LandOfTheGoblins.STRANGE_BOX, 10)) LotgYubiusk.warn(player)
    }
    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player && LandOfTheGoblins.stage(entity) == PORTAL) LotgYubiusk.leave(entity)
    }
}
