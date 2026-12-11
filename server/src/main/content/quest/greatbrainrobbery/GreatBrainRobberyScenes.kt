package content.quest.greatbrainrobbery

import content.quest.greatbrainrobbery.GreatBrainRobbery.Companion as Q
import core.api.*
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import java.util.ArrayList

/** A cutscene told as a list of steps; each step shows one line (or waits) and the next runs on continue. */
abstract class StepScene(player: Player) : Cutscene(player) {
    abstract val steps: List<StepScene.() -> Unit>
    override fun runStage(stage: Int) {
        if (stage < steps.size) steps[stage].invoke(this) else finish()
    }
    open fun finish() = end(false) { clearNPCs() }
    fun npcSays(id: Int, text: String, face: FacialExpression = FacialExpression.NEUTRAL) = dialogueUpdate(id, face, text)
    fun playerSays(text: String, face: FacialExpression = FacialExpression.NEUTRAL) = playerDialogueUpdate(face, text)
    fun box(text: String) = dialogueUpdate(text)
    fun local(loc: Location) = Pair(loc.x - base.x, loc.y - base.y)
}

/** After Rufus agrees: the player ponders where to get cats, and Elfinlocks walks by with her clockwork cat. */
class CatsCutscene(player: Player) : StepScene(player) {
    private val at = player.location
    override fun setup() {
        val (x, y) = local(at)
        addNPC(ELFINLOCKS, x - 5, y - 2, Direction.EAST)
        addNPC(CLOCKWORK_CAT, x - 6, y - 2, Direction.EAST)
    }
    override val steps: List<StepScene.() -> Unit> = listOf(
        { playerSays("Well, at least I got him to agree to ship the crate for me.", FacialExpression.THINKING) },
        { playerSays("I suppose in the meantime I'll set the crate up in Fenkenstrain's tower where he can get to it.", FacialExpression.THINKING) },
        { playerSays("All I have to do now is get a load of cats from somewhere...", FacialExpression.THINKING) },
        {
            val (x, y) = local(at)
            getNPC(ELFINLOCKS)?.let { move(it, x + 5, y - 2); sendChat(it, "Keep up, cat!") }
            getNPC(CLOCKWORK_CAT)?.let { move(it, x + 4, y - 2); runTask(it, 2) { sendChat(it, "Click, whirr!") } }
            timedUpdate(5)
        },
        { playerSays("Of course! I'll make some fake cats from wood and fur!", FacialExpression.AMAZED) },
        { playerSays("With a little help from the Ring of Charos, he'll never know the difference.") },
        { playerSays("It's just crazy enough to work...", FacialExpression.LAUGH) },
        { sendItemDialogue(player, BrainItems.WOODEN_CAT, "You can now craft wooden cats in the workshop of a player-owned house! Note: this need not be your own house."); player.dialogueInterpreter.addAction { _, _ -> incrementStage() } },
    )
    companion object { const val ELFINLOCKS = 5604; const val CLOCKWORK_CAT = 5605 }
}

