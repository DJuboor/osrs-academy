package content.quest.fairytale

import content.quest.therestlessghost.RestlessGhost
import content.skill.farming.Farmers
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The objects, items and people of Fairytale I and II. Ids are this cache's, read with their varbits: most of the
 * quests' people are stage-switched wrappers (3314-3318 on varp 671, 4431-4436 and 4453-4454 on varp 810), so each
 * talk-to is registered on the wrapper and on the NPC it shows, and dialogues are opened with the shown NPC's head.
 */
class FairytaleListeners : InteractionListener {

    companion object {
        // Fairytale I
        const val TANGLEFOOT = 3313
        val GODFATHERS = intArrayOf(GODFATHER, 4433, 3315)
        val HENCHMEN = intArrayOf(SLIM_LOUIE, FAT_ROCCO, 3316, 3317)
        val NUFFS = intArrayOf(FAIRY_NUFF, 3303, 4431, 4432)
        /** The gap into the Tanglefoot's grove: 11999 (showing 12041) on the Zanaris side, 12004 on the grove side. */
        val GAPS = intArrayOf(11999, 12041, 12004)
        val GROVE_SIDE: Location = Location.create(2396, 4379, 0)
        val ZANARIS_SIDE: Location = Location.create(2400, 4379, 0)
        /** The grave behind Draynor Manor (gravestone 12125 at 3106,3384). */
        val GRAVE = arrayOf(Location.create(3106, 3383, 0), Location.create(3105, 3383, 0), Location.create(3107, 3383, 0),
            Location.create(3106, 3382, 0), Location.create(3105, 3382, 0), Location.create(3107, 3382, 0))

        // Fairytale II
        const val PICKPOCKET_GODFATHER = 4433
        val VERY_WISE = intArrayOf(FAIRY_VERY_WISE, 4435, 4453)
        /** The Queen awake in the hideout (4437 behind 4436 and 4454), and on her throne before Fairytale I (653 behind 3314). */
        val QUEENS = intArrayOf(FAIRY_QUEEN, 4436, 4454, 653, 3314)
        /** The fallen certificate (16315 showing 16224) and the grotto's ransacked furniture (wrappers and shown). */
        val CERTIFICATE_ON_FLOOR = intArrayOf(16315, 16224)
        const val CERTIFICATE_SHELVES = 16217
        val GROTTO_FURNITURE = intArrayOf(16212, 16213, 16214, 16215, 16216, 16217, 16218, 16219, 16220, 16221, 16222, 16223)
        const val RUNE_TEMPLE_SIGN = 16307
        /** The Queen asleep in the hideout: 16316 showing 16305 or 16306. */
        val SLEEPING_QUEEN = intArrayOf(16316, 16305, 16306)
        const val STARFLOWER_BUD = 4451
        const val STARFLOWER = 4452
        const val STARFLOWER_TICKS = 200
        const val GORAK = 4418
        const val COSMIC_BEING = 4419
        const val CO_ORDINATOR = 3302
        const val VIAL = 229
        /** Where Fat Rocco leaves a caught pickpocket: outside the shed in Lumbridge Swamp. */
        val THROWN_OUT: Location = Location.create(3201, 3169, 0)
        private const val FIVE_MINUTES = 5 * 60 * 1000L

        fun inHideout(entity: Entity) = entity.location.x < 2368 && entity.location.y in 4416..4479

        /** Martin has something to show once five minutes have passed, or the player has harvested a crop meanwhile. */
        fun martinReady(player: Player): Boolean {
            val planted = getAttribute(player, FairytaleI.ATTR_MARTIN_PLANTED, 0L)
            if (planted == 0L) return false
            return getAttribute(player, FairytaleI.ATTR_HARVESTED, false) || platform.clock.GameClock.millis() - planted >= FIVE_MINUTES // academy: game clock
        }

        /** Called by the crop harvester: growing something yourself is the other way to satisfy Martin. */
        @JvmStatic fun harvested(player: Player) {
            if (getAttribute(player, FairytaleI.ATTR_MARTIN_PLANTED, 0L) != 0L && !getAttribute(player, FairytaleI.ATTR_HARVESTED, false)) {
                setAttribute(player, FairytaleI.ATTR_HARVESTED, true)
            }
        }

        fun canEnchant(player: Player): Boolean {
            val items = FairytaleI.items(player)
            return items.size == 3 && inInventory(player, Items.SECATEURS_5329) && items.all { inInventory(player, it) }
        }

        /** The ceremony: secateurs and Mortifer's three items become magic secateurs. */
        fun enchant(player: Player): Boolean {
            val stage = FairytaleI.stage(player)
            if (stage < FairytaleI.ENCHANT || stage >= FairytaleI.COMPLETE || !canEnchant(player)) return false
            for (item in FairytaleI.items(player)) removeItem(player, Item(item))
            removeItem(player, Item(Items.SECATEURS_5329))
            addItem(player, Items.MAGIC_SECATEURS_7409)
            FairytaleI.setStage(player, FairytaleI.KILL_TANGLEFOOT)
            return true
        }

        /** True when the Nature Spirit's part in Fairytale I is what the player is here for. */
        fun wantsEnchanting(player: Player): Boolean {
            val stage = FairytaleI.stage(player)
            return stage == FairytaleI.ENCHANT || (stage in FairytaleI.KILL_TANGLEFOOT until FairytaleI.COMPLETE && !FairytaleI.hasMagicSecateurs(player))
        }

        /**
         * Secateurs used on the Nature Spirit (called from Nature Spirit's own listener, which owns that pair):
         * true when Fairytale I handled it.
         */
        @JvmStatic fun secateursOnSpirit(player: Player): Boolean {
            if (!wantsEnchanting(player)) return false
            talkToSpirit(player)
            return true
        }

        fun talkToSpirit(player: Player) {
            if (!RestlessGhost.wearsGhostspeak(player)) {
                sendNPCDialogue(player, NPCs.NATURE_SPIRIT_1051, "Ahhrs Oooohh arhhhhAHhhh.")
                return
            }
            if (FairytaleI.stage(player) == FairytaleI.ENCHANT && FairytaleI.hasMagicSecateurs(player)) {
                // magic secateurs already held are the same secateurs
                FairytaleI.setStage(player, FairytaleI.KILL_TANGLEFOOT)
                sendNPCDialogue(player, NPCs.NATURE_SPIRIT_1051, "You already carry secateurs that I have blessed. They will cut a Tanglefoot as well as any.")
                return
            }
            openDialogue(player, NatureSpiritFairyDialogue(), NPC(NPCs.NATURE_SPIRIT_1051))
        }

        fun dig(player: Player) {
            val stage = FairytaleI.stage(player)
            if (stage < FairytaleI.SEE_MORTIFER || stage >= FairytaleI.ENCHANT || inInventory(player, Items.DRAYNOR_SKULL_7408)) {
                sendMessage(player, "You dig, but find nothing.")
                return
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "You need a free inventory space to take what is buried here.")
                return
            }
            addItem(player, Items.DRAYNOR_SKULL_7408)
            sendItemDialogue(player, Items.DRAYNOR_SKULL_7408, "You dig up a skull from the grave.")
        }

