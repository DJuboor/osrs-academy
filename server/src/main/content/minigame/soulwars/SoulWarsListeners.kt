package content.minigame.soulwars

import content.minigame.TeamSeats
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.RegionManager

/** Everything you click on the island: the portals, the barriers, the supply tables, the obelisk and the game's items. */
class SoulWarsListeners : InteractionListener {

    companion object {
        /** academy: the amount the tables' Take-X last took, kept between games */
        const val TAKE_X = "/save:soulwars:take-x"

        /** A barrier's two tiles: [inside] (the room or pen) and [outside]; Pass moves a player from one to the other. */
        fun cross(player: Player, inside: Location, outside: Location, inRoom: Boolean) {
            player.walkingQueue.reset()
            player.properties.teleportLocation = if (inRoom) outside else inside
        }

        /** A lobby barrier: out of the room freely; in, if the rules let the player join that side (a person the balance
         *  turns away takes the place of an AI character waiting there: TeamSeats). */
        fun passLobbyBarrier(player: Player, team: SoulWarsTeam) {
            val inRoom = team.waitingRoom.insideBorder(player.location)
            if (!inRoom) {
                SoulWarsGame.joinError(player)?.let { sendMessage(player, it); return }
                SoulWarsGame.seatRefusal(player, team)?.let { sendMessage(player, it); return }
                if (!SoulWarsGame.mayJoin(player, team) && !SoulWarsGame.giveWay(player, team)) {
                    sendMessage(player, "The ${team.teamName} team has more players than the other. Join the other team or use the balance portal.")
                    return
                }
            }
            cross(player, team.lobbyBarrier, team.lobbyOut, inRoom)
        }

        /** The balance portal: into the room of the side with fewer people (a player's AI character: its account's side, TeamSeats). */
        fun joinBalanced(player: Player) {
            SoulWarsGame.joinError(player)?.let { sendMessage(player, it); return }
            val team = TeamSeats.sideOf(player, SoulWarsGame.sides()) ?: SoulWarsGame.smallerTeam()
            SoulWarsGame.seatRefusal(player, team)?.let { sendMessage(player, it); return }
            player.properties.teleportLocation = team.waitingRoom.randomWalkableLoc
        }

        /** A base's barrier: its own team only; a ghost waits out its seconds first. */
        fun passBaseBarrier(player: Player, team: SoulWarsTeam) {
            if (SoulWarsGame.teamOf(player) != team) {
                sendMessage(player, "Only the ${team.teamName} team may pass this barrier.")
                return
            }
            val inRoom = team.spawnRoom.insideBorder(player.location)
            if (inRoom && SoulWarsGame.isGhost(player)) {
                sendMessage(player, "You can't leave until you are alive again.")
                return
            }
            cross(player, team.baseBarrier, team.baseOut, inRoom)
        }

        /** A graveyard pen's barrier: the risen walk out once they are alive; nobody walks in. */
        fun passGraveBarrier(player: Player, g: Graveyard) {
            val inPen = g.pen.insideBorder(player.location)
            if (!inPen) {
                sendMessage(player, "Only the dead rise here; you can't go in.")
                return
            }
            if (SoulWarsGame.isGhost(player)) {
                sendMessage(player, "You can't leave until you are alive again.")
                return
            }
            val dy = if (g == Graveyard.WEST) 1 else -1 // west's wall is on its tile's south edge, east's on its north edge
            cross(player, g.barrier.transform(0, -dy, 0), g.barrier, true)
        }

        /** Take [n] of [item] from a supply table, as many as fit. */
        fun take(player: Player, item: Int, n: Int) {
            if (SoulWarsGame.teamOf(player) == null) return
            val count = minOf(n, freeSlots(player))
            if (count <= 0) {
                sendMessage(player, "You don't have enough inventory space.")
                return
            }
            addItem(player, item, count)
        }

        /** The 2010 wiki: one barricade in hand at a time. */
        fun takeBarricade(player: Player) {
            if (SoulWarsGame.teamOf(player) == null) return
            if (inInventory(player, SoulWars.BARRICADE)) {
                sendMessage(player, "You can only carry one barricade at a time.")
                return
            }
            take(player, SoulWars.BARRICADE, 1)
        }

        /** Bandages: a tenth of the hitpoints, poison cured, half the run energy back (the 2010 wiki). Never on the unhurt. */
        fun bandage(player: Player, target: Player): Boolean {
            if (target.skills.lifepoints >= target.skills.maximumLifepoints) {
                sendMessage(player, if (target == player) "You don't need healing." else "${target.username} doesn't need healing.")
                return false
            }
            heal(target, maxOf(1, target.skills.maximumLifepoints / 10))
            curePoison(target)
            target.settings.updateRunEnergy(-50.0)
            animate(player, 881)
            if (target != player) {
                sendMessage(target, "${player.username} heals you with bandages.")
                SoulWarsGame.addActivity(player, SoulWarsGame.ACTIVITY_ACT)
            }
            return true
        }

        /** A barricade set up where the player stands: the team's tenth at most, one a tile, not in a spawn room or pen. */
        fun setUpBarricade(player: Player, item: Item) {
            val team = SoulWarsGame.teamOf(player) ?: return
            val list = SoulWarsGame.barricades.getValue(team)
            if (list.size >= SoulWars.MAX_BARRICADES) {
                sendMessage(player, "Your team already has ${SoulWars.MAX_BARRICADES} barricades set up.")
                return
            }
            val here = player.location
            val blocked = SoulWarsTeam.values().any { it.spawnRoom.insideBorder(here) } || Graveyard.values().any { it.pen.insideBorder(here) } ||
                RegionManager.getLocalNPCs(here, 0).any { it.location == here }
            if (blocked) {
                sendMessage(player, "You can't set up a barricade here.")
                return
            }
            if (!removeItem(player, item)) return
            list.add(SoulWarsBarricade.spawn(team, here))
            sendMessage(player, "You set up a barricade.")
        }

        /** An explosive potion on a barricade: gone in one blast. */
        fun explode(player: Player, potion: Item, barricade: NPC) {
            if (!removeItem(player, potion)) return
            sendGraphics(157, barricade.location)
            SoulWarsBarricade.destroy(barricade)
            sendMessage(player, "You blow the barricade up.")
        }

        /** Bones, fragments, barricades and potions pass to a teammate when used on them (the island has no trade). */
        fun give(player: Player, item: Item, target: Player): Boolean {
            if (SoulWarsGame.teamOf(target) == null || SoulWarsGame.teamOf(target) != SoulWarsGame.teamOf(player)) {
                sendMessage(player, "You can only give this to a member of your own team.")
                return false
            }
            if (item.id == SoulWars.BARRICADE && inInventory(target, SoulWars.BARRICADE)) {
                sendMessage(player, "${target.username} is already carrying a barricade.")
                return false
            }
            val n = if (item.definition.isStackable) amountInInventory(player, item.id) else 1
            if (!target.inventory.hasSpaceFor(Item(item.id, n))) {
                sendMessage(player, "${target.username} has no room for it.")
                return false
            }
            if (!removeItem(player, Item(item.id, n))) return false
            target.inventory.add(Item(item.id, n))
            sendMessage(player, "You give ${target.username} the ${item.name.lowercase()}.")
            sendMessage(target, "${player.username} gives you ${if (n > 1) "$n ${item.name.lowercase()}s" else "some ${item.name.lowercase()}"}.")
            return true
        }
    }

