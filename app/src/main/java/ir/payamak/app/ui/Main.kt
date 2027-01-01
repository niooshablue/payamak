package ir.payamak.app.ui

import androidx.compose.runtime.saveable.rememberSaveable
import android.Manifest
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import ir.payamak.app.App
import ir.payamak.app.app
import ir.payamak.app.data.AppSettings
import ir.payamak.app.sms.ContactNames
import ir.payamak.app.sms.Fa
import ir.payamak.app.sms.Phone
import ir.payamak.app.sms.has
import ir.payamak.app.sms.vmFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

data class Target(val key: String, val address: String, val body: String)

object LaunchTarget { val flow = MutableStateFlow<Target?>(null) }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // هدف‌های ورودی (SENDTO/SEND/کلید نوتیفیکیشن) همیشه پردازش می‌شوند؛
        // مقایسه نمونه اینتنت جلوی پردازش مجدد در چرخش صفحه را می‌گیرد ولی اگر سیستم
        // اینتنت را دوباره تحویل دهد (مرگ پروسه)، دوباره اعمال می‌شود.
        handle(intent)
        setContent { AppRoot() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private var lastHandled: Intent? = null

    private fun handle(i: Intent?) {
        i ?: return
        // مقایسه نمونه اینتنت (به‌جای پرچم داخل اینتنت) تا در چرخش صفحه دوباره پردازش نشود
        // ولی پس از مرگ پروسه/تحویل دوباره اینتنت، حتماً پردازش انجام شود.
        if (i === lastHandled) return
        lastHandled = i
        val key = i.getStringExtra("key")
        if (key != null) { LaunchTarget.flow.value = Target(key, i.getStringExtra("address").orEmpty(), ""); return }
        when (i.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> {
                try {
                    val d = i.data ?: return
                    if (d.scheme !in listOf("sms", "smsto", "mms", "mmsto")) return
                    // برخی برنامه‌ها عدد را به‌صورت sms://num می‌فرستند؛ پسوند // را حذف می‌کنیم.
                    var ssp = d.schemeSpecificPart.orEmpty()
                    if (ssp.startsWith("//")) ssp = ssp.drop(2)
                    ssp = Uri.decode(ssp)
                    var num = ssp.substringBefore('?').substringBefore(',').trim()
                    if (num.isBlank()) num = d.path.orEmpty().trimStart('/')
                    // توجه: Uri.getQueryParameter روی URIهای غیرسلسله‌مراتبی مثل sms:0912…
                    // استثنای UnsupportedOperationException می‌دهد (علت کرش هنگام باز شدن
                    // از مخاطبین)؛ پارامتر body را دستی از رشته URI می‌خوانیم.
                    val body = i.getStringExtra("sms_body")
                        ?: i.getStringExtra(Intent.EXTRA_TEXT)
                        ?: run {
                            val query = d.toString().substringAfter('?', "")
                            query.split('&')
                                .firstOrNull { it.startsWith("body=") }
                                ?.let { Uri.decode(it.removePrefix("body=")) }
                                .orEmpty()
                        }
                    // حتی اگر شماره خالی باشد، به صفحه ارسال پیام می‌رویم نه لیست اصلی.
                    LaunchTarget.flow.value = Target(Phone.normalize(num), num, body)
                } catch (e: Exception) {
                    // هرگز به‌خاطر اینتنت مخاطبین کرش نکن؛ صفحه ارسال پیام خالی باز می‌شود.
                    LaunchTarget.flow.value = Target("", "", "")
                }
            }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { LaunchTarget.flow.value = Target("", "", it) }
        }
    }
}

val pagingCfg = PagingConfig(pageSize = 30, initialLoadSize = 60, enablePlaceholders = false)

class ListsVM(private val a: App) : ViewModel() {
    val conversations = Pager(pagingCfg) { a.db.smsDao().conversations(false, false) }.flow.cachedIn(viewModelScope)
    val archived = Pager(pagingCfg) { a.db.smsDao().conversations(false, true) }.flow.cachedIn(viewModelScope)
    val blocked = Pager(pagingCfg) { a.db.smsDao().conversations(true, false) }.flow.cachedIn(viewModelScope)
    val favorites = Pager(pagingCfg) { a.db.smsDao().favoriteConversations() }.flow.cachedIn(viewModelScope)
    val statusFilter = MutableStateFlow(-1)

