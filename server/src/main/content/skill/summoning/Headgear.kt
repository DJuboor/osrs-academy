package content.skill.summoning

import content.skill.summoning.SummoningScroll
import content.skill.summoning.Familiar
import content.skill.summoning.FamiliarSpecial
import core.api.Container
import core.api.PersistPlayer
import core.api.addDialogueAction
import core.api.addItemOrDrop
import core.api.animate
import core.api.getItemName
import core.api.replaceSlot
import core.api.sendItemSelect
import core.api.sendMessage
import core.api.sendNPCDialogue
import core.api.sendPlayerDialogue
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueFile
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.tools.RandomFunction
import org.json.simple.JSONObject
import org.rs09.consts.Items

/**
 * Enchanted headgear (Summoning 2, 2008; gone from RuneScape in 2018). Pikkupstix's Enchant option turns a helm into
 * its (e) form when the owner has the Summoning level; using combat scrolls on it charges it up to its capacity, one
 * scroll type and one charged helm per player; while it's worn, the familiar fires its special from the stored scrolls
 * on its own in a multiway fight, about every 35 to 65 ticks. Commune tells the count, Uncharge returns the scrolls.
 * Antlers, lizard skulls and feather headdresses hold scrolls without an enchantment.
 */
object Headgear {
    class Helm(val base: Int, val enchanted: Int, val charged: Int, val capacity: Int, val level: Int) {
        /** What a charged helm goes back to when emptied. */
        val empty get() = if (enchanted > 0) enchanted else base
    }

    val HELMS = listOf(
        Helm(Items.ANTLERS_12204, -1, Items.ANTLERS_CHARGED_12206, 40, 10),
        Helm(Items.ADAMANT_FULL_HELM_1161, Items.ADAMANT_FULL_HELM_E_12658, Items.ADAMANT_FULL_HELM_CHARGED_12659, 50, 20),
        Helm(Items.SLAYER_HELMET_13263, Items.SLAYER_HELMET_E_14636, Items.SLAYER_HELMET_CHARGED_14637, 50, 20),
        Helm(content.skill.slayer.FullSlayerHelmet.FULL[0], content.skill.slayer.FullSlayerHelmet.FULL[1], content.skill.slayer.FullSlayerHelmet.FULL[2], 50, 20), // as the slayer helmet (2010)
        Helm(Items.SNAKESKIN_BANDANA_6326, Items.SNAKESKIN_BANDANA_E_12660, Items.SNAKESKIN_BANDANA_CHARGED_12661, 50, 20),
        Helm(Items.LIZARD_SKULL_12207, -1, Items.LIZARD_SKULL_CHARGED_12209, 65, 30),
        Helm(Items.SPLITBARK_HELM_3385, Items.SPLITBARK_HELM_E_12662, Items.SPLITBARK_HELM_CHARGED_12663, 50, 30),
        Helm(Items.RUNE_FULL_HELM_1163, Items.RUNE_FULL_HELM_E_12664, Items.RUNE_FULL_HELM_CHARGED_12665, 60, 30),
        Helm(Items.WARRIOR_HELM_3753, Items.WARRIOR_HELM_E_12676, Items.WARRIOR_HELM_CHARGED_12677, 70, 35),
        Helm(Items.BERSERKER_HELM_3751, Items.BERSERKER_HELM_E_12674, Items.BERSERKER_HELM_CHARGED_12675, 70, 35),
        Helm(Items.ARCHER_HELM_3749, Items.ARCHER_HELM_E_12672, Items.ARCHER_HELM_CHARGED_12673, 70, 35),
        Helm(Items.FARSEER_HELM_3755, Items.FARSEER_HELM_E_12678, Items.FARSEER_HELM_CHARGED_12679, 70, 35),
        Helm(Items.HELM_OF_NEITIZNOT_10828, Items.HELM_OF_NEITIZNOT_E_12680, Items.HELM_OF_NEITIZNOT_CHARGED_12681, 90, 45),
        Helm(12210, -1, 12212, 150, 50), // feather headdresses: blue, orange, red, stripy, yellow in the cache's order
        Helm(12213, -1, 12215, 150, 50),
        Helm(12216, -1, 12218, 150, 50),
        Helm(12219, -1, 12221, 150, 50),
        Helm(12222, -1, 12224, 150, 50),
        Helm(Items.DRAGON_MED_HELM_1149, Items.DRAGON_MED_HELM_E_12666, Items.DRAGON_MED_HELM_CHARGED_12667, 110, 50),
        Helm(Items.LUNAR_HELM_9096, Items.LUNAR_HELM_E_12668, Items.LUNAR_HELM_CHARGED_12669, 110, 55),
        Helm(Items.ARMADYL_HELMET_11718, Items.ARMADYL_HELMET_E_12670, Items.ARMADYL_HELMET_CHARGED_12671, 120, 60),
    )

