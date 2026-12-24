package content.minigame.castlewars

import content.data.skill.SkillingTool
import content.minigame.TeamSeats
import content.skill.agility.AgilityHandler
import content.skill.summoning.BurdenBeast
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.container.Container
import core.game.global.action.ClimbActionHandler
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.combat.ImpactHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Constructed
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/** Everything you click in Castle Wars: the portals, the castles' doors and ladders, the flags, the tools. */
class CastleWarsListeners : InteractionListener {

    companion object {
        /** academy: the amount the bandage tables' Take-X last took, kept between games */
        const val TAKE_X = "/save:castlewars:take-x"
        /** The large doors' health, by the door's location; a broken door stands open until a toolkit repairs it. */
        val doorHealth = mutableMapOf<Location, Int>()
        /** Rocks a team has cleared from a tunnel mouth, and the catapults that have been destroyed. */
        private val changed = mutableListOf<Pair<Scenery, Scenery>>()

        private fun swap(from: Scenery, toId: Int): Scenery {
            val to = Scenery(toId, from.location, from.type, from.rotation)
            SceneryBuilder.replace(from, to)
            changed.add(from to to)
            return to
        }

        /** Puts the arena back as the map has it: rocks down, catapults whole, large doors shut, side doors shut and locked. */
        fun resetScenery() {
            for ((from, to) in changed.asReversed()) {
                val now = getScenery(to.location)
                if (now != null && now.id == to.id) SceneryBuilder.replace(now, Scenery(from.id, from.location, from.type, from.rotation))
                else if (now == null && from === to) SceneryBuilder.add(Scenery(from.id, from.location, from.type, from.rotation)) // rocks cleared: back
            }
            changed.clear()
            doorHealth.clear()
            // an open large door swings shut on its own timer, which would run on into the next game
            for (leaf in platform.rl.Castle.DOORS.values.flatten()) for (dx in -1..1) for (dy in -1..1) {
                val open = getScenery(leaf.transform(dx, dy, 0))?.takeIf { it.id in CastleWars.largeDoorsOpen } ?: continue
                (open as? Constructed)?.replaced?.let { SceneryBuilder.replace(open, it) }
            }
            for (door in openSideDoors.toList()) getScenery(door.location)?.takeIf { it.id == door.id }?.let { closeSideDoor(it) }
            openSideDoors.clear()
        }

        // academy: side doors open on Unlock and shut on Lock (the cache gives them no Open)
        /** The side doors standing open; each remembers the locked door it replaced, which locking or the reset puts back. */
        private val openSideDoors = mutableListOf<Scenery>()
        /** What opening each side door changed of the clipping about it, by the open door's location. */
        private val swung = HashMap<Location, List<Int>>()

        /** The clipping about [loc], a step's and a projectile's a tile. */
        private fun clipping(loc: Location) = (-1..1).flatMap { dx -> (-1..1).flatMap { dy -> listOf(false, true).map { Triple(loc.transform(dx, dy, 0), it, RegionManager.getClippingFlag(loc.transform(dx, dy, 0), it)) } } }

        fun openSideDoor(door: Scenery) {
            val open = if (door.id == CastleWars.saradominSideDoor) CastleWars.sideDoorsOpen[0] else CastleWars.sideDoorsOpen[1]
            val p = DoorActionHandler.getRotationPoint(door.rotation)
            val mod = if (door.type == 9) -1 else 1
            val at = door.location.transform(p.x.toInt() * mod, p.y.toInt() * mod, 0)
            val before = clipping(at)
            DoorActionHandler.open(door, null, open, -1, true, -1, false)
            getScenery(at)?.takeIf { it.id == open }?.let { openSideDoors.add(it); swung[at] = clipping(at).zip(before) { a, b -> a.third xor b.third } }
        }

        fun closeSideDoor(open: Scenery) {
            val shut = (open.wrapper as? Constructed)?.replaced ?: return
            val stood = clipping(open.location)
            SceneryBuilder.replace(open, shut)
            // the open door shares flags with the walls beside it, which its going would take off them: exactly what opening changed goes back
            swung.remove(open.location)?.let { change ->
                for ((k, now) in clipping(open.location).withIndex()) {
                    val (tile, projectile, flag) = now
                    val was = stood[k].third xor change[k]
                    RegionManager.addClippingFlag(tile, projectile, was and flag.inv())
                    RegionManager.removeClippingFlag(tile, projectile, flag and was.inv())
                }
            }
            openSideDoors.removeAll { it.location == open.location }
        }

        fun teamOrNull(player: Player): CastleWarsTeam? {
            val team = CastleWarsGame.teamOf(player)
            if (team == null) sendMessage(player, "You are not in a Castle Wars game.")
            return team
        }

        /** Barricades on their feet near [loc]. */
        fun barricadesNear(loc: Location, radius: Int): List<NPC> = RegionManager.getLocalNPCs(loc, radius).filter { it.id in CastleWars.barricades && it.isActive }

        fun destroyBarricade(npc: NPC) {
            CastleWarsGame.barricades.values.forEach { it.remove(npc) }
            if (npc.isActive) npc.clear()
        }

        /** A large door's Attack: a hit every four ticks until it breaks (it opens and stays broken till a toolkit). */
        fun attackDoor(player: Player, scenery: Scenery) {
            val team = teamOrNull(player) ?: return
            if (team.castle.insideBorder(scenery.location)) {
                sendMessage(player, "You can't attack your own team's door.")
                return
            }
            queueScript(player, 0, QueueStrength.WEAK) { stage ->
                if (getScenery(scenery.location)?.id != scenery.id) return@queueScript stopExecuting(player)
                animate(player, player.properties.attackAnimation)
                val hit = platform.rl.Rolls.with(player) { RandomFunction.random(1, 10 + getStatLevel(player, Skills.STRENGTH) / 5) } // academy: the player's rolls (research/rl/kernel's port)
                val left = (doorHealth[scenery.location] ?: 100) - hit
                doorHealth[scenery.location] = left
                if (left <= 0) {
                    sendMessage(player, "You break the door down!")
                    DoorActionHandler.handleDoor(player, scenery)
                    return@queueScript stopExecuting(player)
                }
                if (stage % 5 == 0) sendMessage(player, "You hit the door. It looks ${if (left > 50) "sturdy" else "battered"}.")
                return@queueScript delayScript(player, 4)
            }
        }

        /** academy: an Attack on an enemy barricade as platform.rl.Castle's act 19 makes it, the large door's machinery (the
         *  research/rl/kernel's port has one fight a player against another): a hit every four ticks till it is down, its death the
         *  NPC's own. A player's own click on one is the NPC's combat as ever. */
        fun attackBarricade(player: Player, barricade: NPC) {
            teamOrNull(player) ?: return
            queueScript(player, 0, QueueStrength.WEAK) { _ ->
                if (!barricade.isActive || core.game.node.entity.combat.DeathTask.isDead(barricade)) return@queueScript stopExecuting(player)
                animate(player, player.properties.attackAnimation)
                val hit = platform.rl.Rolls.with(player) { RandomFunction.random(1, 10 + getStatLevel(player, Skills.STRENGTH) / 5) }
                barricade.impactHandler.manualHit(player, hit, ImpactHandler.HitsplatType.NORMAL)
                return@queueScript delayScript(player, 4)
            }
        }

        /** A barricade's Set-up where the player stands: its team's tenth at most, one a tile, not in a respawn room. */
        fun setUpBarricade(player: Player, item: Item) {
            val team = teamOrNull(player) ?: return
            val list = CastleWarsGame.barricades.getValue(team)
            list.removeAll { !it.isActive }
            if (list.size >= CastleWars.maxBarricades) {
                sendMessage(player, "Your team already has ${CastleWars.maxBarricades} barricades set up.")
                return
            }
            if (barricadesNear(player.location, 0).any { it.location == player.location }) {
                sendMessage(player, "There's already a barricade here.")
                return
            }
            if (!RegionManager.isTeleportPermitted(player.location) || CastleWarsTeam.values().any { it.respawnRoom.insideBorder(player.location) }) {
                sendMessage(player, "You can't set up a barricade here.")
                return
            }
            removeItem(player, item)
            list.add(CastleWarsBarricade.spawn(team, player.location))
            animate(player, 827)
            sendMessage(player, "You set up a barricade.")
        }

        /** An explosive potion used on a barricade: it goes. */
        fun explodeBarricade(player: Player, potion: Item, npc: NPC) {
            teamOrNull(player) ?: return
            removeItem(player, potion)
            sendGraphics(157, npc.location)
            destroyBarricade(npc)
            sendMessage(player, "You blow the barricade up.")
        }

        /** A climbing rope used on battlements: the rope hangs over them for [CastleWars.ropeAliveTicks]. */
        fun setRope(player: Player, rope: Item, wall: Scenery) {
            removeItem(player, rope)
            replaceScenery(wall, CastleWars.cwCastleBattlementsMap.getValue(wall.id), CastleWars.ropeAliveTicks)
            val toAdd = Scenery(CastleWars.cwCastleClimbingRope, wall.location, 4, wall.direction.toInteger())
            SceneryBuilder.add(toAdd, CastleWars.ropeAliveTicks)
            toAdd.isActive = true
        }

        /** A rope's climb: a tile over the wall it hangs on (an instant teleport to the ground). */
        fun climbRope(player: Player, rope: Scenery) {
            val dir = rope.direction.opposite
            teleport(player, Location(dir.stepY + player.location.x, -dir.stepX + player.location.y), TeleportManager.TeleportType.INSTANT)
        }

        /** An explosive potion used on the enemy's catapult (whole or burning): broken till a toolkit repairs it. */
        fun explodeCatapult(player: Player, potion: Item, catapult: Scenery) {
            val team = teamOrNull(player) ?: return
            if (catapult.location.withinDistance(team.catapult, 3)) {
                sendMessage(player, "You can't blow up your own catapult!")
                return
            }
            removeItem(player, potion)
            sendGraphics(157, catapult.location)
            swap(catapult, if (catapult.id == 4381 || catapult.id == 4904) 4385 else 4386)
            sendMessage(player, "You blow up the catapult!")
            CastleWarsGame.playing.getValue(team.other).forEach { sendMessage(it, "Your catapult has been destroyed! Repair it with a toolkit.") }
        }

        fun catapultBroken(team: CastleWarsTeam) = changed.lastOrNull { it.second.location.withinDistance(team.catapult, 3) }?.let { it.second.id in CastleWars.catapultsBroken } == true

        /** A toolkit on its own team's broken catapult (Repair, or the toolkit used on it). */
        fun repairCatapult(player: Player, catapult: Scenery) {
            val team = teamOrNull(player) ?: return
            if (!catapult.location.withinDistance(team.catapult, 3)) {
                sendMessage(player, "That isn't your team's catapult.")
                return
            }
            if (!removeItem(player, CastleWars.cwToolkit)) {
                sendMessage(player, "You need a toolkit to repair the catapult.")
                return
            }
            animate(player, 898)
            swap(catapult, if (catapult.id == 4385) 4381 else 4382)
            sendMessage(player, "You repair the catapult.")
        }

        /** A toolkit used on an open large door: the broken door within two tiles mended. */
        fun repairDoor(player: Player, kit: Item, door: Scenery) {
            val broken = doorHealth.entries.firstOrNull { it.value <= 0 && it.key.withinDistance(door.location, 2) }
            if (broken == null) {
                sendMessage(player, "The door doesn't need repairing.")
                return
            }
            doorHealth.remove(broken.key)
            removeItem(player, kit)
            animate(player, 898)
            sendMessage(player, "You repair the door.")
        }

        /** A pickaxe's Mine on a mouth's rocks: a weak queued script, from its third run every four ticks a roll to clear them. */
        fun mineRocks(player: Player, rocks: Scenery) {
            teamOrNull(player) ?: return
            val pickaxe = SkillingTool.getPickaxe(player)
            if (pickaxe == null) {
                sendMessage(player, "You need a pickaxe to mine these rocks.")
                return
            }
            sendMessage(player, "You swing your pickaxe at the rocks...")
            queueScript(player, 0, QueueStrength.WEAK) { stage ->
                val now = getScenery(rocks.location)
                if (now == null || now.id != rocks.id) return@queueScript stopExecuting(player)
                animate(player, pickaxe.animation)
                if (stage >= 2 && platform.rl.Rolls.with(player) { RandomFunction.random(100) } < 20 + pickaxe.ordinal * 10 + getStatLevel(player, Skills.MINING) / 4) { // academy: the player's rolls (research/rl/kernel's port)
                    clearRocks(now)
                    sendMessage(player, "You clear the rocks.")
                    return@queueScript stopExecuting(player)
                }
                return@queueScript delayScript(player, 4)
            }
        }

        /** An explosive potion used on a mouth's rocks: whole rocks loosen, loosened ones clear. */
        fun explodeRocks(player: Player, potion: Item, rocks: Scenery) {
            teamOrNull(player) ?: return
            removeItem(player, potion)
            animate(player, 827)
            sendGraphics(157, rocks.location)
            if (rocks.id == CastleWars.tunnelRocks) {
                swap(rocks, CastleWars.tunnelRocksWeakened)
                sendMessage(player, "The explosion loosens the rocks; another should clear them.")
            } else {
                clearRocks(rocks)
                sendMessage(player, "The explosion clears the rocks.")
            }
        }

        private fun clearRocks(rocks: Scenery) {
            // Remove the rocks: the map has them there by default, so the reset puts them back by re-adding.
            SceneryBuilder.remove(rocks)
            changed.add(rocks to rocks)
        }

        /** The rocks nearest a cave wall come down; anyone standing where they land dies. */
        fun collapse(player: Player, wall: Scenery, explosive: Boolean) {
            val mouth = CastleWars.rockSites.minByOrNull { it.getDistance(wall.location) } ?: return
            if (getScenery(mouth)?.id == CastleWars.tunnelRocks) {
                sendMessage(player, "The tunnel is already blocked.")
                return
            }
            if (explosive) {
                if (!removeItem(player, CastleWars.cwExplosivePotion)) return
                sendGraphics(157, wall.location)
            } else {
                animate(player, SkillingTool.getPickaxe(player)?.animation ?: Animation(625))
            }
            runTask(player, if (explosive) 1 else 3) { // cancellable: walking off interrupts the digging, as with mining
                if (getScenery(mouth)?.id == CastleWars.tunnelRocks) return@runTask
                getScenery(mouth)?.takeIf { it.id == CastleWars.tunnelRocksWeakened }?.let { SceneryBuilder.remove(it) }
                val rocks = SceneryBuilder.add(Scenery(CastleWars.tunnelRocks, mouth, 10, 0))
                changed.add(rocks to rocks)
                for (victim in RegionManager.getLocalPlayers(mouth, 0)) {
                    if (victim.location == mouth && CastleWarsGame.teamOf(victim) != null) {
                        sendMessage(victim, "The tunnel collapses on top of you!")
                        victim.impactHandler.manualHit(player, victim.skills.lifepoints, ImpactHandler.HitsplatType.NORMAL)
                    }
                }
                sendMessage(player, "You collapse the tunnel.")
            }
        }

        // academy: the catapult's and the barricades' fires, the tap, a teammate's bandage, a dropped explosive potion and the
        // stepping stones as functions (platform.rl.Castle's acts call them; the listeners below too)
        /** A tinderbox used on the enemy's whole catapult: alight, broken [CastleWars.catapultBurnTicks] on unless doused. */
        fun burnCatapult(player: Player, catapult: Scenery) {
            val team = teamOrNull(player) ?: return
            if (catapult.location.withinDistance(team.catapult, 3)) {
                sendMessage(player, "You can't set fire to your own catapult!")
                return
            }
            val burning = swap(catapult, if (catapult.id == 4381) 4904 else 4905)
            sendMessage(player, "You set the catapult alight!")
            CastleWarsGame.playing.getValue(team.other).forEach { sendMessage(it, "Your catapult is on fire! Put it out with a bucket of water.") }
            runWorldTask(CastleWars.catapultBurnTicks) {
                val now = getScenery(burning.location)
                if (now != null && now.id == burning.id) swap(now, if (burning.id == 4904) 4385 else 4386)
            }
        }

        /** A bucket of water on a burning catapult: the fire out, the bucket empty. */
        fun douseCatapult(player: Player, bucket: Item, catapult: Scenery) {
            replaceSlot(player, bucket.slot, Item(Items.BUCKET_1925))
            swap(catapult, if (catapult.id == 4904) 4381 else 4382)
            sendMessage(player, "You put out the fire.")
        }

        /** A bucket used on a castle's tap: filled with water. */
        fun fillBucket(player: Player, bucket: Item) {
            lock(player, 1)
            animate(player, 832)
            playAudio(player, Sounds.TAP_FILL_2609)
            replaceSlot(player, bucket.slot, Item(Items.BUCKET_OF_WATER_1929))
        }

        /** A tinderbox used on a barricade: alight, gone [CastleWars.barricadeBurnTicks] on unless doused. */
        fun burnBarricade(player: Player, barricade: NPC) {
            teamOrNull(player) ?: return
            if (barricade.id == CastleWars.burningBarricade) {
                sendMessage(player, "It's already on fire.")
                return
            }
            animate(player, 733)
            barricade.transform(CastleWars.burningBarricade)
            sendMessage(player, "You set the barricade alight.")
            runWorldTask(CastleWars.barricadeBurnTicks) {
                if (barricade.isActive && barricade.id == CastleWars.burningBarricade) destroyBarricade(barricade)
            }
        }

        /** A bucket of water on a burning barricade: the fire out, the bucket empty. */
        fun douseBarricade(player: Player, bucket: Item, barricade: NPC) {
            if (barricade.id != CastleWars.burningBarricade) {
                sendMessage(player, "The barricade isn't on fire.")
                return
            }
            replaceSlot(player, bucket.slot, Item(Items.BUCKET_1925))
            barricade.reTransform()
            sendMessage(player, "You put out the fire.")
        }

        /** Bandages heal a tenth of the hitpoints, cure poison and give back 30% run energy. */
        fun bandage(player: Player, target: Player): Boolean {
            if (target.skills.lifepoints >= target.skills.maximumLifepoints && target.settings.runEnergy >= 100.0) {
                sendMessage(player, if (target == player) "You don't need healing." else "${target.username} doesn't need healing.")
                return false
            }
            heal(target, maxOf(1, target.skills.maximumLifepoints / 10))
            curePoison(target)
            target.settings.updateRunEnergy(-30.0)
            animate(player, 881)
            if (target != player) sendMessage(target, "${player.username} heals you with bandages.")
            return true
        }

        /** An explosive potion dropped: it hurts its dropper (15 at most) and takes any barricade beside it. */
        fun dropPotion(player: Player, potion: Item) {
            removeItem(player, potion)
            sendGraphics(157, player.location)
            sendChat(player, "Ow!")
            player.impactHandler.manualHit(player, minOf(15, player.skills.lifepoints), ImpactHandler.HitsplatType.NORMAL)
            if (CastleWarsGame.teamOf(player) != null) barricadesNear(player.location, 1).forEach { destroyBarricade(it) }
        }

        /** A stepping stone's Jump-to: a forced walk onto it. */
        fun jumpStone(player: Player, stone: Scenery) {
            lock(player, 3)
            AgilityHandler.forceWalk(player, -1, player.location, stone.location, Animation(741), 10, 0.0, null, 1)
            runTask(player, 1) { playAudio(player, Sounds.JUMP_2461) }
        }
    }

