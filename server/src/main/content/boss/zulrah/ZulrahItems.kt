package content.boss.zulrah

import content.data.Quests
import core.api.addItem
import core.api.addItemOrDrop
import core.api.amountInInventory
import core.api.getAttribute
import core.api.hasTimerActive
import core.api.inInventory
import core.api.isQuestComplete
import core.api.registerTimer
import core.api.removeAttribute
import core.api.removeItem
import core.api.replaceSlot
import core.api.sendMessage
import core.api.setAttribute
import core.cache.def.impl.ItemDefinition
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.config.ItemConfigParser
import core.game.system.timer.RSTimer
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction

/*
 * Open notes from when this was built (what was guessed, or written with no source to copy). The tiles named here
 * were checked against the map: every landing among them is a tile to stand on.
 * - **New-id ranges (no range was given)**: npcs 8720-8727, objs 15700-15726, models 51000-51064, seqs 11300-11320,
 *   framesets 2800-2815, framebases 2500-2508, spotanims 2040-2046, locs 44700-44702. All were checked free across
 *   local branches. The cache tool fills gaps.
 * - **530 models assumed to match OSRS's**: 5280 (boat), 4086 (cloud), 2705 (mutagen vial), 1249 (chest).
 * - **NPC definitions copied** (the OSRS look overrides models and anims): Zulrah and snakelings from the KBD (50),
 *   pet from kitten 761, priestesses from Hans (0).
 * - **Human anims**: the priestesses use 808/819, assumed the same in both games.
 * - **OSRS seq meanings guessed**: 5068 spit, 5069 attack, 5070 stand, 5071 first rise, 5072 dive, 5073 surface,
 *   5804 death, 5806/5807 whips, 5808 hunched stand; snakeling 1721 stand, 1742 attack, 2405 slither.
 * - **Spotanims**: 1044 ranged, 1045 cloud orb, 1046 magic, 1047 snakeling orb, swamp trident 665/1040/1042. Trident
 *   cast anim 1167 is assumed the same in 530.
 * - **Trident of the seas** doesn't exist here, so the magic fang goes on a mystic water staff (1403). The magic
 *   fang's examine text was changed to match.
 * - **Elite clue**: replaced with a hard clue (slot 12070).
 * - **Shark lure**: doesn't exist in 530; its weight went to raw sharks.
 * - **Antipoison vs venom**: OSRS turns venom into poison, then a second dose cures it. Here one antipoison drunk
 *   while envenomed ends it.
 * - **Drops held by the priestess** persist until collected. OSRS loses them on a later unsafe death; that rule is
 *   not built.
 * - **Timings chosen**:
 *   - Cloud life 30 ticks.
 *   - Whip resolves after 5 ticks; step gaps are 3 ticks (whip 7).
 *   - Dive and resurface take 3 ticks.
 *   - Snakeling magic projectile reuses Zulrah's magic spotanim 2042.
 * - **Written lines (not verbatim)**:
 *   - The two reclaim-fee lines. The transcript has a chest menu there instead.
 *   - The jar of swamp "Open" message.
 *   - Chisel and charge messages.
 * - **Tile placement**: Zul-Andra is OSRS's map (8751, 8495); the boat and chest are on OSRS's loc tiles, the
 *   priestesses on the spawn dump's (archive/online/osrs/npc-spawns-mejrs.json). Not built: the other villagers and
 *   the eel fishing spots (no NPCs placed), cooking on the fire (not among the cooking objects) and Ohn's diary in
 *   the crate.
 */

