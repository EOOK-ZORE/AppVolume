## 版本演进（`v1.7.6-compat.1`）

[当前兼容版](README.md#下载)首次创建 `DynamicsProcessing` 时按 `variant 0 → 1` 自动探测，创建或启用失败时尝试另一变体，并记住成功的选择。音效句柄失效后可在后续同步时重新挂载，`dumpsys` 会话解析也已适配更多 ROM 输出格式。

下文完整保留 `v1.7.6-variant0` 的历史排查与验证记录。固定使用 `variant 0` 的实现、版本号和安装说明仅适用于该历史版。

---

# AppVolume 适配说明（DynamicsProcessing variant 1 → 0）

> 本仓库在官方源码基础上做了一处**功能适配**：把左右声道平衡用的 DynamicsProcessing 从
> `VARIANT_FAVOR_TIME_RESOLUTION`(1) 换成 `VARIANT_FAVOR_FREQUENCY_RESOLUTION`(0)，
> 使「拖动平衡没反应 / 已对 0 个会话下发」在只实现了 variant 0 的厂商固件上恢复正常。
> 只改一个常量，其余参数、界面、授权逻辑一律未动。

---

## 一、适配的问题

- 设备环境：Lenovo TB-9707F（拯救者 Y700），Android 13，Magisk root。
- 现象：AppVolume v1.7.6 拖动「左右声道平衡」后声音不变，底部提示「已对 0 个会话下发」。
- logcat（tag `EffectDP`）：

```
W EffectDP: DynamicsProcessing variant 1 not available for creation
E EffectDP: DP_reset(0xe8141120): null DynamicsProcessing
```

- 根因：`createBalanceEffect()` 里硬编码 `DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION`（值 1），
  而这台机器的 `/vendor/lib/soundfx/libdynproc.so` 只编进了 `VARIANT_FAVOR_FREQUENCY_RESOLUTION`（值 0），
  于是 `new DynamicsProcessing(0, sessionId, config)` 构造必然抛异常，平衡整体失效。
- 已排除：Shizuku 授权、DUMP 权限、杜比 Music Listener 干扰、单声道输出。

---

## 二、改了什么

| # | 位置 | 改动 | 性质 |
| --- | --- | --- | --- |
| 1 | `app/src/main/kotlin/com/trseimc/appvolume/audio/SessionEffectEngine.kt` | `VARIANT_FAVOR_TIME_RESOLUTION` → `VARIANT_FAVOR_FREQUENCY_RESOLUTION` | 功能适配（唯一行为改动） |
| 2 | `gradle.properties` | 注释掉作者本机写死的 `127.0.0.1:7897` 代理四行，保留成示例 | 构建可复现性 |
| 3 | `AppVolume-variant0-适配说明.md` | 本文件 | 文档 |

### 1. 音效变体（唯一的功能改动）

`createBalanceEffect()`，第 207 行起：

```kotlin
private fun createBalanceEffect(sessionId: Int): DynamicsProcessing {
    val config = DynamicsProcessing.Config.Builder(
        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,  // 原为 VARIANT_FAVOR_TIME_RESOLUTION
        2,
        true, 1,   // PreEQ：启用，1 段，默认 0dB
        false, 1,  // MBC：不用
        false, 1,  // PostEQ：不用
        false      // Limiter：不用
    ).build()
    return DynamicsProcessing(0, sessionId, config)
}
```

即构造参数从 `1` 变 `0`。`2`（声道数）、PreEQ 的 `true,1`、MBC/PostEQ/Limiter 的 `false`
和优先级 `0` 全部保持原样，理由是：

- 保留一段 0dB 的 PreEQ 才能保证处理链里有节点，`setInputGainbyChannel()` 才一定被施加；
- MBC 和限幅器是默认配置里带的 `-2dB/10:1` 压缩，开了会把动态压掉，那不是"只改增益"。

### 2. 构建可复现性

`gradle.properties` 末尾原有四行 `systemProp.http(s).proxyHost=127.0.0.1:7897`，指向作者本机的
Clash，别的机器上必然连不上，依赖下载直接失败。现改为注释状态：

```properties
# 需要走本地代理时自行取消注释（Gradle 不读 http_proxy 环境变量，只认这里的 systemProp）
#systemProp.http.proxyHost=127.0.0.1
#systemProp.http.proxyPort=7897
#systemProp.https.proxyHost=127.0.0.1
#systemProp.https.proxyPort=7897
```

---

## 三、为什么换成 0 是更兼容的方向

AOSP 的 `DynamicsProcessing` 定义了两个变体，实现同一套 API、不同的内部结构：

| 常量 | 值 | 含义 |
| --- | --- | --- |
| `VARIANT_FAVOR_FREQUENCY_RESOLUTION` | 0 | 频域分辨率优先，AOSP 的基础实现 |
| `VARIANT_FAVOR_TIME_RESOLUTION` | 1 | 时域分辨率优先，较新的实现 |

厂商在编译 `libdynproc.so` 时按需裁剪，常见结果是只留 variant 0。当前代码写死 variant 1，
碰到这类固件就是 100% 失败；换成 0 之后：

- 绝大多数设备（两个变体都编了的、只编了 0 的）都能正常创建 effect；
- 极少数只编了 variant 1 的设备会退化成同样失败——但这种配置比反向的少得多，
  而且失败路径不 panic，只是继续走原来的「挂载失败」提示，不会崩应用。

所以这不是"给某台机器打的补丁"，而是把写死的实现选择换成更普遍存在的那个。

---

## 四、构建

环境（实测）：

```bash
JDK 17                      # 项目 kotlinOptions.jvmTarget = 17
Android SDK: platform-tools, platforms;android-36, build-tools;36.0.0
Gradle 8.9                  # wrapper 自带，首次运行自动下载
```

项目根目录建 `local.properties`（已被 `.gitignore` 忽略，不要提交）：

```properties
sdk.dir=<你的 Android SDK 绝对路径>
```

构建：

```bash
export JAVA_HOME=<jdk17 路径>
export ANDROID_HOME=<sdk 路径>
./gradlew assembleRelease
```

产物：`app/build/outputs/apk/release/app-release.apk`

- release 用的是 **debug 签名**（`signingConfig = debug`），可直接 `adb install`，但与官方版本签名不同，
  装机前必须先卸载旧版。
- 实测体积约 2.28 MB（`isMinifyEnabled` + `isShrinkResources` 生效），构建耗时约 4.5 分钟。

---

## 五、验证

### 1. 常量值确认

```bash
# android-36/android.jar
javap -constants android.media.audiofx.DynamicsProcessing | grep VARIANT
# public static final int VARIANT_FAVOR_FREQUENCY_RESOLUTION = 0;
# public static final int VARIANT_FAVOR_TIME_RESOLUTION = 1;
```

### 2. 产物反编译确认（R8 后 Builder 被内联）

```bash
dexdump -d classes.dex | grep -A12 'DynamicsProcessing$Config$Builder;.<init>'
```

实测指令：

```
const/4 v11, #int 0        ← variant 0
const/4 v12, #int 2        ← 2 声道
const/4 v13, #int 1        ← PreEQ 启用 1 段
const/4 v15, #int 0        ← MBC 关闭
const/4 v17, #int 0        ← PostEQ 关闭
const/4 v19, #int 0        ← Limiter 关闭
invoke-direct/range {v10..v19}, DynamicsProcessing$Config$Builder;.<init>:(IIZIZIZIZ)V
invoke-direct {v10, v5, v9, v0}, DynamicsProcessing;.<init>:(IILConfig;)V   // v5 = 0 优先级
```

### 3. 装机后验证

```bash
logcat -c
# 在 AppVolume 里拖一下某个应用的左右声道
logcat -d | grep -i EffectDP
```

期望：**不再出现** `variant 1 not available for creation`。进一步：

```bash
dumpsys media.audio_flinger | grep -A8 "Dynamics Processing"
```

对应 effect 的 `Enabled` 应为 `y`，且拖动时该应用的左右声道音量确实变化。

---

## 六、适用范围与限制

- 只影响「左右声道平衡」这一条链路；响度（LoudnessEnhancer）、每应用音量、Shizuku 授权逻辑均未改动。
- 官方 v1.7.6 的 versionCode 11 / versionName 1.7.6 保持不变，同名同位覆盖（但签名不同）。
- 若目标固件连 variant 0 也没有（基本只有残废的 vendor blobs 才会这样），本改动同样会失败，
  失败表现与原来一致，不会引入新的崩溃。
- 安装被 ROM 拦截属于签名信任问题，与本改动无关：可试 `pm install -i com.android.vending -r`，
  或走 Magisk 把 APK 放进 `/system/priv-app/AppVolume/` 由系统扫描。

---

## 七、回滚

把 `SessionEffectEngine.kt` 那一个参数改回 `DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION`
重新构建即可，无迁移数据、无持久化状态、无 ABI 变化。
