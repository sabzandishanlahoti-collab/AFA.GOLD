package com.afa.gold.core
import java.io.File
import java.io.DataOutputStream
import java.io.IOException
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
class PaperAccountSnapshotStoreTest {
 @get:Rule val folder=TemporaryFolder()
 @Test fun roundTripWholeSnapshot(){
  val p=Position("p1",PositionSide.LONG,BigDecimal("0.5"),BigDecimal("0.5"),BigDecimal("2000.10"),BigDecimal("2.50"),
   BigDecimal("1990"),BigDecimal("2020"),BigDecimal("3.25"),PositionStatus.OPEN,123L,"ticket-7",BigDecimal("1.10"),"XAUUSD")
  val d=TradeDeal("deal-1","order-1","p1","XAUUSD",PositionSide.LONG,DealEntry.IN,BigDecimal("0.5"),BigDecimal("2000.10"),
   BigDecimal.ZERO,BigDecimal("1.25"),BigDecimal.ZERO,BigDecimal("1.25"),123L)
  val snapshot=PaperTradingSnapshot(BigDecimal("10001.10"),PositionBook(listOf(p)),TradeHistory(listOf(d)))
  val file=File(folder.root,"account.afa");PaperAccountSnapshotStore(file).save(snapshot)
  val restored=PaperAccountSnapshotStore(file).load()!!
  assertEquals(0,snapshot.balance.compareTo(restored.balance));assertEquals(p,restored.book.positions.single());assertEquals(d,restored.history.all().single())
 }
 @Test fun missingReturnsNull(){assertNull(PaperAccountSnapshotStore(File(folder.root,"absent")).load())}
 @Test(expected=IOException::class) fun corruptRejected(){val f=File(folder.root,"bad");f.writeBytes(byteArrayOf(1,2,3));PaperAccountSnapshotStore(f).load()}

 @Test fun persistedSnapshotCanInitializeEngineAndContinueLedger(){
  val config=PaperTradingConfig(startingBalance=BigDecimal("10000"),currency="USD",contractMultiplier=BigDecimal("100"),commissionPerLotPerSide=BigDecimal("2"),feesPerLotPerSide=BigDecimal("0.5"))
  val quote=PositionMarketQuote(BigDecimal("2000.00"),BigDecimal("2000.20"))
  val original=PaperTradingEngine(config)
  assertTrue(original.open("restore-check","XAUUSD",PositionSide.LONG,BigDecimal.ONE,quote,10).accepted)
  val file=File(folder.root,"resume.afa")
  val store=PaperAccountSnapshotStore(file)
  store.save(original.snapshot())
  val loaded=store.load()!!
  val resumed=PaperTradingEngine(config,initialSnapshot=loaded)
  assertEquals("restore-check",resumed.snapshot().book.openPositions.single().id)
  assertEquals(1,resumed.snapshot().history.all().size)
  assertTrue(resumed.close("restore-check",PositionMarketQuote(BigDecimal("2001.00"),BigDecimal("2001.20")),11).accepted)
  assertEquals(0,resumed.snapshot().balance.compareTo(BigDecimal("10075.00")))
  store.save(resumed.snapshot())
  val afterClose=store.load()!!
  assertTrue(afterClose.book.openPositions.isEmpty())
  assertEquals(2,afterClose.history.all().size)
  assertEquals(0,afterClose.balance.compareTo(BigDecimal("10075.00")))
 }

 @Test fun truncatedValidHeaderRejected(){
  val f=File(folder.root,"truncated")
  f.writeBytes(byteArrayOf(0x41,0x46,0x41,0x50,0,0,0,1))
  try { PaperAccountSnapshotStore(f).load(); fail("truncated snapshot should fail") }
  catch(_:IOException) { }
 }
 @Test fun saveRejectsNonPositiveBalance(){
  val store=PaperAccountSnapshotStore(File(folder.root,"invalid.afa"))
  try { store.save(PaperTradingSnapshot(BigDecimal.ZERO,PositionBook(),TradeHistory())); fail("invalid balance should fail") }
  catch(_:IllegalArgumentException) { }
  assertFalse(File(folder.root,"invalid.afa").exists())
 }