/** The wolf whistle by the filled crate: Rufus inspects the 'cats' and hands over the shipping order. */
class WhistleCutscene(player: Player) : StepScene(player) {
    override fun setup() {
        val (x, y) = local(GreatBrainRobberyListeners.CRATE_TILE)
        addNPC(RUFUS, x - 1, y - 1, Direction.NORTH_EAST, 2)
        getNPC(RUFUS)?.isInvisible = true
    }
    override val steps: List<StepScene.() -> Unit> = listOf(
        { player.animate(Animation(5863)); playAudio(player, 1156); playerSays("Okay, Doctor, time to get in the crate.") },
        { Q.setVb(player, Q.VB_CRATE, 5); playerSays("Let's hope this works...") },
        { fadeToBlack(); timedUpdate(3) },
        { getNPC(RUFUS)?.isInvisible = false; fadeFromBlack(); timedUpdate(2) },
        { npcSays(RUFUS_HEAD, "Well, frrriend, I take it you have-", FacialExpression.WEREWOLF_HAPPY) },
        { box("Rufus pauses and looks around in shock.") },
        { npcSays(RUFUS_HEAD, "What are you doing herrre of all places? Don't you smell that weedy human, Fenkenstrrrain?", FacialExpression.WEREWOLF_SUSPICIOUS) },
        { playerSays("Well yeah, but this was the only place I could think of to store the cats.") },
        { npcSays(RUFUS_HEAD, "Well, I know I wouldn't want anyone to find out I had a habit like yourrrs, but still...", FacialExpression.WEREWOLF_NEUTRAL) },
        { npcSays(RUFUS_HEAD, "I take it this is the crrrate?", FacialExpression.WEREWOLF_NEUTRAL) },
        { playerSays("That it is!") },
        { getNPC(RUFUS)?.animate(Animation(857)); npcSays(RUFUS_HEAD, "You know, they look verrry still...", FacialExpression.WEREWOLF_THINKING) },
        { playerSays("They must be pining.") },
        { npcSays(RUFUS_HEAD, "Pining?", FacialExpression.WEREWOLF_SUSPICIOUS) },
        { playerSays("Yes. Pining.") },
        { npcSays(RUFUS_HEAD, "Seems rrreasonable. Is that why they arrren't making any noise?", FacialExpression.WEREWOLF_THINKING) },
        { box("Box of cats: Err...meow?") },
        { playerSays("See, they made a noise.") },
        { npcSays(RUFUS_HEAD, "You know, I think therrre might be...", FacialExpression.WEREWOLF_SUSPICIOUS) },
        { playerSays("Nothing wrong whatsoever.") },
        { npcSays(RUFUS_HEAD, "...nothing wrrrrong whatsoever!", FacialExpression.WEREWOLF_HAPPY) },
        { box("Box of cats: Meow?") },
        { playerSays("I think the meowing point has been more than made.", FacialExpression.ANNOYED) },
        {
            removeItem(player, Item(BrainItems.WOLF_WHISTLE))
            addItemOrDrop(player, BrainItems.SHIPPING_ORDER)
            npcSays(RUFUS_HEAD, "Herrre is the shipping orderrr. Just paste it to send that crrrate on its way!", FacialExpression.WEREWOLF_HAPPY)
        },
        { npcSays(RUFUS_HEAD, "Although I'd prefer it if you took yourrr cat habit elsewherrre in futurrre. You understand, rrright?", FacialExpression.WEREWOLF_NEUTRAL) },
        { playerSays("I don't, but I'll promise you this is the last time I do this.") },
        { npcSays(RUFUS_HEAD, "That's good. You should rrreally kick the habit beforrre it gets too late.", FacialExpression.WEREWOLF_NEUTRAL) },
        { npcSays(RUFUS_HEAD, "See you laterrr, frrriend!", FacialExpression.WEREWOLF_HAPPY) },
        { playerSays("Yeah, Rufus, see you around!") },
        { getNPC(RUFUS)?.isInvisible = true; box("Fenkenstrain in a box: Has he gone?") },
        { playerSays("Yes, he's gone.") },
        { box("Fenkenstrain in a box: I liked the part where he asked you to keep your cat habit to yourself.") },
        { playerSays("Bear in mind I can still post you to Canifis if I choose!", FacialExpression.ANGRY) },
        { playerSays("Gah...let's get this over with...", FacialExpression.ANNOYED) },
    )
    companion object { const val RUFUS = 5612 }
}

/** The operation, replaced by a kitten playing with a ball of string (interface 514, brain_cat_overlay). */
class OperationCutscene(player: Player) : StepScene(player) {
    override fun setup() {}
    override val steps: List<StepScene.() -> Unit> = listOf(
        { box("...") },
        { fadeToBlack(); timedUpdate(3) },
        { player.interfaceManager.openOverlay(Component(CAT_OVERLAY)); fadeFromBlack(); playAudio(player, 339); timedUpdate(10) },
        { box("The previous scene was replaced with a picture of a kitten and some soothing music. We now return you to the adventure in progress.") },
        {
            player.interfaceManager.closeOverlay()
            Q.setVb(player, Q.VB_OPERATION, 1)
            Q.setVb(player, Q.VB_MONKS, 1)
            Q.setStage(player, Q.OPERATED)
            playerSays("I don't want my eyes anymore!", FacialExpression.DISGUSTED)
        },
        { npcSays(FENK_HEAD, "Pah, you have no stomach for science.") },
        { playerSays("I think I'm going to be sick...", FacialExpression.DISGUSTED) },
        { npcSays(FENK_HEAD, "Well, if you are, do it in a bucket. This is a sterile environment, after all.") },
        { playerSays("But, but, it fell on the floor!", FacialExpression.EXTREMELY_SHOCKED) },
        { npcSays(FENK_HEAD, "Only a little, and the sawdust scraped right off with that cheese grater.") },
        { npcSays(FENK_HEAD, "Now, why not follow them upstairs while I clean up.") },
        { npcSays(FENK_HEAD, "I'm sure as soon as their headaches fade, they will want to talk to you.") },
    )
    companion object { const val CAT_OVERLAY = 514 }
}

