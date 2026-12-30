package core.game.worldevents.holiday.christmas.randoms

import core.api.*
import core.game.interaction.QueueStrength
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.world.map.path.Pathfinder
import core.game.world.update.flag.context.Graphics
import core.game.worldevents.holiday.HolidayRandomEventNPC
import core.tools.minutesToTicks
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

class JackFrostHolidayRandomNPC : HolidayRandomEventNPC(NPCs.JACK_FROST_8517) {
    override val comes get() = false // academy

    override fun init() {
        ticksLeft = minutesToTicks(1)
        spawnLocation = getPathableRandomLocalCoordinate(player, 3, player.location) // academy: with no free tile, the player's: he stands nowhere yet
        super.init()
    }

    override fun tick() {
        if (getWorldTicks() % 5 == 0) {
            if (this.location.withinDistance(player.location, 1) || this.location.getDistance(player.location).toInt() > 3) {
                val path = Pathfinder.find(this, getPathableRandomLocalCoordinate(this, 3, player.location))
                path.walk(this)
            } else {
                throwSnowball()
            }
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        sendMessage(player, "He does not seem interested in talking.")
    }

    override fun follow() {
    }

    private var snowballLeft = false

    /** academy: with the holiday seasons on, one of his snowballs stays whole, once a visit: the Snowman asks for one,
     *  and only the snow globe, a rare, makes them. */
    private fun leaveSnowball() {
        if (snowballLeft || !content.event.holiday.Seasons.on || inInventory(player, Items.SNOWBALL_11951)) return
        if (!addItem(player, Items.SNOWBALL_11951)) return
        snowballLeft = true
        sendMessage(player, "You catch one of Jack Frost's snowballs. Perhaps someone from the Land of Snow would like it.")
    }

    private fun throwSnowball() {
        queueScript(this, 0, QueueStrength.SOFT) { stage: Int ->
            when (stage) {
                0 -> {
                    face(this, player)
                    visualize(this, 7530, -1)
                    return@queueScript delayScript(this, 1)
                }
                1 -> {
                    Projectile.create(this, player, 861, 30, 10).send()
                    return@queueScript delayScript(this, this.location.getDistance(player.location).toInt())
                }
                2 -> {
                    player.graphics(Graphics(1282))
                    playGlobalAudio(player.location, Sounds.GUBLINCH_SNOWBALL_3295)
                    leaveSnowball()
                    return@queueScript stopExecuting(this)
                }
                else -> return@queueScript stopExecuting(this)
            }
        }
    }
}