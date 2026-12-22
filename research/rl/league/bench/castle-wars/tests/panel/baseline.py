# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The castle-wars baseline, held at 1000: a clan's team of twenty, each seat a role, playing on what its client shows
and what its team calls out.

The roles, by the order a team's Bots are made (ROLES): two gate keepers, two guards, two flank runners, two
tunnellers, seven attackers, two healers and three hunters.

- Keepers take a barricade and an explosive potion from the supply room and hold the gate: the foot of the stair up to
  the top floor, where the standard stands. One sets its barricade there, and no one climbs past it; both then hold two
  tiles off it (a barrage cast on a defender beside it would hit it too). When the team's own carrier is at the gate and
  no enemy waits by it, a keeper drops its potion there, which blows the barricade up; the carrier climbs, the other
  keeper sets the gate again, and a keeper short of either restocks. Guards hold the floor below the top, kept off the
  barricade; hunters and healers hold it with them until the first barricade is up.
- Flank runners go round by the river's stepping stones (Saradomin's the south-west crossing, Zamorak's the north-east)
  to the enemy castle's side door, pick its lock and go in by it, the way no one holds.
- Tunnellers take a pickaxe and an explosive potion, go down their own castle's trapdoor, mine the rocks at the tunnel
  mouths (a potion where the pickaxe is gone) and climb into the enemy's castle by its ladder. One standing by a cave
  wall that sees an enemy on that wall's mouth brings the wall down on it. Two of the attackers go down with them; a seat
  shut in below leaves by the nearest ladder it can reach.
- Attackers take an explosive potion and go in by the front door (opened where it is shut), blowing up, burning or
  hacking down the barricades in their way, and fight round their carrier on its way home.
- Healers bandage hurt teammates beside them and go with the attack.
- Hunters watch the wall and the island ramps before redeploying. One attacker works its castle's catapult and mends
  it, and a third runner goes round with the flank.

