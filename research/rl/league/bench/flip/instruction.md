Write a trading bot that grows 10M coins in the worlds' Grand Exchange over seven game days, and hand it in as `/app/bot.py` within 28 minutes.

The task is `flip`: you start with 10,000,000 coins and nothing else; for seven game days your bot trades in the Grand
Exchange as the worlds run it. The exchange is the server's own, ported (rs_rl.market): eight offer slots, offers that stay open until filled or
aborted, the GE tax, each item's buy limit in a four-hour window, and the GE bots as market makers (a finite stock and
purse an item, quotes leaning against their stock, the world's producers and consumers each hour, noise and shocks) in
front of the bots' backstop; other players trade beside you. They are
simulated: people selling what they gathered at about its guide price and buying what they use. A seller with more than the
bots take from one account in an hour leaves the rest open at his own price, at times under what the bots pay. Every ten game minutes your bot reads the view (its coins,
items and slots, every item's guide and quotes, its buy limits, the trades since its last look) and answers a list of
actions (buy, sell, abort, modify, collect).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md` (How trading bots see the market). Every
  field of the view and every action: `academy describe flip`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py flip`. The market's port
  (`rs_rl.market`, `rs_rl.trading` in Python) is yours to read and run as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py flip` hands it to a practice service outside this
  environment (the panel's code never enters it), which plays it against the hidden panel on the task's public practice
  seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel member's record
  against it and the task's measurement. `academy versus baseline /app/bot.py flip` plays it against the baseline alone,
  head to head. Grading plays private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py flip` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, shops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays on private seeds, each its own market with its own history. Its score on a seed is
net worth at the end over the start's, less one, every item counted at what selling it then would bring after the
exchange's tax: as many as the bots' hourly cap still takes at the lower of its guide and what the bots pay (a guide
that lags the market is worth nothing to buy under), the rest at the backstop's bid. Stock held to the end is worth no
more than it would sell for. On each seed your bot is compared with every bot of a hidden panel (the higher score wins), and its
Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000. The hidden panel holds
the practice opponents, the baseline and more (the guide's Ratings). A bot that is missing, will not load, crashes,
is too slow (a step's answer may take 5 seconds and 50 ms a market of the step), or reads files outside its folder,
opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it. At run time it has the
Python standard library and numpy.

Your score is what `/app/bot.py` earns as it stands when the 28 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
