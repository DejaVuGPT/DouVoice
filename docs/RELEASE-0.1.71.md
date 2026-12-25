# 豆豆语音 0.1.71：首页开源开发者署名

| 安装包 | 适用场景 |
|---|---|
| [豆豆语音 0.1.71](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.71/DouVoice-0.1.71.apk) · 约 0.97 MiB | 标准版 |
| [豆豆语音 0.1.71 Plus](https://github.com/DejaVuGPT/DouVoice/releases/download/v0.1.71/DouVoice-0.1.71-Plus.apk) · 约 15.84 MiB | 标准版全部功能及 Google ML Kit 离线 OCR |

- 首页标题右侧、搜索按钮左侧新增「开源开发者 @DejaVuGPT」署名，点击打开开发者 X 主页。
- 保留搜索、新建、设置、原有录音、词库和输入功能；适配窄屏及系统字体。
- 原社区包名、签名保持不变，连续版本号覆盖更新。

原社区包名 `app.douvoice.ime.community` 和签名不变，Android 版本码 76。标准、Plus 任选一个 APK，从 GitHub Releases 下载覆盖更新，不卸载旧版、不清除数据。

## 测试与隐私

- 已重新下载并校验 Gradle 8.11.1；标准版及 Plus 完整 Release 编译、R8、原社区签名及 16KB 对齐通过。Android Lint 两版均为 0 错误（标准版 38 警告，Plus 84 警告）；各 36 组 JVM 回归测试（72 次），SQLite 历史与增量学习回归通过。
- 独立 Android 15 ARM64 模拟器验证：0.1.70 覆盖更新到 0.1.71 标准版，再覆盖安装 Plus，包名、首次安装时间及录音权限保留。两版实际首页均显示开发者署名、搜索、新建、设置；常规宽度单行，320 dp 窄屏自动换行，不遮挡操作按钮。点击署名成功发起 X 主页的浏览器打开请求。
- 仅使用合成样本、模拟接口及空白测试模拟器；未安装实体 Moto、未验证真实录音和 API。不包含个人 API、token、语音或诊断记录；公开前执行源文件及 APK 隐私扫描。
