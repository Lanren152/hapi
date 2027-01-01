# HAPI Android

Native Android client (Kotlin + Jetpack Compose) for the HAPI hub. Fully
independent from the web app; shares the
[client contract](../docs/api/client-contract/index.md) and the web-generated
golden fixtures (`shared/fixtures/`).

- **applicationId**: `run.hapi.companion` · **minSdk** 26 · **target/compileSdk** 36
- **Toolchain**: Gradle 8.14.2 (wrapper) · AGP 8.11.1 · Kotlin 2.1.21 · Compose BOM 2025.05.00 · JDK 17+ (CI uses 21)
- **Docs**: 界面与交互唯一规范 `HAPI_UI_CONSTITUTION.md`（旧文档在 `docs/archive/`，勿作为依据）

## Current capabilities

The app provides sessions/chat, approvals and questions, new sessions,
attachments, files/Git, Scratchlist, standard dictation, usage/storage,
rich structured output, settings and encrypted-relay or direct-FCM
notifications. Model and permission controls follow agent/session
capabilities; usage/storage require the owner namespace. See the
[native app guide](../docs/guide/native-apps.md) for platform differences,
pairing and features currently available through the web.

- **Session actions:** pin/archive plus Rename, Delete and explicit Reopen
  from the list/chat actions. Delete requires an inactive session. Resume or
  Reopen can return another session ID: seed its window, move the draft and
  replace navigation with the returned ID.
- **Bulk sessions:** the home `⋯` menu starts multi-select; rows carry
  checkboxes and selecting a parent takes its whole subtree. The bottom bar
  archives or deletes the selection (delete asks once in a sheet). Archived
  sessions have a cleanup sheet with an age window, select-all, and the same
  subtree rule; protected, pinned, task-tagged and routine-workspace rows are
  skipped.
- **Composer:** optimistic send, queue/steer where supported, drafts and
  attachments uploaded on selection. Sending with「发送并插入当前回合」calls
  the steer RPC right after the hub accepts the message and retries briefly
  while the CLI registers the row; the steered row shows
  「↳ 已插入当前回合」. While the CLI holds a steer in `dispatching` (steering
  waits for the next tool boundary), the queued row shows
  「正在插入当前回合，等待下一次工具调用…」with a progress indicator and no
  resend action. Truly unconfirmed rows show「尚未确认是否送达」with
  「重新发送」, while a short bounded read-only `queued-state` poll resolves them
  automatically. The Hub defaults ordinary attachments to
  100 MiB and honors `HAPI_MAX_UPLOAD_BYTES`; this client accepts up to 300 MiB
  when the Hub is aligned, streaming sources above 8 MiB instead of holding the
  full file in memory. Images above 4 MiB are downscaled/JPEG-compressed while
  PNG/APNG keep their original bytes. Cursor/selection dragging is blocked
  while tap positioning, typing, paste and accessibility selection actions
  remain available. Slash suggestions combine session metadata and the
  slash-command RPC; the skills `$` picker has no UI.
- **Incoming shares:** system Share → HAPI opens a full-screen session picker.
  The send confirmation card (attachment count, optional text, focus moved to
  the card) renders inside the same overlay window; Back closes the card before
  the picker. Confirming opens the session, imports the text and attachments and
  sends once uploads settle.
- **Media and offline library:** generated images/video/audio/documents and
  shared file-card (`hapi-block` `file`) copies can be cached for offline use.
  Auto-download uses WorkManager prefetch plus a 15-minute reconciliation scan;
  UI and background downloads share streaming progress and survive route
  changes. Image, video, audio and document cards show the same
  determinate/indeterminate progress bar. Settings › Storage counts and clears
  cache, per-session history index, diagnostics, and both `downloaded-media`
  and `shared-files` copies; Settings › Files lists local copies with live
  progress.
