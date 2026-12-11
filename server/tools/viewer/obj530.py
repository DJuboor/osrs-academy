import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rsmodel as rm, osrs_cache as oc


def obj530(oid):
    rm._use(rm.R530_ROOT)
    data = oc.files(19, oid >> 8)[oid & 0xff]
    b = oc.Buf(data); d = {}
    while True:
        o = b.u8()
        if o == 0: return d
        # a model opcode's wide twin (o + 150, the cache tool's Wide.kt): the same, its model id in 4 bytes
        mid = b.u16
        if o - 150 in (1, 23, 24, 25, 26, 78, 79, 90, 91, 92, 93): o -= 150; mid = b.i32
        if o == 1: d['model'] = mid()
        elif o in (2, 3) or 30 <= o <= 39: d[f's{o}'] = b.str()
        elif o in (4, 5, 6, 95): d[{4: 'zoom', 5: 'xan', 6: 'yan', 95: 'zan'}[o]] = b.u16()
        elif o in (7, 8): v = b.u16(); d['xoff' if o == 7 else 'yoff'] = v - 65536 if v > 32767 else v
        elif o in (23, 24, 25, 26, 78, 79, 90, 91, 92, 93): d[{23: 'm0', 24: 'm1', 25: 'f0', 26: 'f1', 78: 'm2', 79: 'f2', 90: 'mh', 91: 'fh', 92: 'mh2', 93: 'fh2'}[o]] = mid()
        elif o in (10, 11, 16, 65): d[f'flag{o}'] = 1
        elif o == 12: d['cost'] = b.i32()
        elif o in (40, 41):
            n = b.u8(); d['recol' if o == 40 else 'retex'] = [(b.u16(), b.u16()) for _ in range(n)]
        elif o == 42: [b.u8() for _ in range(b.u8())]
        elif o in (96, 113, 114, 115): d[f'o{o}'] = b.u8()
        elif o in (97, 98, 110, 111, 112, 121, 122): d[f'o{o}'] = b.u16()
        elif 100 <= o <= 109: b.u16(); b.u16()
        elif o in (125, 126, 127, 128, 129, 130): d[f'o{o}'] = (b.u8(), b.u8(), b.u8())
        elif o == 249: d['params'] = b.params()
        else: raise ValueError(f'obj {oid} op {o}')


if __name__ == '__main__':
    for a in sys.argv[1:]:
        d = obj530(int(a))
        print(a, d)
        for k in ('model', 'm0', 'f0', 'm1'):
            if k in d:
                m = rm.load('530', d[k]); print('  ', k, d[k], m, rm.bounds(m), dict(rm.labels(m)))
