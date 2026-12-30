"""Generate the My diary Android artwork. Python 3.10+, standard library only.
SPDX-License-Identifier: Apache-2.0
"""
from pathlib import Path
from random import Random
from math import sin, cos, pi

res = Path(__file__).resolve().parents[1] / 'app/src/main/res'
ns = 'xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt"'
white = 'FFF6DA'
lines = []

def begin(w=480,h=204):
    lines.clear()
    lines.append(f'<vector {ns} android:width="{w}dp" android:height="{h}dp" android:viewportWidth="{w}" android:viewportHeight="{h}">')

def write(name):
    (res/'drawable'/f'{name}.xml').write_text('\n'.join(lines+['</vector>','']),encoding='utf-8')

def p(c,d,alpha=1):
    attr=f'android:fillAlpha="{alpha}" android:fillType="evenOdd" android:pathData="{d}"'
    if isinstance(c,str):
        lines.append(f'    <path android:fillColor="#{c}" {attr} />')
        return
    start,end,*stops=c
    lines.append(f'    <path {attr}><aapt:attr name="android:fillColor"><gradient android:startX="0" android:startY="{start}" android:endX="0" android:endY="{end}">')
    for i,color in enumerate(stops):
        lines.append(f'        <item android:offset="{i/(len(stops)-1):.3f}" android:color="#{color}" />')
    lines.append('    </gradient></aapt:attr></path>')

def dot(x,y,r,c,a=1):
    p(c,f'M{x-r},{y}a{r},{r} 0,1 1,{r*2},0a{r},{r} 0,1 1,{-2*r},0Z',a)

def glint(x,y,r):
    p(white,f'M{x},{y-r}q0,{r} {r},{r}q{-r},0 {-r},{r}q0,{-r} {-r},{-r}q{r},0 {r},{-r}Z')

def group(name):
    lines.append(f'    <group android:name="{name}">')

def close():
    lines.append('    </group>')

