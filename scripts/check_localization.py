#!/usr/bin/env python3
"""Resource/source boundary checks, not proof of translation quality or complete app coverage."""
from pathlib import Path
from xml.etree import ElementTree as ET
import re
import json
base=Path('app/src/main/java/io/github/adkiller/ui')
for file in ('AppLanguage.java','LocalizedActivity.java'):
    source=(base/file).read_text()
    for forbidden in ('Store(', 'EngineHostService.', 'AdAccessibilityService.', 'setMaster(', 'requestPermission(', 'Locale.setDefault', 'updateConfiguration(', 'getIntent('):
        assert forbidden not in source,forbidden
app=(base/'AppLanguage.java').read_text()
assert 'VERSION.SDK_INT>=33' in app and 'setApplicationLocales' in app and 'createConfigurationContext' in app
for file in ('MainActivity','LearningActivity','PrivateDnsActivity','ControlActivity','ExitAdActivity'):
    assert f'{file} extends LocalizedActivity' in (base/(file+'.java')).read_text()
resources=[]
for folder in ('values','values-en','values-ja'):
    items={}
    for file in Path('app/src/main/res',folder).glob('*.xml'):
        for node in ET.parse(file).getroot():
            if node.tag=='string' and node.get('translatable')!='false':items[node.get('name')]=node.text or ''
    resources.append(items)
# Default resources are not an explicit Chinese match when Android negotiates an app locale
# against the English device fallback. Keep a script-qualified Chinese bucket, including DNS.
chinese={node.get('name'):node.text or '' for node in ET.parse('app/src/main/res/values-b+zh+Hans/strings.xml').getroot() if node.tag=='string'}
assert chinese==resources[0],'Explicit Simplified Chinese resources must track defaults exactly'
assert resources[0].keys()==resources[1].keys()==resources[2].keys(),'All extracted strings must have three translations'
for key,text in resources[0].items():
    formats=sorted(re.findall(r'%\d+\$[\d.]*[sdf]',text))
    for values in resources[1:]:assert formats==sorted(re.findall(r'%\d+\$[\d.]*[sdf]',values[key])),key
# Safety disclosures must remain complete resources, not selectively omitted per language.
for items in resources:
    for key in ('consent_body','safety_body','privacy_body'):
        assert len(items[key])>200,key
    for key,tokens in {'consent_body':('10','32','60','100','150/600/1500'),
                       'safety_body':('10','750'), 'privacy_body':('INTERNET','VPN','60','100','4 MiB','2000','Private DNS','Shizuku')}.items():
        for token in tokens:assert token in items[key],(key,token)
main=(base/'MainActivity.java').read_text()
assert 'store.consent(); next.run();' in main
assert 'consent_decline), (d, w) -> { store.setMaster(false); render(); }' in main
# All display literals in these bounded primary-page/editor methods now live in resources.
pages=main[main.index('    private void applicationPage()'):main.index('    private String shizukuStatus()')]
assert not any(re.search('[\u4e00-\u9fff]',literal) for literal in re.findall(r'"(?:\\.|[^"\\])*"',pages)),'Hardcoded primary-page Chinese display text'
assert '当前界面仅简体中文' not in main,'Obsolete language-switch disclosure'
assert 'store.engineStatus("已选择特权引擎 · 尚未开启")' in main,'Do not translate persisted engine status protocols'
heading=main[main.index('    private void heading('):main.index('    private void section(')]
assert 'text(title, 28' in heading and 'text(subtitle, 14' in heading,'Render localized heading arguments, not hidden page-dependent Chinese labels'
assert not re.search('[\u4e00-\u9fff]',heading)
# The only remaining Chinese literals are persisted diagnostics, internal non-echoed errors,
# native language names and an intentionally untranslated selector example. No user display text.
allowed={"已暂停 · 请手动开启特权后台服务","已选择特权引擎 · 尚未开启","无法写入文件","无法读取文件",
         "文件超过 4 MiB（净启备份受本地容量限制） 限制","简体中文","日本語","@TextView[text='跳过'] < FrameLayout"}
