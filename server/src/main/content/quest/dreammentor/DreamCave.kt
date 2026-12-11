package content.quest.dreammentor

import content.data.Quests
import content.data.consumables.Consumables
import content.quest.dreammentor.DreamMentor.Companion.ARMAMENT
import content.quest.dreammentor.DreamMentor.Companion.FEED_1
import content.quest.dreammentor.DreamMentor.Companion.FEED_2
import content.quest.dreammentor.DreamMentor.Companion.FEED_3
import content.quest.dreammentor.DreamMentor.Companion.ONEIROMANCER
import content.quest.dreammentor.DreamMentor.Companion.RECOVERED
import content.quest.dreammentor.DreamMentor.Companion.STARTED
import content.quest.dreammentor.DreamMentor.Companion.TALK_1
import content.quest.dreammentor.DreamMentor.Companion.TALK_2
import content.quest.dreammentor.DreamMentor.Companion.TALK_3
import content.quest.dreammentor.DreamMentor.Companion.armament
import content.quest.dreammentor.DreamMentor.Companion.health
import content.quest.dreammentor.DreamMentor.Companion.healthCap
import content.quest.dreammentor.DreamMentor.Companion.spirit
import content.quest.dreammentor.DreamMentor.Companion.spiritCap
import content.quest.dreammentor.DreamMentor.Companion.stage
import core.api.*
import core.game.consumable.Food
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.net.packet.PacketRepository
import core.net.packet.context.ContainerContext
import core.net.packet.out.ContainerPacket
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * The fallen man's cave and his recovery: the passage off the Lunar Isle mine, his health (food, three kinds in turn),
 * his spirit (talk), and his armament (Cyrisus's bank at 'Bird's-Eye' Jack's, guessed until he likes it).
 *
 * The cache has no varbit-driven NPC for him in the cave (5893 and 5894 are plain NPCs, 5895 to 5897 his three outfits),
 * so each visitor gets a private copy of the cave's map square (region 9377) with their own Cyrisus in it, in the pose
 * their stage calls for. Leaving by the passage ends the copy.
 */
object DreamCave {
    const val REGION = 9377
    const val PASSAGE = 11399
    val MINE_PASSAGE: Location = Location.create(2335, 10346, 2)
    val MINE_SIDE: Location = Location.create(2335, 10345, 2)      // in front of the passage, in the mine
    val ROOM_SIDE: Location = Location.create(2341, 10356, 2)      // just inside, in his room
    val MAN_TILE: Location = Location.create(2346, 10360, 2)       // the quest helper's tile for him
    const val ATTR_BASE = "dream:cave"
    const val ATTR_MAN = "dream:cave-man"
    const val ATTR_OWNER = "dream:owner"
    const val ATTR_FOODS = "dream:last-foods"                      // the kinds he ate last; logging out forgets them
    const val ATTR_SPIRIT_ANSWER = "dream:spirit-answer"

    const val HEALTH_PER_FOOD = 5
    const val SPIRIT_PER_GOOD_ANSWER = 8

    // the cache's Dream Mentor animations (gameval DREAM_*)
    const val ANIM_UNCONSCIOUS = 6280
    const val ANIM_BARELY = 6282
    const val ANIM_SIT_UP = 6283
    const val ANIM_SITTING = 6284
    const val ANIM_PLAYER_HELP_UP = 6285
    const val ANIM_STAND_UP = 6286
    const val ANIM_ADMIRE = 6287
    const val ANIM_EAT_SITTING = 6288
    const val ANIM_FEED_SITTING = 6289
    const val ANIM_FEED_LYING = 6290
    const val ANIM_FEED_STANDING = 6291
    const val ANIM_EAT_STANDING = 6292
    const val ANIM_CRAWL = 844

    fun local(base: Location, global: Location): Location = base.transform(global.x - 2304, global.y - 10304, global.z)
    fun base(player: Player): Location? = getAttribute<Location?>(player, ATTR_BASE, null)
    fun man(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_MAN, null)

    /** Which Cyrisus lies (or stands) in the cave for this player now. */
    fun manId(player: Player): Int = when {
        stage(player) < ARMAMENT -> DreamNpcs.LYING
        armament(player) < 100 -> DreamNpcs.STANDING
        else -> DreamNpcs.DRESSED[DreamMentor.combatType(player)]
    }

    fun pose(player: Player): Int = when (stage(player)) {
        in 0 until TALK_1 -> ANIM_UNCONSCIOUS
        in TALK_1 until FEED_3 -> ANIM_BARELY
        in FEED_3 until ARMAMENT -> ANIM_SITTING
        else -> -1
    }

    fun enter(player: Player) {
        leave(player, false)
        val region = DynamicRegion.create(REGION)
        CaveZone.ensure()
        CaveZone.registerRegion(region.id)
        val base = region.baseLocation
        setAttribute(player, ATTR_BASE, base)
        registerLogoutListener(player, ATTR_BASE) { p -> p.location = MINE_SIDE; cleanUp(p) }
        teleport(player, local(base, ROOM_SIDE))
        val s = stage(player)
        if (s in 0 until ONEIROMANCER && !isQuestComplete(player, Quests.DREAM_MENTOR)) {
            val man = NPC.create(manId(player), local(base, MAN_TILE))
            man.isRespawn = false
            man.isWalks = false
            man.init()
            setAttribute(man, ATTR_OWNER, player.username)
            setAttribute(player, ATTR_MAN, man)
        }
    }

    fun leave(player: Player, walkOut: Boolean = true) {
        if (base(player) == null) return
        cleanUp(player)
        if (walkOut) teleport(player, MINE_SIDE)
    }

    fun cleanUp(player: Player) {
        man(player)?.let { if (it.isActive) poofClear(it) }
        removeAttribute(player, ATTR_MAN)
        removeAttribute(player, ATTR_BASE)
        clearLogoutListener(player, ATTR_BASE)
    }

    /** Puts the cave's Cyrisus in the shape and pose the stage calls for. */
    fun refresh(player: Player, transition: Int = -1) {
        val man = man(player) ?: return
        val id = manId(player)
        if (man.id != id) man.transform(id)
        if (transition != -1) animate(man, transition, true)
    }

    fun crawl(player: Player, passage: Location) {
        lock(player, 2)
        animate(player, ANIM_CRAWL)
        runTask(player, 1) {
            when {
                base(player) != null -> leave(player)
                passage == MINE_PASSAGE -> enter(player)
                else -> teleport(player, MINE_SIDE)   // the room's own side, reached without a copy: out to the mine
            }
        }
    }

    // ---- health ----

    /** The food kind: one Consumables entry for every bite of it. Null when he will not eat it. */
    fun foodKind(id: Int): Consumables? {
        val c = Consumables.getConsumableById(id) ?: return null
        val name = c.name
        if (c.consumable is Food) return c
        if (name.contains("WINE") || name.startsWith("GUTHIX_REST")) return c
        return null
    }

    fun feed(player: Player, item: Item, npc: NPC) {
        val s = stage(player)
        val kind = foodKind(item.id)
        val named = s >= FEED_3
        when {
            kind == null -> return sendMessage(player, "You can only use edible food on him.")
            s < FEED_1 -> return DreamTalk.open(player, script(PLAYER) { box("No good. He still seems to be critically wounded. You had better improve his stats.") }, npc)
            s >= RECOVERED || health(player) >= healthCap(s, armament(player) >= 100) ->
                return sendMessage(player, "You don't need to improve Cyrisus's health any more.")
        }
        val recent = getAttribute(player, ATTR_FOODS, "").split(',').filter { it.isNotEmpty() }
        if (kind!!.name in recent) {
            return DreamTalk.open(player, script(PLAYER) {
                box(if (named) "Cyrisus rejects the food. It seems he would rather some variety." else "The man rejects the food. It seems he would rather some variety.")
            }, npc)
        }
        if (!removeItem(player, Item(item.id, 1))) return
        val ids = kind.consumable.ids
        val next = ids.indexOf(item.id).let { if (it in 0 until ids.size - 1) ids[it + 1] else -1 }
        if (next > 0) addItemOrDrop(player, next)
        setAttribute(player, ATTR_FOODS, (recent + kind.name).takeLast(2).joinToString(","))
        when {
            s < FEED_3 -> { animate(player, ANIM_FEED_LYING) }
            s < ARMAMENT -> { animate(player, ANIM_FEED_SITTING); animate(npc, ANIM_EAT_SITTING, true) }
            else -> { animate(player, ANIM_FEED_STANDING); animate(npc, ANIM_EAT_STANDING, true) }
        }
        DreamMentor.setHealth(player, health(player) + HEALTH_PER_FOOD)
        DreamTalk.open(player, afterFood(player, named), npc)
    }

    private fun afterFood(player: Player, named: Boolean): List<Step> {
        val s = stage(player)
        if (s == FEED_1 && health(player) >= 20) {
            DreamMentor.setStage(player, TALK_1)
            refresh(player, ANIM_BARELY)
            return script(DreamNpcs.LYING, "Fallen Man") {
                box("The man takes the food. He seems to enjoy it and opens his eyes.")
                p("Hello?"); n("Uuummmpf..."); p("Can you hear me?"); n("Owww... paaaain.")
                p("Don't move, don't move!", "You'll be okay. You'll be fine."); n("Help me."); p("I will, just stay still.")
            }
        }
        if (s == FEED_2 && health(player) >= 40) DreamMentor.setStage(player, TALK_2)
        if (s == FEED_3 && health(player) >= 70) DreamMentor.setStage(player, TALK_3)
        val steps = ArrayList<Step>()
        steps.add(Box(if (named) "Cyrisus takes the food. He seems to enjoy it." else "You manage to feed him. He seems to like it."))
        steps.addAll(thresholds(player))
        return steps
    }

    // ---- spirit ----

    fun talk(player: Player, npc: NPC) {
        val s = stage(player)
        val steps: List<Step> = when {
            s == 0 -> start(player)
            s < TALK_1 -> script(PLAYER) { box("No good. He still seems to be critically wounded. You had better improve his stats.") }
            s < FEED_3 -> script(DreamNpcs.LYING, "Fallen Man") { p("Can you hear me?"); n("Just about."); later { conversation(it, DreamNpcs.LYING, "Fallen Man") } }
            s < ARMAMENT -> script(DreamNpcs.LYING) { p("Hi there. How are you feeling?"); n("Still painful."); later { conversation(it, DreamNpcs.LYING, null) } }
            s == ARMAMENT -> armamentMenu(player)
            s == RECOVERED -> script(npc.id) {
                p("Ready?"); n("Of course! You just go speak with the Oneiromancer and I'll be right with you, faster than you'd think."); p("Okay.")
                act { p -> goesToOneiromancer(p) }
            }
            else -> return
        }
        DreamTalk.open(player, steps, npc)
    }

    private fun start(player: Player): List<Step> {
        if (!DreamMentor.meetsRequirements(player)) return script(PLAYER) {
            box("This guy seems a little down on his luck.")
            act { p -> sendMessage(p, "You need to have completed Lunar Diplomacy and Eadgar's Ruse, and have a combat level of 85, to help him.") }
        }
        return script(PLAYER) {
            box("This guy seems a little down on his luck. Do you want to help him?")
            choose("Start the Dream Mentor quest?") {
                option("Yes.") {
                    act { p -> startQuest(p, Quests.DREAM_MENTOR) }
                    box("Torn clothes, covered in bruises and cuts...  This man must have been down here a long time.")
                    box("He seems to have a pulse.")
                    box("And he's definitely breathing, although very weakly.")
                    box("Let's have a closer inspection of this man.")
                    box("The following screen will show you the man's stats. You can find out more information by clicking on the stat names. His stats will need improving to the bar markers to progress.")
                    act { p -> inspect(p) }
                }
                option("No.") { box("As you turn away, you feel a pang of guilt. Shouldn't you help this poor fellow?") }
            }
        }
    }

    /** One of the fourteen conversations, picked at random; the right answer lifts his spirit. */
    fun conversation(player: Player, who: Int, title: String?): List<Step> {
        val menu = RandomFunction.random(DreamSpirit.MENUS.size)
        setVarbit(player, DreamMentor.VB_SPIRIT_QUES, menu, true)
        // the answer quest_helper shows ({attr:dream:spirit-answer} in the guide): the one reply in four that cheers him
        DreamSpirit.MENUS[menu].firstOrNull { o -> o.sub.any { it.good } }?.let { o ->
            setAttribute(player, ATTR_SPIRIT_ANSWER, "'${o.label}', then '${o.sub.first { it.good }.label}'")
        }
        return listOf(Choose("Select an Option", DreamSpirit.MENUS[menu].map { it.label to option(it, who, title) }))
    }

    private fun option(o: SpiritOption, who: Int, title: String?): List<Step> {
        val steps = ArrayList<Step>()
        for (l in o.lines) steps.add(if (l.player) Say(PLAYER, l.text) else Say(who, l.text, title))
        if (o.sub.isNotEmpty()) steps.add(Choose("Select an Option", o.sub.map { it.label to option(it, who, title) }))
        if (o.good) steps.add(Do { p -> raiseSpirit(p) })
        if (o.sub.isEmpty()) steps.add(Later { p -> thresholds(p) })
        return steps
    }

    fun raiseSpirit(player: Player) {
        val s = stage(player)
        val cap = spiritCap(s, armament(player) >= 100)
        if (spirit(player) < cap) DreamMentor.setSpirit(player, minOf(cap, spirit(player) + SPIRIT_PER_GOOD_ANSWER))
        if (s == TALK_1 && spirit(player) >= 8) DreamMentor.setStage(player, FEED_2)
    }

    /** The talks that come when both bars reach their markers. */
    fun thresholds(player: Player): List<Step> {
        val s = stage(player)
        if (s == TALK_2 && health(player) >= 40 && spirit(player) >= 32) {
            DreamMentor.setStage(player, FEED_3)
            refresh(player, ANIM_SIT_UP)
            return script(DreamNpcs.LYING) {
                n("Thank you.")
                p("I'm so pleased you're getting better! You must stay still though. You're not fit to walk yet.")
                n("Where am I? Who are you?")
                p("My name's [player name]. You're on Lunar Isle, in a cave.")
                n("I'm Cyrisus. Oh yes, I remember, I was on the island and...", "Suqahs! There were suqah monsters!")
                p("What?"); n("They attacked! I ran and ran. I crawled down here.")
                p("It's okay, it's okay. You're safe now."); n("I am?"); p("Yes.")
                n("I was so afraid.", "Oh my head hurts. And my legs. I'm so tired.", "Please, just leave me, I'm a waste of effort, my body is in ruin.")
                p("No, just trust me, I'll see that you get out of here. Don't give up.")
            }
        }
        if (s == TALK_3 && health(player) >= 70 && spirit(player) >= 72) {
            DreamMentor.setStage(player, ARMAMENT)
            setVarbit(player, DreamMentor.VB_COMBATTYPE, DreamMentor.combatType(player), true)
            DreamArmament.note(player)
            animate(player, ANIM_PLAYER_HELP_UP)
            refresh(player, ANIM_STAND_UP)
            return script(DreamNpcs.STANDING) {
                p("There we are.")
                n("Thank you [player name]. I would surely be dead without you.")
                p("Don't worry. So what were you doing on this island?")
                n("Exploring. I greatly enjoy travelling the world and taking in all the experiences available.")
                p("I can relate to that, and Lunar Isle is definitely worth a visit. Where else have you been?")
                n("Well, I've travelled from the frozen wastes in the Wilderness to the pyramids of the Kharidian Desert. I've lived with the monkeys of Ape Atoll and dined with the TzHaar under the volcano of Karamja.")
                p("Impressive. You must have a great many stories and mastered loads of skills.")
                n("You could say that.", "I could smith you full rune, farm spirit trees and still have time to cook you a summer pie for tea.")
                p("Wow. No need to say more.", "But why have you had such difficulty with the suqah? Surely you're a skilled warrior?")
                n("Err, well..."); p("You must have mastered all forms of combat?"); n("No. Not really."); p("Why?")
                n("I... erm...", "Please, let's leave that line of conversation.")
                p("Oh, okay. If you wish. So, what now?")
                n("I still don't feel fit enough to go outside. I could also do with some armour.")
                p("I suppose I could loan you some armour?"); n("Oh, there's really no need to worry."); p("Oh?")
                n("Trust, me, there's no need. Please, just go to the bank on this island, I have a friend working there. Just tell him I sent you.")
                p("And what does he look like? What's his name?"); n("Trust me: when you see him, you'll know."); p("Okaaay.")
                n("Oh, and if you want, you can contact me with the Astral Contact spell in the Lunar Spellbook. It might save you running back and forth.")
            }
        }
        if (s == ARMAMENT && armament(player) >= 100 && health(player) >= 100 && spirit(player) >= 100) {
            DreamMentor.setStage(player, RECOVERED)
            return script(DreamNpcs.DRESSED[DreamMentor.combatType(player)]) {
                n("Perfect! I feel healthy, I'm positively charged and I'm dressed like a war machine!")
                p("Excellent!", "You certainly look the part!"); n("Why thanks, I feel it too!")
                p("Now, Cyrisus. Please tell me.", "Why did you have such difficulty against the suqahs?")
                n("Ah, well. Best I tell you. The thing is... the thing that I should say... the problem I have, for which you should know...")
                p("Just tell me."); n("Okay.", "I'm afraid of combat."); p("What?")
                n("I've tried so hard over the years, but I simply cannot gather the courage to fight monsters.",
                    "I've learnt the techniques, I've got the equipment. I just get so afraid. My legs turn to jelly, I'm dripping with sweat. All I can do is run.")
                p("Now that surprises me.")
                n("I know it seems bad, but honestly, I've tried. It was part of the reason I came to Lunar Isle to see the Moon Clan. I trust you've gone through the ceremony to visit the Dreamland?")
                p("I have indeed. A very strange day I must say, but very valuable! Especially gaining the Lunar spells.")
                n("Yes, so I came to the Moon Clan again to see if they could help me visit my dreams again and conquer my fear of combat. But then I came across the suqah.",
                    "Say, would you come with me to the Oneiromancer? Perhaps you can give me some support or guidance?")
                p("Well, I suppose. Can't see why not.")
                n("Excellent! Please, you go on ahead, I'll make my way there myself. I'm not walking out of this cave past those suqahs again!")
            }
        }
        return emptyList()
    }

    fun goesToOneiromancer(player: Player) {
        DreamMentor.setStage(player, ONEIROMANCER)
        setVarbit(player, DreamMentor.VB_CYRISUS, DreamMentor.cyrisusForm(DreamMentor.combatType(player)), true)
        man(player)?.let { if (it.isActive) poofClear(it) }
        removeAttribute(player, ATTR_MAN)
    }

    // ---- armament ----

    private fun armamentMenu(player: Player): List<Step> {
        val dressed = armament(player) >= 100
        val who = manId(player)
        return script(who) {
            if (dressed) { p("Looking good in your kit!"); n("Thanks."); later { conversation(it, who, null) }; return@script }
            choose("What do you want to talk about?") {
                option("Talk about the Armament") { later { p -> DreamArmament.inPerson(p, who) } }
                option("Try and raise his Spirit") { later { p -> conversation(p, who, null) } }
            }
        }
    }

    // ---- the Guidance System ----

    val INFO = mapOf(
        32 to ("Health" to "His health rises as you feed him. He wants variety: he refuses a kind of food he ate in the last two."),
        47 to ("Spirit" to "His spirit rises when you talk to him and say the right, positive thing."),
        58 to ("Armament" to "He needs armour and a weapon that suit him: ask his friend at the Lunar Isle bank for his account.")
    )

    fun inspect(player: Player) {
        openInterface(player, Components.DREAM_CYRISUS_521)
        setInterfaceText(player, "--- Stat ---", Components.DREAM_CYRISUS_521, 79)
        setInterfaceText(player, "Information...", Components.DREAM_CYRISUS_521, 80)
    }
}

/** His cave square, every copy of it. */
object CaveZone : MapZone("dream mentor cave", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.FOLLOWERS) {
    private var configured = false
    fun ensure() { if (!configured) { ZoneBuilder.configure(this); configured = true } }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        val player = e as? Player ?: return true
        if (!logout) runTask(player, 1) { val b = DreamCave.base(player); if (b != null && player.location.regionId != b.regionId) DreamCave.cleanUp(player) }
        return true
    }
}

