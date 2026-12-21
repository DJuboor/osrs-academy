package content.interfaces

import core.game.node.entity.player.Player
import core.game.system.config.ItemConfigParser
import org.json.simple.JSONObject
import java.security.SecureRandom

/** Only the saved setup is shared. Each world keeps its own short-lived copies. */
class PresetShares(private val clock: () -> Long = System::nanoTime) {
    private val random = SecureRandom()
    private val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private class Entry(val setup: JSONObject, val created: Long)
    private val entries = LinkedHashMap<String, Entry>()

    @Synchronized fun share(preset: BankPreset): String {
        val now = clock()
        entries.entries.removeIf { now - it.value.created >= LIFETIME }
        val setup = preset.toJson()
        entries.entries.firstOrNull { it.value.setup == setup }?.let {
            val code = it.key
            entries.remove(code)
            entries[code] = Entry(setup, now)
            return code
        }
        if (entries.size >= 2048) entries.remove(entries.keys.first())
        var code: String
        do {
            code = buildString { repeat(10) { append(alphabet[random.nextInt(alphabet.length)]) } }
        } while (entries.containsKey(code))
        entries[code] = Entry(setup, now)
        return code
    }

    /** The sender can edit their preset and several recipients can independently edit their imports. */
    @Synchronized fun importInto(slots: Array<BankPreset?>, index: Int, code: String): BankPreset? {
        if (index !in slots.indices || slots[index] != null) return null
        val entry = entries[code.trim().uppercase()] ?: return null
        if (clock() - entry.created >= LIFETIME) return null
        return BankPreset.parse(entry.setup).also { slots[index] = it }
    }

    companion object {
        private const val LIFETIME = 30L * 60 * 1_000_000_000

        /** A same-slot alternative is a suggestion only. Loading still uses the normal equip checks. */
        fun alternatives(player: Player, preset: BankPreset): List<String> {
            val stock = (player.equipment.toArray().asSequence() + player.inventory.toArray().asSequence() +
                player.bank.toArray().asSequence()).filterNotNull().filter { it.amount > 0 }.toList()
            val requested = (preset.inventory.asList() + preset.worn.asList() + preset.familiar).filterNotNull().map { it.id }.toSet()
            return preset.worn.mapIndexedNotNull { slot, want ->
                if (want == null || stock.any { it.id == want.id } || BankPresets.source(player, want.id) >= 0) return@mapIndexedNotNull null
                val other = stock.firstOrNull { it.id !in requested && it.definition.isUnnoted &&
                    it.definition.getConfiguration(ItemConfigParser.EQUIP_SLOT, -1) == slot } ?: return@mapIndexedNotNull null
                "Missing ${want.name}. You own ${other.name} for that slot."
            }
        }
    }
}
