"""Inferno controller for the Express ranged kit."""

from base64 import b85decode
from collections import namedtuple
from functools import lru_cache
from math import ceil, hypot
from zlib import decompress

ZUK, MEJJAK, HURKOT, JAD, ZEK, XIL, IMKOT, AK, AK_MEJ, AK_XIL, AK_KET, MEJRAH, NIB = range(13)
SIZE = (7, 1, 1, 5, 4, 3, 4, 3, 1, 1, 1, 2, 1)
MAX_HP = (1200, 75, 90, 350, 220, 125, 75, 40, 15, 15, 15, 25, 10)
COMPASS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))
SUPPORT = {(17, 37): 1, (34, 39): 2, (27, 23): 4}

# Arena movement and projectile flags, indexed by the three standing supports.
GROUND_DATA = (
    b'c-rlk%WcCj42Bt?KyO9|D9|-@>_{CTH&516*AUPNI)MtsmL*azlguG#`5yv_@yAFsMKJ&-lgYH}X{afFd43z{^<~O`g@LZd8*jYv#vA{b{O8X=A5$LQhqC^}WHOniiuJlby)&OKh&;-|wzeZ3pG@ibIKrOk?;zvNx&pY(yq0`n%QMX1hD)3-kVe__X3Mj~_2D7yF|8Z(crP&IdvA!?bFk#R2O0sETor$Lc4N9X9`mb;$M5{)>PsH9Jd>vD_c}htPhMTh{FhZHHml{k*?-PcKl`;jBYPC5cjqde=jpHT`2NxGviP$rNaOzFodH+%2Fz2W<H>T_^&^CDCBJ~~{CO4MiNB_|6YxRKyD-1AYoCQ>=~vBDJPIK>4D1w;@wAaE&%mSutad8lJ+anj07nw97^h(DAolP5<~x2APx~Y3ed7W}{rB4Jxrx=${K56N?)j;ezOnItj+V7uQl&g}x`9>}k8@4S|1<ppdw_$f',
    b'c-rlkL2kq#3`MC_sk^8L7%A6a*(3D;mAc5ux|(AYsVC?OsF;Kh8w0UD-L(FT5qR=EKy2f2&SWx~Ha!w5#v%UjG*`OJ*?4&#^4D1Deg51=Zz8_Pc;k&X-gx7GiU0WS=yk}um#(ZoF_}!Jp;EnWPw&j<3!;pQppAB<<FhG0pGMF#{vBYvSr_O0YF>`~!B%FFzYV7}om?Ij&#SG>cGtUyyvMw5$iuz3F5h}X$X*Uh&IgB2fF)m@zdX7j-5U4#Ma9E+PCQJ9JNb@J?;h|>8m~X-_;h~q>T-;KS#@HwTD}?m=RCEeU&}M1N0GfSsteEa^jCOz|7dvG`LinsasTmhz*oHiGmCUQS}wbO#Q3G;C#TE5pyC_nuj%ase3bJ(j_>RkJ6*`su9~NKaD*rs*dZX}aU*xkfk6jY?Nq`CWUX@mo+Ml`48hbvY~P2~cltOy9rmCP#03ia?}hBSk=5h)f%UiU`LPwhvHpJ!%1W11DeoHHK#YUby*vNU^aH16g9!',
    b'c-rlkOKJl#42D%GbT{+>g<QkS9H|EgbTKFED#wVSC&((R;^NGBY{{>YRZ2_sFM_Sir`R4zRsd8gm1@;vQ(gSw>Cn*2bC*B6hEB>Wul%3mKd(0te{yFL|8}_O`&0fW`1fl=uU#IFO=*9kQmIs3`FdTSels5~h&YPEwz4A`A57tSKf<2r?;zvdIs=%+Jg0nOi!;pMhm)U95Ju7SVvDoQ_2wb$F{~T&crVc8Yj23y<6({S7U&7EWU})gk8VuY#%+EU@%WwZTz$%elxNa({Z_{N^Bb=&Y5b2>CpIhPtI@yDQ$6~nJR^Dp*}HNX&+|0OZ@0oP;qm>$-~S%Yb$C_`7w$h^4w$SrU}lkwC(C8m59dCF`~<T6vm(B7{*vBqfOq4(as4|x_nBCxdez*;qa!5Azz%^io;Gr64s<%eY^Ni<CDuF#@JZqo;}G;6#QMEmeEW~&X}blzEnJ|e|DKCIH?bNTKe+zpJwLV5H`e~oQL>gx>L?GDZlDy!?O2oY|4d&LsFXt',
    b'c-rlk%WcCj42D&pKyO9|2;en*>_{CTKo6d*r;HH+ogk;43KohZ%cNc=nHB}g{}4!wKgN<sigC_lGMR3AEGQYf_`}nf=`cp);knD7Ak*7;zKxC|KFN6FjsJcA>+-4Mk8o1)v4Yt78UMrl`=z1RF7IBNvi`(mGMTyx^}0U2GaoOAG)ls@vLhWIP4W3K!k+2xAmi0KJ2x%ndCPBXX@>dha0t`E#ZmIS*wSouy?TgijPH$kycXBwYbQkPX|v?KcXS6>nzH?uM>nQx<2FC5czouChs)t!JmcM~M?90J@9%Yd*gtu7*~Y)DI<Z+TUyc5Kp6b!B<r&eV$X*=PiRXEe^6RbeM|gby@YlbGgAUJ%;llmL%YiBD4VYP^<H_r?>j%Jxk{_Hd|GbK??7ybB6YwDCC+OeV0F5qWs8`KhJlaB%4D1k)@wAcK=0K+d%vLJlJ+bCFfOitVF%H4dLEOIgi|_EUdD^c*?+X_w>c8h=&rPfojUQZp^PZnt>4~-fbCj&*k}Bn0r5ga~r0(7Mf2MChj+3J',
    b'c-rlkJ8r`;42D^tKsKWXD3EJ-?2&qa03Cd?PB}&e^aPnQ6)F@*mPox!vQxu<2qY#SEmIW50GLcB(_PP94e_VLv7^_QA%FHAos547{^xR4@h5*)@gK)8+dt!tH=fIXUOIXo^6=J`^(Q8i$uv}`*X`*a^YMa6qa<vrJJRvd6n`H^*fV_&GTy8Uz`UB5oX>1&hWXoY3eySVD0yCOX|}oEJj8d5>&85O7wGb>9U}G=EIIFhMu4Tch`&6$G2I&X`9;O!J>R+doCht>r0M#djt}vZSC>5hWz~tzYWZgN@AK5oel5S*#@VAdz4#f4=Xv@sJidQ4ye$6g3R1cMcxPZPdIRPu((z=u?E2yTx00Vgb9=4zL$Uky_-lGQ0q^Df?8kR@rKTmz)UKMlcoaf%7}zNw<7p$8pMgOKSiGr(cf?wr0USxZVw{4ZgSdb1R^Q<x`?cGW-c>G8)PFD4o|{-_nm@SymOVeU(jDvn=crlhB~{8pqZ_DYvG;qAwuFB${Q`H0f>i',
    b'c-rlkF>b>!3`JF-KsTcY2;ggY?2&qa03Cd?PB}&e^aPnY6)F^4rbtniMP_NsKLirv$H){#G0vGxCex}%Mqq5>4^LyE)0m8>=O%v%h2F-Gb#xZ-Ame`r|9$;Z@#k<+@sM%0f5sbc{9*q6x}(=7?_PFg{fWtBGBp+Jb$xngK3xzn0%05PNXI8rdOnV@XZkzHc(cyVO^bQX`OF40%-@DXoDMFH!1H2*+2(rlklrz^8}s;G+%8|+A!3JM$$9T+1iCa8@t0>erfcJUepc~#&zXn$bZ7VY@Y^H4lcwwUIzGlvUS0D1msO{3R?Anj|CpzG_G|fS#_`2gdiv0B0N>~7ukiT((eSePcUKVR{_8sfQ_&lAo+2GjmfKxFLikkjgVWqzOZ`ynJ|BNgZzte`oS#Db&Sq*FScZDlJjA0AlEcuQ0y3U9a`_o(bb!U1N_bDK<r%<{#4E-r7(0mdd%yUOAKBA>OM1^-ps4?z*`AwNCz?OF{+2yIwbC8i|Ifi$`I0K-U8Nfcp>cHY&i^z00Hbb!wE',
    b'c-rlkOKJl#42D%GbT{+>g<QkS9;pWibTKFED#xgyC&;R+;^Is^w&b^zLLvGW!B+BVJhm(;04kMAb=6~2UHswc(9p|smp{3Nj>_K!|8xEp@ke(O@$ZLEJ--|B;XJu~I8QDg&Qs4%`9J1A&JDeFd3bF~`xBK)rRvJ(>-zM@d?*lc6oqYNM>0N`!tebEd#2Ap#*1|YFq?Tz`NS4yn7<4cKV2Y<qUX&PXS?g&LwLuqZp`C%fhJ!&A!3i4#pf;19hj2I_Mac!n68c6{3_z{nGdc$<w43%(scb+#{2!_XO}eodD&^2mGaf-AM;d?eks4(`q3k}z4#fCpYz1!_p0zucwB$x-+zR29eyf?3-xdA4w$Srn7l<Yo-B7de>nFg<QI@suPuKFs$Y5kCA}SkcYNNse$6iAv}jrCS#yX-TSzX$bO`Wx+Q_AMpwj_nZ_42<vF3LG?<8I^4nf~RT)(%QZ~u|}+U`Mb3k4MQ-)phwCRRh^2j}0s=ciVBV(tGNC2KjQa(Sq91EnZ-ZuDw%_&d`t5U`T(',
    b'c-rlk!D_=W42C@z>=yO_g}g?Nd!#);VTU}~PJN6T_5?lcG(6nIQ6$T8EM>4U{fA<!`PA5wWz{*8$z+=K$Ow#8{Nbt3bn27w^jzgHA=6ubokwR84>JC5@L#u26@LyF6%QF_@jHS~@s#o@o>D%=)8c3R5A*N04ZT)*_p&MLPfRA0sj677%hQATbV0xfgl)Vd9iL3;`8dL!>F*%p-8woqOy+UTuWT^G{C(KPY3I@iJWn>5Ev^?2X^rW<F^|{cHu+M7h#fXd&U;69ph-iv|MKj{bZNZJk18I=oOzf}cQ(emSC9Bcn!dl+@p1p;)n%Rkvg*{#YWZUJ@AFj7el1_jIKJ3QPapaX;M+V&`Q=vlB|N@=+Sk8_3l+X8hnf4Y?F<ZAZ_s#(bUb<8=K2xBhm!A{=JuNEhvN3*_g~Z73HTuAhfu$>nVJTcu3R;D@n{RlVQ5YP8BZIz^%<yifZ0kVyeHQD4B(x_Z;Vqgb`bOTe)1hZR!{pS={<9SqW*hidv0PKX#U{(oA><GN+Y)YpM$gVB~{A1LN^dX<>(&H|1*69JeHDA',
)
_GROUND = tuple(decompress(b85decode(data)) for data in GROUND_DATA)
WALK = tuple(data[:4096] for data in _GROUND)
PROJECTILE = tuple(data[4096:] for data in _GROUND)


