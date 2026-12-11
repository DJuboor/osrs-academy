"""530 BAS (render anim) configs: bas.py <id>..."""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import osrs_cache as oc, rsmodel as rm
SZ = {29: 1, 30: 2, 31: 1, 32: 2, 33: 2, 34: 1, 35: 2, 36: 2, 37: 1, 38: 2, 39: 2, 40: 2, 41: 2, 42: 2, 43: 2, 44: 2, 45: 2}


def bas(bid):
    rm._use(rm.R530_ROOT)
    b = oc.Buf(oc.config(32, bid)); out = {}
    while True:
        o = b.u8()
        if o == 0: return out
        if o == 1: out['idle'] = b.u16(); out['walk'] = b.u16()
        elif 2 <= o <= 9: out[o] = b.u16()
        elif o == 26: out[26] = (b.u8(), b.u8())
        elif o == 27:
            s = b.u8(); v = []
            for _ in range(6):
                x = b.u16(); v.append(x - 65536 if x > 32767 else x)
            out.setdefault('slots', {})[s] = v
        elif o in SZ: out[o] = b.u8() if SZ[o] == 1 else b.u16()
        else: raise ValueError(o)


if __name__ == '__main__':
    for a in sys.argv[1:]: print(a, bas(int(a)))
