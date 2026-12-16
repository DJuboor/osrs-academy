package content.skill.skillcapes

import core.game.node.entity.impl.Animator
import core.game.node.entity.player.Player
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import content.skill.SkillingItems
import content.minigame.dungeoneering.Dg

/**
 * The Skillcape emote for the academy's capes (Emotes.SKILLCAPE): 530 has none for them. Every Max cape plays [MONTAGE],
 * a few skillcape emotes in turn for [STEP] ticks each (about 7 s), as OSRS's is a montage of skill animations; the
 * Skilling master's cape plays the Woodcutting cape's; the Questing cape (content.minigame.questing.QuestingItems, a teal
 * recolour of the quest point cape's models) the quest point cape's, graphic 816 in its own colours.
 */
object CapeEmote {
    /** (graphic, animation) as Emotes.SKILLCAPE_INFO has them: Attack, Magic, Fishing and Agility. */
    val MONTAGE = listOf(823 to 4959, 813 to 4939, 819 to 4951, 830 to 4977)
    const val STEP = 3
    private val WOODCUTTING = 822 to 4957
    /** The quest point cape's row of Emotes.SKILLCAPE_INFO. */
    private val QUEST_POINT = 816 to 4945

    /** Plays [capeId]'s emote, false when it isn't one of the academy's capes. */
    @JvmStatic
    fun play(player: Player, capeId: Int): Boolean {
        when {
            MaxCape.isCape(capeId) -> montage(player)
            capeId == SkillingItems.CAPE || capeId == SkillingItems.CAPE_TRIMMED -> emote(player, WOODCUTTING, Animation.create(WOODCUTTING.second).duration)
            capeId == content.minigame.questing.QuestingItems.CAPE -> emote(player, QUEST_POINT, Animation.create(QUEST_POINT.second).duration)
            capeId == DgCapes.CAPE || capeId == DgCapes.CAPE_T -> DgCapes.cape(player)
            capeId == DgCapes.MASTER -> DgCapes.master(player)
            else -> return false
        }
        return true
    }

    private fun emote(player: Player, emote: Pair<Int, Int>, lock: Int) {
        player.animator.animate(Animation(emote.second), Graphics(emote.first))
        player.locks.lock("emote", lock)
        player.locks.lock(lock)
    }

    private fun montage(player: Player) {
        emote(player, MONTAGE[0], MONTAGE.size * STEP)
        GameWorld.Pulser.submit(object : Pulse(STEP, player) {
            var next = 1
            override fun pulse(): Boolean {
                if (next == MONTAGE.size) {
                    player.animator.animate(Animator.RESET_A)
                    return true
                }
                player.animator.animate(Animation(MONTAGE[next].second), Graphics(MONTAGE[next++].first))
                return false
            }
        })
    }
}

/**
 * The Dungeoneering capes' Skillcape emotes (601's and 634's seqs, spots and the three forms' npcs, Rs601.kt's CAPE_SEQS;
 * their order and timing from a fan server's emote table, read for ids only). The 99 cape: its opening, then the wearer
 * becomes one of the three forms (melee, mage, ranger) at random for five ticks. The master cape: the wearer becomes
 * the ranger, the mage, then the warrior, each with its own move and the spots it throws before him, and the cape's
 * flourish to end. The master cape's smoke is particles, which 530's client has none of.
 */
object DgCapes {
    val CAPE get() = content.minigame.dungeoneering.KinshipListeners.CAPE
    val CAPE_T get() = content.minigame.dungeoneering.KinshipListeners.CAPE_T
    const val MASTER = content.minigame.dungeoneering.KinshipListeners.MASTER_CAPE
    /** 601's forms: "Dungeoneering skillcape (melee)", "(mage)", "(ranger)", and each one's seq in the 99 cape's emote. */
    private val FORMS = listOf(11227 to 13192, 11228 to 13193, 11229 to 13194)

    private fun form(p: Player, id601: Int) { p.appearance.transformNPC(if (id601 < 0) -1 else Dg.npc(id601)); p.appearance.sync() }

    fun cape(p: Player) {
        val (npc, seq) = FORMS.random()
        p.lock(9); p.locks.lock("emote", 9)
        p.animator.animate(Animation(Dg.seq(13190)), Graphics(Dg.spot(2442)))
        GameWorld.Pulser.submit(object : Pulse(1, p) {
            var step = 0
            override fun pulse(): Boolean {
                when (++step) {
                    1 -> { form(p, npc); p.animator.animate(Animation(Dg.seq(seq))) }
                    6 -> form(p, -1)
                    8 -> { p.unlock(); return true }
                }
                return false
            }
        })
    }

    fun master(p: Player) {
        val front = p.location.transform(0, -1, 0)
        p.faceLocation(front)
        p.lock(11); p.locks.lock("emote", 11)
        GameWorld.Pulser.submit(object : Pulse(1, p) {
            var step = 0
            override fun pulse(): Boolean {
                val at = p.location
                when (++step) {
                    1 -> { form(p, 11229); p.animator.animate(Animation(Dg.seq(14608)))
                        core.api.spawnProjectile(at, at.transform(0, -1, 0), Dg.spot(2781), 30, 30, 6, 20, 1)
                        Graphics.send(Graphics(Dg.spot(2777)), at.transform(0, -1, 0)) }
                    3 -> { form(p, 11228); p.animator.animate(Animation(Dg.seq(14609)), Graphics(Dg.spot(2782)))
                        Graphics.send(Graphics(Dg.spot(2778)), at.transform(1, -1, 0)) }
                    5 -> { form(p, 11227); p.animator.animate(Animation(Dg.seq(14610), 15))
                        Graphics.send(Graphics(Dg.spot(2779)), at.transform(0, -1, 0)); Graphics.send(Graphics(Dg.spot(2780)), at.transform(0, 1, 0)) }
                    9 -> p.graphics(Graphics(Dg.spot(2442)))
                    10 -> { form(p, -1); p.unlock(); return true }
                }
                return false
            }
        })
    }
}