def sign(value):
    return (value > 0) - (value < 0)


@lru_cache(maxsize=32768)
def sight(mode, x, y, nx, ny, size, reverse=False):
    """Projectile reach to any tile of the monster's footprint."""
    flags = PROJECTILE[mode]
    if not (0 <= x < 64 and 0 <= y < 64 and 0 <= nx <= 64 - size and 0 <= ny <= 64 - size):
        return True
    nearest = (max(nx, min(x, nx + size - 1)), max(ny, min(y, ny + size - 1)))
    corners = (nearest,) if size == 1 else (
        nearest, (nx, ny), (nx + size - 1, ny), (nx, ny + size - 1), (nx + size - 1, ny + size - 1)
    )
    checked = set()
    for ex, ey in corners:
        if (ex, ey) in checked:
            continue
        checked.add((ex, ey))
        a, b, c, d = (ex, ey, x, y) if reverse else (x, y, ex, ey)
        if _ray(flags, a, b, c, d):
            return True
    for ex in range(nx, nx + size):
        for ey in range(ny, ny + size):
            if (ex, ey) not in checked:
                a, b, c, d = (ex, ey, x, y) if reverse else (x, y, ex, ey)
                if _ray(flags, a, b, c, d):
                    return True
    return False


def _ray(flags, x, y, tx, ty):
    at = x * 64 + y
    sx, sy = sign(tx - x), sign(ty - y)
    xstep = sx * 64
    xflag = 4 if sx > 0 else 64
    yflag = 1 if sy > 0 else 16
    dflag = (2 if sy > 0 else 8) if sx > 0 else (128 if sy > 0 else 32)
    diagonal = min(abs(tx - x), abs(ty - y))
    for _ in range(diagonal):
        if flags[at + xstep] & xflag or flags[at + sy] & yflag:
            return False
        at += xstep + sy
        if flags[at] & dflag:
            return False
    for _ in range(abs(tx - x) - diagonal):
        at += xstep
        if flags[at] & xflag:
            return False
    for _ in range(abs(ty - y) - diagonal):
        at += sy
        if flags[at] & yflag:
            return False
    return True


@lru_cache(maxsize=12000)
def moves_from(mode, x, y):
    """Steps with a clear straight path, including a two-tile run."""
    if not 0 <= x < 64 or not 0 <= y < 64:
        return ()
    ground = WALK[mode]
    steps = ground[x * 64 + y]
    result = []
    for i, (dx, dy) in enumerate(COMPASS):
        flag = 1 << i
        if steps & flag:
            px, py = x + dx, y + dy
            result.append((1, i + 1, px, py))
            if ground[px * 64 + py] & flag:
                result.append((2, i + 1, px + dx, py + dy))
    return tuple(result)


def travel(mode, x, y, tx, ty):
    current = max(abs(x - tx), abs(y - ty)) + 0.28 * min(abs(x - tx), abs(y - ty))
    best = None
    for step in moves_from(mode, x, y):
        length, _, nx, ny = step
        dx, dy = abs(nx - tx), abs(ny - ty)
        score = max(dx, dy) + 0.28 * min(dx, dy) + 0.01 * length
        if score < current:
            best, current = step, score
    return best


