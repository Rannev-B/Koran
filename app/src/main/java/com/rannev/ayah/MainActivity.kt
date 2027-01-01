package com.rannev.ayah

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private val Paper = Color(0xFFE9E6DE)
private val Ink = Color(0xFF171816)
private val Navy = Color(0xFF172536)
private val Gold = Color(0xFFD8B64E)
private val Muted = Color(0xFF77776F)
private const val PREFS = "ayah"

class MainActivity : ComponentActivity() {
    companion object { const val NOTIFICATION_CHANNEL_ID = "ayah_reading_reminders" }
    private lateinit var billingManager: PlayBillingManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createNotificationChannel()
        billingManager = PlayBillingManager(this)
        setContent { AyahApp(billingManager) }
    }

    override fun onDestroy() {
        if (::billingManager.isInitialized) billingManager.close()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID, "AYAH reading reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

private data class Ayah(
    val globalNumber: Int,
    val surahNumber: Int,
    val ayahNumber: Int,
    val surahName: String,
    val arabic: String,
    val translation: String,
    val surahArabicName: String,
    val surahEnglishName: String,
    val russianTranslation: String = translation,
    val englishTranslation: String = ""
)

private data class Surah(
    val number: Int,
    val arabicName: String,
    val transliteration: String,
    val englishName: String,
    val totalAyahs: Int,
    val revelationType: String
)

private object QuranRepository {
    @Volatile private var loaded = false
    @Volatile private var rawAyahs: List<Ayah> = emptyList()
    @Volatile private var surahs: List<Surah> = emptyList()
    private val englishTranslations = HashMap<Int, String>()

    suspend fun initialize(context: Context) = withContext(Dispatchers.IO) {
        if (loaded) return@withContext
        synchronized(this) {
            if (loaded) return@synchronized
            fun readAsset(name: String): JSONObject {
                val json = context.assets.open("quran/" + name)
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                return JSONObject(json)
            }

            val arabicRoot = readAsset("arabic_uthmani.json")
            val russianRoot = readAsset("russian_sablukov.json")
            val englishRoot = readAsset("english_saheeh.json")
            val chapters = readAsset("chapters.json").getJSONArray("chapters")
            val builtSurahs = ArrayList<Surah>(114)
            val builtAyahs = ArrayList<Ayah>(6236)
            var globalNumber = 0

            for (chapterIndex in 0 until chapters.length()) {
                val chapter = chapters.getJSONObject(chapterIndex)
                val chapterNumber = chapter.getInt("id")
                val arabicVerses = arabicRoot.getJSONArray(chapterNumber.toString())
                val russianVerses = russianRoot.getJSONArray(chapterNumber.toString())
                val englishVerses = englishRoot.getJSONArray(chapterNumber.toString())

                builtSurahs += Surah(
                    number = chapterNumber,
                    arabicName = chapter.getString("name"),
                    transliteration = chapter.getString("transliteration"),
                    englishName = chapter.getString("translation"),
                    totalAyahs = chapter.getInt("total_verses"),
                    revelationType = chapter.optString("type", "unknown")
                )

                require(arabicVerses.length() == russianVerses.length() &&
                    arabicVerses.length() == englishVerses.length()) {
                    "Quran text editions have different verse counts in surah " + chapterNumber
                }

                for (verseIndex in 0 until arabicVerses.length()) {
                    val arabic = arabicVerses.getJSONObject(verseIndex)
                    val russian = russianVerses.getJSONObject(verseIndex)
                    val english = englishVerses.getJSONObject(verseIndex)
                    globalNumber++
                    builtAyahs += Ayah(
                        globalNumber = globalNumber,
                        surahNumber = chapterNumber,
                        ayahNumber = arabic.getInt("verse"),
                        surahName = chapter.getString("transliteration"),
                        arabic = arabic.getString("text"),
                        translation = russian.getString("text"),
                        surahArabicName = chapter.getString("name"),
                        surahEnglishName = chapter.getString("translation")
                    )
                    englishTranslations[globalNumber] = english.getString("text")
                }
            }

            require(globalNumber == 6236) {
                "Offline Quran bundle contains " + globalNumber + " ayahs, expected 6236"
            }
            rawAyahs = builtAyahs
            surahs = builtSurahs
            loaded = true
        }
    }

    fun getAyah(number: Int, language: String): Ayah? {
        val raw = rawAyahs.getOrNull(number - 1) ?: return null
        return raw.copy(
            surahName = if (language == "ar") raw.surahArabicName else raw.surahName,
            translation = when (language) {
                "en" -> englishTranslations[number].orEmpty()
                "ar" -> ""
                else -> raw.translation
            },
            russianTranslation = raw.translation,
            englishTranslation = englishTranslations[number].orEmpty()
        )
    }

    fun getSurahs(): List<Surah> = surahs

    fun searchAyahs(query: String, language: String, limit: Int = 60): List<Ayah> {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) return emptyList()
        return rawAyahs.asSequence()
            .filter { ayah ->
                ayah.arabic.contains(needle, ignoreCase = true) ||
                    ayah.translation.contains(needle, ignoreCase = true) ||
                    englishTranslations[ayah.globalNumber].orEmpty().contains(needle, ignoreCase = true) ||
                    ayah.surahName.contains(needle, ignoreCase = true) ||
                    ayah.surahEnglishName.contains(needle, ignoreCase = true)
            }
            .take(limit)
            .mapNotNull { getAyah(it.globalNumber, language) }
            .toList()
    }

    fun getSurahAyahs(number: Int, language: String): List<Ayah> =
        rawAyahs.filter { it.surahNumber == number }.map { verse ->
            getAyah(verse.globalNumber, language) ?: verse
        }

    fun isLoaded(): Boolean = loaded
}

private object ReminderScheduler {
    private const val UNIQUE_WORK = "ayah-periodic-reading-reminder"
    fun update(context: Context, enabled: Boolean, frequency: String) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(UNIQUE_WORK)
        if (!enabled) return
        val hours = if (frequency == "hourly") 1L else 24L
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(hours, TimeUnit.HOURS).build()
        workManager.enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.REPLACE, request)
    }
}

