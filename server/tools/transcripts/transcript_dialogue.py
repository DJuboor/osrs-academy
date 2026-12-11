"""Transcript wikitext -> DialogueLabeller Kotlin (verbatim lines) + an index of hooks.
usage: gen.py transcript.wikitext out.kt index.txt"""
import re, sys

out_kt, out_idx = sys.argv[1:3]
srcs = sys.argv[3:]
text = ''
for f in srcs:
    name = f.split('/')[-1].replace('.wikitext', '').replace('Transcript_', '')
    body = open(f, encoding='utf-8').read()
    if name != 'The Feud':  # an NPC's own transcript: its headings go under its name
        body = re.sub(r'^(=+)(.*?)(=+)\s*$', lambda m: '=' + m.group(1) + m.group(2) + m.group(3) + '=', body, flags=re.M)
        body = '\n==NPC ' + name + '==\n' + body
    text += '\n' + body

# Drop commented-out blocks except one-line "Varbit N changed" markers.
def keep_comment(m):
    c = m.group(1)
    v = re.fullmatch(r'\s*Varbit (\d+) changed: (\d+) -> (\d+)\s*', c)
    return f'\n@@VARBIT {v.group(1)} {v.group(2)} {v.group(3)}\n' if v else ''
text = re.sub(r'<!--(.*?)-->', keep_comment, text, flags=re.S)


def clean(s):
    s = re.sub(r'\{\{sic\}\}', '', s)
    s = re.sub(r'\[\[(?:[^\]|]*\|)?([^\]]*)\]\]', r'\1', s)
    s = re.sub(r"'''?", '', s)
    s = s.replace('<br/>', ' ').replace('<br>', ' ')
    s = re.sub(r'\{\{(?:Coins|plink|plinkp)\|([^}|]*)[^}]*\}\}', r'\1', s)
    s = re.sub(r'\s+', ' ', s).strip()
    return s


def kq(s):
    q = '"' + s.replace('\\', '\\\\').replace('"', '\\"').replace('$', '\\$') + '"'
    return q.replace("[sir/ma'am]", '" + h.sir(player) + "')


# ---- parse into sections of items
sections = []  # (path, [items])
path = []
items = None
for ln, raw in enumerate(text.split('\n'), 1):
    line = raw.rstrip()
    h = re.match(r'^(=+)\s*(.*?)\s*\1\s*$', line)
    if h:
        lvl = len(h.group(1)) - 2
        path = path[:lvl] + [h.group(2)]
        items = []
        sections.append((' / '.join(path), items, ln))
        continue
    if items is None:
        continue
    if line.startswith('@@VARBIT'):
        _, vb, a, b = line.split()
        items.append({'depth': None, 'kind': 'varbit', 'vb': int(vb), 'from': int(a), 'to': int(b), 'ln': ln})
        continue
    m = re.match(r'^(\*+)\s*(.*)$', line)
    if not m:
        continue
    d = len(m.group(1)); body = m.group(2).strip()
    it = {'depth': d, 'ln': ln}
    t = re.match(r'^\{\{(\w+)(?:\|(.*))?\}\}$', body, re.S)
    sp = re.match(r"^'''(.+?):'''\s*(.*)$", body)
    if sp:
        it['kind'] = 'say'; it['who'] = sp.group(1).strip(); txt = sp.group(2)
        o = re.match(r'^\{\{Overhead\|(.*)\}\}$', txt.strip())
        if o: it['kind'] = 'overhead'; txt = o.group(1)
        it['text'] = clean(txt)
    elif t:
        name = t.group(1).lower(); args = (t.group(2) or '').split('|')
        pos = [a for a in args if '=' not in a or a.startswith('opens=')]
        kw = dict(a.split('=', 1) for a in args if '=' in a and not a.startswith('opens='))
        if name == 'tselect': it['kind'] = 'select'; it['text'] = clean(args[0]) if args else 'Select an Option'
        elif name == 'topt': it['kind'] = 'opt'; it['text'] = clean(pos[0]); it['questno'] = kw.get('quest') == 'no'
        elif name == 'tcond': it['kind'] = 'cond'; it['text'] = clean(args[0])
        elif name == 'tact': it['kind'] = 'act'; it['text'] = clean('|'.join(args))
        elif name == 'tbox': it['kind'] = 'box'; it['text'] = clean(pos[-1] if pos else args[-1])
        elif name == 'trandom': it['kind'] = 'random'
        elif name == 'mes': it['kind'] = 'mes'; it['text'] = clean('|'.join(args))
        elif name == 'tmissing': it['kind'] = 'skip'
        else: it['kind'] = 'box'; it['text'] = clean(body)
    else:
        it['kind'] = 'box'; it['text'] = clean(body)
    items.append(it)

# attach varbit markers to the depth of the previous item (inside its branch)
for _, its, _ in sections:
    prev = 1
    for it in its:
        if it['kind'] == 'varbit': it['depth'] = prev
        else: prev = it['depth'] + (1 if it['kind'] in ('opt', 'cond') else 0)
        if it['kind'] in ('opt', 'cond'): pass


