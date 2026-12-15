package com.sharonZ.slowdown.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/**
 * 跨表维护操作必须在同一个数据库事务中完成。
 */
@Dao
abstract class MaintenanceDao {

    @Query("DELETE FROM intervention_records WHERE timestamp < :beforeTimestamp")
    protected abstract suspend fun deleteInterventions(beforeTimestamp: Long): Int

    @Query("DELETE FROM usage_records WHERE date < :beforeDate")
    protected abstract suspend fun deleteUsage(beforeDate: String): Int

    @Transaction
    open suspend fun deleteBefore(beforeTimestamp: Long, beforeDate: String): Pair<Int, Int> {
        val interventions = deleteInterventions(beforeTimestamp)
        val usage = deleteUsage(beforeDate)
        return interventions to usage
    }
}
