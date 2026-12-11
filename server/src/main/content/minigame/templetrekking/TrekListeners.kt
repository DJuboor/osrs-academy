package content.minigame.templetrekking

import content.data.Quests
import content.minigame.templetrekking.TempleTrekking.trek
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import core.api.LoginListener
import core.game.component.Component
import core.tools.RandomFunction
import org.rs09.consts.Items

/** The trek's own zone: every event copy is registered with it. Teleports end the trek; the bog judges each step. */
object TrekZone : MapZone("temple trekking", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS) {
    override fun teleport(e: Entity, type: Int, node: Node?): Boolean {
        val player = e as? Player ?: return true
        if (type != -1 && trek(player) != null) TempleTrekking.end(player)
        return true
    }

    override fun death(e: Entity, killer: Entity?): Boolean {
        val player = e as? Player ?: return false
        if (trek(player) != null) TempleTrekking.end(player)
        return false
    }

    override fun move(e: Entity, from: Location, to: Location): Boolean {
        val player = e as? Player ?: return true
        val bog = trek(player)?.event as? TrekEvents.Bog ?: return true
        bog.stepped(player, to)
        return true
    }
}

class TrekListeners : InteractionListener, InterfaceListener {
    private val TOKENS = TempleTrekking.TREK_TOKENS + TempleTrekking.RAMBLE_TOKENS
    private val LOGS = intArrayOf(Items.LOGS_1511, 1521, 1519, 1517, 6333, 6332, 1515, 1513, 2862, 10810, Items.PLANK_960)
    private val GUTHIX = intArrayOf(Items.GUTHIX_BALANCE4_7660, Items.GUTHIX_BALANCE3_7662, Items.GUTHIX_BALANCE2_7664, Items.GUTHIX_BALANCE1_7666)
    private val SANFEW = intArrayOf(Items.SANFEW_SERUM4_10925, Items.SANFEW_SERUM3_10927, Items.SANFEW_SERUM2_10929, Items.SANFEW_SERUM1_10931)
    private val SLASHERS = intArrayOf(Items.KNIFE_946, 1205, 1203, 1207, 1209, 1211, 1213, 1215, 1277, 1279, 1281, 1283, 1285, 1287, 1289, 1291,
        1293, 1295, 1297, 1299, 1301, 1303, 1305, 1321, 1323, 1325, 1327, 1329, 1331, 1333, 4587, 4151, 1351, 1349, 1353, 1355, 1357, 1359, 6739)

