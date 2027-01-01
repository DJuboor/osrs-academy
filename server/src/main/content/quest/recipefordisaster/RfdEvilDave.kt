package content.quest.recipefordisaster

import content.skill.summoning.Pet
import content.skill.summoning.Pets
import core.api.*
import core.game.consumable.ConsumableEffect
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing Evil Dave: the Dave outside the time bubble, in his mother Doris's basement in Edgeville, remembers an
 * "evil stew" seasoned like hers. Doris's spices are with Dave's hell-rats; a cat catches them (seven make it a
 * hellcat), the shakers season a stew a dose at a time, and Dave tastes each attempt until the four amounts are his.
 * Progress is the DAVE attribute: 1 inspected, 2 Dave named the stew, 3 Doris told you about the rats, 4 Dave
 * confirmed the recipe; the recipe itself and the one spicy stew's doses are their own attributes.
 */
object EvilDave {
    const val TOLD_STEW = 2
    const val SPICES_STOLEN = 3
    const val RECIPE_CONFIRMED = 4

    const val ATTR_RECIPE = "/save:rfd:dave-recipe"   // the four right amounts, 1..3 each, as red + orange*4 + yellow*16 + brown*64
    const val ATTR_STEW = "/save:rfd:stew"             // the doses in the player's one spicy stew, same encoding
    const val ATTR_HELLRATS = "/save:rfd:hellrats"     // hell-rats the cat has caught
    const val HELLRATS_FOR_HELLCAT = 7

    /** Spice colours: the shaker ids from (4) down to (1), the skills a dose of that colour sways, and the encoding shift. */
    enum class Spice(val shakers: IntArray, val skills: IntArray, val shift: Int) {
        RED(intArrayOf(Items.RED_SPICE_4_7480, Items.RED_SPICE_3_7481, Items.RED_SPICE_2_7482, Items.RED_SPICE_1_7483), intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC), 0),
        ORANGE(intArrayOf(Items.ORANGE_SPICE_4_7484, Items.ORANGE_SPICE_3_7485, Items.ORANGE_SPICE_2_7486, Items.ORANGE_SPICE_1_7487), intArrayOf(Skills.SMITHING, Skills.CRAFTING, Skills.FLETCHING, Skills.RUNECRAFTING, Skills.COOKING, Skills.CONSTRUCTION, Skills.FIREMAKING), 2),
        YELLOW(intArrayOf(Items.YELLOW_SPICE_4_7492, Items.YELLOW_SPICE_3_7493, Items.YELLOW_SPICE_2_7494, Items.YELLOW_SPICE_1_7495), intArrayOf(Skills.PRAYER, Skills.AGILITY, Skills.SLAYER, Skills.THIEVING, Skills.HUNTER), 4),
        BROWN(intArrayOf(Items.BROWN_SPICE_4_7488, Items.BROWN_SPICE_3_7489, Items.BROWN_SPICE_2_7490, Items.BROWN_SPICE_1_7491), intArrayOf(Skills.WOODCUTTING, Skills.HERBLORE, Skills.FARMING, Skills.FISHING, Skills.MINING), 6);