- **Reading timeline:** the main chat keeps prose, image stacks, rich/file
  cards and interactive cards (pending permissions, question cards, plan cards
  and rich `choice` / `confirm` / `actions` blocks). Reasoning, ordinary tools,
  tool groups and terminal output move to a session-wide process overview
  (level 2) and per-turn step detail (level 3), opened from the tail entry
  「过程 · N 步」. Running turns show live activity/heartbeat separately from
  cumulative tool totals, and interaction cards pin below trailing prose. User
  prompts over five lines collapse by default with an inline
  「展开更多 / 收起」 toggle; expanded paragraphs keep one focus per paragraph.
  Consecutive terminal child-session receipts and attachment-free peer messages
  fold into a swipeable receipt deck with a large `x / N` folio (single rows,
  approval waits and attachments stay as cards); steered messages and receipt
  decks stay inside the running turn. Multi-image stacks show a compact `x / N`
  badge on the front photo.
- **Rich output and links:** 22 `hapi-block` types and 15 `openui` components
  render natively (charts, tables, links, file cards, galleries, details,
  artifacts and interactive cards), with TalkBack semantics and full-screen
  table preview. Bare HTTP(S) URLs and code blocks containing exactly one URL
  render as clickable links; ordinary code, commands and mixed/multi-line
  blocks remain code. File cards open in-app previews (or the system handler
  when a format has no preview), link cards open the URL, and HTML artifacts
  render as a full WebView page. Copying assistant text strips Markdown/HTML
  images, linked or reference images and `gallery` cards while keeping prose,
  data-card summaries, inline code and fenced code. One-shot `choice` / `confirm`
  cards lock after sending and stay locked from transcript history (the next
  real user reply after the carrying agent turn) when the list recycles or the
  session is reopened.
- **Routing and schedules:** automatic route selection across LAN / Tailscale /
  VPS origins ranks by measured health and latency, fails over on consecutive
  misses, and pauses speed switches during active generation or transfers.
  Schedules and routines, routine workspaces and notification categories work
  from the phone.
- **Routine workspaces:** task details can open the hidden automatic work
  window, show all direct child tasks (including archived), and jump from a
  child chat back to its parent. Parent relationships always come from
  `metadata.parentSessionId`; opening a window never auto-wakes or messages it.
- **Dictation:** provider discovery on chat entry picks the first
  `standard`-capable provider. The microphone stays hidden until one is
  available. First use requests `RECORD_AUDIO`; `MediaRecorder` records
  m4a/AAC, multipart transcription inserts text into the draft without sending.
  `DictationController` is tested with recorder/API fakes.
- **Background actions:** FCM permission Allow/Deny and inline Reply enqueue
  WorkManager jobs. Workers resolve paired hubs using stored credentials,
  without requiring a foreground `HubGraph`. Firebase-free builds skip push.

## Building

Requires an Android SDK for `:app`/`:core:data` (set `ANDROID_HOME` or
`android/local.properties` with `sdk.dir=...`). `:core:protocol` alone needs
only a JDK.

```sh
cd android
./gradlew :core:protocol:test :core:data:testDebugUnitTest :app:testDebugUnitTest --no-configuration-cache --no-build-cache
./gradlew :app:clean :app:assembleProfile -PhapiVersionCode=1001068 -PhapiVersionName=0.30.7-local.1068 --no-configuration-cache --no-build-cache
adb install -r app/build/outputs/apk/profile/app-profile.apk     # signed sideload build
./gradlew :app:connectedDebugAndroidTest     # emulator/device instrumentation
```

Distributable sideload builds use the `profile` variant: it inherits `release`
(R8 minification and resource shrinking enabled) and remains non-debuggable,
while reusing the local debug signing key so the APK can be installed directly.
Pass a positive `1000000 + N` `hapiVersionCode` and `0.30.7-local.N`
`hapiVersionName`. Debug variants remain available for development and CI
instrumentation; they are not distribution packages.

Without an Android SDK you can still run the protocol suite by configuring
only the needed projects:

```sh
./gradlew --no-configuration-cache --configure-on-demand :core:protocol:test
```

CI (`.github/workflows/android.yml`) runs protocol/data/app unit tests,
`:app:assembleDebug`, `:app:lintDebug`, and Compose instrumentation on API 29
and API 36 for PRs touching `android/**` or `shared/fixtures/**`.

### Protocol conformance fixtures

`:core:protocol` is the porting target for `web/src/chat/` and is verified
against golden fixtures generated from the web implementation.
The test task already passes the fixtures location as a system property:

```kotlin
// core/protocol/build.gradle.kts
tasks.test {
    systemProperty("hapi.fixtures.dir", rootDir.parentFile.resolve("shared/fixtures").absolutePath)
}
```

