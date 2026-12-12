package platform.beta

import core.api.addDialogueAction
import core.api.sendDialogueOptions
import core.api.sendMessage
import core.api.teleport
import core.game.bots.AIPlayer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager.TeleportType
import core.game.node.entity.skill.Skills
import core.game.system.config.ServerConfigParser
import core.game.world.map.Location
import platform.live.Live

/**
 * Beta's test account (world.tester, which deploy/config.py sets for the Beta role only and refuses on any other
 * world): a maxed character in best-in-slot kits for the owner's hands-on checks of new content. On Beta, and only
 * there, it takes every hit as anyone does but never dies: a hit that leaves it at 0 refills it ([spares], in
 * Skills.hit beside a Beta test's invulnerable flag). Its Amulet of nature (530's obj, whose option nothing else
 * handles) lists the new content's places ([PLACES]). `just beta-tester` puts it back in [KIT] through Fixtures.setup's
 * Beta path ([reset]), with its password in Beta's host's secrets.env.
 */
object Tester {
    /** The account's name, on Beta only; null on every other world and where Beta's config names none. */
    val name: String? get() = if (Beta.on) ServerConfigParser.tomlData?.getString("world.tester")?.takeIf { it.isNotBlank() }?.let { Live.key(it) } else null

    fun isTester(e: Entity?): Boolean = e is Player && e !is AIPlayer && name?.let { it == Live.key(e) } == true

    /** Skills.hit, as a hit leaves [e] below 1 life point: true for the tester, whom the caller refills instead. */
    @JvmStatic
    fun spares(e: Entity): Boolean = isTester(e)

    const val TELEPORTS = 6040

    /** An item of the kit: its id, with the name item_configs.json gives it (TesterTest holds each to it), and how many. */
    class Kit(val name: String, val id: Int, val count: Int = 1)

    val WORN = listOf(Kit("Malevolent helm", 16309), Kit("Max cape", 14663), Kit("Amulet of fury", 6585), Kit("Drygore rapier", 16300),
        Kit("Malevolent cuirass", 16310), Kit("Off-hand drygore rapier", 16303), Kit("Malevolent greaves", 16311), Kit("Gloves", 7462),
        Kit("Dragon boots", 11732), Kit("Omniring", 15663))
    val CARRIED = listOf(Kit("Amulet of nature", TELEPORTS),
        Kit("Armadyl helmet", 11718), Kit("Armadyl chestplate", 11720), Kit("Armadyl plateskirt", 11722), Kit("Zaryte crossbow", 16012),
        Kit("Merciless kiteshield", 16307), Kit("Zaryte vambraces", 16013), Kit("Ranger boots", 2577), Kit("Ruby dragon bolts (e)", 16038, 1000),
        Kit("Virtus mask", 16009), Kit("Virtus robe top", 16010), Kit("Virtus robe bottom", 16011), Kit("Staff of light", 16329),
        Kit("Vengeful kiteshield", 16308), Kit("Infinity boots", 6920), Kit("3rd age amulet", 10344),
        Kit("Death rune", 560, 1000), Kit("Blood rune", 565, 1000), Kit("Water rune", 555, 2000),
        Kit("Overload(4)", 14713), Kit("Saradomin brew(4)", 6685, 3), Kit("Super restore(4)", 3024, 3), Kit("Super prayer (4)", 16520), Kit("Manta ray", 391))
    val BANKED = listOf(Kit("Drygore longsword", 16301), Kit("Off-hand drygore longsword", 16304), Kit("Drygore mace", 16302), Kit("Off-hand drygore mace", 16305),
        Kit("Malevolent kiteshield", 16306), Kit("Avernic defender", 14671), Kit("Ancient godsword", 16015),
        Kit("Torva full helm", 16006), Kit("Torva platebody", 16007), Kit("Torva platelegs", 16008),
        Kit("Max hood", 14664), Kit("Fire cape", 6570), Kit("Berserker ring", 6737), Kit("Dragonfire shield", 11283),
        Kit("Divine spirit shield", 13740), Kit("Arcane spirit shield", 13738), Kit("Ancient staff", 4675), Kit("Trident of the swamp", 15705),
        Kit("Diamond dragon bolts (e)", 16039, 1000), Kit("Ruby dragon bolts (e)", 16038, 1000),
        Kit("Overload(4)", 14713, 20), Kit("Saradomin brew(4)", 6685, 50), Kit("Super restore(4)", 3024, 50), Kit("Super prayer (4)", 16520, 50),
        Kit("Extreme attack (4)", 16500, 10), Kit("Extreme strength (4)", 16504, 10), Kit("Extreme defence (4)", 16508, 10),
        Kit("Extreme ranging (4)", 16516, 10), Kit("Extreme magic (4)", 16512, 10), Kit("Antifire potion(4)", 2452, 10),
        Kit("Manta ray", 391, 200), Kit("Shark", 385, 200),
        Kit("Death rune", 560, 5000), Kit("Blood rune", 565, 5000), Kit("Water rune", 555, 10000), Kit("Soul rune", 566, 2000),
        Kit("Astral rune", 9075, 2000), Kit("Law rune", 563, 2000), Kit("Nature rune", 561, 2000), Kit("Chaos rune", 562, 2000),
        Kit("Cosmic rune", 564, 2000), Kit("Air rune", 556, 10000), Kit("Fire rune", 554, 10000), Kit("Earth rune", 557, 10000),
        Kit("Coins", 995, 10_000_000))

