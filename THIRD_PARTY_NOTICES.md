# 第三方依赖与项目参考

源码树不提交第三方二进制或模型权重。Plus APK 在构建时通过 Google Maven 集成随包版 [Google ML Kit Text Recognition v2（中文）](https://developers.google.com/ml-kit/vision/text-recognition/v2/android)，依赖坐标为 `com.google.mlkit:text-recognition-chinese:16.0.1`。该依赖和模型适用 [Google ML Kit 条款与隐私说明](https://developers.google.com/ml-kit/terms)，不属于 DouVoice 源码的许可证范围。标准版不包含 Google ML Kit。

| 用途 | 项目 | 许可证 |
| --- | --- | --- |
| HTTP / WebSocket | [OkHttp 3.14.9](https://github.com/square/okhttp/tree/parent-3.14.9) | Apache-2.0 |
| I/O（OkHttp 的传递依赖） | [Okio 1.17.5](https://github.com/square/okio/tree/parent-1.17.5) | Apache-2.0 |
| 离线 JVM 回归测试用 JSON 实现 | [JSON-java](https://github.com/stleary/JSON-java) | 见其项目许可证；不是 APK 运行时依赖 |

参考范老师的 [Echo 输入法](https://github.com/robbin/echo)（[MIT](https://github.com/robbin/echo/blob/main/LICENSE)）的技术路线，受到 [Wispr Flow](https://wisprflow.ai/) 的交互启发。本源码包没有附带两个项目的安装包、图标资源包或商标素材。

## 测速用固定语音样本

`model_speed_sample.pcm` 是固定句子「你好，语音识别测速。」的合成音频。使用 [eSpeak NG 1.52.0](https://github.com/espeak-ng/espeak-ng/tree/1.52.0) 本地生成，命令为 `espeak-ng -v cmn -s 170 -w sample.wav '你好，语音识别测速。'`，再转成 16 kHz 单声道 PCM16 LE，末尾补 1 秒静音。应用仅包含生成结果，不包含 eSpeak NG 的代码、声音数据或用户录音。
