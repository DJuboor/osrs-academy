package content.quest.huntforsurok

import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics

/**
 * The Hunt for Surok (miniquest, 2009; after What Lies Below). Surok waits by the statue of Saradomin east of Varrock
 * (wrapper 7009, varbit 4312: What Lies Below's ending shows him), distracts the player with a spell and runs into the
 * Tunnel of Chaos; Dakh'thoulan Aegis sees him take the portal (28888, varbit 4311) into the Chaos Tunnels; his
 * footprints (29542-29544, varbits 4460-4462) mark the route, and he is met three times on it: killing fire giants in
 * the deadly red spider chamber, setting two big wolves on the player in the skeletons' chamber, and walking into the
 * last portal in the dagannoth chamber. Behind it he summons Bork (BorkNPC's fight, with Surok, 7136, in the Dagon'hai
 * Elite's place). Bork's death finishes the hunt: 5,000 Slayer experience, the Dagon'hai robes become wearable, and the
 * tunnels' five portal pairs the hunt unlocks open. After it Bork is fought once a day (the world's `time_gates` day:
 * ChaosTunnelZone's "daily-bork-killed" store, cleared by the daily reset), with the Dagon'hai Elite.
 */
object HuntForSurok {
    const val ATTR_STAGE = "/save:miniquest:hunt-for-surok"

    const val NOT_STARTED = 0
    const val SUROK_FLED = 10
    const val SAW_PORTAL = 20
    const val SAW_GIANTS = 30
    const val SAW_WOLVES = 40
    const val FOOTSTEPS = 50
    const val COMPLETE = 100

    const val SUROK = 7002
    const val SUROK_WRAPPER = 7009
    const val SUROK_FIGHTING = 7136
    const val DAKH = 5840
    const val BIG_WOLF = 141
    const val FIRE_GIANT_A = 7003
    const val FIRE_GIANT_B = 7004

    const val VARBIT_PORTAL = 4311
    const val TUNNEL_PORTAL = 28888         // the wrapper at 3159,5208
    const val TUNNEL_PORTAL_SHOWN = 28780
    val TUNNELS_ARRIVAL: Location = Location.create(3325, 5469, 0) // west of the portal that cannot be gone back through (3327 is no floor)
    const val VARBIT_SUROK_AT_STATUE = 4312
    val VARBIT_FOOTPRINTS = intArrayOf(4460, 4461, 4462)

    val DAGONHAI = intArrayOf(14497, 14499, 14501)

    /** In front of Bork's portal in the dagannoth chamber; where the cavern throws the player out. */
    val BORK_PORTAL_OUTSIDE: Location = Location.create(3143, 5545, 0)
    /** Where each encounter happens: the portal tile the player arrives on. */
    val SPIDER_ARRIVAL: Location = Location.create(3262, 5552, 0)
    val SKELETON_ARRIVAL: Location = Location.create(3191, 5495, 0)
    val DAGANNOTH_ARRIVAL: Location = Location.create(3147, 5541, 0)
    /** The portal pairs "unlocked with Hunt for Surok" (the RS wiki's route map), both ends. */
    val SHORTCUTS = setOf(
        Location.create(3259, 5446, 0), Location.create(3265, 5491, 0),
        Location.create(3260, 5491, 0), Location.create(3266, 5446, 0),
        Location.create(3197, 5448, 0), Location.create(3204, 5445, 0),
        Location.create(3196, 5512, 0), Location.create(3202, 5515, 0),
        Location.create(3197, 5529, 0), Location.create(3201, 5531, 0),
    )
    const val PORTAL_REFUSED = "This portal does not appear to be working."

    fun stage(player: Player): Int = getAttribute(player, ATTR_STAGE, NOT_STARTED)
    fun setStage(player: Player, stage: Int) {
        setAttribute(player, ATTR_STAGE, stage)
        sync(player)
    }

    /** Varp 1181 after What Lies Below: Surok by the statue until he runs, his footprints while he is hunted. */
    @JvmStatic fun sync(player: Player) {
        if (!isQuestComplete(player, Quests.WHAT_LIES_BELOW)) return
        val stage = stage(player)
        setVarbit(player, VARBIT_PORTAL, 1, true)
        setVarbit(player, VARBIT_SUROK_AT_STATUE, if (stage == NOT_STARTED) 1 else 0, true)
        val hunting = if (stage in SUROK_FLED until COMPLETE) 1 else 0
        for (v in VARBIT_FOOTPRINTS) setVarbit(player, v, hunting, true)
    }