    override fun defineListeners() {
        // ---- the people to escort ----
        on(TempleTrekking.FOLLOWER_IDS, IntType.NPC, "Talk-to") { player, node ->
            DialogueLabeller.open(player, FollowerDialogue(), node as NPC); true
        }
        onUseAnyWith(IntType.NPC, *TempleTrekking.FOLLOWER_IDS) { player, used, with -> food(player, used as Item, with as NPC); true }

        on(NPC_ABIDOR, IntType.NPC, "Talk-to") { player, node -> DialogueLabeller.open(player, AbidorDialogue(), node as NPC); true }
        on(NPC_HIYLIK, IntType.NPC, "Talk-to") { player, node -> DialogueLabeller.open(player, HiylikDialogue(), node as NPC); true }
        onUseWith(IntType.NPC, TOKENS + Items.NAIL_BEAST_NAILS_10937, NPC_HIYLIK) { player, used, with ->
            DialogueLabeller.open(player, HiylikDialogue(if (used.id == Items.NAIL_BEAST_NAILS_10937) "nails" else "token"), with as NPC); true
        }

        // ---- the fights ----
        on(3602, IntType.NPC, "Skin") { player, node -> skin(player, node as NPC); true }
        onUseWith(IntType.NPC, Items.DRUID_POUCH_2958, *TrekFoe.HIDDEN_GHASTS) { player, _, with -> (with as? HiddenGhast)?.reveal(player); true }
        onUseWith(IntType.NPC, GUTHIX, *(TrekFoe.JUVINATE.ids + TrekFoe.ANGRY_JUVINATES)) { player, used, with ->
            val m = with as? TrekMonster ?: return@onUseWith true
            (m.event as? TrekEvents.Combat)?.cure(player, m, used.id); true
        }
        onUseWith(IntType.NPC, SANFEW, *TrekFoe.NAIL_BEAST.ids) { player, used, with -> sanfew(player, used.id, with as NPC); true }

        // ---- the paths ----
        on(intArrayOf(13832, 13866, 13867, 13870), IntType.SCENERY, "Continue-trek") { player, _ -> onward(player); true }
        on(13864, IntType.SCENERY, "Continue-trek") { player, _ -> onward(player); true }
        on(13864, IntType.SCENERY, "Escape-event") { player, _ -> escape(player); true }
        on(intArrayOf(13833, 13871), IntType.SCENERY, "Escape") { player, _ -> escape(player); true }
        on(intArrayOf(13831, 13869), IntType.SCENERY, "Evade-event") { player, _ -> evade(player); true }
        on(13868, IntType.SCENERY, "Return-to-Burgh") { player, _ ->
            val t = trek(player) ?: return@on true
            TempleTrekking.abort(player, to = t.origin); true
        }
        on(intArrayOf(13832, 13833, 13866, 13867, 13868, 13870, 13871), IntType.SCENERY, "Look-at") { player, node ->
            sendMessage(player, when (node.id) { 13833, 13871 -> "This path leads away from the trek."; 13868 -> "This path leads back the way you came."; else -> "This path continues the trek." }); true
        }
        on(13873, IntType.SCENERY, "Read") { player, _ ->
            sendDialogue(player, "To continue your trek click the pathway to the north. To end your trek click the pathway to the south."); true
        }

        // ---- the bridge ----
        on(intArrayOf(13834, 13835, 13836, 13837), IntType.SCENERY, "Search") { player, node ->
            val left = 3 - intArrayOf(13834, 13835, 13836, 13837).indexOf(node.id)
            sendMessage(player, if (left == 0) "The bridge looks safe enough to cross now." else "The bridge is broken. It needs $left more ${if (left == 1) "log or plank" else "logs or planks"} to repair it."); true
        }
        onUseWith(IntType.SCENERY, LOGS, 13834, 13835, 13836) { player, used, with ->
            val b = trek(player)?.event as? TrekEvents.Bridge ?: return@onUseWith true
            b.repair(player, used.id, with as Scenery)
        }
        on(13837, IntType.SCENERY, "Walk-across") { player, _ -> (trek(player)?.event as? TrekEvents.Bridge)?.cross(player); true }

        // ---- the river ----
        on(13872, IntType.SCENERY, "Search") { player, _ ->
            if (inInventory(player, Items.KNIFE_946)) sendMessage(player, "You search the backpack but find nothing else of use.")
            else { addItemOrDrop(player, Items.KNIFE_946); sendMessage(player, "You search the backpack and find a knife.") }
            true
        }
        onUseWith(IntType.SCENERY, Items.KNIFE_946, 13847, 13848, 13849) { player, _, with ->
            (trek(player)?.event as? TrekEvents.River)?.cutVine(player, with as Scenery); true
        }
        onUseWith(IntType.ITEM, Items.SHORT_VINE_7778, Items.SHORT_VINE_7778) { player, _, _ ->
            if (amountInInventory(player, Items.SHORT_VINE_7778) < 3) { sendMessage(player, "You need three short vines to make a long one."); return@onUseWith true }
            animate(player, 3740)
            removeItem(player, Item(Items.SHORT_VINE_7778, 3))
            addItem(player, Items.LONG_VINE_7777)
            sendMessage(player, "You wind the vines together into a long vine.")
            true
        }
        onUseWith(IntType.SCENERY, Items.LONG_VINE_7777, 13845) { player, _, with ->
            (trek(player)?.event as? TrekEvents.River)?.throwVine(player, with as Scenery); true
        }
        on(13846, IntType.SCENERY, "Swing-on") { player, _ -> (trek(player)?.event as? TrekEvents.River)?.swing(player); true }
        on(13846, IntType.SCENERY, "Look-at") { player, _ -> sendMessage(player, "A vine hangs from the branch over the river."); true }

        // ---- the bog ----
        onUseWith(IntType.SCENERY, SLASHERS, 13840) { player, _, _ ->
            animate(player, 5249)
            addItemOrDrop(player, Items.BRANCH_7773)
            sendMessage(player, "You cut a branch from the spiny bush.")
            true
        }
        onUseWith(IntType.SCENERY, Items.BRANCH_7773, 13838, 13839) { player, _, with ->
            (trek(player)?.event as? TrekEvents.Bog)?.probe(player, with.location); true
        }
        on(13838, IntType.SCENERY, "Stand-on") { player, node -> forceWalk(player, node.location, "smart"); true }

        // ---- tokens and tomes ----
        on(TOKENS, IntType.ITEM, "Look-at") { player, node -> token(player, node.id); true }
        on(TrekTomes.ALL, IntType.ITEM, "Read") { player, node -> TrekTomes.read(player, node as Item); true }
    }

