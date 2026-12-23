# 豆豆语音 0.1.66：首页与记录界面优化

| 安装包 | 适用场景 |
|---|---|
| [豆豆语音 0.1.66](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.66/DouVoice-0.1.66.apk) · 约 0.90 MiB | 标准版 |
| [豆豆语音 0.1.66 Plus](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.66/DouVoice-0.1.66-Plus.apk) · 约 15.70 MiB | 标准版全部功能及 Google ML Kit 离线 OCR |

- 复制收进记录的 ⋯ 菜单，长按正文直接复制；点击正文仍查看完整内容。
- 设置移至首页和记录右上角，底部仅保留首页与记录两栏。
- 首页最近语音展开后按每页10条分页，最多100条，记忆当前页与折叠状态；保留10条未完成计划。

原社区包名 `app.douvoice.ime.community` 和签名不变，Android 版本码 71。标准、Plus 任选一个 APK，从 GitHub Releases 下载覆盖更新，不卸载旧版、不清除数据。

## 测试与隐私

标准及 Plus 完整 Release 编译、原证书签名及 16 KB 对齐通过；Lint 两版 0 错误。各 34 组 JVM 回归通过，包括 10 条分页边界和列表数量缩减时页码校正。专用 Android 15 模拟器分别从正式 0.1.65 覆盖更新，原安装时间及录音权限保留、启动正常；实际首页顶部设置图标及底部两栏已核对。未复测实体 Moto 的手感。源码和安装包不含私人 token、历史、录音、诊断或签名私钥。