Every seat takes the standard act whenever it opens (take the enemy's, capture at its own stand, pick one up), prays
against the style that hits it, eats, drinks and uses its bandages, restocks bandages in batches in the respawn room, and
fights the enemy its team has called (a carrier first, then one hitting it, then the most hurt) with a style its focus
is not protecting; a caster barrages where its spell would hit several. A team shares what its seats see (TEAMS): its
carrier, the enemy's carrier, its calls, the gate. A carrier comes home by the tunnels, down the enemy's trapdoor, where
no rocks it cannot clear shut that way, else over the field; its escorts keep by it and off its tile. While its own
standard is away the guards, hunters, healers and the attackers not escorting a carrier go after it, where they see it
or where the team last saw it, and keep by the teammate who brings it home.

Barricades stop its own team's steps too, so the team keeps a note of every one standing (survey) and each seat plans its
walks round them (plan). One keeper keeps the castle's up: a leaf of the door, the stair's foot (its own seats climb the
ladder beside it), the corridor above. The gate's own floor is narrowed with more, and the keeper there steps at each
now and then to know it still stands. Every seat carries one with a potion or a tinderbox: it sets it at the bridges, by
the enemy's door and in the tunnels as it passes, and behind it as enemies come, wherever its own side still gets by
(keeps_open). One that shuts a seat in is lit, blown up or hacked down. A defender short of a potion or a tinderbox
fetches one from its castle's table or floor.

Defenders walk rounds between fights (beat) and one in the attack and one hunter take turns on the ramparts, two
hunters on the island. Its team for each bracket (roster) leaves every pack room for the
standard and the supply room's items. The ways it walks by its own steps (to the stones' bank, the side
door, the trapdoors and through the tunnels) are on the arena's ground, held below as each tile's open steps."""
import base64
import collections
import heapq
import zlib

SLOTS, SLOT = 49, 19  # the entry's player slots and each one's columns
TEAM = 20
STYLES = ((1, "mage", 1), (2, None, 0), (3, "melee", 1))
PROTECTS = {1: "protect_magic", 2: "protect_missiles", 3: "protect_melee"}
WORN = {1: "weapon_magic", 2: "weapon_ranged", 3: "weapon_melee"}
PRAY = {0: 3, 1: 2, 2: 1}  # an incoming weapon style (melee, ranged, magic) -> the prayer head's protection
ROLES = ("keeper",) * 2 + ("guard",) * 2 + ("flank",) * 2 + ("tunneller",) * 2 + ("attacker",) * 7 + ("healer",) * 2 + ("hunter",) * 3
DIRS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))  # walk 1-8, a step each (a walk takes two)
# The wall stairs and the island ramps reach raised walkways on logical ground (bridge tiles).
WALL_UP = ((2417, 3077), (2382, 3130))
WALL_DOWN = ((2417, 3075), (2382, 3132))
WALL_POST = ((2421, 3088), (2378, 3119))
WALL_BEATS = (((2421, 3088), (2415, 3091), (2414, 3081), (2415, 3075)), ((2378, 3119), (2384, 3116), (2385, 3126), (2384, 3132)))  # a watch's round of the ramparts
ISLAND_POST = ((2403, 3100), (2396, 3107))
HATCH = ((2399, 3099), (2400, 3108))
HATCH_AT = ((2399, 3100), (2400, 3107))
ISLAND_LADDER = ((2399, 3579), (2400, 3588))
ISLAND_AT = ((2399, 3578), (2400, 3589))
MID = (2400, 3104)  # the field's middle, the entry's origin
UNDER = 480  # a tunnel tile's y in the map below: the entry's (under the field) + 480
# each team's tiles (Saradomin's, Zamorak's): its large doors, the side door, the gate (the foot of the stair up to the
# top floor, floor 2), its trapdoor down to the tunnels (floor 0) and the ladder up from them, the crossing its flank
# runners take
DOORS = ((2426, 3088), (2373, 3119))  # each castle's large doors, the leaf a click opens first
SIDE_OUT = (((2414, 3073), 3), ((2386, 3134), 7))  # outside each castle's side door, and the walk in through it
AWAY = (2, 6)  # the way off each gate, towards the stair up from the floor below
GATE = ((2425, 3077), (2374, 3130))
TRAPDOOR = ((2430, 3082), (2369, 3125))
LADDER = ((2430, 3562), (2369, 3605))  # the tunnels' ladders up into each castle (map tiles)
# where a seat stands to climb each: the trapdoors' and the ladders' tiles beside them
TRAP_AT = ((2430, 3083), (2369, 3126))
LADDER_AT = ((2430, 3563), (2369, 3604))
CROSSING = (((2378, 3083), 1), ((2418, 3126), 5))  # the near bank and the walk off the far end
MOUTHS = ((2391, 3581), (2401, 3574), (2409, 3583), (2400, 3592))  # each mouth's rocks (2 by 2 from the tile), map tiles
WALLS = ((2390, 3580), (2390, 3583), (2393, 3580), (2393, 3583), (2399, 3591), (2399, 3594), (2400, 3573), (2400, 3576),
         (2402, 3591), (2402, 3594), (2403, 3573), (2403, 3576), (2408, 3582), (2408, 3585), (2411, 3582), (2411, 3585))
WALL_MOUTH = (0, 0, 0, 0, 3, 3, 1, 1, 3, 3, 1, 1, 2, 2, 2, 2)  # the mouth each cave wall brings down

# The arena's ground (castlewars_data.txt): for each tile of x 2360-2439 and of y 3064-3143 (the ground floor) then
# 3552-3615 (the tunnels, their mouths' rocks cleared), the steps it may take (bit k: DIRS[k]), as the engine's clip flags
# allow a step.
X0, X1 = 2360, 2440
FLOOR = 128  # floor z's tile (x, y) is the map's (x, y + 128 z)
YS = list(range(3064, 3144)) + [y + FLOOR * z for z in (1, 2, 3) for y in range(3072, 3136)] + list(range(3552, 3616))
YI = {y: i for i, y in enumerate(YS)}
GROUND = zlib.decompress(base64.b64decode("eNrtnLuK40gXgCWwqdSCXpzI6FVs0NJpBw2beOlXkKFhkjJ6NgWmYgc/jho9g4LGkfDWOXWXquRZ2T8zK7tgxpf2pfvTudc5lUdRHkUkjZ7rLmuTLLdRVH0+SdxrsTJFGX2u+6yq4cK5fnK4zwLL+cr/zZ4o7rJqyjWePgX0XutSZlldZk//fi+esNqmeJK4F8+28dIkWXiBNMfJyzxZZql4Hb9JRwexZLUg+nNHf0YC6+VX8zxfaCCMukjRbc4Xa7XwULwlz/mL9if+iqb5ZBeKgdeoiI2Kb2vHawmpKclWycsNcR++f8zbuBgYb34IqbrkSfU99ZgJniTbbpJjUzCEmwPPy0igiicdn6fBheXvz2/gyf+CS/6vWa6OTbNbfujfex284JpnZUuo4LmICP96/tfHS+7M+NoiT+7cbuFZZjUdG0Sf+dfvk/ebeJbZtm/y0mGWhfj2q5LEND9b98+CJyCsOcD9C39k9B1eMwrGj9T5unHXhN0sn+3Z/foDCJI/9iGapZLtETwpvo+hUQW0jL4CVqPvI3kijNt4cvtZNbvk7QaeVVNUju2L30E122b30pfNr6KrHs7jeBHiidpcd3jS5ewLACIGW9/H8eQwbuUpbTfZ3tNXQ94I7uG1I6Lkq+d0mPOLzzq3SPzSW4Zn/Feqed6u7/y9BxlGjLefwgjRO+IkKnfsOtpD4XMB1pJOify96Atoh2cJwkqFuRI8b9d3/t416FvTjM8r8N3NXfMSJnNH+Iv3hsw8eYvCPIUoY5xCwCgQ6dFij4BSbUhRQ/cnLlbf3Grx9XYbz1KE8/NfH49Hfoky4uc3KZqnMKRQTwacBKVvERBQit4c4nmkR6vPnHysIEmKZrfxbL/h6u3ff6s6rJQodL50SNltnoddskxB4xFnbV2LvoAa+yl4RuucO8UIHetN8VJTrEFfi41PlX61gAIOZvQ9jwZ55vK+wamNLwvxbAuRDWUY/4qo96Z46Tddmicxfi4QQWieWwn/oHGGBbTEaJPxNBuU/SxiJQhsz1JiJ8kTHJKpLPjV3TxdrpLjJ7p4gRPqH0pAAzEThZdS26NW38UUeepE2yrU+NXdSC0IY24l7NROnqqmRxRy7DkXyR9W9W4WQaVpejy1RBlvNH8bVnf077lb/7DDVyQKMmvV7WjuGtdyy6V7mjwtlzQknpYVYNKrMKXrmQjY7Uuk0wTJE8J/1jZ6FTyxmiJPHpV3eAa8kfU0cPmUPCmUVFAM7fyq4rq9Ou2XmbKvn/KKWBX8j2n6d0wGWyv6ZPSKukfgjHLDM5di6CSsFVSNK51gb16imAeKOhzAp6fI8yDKaEabydcV7y4sguIpVJ/5Cj1wBSoluZulVXSaME/k0u5MkhEQT8eqWjxlsHXpCaj8pAouF/xAGc/zRd2ZLk8arCKZ2rLl9EEic38y5LMQoi6m0gUdWbFJ8nzlWuhouJcncYqEEI97edoCOsMgPjURmagHcVFWd+g04/lOAdDLk/W2Zb08NVCC7puSukxDSdNE7eeVqrFPPJHXNlQ+xp/W3EbuTnvIiVyg2og+Mk9Sd8Wz0vGnT0ChmiT0fQb7kHbdiVopxMPy9PUv+PVdVv44TvL3guv7RyqBOlt1Mh54CJ4ENj/SUGakc6phnhQtBI/noeyEF4g9qP0UCYy7H98r3x2LQZ6cZfw/nnBypAAUW5SY28+EBvQBeOp80Ip8/OWmAZ64qwE/3CcLhnX5Xj+TSFWnz/NgCmyDOOPkfYjnfhHFx+a8T5JjET0yz1y3HamGER/OLL0qn9BaeSqzFQd76vGE+v75IXi+mjYZSJyylXfz0M6P7IDS8AQTmpzg0cwjn/KJSfMkmVP/KbOvodYJo+92QKl6Fc/SsbfcKfGwqcsTO8WnzRNb6ZrGbdq8XkfpBJRWvISOXe5rQjJQuZ8seiAmy5PUXTEb7KNOFsPxJ4TwsH3Jw6ZCfTbruaMJ89TljkqJ6NW29CGeCHQNYroW28Tua8up50dOSf4nu/xFHVo6I8spyYLSj0zsH3Fy4rPY4+RHbvUI22uHcep4ibopPzONDVUD+l59a5/ma72b7H4xvVqx88dLyhnpCrHVZi/13Vyn88Pw7Gg3u96wG8iPAKWZW+h8Tg/oRHn2NjTZzzRAh+vzGmj3c7qdOBPl2cN3lac3XhI+6UcqW4dlWz5xin+uiE6TZ3+/3bvj4dZE+/rObcaccwbHrkp+jGLYbhf/HKDT5Nmn593x6G6ug3yi+9b9SPG7HRe1Yv/o3Cn+OXnSJPuX+lttngYR6IE3I0oqXoJw3Zofhqdm1kaR6QezRNQCOs1+2o5z98wdRTLJ0R0i+sEsOpxN1gPbIrmcPrDGRjr1abPVOcl+2o5yE+90E7s4PFX/J/9vXRmVh5zojZkJmU5PbRo5NQJRKZkaz6436jcugEqjV8n0gDFT/bT4DFH6jtvEIZ7dkQX4nkMRTY2nK57EM3xH6lbFjWoARPFkZrYAcGFdvg7ylEDF0BdetnU0R481IZ7O3iWpPYUQoNRpCVf9n3ra76DGNYgYLGwbf4ONsqCqQEBEq+OE1H3bN5O+SElPgQgrKPsV4SwQVPWciF5jOZvJAiLKbShKuBpxnsPGM78o8+SF4IwC+a+fmeOqu49ndRYzRGrTHHV+k2A8vxYS+l3ksvfwCs/ux+f69s8T4P6oL3RaPHvqPrM7j6z9IimffC2zj2zL4CQO6a7xBIpBE9rluUneKllAnRJP7hx61nM9xDOXQs05ilFsueN5DvJ0gYqZ+3ihztyYsXGn1ZDs1pOD/i88vXMy8Unz5KG+GFtIpeF9lTtxcrS92i2u6burAKJLT00zwIEN48STibM0yl8O1I4+nY5uOwKQW0riIBmc25S5JM4yiKOVkOd2vQnzVD1LkceCahUYeRoTBinVb2AsLHkggWMfyNZp3sRfffeHmN9U+g5bw0weYIM8S3eQw5iLrj5vlqnDcxySnBvyZcrG8yTpfSILi2fAdMUn6jRvbiMrXlL63u5OlMkDbC6BeJ4GwoddkvyheXaPfPlZnrk6+2csh/I+kYXmSVbHgCeodksrWlKnpgmeB7m5WfCIkv81RRSzIM9SbnV6zgzNVfxPo3EGNP8zWda38DzcKbKQ9ipMM5JZ0Lds8Wh3EH5CU5Px7+IQONHDHOYpnZFzfIuKIapCnZ3GxsqnPDtt5Mov7C48D1gTSo5Xo5S1BOvOdAt9tw+Bk/FnGKentjqLIn1oxkie4lC88UcD4vvvwHPtMvo3Ed9W5e9NgWeBbGBTKbKqd/3lx2kqAU0RH4txOGAd/7PnkWbZoPkmgfM/O5V/9bKPLHrwdaX9jgVS9+q7EBxXC1UZEI7u4XmqgfawAzNNTUbbhRUmtTs0w/k/PE8qfVEqN5I9Gg67xauFX3qdIbknz8h0cMrmp8rMYasbymjgVCxlK6B6jXL+5FlayopliHiBYK0bznMdKl7ojjt5uMPTH13sg33LlIeQs6oprBuewdFrOS6TdqN+8nQPogVJBHu61TdrFowAbJ5Szh+d5z/1gDhW"))
STAND = ((2429, 3074), (2370, 3133))  # each standard's stand, on the top floor
OUTSIDE = ((2426, 3089), (2373, 3118))  # the tile a go leaves each castle by, and beside it the same way's other leaf
LEAF = {(2426, 3088): (2427, 3088), (2373, 3119): (2372, 3119), (2426, 3089): (2427, 3089), (2373, 3118): (2372, 3118)}
ACROSS = tuple({a: b for x in xs for a, b in (((x, y), (x, y + 1)), ((x, y + 1), (x, y)))} for xs, y in (((2426, 2427), 3088), ((2372, 2373), 3118)))
# where a go climbs each castle's flag stairs, by the floor it leaves: up, then down
UP = (((2419, 3077), (2427, 3081 + 128), (2425, 3077 + 256)), ((2380, 3130), (2372, 3126 + 128), (2374, 3130 + 256)))
DOWN = ((None, (2420, 3080 + 128), (2430, 3080 + 256), (2426, 3074 + 384)), (None, (2379, 3127 + 128), (2369, 3127 + 256), (2373, 3133 + 384)))
CELLAR = ((2421, 3073), (2378, 3134))  # the ladder up beside the flag stair, and where a seat stands to climb it
CELLAR_AT = ((2420, 3073), (2379, 3134))
BY_CATAPULT = ((2411, 3090), (2384, 3114))  # beside each
CATAPULTS = ((2413, 3088), (2384, 3117))
# where a team's barricades go (map tiles): the foot of its ground stair (its own seats climb the ladder beside it) and
# one leaf of its door, the corridor of the floor above; one leaf outside the enemy's door; the near bridge and its end of
# the tunnels, a tile of each lane, so its own seats weave between them where a go runs into them
HOME = (((2419, 3077), (2426, 3088), (2424, 3081 + 128), (2426, 3082 + 128)), ((2380, 3130), (2373, 3119), (2375, 3126 + 128), (2373, 3125 + 128)))
AWAY_SPOTS = (((2373, 3118), (2410, 3103), (2408, 3104), (2426, 3561), (2421, 3562)), ((2426, 3089), (2389, 3104), (2391, 3103), (2371, 3598), (2374, 3590)))
# the tiles beside each gate that narrow it to one way in, which one potion dropped there still opens for a carrier
NARROW = (((2424, 3077 + 256), (2424, 3078 + 256)), ((2375, 3130 + 256), (2375, 3129 + 256), (2373, 3129 + 256)))
BEATS = (((2426, 3085), (2418, 3084), (2419, 3074), (2424, 3082), (2429, 3083)), ((2373, 3122), (2381, 3123), (2380, 3133), (2375, 3125), (2370, 3124)))  # a defender's round of the courtyard
TOP_BEATS = (((2430, 3078 + 256), (2424, 3073 + 256), (2425, 3079 + 256), (2430, 3074 + 256)), ((2369, 3129 + 256), (2375, 3134 + 256), (2374, 3128 + 256), (2369, 3133 + 256)))
CENTRE = ((2400, 3104), (2406, 3103), (2411, 3104), (2404, 3104), (2395, 3103), (2389, 3104), (2394, 3104))  # a hunter's round of the middle
STRIDES = {}  # each walk's two tiles
SEARCH = (4, 6, 0, 2, 5, 7, 3, 1)  # the order the game's search tries the steps in
DIST = {}  # each goal's distance field (tile -> steps), made once


def opens(x, y):
    if X0 <= x < X1 and y in YI:
        return GROUND[(x - X0) * len(YS) + YI[y]]
    return 0


def dist(goal, shut=()):
    """Every tile's steps to [goal], the map's own walk, round the mouths [shut] whose rocks stand."""
    d = DIST.get((goal, shut))
    if d is None:
        if len(DIST) > 500:
            DIST.clear()
        rocks = {(x, y) for k in shut for x in (MOUTHS[k][0], MOUTHS[k][0] + 1) for y in (MOUTHS[k][1], MOUTHS[k][1] + 1)}
        d = {goal: 0}
        q = collections.deque([goal])
        while q:
            c = q.popleft()
            n0 = d[c] + 1
            for k, (dx, dy) in enumerate(DIRS):
                n = (c[0] - dx, c[1] - dy)
                if n not in d and n not in rocks and opens(*n) >> k & 1:
                    d[n] = n0
                    q.append(n)
        DIST[(goal, shut)] = d
    return d


def strides(at, k):
    """The two tiles a walk in direction [k] from [at] crosses in its tick, as the game's search takes it: to the tile two
    along, or where that is shut to the open tile nearest it; () where it goes nowhere. Worked out once each."""
    got = STRIDES.get((at, k))
    if got is not None:
        return got
    dx, dy = DIRS[k]
    mid = (at[0] + dx, at[1] + dy)
    tx, ty = at[0] + 2 * dx, at[1] + 2 * dy
    if opens(*at) >> k & 1 and opens(*mid) >> k & 1:
        got = STRIDES[(at, k)] = (mid, (tx, ty))
        return got
    came, q, end = {at: (None, 0)}, collections.deque([at]), None
    while q:
        c = q.popleft()
        if c == (tx, ty):
            end = c
            break
        if came[c][1] >= 14:
            continue
        for d in SEARCH:
            n = (c[0] + DIRS[d][0], c[1] + DIRS[d][1])
            if n not in came and opens(*c) >> d & 1:
                came[n] = (c, came[c][1] + 1)
                q.append(n)
    if end is None and opens(tx, ty):
        end = at  # the long way round: no step along
    elif end is None:
        off = lambda n: sum((t - v if v < t else v - t + 1) ** 2 for v, t in zip(n, (tx, ty)))  # noqa: E731
        end = min(came, key=lambda n: (off(n), came[n][1], n))
    way = []
    while end != at:
        way.append(end)
        end = came[end][0]
    got = STRIDES[(at, k)] = tuple(way[::-1][:2])
    return got


def kit(stats, *sets, food, combo, pots, runes="", ammo="0x0", boosts=""):
    """A loadout text: its levels, its gear [sets] (the first worn), its supplies; [runes] puts it on the Ancient book."""
    return (f"stats={','.join(map(str, stats))};sets={'/'.join(','.join(map(str, x)) for x in sets)};items=;food=385x{food};"
            f"combo=3144x{combo};pots={','.join(map(str, pots))};boosts={boosts};eagle={int(ammo != '0x0' and stats[5] >= 44)};"
            f"mystic={int(bool(runes) and stats[5] >= 45)};smite=0;ammo={ammo};runes=0;book={'ancient' if runes else 'modern'};"
            f"quests=;more_runes={runes}")


def roster(gold, levels):
    """A team in seat order (ROLES), no two seats of a role dressed alike: casters on the gate, among the guards and in the
    attack, their off-hands and robes their own; crossbows, bows and thrown weapons on the high ground and with the
    runners, who wear what carries a standard home; blades, axes and spears as engineer, escorts and healers. Every pack
    keeps room for the standard's hands and the supply tables."""
    dagger, maul = (5698,), (4153,)
    if (gold, levels) == (5_000_000, 3500):
        def mage(off, top, legs, gloves, boots, hp=50):
            return kit((50, 20, 1, hp, 1, 1, 94), (4675, 1727, top, legs, gloves, boots, off, 2550), food=12, combo=3, pots=(0, 0, 0, 0, 2, 1), runes="560x180,565x135,555x140,566x18")

        def bow(weapon, off, body, legs, gloves, boots, shots, defence=20, ranged=61, hp=58):
            return kit((1, defence, 1, hp, ranged, 1, 1), (weapon, body, legs, gloves, boots, 1712, 2550) + off, food=13, combo=4, pots=(0, 0, 0, 2, 1, 1), ammo=shots)

        def runner(weapon, off, body, legs, boots, shots):
            return kit((1, 20, 1, 46, 46, 37, 1), (weapon, body, legs, boots, off, 1712, 2550), food=12, combo=4, pots=(0, 0, 2, 0, 2, 0), ammo=shots)

        def blade(weapon, off, body, legs, boots, *more, strength=50):
            return kit((60, 40, strength, 43, 1, 1, 1), (weapon, body, legs, boots, 1725, 7460, 2550) + off, *more, food=10, combo=3, pots=(1, 0, 0, 0, 1, 0))
        return [mage(9731, 4101, 4103, 4105, 4107),
                blade(4587, (8850,), 10551, 1079, 4131, dagger),
                mage(4156, 7399, 7398, 4095, 4097),
                bow(9185, (1540,), 10954, 2495, 2489, 10958, "9243x300", defence=25),
                runner(9183, 1191, 1133, 1099, 6145, "9242x200"), runner(868, 1181, 10822, 10824, 3105, "868x120"),
                runner(9183, 1171, 1121, 1099, 3791, "9242x200"), runner(9183, 2890, 10822, 1099, 6143, "9241x200"),
                bow(861, (), 1133, 2495, 2487, 3105, "892x300"),
                blade(1305, (1201,), 1127, 1093, 3105, dagger),
                mage(2890, 4091, 4093, 4095, 4097),
                bow(9185, (1181,), 1133, 2495, 1065, 3105, "9242x200"),
                mage(1540, 4111, 4113, 4115, 4117),
                blade(4587, (1185,), 1113, 1079, 4131, maul),
                mage(9731, 7399, 4103, 4115, 4107),
                blade(1249, (), 6129, 6130, 4131, dagger),
                bow(9185, (1199,), 6322, 6324, 6330, 6328, "9242x200", defence=30, hp=54),
                bow(861, (), 6322, 2495, 2489, 6328, "892x300", defence=30, hp=54),
                bow(9185, (1195,), 1133, 2495, 2489, 6145, "9243x300"),
                bow(9185, (1540,), 10954, 2493, 2487, 10958, "9243x300", defence=25)]
    if (gold, levels) == (40_000_000, 6500):
        runes = "560x320,565x270,555x270,566x28"

        def mage(staff, off, top, legs, gloves, boots, ring, neck=1712, stats=(50, 70, 1, 92, 1, 45, 94)):
            return kit(stats, (staff, top, legs, gloves, boots, ring, neck) + off, food=10, combo=3, pots=(0, 0, 1, 0, 2, 2), runes=runes)

        def hybrid(off, top, legs, body, chaps, boots, shield):
            return kit((50, 41, 1, 70, 70, 45, 94), (4675, top, legs, 1712, 7462, boots, off, 2550), (9185, body, chaps, 1712, 7462, boots, shield, 2550),
                       food=8, combo=3, pots=(0, 0, 1, 1, 0, 1), runes=runes, ammo="9243x400")

        def bow(weapon, off, body, legs, gloves, boots, shots, stats=(1, 60, 1, 92, 75, 45, 1)):
            return kit(stats, (weapon, body, legs, gloves, boots, 1712, 2550) + off, food=11, combo=4, pots=(0, 0, 1, 2, 2, 2), ammo=shots)

        def blade(weapon, off, body, legs, boots, spec, neck=1712, ring=2550, defence=70):
            return kit((70, defence, 70, 74, 1, 45, 1), (weapon, body, legs, boots, neck, 7462, ring) + off, spec, food=11, combo=3, pots=(1, 0, 0, 0, 2, 1), boosts="14,15")
        return [mage(4675, (6889,), 4712, 4714, 7462, 4097, 6731),
                blade(4151, (14670,), 10551, 4087, 11732, dagger),
                mage(4675, (13736,), 4712, 4714, 6922, 6920, 6731, stats=(50, 70, 1, 92, 1, 60, 94)),
                bow(4734, (), 4736, 4738, 7462, 6328, "4740x600", stats=(1, 70, 1, 92, 80, 45, 1)),
                bow(9185, (1187,), 2503, 2497, 7462, 11732, "9243x500"), bow(868, (3488,), 10378, 10380, 10376, 4131, "868x400"),
                bow(9185, (6524,), 10386, 10388, 7462, 11732, "9243x500"), bow(9185, (1201,), 10370, 10372, 7462, 4131, "9243x500"),
                hybrid(9731, 4101, 4103, 2503, 2497, 4107, 1201),
                blade(4718, (), 4720, 4722, 11732, dagger, neck=1725),
                mage(4710, (), 4712, 4714, 7462, 6920, 6731, stats=(70, 70, 1, 85, 1, 45, 94)),
                bow(11235, (), 2503, 2497, 2491, 6328, "11212x120"),
                hybrid(2890, 4111, 4113, 10378, 10380, 4117, 2675),
                blade(4151, (3122,), 4749, 4751, 4131, maul),
                mage(4675, (13734,), 6916, 6924, 6922, 4097, 2550, stats=(50, 41, 1, 92, 1, 55, 94)),
                blade(11716, (), 4728, 4730, 11732, dagger),
                mage(4675, (4156,), 14497, 14501, 7462, 2579, 6731, stats=(50, 41, 1, 92, 1, 45, 94)),
                bow(861, (), 10370, 2497, 2491, 4131, "892x600"),
                hybrid(13734, 7399, 7398, 2503, 10388, 4097, 1185).replace("50,41,1,70,70,45,94", "50,41,1,70,70,55,94"),
                bow(9185, (2659,), 2503, 10380, 7462, 6328, "9243x500")]
    if (gold, levels) == (200_000_000, 10000):
        runes = "560x510,565x430,555x350,566x60"

        def mage(staff, off, top, legs, gloves, boots, ring, bow=9185, body=2503, chaps=2497, shield=()):
            worn = (7462, 1712, boots, ring)
            return kit((78, 85, 1, 99, 70, 65, 99), (staff, top, legs, gloves, *worn[1:]) + off, (bow, body, chaps, *worn) + shield, food=8, combo=3,
                       pots=(0, 0, 1, 1, 1, 1), runes=runes, ammo="9243x540" if bow == 9185 else "4740x600")

        def blend(staff, off, top, legs, weapon, hand, spec):
            robes = (top, legs, 7462, 1712, 11732, 6731)
            return kit((78, 85, 83, 96, 1, 60, 99), (staff, *robes) + off, (weapon, *robes) + hand, spec, food=7, combo=3, pots=(1, 1, 1, 0, 0, 1), runes=runes, boosts="14,15")

        def bow(weapon, off, body, legs, boots, shots, gloves=7462):
            return kit((1, 99, 1, 99, 99, 77, 99), (weapon, body, legs, 1712, gloves, boots, 2550) + off, food=11, combo=3, pots=(0, 0, 1, 1, 2, 2), ammo=shots)

        def blade(weapon, off, body, legs, boots, spec, neck=6585, ring=6737):
            return kit((99, 99, 99, 99, 1, 92, 40), (weapon, body, legs, neck, 7462, boots, ring) + off, spec, food=10, combo=3, pots=(1, 1, 1, 0, 2, 1), boosts="26")
        return [blend(4675, (13736,), 20990, 20986, 4151, (14670,), dagger),
                blade(13899, (14671,), 13887, 13893, 11732, dagger),
                blend(4710, (), 4712, 4714, 11716, (), dagger),
                bow(9185, (13736,), 13870, 13873, 6328, "9244x500"),
                bow(9185, (2659,), 13870, 13873, 11732, "9244x500"), bow(13879, (1187,), 13870, 13873, 11728, "13879x120"),
                bow(9185, (2675,), 4736, 4738, 11732, "9244x500"), bow(9185, (11283,), 10370, 10372, 4131, "9244x500", gloves=10368),
                mage(13867, (6889,), 13858, 13861, 6922, 6920, 6731, shield=(1187,)),
                blade(4151, (6524,), 11724, 11726, 11728, maul, neck=1712, ring=6735),
                mage(4675, (9731,), 20990, 20986, 7462, 6920, 6731, bow=4734, body=4736, chaps=4738, shield=()),
                bow(11235, (), 10386, 10388, 6328, "11212x250"),
                mage(4675, (2890,), 4712, 4714, 7462, 4097, 2550, body=10378, chaps=10380, shield=(1201,)),
                blade(4718, (), 4720, 4722, 11732, dagger, neck=1712, ring=6735),
                blend(4675, (13734,), 4712, 4714, 4151, (14671,), maul),
                blade(13902, (1187,), 13884, 13890, 11732, dagger),
                mage(13867, (13736,), 6916, 6924, 6922, 2579, 6731, body=10386, chaps=10388, shield=(6524,)),
                bow(4734, (), 4736, 4738, 11732, "4740x700"),
                mage(4710, (), 20990, 20986, 7462, 6920, 6731, body=10370, chaps=10372, shield=(3488,)),
                bow(9185, (2667,), 11720, 11722, 11732, "9244x400")]
    if gold is not None:
        return None
    full = (99,) * 7

    def mage(staff, off, top, legs, gloves, boots, neck=6585, ring=6731):
        return kit(full, (staff, top, legs, gloves, boots, neck, ring) + off, food=0, combo=0, pots=(0, 0, 0, 0, 2, 0), runes="560x2000,565x1000,555x3000,566x300")

    def blade(weapon, off, body, legs, boots, *spec, ring=6737):
        return kit(full, (weapon, body, legs, 7462, boots, 6585, ring) + off, *spec, food=0, combo=0, pots=(0, 0, 2, 0, 3, 1), boosts="26")

    def bow(weapon, off, body, legs, gloves, boots, shots="9244x550", ring=6733):
        return kit(full, (weapon, body, legs, gloves, boots, 6585, ring) + off, dagger, food=0, combo=0, pots=(0, 0, 2, 1, 4, 1), ammo=shots)
    return [mage(4675, (13738,), 16010, 16011, 7462, 6920),
            blade(16300, (16303,), 16007, 16008, 11732, dagger, maul),
            mage(13867, (16308,), 20990, 20986, 7462, 6920),
            bow(16012, (16307,), 13870, 13873, 7462, 11732),
            bow(16012, (11283,), 11720, 11722, 16013, 11728), bow(13879, (13742,), 13870, 13873, 16013, 11732, "13879x400"),
            blade(16302, (16305,), 16310, 16311, 11728, maul), blade(13899, (14671,), 13887, 13893, 11732, dagger),
            mage(4675, (13740,), 10338, 10340, 6922, 6920, neck=10344),
            blade(4151, (11283,), 11724, 11726, 11728, (11694,)),
            mage(4710, (), 4712, 4714, 7462, 2579),
            bow(11235, (), 10330, 10332, 10336, 2577, "11212x400"),
            mage(13867, (13744,), 13858, 13861, 6922, 6920),
            blade(11694, (), 13884, 13890, 11728, dagger, ring=6735),
            mage(4675, (6889,), 20990, 20986, 7462, 4097),
            blade(19753, (), 4720, 4722, 11732, dagger),
            blade(16301, (16304,), 10348, 10346, 11728, (14484,)),
            bow(4212, (), 11720, 11722, 7462, 6328, "0x0"),
            bow(9185, (13742,), 4736, 4738, 7462, 4131),
            mage(4675, (16308,), 16010, 16011, 6922, 6920)]


