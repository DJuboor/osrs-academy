package content.quest.grimtales

import content.data.skill.SkillingTool
import content.quest.grimtales.GrimTales.Companion.set
import content.quest.grimtales.GrimTales.Companion.stage
import content.quest.grimtales.GrimTales.Companion.vb
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The beanstalk's three moments, played where the player stands with the camera on the mound: the beans shoot up
 * when watered, the potion shrinks the stalk, the axe brings it down. The transcript's boxes, overhead lines and emotes.
 */
class BeanstalkCutscene(player: Player, private val kind: Kind) : Cutscene(player) {
    enum class Kind { GROW, SHRINK, CHOP }

    private fun lx(x: Int) = x - base.x
    private fun ly(y: Int) = y - base.y
    private fun stalk() = getScenery(GrimTales.MOUND)

    override fun setup() { setExit(player.location) }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                face(player, GrimTales.MOUND.transform(1, 1, 0))
                moveCamera(lx(2925), ly(3416), 600)
                rotateCamera(lx(2922), ly(3425), 300)
                dialogueUpdate(if (kind == Kind.CHOP) "You attempt to cut the beanstalk down..." else "You sense something about to happen...")
            }
            1 -> {
                dialogueClose()
                when (kind) {
                    Kind.GROW -> {
                        animate(player, 2293)
                        set(player, GrimTales.VB_STALK, 2)
                        stalk()?.let { animateScenery(player, it, 6497) } // GRIM_BEANSTALK_3X3_GROWING
                        sendGraphics(Graphics(1077), GrimTales.MOUND.transform(1, 1, 0)) // GRIM_BEANSTALK_GROWING_SPOTANIM
                        rotateCamera(lx(2922), ly(3425), 1400, 3)
                    }
                    Kind.SHRINK -> {
                        animate(player, 2293)
                        set(player, GrimTales.VB_STALK, 3)
                        stalk()?.let { animateScenery(player, it, 6499) } // GRIM_BEANSTALK_3X3_SHRINKING
                    }
                    Kind.CHOP -> {
                        sendChat(player, "Timber!")
                        animate(player, SkillingTool.getHatchet(player)?.animation ?: Animation(879))
                    }
                }
                timedUpdate(5)
            }
            2 -> {
                when (kind) {
                    Kind.GROW -> { sendChat(player, "Woah!"); emote(player, Emotes.JUMP_FOR_JOY) }
                    Kind.SHRINK -> { sendChat(player, "Cool!"); emote(player, Emotes.LAUGH) }
                    Kind.CHOP -> {
                        stalk()?.let { animateScenery(player, it, 6500) } // GRIM_1X1_BEANSTALK_COLLAPSING
                        set(player, GrimTales.VB_STALK, 4)
                        set(player, GrimTales.VB_STALK_CUT, 1)
                    }
                }
                timedUpdate(if (kind == Kind.CHOP) 3 else 4)
            }
            3 -> {
                if (kind == Kind.CHOP) { sendChat(player, "Yes!"); emote(player, Emotes.DANCE); timedUpdate(4) }
                else updateStage(4)
            }
            4 -> end(false) {
                when (kind) {
                    Kind.GROW -> GrimTales.setStage(player, GrimTales.STALK_GROWN)
                    Kind.SHRINK -> {}
                    Kind.CHOP -> GrimTales.setStage(player, GrimTales.STALK_CUT)
                }
            }
        }
    }
}

/** Miazrqa takes her pendant and unlocks the door; Rupert finds his armour on the stairs and walks out free. */
class RupertFreedCutscene(player: Player) : Cutscene(player) {
    private fun lx(x: Int) = x - base.x
    private fun ly(y: Int) = y - base.y

    override fun setup() { setExit(player.location) }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> dialogueUpdate("You hand over the pendant.")
            1 -> dialogueUpdate("The princess looks pleased...")
            2 -> {
                dialogueClose()
                moveCamera(lx(2972), ly(3478), 450)
                rotateCamera(lx(2968), ly(3471), 300)
                findLocalNPC(player, GrimTales.MIAZRQA)?.let { face(it, Location.create(2968, 3472, 0)); animate(it, 832) }
                timedUpdate(3)
            }
            3 -> dialogueUpdate("(Sound of heavy footsteps!)")
            4 -> dialogueUpdate(GrimTales.RUPERT_FREE, ChatAnim.AMAZED, "By Saradomin! My armour was on the stairs up there!")
            5 -> dialogueUpdate(GrimTales.RUPERT_FREE, ChatAnim.HAPPY, "That's better!")
            6 -> {
                dialogueClose()
                set(player, GrimTales.VB_BEARD, 4)
                set(player, GrimTales.VB_DWARF_VIS_TOWER, 0)
                set(player, GrimTales.VB_DWARF_VIS, 1)
                set(player, GrimTales.VB_HAVE_PENDANT, 1)
                findLocalNPC(player, GrimTales.RUPERT_GROUND)?.let { sendChat(it, "FREEDOM!") }
                timedUpdate(3)
            }
            7 -> dialogueUpdate(GrimTales.RUPERT_FREE, ChatAnim.HAPPY, "Aha! Sweet freedom! It's good to be alive, old sweet shop! Thank you for freeing me, ${player.username}.")
            8 -> end(false) {
                setAttribute(player, "grimtales:freed-now", true)
                val rupert = findLocalNPC(player, GrimTales.RUPERT_GROUND)
                if (rupert != null) {
                    forceWalk(player, rupert.location.transform(0, -1, 0), "smart")
                    runTask(player, 2) { DialogueLabeller.open(player, RupertFreeDialogue(), rupert) }
                } else openDialogue(player, RupertFreeDialogue(), NPC(GrimTales.RUPERT_FREE))
            }
        }
    }
}

