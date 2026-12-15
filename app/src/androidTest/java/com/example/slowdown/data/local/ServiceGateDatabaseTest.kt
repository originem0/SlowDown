package com.sharonZ.slowdown.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sharonZ.slowdown.data.local.entity.UsageRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServiceGateDatabaseTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun v7DatabaseMigratesWithoutLosingUsageRecords() {
        val name = "migration-v7-test.db"
        context.deleteDatabase(name)
        createVersion7Database(name)

        val database = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_7_8)
            .build()

        val migratedRecord = kotlinx.coroutines.runBlocking {
            database.usageRecordDao().getRecord("example.app", "2026-12-13")
        }
        val gateTableExists = database.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type='table' AND name='service_gate_states'")
            .use { it.moveToFirst() }

        assertEquals(8, database.openHelper.readableDatabase.version)
        assertEquals(UsageRecord("example.app", "2026-12-13", 17, 1234), migratedRecord)
        assertTrue(gateTableExists)

        database.close()
        context.deleteDatabase(name)
    }

    @Test
    fun cooldownAndDailyClaimsPersistAcrossDatabaseReopen() {
        val name = "service-gates-test.db"
        context.deleteDatabase(name)
        var database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        var gates = database.serviceGateDao()

        kotlinx.coroutines.runBlocking {
            assertTrue(gates.tryAcquireCooldown("cooldown:example.app", 1_000_000L, 60_000L))
            assertTrue(gates.claimOncePerDate("strict-notification:example.app", "2026-12-13"))
        }
        database.close()

        database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        gates = database.serviceGateDao()
        kotlinx.coroutines.runBlocking {
            assertFalse(gates.tryAcquireCooldown("cooldown:example.app", 1_030_000L, 60_000L))
            assertTrue(gates.tryAcquireCooldown("cooldown:example.app", 1_060_000L, 60_000L))
            assertFalse(gates.claimOncePerDate("strict-notification:example.app", "2026-12-13"))
            assertTrue(gates.claimOncePerDate("strict-notification:example.app", "2026-12-14"))
        }

        database.close()
        context.deleteDatabase(name)
    }

    @Test
    fun concurrentCooldownClaimsHaveOnlyOneWinner() {
        runBlocking {
            val name = "service-gates-concurrency-test.db"
            context.deleteDatabase(name)
            val database = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
            val gates = database.serviceGateDao()

            val results = coroutineScope {
                val start = kotlinx.coroutines.CompletableDeferred<Unit>()
                val claims = List(16) {
                    async(Dispatchers.IO) {
                        start.await()
                        gates.tryAcquireCooldown("cooldown:example.app", 1_000_000L, 60_000L)
                    }
                }
                start.complete(Unit)
                claims.awaitAll()
            }

            assertEquals(1, results.count { it })
            database.close()
            context.deleteDatabase(name)
        }
    }

    private fun createVersion7Database(name: String) {
        val database = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        database.execSQL(
            """CREATE TABLE intervention_records (
                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                packageName TEXT NOT NULL, appName TEXT NOT NULL, timestamp INTEGER NOT NULL,
                interventionType TEXT NOT NULL, userChoice TEXT NOT NULL,
                countdownDuration INTEGER NOT NULL, actualWaitTime INTEGER NOT NULL
            )""".trimIndent()
        )
        database.execSQL(
            """CREATE TABLE monitored_apps (
                packageName TEXT NOT NULL PRIMARY KEY, appName TEXT NOT NULL,
                interventionType TEXT NOT NULL, countdownSeconds INTEGER NOT NULL,
                redirectPackage TEXT, isEnabled INTEGER NOT NULL,
                dailyLimitMinutes INTEGER, limitMode TEXT NOT NULL,
                isVideoApp INTEGER NOT NULL, cooldownMinutes INTEGER
            )""".trimIndent()
        )
        database.execSQL(
            """CREATE TABLE usage_records (
                packageName TEXT NOT NULL, date TEXT NOT NULL, usageMinutes INTEGER NOT NULL,
                lastUpdated INTEGER NOT NULL, PRIMARY KEY(packageName, date)
            )""".trimIndent()
        )
        database.execSQL(
            "CREATE INDEX index_intervention_records_timestamp ON intervention_records(timestamp)"
        )
        database.execSQL(
            """CREATE INDEX index_intervention_records_packageName_timestamp
                ON intervention_records(packageName, timestamp)""".trimIndent()
        )
        database.execSQL(
            "INSERT INTO usage_records VALUES('example.app', '2026-12-13', 17, 1234)"
        )
        database.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        database.execSQL(
            "INSERT INTO room_master_table VALUES(42, 'c0365dfcf42a85a3bbe0cedcd7ba747c')"
        )
        database.version = 7
        database.close()
    }
}
