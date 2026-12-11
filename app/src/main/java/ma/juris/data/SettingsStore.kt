package ma.juris.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDs by preferencesDataStore(name = "settings")

class SettingsStore(private val ctx: Context) {

    data class Settings(
        // ---- المظهر ----
        /** 0 = حسب النظام، 1 = فاتح، 2 = ليلي */
        val themeMode: Int = 0,
        /** لوحة الألوان: 0 = نيلي مراكشي، 1 = زمردي، 2 = عنابي */
        val accent: Int = 3,
        // ---- القراءة ----
        val fontScale: Float = 1f,
        val lineSpacing: Float = 1.8f,
        /** نوع خط القراءة: "default" أو "serif" أو اسم ملف خط من assets/fonts */
        val readerFont: String = "default",
        /** القراءة الدافئة (تخفيف الأزرق): 0 = إيقاف، 1 = في الوضع الليلي فقط، 2 = دائماً */
        val warmMode: Int = 0,
        val warmStrength: Float = 0.5f,
        val keepScreenOn: Boolean = false,
        // ---- البحث ----
        /** 0 = كلمات وعبارات، 1 = رقم المادة */
        val searchMode: Int = 0,
        // ---- متابعة القراءة ----
        val lastLawId: String = "",
        val lastOrdinal: Int = 0,
        /** الحزم المضمّنة التي استُوردت: اسم الملف|البصمة|معرّف القانون */
        val bundled: Set<String> = emptySet(),
        /** بصمة آخر فحص ناجح للحزم المضمّنة (وقت تحديث الـAPK + إصدار التطبيع): إن لم تتغير نتجاوز قراءة ملفات assets عند الإقلاع */
        val bundledStamp: String = "",
        /** عدد أسئلة الاختبار */
        val quizCount: Int = 20,
        /** لقطات الأسئلة المحفوظة في المفضلة (JSON لكل سؤال)، لأن الأسئلة تُولَّد ديناميكياً */
        val favQuestions: Set<String> = emptySet(),
        /** نظام التنقيط: 0 = عادي (خطأ أو ترك = 0)، 1 = كندي (خطأ = -1) */
        val quizMode: Int = 0,
        /** قفل التطبيق بالبصمة أو رمز الهاتف */
        val appLock: Boolean = false,
    )

    private object K {
        val theme = intPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val font = floatPreferencesKey("font_scale")
        val line = floatPreferencesKey("line_spacing")
        val serif = booleanPreferencesKey("serif_reader")
        val readerFont = stringPreferencesKey("reader_font")
        val warmMode = intPreferencesKey("warm_mode")
        val warmStrength = floatPreferencesKey("warm_strength")
        val quizCount = intPreferencesKey("quiz_count")
        val favQs = stringSetPreferencesKey("fav_questions")
        val quizMode = intPreferencesKey("quiz_mode")
        val appLock = booleanPreferencesKey("app_lock")
        val keepOn = booleanPreferencesKey("keep_screen_on")
        val searchMode = intPreferencesKey("search_mode")
        val lastLaw = stringPreferencesKey("last_law")
        val lastOrd = intPreferencesKey("last_ordinal")
        val bundled = stringSetPreferencesKey("bundled_packs")
        val bundledStamp = stringPreferencesKey("bundled_stamp")
    }

    private companion object {
    }

    val flow: Flow<Settings> = ctx.settingsDs.data.map { p ->
        Settings(
            themeMode = p[K.theme] ?: 0,
            accent = p[K.accent] ?: 3,
            fontScale = p[K.font] ?: 1f,
            lineSpacing = p[K.line] ?: 1.8f,
            // ترحيل الإعداد القديم (Serif) إلى الاختيار الجديد
            readerFont = p[K.readerFont] ?: if (p[K.serif] == true) "serif" else "default",
            warmMode = p[K.warmMode] ?: 0,
            warmStrength = p[K.warmStrength] ?: 0.5f,
            quizCount = p[K.quizCount] ?: 20,
            favQuestions = p[K.favQs] ?: emptySet(),
            quizMode = p[K.quizMode] ?: 0,
            appLock = p[K.appLock] ?: false,
            keepScreenOn = p[K.keepOn] ?: false,
            searchMode = p[K.searchMode] ?: 0,
            lastLawId = p[K.lastLaw] ?: "",
            lastOrdinal = p[K.lastOrd] ?: 0,
            bundled = p[K.bundled] ?: emptySet(),
            bundledStamp = p[K.bundledStamp] ?: "",
        )
    }

    suspend fun current(): Settings = flow.first()

    suspend fun setTheme(v: Int) { ctx.settingsDs.edit { it[K.theme] = v } }
    suspend fun setAccent(v: Int) { ctx.settingsDs.edit { it[K.accent] = v.coerceIn(0, 3) } }
    suspend fun setFontScale(v: Float) { ctx.settingsDs.edit { it[K.font] = v.coerceIn(0.8f, 1.8f) } }
    suspend fun setLineSpacing(v: Float) { ctx.settingsDs.edit { it[K.line] = v.coerceIn(1.4f, 2.4f) } }
    suspend fun setWarmMode(v: Int) { ctx.settingsDs.edit { it[K.warmMode] = v.coerceIn(0, 2) } }
    suspend fun setWarmStrength(v: Float) { ctx.settingsDs.edit { it[K.warmStrength] = v.coerceIn(0.1f, 1f) } }
    suspend fun addFavQuestion(json: String) { ctx.settingsDs.edit { it[K.favQs] = (it[K.favQs] ?: emptySet()) + json } }
    suspend fun removeFavQuestion(id: String) {
        ctx.settingsDs.edit { p ->
            val cur = p[K.favQs] ?: emptySet()
            p[K.favQs] = cur.filterNot { j -> try { org.json.JSONObject(j).optString("id") == id } catch (e: Exception) { false } }.toSet()
        }
    }
    suspend fun setQuizCount(v: Int) { ctx.settingsDs.edit { it[K.quizCount] = v.coerceIn(1, 200) } }
    suspend fun setQuizMode(v: Int) { ctx.settingsDs.edit { it[K.quizMode] = v.coerceIn(0, 1) } }
    suspend fun setAppLock(v: Boolean) { ctx.settingsDs.edit { it[K.appLock] = v } }
    suspend fun setReaderFont(v: String) { ctx.settingsDs.edit { it[K.readerFont] = v } }
    suspend fun setKeepScreenOn(v: Boolean) { ctx.settingsDs.edit { it[K.keepOn] = v } }
    suspend fun setSearchMode(v: Int) { ctx.settingsDs.edit { it[K.searchMode] = v.coerceIn(0, 1) } }
    suspend fun setBundled(v: Set<String>) { ctx.settingsDs.edit { it[K.bundled] = v } }
    suspend fun setBundledStamp(v: String) { ctx.settingsDs.edit { it[K.bundledStamp] = v } }

    suspend fun setLastRead(lawId: String, ordinal: Int) {
        ctx.settingsDs.edit {
            it[K.lastLaw] = lawId
            it[K.lastOrd] = ordinal
        }
    }

}
