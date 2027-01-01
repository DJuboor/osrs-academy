package core.net.packet

import content.interfaces.StockMarket
import content.skill.magic.SpellListener
import content.skill.magic.SpellListeners
import content.skill.magic.SpellUtils
import content.skill.summoning.FamiliarSpecial
import core.ServerConstants
import core.api.getAttribute
import core.api.log
import core.api.sendMessage
import core.api.utils.Vector
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.NPCDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.container.Container
import core.game.container.impl.BankContainer
import core.game.event.ButtonClickEvent
import core.game.ge.GrandExchange.Companion.getOfferStats
import core.game.ge.GrandExchange.Companion.getRecommendedPrice
import core.game.ge.GrandExchangeOffer
import core.game.ge.PriceIndex
import core.game.interaction.*
import core.game.node.Node
import core.game.node.entity.combat.spell.MagicSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.LogType
import core.game.node.entity.player.info.PlayerMonitor
import core.game.node.entity.player.info.Rights
import core.game.node.entity.player.info.login.LoginConfiguration
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.system.command.CommandSystem
import core.game.system.command.PlayerCommands
import core.game.system.communication.ClanRank
import core.game.system.communication.CommunicationInfo
import core.game.system.communication.GlobalChat
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.repository.Repository
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.ChatMessage
import core.net.amsc.MSPacketRepository
import core.net.packet.context.PlayerContext
import core.net.packet.`in`.Packet
import core.net.packet.`in`.RunScript
import core.net.packet.out.ClearMinimapFlag
import core.tools.Log
import core.worker.ManagementEvents
import org.rs09.consts.Components
import proto.management.ClanMessage
import proto.management.JoinClanRequest
import proto.management.LeaveClanRequest
import java.io.PrintWriter
import java.io.StringWriter
import java.lang.Math.min
import java.util.*

object PacketProcessor {
    private var queue = LinkedList<Packet>()
    private var processingQueue = LinkedList<Packet>()
    private val queueLock = Any()

    @JvmStatic fun enqueue(pkt: Packet) {
        synchronized(queueLock) {
            queue.addLast(pkt)
        }
    }

    @JvmStatic fun processQueue() {
        synchronized(queueLock) {
            if (queue.isEmpty()) {
                return
            }
            val queued = queue
            queue = processingQueue
            processingQueue = queued
        }
        var pkt: Packet
        while (processingQueue.isNotEmpty()) {
            pkt = processingQueue.pollFirst() ?: return
            if (pkt is Packet.NoProcess) {
                synchronized(queueLock) {
                    queue.clear()
                }
                processingQueue.clear()
                return
            }
            try {
                process(pkt)
            } catch (e: Throwable) {
                // academy: an Error too (a stack overflow, a TODO()) is the packet's, not the tick thread's end; running out of
                // memory still ends the world, to its restart
                if (e is VirtualMachineError && e !is StackOverflowError) throw e
                failed(pkt, e)
            }
        }
    }

    /** academy: how often one player's reports may look a name up in the account store. */
    const val REPORT_LOOKUP_MS = 5_000L

    /** academy: how many times a minute one stack trace is logged in full; past it, one line says it repeats. */
    const val TRACES_A_MINUTE = 3
    private val traces = HashMap<String, Int>()
    private var tracesSince = 0L

    /**
     * academy: a packet's handler threw. Its own trace is logged, not the tick's so far: one writer for the tick logged every
     * failure with all the traces before it (n failures, n² text, each line kept for bug reports), and a client can send
     * ten failing packets of an opcode a tick. The same trace is logged in full [TRACES_A_MINUTE] times a minute.
     */
    internal fun failed(pkt: Packet, e: Throwable) {
        val now = System.currentTimeMillis()
        if (now - tracesSince >= 60_000 || traces.size > 1000) { traces.clear(); tracesSince = now }
        val seen = traces.merge(e.javaClass.name + e.stackTrace.take(8).joinToString(), 1, Int::plus)!!
        if (seen > TRACES_A_MINUTE + 1) return
        if (seen > TRACES_A_MINUTE) return log(this::class.java, Log.ERR, "Error Processing ${pkt::class.java.simpleName}: $e (again: not logged again this minute)")
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        log(this::class.java, Log.ERR, "Error Processing ${pkt::class.java.simpleName}: $sw")
    }

