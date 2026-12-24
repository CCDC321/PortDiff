package com.ccdc321.jianwei.report

import com.ccdc321.jianwei.model.ChangeKind
import com.ccdc321.jianwei.model.SnapshotDiff
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HtmlReport {

    private const val MAX_ROWS = 3000
    private val timeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun render(d: SnapshotDiff): String {
        val s = d.summary
        return """
<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>鉴微 ${esc(d.oldLabel)} → ${esc(d.newLabel)}</title>
<style>
:root{color-scheme:light dark}
body{font-family:-apple-system,Roboto,"Noto Sans CJK SC",sans-serif;margin:0;background:#f5f6fa;color:#1c2333}
header{background:linear-gradient(135deg,#2e4bd8,#5b7bff);color:#fff;padding:24px 20px}
header h1{margin:0 0 6px;font-size:20px}
header .sub{opacity:.85;font-size:13px}
.wrap{max-width:1080px;margin:0 auto;padding:16px}
.cards{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:10px;margin:14px 0}
.card{background:#fff;border-radius:12px;padding:14px;box-shadow:0 1px 3px rgba(20,30,60,.08)}
.card .n{font-size:24px;font-weight:700}
.card .l{font-size:12px;color:#6b7385;margin-top:4px}
.add{color:#1a9e5c}.rem{color:#d83a3a}.mod{color:#b8790b}.mut{color:#7a8296}
section{background:#fff;border-radius:12px;padding:16px;margin:14px 0;box-shadow:0 1px 3px rgba(20,30,60,.08)}
h2{font-size:16px;margin:0 0 10px}
table{border-collapse:collapse;width:100%;font-size:12.5px}
th,td{text-align:left;padding:7px 8px;border-bottom:1px solid #eef0f5;vertical-align:top;word-break:break-all}
th{color:#6b7385;font-weight:600;background:#fafbfe;position:sticky;top:0}
code{font-family:ui-monospace,Menlo,Consolas,monospace}
.tag{display:inline-block;padding:1px 7px;border-radius:999px;font-size:11px;font-weight:700}
.tag.ADDED{background:#e3f7ec;color:#1a9e5c}.tag.REMOVED{background:#fde8e8;color:#d83a3a}.tag.MODIFIED{background:#fdf2dd;color:#b8790b}
.note{color:#8a91a3;font-size:12px;margin-top:8px}
.old{color:#d83a3a}.new{color:#1a9e5c}
</style></head><body>
<header>
  <h1>移植快照差异报告</h1>
  <div class="sub">旧：${esc(d.oldLabel)}（${fmt(d.oldCreatedAt)}）<br>
  新：${esc(d.newLabel)}（${fmt(d.newCreatedAt)}）<br>生成：${fmt(d.createdAt)}</div>
</header>
<div class="wrap">
  <div class="cards">
    ${card(s.deviceFields, "系统字段")}
    ${card(s.propsAdded + s.propsRemoved + s.propsModified, "属性变化", "增${s.propsAdded} 删${s.propsRemoved} 改${s.propsModified}")}
    ${card(s.partitionsAdded + s.partitionsRemoved + s.partitionsSizeChanged, "分区变化")}
    ${card(s.packagesAdded + s.packagesRemoved + s.packagesUpdated, "应用变化", "增${s.packagesAdded} 删${s.packagesRemoved} 升级${s.packagesUpdated}")}
    ${card(s.filesAdded + s.filesRemoved + s.filesContentModified, "文件实质变化", "增${s.filesAdded} 删${s.filesRemoved} 改${s.filesContentModified}")}
    ${card(s.filesTimestampOnly, "仅时间戳变化", "大小/权限未变", "mut")}
  </div>

  ${section("系统信息", deviceTable(d))}
  ${section("分区容量 / 文件系统", partitionTable(d))}
  ${section("应用增删与版本", packageTable(d))}
  ${section("属性变化（含各分区 build.prop）", propTable(d))}
  ${section("文件变化", fileTable(d))}
  <p class="note">由 鉴微 在设备本地生成。文件“仅时间戳变化”通常来自整包重刷的构建时间，不代表内容改变。</p>
</div></body></html>
""".trimIndent()
    }

    private fun card(n: Int, label: String, sub: String? = null, cls: String = ""): String =
        """<div class="card"><div class="n $cls">$n</div><div class="l">$label</div>${if (sub != null) "<div class=\"note\">$sub</div>" else ""}</div>"""

    private fun section(title: String, body: String): String =
        "<section><h2>$title</h2>$body</section>"

    private fun kindTag(k: ChangeKind): String =
        """<span class="tag ${k.name}">${
            when (k) {
                ChangeKind.ADDED -> "新增"
                ChangeKind.REMOVED -> "删除"
                ChangeKind.MODIFIED -> "修改"
            }
        }</span>"""

    private fun deviceTable(d: SnapshotDiff): String {
        if (d.deviceChanges.isEmpty()) return "<p class='note'>无变化</p>"
        return table(
            listOf("字段", "旧", "新"),
            d.deviceChanges.take(MAX_ROWS).map {
                listOf(esc(it.field), "<span class='old'>${esc(it.oldValue ?: "—")}</span>",
                    "<span class='new'>${esc(it.newValue ?: "—")}</span>")
            }
        ) + truncated(d.deviceChanges.size)
    }

    private fun partitionTable(d: SnapshotDiff): String {
        if (d.partitionChanges.isEmpty()) return "<p class='note'>无变化</p>"
        return table(
            listOf("", "挂载点", "已用", "总容量", "文件系统", "只读"),
            d.partitionChanges.take(MAX_ROWS).map { p ->
                listOf(
                    kindTag(p.kind),
                    "<code>${esc(p.mountPoint)}</code>",
                    "${kb(p.oldUsedKb)} → ${kb(p.newUsedKb)}",
                    "${kb(p.oldTotalKb)} → ${kb(p.newTotalKb)}",
                    "${esc(p.oldFsType ?: "")}→${esc(p.newFsType ?: "")}",
                    if (p.readOnlyChanged) "变化" else ""
                )
            }
        ) + truncated(d.partitionChanges.size)
    }

    private fun packageTable(d: SnapshotDiff): String {
        if (d.packageChanges.isEmpty()) return "<p class='note'>无变化</p>"
        return table(
            listOf("", "应用", "包名", "旧版本", "新版本"),
            d.packageChanges.take(MAX_ROWS).map { p ->
                listOf(
                    kindTag(p.kind),
                    esc(p.displayLabel ?: "—"),
                    "<code>${esc(p.packageName)}</code>",
                    esc(p.oldVersionName ?: p.oldVersionCode?.toString() ?: "—"),
                    esc(p.newVersionName ?: p.newVersionCode?.toString() ?: "—")
                )
            }
        ) + truncated(d.packageChanges.size)
    }

    private fun propTable(d: SnapshotDiff): String {
        if (d.propChanges.isEmpty()) return "<p class='note'>无变化</p>"
        return table(
            listOf("", "来源", "键", "旧值", "新值"),
            d.propChanges.take(MAX_ROWS).map { p ->
                listOf(
                    kindTag(p.kind),
                    esc(p.source),
                    "<code>${esc(p.key)}</code>",
                    "<span class='old'>${esc(p.oldValue ?: "")}</span>",
                    "<span class='new'>${esc(p.newValue ?: "")}</span>"
                )
            }
        ) + truncated(d.propChanges.size)
    }

    private fun fileTable(d: SnapshotDiff): String {
        if (d.fileChanges.isEmpty()) return "<p class='note'>未开启文件扫描，或文件无变化。</p>"
        val shown = d.fileChanges.take(MAX_ROWS)
        return table(
            listOf("", "路径", "大小", "权限", "SELinux", "说明"),
            shown.map { f ->
                val note = buildList {
                    if (f.sizeChanged) add("大小")
                    if (f.modeChanged) add("权限")
                    if (f.contextChanged) add("安全上下文")
                    if (f.hashChanged) add("哈希")
                    if (f.timestampOnly) add("仅时间戳")
                }.joinToString("、")
                listOf(
                    kindTag(f.kind),
                    "<code>${esc(f.path)}</code>",
                    "${f.oldSize ?: "—"}→${f.newSize ?: "—"}",
                    "${esc(f.oldMode ?: "")}→${esc(f.newMode ?: "")}",
                    "${esc(f.oldContext ?: "")}→${esc(f.newContext ?: "")}",
                    esc(note)
                )
            }
        ) + truncated(d.fileChanges.size)
    }

    private fun table(headers: List<String>, rows: List<List<String>>): String {
        val h = headers.joinToString("") { "<th>$it</th>" }
        val body = rows.joinToString("") { r ->
            "<tr>" + r.joinToString("") { "<td>$it</td>" } + "</tr>"
        }
        return "<table><thead><tr>$h</tr></thead><tbody>$body</tbody></table>"
    }

    private fun truncated(total: Int): String =
        if (total > MAX_ROWS) "<p class='note'>仅展示前 $MAX_ROWS 条，完整数据请查看导出的 JSON。</p>" else ""

    private fun kb(v: Long?): String = when {
        v == null -> "—"
        v >= 1024 * 1024 -> String.format(Locale.US, "%.2f GB", v / 1024.0 / 1024.0)
        v >= 1024 -> String.format(Locale.US, "%.1f MB", v / 1024.0)
        else -> "$v KB"
    }

    private fun fmt(t: Long): String = if (t <= 0) "—" else timeFmt.format(Date(t))

    private fun esc(s: String?): String =
        (s ?: "").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;")
}
