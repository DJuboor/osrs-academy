package content.quest.recipefordisaster

import content.data.Quests
import content.quest.recipefordisaster.RecipeForDisaster.Companion.ATTR_FIGHT
import content.quest.recipefordisaster.RecipeForDisaster.Companion.COMPLETE
import content.quest.recipefordisaster.RecipeForDisaster.Companion.FINAL_BOSSES
import content.quest.recipefordisaster.RecipeForDisaster.Companion.PORTAL
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.requirement.QuestReq
import core.game.requirement.QuestRequirements
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Defeating the Culinaromancer: his dimension is plane 2 of region 7507 (an open floor 1887-1913 x 5345-5367 with
 * four portals back at its edges, read off world 8), copied for each player who enters. He sets five champions of
 * past quests on you one at a time (Agrith-Na-Na, Flambeed, Karamel, Dessourt, the Gelatinnoth Mother) and comes
 * himself when they are gone; prayers do nothing there. Progress through the five is the ATTR_FIGHT attribute, so a
 * trip out to the bank keeps the kills.
 */
object CulinaromancersDimension {
    const val REGION = 7507
    val CENTRE = Location(1900, 5356, 2)
    val PORTALS = listOf(Location(1889, 5355, 2), Location(1899, 5366, 2), Location(1900, 5345, 2), Location(1910, 5356, 2))
    const val ATTR_WARNED = "/save:rfd:portal-warned"
    const val ATTR_INSTANCE = "rfd:arena"                 // the player's copy of the region, while inside
    const val ATTR_BOSS = "rfd:arena-boss"                // the champion fighting the player
    const val BOSS_OFFSET_Y = -4

    val TAUNTS = mapOf(
        NPCs.AGRITH_NA_NA_3493 to ("You DARE come HERE?!?!" to "Say hello to my little friend!"),
        NPCs.FLAMBEED_3494 to ("You will regret following me!" to "I will not be thwarted by you!"),
        NPCs.KARAMEL_3495 to ("You should not meddle in affairs that do not concern you!" to "I have waited a long time for my revenge!"),
        NPCs.DESSOURT_3496 to ("This will be your death!" to "Let's see how you deal with this!"),
        NPCs.GELATINNOTH_MOTHER_3497 to ("I still have a few tricks left!" to "You've been lucky so far, but no more!")
    )

    fun canEnter(player: Player): String? = when {
        RecipeForDisaster.stage(player) < PORTAL -> "Nothing happens."
        RecipeForDisaster.stage(player) >= COMPLETE -> "The portal has closed for good; the Culinaromancer is no more."
        player.questRepository.points < 175 -> "You need 175 quest points to access this portal."
        !hasRequirement(player, QuestReq(QuestRequirements.DESERT), false) -> "You need to have completed Desert Treasure to access this portal."
        !hasRequirement(player, QuestReq(QuestRequirements.HORROR_DEEP), false) -> "You need to have completed Horror from the Deep to access this portal."
        else -> null
    }

    /** A private copy of the dimension; the next champion waits inside. */
    fun enter(player: Player) {
        val region = DynamicRegion.create(REGION)
        CulinaromancersDimensionZone().zone.register(getRegionBorders(region.id))
        val base = region.baseLocation
        setAttribute(player, ATTR_INSTANCE, base)
        teleport(player, local(base, CENTRE))
        runTask(player, 2) { nextChampion(player, base) }
    }

    fun local(base: Location, global: Location) = base.transform(global.x - 1856, global.y - 5312, global.z)
    fun leave(player: Player) {
        removeAttribute(player, ATTR_INSTANCE)
        getAttribute<NPC?>(player, ATTR_BOSS, null)?.let { if (it.isActive) poofClear(it) }
        removeAttribute(player, ATTR_BOSS)
        teleport(player, DiningRoom.CASTLE_ROOM)
    }

    /** The Culinaromancer calls his next champion, or faces you himself after the fifth. */
    fun nextChampion(player: Player, base: Location) {
        val beaten = getAttribute(player, ATTR_FIGHT, 0)
        val id = if (beaten < FINAL_BOSSES.size) FINAL_BOSSES[beaten] else NPCs.CULINAROMANCER_3400
        val boss = NPC.create(id, local(base, CENTRE).transform(0, BOSS_OFFSET_Y, 0))
        boss.isRespawn = false
        boss.isAggressive = true
        boss.init()
        setAttribute(boss, "rfd:owner", player.username)
        setAttribute(player, ATTR_BOSS, boss)
        if (beaten < FINAL_BOSSES.size) {
            val (line, shout) = TAUNTS[id]!!
            sendNPCDialogue(player, NPCs.CULINAROMANCER_3400, line, ChatAnim.FURIOUS)
            runTask(player, 2) { boss.sendChat(shout); boss.attack(player) }
        } else {
            sendNPCDialogue(player, NPCs.CULINAROMANCER_3400, "It seems I will have to deal with you myself!", ChatAnim.FURIOUS)
            runTask(player, 2) { boss.attack(player) }
        }
    }