@Composable
private fun QuietDot() {
    val transition = rememberInfiniteTransition(label = "quiet-dot")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "quiet-dot-alpha"
    )
    Box(Modifier.size(7.dp).background(Gold.copy(alpha = alpha), androidx.compose.foundation.shape.CircleShape))
}

private fun label(key: String, language: String): String {
    val values = mapOf(
        "continue" to listOf("НАЧАТЬ ЧТЕНИЕ", "START READING", "ابدأ القراءة"),
        "read" to listOf("Сегодня", "Today", "اليوم"),
        "daily_ayah" to listOf("АЯТ ДНЯ", "AYAH OF THE DAY", "آية اليوم"),
        "bookmark" to listOf("Добавить в избранное", "Add bookmark", "أضف إلى المحفوظات"),
        "remove_bookmark" to listOf("Убрать из избранного", "Remove bookmark", "إزالة من المحفوظات"),
        "share" to listOf("Поделиться аятом", "Share ayah", "مشاركة الآية"),
        "compare" to listOf("Сравнить переводы", "Compare translations", "قارن الترجمات"),
        "ayahs" to listOf("аятов", "ayahs", "آيات"),
        "search_hint" to listOf("Найти суру или аят", "Find a surah or ayah", "ابحث عن سورة أو آية"),
        "search_empty" to listOf("Ничего не найдено.", "No results found.", "لم يتم العثور على نتائج."),
        "quran" to listOf("Коран", "Quran", "القرآن"),
        "library" to listOf("Все суры", "All surahs", "كل السور"),
        "all_quran" to listOf("114 сур · 6 236 аятов", "114 surahs · 6,236 ayahs", "114 سورة · 6,236 آية"),
        "offline" to listOf("ТЕКСТ ВСТРОЕН В ПРИЛОЖЕНИЕ · РАБОТАЕТ БЕЗ ИНТЕРНЕТА", "TEXT INCLUDED IN APP · WORKS OFFLINE", "النص مضمّن في التطبيق · يعمل دون إنترنت"),
        "welcome_title" to listOf("Тишина начинается с одного аята.", "A quieter moment begins with one ayah.", "تبدأ الطمأنينة بآية واحدة."),
        "welcome_desc" to listOf("AYAH — спокойное пространство для чтения Корана. Выбери язык, тему и ритм напоминаний. Всё можно изменить позже.", "AYAH is a calm space for Quran reading. Choose your language, theme and reminder rhythm. You can change them later.", "AYAH مساحة هادئة لقراءة القرآن. اختر اللغة والمظهر وإيقاع التذكيرات. يمكنك تغييرها لاحقاً."),
        "support_label" to listOf("ПОДДЕРЖАТЬ РАЗРАБОТКУ", "SUPPORT DEVELOPMENT", "ادعم التطوير"),
        "free_label" to listOf("Весь Коран и тёмная тема всегда бесплатны.", "The complete Quran and dark theme are always free.", "القرآن كاملاً والمظهر الداكن مجانيان دائماً."),
        "support_line" to listOf("Без рекламы. Без ограничений на чтение.", "No ads. No reading limits.", "بلا إعلانات. بلا قيود على القراءة."),
        "read_from_here" to listOf("ЧИТАТЬ С ЭТОГО АЯТА", "READ FROM THIS AYAH", "اقرأ من هذه الآية"),
        "manage" to listOf("УПРАВЛЯТЬ ПОДПИСКОЙ", "MANAGE SUBSCRIPTION", "إدارة الاشتراك"),
        "notes_only" to listOf("Подписка — добровольная поддержка и доступ к личным заметкам. Все остальные функции бесплатны.", "The subscription is optional support and unlocks private notes. Everything else is free.", "الاشتراك دعم اختياري ويفتح الملاحظات الخاصة فقط. كل الميزات الأخرى مجانية."),
        "daily_reminder" to listOf("Ежедневные напоминания", "Daily reminders", "تذكيرات يومية"),
        "theme_light" to listOf("Светлая", "Light", "فاتح"),
        "theme_dark" to listOf("Тёмная", "Dark", "داكن"),
        "reminder_off" to listOf("Без напоминаний", "No reminders", "بلا تذكيرات"),
        "saved" to listOf("Избранное", "Saved", "المحفوظات"),
        "settings" to listOf("Настройки", "Settings", "الإعدادات"),
        "plus" to listOf("AYAH Plus", "AYAH Plus", "AYAH Plus"),
        "headline" to listOf("Пауза. Прочитай.", "Pause. Read.", "توقّف. اقرأ."),
        "kicker" to listOf("ОДИН АЯТ ЗА РАЗ", "ONE AYAH AT A TIME", "آية واحدة في كل مرة"),
        "next" to listOf("СЛЕДУЮЩИЙ АЯТ", "NEXT AYAH", "الآية التالية"),
        "previous" to listOf("НАЗАД", "PREVIOUS", "السابق"),
        "loading" to listOf("Загружаем аят…", "Loading ayah…", "جارٍ تحميل الآية…"),
        "error" to listOf("Не удалось загрузить аят. Проверь интернет и повтори попытку.", "Could not load the ayah. Check your connection and try again.", "تعذّر تحميل الآية. تحقّق من الاتصال وحاول مجدداً."),
        "language" to listOf("Язык интерфейса", "Interface language", "لغة الواجهة"),
        "mode" to listOf("Порядок чтения", "Reading order", "ترتيب القراءة"),
        "sequential" to listOf("По порядку", "In order", "بالترتيب"),
        "random" to listOf("Случайно", "Random", "عشوائي"),
        "reminders" to listOf("Напоминания", "Reminders", "التذكيرات"),
        "reminder_desc" to listOf("Ненавязчивые уведомления для регулярного чтения.", "Gentle notifications to build a reading habit.", "تنبيهات لطيفة لبناء عادة القراءة."),
        "daily" to listOf("Каждый день", "Daily", "يومياً"),
        "hourly" to listOf("Каждый час", "Hourly", "كل ساعة"),
        "premium_title" to listOf("Поддержать AYAH.", "Support AYAH.", "ادعم AYAH."),
        "premium_desc" to listOf("Подписка помогает развивать приложение и открывает личные заметки к аятам. Чтение Корана, все переводы и тёмная тема остаются бесплатными.", "Your subscription supports development and unlocks private ayah notes. Quran reading, translations and dark theme remain free.", "يدعم اشتراكك تطوير التطبيق ويفتح الملاحظات الخاصة بالآيات. قراءة القرآن والترجمات والمظهر الداكن مجانية."),
        "subscribe" to listOf("ПОДДЕРЖАТЬ ЗА $2.99 / МЕС.", "SUPPORT FOR $2.99 / MONTH", "ادعم مقابل $2.99 شهرياً"),
        "restore" to listOf("ВОССТАНОВИТЬ ПОКУПКИ", "RESTORE PURCHASES", "استعادة المشتريات"),
        "active" to listOf("Подписка активна", "Subscription active", "الاشتراك نشط"),
        "note" to listOf("ЗАМЕТКА К АЯТУ", "NOTE ON THIS AYAH", "ملاحظة على هذه الآية"),
        "add_note" to listOf("Добавить заметку", "Add note", "أضف ملاحظة"),
        "save" to listOf("СОХРАНИТЬ", "SAVE", "حفظ"),
        "cancel" to listOf("ОТМЕНА", "CANCEL", "إلغاء"),
        "progress" to listOf("ТВОЙ ПРОГРЕСС", "YOUR PROGRESS", "تقدّمك"),
        "network" to listOf("Полный текст Корана встроен в приложение и доступен без интернета.", "The complete Quran text is bundled in the app and available offline.", "نص القرآن كاملاً مضمّن في التطبيق ومتاح دون اتصال."),
        "empty_saved" to listOf("Сохранённых аятов пока нет.", "No saved ayahs yet.", "لا توجد آيات محفوظة بعد."),
        "status" to listOf("СТАТУС", "STATUS", "الحالة"),
        "theme" to listOf("Тёмная тема · Бесплатно", "Dark theme · Free", "المظهر الداكن · مجاني")
    )
    val index = when (language) { "en" -> 1; "ar" -> 2; else -> 0 }
    return values[key]?.get(index) ?: key
}