Fixture-driven tests read `System.getProperty("hapi.fixtures.dir")` from the
checked-in golden fixture set. CI re-runs this suite whenever `android/**`
or `shared/fixtures/**` change.

Fixtures pin protocol/state semantics, not identical web/native presentation.
When changing fixture inputs or generation, run `bun run gen:fixtures` at the
repo root and include generated changes; never hand-edit fixtures. See the
[fixture guidance](../shared/fixtures/README.md).

## Pairing

HAPI is self-hosted: the app talks to a hub **you** run. Pairing = giving the
app a hub URL plus that hub's access token; the app verifies the hub
(`GET /health`, requiring the supported protocol version exactly), exchanges
the token for a JWT
(`POST /api/auth`), stores the credentials in `EncryptedSharedPreferences`
(keyed per hub — multiple hubs can be paired, one active at a time), and
lands on the session UI. Three entry points:

1. **QR scan** — the hub prints two QR codes when started with `--relay`
   (also under web Settings → Companion pairing). The in-app scanner accepts
   both: the companion deeplink (`hapicompanion://bind?hub=…&code=…`) and the
   web direct-access URL (`…?hub=…&token=…`).
2. **Deep link** — scanning the companion QR with the system camera opens the
   app directly with a confirm screen (`hapicompanion://bind` intent filter).
3. **Manual entry** — hub URL + access token, for hubs started without
   `--relay`.

### Pairing against a development hub

```sh
# Start a hub with the built-in HTTPS relay (prints the access token + QR codes).
hapi hub --relay

# Use the printed https:// URL. For a source-tree `bun run dev` hub, put an
# HTTPS reverse proxy or tunnel in front of localhost:3006 first.
adb shell am start -a android.intent.action.VIEW \
  -d "hapicompanion://bind?hub=https%3A%2F%2Fhub.example.com&code=<accessToken>"  # optional: exercises the deep link
```

Public hubs must use HTTPS. This build accepts plain `http` only for hosts that
cannot be routed from the open internet: loopback, RFC 1918 ranges, the
Tailscale CGNAT block, and `.ts.net` / `.local` / `.internal` names. The
manifest enables cleartext traffic so that private-network pairing works;
public plaintext URLs remain rejected in manual entry, deep links, QR codes and
restored hub state. The rule lives in
[`HubAddresses.kt`](core/protocol/src/main/kotlin/app/hapi/protocol/HubAddresses.kt).
Sign-out (home → Hubs and settings → Sign out) deletes the stored credentials
for that hub and drops it from the roster.

