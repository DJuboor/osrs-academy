package content.quest.deathtothedorgeshuun

import content.data.Quests
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.COMPLETE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.MILL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.SIGMUND
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.STOREROOM
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TEARS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.TUNNEL
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_COLLECTING_TEARS
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_CORPSE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.VB_TRAPDOOR
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_BODY
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_CRATE
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.ZANIK_DEAD
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.stage
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.vb
import content.quest.deathtothedorgeshuun.DeathToTheDorgeshuun.Companion.setVb
import content.quest.tearsofguthix.TearsOfGuthixMinigame
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.dialogue.FacialExpression
import core.game.event.EventHook
import core.game.event.SelfDeathEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.Direction
import core.game.world.update.flag.EntityFlag
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.ForceMoveCtx
import org.rs09.consts.Sounds

class DttdListeners : InteractionListener, LoginListener {
    override fun login(player: Player) {
        DttdZanik.bodyBack(player)
        player.hook(Event.SelfDeath, object : EventHook<SelfDeathEvent> {
            override fun process(entity: Entity, event: SelfDeathEvent) = DttdZanik.bodyBack(entity as Player)
        })
    }

    override fun defineListeners() {
        // Zanik in the castle cellar (4338 shows 4337 by varbit 2264) and at your side
        on(intArrayOf(4337, 4338, DttdZanik.FOLLOWER, DttdZanik.FOLLOWER_HAM, DttdZanik.FOLLOWER_CRATE, DttdZanik.FOLLOWER_SHOWDOWN), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (npc is ZanikFollower && npc.owner !== player) return@on sendMessage(player, "Zanik is busy.").let { true }
            openDialogue(player, ZanikDialogue(player.username), npc)
            return@on true
        }

        // the hidden trapdoor south of the hideout's stage (loc 15766 by varbit 2270)
        on(HIDDEN_TRAPDOOR, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "This trapdoor seems totally locked.")
            return@on true
        }
        on(HIDDEN_TRAPDOOR, IntType.SCENERY, "pick-lock") { player, _ ->
            if (getStatLevel(player, Skills.THIEVING) < 23) {
                openDialogue(player, DttdObjectTalk(player.username, "no_thieving"), DttdZanik.current(player) ?: NPC(Z, player.location))
                return@on true
            }
            lock(player, 3)
            animate(player, Animation(PICK_ANIM))
            playAudio(player, Sounds.PICK_LOCK_2407)
            sendMessage(player, "You attempt to pick the lock on the trapdoor.")
            runTask(player, 2) {
                sendMessage(player, "You pick the lock on the trapdoor.")
                setVb(player, VB_TRAPDOOR, 2)
            }
            return@on true
        }
        on(OPEN_TRAPDOOR, IntType.SCENERY, "climb-down") { player, _ ->
            when {
                stage(player) == STOREROOM && DttdZanik.following(player) -> {
                    animate(player, Animation(827))
                    lock(player, 2)
                    runTask(player, 1) { DttdStoreroom.enter(player) }
                }
                stage(player) == STOREROOM -> sendMessage(player, "You should bring Zanik with you.")
                else -> {
                    animate(player, Animation(827))
                    runTask(player, 1) { teleport(player, DttdStoreroom.ENTRY) }
                }
            }
            return@on true
        }
        on(STORE_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            animate(player, Animation(828))
            lock(player, 2)
            runTask(player, 1) {
                val inCopy = DttdStoreroom.inside(player)
                DttdStoreroom.cleanup(player)
                teleport(player, DttdStoreroom.HIDEOUT_TRAPDOOR)
                if (inCopy && DttdZanik.following(player)) DttdZanik.current(player)?.properties?.teleportLocation = DttdStoreroom.HIDEOUT_TRAPDOOR.transform(1, 0, 0)
            }
            return@on true
        }
        on(CRACK, IntType.SCENERY, "squeeze-through") { player, node ->
            if (getStatLevel(player, Skills.AGILITY) < 23) {
                openDialogue(player, DttdObjectTalk(player.username, "no_agility"), DttdZanik.current(player) ?: NPC(Z, player.location))
                return@on true
            }
            crack(player, node as Scenery)
            return@on true
        }
        on(GUARDS, IntType.NPC, "talk-to") { player, node ->
            DttdStoreroom.talk(player, node as NPC)
            return@on true
        }
        on(DOORS, IntType.SCENERY, "listen-at") { player, _ ->
            DttdStoreroom.listen(player)
            return@on true
        }

