"""The sounds 2009-2010's monsters make, from build 634's cache (OpenRS2 cache 283), for the cache tool's Synths634.kt.

  python3 -I server/tools/cache/rs634_synth.py <634 cache dir> [out dir]   (out: server/tools/cache/rs634/synth)

<634 cache dir> is the one rs634_music.py reads. The seqs rs575/, rs601/ and rs601/634/ export carry their own sounds
(opcode 13: a sound id a frame, archive 4), as Jagex made them: Daemonheim's creatures and bosses, the Fremennik familiars,
the Living Rock Caverns, Soul Wars' avatars, the strykewyrms. Writes, unpacked, <id>.dat for each sound they name that
530's base cache lacks. A sound's id is the same in every build: [check] proves that each one 530 does have is 634's byte
for byte. A seq with opcode 18 names recorded voices (archive 14) instead, which 530's client can't play: left out.
"""
import importlib.util, os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location('rs634_music', os.path.join(HERE, 'rs634_music.py'))
music = importlib.util.module_from_spec(spec); spec.loader.exec_module(music)

SYNTHS = 4
SEQS = ('rs575/seq', 'rs601/seq', 'rs601/634/seq')
# seqs whose sounds the server plays itself (Rs575Porter.silenced): the curses', a floor's skilling and trap
SILENCED = {'rs575/seq': set(range(12563, 12593)), 'rs601/seq': {13659, 13662, 13255, 13259, 13260, 13261, 13262, 13264, 13349}}


def sounds(b):
    """The sound ids of seq [b], none if it plays voices."""
    p = 0; ids = set(); voices = False
    def u(n):
        nonlocal p
        p += n
        return int.from_bytes(b[p - n:p], 'big')
    while True:
        op = u(1)
        if op == 0: return set() if voices else ids
        if op == 1: n = u(2); p += 6 * n
        elif op in (2, 6, 7): p += 2
        elif op == 3: n = u(1); p += n
        elif op in (5, 8, 9, 10, 11, 17): p += 1
        elif op == 12: n = u(1); p += 4 * n
        elif op == 13:
            for _ in range(u(2)):
                n = u(1)
                if n: ids.add(u(3) >> 8); ids.update(u(2) for _ in range(n - 1))
        elif op == 18: voices = True
        elif op == 19: p += 2
        elif op == 20: p += 5
        elif op not in (4, 14, 15, 16): raise ValueError('seq opcode %d' % op)


def main():
    rs634 = music.Cache(sys.argv[1]); base = music.Cache(os.path.join(HERE, 'base'))
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(HERE, 'rs634', 'synth')
    ids = set()
    for d in SEQS:
        for f in os.listdir(os.path.join(HERE, d)):
            if f.endswith('.dat') and int(f[:-4]) not in SILENCED.get(d, ()): ids |= sounds(open(os.path.join(HERE, d, f), 'rb').read())
    os.makedirs(out, exist_ok=True)
    new = 0
    for i in sorted(ids):
        theirs, ours = rs634.group(SYNTHS, i), base.group(SYNTHS, i)
        assert theirs is not None, 'sound %d is not in 634' % i
        assert ours is None or ours == theirs, 'sound %d is not the same sound in 530' % i  # check
        if ours is None:
            new += 1
            with open(os.path.join(out, '%d.dat' % i), 'wb') as f: f.write(theirs)
    print('%d sounds, %d of them new' % (len(ids), new))


if __name__ == '__main__': main()
