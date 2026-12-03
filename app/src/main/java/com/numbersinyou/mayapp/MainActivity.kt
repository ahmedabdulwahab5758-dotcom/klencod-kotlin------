package com.example.numapp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern

// ==================== الألوان ====================
private val Bg       = Color(0xFF0D0B14)
private val Panel    = Color(0xFF16121F)
private val Accent   = Color(0xFF8B5CF6)
private val Accent2  = Color(0xFFA78BFA)
private val TextMain = Color(0xFFE9E4FF)
private val Subtext  = Color(0xFF9D94B8)
private val Success  = Color(0xFF22C55E)

// ==================== الأرقام ====================
data class FreeNumber(val number: String, val country: String, val site: String)

object NumberSource {
    fun list(): List<FreeNumber> = listOf(
        FreeNumber("+12025550143", "USA", "receive-smss"),
        FreeNumber("+447700900123", "UK", "quackr"),
        FreeNumber("+4915112345678", "Germany", "sms24"),
        FreeNumber("+33612345678", "France", "receive-smss"),
        FreeNumber("+6281234567890", "Indonesia", "quackr"),
        FreeNumber("+919876543210", "India", "sms24")
    )
}

// ==================== استخراج OTP ====================
object OtpExtractor {
    private val patterns = listOf(
        Pattern.compile("\\b(\\d{4,8})\\b"),
        Pattern.compile("(?i)code[:\\s]+(\\d{3,8})"),
        Pattern.compile("(?i)رمز[:\\s]+(\\d{3,8})")
    )
    fun extract(text: String): String? {
        for (p in patterns) {
            val m = p.matcher(text)
            if (m.find()) return m.group(1)
        }
        return null
    }
}

// ==================== التطبيق ====================
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NumApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NumApp() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var numbers by remember { mutableStateOf(NumberSource.list()) }
    var selected by remember { mutableStateOf<FreeNumber?>(null) }
    var inboxUrl by remember { mutableStateOf("") }
    var autoPoll by remember { mutableStateOf(false) }
    var foundCode by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("جاهز") }
    var tab by remember { mutableIntStateOf(0) }
    var manualMsg by remember { mutableStateOf("") }

    LaunchedEffect(autoPoll, selected) {
        if (!autoPoll || selected == null) return@LaunchedEffect
        status = "بانتظار الكود..."
        while (autoPoll) {
            delay(5000)
            val text = fetchInbox(selected!!.site)
            if (text != null) {
                val code = OtpExtractor.extract(text)
                if (code != null) {
                    foundCode = code
                    status = "✅ وصل الكود: $code"
                    autoPoll = false
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Bg, Color(0xFF141020))))
    ) {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("◈  Number Tool", color = Accent2, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("أرقام مجانية · قراءة OTP · واتساب/تلجرام", color = Subtext, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))

            TabRow(selectedTabIndex = tab, containerColor = Panel, contentColor = Accent2) {
                listOf("الأرقام", "الرسائل", "المصادر").forEachIndexed { i, t ->
                    Tab(selected = tab == i, onClick = { tab = i }) {
                        Text(t, Modifier.padding(12.dp), color = if (tab == i) Accent2 else Subtext)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            when (tab) {
                0 -> NumbersTab(
                    numbers, selected,
                    onSelect = { selected = it; inboxUrl = siteUrl(it.site) },
                    onCopy = { copy(ctx, it.number) },
                    onWhatsApp = { openWhatsApp(ctx, it.number) },
                    onTelegram = { openTelegram(ctx, it.number) },
                    onRefresh = { numbers = NumberSource.list() }
                )
                1 -> MessagesTab(
                    selected, inboxUrl, autoPoll, foundCode, status,
                    onTogglePoll = { autoPoll = it },
                    onSetUrl = { inboxUrl = it },
                    onManualExtract = {
                        val c = OtpExtractor.extract(manualMsg)
                        if (c != null) { foundCode = c; status = "✅ كود: $c" }
                        else status = "❌ مفيش كود في النص"
                    },
                    manualMsg, { manualMsg = it },
                    onCopyCode = { foundCode?.let { copy(ctx, it) } }
                )
                else -> SourcesTab(ctx)
            }
        }
    }
}

@Composable
fun NumbersTab(
    numbers: List<FreeNumber>,
    selected: FreeNumber?,
    onSelect: (FreeNumber) -> Unit,
    onCopy: (FreeNumber) -> Unit,
    onWhatsApp: (FreeNumber) -> Unit,
    onTelegram: (FreeNumber) -> Unit,
    onRefresh: () -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onRefresh) { Text("⟳ تحديث", color = Accent2) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(numbers) { n ->
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (selected == n) Color(0xFF2A1F45) else Panel
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(n.number, color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("${n.country} · ${n.site}", color = Subtext, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onSelect(n) }) {
                                Text(if (selected == n) "✓ مختار" else "اختيار", color = Accent2)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SmallBtn("نسخ", Accent) { onCopy(n) }
                            SmallBtn("واتساب", Success) { onWhatsApp(n) }
                            SmallBtn("تلجرام", Color(0xFF229ED9)) { onTelegram(n) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MessagesTab(
    selected: FreeNumber?,
    inboxUrl: String,
    autoPoll: Boolean,
    foundCode: String?,
    status: String,
    onTogglePoll: (Boolean) -> Unit,
    onSetUrl: (String) -> Unit,
    onManualExtract: () -> Unit,
    manualMsg: String,
    onManualChange: (String) -> Unit,
    onCopyCode: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        if (selected == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("اختار رقم الأول من تبويب الأرقام", color = Subtext)
            }
            return
        }
        Text("الرقم: ${selected.number}", color = Accent2, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = inboxUrl,
            onValueChange = onSetUrl,
            label = { Text("رابط صفحة الرسائل") },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent,
                unfocusedBorderColor = Subtext,
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain
            )
        )
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = autoPoll, onCheckedChange = onTogglePoll)
            Spacer(Modifier.width(8.dp))
            Text(if (autoPoll) "مراقبة تلقائية..." else "مراقبة تلقائية", color = TextMain)
        }
        Text(status, color = if (foundCode != null) Success else Subtext, fontSize = 13.sp)

        Spacer(Modifier.height(12.dp))

        if (foundCode != null) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF15321F)),
                shape = RoundedCornerShape(14.dp)
            ) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("كود OTP", color = Subtext, fontSize = 11.sp)
                    Text(foundCode, color = Success, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    SmallBtn("نسخ الكود", Success) { onCopyCode() }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (inboxUrl.isNotBlank()) {
            AndroidView(
                factory = { c ->
                    WebView(c).apply {
                        webViewClient = WebViewClient()
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        loadUrl(inboxUrl)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(Panel, RoundedCornerShape(12.dp))
            )
            Spacer(Modifier.height(12.dp))
        }

        OutlinedTextField(
            value = manualMsg,
            onValueChange = onManualChange,
            label = { Text("الصق نص الرسالة لاستخراج الكود") },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Accent,
                unfocusedBorderColor = Subtext,
                focusedTextColor = TextMain,
                unfocusedTextColor = TextMain
            )
        )
        Spacer(Modifier.height(8.dp))
        SmallBtn("استخراج الكود", Accent) { onManualExtract() }
    }
}