    @OptIn(ExperimentalCoroutinesApi::class)
    val outgoing = statusFilter.flatMapLatest { s -> Pager(pagingCfg) { a.db.smsDao().outgoing(s) }.flow }.cachedIn(viewModelScope)
    val statusCounts = a.db.smsDao().statusCounts()
}

@Composable
fun AppRoot() {
    val app = LocalContext.current.app
    val settings by app.settings.flow.collectAsState(initial = AppSettings())
    PayamakTheme(settings) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                PermissionGate { AppNav() }
            }
        }
    }
}

private val permissions = arrayOf(
    Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS,
    Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CONTACTS, Manifest.permission.POST_NOTIFICATIONS
)

@Composable
fun PermissionGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    fun ok() = ctx.has(Manifest.permission.READ_SMS) && ctx.has(Manifest.permission.SEND_SMS)
    var granted by remember { mutableStateOf(ok()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = ok() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = ok() }

    if (granted) {
        val app = ctx.app
        LaunchedEffect(Unit) { ContactNames.load(ctx); app.sync.sync() }
        // بارگذاری اجباری مخاطبین در هر ON_RESUME: اگر نام یا تصویر مخاطبی در برنامه
        // مخاطبین عوض شود، به محض بازگشت به پیامک اینجا به‌روز می‌شود.
        LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { app.scope.launch { ContactNames.load(ctx, force = true); app.sync.sync() } }
        DisposableEffect(Unit) {
            val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) { app.scope.launch { app.sync.sync() } }
            }
            ctx.contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, obs)
            onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
        }
        content()
    } else {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Sms, null, Modifier.size(80.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text("به پیامک من خوش آمدید", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                "برای خواندن و ارسال پیامک، تشخیص سیم‌کارت‌ها، نمایش نام مخاطبین و اعلان پیام‌ها به دسترسی‌های زیر نیاز داریم. اطلاعات شما فقط روی همین دستگاه می‌ماند.",
                textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { launcher.launch(permissions) }) { Text("اعطای دسترسی‌ها") }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
            }) { Text("باز کردن تنظیمات برنامه") }
            Spacer(Modifier.height(8.dp))
            Text(
                "اگر برنامه را مستقیم از فایل APK نصب کرده‌اید و اندروید ۱۳ یا بالاتر دارید: در تنظیمات برنامه، منوی ⋮ بالا را بزنید و «Allow restricted settings» را بزنید، سپس دسترسی‌ها را بدهید.",
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.outline
            )
        }
    }
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val app = LocalContext.current.app
    val listsVm: ListsVM = viewModel(factory = vmFactory { ListsVM(app) })
    val newRoute = "new?num={num}&body={body}"

    fun openChat(key: String, address: String, body: String = "", popNew: Boolean = false) {
        nav.navigate("chat/${Uri.encode(key)}?address=${Uri.encode(address)}&body=${Uri.encode(body)}") {
            if (popNew) popUpTo(newRoute) { inclusive = true }
            launchSingleTop = true
        }
    }

    // مصرف هدف ورودی با کالکتور مستقیم روی Flow: هر Target در هر لحظه‌ای که تنظیم
    // شود (قبل یا بعد از اولین کامپوزیشن) قطعاً پردازش و ناوبری می‌شود؛ برخلاف
    // collectAsState+LaunchedEffect که در شروع سرد از مخاطبین ممکن بود نادیده گرفته شود.
    LaunchedEffect(Unit) {
        LaunchTarget.flow.collect { t ->
            if (t == null) return@collect
            LaunchTarget.flow.value = null
            runCatching {
                if (t.key.isEmpty()) {
                    nav.navigate("new?num=${Uri.encode(t.address)}&body=${Uri.encode(t.body)}")
                } else openChat(t.key, t.address, t.body)
            }
        }
    }

    NavHost(
        nav, startDestination = "main",
        enterTransition = { fadeIn(tween(240)) + scaleIn(initialScale = 0.94f, animationSpec = tween(240)) },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(240)) },
        popExitTransition = { fadeOut(tween(160)) + scaleOut(targetScale = 0.94f, animationSpec = tween(240)) }
    ) {
        composable("main") {
            MainScreen(listsVm, onOpen = { k, a -> openChat(k, a) }, onSearch = { nav.navigate("search") }, onNew = { nav.navigate("new") }, onReports = { nav.navigate("reports") })
        }
        composable(
            "chat/{key}?address={address}&body={body}",
            arguments = listOf(
                navArgument("key") { type = NavType.StringType },
                navArgument("address") { type = NavType.StringType; defaultValue = "" },
                navArgument("body") { type = NavType.StringType; defaultValue = "" }
            )
        ) { e ->
            ChatScreen(
                key = e.arguments?.getString("key").orEmpty(),
                address = e.arguments?.getString("address").orEmpty(),
                initialBody = e.arguments?.getString("body").orEmpty(),
                onBack = { nav.popBackStack() },
                onForward = { text -> nav.navigate("new?body=${Uri.encode(text)}") }
            )
        }
        composable("reports") { ReportsScreen(listsVm, onBack = { nav.popBackStack() }, onOpen = { k, a -> openChat(k, a) }) }
        composable("search") { SearchScreen(onBack = { nav.popBackStack() }, onOpen = { k, a -> openChat(k, a) }) }
        composable(
            newRoute,
            arguments = listOf(
                navArgument("num") { type = NavType.StringType; defaultValue = "" },
                navArgument("body") { type = NavType.StringType; defaultValue = "" }
            )
        ) { e ->
            val body = e.arguments?.getString("body").orEmpty()
            val prefillNum = e.arguments?.getString("num").orEmpty()
            NewMessageScreen(onBack = { nav.popBackStack() }, onGo = { num -> openChat(Phone.normalize(num), num, body, popNew = true) }, initialNum = prefillNum)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: ListsVM, onOpen: (String, String) -> Unit, onSearch: () -> Unit, onNew: () -> Unit, onReports: () -> Unit) {
    val app = LocalContext.current.app
    val settings by app.settings.flow.collectAsState(initial = AppSettings())
    val unreadTotal by app.db.smsDao().totalUnread().collectAsState(initial = 0)
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showBlocklist by rememberSaveable { mutableStateOf(false) }
    // کلید بازگشت گوشی: از زیرصفحه‌ها به لیست پیام‌ها برمی‌گردد؛ در لیست، برنامه بسته می‌شود.
    BackHandler(enabled = showBlocklist || tab != 0) {
        if (showBlocklist) showBlocklist = false else tab = 0
    }
    val items = buildList {
        add(Triple("گفتگوها", Icons.Default.Forum, 0))
        if (settings.showScheduleNav) add(Triple("زمان‌بندی", Icons.Default.Schedule, 1))
        add(Triple("تنظیمات", Icons.Default.Settings, 2))
    }
    Box(Modifier.fillMaxSize()) {
        when {
            showBlocklist -> BlocklistScreen(onBack = { showBlocklist = false })
            tab == 0 -> ConversationsScreen(vm, onOpen, onSearch, onNew)
            tab == 1 && settings.showScheduleNav -> ScheduledScreen()
            else -> SettingsScreen(onReports = onReports, onBlocklist = { showBlocklist = true })
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 3.dp,
                shadowElevation = 6.dp
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    items.forEach { (label, icon, i) ->
                        PillNavItem(label, icon, selected = !showBlocklist && tab == i, onClick = { tab = i; showBlocklist = false }, badge = if (label == "گفتگوها") unreadTotal else 0)
                    }
                }
            }
        }
    }
}