    override fun defineInterfaceListeners() {
        on(TempleTrekking.MAP) { player, _, _, buttonID, _, _ ->
            val route = when (buttonID) { 14, 15, 52, 53, 57 -> 1; 16, 17, 54, 55, 58 -> 2; 18, 19, 56, 59 -> 3; else -> 0 }
            if (route > 0 && getAttribute(player, "trek:choosing", -1) != -1) TempleTrekking.routeChosen(player, route)
            true
        }
        onClose(TempleTrekking.MAP) { player, _ -> removeAttribute(player, "trek:choosing"); true }
        on(TempleTrekking.FOLLOWER_GIVE) { player, _, opcode, _, slot, _ -> give(player, slot, amountFor(opcode)); true }
        on(TempleTrekking.FOLLOWER_INV) { player, _, opcode, _, slot, _ -> takeBack(player, slot, amountFor(opcode)); true }
        onClose(TempleTrekking.FOLLOWER_INV) { player, _ -> removeAttribute(player, "trek:given"); player.interfaceManager.restoreTabs(); true }
    }

    // ---- moving on ----

    private fun onward(player: Player) {
        val t = trek(player) ?: return
        val ev = t.event ?: return
        if (!ev.canContinue()) { sendMessage(player, "You can't continue the trek until you've dealt with what's in the way."); return }
        TempleTrekking.advance(player)
    }

    private fun escape(player: Player) {
        if (trek(player) == null) return
        sendMessage(player, "You abandon the trek.")
        TempleTrekking.abort(player)
    }

    private fun evade(player: Player) {
        val t = trek(player) ?: return
        val ev = t.event ?: return
        if (!ev.canEvade()) {
            sendMessage(player, if (t.route == 2) "You need to fight off at least half of them before you can evade them." else "You can't evade this encounter.")
            return
        }
        ev.cleared = false
        t.bonus = 0.2
        TempleTrekking.advance(player)
    }

    // ---- the fights ----

    private fun skin(player: Player, corpse: NPC) {
        if (!inInventory(player, Items.KNIFE_946)) { sendMessage(player, "You need a knife to skin the snake."); return }
        animate(player, 5249)
        addItemOrDrop(player, Items.SNAKE_HIDE_7801, RandomFunction.random(2, 6))
        sendMessage(player, "You skin the swamp snake.")
        corpse.transform(3603)
        runTask(player, 3) { if (corpse.isActive) corpse.clear() }
    }

    /** A Sanfew serum on a nail beast: 20 to 40 damage, Attack experience, and no weapon in hand. */
    private fun sanfew(player: Player, potion: Int, beast: NPC) {
        val weapon = getItemFromEquipment(player, EquipmentSlot.WEAPON)
        if (weapon != null) {
            if (freeSlots(player) < 1) { sendMessage(player, "You need your hands free to do that."); return }
            if (!player.equipment.remove(weapon) || !addItem(player, weapon.id, weapon.amount)) return
        }
        val i = SANFEW.indexOf(potion)
        if (!removeItem(player, potion)) return
        addItem(player, if (i == 3) Items.VIAL_229 else SANFEW[i + 1])
        val dmg = RandomFunction.random(20, 41)
        impact(beast, dmg)
        rewardXP(player, Skills.ATTACK, dmg * 4.0)
        sendMessage(player, "The nail beast shrieks as the serum burns it!")
    }

    // ---- the follower's pack ----

