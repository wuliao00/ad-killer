#!/usr/bin/env python3
"""Source invariants, not a substitute for the real-tree instrumentation probe."""
from pathlib import Path
from xml.etree import ElementTree as ET
base = Path('app/src/main/java/io/github/adkiller')
ns = '{http://schemas.android.com/apk/res/android}'
xml = ET.parse('app/src/main/res/xml/accessibility_service.xml').getroot()
assert set(xml.get(ns+'accessibilityEventTypes').split('|')) == {'typeWindowStateChanged', 'typeWindowsChanged'}
assert xml.get(ns+'notificationTimeout') == '150'
for relative in ['service/AdAccessibilityService.java', 'privileged/PrivilegedEngineService.java']:
    source = (base / relative).read_text()
    assert 'TYPE_WINDOW_CONTENT_CHANGED' not in source, relative
    assert 'TYPE_WINDOWS_CHANGED' in source and 'FLAG_RETRIEVE_INTERACTIVE_WINDOWS' in source, relative
    assert 'FLAG_INCLUDE_NOT_IMPORTANT_VIEWS' not in source, relative
    assert 'SDK_INT>=28 ? event.getWindowChanges()' in source, relative
    assert 'getWindowId()' in source and 'getWindowChanges()' in source, relative
engine = (base / 'service/NodeEngine.java').read_text()
for forbidden in ['dispatchGesture(', 'takeScreenshot(', 'FileOutputStream', 'HttpURLConnection']:
    assert forbidden not in engine, forbidden
assert 'findAccessibilityNodeInfosByViewId' in engine and 'findAccessibilityNodeInfosByText' in engine
assert 'safeLineage(node,root,pkg)' in engine
assert 'memos.remember(memo)' in engine and 'confirmed && memo!=null' in engine
assert 'nodeRule(node, pkg, latest,tier)' in engine and 'environment.mayClick(pkg, latest)' in engine
print('PASS: window-only subscriptions, 150ms debounce, bounded node-query cascade, no coordinate/screenshot fallback (source checks only)')
