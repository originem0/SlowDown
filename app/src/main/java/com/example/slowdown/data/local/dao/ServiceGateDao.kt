package com.sharonZ.slowdown.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.sharonZ.slowdown.data.local.entity.ServiceGateState

@Dao
abstract class ServiceGateDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertIfMissing(state: ServiceGateState)

    @Query("""
        UPDATE service_gate_states
        SET lastFiredAt = :now
        WHERE gateKey = :key AND lastFiredAt <= :eligibleBefore
    """)
    protected abstract suspend fun acquireCooldown(key: String, now: Long, eligibleBefore: Long): Int

    @Query("""
        UPDATE service_gate_states
        SET stateDate = :date
        WHERE gateKey = :key AND (stateDate IS NULL OR stateDate != :date)
    """)
    protected abstract suspend fun claimDate(key: String, date: String): Int

    @Query("DELETE FROM service_gate_states")
    abstract suspend fun clearAll()

    @Query("""
        DELETE FROM service_gate_states
        WHERE gateKey IN (
            'cooldown:' || :packageName,
            'strict:' || :packageName,
            'strict-notification:' || :packageName
        )
    """)
    abstract suspend fun clearForPackage(packageName: String)

    @Transaction
    open suspend fun tryAcquireCooldown(key: String, now: Long, cooldownMs: Long): Boolean {
        insertIfMissing(ServiceGateState(key))
        return acquireCooldown(key, now, now - cooldownMs) > 0
    }

    @Transaction
    open suspend fun claimOncePerDate(key: String, date: String): Boolean {
        insertIfMissing(ServiceGateState(key))
        return claimDate(key, date) > 0
    }
}
