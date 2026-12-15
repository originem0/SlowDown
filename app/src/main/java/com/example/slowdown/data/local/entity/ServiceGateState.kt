package com.sharonZ.slowdown.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Persistent cooldown and once-per-day claims survive service process recreation. */
@Entity(tableName = "service_gate_states")
data class ServiceGateState(
    @PrimaryKey val gateKey: String,
    val lastFiredAt: Long = 0,
    val stateDate: String? = null
)