    override fun defineListeners() {
        definePortals()
        defineCastle()
        defineFlags()
        defineTools()
    }

    // ---- the lobby ------------------------------------------------------------------------------------------------

    private fun definePortals() {
        on(CastleWars.joinSaradominTeamPortal, IntType.SCENERY, "Enter") { player, _ ->
            join(player, CastleWarsTeam.SARADOMIN, CastleWars.saradominName)
        }
        on(CastleWars.joinZamorakTeamPortal, IntType.SCENERY, "Enter") { player, _ ->
            join(player, CastleWarsTeam.ZAMORAK, CastleWars.zamorakName)
        }
        on(CastleWars.joinGuthixTeamPortal, IntType.SCENERY, "Enter") { player, _ ->
            join(player, CastleWarsGame.smallerTeam(), CastleWars.guthixName)
        }
        on(intArrayOf(CastleWars.saradominLeaveLobbyPortal, CastleWars.zamorakLeaveLobbyPortal), IntType.SCENERY, "Exit") { player, _ ->
            player.properties.teleportLocation = CastleWars.lobbyBankArea.randomWalkableLoc
            return@on true
        }
        on(intArrayOf(CastleWars.saradominExitPortal, CastleWars.zamorakExitPortal), IntType.SCENERY, "Leave") { player, _ ->
            if (CastleWarsGame.carrying(player) != null) {
                sendMessage(player, "You can't leave while you are holding a standard.")
                return@on true
            }
            CastleWarsGame.leave(player)
            player.properties.teleportLocation = CastleWars.lobbyBankArea.randomWalkableLoc
            return@on true
        }
    }

