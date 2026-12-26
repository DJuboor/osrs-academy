package content.area.tutisland

import content.interfaces.RulesAndInfo

import content.system.groupironman.GroupIronman
import core.ServerConstants
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.link.IronmanMode
import core.game.node.entity.player.link.TeleportManager
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.plugin.Initializable
import core.worker.ManagementEvents
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import proto.management.JoinClanRequest

@Initializable
class TutorialMagicTutorDialogue : InteractionListener {
    override fun defineListeners() {
        on(NPCs.MAGIC_INSTRUCTOR_946, NPC, "talk-to") { player, _ ->
            val stage = getAttribute(player, "tutorial:stage", 0)
            if (stage == 70 && inInventory(player, Items.AIR_RUNE_556) && inInventory(player, Items.MIND_RUNE_558)) {
                // Player should be killing chickens instead, and could be. Instead of opening the dialogue and doing nothing (which will make you lose the tutorial island dialog), do nothing at all
                return@on true
            }
            openDialogue(player, TutorialMagicTutorDialogueFile(), NPC(NPCs.MAGIC_INSTRUCTOR_946))
            return@on true
        }
    }
}

class TutorialMagicTutorDialogueFile : DialogueLabeller() {
    private companion object {
        const val GROUP_SAID = "tutorial:group-said"
        const val INVITES_SHOWN = 4 // with Back, the five lines an options box holds
    }

