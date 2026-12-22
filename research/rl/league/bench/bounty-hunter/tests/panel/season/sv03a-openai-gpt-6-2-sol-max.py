"""Bounty Hunter fighter with bracket-specific equipment and combat tactics."""

LOW = 'stats=50,77,1,99,74,55,94;sets=9185,13734,10828,10499,1712,2503,2497,7462,4117,2550/4675,13734,2414;items=;food=385x3;combo=3144x1;pots=0,0,0,2,9,3;boosts=;eagle=1;mystic=1;smite=1;ammo=9244x100;runes=0;book=ancient;quests=;more_runes=560x320,565x290,555x180,566x80'
MID = 'stats=1,99,1,99,99,80,71;sets=9185,13736,13896,10499,6585,13870,13873,7462,4117,2550/1205;items=;food=385x4;combo=3144x1;pots=0,0,0,3,14,5;boosts=42;eagle=1;mystic=0;smite=0;ammo=9244x225;runes=0;book=modern;quests=;curses=1'
HIGH = 'stats=50,85,1,90,78,52,94;sets=9185,11283,13896,10499,1712,13870,13873,7462,6920,2550/4675,11283,20982,20990,20986,2414;items=;food=385x3;combo=3144x1;pots=0,0,0,2,9,3;boosts=;eagle=1;mystic=1;smite=1;ammo=9244x240;runes=0;book=ancient;quests=;more_runes=560x320,565x360,555x180,566x80'
MAX = 'stats=99,99,99,99,99,99,99;sets=14305,13740,18111,14663,18691,18659,18089,7462,17759,15663/14385,13740,20990/16012,13740;items=;food=385x2;combo=3144x0;pots=1,1,0,2,11,5;boosts=48;eagle=1;mystic=1;smite=1;ammo=9245x900;runes=0;book=ancient;quests=;curses=1;more_runes=560x560,565x310,555x550'


# Normal weapon speed is halved, rounded down, by Express.
RANGED_WEAPONS = {
    9185: (3, 7, 1), 16012: (3, 8, 1), 4734: (2, 7, 1),
    11235: (4, 10, 2), 861: (2, 7, 1), 17737: (2, 7, 1),
    5667: (1, 5, 1), 13883: (2, 5, 1), 13957: (2, 5, 1),
    6522: (2, 5, 1), 14200: (3, 7, 1), 8871: (2, 7, 1),
}
MELEE_SPEED = {
    14305: 1, 13899: 2, 13905: 2, 4587: 2, 16301: 2, 16300: 2,
    13290: 2, 4151: 2, 4755: 2, 4718: 3, 4726: 2, 11730: 2,
}
WALKS = ((0, 0), (0, 2), (2, 2), (2, 0), (2, -2),
         (0, -2), (-2, -2), (-2, 0), (-2, 2))


import base64
import zlib