    /** The scrolls a helm holds: the combat specials (the wiki's list, as far as this world's scrolls go). */
    val SCROLLS: IntArray = SummoningScroll.values().filter {
        val n = it.name
        n.startsWith("PETRIFYING_GAZE") || n.removeSuffix("_SCROLL") in setOf(
            "HOWL", "DREADFOWL_STRIKE", "SLIME_SPRAY", "PESTER", "ELECTRIC_LASH", "FIREBALL_ASSAULT", "SANDSTORM",
            "VAMPYRE_TOUCH", "BRONZE_BULL_RUSH", "EVIL_FLAMES", "IRON_BULL_RUSH", "ABYSSAL_DRAIN", "DISSOLVE", "AMBUSH",
            "RENDING", "DOOMSPHERE", "DUST_CLOUD", "STEEL_BULL_RUSH", "POISONOUS_BLAST", "MITHRIL_BULL_RUSH", "TOAD_BARK",
            "FAMINE", "ARCTIC_BLAST", "RISE_FROM_THE_ASHES", "CRUSHING_CLAW", "MANTIS_STRIKE", "INFERNO",
            "ADAMANT_BULL_RUSH", "DEADLY_CLAW", "ACORN_MISSILE", "SPIKE_SHOT", "EBON_THUNDER", "SWAMP_PLAGUE",
            "RUNE_BULL_RUSH", "BOIL", "IRON_WITHIN", "STEEL_OF_LEGENDS")
    }.map { it.itemId }.distinct().toIntArray()

    val ENCHANTABLE = HELMS.filter { it.enchanted > 0 }.map { it.base }.toIntArray()
    val ENCHANTED = HELMS.filter { it.enchanted > 0 }.map { it.enchanted }.toIntArray()
    val CHARGED = HELMS.map { it.charged }.toIntArray()
    /** Everything a scroll may be used on: (e) helms, the three kinds that need no enchanting, and charged helms. */
    val CHARGEABLE = (ENCHANTED.toList() + HELMS.filter { it.enchanted <= 0 }.map { it.base } + CHARGED.toList()).toIntArray()

    fun forAny(id: Int): Helm? = HELMS.firstOrNull { id == it.base || id == it.enchanted || id == it.charged }

    /** The player's one charged helm: which helm, which scroll, how many. */
    class Store(var helm: Int, var scroll: Int, var count: Int)

    private const val ATTR = "academy:headgear-scrolls"
    private const val NEXT = "academy:headgear-next"
    private const val SAVE_KEY = "academyHeadgearScrolls"

    fun of(player: Player): Store? = player.getAttribute<Store>(ATTR, null)

    private fun owns(player: Player, id: Int) =
        player.inventory.contains(id, 1) || player.equipment.contains(id, 1) || player.bank.contains(id, 1)

