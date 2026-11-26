"""Run after device_smoke.py: verify gesture reorder and opening the Android share sheet."""
from device_tools import *
from PIL import Image
import io, json

def center(node):
    a,b,c,d=map(int,re.findall(r'\d+',node.get('bounds')))
    return (a+c)//2,(b+d)//2

first=center(find('第 1 张照片，点击调整顺序或移除，长按拖动','content-desc'))
second=center(find('第 2 张照片，点击调整顺序或移除，长按拖动','content-desc'))
adb('shell','input','touchscreen','motionevent','DOWN',*first)
time.sleep(.85)
adb('shell','input','touchscreen','motionevent','MOVE',(first[0]+second[0])//2,first[1])
adb('shell','input','touchscreen','motionevent','MOVE',*second)
time.sleep(.2)
adb('shell','input','touchscreen','motionevent','UP',*second)
time.sleep(.5)
tap('导出图片');tap('PNG · 无损');tap('保存到相册');time.sleep(.5)
find('已保存到相册')
filename=adb('shell','ls','-t','/sdcard/Pictures/Pinhao').splitlines()[0]
image=Image.open(io.BytesIO(adb('exec-out','cat','/sdcard/Pictures/Pinhao/'+filename,binary=True))).convert('RGB')
color=image.getpixel((540,100))
assert max(abs(a-b) for a,b in zip(color,(178,207,224)))<12, ('Drag reorder failed',color)
print('PASS long-press gesture reorders photos in actual PNG export',flush=True)
tap('分享');time.sleep(.5)
activity_state=adb('shell','dumpsys','activity','activities')
foreground='\n'.join(line for line in activity_state.splitlines() if 'topResumedActivity' in line or 'mResumedActivity' in line)
assert 'ChooserActivity' in foreground or 'ResolverActivity' in foreground, ('Share chooser did not open',foreground)
screenshot('preview-share.png')
adb('shell','input','keyevent','4');time.sleep(.3)
find('照片  2')
print('PASS native share sheet opens and returns to editor without sending anything',flush=True)
screenshot('preview-final.png')
report=PROJECT/'dist/device-test-results.json'
data=json.loads(report.read_text(encoding='utf-8'))
data['checks'] += ['long-press gesture reorders actual exported photos','native share sheet opens and returns to editor']
report.write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf-8')
