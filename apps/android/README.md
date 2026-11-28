# 青简 Android

Kotlin 的 `InputMethodService` 壳 + Rust 的 `libqingjian_android.so`。Android 的输入法跑在自己的进程里，
没有 Server / 薄壳之分，Engine 直接装在 `.so` 里，经 JNI 调用。

功能怎么用见 [docs/user/platforms/android.md](../../docs/user/platforms/android.md)，各功能怎么接到 Core、取舍与踩坑见 [docs/notes/android.md](../../docs/notes/android.md)。

## 目录

- `core/`：Rust crate `qingjian-android`（workspace 成员）。`assembly` 装配 Engine；`session/` 是 `Session`，把软键盘操作翻成 Engine 调用
  （`keys` 打字选词与补全、`scheme` 切方案与语言、`options` 键盘设置与本地释义语言、`dictionaries` 附加词库重挂、`display` 记录当次展示的候选、`voice` 语音结果上屏、`swipe` 滑行解出的字母进组句）；`frame/` 是回给壳的一帧（JSON）；
  `store/` 提供符号、输入方案和词库数据；`appearance/` 是外观（内置主题列表、按主题推出的键盘配色、设置页的主题预览、字号档）；`strip/` 把帧里的候选画成候选条位图（`StripPainter`），`Handle` 是句柄背后的会话 + 画笔；
  `jni/` 是出口（`mod.rs` 句柄生命周期，`operations.rs` 各个操作，`strip.rs` 候选条位图：`renderStrip` 画、`copyStrip` 拷像素，`theme.rs` 主题列表、键盘配色、预览与候选条换主题，`voice.rs` 语音结果上屏，`swipe.rs` 滑行）。
- `app/`：Android 应用模块。安装包 ID 为 `app.qingjian.inputmethod.offline`，Kotlin 命名空间沿用 `app.qingjian.inputmethod` 供 JNI 查找。
  - `core/`：JNI 封装（`Native` / `Engine`）与首次启动解随包数据（`BundledData`）；`frame/` 帧的数据类，`strip/` 画好的一帧候选条（位图 + 分界 + 可点区域），
    `store/` 提供面板目录、双拼方案、主题与预览图。
  - `service/`：`QingjianInputMethodService` 管生命周期、设置与视图，`InputPanel` 拼出整块视图；
    `input/` 是输入逻辑：`Composer`（键 → Engine 操作 → 输入框）、`Language` 输入语言、`EditorKind` 哪些输入框不过引擎、`EnterLabel` 回车键文字。
  - `keyboard/`：自绘键盘。`KeyboardView` 管触摸，`SideColumn` 九宫格拼音列，`BottomActionsView` 全面屏底部操作条，`Haptics` 震动，`SwipeTrail` 一笔滑行的判定、轨迹与交 Rust 的 JSON；
    `layout/` 键位与排版（`Key`、`KeyboardLayout` 键位表、`KeyboardMetrics`），`paint/` 绘制（`KeyPainter`、`KeyIcons`）。
  - `theme/`：配色。`Palette` 键盘与面板（由 Rust 按设置里的主题推出来），`Appearance` 深浅色，`TextSize` 候选字号档，`AppColors` App 页面（不跟主题）。
  - `panel/`：盖住候选条与键盘的面板。`FunctionPanel` / `ToolbarPanel`（定制工具栏）/ `KeyboardPickerPanel` / `CatalogPanel`（符号与表情）各一种，`PanelKind` 面板种类，`PanelActions` 是面板能做的事（服务实现）；
    `base/` 是共用的底子（`PanelView` 表头与滚动、`Tabs`、`ScrollState`、`Ink` 画笔、`PanelIcons`）。`VoicePanel` 是说话时盖上的语音面板。
  - `voice/`：`VoiceInput` 接收长按空格、工具栏话筒与底栏语音键；`OfflineRecognizer` 在手机上运行 X-ASR，`MicrophonePermissionActivity` 代输入法申请录音权限。
  - `candidates/`：键盘上方那一条。`CandidateBarView` 在三种样子之间切：`CandidateStrip` 候选（贴 `StripSource` 给的位图，拼音行钉住、候选随滚动）、
    `Toolbar` 工具栏（浮在键盘上的圆角卡片，面板表头同样是浮起卡片）、`ResizeHandle` 调高度手柄。
  - `popup/`：`ChoicePopup` 长按气泡，候选条（译词）与数字键（字母 / 数字）共用。
  - `settings/`：`Settings` 设置快照、`BottomAction` 与工具栏能放的 `ToolbarTool`。`home/` 是启动页，`page/` 是键盘、外观、词库与关于等二级页，`widget/` 是共用控件。

## 构建

需要 Android SDK（platform 36、NDK 29.0.13599879）、JDK 17 以上、Rust 目标、cargo-ndk 和 Python 3；不需要 Android Studio。

```sh
rustup target add aarch64-linux-android
cargo install cargo-ndk --locked
echo "sdk.dir=$HOME/Library/Android/sdk" > apps/android/local.properties

cd apps/android
./gradlew installDebug        # 编 .so、放随包数据、打包、装到连着的设备
./gradlew installDebug -PsideBySide  # 同时保留离线版正式签名的安装时使用，调试包 ID 多 .dev
```

`preBuild` 之前会跑 `cargoNdk`（编 arm64-v8a 的 release `.so`）、`stageData`
（`data/generated/` 有 `dict.qj` 就带产品数据，没有退回 `assets/sample/` 样例）与 `stageOfflineSpeech`
（下载并校验 sherpa-onnx 与 X-ASR，再打进 APK，缓存位于根目录的 `target/android-asr/`）。只编 arm64。

装好后打开「青简离线版」，按页面上两步启用并切换输入法。

`./gradlew assembleRelease` 出 release 包；版本号取自 `core/Cargo.toml`，签名用的环境变量与发版流程见 [docs/notes/release.md](../../docs/notes/release.md)。

Rust 侧在本机就能测：`cargo test -p qingjian-android`。

## 约定

- JNI 句柄只在主线程用；每个出口拦 panic，出事返回 null，壳当空帧处理。
- 随包字词数据首次使用从 assets 解到 `files/data/`（`.qj` 要 mmap，领域词库在 `dicts/` 下），装了新包才重解。用户主动导入的词库保存在 `files/user/dicts/`。
- 解数据和装配在后台线程，没装好之前字母原样上屏。
- 密码、网址、邮箱、非文本输入框不过引擎。
- X-ASR 权重直接从 APK 读取。语音结束后短暂补采集，读完设备缓冲区，再处理完整队列。含章·通变小模型给当前识别文本的同音候选打分，权重随 APK 发，推理不跨会话缓存拼音或文本。录音和中间结果只在本次识别的内存中。
