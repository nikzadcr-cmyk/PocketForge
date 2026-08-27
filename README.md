# PocketForge

**Mobile AI Development Environment** — a production-oriented Android app that combines a real code editor, a real terminal, AI chat with streaming, an autonomous tool-based agent, Git, ZIP, project search and full Persian/English bilingual UI in a single, local-first app.

> Built from an 87-section master spec. Every feature that could really run on an un-rooted Android device is *really* implemented — no mock UI, no fake buttons, no simulated terminal output.

---

## Feature Overview

| Area | What is implemented |
|------|---------------------|
| **Projects** (§10, §44–45) | Create from 9 real templates (Python, Web, Node, Kotlin, C, C++, Shell, Basic, Empty), rename, delete, duplicate, archive, pin, import ZIP (with Zip-Slip protection), export ZIP (with secret scan), clone via HTTPS. Project scanner detects language/framework/build-system/entry points. |
| **File Explorer** (§11) | Tree view, create file/folder, rename, delete, navigate; sandboxed path resolution prevents any access outside the project root. |
| **Code Editor** (§12–13) | Line-number gutter, rule-based syntax highlighting for Kotlin, Java, C, C++, Python, JavaScript, TypeScript, HTML, CSS, JSON, XML, Markdown, SQL, Shell; auto-indent, bracket auto-close, undo/redo (200-step history), find & replace (case/regex), goto-line, multi-tab with dirty markers, problems panel (bracket balance). Editor is always LTR. |
| **Terminal** (§14–17) | **Real** persistent `/system/bin/sh` sessions via ProcessBuilder — cwd & env persist across commands because the shell process stays alive. Multiple tabs/sessions, kill, command history (↑/↓), ANSI-CSI-stripped output, stderr in red with one-tap “Ask AI to fix”. Terminal is always LTR. Optional Root Mode detection documented (spec §17) — disabled by default. |
| **AI Chat** (§18) | Real SSE streaming against any OpenAI-compatible endpoint (OpenAI, Groq, OpenRouter, Ollama, LM Studio, vLLM…), Markdown rendering with code blocks, conversation history (persisted in Room), stop/regenerate-by-resend, light project-context attachment (spec §29 — not the whole project). |
| **API Manager** (§19–21) | Add/edit/delete providers: name, Base URL, API key, model, temperature, top-p, max tokens, timeout, streaming. **Test Connection** performs a real `/models` probe + tiny completion and reports Connected / Unauthorized / Invalid key / 404 / Rate limited / Network error. |
| **Agent** (§22–29) | Tool-based orchestrator: planner loop over 18 tools (`read_file`, `write_file`, `edit_file`, `delete_file`, `create_directory`, `list_files`, `search_files`, `move_file`, `copy_file`, `run_command`, `git_status`, `git_diff`, `git_commit`, `zip_project`, `unzip`, `web_search`, `analyze_project`, `git_clone`-guided) using OpenAI function-calling. Live activity trail, step counter, cancel, foreground-service anchoring for background runs. |
| **Permissions** (§26–27) | READ/WRITE/DELETE/EXECUTE/NETWORK/GIT/SYSTEM/ROOT with per-level policies (auto-allow/ask/always-ask/deny), session memory, dangerous-command classifier (`rm -rf`, `dd if=`, `mkfs`, `chmod 777`, …) always requires explicit approval. |
| **Git** (§31, §62) | JGit-backed: init, status (M/A/D/U/conflict), stage-all, commit with configurable identity, diff viewer, log, branches + create/checkout, pull/push over HTTPS with token. SSH documented as unavailable without root. |
| **Web Search** (§30) | Real DuckDuckGo HTML search (no API key), results returned to agent + shown to user with visible sources. |
| **ZIP** (§32) | Create/extract with path-traversal hardening both ways. |
| **Search** (§33) | Project content search (regex, case, whole-word) + file-name search + Web search in one screen. |
| **Settings** (§34–38) | Theme (dark/light/system — dark-first), 4 accent colors, font scales (app/editor/terminal), glass effect, haptics toggle, language, providers, editor behavior, git identity. |
| **Bilingual + RTL/LTR** (§3–5) | Full Persian + English strings, system-detect default, in-app switch. Context-aware direction: whole UI mirrors RTL in Persian while editor, terminal, paths, URLs, JSON, git output and code blocks are locally forced LTR; mixed-direction strings isolated via bidi helpers. |
| **Security** (§20, §63, §71) | API keys encrypted with a hardware-backed Android Keystore AES-256-GCM key, masked display (`sk-••••1234`), never logged; secret scanner runs before ZIP export/push and blocks with findings. |
| **Errors & States** (§39, §50) | Structured `AppError` kinds; every screen ships Loading / Empty / Error / No-Results states. |

## Architecture