    override fun defineListeners() {
        // ---- the way in and out ----
        on(SoulWars.SOUL_WARS_PORTAL, IntType.SCENERY, "enter") { player, _ ->
            player.properties.teleportLocation = SoulWars.CAMP.randomWalkableLoc
            return@on true
        }
        on(SoulWars.EDGEVILLE_PORTAL, IntType.SCENERY, "leave-area") { player, _ ->
            player.properties.teleportLocation = SoulWars.EDGEVILLE_ARRIVAL
            return@on true
        }
        on(SoulWars.BANK_CHEST, IntType.SCENERY, "use") { player, _ -> openBankAccount(player); return@on true }

        // ---- the camp ----
        for (team in SoulWarsTeam.values()) {
            on(team.lobbyBarrierId, IntType.SCENERY, "pass") { player, _ -> passLobbyBarrier(player, team); return@on true }
            on(team.baseBarrierId, IntType.SCENERY, "pass") { player, _ -> passBaseBarrier(player, team); return@on true }
            on(team.leavePortal, IntType.SCENERY, "leave-game") { player, _ ->
                if (SoulWarsGame.teamOf(player) != null) SoulWarsGame.desert(player)
                return@on true
            }
            on(team.bandageTable, IntType.SCENERY, "take-from") { player, _ -> take(player, SoulWars.BANDAGES, 1); return@on true }
            on(team.potionTable, IntType.SCENERY, "take-from") { player, _ -> take(player, SoulWars.EXPLOSIVE_POTION, 1); return@on true }
            on(intArrayOf(team.bandageTable, team.potionTable), IntType.SCENERY, "take-x") { player, node ->
                val item = if (node.id == team.bandageTable) SoulWars.BANDAGES else SoulWars.EXPLOSIVE_POTION
                val last = getAttribute(player, TAKE_X, 0)
                sendInputDialogue(player, true, if (last > 0) "Enter amount (Enter for $last):" else "Enter amount:") { value ->
                    val n = (value as? Int ?: value.toString().toIntOrNull() ?: 0).let { if (it <= 0) last else it }
                    if (n > 0) { setAttribute(player, TAKE_X, n); take(player, item, n) }
                }
                return@on true
            }
            on(team.barricadeTable, IntType.SCENERY, "take-from") { player, _ -> takeBarricade(player); return@on true }
        }
        on(SoulWars.BALANCE_PORTAL, IntType.SCENERY, "join-team") { player, _ -> joinBalanced(player); return@on true }
        for (g in Graveyard.values()) on(intArrayOf(g.neutral, g.blue, g.red), IntType.SCENERY, "pass") { player, _ -> passGraveBarrier(player, g); return@on true }

        // ---- the field ----
        onUseWith(IntType.SCENERY, SoulWars.SOUL_FRAGMENT, SoulWars.OBELISK, SoulWars.OBELISK_BLUE, SoulWars.OBELISK_RED) { player, _, _ ->
            SoulWarsGame.offerFragments(player)
            return@onUseWith true
        }
        on(SoulWars.BONES, IntType.ITEM, "bury") { player, node -> SoulWarsGame.buryBones(player, node.asItem()); return@on true }
        on(SoulWars.BANDAGES, IntType.ITEM, "heal") { player, node ->
            if (bandage(player, player)) removeItem(player, Item(node.id, 1))
            return@on true
        }
        on(SoulWars.BARRICADE, IntType.ITEM, "set-up") { player, node -> setUpBarricade(player, node.asItem()); return@on true }
        onUseWith(IntType.NPC, SoulWars.EXPLOSIVE_POTION, SoulWars.BARRICADE_BLUE, SoulWars.BARRICADE_RED) { player, used, with ->
            explode(player, used.asItem(), with as NPC)
            return@onUseWith true
        }
        onUseWithPlayer(SoulWars.BANDAGES) { player, used, with ->
            val target = with as? Player ?: return@onUseWithPlayer false
            if (SoulWarsGame.teamOf(target) == null || SoulWarsGame.teamOf(target) != SoulWarsGame.teamOf(player)) {
                sendMessage(player, "You can only heal your own team.")
                return@onUseWithPlayer true
            }
            if (bandage(player, target)) removeItem(player, Item(used.id, 1))
            return@onUseWithPlayer true
        }
        onUseWithPlayer(SoulWars.BONES, SoulWars.SOUL_FRAGMENT, SoulWars.BARRICADE, SoulWars.EXPLOSIVE_POTION) { player, used, with ->
            (with as? Player)?.let { give(player, used.asItem(), it) }
            return@onUseWithPlayer true
        }
        on(SoulWars.GUIDE, IntType.ITEM, "read", "game-help") { player, _ -> openDialogue(player, SoulWarsGuide()); return@on true }
    }
}