    private fun process(pkt: Packet) {
        platform.agent.Copilot.seen(pkt) // academy: a human's own click or walk pauses a co-pilot agent playing their character
        platform.live.Recorder.seen(pkt) // academy: the player's last actions, for a bug report they file
        platform.live.BotWatch.seen(pkt) // academy: the staff's Bot watch (world.staff_tools)
        when (pkt) {
            is Packet.ItemAction -> processItemAction(pkt)
            is Packet.NpcAction -> processNpcAction(pkt)
            is Packet.SceneryAction -> processSceneryAction(pkt)
            is Packet.PlayerAction -> processPlayerAction(pkt)
            is Packet.PlayerAttack -> pkt.player.attack(pkt.other) // academy: AttackOptionPlugin's handler
            is Packet.GroundItemAction -> processGroundItemAction(pkt)
            is Packet.UseWithNpc,
            is Packet.UseWithItem,
            is Packet.UseWithScenery,
            is Packet.UseWithGroundItem,
            is Packet.UseWithPlayer -> processUseWith(pkt)
            is Packet.IfAction -> processIfAction(pkt)
            is Packet.CloseIface -> processCloseIface(pkt)
            is Packet.WorldspaceWalk,
            is Packet.MinimapWalk,
            is Packet.InteractWalk -> processWalkPacket(pkt)
            is Packet.AddFriend -> { CommunicationInfo.add(pkt.player, pkt.username); platform.bots.BotTalk.friended(pkt.player, pkt.username) } // academy: a bot added as a friend shows online
            is Packet.RemoveFriend -> CommunicationInfo.remove(pkt.player, pkt.username, false)
            is Packet.AddIgnore -> CommunicationInfo.block(pkt.player, pkt.username)
            is Packet.RemoveIgnore -> CommunicationInfo.remove(pkt.player, pkt.username, true)
            is Packet.ComponentItemAction,
            is Packet.ComponentPlayerAction,
            is Packet.ComponentNpcAction,
            is Packet.ComponentSceneryAction,
            is Packet.ComponentGroundItemAction -> processComponentUseWith(pkt)
            is Packet.SlotSwitchSingleComponent,
            is Packet.SlotSwitchMultiComponent -> processSlotSwitch(pkt)
            is Packet.TrackingMouseClick,
            is Packet.TrackingAfkTimeout,
            is Packet.TrackingFocus,
            is Packet.TrackingCameraPos,
            is Packet.TrackingDisplayUpdate -> processTrackingPacket(pkt)
            is Packet.PlayerPrefsUpdate -> {/*TODO implement something that cares about this */}
            is Packet.Ping -> pkt.player.session.lastPing = System.currentTimeMillis()
            is Packet.JoinClan -> {
                if (pkt.clanName.isEmpty() && pkt.player.communication.currentClan.isNotEmpty()) {
                    val builder = LeaveClanRequest.newBuilder()
                    builder.clanName = pkt.player.communication.currentClan
                    builder.username = pkt.player.name
                    ManagementEvents.publish(builder.build())
                    return
                }
                sendMessage(pkt.player, "Attempting to join channel....:clan:")
                val builder = JoinClanRequest.newBuilder()
                builder.clanName = if (pkt.clanName.equals("global", true)) platform.live.GlobalChannel.owner else pkt.clanName // academy: by the name it shows
                builder.username = pkt.player.name
                ManagementEvents.publish(builder.build())
            }
            is Packet.SetClanRank -> {
                ClanRank.values().getOrNull(pkt.rank + 1)?.let { CommunicationInfo.updateClanRank(pkt.player, pkt.username, it) } // academy: a rank past the table is dropped
            }
            is Packet.KickFromClan -> {
                val clan = pkt.player.communication.clan ?: return
                val target = Repository.getPlayerByName(pkt.username) ?: return
                clan.kick(pkt.player, target)
            }
            is Packet.InputPromptResponse -> {
                // academy: a field typed into inside an interface (the rated duel's kit search) has its text sent at each key
                val typed = pkt.player.getAttribute<((String) -> Unit)?>("typed", null)
                if (typed != null && pkt.response is String && !pkt.player.attributes.containsKey("runscript")) { typed(pkt.response); return }
                val script: ((Any) -> Boolean) = pkt.player.getAttribute<((Any) -> Boolean)?>("runscript", null) ?: return
                if (pkt.player.locks.isInteractionLocked)
                    return
                try {
                    RunScript.processInput(pkt.player, pkt.response, script)
                } finally {
                    pkt.player.removeAttribute("parseamount")
                    pkt.player.removeAttribute("runscript")
                }
            }
            is Packet.ReportAbuse -> {
                if (pkt.target.isNullOrEmpty()) {
                    sendMessage(pkt.player, "Invalid player name.")
                    return
                }
                // academy: a name online needs no look in the account store; an offline one is looked up once in a few seconds a
                // player at most (each report packet opened a database connection on the tick thread, ten a tick an account)
                if (Repository.getPlayerByName(pkt.target) == null) {
                    val now = System.currentTimeMillis()
                    if (getAttribute(pkt.player, "report:looked-up", 0L) > now - REPORT_LOOKUP_MS) {
                        sendMessage(pkt.player, "Please wait a moment before sending another report.")
                        return
                    }
                    pkt.player.setAttribute("report:looked-up", now)
                    if (!GameWorld.accountStorage.checkUsernameTaken(pkt.target.lowercase())) {
                        sendMessage(pkt.player, "Invalid player name.")
                        return
                    }
                }
                if (pkt.target.equals(pkt.player.username, true)){
                    pkt.player.sendMessage("You can't report yourself!")
                    return // academy: and the report is not filed
                }
                core.game.global.report.AbuseReport(
                        pkt.player.name,
                        pkt.target,
                        core.game.global.report.Rule.forId(pkt.rule)
                ).construct(pkt.player, pkt.modMute)
            }
            is Packet.TrackFinished -> {
                if (pkt.player.musicPlayer.isLooping)
                    pkt.player.musicPlayer.replay()
                else
                    pkt.player.musicPlayer.isPlaying = false
            }
            is Packet.GESetOfferItem -> {
                val offer = pkt.player.getAttribute("ge-temp", GrandExchangeOffer())
                val index = pkt.player.getAttribute("ge-index", -1)
                offer.itemID = pkt.itemId
                offer.sell = false
                if (!PriceIndex.canTrade(pkt.itemId)) {
                    sendMessage(pkt.player, "That item is blacklisted from the Grand Exchange.")
                    return
                }
                offer.player = pkt.player
                offer.amount = 1
                offer.offeredValue = platform.market.BotMarket.marketPrice(pkt.itemId, false) // academy: what the bots sell it for, so it fills
                offer.index = index
                StockMarket.updateVarbits(pkt.player, offer, index, false)
                pkt.player.setAttribute("ge-temp", offer)
                pkt.player.packetDispatch.sendString(platform.market.OsrsExchange.itemText(pkt.player, pkt.itemId, false), 105, 142) // academy: the examine text in the academy client's window
                pkt.player.interfaceManager.closeChatbox()
            }
            is Packet.Command -> {
                // academy: ::copilot is the co-pilot's (the client's slash palette sends /copilot so); ::mcp is its old name
                Regex("^(?:copilot|mcp)(?:\\s+([\\s\\S]*))?$", RegexOption.IGNORE_CASE).find(pkt.commandLine.trim())?.let { return platform.agent.Copilot.command(pkt.player, it.groupValues[1]) }
                PlayerMonitor.log(pkt.player, LogType.COMMAND, pkt.commandLine)
                // academy: "/name args" is a player command (the client's "/" list sends them so), never a "::" one
                if (pkt.commandLine.trimStart().startsWith("/")) return PlayerCommands.run(pkt.player, pkt.commandLine)
                CommandSystem.commandSystem.parse(pkt.player, pkt.commandLine)
            }
            is Packet.ChatMessage -> {
                // academy: a line for a named channel (/c, /p) is said there as it is: no prefix of it is read
                val channel = pkt.channel
                // academy: "/copilot ..." (or "/mcp ...") said in chat is a co-pilot command, not chat
                if (channel == null) Regex("^/(?:copilot|mcp)(?:\\s+([\\s\\S]*))?$", RegexOption.IGNORE_CASE).find(pkt.message.trim())?.let { return platform.agent.Copilot.command(pkt.player, it.groupValues[1]) }
                // academy: and a player command said in chat (a client without the "/" list) runs, muted or not
                if (channel == null && PlayerCommands.known(pkt.message, pkt.player)) return PlayerCommands.run(pkt.player, pkt.message)
                // academy: a muted or flooding player's message goes nowhere; the rest is delivered through the chat filter (platform.live.Moderation)
                @Suppress("NAME_SHADOWING") val pkt = pkt.copy(message = platform.live.Moderation.chat(pkt.player, pkt.message) ?: return)
                if (pkt.player.details.isMuted)
                    pkt.player.sendMessage("You have been muted due to breaking a rule.")
                else {
                    val clanLine = if (channel == 'c') pkt.message else if (channel == null && pkt.message.startsWith("/")) pkt.message.substring(1) else null
                    if (channel == null && ServerConstants.ENABLE_GLOBAL_CHAT && pkt.message.startsWith("//")) {
                        if (getAttribute(pkt.player, GlobalChat.ATTR_GLOBAL_MUTE, false))
                            return

                        val messages = splitChatMessage(pkt.message.substring(2), pkt.player.name.length + 3, false)
                        for (message in messages) {
                            if (message.isNotBlank())
                                PlayerMonitor.logChat(pkt.player, "global", message)
                                GlobalChat.process(pkt.player.username, message, platform.bots.NameIcon.line(pkt.player)) // academy: the crown and the ironman's helm
                        }
                        return
                    }
                    else if (clanLine != null && pkt.player.communication.clan != null) {
                        val messages = splitChatMessage(clanLine,pkt.player.communication.clan.name.length + pkt.player.name.length, pkt.player.details.rights.ordinal != 0)
                        for (message in messages) {
                            if (message.isBlank()) continue
                            val builder = ClanMessage.newBuilder()
                            builder.sender = pkt.player.name
                            builder.clanName = pkt.player.communication.clan.owner.lowercase().replace(" ", "_")
                            builder.message = message
                            builder.rank = platform.bots.NameIcon.line(pkt.player) // academy: as the global line above
                            PlayerMonitor.logChat(pkt.player, "clan", message)
                            ManagementEvents.publish(builder.build())
                            platform.bots.BotTalk.clan(pkt.player, message) // academy: bots in this clan chat may answer
                        }
                        return
                    }
                    // academy: a "/" line that was no command and had no channel to go to is never public chat
                    if (channel == 'c') return pkt.player.sendMessage("You are not in a clan chat channel.")
                    if (channel == null && pkt.message.startsWith("/")) return PlayerCommands.unknown(pkt.player, pkt.message)
                    PlayerMonitor.logChat(pkt.player, "public", pkt.message)
                    val ctx = ChatMessage(pkt.player, pkt.message, pkt.effects, pkt.message.length)
                    pkt.player.updateMasks.register(EntityFlag.Chat, ctx)
                    platform.agent.Agents.heard(pkt.player, pkt.message) // academy: agents nearby hear it (they have no client to show it)
                    platform.live.Lines.publicChat(pkt.player, pkt.message) // academy: the live page's world chat
                    platform.bots.BotTalk.heard(pkt.player, pkt.message) // academy: a bot spoken to answers
                    platform.bots.minigames.CrowdChat.heard(pkt.player) // academy: people talking leave the crowd bots less to say
                }
            }
            is Packet.ChatSetting -> {
                MSPacketRepository.sendChatSetting(pkt.player, pkt.public, pkt.private, pkt.trade)
                pkt.player.settings.updateChatSettings(pkt.public, pkt.private, pkt.trade)
            }
            is Packet.PrivateMessage -> {
                @Suppress("NAME_SHADOWING") val pkt = pkt.copy(message = platform.live.Moderation.chat(pkt.player, pkt.message, pkt.username) ?: return) // academy: as public chat above
                if (pkt.player.details.isMuted)
                    pkt.player.sendMessage("You have been muted due to breaking a rule.")
                else {
                    CommunicationInfo.sendMessage(pkt.player, pkt.username, pkt.message)
                    platform.bots.BotTalk.pm(pkt.player, pkt.username, pkt.message) // academy: a bot sent a private message replies
                }
                PlayerMonitor.logPrivateChat(pkt.player, pkt.username, pkt.message)
            }
            is Packet.PacketCountUpdate -> {
                val final = pkt.count - pkt.player.interfaceManager.getPacketCount(0)
                pkt.player.interfaceManager.getPacketCount(final)
            }
            is Packet.ContinueOption -> {
                val player = pkt.player
                player.debug("[CONTINUE OPT]----------")
                player.debug("Iface: ${pkt.iface}")
                player.debug("Child: ${pkt.child}")
                player.debug("Slot: ${pkt.slot}")
                player.debug("------------------------")
                if (player.interfaceManager.chatbox?.id in core.game.dialogue.DialogueInterpreter.HINT_BOXES) return // academy: a hint has nothing to continue, and the talk under it is over
                if (player.dialogueInterpreter.dialogue == null) {
                    val action = player.dialogueInterpreter.actions.removeFirstOrNull() // taken before the close, which drops what is left
                    player.interfaceManager.closeChatbox()
                    action?.handle(player, pkt.child)
                    if (player.locks.isComponentLocked || player.zoneMonitor.clickButton(pkt.iface, pkt.child, pkt.slot, -1, pkt.opcode)) return // academy: as any other button
                    val component = player.interfaceManager.getComponent(pkt.iface) ?: return
                    if (!InterfaceListeners.run(player, component, pkt.opcode, pkt.child, pkt.slot, -1))
                        component.plugin?.handle(player, component, pkt.opcode, pkt.child, pkt.slot, -1)
                    return
                }
                player.dialogueInterpreter.handle(pkt.iface, pkt.child)
            }
            is Packet.ItemExamine -> {
                val def = ItemDefinition.forId(pkt.id) ?: return
                pkt.player.debug("[ITEM] ID: ${pkt.id} Value: ${def.value} Model: ${def.interfaceModelId}")
                pkt.player.sendMessage(content.skill.slayer.SlayerHelmetRing.examine(pkt.player, pkt.id) ?: content.skill.skillcapes.MaxHood.examine(pkt.player, pkt.id) ?: content.system.Collectors.examine(pkt.player, pkt.id) ?: content.minigame.dungeoneering.Supplies.examine(pkt.id) ?: def.examine) // academy: the helmet's charges, a Max or skillcape hood's helmet charges, the bonecrusher's upgrade
                content.item.GroundStacks.examine(pkt.player, pkt.id)?.let { pkt.player.sendMessage(it) } // academy: a ground stack past the packet's 65,535
            }
            is Packet.SceneryExamine -> {
                if (pkt.id !in 0 until core.cache.Cache.getObjectDefinitionsSize()) return // academy: forId makes and keeps a definition for any id
                val def = SceneryDefinition.forId(pkt.id) ?: return
                pkt.player.debug("[SCENERY]---------------------")
                pkt.player.debug("ID: ${pkt.id}")
                if (def.configFile != null)
                    pkt.player.debug("Varbit: ${def.configFile.id}")
                pkt.player.debug("------------------------------")
                pkt.player.sendMessage(content.minigame.dungeoneering.ColouredBookcases.examine(pkt.id) ?: content.minigame.dungeoneering.Supplies.examineLoc(pkt.player, pkt.id) ?: content.minigame.dungeoneering.SkillDoor.examine(pkt.player, pkt.id) ?: def.examine) // academy: the colour a coloured bookcase asks for
            }
            is Packet.NpcExamine -> {
                if (pkt.id !in 0 until core.cache.Cache.getNPCDefinitionsSize()) return // academy: as above
                val def = NPCDefinition.forId(pkt.id)
                pkt.player.debug("[NPC]-------------------------")
                pkt.player.debug("ID: ${pkt.id}")
                if (def.configFileId != -1)
                    pkt.player.debug("Varbit: ${def.configFileId}")
                pkt.player.debug("------------------------------")
                pkt.player.sendMessage(def.examine)
            }


            else -> log(this::class.java, Log.WARN,  "Unprocessed Packet: ${pkt::class.java.simpleName}")
        }
    }

