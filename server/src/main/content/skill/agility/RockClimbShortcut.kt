package content.skill.agility

import core.game.node.scenery.Scenery
import core.game.node.entity.impl.ForceMovement
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import content.skill.agility.AgilityShortcut
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.plugin.Initializable

/**
 * Handles the rock climbing shortcut.
 * @author Sir Kermit
 */
@Initializable
class RockClimbShortcut
/**
 * Constructs a new {@Code RockClimbShortcut} {@Code Object}
 */
    : AgilityShortcut(intArrayOf(
        9335,
        9336,
        2231,
        26327,
        26328,
        26324,
        26323,
        19849,
        9296,
        9297
    ), 1, 0.0, "climb")

{
    override fun run(player: Player, `object`: Scenery, option: String, failed: Boolean) {
        //Scaling down
        val ANIMATION = Animation(1148)
        //Scaling Up
        val SCALE = Animation(740)
        //Gets level for Arandar climbs: by the rocks, north to south (OSRS wiki, "Rocks (Tirannwn)")
        val req = when {
            `object`.id != 9296 && `object`.id != 9297 -> 0
            `object`.location.y >= 3290 -> 59
            `object`.location.y >= 3270 -> 68
            else -> 85
        }

        when (`object`.id) {
            2231 -> if (player.location.x <= 2791) {
                ForceMovement.run(player, `object`.location, `object`.location.transform(3, 0, 0), SCALE, SCALE, Direction.WEST, 13).endAnimation = Animation.RESET
            } else {
                ForceMovement.run(player, `object`.location, `object`.location.transform(-3, 0, 0), ANIMATION, ANIMATION, Direction.WEST, 13).endAnimation = Animation.RESET
            }

            //Eagles Peak
            19849 -> if (player.location.x <= 2322) {
                if (player.skills.hasLevel(Skills.AGILITY, 25)) {
                    ForceMovement.run(player, player.location, Location.create(2324, 3497, 0), SCALE, SCALE, Direction.SOUTH, 13).endAnimation = Animation.RESET
                } else {
                    player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 25 to do this.")
                }
            } else {
                if (player.skills.hasLevel(Skills.AGILITY, 25)) {
                    ForceMovement.run(player, player.location, Location.create(2322, 3502, 0), ANIMATION, ANIMATION, Direction.SOUTH, 13).endAnimation = Animation.RESET
                } else {
                    player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 25 to do this.")
                }
            }

            9335 -> ForceMovement.run(player, player.location, Location.create(3427, 3478, 0), SCALE, SCALE, Direction.WEST, 13).endAnimation = Animation.RESET

            9336 -> ForceMovement.run(player, player.location, Location.create(3424, 3476, 0), ANIMATION, ANIMATION, Direction.WEST, 13).endAnimation = Animation.RESET

            //GodWars Shortcut
            26327 -> if (player.skills.hasLevel(Skills.AGILITY, 60)) {
                ForceMovement.run(player, player.location, Location.create(2942, 3768, 0), SCALE, SCALE, Direction.WEST, 13).endAnimation = Animation.RESET
            } else {
                player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 60 to do this.")
            }

            //GodWars Shortcut
            26328 -> if (player.skills.hasLevel(Skills.AGILITY, 60)) {
                ForceMovement.run(player, player.location, Location.create(2950, 3767, 0), ANIMATION, ANIMATION, Direction.WEST, 13).endAnimation = Animation.RESET
            } else {
                player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 60 to do this.")
            }

            //GodWars Shortcut
            26324 -> if (player.skills.hasLevel(Skills.AGILITY, 60)) {
                ForceMovement.run(player, player.location, Location.create(2928, 3757, 0), SCALE, SCALE, Direction.NORTH, 13).endAnimation = Animation.RESET
            } else {
                player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 60 to do this.")
            }

            //GodWars Shortcut
            26323 -> if (player.skills.hasLevel(Skills.AGILITY, 60)) {
                ForceMovement.run(player, player.location, Location.create(2927, 3761, 0), ANIMATION, ANIMATION, Direction.NORTH, 13).endAnimation = Animation.RESET
            } else {
                player.dialogueInterpreter.sendDialogue("You need an Agility level of at least 60 to do this.")
            }

            //Arandar
            9296, 9297 -> {
                if (!player.skills.hasLevel(Skills.AGILITY, req)) {
                    player.dialogueInterpreter.sendDialogue("You need an Agility level of at least $req to do this.")
                    return
                }
                val up = `object`.id == 9297
                val anim = if (up) SCALE else ANIMATION
                val (end, facing) = when (req) {
                    59 -> (if (up) Location.create(2346, 3300, 0) else Location.create(2344, 3294, 0)) to Direction.NORTH
                    68 -> (if (up) Location.create(2338, 3281, 0) else Location.create(2338, 3286, 0)) to Direction.SOUTH
                    else -> (if (up) Location.create(2332, 3252, 0) else Location.create(2338, 3253, 0)) to Direction.WEST
                }
                ForceMovement.run(player, player.location, end, anim, anim, facing, 13).endAnimation = Animation.RESET
            }
        }
        }
    }