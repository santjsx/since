package local.since

import android.content.Intent
import android.database.sqlite.SQLiteConstraintException
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    var destination by mutableStateOf("")
    var resumed by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destination = intent.getStringExtra("id").orEmpty()
    }

    override fun onResume() {
        super.onResume()
        resumed++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            destination = intent.getStringExtra("id").orEmpty()
        }
        setContent { SinceApp(this) }
    }
}

data class Feedback(
    val msg: String,
    val action: String = "",
    val duration: Long = 4500L,
    val run: () -> Unit = {}
)

typealias Commit = (String, () -> Unit, () -> Unit) -> Unit

@Composable
fun SinceApp(host: MainActivity) {
    val store = remember { Store.get(host) }
    val ota = remember { OtaUpdater.get(host) }
    val otaState by ota.state.collectAsState()
    val prefs = store.prefs
    var theme by rememberSaveable { mutableStateOf(prefs.getString("theme", "System") ?: "System") }

    SinceTheme(theme) {
        val isDark = extraColors.isDark
        SideEffect {
            WindowCompat.getInsetsController(host.window, host.window.decorView).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }

        var tab by rememberSaveable { mutableIntStateOf(0) }
        var detail by rememberSaveable { mutableStateOf("") }
        var page by rememberSaveable { mutableStateOf("") }
        var selected by rememberSaveable { mutableStateOf("") }
        var seed by rememberSaveable { mutableStateOf("") }
        var query by rememberSaveable { mutableStateOf("") }
        var search by rememberSaveable { mutableStateOf(false) }
        var filter by rememberSaveable { mutableIntStateOf(0) }
        var owner by rememberSaveable { mutableStateOf("") }
        var from by rememberSaveable { mutableStateOf("") }
        var to by rememberSaveable { mutableStateOf("") }
        var limit by rememberSaveable { mutableIntStateOf(50) }

        val homeState = rememberLazyListState()
        val historyState = rememberLazyListState()
        val settingsState = rememberScrollState()
        val scope = rememberCoroutineScope()
        val lifecycleOwner = LocalLifecycleOwner.current

        var rows by remember { mutableStateOf<List<Row>?>(null) }
        var historyEntries by remember { mutableStateOf<List<Entry>?>(null) }
        var detailEntriesMap by remember { mutableStateOf<Map<String, List<Entry>>>(emptyMap()) }
        var clock by remember { mutableLongStateOf(now()) }
        var busy by remember { mutableStateOf(false) }
        var failure by remember { mutableStateOf(false) }
        var refresh by remember { mutableIntStateOf(0) }
        var feedback by remember { mutableStateOf<Feedback?>(null) }
        var allowed by remember { mutableStateOf(false) }

        val version by store.changes.collectAsState()
        val resume = host.resumed
        val target = host.destination

        LaunchedEffect(Unit) {
            ota.checkForUpdates(manual = false)
        }

        LaunchedEffect(resume) {
            ota.onHostResume()
        }

        LaunchedEffect(target) {
            if (target.isNotEmpty()) {
                tab = 0
                detail = target
                page = ""
                host.destination = ""
            }
        }

        LaunchedEffect(resume, refresh) {
            allowed = host.allowed()
            withContext(Dispatchers.IO) { store.reconcile() }
        }

        LaunchedEffect(version, resume, refresh) {
            try {
                val loadedRows = withContext(Dispatchers.IO) { store.rows() }
                rows = loadedRows
                failure = false
                clock = now()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = true
            }
        }

        // Load History separately and keep previous results visible during refresh (zero empty flash).
        LaunchedEffect(version, resume, refresh, owner, from, to, limit) {
            try {
                val loadedHistory = withContext(Dispatchers.IO) {
                    store.history(owner, from.date(), to.date(), limit + 1)
                }
                historyEntries = loadedHistory
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep prior list visible on transient error.
            }
        }

        // Cache Detail recent entries per activity ID so reopening any Detail screen never flashes.
        LaunchedEffect(version, resume, refresh, detail) {
            if (detail.isEmpty()) return@LaunchedEffect
            try {
                val loadedDetail = withContext(Dispatchers.IO) {
                    store.history(detail, limit = 13)
                }
                detailEntriesMap = detailEntriesMap + (detail to loadedDetail)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep prior entries visible on transient error.
            }
        }

        // Single shared foreground clock aligned precisely to the next visible display change.
        // Pauses cleanly when app is backgrounded (zero idle polling per PRD 04/09).
        LaunchedEffect(lifecycleOwner, rows, version) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val currentNow = now()
                    clock = currentNow
                    val waitMs = nextClockTickDelayMs(rows.orEmpty(), currentNow)
                    delay(waitMs)
                }
            }
        }

        LaunchedEffect(feedback) {
            feedback?.let {
                delay(it.duration)
                feedback = null
            }
        }

        fun back() {
            when {
                page.isNotEmpty() -> page = ""
                detail.isNotEmpty() -> detail = ""
                tab != 0 -> tab = 0
                search -> {
                    search = false
                    query = ""
                }
            }
        }

        BackHandler(page.isNotEmpty() || detail.isNotEmpty() || tab != 0 || search) { back() }

        fun commit(message: String, write: () -> Unit, after: () -> Unit) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { write() }
                    feedback = if (message.isEmpty()) null else Feedback(message)
                    after()
                    launch(Dispatchers.IO) { store.reconcile() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: EntryChangedException) {
                    feedback = Feedback(e.message ?: "Entry changed. Review History.", "Open", 8_000L) {
                        selected = e.entryId
                        page = "entry"
                    }
                } catch (e: Exception) {
                    val reason = when (e) {
                        is IllegalArgumentException -> e.message ?: "Check your input"
                        is SQLiteConstraintException -> "Already logged at this time. Edit it in History."
                        else -> "Couldn’t save. Check storage or file."
                    }
                    feedback = Feedback(reason, "Retry", 8_000L) { commit(message, write, after) }
                } finally {
                    busy = false
                }
            }
        }

        val accessibility = LocalAccessibilityManager.current
        val view = LocalView.current

        fun log(a: Tracker, e: Entry? = null) {
            val req = uuid()
            val ttl = accessibility?.calculateRecommendedTimeoutMillis(8_000L, true, true, true) ?: 8_000L
            val wasInDue = filter == 1 && rows.orEmpty().find { it.a.id == a.id }?.let {
                it.group(clock.day()) <= 1
            } == true
            val willLeaveDue = wasInDue && e == null && a.every > 0
            val msg = if (willLeaveDue) {
                "${a.name} logged · moved out of Due"
            } else {
                "${a.name} logged"
            }
            commit("", { store.log(a, req, e, ttl) }) {
                if (page == "earlier" && selected == a.id) page = ""
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                feedback = Feedback(msg, "Undo", ttl) {
                    commit("Log undone", { store.undo(req) }, {})
                }
            }
        }

        fun add(name: String) {
            seed = name
            page = "add"
        }

        val list = rows.orEmpty()
        val activeRows = remember(list) { list.filterNot { it.a.archived } }
        val current = list.find { it.a.id == detail }
        val detailEntries = detailEntriesMap[detail].orEmpty()
        val safeHistory = historyEntries.orEmpty()
        val isRoot = page.isEmpty() && detail.isEmpty()
        val animEnabled = LocalAnimationsEnabled.current
        var lastFeedback by remember { mutableStateOf<Feedback?>(null) }
        LaunchedEffect(feedback) {
            if (feedback != null) lastFeedback = feedback
        }

        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(colors.background)
        ) {
            val isWide = maxWidth >= 720.dp
            val showNavBar = isRoot || (isWide && page.isEmpty() && tab == 0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .imePadding()
            ) {
                val routeKey = when {
                    failure -> "error"
                    rows == null -> "loading"
                    page.isNotEmpty() -> "page:$page"
                    isWide && tab == 0 -> "wide:home"
                    detail.isNotEmpty() -> "detail"
                    else -> "tab:$tab"
                }

                // Route content occupies one steady full-size viewport — never resizes when nav bar hides/shows.
                AnimatedContent(
                    targetState = routeKey,
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                    transitionSpec = {
                        if (!animEnabled) {
                            (fadeIn(tween(0)) togetherWith fadeOut(tween(0)))
                                .using(SizeTransform(clip = false))
                        } else {
                            val isPush = targetState.startsWith("page:") || targetState == "detail"
                            val isPop = initialState.startsWith("page:") || initialState == "detail"
                            val spec = when {
                                isPush -> {
                                    (slideInHorizontally(
                                        tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut)
                                    ) { it / 16 } + fadeIn(tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut))) togetherWith
                                        (slideOutHorizontally(
                                            tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut)
                                        ) { -it / 28 } + fadeOut(tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut)))
                                }
                                isPop -> {
                                    (slideInHorizontally(
                                        tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut)
                                    ) { -it / 28 } + fadeIn(tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut))) togetherWith
                                        (slideOutHorizontally(
                                            tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut)
                                        ) { it / 16 } + fadeOut(tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut)))
                                }
                                else -> {
                                    fadeIn(tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut)) togetherWith
                                        fadeOut(tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut))
                                }
                            }
                            spec.using(SizeTransform(clip = false))
                        }
                    },
                    label = "routeTransition"
                ) { key ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        when (key) {
                            "error" -> {
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = 460.dp)
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                        .then(pad),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    Heading("Can’t open history")
                                    Spacer(Modifier.height(10.dp))
                                    Meta("Your saved data hasn’t been changed. Try opening again.")
                                    Spacer(Modifier.height(24.dp))
                                    PrimaryButton("Retry") { refresh++ }
                                }
                            }

                            "loading" -> {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 1.75.dp,
                                        color = muted
                                    )
                                }
                            }

                            "page:add", "page:edit" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                ) {
                                    ActivityForm(
                                        row = if (page == "edit") current else null,
                                        seed = seed,
                                        rows = list,
                                        store = store,
                                        back = ::back,
                                        open = { id ->
                                            page = ""
                                            detail = id
                                        },
                                        commit = ::commit
                                    ) { a ->
                                        page = ""
                                        feedback = Feedback("${a.name} saved", "View") { detail = a.id }
                                    }
                                }
                            }

                            "page:entry", "page:earlier" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 640.dp)
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                ) {
                                    EntryForm(
                                        store = store,
                                        id = selected,
                                        editing = page == "entry",
                                        back = ::back,
                                        commit = ::commit,
                                        log = ::log,
                                        openEntry = { otherId ->
                                            selected = otherId
                                            page = "entry"
                                        }
                                    )
                                }
                            }

                            "page:archive" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                ) {
                                    Archived(
                                        rows = list.filter { it.a.archived },
                                        clock = clock,
                                        store = store,
                                        back = ::back,
                                        commit = ::commit
                                    )
                                }
                            }

                            "wide:home" -> {
                                Row(
                                    Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 64.dp)
                                        .navigationBarsPadding()
                                ) {
                                    Column(Modifier.weight(0.46f).fillMaxHeight()) {
                                        HomeScreen(
                                            rows = activeRows,
                                            clock = clock,
                                            state = homeState,
                                            search = search,
                                            query = query,
                                            filter = filter,
                                            selectedId = detail,
                                            toggle = {
                                                search = !search
                                                if (!search) query = ""
                                            },
                                            type = { query = it },
                                            choose = { filter = it },
                                            add = ::add,
                                            open = { detail = it },
                                            log = { log(it) }
                                        )
                                    }
                                    Box(
                                        Modifier
                                            .width(SinceSpace.hairline)
                                            .fillMaxHeight()
                                            .background(extraColors.divider)
                                    )
                                    Column(Modifier.weight(0.54f).fillMaxHeight()) {
                                        if (current != null) {
                                            DetailScreen(
                                                row = current,
                                                entries = detailEntries.filter { it.owner == detail },
                                                clock = clock,
                                                allowed = allowed,
                                                store = store,
                                                back = { detail = "" },
                                                commit = ::commit,
                                                log = { log(current.a) }
                                            ) { action ->
                                                when (action) {
                                                    "history" -> {
                                                        owner = detail
                                                        from = ""
                                                        to = ""
                                                        limit = 50
                                                        detail = ""
                                                        tab = 1
                                                        scope.launch { historyState.scrollToItem(0) }
                                                    }
                                                    "edit" -> page = "edit"
                                                    "earlier" -> {
                                                        selected = detail
                                                        page = "earlier"
                                                    }
                                                    else -> {
                                                        selected = action
                                                        page = "entry"
                                                    }
                                                }
                                            }
                                        } else {
                                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    DialGlyph(Modifier.size(72.dp))
                                                    Meta("Select an activity to view its timeline")
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            "detail" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxSize()
                                        .navigationBarsPadding()
                                ) {
                                    if (current != null) {
                                        DetailScreen(
                                            row = current,
                                            entries = detailEntries.filter { it.owner == detail },
                                            clock = clock,
                                            allowed = allowed,
                                            store = store,
                                            back = ::back,
                                            commit = ::commit,
                                            log = { log(current.a) }
                                        ) { action ->
                                            when (action) {
                                                "history" -> {
                                                    owner = detail
                                                    from = ""
                                                    to = ""
                                                    limit = 50
                                                    detail = ""
                                                    tab = 1
                                                    scope.launch { historyState.scrollToItem(0) }
                                                }
                                                "edit" -> page = "edit"
                                                "earlier" -> {
                                                    selected = detail
                                                    page = "earlier"
                                                }
                                                else -> {
                                                    selected = action
                                                    page = "entry"
                                                }
                                            }
                                        }
                                    } else {
                                        Header("Activity", ::back)
                                        Column(pad.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                            Meta("This activity is no longer available.")
                                            QuietButton("Back to Home", onClick = ::back)
                                        }
                                    }
                                }
                            }

                            "tab:0" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxSize()
                                        .padding(bottom = 64.dp)
                                        .navigationBarsPadding()
                                ) {
                                    HomeScreen(
                                        rows = activeRows,
                                        clock = clock,
                                        state = homeState,
                                        search = search,
                                        query = query,
                                        filter = filter,
                                        selectedId = "",
                                        toggle = {
                                            search = !search
                                            if (!search) query = ""
                                        },
                                        type = { query = it },
                                        choose = { filter = it },
                                        add = ::add,
                                        open = { detail = it },
                                        log = { log(it) }
                                    )
                                }
                            }

                            "tab:1" -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxSize()
                                        .padding(bottom = 64.dp)
                                        .navigationBarsPadding()
                                ) {
                                    HistoryScreen(
                                        rows = list,
                                        entries = safeHistory,
                                        state = historyState,
                                        owner = owner,
                                        from = from,
                                        to = to,
                                        limit = limit,
                                        change = { id, start, end ->
                                            owner = id
                                            from = start
                                            to = end
                                            limit = 50
                                            scope.launch { historyState.scrollToItem(0) }
                                        },
                                        more = { limit += 50 },
                                        open = {
                                            selected = it
                                            page = "entry"
                                        }
                                    )
                                }
                            }

                            else -> {
                                Column(
                                    Modifier
                                        .widthIn(max = 680.dp)
                                        .fillMaxSize()
                                        .padding(bottom = 64.dp)
                                        .navigationBarsPadding()
                                ) {
                                    SettingsScreen(
                                        store = store,
                                        ota = ota,
                                        otaState = otaState,
                                        rows = list,
                                        state = settingsState,
                                        theme = theme,
                                        setTheme = {
                                            theme = it
                                            prefs.edit().putString("theme", it).apply()
                                        },
                                        allowed = allowed,
                                        openArchive = { page = "archive" },
                                        commit = ::commit,
                                        notify = { msg ->
                                            feedback = Feedback(msg, duration = 6_000L)
                                        },
                                        onErased = {
                                            theme = "System"
                                            owner = ""
                                            from = ""
                                            to = ""
                                            query = ""
                                            filter = 0
                                            search = false
                                            detail = ""
                                            page = ""
                                            selected = ""
                                            tab = 0
                                            feedback = null
                                            historyEntries = emptyList()
                                            detailEntriesMap = emptyMap()
                                            refresh++
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Permanently reserved 2dp overlay progress slot (alpha only — zero layout shift)
                val busyAlpha by animateFloatAsState(
                    targetValue = if (busy) 1f else 0f,
                    animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
                    label = "busyAlpha"
                )
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.TopCenter)
                        .graphicsLayer { alpha = busyAlpha },
                    color = colors.primary,
                    trackColor = extraColors.divider
                )

                // Overlaid bottom nav bar — never forces content container resize during push/pop
                AnimatedVisibility(
                    visible = showNavBar,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(
                        tween(if (animEnabled) SinceMotion.ROUTE_ENTER_MS else 0, easing = SinceMotion.EaseOut)
                    ) { it } + fadeIn(tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0)),
                    exit = slideOutVertically(
                        tween(if (animEnabled) SinceMotion.ROUTE_EXIT_MS else 0, easing = SinceMotion.EaseOut)
                    ) { it } + fadeOut(tween(if (animEnabled) SinceMotion.EXIT_MS else 0))
                ) {
                    MinimalNavBar(selectedTab = tab, onSelectTab = { newTab ->
                        tab = newTab
                        if (newTab != 0 && isWide) detail = ""
                    })
                }

                // Floating SinceToast anchored neatly above nav bar or safe area
                AnimatedVisibility(
                    visible = feedback != null,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = if (showNavBar) 70.dp else 10.dp),
                    enter = slideInVertically(
                        tween(if (animEnabled) SinceMotion.REPOSITION_MS else 0, easing = SinceMotion.EaseOut)
                    ) { it / 2 } + fadeIn(tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0)),
                    exit = slideOutVertically(
                        tween(if (animEnabled) SinceMotion.EXIT_MS else 0, easing = SinceMotion.EaseOut)
                    ) { it / 3 } + fadeOut(tween(if (animEnabled) SinceMotion.EXIT_MS else 0))
                ) {
                    lastFeedback?.let { f ->
                        SinceToast(
                            feedback = f,
                            onAction = {
                                val actionRun = f.run
                                feedback = null
                                actionRun()
                            },
                            onDismiss = { feedback = null }
                        )
                    }
                }
            }

            // Concentric zero-CLS OTA update bottom sheet (always mounted for smooth exit)
            OtaUpdateSheet(state = otaState, updater = ota)
        }
    }
}

