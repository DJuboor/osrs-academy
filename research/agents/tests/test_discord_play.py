"""What the Discord player's code does between two model calls, on situations from its live logs: the results here have the
world's own shape and words, and the assertions count the model calls they take."""

import json

from test_discord_player import World, play_of, use, voice  # noqa: F401

from agent import discord_player as dp

TUTORIAL = {
    "text": "Getting started | To start the tutorial use your left mouse button to click on the | OSRS Academy Guide in this"
    " room. He is indicated by a flashing | yellow arrow above his head. If you can't see him, use your | keyboard's arrow"
    " keys to rotate the view.",
    "canContinue": True,
    "chatbox": 372,
    "interface": 771,
}
ROMEO = [
    "Romeo | I heard Juliet had died. Terrible business.",
    "Romeo | Her cousin and I are getting on well though. Thanks | for your help.",
]


class Live(World):
    """A world whose time passes in the calls: work started gives what it gives some ticks later, and `busy` is empty
    meanwhile, as the live world has it for skilling."""

    def __init__(self):
        super().__init__()
        self.tick, self.due, self.pages, self.legs = 0, [], [], []
        self.pack = [{"name": "Tinderbox", "count": 1}]

    def count(self, name):
        return sum(i["count"] for i in self.pack if i["name"] == name)

    def put(self, name, n):
        row = next((i for i in self.pack if i["name"] == name), None)
        if row is None:
            self.pack = [*self.pack, {"name": name, "count": n}]
        else:
            self.pack = [
                i | {"count": i["count"] + n} if i is row else i
                for i in self.pack
                if i is not row or row["count"] + n
            ]

    def call(self, name, args):
        if name not in ("observe", "wait_event", "dialogue_continue", "travel_to", "interact", "use_item"):
            return super().call(name, args)
        self.calls.append((name, args))
        out = {}
        if name == "wait_event":
            took = args["maxTicks"]
            if (
                self.due
                and self.due[0][0] <= self.tick + took
                and "inventory_full" in args["kinds"]
                and self.full(1)
            ):
                took = self.due[0][0] - self.tick
            self.pass_(took)
            out["reason"] = "event" if self.full() and "inventory_full" in args["kinds"] else "timeout"
        else:
            self.pass_(0 if name == "observe" else 3)
        if name == "dialogue_continue" and len(self.pages) > 1:
            self.pages.pop(0)
        elif name == "dialogue_continue" and self.pages and not self.pages[0].get("interface"):
            self.pages = []
        if name == "travel_to":
            (self.x, self.y), result = self.legs.pop(0)
            out["result"] = result
        if name == "interact" or name == "use_item":
            if error := self.do(name, args):
                return error
            out["result"] = "idle"
        self.seq += 1
        said, self.messages = self.messages, [] if name == "observe" else self.messages
        return json.dumps({
            "username": "pip", "x": self.x, "y": self.y, "z": 0, "hitpoints": 10, "maxHitpoints": 10, "busy": [], "action": None,
            "open": self.pages[0] if self.pages else None, "messages": said, "events": [], "seq": self.seq, "effects": {},
            "skills": {"Woodcutting": {"level": 5, "max": 5, "xp": self.xp}}, "inventory": self.pack, "place": {"name": "Lumbridge"},
            "freeSlots": 28 - sum(i["count"] for i in self.pack), "nearby": {"npcs": [], "objects": [], "items": [], "players": []},
        } | out)  # fmt: skip

    def full(self, more=0):
        return sum(i["count"] for i in self.pack) + more >= 28

    def pass_(self, ticks):
        self.tick += ticks
        while self.due and self.due[0][0] <= self.tick:
            self.due.pop(0)
            self.put("Logs", min(4, 28 - sum(i["count"] for i in self.pack)))
            self.xp += 100
            self.messages = [*self.messages, "You get some logs."]

    def do(self, name, args):
        if name == "interact":
            self.messages = [*self.messages, "You swing your axe at the tree..."]
            self.due = [(self.tick + 14, "Logs")]
            return None
        if not self.count("Logs"):
            return 'error: no "Logs" in your inventory'
        if self.x == 3201:
            self.messages = [*self.messages, "You can't light a fire here."]
            return None
        self.put("Logs", -1)
        self.x, self.xp = self.x - 1, self.xp + 40
        self.messages = [*self.messages, "The fire catches and the logs begin to burn."]
        return None


END = use("finish", reached=True, line="Done.")


