package com.sharonZ.slowdown.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.sharonZ.slowdown.data.local.entity.UsageRecord
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageRecordDao {

    @Query("SELECT * FROM usage_records WHERE packageName = :packageName AND date = :date")
    suspend fun getRecord(packageName: String, date: String): UsageRecord?

    /**
     * 批量查询多个日期的使用记录（优化N+1查询）
     * @param dates 日期列表（格式：yyyy-MM-dd）
     * @return 所有匹配的记录
     */
    @Query("SELECT * FROM usage_records WHERE date IN (:dates)")
    suspend fun getRecordsByDates(dates: List<String>): List<UsageRecord>

    /**
     * 只允许较新的 UsageStats 快照覆盖旧快照。
     * 同步任务可能重叠，普通 REPLACE 会让旧查询结果倒写回数据库。
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfMissing(record: UsageRecord)

    @Query("""
        UPDATE usage_records
        SET usageMinutes = :usageMinutes, lastUpdated = :lastUpdated
        WHERE packageName = :packageName AND date = :date AND lastUpdated < :lastUpdated
    """)
    suspend fun updateIfNewer(
        packageName: String,
        date: String,
        usageMinutes: Int,
        lastUpdated: Long
    ): Int

    @androidx.room.Transaction
    suspend fun upsertIfNewer(record: UsageRecord) {
        insertIfMissing(record)
        updateIfNewer(record.packageName, record.date, record.usageMinutes, record.lastUpdated)
    }

    @Query("""
        SELECT * FROM usage_records
        WHERE packageName = :packageName AND date BETWEEN :startDate AND :endDate
        ORDER BY date DESC
    """)
    fun getRecentRecords(packageName: String, startDate: String, endDate: String): Flow<List<UsageRecord>>

    @Query("SELECT * FROM usage_records WHERE date = :date")
    fun getTodayRecords(date: String): Flow<List<UsageRecord>>

    @Query("SELECT COALESCE(SUM(usageMinutes), 0) FROM usage_records WHERE date = :date")
    suspend fun getTotalUsageForDate(date: String): Int

    // 数据清理：删除指定日期之前的记录
    @Query("DELETE FROM usage_records WHERE date < :beforeDate")
    suspend fun deleteRecordsBefore(beforeDate: String): Int
}
