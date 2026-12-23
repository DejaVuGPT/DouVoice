# 豆豆语音 0.1.65：长按 2 秒

| 安装包 | 适用场景 |
|---|---|
| [豆豆语音 0.1.65](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.65/DouVoice-0.1.65.apk) · 约 0.90 MiB | 标准版 |
| [豆豆语音 0.1.65 Plus](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.65/DouVoice-0.1.65-Plus.apk) · 约 15.70 MiB | 标准版全部功能及 Google ML Kit 离线 OCR |

- 长按悬浮球从 3 秒缩短到 2 秒，保留进度圆环，达到 2 秒时按系统触感设置给予一次反馈。
- 两个长按开关独立：双开启左滑中译英、右滑本地录音；仅开一个松手直接进入；双关禁用。未满 2 秒拖动仍调整位置，单击输入、双击截屏取字不变。
- 同步更新长按操作提示及录音库说明；识别、润色、API、历史和图钉的实现不变。

原社区包名 `app.douvoice.ime.community` 和签名不变，Android 版本码 70。标准、Plus 任选一个 APK，从 GitHub Releases 下载覆盖更新，不卸载旧版、不清除数据。

## 测试与隐私

- 标准与 Plus Release 编译、原社区证书签名、16 KB 对齐及 Lint（两版均 0 错误）通过。
- 两版各 33 组 JVM 回归：1999 毫秒仍非长按、2000 毫秒达到阈值，双开/单开/双关、取消、拖动及重复触发保护通过。
- 专用 Android 15 ARM64 模拟器从 0.1.64 标准与 Plus 直接覆盖更新，保留首次安装时间和录音权限，正常启动，包名仍一致；实际设置页显示「长按 2 秒」及两个独立开关。
- 未在实体手机复测真实触感及实际滑动。APK 和源码不含个人 API、Token、私人录音、历史资料、诊断或签名私钥。
