package platform.agent

import content.area.tutisland.*
import content.system.groupironman.GroupIronman
import core.api.closeOverlay
import core.api.getAttribute
import core.api.setAttribute
import core.api.setVarbit
import core.api.setVarp
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import platform.accounts.Characters

/**
 * Takes an agent's new account off Tutorial Island, as the magic tutor's "Yes, I'm ready" does
 * (TutorialMagicTutorDialogueFile, label leave:yes): tutorial complete, the starter pack and bank, Lumbridge. Agents
 * and alts start where the world is (a bank and a town nearby), as LostCity's did; a human's new account still gets
 * the island, because only the agent layer's login calls this. The island's Iron Man pick is made as create_character
 * makes the character instead: its mode, and a group joined or started by name, which its first login takes ([arrive]).
 */
object Tutorial {
    val STARTER_PACK = arrayOf(
        Item(Items.BRONZE_AXE_1351), Item(Items.TINDERBOX_590), Item(Items.SMALL_FISHING_NET_303), Item(Items.SHRIMPS_315),
        Item(Items.BUCKET_1925), Item(Items.EMPTY_POT_1931), Item(Items.BREAD_2309), Item(Items.BRONZE_PICKAXE_1265),
        Item(Items.BRONZE_DAGGER_1205), Item(Items.BRONZE_SWORD_1277), Item(Items.WOODEN_SHIELD_1171), Item(Items.SHORTBOW_841),
        Item(Items.BRONZE_ARROW_882, 25), Item(Items.AIR_RUNE_556, 25), Item(Items.MIND_RUNE_558, 15), Item(Items.WATER_RUNE_555, 6),
        Item(Items.EARTH_RUNE_557, 4), Item(Items.BODY_RUNE_559, 2),
    )
    val STARTER_BANK = arrayOf(Item(Items.COINS_995, 25))
    val LUMBRIDGE: Location = Location.create(3233, 3230, 0)

    fun done(p: Player): Boolean = getAttribute(p, "tutorial:complete", false)

    fun skip(p: Player) {
        if (done(p)) return
        setAttribute(p, "/save:tutorial:complete", true)
        setAttribute(p, "/save:tutorial:stage", 73)
        setVarbit(p, 3756, 0)
        setVarp(p, 281, 1000, true)
        closeOverlay(p)
        p.removeAttribute("close_c_") // the step's hint refuses to close while it is set (Component.setUnclosable)
        p.interfaceManager.closeChatbox()
        p.setAttribute("char-design:accepted", true) // the designer refuses to close until accepted: its default look is kept
        p.interfaceManager.close()
        p.inventory.clear()
        p.bank.clear()
        p.equipment.clear()
        p.interfaceManager.restoreTabs()
        p.interfaceManager.setViewedTab(3)
        p.inventory.add(*STARTER_PACK)
        p.bank.add(*STARTER_BANK)
        platform.scaling.StartingCoins.grant(p) // academy: the starting_coins dial, banked once the tutorial's own bank reset is done (before it, the reset wiped them)
        content.quest.QuestsComplete.complete(p) // academy: the quests_complete dial, as the tutorial ends
        content.system.MusicUnlocks.login(p) // academy: the automatic tracks, held back on the island
        p.interfaceManager.openInfoBars() // the run orb, if skipped before the run step showed it
        TutorialStage.removeHintIcon(p)
        p.unhook(TutorialKillReceiver)
        p.unhook(TutorialFireReceiver)
        p.unhook(TutorialResourceReceiver)
        p.unhook(TutorialUseWithReceiver)
        p.unhook(TutorialInteractionReceiver)
        p.unhook(TutorialButtonReceiver)
        p.unhook(TutorialDialogPreserver)
        p.unhook(TutorialTargetArrow)
        p.unlock()
        p.properties.teleportLocation = LUMBRIDGE
    }

    // ---- the Magic Tutor's Iron Man pick, made as create_character makes the character ----

    /** create_character's modes: the Magic Tutor's choices. */
    val MODES = linkedMapOf("normal" to IronmanMode.NONE, "ironman" to IronmanMode.STANDARD, "hardcore" to IronmanMode.HARDCORE,
        "ultimate" to IronmanMode.ULTIMATE, "group" to IronmanMode.GROUP)

    private fun named(group: String) = group.trim().replace(Regex("\\s+"), " ")

    /** The character [name], not made yet, joins [group] when a member invited it, else starts it, through the calls the
     *  Magic Tutor's Group Iron Man choices make: an error to tell its maker, or null. On the game thread. */
    fun group(name: String, group: String): String? {
        GroupIronman.invitesFor(name).firstOrNull { it.name.equals(named(group), true) }?.let { return GroupIronman.join(name, it) }
        val why = GroupIronman.create(name, group) ?: return null
        return if (GroupIronman.all().any { it.name.equals(named(group), true) })
            "$why ${Characters.key(name)} has no invitation to it: a member invites the name (create_character's invite) before its character is made." else why
    }

    /** [names], none made yet, as one new group [group]: the first starts it and invites the others, who each accept,
     *  through the Magic Tutor's calls. An error naming whose step failed and why (none is then in it), or null. On the game thread. */
    fun group(names: List<String>, group: String): String? {
        GroupIronman.create(names[0], group)?.let { return "${names[0]}: $it" }
        val g = GroupIronman.of(names[0])!!
        for (n in names.drop(1)) {
            val invited = GroupIronman.invite(names[0], n)
            val why = if (g in GroupIronman.invitesFor(n)) GroupIronman.join(n, g) else invited
            if (why != null) { names.takeWhile { it != n }.forEach { GroupIronman.leaveIsland(it) }; return "$n: $why" }
        }
        return null
    }

    /** [group]'s step taken back, its character not made: out of the group, an invitation it took kept for the next try. */
    fun ungroup(name: String) {
        val g = GroupIronman.of(name) ?: return
        GroupIronman.leaveIsland(name, reinvite = g.members.firstOrNull() != Characters.key(name))
    }

    /** A new character's first login (no save yet): the mode its maker chose (create_character) is its own, as the Magic
     *  Tutor would have set it on the island; a Group Iron Man's only while its group holds it. */
    fun arrive(p: Player) {
        val chosen = try { Characters.chosen(p.name) } catch (e: Exception) {
            core.api.log(Tutorial::class.java, core.tools.Log.WARN, "${p.name}'s chosen mode was not read: $e"); null }
        val mode = IronmanMode.values().firstOrNull { it.name == chosen } ?: return
        if (mode == IronmanMode.GROUP && GroupIronman.of(p.name) == null) return
        p.ironmanManager.mode = mode
    }
}
