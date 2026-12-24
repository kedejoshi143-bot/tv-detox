# Fire OS 6 experimental Home-screen edition

This branch is an **independent, reversible experiment**, not a supported stock-Home replacement.

## Target and evidence (24 December 2026)

- Test device: AmazonBasics AB32E10SS, Fire OS 6.7.1.1, Android 7.1.2 / API 25.
- Stock Home activity: `com.amazon.tv.launcher/.ui.HomeActivity_vNext`, priority 950.
- ADB `cmd package set-home-activity` returned `Success` but the resolved HOME activity remained Amazon's.
- The upstream TV Detox v1.5.7 was launched manually and its app tiles and DPAD navigation worked. Direct HDMI selection later failed on this Fire TV; the v2 native TvView player fixed HDMI2 (owner confirmed picture and sound). Pressing Home after YouTube returned to Amazon.
- The original upstream `HomeButton` accessibility implementation filters **only Google TV Home**. This edition also watches the **exact Amazon HOME activity** observed on this device; there is no broad window scraping or key interception.

## Guardrails

1. **Never execute `install.sh`, `undo.sh` or bulk `pm disable` against this Fire TV**. These scripts were written for other Android TV systems and can modify stock launchers.
2. Do not disable/uninstall `com.amazon.tv.launcher`, `com.amazon.firehomestarter`, `com.amazon.tv.settings.v2`, input/HDMI/tuner/remote/DRM/authentication or update services.
3. Do not root, factory reset, use device-owner APIs, grant ADB-level accessibility privileges, or auto-enable a service without a visible TV confirmation.
4. The standalone application ID is `com.kedar.tvdetox.fire`. Original upstream package `com.ansub.tvhome` was removed by the owner before this pilot; do not touch it if installed on another device.
5. Accessibility is **opt-in** and listens only to window-state changes from Google TV Home and Amazon Fire TV Home. It cannot read screen content or intercept remote keys. The stock Amazon Home stays enabled, and long-Back from custom Home offers an escape to stock Home.
6. This is a **manual Fire OS compatibility pilot**. CI uses Android TV emulators and cannot prove Fire OS window-event delivery, Home interception, boot behavior or HDMI/remote acceptance.
7. Build artifacts produced by CI without `RELEASE_KEYSTORE` use a newly generated signing key. Later builds may not install over earlier builds. Preserve signing keys securely for updates; for an isolated pilot, uninstall **only** `com.kedar.tvdetox.fire` before installing a newly signed artifact.

## Installation (manual, never run install.sh)

Download `tvhome-apk` from the fork's successful GitHub Actions build and extract `tvhome.apk` on the desktop. Scan the APK with the active antivirus.

```powershell
adb -s <TV-IP>:5555 install D:\\tvhome-fire.apk
adb -s <TV-IP>:5555 shell am start -n com.kedar.tvdetox.fire/com.ansub.tvhome.MainActivity
```

Confirm custom Home works with DPAD, YouTube, Hotstar, HDMI1/HDMI2 **before** enabling the optional service.

Use the TV's own **Settings > Accessibility** UI to enable **TV Detox Fire > Home button** only if it is listed and permitted. If Fire OS does not expose the service, **stop** and document it; do not force it through `settings put secure` or permissions changes.

Then test: YouTube > Home; Hotstar > Home; HDMI2/Tata Sky > Home; remote navigation; long-Back from custom Home to Amazon Home; reopen custom Home; Settings access; normal TV wake/restart only after all other acceptance checks and explicit operator approval. A custom Home launch alone is not proof the remote Home button is overridden.

Rollback: turn the custom accessibility service **off** in the TV UI, then (if desired) uninstall `com.kedar.tvdetox.fire` via TV Settings or:

```powershell
adb -s <TV-IP>:5555 uninstall com.kedar.tvdetox.fire
```

Do **not** uninstall `com.ansub.tvhome` (the original) or `com.amazon.tv.launcher`.

## Performance and debloat: separate read-only assessment

The 1 GB-class RAM device was already very constrained. A prior 11-app user-space cleanup succeeded and freed roughly 1 GB of `/data` storage, but **this is not a measured RAM or boot-speed improvement**. Additional debloat is **not** applied by this feature.

Record a single fresh snapshot of memory, swap, disk, CPU/processes, disabled packages, user-installed apps, and relevant startup behavior. Compare to the known post-cleanup snapshot. Propose only reversible, specifically identified non-essential apps in a separate reviewed phase with exact rollback commands and acceptance checks. Optimize autoplay/promotional content and unnecessary launch-at-boot work before touching any dependencies. Sluggish remote scrolling may result from RAM pressure, CPU/storage contention, network delays or UI animations; neither ADB nor a new launcher automatically fixes that.

Required services: YouTube, Hotstar, HDMI2 Tata Sky, remote pairing/DPAD, picture/audio, Settings, network, DRM, Amazon authentication, safe TV restart. No unexplained Amazon packages, telemetry, launcher, input stack or update services should be disabled blindly.

After acceptance turn off ADB debugging and disconnect both wireless sessions.


## v3 local watcher pilot (explicit owner approval)

The owner confirmed the physical Home key generates `FireTVKeyPolicyManager.handleShortPressOnHome` and the exact stock focus event. A host-side ADB listener successfully reopened Detox. The owner accepts roughly five seconds of delay and explicitly approved the optional READ_LOGS permission. Accessibility activation and protected stock-launcher disable were unsuccessful; do not retry them.

The v3 watcher is limited to detected Fire OS 6 / API 25 devices and remains off until the owner grants READ_LOGS and accepts a visible confirmation. It reads filtered logcat events in memory, with no log persistence, network permission, overlay, shell-identity helper, or stock-package changes. It waits 5.5 seconds before an ordinary activity launch, cancels if focus moves away from stock Home, deduplicates attempts, and respects the existing long-Back escape. A focus transition from one of the five known media apps to stock Home is treated as a possible Back return, not a verified Back key event. BootReceiver and foreground service startup are best effort; actual Fire OS delivery and launch restrictions are not yet tested.

Preserve the owner-tested v2 APK separately. After a successful v3 build, verify its version, install only the custom package, then run:

```powershell
adb -s <TV-IP>:5555 shell pm grant com.kedar.tvdetox.fire android.permission.READ_LOGS
adb -s <TV-IP>:5555 shell am start -n com.kedar.tvdetox.fire/com.ansub.tvhome.MainActivity --ez configure_home_watcher true
```

On the TV screen, choose Enable with the physical Remote OK button. If the grant fails, stop; do not modify security settings. With the host-side listener stopped, test Home from YouTube and HDMI2, Back from Metrolist, long-Back escape, Settings, and media playback. Check watcher status using only the app's own diagnostic tag; no raw system logs need to be shared. Reboot acceptance remains separate. The service does not force Home at boot; it observes future events if started.

Disable through the same configuration dialog (choose Disable), or revoke READ_LOGS and force-stop the custom app. Uninstall only the custom package and reinstall the preserved v2 artifact if required. A normal background launch may be rejected by Fire OS; no privileged fallback is included. CI does not verify this hardware behavior.