def tree(its, i, depth):
    """Items from i at exactly `depth`; children nested. Returns (list, next index)."""
    out = []
    while i < len(its):
        it = its[i]
        if it['depth'] < depth: break
        if it['depth'] > depth:  # orphan deeper item: treat as child of last
            kids, i = tree(its, i, it['depth'])
            if out: out[-1].setdefault('kids', []).extend(kids)
            else: out.extend(kids)
            continue
        i += 1
        if i < len(its) and its[i]['depth'] > depth:
            kids, i = tree(its, i, depth + 1)
            it['kids'] = kids
        out.append(it)
    return out, i


SPEAKER_ANIM = lambda t: 'ChatAnim.HALF_ASKING' if t.rstrip().endswith('?') else 'ChatAnim.NEUTRAL'

index = []
LINE_MENU = {}
OPT_LABEL = {}
fns = []


class Gen:
    def __init__(self, sid, title):
        self.sid = sid; self.title = title; self.n = 0; self.blocks = []; self.menus0 = None

    def lab(self, hint):
        self.n += 1; return f'{self.sid}_{hint}{self.n}'

    def seq(self, its, label, cont, menus, opt_text=None, pre=None):
        body = [f'label({kq(label)})'] + ([pre] if pre else [])
        self.blocks.append(body)
        k = 0
        while k < len(its):
            it = its[k]; kind = it['kind']
            if kind == 'say':
                if it['who'] == 'Player': body.append(f'player({SPEAKER_ANIM(it["text"])}, {kq(it["text"])})')
                else: body.append(f'npc({SPEAKER_ANIM(it["text"])}, h.head(this, {kq(it["who"])}), {kq(it["text"])})')
            elif kind == 'overhead':
                body.append(f'exec {{ p, n -> h.overhead(p, n, {kq(it["who"])}, {kq(it["text"])}) }}')
            elif kind == 'box':
                key = f'{self.sid}.b{it["ln"]}'
                index.append((key, 'box', it['text'], label))
                body.append(f'exec {{ p, n -> h.act(p, n, {kq(key)}) }}')
                body.append(f'line({kq(it["text"])})')
            elif kind == 'mes':
                key = f'{self.sid}.m{it["ln"]}'
                index.append((key, 'mes', it['text'], label))
                body.append(f'exec {{ p, n -> h.act(p, n, {kq(key)}); sendMessage(p, {kq(it["text"])}) }}')
            elif kind == 'varbit':
                index.append((f'{self.sid}.v{it["ln"]}', 'varbit', f'{it["vb"]} {it["from"]}->{it["to"]}', label))
                body.append(f'exec {{ p, n -> h.varbit(p, n, {it["vb"]}, {it["from"]}, {it["to"]}) }}')
            elif kind == 'act':
                t = it['text']; tl = t.lower()
                if tl == 'end':
                    for nx in its[k + 1:]:  # events after the last line (a fighter appears, an overhead)
                        if nx['kind'] == 'act' and nx['text'].lower() not in ('end', 'above', 'previous', 'initial', 'other'):
                            key = f'{self.sid}.a{nx["ln"]}'
                            index.append((key, 'act', nx['text'], label))
                            body.append(f'exec {{ p, n -> h.act(p, n, {kq(key)}) }}')
                        elif nx['kind'] == 'overhead':
                            body.append(f'exec {{ p, n -> h.overhead(p, n, {kq(nx["who"])}, {kq(nx["text"])}) }}')
                    body.append('goto("END")'); return
                if tl in ('above', 'above2', 'seeabove', 'below', 'below2', 'seebelow'):
                    prev = [x for x in its[:k] if x['kind'] == 'say']
                    if prev: tgt = 'ABOVE_LINE::' + prev[-1]['text'] + '::' + (menus[-1] if menus else 'END')
                    elif opt_text: tgt = 'ABOVE_OPT::' + opt_text + '::' + label + '::' + (menus[-1] if menus else 'END')
                    else: tgt = menus[-1] if menus else 'END'
                    body.append(f'goto({kq(tgt)})'); return
                if tl in ('previous', 'other', 'initial'):
                    tgt = menus[0] if (tl == 'initial' and menus) else (menus[-1] if menus else None)
                    body.append(f'goto({kq(tgt or "END")})'); return
                if tl in ('continue', 'continues'):
                    k += 1; continue
                key = f'{self.sid}.a{it["ln"]}'
                index.append((key, 'act', t, label))
                body.append(f'exec {{ p, n -> h.act(p, n, {kq(key)}) }}')
            elif kind in ('select', 'opt', 'random'):
                title = it['text'] if kind == 'select' else 'Select an Option'
                j = k + 1 if kind in ('select', 'random') else k
                opts = []
                while j < len(its) and its[j]['kind'] == 'opt': opts.append(its[j]); j += 1
                rest = its[j:]
                after = self.lab('after') if rest else cont
                menu = self.lab('menu')
                body.append(f'goto({kq(menu)})')
                mb = [f'label({kq(menu)})']; self.blocks.append(mb)
                pl = [x for x in its[:k] if x['kind'] == 'say']
                if pl and pl[-1]['text'] not in LINE_MENU: LINE_MENU[pl[-1]['text']] = menu
                nm = menus + [menu]
                if kind == 'random':
                    labs = [self.lab('r') for _ in opts]
                    mb.append('exec { p, _ -> loadLabel(p, listOf(' + ', '.join(kq(l) for l in labs) + ').random()) }')
                    for o, l in zip(opts, labs): self.seq(o.get('kids', []), l, after, menus)
                else:
                    entries = []
                    for o in opts:
                        l = self.lab('o')
                        if o.get('questno') and not o.get('kids'):
                            key = f'{self.sid}.q{o["ln"]}'
                            index.append((key, 'option-other', o['text'], menu))
                            entries.append(f'DialogueOption({kq(l)}, {kq(o["text"])}, skipPlayer = true)')
                            self.blocks.append([f'label({kq(l)})', f'exec {{ p, n -> h.act(p, n, {kq(key)}) }}', 'goto("END")'])
                        else:
                            key = f'{self.sid}.o{o["ln"]}'
                            entries.append(f'DialogueOption({kq(l)}, {kq(o["text"])}, skipPlayer = true) {{ p, n -> h.show(p, n, {kq(key)}) }}')
                            index.append((key, 'option', o['text'], menu))
                            kids = o.get('kids', [])
                            if kids and not (len(kids) == 1 and kids[0]['kind'] == 'act'):
                                OPT_LABEL.setdefault(o['text'], l)
                            self.seq(kids, l, after, nm, o['text'], f'exec {{ p, n -> h.picked(p, n, {kq(key)}) }}')
                    mb.append(f'options({", ".join(entries)}, title = {kq(title)})')
                if rest: self.seq(rest, after, cont, menus)
                return
            elif kind == 'cond':
                chain = []
                j = k
                while j < len(its) and its[j]['kind'] == 'cond': chain.append(its[j]); j += 1
                rest = its[j:]
                after = self.lab('after') if rest else cont
                labs = []
                lines = []
                for c in chain:
                    l = self.lab('c'); labs.append(l)
                    key = f'{self.sid}.c{c["ln"]}'
                    index.append((key, 'cond', c['text'], label))
                    lines.append(f'h.cond(p, n, {kq(key)}) -> loadLabel(p, {kq(l)})')
                    self.seq(c.get('kids', []), l, after, menus)
                body.append('exec { p, n -> when { ' + '; '.join(lines) + ' } }')
                if rest: self.seq(rest, after, cont, menus)
                else: body.append(f'goto({kq(after or "END")})')
                return
            k += 1
        body.append(f'goto({kq(cont or "END")})')