def spruces(x,y,n,h,c,step=7):
    for i in range(n):
        u=rng.randint(h//2,h)
        p(c,f'M{x},{y-u}l{-u*.125},{u*.5}h{u*.0625}L{x-u*.1875},{y}h{u*.375}L{x+u*.0625},{y-u*.5}h{u*.0625}Z')
        x+=step

def water(y,top,bottom,x):
    p((y,204,top,bottom),f'M0,{y}H480V204H0Z')
    for i in range(32):
        u=rng.randrange(480);v=rng.randrange(y+1,204)
        p(white,f'M{u},{v}q12,-1 {rng.randint(14,48)},0Z',.37)
    for i in range(11):
        v=y+3+i*4
        p(white,f'M{x-24+rng.randint(-12,8)},{v}q19,-2 {rng.randrange(22,56)},0q-18,1 -24,1Z',.55)

def sail(x,y,c):
    p(c,f'M{x-23},{y}h51l-10,7h-32Z')
    p('FFF1CA',f'M{x-1},{y-3}h-19q14,-11 19,-31Z')
    p('E7937A',f'M{x+2},{y-3}h20l-20,-32Z')

def sun(x,y,r):
    dot(x,y,r+10,white,.12)
    dot(x,y,r,white)

def snow(c,light):
    p(c,'M0,132L65,83L97,104L161,45L219,103L249,80L309,126L393,57L480,123V180H0Z')
    p(light,'M26,112L65,83L85,97L63,91L57,99L56,94Z M111,91L161,45L204,88L165,63L170,75L152,65L144,79L144,70Z M347,95L393,57L445,96L395,70L383,86L386,72Z')

def animate(name,dy,duration):
    write('landscape_'+name)
    axis='translateY' if dy else 'translateX'
    distance=-5 if dy else 13
    (res/'drawable'/f'live_{name}.xml').write_text(f'''<animated-vector {ns} android:drawable="@drawable/landscape_{name}">
    <target android:name="breeze">
        <aapt:attr name="android:animation">
            <objectAnimator android:duration="{duration}" android:propertyName="{axis}"
                android:repeatCount="infinite" android:repeatMode="reverse"
                android:valueFrom="0" android:valueTo="{distance}" android:valueType="floatType"
                android:interpolator="@android:anim/accelerate_decelerate_interpolator" />
        </aapt:attr>
    </target>
</animated-vector>
''',encoding='utf-8')

def sky(name,top,bottom,night=False):
    global rng
    rng=Random(name)
    begin()
    p((0,160,top,bottom),'M0,0H480V204H0Z')
    if night:
        for _ in range(46):
            dot(rng.randrange(480),rng.randrange(110),rng.choice([.5,.75,1]),white,.65)
        for x,y in [(42,46),(178,26),(306,73),(421,25)]:
            glint(x,y,3)

def haze():
    group('breeze')
    p('FFFFFF','M-16,56Q49,53 73,45Q97,39 123,49L182,54Z M214,33L281,26Q298,24 309,29L370,32Z M331,82Q387,70 396,74L495,79Z',.46)
    close()

sky('alpine','9FCDE2','FFF5DC')
sun(307,59,22)
haze()
snow('8EAEC6','FFF9E7')
p('538697','M0,100Q143,144 276,146Q382,140 480,93V163H0Z')
water(150,'AFDFDA','5998AD',302)
p('255469','M0,147Q86,146 170,183Q55,176 0,204Z M480,145Q426,175 298,204H480Z')
spruces(0,159,11,58,'255469')
spruces(416,176,12,51,'255469')
animate('alpine',False,12900)

sky('aurora','122543','658EAB',True)
group('breeze')
for i in range(6):
    y=55+i*5
    p((0,109,'0064BCCE','6CE1CA'),'M-50,-6H500V'+str(y-8)+'Q392,117 235,'+str(y)+'T-50,103Z',.24)
close()
snow('475579','B8F0DE')
p('233953','M0,124Q115,109 223,149L345,131L480,102V169H0Z')
water(155,'5CA9AF','182F52',187)
spruces(-2,155,14,43,'172C48')
spruces(371,155,17,39,'172C48')
animate('aurora',False,8500)

sky('balloons','F3ADA4','FFE8A9')
sun(159,90,35)
p('DF906D','M0,102Q60,75 196,127L269,109Q373,129 480,83V204H0Z')
p('BB6260','M0,136L59,117L86,83L111,126Q275,195 480,119V204H0Z')
p('F5BC7E','M0,146Q249,154 409,204H0Z')
p('864B60','M0,159Q110,169 185,204H0Z M480,144Q362,166 292,204H480Z')
group('breeze')
for x,y,r in [(244,62,12),(353,47,24),(419,96,8)]:
    dot(x,y,r,'AC4257')
    p('FFE2AB',f'M{x},{y-r}q{-r},{r} 0,{2*r}q{r},{-r} 0,{-2*r}')
    p('AC4257',f'M{x-r},{y}l{r*.75},{r*1.25}h{r*.5}L{x+r},{y}L{x},{y+r}Z')
    p('62374B',f'M{x-r*.25},{y+r*1.375}h{r*.5}v{r*.375}h{-r*.5}Z')
close()
animate('balloons',True,5500)

sky('beacon','172642','7B80A6',True)
sun(106,55,19)
p('41516F','M0,110L74,92L123,115L248,88L390,151H0Z')
water(133,'457390','162C47',106)
p('19293F','M190,204L276,149L343,120L411,127L480,91V204Z')
p('EDCFAA','M348,130L356,64H374L383,130Z')
p('BD554F','M351,104L353,86H377L380,104Z M344,65H386V60H344Z M349,45L365,32L381,45Z')
p('20243A','M359,130V115Q365,106 371,115V130Z M350,45H380V60H350Z')
p(white,'M354,46H376V59H354Z')
group('breeze')
dot(365,52,27,white,.15)
p('FFF4B9','M362,52L12,27L12,103Z',.14)
close()
animate('beacon',True,4800)

sky('coast','EDB3AB','FFF0CE')
sun(307,71,26)
haze()
p('CC9191','M0,88Q65,87 91,105T274,117V145H0Z')
water(121,'92C8CB','5092AA',306)
p('FFE0B7','M0,144Q53,174 147,163T347,204H0Z')
p('AE6867','M480,81L427,90L403,116L378,133L480,154Z')
p('764F65','M480,110L440,124L411,166L480,186Z')
sail(240,143,'905668')
animate('coast',False,15400)

sky('fireflies','112937','47857C',True)
p('215052','M0,75Q84,126 252,109T480,53V204H0Z')
spruces(0,128,70,48,'184044')
p('123437','M0,98Q88,88 193,143Q348,167 480,100V204H0Z')
p('0B252F','M0,0H25Q1,50 64,78L113,49L63,89L20,64L54,177Q115,151 281,195L480,149V204H0Z')
group('breeze')
for _ in range(33):
    x=rng.randrange(40,476);y=rng.randrange(60,195)
    dot(x,y,5,'E4ED81',.13)
    dot(x,y,1.5,'FFF2A7')
close()
animate('fireflies',True,3350)

sky('forest','C7E1D4','FFF2C6')
sun(178,62,27)
haze()
p('91B7A3','M0,115Q62,61 184,103T390,92L480,63V204H0Z')
p('5B9381','M0,91Q132,164 332,119T480,116V204H0Z')
p('CEE5C2','M108,137Q434,119 250,160Q168,177 393,204H208Q106,172 224,155Q372,129 108,137Z')
spruces(-5,161,19,65,'346B61')
spruces(330,148,23,48,'346B61')
p('204D48','M0,141Q74,147 179,204H0Z M480,119Q435,173 352,204H480Z')
spruces(2,183,7,108,'204D48',12)
spruces(427,181,6,109,'204D48',12)
animate('forest',False,14600)

sky('lavender','A9BCDD','FFE5C6')
sun(112,63,26)
p('9497B5','M0,120L130,77L183,95L251,67L374,105L480,67V204H0Z')
p('556F78','M0,109Q87,136 246,106T480,110V204H0Z')
p('F9D2AC','M338,119L346,67H368L380,119Z')
p('904960','M337,73L357,52L377,73Z M352,118V100Q358,91 364,100V118Z')
lines.append('    <group android:name="breeze" android:pivotX="357" android:pivotY="69">')
p(white,'M357,69L327,40L338,35Z M357,69L386,39L391,50Z M357,69L387,98L376,103Z M357,69L328,99L323,88Z')
dot(357,69,5,'643751')
close()
p('583F71','M0,135Q140,103 480,121V204H0Z')
for i in range(-4,7):
    x=207+i*64
    p((118,204,'C7AFDC','8961AD'),f'M{214+i*10},122Q{180+i*21},137 {x-28},204H{x+28}Q{202+i*21},136 {218+i*10},122Z')
    for j in range(10):
        t=rng.random()
        dot(round(214+i*10+(x-214-i*10)*t*t)+rng.randrange(-9,9),round(126+78*t*t),1.25,'E8C6E7',.8)
animate('lavender',False,8000)
wind=res/'drawable/live_lavender.xml'
wind.write_text(wind.read_text().replace('translateX','rotation').replace('valueTo="13"','valueTo="24"'))

sky('moon_peaks','201D40','A694B5',True)
sun(325,55,27)
p('68628E','M0,141L88,81L116,107L199,41L301,146L403,68L480,121V204H0Z')
p('DCD2F0','M130,96L199,41L254,97L205,63L190,89L191,63Z M352,107L403,68L435,90L403,79L392,96L394,82Z')
p('3F446A','M0,99L88,133L165,98L280,155L442,114L480,89V204H0Z')
group('breeze')
p('FFE7DC','M-50,154Q60,127 164,146T494,116Q329,177 121,150Z',.28)
close()
p('242C51','M0,154Q96,130 245,180Q377,178 480,129V204H0Z')
spruces(390,169,15,41,'242C51')
animate('moon_peaks',False,17800)

sky('riverboat','262743','EBA891',True)
sun(113,71,22)
p('686584','M0,91Q62,76 156,113T335,88Q410,72 480,119V204H0Z')
p('353858','M0,134Q134,102 226,134T480,103V204H0Z')
spruces(362,142,19,34,'353858')
water(145,'887594','303355',113)
group('breeze')
sail(304,160,'302544')
close()
p('1C233B','M0,169Q122,193 197,204H0Z M480,155L361,204H480Z')
animate('riverboat',True,3950)

sky('rooftops','26213F','D98B94',True)
sun(329,60,37)
for offset,c in [(77,'705179'),(111,'453254')]:
    for x in range(-6,480,24):
        y=offset+rng.randint(0,40)
        p(c,f'M{x},{y}h24V204h-24Z')
        for k in range(4):
            if rng.random()>.36:
                p('FFD090',f'M{x+5+(k%2)*10},{y+6+(k//2)*11}h4v6h-4Z')
group('breeze')
p('392744','M-30,158H220L236,170H-30Z')
for x in range(0,217,12):
    p('FFE3A5',f'M{x},161h8v5h-8Z')
close()
p('1A1930','M0,192L106,167L219,189L321,154L480,185V204H0Z M311,158Q305,143 319,122L314,99L328,108L340,104L350,94L348,120Q367,156 346,164Z')
p('1A1930','M337,153C377,145 374,178 402,151C397,179 368,159 335,163Z')
animate('rooftops',False,6300)

sky('sakura','F2A6B6','FFE7D3')
dot(336,68,30,'F27D77')
p('8980A5','M0,141Q124,124 223,55H250Q337,116 480,144V204H0Z')
p('FFF8ED','M168,89L223,55H250L306,92L256,74L264,85L232,70L211,83L212,73Z')
water(141,'F2B9C0','C983A5',313)
p('673F60','M480,113Q424,122 334,164L480,180Z M393,140V61H398V140Z')
for y,r in [(85,19),(102,26),(119,32)]:
    p('91455B',f'M382,{y}h27v19h-27Z')
    p('4E324F',f'M395,{y-16}q7,14 {r},12l-7,6h{-2*r+14}l-7,-6q15,0 {r},-12Z')
    p(white,f'M390,{y+5}h4v7h-4Z M398,{y+5}h4v7h-4Z')
p('64374C','M0,23Q63,71 178,42Q135,58 85,58L151,95L64,58L0,41Z M480,161L422,190L340,204H480Z')
for x,y in [(11,30),(43,49),(81,53),(119,52),(152,91),(176,42),(462,170),(414,190),(362,203)]:
    for _ in range(14):
        dot(x+rng.randrange(-24,24),y+rng.randrange(-14,14),rng.randint(3,9),rng.choice(['F4799D','FCAAB6','FFDBDA','FFF0E4']))
group('breeze')
for _ in range(17):
    x,y=rng.randrange(14,367),rng.randrange(68,201)
    p('FFF3F4',f'M{x},{y}q-7,0 -8,4q6,1 8,-4')
close()
animate('sakura',True,5600)

# Adaptive icon. Keep the moon and notebook within the central safe circle.
begin(108,108)
p((14,96,'FFF0CA','F7C5CA','B6AFF5'),'M0,0H108V108H0Z')
dot(68,38,16,'FFF3CC',.35)
write('diary_sky')

cover='M39,28H69Q75,28 75,34V76Q75,80 70,80H39Q32,80 32,73V35Q32,28 39,28Z'
moon='M59,36C42,39 49,61 63,54Q69,51 69,45C63,52 53,44 59,36Z'
for mono in [False,True]:
    begin(108,108)
    lines.append('    <group android:pivotX="54" android:pivotY="54" android:rotation="-12">')
    if mono:
        p('FFFFFF',cover+' M40,71H71V76H40Q35,74 40,71Z M39,32H41V67H39Z '+moon+' M65,34L66,37L69,38L66,39L65,42L64,39L61,38L64,37Z')
        p('FFFFFF','M57,75H64V84L60,81L57,84Z')
    else:
        p('362152','M40,31H73Q78,31 78,39V78Q78,83 73,83H42Q34,83 34,75V37Z',.18)
        p('26204F',cover)
        p((69,78,'DA9868','FFF4CD'),'M39,69H72V77H39Q32,73 39,69Z')
        p('DE9768','M43,73H72V74H43Z')
        p((28,71,'7264D6','332B81'),'M32,73V35Q32,28 39,28H69Q75,28 75,34V67H39Q34,67 32,73Z')
        p('B1AEFF','M37,29H40V67H37Z',.65)
        p('33286A','M41,28H43V67H41Z',.55)
        p('FFF1AF',moon)
        glint(65,38,3)
        glint(48,50,2)
        glint(48,35,1.5)
        p('958BF1','M43,65L51,56L57,61L67,52L75,60V67H43Z')
        p('242357','M43,67Q56,62 62,62L75,57V67Z')
        p('F54D70','M57,73H64V84L60,81L57,84Z')
        p('292151','M77,48H71Q63,53 71,58H77Z')
        dot(72,53,2.8,'FFCB79')
    close()
    write('diary_silhouette' if mono else 'ic_diary')

begin(24,24)
p('FFFFFF','M6,2H20V22H6Q3,22 3,19V5Q3,2 6,2Z M6,18Q4,19 6,20H18V18Z M14,5C6,5 8,16 15,13L17,10Q11,11 14,5Z M6,4H7V16H6Z')
write('ic_reminder')
for version in [26,33]:
    layers=[('background','diary_sky'),('foreground','ic_diary')]
    if version==33:
        layers.append(('monochrome','diary_silhouette'))
    data=['<!-- My diary: moonlit notebook, generated by tools/artwork.py -->','<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">']
    data.extend(f'    <{tag} android:drawable="@drawable/{name}" />' for tag,name in layers)
    (res/f'mipmap-anydpi-v{version}/ic_launcher.xml').write_text('\n'.join(data+['</adaptive-icon>','']),encoding='utf-8')
