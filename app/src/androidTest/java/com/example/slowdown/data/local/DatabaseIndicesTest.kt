package com.sharonZ.slowdown.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bug #10 设备端验证：全新安装（Room 直接建表，不走迁移）必须带上
 * 实体声明的性能索引。修复前索引只存在于迁移脚本里，新用户全表扫描。
 *
 * 运行：./gradlew connectedDebugAndroidTest（需要连接设备/模拟器）
 */
@RunWith(AndroidJUnit4::class)
class DatabaseIndicesTest {

    @Test
    fun freshDatabaseHasInterventionIndices() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()

        val names = mutableListOf<String>()
        db.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='intervention_records'")
            .use { cursor ->
                while (cursor.moveToNext()) names.add(cursor.getString(0))
            }
        db.close()

        assertTrue(
            "缺少 timestamp 索引，实际：$names",
            names.contains("index_intervention_records_timestamp")
        )
        assertTrue(
            "缺少 packageName+timestamp 复合索引，实际：$names",
            names.contains("index_intervention_records_packageName_timestamp")
        )
    }
}