 @Test fun invalidNumericSnapshotRejectedAsIOException(){
  val f=File(folder.root,"numeric-corrupt")
  DataOutputStream(f.outputStream()).use { o ->
   o.writeInt(0x41464150);o.writeInt(1);o.writeUTF("not-a-number");o.writeInt(0);o.writeInt(0)
  }
  try { PaperAccountSnapshotStore(f).load(); fail("invalid numeric snapshot should fail") }
  catch(_:IOException) { }
 }


 @Test fun saveRejectsDuplicatePositionIds(){
  val p=Position("dup",PositionSide.LONG,BigDecimal.ONE,BigDecimal.ONE,BigDecimal("10"),BigDecimal.ZERO,
   null,null,BigDecimal.ZERO,PositionStatus.OPEN,1L,null,BigDecimal.ZERO,"TEST")
  val store=PaperAccountSnapshotStore(File(folder.root,"duplicate-save.afa"))
  try { store.save(PaperTradingSnapshot(BigDecimal("100"),PositionBook(listOf(p,p)),TradeHistory())); fail("duplicate IDs must be rejected") }
  catch(_:IllegalArgumentException) { }
  assertFalse(File(folder.root,"duplicate-save.afa").exists())
 }
 @Test fun duplicatePositionIdsInSnapshotRejected(){
  val f=File(folder.root,"duplicate-position")
  DataOutputStream(f.outputStream()).use { o ->
   o.writeInt(0x41464150);o.writeInt(1);o.writeUTF("100");o.writeInt(2)
   repeat(2) {
    o.writeUTF("dup");o.writeUTF("LONG");o.writeUTF("1");o.writeUTF("1");o.writeUTF("10");o.writeUTF("0")
    o.writeBoolean(false);o.writeBoolean(false);o.writeUTF("0");o.writeUTF("OPEN");o.writeLong(1L)
    o.writeBoolean(false);o.writeUTF("0");o.writeBoolean(true);o.writeUTF("TEST")
   }
   o.writeInt(0)
  }
  try { PaperAccountSnapshotStore(f).load(); fail("duplicate IDs must be rejected") }
  catch(_:IOException) { }
 }

}

 @Test fun corruptDealEnumRejectedAsIOException(){
  val f=File(folder.root,"corrupt-deal-enum")
  DataOutputStream(f.outputStream()).use { o ->
   o.writeInt(0x41464150);o.writeInt(1);o.writeUTF("100");o.writeInt(0);o.writeInt(1)
   o.writeUTF("deal-1");o.writeBoolean(false);o.writeUTF("position-1");o.writeUTF("XAUUSD")
   o.writeUTF("LONG");o.writeUTF("NOT_A_VALID_ENTRY");o.writeUTF("1");o.writeUTF("10")
   o.writeUTF("0");o.writeUTF("0");o.writeUTF("0");o.writeLong(1L);o.writeUTF("CLIENT")
  }
  try { PaperAccountSnapshotStore(f).load(); fail("invalid deal enum should fail safely") }
  catch(_:IOException) { }
 }

 @Test fun saveRejectsHistoryDealWithoutPosition(){
  val deal=TradeDeal("orphan","order","missing-position","XAUUSD",PositionSide.LONG,DealEntry.IN,
   BigDecimal.ONE,BigDecimal("2000"),timestampMillis=1L)
  val store=PaperAccountSnapshotStore(File(folder.root,"orphan-save.afa"))
  try { store.save(PaperTradingSnapshot(BigDecimal("100"),PositionBook(),TradeHistory(listOf(deal)))); fail("orphan deal must be rejected") }
  catch(_:IllegalArgumentException) { }
  assertFalse(File(folder.root,"orphan-save.afa").exists())
 }
 @Test fun loadRejectsHistoryDealWithoutPosition(){
  val f=File(folder.root,"orphan-load")
  DataOutputStream(f.outputStream()).use { o ->
   o.writeInt(0x41464150);o.writeInt(1);o.writeUTF("100");o.writeInt(0);o.writeInt(1)
   o.writeUTF("orphan");o.writeBoolean(false);o.writeUTF("missing-position");o.writeUTF("XAUUSD")
   o.writeUTF("LONG");o.writeUTF("IN");o.writeUTF("1");o.writeUTF("2000")
   o.writeUTF("0");o.writeUTF("0");o.writeUTF("0");o.writeLong(1L);o.writeUTF("CLIENT")
  }
  try { PaperAccountSnapshotStore(f).load(); fail("orphan deal must fail") }
  catch(_:IOException) { }
 }
