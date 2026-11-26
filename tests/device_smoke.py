"""End-to-end smoke test on emulator-5580, using real document picker and gallery export.
Requires Pillow for checking exported pixels. Never selects a connected personal phone.
"""
from device_tools import *
from PIL import Image, ImageOps
import io, json

checks=[]
def check(value,label):
    if not value: raise AssertionError(label)
    checks.append(label); print('PASS',label,flush=True)

def exported():
    names=adb('shell','ls','-t','/sdcard/Pictures/Pinhao').splitlines()
    assert names
    data=adb('exec-out','cat','/sdcard/Pictures/Pinhao/'+names[0],binary=True)
    return Image.open(io.BytesIO(data)).convert('RGB')

def save_image(lossless):
    tap('导出图片')
    tap('PNG · 无损' if lossless else 'JPG · 更小')
    tap('保存到相册');time.sleep(.6)
    find('已保存到相册')
    result=exported()
    tap('完成')
    return result

def color_near(a,b,tolerance=12): return max(abs(x-y) for x,y in zip(a,b))<=tolerance

def verify_vertical(image,order):
    y=0
    for index in order:
        fixture=ImageOps.exif_transpose(Image.open(PROJECT/'tests/fixtures'/index)).convert('RGB')
        h=1080*fixture.height/fixture.width
        actual=image.getpixel((540,int(y+h*.16)))
        expected=fixture.getpixel((fixture.width//2,int(fixture.height*.16)))
        check(color_near(actual,expected),'vertical photo color/orientation: '+index)
        y+=h

adb('shell','pm','clear','com.pinhao.app')
adb('shell','am','start','-n','com.pinhao.app/.MainActivity');time.sleep(.6)
check(find('导出图片').get('enabled')=='false','empty export disabled')
tap('＋ 添加照片');adb('shell','input','keyevent','4')
check(find('照片  0') is not None,'cancel picker preserves empty state')
tap('＋ 添加照片')
tap('01-blue.jpg,','content-desc',True,True)
tap('02-green.png,','content-desc',True)
tap('03-warm-rotated.jpg,','content-desc',True)
tap('Select');time.sleep(.5)
check(find('照片  3') is not None,'multi-select imports 3 photos')
check(find('1080 × 3960 px') is not None,'EXIF orientation reflected in output dimensions')
vertical=save_image(True)
check(vertical.size==(1080,3960),'PNG exported at expected size')
verify_vertical(vertical,['01-blue.jpg','02-green.png','03-warm-rotated.jpg'])

tap('第 1 张照片，点击调整顺序或移除，长按拖动','content-desc')
tap('向后移动')
reordered=save_image(False)
check(reordered.size==(1080,3960),'JPG exported at expected size')
verify_vertical(reordered,['02-green.png','01-blue.jpg','03-warm-rotated.jpg'])

tap('横向');tap('间距  无');tap('16 像素')
horizontal=save_image(False)
check(horizontal.size==(1080,369),'horizontal export size and spacing')
# In a horizontal row the 16px gaps must be white.
check(color_near(horizontal.getpixel((253,150)),(255,255,255)),'horizontal gap rendered')
tap('网格')
grid=save_image(True)
check(grid.size==(1080,1080),'2-column grid output size')
check(grid.getpixel((900,900))==(255,255,255),'incomplete final grid cell remains background')
check(grid.getpixel((20,20))==(255,255,255),'portrait image fitted without cropping in square cell')
screenshot('preview-grid.png')
tap('网格  2 列');tap('3 列')
grid3=save_image(True)
check(grid3.size==(1080,349),'3-column grid output size')
tap('宽度  1080');tap('1440 px · 更清晰')
check(find('1440 × 469 px') is not None,'width option updates preview dimensions')

# Recreate activity by rotating the emulator, and check saved photo/settings state.
adb('shell','settings','put','system','accelerometer_rotation','0')
adb('shell','settings','put','system','user_rotation','1');time.sleep(1)
check(scroll_find('照片  3') is not None,'rotation preserves selected photos')
check(find('宽度  1440') is not None,'rotation preserves settings')
screenshot('preview-landscape.png')
adb('shell','settings','put','system','user_rotation','0');time.sleep(.6)
tap('第 3 张照片，点击调整顺序或移除，长按拖动','content-desc');tap('移除这张照片')
check(find('照片  2') is not None,'remove photo updates count')
tap('纵向');tap('宽度  1440');tap('1080 px · 日常分享')
screenshot('preview-final.png')
log=adb('logcat','-d','-v','brief','AndroidRuntime:E','*:S')
check('FATAL EXCEPTION' not in log,'no Android runtime crash')
(PROJECT/'dist/device-test-results.json').write_text(json.dumps({'device':'Android 15 / API 35 emulator, 1080x1920, 420dpi','checks':checks},ensure_ascii=False,indent=2),encoding='utf-8')
print('DEVICE SMOKE TEST PASSED:',len(checks),'checks',flush=True)
