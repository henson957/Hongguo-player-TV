<div align="center">

# 吃个包子 · 红果短剧电视版

### 用电视遥控器找剧，坐在沙发上接着看

适用于 Android 电视和盒子的非官方客户端。最低安装版本为 **Android 4.4（API 19）**。

**分类找剧 · 拼音搜索 · 自动连播 · 收藏续看 · 弹幕和评论**

**[下载 3.0.3 APK · 6.18 MB](https://github.com/henson957/Hongguo-player-TV/releases/download/v3.0.3/Baozi-TV-3.0.3.apk)**　·　[版本说明](https://github.com/henson957/Hongguo-player-TV/releases/tag/v3.0.3)　·　[构建与验证](docs/DEVELOPMENT.md)

![吃个包子电视桌面横幅](app/src/main/res/drawable/tv_banner.png)

</div>

## 为什么做电视版？

这个项目最初是给雷鸟雀 4 做的。想在客厅看短剧时，拿起遥控器，打开电视上的应用就能看。上次看到哪一集，下次也能接着看。

## 同一个安装包按系统选择界面

Android 4.4 至 5.1 使用原生兼容模式。支持短剧推荐、分类、拼音搜索、选集、连播、清晰度切换、评论、弹幕和本地收藏续看。播放速度固定为 1 倍。设备需能解码片源，只有 H.265 片源时需要系统提供对应解码器。

Android 6.0 及以上优先使用完整界面。系统 WebView 无法启动时会尝试打开兼容模式。两种模式分别保存收藏和观看进度。原版本的账号和资料仍由完整模式读取。

## 完整模式的主要功能

- **首页与分类**　首页右侧自动播放短剧推荐，左侧保留栏目导航。按上下键换剧，按确认键显示详情。短剧、漫剧和 AI 剧可以在左侧「吃个包子」栏目筛选。
- **遥控器拼音搜索**　选择「吃个包子」后输入片名、全拼或首字母找剧。
- **自动连播与续看**　播放时提前准备下一集，观看历史记录分集和进度。支持 0.75×、1×、1.25×、1.5×、2× 和 3×。
- **清晰度选择**　支持自动选择或手动选择 1080P、720P、480P。
- **弹幕和评论**　播放时可以调整弹幕显示和字号，也可以查看评论。
- **收藏和历史**　直接显示短剧记录。选择「不吃包子」可打开红果账户，扫码登录后同步短剧记录。

## 界面预览

3.0.3 完整模式的侧栏与账户页。下图来自未登录状态的本地界面测试。

[![吃个包子 3.0.3 侧栏和扫码登录页](docs/screenshots/account-3.0.3.png)](docs/screenshots/account-3.0.3.png)

<details>
<summary>查看早期版本的找剧、选集和搜索示例</summary>

| 找剧 | 剧集详情与选集 |
| --- | --- |
| [![找剧分类和海报列表](docs/screenshots/catalog.jpg)](docs/screenshots/catalog.jpg) | [![剧集详情与选集](docs/screenshots/episode-picker.png)](docs/screenshots/episode-picker.png) |
| **遥控键盘** | **同系列搜索结果** |
| [![用遥控键盘输入首字母](docs/screenshots/remote-keyboard.png)](docs/screenshots/remote-keyboard.png) | [![搜索结果中的同系列分季](docs/screenshots/search-results.png)](docs/screenshots/search-results.png) |

找剧为早期版本截图。详情、遥控键盘和搜索结果为 rc18 界面测试截图，使用了示例封面。

</details>

## 下载与安装

| 设备 | 系统要求 | 安装包 |
| --- | --- | --- |
| Android 电视 / 盒子 | Android 4.4（API 19）及以上 | [Baozi-TV-3.0.3.apk](https://github.com/henson957/Hongguo-player-TV/releases/download/v3.0.3/Baozi-TV-3.0.3.apk) |

1. 下载上方的 APK。[版本页](https://github.com/henson957/Hongguo-player-TV/releases/tag/v3.0.3) 还提供[对应源码](https://github.com/henson957/Hongguo-player-TV/releases/download/v3.0.3/Baozi-TV-3.0.3-source.zip)和 [SHA-256 校验值](https://github.com/henson957/Hongguo-player-TV/releases/download/v3.0.3/SHA256SUMS-3.0.3.txt)。
2. 用 U 盘把 APK 拷到电视，或者用电视支持的文件传输工具发送，然后在电视上打开 APK 安装。部分电视需要在系统设置中允许对应文件管理器安装应用。
3. 从电视应用列表打开「吃个包子」。已安装本项目同签名的旧版可以直接覆盖升级。

## 遥控器怎么用？

| 场景 | 操作 |
| --- | --- |
| 浏览页面 | 方向键移动焦点，确认键打开，返回键关闭弹窗或返回首页 |
| 搜索 | 打开「遥控键盘」，用方向键选字母，确认后选择「搜索」 |
| 首页推荐 | 左侧按右键进入推荐。右侧按上下键换剧，确认键打开详情，左键返回栏目 |
| 剧集播放 | 确认键播放或暂停，左右键快退或快进 10 秒 |
| 播放控制 | 菜单键或上下键呼出控制栏，可选集、调清晰度和倍速 |

## 常见问题

<details>
<summary><strong>用手机推送安装包失败怎么办？</strong></summary>

如果用当贝助手、野草助手等从手机推送 APK 失败，或提示「数据包异常」「解析错误」，**建议优先用 U 盘安装**。把下载好的 `.apk` 文件复制到 U 盘，插入电视后，在电视的文件管理器里打开 APK 安装。

</details>

<details>
<summary><strong>安装时提示 INSTALL_FAILED_OLDER_SDK？</strong></summary>

这个错误表示电视的 Android 系统低于安装包要求。可在电视的「关于」或「设备信息」里查看系统版本。3.0.3 最低需要 Android 4.4。

</details>

<details>
<summary><strong>第一次能打开，第二次黑屏？</strong></summary>

如果遇到黑屏，请附上电视型号、Android 版本，并注明是从播放器返回应用、按「主页」回桌面后再次打开，还是按「返回」退出后再次打开。

</details>

<details>
<summary><strong>个别剧集播不了，或者一直缓冲？</strong></summary>

可在播放控制栏里试一下 720P 或 480P。反馈时请写上剧名、集数和错误提示，方便区分片源、网络和设备解码问题。

</details>

<details>
<summary><strong>必须登录吗？</strong></summary>

浏览、搜索和本机收藏可以直接使用。完整模式下，选择左侧「不吃包子」打开红果账户，用手机红果 App 扫码登录后即可同步短剧记录。兼容模式只保存本地记录。

</details>

## 问题反馈

遇到问题请到 [GitHub Issues](https://github.com/henson957/Hongguo-player-TV/issues) 反馈。附上应用版本、电视型号、Android 版本和复现步骤。有截图时请遮住手机号、登录二维码和红果号。

从源码构建请见[开发与构建](docs/DEVELOPMENT.md)。

## ⚠️ 说明

本项目是个人开发的 **非官方** Android 电视客户端，与红果短剧官方无关。安装包免费分享，供个人学习和交流。

源码采用 [GPL-3.0-only](LICENSE)。依赖和派生来源见[项目来源与许可](NOTICE.md)。

## 👤 联系作者

- GitHub 维护者 [@henson957](https://github.com/henson957)
- 问题反馈与功能建议 [GitHub Issues](https://github.com/henson957/Hongguo-player-TV/issues)

## ⭐ 如果对你有帮助

如果电视版用着顺手，欢迎给仓库点个 Star，也欢迎分享给身边爱看短剧的朋友。