MOB_DATA = (
    b'c-rlkxeWp_6a~#8AVA0=0TPt3At9wu0tFC&Xbd9Spam*`wPXGvnQM1v@`>M@5CEVx3^i=MKbpx*CzjqDjF&Qtd9?h~^&zug<KyGw<KutCKVI%KyUOyz;e3<XuIvHcXmD=;0027I?_cn>{&(cR+W&R_N6Xj#TYcZ~@$vET@n8B{zt{O*)bE~r52g7|{sRC2w5s2m;4A&_$$zc?Q~pQGSN>nRfB5+L`1mdLm3~k8UefQbd=I7h{c9fp007?E@15}F{&(fS(*HUCqvgy0G2cgge0+TTKlSB)&-q@^@4kEwrTN@+9{|9~6JqtYIs',
    b'c-rlkO-=$a97n4XbwS2ix*!ZkVCfEz;t@Q62^tQ<Rba(2^a`9n`js@a%(T<SAj5mB=AXQEe@_Si7!0EjcZ}<|_m$7Ms_b$67}Ia=9vYu%(>$5i<hhRdtKF~9a<Tq4uaB1;-+_;hkB^Vv;(u-T?Yz%pzWChywDUHLf55L@FmC_=0IsCp-7&NON9p;0qW@+7+x}0;{}cT$^WXNr%>O#(hx={0Xl(z>`Ig}y%|Cp6e0=<Y`d$4l^S!9wQ}SJu<~#Wh001z6es{;r{_m6T#eUHLD*sLYr{sUw|0@4Y|Ev73V}7vzWd7U!SM#sGe>@-Y@$vET|Eb^6?<(I*`aLP%MQMJY+XnyufbxEK$ISlkm+$BH{r=baulqkK|AYS5`LFw5=YJjZ{r#x&-}JwpkG*|we&XZf<KzF4-`?*!-wXOZE#F0HK3}>I0FcN5OMt0X',
    b'c-rmPJx&8L5Qbs%BcMQNOA4fL1WLMa6pp|FA_C$dTm`C>905A&hyq0-GBeYAY;3gA?!KRt@~zfV<_Uo@HkuuJ%jf$?XX%}u<nq0P<5_wa=UuLUTE+Ah*Yx!CefQhV*LO?*6XRz~e;?ypOTU~yzw`a+3;M^`b$WMKxjsC+e57}Kng0X6@y2<>7-Ni0&hI_+p8pH@@A_Z(-{pGmev|W!o}T`X{dTi9zt{G{ck_E~zmVUmp%?y}|7-i@d}jXV{fxi&{4RWN@_Py2Lo46mKVytBHY&dlp?CaW!hg^I%Kt9cJNKWSfAsWI>xJ*;_u5|hu70oWmGA2JUG>U;^?z+I{5Sve{sz!HepkM?_`Qhlp_Sje?ipi@G4`K+pG2Sbe-Zy3{~Q0iT%W!l?R=!CA6Tz^SHIWx#&_|1ZEyS*e-E`c{)_)>d*#3SpZD8GpZ2@)y}|Egd=IUB9(vChV}<(#)h3~&',
    b'c-rmRK}y3w6vpvUi@GQ=OBZ51f=hSxC?3HB6svd;ucE6iJ%a9B7Z*~n#P?njhi010<P9{W{XP)Nz<*^(=SPjfFl=Wwa%T_y`QdR=-#AIi!||yvKR7zc>buOcv*OdmdFtz*=Xrgz$;(IaX?mmS?a-q~-@RWgzkg!--#q_{=^yg^J*KbTAo%~I_w-M1i{{;5`+D>E`q{j@EB_bpZQF3Y!7vQNus!j+JyiOC6wdz*{wMyI{tw{)2LBWPOaBx9Q(y1i-)57n^gmtS6#d%u4?X(5>sQN#_+8r*-^K6ReoBAyh@SW_{@3=^8wAhK?)PneC%#AdJ%sNjmha#{hG7_n?SS9yq0;|d_#WLm{%8Id{tw~5>wo5d;eY0T>g%2RA6?$F|6lJE{rdG0J^G>b#CP$#wr9Sx-?csSo&DZd&-`cqYy0XAg6D4leT(0j?=gN4;=76Eci%mRVHk#C@qV|5O8<A`d*6NC|H6Oqe-Qs2{|o=c|HA*&*Vpfle0jIO-gWP5*H855x7;(|+3(t3_)dP;_QG%S_fUJ`KlxwVS8otJzuV}W{Vsfu@Ov2FO)Q^>-eVYs1?~^Mv6R3',
    b'c-rmPJx&8L5Qbs%BcMQNOA4fL1WLMa6pp|FA_C$dTm`C>IRbRl5e14wwAil4;}HW38^2$jw^~b?Cj`dW)@)x}J>NYzDew5GmhbExPRctw?P~qQqAzcDNk4{uvwr{Z^q+nI=IL+ye(CAw)5jOSKRtbO{r&T*yqk+!AMT!B%ey|W{{dfV<Gf*vF~*wn`vAS>e*^zj|406JwO+g5;`v5DK)+e9M88}6$am52)_xX$yKwZ8|Dyk`{d_tR{m=WMr~lu*=J&{Vm)|XX4_>~*f5sSNY^(e}hF<Z%h5wrW6aTwfuiSs>{G+e;k?*44t$pIV<acYI_%8W<s6O#u^1ro@{1^St`=h7-<zDf7;=9N1CcXzRzyG>tj4{U8Px`%yzU+S!{}umd{&%&$d_U&%v4KAEUGlrN&wLmBZtXL_1%HpF&-@qsZ|xKRCI7eb{^;qy-<SQK`R?$$jqkzB=dt&UF=pHsgBziw',
    b'c-rmPF;2rU6vlA_6);pGBLgBFfsw5og(Gl)ih?)@SD{l!jsP2T#egbN8QY0u)qaUz@}x#-zHh3m{-;{1e@bB(b}*a7^M~pD_%sVQ&9drndY;OUPR@#O*F|wre!9BMQ~m2ohg;0vKFd$@yDq&S`u+6V&Cjo-|I_+g(m!eaA?f{%!|#tC{fPRP<+^^4x2aw|zkk*5;U@hDeBU%YZ!iqQFl;1#_lF(*KjHJA@W0`I<$nhM3I7}ZSN=Er&r^N;ep}3nN@M2v)}h~d{-I~|+s&HvJGVD{C;iUt=jOXBL2vj^`k&kT8;ARY9{rH|CchiLi~P>vyOQ!9{Kqg1!>|MJyFcvc|2BLV_mTfC|4aXK_#gY<^1t-I<$s>)qxYY|Sfw%h{A=IuJ|D->8@`i%=k}KGl;63%<vZo~ef5_Al>fQCzj5QdKj_i-);IXw@?GM07T=YW-+lKOhG7_n$^GsRJNmyJ-}~-E|2zIW|FifX`QP#1`QPzBPxayZ(PFIBn0r39?t|y&0D8-J%J1CX@tyEHw|D#|{5_Q3@t^QNxA!-0nD+-g`u_TQzdODQ{LbUMlJa@zJ%(WzbN_3ml)w',
    b'c-rlkJx&8L5Jt_9AO%8OQXqvRP|}5?a0Ctz5fBIADo~~52+&bSDNrOLV_O>0jK`xf+Ld>|SLZePw7c`10|1PMV~MhUcygZSY*x|_j!x%!E-$*0|Gf5jmN)QQ@b|mzca8t!{a20u;Qf1zzgoO}VE;d8PpeORT7BBn>eHThe&HAVr?*X>`|FbL9$!E6++CGFz_$`OZvX%QfXVfH55Cm@iu@P*KjeQ`@}>JNoNw@Z@b|k7+wWRG<R07aT7MaSyRPs<F0%cv^;e5I+yAZZPkUN@+SBUOo>rgswEDCsp8xUtQoo0Muj+SAzPs9dNB#o<005)v_ZEDi|26q9^?%I&uH*~%Up)Wdm;I1?Y`<&$n0s8mYyFseT)+3_$6Vz4U+aflWcz=p{b^6DPkUN@+G8l6_O$x6C*B_o_(H$Oe6Q(uRld90{2tl|0002MfA;$%{Cxkb@?Yrxl>c4H&)<*fe4KzEbC2tHt)Fs_>36N4a*gTlR{WHUO#f^Bn2TKhTlc3utv>B(_38g?)u%nJKJ7V`_s6h)zTZ>6SM<9s-(77!x9$S~fRbPJOpOi',
    b'c-rlmF-`(O6oywNYC&*I3*&kOOFKM@NALhdG#<pONJZ%pw6i7_hD5T?%<gk!_rW~g7}j0>uObt^#(%;2LXrRgIzz9HKMd>phl48p!Js_sABXh4gQKj<d6u0Nug*@>kpDQ%tBi+Fuf?m;mB#nL-;TeSe|*OHUwQr><KN}^ON{TIIP9PQ+EeS(o?4&w)cUk1KELn-{=;Opn%m2epWHvct>)$;{15ng9k|{A0000x((nFI+5bIx{xkh=^1tkVLH;xSZ}PwFf0O@d$gkhu#>1?vF>`%W_)FJ6_yT`1pRxTe^-b=v{Vw%K=DpJh-{d0O|5D#SaoyOT_SE{cr`D%EwLa~s^=VIh{=4t5>vxmyQT;B-_arvok^cYy06+)&-5)CZf0KNV_G|rb^S|hSN&eUS-{ybO|2F^AkYBt1nag|j^Xr|$U%o!>f^Tw<?RTkfbC2tHsc&<S>-TN>HW#`6m-_yR`ycz$o?4&w)cUkXQ$Fpf^=VIhf3(0~)9*IlWBOf`?@4TaH|+xe001Dq-~FMo|2NC`ru}OFyZm?kFUtQ~|GWHm{qOQW4f)mkqrJTQU+*^eE7#8!_%`>rewX?#_n3Z{`YzX){%(u!a*^qOsqde-zuBMm)cUli)~CN`TYcJ7>(idQ^8L}Qzq;RDzDM-CEZ>vZd~UlB002V10o~VtDg',
)

