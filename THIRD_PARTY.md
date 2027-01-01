# Third-party assets

Vendor glyphs in `app/src/main/res/drawable/ic_vendor_*.xml` are monochrome traces of the vendors' own marks. Trademarks belong to their owners and are used only to identify the model provider.

- [Simple Icons](https://github.com/simple-icons/simple-icons) (CC0-1.0): anthropic, gemini, meta, mistral, deepseek, qwen, moonshot, perplexity, minimax, bytedance, xiaomi, nvidia
- [Lobe Icons](https://github.com/lobehub/lobe-icons) (MIT, Copyright (c) LobeHub): openai, gemma, zai, xai, stepfun, cohere, microsoft

# Fonts

- [Google Sans](https://github.com/googlefonts/googlesans) (SIL OFL 1.1, Copyright 2025 The Google Sans Project Authors): `app/src/main/res/font/google_sans.ttf`, license text in `licenses/GoogleSans-OFL.txt`
- [Google Sans Flex](https://github.com/googlefonts/googlesans-flex) (SIL OFL 1.1, Copyright 2015 The Google Sans Flex Authors): `app/src/main/res/font/google_sans_flex.ttf`, a Latin subset with the width axis, license text in `licenses/GoogleSansFlex-OFL.txt`
- [Roboto Flex](https://github.com/TypeNetwork/Roboto-Flex) (SIL OFL 1.1, Copyright 2017 The Roboto Flex Project Authors): `app/src/main/res/font/roboto_flex.ttf`, a Cyrillic subset with the width axis, license text in `licenses/RobotoFlex-OFL.txt`

# Word lists

- [Stopwords ISO](https://github.com/stopwords-iso/stopwords-iso) (MIT, Copyright (c) 2020 Gene Diaz): `app/src/main/assets/recap/stopwords.txt`, merged and extended

# Cursors

- [Bibata Cursor](https://github.com/ful1e5/Bibata_Cursor) (GPL-3.0, Copyright (c) ful1e5): the Modern and Original arrow outlines (`left_ptr`) and their hotspot, drawn by the phone use overlay in `app/src/main/java/dev/huecoder/md3agent/feature/phoneuse/CursorShapes.kt`

# Sounds

- [Pixabay](https://pixabay.com) sound effects under the Pixabay Content License: soft app button tap sounds 2 and 5 by vadim_makes_sound, mouse click by universfield, in `app/src/main/res/raw/`

# Screenshots

- `docs/screenshots/assistant.png` and `docs/screenshots/phone-use.png` show a photograph by Cassidy James on Unsplash (CC0-1.0) behind the assistant

# Libraries

- [dyn4j](https://github.com/dyn4j/dyn4j) (BSD-3-Clause, Copyright (c) William Bittle): 2D physics for the avatar knockout and the about screen playground
- [jlatexmath-android](https://github.com/noties/jlatexmath-android) (GPL-2.0, JLaTeXMath): LaTeX formula rendering in replies

# Native binaries

- [PRoot](https://github.com/proot-me/proot) (GPL-2.0-or-later, Copyright (C) 2015 STMicroelectronics), [talloc](https://talloc.samba.org) (LGPL-3.0-or-later) and [libandroid-shmem](https://github.com/termux/libandroid-shmem) (BSD-3-Clause), prebuilt for aarch64 Android as packaged by [Termux](https://github.com/termux/termux-packages): `libproot.so`, `libproot-loader.so`, `libtalloc.so` and `libandroid-shmem.so` in `app/src/main/jniLibs/arm64-v8a/`, started by the Linux shell in `app/src/main/java/dev/huecoder/md3agent/system/shell/LinuxShell.kt` as separate processes

- [tinyasr](https://github.com/dkaraush/tinyasr) (GPL-3.0-or-later, by dkaraush, the speech recognition used by Telegram): on-device speech recognition built from the crate in `native/asr` and the JNI bridge in `app/src/main/cpp`; its language models are downloaded by the user from the project repository, they were trained on [YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0, ESPnet) and use [Silero VAD](https://github.com/snakers4/silero-vad) (MIT)

# Agent design

- [opencode](https://github.com/anomalyco/opencode) (MIT, Copyright (c) 2025 opencode): ideas behind the hidden working-style prompt layer chosen by model family, the `todo_write` and `edit_file` tools, cutting long tool output into a saved file, and the answer to unknown tool names; the texts are written anew, license text in `licenses/opencode-MIT.txt`
