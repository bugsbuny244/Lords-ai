# ⚔️ Lords Mobile AI Observer

A native Android app that watches your Lords Mobile screen in real-time and gives you
an AI coach accessible via a floating bubble overlay.

---

## Features

- 📸 **Real-time screen capture** — grabs frames every 8 seconds while you play
- ⚔️ **Floating bubble** — drag it anywhere, tap to open the AI chat
- 🤖 **Claude AI coach** — sees your screen and answers strategy questions
- 💬 **Persistent conversation** — AI remembers context across messages in a session
- 📷 **Manual capture** — tap the camera icon to grab a fresh frame on demand

---

## Requirements

- Android phone running **Android 10 (API 29) or higher**
- **Android Studio** (free) — [download here](https://developer.android.com/studio)
- An **Anthropic API key** — get one free at [console.anthropic.com](https://console.anthropic.com)

---

## Setup Instructions

### Step 1 — Install Android Studio
Download and install Android Studio from https://developer.android.com/studio

### Step 2 — Open the project
1. Open Android Studio
2. Click **"Open"**
3. Navigate to and select the `LordsMobileAI` folder
4. Wait for Gradle to sync (first time takes 2–5 minutes)

### Step 3 — Connect your phone
1. On your Android phone, go to **Settings → About Phone**
2. Tap **"Build Number"** 7 times to unlock Developer Options
3. Go to **Settings → Developer Options**
4. Enable **"USB Debugging"**
5. Connect your phone via USB
6. Accept the "Allow USB debugging?" prompt on your phone

### Step 4 — Build & Install
1. In Android Studio, select your phone from the device dropdown at the top
2. Click the green ▶ **Run** button
3. The app will install and launch on your phone

### Step 5 — First launch
1. Open **Lords AI Observer** on your phone
2. Paste your Anthropic API key into the field
3. Tap **▶ START AI OBSERVER**
4. Grant the **"Draw over other apps"** permission when prompted
5. Grant the **"Screen recording"** permission when prompted
6. Open **Lords Mobile** — the ⚔️ bubble will appear!

---

## Usage

| Action | What it does |
|--------|-------------|
| Tap ⚔️ bubble | Opens the AI chat panel |
| Drag bubble | Move it anywhere on screen |
| 📷 button in chat | Manually capture current screen |
| Type & send | Ask AI anything about what it sees |
| Close panel | Tap ✕ — bubble stays, AI keeps watching |

### Example questions to ask:
- *"What should I build next?"*
- *"Is my troop composition good for this rally?"*
- *"What research should I prioritize?"*
- *"Am I in danger right now on the map?"*
- *"How do I spend my Guild Fest points best?"*

---

## How the AI sees your screen

The app captures a screenshot every **8 seconds** automatically. When you send a message,
the most recent screenshot is attached to your question so Claude can see exactly what's
on your screen at that moment.

You can also tap the **📷 camera button** in the chat header to force a fresh capture
right before asking a question.

---

## File Structure

```
LordsMobileAI/
├── app/
│   ├── src/main/
│   │   ├── AndroidManifest.xml          ← Permissions & service declarations
│   │   ├── java/com/lordsmobileai/
│   │   │   ├── MainActivity.kt          ← App entry point & API key setup
│   │   │   ├── PermissionActivity.kt    ← Screen capture consent dialog
│   │   │   └── OverlayService.kt        ← Core: capture + bubble + chat + AI
│   │   └── res/
│   │       ├── layout/
│   │       │   ├── activity_main.xml    ← Main app screen
│   │       │   ├── bubble_overlay.xml   ← Floating ⚔️ button
│   │       │   └── chat_panel.xml       ← Chat UI
│   │       ├── drawable/                ← Buttons, backgrounds, shapes
│   │       └── values/
│   │           ├── styles.xml           ← Dark theme
│   │           └── strings.xml
│   └── build.gradle                     ← Dependencies (OkHttp, Coroutines)
├── build.gradle
├── settings.gradle
└── gradle.properties
```

---

## Troubleshooting

**Bubble doesn't appear over Lords Mobile**
→ Go to Settings → Apps → Lords AI Observer → "Display over other apps" → Enable

**"Screen recording" permission was denied**
→ Stop the service, tap Start again, and accept the system dialog

**AI says it can't see anything**
→ Tap the 📷 button to manually capture before asking

**API errors**
→ Double-check your API key in the app. Make sure you have credits at console.anthropic.com

---

## Privacy

- Screenshots are sent to Anthropic's API for analysis only
- Your API key is stored locally on your device only
- No data is stored on any server beyond what Anthropic's API processes per-request
