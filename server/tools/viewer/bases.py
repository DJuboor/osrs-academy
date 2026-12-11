import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rsmodel as rm, osrs_cache as oc


def seq530(sid):
    rm._use(rm.R530_ROOT)
    data = oc.files(20, sid >> 7)[sid & 0x7f]
    b = oc.Buf(data); d = {}
    while True:
        o = b.u8()
        if o == 0: return d
        if o == 1:
            n = b.u16(); d['lens'] = [b.u16() for _ in range(n)]; lo = [b.u16() for _ in range(n)]; hi = [b.u16() for _ in range(n)]
            d['frames'] = [(h << 16) | l for h, l in zip(hi, lo)]
        elif o == 2: d['o2'] = b.u16()
        elif o == 3: d['o3'] = [b.u8() for _ in range(b.u8())]
        elif o == 4: d['f4'] = 1
        elif o in (5, 8, 9, 10, 11): d[f'o{o}'] = b.u8()
        elif o in (6, 7): d[f'o{o}'] = b.u16()
        elif o in (14, 15, 16): d[f'f{o}'] = 1  # flags (RT4 SeqType: model transforms, tween, shadows)
        elif o == 12:
            n = b.u8(); lo = [b.u16() for _ in range(n)]; d['o12'] = [(b.u16() << 16) | l for l in lo]
        elif o == 13:
            for _ in range(b.u16()):
                k = b.u8()
                if k: b.p += 3 + 2 * (k - 1)
        else:
            d['rest'] = (o, data[b.p - 1:]); return d


def base_of_seq(root, sid):
    rm._use(root)
    d = seq530(sid) if root == rm.R530_ROOT else oc.seq(sid)
    fr = d['frames']
    g = fr[0] >> 16
    fs = oc.files(0, g)
    f0 = fs[fr[0] & 0xffff]
    bid = (f0[0] << 8) | f0[1]
    return d, bid, oc.container(1, bid)


def parse_base(b, is530):
    n = b[0]; p = 1
    types = list(b[p:p + n]); p += n
    if is530:
        p += n  # shadow
        p += 2 * n  # parts
    counts = list(b[p:p + n]); p += n
    groups = []
    for c in counts:
        groups.append(list(b[p:p + c])); p += c
    return types, groups


if __name__ == '__main__':
    which, sid = sys.argv[1], int(sys.argv[2])
    root = rm.OSRS_ROOT if which == 'osrs' else rm.R530_ROOT
    d, bid, b = base_of_seq(root, sid)
    print('seq', sid, 'frames', len(d['frames']), 'base', bid, 'len', len(b))
    types, groups = parse_base(b, which == '530')
    for i, (t, g) in enumerate(zip(types, groups)):
        print(i, t, g)
