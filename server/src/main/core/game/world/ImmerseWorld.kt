package core.game.world

import content.bots.*
import core.api.StartupListener
import core.game.node.entity.combat.CombatStyle
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.bots.GeneralBotCreator
import core.game.bots.CombatBotAssembler
import core.game.bots.SkillingBotAssembler
import kotlin.random.Random

@core.api.LiveStartup // academy: bots
class ImmerseWorld : StartupListener {

    override fun startup() {
        if(on) {
            spawnBots()
        }
    }

    companion object {
        var assembler = CombatBotAssembler()
        var skillingBotAssembler = SkillingBotAssembler()

        private fun randomizeLocationInRanges(location: Location, xMin: Int, xMax: Int, yMin: Int, yMax: Int): Location {
            val newX = location.x + Random.nextInt(xMin, xMax)
            val newY = location.y + Random.nextInt(yMin, yMax)
            return Location(newX, newY, 0)
        }

        /** academy: runs [block] on the tick thread after about [ms] of game time (a java.util.Timer ran it on its own thread). */
        private fun later(ms: Long, block: () -> Unit) {
            core.api.submitWorldPulse(object : core.game.system.task.Pulse((ms / core.ServerConstants.TICK_MS.coerceAtLeast(1)).toInt().coerceAtLeast(1)) {
                override fun pulse(): Boolean { block(); return true }
            })
        }

        fun spawnBots()
        {
            if(GameWorld.settings!!.enable_bots)
            {
                later(0) { // academy: on the tick thread: a bot joins the player list and the regions the tick reads
                    immerseSeersAndCatherby()
                    immerseLumbridgeDraynor()
                    immerseVarrock()
                    immerseWilderness()
                    immerseFishingGuild()
                    immerseAdventurer()
					immerseFalador()
                    // immerseSlayer()
                    immerseGE()
                }
            }
        }

        /** academy: whether this world has the scripted bots. */
        val on: Boolean get() = GameWorld.settings?.let { it.enable_bots && it.max_adv_bots > 0 } == true

        fun immerseAdventurer() = expect((GameWorld.settings?.max_adv_bots ?: 50) + 1)

        /** academy: adventurers still to log in. */
        var toCome = 0
            private set
        private var expected = Any()

        /** academy: [n] adventurers log in over the next minutes, and none of those expected before (platform.bots.Along: they came along). */
        fun expect(n: Int) {
            val these = Any()
            expected = these
            toCome = n
            repeat(n) {
                val random = Random.nextInt(20000, 400000).toLong()
                later(random) { if (expected === these) { toCome--; spawn_adventurers() } }
            }
        }

        fun spawn_adventurers() {
            val lumbridge = Location.create(3221, 3219, 0)
            val tiers = listOf<CombatBotAssembler.Tier>(CombatBotAssembler.Tier.LOW, CombatBotAssembler.Tier.MED)
            if (Random.nextBoolean()) {
                GeneralBotCreator(
                    Adventurer(CombatStyle.MELEE),
                    assembler.MeleeAdventurer(tiers.random(), randomizeLocationInRanges(lumbridge,-1,1,-1,1))
                )
            } else {
                GeneralBotCreator(
                    Adventurer(CombatStyle.RANGE),
                    assembler.RangeAdventurer(tiers.random(), randomizeLocationInRanges(lumbridge,-1,1,-1,1))
                )
            }
        }

        fun immerseFishingGuild() {
            val fishingGuild = Location.create(2604, 3421, 0)
            for (i in (0..4)) {
                GeneralBotCreator(SharkCatcher(), fishingGuild)
            }
        }

        fun immerseSeersAndCatherby() {
            GeneralBotCreator(
                SeersMagicTrees(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.AVERAGE, Location.create(2702, 3397, 0))
            )
            GeneralBotCreator(
                SeersFlax(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(2738, 3444, 0))
            )
            GeneralBotCreator(
                FletchingBankstander(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.AVERAGE, Location.create(2722, 3493, 0))
            )
            GeneralBotCreator(
                GlassBlowingBankstander(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.AVERAGE, Location.create(2807, 3441, 0))
            )
            GeneralBotCreator(LobsterCatcher(), Location.create(2805, 3435, 0))
        }

        fun immerseLumbridgeDraynor() {
            GeneralBotCreator(
                CowKiller(),
                assembler.produce(
                    CombatBotAssembler.Type.RANGE,
                    CombatBotAssembler.Tier.MED,
                    Location.create(3261, 3269, 0)
                )
            )
            GeneralBotCreator(
                CowKiller(),
                assembler.produce(
                    CombatBotAssembler.Type.MELEE,
                    CombatBotAssembler.Tier.LOW,
                    Location.create(3261, 3269, 0)
                )
            )
            GeneralBotCreator(
                CowKiller(),
                assembler.produce(
                    CombatBotAssembler.Type.MELEE,
                    CombatBotAssembler.Tier.MED,
                    Location.create(3257, 3267, 0)
                )
            )
            GeneralBotCreator(
                ManThiever(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3235, 3213, 0))
            )
            GeneralBotCreator(
                FarmerThiever(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3094, 3243, 0))
            )
            GeneralBotCreator(
                FarmerThiever(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3094, 3243, 0))
            )
            GeneralBotCreator(
                DraynorWillows(),
                skillingBotAssembler.produce(
                    SkillingBotAssembler.Wealth.values().random(),
                    Location.create(3094, 3245, 0)
                )
            )
            GeneralBotCreator(
                DraynorWillows(),
                skillingBotAssembler.produce(
                    SkillingBotAssembler.Wealth.values().random(),
                    Location.create(3094, 3245, 0)
                )
            )
            GeneralBotCreator(
                DraynorWillows(),
                skillingBotAssembler.produce(
                    SkillingBotAssembler.Wealth.values().random(),
                    Location.create(3094, 3245, 0)
                )
            )
            GeneralBotCreator(
                DraynorFisher(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3094, 3245, 0)) // academy: 3095, 3246 is behind the booths: the three fishers never left it
            )
            GeneralBotCreator(
                DraynorFisher(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3094, 3245, 0)) // academy: 3095, 3246 is behind the booths: the three fishers never left it
            )
            GeneralBotCreator(
                DraynorFisher(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3094, 3245, 0)) // academy: 3095, 3246 is behind the booths: the three fishers never left it
            )
        }

        fun immerseVarrock() {
            val WestBankIdlerBorders = ZoneBorders(3184, 3435, 3187, 3444)
            GeneralBotCreator(
                GlassBlowingBankstander(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.RICH, Location.create(3189, 3435, 0))
            )
            GeneralBotCreator(
                FletchingBankstander(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.AVERAGE, Location.create(3189, 3439, 0))
            )
            GeneralBotCreator(
                Idler(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.RICH, WestBankIdlerBorders.randomLoc)
            )
            GeneralBotCreator(
                GlassBlowingBankstander(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3256, 3420, 0))
            )
            GeneralBotCreator(
                VarrockEssenceMiner(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3253, 3420, 0))
            )
            GeneralBotCreator(
                VarrockSmither(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.RICH, Location.create(3189, 3436, 0))
            )
            GeneralBotCreator(
                NonBankingMiner(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3182, 3374, 0))
            )
        }

        fun immerseWilderness() {
            val wilderness = Location.create(3092, 3493, 0)

            repeat(6) {
                GeneralBotCreator (
                    GreenDragonKiller(CombatStyle.MELEE),
                    assembler.assembleMeleeDragonBot(CombatBotAssembler.Tier.MED, wilderness)
                )
            }
        }

        fun immerseFalador() {
            GeneralBotCreator(
                CoalMiner(),
                skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, Location.create(3037, 9737, 0))
            )
			GeneralBotCreator(
				CannonballSmelter(),
				skillingBotAssembler.produce(SkillingBotAssembler.Wealth.AVERAGE, Location.create(3013, 3356, 0))
			)
        }

        fun immerseSlayer() {
            GeneralBotCreator(
                GenericSlayerBot(),
                assembler.produce(
                    CombatBotAssembler.Type.MELEE,
                    CombatBotAssembler.Tier.HIGH,
                    Location.create(2673, 3635, 0)
                )
            )
        }

        private fun immerseGE() {
            spawnDoubleMoneyBot(false)
        }

        fun spawnDoubleMoneyBot(delay: Boolean) {
            if (GameWorld.settings?.enable_doubling_money_scammers != true) return
            val random: Long = (10_000..7_200_000).random().toLong()
            later(if (delay) random else 0) {
                GeneralBotCreator (
                    DoublingMoney(),
                    skillingBotAssembler.produce(SkillingBotAssembler.Wealth.POOR, DoublingMoney.startingLocs.random())
                )
            }
        }
    }
}