def played(tmp_path, voice, world, *script):  # noqa: F811
    play, _, client = play_of(tmp_path, voice, world, [*script, END])
    assert play.run().kind == "done"
    results = [c["content"] for m in client.sent[-1]["messages"] if m["role"] == "user" and isinstance(m["content"], list)
               for c in m["content"] if c["type"] == "tool_result"]  # fmt: skip
    return client, results


def test_a_box_that_cannot_move_is_clicked_once(tmp_path, voice):  # noqa: F811
    world = Live()
    world.pages = [TUTORIAL]
    _, (told,) = played(tmp_path, voice, world, use("dialogue_continue"))
    assert len(world.did("dialogue_continue")) == 2 and '"stuck"' in told  # it took 31 clicks and 37 seconds


def test_a_conversation_is_still_paged_to_its_end(tmp_path, voice):  # noqa: F811
    world = Live()
    world.pages = [{"text": t, "canContinue": True, "chatbox": 241} for t in ROMEO]
    _, (told,) = played(
        tmp_path, voice, world, use("dialogue_continue", times=5)
    )  # an argument it was refused for
    assert "getting on well though" in told and '"open":null' in told and "stuck" not in told


def test_the_whole_supply_is_burnt_in_one_call(tmp_path, voice):  # noqa: F811
    world = Live()
    world.put("Logs", 24)
    world.x = 3300
    client, (told,) = played(
        tmp_path, voice, world, use("use_item", item="Tinderbox", target="Logs x24", times=60)
    )
    assert world.count("Logs") == 0 and len(client.sent) == 2  # a model call a log, it took
    assert json.loads(told)["did"] == "24 times" and "in your inventory" in json.loads(told)["ended"]
    assert json.loads(told)["messages"] == ["The fire catches and the logs begin to burn. (24 times)"]
    assert len(world.did("wait_event")) <= 1  # a fire is lit at once: only the first is waited on


def test_burning_stops_where_nothing_can_be_lit(tmp_path, voice):  # noqa: F811
    world = Live()
    world.put("Logs", 24)
    world.x = 3204
    _, (told,) = played(tmp_path, voice, world, use("use_item", item="Tinderbox", target="Logs", times=60))
    assert json.loads(told)["did"] == "5 times" and json.loads(told)["ended"] == "it changed nothing twice"
    assert "can't light a fire here" in told


def test_a_pack_is_filled_in_one_call(tmp_path, voice):  # noqa: F811
    world = Live()
    chop = use("interact", target="Tree", option="Chop down", x=3264, y=3225, times=60)
    client, (told,) = played(tmp_path, voice, world, chop)
    assert world.count("Logs") == 27 and len(client.sent) == 2  # chop and wait, seven times over, it took
    assert json.loads(told)["ended"] == "the pack is full"


def test_a_wait_lasts_while_something_happens_and_no_longer(tmp_path, voice):  # noqa: F811
    world = Live()
    wait = use("wait_event", kinds=["inventory_full", "level_up"], maxTicks=90)
    _, (told,) = played(tmp_path, voice, world, wait)
    assert (
        world.tick <= 2 * dp.Play.SLICE + 3 and "nothing is going on" in told
    )  # it waited 90 ticks standing still
    world = Live()
    _, (_, told) = played(tmp_path, voice, world, use("interact", target="Tree", option="Chop down"), wait)
    assert world.count("Logs") == 4 and "You get some logs." in told  # `busy` was empty all along


