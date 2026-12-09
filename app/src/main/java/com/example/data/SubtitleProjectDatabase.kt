package com.example.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import android.content.Context
import com.example.model.SubtitleCue
import com.example.model.SubtitleRoi
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "subtitle_projects")
data class SubtitleProjectEntity(
    @PrimaryKey val id: String,
    val videoTitle: String,
    val videoUriString: String,
    val durationMs: Long,
    val roiLeft: Float,
    val roiTop: Float,
    val roiRight: Float,
    val roiBottom: Float,
    val cuesJson: String,
    val cueCount: Int,
    val updatedAtMs: Long
) {
    fun toRoi(): SubtitleRoi = SubtitleRoi(roiLeft, roiTop, roiRight, roiBottom).normalized()
    fun toCues(): List<SubtitleCue> = SubtitleCuesJsonCodec.decode(cuesJson)
}

object SubtitleCuesJsonCodec {
    fun encode(cues: List<SubtitleCue>): String {
        val arr = JSONArray()
        for (cue in cues) {
            val obj = JSONObject().apply {
                put("id", cue.id)
                put("index", cue.index)
                put("startMs", cue.startMs)
                put("endMs", cue.endMs)
                put("text", cue.text)
                put("translatedText", cue.translatedText)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    fun decode(json: String): List<SubtitleCue> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        SubtitleCue(
                            id = obj.optString("id", "cue_$i"),
                            index = obj.optInt("index", i + 1),
                            startMs = obj.optLong("startMs", 0L),
                            endMs = obj.optLong("endMs", 0L),
                            text = obj.optString("text", ""),
                            translatedText = obj.optString("translatedText", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}

@Dao
interface SubtitleProjectDao {
    @Query("SELECT * FROM subtitle_projects ORDER BY updatedAtMs DESC")
    fun observeAll(): Flow<List<SubtitleProjectEntity>>

    @Query("SELECT * FROM subtitle_projects WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): SubtitleProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(project: SubtitleProjectEntity)

    @Query("DELETE FROM subtitle_projects WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Database(entities = [SubtitleProjectEntity::class], version = 1, exportSchema = false)
abstract class HanSubDatabase : RoomDatabase() {
    abstract fun projectDao(): SubtitleProjectDao

    companion object {
        @Volatile
        private var INSTANCE: HanSubDatabase? = null

        fun getInstance(context: Context): HanSubDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HanSubDatabase::class.java,
                    "hansub_local.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
