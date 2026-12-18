"""Daemonheim's music from build 634's cache (OpenRS2 cache 283), for the cache tool's DgMusic634.kt.

  python3 -I server/tools/cache/rs634_music.py <634 cache dir> [out dir]   (out: server/tools/cache/rs634/music)

<634 cache dir> is the disk cache of https://archive.openrs2.org/caches/runescape/283/disk.zip (its cache/ folder).
Writes, unpacked:
  song/<id>.dat     the 168 Dungeoneering tracks (archive 6): each theme's 10 battle tracks and 16 unlisted calm ones,
                    the 30 boss tracks (Yk'Lagor's two), Born to Do This and the end screen's track ([SONGS]);
  patch/<id>.dat    the instruments they play (archive 15) that 530 lacks (129, 266-292 used) and, at their own ids, 634's
                    copies of the instruments 2010 rewrote that 530 shares with every other track ([CHANGED]);
  sample/<id>.dat   the vorbis samples those instruments name (archive 14) that 530 lacks.
In 2010 Jagex rewrote 20 of the instruments every track shares (pianos, strings, drum kits). The Dungeoneering tracks
get 634's copies at ids of their own, 384 + p for a bank-0 instrument p, 512 + (p - 128) for a drum kit and 640 + (p - 256)
for bank 2's ([private]), so they sound as in 2010 and no other track changes: every program change in a track is
preceded by a bank select (controllers 0 and 32) to the bank its instrument now lives in, and a channel that plays
before any program change gets one at its first event. [check] proves each note keeps its time, channel and key and
plays the 2010 instrument it played in 634. The song codec mirrors the client's rt4.Song decoder and re-encodes every
one of 634's tracks byte for byte before any change.
"""
import bz2, os, sys, zlib

# the songs: theme battle tracks (I-X), calm tracks (634's unlisted 16 per theme), bosses, Born to Do This, end screen
SONGS = [832, 834, 827, 811, 824, 808, 831, 810, 833, 837, 779, 781, 799, 802, 794, 780, 771, 790, 775, 801,
         748, 769, 741, 739, 742, 753, 761, 757, 747, 756, 873, 882, 880, 860, 886, 872, 885, 889, 870, 864,
         930, 914, 917, 911, 927, 939, 938, 920, 925, 936,
         836, 805, 806, 830, 829, 804, 809, 807, 823, 822, 835, 826, 813, 812, 828, 825,
         776, 797, 793, 789, 800, 796, 777, 772, 795, 791, 774, 798, 773, 778, 788, 792,
         766, 752, 758, 744, 760, 764, 749, 751, 745, 754, 750, 763, 740, 755, 762, 765,
         888, 884, 887, 875, 878, 879, 866, 881, 871, 874, 862, 861, 869, 867, 868, 883,
         928, 934, 932, 921, 933, 915, 918, 931, 935, 912, 909, 923, 929, 926, 919, 910,
         817, 816, 815, 818, 819, 820, 782, 787, 785, 784, 783, 786, 746, 743, 767, 738, 768, 759,
         865, 877, 891, 876, 892, 863, 890, 940, 922, 913, 916, 937, 924, 803, 770]
# 530's instruments that 634 rewrote (their sounds differ); the Dungeoneering tracks use 0, 32, 44, 45, 47, 128, 136,
# 144, 152, 153, 168, 176, 184 and 265 of them
CHANGED = [0, 1, 2, 3, 29, 32, 33, 44, 45, 47, 128, 136, 144, 152, 153, 168, 176, 184, 255, 265]


def base():
    """What 530's base cache holds (rs634/music-base.txt): {'patches': ids, 'samples': ids}."""
    f = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'rs634', 'music-base.txt')
    return {l.split()[0]: set(map(int, l.split()[1:])) for l in open(f) if not l.startswith('#')}


def private(p):
    if p < 128: return 384 + p
    if p < 256: return 512 + p - 128
    if p < 384: return 640 + p - 256
    raise ValueError(p)


MAP = {p: private(p) for p in CHANGED}


