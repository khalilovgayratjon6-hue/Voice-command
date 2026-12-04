package com.voicecommand.app.routines

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long,
    val name: String,
    val phrases: String,
    val script: String,
    val enabled: Boolean,
)

@Dao
interface RoutineDao {
    @Query("SELECT * FROM routines ORDER BY name COLLATE NOCASE")
    fun observe(): Flow<List<RoutineEntity>>

    @Query("SELECT * FROM routines ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<RoutineEntity>

    @Upsert
    suspend fun upsert(routine: RoutineEntity)

    @Query("DELETE FROM routines WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [RoutineEntity::class], version = 1, exportSchema = false)
abstract class RoutineDatabase : RoomDatabase() {
    abstract fun routines(): RoutineDao
}

class RoutineRepository(context: Context) {

    private val dao = Room.databaseBuilder(context.applicationContext, RoutineDatabase::class.java, "routines.db")
        .build()
        .routines()

    val routines: Flow<List<Routine>> = dao.observe().map { list -> list.map { it.toRoutine() } }

    suspend fun all(): List<Routine> = dao.all().map { it.toRoutine() }

    suspend fun save(routine: Routine) = dao.upsert(
        RoutineEntity(routine.id, routine.name.trim(), routine.phrases.trim(), routine.script.trim(), routine.enabled),
    )

    suspend fun delete(id: Long) = dao.delete(id)

    private fun RoutineEntity.toRoutine() = Routine(id, name, phrases, script, enabled)
}
