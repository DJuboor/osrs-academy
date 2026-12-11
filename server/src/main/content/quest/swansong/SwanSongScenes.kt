package content.quest.swansong

import content.quest.swansong.SwanSong.Companion.BATTLE
import content.quest.swansong.SwanSong.Companion.ENTERED
import content.quest.swansong.SwanSong.Companion.QUEEN
import content.quest.swansong.SwanSong.Companion.QUEEN_DEAD
import content.quest.swansong.SwanSong.Companion.READY
import content.quest.swansong.SwanSong.Companion.TROLLS_BEATEN
import content.quest.swansong.SwanSong.Companion.VB_TROLLS
import content.quest.swansong.SwanSong.Companion.WOM_AT_COLONY
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Swan Song's set pieces: Herman's legend of the Wise Old Man, the troll ambush at the Colony's tunnel (the Wise Old Man
 * casting Saradomin Strike until his runes run out, then throwing stones), the trolls that come for the player while
 * fishing, the final battle (skeletal magi from the bone seeds, the Sea Troll General, the Queen's spell that fells the
 * Wise Old Man) and the Queen herself.
 */
object SwanSongScenes {
    const val AMBUSH_TROLL = 3840
    val FISHING_TROLLS = intArrayOf(3841, 3842, 3843)
    const val QUEEN_ID = 3847
    const val WOM_COMA = 3839
    const val SKELETON_MAGE = 3844
    const val BATTLE_TROLL = 3845
    const val GENERAL = 3846

    // Animations and graphics (sea troll set 3983-3988 and the Queen's 3989-3993 are the cache's own for those NPCs)
    const val TROLL_EMERGE = 3983
    const val SARA_STRIKE_ANIM = 811
    val SARA_STRIKE_GFX = Graphics(76, 0)
    const val THROW_ANIM = 385
    const val TELEPORT_ANIM = 714
    val TELEPORT_GFX = Graphics(308, 100)
    const val GENERAL_ATTACK = 3979
    const val GENERAL_DEATH = 3981
    const val WOM_KNOCKED = 3974
    val WOM_KNOCKED_GFX = Graphics(663)
    const val WATER_WAVE_PROJ = 162
    val WATER_WAVE_HIT = Graphics(163, 96)

    val AMBUSH_ZONE = ZoneBorders(2336, 3653, 2352, 3662)
    val COLONY = ZoneBorders(2304, 3648, 2367, 3711)
    val QUEEN_SPAWN: Location = Location.create(2347, 3704, 0)
    val FACING_QUEEN: Location = Location.create(2349, 3701, 0)
    val WOM_COMA_SPOT: Location = Location.create(2345, 3700, 0)
    val INSIDE_GATE: Location = Location.create(2343, 3665, 0)
    const val COLONY_REGION = 9273

    // ---- the ambush --------------------------------------------------------------------------------------------

    class Ambush(val player: Player, val wom: NPC, val trolls: MutableList<NPC>, var casts: Int = 10)
    private val ambushes = HashMap<String, Ambush>()

    fun inAmbush(player: Player) = ambushes.containsKey(player.username)

    fun ambushAfterCrawl(player: Player) {
        if (inAmbush(player)) return
        runTask(player, 7) { if (SwanSong.stage(player) == READY && inBorders(player, AMBUSH_ZONE)) startAmbush(player) }
    }

    private fun startAmbush(player: Player) {
        val wom = NPC.create(SwanSongDialogues.WOM_FIGHTING, player.location.transform(1, 0, 0))
        wom.isRespawn = false
        wom.isWalks = false
        wom.init()
        sendChat(wom, "Wait - I think something's coming!")
        sendNPCDialogue(player, SwanSongDialogues.WOM_FIGHTING, "Wait - I think something's coming!", FacialExpression.WORRIED)
        val trolls = ArrayList<NPC>()
        val ambush = Ambush(player, wom, trolls)
        ambushes[player.username] = ambush
        for (i in 0 until 8) {
            val tile = getPathableRandomLocalCoordinate(player, 6, Location.create(2344, 3658, 0))
            val troll = NPC.create(AMBUSH_TROLL, tile)
            troll.isRespawn = false
            troll.init()
            animate(troll, TROLL_EMERGE)
            trolls.add(troll)
            runTask(troll, 2) { if (troll.isActive) troll.attack(player) }
        }
        GameWorld.Pulser.submit(object : Pulse(4) {
            override fun pulse(): Boolean {
                if (!player.isActive || !inBorders(player, AMBUSH_ZONE) || SwanSong.stage(player) != READY) { endAmbush(player); return true }
                val target = ambush.trolls.firstOrNull { it.isActive && it.skills.lifepoints > 0 } ?: return false
                wom.face(target)
                if (ambush.casts > 0) {
                    ambush.casts--
                    animate(wom, SARA_STRIKE_ANIM)
                    target.graphics(SARA_STRIKE_GFX)
                    impact(target, RandomFunction.random(46))
                    if (ambush.casts == 0) sendChat(wom, "Blast - I'm out of runes!")
                } else {
                    animate(wom, THROW_ANIM)
                    impact(target, RandomFunction.random(3))
                }
                return false
            }
        })
    }

