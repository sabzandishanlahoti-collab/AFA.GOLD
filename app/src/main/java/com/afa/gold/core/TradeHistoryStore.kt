package com.afa.gold.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.math.BigDecimal

/**
 * Durable local deal journal. Writes a complete snapshot to a sibling temp file,
 * then atomically replaces the previous journal where the filesystem supports it.
 */
class TradeHistoryStore(private val file: File) {
    private val lock = Any()

    fun load(): TradeHistory = synchronized(lock) {
        if (!file.exists()) return@synchronized TradeHistory()
        try {
            DataInputStream(BufferedInputStream(file.inputStream())).use { input ->
                val magic = input.readInt()
                if (magic != MAGIC) throw IOException("Unsupported trade history format")
                val version = input.readInt()
                if (version != VERSION) throw IOException("Unsupported trade history version: $version")
                val count = input.readInt()
                if (count < 0 || count > MAX_DEALS) throw IOException("Invalid trade history record count")
                var history = TradeHistory()
                repeat(count) {
                    history = try {
                        history.append(readDeal(input))
                    } catch (error: IllegalArgumentException) {
                        throw IOException("Invalid or duplicate trade history record", error)
                    }
                }
                if (input.read() != -1) throw IOException("Unexpected trailing trade history data")
                history
            }
        } catch (error: IOException) {
            throw error
        } catch (error: RuntimeException) {
            throw IOException("Invalid trade history journal", error)
        }
    }

    fun append(deal: TradeDeal): TradeHistory = synchronized(lock) {
        val updated = load().append(deal)
        save(updated)
        updated
    }

    fun replace(history: TradeHistory) = synchronized(lock) {
        val records = history.all()
        require(records.size <= MAX_DEALS) { "Trade history is too large" }
        val ids = records.map { it.dealId }
        require(ids.toSet().size == ids.size) { "Duplicate deal ID" }
        save(TradeHistory(records))
    }

    private fun save(history: TradeHistory) {
        val parent = file.absoluteFile.parentFile ?: throw IOException("Trade history directory is unavailable")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("Cannot create trade history directory")
        val temp = File(parent, file.name + ".tmp")
        try {
            DataOutputStream(BufferedOutputStream(temp.outputStream())).use { output ->
                val records = history.all()
                output.writeInt(MAGIC)
                output.writeInt(VERSION)
                output.writeInt(records.size)
                records.forEach { writeDeal(output, it) }
            }
            try {
                java.nio.file.Files.move(
                    temp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                java.nio.file.Files.move(
                    temp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING
                )
            }
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    private fun writeDeal(out: DataOutputStream, deal: TradeDeal) {
        out.writeUTF(deal.dealId)
        out.writeBoolean(deal.orderId != null)
        deal.orderId?.let(out::writeUTF)
        out.writeUTF(deal.positionId)
        out.writeUTF(deal.symbol)
        out.writeUTF(deal.side.name)
        out.writeUTF(deal.entry.name)
        out.writeUTF(deal.volume.toPlainString())
        out.writeUTF(deal.price.toPlainString())
        out.writeUTF(deal.grossProfitLoss.toPlainString())
        out.writeUTF(deal.commission.toPlainString())
        out.writeUTF(deal.swap.toPlainString())
        out.writeUTF(deal.fees.toPlainString())
        out.writeLong(deal.timestampMillis)
        out.writeUTF(deal.reason.name)
    }

    private fun readDeal(input: DataInputStream): TradeDeal = TradeDeal(
        dealId = input.readUTF(),
        orderId = if (input.readBoolean()) input.readUTF() else null,
        positionId = input.readUTF(),
        symbol = input.readUTF(),
        side = PositionSide.valueOf(input.readUTF()),
        entry = DealEntry.valueOf(input.readUTF()),
        volume = BigDecimal(input.readUTF()),
        price = BigDecimal(input.readUTF()),
        grossProfitLoss = BigDecimal(input.readUTF()),
        commission = BigDecimal(input.readUTF()),
        swap = BigDecimal(input.readUTF()),
        fees = BigDecimal(input.readUTF()),
        timestampMillis = input.readLong(),
        reason = DealReason.valueOf(input.readUTF())
    )

    private companion object {
        const val MAGIC = 0x41464148
        const val VERSION = 1
        const val MAX_DEALS = 1_000_000
    }
}
