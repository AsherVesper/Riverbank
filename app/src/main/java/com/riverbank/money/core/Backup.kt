package com.riverbank.money.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

/** Two-space indented output so the file stays readable in a text editor on the phone. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
private val prettyJson = Json { prettyPrint = true; prettyPrintIndent = "  " }

/**
 * The escape hatch for changes that break cover-install: a plain-text snapshot of the primitives
 * only. Balances and the four headline numbers are deliberately absent because they are derived —
 * any future version recomputes them from these rows, which is what lets this file outlive schema
 * changes. Numbers recorded under `meta.checks` exist purely so an import can prove to the user
 * that it read the file the same way the exporting version did.
 */
const val BACKUP_FORMAT: Int = 1

data class LedgerDump(
    val pools: List<PoolRow>,
    val entries: List<EntryRecord>,
    val lines: List<LineRow>,
    val debts: List<DebtRecord>,
    val allocations: List<AllocationRow>,
    val pendings: List<PendingRecord>,
) {
    fun isEmpty(): Boolean =
        pools.isEmpty() && entries.isEmpty() && lines.isEmpty() &&
            debts.isEmpty() && allocations.isEmpty() && pendings.isEmpty()
}

sealed interface BackupRead {
    data class Valid(val dump: LedgerDump, val checks: Checks, val warnings: List<String>) : BackupRead
    data class Broken(val problems: List<String>) : BackupRead
}

/** Informational figures carried alongside a dump. */
data class Checks(val cash: Long, val totalDebt: Long, val exportedAt: Long? = null)

private fun JsonElement.optString(key: String): String =
    (this as JsonObject)[key]?.jsonPrimitive?.contentOrNullSafe() ?: ""

private fun JsonElement.optLong(key: String, fallback: Long = 0L): Long =
    (this as JsonObject)[key]?.jsonPrimitive?.takeIf { it.isLong() }?.long ?: fallback

private fun JsonElement.optLongOrNull(key: String): Long? =
    (this as JsonObject)[key]?.jsonPrimitive?.let { if (it.isNull() || !it.isLong()) null else it.long }

private fun JsonPrimitive.isNull(): Boolean = content == "null"

private fun JsonPrimitive.isLong(): Boolean = content.toLongOrNull() != null

private fun JsonElement.optBool(key: String): Boolean =
    when (val raw = (this as JsonObject)[key]) {
        is JsonPrimitive -> raw.content == "true" || raw.content == "1"
        else -> false
    }

private fun JsonElement.optInt(key: String, fallback: Int): Int =
    (this as JsonObject)[key]?.jsonPrimitive?.content?.toIntOrNull() ?: fallback

private fun JsonElement.arr(key: String): List<JsonElement> =
    ((this as JsonObject)[key] as? JsonArray)?.toList() ?: emptyList()

