"""Run the plugin settings page and dialog logic against Android's JSON implementation."""
import sys

from java_source import java_block
from run_android_formatting import ROOT, between, run_instrumentation, source

PACKAGE = 'app.materialless.pluginsettingstest'


def generate(out):
    activity = source('app/exteraless/plugins/ui/PluginSettingsActivity.java')
    code = between(activity, 'private void clearRetiredRows()', '    @Override\n    public String getTitle()')
    code += between(activity, 'private static String rowTitle(', '    // ---------- нажатия')
    code += java_block(activity, 'private void showSelectorDialog(').replace('Activity activity =', 'Context activity =')
    code = code.replace('app.exteraless.plugins.JsonUtils.', 'JsonUtils.')
    helper = source('app/exteraless/plugins/JsonUtils.java')
    (out / 'JsonUtils.java').write_text(helper.replace('package app.exteraless.plugins;', f'package {PACKAGE};'), encoding='utf-8')
    test = ROOT / 'tests/android/PluginSettingsTest.java'
    (out / test.name).write_text(test.read_text(encoding='utf-8').replace('// METHODS', code), encoding='utf-8')


if __name__ == '__main__':
    run_instrumentation(sys.argv[1], PACKAGE, 'PluginSettingsTest', 'plugin settings', generate)