    private fun food(player: Player, item: Item, npc: NPC) {
        val t = trek(player)
        val script = TrekScripts.BY_NPC[npc.id]
        if (t != null && t.follower === npc) {
            // during the trek any food goes down, and heals ten
            if (!item.definition.hasAction("Eat")) return
            if (npc.skills.lifepoints >= npc.skills.maximumLifepoints) { sendMessage(player, "${t.def.name} isn't hungry."); return }
            if (!removeItem(player, item.id)) return
            heal(npc, 10)
            script?.thanks?.takeIf { it.isNotBlank() }?.let { sendChat(npc, it) }
            return
        }
        val def = TempleTrekking.follower(npc.id) ?: return
        if (!TempleTrekking.PACK_FOOD.containsKey(item.id)) { sendMessage(player, "${def.name} doesn't want that."); return }
        DialogueLabeller.open(player, PackDialogue(), npc)
    }

    private fun amountFor(opcode: Int) = when (opcode) { 155 -> 1; 196 -> 5; 124 -> 10; 199 -> 28; 234 -> -1; else -> 1 }

    private fun give(player: Player, slot: Int, amount: Int) {
        if (amount < 0) { sendInputDialogue(player, true, "Enter the amount:") { v -> give(player, slot, (v as Int)) }; return }
        val item = player.inventory.get(slot) ?: return
        if (!TempleTrekking.PACK_FOOD.containsKey(item.id)) { sendMessage(player, "They won't take that in their pack."); return }
        val pack = TempleTrekking.pack(player)
        val given = getAttribute(player, "trek:given", ArrayList<Int>())
        var n = 0
        while (n < amount && pack.size < TempleTrekking.PACK_SIZE && removeItem(player, item.id)) { pack.add(item.id); given.add(item.id); n++ }
        if (pack.size >= TempleTrekking.PACK_SIZE && n < amount) sendMessage(player, "Their pack is full.")
        TempleTrekking.savePack(player, pack)
        setAttribute(player, "trek:given", given)
        refreshPack(player)
    }

    private fun takeBack(player: Player, slot: Int, amount: Int) {
        val given = getAttribute(player, "trek:given", ArrayList<Int>())
        val id = given.getOrNull(slot) ?: return
        val pack = TempleTrekking.pack(player)
        var n = 0
        while (n < maxOf(1, amount) && given.remove(id) && pack.remove(id)) { addItemOrDrop(player, id); n++ }
        TempleTrekking.savePack(player, pack)
        refreshPack(player)
    }

    // ---- tokens ----

    private fun token(player: Player, id: Int) {
        val ramble = id in TempleTrekking.RAMBLE_TOKENS
        val here = if (ramble) TempleTrekking.nearHiylik(player) else TempleTrekking.inBurghBank(player)
        if (!here) {
            sendMessage(player, if (ramble) "You can exchange this token with Hiylik Myna, outside Paterdomus." else "You can exchange this token at the Burgh de Rott bank.")
            return
        }
        DialogueLabeller.open(player, RewardDialogue(id), NPC(NPC_HIYLIK))
    }

    companion object {
        const val NPC_ABIDOR = 3635
        const val NPC_HIYLIK = 1514

        /** The pack interface: what was put in this time (to take back) and how much room is left. */
        fun openPack(player: Player) {
            setAttribute(player, "trek:given", ArrayList<Int>())
            openInterface(player, TempleTrekking.FOLLOWER_INV)
            openSingleTab(player, TempleTrekking.FOLLOWER_GIVE)
            refreshPack(player)
        }

        fun refreshPack(player: Player) {
            val given = getAttribute(player, "trek:given", ArrayList<Int>())
            val left = TempleTrekking.PACK_SIZE - TempleTrekking.pack(player).size
            PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, TempleTrekking.FOLLOWER_INV, 78, -1, given.map { Item(it) }.toTypedArray(), false))
            PacketRepository.send(ContainerPacket::class.java, ContainerContext(player, TempleTrekking.FOLLOWER_GIVE, 0, 93, player.inventory.toArray(), false))
            player.packetDispatch.sendIfaceSettings(1086, 78, TempleTrekking.FOLLOWER_INV, 0, TempleTrekking.PACK_SIZE)
            player.packetDispatch.sendIfaceSettings(1086, 0, TempleTrekking.FOLLOWER_GIVE, 0, 27)
            setInterfaceText(player, "$left", TempleTrekking.FOLLOWER_INV, 80)
        }
    }
}

