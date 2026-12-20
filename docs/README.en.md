# DouVoice


[简体中文](../README.md) | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [Español](README.es.md) | [Tiếng Việt](README.vi.md)

[Download the community APK (Releases)](https://github.com/DejaVuGPT/DouVoice/releases) · [Changelog (Chinese)](../CHANGELOG.md)

<!-- douvoice-v055:start -->
## What changed in 0.1.55

- **No fixed app-imposed time limit for a dictation recording.** Stop or cancel it yourself. Device, OS, storage, network and transcription-service limits still apply. Longer dictation can use app-private temporary files for the current session, rather than being added to saved recordings.
- **No fixed overall deadline imposed by the app for AI cleanup.** You can cancel while waiting. Connectivity failures, provider limits, truncated responses and provider timeouts can still occur.
- **Failed AI cleanup no longer automatically inserts the raw transcript.** The app shows the failure instead. Turning cleanup off deliberately is a separate choice to use direct transcription, not an error fallback.
- Dictation and the voice keyboard share one setting label: **Cleanup mode**. Cleanup removes spoken profanity and redundant filler while retaining attitude, emphasis, self-corrections and meaning. Long-text cuts aim to keep corrections and attached qualifications together.
- **Manual update check only:** it reads [GitHub Releases](https://github.com/DejaVuGPT/DouVoice/releases) when tapped and does not download or install anything automatically.

[0.1.48 to 0.1.55: changes and trade-offs (Chinese)](../CHANGELOG.md)
<!-- douvoice-v055:end -->

## Standard and Plus

**Kotlin community 0.1.55** has Standard and Plus build profiles. Standard is for dictation and local recording; Plus adds double-tap screenshot OCR on Android 14 or later (ARM64). Choose one variant. See [Releases](https://github.com/DejaVuGPT/DouVoice/releases) for builds that are actually available.



**Standard** keeps dictation, AI cleanup and local recording without an OCR library or screen capture capability. **Plus** adds double-tap screenshot text extraction on ARM64 devices with Android 14 or later. It bundles [Google ML Kit Text Recognition v2](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) for on-device Chinese and English text extraction. ML Kit can detect text blocks, lines and positions; DouVoice uses the plain text for preview and copying, not rewriting or translation. DouVoice does not save or upload the screenshot. Google [discloses SDK usage and performance metrics](https://developers.google.com/ml-kit/terms). Cleanup waiting is no longer tied to recording length.

**DouVoice is an AI-powered voice input method for Android.** Developers can dictate bug reports, test steps, and technical notes instead of typing them on a phone. It is also designed for everyday notes and chat drafts.

It is designed for spoken Chinese first, with AI speech recognition. Tap the floating button, speak, and insert the result into the focused text field. It keeps your usual keyboard and never sends messages automatically. It supports recognition hints, on-device terminology corrections, and optional cloud cleanup.

## Why I built it

I wanted fewer taps in a chat. Focus the message field and tap the floating button to speak, without opening your keyboard’s voice controls. The result goes back into that field as a draft. After trying Wispr Flow and Typeless, I found that a subscription didn’t make sense for how often I use them. WeChat Keyboard sometimes recognizes my speech more accurately, but I prefer the shorter workflow. The source is free; optional cloud services may charge for API usage.

**Device testing: one Lenovo Motorola (moto) phone only.** X and WeCom text insertion worked on that phone. No other phone models have been tested, and compatibility with other apps is not guaranteed.

## Build and privacy

Open the project in Android Studio with JDK 17, Android SDK 35, and Gradle 8.11.1. The floating button requires Android 13 or later. Enable microphone and accessibility access, then try it in a notes app first. Use your own API credentials. If enabled, cloud transcription sends the current recording to the provider; cloud cleanup sends the current text. The public source contains no maintainer credentials, tokens, recordings, device diagnostics, or signing keys and does not import a private configuration.

## Design references and common issues

**Echo** informed live Qwen transcription, separate optional cleanup, and vocabulary hints in both stages. DouVoice can retry with the current in-memory audio after a disconnect; it does not keep a long-term recording archive. [Echo technical design](https://github.com/robbin/echo/blob/main/docs/design.md)

**Wispr Flow** inspired dictation with an Android floating button while keeping the usual keyboard, plus filler removal, spoken corrections, sentence breaks, and a personal vocabulary. DouVoice inserts drafts only, does not learn by observing edits in other apps, and does not sync the dictionary. [Floating button](https://docs.wisprflow.ai/articles/2809924024-Android-Download-%26-Installation-Guide) · [Smart Formatting and Backtrack](https://docs.wisprflow.ai/articles/5373093536-How-do-I-use-Smart-Formatting-%26-Backtrack)

- **No bubble:** check microphone and accessibility permissions, then try a regular notes field.
- **Transcribed but not inserted:** if prompted, tap the original input field and then the bubble again, or copy the retained draft.
- **Names, measurements, versions:** add hints or contextual corrections, and review the numbers and units. Cleanup cannot recover a measurement that was misheard.
- **Slow or unchanged cleanup:** check the last result and local diagnostics. Network and provider latency varies; please do not post credentials, recordings, or chat text in reports.

## Development notes

| Milestone | Problem and change |
| --- | --- |
| 0.1.1 | Added an optional floating button without replacing the current keyboard. |
| 0.1.12 | Streaming disconnects could lose part of a dictation. Capture was separated from streaming so buffered audio could be replayed after reconnecting. |
| 0.1.13–0.1.17 | Restored whole-dictation cleanup, added local diagnostics, avoided forced periods after short phrases, and guarded numbers, versions, and negations. |
| 0.1.18–0.1.23 | Added local terminology corrections. Text could be recognized but fail to insert after the recording card closed. Diagnostics pointed to an editor connection that had not resumed. Version 0.1.23 requests focus again only when it can verify the same empty text field. |
| Public edition | Prepared a clean source snapshot of 0.1.23. Raw development chats, recordings, and device diagnostics were not included. |

## Credits and maintenance

Inspired by [Echo, by Fan (范老师)](https://github.com/robbin/echo), and [Wispr Flow](https://wisprflow.ai/). This is a personal project. Updates follow my own workflow, needs, and availability, with no fixed schedule. Feedback is welcome, but replies, fixes, and delivery dates are not guaranteed. Please leave out keys, recordings, and chat content.

Source license: [Apache 2.0](../LICENSE). [Draft pinned Discussion](DISCUSSION.md).

[DouVoice original UI/VI design kit](design/README.md).

Microphone capture needs no key. For streaming recognition, use an Alibaba Model Studio key with `qwen3-asr-flash-realtime`. For optional cleanup, use an OpenCode Go key with `qwen3.8-flash`, or a DeepSeek API key with `deepseek-flash`. Exact URLs, fallback models and gateway requirements: [API setup guide](API-SETUP.md).

## Proxy and per-app routing

If you use a proxy, turn off per-app routing in the proxy client while testing model refresh or AI cleanup. Do not exclude DouVoice from the proxy. You can restore your rules after testing. DouVoice connects from the phone to the selected provider without a DouVoice relay.

## Local recording and button size

Tap to dictate, or hold for 3 seconds to start a separate local recording. Stop, then choose Save or Delete. Saved audio can be played or exported from Local Recordings; it is not automatically uploaded or transcribed. Locking the device or leaving the recording card discards unsaved audio. In version 0.1.34 and later, use the slider in Appearance & Gestures to set the button diameter from 48 to 76 dp. Drag to preview and release to save. Updating keeps your previous size.