    /** Blood, air and fire runes used on the Wise Old Man in the fight: one more Saradomin Strike per cast's worth. */
    fun runesForWom(player: Player): Boolean {
        val ambush = ambushes[player.username] ?: return false
        if (removeItemsIfPlayerHasEnough(player, Item(Items.BLOOD_RUNE_565, 2), Item(Items.FIRE_RUNE_554, 2), Item(Items.AIR_RUNE_556, 4))) {
            ambush.casts++
            return true
        }
        return false
    }

    fun trollDied(npc: NPC, killer: Entity) {
        val ambush = ambushes.values.firstOrNull { npc in it.trolls } ?: return
        produceGroundItem(ambush.player, Items.BONES_526, 1, npc.location)
        if (ambush.trolls.none { it.isActive && it != npc }) {
            val player = ambush.player
            sendChat(player, "Got them all!")
            SwanSong.setStage(player, TROLLS_BEATEN)
            runTask(player, 3) { endAmbush(player) }
            awaitEntry(player)
        }
    }

    /** Through the Colony gate after the ambush: the Wise Old Man sends the player to Herman and teleports away. */
    fun awaitEntry(player: Player) {
        GameWorld.Pulser.submit(object : Pulse(2) {
            override fun pulse(): Boolean {
                if (!player.isActive || SwanSong.stage(player) != TROLLS_BEATEN) return true
                if (player.location.y < 3663 || !inBorders(player, COLONY)) return false
                SwanSong.setStage(player, ENTERED)
                sendNPCDialogue(player, SwanSongDialogues.WOM_TALK, "Please go and tell Herman I'm here. Someone's sure to know where to find him.")
                sendGraphics(TELEPORT_GFX, player.location.transform(1, -1, 0))
                return true
            }
        })
    }

    private fun endAmbush(player: Player) {
        val ambush = ambushes.remove(player.username) ?: return
        ambush.trolls.filter { it.isActive }.forEach { it.clear() }
        if (ambush.wom.isActive) ambush.wom.clear()
    }

    // ---- fishing -------------------------------------------------------------------------------------------------

    private val fishingTrolls = HashMap<String, NPC>()

    fun fishingTrollAlive(player: Player) = fishingTrolls[player.username]?.let { it.isActive && it.skills.lifepoints > 0 } ?: false

    /** After the [caught]th fresh monkfish: a sea troll on the first, a bigger one on the third, an even bigger on the fourth. */
    fun afterCatch(player: Player, caught: Int) {
        val index = when (caught) { 1 -> 0; 3 -> 1; 4 -> 2; else -> return }
        if (SwanSong.vb(player, VB_TROLLS) > index) return
        SwanSong.setVb(player, VB_TROLLS, index + 1)
        sendMessage(player, when (index) {
            0 -> "Your activity attracts a sea troll!"
            1 -> "Your activity attracts a bigger sea troll!"
            else -> "Your activity attracts an even bigger sea troll!"
        })
        val troll = NPC.create(FISHING_TROLLS[index], getPathableRandomLocalCoordinate(player, 2, player.location))
        troll.isRespawn = false
        troll.setAttribute("swansong:owner", player)
        troll.init()
        animate(troll, TROLL_EMERGE)
        fishingTrolls[player.username] = troll
        runTask(troll, 2) { if (troll.isActive) troll.attack(player) }
    }

    fun fishingTrollDied(npc: NPC) {
        val owner = fishingTrolls.entries.firstOrNull { it.value == npc } ?: return
        fishingTrolls.remove(owner.key)
        val player = npc.getAttribute<Player>("swansong:owner") ?: return
        produceGroundItem(player, if (npc.id == FISHING_TROLLS[0]) Items.BONES_526 else Items.BIG_BONES_532, 1, npc.location)
    }

    // ---- small moments -----------------------------------------------------------------------------------------

    fun womLeavesDraynor(player: Player, npc: NPC) {
        lock(player, 3)
        visualize(npc, TELEPORT_ANIM, TELEPORT_GFX)
        runTask(player, 3) { SwanSong.setStage(player, WOM_AT_COLONY) }
    }

