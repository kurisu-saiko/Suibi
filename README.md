# 随笔 · Suibi

**测试版 v1.3.0-beta.2**　当前版本和此前版本均为测试版，项目尚未发布正式版。

一款完全离线的 Android 随笔应用。用一把主密钥打开本机随笔库，按分区整理图文随笔、思维导图、数据图表和表格。

**[下载 v1.3.0-beta.2 签名 APK](https://github.com/kurisu-saiko/Suibi/releases/download/v1.3.0-beta.2/Suibi-1.3.0-beta.2.apk)**　·　[测试版说明](https://github.com/kurisu-saiko/Suibi/releases/tag/v1.3.0-beta.2)　·　[使用说明](docs/使用说明.md)　·　[索引接口](docs/索引接口.md)　·　[数据格式](docs/数据格式.md)　·　[验证记录](docs/验证记录.md)　·　[MIT 许可](LICENSE)

## 快速开始

1. 在 Android 8.0 或更高版本的手机上打开 `Suibi-1.3.0-beta.2.apk`。已安装同签名旧测试版的用户可以直接覆盖安装，无需卸载或清除数据。
2. 首次使用时创建随笔库。建议选择手机内部存储的独立文件夹，例如 `Documents/Suibi`。
3. 设置并确认主密钥。创建分区，点「写随笔」。标题可留空，编辑器会自动保存。
4. 进入分区后点「图谱」→「新建图」。填写图名，选「图表」→「表格」，点「创建并打开」。也可以创建思维导图、柱状图、折线图或饼图。

**升级提示**　仅解锁旧库和查看自动索引不改写文件。首次保存手动标记或索引列后，请继续使用 1.3.0-beta.2 或更新的兼容版本。旧流程图将作为带方向的思维导图打开，保留节点、坐标、箭头和说明。首次保存表格后请勿降级，1.2.0 及更早版本不能完整读取新记录。

**请妥善保管主密钥和唯一的加密文件 `vault.enc`。** 没有备份或密钥找回功能。卸载重装后，如果文件仍然完整，可以选择「打开已有随笔库」，重新授权原文件夹并输入原密钥。

## 分区内容索引

进入分区后点「索引」→「条目」。可按类型查看角色、道具、时间点、线索、主线、伏笔等内容。点开条目会显示原始编号、当前位置和具体字段，点「定位原文」回到原处。

- 人设表可以用「编号、姓名、别名、外貌」做表头。每行有自己的引用，移动原生行后仍能找到同一角色。点列名可指定「索引列」。
- 在正文选中文字，点「标记」填写类型、名称和别名。表格行、节点、连线也可以手动标记。标记与原文一起加密。
- 自动收录 Markdown 表格行和小节、原生表格行、图表数据、导图节点和连线。试用时可导入[渡口索引示例](docs/渡口索引示例.md)。两位同名的林夕各有独立的编号和身份。
- [IndexReader](docs/索引接口.md) 支持精确匹配、按编号或当前行号定位、按引用提取单条内容。1.3 未加入游戏或 AI。

## 阅读与密钥管理

- 进入分区后点「索引」→「来源」，按创建顺序、标题或最近修改浏览本分区的随笔与图谱。带 Markdown 标题的随笔可以展开小节，点标题跳到正文。
- 每篇随笔按一章统计。分区和章节显示正文字数，回收站、文章标题、图片、标点及常用 Markdown 标记不计入总数。
- 在「索引」点「导入 MD」选取本机 UTF-8 文件，或直接在随笔里写 Markdown，点「阅读」查看排版。保留源码，不下载外部资源。
- 在「我的分区」点「修改密钥」，验证原密钥并设置新密钥。换密时需要额外存储空间，具体步骤见[使用说明](docs/使用说明.md)。

## 功能和隐私

- 思维导图可以用箭头表达顺序。点连线可反向、去掉或加上箭头，也能保留文字说明。旧版无向连线保持原样。
- 表格默认 3 行 3 列。点单元格填写文字、数字或多行备注。点列名可改名或删除列，点行号可移动或删除行。底部可添加行列，支持撤销与重做。
- 已有柱状图、折线图、饼图也可切到表格。切回图形时使用前两列的名称和数值，其余列保留在表格中。含负数时使用柱状图或折线图。
- 每个分区有自己的图谱列表和图谱回收站。可创建多张独立命名的图，不预设张数上限。支持自由拖动节点、添加分支、带文字的连线、节点配色与形状、撤销和重做。
- 双指缩放范围为 5% 到 3200%。拖动空白区域平移，浏览模式允许从任意位置起手。点比例回到 100%，点四角图标查看全图。
- 内置「暖杏笺」「星河夜」「深海蓝」。在分区首页点「外观」，可单独选择本机壁纸并调节浓度。切换主题保留壁纸。
- 新建分区或点「编辑分区」可选择插画。编辑器底部的「插入图片」将图片放到光标处。点图可预览或移除。
- 首页和分区列表支持左侧右滑或点击菜单切换分区，返回键优先关闭侧栏。写作时保留正文选择和编辑手势。
- 可创建、命名和切换分区。各分区的文章、草稿与回收站独立，不做跨区汇总。
- 文件只写入本机。没有账号、联网权限、统计上报、云同步、导出或备份。
- 主密钥解锁整个随笔库。分区用于整理内容，解锁后可以自由切换。
- 熄屏或锁屏才自动锁定。正常切换应用保留当前页面。冷启动或进程被回收后，需要输入主密钥重新解锁。

[版本记录](CHANGELOG.md) 列出了本版功能和限制。发布包已通过签名检查和 Android 模拟测试，尚未经过真机验证或独立安全审计。

## 工程结构

| 模块或包 | 职责 |
| --- | --- |
| index | 纯 Java 模块。IndexReader 提供只读查询，ContentIndex 管理分区映射，Extractor 按文档生成条目和按需提取逻辑。 |
| text | 独立 Java 模块，负责 Markdown 文件解码、表格行、段落与行内样式、小节层级、可见文字计数。输出不含 Android 类型。 |
| domain | 纯 Java 业务层。Book 执行分区归属校验和状态更新。Store 定义提交与重放协议，Pictures 定义按分区存取图片的接口。 |
| vault | 纯 Java 加密层。EncryptedStore 实现 Store 和 Pictures，Crypto 封装密码库调用，RecordCodec 处理带版本的记录格式。Storage 隔离载体差异。KeyChange 和 VaultDirectory 负责换密与文件替换。 |
| app | Android 集成。FolderStorage 只接收系统本机主存储的文件夹授权。MainActivity 组装会话并串行处理写入。 |
| app 的 library 包 | LibrarySession 负责已解锁的库、草稿和串行写入。ChapterIndex 负责当前会话内的分区统计与章节顺序。 |
| app 的 ui/reading 包 | IndexPage 和 EntryBrowser 展示来源与索引条目。ReadingLoader 和 ReadingPage 负责后台排版和阅读视图。 |
| app 的 ui 包 | Gate、Shelf、Editor 分别负责解锁、分区与写作。Appearance、Palette 和 Landscape 管理外观。Photos 与 InlineImage 处理本机选图、按需解码和正文排版。SectionDrawer 负责分区导航。 |
| app 的 ui/diagram 包 | DiagramLibrary 管理分区图谱。DiagramEditor 与 DiagramForms 负责编辑。DiagramCanvas 处理手势，DiagramPainter、ChartPainter、TablePainter 分别负责思维导图、数据图表和表格的绘制与命中检测。 |
| tests | 内存与文件实现的同组测试、异常写入检查、Android 生命周期和发布包解析测试。 |

跨类型读取、创建、修改请参见[索引接口](docs/索引接口.md)　·　[数据格式](docs/数据格式.md)。Book.documents 支持查询同一分区内的随笔和图谱，Book.put 使用不可变快照写入。DiagramCodec 按版本保存节点、连线和图表数据。TableCodec 单独处理带表格的图表，行和列各有稳定的 UUID。不要给界面增加可绕过分区的读取接口。换存储系统时实现 Storage。改变密钥参数、文件编码或记录语义时需要保留旧格式读取路径，并先验证原库能正常打开。

## 构建

安装 JDK 17、Android SDK 35 后，在 Android Studio 打开项目根目录，或在根目录执行以下命令。首次构建会下载依赖，安装后的应用无需网络。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

发布包解析测试需要额外传入 APK 的绝对路径，例如运行 `./gradlew :app:testDebugUnitTest -Dsuibi.test.apk=/path/to/Suibi-1.3.0-beta.2.apk`。没有指定文件时跳过此项。

v1.3.0-beta.2 的测试 APK 由 Linux ARM64 构建脚本生成。将 Java 17、aapt2、zipalign、python3、curl、sha256sum 放入 PATH，设置 ANDROID_JAR、BC_JAR、R8_JAR 和 APKSIGNER_JAR。资源工具如果不支持平台 35 的资源表，可用 RES_JAR 指向平台 34 的 android.jar。

```sh
./tools/test.sh
./tools/package.sh
```

命令行构建首次运行由 `tools/markdown.sh` 获取并校验 CommonMark 0.24.0 及表格和删除线扩展。产物在 `build/release/Suibi-1.3.0-beta.2.apk`。tools/package.sh 默认在本机用户目录下的 .local/share/suibi-signing 生成或复用签名密钥，可指定 KEY_DIR。签名私钥和密码均未打入源码包。该密钥只用于签发 APK，和用户的随笔主密钥完全独立。覆盖安装需要相同签名，重新生成签名的自编译版本不能直接覆盖已安装的发布版。

本版已验证 Linux 脚本构建路径。Android Studio 的 Gradle 构建路径尚未单独验证。

## 数据格式与边界

用户选择的本机文件夹是唯一数据位置。应用配置只记录最近授权的目录和内置主题标识，不保存口令或相册路径。程序不会创建云端副本，不会自动清空回收站。独立文档的系统行为参见 [Android 文档存储说明](https://developer.android.com/training/data-storage/shared/documents-files)。

口令由 Bouncy Castle 1.87 的 Argon2id 处理，使用随机 16 字节盐、19 MiB 内存、两轮迭代、单通道，输出 256 位密钥。文件以版本号、参数、盐和校验字段起始。记录使用系统 AES-GCM，随机 12 字节 IV 和 128 位认证标签，记录位置和上一条标签一并认证。可参考 [Android 加密建议](https://developer.android.com/privacy-and-security/cryptography) 和 [Bouncy Castle 许可](app/src/main/assets/bouncycastle-LICENSE.md)。

图片由系统选择器提供，应用请求仅显示本机内容。导入时按图片方向旋转、缩小并重新编码，保存静态图片副本，最长边 1920 像素，分区插画最长边 1080 像素。单张编码后上限 4 MiB，不复制原始 EXIF 信息。原文件仍由原应用管理。壁纸属于整个库，插画与正文图片受分区归属约束。解锁时顺序验证加密记录并建立图片索引，显示时按需解密。修改文字只追加图片编号与位置，无需重复追加图片内容。

图谱在每次保存时追加结构化快照，平移和缩放只改变当前视角。每次提交追加一条加密记录，同步存储并回读核对成功后更新内存中的列表。当前版本不做文件压缩与历史回收，已移除的图文仍可能保留在旧的加密记录中。导入大量图片或反复编辑长文会增加磁盘占用和解锁时间。单条序列化记录上限为 8 MiB。故障时尽量保留最后确认的版本，无法防止整个文件被删除、回滚或末尾完整记录被移除。加密不隐藏文件大小或修改时间。没有外部备份或密钥重置服务。

## 开源许可

项目原创代码采用 [MIT](LICENSE) 许可。第三方许可随应用发布，见 [Bouncy Castle](app/src/main/assets/bouncycastle-LICENSE.md) 和 [CommonMark](app/src/main/assets/commonmark-LICENSE.txt)。Gradle Wrapper 沿用其自带的 Apache 2.0 许可。
