# 微博原图 · 批量下载器 v3.0（Android）

输入**一条微博**，先出**缩略图预览网格**，按「图片 / 动态视频 / 原始视频」勾选后批量下载。纯原生 Java，无第三方库、无后台服务、无数据上传。**仅适配 Android 9–16（API 28–36）**，视觉语言按 Android 17 / M3 Expressive。

> v2 新增：Live Photo 动态视频（.mov）、博文原始视频、缩略图预览、按类型/单项勾选。
>
> v2.1 修复「图片偶尔重复」；v2.2 改为按博主名建目录；v2.3 抽屉菜单「更新说明」+ 深色模式；v2.4 颜色跟随系统当前色调、精简文字；v2.5 Android 17 / M3 Expressive 布局；v2.6 放大预览、美化进度条；v2.7 进度文字提示。
>
> **v3.0 UI 全量推倒重做 + 顺序守卫**：见下方「UI 重做与顺序守卫」。
>
> v2.12 应用图标改为安卓默认绿色机器人头像：见下方「应用图标」。
>
> v2.11 抽屉菜单下移、菜单间距加大、主界面左侧右滑呼出抽屉：见下方「抽屉位置与右滑呼出」。
>
> v2.10 清空地址后预览恢复默认、三个 chip 取消对勾：见下方「清空按钮与历史记录」。
>
> v2.9 历史记录增强：首次/最后解析日期（最后高亮）、长按复制地址、单击二次确认跳转微博 App。
>
> v2.8 地址框清空按钮 + 抽屉「历史记录」（彩色标识、双击重新解析）。

## 直接安装

`WeiboImageDownloader.apk` 已用调试密钥签名，**Android 9–16（API 28–36）** 可安装；系统提示「未知来源应用」时允许即可。低于 Android 9 或高于 16 的系统不在适配范围。

使用顺序（与界面三步指示条一致，按钮按阶段自动置灰）：

1. 粘贴微博链接或 ID，点 **① 解析预览**。
2. 预览卡片里出现该微博的全部媒体，右上角复选框可单独勾选；卡片顶部三个 **chip** 按类型批量开关。
   - **图片**：静态原图（含 GIF）
   - **动态视频**：Live Photo 的实况 .mov
   - **原始视频**：视频博文的视频文件
3. 点 **③ 下载选中项**，日志显示每项实际规格、大小与保存位置。

地址框右侧的 **×** 按钮可一键清空地址（输入框为空时自动隐藏）；清空后**预览恢复默认、三个 chip 取消对勾**（手动把地址删空效果相同）。顶部左侧的**圆形菜单按钮**、或**在主界面左侧向右滑**都能拉开 M3 模态抽屉，里面有两项：「**更新说明**」（v1.0 → v3.0 全部版本变更）与「**历史记录**」；点遮罩、按返回键或向左滑都能收起抽屉。历史记录里**单击**二次确认后跳转微博 App、**双击**重新解析、**长按**复制地址。

界面自上而下按操作顺序分成四张**大圆角卡片**：三步指引条 / 地址与两个主按钮 / 筛选 chip 与预览 / 运行日志，整体可上下滚动；**总进度条与其上方的「第1/6张」文字提示常驻在预览卡片上方**。说明文字仍以使用指引和运行日志为主，另外只多了功能性的进度提示与阶段提示；标题、副标题、状态栏文字、预览计数、抽屉装饰文字、彩色角标等均未加回。

保存位置（**按博主聚合，目录内再分图片/视频**）：

```
DCIM/WeiboOrig/<博主名>/
├── 图片/   ← 静态原图（含 GIF）
└── 视频/   ← Live Photo 动态视频、博文原始视频
```

同一博主的多条微博都归到同一个文件夹，不再为每条微博建一个 ID 目录。解析后日志会打印识别到的博主名和完整目标路径。博主名里的 `/ \ : * ? " < > |` 与控制字符会被替换，取不到昵称时落到 `未知博主`。

支持的输入：

- `https://weibo.com/1234567890/RnRkOFe9Z`
- `https://m.weibo.cn/detail/5123456789012345`
- `https://m.weibo.cn/status/RnRkOFe9Z`
- 纯数字 mid 或 base62 短码 bid

**需要登录才能看的微博**：浏览器登录 `weibo.com` 后复制整串 Cookie 填到第二个输入框。Cookie 只随请求发往 `weibo.com` / `sinaimg.cn`，不保存、不外传。

## 实现要点

**双接口合并**。PC 的 `weibo.com/ajax/statuses/show` 在访客态下 `pics` 可能为 `null`、看不到 Live Photo；`m.weibo.cn/statuses/show` 能返回完整 `pics[]`（`type=livephoto` + `videoSrc`）。所以两个都请求并按 pid 去重：

- H5：`pics[].large.url`、`pics[].thumbnail.url`、`pics[].videoSrc`
- PC：`pic_ids` + `pic_infos[id].{large,thumbnail,video}`
- 视频：`page_info.media_info.playback_list[].play_info.url`，另收 `mp4_hd_url` / `mp4_720p_mp4` / `stream_url_hd` / `video_sources` 等直链
- 兼容转发微博 `retweeted_status`、根节点 `live_photo` 列表

**原图规格回退**。对每张图依次试 `original → oslarge → woriginal → large → mw2000 → bmiddle`，用图片魔数（JPEG/PNG/GIF/WEBP/HEIF）校验，避免把降质副本或错误页当原图；日志写明实际规格。

