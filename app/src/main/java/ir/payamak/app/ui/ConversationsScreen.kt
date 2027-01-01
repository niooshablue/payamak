package ir.payamak.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import ir.payamak.app.app
import ir.payamak.app.data.AppSettings
import ir.payamak.app.data.BlockRule
import ir.payamak.app.data.ConversationRow
import ir.payamak.app.data.RuleKind
import ir.payamak.app.data.SmsType
import ir.payamak.app.sms.Fa
import ir.payamak.app.sms.Jalali
import ir.payamak.app.sms.Phone
import android.widget.Toast
import ir.payamak.app.sms.Repo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(vm: ListsVM, onOpen: (String, String) -> Unit, onSearch: () -> Unit, onNew: () -> Unit) {
    val app = LocalContext.current.app
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val sync by app.sync.state.collectAsState()
    val settings by app.settings.flow.collectAsState(initial = AppSettings())
    val visibleTabs = buildList {
        add(0 to "گفتگوها"); add(3 to "علاقه‌مندی")
        if (settings.showArchiveTab) add(1 to "بایگانی"); if (settings.showBlockedTab) add(2 to "مسدود شده")
    }
    LaunchedEffect(settings.showArchiveTab, settings.showBlockedTab) { if (visibleTabs.none { it.first == tab }) tab = 0 }
    var selected by remember { mutableStateOf<ConversationRow?>(null) }
    var confirmDelete by remember { mutableStateOf<ConversationRow?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var bulkMenu by remember { mutableStateOf(false) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var confirmBulkBlock by remember { mutableStateOf(false) }
    var confirmBulkWhitelist by remember { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    LaunchedEffect(tab) { selection = emptySet() }
    // کلید بازگشت گوشی: اول حالت انتخاب چندتایی لغو می‌شود، بعد به سطح بالاتر می‌رود.
    BackHandler(enabled = selecting) { selection = emptySet() }
    val scope = rememberCoroutineScope()
    val def = rememberDefaultState()

    Scaffold(
        contentWindowInsets = NoInsets,
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        if (selecting) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Checkbox(checked = true, onCheckedChange = null)
                            Text("${Fa.digits(selection.size.toString())} انتخاب شده", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        } else Text("پیامک‌ها")
                    },
                    navigationIcon = {
                        if (selecting) IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Default.Close, "لغو انتخاب") }
                    },
                    actions = {
                        if (selecting) {
                            IconButton(onClick = { bulkMenu = true }) { Icon(Icons.Default.MoreVert, "اقدام‌های دسته‌جمعی") }
                            IconButton(onClick = { confirmBulkBlock = true }) { Icon(Icons.Default.Block, "مسدودکردن", tint = MaterialTheme.colorScheme.error) }
                            IconButton(onClick = { confirmBulkDelete = true }) { Icon(Icons.Default.Delete, "حذف", tint = MaterialTheme.colorScheme.error) }
                            DropdownMenu(expanded = bulkMenu, onDismissRequest = { bulkMenu = false }) {
                                DropdownMenuItem(text = { Text("سنجاق‌کردن") }, onClick = { bulkMenu = false; scope.launch { selection.forEach { Repo.setPinned(app, it, true) } }; selection = emptySet() })
                                DropdownMenuItem(text = { Text("بایگانی") }, onClick = { bulkMenu = false; scope.launch { selection.forEach { Repo.setArchived(app, it, true) } }; selection = emptySet() })
                                DropdownMenuItem(text = { Text("افزودن به علاقه‌مندی‌ها") }, onClick = { bulkMenu = false; scope.launch { selection.forEach { Repo.setFavorite(app, it, true) } }; selection = emptySet() })
                                DropdownMenuItem(text = { Text("افزودن به لیست سفید") }, onClick = { bulkMenu = false; confirmBulkWhitelist = true })
                            }
                        } else {
                            IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "جستجو") }
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "بیشتر") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("علامت‌گذاری همه به‌عنوان خوانده") }, onClick = {
                                    menu = false; scope.launch { Repo.markAllRead(app) }
                                })
                            }
                        }
                    }
                )
                TabRow(selectedTabIndex = visibleTabs.indexOfFirst { it.first == tab }.coerceAtLeast(0)) {
                    visibleTabs.forEach { (value, label) -> Tab(selected = tab == value, onClick = { tab = value }, text = { Text(label) }) }
                }
                if (sync.running) {
                    val f = if (sync.total > 0) sync.done / sync.total.toFloat() else 0f
                    LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
                    Text(
                        "در حال بارگذاری پیام‌ها: ${Fa.digits(sync.done.toString())} از ${Fa.digits(sync.total.toString())}",
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNew, shape = CircleShape, modifier = Modifier.padding(bottom = 92.dp),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Default.Edit, "پیام جدید")
            }
        }
    ) { inner ->
        Column(Modifier.padding(inner).fillMaxSize()) {
            if (tab == 0) DefaultBanner(def)
            Box(Modifier.weight(1f)) {
                key(tab) {
                    val items = (when (tab) { 0 -> vm.conversations; 1 -> vm.archived; 2 -> vm.blocked; else -> vm.favorites }).collectAsLazyPagingItems()
                    val refresh = items.loadState.refresh
                    if (items.itemCount == 0 && refresh is LoadState.Loading && !sync.running) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else if (items.itemCount == 0 && refresh is LoadState.NotLoading && !sync.running) {
                        EmptyState(
                            when (tab) { 0 -> Icons.Default.Forum; 1 -> Icons.Default.Archive; 2 -> Icons.Default.Shield; else -> Icons.Default.Star },
                            when (tab) { 0 -> "هنوز پیامکی وجود ندارد"; 1 -> "گفتگوی بایگانی‌شده‌ای نیست"; 2 -> "پیامک مسدودشده‌ای نیست"; else -> "هنوز گفتگویی به علاقه‌مندی‌ها اضافه نشده" }
                        )
                    } else {
                        LazyColumn(contentPadding = PaddingValues(top = 4.dp, bottom = 118.dp)) {
                            if (tab == 2) item(key = "delete-all") { DeleteAllBlockedCard(onClick = { confirmDeleteAll = true }) }
                            items(count = items.itemCount, key = items.itemKey { it.threadKey }) { i ->
                                items[i]?.let { row ->
                                    val currentRow by rememberUpdatedState(row)
                                    val startAction by rememberUpdatedState(settings.swipeLeft)
                                    val endAction by rememberUpdatedState(settings.swipeRight)
                                    val archived = tab == 1
                                    val dismiss = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
                                        when {
                                            v == SwipeToDismissBoxValue.StartToEnd && startAction != 2 -> {
                                                val r = currentRow
                                                scope.launch {
                                                    if (startAction == 1) Repo.setPinned(app, r.threadKey, !r.pinned)
                                                    else Repo.setArchived(app, r.threadKey, !archived)
                                                }
                                                startAction == 0
                                            }
                                            v == SwipeToDismissBoxValue.EndToStart && endAction != 2 -> {
                                                val r = currentRow
                                                scope.launch {
                                                    if (endAction == 1) Repo.setPinned(app, r.threadKey, !r.pinned)
                                                    else Repo.setArchived(app, r.threadKey, !archived)
                                                }
                                                endAction == 0
                                            }
                                            else -> false
                                        }
                                    })
                                    SwipeToDismissBox(
                                        state = dismiss,
                                        modifier = Modifier.animateItem(),
                                        enableDismissFromStartToEnd = !selecting && tab != 2 && startAction != 2,
                                        enableDismissFromEndToStart = !selecting && tab != 2 && endAction != 2,
                                        backgroundContent = {
                                            val act = if (dismiss.targetValue == SwipeToDismissBoxValue.EndToStart) endAction else startAction
                                            val pin = act == 1
                                            Box(
                                                Modifier.fillMaxSize().background(
                                                    when {
                                                        pin -> MaterialTheme.colorScheme.tertiaryContainer
                                                        archived -> MaterialTheme.colorScheme.secondaryContainer
                                                        else -> MaterialTheme.colorScheme.primaryContainer
                                                    }
                                                ),
                                                contentAlignment = Alignment.Center
                                            ) { }
                                        }
                                    ) {
                                        ConversationItem(
                                            row, unreadStyle = row.unread > 0,
                                            itemColor = settings.listItemColor.takeIf { it != 0L }?.let { Color(it) } ?: Color.Transparent,
                                            selecting = selecting,
                                            isSelected = row.threadKey in selection,
                                            onClick = {
                                                if (selecting) selection = if (row.threadKey in selection) selection - row.threadKey else selection + row.threadKey
                                                else onOpen(row.threadKey, row.address)
                                            },
                                            onLong = { selection = if (row.threadKey in selection) selection - row.threadKey else selection + row.threadKey }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selected?.let { row ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(rememberContactName(row.address)) },
            text = {
                Column {
                    TextButton(onClick = { scope.launch { Repo.setFavorite(app, row.threadKey, !row.favorite) }; selected = null }) {
                        Text(if (row.favorite) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { scope.launch { Repo.setPinned(app, row.threadKey, !row.pinned) }; selected = null }) {
                        Text(if (row.pinned) "برداشتن سنجاق" else "سنجاق‌کردن")
                    }
                    TextButton(onClick = { scope.launch { Repo.setArchived(app, row.threadKey, tab != 1) }; selected = null }) {
                        Text(if (tab == 1) "خروج از بایگانی" else "بایگانی")
                    }
                    if (tab == 2 && Phone.isReplyable(row.address)) TextButton(onClick = {
                        scope.launch { Repo.whitelist(app, row.address) }
                        Toast.makeText(app, "به لیست سفید اضافه شد؛ پیامک‌های جدید این شماره دریافت می‌شود", Toast.LENGTH_LONG).show()
                        selected = null
                    }) { Text("افزودن به لیست سفید (دریافت مجدد پیامک‌ها)") }
                    TextButton(onClick = { confirmDelete = row; selected = null }) { Text("حذف گفتگو", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text("بستن") } }
        )
    }

    confirmDelete?.let { row ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("حذف گفتگو") },
            text = { Text(if (def.isDefault) "همه‌ی پیام‌های این گفتگو برای همیشه از گوشی حذف می‌شود." else "این گفتگو فقط از داخل این برنامه حذف می‌شود؛ برای حذف واقعی، برنامه را پیش‌فرض کنید.") },
            confirmButton = { TextButton(onClick = { scope.launch { Repo.deleteThread(app, row.threadKey) }; confirmDelete = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("انصراف") } }
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("حذف همه پیامک‌های مسدودشده") },
            text = {
                Text(
                    if (def.isDefault) "همه‌ی پیامک‌های مسدودشده برای همیشه از خود گوشی حذف می‌شوند و قابل بازگشت نیستند."
                    else "همه‌ی پیامک‌های مسدودشده از داخل این برنامه حذف می‌شوند؛ برای حذف واقعی از خود گوشی، برنامه را پیش‌فرض کنید."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAll = false
                    scope.launch {
                        val n = Repo.deleteAllBlocked(app)
                        Toast.makeText(app, "${Fa.digits(n.toString())} پیامک مسدودشده حذف شد", Toast.LENGTH_LONG).show()
                    }
                }) { Text("حذف همه", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("انصراف") } }
        )
    }

    if (confirmBulkDelete) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("حذف گفتگوهای انتخاب‌شده") },
            text = { Text(if (def.isDefault) "همه‌ی پیام‌های ${Fa.digits(selection.size.toString())} گفتگوی انتخاب‌شده برای همیشه از گوشی حذف می‌شود." else "${Fa.digits(selection.size.toString())} گفتگوی انتخاب‌شده فقط از داخل این برنامه حذف می‌شود؛ برای حذف واقعی، برنامه را پیش‌فرض کنید.") },
            confirmButton = {
                TextButton(onClick = {
                    val keys = selection
                    confirmBulkDelete = false; selection = emptySet()
                    scope.launch { keys.forEach { Repo.deleteThread(app, it) } }
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmBulkDelete = false }) { Text("انصراف") } }
        )
    }

    if (confirmBulkBlock || confirmBulkWhitelist) {
        val white = confirmBulkWhitelist
        AlertDialog(
            onDismissRequest = { confirmBulkBlock = false; confirmBulkWhitelist = false },
            title = { Text(if (white) "افزودن به لیست سفید" else "مسدودکردن شماره‌ها") },
            text = { Text(if (white) "پیامک‌های جدید این شماره‌ها همواره دریافت می‌شود، حتی اگر قاعده‌ای آن‌ها را مسدود کند." else "پیامک‌های جدید این شماره‌ها مسدود می‌شود و به تب «مسدود شده» می‌رود.") },
            confirmButton = {
                TextButton(onClick = {
                    val keys = selection
                    confirmBulkBlock = false; confirmBulkWhitelist = false; selection = emptySet()
                    scope.launch {
                        val addrs = keys.mapNotNull { k -> app.db.smsDao().addressFor(k) }.filter { Phone.isReplyable(it) }.distinct()
                        addrs.forEach { a ->
                            app.db.blockDao().insert(
                                if (white) BlockRule(pattern = a, kind = RuleKind.WHITELIST, note = "لیست سفید")
                                else BlockRule(pattern = a, kind = RuleKind.EXACT, note = "مسدود‌شده از لیست گفتگوها")
                            )
                            if (white) app.db.smsDao().unblockThread(Phone.normalize(a))
                        }
                        app.sync.reapplyBlocking()
                        Toast.makeText(app, if (white) "${Fa.digits(addrs.size.toString())} شماره به لیست سفید اضافه شد" else "${Fa.digits(addrs.size.toString())} شماره مسدود شد", Toast.LENGTH_LONG).show()
                    }
                }) { Text(if (white) "افزودن" else "مسدودکردن", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmBulkBlock = false; confirmBulkWhitelist = false }) { Text("انصراف") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationItem(row: ConversationRow, unreadStyle: Boolean, onClick: () -> Unit, onLong: () -> Unit, itemColor: Color = Color.Transparent, selecting: Boolean = false, isSelected: Boolean = false) {
    val name = rememberContactName(row.address)
    Row(
        Modifier.fillMaxWidth()
            .background(
                when {
                    isSelected -> if (itemColor == Color.Transparent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                  else itemColor.copy(alpha = 0.6f).compositeOver(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
                    else -> itemColor
                }
            )
            .combinedClickable(onClick = onClick, onLongClick = onLong).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (selecting) Checkbox(checked = isSelected, onCheckedChange = { onClick() })
        Avatar(name, 52.dp, row.address)
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.favorite) { Icon(Icons.Default.Star, null, Modifier.size(14.dp), tint = Color(0xFFF9A825)); Spacer(Modifier.width(4.dp)) }
                if (row.pinned) { Icon(Icons.Default.PushPin, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(4.dp)) }
                Text(
                    name, style = MaterialTheme.typography.titleMedium.phoneLtr(name), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = if (unreadStyle) FontWeight.Bold else FontWeight.SemiBold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (row.lastType == SmsType.SENT) {
                    StatusIcon(row.lastStatus, 14.dp); Spacer(Modifier.width(4.dp))
                    Text("شما: ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    row.lastBody.replace('\n', ' ').ifBlank { "📷 پیام چندرسانه‌ای" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                Jalali.smart(row.lastDate), style = MaterialTheme.typography.labelMedium,
                color = if (unreadStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
            if (row.unread > 0) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Text(
                        Fa.digits(row.unread.toString()),
                        Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun DeleteAllBlockedCard(onClick: () -> Unit) {
    val blockedMsgs by LocalContext.current.app.db.smsDao().blockedCount().collectAsState(initial = 0)
    if (blockedMsgs <= 0) return
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        onClick = onClick
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Default.DeleteSweep, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Column(Modifier.weight(1f)) {
                Text("حذف همه پیامک‌های مسدودشده", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onErrorContainer)
                Text(
                    "${Fa.digits(blockedMsgs.toString())} پیامک تبلیغاتی مسدودشده دارید",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                )
            }
            Icon(Icons.Default.ChevronLeft, null, tint = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}
