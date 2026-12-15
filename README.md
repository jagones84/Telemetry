# Telemetry

Android app (Kotlin + Jetpack Compose) for car telemetry and ADAS experimentation.

## Features
- **Telemetry dashboard** - sensors, GPS and a vehicle physics engine (acceleration, trajectory, 3D view)
- **Travel** - trip map based on osmdroid (OpenStreetMap)
- **Identify** - vehicle parameter identification / optimization
- **Settings** - car parameters (persisted with Gson)
- **ADAS** - CameraX live camera with on-device object detection: MediaPipe Tasks Vision ObjectDetector with EfficientDet-Lite2 (COCO 80 classes), IoU tracking for distance / relative speed / TTC

## Build
- AGP 8.13.2, Kotlin 2.0.21, compile/target SDK 36, minSdk 28, single module `:app`
- CLI builds need a JDK 17/21: set `JAVA_HOME` before running `gradlew.bat`

## Status
Version 1.0 (versionCode 1). Copyright (c) Giovanni Mauceri - all rights reserved, see the headers in the source files.