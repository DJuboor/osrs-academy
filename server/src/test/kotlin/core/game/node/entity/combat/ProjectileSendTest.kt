package core.game.node.entity.combat

import TestUtils
import core.game.node.entity.Entity
import core.game.node.entity.impl.Projectile
import core.game.world.map.Location
import core.game.world.map.RegionChunk
import core.game.world.map.RegionManager
import core.game.world.update.flag.UpdateFlag
import core.game.world.update.flag.chunk.ProjectileUpdateFlag
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A combat spell keeps one Projectile for everyone who casts it and aims it anew at each cast (CombatSpell.visualize),
 * while its packet is written only when the tick ends: each cast queues the projectile as it was aimed then, so two
 * casts of one spell in one tick each fly from their own caster.
 */
class ProjectileSendTest {
    companion object { init { TestUtils.preTestSetup() } }

    @Suppress("UNCHECKED_CAST")
    private fun queued(at: Location): List<Projectile> {
        val flags = RegionChunk::class.java.getDeclaredField("updateFlags").apply { isAccessible = true }
        return (flags.get(RegionManager.getRegionChunk(at)) as List<UpdateFlag<*>>).filterIsInstance<ProjectileUpdateFlag>().map { it.context }
    }

    @Test fun twoCastsOfOneSpellInOneTickFlyEachFromItsCaster() {
        val strike = Projectile.create(null as Entity?, null, 94, 40, 36, 52, 75, 15, 11) // as WaterSpell keeps it
        TestUtils.getMockPlayer("projfirst").use { first ->
            TestUtils.getMockPlayer("projsecond").use { second ->
                TestUtils.getMockPlayer("projtarget").use { target ->
                    first.location = Location.create(3216, 3216, 0) // one chunk, so both queue on it
                    second.location = Location.create(3219, 3221, 0)
                    target.location = Location.create(3226, 3216, 0)
                    val before = queued(first.location).size
                    strike.transform(first, target as Entity, false, 58, 10).send()
                    strike.transform(second, target as Entity, false, 58, 10).send()
                    val sent = queued(first.location).drop(before)
                    assertEquals(listOf(first.centerLocation, second.centerLocation), sent.map { it.sourceLocation }, "each cast leaves from its own caster")
                    assertEquals(listOf<Any>(first, second), sent.map { it.source })
                    assertEquals(listOf(first, second).map { (58 + it.centerLocation.getDistance(target.location) * 10).toInt() }, sent.map { it.speed }, "each its own flight time")
                }
            }
        }
    }
}