fun String.date(): LocalDate? = takeIf { isNotBlank() }?.let {
    runCatching { LocalDate.parse(it) }.getOrNull()
}

@Composable
fun HomeScreen(
    rows: List<Row>,
    clock: Long,
    state: LazyListState,
    search: Boolean,
    query: String,
    filter: Int,
    selectedId: String,
    toggle: () -> Unit,
    type: (String) -> Unit,
    choose: (Int) -> Unit,
    add: (String) -> Unit,
    open: (String) -> Unit,
    log: (Tracker) -> Unit
) {
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(search) {
        if (search) runCatching { searchFocus.requestFocus() }
    }

    val today = clock.day()
    val dateStamp = remember(today) {
        today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
    }

    // Quiet masthead with bespoke horological BrandMark lockup
    Row(
        modifier = pad
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                SinceIcons.BrandMark(size = 22.dp)
                Heading("Since")
            }
            Text(
                text = dateStamp,
                style = MaterialTheme.typography.bodyMedium,
                color = muted
            )
        }
        IconButton(
            onClick = toggle,
            modifier = Modifier
                .size(SinceSpace.minTouch)
                .semantics { contentDescription = if (search) "Close search" else "Search" }
        ) {
            if (search) {
                SinceIcons.Close(tint = colors.primary)
            } else {
                SinceIcons.Search(tint = colors.onSurface)
            }
        }
        Spacer(Modifier.width(2.dp))
        Box(
            modifier = Modifier
                .size(SinceSpace.minTouch)
                .semantics { contentDescription = "Add activity" }
                .clip(CircleShape)
                .clickable(
                    role = androidx.compose.ui.semantics.Role.Button,
                    onClickLabel = "Add activity"
                ) { add("") },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.onSurface),
                contentAlignment = Alignment.Center
            ) {
                SinceIcons.Plus(tint = colors.background, size = 18.dp)
            }
        }
    }

    val animEnabled = LocalAnimationsEnabled.current

    if (rows.isEmpty() && !search) {
        WelcomeView(add = add)
        return
    }

    val dueCount = remember(rows, today) { rows.count { it.group(today) <= 1 } }
    val pinnedCount = remember(rows) { rows.count { it.a.pin } }

    SegmentedFilter(
        items = listOf(
            "All" to rows.size,
            "Due" to dueCount,
            "Pinned" to pinnedCount
        ),
        selectedIndex = filter,
        onSelect = choose
    )
    Hairline(horizontalPadding = false)

    val groups = remember(rows, today, filter, query) {
        homeGroups(rows, today, filter, query, collator = Collator.getInstance())
    }
    val fontScale = LocalDensity.current.fontScale
    val isScrolled by remember(state) {
        derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 6 }
    }
    val scrollEdgeAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 1f else 0f,
        animationSpec = tween(if (animEnabled) SinceMotion.FEEDBACK_MS else 0),
        label = "homeScrollEdge"
    )

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val useStacked = fontScale >= 1.35f || maxWidth < 340.dp

        // Promote the single highest-priority logged/scheduled item to the Swiss Poster Hero
        // only in the unfiltered "All" view with no search active. Omit it from the list below.
        val heroCandidate = remember(groups, filter, query) {
            if (filter == 0 && query.isBlank()) {
                (0..3).firstNotNullOfOrNull { g -> groups[g]?.firstOrNull() }
            } else null
        }
        val heroGroup = heroCandidate?.group(today) ?: -1
        val indexGroups = remember(groups, heroCandidate) {
            if (heroCandidate == null) groups
            else groups.mapValues { (_, list) -> list.filterNot { it.a.id == heroCandidate.a.id } }
                .filterValues { it.isNotEmpty() }
        }

        val density = LocalDensity.current
        val searchShiftPx = remember(density) { with(density) { 58.dp.toPx() } }
        val searchOffsetPx by animateFloatAsState(
            targetValue = if (search) searchShiftPx else 0f,
            animationSpec = tween(
                durationMillis = if (animEnabled) {
                    if (search) SinceMotion.REPOSITION_MS else SinceMotion.ROUTE_EXIT_MS
                } else 0,
                easing = SinceMotion.EaseOut
            ),
            label = "searchListOffset"
        )

        LazyColumn(
            state = state,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = searchOffsetPx },
            contentPadding = PaddingValues(top = 0.dp, bottom = 92.dp)
        ) {
            if (groups.isEmpty()) {
                item("empty_match") {
                    Column(
                        modifier = pad
                            .fillMaxWidth()
                            .padding(top = 56.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No matches",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.onSurface
                        )
                        Meta("Nothing matches your current search or filter.")
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.widthIn(max = 180.dp)) {
                            QuietButton("Clear filters") {
                                choose(0)
                                if (search) toggle()
                            }
                        }
                    }
                }
            }

            if (heroCandidate != null) {
                item(key = "swiss_poster_hero") {
                    AnimatedContent(
                        targetState = heroCandidate,
                        transitionSpec = {
                            val contentTransition = if (animEnabled) {
                                (fadeIn(tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut)) +
                                    slideInVertically(tween(SinceMotion.ROUTE_ENTER_MS, easing = SinceMotion.EaseOut)) { it / 16 }) togetherWith
                                    fadeOut(tween(SinceMotion.ROUTE_EXIT_MS, easing = SinceMotion.EaseOut))
                            } else {
                                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            }
                            contentTransition.using(
                                SizeTransform(clip = true) { _, _ ->
                                    if (animEnabled) SinceMotion.spatialSpring() else tween(0)
                                }
                            )
                        },
                        label = "heroSwap"
                    ) { focal ->
                        SwissPosterHero(
                            r = focal,
                            group = heroGroup,
                            today = today,
                            clock = clock,
                            useStacked = useStacked,
                            isSelected = selectedId == focal.a.id && selectedId.isNotEmpty(),
                            onOpen = { open(focal.a.id) },
                            onLog = { log(focal.a) }
                        )
                    }
                }
            }

            val groupNames = listOf("Overdue", "Today", "Upcoming", "Tracking", "No entries")

            indexGroups.forEach { (g, items) ->
                item("g$g") {
                    val headerColor = when (g) {
                        0 -> colors.error
                        1 -> colors.primary
                        else -> muted
                    }
                    SectionHeader(title = groupNames[g], count = items.size, color = headerColor)
                }
                items(items, key = { it.a.id }) { r ->
                    val isOverdue = g == 0
                    val isSelected = selectedId == r.a.id && selectedId.isNotEmpty()
                    val parts = elapsedParts(r.last, clock)
                    val lastDate = r.last?.day()
                    val dueDate = r.due
                    val showVernier = lastDate != null && dueDate != null && r.a.every > 0 && !parts.isFuture
                    val itemModifier = if (animEnabled) {
                        Modifier.animateItem(
                            fadeInSpec = tween(SinceMotion.FEEDBACK_MS),
                            placementSpec = tween(SinceMotion.REPOSITION_MS, easing = SinceMotion.EaseOut),
                            fadeOutSpec = tween(SinceMotion.EXIT_MS)
                        )
                    } else {
                        Modifier
                    }

                    val heroColor = when {
                        parts.isFuture -> colors.error
                        isOverdue -> colors.error
                        parts.isEmpty -> muted
                        else -> colors.onSurface
                    }

                    Column(itemModifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isSelected) extraColors.elevated else colors.background)
                                .heightIn(min = SinceSpace.rowMinHeight)
                                .padding(start = SinceSpace.outer, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (useStacked || parts.isFuture) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(onClickLabel = "View ${r.a.name}") { open(r.a.id) }
                                        .padding(vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    ActivityNameRow(r.a.name, r.a.pin)
                                    Text(
                                        text = parts.spoken,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = heroColor
                                    )
                                    ActivitySubMeta(r, g, today, clock, extraDate = null)
                                }
                            } else {
                                // Two-column margin numeral + Vernier Caliper cadence row
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(onClickLabel = "View ${r.a.name}") { open(r.a.id) }
                                        .padding(vertical = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .width(64.dp)
                                            .semantics(mergeDescendants = true) {
                                                contentDescription = parts.spoken
                                            },
                                        horizontalAlignment = Alignment.Start
                                    ) {
                                        Text(
                                            text = parts.hero,
                                            fontSize = if (parts.hero.length >= 3) 20.sp else 26.sp,
                                            lineHeight = 28.sp,
                                            letterSpacing = (-0.6).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = heroColor,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = parts.unit.lowercase().replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp, lineHeight = 15.sp),
                                            color = if (isOverdue) colors.error else muted,
                                            maxLines = 1
                                        )
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        ActivityNameRow(r.a.name, r.a.pin)
                                        if (showVernier) {
                                            VernierMicroRule(
                                                lastDate = lastDate!!,
                                                dueDate = dueDate!!,
                                                today = today
                                            )
                                        }
                                        ActivitySubMeta(r, g, today, clock, extraDate = parts.extraDate)
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            ElapsedRingButton(
                                contentDescriptionText = "Log ${r.a.name} now",
                                isOverdue = isOverdue,
                                onClick = { log(r.a) }
                            )
                        }
                        Hairline()
                    }
                }
            }
        }

        // Multi-stop eased scroll edge fade (alpha only via graphicsLayer — zero layout cost)
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(20.dp)
                .graphicsLayer { alpha = scrollEdgeAlpha }
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.background,
                        0.28f to colors.background.copy(alpha = 0.84f),
                        0.56f to colors.background.copy(alpha = 0.48f),
                        0.82f to colors.background.copy(alpha = 0.16f),
                        1.0f to colors.background.copy(alpha = 0f)
                    )
                )
        )

        // Zero-CLS GPU overlay search bar (synchronized 1:1 with list translationY)
        AnimatedVisibility(
            visible = search,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(2f),
            enter = slideInVertically(
                tween(if (animEnabled) SinceMotion.REPOSITION_MS else 0, easing = SinceMotion.EaseOut)
            ) { -it } + fadeIn(tween(if (animEnabled) SinceMotion.REPOSITION_MS else 0, easing = SinceMotion.EaseOut)),
            exit = slideOutVertically(
                tween(if (animEnabled) SinceMotion.ROUTE_EXIT_MS else 0, easing = SinceMotion.EaseOut)
            ) { -it } + fadeOut(tween(if (animEnabled) SinceMotion.ROUTE_EXIT_MS else 0, easing = SinceMotion.EaseOut))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.background)
                    .then(pad)
                    .padding(top = 6.dp, bottom = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = SinceSpace.minTouch),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SinceIcons.Search(tint = muted, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text("Search activities", color = muted, fontSize = 16.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = type,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = colors.onSurface,
                                fontSize = 16.sp
                            ),
                            cursorBrush = SolidColor(colors.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(searchFocus)
                        )
                    }
                    if (query.isNotEmpty()) {
                        IconButton(
                            onClick = { type("") },
                            modifier = Modifier
                                .size(SinceSpace.minTouch)
                                .semantics { contentDescription = "Clear search" }
                        ) {
                            SinceIcons.Close(tint = muted, size = 16.dp)
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.onSurface.copy(alpha = 0.55f))
                )
            }
        }
    }
}