        // Zanik's body outside the hideout (loc 15712 by varbit 2271)
        on(CORPSE, IntType.SCENERY, "inspect") { player, _ ->
            openDialogue(player, DttdObjectTalk(player.username, "corpse"), NPC(Z, player.location))
            return@on true
        }
        on(ZANIK_BODY, IntType.ITEM, "drop") { player, _ ->
            sendPlayerDialogue(player, "I can't just leave Zanik's body lying around! I should take her to Juna.")
            return@on true
        }

        // the water mill
        on(MILL_DWARF, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, DttdTalk(player.username, "dwarf"), node as NPC)
            return@on true
        }
        on(MILL_MEMBERS, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, DttdTalk(player.username, "ham_member"), node as NPC)
            return@on true
        }
        on(PARTS_CRATE, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) == MILL && DttdZanik.following(player)) openDialogue(player, DttdObjectTalk(player.username, "parts"), DttdZanik.current(player)!!)
            else sendMessage(player, "The crate is full of machine parts.")
            return@on true
        }
        on(EMPTY_CRATE, IntType.SCENERY, "search") { player, _ ->
            if (stage(player) == MILL && DttdZanik.following(player)) openDialogue(player, DttdObjectTalk(player.username, "empty"), DttdZanik.current(player)!!)
            else sendMessage(player, "The crate is empty.")
            return@on true
        }
        onUnequip(ZANIK_CRATE) { player, _ ->
            removeItem(player, Item(ZANIK_CRATE), Container.EQUIPMENT)
            if (stage(player) == MILL) DttdZanik.summon(player, DttdZanik.FOLLOWER)
            return@onUnequip true
        }
        on(MILL_TRAPDOOR, IntType.SCENERY, "go-down") { player, _ ->
            val s = stage(player)
            val dwarf = findLocalNPC(player, MILL_DWARF) ?: NPC(MILL_DWARF, player.location)
            when {
                s >= COMPLETE -> climbDown(player, DttdMill.REAL_CELLAR)
                s in SIGMUND..TUNNEL -> climbDown(player, null)
                !DeathToTheDorgeshuun.wearsHam(player) -> openDialogue(player, DttdObjectTalk(player.username, "no_disguise"), dwarf)
                DttdZanik.following(player) -> openDialogue(player, DttdObjectTalk(player.username, "no_goblins"), dwarf)
                s == MILL && inEquipment(player, ZANIK_CRATE) -> climbDown(player, null)
                else -> openDialogue(player, DttdObjectTalk(player.username, "empty_handed"), dwarf)
            }
            return@on true
        }
        on(MILL_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            DttdMill.ladder(player)
            return@on true
        }
        on(DRILL, IntType.SCENERY, "smash") { player, node ->
            DttdMill.smash(player, node as Scenery)
            return@on true
        }
        on(TUNNEL_BLOCKED, IntType.SCENERY, "unblock") { player, _ ->
            DttdMill.unblock(player)
            return@on true
        }
        // after the quest the two ends of Sigmund's tunnel are open (locs 15764 and 15763 by the quest's varbit)
        on(TUNNEL_MILLSIDE, IntType.SCENERY, "squeeze-through") { player, node ->
            squeeze(player, if (player.location.y >= node.location.y + 1) node.location.transform(0, -1, 0) else node.location.transform(0, 1, 0))
            return@on true
        }
        on(TUNNEL_MINESIDE, IntType.SCENERY, "squeeze-through") { player, node ->
            squeeze(player, if (player.location.y <= node.location.y - 1) node.location.transform(0, 1, 0) else node.location.transform(0, -1, 0))
            return@on true
        }

        // Dartog, at the mine end of the tunnel after the quest (4313 shows 4314 at 13)
        on(DARTOG, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, DttdObjectTalk(player.username, "dartog"), node as NPC)
            return@on true
        }
        on(DARTOG, IntType.NPC, "follow") { player, _ ->
            openDialogue(player, DttdObjectTalk(player.username, "dartog_menu"), findLocalNPC(player, DARTOG) ?: return@on true)
            return@on true
        }

        // Dorgesh-Kaan's side of the city door
        on(BONE_DOOR, IntType.SCENERY, "open") { player, _ ->
            sendMessage(player, "You go through the door.")
            teleport(player, MINES_DOOR)
            return@on true
        }
    }

    private fun climbDown(player: Player, to: Location?) {
        animate(player, Animation(827))
        lock(player, 2)
        runTask(player, 1) { if (to != null) teleport(player, to) else DttdMill.enter(player) }
    }

    /** The crack is in the wall on one side of its tile: through it to the tile on the other side. */
    private fun crack(player: Player, node: Scenery) {
        val inner = node.location
        val outer = inner.transform(0, if (node.rotation == 1) 1 else -1, 0) // 1 the north wall, 3 the south
        val from = player.location
        val to = if (from == inner) outer else inner
        lock(player, 5)
        animate(player, Animation(CRACK_ANIM))
        playAudio(player, Sounds.SQUEEZE_THRU_CRACK_2491)
        // the body leans into the gap for 60 cycles and is through at 95
        player.updateMasks.register(EntityFlag.ForceMove, ForceMoveCtx(from, to, 60, 35, if (to.y > from.y) Direction.NORTH else Direction.SOUTH))
        runTask(player, 3) { teleport(player, to) }
    }

    private fun squeeze(player: Player, to: Location) {
        lock(player, 3)
        animate(player, Animation(SQUEEZE_ANIM))
        runTask(player, 2) { teleport(player, to) }
    }

    companion object {
        const val HIDDEN_TRAPDOOR = 15755
        const val OPEN_TRAPDOOR = 15756
        const val STORE_LADDER = 15747
        const val CRACK = 15731
        val GUARDS = DttdStoreroom.GUARDS
        val DOORS = intArrayOf(15757, 15758)
        const val CORPSE = 15711
        const val MILL_DWARF = 4316
        val MILL_MEMBERS = intArrayOf(4318, 4320)
        const val PARTS_CRATE = 15695
        const val EMPTY_CRATE = 15704
        const val MILL_TRAPDOOR = 15753
        const val MILL_LADDER = 15746
        const val DRILL = 15713
        const val TUNNEL_BLOCKED = 15751
        const val TUNNEL_MILLSIDE = 15750
        const val TUNNEL_MINESIDE = 15748
        const val DARTOG = 4314
        const val BONE_DOOR = 22945
        val MINES_DOOR: Location = Location.create(3317, 9603, 0)
        val CITY_DOOR_INSIDE: Location = Location.create(2747, 5374, 0)
        const val PICK_ANIM = 2244
        const val SQUEEZE_ANIM = 2589
        const val CRACK_ANIM = 4192 // dttd_player_through_crack

        /** The doors from the mines into Dorgesh-Kaan (The Lost Tribe's handler asks here first). */
        @JvmStatic fun cityDoor(player: Player): Boolean {
            if (!isQuestComplete(player, Quests.DEATH_TO_THE_DORGESHUUN)) {
                if (stage(player) in DeathToTheDorgeshuun.TOUR..DeathToTheDorgeshuun.STOREROOM && DttdZanik.following(player)) {
                    openDialogue(player, DttdObjectTalk(player.username, "city_shut"), findLocalNPC(player, 2074) ?: NPC(2074, player.location))
                    return true
                }
                return false
            }
            sendMessage(player, "You go through the door.")
            teleport(player, CITY_DOOR_INSIDE)
            return true
        }
    }
}