    fun womTeleportsIn(player: Player) {
        sendGraphics(TELEPORT_GFX, Location.create(2355, 3680, 0))
    }

    fun womTeleportsHome(player: Player) {
        val wom = findLocalNPC(player, SwanSongDialogues.WOM_TALK)
        if (wom != null) visualize(wom, TELEPORT_ANIM, TELEPORT_GFX) else sendGraphics(TELEPORT_GFX, Location.create(2355, 3680, 0))
    }

    fun maligniusTeleport(player: Player, npc: NPC) {
        animate(npc, SARA_STRIKE_ANIM)
        teleport(player, INSIDE_GATE, TeleportManager.TeleportType.NORMAL)
    }

    fun row(player: Player, to: Location) {
        lock(player, 4)
        runTask(player, 2) { teleport(player, to) }
    }

    // ---- the Queen -------------------------------------------------------------------------------------------------

    private val queens = HashMap<String, NPC>()

    fun toQueen(player: Player) {
        SwanSong.setStage(player, QUEEN)
        teleport(player, FACING_QUEEN)
        val alive = queens[player.username]
        if (alive == null || !alive.isActive || alive.skills.lifepoints <= 0) {
            val queen = NPC.create(QUEEN_ID, QUEEN_SPAWN, Direction.SOUTH)
            queen.isRespawn = false
            queen.isWalks = false
            queen.setAttribute("swansong:owner", player)
            queen.init()
            queen.locks.lockMovement(Int.MAX_VALUE)
            queens[player.username] = queen
            val wom = NPC.create(WOM_COMA, WOM_COMA_SPOT)
            wom.isRespawn = false
            wom.isWalks = false
            wom.init()
            queen.setAttribute("swansong:wom", wom)
            runTask(queen, 2) { if (queen.isActive) queen.attack(player) }
            GameWorld.Pulser.submit(object : Pulse(5) {
                override fun pulse(): Boolean {
                    if (!queen.isActive || queen.skills.lifepoints <= 0) { if (wom.isActive) wom.clear(); return true }
                    if (!player.isActive || !inBorders(player, COLONY)) { queen.clear(); if (wom.isActive) wom.clear(); queens.remove(player.username); return true }
                    return false
                }
            })
        }
    }

    fun queenDied(npc: NPC) {
        val player = npc.getAttribute<Player>("swansong:owner") ?: return
        queens.remove(player.username)
        npc.getAttribute<NPC>("swansong:wom")?.let { if (it.isActive) it.clear() }
        if (SwanSong.stage(player) == QUEEN) {
            SwanSong.setStage(player, QUEEN_DEAD)
            sendPlayerDialogue(player, "Now I've killed that THING, Herman's sure to reward me!", FacialExpression.HAPPY)
        }
    }

    // ---- cutscenes -------------------------------------------------------------------------------------------------

    fun legend(player: Player) = LegendCutscene(player).start()
    fun finalBattle(player: Player) {
        SwanSong.setStage(player, BATTLE)
        BattleCutscene(player).start()
    }

    /** Herman's tale: the Wise Old Man against an ogre shaman, the drunken dwarf, the Shaikahan, the Kalphite Queen and Dad. */
    class LegendCutscene(player: Player) : Cutscene(player) {
        private val wom get() = getNPC(SwanSongDialogues.WOM_FIGHTING)!!
        private fun foe(id: Int) = getNPC(id)

        override fun setup() {
            setExit(player.location.transform(0, 0, 0))
            loadRegion(COLONY_REGION)
        }

        private fun scene(foeId: Int) {
            clearNPCs()
            addNPC(SwanSongDialogues.WOM_FIGHTING, 40, 9, Direction.NORTH)
            addNPC(foeId, 40, 12, Direction.SOUTH)
            moveCamera(36, 4, 400)
            rotateCamera(40, 11)
        }