    /** Uses [scrollItem] on [helmItem] from the backpack. */
    fun charge(player: Player, scrollItem: Item, helmItem: Item): Boolean {
        val helm = forAny(helmItem.id) ?: return false
        if (helmItem.id == helm.base && helm.enchanted > 0) {
            sendMessage(player, "Pikkupstix will need to enchant that before it can hold scrolls.")
            return true
        }
        if (scrollItem.id !in SCROLLS) {
            sendMessage(player, "You can only store combat scrolls in your headgear.")
            return true
        }
        var store = of(player)
        if (store != null && store.helm != helm.charged) {
            if (owns(player, store.helm)) {
                sendMessage(player, "You already have some charged headgear.")
                return true
            }
            player.removeAttribute(ATTR) // the old charged helm is gone (lost on death, dropped, destroyed)
            store = null
        }
        if (store != null && store.scroll != scrollItem.id) {
            sendMessage(player, "Your headgear already contains a different type of scroll.")
            return true
        }
        val room = helm.capacity - (store?.count ?: 0)
        if (room <= 0) {
            sendMessage(player, "Your headgear cannot hold any more scrolls.")
            return true
        }
        val n = minOf(room, player.inventory.getAmount(scrollItem.id))
        if (n <= 0 || !player.inventory.remove(Item(scrollItem.id, n))) return true
        if (helmItem.id != helm.charged) replaceSlot(player, helmItem.slot, Item(helm.charged), helmItem)
        if (store == null) player.setAttribute(ATTR, Store(helm.charged, scrollItem.id, n)) else store.count += n
        sendMessage(player, if (n == 1) "You charge the headgear with a scroll." else "You charge the headgear with $n scrolls.")
        return true
    }

    fun commune(player: Player, id: Int) {
        val store = of(player)?.takeIf { it.helm == id }
        if (store == null || store.count <= 0) sendMessage(player, "Your headgear holds no scrolls.")
        else sendMessage(player, "This item contains ${store.count} charges of the ${getItemName(store.scroll)}.")
    }

    /** Takes the scrolls out; the helm goes back to its enchanted (or plain) form where it is. */
    fun uncharge(player: Player, id: Int, equipped: Boolean) {
        val helm = forAny(id) ?: return
        val store = of(player)?.takeIf { it.helm == id }
        if (equipped) {
            val slot = EquipmentContainer.SLOT_HAT
            val item = player.equipment.get(slot)?.takeIf { it.id == id } ?: return
            replaceSlot(player, slot, Item(helm.empty), item, Container.EQUIPMENT)
        } else {
            val item = player.inventory.toArray().firstOrNull { it != null && it.id == id } ?: return
            replaceSlot(player, item.slot, Item(helm.empty), item)
        }
        if (store != null) {
            player.removeAttribute(ATTR)
            addItemOrDrop(player, store.scroll, store.count)
        }
        sendMessage(player, "You remove the scrolls. You will need to use a Summoning scroll on it to charge the headgear up once more.")
    }

    /** Pikkupstix's Enchant option: choose a helm; plain becomes (e), (e) goes back to plain. */
    fun enchant(player: Player, pikkupstix: Node) {
        sendNPCDialogue(player, PIKKUPSTIX, "What would you like disenchanted or enchanted?")
        addDialogueAction(player) { _, _ ->
            sendItemSelect(player, "Choose") { slot, _ ->
                val item = player.inventory[slot] ?: return@sendItemSelect
                val helm = HELMS.firstOrNull { it.enchanted > 0 && (item.id == it.base || item.id == it.enchanted) }
                if (helm == null) {
                    sendMessage(player, "That item can't be enchanted.")
                    return@sendItemSelect
                }
                if (item.id == helm.base && player.skills.getStaticLevel(Skills.SUMMONING) < helm.level) {
                    sendMessage(player, "You need a Summoning level of ${helm.level} to enchant this item.")
                    return@sendItemSelect
                }
                val enchanting = item.id == helm.base
                replaceSlot(player, slot, Item(if (enchanting) helm.enchanted else helm.base), item)
                (pikkupstix as? Entity)?.let { animate(it, 711) }
                sendNPCDialogue(player, PIKKUPSTIX, if (enchanting) "Good choice. Here you go, you can now store spells on it."
                    else "Here you go, I have removed the enchantment from it.")
                addDialogueAction(player) { _, _ -> sendPlayerDialogue(player, "Excellent. Thank you!") }
            }
        }
    }

