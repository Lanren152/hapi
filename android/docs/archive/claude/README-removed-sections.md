# 从 android/README.md 剥离的废弃段落（2026-12-15 归档）

README 只留现行事实。下面三段已过期或指向已归档/不存在的文件，原文保留备查。

---

## 1. 指向不存在的 docs/native-chat-scrolling.md

Native chat scrolling architecture and acceptance checklist:
[Native transcript scrolling](../docs/native-chat-scrolling.md).

---

## 2. Local 275 candidate (2026-11-30)

- `versionCode=1000275`, `versionName=0.30.7-local.275`
- `:app:assembleRelease` and `:app:lintVitalRelease` passed
- Signed APK: `app/build/outputs/apk/release/app-release.apk` (5,750,411 bytes, SHA-256 `aa6d913ec9df359e82d25e3334949971e6c5157717d64240c8b0b1dc8853f5e7`)
- Signed with the existing debug signing config through a temporary Gradle init script; v2 verified and the certificate matches build 274.
- Installed on Redmi M2004J7AC; cold start, session list, upload, URL external link, and long-press menu smoke tests passed.
- The temporary signing helper stays outside the repository and is not part of the release source.

---

## 3. Upstream validation status (2026-09-12, historical)

This snapshot predates the local fork's UI/behavior changes. It is kept for
upstream context only; current local verification status lives in
[DESIGN.md](DESIGN.md) §10.4.

Protocol/data/app JVM suites: 722 tests passed. Debug APK, instrumentation APK
and lint passed. Pixel 6 (Android 17/API 37): installed and visually checked the
home toolbar, hub/settings menu, applying/clearing filters, English/Chinese
switching and code-copy feedback. Code headers keep an 18dp action icon inside
a 48dp touch target, at the trailing edge even with short language labels.

API 36 ARM64 emulator (macOS Hypervisor.Framework): 8 targeted instrumentation
tests passed, including 5 new toolbar/code-layout regressions (320dp width,
English/Chinese, 2× font scaling), exact clipboard/file export and question
details. The full 30-test run was **not all green**: 3 transcript group-anchor
checks and the tool-browser initial-position check also fail with the pre-fix
APK. One question-details timeout passed on targeted rerun; the opt-in frame
probe was skipped. API 37 instrumentation is blocked by the current Espresso
dependency calling the removed `InputManager.getInstance()` method.

Earlier API 29 checks passed 19 chat/reader regressions. No 60/120 Hz device
frame-time, memory, or predictive-back measurements are claimed by these checks.