    private fun processTrackingPacket(pkt: Packet) {
        when(pkt) {
            is Packet.TrackingFocus -> {}
            is Packet.TrackingDisplayUpdate -> {
                pkt.player.session.clientInfo.screenWidth = pkt.screenWidth
                pkt.player.session.clientInfo.screenHeight = pkt.screenHeight
                pkt.player.session.clientInfo.displayMode = pkt.displayMode
                pkt.player.interfaceManager.switchWindowMode(pkt.windowMode)
            }
            is Packet.TrackingAfkTimeout -> {
                // academy: a player whose AI is at the controls is not idle, though their own mouse has been still for five
                // minutes: the client in the background would log them out mid-task
                if (pkt.player.details.rights != Rights.ADMINISTRATOR && !pkt.player.inCombat() && !platform.agent.Driver.isAi(pkt.player) && !platform.agent.Driver.recentlyPlayed(pkt.player))
                {
                    pkt.player.isAfkLogout = true
                    pkt.player.packetDispatch.sendLogout()
                }
            }
            is Packet.TrackingCameraPos -> {
                //TODO Refactor the player monitor to be actually useful and log this
            }
            is Packet.TrackingMouseClick -> {
                //TODO see above todo
                pkt.player.clicked = GameWorld.ticks // academy
            }
            else -> {}
        }
    }

