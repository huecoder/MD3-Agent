<h1 align="center">
  <img src="docs/header.svg" alt="MD3 Agent" width="563">
</h1>

<p align="center">
  Open-source AI assistant for Android.
</p>

<p align="center">
  <a href="https://github.com/huecoder/MD3-Agent/releases/latest">Download APK</a> ·
  <a href="#install">Install</a> ·
  <a href="#build">Build</a>
</p>

<p align="center">
  <a href="https://github.com/huecoder/MD3-Agent/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/huecoder/MD3-Agent?style=flat-square"></a>
  <a href="https://github.com/huecoder/MD3-Agent/blob/main/LICENSE"><img alt="GPL v3" src="https://img.shields.io/badge/license-GPLv3-blue?style=flat-square"></a>
  <img alt="Android 10+" src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white">
  <img alt="Kotlin 2.4" src="https://img.shields.io/badge/Kotlin-2.4-7F52FF?style=flat-square&logo=kotlin&logoColor=white">
</p>

<p align="center">
  <img src="docs/screenshots/new-chat.png" width="32%" alt="New chat">
  <img src="docs/screenshots/assistant.png" width="32%" alt="Assistant overlay">
  <img src="docs/screenshots/phone-use.png" width="32%" alt="Phone use">
</p>
<p align="center">
  <img src="docs/screenshots/chats.png" width="32%" alt="Chats">
  <img src="docs/screenshots/chat-code.png" width="32%" alt="Code reply">
  <img src="docs/screenshots/diff.png" width="32%" alt="File diff">
</p>

<p align="center">
  <img src="docs/screenshots/chat-chart.png" width="24%" alt="Chart">
  <img src="docs/screenshots/models.png" width="24%" alt="Model picker">
  <img src="docs/screenshots/agents.png" width="24%" alt="Agents">
  <img src="docs/screenshots/editor-tutor.png" width="24%" alt="Agent editor">
</p>

## Features

- **Phone use**: lets models operate your phone with screenshots and pauses for user input, through accessibility, Shizuku, or root.
- **Background screens**: on Android 13+ with Shizuku or root, agents work in apps on their own screen while you keep using the phone.
- **Subagents**: helpers that work in parallel, each with its own context, tools, and screen.
- **Models**: ChatGPT sign-in or API keys for OpenAI, Anthropic, Gemini, and OpenAI-compatible servers.
- **Assistant & voice**: assistant overlay, offline speech recognition, and cloud voice.
- **Agent runtime**: context compaction, tool permissions, lock-screen protection, file diffs with revert, background commands, and retries.
- **Extensions**: MCP servers, Skills, bundled Python, and shell access.

<details>
<summary>Built-in tools (39)</summary>

| Tool | Description | Default |
|---|---|---|
| `web_search` | Web search | Auto |
| `read_webpage` | Read web pages | Auto |
| `get_weather` | Current weather and forecast | Auto |
| `read_screen` | Read overlay host app | Auto |
| `phone_screen` | Read screen elements | Auto |
| `phone_screenshot` | Capture screen or region | Auto |
| `phone_action` | Tap, type, scroll, swipe, open apps | Ask |
| `phone_handoff` | Pause for user input | Auto |
| `show_ui` | Quick-reply chips and buttons | Auto |
| `show_chart` | Line, bar, or pie chart | Auto |
| `show_diagram` | Flow diagram | Auto |
| `ask_user` | Multiple-choice prompt | Auto |
| `use_skill` | Load an installed skill | Auto |
| `todo_write` | Task list | Auto |
| `run_subagent` | Hand a task to a subagent | Auto |
| `run_swarm` | Run one task over a list | Ask |
| `check_subagents`, `stop_subagent` | Check or stop subagents | Auto |
| `memory_save`, `memory_update`, `memory_delete`, `memory_search` | Long-term memory | Auto |
| `run_command` | Shell command | Ask |
| `stop_command` | Stop background command | Auto |
| `run_python` | Run Python script | Ask |
| `list_files`, `read_file` | Browse and read files | Auto |
| `write_file`, `edit_file` | Write and edit files | Ask |
| `send_files` | Attach files to chat | Auto |
| `set_reminder`, `list_reminders`, `cancel_reminder` | Local reminders | Auto |
| `set_alarm`, `set_timer` | Alarm or timer | Auto |
| `list_chats`, `read_chat`, `search_messages` | Query other chats | Auto |
| `export_chat` | Export chat as Markdown | Ask |

</details>

## Install

Download the APK from [Releases](https://github.com/huecoder/MD3-Agent/releases/latest) (Android 10+, `arm64-v8a`), install it, and configure a provider in **Settings → Models**.

APK SHA-256:
```
a269959f24a0b8816fbcf313dff1641a0b16a505b2acb8e8701f92a688e411e5
```

> [!WARNING]
> **Play Protect** may block the APK because of the optional accessibility permission — disable **Scan apps with Play Protect** in Google Play to install.
> On Android 13+, if the accessibility toggle is greyed out, open **App info → ⋮ → Allow restricted settings**.
>
> Details and screenshots: [docs/troubleshooting.md](docs/troubleshooting.md)

## Build

```bash
git clone https://github.com/huecoder/MD3-Agent.git
cd MD3-Agent
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Requires JDK 17, Rust (`aarch64-linux-android`), and Android SDK 37. Python 3.13 is optional.

## License

GPL-3.0 — [LICENSE](LICENSE) · [THIRD_PARTY.md](THIRD_PARTY.md)
