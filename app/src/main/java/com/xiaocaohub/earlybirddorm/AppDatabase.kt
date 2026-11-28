package com.xiaocaohub.earlybirddorm

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = 1,

    val alarmTime: String = "07:00",

    val alarmEnabled: Boolean = true,

    // 使用逗号分隔保存重复日期，例如 1,2,3,4,5
    val repeatDaysCsv: String = "1,2,3,4,5",

    // 使用逗号分隔保存已确认成员，例如 0,1
    val confirmedIdsCsv: String = "",

    val phase: String = "IDLE",

    val round: Int = 0,

    val statusMessage: String = "尚未开始测试。"
)

@Dao
interface AppSettingsDao {

    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettings(): AppSettingsEntity?
    
    @Query("SELECT * FROM app_settings WHERE id = 1 LIMIT 1")
    fun getSettingsFlow(): Flow<AppSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(settings: AppSettingsEntity)
}

@Database(
    entities = [
        AppSettingsEntity::class,
        UserEntity::class,
        DormEntity::class,
        DormMemberEntity::class,
        AlarmEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun settingsDao(): AppSettingsDao
    abstract fun userDao(): UserDao
    abstract fun dormDao(): DormDao
    abstract fun alarmDao(): AlarmDao

    companion object {
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alarms ADD COLUMN isPersonal INTEGER NOT NULL DEFAULT 0")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "early_bird_dorm.db"
                )
                    // v2 引入多表模型，旧数据为演示数据，直接重建；
                    // 上线后需要保留数据时再补正式 Migration 并开启 exportSchema
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build().also {
                        INSTANCE = it
                    }
            }
        }
    }
}