    // academy: no standard goes into a respawn room, where no enemy can follow to take it back
    private fun standardStaysOut(player: Player): Boolean {
        sendMessage(player, "You can't take a standard into the respawn room.")
        return true
    }

    // academy: the bandage tables' Take-n; [n] past the free slots fills the pack
    private fun takeBandages(player: Player, n: Int) {
        val take = minOf(n, freeSlots(player))
        if (take <= 0) {
            sendDialogue(player, CastleWars.invFullMessage + "bandages.")
            return
        }
        addItem(player, CastleWars.cwBandages, take)
        playAudio(player, Sounds.PICK2_2582)
    }

    private fun join(player: Player, chosen: CastleWarsTeam, portal: String): Boolean {
        if (GameWorld.settings?.enable_castle_wars != true) {
            sendMessage(player, "The portal is not active.")
            return true
        }
        joinError(player)?.let {
            if (player.isArtificial) platform.bots.minigames.castlewars.CastleWarsBots.refused(player, it)
            sendMessage(player, it); return true
        }
        // academy: Guthix sends a player's AI character to its account's side (TeamSeats)
        val team = if (portal == CastleWars.guthixName) TeamSeats.sideOf(player, CastleWarsGame.sides()) ?: chosen else chosen
        CastleWarsGame.seatRefusal(player, team)?.let { sendMessage(player, it); return true }
        // academy: sides balanced on people; a person the balance turns away takes the place of an AI character waiting there
        if (portal != CastleWars.guthixName && !CastleWarsGame.mayJoin(player, team) && !CastleWarsGame.giveWay(player, team)) {
            sendMessage(player, "The ${team.teamName} team has more players than the other. Join the other team or use the Guthix portal.")
            return true
        }
        setAttribute(player, CastleWars.portalAttribute, portal)
        player.properties.teleportLocation = team.waitingRoom.randomWalkableLoc
        return true
    }