        /** The gap: in from the Zanaris side once the secateurs are enchanted, out from the grove side always. */
        fun squeeze(player: Player) {
            if (player.location.x < 2399) {
                teleport(player, ZANARIS_SIDE)
                return
            }
            val stage = FairytaleI.stage(player)
            if (stage < FairytaleI.KILL_TANGLEFOOT) {
                sendNPCDialogue(player, GATEKEEPER, "Nobody goes in there. The Godfather's orders: there's a Tanglefoot loose in the grove.")
                return
            }
            teleport(player, GROVE_SIDE)
            if (stage == FairytaleI.KILL_TANGLEFOOT) {
                sendNPCDialogue(player, GATEKEEPER, "I've been ordered to let you through, if you want to go. Good luck in there.")
            } else {
                sendNPCDialogue(player, GATEKEEPER, "Careful: there are still some baby Tanglefeet about.")
                if (stage == FairytaleI.GOT_SECATEURS && !inInventory(player, Items.QUEENS_SECATEURS_7410) && !inBank(player, Items.QUEENS_SECATEURS_7410) && freeSlots(player) > 0) {
                    addItem(player, Items.QUEENS_SECATEURS_7410)
                    sendMessage(player, "You find the Fairy Queen's secateurs!")
                }
            }
        }

        fun takeCertificate(player: Player) {
            if (FairytaleII.stage(player) < FairytaleII.STARTED) return
            if (inInventory(player, Items.NUFFS_CERTIFICATE_9025)) {
                sendMessage(player, "You already have Fairy Nuff's certificate.")
                return
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "You find the certificate but can't take it: your inventory is full.")
                return
            }
            addItem(player, Items.NUFFS_CERTIFICATE_9025)
            setVarbit(player, FairytaleII.VB_CERTIFICATE, 2, true)
            sendItemDialogue(player, Items.NUFFS_CERTIFICATE_9025, "You take Fairy Nuff's healing certificate. The grotto has been ransacked, and Nuff and the Queen are gone.")
        }

        fun searchGrotto(player: Player, id: Int) {
            val lostCopy = getVarbit(player, FairytaleII.VB_CERTIFICATE) == 2 && !inInventory(player, Items.NUFFS_CERTIFICATE_9025) && !inBank(player, Items.NUFFS_CERTIFICATE_9025)
            if ((id == CERTIFICATE_SHELVES || id == CERTIFICATE_SHELVES - 1) && lostCopy) {
                if (freeSlots(player) < 1) {
                    sendMessage(player, "You find the certificate but can't take it: your inventory is full.")
                    return
                }
                addItem(player, Items.NUFFS_CERTIFICATE_9025)
                sendMessage(player, "Hidden inside a vial, you find a copy of Fairy Nuff's certificate.")
                return
            }
            sendMessage(player, "You find only glass from a broken vial.")
        }

        fun readSign(player: Player) {
            sendDialogue(player, "The sign is written in fairy symbols. Beneath them someone has scratched, in common letters: Cosmic Rune Altar.")
            if (FairytaleII.stage(player) >= FairytaleII.STARTED) setAttribute(player, FairytaleII.ATTR_SIGN, true)
        }

        /** The healing-symbol puzzle: the certificate's back can be read once the sign's symbols are known. */
        fun studyCertificate(player: Player) {
            if (!getAttribute(player, FairytaleII.ATTR_SIGN, false)) {
                sendDialogue(player, "The back of the certificate is covered in strange marks. You have seen marks like these on the sign by the Cosmic Altar ruins in the south of Zanaris.")
                return
            }
            sendDialogue(player, "Matching the marks to the sign's, you read: The Godfather attacked us. We have fled to safety. If you are loyal to her majesty, find us by using the co-ordinates AIR, DLR, DJQ, AJS.")
            setAttribute(player, FairytaleII.ATTR_STUDIED, true)
            FairytaleII.setStage(player, FairytaleII.DECODED)
        }

        fun pickpocket(player: Player) {
            val stage = FairytaleII.stage(player)
            if (stage < FairytaleII.PICKPOCKET) {
                sendMessage(player, "You have no reason to go through the Godfather's pockets.")
                return
            }
            if (inInventory(player, Items.QUEENS_SECATEURS_9020) || stage >= FairytaleII.GAVE_SECATEURS) {
                sendMessage(player, "You already have the Queen's secateurs. You don't need to risk getting caught in the Godfather's pockets again.")
                return
            }
            if (getStatLevel(player, Skills.THIEVING) < 40) {
                sendMessage(player, "You need a Thieving level of 40 to pick the Godfather's pocket.")
                return
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "You don't have space to carry the secateurs")
                return
            }
            if (RandomFunction.random(100) < 30) {
                sendNPCDialogue(player, GODFATHER, "Hey! Rocco! Teach dis thief a lesson!")
                impact(player, RandomFunction.random(3, 7))
                teleport(player, THROWN_OUT)
                sendMessage(player, "You slowly wake up in an unknown place.")
                return
            }
            addItem(player, Items.QUEENS_SECATEURS_9020)
            sendItemDialogue(player, Items.QUEENS_SECATEURS_9020, "You pick-pocket the Godfather and get the Queen's enchanted secateurs.")
            FairytaleII.setStage(player, FairytaleII.GOT_SECATEURS)
        }

        fun pickStarflower(player: Player, flower: NPC) {
            if (getStatLevel(player, Skills.FARMING) < 49) {
                sendMessage(player, "You need a Farming level of 49 to pick a star flower.")
                return
            }
            if (freeSlots(player) < 1) {
                sendMessage(player, "Your inventory is too full to hold a star flower.")
                return
            }
            addItem(player, Items.STAR_FLOWER_9017)
            sendMessage(player, "You pick the star flower.")
            setAttribute(flower, "fairy2:grown", 0)
            flower.reTransform()
        }

        fun grindClaws(player: Player) {
            if (removeItem(player, Item(Items.GORAK_CLAWS_9016))) {
                addItem(player, Items.GORAK_CLAW_POWDER_9018)
                sendMessage(player, "You grind the gorak claws to a powder.")
            }
        }

        /** One dose of magic essence poured on the sleeping Queen. */
        fun cureQueen(player: Player, potion: Int) {
            val stage = FairytaleII.stage(player)
            if (stage < FairytaleII.MAKE_POTION) {
                sendMessage(player, "Fairy Nuff is nursing the Queen. You should speak to her first.")
                return
            }
            if (stage >= FairytaleII.QUEEN_AWAKE) return
            val doses = FairytaleII.ESSENCE.indexOf(potion)
            if (doses < 0 || !removeItem(player, Item(potion))) return
            addItem(player, if (doses == 0) VIAL else FairytaleII.ESSENCE[doses - 1])
            FairytaleII.setStage(player, FairytaleII.QUEEN_AWAKE)
            sendItemDialogue(player, potion, "You pour the magic essence between the Queen's lips. Her eyes open.")
            runTask(player, 2) { openDialogue(player, QueenHideoutDialogue(), NPC(FAIRY_QUEEN)) }
        }
    }

    override fun defineListeners() {
        on(NPCs.MARTIN_THE_MASTER_GARDENER_3299, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MartinDialogue(), node as NPC)
            return@on true
        }
        on(Farmers.values().map { it.id }.toIntArray(), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.defenderofvarrock.DefenderListeners.answer(player, node as NPC)) return@on true // academy: Defender of Varrock (Treznor)
            if (content.quest.backtomyroots.GarthRoots.answer(player, node as NPC)) return@on true // academy: Back to my Roots' topic with Garth
            if (FairytaleI.stage(player) == FairytaleI.STARTED) DialogueLabeller.open(player, GardenerDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(GODFATHERS, IntType.NPC, "talk-to") { player, _ ->
            openDialogue(player, GodfatherDialogue(), NPC(GODFATHER))
            return@on true
        }
        on(HENCHMEN, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, FAT_ROCCO, "Da Boss is busy. You wanna talk, you talk to him. Now scram!")
            return@on true
        }
        on(NUFFS, IntType.NPC, "talk-to") { player, _ ->
            openDialogue(player, if (inHideout(player)) NuffHideoutDialogue() else NuffGrottoDialogue(), NPC(FAIRY_NUFF))
            return@on true
        }
        on(Items.SYMPTOMS_LIST_7411, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "The Fairy Queen's symptoms, in Fairy Nuff's hand: weak and barely able to fly; a deep sleep that no noise breaks; her glow fading by the hour; no wound that I can find.")
            return@on true
        }
        on(NPCs.ZANDAR_HORFYRE_3308, IntType.NPC, "talk-to") { player, node ->
            if (FairytaleI.stage(player) == FairytaleI.SEE_ZANDAR) DialogueLabeller.open(player, ZandarDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(NPCs.MALIGNIUS_MORTIFER_2713, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.swansong.SwanSongDialogues.answer(player, node as NPC)) return@on true // academy: Swan Song
            val stage = FairytaleI.stage(player)
            if (stage >= FairytaleI.SEE_MORTIFER && stage < FairytaleI.COMPLETE) DialogueLabeller.open(player, MortiferDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        for (tile in GRAVE) onDig(tile) { player -> dig(player) }
        on(NPCs.NATURE_SPIRIT_1051, IntType.NPC, "talk-to") { player, node ->
            if (wantsEnchanting(player)) talkToSpirit(player)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(GAPS, IntType.SCENERY, "squeeze-through") { player, _ ->
            squeeze(player)
            return@on true
        }

        on(CERTIFICATE_ON_FLOOR, IntType.SCENERY, "take") { player, _ ->
            takeCertificate(player)
            return@on true
        }
        on(GROTTO_FURNITURE, IntType.SCENERY, "search") { player, node ->
            searchGrotto(player, node.id)
            return@on true
        }
        on(RUNE_TEMPLE_SIGN, IntType.SCENERY, "read") { player, _ ->
            readSign(player)
            return@on true
        }
        on(Items.NUFFS_CERTIFICATE_9025, IntType.ITEM, "read") { player, _ ->
            sendDialogue(player, "This is to certify that Fairy Nuff is a qualified healer of the fairy folk. The back is covered in strange marks.")
            return@on true
        }
        on(Items.NUFFS_CERTIFICATE_9025, IntType.ITEM, "study") { player, _ ->
            studyCertificate(player)
            return@on true
        }
        on(CO_ORDINATOR, IntType.NPC, "talk-to") { player, node ->
            if (FairytaleII.stage(player) >= FairytaleII.STARTED) DialogueLabeller.open(player, CoordinatorRingsDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(intArrayOf(PICKPOCKET_GODFATHER, 3315), IntType.NPC, "pick-pocket") { player, _ ->
            pickpocket(player)
            return@on true
        }
        on(VERY_WISE, IntType.NPC, "talk-to") { player, _ ->
            openDialogue(player, VeryWiseDialogue(), NPC(FAIRY_VERY_WISE))
            return@on true
        }
        on(QUEENS, IntType.NPC, "talk-to") { player, node ->
            // on her throne, before Fairytale I, she keeps the lines she had
            if (inHideout(player)) openDialogue(player, QueenHideoutDialogue(), NPC(FAIRY_QUEEN))
            else player.dialogueInterpreter.open(653, node)
            return@on true
        }
        on(COSMIC_BEING, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CosmicBeingDialogue(), node as NPC)
            return@on true
        }
        on(STARFLOWER, IntType.NPC, "pick") { player, node ->
            pickStarflower(player, node as NPC)
            return@on true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.GORAK_CLAWS_9016) { player, _, _ ->
            grindClaws(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, FairytaleII.ESSENCE, *SLEEPING_QUEEN) { player, used, _ ->
            cureQueen(player, used.id)
            return@onUseWith true
        }
    }
}

/** The Tanglefoot: nothing but magic secateurs in the hand cuts it, and it leaves the Queen's secateurs. */
class TanglefootBehavior : NPCBehavior(FairytaleListeners.TANGLEFOOT) {
    private fun armed(attacker: Entity) = attacker is Player && inEquipment(attacker, Items.MAGIC_SECATEURS_7409)

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && !armed(attacker)) {
            if (shouldSendMessage) sendMessage(attacker, "Only magic secateurs, wielded, can harm the Tanglefoot.")
            return false
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (!armed(attacker)) state.neutralizeHits()
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (killer !is Player) return
        val stage = FairytaleI.stage(killer)
        if (stage != FairytaleI.KILL_TANGLEFOOT && stage != FairytaleI.GOT_SECATEURS) return
        if (inInventory(killer, Items.QUEENS_SECATEURS_7410) || inBank(killer, Items.QUEENS_SECATEURS_7410)) return
        FairytaleI.setStage(killer, FairytaleI.GOT_SECATEURS)
        produceGroundItem(killer, Items.QUEENS_SECATEURS_7410, 1, self.location)
        sendMessage(killer, "The Tanglefoot drops the Fairy Queen's secateurs.")
    }
}

/** A star flower bud on the Cosmic Being's plane opens after about two minutes and stays open until picked. */
class StarflowerBehavior : NPCBehavior(FairytaleListeners.STARFLOWER_BUD, FairytaleListeners.STARFLOWER) {
    override fun tick(self: NPC): Boolean {
        if (self.id != FairytaleListeners.STARFLOWER_BUD) return true
        val grown = getAttribute(self, "fairy2:grown", 0) + 1
        setAttribute(self, "fairy2:grown", grown)
        if (grown >= FairytaleListeners.STARFLOWER_TICKS) self.transform(FairytaleListeners.STARFLOWER)
        return true
    }
}

/** Goraks on their plane: one that dies to someone making the Queen's potion always leaves its claws. */
class GorakBehavior : NPCBehavior(FairytaleListeners.GORAK) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        if (killer !is Player || FairytaleII.stage(killer) != FairytaleII.MAKE_POTION) return
        if (drops.any { it.id == Items.GORAK_CLAWS_9016 }) return
        if (inInventory(killer, Items.GORAK_CLAWS_9016) || inInventory(killer, Items.GORAK_CLAW_POWDER_9018) || FairytaleII.hasEssence(killer)) return
        drops.add(Item(Items.GORAK_CLAWS_9016))
    }
}