def test_a_wait_outlasts_a_fight_and_wakes_for_danger(tmp_path, voice):  # noqa: F811
    world = Live()
    looks, hurt = world.call, []

    def call(name, args):
        text = looks(name, args)
        if name != "observe":
            return text
        fight = {"state": "running" if world.tick < 200 else "ended", "kills": world.tick // 40}
        value = json.loads(text) | {"your_fight": fight} | ({"hitpoints": 4} if hurt else {})
        return json.dumps(value)

    world.call = call
    wait = use("wait_event", kinds=["idle"], maxTicks=90)
    client, _ = played(tmp_path, voice, world, wait)
    assert world.tick >= 200 and len(client.sent) == 2
    assert all("idle" not in a["kinds"] for a in world.did("wait_event")[:3])  # it is idle between two kills
    world.tick = 0
    hurt.append(1)
    _, (told,) = played(tmp_path, voice, world, wait)
    assert "under half" in told and world.tick <= dp.Play.SLICE


def test_a_long_trip_is_one_call_and_a_stuck_one_ends(tmp_path, voice):  # noqa: F811
    world = Live()
    world.legs = [((3238, 3262), "in_progress"), ((3203, 3340), "in_progress"), ((3210, 3424), "arrived")]
    client, (told,) = played(tmp_path, voice, world, use("travel_to", x=3211, y=3425))
    assert len(client.sent) == 2 and '"arrived"' in told and world.legs == []  # three model calls, it took
    world.legs = [((3210, 3424), "in_progress")] * 12
    played(tmp_path, voice, world, use("travel_to", x=3300, y=3425))
    assert len(world.legs) == 11


def test_a_trip_that_passes_a_risk_place_stops_there(tmp_path, voice):  # noqa: F811
    world = Live()
    world.legs = [((3100, 3560), "in_progress"), ((3210, 3424), "arrived"), ((3210, 3424), "arrived")]
    play, _, client = play_of(tmp_path, voice, world, [use("travel_to", x=3211, y=3425)])
    assert play.run().kind == "danger" and len(client.sent) == 1


def test_a_pause_is_seen_between_two_actions(tmp_path, voice):  # noqa: F811
    world = Live()
    world.put("Logs", 24)
    world.x = 3300
    halt = lambda: "halt" if world.count("Logs") <= 20 else None
    burn = use("use_item", item="Tinderbox", target="Logs", times=60)
    play, _, _ = play_of(tmp_path, voice, world, [burn], halt=halt)
    assert play.run().kind == "halt" and world.count("Logs") == 20


def test_every_repeat_goes_through_the_guard(tmp_path, voice):  # noqa: F811
    world = Live()
    world.put("Logs", 1)
    world.guides = {"Logs": 900}
    looks = world.call

    def call(name, args):  # a man who takes a log worth 900 coins, and there is always another
        if name == "use_item":
            world.calls.append((name, args))
            world.xp += 1
            return json.dumps({"result": "idle"})
        value = looks(name, args)
        return (
            json.dumps(json.loads(value) | {"nearby": {"npcs": [{"name": "Bob"}], "players": []}})
            if name == "observe"
            else value
        )

    world.call = call
    _, (told,) = played(tmp_path, voice, world, use("use_item", item="Logs", target="Bob", times=60))
    assert len(world.did("use_item")) == 20_000 // 900 and "refused" in json.loads(told)["ended"]


def test_a_banknote_is_never_used_for_the_thing(tmp_path, voice):  # noqa: F811
    world = Live()
    notes = {"name": "Logs", "id": 1512, "count": 80, "noted": True}
    world.pack = [{"name": "Tinderbox", "id": 590, "count": 1}, notes]
    light = use("use_item", item="Tinderbox", target="Logs")
    _, (told,) = played(tmp_path, voice, world, light)
    assert "as banknotes only" in told and not world.did(
        "use_item"
    )  # "Nothing interesting happens", 14 times in 98
    world.pack = [*world.pack, {"name": "Logs", "id": 1511, "count": 1}]
    play, _, _ = play_of(tmp_path, voice, world, [light, END])
    play.run()
    assert world.did("use_item")[-1]["target"] == "Logs (1511)"


def test_names_copied_from_a_list_are_the_games_again():
    for wrote, name, tile in (
        ("Logs x52", "Logs", None),
        ("Logs (noted)", "Logs", None),
        ("Coins x1,250 (noted)", "Coins", None),
        ("Crate at 3215,3419", "Crate", (3215, 3419)),
        ("Goblin (level 2) at 3245,3240 in combat: Attack", "Goblin", (3245, 3240)),
        ("all but Tinderbox, Logs x5, Bronze axe", "all but Tinderbox, Logs, Bronze axe", None),
        ("Amulet of glory(4)", "Amulet of glory(4)", None),
        ("Logs (1511)", "Logs (1511)", None),
        ("Mox", "Mox", None),
    ):
        assert dp.named(wrote) == (name, tile)


def test_a_full_pack_is_a_short_list():
    rows = [
        *[{"name": "Logs", "id": 1511, "count": 1}] * 20,
        {"name": "Logs", "id": 1512, "count": 96, "noted": True},
    ]
    assert json.loads(dp.for_model(json.dumps({"inventory": rows}), 5000))["inventory"] == [
        "Logs x20",
        "Logs x96 (noted)",
    ]


def test_all_quests_fit_in_what_the_model_reads():
    rows = [
        {"quest": f"Quest {i}", "slug": f"quest/{i}", "state": "done" if i % 2 else "not started"}
        for i in range(160)
    ]
    seen = json.loads(dp.for_model(json.dumps({"questPoints": 273, "quests": rows}), 5000))
    assert seen["quests"]["done"] == 80 and len(seen["quests"]["not started"]) == 80