class Cache:
    """A disk cache (main_file_cache.dat2 and .idxN), read only."""
    def __init__(s, d):
        s.d = d; s.dat = open(os.path.join(d, 'main_file_cache.dat2'), 'rb'); s.idx = {}

    def raw(s, a, g):
        if a not in s.idx: s.idx[a] = open(os.path.join(s.d, 'main_file_cache.idx%d' % a), 'rb').read()
        e = s.idx[a][g * 6:g * 6 + 6]
        if len(e) < 6: return None
        size = int.from_bytes(e[:3], 'big'); sec = int.from_bytes(e[3:], 'big')
        if not size or not sec: return None
        out = b''
        while len(out) < size:
            hl = 10 if g > 0xffff else 8
            s.dat.seek(sec * 520); blk = s.dat.read(520)
            n = min(520 - hl, size - len(out)); out += blk[hl:hl + n]
            sec = int.from_bytes(blk[hl - 4:hl - 1], 'big')
        return out

    def group(s, a, g):
        b = s.raw(a, g)
        if b is None: return None
        c = b[0]; ln = int.from_bytes(b[1:5], 'big')
        if c == 0: return b[5:5 + ln]
        p = b[9:9 + ln]
        return bz2.decompress(b'BZh1' + p) if c == 1 else zlib.decompress(p[10:], -15)


# --- the song codec: rt4.Song's sections, in its order -------------------------------------------------------------
SECT = ['other', 'keyp', 'chanp', 'pwmsb', 'modmsb', 'volmsb', 'panmsb', 'key', 'onvel', 'unk', 'offvel', 'modlsb',
        'vollsb', 'panlsb', 'bank', 'pwlsb', 'nrmsb', 'nrlsb', 'rmsb', 'rlsb']


def cclass(c):
    if c in (0, 32): return 'bank'
    return {1: 'modmsb', 33: 'modlsb', 7: 'volmsb', 39: 'vollsb', 10: 'panmsb', 42: 'panlsb', 99: 'nrmsb', 98: 'nrlsb',
            101: 'rmsb', 100: 'rlsb'}.get(c, 'other' if c in (64, 65, 120, 121, 123) else 'unk')


def sb(x): return x - 256 if x > 127 else x


def gvar(d, o):
    b = sb(d[o]); o += 1; v = 0
    while b < 0:
        v = ((b & 0x7f) | v) << 7; b = sb(d[o]); o += 1
    return b | v, o


def pvar(v):
    groups = [v & 0x7f]; v >>= 7
    while v: groups.append(v & 0x7f); v >>= 7
    groups.reverse()
    return bytes([g | 0x80 for g in groups[:-1]] + [groups[-1]])
def decode(d):
    ntr=d[-3]; div=int.from_bytes(d[-2:],'big')
    o=0; types=[]
    for t in range(ntr):
        tr=[]
        while True:
            e=d[o];o+=1;tr.append(e)
            if e==7: break
        types.append(tr)
    nev=sum(len(t) for t in types)
    deltas=[]
    for i in range(nev):
        v,o=gvar(d,o);deltas.append(v)
    ncc=sum(1 for t in types for e in t if e!=23 and e!=7 and e&0xf==2)
    ccp=o; o+=ncc
    # count per section
    cnt={s:0 for s in SECT}; c=0
    for i in range(ncc):
        c=(c+d[ccp+i])&0x7f; cnt[cclass(c)]+=1
    def n(tp): return sum(1 for t in types for e in t if e!=23 and e!=7 and e&0xf==tp)
    non,noff,npw,ncp,nkp,nprog=n(0),n(1),n(3),n(4),n(5),n(6)
    ntempo=sum(t.count(23) for t in types)
    sizes={'other':cnt['other'],'keyp':nkp,'chanp':ncp,'pwmsb':npw,'modmsb':cnt['modmsb'],'volmsb':cnt['volmsb'],'panmsb':cnt['panmsb'],'key':non+noff+nkp,'onvel':non,'unk':cnt['unk'],'offvel':noff,'modlsb':cnt['modlsb'],'vollsb':cnt['vollsb'],'panlsb':cnt['panlsb'],'bank':cnt['bank']+nprog,'pwlsb':npw,'nrmsb':cnt['nrmsb'],'nrlsb':cnt['nrlsb'],'rmsb':cnt['rmsb'],'rlsb':cnt['rlsb']}
    pos={}
    for s in SECT: pos[s]=o; o+=sizes[s]
    tempop=o; o+=ntempo*3
    assert o==len(d)-3,(o,len(d))
    # walk events, producing absolute values
    st={'chan':0,'key':0,'onv':0,'offv':0,'pw':0,'cp':0,'kp':0,'cc':0}
    vals=[0]*128
    tracks=[]; di=0
    def rd(s):
        v=sb(d[pos[s]]);pos[s]+=1;return v
    for tr in types:
        evs=[]
        for e in tr:
            dt=deltas[di];di+=1
            if e==7: evs.append((dt,'end',None,None)); break
            if e==23:
                evs.append((dt,'tempo',None,bytes(d[tempop:tempop+3])));tempop+=3;continue
            st['chan']^=e>>4; ch=st['chan']; ty=e&0xf
            if ty==0:
                st['key']+=rd('key');st['onv']+=rd('onvel');evs.append((dt,'on',ch,(st['key']&0x7f,st['onv']&0x7f)))
            elif ty==1:
                st['key']+=rd('key');st['offv']+=rd('offvel');evs.append((dt,'off',ch,(st['key']&0x7f,st['offv']&0x7f)))
            elif ty==2:
                st['cc']=(st['cc']+d[ccp])&0x7f;ccp+=1;c=st['cc']
                vals[c]+=rd(cclass(c));evs.append((dt,'cc',ch,(c,vals[c]&0x7f)))
            elif ty==3:
                st['pw']+=rd('pwlsb');st['pw']+=rd('pwmsb')<<7;evs.append((dt,'pw',ch,st['pw']&0x3fff))
            elif ty==4:
                st['cp']+=rd('chanp');evs.append((dt,'cp',ch,st['cp']&0x7f))
            elif ty==5:
                st['key']+=rd('key');st['kp']+=rd('keyp');evs.append((dt,'kp',ch,(st['key']&0x7f,st['kp']&0x7f)))
            elif ty==6:
                evs.append((dt,'prog',ch,rd('bank')&0x7f))
        tracks.append(evs)
    return tracks,div