**视频下载**。候选按清晰度打分（mp4 优先、分辨率/`label=1080p`/码率加权，m3u8 排末尾），逐个尝试带 Referer 与不带 Referer 两种请求，规避新浪图床防盗链；`video.weibo.com/media/play?livephoto=...` 会跨协议 302 到 `.mov`，由 `Net.open` 手动跟随。只有 HLS 时解析主播放列表选最高码率变体，把 ts 分片顺序拼接成可播放的 `.ts`。流式写入，不整段读进内存；响应体开头是 `<` / `{` 时判定为错误页并换下一个候选。

**缩略图**。`pic_infos[].thumbnail.url`（wap180）或把封面/大图规格换成 `wap180`，异步加载 + `LruCache`，GridView 复用时用 URL tag 防错位，失败自动去掉 Referer 重试。

**存储**。`fetchMedia` 同时返回博主昵称（`user.screen_name` / `name`，转发时回退原博主），清洗后作为目录名。Android 10+ 用 `MediaStore` + `RELATIVE_PATH`，无需存储权限，`IS_PENDING` 保证写完才可见；Android 9（适配范围内唯一需要权限的版本）申请 `WRITE_EXTERNAL_STORAGE` 写 DCIM 公共目录并触发媒体扫描。下载失败会删掉占位行，不留空文件。

并发 3 线程，带进度、成功/失败统计与逐项日志；主线程不碰网络。

## UI 重做与顺序守卫（v3.0）

**适配范围**。`minSdk 28`（Android 9）～ `targetSdk 36`（Android 16）；视觉语言仍按 Android 17 / M3 Expressive，但不再为 API 21–27 保留兼容分支。`WRITE_EXTERNAL_STORAGE` 只剩 `maxSdkVersion=28`，`ensureStoragePermission()` 只在 Android 9 申请；系统栏图标明暗、缩略图 outline 裁剪等也去掉了低版本判断。Android 16 强制 edge-to-edge 与主动实现的透明系统栏/insets 处理正好一致。`apksigner` 以 `--min-sdk-version 28` 签名，只产出 **v3 签名**（v3 从 API 28 起即可用，完整覆盖适配范围，无需再叠 v1/v2）。

**布局按操作顺序重排**。整个内容区自上而下就是一条操作流水线：

| 顺序 | 区域 | 内容 |
| --- | --- | --- |
| 0 | 三步指引条 | ① 解析预览 / ② 勾选媒体 / ③ 下载选中项，当前步用系统强调容器高亮 |
| 1 | 地址卡片 | 地址框 + 清空 ×、Cookie 框、**① 解析预览**（tonal）与 **③ 下载选中项**（filled）左右并排 |
| 2 | 进度区 | 「第1/6张」文字 + M3 Expressive 美化进度条，常驻预览上方 |
| 3 | 预览卡片 | 三个筛选 chip 移入卡片顶部（与作用对象同卡）+ 336dp 缩略图网格 |
| 4 | 日志卡片 | 「运行日志」标题 + 60dp 滚动区 |

两个主按钮按 ① → ③ 左右横排、56dp 全圆角 pill；筛选 chip 从原来的输入卡片挪到预览卡片顶部，chip 与它作用的网格不再分家。指引条下方一行小字是**阶段提示**（`UiState.phaseHint`），属于使用指引的一部分。

**顺序守卫**。新增 `UiState.java`（纯 Java，不依赖 Android，可单测），把流程固化为状态机：

```
IDLE ──①解析──> PARSING ──有结果──> READY ──③下载──> DOWNLOADING
 ↑                  │                 │  ↑                 │
 └──── 清空/失败 ───┴─────────────────┘  └── 完成/重新解析 ──┘
```

- `canTransition(from, to)` 拒绝非法跳跃（如 IDLE 直接 DOWNLOADING、PARSING 直接下载），同阶段幂等，任意阶段可回 IDLE；
- `guard(phase, action, hasInput, hasChecked)` 返回 `null` 放行、否则返回**具体原因**：「请先点 ① 解析预览」「还没有勾选任何媒体」「解析进行中，请稍候」等；拒绝时同时给 toast 与运行日志，不再「点了没反应」；
- `applyState()` 是**唯一**刷新入口：按钮启用态与 M3 disabled 样式（淡容器 + 次级文字 + 降透明度）、输入框忙碌禁用、chip / 网格在 ② 之前不可操作、步骤条高亮与阶段提示，全部由 `phase` 推导；
- 地址有无、勾选变化实时回调 `applyState()`，所以 ① 按钮随地址出现而亮、③ 按钮随勾选变化而亮；
- 解析成功有结果进 READY、零结果或异常退回 IDLE；下载完成回到 READY（可再勾选重下），地址被清空则回 IDLE；READY 允许重新解析。

**清空是合法中断动作**（`CLEAR` 与 `MENU` 守卫恒放行）：解析中清空靠 `parseGeneration` 丢弃在途结果；下载中清空**保持 DOWNLOADING 阶段**（防止并发起新任务），下载用已勾选列表副本继续跑完，完成后再回 IDLE。

**不变**：历史记录三种手势、抽屉位置与 72dp 右滑、系统动态色调、安卓默认机器人图标、博主名目录结构、调试签名密钥、旧文件不迁移不删除。

## 抽屉菜单与深色模式（v2.3）

