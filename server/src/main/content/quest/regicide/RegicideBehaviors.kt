package content.quest.regicide

import core.api.*
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The creatures of Regicide: the rabbits of Isafdar (the catapult guard's dinner), the Tyras guard who ambushes you
 * at the forest's edge, and the scene NPCs nobody can fight. Their talk is in RegicideDialogues.
 */

/** Isafdar's rabbits have no drop table in this config; the catapult guard wants one cooked. */
class IsafdarRabbitBehavior : NPCBehavior(NPCs.RABBIT_1404, NPCs.RABBIT_1192, NPCs.RABBIT_1193, NPCs.RABBIT_1194) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        drops.add(Item(Items.BONES_526))
        drops.add(Item(Items.RAW_RABBIT_3226))
    }
}

/** Idris, Morvran, Essyllt and Arianwyn appear only in the scripted scenes and can't be fought. */
class SceneElfBehavior : NPCBehavior(NPCs.IDRIS_1186, NPCs.MORVRAN_1188, NPCs.ESSYLLT_1187, NPCs.ARIANWYN_1202) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && shouldSendMessage) sendMessage(attacker, "The elf is too quick for you.")
        return false
    }
}

/**
 * The scripted scenes: temporary NPCs spawned around one player and cleared when the scene ends. The elves at the cave
 * (Idris shot by Morvran and Essyllt) and Arianwyn in Ardougne. Their lines are DialogueLabellers in RegicideDialogues.
 */
object RegicideScenes {
    private const val ATTR_SCENE = "reg:scene-npcs"
    private const val ARROW_PROJECTILE = 15   // a plain arrow
    private const val DEATH = 836

    val CAVE_EXIT = Location(2312, 3217, 0)
    val IDRIS = Location(2309, 3219, 0)
    val MORVRAN = Location(2305, 3222, 0)
    val ESSYLLT = Location(2305, 3215, 0)

    private fun spawn(player: Player, id: Int, loc: Location): NPC {
        val npc = NPC.create(id, loc)
        npc.isRespawn = false
        npc.isWalks = false
        npc.init()
        npc.face(player)
        @Suppress("UNCHECKED_CAST")
        val list = getAttribute<ArrayList<NPC>?>(player, ATTR_SCENE, null) ?: ArrayList<NPC>().also { setAttribute(player, ATTR_SCENE, it) }
        list.add(npc)
        return npc
    }

    fun clear(player: Player) {
        @Suppress("UNCHECKED_CAST")
        getAttribute<ArrayList<NPC>?>(player, ATTR_SCENE, null)?.forEach { if (it.isActive) it.clear() }
        removeAttribute(player, ATTR_SCENE)
    }

    /** Outside the cave: Idris stops you, and Iorwerth's archers stop her. */
    fun elvesAtTheCave(player: Player) {
        clear(player)
        lock(player, 6)
        val idris = spawn(player, NPCs.IDRIS_1186, IDRIS)
        runTask(player, 2) { openDialogue(player, ElvesAtTheCaveDialogue(), idris) }
    }

    /** Two arrows out of the trees; Idris falls, and the archers step out. */
    fun shootIdris(player: Player) {
        val idris = getAttribute<ArrayList<NPC>?>(player, ATTR_SCENE, null)?.firstOrNull { it.id == NPCs.IDRIS_1186 } ?: return
        val morvran = spawn(player, NPCs.MORVRAN_1188, MORVRAN)
        val essyllt = spawn(player, NPCs.ESSYLLT_1187, ESSYLLT)
        morvran.face(idris); essyllt.face(idris)
        spawnProjectile(morvran, idris, ARROW_PROJECTILE)
        spawnProjectile(essyllt, idris, ARROW_PROJECTILE)
        sendMessage(player, "Two arrows fly out of the trees and strike the elf.")
        runTask(player, 2) {
            idris.animate(core.game.world.update.flag.context.Animation(DEATH))
            runTask(player, 3) { if (idris.isActive) idris.clear(); morvran.face(player); essyllt.face(player) }
        }
    }

    /** Arianwyn steps out beside you with the letter in your pack. */
    fun arianwyn(player: Player, near: Location) {
        clear(player)
        val spot = (listOf(Location(1, 0, 0), Location(-1, 0, 0), Location(0, 1, 0), Location(0, -1, 0)).map { near.transform(it) }
            .firstOrNull { RegionManager.isTeleportPermitted(it) && it != player.location }) ?: near
        val elf = spawn(player, NPCs.ARIANWYN_1202, spot)
        sendMessage(player, "An elf steps out in front of you.")
        openDialogue(player, ArianwynDialogue(), elf)
    }
}

/** The Tyras guard who ambushes you where the tracks reach the camp; dead, he lets you through for good. */
class AmbushGuardBehavior : NPCBehavior(NPCs.TYRAS_GUARD_1203) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (!self.getAttribute(ATTR_AMBUSHER, false)) return   // the camp's own guards
        setAttribute(player, Regicide.ATTR_AMBUSH, true)
        sendMessage(player, "The guard falls. The way to the camp is clear.")
    }

    companion object {
        const val ATTR_AMBUSHER = "reg:ambusher"

        /** Spawns the guard beside [player] once, shouting as he comes; he leaves when he dies or after a while unfought. */
        fun ambush(player: Player, at: Location) {
            if (getAttribute(player, Regicide.ATTR_AMBUSH, false) || getAttribute(player, "reg:ambush-live", false)) return
            val guard = NPC.create(NPCs.TYRAS_GUARD_1203, at)
            guard.isRespawn = false
            guard.setAttribute(ATTR_AMBUSHER, true)
            guard.init()
            setAttribute(player, "reg:ambush-live", true)
            sendChat(guard, "I see you making friends with that elf, traitor!")
            guard.attack(player)
            runWorldTask(200) { removeAttribute(player, "reg:ambush-live"); if (guard.isActive && !guard.inCombat()) guard.clear() }
            runTask(player, 1) { if (RandomFunction.random(2) == 0) guard.face(player) }
        }
    }
}

