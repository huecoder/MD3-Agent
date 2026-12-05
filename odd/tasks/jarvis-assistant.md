# Jarvis Assistant

Objective: turn the md3-agent base into a Jarvis-style Android assistant: robust Gemini, OpenRouter fallback, seamless model failover, always-on wake word, direct intents, and a buildable APK.
Branch: `feat/jarvis-assistant`
Delivery: chained work-unit commits on the feature branch.
Runner: `JAVA_HOME=.toolchain/jdk17 ./gradlew :app:testDebugUnitTest` (baseline: 762 tests, 2 pre-existing failures).

## Specs

- S1: An OpenRouter provider works as a chat provider over the OpenAI-compatible wire. Default base URL `https://openrouter.ai/api/v1`. It is chat-only (no speech/transcription).
- S2: On an OpenRouter provider, the virtual model id `openrouterfree` resolves at request time to an available free model (input and output price both zero), preferring a model that supports tools. If no free model exists, the request fails with a clear error.
- S3: A failover chain is built per reply: the primary selection, then configured backup entries (enabled flag), then implicit fallbacks: a sibling Gemini flash model when a Gemini provider exists, and `openrouterfree` when an OpenRouter provider exists. Duplicates (same provider + model) collapse to one.
- S4: When the active model fails with a quota/rate-limit error (HTTP 429 or quota wording) before or during generation, the runner switches to the next chain model without resetting the message: already generated text is kept as `continuing` context, so text and voice continue the same reply.
- S5: Failover configuration is persisted: `enabled` plus an ordered list of `(providerId, modelId)` entries, read and updated through `SettingsRepository`.
- S6: `gemini-2.5-flash` and `gemini-2.5-flash-lite` requests do not error because of the request payload. Live verification requires an API key; payload stays covered by MockWebServer tests.
- S7: A foreground service listens for the wake word "Jarvis" while the device is locked or another app is open, and starts an assistant turn when detected. (Phase 3, pending)
- S8: `Jarvis, abre <app>` runs a direct Android intent without the UI-automation path. (Phase 4, pending)
- S9: The project builds a release/debug `.apk` after `AndroidManifest.xml`, Gradle, and platform 37 are verified. (Phase 5, pending)

## Tasks

- T1 `S1,S2` OpenRouter + `openrouterfree` resolution — inline — status: done
- T2 `S3,S4,S5` Failover chain, mid-reply continuation, persisted settings — inline — status: done (UI section in Chat settings)
- T3 `S6` Gemini 2.5 live payload verification — blocked on API key file
- T4 `S7` Wake-word foreground service — inline — status: done (platform STT; battery/OS limits documented)
- T5 `S8` Direct app intents — inline — status: done (`open_app` works without accessibility)
- T6 `S9` APK build and field test — inline — status: debug APK built; on-device test pending

## Log

### L1 — user request (verbatim)

> `/home/edar/Descargas/plan_jarvis_opencode.md`
>
> luego: `tengo la clave del api de gemini y openrouter, quiero q hagas lo mas cercano que pido en el archivo del md , y tu tienes que agregar las funciones que te indica pero has lo mas cercano y que sea eficiente`

### L2 — environment

- Cloned `https://github.com/huecoder/md3-agent.git` into `/home/edar/estudio/md3-agent` (repo is a mature Android app, not a skeleton).
- Provisioned SDK platform 37.0 + build-tools 37 into `.toolchain/android-sdk`; `local.properties` points at it.
- Baseline `:app:testDebugUnitTest`: 762 tests, 2 pre-existing failures:
  - `FileLibraryTest > a delete that cannot be done says what failed and why`
  - `AppLanguageTest > stepping wraps around the list`
- Audited: Gemini wire exists (`llm/wire/GeminiChatWire.kt`), no failover (`ReplyRetry` treats 429 as terminal), wake word absent (`AssistantRecognitionService` stub), direct `open_app` parsing exists in `tools/phone`.

### L3 — T1/T2 implemented (2026-12-04)

- `data/models/OpenRouter.kt`: `openrouterfree` sentinel, `isOpenRouter()`, free-model selection (tool support > context).
- `ModelCatalog.resolveModelId()` resolves the sentinel against the provider's live/cached model list; `freeModel()` and `freeModels()` added.
- `data/settings/FailoverSettings.kt` + `AppSettings.failover` + `SettingsRepository.updateFailover`.
- `conversation/FailoverPlan.kt`: primary -> configured backups -> implicit Gemini (3.6 <-> 2.5) -> `openrouterfree`, deduplicated.
- `ConversationRunner`: resolves the chain, switches model on quota/non-retryable failure and reopens the same message so text (and voice, which follows the same stream) continues.
- `ReplyRetry.isQuota()` / `shouldSwitch()`.
- Settings UI: OpenRouter preset in the provider editor; Backups section in Chat settings (enable switch, add/remove backup models).
- Tests: `OpenRouterTest` (5), `FailoverPlanTest` (4), `ReplyRetryTest` (+2). Full suite 773 tests, same 2 pre-existing failures.

