"""Validate completed instrumentation logs, including singular AndroidJUnitRunner results."""
import argparse
from pathlib import Path
import re
import statistics

parser = argparse.ArgumentParser()
parser.add_argument('--results', type=Path, default=Path('app/build/rc-results'))
parser.add_argument('--runs', type=int, default=1)
parser.add_argument('--five-gib', action='store_true')
parser.add_argument('--ui', action='store_true')
args = parser.parse_args()
groups = {'core': 7, 'regression': 24, 'theme': 1, 'compact': 2, 'tablet': 2}
for name in ('rcTenRestores', 'rcArchive', 'rcTextImport', 'largeImportWithLockAndStagedPhotos', 'multiYearExportAfterLock'):
    groups[name] = 1
for index in range(1, args.runs + 1):
    groups[f'backup-{index}'] = 1
if args.five_gib:
    groups['fiveGiB'] = 1
if args.ui:
    groups.update(firstRunTransfer=1, englishFirstRunTransfer=1, resumeImportAfterPickerLock=1)
failed = []
passed = 0
for name, count in groups.items():
    path = args.results / (name + '.log')
    data = path.read_text() if path.is_file() else ''
    results = re.findall(r'^OK \((\d+) tests?\)$', data, re.M)
    if results == [str(count)] and not re.search(r'^dev\.mydiary\.\w+:[.]*[IS]|FAILURES!!!|INSTRUMENTATION_FAILED', data, re.M):
        passed += count
    else:
        failed.append(name)
print('Passed checks including repeats:', passed)
timings = args.results / 'timings.log'
if timings.exists():
    rows = re.findall(r'bytes=(\d+) sealMs=(\d+) restoreMs=(\d+)', timings.read_text())
    sample = [(int(a), int(b)) for size, a, b in rows if 512 * 2**20 < int(size) < 600 * 2**20]
    if args.runs > 0 and len(sample) >= args.runs:
        print('Median seal/restore ms:', *(statistics.median(series) for series in zip(*sample[-args.runs:])))
if failed:
    raise SystemExit('Missing or unsuccessful suites: ' + ', '.join(failed))
