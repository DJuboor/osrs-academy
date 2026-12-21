package content.skill.magic

import core.game.node.entity.combat.spell.CombinationRune
import core.game.node.entity.combat.spell.MagicStaff
import core.game.node.entity.combat.spell.Runes
import core.game.node.entity.player.Player
import core.game.node.item.Item
import kotlin.math.min

object SpellUtils {
    /**
     * Validates that the spell packet's interface matches the player's actual server-side spellbook.
     * This prevents exploits where the client has a stale spellbook interface (e.g., after Spellbook Swap reverts).
     * @param player The player casting the spell
     * @param packetInterfaceId The interface ID from the client's spell packet
     * @return true if the interfaces match (valid), false if there's a client/server desync
     */
    @JvmStatic
    fun validateSpellbookInterface(player : Player, packetInterfaceId : Int) : Boolean {
	val actualSpellbook = player.spellBookManager.spellBook
	return packetInterfaceId == actualSpellbook
    }
    fun usingStaff(p: Player, rune: Int): Boolean {
        content.minigame.dungeoneering.DgSpellbook.staff(p, rune)?.let { return it } // academy: Daemonheim's runes, Daemonheim's staves
        if (rune == 555 && content.minigame.dungeoneering.RewardRunes.tome(p)) return true // academy: the tome of frost, endless water runes
        val weapon = p.equipment[3] ?: return false
        val staff = MagicStaff.forId(rune) ?: return false
        val staves = staff.staves
        for (id in staves) {
            if (weapon.id == id) {
                return true
            }
        }
        return false
    }

    /**
     * Validates if the player has the necessary runes to cast a spell.
     *
     * If the player is able to cast the spell, the "spell:runes" attribute will be set to the list of items that should
     * be removed from the player's inventory after successfully casting the spell. This accounts for staves and
     * combination runes.
     *
     * @param p The player casting the spell
     * @param runes The runes and other items required to cast the spell
     * @return null if the player can cast the spell or an Item representing at least one of the runes the player is missing
     */
    @JvmStatic
    fun hasRunes(p: Player, spellRunes: Array<Item>): Item? = checkRunes(p, spellRunes, true)

    /** Read-only rune check for travel previews. Leave any cast already in progress alone. */
    fun missingRune(p: Player, spellRunes: Array<Item>): Item? = checkRunes(p, spellRunes, false)

    private fun checkRunes(p: Player, spellRunes: Array<Item>, record: Boolean): Item? {
        val runes = content.minigame.dungeoneering.DgSpellbook.runes(p, spellRunes) // academy: the Daemonheim spellbook casts with Daemonheim's runes
        val cost = HashMap<Int, Int>()
        // `runes` are mostly actual runes but occasionally other items like staves or unpowered orbs
        for (rune in runes) {
            if (usingStaff(p, rune.id)) continue
            cost[rune.id] = cost.getOrDefault(rune.id, 0) + rune.amount
        }

        val toRemove = ArrayList<Item>()

        // Combination runes are used before elemental runes.
        // https://runescape.wiki/w/Runecrafting?oldid=2618332#Function_and_Usage_of_Combination_Runes:
        for (combo in CombinationRune.values()) {
            val available = content.skill.slayer.RunePouchSpells.available(p, combo.id) // academy: and from a carried rune pouch
            if (combo.standsInForEach()) { // academy: an elemental or catalytic rune is one rune of any of its kinds, so the needs add up
                var left = available
                var usage = 0
                for (type in combo.types) {
                    val take = min(cost[type.id]?.coerceAtLeast(0) ?: 0, left)
                    if (take <= 0) continue
                    cost[type.id] = cost[type.id]!! - take
                    left -= take; usage += take
                }
                if (usage > 0) toRemove.add(Item(combo.id, usage))
                continue
            }
            val maxUsage = combo.types.mapNotNull { cost[it.id] }.maxOrNull() ?: 0
            if (maxUsage > 0 && available >= 0) {
                val usage = min(maxUsage, available)

                toRemove.add(Item(combo.id, usage))
                // Even if a spell uses both parts of a combo rune, it should only consume a single rune. For example,
                // a spell that requires an air rune and an earth rune should only consume a single dust rune.
                // https://youtu.be/9gAiqEmF-Hc?t=67
                combo.types.forEach { cost[it.id] = cost.getOrDefault(it.id, 0) - usage }
            }
        }

        for ((runeId, amount) in cost) {
            if (amount <= 0) continue

            val available = content.skill.slayer.RunePouchSpells.available(p, runeId) // academy: and from a carried rune pouch
            if (available < amount) {
                return Item(runeId, amount)
            }

            toRemove.add(Item(runeId, amount))
        }

        if (record) p.setAttribute("spell:runes", toRemove)
        return null
    }

    @JvmStatic
    fun getBookFromInterface(id: Int): String{
        return when(id){
            192 -> "modern"
            193 -> "ancient"
            430 -> "lunar"
            1170 -> "dungeoneering" // academy: the Daemonheim spellbook
            else -> "none"
        }
    }
}