**抽屉菜单（v2.3 引入，v2.5 改为 M3 模态样式）**。顶部为系统 `android.widget.Toolbar`，内放 48dp 圆形 icon button 打开 Navigation Drawer。抽屉为纯框架实现（`SlideDrawerLayout`），不引入 AndroidX / MDC 依赖，支持从左边缘右滑打开、打开后左滑或点遮罩关闭、返回键关闭。菜单项「更新说明」用系统对话框展示全部版本历史。v2.5 起几何与动效按 M3 模态抽屉规范重做；v2.11 把右滑命中区从 24dp 扩到主界面左侧 72dp 并支持快速轻拂，详见「抽屉位置与右滑呼出」。

菜单里「更新说明」的内容与本段一致：

| 版本 | 主要变化 |
| --- | --- |
| v3.0 | UI 推倒重做；仅适配 Android 9–16；三步顺序守卫状态机；按钮按阶段启用/置灰 |
| v2.12 | 应用图标改为 Android 系统默认绿色机器人；不再打包自定义 ic_launcher |
| v2.11 | 抽屉菜单下移（顶部留白 12→96dp）、菜单间距 16dp；主界面左侧 72dp 内右滑呼出抽屉 |
| v2.10 | 清空地址后预览恢复默认、三个 chip 取消对勾、进度归零；处理在途解析/下载 |
| v2.9 | 历史记录：首次/最后解析日期（最后高亮）、长按复制地址、单击二次确认跳转微博 App；兼容旧历史数据 |
| v2.8 | 地址框清空按钮；抽屉「历史记录」（博主/地址/微博日期/解析日期、按博主配色、双击重新解析） |
| v2.7 | 进度条上方新增「第1/6张」文字提示；按内容自动用「张」/「项」；解析中 / 待命 / 完成状态文字 |
| v2.6 | 放大预览、压缩日志；总进度条上移并改为 M3 Expressive 美化样式；FA「file-lines」图标；chip 选中强高亮 |
| v2.5 | Android 17 / M3 Expressive 布局：大圆角卡片分区、pill 按钮与 chip、edge-to-edge、M3 模态抽屉与 emphasized 动效 |
| v2.4 | 颜色全部跟随系统当前色调（含动态取色）；移除自定义红/紫/青色块；界面只留使用指引与运行日志说明 |
| v2.3 | 抽屉菜单「更新说明」；深色模式自适应系统；配色改走系统主题与夜间资源；标准 Toolbar；状态栏/导航栏跟随 |
| v2.2 | 保存目录改为 `DCIM/WeiboOrig/<博主名>/图片` 与 `.../视频`；旧文件原样保留；同名覆盖精确匹配路径 |
| v2.1 | 修复图片偶尔重复：URL 文件名归一身份、兜底去重、身份哈希文件名、同名只覆盖不新增 |
| v2.0 | 缩略图预览网格、按类型/单项勾选；Live Photo 动态视频与原始视频；双接口合并；视频取最高画质/HLS 合并 |
| v1.0 | 首版：单条微博批量下载原图、双接口回退、原图规格逐级回退、存相册、可选 Cookie |

**深色模式自适应系统（v2.3 引入，v2.4 保留）**。主题基于系统 `@android:style/Theme.Material[.Light].NoActionBar`，`values-night/styles.xml` 同名覆盖 Manifest 的 `AppTheme`，避免冷启动白闪。Manifest 声明 `uiMode` 的 `configChanges`，切换深浅色时**不重建 Activity**：`onConfigurationChanged` 里重新按当前 Configuration 取调色板、`getTheme().applyStyle` 叠加对应主题属性、统一刷新所有 View 与状态栏/导航栏（含 `LIGHT_STATUS_BAR` / `LIGHT_NAVIGATION_BAR` 图标明暗）。解析结果、勾选状态和正在进行的下载都不会因为切主题而丢失。

> v2.3 曾把颜色放在 `values/colors.xml` 与 `values-night/colors.xml` 里按深浅各自定义一套，这套做法在 v2.4 已移除，详见下节。

## 系统色调与界面精简（v2.4）

**颜色跟随系统当前色调**。v2.3 那套自定义色板里带了红 / 紫 / 青等语义色（例如「动态视频」的紫色角标），本质还是应用自己定的色相，跟系统当前色调不一致，显得杂乱。v2.4 直接删掉 `values/colors.xml`、`values-night/colors.xml` 和三个自定义 ripple drawable，改为运行时从**系统当前主题**解析颜色：

| 用途 | 来源 |
| --- | --- |
| 背景 | `?android:attr/colorBackground` |
| 主文字 / 次文字 | `?android:attr/textColorPrimary` / `textColorSecondary` |
| 唯一强调色 | Android 12+ `system_accent1_200`（深色）/ `_500`（浅色），跟随壁纸动态取色；低版本回退 `?android:attr/colorAccent` |
| 强调色上的文字 | 按强调色感知亮度自动取黑/白 |
| 缩略图占位、分隔线 | 由系统背景与系统文字按 10% / 12% 比例派生 |
| 按钮按压反馈 | 系统 `?android:attr/selectableItemBackground` |

也就是说，系统当前是紫色，按钮、复选框、进度条就是紫色；换成蓝色或换壁纸，App 跟着变，不再有写死的红/紫/青。主题用 `createConfigurationContext(当前 cfg)` + `AppTheme` 取色，系统深浅色、厂商主题、动态取色都自动生效；只有系统属性解析失败时才用中性灰兜底。状态栏、导航栏也统一用系统背景色，图标明暗按深浅切换。

**界面精简**。除「使用指引」与「运行日志说明」外，其余装饰全部移除：