    private fun hasNonCombatItems(container: Container): Boolean =
        container.toArray().any { it != null && (it.id == Items.COINS_995 || it.definition?.noteId == it.id) }

    private fun joinError(player: Player): String? {
        platform.live.Update.refusal("Castle Wars games")?.let { return it }
        if (getItemFromEquipment(player, EquipmentSlot.CAPE) != null || getItemFromEquipment(player, EquipmentSlot.HEAD) != null)
            return "You can't wear hats, capes, or helms in the arena."
        if (hasNonCombatItems(player.inventory)) return "You can't take non-combat items into the arena."
        val familiar = player.familiarManager.familiar as? BurdenBeast
        if (familiar != null && hasNonCombatItems(familiar.container)) return "Your familiar can't take non-combat items into the arena."
        return null
    }

    // ---- the castles ----------------------------------------------------------------------------------------------

    private fun defineCastle() {
        // Supply tables
        on(CastleWars.cwTableItemRewardMap.keys.toIntArray(), IntType.SCENERY, "take-from") { player, node ->
            val rewardItem = CastleWars.cwTableItemRewardMap.getValue(node.id)
            if (addItem(player, rewardItem)) {
                playAudio(player, Sounds.PICK2_2582)
            } else if (rewardItem == Items.TOOLKIT_4051) {
                sendDialogue(player, "Your inventory is too full to hold a toolkit.")
            } else {
                val name = (ItemDefinition.forId(rewardItem).name.lowercase() + "s.").replace("pes.", "pe.").replace("bronze ", "")
                sendDialogue(player, CastleWars.invFullMessage + name)
            }
            return@on true
        }
        // academy: the bandage tables' Take-1/4/8/X/All (server/tools/cache Edits); Take-X's amount is kept between games
        val bandageTables = CastleWars.cwTableItemRewardMap.filterValues { it == CastleWars.cwBandages }.keys.toIntArray()
        for ((op, n) in listOf("take-1" to 1, "take-4" to 4, "take-8" to 8, "take-all" to Int.MAX_VALUE)) {
            on(bandageTables, IntType.SCENERY, op) { player, _ -> takeBandages(player, n); return@on true }
        }
        on(bandageTables, IntType.SCENERY, "take-x") { player, _ ->
            val last = getAttribute(player, TAKE_X, 0)
            sendInputDialogue(player, true, if (last > 0) "Enter amount (Enter for $last):" else "Enter amount:") { value ->
                val n = (value as? Int ?: value.toString().toIntOrNull() ?: 0).let { if (it <= 0) last else it }
                if (n > 0) { setAttribute(player, TAKE_X, n); takeBandages(player, n) }
            }
            return@on true
        }

        // Only the team may pass the energy barriers into its respawn room, or climb down its trapdoor into it.
        on(intArrayOf(CastleWars.saradominEnergyBarrier, CastleWars.zamorakEnergyBarrier), IntType.SCENERY, "Pass") { player, barrier ->
            val team = if (barrier.id == CastleWars.saradominEnergyBarrier) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            if (CastleWarsGame.teamOf(player) != team) {
                sendMessage(player, "Only the ${team.teamName} team may pass.")
                return@on true
            }
            if (CastleWarsGame.carrying(player) != null) return@on standardStaysOut(player)
            val end = DoorActionHandler.getEndLocation(player, barrier.asScenery())
            forceMove(player, player.location, end, 0, 30)
            return@on true
        }
        on(intArrayOf(CastleWars.saradominTrapdoor, CastleWars.zamorakTrapdoor), IntType.SCENERY, "go-down", "climb-down") { player, trapdoor ->
            val team = if (trapdoor.id == CastleWars.saradominTrapdoor) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            if (CastleWarsGame.teamOf(player) != team) {
                sendMessage(player, "Only the ${team.teamName} team may use this trapdoor.")
                return@on true
            }
            if (CastleWarsGame.carrying(player) != null) return@on standardStaysOut(player)
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, team.respawnRoom.randomWalkableLoc)
            return@on true
        }