    /** Bork's fight counts as the miniquest's until it is won. */
    @JvmStatic fun questFight(player: Player): Boolean = stage(player) != COMPLETE

    /** Bork's portal (3142,5545): What Lies Below, then Surok's footsteps. */
    @JvmStatic fun borkPortal(player: Player): Boolean {
        if (!hasRequirement(player, Quests.WHAT_LIES_BELOW)) return false
        if (stage(player) >= FOOTSTEPS) return true
        sendMessage(player, PORTAL_REFUSED)
        return false
    }

    /** The five portal pairs the hunt unlocks. */
    @JvmStatic fun shortcutOpen(player: Player, portal: Location): Boolean {
        if (portal !in SHORTCUTS || stage(player) == COMPLETE) return true
        sendMessage(player, PORTAL_REFUSED)
        return false
    }

    /** Down the statue's opening (23058) while Surok is fleeing: Dakh'thoulan sees him take the portal. */
    @JvmStatic fun enterTunnel(player: Player): Boolean {
        if (stage(player) != SUROK_FLED) return false
        animate(player, 6103)
        lock(player, 2)
        runTask(player, 1) { LairCutscene(player).start() }
        return true
    }

    /** A Chaos Tunnels portal has put the player on [arrival]; the hunt's three meetings with Surok happen there. */
    @JvmStatic fun arrived(player: Player, arrival: Location) {
        val scene = when {
            arrival == SPIDER_ARRIVAL && stage(player) == SAW_PORTAL -> FireGiantsCutscene(player)
            arrival == SKELETON_ARRIVAL && stage(player) == SAW_GIANTS -> WolvesCutscene(player)
            arrival == DAGANNOTH_ARRIVAL && stage(player) == SAW_WOLVES -> FootstepsCutscene(player)
            else -> return
        }
        runTask(player, 2) { scene.start() }
    }

    /** Bork's intro, the miniquest's way: Surok's words, then Bork. False: the Dagon'hai Elite's daily intro runs. */
    @JvmStatic fun borkIntro(player: Player, surok: NPC, fight: Runnable): Boolean {
        if (!questFight(player)) return false
        openDialogue(player, SurokBorkDialogue(fight), surok)
        return true
    }

    /** Bork is down: the wizard calls on Zamorak and goes (Surok during the hunt, the Elite after). */
    @JvmStatic fun wizardLeaves(wizard: NPC, quest: Boolean) {
        if (!quest) { wizard.clear(); return }
        wizard.properties.combatPulse.stop()
        wizard.lock()
        wizard.sendChat("Fear the power of Zamorak!")
        runWorldTask(3) { wizard.graphics(Graphics(110)) }
        runWorldTask(4) { wizard.clear() }
    }

    /** After Bork's death: the player's realisation, then the cavern coming down until they leave. */
    @JvmStatic fun afterBork(player: Player, quest: Boolean) {
        openDialogue(player, AfterBorkDialogue(quest))
        runWorldTask(25) {
            if (!inBorkCavern(player)) return@runWorldTask
            sendDialogue(player, "You are hit by falling rocks! Look out!")
            impact(player, maxOf(1, player.skills.maximumLifepoints / 10))
        }
        runWorldTask(45) {
            if (inBorkCavern(player)) sendPlayerDialogue(player, "I better loot what I can and get out of here!", FacialExpression.SCARED)
        }
        runWorldTask(60) {
            if (!inBorkCavern(player)) return@runWorldTask
            sendChat(player, "I'm getting out of here!")
            teleport(player, BORK_PORTAL_OUTSIDE)
        }
    }

    private fun inBorkCavern(player: Player) = player.isActive && player.zoneMonitor.isInZone("Bork cutscene")

    /** A death in the hunt's own Bork fight is safe: out to the dagannoth chamber. */
    @JvmStatic fun safeDeath(player: Player): Boolean {
        if (!questFight(player)) return false
        player.properties.teleportLocation = BORK_PORTAL_OUTSIDE
        sendMessage(player, "Bork's blow knocks you back through the portal.")
        return true
    }

    @JvmStatic fun complete(player: Player) {
        if (stage(player) == COMPLETE) return
        setStage(player, COMPLETE)
        sendMessage(player, "Congratulations! You have completed The Hunt for Surok miniquest.")
    }
}

