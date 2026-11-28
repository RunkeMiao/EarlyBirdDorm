
package com.xiaocaohub.earlybirddorm

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

// ============ 账号 ============

@Entity(tableName = "users")
data class UserEntity(
    // 本地生成 uuid；接入后端后替换为服务端用户 ID
    @PrimaryKey val id: String,
    // 登录账号（唯一）
    val username: String,
    val nickname: String,
    // SHA-256(用户名+密码) 十六进制。仅本地演示鉴权，接后端后由服务端校验
    val passwordHash: String,
    val createdAt: Long
)

// ============ 宿舍 ============

@Entity(tableName = "dorms")
data class DormEntity(
    @PrimaryKey val id: String,
    val name: String,
    // 6 位邀请码（去掉易混淆字符的 A-Z2-9 子集）
    val inviteCode: String,
    val ownerId: String,
    val createdAt: Long
)

@Entity(tableName = "dorm_members")
data class DormMemberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dormId: String,
    val userId: String,
    val nickname: String,
    val isOwner: Boolean = false,
    val joinedAt: Long
)

// ============ 闹钟 ============

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uuid: String = java.util.UUID.randomUUID().toString(),
    // "HH:mm"
    val time: String,
    // 重复日 CSV，周一=1 … 周日=7
    val repeatDaysCsv: String,
    val enabled: Boolean = true,
    // 备注，如「早八课」
    val label: String = "",
    // true=宿舍集体连坐闹钟（响铃需全员确认）；false=个人普通闹钟（响铃即停）
    val isGroupAlarm: Boolean = true,
    // 个人闹钟固定归属本机；仅宿舍共享闹钟参与远程快照同步。
    val isPersonal: Boolean = false,
    val createdAt: Long = 0
)

// ============ DAO ============

@Dao
interface UserDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(user: UserEntity)

    @Query("SELECT * FROM users WHERE username = :username LIMIT 1")
    suspend fun findByUsername(username: String): UserEntity?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): UserEntity?
}

@Dao
interface DormDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDorm(dorm: DormEntity)

    @Query("SELECT * FROM dorms WHERE inviteCode = :code LIMIT 1")
    suspend fun findByInviteCode(code: String): DormEntity?

    @Query("SELECT * FROM dorms WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): DormEntity?

    @Query("DELETE FROM dorms WHERE id = :id")
    suspend fun deleteDorm(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMember(member: DormMemberEntity)

    @Query("DELETE FROM dorm_members WHERE dormId = :dormId AND userId = :userId")
    suspend fun removeMember(dormId: String, userId: String)

    @Query("DELETE FROM dorm_members WHERE dormId = :dormId")
    suspend fun removeAllMembers(dormId: String)

    @Query("SELECT * FROM dorm_members WHERE dormId = :dormId ORDER BY joinedAt ASC")
    fun membersFlow(dormId: String): Flow<List<DormMemberEntity>>

    @Query("SELECT * FROM dorm_members WHERE dormId = :dormId ORDER BY joinedAt ASC")
    suspend fun listMembers(dormId: String): List<DormMemberEntity>

    @Query("SELECT * FROM dorm_members WHERE dormId = :dormId AND userId = :userId LIMIT 1")
    suspend fun findMembership(dormId: String, userId: String): DormMemberEntity?

    // 我加入的宿舍（取最早加入的一个）
    @Query(
        "SELECT d.* FROM dorms d INNER JOIN dorm_members m ON d.id = m.dormId " +
            "WHERE m.userId = :userId ORDER BY m.joinedAt ASC LIMIT 1"
    )
    fun myDormFlow(userId: String): Flow<DormEntity?>

    @Query(
        "SELECT d.* FROM dorms d INNER JOIN dorm_members m ON d.id = m.dormId " +
            "WHERE m.userId = :userId ORDER BY m.joinedAt ASC LIMIT 1"
    )
    suspend fun findMyDorm(userId: String): DormEntity?
}

@Dao
interface AlarmDao {
    @Insert
    suspend fun insert(alarm: AlarmEntity): Long

    @Query("SELECT * FROM alarms ORDER BY time ASC")
    fun alarmsFlow(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms ORDER BY time ASC")
    suspend fun list(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): AlarmEntity?

    @Query("SELECT * FROM alarms WHERE enabled = 1")
    suspend fun listEnabled(): List<AlarmEntity>

    @Query("UPDATE alarms SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query(
        "UPDATE alarms SET time = :time, repeatDaysCsv = :repeatDaysCsv, " +
            "label = :label, enabled = :enabled, isGroupAlarm = :isGroupAlarm WHERE id = :id"
    )
    suspend fun update(
        id: Long,
        time: String,
        repeatDaysCsv: String,
        label: String,
        enabled: Boolean,
        isGroupAlarm: Boolean
    )

    @Query("UPDATE alarms SET time = :time, repeatDaysCsv = :repeatDaysCsv, label = :label, enabled = :enabled, isGroupAlarm = :isGroupAlarm, isPersonal = :isPersonal WHERE id = :id")
    suspend fun updateWithScope(id: Long, time: String, repeatDaysCsv: String, label: String, enabled: Boolean, isGroupAlarm: Boolean, isPersonal: Boolean)

    @Query(
        "UPDATE alarms SET time = :time, repeatDaysCsv = :repeatDaysCsv, " +
            "label = :label, enabled = :enabled, isGroupAlarm = :isGroupAlarm WHERE uuid = :uuid"
    )
    suspend fun updateWithUuid(
        uuid: String,
        time: String,
        repeatDaysCsv: String,
        label: String,
        enabled: Boolean,
        isGroupAlarm: Boolean
    )

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun delete(id: Long)
}
