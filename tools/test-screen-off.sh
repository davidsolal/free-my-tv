#!/usr/bin/env bash
# The blue remote button (KEY_XIAOMI_BLUE, read from the key filter on a MiTV-MOOQ1) turns the screen off
# through the TV's own ADB, as the sleep timer does. Source-level checks; the TV itself is the end-to-end test.
set -euo pipefail
cd "$(dirname "$0")/.."
python3 - <<'PY'
from pathlib import Path

prefs = Path('app/src/io/freemytv/Prefs.java').read_text()
keys = Path('app/src/io/freemytv/RemoteKeys.java').read_text()
manifest = Path('app/AndroidManifest.xml').read_text()
settings = Path('app/src/io/freemytv/SettingsActivity.java').read_text()
service = Path('app/src/io/freemytv/RemoteKeyService.java').read_text()

def check(ok, what):
    if not ok:
        raise SystemExit('Screen off: ' + what)
    print('Screen off:', what)

check('static final int KEY_XIAOMI_BLUE = KeyEvent.KEYCODE_PROG_BLUE;' in prefs,
      'the blue button is KEYCODE_PROG_BLUE (read as 186 on this TV)')
xiaomi = prefs.split(': RemoteKeys.XIAOMI ? new int[]')[1].split('}')[0]
check('KEY_XIAOMI_BLUE' in xiaomi, 'the blue button has a Remote Buttons row')
check(': RemoteKeys.XIAOMI' in prefs.split('defaultApp(int keyCode)')[1].split('RemoteKeys.XIAOMI_AFKR0')[0]
      or 'RemoteKeys.XIAOMI) {' in prefs, 'the Xiaomi branch in defaultApp exists')
check('KEY_XIAOMI_BLUE && android.os.Build.MODEL.equals("MiTV-MOOQ1") ? SCREEN_OFF' in prefs,
      'the blue button defaults to Screen Off on the MiTV-MOOQ1 only')
check('pkg.equals(Prefs.SCREEN_OFF)' in keys and 'ScreenOffKey.class' in keys,
      'the key service broadcasts to ScreenOffKey')
saver = Path('app/src/io/freemytv/Screensaver.java').read_text()
off = Path('app/src/io/freemytv/ScreenOffKey.java').read_text()
check('blackNext' in saver and 'blackNext = false' in saver,
      'the screensaver reads and clears the black flag')
check('Somnambulator' in off and 'input keyevent' not in off,
      'the screen off starts the dream, not standby (Spotify keeps playing)')
check('blackNext = false' in off and 'restoreBrightness = -1' in off,
      'a failed connection leaves no stale black flag')
check('screen_brightness 0' in off and 'restoreBrightness = restore == 0 ? 102 : restore' in off,
      'the blue button sets brightness 0 and stashes what it was (0 leftovers go to 102)')
check(saver.count('restoreBrightness();') == 2,
      'the dream puts the brightness back on both exit paths')
check('if (pkg.isEmpty()) return false;' in keys, 'an unassigned key is still left to the TV')
check('.SleepKey' in manifest and '.ScreenOffKey' in manifest and manifest.count(':home') >= 2,
      'the manifest declares ScreenOffKey in :home, not exported')
check('android:exported="false"' in manifest.split('.ScreenOffKey')[1][:120], 'ScreenOffKey is not exported')
check('Ui.tr("Blue button")' in settings and 'Ui.tr("Screen Off")' in settings,
      'Remote Buttons shows the row and the picker offers Screen Off')
labels = settings.split('if (RemoteKeys.XIAOMI) return new String[]')[1].split('};')[0]
check(len(labels.split('Ui.tr(')) - 1 == len(xiaomi.split(',')), 'the row labels match Prefs.KEYS')
check('DEBUG-PROBE' not in service, 'the key probe is gone')
print('Screen off: 9 assertions passed')
PY
