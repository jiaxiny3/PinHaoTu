"""ADB helpers for this project's isolated emulator; no personal phone is selected."""
from pathlib import Path
import subprocess, re, time, sys, xml.etree.ElementTree as ET
sys.stdout.reconfigure(encoding='utf-8')

PROJECT = Path(__file__).resolve().parents[1]
ADB = PROJECT.parent / '.tooling/platform-tools/platform-tools/adb.exe'
SERIAL = 'emulator-5580'

def adb(*args, binary=False):
    result = subprocess.run([str(ADB), '-s', SERIAL, *map(str,args)], capture_output=True, timeout=60)
    if result.returncode:
        raise RuntimeError(result.stderr.decode('utf-8','replace'))
    return result.stdout if binary else result.stdout.decode('utf-8','replace')

def nodes():
    adb('shell','uiautomator','dump','/sdcard/pinhao-ui.xml')
    return list(ET.fromstring(adb('shell','cat','/sdcard/pinhao-ui.xml')).iter('node'))

def find(label, attribute='text', contains=False):
    for node in nodes():
        value=node.get(attribute,'')
        if (label in value if contains else label==value):
            return node
    raise AssertionError('UI element missing: '+label)

def tap_node(node, long=False):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    x,y=(x1+x2)//2,(y1+y2)//2
    if long: adb('shell','input','swipe',x,y,x,y,700)
    else: adb('shell','input','tap',x,y)
    time.sleep(.3)

def tap(label, attribute='text', contains=False, long=False):
    tap_node(find(label,attribute,contains),long)

def scroll_find(label):
    for attempt in range(5):
        current=nodes()
        for n in current:
            if n.get('text')==label:return n
        scroll=next(n for n in current if n.get('class')=='android.widget.ScrollView')
        x1,y1,x2,y2=map(int,re.findall(r'\d+',scroll.get('bounds')))
        adb('shell','input','swipe',x2-30,int(y1+(y2-y1)*.85),x2-30,int(y1+(y2-y1)*.15),450)
        time.sleep(.25)
    raise AssertionError('Element not found after scrolling: '+label)

def dump_summary():
    for n in nodes():
        if n.get('text') or n.get('content-desc'):
            print(n.get('text'), '|', n.get('content-desc'), '|', n.get('bounds'))

def screenshot(name):
    path=PROJECT/'dist'/name
    path.write_bytes(adb('exec-out','screencap','-p',binary=True))
    return path

if __name__=='__main__': dump_summary()