@Composable
private fun SwissPosterHero(
    r: Row,
    group: Int,
    today: LocalDate,
    clock: Long,
    useStacked: Boolean,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onLog: () -> Unit
) {
    val isOverdue = group == 0
    val isToday = group == 1
    val parts = elapsedParts(r.last, clock)
    val lastDate = r.last?.day()
    val dueDate = r.due
    val accentColor = when {
        parts.isFuture || isOverdue -> colors.error
        isToday -> colors.primary
        else -> colors.onSurface
    }
    val groupLabel = when (group) {
        0 -> "Most overdue"
        1 -> "Due today"
        2 -> "Next up"
        else -> "Last logged"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) extraColors.elevated else colors.background)
            .clickable(onClickLabel = "View ${r.a.name}", onClick = onOpen)
            .then(pad)
            .padding(top = 22.dp, bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Eyebrow + Activity name
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = groupLabel,
                style = MaterialTheme.typography.labelMedium,
                color = if (isOverdue || parts.isFuture) colors.error else if (isToday) colors.primary else muted
            )
            ActivityNameRow(r.a.name, r.a.pin)
        }

        // Monumental Swiss Poster elapsed numeral + tactile check ring
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (useStacked || parts.isFuture) {
                Text(
                    text = parts.spoken,
                    style = MaterialTheme.typography.displaySmall,
                    color = accentColor,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) { contentDescription = parts.spoken },
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = parts.hero,
                        fontSize = if (parts.hero.length >= 3) 40.sp else 54.sp,
                        lineHeight = if (parts.hero.length >= 3) 42.sp else 52.sp,
                        letterSpacing = (-2.0).sp,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.displaySmall,
                        color = accentColor,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline()
                    )
                    Text(
                        text = when (parts.unit) {
                            "JUST" -> "just now"
                            "YDAY" -> "yesterday"
                            "MIN" -> "minute ago"
                            "MINS" -> "minutes ago"
                            "HR" -> "hour ago"
                            "HRS" -> "hours ago"
                            "DAYS" -> "days ago"
                            else -> ""
                        },
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal),
                        color = muted,
                        maxLines = 1,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            ElapsedRingButton(
                contentDescriptionText = "Log ${r.a.name} now",
                isOverdue = isOverdue,
                onClick = onLog
            )
        }

        // Full-width precision Vernier Caliper scale when scheduled
        if (lastDate != null && dueDate != null && r.a.every > 0 && !parts.isFuture) {
            CadenceRule(
                lastDate = lastDate,
                dueDate = dueDate,
                today = today
            )
        }

        // Quiet status & snooze line
        ActivitySubMeta(r, group, today, clock, extraDate = if (lastDate == null) null else parts.extraDate)
    }
    Hairline(horizontalPadding = false)
}

