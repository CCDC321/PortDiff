# 鉴微

[![Android CI](https://github.com/CCDC321/jianwei/actions/workflows/android.yml/badge.svg)](https://github.com/CCDC321/jianwei/actions/workflows/android.yml)
[![License: Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)
[![API](https://img.shields.io/badge/minSdk-26%20%7C%20targetSdk-34-brightgreen.svg)](https://developer.android.com/)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9-7F52FF.svg)](https://kotlinlang.org/)

[English](README_EN.md)

> 以旧版为鉴，见微知著。

「鉴微」是一个面向 Android 系统更新、刷机与 ROM 移植的**本地快照与版本差异对比工具**。

它回答的核心问题是：

> 两次系统状态之间——OTA 前后、刷机前后、两个移植构建之间——究竟改了什么？
> 系统版本、内核、基带、各分区指纹与容量、应用版本、系统属性、文件的增删改，分别有哪些变化？

快照思路参考自 [LibChecker](https://github.com/LibChecker/LibChecker/)，但鉴微的重点不是分析单个 App 内置了哪些 SDK，而是**为整机构建建立可存档、可分享的差异记录**，服务于 ROM 移植核对与版本回归。

<p>
  <img src="docs/screenshots/home.png" alt="鉴微快照主页" width="280" />
  <img src="docs/screenshots/diff.png" alt="旧值新值对照" width="280" />
  <img src="docs/screenshots/apps.png" alt="应用列表与排序" width="280" />
</p>

当前版本：**0.2.2**。主线流程已简化为“更新前保存基线 → 更新后点‘对比现在’ → 查看差异或再保存一份”；版本信息按“用户备注/短标签优先、完整 ROM 原始串可查”的层级展示，对比明细采用移动端旧值/新值双栏，属性页支持搜索并默认折叠 `cache_key.*` 运行时缓存计数，同时支持单快照详情、应用图标/中文名/排序方向/路径占用、组件与 Native 库清单、JSON 导入导出、下载目录扫描、二维码迁移和 Root 真实授权探测。

---

## 功能

### 免 Root，默认即可用

应用默认**不调用 `su`、不主动弹出 Root 授权**。通过公开 API 与全局可读节点采集：

- 品牌、厂商、型号、设备代号；
- Android 版本、SDK、安全补丁级别；
- Fingerprint、Build ID、增量版本、构建类型 / 标签 / 时间；
- 内核版本（`/proc/version`）与基带版本（`Build.getRadioVersion()`）；
- Bootloader、硬件平台、SoC 型号、支持的 ABI；
- **各分区构建指纹与构建时间**（`Build.getFingerprintedPartitions()`，API 29+）；
- 全量 `getprop` 与可读的各分区 `build.prop`；
- `/proc/mounts`、`df` 中的挂载点、文件系统、只读标记与容量；
- 已安装应用：版本名 / versionCode、首次安装与最近更新时间、是否系统应用。

依据 Android 10+ 的设备标识限制，IMEI、序列号等不可重置标识需要系统级
`READ_PRIVILEGED_PHONE_STATE`。鉴微**不申请、不读取**这些标识。

### 可选的 Root 进阶模式

在“系统”页手动开启并在 KernelSU / Magisk 授权后，可额外获取：

- `/dev/block/by-name` 逻辑分区映射；
- 普通权限不可读的 `build.prop`、挂载与容量细节；
- 关键目录的文件元数据：路径、大小、修改时间、八进制权限、UID/GID、SELinux 上下文。

Root 是显式开关：关闭时不执行任何 `su`。开启时会真实执行 `id` 校验 `uid=0`，并依次探测 PATH 中的 `su` 以及 `/debug_ramdisk/su`、`/system/bin/su`、`/system/xbin/su`、Magisk/KernelSU/APatch 常见路径；未获得授权时开关会回退为关闭并显示原因。Root 采集只运行只读命令，不修改系统分区。

### 快照与对比

首页只保留一条容易理解的主线：

1. 更新或刷机前保存一份基线快照；
2. 更新后在对应卡片上点 **“对比现在”**，临时采集当前系统并直接查看差异，不强制立刻保存第二份；
3. 如需长期留存更新后的状态，可再保存一份，并在“对比”页比较任意两份存档。

其他细节：

- 快照可写备注（如“更新前”）；标题优先显示用户名称，旁边用小徽章展示 `CoCoV63` 这类可提取短标签，下方弱化展示 `ro.miui.cust_incremental` 完整原始串（例如 `4.0.100.1_By_CoCoV63.XEQCNXM`）；提取不到短标签时才把完整串作为主要版本名；
- 顶部标题栏同步显示当前设备短版本，方便在多个移植构建之间快速辨认；
- “两份快照对比”使用明确的“旧版本快照 / 新版本快照”选择器，选择后自动开始，不再要求手动点击“开始对比”；
- 差异按 **概览 / 系统 / 分区 / 应用 / 属性 / 文件** 分类并显示数量；每条字段采用纵向卡片内的旧值/新值双栏，旧值标红、新值标绿，长文本可展开；
- 属性差异支持按键名、值和来源搜索；`cache_key.*` 等系统服务缓存计数默认折叠，可一键切换查看全部，原始 JSON/HTML 报告不删除这些字段；
- 应用差异显示图标、系统语言名称、包名、版本变化；可切换“仅变化 / 显示全部”；
- 版本号未变但组件、权限或 Native 库变化时，也会生成应用修改记录；
- 导出独立 **HTML 报告**与结构化 **JSON**，便于分享、归档或交给脚本处理。

系统返回键遵循当前页面层级：快照详情先返回快照列表，对比/系统等 Tab 优先返回上一个 Tab，不会从详情直接退出应用。

### 应用详情、组件与占用排序

- 应用列表显示系统当前语言下的名称、图标、包名、版本和总占用；
- 支持按名称、占用、最后更新时间、首次安装时间排序；再次点击当前排序项可切换升序/降序箭头；
- 新建快照时可选择采集 Activity、Service、Receiver、Provider、权限和 Native `.so` 文件名；
- 对比页可展开单个应用，查看新增/删除的组件、权限与 Native 库条目，并通过说明入口调用外部搜索查询用途；
- 点开应用可查看 APK、split APK、`/data/data`、设备加密数据目录、外部 `Android/data`、`obb`、`Android/media` 等路径；
- Root 模式下可对指定应用路径执行实时 `du` 统计，非 Root 时展示系统 `StorageStatsManager` 可提供的 APK、数据与缓存占用；
- 用户文件按安装包、压缩包、视频、音频、图片、文档、日志、系统库、内核/固件、配置等类别做本地分类。

> 旧快照或关闭组件采集时，`components` 字段为空。鉴微不会把“没有采集组件”误判成“所有组件均被删除”；需要两份均启用组件采集的新快照才能形成组件级差异。

### 快照迁移与分享

- 导出时可选择保存为 JSON、调起系统分享，或生成二维码；
- Android 10 及以上保存到公共 `下载/DiffLens/`，低版本使用公共 Download 目录；
- 支持系统文件选择器导入、启动时静默扫描 `下载/DiffLens/`、手动扫描下载目录；
- 支持相机扫码导入。大快照会压缩并分成多帧二维码，由导入端自动拼接；
- 相同快照 ID 导入时覆盖更新，避免重复副本。

### 版本兼容

快照 JSON 带有 `format`、`formatVersion`、`schemaVersion` 与采集端版本。解析器忽略当前版本不认识的新字段，新增字段均提供默认值，因此新版 App 可读取旧快照；遇到更高格式版本时会明确提示可能忽略未知信息。字段重命名或结构迁移会集中放在 `SnapshotCompat` 中处理。

### 轻量的变化判定

默认**不逐文件计算哈希**（整机哈希慢且耗电）。文件以

```
大小 + 修改时间 + 权限 + SELinux 上下文
```

作为快速指纹做线性对比，并区分：

- **实质变化**：大小、权限、安全上下文或哈希（若提供）改变；
- **仅时间戳变化**：只有 mtime 不同。整包重刷常统一刷新构建时间，这类变化单独归类，避免噪声掩盖真正改动。

文件扫描默认关闭，可在新建快照时按目录开启：
`/system`、`/vendor`、`/product`、`/system_ext`、`/odm`、`/system_dlkm`、`/vendor_dlkm`、`/mi_ext`。

---

## 使用流程

1. 更新或刷机前，打开鉴微，**保存当前快照**并备注“更新前”。
2. 完成更新或刷机后，在这张快照卡片上点 **“对比现在”**，无需先保存第二份快照。
3. 在结果页按系统、属性、分区、应用和文件分类查看；需要留档时再保存当前状态。
4. 长期版本对比可在“对比”页选择“旧版本快照 / 新版本快照”，或比较任意两份历史存档。

---

## 数据与隐私

- 应用**没有联网权限（无 `INTERNET`）**，快照不会上传，仅保存在本机私有目录。
- 快照为透明 JSON，便于检查、导出、纳入版本管理或被外部脚本解析：

```
/data/data/com.ccdc321.jianwei/files/snapshots/<id>/snapshot.json
/data/data/com.ccdc321.jianwei/files/snapshots/index.json
Android/data/com.ccdc321.jianwei/files/exports/*.html | *.json
下载/DiffLens/DiffLens_*.json
```

- JSON 可保存到公共下载目录，也可通过系统分享面板与 FileProvider 分享。
- 扫码导入使用相机权限，图像只在本机解码，不联网、不上传。
- 卸载会清除应用私有目录；公共下载目录中的 JSON 不会随卸载删除，重要快照请提前导出。

应用使用 `QUERY_ALL_PACKAGES` 枚举已安装应用，并在扫码导入时使用 `CAMERA` 权限；不以上架 Google Play 为目标，主要通过 APK / GitHub Releases 分发。

---

## 从源码构建

需要 JDK 17、Android SDK Platform 34、Build-Tools 34.0.0、Gradle 8.9（自带 Wrapper）。

```bash
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。推送到 `main` 后由 GitHub Actions 自动构建并上传 APK artifact。

---

## 路线图

- [x] 应用四大组件、权限与 Native 库清单及增删差异（本地采集；尚未接入 LibChecker 在线规则库）；
- [ ] 组件用途规则库、知名 SDK 标签与 ABI 深度分析；
- [ ] 关键小文件（`build.prop`、`etc/*.xml`）内容哈希与文本级 diff；
- [ ] PC 端 Python 工具：从解包目录 / 镜像生成同构 JSON，与实机快照混比；
- [x] 快照 JSON 导入导出、下载目录扫描、二维码压缩分片与跨设备迁移；
- [ ] 应用用途识别与更细粒度存储归类；
- [ ] 差异忽略规则、搜索与标签；
- [ ] 大规模文件树的 Room 索引与分页；
- [ ] Release 签名与 GitHub Releases 正式包。

---

## 机型适配说明（HyperOS / MIUI 实测）

- **内核版本为空**：Android 16+ 与部分 ROM 的 SELinux 策略会拒绝普通应用读取 `/proc/version`。鉴微改用 `uname()` 系统调用获取内核 release（含 `-CoCo-` 等后缀）；开启 Root 模式后再读取完整 `/proc/version` 工具链信息。
- **定制版本号在哪**：移植/第三方 ROM 常把定制标识写入 `ro.miui.cust_incremental`（位于 `product` 分区 build.prop）或 `ro.modversion`，而 `Build.DISPLAY`、`Build.VERSION.INCREMENTAL`、Fingerprint 仍保留底包官方值。跨版本移植时各分区 incremental 不一致（system/system_ext、vendor 分属不同底包）属正常现象，不代表漏改。鉴微会在系统页与快照详情中单独高亮“ROM 定制版本”，并可在属性页搜索任意 key/value。
- **应用列表只剩自己**：HyperOS/MIUI 的“获取应用列表”隐私管控（`MIUIOP 10022`）可能在已授予 `QUERY_ALL_PACKAGES` 时仍只返回本应用。开启 Root 模式后会 best-effort 执行 `appops set <包名> 10022 allow`，并用 root `pm list packages --show-versioncode` 兜底枚举；也可在系统设置中手动允许，或通过 adb：
  ```bash
  adb shell appops set com.ccdc321.jianwei 10022 allow
  ```
- **adb 无法模拟点击**：HyperOS 需另行开启“USB 调试（安全设置）”才允许 `input tap`，与本应用无关。

## 已知限制

- Root 文件采集依赖设备自带 `toybox find/stat`，SELinux 列为尽力获取；不同 ROM / 版本输出可能不同，异常会写入快照 `warnings`。
- 当前对比对象是**正在运行的系统**。未刷入的离线 `super.img` / 卡刷包计划通过 PC 解包脚本生成清单后导入，而非在手机上直接解析动态分区与 EROFS。
- `Build.getFingerprintedPartitions()` 仅 API 29+ 提供。
- 真机覆盖有限，欢迎附快照 JSON 或日志提交 Issue。

---

## 致谢与许可

- [LibChecker](https://github.com/LibChecker/LibChecker/)（Apache-2.0）：快照与应用信息展示的思路参考；未复制其源代码。
- [topjohnwu/libsu](https://github.com/topjohnwu/libsu)：Root 方案调研；当前使用自带轻量 shell 封装，后续可能切换。

[Apache License 2.0](LICENSE)
