"""Check every generated resource and every animated-vector binding."""
import subprocess
import sys
import tempfile
from pathlib import Path
from xml.etree import ElementTree as xml

root = Path(__file__).resolve().parents[1]
res = Path('app/src/main/res')
android = '{http://schemas.android.com/apk/res/android}'
with tempfile.TemporaryDirectory() as scratch:
    base = Path(scratch)
    for folder in ('drawable', 'mipmap-anydpi-v26', 'mipmap-anydpi-v33'):
        (base / res / folder).mkdir(parents=True)
    script = base / 'tools/artwork.py'
    script.parent.mkdir()
    script.write_bytes((root / 'tools/artwork.py').read_bytes())
    subprocess.run([sys.executable, str(script)], check=True)
    files = list((base / res).rglob('*.xml'))
    assert len(files) == 30
    for file in files:
        assert file.read_bytes() == (root / file.relative_to(base)).read_bytes(), file
        node = xml.parse(file).getroot()
        if node.tag == 'animated-vector':
            key = node.get(android + 'drawable').split('/')[1]
            assert key == file.stem.replace('live_', 'landscape_')
            scene = xml.parse(file.with_name(key + '.xml'))
            groups = [g.get(android + 'name') for g in scene.iter('group')]
            assert node.findall('target')
            for target in node.findall('target'):
                assert groups.count(target.get(android + 'name')) == 1
                animator = target.find('.//objectAnimator')
                assert animator.get(android + 'propertyName') in ('translateX','translateY','rotation')
        elif node.tag == 'adaptive-icon':
            for layer in node:
                key = layer.get(android + 'drawable').split('/')[1]
                assert (base / res / 'drawable' / (key + '.xml')).exists()
        else:
            assert node.tag == 'vector' and node.findall('.//path')
print('All 30 resource files reproduced. Animation targets and launcher layers verified.')