    fun championBeaten(player: Player, boss: NPC) {
        val base = getAttribute<Location?>(player, ATTR_INSTANCE, null) ?: return
        if (boss.id == NPCs.CULINAROMANCER_3400) {
            sendMessage(player, "His head and chest inflate before popping into a variety of desserts that go flying everywhere.")
            for (dessert in intArrayOf(Items.CAKE_1891, Items.CHOCOLATE_CAKE_1897, Items.CHOCOLATE_BAR_1973, Items.BANANA_1963)) core.game.node.item.GroundItemManager.create(Item(dessert), boss.location.transform(RandomFunction.random(-1, 1), RandomFunction.random(-1, 1), 0), player)
            runWorldTask(3) { sendNPCDialogue(player, NPCs.GYPSY_3385, "Good work ${player.username}! I think that will be the last we'll see of him! You'd better come back now.", ChatAnim.HAPPY) }
            runWorldTask(7) { closeDialogue(player); leave(player); finishQuest(player, Quests.RECIPE_FOR_DISASTER) }
            return
        }
        setAttribute(player, ATTR_FIGHT, getAttribute(player, ATTR_FIGHT, 0) + 1)
        val last = getAttribute(player, ATTR_FIGHT, 0) == FINAL_BOSSES.size
        sendNPCDialogue(player, NPCs.CULINAROMANCER_3400, if (last) "You have caused me enough grief! I guess I'll have to finish you off myself!" else "NOOOooo...", if (last) ChatAnim.FURIOUS else ChatAnim.SCARED)
        runTask(player, 4) { if (getAttribute<Location?>(player, ATTR_INSTANCE, null) == base) nextChampion(player, base) }
    }
}

/** His dimension: no prayer, no followers, no cannons, no teleports out other than the portals. */
class CulinaromancersDimensionZone : core.api.MapArea {
    override fun defineAreaBorders(): Array<ZoneBorders> = arrayOf(ZoneBorders(1856, 5312, 1919, 5375, 2, true))
    override fun getRestrictions() = arrayOf(ZoneRestriction.FOLLOWERS, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS)

    override fun areaEnter(entity: Entity) {
        val player = entity as? Player ?: return
        player.skills.setPrayerPoints(0.0)
        player.prayer.reset()
        sendMessage(player, "The gods cannot reach you here. Your prayers are useless.")
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (player.skills.prayerPoints > 0) { player.skills.setPrayerPoints(0.0); player.prayer.reset() }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        val player = entity as? Player ?: return
        getAttribute<NPC?>(player, CulinaromancersDimension.ATTR_BOSS, null)?.let { if (it.isActive) poofClear(it) }
        removeAttribute(player, CulinaromancersDimension.ATTR_BOSS)
        removeAttribute(player, CulinaromancersDimension.ATTR_INSTANCE)
    }
}

class RfdFightListeners : InteractionListener {
    override fun defineListeners() {
        on(DiningRoom.CASTLE_PORTAL, IntType.SCENERY, "use") { player, _ ->
            val refusal = CulinaromancersDimension.canEnter(player)
            if (refusal != null) { sendMessage(player, refusal); return@on true }
            if (!getAttribute(player, CulinaromancersDimension.ATTR_WARNED, false)) {
                setAttribute(player, CulinaromancersDimension.ATTR_WARNED, true)
                sendNPCDialogueLines(player, NPCs.GYPSY_3385, ChatAnim.WORRIED, false, "${player.username}, I must warn you, inside that dimension you will", "have no assistance from the gods, and your prayers will not", "work at all!")
                addDialogueAction(player) { p, _ ->
                    sendNPCDialogue(p, NPCs.GYPSY_3385, "Also be aware that he will use his powers to draw upon the might of foes you have fought before, and that dimensional instability means that your lost items will be irretrievable should you die...", ChatAnim.WORRIED)
                    addDialogueAction(p) { p2, _ -> sendNPCDialogue(p2, NPCs.GYPSY_3385, "Take care, I suspect the Culinaromancer will not give up so easily!", ChatAnim.WORRIED) }
                }
                return@on true
            }
            CulinaromancersDimension.enter(player)
            return@on true
        }
        on(DiningRoom.ARENA_PORTAL, IntType.SCENERY, "use") { player, _ ->
            CulinaromancersDimension.leave(player)
            sendMessage(player, "You step through the portal and find yourself back in Lumbridge Castle.")
            return@on true
        }
    }
}

