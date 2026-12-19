"""Castle Wars team with flag runners, tunnel routes, stair defense, and mixed combat."""

from base64 import b64decode
from zlib import decompress


def _unpack(encoded):
    return decompress(b64decode(encoded))


LADDER_WALKS = _unpack(
    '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'
    'ahQF6MN/RvyR6x9bQGXn'
)
SHOOT_STEPS = _unpack(
    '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'
    'AAAAAAAAAABovNF4B+JvuBmL7g=='
)


TUNNEL_WALKS = _unpack(
    'eNrtnOt29KYOhsEY8P1f8UYnECcHPP3Rrg3ra5NM7GdASEK8OGPMv7Rdo+aco2+MTRdYa6NzNv2z6d86AiCOGjDw7gljgrhv7wBx'
    'm2jg7d8Y/J5tHxLC8xe46pWh+l0jkHFnxpMYySxoGTsaCFxfD4MYtzCSRQFBlrZPhZA7bf7u4mHAG2qGv2TUxg6NoQYjwwCwZhi6'
    'KP3cjMUJ47Y8GMf3ObEKMVJHb8MmHjDAGPdFoyUEDkMQxKAf04VsYs3AEfD9BQHDYMMK4/Y0FpN+si2jnlRGiGEzg5wF+xJaB6Nf'
    'DREdI3UhcuswQmkQDQO7wAjfx5zn6KoRzCAb3vRtwJYZVvus51nQiHTL1U0DYDIAJ0NRegR0Hy5pDaijBGe0UNJEugpxc96oEDa5'
    'mI40gVhtloIA5ysQCWjvZV6uIcRk38RekLsSRBBg14rRQ3w9EIJUHkhzo9OfQKKyWW4MKYHNs9UwWsOWWbc4NEhcNYIgdZwwJJb7'
    'BW4JQpEDTb56XxgVRMVgXg3EyJ6TDM4JfjUUQjmDaojrITjLkj4CMNh3satO2YRG4yymOvjvYQgj8jhKCOFNrhiWvcBB6sUU/sAb'
    'AtjdstjEWAKa56UkL4RgR8Sp0g8w8oQyLi82IV46O7bLIzAeWBEhBxIkTWCE3hhOiTCjJaBHS2wKY3Dg1H2YBIbwazkVheIhPcO1'
    'rX2FU8E9Z7i/GkfQPWfQKuBpLCl3WV5GbH6tQfQMXgWS2cGhcJ1NDHRJcClcWWpEZlQ99eTHTlYRjInoIDAc2VQjhFEPVvw4TYol'
    'p4Y7gWtogawQzFDOy1fA/JOHQIxZWk+QcbcIYWDmv+rVJERZgCntZUaDkCUHbcB+kH9D06DMhCtchyiMNj2RRXi54qHmhWfI8FiK'
    '8KX4OlkklpQqqfGeMHxJ9Tm0GWKlmSmk+JiuQdEYDMlNOBN7ZEN4KWITxLUQKTTmDIkCHrmnboXSRhDvb1UL+LYscPfdQAIb2ai5'
    'i07XE22BV/JVD5kwMBqa0mwI0aNJvywVfK4C8qAl57UQNonvzGFzFSAMlxkTSJMJJW7zZVTEer0qz3uSCzpnpeqNtIxzGehfIEYT'
    'cHmXqjfSMk6MqU3IZaupBDfmRdwVxn3PbdLXxmkrZNGm3jyG04TaOq1BLE5ECJB3mHH7mjH2tnq/gG/lTbDSD7EHDQrT+sDbTFUV'
    'E8S7hkG3e9cxTB8bXF+ltGEUg1KJN10Ut90wtICkq9Nll2ZwTGBoNRAzZ3gUBcq2CfoSMLTu1pfnjLzn1MXB3U7xcNfDDJfuTB5f'
    '3VjnvQnitAU9yPaNX3vS5D8xlb4koMQXPahnkIJj87I3Z6hSt+mCMNLkh/DGUHrQhIEe9cao9KBmGIpBehCZp9FyWj1oxhA9CBlN'
    'Nur0oCnDp9DE3z9tWuz1IM24FMOg0gcM4827HiSQnnEb2pjERkbp9KAMacZysZekzpim6Gj1oGtgWJwF2q89pKB0jFopHBj2eWgD'
    'CNoaMZyf60EdhBix9uXnedGDeoijaFEbX5rbqR40gBCj2jyjbad60AjSygnGVdJAUw33A7IkmDbxVX7WUT7tis37b4147IAxp+B+'
    'nn+N84EzLfFihxDT7HKVHlQjRoxaa2sgVm69+GtKaVluUYw3PYhTBjEiIqyMroLM9SDJyiE4/loY0SnGU006jdlqCF/22ByFkNoi'
    'a/f8u+xCBODyWQ4Jkh04aCPahBlpvBr/lBmkDgeGCCKvMhJzOGCnEU/kbsA7pYXgSf/D4VyMyOOAmRFGdGqQj+hB8E6kB0WPehDO'
    'RnaMSL1s/IP4UfSgWPSgSHoQMStEw+AuRqUHYa+yHgRZmEdQ13f9bIke9Hg2ECyO8lqLqBiCsE/8q4UJozhrtPUN7wjFeIBx2WLT'
    'VC0GkHKwGEzDYT0oNEW3YoCtOdeAGz5KD6K9nuhBsa3cFYM2QVeeOar3sx4URQ+aMzCOKVXL5GO9L3oQbEpIDwpxtIWQGFDuizsD'
    'VpZAG/Pg7syALcqAke1J45Ddhdr0UujKFqSGSP6IbIoyc7GFBN6kdRDJH5FMoeeeIHJxlrB6iGjBYgr4greEuR7UQrKOq6MxsO1n'
    'elADKecelOmzd5N3Zver9aAaIvWPsgXpQQBRiCjJ19wdRBY0yfS8SUoOcVmFCPRNB8nnDXBPyjPNcux6hNaDyGBWHSeZvipwA4TW'
    'g0j6UoyrLwtcj6j1oAwhDUUfE8gS7AaIVoVBTxI9iEu055JCGBkUPArR6EHKolIdGKwNHsXoEFM9iGSUvPqp7Bh9i5jpQeYyUvVG'
    'WvS1dzaIiR5E0lTOXyqzxQFiLOV4PJVGF0rbkSArMISN2DX8BaFUR6Fm+NAb6okg63Wf/jo9SI5z0zyxHsSLDNsVV1v7vOpBdJxL'
    'ycoJoxSPFo42AfauB6GeBAjWgzil5azULfUDPSjKv+BrBsbIbJ2eMDzq+yAKYL1WcvwfiIYR5gv8HMGMCCsjWgZFgRB2EKeddtp/'
    'o9EZ80+3u/KI0HcAKFLOfQUoPat/2mmXMFh1FwiD53s2FOK+C3yAtteHwfXO/zQKqqk2GBP7rw9l3IfNbkwIbsOik3dzG90ws4Hs'
    'OOnoOGBrIAMGP7O1d4jRQOggf8vFrwYyc7j5OYq9aoZ+/GHv0dwMWe5ELfZXkE3CCOKWCXKh6x/5+RvRXtUh/urG4BqnH/lZC/E+'
    '1V3ymOEiYnRZ/TjM35bwk+BcdqmptdY9+8XgbtWv3+Z9FXH/A4y360ZpbD3rMiP+kHWlG/HXoSwi3hh8BPWLOZYRU3P0x6K7Qxmc'
    'iu4y5Mzg+5o8PgLcM4d9YtxjxNF8bBBIYuxsuUUAm4Z8j5wU7BbQdyc+f2is2n4HnHbaaaed9i/Qg1YrnLcdzrVY8L3qQR8Y7SZm'
    'nzHYBrWPoH1RUnZsOtGDduZltpdbH8pUD9roxnQ/aZervulGaqcb0/p1vficlOJ2p/icDmSDMfLn3eKzPyB+9opoHPjzSx2eH2zp'
    'EGED8cT6XfMR5g6CzrbibiFePZpDB2SlFt8nxPqk1C5FCD/aVGrw6i9PFjrRbuFGkJUxdJuBneNBOzxi3kOMksFdPyrytyVGYQ8Q'
    'v9iN6aacn0wyn7uBkFU96M11VhFv8sI642c96PWyxQXgbclbXETeLltdh16uWxZz5uZY14Nm5tjQgyZD2dKDxow9PWi8Fu4tZUPG'
    'thbzux4EDwf9qgcZE3/Wg7q/gjx60GmnnXba0YOOHnT0oKMHHT1obLtf6nB8CPE3PShFiblNiD/oQRBo0I8vepD+0Bn+M5pNPaj5'
    'kB5WL3b0IB3l1V/tr9bi7fNBI8hunqk+P2AtxLvAuJuP1foU4QqyZEo/1IPk01W+DUQC/x94Psif54M+6UHn+aAlc5zngz7rQef5'
    'oKMHnXbaaacdPejoQUcPOnrQ/50e1H+u1N7zQfyhFd/1oMHnNG3rQf2HPW3rQZrxfNWDLvXZQs83Pah8opT6+KNdPUg+DeipPmhq'
    'L8849RE4X/WgzFhFTP5ezKDoGL7rQcC4zKJLzf9ezKDo+KMetKRrHT3o6EFHDzp60NGDTjvtpf0PbHCKpA=='
)