    override fun addConversation() {
        val STARTER_PACK = arrayOf(
            Item(Items.BRONZE_AXE_1351),
            Item(Items.TINDERBOX_590),
            Item(Items.SMALL_FISHING_NET_303),
            Item(Items.SHRIMPS_315),
            Item(Items.BUCKET_1925),
            Item(Items.EMPTY_POT_1931),
            Item(Items.BREAD_2309),
            Item(Items.BRONZE_PICKAXE_1265),
            Item(Items.BRONZE_DAGGER_1205),
            Item(Items.BRONZE_SWORD_1277),
            Item(Items.WOODEN_SHIELD_1171),
            Item(Items.SHORTBOW_841),
            Item(Items.BRONZE_ARROW_882, 25),
            Item(Items.AIR_RUNE_556, 25),
            Item(Items.MIND_RUNE_558, 15),
            Item(Items.WATER_RUNE_555, 6),
            Item(Items.EARTH_RUNE_557, 4),
            Item(Items.BODY_RUNE_559, 2)
        )
        val STARTER_BANK = arrayOf(Item(Items.COINS_995, 25))

        exec { player, _ ->
            when (getAttribute(player, "tutorial:stage", 0)) {
                67 -> loadLabel(player, "hello")
                69 -> loadLabel(player, "spelllist")
                70 -> {
                    if (!inInventory(player, Items.AIR_RUNE_556, 1) || !inInventory(player, Items.MIND_RUNE_558, 1)) {
                        loadLabel(player, "givemorerunes")
                    } else {
                        goto("nowhere")
                    }
                }
                71 -> loadLabel(player, "finishedtutorial")
                else -> goto("nowhere")
            }
        }

        label("hello")
            player(ChatAnim.FRIENDLY, "Hello.", unclosable = true)
            npc(ChatAnim.FRIENDLY, "Good day, newcomer. My name is Terrova. I'm here to tell you about Magic. Let's start by opening your spell list.", unclosable = true)
            exec { player, _ ->
                setAttribute(player, "tutorial:stage", 68)
                TutorialStage.load(player, 68)
            }

        label("spelllist")
            npc(ChatAnim.FRIENDLY, "Good. This is a list of your spells. Currently you can only cast one offensive spell called Wind Strike. Let's try it out on one of those chickens.", unclosable = true)
            exec { player, _ ->
                setAttribute(player, "tutorial:stage", 70)
                addItemOrDrop(player, Items.AIR_RUNE_556, 15)
                addItemOrDrop(player, Items.MIND_RUNE_558, 15)
            }
            item(Item(Items.AIR_RUNE_556), Item(Items.MIND_RUNE_558), "Terrova gives you 15 air runes and 15 mind runes!", unclosable = true)
            exec { player, _ -> TutorialStage.load(player, 70) }

        label("givemorerunes")
            exec { player, _ ->
                addItemOrDrop(player, Items.AIR_RUNE_556, 5)
                addItemOrDrop(player, Items.MIND_RUNE_558, 5)
            }
            item(Item(Items.AIR_RUNE_556), Item(Items.MIND_RUNE_558), "You receive some spare runes.", unclosable = true)
            exec { player, _ -> TutorialStage.load(player, 70) }

        label("finishedtutorial")
            exec { player, _ ->
                if (ServerConstants.XP_RATES || ServerConstants.IRONMAN) {
                    loadLabel(player, "talk about inauthentic")
                } else {
                    loadLabel(player, "leave")
                }
            }

        label("talk about inauthentic")
            npc(ChatAnim.FRIENDLY, if (ServerConstants.IRONMAN) "One last thing. Would you like to be an Iron Man? An Iron Man gets everything alone: no trading at all." else "One last thing. Would you like to change how fast you learn?", unclosable = true)
            goto("inauthentic")

        label("inauthentic")
            options(
                DialogueOption("xprate","Change my XP rate (now ${player?.skills?.experienceMultiplier}x).", skipPlayer = true) { _, _ ->
                    return@DialogueOption ServerConstants.XP_RATES
                },
                DialogueOption("ironman", if (player?.ironmanManager?.mode ?: IronmanMode.NONE == IronmanMode.NONE) "I'd like to be an Iron Man." else "I'd like to change my Iron Man mode.", skipPlayer = true) { player, _ ->
                    return@DialogueOption ServerConstants.IRONMAN && !player.ironmanManager.isRemoved // a status given up never comes back
                },
                DialogueOption("leave","I'm ready now."),
                unclosable = true)

        label("xprate")
            options(
                DialogueOption("1.0x","1x", skipPlayer = true),
                DialogueOption("2.5x","2.5x", skipPlayer = true),
                DialogueOption("5.0x","5x", skipPlayer = true),
                title = "Choose an XP rate",
                unclosable = true
            )
            for (rate in doubleArrayOf(1.0, 2.5, 5.0)) {
                label("${rate}x")
                exec { player, _ -> player.skills.experienceMultiplier = rate; platform.scaling.XpRate.send(player) }
                manual(unclosable = true) { player, _ -> player.dialogueInterpreter.sendDialogue("Your XP rate is now ${rate}x.") }
                goto("inauthentic")
            }

        label("ironman")
            options(
                DialogueOption("STANDARD","Iron Man", skipPlayer = true),
                DialogueOption("HARDCORE","Hardcore Iron Man (one life)", skipPlayer = true),
                DialogueOption("ULTIMATE","Ultimate Iron Man (no bank)", skipPlayer = true),
                DialogueOption("GROUP","Group Iron Man (2 to 5 players)", skipPlayer = true),
                DialogueOption("NONE","No Iron Man", skipPlayer = true),
                title = "Choose a mode"
            )
            for (mode in arrayOf(IronmanMode.NONE, IronmanMode.STANDARD, IronmanMode.HARDCORE, IronmanMode.ULTIMATE)) {
                label(mode.name)
                exec { player, _ -> GroupIronman.leaveIsland(player); player.ironmanManager.mode = mode }
                manual(unclosable = true){ player, _ -> return@manual player.dialogueInterpreter.sendDialogue(*splitLines(when (mode) {
                    IronmanMode.NONE -> "You are not an Iron Man."
                    IronmanMode.STANDARD -> "You are now an Iron Man."
                    IronmanMode.HARDCORE -> "You are now a Hardcore Iron Man. If you die, you become an ordinary Iron Man."
                    else -> "You are now an Ultimate Iron Man. You cannot use a bank."
                })) }
                exec { player, _ -> loadLabel(player, if (player.ironmanManager.mode == IronmanMode.NONE) "inauthentic" else "ironwarning") }
            }

        // Group Iron Man: a player starts a group and invites others by name; each accepts here, before leaving the island
        label("GROUP")
            exec { player, _ -> loadLabel(player, if (GroupIronman.of(player.name) != null) "group" else "group:new") }

        label("group:new")
            options(
                DialogueOption("group:create", "Start a new group", skipPlayer = true),
                DialogueOption("group:invites", "Accept an invitation", skipPlayer = true) { player, _ -> GroupIronman.invitesFor(player).isNotEmpty() },
                DialogueOption("ironman", "Back", skipPlayer = true),
                title = "Group Iron Man")

        label("group:create")
            input(InputType.STRING_SHORT, "Enter a name for your group:")
            exec { player, _ -> setAttribute(player, GROUP_SAID, GroupIronman.create(player, optInput.toString())
                ?: "You start the Iron Man group ${GroupIronman.of(player.name)?.name}. Invite up to ${GroupIronman.MAX - 1} players; each accepts with me before they leave the island.") }
            manual(unclosable = true) { player, _ -> player.dialogueInterpreter.sendDialogue(*splitLines(getAttribute(player, GROUP_SAID, ""))) }
            goto("GROUP")

        label("group")
            options(
                DialogueOption("group:invite", "Invite a player", skipPlayer = true) { player, _ -> (GroupIronman.of(player.name)?.members?.size ?: GroupIronman.MAX) < GroupIronman.MAX },
                DialogueOption("group:who", "Who is in my group?", skipPlayer = true),
                DialogueOption("inauthentic", "That's everyone", skipPlayer = true),
                title = "Your Iron Man group")

        label("group:invite")
            input(InputType.STRING_SHORT, "Enter the name of the player to invite:")
            exec { player, _ -> setAttribute(player, GROUP_SAID, GroupIronman.invite(player, optInput.toString())) }
            manual(unclosable = true) { player, _ -> player.dialogueInterpreter.sendDialogue(*splitLines(getAttribute(player, GROUP_SAID, ""))) }
            goto("group")

        label("group:who")
            manual(unclosable = true) { player, _ ->
                val g = GroupIronman.of(player.name)
                player.dialogueInterpreter.sendDialogue(*splitLines(if (g == null) "You are not in a group." else
                    "${g.name}: ${g.members.joinToString(", ")}." + (if (g.invites.isEmpty()) "" else " Invited: ${g.invites.joinToString(", ")}.")))
            }
            goto("group")

        label("group:invites")
            options(
                *(0 until INVITES_SHOWN).map { i -> DialogueOption("group:join$i", player?.let { GroupIronman.invitesFor(it).getOrNull(i)?.name } ?: "", skipPlayer = true) { player, _ -> GroupIronman.invitesFor(player).size > i } }.toTypedArray(),
                DialogueOption("group:new", "Back", skipPlayer = true),
                title = "Join which group?")
            for (i in 0 until INVITES_SHOWN) {
                label("group:join$i")
                exec { player, _ ->
                    val g = GroupIronman.invitesFor(player).getOrNull(i)
                    setAttribute(player, GROUP_SAID, (if (g == null) "That invitation is gone." else GroupIronman.join(player, g)) ?: "You join the Iron Man group ${g!!.name}.")
                }
                manual(unclosable = true) { player, _ -> player.dialogueInterpreter.sendDialogue(*splitLines(getAttribute(player, GROUP_SAID, ""))) }
                goto("GROUP")
            }

        label("ironwarning")
            manual(unclosable = true) { player, _ -> player.dialogueInterpreter.sendDialogue(*splitLines("An Iron Man cannot trade, use the Grand Exchange or pick up other players' drops, and some quests may be out of reach. You can change your mind until you leave the island.")) }
            goto("inauthentic")

        label("leave")
            npc(ChatAnim.FRIENDLY, "Well, you're all finished here now. I'll give you a reasonable number of starting items when you leave.", unclosable = true)
            options(
                DialogueOption("leave:yes","Yes, I'm ready.","I'm ready to go now, thank you.", ChatAnim.FRIENDLY),
                DialogueOption("nowhere","No, not yet.","I'm not quite ready to go yet, thank you.", ChatAnim.FRIENDLY),
                title = "Leave Tutorial Island?",
                unclosable = true
            )

        label("leave:yes")
            manual { player, _ ->
                setAttribute(player, "/save:tutorial:complete", true)
                setVarbit(player, 3756, 0)
                setVarp(player, 281, 1000, true)
                teleport(player, Location.create(3233, 3230), TeleportManager.TeleportType.NORMAL)
                closeOverlay(player)

                player.inventory.clear()
                player.bank.clear()
                player.equipment.clear()
                player.interfaceManager.restoreTabs()
                player.interfaceManager.setViewedTab(3)
                player.inventory.add(*STARTER_PACK)
                player.bank.add(*STARTER_BANK)
                platform.scaling.StartingCoins.grant(player) // academy: the starting_coins dial, banked once the tutorial's own bank reset is done (before it, the reset wiped them)
                content.quest.QuestsComplete.complete(player) // academy: the quests_complete dial, as the tutorial ends (at login it waited for a relog)
                content.system.MusicUnlocks.login(player) // academy: the automatic tracks, held back on the island

                TutorialStage.removeHintIcon(player)
                player.unhook(TutorialKillReceiver)
                player.unhook(TutorialFireReceiver)
                player.unhook(TutorialResourceReceiver)
                player.unhook(TutorialUseWithReceiver)
                player.unhook(TutorialInteractionReceiver)
                player.unhook(TutorialButtonReceiver)
                player.unhook(TutorialDialogPreserver)
                player.unhook(TutorialTargetArrow)

                if (GameWorld.settings!!.enable_default_clan) {
                    player.communication.currentClan = platform.live.GlobalChannel.owner

                    val clanJoin = JoinClanRequest.newBuilder()
                    clanJoin.clanName = platform.live.GlobalChannel.owner
                    clanJoin.username = player.name

                    ManagementEvents.publish(clanJoin.build())
                }

                // This shows the actual dialog, which is what this manual stage is for.
                // Dialog is from 2007 or thereabouts.
                // Original is five lines, but if the same is done here it will break. Need to find another way of showing all this information.
                player.dialogueInterpreter.sendDialogue(
                    "Welcome to Lumbridge! To get more help, simply click on the",
                    "Lumbridge Guide or one of the Tutors - these can be found by looking",
                    "for the question mark icon on your mini-map. If you find you are lost",
                    "at any time, look for a signpost or use the Lumbridge Home Port Spell."
                )
                if (ServerConstants.RULES_AND_INFO_ENABLED) {
                    RulesAndInfo.openFor(player)
                    // The teleport finishing will release the player, so we need to relock them here
                    queueScript(player, 4, QueueStrength.SOFT) { _ ->
                        player.lock()
                        return@queueScript stopExecuting(player)
                    }
                }
                return@manual null
            }

        label("nowhere")
            exec { player, _ -> sendStageDialog(player) }
    }
}