        fun doses(encoded: Int) = (encoded shr shift) and 3
        fun with(encoded: Int, doses: Int) = (encoded and (3 shl shift).inv()) or (doses shl shift)
        /** The shaker one dose lighter, or the empty shaker. */
        fun lighter(shaker: Int): Int { val i = shakers.indexOf(shaker); return if (i == shakers.size - 1) Items.EMPTY_SPICE_SHAKER_7496 else shakers[i + 1] }
        companion object {
            fun forShaker(id: Int) = values().firstOrNull { id in it.shakers }
            fun randomShaker(): Int { val s = values().random(); return s.shakers[RandomFunction.random(4)] }
        }
    }

    fun recipe(player: Player) = getAttribute(player, ATTR_RECIPE, 0)
    fun stew(player: Player) = getAttribute(player, ATTR_STEW, 0)
    fun recipeConfirmed(player: Player) = Guest.DAVE.stage(player) >= RECIPE_CONFIRMED
    fun stewMatches(player: Player) = recipe(player) != 0 && stew(player) == recipe(player)
    fun correctSpices(player: Player) = Spice.values().count { it.doses(stew(player)) == it.doses(recipe(player)) }

    /** Dave's remembered stew: one to three doses of each colour, fixed the first time he names it. */
    fun ensureRecipe(player: Player) {
        if (recipe(player) != 0) return
        var r = 0
        for (s in Spice.values()) r = s.with(r, RandomFunction.random(1, 3))
        setAttribute(player, ATTR_RECIPE, r)
    }

    /** The hellcat for a cat: hell-kitten, hell cat or overgrown hellcat; null for a pet that isn't a hunting cat. */
    fun hellcatFor(itemId: Int): Int? {
        val pet = Pets.forId(itemId) ?: return null
        if (pet == Pets.HELLCAT || pet.food.isEmpty() || pet.babyNpcId == -1) return null
        return when (itemId) {
            pet.babyItemId -> Items.HELL_KITTEN_7583
            pet.grownItemId -> Items.HELL_CAT_7582
            else -> Items.OVERGROWN_HELLCAT_7581
        }
    }

    /**
     * The quest helper's stew (puzzle rfd-stew): seasoned to Dave's remembered recipe a dose at a time, then given to
     * him. A colour short and a shaker of it carried: that dose into the stew (a plain Stew becomes the Spicy stew); a
     * colour short and none carried: the hell-rats again (the spices move); a stew past the recipe in any colour (a dose
     * cannot come out): dropped, for a fresh one. Null without a stew to season.
     */
    fun stewMove(player: Player): Map<String, Any>? {
        ensureRecipe(player)
        val spicy = inInventory(player, Items.SPICY_STEW_7479)
        if (spicy && stewMatches(player)) return mapOf("action" to mapOf("use" to getItemName(Items.SPICY_STEW_7479)))
        val have = if (spicy) stew(player) else 0
        if (spicy && Spice.values().any { it.doses(have) > it.doses(recipe(player)) })
            return mapOf("action" to mapOf("item" to getItemName(Items.SPICY_STEW_7479), "option" to "Drop"))
        val base = if (spicy) Items.SPICY_STEW_7479 else Items.STEW_2003
        if (!inInventory(player, base)) return null
        val short = Spice.values().first { it.doses(have) < it.doses(recipe(player)) }
        val shaker = short.shakers.firstOrNull { inInventory(player, it) } ?: return spiceMove(player)
        return mapOf("action" to mapOf("use" to "${getItemName(shaker)} ($shaker)", "on" to getItemName(base)))
    }

    /**
     * The quest helper's spices (puzzle rfd-spices): a spice shaker a caught hell-rat dropped, picked up; else the cat
     * sent after the hell-rats. Null without a pet out.
     */
    fun spiceMove(player: Player): Map<String, Any>? {
        val shakers = Spice.values().flatMap { it.shakers.toList() }
        GroundItemManager.getItems().filter { it.id in shakers && it.location.z == player.location.z && it.location.withinDistance(player.location, 12) &&
            (!it.isPrivate || it.droppedBy(player)) }.minByOrNull { it.location.getDistance(player.location) }?.let { g ->
            return mapOf("action" to mapOf("option" to "Take"), "target" to mapOf("name" to g.name, "x" to g.location.x, "y" to g.location.y, "z" to g.location.z))
        }
        val cat = player.familiarManager.familiar?.takeIf { it.isActive } ?: return null
        return mapOf("action" to mapOf("option" to "Interact-with"), "dialogue" to listOf("Chase vermin"),
            "target" to mapOf("name" to cat.name, "x" to cat.location.x, "y" to cat.location.y, "z" to cat.location.z))
    }

    /**
     * The cat is sent after a hell-rat (from its Chase vermin option). False if there is no hell-rat near enough, so the
     * ordinary rat chase runs instead. A kitten rarely catches one, a grown cat usually does; an overgrown cat won't hunt.
     */
    fun chaseHellRat(player: Player): Boolean {
        val cat = player.familiarManager.familiar as? Pet ?: return false
        val at = cat.properties.teleportLocation ?: cat.location // just called to your side: where it lands this tick
        val rat = RegionManager.getLocalNPCs(player.location, 10).filter { it.id == NPCs.HELL_RAT_3382 && it.isActive && it.location.getDistance(at) < 8 }.minByOrNull { it.location.getDistance(at) } ?: return false
        if (Guest.DAVE.stage(player) < SPICES_STOLEN) { sendMessage(player, "Your cat doesn't seem interested in the hell-rats."); return true }
        val pets = Pets.forId(cat.itemId) ?: return false
        if (pets != Pets.HELLCAT && cat.itemId == pets.overgrownItemId) { sendMessage(player, "Your cat is too lazy to chase anything."); return true }
        val chance = when {
            pets == Pets.HELLCAT -> if (cat.itemId == Items.HELL_KITTEN_7583) 5 else 85
            cat.itemId == pets.babyItemId -> 5
            else -> 80
        }
        cat.sendChat("Meeeoooooowwww!")
        Pathfinder.find(cat, rat).walk(cat)
        rat.sendChat("Eeek!")
        lock(player, 5)
        runTask(player, 5) {
            if (!rat.isActive) return@runTask
            if (RandomFunction.random(100) >= chance) {
                cat.call()
                sendMessage(player, "The hell-rat manages to get away!")
                return@runTask
            }
            val drop = rat.location
            rat.sendChat("Squeak!")
            poofClear(rat)
            content.quest.ratcatchers.RcCats.comeBack(rat)   // the basement's rats come back
            GroundItemManager.create(Item(Spice.randomShaker()), drop, player)
            sendMessage(player, "Your cat catches the hell-rat, and it drops a shaker of spice.")
            val caught = getAttribute(player, ATTR_HELLRATS, 0) + 1
            setAttribute(player, ATTR_HELLRATS, caught)
            val hellcat = hellcatFor(cat.itemId)
            if (caught >= HELLRATS_FOR_HELLCAT && hellcat != null) {
                player.familiarManager.morphPet(Item(hellcat), false, cat.location, cat.details.hunger, cat.details.growth)
                sendMessage(player, "Your cat has become a hellcat!")
            }
            cat.call()
        }
        return true
    }
}