        private fun strike(foeId: Int) {
            animate(wom, SARA_STRIKE_ANIM)
            foe(foeId)?.graphics(SARA_STRIKE_GFX)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(6) }
                1 -> { teleport(player, 30, 2); scene(OGRE_SHAMAN); timedUpdate(1) }
                2 -> { fadeFromBlack(); timedUpdate(4) }
                3 -> { strike(OGRE_SHAMAN); sendChat(wom, "Take THAT!"); timedUpdate(3) }
                4 -> { foe(OGRE_SHAMAN)?.let { sendChat(it, "Ssssss!") }; timedUpdate(3) }
                5 -> { fadeToBlack(); timedUpdate(5) }
                6 -> { scene(DRUNK_DWARF); fadeFromBlack(); timedUpdate(4) }
                7 -> { foe(DRUNK_DWARF)?.let { sendChat(it, "'Ello matey!") }; timedUpdate(3) }
                8 -> { foe(DRUNK_DWARF)?.let { sendChat(it, "Don't ignore your mate!") }; timedUpdate(3) }
                9 -> { foe(DRUNK_DWARF)?.let { sendChat(it, "Hey, matey!") }; timedUpdate(3) }
                10 -> { sendChat(wom, "I AM NOT YOUR MATE!"); strike(DRUNK_DWARF); timedUpdate(3) }
                11 -> { fadeToBlack(); timedUpdate(5) }
                12 -> { scene(SHAIKAHAN); fadeFromBlack(); timedUpdate(4) }
                13 -> { sendChat(wom, "Aaah!"); timedUpdate(2) }
                14 -> { foe(SHAIKAHAN)?.let { sendChat(it, "RAAAaaarrgh!") }; strike(SHAIKAHAN); timedUpdate(3) }
                15 -> { sendChat(wom, "Lie still, and trouble us no more."); timedUpdate(3) }
                16 -> { fadeToBlack(); timedUpdate(5) }
                17 -> { scene(KALPHITE_QUEEN); fadeFromBlack(); timedUpdate(4) }
                18 -> { sendChat(wom, "Avaunt, foul fiend!."); strike(KALPHITE_QUEEN); timedUpdate(3) }
                19 -> { foe(KALPHITE_QUEEN)?.let { animate(it, 6241) }; sendChat(wom, "Oh deary me..."); timedUpdate(3) }
                20 -> { fadeToBlack(); timedUpdate(5) }
                21 -> { scene(DAD); fadeFromBlack(); timedUpdate(4) }
                22 -> { strike(DAD); timedUpdate(2) }
                23 -> {
                    foe(DAD)?.let { animate(it, 284) }
                    animate(wom, WOM_KNOCKED)
                    moveCamera(40, 8, 250, 10)
                    shakeCamera(CameraShakeType.TRUCK, 0, 8, 128, 4)
                    timedUpdate(3)
                }
                24 -> end { SwanSongDialogues.afterLegend(player) }
            }
        }

        companion object {
            const val OGRE_SHAMAN = 2417
            const val DRUNK_DWARF = 3837
            const val SHAIKAHAN = 1173
            const val KALPHITE_QUEEN = 3835
            const val DAD = 1125
        }
    }

    /** The bone seeds open on the north shore: skeletal magi against the sea trolls, the General, and the Queen's spell. */
    class BattleCutscene(player: Player) : Cutscene(player) {
        private val wom get() = getNPC(SwanSongDialogues.WOM_FIGHTING)!!

        override fun setup() {
            setExit(FACING_QUEEN)
            loadRegion(COLONY_REGION)
            addNPC(SwanSongDialogues.WOM_FIGHTING, 42, 50, Direction.NORTH)
            for (x in intArrayOf(36, 39, 45, 48)) addNPC(SKELETON_MAGE, x, 51, Direction.NORTH)
            for (x in intArrayOf(37, 41, 44, 47)) addNPC(BATTLE_TROLL, x, 56, Direction.SOUTH)
        }

        override fun runStage(stage: Int) {
            when (stage) {
                0 -> { fadeToBlack(); timedUpdate(6) }
                1 -> { teleport(player, 43, 49); moveCamera(43, 40, 600); rotateCamera(43, 54); timedUpdate(1) }
                2 -> { fadeFromBlack(); animate(player, 827); timedUpdate(3) }
                3 -> {
                    getNPCs(BATTLE_TROLL).forEach { animate(it, TROLL_EMERGE) }
                    getNPCs(SKELETON_MAGE).forEach { animate(it, SARA_STRIKE_ANIM) }
                    timedUpdate(4)
                }
                4 -> {
                    val mages = getNPCs(SKELETON_MAGE); val trolls = getNPCs(BATTLE_TROLL)
                    mages.forEachIndexed { i, m -> trolls.getOrNull(i)?.let { t -> animate(m, SARA_STRIKE_ANIM); spawnProjectile(m, t, WATER_WAVE_PROJ); animate(t, 3985) } }
                    timedUpdate(4)
                }
                5 -> { getNPCs(BATTLE_TROLL).forEach { animate(it, 3988) }; timedUpdate(4) }
                6 -> { getNPCs(BATTLE_TROLL).forEach { it.clear() }; playerDialogueUpdate(FacialExpression.HAPPY, "The trolls are dead!") }
                7 -> dialogueUpdate(SwanSongDialogues.WOM_FIGHTING, FacialExpression.NEUTRAL, "They weren't very tough.")
                8 -> { dialogueClose(); addNPC(GENERAL, 42, 57, Direction.SOUTH); getNPC(GENERAL)?.let { animate(it, TROLL_EMERGE) }; rotateCamera(43, 56); timedUpdate(4) }
                9 -> playerDialogueUpdate(FacialExpression.SCARED, "Oh... dear...")
                10 -> dialogueUpdate(SwanSongDialogues.WOM_FIGHTING, FacialExpression.NEUTRAL, "Leave this to me...")
                11 -> { dialogueClose(); move(wom, 42, 54); timedUpdate(3) }
                12 -> { getNPC(GENERAL)?.let { animate(it, GENERAL_ATTACK) }; move(wom, 41, 54); timedUpdate(2) }
                13 -> { getNPC(GENERAL)?.let { animate(it, GENERAL_ATTACK) }; move(wom, 43, 54); timedUpdate(2) }
                14 -> { animate(wom, SARA_STRIKE_ANIM); getNPC(GENERAL)?.graphics(SARA_STRIKE_GFX); timedUpdate(2) }
                15 -> { getNPC(GENERAL)?.let { animate(it, GENERAL_DEATH) }; timedUpdate(4) }
                16 -> { getNPC(GENERAL)?.clear(); dialogueUpdate(SwanSongDialogues.WOM_FIGHTING, FacialExpression.HAPPY, "Aahh, that was fun.") }
                17 -> playerDialogueUpdate(FacialExpression.ASKING, "How did you do that?")
                18 -> dialogueUpdate(SwanSongDialogues.WOM_FIGHTING, FacialExpression.HAPPY, "Talent, my dear.")
                19 -> {
                    dialogueClose()
                    addNPC(QUEEN_ID, 43, 56, Direction.SOUTH)
                    getNPC(QUEEN_ID)?.let { animate(it, 3990); spawnProjectile(it, wom, WATER_WAVE_PROJ) }
                    timedUpdate(2)
                }
                20 -> {
                    wom.graphics(WATER_WAVE_HIT)
                    impact(wom, 254)
                    animate(wom, WOM_KNOCKED)
                    wom.graphics(WOM_KNOCKED_GFX)
                    shakeCamera(CameraShakeType.TRUCK, 0, 6, 128, 4)
                    timedUpdate(4)
                }
                21 -> { resetCamera(); dialogueUpdate(WOM_COMA, FacialExpression.SAD, "I... can't... move... ${player.username}, you must fight this for me...") }
                22 -> end { toQueen(player) }
            }
        }
    }

    // ---- the NPCs ------------------------------------------------------------------------------------------------

    class AmbushTrollBehavior : NPCBehavior(AMBUSH_TROLL, *FISHING_TROLLS) {
        override fun onDeathFinished(self: NPC, killer: Entity) {
            if (self.id == AMBUSH_TROLL) trollDied(self, killer) else fishingTrollDied(self)
        }
    }

    /** The Queen cannot move. Water Wave at range and a heavy melee blow up close; a protection prayer at range drains
     *  prayer instead. */
    class QueenBehavior : NPCBehavior(QUEEN_ID) {
        private val handler = MultiSwingHandler(
            true,
            SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(3991, Priority.HIGH)),
            SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(3990, Priority.HIGH), null, WATER_WAVE_HIT,
                Projectile.create(null as Entity?, null, WATER_WAVE_PROJ, 60, 36, 50, 55, 16, 64)))

        override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = handler

        override fun canSelectTarget(self: NPC, target: Entity): Boolean =
            self.getAttribute<Player>("swansong:owner")?.let { it == target } ?: true

        override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
            val owner = self.getAttribute<Player>("swansong:owner") ?: return true
            if (attacker is Player && attacker != owner) {
                if (shouldSendMessage) sendMessage(attacker, "She is busy with someone else.")
                return false
            }
            return true
        }

        override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
            if (victim !is Player || state.style != CombatStyle.MAGIC || victim.location.getDistance(self.centerLocation) <= 3.5) return
            val pr = victim.prayer
            if (pr.get(PrayerType.PROTECT_FROM_MAGIC) || pr.get(PrayerType.PROTECT_FROM_MELEE) || pr.get(PrayerType.PROTECT_FROM_MISSILES)) {
                victim.skills.decrementPrayerPoints(RandomFunction.random(5, 15).toDouble())
                sendMessage(victim, "The Queen's spell drains your prayer.")
            }
        }

        override fun onDeathFinished(self: NPC, killer: Entity) = queenDied(self)
    }
}