literals={json.loads(literal) for literal in re.findall(r'"(?:\\.|[^"\\])*"',main)}
assert {literal for literal in literals if re.search('[\u4e00-\u9fff]',literal)}==allowed,'New unlocalized MainActivity display literal'
for values in resources:
    assert 'https://gkd-subscription-667.pages.dev/gkd.json5' in values['subscription_notice']
    for token in ('io.github.adkiller/.ui.ControlActivity','io.github.adkiller.action.PAUSE','io.github.adkiller.action.OPEN'):
        assert token in values['tools_external_body']
    for key,tokens in {'video_limits':('750','10','YouTube','skip_ad_button'),
                       'learning_capture_notice':('14','15','60','Shizuku'),
                       'import_report_limits':('GKD','RE2/J','matches/anyMatches')}.items():
        for token in tokens:assert token in values[key],(key,token)
assert 'getString(R.string.apps_description,app.label,status)' in main
assert 'getString(R.string.rules_count,c.rules.size())' in main
assert 'catch (Rule.ValidationException invalid)' in main
probe=Path('app/src/androidTest/java/io/github/adkiller/LocaleProbe.java').read_text()
for test in ('exercisePages(test,main,store)','exercisePackageChoices(test,main,store)','exerciseRuleEditor(test,main,store)','exerciseSettingsPanels(test,main,store)','exerciseToolPanels(test,main)','exerciseImportConfirmations(test,main,store)','exerciseNotificationUi(test,main)'):
    assert test in probe,test
assert 'getSystemLocales()' in probe and 'dialog.cancel()' in probe and 'exerciseConsent(test,main,store)' in probe
for file in ('LearningActivity.java','LearningPreviewView.java'):
    assert not re.search(r'"[^"\n]*[\u4e00-\u9fff][^"\n]*"',(base/file).read_text()),file
notifications=(base/'NotificationUi.java').read_text()
for forbidden in ('startActivity(', 'startService(', 'startForeground(', '.notify(', '.send(', 'setMaster(', 'requestPermission(', 'bindService('):
    assert forbidden not in notifications,forbidden
assert 'new Intent(owner,PauseReceiver.class)' in notifications and 'new Intent(owner,MainActivity.class)' in notifications
assert 'PendingIntent.FLAG_IMMUTABLE' in notifications and 'if(manualExit)' in notifications
assert 'ExitAdActivity.pending(owner)' in notifications and 'AppLanguage.wrap(context)' in notifications
assert 'NotificationUi.ordinary(this,config.manualExit)' in Path('app/src/main/java/io/github/adkiller/service/AdAccessibilityService.java').read_text()
assert 'NotificationUi.privileged(this,status,store.load().manualExit)' in Path('app/src/main/java/io/github/adkiller/service/EngineHostService.java').read_text()
workflow=Path('.github/workflows/android.yml').read_text()
assert 'python3 scripts/ui_diagnostics.py' in workflow
reporter=Path('scripts/ui_diagnostics.py').read_text()
assert 'and locales_ok' in reporter and 'len(logs) == 7' in reporter
print('PASS: isolated locale configuration, three-way extracted-resource/format parity, localized preview; whole-app coverage still incomplete')

# Display-only status/history adapters cannot be used by execution or permission gates.
engine=Path('app/src/main/java/io/github/adkiller/core/EngineStatus.java').read_text()
known=set(re.findall(r'^    [A-Z_]+\(("[^"\n]*")\)',engine,re.M))
known={json.loads(value) for value in known}
state_sources=[Path('app/src/main/java/io/github/adkiller')/file for file in
               ('service/EngineHostService.java','privileged/PrivilegedEngineService.java','ui/MainActivity.java')]
for file in state_sources:
    for raw in re.findall(r'(?:engineStatus|onState|fail|notification)\(("[^"\n]*")\)',file.read_text()):
        assert json.loads(raw) in known,(file,raw)
