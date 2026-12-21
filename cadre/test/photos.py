from PIL import Image, ImageDraw
import os
d=os.path.join(os.path.dirname(__file__),'photos'); os.makedirs(d,exist_ok=True)
def f(nom,l,h,c,exif=None):
    i=Image.new('RGB',(l,h),c); g=ImageDraw.Draw(i)
    for k in range(0,h,h//12): g.rectangle((0,k,l,k+h//24),fill=tuple(min(255,int(v*(1+k/h))) for v in c))
    g.ellipse((l*.3,h*.3,l*.7,h*.7),fill='white'); g.rectangle((0,0,l-1,h-1),outline='red',width=20)
    g.polygon([(l*.5,h*.02),(l*.45,h*.12),(l*.55,h*.12)],fill='red')
    e=Image.Exif()
    if exif: e[0x0112]=exif
    i.save(os.path.join(d,nom),quality=90,exif=e)
f('2026-12-09_18-44-37_Jérémy_7833b6.jpg',2560,1920,(40,110,130))
f('2026-08-01_10-00-00_Mamie_aaaaaa.jpg',1440,2560,(150,70,40))
f('2026-12-20_10-00-00_Papa_bbbbbb.jpg',2560,1600,(60,120,60))
f('IMG_001.jpg',4000,3000,(120,60,120),6)