/** The five champions and the Culinaromancer: each fights only its player, and its death calls the next. */
class CulinaromancerChampionBehavior : NPCBehavior(NPCs.AGRITH_NA_NA_3493, NPCs.FLAMBEED_3494, NPCs.KARAMEL_3495, NPCs.DESSOURT_3496, NPCs.GELATINNOTH_MOTHER_3497, NPCs.GELATINNOTH_MOTHER_3498, NPCs.GELATINNOTH_MOTHER_3499, NPCs.GELATINNOTH_MOTHER_3500, NPCs.GELATINNOTH_MOTHER_3501, NPCs.GELATINNOTH_MOTHER_3502, NPCs.CULINAROMANCER_3400) {
    private val mothers = intArrayOf(NPCs.GELATINNOTH_MOTHER_3497, NPCs.GELATINNOTH_MOTHER_3498, NPCs.GELATINNOTH_MOTHER_3499, NPCs.GELATINNOTH_MOTHER_3500, NPCs.GELATINNOTH_MOTHER_3501, NPCs.GELATINNOTH_MOTHER_3502)
    private val airSpells = intArrayOf(1, 10, 24, 45)
    private val waterSpells = intArrayOf(4, 14, 27, 48)
    private val earthSpells = intArrayOf(6, 17, 33, 52)
    private val fireSpells = intArrayOf(8, 20, 38, 55)

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, "rfd:owner", ""))

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && attacker.username != getAttribute(self, "rfd:owner", "")) { if (shouldSendMessage) sendMessage(attacker, "That is someone else's fight."); return false }
        return true
    }

    override fun tick(self: NPC): Boolean {
        val player = owner(self) ?: return true
        if (!player.isActive || player.location.z != self.location.z || !player.location.withinDistance(self.location, 30)) { poofClear(self); return true }
        if (!self.properties.combatPulse.isAttacking && !self.inCombat()) self.attack(player)
        when (self.id) {
            // Agrith-Na-Na pulls a runner back to him
            NPCs.AGRITH_NA_NA_3493 -> if (self.location.getDistance(player.location) > 8 && getWorldTicks() % 5 == 0) {
                teleport(player, self.location.transform(1, 0, 0)); sendMessage(player, "Agrith-Na-Na drags you back to him!")
            }
            // The Gelatinnoth Mother changes colour, and with it what hurts her
            in mothers -> if (getWorldTicks() % 30 == 0) self.transform(mothers[RandomFunction.random(mothers.size)])
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (self.id !in mothers || attacker !is Player) return
        val style = state.style ?: attacker.properties.combatPulse.style
        val spell = state.spell?.spellId
        val weak = when (self.id) {
            NPCs.GELATINNOTH_MOTHER_3497 -> style == CombatStyle.MAGIC && spell != null && spell in airSpells
            NPCs.GELATINNOTH_MOTHER_3498 -> style == CombatStyle.MAGIC && spell != null && spell in waterSpells
            NPCs.GELATINNOTH_MOTHER_3499 -> style == CombatStyle.MAGIC && spell != null && spell in fireSpells
            NPCs.GELATINNOTH_MOTHER_3500 -> style == CombatStyle.MAGIC && spell != null && spell in earthSpells
            NPCs.GELATINNOTH_MOTHER_3501 -> style == CombatStyle.RANGE
            else -> style == CombatStyle.MELEE
        }
        if (!weak) state.neutralizeHits()
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        when (self.id) {
            // Flambeed's heat: without ice gloves you can't hold a weapon
            NPCs.FLAMBEED_3494 -> if (!inEquipment(player, Items.ICE_GLOVES_1580)) {
                val weapon = getItemFromEquipment(player, EquipmentSlot.WEAPON)
                if (weapon != null && player.equipment.remove(weapon)) {
                    if (!player.inventory.add(weapon)) core.game.node.item.GroundItemManager.create(weapon, player.location, player)
                    sendMessage(player, "Flambeed's heat is too much: you drop your weapon! You need ice gloves to hold anything near him.")
                }
            }
            // Karamel's cold saps your skills; his blows themselves do nothing
            NPCs.KARAMEL_3495 -> {
                if (state.style == CombatStyle.MELEE) state.neutralizeHits()
                else if (RandomFunction.random(4) == 0) {
                    for (skill in intArrayOf(core.game.node.entity.skill.Skills.ATTACK, core.game.node.entity.skill.Skills.STRENGTH, core.game.node.entity.skill.Skills.DEFENCE)) player.skills.setLevel(skill, maxOf(1, player.skills.getLevel(skill) - 2))
                    sendMessage(player, "Karamel's cold drains your strength.")
                }
            }
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        CulinaromancersDimension.championBeaten(player, self)
    }
}
