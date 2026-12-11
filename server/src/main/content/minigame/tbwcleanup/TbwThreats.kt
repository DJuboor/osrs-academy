package content.minigame.tbwcleanup

import content.data.Quests
import content.data.consumables.Consumables
import core.api.*
import core.game.consumable.Cake
import core.game.consumable.Food
import core.game.consumable.HalfableFood
import core.game.consumable.Potion
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * What jumps out of the jungle. Event NPCs vanish if left alone (broodoo victims linger for 50 minutes), drop only what
 * the cleanup gives (tribesmen just bones, mosquitoes proboscis, broodoo victims their masks) and pay favour to whoever
 * kills them. Jungle spiders around the village pay favour too, once Murcaily has paid you once.
 */
class TbwThreats : NPCBehavior(*THREATS) {

    override fun tick(self: NPC): Boolean {
        if (getAttribute(self, ATTR_SPAWNED, false)) {
            val age = getWorldTicks() - getAttribute(self, ATTR_SPAWNED_AT, getWorldTicks())
            val limit = if (self.id in BROODOO) BROODOO_LIFE else IDLE_LIFE
            if (age > limit && !self.inCombat()) poofClear(self)
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        // Broodoo victims shrug off ordinary blows; their cure is what hurts them.
        if (self.id in BROODOO && state.estimatedHit > 3) state.estimatedHit = 3
    }

    override fun afterDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (getAttribute(self, ATTR_SPAWNED, false)) setAttribute(self, ATTR_SPAWNED_AT, getWorldTicks())
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        // Their magic now and then drains a combat stat, unless the victim prays against magic (the hit is then 0).
        if (self.id !in BROODOO || victim !is Player || state.estimatedHit <= 0) return
        val last = getAttribute(self, "tbwcu:drain", 0)
        if (getWorldTicks() - last < 25 || RandomFunction.random(4) != 0) return
        setAttribute(self, "tbwcu:drain", getWorldTicks())
        val skill = DRAINED.random()
        victim.skills.drainLevel(skill, 0.05 + RandomFunction.random(6) / 100.0, 0.3)
        sendMessage(victim, "You feel weakened.")
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val spawned = getAttribute(self, ATTR_SPAWNED, false)
        when (self.id) {
            2493 -> { drops.clear(); drops.add(Item(Items.PROBOSCIS_6319, 1)) }
            2494 -> { drops.clear(); drops.add(Item(Items.PROBOSCIS_6319, 3)) }
            2495 -> { drops.clear(); drops.add(Item(Items.PROBOSCIS_6319, 5)) }
            BROODOO_GREEN -> { drops.clear(); drops.add(Item(Items.TRIBAL_MASK_6335)) }
            BROODOO_YELLOW -> { drops.clear(); drops.add(Item(Items.TRIBAL_MASK_6337)) }
            BROODOO_WHITE -> { drops.clear(); drops.add(Item(Items.TRIBAL_MASK_6339)) }
            2497 -> if (spawned) { drops.clear(); drops.add(Item(Items.BONES_526)) }
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer is Player) {
            when (self.id) {
                2493 -> rewardXP(killer, Skills.AGILITY, 17.5)
                2494 -> rewardXP(killer, Skills.AGILITY, 35.0)
                2495 -> rewardXP(killer, Skills.AGILITY, 75.0)
            }
            val spawned = getAttribute(self, ATTR_SPAWNED, false)
            val wildSpider = !spawned && self.id in SPIDERS && inBorders(self, TbwCleanup.VILLAGE) &&
                getAttribute(killer, TbwCleanup.ATTR_CLAIMED, false)
            if (spawned || wildSpider) TbwCleanup.award(killer, favourFor(self.id))
        }
        if (getAttribute(self, ATTR_SPAWNED, false)) self.clear()
    }

    companion object {
        const val ATTR_SPAWNED = "tbwcu:spawned"
        const val ATTR_SPAWNED_AT = "tbwcu:spawnedAt"
        const val BROODOO_GREEN = 2499   // died of poison: antipoisons hurt it
        const val BROODOO_YELLOW = 2501  // died of disease: Relicym's balm or sanfew serum
        const val BROODOO_WHITE = 2503   // starved: food
        val BROODOO = intArrayOf(BROODOO_GREEN, BROODOO_YELLOW, BROODOO_WHITE)
        val SPIDERS = intArrayOf(62, 2491, 2492)
        val THREATS = intArrayOf(62, 2489, 2491, 2492, 2493, 2494, 2495, 2497) + BROODOO
        private const val IDLE_LIFE = 200
        private const val BROODOO_LIFE = 5000 // 50 minutes (Mod Ash)
        private val DRAINED = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)

        fun favourFor(id: Int): Int = when (id) {
            in SPIDERS, 2497 -> RandomFunction.random(10, 21)
            in BROODOO -> 30
            else -> 10
        }
    }
}