/**
 * Zulrah's drops and what they make (objs 15700-15726, new in server/tools/cache Zulrah.kt), as OSRS's:
 * - the tanzanite fang, chiselled at 78 Fletching (120 XP), is the toxic blowpipe; scales charge it (16,383 at most),
 *   darts load it (one kind at a time, 16,383 at most); Unload gives back the darts, Uncharge the scales and darts.
 * - the magic fang on a trident: OSRS's goes on a trident of the seas, which this world hasn't (the Kraken is later
 *   still), so here it goes on a mystic water staff, chisel in hand, at 59 Crafting, into an uncharged toxic trident
 *   (Dismantle gives both back). A death, a chaos, five fires and a scale are a charge, 2,500 at most, at 78 Magic.
 * - the serpentine visage, chiselled at 52 Crafting (120 XP), is the serpentine helm; 11,000 scales charge it; worn
 *   in combat it eats 10 scales at once and 10 every 90 ticks, and keeps off poison and venom. The tanzanite and
 *   magma mutagens recolour an uncharged one (Restore takes the colour off, the mutagen gone).
 * - the fangs, the visage, an empty blowpipe and an uncharged helm dismantle into 20,000 scales.
 * - anti-venom: 5 scales a dose on an antidote++ at 87 Herblore (30 XP a dose); anti-venom+: a torstol (or torstol
 *   potion (unf)) on an anti-venom(4) at 94 (125 XP).
 * Charges live in the item's charge (scales for the blowpipe and helm, casts for the trident); the blowpipe's darts on
 * the player ([DARTS]), so a second blowpipe shares them.
 *
 * Economy (rule E2): the fangs, the visage, the uncharged weapons and helm, the scales and the jar are flagged rare,
 * so earned gear the bots never sell below the premium; charged items and the mutagens and pet are untradeable.
 */
object ZulrahItems {
    const val SCALES = 15700
    const val TANZANITE_FANG = 15701
    const val BLOWPIPE_EMPTY = 15702
    const val BLOWPIPE = 15703
    const val MAGIC_FANG = 15704
    const val TRIDENT = 15705
    const val TRIDENT_UNCHARGED = 15706
    const val VISAGE = 15707
    const val HELM_UNCHARGED = 15708
    const val HELM = 15709
    const val JAR_OF_SWAMP = 15718
    const val PET = 15719
    const val ZUL_ANDRA_TELEPORT = 15720
    const val TANZANITE_MUTAGEN = 15721
    const val MAGMA_MUTAGEN = 15722
    const val TANZANITE_HELM_UNCHARGED = 15723
    const val TANZANITE_HELM = 15724
    const val MAGMA_HELM_UNCHARGED = 15725
    const val MAGMA_HELM = 15726

    @JvmField val CHARGED_HELMS = intArrayOf(HELM, TANZANITE_HELM, MAGMA_HELM)
    @JvmField val UNCHARGED_HELMS = intArrayOf(HELM_UNCHARGED, TANZANITE_HELM_UNCHARGED, MAGMA_HELM_UNCHARGED)
    /** Each helm's charged id by its uncharged one, and back. */
    private val HELM_PAIRS = mapOf(HELM_UNCHARGED to HELM, TANZANITE_HELM_UNCHARGED to TANZANITE_HELM, MAGMA_HELM_UNCHARGED to MAGMA_HELM)

    const val CHISEL = 1755
    const val MYSTIC_WATER_STAFF = 1403
    const val DEATH_RUNE = 560
    const val CHAOS_RUNE = 562
    const val FIRE_RUNE = 554
    const val TORSTOL = 269
    const val TORSTOL_UNF = 111
    @JvmField val ANTIDOTE_PP = intArrayOf(5952, 5954, 5956, 5958)
    /** Unpoisoned darts, bronze to dragon: what the blowpipe takes. */
    @JvmField val DARTS = intArrayOf(806, 807, 808, 809, 810, 811, 3093, 11230)
    /** Their poisoned forms, (p), (p+) and (p++), which it refuses. */
    private val POISONED_DARTS = intArrayOf(812, 813, 814, 815, 816, 817, 3094, 11231) + (5628..5641).toList().toIntArray() + intArrayOf(11233, 11234)

    const val MAX_BLOWPIPE_SCALES = 16383
    const val MAX_DARTS = 16383
    const val MAX_TRIDENT = 2500
    const val MAX_HELM = 11000
    const val DISMANTLED = 20000
    private const val DARTS_ATTR = "/save:academy:zulrah:blowpipe-darts"

    private val CHISELLING = Animation(885)

    // ---- the blowpipe ----

    /** The loaded darts: (dart id, count), or null for none. */
    @JvmStatic fun loadedDart(player: Player): Pair<Int, Int>? {
        val s = getAttribute(player, DARTS_ATTR, "")
        if (s.isEmpty()) return null
        val (id, n) = s.split(":").map(String::toInt)
        return if (n > 0) id to n else null
    }

