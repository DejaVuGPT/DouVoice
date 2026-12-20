# DouVoice

[简体中文](../README.md) | [繁體中文](README.zh-TW.md) | [English](README.en.md) | [Español](README.es.md) | [Tiếng Việt](README.vi.md)

DouVoice is a Chinese-first Android dictation tool. Tap the floating button, speak, and insert the result into the focused text field. It keeps your usual keyboard and never sends messages automatically. It supports recognition hints, on-device terminology corrections, and optional cloud cleanup.

**Device testing: one Lenovo Motorola (moto) phone only.** X and WeCom text insertion worked on that phone. No other phone models have been tested, and compatibility with other apps is not guaranteed.

## Build and privacy

Open the project in Android Studio with JDK 17, Android SDK 35, and Gradle 8.11.1. The floating button requires Android 13 or later. Enable microphone and accessibility access, then try it in a notes app first. Use your own API credentials. If enabled, cloud transcription sends the current recording to the provider; cloud cleanup sends the current text. The public source contains no maintainer credentials, tokens, recordings, device diagnostics, or signing keys and does not import a private configuration.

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
