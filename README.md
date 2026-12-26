# 随笔 · Suibi

**公开测试中**　目前发布的 v1.0.1 和 v1.0.0 均为测试版，建议先用非重要文字试用。

一款完全离线的 Android 纯文字随笔应用。用一把主密钥打开本机随笔库，把日记、灵感和其他文字保存在各自的分区里。

**[下载 v1.0.1 测试版 APK](https://github.com/kurisu-saiko/Suibi/releases/download/v1.0.1/Suibi-1.0.1.apk)**　·　[测试版说明](https://github.com/kurisu-saiko/Suibi/releases/tag/v1.0.1)　·　[使用说明](docs/使用说明.md)　·　[测试记录](docs/验证记录.md)　·　[MIT 许可](LICENSE)

## 快速开始

1. 在 Android 8.0 或更高版本的手机上打开 `Suibi-1.0.1.apk`。已安装 v1.0.0 的用户可以直接覆盖安装，无需卸载或清除数据。
2. 首次使用时创建随笔库。建议选择手机内部存储的独立文件夹，例如 `Documents/Suibi`。
3. 设置并确认主密钥。创建分区，点「写随笔」。标题可留空，编辑器会自动保存。

**请妥善保管主密钥和唯一的加密文件 `vault.enc`。** 没有备份或密钥找回功能。卸载重装后，如果文件仍然完整，可以选择「打开已有随笔库」，重新授权原文件夹并输入原密钥。

## 功能和隐私

- 可创建、命名和切换分区。各分区的文章、草稿与回收站独立，不做跨区汇总。
- 文件只写入本机。没有账号、联网权限、统计上报、云同步、导出或备份。
- 主密钥解锁整个随笔库。分区用于整理内容，解锁后可以自由切换。
- 熄屏或锁屏才自动锁定，也可以点锁图标主动锁定。正常切换应用保留当前页面。冷启动或进程被回收后，需要输入主密钥重新解锁。

[版本记录](CHANGELOG.md) 列出了本版功能和限制。发布包已通过签名检查和 Android 模拟测试，尚未经过真机验证或独立安全审计。

## 工程结构

| 目录 | 职责 |
| --- | --- |
| domain | 纯 Java 业务层。Book 执行分区归属校验和状态更新。Store 定义提交与重放协议。 |
| vault | 纯 Java 加密层。EncryptedStore 实现 Store，Crypto 封装密码库调用，RecordCodec 处理带版本的记录格式。Storage 隔离载体差异。 |
| app | Android 集成。FolderStorage 只接收系统本机主存储的文件夹授权。MainActivity 组装会话并串行处理写入。 |
| app 的 ui 包 | Gate、Shelf、Editor 分别负责解锁、分区与写作。Ui、Glyph、Landscape 提供共享界面组件与本地矢量绘图。 |
| tests | 内存与文件实现的同组测试、异常写入检查、Android 生命周期和发布包解析测试。 |

增加区内排序等功能时，直接使用 Book.list 的分区列表快照。不要给界面增加可绕过分区的读取接口。换存储系统时实现 Storage。改变密钥参数、文件编码或记录语义时需要保留旧格式读取路径，并先验证原库能正常打开。

## 构建

安装 JDK 17、Android SDK 35 后，在 Android Studio 打开项目根目录，或在根目录执行以下命令。首次构建会下载依赖，安装后的应用无需网络。

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

发布包解析测试需要额外传入 APK 的绝对路径，例如运行 `./gradlew :app:testDebugUnitTest -Dsuibi.test.apk=/path/to/Suibi-1.0.1.apk`。没有指定文件时跳过此项。

v1.0.1 的发布 APK 由 Linux ARM64 构建脚本生成。将 Java 17、aapt2、zipalign、python3 放入 PATH，设置 ANDROID_JAR、BC_JAR、R8_JAR 和 APKSIGNER_JAR。资源工具如果不支持平台 35 的资源表，可用 RES_JAR 指向平台 34 的 android.jar。

```sh
./tools/test.sh
./tools/package.sh
```

产物在 `build/release/Suibi-1.0.1.apk`。tools/package.sh 默认在本机用户目录下的 .local/share/suibi-signing 生成或复用签名密钥，可指定 KEY_DIR。签名私钥和密码均未打入源码包。该密钥只用于签发 APK，和用户的随笔主密钥完全独立。覆盖安装需要相同签名，重新生成签名的自编译版本不能直接覆盖已安装的发布版。

本版已验证 Linux 脚本构建路径。Android Studio 的 Gradle 构建路径尚未单独验证。

## 数据格式与边界

用户选择的本机文件夹是唯一数据位置。应用配置只记录最近授权的目录，不保存口令。程序不会创建云端副本，不会自动清空回收站。独立文档的系统行为参见 [Android 文档存储说明](https://developer.android.com/training/data-storage/shared/documents-files)。

口令由 Bouncy Castle 1.87 的 Argon2id 处理，使用随机 16 字节盐、19 MiB 内存、两轮迭代、单通道，输出 256 位密钥。文件以版本号、参数、盐和校验字段起始。记录使用系统 AES-GCM，随机 12 字节 IV 和 128 位认证标签，记录位置和上一条标签一并认证。可参考 [Android 加密建议](https://developer.android.com/privacy-and-security/cryptography) 和 [Bouncy Castle 许可](app/src/main/assets/bouncycastle-LICENSE.md)。

每次提交追加一条加密记录，同步存储并回读核对成功后更新内存中的列表。当前版本不做文件压缩与历史回收，反复编辑长文会增加磁盘占用和解锁时间。单条序列化记录上限为 8 MiB。故障时尽量保留最后确认的版本，无法防止整个文件被删除、回滚或末尾完整记录被移除。加密不隐藏文件大小或修改时间。没有外部备份或密钥重置服务。

## 开源许可

项目原创代码采用 [MIT](LICENSE) 许可。Bouncy Castle 的许可随应用发布，见[第三方许可](app/src/main/assets/bouncycastle-LICENSE.md)。Gradle Wrapper 沿用其自带的 Apache 2.0 许可。
