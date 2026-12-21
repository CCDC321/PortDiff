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

当前版本：**0.1.0（早期可用版）**。“采集 → 存档 → 两版对比 → 导出报告”主链路已打通，深度组件分析仍在路线图中。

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

Root 是显式开关：关闭时不执行任何 `su`。Root 采集只运行只读命令，不修改系统分区。

### 快照与对比

- 一键保存当前状态，可写备注（如“更新前”“某版本”）；
- 保存后可**自动与上一版对比**，也可手动指定 A（旧）/ B（新）；
- 一键对比最近两次快照；
- 差异按 **系统 / 分区 / 应用 / 属性 / 文件** 分类；
- 导出独立 **HTML 报告**与结构化 **JSON**，便于分享、归档或交给脚本处理。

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
2. 完成操作后再次保存，保持“保存后自动与上一版对比”。
3. 在对比页分类查看，或导出 HTML / JSON。
4. 也可把任意两份历史快照设为 A / B，对比两个移植版本。

---

## 数据与隐私

- 应用**没有联网权限（无 `INTERNET`）**，快照不会上传，仅保存在本机私有目录。
- 快照为透明 JSON，便于检查、导出、纳入版本管理或被外部脚本解析：

```
/data/data/com.ccdc321.jianwei/files/snapshots/<id>/snapshot.json
/data/data/com.ccdc321.jianwei/files/snapshots/index.json
Android/data/com.ccdc321.jianwei/files/exports/*.html | *.json
```

- 导出通过系统分享面板与 FileProvider 完成。
- 卸载会清除私有目录，重要快照请提前导出。

应用仅使用 `QUERY_ALL_PACKAGES` 枚举已安装应用；不以上架 Google Play 为目标，主要通过 APK / GitHub Releases 分发。

---

## 从源码构建

需要 JDK 17、Android SDK Platform 34、Build-Tools 34.0.0、Gradle 8.9（自带 Wrapper）。

```bash
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。推送到 `main` 后由 GitHub Actions 自动构建并上传 APK artifact。

---

## 路线图

- [ ] 应用四大组件、native 库与 ABI 深度分析；
- [ ] 关键小文件（`build.prop`、`etc/*.xml`）内容哈希与文本级 diff；
- [ ] PC 端 Python 工具：从解包目录 / 镜像生成同构 JSON，与实机快照混比；
- [ ] 快照导入导出、压缩与跨设备迁移；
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
