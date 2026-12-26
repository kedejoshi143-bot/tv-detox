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


## v4 startup and bounded redirect pilot

Owner acceptance of v3 (25 December 2026): HDMI2 picture/audio and media apps worked, ordinary Home redirects succeeded without a desktop listener, including after standby and cold boot once the service was active. The first official YouTube Home return after boot sometimes remained on stock Home, but subsequent official YouTube Home succeeded. The measured successful Home event-to-Detox focus was 5.570 seconds. Cold boot was owner-timed at approximately 45–50 seconds. Back-return acceptance remains distinct.

v4 changes:
- Timestamped event stream with a bounded 60-second focus history instead of blindly discarding its first event. Historical Home presses are ignored. Android 7.1.2 logcat supports epoch timestamps and timestamp tails in AOSP; Fire OS compatibility still needs hardware acceptance.
- Boot receiver opens a 45-second startup eligibility window; screen-on opens a 15-second wake window. Startup/wake attempts require the most recently observed exact stock Home focus, an interactive device, completed setup, and no long-Back escape. If focus is unknown or another activity appears, do not redirect. Log events are an imperfect foreground proxy; missing events may defeat this safeguard and must be checked on real HDMI and apps.
- Home return attempts at 1, 3 and 5.5 seconds from scheduling; startup/wake attempts at 2.5, 4.5 and 7 seconds. Cancel outstanding retries on other focus or screen-off. Ordinary activity launch only; no privileged bypass. Timing and reliability are targets, not measurements. No new manifest permissions.
- Shorten launcher focus animation from 180ms to 100ms. Native HDMI player unchanged. No OS boot-service removal or boot-speed claim.

Acceptance: preserve the independently tested v3 APK, clean-install only the custom package if signing differs, repeat the already approved READ_LOGS grant and visible Enable dialog. Test Home from official YouTube, SmartTube and HDMI2, Back from Metrolist, long-Back escape, Settings, one standby/wake with stock Home and one with HDMI/app in use, then one cold boot and first Home return. Verify no unexpected redirection while watching HDMI/media. If it interrupts playback, disable the watcher and restore v3. Do not repeat debloat, protected package or accessibility changes. CI is not hardware acceptance.


## v5 stability pilot

Owner acceptance on 26 December 2026: v4 (versionCode 4) and READ_LOGS granted confirmed; watcher foreground service active. Official YouTube Home, HDMI2 picture/audio and Home, and Metrolist Back worked in roughly five seconds. Standby wake redirect intermittent; cold boot did not reliably launch Detox. TV settings shortcut opened correctly in a later test; do not hardcode a privileged settings component.

BootReceiver process-start event observed at 15:08:33. This confirms receipt of the boot broadcast, not exact service-ready time. Wall-clock timestamps and device uptime are inconsistent enough that no precise boot delay is claimed. v4 redirect attempts 1 and 2 were observed, but earlier focus timing still measured approximately 4.96 seconds. Keep the proven conservative delay rather than issuing competing launch requests.

Memory snapshot: 941 MiB total RAM, 54 MiB free, 169/255 MiB swap in use, 1.7 GiB available on /data (58% used), CPU 8% in one snapshot. Custom launcher PSS 32004 KiB, swap PSS 8735 KiB. RSS is shared and cannot be summed as exclusive RAM. No custom launcher crash visible in the supplied filtered logs.

v5 extends the bounded focus-history window to 180 seconds, preserves the foreground service and exact stock focus eligibility, uses one 5.5-second launch request, adds boot/wake diagnostic markers, and temporarily suppresses redirect during intentional TV/network settings launches. Wake scheduling uses the observed pre-sleep stock focus or a new stock focus event. Log-derived focus is not authoritative; startup/wake and playback non-interference still require real-device testing. A late boot broadcast or missing focus event can still prevent startup redirect.

No permission changes, no stock system package changes, no new app or service dependency. HDMI player and 100ms focus animation unchanged. Keep Amazon Prime Video and Amazon Music installed; owner may subscribe to Prime or Netflix later. Hide unwanted tiles through existing launcher UI only. Retain the launcher clock. Screensaver adjustment, if desired, is a separate native TV preference; resource savings not established. No screensaver package disabling or OS boot-speed claim.

Preserve the v4 APK and v3 rollback APK separately before installing a successful v5 artifact. Repeat the approved grant and visible enable dialog. Verify cold boot without manual app launch, standby/wake, Home from YouTube and HDMI2, Back from Metrolist, intentional Settings access, and uninterrupted playback. Record elapsed boot/redirect time and watcher tag logs if a test fails. Stop and restore the known-working v4/v3 if playback is interrupted. No merge until hardware acceptance.