    private fun setDarts(player: Player, id: Int, n: Int) {
        if (n <= 0) removeAttribute(player, DARTS_ATTR) else setAttribute(player, DARTS_ATTR, "$id:$n")
    }

    /** The scales in the wielded blowpipe (0 if none is wielded). */
    @JvmStatic fun blowpipeScales(player: Player): Int {
        val w = player.equipment[EquipmentContainer.SLOT_WEAPON] ?: return 0
        return if (w.id == BLOWPIPE) w.charge else 0
    }

    /** After a shot: a dart (unless an Ava's device catches it) and two scales in three. */
    fun fireBlowpipe(player: Player) {
        val w = player.equipment[EquipmentContainer.SLOT_WEAPON] ?: return
        if (w.id != BLOWPIPE) return
        loadedDart(player)?.let { (id, n) ->
            val cape = player.equipment[EquipmentContainer.SLOT_CAPE]?.id ?: -1
            val saved = when (cape) { 10499 -> RandomFunction.random(5) < 4; 10498 -> RandomFunction.random(25) < 18; else -> false }
            if (!saved) setDarts(player, id, n - 1)
        }
        if (RandomFunction.random(3) != 0) {
            val left = w.charge - 1
            if (left <= 0) {
                player.equipment.replace(Item(BLOWPIPE_EMPTY), EquipmentContainer.SLOT_WEAPON)
                sendMessage(player, "Your blowpipe has run out of scales!")
            } else w.charge = left
        }
    }

    private fun check(player: Player) {
        val dart = loadedDart(player)
        val scales = player.equipment[EquipmentContainer.SLOT_WEAPON]?.takeIf { it.id == BLOWPIPE }?.charge
            ?: player.inventory.toArray().firstOrNull { it?.id == BLOWPIPE }?.charge ?: 0
        val darts = if (dart == null) "None" else "${ItemDefinition.forId(dart.first).name} x ${dart.second}"
        val pct = "%.1f".format(scales * 100.0 / MAX_BLOWPIPE_SCALES)
        sendMessage(player, "Darts: <col=007f00>$darts</col>. Scales: <col=007f00>$scales ($pct%)</col>.")
    }

    private fun chargeBlowpipe(player: Player, pipe: Item) {
        val have = if (pipe.id == BLOWPIPE) pipe.charge else 0
        val add = minOf(amountInInventory(player, SCALES), MAX_BLOWPIPE_SCALES - have)
        if (add <= 0) { sendMessage(player, if (have >= MAX_BLOWPIPE_SCALES) "Your blowpipe can't hold any more scales." else "You need Zulrah's scales to charge the blowpipe."); return }
        if (!removeItem(player, Item(SCALES, add))) return
        replaceSlot(player, pipe.slot, Item(BLOWPIPE, 1, have + add))
        sendMessage(player, "You add $add scales to the blowpipe. It now holds ${have + add}.")
    }

    /** Darts used on the blowpipe: loaded, and another kind swapped in for the ones it holds, which come back (OSRS). */
    private fun loadDarts(player: Player, darts: Item) {
        val loaded = loadedDart(player)
        if (loaded != null && loaded.first != darts.id) {
            if (amountInInventory(player, loaded.first) == 0 && player.inventory.freeSlots() == 0) {
                sendMessage(player, "You don't have enough inventory space to take the darts out of the blowpipe.")
                return
            }
            addItem(player, loaded.first, loaded.second)
            setDarts(player, loaded.first, 0)
        }
        val have = loadedDart(player)?.second ?: 0
        val add = minOf(amountInInventory(player, darts.id), MAX_DARTS - have)
        if (add <= 0 || !removeItem(player, Item(darts.id, add))) return
        setDarts(player, darts.id, have + add)
        sendMessage(player, "You load the blowpipe with $add ${darts.name.lowercase()}s.")
    }

    private fun unload(player: Player) {
        val (id, n) = loadedDart(player) ?: run { sendMessage(player, "Your blowpipe contains no darts."); return }
        if (!addItem(player, id, n)) { sendMessage(player, "You don't have enough inventory space to unload the darts."); return }
        setDarts(player, id, 0)
        sendMessage(player, "You unload the darts from the blowpipe.")
    }