        // academy: the staircases: a click anywhere on the stair's three tiles climbs it, as in 2009, rather than only from the one
        // tile in front of its foot or head (LadderManagingPlugin's destination).
        on(CastleWars.stairFeet, IntType.SCENERY, "Climb-up") { player, stair -> ClimbActionHandler.climbLadder(player, stair.asScenery(), "climb-up"); true }
        on(CastleWars.stairHead, IntType.SCENERY, "Climb-down") { player, stair -> ClimbActionHandler.climbLadder(player, stair.asScenery(), "climb-down"); true }
        setDest(IntType.SCENERY, CastleWars.stairFeet + CastleWars.stairHead, "Climb-up", "Climb-down") { mover, stair ->
            val front = ClimbActionHandler.getDestination(stair.asScenery()) ?: stair.location
            if (CastleWarsGameArea.borders.any { it.insideBorder(stair.location) } && mover.location in stairBody(stair.asScenery())) mover.location else front
        }

        // The large doors: anyone opens or closes them, the enemy can break them down, a toolkit mends them.
        on(CastleWars.largeDoorsClosed, IntType.SCENERY, "Open") { player, door ->
            if (door.location in doorHealth && doorHealth.getValue(door.location) <= 0) {
                sendMessage(player, "The door is broken.")
                return@on true
            }
            DoorActionHandler.handleDoor(player, door.asScenery())
            return@on true
        }
        on(CastleWars.largeDoorsOpen, IntType.SCENERY, "Close") { player, door ->
            val broken = doorHealth.entries.any { it.value <= 0 && it.key.withinDistance(door.location, 2) }
            if (broken) {
                sendMessage(player, "The door is broken; it needs a toolkit.")
                return@on true
            }
            DoorActionHandler.handleDoor(player, door.asScenery())
            return@on true
        }
        on(CastleWars.largeDoorsClosed, IntType.SCENERY, "Attack") { player, door -> attackDoor(player, door.asScenery()); true }
        onUseWith(IntType.SCENERY, CastleWars.cwToolkit, *CastleWars.largeDoorsOpen) { player, kit, door -> repairDoor(player, kit.asItem(), door.asScenery()); true }

