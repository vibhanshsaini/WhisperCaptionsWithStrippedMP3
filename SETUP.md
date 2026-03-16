# Whisper Captioning App - Setup Guide

## Prerequisites
- Android Studio (Hedgehog or newer)
- Android NDK 26.1.10909125 (install via SDK Manager > SDK Tools > NDK)
- CMake 3.22.1 (install via SDK Manager > SDK Tools > CMake)
- Git
- Physical Android phone (API 26+)

## Setup Steps

### 1. Clone and initialize submodules
```bash
cd Claude-Mp3-Whisper-Captioning
git submodule update --init --recursive
```

### 2. Open in Android Studio
- Open the project folder in Android Studio
- Wait for Gradle sync to complete
- If prompted, install any missing SDK components

### 3. Generate Gradle Wrapper (if missing)
If `gradlew` / `gradlew.bat` are missing:
- Android Studio will auto-generate them on first sync
- Or run: `gradle wrapper --gradle-version 8.11.1`

### 4. Build and Run
- Connect your Android phone via USB (enable Developer Options + USB Debugging)
- Select your device in Android Studio
- Click Run (green play button)

### 5. First Launch
- Grant camera, microphone, and storage permissions when prompted
- The app will download the Whisper Base model (~148 MB) on first launch
- Wait for download to complete (requires internet)

## Architecture
- **Video Recording**: CameraX VideoCapture API
- **Audio Extraction**: FFmpeg-Kit (MP3 extraction from video)
- **Transcription**: whisper.cpp (on-device, via JNI) with Base model
- **UI**: Jetpack Compose with Material 3

## Troubleshooting

### NDK not found
Install NDK 26.1.10909125 from: Android Studio > Settings > SDK Manager > SDK Tools > NDK (Side by side)

### CMake errors
Install CMake from: Android Studio > Settings > SDK Manager > SDK Tools > CMake

### Build fails with ggml errors
Ensure submodules are initialized: `git submodule update --init --recursive`

### FFmpeg-Kit not found
The library is from Maven Central. Ensure internet access during Gradle sync.
