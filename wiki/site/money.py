"""Coin values worked out the way this world's engine pays them, from the knowledge store's item values and shops, so a
money page's numbers are the game's.

    {{Price|bot buys|Yew logs}}                                one number for one item; the measures are in MEASURES
    {{Profit|bots|Yew longbow|Yew logs|Bow string}}            coins a product makes at a sink, less inputs bought from the bots
    {{Profit|alch|Rune 2h sword|per 5}}                        ... times 5 (an inventory, a trip)

What pays what (ItemDefinition.getAlchemyValue, Shop.getGPSell, platform.market.BotMarket and Classes): high alchemy
rint(60% of value), low alchemy rint(40%), each at most the world's alch_payout_cap. The engine works alchemy from the
lower of the cache's own value and the value here (Batching.alchemyBase); the knowledge store holds only the value here,
so an item the market remap valued above its cache value (a whip: 1,480,000 here, 120,001 in the cache) is shown alching
for more than it does until the store carries the cache value. A shop pays its alchemy value for the first one over its
stock and 3% less of the value that payout came from for each one more it holds, down to ten less; a general store pays
low alchemy (Bandit Duty Free too), keeps what it is sold, and an item it doesn't stock starts from none held, so every
one after the first pays less, down to a quarter of low alchemy. Those figures depend on the cap, so they are stored as
world.py formulas (⟦alch(1,58000,236,1)⟧) and filled in for the asking world; the rest are plain numbers. A batched
product (summoning pouches, bars, herb potions and their mixes; the knowledge store's batchPriced) is worth its value
divided by the world's batch (platform.scaling.Batching), so its figures are formulas too, a making action's batched inputs
are charged at the bots' ask for that divided value, and the inputs one making action buys are spread over the batch it
makes.

The bots price an item by its class (Classes.kind; BotMarket.cls):
- a commodity they always sell at 1.25x the guide and buy at the world's share of it (ge_bot_bid; 0.8 at prod); a coin
  shop's price is the item's value, so for a shop's stock that is 1.25x and 0.8x the shop's price;
- earned gear they sell only at the world's ge_bot_premium times the guide (3 at prod) and buy at the same share;
- the rest (untradeables, coins, Stealing Creation and uncharged Fist of Guthix gear, a guide outside 1 to 1,000,000)
  they neither buy nor sell.
Every purchase is capped at the world's hourly cap in coins of each item from each account (ge_bot_hourly_cap; at most
5,000 items, one of a dearer item while the bid for one is within the cap), a shop's stock included.

The knowledge store has no class field, so kind() reads it from the facts it has, with Classes' own name patterns. It
can't see the item configs' rare flag (an unworn rare-flagged drop is taken as a commodity; a worn one falls to earned
anyway) or the exchange sets (a set is classed by its own name and slot, not its parts, and priced at its own value, not
the sum of its parts'). These figures take the guide at the value, where it starts; trades between players move the
live guide.

render.Context hands a template its values only, so arguments are recognised by what they are. An item the world
doesn't have stops the build.
"""

from __future__ import annotations

import re
from typing import NamedTuple

from world import formula, num

NATURE = "Nature rune"  # one per High Level Alchemy cast, bought at a rune shop for its value
ASK, BID = 1.25, 0.8  # platform.market.BotMarket; BID is prod's ge_bot_bid, the world's own is world.py's
MAX_GUIDE = 1_000_000  # the bots' bid share, premium, hourly cap and payout cap are world dials (world.py)
TRIP = 28  # a full inventory, for the "28" measures
NEVER, COMMODITY, EARNED = 0, 1, 2  # Classes.Kind
BOUGHT_ONLY = 3  # earned gear whose guide is over MAX_GUIDE: bought (one an hour), never sold (BotMarket.cls buying)
DISCONTINUED = {962, 1038, 1040, 1042, 1044, 1046, 1048, 1050, 1053, 1055, 1057, 1959, 1961, 981, 1989}  # BotMarket.DISCONTINUED

# platform.market.Classes, as written there
UNOPENED_SHOPS = {182, 183, 184, 185}  # stock lists no NPC opens
AMMO_SLOT = 13
STEALING_CREATION = range(14122, 14432)
_POISON = r"( ?\((p|p\+|p\+\+|kp)\))?"
METAL = re.compile(r"(Bronze|Br'ze|Iron|Steel|Black|Mithril|Mith|Adamant|Adam|Rune|Runite) (dagger|sword|longsword|scimitar|mace|warhammer|"
                   r"battleaxe|2h sword|halberd|spear|hasta|claws|pickaxe|axe|med helm|full helm|chainbody|platebody|platelegs|plateskirt|sq shield|"
                   r"kiteshield|boots|crossbow|c'bow|knife|dart|javelin|jav'n|thrownaxe)" + _POISON)