fun encodeBackup(dump: LedgerDump, today: java.time.LocalDate, nowMillis: Long): String {
    val snapshot = deriveSnapshot(
        pools = dump.pools,
        lines = dump.lines,
        entries = dump.entries,
        debts = dump.debts,
        allocations = dump.allocations,
        pending = dump.pendings,
        today = today,
        windowDays = 30,
    )
    val root = buildJsonObject {
        put("format", BACKUP_FORMAT)
        put("app", "riverbank")
        put("meta", buildJsonArray {
            add(buildJsonObject {
                put("exportedAt", nowMillis)
                put("dbVersion", 1)
                put("cash", snapshot.cash)
                put("totalDebt", snapshot.totalDebt)
                put("netWorth", snapshot.netWorth)
                put("pools", dump.pools.size.toLong())
                put("entries", dump.entries.size.toLong())
                put("lines", dump.lines.size.toLong())
                put("debts", dump.debts.size.toLong())
            })
        })
        put("pools", buildJsonArray {
            dump.pools.forEach {
                add(buildJsonObject {
                    put("id", it.id); put("name", it.name); put("kind", it.kind.name)
                    put("sort", it.sort.toLong()); put("archived", it.archived)
                })
            }
        })
        put("entries", buildJsonArray {
            dump.entries.forEach {
                add(buildJsonObject {
                    put("id", it.id); put("day", it.day); put("createdAt", it.createdAt)
                    put("kind", it.kind.name); put("note", it.note); put("amount", it.amount)
                })
            }
        })
        put("lines", buildJsonArray {
            dump.lines.forEach {
                add(buildJsonObject { put("entryId", it.entryId); put("poolId", it.poolId); put("delta", it.delta) })
            }
        })
        put("debts", buildJsonArray {
            dump.debts.forEach {
                add(buildJsonObject {
                    put("id", it.id); put("name", it.name); put("received", it.received); put("totalDue", it.totalDue)
                    put("nextDueDay", it.nextDueDay); put("note", it.note); put("createdAt", it.createdAt)
                })
            }
        })
        put("allocations", buildJsonArray {
            dump.allocations.forEach {
                add(buildJsonObject { put("debtId", it.debtId); put("entryId", it.entryId); put("cents", it.cents); put("day", it.day) })
            }
        })
        put("pendings", buildJsonArray {
            dump.pendings.forEach {
                add(buildJsonObject {
                    put("id", it.id); put("amount", it.amount); put("expectedDay", it.expectedDay)
                    put("note", it.note); put("done", it.done)
                })
            }
        })
    }
    return prettyJson.encodeToString(JsonObject.serializer(), root)
}

private fun JsonPrimitive.contentOrNullSafe(): String? = if (isNull()) null else content

fun decodeBackup(text: String): BackupRead {
    val problems = mutableListOf<String>()
    val root: JsonObject = runCatching { Json.parseToJsonElement(text).jsonObject }
        .getOrElse { return BackupRead.Broken(listOf("这不是一个合法的 JSON 文件")) }

    val format = root["format"]?.jsonPrimitive?.content?.toIntOrNull()
        ?: return BackupRead.Broken(listOf("文件里没有 format 版本号，无法判断结构"))
    if (format > BACKUP_FORMAT) {
        return BackupRead.Broken(listOf("这个文件由更新版河湾写出（format $format），当前版本只能读到 $BACKUP_FORMAT"))
    }

    val meta = root["meta"]?.jsonArray?.firstOrNull() as? JsonObject
    val checks = Checks(
        cash = meta?.optLong("cash") ?: 0L,
        totalDebt = meta?.optLong("totalDebt") ?: 0L,
        exportedAt = meta?.optLongOrNull("exportedAt"),
    )

    val pools = mutableListOf<PoolRow>()
    val entries = mutableListOf<EntryRecord>()
    val lines = mutableListOf<LineRow>()
    val debts = mutableListOf<DebtRecord>()
    val allocations = mutableListOf<AllocationRow>()
    val pendings = mutableListOf<PendingRecord>()

    root.arr("pools").forEach { e ->
        val kind = runCatching { PoolKind.valueOf(e.optString("kind")) }.getOrNull()
        if (kind == null) problems += "资金池 ${e.optString("name")} 的类型无法识别：${e.optString("kind")}" else run {
            val id = e.optLongOrNull("id")
            if (id == null) problems += "有一条资金池记录缺 id" else pools += PoolRow(id, e.optString("name"), kind, e.optInt("sort", 0), e.optBool("archived"))
        }
    }
    root.arr("entries").forEach { e ->
        val kind = runCatching { EntryKind.valueOf(e.optString("kind")) }.getOrNull()
        if (kind == null) problems += "有记录的类型无法识别：${e.optString("kind")}（将来的版本才认识它，请先升级再导入）" else {
            val id = e.optLongOrNull("id")
            if (id == null) problems += "有一条收支记录缺 id" else entries += EntryRecord(id, e.optLong("day"), e.optLong("createdAt"), kind, e.optString("note"), e.optLong("amount"))
        }
    }
    root.arr("lines").forEach { e ->
        val entryId = e.optLongOrNull("entryId")
        val poolId = e.optLongOrNull("poolId")
        val delta = e.optLongOrNull("delta")
        if (entryId == null || poolId == null || delta == null) problems += "有记账行字段不完整" else lines += LineRow(entryId, poolId, delta)
    }
    root.arr("debts").forEach { e ->
        val id = e.optLongOrNull("id")
        if (id == null) problems += "有一条债务缺 id" else debts += DebtRecord(id, e.optString("name"), e.optLong("received"), e.optLong("totalDue"), e.optLongOrNull("nextDueDay"), e.optString("note"), e.optLong("createdAt"))
    }
    root.arr("allocations").forEach { e ->
        val debtId = e.optLongOrNull("debtId")
        val entryId = e.optLongOrNull("entryId")
        if (debtId == null || entryId == null) problems += "有还款记录字段不完整" else allocations += AllocationRow(debtId, e.optLong("cents"), e.optLong("day"), entryId)    }
    root.arr("pendings").forEach { e ->
        val id = e.optLongOrNull("id")
        if (id == null) problems += "有一条待付缺 id" else pendings += PendingRecord(id, e.optLong("amount"), e.optLong("expectedDay"), e.optString("note"), e.optBool("done"))
    }

    if (problems.isEmpty()) problems += structureProblems(pools, entries, lines, debts, allocations)
    if (problems.isNotEmpty()) return BackupRead.Broken(problems)

    val warnings = mutableListOf<String>()
    if (pools.count { it.kind == PoolKind.PREALLOC } != 1) warnings += "预分配池不是恰好一个，导入后会自动补一个"
    if (pools.count { it.kind == PoolKind.SUSPENSE } != 1) warnings += "开支池不是恰好一个，导入后会自动补一个"

    val derived = deriveSnapshot(pools, lines, entries, debts, allocations, pendings, java.time.LocalDate.of(2000, 1, 1), 30)
    if (meta != null && checks.cash != 0L && derived.cash != checks.cash) {
        warnings += "导出时记的现金是 ${formatMoney(checks.cash)}，按这份文件推导出的是 ${formatMoney(derived.cash)}——两者不一致，说明文件的记账行不完整"
    }
    return BackupRead.Valid(LedgerDump(pools, entries, lines, debts, allocations, pendings), checks, warnings)
}

