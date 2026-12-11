package ma.juris.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * بيانات المستخدم (user.db): المفضلة والمراجعة والملاحظات ونتائج الاختبارات.
 * ترتبط المواد بالمفتاح (lawId + numberKey) لا بمعرّف الصف، لذلك تبقى سليمة بعد تحديث القاعدة القانونية.
 */

@Entity(tableName = "favorites", primaryKeys = ["lawId", "numberKey"])
data class FavoriteEntity(
    val lawId: String,
    val numberKey: String,
    val addedAt: Long,
)

object ReviewStatus {
    const val NEW = "NEW"
    const val REVIEWED = "REVIEWED"
    const val NEEDS_MORE = "NEEDS_MORE"
}

@Entity(tableName = "review_items", primaryKeys = ["lawId", "numberKey"])
data class ReviewItemEntity(
    val lawId: String,
    val numberKey: String,
    val note: String = "",
    val status: String = ReviewStatus.NEW,
    val addedAt: Long = 0L,
    val reviewedAt: Long = 0L,
    val reviewCount: Int = 0,
    /** موعد الاختبار المؤجل؛ 0 = غير مجدول. */
    val quizDueAt: Long = 0L,
    val quizNotified: Boolean = false,
)

@Entity(tableName = "quiz_results")
data class QuizResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val lawId: String,
    val lawTitle: String,
    val mode: String,
    val total: Int,
    val correct: Int,
    val createdAt: Long,
    val wrongRefs: String,
)

@Dao
interface FavoriteDao {
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Query("SELECT COUNT(*) FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    fun observeCount(lawId: String, key: String): Flow<Int>

    @Query("SELECT COUNT(*) FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    suspend fun count(lawId: String, key: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(f: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE lawId = :lawId AND numberKey = :key")
    suspend fun delete(lawId: String, key: String)
}

@Database(
    entities = [FavoriteEntity::class, ReviewItemEntity::class, QuizResultEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class UserDatabase : RoomDatabase() {
    abstract fun favorites(): FavoriteDao
}
