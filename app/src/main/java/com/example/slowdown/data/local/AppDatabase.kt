package com.sharonZ.slowdown.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sharonZ.slowdown.data.local.dao.InterventionDao
import com.sharonZ.slowdown.data.local.dao.MonitoredAppDao
import com.sharonZ.slowdown.data.local.dao.UsageRecordDao
import com.sharonZ.slowdown.data.local.dao.MaintenanceDao
import com.sharonZ.slowdown.data.local.dao.ServiceGateDao
import com.sharonZ.slowdown.data.local.entity.InterventionRecord
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.data.local.entity.UsageRecord
import com.sharonZ.slowdown.data.local.entity.ServiceGateState

@Database(
    entities = [InterventionRecord::class, MonitoredApp::class, UsageRecord::class, ServiceGateState::class],
    version = 8,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun interventionDao(): InterventionDao
    abstract fun monitoredAppDao(): MonitoredAppDao
    abstract fun usageRecordDao(): UsageRecordDao

    abstract fun maintenanceDao(): MaintenanceDao

    abstract fun serviceGateDao(): ServiceGateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        // 从版本1迁移到版本2：添加 usage_records 表和 monitored_apps 新字段
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 创建 usage_records 表
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS usage_records (
                        packageName TEXT NOT NULL,
                        date TEXT NOT NULL,
                        usageMinutes INTEGER NOT NULL DEFAULT 0,
                        lastUpdated INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(packageName, date)
                    )
                """.trimIndent())

                // 添加 dailyLimitMinutes 字段到 monitored_apps
                db.execSQL("""
                    ALTER TABLE monitored_apps ADD COLUMN dailyLimitMinutes INTEGER DEFAULT NULL
                """.trimIndent())

                // 添加 limitMode 字段到 monitored_apps
                db.execSQL("""
                    ALTER TABLE monitored_apps ADD COLUMN limitMode TEXT NOT NULL DEFAULT 'soft'
                """.trimIndent())
            }
        }

        // 从版本2迁移到版本3：添加 isVideoApp 字段（短视频模式）
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 添加 isVideoApp 字段到 monitored_apps，默认值为 false (0)
                db.execSQL("""
                    ALTER TABLE monitored_apps ADD COLUMN isVideoApp INTEGER NOT NULL DEFAULT 0
                """.trimIndent())
            }
        }

        // 从版本3迁移到版本4：添加 cooldownMinutes 字段（单独冷却时间）
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 添加 cooldownMinutes 字段到 monitored_apps，null = 使用全局设置
                db.execSQL("""
                    ALTER TABLE monitored_apps ADD COLUMN cooldownMinutes INTEGER DEFAULT NULL
                """.trimIndent())
            }
        }

        // 从版本4迁移到版本5：添加性能优化索引
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 为 intervention_records 表添加索引，优化时间范围查询性能
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS idx_intervention_timestamp
                    ON intervention_records(timestamp)
                """.trimIndent())

                // 为 intervention_records 表添加复合索引，优化按应用查询性能
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS idx_intervention_package_time
                    ON intervention_records(packageName, timestamp)
                """.trimIndent())
            }
        }

        // 从版本5迁移到版本6：修复索引缺失问题（幂等操作）
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 确保索引存在（IF NOT EXISTS 保证幂等性）
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS idx_intervention_timestamp
                    ON intervention_records(timestamp)
                """.trimIndent())

                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS idx_intervention_package_time
                    ON intervention_records(packageName, timestamp)
                """.trimIndent())
            }
        }

        // 从版本6迁移到版本7：索引改为实体声明（Bug #10）。
        // 老用户的迁移建索引用的是自定义名（idx_*），实体声明后 Room 期望默认命名
        // （index_<table>_<columns>）——这里把旧名索引替换为 Room 命名，
        // 使升级用户与全新安装的 schema 完全一致，未来迁移校验不会因索引名不一致而崩溃。
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP INDEX IF EXISTS idx_intervention_timestamp")
                db.execSQL("DROP INDEX IF EXISTS idx_intervention_package_time")
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS index_intervention_records_timestamp
                    ON intervention_records(timestamp)
                """.trimIndent())
                db.execSQL("""
                    CREATE INDEX IF NOT EXISTS index_intervention_records_packageName_timestamp
                    ON intervention_records(packageName, timestamp)
                """.trimIndent())
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS service_gate_states (
                        gateKey TEXT NOT NULL,
                        lastFiredAt INTEGER NOT NULL,
                        stateDate TEXT,
                        PRIMARY KEY(gateKey)
                    )
                """.trimIndent())
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "slowdown_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