    /**
     * Worn: melee (worn from an emptied backpack: each piece goes through it). Carried, a full backpack set after: the
     * teleports, the range and mage kits, runes for the Ancients and a fight's supplies. Banked: the alternatives.
     */
    val KIT: Map<String, Any?> = linkedMapOf(
        "stats" to Skills.SKILL_NAME.indices.associate { Skills.SKILL_NAME[it] to Skills.maxLevel(it) },
        "inventory" to emptyList<Any>(), "equipment" to WORN.map(::spec), "bank" to BANKED.map(::spec),
        "prayerPoints" to 99, "runEnergy" to 100, "specialEnergy" to 100, "spellbook" to "ancient",
        "x" to 3094, "y" to 3491, "z" to 0, // Edgeville's bank
    )

    private fun spec(k: Kit) = mapOf("id" to k.id, "count" to k.count)

    /** Puts the tester (on the game thread) in [KIT], through the setup path Beta keeps for the player it is staging. */
    fun reset(p: Player): List<String> {
        check(isTester(p)) { "${p.username} is not this world's tester" }
        Beta.staging = p
        try { return platform.agent.Fixtures.setup(p, KIT, test = true) + platform.agent.Fixtures.setup(p, mapOf("inventory" to CARRIED.map(::spec)), test = true) }
        finally { Beta.staging = null }
    }

    /** The new content's places, by where each is entered, and TzKal-Zuk directly: a fresh Inferno at its last wave. */
    val PLACES: List<Pair<String, (Player) -> Unit>> = listOf(
        "Kalphite King's hive" to at(content.boss.kalphiteking.KalphiteKing.HIVE_ARRIVE),
        "Rise of the Six" to at(content.minigame.riseofthesix.RiseOfTheSix.OUTSIDE),
        "The Inferno (Mor Ul Rek)" to at(content.minigame.inferno.Inferno.OUTSIDE),
        "TzKal-Zuk (wave 69)" to { p: Player -> content.minigame.inferno.Inferno.enter(p, content.minigame.inferno.InfernoWaves.ZUK_WAVE); Unit },
        "Nex (the frozen door)" to at(content.boss.nex.NexIds.GWD_SIDE),
        "Zul-Andra (Zulrah)" to at(content.boss.zulrah.ZulAndra.SHORE),
        "Polypore Dungeon" to at(content.area.polypore.Polypore.OUTSIDE),
        "Fight Caves" to at(Location.create(2438, 5169, 0)),
        "Daemonheim" to at(content.area.daemonheim.Daemonheim.ENTRANCE_RETURN),
        "Living Rock Caverns" to at(content.area.livingrock.LivingRock.CAVERN_LANDING),
        "Desert strykewyrms" to at(Location.create(3372, 3160, 0)),
        "Jungle strykewyrms" to at(Location.create(2456, 2900, 0)),
        "Ice strykewyrms" to at(content.skill.slayer.IceStrykewyrmCave.INSIDE),
        "Soul Wars" to at(Location.create(1891, 3177, 0)),
    )

    private fun at(at: Location): (Player) -> Unit = { p -> teleport(p, at, TeleportType.NORMAL) }

    /** [PLACES] four a page, with More... */
    fun page(p: Player, from: Int) {
        val shown = PLACES.drop(from).take(4)
        val more = from + shown.size < PLACES.size
        sendDialogueOptions(p, "Teleport to", *(shown.map { it.first } + if (more) "More..." else "Back to the start").toTypedArray())
        addDialogueAction(p) { pl, button ->
            val i = button - 2
            when {
                i in shown.indices -> shown[i].second(pl)
                i == shown.size -> page(pl, if (more) from + shown.size else 0)
            }
        }
    }

    class Teleports : InteractionListener {
        override fun defineListeners() {
            on(TELEPORTS, IntType.ITEM, "rub", "teleport") { player, _ ->
                if (isTester(player)) page(player, 0) else sendMessage(player, "Nothing interesting happens.")
                true
            }
        }
    }
}