Temporary authentication refresh failures (network/5xx) keep paired
credentials. A rejected access token or a second 401 after a successful
refresh requires re-pairing. See the [auth contract](../docs/api/client-contract/auth.md#silent-re-auth-401-handling).

## Firebase / push

**Official Firebase builds:** pair an updated hub and allow
notifications. The official Firebase client configuration is bundled in the
app. Hubs without a private `FCM_SERVICE_ACCOUNT_PATH` use the official push
relay automatically; users do not create Firebase projects or configure
service-account keys. Google Play services and FCM connectivity are needed.
The push relay also works with hubs accessed through Tailscale or other HTTPS
setups; it is independent of `hapi hub --relay`.

**Private builds:** create a Firebase project for your application ID,
download `google-services.json` into `android/app/`, and configure the hub's
`FCM_SERVICE_ACCOUNT_PATH` for that same project. Existing configured hubs
keep direct delivery under the default `HAPI_ANDROID_PUSH=auto`. Use
`relay`, `fcm`, or `off` to select explicitly. `HAPI_PUSH_RELAY_URL` overrides
the shared Android/iOS relay URL. One hub cannot mix private-project builds
and official-project builds.

**Builds without Firebase:** the Google services plugin stays conditional.
Without `app/google-services.json`, Firebase does not initialize and push
paths no-op; ordinary PR builds require no credentials. Official builds use
a separate mandatory configuration check (below).

**Encrypted relay:** the app registers its FCM token, install ID and random
32-byte `pushKey` with every paired hub. The ID/key are persisted together in
Keystore-encrypted preferences excluded from cloud backup and device
transfer. First upgrade replaces the old DataStore identity through the
hub's token deduplication; later token rotations reuse the ID/key. On start,
pairing, token rotation and worker retries, registrations refresh
automatically. Sign-out unregisters before wiping that hub's credentials.

Relay messages carry only `hapi_v`/`hapi_e`. AES-256-GCM decryption uses the
same golden vector as iOS; notification content is unavailable to the relay
and Google. Failed decrypts are dropped. Direct private FCM retains its
existing unwrapped data payload. Rendering, foreground-chat suppression,
Allow/Deny and Reply workers use the same decoded `PushPayload` in both paths.
`input-request` notifications instead preview the first question, remaining
question count and session name, using the HIGH-importance `input_requests`
channel. They offer no Allow/Deny or message Reply: tap to open the session and
answer in the question form.
The notification contract still does not name the sending hub: action
workers try the active hub first, then other paired hubs on session miss;
tapping opens the session against the active hub.

See [native companion contract](../docs/api/native-companion-contract.md)
for wire details and [relay deployment](../relay/README.md) for maintainer setup.

### Official APK/AAB builds

The [Android Official Build workflow](../.github/workflows/android-release.yml)
is manually dispatched on `main`.
It tests and uploads signed APK/AAB artifacts; it does not publish to Play.
Provide a new positive `version_code` and the desired `version_name`.

Repository configuration, set once by the maintainer:

| Setting | Value |
|---|---|
| Variable `ANDROID_FIREBASE_PROJECT_ID` | Project used by the deployed relay's FCM service account |
| Secret `ANDROID_GOOGLE_SERVICES_JSON` | Firebase **client** config for `run.hapi.companion` in that project |
| Secret `HAPI_UPLOAD_KEYSTORE_BASE64` | Base64-encoded release keystore |
| Secret `HAPI_UPLOAD_KEYSTORE_PASSWORD` | Keystore password |
| Secret `HAPI_UPLOAD_KEY_ALIAS` | Optional, defaults to `upload` |
| Secret `HAPI_UPLOAD_KEY_PASSWORD` | Optional, defaults to store password |

`-PhapiOfficialBuild=true -PhapiFirebaseProjectId=<project>` requires a
matching Firebase project/package and release signing configuration.
Missing or mismatched settings fail the build instead of shipping a package
without working push. `hapiVersionCode` and `hapiVersionName` override the
normal version defaults. The Firebase service-account private key belongs
only on the relay and must never enter Android build artifacts.

Roll out relay support/credentials first, then the hub, then the app. Verify
real background, lock-screen and cold-process notifications using a hub with
no Firebase settings; test Allow/Deny/Reply and an iOS push before publishing.

## Release signing

Builds do not require signing secrets. `:app:bundleRelease` produces an **unsigned** AAB unless an
upload key is configured via gradle properties (user-global
`~/.gradle/gradle.properties`), environment variables (CI secrets), or
`android/local.properties` (gitignored; same property names — the
conventional machine-local home, loaded explicitly since it is not part
of gradle's own property chain):

| gradle property | env | meaning |
|---|---|---|
| `hapiUploadKeystore` | `HAPI_UPLOAD_KEYSTORE` | keystore path (`~` ok) |
| `hapiUploadKeystorePassword` | `HAPI_UPLOAD_KEYSTORE_PASSWORD` | store password |
| `hapiUploadKeyAlias` | `HAPI_UPLOAD_KEY_ALIAS` | default `upload` |
| `hapiUploadKeyPassword` | `HAPI_UPLOAD_KEY_PASSWORD` | default: store password |

This is an **upload key** for Play App Signing (Google holds the actual
distribution key, so a lost upload key is resettable in Play Console).
Generate one with:

```bash
keytool -genkeypair -v -keystore ~/.hapi/upload.keystore -alias upload \
  -keyalg RSA -keysize 2048 -validity 10950
```

Keystores never live in the repo (`*.keystore` / `*.jks` are gitignored).

## Modules

| Module | Type | Responsibility |
|---|---|---|
| `:core:protocol` | **pure Kotlin/JVM** (no Android) | Hub wire types, chat pipeline, message pagination, versioned patches, agent/mode catalogs, git parsers, pairing links, and golden-fixture conformance tests. |
| `:core:data` | Android library | OkHttp API/SSE transport, per-hub authentication, secure credentials, StateFlow stores and disk snapshots, encrypted push registration/decoding, and background notification actions. |
| `:app` | Android application | Compose screens for pairing, sessions/chat, approvals, new sessions, files, Scratchlist, dictation, usage/storage, and settings; navigation, localization, FCM service, and WorkManager wiring. |

Dependency direction: `:app` → `:core:data` → `:core:protocol`.

## Internationalization

The app ships English (default), Simplified Chinese
(`app/src/main/res/values-zh-rCN/strings.xml`) and Russian
(`app/src/main/res/values-ru/strings.xml`). App UI strings
live in resources; all three files carry the **same key set** (lint
`MissingTranslation` is the gate).

**Adding a string**

1. Add it to `app/src/main/res/values/strings.xml` with a feature-prefixed
   key matching the existing convention (`chat_`, `sessions_`, `files_`,
   `scratchlist_`, `pairing_`, `settings_`, `new_session_`, `notif_`,
   `tool_` for tool-card titles). Dynamic values use positional format args
   (`%1$s`, `%2$d`); count-dependent copy uses explicit `_one`/`_many` keys
   (the deliberate house style — no `<plurals>`).
2. Add the zh-CN twin to `values-zh-rCN/strings.xml` and the Russian twin to
   `values-ru/strings.xml`. **Terminology source of truth is the web corpus**
   `web/src/lib/locales/zh-CN.ts` — reuse its
   product terms (会话 session, 机器 machine, 权限模式 permission mode,
   工作树 worktree, 草稿夹 scratchlist, 语音输入 dictation, 用量 usage,
   智能体/代理 agent). Technical identifiers (model ids, flavor names like
   Claude/Codex, permission-mode catalog labels, CLI flags) stay
   untranslated, matching the web's choices.
3. Reference it: composables via `stringResource(R.string...)`. ViewModels
   stay string-free — transient notices are **semantic sealed types**
   (`ChatNotice`, `ScratchlistNotice`, `PairingError`, `DictationErrorKind`)
   resolved at the UI layer; where a ViewModel genuinely composes display
   text it takes a small Strings seam (`FilesStrings`, `FileViewerStrings`,
   `NewSessionStrings`) whose defaults are the English values (JVM tests
   construct without arguments) and whose production instance is
   resource-resolved in the Navigation holders. Server-provided error text
   passes through verbatim.

**Language switching**

`Settings → App language` offers Follow system (default) / English /
简体中文 / Русский. The choice persists in `LanguagePrefs` (DataStore) and applies
immediately via `AppCompatDelegate.setApplicationLocales`:

- `MainActivity` extends `AppCompatActivity` (theme parent
  `Theme.AppCompat.DayNight.NoActionBar`) so per-app locales work back to
  API 26; on API 33+ the framework `LocaleManager` takes over (the app also
  declares `android:localeConfig` for the system App-languages screen).
- The manifest opts into appcompat's `autoStoreLocales`
  (`AppLocalesMetadataHolderService` meta-data), which re-applies the stored
  choice synchronously on cold start.
- Surfaces that resolve strings from the **application** context — FCM
  notifications, WorkManager result updates, notification-action receivers —
  wrap their context with `localizedForAppLanguage(AppGraph.appLanguage)`
  (`di/LocaleContexts.kt`), since per-app locales only retarget activity
  contexts below API 33.

Out of scope on purpose: `:core:protocol` presentation strings
(`getEventPresentation`, tool-group activity titles) stay English — the web
does not translate them either, and terminology parity with the web wins.

## Tool previews

The main chat timeline hides reasoning, ordinary tools, tool groups and
terminal output. Each turn exposes a tail entry「过程 · N 步」that opens the
session-wide process overview (level 2) and the per-turn step detail (level 3).
Running turns show live activity/heartbeat separately from cumulative tool
totals; actionable cards (pending permissions, questions, plan/subagent cards)
stay in the conversation and interactive cards pin below trailing prose.
Tool/group detail pages start at their latest tool, retain position when
returning from details and never follow streaming updates automatically. The
**Latest tool** toolbar action scrolls explicitly. Approvals remain in the
conversation or a live process page; ordinary tool detail pages are read-only.

Plan proposals (`ExitPlanMode` / `exit_plan_mode`) start fully expanded in the
conversation, rendering the complete `input.plan` Markdown before approval
controls. Tapping the header folds the card. Plan documents are prewarmed in the
chat Markdown cache and do not use the ordinary tool-output paging budget; raw
input/result remains under Source.
Shared Codex proposals also show **Implement plan** and **Continue planning**
when the active session's `agentState.codexPlanProposalId` matches the tool-call
id. Implementation uses the dedicated plan endpoint, not permission approval;
continue hides that proposal’s action menu locally and focuses the composer,
preserving its draft and plan mode without sending a message. The plan document
remains readable, and a new proposal gets a fresh menu. The menu stays visible
when the document is folded; pending/error state survives row recycling.
Withdrawn, historical and child proposals remain read-only (an outstanding
operation/error can still be shown).

Details recognize namespaced command/script/patch calls, unwrap common
nested result envelopes, and keep command exit/status metadata visible. File
reads use source-language highlighting; web/agent prose uses Markdown. **Source**
reveals the original input/result, including fields omitted from the preview.
Mixed text/media results stay JSON instead of dropping non-text blocks.

Question details show recorded selections, custom answers and notes with
Markdown questions/options. Codex choice questions with `isOther: true` add
**None of the above** and focus optional notes when selected; empty notes are
valid. Translations never change the submitted `None of the above` wire value.
Pi/MCP forms without `isOther` keep their existing choices. Recorded other
answers and notes are also shown in question details.
`request_user_input` also restores answers from
historical results; live permission answers take precedence. Answered cards
avoid duplicate results, but retain errors and the full input/result/answers
under **Source**. Pending questions are answered in the conversation.

Tool inputs/outputs display one part at a time, up to 20,000 Unicode graphemes
or 400 source lines. Previous/Next replace the mounted part; visited parts do
not accumulate. Large diffs/Markdown use paged source. JSON formatting and
output preparation run off the UI thread. File mutation details also offer
**View current file**, distinct from the recorded tool input/result.

Inspectors share the conversation's pipeline and SSE subscription. Opening one
freezes tail following, cancels hidden history loading and recording, and hides
the keyboard. Returning retains the transcript anchor. Trimmed selections remain
readable as labeled snapshots; an epoch reset closes obsolete inspectors.

## Long messages and reading layout

User prompts over five lines collapse by default inside their bubble with an
inline「展开更多 / 收起」toggle; expansion animates content size and rotates
the chevron while copy always uses the full original text. Expanded content
keeps one TalkBack focus per paragraph. Assistant Markdown is split by
top-level blocks into separate list rows, preserving each paragraph as its own
focus and keeping history windows/scroll anchors stable.

**Copy full content** uses the clipboard up to 64 Ki UTF-16 code units. Larger
content, or a failed clipboard operation, offers UTF-8 file export through
FileProvider and Android's sharesheet; Binder receives a URI, not the text.
Exports older than 24 hours are cleaned on the next export.

Body/composer/user text uses 16sp/24sp, code/diff/terminal 14sp/20sp, captions
12sp/16sp. Content and composer share a centered 720dp reading column with
16dp minimum side margins. Bubble widths use actual container constraints,
including split-screen; Android font scaling remains enabled.

## Connection status and home filters

The chat subtitle reserves its height. **Reconnecting · Tap to retry** appears
after four continuous foreground seconds of outage; retry/backoff transitions
do not restart that grace period. Transport state is separate from message
events. Default-network/interface/route changes wake reconnect immediately,
preserving replay cursors; background retries defer until foreground. A local
hub route does not need Android's internet-validation capability.

Home centers the Sessions title between a **Hubs and settings** icon and a
**Filters** icon, keeping the new-session FAB. The hub menu is the only entry
for switching/adding hubs, app settings and sign-out; the active hub is checked.
The filter icon marks an applied filter and opens a Material 3 single-selection
sheet. Choices come from all sessions, including historical
machines; names/IDs determine ordering, never counts. Duplicate names include
IDs; unnamed and unknown machines are labeled. The applied filter has a Clear
action, is transient per home/hub, and is cleared when no longer valid.
The home holder follows the active connection instance, releasing the previous
store and filter even when switching back to a previously used hub URL.

Pairing and Settings both link to the [privacy policy](https://hapi.run/docs/privacy).
These controls and notices ship in English, Simplified Chinese and Russian.