@Composable
private fun WelcomeScreen(
    language: String,
    initialDark: Boolean,
    initialFrequency: String,
    onComplete: (String, Boolean, String) -> Unit,
    onSupport: () -> Unit
) {
    var selectedLanguage by remember { mutableStateOf(language) }
    var dark by remember { mutableStateOf(initialDark) }
    var reminder by remember { mutableStateOf(initialFrequency) }
    val pulse = rememberInfiniteTransition(label = "welcome-pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
        label = "welcome-glow"
    )
    val background = if (dark) Color(0xFF101820) else Paper
    val foreground = if (dark) Color(0xFFF4F1E9) else Ink
    val muted = if (dark) Color(0xFFB0B5B8) else Muted

    Column(
        Modifier.fillMaxSize().background(background).verticalScroll(rememberScrollState()).padding(horizontal = 25.dp, vertical = 22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(Gold.copy(alpha = glow), androidx.compose.foundation.shape.CircleShape))
            Spacer(Modifier.width(10.dp))
            Text("AYAH", color = foreground, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
            Spacer(Modifier.weight(1f))
            Text("WELCOME / 01", color = muted, fontSize = 8.sp, letterSpacing = 1.1.sp)
        }
        Spacer(Modifier.height(36.dp))
        Text("بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ", color = foreground, fontFamily = FontFamily.Serif, fontSize = 28.sp)
        Spacer(Modifier.height(20.dp))
        Text(label("welcome_title", selectedLanguage), color = foreground, fontSize = 35.sp, lineHeight = 41.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.5).sp)
        Spacer(Modifier.height(11.dp))
        Text(label("welcome_desc", selectedLanguage), color = muted, fontSize = 12.sp, lineHeight = 19.sp)
        Spacer(Modifier.height(28.dp))
        Text(label("language", selectedLanguage).uppercase(), color = muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("ru" to "РУССКИЙ", "en" to "ENGLISH", "ar" to "العربية").forEach { option ->
                FilterChip(selected = selectedLanguage == option.first, onClick = { selectedLanguage = option.first }, label = { Text(option.second, fontSize = 9.sp) })
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(label("theme", selectedLanguage).uppercase(), color = muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !dark, onClick = { dark = false }, label = { Text(label("theme_light", selectedLanguage), fontSize = 10.sp) })
            FilterChip(selected = dark, onClick = { dark = true }, label = { Text(label("theme_dark", selectedLanguage), fontSize = 10.sp) })
        }
        Spacer(Modifier.height(20.dp))
        Text(label("reminders", selectedLanguage).uppercase(), color = muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("off" to "reminder_off", "daily" to "daily", "hourly" to "hourly").forEach { option ->
                FilterChip(selected = reminder == option.first, onClick = { reminder = option.first }, label = { Text(label(option.second, selectedLanguage), fontSize = 9.sp) })
            }
        }
        Spacer(Modifier.height(23.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = if (dark) Color(0xFF1A2631) else Color(0xFFDCD6C8)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(Modifier.fillMaxWidth().padding(17.dp)) {
                Text(label("support_label", selectedLanguage), color = muted, fontSize = 9.sp, letterSpacing = 1.1.sp)
                Spacer(Modifier.height(5.dp))
                Text(label("free_label", selectedLanguage), color = foreground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 18.sp)
                Spacer(Modifier.height(5.dp))
                Text(label("notes_only", selectedLanguage), color = muted, fontSize = 10.sp, lineHeight = 16.sp)
                TextButton(onClick = onSupport) { Text(label("support_label", selectedLanguage), fontSize = 9.sp) }
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = { onComplete(selectedLanguage, dark, reminder) },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
        ) { Text(label("continue", selectedLanguage), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp) }
        Spacer(Modifier.height(12.dp))
        Text(label("all_quran", selectedLanguage) + " · " + label("offline", selectedLanguage), color = muted, fontSize = 8.sp, lineHeight = 14.sp)
    }
}

@Composable
private fun VerseOverflowMenu(
    language: String,
    isSaved: Boolean,
    onBookmark: () -> Unit,
    onNote: () -> Unit,
    onShare: () -> Unit,
    onReadFromHere: (() -> Unit)? = null
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Text(
            text = "⋮",
            modifier = Modifier.clickable { expanded = true }.padding(horizontal = 10.dp, vertical = 3.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.62f),
            fontSize = 23.sp,
            lineHeight = 24.sp
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(14.dp)
        ) {
            DropdownMenuItem(
                text = { Text(if (isSaved) label("remove_bookmark", language) else label("bookmark", language), fontSize = 13.sp) },
                onClick = { expanded = false; onBookmark() }
            )
            if (onReadFromHere != null) {
                DropdownMenuItem(
                    text = { Text(label("read_from_here", language), fontSize = 13.sp) },
                    onClick = { expanded = false; onReadFromHere() }
                )
            }
            DropdownMenuItem(
                text = { Text(label("add_note", language), fontSize = 13.sp) },
                onClick = { expanded = false; onNote() }
            )
            DropdownMenuItem(
                text = { Text(label("share", language), fontSize = 13.sp) },
                onClick = { expanded = false; onShare() }
            )
        }
    }
}

@Composable
private fun DailyAyahCard(
    language: String,
    ayah: Ayah?,
    isSaved: Boolean,
    isPlus: Boolean,
    onBookmark: () -> Unit,
    onRead: () -> Unit,
    onNote: () -> Unit,
    onShare: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (MaterialTheme.colorScheme.background == Color(0xFF101820))
                Color(0xFF1E2B36) else Color(0xFFF8F6F0)
        )
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 18.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuietDot()
                    Spacer(Modifier.width(8.dp))
                    Text(label("daily_ayah", language), fontSize = 9.sp, color = Muted, letterSpacing = 1.15.sp)
                }
                if (ayah != null) {
                    VerseOverflowMenu(
                        language = language,
                        isSaved = isSaved,
                        onBookmark = onBookmark,
                        onReadFromHere = onRead,
                        onNote = onNote,
                        onShare = onShare
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            AnimatedContent(
                targetState = ayah?.arabic ?: "",
                transitionSpec = { fadeIn(tween(360)) togetherWith fadeOut(tween(180)) },
                label = "daily-ayah-arabic"
            ) { text ->
                Text(
                    text = text.ifBlank { "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ" },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    fontFamily = FontFamily.Serif,
                    fontSize = 27.sp,
                    lineHeight = 48.sp
                )
            }
            if (language != "ar") {
                Spacer(Modifier.height(12.dp))
                AnimatedContent(
                    targetState = ayah?.translation.orEmpty(),
                    transitionSpec = { fadeIn(tween(360)) togetherWith fadeOut(tween(180)) },
                    label = "daily-ayah-translation"
                ) { translation ->
                    Text(
                        translation,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .88f),
                        fontSize = 13.sp,
                        lineHeight = 21.sp
                    )
                }
            }
            Spacer(Modifier.height(15.dp))
            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .09f))
            Spacer(Modifier.height(10.dp))
            Text(
                ayah?.let { it.surahName + "  ·  " + it.surahNumber + ":" + it.ayahNumber } ?: "AYAH",
                color = Muted,
                fontSize = 9.sp,
                letterSpacing = .7.sp
            )
        }
    }
}