- 去掉 Toolbar 标题与副标题、状态文字、预览计数；进度与统计统一写进日志；
- 去掉预览格子的彩色规格角标，只留缩略图、勾选框与编号；
- 去掉抽屉头部（应用名 / 版本号 / 底部提示）与分隔线，只留「更新说明」一项；
- 去掉输入框上方的两个标签，靠 hint 承担指引；输入框沿用系统 EditText 样式，不再铺自定义底色；
- 保留的控件一律只用系统色，界面上只剩一种强调色。

「更新说明」对话框同步补上 v2.4 及之后条目，v1.0 → v3.0 的完整历史都在里面。

## Android 17 风格布局（v2.5）

Android 17 延续并扩展 **Material 3 Expressive**（动态取色、大圆角形状、tonal 分层表面、emphasized 动效），并把 **edge-to-edge** 从建议变成平台要求。v2.4 虽然色调对了，但还是「一堆控件平铺」，所以 v2.5 按这套语言重排，同时**不引入任何第三方库、不新增装饰文字**。

**整体结构**：四张 28dp 大圆角卡片分区——使用指引 / 输入与操作 / 预览 / 运行日志，卡片间 12dp，内边距 16~18dp，整体放在 `ScrollView` 里，小屏不会被挤坏。层次靠**同一套系统色调的不同深浅**堆叠（surface、surfaceHigh、surfaceVariant、accentContainer 都由系统背景色与系统动态强调色按比例混合），而不是描边和阴影。

**组件**：

| 组件 | v2.5 做法 |
| --- | --- |
| 顶栏 | 系统 Toolbar + 48dp 圆形 icon button（state layer 跟随系统色） |
| 文本框 | 填充式大圆角 field，系统派生 surfaceVariant 底、无边框 |
| 筛选 | 三个全圆角 **chip**，选中态用系统派生 tonal 容器，未选中态细描边 |
| 主/次按钮 | 56dp 全圆角 **pill**，filled + tonal 两级，ripple 裁剪成 pill |
| 缩略图 | 16dp 圆角并用 outline 裁剪，选中态加系统强调色描边 |
| 进度 | 预览卡片上方的 M3 总进度条（v2.6 已上移并美化，见下节） |

**edge-to-edge**：状态栏与手势导航栏设为透明、关闭系统对比度蒙层，背景延伸到全屏；`mainRoot` 通过 `setOnApplyWindowInsetsListener` 消费系统栏 insets，内容自动避开时钟与手势条，系统栏图标明暗随深浅切换。targetSdk 30 不受 Android 15+ 的强制约束，这里主动按新规范实现。

**M3 模态抽屉**：按 Material 3 的 compact 断点规范——

- 宽度上限 **360dp**，且始终留出 **56dp** 内容边（手机上实际约 304dp）；
- 只圆**结束边** 28dp（左侧抽屉即右侧两角），不是四角全圆；
- 菜单项为 **56dp 高、28dp 全圆角 active indicator**，左右 28dp 对齐、24dp 图标；
- scrim 浅色 32% / 深色 60%，层次靠 tonal 表面而非 elevation 阴影；
- 动效改用 M3 **emphasized decelerate**（打开 300ms）与 **emphasized accelerate**（关闭 250ms）；
- 顶部只留留白，不添加应用名、版本号、底部提示等装饰文字；v2.11 起留白加大到 **96dp**，菜单整体下移；
- 两个菜单项之间 **16dp** 间距（v2.11），不再紧挨；56dp active indicator 几何不变；
- 主界面左侧 **72dp** 内右滑呼出（v2.11），打开后左滑 / 点遮罩 / 返回键关闭。

> 说明：M3 Expressive 在宽屏上更推荐 expanded navigation rail；本 App 面向手机竖屏（compact 断点），按规范使用模态抽屉。Android 17 的系统级毛玻璃模糊需要 `Window` 级 blur 或 MDC 组件，纯框架实现里用略微透气的半透明 tonal 表面近似，未引入模糊依赖。

## 预览与进度微调（v2.6）

**空间分配**。预览网格从 196dp 提到 **336dp**，一次能看到更多缩略图；运行日志滚动区从 104dp 压到 **60dp**（卡片内边距也收紧），把屏幕空间让给预览。整体仍是 `ScrollView` 里的四张卡片，小屏靠滚动适配。

**总进度条**。从预览卡片内部移到**预览框架上方常驻**，不再随 busy 状态隐藏：

- 解析阶段跑 indeterminate 段动画（1300ms 循环）；
- 解析完成归零；下载开始按 `完成项 / 总项` 实时推进，每完成一项（成功或失败都算）更新一次，完成后置满；
- 样式自绘 `ExpressiveProgress`：12dp 全圆角 pill 轨道、同高圆角指示段、末端 6dp **stop indicator** 圆点（100% 时收起），比系统细线 ProgressBar 更有 M3 Expressive 的厚度感；
- 轨道色取系统派生的 `accentContainer`，指示段与 stop 圆点取**系统动态强调色**，系统色调一变整条跟着变，没有任何写死色值。

**三个筛选 chip 的明显性**。「图片 / 动态视频 / 原始视频」选中与未选中做成强弱分明的两种状态：

| 状态 | 背景 | 文字 | 附加 |
| --- | --- | --- | --- |
| 选中 | 系统强调色**实心** pill | 对比色 + 加粗 | FA「check」勾选图标 |
| 未选中 | 中性 surfaceVariant + 细描边 | 次级文字 + 常规字重 | 无 |

