# 音笺（Tunelab MusicTag）

一个开源的安卓本地音乐 **标签编辑** 与 **歌词制作** 工具。界面基于 Jetpack Compose + [COUI-Kit](https://github.com/suqi8/coui)（ColorOS 17 风格组件库），无广告、无账号。

包名 `com.tunelab.musictag` · minSdk 31（Android 12）· compileSdk / targetSdk 37 · 当前版本 **1.3.1_270219**

> **本仓库不含任何第三方音乐平台接口。** 需要在线补标签 / 歌词 / 封面时，装一个[插件](https://github.com/SMGDHHYF/Tunelab-MusicTag-Plugins)；不装插件时应用完全离线，不发起任何网络请求（只有你点「检测更新」时才会访问 GitHub Releases）。

## 功能

- **标签编辑**：读取 / 写入 MP3（ID3v2）、FLAC（Vorbis Comment）、M4A（iTunes）的标题、歌手、专辑、年份、音轨、封面、内嵌歌词；支持批量编辑多个文件。
- **封面**：从相册选图，自动缩放压缩后写回；支持移除封面。
- **歌词**：LRC 解析与生成、滚动预览、整句偏移校准、整理空行、简繁互转、导入 / 导出 `.lrc`。
- **逐字歌词**：逐句打轴、逐字打轴，句内锁定整句时间，记完一句直接跳到下一句。
- **逐句时间轴**：从编辑器进入，`±` 微调、`＋ / ▶` 连续打轴，完成后带回整段歌词。
- **格式转换**：M4A / MP4 / AAC → MP3 或 FLAC，不依赖 ffmpeg、不损失音质（FLAC 为 PCM 原样写入），标签与封面一起带过去，原文件不动。
- **本地音乐库**：走系统 MediaStore 列出全部歌曲，也可指定多个「音乐库文件夹」只扫描这些目录；可跳过 60 秒以下的铃声 / 提示音。
- **艺术家聚合**：按歌手归并封面、专辑数与曲目数。
- **外观**：跟随系统 / 浅色 / 深色；COUI 悬浮胶囊导航栏、卡片列表、下拉刷新。
- **插件**：设置 → 插件，导入 ZIP 或粘贴 `catalog.json` 订阅链接；装好后在编辑器里点右上角搜索图标，选插件、搜「歌名 歌手」，一键套用标签 / 歌词 / 封面。插件脚本跑在 QuickJS 沙箱里，只允许 HTTPS 请求，单次调用 30 秒硬超时。
- **检测更新**：设置 → 检测更新，读 GitHub Releases 的最新版本，有更新直接打开下载页。
- **其他**：标签历史、更新日志、崩溃兜底页。

## 自己打包

### 用 Android Studio

1. `File → Open` 选择本仓库根目录（有 `settings.gradle` 的那一层）。
2. 首次同步会下载 Gradle 9.9.4 与 AGP 9.5.3。
3. SDK Manager 安装 **Android 17（API 37）** 平台与 Build-Tools 37。
4. 直接 `Run 'app'` 即可调试（调试包未签名也能装）。

### 命令行

```bash
./gradlew :app:assembleDebug      # 调试包
./gradlew :app:assembleRelease    # 正式包（需要先配置签名）
```

### 配置你自己的签名

仓库**不包含任何签名文件**。要打可以长期覆盖安装的正式包，在仓库根目录新建 `keystore.properties`（已在 `.gitignore` 中，不会被提交），格式见 `keystore.properties.example`：

```properties
storeFile=keystore.jks      # 相对仓库根的路径
storePassword=你的密码
keyAlias=你的别名
keyPassword=你的密码
```

没有这个文件时构建照常进行，`assembleRelease` 只产出未签名包。

> 签名私钥一旦泄露，任何人都能伪造你的应用更新。**请不要把 `keystore.jks` 和 `keystore.properties` 推到公开仓库**，也不要贴到截图或 Issue 里。

## 外部编辑接入

其他播放器、文件管理器可以直接调起音笺的单曲编辑页，改完把结果还回去，不用手动挑文件。

```kotlin
val intent = Intent("com.tunelab.musictag.action.EDIT_TAG").apply {
    setPackage("com.tunelab.musictag")
    setDataAndType(audioUri, "audio/*")   // audioUri 必须支持读写
    clipData = ClipData.newRawUri("audio", audioUri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
}
startActivity(intent)                      // 需要结果就用 registerForActivityResult
```

约定与 Lyrico 的同类接入一致：

| 情况 | 返回 |
| --- | --- |
| 点保存并写盘成功 | `RESULT_OK`，`Intent.data` 为原始音频 URI |
| 没保存直接退出 | `RESULT_CANCELED` |
| 写入失败 | 留在编辑页提示错误，可重试 |

另外也接受系统标准入口：`ACTION_VIEW` / `ACTION_EDIT`（`content://` 或 `file://` + `audio/*`），以及 `ACTION_SEND` 带 `EXTRA_STREAM`。

## 工程结构

```
音笺/
├── app/
│   ├── build.gradle                  编译配置（签名从 keystore.properties 读取）
│   ├── proguard-rules.pro            COUI / Compose 的保留规则
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── res/values, values-night  浅色 / 深色配色
│       └── java/com/tunelab/musictag/
│           ├── HomeActivity.kt       主页：歌曲 / 艺术家 / 歌词 / 转换（Compose）
│           ├── EditorActivity.kt     标签编辑器（Compose）
│           ├── LyricActivity.kt      LRC 歌词编辑（Compose）
│           ├── TimelineActivity.kt   逐句 / 逐字时间轴（Compose）
│           ├── SettingsActivity.kt   设置（Compose）
│           ├── FoldersActivity.kt    音乐库文件夹（Compose）
│           ├── HistoryActivity.kt    标签历史
│           ├── ChangelogActivity.kt  更新日志
│           ├── MainActivity.java     旧 View 版界面（保留兼容）
│           ├── Id3Tag / FlacTag / Mp4Tag / OggTag     各格式读写
│           ├── TagIo / TagWriter / BatchTag            统一读写与批量写入
│           ├── DeviceAudio / MusicLibrary / LibraryDirs  媒体库与目录扫描
│           ├── Mp4ToMp3 / Mp4ToFlac / FlacEncoder      格式转换
│           ├── LrcUtil / ZhConvert                     歌词解析与简繁转换
│           └── CouiCommon.kt / Util.java               主题与通用工具
├── gradle/                           Gradle Wrapper
├── keystore.properties.example       签名配置模板
└── LICENSE                           GPL-3.0
```

## 权限

| 权限 | 用途 |
|---|---|
| `INTERNET` | 插件请求与「检测更新」；不装插件、不点检测更新就不会用到 |
| `ACCESS_NETWORK_STATE` | 判断网络可用性，插件请求前先看一眼 |
| `READ_MEDIA_AUDIO` | 列出设备上的音乐文件 |
| `MANAGE_EXTERNAL_STORAGE` | 「所有文件」模式下浏览目录、写入目录内的音频标签；只用「音乐库文件夹」模式时不需要该权限 |

本体不含任何平台接口；联网行为只来自你安装的插件与「检测更新」。

## 相关仓库

| 仓库 | 说明 |
|---|---|
| [Tunelab-MusicTag-Legacy](https://github.com/SMGDHHYF/Tunelab-MusicTag-Legacy) | 兼容版：纯 Java/View，支持 Android 5.0+，与本仓库同一 applicationId |
| [Tunelab-MusicTag-Plugins](https://github.com/SMGDHHYF/Tunelab-MusicTag-Plugins) | 插件库：MusicBrainz / LRCLIB / iTunes 等在线源，配套 catalog 订阅 |

## 兼容性

- 主分支面向 Android 12 及以上（minSdk 31），使用 Compose + COUI-Kit。
- 旧的 1.1.x 分支基于 View 实现，面向 Android 5 及以上的老设备，仍在长期维护；相同修复会在两个分支同步，见上面的 Legacy 仓库。

## 免责声明

- 本工具只读写**你自己设备上的本地文件**，不提供任何音乐内容的分发、下载或破解能力。
- 修改标签与转换格式会写入文件，操作前请自行备份重要音频；因使用本软件造成的文件损坏、数据丢失，作者不承担责任。
- 界面组件库 COUI-Kit 仍在迭代，个别机型可能出现显示异常，欢迎反馈。

## 第三方组件

| 组件 | 许可证 |
|---|---|
| [COUI-Kit](https://github.com/suqi8/coui)（`io.github.suqi8.coui.kmp`） | Apache-2.0 |
| AndroidX（activity-compose、navigationevent-compose） | Apache-2.0 |
| Kotlin / kotlinx-coroutines | Apache-2.0 |
| [QuickJS](https://github.com/cashapp/quickjs-java)（`app.cash.quickjs:quickjs-android`）插件运行时 | Apache-2.0 |

## 许可证

本项目以 **GNU General Public License v3.0** 发布，全文见 [LICENSE](LICENSE)。你可以自由使用、修改、分发，但**分发衍生版本时必须同样以 GPL-3.0 开源**，并保留版权声明。

## 反馈

- Issue：功能建议、Bug 反馈请直接开 Issue，附上机型、系统版本与复现步骤。
- QQ 群：1138480041
