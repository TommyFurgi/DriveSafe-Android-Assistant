# DriveSafe Android Assistant

A native Android application designed to reduce driver distraction by intelligently managing and reading aloud incoming notifications when the user is driving a vehicle. Developed as a project for the **Mobile Systems** course.

---

## 🎯 Project Objective
The goal of this project is to create a context-aware native Android application that utilizes background services and low-level system APIs to detect driving scenarios. Once driving is detected, the application automatically intercepts incoming messages from selected communication apps and reads them aloud using a local Text-To-Speech (TTS) engine, ensuring the driver's eyes remain safely on the road.

---

## 🔄 Latest Updates & Progress

* **[2026-10-14]** – Project initialized, repository setup, and initial `README.md` configuration.
* **[2026-10-30]** – Android project setup.
* **[2026-11-07]** – English TTS reading notifications in the background / locked screen.
* **[2026-11-22]** – Drive Mode foreground service, notification listener hardening, Polish/English TTS.
* **[2026-12-06]** – Auto car detection (Activity Recognition + car Bluetooth + car mode), enable prompt, exit timeout.
* **[2026-12-15]** – Skip media notifications (Spotify etc.), dedupe by notification key, fix sticky `IN_VEHICLE` state, collapsible help texts in UI.
* **[2026-12-15]** – Bluetooth prompt with Always / Enable / Never — remembers car vs headphones per device.
* **[2026-12-20]** – Cycling detection (`ON_BICYCLE`) shares the same Drive Mode / TTS pipeline as car detection.
* **[2026-12-20]** – Keep Drive Mode media FGS + listener alive so notifications are read after leaving the app.

---

## ✨ Features

### 🟢 Must-Have Requirements
1. **Vehicle Motion Detection (`Activity Recognition API`)** ✅  
   - Detects driving via Activity Transitions; also uses car Bluetooth and Android car mode as extra signals. Cycling uses `ON_BICYCLE` and the same Drive Mode prompt.
2. **Background Operation (`Foreground Services`)** ✅  
   - Drive Mode stays alive with a persistent notification so TTS works with the app closed.
3. **Notification Interception (`NotificationListenerService`)** ✅  
   - Reads new notifications; skips media/transport updates and duplicate content.
4. **Text-To-Speech Conversion (`TTS Engine`)** ✅  
   - Local TTS with Auto / English / Polish language preference.

### 🟡 Nice-to-Have / Optional Features
1. **Extended Activity Recognition** ✅  
   - Additional detection support for cycling scenarios.
2. **App Whitelist / Custom Selection**  
   - A user-friendly settings screen allowing the user to choose which specific applications (e.g., SMS, WhatsApp, Messenger) are allowed to trigger the reading assistant.

---

## 🛠️ Technology Stack
- **Language:** Kotlin + Jetpack Compose
- **Platform:** Android SDK
- **Key APIs:**
  - `ActivityRecognition API` (Google Play Services)
  - `NotificationListenerService`
  - `TextToSpeech (TTS)`
  - `Foreground Service`

---

## 👥 Project Team
* [Tomasz Furgała](https://github.com/TommyFurgi)
