# A phone companion for Skydive

**Recommendation** — Keep khLink for pairing, PC screen viewing and phone voice. Prove that Skydive can use a live camera preview on the shared Windows display before building a new video transport. Make reliable stopping and reconnecting the first release criteria.

This is a proposed roadmap for a personal Android and Windows build. No camera stream, automatic spoken reply, new network service or unattended access is added by the English patch.

## What success feels like

Open the app, choose the paired PC and immediately see whether it is ready. Tap **Talk** and hear a short cue when the phone mic is actually sending. Tap **Show camera** to let Skydive see the object in front of you. Freeze a clear close-up of a label, then ask a follow-up. Tap **End** once and see exactly which streams have stopped and whether the desktop task is still running.

Two different jobs lead to different choices.

| Job | First choice | Reason |
| --- | --- | --- |
| Ask questions about a live object, with spoken replies | [ChatGPT mobile Voice](https://help.openai.com/en/articles/20001274-chatgpt-voice) if the camera button is available | Avoid PC setup and compare the experience against a ready-made mobile option. |
| Ask questions about something in view and work in a Windows app | This branch, then the camera experiment below | The value is being able to use local applications and see the outcome on the PC. |
| Need continuous spoken dialogue even if Skydive only shows text | Evaluate a separate voice assistant after testing local read-aloud | A second model adds cost, permissions and a second conversation state. Require an explicit decision before using one. |

## 1 · Establish the current experience

Build the [English branch](README.md#build-and-check-on-windows) before adding features. Verify Android unit tests, PC helper compilation, the Windows consent dialog, packaging and the source of the installed connector. Run the Android instrumented tests in an isolated test environment. Check both normal and folded screen widths at 100% and 130% font scale and with TalkBack.

On the same Wi-Fi, start with one harmless window. Pair, start view-only, confirm that input is denied, disconnect and re-pair with voice. Ask for a short local action such as typing a random word into an unsaved blank document. Record time until the first frame, time to mic-ready and whether the word appeared. Check both phone and PC after disconnecting.

**Gate** — Five consecutive sessions display the intended screen and accept speech. No audio leaves the phone before permission. A rejected request, lock or end action stops media and prevents stale control. If a task is still active on the PC, the phone must say so. Resolve failures before enabling remote use.

## 2 · Test whether camera sharing helps

[OpenAI describes Skydive](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows) as seeing what is visible on the computer screen. Treat a visible preview as an experiment. There is no dependency on a private Skydive interface.

1. On a compatible Windows 11 PC, try [Microsoft's connected camera](https://support.microsoft.com/en-gb/windows/apps/phonelink/use-your-mobile-device-s-camera). Select the Android camera in a preview app on the exact display Skydive can see. Keep the preview silent. If permission prompts or the mobile camera app force khLink into the background, record that conflict.
2. With no desktop control required, show a card with a random three-digit code. Ask Skydive to read it. Replace the card, then remove it entirely. Ask again. Use the spoken question without revealing the answer.
3. Repeat with a part label, a coloured object and a rotated object. Check focus, crop, mirrored text, low light and stale pictures. Repeat while the phone mic is active and while another window covers part of the preview.
4. Disable the camera and check that the image disappears on Windows. Confirm that closing the preview does not leave the camera capturing in the background.

**Gate** — Target at least 9 correct answers in 10 clear, changed scenes with no stale answer after the view is blanked. Record failures separately for unreadable images, failed delivery, model errors and microphone conflicts. These are acceptance targets, not measured performance.

**Decision** — If the PC receives good frames but Skydive cannot reliably use the visible preview, stop investing in transport. Use mobile Voice for visual conversations and keep the remote as a PC control surface. If only Android app switching causes failure, first test with a separate PC webcam to isolate the problem.

## 3 · Integrate only the parts that pass

- **On the phone** — Add a rear-camera preview, tap-to-focus, torch, switch camera, freeze and resume. Require a deliberate start per session and show a persistent live indicator. Default to the PC view with a small camera inset. Give the camera full space while aiming. Keep **Mute** and **End** reachable with one thumb.
- **On Windows** — Render the camera in a clearly labelled, silent, resizable window on the chosen display. Include a visible stop button and timestamp. Keep the preview clear of the Skydive panel. Blank stale frames and never display a recursive preview of the returned desktop.
- **Transport** — Inspect the existing direct WebRTC path first. Check whether each endpoint can negotiate a video track. Start with a user-triggered still image in memory. If video is needed, prototype one authenticated, session-bound camera track. Start at 720p and 10 frames per second. Preserve control and speech when bandwidth falls. Fall back to a still or voice alone on unsupported routes. Do not assume the tunnel or relay supports media tracks.
- **Spoken replies** — First check whether the desktop produces reply audio at all. If it does, test capturing only that application with separate consent and headphones. If it produces text, try a user-triggered **Read reply** action using Android speech synthesis on an explicitly identified, final assistant reply. If replies cannot be isolated, leave read-aloud off. Never read the full desktop, drafts or notifications. Provide immediate interruption and prevent microphone feedback.

**Gate** — Measure frame age end to end, time from tap to mic-ready, battery use, mobile data per minute and audio dropouts. Initial targets on home Wi-Fi are a first frame within three seconds of consent, median camera age under one second and no live picture remaining two seconds after signal loss. Compare the folded and unfolded experiences over a 20-minute call.

## 4 · Make it dependable away from home

Run the same script on mobile data with Wi-Fi disabled. Check the [direct connection design](README.en.md#qr-direct-link) first. Upstream describes a temporary Cloudflare tunnel off the LAN, with remote pairing that may need a new scan after a PC reboot. A private network can be evaluated separately if needed. Verify how addresses and signalling actually work before relying on it. Never expose the desktop directly through a router port.

| Test | Expected behaviour |
| --- | --- |
| Phone locked, app backgrounded or a call arrives | Stop camera and mic. Require a fresh tap to restart. |
| Connection drops while speaking | Clear the live indicator, blank stale imagery, discard queued speech and show retry status. |
| Windows locks, sleeps or changes display | End access and explain what has to be confirmed at the PC. Never bypass the lock. |
| Phone switches between Wi-Fi and mobile data | Reconnect without duplicate actions or silent sensor restart. Restore only the permissions valid for this session. |
| Bluetooth headset disconnects | Pause audio and ask before using the loudspeaker. |
| User selects End or revokes a phone | Stop both directions, close the preview and verify task state independently. |

**Release gate** — Ten successful sessions across Wi-Fi and mobile data, including a simulated outage, lock and reboot. Document any step that still requires a person at home. Keep a choice to revoke a lost phone on the PC. Do not promise unattended recovery if the PC must be unlocked or paired again.

## 5 · Finish the English build

Move remaining user-facing copy into maintainable resources. Prioritise provider settings, Workbench, accessibility announcements, permission errors and update prompts. Keep protocol identifiers, retry matching, message content and licence notices intact. Check all dialogs with larger text and a narrow foldable display. Keep a small screenshot set of pairing, connection, camera, failure and stop states for regression review.

Verify a separate app identity, signing and update source before distribution. Keep test logs free of recordings, QR codes, screenshots, access tokens and personal content. Review dependencies and licensing before borrowing code. [Pocketdive](https://github.com/Samraaj/Pocketdive) is a useful Mac design reference for camera preview and pairing. Its GPL-3.0-only code is not included here.

## Build record

Record the source commit, APK and helper versions, phone and PC versions, network path, display scaling and pass or fail for each gate. Keep timing and failure categories only. Use synthetic objects and unsaved test documents. The first decision after testing is whether seeing a real object improves a Windows task enough to justify integrated video.
