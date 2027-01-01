package ir.payamak.app.ui

import androidx.compose.runtime.saveable.rememberSaveable
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telephony.SmsMessage
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import ir.payamak.app.App
import ir.payamak.app.app
import ir.payamak.app.data.*
import ir.payamak.app.sms.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatVM(private val a: App, val key: String) : ViewModel() {
    val query = MutableStateFlow("")
    private val cfg = PagingConfig(pageSize = 30, initialLoadSize = 40, prefetchDistance = 20, enablePlaceholders = false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val messages = query.flatMapLatest { q ->
        val t = q.trim()
        if (t.isEmpty()) Pager(cfg) { a.db.smsDao().thread(key) }.flow
        else flow {
            delay(250)
            val esc = t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            emitAll(Pager(cfg) { a.db.smsDao().searchThread(key, esc) }.flow)
        }
    }.cachedIn(viewModelScope)

    init { viewModelScope.launch(Dispatchers.IO) { Repo.markRead(a, key); Notifier.cancel(a, key) } }
}

private fun toast(ctx: android.content.Context, msg: String) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show() }
}

private fun copy(ctx: android.content.Context, text: String, msg: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
    toast(ctx, msg)
}

private fun addToContacts(ctx: android.content.Context, number: String) {
    try {
        ctx.startActivity(Intent(ContactsContract.Intents.Insert.ACTION).apply {
            type = ContactsContract.RawContacts.CONTENT_ITEM_TYPE
            putExtra(ContactsContract.Intents.Insert.PHONE, number)
        })
    } catch (e: Exception) { toast(ctx, "برنامه‌ی مخاطبین پیدا نشد") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(key: String, address: String, initialBody: String, onBack: () -> Unit, onForward: (String) -> Unit) {
    val ctx = LocalContext.current
    val app = ctx.app
    val vm: ChatVM = viewModel(key = "chat$key", factory = vmFactory { ChatVM(app, key) })
    val items = vm.messages.collectAsLazyPagingItems()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val def = rememberDefaultState()
    val settings by app.settings.flow.collectAsState(initial = AppSettings())
    val blockRules by app.db.blockDao().all().collectAsState(initial = emptyList())
    var addr by remember { mutableStateOf(address) }
    val exactBlock = blockRules.firstOrNull { it.kind == RuleKind.EXACT && Phone.normalize(it.pattern) == Phone.normalize(addr) }
    val q by vm.query.collectAsState()

    LaunchedEffect(key) { if (addr.isBlank()) addr = app.db.smsDao().addressFor(key) ?: key }
    val name = rememberContactName(addr)
    val canReply = Phone.isReplyable(addr)
    val unknownNumber = canReply && name == addr
    val pref by app.db.extraDao().prefFlow(key).collectAsState(initial = null)
    val templates by app.db.extraDao().templates().collectAsState(initial = emptyList())

    val sims by produceState(emptyList<SimInfo>()) { value = withContext(Dispatchers.IO) { SimRepo.load(ctx) } }
    var subOverride by remember { mutableStateOf<Int?>(null) }
    val sub = subOverride ?: SimRepo.defaultSubId().takeIf { d -> sims.any { it.subId == d } } ?: sims.firstOrNull()?.subId ?: -1
    var text by rememberSaveable { mutableStateOf(initialBody) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showSchedule by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var tplMenu by remember { mutableStateOf(false) }
    var actionMsg by remember { mutableStateOf<SmsEntity?>(null) }
    var noteMsg by remember { mutableStateOf<SmsEntity?>(null) }
    var detailMsg by remember { mutableStateOf<SmsEntity?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingSend by remember { mutableStateOf<String?>(null) }
    var countdown by remember { mutableIntStateOf(5) }
    // کلید بازگشت گوشی: اول از حالت جستجو خارج می‌شود، بعد به لیست برمی‌گردد.
    BackHandler(enabled = searching) {
        searching = false
        vm.query.value = ""
    }

    val newestId = if (items.itemCount > 0) items.peek(0)?.id else null
    val atBottom = listState.firstVisibleItemIndex == 0
    var firstLoad by rememberSaveable { mutableStateOf(true) }
    var scrollNext by remember { mutableStateOf(false) }
    var seenId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(atBottom) { if (atBottom) seenId = newestId }
    val hasNew = newestId != null && !atBottom && seenId != null && newestId != seenId
    LaunchedEffect(newestId) {
        if (newestId != null) {
            if (firstLoad || scrollNext || listState.firstVisibleItemIndex <= 1) {
                listState.scrollToItem(0)
                firstLoad = false
                scrollNext = false
                seenId = newestId
            }
            withContext(Dispatchers.IO) { Repo.markRead(app, key) }
        }
    }

    fun sendNow(body: String) {
        if (!ctx.has(Manifest.permission.SEND_SMS)) { toast(ctx, "دسترسی ارسال پیامک داده نشده است"); return }
        scrollNext = true
        app.scope.launch { try { SmsSender.send(app, addr, body, sub) } catch (e: Exception) { toast(ctx, "ارسال پیامک ناموفق بود") } }
    }
    fun doSend() {
        val body = text.trim()
        if (body.isEmpty() || !canReply) return
        text = ""
        if (settings.delayedSend) { pendingSend = body; countdown = 5 }
        else sendNow(body)
    }
    LaunchedEffect(pendingSend) {
        if (pendingSend != null) {
            for (n in 5 downTo 1) { countdown = n; delay(1000) }
            val ready = pendingSend
            pendingSend = null
            if (ready != null) sendNow(ready)
        }
    }

    Scaffold(
        contentWindowInsets = NoInsets,
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        TextField(
                            value = q, onValueChange = { vm.query.value = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("جستجو در پیام‌های ${name}") },
                            colors = TextFieldDefaults.colors(focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent)
                        )
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Avatar(name, 38.dp, addr)
                        Column {
                            Text(name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                            if (name != addr) Text(addr, style = MaterialTheme.typography.labelSmall.phoneLtr(addr), color = MaterialTheme.colorScheme.outline)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { if (searching) { searching = false; vm.query.value = "" } else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
                },
                actions = {
                    if (searching) {
                        if (q.isNotEmpty()) IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Default.Close, "پاک‌کردن") }
                    } else {
                        if (canReply && !addr.matches(Regex("^[A-Za-z].*"))) IconButton(onClick = {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:$addr"))) }
                        }) { Icon(Icons.Default.Call, "تماس با مخاطب") }
                        IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "جستجو در این گفتگو") }
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "بیشتر") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            val pinned = pref?.pinned == true; val arch = pref?.archived == true
                            if (unknownNumber) DropdownMenuItem(text = { Text("افزودن به مخاطبین") }, onClick = { menu = false; addToContacts(ctx, addr) })
                            DropdownMenuItem(text = { Text(if (pinned) "برداشتن سنجاق" else "سنجاق‌کردن") }, onClick = { menu = false; scope.launch { Repo.setPinned(app, key, !pinned) } })
                            DropdownMenuItem(text = { Text(if (arch) "خروج از بایگانی" else "بایگانی") }, onClick = { menu = false; scope.launch { Repo.setArchived(app, key, !arch) } })
                            DropdownMenuItem(text = { Text(if (exactBlock != null) "خارج‌کردن از فهرست مسدودها" else "مسدودکردن این شماره") }, onClick = {
                                menu = false
                                app.scope.launch {
                                    if (exactBlock != null) app.db.blockDao().delete(exactBlock)
                                    else app.db.blockDao().insert(BlockRule(pattern = addr, kind = RuleKind.EXACT, note = "مسدود‌شده از داخل گفتگو"))
                                    app.sync.reapplyBlocking()
                                }
                                toast(ctx, if (exactBlock != null) "شماره از مسدودی خارج شد" else "شماره مسدود شد")
                            })
                            DropdownMenuItem(text = { Text(if (pref?.favorite == true) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها") }, onClick = {
                                menu = false; scope.launch { Repo.setFavorite(app, key, pref?.favorite != true) }
                            })
                            if (canReply) DropdownMenuItem(text = { Text("افزودن به لیست سفید (همیشه دریافت)") }, onClick = {
                                menu = false
                                app.scope.launch { Repo.whitelist(app, addr) }
                                toast(ctx, "به لیست سفید اضافه شد؛ پیامک‌های جدید این شماره دریافت می‌شود")
                            })
                            DropdownMenuItem(text = { Text("کپی کل گفتگو") }, onClick = {
                                menu = false
                                scope.launch {
                                    val msgs = withContext(Dispatchers.IO) { app.db.smsDao().threadAll(key) }
                                    if (msgs.isEmpty()) {
                                        toast(ctx, "پیامی برای کپی وجود ندارد")
                                        return@launch
                                    }
                                    val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
                                    val sb = StringBuilder()
                                    msgs.forEach { m ->
                                        val who = if (m.type == SmsType.SENT) "من" else name
                                        sb.append('[').append(fmt.format(Date(m.date))).append("] ")
                                            .append(who).append(": ").append(m.body.trim()).append('\n')
                                    }
                                    copy(ctx, sb.toString().trim(), "کل گفتگو کپی شد (${msgs.size} پیام)")
                                }
                            })
                            DropdownMenuItem(text = { Text("حذف گفتگو") }, onClick = { menu = false; confirmDelete = true })
                        }
                    }
                }
            )
        }
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f)) {
                if (searching && q.isNotBlank() && items.itemCount == 0) EmptyState(Icons.Default.SearchOff, "نتیجه‌ای پیدا نشد")
                LazyColumn(Modifier.fillMaxSize(), state = listState, reverseLayout = true, contentPadding = PaddingValues(vertical = 8.dp)) {
                    if (pendingSend != null) {
                        item(key = "pending-send") {
                            PendingSendBubble(
                                body = pendingSend.orEmpty(),
                                countdown = countdown,
                                settings = settings,
                                onCancel = { text = pendingSend.orEmpty(); pendingSend = null }
                            )
                        }
                    }
                    items(count = items.itemCount, key = items.itemKey { it.id }) { i ->
                        val m = items[i] ?: return@items
                        val older = if (!searching && i + 1 < items.itemCount) items.peek(i + 1) else null
                        Column(Modifier.animateItem()) {
                            // هدر تاریخ بالای اولین (قدیمی‌ترین) پیام همان روز نمایش داده می‌شود؛
                            // در reverseLayout، ایندکس i+1 پیام قدیمی‌تر است و اگر روزش فرق کند،
                            // این پیام اولین پیام روز خودش است.
                            if (!searching && (older == null || Jalali.dayKey(older.date) != Jalali.dayKey(m.date))) DayHeader(m.date)
                            Bubble(
                                m, sims, hl = if (searching) q else "", settings = settings,
                                onLong = { actionMsg = m },
                                onRetry = {
                                    app.scope.launch {
                                        Repo.deleteMessage(app, m)
                                        try { SmsSender.send(app, m.address, m.body, m.subId) } catch (_: Exception) {}
                                    }
                                }
                            )
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = !atBottom,
                    enter = fadeIn() + scaleIn(initialScale = 0.8f),
                    exit = fadeOut() + scaleOut(targetScale = 0.8f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(12.dp)
                ) {
                    Surface(
                        onClick = { scope.launch { listState.animateScrollToItem(0) } },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 3.dp,
                        shadowElevation = 3.dp
                    ) {
                        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.KeyboardArrowDown, "رفتن به آخرین پیام‌ها", tint = MaterialTheme.colorScheme.primary)
                            if (hasNew) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).size(10.dp)
                                ) {}
                            }
                        }
                    }
                }
            }
            if (searching) {
                // در حالت جستجو نوار ارسال نمایش داده نمی‌شود
            } else if (canReply) {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.navigationBarsPadding().padding(vertical = 6.dp)) {
                        SimChooser(sims, sub) { subOverride = it }
                        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Bottom) {
                            Box {
                                IconButton(onClick = { tplMenu = true }) { Icon(Icons.Default.Bolt, "پیام‌های آماده") }
                                DropdownMenu(expanded = tplMenu, onDismissRequest = { tplMenu = false }) {
                                    if (templates.isEmpty()) DropdownMenuItem(text = { Text("قالبی ثبت نشده (از تنظیمات اضافه کنید)") }, onClick = { tplMenu = false })
                                    templates.forEach { t ->
                                        DropdownMenuItem(text = { Text(t.text, maxLines = 1) }, onClick = { text = if (text.isBlank()) t.text else text + " " + t.text; tplMenu = false })
                                    }
                                }
                            }
                            TextField(
                                value = text, onValueChange = { text = it }, modifier = Modifier.weight(1f),
                                placeholder = { Text("پیامک...", color = MaterialTheme.colorScheme.outline) },
                                minLines = 1, maxLines = 6, shape = RoundedCornerShape(24.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                    disabledIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
                                )
                            )
                            IconButton(onClick = { showSchedule = true }) { Icon(Icons.Default.AlarmAdd, "ارسال زمان‌دار") }
                            FilledIconButton(
                                onClick = ::doSend, enabled = text.isNotBlank(), shape = CircleShape,
                                modifier = Modifier.padding(start = 2.dp, bottom = 2.dp).size(52.dp)
                            ) { Icon(Icons.AutoMirrored.Filled.Send, "ارسال") }
                        }
                        if (text.isNotEmpty()) {
                            val calc = remember(text) { try { SmsMessage.calculateLength(text, false) } catch (e: Exception) { intArrayOf(1, text.length, 0, 0) } }
                            Text(
                                "${Fa.digits(calc[2].toString())} نویسه‌ی باقی‌مانده · ${Fa.digits(calc[0].toString())} پیامک",
                                Modifier.padding(horizontal = 56.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            } else {
                Surface(tonalElevation = 3.dp) {
                    Text("به این فرستنده نمی‌توان پاسخ داد.", Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    if (showSchedule) {
        ScheduleDialog(
            initial = null, presetAddress = addr, presetBody = text, sims = sims, defaultSub = sub,
            onDismiss = { showSchedule = false },
            onSave = { a, b, s, t ->
                showSchedule = false; text = ""
                saveSchedule(ctx, ScheduledSms(address = a, body = b, subId = s, triggerAt = t))
                toast(ctx, "پیام برای ${Jalali.dateTime(t)} زمان‌بندی شد")
            }
        )
    }

    actionMsg?.let { m ->
        MessageActionSheet(
            m,
            showAddContact = unknownNumber,
            onDismiss = { actionMsg = null },
            onCopy = { copy(ctx, m.body, "متن کپی شد"); actionMsg = null },
            onDetails = { detailMsg = m; actionMsg = null },
            onNote = { noteMsg = m; actionMsg = null },
            onForward = { onForward(m.body); actionMsg = null },
            onAddContact = { addToContacts(ctx, addr); actionMsg = null },
            onDelete = { scope.launch { Repo.deleteMessage(app, m) }; actionMsg = null }
        )
    }

    detailMsg?.let { m ->
        MessageDetails(m, name, sims, unknownNumber, onAddContact = { addToContacts(ctx, m.address) }, onClose = { detailMsg = null })
    }

    noteMsg?.let { m -> NoteEditor(m, onDone = { noteMsg = null }) }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف گفتگو") },
            text = { Text(if (def.isDefault) "همه‌ی پیام‌های این گفتگو برای همیشه از گوشی حذف می‌شود." else "این گفتگو فقط از داخل این برنامه حذف می‌شود.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { Repo.deleteThread(app, key) }; onBack() }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } }
        )
    }
}

@Composable
private fun MessageDetails(m: SmsEntity, name: String, sims: List<SimInfo>, unknown: Boolean, onAddContact: () -> Unit, onClose: () -> Unit) {
    val out = m.type == SmsType.SENT
    val greg = remember(m.date) { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(m.date)) }
    val calc = remember(m.body) { try { SmsMessage.calculateLength(m.body, false) } catch (e: Exception) { intArrayOf(1, m.body.length, 0, 0) } }
    @Composable fun row(k: String, v: String) {
        Column(Modifier.padding(vertical = 4.dp)) {
            Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
            Text(v, style = MaterialTheme.typography.bodyMedium)
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("جزئیات پیام") },
        text = {
            Column {
                PhoneValueRow(if (out) "گیرنده" else "فرستنده", if (name != m.address) "$name (${m.address})" else m.address, m.address)
                row("نوع", if (out) "ارسالی" else "دریافتی")
                row("زمان", "${Jalali.dateLong(m.date)} ${Jalali.time(m.date)}  ·  $greg")
                simName(sims, m.subId)?.let { row("سیم‌کارت", it) }
                row("طول پیام", "${Fa.digits(m.body.length.toString())} نویسه · ${Fa.digits(calc[0].toString())} پیامک")
                if (out) {
                    row("وضعیت", statusLabel(m.status))
                    m.sentAt?.takeIf { it > 0 }?.let { row("زمان ارسال به شبکه", Jalali.dateTime(it)) }
                    m.deliveredAt?.takeIf { it > 0 }?.let { row("زمان گزارش تحویل", Jalali.dateTime(it)) }
                }
                if (m.isBlocked) row("وضعیت مسدودی", "به‌عنوان تبلیغاتی مسدود شده است")
                if (unknown) TextButton(onClick = onAddContact, contentPadding = PaddingValues(0.dp)) {
                    Icon(Icons.Default.PersonAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("افزودن شماره به مخاطبین")
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("بستن") } }
    )
}

private val urlRegex = Regex("(?:https?://|www\\.)[^\\s،؛!؟)\\]}]+|[A-Za-z0-9-]+\\.(?:ir|com|net|org|io|app|dev|co)(?:/[^\\s،؛!؟)\\]}]*)?")

private fun linkified(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    urlRegex.findAll(text).forEach { m ->
        addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), m.range.first, m.range.last + 1)
        addStringAnnotation("URL", m.value, m.range.first, m.range.last + 1)
    }
}

@Composable
private fun MessageText(text: String, query: String, fg: Color, linkColor: Color, hlBg: Color, style: androidx.compose.ui.text.TextStyle, onLong: () -> Unit) {
    val ctx = LocalContext.current
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val annotated = if (query.isBlank()) linkified(text, linkColor) else highlight(text, query, hlBg)
    Text(
        annotated, style = style, onTextLayout = { layout = it },
        modifier = Modifier.pointerInput(text, query) {
            detectTapGestures(
                onTap = { pos ->
                    if (query.isBlank()) {
                        val l = layout ?: return@detectTapGestures
                        val off = l.getOffsetForPosition(pos)
                        val url = annotated.getStringAnnotations("URL", off, off).firstOrNull()?.item ?: return@detectTapGestures
                        val target = if (url.startsWith("http")) url else "https://$url"
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(target)))
                        } catch (e: Exception) { toast(ctx, "مرورگری برای باز کردن لینک پیدا نشد") }
                    }
                },
                onLongPress = { onLong() }
            )
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MessageActionSheet(
    m: SmsEntity,
    showAddContact: Boolean,
    onDismiss: () -> Unit,
    onCopy: () -> Unit,
    onDetails: () -> Unit,
    onNote: () -> Unit,
    onForward: () -> Unit,
    onAddContact: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Text(
                    m.body, Modifier.padding(12.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(16.dp))
            val actions = buildList {
                add(Triple(Icons.Default.ContentCopy, "کپی متن", onCopy))
                add(Triple(Icons.Default.Info, "جزئیات", onDetails))
                add(Triple(Icons.Default.EditNote, "یادداشت", onNote))
                add(Triple(Icons.Default.Share, "ارسال به دیگری", onForward))
                if (showAddContact) add(Triple(Icons.Default.PersonAdd, "افزودن به مخاطبین", onAddContact))
            }
            actions.chunked(4).forEach { rowActions ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    rowActions.forEach { (icon, label, action) ->
                        Column(
                            Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = action).padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
                            }
                            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onDelete).padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.errorContainer) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.onErrorContainer) }
                    }
                    Text("حذف پیام", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun NoteEditor(m: SmsEntity, onDone: () -> Unit) {
    val app = LocalContext.current.app
    val existing by remember(m.id) { app.db.noteDao().watch(m.id) }.collectAsState(initial = null)
    var text by remember { mutableStateOf("") }
    LaunchedEffect(existing) { if (text.isEmpty() && existing != null) text = existing!!.note }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("یادداشت پیام") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(m.body, maxLines = 3, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5, label = { Text("متن یادداشت") })
                if (existing != null) TextButton(onClick = { app.scope.launch { app.db.noteDao().delete(m.id) }; onDone() }) { Text("حذف یادداشت", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val v = text.trim()
                app.scope.launch { if (v.isEmpty()) app.db.noteDao().delete(m.id) else app.db.noteDao().upsert(MessageNote(m.id, v)) }
                onDone()
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("انصراف") } }
    )
}

@Composable
private fun DayHeader(ts: Long) {
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Text(Jalali.dayHeader(ts), Modifier.padding(horizontal = 12.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** حباب پیام در حال انتظار ارسال (تأخیر ۵ ثانیه‌ای): متن پیام + ساعت + پروگرس دایره‌ای با دکمه لغو در وسط. */
@Composable
fun PendingSendBubble(body: String, countdown: Int, settings: AppSettings, onCancel: () -> Unit) {
    val custom = settings.bubbleOutColor.takeIf { it != 0L }?.let(::Color)
    val bg = custom ?: MaterialTheme.colorScheme.primary
    val fg = if (custom != null) readableOn(custom) else MaterialTheme.colorScheme.onPrimary
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.Start) {
        Surface(color = bg, contentColor = fg, shape = bubbleShapeFor(LocalDesign.current, true)) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 300.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f, fill = false)) {
                    Text(body, style = MaterialTheme.typography.bodyLarge, color = fg)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "ارسال تا ${Fa.digits(countdown.toString())} ثانیه دیگر",
                        style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.75f)
                    )
                }
                Icon(Icons.Default.Schedule, null, Modifier.size(18.dp), tint = fg.copy(alpha = 0.85f))
                Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        progress = { (6 - countdown) / 5f },
                        modifier = Modifier.fillMaxSize(),
                        color = fg,
                        trackColor = fg.copy(alpha = 0.25f),
                        strokeWidth = 3.dp
                    )
                    IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, "لغو ارسال", Modifier.size(20.dp), tint = fg)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Bubble(m: SmsEntity, sims: List<SimInfo>, hl: String, settings: AppSettings, onLong: () -> Unit, onRetry: () -> Unit) {
    val ctx = LocalContext.current
    val out = m.type == SmsType.SENT
    val customBubble = (if (out) settings.bubbleOutColor else settings.bubbleInColor).takeIf { it != 0L }?.let(::Color)
    val bg = customBubble ?: if (out) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (customBubble != null) readableOn(customBubble)
             else if (out) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val shape = bubbleShapeFor(LocalDesign.current, out)
    val code = remember(m.id, m.body) { if (!out) Otp.find(m.body) else null }
    val hlColor = MaterialTheme.colorScheme.tertiaryContainer
    val app = ctx.app
    val note by remember(m.id) { app.db.noteDao().watch(m.id) }.collectAsState(initial = null)

    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = if (out) Arrangement.Start else Arrangement.End) {
        Surface(color = bg, contentColor = fg, shape = shape, modifier = Modifier.widthIn(max = 320.dp).combinedClickable(onClick = {}, onLongClick = onLong)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                MessageText(m.body, hl, fg, if (out) fg else readableOn(bg).copy(alpha = 0.85f), hlColor, MaterialTheme.typography.bodyLarge, onLong)
                code?.let {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        onClick = { copy(ctx, it, "کد کپی شد") },
                        shape = RoundedCornerShape(12.dp),
                        color = fg.copy(alpha = 0.15f),
                        contentColor = fg
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.ContentCopy, null, Modifier.size(14.dp))
                            Text("کپی کد ${Fa.digits(it)}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                note?.let { n ->
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (out) fg.copy(alpha = 0.18f) else MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = if (out) fg else MaterialTheme.colorScheme.onTertiaryContainer
                    ) {
                        Text("📌 ${n.note}", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (hl.isNotBlank()) Jalali.dateTime(m.date) else Jalali.time(m.date), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                    simName(sims, m.subId)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f)) }
                    if (out) StatusIcon(m.status)
                    if (out && m.status != Status.PENDING) Text(statusLabel(m.status), style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.7f))
                }
                if (out && m.status == Status.FAILED) TextButton(onClick = onRetry, contentPadding = PaddingValues(0.dp), colors = ButtonDefaults.textButtonColors(contentColor = fg)) { Text("تلاش مجدد") }
            }
        }
    }
}
