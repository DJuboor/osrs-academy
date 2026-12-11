package content.item

import core.api.addItemOrDrop
import core.api.getNext
import core.api.isLast
import core.api.isNextLast
import core.game.node.entity.player.Player
import core.game.node.item.Item

/**
 * Handles equipment degrading
 * @author ceik
 */
class EquipmentDegrader{

    companion object StaticDegrader { //Use a static companion object for lists and registers so they persist across instances
        val itemList = arrayListOf<Int>()
        val setList = arrayListOf<ArrayList<Int>>()
        val itemCharges = hashMapOf<Int, Int>()
        fun register(charges: Int, item: Int){
            itemList.add(item)
            itemCharges.put(item, charges)
        }

        fun registerSet(charges: Int, items: Array<Int>){
            setList.add(ArrayList(items.map { item -> item.also { register(charges, item) } }))
        }
    }



    var p: Player? = null

    fun Int.canDegrade(): Boolean { //extension function that checks if an item can degrade
        return itemList.contains(this)
    }

    fun checkArmourDegrades(player: Player?){ //loops the player slots and if the item in that slot is non-null, checks if it can degrade etc
        p = player
        for(slot in 0..12){
            if(slot == 3){
                continue
            }
            player?.equipment?.get(slot)?.let { if(it.id.canDegrade()) it.degrade(slot) }
        }
        player?.let { content.item.tier90.Tier90.wearArmour(it) } // academy: the tier-90 shields and armour
        player?.let { content.area.polypore.PolyporeArmour.wearArmour(it) } // academy: the polypore dungeon's flake armour
    }

    fun checkWeaponDegrades(player: Player?){
        p = player
        player?.equipment?.get(3)?.let { if(it.id.canDegrade()) it.degrade(3) }
        player?.let { content.item.tier90.Tier90.wearWeapons(it) } // academy: the drygores, the off-hand's too
    }

    fun Item.degrade(slot: Int){ //extension function that degrades items
        val set = getDegradableSet(this.id)
        val charges = itemCharges.getOrElse(this.id) {1000}
        if (this.charge > charges)
            charge = charges
        this.charge--
        if(set?.indexOf(this.id) == 0 && !this.name.contains("100")){
            charge = 0
        }
        if(this.charge <= 0) {
            val charges = itemCharges.getOrElse(this.id) { 1000 }
            // academy: the next piece takes the worn one's slot in place. Taking it off and equipping the next piece ran the
            // wear check, so a piece worn without the levels (a minigame bot's kit) vanished at its first degrade
            if (set?.size!! > 2) {
                p?.sendMessage("Your $name has degraded.")
                if (set.isNextLast(this.id)) {
                    p?.equipment?.remove(this)
                    p?.let { addItemOrDrop(it, set.getNext(this.id)) }
                    p?.sendMessage("Your $name has broken.")
                } else {
                    p?.equipment?.replace(Item(set.getNext(this.id), 1, charges), slot)
                }
            } else if (set.size == 2) {
                if(set.isLast(this.id)){
                    p?.equipment?.remove(this)
                    p?.sendMessage("Your $name degrades into dust.")
                } else {
                    p?.sendMessage("Your $name has degraded.")
                    p?.equipment?.replace(Item(set.getNext(this.id), 1, charges), slot)
                }
            }
        }
    }

    private fun getDegradableSet(item: Int): ArrayList<Int>?{ //gets the set of items this item belongs to
        for(set in setList){
            if(set.contains(item))
                return set
        }
        return null
    }
}