    private fun processSlotSwitch(pkt: Packet) {
        //TODO refactor this to function as callbacks to InterfaceListeners, e.g. onSlotSwitch
        //TODO See above TODO, I hate Arios. This was hardcoded in the packet decoder.
        if (pkt is Packet.SlotSwitchMultiComponent) {
            if (pkt.destIface == 762) {
                if (!pkt.player.interfaceManager.hasMainComponent(762)) return // academy: a bank's drags only with the bank open (they deposited from anywhere, mid-fight)
                if (content.system.groupironman.GroupStorage.shown(pkt.player)) return // academy: the group's storage keeps its order (no drags into it or within it)
                // academy: a tab dragged onto another moves there (a drag from the grid moves an item)
                if (pkt.sourceIface == 762 && pkt.sourceChild != 73 && BankContainer.getArrayIndex(pkt.sourceChild) > -1) {
                    pkt.player.bank.moveTab(BankContainer.getArrayIndex(pkt.sourceChild), BankContainer.getArrayIndex(pkt.destChild))
                    return
                }
                if (pkt.sourceIface == 762 && content.interfaces.banksort.BankSetupScreen.drag(pkt.player, pkt.sourceChild, pkt.sourceSlot, pkt.destChild, pkt.destSlot)) return // academy: a group or an item on the Sort setup screen
                // academy: a backpack item dropped on a tab is deposited into that tab, as OSRS (its own slot number, not the bank's)
                if (pkt.sourceIface == 763) {
                    val tabIndex = BankContainer.getArrayIndex(pkt.destChild)
                    if (tabIndex > -1) pkt.player.bank.depositIntoTab(pkt.sourceSlot, tabIndex)
                    return
                }
                // academy: only the bank's own items move within it (a backpack slot dropped on the bank was read as the bank's
                // slot of that number), from a slot that holds one, in a bank whose tabs and items agree (tidy: else the
                // client's slots are of the bank before it)
                val bank = pkt.player.bank
                if (pkt.sourceIface != 762 || pkt.sourceChild != 73 || pkt.sourceSlot !in 0 until bank.capacity() || bank.get(pkt.sourceSlot) == null || bank.tidy()) return
                if (content.interfaces.banksort.BankSetups.drag(pkt.player, pkt.sourceSlot, pkt.destChild, pkt.destSlot)) return // academy: in a bank sorted by a setup, a move that Sort leaves
                if (pkt.destChild == 73) {
                    val container = pkt.player.bank
                    if (pkt.destSlot !in 0 until bank.capacity() || bank.get(pkt.destSlot) == null) return // academy: dropped past the items: a swap there left a hole
                    switchItem(pkt.sourceSlot, pkt.destSlot, container, pkt.player.bank.isInsertItems, pkt.player)
                } else {
                    val tabIndex = BankContainer.getArrayIndex(pkt.destChild)
                    if (tabIndex > -1) {
                        bank.moveToTab(pkt.sourceSlot, tabIndex)
                        return
                    }
                }
                return
            } else {
                switchItem(pkt.sourceSlot, pkt.destSlot, pkt.player.inventory, false, pkt.player)
            }
        }
        else if (pkt is Packet.SlotSwitchSingleComponent) {
            if (pkt.iface == 762 && !pkt.player.interfaceManager.hasMainComponent(762)) return // academy: as above
            if (pkt.iface == 762 && content.system.groupironman.GroupStorage.shown(pkt.player)) return // academy: as above
            if (pkt.iface == 762 && pkt.player.bank.get(pkt.sourceSlot) != null && content.interfaces.banksort.BankSetups.drag(pkt.player, pkt.sourceSlot, pkt.child, pkt.destSlot)) return // academy: as above
            val container = if (pkt.iface == 762) pkt.player.bank else pkt.player.inventory
            switchItem(pkt.sourceSlot, pkt.destSlot, container, pkt.isInsert, pkt.player)
        }
    }