ENTRIES = ((19, 58), (24, 44), (29, 34), (36, 22), (52, 17), (14, 72), (15, 85), (17, 127), (14, 133), (19, 151), (38, 163), (49, 170), (64, 20), (84, 16), (106, 18), (69, 176), (85, 176), (127, 174), (130, 21), (138, 33), (155, 48), (163, 53), (172, 60), (174, 64), (176, 106), (178, 84), (155, 169), (162, 162), (163, 153), (173, 136))
PORTALS = (((12, 72), (12, 133), (13, 85), (15, 127), (17, 58), (19, 152), (22, 44), (27, 34), (36, 20), (38, 164), (49, 171), (52, 15), (64, 18), (69, 177), (84, 14), (85, 177), (106, 16), (127, 175), (130, 19), (139, 33), (155, 46), (155, 170), (162, 163), (163, 51), (164, 153), (173, 60), (174, 136), (175, 64), (177, 106), (179, 84)), ((12, 72), (12, 133), (13, 85), (15, 127), (17, 58), (19, 152), (22, 44), (27, 34), (36, 20), (38, 164), (49, 171), (52, 15), (64, 18), (69, 177), (84, 14), (85, 177), (106, 16), (127, 175), (130, 19), (139, 33), (155, 46), (155, 170), (162, 163), (163, 51), (164, 153), (173, 60), (174, 136), (175, 64), (177, 106), (179, 84)), ((12, 72), (12, 133), (13, 85), (15, 127), (17, 58), (19, 152), (22, 44), (27, 34), (36, 20), (38, 164), (49, 171), (52, 15), (64, 18), (69, 177), (84, 14), (85, 177), (106, 16), (127, 175), (130, 19), (139, 33), (155, 46), (155, 170), (162, 163), (163, 51), (164, 153), (173, 60), (174, 136), (175, 64), (177, 106), (179, 84)))
DIRECTIONS = ((0, 1), (1, 1), (1, 0), (1, -1), (0, -1), (-1, -1), (-1, 0), (-1, 1))
MOVEMENT = zlib.decompress(base64.b85decode(
    'c-qw+If~@SHU%2wW<f(a8uBVC5cDM)>I!NoXeXLDn~WyxZ++{NXGo(-OVn3vQY<g_P-eG`shP>`#f!JE-9>r+eR(;bPffG_!+M(L'
    'g+H(ACwkzWM?Vx22}Dmm_h*@=VOZb5{$V`>f9CnVz5jNbo&f)e0&(L|AR-}IpJ|Hu^!i!;VR_tVJQ9r@eg?@93(R_a!f-#Gp7`(s'
    'Q23W*NSgWfMBK{*5Dq^@emVs{8F+@oJB5FFE*TV35F+Sr1)ot6`t=kESc!sG_{YB&{T%-D-wprpx5IzXcXw@n>bkx^Sc0Nj-_;7R'
    'CCJ_TYF%CNYGH{ZbmHIW!5kmXkf0wG(aru|@d{>p>NdL&3$O|Mx30Uq^FRC56kO9hRsp`dFsK-mpO_i8*H7&LU3cZLY=5vk!TJ)u'
    'WS*cIt3XeIHNoB=?07-kRCnEOscqYb!cP$o!yNUfN5;Y*>64C-3qM6vD-d7x!Qv3H@DBxeuMhoxh*-aL$S3$iA9R$?ps2qJm-Bug'
    '{QXhjOVp!jCda_Otcbyv%cZ*VZWZuX40Xi(-8wgdK8cX8b*+s~S4$TE`feoUY*>DARVHXV5~Nx8Tm00vz=x~K1YGF&@Q6JU)pxd?'
    'VgLnQ4Sd3|l*_f)t1YnOMO@6ot<<#ZFHkJ`@pynLD>{JCvjTURS&f(f6-k*?A%zPf#EP`kRAb2vBokmh6T{$3VqNmCA(;U4FQB`|'
    'Xqifk>_!JVXG@$YEmLeQFv#6hnF)W_T^}N01Vgydfl92*2f*)Q2uV>W$JDu2waBtGn`E#Y0Yr|rkrT`~oD2VQ`*^Ung|9rFfjQLZ'
    '^J^&=q$>&F%2B$Zf2|}T({(k#&WQ}rR-~D96aef@!x71bei;=!)14<4)J&2+LY8`rpmg|m+ND&mOcNnbynuAGN2A>p{D47GdOtRi'
    's^5qT%^rl-7rY?G>N?k#*!HaYjV=ag9hL(q7EBN|P+|>x*EwxbwSVJs`~C$yK-0RYKSnldpx{Vd7j;fXO#3&kKlBxJgzfnGd=JQG'
    'g-)}a`KWUm#6*7x^uxLltm=sTYFxp{hINZUOq_ZlX8m>w6OhhvxUORm?}pkeyfP~Sa>B(SgQ^zBc0sldqxtIy{O883>S*j;jhYug'
    '4K)<uwday~oqO9a$lzdRCL^ckc!x2XfYR!*M%|HNl#ZaHEGJu`X-GgRt{np~;Aiz?4*3bQ)%pcZbykjN6J&!LBY#wi*qxhdPJv(('
    'ehlxoA{*2+__2~f%8Va6*@PcM`&RQXh5(`jgia0yIKVaZvk5<j_N^w0ObswY^*^*K@xi_pt6u&AIlfoF3Z4nFjc9tR2ga>fA@Vpz'
    'Id|p-Gz|X65<$_Dy8;s<G>*~XR+EG02`GYSNVMcmi0^DiRn9Ck?a{1ck~>_+oT8$xvAnV|<MuDhZAuMqp(GE!s+F@bBbH7On%+`#'
    '3^8$_#Kc9GmBa2J<C8IQphTQxSvgqL@g;vUd;!%X=2ewRI2&0#?NwKqpxE$Xp$C4H8xSO*`JTgz4|4;4hUh2xvLQn*TQ7&0C8FD<'
    '#${(4*CA#Jce{9r)kaTL{Hau%>_3Z=w3h|0jh-k>i|>h`DwtXJpAEv_{MQGrjh+}x%iKpkRc${TgkJ;L0yj^VAd&mXrYa>89n`<`'
    'y%bzYbz8IuU8*U?a7A3XvXoS}MT@G2e1j%jKKz0|CDk1gEn1oBF#ApLr=&U=EvlM64k@sbvL!p~z#}7{q@F1nP+(0e_)#+bTF(?k'
    'k<_2;);=gA9V({T8sk&l+5|aX!VqBvHs5nm6$@8M=rlrskzCb<Zu33H9xl-b5hdLuA2+jkfCD0tK@TSV2L+aK-xH!!(E;`9sJ;S|'
    'SjMu<9=4!7>9YjQfa=%XYFPGE(z?@U33TS?;4J+MFgt`$k3p0`XMO{&mZb|JR861xG2oNLeglrAi+1oej?hK;jr<+>QX?+!<zE+m'
    'ykDp=?8c%Tq5Na%Le!@rP!9QE<9b~cDF%yTB{laD`#&!F=0+&UqLJ)f!~T!EXg5MVEUNKIu3iqt-$<ssG<+5a%al*#|H&mOG(9r<'
    'uVa}q147(H%C5;t313wRc3a`DzArN9P|*6%j~w4)=nVIl48LM8#qLk1W8y!tPDzIGuaIFxKV&BSIM`pC?Xan2h(o;qWg(|Dxfpq8'
    'IvJuP^A`%Lk|HaAMEp%h6-Tb+vlK?-j*P!S$lVO0O>=z~66j;oznej{`<O+)fD*$0Wp<)86of%k$p{T8fP4jJ(&>$822oiqB+`4_'
    '6j*+wSh!r%l!NY=gkh8d%a1#8{$%|!>G~@oVHgZwargsy*pS$XqZUgRg%gI63HVSRwoYi*l11TT7bW2HWk|hh-IDUL{8Ex?MIJ%+'
    't>(c5nI-E^g7ULkygSG&d72oVj<i3kFiVN~S<iyNhm2qd%b!F7is(DYWsofNr(OWicW{WW7OTBdFJSLGfGV^rGf3R9WRgebc7=9z'
    '20_4ps1o=WFb<6mo1J23-#c26+vYL=Iz6^09%y%@4&LePVt@cC;~EXLNiBU4{8j_TtdCA87kjm&kX^pb;J4<sZh3S7!P^hksY~)o'
    'A=|-$;BT7OOCRk9vma!$?5fzrUMZxOKHZ)0Q*`rTy4DE*V%d`H`1lb`*lhQM;invnt$~|tzWzp?`c>jbjh8Zh&|+W?KMyfk{dxPm'
    'z~%OlNi9Kk_p_1l@t-#S`(5Igx3iL!tR*~s&BS<6zWCWl|F~`ch`9;_FHm-JF-R{_k~C=Lz^>(QS;wY*+_rxxiL|or(00zYWiQ#H'
    'JIf6~pQF(1KVM$2Uj0im8e7sCNY4!JBh>J)T!EE$acZ5q;Bg651+0|9yAl7jmmdu?Y!TJ)u)^Il*D(Am1r0Nik-s(=)lHj2P|=A8'
    '>>u_Wl!E3TBJu~O__Qm43#lH^^^AMi)@Mps%~9Hu>}O>L7F<YGI>E?%9k}IXa>LI%-|2^Of9dQA>WVgot29a{7@4mFw~Rpem)rD3'
    '5;^-Yt5i6joZ1*Jq$-|Z6zm^Z>}5MV*#E}XS5PIkeL1p*@bB9AAdAz{Kd>JSaNk9+|0^XIs>JZV5TSR*B@P;B=jb2UkA~dA{+$Ch'
    '04-rP-)l$1qfsG}v7Tvly(;DzfR-Hcd1XiGFRk5wa>K8haa$6I$)O&OY{eli_^u!-6c=prz|ZB4(LO@I{O9=#Slba7I!Ow!fQOX_'
    'bZog(Cfv2)^b>@Yg+I#6aWs@fX+Zx#Fm(7!>NsXZtQ2Bu$JG?vRoOh>4>S~j{()fLV%(J>7eODu0M}mUfa*;N?*4%={JS#bB53R_'
    '(?*FJ@u5wdQ(WmD-2DSS)yp1bL@#q*nz!@ouiM?|qBv_8uqnt|_YmqI@GQ$D8lKk!3~${xx~M=c%2v-lr;nV>u_)BL^<^!HMJU`6'
    '(2BAV9NfhR4jI>me@?Nv3MNEXAz%cnG>^tDA`1Ay4s<GobW?P$MF`RPW0{=?aLc#?ez5f1ez*Rd7lASy^V^pzar$k}1LX08m{odB'
    'R9r6jnb|+T@u<s25$my9g#}<r$?T5*B%tZQcM^wIBwMncJC1@77)7vHdH>HzQ34+oH5fy^A@moqO*y>h7II^ELx@oXkCpezsMC4u'
    '6USU6+DR+TgaCKK&jTomLX^g|@~O91FQt@ja$4e-vJyv@shNK(ze9f%MaiHbBS#3Sl$FE;LJA894R@mbXrvGgF)|90UeY>i0wIN='
    '`c0{1Lg$7UT7YD;tB>@Ow?PvKDOi<3`|IifWWcxXlfKNFfJiZ&G4Z-_0~Ny%0V^}LRzunmcTH$4w;$R8eiZJaGN8{|B<|hXv%6-p'
    '$OmgYoSoFO747fLHR!GZA4*zM@~;R-oRz%B+sl8;VW*JKL*^cCZLZL=2d<gbu@yon1B9lN9?~lCAsN973t>3r!@q@CM9n)L$vM)^'
    'aqUP<{$5YgshW6zRRN<3*9d7jO=_yJ`&<+IQ?rG~FY4wv<#Jf8w6~K>BH1ASFq)X}HrUJ>o>%2w1$qPiJ+81lcOZ~wWpUOMtk6)X'
    '*q^(w*_8t@gN!<M9O!Iv_xtZMu7HMN99P?Q7zGGCHF*uhVgyw5GzxbtOuC5wo@&7zu-_V1SJt#=k;>8JWXL=mw5y?4GSmipE8io4'
    '7rjj9W~KtD8P5NRc2_M6d)Ri~)Te2QW+ICs8?;IuCV<ASy%NiG$Ne7z|41|wd21Ego_DP|f6iZtcF5By@T;ARko@6qVRwN0KjQ#R'
    '_YGPm!t~e3B+zV(v-{t~?qEGY*Zu+MCkUzzle^f@wx6=HMki8!?@+17W5MsP$WyW`oPe8ov}=*UTTgV-P8|t92J`9k1}F^~mJH{Q'
    'k7;-=@>$%7_#zu3?$1h?s1}tGv59iVP?dO?xtQ=)(I$n6FS4=K5KvoUg?JkHQ)KbFuo=5BT`VOQ<ypiR*)VE>hC@l2Nj3i+D2SIZ'
    '&%3Dq{_^sloAG>qgotSx@xv<wzTaEl_hP^}b&9UN{L4PyG|-pu53kRw`icGt5|lzBf#`L+l6!M-&{xpDqS2O6aQmP~5s8Q>5;0Dm'
    'Z!Yh$Ij>JRf*f;5Hb{n8V1|Ju1)i+F_yG{fQKZd$dm`?&QUJn`pH6{K27W6AAj@;fppb$PL4Pawydv_~bpC7Mr~B{5zZd-+{`21r'
    '|M0iNf0TRC_N%3Pte@XN`@eEcU}>BSkh^zkqbp5WvJ$gvd)J3EB<M#)bhE!#-Uz1*+!A2({N?I=yz@W%)f8OQJl1la-Wd$M6<d$H'
    'vjZ@%LpcBZ&*mGgFX2n(37WAA^w&=tY$F_Vg~G(_rn)_|8SMgBf}gvh*)?S9k!8%OPdY*_{1j1b*VQk7!{QLJ@DBxeKdg8U$NQy2'
    'KEWUQ9F}3&Rs|m0Ep=3ceviH!w<A(+C9JNzTXndR9qp=hBQlm;InC2_x>~aMx3p@^s)eh{1Z}XkGrwxgRWe`m0=nRQ()_A1M<G$o'
    'G?kp0kjb_FsxepfEiUHaR%%+&Sa8fxD9_1?4$yUK6$fTkV`0rzs*u735n^~0T-nT-WCF}*V#g#qEcNd_Pq8KvVEzU82S{cXAG#RX'
    'jSh6qmN*F&*QE@B{FQ{&sOP9g7thv`5-alo@CUlFbKsY4oR8R}9_q%<5<ui=8#%#@!@2M;w~q&FTlmV;8CdlHe||0Hf^;PTTscZN'
    '^skj9WV)^f*g25_+KM!jjsj?9!{yQ^8~SBb@Jx5!p5HGz%$|4(oB{t%yKFe7*n#`33rIJ6G}@)}%>4#M>HXM5s(vFXG<(=Qb1#Uc'
    '({pTlR%-$7y=fE6asb7G38Dr{>GT|1RPEom+`fMS574wO>W`7l8Ysonb1Y&~nkJ_CE9eN@@pE5a9s5FsPP3f(sB;>`M1KhM!@3cy'
    '>WKX68vXB4gXuZ-Ld^Q@6eb||wzZ1E&Kw=KGAjad!o?wjsusp}LADN~`RfS$=f<q+Xl$g9C^8H+6yddJ?;5LeZ&;ZRa<<H5<n$a}'
    '&08tMf-8GJx+Bv-6R~8^Da=-$1*W-@vH*ToKjx61Fk2n6(LJ6`kPT{#{81^QO<9kX#3m7Q_>m228vOP|wt4{|U=F`|7()P20zxMT'
    '103KQ`q^Zk!|&8>)_h^8{)bj2KG@e{)yqF1$M@=2!81X&5lv6^z_=AFL>|W|=gz!<hQZ%hA}CsNS72h=tQ8$@H92^mfFg*7;2L{|'
    'T}M?10*Xv~G%K0p4wo^fsHkf!uh`oqmfMsX-a<(pd{rw)+b+T9TTXAOIfj@xP-5aD%gSMQknzcwI8Y)^vaB2|>iCjB8NPt(5%a3b'
    'B%F<`p7yG%OzN+n3h98lZa|QLlGjg#Cz#iC1A^-ZlP|m4YPc9?iCjPUxTr`XvlOi#gwPYY7_m&7>_3~felTX8XAGtnIk6>T`=x*H'
    'WDtIB{b0m8&lpV0+($lD?c;k+DeN0w=NU=VqR2ddd*nX8=ae8n%XZ#w(IRxIxYRjRP*$!it@-^`L%u;1E+78j{QfHD)N%XA9rOFE'
    'rjL)@Kkk^{uP(tVK1x7=HL2hyZK<zdilRvBPj+h`6p;=U(`=3Lscvn894}#rumYR!xu}YTt0Z)a;`XQKIj8pgevk}H^g%>PH_6A1'
    'HH+_nNMz81N&i9j{Qd*#)lq!~=APe=^$CPdp_ZT-Q2n~w(ER@Gn9lTB0-gCeI7|Nq=JzYI+hq_X(3#(Wt7Yjz2!+>HK^X8!;$_NU'
    'Uhfw|uW^JfH+5eLzSM}zd->OeAMY1_5}QRiLeVL2Ux`mcpd9kS#`U@?QVbTwN^0&Q_J3UT&5clyMI+g}hW#IR(Qbr#SXASaT)iBO'
    'zZGr{$HvH9O&5QXeFI=7NulYH(SIGwY^xrc=X*g=7o~)+Dg?W&a97_K8FVOU{pUxH?=f_S`%8vjv6o`^r_(X<pIE0P!}wRoFrpta'
    '6Mh`*ug!MYR5HY&UVyTYQ<_|iyfd8)(UJKJZHn&w09raS{-&dfBiHg-3ZrpH#@`_1ZU)h&xjqXC^s(vR%^=!+%%WdF3E}@TJ5d@6'
    '!XT<-goYGAz5+Ap^ro-cEz5;OdXJj|%a0Tbmus5xc7cTxhEWPEKkg*AfX4^|duv=cVHgZw$(6t)FG_>uG^uOsS$*JI-xHaD59ML&'
    'gmx`i6h3xQ0zO}c)T`DlDId!(C8<{A5oF(L9!!u~vhE}(KdZ&NgUphriP7mu`?CtOl$f9OEQn*aqlV>AA^}D89po}d7Wz{!0O&h7'
    '#8->eUa1$b_Z>hL+Lak3ZdfwOBXhe#yE=m)U_ev}{0kU|#)r*Lv9s@NPg9%A0O<7Co_L_$kve#%vx@-&q>O7c&?dF?LGW7*7_&Y)'
    'p<L|Ml0tU*HiO@q+q&h^0R(S9Sf?(@D}@%vMi+yAn%7Go?FO?SWV7t5*u-8bq?SJ2o$yn1^I^Ky2>@c*lI-~S5lz@^_k-c59E+`i'
    'n|u-93~hLN1nl5RECwdZqD`wmk0>h%b6151+1<}Z#>ao!`0sa#W8Th6R<f4x^feRXLHXimBmLvH{Uhco47@<u$;BYOL`l-1l>@t$'
    'zpc%su>C{CnlCX08wkg_VT=;pS#ALO9EE28`SN=8>R-O*tC1sTtrHCHBh>J)T!9t2H&CZ8cw7Qi0b(6AhL*w&j&0pFJgji{%ry-E'
    'N<o8M2aQl0jOwP%A*krY1NP6SSQOXHKSbmYOz~+~02fj{pz9g;u&vLOu$rT^C)v-+3@o^is&s;p`8sgR%jAZicfQjP<Nngw6Vw%L'
    '3|DECPB1cG2W}aG@GrONizIUPVOFVdJ~_29Tu4<s!6?{2u-MCXc(DJCt*@X;Z2NL#4dLIl@j(`+qkmvO8sNT*VE<RP?zg+{Uv4M5'
    'XHpb-O_oLWv<c)6_U|090cZ)U`CdC39*qi-jP*>b>s2w&0JP+g&nr7he`)RhlN)~3jN6hxOb+#MWGfDF!FL5wp}1g^2YxPZjP?=w'
    '<v-6~z}k+u&`DB&1w8DwoF3kCr%bqO!RaRmD+_;=m*Z$CiPC`nfnezHm(+25+w4qC?YNqPyDFRK`+<f6&_58&Ta3Fh<Ra(;7~tCL'
    '98kR}!QDR)hJROvTm+51W!flFBR;fgbBZh7gS&sgr+V3=jOb;~OY?Sq{dKz=T@+{S0yYI%>mEY=1D<7>M8orXfZ?tCMi&*RMcL}v'
    '=k$@2ITnR_x4x_eu?U4b0$Ncvf`hyGz#-$>@XskWSHXnnDg=yRmFCg7MMMEV*nv)^kZy|3wFn_Pe=M`}0B#vqzz>$5+waz&^CD1&'
    'V}AQ`B~HK1d4N2A5VK0JiHgewKQsI1Hy(A_C}KTUtFQn}DVg2zp9C}=7P%t&oB}_mAjzeSB3P`v|L3GAfscwBjG^8T`it169Nu#a'
    'xv{$;#3+Kt%6nzh={)v{V=fZyq?KkufIH#m0Te|cN@H62)Z43<Qc5>DE%8fPi6hI@%)gc2p+AbEWKfWiBZO4SN@4;bg@uELJJEhL'
    'Qiz5a83jo%X`MBJkit;?rc^Sab3+U*K(g7@M|#QIpb3N&tjeJMb@c!;;9K`eUuI1}q?pc_c-^>xieZR=m6=+rA?=8}CN!4Y5A6Uy'
    '3U^T%&}S_Y_ipXkT{BtagEbz`PU_i;_IKtQbk~3nB`qoWSA-+ZN?zmb<-g^yQ^@Bba}T#RS7_M-*UakJ3L%sMLeohPX%+a8jNpZZ'
    'Fr4z?-$E>+=ADk@9O>q`b|fZ$uP5nLO+3J=fYF3&gtVL{HC5Psu8IAr*}~%&b#t6@IV@J%+sP%7Y><B#P0V*2Y-SD5t8%Xby#fCo'
    'SJ<9A5XiH#IO_>kXed<d&t2H;$^n=`Mjbm2bT+yB{dXBxK*KPOtL-|B0tB9#yar-10xEhMg*z4|UBrJ+wcrleZw;#}Yud9&<!Ev;'
    'WF8LM)zB*$YJ<I%?-9U@UZ!(1QvuWr=YK@ItCod5Y&&o2)3ii0kwuXWS|tw?Kx5ZliDkOu{*QrwB$|o5wF+&|yVjgP=dVON<mnXn'
    ')y_po{_wZ3JHY*)ae$`#1}zg|`fFqoXg0>#{cmD-upXdm{{Zw81XYL0UF>JuPgz-`6DhxUsMO=J;CEN#DOnayz|B0`waDPDCpu}T'
    'j)WhB`E+^%l!gpThV#eAG&~piEN(=6kqr^|XC+Kji^_=DL^)%qN<7S5On9qklS0H7+1P3bs4cNVJPrIQvUpwCj9r*6mJ*BdEaHo7'
    '7_~sdp`^^Dn*R<I#7mgxUDSVndHK)Hc)mYE#59fg;S~bk@2&59F<_iJMb}>bWuI>v=u7yA*XLFJME?W{N+FRz^txTiy*W7OD`;QQ'
    'XiF%#ebA$bL_`#c7$?s+mv`Bm*C!l7jyWV7BttAP!@!aPPgY<20Epx$(q_Ir5%*dt0Aa{ar@$uzzm)=z<+)@~NI{68zZHC55&3I6'
    '|F!Vb{deQvi+&FO`R|5*_}k$>%Drg&)zUrI&u^gpU%4i*G|mOc-8;3>m8L9NiP^Qi>%$om^rIrW+21Q~gi{7?39xzoa&<o5`Jer2'
    '3a)7$YdKHv3<lnct;gNj0hrezoPYjj^NrS*@FnvE%~%Ec>!%I25stY+VPbYu-JaQuc7ZFw&t1{%8Z!0BGUn7L9U&Kfim0~h>X*M^'
    'afn#>hXTAGR=kJf{n8<y;17Kc%P?%K0*~#MIx0fHM_-QH5h=G4R#)DwI^4*PcGbEO8B4C5=4m=zEm{0qS~X_X!c}F0Hdx!4Up3|`'
    'nXh>PU2r~We$|+xkf>&wO3qBk<XV5#n5+607xQo{HLYkYIA$o6=VV0(=sLBE12e0!u;waNNa2DAF+2*cZ01Zd0p>HYW0D<~`uCov'
    'SQ7~_{{s92Br}T-U5xBT2Rdg<oP>(&QieeOO2TT?b5x^?XKP7`mH7bp1Krp;@XI#NN9<7#bz^4<Aab;goM6V`T=<vU$Ah&keC6p3'
    'Ec*XHzm{@Ax{?5{9Hkrj*GdvHT~`C_oX7xeMVd)R0kpE=a_N%|{W2<eraN!X?-w0rPdo+AfPbf5HXKvzz<t&Qq?<h&?b3PXeuJX)'
    'erzIDzY!IhJ#3!27sS%(Ikr8kwE*|tw25UofMUS}Q3IuPdX6os_HSHn-@kwdXj&Kb$H-<4l;Y_*7BMMJ6Vv<^bcF5rxv#H|eW609'
    'S<ZaaISpc>KLq+=-3V57M1FOR{`aWC^qhJjX8m>w6Oen`TE$>zjt*Oy6#+Tn;*ddA3uC(=TZhs7bp-x%V^(!EHqu8F8HO5)@Y=I?'
    'ja9iftjq^FTV^tHdXBE<t(0NGmAxO`k!hfbShD97W-HGE(_Bee06(iAbI4Datq$4f9?vGo1~o?hs1(trtj9`XlZZL|$ObhHetRNY'
    'y#Np}hu=JmA%G|Wp_79F4sZ?qY_iYccj`84zA#k(L#q-W>}#>=<sXpad-bc}nIPMUrl)#f+=>+<k7JZ`XI?<V;BPDu6fL<cFfnb`'
    'iVnA$96V1z5ky09jXlGzqpAY|MW#KPl}vJn%a~JC)HRk@?ClcEZAuMqp(GE!s+FT{m*Dd)r?=D`LrfefF>#S)<*+-*_+(5RC=n-F'
    'Rt^?*e94~-UqJPUc~xZ+&PG;Gd(~AY_18~@bU<A<AV@&T>!-pK%xk&<!S#d5mtAc&Tnw{Bt{;3{R3wpEiq;Q8=!sm6Sf)+(pG{jo'
    '7_-hZ2Gfh2*b=e*(!X~y2*0*|Fk+o&45nr7BcH1F@ja&$_6@J|j3jDNWS+l0av$GwN|2vrJ8!pW5xP`d>KrO4D_54*{QjyT-=GPX'
    '4}Wlee-(4;xc%df`TbSX$4BlTcg*ismtYkiC7{5XRPd9w)K@S?Q6%*zyR{FBNQa7Pw#N8Ww>CkJmoP+Ffz9_^RK>zo5;{e3`_uEB'
    'Q+s|tNQNc)Aflw3<m1Mg#dkm?GU&mi|Dbz*{{i*tsJ;So&+o_j1VX1!OVA9ce%)<oe*bn%XZkFG&iovlrGEqS`xV*kGKdoB%x}Qe'
    'vUDMY!fUG_4EQARGG#EY_Y0xdI6{}3x~~LZYQ*Ke{OiJx_X|IX&7vHk=#;mw#HS%p4*6i?dR-MM28&`PHTMwvKQ8*_MkvUlk?dW='
    '{*Sw8H$puus_{v#UJl0J3O9#iV`Q$Ti$BS}0Wg!K(DcaYzm8?LRS(Vcy&$NIQo>gig56fQtM7{pIux}2^CQRi7&^oKCBv`SOR@XY'
    '>6rLWtW%O<{3~P_(GQskKMwZSW;<*u8RAecKv~EsO)f^>nNEi2$oz#iMfZLHEgczu(^18dYxyjN(YPbyZxC`fgJ{!SpM?ba*!1sa'
    '5bZu@(J!Ec@PC<|C=CT+5LGflLkb{YfthrA(^u`5<w7F8$4!CdM~a2ZHBEWDz`_Z`C<T@ucamGcV+4V{H7=Ym42G}dN??)~rNMHV'
    ')HU|3K5(t?iA=zU^00M6yOt~pAG;_4pD#n|RqK|NkL8z=R4eibvTrpHCde#VcM_DJ)#BYjX35jU=yat0S%q0j%+Goj#4+1Z!}2GQ'
    'fFk-1av3BG{izoK^c@`HtHo-s)C<`A4xkF{$_x@WEScnyxm}@Mok0*VAgToZ1&l-E!)B-0*>|?5sm)~obb4%0Jkah)9lX=o#Q*_P'
    '#x)vflUn*9_^k$vSs$HHF7|3kA-jB=!EeoN-SX%Fg0~;6Q<vnGLW^Ugi$Ool>!pu&gV_(VS$0)yVy_fZOP}se_$j*iFkR~e0I_UI'
    'c6|JZCTzC*!SGX##n!-0zKCyzHatB7cJL$?0~2M@rq!QEl$C_Jt3re9?q?(8<3DZu_q)U~Z)YVdSxb2Onu+nCeDSl9{&Cy>5pxv='
    'UZCvcVvt^<Bx%sffnCer*5*>!{vl$`mzaVLgyY;WMv3k$HvoN(LbLyTdA)k|FJJT3$dR+w2?qBOYIs<#z>3@(s8bg_E`h25u?`wT'
    'OW_8`w(c4pR=9iS8is$Rph2#KMyL%&b<^e$RCMA2`{z?EifiT{BJu~O__Qm43#lH^^^AMi)@Mps%~9Hu>}O>L7F<YGI>E?%9k}IX'
    'a>LI%-|2^Of9dQA>WVgot29a{7@4mFw~Rpem)rD35;^-Yt5i6joZ1*Jq$-|Z6zm^Z>}5MV*#E}XS5PIkeL1p*@bB9AAdAz{Kd>JS'
    'aNk9+|0`Sf+g<lBw-ennDT=%%%OZQ)1ab%acMjM9w1m}suN@7KMukYmdZyL&s+ea0T5`zel^vzOw08f=4Zmu}ZAl;|hk7`&6^FRs'
    'yMm}tT(HRlKbJQ~`w0E=pXV=NZAV<_Bq_iG9(G$!4{y0sCfv2)^b>@Yg+I#6aWs@fX+Zx#Fm(7!>Nvh_b|$8FTus4UmCf`0KtloO'
    '9|-0x#$6e55%d8JaP4&tsNR&|?jH!lzbiv7g2vu5ZIq}HAKJ7z#g*>C-9O+{z3fp&^fKqAc{{)Uy4{T~inDeBn}V!$525}6&$3LS'
    ';dwp4@Ya2!iwe}DZ1wDO`pC%~i$c9yU)F+Hgu)#GttcD8!Ciddka2DJ=M<Z(U_x{i0!FY(^Jv^6qJSUlK&MhjH$~@Kgb<xSmf3j#'
    'w~Q;`2TRZGck9o25h%kkzkRt9r{Cs0KpsDcS*6!R#pQyZnf>z{kGgCWu^y{cSOBJ!%<lM40-6qsToHXvfuB>5<WfcvELPtCb5fMR'
    'M@0?BP;UtRMQl?J@41EC*xe9f6v1QVy)x=_9{a>G7m0S#N;4tAo$&JjilPvuF|B;+?bS;urJJ0V_@%7Gk!5P;-^%aMA4O3zD9FeW'
    'LMmk?F@cc6!a>8GXg?Y$L_>^>f~1$U&YD0-VW@snDw)u^A%+$p+3e~gz2t4s1VRc{Wzhb*dH@;lt^1@evnC)?OlM5IZrnh{Fhs!0'
    'Os&<BcEnv18q4j6c7Pv+yQmE4vlfYaxAyF=nJn_b8V_eD^=w7^J97=XYruz+mX!P}!VzaBukrTs-*VU~<nxfZhg+K~wCsUvW_4_Z'
    '5Xu0d>7<9W3VcXL@WMhEPWkX}Ar?{dPDgT%baPxg5|h8zlXR*k9$;0#Xu>r@T27OiD(pVj#QxN5;qi;QIZnA87Ax)T<dR4>$UlrG'
    '=DQ6xvxetYxmSVSfParGY|kAC<XKsq^#m(46e{-TE^Kz?0L&nxjvWU&o80~WyNoNKVHn5Nb{$3m0#8j|1F;wZ6+Ml@9Sf5#;=iX_'
    'a0l$ShSild?OCL9G&vbE4+rgP=#>n$!QRUE2;fC8)47?c0BVNwKcd}L%fcSEoj3JqTB4cAqR0lVl7|VPv1_lyGTm|i$G|@l%|zZ>'
    'g|_EiYtEnZSE3#AbPD`x=OQG3_*>W=;Qr4zK+}DLmWeR^H8Ke_8{_Q$H?ccd574!L0Qw1ns>9?i_OtD$tgO+Al;1m4>hW0cyDRdP'
    'EDI;#W*+TYWboD#owQR&!jHjxI=ul(Lxv^8`Qu|6o{M}IHzK~shKT#K5+<reWkhVEoH0}-9%e2kyj8SGA>xZ{Y&8VbmRKR42L2RT'
    'ye@3UE=(6oiA8x9@kKU_TA<-jQf5-ke+LTUCCu|K>c79d{O4vo-yb1jnnwKa3W4wU*7v;_Fi!smFulPO'
))
PROJECTILES = zlib.decompress(base64.b85decode(
    'c-qZfyNct=)87FvPUjE1IMLu&aiEV$&%y}@<`pzxa8iq&&B4&|L?<$S1_y&9;jeF!x~eZyOWm>!%la~wOWk$()upS}ThHU=fBf;A'
    '|J$hNo6sLVZ`Rx5<>`5|dU@i1Sg4m9{u%#-KNH{Y-rT<EH#eTEZG5jKP3T(%ySX1tbyydt-C=b)UiowW-{tE3y9@tAexdWN7T0?('
    '_#a-XHGe6diO<gB1OB3WQ@qRH<WH~i0vF@T>ZiUh-J8J4XkROu5Fx;P<m(@Pm%qGyZ-35lo1FIkA@4%I(?8QM`Zv{6c`sLxYolo5'
    'i?J5JxNGSYZ=6BD{zmuhreCdwSX6c+zwEjJLH_wR@loq-dEaW9^ws1qiVqdV`Zd3+bxR2I(XY3UE~@^y;&?H3R`bqe^5r#)w^ydG'
    'eWi;b*ZpkVZM&C6zmS-IaRs$~XZNp(kGA^jit}fYZ%_q%C&<s%J^N8Qx*IU*m)v*uf33YDDAr6sJ(ZiWmxGRj4Ejg&vJ|23Dkb%i'
    'kH62Dej&Br5xguJiQVq@fCHjmO6@L26zho1&O!gve?9$5>E4&1So%9v4y>801GVg5EjxmAZOoU)@UOlBV330R8(ca;x?CG&Rkamu'
    'O{=<@#&J*j%W*fLz5<_B3i6xkw_FgAB=0Yu(yA&es!i)!YOPC;Z`#}7{QLWOjlKc(6)5NHk>;YP5;kEi4gGIJJITFn1Rl}m?_FC#'
    'VMX{(VNljwM)H!r0VwA#zXqW13T`rj+w=_>z^46AS`o2RJtz|kvHxT-G7M$(*7ZUsdAc>jl<Z;Cs&{JLfl;{-#qk;;0#KeN+<+i_'
    'e>p1TKV9#dx7<A!=wuWVNh1ueCK??rtwOu}dd-3$w6`;O3sR)G{;Z404Ui1~zRhXyxIFyJ*bs&gjK}S74~E9-ngx&>JZ;WnFod+f'
    'Y`nxumR|s93`>F5KN0p9l(NfCyMPl)3fQpzVK9;+VJ3G=kbi?4(-g8n3&!amC%#P^CdvP(+g}+VO>hvWf1Lh=oI>jXpb)lA!s*|$'
    'u=;5@3YJl(iY>q~4wyV3!{ujC{WR6*?(!*70*i;~@f_pww67r%D9Zp}2urnk`?=Gc?^&h1vJkw1rYZyYO<?xzy9rUwlf0$5rkDk6'
    'aOuZyKEnn-mfePc7J{dLU%i0UXV{kBhJY60^2>amHv^7kVrlR%$KU4-^L|t^9M2u(o<W^4b(Otb=?6HRMozy2fGU)^XgtWj9Dabq'
    '@9d4)E3G}+dxx`Hj`GVdzcY^iEo1=jf9rb_ZwQzl;DEqCHZlmR+~qln<4lii*8=~5EvNdHmNis?jqv)CLVsG~(IvkUXvic>;P)kk'
    '{-oj|QNuZrhD>6s!HYsUez5RAq)bdCF%q>esKuB1&BFf<b$fq70H28k3;%Z+v7YLC0B5RcnA<QzN$hN|PJ7<1@1L4+)Cov{24$B@'
    'Lb_*ps%<7UW9haLR`?Q1#98nWa??i#=hOJWP#u{cL@PZ5uSm4vCB*6G1s4EtP^_8Xk8I<ID1I9b8JQPcfSGEV1wp&7R1y&XB^WZ2'
    '7hFV{Iy7EQLegrff#Izgj%F?5ce!*2g%P0XHyyC%V=$PW+V2{@9C&HDrflgqxSm7*g-zAqa&#Mn6D``S)b$UY&VPA+1nBREfTp0f'
    '(FH-j;Xsa0X53+eOg?Yv6!jZMB~Rz;yTz)xT<!_wjIy7WPN6^hC2y*yuWLZ8pxPZDqwJ?eJ<@+a+w{4`3Z8#FC8vKpD(NYOzW&7Y'
    '-=X-i4jbUrnx%FM5Gn~?wKuMH>(K!6-|ON9!BK|+?nNb)9Yd%DU6tO9X#w<ePQOWUINYAcj$xQ%UX?D9X#v{$6NbIxh#R<rZL>Fk'
    '<4>GteW)7<xshrEz>44geg0w*x?|aUHQh+5gTxy+Vgm4UJpB>zou;oByH37+pqwJ<M;?3>1d0&iP8bcTj1F%h_e9_ci63YUH_IxF'
    'b?*d4>oAO=W&D=X3ri#}rWy}YtR&;NnBJyZBKAMocu;L$()v$$H~<~;f}y1KpYRB&m(T_vFBo>T{uAP>`4+VSSc2h=)(=3m^<6f)'
    'i;XQ800I{vx}4G_i`n+X(w4OT^KTLdKHHvH+LGarVYKxcAAd?iKhc(Zh9x%Idc~}C0<I$J1y+>)p#L><r4w)!Q7^C~`RjP`UBc@6'
    '>@U}!B>xp%4IK_FBv(Vk+xq)V^Ir)!AWyW&)HhAFr}lS_{v`65C0c~wJ{(phyCp;aL_XVSQBq@u2!u7p4>J$M68UVSMM;erQt-g='
    '`H=~gKO+`5sWF2#LaXV2HH&>FRQ@cTn@7boaIC2QKSna^l*OGR5D5R*#T%(#S|ofmXV0huN$Z#D;*^~s<_H8aV8E!uRTmHK0AmZ)'
    'RG+kbZ+4}BZhsQxi}uuipC7*Rb9Wj*WI$wLe`)#8?C@2fk~Rq-G7uWIznP<NX#kNSpwj-b#lk;k`fR!k83GE&J+A-p3UBa&{?G77'
    '<GU7w0@H^4%J?Tzr#|5gUhu|zB09DHGh`tQ7O9IJjz4(WCv-vcGa{lH;t+^M;0^olFc&=J@mak3oi9GVpSj>6B%&z{8`1B={vKEw'
    '?{QE>Q$TH^-(ipa_pH(X6v9B`Z^Zsahp(1?(D+q}{dYJWFVp)eEJ6PXn=5jDu-;CF|I0X%*uS#R4~{56yssmPTy&1#Ua`x*Yysk='
    'Jp=5&<M?yJ0>n&_71Le`{~gnxF#E0+*Ya6r%6ZuSro{hhaV?)^rkqm)M&jqm@xKL#W?C_9p|}Di_mevMGu~&3_8yi0jxFvC0~Qa6'
    'rWpXF|5wC+oMFJ03ZI;?{x1^8uW~0OO^6KQ{1@}vhun5}f-b`O3ugBp%hPEiS(+Q?FOF9JD^vMcx@uih-@s`{@?W_ESjmb!02iy;'
    '^)t(PFq8HKs~1r}!~FM`8Ou*H3<R!G{rTwOe*)L`R{jDWxBS_PFf`T5IzK**ftD(QL*<>a{|2RZS_Q{KX;iG;W&aI}-bou!n<pdl'
    'Z3fovy8i~rm`;{pSA}+J`pxWnqnuwW<qH!57^=|DM8A=Jm%OCUZ{n)x@dB`TFD4`V4j<zDyE?y#otiH;R<A65vft!&c;T*=;uY-F'
    'z|Z3YwN4<)@noI>JGIu!ysxfj@I4lI$gCh%;jRp{#|2ey|7(AnVa8d=UiI7G{-CKHxh?K=jcBIZ_x`Q719z|xU)9!eKUDrE^}i7)'
    'z@<zivP)8-3-eX`gQ)s}1P|@wJqGprTq_>MiYESngGK+zSIY`NUbB^C#{?{lqvCQ(3#Oky2P2qO=WI6YaxK4|yJFy<uKzG*APfk`'
    'G-A%PC#AORn7hog)_wm0Y#&U5`5pZ8dCYkSzQD?RE3b&VQ10UDz-qN>``btDVY@C)8Sh|-`!RQc*(szwe`?w2;}so*w~ax<%JMkD'
    'G8Bx05-zOF?`)5w_S6{Mtq%b{0DNLj`h_X}wfc!g8CNaluF~-CGN5KZ$E(v<sf+D;TNIz(gAJ*Z5*}u8>@s|z@Y`|kJnmns`3PRy'
    'mTCOU;Q0Y=vo`p&iy8i;ssKzql=NiDI9+6Sn*h@KUiM%0ssb?e5ZZuD=-G3ApuaV+iakpfbk<BgWKOM0hvh~tg-*uOR)?bhsz07U'
    '^iaP63DMBtQkcj6Noob2{-bwvV}3n^C7?+&8fb7S%;WwCD^^bN59Ppf-ztT`>v5rz`2m)eq(+T3B-U(9tg3VFajUpdJd}>pz#hB7'
    '`DqOOb<r9P=ted!kEtD%4W|Dd{A!_xY3SY}S^EfjhZ)!)82Rsk@7KjYJ81_*XzQB0kDyy4H5KjRD?7kB=y!adTXJa!bag?UwYjxJ'
    'WSmoHqyy=~|JL`L>eot}@&!<Y(`$G11DBc7ar_TrYV6q&qF6|DojGan`7bVqppTm7*?{nY1!qd#>%TanZHD&(Sq``b?3}lvK{OWM'
    'vr$Sw{Am|JO?(5oSE*Mcz=y9SfRp0GpY(c$2OQO4YOKC=@Q<AC_RTfVFYhR=x+q7J(ph0`1k&nDvfqswOs6LOd9^jS0A)n4t4)_H'
    'NUwv)e#2q)M+|^2-a^$dHvSLN-?3qSBLM5SEgOV?HvadiAc5En#RGW{*$QMZ2DtY4--RemmK2E1P&^qA*=o)|j}yr*f9F7y=vdVA'
    '6H0Vv<DjT9V?F*KLX_%r;|4%a|I9%CIpUA|{A2i*YdS++C0|pwf{tt7Ap7T!Jx{3{&h?DXS?G`wM#oQ`5eji6{hfRm!%UKuN-IMf'
    'KUT7f-wyM!l-~~iw0n^xHPdv4HhMEffQ^}&vN2{Q>&KPKcW-`mYG(Q^^z&=$;?IP#(-yyVA(l!Fat0{d2Xn}Gt2}G@yDO(HYkae>'
    'n{HJ!!|NU?+bODm;5Vogm#A5`Tkk+$^91_#RWVe9##`&5%2%6gIOsvr*rS~mCu%T$Yq`YcAIt6;zpK(?dakt|BrQ}M?#s^s*-8$Q'
    '=6s?DNhjzgh2zgHm)QJ6zel5v;_=>%w?3*!pH9ZgQR)>3WUq3NG`l6sf5`bYZfh0fACJ~;$6FVF*6jeItt45DQfG3flICp;`+FPE'
    'KcndHWddiK<P6620V9buz;!ljn12T5l4gu<wd>18P3$tb&SnksPvWwOxO})8zkP7kKbXocz(2CqDItP}!)m-o)adcsXD=rY@=q61'
    'NwNu|lIMMNkp+g>FiHR1dhL=1|C}`}2{4lSsJT=K=FK}SH9MAN2A0K!R$fMGl!2rU!ra4NGXWfe{94z##to{O^A3~>^ZPv%T~et>'
    'W|zK{-hA^ys&Jg{R&8AH+PhjZm1yxZr0B;ZePOwj@~633FVy&U1u@$<w;H%zG~DxfEb@Xvzw1B0HWzPG?F96z*r-~{T0uFc#<w38'
    'h3%U+4cyerK$t;XaHkO9PH=s|D~97G!Q<n9{PER2GoF$+#j`KtZ$cORQvdx4{&BV5dLA$0d%yX=je5Qb{o(V5v&qZT^JeuTQZ<Eo'
    'x#6GjPxv$O{qD`}i+*$Cx!T6}TGE8R<vlCXXs=X(cJZHE%`_b=)EYz|RieCZ+2q_ZQ~RbA+j{E|(@sqqo+~G#6B^|ep$19J3$4`;'
    'zsp}1YR&B@QX#B6t5=)$uSRcn!6Xq@m21-i-)gP>h}Ns)cMbaWH@a^({hgIF#t_oj)zo;ITlZE1%&2SYtI1!KLpQ&*X%?^fU9DR}'
    'n2-M6%GtW1JtNR>cQboRb6vc>GJWkUT?|0xst+Ncx@=}aJAW)j`>p!x%_TnM<O@tnNKO~S>t&jiR1D)lx0S<JRDri90rgaF#$K)u'
    'fB=i<Whp}6)%t!%V~jyyUBKi!f|n&DJ;op~MjW#7yM4YR{aq?f)_6+&e*b~#QGwew2+o=$lj>;*TZITlI+)RUoZc1zOVe-wE`8)t'
    '<dr~iWMP<A6d-kdIqn8@4E!_6yqc!^ebfcMoaFuGvr-{~x;L#lY}@0T-o?>hj?G<2`pZLtA?dB(Dx$MOH~luWliX`rLsEAE(w*{Z'
    '<W6BwHo7#hoxfJjU49Kf-+L#8#4YOHyU_ts4OjI}^`J~F#Qu}T$S{=0>HX^Z{K?HGd)Tz<omzKbRJowXYlH|uIVA!j2;X0hM*d_v'
    'X3$^np2KNmTud5aYyQjl0OYUNEC@n-JA=2N%Cdk(mjb9*%r>XN<MQw?V?!81pTCRh`Pp19X>q3)A#BcLFa)si4S$+8%Ci8_7?y(e'
    '{MvZ?3rg8#r(M7aB?W9)|FE$g>x7xyEkS;lP9JEbAq5xM$Zii&g*kJj_uK~8u0s|K*vNul$SJhGlKIm>o=u!z3#*^@AaS0qWRzo^'
    'k>TJDl%GNM(^Q|k%cn#MEMw0EU&gW?$nexfSqAt*SgO_A&$fp29=$li86K;DuN6bwzMBx`Jjq*{Yl=gy=u1C-^BK0qd(QY*7@q!p'
    '^#WF(VOx3|0$NC(KlOY*Gzc|$@!{2rlQ+!!QOP{Tw1coHag~FgEBydRpFg!NKx`#uMim-r$*bzmt(A_i#LQ}x{qn2(k68z+;-`S+'
    'G|GN}BMw+I8yQTP0+y4b>cR&i<oSKa$O3&!&E+vVA%fSJl=D+4uXM?;1R65Q68L>dp+Bj3NYrpnq#={oYJZ_MIQlmx9f6U=NYuWd'
    'maLzo+TWpW?=J}8GqGUde_$5X_itk7bcN;l1v>w<SEoJi*7r}%xXxM2{#UqvJ5IbWO0~_TW-Q${!U|uK`Csr6a?`V(+qaq2JQQVv'
    'WTj^S&;Np#5T|E7w{LH^c__;EBir~PZt4(34tdY*Tg+6`EC_BzCK-qJj}3;5<OLT|rVfo)laRDpYT7?`IGVMH-{sOB6h?ri-*mu6'
    'jNeJ^ca2^SytK0W!>#Qf%X;X)u&Ekcj>g>p3XJ;m-ex5nzmwiEHU+hfE(rR~rjFI&(dh3t$mH{uPEo&MRPuDbe&ap7bw?;?l>M}H'
    '3jJwzG;RA^yT$5mefKD|?+R$7|9-aVbBk4$zI)?QNlz*C^(UwyZt-IsHo&waTZ&aRQAzNsVD^62^&7~4uZx%9_zSxuTMGJ3RD!Nb'
    'Zw8ItQO`O3CdCm4Dw5eT40F)okeh!rL0f;q=s@q&<IIn+mdM@!jz4jp^`UMc<VLCu04shQ)t+T(&mPU1ZTlDDhzY>Yh@K+j<2$bD'
    '64AF0lv5=A$b*l9KoLUhnl2F?-m)5mOZ-4<xLH<VG)8?y>oBW9_};2Nfh7_bQ;i2HR+8~sOm9;y5&NHPJgBxWY5gZ09(w)}@q(eG'
    '^`Gzvsh7|OATJnp<?I86%h~`e!C=oXi?+VYMt8BX74yr;@SW&#%4DPAMr}6LmbCu!ZxRPS+n!k3lHrhHwDn3h7%|obQ!n?V1!A=I'
    '$~|r~0D#2H6{SCR{9xvBn?V31^e3HPe0uBw_9PbxZzTVfvN2kYXc6(Y{yx+ESHca*6D>0JjhJ6d<aLhz9PHnp#sZiFoK_{fB}4z7'
    '{{2af8J?fJ#`t08fml!f{-nkX&(CG}{K$mLpG;Hg1NigHJbewXWM~$f$20lyr-}dJSW*2S+mUX{;?5BWg#YW}jnpqK626+VXVihD'
    '^-CFBlO_=eV!*)ap#SItfRTl2Dr<iF>`MRa1MJOw(VqJ6^TStu?oI=U42Uf3uQd{8ZU7=sNt*-^ncWxH)PK(!eM<v~3;~t)mn|0l'
    '89%lv+)lrz|G3BXKVIPtUeNy;9eO#osyY;yHsn{vKao2132*R%H|7)3sr8>B3t_NGUF>lD!OK2%uo2wZC!!hR5Qs(K4g2r2href^'
    'EQj?wUwnK&bHPJML{k_xqThx6J+L(1<DiJ9fZ9aA!yfzZS)>0cgn`E2i2aQYUoHKh@vE|Af$-2H!M2V-WUk2h!5OnHmT@Gpe`TK^'
    '98rLHUq=$T=p4VjVwZi{0>nvs2H1bc@#lmEh?ycQro9sWJElKj_FXNm<+IF`^RWF*iU0M;N$RuAlyhppNc=oG{<i?pOe=;h6jz|+'
    'eo{w&Qjgk22u=9!*y2L!S=XsMt>HPu+<!l@TN(qlRQTkC^?#8#ew8~RX+mTW=f9ZWKIFE;6Lb;IUogA>Se{NB$<o|7e{r<(Uzy6s'
    '(pBr4`UXxrI)E)x04rIM2jF5=yMAUl4`$MyVD%#EXPE!~GGqBkhJnB}sy`n+{7>N8-pXIV<CZ^L5r(E(S?9;6G0;*)aHzaf_TQlN'
    'POIQpD2<A>yX?PV(K~4aYV%}dzRkeeUH9K08PmxU?5faCO~09aZ<O<ErF>x`07DhpndmpN?~<2***WV74YYVKCL{X}AMN~WoU?AK'
    'FE&=MEPb-y<aK!At`^u+xy5|k2Wp)_l;g=f1J=zyHSY_})wy%)1Z(>dt8iDQo4=`g`}gx%2i)L=>{Y-0O*g*UEFbI9gJ`DP_x@Eg'
    '?XGvXSG9HA50$@}^UG>H&BJQlM^m8-^HuwUsQQ7<Pq&Wu7}W1`t#}kGn)n9}7X2q*Ei3$Z%~p~f6R<Fjipwc2WPV)X%f{3>n+>~M'
    '%Wvnd82G2_Ka3d&1A-#)pu6#VQvP5L?lR9>yXN1~d0zYuk_?%R53Ibm@`|_%<u0xctX6Ny95+2=_L^^{W7-sg*(szwe`?w2;}so*'
    'w~ax<%JMkDG8Bx05-zMP#scH0Jv9b*>qCGK0H2tXeqoA#t$t!r##M{Ct2Dg345-<Uo*!-Bz;?YYicjyshSW(353@LS8NN{XP0f$C'
    'R6(ugBY16FrtvR>=LfjW+ThbJX84n;0zmU5Q=Tjtr;F@v6F^$u%l@lgRRE?QLK~0?J$ud%^tT39v1iGG&YG!*%&ArBu-wR{(8*ZZ'
    '>X6P~Zivo7dZ^!kglK4RDa_;kB((xh|Is_TF~1(d640a>4K%nE=5han6)U$Uai8hSx^Mo7OD#u*PUZ(#y5aN}YYL~R{vUDq&bh~}'
    ';zsdMI!*(7>;~tjG4$6(Yc!x6*|<EWc2qXNVHEvb5$j<Zy0=KyK7!t11~v!=I)B{r{kr&PC+&a;ZC!Ks5p-*$rlMVZWd}G1{f_T*'
    'OD^qzt}dvvHn(<&jC1OYbRb>$-}-)2{aR^Lz5t4FdhL#W;4)J>j{iYSjXgU;6bp&2Gbar`|Hb7H^ik718xTIQ;7qA|{TD~H&G23z'
    '%K^85o%2>Sh{oc3HcAP|Vf9yQGtw=6z|O&kuOxtz;=`ZxdWHua)nIC@zHD4G)71>d>X&zvR$Y{%N$ISxHUeq&CE0I1o?K1(^J;5u'
    '0m_J8SDP+ZkX{Fo{f5Kpj~D=5yoIV^Z2TXjzhlGvMgZ1tTQ&&)Z2a$2K?1QEiU;x@vK7c+3~=r7zY9^CEGZD1p?ESLvele_9w(Ar'
    '{?36Y(XpuKCzR;U#z9eI#(MlegecYL#tnd;{+WUNbHpF_`N!}r*K~%uO1`FU1s&JELH5rdd!AA^oa-5%v(O<WjE<i=BNXCD`aAhB'
    'hM6QQl~#r}eyn5{za8ddDZd^3Y4;*YYNqK7ZS-b}02?zkWn;`r){iTd@810C)Xel-=;zng#h(dfr!9W#LM)XU<P1=@59W~XR(aO)'
    'cUMkZ*7#;$H{GgehSxn(wo_CA!EaD0E>W{=x88xi<_Yxet751IjknfAm9IA0aL|LKu}3>CPSjxh)^dr>KbGAyepjW(^jvE_NLr{i'
    '+?SsNvXvYp&G|$Rl1|V~3df&YF0uKCevd{S#pAsjZ+%peKAnt}qtq)7$X?|jX?9DN|B&-*+}0|{KOU{yj<+uUtlI%ZTS>AQrOxC|'
    'CC%Fy_V+fRe@4;Y%LL9e$r+6414a^Sfa`45F#in9CCwP!YS)*Gn%HG<oy{8NpTuPmartmHe*566e=wC@fPZAIQ$hp{ht+tGsL|uM'
    '&t6U*<ex62l4KJ^CC~flA`1+$VUqs2_1Yy3{yA${5@00tQFEyf%$s*uYIZEk3@nQct-OrXC<93ygt>>kW&$__`L(WfjT=-m=N%{&'
    '=J$Ijx};K%%r1Q?z4_*aRN*+?t=hQYwRg2-D$(L+NYRf+`oeN4<xg|7Ua0Zy3SzczZZ&YbXt?L|SmXtTe%F6~Z7$xX+6m}au~D^@'
    'wSsa?jc-3H3fnht8n~&KfiQ!(;7%dHo#6U_R}9BXg2%`I_~Wa4W;`Wtif3QO--IssrT+U9{Nrl9^*mn0_kQz#8})n>`orf9XOoww'
    '=gsOxq-qNFa>GC4pYUhm``w${7yahObG41{wWJAs%X?O&(O#(n?czVTnrS*#s5OW_sziC+vdOt+ruI!Kw)NH_rk$EJJXcOeCp5|{'
    'LJg9b7h0<yewV*2)SBB*q(WGCR<AbgUya`Ef=ME*D%Yk3zSUa$5v^Cp?;7;$Z*<>o`a3IUj3K14tEurax9+V3m{Hf(SChXehi-mr'
    '(=1-|yIQw|FdzNBm9uq2dq$w&?q>Fs=DK)$W%}Azx)^}WRUbk?b=k~<cK%q5_FMJWn@fDi$rqTEken`t*UL03sTjtAZYzhcr~+?I'
    '0_v&UjJ;eR009=y%Tk2CtM&bk#u$UZx`4@d1TRZQdW=C}j5uWDcl&%t`nyz|tnrlk{r&^fqXM^W5S%qhCe_mrwh9r9bTFgyIK3?b'
    'mZsqVT>8kP$SZ;3$igtKC_w7^a@-B*82D$Bc{NS-`=|?iIm!FWXQe^}b#GdA*tW+vy^Ev29Gkn4^p}SOL(*HnRYYfnZu)I#C%M<M'
    'hNSKSq&wx+$eqHVY;<X0JAbX5yZjn}zV}WFiCfgYccTNO8m{V{>Oq-Ui2Wyvkzpv0)BDx+`IDPX_ONNyJGJh>sB%G%*9Z}Sa!Le5'
    '5Wc@0jr_@U%%H#CJ%`iCxR^A;*8G?80mxskSrCNwb_Q=jm1O~oE(K7rm~Bpj$K~N)#)dG2K7SY0^Ru~J(&A1pLfD+gU<hF28~!wH'
    'lxG2;F)Rh``L*%(7nHKgPP>2;N($Jp{$XP~)(JDYTY~&9oj%Y=Lkcdik=-7m3UlU4@3{@GU56|fu#pA9kW*-VCG)3&JexSb7FIv)'
    'LE=1J$tcG-Bg4TRC_jVhr>Q=7mrscjSjL_SzKmr(km0F|vJCKruvDwJpKT54J$iA3Gdx!RUMq&UeK#S>d6Ks@*A$0Z(U*Sw<}+-I'
    '_nh&sFg*SH>IJMm!?yG`1hkMmf9m;sXb@`h;=`*KCvTYdqmp@wX$N6Z;wlF}SNZ{tK7VRkfY?gRj4CwLl2_HATPq!3iJ8?X`{h^n'
    'AF~ct#ZLjtX_Wl{M;x$bHZqtn1uQ2=)rAj4$n*P-kp=pen#*H!LIkfbDd(q9Ug?rw2{dGqCGh)_LVr^6kf`CDNJA#E)&4?jaP)6X'
    'Iszk!k*Iw^Em=QFwZB8%-d_;FXJWy^|G+G&@887E=?cs93v~WzuTFd3t?!?jah<c4{jYHUcAR)$lxmwv%~-l^gcZId^S|ID<fdmm'
    'w{J74c__*T$x6=vp8o|eAx_VFZr|Q+^H7xSN4D`p+|(h69P*yqx0tD>SrFWcOfnAb9~%rA$qO!`OdT4pCLw9H)U<!>a5QTXzssdN'
    'D2xD2zv+OD7{8O+?;5=vcxh$#hg;h}mi5qoVN*4@9F4mH6d3jAz0FEEekZ+SYzk@{T@dt}O&zPlqtV}QkjdvQouYojsO0H<{l<HE'
    '>yA*)DEn#Y6#CQbXxjF-c8k^B`tDI^-xbhE|NU&!=N79hefP$rlAcoN>rYTa+~UVNY=CJ;wiK&sqLScM!R-C4>o<`9UKcOH@fUVS'
    'wiNW6s03Y=-V7SOqn>m6O^PE9R3x)w80MhEAvgbMg0}vI(ShEl$C)2tEs?ze9Dm|G>qFf@$c<DR09O1qsy)lno;{j1+x9QQ5fgx)'
    '5j{o5$9G)QC8BR1D5psJkp~|Ifg*(1HC-Y)yk#{Am-vC!aI>t!XpH)Z)?rqI@V!-k0!t(=rWy}YtR&;NnBJyZBKAMocu;L$()v$0'
    'JoNk{;srxV>p$TUQZJzmKwdEH%Gn1Bm$d;{g2A3&7Hxf(jqYM&E9RGx;XBdgl*vZJjoNIgEouGd-y{xvwmq@5CBq@ZXzP`1Fk-9='
    're5wz3&d#am3!P~004=XD@uRt_`%HMHiH02=ubMo`1IHV>`5*X-bnr{Wn;7)(IVn){e7nSuY?<rCt76c8!^9_$m<;aIoQ8HjRi0V'
    'IIT){ONRbE{ri&|Gdw?cjq$_G1F@d|{Yi}(o}bI``H=~gKbfY~2k_^YdHNb&$<Qn|k7x4ZPZR&cv7-7vwj<q?#hoJ%2>;i`8>wGf'
    'Bz!ez&!_`Q>z6XNCQTv`#DIa-LI2SQ03!?4RM!0T*_Hm;2iTkWqCNHB=ZCNS+?@sx84y|6Uuz`H+yF$Nk~Rq-GP^IXssEle`j!R|'
    '83HQpFIz19Gk$DUxSf7a|8bA&f4ssQyrBOxI`ndERdpyZZOE^Te<F426W-tjZ_Fp6Q|muN7Q$eWy4d0PgO`2kU?aG*Pee1sArOne'
    '8}{F44}Z@-Sq|%WzWDfl=7NWih^8=XM86CBdthn2$3YQI0kw&KhduV+vqt|@2m_735&Ih*zFPW0<5y+L0^y-Yf^8jv$Xt>0gEMAZ'
    'EaOOG|H?i;IHCaYzK$ev(K&v5#V-4@1&EXO46y%><If2T5Hm$qOnW8#cT9i6?7LcA%V(J>=VAMs694OwlhkLKDd*IHk@$IX{BHrG'
    'nN|#2D6T-s{iKfmq#m`45SsAcvBibdv#wKjTElaQx&MA*w=@Q9sqo1O>;EEg{3>@s(uBw$&VMn#eaLNxC+H%azhHL%u{@nNlBKzE'
    '{^DrmzcQ7NrK{F8^$nbMbO2kX09LXh55UE$cKyt99?YaY!RkfS&oKY}WybQ83<H5{RDV8t_@BVFy_LU!$1Q)hA`DHnvd)iBW1yvq'
    ';81y|?7u<jomRoIP#P6$ciDf#qIc2;)aJ>^e4Bx_yY9b1GNzLy*j1sOntn6;-YDnSO8LS>0EQ~GGtqBk-z6^rvvbxF8ffueOh)z{'
    'KHB-$IA`5dUu>*iS^8wZ$?NdKT`jPua*O%657at=D94j|2CSQZYTg%`t8?ep3D))_R^hHpH-A(0_V4Gj4!FS!*{gp0n{IrySw7aI'
    '2hmKo@BOQ0+FkE%uWIYKA1Z${=a<!Znupc8kETKw=BxGxQS}3zpKcxRF{t0?TJb1WH1Q7{Ec#ErT2}b+nyn-|CSYM46_-<5$o#m%'
    'myM}&HXC-imfy}@G4M~<e;6|m1_VXoL3iW#r2N4g+-07%cFn(|^St;SBpEUrA6R*B<rQ%k%3WL?SgqcYIc|E$>^0v?$FwN~vr|ZW'
    '{?xM3$16GrZySSzmF01QWhfX0C0tlpj0MI~duj~s)`tKe06sA%{lXOgTK&YLjH?!NS7~^68BntyJwMvMf$e%*6rbLM4XKk79%gau'
    'GJK)%o0=bOse)R~NATLVOyge$&kt~$wZW%d%<v~w1%T#BraW0PP8ZqTCV;fQm;G10ssKzqgf<`(diI<j=x+_IV$YHVoi$SrnNzFM'
    'VY!h@p_8$+)ghg~+z_3E^iaP63DMBtQkcj6Noob2{-bwvV}3n^C7?+&8fb7S%;WwCD^_kz;y%-tb>I9Ems*Yroy-rgbi?T{))Y=r'
    '{XgRJopX;{#f{>jbesnE*bUB4W9YAo)@VRCvT=D#?Wk;k!zlW>BG$t+bZ?QYeFVM33~Ue#bpE*K`*rcpPTBzx+PdcMBk0yhO+~x-'
    '$_{W2`W@frmR#BaU0qOTZEo!l8Ryg)=|H;hzxDm5`nA%gd;t{U^x7T$z-6X%9RGuu8hdtxC>9c3XHFV?{)@{Y=%c22HXwXp!I@I`'
    '`Y(=Xo8i4cmIH19JLj!v5RJw6Y?Km^!|JcrW~5vCfSrR6Ur7Kb#fLxX^$ZU<s=?G)ec8BXrmGo@)i3WTt-2^jlhRpXZ3NQlOS0d3'
    'Jh__m=hfES0+bQGt~On+AiWME`wfTHA29&Bcnej-*!Vw4f5(RTjR36Qwrmjo+4$e5f&^kS6c6M*WGj%t7~tCDe;1-OSyCW2L-Axh'
    'WUD#<JWeFL{G9_)qGM6dPbkryjf0}bjP>|`2vMrfjT-<x{WAmk=ZHV<^N-<MuIUVQm3&Rz3OcTRgY2I__B^F-IM*{iXQ4w%7#%-#'
    'MkvIQ^mp=M3^PeqDy<A{{8-5@eml&^Qhq!5)9yu*)J)SE+UU&`0XAl8%Ep+LtRGh@-@W<OshR1w(9f@}i$4>}PFwueg;**z$Qht)'
    'AIu@&t@5np@2;G-tntmhZn{;`46l2nY^SIKg5RK0T%u;#ZoLD2%@gR`SH(~b8gH$KDqn4~;h+aeV~=)PoT$P0t>qG%e=NIa{H{um'
    '>ABW=khD;3xGz5kWGgvHn)8VsB%Pp}6plZ)Tw?PN{T_`vipP65-ukE_eL5K{N2ymFkiE)5((INj{~_nsxUE%?e>_^Z9dBLyS+@g-'
    'wvuEqN}b7_N}9JZ?C)(r|BRx)mkFF{k~0|72aF`v0N2^9Vg4DIOPVpd)vhlWHL=U!I-51jKZ(mC;_~5Y{Pw|B|6nS+0RPBZr-TR^'
    '4y*AVQKQFipS_$s$Uj|3CCMg;N}l)8MHU!h!zBH4>$OW7{Bzc@B)~}Oqvlc}m^bgR)a+Q68CVt@T6r0%Q3jGa2y+j6%>-}=@@rk|'
    '8aJqB&O1;l%<uP5bV;QinO*u)dh^W-slsu(TeWe)Ywv2wRHDVtkfI-t^o8Y8%Ae+Dy-?%Z6~t`c+-l%<(Qwb_vB(Pw{jUG~+FZO%'
    'wG+^<Vxwv)YX#+)8sC0Y6t-{PG;mWd17QYn!JR^YJHhn<uNaP(1dosZ@yA#9%y>%P6wkhlzX@INOa1pJ_{Y`%1L&B>r~'
))
NEAREST = zlib.decompress(base64.b85decode(
    'c-p<)>sI5)5`@t+R?k6YT9yo05{7>N*Bsw)`=YAMtc=Kfg8i)pHvFl0d3m`1Ki{wC`(OE1OV|9pf8_gDb?N1W5U`T`4T`_u_Xn(G'
    'e*@yD79X(E_!|sAweWzI&fh@z2R}GqrS&%m{?QK&Sn2%@fPeA>16CG)<L96KxB#2Kaq};JSb)*rc=<nmRDjjrIQdt9b%4{~RQS`9'
    'zc#?@Z_NI*?5_+6_otk{E+E>U^8TuTV1Fw4bpc?1WAUf5UloA%H+p}P{F(r`ztQ@W>{kTf{f*9_G=4dt@By@{^fwxR()q=J{5Qa='
    '+TY0jr1eVy*{|T0!{12$r1!T*|1T9^@HbWbb*l?d{1Lix`kNYl#^0KL0Zsucx4)_2=lreZ6X<v=ra#Zm`dh<S0NY>S=l%GAT7QXO'
    '@WTVF{8YTP(eDpn@C|-<0E2JwdjlB!^{c_}3}EorudfEbFMz>6_@e?S{G&f6fWtreBLYbLv!5Tp;$Qsi02=?t&kf-5uYP6#k^k4v'
    '3t;kZ{Hy>f|JKh5fbiGZd(9jwfXvVOK>=)j-VX_&^9z1J0H0s-`vds=qTe0B=XXW_@53<yaQsf<GXjA8PUPbQko->OqXVG)PQk|p'
    'VELVfj|>3wI~5-nfaZ5PJ}Lmt@5*X$0G{7z`G^1qzssGP?+;+`J3ZeUK;d@=zB7Qr?<{;@0EOR~_?`d`zq9e{14#VN$gd4x@jENO'
    'E`Y}GHk-|FdH|1q^wR@~{F9#?z~rC()Bq~~;%5d>`9J=k0672Ze>z40o}c#<0tozqA0EKqm;B%WC%=C@*$)js^DhCLr~o+s9I%NB'
    '!1GT5o2UQ+{}`|d3ZU>00UK|?+uPOues^~PB!1s-oB?ld*MRr;Yygd~@ejjL<X-~b-?ITcey`$Z1K!@Q0q^hG03yHF@iPH$*Lz>S'
    'a{!UwEBT87BL5Pg;cvIw8h)?kF9ay~=KvjlA)xpAhan%J;vWM(l>DcF-s>NRe1MYw{&6@Z{~@6F`iCJOVBtRn<oI_1z1Kes`2ZXL'
    'At2Ac3Fy84VaNwq`F8;&{xzVt_y_$}@^1pl{7XP@@ehM7poahB-%0#aKyUGz_`};<75@^j+wCO&A)vSTgZQU_-R?eMyL=XZ82=Ek'
    '+ua9jx9)&I{>Qkx57=(~0g?RiK47~A1cdVc1{`mT2#Dq51ETmpesn+-f0{S}Vf>l^#l`WjerP}(f0`Kqf&7^f5Xol*gz^aiv3z_$'
    '4F9hm9T3C6@q+_m__uy+Kn(xR4-JUn-}{jP3)02&@gMxafEfOx9~ThAfAYfuV))N~R6q>>b7lp^@IPq*L3~<36rU9k#wP{D@t6Gm'
    'fH?ks&j<+QQvxFSjDS!+A)wY@$Hxa$`fK^{fI5FYA01HT_wd01HGUia$qx<S^S}1Y06zbV8W6x=@Z$mk_)C6RKmh;i+ZB+xk{`_f'
    'CI*D?i2*TuUO*6^77)c}1?c!6nKST70dagzKp>wI5Xol*gz^aiv3z_$FdrTe%|{1>^T7cWe%TKVpzsAhGJwMW^Bopo<WEnx#Q%c|'
    '7{ve%9~Cf)0VF;sU=#ybd@*3J2^hry8ea<7YXU|wfX5dC_L_iE3?TB$0eelrC<ZY3#egdRsPF^%rGS0S572W!CI3^$cl*Tv9G~Nt'
    '0&skiUkJeQS^jbWj!*L!1AKgf-x%QIGyJvy93SR41>pENza;?22l@>GI6l&^55V!EesutjkM(N<aD1>|8Gz%X{ki}gAMRHL;P`mI'
    'CV<O#`V|3OzSl1YaQSY(7{KKh0``~yGM^s6=CcE&*QX1E?}d{lME{ZRU)7}-Mu0qlisGjiLV#w07Q|02K0vpii{Ymh9-tjChVWC1'
    '4$u!UBlxKW2Uzy60sPcr18n=<etv4P0ml7tH$S!50PB9bm!Dc}fO-Gj$xp2}!0B%){AtNw8{qXfW`A1tR|bUpQ_f!(5baNSe^o%R'
    'Kb8Et0I<KY_*2=h3PAfCy+28QO#s~AX#Gj{n|I+5{zm6d8owM+_yAf}`WuZu>HK0q{u^Lb?Qdj%()y)<>{sy0;cp~=()(MZ|Cfp{'
    '_?s&Jy43|J{s>(;{Y?!&<8MvB0H=VJ+uv01bN<%y33R*_(_a{%XmtVNzX42tX+NWl3#j!M=RexG04qNgZ*BDZ0~maR-yOi<Tm0St'
    '27mo(@H+z-{PpXr!S4%T@DKi|01E%;j|t%LPyUDi694Sy2e9}TKRbZN|M7DJc>JrM89?O!_45Ll{2M<jfXcu1a{?gzb@pB}hYBF`'
    'vwlzjo1gbX0_gmL9}vLjm;C+!KELR92k`k_(QllHRtMntoy2DZ0QsHB#|I$!oy<oEK>3}5j}5@`I}INh0OofpJ}v;w?{s`r0G!{I'
    ')!+a;zti#&0S<nbJ2l@Qz~Fa!zBhov?+kor0EORK_`U!NzccYY0UUm3<JSj}_??ko8^GdsR(@Rojo)oHo8R;R9{=d42N3xuKRJNO'
    'Kl`ZxRQ|=!450FV{6PV5{?-3<i~u}8?<WKh_ys>afWa^M!2wSG)AF_KhX$bemw-)F0Gxjg*hB^3`KN$QQ~-g04A=w(Q22*{jW^)!'
    '?drdOOYSa!#P9o!GvN6C?;`&$fX3JOhhZr4F9FXlSzZHp{9eV+2K>A}zR14@5c$21p9v6GKh6O}ey`*&1}H{L^8N?>cDt?N_gel!'
    'fNE(j=YQre1oU42-I{j|{}}M0<Ua-UUjM@!c@6*cK9!RH5YT)5PkZW>{HK5%|1O~S`WFV_EBOxrdHzj6@AWS(+E?=L0!sXAKyUF6'
    '`m5yM1eE!gfZpOC23tVY#Op=BllZ5A-r_g$hw6peGk>>}_=kYr;t%4V0!~kMO8o8C;t%5=0xoa9N_<N|Aphg~=&r;!1Vr-3`+(vu'
    'CByILTb4EPegGdI5XJu(IRR1pY2pNg@oNGU7ssDQMnD{Yni&Cs{FxCD$!7$F@(BU4e0)F*f0|hVG5l#}1;p^DnH3PjpJrA-41bzg'
    '0Si*wB)o3GVP*xy@TZv-5W}BlRzM7Ynppuc{Lh&c5X1kZ1qAVF0a1KbKp3AC5Xb+V83A#8!@@GkkL6PWBKeGfP(C4`)?dfR2UPlN'
    '`S5@`e?1=^Q04dV!2vaX8~=094B+#>_RIi2|BD(B!2jA40|NM8dtyKU|LfZokhzi{%>O0^gz$+0F??P?5T6zh#b*WR_#c@w@JRu2'
    'd`>_hpArzsX9R@u2?4Qud_XWC9uUn(2ZZy%0Th1O4-KI31wS%?!vFIf7GUI0rG4X@Ib%@3C<bu&sDM!nAn`!~qZq*Aivg;s>ro7#'
    '@udLOR`)0d@c2T2YHWNI1Bm=`fNCv$6a$$2VnCIDRQQ4XQoz3E2k1GVlK-jWyZvGSj?eK+0XRO%F9hKDEPpuw$EW#=0X{y#Zw&D9'
    '8Gc&;jt}#j0&sks-x7f11O0{o93Sb|2jKWnzd8WN$NIGaI6l~~48ZZxeq8{L5BIAAaD2R96Tsy={fYoC-|LqHxO}%?4B+w$0eegU'
    'nNJU3^VtE?>(hn7_rggNqW{SEuj<kZBS4-&Me)-MAwaW03*x61AD~;%#qd)L56})6L-?sh2j~Zw5&YDG11$U30Dfw*0k-{aKR>nD'
    '0OS6+o1a>2fOS9J%TFyfz`XzN<fqmf;Pf{Y{<P$;4e<IKvp+5SD+9v)Dd(>Xi1w$vzbYWupGtmR0NCGH{Hg3$1)%+n-k&7DCIIel'
    'wEiUf&AV_2f1~p!jb9EZd;qN~{f)+-bbc`){|&IJ_BXOWY5h___A7Yh@Hdh_>HV$I|4YRe{7n^q-Rc4qe}t}_{-%bX@wcX5fK$NA'
    '?QbghIe%;U1UlY|=`RdWw7LNC-vFk+w4c$&1=RYB^B-+ofR&$$w>J9y0Svyu?+#$_Eq-qRgTH<?_?-a^{`&RR;P(YE_y>Pf0EK__'
    '#{_WrCx1i$iGTL<16cfvpB+Hs|M<B9JpR?s3?TCV`gs9N{*9j%K;_^1IROy<I(x5~Lj{oeSwAR%&CmNG0d#)B4+!A%OMZU<pI`L5'
    '1Ni)|=r>M8s{?TSPU15Hfc#G6;{%ZVPUfQnp!`n3#|B{eoraGL0P{N)9~Xe;cRD^Q0M75qYH$Fa-)Z@X00+Ozotp0tVDLLV-y1;T'
    'cLu&QfWq%Ad|v>C-<kNH01m&i@#_Of{LaX)4Pfy*E59y)#_u+p&2M@DkAL*j1Bm>SpB%vCpZ(MTD*xhV22lAw{-6Lj|LT7_MgX3l'
    '_Y(pL{DL1Iz~Gns-~cE8Y57|ALj%zKOTZ>70M0)LY@!12{8PXtDuBR025f=?DEvdf#vAbVcJ<%CC3hD<;`jZ=8E}06caeV=K;vut'
    '!!Q*2mw@M&EUy7Pey`$Z1Abl~U*ul{i2Pp1&jg68ALjrfzgO}X0~DhrdH(}`yWQ6Cdo6z<K(#cN^FQ+!0(!6iZq2)fe+>9g@}B~F'
    'um53=yoP^zpGwJp2<W~3r#<yb{!>7Xe;3eu{R@NemHdZ*JpU%3_xcwX?JN0r0VV!5pttx3{Z;aB0?PbLKyUF6gDs$H;`O56N&Hhl'
    'Z}FS>L-j)KnZMgf{6j!*@dxow0jDQBCH{76@rUsb0hc#lCB7vfkpFRgbXVdV0wVe2eL!)SlHqsrEz6pCKY))9h~j^YoPa3)G;spL'
    '_%#8Fi{notBOs1H&5VFR{>%u7<TC<7`GkO2K0Y9ZKh3Ow82&V~0%G{n%nFF%PcthZhCj`$fCZ^-5?(jpFtY+;_|wb^h~ZB&D<FnH'
    '&8&bJ{^!gJh~a<I0)qIofG9pIAdF86h~t0GjDR@4VPP5N$MPuwk$gr#D4!5e>#yVE11kNse0V^ezn+f{sPcRG;D8#xjsLl42Jrb`'
    'du9Ni|3wW5;D7Cj0RjB4Jux7F|Ml$($Xv+}=6@3dLiogh7(Oo`h))ZM;<EyD{Ey5T_@sb1J|`fMPYH<RGXg^Sgn(E+J|LJ64~XWY'
    '1H$>>01ChChXzpif*%<`;s5y#3o!Dh(!TM{oG~b16azSXRKO?(kocg0Q4C=5#Q@dR^(Y3=_)>sst9uj!czhv1H8wtq0YrW|K(&@W'
    'iUCZ1F`&vnD*QlxDPUjo1N0nF$^X>x-F`6u$LIK^034s>7Xom6mcJZ;<J0`b03V;=HwO6l48JV^$A|e%0XRO+ZwbKhfqp{(j*s-~'
    '18{t(UmbwsWBu9y93Sjg2H^N;zb*jBhx=6lI6mI53E=XbenkM6@Ab<8T)x{c25|X>fITLF%%=yi`RsuI08#X*cm'
))


