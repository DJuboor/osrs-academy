package core.game.system.config

import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser

import core.ServerConstants
import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem

import java.io.FileReader

class ClueRewardParser {
    companion object {
        private var osrs = emptyMap<String, WeightBasedTable>()
        private var evens = emptyMap<String, WeightBasedTable>()

        /** academy: the even_clue_odds dial (Express): each reward of a level comes as often as the next, not at OSRS's odds. */
        @JvmStatic val even: Boolean get() = platform.scaling.Preset.dials["even_clue_odds"] == true
        private fun table(name: String) = (if (even) evens else osrs)[name] ?: WeightBasedTable()

        @JvmStatic val easyTable get() = table("easy")
        @JvmStatic val medTable get() = table("medium")
        @JvmStatic val hardTable get() = table("hard")
        @JvmStatic val rareTable get() = table("rare")
        @JvmStatic val discontinuedTable get() = table("discontinued") // academy: the discontinued rares
    }


    val parser = JSONParser()
    var reader: FileReader? = null
    
    fun load() {
        reader = FileReader(ServerConstants.CONFIG_PATH + "clue_rewards.json")

        val rawData = parser.parse(reader) as JSONObject
        fun tables(weight: String) = listOf("easy", "medium", "hard", "rare", "discontinued").associateWith { name ->
            // academy: ClueLevel's rare roll, which the drop dials raise, leads to the last two
            parseClueTable(rawData[name] as JSONArray, if (name == "discontinued") "weight" else weight).also { it.dialled = name != "rare" && name != "discontinued" }
        }
        osrs = tables("weight")
        evens = tables("even") // only the rares have one: the rest are alike
    }

    private fun parseClueTable(data: JSONArray, weight: String) : WeightBasedTable {
        val table = WeightBasedTable()

        for (element in data) {
            val itemData = element as JSONObject

            table.add(WeightedItem(
                itemData["id"].toString().toInt(),
                itemData["minAmount"].toString().toInt(),
                itemData["maxAmount"].toString().toInt(),
                (itemData[weight] ?: 1).toString().toDouble(),
                false
            ))

        }

        return table
    }
}
