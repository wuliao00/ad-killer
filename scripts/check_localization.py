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
                       'safety_body':('10','750'), 'privacy_body':('INTERNET','VPN','60','100','4 MiB','500','Private DNS','Shizuku')}.items():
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
assert 'and locales_ok' in workflow and 'len(logs) == 7' in workflow
print('PASS: isolated locale configuration, three-way extracted-resource/format parity, localized preview; whole-app coverage still incomplete')