class RfdEvilDaveListeners : InteractionListener {
    companion object {
        val SPICE_SHAKERS = EvilDave.Spice.values().flatMap { it.shakers.toList() }.toIntArray()
    }

    override fun defineListeners() {
        on(NPCs.DORIS_3381, IntType.NPC, "talk-to") { player, node ->
            if (content.activity.courtcases.CourtPeople.talk(player, node as NPC)) return@on true // EVIL DAVE v. The People
            DialogueLabeller.open(player, DorisDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.EVIL_DAVE_2910, IntType.NPC, "talk-to") { player, node ->
            // academy: the Dave in the ruin beneath Uzer is Shadow of the Storm's (the same NPC behind its stage-switched spawns)
            if (content.quest.shadowofthestorm.ShadowListeners.talkToDave(player, node as NPC)) return@on true
            DialogueLabeller.open(player, EvilDaveDialogue(), node as NPC)
            return@on true
        }

        // A dose of spice into a stew: a plain stew becomes the one spicy stew; up to three doses of each colour
        onUseWith(IntType.ITEM, SPICE_SHAKERS, Items.STEW_2003, Items.SPICY_STEW_7479) { player, shaker, stew ->
            val spice = EvilDave.Spice.forShaker(shaker.id) ?: return@onUseWith false
            if (Guest.DAVE.stage(player) < EvilDave.SPICES_STOLEN) { sendMessage(player, "You don't know what these spices would do to a stew."); return@onUseWith true }
            if (stew.id == Items.STEW_2003 && inInventory(player, Items.SPICY_STEW_7479)) { sendMessage(player, "You can only season one stew at a time."); return@onUseWith true }
            val current = if (stew.id == Items.SPICY_STEW_7479) EvilDave.stew(player) else 0
            if (spice.doses(current) >= 3) { sendMessage(player, "The stew won't take any more of that spice."); return@onUseWith true }
            if (!removeItem(player, Item(shaker.id, 1))) return@onUseWith true
            addItem(player, spice.lighter(shaker.id))
            if (stew.id == Items.STEW_2003) { removeItem(player, Item(Items.STEW_2003, 1)); addItem(player, Items.SPICY_STEW_7479) }
            setAttribute(player, EvilDave.ATTR_STEW, spice.with(current, spice.doses(current) + 1))
            sendMessage(player, "You add a dose of ${spice.name.lowercase()} spice to the stew.")
            return@onUseWith true
        }
        on(Items.EMPTY_SPICE_SHAKER_7496, IntType.ITEM, "empty", "drop") { player, item ->
            removeItem(player, Item(item.id, 1)); return@on true
        }

        // Dave tastes the stew in his basement
        // 2908, 2922: spawns that show him
        onUseWith(IntType.NPC, intArrayOf(Items.STEW_2003, Items.SPICY_STEW_7479), NPCs.EVIL_DAVE_2910, 2908, 2922) { player, stew, dave ->
            if (Guest.DAVE.stage(player) < EvilDave.TOLD_STEW) { sendMessage(player, "Dave isn't interested in your stew."); return@onUseWith true }
            DialogueLabeller.open(player, EvilDaveTastesDialogue(stew.id), dave as NPC)
            return@onUseWith true
        }

        // A hellcat drinks a bucket of milk and is a cat again
        onUseWith(IntType.NPC, intArrayOf(Items.BUCKET_OF_MILK_1927, content.boss.early.MilkBucket.FILLED), NPCs.HELL_KITTEN_3505, NPCs.HELLCAT_3504, NPCs.OVERGROWN_HELLCAT_3503) { player, milk, cat ->
            val pet = cat as? Pet ?: return@onUseWith false
            if (player.familiarManager.familiar != pet) return@onUseWith false
            val back = when (pet.itemId) { Items.HELL_KITTEN_7583 -> Pets.CAT.babyItemId; Items.HELL_CAT_7582 -> Pets.CAT.grownItemId; else -> Pets.CAT.overgrownItemId }
            if (content.boss.early.MilkBucket.pour(player, milk.asItem(), Items.BUCKET_OF_MILK_1927)) {
                player.familiarManager.morphPet(Item(back), false, pet.location, pet.details.hunger, pet.details.growth)
                sendMessage(player, "The hellcat laps up the milk and its fur loses its glow. It's an ordinary cat again.")
            }
            return@onUseWith true
        }
    }
}

/** Eating a spicy stew: it heals like a stew, and each colour's doses sway that colour's skills by up to twice the doses, either way. */
class SpicyStewEffect : ConsumableEffect() {
    override fun activate(p: Player) {
        p.skills.heal(11)
        val stew = EvilDave.stew(p)
        for (spice in EvilDave.Spice.values()) {
            val doses = spice.doses(stew)
            if (doses == 0) continue
            for (skill in spice.skills) {
                val change = RandomFunction.random(-2 * doses, 2 * doses)
                val level = p.skills.getLevel(skill)
                val base = p.skills.getStaticLevel(skill)
                // a boost never lifts a skill past its base plus the boost; a drain always takes
                if (change > 0 && level < base + change) p.skills.setLevel(skill, base + change)
                else if (change < 0) p.skills.setLevel(skill, maxOf(0, level + change))
            }
        }
        removeAttribute(p, EvilDave.ATTR_STEW)
    }

