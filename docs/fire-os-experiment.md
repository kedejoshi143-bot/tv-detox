# Fire OS 6 experimental Home-screen edition

This branch is an **independent, reversible experiment**, not a supported stock-Home replacement.

## Target and evidence (24 December 2026)

- Test device: AmazonBasics AB32E10SS, Fire OS 6.7.1.1, Android 7.1.2 / API 25.
- Stock Home activity: `com.amazon.tv.launcher/.ui.HomeActivity_vNext`, priority 950.
- ADB `cmd package set-home-activity` returned `Success` but the resolved HOME activity remained Amazon's.
- The upstream TV Detox v1.5.7 was launched manually and its app tiles, HDMI tiles and DPAD navigation worked. Pressing Home after YouTube returned to Amazon.
- The original upstream `HomeButton` accessibility implementation filters **only Google TV Home**. This edition also watches the **exact Amazon HOME activity** observed on this device; there is no broad window scraping or key interception.

## Guardrails

1. **Never execute `install.sh`, `undo.sh` or bulk `pm disable` against this Fire TV**. These scripts were written for other Android TV systems and can modify stock launchers.
2. Do not disable/uninstall `com.amazon.tv.launcher`, `com.amazon.firehomestarter`, `com.amazon.tv.settings.v2`, input/HDMI/tuner/remote/DRM/authentication or update services.
3. Do not root, factory reset, use device-owner APIs, grant ADB-level accessibility privileges, or auto-enable a service without a visible TV confirmation.
4. The standalone application ID is `com.kedar.tvdetox.fire`. Original upstream package `com.ansub.tvhome` stays installed and untouched.
5. Accessibility is **opt-in** and listens only to window-state changes from Google TV Home and Amazon Fire TV Home. It cannot read screen content or intercept remote keys. The stock Amazon Home stays enabled, and long-Back from custom Home offers an escape to stock Home.
6. This is a **manual Fire OS compatibility pilot**. CI uses Android TV emulators and cannot prove Fire OS window-event delivery, Home interception, boot behavior or HDMI/remote acceptance.
7. Build artifacts produced by CI without `RELEASE_KEYSTORE` use a newly generated signing key. Later builds may not install over earlier builds. Preserve signing keys securely for updates; for an isolated pilot, uninstall **only** `com.kedar.tvdetox.fire` before installing a newly signed artifact.

## Installation (manual, never run install.sh)

Download `tvhome-apk` from the fork's successful GitHub Actions build and extract `tvhome.apk` on the desktop. Scan the APK with the active antivirus.

```powershell
adb -s 192.168.1.88:5555 install D:\\tvhome-fire.apk
adb -s 192.168.1.88:5555 shell am start -n com.kedar.tvdetox.fire/com.ansub.tvhome.MainActivity
```

Confirm custom Home works with DPAD, YouTube, Hotstar, HDMI1/HDMI2 **before** enabling the optional service.

Use the TV's own **Settings > Accessibility** UI to enable **TV Detox Fire > Home button** only if it is listed and permitted. If Fire OS does not expose the service, **stop** and document it; do not force it through `settings put secure` or permissions changes.

Then test: YouTube > Home; Hotstar > Home; HDMI2/Tata Sky > Home; remote navigation; long-Back from custom Home to Amazon Home; reopen custom Home; Settings access; normal TV wake/restart only after all other acceptance checks and explicit operator approval. A custom Home launch alone is not proof the remote Home button is overridden.

Rollback: turn the custom accessibility service **off** in the TV UI, then (if desired) uninstall `com.kedar.tvdetox.fire` via TV Settings or:

```powershell
adb -s 192.168.1.88:5555 uninstall com.kedar.tvdetox.fire
```

Do **not** uninstall `com.ansub.tvhome` (the original) or `com.amazon.tv.launcher`.

## Performance and debloat: separate read-only assessment

The 1 GB-class RAM device was already very constrained. A prior 11-app user-space cleanup succeeded and freed roughly 1 GB of `/data` storage, but **this is not a measured RAM or boot-speed improvement**. Additional debloat is **not** applied by this feature.

Record a single fresh snapshot of memory, swap, disk, CPU/processes, disabled packages, user-installed apps, and relevant startup behavior. Compare to the known post-cleanup snapshot. Propose only reversible, specifically identified non-essential apps in a separate reviewed phase with exact rollback commands and acceptance checks. Optimize autoplay/promotional content and unnecessary launch-at-boot work before touching any dependencies. Sluggish remote scrolling may result from RAM pressure, CPU/storage contention, network delays or UI animations; neither ADB nor a new launcher automatically fixes that.

Required services: YouTube, Hotstar, HDMI2 Tata Sky, remote pairing/DPAD, picture/audio, Settings, network, DRM, Amazon authentication, safe TV restart. No unexplained Amazon packages, telemetry, launcher, input stack or update services should be disabled blindly.

After acceptance turn off ADB debugging and disconnect both wireless sessions.