SKILLED = re.compile(r"(Green|Blue|Red|Black) d'hide (body|chaps|vamb)|(Green|Blue|Red|Black) spiky vambs|Spiky vambraces|Snakeskin .+|"
                     r"Splitbark [a-z]+|Frog-leather .+|Yak-hide armour|.+ (longbow|shortbow)|((Air|Water|Earth|Fire|Lava|Mud|Steam) )?[Bb]attlestaff|"
                     r"(.+ )?[Tt]iara|(Sapphire|Emerald|Ruby|Diamond|Dragonstone|Dragon|Onyx|Gold|Opal|Jade|Topaz|Silver) (ring|necklace|amulet|ammy|bracelet)|"
                     r"Ring of (recoil|duelling|forging|life|wealth)|(Games|Skills|Binding|Phoenix|Berserker) necklace|(Combat|Regen) bracelet|Bracelet of clay|"
                     r"Amulet of (glory|magic|defence|strength|power|fury)|(Castlewar|Inoculation|Forinthry) brace|.+ camo (top|legs)|(Graahk|Kyatt|Larupia) .+|"
                     r".+ salamander|Swamp lizard|(Red )?[Cc]hinchompa|Spott(ed|ier) cape|Gloves of silence|Strung rabbit foot|.+ blackjack(\([od]\))?|.+ machete|"
                     r"Chisel|Rope|Flowers|Beer glass|Grain|.+ logs|Mud pie|Paintbrush|Pickaxe handle|Oyster pearls?|Thatch spar .+|Smouldering .+|Granite \(.+\)|Picture")
EARNED_NAMES = re.compile(r"Godsword (blade|shard \d)|Shield left half|(Saradomin|Zamorak|Guthix|Armadyl|Bandos|Ancient) page \d|.+ firelighter|Purple sweets")
UNCHARGED = re.compile(r".+ 0")
BARROWS = re.compile(r"(Ahrim|Dharok|Guthan|Karil|Torag|Verac)'s .+")
CHARGES = re.compile(r"\s?\(\d+\)$")


class Item(NamedTuple):
    name: str
    value: int
    shop_stocks: bool = False  # a coin shop a player can open lists it, even at no stock: a commodity
    shop_pays_high: bool = False  # one of those is a specialist shop paying high alchemy
    priced: int = 0  # world.value_here: 1 priced per unit of a batch, 2 also made a batch at a time
    slug: str = ""  # its knowledge store page
    id: int = 0  # its lowest item id, the one the live prices are keyed by
    kind: int = COMMODITY  # its class to the bots (kind())

    def pays(self, fn: str, *head: float, less: float = 0, per: int = 1, inputs: float = 0, bought: tuple = ()) -> str:
        """A world formula for coins from it, less coins and the inputs of making it (plain coins, and batched inputs as
        cost's triples), times per."""
        if self.priced:
            return formula(fn, *head, less, per, self.priced, inputs, *bought)
        return formula(fn, *head, less + inputs, per, *((0, 0, *bought) if bought else ()))

    @property
    def ask(self) -> int | str | None:
        """What the bots always sell it for, in any amount (BotMarket.ask): 1.25x the guide for a commodity, a plain
        number; a batched product's (1.25x its divided value) and earned gear's (the world's premium) are world formulas;
        None where they don't sell it."""
        if self.kind in (NEVER, BOUGHT_ONLY):
            return None
        if self.priced or self.kind == EARNED:
            return formula("bot_ask", self.value, self.priced, self.kind)
        return max(1, int(self.value * ASK))

    def bid(self, inputs: float = 0, per: int = 1, bought: tuple = ()) -> str:
        """What the bots pay for it (BotMarket.bid), less the inputs of making it, times per: the world's share of the
        guide (of a batched product's divided value), a world formula; nothing where they don't buy it."""
        if self.kind == BOUGHT_ONLY:
            return self.pays("rare_bid", self.value, inputs=inputs, per=per, bought=bought)
        return self.pays("bot_bid", self.value if self.kind != NEVER else 0, inputs=inputs, per=per, bought=bought)

    @property
    def cap(self) -> str:
        """How many of it the bots buy from one account an hour, a world formula (BotMarket.capPerHour); a dash where
        they don't buy it."""
        if self.kind == BOUGHT_ONLY:
            return formula("rare_cap")
        return "—" if self.kind == NEVER else formula("bot_cap", self.value, self.priced)


