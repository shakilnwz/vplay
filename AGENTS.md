# VR Player (VPlay): Dual-Platform (Kotlin Material You Native Android + Web)

## Project Overview

High-performance, mobile-friendly 3D-to-2D VR flatten video player supporting SBS (Side-by-Side) 360°, 180°, flat 2D, and portrait swipe playback across two platforms:

1. **Android Native App (`android/`)**: Built in **Kotlin** using **Jetpack Compose + Material You (Material 3 Dynamic Color)**, **Media3 ExoPlayer**, and **OpenGL ES 3.0**. Delivers hardware-accelerated decoding (`SurfaceTexture` zero-copy OES external texture), 60fps spherical/dome/flat flattening shaders, `SensorManager` rotation-vector head tracking, MediaStore device library + Storage Access Framework (SAF) folder browsing, and Coil video thumbnails.
2. **Web App (`src/`)**: Built with **Vue 3 + TypeScript + Three.js + Tailwind CSS + Vite**. Provides browser playback and desktop support.

---

## Architecture & Subsystems

```
vr-player/
├── android/                                         # Kotlin + Compose Material You Native Android App
│   ├── app/
│   │   ├── build.gradle.kts                         # AGP 8.7.3, Kotlin 2.0.21, Compose BOM, Media3 1.5.1, Coil 2.7.0
│   │   └── src/
│   │       ├── main/
│   │       │   ├── AndroidManifest.xml              # Media permissions, GLES 3.0, configChanges, ACTION_VIEW
│   │       │   └── java/com/snxz/vplay/
│   │       │       ├── MainActivity.kt              # Edge-to-edge host, SAF/file/permission launchers
│   │       │       ├── VPlayApplication.kt          # Coil ImageLoader with VideoFrameDecoder
│   │       │       ├── model/PlayerSettings.kt      # ViewMode, SbsFormat, PlayerMode, OrientationLockMode
│   │       │       ├── data/
│   │       │       │   ├── VideoItem.kt             # Models + VideoLibraryUtils (filter/sort/VR hints)
│   │       │       │   ├── PreferencesRepository.kt # DataStore settings, SAF URIs, resume positions
│   │       │       │   └── MediaRepository.kt       # MediaStore scanner, SAF traversal, streams
│   │       │       ├── gl/
│   │       │       │   ├── VrMesh.kt                # 360° sphere, 180° dome, flat aspect plane
│   │       │       │   ├── VrShader.kt              # GLSL ES 3.0 SBS shader (crop before uTexMatrix)
│   │       │       │   ├── CameraController.kt      # Damped yaw/pitch/roll, fling inertia, pinch FOV
│   │       │       │   ├── VrRenderer.kt            # GLSurfaceView.Renderer + SurfaceTexture
│   │       │       │   └── VrGlSurfaceView.kt       # Multi-touch drag/pinch/twist/double-tap view
│   │       │       ├── sensor/GyroTracker.kt        # Rotation vector relative head tracking
│   │       │       ├── player/
│   │       │       │   ├── ExoPlayerController.kt   # Media3 ExoPlayer wrapper & playback StateFlow
│   │       │       │   └── VideoPlayerViewModel.kt  # Playlist, HUD auto-hide, progress persistence
│   │       │       └── ui/
│   │       │           ├── theme/                   # Material You Dynamic Color Theme & Typography
│   │       │           ├── library/                 # LibraryViewModel, LibraryScreen, FolderVideosScreen, UrlStreamDialog
│   │       │           ├── settings/                # Material You SettingsScreen (hidden files toggle, playback defaults)
│   │       │           ├── player/                  # PlayerScreen, VrPlayerOverlay, PortraitPlayerView
│   │       │           └── navigation/AppNavHost.kt # Compose Navigation graph
│   │       └── test/java/com/snxz/vplay/            # JUnit tests (VrMeshTest, CameraControllerTest, VideoFilterSortTest)
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   └── gradle.properties
├── src/                                             # Web App (Vue 3 + Three.js)
└── package.json
```

---

## Dual-Platform Feature Parity

| Feature | Android Native (Kotlin + Compose Material You) | Web App (Vue 3 + Three.js) |
| :--- | :--- | :--- |
| **Video Decoding** | Media3 `ExoPlayer` + `SurfaceTexture` | HTML5 `<video>` / browser engine |
| **3D Rendering** | OpenGL ES 3.0 (`GL_OES_EGL_image_external_essl3`) | Three.js WebGL |
| **SBS Modes** | Horizontal (L/R), Vertical (T/B), Swap Eyes, Mono | Horizontal, Vertical, Invert Eye |
| **View Modes** | 180° Dome, 360° Sphere, Flat 2D, Portrait | 180° Dome, 360° Sphere, Flat 2D, Portrait |
| **Orientation / Gyro** | `SensorManager` Rotation Vector + Orientation Lock | Web `DeviceOrientationEvent` |
| **Touch Controls** | Drag + fling inertia, pinch FOV, 2-finger roll, ±15s double-tap | Touch & pointer listeners |
| **Library & Picker** | MediaStore folder library + SAF persistent folders + File picker + URL/HLS | Directory / File picker + URL |
| **UI Design** | Native Material You (Material 3 Dynamic Color) | Tailwind CSS dark UI |

---

## Tooling & Build Commands

### Android Native App (Requires JDK 21)
```bash
cd android

# Run JVM unit tests and build debug APK
JAVA_HOME=/home/shakilnwz/.local/share/mise/installs/java/temurin-21.0.13.1+2.0.LTS ./gradlew testDebugUnitTest assembleDebug

# Install & launch on connected device via adb
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.snxz.vplay/.MainActivity
```

### Web App Development
```bash
yarn dev
yarn build
```
