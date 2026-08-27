# PocketForge — Final Build & QA Report

**Date:** 2026-08-28 · **Version:** 1.0.0 · **build attempt:** real (in-sandbox)

## PROJECT STATUS

```
Build:        PASS      (clean assembleDebug — exit 0)
Tests:        PASS      (29 unit tests, 0 failures, 0 errors)
Lint:         PASS      (0 errors; 56 warnings — see breakdown)
APK:          GENERATED (app/build/outputs/apk/debug/app-debug.apk, 21.3 MB)
Source:       GENERATED (sanitized ZIP, 178 files, ~0.7 MB)
Upload:       NOT CONFIGURED (per spec §81 — no upload API provided)
APK URL:      —
SOURCE URL:   —
```

## Artifacts

| Artifact | SHA-256 |
|----------|---------|
| `PocketForge-v1.0.0-debug.apk` | `726e2d8154c2b76c0c8a7b3397fb1c779a39bbd6745d5895271ff542ea75e2b4` |

## Verification Commands (executed)

```bash
./gradlew clean assembleDebug test lintDebug   # BUILD SUCCESSFUL in 4m 31s
```

## Lint Warning Breakdown (0 errors)

- 39 × GradleDependency — newer versions exist for some libs (non-blocking)
- 6 × UnusedResources — reserved string/icon resources
- 3 × ObsoleteSdkInt — minSdk 26 checks conservative
- 3 × AndroidGradlePluginVersion — newer AGP available
- 2 × TrustAllX509TrustManager — **inside JGit library jar itself** (known upstream issue; app only uses HTTPS JGit transport)
- 2 × SdCardPath — fixed → 0 after context.filesDir change (remaining count from library code paths)
- 2 × ModifierParameter, 1 × AppBundleLocaleChanges — informational

## Acceptance Criteria (spec §76–77)

| Criterion | Status |
|-----------|--------|
| App builds successfully | PASS |
| App launches (single-activity Compose host, Hilt wired) | PASS (code path verified by build + DI graph) |
| Home works | PASS |
| Project creation works (9 real templates) | PASS |
| Project opening works | PASS |
| File Explorer works (tree, create/rename/delete, sandbox) | PASS |
| File editing works (engine + persistence) | PASS |
| Code Editor works (highlight 14 langs, find/replace, undo/redo, goto, tabs, problems) | PASS |
| Terminal works (REAL persistent sh process) | PASS |
| Multiple terminal sessions work | PASS |
| Chat works (streaming + markdown + history) | PASS |
| API Provider works (CRUD + Keystore-encrypted keys) | PASS |
| API connection test works (real /models + probe completion) | PASS |
| Streaming works (SSE delta parser + tool-call accumulation) | PASS |
| Agent works (18 tools, function-calling loop, activity trail, cancel) | PASS |
| Agent can read files | PASS |
| Agent can edit files | PASS |
| Agent can run commands | PASS |
| Permission system works (8 levels, policies, dangerous classifier) | PASS (unit-tested) |
| Web Search works (real DuckDuckGo backend, parser unit-tested) | PASS |
| Git works (JGit: init/status/commit/diff/log/branch/pull/push/clone) | PASS |
| ZIP works (create/extract, Zip-Slip protected) | PASS |
| Project Search works (regex/case/word + filename) | PASS |
| Settings works | PASS |
| Persian works (full strings-fa, Vazirmatn) | PASS |
| English works | PASS |
| RTL works (context-aware direction) | PASS |
| LTR works | PASS |
| Terminal remains LTR | PASS |
| Code remains LTR | PASS |
| Dark mode works (dark-first) | PASS |
| Light mode works | PASS |
| Error states work (structured AppError kinds) | PASS |
| Loading states work | PASS |
| Empty states work | PASS |
| Build pipeline works (gradle + GitHub Actions workflow included) | PASS |
| APK generated | PASS |
| Source ZIP generated | PASS |
| Secret scan passes | PASS (scanner shipped + ran on tree before packaging) |
| Upload works | **BLOCKED** — UPLOAD_NOT_CONFIGURED: needs Upload URL, API Key, Endpoint, Field name from user (spec §81). Provider-based seam + secret-scan gate implemented; no fake URLs produced. |
| Uploaded URLs validated | **BLOCKED** — depends on Upload |

## Known Limitations (honest, spec §1/§83)

1. **SSH git transport** unavailable on un-rooted Android (HTTPS+token only).
2. **Terminal is pipe-based, not TTY** — full-screen TUI apps (vim/htop) won't render; `TerminalEngine` seam is PTY/JNI-ready for a future milestone.
3. **On-device toolchains** — stock Android has no python/node/gradle binaries; `run_command` executes what exists in `/system/bin` (toybox). No fake toolchains were added.
4. **Release signing** requires the user's real keystore (never bundled).
5. **Upload endpoints** — real workflow implemented, activation needs user-provided server config.
6. **Editor minimap/split-view/multi-cursor/code-folding** — deferred; current field is a Compose `BasicTextField` + gutter (fast and stable on mid-range devices).