**「更新说明」图标**。抽屉菜单图标换成与 **Font Awesome 6 Solid「file-lines」（原 file-text，U+F15C）** 语义/形状匹配的矢量图形（带折角的文档 + 三行文本），比原来的系统 info 图标更贴合「变更记录」。为保持零第三方库、不打包外部字体资产，用 `android.graphics.Path` 按 FA 的 24×24 轮廓重绘（`FaIcons.java`），颜色由系统调色板传入，同样跟随系统色调；选中 chip 的勾也对应 FA「check」（U+F00C）。

## 进度文字提示（v2.7）

v2.6 的进度条只有图形，用户看不出「现在第几个 / 一共几个」。v2.7 在总进度条**正上方**加一行 13sp 加粗文字，颜色取**系统动态强调色**（与进度条指示段同色，换壁纸/换深浅一起变），不新增装饰元素。

格式就是 `第N/M + 量词`：

| 阶段 | 显示 |
| --- | --- |
| 空闲 / 解析完成 | `待命` |
| 解析中 | `解析中…` |
| 下载开始 | `第1/6张` |
| 每完成一项 | `第2/6张` → … → `第6/6张` |

**量词按内容自动选**：本次勾选项全是静态图片时用「**张**」（贴合「第1/6张」的例子）；只要包含动态视频或原始视频，就用「**项**」，避免把视频也叫成「张」。

N 表示**当前处理到第几项**（已完成数 + 1，完成时钳到 M），所以一开始就是 `第1/6张`；进度条本身仍按「已完成 / 总数」推进，两者语义分工明确。文字与进度条在**同一次 UI 刷新**里更新，不会一个动了一个没动；下载结束时再收尾写一次最终值，避免并发刷新顺序导致停在中间项。文字生成是 `UiLogic.progressText` 纯函数，零项、负数、越界、空量词都有单测覆盖。

## 清空按钮与历史记录（v2.8–v2.10）

**地址框清空按钮**。地址输入框右侧内置 40dp 圆形 icon button，图标为 Font Awesome「circle-xmark」（U+F057）同款矢量图形，颜色跟随系统。输入框为空时按钮自动隐藏（`TextWatcher` 控制），有内容时显示，点一下清空地址并把焦点留在输入框；Cookie 框不受影响。

**清空后恢复默认（v2.10）**。`TextWatcher.onTextChanged` 用 `UiLogic.shouldResetOnClear(wasEmpty, nowEmpty)` 判定，只在「**有内容 → 空**」时触发 `resetPreviewAfterClear()`：初始本来就是空、重复空、正在输入内容都不触发，所以刚打开 App 或粘贴新地址时不会误清预览。点 × 与手动把地址删空走同一分支，行为一致。触发后：

| 项 | 恢复为 |
| --- | --- |
| 预览网格 | 清空解析项与缩略图，回到空白默认态 |
| 三个 chip | 去掉 FA 勾选、回到描边弱态（未选中） |
| 总进度 | 进度条归零、文字回到「待命」 |
| 其它 | 清掉当前微博 ID / 博主名、取消在途缩略图任务 |

chip 状态不是硬写 `false`，而是 `items.clear()` 后由 `syncChips()` 经 `allChecked()` 自然推导出来（空列表 → 全 false），因此按钮与格子永远一致；重新解析新微博时 `syncChips()` 又会按新项同步回来，不会出现「按钮无勾但格子全勾」的矛盾。

**在途任务处理**。`parseGeneration` 代次机制：清空时自增，解析成功回调发现代次已变就丢弃结果并写日志，不会把旧缩略图回填到已清空的预览；解析 `finally` 仍照常收尾进度与按钮状态。若清空发生在**下载中**，不打断下载（用的是已勾选列表副本），也不与实时进度打架，等下载完成后再把进度收回到「待命」。

**抽屉「历史记录」**。抽屉从一项扩为两项，第二项图标是 Font Awesome「clock-rotate-left / history」（U+F1DA）同款。点击弹出全部历史记录，每条展示四个字段：

| 字段 | 来源 |
| --- | --- |
| 博主名字 | `user.screen_name` / `name`，按目录名规则清洗 |
| 地址 | 用户粘贴的链接；若只粘了 ID / 短码，补成 `https://m.weibo.cn/detail/<id>` |
| 微博日期 | 接口 `created_at`（H5 与 PC 都取，转发回退原微博），归一成 `yyyy-MM-dd HH:mm` |
| 首次解析 | 这条微博**第一次**被解析的本机时间 `yyyy-MM-dd HH:mm` |
| 最后解析 | 这条微博**最近一次**被解析的本机时间，用系统动态强调色加粗**高亮**显示 |

微博日期的 `created_at` 写法很杂：H5 可能是 `2025-1-2 12:34:56` / `1-2 9:05` / `2小时前`，PC 是 `Thu Jan 02 12:34:56 +0800 2025`。`WeiboClient.normalizeStatusDate` 用纯字符串规则统一，英文月份手动映射、不依赖 Locale/时区；两个接口都给出日期时 `preferAbsoluteDate` 优先选带年月日的绝对日期，避免历史里只剩「2小时前」；实在取不到显示「日期未知」。

**颜色标识**。每条记录左侧有 6dp 圆角色条，整行底色是该色的极淡派生；颜色按**博主名哈希映射到 6 档 tonal 色阶**——同一博主永远同色，不同博主尽量不同色，扫一眼就能按颜色分组。色阶全部由 `Palette.historyColor` 从**系统背景色 + 系统动态强调色**按比例混合而成，不引入任何固定色相：系统换成紫色，历史色阶就是一组紫调；换壁纸、切深浅，整组一起变。

