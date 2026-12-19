import math


class Bot:
    def __init__(self):
        self.cost = {}
        self.last_minute = 0
        self.first = {}
        self.qty = {}

    @staticmethod
    def net(p, tax):
        return p - (min(5000000, int(p * tax)) if p >= 50 else 0)

    def step(self, view):
        market = view['market']
        tax = view['tax']
        coins = view['coins']
        held = dict(view['items'])
        acts = []
        for k, s in enumerate(view['slots']):
            if not s:
                continue
            coins += s['box_coins']
            held[s['item']] = held.get(s['item'], 0) + s['box_items']
            if s['state'] == 'active':
                acts.append({'abort': k})
                left = s['amount'] - s['done']
                if s['sell']:
                    held[s['item']] = held.get(s['item'], 0) + left
                else:
                    coins += left * s['price']
        acts.append({'collect': 'all'})
        for t in view['trades']:
            i=t['item']
            if t['buyer'] == 'you':
                old = self.qty.get(i,0)
                self.cost[i] = (self.cost.get(i,0)*old+t['amount']*t['price'])/(old+t['amount'])
                self.qty[i] = old+t['amount']
                if not old:self.first[i] = view['minute']
            if t['seller'] == 'you':
                self.qty[i] = max(0,self.qty.get(i,0)-t['amount'])
        worth = coins + sum(n*min(market[i]['guide'], market[i]['bid'] or 0) for i,n in held.items())
        sells = []
        for i, n in held.items():
            if n <= 0:
                continue
            q = market[i]
            bid = q['bid'] or 0
            ask = q['ask'] or int(q['guide']*1.1)
            pb = q['people_bid'] or 0
            floor = self.cost.get(i,0)*1.015
            if view['minutes_left'] < 1440:
                floor = max(min(q['guide'],bid),min(floor,q['guide']*(.95+.03*view['minutes_left']/1440)))
            target_sell = max(1, min(ask-1, int(q['guide']*1.045)))
            if q['bots_buy_left'] > 0 and (view['minutes_left'] > 10 or self.net(bid,tax) >= min(bid,q['guide'])) and (bid >= target_sell*.99 or self.net(int(bid*.99),tax) >= self.cost.get(i,0)*1.02):
                price = max(1, int(bid * .99))
                if pb < price:n = min(n,q['bots_buy_left'])
                priority = n * bid * 10
            else:
                price = max(1,ask-1)
                if pb and self.net(pb,tax) >= floor:
                    price = min(price, pb)
                priority = n * price
            if price > q['guide']*1.08 and not (q['bots_buy_left'] and bid >= price) and not (pb >= price):
                continue
            sells.append((priority, i, n, price))
        sells.sort(reverse=True)
        candidates = []
        for i,q in market.items():
            bid = q['bid'] or 0
            cap = q['bots_buy_left']
            if bid < 2 or q['limit_left'] <= 0:
                continue
            ask = q['ask'] or int(q['guide']*1.1)
            sale = max(1, min(ask-1, int(q['guide']*1.045)))
            target = self.net(sale,tax)
            p = max(1, min(int(q['guide']*(.98+0.02*min(1,max(0,coins/max(1,worth)-.3)/.7))), int(target/1.025)))
            pa = q['people_ask'] or 0
            immediate = pa and pa <= p
            if immediate:
                p = pa
            qtycap = min(worth*1.0//p, q['limit']*0.08)
            if p > q['guide']*.98:qtycap=min(qtycap,worth*.2//p,q['limit']*.015)
            n = min(qtycap - held.get(i,0), q['limit_left'])
            loss = max(0,p-min(q['guide'],bid))
            gain = max(1,target-p)
            needed = 60*24/(3*max(.01,min(4.,q['limit']/10000)**.5)) * math.log1p(loss/gain)
            if immediate and n > 0 and view['minutes_left'] > max(30,needed*1.5):
                n = min(int(n), max(0,coins//p),2147483647//p)
                if n > 0:
                    arrival = min(1., max(.02, .1 * (q['limit']/10000)**.5))
                    score = n*(target-p)*(1.0 if immediate else arrival)
                    candidates.append((score,i,n,p))
            # Small immediate trades can rotate through the bots' hourly caps.
            target = self.net(max(1,int(bid*.99)),tax)
            position_cap = max(cap,int(q['bots_buy_per_hour']*min(16,view['minutes_left']/60)))
            if pa and pa <= target*.992 and position_cap > held.get(i,0):
                n = min(position_cap-held.get(i,0),q['limit_left'],coins//pa)
                if n > 0:
                    candidates.append((n*(target-pa),i,n,pa))
        if view['minutes_left'] <= 60:
            for i,q in market.items():
                pa = q['people_ask'] or 0
                mark = min(q['guide'],q['bid'] or 0)*.99
                if pa > 0 and mark > pa:
                    n = min(q['limit_left'],coins//pa,int(q['limit']*.06),2147483647//pa)
                    if n > 0:candidates.append((n*(mark-pa),i,n,pa))
        choices = []
        for priority,i,n,p in sells:
            q = market[i]
            immediate = (q['people_bid'] or 0) >= p or (q['bots_buy_left'] > 0 and (q['bid'] or 0) >= p)
            if immediate:
                score = n*p
            else:
                chance = 3*min(4.,q['limit']/10000)**.5 / 144
                fraction = max(0,min(1,(1.08*q['guide']-p)/(.11*q['guide'])))
                score = min(n,max(1,q['limit']*.027))*p*chance*fraction*.08
            choices.append((score,True,i,n,p))
        for score,i,n,p in candidates:
            choices.append((score,False,i,n,p))
        choices.sort(reverse=True)
        used = set()
        sellprices = {}
        slots = 8
        for score,sell,i,n,p in choices:
            if slots <= 0:break
            if (i,sell) in used: continue
            if not sell:
                if i in sellprices and p >= sellprices[i]: continue
                n = min(n,coins//p)
            if n <= 0: continue
            acts.append({'sell' if sell else 'buy':i,'amount':int(n),'price':p})
            used.add((i,sell))
            if sell:sellprices[i]=p
            else:coins-=n*p
            slots -= 1
        return acts