/** The cloud at the top of the beanstalk: each climber's own copy, where Glod waits with the golden goblin. */
object GlodCloud {
    const val REGION = 8534
    const val ATTR_BASE = "grimtales:cloud"
    const val ATTR_GLOD = "grimtales:glod"
    /** Just north of the beanstalk's top: 2139,5520 was inside it, boxed in, with Glod out of reach. */
    val ARRIVE = Location.create(2141, 5524, 3)
    val GLOD_SPAWN = Location.create(2143, 5533, 3)

    fun local(base: Location, real: Location) = base.transform(real.x - 2112, real.y - 5504, real.z)

    /**
     * The quest helper's cloud (puzzle glod): up there, the golden goblin picked up if it lies about, else Glod attacked
     * (named by his id: the copy's tiles are not the map's), else, Glod beaten, back down the beanstalk to Sylas (the
     * map's way out of the copy is not one travel knows); on the ground, null for the step's own action.
     */
    fun move(player: Player): Map<String, Any>? {
        if (player.location.z != 3) return null
        fun at(name: String, l: Location) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
        GroundItemManager.getItems().firstOrNull { it.id == Items.GOLDEN_GOBLIN_11210 && it.location.z == 3 && it.location.withinDistance(player.location, 20) &&
            (!it.isPrivate || it.droppedBy(player)) }?.let { return mapOf("action" to mapOf("option" to "Take"), "target" to at(it.name, it.location)) }
        val glod = getAttribute<NPC?>(player, ATTR_GLOD, null)?.takeIf { it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }
        if (glod != null) return mapOf("action" to mapOf("option" to "Attack"), "target" to at("${glod.name} (${glod.id})", glod.location))
        val here = player.location
        return (-15..15).flatMap { dx -> (-15..15).mapNotNull { dy -> getScenery(here.transform(dx, dy, 0)) } }
            .filter { it.id == GrimTalesListeners.CLOUD_STALK }.minByOrNull { it.location.getDistance(here) }
            ?.let { mapOf("action" to mapOf("option" to "Climb-down"), "target" to at(it.name, it.location)) }
    }

    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        GlodCloudZone().zone.register(getRegionBorders(region.id))
        val base = region.baseLocation
        setAttribute(player, ATTR_BASE, base)
        player.properties.isSafeZone = true
        player.properties.safeRespawn = GrimTales.BESIDE_STALK
        registerLogoutListener(player, "grimtales-cloud") { it.location = GrimTales.BESIDE_STALK }
        teleport(player, local(base, ARRIVE))
        player.musicPlayer.unlock(23) // Fe Fi Fo Fum
        if (vb(player, GrimTales.VB_GIANT_DEAD) == 0) {
            val glod = NPC.create(GrimTales.GLOD, local(base, GLOD_SPAWN))
            glod.isRespawn = false
            glod.isAggressive = true
            glod.init()
            setAttribute(glod, "grimtales:owner", player.username)
            setAttribute(player, ATTR_GLOD, glod)
        } else if (stage(player) == GrimTales.STALK_GROWN && !GrimTales.owns(player, Items.GOLDEN_GOBLIN_11210)) {
            // the goblin left behind after the fight is still where Glod fell
            GroundItemManager.create(Item(Items.GOLDEN_GOBLIN_11210), local(base, GLOD_SPAWN), player)
        }
    }

    fun cleanup(player: Player) {
        getAttribute<NPC?>(player, ATTR_GLOD, null)?.let { if (it.isActive) poofClear(it) }
        removeAttribute(player, ATTR_GLOD)
        removeAttribute(player, ATTR_BASE)
        player.properties.isSafeZone = false
        player.logoutListeners.remove("grimtales-cloud")
    }

    fun leave(player: Player) {
        cleanup(player)
        teleport(player, GrimTales.BESIDE_STALK)
    }
}

