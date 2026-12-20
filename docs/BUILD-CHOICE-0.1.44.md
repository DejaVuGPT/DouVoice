# DouVoice 0.1.44 · Java 与 Kotlin

## 手机上选哪个？

**第一次安装，选 Java 标准版。** 两种语言的 APK 都是 Android 应用，使用界面、悬浮球操作、API 配置和润色规则相同。手机上不必安装 Java 或 Kotlin。Java 标准包更小；Kotlin 不代表转写更准或更快。等待时间主要来自所选转写/润色模型和网络，本版没有两种实现的真机速度对比。

- **Java / Kotlin 标准版**：听写、AI 润色、填入草稿和长按本地录音，不带识字库。
- **Java / Kotlin Plus**：同语言的标准版基础上，加入双击截屏取字，使用 Google ML Kit 离线识别当前窗口中的中文和夹杂的英文。当前 Plus 包用于 Android 14 及以上的 ARM64 手机；不绕过系统禁止截屏设置，也不替用户发送消息。
- **覆盖更新**：四个 APK 的社区版包名和签名相同，只能装一个，可以覆盖同签名社区版并保留配置。自用私测包使用不同应用标识和签名，不能用社区版覆盖它。

## 开发时选哪个？

- **Java**：仓库主分支，也是体积更小的参考实现。适合延续 Java 工程，或用现有源码定位和回归问题。
- **Kotlin**：同一版功能的独立 Kotlin 实现，源码可在 Releases 单独下载。适合用 Kotlin 继续开发；可空类型等语言特性能减少空值处理的样板代码，但没有为本次迁移重构网络、转写或填字流程。
- 两版可用 Android Studio、JDK 17、Android SDK 35、Gradle 8.11.1 构建。Kotlin 工程额外用 Kotlin Android 插件，具体版本以源码构建文件为准。

## 0.1.44 与 Echo 的区别

豆豆 0.1.44 的目标是 Android 通用听写：收齐本次完整转写后只润色一次，先判断语义关系再重新组句、断句。对照 Echo 的更新单独记在 [Echo 更新与豆豆的区别](ECHO-NOTES-0.1.44.md)。这是参考与致谢，不表示 Echo 的代码、界面或各项功能被移植。

[下载 APK、源码和 SHA-256 文件](https://github.com/DejaVuGPT/DouVoice/releases) · [API 配置](API-SETUP.md)
