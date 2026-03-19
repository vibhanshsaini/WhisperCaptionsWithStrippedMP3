# Whisper Captioning

An Android app that records video, extracts audio, and generates on-device transcripts using [whisper.cpp](https://github.com/ggml-org/whisper.cpp) — no cloud APIs required.

## Features

- **Video Recording** — Record video using CameraX with the back camera (HD quality). Saved to `Movies/WhisperCaptioning/` in your gallery.
- **Audio Extraction & Encoding** — Automatically extracts the audio track into raw PCM, and encodes it directly to an MP3 file using the `shine` encoder, saved to `Music/WhisperCaptioning/`.
- **On-Device Transcription** — Uses the Whisper Base model (~148 MB) running entirely on-device via whisper.cpp with ARM-optimized JNI. No internet needed after initial model download.
- **SRT Generation** — Automatically builds an `.srt` subtitle file from the transcribed audio segments and saves it to your `Downloads` folder.
- **Unified Media Browser** — A single, integrated UI list that displays all generated files (MP4, MP3, SRT) grouped by session in collapsible sections.
- **Generation Timings** — Displays exact processing times for MP3 extraction and SRT generation relative to the end of the recording step.

## Tech Stack

| Layer | Technology |
|---|---|
| UI | Kotlin + Jetpack Compose (Material 3) with Expandable Lists |
| Video | CameraX VideoCapture + Recorder API |
| Audio | Android MediaExtractor + MediaCodec |
| Encoding & Transcription | `shine` MP3 Encoder + `whisper.cpp` via unified JNI (C/NDK) with ARM NEON optimizations |
| Model | Whisper Base (`ggml-base.bin`, ~148 MB, downloaded on first launch) |

## Architecture

```text
UI (Compose)
 └── MainViewModel (StateFlow)
      ├── VideoRecorder
      ├── AudioExtractor
      ├── SrtGenerator
      ├── AudioDurationStore (SharedPreferences)
      └── WhisperContext (JNI)

Pipeline: Record → Decode PCM → Encode MP3 & Save → Conver to 16kHz WAV → Transcribe → Generate & Save SRT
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

# 2. Initialize whisper.cpp and shine submodules
git submodule update --init --recursive

# 3. Open in Android Studio, sync Gradle, then Run on your phone
```

## First Launch

1. Grant camera, microphone, and storage permissions when prompted
2. Wait for the Whisper Base model to download (~148 MB, one-time)
3. Tap the red record button to start recording
4. Tap stop — the app will save the video, extract audio, and transcribe automatically

## Project Structure

```text
app/src/main/
├── cpp/
│   ├── CMakeLists.txt          # NDK build (compiles whisper.cpp + shine + ggml)
│   ├── whisper-jni.c           # Whisper JNI bridge (init, transcribe, free)
│   ├── shine-jni.c             # Shine JNI bridge (MP3 encoding)
│   ├── whisper.cpp/            # Git submodule (ggml-org/whisper.cpp)
│   └── shine/                  # Git submodule (toots/shine MP3 encoder)
├── java/com/captioning/app/
│   ├── MainActivity.kt
│   ├── ui/                     # Compose UI (Unified media lists, animations)
│   ├── viewmodel/              # MainViewModel (pipeline orchestrator)
│   ├── whisper/                # WhisperContext (JNI wrapper) + ModelManager
│   ├── media/                  # VideoRecorder, AudioExtractor, Mp3Encoder, MediaSaver
│   ├── data/                   # AudioDurationStore, MediaRepository
│   └── util/                   # AudioConverter (WAV format), SrtGenerator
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