    private fun processComponentUseWith(pkt: Packet) {
        val iface: Int
        val child: Int
        val target: Node
        val targetId: Int
        val player: Player
        val type: Int
        if (pkt is Packet.ComponentGroundItemAction) {
            player = pkt.player
            child = pkt.child
            iface = pkt.iface
            if (!near(player, pkt.x, pkt.y)) return sendClearMinimap(player)
            target = GroundItemManager.get(pkt.itemId, Location.create(pkt.x, pkt.y, player.location.z), player) ?: return sendClearMinimap(player).also { sendMessage(player, "Too late!") }
            targetId = pkt.itemId
            type = SpellListener.GROUND_ITEM
        }
        else if (pkt is Packet.ComponentPlayerAction) {
            if (pkt.otherIndex !in 1..ServerConstants.MAX_PLAYERS) return sendClearMinimap(pkt.player) // academy: as processPlayerAction
            player = pkt.player
            child = pkt.child
            iface = pkt.iface
            target = Repository.players[pkt.otherIndex] ?: return away(player, pkt.otherIndex)
            targetId = target.id
            type = SpellListener.PLAYER
        }
        else if (pkt is Packet.ComponentSceneryAction) {
            player = pkt.player
            child = pkt.child
            iface = pkt.iface
            if (!near(player, pkt.x, pkt.y)) return sendClearMinimap(player)
            target = RegionManager.peekObject(pkt.x, pkt.y, player.location.z) ?: return sendClearMinimap(player)
            targetId = pkt.sceneryId
            type = SpellListener.OBJECT
        }
        else if (pkt is Packet.ComponentNpcAction) {
            if (pkt.npcIndex !in 1 until ServerConstants.MAX_NPCS)
                return sendClearMinimap(pkt.player)
            player = pkt.player
            child = pkt.child
            iface = pkt.iface
            target = Repository.npcs[pkt.npcIndex] ?: return sendClearMinimap(player)
            targetId = target.id
            type = SpellListener.NPC
        }
        else {
            if (pkt !is Packet.ComponentItemAction) return
            player = pkt.player
            child = pkt.child
            iface = pkt.iface
            target = player.inventory[pkt.slot] ?: return
            targetId = pkt.itemId
            type = SpellListener.ITEM
        }

        if (targetId != target.id)
            return
        if (player.getAttribute("magic:delay", -1) > GameWorld.ticks)
            return
	// Validate spell packet interface matches player's actual spellbook
	// This is to prevent player being able to cast spells when client has stale interface (e.g. after Spellbook swap reverts)
	if (iface in intArrayOf(192, 193, 430, 1170)) { // academy: and the Daemonheim spellbook
	    if (!SpellUtils.validateSpellbookInterface(player, iface)) return
	}
        val book = SpellUtils.getBookFromInterface(iface)
        if (book != "none")
            SpellListeners.run(child, type, book, player, target)
        if (content.skill.construction.GamesRoom.isBalance(target)) return // academy: spells on the house's elemental balance are the game's, not combat
        if (content.boss.DragonForge.isHead(target)) return // academy: Fire Wave on the Dragon Forge's heads lights them
        if (content.quest.enakhraslament.EnakhrasLament.isSpellTarget(target)) return // academy: Enakhra's Lament's fountain, furnace and Boneguard take spells, not combat
        when (iface) {
            430,192,193,1170 -> MagicSpell.castSpell(player, SpellBookManager.SpellBook.forInterface(iface), child, target)
            662 -> {
                if (player.familiarManager.hasFamiliar())
                    player.familiarManager.familiar.executeSpecialMove(FamiliarSpecial(target, iface, child, target as? Item))
                else
                    player.sendMessage("You don't have a familiar.")
            }
            Components.TOPSTAT_LORE_747 -> content.skill.summoning.SummoningOrb.castOn(player, child, target) // academy: the summoning orb's Cast and Attack on a chosen target
        }
    }

    /** The window that is open closes, as [player] goes elsewhere. False: it stays, and they stay with it. */
    private fun leavesWindow(player: Player): Boolean =
        !player.interfaceManager.isOpened || player.interfaceManager.opened.definition.isWalkable || player.interfaceManager.close()

    /** academy: whether a click on the world is held back by a window that will not close. A client sends a walk with the click, which closes it; the click alone does the same. */
    private fun heldByWindow(player: Player): Boolean = !player.locks.isMovementLocked && !leavesWindow(player)

    private fun processWalkPacket(pkt: Packet) {
        val player: Player
        val x: Int
        val y: Int
        val isRunning: Boolean
        if (pkt is Packet.WorldspaceWalk) {
            player = pkt.player
            x = pkt.destX
            y = pkt.destY
            isRunning = pkt.isRun
        }
        else if (pkt is Packet.InteractWalk) {
            player = pkt.player
            x = pkt.destX
            y = pkt.destY
            isRunning = pkt.isRun
        }
        else {
            if (pkt !is Packet.MinimapWalk) return
            player = pkt.player
            x = pkt.destX
            y = pkt.destY
            isRunning = pkt.isRun
            //there's more data in this packet, we're just not using it
        }

        var loc = Location.create(x,y,player.location.z)
        var canWalk = !player.locks.isMovementLocked

        val vec = Vector.betweenLocs(player.location, loc)
        val reach = core.game.world.map.path.Pathfinder.reach(player) // academy: a person's click is walked across the scene
        if (vec.magnitude() > reach) {
            val newVec = vec.normalized() * (reach - 1)
            loc = player.location.transform(newVec)
        }

        if (canWalk) canWalk = leavesWindow(player)
        if (canWalk && player.interfaceManager.hasChatbox() && !player.interfaceManager.chatbox.definition.isWalkable)
            player.interfaceManager.closeChatbox()

        if (!canWalk || !player.dialogueInterpreter.close()) {
            player.debug("[WALK ACTION]-- Action canceled. Either player is locked, interfaces can't close, or distance is beyond server pathfinding limit.")
            return sendClearMinimap(player)
        }

        if (pkt is Packet.InteractWalk) {
            //Arios did this, so we're replicating it for now. Probably wrong.
            player.walkingQueue.isRunning = isRunning
            return
        }

        player.face(null)
        player.faceLocation(null)
        player.scripts.reset()
        platform.rl.People.walked(player, loc) // academy: a walk click of a person whose duel is recorded

        player.pulseManager.run(Walk(player, loc, isRunning))
    }