def encode(tracks,div):
    types=[];deltas=[];ccn=[];S={s:[] for s in SECT};tempo=b''
    chan=0;key=0;onv=0;offv=0;pw=0;cp=0;kp=0;cc=0;vals=[0]*128
    TY={'on':0,'off':1,'cc':2,'pw':3,'cp':4,'kp':5,'prog':6}
    for evs in tracks:
        prev=-1
        for dt,k,ch,v in evs:
            deltas.append(dt)
            if k=='end': types.append(7); break
            if k=='tempo': types.append(23); tempo+=v; continue
            e=((chan^ch)<<4)|TY[k]; chan=ch; types.append(e)
            if k in('on','off','kp'):
                n,x=v; S['key'].append((n-key)&0x7f); key=n
                if k=='on': S['onvel'].append((x-onv)&0x7f); onv=x
                elif k=='off': S['offvel'].append((x-offv)&0x7f); offv=x
                else: S['keyp'].append((x-kp)&0x7f); kp=x
            elif k=='cc':
                c,x=v; ccn.append((c-cc)&0x7f); cc=c
                S[cclass(c)].append((x-vals[c])&0x7f); vals[c]=x
            elif k=='pw':
                diff=v-pw; lo=diff&0x7f; hi=(diff-lo)>>7
                S['pwlsb'].append(lo&0xff); S["pwmsb"].append(hi&0x7f); pw=v
            elif k=='cp': S['chanp'].append((v-cp)&0x7f); cp=v
            elif k=='prog': S['bank'].append(v)
    out=bytearray(types)
    for dt in deltas: out+=pvar(dt)
    out+=bytes(ccn)
    for s in SECT: out+=bytes(S[s])
    out+=tempo
    out+=bytes([len(tracks)])+div.to_bytes(2,'big')
    return bytes(out)
def merged(tracks):
    out=[]
    for ti,evs in enumerate(tracks):
        t=0
        for i,(dt,k,ch,v) in enumerate(evs):
            t+=dt; out.append((t,ti,i,k,ch,v))
    out.sort(key=lambda x:(x[0],x[1],x[2]))
    return out
def notes(tracks):
    bank=[0]*16; prog=[0]*16; bank[9]=prog[9]=128; res=[]
    for t,ti,i,k,ch,v in merged(tracks):
        if k=='cc':
            c,x=v
            if c==0: bank[ch]=(bank[ch]&0xFFE03FFF)+(x<<14)
            if c==32: bank[ch]=(bank[ch]&0xFFFFC07F)+(x<<7)
        elif k=='prog': prog[ch]=bank[ch]+v
        elif k=='on' and v[1]>0: res.append((t,ch,v[0],prog[ch]))
    return res
