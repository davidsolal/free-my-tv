#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
python3 - "$work/WeatherUnitsTest.java" <<'PY'
import re, sys
from pathlib import Path
source = Path('app/src/io/freemytv/HomeData.java').read_text()
methods = re.findall(r'^    (?:private )?static (?:String|boolean) (?:degrees|widgetDegrees|fahrenheit)\([^\n]*\) \{\n.*?^    \}', source, re.M | re.S)
Path(sys.argv[1]).write_text('''import java.util.Locale;
class WeatherUnitsTest {
    static class Prefs {
        static String unit = "both";
        static String temperature() { return unit; }
    }
''' + '\n'.join(methods) + '''
    static void expect(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.US);
        expect("12°", degrees(12)); // Dual mode keeps forecasts in Celsius, even in the US.
        java.lang.reflect.Method widget = WeatherUnitsTest.class.getDeclaredMethod("widgetDegrees", double.class);
        expect("12C°/54F°", (String) widget.invoke(null, 12.0));
        expect("-10C°/14F°", (String) widget.invoke(null, -10.0));
        expect("0C°/32F°", (String) widget.invoke(null, 0.0));
        expect("—", (String) widget.invoke(null, Double.NaN));
        Prefs.unit = "F";
        expect("54°", (String) widget.invoke(null, 12.0));
        Prefs.unit = "C";
        expect("12°", (String) widget.invoke(null, 12.0));
        Prefs.unit = "auto";
        expect("54°", (String) widget.invoke(null, 12.0));
        System.out.println("Weather units: 8 assertions passed");
    }
}
''')
PY
"${JAVA_HOME:+$JAVA_HOME/bin/}java" "$work/WeatherUnitsTest.java"
python3 - <<'PY'
from pathlib import Path
source = Path('app/src/io/freemytv/DreamView.java').read_text()
assert source.count('HomeData.widgetDegrees(wx.temp)') == 2, 'Both screensaver layouts must use the dual-aware current temperature formatter'
assert 'HomeData.highLow(wx,' in source, 'The screensaver range must keep using the single-unit formatter'
print('Screensaver: both layouts use the dual-aware formatter')
PY
