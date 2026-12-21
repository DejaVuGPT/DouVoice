# 第三方依赖与项目参考

本仓库不打包下列第三方依赖的二进制，也不包含相关服务的模型权重。

| 用途 | 项目 | 许可证 |
| --- | --- | --- |
| HTTP / WebSocket | [OkHttp 3.14.9](https://github.com/square/okhttp/tree/parent-3.14.9) | Apache-2.0 |
| I/O（OkHttp 的传递依赖） | [Okio 1.17.5](https://github.com/square/okio/tree/parent-1.17.5) | Apache-2.0 |
| 离线 JVM 回归测试用 JSON 实现 | [JSON-java](https://github.com/stleary/JSON-java) | 见其项目许可证；不是 APK 运行时依赖 |

参考范老师的 [Echo 输入法](https://github.com/robbin/echo)（[MIT](https://github.com/robbin/echo/blob/main/LICENSE)）的技术路线，受到 [Wispr Flow](https://wisprflow.ai/) 的交互启发。本源码包没有附带两个项目的安装包、图标资源包或商标素材。

## 测速用固定语音样本

`model_speed_sample.pcm` 是固定句子「你好，语音识别测速。」的合成音频。使用 [eSpeak NG 1.52.0](https://github.com/espeak-ng/espeak-ng/tree/1.52.0) 本地生成，命令为 `espeak-ng -v cmn -s 170 -w sample.wav '你好，语音识别测速。'`，再转成 16 kHz 单声道 PCM16 LE，末尾补 1 秒静音。应用仅包含生成结果，不包含 eSpeak NG 的代码、声音数据或用户录音。

## Echo v1.5.0 polishing (ported)

Since 0.1.55-echo, DouVoice's AI polishing is a Kotlin port of [Echo v1.5.0](https://github.com/robbin/echo/tree/v1.5.0) by robbin, used under the MIT License (full text in `docs/ECHO-MIT.txt`, copyright (c) 2026 robbin). Ported from `Sources/EchoCore/`:

- `Polisher.swift`: `PromptBuilder` (system prompt rules verbatim, including the English-translation rules; user prompt with `<transcript>`, `<context>`, `<recent_history>`, active app name, seam hints and the 150-character paragraph hint), `TranscriptChunker` (threshold 1800, target 850, continuation prefixes, lead-in suffixes, 130-character tail context), seam joining, concurrent chunk polishing (3 at a time), streamed request body (`stream: true`, temperature 0.1 unless reasoning is on), SSE / JSON response parsing, `finish_reason` and empty-result checks, `<transcript>` unwrapping.
- `Vocab.swift`: vocabulary parsing and the prompt's glossary section.
- `ContextLeakDetector.swift`: context-leak detection with one retry without context.
- `RecentHistoryContext.swift` / `Config.swift` / `RecordingPipeline.swift`: recent-history shaping (2 entries, 180 s, 200 characters, raw ≤ 120 characters), `minCharsToPolish` 4, falling back to the transcript when polishing fails.

The code is in `app/src/main/java/app/douvoice/ime/EchoPolish.kt`. No Echo branding or media assets are included.

> MIT License — Copyright (c) 2026 robbin. Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so, subject to the following conditions: The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND. See `docs/ECHO-MIT.txt` for the complete text.
