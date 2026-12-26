# 豆豆语音 0.1.83 · 从说一句话到保存、整理和分享

上次公开版为 0.1.71。本次合并 0.1.72 至 0.1.83 的 12 个迭代，涉及 10 组功能。中间版本的入口名称以 0.1.83 为准。

[标准版 APK](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.83/DouVoice-0.1.83.apk) · [Plus APK](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.83/DouVoice-0.1.83-Plus.apk) · [SHA-256 校验](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.83/SHA256SUMS.txt)

常规听写、备忘和词库选标准版。需要双击截屏与本机 OCR 取字选 Plus。两个版本共用包名和签名，任选一个覆盖更新即可。版本码 88。

## 更新后先看这里

- 想存文字，点「语音备忘」并确认保存。想留声音，点「录音 → 开始录音」。手动输入移至「记录 → ＋」。
- 首页每次追加 10 条。多选可跨批次，点删除立即生效，关联待办一起删除。单条删除仍有确认。分享收进「•••」，支持微信、X、Threads、Instagram 图卡和系统分享。
- 点击待办正文直接编辑。编辑框、设置、右侧菜单、输出语言和录音卡片调整了间距与圆角按压效果。熄屏收起悬浮界面。
- AI 术语学习只向配置的 AI 服务发送勾选片段。近 30 天最多 1000 条原始听写仅在本机核对重复证据。人工纠错优先，新词由用户确认，不改变 Echo 中文转写与润色规则。
- 设置新增本地备份与合并恢复。Android 10 及以上开启自动备份后可在 Download/DouVoice 找到文件，Android 9 手动选择文件。重装后须选文件确认恢复。
- 双豆自适应图标、开源署名和关于页集中展示项目信息。故障记录可区分语音备忘入口。

**备份提醒**　备份未加密，包含长期保留的文字、待办和个人词库，不含普通临时记录、录音、API 配置或待确认术语。卸载前确认备份成功，录音需单独导出。删除记录不会抹掉已导出的旧文件。

[12 个版本的逐项更新](https://github.com/DejaVuGPT/DouVoice/blob/v0.1.83/CHANGELOG.md) · [10 组功能、场景和后续计划](https://github.com/DejaVuGPT/DouVoice/blob/v0.1.83/docs/FEATURES-0.1.83.md)

标准版和 Plus 各通过 38 组回归测试，完成签名与对齐检查。标准版已在一台 Android 手机上覆盖安装并核对安装包。模型测试使用模拟响应，实际识别效果随设备、口音和服务变化。