class HuntForSurokListeners : InteractionListener, core.api.LoginListener {
    override fun login(player: Player) {
        // What Lies Below rewrites varp 1181 when the save loads; this runs after it
        runTask(player, 3) { HuntForSurok.sync(player) }
    }

    override fun defineListeners() {
        on(intArrayOf(HuntForSurok.SUROK, HuntForSurok.SUROK_WRAPPER), IntType.NPC, "talk-to") { player, node ->
            if (HuntForSurok.stage(player) != HuntForSurok.NOT_STARTED || !isQuestComplete(player, Quests.WHAT_LIES_BELOW)) {
                sendMessage(player, "Surok is not interested in talking.")
                return@on true
            }
            DialogueLabeller.open(player, SurokStatueDialogue(), node as NPC)
            return@on true
        }
        on(HuntForSurok.DAKH, IntType.NPC, "talk-to") { player, node ->
            val stage = HuntForSurok.stage(player)
            if (stage in HuntForSurok.SAW_PORTAL until HuntForSurok.COMPLETE) DialogueLabeller.open(player, DakhHuntDialogue(), node as NPC)
            else player.dialogueInterpreter.open(HuntForSurok.DAKH, node as NPC)
            return@on true
        }
        // the Tunnel of Chaos's portal into the Chaos Tunnels (shown from varbit 4311): it had no handler, so the
        // chase stopped here; it lands beside the tunnels' one-way portal in the east
        on(intArrayOf(HuntForSurok.TUNNEL_PORTAL, HuntForSurok.TUNNEL_PORTAL_SHOWN), IntType.SCENERY, "use") { player, _ ->
            teleport(player, HuntForSurok.TUNNELS_ARRIVAL)
            return@on true
        }
        for (robe in HuntForSurok.DAGONHAI) {
            onEquip(robe) { player, _ ->
                if (isQuestComplete(player, Quests.WHAT_LIES_BELOW) && HuntForSurok.stage(player) == HuntForSurok.COMPLETE) return@onEquip true
                // While Guthix Sleeps has its player go about as the Dark Squall in them
                if (getQuestStage(player, Quests.WHILE_GUTHIX_SLEEPS) >= content.quest.whileguthixsleeps.WhileGuthixSleeps.CATACOMBS) return@onEquip true
                sendMessage(player, "You need to have completed What Lies Below and The Hunt for Surok to wear this.")
                return@onEquip false
            }
        }
    }
}

/** Surok by the statue of Saradomin (RS transcript, "Talking to Surok Magis"). */
class SurokStatueDialogue : DialogueLabeller() {
    private fun s(anim: ChatAnim, vararg m: String) = npc(anim, HuntForSurok.SUROK, *m)

    override fun addConversation() {
        val name = player?.username ?: ""
        s(ChatAnim.ANGRY, "$name! The meddling adventurer.")
        player(ChatAnim.EXTREMELY_SHOCKED, "Surok! What are you doing here? How did you-")
        s(ChatAnim.ANGRY, "Escape from Varrock Palace Library? That cruel imprisonment you left me in?")
        player(ChatAnim.HALF_GUILTY, "Well...er...yes.")
        s(ChatAnim.EVIL_LAUGH, "Bah! A mere trifle for a powerful mage such as myself. There were plenty of other foolish people to help with my plans and you would do well to stay out of my way.")
        player(ChatAnim.ANGRY, "Stop, Surok! As a member of the Varrock Palace Secret Guard, I arrest you! Again!")
        s(ChatAnim.ANGRY, "Ha! I tire of this meaningless drivel. Catch me if you can.")
        exec { player, _ -> runTask(player, 1) { EscapeCutscene(player).start() } }
    }
}

/** Dakh'thoulan Aegis while Surok is hunted (RS transcript of Dakh'thoulan Aegis, both sections). */
class DakhHuntDialogue : DialogueLabeller() {
    private fun d(vararg m: String) = npc(ChatAnim.NEUTRAL, HuntForSurok.DAKH, *m)

