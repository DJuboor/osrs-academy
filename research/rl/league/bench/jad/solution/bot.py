# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The jad baseline, held at 1000: the scripted Jad plan (after rs_rl.caves.SurvivalBaseline's) on the bot view.

It flicks: the overhead Jad's swing animation names (the telegraph) goes up on the tick the swing lands (the overhead is
read as it lands), every overhead off between, so a tick late is a hit taken; Eagle Eye on; hits each healer once (a hit
healer turns on the player and stops healing), then Jad; a brew under half hitpoints (a shark with none), a restore
under 30% prayer or with Ranged drained, the ranging potion while it raises something."""

PRAYERS = {"jad_melee": 1, "jad_ranged": 2, "jad_magic": 3}  # the prayer head's protect from melee, missiles, magic
ON = {1: "protect_melee", 2: "protect_missiles", 3: "protect_magic"}
KINDS = ("jad", "yt_hurkot", "ket_zek", "yt_mejkot", "tok_xil", "tz_kek", "tz_kek_small", "tz_kih", "corp", "core")


class Bot:
    def step(self, view):
        s, t, n, mask = view.self, view.telegraph, view.npcs, view.mask
        a = {}
        up = [k for k in range(1, 9) if n[f"npc{k}_present"] > 0.5]
        kind = lambda k: next((c for c in KINDS if n[f"npc{k}_{c}"] > 0.5), None)  # noqa: E731
        target = 0
        if t.jad_present > 0.5:
            overhead = next((PRAYERS[c] for c in PRAYERS if t[c] > 0.5), 0)
            if overhead and round(t.ticks_to_land * 8) == 0:  # the swing lands this tick
                if s[ON[overhead]] < 0.5 and mask["prayer"][overhead]:
                    a["prayer"] = overhead
            elif any(s[c] > 0.5 for c in ON.values()) and mask["prayer"][4]:
                a["prayer"] = 4
            healer = next((k for k in up if kind(k) == "yt_hurkot" and n[f"npc{k}_distracted"] < 0.5), None)
            target = healer or next((k for k in up if kind(k) == "jad"), 0)
        if s.boost_on < 0.5 and mask["boost"][1]:
            a["boost"] = 1
        hp = s.hitpoints
        wants = ((2, hp < 0.5), (1, hp < 0.5), (3, s.prayer < 0.3 or s.ranged < 0.95), (4, s.ranged * 99 < 100))
        a["consume"] = next((k for k, want in wants if want and mask["consume"][k]), 0)
        if target and mask["attack"][target]:
            a["attack"] = target
        return a
