# Nimittam

An on-device AI chatbot for Android that runs Gemma 4 (E2B) locally using Google's LiteRT LM engine. Fully offline, privacy-first, with multimodal (text + image) support, streaming Markdown/LaTeX rendering, and conversation memory management.

---

## Features

- **On-Device LLM** — Runs Gemma 4 E2B (or any compatible `.litertlm` model) entirely on-device via CPU inference
- **Text & Vision Chat** — Send text messages and attach images (gallery or camera); the model can see and reason about them
- **Streaming Markdown + LaTeX** — Responses render in real-time with full Markdown and KaTeX math formula support
- **Conversation Persistence** — Full chat history saved as JSON; automatically restored on relaunch
- **Context Management** — Automatic pruning when approaching the token limit (~7K tokens), with regex-based fact extraction ("memories") preserved across sessions
- **Model Switching** — Load different `.litertlm` models from app assets or device storage
- **Dark / Light Theme** — Toggle between themes, persisted across sessions
- **Privacy-Focused** — 100% offline. No data ever leaves your device
- **Custom System Prompt** — Edit the system instruction to customize behavior

---

## Screenshots

![Chat screen](assets/image.png)
![Image attachment](assets/image-1.png)

---

## Installation

### For Developers

#### 1. Clone the repo

```bash
git clone https://github.com/vardhman-munde/nimittam-app.git
cd nimittam-app
```

#### 2. Open in Android Studio

- Require **Android Studio Meerkat** or newer
- Let Gradle sync complete and build successfully

#### 3. Add a model file

Place a `.litertlm` model in `app/src/main/assets/` (default: `gemma_4_e2b_it.litertlm`).

Download from HuggingFace:
```
https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm
```

#### 4. Run the app

Connect your device via USB and run from Android Studio.

### For End Users

Download the latest APK from the [Releases](https://github.com/vardhman-munde/nimittam-app/releases) page. You will also need a compatible `.litertlm` model file placed in a known location on your device.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose + Material 3 |
| Architecture | MVI (Unidirectional Data Flow) |
| LLM Engine | Google AI Edge LiteRT LM (`com.google.ai.edge.litertlm`) |
| Model | Gemma 4 E2B (`.litertlm` format, ~2.5 GB) |
| Markdown + Math | WebView + marked.js + KaTeX |
| Image Loading | Coil |
| Camera | CameraX |
| Persistence | JSON (manual) + SharedPreferences |

---

## Architecture

The app follows an **MVI (Model-View-Intent)** pattern:

```
UI (Composables) → ChatEvent → ChatViewModel → StateFlow<ChatUiState> → UI
```

- **State**: Immutable `ChatUiState` data class
- **Events**: `ChatEvent` sealed interface for all user actions
- **ViewModel**: `onEvent()` reducer updating state via `MutableStateFlow`
- **Effects**: `SharedFlow` for snackbars and confirmation dialogs

Data layer consists of manual `object` singletons (`ChatApi`, `ConversationStorage`, `ContextManager`, `ImageUtils`).

---

## License

This project is proprietary software. All rights reserved.

You may not use, copy, modify, distribute, or publish any part of this code without explicit written permission from the author.

For licensing inquiries, contact: nimittam.ai@gmail.com

See the [LICENSE](LICENSE) file for more details.
