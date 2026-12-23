package com.jarvis.assistant.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.jarvis.assistant.core.model.HistoryItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Entity(tableName = "history_entries")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: String,
    val userQuery: String,
    val assistantReply: String,
    val sourceTag: String?,
    val createdAtMs: Long,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history_entries ORDER BY createdAtMs DESC, id DESC")
    fun observeAll(): Flow<List<HistoryEntity>>

    @Insert
    suspend fun insert(entity: HistoryEntity)

    @Query("DELETE FROM history_entries")
    suspend fun clearAll()
}

@Database(
    entities = [HistoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var instance: JarvisDatabase? = null

        fun getInstance(context: Context): JarvisDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    JarvisDatabase::class.java,
                    "jarvis_history.db",
                ).build().also { instance = it }
            }
    }
}

interface HistoryRepository {
    fun observeHistory(): Flow<List<HistoryItem>>
    suspend fun addEntry(
        timestamp: String,
        userQuery: String,
        assistantReply: String,
        sourceTag: String?,
        createdAtMs: Long = System.currentTimeMillis(),
    )
    suspend fun clearAll()
}

class RoomHistoryRepository(
    private val dao: HistoryDao,
) : HistoryRepository {

    private val dayLabelFormat = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    override fun observeHistory(): Flow<List<HistoryItem>> =
        dao.observeAll().map { entities ->
            val today = LocalDate.now()
            entities.map { entity ->
                val date = Instant.ofEpochMilli(entity.createdAtMs)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                val dayGroup = when (date) {
                    today -> "TODAY"
                    today.minusDays(1) -> "YESTERDAY"
                    else -> date.format(dayLabelFormat).uppercase(Locale.ENGLISH)
                }
                HistoryItem(
                    id = "db-${entity.id}",
                    dayGroup = dayGroup,
                    timestamp = entity.timestamp,
                    userQuery = entity.userQuery,
                    assistantReply = entity.assistantReply,
                    sourceTag = entity.sourceTag,
                )
            }
        }

    override suspend fun addEntry(
        timestamp: String,
        userQuery: String,
        assistantReply: String,
        sourceTag: String?,
        createdAtMs: Long,
    ) {
        dao.insert(
            HistoryEntity(
                timestamp = timestamp,
                userQuery = userQuery,
                assistantReply = assistantReply,
                sourceTag = sourceTag,
                createdAtMs = createdAtMs,
            ),
        )
    }

    override suspend fun clearAll() {
        dao.clearAll()
    }
}