FIELD_WALKS = _unpack(
    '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'
)


MAP_WIDTH = 68
MAP_AREA = MAP_WIDTH * 68
DIRECTIONS = {(0, 1): 1, (1, 1): 2, (1, 0): 3, (1, -1): 4,
              (0, -1): 5, (-1, -1): 6, (-1, 0): 7, (-1, 1): 8}
BLOCK_STAIRS = ((2419, 3077), (2380, 3130))
LADDERS = ((2421, 3073), (2378, 3134))
TRAPDOORS = ((2430, 3082), (2369, 3125))
UNDER_LADDERS = ((2430, 3082), (2369, 3125), (2399, 3099), (2400, 3108))
ROCKS = ((2391, 3101, 48), (2409, 3103, 50))
TUNNEL_SEATS = (0, 2, 10, 12)
STONE_LANES = (((2378, 3084), (2377, 3088)), ((2418, 3125), (2420, 3123)))
SIDE_DOORS = ((2415, 3073), (2385, 3134))
SIDE_EXITS = ((2413, 3073), (2386, 3134))



def tile_index(x, y):
    col = min(MAP_WIDTH - 1, max(0, x - 2366))
    row = min(67, max(0, y - 3070))
    return row * MAP_WIDTH + col


def line_clear(start, dx, dy, layer):
    if layer < 0:
        return True
    row, col = divmod(start, MAP_WIDTH)
    if not (0 <= col + dx < MAP_WIDTH and 0 <= row + dy < 68):
        return False
    idx = layer * MAP_AREA + start
    while dx or dy:
        sx = (dx > 0) - (dx < 0)
        sy = (dy > 0) - (dy < 0)
        if not SHOOT_STEPS[idx] & (1 << (DIRECTIONS[sx, sy] - 1)):
            return False
        idx += sy * MAP_WIDTH + sx
        dx -= sx
        dy -= sy
    return True