assert '"尚未启动"' in engine
for file in ('EngineStatusUi.java','HistoryUi.java'):
    source=(base/file).read_text()
    for forbidden in ('Store(', '.edit(', 'setMaster(', 'startService(', 'startForeground(', 'bindService(',
                      'requestPermission(', '.send(', 'performAction(', 'dispatchGesture(', 'Locale.getDefault('):
        assert forbidden not in source,(file,forbidden)
for folder in ('service','privileged'):
    for file in Path('app/src/main/java/io/github/adkiller',folder).glob('*.java'):
        assert 'EngineStatus.forDisplay' not in file.read_text() and 'HistoryLog' not in file.read_text(),file
assert 'HistoryUi.text(this,events)' in main
assert main.count('EngineStatusUi.text(this,store.engineStatus())')==2
assert 'EngineStatusUi.text(display,status)' in notifications
assert 'StatusHistoryProbe.run(test,main)' in probe
history=Path('app/src/main/java/io/github/adkiller/core/HistoryLog.java').read_text()
assert 'MAX_CHARS=65536,MAX_ENTRIES=100' in history and 'Json5.parseBounded(source,MAX_CHARS,8,2048)' in history
assert '"two-absence-v1".equals' in history and 'Outcome.UNKNOWN' in history
store=Path('app/src/main/java/io/github/adkiller/data/Store.java').read_text()
assert 'public io.github.adkiller.core.HistoryLog.Result events()' in store
assert '"目标消失已确认"' not in store
print('PASS: display-only status/history localization, complete emitted-status inventory, bounded read-only history (source checks only)')

metrics=(base/'ComponentPerformanceUi.java').read_text()
for forbidden in ('Store(', '.edit(', 'setMaster(', 'startService(', 'bindService(', 'requestPermission(', 'performAction(', 'Locale.getDefault(', 'LearningPerformance.clear('):
    assert forbidden not in metrics,forbidden
assert 'getConfiguration().getLocales().get(0)' in metrics and 'value==null?' in metrics
assert 'ComponentMetricsProbe.run(test,main)' in probe
assert 'this::componentPerformanceDialog' in main
assert 'ComponentPerformanceUi.text(this,io.github.adkiller.learning.LearningPerformance.components())' in main
for items in resources:
    assert all(key in items for key in ('component_metrics_notice','component_metrics_counts','component_metrics_summary'))
    for token in ('128','150ms','P50/P95','L3–L6'):assert token in items['component_metrics_notice'],token
print('PASS: localized manual-only component metrics, Activity-local numeric formatting, explicit clear separated from engines/config (source checks only)')

learning=(Path('app/src/main/java/io/github/adkiller/core/LearningStatus.java')).read_text()
known_learning={json.loads(value) for value in re.findall(r'^    [A-Z_]+\(("[^"\n]*")\)',learning,re.M)}
assert len(known_learning)==33
for file in ('learning/LearningCapture.java','service/AdAccessibilityService.java'):
    source=Path('app/src/main/java/io/github/adkiller',file).read_text()
    for value in re.findall(r'(?:status\s*=|outcome\s*=|cancel\(|fail\(token,)("[^"\n]*")(?=[;)])',source):
        assert json.loads(value) in known_learning,(file,value)
    assert 'LearningStatus.forDisplay' not in source and 'LearningStatusUi.' not in source,file
for name in ('LearningStatusUi.java','ServiceMessageUi.java'):
    source=(base/name).read_text()
    for forbidden in ('Store(', '.edit(', 'setMaster(', 'startService(', 'startActivity(', 'bindService(', 'requestPermission(',
                      '.show(', 'makeText(', '.send(', 'performAction(', 'dispatchGesture(', 'takeScreenshot', '.arm(', 'LearningBuffer.'):
        assert forbidden not in source,(name,forbidden)
