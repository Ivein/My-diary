"""Read a synthetic entry periodically on the dedicated, pre-seeded DiaryRC emulator."""
import argparse
import datetime
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET


PACKAGE = 'dev.mydiary.fdroid'


def adb(*args):
    return subprocess.check_output(['adb', *args], timeout=60, text=True).strip()


def check_device():
    if not re.fullmatch(r'emulator-\d+', os.environ.get('ANDROID_SERIAL', '')):
        raise RuntimeError('Select a disposable emulator')
    if adb('emu', 'avd', 'name').splitlines()[0] != 'DiaryRC':
        raise RuntimeError('Wrong emulator')


def find(label):
    for _ in range(4):
        try:
            xml = adb('shell', 'uiautomator dump /data/local/tmp/rc-soak.xml >/dev/null && cat /data/local/tmp/rc-soak.xml')
            for node in ET.fromstring(xml).iter('node'):
                if node.get('package') != PACKAGE or label not in (node.get('text'), node.get('content-desc')):
                    continue
                x, y, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
                return str((x + right) // 2), str((y + bottom) // 2)
        except (ET.ParseError, subprocess.CalledProcessError):
            pass
        time.sleep(1)
    raise RuntimeError('Missing synthetic control: ' + label)


def tap(label):
    x, y = find(label)
    if PACKAGE not in adb('shell', 'dumpsys window | grep mCurrentFocus'):
        raise RuntimeError('Unexpected foreground activity')
    adb('shell', 'input', 'tap', x, y)
    time.sleep(1)


def run(hours):
    check_device()
    pid = adb('shell', 'pidof', PACKAGE)
    started = time.monotonic()
    tick = 0
    while True:
        check_device()
        if pid != adb('shell', 'pidof', PACKAGE):
            raise RuntimeError('Diary restarted')
        tap('UpgradeTest')
        find('KeepThisEntry')
        tap('Назад')
        find('Меню')
        mem = adb('shell', 'dumpsys', 'meminfo', PACKAGE)
        pss = re.search(r'TOTAL PSS:\s*(\d+)', mem)
        elapsed = time.monotonic() - started
        print(datetime.datetime.now(datetime.timezone.utc).isoformat(), 'round', tick + 1,
              'seconds', int(elapsed), 'pssKiB', pss[1] if pss else '?', flush=True)
        if elapsed >= hours * 3600:
            print('PASS', flush=True)
            return
        tick += 1
        time.sleep(max(0, min(tick * 900, hours * 3600) - elapsed))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--hours', type=int, default=24, choices=range(25))
    run(parser.parse_args().hours)