@Composable
private fun SurahReaderScreen(
    language: String,
    surah: Surah?,
    ayahs: List<Ayah>,
    savedNumbers: Set<Int>,
    isPlus: Boolean,
    onBack: () -> Unit,
    onBookmark: (Int) -> Unit,
    onReadFromHere: (Int) -> Unit,
    onNote: (Int) -> Unit,
    onShare: (Ayah) -> Unit
) {
    var compareTranslations by remember(surah?.number) { mutableStateOf(false) }

    TextButton(onClick = onBack) {
        Text("←  " + label("library", language), fontSize = 10.sp, color = Muted)
    }
    if (surah == null) {
        Text(label("loading", language), color = Muted, fontSize = 12.sp)
        return
    }

    Column(
        Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            surah.arabicName,
            color = MaterialTheme.colorScheme.onBackground,
            fontFamily = FontFamily.Serif,
            fontSize = 31.sp
        )
        Spacer(Modifier.height(5.dp))
        Text(
            surah.transliteration,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 19.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = -.3.sp
        )
        Text(
            surah.englishName + "  ·  " + surah.totalAyahs + " " + label("ayahs", language),
            color = Muted,
            fontSize = 10.sp
        )
        Spacer(Modifier.height(13.dp))
        FilterChip(
            selected = compareTranslations,
            onClick = { compareTranslations = !compareTranslations },
            label = { Text(label("compare", language), fontSize = 10.sp) }
        )
    }
    Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
    ayahs.forEachIndexed { index, verse ->
        Column(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    verse.surahNumber.toString() + ":" + verse.ayahNumber,
                    color = Muted,
                    fontSize = 9.sp,
                    letterSpacing = .7.sp
                )
                Spacer(Modifier.weight(1f))
                VerseOverflowMenu(
                    language = language,
                    isSaved = savedNumbers.contains(verse.globalNumber),
                    onBookmark = { onBookmark(verse.globalNumber) },
                    onReadFromHere = { onReadFromHere(verse.globalNumber) },
                    onNote = { onNote(verse.globalNumber) },
                    onShare = { onShare(verse) }
                )
            }
            Text(
                verse.arabic,
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                fontFamily = FontFamily.Serif,
                fontSize = 25.sp,
                lineHeight = 47.sp
            )
            if (language != "ar") {
                Spacer(Modifier.height(8.dp))
                Text(
                    verse.translation,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .9f),
                    fontSize = 13.sp,
                    lineHeight = 21.sp
                )
                if (compareTranslations) {
                    val secondary = if (language == "en") verse.russianTranslation else verse.englishTranslation
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (language == "en") "SABLOUKOV" else "SAHEEH INTERNATIONAL",
                        color = Muted,
                        fontSize = 8.sp,
                        letterSpacing = 1.05.sp
                    )
                    Text(
                        secondary,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f),
                        fontSize = 12.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }
        if (index != ayahs.lastIndex) {
            Divider(
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .075f),
                thickness = .7.dp
            )
        }
    }
}