_DIRECTION = {delta: 1 << i for i, delta in enumerate(COMPASS)}
_SIZED = tuple(decompress(b85decode(data)) for data in MOB_DATA)


def chase_step(mode, sx, sy, size, tx, ty):
    if not 0 <= sx < 64 or not 0 <= sy < 64:
        return sx, sy
    index = sx * 64 + sy
    bits = WALK[mode][index] if size == 1 else _SIZED[mode][(size - 2) * 4096 + index]
    dx, dy = sign(tx - sx), sign(ty - sy)
    if dx and dy:
        if (sx + dx, sy + dy) != (tx, ty):
            routes = ((dx, dy), (dx, 0), (0, dy))
        else:
            routes = ((0, dy), (dx, 0), (dx, dy))
    elif dx or dy:
        routes = ((dx, dy),)
    else:
        return sx, sy
    for step in routes:
        if bits & _DIRECTION[step]:
            return sx + step[0], sy + step[1]
    return sx, sy


def contact_type(mode, x, y, sx, sy, size, ranged):
    dx = max(sx - x, x - sx - size + 1, 0)
    dy = max(sy - y, y - sy - size + 1, 0)
    if dx + dy == 1:
        return 1
    radius = 15 + size // 2
    if (ranged and (x - sx - size // 2) ** 2 + (y - sy - size // 2) ** 2 <= radius * radius
            and sight(mode, x, y, sx, sy, size, True)):
        return 2
    return 0


@lru_cache(maxsize=80000)
def intercept(mode, sx, sy, size, x, y, ranged):
    for offset in range(1, 9):
        contact = contact_type(mode, x, y, sx, sy, size, ranged)
        if contact:
            return offset, contact
        nx, ny = chase_step(mode, sx, sy, size, x, y)
        if (nx, ny) == (sx, sy):
            break
        sx, sy = nx, ny
    return 10, 0


Enemy = namedtuple("Enemy", "slot kind x y hp wait style you glyph healing uid")


def distance_sq(x, y, mob):
    half = SIZE[mob.kind] // 2
    return (x - mob.x - half) ** 2 + (y - mob.y - half) ** 2


def gaps(x, y, mob):
    size = SIZE[mob.kind]
    return max(mob.x - x, x - mob.x - size + 1, 0), max(mob.y - y, y - mob.y - size + 1, 0)


def can_shoot(mode, x, y, mob, reach, moving=False):
    size = SIZE[mob.kind]
    return (distance_sq(x, y, mob) <= (reach + size // 2 + moving) ** 2
            and not (mob.x <= x < mob.x + size and mob.y <= y < mob.y + size)
            and sight(mode, x, y, mob.x, mob.y, size))


class Bot:
    def __init__(self):
        self.previous = []
        self.jad_hits = []
        self.prayers = [0] * 8
        self.next_id = 1
        self.in_flight = {}
        self.wave = 0
        self.last_shot = None
        self.last_tick = -10000
        self.target_uid = 0
        self.last_move = -10000
        self.last_offense = -10000
        self.recovering = False
        self.jad_target = 0
        self.last_phase_move = -10000
        self.phase_start = -10000
        self.phase_blocked = -10000
        self.bat_hits = []
        self.last_position = None
        self.planned_step = None
        self.run_speed = 2
        self.wave_spawn = 0
        self.rest_anchor = 0
        self.incoming = []
        self.t = 0

    def observe_enemies(self, row, x, y, tick, wave):
        if wave != self.wave:
            self.previous = []
            self.jad_hits.clear()
            self.bat_hits.clear()
            self.wave_spawn = 0
            self.rest_anchor = 0
            self.incoming.clear()
            self.in_flight.clear()
            self.wave = wave
            self.target_uid = 0
            self.recovering = False
            self.jad_target = 0
            self.last_phase_move = -10000
            self.phase_start = -10000
            self.phase_blocked = -10000
        previous = self.previous
        available = set(previous)
        raw = []
        for offset in range(0, 250, 25):
            if row[offset] < 0.5:
                break
            kind = row.index(1.0, offset + 1, offset + 14) - offset - 1
            mx = x + round(row[offset + 15] * 16)
            my = y + round(row[offset + 16] * 16)
            hp = round(row[offset + 14] * MAX_HP[kind])
            wait = round(row[offset + 24] * 8)
            style = 1 if row[offset + 21] else 2 if row[offset + 22] else 3 if row[offset + 23] else 0
            raw.append(Enemy(offset // 25 + 1, kind, mx, my, hp, wait, style,
                             bool(row[offset + 18]), bool(row[offset + 19]), bool(row[offset + 20]), 0))
        if raw and not self.wave_spawn:
            self.wave_spawn = tick
        assignments = {}
        for j, mob in enumerate(raw):
            for old in previous:
                if old.kind == mob.kind and old.x == mob.x and old.y == mob.y and old in available:
                    assignments[j] = old
                    available.remove(old)
                    break
        for j, mob in enumerate(raw):
            if j in assignments:
                continue
            closest, best = None, 5
            for old in available:
                if mob.kind != old.kind:
                    continue
                distance = max(abs(mob.x - old.x), abs(mob.y - old.y))
                if distance < best:
                    closest, best = old, distance
            if closest is not None:
                assignments[j] = closest
                available.remove(closest)
        mobs = []
        for j, mob in enumerate(raw):
            old = assignments.get(j)
            if old:
                uid = old.uid
            else:
                uid = self.next_id
                self.next_id += 1
            if mob.kind == JAD and mob.style >= 2 and (mob.you or (old and old.you)):
                if mob.wait == (8 if wave == 68 else 7) and (old is None or old.wait < mob.wait):
                    self.jad_hits.append((tick + 3, mob.style, uid))
            if mob.kind == MEJRAH and mob.you and mob.wait == 2 and self.last_position:
                if old is None or old.wait < mob.wait:
                    ox, oy = self.last_position
                    from_x, from_y = (old.x, old.y) if old else (mob.x, mob.y)
                    self.bat_hits.append((tick + ceil(0.3 * hypot(ox - from_x, oy - from_y)), uid))
            if mob.you and mob.kind not in (ZUK, JAD, NIB) and self.last_position and mob.style:
                pace = 6 if mob.kind == AK else 3 if mob.kind == MEJRAH else 4
                if mob.wait == pace - 1 and (old is None or old.wait < mob.wait) and self.prayers[(tick - 1) % 8] != mob.style:
                    ox, oy = self.last_position
                    sx, sy = (old.x, old.y) if old else (mob.x, mob.y)
                    if mob.style == 1:
                        lag = 0
                    elif mob.style == 2:
                        lag = ceil(0.3 * hypot(sx - ox, sy - oy))
                    else:
                        lag = (1 + max(sum(gaps(ox, oy, mob)) - min(gaps(ox, oy, mob)), 0)) // 3
                    budgets = (0, 4, 15, 0, 65, 42, 45, 26, 16, 16, 16, 18, 3)
                    self.incoming.append((tick + lag, uid, budgets[mob.kind]))
            mobs.append(mob._replace(uid=uid))
        self.previous = mobs
        return mobs

    def protect(self, mobs, x, y, mode, tick, current):
        risk = [0.0, 0.0, 0.0, 0.0]
        future_ak = 0
        future_risk = [0.0, 0.0, 0.0, 0.0]
        seen = set()
        for mob in mobs:
            if mob.kind == JAD or mob.kind == MEJRAH:
                seen.add(mob.uid)
            if not mob.you or mob.wait not in (0, 3):
                continue
            k = mob.kind
            dx, dy = gaps(x, y, mob)
            adjacent = dx + dy == 1
            if k == AK and mob.wait == 3 and not adjacent:
                future_ak += 1
                continue
            if mob.wait:
                if k == ZEK:
                    future_risk[1 if adjacent else 3] += 25
                elif k == XIL:
                    future_risk[1 if adjacent else 2] += 15
                elif k == MEJRAH:
                    future_risk[2] += 8
                elif k == IMKOT and max(dx, dy) <= 3:
                    future_risk[1] += 13
                continue
            if k in (NIB, AK_KET, IMKOT, HURKOT, MEJJAK):
                if adjacent:
                    risk[1] += {NIB: 0.8, AK_KET: 4, IMKOT: 24, HURKOT: 6, MEJJAK: 1}[k]
                continue
            if adjacent:
                if k == XIL:
                    risk[1] += 8
                    continue
                if k == ZEK:
                    risk[1] += 25
                    continue
                if k == JAD:
                    risk[1] += 37
                    continue
            if not k or k == JAD or distance_sq(x, y, mob) > (15 + SIZE[k] // 2) ** 2:
                continue
            if not sight(mode, x, y, mob.x, mob.y, SIZE[k], True):
                continue
            if k == AK:
                historical = self.prayers[(tick - 3) % 8]
                if historical != 2:
                    risk[2] += 8 if historical == 3 and not adjacent else 4
                if historical != 3:
                    risk[3] += 8 if historical == 2 and not adjacent else 4
                if adjacent and historical != 1:
                    risk[1] += 5
            else:
                style, weight = {
                    ZEK: (3, 31), XIL: (2, 18), MEJRAH: (2, 9), AK_MEJ: (3, 4), AK_XIL: (2, 4)
                }[k]
                risk[style] += weight
        for at, style, uid in self.jad_hits:
            if at == tick and uid in seen:
                risk[style] += 70
        self.jad_hits = [hit for hit in self.jad_hits if hit[0] > tick and hit[2] in seen]
        for at, uid in self.bat_hits:
            if at == tick and uid in seen:
                risk[2] += 8
        self.bat_hits = [(at, uid) for at, uid in self.bat_hits if at > tick and uid in seen]
        p = max((1, 2, 3), key=lambda i: risk[i] + 0.01 * (i == current))
        if future_ak:
            def cost(prayer):
                melee, rng, magic = future_risk[1:]
                if prayer != 2:
                    rng += 7 * future_ak if prayer == 3 else 3.5 * future_ak
                if prayer != 3:
                    magic += 7 * future_ak if prayer == 2 else 3.5 * future_ak
                lost = melee + rng + magic - max(melee, rng, magic)
                return lost * 0.72 - risk[prayer] - 0.01 * (prayer == current)
            p = min((1, 2, 3), key=cost)
        elif risk[p] <= 0:
            p = 0
        return p, sum(risk) - risk[p]

    def potions(self, s, mask, wave, mobs, risk, wait, z):
        hp = s[0] * 99
        prayer = s[1] * 99
        ranged = s[13] * 99
        restores = s[7] * 40
        brew = mask["consume"][1]
        restore = mask["consume"][2]
        boost = mask["consume"][3]
        if wave >= 67:
            low_hp = 86 if wave == 68 else 77
        else:
            low_hp = 74 if risk >= 9 or wave >= 56 else 58 if len(mobs) >= 4 else 54
        if wave == 69 and z[15]:
            low_hp = 70
        if 67 <= wave and not mobs:
            low_hp = 94
        if True and (wave < 67 or wave == 68) and len(mobs) >= 2:
            imminent = sum(damage for at, uid, damage in self.incoming if at <= self.t + 2)
            if imminent >= 36:
                low_hp = max(low_hp, min(91, imminent * 0.73 + 28))
        if brew and hp <= low_hp and (wait or hp <= low_hp - 3 or not mobs):
            return 1
        if restore and (prayer <= 12 or ranged <= (90 if wave >= 67 else 84) or (prayer <= 66 and (ranged <= 92 or not mobs))
                        or (prayer <= 46 and (wait or wave >= 67))):
            return 2
        if boost and ranged <= (100 if wave >= 67 else 96) and (restores <= 1 or s[8] * 8 > (69 - wave) / 5 or wave >= 67):
            return 3
        return 0

    def waves(self, mobs, x, y, mode, tick, wave, s, wait):
        if not mobs:
            if wave >= 69:
                point = (31, 45)
            elif wave >= 67:
                point = (22, 21)
            else:
                point = (31, 21)
            return None, 2, 2, travel(mode, x, y, *point)
        healing = any(m.kind == HURKOT and m.healing for m in mobs)
        heavy = sum(m.kind in (ZEK, XIL, IMKOT) for m in mobs)
        if True and wave >= 24 and len(mobs) >= 2:
            shelter = [m for m in mobs if m.kind == NIB and m.hp >= 5]
            if shelter and self.rest_anchor == 0 and s[0] * 99 < (93 if heavy else 82):
                self.rest_anchor = max(shelter, key=lambda m: distance_sq(x, y, m)).uid
        best = None
        best_score = -1e9
        best_weapon = 2
        for mob in mobs:
            k = mob.kind
            dist = distance_sq(x, y, mob)
            size = SIZE[k] // 2
            bp = dist <= (7 + size) ** 2 and can_shoot(mode, x, y, mob, 7)
            cb = dist <= (10 + size) ** 2 and can_shoot(mode, x, y, mob, 10)
            outstanding = self.in_flight.get(mob.uid, ())
            pending = sum(t >= tick for t in outstanding)
            if k == HURKOT:
                score = 45 if mob.healing and pending == 0 else (9 if any(m.kind == JAD for m in mobs) else 17)
            elif k == JAD:
                score = 19 if not healing else 6
            elif k == ZEK:
                score = 17 + 0
            elif k == XIL:
                score = 19
            elif k == IMKOT:
                score = 20
            elif k == AK:
                score = 22 - (0 if heavy else 0 * 0.3)
            elif k == MEJRAH:
                score = 24
            elif k == NIB:
                score = 13
            else:
                score = 16
            score += (1 - mob.hp / MAX_HP[k]) * 4
            score += 10 if bp else -max(0.0, dist ** 0.5 - 7 - size) * 1.35
            if pending and mob.hp <= pending * (9 if k != JAD else 6):
                score -= 14
            if mob.hp <= 12 and bp and not pending:
                score += 2
            if k == HURKOT and mob.healing and pending:
                score -= 50
            if k == NIB and mode:
                score += 0.8
            if self.target_uid == mob.uid:
                score += 2
            if len(mobs) >= 2 and mob.uid == self.rest_anchor:
                score -= 100
            if score > best_score:
                best_score, best = score, mob
                best_weapon = 2
        if 0 and 35 <= wave <= 66:
            if 0 == 2 or best.kind == ZEK or (best.kind == XIL and s[9] >= 0.75 and best.hp >= 110):
                best_weapon = 1
        style = 2 if best_weapon == 2 else 1
        if best_weapon == 1 and not can_shoot(mode, x, y, best, 8):
            style = 2
        self.target_uid = best.uid
        if False and not can_shoot(mode, x, y, best, 7) and heavy >= 2:
            tx = best.x + SIZE[best.kind] // 2
            ty = best.y + SIZE[best.kind] // 2
            step = travel(mode, x, y, tx, ty)
            if step:
                return best, best_weapon, style, step
        if wave >= 67 and best.kind == JAD:
            dx, dy = gaps(x, y, best)
            if dx + dy <= 1:
                point = min(moves_from(mode, x, y), key=lambda m: abs(sum(gaps(m[2], m[3], best)) - 4)
                            + 4 * sum(sum(gaps(m[2], m[3], j)) <= 1 for j in mobs if j.kind == JAD), default=None)
                if point:
                    return best, best_weapon, style, point
        if False and not can_shoot(mode, x, y, best, 7):
            if tick - self.wave_spawn < 12 and any(m.kind in (IMKOT, AK, MEJRAH) for m in mobs):
                if len(mobs) >= 4:
                    return best, best_weapon, style, (0, 0, x, y)
        return best, best_weapon, style, None

    def boss(self, mobs, x, y, tick, s, z, wait):
        glyph = bool(z[3])
        if not glyph:
            target = next((m for m in mobs if m.kind == ZUK), None)
            return target, 1, 2, None
        limit = round(z[2] * 10)
        shield_x = x + round(z[7] * 16)
        left, right = shield_x - 1, shield_x + 3
        dx = max(left - x, x - right, 0)
        dy = max(44 - y, y - 46, 0)
        need = max(dx, dy)
        target = None
        target_score = -1e9
        goal = 31
        threat_goal = None
        for mob in mobs:
            k = mob.kind
            fired = any(t >= tick for t in self.in_flight.get(mob.uid, ()))
            if k == ZUK:
                score = 16
            elif k == MEJJAK:
                score = 60 if mob.healing and not fired else (10 if not fired else -20)
            elif k == JAD:
                score = 65 if mob.glyph and not fired else -25
            elif k == ZEK or k == XIL:
                score = (92 if k == XIL else 87) if mob.glyph and not fired else (24 if k == XIL else 23)
            else:
                score = -30
            dist = distance_sq(x, y, mob)
            allowed = can_shoot(0, x, y, mob, 10)
            if allowed:
                if score > target_score:
                    target, target_score = mob, score
            elif score >= 23:
                score -= 0.6 * dist ** 0.5
                if threat_goal is None or score > threat_goal[0]:
                    threat_goal = score, mob.x + SIZE[k] // 2
        if threat_goal and threat_goal[0] > target_score:
            goal = threat_goal[1]
        if z[15] and not any(m.kind == MEJJAK and m.healing for m in mobs):
            goal = 31
        best = None
        speed = self.run_speed
        urgent = need > speed * max(0, limit - 1)
        goal_y = 45 if y < 44 or y > 46 else y
        if y < 44:
            goal_y = 46
        if z[15] and y >= 44 and (not target or wait):
            goal_y = 44
        if y >= 44 and y <= 46 and target and target.kind == ZUK and limit >= 4 and not threat_goal:
            goal = x
        preferred = max(left, min(goal, right))
        if limit == 0:
            preferred = x
        safe_need = max(0, limit - 1) * speed
        current = 6 * max(0, need - safe_need) + abs(x - preferred) + abs(y - goal_y) * 1.3
        if urgent or wait or not target or y < 44 or (threat_goal and threat_goal[0] > target_score + 22):
            for step in moves_from(0, x, y):
                length, _, nx, ny = step
                if length > speed:
                    continue
                ahead = max(left - nx, nx - right, 44 - ny, ny - 46, 0)
                cost = 6 * max(0, ahead - safe_need) + abs(nx - preferred) + abs(ny - goal_y) * 1.3 + 0.01 * length
                if limit > 0 and cost < current:
                    best, current = step, cost
        if best is None and y < 44:
            best = travel(0, x, y, preferred, goal_y)
        style = 1 if target and can_shoot(0, x, y, target, 8) else 2
        return target, 1, style, best

    def upcoming(self, mobs, x, y, mode, tick):
        data = []
        for mob in mobs:
            if not mob.you or mob.kind in (ZUK, NIB):
                continue
            k = mob.kind
            period = 9 if k == JAD and self.wave == 68 else 8 if k == JAD else 6 if k == AK else 3 if k == MEJRAH else 4
            size = SIZE[k]
            ranged = k not in (AK_KET, IMKOT, HURKOT, MEJJAK)
            reaches = contact_type(mode, x, y, mob.x, mob.y, size, ranged)
            delay = period if mob.wait == 0 and reaches else max(1, mob.wait)
            if reaches:
                sx, sy = mob.x, mob.y
            else:
                sx, sy = chase_step(mode, mob.x, mob.y, size, x, y)
            data.append((mob, delay, period, sx, sy, size, ranged))
        return data

    def reaches_you(self, mob, x, y, mode):
        k = mob.kind
        dx, dy = gaps(x, y, mob)
        if k in (NIB, AK_KET, IMKOT, HURKOT, MEJJAK):
            return dx + dy == 1
        if dx + dy == 1:
            return True
        return distance_sq(x, y, mob) <= (15 + SIZE[k] // 2) ** 2 and sight(
            mode, x, y, mob.x, mob.y, SIZE[k], True
        )

    def future_damage(self, threats, x, y, mode):
        melee = [0.0] * 9
        ranged = [0.0] * 9
        magic = [0.0] * 9
        jads = [0] * 9
        flexible = [0.0] * 9
        danger = 0.0
        for mob, due, period, sx, sy, size, reaches_ranged in threats:
            k = mob.kind
            arriving, contact = intercept(mode, sx, sy, size, x, y, reaches_ranged)
            if contact == 0:
                continue
            due = max(due, arriving)
            adjacent = contact == 1
            if k in (AK_KET, IMKOT, HURKOT, MEJJAK):
                weight = {IMKOT: 15, HURKOT: 3, AK_KET: 4, MEJJAK: 1}[k]
                for offset in range(due, 9, period):
                    melee[offset] += weight
            elif k == JAD:
                for offset in range(due, 5, period):
                    jads[offset + 4] += 1
                    if adjacent:
                        melee[offset] += 34
                if adjacent:
                    danger += 30
            elif k == AK:
                for offset in range(due, 9, period):
                    flexible[offset] += 7.5
                    if adjacent:
                        melee[offset] += 3
            elif k == ZEK:
                weights, value = (melee, 18) if adjacent else (magic, 28)
                for offset in range(due, 9, period):
                    weights[offset] += value
            elif k == XIL:
                weights, value = (melee, 5) if adjacent else (ranged, 16)
                for offset in range(due, 9, period):
                    weights[offset] += value
            else:
                weights = magic if k == AK_MEJ else ranged
                value = 5 if k != MEJRAH else 7
                for offset in range(due, 9, period):
                    weights[offset] += value
        for offset in range(1, 9):
            a, b, c = melee[offset], ranged[offset], magic[offset]
            if jads[offset]:
                danger += (jads[offset] - 1) * 28 + a + (b + c) * 0.5
            elif flexible[offset]:
                danger += min(a + b + c - max(a, b, c) + 0.35 * flexible[offset],
                              a + min(b, c)) * (1.2 - 0.075 * offset)
            else:
                danger += (a + b + c - max(a, b, c)) * (1.2 - 0.075 * offset)
        return danger

    def tactical_move(self, mobs, target, x, y, mode, tick, wait, healing, hp):
        if target is None or len(mobs) <= 1 or tick - self.last_move <= 1:
            return None
        relevant = self.upcoming(mobs, x, y, mode, tick)
        if len(relevant) < 2:
            return None
        baseline = self.future_damage(relevant, x, y, mode)
        can_fire = can_shoot(mode, x, y, target, 7)
        if baseline < 5:
            return None
        tx, ty = target.x + SIZE[target.kind] // 2, target.y + SIZE[target.kind] // 2
        distance = hypot(x - tx, y - ty)
        current_cost = max(0, distance - 7 - SIZE[target.kind] // 2)
        cost_of_move = 8.0 if can_fire else 8.0 * 0.47
        if wait or healing:
            cost_of_move *= 0.5
        if tick - self.last_offense > 6 and not healing:
            cost_of_move += min((tick - self.last_offense - 6) * 0.6, 14)
        if hp < 45:
            cost_of_move *= 0.65
        cutoff = baseline - cost_of_move
        best = None
        for step in moves_from(mode, x, y):
            length, _, nx, ny = step
            cost = self.future_damage(relevant, nx, ny, mode)
            if cost >= cutoff + 2:
                continue
            nd = hypot(nx - tx, ny - ty)
            if can_fire and not can_shoot(mode, nx, ny, target, 7):
                cost += 6
            else:
                cost += (max(0, nd - 7 - SIZE[target.kind] // 2) - current_cost) * 2.5
            cost += 0.1 * length
            if length > self.run_speed:
                cost += 4
            if cost < cutoff:
                best, cutoff = step, cost
        if best:
            self.last_move = tick
        return best

    def separate(self, group, others, x, y, mode, reach_limit, depth_limit):
        # Chase ranges are longer than shooting ranges. Stand where only
        # one of two synchronized enemies can swing and let its clock advance.
        def in_range(nx, ny, mob):
            size = SIZE[mob.kind]
            return (distance_sq(nx, ny, mob) <= (15 + size // 2) ** 2
                    and sight(mode, nx, ny, mob.x, mob.y, size, True))

        def count(nx, ny):
            return sum(in_range(nx, ny, j) for j in group)

        if 0 < count(x, y) < len(group):
            return (0, 0, x, y)
        frontier = [(x, y, None)]
        seen = {(x, y)}
        for depth in range(1, depth_limit + 1):
            following = []
            best, best_cost = None, 1e9
            for px, py, head in frontier:
                for step in moves_from(mode, px, py):
                    _, _, nx, ny = step
                    point = (nx, ny)
                    if point in seen:
                        continue
                    seen.add(point)
                    start = head or step
                    following.append((nx, ny, start))
                    if not 0 < count(nx, ny) < len(group):
                        continue
                    cost = sum(max(0, 5 - sum(gaps(nx, ny, j))) * 100 for j in others)
                    cost += 0.035 * abs(ny - 31)
                    for j in group:
                        dist = distance_sq(nx, ny, j)
                        if dist > (15 + SIZE[j.kind] // 2) ** 2:
                            cost -= 0.007 * min(180, dist - (15 + SIZE[j.kind] // 2) ** 2)
                        elif dist <= (reach_limit + SIZE[j.kind] // 2) ** 2:
                            cost -= 0.8
                    if cost < best_cost:
                        best, best_cost = start, cost
            if best:
                return best
            frontier = following
            if not frontier:
                break
        return None

    def split_jads(self, jads, x, y, mode, tick):
        grouped = {}
        for j in jads:
            if not j.you:
                continue
            grouped.setdefault(j.wait % 9, []).append(j)
        groups = [group for group in grouped.values() if len(group) >= 2]
        if not groups:
            return None
        group = min(groups, key=lambda g: (-len(g), g[0].wait))
        return self.separate(group, jads, x, y, mode, 7, 11)

    def split_wave(self, mobs, x, y, mode, tick):
        if tick < self.phase_blocked:
            return None
        zeks = [m for m in mobs if m.kind == ZEK and m.you and m.hp > 50]
        xils = [m for m in mobs if m.kind == XIL and m.you and m.hp > 32]
        pairs = [(m, r) for m in zeks for r in xils if m.wait == r.wait and m.wait <= 3]
        if not pairs:
            return None
        if tick - self.last_phase_move > 2:
            self.phase_start = tick
        if tick - self.phase_start > 25:
            self.phase_blocked = tick + 13
            return None
        pair = min(pairs, key=lambda p: (p[0].wait, -p[1].hp))
        move = self.separate(pair, (), x, y, mode, 7, 6)
        if move is not None:
            self.last_phase_move = tick
        return move

    def safe_approach(self, target, jads, x, y, mode, reach=7):
        frontier = [(x, y, None)]
        seen = {(x, y)}
        best = None
        best_dist = 1e9
        for depth in range(1, 8):
            following = []
            best_score = 1e9
            shooting = None
            for px, py, head in frontier:
                for step in moves_from(mode, px, py):
                    _, _, nx, ny = step
                    point = (nx, ny)
                    if point in seen:
                        continue
                    seen.add(point)
                    if any(sum(gaps(nx, ny, j)) <= 1 for j in jads):
                        continue
                    start = head or step
                    following.append((nx, ny, start))
                    dist = distance_sq(nx, ny, target)
                    if dist < best_dist:
                        best_dist, best = dist, start
                    if can_shoot(mode, nx, ny, target, reach):
                        cost = 0
                        if self.wave == 68:
                            for i, j in enumerate(jads):
                                for other in jads[i + 1:]:
                                    if (j.wait == other.wait and distance_sq(nx, ny, j) <= 289
                                            and distance_sq(nx, ny, other) <= 289):
                                        cost += 100
                        cost += 1.0 / max(1, min((sum(gaps(nx, ny, j)) for j in jads), default=20))
                        if cost < best_score:
                            shooting, best_score = start, cost
            if shooting:
                return shooting
            if not following:
                break
            frontier = following
        return best

    def jads(self, mobs, x, y, mode, tick, wave, s, wait):
        jads = [m for m in mobs if m.kind == JAD]
        healers = [m for m in mobs if m.kind == HURKOT]
        focus = next((j for j in jads if j.uid == self.jad_target), None)
        if focus is None:
            self.jad_target = 0
        healing = [m for m in healers if m.healing]
        fresh = [m for m in healing if not any(t >= tick for t in self.in_flight.get(m.uid, ()))]
        clearing = [m for m in healers if not m.healing]
        if fresh:
            targets = fresh
        elif clearing and focus is None:
            targets = clearing
        elif focus is not None:
            targets = [focus]
        else:
            targets = jads or healers
        if not targets:
            return None, 2, 2, None
        best = min(targets, key=lambda j: (not can_shoot(mode, x, y, j, 7),
                                         distance_sq(x, y, j) ** 0.5 + j.hp * 0.025))
        if jads and wave == 68:
            step = self.split_jads(jads, x, y, mode, tick)
            if step:
                if step[0] != 0 or not can_shoot(mode, x, y, best, 7):
                    return best, 2, 2, step
        elif wave == 67 and best.kind == JAD and self.jad_target != 0:
            if sum(gaps(x, y, best)) <= 1:
                step = self.safe_approach(best, jads, x, y, mode)
                if step:
                    return best, 2, 2, step
        if any(sum(gaps(x, y, j)) <= 1 for j in jads):
            step = self.safe_approach(best, jads, x, y, mode)
            if step:
                return best, 2, 2, step
        if not can_shoot(mode, x, y, best, 7):
            step = self.safe_approach(best, jads, x, y, mode)
            if step:
                return best, 2, 2, step
        return best, 2, 2, None

    def step(self, view):
        tick = view.tick
        self.t = tick
        s = view.self.array.tolist()
        x, y = 31 + round(s[10] * 32), 18 + round(s[11] * 32)
        if self.planned_step and self.last_position:
            old_x, old_y = self.last_position
            step_x, step_y = self.planned_step[2:]
            if (x, y) != (step_x, step_y) and max(abs(x - old_x), abs(y - old_y)) == 1:
                if (x - old_x, y - old_y) == (sign(step_x - old_x), sign(step_y - old_y)):
                    self.run_speed = 1
        wave = round(float(view.fight.array[0]) * 69)
        z = view.zuk.array.tolist() if wave >= 69 else (0,) * 16
        mode = 0
        if wave < 69:
            supports = view.supports.array
            for i in (0, 4, 8):
                if supports[i]:
                    point = (x + round(float(supports[i + 2]) * 16), y + round(float(supports[i + 3]) * 16))
                    mode |= SUPPORT.get(point, 0)
        mobs = self.observe_enemies(view.npcs.array.tolist(), x, y, tick, wave)
        if self.incoming:
            ids = {m.uid for m in mobs}
            self.incoming = [(at, uid, cap) for at, uid, cap in self.incoming if at >= tick and uid in ids]
        current = 1 if s[2] else 2 if s[3] else 3 if s[4] else 0
        desired, risk = self.protect(mobs, x, y, mode, tick, current)
        if wave <= 66 and len(mobs) > 1 and s[0] * 99 < 75:
            # Very low health merits a reserve against projectiles already in flight.
            risk += 4
        if s[1] == 0:
            desired = 0
        self.prayers[tick % 8] = desired
        self.last_position = (x, y)
        wait = round(float(view.loadout.array[25]) * 8)
        mask = view.mask
        if z[0]:
            target, weapon, style, move = self.boss(mobs, x, y, tick, s, z, wait)
        elif 67 <= wave <= 68 and mobs:
            target, weapon, style, move = self.jads(mobs, x, y, mode, tick, wave, s, wait)
        else:
            target, weapon, style, move = self.waves(mobs, x, y, mode, tick, wave, s, wait)
        act = {}
        if current != desired:
            act["prayer"] = desired or 4
        potion = self.potions(s, mask, wave, mobs, risk, wait, z)
        recovering = True and wave < 69 and len(mobs) == 1 and mobs[0].kind != AK
        if recovering:
            hp = s[0] * 99
            allowance = min(77800, 3000 + wave * 1120)
            reserves = s[6] * 48
            heal_at = 89 if reserves < 48 - 0.19 * wave else 77
            if wave >= 51 and reserves < 22:
                heal_at = 91
            safe_jad = mobs[0].kind != JAD or sum(gaps(x, y, mobs[0])) >= 2
            if self.rest_anchor == mobs[0].uid:
                heal_at = max(heal_at, 89)
            if hp <= heal_at and tick < allowance and safe_jad:
                self.recovering = True
            if self.recovering and (hp >= 98 or tick >= allowance + 1300 or not safe_jad):
                self.recovering = False
        recovering = recovering and self.recovering
        if wave == 68 and mask['consume'][1] and s[0] * 99 <= 111:
            if any(a[0] == b[0] and a[1] != b[1] for i, a in enumerate(self.jad_hits)
                   for b in self.jad_hits[i + 1:]) or risk >= 55:
                potion = 1
        if True and not recovering and 48 < wave < 67 and s[0] * 99 <= 65 and s[6] * 48 < 11:
            fixed = [m for m in mobs if m.kind in (ZEK, XIL) and m.you and m.wait <= 3]
            if len(fixed) == len(mobs) and len(fixed) > 1 and max(m.wait for m in fixed) > 0:
                slots = [set() for _ in range(4)]
                for m in fixed:
                    slots[m.wait].add(1 if sum(gaps(x, y, m)) == 1 else 3 if m.kind == ZEK else 2)
                if max(map(len, slots)) == 1 and tick < min(77000, 2500 + wave * 1110):
                    recovering = True
        if recovering:
            move = None
            if mode and mobs[0].kind == NIB:
                for point, bit in SUPPORT.items():
                    sx, sy = point
                    if mode & bit and sx - 1 <= x <= sx + 3 and sy - 1 <= y <= sy + 3:
                        move = travel(mode, x, y, x + (4 if x >= sx + 1 else -4), y)
                        break
            potion = 2 if s[1] < 5 / 99 and mask["consume"][2] else 0
            if s[12]:
                act["attack"] = 11
        if wave == 68 and target and len(mobs) == 1 and y < 39 and can_shoot(mode, x, y, target, 7):
            if target.kind == HURKOT or target.hp < 40:
                north = travel(mode, x, y, 31, 42)
                if north and not recovering:
                    move = north
        if potion:
            act["consume"] = potion
        if True and 50 <= wave < 67 and not move and not recovering:
            move = self.split_wave(mobs, x, y, mode, tick)
        if 0 < wave < 67 and (not move or move[0] == 0) and not recovering:
            move = self.tactical_move(mobs, target, x, y, mode, tick, wait, potion, s[0] * 99) or move
        switch = (weapon == 2) != bool(s[15])
        if switch and mask["weapon"][weapon]:
            act["weapon"] = weapon
        if (style == 2 and not s[16]) or (style == 1 and not view.loadout.array[22]):
            act["style"] = style
        self.planned_step = move if move and move[0] == 2 else None
        if move:
            length, direction, _, _ = move
            if length:
                act["move" if length == 2 else "tile"] = direction
            elif s[12]:
                act["attack"] = 11
        elif target and not potion and "weapon" not in act and not recovering:
            act["attack"] = target.slot
            reach = (7 if style == 2 else 5) if weapon == 2 else (10 if style == 2 else 8)
            old_pos = self.last_shot
            if not wait and can_shoot(mode, x, y, target, reach, True):
                self.last_shot = target.uid
                self.last_offense = tick
                if target.kind == JAD and self.jad_target == 0:
                    self.jad_target = target.uid
                arrival = tick + 1 + ceil(0.3 * hypot(target.x - x, target.y - y))
                self.in_flight[target.uid] = [t for t in self.in_flight.get(target.uid, ()) if t >= tick] + [arrival]
                if (weapon == 1 and not s[17] and s[9] >= 0.75 and target.hp >= (110 if wave < 67 else 300)
                        and (wave < 67 or target.kind == ZUK)):
                    act["special"] = 1
        elif not move and s[12] and z[0]:
            act["attack"] = 11
        if len(self.in_flight) > 20:
            self.in_flight = {uid: [land for land in lands if land >= tick] for uid, lands in self.in_flight.items() if lands[-1] >= tick}
        boost = bool(mobs and not recovering and (risk or (target and not move and not potion and not wait)))
        if boost != bool(s[5]):
            act["boost"] = 1 if boost else 2
        return act