**解析日期拆成首次 / 最后（v2.9）**。同一条微博每解析一次就刷新「最后解析」，但「首次解析」永远保留最早那次；界面上分两行显示，最后一行用**系统动态强调色加粗高亮**，一眼看出哪些是最近跑过的。`HistoryLogic.merge` 在同 ID 更新时复制记录、保留 `firstParse*`、刷新 `lastParse*`，不就地改调用方对象；v2.8 只有 `parseDate` 的旧数据由 `ensureDates()` 自动补成「首次 = 最后 = 原解析日期」，覆盖安装不会丢历史。

**列表三种手势（v2.9）**。`HistoryLogic.TAP_WINDOW_MS = 400ms` 作为统一判定窗口：

| 操作 | 行为 |
| --- | --- |
| 单击 | 延迟 400ms 后弹**二次确认**「是否跳转微博 App 查看这条微博？」；确认才跳转 |
| 双击 | 400ms 内同一行第二次点击 → 取消待弹的确认框，关闭历史对话框、页面滚回顶部、回填地址并**重新解析** |
| 长按 | 取消待弹确认框，把该条微博地址写入系统剪贴板，提示「地址已复制」 |

单击延迟执行、双击与长按时 `removeCallbacks` 取消，三者互不误触发。跳转确认框显示完整地址；确认后 `openInWeibo` 依次尝试：微博详情页 scheme `sinaweibo://detail?mblogid=<id>` → 按包名 `com.sina.weibo` 交给微博处理网页地址 → 未装微博时回退系统默认应用（一般是浏览器）。每一步单独兜底 `ActivityNotFoundException`，不会因没有对应应用而崩。

**存储边界**。持久化用本机 `SharedPreferences` + JSON（`HistoryStore`），只写解析元信息（含首次/最后解析时间戳），最多保留 100 条（超出丢弃最旧），同 ID upsert 去重。不保存 Cookie、不保存媒体文件、不联网上传；覆盖安装保留历史，也不影响旧版目录里的图片和视频。纯逻辑（地址规范化、日期格式、颜色档位、去重合并、首次/最后保留）拆在 `HistoryLogic`，可单测。

## 抽屉位置与右滑呼出（v2.11）

**菜单位置**。抽屉顶部留白由 12dp 改为 **96dp**（`UiLogic.DRAWER_TOP_SPACE_DP`），「更新说明」「历史记录」两项整体下移；两项之间加 **16dp** `topMargin`（`DRAWER_ITEM_GAP_DP`），不再紧挨。菜单项本身仍是 56dp 高、28dp 全圆角 active indicator、28dp 左内边距、24dp FA 图标，**只改位置与间距，不动 M3 几何**；顶部依然不加应用名 / 版本号 / 装饰文字，底部弹性 spacer 不变，所以小屏上菜单也不会被挤出可视区（96 + 56 + 16 + 56 = 224dp）。

**主界面左滑右出**。之前只有最左 24dp 一条窄边能起拖，手机上手势导航一来基本划不中。v2.11 改为：

| 项 | v2.10 | v2.11 |
| --- | --- | --- |
| 起拖命中区 | 左 24dp | 左 **72dp** |
| 起拖阈值 | 12dp | **8dp** |
| 快速右滑 | 不单独处理 | 水平位移 > **24dp** 即直接打开 |
| 系统返回手势冲突 | 未处理 | API 29+ 声明排除区 |

`SlideDrawerLayout.onInterceptTouchEvent` 用 `UiLogic.isEdgeSwipeStart` 判定起拖点、`UiLogic.isHorizontalSwipe` 判定方向（水平位移过阈值且明显大于垂直位移，垂直滚动主界面不受影响）；进入拖拽后 `startTranslation + dx` 经 `clampTranslation` 钳在 `[-width, 0]`，scrim 透明度按露出比例联动，松手由 `shouldOpen` 按位置/方向决定开合。快速轻拂（还没进入拖拽就松手）在 `ACTION_UP` 里单独判定并 `setOpen(true)`，同时**返回 false 让子 View 正常收到 UP**——所以在左侧区域点汉堡按钮、点输入框、上下滚内容都不会被手势吃掉。

**与系统返回手势的冲突**。Android 10+ 的左边缘「返回」会和右滑呼出抽屉抢同一条边。按官方 `DrawerLayout` 的做法，在 API 29+ 用 `setSystemGestureExclusionRects` 声明左边缘中段排除区：宽 72dp、高最多 200dp、以中段为中心，顶部/底部各留 48dp 给状态栏与手势导航栏（尺寸由 `UiLogic.gestureExclusionRect` 纯函数算出，可单测）。**抽屉打开时立即清空排除区**，让系统返回手势恢复可用。部分厂商 ROM 对排除区有自己的裁剪策略，若仍被系统手势抢走，用顶部圆形菜单按钮打开即可，功能不受影响。

**不变**：抽屉宽度上限 360dp / 留 56dp 内容边、只圆结束边、scrim、emphasized 动效、颜色跟随系统、历史记录三种手势、以及「抽屉打开后左滑 / 点遮罩 / 返回键关闭」。

## 应用图标（v2.12）

**改为安卓默认机器人头像**。v2.11 及之前打包的是自己画的红色「图片下载」图标（`mipmap-xxxhdpi/ic_launcher.png`，192×192）。v2.12 把这个文件删掉，Manifest 的 `android:icon` 直接指向 framework 的公开资源：

```xml
android:icon="@android:mipmap/sym_def_app_icon"
```