        // academy: the side doors' state machine. The side doors start locked (4465, 4467: "Unlock"). Unlocking swings the door open (4466, 4468: "Lock"), and
        // locking shuts it again; only the castle's team does either, and the enemy's Unlock picks the lock (Thieving).
        on(intArrayOf(CastleWars.saradominSideDoor, CastleWars.zamorakSideDoor), IntType.SCENERY, "Unlock") { player, door ->
            val own = if (door.id == CastleWars.saradominSideDoor) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            val team = teamOrNull(player) ?: return@on true
            if (team != own) {
                if (RandomFunction.random(100) >= 30 + getStatLevel(player, Skills.THIEVING) / 2) {
                    sendMessage(player, "You fail to pick the lock.")
                    return@on true
                }
                sendMessage(player, "You pick the lock.")
            }
            openSideDoor(door.asScenery())
            return@on true
        }
        on(CastleWars.sideDoorsOpen, IntType.SCENERY, "Lock") { player, door ->
            val own = if (door.id == CastleWars.sideDoorsOpen[0]) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            if (teamOrNull(player) != own) {
                sendMessage(player, "Only the ${own.teamName} team can lock this door.")
                return@on true
            }
            closeSideDoor(door.asScenery())
            return@on true
        }

        // Climbing rope over the battlements (upstream): set the rope, then climb it.
        onUseWith(IntType.SCENERY, CastleWars.cwClimbingRope, *CastleWars.cwCastleBattlementsMap.keys.toIntArray()) { player, rope, wall -> setRope(player, rope.asItem(), wall.asScenery()); true }
        on(CastleWars.cwCastleClimbingRope, IntType.SCENERY, "climb") { player, rope -> climbRope(player, rope.asScenery()); true }