    private fun unchargeBlowpipe(player: Player, pipe: Item) {
        if (player.inventory.freeSlots() < 2) { sendMessage(player, "You need two free inventory spaces to uncharge the blowpipe."); return }
        val scales = pipe.charge
        loadedDart(player)?.let { (id, n) -> addItem(player, id, n); setDarts(player, id, 0) }
        replaceSlot(player, pipe.slot, Item(BLOWPIPE_EMPTY))
        addItemOrDrop(player, SCALES, scales)
        sendMessage(player, "You empty the blowpipe of its scales and darts.")
    }

    // ---- the trident ----

    @JvmStatic fun tridentCharges(player: Player): Int =
        player.equipment[EquipmentContainer.SLOT_WEAPON]?.takeIf { it.id == TRIDENT }?.charge ?: 0

    /** A cast's charge from the wielded trident; false when there's none. At the last it becomes uncharged. */
    fun useTridentCharge(player: Player): Boolean {
        val w = player.equipment[EquipmentContainer.SLOT_WEAPON]?.takeIf { it.id == TRIDENT } ?: return false
        if (w.charge <= 0) return false
        val left = w.charge - 1
        if (left <= 0) {
            player.equipment.replace(Item(TRIDENT_UNCHARGED), EquipmentContainer.SLOT_WEAPON)
            sendMessage(player, "Your trident has run out of charges.")
        } else {
            w.charge = left
            if (left == 100) sendMessage(player, "<col=ff0000>Your trident only has 100 charges left!</col>")
        }
        return true
    }

    private fun chargeTrident(player: Player, trident: Item) {
        if (player.skills.getStaticLevel(Skills.MAGIC) < 78) { sendMessage(player, "You need a Magic level of 78 to charge the trident."); return }
        val have = if (trident.id == TRIDENT) trident.charge else 0
        val n = minOf(MAX_TRIDENT - have, amountInInventory(player, DEATH_RUNE), amountInInventory(player, CHAOS_RUNE),
            amountInInventory(player, FIRE_RUNE) / 5, amountInInventory(player, SCALES))
        if (n <= 0) {
            sendMessage(player, if (have >= MAX_TRIDENT) "Your trident can't hold any more charges." else "You need a death rune, a chaos rune, five fire runes and a Zulrah's scale for each charge.")
            return
        }
        if (!removeItem(player, Item(DEATH_RUNE, n)) || !removeItem(player, Item(CHAOS_RUNE, n)) || !removeItem(player, Item(FIRE_RUNE, n * 5)) || !removeItem(player, Item(SCALES, n))) return
        replaceSlot(player, trident.slot, Item(TRIDENT, 1, have + n))
        sendMessage(player, "You add $n charges to the trident. It now has ${have + n} charges.")
    }

    private fun unchargeTrident(player: Player, trident: Item) {
        val n = trident.charge
        replaceSlot(player, trident.slot, Item(TRIDENT_UNCHARGED))
        for ((id, k) in listOf(DEATH_RUNE to n, CHAOS_RUNE to n, FIRE_RUNE to n * 5, SCALES to n)) addItemOrDrop(player, id, k)
        sendMessage(player, "You uncharge the trident.")
    }

    // ---- the helm ----

    private fun chargeHelm(player: Player, helm: Item) {
        val charged = HELM_PAIRS[helm.id] ?: helm.id
        val have = if (helm.id in CHARGED_HELMS) helm.charge else 0
        val add = minOf(amountInInventory(player, SCALES), MAX_HELM - have)
        if (add <= 0) { sendMessage(player, if (have >= MAX_HELM) "Your helm can't hold any more scales." else "You need Zulrah's scales to charge the helm."); return }
        if (!removeItem(player, Item(SCALES, add))) return
        replaceSlot(player, helm.slot, Item(charged, 1, have + add))
        sendMessage(player, "You add $add scales to the helm. It now holds ${have + add}.")
    }

    private fun unchargeHelm(player: Player, helm: Item) {
        val uncharged = HELM_PAIRS.entries.first { it.value == helm.id }.key
        replaceSlot(player, helm.slot, Item(uncharged))
        addItemOrDrop(player, SCALES, helm.charge)
        sendMessage(player, "You remove the scales from the helm.")
    }

