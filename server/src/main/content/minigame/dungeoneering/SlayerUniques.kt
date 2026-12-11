package content.minigame.dungeoneering

import core.api.EquipmentSlot
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills

/**
 * What the Slayer creatures' uniques do when worn (each item's RuneScape Wiki page; their data is in item_configs.json,
 * the daggers' passive in [Supplies.iceDagger], the necklace's in [BloodNecklace]).
 */
object SlayerUniques {
    private fun wears(p: Player, slot: EquipmentSlot, name: String) = p.equipment[slot.ordinal]?.name?.startsWith(name) == true

    /**
     * The floors' humanoids ([Monsters]' names; ours, the page lists none): the shadow silk hood's wearer is "invisible
     * to humanoids other than forgotten mages, necromancers and bosses".
     */
    val HUMANOIDS = setOf("Forgotten warrior", "Forgotten ranger", "Mysterious shade", "Ice warrior", "Thrower troll", "Ice giant", "Ice troll",
        "Earth warrior", "Hobgoblin", "Zombie", "Skeleton", "Giant skeleton", "Hill giant", "Brute", "Fire giant", "Ghost", "Ankou",
        "Reborn mage", "Reborn warrior")

    /** [npc] does not see [target]: a humanoid, and the target wears the shadow silk hood. One it has hit is seen (the monster's own check). */
    fun hidden(npc: NPC, target: Entity): Boolean =
        target is Player && npc.name.trim() in HUMANOIDS && wears(target, EquipmentSlot.HEAD, "Shadow silk hood")

    /** The Doomcore staff's magic damage: the chaotic staff's 20%, the most a Daemonheim staff gives here (ours: no page of 2010-2012 has the number). */
    const val DOOMCORE = 0.20

    fun doomcore(p: Player) = if (wears(p, EquipmentSlot.WEAPON, "Doomcore staff")) DOOMCORE else 0.0

    /**
     * The Hexhunter bow's ranged damage multiplier against [victim]: before 2012 it "rose with the opponent's Magic
     * level". Ours: 1% for every 4 Magic levels, 25% at most (level 100 and over).
     */
    @JvmStatic fun hexhunter(attacker: Entity?, victim: Entity?): Double {
        if (attacker !is Player || victim == null || !wears(attacker, EquipmentSlot.WEAPON, "Hexhunter bow")) return 1.0
        return 1.0 + minOf(victim.skills.getLevel(Skills.MAGIC), 100) / 400.0
    }
}
