package ma.juris.data

import ma.juris.core.ArabicText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

data class ArticleRef(
    val lawId: String,
    val lawTitle: String,
    val label: String,
    val number: String,
    val key: String,
    val ordinal: Int,
    val preview: String,
)

class Repository(
    val legal: LegalDatabase,
    val user: UserDatabase,
    val settings: SettingsStore,
) {
    companion object {

        /** النصوص الثمانية للإصدار الأول. تُملأ بياناتها (المواد والمصدر والتواريخ) من حزم رسمية يستوردها المستخدم. */
        val CATALOG = listOf(
            Triple("civil-procedure", "قانون المسطرة المدنية", "المادة"),
            Triple("criminal-procedure", "قانون المسطرة الجنائية", "المادة"),
            Triple("obligations-contracts", "ظهير الالتزامات والعقود", "الفصل"),
            Triple("family-code", "مدونة الأسرة", "المادة"),
            Triple("labor-code", "مدونة الشغل", "المادة"),
            Triple("constitution", "الدستور المغربي", "الفصل"),
            Triple("judicial-organization", "القانون التنظيمي للتنظيم القضائي", "المادة"),
            Triple("penal-code", "القانون الجنائي", "الفصل"),
        )
    }

    // ---------- القوانين والمواد ----------
    /** القوانين الموجودة فعلياً في قاعدة البيانات فقط (ذات مواد محمّلة)؛ لا تُعرض القوانين الفارغة ولا النصوص التجريبية. */
    val laws: Flow<List<LawEntity>> = legal.laws().observeLaws().map { list ->
        list.filter { it.articleCount > 0 && !it.isSample }
    }

    suspend fun ensureSeed() {
        legal.laws().insertLawsIgnore(
            CATALOG.mapIndexed { i, (id, title, label) ->
                LawEntity(id = id, title = title, shortName = title, articleLabel = label, sortOrder = i)
            }
        )
    }

    suspend fun law(id: String): LawEntity? = legal.laws().getLaw(id)
    suspend fun lawsNow(): List<LawEntity> = legal.laws().getLaws().filter { it.articleCount > 0 && !it.isSample }

    /** يعيد حساب «عدد المواد» لكل قانون وفق قاعدة ArticleCounter (للقوانين المستوردة سابقاً أيضاً). */
    suspend fun recountLaws() {
        for (l in legal.laws().getLaws()) {
            val nums = legal.articles().numbers(l.id)
            if (nums.isEmpty()) continue
            val n = ma.juris.core.ArticleCounter.count(nums)
            if (n != l.articleCount) legal.laws().setCount(l.id, n)
        }
    }

    /** يحذف أي نص تجريبي بقي من نسخ سابقة من التطبيق. */
    suspend fun purgeSamples() {
        legal.laws().getLaws().filter { it.isSample }.forEach { clearLaw(it.id) }
    }

    fun heads(lawId: String): Flow<List<ArticleHead>> = legal.articles().observeHeads(lawId)
    suspend fun headsNow(lawId: String): List<ArticleHead> = legal.articles().getHeads(lawId)
    /** مادة واحدة بموضعها: القارئ يحمّل الصفحة الظاهرة وجارتيها فقط. */
    suspend fun articleAt(lawId: String, ordinal: Int): ArticleEntity? = legal.articles().getByOrdinal(lawId, ordinal)
    suspend fun articles(lawId: String): List<ArticleEntity> = legal.articles().getArticles(lawId)
    suspend fun article(lawId: String, key: String): ArticleEntity? = legal.articles().getByKey(lawId, key)

    /** حذف نص (تجريبي عادةً). النصوص الثمانية الأساسية تُفرَّغ فقط ويبقى سجلها في القائمة. */
    suspend fun clearLaw(lawId: String) {
        legal.articles().deleteByLaw(lawId)
        legal.questions().deleteByLaw(lawId)
        if (CATALOG.any { it.first == lawId }) {
            val l = legal.laws().getLaw(lawId)
            if (l != null) {
                legal.laws().upsertLaw(
                    LawEntity(id = l.id, title = l.title, shortName = l.title, articleLabel = l.articleLabel, sortOrder = l.sortOrder)
                )
            }
        } else {
            legal.laws().deleteLaw(lawId)
        }
    }

    suspend fun resolve(lawId: String, key: String): ArticleRef? {
        val a = legal.articles().getByKey(lawId, key) ?: return null
        val l = legal.laws().getLaw(lawId)
        return ArticleRef(
            lawId = lawId, lawTitle = l?.title ?: lawId, label = l?.articleLabel ?: "المادة",
            number = a.number, key = a.numberKey, ordinal = a.ordinal,
            preview = ArabicText.excerpt(a.text, 22),
        )
    }

    // ---------- البحث ----------
    suspend fun searchNumber(lawId: String, rawNumber: String): List<ArticleEntity> {
        val key = ArabicText.articleKey(rawNumber)
        if (key.isEmpty()) return emptyList()
        return legal.articles().searchNumber(lawId, key)
    }

    /**
     * بحث نصي على مرحلتين لتقليل الذاكرة: المرحلة الأولى تجلب أعمدة خفيفة (بلا نص المادة) للترتيب،
     * والثانية تجلب النص الكامل لأفضل النتائج فقط ([textsFor]).
     * [any] = false: كل الكلمات معاً (AND)، true: أي كلمة (OR) احتياطاً.
     */
    suspend fun searchRows(lawId: String, terms: List<String>, any: Boolean): List<SearchRow> {
        if (terms.isEmpty()) return emptyList()
        val args = ArrayList<Any>()
        val like = "searchText LIKE ? ESCAPE '\\'"
        val cond = terms.joinToString(if (any) " OR " else " AND ") { like }
        terms.forEach { args.add("%" + ArabicText.escapeLike(it) + "%") }
        var sql = "SELECT id, lawId, ordinal, number, searchText FROM articles WHERE ($cond)"
        if (lawId.isNotEmpty()) {
            sql += " AND lawId = ?"
            args.add(lawId)
        }
        sql += if (any) " LIMIT 600" else " LIMIT 1000"
        return legal.articles().searchRows(androidx.sqlite.db.SimpleSQLiteQuery(sql, args.toTypedArray()))
    }

    /** النص الكامل لمواد محددة بمعرّفاتها (للنتائج المعروضة فقط). */
    suspend fun textsFor(ids: List<Long>): Map<Long, String> {
        if (ids.isEmpty()) return emptyMap()
        val out = HashMap<Long, String>(ids.size)
        for (chunk in ids.chunked(400)) {
            val sql = "SELECT id, text FROM articles WHERE id IN (" + chunk.joinToString(",") { "?" } + ")"
            val rows = legal.articles().textRows(androidx.sqlite.db.SimpleSQLiteQuery(sql, chunk.toTypedArray<Any>()))
            for (r in rows) out[r.id] = r.text
        }
        return out
    }

    // ---------- المفضلة ----------
    val favorites: Flow<List<FavoriteEntity>> = user.favorites().observeAll()

    fun isFavorite(lawId: String, key: String): Flow<Boolean> =
        user.favorites().observeCount(lawId, key).map { it > 0 }

    suspend fun toggleFavorite(lawId: String, key: String) {
        if (user.favorites().count(lawId, key) > 0) user.favorites().delete(lawId, key)
        else user.favorites().insert(FavoriteEntity(lawId, key, System.currentTimeMillis()))
    }

}
