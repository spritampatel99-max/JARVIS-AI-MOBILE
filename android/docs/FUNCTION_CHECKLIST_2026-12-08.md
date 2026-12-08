# JARVIS-AI-MOBILE — Every-Function Checklist (2026-12-08)

> **Update later on 2026-12-08:** OpenCode was added as the default (first) cloud provider and every provider card gained a Sign in button (8 providers now; tool/feature counts below unchanged). The app also gained Android 11–13 support (`minSdk 30` with SDK guards) and launches on a physical Android 11 device; see `docs/AUDIT_2026-12-08.md`.

Repo `spritampatel99-max/JARVIS-AI-MOBILE` @ `a0bd2d5`. Checked against code (not just docs):
`FeatureCatalog`, `NativeCommands` matcher, `ToolRegistry` wiring in `AppContainer`,
`AccessKey` enum, UI screens, and `STATUS.md`'s "Not built" list. Core suite re-run locally
today: **1,168 tests pass** (`:core:test`). `:app:assembleDebug` builds.

**Status legend**
- **Code** — implemented / partial / planned-only
- **Core tests** — test files referencing the tool (wire name or class name); the whole
  `:core` suite passes, but app-module Android glue has **no tests at all** (0 test files in `:app`)
- **Device** — verified on a real phone. **None** of the app's functions are device-verified:
  the app has never run on a phone (STATUS.md), it cannot install on the Android 11 test device
  (`minSdk 34`), and its test build crashes at launch there. Every "Device" cell below is ✗ unless stated.
  (Manual WhatsApp/YouTube actions done via `adb` this session are *not* JARVIS functions and don't count.)

---

## A. Catalog features (26) — `core/.../features/Features.kt`

| # | Feature | Readiness | Needs (main gate) | Code | Core tests | Device |
|---|---|---|---|---|---|---|
| 1 | AI Assistant (chat → planner → tools) | Available | Cloud key + internet (until local model) | ✓ | ✓ (planner/executor suites) | ✗ |
| 2 | Local AI Lab (on-device Gemma) | **Planned (Phase 4)** | — | ◐ Models screen + download manager exist; runtime is opt-in source set (`src/litert`), **never compiled in default build**, empty engine in `src/noLocal` | ◐ (model mgmt logic) | ✗ |
| 3 | Cloud AI Integration (Gemini/Groq/OpenRouter/OpenAI/Claude/Mistral/custom endpoint, ordered fallback) | Available | Own API key(s) + internet | ✓ providers + router + fallback | ✓ (provider tests, mock HTTP) | ✗ (no key tested) |
| 4 | Voice Assistant (mic button STT + spoken replies) | Available | Mic permission; STT/TTS engine on phone | ✓ core voice logic + Android recogniser/TTS | ✓ voice suites | ✗ |
| 5 | Hands-Free Assistant ("Jarvis" wake word, Vosk default / Porcupine optional) | Available | Mic + notifications (+overlay opt); Vosk model ~40 MB download for offline | ✓ service + floating card + shield | ✓ detector logic | ✗ (new Vosk unheard on a phone) |
| 6 | Notification Intelligence (read/dismiss notifications, banking excluded) | Available | Notification access | ✓ listener + tools | ✓ | ✗ |
| 7 | Device Control (flashlight, alarm, links, YouTube, device info, time; +accessibility screen/nav) | Available | Alarm perm; accessibility optional | ✓ | ✓ | ✗ |
| 8 | Application Launcher | Available | Overlay optional (background launch) | ✓ | ✓ | ✗ |
| 9 | Phone Assistant (find contact, call with read-back countdown/confirm) | Available | Contacts (+ call perm optional) | ✓ | ✓ (call suites) | ✗ (deprecated answer/end APIs on A14+) |
| 10 | WhatsApp Assistant (unread count via chat list, read notifications, prepare message, optional auto-Send) | Available | Contacts/notification access/accessibility optional | ✓ logic; **UI markers guessed, never checked on a real WhatsApp** | ✓ parser tests (fixture rows) | ✗ |
| 11 | SMS Assistant (prepare + open messaging app, never silent-send) | Available | Contacts optional | ✓ | ✓ | ✗ |
| 12 | Mobile Data Monitor (today/week/month, per-app) | Available | Usage access | ✓ Android counters reader | ✓ maths tests | ✗ (numbers never compared to Settings) |
| 13 | Automation Studio (scheduled routines: add task/note/notification only; delete+recreate to edit) | Available | Notifications/exact alarms optional | ✓ scheduler + store | ✓ (mutation-checked) | ✗ |
| 14 | File Manager | **Planned (Phase 5)** | SAF picker | ▣ Listed only, cannot be selected | — | — |
| 15 | Document Intelligence (import/search txt/md/csv/html/docx/pdf) | **Planned (Phase 6)** | File Manager + AI Assistant | ▣ Listed only | — | — |
| 16 | Research and Web (weather, Wikipedia, Gemini-grounded answer) | Available | Internet; web answer also Gemini key | ✓ | ✓ (mock HTTP) | ✗ |
| 17 | AI Memory ("remember that…", on-phone only, deletable) | Available | AI Assistant | ✓ memory store/commands | ✓ | ✗ |
| 18 | Smart Planner (tasks/notes/reminders + daily overview) | Available | Notifications/exact alarms optional | ✓ productivity tools | ✓ | ✗ |
| 19 | Offline Knowledge (Kiwix .zim Wikipedia, zstd/xz) | Available | Pack download once | ✓ reader + tools | ✓ (offline suites) | ✗ |
| 20 | Custom Agent Creator (plain-language builders from low-risk tools, approve-before-run) | Available | AI Assistant | ✓ blueprint/validator/runtime | ✓ agent suites | ✗ |
| 21 | Security Center (permission review, key status, "not checked" list; activity log in Logs tab) | Available | — | ✓ | ✓ (security-review suites) | ✗ |
| 22 | Offline Preparation Center (what works offline + storage self-test) | Available | — | ✓ readiness + storage calculator | ✓ | ✗ |
| 23 | Personal Routines (morning/evening steps read aloud, steps never executed) | Available | Notifications/exact alarms optional | ✓ store + read/list tools | ✓ | ✗ |
| 24 | Multilingual Assistant (EN/HI listen + reply language per-app) | Available | Phone STT must support Hindi | ◐ Speech/reply language ✓; **UI text is hard-coded English** (315 literals, 0 `stringResource`, HI strings.xml = 2) | ✓ language logic | ✗ |
| 25 | Adaptive Dashboard (home shortcuts from twice-used requests, on-phone counting only) | Available | — | ✓ shortcut store | ✓ | ✗ |
| 26 | Bluetooth Companion (announce connect, read notifications, one-tap hands-free) | Available | Bluetooth connect (+ listener/notifications optional) | ✓ receiver + announcer | ✓ logic | ✗ (notification-tap start flow unverified) |

**Totals: 26 features — 23 Available, 3 Planned (Local AI Lab, File Manager, Document Intelligence).**

## B. All 57 registered tools — native (no-AI) vs AI/UI-only

Native = reachable from `NativeCommands` phrases with no AI model. "Test refs" = core test files
mentioning the wire name or tool class (suite passes overall; refs are a floor, not coverage %).

| Tool | Native | Main gate to work | Test refs |
|---|---|---|---|
| flashlight | ✓ | Torch hardware | 10 |
| set_alarm | ✓ | Clock app handler | 6 |
| open_url | ✓ | Browser/handler | 5 |
| open_youtube | ✓ | YouTube app/browser | 6 |
| get_device_info | ✓ | None | 1 |
| get_time | ✓ | None | 1 |
| calculate | ✓ | None | 1 |
| convert_units | ✓ | None | 1 |
| random_pick | ✓ | None | 1 |
| open_maps | ✓ | Maps/handler | 1 |
| set_brightness | ✓ | Modify-system-settings access | 1 |
| set_sound_mode | ✓ | DND access (silent) | 1 |
| open_settings | ✓ | Opens page (27 pages) | 1 |
| dismiss_alarm | ✓ | Clock app | 1 |
| payment_mode | ✓ | None (disables accessibility + stops hands-free) | 1 |
| copy_to_clipboard | ✓ | None | 1 |
| count_apps | ✓ | None | 1 |
| check_access | ✓ | None | 1 |
| open_app | ✓ | None (overlay opt. for background) | 3 |
| set_timer | ✓ | Clock app | 1 |
| media_control | ✓ | Media session exists | 1 |
| compose_email | ✓ | Email app (prepare only) | 2 |
| open_camera | ✓ | Camera app | 1 |
| send_sms | ✓ | Messaging app (prepare only, never silent) | 5 |
| send_whatsapp | ✓ | WhatsApp (prepare/open chat) | 5 |
| call_contact | ✓ | Contacts + call perm/dialer fallback | 7 |
| call_number | ✓ | Call perm/dialer fallback | 3 |
| answer_call | ✓ | Answer-calls perm (deprecated APIs) | 3 |
| end_call | ✓ | Answer-calls perm (deprecated APIs) | 3 |
| read_screen | ✓ | **Accessibility** | 1 |
| screen_scroll | ✓ | **Accessibility** | 1 |
| phone_navigate | ✓ | **Accessibility** (7 actions) | 2 |
| tap_on_screen | ✓ | **Accessibility + Tap-and-type switch** | 2 |
| type_text | ✓ | **Accessibility + Tap-and-type switch** | 2 |
| read_notifications | ✓ | **Notification access** | 2 |
| clear_notifications | ✓ | **Notification access** | 1 |
| read_whatsapp_unread | ✓ | **Notification access** | 3 |
| count_whatsapp_unread | ✓ | **Accessibility** (opens WhatsApp, reads rows; markers unverified) | 1 |
| play_on_youtube | ✓ | **Accessibility + Tap-and-type** (search opens without) | 2 |
| get_weather | ✓ | Internet | 1 |
| offline_lookup | ✓ | Downloaded/imported .zim pack | 1 |
| check_for_updates | ✓ | Internet (checks, never installs) | 1 |
| list_routines | ✓ | None | 1 |
| read_routine | ✓ | None | 1 |
| add_task | – (AI/UI) | None | 4 |
| add_note | – (AI/UI) | None | 2 |
| add_reminder | – (AI/UI) | Notifications/exact alarms opt. | 2 |
| daily_overview | – (AI/UI) | None | 2 |
| show_notification | – (AI/UI) | Post notifications | 0* |
| notify_overview | – (AI/UI) | Post notifications | 0* |
| create_routine | – (AI/UI, by design) | Notifications/exact alarms opt. | 0* |
| delete_routine | – (AI/UI, by design) | None | 0* |
| notify_routine | – (AI/UI) | Post notifications | 0* |
| wiki_lookup | – (AI/UI) | Internet | 1 |
| web_answer | – (AI/UI) | Internet + Gemini key | 1 |
| get_data_usage | – (AI/UI) | **Usage access** | 0* |
| operate_phone | – (AI/UI) | **Accessibility + tap-and-type + operator switch + AI provider** | 1 |

\* 0 direct name references in tests. The underlying stores/logic are tested (routine store,
productivity store, data-usage maths suites pass); the thin tool wrappers themselves have no
direct test — and there are **no `:app` tests at all** for any Android glue.

**Totals: 57 tools — 44 native (no-AI), 13 AI/UI-only. 51/57 have direct test references; 6 have none (above).**

## C. No-AI native command groups (32 matchers → 44 tools)

Lead phrases (5): WhatsApp unread count · read WhatsApp unread · send SMS/WhatsApp · compose email · type text.
Main chain (14): flashlight · YouTube · camera · timer · media · alarm · website · device info · time/date ·
weather · calls · phone (updates, navigate×7, scroll, read screen, read/clear notifications, tap) · offline lookup · open app.
On-phone chain (13): calculator · unit converter · random pick · brightness · sound mode ·
Settings pages (**27 pages**, 48 spoken aliases) · dismiss alarm · payment mode · routines list/read ·
Maps · count apps · check access · clipboard.
Matcher is deliberately strict (whole-sentence shapes only; chained commands joined by "and then" also match).

## D. Screens / surfaces (all implemented in Compose, none device-verified)

Main: Home (orb + adaptive shortcuts) · Chat (+mic button, barge-in logic) · AgentChat ·
Tools catalog · Logs (audit log) · Setup wizard (welcome → provider/key → voice → access → test).
Prefs sub-pages (16): On-device models · Cloud AI (keys, Load models, Test) · Access (14 keys, below) ·
Hands-free · Bluetooth · Phone control (screen access, tap/type + operator switches, never-read list) ·
Offline library · Agents · Memory · Planner · Automations · Routines · Mobile data · Nightly review ·
Offline & readiness · Security review. Appearance: light/dark/system theme (light theme never viewed on a phone).

## E. Access keys / permissions (14) — `AccessChecks`

Notifications · Run in background (battery exemption) · Microphone · Contacts · Phone calls ·
Answer/end calls · Exact alarms · Display over other apps · Usage access · Phone control (Accessibility) ·
Nearby devices (Bluetooth) · Modify system settings · Do-not-disturb access · Read notifications.
Runtime permissions use Android dialogs; SPECIAL ones open the exact Settings page. Every one
is off until the person allows it; states shown are read back from Android, not assumed.

## F. Mentioned but NOT built

Planned features: **Local AI Lab** engine in default builds (Phase 4; download UI exists, runtime opt-in/uncompiled),
**File Manager** (Phase 5), **Document Intelligence** (Phase 6).
Deliberately not built (per STATUS.md): coordinate taps/swipes/gestures, photo editing, ringtone setting,
silent Wi-Fi/Bluetooth/airplane/data toggles (opens Settings instead), self-modifying code or silent
self-update, streaming replies, Live Updates notifications, floating orb, custom wake word, signed
release APK, WorkManager, editing an existing automation (delete + recreate), on-device AI answering
chat in the default build.

## G. Known-broken / risky today (from this session's device test + code inspection)

1. **Android 11–13 (API 30–33): app cannot run** — `minSdk 34` blocks install; test build crashes at
   launch (`NoSuchMethodError` @ `AndroidDeviceAnalyzer.kt:95`); 24 unguarded NewApi calls (lint).
2. **Banking/payment apps close** with accessibility service on (system-visible) and/or floating card
   over them; shield blocklist misses e.g. Google Pay (`…files.payout`), Kotak. See `docs/PAYMENT_APPS.md`.
3. **ScreenTools fragility:** no gestures by design; tap = label-node click only; WhatsApp/YouTube
   markers guessed from general knowledge, never checked against real apps (structure dumps taken
   2026-12-08 show current IDs mostly still align: `conversations_row_contact_name/_message_count`,
   YouTube `results` rows with duration descriptions — but rows/container selection is brittle).
4. **CI masking:** workflow runs only on `ci/**` or manually; lint/16 KB failures don't fail the run.

## Verdict

Everything claimed "Available" exists in code and its core logic is well tested (1,168 tests).
**Nothing has been verified on a real phone.** The three enhancements agreed 2026-12-08
(banking shield, ScreenTools reliability/diagnostics, restricted-settings guidance) address
G2–G4; the Android 11–13 compatibility decision (G1) blocks testing any of it on the owner's phone.
