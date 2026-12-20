# Echo 更新与豆豆的区别 · 0.1.44

感谢范老师的 [Echo](https://github.com/robbin/echo)。这是两个独立开源项目的对照，不包含 Echo 的源码、界面资源或安装包。时间为北京时间。

## 自豆豆上次公开发布后的 Echo 更新

豆豆 0.1.38 发布于 2026 年 12 月 20 日 16:57。Echo 随后于同日 17:48 发布了 [Echo v1.5.0](https://github.com/robbin/echo/releases/tag/v1.5.0)。核对时，[该版本到 Echo 主分支](https://github.com/robbin/echo/compare/v1.5.0...main)没有额外提交。

- **多快捷键**：新装默认录音可用 Option+Space 或 Option+E，英文直译可用 Option+Shift+Space 或 Option+Shift+E；已配置过的单键方案不强制改动。
- **单击与按住结合**：利用 macOS Carbon 热键实现短按开始／结束、按住 400 毫秒进入按住说话、松手结束；启动期间可取消，不占用 Fn、不新增输入监控权限。菜单简化，模式切换立即保存。
- **快捷键诊断**：区分部分热键冲突和全部不可用；CLI `doctor` 可展示多快捷键及冲突信息。发布还补了项目理念与对比文档。

## 紧邻的上游变化：Echo v1.4.0

[Echo v1.4.0](https://github.com/robbin/echo/releases/tag/v1.4.0)发布于同日 15:20，早于豆豆 0.1.38，不算发布间隔内的新版本。这次一并作背景参考：

- 英文直译更接近自然英语，个人词表用于理解与本地化；优化长篇中英文的语义排版。约 150 字的是长文排版提示，不是固定切段长度。
- 中文整理和英文直译可独立设置推理深度。新配置的参考默认档位为 low／high，已有配置不强制改动。
- 完善兼容端点、思考流和正文的区分，以及 CLI 实际请求参数诊断；加入英文输出评测和上下文隔离。

## 豆豆 0.1.44 采用什么、没采用什么

- **采用的思路**：识别和文字润色分开；保留本次口述的完整上下文，判断相邻内容是否重说、补充、改口或强调，然后自然断句，保留条件和先后顺序。
- **豆豆自己的实现**：Android 短段听写收齐整段后只调用一次润色；程序仅处理可确认由模型带回的重复，并对数字、否定和部分明确顺序做保守校验。失败时保留完整稿，不自动发送。
- **没有移植**：此次不新增 Echo 的双快捷键、Carbon 热键、按住说话、英文直译／双模式推理配置、CLI doctor 或其分段并行流程。词库、悬浮球和权限是豆豆自己的 Android 交互。

**English:** Echo v1.5.0 focuses on macOS hotkeys, hybrid tap/hold dictation, and shortcut diagnostics. Echo v1.4.0, published before the previous DouVoice release, improved English translation and semantic formatting. DouVoice 0.1.44 uses its own whole-dictation cleanup; it does not bundle Echo or port those macOS features.
