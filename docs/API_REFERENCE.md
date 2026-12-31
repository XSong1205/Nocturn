# API Enhanced 文档查阅与 LocalAPI 对照

查阅与实现更新日期：2026-11-01。

来源：[部署服务文档](https://ncmapi.rpixel.online/docs/)；Docsify 页面实际加载 [home.md](https://ncmapi.rpixel.online/docs/home.md)。2026-11-01 19:21 重新抓取完整正文，发现相较上次快照新增 41 个正式接口声明，以及仅在示例中新增的 `/comment/add`，共 42 个新文档路径。完整目录、响应核对和证据见 [Docs 重抓记录](DOCS_REFRESH_2026-11-01.md)。本文保留现有实现对照。

参考服务此前返回 `4.36.2`，本次重抓时 `/inner/version` 已返回 `4.41.1`，与当前内置 npm 版本号相同。但新文档中的新版搜索、banner v3 等模块仍不在锁定 npm 包中，不能只按版本号推断模块集合。当前白名单共 81 个接口（其中 `qq/search`、`qq/lyric/qrc` 是非上游的 QQ 音乐路由：匿名、目标主机写死、不转发 Cookie；前者返回规范化歌曲列表，后者返回未解密的 QRC 密文，由 Kotlin 侧解密转换）；上轮新增的 16 个接口重点覆盖歌单发现、歌单维护及收藏库，本轮新增首页用的 `/personalized/newsong`。

## 通用调用规则

- 上游 HTTP 服务同时支持 GET/POST；Cookie 可放在 POST JSON 的 `cookie` 字段中。原生客户端不依赖浏览器 Cookie 自动携带。
- 文档明确提示上游 HTTP 服务默认有两分钟缓存，POST 与二维码登录请求需通过 URL 时间戳区分请求；`301` 通常与未登录、Cookie 未携带或缓存有关。
- 当前内置服务直接调用 npm 模块，未加载上游 Express 和缓存中间件，因此不需要照搬 HTTP 缓存规则。将来如实现远程服务客户端，必须单独处理 `timestamp`。
- 文档的 `noCookie=true` 用于控制上游 HTTP 服务是否在响应头设置 Cookie；已在固定版本 `server.js` 中核对。当前内置服务不设置 Cookie 响应头，登录 Cookie 保留在响应体。
- `code` 与 HTTP 状态需分别处理；二维码业务状态、需登录、试听限制和 `url: null` 不能笼统变为网络错误。
- 分页规则因接口而异：常见 `limit/offset`、`more/hasMore`；首页发现使用 `cursor`。推荐歌单 `/personalized` 不支持 `offset`。
- 封面可使用 `?param=宽y高` 请求合适尺寸，避免列表加载原图。

## 登录与账号

二维码流程：

1. `/login/qr/key` 获取 key。
2. `/login/qr/create` 通过 key 取得二维码内容；`qrimg` 可请求 base64 图片，也可以客户端自行渲染。
3. `/login/qr/check` 轮询状态：`800` 过期、`801` 等待扫码、`802` 等待确认、`803` 授权成功并返回 Cookie。
4. 保存凭证后通过 `/login/status` 检查状态，获取用户信息；恢复现有会话，避免反复登录。

文档说明 `/login/refresh` **不支持刷新二维码登录的 Cookie**，因此宿主应用不能假定所有会话都能通过 refresh 续期。

游客接口为 `/register/anonimous`（上游路径使用此拼写），可获取游客 Cookie。手机号登录使用 `/captcha/sent/v1`（新版，默认发送验证码路径）、`/captcha/sent`（旧版兼容）、`/captcha/verify`、`/login/cellphone`；`login/cellphone` 的 `captcha` 与 `password` 必须二选一，发送短信需要由用户操作触发。

已封装二维码三接口、登录状态和退出，以及游客登录、刷新、短信验证码发送／验证／登录、手机号密码登录、`/user/account`、`/user/subcount`。短信方式需要显式调用。Android 默认 HTTP 引擎禁用连接失败自动重试，避免重复提交登录、短信和收藏操作。

`pollQrLogin` 返回类型化扫码状态，只有 803 才接受 Cookie，toString 会脱敏。`restoreSession` 验证已有 Cookie，不重新登录或自动刷新；安全持久化凭证由宿主应用负责。

`/vip/info/v2` 使用锁定的 `vip_info_v2.js` 模块，仅接受当前账号的非空 `cookie`，不开放查询其他用户的 `uid` 参数。Android 登录或切换账号后立即检查，之后每 15 分钟检查一次。以 `data.now` 对照 `redplus` 和 `associator` 的到期时间。网络失败保留同账号最近一次结果，退出账号后恢复非会员音质。

## 登录设备名称上报

- 文档接口 `/deviceinfo/center/upload`（说明章节「上报设备中心设备名称」）：登录后调用，修改当前设备在网易云「登录设备管理」列表里显示的名称。上游 npm `4.41.1` 模块为 `deviceinfo_center_upload.js`，内部以 `eapi` 请求 `/api/deviceinfo/center/upload`，仅提交 `deviceName`（模块支持别名 `name`，本地白名单不开放别名）。
- 本地白名单路由 `/api/deviceinfo/center/upload`：`deviceName` 与 `cookie` 均为必填，`deviceName` 去首尾空白后须为 1–60 字符且不含换行／NUL；不允许透传 `os`、`deviceId` 等传输层参数。上传沿用请求 Cookie 对象里的 `deviceId`（缺省回退 `global.deviceId`）与 `os`（缺省 `pc`），与登录及后续 eapi 请求的设备标识一致，避免改到同名型号下的其他设备记录。
- KMP 封装为 `LocalApiEndpoint.DeviceInfoCenterUpload` 与 `LocalApiClient.uploadDeviceName(deviceName, cookie)`，仓储入口为 `MusicRepository.uploadLoginDeviceName(deviceName)`（`SharedMusicRepository` 实现，校验 `code == 200`；业务码 400/422 映射为名称不合规，509 映射为操作频繁，301 沿用登录失效提示，均不重试、不回显上游 `msg`）。
- 机型与文案（`data/LoginDeviceBranding.kt`，纯 Kotlin，桌面端同样编译）：从 `Build.BRAND` / `MANUFACTURER` / `MODEL` / `DEVICE` 读取并规范化品牌（如 `Redmi` → `REDMI`），去掉型号里重复的品牌前缀（`Redmi K90` + `redmi` → `REDMI K90`）。固定输出 `机型 · Nocturn`（如 `REDMI K90 · Nocturn`），总长限制在 60 字符内。
- Android 触发与提示（内置隐藏行为，无开关、不在设置页展示）：仅在每次登录成功回调（扫码 / 验证码 / 密码登录统一走 `LoginController` 的 `onAuthenticated`，即 `NocturnViewModel.reportLoginDeviceNameOnLogin`）异步触发，不在 `restoreSession` 恢复本地会话时触发；每次登录均真实上报一次，不做 `uid` 持久去重（仅单次在途任务重叠保护），不阻塞登录流程。成功后只弹 Snackbar `已以 “设备名” 身份登录`；上报失败静默处理，不影响已完成的登录，也不弹额外提示。
- 文档核对快照与哈希记录保存在已忽略的 `build/reference/deviceinfo-upload-2026-12-27/`（`home.md` SHA-256 `8cd1a20b7b859972a9cc664302f6522d7f0fd213c2ceae4544cfb264e50d94ea`，参考服务 `/inner/version` 为 `4.41.1`）。

## 找歌、歌曲与播放地址

| 文档接口 | 关键约定 | 当前 Nocturn 情况 |
| --- | --- | --- |
| `/search` | `keywords/type/limit/offset`；含单曲、专辑、歌手、歌单等 | 已封装；便利方法默认单曲 |
| `/cloudsearch` | 文档称结果更全 | 已封装；新 `search` 默认使用它 |
| `/search/suggest` | `type=mobile` 为移动端建议 | 已封装；便利方法默认 mobile |
| `/search/default` | 默认关键词 | 已封装 |
| `/search/hot/detail` | 详细热搜 | 已封装 |
| `/song/detail` | `ids` 支持逗号分隔多个 ID | 已封装，客户端每批最多 200 个 |
| `/song/url/v1` | `id`、`level`、可选 `immerseType` 与 `unblock`；支持多个 ID | 已支持 1–200 个 ID；Kotlin 使用字符串传输 ID；支持九档音质（包含 `vivid`）、沉浸声类型 `immerseType`、第三方解锁 `unblock` 以及杜比音质时自动附加 `os=pc` Cookie |
| `/check/music` | `id` 与可选码率 `br`，返回可用性结果 | 已封装 |
| `/song/music/detail` | 各种音质的文件参数 | 已封装 |
| `/song/download/url/v1` | 下载链接，与试听链接接口不同 | 尚未封装；客户端离线下载复用 `/song/url/v1` 的鉴权流地址并写入应用私有目录 |

本地可选九档音质为 `standard`、`exhigh`、`lossless`、`hires`、`jyeffect`（高清臻音）、`dolby`（杜比全景声）、`vivid`（臻音全景声）、`jymaster`（超清母带）、`sky`（沉浸环绕声）。文档还新增仅对 `level=sky` 生效的 `immerseType=c512/ste2/aac2/c51/ste/aac`，默认 `c51`，以及 `unblock` 歌曲解锁支持。Dolby 涉及设备能力和 Cookie 中的 `os=pc`，LocalAPI 适配层在 `level=dolby` 时自动注入；`vivid` 音质由上游模块配置为 `os=android, appver=9.5.61`。

Android 播放器、网络设置和新音源请求共用会员限制。非会员可选标准、极高，VIP 增加无损、Hi-Res、高清臻音，SVIP 可选全部九档。已下载的本地文件不受影响。

搜索类型白名单已加入综合搜索 `1018`。共享 `Song` 模型统一 `artists/album/duration` 与 `ar/al/dt` 等字段，`searchSongPage` 返回类型化分页数据。原有 `searchSongs` 保留旧 search 调用行为。

## 歌单、音乐库与推荐

- `/playlist/detail` 的 `tracks` 可能不完整，不能当成完整歌单。`playlistSongPage` 已使用完整 `trackIds` 选择一页，再请求详情并恢复歌曲顺序，返回下一页偏移量。
- 文档称 `/playlist/track/all` 默认取歌单歌曲数量，但固定 npm `4.41.1` 的模块实际默认 `limit=1000`。`playlistSongs` 现已显式传入 `ApiPage`，不依赖默认值。
- `/toplist` 获取榜单，榜单内容复用歌单详情；文档已废弃旧 `/top/list` 方案。当前实现方向一致。
- `/recommend/resource`、`/recommend/songs` 与私人 FM 需要登录；未登录的发现页应优先使用 `/personalized`、榜单等公开内容。本地白名单已把 `/recommend/resource` 的 `cookie` 标为必填；宿主在已登录时用它填充首页“为你推荐”歌单（账号相关的每日推荐歌单），仅当失败或结果为空时才回退到公开的 `/personalized`，回退请求同样携带 Cookie。
- Android 和 Windows 首页共用 `homeRecommendations`。登录后携带账号 Cookie 并行请求 `/personal/fm` 和 `/homepage/block/page`（`refresh=true`）。先取私人 FM 的 `data[]`，再接入首页 `HOMEPAGE_BLOCK_STYLE_RCMD` 中的 `creatives[].resources[].resourceExtInfo.song` 或 `songData`，按歌曲 ID 保序去重。Android 最多显示 12 首，Windows 最多 24 首。任一来源失败可继续使用另一路，雷达歌单复用同一份首页响应。每日推荐仍单独请求 `/recommend/songs`。
- 游客仅请求公开首页的风格推荐，标题为「歌曲推荐」。登录后的「根据你喜欢的内容推荐」只用于账号请求返回的歌曲。没有推荐时，Android 若有榜单曲目则显示「热歌速递」。
- 推荐新音乐 `/personalized/newsong` 仍可通过 `personalizedNewSongs` 单独调用，首页不再使用。白名单支持 `limit`（1–200，默认 10）与可选 `cookie`，不支持 `offset`。响应为 `result[]`，每项外层带 `picUrl` 封面，歌曲字段在嵌套的旧版 `song`（`artists/album/duration`）中。
- 首页“编辑精选”横幅已移除：Android banner 的跳转目标（网页/活动/MV）在当前宿主内不可达，接口仍保留在白名单中但不再被首页调用。
- `/recommend/songs` 已支持布尔 `afresh`；`dailySongs` 默认 false。
- `/like` 的 `like` 已改为可选并遵循默认 true；新版 `/song/like` 已支持 `id/uid/like`。适配层修复了上游把 JSON false 误当作喜欢的问题：只将 like 转换成上游比较所需的字符串，不影响其他布尔参数。
- `/user/playlist/create`、`/user/playlist/collect` 已封装；`userPlaylists` 可选择 All／Created／Collected，显式分页。
- 云端最近播放 `/record/recent/song` 已封装；它与宿主应用的本地播放历史是两个来源。
- 另外补齐 `/homepage/block/page`、Android banner、`/toplist/detail` 和 `/artist/detail`，供首页和详情页接入。
- 原始私人 FM 路径为 `/personal_fm`；Nocturn 自定义本地路径为 `/api/personal/fm`。本地鉴权封装具有自己的路径契约，不能直接替换 base URL 连接远程 API Enhanced。

### 私人漫游

私人漫游使用文档的 `/personal/fm/mode` 和 `/fm_trash`，现有 `/personal/fm` 继续只服务首页推荐。界面顺序与说明对齐网易云音乐客户端：默认模式、熟悉模式、探索模式、场景模式、拼图模式；拼图模式目前只选择该推荐模式，不包含封面拼图小游戏。

- `personal/fm/mode` 只开放 `mode`（`DEFAULT`、`FAMILIAR`、`EXPLORE`、`SCENE_RCMD`、`PUZZLE_MODE_RCMD`）和场景模式的 `submode`（文档列出的 42 个值）。场景模式必须带场景，其余模式禁止带场景；不开放模块内部可用的 `limit`。接口没有游标，每次调用都是一批新推荐，返回歌曲从根 `data` 归一化，空数组是正常的无推荐结果。
- `fm_trash` 只开放正整数字符串 `id`；不开放模块的 `alg`、`time`。两个接口都要求账号 Cookie。移出请求失败后不自动重试；客户端只有在成功回执后才从漫游队列移除该歌曲，并在当前运行中阻止它被后续批次重新加入。
- Android 与 Windows 共用 `MusicRepository.personalRoaming`、`trashPersonalRoamingSong`，各自播放器负责安装队列。漫游按顺序播放，不套用列表循环或随机来替代续播；进入前保存的播放偏好离开后恢复。当前歌曲之后只剩一首时提前取得下一批，重复、空批次或失败不自动循环请求。应用进程恢复出来的旧队列不保留漫游归属，不会因此自动请求账号推荐。

### 上轮补齐

| 能力 | 新增接口与约定 |
| --- | --- |
| 分类歌单 | `/playlist/catlist`、`/playlist/hot`、`/top/playlist`；分类 `cat`、`hot/new` 排序和 `limit/offset` 分页 |
| 精品歌单 | `/playlist/highquality/tags`、`/top/playlist/highquality`；下一页传前页最后一个歌单的 `updateTime` 为 `before`，不接受 `offset` |
| 创建与删除 | `/playlist/create` 支持 `privacy=0/10` 和 `NORMAL/VIDEO/SHARED`；`/playlist/delete` 接受 1–200 个逗号分隔 ID |
| 歌单歌曲维护 | `/playlist/tracks` 使用 `pid`、`op=add/del`、`tracks`（1–200 个歌曲 ID）；保留大 ID 字符串 |
| 歌单歌曲排序 | `/song/order/update` 使用 `pid`、`ids`（1–2000 个不重复歌曲 ID，完整顺序）；本地适配器转换为上游 `playlist/manipulate/tracks` 的 `op=update` JSON 数组，保留大 ID 精度并仅提交一次 |
| 歌单元数据 | `/playlist/name/update`、`/playlist/desc/update`、`/playlist/tags/update`；名称 1–40 字符，简介最多 1000 字符，标签最多 3 个、每个最多 40 字符，以分号分隔；空简介／空标签用于清除 |
| 专辑与歌手收藏 | `/album/sub`、`/artist/sub` 统一 `t=1/2` 为收藏／取消；`/album/sublist`、`/artist/sublist` 显式 `limit/offset` 分页 |
| 歌手全部歌曲 | `/artist/songs` 支持 `hot/time` 排序及 `limit/offset`；不受 `/artists` 热门歌曲预览数量限制 |

### 本轮补齐

| 能力 | 新增接口与约定 |
| --- | --- |
| 专辑曲目 | `/album` 的曲目可能只出现在响应根 `songs`（`album.songs` 为空数组）；客户端优先使用非空列表并在为空时回退根字段 |
| 歌手粉丝数 | `/artist/follow/count` 读取 `data.fansCnt`，匿名可用；`/artist/detail` 已不再返回粉丝数，客户端将其作为可选增强请求 |

新增写接口与收藏列表要求非空账号 Cookie，所有调用均显式触发。读取分类、精品歌单和歌手歌曲可以不传 Cookie。Kotlin 操作返回原始 `JsonObject`，保留上游业务 `code`，调用方仍需判断是否成功。

固定版上游 `playlist_tracks.js` 会嵌套首次成功响应，并在业务码 512 时重复提交歌曲。本地独立适配器只提交一次，直接返回标准响应信封；512 作为业务结果保留，不自动重试。网络错误继续走已有脱敏错误处理。文档中的 `/playlist/track/add` 和 `/playlist/track/delete` 用于视频歌单，不能替代音乐歌单增删接口。

上游组合 `/playlist/update` 直接将文本插值到 JSON 字符串，本地只开放独立元数据接口，名称或简介含引号、换行时仍按对象值传递。

## 播放上报（最近播放 / 听歌打卡 / 播放状态）

当前客户端只保留两条上报链路，彼此独立：

| 能力 | 上游接口 | 本地路由 | 触发时机 |
| --- | --- | --- | --- |
| 听歌打卡（最近播放 + 播放次数 + 收听时长） | NCBL `clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true` 的 `_plv` + `_pld` | `/api/scrobble/v1` | 起播后周期写入本地检查点；切歌、自然播完、单曲循环重播或进程重启恢复时按实际收听秒数结算并持久化补传 |
| 播放状态 | `/relay/play/state/submit` | `/api/relay/play/state/submit` | 起播、切歌、暂停/继续、跳转、每 30 秒心跳 |

约定与实现要点：

- **协议对齐 NeriPlayer / NCBL v2 文档**：`/scrobble/v1` 必选 `id`（歌曲 id）、`time`（实际收听秒数）；可选 `total`、`sourceid`（来源列表 id，缺省回退歌曲 id）、`source`（来源名称，默认 `list`）、`name`、`artist`、`bitrate`、`level`、`vip`、`fee`、`end`、`deviceName`。适配器写入真实 `fee`、`bitrate_level`、`resource_time`、`sourceId`、`sourcetype = "track"` 与实际 `time/realtime`。`fee` 仅接受 0/1/4/8，其他上游标记省略后取默认，避免本地校验 400。
- **两份独立 NCBL 文件**：先上传 `_plv`（记录播放，`app_mode = 2`），再上传 `_pld`（记录实际时长，`app_mode = 1`，`end = playend | interrupt`）。两份文件分别加密、分别上传；只有回执 `code = 200` 且 `data.successfiles` 明确包含本次文件名才算接收。外层 200 但文件被拒统一映射为非 200，绝不当作打卡成功。
- **自然结束与中断**：自然播完、播到末尾后暂停、单曲循环到末尾再重播记为 `playend`；主动切歌、停止、队列清空/进程恢复记为 `interrupt`。暂停中途不结算，恢复后仍是同一轮。每轮以 `roundId` 幂等标识，重复结算不会生成两条队列记录。
- **稳定、可命名的设备身份**：`deviceName` 默认 `Nocturn`，Android 传入 `机型 · Nocturn` 并截断到桌面日志的 32 字符上限。`deviceId = uppercaseHex(SHA-256("neriplayer-scrobble-device:" + deviceName + "\\0" + MUSIC_U"))[0..31]`，同一登录态/设备名保持稳定，换号或改名才会改变。NCBL 密文元数据与 HTTP Cookie 使用同一份桌面 profile（`mode = deviceName`、`deviceId`、`os = pc` 等）。首次上传前调用 eapi 设备命名接口（失败不影响打卡，同设备每小时最多重试一次）。
- **加密与压缩**：`clientlog3.music.163.com` 的 multipart `file` 使用 NCBL v3（ChaCha20 + RSA 包装密钥 + 元数据块）。内置 Node 18 没有原生 `zlib.zstdCompressSync`，LocalAPI 在加载上游模块前注入纯 JS 的 RFC 8878 Raw_Block zstd 编码器，确保载荷是合法 zstd 而不是 gzip。
- **账号隔离的持久化待上报队列**：客户端在私有目录为每个账号维护独立文件（`account-<uid>.json`），只保存歌曲元数据、实际 `playedMs`、结束原因、设备名与重试状态，不保存 Cookie；换号后不会用当前账号补传别人的记录。结算时先落盘再发请求，失败（网络、超时、PLV/PLD 任一被拒、401/限流等）按 15 秒起指数退避、封顶 30 分钟，App 在前台每 30 秒及登录/恢复会话时补传；成功即删除。队列最多 500 条、保留 7 天，过期/超限优先淘汰最旧的已结算项。若 PLV 已被接收但 PLD 失败/超时，适配器回传 `plvAccepted: true`，队列持久化该阶段，重试时携带 `plv_accepted: true` 只补传 PLD，避免重发 PLV 被服务端去重后再次挡住 PLD。
- **进程终止保护**：一轮播放中每 5 秒及中途暂停时，把累计实际播放内容时间写入本地开放检查点（不上传）。下次进程启动或账号恢复时，把不属于当前存活轮次的检查点按 `interrupt` 结算并进入补传队列；若当前进程仍在播则不会误拆当前轮。最多损失最后一次检查点后的几秒。
- **不再回退旧协议**：客户端不再在播放开始时发送桌面 `startplay`，也不再把失败的 NCBL 降级到非加密 `/scrobble` 或网页 `clientlogusf/weapi/feedback/weblog`。最近播放、播放次数与时长统一由成功的 `_plv` + `_pld` 提供，避免同一轮重复上报；Node 仍保留旧 `/api/scrobble`、`/api/play/start` 路由仅用于兼容旧客户端/回归测试，当前 App 不调用。
- **本地统计与计时保持不变**：本地听歌时长、按日统计、账号区分、最近播放列表与单曲实际计时器不重写；打卡直接复用同一 `trackedPlayedMs`（排除暂停/缓冲，按播放倍速折算内容时间），不会把历史每日总时长批量补传。
- **开关**：设置「播放与音质 → 音源与同步 → 听歌打卡」控制新的 NCBL 上报与补传；关闭后不再结算/发送，正在播放的未结算检查点会被丢弃。播放状态同步仍由独立开关控制。
- 触发以「已上报的歌曲」`trackedSong` 为基准，不能用 UI 状态推导换歌，原因同前：`playResolvedSongs` 会先于媒体会话写入 `player.song`。播放会话 id 在一次连续播放内保持不变，队列播完或重新起播时轮换。

## 歌词

- `/lyric` 获取普通歌词。
- `/lyric/new` 的逐字内容位于 `yrc.lyric`，不是普通 LRC。
- YRC 行示例：`[16210,3460](16210,670,0)还(16880,410,0)没...`，分别包含行开始时间、行时长、各字开始时间与时长，单位为毫秒。
- 内容前可能夹有 JSON 元数据行；解析器需要区分元数据与歌词，不应直接按 LRC 正则处理全文。
- 歌曲可能没有逐字歌词，播放页应回退到普通歌词，并处理翻译、罗马音、纯音乐及无歌词状态。

共享 `LyricParser` 已实现普通 LRC、YRC 的绝对毫秒逐字时间、多时间戳、全局 offset、JSON 元数据跳过、翻译与罗马音对齐，并在无有效 YRC 时回退到 LRC。`songLyrics` 返回类型化歌词。

## 验证与范围

- 本次 Docs 重抓：正文哈希二次核对一致，逐项对比 42 个新文档路径、11 个变化章节及安装模块，完成 9 项只读线上观察；详细结果见重抓记录。
- 上轮功能扩展验证：Node 24.19.0 的 35 项离线测试、Kotlin 的 40 项共享客户端测试通过，覆盖分页方式、参数白名单、文本清除、收藏操作、批量大 ID、512 单次提交及 Kotlin／Node 路由一致性。
- 上轮公开 smoke 的 18 类接口、19 个检查场景（精品歌单额外检查下一页游标）共 38 项本地／参考检查通过；当时参考服务为 4.36.2。分类歌单 `order=new` 可返回合法空页，按列表、总数及 `more` 核对。
- 上轮 `:local-api:assemble`、`:app:compileDebugKotlin`、`:local-api-android:lintDebug` 通过；新增接口未做设备验证。
- 官方 Node.js Mobile 18.20.4 运行库仅支持 4 KB 页设备；已有设备验证记录见 `NODE_RUNTIME.md`，本轮 LocalAPI 扩展的设备状态单独记录。
- 短信、真实账号登录、收藏与凭证恢复目前仅做隔离测试，真实账号集成验证需由宿主应用完成。

下载管理不新增 LocalAPI 路由：客户端复用 `/song/url/v1` 的鉴权流地址，将音频写入应用私有 `files/downloads/` 目录并用原子 JSON 索引持久化，离线播放时以 `file:` URI 直接交给 Media3（不经流地址续签）。其余非首版接口仍不在当前实现范围内。
