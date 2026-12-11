package platform.rl

/**
 * Roles in a team minigame (the roles players take in those games, each with
 * the kit it usually uses):
 * a game's role table (each role's name, its kit and what it does), the team mixes its rosters are drawn from, and the
 * role token a seat's row carries (a one-hot over the table). A game's table is named in [TABLES] by its space.
 * env_reset's `roles` (one per player, a role of its task's table or null) puts each seat in its role, and its kit with
 * it where `kits` names none; the token goes into the game's own entry. research/rl/kernel's roles.rs reads the tables as the
 * golden tests write them and draws rosters from the mixes (the kernel's own option: the engine takes rosters as given).
 */
object Roles {
    class Role(val name: String, val kit: Duel.Build, val doc: String)
    /** A team mix: its name, its weight among its table's mixes and each role's share of a team, in the table's order. */
    class Mix(val name: String, val weight: Int, val shares: List<Double>)
    class Table(val space: String, val roles: List<Role>, val mixes: List<Mix>) {
        init { require(mixes.all { it.shares.size == roles.size }) { "$space: a mix's shares are one a role" } }
        fun index(name: String?) = roles.indexOfFirst { it.name == name }
        /** The role token: a one-hot over the table, all 0 for none (-1). */
        fun token(role: Int): List<Double> = List(roles.size) { if (it == role) 1.0 else 0.0 }
        fun columns() = roles.map { "role_${it.name}" }
        fun doc() = "the seat's role (one-hot: ${roles.joinToString { it.name }}; all 0 for none)"
    }

    /** Every game's table, by its space (Castle Wars', Stealing Creation's). */
    val TABLES: List<Table> by lazy { listOf(Castle.ROLES, Sc.ROLES) }
    fun table(task: Episodes.Task) = TABLES.firstOrNull { it.space == task.space }
    /** A role's kit by its name (Duel.kit's lookup: env_reset's kits may name one). */
    fun kit(name: String): Duel.Build? = TABLES.flatMap { it.roles }.firstOrNull { it.kit.name == name }?.kit

    /** A table as the golden data writes it for the kernel: each role (its index, name and kit's name), each mix. */
    fun lines(t: Table): String = t.roles.withIndex().joinToString("") { (k, r) -> "role $k ${r.name} ${r.kit.name}\n" } +
        t.mixes.joinToString("") { m -> "mix ${m.name} ${m.weight} ${m.shares.joinToString(" ")}\n" }
}
