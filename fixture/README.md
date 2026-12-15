# CI-only window fixture

A separate APK (`io.github.adkiller.fixture`), not a dependency of or packaged inside the user app.
No permissions, ad SDKs, accounts, real ads or private content. Its exported Activity is only a
controlled test window; the button increments a visible counter so tests can prove screenshot
learning did not click it. Intent booleans select an editable page or `FLAG_SECURE` window.

`UiSmokeInstrumentation`'s `capture` scenario first refuses non-emulators (`ro.kernel.qemu != 1`).
On a fresh CI emulator it enables the real accessibility service, verifies positive window capture,
exact target/image coordinates and zero clicks, and verifies editable/secure-window rejection.
It then disables the test service and clears the fixture selection. The following seven responsive
UI cases use a separate synthetic bitmap to exercise the private preview and disabled draft save.

Shell commands exist only in androidTest emulator setup. Main APK runtime does not execute them.
Real captured images are never exported to CI artifacts. UI screenshots cover the app's management
pages/dialogs with synthetic/local test data, not the private secure image preview.

Root GPL-3.0 license applies to these project-authored test sources.