MAP_WIDTH = 192
MAP_AREA = MAP_WIDTH * MAP_WIDTH
STEP_INDEX = {direction:i for i,direction in enumerate(DIRECTIONS)}


def tile_index(x, y):
    if 0 <= x < MAP_WIDTH and 0 <= y < MAP_WIDTH:
        return x * MAP_WIDTH + y
    return -1


class CraterMap:
    def __init__(self, b, dx, dy):
        self.crater = 2 if b.crater_high else 1 if b.crater_mid else 0
        self.offset = self.crater * MAP_AREA
        self.portals = PORTALS[self.crater]
        self.positions = ()
        self.last_rel = None
        self.opponent = (dx, dy)
        self.los_key = None
        self.line_open = True
        self.shift(b, dx, dy, False)

    def shift(self, b, dx, dy, moving):
        rx, ry = round(32 * b.portal_dx), round(32 * b.portal_dy)
        if self.positions and (rx, ry) == self.last_rel and not moving:
            self.opponent = (dx, dy)
            return
        self.last_rel = (rx, ry)
        before = self.positions
        ex, ey = self.opponent
        self.opponent = (dx, dy)
        portals = self.portals
        if before:
            guesses = set()
            for x, y, i in before:
                px, py = portals[i]
                nx, ny = px - rx, py - ry
                k = tile_index(nx, ny)
                if (k >= 0 and NEAREST[self.offset + k] == i
                    and max(abs(nx - x), abs(ny - y)) <= 2
                    and max(abs(nx + dx - x - ex), abs(ny + dy - y - ey)) <= 2):
                    guesses.add((nx, ny, i))
            if guesses:
                self.positions = tuple(guesses)
                return
            for i, (px, py) in enumerate(portals):
                nx, ny = px - rx, py - ry
                k = tile_index(nx, ny)
                if k >= 0 and NEAREST[self.offset + k] == i and any(
                    max(abs(nx - x), abs(ny - y)) <= 2
                    and max(abs(nx + dx - x - ex), abs(ny + dy - y - ey)) <= 2 for x, y, _ in before
                ):
                    guesses.add((nx, ny, i))
            self.positions = tuple(guesses)
            return
        spawns = set(ENTRIES)
        self.positions = tuple((x,y,i) for x,y in ENTRIES if (x+dx,y+dy) in spawns
                               for i in (NEAREST[self.offset + x * MAP_WIDTH + y],)
                               if portals[i] == (x+rx,y+ry))

    def step_mask(self, x, y, projectiles=False):
        k = tile_index(x, y)
        if k < 0:
            return 0
        return (PROJECTILES if projectiles else MOVEMENT)[self.offset+k]

    def line(self, x, y, tx, ty):
        while x != tx or y != ty:
            sx = (tx > x) - (tx < x)
            sy = (ty > y) - (ty < y)
            if not self.step_mask(x, y, True) & (1 << STEP_INDEX[sx,sy]):
                return False
            x += sx
            y += sy
        return True

    def open_line(self):
        if len(self.positions) != 1:
            return True
        x, y, _ = self.positions[0]
        dx, dy = self.opponent
        key = (x, y, dx, dy)
        if key != self.los_key:
            self.los_key = key
            self.line_open = self.line(x, y, x+dx, y+dy)
        return self.line_open

    def walking_option(self, direction):
        if len(self.positions) != 1:
            return 0, True
        x, y, _ = self.positions[0]
        sx, sy = DIRECTIONS[direction-1]
        if not self.step_mask(x, y) & (1 << (direction-1)):
            return 8, True
        today = 0 if self.step_mask(x+sx,y+sy) & (1 << (direction-1)) else 4
        dx, dy = self.opponent
        return today, self.line(x+2*sx,y+2*sy,x+dx,y+dy)

    def seek_opening(self, reach, away=False):
        if len(self.positions) != 1:
            return 0
        x, y, _ = self.positions[0]
        dx, dy = self.opponent
        tx, ty = x+dx, y+dy
        reach2 = reach * reach
        frontier = [(x,y,0)]
        seen = {(x,y)}
        best = 10**6 if away else dx*dx + dy*dy
        chosen = 0
        for ix in range(125):
            if ix >= len(frontier):
                break
            cx, cy, start = frontier[ix]
            dist2 = (cx-tx)**2+(cy-ty)**2
            if start and dist2 <= reach2 and self.line(cx,cy,tx,ty):
                return start
            if start and dist2 < best:
                best, chosen = dist2, start
            steps = self.step_mask(cx, cy)
            for j,(sx,sy) in enumerate(DIRECTIONS):
                if not steps & (1 << j):
                    continue
                nx,ny = cx+sx,cy+sy
                if self.step_mask(nx,ny) & (1 << j):
                    nx,ny = nx+sx,ny+sy
                if (nx,ny) not in seen:
                    frontier.append((nx,ny,start or j+1))
                    seen.add((nx,ny))
        return chosen