/** The lying man re-takes his pose now and then, since he has no varbit form for it. */
class FallenManBehavior : NPCBehavior(DreamNpcs.LYING) {
    override fun tick(self: NPC): Boolean {
        if (getWorldTicks() % 6 == 0) {
            val owner = Repository.getPlayerByName(getAttribute(self, DreamCave.ATTR_OWNER, "")) ?: return true
            val pose = DreamCave.pose(owner)
            if (pose != -1) animate(self, pose)
        }
        return true
    }
}

class DreamCaveListeners : InteractionListener {
    override fun defineListeners() {
        on(DreamCave.PASSAGE, IntType.SCENERY, "crawl-through") { player, node ->
            DreamCave.crawl(player, node.location)
            return@on true
        }
        on(intArrayOf(DreamNpcs.LYING, DreamNpcs.STANDING), IntType.NPC, "talk-to") { player, node ->
            if (!owns(player, node as NPC)) return@on true
            DreamCave.talk(player, node)
            return@on true
        }
        on(intArrayOf(DreamNpcs.LYING, DreamNpcs.STANDING, *DreamNpcs.DRESSED), IntType.NPC, "inspect") { player, node ->
            if (DreamMentor.stage(player) in STARTED until ONEIROMANCER) DreamCave.inspect(player)
            else sendMessage(player, "He looks well.")
            return@on true
        }
        // 5899, 5900: spawns that show his outfits
        onUseAnyWith(IntType.NPC, DreamNpcs.LYING, DreamNpcs.STANDING, *DreamNpcs.DRESSED, 5899, 5900) { player, used, with ->
            val npc = with as NPC
            if (npc.id in DreamNpcs.DRESSED && DreamCave.base(player) == null) return@onUseAnyWith false
            if (!owns(player, npc)) return@onUseAnyWith true
            if (used.id == DreamItems.CHEST) { DreamCave.talk(player, npc); return@onUseAnyWith true }
            DreamCave.feed(player, used.asItem(), npc)
            return@onUseAnyWith true
        }
    }

    /** Each visitor's Cyrisus answers only them. */
    private fun owns(player: Player, npc: NPC): Boolean {
        val owner = getAttribute(npc, DreamCave.ATTR_OWNER, "")
        if (owner.isEmpty() || owner == player.username) return true
        sendMessage(player, "He doesn't seem to notice you.")
        return false
    }

}

/** The Guidance System: a stat's name shows what raises it; closing it the first time moves the quest on. */
class GuidanceSystemInterface : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(Components.DREAM_CYRISUS_521) { player, _, _, buttonID, _, _ ->
            val info = DreamCave.INFO[buttonID] ?: return@on true
            setInterfaceText(player, "--- ${info.first} ---", Components.DREAM_CYRISUS_521, 79)
            setInterfaceText(player, info.second, Components.DREAM_CYRISUS_521, 80)
            return@on true
        }
        onClose(Components.DREAM_CYRISUS_521) { player, _ ->
            if (DreamMentor.stage(player) == STARTED) {
                DreamMentor.setStage(player, FEED_1)
                runTask(player, 1) { sendDialogue(player, "You can access this interface any time by selecting the 'Inspect' option on the man.") }
            }
            return@onClose true
        }
    }
}
