package forge.studio

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "projects")
data class Project(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val engine: String,
    val version: String,
    val headerUuid: String,
    val moduleUuid: String,
    val baseManifest: String? = null,
    val modified: Long = System.currentTimeMillis(),
    val exported: Long? = null
)

@Entity(tableName = "assets")
data class Asset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val stored: String,
    val size: Long,
    val source: String,
    /** Licence and attribution text found with the source pack. */
    val attribution: String = "",
    val originalPath: String? = null,
    val added: Long = System.currentTimeMillis()
)

/** An asset placed in a project at a pack path. The NOCASE index blocks silent overwrites. */
@Entity(
    tableName = "entries",
    indices = [Index(value = ["projectId", "path"], unique = true), Index("assetId")],
    foreignKeys = [
        ForeignKey(entity = Project::class, parentColumns = ["id"], childColumns = ["projectId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Asset::class, parentColumns = ["id"], childColumns = ["assetId"], onDelete = ForeignKey.RESTRICT)
    ]
)
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val assetId: Long,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val path: String,
    /** Custom short name to register in item/terrain_texture.json, empty for none. */
    val shortName: String = ""
)

data class EntryWithAsset(@Embedded val entry: Entry, @Relation(parentColumn = "assetId", entityColumn = "id") val asset: Asset)

data class ProjectCount(val projectId: Long, val count: Int)

@Dao
interface ForgeDao {
    @Query("SELECT * FROM projects ORDER BY modified DESC") fun projects(): Flow<List<Project>>
    @Query("SELECT * FROM assets ORDER BY added DESC") fun assets(): Flow<List<Asset>>
    @Query("SELECT projectId, COUNT(*) AS count FROM entries GROUP BY projectId") fun counts(): Flow<List<ProjectCount>>
    @Transaction @Query("SELECT * FROM entries WHERE projectId = :id ORDER BY path") fun entries(id: Long): Flow<List<EntryWithAsset>>
    @Transaction @Query("SELECT * FROM entries WHERE projectId = :id") suspend fun entriesNow(id: Long): List<EntryWithAsset>
    @Query("SELECT * FROM projects WHERE id = :id") suspend fun project(id: Long): Project?
    @Query("SELECT COUNT(*) FROM entries WHERE assetId = :id") suspend fun uses(id: Long): Int
    @Insert suspend fun insert(p: Project): Long
    @Insert suspend fun insert(a: Asset): Long
    @Insert suspend fun insert(e: Entry): Long
    @Update suspend fun update(p: Project)
    @Update suspend fun update(a: Asset)
    @Update suspend fun update(e: Entry)
    @Delete suspend fun delete(p: Project)
    @Delete suspend fun delete(a: Asset)
    @Delete suspend fun delete(e: Entry)
}

@Database(entities = [Project::class, Asset::class, Entry::class], version = 1, exportSchema = false)
abstract class ForgeDb : RoomDatabase() {
    abstract fun dao(): ForgeDao

    companion object {
        @Volatile private var instance: ForgeDb? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, ForgeDb::class.java, "forge.db").build()
                .also { instance = it }
        }
    }
}
