package com.receipttracker.app

import com.receipttracker.app.data.Backup
import com.receipttracker.app.data.BackupException
import com.receipttracker.app.data.BackupFile
import com.receipttracker.app.data.BackupLabel
import com.receipttracker.app.data.BackupReceipt
import com.receipttracker.app.data.BackupSettings
import com.receipttracker.app.data.RestorePlan
import com.receipttracker.app.data.local.LineItemEntity
import com.receipttracker.app.data.local.ProductLabelEntity
import com.receipttracker.app.data.local.ReceiptEntity
import com.receipttracker.app.data.local.ReceiptWithItems
import com.receipttracker.app.data.model.ReceiptCheck
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class BackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun receipt(id: Long, store: String = "ALDI", total: Long = 749, savedAt: Long = id * 1000, notes: String? = null) =
        ReceiptWithItems(
            ReceiptEntity(
                id = id, storeName = store, storeAddress = "1 Main St", purchaseDate = "2026-12-01", currency = "AUD",
                subtotalCents = total, taxCents = 12, discountsCents = 5, totalCents = total,
                imagePathsJson = """["/old/phone/receipts/a.jpg"]""", notes = notes, createdAtEpochMs = savedAt
            ),
            listOf(
                LineItemEntity(id = id * 10 + 1, receiptId = id, rawText = "Second", name = "Crème \"fraîche\"", totalPriceCents = 1, category = "DAIRY_EGGS"),
                LineItemEntity(
                    id = id * 10, receiptId = id, rawText = "335302 Chs GranaPdno 250g", name = "Grana Padano",
                    quantity = 0.335, unit = "kg", unitPriceCents = 2996, totalPriceCents = total, category = "DAIRY_EGGS"
                )
            )
        )

    private fun backup(vararg receipts: ReceiptWithItems, labels: List<ProductLabelEntity> = emptyList(), photos: List<String> = emptyList()) =
        Backup(
            Backup.FORMAT, Backup.VERSION, 1_000,
            receipts.mapIndexed { index, it -> BackupReceipt.of(it, if (index == 0) photos else emptyList()) },
            labels.map(BackupLabel::of),
            BackupSettings("AUD", 80_000, "AUD", setOf("sum:1:5"))
        )

    private fun bytes(backup: Backup, photos: Map<String, java.io.File> = emptyMap()) =
        ByteArrayOutputStream().also { BackupFile.write(it, backup, photos) }.toByteArray()

    private fun zip(vararg entries: Pair<String, String>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            entries.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()) }
        }
    }.toByteArray()

    private fun messageFor(file: ByteArray): String =
        assertThrows(BackupException::class.java) { BackupFile.readData(file.inputStream()) }.message!!

    @Test
    fun everythingComesBackAsItWas() {
        val photo = folder.newFile("receipt_ab_p1.jpg").apply { writeBytes(Random(1).nextBytes(200_000)) }
        val label = ProductLabelEntity("ALDI|#335302|250 g", "Padano", "DAIRY_EGGS", "CHEESE", "OTHER|KEY", "250 g", 42)
        val original = backup(receipt(1, notes = "Line 1\nLine 2 😀"), receipt(2), labels = listOf(label), photos = listOf(photo.name))
        val file = bytes(original, mapOf(photo.name to photo))

        val read = BackupFile.readData(file.inputStream())
        assertEquals(original, read)
        val photos = mutableMapOf<String, ByteArray>()
        BackupFile.readPhotos(file.inputStream()) { name, input -> photos[name] = input.readBytes() }
        assertEquals(setOf(photo.name), photos.keys)
        assertArrayEquals(photo.readBytes(), photos[photo.name])

        // Back to database rows: the same but for the numbers, which the new phone assigns, and the photo's place.
        val source = receipt(1, notes = "Line 1\nLine 2 😀")
        assertEquals(
            source.receipt.copy(id = 0, imagePathsJson = """["/new/a.jpg"]"""), read.receipts[0].toEntity(listOf("/new/a.jpg"))
        )
        assertEquals(source.items.sortedBy { it.id }.map { it.copy(id = 0, receiptId = 0) }, read.receipts[0].items.map { it.toEntity() })
        assertEquals(label, read.labels.single().toEntity())
    }

    @Test
    fun wrongAndDamagedFilesAreRefusedWithAReason() {
        val notABackup = "This file is not a Receipt Tracker backup."
        val damaged = "This backup is damaged and cannot be read."
        assertEquals(notABackup, messageFor("receipt_id,purchase_date".toByteArray()))
        assertEquals(notABackup, messageFor(ByteArray(0)))
        assertEquals(notABackup, messageFor(zip("other.txt" to "hello")))
        assertEquals(notABackup, messageFor(zip("backup.json" to """{"format":"something else","version":1}""")))
        assertEquals(damaged, messageFor(zip("backup.json" to "not json")))
        assertEquals(damaged, messageFor(zip("backup.json" to """{"format":"receipt-tracker-backup","version":1}""")))
        assertTrue(messageFor(zip("backup.json" to """{"format":"receipt-tracker-backup","version":2,"new":[]}""")).contains("newer version"))

        val good = bytes(backup(receipt(1), receipt(2)))
        assertEquals(damaged, messageFor(good.copyOf(good.size / 3)))
        // Two receipts with one number, or a text that the database could store but never read again.
        assertEquals(damaged, messageFor(bytes(backup(receipt(1), receipt(1)))))
        assertEquals(damaged, messageFor(bytes(backup(receipt(1, notes = "x".repeat(3_000_000))))))
    }

    @Test
    fun aDamagedPhotoOrAnEndlessFileIsNoticed() {
        val photo = folder.newFile("p.jpg").apply { writeBytes(Random(2).nextBytes(100_000)) }
        val file = bytes(backup(receipt(1), photos = listOf("p.jpg")), mapOf("p.jpg" to photo))
        file[file.size - 50_000] = (file[file.size - 50_000] + 1).toByte()
        assertThrows(BackupException::class.java) { BackupFile.readPhotos(file.inputStream()) { _, input -> input.readBytes() } }

        val endless = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("backup.json"))
                repeat(40) { zip.write(ByteArray(1024 * 1024) { ' '.code.toByte() }) }
            }
        }.toByteArray()
        assertEquals("This backup is damaged and cannot be read.", messageFor(endless))
    }

    @Test
    fun newerFieldsOfTheSameVersionAreIgnored() {
        val text = """{"format":"receipt-tracker-backup","version":1,"createdAtEpochMs":5,"receipts":[],"later":{"a":1}}"""
        assertEquals(5L, BackupFile.readData(zip("backup.json" to text).inputStream()).createdAtEpochMs)
    }

    @Test
    fun anEmptyPhoneGetsEverythingAndTheSamePhoneNothing() {
        // Two identical purchases are two receipts, not one saved twice.
        val receipts = arrayOf(receipt(1), receipt(2, savedAt = 5), receipt(3, "Coles", 100))
        val backup = backup(*receipts, labels = listOf(ProductLabelEntity("KEY", name = "A", updatedAtEpochMs = 9)))
        val fresh = RestorePlan.of(backup, emptyList(), emptyList())
        assertEquals(listOf(1L, 2L, 3L), fresh.newReceipts.map { it.id })
        assertEquals(1, fresh.labels.size)

        val same = RestorePlan.of(backup, receipts.toList(), listOf(ProductLabelEntity("KEY", name = "A", updatedAtEpochMs = 9)))
        assertTrue(same.newReceipts.isEmpty())
        assertTrue(same.labels.isEmpty())
        assertEquals(setOf(1L, 2L, 3L), same.knownIds.values.toSet())

        // One of the twins was deleted since: only that one comes back.
        assertEquals(1, RestorePlan.of(backup, receipts.drop(1), emptyList()).newReceipts.size)
    }

    @Test
    fun receiptsAreRecognisedAfterAnEditAndOnAnotherPhone() {
        val backup = backup(receipt(1), receipt(2, "Coles", 500))
        val phone = listOf(
            // Corrected after the backup, and saved again elsewhere under another number and time.
            receipt(7, "ALDI Morley", 900, savedAt = 1000), receipt(8, "coles ", 500, savedAt = 99)
        )
        val plan = RestorePlan.of(backup, phone, emptyList())
        assertTrue(plan.newReceipts.isEmpty())
        assertEquals(mapOf(1L to 7L, 2L to 8L), plan.knownIds)
    }

    @Test
    fun theNewestCorrectionOfAnItemWins() {
        fun label(key: String, name: String, time: Long) = ProductLabelEntity(key, name = name, updatedAtEpochMs = time)
        val backup = backup(labels = listOf(label("A", "backup", 10), label("B", "backup", 30), label("C", "backup", 5)))
        val plan = RestorePlan.of(backup, emptyList(), listOf(label("A", "phone", 20), label("B", "phone", 20)))
        assertEquals(listOf("B", "C"), plan.labels.map { it.productKey })
    }

    @Test
    fun dismissedChecksFollowTheirReceipts() {
        val ids = mapOf(1L to 9L, 2L to 4L)
        assertEquals("duplicate:4,9", ReceiptCheck.renumber("duplicate:1,2", ids))
        assertEquals("sum:9:-150", ReceiptCheck.renumber("sum:1:-150", ids))
        assertNull(ReceiptCheck.renumber("sum:3:10", ids))
        assertNull(ReceiptCheck.renumber("duplicate:1,3", ids))
        listOf("", "sum", "sum:1", "sum:x:1", "other:1").forEach { assertNull(ReceiptCheck.renumber(it, ids)) }
    }
}