assert 'LearningStatusUi.text(this,AdAccessibilityService.learningStatus())' in main
assert 'LearningStatusUi.text(this,AdAccessibilityService.armLearningCapture())' in main
assert 'toast(e.getMessage())' not in main
assert 'LearningStatusProbe.run(test,main)' in probe
assert 'ServiceMessageUi.backResult(service,done)' in Path('app/src/main/java/io/github/adkiller/service/AdAccessibilityService.java').read_text()
assert 'ServiceMessageUi.captureReady(service)' in Path('app/src/main/java/io/github/adkiller/learning/LearningCapture.java').read_text()
print('PASS: screenshot learning status and service messages localized only at display, raw control diagnostics retained, unknown text not echoed (source checks only)')

# Report localization is a read-only adapter; raw machine reports and import authority stay separate.
report=Path('app/src/main/java/io/github/adkiller/core/ImportReportDisplay.java').read_text()
report_ui=(base/'ImportReportUi.java').read_text()
producer=Path('app/src/main/java/io/github/adkiller/core/RuleImport.java').read_text()
known_report=set()
for literals in re.findall(r'^        [A-Z_]+\((.*?)\)',report,re.M|re.S):
    known_report.update(json.loads(value) for value in re.findall(r'"[^"\n]*"',literals))
assert len(known_report)==17  # 14 categories, the historical sharing alias, and 2 new action diagnostics (full-semantics opt-in).
# All currently emitted skip diagnostics, including both arms of the package filter, need labels.
emitted=set()
for call in re.findall(r'(?:r|report)\.skip\((.*?)\);',producer):
    emitted.update(json.loads(value) for value in re.findall(r'"[^"\n]*"',call))
legacy_report={'共享组含悬空/重复/多跳/重置差异/未实现条件或超预算，整组跳过'}
assert emitted==known_report-legacy_report,('Report reason inventory changed',emitted^(known_report-legacy_report))
assert 'Json5.parseBounded(source,MAX_CHARS,6,4096)' in report
assert 'rawReasons.length()>64 || rawPackages.length()>io.github.adkiller.data.Config.MAX_RULES' in report
assert 'total!=skipped' in report and 'merged>Integer.MAX_VALUE' in report
assert 'Collections.unmodifiableMap' in report and 'Character.FORMAT' in report
assert 'Reason.UNKNOWN' in report and 'State.UNREADABLE' in report
for source in (report,report_ui):
    for forbidden in ('Store(', '.edit(', 'setMaster(', 'startService(', 'startActivity(', 'requestPermission(',
                      'performAction(', 'dispatchGesture(', 'takeScreenshot', 'RuleImport.parse', 'SnapshotSelectors', '.show(', 'Html.fromHtml', 'Locale.getDefault('):
        assert forbidden not in source,forbidden
assert 'ImportReportUi.text(this,io.github.adkiller.core.ImportReportDisplay.read(summary))' in main
assert 'String.join("\\n",report.issues)' not in main
assert 'this::importReportDialog' in main
assert 'setOnClickListener(v->rawImportReportDialog(summary))' in main
assert 'raw.length()>io.github.adkiller.core.ImportReportDisplay.MAX_CHARS' in main
assert 'getString(R.string.report_raw_notice)+raw' in main
assert 'new Rule(UUID.randomUUID().toString(),rule.packageName,rule.label,rule.viewId,false,rule.textOnly,rule.gkd)' in main
assert 'ImportReportProbe.run(test,main)' in probe
for folder in ('service','privileged','learning','data'):
    for file in Path('app/src/main/java/io/github/adkiller',folder).glob('*.java'):
        assert 'ImportReportDisplay' not in file.read_text() and 'ImportReportUi' not in file.read_text(),file
for key in ('report_notice','report_counts','report_unreadable','report_reason_unknown','report_raw_notice','report_raw_too_large'):
    assert all(key in values for values in resources),key
print('PASS: localized bounded read-only import report, 14 categories/15 exact current+historical diagnostics + unknown, raw view separate from disabled-rule append (source checks only)')

