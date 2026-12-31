package com.danilkinkin.buckwheat.wealth

import android.net.Uri
import com.danilkinkin.buckwheat.backup.BackupCrypto
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.time.LocalDate
import java.time.YearMonth

internal data class ArchiveFile(val uri: Uri, val importing: Boolean)

private const val MAX_BYTES = 12 * 1024 * 1024
private const val MAX_ROWS = 40000

internal fun InputStream.readArchive(): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val size = read(buffer)
        if (size < 0) break
        require(size > 0 && out.size() + size <= MAX_BYTES)
        out.write(buffer, 0, size)
    }
    return out.toByteArray()
}

internal fun Entry.validStatement() = if (group == Group.LOAN)
    unpaid <= balance && (statementDay == 0 || (statementDay in 1..31 && day in 1..31))
else statementDay == 0

internal fun Book.validateArchive() {
    require(rows.size in 1..MAX_ROWS && closed.size <= MAX_ROWS)
    require(rows.distinctBy { it.id }.size == rows.size)
    for (row in rows) {
        require(row.validStatement() && row.name.isNotBlank())
        require(row.id in 1 until Long.MAX_VALUE && row.origin in 0 until row.id)
        require(row.name.length <= 80 && row.owner.length <= 48 && row.day in 0..31 && row.months in 0..9999)
        require(row.plan >= 0 && row.actual >= 0 && row.basis >= 0)
        require(row.group == Group.ACCOUNT || row.balance >= 0)
        require(listOf(row.plan, row.actual, row.basis, row.balance).all { it in -100_000_000_000_000L..100_000_000_000_000L })
    }
    for (items in rows.groupBy { it.month }.values) {
        val keys = items.filter { it.group == Group.ACCOUNT }.map { it.series }.toSet()
        require(items.distinctBy { it.series }.size == items.size && items.all { it.validLinks(keys) })
    }
}

internal fun encodeWealth(book: Book, password: String): ByteArray {
    book.validateArchive()
    require(password.length >= 12)
    val out = ByteArrayOutputStream()
    DataOutputStream(out).use { stream ->
        with(stream) {
            writeUTF("SpendWealth/2")
            writeInt(book.closed.size)
            book.closed.forEach { writeUTF(it.toString()) }
            writeInt(book.rows.size)
            for (r in book.rows) {
                writeUTF(r.month.toString())
                writeUTF(r.group.name)
                writeLong(r.id)
                writeUTF(r.name)
                writeUTF(r.owner)
                writeLong(r.plan)
                writeLong(r.actual)
                writeLong(r.balance)
                writeLong(r.basis)
                writeInt(r.day)
                writeUTF(r.end?.toString().orEmpty())
                writeInt(r.months)
                writeLong(r.origin)
                writeLong(r.account)
                writeLong(r.destination)
                writeInt(r.statementDay)
                require(out.size() <= MAX_BYTES - 128)
            }
        }
    }
    return BackupCrypto.encrypt(out.toByteArray(), password)
}

internal fun decodeWealth(bytes: ByteArray, password: String): Book {
    require(bytes.size <= MAX_BYTES)
    return DataInputStream(BackupCrypto.decrypt(bytes, password).inputStream()).use { input ->
        with(input) {
            val version = readUTF()
            require(version == "SpendWealth/1" || version == "SpendWealth/2")
            val locked = List(readInt().also { require(it in 0..MAX_ROWS) }) { YearMonth.parse(readUTF()) }
            val rows = List(readInt().also { require(it in 1..MAX_ROWS) }) {
                Entry(YearMonth.parse(readUTF()), Group.valueOf(readUTF()), readLong(), readUTF(), readUTF(),
                    readLong(), readLong(), readLong(), readLong(), readInt(),
                    readUTF().takeIf { it.isNotEmpty() }?.let(LocalDate::parse), readInt(), readLong(), readLong(), readLong(),
                    if (version == "SpendWealth/2") readInt() else 0)
            }
            require(read() == -1)
            Book(rows, locked.toSet(), busy = false).also { it.validateArchive() }
        }
    }
}
