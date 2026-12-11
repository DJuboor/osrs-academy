package academy.cache

/**
 * December 2009's extreme potions and super prayer from 575 (content.skill.herblore.Extremes): 530's own vials (models
 * 2789, 2697, 2384, 2621), recoloured as 575 has them, (4) to (1). Objs 16500-16523; no new model.
 */
private val EXTREME_IDS = Rs575Ids(objs = 16500..16523)

val EXTREMES_575: List<Rs575Port> = listOf("Extreme attack", "Extreme strength", "Extreme defence", "Extreme magic", "Extreme ranging", "Super prayer")
    .flatMapIndexed { p, name -> (0..3).map { d -> Rs575Obj(15308 + 4 * p + d, EXTREME_IDS, id = 16500 + 4 * p + d, note = "$name (${4 - d})") } }