也就是 `android.R.mipmap.sym_def_app_icon`（资源 ID `0x010d0000`），系统在没有应用图标时给 launcher 的那个**绿色安卓机器人头像**（带折角阴影，无文字、无网格背景）。各密度 png 都在 framework 里，APK 不再自带任何图标文件；`aapt2 dump xmltree` 可看到 `android:icon=@0x010d0000`，`res/` 里已无 `ic_launcher`。

选 `mipmap` 版而不是 `@android:drawable/sym_def_app_icon` 的原因：后者是 API 26+ 的 `adaptive-icon` XML，minSdk 21 上解析会失败；`mipmap` 版是纯 png，从 Android 5.0 起各版本都能正常取到。它是 framework 的 **public 资源**，ID 跨 Android 版本冻结稳定，不会因 ROM 版本变化指错资源。

`aapt2 dump badging` 对 framework 资源引用会打印 `icon=''`（只显示 APK 内资源路径），这是工具输出行为，不代表没有图标；实际安装后桌面显示系统默认机器人。`<activity>` 未单独声明 icon，会继承 application 的这项设置。

## 保存目录（v2.2）

旧版按微博 ID 建目录，同一博主发十条就散成十个文件夹，确实乱。新版改成：

```
DCIM/WeiboOrig/<博主名>/图片/
DCIM/WeiboOrig/<博主名>/视频/
```

**为什么根目录是 DCIM**：Android 10+ 的 MediaStore 对一级目录有白名单——图片（`Images` 表）只允许 `DCIM` / `Pictures`，视频（`Video` 表）只允许 `DCIM` / `Movies`。要让图片和视频落在**同一个博主文件夹**里，唯一两边都允许的根就是 `DCIM`。两边仍各自用标准的图片表 / 视频表写入，MIME 正确，相册与视频播放器都能正常识别；没有使用非标准的表或 hack。

**更新安装不影响已保存内容**，三重保证：

1. 新版只写 `DCIM/WeiboOrig/...`，完全不读、不改、不删旧版 `Pictures/WeiboOrig/<微博ID>` 与 `Movies/WeiboOrig/<微博ID>` 下的文件；
2. 同名覆盖逻辑从「只按文件名查」升级为「**文件名 + RELATIVE_PATH 精确匹配**」，即使新旧文件名相同，也不会误命中旧目录里的那条记录并把它覆盖掉；
3. App 不执行文件迁移或清理，覆盖安装后旧文件原封不动。v2.8 起仅在本机 `SharedPreferences` 保存解析历史元信息（博主、地址、微博日期、首次/最后解析日期），**不保存 Cookie、不保存媒体文件、也不改动任何已下载内容**。

也就是说：**旧图仍在原来的 Pictures / Movies 位置，新下载进 DCIM 的博主文件夹**，两边互不干扰。解析后日志会明确打印「旧版目录里的内容保持原样，不会改动」。

文件名仍保留微博 ID 前缀（例如 `RnRkOFe9Z_img_01_a3f0c21e.jpg`），方便在同一博主目录里区分这条图片来自哪条微博；重复下载同一项依旧覆盖而不新增副本。

## 重复问题修复（v2.1）

之前偶尔出现同一张图被存两份，有两个独立原因，都已修掉：

**① 解析层把同一张图算成两项。** 旧版优先用接口返回的 `pid` 当去重 key，但同一张图在不同来源里 pid 形态并不一致：H5 `pics[].pid`、PC `pic_ids[]`、`pics[]` 里的纯字符串 URL、转发层级 `retweeted_status` 都可能给出不同写法；域名（wx1/wx3/tvax2）、规格段（large/mw690/original）、扩展名（jpg/png/webp）也各不一样。于是同图产生两个 key，下载成 `_img_01.jpg` 和 `_img_02.jpg`。

现在统一用**图片 URL 的文件名**归一身份（去域名、规格段、扩展名、查询串，转小写），所有解析路径共用；`fetchMedia` 返回前再按身份兜底合并一次，视频改按 `object_id`（PC/H5 最稳定）归一，根节点 `live_photo` 列表按视频 URL 交集合并到已有实况项。不同图片不会被误合并——单测里有专门用例覆盖。

**② 重复下载同一条微博会生成副本。** 旧版每次都向 MediaStore 插新行，同名文件被系统自动改名成 `xxx (1).jpg`。现在：

- 文件名带上媒体身份哈希，同一项永远是同一个名字；
- 保存前按文件名查已有记录，**存在就覆盖**、不再插入新行，日志显示「已覆盖 · …」；
- Android 9 及以下直接覆盖同名文件；
- 覆盖时若本次下载失败，**不会删掉上一次成功的文件**；
- 下载前还会按 key 再去重一次，日志提示合并了几个重复项。

因此重新解析、重新点下载，相册里始终只有一份。

## 自行构建

方式一：Android Studio 打开本目录（Gradle 8.7 + AGP 8.5.2 + JDK 17），运行 `assembleDebug` / `assembleRelease`。

方式二：不装 Android Studio：

```bash
bash build_apk.sh
```

需要 `java`(JRE 11+)、`curl`、`unzip`、`python3`、`keytool`；脚本自动从公开镜像拉 build-tools、android.jar 与编译器，产出根目录 `WeiboImageDownloader.apk`。已有 SDK 时可 `TOOLS=/path/to/android-sdk bash build_apk.sh`。脚本**先链接资源生成 `R.java`，再连同业务源码一起编译**，无 IDE 也能正确产出带夜间资源的 APK。v3.0 起 `aapt2 link` 用 `--min-sdk-version 28 --target-sdk-version 36`，`apksigner` 用 `--min-sdk-version 28`（只产出覆盖 API 28+ 的 v3 签名）；Gradle 方式需要本机装 SDK 36。

