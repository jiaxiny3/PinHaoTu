from pathlib import Path
from PIL import Image, ImageDraw

DEST=Path(__file__).resolve().parent/'fixtures'
DEST.mkdir(exist_ok=True)
def landscape(size,sky,hills,sun,number):
    im=Image.new('RGB',size,sky); d=ImageDraw.Draw(im);w,h=size
    d.ellipse((w*.68,h*.12,w*.84,h*.12+w*.16),fill=sun)
    d.polygon([(0,h*.75),(w*.27,h*.34),(w*.65,h),(0,h)],fill=hills[0])
    d.polygon([(w*.25,h),(w*.68,h*.46),(w,h*.78),(w,h)],fill=hills[1])
    d.rectangle((0,0,28,28),fill=(255,255,255))
    d.text((8,8),str(number),fill=(30,30,30))
    return im
landscape((900,600),(178,207,224),[(85,125,139),(48,86,105)],(255,232,183),1).save(DEST/'01-blue.jpg',quality=96)
landscape((600,900),(211,221,188),[(114,146,108),(65,104,83)],(248,231,180),2).save(DEST/'02-green.png')
# EXIF orientation 6: a stored landscape must display and export as a portrait.
im=landscape((900,600),(236,200,172),[(183,133,110),(124,87,81)],(255,238,195),3)
exif=Image.Exif();exif[274]=6
im.save(DEST/'03-warm-rotated.jpg',exif=exif,quality=96)
print('Created 3 synthetic fixtures, including PNG and EXIF-rotated JPEG.')