# Scan summaries remain typed, detached diagnostics; localized labels never control work.
scan_ui=(base/'ScanPerformanceUi.java').read_text()
scan_window=Path('app/src/main/java/io/github/adkiller/core/PerformanceWindow.java').read_text()
assert 'public synchronized Snapshot snapshot()' in scan_window
assert 'return snapshot().json()' in scan_window
assert 'Collections.unmodifiableList(new ArrayList<>(paths))' in scan_window
assert 'count==0?null:' in scan_window
for forbidden in ('new Store', '.record(', '.clear(', 'SystemClock', 'System.nanoTime', 'performAction', 'Intent(', 'FileOutputStream', 'HttpURLConnection', 'io.github.adkiller.service.'):
    assert forbidden not in scan_ui,forbidden
for token in ('getIntegerInstance(context.getResources().getConfiguration().getLocales().get(0))',
              'getNumberInstance(context.getResources().getConfiguration().getLocales().get(0))',
              'R.string.scan_metrics_unavailable','R.string.scan_metrics_unknown','R.string.scan_metrics_not_measured'):
    assert token in scan_ui,token
for values in resources:
    for token in ('256','L1–L6','Binder','CPU','P50/P95','nearest-rank','Shizuku'):
        assert token in values['scan_metrics_notice'],token
for service in ('AdAccessibilityService','EngineHostService'):
    code=Path(f'app/src/main/java/io/github/adkiller/service/{service}.java').read_text()
    assert 'PerformanceWindow.Snapshot performanceSnapshot(){return performance.snapshot();}' in code
    assert 'performanceReport(){try{return performance.json().toString(2);}' in code
panel=main[main.index('    private AlertDialog scanPerformanceDialog()'):main.index('    private AlertDialog componentPerformanceDialog()')]
assert 'ScanPerformanceUi.text(this,AdAccessibilityService.performanceSnapshot(),' in panel
assert 'EngineHostService.performanceSnapshot()' in panel
for forbidden in ('performanceReport()', 'clearPerformance()', 'store.', 'setMaster', 'startService'):
    assert forbidden not in panel,forbidden
assert 'this::scanPerformanceDialog' in main and 'ScanMetricsProbe.run(test,main)' in probe
scan_probe=Path('app/src/androidTest/java/io/github/adkiller/ScanMetricsProbe.java').read_text()
for token in ('Lifetime counts confused with retained timings','Actual scan dialog not localized',
              'Viewing/cancelling scan statistics changed real engine windows','Viewing scan statistics changed DNS journal'):
    assert token in scan_probe,token
print('PASS: typed immutable scan summaries, localized independent engine windows, ring/lifetime disclosures and unknown timings, no diagnostic action authority (source checks only)')

for values in resources:
    assert 'pattern' in values['rules_version_name_hint']
assert 'R.string.rules_version_pattern_hint:R.string.rules_version_name_hint' in main
assert 'versionName.expression()' in Path('app/src/main/java/io/github/adkiller/core/GkdSpec.java').read_text()
assert 'original.gkd.description()' in main
assert 'public String expression(){return expression;}' in Path('app/src/main/java/io/github/adkiller/core/GkdSpec.java').read_text()
assert 'Missing localized version-name disclosure' in probe
assert 'Version-name detail changed source metadata' in probe
print('PASS: localized read-only v9 version-name limitations with untranslated exact source metadata (source checks only)')

for values in resources:
    for token in ('2147483647','100','versionCodes/excludeVersionCodes'):
        assert token in values['rules_version_code_hint'],token
assert 'getString(R.string.rules_version_code_hint)' in main
assert 'versionCode.expression()' in Path('app/src/main/java/io/github/adkiller/core/GkdSpec.java').read_text()
assert 'Missing localized modern version-code disclosure' in probe
assert 'Version-code detail changed original integer bounds' in probe
print('PASS: localized read-only v10 integer version-code limitations, raw bounds and source metadata retained (source checks only)')