    override fun addConversation() {
        d("Hello, how can I help you?")
        player(ChatAnim.ANGRY, "Where did he go?")
        d("Where did who go?")
        player(ChatAnim.ANGRY, "Surok! I saw him come in this way!")
        d("Oh, Lord Magis? Why yes; he went through the portal here.")
        player("Right! Thanks!")
        d("Was there anything else?")
        player("Yes. What is this place?")
        d("These are the Tunnels of Chaos. They radiate with the energy of chaos magic. At the far end of the tunnel, you will find a portal to the Chaos Altar itself where chaos runes are crafted!")
        goto("first")

        label("first")
        options(
            DialogueOption("short", "Why is the tunnel so short?"),
            DialogueOption("three", "Why are there only three of you?"),
            DialogueOption("wild", "Is the Wilderness above us?"),
            DialogueOption("thanks", "Thanks for your time."),
        )

        label("more")
        options(
            DialogueOption("short", "Why is the tunnel so short?"),
            DialogueOption("three", "Why are there only three of you?"),
            DialogueOption("wild", "Is the Wilderness above us?"),
            DialogueOption("nice", "You seem quite nice for a Zamorakian."),
            DialogueOption("thanks", "Thanks for your time."),
        )

        label("short")
        d("The nature of chaos magic itself is mysterious and hard to understand.")
        player(ChatAnim.THINKING, "What do you mean?")
        d("The tunnel is here, and yet it is not here. We also are here, where we should be, yet we are somewhere else. And so, the tunnel goes from one place to another, yet touches neither.")
        player(ChatAnim.THINKING, "I really don't understand.")
        d("I told you you wouldn't. The best way to think of it is that the tunnel is like a gateway that allows you to travel from one place in the world to another in a more safe and convenient way.")
        player("Oh, I think I see. So it is like a magical alternate route?")
        d("Exactly! Well done! And at the end, there is a portal which will transport you to the Chaos Altar.")
        player("Oh, ok.")
        goto("more")

        label("three")
        d("Our order is a secret one and those of us that remain and survive through the ages choose to hide ourselves away.")
        player(ChatAnim.THINKING, "Where are the rest of you now?")
        d("We have built or found many tunnels such as these. This is not the only one. Rest assured, there are many more of us around.")
        goto("more")

        label("wild")
        d("Yes, I can understand you would expect it to be since the tunnel leads to the Chaos Altar. And yet, the tunnel does not enter the Wilderness, no. Rest assured, you are safe here and should not come to harm.")
        goto("more")

        label("nice")
        d("History is written by the strong and the influential.")
        player(ChatAnim.THINKING, "What does that mean?")
        d("It means we cannot always believe what we are told to believe. You would do well to remember that.")
        player("I will! Thank you!")

        label("thanks")
    }
}

/** Behind Bork's portal during the hunt: the final encounter (RS transcript), then the fight. */
class SurokBorkDialogue(private val fight: Runnable) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        val name = player!!.username
        when (stage) {
            0 -> playerl(FacialExpression.ANGRY, "It's a dead end, Surok. There's nowhere left to run.").also { stage++ }
            1 -> npcl(HuntForSurok.SUROK, FacialExpression.EVIL_LAUGH, "You're wrong, $name. I am right where I need to be.").also { stage++ }
            2 -> playerl(FacialExpression.THINKING, "What do you mean? You won't escape.").also { stage++ }
            3 -> npcl(HuntForSurok.SUROK, FacialExpression.EVIL_LAUGH, "You cannot stop me, $name. But just in case you try, allow me to introduce you to someone...").also { stage++ }
            4 -> {
                npc?.sendChat("Bork! Kill the meddler!")
                playerl(FacialExpression.SCARED, "Oh boy...")
                stage++
            }
            else -> {
                end()
                fight.run()
            }
        }
    }
}

/** The player's lines once Bork falls (RS transcript, "Bork Defeated" and "Defeating Bork Subsequent Times"). */
class AfterBorkDialogue(private val quest: Boolean) : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> {
                if (quest) playerl(FacialExpression.THINKING, "It looks like Surok slipped away when I was fighting. I wonder what he is up to now...?")
                else playerl(FacialExpression.FURIOUS, "That monk - he called to Zamorak for revenge!")
                stage++
            }
            1 -> {
                if (quest) playerl(FacialExpression.SCARED, "What th-? This power! It must be Zamorak! I can't fight something this strong! I better loot what I can and get out of here!")
                else playerl(FacialExpression.SCARED, "What, th-? This power again! It must be Zamorak! I can't fight something this strong! I better loot what I can and get out of here!")
                stage++
            }
            else -> end()
        }
    }
}