```
app/src/main/java/com/pocketforge/app/
├── PocketForgeApp.kt          # Hilt application
├── MainActivity.kt            # single-activity Compose host, locale bootstrap
├── core/
│   ├── common/                # AppResult, AppError, PathUtils, Bidi, dispatchers
│   ├── designsystem/          # colors, typography (Vazirmatn + JetBrains Mono),
│   │                          # shapes, motion, theme, LTR-forcing helpers
│   └── security/              # CryptoManager (Keystore), SecretScanner
├── data/
│   ├── db/                    # Room: 10 entities, DAOs, DB (WAL), converters
│   ├── prefs/                 # DataStore settings
│   ├── fs/                    # WorkspaceManager (sandboxed FS + ZIP + scanner)
│   ├── git/                   # GitManager (JGit)
│   ├── search/                # WebSearchEngine (DuckDuckGo)
│   └── repo/                  # repository implementations + templates
├── domain/
│   ├── model/                 # pure domain models
│   └── repo/                  # repository interfaces
├── ai/
│   ├── provider/              # AiProvider interface, OpenAI-compatible SSE client
│   ├── tools/                 # AgentTools registry (18 real tools)
│   └── agent/                 # AgentEngine orchestrator, PermissionManager
├── terminal/                  # ShellSession (real sh), TerminalManager, CommandRunner
├── editor/                    # LanguageDefs (14 languages), SyntaxHighlighter, EditorEngine
├── agent/                     # AgentForegroundService
└── ui/                        # navigation + 9 feature screens + shared components
```

**Flow:** `UI → ViewModel → Repository/Engine → Implementation` — the UI never touches DB, network, filesystem or processes directly (spec §68). DI is Hilt (spec §67). State is `StateFlow`/`UiState`-driven (spec §69).

## Build

Requirements: JDK 17+, Android SDK (platform 34, build-tools 34).

```bash
./gradlew assembleDebug      # debug APK  → app/build/outputs/apk/debug/
./gradlew test               # unit tests (highlighter, paths, secrets, permissions, markdown, DDG parser)
./gradlew lint               # Android lint
./gradlew assembleRelease    # needs signing config, see below
```

Or push this repository to GitHub — the included workflow `.github/workflows/android-build.yml` builds the debug APK on every push and uploads it as an artifact.

## Setup

1. Install & launch.
2. Settings → **AI Providers** → add an OpenAI-compatible endpoint (presets for OpenAI / Groq / OpenRouter / Ollama / LM Studio), paste your API key, press **Test**.
3. Create/import/clone a project and start working. Chat and Agent use the default provider.

## Terminal Architecture

```
Terminal UI (Compose, forced LTR)
      ↓
TerminalViewModel
      ↓
TerminalManager (session registry, multi-tab)
      ↓
ShellSession → ProcessBuilder("…/sh")   [persistent OS process]
      ↓
stdin/stdout/stderr pipes → line pump → ANSI-CSI strip → StateFlow
```

`run_command` (Agent) and the future PTY layer share the same `CommandRunner`/engine seams (spec §15). A JNI/NDK PTY can be added behind `TerminalEngine` without touching UI.

## Security Model

- **Keystore envelope encryption**: random per-install AES-256-GCM key in AndroidKeyStore encrypts all secrets; ciphertext-only persistence.
- **No secret logging**: HTTP clients attach keys per-request; nothing writes keys/tokens/passwords to Logcat.
- **Sandboxed filesystem**: every workspace path is resolved + verified inside the project root (Zip-Slip protected).
- **Permission gate**: dangerous shell commands and destructive file tools always require explicit user approval; policies configurable in code and session.
- **Secret scanner**: regex rules (OpenAI/GitHub/AWS/Google/JWT/private-keys/generic assignments) run before ZIP export and push; findings BLOCK the operation.

## Localization

All user-visible strings live in `values/strings.xml` (English) and `values-fa/strings.xml` (Persian). Default follows the system; override in Settings. RTL mirrors the UI automatically; code surfaces opt out via `ForceLtr`.

## Release

`assembleRelease` requires a real keystore (spec §47): add `keystore.properties` (git-ignored) and a signingConfig. Never commit keystores or passwords.

## Limitations (honest list, per spec §1/§16/§83)

- **No root access**: `/system`, other apps' private data and kernel are unreachable; the app operates entirely inside its own sandbox. Root Mode is *detected* but not required.
- **SSH git transport**: unavailable (no SSH agent without root); use HTTPS + token.
- **Terminal PTY**: sessions are pipe-based, not TTY-based; interactive full-screen TUIs (vim/htop) are not supported yet — the `TerminalEngine` seam is PTY-ready.
- **On-device builds**: `python`/`node`/compilers do not exist on stock Android; the Agent's `run_command` executes whatever exists in `/system/bin` (toybox applets, `sh`, `pm`, …). Local Gradle/Python builds require external toolchains (documented, not faked).
- **Upload system (§58–61)**: implemented as a provider-based seam with the workflow guarded by the secret scanner; **UPLOAD_NOT_CONFIGURED** is reported until the user supplies a real Upload URL/Key/Endpoint/Field name — no fake links are ever produced.
- **Minimap/split-view/multi-cursor**: not in v1; folding and minimap need a fully custom text field (roadmap).