    /** While a charged helm is worn: 10 scales on entering combat and every 90 ticks in it; at none, the uncharged helm. */
    class HelmWear : RSTimer(1, "academy:serpentine-helm", isSoft = true) {
        private var inCombat = false
        private var ticks = 0

        override fun run(entity: Entity): Boolean {
            val player = entity as? Player ?: return false
            val helm = player.equipment[EquipmentContainer.SLOT_HAT]?.takeIf { it.id in CHARGED_HELMS } ?: return false
            if (!player.inCombat()) { inCombat = false; return true }
            if (!inCombat || ++ticks >= 90) {
                inCombat = true
                ticks = 0
                val left = helm.charge - 10
                if (left <= 0) {
                    player.equipment.replace(Item(HELM_PAIRS.entries.first { it.value == helm.id }.key), EquipmentContainer.SLOT_HAT)
                    sendMessage(player, "Your helm has run out of Zulrah's scales.")
                    return false
                }
                helm.charge = left
            }
            return true
        }
    }

    // ---- crafting ----

    private fun chisel(player: Player, product: Int, from: Int, skill: Int, level: Int, xp: Double, name: String) {
        if (player.skills.getLevel(skill) < level) {
            sendMessage(player, "You need a ${Skills.SKILL_NAME[skill]} level of $level to make the $name.")
            return
        }
        if (!removeItem(player, Item(from))) return
        player.animate(CHISELLING)
        addItem(player, product)
        if (xp > 0) player.skills.addExperience(skill, xp, true)
        sendMessage(player, "You carefully cut the ${ItemDefinition.forId(from).name.lowercase()} into a ${name}.")
    }

    private fun dismantle(player: Player, item: Item) {
        if (!removeItem(player, Item(item.id))) return
        addItemOrDrop(player, SCALES, DISMANTLED)
        sendMessage(player, "You dismantle the ${item.name.lowercase()} into $DISMANTLED Zulrah's scales.")
    }

    /** Anti-venom: 5 scales a dose on an antidote++, at 87 Herblore. */
    private fun antiVenom(player: Player, potion: Item) {
        if (!isQuestComplete(player, Quests.DRUIDIC_RITUAL)) { sendMessage(player, "You must complete the Druidic Ritual quest before you can use Herblore."); return }
        if (player.skills.getLevel(Skills.HERBLORE) < 87) { sendMessage(player, "You need a Herblore level of at least 87 in order to do this."); return }
        val doses = 4 - ANTIDOTE_PP.indexOf(potion.id)
        if (amountInInventory(player, SCALES) < doses * 5) { sendMessage(player, "You need ${doses * 5} Zulrah's scales to make that into anti-venom."); return }
        if (!removeItem(player, Item(SCALES, doses * 5))) return
        replaceSlot(player, potion.slot, Item(AntiVenom.DOSES[4 - doses]))
        player.skills.addExperience(Skills.HERBLORE, 30.0 * doses, true)
        player.animate(Animation(363))
        sendMessage(player, "You add the scales to the antidote++ and make anti-venom.")
    }

    /** Anti-venom+: a torstol (or its unfinished potion) on an anti-venom(4), at 94 Herblore. */
    private fun antiVenomPlus(player: Player, potion: Item, torstol: Int) {
        if (!isQuestComplete(player, Quests.DRUIDIC_RITUAL)) { sendMessage(player, "You must complete the Druidic Ritual quest before you can use Herblore."); return }
        if (player.skills.getLevel(Skills.HERBLORE) < 94) { sendMessage(player, "You need a Herblore level of at least 94 in order to do this."); return }
        if (!removeItem(player, Item(torstol))) return
        replaceSlot(player, potion.slot, Item(AntiVenom.PLUS_DOSES[0]))
        if (torstol == TORSTOL_UNF) addItem(player, 229) // the unfinished potion's vial
        player.skills.addExperience(Skills.HERBLORE, 125.0, true)
        player.animate(Animation(363))
        sendMessage(player, "You add the torstol to the anti-venom and make anti-venom+.")
    }

