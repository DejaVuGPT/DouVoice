| 安装包 | 适用场景 |
|---|---|
| [豆豆语音 0.1.63](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.63/DouVoice-0.1.63.apk) · 约 0.88 MiB | 悬浮球 AI 语音输入、中转英及朗读、录音、语音历史、计划及备忘录。 |
| [豆豆语音 0.1.63 Plus](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.63/DouVoice-0.1.63-Plus.apk) · 约 15.67 MiB | 包含标准版功能，另有 Google ML Kit 离线截屏取字（Android 14+、ARM64）。 |

**两个 APK 任选一个。** 两版使用原社区包名 `app.douvoice.ime.community` 和签名，版本码从 67 增至 68；直接覆盖 0.1.62，保留 API 配置及已有资料。如果 Android 显示新安装或签名冲突，请取消，不要卸载或清除数据。Android 13+ 使用悬浮球，Android 9–12 使用备用语音键盘。

### 如何升级

应用设置中的版本更新只负责检查新版本。打开 [GitHub Releases](https://github.com/DejaVuGPT/DouVoice/releases)，手动下载对应 APK，打开后选择 Android 系统的「更新」。不需要重新填写 API Key。

## 0.1.63 更新内容

本版参考 [Echo 1.6.0](https://github.com/robbin/echo/releases/tag/v1.6.0)、[1.6.1](https://github.com/robbin/echo/releases/tag/v1.6.1)、[1.6.2](https://github.com/robbin/echo/releases/tag/v1.6.2)、[1.7.0](https://github.com/robbin/echo/releases/tag/v1.7.0) 和 [2.0.0](https://github.com/robbin/echo/releases/tag/v2.0.0) 中适用于安卓的改进，保留原有六项核心功能。

- **数字与规格语义整理：** 实际数量、规格、序号和数字串优先用阿拉伯数字，保留前导零、精度、单位、型号、版本和惯用语；不使用本地强制替换改变原始转写。
- **采集失联保护：** App 自行采集 PCM 音频时，连续 5 秒缺失数据触发中断保护。正常停顿或安静的录音不算失联；保留已取得音频和已有确认文字，不把残稿送去润色或自动填字。
- **识别连接恢复：** 录音期间监测会话建连（2.5 秒）及发送停滞（3 秒），按退避策略重连、完整重放尚未结束的音频窗口，避免混合残缺结果；不增加录音固定总时限。
- **异常录音找回：** 本地 WAV 可播放、导出、删除、查看已有确认转写；可以明确选择重新转写，使用当前 ASR 设置，结果进入本地记录，不自动填字。
- **AI 润色恢复：** 瞬时网络故障、响应断流及可恢复 HTTP 错误可退避重试，失败分块独立请求；不采用半截结果、不把未经润色的原文自动填入；鉴权、明确拒绝或其他不可恢复错误保留原稿。正常润色不使用固定总时限，用户随时可以取消。
- **安全与诊断：** 保留原输入框核对机制与密码框保护；窗口变更及锁屏保护、重新润色优先取原稿。诊断扩至最近 1000 条事件，记录实际请求推理档位、分块数、连接、重试和阶段耗时，不写入密钥或私人语音文字。
- **底层稳定性：** 拆分语义分块、词表、提示词、上下文校验、SSE 解析和润色调用；限制超大响应，禁用请求缓存，保留 HTTP 错误状态，校验配置边界。保留标准/Plus 原有功能和服务配置。

取舍：不照搬 Swift、Carbon 快捷键、macOS 共享剪贴板和系统静音机制；不强加静默时长自动结束和固定推理等待限制。

## 测试与隐私

两版均通过 32 组离线回归测试（64 次），Android Lint 均为 0 错误（仍有警告）；Android 15 ARM64 专用模拟器从 0.1.62 标准/Plus 分别覆盖更新，首次安装时间及麦克风权限保留，正常启动。原社区包名、版本码和签名已核验。真实 API、网络、Moto 麦克风及其他品牌实体机仍需使用者测试。早期仅在 Lenovo Motorola（moto）手机进行过实际试用，不宣称本版已覆盖全部机型。

APK 与源码不包含作者个人 API Key、Token、语音录音、历史记录、私人诊断或签名私钥。合成音频测试样本不属于用户录音。普通文字历史与异常音频保留在设备本地；使用云转写/润色或主动重转写时仍会依据当前服务配置发送必要音频或文本。此为个人开源项目，按实际需求更新，欢迎反馈但不承诺固定维护周期。

[全部版本与校验文件](https://github.com/DejaVuGPT/DouVoice/releases) · [历史更新](https://github.com/DejaVuGPT/DouVoice/blob/v0.1.63/CHANGELOG.md) · [API 配置](https://github.com/DejaVuGPT/DouVoice/blob/v0.1.63/docs/API-SETUP.md)
