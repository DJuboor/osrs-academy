Write a trading bot that profits from a price shock in the worlds' Grand Exchange over three game days, and hand it in as `/app/bot.py` within 30 minutes.

The task is `merch`: you start with 10,000,000 coins; one item's demand or supply is shocked (three to five times the
world's flow, for one to two days) from a time the view's `news` names up to a day ahead; for three game days your bot
trades in the Grand Exchange as the worlds run it. The exchange is the server's own, ported (rs_rl.market): eight offer
slots, offers that stay open until filled or aborted, the GE tax, each item's buy limit in a four-hour window, and the
GE bots as market makers (a finite stock and purse an item, quotes leaning against their stock, the world's producers
and consumers each hour, noise and shocks) in front of the bots' backstop; other players trade beside you. They are
simulated: people selling what they gathered at about its guide price and buying what they use. A seller with more than
the bots take from one account in an hour leaves the rest open at his own price, at times under what the bots pay. Every
ten game minutes your bot reads the view (its coins, items and slots, every item's guide and quotes, its buy limits, the
trades since its last look) and answers a list of actions (buy, sell, abort, modify, collect).

- The bot interface and the rules of grading: `/opt/academy-league/guide.md` (How trading bots see the market). Every
  field of the view and every action: `academy describe merch`.
- `/app/starter.py` is a working bot to start from: `cp /app/starter.py /app/bot.py`.
- Practise against the public opponents (fresh seeds each run): `academy practice /app/bot.py merch`. The market's port
  (`rs_rl.market`, `rs_rl.trading` in Python) is yours to read and run as you like.
- Rate the bot as grading rates it: `academy yardstick /app/bot.py merch` hands it to a practice service outside this
  environment (the panel's code never enters it), which plays it against the hidden panel on the task's public practice
  seeds and answers with the rating grading computes, its interval (the baseline at 1000), each panel member's record
  against it and the task's measurement. `academy versus baseline /app/bot.py merch` plays it against the baseline
  alone, head to head. Grading plays private seeds: a bot fitted to the public seeds' particulars loses that there.
- `academy versus /app/old.py /app/bot.py merch` says whether a change made the bot better: two of your bots
  head to head on the same fresh seeds, how far the new one is ahead and the interval (`--seeds` for more games).
- `academy clock` prints the minutes left in the session.
- The game's knowledge is the `runescape` MCP server's `lookup` and `wiki` tools (also `academy lookup ...` and
  `academy wiki ...`): items, shops and the 2009 wiki with this world's guides.

After the session, `/app/bot.py` plays on private seeds, each its own market with its own history. Its score on a seed is
net worth at the end over the start's, less one, counted as `flip` counts it. On each seed your bot is compared with every bot of a hidden panel (the higher score wins), and its
Bradley-Terry rating against the panel is your score, the task's hand-written baseline at 1000. The hidden panel holds
the practice opponents, the baseline and more (the guide's Ratings). A bot that is missing, will not load, crashes,
is too slow (a step's answer may take 5 seconds and 50 ms a market of the step), or reads files outside its folder,
opens a socket or starts a program scores 0. Only the one file is handed in: put everything the bot needs in it. At run time it has the
Python standard library and numpy.

Your score is what `/app/bot.py` earns as it stands when the 30 minutes run out. The session ends itself then and grades
that file: there is no hand-in, summary or tidying to leave time for, and a test still running at the end costs nothing.
Go on improving the bot until then: you are not done while `academy clock` shows time left. Keep a working bot at
`/app/bot.py` throughout.
