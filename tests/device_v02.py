"""Runs the v0.2 flows through system UI and an independent sharing fixture app."""
from device_tools import *
from PIL import Image
import io,json
checks=[]
def check(ok,label):
    assert ok,label
    checks.append(label);print('PASS',label,flush=True)
    (PROJECT/'dist/v02-test-results.json').write_text(json.dumps(checks,ensure_ascii=False,indent=2),encoding='utf-8')
def export(mode):
    tap('导出图片');tap(mode);tap('生成并查看大小');time.sleep(.5)
    find('可以保存了')
    texts=[n.get('text','') for n in nodes()]
    details=next(t for t in texts if '字节' in t)
    size=int(re.search(r'（(\d+) 字节）',details).group(1))
    tap('查看实际效果');screenshot('v02-export-preview.png');tap('返回');find('可以保存了')
    tap('保存到相册');find('已保存到相册');tap('完成')
    name=adb('shell','ls','-t','/sdcard/Pictures/Pinhao').splitlines()[0]
    data=adb('exec-out','cat','/sdcard/Pictures/Pinhao/'+name,binary=True)
    check(len(data)==size,'displayed size equals saved bytes: '+mode)
    return Image.open(io.BytesIO(data)).convert('RGB'),data
def share(count,offset=0):
    adb('shell','am','start','-n','com.pinhao.fixture/.ShareActivity','--ei','count',count,'--ei','offset',offset)
    time.sleep(.5);find('已收集图片');tap('立即拼图')

adb('shell','am','start','-n','com.pinhao.app/.MainActivity')
tap('关于')
automatic=find('每天自动检查更新')
if automatic.get('checked')=='true':tap_node(automatic)
tap('完成')
tap('清空')
tap('纵向')
share(2)
check(find('照片 2') is not None,'external batch share received')
share(1,2)
check(find('照片 3') is not None,'second external share appends')
time.sleep(1)
screenshot('v02-main.png')
adb('shell','am','force-stop','com.pinhao.app');adb('shell','am','start','-n','com.pinhao.app/.MainActivity');time.sleep(.5)
check(find('照片 3') is not None,'draft survives process death without source URI grants')
tap('移除第 2 张','content-desc');check(find('照片 2') is not None,'single click deletes immediately')
tap('撤销');check(find('照片 3') is not None,'undo delete')
tap('重做');check(find('照片 2') is not None,'redo delete');tap('撤销')
tap('展开');find('折叠');screenshot('v02-expanded.png');tap('多选')
tap('选择第 1 张','content-desc');tap('选择第 3 张','content-desc')
check(find('已选 2 / 3') is not None,'non-contiguous multi selection')
# Collapse maintains the selected set, then move the selected group after the middle item.
tap('折叠');check(find('已选 2 / 3') is not None,'collapse preserves selection')
first=find('第 1 张照片，长按拖动','content-desc');target=find('第 2 张照片，长按拖动','content-desc')
a,b,c,d=map(int,re.findall(r'\d+',first.get('bounds')));x,y=(a+c)//2,(b+d)//2
a,b,c,d=map(int,re.findall(r'\d+',target.get('bounds')));tx,ty=c-8,(b+d)//2
adb('shell','input','touchscreen','motionevent','DOWN',x,y);time.sleep(.8)
adb('shell','input','touchscreen','motionevent','MOVE',tx,ty);time.sleep(.3)
adb('shell','input','touchscreen','motionevent','UP',tx,ty);time.sleep(.3)
check(find('已选 2 / 3') is not None,'group drag retains selection')
tap('删除所选');check(find('已选 0 / 1') is not None,'batch delete')
tap('撤销');check(find('已选 2 / 3') is not None,'batch undo restores selection and photos')
tap('完成')
image,png=export('无损保存 · PNG')
check(image.size==(1080,3960),'PNG output dimensions preserve EXIF orientation')
# Group movement results in green, blue, then warm.
pixel=image.getpixel((540,100))
check(max(abs(a-b) for a,b in zip(pixel,(211,221,188)))<12,'group drag preserves group order in actual export')
smart,smart_bytes=export('智能压缩 · 尽量保持观感')
check(len(smart_bytes)<=len(png),'smart chooses smaller candidate conservatively')
small,small_bytes=export('省空间 · JPG')
check(small.size==image.size,'space-saving keeps selected output dimensions')
tap('横向');horizontal,_=export('省空间 · JPG')
check(horizontal.size==(1080,381),'horizontal layout regression')
tap('网格');grid,_=export('无损保存 · PNG')
check(grid.size==(1080,1080),'grid layout regression')
tap('清空');check(find('照片 0') is not None,'clear immediately')
tap('撤销');check(find('照片 3') is not None,'undo clear')
share(1,0);check(find('照片 4') is not None,'duplicate shared image retained')
adb('shell','am','start','-n','com.pinhao.fixture/.ShareActivity','--ez','text','true');find('未收到图片');tap('知道了')
check(find('照片 4') is not None,'link-only share preserves current draft')
tap('关于');tap('MIT 许可证');find('MIT License');tap('知道了');tap('检查更新');time.sleep(3)
screenshot('v02-update-check.png')
current=nodes();texts=' '.join(n.get('text','') for n in current)
check('已是最新版本' in texts or '检查更新失败' in texts or '发现新版本' in texts,'updater handles release response or network failure')
if '已是最新版本' in texts or '检查更新失败' in texts:tap('知道了')
elif '发现新版本' in texts:tap('稍后')
adb('shell','input','keyevent','4')
check('Process: com.pinhao.app,' not in adb('logcat','-d','-v','brief','AndroidRuntime:E','*:S'),'no app runtime crash')
(PROJECT/'dist/v02-test-results.json').write_text(json.dumps(checks,ensure_ascii=False,indent=2),encoding='utf-8')
print('DEVICE CHECKS PASSED:',len(checks),flush=True)
