/* SPDX-License-Identifier: GPL-3.0-or-later */
package org.isoron.uhabits.acceptance

import android.content.Context
import android.database.CursorWindow
import android.database.sqlite.SQLiteBlobTooBigException
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.Base64
import org.isoron.uhabits.acceptance.MealV3Trial.Point
import org.isoron.uhabits.acceptance.MealV3Trial.Recovery
import org.isoron.uhabits.meals.MealPayload
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal object MealV3Samples {
    const val a = "DEAD0000-0000-4000-8000-000000000001"
    const val b = "aaaa0000-0000-4000-8000-000000000002"
    const val c = "bbba0000-0000-4000-8000-000000000003"
    const val d = "cccc0000-0000-4000-8000-000000000004"
    const val day = "2032-02-29"
    const val later = "2032-03-01"

    fun jpeg(size: Int): String {
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val bars = ByteArrayOutputStream()
        try {
            image.eraseColor(Color.BLACK)
            Canvas(image).drawRect(32f, 0f, 64f, 64f, Paint().apply { color = Color.WHITE })
            check(image.compress(Bitmap.CompressFormat.JPEG, 75, bars))
        } finally { image.recycle() }
        val out = ByteArrayOutputStream(size)
        DataOutputStream(out).use {
            it.write(bars.toByteArray(), 0, bars.size() - 2)
            var left = size - bars.size()
            require(left >= 4)
            while (left > 0) {
                val n = if (left > 65537) minOf(65537, left - 4) else left
                it.writeShort(0xfffe)
                it.writeShort(n - 2)
                it.write(ByteArray(n - 4))
                left -= n
            }
            it.writeShort(0xffd9)
        }
        check(out.size() == size)
        return Base64.getEncoder().encodeToString(out.toByteArray())
    }

    fun meal(photo: String, date: String = day) = JSONObject()
        .put("date", date).put("title", "합성 자료").put("confirmed", photo.isNotEmpty())
        .put("note", "한글🍚").put("photo", photo)
        .put("items", JSONArray("""[
            {"name":"밥","grams":128.125,"kcal_per_100g":130.75,"source":"사용자"},
            {"name":"국","grams":30.5,"kcal_per_100g":16.0,"source":"분석"}
        ]""")).put("extension", JSONArray("[null,false,1,{\"v\":2}]"))

    fun fixture(context: Context, version: Int, size: Int = 4096, large: Boolean = false, paired: Boolean = true): MealV3Trial {
        val trial = MealV3Trial(context, large)
        check(version in 1..2)
        val helper = object : SQLiteOpenHelper(context, trial.current.path, version, MealV3Trial.options) {
            override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)
            override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Fresh fixture only")
            override fun onCreate(db: SQLiteDatabase) {
                val suffix = if (version == 1) "" else ", day TEXT"
                db.execSQL("CREATE TABLE meals (id TEXT PRIMARY KEY, version INTEGER NOT NULL DEFAULT 0, " +
                    "payload TEXT, dirty INTEGER NOT NULL DEFAULT 1, analysis_id TEXT NOT NULL$suffix)")
                db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
                if (version == 2) db.execSQL("CREATE INDEX meals_day ON meals(day)")
                if (paired) db.execSQL("INSERT INTO meta VALUES ('cursor','12'),('server_id','synthetic')")
                db.execSQL("INSERT INTO meta VALUES ('unknown','유지')")
                fun row(rowid: Int, id: String, pc: Int, dirty: Int, body: JSONObject?) {
                    val dayArg = if (version == 1) "" else ",?"
                    val args = mutableListOf<Any?>(rowid, id, pc, body?.toString(), dirty, id.replace("-8000-", "-8001-"))
                    if (version == 2) args.add(body?.getString("date"))
                    db.execSQL("INSERT INTO meals(rowid,id,version,payload,dirty,analysis_id" +
                        (if (version == 2) ",day" else "") + ") VALUES(?,?,?,?,?,?$dayArg)", args.toTypedArray())
                }
                row(19, a, 10, 0, meal(jpeg(size)))
                row(3, b, 0, 1, meal(""))
                row(11, c, 2, 1, null)
                row(42, d, 4, 7, meal(jpeg(4101), later))
            }
        }
        helper.withTrialDatabase { check(it.version == version) }
        return trial
    }

    fun modify(trial: MealV3Trial, block: (SQLiteDatabase) -> Unit) {
        SQLiteDatabase.openDatabase(trial.current, MealV3Trial.options).use {
            it.setForeignKeyConstraintsEnabled(true)
            block(it)
        }
    }
}