    /** A click on the ground: the walk there. academy: a class of its own, so a player on their way can be told from one busy (platform.relay.Passage). */
    class Walk(private val player: Player, @JvmField val to: Location, @JvmField val run: Boolean) : MovementPulse(player, to, run) {
        override fun pulse(): Boolean {
            if (run)
                player.walkingQueue.isRunning = false
            return true
        }

        /** The click ended what was under way (PulseManager.run); what is started on the way (logs carved, glass blown) goes on beside the walk. */
        override fun clearInferiorScripts() {}
    }

    private fun processCloseIface(pkt: Packet.CloseIface) {
        val player = pkt.player
        player.interfaceManager.close()
        if (player.getAttribute<Boolean>("logging_in") != null) {
            GameWorld.Pulser.submit(object : Pulse() {
                override fun pulse(): Boolean {
                    player.removeAttribute("logging_in")
                    LoginConfiguration.configureGameWorld(player)
                    return true
                }
            })
        }
        if (player.getAttribute<Any?>("worldMap:viewing") != null) {
            player.removeAttribute("worldMap:viewing")
            player.packetDispatch.sendWindowsPane(if (player.interfaceManager.isResizable) 746 else 548, 2)
            player.unlock()
        }
    }

    private fun processIfAction(pkt: Packet.IfAction) {
        val player = pkt.player
        player.debug("[IF ACTION]--------------------------")
        player.debug("Iface: ${pkt.iface}, Button: ${pkt.child}")
        player.debug("Slot: ${pkt.slot}, ItemID: ${pkt.itemId}")
        player.debug("RCM Index: ${pkt.optIndex}, Op: ${pkt.opcode}")
        player.debug("-------------------------------------")
        if (player.dialogueInterpreter.dialogue != null && pkt.opcode != 132 && pkt.iface != 64 && pkt.iface != 746)
            player.dialogueInterpreter.close()
        if (player.locks.isComponentLocked)
            return
        if (player.zoneMonitor.clickButton(pkt.iface, pkt.child, pkt.slot, pkt.itemId, pkt.opcode))
            return
        val c = player.interfaceManager.getComponent(pkt.iface) ?: return
        if (c.isHidden)
            return
        val plugin = c.plugin
        player.dispatch(ButtonClickEvent(c.id, pkt.child))
        if (!InterfaceListeners.run(player, c, pkt.opcode, pkt.child, pkt.slot, pkt.itemId))
            plugin?.handle(player, c, pkt.opcode, pkt.child, pkt.slot, pkt.itemId)
    }

    private fun processUseWith(pkt: Packet) {
        var node: Node
        var childNode: Node? = null
        var item: Item
        val itemId: Int
        val nodeId: Int
        val type: IntType
        val player: Player
        if (pkt is Packet.UseWithNpc) {
            if (pkt.npcIndex !in 1 until ServerConstants.MAX_NPCS) return sendClearMinimap(pkt.player) // academy: as processNpcAction
            itemId = pkt.itemId
            val itemSlot = pkt.slot
            item = used(pkt.player, getLikelyContainerForIface(pkt.player, pkt.iface)?.get(itemSlot), itemId) ?: return sendClearMinimap(pkt.player) // academy: or a tool used from the toolbelt
            node = Repository.npcs[pkt.npcIndex] ?: return sendClearMinimap(pkt.player)
            childNode = node.getShownNPC(pkt.player)
            nodeId = node.id
            type = IntType.NPC
            player = pkt.player
        }
        else if (pkt is Packet.UseWithScenery) {
            if (!near(pkt.player, pkt.x, pkt.y)) return sendClearMinimap(pkt.player)
            item = used(pkt.player, pkt.player.inventory[pkt.slot], pkt.itemId) ?: return sendClearMinimap(pkt.player) // academy: or a tool used from the toolbelt
            node = RegionManager.peekObject(pkt.x, pkt.y, pkt.player.location.z, pkt.sceneryId, -1) ?: return sendClearMinimap(pkt.player)
            childNode = node.asScenery().getChild(pkt.player)
            itemId = pkt.itemId
            nodeId = node.id
            type = IntType.SCENERY
            player = pkt.player
        }
        else if (pkt is Packet.UseWithItem) {
            val containerWith = getLikelyContainerForIface(pkt.player, pkt.usedWithIface) ?: return
            item = used(pkt.player, getLikelyContainerForIface(pkt.player, pkt.usedIface)?.get(pkt.usedSlot), pkt.usedId) ?: return // academy: or a tool used from the toolbelt
            node = containerWith[pkt.usedWithSlot] ?: return
            if (item === node) return // academy: a client offers no use of an item on itself
            itemId = pkt.usedId
            nodeId = pkt.usedWithId
            type = IntType.ITEM
            player = pkt.player
        } else if (pkt is Packet.UseWithGroundItem) {
            if (!near(pkt.player, pkt.x, pkt.y)) return sendClearMinimap(pkt.player)
            item = used(pkt.player, getLikelyContainerForIface(pkt.player, pkt.iface)?.get(pkt.slot), pkt.usedId) ?: return // academy: or a tool used from the toolbelt
            itemId = pkt.usedId
            node = GroundItemManager.get(pkt.withId, Location.create(pkt.x, pkt.y, pkt.player.location.z), pkt.player) ?: return
            nodeId = pkt.withId
            type = IntType.GROUNDITEM
            player = pkt.player
        } else {
            if (pkt !is Packet.UseWithPlayer) return
            if (pkt.otherIndex !in 1..ServerConstants.MAX_PLAYERS) return sendClearMinimap(pkt.player) // academy: as processPlayerAction
            item = used(pkt.player, getLikelyContainerForIface(pkt.player, pkt.iface)?.get(pkt.slot), pkt.itemId) ?: return sendClearMinimap(pkt.player) // academy: or a tool used from the toolbelt
            itemId = pkt.itemId
            node = Repository.players[pkt.otherIndex] ?: return away(pkt.player, pkt.otherIndex)
            type = IntType.PLAYER
            nodeId = node.id
            player = pkt.player
        }

        if (item.id != itemId)
            return sendClearMinimap(player)
        if (node.id != nodeId)
            return sendClearMinimap(player)

        if (player.locks.isInteractionLocked() || player.locks.isMovementLocked())
            return sendClearMinimap(player)

        if (type != IntType.ITEM && heldByWindow(player)) return sendClearMinimap(player)
        player.scripts.reset()
        // academy: a noted input of a batched making action, used where only the item itself does anything (a range, an
        // anvil, a knife), is used as that item (platform.scaling.Batching.forUse)
        var unspent: Item? = null
        if (type == IntType.SCENERY || type == IntType.ITEM) {
            val target = childNode ?: node
            if (unnotedUse(item.id, target, type)) item = platform.scaling.Batching.forUse(player, item) ?: item.also { unspent = it }
            val with = node
            if (with is Item && unnotedUse(with.id, item, type)) node = platform.scaling.Batching.forUse(player, with) ?: with.also { unspent = it }
        }
        if (player.zoneMonitor.useWith(item, node))
            return
        if (InteractionListeners.run(item, node, type, player))
            return
        if (childNode != null && childNode.id != node.id) {
            if (InteractionListeners.run(item, childNode, type, player))
                return
        }
        val flipped = type == IntType.ITEM && item.id < node.id
        val event = if (flipped)
            NodeUsageEvent(player, 0, node, item)
        else
            NodeUsageEvent(player, 0, item, childNode ?: node)
        if (PluginInteractionManager.handle(player, event))
            return
        unspent?.let { return platform.scaling.Batching.refuseUse(player, it) }
        UseWithHandler.run(event)
    }