def cost(inputs: list[tuple[Item, float]]) -> tuple[float, tuple[float, ...]]:
    """Inputs bought from the bots, as count per item: the coins for plain commodities, and the batched ones and earned
    gear as count, value, priced, kind quads for world.coins, whose ask depends on the world. An input the bots don't
    sell stops the build."""
    if never := [it.name for it, _ in inputs if it.kind in (NEVER, BOUGHT_ONLY)]:
        raise ValueError(f"Profit: the bots don't sell {', '.join(never)}")
    plain = sum(n * it.ask for it, n in inputs if not it.priced and it.kind != EARNED)
    return plain, tuple(x for it, n in inputs if it.priced or it.kind == EARNED for x in (n, it.value, it.priced, it.kind))


def _shops(pages: list[dict]) -> dict[str, dict]:
    """The coin shops a player can open, by slug (one taking tokkul, or a stock list no NPC opens, doesn't count)."""
    return {p["slug"]: p for p in pages if p.get("kind") == "shop" and "currency" not in p.get("facts", {})
            and not UNOPENED_SHOPS & {int(i) for i in p.get("ids", []) if str(i).isdigit()}}


def kind(p: dict, shop_stocks: bool) -> int:
    """Its class to the bots: the engine's own (Classes.kind, dumped as botKind: shops, rare flags and exchange sets
    included), with BotMarket's rule over MAX_GUIDE on top; an older store without it falls back on Classes.classify's
    rules as far as its facts go."""
    f, name, ids = p.get("facts", {}), p.get("name") or "", [int(i) for i in p.get("ids", []) if str(i).isdigit()]
    if f.get("botKind") in ("NEVER", "COMMODITY", "EARNED"):
        k = {"NEVER": NEVER, "COMMODITY": COMMODITY, "EARNED": EARNED}[f["botKind"]]
        if k == NEVER or (f.get("value") or 0) < 1:
            return NEVER
        if f["value"] > MAX_GUIDE:
            return BOUGHT_ONLY if k == EARNED and not DISCONTINUED & set(ids) else NEVER
        return k
    if not f.get("tradeable") or 995 in ids or (f.get("value") or 0) < 1:
        return NEVER
    if f["value"] > MAX_GUIDE:  # the bots still buy earned gear over the limit, one an hour, and never sell it
        k = kind({**p, "facts": {**f, "value": MAX_GUIDE}}, shop_stocks)
        return BOUGHT_ONLY if k == EARNED and not DISCONTINUED & set(ids) else NEVER
    if any(i in STEALING_CREATION for i in ids) or (UNCHARGED.fullmatch(name) and not BARROWS.fullmatch(name)):
        return NEVER
    if shop_stocks:
        return COMMODITY
    if EARNED_NAMES.fullmatch(name):
        return EARNED
    slot = f.get("equipSlot")
    if slot is None or slot < 0 or SKILLED.fullmatch(CHARGES.sub("", name)):
        return COMMODITY
    if name.startswith("Dragon "):
        return EARNED
    return COMMODITY if slot == AMMO_SLOT or METAL.fullmatch(name) else EARNED


def _item(p: dict, shops: dict[str, dict]) -> Item:
    sold = [shops[l["to"]] for l in p.get("links", []) if l.get("rel") == "sold_at" and l["to"] in shops]
    f = p.get("facts", {})
    return Item(p["name"], f.get("value") or 0, bool(sold), any(s["facts"].get("highAlch") and not s["facts"].get("general") for s in sold),
                2 if f.get("batched") else 1 if f.get("batchPriced") else 0, p["slug"],
                min((int(i) for i in p.get("ids", []) if str(i).isdigit()), default=0), kind(p, bool(sold)))


def index(pages: list[dict]) -> dict[str, Item]:
    """Item name (case folded) -> its prices, the lowest item id where several items share a name."""
    shops = _shops(pages)
    best: dict[str, tuple[int, Item]] = {}
    for p in pages:
        ids = [int(i) for i in p.get("ids", []) if str(i).isdigit()] if p.get("kind") == "item" else []
        if not ids or (p["name"].casefold() in best and min(ids) >= best[p["name"].casefold()][0]):
            continue
        best[p["name"].casefold()] = (min(ids), _item(p, shops))
    return {k: it for k, (_, it) in best.items()}


