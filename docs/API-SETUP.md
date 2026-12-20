# API 配置指南

社区版 APK 下载：[GitHub Releases](https://github.com/DejaVuGPT/DouVoice/releases)。

回到 [项目首页](../README.md)。下列内容说明的是 **DouVoice 0.1.26 实际实现的设置**，不是任意语音或聊天 API 都能直接填进去。示例从不包含有效 Token。

## 先区分三个步骤

1. **录入（采集音频）**：给麦克风权限即可。App 采集 16 kHz、单声道、16 位 PCM。不选录音模型，也不填 API Key。
2. **识别 / 转写（音频 → 文字）**：推荐先试 Echo 路线的千问实时转写；关闭云转写时，尝试手机自带的离线中文识别。设备没有离线服务时，需要配置云转写。
3. **润色（文字 → 文字）**：可选。识别结果已够用就关掉；需要整理口吃、改口和断句时再启用。润色服务不会收到录音。它不会把已经听错的数字当作可靠信息重新猜一遍。

## 可以照着填的预设

入口：**豆豆语音 → 语音转写与润色**。转写按预设填写对应的 Key。润色选择接口并填写 Key，获取模型列表后选中模型，点「确认」。如果服务不支持列出模型，可以手动填写。

| 功能 / 预设 | 地址 | 模型 ID | Key 从哪里来 |
| --- | --- | --- | --- |
| 实时转写：Echo · 千问实时 | `wss://dashscope.aliyuncs.com/api-ws/v1/realtime` | `qwen3-asr-flash-realtime` | [阿里云百炼](https://help.aliyun.com/zh/model-studio/qwen3-asr-flash-realtime)该地域能访问该模型的 API Key |
| 录完转写：OpenAI · 录完转写 | `https://api.openai.com/v1/audio/transcriptions` | `whisper-1` | 有权限调用[语音转写 API](https://developers.openai.com/api/docs/guides/speech-to-text)的 OpenAI API Key |
| 润色：OpenCode Go · Qwen3.8 Flash（中文首选示例） | `https://opencode.ai/inference/go/openai/v1/chat/completions` | `qwen3.8-flash` | [OpenCode Go](https://opencode.ai/console/go) 的 Key；账户须能调用该模型 |
| 润色：OpenCode Go · DeepSeek 1214（备用） | 同一 OpenCode Go 地址 | `deepseek-v4.1-flash` | OpenCode Go 的 Key，不是 DeepSeek 官网 Key |
| 润色：DeepSeek 官方预设 | `https://api.deepseek.com/chat/completions` | `deepseek-flash` | [DeepSeek API](https://api-docs.deepseek.com/) 的 Key |

没有偏好的话，建议**百炼千问实时转写 + OpenCode Go Qwen3.8 Flash 润色**；已有 DeepSeek 官方 Key，可以直接用 **百炼实时转写 + DeepSeek 官方润色**。这是配置建议，不是速度排行。各供应商的可用模型、权限和额度以自己的账户为准。

## Key 和兼容网关要求

- Key 输入框只填写供应商发给你的 **Key 原文**。不要写 `Bearer …`、`Authorization:`、引号、JSON、账号密码或网页 Cookie。App 会自行发送 `Authorization: Bearer <KEY>`。不同服务通常要用不同 Key；更换域名时先清空旧 Key，再填新地址对应的 Key。
- **实时转写不是通用 WebSocket。** 0.1.26 的实时分支只识别表中的百炼 WSS 地址，并使用千问实时会话协议；不能把任意代理 WSS 填进去当实时 ASR。界面的「Echo · 千问实时」是预设名，不需要安装 Echo 或连接 Echo 账号。
- **自定义 HTTP 转写**需要可信的 HTTPS 端点，兼容 OpenAI audio transcriptions：接收 `multipart/form-data` 的 `file`（WAV）、`model` 和 `language=zh`，返回 JSON 的 `text`。普通聊天补全地址不能用来收音频，其他厂商的专用协议也不会自动转换。
- **自定义文字润色**需要可信的 HTTPS OpenAI 兼容聊天补全地址，接收 `model` 和 `messages`，并在非流式 JSON 里返回 `choices[0].message.content`。优先填写以 `/chat/completions` 结尾的完整地址。模型 ID 要用该网关实际公布的值，不能用显示名称代替。
- 请不要把 Key 发在 Issues、Discussions、截图或群聊里。公开包没有共用 Key。云转写会把本次音频交给你选择的转写服务；云润色只发送本次文字与相关词表。使用自建或第三方网关时，网关也能接触请求，务必只用你信任的服务。

## 首次配置怎么验证

1. 先开转写，暂时关掉 AI 润色。在备忘录说一句「请把 ESP32-S3 的测试结果发我，先别部署」。确认真的有文字。
2. 再开润色，说「明天三点，呃，不对，四点再做测试，先别部署」。观察是否保留四点和否定；应用只填草稿，不会发送。
3. **401 / 403** 先看 Key、地域和权限；**404** 看 URL/模型是否配错；**429** 看该服务限流、订阅或额度。若已经转写出文字但没填入，优先检查原输入框和无障碍权限，而不是反复更换 Key。

这两段服务分开的思路参考了[范老师的 Echo 配置](https://github.com/robbin/echo#配置说明)；豆豆语音把对应配置放进 Android 设置，不要求编辑 Echo 的配置文件。

## 使用代理时

刷新模型或测试润色前，请先关闭代理客户端的按应用分流，不要把豆豆语音排除在代理之外。一次只排查一个变量，测速仍用原 API 地址和模型，不要为排查网络而重新填写密钥。
