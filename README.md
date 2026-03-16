# Whisper Captioning

An Android app that records video, extracts audio, and generates on-device transcripts using [whisper.cpp](https://github.com/ggml-org/whisper.cpp) — no cloud APIs required.

## Features

- **Video Recording** — Record video using CameraX with the back camera (HD quality). Saved to `Movies/WhisperCaptioning/` in your gallery.
- **Audio Extraction** — Automatically extracts the audio track as M4A (AAC) and saves it to `Music/WhisperCaptioning/`.
- **On-Device Transcription** — Uses the Whisper Base model (~148 MB) running entirely on-device via whisper.cpp with ARM-optimized JNI. No internet needed after initial model download.
- **Real-Time Progress** — Step-by-step UI shows saving, extracting, and transcribing progress.

## Tech Stack

| Layer | Technology |
|---|---|
| UI | Kotlin + Jetpack Compose (Material 3) |
| Video | CameraX VideoCapture + Recorder API |
| Audio | Android MediaExtractor + MediaCodec + MediaMuxer |
| Transcription | whisper.cpp via JNI (C/NDK) with ARM NEON optimizations |
| Model | Whisper Base (`ggml-base.bin`, ~148 MB, downloaded on first launch) |

## Architecture

```
UI (Compose) → MainViewModel (StateFlow) → {VideoRecorder, AudioExtractor, WhisperContext}

Pipeline: Record → Save Video → Extract Audio → Decode to 16kHz WAV → Transcribe → Display
```

## Prerequisites

- Android Studio (Hedgehog or newer)
- Android NDK **26.1.10909125** (SDK Manager → SDK Tools → NDK Side by side)
- CMake **3.22.1** (SDK Manager → SDK Tools → CMake)
- Git
- Physical Android phone (API 26+ / Android 8.0+)

## Setup

```bash
# 1. Clone
git clone https://github.com/vibhanshsaini/Whisper-Captions-With-Stripped-MP3.git
cd Whisper-Captions-With-Stripped-MP3

# 2. Initialize whisper.cpp submodule
git submodule update --init --recursive

# 3. Open in Android Studio, sync Gradle, then Run on your phone
```

## First Launch

1. Grant camera, microphone, and storage permissions when prompted
2. Wait for the Whisper Base model to download (~148 MB, one-time)
3. Tap the red record button to start recording
4. Tap stop — the app will save the video, extract audio, and transcribe automatically

## Project Structure

```
app/src/main/
├── cpp/
│   ├── CMakeLists.txt          # NDK build (compiles whisper.cpp + ggml)
│   ├── whisper-jni.c           # JNI bridge (init, transcribe, free)
│   └── whisper.cpp/            # Git submodule (ggml-org/whisper.cpp)
├── java/com/captioning/app/
│   ├── MainActivity.kt
│   ├── ui/                     # Compose UI (MainScreen, CameraPreview, etc.)
│   ├── viewmodel/              # MainViewModel (pipeline orchestrator)
│   ├── whisper/                # WhisperContext (JNI wrapper) + ModelManager
│   ├── media/                  # VideoRecorder, AudioExtractor, MediaSaver
│   └── util/                   # AudioConverter (WAV → FloatArray)
└── res/                        # Resources (themes, strings, icons)
```

## Troubleshooting

| Problem | Solution |
|---|---|
| NDK not found | Install NDK 26.1.10909125 via SDK Manager → SDK Tools |
| CMake errors | Install CMake 3.22.1 via SDK Manager → SDK Tools |
| ggml build errors | Run `git submodule update --init --recursive` |
| Model download fails | Check internet connection; the model is ~148 MB from Hugging Face |
| App crashes on transcribe | Ensure `android:largeHeap="true"` is in AndroidManifest (already set) |

## License

MIT