out = []
for si, (title, its, ln) in enumerate(sections):
    if not its: continue
    sid = f's{si}'
    tr, _ = tree(its, 0, 1)
    g = Gen(sid, title)
    g.seq(tr, sid, None, [])
    index.append((sid, 'SECTION', title, f'line {ln}'))
    fn = [f'    /** {title} (transcript line {ln}) */', f'    private fun {sid}() {{']
    for b in g.blocks:
        for st in b: fn.append('        ' + st)
    fn.append('    }')
    fns.append((sid, fn))

kt = ['package content.quest.thefeud', '',
      'import core.api.sendMessage', 'import core.game.dialogue.ChatAnim', 'import core.game.dialogue.DialogueLabeller', 'import core.game.dialogue.DialogueOption', '',
      '/*', ' * GENERATED from archive/online/osrs/transcripts-quests/Transcript_The Feud.wikitext: every line, option and branch of',
      ' * the transcript word for word. Do not edit by hand; what the lines do (items, stages, fights) lives in FeudHooks.',
      ' * Entry labels are the section ids ("s3" is the transcript\'s third heading); [FeudHooks] chooses one per talk.', ' */',
      'class FeudChat(private val entry: String, private val h: FeudHooks = FeudHooks) : DialogueLabeller() {',
      '    override fun addConversation() {',
      '        exec { p, _ -> loadLabel(p, entry) }']
for sid, _ in fns: kt.append(f'        {sid}()')
kt.append('        label("END")')
kt.append('    }')
kt.append('')
for _, fn in fns: kt.extend(fn); kt.append('')
kt.append('}')
def resolve(m):
    parts = m.group(1).split('::')
    if parts[0] == 'ABOVE_LINE': return LINE_MENU.get(parts[1], parts[2])
    tgt = OPT_LABEL.get(parts[1])
    return tgt if tgt and tgt != parts[2] else parts[3]
src_kt = '\n'.join(kt) + '\n'
src_kt = re.sub(r'"(ABOVE_(?:LINE|OPT)::[^"]*)"', lambda m: '"' + resolve(m) + '"', src_kt)
open(out_kt, 'w').write(src_kt)
with open(out_idx, 'w') as f:
    for row in index: f.write(' | '.join(str(x) for x in row) + '\n')
print('sections', len(fns), 'index rows', len(index), 'kt lines', len(kt))