/** Tears for Zanik: the Tears of Guthix cave, with Zanik's bowl, until twenty are collected. */
object DttdTears {
    fun start(player: Player) {
        setVb(player, VB_COLLECTING_TEARS, 1)
        TearsOfGuthixMinigame.startGame(player)
        setAttribute(player, TearsOfGuthixMinigame.attributeTicksRemaining, 1000)
    }

    /** The minigame's tick (TearsOfGuthixMinigame asks): true when this collection is Zanik's and is done. */
    @JvmStatic fun collected(player: Player): Boolean {
        if (vb(player, VB_COLLECTING_TEARS) != 1) return false
        if (getAttribute(player, TearsOfGuthixMinigame.attributeTearsCollected, 0) < 20) return false
        setVb(player, VB_COLLECTING_TEARS, 0)
        removeAttribute(player, TearsOfGuthixMinigame.attributeTicksRemaining)
        removeAttribute(player, TearsOfGuthixMinigame.attributeTearsCollected)
        removeAttribute(player, TearsOfGuthixMinigame.attributeIsCollecting)
        if (player.interfaceManager.singleTab?.id == 4) player.interfaceManager.closeSingleTab()
        player.interfaceManager.restoreTabs()
        removeItem(player, Item(4704), Container.EQUIPMENT)
        player.appearance.setAnimations()
        player.appearance.sync()
        DttdCutscenes.revival(player)
        return true
    }
}