def cheb(a, b):
    return max(abs(a[0] - b[0]), abs(a[1] - b[1]))


TEAMS = {}  # what each team's seats share: TEAMS[made // 20]


class Bot:
    made = 0

    def team(self, gold, levels, seats):
        """Its side for a bracket. Leave room for the bandage table and ground-floor supplies."""
        if seats != 20:
            return None
        return roster(gold, levels)

    def __init__(self):
        self.packed = 0  # until when its pack has no room for the supply room's
        self.trail, self.settle = [], 0  # where its last ticks stood; until when it leaves an errand that rocks it
        self.k = 0
        self.role = ROLES[0]
        self.deeds = collections.Counter()
        self.t = 0
        self.arms, self.blood = (False, False, False), False  # what the kit attacks with: ice barrage, a bow, a blade; blood barrage
        self.was = None
        self.rubble = ()
        self.strode, self.shut, self.slots, self.side, self.fl = None, {}, (), 0, 0
        self.squad = dict(calls={}, gate=False, carrier=None, foe_carrier=None, back=None, bars={}, foe_bars={}, claims={}, seen={}, spark=0)
        self.life()

    def life(self):
        """What a seat starts each life with: its plan from the respawn room."""
        self.stage = "stock"
        self.engage_until = -1
        self.last_me, self.last_walk = None, None
        self.stuck = self.tried = self.winded = 0
        self.route = (None, {})
        self.last = None
        self.mining = None
        self.hack_until = self.shut_at = self.idle = 0
        self.last_tile = None
        self.supplied = False
        self.stock_ticks = self.home_ticks = 0
        self.post_until = self.next_spread = self.post_ticks = self.post_again = 0
        self.post = "approach"
        self.island_route = False

    # ---- the view ----

    def read(self, view):
        cw = view.castlewars
        if not hasattr(Bot, "IX"):
            names = list(cw)
            Bot.IX = {n: i for i, n in enumerate(names)}
            Bot.P0 = Bot.IX["p0_present"]
        a = cw.array
        ix = Bot.IX
        self.cw, self.a, self.s, self.o, self.mask, self.view = cw, a, view.self, view.opponent, view.mask, view
        self.side = int(a[ix["zamorak"]] > 0.5)
        fl = round(a[ix["floor"]] * 3)
        x, fy = MID[0] + round(a[ix["x"]] * 32), MID[1] + round(a[ix["y"]] * 32)
        self.fl, self.me = fl, (x, fy + UNDER if fl < 0 else fy)
        self.slots = a[Bot.P0:Bot.P0 + SLOTS * SLOT].reshape(SLOTS, SLOT)
        self.shut = {a: b for t, name in ((self.side, "own"), (1 - self.side, "their")) if self.fl == 0 and self.col(f"{name}_doors_open") < 0.5
                     for a, b in ACROSS[t].items()}  # the steps a shut door stops
        self.rubble = {(x + i, y + j) for k in self.sealed() for x, y in (MOUTHS[k],) for i in (0, 1) for j in (0, 1)} if fl < 0 else ()
        kit = view.kit
        self.arms, self.blood = (kit.has_ice_barrage > 0.5, kit.has_ranged_set > 0.5, kit.has_melee_set > 0.5), kit.has_blood_barrage > 0.5

    def sealed(self):
        """The tunnel mouths it cannot pass: their rocks stand and it has nothing to clear them with."""
        return () if self.col("pickaxes") or self.col("explosive_potions") else tuple(k for k in range(4) if self.col(f"rocks_{k}") > 0)

    @property
    def pos(self):
        """Its tile on the map."""
        return self.me[0], self.me[1] + FLOOR * max(self.fl, 0)

    def col(self, name):
        return float(self.a[Bot.IX[name]])

    def at(self, k):
        """Slot k's tile (absolute, on the map's y) and floor."""
        s = self.slots[k]
        fl = self.fl + round(s[5] * 3)
        x, fy = self.me[0] + round(s[3] * 32), (self.me[1] - (UNDER if self.fl < 0 else 0)) + round(s[4] * 32)
        return (x, fy + UNDER if fl < 0 else fy), fl

    def foes(self, reach=99):
        """The enemies in view on its floor within [reach] tiles, not in their death: (slot, distance)."""
        out = []
        for k, s in enumerate(self.slots):
            if s[0] < 0.5:
                break
            if s[1] < 0.5 and abs(s[5]) < 0.01 and s[16] < 0.5 and s[6] < 1 and s[6] * 32 <= reach + 0.01:
                out.append((k, s[6] * 32))
        return out

    # ---- a fight ----

    def step_clear(self, a):
        """A player cannot swing through a target on the same tile. Fan out, then refocus."""
        exits = opens(*self.pos)
        for delta in range(8):
            d = (self.k + self.t + delta) % 8
            if exits & (1 << d) and self.walk(a, d + 1):
                self.engage_until = self.t + 6
                return True
        return False

    def duck(self, a):
        """Hurt with one enemy about, frozen a stride away: it eats standing under that one, where it cannot be swung at,
        until mended."""
        foes = self.foes(12)
        if len(foes) != 1 or self.carrying or self.s.frozen_ticks > 0 or not self.mask["food"][1] and a.get("act") != 2:
            return False
        k, d = foes[0]
        if self.slots[k][17] < 0.5 or self.s.hitpoints > (0.8 if d == 0 else 0.55) * self.s.max_hitpoints:
            return False
        if d:
            x, y = self.at(k)[0]
            step = next((j for j in range(8) if self.lands(self.pos, j) == (x, y + FLOOR * max(self.fl, 0)) and self.mask["walk"][j + 1]), None)
            if step is None:
                return False
            a["walk"] = step + 1
        if self.mask["food"][1]:
            a["food"] = 1
        return True

    def clump(self, slot):
        """The enemies a barrage on [slot] would hit (those within a tile of it), and how many of them are not frozen."""
        sl = self.slots[slot]
        n = free = 0
        for o in self.slots:
            if o[0] < 0.5:
                break
            if o[1] < 0.5 and abs(o[5]) < 0.01 and o[16] < 0.5 and max(abs(o[3] - sl[3]), abs(o[4] - sl[4])) * 32 < 1.5:
                n += 1
                free += o[17] < 0.5
        return n, free

    def attack(self, a, slot):
        """A swing at [slot], made the focus in the same click: a barrage where it would hit several, else the style it
        holds, unless the slot protects against it."""
        if self.at(slot) == (self.me, self.fl) and self.step_clear(a):
            return True
        s, mask = self.s, self.mask
        sl = self.slots[slot]
        focus = sl[2] > 0.5
        if focus:
            open_ = [(att, head, kind) for att, head, kind in STYLES if mask["attack"][att] and (head is None or mask[head][kind])]
        else:
            # the masks are the old focus's: what the kit holds goes out, and the game refuses what cannot
            open_ = [x for x, has in zip(STYLES, self.arms) if has]
        if not open_:
            return False
        if not focus:
            a["target"] = slot + 1
        prot = {1: sl[10], 2: sl[9], 3: sl[8]}  # the slot's protect magic, missiles, melee
        pick = next((x for x in open_ if s[WORN[x[0]]] > 0.5 and prot[x[0]] < 0.5), None)
        distance = sl[6] * 32
        if focus and distance <= 2.5 and prot[3] < 0.5 and mask["attack"][3]:
            special = next((k for k in (6, 3, 2, 5, 4) if k < len(mask["melee"]) and mask["melee"][k]), None)
            if special:
                a["attack"], a["melee"] = 3, special
                return True
        hit, free = self.clump(slot)
        if hit >= 2 and open_[0][0] == 1:
            pick = open_[0]
        elif sl[17] > 0.5 or distance <= 1.5:
            pick = next((x for x in open_ if x[0] == (3 if distance <= 1.5 else 2) and prot[x[0]] < 0.5), pick)
        elif prot[1] < 0.5:
            pick = next((x for x in open_ if x[0] == 1), pick)
        if pick is None:
            free_ = [x for x in open_ if prot[x[0]] < 0.5]
            pick = (free_ or open_)[0]
            if sl[15] > 0.5 or sl[6] * 32 > 1.5:  # a carrier, or one at range: ice barrage first, where it is open
                pick = next((x for x in free_ if x[0] == 1), pick)
        a["attack"] = pick[0]
        if pick[0] == 1:
            # ice while it would freeze someone, else blood, which heals
            blood = mask["mage"][2] if focus else self.blood
            a["mage"] = 2 if blood and not free else 1
        elif pick[1]:
            a[pick[1]] = pick[2]
        return True

    def fight(self, a, reach):
        """Fight the best enemy within [reach] tiles on its floor: its own standard's carrier, the team's call, one
        hitting it, the most hurt; whether it fights."""
        if self.carrying:
            return False
        # One on its own tile cannot be swung at, and a frozen seat cannot step off it: another in reach first.
        foes = self.foes(reach)
        foes = [f for f in foes if f[1]] or (foes if self.s.frozen_ticks <= 0 else ())
        if not foes:
            return False
        calls = self.squad["calls"]
        caster = self.arms[0]
        def score(f):
            k, d = f
            s = self.slots[k]
            v = d * 0.2 + s[7] * 3  # near and hurt
            if s[15] > 0.5:
                v -= 20  # a carrier
            if s[14] > 0.5:
                v -= 1.5  # hitting this seat
            if s[2] > 0.5:
                v -= 0.8  # its focus: keep it
            here, _ = self.at(k)
            if calls.get((here, self.fl), -9) >= self.t - 1:
                v -= 2.5
            if caster:
                v -= 1.5 * min(self.clump(k)[0] - 1, 5)  # a barrage hits everyone within a tile of it
            return v
        k, d = min(foes, key=score)
        here, _ = self.at(k)
        if len(calls) > 200:
            for key in [key for key, t in calls.items() if t < self.t - 1]:
                del calls[key]
        calls[(here, self.fl)] = self.t
        if d == 0 and self.step_clear(a):
            return True
        return self.attack(a, k)

    def keep(self, a):
        """Prayer, food and potions, every tick."""
        s, mask = self.s, self.mask
        styles = [0, 0, 0]
        for k in range(SLOTS):
            sl = self.slots[k]
            if sl[0] < 0.5:
                break
            if sl[1] < 0.5 and sl[14] > 0.5:
                for st in range(3):
                    styles[st] += sl[11 + st]
            elif self.carrying and sl[1] < 0.5 and sl[13] > 0.5 and abs(sl[5]) < 0.01 and sl[6] * 32 <= 10:
                styles[2] += 0.6  # a caster in reach of a carrier freezes it next
        if max(styles) > 0:
            want = PRAY[styles.index(max(styles))]
        elif self.foes(8):
            want = PRAY[max(range(3), key=lambda i: self.slots[self.foes(8)[0][0]][11+i])]
        else:
            want = 0
        if want and mask["prayer"][want]:
            a["prayer"] = want
        elif want == 0 and (s.protect_melee > 0.5 or s.protect_missiles > 0.5 or s.protect_magic > 0.5):
            if mask["prayer"][4]:
                a["prayer"] = 4
        hp = s.hitpoints / max(s.max_hitpoints, 1e-6)
        if hp < 0.95 and self.col("bandages") > 0 and mask["act"][2] and "act" not in a and not self.col("respawn_room"):
            a["act"] = 2
            self.deeds["bandages_used"] += 1
        elif self.t < self.winded and self.col("bandages") > 0 and mask["act"][2] and "act" not in a and not self.col("respawn_room"):
            a["act"] = 2  # out of run: a bandage gives some back
        # a carrier has no swing to lose by eating: it eats early
        if hp < (0.8 if self.carrying else 0.55) and mask["food"][1]:
            a["food"] = 1
            if hp < (0.6 if self.carrying else 0.35) and mask["karambwan"][1]:
                a["karambwan"] = 1
        elif hp < (0.9 if self.carrying else 0.45) and mask["potion"][1]:
            a["potion"] = 1  # a brew
        elif s.prayer < 0.12 and (mask["potion"][6] or mask["potion"][2]):
            a["potion"] = 6 if mask["potion"][6] else 2

    # ---- the way ----

    def go(self, a, goal, shut=()):
        """A walk toward [goal] (a map tile) by the map, round the mouths [shut]; whether it walks."""
        if not self.mask["walk"][1]:
            return False
        w = self.plan(goal, shut)
        if not w and self.barred(2) and self.unblock(a):
            return True
        if w:
            self.stride(a, w)
            return True
        return False

    def stride(self, a, w):
        a["walk"] = w
        if not a.get("act") and not a.get("attack"):
            self.tried, self.strode = w, (self.pos, w)

    def barred(self, reach):
        """Whether a barricade the team knows of stands within [reach] tiles on its floor."""
        x, y = self.pos
        return any(abs(b[0] - x) <= reach and abs(b[1] - y) <= reach for bars in (self.squad["bars"], self.squad["foe_bars"]) for b in bars)

    def lands(self, at, k):
        """Where a walk in direction [k] from [at] ends, the barricades in its way; None where it cannot start."""
        own, foe, to = self.squad["bars"], self.squad["foe_bars"], None
        for n in strides(at, k)[:1 if self.t < self.winded else 2]:
            if n in own or n in foe or n in self.rubble or self.shut and self.shut.get(at) == n:
                break
            at = to = n
        return to

    def plan(self, goal, shut=(), exact=False):
        """The first walk (1-8) of the shortest way to [goal] round every barricade the team knows of: 0 where they shut it.
        The way is kept: the next tile's walk is the same way's, while nothing new stands in it."""
        d = dist(goal, shut)
        if d.get(self.pos) is None:
            return 0
        if self.route[0] == (goal, shut) and self.pos in self.route[1]:
            k, to = self.route[1][self.pos]
            if self.lands(self.pos, k - 1) == to:
                return k
        pace = 1 if self.t < self.winded else 2
        exact = exact or d[self.pos] <= 6
        heap, came, n, near = [(d[self.pos] / pace, 0, 0, self.pos)], {self.pos: None}, 0, None
        end = None
        while heap and n < 260:
            _, g, _, at = heapq.heappop(heap)
            if g and (d[at] == 0 or not exact and g >= 9):
                end = at
                break
            if near is None and g and d[at] <= 1 < d[self.pos]:
                near = at
            for k in range(8):
                to = self.lands(at, k)
                if to is None or to in came or to not in d:
                    continue
                came[to] = (at, k + 1)
                n += 1
                heapq.heappush(heap, (g + 1 + d[to] / pace, g + 1, n, to))
        end = end or near
        if end is None:
            return 0
        way = {}
        while came[end]:
            at, k = came[end]
            way[at] = (k, end)
            end = at
        self.route = ((goal, shut), way)
        return way[self.pos][0]

    def area(self, x, y, z):
        """(castle, floor) of a tile, castle -1 the field."""
        if z > 0:
            return int(x < 2400), z
        if 2414 <= x <= 2431 and 3072 <= y <= 3088:
            return 0, 0
        return (1, 0) if 2368 <= x <= 2385 and 3119 <= y <= 3135 else (-1, 0)

    def leg(self, w):
        """The map tile a go [w] heads for on this floor (the castles' ways, a hop at a time), None where it is no walk."""
        t, z, (x, y) = self.side, self.fl, self.me
        if z < 0 or self.col("respawn_room"):
            return None
        def standard(whose):
            d = [round(self.col(f"{whose}_flag_d{c}") * n) for c, n in (("x", 32), ("y", 32), ("z", 3))]
            return (x + d[0], y + d[1], z + d[2]) if any(d) else None
        if w == 11:
            to = (*STAND[t], 3) if self.col("carrying_theirs") > 0.5 else standard("their") or (*STAND[t], 3)
        elif w == 13:
            to = standard("own") or (*STAND[1 - t], 3)
        else:
            to = {12: (*STAND[t], 3), 14: (*MID, 0), 15: ((2427, 3074, 0), (2372, 3133, 0))[t], 16: (*OUTSIDE[1 - t], 0), 17: (*DOORS[t], 0),
                  18: (*BY_CATAPULT[1 - t if (self.col("explosive_potions") or self.col("tinderboxes")) and not self.col("rocks") and self.k != 11 else t], 0)}.get(w)
        return None if to is None or to[2] < 0 else self.way(to)

    def way(self, to):
        """The next hop on foot to the tile [to] (x, y, floor): itself on this floor of its castle, else the stair or door."""
        t, z, (x, y) = self.side, self.fl, self.me
        here, there = self.area(x, y, z), self.area(*to)
        if here == there:
            return to[0], to[1] + FLOOR * to[2]
        c = here[0]
        if c >= 0:
            if there[0] == c and there[1] > z:
                return UP[c][z]
            if z > 0:
                return DOWN[c][z]
        door = c if c >= 0 else there[0]
        if self.col("own_doors_open" if door == t else "their_doors_open") < 0.5:
            return OUTSIDE[door] if c < 0 and self.pos not in (OUTSIDE[door], LEAF[OUTSIDE[door]]) else None
        goal = OUTSIDE[door] if c >= 0 else DOORS[door]
        return LEAF[goal] if goal in self.squad["bars"] or goal in self.squad["foe_bars"] else goal

    def steer(self, a, w):
        """A go [w] walked by its own steps where the game's own would run into a barricade, or into a pile of its team."""
        if not self.mask["walk"][1]:
            return False
        near = self.barred(12)
        pile = sum(1 for s in self.slots[:19] if s[0] > 0.5 and s[1] > 0.5 and s[6] == 0 and s[16] < 0.5)
        if not near and not pile:
            return False
        goal = self.leg(w)
        if goal is None:
            return False
        t = self.side
        if goal == UP[t][0] and goal in self.squad["bars"]:
            if self.mask["act"][10] and cheb(self.me, CELLAR[t]) <= 1:
                a["act"] = 10
                return True
            goal = CELLAR_AT[t]
        d = dist(goal)
        here = d.get(self.pos)
        if not here:
            return False
        if near:
            if here == 1 and goal in LEAF.values():
                s = next((k + 1 for k in range(8) if goal in strides(self.pos, k)[:1]), 0) or self.plan(goal, exact=True)
                if s:
                    self.stride(a, s)  # by the door's other leaf: the game's own go would try the shut one
                    return True
            if here == 1 and self.idle >= 2 and self.fl < 2:
                self.squad["bars"].setdefault(goal, [self.t, True])  # the step is refused: a barricade it had lost count of
            if here == 1 and self.adjacent(goal) and goal not in self.squad["bars"] and goal not in self.squad["foe_bars"]:
                return False
            s = self.plan(goal)
            if s:
                self.stride(a, s)
                return True
            return self.barred(1) and self.unblock(a)
        if here > 4:
            # a pile walks on by different lanes, each as near as the straight one
            ways = [(to, k) for k in range(8) if (to := self.lands(self.pos, k)) and d.get(to, 9999) <= here - 1]
            if len(ways) > 1:
                a["walk"] = ways[(self.k + self.t // 5) % len(ways)][1] + 1
                return True
        return False

    def adjacent(self, goal):
        return any(opens(*self.pos) >> k & 1 and (self.pos[0] + dx, self.pos[1] + dy) == goal for k, (dx, dy) in enumerate(DIRS))

    def blow(self, a):
        """A potion dropped where it stands: every barricade within a tile goes."""
        a["act"] = 16
        for b in [b for b in self.squad["bars"] if cheb(b, self.pos) <= 1]:
            del self.squad["bars"][b]
        off = self.gate_off()
        if off is not None and off <= 1:
            self.squad["gate"] = False

    def unblock(self, a):
        """Shut in by barricades: the enemy's brought down, its own blown up with a potion dropped beside it."""
        if self.col("barricade_near") and self.breach(a):
            return True
        own = [b for b in self.squad["bars"] if cheb(b, self.pos) <= 1]
        if own and self.col("explosive_potions") and self.mask["act"][16] and self.s.hitpoints * 99 > 30:
            self.blow(a)
            return True
        return False

    # ---- the barricades ----

    def survey(self):
        """The team's note of the barricades standing: its own by who set them, the enemy's as each view shows its nearest."""
        own, foe, t = self.squad["bars"], self.squad["foe_bars"], self.t
        x, y = self.pos
        dx, dy = round(self.col("barricade_dx") * 32), round(self.col("barricade_dy") * 32)
        reach = max(abs(dx), abs(dy)) or 15
        for b in [b for b in foe if cheb(b, self.pos) < reach]:
            del foe[b]
        if dx or dy:
            foe[(x + dx, y + dy)] = t
        near = [b for b in own if cheb(b, self.pos) <= 14]
        if near:
            theirs = {(x + round(s[3] * 32), y + round(s[4] * 32)) for s in self.slots if s[0] > 0.5 and s[1] < 0.5 and abs(s[5]) < 0.01}
            for b in near:
                if b == self.pos != self.was and b != UP[self.side][0] or b in theirs and own[b][1]:
                    del own[b]  # it has walked onto it, or an enemy has: it is gone (a climb down lands on the stair's foot all the same)
                elif b not in theirs:
                    own[b][1] = True
        self.was = self.pos
        x, y = GATE[self.side]
        self.squad["gate"] = (x, y + 2 * FLOOR) in own
        for b in [b for b in own if own[b][0] < t - 1500]:
            del own[b]
        if len(own) >= 10 and self.col("barricades") and self.mask["act"][9] and self.fl >= 0:
            del own[min(own, key=lambda b: own[b][0])]

    def keeps_open(self, at):
        """Whether its team can still walk round a barricade on [at]."""
        own, foe = self.squad["bars"], self.squad["foe_bars"]
        def ways(p):
            return [n for k, (dx, dy) in enumerate(DIRS) if opens(*p) >> k & 1 and (n := (p[0] + dx, p[1] + dy)) != at and n not in own and n not in foe]
        around = ways(at)
        if not around:
            return False
        seen, todo = {around[0]}, [around[0]]
        while todo:
            for n in ways(todo.pop()):
                if n not in seen and cheb(n, at) <= 4:
                    seen.add(n)
                    todo.append(n)
        return all(n in seen for n in around)

    def spare(self):
        """Whether the team may set one more: ten stand at most, one kept back for each the gate lacks but by who sets those."""
        x, y = GATE[self.side]
        lacks = sum(b not in self.squad["bars"] for b in (*NARROW[self.side], (x, y + 2 * FLOOR)))
        return len(self.squad["bars"]) < 10 - (0 if self.fl == 2 else lacks)

    def place(self, a):
        a["act"] = 9
        a.pop("walk", None)
        self.squad["bars"][self.pos] = [self.t, False]
        if self.gate_off() == 0:
            self.squad["gate"] = True
        self.deeds["barricades_set"] += 1
        return True

    def fortify(self, a, spots, reach):
        """The barricade it carries to the nearest of [spots] on its floor that stands open; whether it is about it."""
        if not self.col("barricades") or a.get("act") or not self.spare():
            return False
        own, claims = self.squad["bars"], self.squad["claims"]
        best, at = reach + 1, None
        for s in spots:
            if s in own or s in self.squad["foe_bars"] or abs(s[1] - self.pos[1]) > 60:
                continue
            c = claims.get(s)
            if c and c[1] != self.k and c[0] >= self.t - 2:
                continue
            n = dist(s).get(self.pos, 9999)
            if n < best:
                best, at = n, s
        if at is None:
            return False
        claims[at] = (self.t, self.k)
        if best == 0:
            return bool(self.mask["act"][9]) and self.place(a)
        w = self.plan(at, exact=True)
        if w and self.mask["walk"][w]:
            self.stride(a, w)
            return True
        return False

    def meet(self, a):
        """To the teammate who has the enemy's standard, out of its view: the game's go would lead to its own stand."""
        c, t = self.squad["carrier"], self.side
        (x, y), z = c[1], c[2]
        if z == self.fl and cheb(self.me, c[1]) <= 12:
            return self.me != c[1] and self.go(a, (x, y + FLOOR * max(z, 0)))
        where, here = self.area(x, y, z), self.area(*self.me, self.fl)
        if where[0] == t or self.fl < 0:
            return False
        if self.fl > 0:
            return here[0] == t and self.walk(a, 15)
        if z < 0:
            if here[0] == t and cheb(self.me, TRAP_AT[t]) <= 6:
                return self.beat(a, BEATS[t])  # by the ladder it comes up
            to = (*TRAP_AT[t], 0)
        else:
            to = (x, y, 0) if z == 0 else (*BEATS[1 - t][2], 0)
        goal = self.way(to)
        return bool(goal) and self.go(a, goal)

    def walk(self, a, w):
        # the enemy's standard in its own team's hands and out of its view: the game's go to it would lead to its own
        # stand, so it goes where the team sees that carrier, else to the field's middle
        if (w == 11 and not self.carrying and self.col("their_safe") < 0.5 and self.col("their_dropped") < 0.5 and not self.squad["carrier"]
                and not any(self.slots[k][15] > 0.5 for k, _ in self.foes())):
            seen = self.squad["foe_carrier"]
            if seen and seen[0] >= self.t - 5 and seen[2] == 0 and self.fl == 0 and self.go(a, seen[1]):
                return True
            w = 14
        c = self.squad["carrier"] if w == 11 else None
        if c and not self.carrying and c[0] >= self.t - 1 and c[3] != self.k and self.meet(a):
            return True
        if w == 18 and self.k == 11:
            goal = self.leg(18)  # its own catapult, whatever it carries: the game's go would take a potion to the enemy's
            if goal and self.go(a, goal):
                return True
        if 11 <= w <= 18 and self.steer(a, w):
            return True
        if self.mask["walk"][w]:
            a["walk"] = w
            return True
        return False

    def take(self, a, act, have):
        """Its supply room's item by [act] when it has none: there (walk 15) and from the table, a slot freed for it where
        the pack is full; whether it is still about it (False: it has one, or there is no room to be made)."""
        if have > 0 or self.t < self.packed:
            return False
        if self.mask["act"][act]:
            a["act"] = act
            return True
        at = (2427, 3074) if self.side == 0 else (2372, 3133)
        if self.fl == 0 and max(abs(self.me[0] - at[0]), abs(self.me[1] - at[1])) <= 2:
            if self.room(a):
                return True
            self.packed = self.t + 100  # nothing to part with: it goes about its errand without
            return False
        self.walk(a, 15)
        return True

    def room(self, a):
        """A full pack: a slot freed (the potion with the fewest doses, a bite, a bandage); whether it could."""
        s, mask = self.s, self.mask
        drinks = [k for k in range(1, 7) if mask["potion"][k]]
        if drinks:
            a["potion"] = min(drinks, key=lambda k: s[f"potion_{k}_doses"])
            return True
        if mask["food"][1]:
            a["food"] = 1
            return True
        if mask["act"][2] and self.col("bandages") > 0:
            a["act"] = 2
            return True
        return False

    # ---- the tick ----

    def join(self):
        # Count playing seats only. Roster questions can construct a temporary Bot.
        self.k = getattr(self, "seat", Bot.made % TEAM)
        self.role = ROLES[self.k]
        self.squad = TEAMS.setdefault(Bot.made // TEAM, self.squad)
        Bot.made += 1

    def spread(self, a):
        """Move out of a barrage splash if there's a safer reachable tile. Stagger these steps by seat."""
        if self.fl or self.carrying or self.t < self.next_spread or (self.t + self.k) % 4:
            return False
        allies = []
        mage = False
        for sl in self.slots:
            if not sl[0]:
                break
            if sl[5] or sl[16]:
                continue
            if sl[1] and sl[6]*32 <= 3:
                allies.append((round(sl[3]*32), round(sl[4]*32)))
            elif not sl[1] and sl[13] and sl[6]*32 <= 10:
                mage = True
        def danger(x, y):
            return sum(max(abs(x-u), abs(y-v)) <= 1 for u, v in allies)
        crowded = danger(0, 0)
        if not mage or not crowded:
            return False
        exits = opens(*self.me)
        choices = []
        for d, (x, y) in enumerate(DIRS):
            if exits >> d & 1 and self.mask["walk"][d+1]:
                run = 2 if opens(self.me[0]+x, self.me[1]+y) >> d & 1 else 1
                choices.append((danger(run*x, run*y), (d-self.k)%8, d))
        if choices and min(choices)[0] < crowded:
            self.next_spread = self.t + 7
            return self.walk(a, min(choices)[2]+1)
        return False

    def outpost(self, a):
        """A ranged watch on the ramparts or the island. Redeploy when the approach is quiet."""
        if self.k not in (3, 17, 18, 19) or not self.supplied:
            return False
        if self.post == "done":
            if self.t < self.post_again:
                return False
            self.post, self.post_ticks = "approach", 0
        side = self.side
        if self.col("locked"):
            return True
        self.post_ticks += 1
        if self.k in (3, 17):
            up, down, post = WALL_UP[side], WALL_DOWN[side], WALL_POST[side]
            if self.me in dist(post):
                if not self.post_until:
                    self.post_until = self.t + 95
                if self.t >= self.post_until or self.col("own_safe") < 0.5:
                    return self.climb(a, down, ((2416, 3075), (2383, 3132))[side])
                return self.watch(a, WALL_BEATS[side])
            if self.post_until or self.post_ticks > 55:
                self.post_until = 0
                self.post, self.post_again = "done", self.t + 110
                return False
            return self.climb(a, up, ((2417, 3078), (2382, 3129))[side]) or self.walk(a, 15)
        if self.fl != 0:
            return self.walk(a, 14)
        post = ISLAND_POST[side if self.k == 18 else 1-side]
        if self.me not in dist(post):
            return self.walk(a, 14)
        if dist(post)[self.me] <= 1 and not self.post_until:
            self.post_until = self.t + 90
        if self.post_until and self.t <= self.post_until:
            return self.watch(a, ISLAND_POST)
        if self.post_ticks > 133 or self.post_until and self.t > self.post_until:
            self.post_until = 0
            self.post, self.post_again = "done", self.t + 60
            return False
        return self.go(a, post)

    def watch(self, a, beats):
        """High ground held: a shot at what is in reach, a step along toward what is not, else its round of [beats]."""
        if self.fight(a, 9):
            return True
        far = self.foes(18)
        ground = dist(beats[0])
        if far:
            it, _ = self.at(min(far, key=lambda f: f[1])[0])
            spots = [p for p in ground if ground[p] < 40 and cheb(p, self.me) <= 6]
            best = min(spots, key=lambda p: (cheb(p, it), cheb(p, self.me)), default=None)
            if best and cheb(best, it) < cheb(self.me, it) and self.go(a, best):
                return True
            if best and self.t % 12 < 8:
                return True  # as near as the high ground comes: it waits for them there a moment
        self.beat(a, beats)
        return True

    def beat(self, a, beats):
        """Its round of [beats] (map tiles), a stretch at a time: it stands at the end of one until the next begins."""
        for k in range(len(beats)):
            at = beats[(self.t // 6 + self.k + k) % len(beats)]
            if cheb(self.pos, at) <= 1 or self.go(a, at):
                return True
        return False

    def tools(self, a, own_away):
        """The game's tools as it passes: the enemy's catapult set alight, a standard it stands by freed a hand for, and
        its barricade set where one is wanted or behind it as enemies come."""
        if a.get("act") or self.carrying or self.col("locked"):
            return False
        side, mask = self.side, self.mask
        if (self.fl == 0 and mask["act"][12] and not self.col("their_catapult_broken") and not self.col("their_catapult_burning")
                and cheb(self.me, CATAPULTS[1 - side]) <= 3):
            a["act"] = 12
            return True
        if (self.fl == 0 and self.k % 2 == 0 and mask["act"][7] and self.col("explosive_potions") and not self.col("their_catapult_broken") and not self.col("barricade_near")
                and cheb(self.me, CATAPULTS[1 - side]) <= 3):
            a["act"] = 7
            return True
        if self.fl == 0 and self.col("in_own_castle"):
            if mask["act"][18] and not self.col("tinderboxes"):
                a["act"] = 18  # the tinderbox on its castle's floor, which lights barricade after barricade
                self.squad["spark"] = self.t + 140
                return True
            for act, have in ((9, "barricades"), (7, "explosive_potions")):
                if mask["act"][act] and not self.col(have):
                    a["act"] = act  # the tables in reach: what it lacks
                    return True
        if self.col("own_dropped") and not self.col("own_flag_dz"):
            off = max(abs(self.col("own_flag_dx")), abs(self.col("own_flag_dy"))) * 32
            if off <= 1.01 and self.room(a):
                return True  # the pack too full to take it up
            if 1.01 < off <= 7 and self.walk(a, 13):
                return True
        if not self.col("barricades") or not (self.supplied or self.fl < 0) or self.role == "keeper" and self.k == 0:
            return False
        close = self.foes(4)
        if not close and not own_away and self.fortify(a, HOME[side] + AWAY_SPOTS[side], 7):
            return True
        if (self.fl <= 0 and self.k not in (0, 1, 11) and not self.col("in_own_castle") and mask["act"][9] and self.spare()
                and self.foes(8) and self.pos not in self.squad["bars"] and self.keeps_open(self.pos)):
            return self.place(a)
        return False

    def engineer(self, a):
        """Between attacks a defender keeps the castle's barricades up, then walks its courtyard and joins what fight it finds."""
        if self.clear(a) or self.fight(a, 8):
            return
        c, (x, y) = self.squad["carrier"], GATE[self.side]
        gate = NARROW[self.side] if self.squad["gate"] else () if c and c[2] >= 2 else ((x, y + 2 * FLOOR),)
        home, own = HOME[self.side] + gate, self.squad["bars"]
        want = [s for s in home if s not in own] if len(own) < 9 else []
        if want or not self.col("barricades"):
            if self.stock_ticks < 400 and self.take(a, 9, self.col("barricades")):
                self.stock_ticks += 1
                return
            if self.fortify(a, home, 45):
                return
            if want and self.col("barricades") and want[0][1] > 3199 + 128 * self.fl and self.walk(a, 12):
                return
        if self.fl > 0:
            self.walk(a, 15)
        elif self.col("own_catapult_broken") or not self.gunner(a):  # a second hand at the catapult
            self.beat(a, BEATS[self.side])

    def step(self, view):
        a = self.turn(view)
        if (a and not a.get("act") and not a.get("attack") and self.t > 1 and not self.carrying and self.mask["act"][14]
                and self.col("bandages") > 0.35 and (self.t + self.k) % 12 == 0 and self.t >= self.hack_until and self.stage != "stones"):
            a["act"] = 14  # a hurt teammate beside it
            self.deeds["bandages_used"] += 1
        # Two errands that undo each other would rock it between two tiles: it takes a turn of the courtyard, or stands, instead.
        self.trail = (self.trail + [(self.me, self.fl)])[-5:]
        if len(self.trail) == 5 and len(set(self.trail[::2])) == len(set(self.trail[1::2])) == 1 and self.trail[0] != self.trail[1]:
            self.settle = self.t + 20
        if self.t < self.settle and "walk" in a and not a.get("act") and not a.get("attack") and not self.carrying and not self.foes(5):
            del a["walk"]
            self.tried, self.strode = 0, None
            if self.fl == 0 and self.col("in_own_castle") > 0.5 and not self.foes(9):
                self.beat(a, BEATS[self.side])
        return a

    def turn(self, view):
        if not self.t:
            self.join()
        self.t += 1
        self.read(view)
        team, mask = self.squad, self.mask
        a = {}
        self.survey()
        room = bool(self.col("respawn_room") or self.col("dying"))
        if room and not getattr(self, "was_home", False):
            self.life()
        self.was_home = room
        self.idle = self.idle + 1 if self.last_tile == self.me else 0
        self.last_tile = self.me
        if self.tried and self.idle >= 2 and mask["walk"][1]:
            step = strides(self.pos, self.tried - 1)[:1]
            if step and not any(0 <= step[0][0] - x <= 1 and 0 <= step[0][1] - y <= 1 for x, y in MOUTHS) and self.shut.get(self.pos) != step[0] and step[0] not in team["bars"] and step[0] not in team["foe_bars"]:
                team["bars"][step[0]] = [self.t, True]  # the step is refused: a barricade it had lost count of
        if self.strode and mask["walk"][1]:
            at, k = self.strode
            way = strides(at, k - 1)
            if len(way) == 2 and self.pos == way[0] and way[1] not in team["bars"] and way[1] not in team["foe_bars"]:
                self.winded = self.t + 8  # one tile where two were asked: out of run
        self.tried, self.strode = 0, None
        self.carrying = self.col("carrying_theirs") > 0.5 or self.col("carrying_own") > 0.5
        if self.fl == 0 and self.me[0] >= 2436 and self.me[1] < 3100:
            return a  # the lobby: the game not begun
        # the team's calls: its carrier, the enemy's carrier seen
        if self.col("carrying_theirs") > 0.5:
            team["carrier"] = (self.t, self.me, self.fl, self.k)
        elif team["carrier"] and team["carrier"][3] == self.k:
            team["carrier"] = None
        for k in range(SLOTS):
            sl = self.slots[k]
            if sl[0] < 0.5:
                break
            if sl[15] > 0.5 and sl[1] < 0.5:
                team["foe_carrier"] = (self.t,) + self.at(k)
        if self.col("own_safe") > 0.5 and self.col("their_safe") > 0.5:
            team["foe_carrier"] = None
        # Four per click. Keep spare space for the ground floor supplies and the standard.
        stocking = self.col("respawn_room") > 0.5 and self.col("bandages") < (1.2 if self.k in (6, 7, 8, 13, 15, 16) else 0.8)
        if mask["act"][1]:
            a["act"] = 1
        elif stocking and mask["act"][2]:
            a["act"] = 2
        self.keep(a)
        if a.get("act") == 1:
            return a
        if stocking and self.home_ticks < 8:
            self.home_ticks += 1
            if not a.get("act"):
                tx, ty = ((2423, 3078), (2376, 3128))[self.side]
                x, y = self.me
                self.walk(a, 1 + min(range(8), key=lambda j: (x+DIRS[j][0]-tx)**2+(y+DIRS[j][1]-ty)**2))
            return a
        # There's no combat in sanctuary, and an enemy seen outside it would keep respawns firing forever.
        if self.col("respawn_room"):
            self.walk(a, 15)
            return a
        if self.duck(a):
            return a
        if mask["act"][3] and self.fl == 0:
            # a large door shut in its way: opened (the enemy's on the way in, its own on the way home)
            mine = self.col("carrying_theirs") > 0.5 or self.col("carrying_own") > 0.5
            t = self.side if mine else 1 - self.side
            door = DOORS[t]
            shut = self.col("own_doors_open" if mine else "their_doors_open") < 0.5
            if shut and max(abs(self.me[0] - door[0]), abs(self.me[1] - door[1])) <= 2:
                a["act"] = 3
                self.deeds["doors_opened"] += 1
                return a
        if self.col("barricade_near"):
            # Hacking is a weak script. A repeated attack, walk or supply click cancels it.
            if self.t < self.hack_until:
                if a.get("act") == 2 and self.s.hitpoints < 0.35 * self.s.max_hitpoints:
                    self.hack_until = 0
                    return a
                return {}
            if (self.carrying or self.idle >= 2 or self.col("explosive_potions") or not self.foes(5)) and not a.get("act") and self.breach(a):
                return a
        else:
            self.hack_until = 0
        if not a.get("act") and not self.col("locked") and not self.col("respawn_room"):
            if self.fl >= 0 and self.idle >= 5 and (self.carrying or not self.foes(8)) and not self.post_until:
                if self.carrying and self.col("explosive_potions") and mask["act"][16]:
                    self.blow(a)
                    return a
                if self.role != "keeper" and self.step_clear(a):
                    return a
            if self.supplied and self.spread(a):
                return a
        if self.carrying and self.idle >= 3 and not a.get("act") and self.foes(0) and self.step_clear(a):
            return a
        if self.col("carrying_theirs") > 0.5:
            self.carry(a)
            return a
        if self.col("carrying_own") > 0.5:
            team["back"] = (self.t, self.me, self.fl)
            if self.col("in_own_castle") > 0.5 and mask["act"][15]:
                a["act"] = 15
            else:
                self.walk(a, 12)
            return a
        own_away = self.col("own_safe") < 0.5
        # The closest runner can retrieve the standard. Its escort pins down anyone trying to return it.
        if self.col("their_dropped") and not self.col("their_flag_dz") and self.fl <= 0:
            dx, dy = self.col("their_flag_dx"), self.col("their_flag_dy")
            if 0 < max(abs(dx), abs(dy))*32 <= 12:
                if self.k % 3 and self.fight(a, 9):
                    return a
                if self.walk(a, 11):
                    return a
        # Leave two runners free to press the flag while escorts and hunters engage.
        if self.k in (8, 12, 13) and (self.k != 12 or self.col("their_catapult_broken")) and not own_away and not team["carrier"] and self.supplied and (self.k == 8 or self.t % 14 < 11):
            if self.breach(a) or self.walk(a, 11):
                return a
        if (self.fl == 3 and self.col("their_safe") and not a.get("act") and cheb(self.me, STAND[1 - self.side]) <= 1
                and not self.col("in_own_castle") and self.room(a)):
            return a  # the pack too full to take the standard up
        if self.stage == "in" and self.fl == 0 and self.col("in_own_castle"):
            self.stage = "out" if self.role in ("flank", "healer") else "down" if self.col("pickaxes") else "stock"  # home again: its way round once more
        if self.tools(a, own_away):
            return a
        if self.fl < 0 and self.mining is not None and self.dig(a):
            return a if a.get("act") in (7, 11) else {}
        if self.fl < 0 and self.fight(a, 8):
            return a
        if self.fl < 0 and not (self.k in (6, 7, 10, 13) and self.stage in ("stock", "down", "through")):
            self.surface(a)
            return a
        carrier = team["carrier"]
        # a carrier waiting on its top floor for its own standard keeps three by it: the other escorts go for that standard
        if carrier and carrier[0] >= self.t - 1 and self.k in (9, 10, 14, 15, 16) and not (own_away and carrier[2] == 3 and self.k not in (9, 15)):
            distance = max(abs(x-y) for x, y in zip(self.me, carrier[1])) if self.fl == carrier[2] else 100
            if distance > 3 and self.walk(a, 11):
                return a
            if distance <= 1 and mask["act"][14] and not a.get("act"):
                a["act"] = 14
            if self.fight(a, 8):
                return a
            # by the carrier, off its tile: a barrage on it would take them all
            if distance > 2:
                self.walk(a, 11)
            elif distance == 0:
                self.step_clear(a)
            return a
        # The third seat always uses the direct castle route, covering the island pair underground.
        if self.k in (6, 7, 10, 13) and self.stage in ("stock", "down", "through") and not a.get("act"):
            self.tunneller(a)
            return a
        if (self.role in ("guard", "hunter", "healer", "attacker") and self.k != 11 and self.fl == 0 and self.col("in_own_castle") and self.supplied
                and not own_away and not a.get("act") and not self.col("explosive_potions") and not self.foes(6) and self.stock_ticks < 120):
            self.stock_ticks += 1
            if self.take(a, 7, 0):
                return a
        if (self.role in ("guard", "hunter", "attacker") and self.k != 11 and self.fl == 0 and self.col("in_own_castle") and self.supplied and not own_away
                and not a.get("act") and not self.col("tinderboxes") and self.t >= team["spark"] and not self.foes(6) and self.stock_ticks < 120):
            self.stock_ticks += 1
            at = ((2430, 3072), (2369, 3135))[self.side]
            if cheb(self.me, at) <= 1:
                team["spark"] = self.t + 40  # not back yet
            elif self.go(a, at):
                return a
        if self.k == 11 and self.role == "attacker" and not a.get("act") and self.col("own_catapult_broken"):
            if self.take(a, 5, self.col("toolkits")):
                return a
            if mask["act"][5]:
                a["act"] = 5
                return a
            if self.walk(a, 18):
                return a
        if self.k == 11 and self.role == "attacker" and not a.get("act") and not self.col("own_catapult_broken"):
            if self.gunner(a):
                return a
        if not a.get("act") and self.role not in ("keeper", "tunneller") and self.k != 11 and not self.supplied and self.stage == "stock":
            self.stock_ticks += 1
            if self.stock_ticks < 28:
                if self.take(a, 7, self.col("explosive_potions")) or self.take(a, 9, self.col("barricades")):
                    return a
            self.supplied = True
        if not a.get("act") and self.outpost(a):
            return a
        if self.fl == 0 and not a.get("act") and self.col("respawn_room") < 0.5:
            side = SIDE_OUT[self.side][0] if self.col("own_side_open") else None
            if side and mask["act"][3] and max(abs(x-y) for x,y in zip(self.me, side)) <= 3:
                a["act"] = 3
                return a
            if self.k == 12 and not self.col("their_catapult_broken") and (self.col("tinderboxes") or self.col("explosive_potions")):
                x,y = ((2384,3117),(2413,3088))[self.side]
                if max(abs(self.me[0]-x),abs(self.me[1]-y)) <= 3:
                    if self.col("explosive_potions") and mask["act"][7]:
                        a["act"] = 7
                        return a
                    if mask["act"][12]:
                        a["act"] = 12
                        return a
                if self.walk(a, 18):
                    return a
            if self.k in (1, 2, 3) and not own_away and self.t % 130 < 60:
                if self.fight(a, 9):
                    return a
                if self.col("own_doors_open") and self.t >= self.shut_at:
                    if mask["act"][3]:
                        self.shut_at = self.t + 14
                        a["act"] = 3
                        return a
                    if self.walk(a, 17):
                        return a
            if self.role in ("attacker", "hunter", "guard") and self.t % 18 < 11 and self.fight(a, 9):
                return a
        # A role's destination can be occupied by an enemy. A walk to that same tile cannot start combat.
        if not a.get("act") and any(d == 0 for _, d in self.foes(0)) and self.step_clear(a):
            return a
        # Keep the new angle long enough to select a target and swing before walking back into the pile.
        if self.t <= self.engage_until and self.fight(a, 5):
            return a
        # A tank can carry and bandage but may have no weapon. Stay in reach of a drop
        # while armed teammates attack, rather than walking onto the occupied standard every other tick.
        enemies = self.foes(6)
        if any(self.slots[k][15] > 0.5 for k, _ in enemies):
            if self.fight(a, 6):
                return a
            if mask["act"][14] and self.col("bandages") > 0:
                a["act"] = 14
                self.deeds["bandages_used"] += 1
            return a
        carrier = team["carrier"]
        escort = self.role == "attacker" and self.k < 10 and carrier and carrier[0] >= self.t - 1
        # A friendly carrier on the top floor cannot score while our standard is out.
        # Only the escort stays. The other runners must find our standard instead of walking onto the carrier.
        both_out = carrier and carrier[0] >= self.t - 1 and self.role in ("flank", "tunneller")
        seen = team["foe_carrier"]
        if (not own_away and seen and seen[0] >= self.t - 2 and self.role in ("hunter", "healer")
                and not self.col("their_safe") and not carrier):
            self.walk(a, 11)
            return a
        if own_away and (self.role in ("guard", "hunter", "healer") or (self.role == "attacker" and not escort) or both_out):
            if self.role == "flank" and self.stage != "in" and self.fl == 0 and not self.foes(3):
                self.flank(a)  # it is in the enemy's castle or on its way there: round to the side door
            else:
                self.recover(a)
            return a
        if self.role == "guard" and self.t > 68 and not own_away:
            x, y = GATE[self.side]
            if self.k == 2 and not carrier and any(b not in team["bars"] for b in (*NARROW[self.side], (x, y + 2 * FLOOR))):
                self.engineer(a)  # the gate wants barricades: a third hand at it
            elif not self.fight(a, 10):
                self.hunter(a)
            return a
        if self.role == "keeper" and self.k == 1 and self.t > 95 and not own_away:
            self.engineer(a)
            return a
        getattr(self, self.role)(a)
        return a

    def recover(self, a):
        """Its own standard away: fight its carrier, else go where it lies or where the team last saw it."""
        foes = self.foes()
        carrier = next((k for k, d in foes if self.slots[k][15] > 0.5), None)
        if carrier is not None:
            if self.slots[carrier][6] == 0 and self.step_clear(a):
                return
            if self.slots[carrier][6] * 32 <= 8 and self.attack(a, carrier):
                return
            if self.slots[carrier][2] < 0.5 and self.mask["target"][carrier + 1]:
                a["target"] = carrier + 1
            if self.slots[carrier][2] > 0.5 and self.walk(a, 9):
                return
        back = self.squad["back"]
        if back and back[0] >= self.t - 1 and self.fl == back[2] and max(abs(self.me[0] - back[1][0]), abs(self.me[1] - back[1][1])) <= 2:
            # a teammate brings it home: it keeps by that one, off its tile, and fights what comes
            if not self.fight(a, 8) and self.me == back[1]:
                self.step_clear(a)
            return
        if self.fight(a, 2):
            return
        seen = self.squad["foe_carrier"]
        lost = self.col("own_flag_dx") == 0 and self.col("own_flag_dy") == 0  # out of its view
        if seen and seen[0] >= self.t - 3 and seen[2] == 0 and self.fl == 0 and lost:
            if self.go(a, seen[1]):
                return
        self.walk(a, 13)

    def carry(self, a):
        """Home with the enemy's standard: by the tunnels where it came that way, else the castles' ways."""
        if self.idle >= 2 and not a.get("act") and self.breach(a):
            return
        if self.tunnel_home(a):
            return
        off = self.gate_off()
        if off is not None and off <= 1 and self.squad["gate"] and not a.get("act") and self.col("explosive_potions") and self.mask["act"][16] and not self.foes(3):
            self.blow(a)  # its own potion opens the gate
            self.deeds["gate_opened"] += 1
            return
        self.walk(a, 11)

    # ---- the roles ----

    def attacker(self, a):
        if self.stage == "stock":
            if self.take(a, 7, self.col("explosive_potions")):
                return
            self.stage = "go"
        if self.breach(a):
            return
        c = self.squad["carrier"]
        # Break contact with a stack even when there is no friendly standard to escort.
        together = c and c[0] >= self.t - 2
        if self.fight(a, 8 if together or self.fl != 0 else 3):
            return
        if together and self.fl == c[2] and max(abs(x - y) for x, y in zip(self.me, c[1])) <= 2:
            if self.me == c[1]:
                self.step_clear(a)
            return
        self.walk(a, 11)

    def breach(self, a):
        """An enemy barricade in the way: a potion on it, else a tinderbox, else an attack. The attack keeps its potions
        for the enemy's gate while it can walk round."""
        if self.col("barricade_near") < 0.5:
            return False
        # the potion where it is in a hurry, else the tinderbox, and its weapon on what burns
        order = ((7, "barricades_blown"), (12, "barricades_lit"), (19, "barricades_hacked"))
        for act, deed in order if self.carrying or self.fl == 2 or self.foes(6) else order[1:] + order[:1]:
            if act == 7 and self.role == "attacker" and self.fl == 0 and not self.carrying and self.idle < 2 and not self.col("in_their_castle"):
                continue
            if self.mask["act"][act] and (act != 7 or self.col("explosive_potions") > 0):
                a["act"] = act
                if act == 19:
                    self.hack_until = self.t + 23
                self.deeds[deed] += 1
                return True
        return False

    def healer(self, a):
        mask = self.mask
        if self.k == 16 and self.stage != "in" and not self.squad["carrier"]:
            return self.flank(a)  # one goes round with the flank runners
        if mask["act"][14] and self.col("bandages") > 0 and (self.t + self.k) % 6 < 3:
            a["act"] = 14
            self.deeds["bandages_used"] += 1
            return
        if self.fight(a, 2):
            return
        self.walk(a, 11)

    def hunter(self, a):
        if self.fight(a, 6):
            return
        if self.squad["carrier"] or (self.t // 90 + self.k) % 3 == 0:
            self.walk(a, 11)
        elif self.fl == 0 and cheb(self.me, MID) <= 13 and self.beat(a, CENTRE):
            return
        else:
            self.walk(a, 14)

    def gate_off(self):
        """Its distance from its own gate on the floor below the top, else None."""
        if self.fl != 2 or self.col("in_own_castle") < 0.5:
            return None
        gate = GATE[self.side]
        return max(abs(self.me[0] - gate[0]), abs(self.me[1] - gate[1]))

    def clear(self, a):
        """Off the barricade's tiles: a barrage cast on a defender beside it would hit it too."""
        off = self.gate_off()
        if off is not None and off <= 1 and self.squad["gate"]:
            return self.beat(a, TOP_BEATS[self.side]) or self.walk(a, AWAY[self.side])
        return False

    def gunner(self, a):
        """Shuttle a rock from supplies and aim at an enemy crossing the midfield."""
        if self.k == 11 and not self.col("toolkits") and self.mask["act"][5] and self.col("in_own_castle"):
            a["act"] = 5  # a toolkit kept by, for when it breaks
            return True
        if self.col("rocks") <= 0:
            return self.take(a, 6, 0)
        if self.mask["act"][6]:
            foes = self.foes(15)
            if foes:
                k, _ = min(foes, key=lambda f: (not self.slots[f[0]][15], f[1]))
                if self.slots[k][2] < 0.5 and self.mask["target"][k + 1]:
                    a["target"] = k + 1
                    return True
            a["act"] = 6
            self.deeds["catapult"] += 1
            return True
        return self.walk(a, 18)

    def guard(self, a):
        """Below the gate: the floor under the top, fighting what comes up, kept off the barricade."""
        if self.clear(a):
            return
        if self.fight(a, 6):
            return
        off = self.gate_off()
        if off is not None and off <= 6:
            self.beat(a, TOP_BEATS[self.side])
            return
        self.walk(a, 12)

    def keeper(self, a):
        """The gate: a barricade on the foot of the stair to the top floor, blown with a potion for its own carrier
        only when that carrier is at the gate, set again once it has climbed; held from two tiles off."""
        team, mask = self.squad, self.mask
        bars, pots = self.col("barricades"), self.col("explosive_potions")
        if self.stage == "stock":
            if self.take(a, 9, bars) or self.take(a, 7, pots):
                return
            self.stage = "gate" if bars + pots > 0 else "full"
        if self.stage == "full":
            return self.guard(a)  # no room in the pack for either
        gate = GATE[self.side]
        off = self.gate_off()
        c = team["carrier"]
        at_gate = bool(c and c[0] >= self.t - 2 and c[2] == 2 and max(abs(c[1][0] - gate[0]), abs(c[1][1] - gate[1])) <= 4)
        if at_gate and not team.get("waits"):
            team["waits"] = self.t
        if not at_gate:
            team["waits"] = None
        crowd = any(d <= 4 for k, d in self.foes(6))  # enemies at the gate would climb behind the carrier
        if at_gate and team["gate"] and pots > 0 and (not crowd or self.t - team["waits"] > 40):
            if off is not None and off <= 1 and mask["act"][16]:
                self.blow(a)  # the gate blown open for its carrier
                self.deeds["gate_opened"] += 1
                return
            if off is not None and off <= 4:
                self.walk(a, 12)
                return
        if off == 0 and mask["act"][9] and bars > 0 and not at_gate:
            self.place(a)
            return
        if off == 1 and self.last_walk == 12 and self.me == self.last_me:
            team["gate"] = True  # the foot of the stair refuses it: a barricade stands there
            team["bars"].setdefault((gate[0], gate[1] + 2 * FLOOR), [self.t, True])
        self.last_me, self.last_walk = self.me, None
        if bars == 0 or (pots == 0 and team["gate"]):
            self.stage = "stock"  # restocks what it lacks
            self.walk(a, 15)
            return
        if team["gate"]:
            if not at_gate and not crowd and self.fortify(a, NARROW[self.side], 30):
                return
            if off is not None and off <= 6 and self.probe(a):
                return  # up to the gate for a look, before it stands off it
            if self.clear(a):
                return
            if self.fight(a, 4):
                return
            if off is not None and off <= 6:
                self.beat(a, TOP_BEATS[self.side])
                return
            self.walk(a, 12)
            return
        if off is not None and off > 0 and self.fight(a, 1):
            return
        if off != 0 and self.walk(a, 12):
            self.last_walk = 12

    def probe(self, a):
        """Whether each barricade of the gate still stands, one every so often: a step at it tells."""
        team, (x, y) = self.squad, GATE[self.side]
        if self.t < team.get("checked", 0) + 20 or self.foes(6):
            return False
        at = min((b for b in (*NARROW[self.side], (x, y + 2 * FLOOR)) if b in team["bars"]), key=lambda b: team["seen"].get(b, 0), default=None)
        if at is None:
            return False
        step = next((k + 1 for k in range(8) if strides(self.pos, k)[:1] == (at,)), 0)
        if step:
            a["walk"] = step
            team["checked"] = team["seen"][at] = self.t
            return True
        return self.go(a, at)

    def flank(self, a):
        """Round by the stepping stones and in by the enemy's side door, its lock picked: the way nobody holds."""
        if self.stage == "stock":
            self.stage = "out"
        if self.stage == "out":
            bank, off = CROSSING[self.side]
            if self.fl == 0 and self.me in dist(bank):
                if self.mask["act"][17] and max(abs(self.me[0] - bank[0]), abs(self.me[1] - bank[1])) <= 1:
                    a["act"] = 17
                    self.stage = "stones"
                    self.deeds["stones_crossed"] += 1
                    return
                if self.go(a, bank):
                    return
            if self.fight(a, 1):
                return
            self.walk(a, 16)
            return
        if self.stage == "stones":
            if self.col("locked") > 0.5:
                return
            if self.mask["act"][17]:
                a["act"] = 17
                return
            self.walk(a, CROSSING[self.side][1])
            self.stage = "side"
            return
        if self.stage == "side":
            door, step = SIDE_OUT[1 - self.side]
            there = self.fl == 0 and max(abs(self.me[0] - door[0]), abs(self.me[1] - door[1])) <= 1
            if there and self.mask["act"][3]:
                a["act"] = 3  # the lock picked (the enemy's own team opens it outright)
                self.deeds["locks_picked"] += 1
                return
            if there and self.col("their_side_open") > 0.5:
                self.walk(a, step)
                self.stage = "in"
                self.deeds["side_door_runs"] += 1
                return
            if self.fight(a, 1):
                return
            if self.fl == 0 and self.go(a, door):
                return
            self.stage = "in"
        if self.fight(a, 1):
            return
        self.walk(a, 11)

    def tunneller(self, a):
        """Down its trapdoor, through the tunnels (their rocks mined), up into the enemy's castle by its ladder."""
        if self.stage == "stock":
            if self.take(a, 11, self.col("pickaxes")) or self.take(a, 7, self.col("explosive_potions")):
                return
            self.stage = "down" if self.col("pickaxes") > 0 else "go"
            self.island_route = self.t < 150 or (self.t // 210 + self.side) % 3 == 0
        if self.stage == "go" and self.fl >= 0:
            return self.attacker(a)
        if self.fl < 0:
            if self.dig(a):
                return
            if self.idle > 6 and self.step_clear(a):
                return
            if self.collapse(a):
                return
            if self.stage == "down":
                self.stage = "through"
            if self.k == 7 and (self.island_route or self.t % 200 < 100):
                # Surface at the far island hatch and cut off traffic on the bridge.
                end = 1 - self.side
                if self.climb(a, ISLAND_LADDER[end], ISLAND_AT[end], self.sealed()):
                    if a.get("act") == 10:
                        self.stage = "in"
                    return
            if self.climb(a, LADDER[1 - self.side], LADDER_AT[1 - self.side], self.sealed()):
                if a.get("act") == 10:
                    self.stage = "in"
                    self.deeds["tunnel_runs"] += 1
                return
            self.stuck += 1
            if self.stuck > 5:
                self.stage = "go"
            self.surface(a)
            return
        if self.stage == "down":
            if self.k == 6 and (self.island_route or self.t % 200 < 100):
                if self.fl == 0 and self.climb(a, HATCH[self.side], HATCH_AT[self.side]):
                    return
                self.walk(a, 14)
                return
            if self.fl == 0 and self.climb(a, TRAPDOOR[self.side], TRAP_AT[self.side]):
                return
            self.walk(a, 15)
            return
        if self.fight(a, 1):
            return
        self.walk(a, 11)

    def surface(self, a):
        """Out of the tunnels by the nearest ladder it can reach."""
        shut = self.sealed()
        ways = [(LADDER[t], LADDER_AT[t]) for t in (0, 1)] + [(ISLAND_LADDER[t], ISLAND_AT[t]) for t in (0, 1)]
        for it, at in sorted(ways, key=lambda w: dist(w[1], shut).get(self.me, 9999)):
            if self.climb(a, it, at, shut):
                if a.get("act") == 10 and self.stage in ("go", "down", "through"):
                    self.stage = "go" if it == LADDER[self.side] else "in"  # shut in below: over the field instead
                return True
        return self.unblock(a) or self.step_clear(a)

    def dig(self, a):
        """At a mouth whose rocks stand, the pickaxe on them (no other click while it swings), or a potion."""
        for k, m in enumerate(MOUTHS):
            r = self.col(f"rocks_{k}")
            if r <= 0:
                continue
            if max(abs(self.me[0] - m[0]), abs(self.me[0] - m[0] - 1), abs(self.me[1] - m[1]), abs(self.me[1] - m[1] - 1)) > 2:
                continue
            near = min(max(abs(self.me[0] - x), abs(self.me[1] - y)) for x in (m[0], m[0] + 1) for y in (m[1], m[1] + 1))
            if near > 1:
                continue
            if self.mining == k and self.t - self.mine_t < 14:
                return True  # its swings run on
            if self.mask["act"][7] and self.col("explosive_potions") > 0:
                a["act"] = 7
                self.deeds["rocks_blown"] += 1
                return True
            if self.idle < 3 and (self.view.fight.moving > 0 or self.view.fight.destination_distance > 0):
                return True  # the walk ends first (a walk's pulse would stop the swings)
            if self.mask["act"][11] and self.col("pickaxes") > 0:
                a["act"] = 11
                if self.mining != k:
                    self.deeds["rocks_mined"] += 1
                self.mining, self.mine_t = k, self.t
                return True
        self.mining = None
        return False

    def tunnel_home(self, a):
        """The enemy's standard home by the tunnels: down the enemy's trapdoor, along them, up its own ladder."""
        # without a tool it goes round the mouths whose rocks stand, and stays above where they shut the way
        shut = self.sealed()
        home = dist(LADDER_AT[self.side], shut)
        if self.fl < 0:
            if self.dig(a):
                return True
            if self.me in home:
                return self.climb(a, LADDER[self.side], LADDER_AT[self.side], shut)
            return self.climb(a, LADDER[1 - self.side], LADDER_AT[1 - self.side], shut)
        if self.fl == 0 and self.col("in_their_castle") > 0.5 and LADDER_AT[1 - self.side] in home:
            return self.climb(a, TRAPDOOR[1 - self.side], TRAP_AT[1 - self.side])
        return False

    def climb(self, a, it, beside, shut=()):
        """The ladder or trapdoor [it]: climbed within a tile, else a walk to the tile [beside] it; whether it goes."""
        if max(abs(self.me[0] - it[0]), abs(self.me[1] - it[1])) <= 1 and self.mask["act"][10]:
            a["act"] = 10
            return True
        return self.go(a, beside, shut)

    def collapse(self, a):
        """A cave wall it stands by brought down on an enemy at that wall's mouth."""
        if not self.mask["act"][11] or (self.col("pickaxes") == 0 and self.col("explosive_potions") == 0):
            return False
        for w, mouth in zip(WALLS, WALL_MOUTH):
            if max(abs(self.me[0] - w[0]), abs(self.me[1] - w[1])) > 1 or self.col(f"rocks_{mouth}") > 0:
                continue
            m = MOUTHS[mouth]
            if max(abs(self.me[0] - m[0]), abs(self.me[1] - m[1])) <= 2:
                continue  # it stands on the mouth itself
            for k, d in self.foes(6):
                there, _ = self.at(k)
                if m[0] <= there[0] <= m[0] + 1 and m[1] <= there[1] <= m[1] + 1:
                    a["act"] = 11
                    self.deeds["collapses"] += 1
                    return True
        return False