private fun shareAyah(context: Context, ayah: Ayah, language: String) {
    val text = buildString {
        append(ayah.arabic)
        if (language != "ar" && ayah.translation.isNotBlank()) {
            append("\n\n")
            append(ayah.translation)
        }
        append("\n\n")
        append(ayah.surahName)
        append(" ")
        append(ayah.surahNumber)
        append(":")
        append(ayah.ayahNumber)
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(send, "AYAH"))
}

@Composable
private fun AyahApp(billing: PlayBillingManager) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var language by remember { mutableStateOf(prefs.getString("language", "ru") ?: "ru") }
    var mode by remember { mutableStateOf(prefs.getString("mode", "sequential") ?: "sequential") }
    var frequency by remember { mutableStateOf(prefs.getString("frequency", "daily") ?: "daily") }
    var remindersEnabled by remember { mutableStateOf(prefs.getBoolean("reminders", false)) }
    var darkReading by remember { mutableStateOf(prefs.getBoolean("darkReading", false)) }
    var currentNumber by remember { mutableStateOf(prefs.getInt("lastAyah", 1).coerceIn(1, 6236)) }
    var currentAyah by remember { mutableStateOf<Ayah?>(null) }
    val todayKey = LocalDate.now().toString()
    var dailyNumber by remember {
        val savedDay = prefs.getString("dailyDate", "")
        val savedNumber = prefs.getInt("dailyAyahNumber", 0)
        val chosen = if (savedDay == todayKey && savedNumber in 1..6236) {
            savedNumber
        } else {
            ((LocalDate.now().toEpochDay() % 6236L).toInt() + 1)
        }
        prefs.edit().putString("dailyDate", todayKey).putInt("dailyAyahNumber", chosen).apply()
        mutableStateOf(chosen)
    }
    var dailyAyah by remember { mutableStateOf<Ayah?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf("read") }
    var selectedSurah by remember { mutableStateOf(1) }
    var onboardingDone by remember { mutableStateOf(prefs.getBoolean("onboardingComplete", false)) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    val saved = remember {
        mutableStateListOf<Int>().apply {
            prefs.getStringSet("savedAyahs", emptySet()).orEmpty()
                .mapNotNull { it.toIntOrNull() }.sorted().forEach { add(it) }
        }
    }
    val isPlus by billing.isPlus
    val price by billing.productPrice
    val billingStatus by billing.status
    val palette = if (darkReading) darkColorScheme(
        primary = Gold, onPrimary = Ink, background = Color(0xFF101820),
        surface = Color(0xFF1A2631), onSurface = Color(0xFFF4F1E9),
        onBackground = Color(0xFFF4F1E9), secondary = Gold
    ) else lightColorScheme(
        primary = Navy, onPrimary = Color.White, background = Paper,
        surface = Color(0xFFF7F5EF), onSurface = Ink, onBackground = Ink,
        secondary = Gold
    )

    fun load(target: Int) {
        scope.launch {
            loading = true
            loadError = false
            try {
                QuranRepository.initialize(context)
                val result = QuranRepository.getAyah(target, language)
                    ?: error("Ayah not found in the bundled Quran")
                currentAyah = result
                currentNumber = result.globalNumber
                prefs.edit()
                    .putInt("lastAyah", result.globalNumber)
                    .putString("widgetArabic", result.arabic)
                    .putString("widgetTranslation", result.translation)
                    .putString("widgetReference", result.surahName + " " + result.surahNumber + ":" + result.ayahNumber)
                    .apply()
                AyahWidgetProvider.updateAll(context)
            } catch (_: Exception) {
                loadError = true
            } finally {
                loading = false
            }
        }
    }

    fun saveLanguage(value: String) {
        language = value
        prefs.edit().putString("language", value).apply()
        ReminderScheduler.update(context, remindersEnabled, frequency)
    }
    fun saveMode(value: String) {
        mode = value
        prefs.edit().putString("mode", value).apply()
    }
    fun saveFrequency(value: String) {
        frequency = value
        prefs.edit().putString("frequency", value).apply()
        ReminderScheduler.update(context, remindersEnabled, value)
    }
    fun setReminders(value: Boolean) {
        remindersEnabled = value
        prefs.edit().putBoolean("reminders", value).apply()
        ReminderScheduler.update(context, value, frequency)
    }
    fun toggleSaved(number: Int) {
        if (saved.contains(number)) saved.remove(number) else saved.add(number)
        prefs.edit().putStringSet("savedAyahs", saved.map { it.toString() }.toSet()).apply()
    }

    fun openNote(number: Int) {
        if (!isPlus) {
            screen = "plus"
        } else {
            currentNumber = number
            noteText = prefs.getString("note_" + number, "") ?: ""
            showNoteDialog = true
        }
    }

    fun loadDailyAyah() {
        scope.launch {
            try {
                QuranRepository.initialize(context)
                val verse = QuranRepository.getAyah(dailyNumber, language)
                dailyAyah = verse
                if (verse != null) {
                    prefs.edit()
                        .putString("dailyWidgetArabic", verse.arabic)
                        .putString("dailyWidgetTranslation", verse.translation)
                        .putString("dailyWidgetReference", verse.surahName + " · " + verse.surahNumber + ":" + verse.ayahNumber)
                        .apply()
                    AyahWidgetProvider.updateAll(context)
                }
            } catch (_: Exception) {
                dailyAyah = null
            }
        }
    }

    LaunchedEffect(language) {
        load(currentNumber)
        loadDailyAyah()
    }
    val direction = if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(colorScheme = palette) {
            if (!onboardingDone) {
                WelcomeScreen(
                    language = language,
                    initialDark = darkReading,
                    initialFrequency = frequency,
                    onComplete = { selectedLanguage, selectedDark, selectedFrequency ->
                        language = selectedLanguage
                        darkReading = selectedDark
                        frequency = selectedFrequency
                        remindersEnabled = selectedFrequency != "off"
                        prefs.edit()
                            .putString("language", selectedLanguage)
                            .putBoolean("darkReading", selectedDark)
                            .putString("frequency", selectedFrequency)
                            .putBoolean("reminders", selectedFrequency != "off")
                            .putBoolean("onboardingComplete", true)
                            .apply()
                        onboardingDone = true
                        ReminderScheduler.update(context, remindersEnabled, frequency)
                        if (remindersEnabled && Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) {
                            (context as? Activity)?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 400)
                        }
                    },
                    onSupport = {
                        prefs.edit().putBoolean("onboardingComplete", true).apply()
                        onboardingDone = true
                        screen = "plus"
                    }
                )
            } else {
            Scaffold(
                containerColor = palette.background,
                bottomBar = {
                    NavigationBar(containerColor = palette.surface) {
                        listOf("read", "quran", "saved", "settings", "plus").forEach { item ->
                            val title = when (item) {
                                "read" -> label("read", language)
                                "quran" -> label("quran", language)
                                "saved" -> label("saved", language)
                                "settings" -> label("settings", language)
                                else -> label("plus", language)
                            }
                            NavigationBarItem(
                                selected = screen == item,
                                onClick = { screen = item },
                                icon = { Text(when (item) { "read" -> "◉"; "quran" -> "▤"; "saved" -> "☆"; "settings" -> "⌘"; else -> "＋" }, fontSize = 18.sp) },
                                label = { Text(title, fontSize = 10.sp, maxLines = 1) }
                            )
                        }
                    }
                }
            ) { inset ->
                Column(
                    Modifier.fillMaxSize().background(palette.background)
                        .padding(inset).verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("AYAH", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                            Text("DAILY QURAN READING", fontSize = 9.sp, color = Muted, letterSpacing = 1.4.sp)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isPlus) Text("PLUS MEMBER", fontSize = 9.sp, color = Gold, letterSpacing = 1.sp)
                            Spacer(Modifier.width(10.dp))
                            QuietDot()
                        }
                    }
                    Spacer(Modifier.height(24.dp))

                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically { it / 22 }) togetherWith
                                (fadeOut(tween(150)) + slideOutVertically { -it / 28 })
                        },
                        label = "main-screen-transition"
                    ) { activeScreen ->
                    when (activeScreen) {
                        "read" -> {
                            Text(label("kicker", language), fontSize = 10.sp, color = Muted, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(7.dp))
                            Text(label("headline", language), fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.6).sp)
                            Spacer(Modifier.height(17.dp))
                            DailyAyahCard(
                                language = language,
                                ayah = dailyAyah,
                                isSaved = dailyAyah?.let { saved.contains(it.globalNumber) } == true,
                                isPlus = isPlus,
                                onBookmark = { dailyAyah?.let { toggleSaved(it.globalNumber) } },
                                onRead = { dailyAyah?.let { load(it.globalNumber) } },
                                onNote = { dailyAyah?.let { openNote(it.globalNumber) } },
                                onShare = { dailyAyah?.let { shareAyah(context, it, language) } }
                            )
                            Spacer(Modifier.height(22.dp))
                            Text(
                                if (language == "en") "CONTINUE READING" else if (language == "ar") "تابع القراءة" else "ПРОДОЛЖИТЬ ЧТЕНИЕ",
                                fontSize = 9.sp,
                                color = Muted,
                                letterSpacing = 1.1.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = if (darkReading) Color(0xFF243545) else Navy)
                            ) {
                                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            currentAyah?.let { "SURAH " + it.surahNumber.toString().padStart(3, '0') } ?: "AL-QUR'AN",
                                            color = Color(0xFFBFC6C8), fontSize = 9.sp, letterSpacing = 1.3.sp
                                        )
                                        Text(if (mode == "random") "RANDOM" else "IN ORDER", color = Color(0xFFBFC6C8), fontSize = 9.sp, letterSpacing = 1.1.sp)
                                    }
                                    Spacer(Modifier.height(30.dp))
                                    AnimatedContent(
                                        targetState = currentAyah?.arabic ?: "",
                                        transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(140)) },
                                        label = "ayah-arabic"
                                    ) { ayahText ->
                                        Text(
                                            ayahText.ifBlank { if (loading) label("loading", language) else "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ" },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = Color(0xFFF5F2E9),
                                            textAlign = TextAlign.End,
                                            fontFamily = FontFamily.Serif,
                                            fontSize = 29.sp,
                                            lineHeight = 52.sp
                                        )
                                    }
                                    Spacer(Modifier.height(22.dp))
                                    if (language != "ar") {
                                        AnimatedContent(
                                            targetState = currentAyah?.translation ?: if (loadError) label("error", language) else "",
                                            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(140)) },
                                            label = "ayah-translation"
                                        ) { translation ->
                                            Text(translation, color = Color(0xFFE1E3DF), fontSize = 14.sp, lineHeight = 24.sp)
                                        }
                                    }
                                    Spacer(Modifier.height(24.dp))
                                    Divider(color = Color(0xFF46535F))
                                    Spacer(Modifier.height(14.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            currentAyah?.let { it.surahName.uppercase() + " · " + it.surahNumber + ":" + it.ayahNumber } ?: "SURAH 1 · 1",
                                            color = Color(0xFFBFC6C8), fontSize = 9.sp, letterSpacing = .7.sp
                                        )
                                        currentAyah?.let { verse ->
                                            VerseOverflowMenu(
                                                language = language,
                                                isSaved = saved.contains(verse.globalNumber),
                                                onBookmark = { toggleSaved(verse.globalNumber) },
                                                onNote = { openNote(verse.globalNumber) },
                                                onShare = { shareAyah(context, verse, language) }
                                            )
                                        }
                                    }
                                }
                            }
                            if (loadError) {
                                Spacer(Modifier.height(12.dp))
                                Text(label("error", language), color = Color(0xFF9A4B3F), fontSize = 12.sp)
                                TextButton(onClick = { load(currentNumber) }) { Text("RETRY") }
                            }
                            Spacer(Modifier.height(14.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val target = if (mode == "random") Random.nextInt(1, 6237) else (currentNumber - 1).coerceAtLeast(1)
                                        load(target)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text(label("previous", language), fontSize = 10.sp) }
                                Button(
                                    onClick = {
                                        val target = if (mode == "random") Random.nextInt(1, 6237) else (currentNumber + 1).coerceAtMost(6236)
                                        load(target)
                                    },
                                    modifier = Modifier.weight(1.35f),
                                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                                ) { Text(label("next", language), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                            }
                            Spacer(Modifier.height(16.dp))
                            Text(label("progress", language), fontSize = 9.sp, color = Muted, letterSpacing = 1.2.sp)
                            Spacer(Modifier.height(6.dp))
                            val percent = (currentNumber.toFloat() / 6236f) * 100f
                            Text(String.format("%.1f", percent) + "%  ·  " + currentNumber + " / 6,236", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = currentNumber / 6236f,
                                modifier = Modifier.fillMaxWidth().height(3.dp),
                                color = Navy,
                                trackColor = Color(0xFFD0CDC4)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(label("offline", language), fontSize = 8.sp, lineHeight = 14.sp, color = Muted, letterSpacing = .5.sp)
                            TextButton(onClick = { screen = "quran" }) { Text(label("all_quran", language), fontSize = 10.sp) }
                        }
                        "quran" -> {
                            Text(label("library", language), fontSize = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp)
                            Spacer(Modifier.height(5.dp))
                            Text(label("all_quran", language), fontSize = 10.sp, color = Muted, letterSpacing = .7.sp)
                            Spacer(Modifier.height(13.dp))
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                placeholder = { Text(label("search_hint", language), fontSize = 12.sp) }
                            )
                            Spacer(Modifier.height(12.dp))
                            if (searchQuery.isNotBlank()) {
                                val matches = QuranRepository.searchAyahs(searchQuery, language)
                                if (matches.isEmpty()) {
                                    Text(label("search_empty", language), color = Muted, fontSize = 12.sp)
                                } else {
                                    Text(
                                        if (language == "en") matches.size.toString() + " results" else matches.size.toString() + " совпадений",
                                        color = Muted,
                                        fontSize = 9.sp
                                    )
                                    matches.forEachIndexed { index, verse ->
                                        Column(
                                            Modifier.fillMaxWidth().clickable {
                                                load(verse.globalNumber)
                                                screen = "read"
                                            }.padding(vertical = 13.dp)
                                        ) {
                                            Text(
                                                verse.surahName + "  ·  " + verse.surahNumber + ":" + verse.ayahNumber,
                                                color = Muted,
                                                fontSize = 9.sp
                                            )
                                            Spacer(Modifier.height(5.dp))
                                            Text(
                                                verse.arabic,
                                                modifier = Modifier.fillMaxWidth(),
                                                textAlign = TextAlign.End,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = 22.sp,
                                                lineHeight = 38.sp
                                            )
                                            if (language != "ar") {
                                                Spacer(Modifier.height(6.dp))
                                                Text(verse.translation, fontSize = 12.sp, lineHeight = 18.sp)
                                            }
                                        }
                                        if (index != matches.lastIndex) Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f))
                                    }
                                }
                            } else {
                                QuranRepository.getSurahs().forEach { surah ->
                                    Surface(
                                        color = Color.Transparent,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            selectedSurah = surah.number
                                            screen = "surah"
                                        }
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                surah.number.toString().padStart(3, '0'),
                                                color = Muted,
                                                fontSize = 9.sp,
                                                modifier = Modifier.width(30.dp)
                                            )
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    if (language == "ar") surah.arabicName else surah.transliteration,
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Medium
                                                )
                                                Text(
                                                    surah.englishName + "  ·  " + surah.totalAyahs + " " + label("ayahs", language),
                                                    fontSize = 9.sp,
                                                    color = Muted
                                                )
                                            }
                                            Text(
                                                surah.arabicName,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = 20.sp
                                            )
                                        }
                                    }
                                    Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .07f))
                                }
                            }
                        }
                        "surah" -> {
                            SurahReaderScreen(
                                language = language,
                                surah = QuranRepository.getSurahs().getOrNull(selectedSurah - 1),
                                ayahs = QuranRepository.getSurahAyahs(selectedSurah, language),
                                savedNumbers = saved.toSet(),
                                isPlus = isPlus,
                                onBack = { screen = "quran" },
                                onBookmark = { toggleSaved(it) },
                                onReadFromHere = { number -> load(number); screen = "read" },
                                onNote = { openNote(it) },
                                onShare = { shareAyah(context, it, language) }
                            )
                        }
                        "saved" -> {
                            Text(label("saved", language), fontSize = 34.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp)
                            Spacer(Modifier.height(8.dp))
                            if (saved.isEmpty()) {
                                Text(label("empty_saved", language), color = Muted, fontSize = 13.sp)
                            } else {
                                saved.sortedDescending().forEach { number ->
                                    Surface(
                                        color = palette.surface,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                            .clickable { load(number); screen = "read" }
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column {
                                                Text("AYAH " + number.toString().padStart(4, '0'), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                Text("QURAN · " + number, fontSize = 9.sp, color = Muted)
                                            }
                                            Text("↗", color = Muted)
                                        }
                                    }
                                }
                            }
                        }
                        "settings" -> {
                            Text(label("settings", language), fontSize = 34.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1).sp)
                            Spacer(Modifier.height(22.dp))
                            Text(label("language", language), fontSize = 11.sp, color = Muted)
                            Spacer(Modifier.height(9.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                listOf("ru" to "РУССКИЙ", "en" to "ENGLISH", "ar" to "العربية").forEach { entry ->
                                    FilterChip(selected = language == entry.first, onClick = { saveLanguage(entry.first) }, label = { Text(entry.second, fontSize = 10.sp) })
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Divider(color = Color(0xFFC9C6BD))
                            Spacer(Modifier.height(17.dp))
                            Text(label("mode", language), fontSize = 11.sp, color = Muted)
                            Spacer(Modifier.height(9.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = mode == "sequential", onClick = { saveMode("sequential") }, label = { Text(label("sequential", language), fontSize = 11.sp) })
                                FilterChip(selected = mode == "random", onClick = { saveMode("random") }, label = { Text(label("random", language), fontSize = 11.sp) })
                            }
                            Spacer(Modifier.height(22.dp))
                            Divider(color = Color(0xFFC9C6BD))
                            Spacer(Modifier.height(17.dp))
                            Text(label("reminders", language), fontSize = 11.sp, color = Muted)
                            Text(label("reminder_desc", language), fontSize = 12.sp, color = palette.onBackground)
                            Spacer(Modifier.height(10.dp))
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(if (remindersEnabled) "ON" else "OFF", fontSize = 11.sp)
                                Switch(checked = remindersEnabled, onCheckedChange = { enabled ->
                                    if (enabled && Build.VERSION.SDK_INT >= 33 &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        (context as? Activity)?.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 400)
                                    }
                                    setReminders(enabled)
                                })
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = frequency == "daily", onClick = { saveFrequency("daily") }, label = { Text(label("daily", language), fontSize = 11.sp) })
                                FilterChip(selected = frequency == "hourly", onClick = { saveFrequency("hourly") }, label = { Text(label("hourly", language), fontSize = 11.sp) })
                            }
                            Spacer(Modifier.height(22.dp))
                            Divider(color = Color(0xFFC9C6BD))
                            Spacer(Modifier.height(17.dp))
                            Text(label("theme", language), fontSize = 11.sp, color = Muted)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(if (darkReading) "ON" else "OFF", fontSize = 11.sp)
                                Switch(checked = darkReading, onCheckedChange = { enabled ->
                                    darkReading = enabled
                                    prefs.edit().putBoolean("darkReading", enabled).apply()
                                })
                            }
                        }
                        else -> {
                            Text("AYAH PLUS", fontSize = 10.sp, color = Muted, letterSpacing = 1.6.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(label("premium_title", language), fontSize = 36.sp, lineHeight = 39.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.2).sp)
                            Spacer(Modifier.height(12.dp))
                            Text(label("premium_desc", language), fontSize = 13.sp, lineHeight = 21.sp, color = Muted)
                            Spacer(Modifier.height(22.dp))
                            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFD7C9A9)), shape = RoundedCornerShape(20.dp)) {
                                Column(Modifier.fillMaxWidth().padding(22.dp)) {
                                    Text("AYAH PLUS", fontSize = 10.sp, color = Color(0xFF565044), letterSpacing = 1.3.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Text(price + " / month", fontSize = 30.sp, color = Ink, fontWeight = FontWeight.SemiBold, letterSpacing = (-1).sp)
                                    Spacer(Modifier.height(16.dp))
                                    Text("—  Personal notes attached to ayahs", fontSize = 12.sp, color = Ink)
                                    Text("—  Support ongoing maintenance and new features", fontSize = 12.sp, color = Ink)
                                    Text("—  The full Quran and dark theme stay free", fontSize = 12.sp, color = Ink)
                                    Spacer(Modifier.height(20.dp))
                                    Button(
                                        onClick = { billing.subscribe() },
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White)
                                    ) { Text(if (isPlus) label("active", language) else label("subscribe", language), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                                    OutlinedButton(onClick = { billing.restorePurchases() }, modifier = Modifier.fillMaxWidth()) {
                                        Text(label("restore", language), fontSize = 10.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            Text(label("status", language), fontSize = 9.sp, color = Muted, letterSpacing = 1.2.sp)
                            Text(billingStatus, fontSize = 12.sp, lineHeight = 18.sp)
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "Optional support · notes only. The full Quran, translations, bookmarks and dark theme are free. Price is supplied by Google Play.",
                                fontSize = 10.sp, lineHeight = 16.sp, color = Muted
                            )
                            TextButton(onClick = {
                                val uri = android.net.Uri.parse("https://play.google.com/store/account/subscriptions")
                                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                            }) { Text(label("manage", language), fontSize = 9.sp) }
                        }
                    }
                    }
                    Spacer(Modifier.height(25.dp))
                    Divider(color = Color(0xFFC9C6BD))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("AYAH · 1.1.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                        Text("READ WITH CARE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
            }
            }
            if (showNoteDialog) {
                AlertDialog(
                    onDismissRequest = { showNoteDialog = false },
                    title = { Text(label("note", language), fontSize = 13.sp) },
                    text = {
                        TextField(
                            value = noteText,
                            onValueChange = { noteText = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            placeholder = { Text("…") }
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            prefs.edit().putString("note_" + (currentAyah?.globalNumber ?: currentNumber), noteText).apply()
                            showNoteDialog = false
                        }) { Text(label("save", language)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { showNoteDialog = false }) { Text(label("cancel", language)) }
                    }
                )
            }
        }
    }
}