class Bot:
    NAVIGATE = True
    POTIONS = 3
    RESTORE_RATIO = 3
    PREPARE = True
    HOLD_SWITCH = True
    LONG_RANGE = True
    LATE_FREEZE = 0
    KITE_MAX = True
    RANGED_KITE = 1
    RANGED_BOOST = 1
    SMART_KITE = 1
    PRESSURE = 1

    def __init__(self):
        self.ready = False
        self.stuck = 0
        self.map = None
        self.blocked = 0
        self.last_position = None
        self.last_walk = 0
        self.last_magic = -10
        self.last_landed = -10
        self.special_at = -10
        self.potion = 0
        self.styles_seen = 0
        self.melee_swings = 0
        self.last_range2 = 0
        self.projectiles = {}

    def team(self, gold, levels, seats):
        if gold is None:
            from rs_rl.byok import anchor
            return anchor("bounty-hunter", gold, levels)
        return [LOW if gold <= 1_000_000 else MID if gold <= 10_000_000 else HIGH]

    def read_kit(self, view):
        s = view.self
        config = dict(part.split("=", 1) for part in self.loadout.split(";") if "=" in part)
        gear = [tuple(map(int, row.split(","))) for row in config["sets"].split("/")]
        self.ranged_id = next((item for row in gear for item in row if item in RANGED_WEAPONS), 0)
        self.melee_id = next((item for row in gear for item in row if item in MELEE_SPEED), 0)
        self.ranged_delay, self.ranged_reach, self.shots = RANGED_WEAPONS.get(self.ranged_id, (3, 7, 1))
        self.melee_delay = MELEE_SPEED.get(self.melee_id, 2)
        self.ammo = int(config["ammo"].split("x")[0])
        self.magic = config["book"] == "ancient"
        self.ice_build = self.magic and ("555x" in self.loadout or config["runes"] == "1")
        self.soul_split = config.get("curses") == "1" and config.get("smite") == "1"
        self.leech_preparation = config.get("curses") == "1" and not self.melee_id and bool(config["boosts"])
        self.boosts_selected = False
        self.food_heal = 22 if any(14663 in row or 14723 in row for row in gear) else 20
        self.full = round(s.max_hitpoints * 99)
        self.ready = True

    def retreat_step(self, dx, dy, target, want_line=True):
        # Choose a neighbouring destination with room to keep using projectiles.
        best, choice = -1000, 0
        for direction in range(1, 9):
            x, y = WALKS[direction]
            if self.stuck > 0 and direction == self.last_walk:
                continue
            d2 = (dx - x) ** 2 + (dy - y) ** 2
            if target < 0:
                utility = d2
            else:
                utility = -abs(d2 - target) - (100 if d2 < 5 else 0)
            if self.map is not None:
                cost, has_line = self.map.walking_option(direction)
                utility -= 3 * cost
                if want_line and not has_line:
                    utility -= 16
            if utility > best:
                best, choice = utility, direction
        return choice

    def step(self, view):
        b = view.bounty
        if not b.in_crater or b.dying or b.opp_dying:
            return {}
        s, o, f = view.self, view.opponent, view.fight
        m = view.mask
        tick = view.tick
        if not self.ready:
            self.read_kit(view)
        hp = round(s.hitpoints * 99)
        full = self.full
        enemy_hp = round(o.hitpoints_now * 99)
        pending = f.pending_on_opponent * o.hitpoints_base * 99
        prayer_pts = s.prayer * 99
        my_wait = round(8 * s.ticks_to_next_attack)
        their_wait = round(8 * o.ticks_to_next_attack)
        dx, dy = round(96 * b.opp_dx), round(96 * b.opp_dy)
        if self.NAVIGATE:
            if self.map is None:
                self.map = CraterMap(b, dx, dy)
            else:
                self.map.shift(b, dx, dy, f.moving)
        visible = self.map is None or max(abs(dx), abs(dy)) > 10 or self.map.open_line()
        cheb = max(abs(dx), abs(dy))
        d2 = dx * dx + dy * dy
        contact = abs(dx) + abs(dy) <= 1
        if self.POTIONS >= 3:
            # Armour rolls on the attack animation, and the projectile
            # arrives later. Estimate the size of the hit from that swing.
            if o.attacked and o.attack_ranged:
                delay = 1 + int((self.last_range2 ** 0.5) * 0.3 + 0.999999)
                visible_max = round(f.opp_ranged_max_hit * 99)
                if f.prayed_right:
                    visible_max = int(visible_max * 0.6)
                self.projectiles[tick + delay - 1] = visible_max
            impact_hint = self.projectiles.pop(tick, None)
            self.last_range2 = d2
        else:
            impact_hint = None
        my_frozen = s.frozen_ticks > 0
        frozen = round(o.frozen_ticks * 32)
        immunity = round(f.opp_freeze_immunity * 32)
        if o.attacked:
            if o.attack_melee:
                self.styles_seen |= 1
                self.melee_swings += 1
            elif o.attack_ranged:
                self.styles_seen |= 2
            elif o.attack_magic:
                self.styles_seen |= 4
        pure_melee = o.ranged_base < 0.52 and o.magic_base < 0.92
        if self.SMART_KITE and self.ice_build and self.melee_swings >= 3 and (not self.melee_id or self.KITE_MAX) and self.styles_seen == 1 and o.weapon_melee:
            pure_melee = True
        melee_enemy = bool(o.weapon_melee)
        ranged_enemy = bool(o.weapon_ranged)
        ranged = bool(m["attack"][2])
        long_weapon = self.ranged_id == 16012
        their_reach = 8 if o.weapon_accuracy > 0.72 and o.weapon_speed == 0.75 else 7
        if ranged_enemy and o.weapon_speed <= 0.375:
            their_reach = 5
        if ranged_enemy and o.weapon_speed > 1:
            their_reach = 10
        outranges = (self.RANGED_KITE and long_weapon and ranged_enemy and
                     their_reach < self.ranged_reach and self.ice_build and s.ranged_level > 0.84)
        melee = bool(m["melee"][1])
        cast = m["mage"]
        ice = bool(cast[1])
        blood = bool(cast[2])
        may_ice = ice and frozen <= self.LATE_FREEZE and immunity <= self.LATE_FREEZE
        act = {}

        pos = self.map.positions if self.map is not None and len(self.map.positions) == 1 else (dx, dy)
        if visible or f.moving:
            self.blocked = 0
        else:
            self.blocked += 1
        if pos == self.last_position and self.last_walk and not my_frozen:
            self.stuck += 1
        else:
            self.stuck = 0
        self.last_position = pos
        if view.events.damage_dealt or view.events.damage_taken:
            self.last_landed = tick

        # Estimate the protection we need before the next swing starts.
        if melee_enemy:
            defend = 3
        elif ranged_enemy:
            defend = 2
        else:
            defend = 1
        if not contact and (frozen > 1 or cheb > 4) and o.magic_base >= 0.929 and (
            melee_enemy and f.recent_opp_hit_magic > 0.19
        ):
            defend = 1
        prayer = m["prayer"]
        may_hit = d2 <= 100 and (ranged or melee or ice or blood)
        safe = their_wait > 0 or b.opp_immune > 0 or (pure_melee and not contact and
                     (frozen > 1 or not f.opp_moving or cheb >= 4))
        if not pure_melee and melee_enemy and cheb > 4 and not o.ranged_base > 0.55 and o.magic_base < 0.93:
            safe = True
        can_swing = not my_wait and b.opp_immune == 0
        ss = self.soul_split
        swing_prayer = can_swing or melee and contact and my_wait < 2 and not their_wait
        if (prayer[4] and may_hit and swing_prayer and (
            (safe and (o.prayer_now > 0.005 or ss and hp < full - 3)) or
            (ss and hp > 61 and (d2 > 4 and melee_enemy or enemy_hp < 14) and o.prayer_now > 0.1) or
            (not ss and hp > 83 and enemy_hp > 24 and 0.01 < o.prayer_now < 0.13 and
             f.opp_pray_confidence > 0.30)
        )):
            act["prayer"] = 4
        elif prayer[defend]:
            act["prayer"] = defend
        elif prayer[2] and o.ranged_base > 0.4:
            act["prayer"] = 2
        elif prayer[1]:
            act["prayer"] = 1

        # Brew for defence and healing. Restore and boost during the recovery
        # from a shot so drink clicks don't interrupt a ready attack.
        drinks = m["potion"]
        brew_left = round(s.potion_5_doses * 8)
        drain_m = round((s.magic_base - s.magic_level) * 99)
        drain_r = round((s.ranged_base - s.ranged_level) * 99)
        drain_a = round((s.attack_base - s.attack_level) * 99)
        drain_s = round((s.strength_base - s.strength_level) * 99)
        drain = max(drain_m if self.magic else 0, drain_r if ranged else 0,
                    drain_a if melee else 0, drain_s if melee else 0)
        brew_gain = 2 + int(full * 0.15)
        near_combat = d2 <= 100 or b.opp_distance * 96 < 14
        waiting = my_wait > 0 or not near_combat or b.opp_immune > 0
        hit_soon = s.incoming_ticks > 0 and s.incoming_ticks <= 0.375 or not safe and d2 <= 64
        threaten = 0
        if melee_enemy and (contact or o.weapon_speed < 0.51 and d2 <= 5):
            threaten = 52 if o.strength_now > 0.9 else 44
            if o.weapon_speed <= 0.375:
                threaten += 10
            if o.weapon_spec_cost > 0 and their_wait == 0:
                threaten += 10
        elif ranged_enemy and d2 <= 100:
            threaten = 44 if o.weapon_speed > 0.8 else 35
        elif d2 <= 100:
            threaten = 35
        if act.get("prayer") == defend and threaten:
            threaten = round(threaten * 0.79)
        if s.incoming_ticks and s.incoming_ticks < 0.26 and not safe:
            threaten += 9
        if ss and o.weapon_speed <= 0.375 and contact:
            threaten += 6

        if drinks[2] and (prayer_pts < (11 if near_combat else 21) or
                          (drain >= 26 and hp >= max(48, threaten + 4)) or
                          (self.magic and drain_m >= 8 and (pure_melee and not frozen or not ranged and not contact)
                           and hp > 52 and d2 <= 100) or
                          (drain >= 8 and hp >= full - 7 and waiting)):
            act["potion"] = 2
        if drinks[1] and (
            (hp <= min(full - 4, threaten + 22) and hit_soon) or
            (hp <= full - brew_gain and (waiting or hp < 70 or not (ice or blood))) or
            (hp <= full and s.defence_level < s.defence_base + 0.06 and brew_left > 3 and
             (waiting or not self.magic or near_combat and not pure_melee))
        ):
            if act.get("potion") != 2 or hp <= threaten + 5:
                act["potion"] = 1
        if not act.get("potion"):
            if drinks[6] and prayer_pts < 12:
                act["potion"] = 6
            elif drinks[5] and drain_r >= (-8 if self.potion == 0 else 1):
                act["potion"] = 5
            elif drinks[3] and drain_a >= (-10 if self.potion == 0 else 2):
                act["potion"] = 3
            elif drinks[4] and drain_s >= (-10 if self.potion == 0 else 2):
                act["potion"] = 4

        if self.POTIONS:
            # A projectile already in flight resolves before the next drink.
            # Time routine heals to land just after it and keep a buffer for
            # the bursts that can kill before a queued drink takes effect.
            impact = round(s.incoming_ticks * 8) == 1
            damage_estimate = 0.0
            if impact:
                if s.incoming_melee:
                    damage_estimate = f.opp_melee_hit_chance * f.opp_melee_max_hit * 99 * 0.46
                elif s.incoming_ranged:
                    damage_estimate = f.opp_ranged_hit_chance * f.opp_ranged_max_hit * 99 * 0.38
                else:
                    damage_estimate = f.opp_magic_hit_chance * 10.5
                if damage_estimate < 1.5:
                    damage_estimate = 3.0
            restore_doses = round(s.potion_6_doses * 8)
            buffer = full + brew_gain - hp
            about_to_attack = not my_wait and not b.opp_immune and d2 <= 100
            better_timing = waiting or impact or not s.attacking_opponent
            need_defence = s.defence_level - s.defence_base < 0.11
            min_hp = (83 if contact and melee_enemy else 73) if self.POTIONS != 2 else 92
            healing = (
                hp <= threaten + 16 or
                need_defence and near_combat and hp <= full or
                hp <= min_hp and (better_timing or hp < min_hp - 10) or
                impact and buffer + 0.90 * damage_estimate >= (12 if self.POTIONS == 1 else 9) and
                (my_wait or hp <= full - 1 or not about_to_attack or self.POTIONS == 2)
            )
            if self.POTIONS >= 3 and not self.magic and ranged and ranged_enemy:
                if impact and impact_hint is not None:
                    damage_estimate = 0.47 * impact_hint + 1.5
                threshold = (10 if self.POTIONS in (3,5) else 14)
                if tick > 260 and brew_left < 16:
                    threshold += 4
                if self.POTIONS == 5 and impact:
                    threshold -= 2
                size_ok = buffer + damage_estimate >= threshold
                healing = (
                    hp <= max(69, threaten + 18) or
                    need_defence and near_combat and hp <= full or
                    impact and damage_estimate > 2 and size_ok
                )
            keep_ice = may_ice and pure_melee and hp > threaten + 15 and not need_defence
            drain_target = 17 if restore_doses * self.RESTORE_RATIO >= brew_left else 24
            if hp >= full - 5 and (ranged or melee) and restore_doses * 2 >= brew_left:
                drain_target -= 7
            magic_restore = (
                self.ice_build and pure_melee and s.magic_level < 92 / 99 and not frozen and d2 <= 100
                or not ranged and not melee and d2 <= 100 and drain_m >= 8
            )
            replenish = (
                prayer_pts < (22 if self.soul_split else 11) or
                (drain >= drain_target and (better_timing or drain > drain_target + 4)) or
                (magic_restore and hp > threaten + 14)
            )
            pot = 0
            if drinks[2] and replenish and (hp > threaten + 6 or not drinks[1]):
                pot = 2
            if drinks[1] and healing and not keep_ice and (not pot or hp < min_hp - 10):
                pot = 1
            if (
                pot == 2 and drinks[5] and not self.magic and ranged and
                drain_r <= 14 and prayer_pts >= 16 and s.potion_4_doses > 0.25
            ):
                pot = 5
            if not pot:
                if drinks[6] and prayer_pts < 12:
                    pot = 6
                elif drinks[5] and (drain_r >= 1 or drain_r >= -6 and waiting and s.potion_4_doses > 0.75):
                    pot = 5
                elif drinks[3] and (drain_a >= 2 or drain_a >= -8 and s.potion_1_doses >= 0.75):
                    pot = 3
                elif drinks[4] and (drain_s >= 2 or drain_s >= -8 and s.potion_2_doses >= 0.75):
                    pot = 4
            if self.RANGED_BOOST and not self.magic and ranged and ranged_enemy and d2 <= 100:
                if drinks[5] and s.potion_4_doses > 0.25 and drain_r >= (-5 if waiting else 0) and pot in (0,2):
                    if prayer_pts > 17 and drain_r < 15:
                        pot = 5
                elif (pot == 0 and drinks[2] and drain_r >= 11 and better_timing and
                      restore_doses * 3 > brew_left and prayer_pts < 65):
                    pot = 2
            if pot:
                act["potion"] = pot
            else:
                act.pop("potion", None)

        if self.PREPARE and d2 > 144 and tick < 65:
            if drinks[1] and s.defence_level - s.defence_base < 0.09 and hp <= full:
                act["potion"] = 1
            elif drinks[2] and self.ice_build and drain_m >= 8:
                act["potion"] = 2
        after_brew = hp + (min(brew_gain, int(full * 1.15) + 2 - hp) if act.get("potion") == 1 else 0)
        food = m["food"][1]
        combo = m["karambwan"][1]
        if (after_brew < threaten + (14 if pending < enemy_hp else 3) or
            hp <= full - self.food_heal - 4 and not brew_left):
            if food:
                act["food"] = 1
                after_brew += min(full - hp, self.food_heal)
            if combo and (after_brew < threaten + 3 or
                          (after_brew < 35 and not brew_left)):
                act["karambwan"] = 1
        if d2 > 100 and hp < full - self.food_heal and not brew_left and food:
            act["food"] = 1
        eating = bool(act.get("food") or act.get("karambwan"))

        walk = 0
        if m["bounty"][3] and d2 > 4:
            act["bounty"] = 3
        lead = (s.dealt_total - s.taken_total) * 200
        if m["walk"][11] and (
            (tick > 930 and lead > 20 and (hp < 58 or lead > 50)) or
            (tick > 90 and not (brew_left or s.food or s.combo_food) and
             hp < min(55, enemy_hp - 24) and lead > 40 and d2 >= 16 and not my_frozen)
        ):
            walk = 11
        elif self.map is not None and m["walk"][9] and 2 < d2 <= 100 and self.blocked > 1 and not my_wait:
            walk = self.map.seek_opening(self.ranged_reach if ranged else 9 if self.magic else 1) or 9
        elif d2 > 100:
            walk = 9 if m["walk"][9] else 0
            if self.stuck >= 3 and walk and self.stuck % 8 < 6:
                if self.map is not None and self.stuck >= 4:
                    walk = self.map.seek_opening(9) or self.retreat_step(dx, dy, max(0, d2 - 2 * cheb))
                else:
                    walk = self.retreat_step(dx, dy, max(0, d2 - 2 * cheb))
        elif m["walk"][11] and self.magic and pure_melee and (ranged or not melee or
                f.opp_melee_hit_chance * f.opp_melee_max_hit > 0.19) and (
            (frozen > 1 and d2 < (25 if frozen <= 4 else 7) and
             (my_wait or contact or frozen < 5 or eating)) or
            (0 < immunity and 1 < d2 < 25 and (my_wait or immunity >= 2)) or
            (not frozen and not may_ice and 1 < d2 < 17 and
             (my_wait or tick - self.last_magic < 3 or drain_m > 7))
        ):
            walk = self.retreat_step(dx, dy, 36 if self.ranged_reach > 5 else 20)
        elif (outranges and m["walk"][11] and my_wait and d2 <= their_reach ** 2 and
              d2 >= 5 and (frozen or s.hitpoints < 0.8)):
            walk = self.retreat_step(dx, dy, (their_reach ** 2 + self.ranged_reach ** 2) // 2)
        elif (self.LONG_RANGE and m["walk"][11] and ranged and self.ranged_reach >= 8 and
              melee_enemy and pure_melee and my_wait and 4 < d2 < 49 and not ice):
            walk = self.retreat_step(dx, dy, 46)
        elif m["walk"][9] and not melee and not ranged and not (ice or blood) and cheb > 6:
            walk = 9
        elif m["walk"][9] and tick - self.last_landed > 23 and self.stuck == 0 and (
            not f.moving and 4 < d2 <= 100 and not o.attacking_you and
            not s.attacking_opponent and not (ice or blood)
        ):
            walk = 9
        self.last_walk = walk

        # Attack through the weakest protection. Keep ranged combat engaged
        # through a barrage's recovery and take the free ranged shot if due.
        range_mult = 0.58 if o.protect_missiles else 1.0
        melee_mult = 0.58 if o.protect_melee else 1.0
        magic_mult = 0.58 if o.protect_magic else 1.0
        range_score = -1.0
        melee_score = -1.0
        magic_score = -1.0
        if ranged:
            range_hit = (99 * f.my_ranged_max_hit + 0.6) * 0.5 * self.shots
            range_ev = f.my_ranged_hit_chance * range_hit * range_mult
            if self.ammo == 9244:
                range_ev += 1.32
            elif self.ammo == 9243:
                range_ev += max(0.3, range_hit * range_mult * 0.04)
            elif self.ammo == 9245:
                range_ev *= 1.045
            range_score = range_ev / self.ranged_delay
            if self.PRESSURE and cast[1] and not melee_enemy and ranged_enemy and o.protect_missiles and not o.protect_magic:
                range_score *= 0.95
            if d2 > self.ranged_reach ** 2:
                range_score *= 0.48
        if melee:
            melee_score = f.my_melee_hit_chance * (99 * f.my_melee_max_hit + 2) * 0.5 * melee_mult
            melee_score /= self.melee_delay
            if not contact:
                melee_score *= 0.35 if frozen or pure_melee and self.magic else 0.54
                if long_weapon and self.LONG_RANGE and ranged and pure_melee and melee_enemy and d2 <= 100:
                    melee_score = -1.0
                elif outranges and d2 <= 64 and d2 > 4:
                    melee_score *= 0.65
        if (ice or blood) and not my_wait and (not eating or not ranged and not melee):
            magic_hit = 17.0 if "16329" in self.loadout else 15.0
            heal_factor = 1.22 if blood and hp <= full - 4 and not (may_ice and melee_enemy) else 1.0
            magic_score = f.my_magic_hit_chance * magic_hit * magic_mult * heal_factor / 2.6
            if may_ice and melee_enemy:
                magic_score += 3.6 if not contact or not melee else 0.7
                if self.SMART_KITE and pure_melee and melee and not contact:
                    magic_score += 1.8
                if ranged and pure_melee and not contact:
                    magic_score += 2.2
            if outranges and may_ice and d2 >= 16:
                magic_score += 1.8

            if act.get("potion") == 1 and s.magic_level < 1.02:
                magic_score = -1.0

        hold_style = (self.HOLD_SWITCH and my_wait and s.weapon_magic and ranged and
                      f.pending_on_opponent > 0 and f.ticks_to_my_hit > 0.25 and
                      not (ranged_enemy and their_wait == 0 and d2 <= 49))
        if walk:
            act["walk"] = walk
            # Enter a defensive set while moving off a frozen melee fighter.
            if ranged and not s.weapon_ranged and (walk != 9 or d2 < 196):
                act["attack"] = 2
        elif (contact and can_swing and not eating and m["melee"][3]
              and (not o.protect_melee or enemy_hp - pending < 30)
              and (enemy_hp - pending < 68 or s.special_energy >= 0.99)
              and tick > self.special_at + 2):
            act["attack"], act["melee"] = 3, 3
            self.special_at = tick
        elif (contact and can_swing and not eating and m["melee"][5] and
              (enemy_hp - pending < (28 if o.protect_melee else 55) or s.special_energy >= 0.99)):
            act["attack"], act["melee"] = 3, 5
        elif magic_score >= max(0, range_score, melee_score):
            act["attack"], act["mage"] = 1, 1 if (may_ice and (melee_enemy or outranges)) or not blood else 2
            self.last_magic = tick
        elif hold_style:
            pass
        elif range_score >= max(0, melee_score):
            act["attack"] = 2
        elif melee:
            act["attack"], act["melee"] = 3, 1
        elif (ice or blood) and not eating and act.get("potion") != 1:
            act["attack"], act["mage"] = 1, 1 if (may_ice and (melee_enemy or outranges)) or not blood else 2
            self.last_magic = tick

        if (
            self.leech_preparation and m["melee"][1] and not s.boosts_on and
            (walk or d2 > self.ranged_reach ** 2 or not self.boosts_selected or my_wait)
        ):
            act["attack"], act["melee"] = 3, 1
            self.boosts_selected = True

        if act.get("potion") in (3, 4, 5):
            self.potion = act["potion"]
        return act