/** The Burgh de Rott refugees and the Paterdomus mercenaries, from their transcripts. */
class FollowerDialogue : DialogueLabeller() {
    override fun addConversation() {
        val id = npc!!.id
        val s = TrekScripts.BY_NPC[id] ?: return
        val def = TempleTrekking.follower(id) ?: return
        val shown = def.id
        exec { player, npc ->
            val t = trek(player)
            loadLabel(player, when {
                t != null && t.follower === npc -> if (npc.inCombat()) "combat" else "c${RandomFunction.random(maxOf(1, s.chatter.size))}"
                t != null -> "busy"
                !TempleTrekking.canStart(player, def) -> "unready"
                else -> "start"
            })
        }
        label("combat")
            npc(shown, s.combat.ifBlank { "Can't you see I'm being attacked...?" })
        s.chatter.forEachIndexed { i, line -> label("c$i"); npc(shown, line) }
        label("busy")
            npc(shown, "You're already guiding someone. Come back for me another time.")
        label("unready")
            npc(shown, if (def.ramble) "I'm waiting for a guide to take me to Burgh de Rott, but I don't think you know the way." else "I'm waiting for a guide to Paterdomus, but I don't think you know the way through the swamps.")
        label("start")
            s.opening.forEach { if (it.player) player(it.text) else npc(shown, it.text) }
            goto("opts")
        label("opts")
            options(*s.options.mapIndexed { i, o -> DialogueOption("o$i", o.label, skipPlayer = true) }.toTypedArray())
        s.options.forEachIndexed { i, o ->
            label("o$i")
            when {
                o.label.startsWith("I can take you") -> {
                    o.lines.firstOrNull { it.player }?.let { player(it.text) }
                    exec { player, _ -> if (TempleTrekking.hasFollower(player)) loadLabel(player, "has-follower") }
                    s.accept.forEach { npc(shown, it) }
                    exec { player, _ -> TempleTrekking.chooseRoute(player, def) }
                }
                o.label.startsWith("Ok, thanks") -> o.lines.forEach { if (it.player) player(it.text) else npc(shown, it.text) }
                else -> {
                    o.lines.forEach { if (it.player) player(it.text) else npc(shown, it.text) }
                    goto("opts")
                }
            }
        }
        label("has-follower")
            npc(shown, s.follower)
    }
}

/** Food used on a waiting follower: they open their pack. */
class PackDialogue : DialogueLabeller() {
    override fun addConversation() {
        val s = TrekScripts.BY_NPC[npc!!.id]
        npc(TempleTrekking.follower(npc!!.id)?.id ?: npc!!.id, s?.food?.ifBlank { null } ?: "Ah, so you want to give me some supplies, eh? Let me just open me backpack.")
        exec { player, _ -> TrekListeners.openPack(player) }
    }
}

/** Abidor Crank, the good samaritan: his blessing on a trek, and a word on the road. */
class AbidorDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val ev = trek(player)?.event as? TrekEvents.Abidor
            loadLabel(player, if (ev != null && !ev.blessed) "bless" else "again")
        }
        label("bless")
            player("Hello there...")
            npc("Ahhh, hello there my friend. You look like you could do with some assistance.")
            player("We do?")
            npc("Yes, of course... Here, prepare yourselves!")
            exec { player, _ -> (trek(player)?.event as? TrekEvents.Abidor)?.bless(player) }
            npc("There you go... Right, I must be off now. Good luck with your travels.")
        label("again")
            player("Hello there...")
            npc("Ohhh, hello again... sorry my friend, but I have to get going.")
    }
}