    override fun getHealthEffectValue(player: Player) = 11
}

class DorisDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = Guest.DAVE.stage(player)
            when {
                s >= EvilDave.RECIPE_CONFIRMED -> loadLabel(player, "liked")
                s >= EvilDave.SPICES_STOLEN -> loadLabel(player, "made_stew")
                s == EvilDave.TOLD_STEW -> loadLabel(player, "spices")
                else -> loadLabel(player, "hello")
            }
        }

        label("hello")
            npc(ChatAnim.HAPPY, "Hello, dearie?")
            options(
                DialogueOption("dave_in", "Is Dave in?", expression = ChatAnim.ASKING),
                DialogueOption("play", "Can Dave come out to play?", expression = ChatAnim.ASKING)
            )
        label("dave_in")
            npc("Yes, he's just down in the cellar. Are you one of his evil friends?")
            options(
                DialogueOption("evil", "Yes, I'm evil!", expression = ChatAnim.EVIL_LAUGH),
                DialogueOption("talk", "No, I just want to talk to him.")
            )
        label("evil")
            npc("Well, I hope the two of you have a good time. Try not to make too much mess.")
        label("talk")
            npc("Oh, that's good. He needs to spend time with more normal people. He hardly ever leaves that cellar, it can't be healthy.")
        label("play")
            npc(ChatAnim.ANNOYED, "I know he's a grown man who lives in his mum's basement and hardly ever sees daylight, but there's no need to be nasty about it.")

        label("spices")
            npc(ChatAnim.HAPPY, "Hello again.")
            player(ChatAnim.ASKING, "May I use your spices for making stew?")
            npc("You can if you can find them. Dave's hell-rats stole them all!")
            player("I'd better go and kill some hell-rats then.")
            exec { player, _ -> Guest.DAVE.setStage(player, EvilDave.SPICES_STOLEN) }

        label("made_stew")
            npc(ChatAnim.ASKING, "Hello again. Did you make your stew?")
            options(DialogueOption("not_yet", "I haven't been able to make some stew that Dave likes yet.", "I haven't been able to make any stew that Dave likes yet.", ChatAnim.SAD))
        label("not_yet")
            npc("Oh, he's terribly hard to please, isn't he? I never know how to make food evil enough for him, I just have to try different things and see what he likes.")

        label("liked")
            npc(ChatAnim.ASKING, "Hello dearie. Did Dave like the stew you gave him?")
            options(DialogueOption("yes", "Yes", "Yes. I'm just about to go back in time to give it to him in the first place.", ChatAnim.HAPPY))
        label("yes")
            npc(ChatAnim.HAPPY, "Have a nice time then.")
    }
}

class EvilDaveDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.EVIL_LAUGH, "Welcome to my BASEMENT OF DOOM!")
        goto("menu")

        label("menu")
            options(
                DialogueOption("basement", "Nice basement!", expression = ChatAnim.HAPPY),
                DialogueOption("give_up", "Weren't you going to give up evil?", expression = ChatAnim.ASKING),
                DialogueOption("ate", "What did you eat at the secret council meeting?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.DAVE.inspected(p) && Guest.DAVE.stage(p) < EvilDave.TOLD_STEW }),
                DialogueOption("again", "Let me try to explain the time travel thing again...", optionIf = { p, _ -> Guest.DAVE.stage(p) >= EvilDave.TOLD_STEW && !Guest.DAVE.freed(p) }),
                DialogueOption("demons", "So have you had any luck with the demon-summoning?", expression = ChatAnim.ASKING),
                DialogueOption("later", "See you later.", "See you later!")
            )

        label("basement")
            npc(ChatAnim.ANGRY, "Nice?!")
            player(ChatAnim.WORRIED, "I mean, evil!")
            npc(ChatAnim.EVIL_LAUGH, "Yeah! I'm going to use it to summon DEMONS to DO MY BIDDING, or raise an ARMY OF THE UNDEAD! And then I'm going to totally, like, take over the world!")
            npc(ChatAnim.EVIL_LAUGH, "Ah-ha-ha-ha-ha-haa!")
            goto("menu")

        label("give_up")
            npc(ChatAnim.HALF_GUILTY, "Yeah, well...")
            npc("I did try. I wore this bright red jumper and I got up in the morning and spent the day outside in the sunshine...")
            line("*Dave shudders*")
            npc("But I couldn't keep it up. I just didn't find anything good very interesting, you know?")
            npc(ChatAnim.SAD, "Sometimes I worry about the consequences of evil. I don't really want anyone to get hurt, not like what happened with Denath.")
            npc("But I can't not be evil! It's just who I am!")
            npc(ChatAnim.EVIL_LAUGH, "Ah-ha-ha-ha-ha-haa!")
            goto("menu")

        label("ate")
            npc(ChatAnim.HAPPY, "Hey, the council meeting! They wanted me to be their evil representative! That proves I'm a great dark wizard! Right?")
            player(ChatAnim.ROLLING_EYES, "Right...")
            npc(ChatAnim.ASKING, "But anyway, why do you want to know what I ate?")
            player("I need to make that exact food in order to save you from the culinomancer's spell.")
            npc(ChatAnim.ASKING, "What? But that was last week! You've already saved me!")
            player("Sort of, it's complicated. It works like this...")
            goto("explain")

        label("again")
            player("Let me try to explain the time travel thing again...")
            goto("explain")

        label("explain")
            options(
                DialogueOption("freeze", "Although you're here, you're also still in the time freeze."),
                DialogueOption("view", "From YOUR point of view I've saved you, but from MINE I haven't."),
                DialogueOption("back", "I've got to take the food back in time to give it to you.", "I've to take the food back in time to give it to you."),
                DialogueOption("magic", "You've got to tell me because the magic requires it!"),
                DialogueOption("never_mind", "Oh, never mind.")
            )
        label("freeze")
            npc(ChatAnim.ASKING, "What?")
            player("I mean, the whole room was frozen in time at the moment the culinomancer cast his spell, right?")
            npc("What? I didn't notice anything.")
            player("Of course you didn't! You were frozen!")
            npc(ChatAnim.THINKING, "So how can I be there and also here? Which one is me?")
            npc(ChatAnim.WORRIED, "I mean, I feel like I'm me, but what if I'm not me?")
            npc(ChatAnim.SCARED, "That would be terrible!")
            player("They're both you!")
            npc(ChatAnim.ASKING, "How does that work?")
            goto("menu")
        label("view")
            npc("Well that's all right, as long as I'm saved from my point of view!")
            player("But I have to save you, otherwise you won't be saved!")
            npc("But I'm here so you must already have saved me!")
            player("That's what I meant, from your point of view I've saved you but from mine I haven't!")
            npc(ChatAnim.ASKING, "What?")
            goto("menu")
        label("back")
            npc(ChatAnim.ASKING, "Why?")
            player("Because otherwise you won't be saved from the culinomancer's spell.")
            npc("But I was saved from the spell! I remember it!")
            player("Exactly! That's why I know I have to go back and save you!")
            npc(ChatAnim.ASKING, "What will happen if you don't?")
            options(
                DialogueOption("cant_not", "I can't not, I already have!", "I can't not, because I already have!"),
                DialogueOption("implode", "There will be a temporal paradox and the universe will implode!", expression = ChatAnim.SCARED),
                DialogueOption("dunno", "I don't know", "I don't know.")
            )
        label("cant_not")
            npc(ChatAnim.ASKING, "What?")
            player("The fact that you're here means I already did save you, which means that you have to tell me the correct recipe. It's logically impossible for you not to!")
            npc(ChatAnim.THINKING, "I don't understand this at all.")
            goto("menu")
        label("implode")
            npc(ChatAnim.SCARED, "Oh no! That would be bad, and not even in an evil way!")
            player("Exactly! So you've got to tell me the recipe!")
            npc(ChatAnim.THINKING, "But I still don't understand why you need the recipe when you've already saved me!")
            goto("menu")
        label("dunno")
            npc("That's not very helpful. I don't even understand why you need the recipe anyway.")
            goto("menu")
        label("magic")
            exec { player, _ -> if (Guest.DAVE.stage(player) >= EvilDave.TOLD_STEW) loadLabel(player, "magic_again") }
            npc(ChatAnim.HAPPY, "All right! Now that makes perfect sense!")
            player(ChatAnim.ASKING, "So what was it?")
            npc(ChatAnim.ASKING, "What was what?")
            player("The food you ate at the council meeting.")
            npc(ChatAnim.HAPPY, "It was, like, this totally evil stew!")
            player(ChatAnim.ASKING, "Evil stew? How was it evil?")
            npc("Well, it kind of tasted evil, you know? You know, how you taste something and you think, that's really EVIL?")
            player(ChatAnim.THINKING, "I think you're mixing up 'good' and 'evil' again!")
            npc("What? Well, I'm evil, and I only like evil stuff, and I liked that, so it must be evil. Right?")
            player("I suppose that makes some kind of sense. But I need to reproduce this stew, so can you describe it in more detail?")
            npc("Well it tasted like the stews my mum makes. She puts these spices in them. But it was like she'd got the amounts totally right this time.")
            player("Okay, I'd better talk to your mum.")
            exec { player, _ -> EvilDave.ensureRecipe(player); Guest.DAVE.setStage(player, EvilDave.TOLD_STEW) }
        label("magic_again")
            npc(ChatAnim.ANNOYED, "That's what you said before! Honestly, why make it more complicated than it needs to be?")
        label("never_mind")

        label("demons")
            npc("Well, I thought I should start small, so I asked Wizard Grayzag for some help with summoning imps...")
            player(ChatAnim.ASKING, "And did you manage to summon any?")
            npc("Well, not imps, exactly. It turns out they're not the lowest form of demon after all. I got these hell-rats.")
            npc(ChatAnim.SAD, "They're hardly evil at all! They're just like regular rats only they smell vaguely of sulphur!")
            goto("menu")

        label("later")
            npc(ChatAnim.EVIL_LAUGH, "If my ARMY OF DARKNESS doesn't get you first!")
    }
}