def kit(stats, worn, spare=(), *, magic=False, ammo=(0, 0), food=10,
        combo=3, pots=(0, 0, 1, 0, 2, 2), more='', boosts='', curses=False):
    sets = '/'.join(','.join(map(str, group)) for group in (worn, *spare))
    return (f"stats={','.join(map(str, stats))};sets={sets};items=;"
            f"food=385x{food};combo=3144x{combo};pots={','.join(map(str, pots))};"
            f"boosts={boosts};eagle={int(stats[5] >= (76 if curses else 44) and ammo[0] != 0)};"
            f"mystic={int(magic and stats[5] >= (78 if curses else 45))};smite=0;"
            f"ammo={ammo[0]}x{ammo[1]};runes={int(magic and not more)};"
            f"book={'ancient' if magic else 'modern'};quests=;more_runes={more};curses={int(curses)}")



def runners(standard, food):
    # The two miners also carry a pickaxe. Leave room for it and both hand slots.
    miner = standard.replace(f'food=385x{food};', f'food=385x{food-1};', 1)
    return [miner, standard, miner, standard]


TEAMS = {}
STANDS = ((2429, 3074), (2370, 3133))


class Bot:
    made = 0

    def __init__(self):
        self.shared = TEAMS.setdefault(Bot.made // 20, {})
        Bot.made += 1
        self.previous = None
        self.stalled = 0
        self.last_walk = 0
        self.prev_hp = 1.0
        self.tunnel_to = None
        self.mining = -100
        self.mining_spot = None
        self.tunnel_fail = 0
        self.last_cast = -20
        self.flank = None
        self.flank_until = 0

    def team(self, gold, levels, seats):
        recoil = 2550
        if levels == 3500:
            runner = kit((1, 20, 1, 49, 1, 37, 42), (9731, 4091, 4093, 4095, 4097, 11090, recoil),
                         food=12, combo=4, pots=(0, 0, 2, 0, 3, 0))
            mage = kit((1, 20, 1, 63, 1, 1, 94), (1383, 1727, 4101, 4103, 4095, 4097, 9731, recoil),
                       magic=True, food=12, combo=3, pots=(0, 0, 0, 0, 2, 1), more='560x180,565x135,555x140,566x18')
            ranger = kit((1, 20, 1, 68, 70, 1, 20), (9185, 1133, 2495, 2489, 1712, 9731, recoil),
                         ammo=(9243, 355), food=13, combo=4, pots=(0, 0, 0, 2, 1, 1))
            return runners(runner, 12) + [mage] * 3 + [ranger] * 3 + [mage] * 5 + [ranger] * 5
        if levels == 6500:
            more = '560x320,565x270,555x270,566x28'
            common = (1712, 9731, 7462, 4097, 2550)
            runner = kit((1, 60, 1, 94, 74, 45, 44), (9185, 2503, 2497, *common),
                         ammo=(9243, 650), food=11, combo=4, pots=(0, 0, 1, 2, 2, 2))
            guard = kit((1, 70, 1, 99, 1, 45, 99), (6914, 1727, 4712, 4714, 7462, 4097, 9731, 6731),
                        magic=True, more=more)
            mage = kit((1, 41, 1, 78, 70, 45, 94), (6914, 4101, 4103, *common),
                       ((9185, 2503, 2497, *common),), magic=True, ammo=(9243, 400),
                       food=9, combo=3, pots=(0, 0, 1, 1, 0, 1), more=more)
            return runners(runner, 11) + [guard] * 4 + [mage] * 12
        more = '560x510,565x430,555x350,566x60'
        if levels == 10000:
            common = (7462, 1712, 4097, 6731, 6889)
            mage = kit((75, 85, 1, 99, 70, 70, 99), (16329, 20990, 20986, *common),
                       ((9185, 2503, 2497, *common),), magic=True, ammo=(9243, 540),
                       food=8, combo=3, pots=(0, 0, 1, 1, 1, 1), more=more)
            common = (13736, 7462, 6585, 6328, 2550)
            runner = kit((1, 99, 1, 99, 99, 99, 99), (9185, 2503, 2497, *common),
                         ((6914, 20990, 20986, *common),), magic=True, ammo=(9243, 740), food=8,
                         combo=3, pots=(0, 0, 1, 1, 1, 1), more=more)
            lighter = mage.replace('6889', '9731')
            bgear = (20990, 20986, 7462, 1712, 11732, 6731)
            battlemage = kit((75, 85, 83, 96, 1, 60, 99), (16329, 13736, *bgear),
                             ((4151, 14670, *bgear),), magic=True, food=8, combo=3,
                             pots=(1, 1, 1, 0, 0, 1), more=more, boosts='14,15')
            return runners(runner, 8) + [battlemage] * 4 + [lighter] * 6 + [battlemage] * 4 + [mage] * 2
        common = (7462, 6585, 18717, 15663, 16308)
        mage = kit((99,) * 7, (16329, 20990, 20986, *common),
                   ((16012, 18593, 18739, *common),), magic=True, ammo=(9245, 1700),
                   food=8, combo=3, pots=(0, 0, 0, 1, 1, 2), more=more, curses=True)
        runner = kit((99,) * 7, (16012, 18593, 18739, *common),
                     ((16329, 20990, 20986, *common),), magic=True, ammo=(9245, 1700),
                     food=8, combo=3, pots=(0, 0, 0, 1, 1, 2), more=more, curses=True)
        battlemage = kit((99,) * 7, (16329, 20990, 20986, *common),
                         ((19749, 16310, 16311, 7462, 6585, 17759, 15663, 16303),),
                         magic=True, food=7, combo=3, pots=(1, 1, 0, 0, 0, 2),
                         more=more, boosts='48', curses=True)
        return runners(runner, 8) + [battlemage] * 4 + [mage] * 6 + [battlemage] * 4 + [mage] * 2

    def step(self, view):
        c = view.castlewars.array
        if c[2] or c[25] or (view.tick == 0 and not c[1]):
            if c[2]:
                self.tunnel_to = None
                self.tunnel_fail = 0
                self.flank = None
                self.flank_until = 0
            self.last_walk = 0
            return {}
        seat = self.seat
        tick = view.tick
        mask = view.mask
        acts, walks, potions = mask['act'], mask['walk'], mask['potion']
        s = view.self.array
        x, y, z = round(2400 + 32 * c[14]), round(3104 + 32 * c[15]), round(3 * c[16])
        side = int(c[0])
        position = (x, y, z)
        if self.last_walk and position == self.previous and walks[1]:
            self.stalled += 1
        else:
            self.stalled = 0
        self.previous = position
        own_taken, own_dropped, their_safe, their_taken = c[7:11]
        carrying = bool(c[12] or c[13])
        home = bool(c[17])
        room = bool(c[1])
        hp, hp_max = float(s[0]), float(s[1])
        hp_loss = self.prev_hp - hp
        self.prev_hp = hp
        loss = hp_max - hp
        a = {}
        self.last_walk = 0
        walk = 11
        if carrying:
            walk = 11 if c[12] else 12
        elif own_dropped:
            dx, dy, dz = c[19:22]
            if (dz == 0 and max(abs(dx), abs(dy)) <= 0.48) or seat in range(4, 10):
                walk = 13
        elif 4 <= seat < 10:
            walk = 13 if own_taken else (12 if seat < 7 else 17)
        elif their_taken and c[18] and z >= 1:
            walk = 0
        if room and own_taken and 7 <= seat < 9:
            walk = 14
        if c[13] and home and acts[15]:
            a['act'] = 15
        elif acts[1]:
            a['act'] = 1
            walk = 0
        elif c[43] and acts[19] and self.stalled > 4:
            if self.stalled % 13 == 5:
                a['act'] = 19
            walk = 0
        elif acts[2] and room and c[32] < 0.01:
            a['act'] = 2
        elif acts[14] and not carrying and c[69] and c[83] and c[74] <= 1/32 and c[75] < .74:
            a['act'] = 14
        elif acts[2] and not room and (loss > 0.1 or carrying):
            a['act'] = 2

        attackers = c[30] > 0
        seen = bool(c[31])
        danger = attackers or hp_loss > 0.06 or (seen and carrying)
        if mask['food'][1] and (loss > 0.30 or loss > 0.19 and danger):
            a['food'] = 1
            if mask['karambwan'][1] and (loss > .39 or hp < .31 and danger):
                a['karambwan'] = 1
        elif mask['karambwan'][1] and (hp < .42 and danger or loss > .32):
            a['karambwan'] = 1
        elif potions[1] and (loss > .16 and (carrying or hp < .46) or carrying and not seen and s[25] < s[66] + .08):
            a['potion'] = 1
        elif potions[2] and (s[2] < .18 and s[70] > .3 or s[34] and s[28] < .943 and not carrying or s[29] + .03 < s[68]):
            a['potion'] = 2
        elif potions[6] and s[2] < .22 and s[70] > .3:
            a['potion'] = 6
        elif potions[5] and seen and s[29] > .60 and s[29] < s[68] + .06 and not carrying:
            a['potion'] = 5

        # One defender barricades the normal ground stair. Our returning carrier
        # can enter via the supply room's ladder and then take the upper stairs.
        xy = (x, y)
        if seat == 9 and not carrying and not self.shared.get('stairs_blocked') and not own_taken and 'act' not in a:
            if z == 0 and xy == BLOCK_STAIRS[side] and c[42] and acts[9]:
                a['act'] = 9
                self.shared['stairs_blocked'] = True
                walk = 17
            elif c[42]:
                walk = 12
                if not home:
                    walk = 15
            else:
                if z == 0 and acts[9]:
                    a['act'] = 9
                walk = 15
        tunnel = seat in TUNNEL_SEATS
        if tunnel and c[12] and c[18] and z == 0 and not c[48] and not c[50] and self.tunnel_to != side:
            self.tunnel_to = side
        if not carrying and not own_dropped and tunnel and home and tick >= self.tunnel_fail and self.tunnel_to != 1 - side:
            if room or z == 0:
                if seat < 4 and not c[46] and (c[48] or c[50]):
                    walk = 15
                    if z == 0 and acts[11]:
                        a['act'] = 11
                elif c[46] or not c[48] and not c[50]:
                    self.tunnel_to = 1 - side
        if c[47]:
            if a.get('act') == 1:
                return a
            target = self.tunnel_to if self.tunnel_to is not None else side
            for rx, ry, rock in ROCKS:
                if c[rock] and rx - 1 <= x <= rx + 2 and ry - 1 <= y <= ry + 2:
                    if c[46] and acts[11] and (self.mining_spot != xy or tick - self.mining >= 53):
                        a = {'act': 11}
                        self.mining = tick
                        self.mining_spot = xy
                    if c[46]:
                        return a
                    if carrying:
                        target = 3 if y >= 3103 else 2
                    else:
                        target = side
                    break
            tx, ty = UNDER_LADDERS[target]
            if acts[10] and max(abs(x-tx), abs(y-ty)) <= 1:
                a['act'] = 10
                self.tunnel_to = None
                self.tunnel_fail = tick + 75
            elif walks[1]:
                direction = TUNNEL_WALKS[(target + 2) * MAP_AREA + tile_index(x, y)]
                if direction:
                    a['walk'] = direction
                    self.last_walk = direction
            return a
        if z == 0 and self.tunnel_to is not None:
            origin = 1 - self.tunnel_to
            is_origin = home if origin == side else bool(c[18])
            if is_origin:
                tx, ty = TRAPDOORS[origin]
                if acts[10] and max(abs(x-tx), abs(y-ty)) <= 1:
                    a['act'] = 10
                    a.pop('walk', None)
                    return a
                direction = TUNNEL_WALKS[origin * MAP_AREA + tile_index(x, y)]
                if direction and walks[direction]:
                    walk = direction
                if self.stalled > 7:
                    self.tunnel_to = None
                    self.tunnel_fail = tick + 100
            elif not room:
                self.tunnel_to = None
        assault_ladder = False
        if not carrying and z == 0 and c[18] and walk == 11 and self.tunnel_to is None:
            bsx, bsy = BLOCK_STAIRS[1-side]
            stx, sty = x + round(32*c[44]), y + round(32*c[45])
            if (c[44] or c[45] or c[43]) and max(abs(stx-bsx), abs(sty-bsy)) <= 1:
                self.shared['enemy_stair_bar'] = tick
            assault_ladder = tick - self.shared.get('enemy_stair_bar', -500) < 125
        if z == 0 and ((carrying and c[12] and home and self.shared.get('stairs_blocked')) or assault_ladder):
            dest_side = 1 - side if assault_ladder else side
            lx, ly = LADDERS[dest_side]
            if acts[10] and max(abs(x-lx), abs(y-ly)) <= 1:
                a['act'] = 10
                walk = 0
            else:
                direction = LADDER_WALKS[dest_side * MAP_AREA + tile_index(x, y)]
                if direction and self.stalled % 6 != 5:
                    walk = direction
                else:
                    walk = 11 if assault_ladder else 15
        if self.flank is None and z == 0 and tick >= self.flank_until and seat in (1, 3):
            if c[12] and c[18] and (c[30] or seat == 1):
                self.flank = 1 - side, tick
            elif not carrying and home and their_safe and (seat == 1 or tick > 350 and c[4] == 0):
                self.flank = side, tick
        if z == 0 and self.flank is not None:
            origin, started = self.flank
            inside = bool(c[17] if origin == side else c[18])
            door = SIDE_DOORS[origin]
            first_stone, last_stone = STONE_LANES[origin]
            if tick > started + 98 or self.stalled >= 9 or xy == last_stone:
                self.flank = None
                self.flank_until = tick + 115
            elif inside:
                if max(abs(x-door[0]), abs(y-door[1])) <= 1 and acts[3] and not c[28 if origin == side else 29]:
                    a['act'] = 3
                    walk = 0
                elif xy == door or max(abs(x-SIDE_EXITS[origin][0]), abs(y-SIDE_EXITS[origin][1])) <= 1:
                    walk = 7 if origin == 0 else 3
                else:
                    walk = FIELD_WALKS[origin * MAP_AREA + tile_index(x, y)] or walk
            elif acts[17] and max(abs(x-first_stone[0]), abs(y-first_stone[1])) <= 6:
                a['act'] = 17
                walk = 0
            else:
                walk = FIELD_WALKS[(origin + 2) * MAP_AREA + tile_index(x, y)] or walk
        if not seen or room:
            if walk and walks[walk]:
                self.last_walk = walk
                a['walk'] = walk
            return a

        # Visible players are ordered with standard carriers first, then enemies by proximity.
        slots = c[68:68 + 19 * 39].tolist()
        enemies = []
        tiles = {}
        focus = -1
        pray = [0., 0., 0.]
        for i in range(39):
            k = i * 19
            if not slots[k]:
                break
            if slots[k + 1]:
                if not slots[k + 15]:
                    break
                continue
            if slots[k + 16]:
                continue
            dx, dy = round(slots[k + 3] * 32), round(slots[k + 4] * 32)
            d = round(slots[k + 6] * 32)
            if d > 16:
                continue
            if slots[k + 2]:
                focus = i
            if d <= 10:
                w = 5 if slots[k + 14] else 1
                if slots[k + 13]:
                    pray[0] += w * (2 if carrying else 1)
                elif slots[k + 12]:
                    pray[1] += w
                elif d <= 4 or slots[k + 14]:
                    pray[2] += w
            enemies.append((i, k, dx, dy, d))
            tiles[(dx, dy)] = tiles.get((dx, dy), 0) + 1
        prayer_mask = mask['prayer']
        if pray[0] > 0 and prayer_mask[1] and pray[0] >= max(pray[1], pray[2]):
            a['prayer'] = 1
        elif pray[1] > 0 and prayer_mask[2] and pray[1] >= pray[2]:
            a['prayer'] = 2
        elif pray[2] > 0 and prayer_mask[3]:
            a['prayer'] = 3

        if carrying or a.get('act') in (1, 10) or (seat < 4 or self.flank is not None or assault_ladder or self.tunnel_to is not None and z == 0) and walk and not own_dropped:
            if walk and walks[walk]:
                self.last_walk = walk
                a['walk'] = walk
            return a

        magic = s[34] and s[28] > .925 and (s[31] or s[32])
        ranged = view.kit.array[6] > .5
        melee = view.kit.array[7] > .5 and s[65] > .65
        if not (magic or ranged or melee) or not enemies or (seat == 9 and not self.shared.get('stairs_blocked') and not own_taken):
            if walk and walks[walk]:
                self.last_walk = walk
                a['walk'] = walk
            return a
        maybe_cast = tick - self.last_cast >= 3
        if melee and potions[4] and abs(s[24]-s[65]) < .08 and 'potion' not in a:
            a['potion'] = 4
        elif melee and potions[3] and abs(s[23]-s[64]) < .08 and 'potion' not in a:
            a['potion'] = 3
        if z == 0:
            layer = int(c[26 + side]) + 2 * int(c[27 - side])
        elif z == 3:
            layer = 6 + int(not c[6 if side == 0 else 9]) + 2 * int(not c[9 if side == 0 else 6])
        else:
            layer = z + 3 if z > 0 else -1
        here = tile_index(x, y)
        best, value = None, -1000
        for i, k, dx, dy, d in enemies:
            distance_squared = dx * dx + dy * dy
            if distance_squared > (100 if magic else ((64 if self.gold is None else 49) if ranged else 16)):
                continue
            if not line_clear(here, dx, dy, layer):
                continue
            carrier = slots[k + 15]
            melee_threat = slots[k + 11] and d <= 2
            n = tiles[(dx, dy)]
            if magic and len(tiles) > 1:
                n += sum(tiles.get((dx + vx, dy + vy), 0) for vx, vy in DIRECTIONS)
            score = (4.5 * min(n, 7) if magic else 0) - d * .9 - 6 * slots[k + 7]
            score += 80 * carrier + 5 * slots[k + 14] + 2 * melee_threat
            if melee and abs(dx) + abs(dy) <= 1:
                score += 12
            if magic and slots[k + 10]:
                score -= 3
            if score > value:
                value = score
                best = i, k, dx, dy, d, n, carrier, distance_squared
        if best is not None:
            i, k, dx, dy, d, n, carrier, d2 = best
            b = view.build.array
            ice = not slots[k + 17] and (i != focus or view.fight.opp_freeze_immunity == 0)
            want_ice = ice and (carrier or not slots[k + 10] or n >= 3)
            pick_magic = magic and (want_ice or n >= 2 or hp < hp_max - .13
                                    or not ranged or slots[k + 9] or d2 > 49
                                    or i == focus and b[11] * b[12] > .75 * b[9] * b[10]
                                    or not slots[k + 10] and not slots[k + 13])
            close = abs(dx) + abs(dy) <= 1
            if melee and (close or carrier and slots[k + 17] and d2 <= 20 and not s[30]) and (n <= 3 or not pick_magic or slots[k+10]):
                a.update(attack=3, melee=1, target=i + 1)
                return a
            if s[5] <= 0 and d2 <= 100 and pick_magic and maybe_cast:
                spell = 1 if (want_ice and s[31] and s[28] >= .9494) or not s[32] else 2
                self.last_cast = tick
                a.update(attack=1, mage=spell, target=i + 1)
                return a
            if ranged and d2 <= (64 if self.gold is None else 49) and (not pick_magic or (not maybe_cast or s[36]) and (walk == 0 or attackers or carrier or 4 <= seat < 10)):
                a.update(attack=2, target=i + 1)
                return a
            if carrier and walks[9] and i == focus:
                walk = 9
            elif carrier and walks[13]:
                a['target'] = i + 1
                walk = 13
        elif own_taken and enemies and slots[enemies[0][1] + 15]:
            a['target'] = enemies[0][0] + 1
            walk = 13
        if walk and walks[walk]:
            self.last_walk = walk
            a['walk'] = walk
        return a