/** Hiylik Myna at Paterdomus: the mercenaries' holy man, who holds their wealth for the guide. */
class HiylikDialogue(private val entry: String = "") : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                entry == "nails" -> "nails-used"
                entry == "token" -> "token-used"
                isQuestComplete(player, Quests.DARKNESS_OF_HALLOWVALE) -> "after"
                else -> "before"
            })
        }
        label("before")
            options(DialogueOption("why", "Can you tell me why you're here?"), DialogueOption("bye", "I'd best be off."), title = "Select an option")
        label("why")
            npc("Of course. I plan to assist the forces of Saradomin who will come to our aid, and fight against the legions of vampyres that infest this foul place. These brave mercenaries shall need a guide.")
            npc("When a guide arrives, I will aid the mercenary by holding their wealth for their eventual return. The mercenary will repay the guide by giving them a token for items which I am holding.")
            npc("I shall give such items to the guide as payment for their services once I'm handed the token.")
            player("What items will you hold?")
            npc("Oh, the range of items is very varied. Mercenaries tend to hold raw materials in high esteem and so will deposit those with me. They also seem to be good bartering items.")
            npc("Generally, things like uncooked lobsters, coal, silver bars, bow strings. Things which are useful! Plus the odd tome of experience, which are considered incredibly useful.")
            goto("before")
        label("bye")
            player("I'd best be off.")
        label("after")
            npc("Hello friend. What can I do for you?")
            goto("after-opts")
        label("after-opts")
            options(
                DialogueOption("exchange", "Could you exchange my tokens for me?", optionIf = { p, _ -> TempleTrekking.RAMBLE_TOKENS.any { inInventory(p, it) } }),
                DialogueOption("nails", "Do you know what these nail beast nails are used for?", optionIf = { p, _ -> inInventory(p, Items.NAIL_BEAST_NAILS_10937) }),
                DialogueOption("why2", "Can you tell me why you're here?"),
                DialogueOption("thanks", "Ok, thanks."),
                title = "Select an option")
        label("exchange")
            npc("Of course, friend. Show me the token and choose what you'd like for it.")
            exec { player, _ -> TempleTrekking.RAMBLE_TOKENS.firstOrNull { inInventory(player, it) }?.let { DialogueLabeller.open(player, RewardDialogue(it), npc!!) } }
        label("nails")
            npc("Hmmm, not really sure. They do look disgusting though..oh, actually, I remember some other adventurers taking some of these to Sanfew now...something about being able to make a potion with them.")
            player("Ok, so perhaps Sanfew knows then?")
            npc("Maybe. It's worth a try. Next time you're in Taverley, pop in and ask him. I think I remember some adventurers saying something about a serum though, some sort of potion that can be made with them.")
            goto("after-opts")
        label("why2")
            npc("Of course. These mercenaries are here waiting for someone to take them down to Burgh de Rott. They want to do their bit against the vampyres.")
            npc("I hold some items for these good hearted souls so that the guide can be recompensed when the job is done.")
            goto("after-opts")
        label("thanks")
            player("Ok, thanks.")
        label("nails-used")
            line("You show the priest the nail beast nails.")
            player("Do you know what these are? Or what they're used for?")
            npc("Hmmm, not really sure. They do look disgusting though..oh, actually, I remember some other adventurers taking some of these to Sanfew now...something about being able to make a potion with them.")
            player("Ok, so perhaps Sanfew knows then?")
            npc("Maybe? It's worth a try. Next time you're in Taverley, pop in and ask him. I think I remember some adventurers saying something about a serum though, some sort of potion that can be made with them.")
            player("Ok, thanks.")
        label("token-used")
            line("You show the priest the token.")
            npc("Oh well done! Thank you for aiding our citizens.")
            exec { player, _ -> TempleTrekking.RAMBLE_TOKENS.firstOrNull { inInventory(player, it) }?.let { DialogueLabeller.open(player, RewardDialogue(it), npc!!) } }
    }
}

/** The token's worth, taken as one of the held goods. */
class RewardDialogue(private val token: Int) : DialogueLabeller() {
    override fun addConversation() {
        val r = TempleTrekking.Reward.values()
        options(*r.take(4).map { DialogueOption(it.name, it.label, skipPlayer = true) }.toTypedArray(),
            DialogueOption("more", "More...", skipPlayer = true), title = "Choose your reward")
        label("more")
            options(*r.drop(4).map { DialogueOption(it.name, it.label, skipPlayer = true) }.toTypedArray(),
                DialogueOption("back", "Back...", skipPlayer = true), title = "Choose your reward")
        label("back")
            exec { player, _ -> DialogueLabeller.open(player, RewardDialogue(token), npc!!) }
        for (reward in r) {
            label(reward.name)
            exec { player, _ -> TempleTrekking.claim(player, token, reward) }
        }
    }
}

/** The Burgh de Rott refugees show once In Aid of the Myreque is done; the mercenaries once Darkness of Hallowvale is. */
class TrekLogin : LoginListener {
    override fun login(player: Player) {
        setVarbit(player, TempleTrekking.VB_TREK_NPCS, if (isQuestComplete(player, Quests.IN_AID_OF_THE_MYREQUE)) 1 else 0)
        setVarbit(player, TempleTrekking.VB_RAMBLE_NPCS, if (isQuestComplete(player, Quests.DARKNESS_OF_HALLOWVALE)) 1 else 0)
    }
}
