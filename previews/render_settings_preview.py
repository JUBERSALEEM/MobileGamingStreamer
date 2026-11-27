"""Illustrative static rendering of new tokens/layout. NOT an Android capture."""
from PIL import Image, ImageDraw, ImageFont, ImageFilter
W,H,S=400,940,2
im=Image.new('RGB',(W*S,H*S))
d=ImageDraw.Draw(im)
def rgb(h):return tuple(bytes.fromhex(h))
stops=[rgb('F2F8FE'),rgb('E6EFF9'),rgb('DCE8F6')]
for y in range(H*S):
 t=y/(H*S-1)*2;i=min(int(t),1);f=t-i
 d.line((0,y,W*S,y),fill=tuple(round(a+(b-a)*f) for a,b in zip(stops[i],stops[i+1])))
ink='#0F253D';muted='#5C738D';blue='#2563EB'
def text(x,y,s,size=12,bold=False,color=ink):
 font=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans'+('-Bold' if bold else '')+'.ttf',round(size*S))
 d.text((x*S,y*S),s,font=font,fill=color)
def plate(x,y,w,h,r=22):
 global im,d
 sh=Image.new('RGBA',im.size);sd=ImageDraw.Draw(sh)
 sd.rounded_rectangle((x*S,(y+4)*S,(x+w)*S,(y+h+4)*S),radius=r*S,fill=(154,178,206,80))
 im=Image.alpha_composite(im.convert('RGBA'),sh.filter(ImageFilter.GaussianBlur(5*S)))
 d=ImageDraw.Draw(im)
 d.rounded_rectangle((x*S,y*S,(x+w)*S,(y+h)*S),radius=r*S,fill='#EFF5FC',outline='#FFFFFF',width=2)
text(16,12,'DESIGN PREVIEW • NOT ANDROID CAPTURE',9,True,muted)
plate(16,40,36,36,18);text(26,45,'‹',20)
plate(60,40,240,36,18)
d.ellipse((70*S,45*S,96*S,71*S),fill=blue);text(78,48,'›',14,True,'white');text(104,49,'ARCSTREAM',13,True)
plate(308,40,36,36,18);text(319,46,'+',19,False,blue)
plate(352,40,32,36,16);text(364,46,'⋮',19)
text(18,94,'BROADCAST ROUTING',10,True,blue)
text(18,112,'Your studio, your rules',25,True)
text(18,151,'Configure stream targets, account auth, and',13,color=muted)
text(18,170,'encrypted RTMP endpoints.',13,color=muted)
text(18,206,'Streaming destinations',15,True)
plate(283,204,99,25,13);text(293,211,'0 SELECTED',10,True,muted)
text(18,234,'Tap any pill plate to configure or toggle GO LIVE.',11.5,color=muted)
plate(16,263,368,179)
plate(30,277,165,34,17);text(42,286,'+  Add Destination',12,True)
text(30,324,'Keys stay encrypted locally on this device',11.5,True)
d.line((30*S,348*S,370*S,348*S),fill='white',width=2)
for j,s in enumerate(['Selections apply to your next GO LIVE. Custom RTMP', 'streams start directly without YouTube sign-in or quota limits.', '', 'Connecting or enabling a platform here only makes it', 'available. Choose which platforms each stream uses', 'on the stream page.']):
 text(30,357+j*12,s,10,color=muted)
text(20,461,'APP SETTINGS',10.5,True,blue)
def row(y,icon,title,subtitle,tint=blue):
 plate(16,y,368,59)
 plate(29,y+11,36,36,12);text(40,y+18,icon,17,True,tint)
 text(77,y+10,title,13.5,True);text(77,y+32,subtitle,10.5,color=muted);text(365,y+18,'›',20,color=muted)
row(484,'≡','Advanced Settings','Bitrate governor, keyframes and encoder options.')
row(553,'~','Stream Diagnostics','Measured session telemetry. No secrets shown.','#059669')
text(20,632,'LEGAL & PRIVACY',10.5,True,blue)
row(656,'i','About ARCSTREAM','The relay engine, build info and studio architecture.')
row(725,'●','Privacy Policy','What the app captures, stores and shares.','#E11D48')
row(794,'✓','Terms & Conditions','The rules that apply when you broadcast.','#F59E0B')
text(39,877,'Preferences are saved on this device.',11,color=muted)
text(132,894,'No account is required.',11,color=muted)
im.convert('RGB').save('previews/arcstream-settings-design-preview.png')