/**
 * The fight with Mi-Gor's Barrelchest, in the player's own copy of the island (region 15148) so the monastery stays as
 * every other player sees it: Mi-Gor waits to be confronted, the Barrelchest breaks out of the secret room, Mi-Gor
 * leaves and it attacks. Leaving and coming back finds it alone and no longer interested (the 2009 safespot), and a
 * death here is a safe one: the monks drag the player back to the granary.
 */
object BarrelchestFight {
    const val REGION = 15148
    const val BARRELCHEST = 5666
    const val BRAIN_BATTLE = 239
    const val ATTR = "brain:fight"
    val ORIGIN: Location = Location.create(3776, 2816, 0)

    class Fight(val region: DynamicRegion) {
        var migor: NPC? = null
        var barrelchest: NPC? = null
        fun copy(x: Int, y: Int) = region.baseLocation.transform(x - ORIGIN.x, y - ORIGIN.y, 0)
    }

    private var zoneConfigured = false

    fun current(player: Player): Fight? = getAttribute<Fight?>(player, ATTR, null)
    fun inFight(player: Player) = current(player) != null

    fun enter(player: Player) {
        leave(player, false)
        if (!zoneConfigured) { ZoneBuilder.configure(FightZone); zoneConfigured = true }
        val region = DynamicRegion.create(REGION)
        region.setMusicId(BRAIN_BATTLE)
        FightZone.registerRegion(region.id)
        val fight = Fight(region)
        setAttribute(player, ATTR, fight)
        registerLogoutListener(player, ATTR) { p -> leave(p, false); p.location = GreatBrainRobberyListeners.OUTSIDE_DOOR }
        teleport(player, fight.copy(3806, 2844))
        player.musicPlayer.unlock(BRAIN_BATTLE, true)
        if (Q.vb(player, Q.VB_WALLBREAKER) == 0) {
            Q.setVb(player, Q.VB_SECRET_WALL, 0)
            fight.migor = NPC(MIGOR, fight.copy(3815, 2844)).also { it.isWalks = false; it.isRespawn = false; it.init() }
        } else {
            // it broke out before: alone in the monastery, it pays the returning player no attention until struck
            Q.setVb(player, Q.VB_SECRET_WALL, 2)
            fight.barrelchest = spawnBarrelchest(player, fight, passive = true)
        }
    }

    fun leave(player: Player, toDoor: Boolean = true) {
        val fight = current(player)
        if (fight != null) {
            removeAttribute(player, ATTR)
            clearLogoutListener(player, ATTR)
            fight.migor?.let { if (it.isActive) it.clear() }
            fight.barrelchest?.let { if (it.isActive) it.clear() }
        }
        if (toDoor) teleport(player, GreatBrainRobberyListeners.OUTSIDE_DOOR)
    }

    private fun spawnBarrelchest(player: Player, fight: Fight, passive: Boolean): NPC {
        val npc = NPC(BARRELCHEST, fight.copy(3813, 2843))
        npc.isRespawn = false
        setAttribute(npc, OWNER, player)
        if (passive) setAttribute(npc, PASSIVE, true)
        npc.init()
        return npc
    }

    /** The wall of the secret room breaks and the Barrelchest climbs out behind Mi-Gor. */
    fun rise(player: Player) {
        val fight = current(player) ?: return
        Q.setVb(player, Q.VB_SECRET_WALL, 1)
        val npc = spawnBarrelchest(player, fight, passive = true)
        fight.barrelchest = npc
        npc.animate(Animation(WALL_BREAKER))
        runTask(player, 2) { Q.setVb(player, Q.VB_SECRET_WALL, 2) }
    }

    /** "And now I will take my leave." Mi-Gor teleports away and the Barrelchest strikes. */
    fun unleash(player: Player) {
        val fight = current(player) ?: return
        fight.migor?.let { migor ->
            sendChat(migor, "*Wheeze* And now I will take my leave.")
            runTask(migor, 2) { migor.graphics(Graphics(TELEPORT_GFX)); runTask(migor, 2) { if (migor.isActive) migor.clear() } }
        }
        val npc = fight.barrelchest ?: return
        removeAttribute(npc, PASSIVE)
        npc.attack(player)
    }

    fun killed(player: Player, npc: NPC) {
        GroundItemManager.create(Item(BrainItems.BROKEN_ANCHOR), npc.location, player)
        if (Q.stage(player) < Q.BARRELCHEST_DEAD) Q.setStage(player, Q.BARRELCHEST_DEAD)
        sendItemDialogue(player, BrainItems.BROKEN_ANCHOR, "The Barrelchest has dropped its anchor! If you could get it fixed, then it would make a formidable weapon...")
    }

