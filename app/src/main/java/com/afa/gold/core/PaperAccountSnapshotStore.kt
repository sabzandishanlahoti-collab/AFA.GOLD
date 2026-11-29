package com.afa.gold.core

import java.io.*
import java.math.BigDecimal
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Atomic persistence for complete paper account state. */
class PaperAccountSnapshotStore(private val file: File) {
    private val lock = Any()
    fun load(): PaperTradingSnapshot? = synchronized(lock) {
        if (!file.exists()) return@synchronized null
        try {
            DataInputStream(BufferedInputStream(file.inputStream())).use { i ->
                if (i.readInt()!=MAGIC) throw IOException("Unsupported paper account format")
                val v=i.readInt(); if(v!=VERSION)throw IOException("Unsupported version: $v")
                val balance=BigDecimal(i.readUTF()); val n=i.readInt()
                if(n<0||n>MAX_POSITIONS)throw IOException("Invalid position count")
                val positions=ArrayList<Position>(n); val positionIds=HashSet<String>(); repeat(n){ val position=readPosition(i); if(position.id.isBlank()||!positionIds.add(position.id)) throw IOException("Invalid or duplicate position ID"); positions.add(position) }
                val dn=i.readInt(); if(dn<0||dn>MAX_DEALS)throw IOException("Invalid deal count")
                var history=TradeHistory(); val dealIds=HashSet<String>(); repeat(dn){ val deal=readDeal(i); if(deal.dealId.isBlank()||!dealIds.add(deal.dealId)) throw IOException("Invalid or duplicate deal ID"); history=history.append(deal) }
                if(i.read()!=-1)throw IOException("Trailing data")
                if(history.all().any { deal -> positions.none { it.id == deal.positionId } }) throw IOException("Deal references missing position")
                require(balance>BigDecimal.ZERO); require(positions.map{it.id}.toSet().size==positions.size); require(history.all().map{it.dealId}.toSet().size==history.all().size)
                PaperTradingSnapshot(balance,PositionBook(positions),history)
            }
        } catch (e: IOException) {
            throw e
        } catch (e: RuntimeException) {
            throw IOException("Invalid paper account snapshot",e)
        }
    }
    fun save(snapshot:PaperTradingSnapshot)=synchronized(lock){
        require(snapshot.balance>BigDecimal.ZERO); require(snapshot.book.positions.size<=MAX_POSITIONS)
        require(snapshot.history.all().size<=MAX_DEALS); require(snapshot.book.positions.map{it.id}.toSet().size==snapshot.book.positions.size)
        require(snapshot.history.all().all{it.dealId.isNotBlank()}); require(snapshot.history.all().map{it.dealId}.toSet().size==snapshot.history.all().size)
        require(snapshot.history.all().all { deal -> snapshot.book.positions.any { it.id == deal.positionId } }) { "Deal references missing position" }
        val parent=file.absoluteFile.parentFile?:throw IOException("Missing directory")
        if(!parent.exists()&&!parent.mkdirs())throw IOException("Cannot create directory")
        val tmp=File(parent,file.name+".tmp")
        try{
            DataOutputStream(BufferedOutputStream(tmp.outputStream())).use{o->
                o.writeInt(MAGIC);o.writeInt(VERSION);o.writeUTF(snapshot.balance.toPlainString())
                o.writeInt(snapshot.book.positions.size);snapshot.book.positions.forEach{writePosition(o,it)}
                val deals=snapshot.history.all();o.writeInt(deals.size);deals.forEach{writeDeal(o,it)}
            }
            try{Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE)}
            catch(_:AtomicMoveNotSupportedException){Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING)}
        }finally{if(tmp.exists())tmp.delete()}
    }
    private fun writePosition(o:DataOutputStream,p:Position){
        o.writeUTF(p.id);o.writeUTF(p.side.name);o.writeUTF(p.initialVolume.toPlainString());o.writeUTF(p.remainingVolume.toPlainString())
        o.writeUTF(p.entryPrice.toPlainString());o.writeUTF(p.costs.toPlainString());nullableDecimal(o,p.stopLoss);nullableDecimal(o,p.takeProfit)
        o.writeUTF(p.netProfitLoss.toPlainString());o.writeUTF(p.status.name);o.writeLong(p.openedAtMillis);nullableString(o,p.brokerTicket)
        o.writeUTF(p.realizedProfitLoss.toPlainString());nullableString(o,p.symbol)
    }
    private fun readPosition(i:DataInputStream)=Position(id=i.readUTF(),side=PositionSide.valueOf(i.readUTF()),
        initialVolume=BigDecimal(i.readUTF()),remainingVolume=BigDecimal(i.readUTF()),entryPrice=BigDecimal(i.readUTF()),
        costs=BigDecimal(i.readUTF()),stopLoss=readNullableDecimal(i),takeProfit=readNullableDecimal(i),
        netProfitLoss=BigDecimal(i.readUTF()),status=PositionStatus.valueOf(i.readUTF()),openedAtMillis=i.readLong(),
        brokerTicket=readNullableString(i),realizedProfitLoss=BigDecimal(i.readUTF()),symbol=readNullableString(i))
    private fun writeDeal(o:DataOutputStream,d:TradeDeal){
        o.writeUTF(d.dealId);nullableString(o,d.orderId);o.writeUTF(d.positionId);o.writeUTF(d.symbol);o.writeUTF(d.side.name)
        o.writeUTF(d.entry.name);o.writeUTF(d.volume.toPlainString());o.writeUTF(d.price.toPlainString());o.writeUTF(d.grossProfitLoss.toPlainString())
        o.writeUTF(d.commission.toPlainString());o.writeUTF(d.swap.toPlainString());o.writeUTF(d.fees.toPlainString());o.writeLong(d.timestampMillis);o.writeUTF(d.reason.name)
    }
    private fun readDeal(i:DataInputStream)=TradeDeal(dealId=i.readUTF(),orderId=readNullableString(i),positionId=i.readUTF(),symbol=i.readUTF(),
        side=PositionSide.valueOf(i.readUTF()),entry=DealEntry.valueOf(i.readUTF()),volume=BigDecimal(i.readUTF()),price=BigDecimal(i.readUTF()),
        grossProfitLoss=BigDecimal(i.readUTF()),commission=BigDecimal(i.readUTF()),swap=BigDecimal(i.readUTF()),fees=BigDecimal(i.readUTF()),
        timestampMillis=i.readLong(),reason=DealReason.valueOf(i.readUTF()))
    private fun nullableString(o:DataOutputStream,v:String?){o.writeBoolean(v!=null);if(v!=null)o.writeUTF(v)}
    private fun readNullableString(i:DataInputStream):String?=if(i.readBoolean())i.readUTF()else null
    private fun nullableDecimal(o:DataOutputStream,v:BigDecimal?)=nullableString(o,v?.toPlainString())
    private fun readNullableDecimal(i:DataInputStream):BigDecimal?=readNullableString(i)?.let(::BigDecimal)
    private companion object{const val MAGIC=0x41464150;const val VERSION=1;const val MAX_POSITIONS=100_000;const val MAX_DEALS=1_000_000}
}
