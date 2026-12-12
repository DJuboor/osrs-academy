package core.game.system.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ObjectOverrideParserTest {
    @Test fun aDirectionIsTheRotationTheMapDrawsForThatSide() {
        // a wall's side of its tile: west 0, north 1, east 2, south 3, as every packet sends them (rotation & 3)
        assertEquals(listOf(0, 1, 2, 3), listOf("w", "n", "e", "s").map { ObjectOverrideParser.rotation(it) })
        // a corner's: north-west 0, north-east 1, south-east 2, south-west 3; no direction is north
        assertEquals(listOf(0, 1, 2, 3, 1), listOf("nw", "ne", "se", "sw", "n").map { ObjectOverrideParser.rotation(it) })
    }
}