    /** The server's half of the items: their data is item_configs.json's; each takes its template's other handlers (a dart's, the mystic water staff's, a rune full helm's, the antidote++'s). */
    fun configure() {
        fun copy(id: Int, from: Int) { for ((k, v) in ItemDefinition.forId(from).handlers) if (k !in ItemConfigParser.DATA) ItemDefinition.forId(id).handlers[k] = v }
        for (id in intArrayOf(BLOWPIPE_EMPTY, BLOWPIPE)) copy(id, 811)
        for (id in intArrayOf(TRIDENT, TRIDENT_UNCHARGED)) copy(id, MYSTIC_WATER_STAFF)
        for (id in UNCHARGED_HELMS + CHARGED_HELMS) copy(id, 1163)
        for (i in 0..3) { copy(AntiVenom.DOSES[i], ANTIDOTE_PP[i]); copy(AntiVenom.PLUS_DOSES[i], ANTIDOTE_PP[i]) }
    }

    private fun item(node: Node): Item = node.asItem()

    /** Of a use-with's two items, the one that isn't [tool] (the engine may hand them either way round). */
    private fun other(used: Node, with: Node, vararg tool: Int): Item = if (used.id in tool) with.asItem() else used.asItem()

    class Listener : InteractionListener {
        override fun defineListeners() {
            configure()

            // the blowpipe
            onUseWith(IntType.ITEM, CHISEL, TANZANITE_FANG) { player, _, _ -> chisel(player, BLOWPIPE_EMPTY, TANZANITE_FANG, Skills.FLETCHING, 78, 120.0, "toxic blowpipe"); true }
            onUseWith(IntType.ITEM, SCALES, BLOWPIPE_EMPTY, BLOWPIPE) { player, used, with -> chargeBlowpipe(player, other(used, with, SCALES)); true }
            onUseWith(IntType.ITEM, DARTS, BLOWPIPE_EMPTY, BLOWPIPE) { player, used, with -> loadDarts(player, other(used, with, BLOWPIPE_EMPTY, BLOWPIPE)); true }
            onUseWith(IntType.ITEM, POISONED_DARTS, BLOWPIPE_EMPTY, BLOWPIPE) { player, _, _ -> sendMessage(player, "The blowpipe takes only unpoisoned darts."); true }
            on(BLOWPIPE, IntType.ITEM, "check") { player, _ -> check(player); true }
            on(BLOWPIPE, IntType.ITEM, "unload") { player, _ -> unload(player); true }
            on(BLOWPIPE, IntType.ITEM, "uncharge") { player, node -> unchargeBlowpipe(player, item(node)); true }
            on(BLOWPIPE_EMPTY, IntType.ITEM, "dismantle") { player, node -> dismantle(player, item(node)); true }
            onEquip(BLOWPIPE_EMPTY) { player, _ -> sendMessage(player, "Your blowpipe needs to be charged with Zulrah's scales."); false }

            // the trident
            onUseWith(IntType.ITEM, MAGIC_FANG, MYSTIC_WATER_STAFF) { player, _, _ ->
                if (!inInventory(player, CHISEL)) sendMessage(player, "You need a chisel to attach the fang.")
                else if (player.skills.getLevel(Skills.CRAFTING) < 59) sendMessage(player, "You need a Crafting level of 59 to attach the fang.")
                else if (removeItem(player, Item(MAGIC_FANG)) && removeItem(player, Item(MYSTIC_WATER_STAFF))) {
                    addItem(player, TRIDENT_UNCHARGED)
                    player.animate(CHISELLING)
                    sendMessage(player, "You attach the magic fang to the staff, making a toxic trident.")
                }
                true
            }
            onUseWith(IntType.ITEM, intArrayOf(DEATH_RUNE, CHAOS_RUNE, FIRE_RUNE, SCALES), TRIDENT, TRIDENT_UNCHARGED) { player, used, with -> chargeTrident(player, other(used, with, DEATH_RUNE, CHAOS_RUNE, FIRE_RUNE, SCALES)); true }
            on(TRIDENT, IntType.ITEM, "check") { player, node -> sendMessage(player, "Your trident has ${item(node).charge} charges."); true }
            on(TRIDENT_UNCHARGED, IntType.ITEM, "check") { player, _ -> sendMessage(player, "Your trident has 0 charges."); true }
            on(TRIDENT, IntType.ITEM, "uncharge") { player, node -> unchargeTrident(player, item(node)); true }
            on(TRIDENT_UNCHARGED, IntType.ITEM, "dismantle") { player, node ->
                if (player.inventory.freeSlots() < 1) sendMessage(player, "You need a free inventory space to dismantle the trident.")
                else if (removeItem(player, item(node))) { addItem(player, MYSTIC_WATER_STAFF); addItem(player, MAGIC_FANG); sendMessage(player, "You remove the magic fang from the staff.") }
                true
            }

            // the helm
            onUseWith(IntType.ITEM, CHISEL, VISAGE) { player, _, _ -> chisel(player, HELM_UNCHARGED, VISAGE, Skills.CRAFTING, 52, 120.0, "serpentine helm"); true }
            onUseWith(IntType.ITEM, SCALES, *(UNCHARGED_HELMS + CHARGED_HELMS)) { player, used, with -> chargeHelm(player, other(used, with, SCALES)); true }
            for (id in CHARGED_HELMS) {
                on(id, IntType.ITEM, "check") { player, node ->
                    val n = item(node).charge
                    sendMessage(player, "Scales: <col=007f00>$n (${"%.1f".format(n * 100.0 / MAX_HELM)}%)</col>.")
                    true
                }
                on(id, IntType.ITEM, "uncharge") { player, node -> unchargeHelm(player, item(node)); true }
                onEquip(id) { player, _ ->
                    if (!hasTimerActive(player, "academy:serpentine-helm")) registerTimer(player, HelmWear())
                    true
                }
            }
            for (id in UNCHARGED_HELMS) onEquip(id) { player, _ -> sendMessage(player, "Your helm needs to be charged with Zulrah's scales."); false }
            on(HELM_UNCHARGED, IntType.ITEM, "dismantle") { player, node -> dismantle(player, item(node)); true }
            onUseWith(IntType.ITEM, TANZANITE_MUTAGEN, HELM_UNCHARGED) { player, used, with ->
                if (removeItem(player, Item(TANZANITE_MUTAGEN))) { replaceSlot(player, other(used, with, TANZANITE_MUTAGEN).slot, Item(TANZANITE_HELM_UNCHARGED)); sendMessage(player, "The mutagen turns the helm a deep blue.") }
                true
            }
            onUseWith(IntType.ITEM, MAGMA_MUTAGEN, HELM_UNCHARGED) { player, used, with ->
                if (removeItem(player, Item(MAGMA_MUTAGEN))) { replaceSlot(player, other(used, with, MAGMA_MUTAGEN).slot, Item(MAGMA_HELM_UNCHARGED)); sendMessage(player, "The mutagen turns the helm a fiery red.") }
                true
            }
            for (id in intArrayOf(TANZANITE_HELM_UNCHARGED, MAGMA_HELM_UNCHARGED, TANZANITE_HELM, MAGMA_HELM)) on(id, IntType.ITEM, "restore") { player, node ->
                if (id in CHARGED_HELMS) sendMessage(player, "You'll need to uncharge the helm first.")
                else { replaceSlot(player, item(node).slot, Item(HELM_UNCHARGED)); sendMessage(player, "You restore the helm to its serpentine colours; the mutagen is lost.") }
                true
            }

            // the fangs and visage
            for (id in intArrayOf(TANZANITE_FANG, MAGIC_FANG, VISAGE)) on(id, IntType.ITEM, "dismantle") { player, node -> dismantle(player, item(node)); true }

            // anti-venom
            onUseWith(IntType.ITEM, SCALES, *ANTIDOTE_PP) { player, used, with -> antiVenom(player, other(used, with, SCALES)); true }
            onUseWith(IntType.ITEM, intArrayOf(TORSTOL, TORSTOL_UNF), AntiVenom.DOSES[0]) { player, used, with -> antiVenomPlus(player, other(used, with, TORSTOL, TORSTOL_UNF), if (used.id == AntiVenom.DOSES[0]) with.id else used.id); true }

            on(JAR_OF_SWAMP, IntType.ITEM, "open") { player, _ ->
                sendMessage(player, "You open the jar. The stench of the poison waste wafts out, and you quickly close it again.")
                true
            }
        }
    }
}
