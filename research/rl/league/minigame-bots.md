# Minigame bot upgrades

**Draft for the game server.** The Bench panel and example opponents already use the tactics below. The game still runs its existing scripted bots and configured RL policies. The first live changes should go into the [minigame scripts](../../../server/src/main/platform/bots/minigames) so they work in ordinary matches and when an RL seat misses a tick.

## Castle Wars

Start with a standard runner, a defender and a supply runner. Assign additional jobs as players join. Count humans already doing a job before assigning a bot. A quiet guard should change jobs after a crossing goes uncontested.

| Situation | Change in the game | How to check it |
| --- | --- | --- |
| A runner meets a barricade | In `CwBrains.breakThrough`, try an explosive, light it, or commit to hacking. Keep the attack running until the obstacle falls, someone interrupts it or the runner must heal. Try a different approach after repeated failures. | Block the main and side entrances. Test with and without explosives. Check progress beyond the obstruction. |
| An enemy carrier falls | In `CwCalls`, give the closest available teammate the pickup. Have the next two cut off the returner. Clear the call on pickup, return or loss of sight. | Kill the carrier by the rocks. Watch both the flag and the escort for the next ten ticks. |
| Attackers stack at a bridge | In `CwBrains`, have exposed allies step in different legal directions when a mage is in range. Leave the carrier, a frozen bot and a bot actively clearing a barricade alone. | Compare adjacent allies and multiple hits per barrage, with captures and flag attempts alongside them. |
| The middle is undefended | Send a ranger to the wall stairs and a second ranged or magic player onto the island ramp. Leave the post when the enemy takes the flag or traffic dries up. | Check the firing tile, line of sight and a return trip down each stair. The walkways use bridge heights on logical ground. |
| An assault stalls | Keep one runner on the castle-to-castle tunnel route. Rotate others through an island ladder and the stepping stones. Take a pickaxe or explosives for rockfalls. | Count entrances, exits, fights and flags carried out. A high underground tick count alone can mean a bot got stuck. |
| A player respawns | Clear old targets in the safe room. Restock bandages and a way through barriers, then leave. Give a utility player the catapult when there is a target, and repair or sabotage it when appropriate. | Force a death with opponents outside the room. Check that supplies leave the table and the next combat click happens outside. |

Use `Gear.kt` and the bot profile to restrict upgrades to affordable, wieldable sets. Keep cheaper weapons relevant for lower levels. The max Bench loadout has rune and Zaryte crossbows, all three Drygore pairs, a whip, an Armadyl godsword and Ancient Magic. The other brackets retain their own level and cash limits.

## Stealing Creation

1. In `ScBrains.builder`, reserve four matching pieces, pick an unclaimed ring by a productive deposit and set a deadline for the trip. Protect a flank first. Replace lost barriers while sites are still productive. Keep the route between the home kiln and bank open.
2. Give two gatherers opposite edge deposits once they have tools. Send scouts and pickpockets along the same edges. A nearby vulnerable target can interrupt a patrol. A distant call must expire before it pulls every scout into the middle.
3. In `ScCombat`, count arrows and both rune types before taking a fight. If empty, use the store, shape supplies, or return to safety. Keep a staff user from starting an unintended melee fight. On upgrade, transfer the old pieces to teammates and stop retrying a table when its contents have not changed.
4. Exercise both starting colours on different maps. Check visits to both remote corners, deposits followed by withdrawals, class 5 attacks in each style, barriers standing by team, and the time a player spends without moving, gathering, crafting or fighting.

## Other PvP

| Owner | First change | Check |
| --- | --- | --- |
| `Pvp.kt` and `duel/DuelFight.kt` | Protect against the hit landing before reacting to a new weapon. Stay in melee when the target is exposed. Use a freeze to step under or get distance during cooldown. Time a finishing special with energy, reach and the attack timer. | Replay a projectile followed by a melee swap, a low-level kit with no special and a frozen hybrid. |
| `bountyhunter/BountyHunterBots.kt` and Wilderness seats | Break contact to heal, move back into reach, and limit repeated Teleblock attempts while a finish is available. Use movement only when it can interrupt the attack safely. | Log attack opportunities lost to walking, food combinations and specials that actually fire. |
| `fistofguthix/FistOfGuthixBots.kt` | A pressured stone carrier can break sight at a house, recover and return to charge. The hunter can use blood spells during a freeze or finish in melee. | Swap roles on the same map. Compare charges and idle time outside empty houses. |
| `clanwars/ClanWarsBots.kt` and `fightpits/FightPitsBots.kt` | Let a called target expire. Recheck distance and prayer on a new focus before spending energy. Spread against visible barrage threats. | Check balanced and uneven teams, and rotate every starting seat in the pit. |

## Rollout and review

Start in an isolated world with scripted teams and repeat with a human carrier or gatherer. Use only observations available to the bot and its teammates. Preserve slower reactions for less experienced profiles. Keep the existing fallback in `platform/rl/Seats.kt` and test a missed tick, a lost connection and a match reset. Team calls and pending actions must end with the match. Enable each game independently after replay review.

The practice comparison uses public kits and seeds. From `research/rl`, run `RUN_PRACTICE_ROSTERS=1 python -m pytest tests/test_practice_rosters.py` with a release kernel. It checks both sides for each distinct kit or team budget and every Fight Pit seat. This checks bot execution, roster acceptance, game completion and rating calculations. A live match still needs separate review.