        onUseWith(IntType.SCENERY, Items.BUCKET_1925, CastleWars.castleWaterTap) { player, used, _ -> fillBucket(player, used.asItem()); true }

        on(CastleWars.cwSteppingStones, IntType.SCENERY, "jump-to") { player, stone -> jumpStone(player, stone.asScenery()); true }

        // The tunnels: rocks block each mouth until mined (or blown up twice); a cave wall drops them again on anyone under it.
        on(CastleWars.tunnelRocks, IntType.SCENERY, "Mine") { player, rocks -> mineRocks(player, rocks.asScenery()); true }
        on(CastleWars.tunnelRocksWeakened, IntType.SCENERY, "Mine") { player, rocks -> mineRocks(player, rocks.asScenery()); true }
        onUseWith(IntType.SCENERY, CastleWars.cwExplosivePotion, CastleWars.tunnelRocks, CastleWars.tunnelRocksWeakened) { player, potion, rocks -> explodeRocks(player, potion.asItem(), rocks.asScenery()); true }
        on(CastleWars.caveWall, IntType.SCENERY, "Collapse") { player, wall ->
            teamOrNull(player) ?: return@on true
            if (SkillingTool.getPickaxe(player) == null && !inInventory(player, CastleWars.cwExplosivePotion)) {
                sendMessage(player, "You need a pickaxe or an explosive potion to collapse the tunnel.")
                return@on true
            }
            collapse(player, wall.asScenery(), SkillingTool.getPickaxe(player) == null)
            return@on true
        }
        onUseWith(IntType.SCENERY, CastleWars.cwExplosivePotion, CastleWars.caveWall) { player, _, wall ->
            teamOrNull(player) ?: return@onUseWith true
            collapse(player, wall.asScenery(), true)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, CastleWars.pickaxes, CastleWars.caveWall) { player, _, wall ->
            teamOrNull(player) ?: return@onUseWith true
            collapse(player, wall.asScenery(), false)
            return@onUseWith true
        }