    /** Whether noted [id] on [with] does nothing, and its unnoted item would: the case Batching.forUse fills. */
    private fun unnotedUse(id: Int, with: Node, type: IntType): Boolean {
        val def = core.cache.def.impl.ItemDefinition.forId(id) ?: return false
        if (def.isUnnoted || def.noteId < 0) return false
        fun handled(i: Int) = InteractionListeners.get(i, with.id, type.ordinal) != null ||
            (type == IntType.ITEM && InteractionListeners.get(with.id, i, type.ordinal) != null) || UseWithHandler.handles(i, with)
        return !handled(id) && handled(def.noteId)
    }

    private fun processGroundItemAction(pkt: Packet.GroundItemAction) {
        if (!near(pkt.player, pkt.x, pkt.y)) return sendClearMinimap(pkt.player)
        val item = GroundItemManager.get(pkt.id, Location.create(pkt.x, pkt.y, pkt.player.location.z), pkt.player)
        val player = pkt.player
        if (heldByWindow(player)) return sendClearMinimap(player)
        player.scripts.reset()

        if (item == null) {
            return sendClearMinimap(player)
        }
        val option = item.interaction[pkt.optIndex]
        if (option == null) {
            InteractPlugin.handleInvalidInteraction(player, item, Option.NULL)
            return sendClearMinimap(player)
        }
        if (PluginInteractionManager.handle(player, item, option))
            return
        if (InteractionListeners.run(item.id, IntType.GROUNDITEM, option.name, player, item))
            return
        if (InteractionListeners.run(item.id, IntType.ITEM, option.name, player, item))
            return
        item.interaction.handle(player, option)
    }

    /** academy: [player] clicked the one with number [index], who is not here: told so of one they have in view (platform.relay.Passage). */
    private fun away(player: Player, index: Int) {
        if (player.renderInfo.localPlayers.any { it.index == index && !it.isActive }) sendMessage(player, "They're busy at the moment. Try again in a few seconds.")
        sendClearMinimap(player)
    }

    private fun processPlayerAction(pkt: Packet.PlayerAction) {
        val player = pkt.player
        if (pkt.otherIndex !in 1..ServerConstants.MAX_PLAYERS) {
            return sendClearMinimap(player)
        }
        if (heldByWindow(player)) return sendClearMinimap(player)
        player.scripts.reset()
        val other = Repository.players[pkt.otherIndex]
        if (other == null || !other.isActive)
            return away(player, pkt.otherIndex)
        val option = other.interaction[pkt.optIndex] ?: return sendClearMinimap(player)
        if (!InteractionListeners.run(-1, IntType.PLAYER, option.name.lowercase(), player, other)) {
            other.interaction.handle(player, option)
        }
    }

    private fun processSceneryAction(pkt: Packet.SceneryAction) {
        val player = pkt.player
        if (!near(player, pkt.x, pkt.y)) return sendClearMinimap(player)
        var scenery = RegionManager.peekObject(pkt.x, pkt.y, player.location.z, pkt.id, -1)
        var objId = pkt.id

        //what follows is a series of hardcoded crimes against humanity
        if (pkt.id == 6898)
            scenery = Scenery(6898, Location(3219, 9618))
        if (pkt.id == 6899)
            scenery = Scenery(6899, Location(3221, 9618))

        // Family crest levers don't have varps associated with them, so their state is validated with attributes
        // instead, and they always appear as their down/odd variant in the server's map
        if (objId in 2421..2426 && objId % 2 == 0) {
            scenery = Scenery(objId - 1, Location(pkt.x, pkt.y, player.location.z))
            objId -= 1
        }

        if (scenery == null || scenery.id != objId) // academy: or the Attack face of a barrier this player is shown
            scenery = content.minigame.stealingcreation.StealingCreationBarriers.clicked(player, pkt.x, pkt.y, player.location.z, pkt.id) ?: scenery
        if (scenery == null || scenery.id != objId || !scenery.isActive) {
            player.debug("[SCENERY INTERACT] NULL OR MISMATCH OR INACTIVE")
            InteractPlugin.handleInvalidInteraction(player, scenery, Option.NULL)
            return sendClearMinimap(player)
        }

        val wrapperChild = scenery.getChild(player)
        val option = wrapperChild.interaction[pkt.optIndex]

        if (option == null) {
            player.debug("[SCENERY INTERACT] NULL OPTION")
            InteractPlugin.handleInvalidInteraction(player, scenery, Option.NULL)
            return sendClearMinimap(player)
        }

        val hasWrapper = wrapperChild.id != scenery.id

        player.debug("[SCENERY INTERACT]------------------------------")
        player.debug("ID: ${wrapperChild.id}, Option: ${option.name}[${option.index}]")
        player.debug("Loc: ${scenery.location}, Dir: ${scenery.direction}")
        if (hasWrapper) {
            player.debug("WrapperID: ${scenery.id}, ${scenery.definition.configFile?.let { "Varbit: ${it.id}"} ?: "Varp: ${scenery.definition.configId}"}")
        }
        player.debug("------------------------------------------------")

        if (heldByWindow(player)) return sendClearMinimap(player)
        player.scripts.reset()
        if (InteractionListeners.run(wrapperChild.id, IntType.SCENERY, option.name, player, wrapperChild))
            return
        // academy: a listener written against the map's own id (the wrapper) answers its shown child's option too, as a
        // use-with already does (Eagles' Peak's camp: Books 19787 shows 19886, and farming's Inspect took the click)
        if (hasWrapper && InteractionListeners.run(scenery.id, IntType.SCENERY, option.name, player, scenery))
            return
        if (PluginInteractionManager.handle(player, wrapperChild))
            return
        wrapperChild.interaction.handle(player, option)
    }

