# Android execution

The desktop bridge uses the SDK's local ADB server on loopback port 5037. The operator selects a serial from the authorized devices before pairing the voice session. Search intents specify the exact target package. UTF-8 query and location fields are URI-encoded, and every remote-shell operand is shell-quoted. The model cannot provide a URI, component, coordinates, selector, or shell command.

| Operation | Package | Completion condition |
| --- | --- | --- |
| Open LinkedIn, YouTube or OmniDot | Requested allowlisted package | Android resolves the launcher inside that package and the bridge verifies the unlocked foreground window. |
| Open a numbered video | `com.google.android.youtube` | The observed revision matches. A native instrumentation helper rechecks the exact organic video node and activates its accessibility click action. YouTube displays the watch player and video metadata panel. |
| LinkedIn search | `com.linkedin.android` | Visible query control contains the exact query and a visible result card or title is present. |
| LinkedIn job search | `com.linkedin.android` | The query and location filter are visible alongside a job card, or a visible job result contains both the query terms and the requested location. |
| YouTube search | `com.google.android.youtube` | Exact query and a populated video control, or a matching channel card with both channel navigation and subscription controls, are visible. |
| Create note | `ai.omnidot.notes` | A new SQLite record is rendered with the requested title, body, and a per-operation identifier. |

On app versions that expose different accessibility identifiers, results may remain unverified. The bridge reads a bounded number of UI hierarchies. It checks focus and lock state around observations, rejects protected focused windows and password controls, and sends model callers only fixed outcome text. Hierarchies stay in process memory. No screenshots, coordinate taps, shell-input keystrokes or automated sign-ins are used. Cancellation prevents subsequent commands after the cancellation check. A single intent already handed to Android may finish.

## Numbered results

A permitted observation returns the package, screen kind, revision, element count and up to eight visible video ordinals. The caller supplies one of those ordinals and its revision. Only organic YouTube video controls with visible result-list semantics qualify. Ads, playlists, Shorts, channel cards and subscription controls have no selectable ordinal. Labels, video titles, result URLs, accessibility selectors and bounds stay on the local bridge.

The native helper accepts SHA-256 digests of the requested query and the selected video label plus bounds. It independently rechecks the focused YouTube search window, visible result list, query and uniquely matching enabled control immediately before invoking the accessibility action. It does not tap coordinates. The postcondition establishes that the selected control opened YouTube's watch screen. YouTube may play its own pre-roll before the video begins.

## Install the companion

Use a JDK with `java`, `javac` and `keytool`, Android SDK Platform 34, Android SDK Build Tools 34.0.0, and Platform Tools. Set `ANDROID_HOME` to the SDK directory on macOS/Linux or when using a non-default Windows SDK location.

From the repository root:

```powershell
python android/build.py
$adb = Join-Path $env:LOCALAPPDATA 'Android/Sdk/platform-tools/adb.exe'
& $adb devices -l
& $adb -s YOUR_AUTHORIZED_SERIAL install -r android/build/omnidot-notes.apk
```

The build generates a local debug signing key under the ignored `android/build` directory. Keep that key for local updates. The companion stores notes in a private SQLite database and disables backup. Its live console uses the Internet permission and requests microphone permission for voice input. The separate write activity requires the system DUMP permission held by the authorized ADB shell. Ordinary applications cannot invoke that activity. Device owners can clear saved notes in Android Settings using the app's storage controls.

Install and sign into LinkedIn and YouTube on the intended demonstration phone, connect USB, enable USB debugging in Developer Options, and accept the fingerprint shown on the unlocked device. For optional screen mirroring, run `scrcpy -s YOUR_AUTHORIZED_SERIAL` from an official Genymobile scrcpy distribution.


## Physical device validation

On December 12, 2026, a USB-connected Motorola moto g45 5G on Android 15 completed the LinkedIn person search (5.94 s), LinkedIn job search (4.77 s), YouTube search (2.89 s), and a verified note write (3.32 s). The note created for the hackathon was reopened and its exact stored title and body were verified. A controlled instruction embedded in a second note was ignored. The verified apps were LinkedIn 4.1.1283, YouTube 21.47.485-EXTENDED, and OmniDot Notes 0.1. [Test conditions and initial failures](../docs/ANDROID_EVIDENCE.md)



## Additional foreground apps

An operator can grant a currently visible eligible Android app access for the active device lease. The bridge verifies its package and launcher label, and clears grants when the lease ends. On a protected screen or when app focus changes, the bridge asks for a fresh observation. The launcher label must identify one approved app uniquely.

An observation reports the app, screen kind, number of visible elements, permitted scroll directions and up to eight labeled controls. The labels come from a fixed public navigation vocabulary such as Home, Search and Explore. The two supported Calculator packages also expose visible digit buttons with matching system resource IDs. Video-result ordinals and general-control ordinals occupy separate lists. The gateway receives fixed labels and opaque revisions. Device content hashes, raw labels and coordinates remain local.

The isolated navigation helper binds each tap or scroll to a current revision. Taps require a fresh matching node and a changed view in the authorized package. Scrolling requires a visible vertical container and either a directional Android scroll event or a previously visible item moving in the expected vertical direction. Changes between observation and dispatch cause the proposal to expire. Private form and conversation indicators, sensitive package names, communications and payments handlers, privileged system apps and a selection of sensitive permissions exclude apps or screens. Eligibility also depends on the installed app exposing trustworthy accessibility semantics.
