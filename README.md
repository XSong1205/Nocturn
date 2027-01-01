# Nocturn

<p align="center">
  <strong>第三方网易云音乐跨平台(存疑)客户端，使用 Material 3 Expressive 设计</strong>
</p>

<p align="center">
  <a href="https://github.com/XSong1205/Nocturn/releases"><img src="https://img.shields.io/github/v/release/XSong1205/Nocturn?style=flat" alt="GitHub Release" /></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL%20v3-blue?style=flat&logo=data%3Aimage%2Fsvg%2Bxml%3Bbase64%2CPHN2ZyB4bWxucz0naHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmcnIHZpZXdCb3g9JzAgMCAyNCAyNCcgZmlsbD0nbm9uZScgc3Ryb2tlPScjZmZmJyBzdHJva2Utd2lkdGg9JzIuMicgc3Ryb2tlLWxpbmVjYXA9J3JvdW5kJyBzdHJva2UtbGluZWpvaW49J3JvdW5kJz48cGF0aCBkPSdtMTYgMTYgMy04IDMgOGMtLjg3LjY1LTEuOTIgMS0zIDFzLTIuMTMtLjM1LTMtMVonLz48cGF0aCBkPSdtMiAxNiAzLTggMyA4Yy0uODcuNjUtMS45MiAxLTMgMXMtMi4xMy0uMzUtMy0xWicvPjxwYXRoIGQ9J003IDIxaDEwJy8%2BPHBhdGggZD0nTTEyIDN2MTgnLz48cGF0aCBkPSdNMyA3aDJjMiAwIDUtMSA3LTIgMiAxIDUgMiA3IDJoMicvPjwvc3ZnPg%3D%3D" alt="AGPL-3.0 License" /></a>
  <img src="https://img.shields.io/badge/Kotlin%20Multiplatform-2.4.21-7F52FF?style=flat&logo=kotlin&logoColor=white" alt="Kotlin Multiplatform 2.4.21" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=flat&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/UI-Material%203%20Expressive-4285F4?style=flat&logo=jetpackcompose&logoColor=white" alt="Material 3 Expressive" />
  <img src="https://img.shields.io/github/last-commit/XSong1205/Nocturn?style=flat" alt="Last commit" />
</p>

Nocturn 是一个用 Material 3 Expressive 设计的网易云音乐第三方客户端。登录你的网易云账号后，可以听推荐、歌单、电台和本地下载的歌曲

音乐服务在移动端采用 [NocturnNJSM](https://github.com/XSong1205/NocturnNJSM) 嵌入，在桌面端原生运行，无需连接远端API。

> Nocturn 不是官方客户端，歌单、会员权益、音质和可用功能以网易云音乐账号的实际权限为准，不存在破解相关功能。

## 界面

<table align="center">
  <tr>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/Home.jpg" width="100%" alt="首页：每日推荐、私人雷达、私人漫游、推荐歌曲和底部导航" />
      <br /><sub>首页</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/NowPlaying.jpg" width="100%" alt="正在播放页：专辑封面、波形进度条、播放控制和歌词等入口" />
      <br /><sub>正在播放</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/Lyrics.jpg" width="100%" alt="歌词页：逐行歌词、翻译，当前句高亮" />
      <br /><sub>歌词</sub>
    </td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/AdvancedSearch.jpg" width="100%" alt="高级搜索：输入歌词句子也能匹配到对应歌曲" />
      <br /><sub>高级搜索</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/Mine.jpg" width="100%" alt="我的页：账号信息、我喜欢的音乐、最近播放、我的下载和我的歌单" />
      <br /><sub>我的</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/Playlist.jpg" width="100%" alt="歌单页：播放全部、心动模式、歌曲列表和正在播放高亮" />
      <br /><sub>歌单</sub>
    </td>
  </tr>
  <tr>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/LSSelector.jpg" width="72%" alt="歌词分享选择器：选择要分享的歌词片段，支持智能连选和翻译" />
      <br /><sub>歌词分享选择器</sub>
    </td>
    <td width="33%" align="center" valign="top">
      <img src="docs/images/readme/LyricsSharePoster.png" width="100%" alt="生成的歌词分享海报：歌词、翻译、歌曲信息和 Nocturn 标志" />
      <br /><sub>歌词海报</sub>
    </td>
    <td width="33%"></td>
  </tr>
</table>

<sub>截图为 Android 端，桌面端测试版窗口布局略有不同，详见 [desktop/README.md](desktop/README.md)。</sub>

## 功能

**基础体验**

- 首页：提供近似于网易云官方客户端的功能，提供日推、雷达、漫游、歌单推荐等
- 搜索：支持高级搜索 (即通过歌词、歌词翻译等内容也能找到你想要的歌曲)
- 其他功能：可在歌曲“更多”菜单内找到，包含添加到歌单、下载、歌曲/歌手/专辑信息等，后续补全功能

**播控体验**

- 基于 ExoPlayer，支持稳定后台播放、媒体通知、锁屏和耳机控制。
- "正在播放" 页中可调节音质、倍速和定时播放，查看播放队列等。

**歌词**

- 支持逐字、逐行歌词显示。
- 歌词进度支持跟随进度条滑动，试试在播放时滑动进度条，有惊喜。
- 点击歌词可跳转到对应位置，手动滑动后会自动恢复跟随播放进度。
- 支持 Lyricon 词幕，可在设置中开关。
- 歌词页长按还可分享歌词海报

**离线下载**

- 在歌曲的「更多」菜单中下载，可自选保存目录（默认保存在应用私有目录）。
- 在「我的 → 我的下载」中查看、播放、删除已下载歌曲，断网时也能听。

**账号**

- 支持扫码、短信验证码和手机号密码登录。
- 登录状态会加密保存在设备上（Android Keystore / DPAPI）
- 修改默认登录设备名称，更加直观。在官方app会显示 "REDMI K90 · Nocturn" 这样的设备标识而不是默认的 "pc"

**外观**

- 使用 Material 3 Expressive 设计
- 支持动态取色，提供 Material 3（SPEC2021）和 M3E（SPEC2025）两套取色风格。
- 自适应UI框架，支持多种设备显示、无极窗口大小调节等

## 安装与使用

- **Android**：安装包见仓库的 [GitHub Releases](https://github.com/XSong1205/Nocturn/releases)。系统要求 Android 7.0（API 24）及以上。注意 Android 12 以下无法调用模糊，Android 10 以下不支持Accompanist-Lyrics-UI，采用基础视图。
- **Windows**：x64 桌面版，与 Android 端是同一个应用，支持扫码、验证码、密码登录，快捷键、右键菜单和文件拖放，可打包为免安装目录。使用说明见 [desktop/README.md](desktop/README.md)。
- 建议登录使用。

## 鸣谢

- [Accompanist Lyrics UI](https://github.com/6xingyv/accompanist-lyrics-core)：歌词渲染组件
- [api-enhanced](https://github.com/NeteaseCloudMusicApiEnhanced/api-enhanced)：网易云音乐 API 实现