class MealStorageV3Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private class Injected : RuntimeException()
    private fun MealV3Trial.stop(point: Point) {
        fault = { if (it == point) throw Injected() }
        assertThrows(Injected::class.java) { open() }
        assertThrows(IllegalStateException::class.java) { open() }
        fault = {}
    }

    private fun assertVersion(file: File, version: Int) {
        MealV3Trial.readOnly(file).use {
            assertEquals(version, it.version)
            MealV3Rows.structure(it, version)
        }
    }

    @Test fun malformedJsonTokensBlockBothLegacyVersionsBeforeCopying() = with(MealV3Samples) {
        val valid = meal("").put("note", "placeholder").toString()
        val malformed = mapOf(
            "keyword" to valid.replace("\"confirmed\":false", "\"confirmed\":TRUE"),
            "line-feed" to valid.replace("placeholder", "a\nb"),
            "escape" to valid.replace("placeholder", "a\\qb"),
        )
        val failures = mutableListOf<String>()
        for (version in 1..2) for ((kind, payload) in malformed) {
            check(payload != valid)
            val trial = fixture(context, version)
            modify(trial) { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(payload, b)) }
            val original = trial.current.readBytes()
            val failure = runCatching { trial.open() }.exceptionOrNull()
            val unchanged = original.contentEquals(trial.current.readBytes())
            if (failure !is IllegalArgumentException || !unchanged || trial.before.exists()) {
                failures += "v$version $kind rejected=${failure != null} unchanged=$unchanged copied=${trial.before.exists()}"
            } else {
                assertVersion(trial.current, version)
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test fun validJsonEscapesAndKeywordTextSurviveReopen() = with(MealV3Samples) {
        val trial = fixture(context, 1)
        val note = "TRUE false Null\n\t\b\r\u000c\"/\\q 한글"
        val payload = meal("").put("note", note).toString().replace("한글", "\\uD55C\\uAE00")
        modify(trial) { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(payload, b)) }
        trial.open()
        trial.open { db -> assertEquals(note, MealV3Rows.parent(db, b).getString("note")) }
    }

    @Test fun damagedFilesSurviveBothWritableAndReadOnlyProbes() = with(MealV3Samples) {
        val bytes = ByteArray(4096) { 0x42 }
        val failures = mutableListOf<String>()
        for (readOnly in listOf(false, true)) {
            val trial = MealV3Trial(context)
            trial.current.writeBytes(bytes)
            assertThrows(Exception::class.java) {
                if (readOnly) assertVersion(trial.current, 2)
                else modify(trial) { it.version }
            }
            if (!trial.current.isFile || !bytes.contentEquals(trial.current.readBytes())) {
                failures += "readOnly=$readOnly exists=${trial.current.isFile}"
            }
        }
        assertTrue(failures.toString(), failures.isEmpty())
    }

    @Test fun freshInstallAndV3ReopenDoNotCreateOriginals() {
        val trial = MealV3Trial(context)
        trial.open { db ->
            assertEquals(3, db.version)
            assertFalse(db.rawQuery("SELECT id FROM meals", null).use { it.moveToFirst() })
            assertFalse(db.rawQuery("SELECT key FROM meta", null).use { it.moveToFirst() })
            assertFalse(db.rawQuery("SELECT meal_id FROM meal_photos", null).use { it.moveToFirst() })
        }
        MealV3Trial.restart(context, trial.dir.name).open { db -> MealV3Rows.verify(db, 3, false) }
        assertFalse(trial.before.exists())
    }

    @Test fun boundaryAndWindowSizedValuesStayWithTheirOwnerAcrossReopen() = with(MealV3Samples) {
        for (version in 1..2) for (size in listOf(600_000, 1_600_000)) {
            val oversize = size > 600_000
            val trial = fixture(context, version, size, large = oversize, paired = version == 1)
            val original = trial.current.readBytes()
            val expected = jpeg(size)
            if (oversize) {
                MealV3Trial.readOnly(trial.current).use { db ->
                    val cursor = db.rawQuery("SELECT payload FROM meals WHERE id=?", arrayOf(a)) as SQLiteCursor
                    cursor.use {
                        it.window = CursorWindow("meal-control", 2L * 1024 * 1024)
                        assertThrows(SQLiteBlobTooBigException::class.java) { it.moveToFirst(); it.getString(0) }
                    }
                }
            }
            val baseline = SystemClock.elapsedRealtime()
            assertVersion(trial.current, version)
            val baselineMs = SystemClock.elapsedRealtime() - baseline
            repeat(2) { pass ->
                val start = SystemClock.elapsedRealtime()
                val runtime = Runtime.getRuntime()
                var peakHeap = 0L
                var peakBytes = 0L
                trial.fault = {
                    peakHeap = maxOf(peakHeap, runtime.totalMemory() - runtime.freeMemory())
                    peakBytes = maxOf(peakBytes, trial.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
                }
                trial.open { db ->
                    Log.i("MealTrial", "v=$version jpeg=$size pass=$pass baselineMs=$baselineMs " +
                        "openMs=${SystemClock.elapsedRealtime() - start} heap=$peakHeap extra=${peakBytes - original.size}")
                    MealV3Rows.checkPhoto(expected, requireNotNull(MealV3Rows.photo(db, a)))
                    assertNull(MealV3Rows.photo(db, b))
                    assertNull(MealV3Rows.photo(db, c))
                    val payload = MealPayload.join(MealV3Rows.parent(db, a), MealV3Rows.photo(db, a))
                    MealV3Rows.compare(meal(expected), requireNotNull(payload))
                    MealV3Trial.readOnly(trial.before).use { old ->
                        MealV3Rows.verify(db, 3, oversize, old)
                    }
                    assertEquals(2L, db.compileStatement("SELECT count(*) FROM meal_photos").use { it.simpleQueryForLong() })
                }
                assertTrue(trial.before.readBytes().contentEquals(original))
            }
        }
    }

    @Test fun rollbackAtEachWriteBoundaryRetainsSnapshotForExplicitRetry() = with(MealV3Samples) {
        val mode = InstrumentationRegistry.getArguments().getString("mealTrial")
        if (mode != null) return@with processDeath(mode)
        for (version in 1..2) {
            val points = listOfNotNull(if (version == 1) Point.DAY_COLUMN else null, Point.PHOTO_INSERT,
                Point.LAST_UPDATE, Point.BEFORE_COMMIT)
            for (point in points) {
                val trial = fixture(context, version)
                val original = trial.current.readBytes()
                trial.stop(point)
                assertVersion(trial.current, version)
                assertTrue(original.contentEquals(trial.before.readBytes()))
                val restarted = MealV3Trial.restart(context, trial.dir.name)
                assertThrows(IllegalStateException::class.java) { restarted.open() }
                restarted.open(retry = true)
                assertVersion(trial.current, 3)
                assertTrue(original.contentEquals(trial.before.readBytes()))
                assertEquals(Recovery.VERIFIED_OLD_COPY, restarted.rehearse(true))
                assertVersion(trial.current, 3)
            }
        }
    }

    // Two explicit invocations on the disposable APK. A normal connected run never kills the runner.
    private fun processDeath(mode: String) {
        check(context.packageName == "org.isoron.uhabits.quality")
        val (action, legacy, phase) = mode.split(':')
        val version = legacy.toInt()
        val point = Point.valueOf(phase)
        require(version in 1..2 && (point != Point.DAY_COLUMN || version == 1))
        val receipt = File(context.noBackupFilesDir, "meal-stop-$version-$point")
        if (action == "stop") {
            val trial = MealV3Samples.fixture(context, version, 600_000)
            trial.fault = {
                if (it == point) {
                    check(receipt.createNewFile())
                    receipt.outputStream().use { out ->
                        out.write("${trial.dir.name}:${Process.myPid()}".toByteArray())
                        out.fd.sync()
                    }
                    Process.killProcess(Process.myPid())
                }
            }
            trial.open()
            error("Expected process death")
        }
        require(action == "resume")
        val (name, pid) = receipt.readText().split(':')
        check(pid.toInt() != Process.myPid())
        val trial = MealV3Trial.restart(context, name)
        assertThrows(IllegalStateException::class.java) { trial.open() }
        val committed = point == Point.COMMITTED || point == Point.REOPENED
        var inserts = 0
        trial.fault = { if (it == Point.PHOTO_INSERT) inserts++ }
        trial.open(retry = true) { db ->
            assertEquals(if (committed) 0 else 2, inserts)
            assertVersion(trial.before, version)
            MealV3Rows.checkPhoto(MealV3Samples.jpeg(600_000), requireNotNull(MealV3Rows.photo(db, MealV3Samples.a)))
        }
        assertEquals(Recovery.VERIFIED_OLD_COPY, trial.rehearse(true))
        check(receipt.delete())
    }

    @Test fun interruptedCommitRechecksOriginalWithoutSplittingAgain() = with(MealV3Samples) {
        val trial = fixture(context, 1)
        trial.stop(Point.COMMITTED)
        assertVersion(trial.current, 3)
        trial.fault = { check(it != Point.PHOTO_INSERT) }
        trial.open(retry = true) { db -> MealV3Rows.checkPhoto(jpeg(4096), requireNotNull(MealV3Rows.photo(db, a))) }
        val changed = fixture(context, 2)
        changed.stop(Point.COMMITTED)
        modify(changed) { it.execSQL("UPDATE meal_photos SET photo=? WHERE meal_id=?", arrayOf(jpeg(4097), a)) }
        assertThrows(IllegalStateException::class.java) { changed.open(retry = true) }
        assertVersion(changed.before, 2)
        val missing = fixture(context, 1)
        missing.stop(Point.COMMITTED)
        check(missing.before.renameTo(File(missing.dir, "unavailable.db")))
        check(File(missing.dir, "previous").renameTo(File(missing.dir, "unavailable-marker")))
        assertThrows(IllegalStateException::class.java) { missing.open(retry = true) }
        assertVersion(missing.current, 3)
    }

    @Test fun swappedPhotosOrChangedSyncPositionBlockTheFirstVerifiedReopen() = with(MealV3Samples) {
        val changes = listOf<(SQLiteDatabase) -> Unit>(
            { db ->
                // The counts are unchanged and both JPEGs still decode.
                val first = requireNotNull(MealV3Rows.photo(db, a))
                val other = requireNotNull(MealV3Rows.photo(db, d))
                db.execSQL("UPDATE meal_photos SET photo=? WHERE meal_id=?", arrayOf(other, a))
                db.execSQL("UPDATE meal_photos SET photo=? WHERE meal_id=?", arrayOf(first, d))
            },
            { it.execSQL("UPDATE meals SET rowid=100 WHERE id=?", arrayOf(a)) },
            { it.execSQL("UPDATE meals SET dirty=1 WHERE id=?", arrayOf(d)) },
            { it.execSQL("UPDATE meals SET version=3 WHERE id=?", arrayOf(c)) },
            { it.execSQL("UPDATE meals SET analysis_id=? WHERE id=?", arrayOf(a, b)) },
            { it.execSQL("UPDATE meta SET value='13' WHERE key='cursor'") },
            { it.execSQL("DELETE FROM meta WHERE key='server_id'") },
            { it.execSQL("DELETE FROM meta WHERE key='unknown'") },
        )
        for (change in changes) {
            val trial = fixture(context, 2)
            val original = trial.current.readBytes()
            trial.stop(Point.COMMITTED)
            modify(trial, change)
            val failed = trial.current.readBytes()
            assertThrows(IllegalStateException::class.java) { trial.open(retry = true) }
            assertTrue(original.contentEquals(trial.before.readBytes()))
            assertTrue(failed.contentEquals(trial.current.readBytes()))
        }
    }

    @Test fun unverifiedCopyCannotBeReplacedByRetryOrUsedForRecovery() = with(MealV3Samples) {
        val trial = fixture(context, 2)
        trial.stop(Point.COMMITTED)
        val snapshot = trial.before.readBytes()
        trial.before.appendBytes(byteArrayOf(1))
        val damaged = trial.before.readBytes()
        val current = trial.current.readBytes()
        assertThrows(IllegalStateException::class.java) { trial.open(retry = true) }
        assertEquals(Recovery.CHECK_CURRENT_COPY, trial.rehearse(true))
        assertTrue(damaged.contentEquals(trial.before.readBytes()))
        assertFalse(snapshot.contentEquals(damaged))
        assertTrue(current.contentEquals(trial.current.readBytes()))
    }

    @Test fun recoveryPeriodRequiresRehearsalApprovalAndNoOutstandingFailure() = with(MealV3Samples) {
        val trial = fixture(context, 1)
        trial.open()
        assertThrows(IllegalStateException::class.java) { trial.retireOriginal(true, false) }
        trial.stop(Point.REOPENED)
        val saved = trial.before.readBytes()
        assertEquals(Recovery.REVIEW_CHANGES, trial.rehearse(false))
        assertThrows(IllegalStateException::class.java) { trial.retireOriginal(true, false) }
        assertEquals(Recovery.VERIFIED_OLD_COPY, trial.rehearse(true))
        assertThrows(IllegalStateException::class.java) { trial.retireOriginal(true, false) }
        trial.open(retry = true)
        assertThrows(IllegalStateException::class.java) { trial.retireOriginal(false, false) }
        assertThrows(IllegalStateException::class.java) { trial.retireOriginal(true, true) }
        assertTrue(saved.contentEquals(trial.before.readBytes()))
        trial.retireOriginal(approved = true, unresolved = false)
        assertFalse(trial.before.exists())
        trial.stop(Point.REOPENED)
        val latest = trial.current.readBytes()
        assertEquals(Recovery.CHECK_CURRENT_COPY, trial.rehearse(false))
        assertTrue(latest.contentEquals(trial.current.readBytes()))
        assertThrows(IllegalStateException::class.java) { trial.open() }
        assertFalse(trial.before.exists())
    }

    private fun changeFixture(db: SQLiteDatabase, sync: Boolean) = with(MealV3Samples) {
        if (sync) {
            db.execSQL("UPDATE meals SET version=33,dirty=0 WHERE id=?", arrayOf(b))
            db.execSQL("UPDATE meta SET value='33' WHERE key='cursor'")
            assertEquals(1L, db.compileStatement(
                "SELECT count(*) FROM meals WHERE id=? AND version=33 AND dirty=0 AND " +
                    "(SELECT value FROM meta WHERE key='cursor')='33'"
            ).use { it.bindString(1, b); it.simpleQueryForLong() })
        } else {
            db.execSQL("UPDATE meals SET payload=?,dirty=1 WHERE id=?",
                arrayOf(meal("").put("title", "새 편집").toString(), a))
            assertEquals("새 편집", MealV3Rows.parent(db, a).getString("title"))
        }
    }

    @Test fun approvedRetirementBeforeEditOrSyncLeavesOnlyTheChangedCopy() = with(MealV3Samples) {
        for (sync in listOf(false, true)) {
            val trial = fixture(context, 2)
            trial.open()
            assertEquals(Recovery.VERIFIED_OLD_COPY, trial.rehearse(true))
            trial.open(retry = true)
            trial.retireOriginal(approved = true, unresolved = false)
            assertFalse(trial.before.exists())

            val restarted = MealV3Trial.restart(context, trial.dir.name)
            restarted.open { db -> changeFixture(db, sync) }
            val edited = restarted.current.readBytes()
            restarted.stop(Point.REOPENED)
            assertEquals(Recovery.CHECK_CURRENT_COPY, restarted.rehearse(false))
            assertNull(restarted.differences)
            assertTrue(edited.contentEquals(restarted.current.readBytes()))
            assertFalse(restarted.before.exists())
            assertThrows(IllegalStateException::class.java) { restarted.open() }
        }
    }

    @Test fun failuresAfterEditOrSyncPreserveBothVersionsAndIdentifyChanges() = with(MealV3Samples) {
        for (sync in listOf(false, true)) {
            val trial = fixture(context, 2)
            trial.open { db -> changeFixture(db, sync) }
            val saved = trial.before.readBytes()
            trial.stop(Point.REOPENED)
            val edited = trial.current.readBytes()
            assertEquals(Recovery.REVIEW_CHANGES, trial.rehearse(true))
            assertEquals(setOf(if (sync) b else a), trial.differences?.ids)
            assertEquals(if (sync) setOf("cursor") else emptySet<String>(), trial.differences?.metaKeys)
            assertTrue(saved.contentEquals(trial.before.readBytes()))
            val retained = File(trial.dir, "retained.db")
            check(trial.before.renameTo(retained))
            assertEquals(Recovery.CHECK_CURRENT_COPY, trial.rehearse(false))
            assertNull(trial.differences)
            assertTrue(saved.contentEquals(retained.readBytes()))
            assertTrue(edited.contentEquals(trial.current.readBytes()))
            assertThrows(IllegalStateException::class.java) { trial.open(retry = true) }
        }
    }

    @Test fun invalidRowsAndSchemaMismatchHoldTheEntireDatabase() = with(MealV3Samples) {
        val mutations = listOf<(SQLiteDatabase) -> Unit>(
            { it.execSQL("UPDATE meals SET payload='{' WHERE id=?", arrayOf(b)) },
            { it.execSQL("UPDATE meals SET payload=payload||' trailing' WHERE id=?", arrayOf(b)) },
            { it.execSQL("UPDATE meals SET day='2032-02-28' WHERE id=?", arrayOf(a)) },
            { it.execSQL("UPDATE meals SET day='2032-02-28' WHERE id=?", arrayOf(c)) },
            { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(meal("", "2031-02-29").toString(), b)) },
            { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(meal("").put("photo", JSONObject.NULL).toString(), b)) },
            { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(meal("").apply { remove("photo") }.toString(), b)) },
            { it.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(meal("").put("photo", 123).toString(), b)) },
            { it.execSQL("UPDATE meals SET id=NULL WHERE id=?", arrayOf(b)) },
            { it.execSQL("UPDATE meals SET analysis_id='' WHERE id=?", arrayOf(b)) },
            { it.execSQL("PRAGMA user_version=1") },
            { it.execSQL("DROP INDEX meals_day") },
            { it.execSQL("CREATE TABLE meal_photos(foo)") },
        ) + listOf("grams", "kcal_per_100g").map { key -> { db: SQLiteDatabase ->
            val bad = meal("")
            bad.getJSONArray("items").getJSONObject(0).put(key, "100")
            db.execSQL("UPDATE meals SET payload=? WHERE id=?", arrayOf(bad.toString(), b))
        } }
        for (change in mutations) {
            val trial = fixture(context, 2)
            modify(trial, change)
            val original = trial.current.readBytes()
            assertThrows(Exception::class.java) { trial.open() }
            assertTrue(original.contentEquals(trial.current.readBytes()))
            assertFalse(trial.before.exists())
        }
    }

    @Test fun sqliteFullDuringBackfillOrPhotoInsertKeepsBothLegacyFilesForRetry() = with(MealV3Samples) {
        for (version in 1..2) {
            val trial = fixture(context, version, 600_000)
            val saved = trial.current.readBytes()
            trial.extraPages = 8
            assertThrows(Exception::class.java) { trial.open() }
            if (version == 1) assertTrue(trial.fullAt in setOf("day", "photo"))
            else assertEquals("photo", trial.fullAt)
            Log.i("MealTrial", "v=$version SQLITE_FULL at ${trial.fullAt}")
            assertVersion(trial.current, version)
            assertTrue(saved.contentEquals(trial.before.readBytes()))
            MealV3Trial.restart(context, trial.dir.name).open(retry = true)
            assertVersion(trial.current, 3)
            assertTrue(saved.contentEquals(trial.before.readBytes()))
        }
    }

    @Test fun rejectedPhotoSpaceAndUnsettledJournalBlockBeforeUpgrade() = with(MealV3Samples) {
        for (version in 1..2) {
            for (size in listOf(600_001, 1_600_000)) {
                val trial = fixture(context, version, size)
                val raw = trial.current.readBytes()
                assertThrows(IllegalArgumentException::class.java) { trial.open() }
                assertTrue(raw.contentEquals(trial.current.readBytes()))
                assertFalse(trial.before.exists())
            }
            val full = fixture(context, version)
            full.available = { 0L }
            assertThrows(IllegalStateException::class.java) { full.open() }
            assertVersion(full.current, version)
            assertFalse(full.before.exists())
            for (suffix in listOf("-wal", "-shm", "-journal")) {
                val trial = fixture(context, version)
                val raw = trial.current.readBytes()
                File(trial.current.path + suffix).writeText("pending")
                assertThrows(IllegalStateException::class.java) { trial.open() }
                assertTrue(raw.contentEquals(trial.current.readBytes()))
                assertFalse(trial.before.exists())
            }
        }
    }

    @Test fun bothEncodedAndDecodedEqualityAreRequired() {
        val text = MealV3Samples.jpeg(4096)
        val raw = Base64.getDecoder().decode(text)
        assertThrows(IllegalStateException::class.java) { MealV3Rows.checkPhoto(text, text.trimEnd('=')) }
        raw[500] = (raw[500].toInt() xor 1).toByte()
        assertThrows(IllegalStateException::class.java) { MealV3Rows.checkPhoto(text, Base64.getEncoder().encodeToString(raw)) }
    }
}
