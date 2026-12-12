# 快捷日程 · 会议与作业的 AI 助手

把一段杂乱的中文消息（微信/QQ 聊天记录、截图）变成系统日历里一条正确的日程。

纯 Android 原生 View 实现，不依赖 AndroidX / Compose，APK 约 2.9 MB。

## 界面

| 月历 | 作业 | 随手加 |
|---|---|---|
| ![月历](docs/screenshots/calendar.png) | ![作业](docs/screenshots/jobs.png) | ![随手加](docs/screenshots/add.png) |

## 功能

- **随手说**：输入或粘贴一段话，AI 抽取出日程直接写进系统日历（`CalendarContract`）
- **截图直接识别**：截图发给视觉模型，不做 OCR
- **对话式增删改**：说「把周四的评审改到 16 点」「删掉昨天那个」即可；删除前会确认
- **月历视图**：农历、节假日、休/班标记、拖动收放
- **作业页**：学习通（超星）作业同步，只存本地、不写日历；支持手动加、编辑、删除、完成
- **AI 助手**：Markdown + LaTeX 公式渲染（内置 KaTeX）、Mermaid 图表、联网搜索与引用来源
- **多会话**：侧边栏按「置顶/今天/昨天/7 天内」分组，可搜索、重命名、置顶、删除

## 下载

- [Release 页面](https://github.com/FLameFlammable/kuaijie-richeng/releases/latest)
- 备用直链：[release/快捷日程-v0.1.apk](release/快捷日程-v0.1.apk)（约 2.8 MB）

## 初次使用

1. **装 APK**：下载 `release/快捷日程-v0.1.apk` 安装（Android 8.0+，需允许「未知来源」）
2. **填 Key**：打开 App → 底部「设置」→ 填 API Key（去 [DeepSeek 开放平台](https://platform.deepseek.com/) 申请）→ 点「保存」→ 点「测试连接」看到成功即可
   - Base URL 和 Model 保持默认即可（`https://api.deepseek.com` / `deepseek-flash`）
   - Key 只存在本机，不会上传
3. **给日历权限**：第一次加日程会弹权限申请，允许「日历」读写
4. **建第一条日程**：点日历页左下的橙色 **+** → 粘贴一段微信消息 → 点「解析」→ 确认卡片 → 「保存到日历」
5. **试试对话**：底部「对话」→ 直接说「明天下午三点开会」；想让它查实时信息就点亮「智能搜索」

> 换手机要重新填 Key（它不存在云端）。

## 构建

需要 Android Studio 自带的 JBR（JDK 21+）、AGP 9.x、Gradle 9.x。

```bash
export JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
./gradlew assembleDebug
# 产物：app/build/outputs/apk/debug/快捷日程-v0.1.apk
```

> 若项目路径含中文，`gradle.properties` 需要 `android.overridePathCheck=true`。

## 配置

首次使用在「设置」里填：

| 项 | 默认 | 说明 |
|---|---|---|
| Base URL | `https://api.deepseek.com` | OpenAI 兼容接口即可 |
| API Key | 空 | **只存在本机**，不会上传 |
| Model | `deepseek-flash` | 联网/深度思考工具仅官方 `deepseek-flash` 支持 |
| 智能搜索 | 关 | 开后会带 `deepseek_web_search` / `deepseek_read_url` |
| 深度思考 | 关 | `thinking.type = enabled` |

> 联网/深度思考模式下无法同时修改日历（官方协议限制：`deepseek_web_search` 与自定义工具互斥），
> 此时要求加日程，App 会用 `<<SCHEDULE>>` 标记把任务转交第二次请求处理。

## 已知限制

- 学习通接口随学校版本变化，解析做了容错但可能失效
- 只在小米（澎湃OS）上实测过，日历写入依赖系统「小米日历」账户
- 作业同步需要先在学习通网页登录一次（cookie 保存在本机 WebView）

## 第三方

- [KaTeX](https://katex.org/) — MIT，用于公式渲染（`app/src/main/assets/katex/`）
- [Mermaid](https://mermaid.js.org/) — MIT，用于图表渲染

## 声明

个人项目，与学习通、DeepSeek 官方均无关联。抓取学习通作业仅用于导出自己账号的数据，
请遵守所在平台的服务条款。不提供任何破解或绕过付费的功能。

## 许可

[MIT](LICENSE)