/** Curing a broodoo victim to death, and insect repellent on the mosquitoes. */
class TbwThreatItems : InteractionListener {
    override fun defineListeners() {
        onUseAnyWith(IntType.NPC, TbwThreats.BROODOO_GREEN) { player, used, with ->
            val max = POISON_CURES.entries.firstOrNull { used.id in it.key }?.value
            if (max == null) { sendMessage(player, "Nothing interesting happens."); return@onUseAnyWith true }
            cure(player, used, with.asNpc(), RandomFunction.random(max + 1), Skills.HERBLORE,
                "You offer the poison cure to the broodoo victim... The entity snatches the potion and drinks some.")
            true
        }
        onUseAnyWith(IntType.NPC, TbwThreats.BROODOO_YELLOW) { player, used, with ->
            if (used.id !in BALMS && used.id !in SANFEW) { sendMessage(player, "Nothing interesting happens."); return@onUseAnyWith true }
            cure(player, used, with.asNpc(), RandomFunction.random(31), Skills.HERBLORE,
                "You offer the cure to the broodoo victim... The entity snatches the potion and drinks some.")
            true
        }
        onUseAnyWith(IntType.NPC, TbwThreats.BROODOO_WHITE) { player, used, with ->
            val food = Consumables.getConsumableById(used.id)?.consumable
            if (food == null || (food !is Food && food !is Cake && food !is HalfableFood) || food.getHealthEffectValue(player) <= 0) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseAnyWith true
            }
            val damage = if (used.id in FRUIT_AND_VEG) RandomFunction.random(10, 36) else RandomFunction.random(food.getHealthEffectValue(player) + 1)
            cure(player, used, with.asNpc(), damage, Skills.COOKING, "The entity swiftly takes the food and devours it.")
            true
        }
        onUseWith(IntType.NPC, Items.INSECT_REPELLENT_28, 2493, 2494, 2495) { player, _, with ->
            val npc = with.asNpc()
            if (!getAttribute(npc, "tbwcu:repelled", false)) {
                setAttribute(npc, "tbwcu:repelled", true)
                for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC)) {
                    npc.skills.setLevel(skill, (npc.skills.getStaticLevel(skill) + 1) / 2)
                }
                lock(npc, 10)
            }
            sendMessage(player, "You spray the insect repellent at the mosquitoes. They seem dazed.")
            true
        }
    }

    /** Uses one dose or bite of [used] on the victim for [damage], with twice the damage as XP in [skill]. */
    private fun cure(player: Player, used: Node, npc: NPC, damage: Int, skill: Int, message: String) {
        val item = used.asItem()
        val slot = player.inventory.getSlot(item)
        if (slot < 0) return
        val consumable = Consumables.getConsumableById(item.id)?.consumable
        val ids = consumable?.getIds() ?: intArrayOf(item.id)
        val idx = ids.indexOf(item.id)
        val next = when {
            idx >= 0 && idx + 1 < ids.size -> ids[idx + 1]
            consumable is Potion -> Items.VIAL_229
            else -> -1
        }
        if (item.amount > 1 || next == -1) player.inventory.remove(Item(item.id, 1), slot, true)
        else player.inventory.replace(Item(next, 1), slot)
        if (item.amount > 1 && next != -1) addItemOrDrop(player, next)
        animate(player, 881)
        sendMessage(player, message)
        impact(npc, damage)
        val trained = skill != Skills.HERBLORE || isQuestComplete(player, Quests.DRUIDIC_RITUAL)
        if (damage > 0 && trained) rewardXP(player, skill, damage * 2.0)
        if (!npc.inCombat()) npc.attack(player)
    }

    companion object {
        private val ANTIPOISON = intArrayOf(Items.ANTIPOISON4_2446, Items.ANTIPOISON3_175, Items.ANTIPOISON2_177, Items.ANTIPOISON1_179)
        private val SUPER_ANTIPOISON = intArrayOf(Items.SUPER_ANTIPOISON4_2448, Items.SUPER_ANTIPOISON3_181, Items.SUPER_ANTIPOISON2_183, Items.SUPER_ANTIPOISON1_185)
        private val ANTIDOTE_PLUS = intArrayOf(Items.ANTIPOISON_PLUS4_5943, Items.ANTIPOISON_PLUS3_5945, Items.ANTIPOISON_PLUS2_5947, Items.ANTIPOISON_PLUS1_5949)
        private val ANTIDOTE_PLUS_PLUS = intArrayOf(Items.ANTIPOISON_PLUS_PLUS4_5952, Items.ANTIPOISON_PLUS_PLUS3_5954, Items.ANTIPOISON_PLUS_PLUS2_5956, Items.ANTIPOISON_PLUS_PLUS1_5958)
        val SANFEW = intArrayOf(Items.SANFEW_SERUM4_10925, Items.SANFEW_SERUM3_10927, Items.SANFEW_SERUM2_10929, Items.SANFEW_SERUM1_10931)
        val BALMS = intArrayOf(Items.RELICYMS_BALM4_4842, Items.RELICYMS_BALM3_4844, Items.RELICYMS_BALM2_4846, Items.RELICYMS_BALM1_4848)
        /** Max damage by poison cure (OSRS wiki table). */
        val POISON_CURES = mapOf(ANTIPOISON to 20, SUPER_ANTIPOISON to 30, SANFEW to 30, ANTIDOTE_PLUS to 40, ANTIDOTE_PLUS_PLUS to 50)
        /** Fruit and vegetables hit hardest (10-35, Mod Ash); other food up to what it heals. */
        val FRUIT_AND_VEG = intArrayOf(
            Items.CABBAGE_1965, Items.ONION_1957, Items.POTATO_1942, Items.TOMATO_1982, Items.SWEETCORN_5986, Items.BANANA_1963,
            Items.SLICED_BANANA_3162, Items.ORANGE_2108, Items.ORANGE_CHUNKS_2110, Items.ORANGE_SLICES_2112, Items.PINEAPPLE_2114,
            Items.PINEAPPLE_CHUNKS_2116, Items.PINEAPPLE_RING_2118, Items.STRAWBERRY_5504, Items.WATERMELON_5982,
            Items.WATERMELON_SLICE_5984, Items.COOKING_APPLE_1955, Items.CALQUAT_FRUIT_5980,
        )
    }
}