def remap(tracks):
    # original patch at every program change, and channels whose notes start before any program change
    bank=[0]*16; bank[9]=128; seen=set(); target={}; firstnote={}
    for t,ti,i,k,ch,v in merged(tracks):
        if k=='cc':
            c,x=v
            if c==0: bank[ch]=(bank[ch]&0xFFE03FFF)+(x<<14)
            if c==32: bank[ch]=(bank[ch]&0xFFFFC07F)+(x<<7)
        elif k=='prog': target[(ti,i)]=bank[ch]+v; seen.add(ch)
        elif k=='on' and v[1]>0 and ch not in seen and ch not in firstnote:
            firstnote[ch]=(ti,i); seen.add(ch)
    def setprog(ch,p,dt):
        q=MAP.get(p,p); b=q&~0x7f
        return [(dt,'cc',ch,(0,b>>14&0x7f)),(0,'cc',ch,(32,b>>7&0x7f)),(0,'prog',ch,q&0x7f)]
    out=[]; changed=False
    for ti,evs in enumerate(tracks):
        ne=[]
        for i,(dt,k,ch,v) in enumerate(evs):
            if (ti,i) in target and target[(ti,i)] in MAP:
                ne+=setprog(ch,target[(ti,i)],dt); changed=True; continue
            if k!='prog' and ch is not None and firstnote.get(ch)==(ti,i):
                p=128 if ch==9 else 0
                if p in MAP:
                    ne+=setprog(ch,p,dt); dt=0; changed=True
            ne.append((dt,k,ch,v))
        out.append(ne)
    return out,changed
def main():
    src = sys.argv[1]
    out = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(os.path.abspath(__file__)), 'rs634', 'music')
    c = Cache(src)
    for d in ('song', 'patch', 'sample'): os.makedirs(os.path.join(out, d), exist_ok=True)
    patches = set()
    for s in SONGS:
        d = c.group(6, s)
        tracks, div = decode(d)
        assert encode(tracks, div) == d, 'song %d: the codec does not re-encode it byte for byte' % s
        new, _ = remap(tracks)
        e = encode(new, div)
        a = notes(tracks); b = notes(decode(e)[0])
        assert len(a) == len(b) and all(x[:3] == y[:3] and MAP.get(x[3], x[3]) == y[3] for x, y in zip(a, b)), 'song %d: notes moved' % s
        patches |= {y[3] for y in b}
        open(os.path.join(out, 'song', '%d.dat' % s), 'wb').write(e)
    back = {v: k for k, v in MAP.items()}
    have = base()
    wanted = sorted(p for p in patches if p not in have['patches'])
    samples = set()
    for p in wanted:
        d = c.group(15, back.get(p, p))
        assert d is not None, 'instrument %d is not in the cache' % back.get(p, p)
        samples |= vorbis(d)
        open(os.path.join(out, 'patch', '%d.dat' % p), 'wb').write(d)
    n = 0
    for v in sorted(samples - have['samples']):
        open(os.path.join(out, 'sample', '%d.dat' % v), 'wb').write(c.group(14, v)); n += 1
    print('%d songs, %d instruments %s, %d samples' % (len(SONGS), len(wanted), wanted, n))


def vorbis(d):
    """The vorbis samples (archive 14) an instrument names: rt4.MidiInstrument's sound table, odd ids less one, shifted by 2."""
    o = 0
    def runs():
        nonlocal o
        n = 0
        while d[o + n] != 0: n += 1
        r = list(d[o:o + n]); o += n + 1; return r, n + 1
    _, egl = runs(); o += egl
    _, prl = runs(); o += prl
    _, tml = runs()
    if tml > 1:
        cnt = 2; gid = 1
        for k in range(2, tml):
            v = d[o]; o += 1
            if v == 0: gid = cnt; cnt += 1
            else:
                if v <= gid: v -= 1
                gid = v
        nstates = cnt
    else: nstates = tml
    o += 2 * nstates + 2
    vr, _ = runs()
    vr = [sb(x) for x in vr]
    o += 256
    rem = 0; ri = 0; sid = 0; out = set()
    for note in range(128):
        if rem == 0:
            rem = vr[ri] if ri < len(vr) else -1; ri += 1
            sid, o = gvar(d, o)
        if sid and (sid - 1) & 1: out.add((sid - 1) >> 2)
        rem -= 1
    return out


if __name__ == '__main__':
    main()