for values in resources:
    for token in ('v11','RE2/J','256','100'):
        assert token in values['rules_version_pattern_hint']
assert 'pattern?R.string.rules_version_pattern_hint:R.string.rules_version_name_hint' in probe
print('PASS: v11 bounded pattern detail localized independently of historical exact v9; original patterns remain source data')

for values in resources:
    for token in ('v12','Activity','100','250'):
        assert token in values['rules_activity_prefix_hint']
assert 'getString(R.string.rules_activity_prefix_hint)' in main
assert 'Missing localized v12 Activity scope disclosure' in probe
assert 'Activity scope source metadata lost or translated' in probe
print('PASS: localized explicit v12 Activity prefix/override/unknown-event limitations, source metadata remains untranslated (source checks only)')

for values in resources:
    for token in ('v13','preKeys','32'):
        assert token in values['rules_prerequisites_hint']
assert 'getString(R.string.rules_prerequisites_hint)' in main
assert 'Missing localized v13 prerequisite disclosure' in probe
assert 'Prerequisite source metadata lost or translated' in probe
print('PASS: localized read-only v13 same-group last-acceptance and one-attempt/no-chain limitations, original dependency data retained (source checks only)')

# Human-readable diagnostics are detached display-only data; raw booleans, stored engine
# strings and OEM guesses must not turn into execution authority or permission requests.
diag=(base/'DeviceDiagnosticsUi.java').read_text()
reader=(base/'DeviceDiagnosticsReader.java').read_text()
model=Path('app/src/main/java/io/github/adkiller/core/DeviceDiagnostics.java').read_text()
for source in (diag,reader,model):
    for forbidden in ('Build.MODEL','Build.MANUFACTURER','Build.SERIAL','ANDROID_ID','getSerial(',
                      'setMaster(','.save(','.edit(','.apply(','.commit(','.record(','.clear(',
                      'startActivity(', 'startService(', 'startForegroundService(', 'requestPermission(',
                      'requestBack(', 'armSnapshot(', 'armLearningCapture(', 'bindUserService(',
                      'performAction(', 'dispatchGesture(', 'takeScreenshot(', 'FileOutputStream',
                      'HttpURLConnection','CookieManager','ClipboardManager','System.out','android.util.Log'):
        assert forbidden not in source,forbidden
for forbidden in ('getSystemService','Shizuku.','new Store(','SystemClock','System.nanoTime','EngineHostService.'):
    assert forbidden not in diag,forbidden
assert 'Flag.UNKNOWN' in reader and 'catch(RuntimeException unavailable)' in reader
assert 'getEnabledAccessibilityServiceList' in reader and 'Shizuku.pingBinder()' in reader
assert 'areNotificationsEnabled()' in reader and 'isIgnoringBatteryOptimizations' in reader and 'isDeviceLocked()' in reader
assert 'EngineHostService.started' in reader and 'EngineHostService.running' in reader
assert 'DeviceDiagnosticsReader.read(this)' in main and 'this::diagnosticsDialog' in main
assert 'tools_diagnostics_body' not in main and 'String.valueOf(accessibilityEnabled())' not in main
assert 'DeviceDiagnosticsProbe.run(test,main)' in probe
for file in Path('app/src/main/java/io/github/adkiller').rglob('*.java'):
    if file.parent.name in ('service','privileged','engine'):
        assert 'DeviceDiagnostics' not in file.read_text(),file
for values in resources:
    for key in ('device_diag_notice','device_diag_oem','device_diag_limits','device_diag_accessibility',
                'device_diag_host','device_diag_notifications','device_diag_battery'):
        assert len(values[key])>40,key
    for token in ('Android ID','Cookie','DNS','OEM','Shizuku'):
        assert token.lower() in values['device_diag_limits'].lower(),token
    assert '14+' in values['device_diag_capture_supported'] and '14+' in values['device_diag_capture_unsupported']
print('PASS: localized typed read-only device/OEM guidance, independent unknown observations, no identifiers/settings writes/engine or action authority (source checks only)')