        // The catapult: operate with rocks, burn or blow up the enemy's, douse or repair your own.
        on(CastleWars.catapults, IntType.SCENERY, "Operate") { player, catapult ->
            val team = teamOrNull(player) ?: return@on true
            if (!team.castle.insideBorder(catapult.location) && !catapult.location.withinDistance(team.catapult, 3)) {
                sendMessage(player, "You can't use the enemy's catapult!")
                return@on true
            }
            if (!inInventory(player, CastleWars.cwRock)) {
                sendMessage(player, "You need a rock to fire the catapult.")
                return@on true
            }
            CastleWarsCatapult.open(player, catapult.asScenery())
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, *CastleWars.catapults) { player, _, catapult -> burnCatapult(player, catapult.asScenery()); true }
        onUseWith(IntType.SCENERY, Items.BUCKET_OF_WATER_1929, *CastleWars.catapultsBurning) { player, bucket, catapult -> douseCatapult(player, bucket.asItem(), catapult.asScenery()); true }
        onUseWith(IntType.SCENERY, CastleWars.cwExplosivePotion, *(CastleWars.catapults + CastleWars.catapultsBurning)) { player, potion, catapult -> explodeCatapult(player, potion.asItem(), catapult.asScenery()); true }
        on(CastleWars.catapultsBroken, IntType.SCENERY, "Repair") { player, catapult -> repairCatapult(player, catapult.asScenery()); true }
        onUseWith(IntType.SCENERY, CastleWars.cwToolkit, *CastleWars.catapultsBroken) { player, _, catapult -> repairCatapult(player, catapult.asScenery()); true }
    }

    /**
     * The three tiles of a stair, from the loc clicked to its other end: a foot (Steps) has its head (4415) two tiles off
     * in a straight line on its own plane (the wall stairs) or the one above; a head has its foot on its own or the one below.
     */
    private fun stairBody(stair: Scenery): List<Location> {
        val head = stair.id == CastleWars.stairHead
        for ((dx, dy) in listOf(0 to 1, 0 to -1, 1 to 0, -1 to 0)) for (dz in if (head) listOf(0, -1) else listOf(0, 1)) {
            val other = getScenery(stair.location.transform(dx * 2, dy * 2, dz)) ?: continue
            if (if (head) other.id in CastleWars.stairFeet else other.id == CastleWars.stairHead)
                return (0..2).map { stair.location.transform(dx * it, dy * it, 0) }
        }
        return listOf(stair.location)
    }

    private fun playing(team: CastleWarsTeam, action: (Player) -> Unit) = CastleWarsGame.playing.getValue(team).forEach(action)

    // ---- the flags ------------------------------------------------------------------------------------------------

    private fun defineFlags() {
        on(intArrayOf(CastleWars.saradominStand, CastleWars.zamorakStand), IntType.SCENERY, "Capture") { player, stand ->
            val team = teamOrNull(player) ?: return@on true
            val standTeam = if (stand.id == CastleWars.saradominStand) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            if (standTeam == team) {
                CastleWarsGame.captureFlag(player, team)
            } else if (CastleWarsGame.carrying(player) != null) {
                sendMessage(player, "You are already holding a standard.")
            } else if (CastleWarsGame.flagState[standTeam] != FlagState.SAFE) {
                sendMessage(player, "The standard isn't here.")
            } else {
                CastleWarsGame.takeFlag(player, standTeam, stand.asScenery())
            }
            return@on true
        }
        on(intArrayOf(CastleWars.saradominEmptyStand, CastleWars.zamorakEmptyStand), IntType.SCENERY, "Capture") { player, stand ->
            val team = teamOrNull(player) ?: return@on true
            val standTeam = if (stand.id == CastleWars.saradominEmptyStand) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            if (standTeam == team) CastleWarsGame.captureFlag(player, team) else sendMessage(player, "The standard isn't here.")
            return@on true
        }
        on(intArrayOf(CastleWars.saradominDroppedFlag, CastleWars.zamorakDroppedFlag), IntType.SCENERY, "Take") { player, flag ->
            teamOrNull(player) ?: return@on true
            if (CastleWarsGame.carrying(player) != null) {
                sendMessage(player, "You are already holding a standard.")
                return@on true
            }
            val team = if (flag.id == CastleWars.saradominDroppedFlag) CastleWarsTeam.SARADOMIN else CastleWarsTeam.ZAMORAK
            CastleWarsGame.pickUpFlag(player, team, flag.asScenery())
            return@on true
        }
        // Taking the banner off drops it where you stand; the team colours stay on.
        onUnequip(intArrayOf(CastleWars.saradominFlag, CastleWars.zamorakFlag)) { player, _ ->
            val team = CastleWarsGame.carrying(player) ?: return@onUnequip true
            CastleWarsGame.dropFlag(player, team)
            return@onUnequip false
        }
        onUnequip(intArrayOf(CastleWars.saradominTeamHoodedCloak, CastleWars.zamorakTeamHoodedCloak, *CastleWars.teamHoods)) { player, _ -> // academy: the hood too
            if (CastleWarsGame.teamOf(player) != null || CastleWarsGame.waitingTeamOf(player) != null) {
                sendMessage(player, "You can't remove your team's colours.")
                return@onUnequip false
            }
            return@onUnequip true
        }
    }

    // ---- bandages, barricades, potions ---------------------------------------------------------------------------

    private fun defineTools() {
        on(CastleWars.cwBandages, IntType.ITEM, "Heal", "Eat") { player, item ->
            if (bandage(player, player)) removeItem(player, item.asItem())
            return@on true
        }
        onUseWithPlayer(CastleWars.cwBandages) { player, item, with ->
            val target = with as? Player ?: return@onUseWithPlayer false
            if (CastleWarsGame.teamOf(target) != CastleWarsGame.teamOf(player)) {
                sendMessage(player, "You can only heal your own team.")
                return@onUseWithPlayer true
            }
            if (bandage(player, target)) removeItem(player, item.asItem())
            return@onUseWithPlayer true
        }

        // academy: a barricade goes up on the tick Set-up is clicked, as in 2009, not the tick after like other item options.
        flagInstantItemOp(CastleWars.cwBarricade, "Set-up")
        on(CastleWars.cwBarricade, IntType.ITEM, "Set-up") { player, item -> setUpBarricade(player, item.asItem()); true }
        onUseWith(IntType.NPC, Items.TINDERBOX_590, *CastleWars.barricades) { player, _, npc -> burnBarricade(player, npc as NPC); true }
        onUseWith(IntType.NPC, Items.BUCKET_OF_WATER_1929, *CastleWars.barricades) { player, bucket, npc -> douseBarricade(player, bucket.asItem(), npc as NPC); true }
        onUseWith(IntType.NPC, CastleWars.cwExplosivePotion, *CastleWars.barricades) { player, potion, npc -> explodeBarricade(player, potion.asItem(), npc as NPC); true }
        // Dropping an explosive potion sets it off: it hurts you, and takes any barricade beside you with it.
        on(CastleWars.cwExplosivePotion, IntType.ITEM, "Drop") { player, potion -> dropPotion(player, potion.asItem()); true }
    }
}