def on_exchange(p: dict) -> bool:
    """Whether the Grand Exchange trades it: a tradeable item with a value (Values.ensureGuides), not coins."""
    f = p.get("facts", {})
    return p.get("kind") == "item" and bool(f.get("tradeable")) and (f.get("value") or 0) >= 1 and "995" not in map(str, p.get("ids", []))


def prices(pages: list[dict]) -> dict[str, Item]:
    """Slug -> prices, for every item page the Grand Exchange trades."""
    shops = _shops(pages)
    return {p["slug"]: _item(p, shops) for p in pages if on_exchange(p)}


def exchange(it: Item, style: int = 0) -> list[tuple[str, str]]:
    """An item's Grand Exchange prices as served: the guide, what the bots always sell it for, and what they pay; each
    the world's live figure where it serves prices, else the engine's starting one. style as world.ge_bid's."""
    return [("guide", formula("ge_guide", it.id, it.value)), ("bots sell", formula("ge_ask", it.id, it.value, it.priced, it.kind, style)),
            ("bots pay", formula("ge_bid", it.id, 5 if it.kind == BOUGHT_ONLY else int(it.kind != NEVER), it.value, it.priced, style))]


MEASURES = {  # item, a nature rune's cost -> the figure as served
    "value": lambda it, nat: formula("priced", it.value) if it.priced else fmt(it.value),
    "shop": lambda it, nat: it.pays("alch", 0, it.value),
    "high alch": lambda it, nat: it.pays("alch", 1, it.value),
    "alch profit": lambda it, nat: it.pays("alch", 1, it.value, less=nat),
    "bot buys": lambda it, nat: it.bid(),
    "bot sells": lambda it, nat: "—" if it.ask is None else it.ask if isinstance(it.ask, str) else fmt(it.ask),
    "bot trip": lambda it, nat: it.bid(0, TRIP),
    "bot cap": lambda it, nat: it.cap,
    # a shop pays less for each one it holds over its stock, and a general store keeps what it's sold: 28 in a row
    "general 28": lambda it, nat: formula("shop_run", 0, it.value, TRIP, it.priced),
    "high shop 28": lambda it, nat: formula("shop_run", 1, it.value, TRIP, it.priced),
}
SINKS = {  # product, a nature rune's cost, inputs bought (money.cost), times -> the profit as served
    "bots": lambda it, nat, inputs, per: it.bid(inputs[0], per, inputs[1]),
    "alch": lambda it, nat, inputs, per: it.pays("alch", 1, it.value, less=nat, inputs=inputs[0], per=per, bought=inputs[1]),
    "shop": lambda it, nat, inputs, per: it.pays("alch", 0, it.value, inputs=inputs[0], per=per, bought=inputs[1]),
    "high shop": lambda it, nat, inputs, per: it.pays("alch", 1, it.value, inputs=inputs[0], per=per, bought=inputs[1]),
}


def fmt(n: float | None) -> str:
    """A plain figure as served: 12,500 or 2.4 (inputs spread over the items an action makes), or "no limit"."""
    return "no limit" if n is None else num(n)


def template(pages: list[dict]):
    """The ctx.data hook for render.Context."""
    items = index(pages)

    def item(s: str) -> Item:
        if s.casefold() not in items:
            raise ValueError(f"Price/Profit: no item {s!r} in this world")
        return items[s.casefold()]

    def data(name: str, args: list[str]) -> str | None:
        if name not in ("price", "profit"):
            return None
        nat = item(NATURE).value
        args = [a.strip() for a in args if a.strip()]
        if name == "price":
            measure = next((a.lower() for a in args if a.lower() in MEASURES), None)
            names = [a for a in args if a.lower() not in MEASURES]
            if measure is None or len(names) != 1:
                raise ValueError(f"Price: needs a measure ({', '.join(MEASURES)}) and one item; got {args}")
            return MEASURES[measure](item(names[0]), nat)
        sink = next((a.lower() for a in args if a.lower() in SINKS), None)
        per = next((int(m[1]) for a in args if (m := re.fullmatch(r"per (\d+)", a.lower()))), 1)
        rest = [a for a in args if a.lower() not in SINKS and not re.fullmatch(r"per \d+", a.lower())]
        if sink is None or not rest:
            raise ValueError(f"Profit: needs a sink ({', '.join(SINKS)}) and a product; got {args}")
        bought = []
        for a in rest[1:]:
            m = re.fullmatch(r"(\d+)\s+(.+)", a)
            count, n = (int(m[1]), m[2]) if m else (1, a)
            bought.append((item(n), count))  # the bots always have it
        return SINKS[sink](item(rest[0]), nat if sink == "alch" else 0, cost(bought), per)
    return data