    const val PIKKUPSTIX = 6971

    /**
     * Called each familiar tick: with a charged helm worn whose scroll is this familiar's, fire the special at the
     * owner's opponent in a multiway fight now and then, from the helm's scrolls.
     */
    @JvmStatic
    fun tick(f: Familiar) {
        val owner = f.owner ?: return
        val store = of(owner) ?: return
        if (store.count <= 0 || owner.equipment.get(EquipmentContainer.SLOT_HAT)?.id != store.helm) return
        if (SummoningScroll.forPouch(f.pouchId)?.itemId != store.scroll) return
        val combat = owner.properties.combatPulse
        if (!combat.isAttacking && !owner.inCombat()) return
        val now = GameWorld.ticks
        if (f.getAttribute(NEXT, 0) > now || f.getAttribute("special-delay", 0) > now) return
        val target = combat.getVictim() ?: owner.getAttribute<Entity>("combat-attacker", null) ?: return
        if (!owner.properties.isMultiZone || !target.isActive) return
        if (!f.helmSpecial(FamiliarSpecial(target))) {
            f.setAttribute(NEXT, now + 5)
            return
        }
        f.setAttribute(NEXT, now + 35 + RandomFunction.random(30))
        f.setAttribute("special-delay", now + 3)
        if (--store.count <= 0) {
            owner.removeAttribute(ATTR)
            val helm = forAny(store.helm) ?: return
            replaceSlot(owner, EquipmentContainer.SLOT_HAT, Item(helm.empty), owner.equipment.get(EquipmentContainer.SLOT_HAT), Container.EQUIPMENT)
            sendMessage(owner, "Your headgear has run out of scrolls.")
        }
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            on(intArrayOf(6970, 6989), IntType.NPC, "enchant") { player, node -> enchant(player, node); true }
            // every scroll on every form of a helm, so a wrong scroll or an unenchanted helm says why
            val anyScroll = SummoningScroll.values().map { it.itemId }.distinct().toIntArray()
            onUseWith(IntType.ITEM, anyScroll, *(CHARGEABLE + ENCHANTABLE)) { player, used, with -> charge(player, used.asItem(), with.asItem()) }
            on(CHARGED, IntType.ITEM, "commune") { player, node -> commune(player, node.id); true }
            on(CHARGED, IntType.ITEM, "uncharge") { player, node -> uncharge(player, node.id, false); true }
            on(CHARGED, IntType.ITEM, "operate") { player, node ->
                openDialogueFile(player, object : DialogueFile() {
                    override fun handle(componentID: Int, buttonID: Int) {
                        when (stage) {
                            0 -> { options("Commune", "Uncharge", title = "What would you like to do?"); stage = 1 }
                            else -> { end(); if (buttonID == 1) commune(player, node.id) else uncharge(player, node.id, true) }
                        }
                    }
                })
                true
            }
            on(intArrayOf(Items.SLAYER_HELMET_E_14636, content.skill.slayer.FullSlayerHelmet.FULL[1]), IntType.ITEM, "disassemble") { player, _ ->
                sendMessage(player, "You need to have Pikkupstix remove the enchantment before you can take it apart.")
                true
            }
        }

        private fun openDialogueFile(player: Player, file: DialogueFile) = core.api.openDialogue(player, file)
    }

    class Save : PersistPlayer {
        override fun savePlayer(player: Player, save: JSONObject) {
            val s = of(player) ?: return
            save[SAVE_KEY] = JSONObject().also { it["helm"] = s.helm; it["scroll"] = s.scroll; it["count"] = s.count }
        }

        override fun parsePlayer(player: Player, data: JSONObject) {
            val o = data[SAVE_KEY] as? JSONObject ?: return
            player.setAttribute(ATTR, Store(o["helm"].toString().toInt(), o["scroll"].toString().toInt(), o["count"].toString().toInt()))
        }
    }
}