@Composable
private fun PillNavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit, badge: Int = 0) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (label == "گفتگوها" && badge > 0) {
            BadgedBox(badge = { Badge { Text(Fa.digits(badge.toString())) } }) { Icon(icon, label, tint = fg) }
        } else {
            Icon(icon, label, tint = fg)
        }
        androidx.compose.animation.AnimatedVisibility(selected) {
            Text(label, maxLines = 1, color = fg, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMessageScreen(onBack: () -> Unit, onGo: (String) -> Unit, initialNum: String = "") {
    val ctx = LocalContext.current
    var num by rememberSaveable { mutableStateOf(initialNum) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data ?: return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) num = it.getString(0).orEmpty()
            }
        } catch (_: Exception) {}
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("پیام جدید") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "بازگشت") }
        })
    }) { inner ->
        Column(Modifier.padding(inner).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = num, onValueChange = { num = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("شماره گیرنده") }, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.phoneLtr(num),
                leadingIcon = { Icon(Icons.Default.Phone, null) },
                trailingIcon = {
                    IconButton(onClick = {
                        picker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                    }) { Icon(Icons.Default.Contacts, "انتخاب از مخاطبین") }
                },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
            )
            Button(onClick = { onGo(num.trim()) }, enabled = Phone.isReplyable(num), modifier = Modifier.fillMaxWidth()) { Text("ادامه") }
        }
    }
}