## v6 early boot pilot

Owner v5 reboot observation on 26 December 2026: stock Home focused at 15:35:31.088, first YouTube-to-Home at 15:36:49.076 remained stock, then the custom process started for BootReceiver at 15:37:22.623. Second stock Home focus at 15:37:25.806 was followed by Detox focus at 15:37:31.457 (5.651 seconds). The first observed boot receiver process start was 111.535 seconds after initial stock Home focus; earlier service readiness is not established. Storage properties: ro.crypto.state=unencrypted, ro.crypto.type blank, sys.boot_completed=1.

The v6 pilot adds direct-boot-aware receiver/service declarations, LOCKED_BOOT_COMPLETED alongside BOOT_COMPLETED, device-protected storage for the explicit watcher opt-in only, migration of the previous opt-in after unlock, and a user-unlock gate on launcher requests. Existing foreground service start deduplication is retained. No new permissions or stock package modifications. The 5.5-second redirect policy, HDMI player, Settings entry points, clock and animation remain unchanged. On this unencrypted Fire OS device the earlier boot event may still be delayed or absent; this is an experiment, not a demonstrated fix.

Before testing preserve the v5 APK. Confirm version 6, approved READ_LOGS and explicit Enable dialog. After one reboot, observe startup without manually opening Detox, then test first Home return and HDMI playback. Compare boot receiver elapsed markers and focus timestamps. If the early event offers no improvement, document platform limitations rather than repeatedly rebuilding without new evidence.

Owner also reports autoplay advertisements on stock Home after boot. Prefer native Settings > Preferences > Featured Content > disable video and audio autoplay. This does not remove all promotional banners. Do not disable stock launcher, DRM, Prime Video or Amazon Music. No resource savings are claimed without measurement.


## v7 HDMI audio pilot — 26 December 2026

v6 hardware: first reboot automatic Detox focus 20.797 seconds after stock Home; subsequent reboot did not reliably auto-redirect. YouTube Home measured 5.594 and 5.604 seconds. Settings Back returns to stock Home; physical Home redirects. Long Back deliberately sets the vendor-home escape; manually reopening Detox restores redirect, confirmed by owner. HDMI2 Home redirect observed at 5.538 seconds. Do not classify v6 startup as fully accepted.

After final debloat Phase A (nine reversible package disables), owner reported no sound from custom HDMI2 while YouTube/system audio and stock Amazon HDMI2 audio worked. Earlier custom HDMI2 sound had worked. This isolates the symptom to the custom playback path, but does not exclude interactions with recent debloat. Two audio dumps at 17:22:55 and 17:32:36 show empty focus stack, non-muted music stream, speaker route and speaker index 12/100. These snapshots do not prove an audio-focus root cause or include TV session/audio-patch details.

v7 changes InputActivity only: request ordinary media audio focus on resume; set relative TvView session volume according to grant/gain/loss/duck; reapply on video available; release focus on pause; preserve existing tune, Back, and onStop reset. No global volume override or permission change. Android API 21+ TvView.setStreamVolume defaults to 1.0 without explicit calls, so this fix is experimental, not proven. Boot watcher, launcher UI and package state unchanged.

Preserve v6 APK separately before installation. Test custom HDMI2 picture and sound, remote volume/mute, physical Home, reopen HDMI2 and sound, and YouTube audio after exit. If unsuccessful, use stock HDMI2 as immediate fallback, restore v6 if necessary, and investigate the reversible debloat delta with controlled comparison. No further debloat or startup changes until this regression is resolved. CI is not hardware acceptance.


### v7 hardware acceptance — 26 December 2026

Owner confirmed successful custom package installation, READ_LOGS grant, and watcher configuration. All seven HDMI acceptance checklist items passed: HDMI2 picture, Tata Sky sound, remote volume, mute/unmute, Home return, HDMI reopen sound, and YouTube audio. Owner additionally rebooted and confirmed sound remained correct. Build #22 (run 51945058590, artifact 17910921971, source commit ed4ae8c781f59dcf7b4788110ce30fcf4def05a1) is the current working HDMI build. No debloat rollback was required for this observed fix. The precise underlying audio failure mechanism remains unproven.

Retain the v7 APK independently with SHA256, preserve previous rollback APKs, and keep Phase A package rollback list. No additional debloat or feature changes requested at this checkpoint. Automatic cold-boot launcher reliability remains partial; reboot audio success is not evidence that automatic launcher startup is fixed. Full device backup and private TV operations repository remain pending. Public source PR stays separate from private device inventory and backups.
