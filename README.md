# AppVolume

Android **每应用独立音量 + 声道平衡**控制工具。无需 Root，通过给 AudioFlinger 音频会话挂载音效实现，附带一套荣耀风格的全局音量 UI（悬浮按钮、悬浮胶囊、音量面板）。

![platform](https://img.shields.io/badge/platform-Android%2010%2B-green) ![license](https://img.shields.io/badge/license-MIT-blue)

> **免 Root 全机型兼容适配版 · `v1.7.6-compat.1`**
>
> 本仓库 Fork 自 [TCBOMC/AppVolume](https://github.com/TCBOMC/AppVolume) `v1.7.6`。本版支持 `DynamicsProcessing` 变体自动回退（首次探测顺序为 `variant 0 → 1`）和音效句柄失效后的自动恢复，并增强了跨 ROM 的 `dumpsys` 音频会话解析。
>
> 版本号采用 `v<上游版本>-compat.<N>`，其中 `N` 是同一上游基线下的兼容修订号，避免与上游发布版本重名。

## 相关项目与版本选型

| 使用场景 | 推荐项目 | 权限要求 |
| --- | --- | --- |
| 每应用音量与左右声道平衡（常规设备首选） | [TCBOMC/AppVolume](https://github.com/TCBOMC/AppVolume)（上游官方版） | 免 Root，需 Shizuku |
| 声道平衡失效、音效中断或播放会话识别不全 | [EOOK-ZORE/AppVolume](#下载)（本仓库，全机型兼容适配版 `v1.7.6-compat.1`） | 免 Root，需 Shizuku |
| 将立体声合并为单声道 `(L+R)/2` | [EOOK-ZORE/AppVolume-Monopan](https://github.com/EOOK-ZORE/AppVolume-Monopan)（独立 Magisk 模块 + 配套客户端） | 需 Root、Magisk 和 Shizuku |

本分支基于上游 `1.7.6`，**不含 MonoPan 配套客户端的单声道合并代码**。如需合并声道，请从 [MonoPan Releases](https://github.com/EOOK-ZORE/AppVolume-Monopan/releases/tag/v1.0.0) 下载 Magisk 模块和基于上游 `1.9.4` 定制的 `AppVolume-1.9.4-panrestore.apk`，两者配合使用。

## 功能

- **每应用音量**：对任意正在发声的应用独立衰减（`LoudnessEnhancer` 负增益）
- **每应用声道平衡**：左右声道独立增益，等功率声像律（移动声像不改变总响度）
- **音量键悬浮控制**：无障碍服务旁听音量键，弹出自绘悬浮胶囊/音量面板，不消费按键事件
- **音量面板**（荣耀风格）：纵向滑条 + 应用图标在滑条底部，一页 5 应用横向翻页
- **动态衰减范围**：推子底端随系统主音量收缩（主音量 75% → 约 -60~0 dB），量程 20–120 dB 可调，支持额外衰减 0–20 dB
- **dB 线性推子**：滑条行程等分 dB，听感均匀；底部 4% 静音区
- **应用内日志**：日志/崩溃落盘 + 设置内复制，无需 adb 即可排查问题

## 工作原理

Android 没有公开的「改别的应用音量」API。AudioFlinger 对「往某个 session 挂音效」不做归属校验——只要拿到 session id，任何进程都能把自己的 AudioEffect 插进别的应用的播放链路：

1. [Shizuku](https://shizuku.rikka.app/)（shell 身份）执行 `pm grant` 授予 `DUMP` 权限
2. 跑 `dumpsys media.audio_flinger` 解析出「正在发声的应用 → session id」表
3. 对目标 session 按需挂载 `LoudnessEnhancer`（音量）和 `DynamicsProcessing`（声道平衡）

前台服务常驻监控，应用新开会话即自动挂上；未配置的应用完全透明（不挂任何音效）。

## 使用要求

- Android 10+（minSdk 29）
- [Shizuku](https://shizuku.rikka.app/) 已运行并授权（用于授予 `DUMP` 权限）
- 手动授予：使用情况访问权限、无障碍服务、悬浮窗权限

## 下载

| 版本 | 来源 | 说明 |
| --- | --- | --- |
| **最新全机型兼容版** | [v1.7.6-compat.1](https://github.com/EOOK-ZORE/AppVolume/releases/tag/v1.7.6-compat.1) | 推荐下载 `AppVolume-1.7.6-compat.1.apk` |
| 历史版 | [v1.7.6-variant0](https://github.com/EOOK-ZORE/AppVolume/releases/tag/v1.7.6-variant0) | 固定使用 `variant 0`，仅供留档 |
| 上游官方版 | [TCBOMC/AppVolume Releases](https://github.com/TCBOMC/AppVolume/releases) | 上游原项目 |

### 安装与升级

- **已安装本仓库 `v1.7.6-variant0`**：两版使用同一 debug 签名，`versionCode` 从 `11` 升至 `12`，可直接覆盖升级。
- **已安装上游官方签名包**：签名不同，请先卸载官方版，再安装本版并重新授予 Shizuku 等权限。

### 兼容性改进

- **声道平衡**：首次创建 `DynamicsProcessing` 时优先尝试 `variant 0`，创建或启用失败时自动回退到 `variant 1`。后续会话优先使用本进程最近成功启用的变体。
- **音效恢复**：启用音效或写入增益失败时释放异常句柄，后续同步时按需重新挂载。
- **会话识别**：解析 `dumpsys media.audio_flinger` 时兼容不同换行符、缺少包名的四列表格和额外列，并改进共享 UID 与多用户场景下的应用识别。

早期 `variant 0` 适配的排查、验证及 ROM 安装限制见 [AppVolume-variant0-适配说明.md](AppVolume-variant0-适配说明.md)。

## 构建

```bash
./gradlew assembleRelease
# 产物 ~2.1 MB（R8 minify），debug key 签名可直接安装
```

需要 JDK 17 与 SDK 36（`platforms;android-36`、`build-tools;36.0.0`），项目根目录的
`local.properties` 里填 `sdk.dir=<你的 SDK 路径>`。`gradle.properties` 里的代理配置是注释示例，
走代理自行取消注释——Gradle 只认 `systemProp`，不读 `http_proxy` 环境变量。

技术细节与踩坑记录见 [PROJECT.md](PROJECT.md)。

## License

[MIT](LICENSE)