private fun structureProblems(
    pools: List<PoolRow>,
    entries: List<EntryRecord>,
    lines: List<LineRow>,
    debts: List<DebtRecord>,
    allocations: List<AllocationRow>,
): List<String> {
    val problems = mutableListOf<String>()
    val poolIds = pools.map { it.id }.toHashSet()
    val entryIds = entries.map { it.id }.toHashSet()
    val debtIds = debts.map { it.id }.toHashSet()
    if (pools.map { it.id }.toHashSet().size != pools.size) problems += "资金池 id 有重复"
    if (entries.map { it.id }.toHashSet().size != entries.size) problems += "收支记录 id 有重复"

    lines.forEach {
        if (it.poolId !in poolIds) problems += "记账行指向不存在的资金池 ${it.poolId}"
        if (it.entryId !in entryIds) problems += "记账行指向不存在的记录 ${it.entryId}"
    }
    allocations.forEach {
        if (it.debtId !in debtIds) problems += "一笔还款指向不存在的债务 ${it.debtId}"
        if (it.entryId != 0L && it.entryId !in entryIds) problems += "一笔还款指向不存在的盘账记录 ${it.entryId}"
    }
    // An internal movement whose lines do not close would silently change cash after import.
    lines.groupBy { it.entryId }.forEach { (entryId, rows) ->
        val kind = entries.firstOrNull { it.id == entryId }?.kind ?: return@forEach
        if (Ledger.isInternal(kind) && rows.sumOf { it.delta } != 0L) {
            problems += "${kindLabelFor(kind)}（id $entryId）的记账行没有闭合，文件不完整"
        }
    }
    return problems.distinct()
}

private fun kindLabelFor(kind: EntryKind): String = when (kind) {
    EntryKind.ALLOCATE -> "分配"
    EntryKind.TRANSFER -> "调拨"
    EntryKind.RECONCILE -> "盘账"
    else -> kind.name
}