    const val MIGOR_ID = MIGOR
    const val OWNER = "brain:owner"
    const val PASSIVE = "brain:passive"
    const val WALL_BREAKER = 5896
    const val TELEPORT_GFX = 1576 // the 'teleport other' spotanim, standing in for Mi-Gor's departure (no own spotanim in the cache)

    object FightZone : MapZone("barrelchest fight", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player) == null) return false
            BarrelchestFight.leave(player, false)
            player.fullRestore()
            player.properties.teleportLocation = Q.HARMONY_ARRIVE
            sendMessage(player, "The monks drag you back to the granary. You have lost nothing.")
            return true
        }
        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            if (!logout) runTask(player, 1) { val f = current(player); if (f != null && player.location.regionId != f.region.id) BarrelchestFight.leave(player, false) }
            return true
        }
    }
}

/** The Barrelchest: anchor swings, the ground-shaking slam when it cannot reach, and prayer and Defence drained. */
class BarrelchestBehavior : NPCBehavior(BarrelchestFight.BARRELCHEST) {
    private val stuck = HashMap<NPC, Int>()

    override fun onCreation(self: NPC) {
        self.properties.attackAnimation = Animation(ATTACK)
        self.properties.defenceAnimation = Animation(DEFEND)
        self.properties.deathAnimation = Animation(DEATH)
        self.skills.setStaticLevel(Skills.HITPOINTS, 134)
        self.skills.setLevel(Skills.HITPOINTS, 134)
    }

    private fun owner(self: NPC): Player? = getAttribute<Player?>(self, BarrelchestFight.OWNER, null)

    override fun canSelectTarget(self: NPC, target: Entity) = target == owner(self) && !getAttribute(self, BarrelchestFight.PASSIVE, false)

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = owner(self) ?: return true
        if (attacker != owner) return false
        removeAttribute(self, BarrelchestFight.PASSIVE)
        return true
    }

    override fun tick(self: NPC): Boolean {
        val target = owner(self) ?: return true
        if (getAttribute(self, BarrelchestFight.PASSIVE, false) || !self.properties.combatPulse.isAttacking) { stuck.remove(self); return true }
        val adjacent = target.location.z == self.location.z && touching(self, target.location)
        val n = if (adjacent) 0 else (stuck[self] ?: 0) + 1
        stuck[self] = n
        if (n >= 4 && !self.locks.isMovementLocked) { slam(self, target); stuck[self] = 0 }
        return true
    }

    /** It slams its anchor into the ground: up to 25 damage wherever the player stands in reach of the shock, and prayers off. */
    private fun slam(self: NPC, target: Player) {
        self.animate(Animation(SPECIAL))
        self.locks.lockMovement(3)
        runTask(self, 2) {
            if (!self.isActive || target.location.getDistance(self.location) > 12) return@runTask
            impact(target, RandomFunction.random(0, 25))
            target.prayer.reset()
        }
    }

    private fun touching(self: NPC, loc: Location): Boolean {
        val size = self.size()
        val sx = self.location.x; val sy = self.location.y
        val dx = if (loc.x < sx) sx - loc.x else if (loc.x >= sx + size) loc.x - (sx + size - 1) else 0
        val dy = if (loc.y < sy) sy - loc.y else if (loc.y >= sy + size) loc.y - (sy + size - 1) else 0
        return dx <= 1 && dy <= 1 && !(dx == 1 && dy == 1)
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        if (state.estimatedHit <= 0) return
        // 2009: "Prayer (and also Defence) drains faster than usual during the fight, and Barrelchest will turn your Prayers off"
        player.skills.decrementPrayerPoints(1.0 + state.estimatedHit / 10)
        if (player.skills.getLevel(Skills.DEFENCE) > 1) player.skills.updateLevel(Skills.DEFENCE, -1)
        if (RandomFunction.random(4) == 0) player.prayer.reset()
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        stuck.remove(self)
        val player = owner(self) ?: (killer as? Player) ?: return
        BarrelchestFight.killed(player, self)
    }

    companion object {
        const val ATTACK = 5894
        const val SPECIAL = 5895
        const val DEFEND = 5897
        const val DEATH = 5898
    }
}

/** Sorebones carry the surgical tools: each kill drops one kind of what the doctor still needs. */
class SorebonesBehavior : NPCBehavior(5627, 5628) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player ?: return
        BrainItems.toolDrop(player)?.let { drops.add(it) }
    }
}