/** Juna and the quest (her own listener asks here first). */
object DttdJuna {
    @JvmStatic fun talk(player: Player): Boolean {
        val label = when (stage(player)) {
            ZANIK_DEAD -> if (inInventory(player, ZANIK_BODY)) "juna_body" else null
            TEARS -> "juna_again"
            else -> null
        } ?: return false
        openDialogue(player, DttdTalk(player.username, label), NPC(DttdCutscenes.JUNA))
        return true
    }
}

/** Lines tied to objects and to the people by them. */
class DttdObjectTalk(val n: String, val start: String) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> loadLabel(player, start) }
        label("no_thieving")
            line("You need a thieving level of 23 in order to pick the lock of that trapdoor.")
            npc(ChatAnim.OLD_NORMAL, Z, "Can't you open it?")
            player(ChatAnim.SAD, "No, I'm not good enough at thieving.")
            npc(ChatAnim.OLD_NORMAL, Z, "I'm not much good at thieving either, I'm afraid. You'd better get some practice.")
        label("no_agility")
            line("You need an agility level of 23 to squeeze through that crack.")
            npc(ChatAnim.OLD_NORMAL, Z, "Can't you get through?")
            player(ChatAnim.SAD, "No, I'm not agile enough.")
            npc(ChatAnim.OLD_NORMAL, Z, "I don't think I could get through either. You'd better get some agility training done.")
        label("corpse")
            exec { player, _ -> if (stage(player) != ZANIK_DEAD || vb(player, VB_CORPSE) != 1) loadLabel(player, "nothing") }
            player(ChatAnim.WORRIED, "Zanik? Are you okay?")
            player(ChatAnim.PANICKED, "Zanik!")
            line("Zanik is not breathing...")
            item(Item(ZANIK_BODY), "But you notice that the mark on her forehead is glowing brightly.")
            player(ChatAnim.THINKING, "Juna told Zanik that when the mark glowed again she should go to see her.")
            player(ChatAnim.SAD, "Perhaps I should take Zanik's body to Juna. I can't leave her here anyway!")
            exec { player, _ -> if (freeSlots(player) < 1) loadLabel(player, "corpse_full") else { animate(player, Animation(827)); playAudio(player, Sounds.PICK_UP_ZANIKS_BODY_1092) } }
            item(Item(ZANIK_BODY), "You pick up Zanik's body.")
            exec { player, _ -> addItem(player, ZANIK_BODY); setVb(player, VB_CORPSE, 0) }
        label("corpse_full")
            player(ChatAnim.SAD, "But I'll have to free up an inventory slot first.")
        label("nothing")
            exec { player, _ -> sendMessage(player, "Nothing interesting happens.") }
        label("parts")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Those must be the parts for the machine they're going to use to flood my city!")
            player(ChatAnim.THINKING, "Hey... if I carried one of these crates I could slip downstairs and stop them!")
            npc(ChatAnim.OLD_PLAIN_EVIL, Z, "Don't you dare go down there without me, $n! Find some way to get us both down there so I can face Sigmund myself!")
        label("empty")
            npc(ChatAnim.OLD_SNEAKY, Z, "Are you thinking what I'm thinking, $n?")
            options(DialogueOption("empty_what", "I don't know, what are you thinking?"), DialogueOption("empty_doubt", "I doubt it."))
        label("empty_what")
            npc(ChatAnim.OLD_SNEAKY, Z, "I could hide in one of those crates, and then you could carry me downstairs as if you were carrying some of the machinery.")
            options(DialogueOption("empty_good", "Good idea.", skipPlayer = true), DialogueOption("empty_not_now", "Not now."))
        label("empty_good")
            exec { player, _ -> if (DeathToTheDorgeshuun.handsFull(player)) loadLabel(player, "empty_hands") else DttdObjectTalk.intoCrate(player) }
        label("empty_hands")
            npc(ChatAnim.OLD_NORMAL, Z, "You ought to free both your hands so you can carry the crate. I'm afraid I might be heavy!")
        label("empty_not_now")
            exec { _, _ -> }
        label("empty_doubt")
            exec { _, _ -> }
        label("no_disguise")
            npc(ChatAnim.ANNOYED, "Where do you think you're going? Only people helping assemble the machine are allowed down there!")
        label("no_goblins")
            npc(ChatAnim.ANGRY, "Hey! No goblins allowed down there!")
        label("empty_handed")
            npc(ChatAnim.ANNOYED, "Hey! What do you think you're doing going down there empty-handed? Get a crate and carry it down!")
        label("city_shut")
            npc(ChatAnim.OLD_NORMAL, "Surface-dweller! You may not pass through that door!")
            npc(ChatAnim.OLD_SAD, Z, "I'm sorry, $n. I'd like to show you around the city, but the council has decided not to let any surface-dwellers in yet.")
        // Dartog: no transcript of his lines is held locally; these are written to his job in the 2009 wiki
        label("dartog")
            npc(ChatAnim.OLD_HAPPY, "Hello, surface-dweller! I keep watch over the tunnel that Sigmund dug. I can lead you through the caves if you like.")
            goto("dartog_menu")
        label("dartog_menu")
            options(
                DialogueOption("dartog_mines", "Take me to the Dorgeshuun mines."),
                DialogueOption("dartog_cellar", "Take me to the Lumbridge castle cellar."),
                DialogueOption("dartog_no", "No thanks.")
            )
        label("dartog_mines")
            exec { player, _ -> teleport(player, Location.create(3313, 9613, 0)) }
        label("dartog_cellar")
            exec { player, _ -> teleport(player, Location.create(3232, 9610, 0)) }
        label("dartog_no")
            exec { _, _ -> }
    }

    companion object {
        /** Zanik climbs into the crate and you pick it up. */
        fun intoCrate(player: Player) {
            val zanik = DttdZanik.current(player) ?: return
            val at = EMPTY_CRATES.sortedBy { it.getDistance(player.location) }.firstOrNull { getScenery(it)?.id == DttdListeners.EMPTY_CRATE }
            zanik.scripted = true
            player.lock(30)
            if (at != null) {
                replaceScenery(getScenery(at)!!, OPEN_CRATE, -1) // the same crate, one she can step into
                forceWalk(zanik, at, "smart")
            }
            core.game.world.GameWorld.Pulser.submit(object : core.game.system.task.Pulse(1) {
                var waited = 0
                var t = 0
                override fun pulse(): Boolean {
                    if (!player.isActive) { shut(); return true }
                    if (t == 0 && at != null && zanik.location != at) {
                        if (++waited == 8) zanik.properties.teleportLocation = at
                        return false
                    }
                    when (++t) {
                        1 -> { zanik.transform(DttdZanik.FOLLOWER_CRATE); zanik.faceLocation(zanik.location.transform(0, -1, 0)) }
                        2 -> { visualize(zanik, JUMP_ANIM, LID_GFX); playGlobalAudio(zanik.location, Sounds.ZANIK_GETS_IN_CRATE_1094) }
                        7 -> { // she is in and the lid is on
                            shut()
                            player.unlock()
                            DttdZanik.leave(player, toCellar = false)
                            if (!equipSlot(player, ZANIK_CRATE)) addItemOrDrop(player, ZANIK_CRATE)
                            DttdZanik.watchCrate(player)
                            return true
                        }
                    }
                    return false
                }

                private fun shut() { if (at != null) getScenery(at)?.takeIf { it.id == OPEN_CRATE }?.let { replaceScenery(it, DttdListeners.EMPTY_CRATE, -1) } }
            })
        }

        private const val OPEN_CRATE = 15705 // dttd_machine_crate_open_with_lid_noblockwalk
        private const val JUMP_ANIM = 4204 // dttd_zanik_jump_into_box
        private const val LID_GFX = 693 // dttd_zanik_arm_puts_lid_on_box
        /** The empty crates outside the water mill. */
        private val EMPTY_CRATES = arrayOf(Location.create(3227, 3280, 0), Location.create(3228, 3280, 0), Location.create(3228, 3279, 0), Location.create(3229, 3279, 0))

        private fun equipSlot(player: Player, id: Int): Boolean {
            if (player.equipment[3] != null || player.equipment[5] != null) return false
            player.equipment.replace(Item(id), 3)
            player.appearance.sync()
            return true
        }
    }
}
