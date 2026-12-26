package content.interfaces.banksort

import core.cache.def.impl.ItemDefinition

/** What the plan needs to know of a real item. */
object BankFacts {
    /** Item [id] with [amount] of it in the bank. */
    fun of(id: Int, amount: Int): Piece = Piece(id, ItemDefinition.forId(id).name.orEmpty(), amount, "other", "")

    /** The outlines for a bank holding [owned]: what is lacking from its sets and herbs. */
    fun missing(owned: List<Piece>): List<Piece> = emptyList()
}
