package com.sharonZ.slowdown.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 索引必须声明在实体上（Bug #10）：此前索引只在 MIGRATION_4_5 的裸 SQL 里创建，
 * 全新安装走 Room 建表、不执行迁移——新用户根本没有索引，统计查询全表扫描。
 * MIGRATION_6_7 负责把老用户的旧名索引（idx_*）对齐到 Room 默认命名。
 */
@Entity(
    tableName = "intervention_records",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["packageName", "timestamp"])
    ]
)
data class InterventionRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val packageName: String,
    val appName: String,
    val timestamp: Long,
    val interventionType: String,
    val userChoice: String,
    val countdownDuration: Int,
    val actualWaitTime: Int
)