/** The cloud: a death up here is safe (the quest's own instance), and leaving it any way tidies Glod away. */
class GlodCloudZone : MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(2112, 5504, 2175, 5567, 3, true))
    override fun getRestrictions() = arrayOf(ZoneRestriction.FOLLOWERS, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON)
    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        if (getAttribute<Location?>(player, GlodCloud.ATTR_BASE, null) != null) GlodCloud.cleanup(player)
    }
}

/**
 * Glod, the cloud giant: calls on the gods once for strength, bellows threats, now and then makes the player flee or
 * charge, smashes their prayers away, and below 75 hitpoints heals himself a little. He drops the golden goblin only
 * for the player on the quest who has none.
 */
class GlodBehavior : NPCBehavior(GrimTales.GLOD) {
    private val TAUNTS = arrayOf("You wouldn't like Glod when Glod angry!", "Glod bash!", "Glod smash!",
        "Stupid clouds make Glod angry!", "Grind your bones!", "Why everyone attack Glod?")

    override fun tick(self: NPC): Boolean {
        val victim = self.properties.combatPulse.getVictim() as? Player ?: return true
        val t = getAttribute(self, "glod:tick", 0) + 1
        setAttribute(self, "glod:tick", t)
        if (!getAttribute(self, "glod:powered", false) && self.skills.lifepoints < self.skills.maximumLifepoints) {
            setAttribute(self, "glod:powered", true)
            sendChat(self, "Gods, give Glod strength!")
            self.skills.setLevel(Skills.ATTACK, (self.skills.getStaticLevel(Skills.ATTACK) * 1.15).toInt())
            self.skills.setLevel(Skills.STRENGTH, (self.skills.getStaticLevel(Skills.STRENGTH) * 1.15).toInt())
            sendMessage(victim, "Glod appears to have more Strength and Attack power than before!")
            return true
        }
        if (self.skills.lifepoints < 75 && t % 10 == 0 && RandomFunction.random(3) == 0) {
            sendChat(self, "Glod not die so easily!")
            self.skills.heal(RandomFunction.random(8, 16))
            sendMessage(victim, "Glod heals himself slightly.")
            return true
        }
        if (t % 16 == 0) {
            when (RandomFunction.random(3)) {
                0 -> {
                    sendChat(self, "Flee, pesky mortal!")
                    sendMessage(victim, "At Glod's cry you are forced to run away!")
                    val dx = Integer.signum(victim.location.x - self.centerLocation.x).let { if (it == 0) 1 else it }
                    val dy = Integer.signum(victim.location.y - self.centerLocation.y)
                    forceWalk(victim, victim.location.transform(dx * 5, dy * 5, 0), "smart")
                }
                1 -> {
                    sendChat(self, "You puny human. Come to Glod!")
                    sendMessage(victim, "You are enraged by Glod's taunts and forced to charge towards him to fight!")
                    forceWalk(victim, self.location, "smart")
                }
                else -> {
                    animate(self, 6524) // GRIM_GIANT_TAUNT
                    sendChat(self, "GLOD SMASH!")
                    val pts = victim.skills.prayerPoints
                    victim.skills.decrementPrayerPoints(pts * 0.02 + 20)
                    victim.prayer.reset()
                    sendMessage(victim, "Your prayer is drained by Glod's attack!")
                }
            }
        } else if (t % 8 == 0 && RandomFunction.random(2) == 0) {
            sendChat(self, TAUNTS.random())
        }
        return true
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player
        val wants = player != null && stage(player) == GrimTales.STALK_GROWN && !GrimTales.owns(player, Items.GOLDEN_GOBLIN_11210)
        drops.removeIf { it.id == Items.GOLDEN_GOBLIN_11210 }
        if (wants) drops.add(Item(Items.GOLDEN_GOBLIN_11210))
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        set(player, GrimTales.VB_GIANT_DEAD, 1)
    }
}

/**
 * Experiment No.2 under the witch's manhole: it fights in melee close up and, from range, throws the shrunk ogleroot
 * it holds, which often lands at the player's feet.
 */
class ExperimentNo2Behavior : NPCBehavior(GrimTales.EXPERIMENT) {
    override fun tick(self: NPC): Boolean {
        val victim = self.properties.combatPulse.getVictim() as? Player ?: return true
        val t = getAttribute(self, "exp2:tick", 0) + 1
        setAttribute(self, "exp2:tick", t)
        if (t % 5 != 0 || victim.location.withinDistance(self.location, 2)) return true
        animate(self, 6514) // GRIM_EXPERIMENT_NO2_PROJ_ATTACK
        spawnProjectile(self, victim, 1078)
        val where = victim.location
        runTask(self, 2) {
            impact(victim, RandomFunction.random(0, 12))
            if (RandomFunction.random(3) != 0) GroundItemManager.create(Item(Items.SHRUNK_OGLEROOT_11205), where, victim)
        }
        return true
    }
}
