
xDrip+ Android Auto Media Card — Release Notes & Setup Guide

xDrip Auto Media brings live Continuous Glucose Monitoring (CGM) values, smooth trend curves, and multi-day time-in-range metrics directly to your vehicle's Android Auto display—docking persistently in the right-hand Coolwalk split-screen pane alongside Google Maps or Waze without interrupting your car's native audio.

How the App Works


1. Architecture & Coolwalk Integration

• Silent Media Service (MediaBrowserService): Built as a native Android Auto Media app so it docks cleanly in the right-hand 1/3 Coolwalk media card while your navigation app stays full-height on the left.
• Zero Audio Interruption: Never requests Android AudioFocus or opens an audio stream. Your vehicle's FM/AM radio, SiriusXM, USB audio, or native infotainment apps continue playing uninterrupted. (Note: Because Android Auto only allows one active Android media session at a time, activating this card will pause other phone-based Android Auto media apps such as Spotify or Audible.)
• Dual-Sync Data Engine:
	• Instant Push: Listens for local NEW_DATA and BgEstimate broadcasts from xDrip+ whenever a new 5-minute CGM reading arrives.
	• 60-Second Heartbeat: Polls xDrip+'s local web server (127.0.0.1:17580) every 60 seconds to keep the reading age counter (Xm ago) accurate and recover automatically if a broadcast is missed.
• Automatic Units & Thresholds: Reads your preferred units (mg/dL or mmol/L) and custom high/low target thresholds directly from xDrip+'s status.json endpoint.

2. Visual Dashboard & Controls

• Dynamic 600 × 600 Graphic Card:
	• Top Hero Zone (2h & 4h Modes): Displays your live glucose reading in color-coded bold typography (green in-range, amber high, coral red low), paired with a trend arrow, signed delta (e.g., +2), an age badge (turning red if older than 10 minutes), and the active timeframe window.
	• Top Summary Zone (24h Mode): Automatically swaps the live reading for your 24h Average, Time in Range (% TIR), and Estimated A1C (GMI %).
	• Bottom Smooth Graph Zone: Plots a continuous, color-coded cubic Bezier curve with a soft outer halo across a shaded green target band—with zero intermediate point dots, clean breaks across sensor gaps longer than 15 minutes, dashed threshold guides, and a single glowing endpoint dot at Now.
• Card Text & Steering Wheel / Touch Controls:
	• Title Line: 118 → (+2) • 2m ago [2h]
	• Subtitle Line: 24h Avg • TIR % • GMI % (in 2h/4h modes) or 3d TIR % • 7d TIR % (in 24h mode).
	• Next (⏭) Button: Cycles smoothly through 2-hour → 4-hour → 24-hour views from your car screen or steering wheel controls.
	• Play (▶) Button: Docks/claims the right-hand Coolwalk media card and triggers an immediate manual refresh from xDrip+.

3. Screen Size & Layout Limitations in the Larger Left Panel

When you expand xDrip Auto Media into the primary (larger) left-hand panel or full-screen Now Playing view in Android Auto, the graph remains inside a fixed square thumbnail on the left side of the player rather than stretching across the entire width of the screen:
• Host-Enforced Media Template: Android Auto strictly controls the UI layout of all MediaBrowserService apps to ensure driver-distraction compliance and visual consistency across media players. Third-party media apps cannot supply custom XML layouts, wide aspect ratios, or full-screen canvases.
• How the App Maximizes Readability Within That Constraint: All data, target bands, and curves are rendered inside a high-contrast square canvas specifically tuned to stay legible both inside the compact Coolwalk split-screen widget and inside the larger Now Playing thumbnail.

Installation & Setup Guide


Step 1: Enable Local Web Services in xDrip+

For xDrip Auto Media to read your glucose data and target thresholds on-device:
1. Open xDrip+ on your phone and tap the three-line menu (☰) in the top-left corner.
2. Go to Settings → Inter-app Settings.
3. Open xDrip Web Service and toggle it ON.
4. Leave Open Web Service OFF so the server only accepts local connections on your phone (127.0.0.1:17580) and is not exposed to external networks.
5. (Optional) In Settings → Inter-app Settings, ensure Broadcast locally is enabled so instant 5-minute updates trigger immediately.

Step 2: Enable Developer Mode & Unknown Sources in Android Auto

Android Auto blocks sideloaded apps by default unless Unknown Sources is enabled:
1. On your phone, open Settings → Connected devices → Connection preferences → Android Auto (or search Android Auto in your phone's Settings search bar).
2. Scroll all the way to the bottom and tap Version (or Version and permission info) 10 times rapidly until a prompt asks if you want to allow development settings—tap OK.
3. Tap the three-dot menu (⋮) in the top-right corner of the Android Auto settings screen and select Developer settings.
4. Scroll down and check Unknown sources.

Step 3: Install the APK Using KingInstaller

Because Android 14+ restricts sideloaded APKs installed via standard file managers from appearing in Android Auto—even with Unknown sources checked—use KingInstaller so Android registers the app as a valid automotive package:
1. Download the app-debug.apk file to your phone.
2. Open KingInstaller on your phone (grant Install unknown apps and Storage/Files permissions if prompted).
3. Tap Select File and choose your downloaded app-debug.apk.
4. Tap Install as King (or Install) and wait for the Android package installer prompt to finish.
5. Open xDrip Auto Media once on your phone to start the background sync service and verify that the status banner turns green (Connected to xDrip+ (127.0.0.1:17580)).

Step 4: Dock the Card in Your Vehicle

1. Connect your phone to Android Auto.
2. Open the Android Auto app launcher and tap xDrip Auto Media.
3. Tap 2-Hour Smooth Graph (or tap Play ▶) to activate the session.
4. Tap the Coolwalk split-screen dashboard icon in the bottom-left corner of your car display—your xDrip+ graph card will remain docked in the right-hand panel while you drive.