@Composable
private fun ActivityNameRow(name: String, pinned: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (pinned) {
            Icon(
                imageVector = Icons.Outlined.PushPin,
                contentDescription = "Pinned",
                tint = colors.primary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun ActivitySubMeta(r: Row, g: Int, today: LocalDate, clock: Long, extraDate: String?) {
    if (r.a.every > 0) {
        val status = r.status(today)
        val combined = if (!extraDate.isNullOrEmpty()) "$extraDate · $status" else status
        Meta(
            text = combined,
            color = when {
                g == 0 -> colors.error
                g == 1 -> colors.primary
                else -> muted
            }
        )
    } else if (!extraDate.isNullOrEmpty()) {
        Meta(text = extraDate, color = muted)
    }
    if (r.a.snooze > clock) {
        Meta("Snoozed until ${stamp(r.a.snooze)}")
    }
    if (r.a.alertsPaused) {
        Meta("Alerts paused — open to review", color = muted)
    }
}

@Composable
private fun Meta(text: String, color: androidx.compose.ui.graphics.Color = muted) {
    Meta(s = text, color = color)
}

@Composable
fun WelcomeView(add: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val topGap = (maxHeight * 0.08f).coerceIn(18.dp, 64.dp)
        Column(
            modifier = pad
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(topGap))
            DialGlyph()
            Spacer(Modifier.height(26.dp))
            Text(
                text = "What do you want\nto remember?",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    letterSpacing = (-0.7).sp
                ),
                color = colors.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "See when you last did something.\nRecord it again in one tap.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(28.dp))
            Box(Modifier.widthIn(max = 220.dp)) {
                PrimaryButton("Add activity") { add("") }
            }
            Spacer(Modifier.height(40.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
            ) {
                Text(
                    text = "Suggestions",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                Hairline(horizontalPadding = false)
                val suggestions = listOf(
                    "Haircut",
                    "Change bedsheets",
                    "Water plants",
                    "Bike service"
                )
                suggestions.forEach { label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clickable { add(label) }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            tint = muted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Hairline(horizontalPadding = false)
                }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}
