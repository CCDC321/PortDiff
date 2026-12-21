# PortDiff · 移植快照对比

一个面向 Android 刷机 / ROM 移植场景的**本地快照与差异对比工具**。灵感来自 [LibChecker](https://github.com/LibChecker/LibChecker/) 的应用快照，但重点是回答：

> 两次系统构建（更新前后、两个移植包之间）到底改了什么？哪些分区大小变了、哪些文件增删改了、哪些属性 / 应用版本变了？

所有数据保存在手机本地，可导出 HTML / JSON 分享或存档。

---

## 能力矩阵

### 免 Root（默认，不调用 `su`）

通过公开 API 与全局可读节点获取：

- 型号、设备代号、Android 版本 / SDK、安全补丁、Fingerprint、构建号、增量版本；
- 内核版本（`/proc/version`）、基带版本（`Build.getRadioVersion()`）；
- Bootloader、硬件平台、SoC 型号、支持 ABI、构建类型 / 时间；
- **各分区构建指纹与时间**（`Build.getFingerprintedPartitions()`，API 29+）；
- 全量 `getprop` 属性、各分区 `build.prop`（可读部分）；
- `/proc/mounts` + `df` 得到的挂载点、文件系统、只读标记与容量；
- 已安装应用清单、版本号 / versionCode、安装与更新时间、是否系统应用。

> 按 Android 10+ 隐私限制，IMEI、序列号等不可重置的设备标识需要系统级
> `READ_PRIVILEGED_PHONE_STATE`，本应用**不申请、也不读取**这些标识。

### 进阶 Root 模式（设置中手动开启）

开启并在 KernelSU / Magisk 中授权后，额外获得：

- `/dev/block/by-name` 逻辑分区映射；
- 受限的 `build.prop`、挂载与容量信息；
- 关键目录的文件元数据：路径、大小、修改时间、八进制权限、UID/GID、SELinux 上下文。

Root 模式默认关闭；关闭时不会执行 `su`，也不会主动触发授权弹窗。

### 文件变化如何判定（轻量策略）

默认**不逐文件计算 SHA-256**（整机哈希很慢）。文件以

`大小 + 修改时间 + 权限 + SELinux 上下文`

作为快速指纹做 O(n) 对比，并把结果区分为：

- **实质变化**：大小 / 权限 / 安全上下文 / 哈希（若有）不同；
- **仅时间戳变化**：只有 mtime 不同，常见于整包重刷带来的统一构建时间，避免噪声淹没真正改动。

文件扫描默认关闭，可在新建快照时按 `/system`、`/vendor`、`/product`、`/system_ext`、
`/odm`、`/system_dlkm`、`/vendor_dlkm`、`/mi_ext` 等目录按需开启。

---

## 典型用法

1. 刷机 / 系统更新前，打开 App → **保存当前快照**（可备注“更新前”）。
2. 刷机 / 更新完成后，再次**保存当前快照**，勾选“保存后自动与上一版对比”。
3. 在“对比”页按 **系统 / 分区 / 应用 / 属性 / 文件** 分类查看差异。
4. 导出 HTML 报告或 JSON，存档、分享，或放到 PC 端进一步处理。

也可以在快照列表把任意两份存档手动设为 **A（旧）/ B（新）** 后对比，例如两个移植版本。

---

## 数据存储

```
/data/data/com.ccdc321.portdiff/files/snapshots/<id>/snapshot.json
/data/data/com.ccdc321.portdiff/files/snapshots/index.json
Android/data/com.ccdc321.portdiff/files/exports/*.html|*.json
```

采用透明 JSON 而非私有数据库，便于直接导出、Git 存档或被 PC 端脚本解析。
卸载应用会清除这些数据，请及时导出重要快照。

---

## 构建

- JDK 17
- Android SDK Platform 34、Build-Tools 34.0.0
- Gradle 8.9（自带 Wrapper）

```bash
./gradlew :app:assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`。

推送 `main` 后 GitHub Actions 会自动构建并上传 debug APK artifact。

---

## 路线图

- [ ] 应用四大组件 / native 库 / ABI 分析（对标 LibChecker 的深度页）；
- [ ] 小体积关键配置文件（`build.prop`、`etc/*.xml`）的内容哈希与文本 diff；
- [ ] PC 端 Python 脚本：从解包的 ROM 目录 / 镜像生成同构 JSON，与实机快照混比；
- [ ] 快照标签、搜索、忽略规则（过滤纯时间戳 / 噪声属性）；
- [ ] 快照压缩导出与导入、跨设备分享；
- [ ] Room 索引与大规模文件树分页。

---

## 免责声明

本应用仅读取并记录设备信息，不会修改系统分区。Root 操作仅用于执行只读采集命令。
请自行保管导出数据；因刷机、Root 授权或数据丢失产生的风险由使用者自行承担。

## 致谢

- [LibChecker](https://github.com/LibChecker/LibChecker/)（Apache-2.0）：快照与应用分析的产品思路参考。
- [topjohnwu/libsu](https://github.com/topjohnwu/libsu)：Root 方案调研（当前版本使用自带的轻量 shell 封装，后续可能切换）。

## 许可证

[Apache License 2.0](LICENSE)
