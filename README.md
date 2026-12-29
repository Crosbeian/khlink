# khLink in English

**Use an Android phone to see a Windows desktop and speak to Skydive on that PC.** This branch adapts [khscience/khlink](https://github.com/khscience/khlink/tree/2b4bca21d36d34b455ce487ea025b1997d1fbe4b) for personal, noncommercial use. It requires a working installation of Skydive on Windows and access through your own account.

[Setup and limits](#first-session) · [Camera and voice plan](SKYDIVE-PLAN.md) · [Full English guide](README.en.md) · [简体中文](README.zh-CN.md)

> **Source preview.** The Android and Windows builds still need hardware testing. Downloads in the upstream guide are official upstream releases. They do not include this translation.

## What is ready to try after building

| From | To | What the current code carries |
| --- | --- | --- |
| Windows | Phone | A view of the screen you choose to share |
| Phone | Windows | Microphone audio routed through VB-CABLE, plus permitted Skydive controls |
| Phone camera | Skydive | Planned experiment using a visible camera preview on the PC |
| Skydive | Phone speaker | Read the visible reply today. Spoken playback is a separate experiment. |

English covers the main Android onboarding, pairing, navigation, settings, approvals, phone terminal and Skydive flows, the Windows desktop shell, pairing and consent screens, the microphone helper and installer copy. Some advanced Workbench and provider screens, upstream notices, demo content, diagnostics and unrecognised server errors can still be in Chinese. The language of the official ChatGPT and Skydive software is independent of khLink.

The translation preserves the existing message formats. For example, the Android app still recognises the older connector's voice retry messages, then shows English feedback. It leaves chat content and unfamiliar errors alone.

## First session

1. **Check the PC first.** Open [Skydive](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) in the ChatGPT desktop app. Test a harmless request locally. Leave the PC unlocked, awake and attended for the first test. Choose a screen with no sensitive windows or notifications.
2. **Pair on home Wi-Fi.** In the translated Windows app, select **Direct pairing** and **Generate QR code**. On Android, select **Scan PC QR code**. Keep the pairing code private.
3. **Start with viewing.** Open **Skydive** on the phone, check that the six digits match, choose the display on the PC and select **Share screen**. Leave **Remember this phone** off at first. Confirm that **Stop sharing** ends the view.
4. **Test speech separately.** Follow the [upstream audio setup](README.en.md#skydive-from-your-phone). VB-CABLE is a separate Windows driver. Note the original input device before changing it. Skydive needs **CABLE Output** as its recording input. Changing the system default can affect other apps.
5. **Enable only the permissions you need.** Review control, voice and **Mic helper** on the PC. Remote activation can require remembering the phone. If the panel asks for local activation, click the PC mic yourself. Tap **Start voice** and wait for **Listening**. Ask Skydive to read the title of an empty Notepad window. Check the result on the phone.
6. **End the session.** Stop voice and sharing. Check the Windows mic indicator and stop Skydive itself if it is still listening or working. Restore the normal PC mic. Revoke remembered access if it was only needed for testing.

If a PC locks, a pairing expires or a display changes, expect to confirm access again. No router port forwarding is required for this first test. For travel, test the actual connection on mobile data before leaving home.

## Build and check on Windows

Use a clean development checkout. Prerequisites include Node.js 22, JDK 17, Android SDK 36, 64-bit Windows PowerShell, the .NET SDK with Roslyn, stable Rust and the [Tauri Windows prerequisites](https://v2.tauri.app/start/prerequisites/). The Android build targets ARM64. Run each group from the repository root and stop on a failure.

```powershell
npm ci
node --test kh-link-desktop/test/*.test.cjs
npm test
npm run build
```

```powershell
Push-Location android
.\gradlew.bat testDebugUnitTest assembleDebug
Pop-Location
```

```powershell
.\ops\build-skydive-mic.ps1
python .\ops\test-skydive-live.py
Push-Location kh-link-desktop\src-tauri
cargo test
Pop-Location
```

The Windows regression script needs Python 3.9 or later. Review [the combined installer procedure](docs/zh-CN/combined-installer.md) and [the packaging script](ops/build-combined-installer.ps1) before making a private build. Check that the installed connector and helper are the ones built from this branch. A translated desktop shell can otherwise launch an upstream connector.

The default debug build shares the upstream Android package ID. Use a test profile or test device with no conflicting installation. Preserve existing data if Android reports a signing conflict. For a separately maintained build, isolate the app ID, signing and updates first. See the [upstream build notes](README.en.md#build-from-source).

## Attribution

Required Notice: Copyright (c) 2026 khscience (https://khsci.com/khlink/)

[PolyForm Noncommercial 1.0.0](LICENSE) applies to this khLink revision. Retain the [MIT notice for inherited code](LICENSE-UPSTREAM-MIT). Check licensing separately before any commercial deployment. This is an independent fork.
