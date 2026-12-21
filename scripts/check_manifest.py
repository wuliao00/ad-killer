#!/usr/bin/env python3
"""Check source or AGP's merged manifest for privacy-critical regressions."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ANDROID = "{http://schemas.android.com/apk/res/android}"
path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("app/src/main/AndroidManifest.xml")
root = ET.parse(path).getroot()
permissions = {p.get(ANDROID + "name") for p in root.findall("uses-permission")}
forbidden = {
    "android.permission.INTERNET",
    "android.permission.WAKE_LOCK",
    "android.permission.QUERY_ALL_PACKAGES",
    "android.permission.SYSTEM_ALERT_WINDOW",
    "android.permission.PACKAGE_USAGE_STATS",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.MANAGE_EXTERNAL_STORAGE",
    "android.permission.REQUEST_INSTALL_PACKAGES",
}
assert not permissions & forbidden, f"Forbidden permissions: {permissions & forbidden}"
# Auto-start (boot) is an explicit keep-alive requirement. It is allowed ONLY through a private,
# non-exported BOOT_COMPLETED receiver (the receivers assertion below already forbids exported ones),
# so no external actor can trigger a background start. Wake locks remain forbidden.
app = root.find("application")
assert app is not None
assert app.get(ANDROID + "allowBackup") == "false", "Cloud backup must be disabled"
assert app.get(ANDROID + "usesCleartextTraffic") == "false", "Cleartext traffic must be disabled"
assert not any(s.get(ANDROID + "permission") == "android.permission.BIND_VPN_SERVICE" for s in app.findall("service")), "No VPN service allowed"
services = [s for s in app.findall("service") if s.get(ANDROID + "name", "").endswith("AdAccessibilityService")]
assert len(services) == 1
assert services[0].get(ANDROID + "permission") == "android.permission.BIND_ACCESSIBILITY_SERVICE"
for service in app.findall("service"):
    if service.get(ANDROID + "exported") == "true":
        assert service.get(ANDROID + "permission"), "Exported services must require a system permission"
hosts = [s for s in app.findall("service") if s.get(ANDROID + "name", "").endswith("EngineHostService")]
assert len(hosts) == 1 and hosts[0].get(ANDROID + "exported") == "false"
assert hosts[0].get(ANDROID + "foregroundServiceType") == "specialUse"
assert "android.permission.FOREGROUND_SERVICE_SPECIAL_USE" in permissions
activities = {a.get(ANDROID + "name"): a for a in app.findall("activity")}
control = next(a for name, a in activities.items() if name.endswith("ControlActivity"))
assert control.get(ANDROID + "exported") == "true"
actions = {a.get(ANDROID + "name") for a in control.findall("intent-filter/action")}
assert actions == {"io.github.adkiller.action.PAUSE", "io.github.adkiller.action.OPEN"}
assert not control.findall("intent-filter/data"), "No public control URI parser"
exit_activity = next(a for name, a in activities.items() if name.endswith("ExitAdActivity"))
assert exit_activity.get(ANDROID + "exported") == "false", "Reward BACK must remain private"
learning_activity = next(a for name, a in activities.items() if name.endswith("LearningActivity"))
assert learning_activity.get(ANDROID + "exported") == "false", "Screenshot preview must remain private"
dns_activity = next(a for name, a in activities.items() if name.endswith("PrivateDnsActivity"))
assert dns_activity.get(ANDROID + "exported") == "false", "DNS settings surface must remain private"
assert "android.permission.WRITE_SECURE_SETTINGS" not in permissions, "No ordinary-UID global settings authority"
receivers = app.findall("receiver")
assert all(r.get(ANDROID + "exported") == "false" for r in receivers), "No public control receiver"
if "android.permission.RECEIVE_BOOT_COMPLETED" in permissions:
    boot_actions = {a.get(ANDROID + "name") for r in receivers for a in r.findall("intent-filter/action")}
    assert "android.intent.action.BOOT_COMPLETED" in boot_actions, \
        "Boot permission requires a private BOOT_COMPLETED receiver"
    assert all(r.get(ANDROID + "exported") == "false" for r in receivers
               if "android.intent.action.BOOT_COMPLETED" in {a.get(ANDROID + "name") for a in r.findall("intent-filter/action")}), \
        "Boot receiver must be private"
xml = ET.parse("app/src/main/res/xml/accessibility_service.xml").getroot()
# Declared capability only: centre gestures are dispatched solely behind Config.fullSemantics (check_full_semantics.py).
assert xml.get(ANDROID + "canPerformGestures") == "true", "Gesture capability must be declared for the opt-in centre gestures"
assert xml.get(ANDROID + "canTakeScreenshot") == "true", "Explicit opt-in window learning capability"
assert "flagRequestTouchExplorationMode" not in xml.get(ANDROID + "accessibilityFlags", "")
for resource in Path("app/src/main/res").rglob("*.xml"):
    ET.parse(resource)
print(f"PASS: privacy manifest invariants and XML resources ({path})")
