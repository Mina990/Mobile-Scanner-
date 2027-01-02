package com.example.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "documents")
data class DocumentEntity(
  @PrimaryKey val id: String,
  val title: String,
  val createdAt: Long,
  val updatedAt: Long,
  val sourceType: String,
  val mimeType: String,
  val pageCount: Int,
  val coverThumbnailPath: String?,
  val originalPdfPath: String? = null,
  val isFavorite: Boolean = false,
  val sortIndex: Int = 0,
  val deletedAt: Long? = null,
)

@Entity(
  tableName = "pages",
  foreignKeys = [
    ForeignKey(
      entity = DocumentEntity::class,
      parentColumns = ["id"],
      childColumns = ["documentId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index("documentId")],
)
data class PageEntity(
  @PrimaryKey val id: String,
  val documentId: String,
  val position: Int,
  val rotationDegrees: Int = 0,
  val widthPx: Int = 0,
  val heightPx: Int = 0,
  val originalPath: String,        // Immutable original captured/imported file
  val processedPath: String?,      // Cropped + enhanced derivative
  val thumbnailPath: String?,
  val filterType: String = "ORIGINAL",
  val enhanceProfile: String = "DOCUMENT",
  val adjustmentsJson: String? = null,
  val cropJson: String? = null,
  val annotationsJson: String? = null,
  val ocrTranscript: String? = null,
  val createdAt: Long,
)

@Entity(tableName = "assets")
data class AssetEntity(
  @PrimaryKey val id: String,
  val documentId: String?,
  val relativePath: String,
  val mimeType: String,
  val byteSize: Long,
  val sha256: String,
  val role: String,
  val createdAt: Long,
)

@Entity(tableName = "id_card_sessions")
data class IdCardSessionEntity(
  @PrimaryKey val id: String,
  val label: String,
  val profileType: String = "ID1",
  val customWidthMm: Double = 85.60,
  val customHeightMm: Double = 53.98,
  val customCornerRadiusMm: Double = 3.18,
  val layout: String = "ONE_PAGE",
  val frontOriginalPath: String? = null,
  val frontRectifiedPath: String? = null,
  val backOriginalPath: String? = null,
  val backRectifiedPath: String? = null,
  val exportedPdfPath: String? = null,
  val createdAt: Long,
  val updatedAt: Long,
)

@Entity(tableName = "export_jobs")
data class ExportJobEntity(
  @PrimaryKey val id: String,
  val sourceDocumentId: String?,
  val operation: String,
  val state: String, // RUNNING, SUCCEEDED, FAILED, CANCELLED
  val tempPath: String?,
  val outputPath: String?,
  val errorMessage: String?,
  val createdAt: Long,
  val updatedAt: Long,
)

@Dao
interface DocumentDao {
  @Query("SELECT * FROM documents WHERE deletedAt IS NULL ORDER BY isFavorite DESC, updatedAt DESC")
  fun observeDocuments(): Flow<List<DocumentEntity>>

  @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
  fun observeDocumentById(id: String): Flow<DocumentEntity?>

  @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
  suspend fun getDocumentById(id: String): DocumentEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDocument(document: DocumentEntity)

  @Update
  suspend fun updateDocument(document: DocumentEntity)

  @Query("DELETE FROM documents WHERE id = :id")
  suspend fun deleteDocumentById(id: String)

  @Query("SELECT COUNT(*) FROM documents WHERE deletedAt IS NULL")
  fun observeDocumentCount(): Flow<Int>
}

@Dao
interface PageDao {
  @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
  fun observePages(documentId: String): Flow<List<PageEntity>>

  @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
  suspend fun getPages(documentId: String): List<PageEntity>

  @Query("SELECT * FROM pages WHERE id = :pageId LIMIT 1")
  suspend fun getPageById(pageId: String): PageEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPage(page: PageEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertPages(pages: List<PageEntity>)

  @Query("DELETE FROM pages WHERE id = :pageId")
  suspend fun deletePageById(pageId: String)

  @Query("SELECT COUNT(*) FROM pages")
  fun observeTotalPageCount(): Flow<Int>
}

@Dao
interface AssetDao {
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAsset(asset: AssetEntity)

  @Query("SELECT COALESCE(SUM(byteSize), 0) FROM assets")
  fun observeTotalBytes(): Flow<Long>

  @Query("DELETE FROM assets WHERE documentId = :documentId")
  suspend fun deleteByDocumentId(documentId: String)
}

@Dao
interface IdCardDao {
  @Query("SELECT * FROM id_card_sessions ORDER BY updatedAt DESC")
  fun observeSessions(): Flow<List<IdCardSessionEntity>>

  @Query("SELECT * FROM id_card_sessions ORDER BY updatedAt DESC LIMIT 1")
  suspend fun getLatestSession(): IdCardSessionEntity?

  @Query("SELECT * FROM id_card_sessions WHERE id = :id LIMIT 1")
  suspend fun getSessionById(id: String): IdCardSessionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSession(session: IdCardSessionEntity)

  @Query("DELETE FROM id_card_sessions WHERE id = :id")
  suspend fun deleteSession(id: String)

  @Query("DELETE FROM id_card_sessions")
  suspend fun deleteAllSessions()
}

@Dao
interface ExportJobDao {
  @Query("SELECT * FROM export_jobs ORDER BY updatedAt DESC LIMIT 25")
  fun observeRecentJobs(): Flow<List<ExportJobEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertJob(job: ExportJobEntity)

  @Query("UPDATE export_jobs SET state = 'FAILED', errorMessage = 'Interrupted by restart', updatedAt = :now WHERE state = 'RUNNING'")
  suspend fun markInterruptedJobsFailed(now: Long)
}

@Database(
  entities = [
    DocumentEntity::class,
    PageEntity::class,
    AssetEntity::class,
    IdCardSessionEntity::class,
    ExportJobEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
  abstract fun documentDao(): DocumentDao
  abstract fun pageDao(): PageDao
  abstract fun assetDao(): AssetDao
  abstract fun idCardDao(): IdCardDao
  abstract fun exportJobDao(): ExportJobDao

  companion object {
    @Volatile private var instance: AppDatabase? = null

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pages ADD COLUMN adjustmentsJson TEXT")
      }
    }

    fun getInstance(context: Context): AppDatabase {
      return instance ?: synchronized(this) {
        instance ?: Room.databaseBuilder(
          context.applicationContext,
          AppDatabase::class.java,
          "clearscan.db",
        )
          .addMigrations(MIGRATION_1_2)
          .build()
          .also { instance = it }
      }
    }
  }
}
