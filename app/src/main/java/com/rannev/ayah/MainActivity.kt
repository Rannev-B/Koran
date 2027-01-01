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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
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
    val translation: String
)

private object QuranRepository {
    suspend fun getAyah(number: Int, language: String): Ayah = withContext(Dispatchers.IO) {
        val safeNumber = number.coerceIn(1, 6236)
        val arabicData = request("https://api.alquran.cloud/v1/ayah/" + safeNumber + "/quran-uthmani")
        val edition = when (language) {
            "ru" -> "ru.kuliev"
            "en" -> "en.sahih"
            else -> null
        }
        val translation = edition?.let {
            request("https://api.alquran.cloud/v1/ayah/" + safeNumber + "/" + it).optString("text")
        }.orEmpty()
        val surah = arabicData.getJSONObject("surah")
        Ayah(
            globalNumber = safeNumber,
            surahNumber = surah.getInt("number"),
            ayahNumber = arabicData.getInt("numberInSurah"),
            surahName = if (language == "ar") surah.getString("name") else surah.getString("englishName"),
            arabic = arabicData.getString("text"),
            translation = translation
        )
    }

    private fun request(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 12_000
        connection.readTimeout = 12_000
        connection.requestMethod = "GET"
        connection.setRequestProperty("User-Agent", "AYAH-Android/1.0")
        return try {
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(body)
            if (root.optInt("code") != 200) error("Quran data provider error")
            root.getJSONObject("data")
        } finally {
            connection.disconnect()
        }
    }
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

private fun label(key: String, language: String): String {
    val values = mapOf(
        "read" to listOf("Читать", "Read", "اقرأ"),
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
        "premium_title" to listOf("Больше личного пространства.", "A little more personal space.", "مساحة شخصية أوسع."),
        "premium_desc" to listOf("Личные заметки к аятам и дополнительная тема оформления.", "Private ayah notes and an additional reading theme.", "ملاحظات خاصة للآيات ومظهر إضافي للقراءة."),
        "subscribe" to listOf("ОФОРМИТЬ ПОДПИСКУ", "SUBSCRIBE", "اشترك الآن"),
        "restore" to listOf("ВОССТАНОВИТЬ ПОКУПКИ", "RESTORE PURCHASES", "استعادة المشتريات"),
        "active" to listOf("Подписка активна", "Subscription active", "الاشتراك نشط"),
        "note" to listOf("ЗАМЕТКА К АЯТУ", "NOTE ON THIS AYAH", "ملاحظة على هذه الآية"),
        "add_note" to listOf("Добавить заметку", "Add note", "أضف ملاحظة"),
        "save" to listOf("СОХРАНИТЬ", "SAVE", "حفظ"),
        "cancel" to listOf("ОТМЕНА", "CANCEL", "إلغاء"),
        "progress" to listOf("ТВОЙ ПРОГРЕСС", "YOUR PROGRESS", "تقدّمك"),
        "network" to listOf("Текст Корана загружается из AlQuran Cloud. Для чтения нужен интернет.", "Quran text is provided by AlQuran Cloud. Internet is required to read.", "يتم جلب نص القرآن من AlQuran Cloud. يلزم الاتصال بالإنترنت."),
        "empty_saved" to listOf("Сохранённых аятов пока нет.", "No saved ayahs yet.", "لا توجد آيات محفوظة بعد."),
        "status" to listOf("СТАТУС", "STATUS", "الحالة"),
        "theme" to listOf("Тёмная тема чтения · Plus", "Dark reading theme · Plus", "مظهر القراءة الداكن · Plus")
    )
    val index = when (language) { "en" -> 1; "ar" -> 2; else -> 0 }
    return values[key]?.get(index) ?: key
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
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var screen by remember { mutableStateOf("read") }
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
    val palette = if (darkReading && isPlus) lightColorScheme(
        primary = Gold, onPrimary = Ink, background = Color(0xFF111820),
        surface = Color(0xFF1B2732), onSurface = Color(0xFFF4F1E9),
        onBackground = Color(0xFFF4F1E9), secondary = Gold
    ) else lightColorScheme(
        primary = Navy, onPrimary = Color.White, background = Paper,
        surface = Color(0xFFF5F3ED), onSurface = Ink, onBackground = Ink,
        secondary = Gold
    )

    fun load(target: Int) {
        scope.launch {
            loading = true
            loadError = false
            try {
                val result = QuranRepository.getAyah(target, language)
                currentAyah = result
                currentNumber = result.globalNumber
                prefs.edit().putInt("lastAyah", result.globalNumber).apply()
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

    LaunchedEffect(language) { load(currentNumber) }
    val direction = if (language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        MaterialTheme(colorScheme = palette) {
            Scaffold(
                containerColor = palette.background,
                bottomBar = {
                    NavigationBar(containerColor = palette.surface) {
                        listOf("read", "saved", "settings", "plus").forEach { item ->
                            val title = when (item) {
                                "read" -> label("read", language)
                                "saved" -> label("saved", language)
                                "settings" -> label("settings", language)
                                else -> label("plus", language)
                            }
                            NavigationBarItem(
                                selected = screen == item,
                                onClick = { screen = item },
                                icon = { Text(when (item) { "read" -> "◉"; "saved" -> "☆"; "settings" -> "⌘"; else -> "＋" }, fontSize = 18.sp) },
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
                        Text(if (isPlus) "PLUS MEMBER" else "READING SPACE", fontSize = 9.sp, color = Muted, letterSpacing = 1.sp)
                    }
                    Spacer(Modifier.height(24.dp))

                    when (screen) {
                        "read" -> {
                            Text(label("kicker", language), fontSize = 10.sp, color = Muted, letterSpacing = 1.4.sp)
                            Spacer(Modifier.height(7.dp))
                            Text(label("headline", language), fontSize = 38.sp, lineHeight = 42.sp, fontWeight = FontWeight.Medium, letterSpacing = (-1.6).sp)
                            Spacer(Modifier.height(22.dp))
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                colors = CardDefaults.cardColors(containerColor = if (darkReading && isPlus) Color(0xFF253544) else Navy)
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
                                    Text(
                                        currentAyah?.arabic ?: if (loading) label("loading", language) else "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ",
                                        modifier = Modifier.fillMaxWidth(),
                                        color = Color(0xFFF5F2E9),
                                        textAlign = TextAlign.End,
                                        fontFamily = FontFamily.Serif,
                                        fontSize = 29.sp,
                                        lineHeight = 52.sp
                                    )
                                    Spacer(Modifier.height(22.dp))
                                    if (language != "ar") {
                                        Text(
                                            currentAyah?.translation ?: if (loadError) label("error", language) else "",
                                            color = Color(0xFFE1E3DF), fontSize = 14.sp, lineHeight = 24.sp
                                        )
                                    }
                                    Spacer(Modifier.height(24.dp))
                                    Divider(color = Color(0xFF46535F))
                                    Spacer(Modifier.height(14.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            currentAyah?.let { it.surahName.uppercase() + " · " + it.surahNumber + ":" + it.ayahNumber } ?: "SURAH 1 · 1",
                                            color = Color(0xFFBFC6C8), fontSize = 9.sp, letterSpacing = .7.sp
                                        )
                                        TextButton(onClick = { currentAyah?.let { toggleSaved(it.globalNumber) } }) {
                                            Text(
                                                if (currentAyah != null && saved.contains(currentAyah!!.globalNumber)) "★" else "☆",
                                                color = Gold, fontSize = 23.sp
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
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = {
                                    val a = currentAyah ?: return@TextButton
                                    val shareText = a.arabic + "\n\n" + a.translation + "\n\n" + a.surahName + " " + a.surahNumber + ":" + a.ayahNumber
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    context.startActivity(Intent.createChooser(send, "AYAH"))
                                }) { Text("↗  SHARE", fontSize = 9.sp, color = Muted) }
                                TextButton(onClick = {
                                    if (!isPlus) screen = "plus" else {
                                        val num = currentAyah?.globalNumber ?: currentNumber
                                        noteText = prefs.getString("note_" + num, "") ?: ""
                                        showNoteDialog = true
                                    }
                                }) { Text(label("add_note", language), fontSize = 9.sp, color = Muted) }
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
                            Text(label("network", language), fontSize = 10.sp, lineHeight = 16.sp, color = Muted)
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
                                Text(if (darkReading && isPlus) "ON" else "OFF", fontSize = 11.sp)
                                Switch(checked = darkReading && isPlus, onCheckedChange = { enabled ->
                                    if (isPlus) {
                                        darkReading = enabled
                                        prefs.edit().putBoolean("darkReading", enabled).apply()
                                    } else screen = "plus"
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
                                    Text("—  Personal notes for individual ayahs", fontSize = 12.sp, color = Ink)
                                    Text("—  Alternate reading theme", fontSize = 12.sp, color = Ink)
                                    Text("—  Support the continued development", fontSize = 12.sp, color = Ink)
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
                                "Product ID: " + PlayBillingManager.PRODUCT_ID + ". Price is supplied by Google Play. Subscription management is available in Google Play.",
                                fontSize = 10.sp, lineHeight = 16.sp, color = Muted
                            )
                        }
                    }
                    Spacer(Modifier.height(25.dp))
                    Divider(color = Color(0xFFC9C6BD))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("AYAH · 1.0.0", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                        Text("READ WITH CARE", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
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
