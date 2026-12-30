package ir.payamak.app.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.payamak.app.app
import ir.payamak.app.data.AppSettings
import ir.payamak.app.data.Template
import ir.payamak.app.sms.Backup
import ir.payamak.app.sms.Fa
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onReports: () -> Unit, onBlocklist: () -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val s by app.settings.flow.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val def = rememberDefaultState()
    var section by rememberSaveable { mutableIntStateOf(-1) }
    // کلید بازگشت گوشی: از زیرصفحه تنظیمات به فهرست اصلی تنظیمات برمی‌گردد.
    BackHandler(enabled = section != -1) { section = -1 }
    var busy by remember { mutableStateOf(false) }

    fun toast(m: String) = Toast.makeText(ctx, m, Toast.LENGTH_LONG).show()

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val n = withContext(Dispatchers.IO) { try { Backup.export(app, uri) } catch (e: Exception) { -1 } }
            busy = false
            toast(if (n >= 0) "${Fa.digits(n.toString())} پیامک در فایل ذخیره شد" else "پشتیبان‌گیری ناموفق بود")
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            val n = withContext(Dispatchers.IO) { try { Backup.restore(app, uri) } catch (e: Exception) { -1 } }
            busy = false
            toast(if (n >= 0) "${Fa.digits(n.toString())} پیامک بازیابی شد" else "فایل نامعتبر است")
        }
    }

    if (section == 0) SubPage("ظاهر و تم‌ها", { section = -1 }) { AppearanceSection(s, scope, app) }
    else if (section == 1) SubPage("فونت و اندازه نوشته", { section = -1 }) { FontSection(s, scope, app) }
    else if (section == 2) SubPage("نمایش و رفتار", { section = -1 }) { DisplaySection(s, scope, app) }
    else if (section == 3) SubPage("مسدودسازی و لیست سفید", { section = -1 }) { BlockingSection(app, scope, onBlocklist) }
    else if (section == 4) SubPage("پیام‌های آماده", { section = -1 }) { TemplatesSection(app, scope) }
    else if (section == 5) SubPage("پشتیبان‌گیری", { section = -1 }) { BackupSection(busy, exporter, importer) }
    else {
        Scaffold(contentWindowInsets = NoInsets, topBar = { TopAppBar(title = { Text("تنظیمات") }) }) { inner ->
            Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {

                Card(colors = CardDefaults.cardColors(containerColor = if (def.isDefault) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(if (def.isDefault) Icons.Default.CheckCircle else Icons.Default.Info, null)
                        Column(Modifier.weight(1f)) {
                            Text(if (def.isDefault) "برنامه‌ی پیش‌فرض پیامک است" else "برنامه‌ی پیش‌فرض پیامک نیست", style = MaterialTheme.typography.titleSmall)
                            Text(
                                if (def.isDefault) "اعلان پیام‌ها، حذف واقعی و مسدودسازی کامل فعال است."
                                else "برای اعلان، حذف واقعی و مسدودسازی کامل، پیش‌فرض کنید.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (!def.isDefault) Button(onClick = def.request) { Text("پیش‌فرض‌کردن") }
                    }
                }

                if (s.showReportsNav) OutlinedCard(onClick = onReports, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Assessment, null)
                        Column(Modifier.weight(1f)) {
                            Text("گزارش ارسال و تحویل", style = MaterialTheme.typography.titleSmall)
                            Text("وضعیت پیامک‌های ارسالی: ارسال‌شده، تحویل‌شده، ناموفق", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Default.ChevronLeft, null)
                    }
                }

                Text("تنظیمات برنامه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

                SettingsEntry(Icons.Default.Palette, "ظاهر و تم‌ها", "قالب ظاهری، پوسته روشن/تاریک و رنگ‌بندی") { section = 0 }
                SettingsEntry(Icons.Default.TextFields, "فونت و اندازه نوشته", "انتخاب فونت و بزرگ‌نمایی متن") { section = 1 }
                SettingsEntry(Icons.Default.Tune, "نمایش و رفتار", "تب‌ها، حرکات کشیدن، تاخیر ارسال") { section = 2 }
                SettingsEntry(Icons.Default.Block, "مسدودسازی و لیست سفید", "قوانین مسدودی، لیست سفید و بررسی پیام‌های قبلی") { section = 3 }
                SettingsEntry(Icons.Default.FlashOn, "پیام‌های آماده", "مدیریت قالب‌های پیام سریع") { section = 4 }
                SettingsEntry(Icons.Default.Backup, "پشتیبان‌گیری", "ذخیره و بازیابی پیامک‌ها در فایل JSON") { section = 5 }

                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                Text("پیامک من — نسخه‌ی ۲٫۳٫۰", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
            }
        }
    }

    if (busy) {
        AlertDialog(onDismissRequest = {}, title = { Text("لطفاً صبر کنید") }, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) }, confirmButton = {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(contentWindowInsets = NoInsets, topBar = {
        TopAppBar(title = { Text(title) }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
        })
    }) { inner ->
        Column(Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = 84.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
private fun SettingsEntry(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Default.ChevronLeft, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
private fun AppearanceSection(s: AppSettings, scope: kotlinx.coroutines.CoroutineScope, app: ir.payamak.app.App) {
    var customLabel by remember { mutableStateOf<String?>(null) }
    var customInit by remember { mutableLongStateOf(0xFF888888L) }
    var customUpdate by remember { mutableStateOf<(Long) -> Unit>({}) }
    SectionTitle("قالب ظاهری برنامه")
    val designs = listOf("کلاسیک", "iPhone 17", "Galaxy S26", "Ocean Pro", "Rose Gold", "متریال یو (سیستم)")
    designs.forEachIndexed { i, label ->
        Card(Modifier.fillMaxWidth().selectable(selected = s.design == i, onClick = { scope.launch { app.settings.setDesign(i) } }),
            colors = CardDefaults.cardColors(containerColor = if (s.design == i) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = s.design == i, onClick = null)
                Text(label, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Aa ۱۲۳", color = MaterialTheme.colorScheme.primary)
            }
        }
    }

    SectionTitle("پوسته")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf("خودکار", "روشن", "تاریک").forEachIndexed { i, label ->
            SegmentedButton(selected = s.theme == i, onClick = { scope.launch { app.settings.setTheme(i) } }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
        }
    }

    SectionTitle("رنگ‌بندی")
    Text("رنگ اصلی، پس‌زمینهی لیست چت‌ها، ردیف گفتگوها، کارت‌ها، نوشته‌ها و حباب پیام‌ها را جداگانه تنظیم کنید. در هر بخش، رنگ سفید و گزینهی رنگ سفارشی (RGB) هم موجود است.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val swatches = listOf(0xFF00796B, 0xFF245BDB, 0xFF1677C8, 0xFFB43D70, 0xFF9A5B12, 0xFF30343B, 0xFF6750A4, 0xFF2E7D32, 0xFFEF6C00, 0xFF0277BD, 0xFFB0BEC5, 0xFFECEFF1, 0xFFFFFFFF)
    @Composable fun colorRow(label: String, selected: Long, update: (Long) -> Unit) {
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .background(androidx.compose.ui.graphics.Color(if (selected == 0L) 0xFFFFFFFFL else selected))
                            .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected == 0L) Icon(Icons.Default.Block, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    }
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    swatches.forEach { color ->
                        Surface(
                            Modifier.size(34.dp).selectable(selected = selected == color, onClick = { update(color) }),
                            color = androidx.compose.ui.graphics.Color(color), shape = androidx.compose.foundation.shape.CircleShape,
                            border = if (selected == color) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            if (selected == color) Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = readableOn(androidx.compose.ui.graphics.Color(color)))
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { customInit = if (selected != 0L) selected else 0xFF888888L; customUpdate = update; customLabel = label }) { Text("رنگ سفارشی") }
                    TextButton(onClick = { update(0L) }) { Text("پیش‌فرض") }
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (selected == 0L) "پیش‌فرض تم" else "#${(selected and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    @Composable fun colorSlider(label: String, value: Int, change: (Int) -> Unit) {
        Text("$label: ${Fa.digits(value.toString())}", style = MaterialTheme.typography.labelLarge)
        Slider(value = value.toFloat(), onValueChange = { change(it.toInt()) }, valueRange = 0f..255f)
    }
    colorRow("رنگ اصلی", s.primaryColor) { v -> scope.launch { app.settings.setColors(v, s.backgroundColor, s.cardColor, s.textColor) } }
    colorRow("پس‌زمینه لیست چت‌ها", s.backgroundColor) { v -> scope.launch { app.settings.setColors(s.primaryColor, v, s.cardColor, s.textColor) } }
    colorRow("کارت‌ها", s.cardColor) { v -> scope.launch { app.settings.setColors(s.primaryColor, s.backgroundColor, v, s.textColor) } }
    colorRow("نوشته‌ها", s.textColor) { v -> scope.launch { app.settings.setColors(s.primaryColor, s.backgroundColor, s.cardColor, v) } }
    colorRow("ردیف گفتگوها در لیست", s.listItemColor) { v -> scope.launch { app.settings.setListItemColor(v) } }
    SectionTitle("رنگ حباب پیام‌ها")
    colorRow("حباب پیام‌های ارسالی", s.bubbleOutColor) { v -> scope.launch { app.settings.setBubbleColors(v, s.bubbleInColor) } }
    colorRow("حباب پیام‌های دریافتی", s.bubbleInColor) { v -> scope.launch { app.settings.setBubbleColors(s.bubbleOutColor, v) } }
    TextButton(onClick = { scope.launch { app.settings.setColors(0L, 0L, 0L, 0L); app.settings.setBubbleColors(0L, 0L); app.settings.setListItemColor(0L) } }) { Text("بازنشانی همه رنگ‌ها") }

    customLabel?.let { label ->
        var r by remember(label) { mutableIntStateOf(((customInit shr 16) and 0xFF).toInt()) }
        var g by remember(label) { mutableIntStateOf(((customInit shr 8) and 0xFF).toInt()) }
        var b by remember(label) { mutableIntStateOf((customInit and 0xFF).toInt()) }
        AlertDialog(
            onDismissRequest = { customLabel = null },
            title = { Text("رنگ سفارشی: $label") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier.fillMaxWidth().height(48.dp)
                            .background(androidx.compose.ui.graphics.Color(r, g, b), MaterialTheme.shapes.large)
                    )
                    colorSlider("قرمز", r) { r = it }
                    colorSlider("سبز", g) { g = it }
                    colorSlider("آبی", b) { b = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val rgb = ((0xFF shl 24) or (r shl 16) or (g shl 8) or b).toLong() and 0xFFFFFFFFL
                    customUpdate(rgb); customLabel = null
                }) { Text("اعمال") }
            },
            dismissButton = { TextButton(onClick = { customLabel = null }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun FontSection(s: AppSettings, scope: kotlinx.coroutines.CoroutineScope, app: ir.payamak.app.App) {
    SectionTitle("فونت")
    FontOptions.forEach { f ->
        Card(
            Modifier.fillMaxWidth().selectable(selected = s.font == f.id, onClick = { scope.launch { app.settings.setFont(f.id) } }),
            colors = CardDefaults.cardColors(containerColor = if (s.font == f.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = s.font == f.id, onClick = null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(f.label, fontFamily = f.family, fontWeight = FontWeight.Bold)
                    Text("سلام! این یک نمونه متن فارسی است. ۰۱۲۳۴۵۶۷۸۹", fontFamily = f.family, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    var scale by remember(s.scale) { mutableFloatStateOf(s.scale) }
    SectionTitle("اندازه‌ی نوشته‌ها: ${Fa.digits((scale * 100).toInt().toString())}٪")
    Slider(
        value = scale, onValueChange = { scale = it }, valueRange = 0.8f..1.6f, steps = 7,
        onValueChangeFinished = { scope.launch { app.settings.setScale(scale) } }
    )
    Text("نمونه: پیامک شما با موفقیت ارسال شد.", style = MaterialTheme.typography.bodyLarge)
}

@Composable
private fun DisplaySection(s: AppSettings, scope: kotlinx.coroutines.CoroutineScope, app: ir.payamak.app.App) {
    SectionTitle("تب‌ها و منوها")
    @Composable fun settingSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = change)
        }
    }
    settingSwitch("نمایش تب بایگانی در پیامک‌ها", s.showArchiveTab) { v -> scope.launch { app.settings.setArchiveTab(v) } }
    settingSwitch("نمایش تب مسدودشده در پیامک‌ها", s.showBlockedTab) { v -> scope.launch { app.settings.setBlockedTab(v) } }
    settingSwitch("نمایش منوی زمان‌بندی در نوار پایین", s.showScheduleNav) { v -> scope.launch { app.settings.setScheduleNav(v) } }
    settingSwitch("نمایش گزارش‌ها در تنظیمات", s.showReportsNav) { v -> scope.launch { app.settings.setReportsNav(v) } }

    SectionTitle("حرکات کشیدن (Swipe)")
    Text("تعیین کنید کشیدن هر گفتگو به چپ یا راست چه کاری انجام دهد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    @Composable fun swipeRow(label: String, value: Int, update: (Int) -> Unit) {
        var open by remember { mutableStateOf(false) }
        val opts = listOf("بایگانی" to Icons.Default.Archive, "سنجاق‌کردن" to Icons.Default.PushPin, "غیرفعال" to Icons.Default.Block)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Box {
                OutlinedButton(onClick = { open = true }) {
                    Icon(opts[value].second, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(opts[value].first)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    opts.forEachIndexed { i, (lbl, ic) ->
                        DropdownMenuItem(text = { Text(lbl) }, leadingIcon = { Icon(ic, null, Modifier.size(18.dp)) }, onClick = { open = false; update(i) })
                    }
                }
            }
        }
    }
    swipeRow("کشیدن به چپ", s.swipeLeft) { v -> scope.launch { app.settings.setSwipeLeft(v) } }
    swipeRow("کشیدن به راست", s.swipeRight) { v -> scope.launch { app.settings.setSwipeRight(v) } }

    SectionTitle("ارسال")
    settingSwitch("تأخیر ۵ ثانیه‌ای پیش از ارسال پیامک", s.delayedSend) { v -> scope.launch { app.settings.setDelayedSend(v) } }
}

@Composable
private fun BlockingSection(app: ir.payamak.app.App, scope: kotlinx.coroutines.CoroutineScope, onBlocklist: () -> Unit) {
    var checking by remember { mutableStateOf(false) }
    fun toast(m: String) = Toast.makeText(app, m, Toast.LENGTH_LONG).show()

    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("بررسی پیام‌های قبلی", style = MaterialTheme.typography.titleSmall)
            Text("همه‌ی پیامک‌های دریافتی قبلی با قوانین مسدودسازی تطبیق داده می‌شوند و پیامک‌های تبلیغاتی به تب «مسدود شده» می‌روند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(enabled = !checking, onClick = {
                scope.launch {
                    checking = true
                    val n = withContext(Dispatchers.IO) { try { app.sync.reapplyBlocking() } catch (e: Exception) { -1 } }
                    checking = false
                    toast(if (n < 0) "بررسی ناموفق بود" else if (n == 0) "پیام تبلیغاتی جدیدی پیدا نشد" else "${Fa.digits(n.toString())} پیام تبلیغاتی مسدود شد")
                }
            }) { Icon(Icons.Default.Shield, null); Spacer(Modifier.width(6.dp)); Text(if (checking) "در حال بررسی..." else "بررسی و مسدودکردن تبلیغات قبلی") }
            if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }

    OutlinedCard(onClick = onBlocklist, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Block, null); Spacer(Modifier.width(12.dp))
            Text("مدیریت قوانین مسدودسازی و لیست سفید", Modifier.weight(1f))
            Icon(Icons.Default.ChevronLeft, null)
        }
    }
}

@Composable
private fun TemplatesSection(app: ir.payamak.app.App, scope: kotlinx.coroutines.CoroutineScope) {
    val templates by app.db.extraDao().templates().collectAsState(initial = emptyList())
    var newTpl by remember { mutableStateOf("") }
    Text("${Fa.digits(templates.size.toString())} پیام ذخیره‌شده", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    templates.forEach { t ->
        Card {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t.text, Modifier.weight(1f))
                IconButton(onClick = { scope.launch { app.db.extraDao().deleteTemplate(t.id) } }) { Icon(Icons.Default.Delete, "حذف") }
            }
        }
    }
    OutlinedTextField(newTpl, { newTpl = it }, Modifier.fillMaxWidth(), minLines = 3, maxLines = 6, label = { Text("متن پیام جدید") })
    Button(onClick = {
        val value = newTpl.trim()
        if (value.isNotEmpty()) { scope.launch { app.db.extraDao().insertTemplate(Template(text = value)) }; newTpl = "" }
    }, enabled = newTpl.isNotBlank()) { Icon(Icons.Default.Add, null); Text("افزودن پیام") }
}

@Composable
private fun BackupSection(busy: Boolean, exporter: androidx.activity.compose.ManagedActivityResultLauncher<String, android.net.Uri?>, importer: androidx.activity.compose.ManagedActivityResultLauncher<Array<String>, android.net.Uri?>) {
    Text("پیامک‌های متنی در یک فایل JSON ذخیره یا از آن بازیابی می‌شوند. بازیابی، پیام‌های تکراری را نادیده می‌گیرد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = !busy, onClick = { exporter.launch("payamak-backup.json") }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Upload, null); Spacer(Modifier.width(6.dp)); Text("ذخیره‌ی پشتیبان")
        }
        OutlinedButton(enabled = !busy, onClick = { importer.launch(arrayOf("application/json", "*/*")) }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text("بازیابی")
        }
    }
}