@Composable
fun SourcesTab(ctx: Context) {
    val sites = listOf(
        "receive-smss.com" to "https://receive-smss.com",
        "quackr.io" to "https://quackr.io",
        "sms24.me" to "https://sms24.me/en",
        "receive-sms-online" to "https://receive-sms-online.info",
        "temporary-phone-number" to "https://temporary-phone-number.com"
    )
    Column(Modifier.fillMaxSize()) {
        Text("مصادر أرقام مجانية:", color = Subtext, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(sites) { (name, url) ->
                Card(
                    Modifier.fillMaxWidth().clickable {
                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    },
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(name, color = Accent2, fontWeight = FontWeight.Bold)
                        Text(url, color = Subtext, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun SmallBtn(label: String, color: Color, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color.copy(alpha = 0.85f)),
        shape = RoundedCornerShape(10.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
    }
}

// ==================== أدوات ====================
fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("num", text))
}

fun openWhatsApp(ctx: Context, number: String) {
    val n = number.filter { it.isDigit() }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$n")))
    } catch (_: Exception) {}
}

fun openTelegram(ctx: Context, number: String) {
    val n = number.filter { it.isDigit() }
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/+$n")))
    } catch (_: Exception) {}
}

fun siteUrl(site: String): String = when (site) {
    "receive-smss" -> "https://receive-smss.com"
    "quackr"       -> "https://quackr.io"
    "sms24"        -> "https://sms24.me/en"
    else           -> "https://receive-smss.com"
}

suspend fun fetchInbox(site: String): String? = withContext(Dispatchers.IO) {
    try {
        val url = URL(siteUrl(site))
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 10000
        conn.readTimeout = 10000
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android 14)")
        val html = conn.inputStream.bufferedReader().readText()
        conn.disconnect()
        html.replace(Regex("<[^>]+>"), " ")
    } catch (_: Exception) { null }
}