### L4 — pending human input

- Gemini 2.5 live debugging needs the real key. Do not paste it in chat: save it to `/home/edar/estudio/.secrets/gemini.key` and OpenRouter to `/home/edar/estudio/.secrets/openrouter.key` (or export `GEMINI_API_KEY` / `OPENROUTER_API_KEY`), then tell me.

### L5 — T4/T5/T6 (2026-12-04)

- T5: `PhoneControl.openAppDirect()` launches a launcher intent with the app context; `PhoneActionTool` uses it when accessibility is off. Complex UI flows still go through the existing automation.
- T4: `WakeWordService` (microphone foreground service + persistent notification) runs a continuous `SpeechRecognizer` loop and detects the phrase via the pure `WakePhrase` matcher, then opens the assistant. Toggle in Voice settings. Manifest gained `FOREGROUND_SERVICE_MICROPHONE` and the `microphone` service type.
  - Honest limit: Android forbids a truly always-on microphone. Each recognition session ends; battery savers and background-start rules may stop the loop. A dedicated local engine (e.g. Sherpa/Porcupine + model) is the only way past this.
- Tests: `WakePhraseTest` (4). Full suite 777 tests, same 2 pre-existing failures.
- T6: `:app:assembleDebug` succeeds → `app/build/outputs/apk/debug/app-debug.apk` (~95 MB).

### L6 — Live verification with real keys (2026-12-04)

- OpenRouter: `GET /models` returns 12 `:free` models; `bestFreeModel()` picks `particle-ai/particle-1:free`; a real chat completion returns `OK`.
- Gemini root cause found: `gemini-2.5-flash` and `gemini-2.5-flash-lite` now return **404 "no longer available to new users"**. No payload change can fix them. `gemini-3.6-flash` and `gemini-3.5-flash-lite` accept the app's exact SSE payload (systemInstruction, `parametersJsonSchema` function declarations, `thinkingLevel`) and return a `functionCall` correctly.
- Fixes applied:
  - `FailoverPlan.GEMINI_BACKUP_MODEL` = `gemini-3.5-flash-lite`; a flash-lite primary fails over to `gemini-3.6-flash`.
  - `VoiceSettings.defaultTranscriptionModel(GEMINI)` = `gemini-3.5-flash-lite`.
  - `RetiredModels` filters `gemini-2.5-flash*` text models out of the Gemini catalog, while keeping `-image` and `-tts`.
- Tests: `RetiredModelsTest` (2) + updated `FailoverPlanTest`. Full suite 779 tests, same 2 pre-existing failures.
- APK rebuilt: `app/build/outputs/apk/debug/app-debug.apk` (~98 MB).

### L7 — User feedback 2026-12-04: remove always-on wake word, route direct vs UI

- The microphone cycling came from the wake-word service loop. Removed `WakeWordService`, `WakePhrase`, its tests, the microphone FGS permission/service from the manifest, the Voice settings toggle, and the strings. Voice input stays as before (assistant gesture / in-app mic).
- Routing is decided by the assistant through the phone tool prompt: simple "open app / open page" uses `phone_action` `open_app` with a native intent and no screen reading; tasks inside WhatsApp/TikTok (search, send, play, navigate) use the `phone_screen` + `phone_action` accessibility loop.
- `DirectTargets` also recognizes URLs (bare domains get `https://`), launched with `ACTION_VIEW` both with and without accessibility.
- Tests: `DirectTargetsTest` (3). Full suite 778 tests, same 2 pre-existing failures. APK rebuilt.

### L8 — Deterministic pre-router for "open X" (2026-12-04)

- `DirectCommandRouter` (pure) recognizes a plain open request at the start of the message in Spanish/English ("abrí", "abre", "abrime", "open", "launch"...), strips articles and "por favor", and rejects anything that also asks for another action ("y mandá...", "buscá...").
- `DirectCommands` launches it through `PhoneControl.openAppDirect` and returns a localized reply; `ConversationRunner.send` appends that reply and skips the model call. If no app/URL matches or the phone tool is OFF, it falls back to the normal LLM path.
- Tests: `DirectCommandRouterTest` (2). Full suite 780 tests, same 2 pre-existing failures. APK rebuilt.

### L9 — Fixed the two pre-existing test failures (2026-12-04)

- `FileLibraryTest`: asserted the English OS text "Not a directory", but the JVM localizes that message (here: "No es un directorio"). It now checks the reason, a non-blank detail and the failing name.
- `AppLanguageTest`: expected `GERMAN` to wrap before `RUSSIAN`, stale since `CHINESE_SIMPLIFIED` was added at the end. It now derives the expected wrap from `AppLanguage.entries`.
- Both are test-only fixes; production behavior is unchanged. Full suite is now green (780 tests).