    private fun processNpcAction(pkt: Packet.NpcAction) {
        if (pkt.npcIndex !in 1 until ServerConstants.MAX_NPCS)
            return sendClearMinimap(pkt.player)
        val npc = Repository.npcs[pkt.npcIndex] ?: return sendClearMinimap(pkt.player)

        val wrapperChild = npc.getShownNPC(pkt.player)
        val option = wrapperChild.interaction[pkt.optIndex]

        if (!heldByWindow(pkt.player) && content.event.random.OptionalEvents.talk(pkt.player, npc, pkt.optIndex)) return // academy: a random event that asks before it takes its player
        if (option == null) {
            if (content.event.random.OptionalEvents.dismiss(pkt.player, npc, pkt.optIndex)) return sendClearMinimap(pkt.player) // academy: a random event's Dismiss
            InteractPlugin.handleInvalidInteraction(pkt.player, npc, Option.NULL)
            return sendClearMinimap(pkt.player)
        }

        val hasWrapper = wrapperChild.id != npc.id

        pkt.player.debug("[NPC INTERACT]-------------------")
        pkt.player.debug("ID: ${wrapperChild.id}, Index: ${pkt.npcIndex}")
        pkt.player.debug("Option: ${option.name}[${option.index}]")
        pkt.player.debug("SpawnLoc: ${npc.properties.spawnLocation}")
        if (hasWrapper) {
            pkt.player.debug("WrapperID: ${npc.id}, Varbit: ${npc.definition.configFileId}")
        }
        pkt.player.debug("---------------------------------")

        if (heldByWindow(pkt.player)) return sendClearMinimap(pkt.player)
        pkt.player.scripts.reset()
        if (InteractionListeners.run(wrapperChild.id, IntType.NPC,option.name,pkt.player,npc))
            return
        if (PluginInteractionManager.handle(pkt.player, wrapperChild, option))
            return
        npc.interaction.handle(pkt.player, option)
    }

    private fun processItemAction(pkt: Packet.ItemAction) {
        val container = getLikelyContainerForIface(pkt.player, pkt.iface) ?: return
        if (pkt.slot !in 0 until container.capacity())
            return
        val item = container.get(pkt.slot) ?: return
        if (item.id != pkt.itemId)
            return
        val option = item.interaction[pkt.optIndex] ?: return
        if (pkt.player.locks.isInteractionLocked)
            return
        item.interaction.handleItemOption(pkt.player, option, container)
        pkt.player.scripts.reset()
        pkt.player.debug("[ITEM INTERACT] ID: ${item.id}, Slot: ${pkt.slot}, Opt: ${option.name}")
    }

    /** academy: the item a use-with names: the one in its slot, else a tool on the toolbelt (its panel's Use; the client sends the panel as its interface). */
    private fun used(player: Player, inSlot: Item?, id: Int): Item? =
        inSlot?.takeIf { it.id == id } ?: if (content.item.Toolbelt.usable(player, id)) Item(id) else inSlot

    internal fun getLikelyContainerForIface(player: Player, iface: Int) : Container? {
        return when (iface) {
            // academy: the backpack only. The bank (762) and the worn-items screen (667) were answered here too, with the
            // bank closed or open: an item option or a use-with naming one ran the backpack's handlers on a bank slot's item
            // (a potion drunk from the bank left its next dose in the backpack slot of that number and the bank's untouched).
            // Both screens handle their own clicks (content.interfaces.BankInterface, EquipmentTabInterface)
            Components.INVENTORY_149 -> player.inventory
            else -> null
        }
    }

    /** academy: how far from the player a packet's tile may be: half the client's 104-tile build area, past anything it shows. */
    const val PACKET_REACH = 52

    /** academy: whether a packet's tile ([x], [y], absolute, as the client sent them) is within [PACKET_REACH] of [player]:
     *  farther ones are refused before any lookup (a far x/y made and kept a map region a packet). */
    private fun near(player: Player, x: Int, y: Int) = player.location.withinDistance(Location.create(x, y, player.location.z), PACKET_REACH)

    private fun sendClearMinimap(player: Player) {
        PacketRepository.send(ClearMinimapFlag::class.java, PlayerContext(player))
    }

    fun switchItem(slot: Int, secondSlot: Int, container: Container?, insert: Boolean, player: Player) {
        if (container == null || slot < 0 || slot >= container.toArray().size || secondSlot < 0 || secondSlot >= container.toArray().size) {
            return
        }
        // academy: the client has moved the item on its own screen already, so a drag that isn't done is answered with the
        // container as it is. A drag with a chatbox open was read back to front: one to an empty slot found nothing to
        // move and said nothing, so the screen kept the item where the server had none, and the next item given
        // (a log, a fish) drew over it until a bank was opened.
        val from = slot
        val to = secondSlot
        if (player.interfaceManager.hasChatbox() && !getAttribute(player, "close_c_", false)) {
            player.interfaceManager.closeChatbox()
            // academy: a chatbox whose close is refused stays and the drag is dropped: this called itself until the stack ran out
            if (player.interfaceManager.hasChatbox()) {
                container.refresh()
                return
            }
        }
        val item = container[from]
        val second = container[to]
        if (item == null) {
            container.refresh()
            return
        }
        if (!insert) {
            container.replace(second, from, false)
            container.replace(item, to, false)
            item.index = to
            if (second != null) {
                second.index = from
            }
        } else if (container is core.game.container.impl.BankContainer) {
            container.insertItem(from, to) // academy: across tabs, the tabs' boundaries move too
        } else {
            container.insert(from, to, false)
        }
        container.refresh()
    }

    fun splitChatMessage(message: String, clanLength: Int, rankPresent: Boolean) : ArrayList<String> {
        val messages = ArrayList<String>()

        val effectiveCutoff = BASE_CHAT_CUTOFF - (clanLength + if (rankPresent) 9 else 0)
        var counter = 0
        for (token in message.split(" ")) {
            if (counter + token.length > effectiveCutoff)
                break
            counter += token.length + 1
        }
        messages.add(message.substring(0, min(counter, message.length)))
        if (counter < message.length)
            messages.add(message.substring(counter, message.length))

        return messages
    }

    const val BASE_CHAT_CUTOFF = 81
}