/** Dave tastes a stew: how many of the four amounts are right, and the stew stays with you. */
class EvilDaveTastesDialogue(private val stewId: Int) : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.ASKING, "Could you taste this stew please?")
        exec { player, _ ->
            val correct = if (stewId == Items.STEW_2003) -1 else EvilDave.correctSpices(player)
            loadLabel(player, when (correct) { -1 -> "plain"; 0 -> "wrong"; 1 -> "one"; 2 -> "two"; 3 -> "three"; else -> "right" })
        }
        label("plain")
            npc(ChatAnim.ANNOYED, "That stew doesn't have any spices in it at all! That can't be right!")
        label("wrong")
            npc(ChatAnim.DISGUSTED, "That's nothing like the stew I tasted. All the spices are wrong.")
        label("one")
            npc(ChatAnim.THINKING, "Hmm... I think you've got the amount of one spice right, but the others are wrong.")
        label("two")
            npc(ChatAnim.THINKING, "You've got the amount of two of the spices right, but two of them are wrong.")
        label("three")
            npc(ChatAnim.HAPPY, "That stew is pretty evil! But I think one of the spices is still a bit wrong.")
        label("right")
            npc(ChatAnim.EVIL_LAUGH, "TOTALLY EVIL! That's EXACTLY how the stew tasted!")
            player(ChatAnim.WORRIED, "Don't eat it all!")
            player("Now I just have to go back in time and give it to your earlier self!")
            npc(ChatAnim.ASKING, "What? Why can't I eat it?")
            player("You've already eaten it! This is the stew that you remember tasting in the first place!")
            npc(ChatAnim.THINKING, "So confused...")
            exec { player, _ -> Guest.DAVE.setStage(player, EvilDave.RECIPE_CONFIRMED) }
    }
}