本地单测位于 `tests/`：H5 Live Photo / PC pic_infos.video / playback_list 选档 / 双接口去重 / HLS 分片 / ID 提取，外加 v2.1 的**同图多形态归一、不同图不误并、跨接口视频去重、root live 合并**，v2.2 的**博主名提取与转发兜底、目录名清洗、图片/视频同属一个博主目录且不落到旧版 Pictures/Movies 路径**，v2.3 的**昼夜判定、抽屉宽度上限与 56dp 留边、位移钳制、scrim 比例、开合手势判定**，v2.4 的**强调色对比文字、系统色派生占位**，v2.5 的**M3 尺寸常量、抽屉结束边圆角、360dp 上限与 56dp 留边、emphasized 动效时长**，v2.6 的**总进度比例与零项/越界钳制**，v2.7 的**「第1/6张」文字、量词切换、零项/越界/空量词**，v2.8 的**created_at 多格式归一、绝对日期优先、转发日期兜底、地址规范化、解析日期格式、颜色档位稳定性、历史 upsert 去重/置顶/上限**，v2.9 的**首次/最后日期保留与刷新、旧数据补日期、不同 ID 互不影响、点击窗口常量**，v2.10 的**清空触发判定（初始空/重复空/输入/删空、连续两次清空）**，v2.11 的**抽屉留白/间距常量、边缘命中区、水平滑动判定、系统手势排除区裁剪**，以及 v3.0 的**状态转换合法性/非法跳跃、进行态判定、步骤条索引、阶段提示、①/②/③ 各动作守卫、清空与菜单恒放行**，共 25 组。构建后可用 ECJ 编译运行：`java -jar ecj.jar -classpath "build/classes:json.jar:android.jar" -d out tests/com/yuanbao/weiboimg/TestMain.java`。图标可用 `aapt2 dump xmltree --file AndroidManifest.xml WeiboImageDownloader.apk` 核对 `android:icon=@0x010d0000`。

## 目录

```
app/src/main/java/com/yuanbao/weiboimg/
  MainActivity.java       v3.0 顺序布局、状态守卫、edge-to-edge、缩略图网格、并发调度
  UiState.java            UI 顺序状态机：阶段转换、动作守卫、步骤条/阶段提示（可单测）
  SlideDrawerLayout.java  M3 模态抽屉（72dp 右滑呼出、系统手势排除区、scrim、动效）
  Shapes.java             大圆角卡片 / pill / chip / 结束边圆角 / state layer
  ExpressiveProgress.java M3 Expressive 总进度条（tonal 轨道 + stop 圆点）
  FaIcons.java            FA 语义矢量图标（file-lines / check / history / circle-xmark）
  HistoryLogic.java       历史纯逻辑：地址规范化、日期格式、颜色档位、首次/最后日期、去重合并
  HistoryStore.java       SharedPreferences + JSON 持久化（仅解析元信息，兼容旧数据）
  Palette.java            系统主题属性 + 动态取色 + tonal 分层表面 + 历史色阶
  UiLogic.java            昼夜判定、M3 尺寸、抽屉几何/留白、边缘手势、排除区（可单测）
  HamburgerDrawable.java  跟随主题色的导航图标
  MediaItem.java          媒体项模型（图片/动态视频/原始视频）
  WeiboClient.java        双接口解析、博主名提取、去重、清晰度排序
  ImageFetcher.java       原图规格候选、下载与图片魔数校验
  VideoFetcher.java       视频候选、流式下载、m3u8 分片合并
  Net.java                URL 规范化、跨协议 302、防盗链兜底
  FileSaver.java          博主名目录 + 图片/视频子目录、同名覆盖、失败回滚
  ThumbLoader.java        缩略图异步加载与内存缓存

app/src/main/res/
  values/styles.xml                         系统 Material 浅色主题（不覆盖任何颜色）
  values-night/styles.xml                   同名 AppTheme 深色覆盖（不覆盖任何颜色）
  values/strings.xml                       应用名、菜单文案、v1.0–v3.0 完整更新说明

（v2.4 起已删除 colors.xml、values-night/colors.xml 与全部自定义 drawable，
 颜色一律运行时取自系统主题；v2.12 起删除 ic_launcher.png，图标取系统默认机器人）
```

## 注意与限制

- 仅下载**自己发布或已获授权、且平台允许保存**的内容，遵守微博服务条款与著作权；不要高频抓取、不要批量采集他人内容。
- v3.0 起只适配 **Android 9–16（API 28–36）**，Android 8.1 及以下不再支持；Android 16 的强制 edge-to-edge 已按新规范实现。
- Live Photo 单独拆成「静态图 + 动态视频」两项，可分别勾选；动态视频是 `.mov`，部分系统相册不会直接预览，用文件管理器或支持 Live 的相册查看。
- 部分图片上传时未保留 `original` 规格，自动回退 `large`，这是服务端能提供的最高质量。
- 视频清晰度取决于接口返回的 `playback_list`；若只有 HLS 流，会合并成 `.ts`（不是 `.mp4`）。
- 接口结构或风控策略变化时可能需要更新解析逻辑；解析失败优先尝试填 Cookie。
- APK 用调试密钥签名，仅供个人使用；正式分发请换正式签名。
