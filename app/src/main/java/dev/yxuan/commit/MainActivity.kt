package dev.yxuan.commit

import dev.yxuan.commit.ui.settings.ArchivedScreen
import dev.yxuan.commit.ui.ArchivedRoute
import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import dev.yxuan.commit.ui.workout.LiveWorkoutBar
import dev.yxuan.commit.ui.today.AgendaScreen
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dev.yxuan.commit.domain.RecapKind
import dev.yxuan.commit.domain.theme.ActiveTheme
import dev.yxuan.commit.notify.Notifications
import dev.yxuan.commit.ui.CommitmentRoute
import dev.yxuan.commit.ui.LiveWorkoutRoute
import dev.yxuan.commit.ui.RecapRoute
import dev.yxuan.commit.ui.RoutineEditorRoute
import dev.yxuan.commit.ui.SessionDetailRoute
import dev.yxuan.commit.ui.ThemeRoute
import dev.yxuan.commit.ui.TodayRoute
import dev.yxuan.commit.ui.TodoEditorRoute
import dev.yxuan.commit.ui.components.BottomNav
import dev.yxuan.commit.ui.components.NavTab
import dev.yxuan.commit.ui.history.HistoryScreen
import dev.yxuan.commit.ui.history.SessionDetailScreen
import dev.yxuan.commit.ui.recap.RecapScreen
import dev.yxuan.commit.ui.settings.AccountSection
import dev.yxuan.commit.ui.settings.SettingsScreen
import dev.yxuan.commit.ui.settings.ThemeScreen
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.CommitTheme
import dev.yxuan.commit.ui.theme.isDark
import dev.yxuan.commit.ui.today.TodayScreen
import dev.yxuan.commit.ui.todos.CommitmentDetailScreen
import dev.yxuan.commit.ui.todos.TodoEditorScreen
import dev.yxuan.commit.ui.workout.LiveWorkoutScreen
import dev.yxuan.commit.ui.workout.RoutineEditorScreen
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MainActivity : ComponentActivity() {

    /** Screen to open from a widget row or notification tap. Consumed once navigated. */
    private var pendingRoute by mutableStateOf<Any?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingRoute = intent.deepLink()
            requestNotificationsOnce()
        }
        setContent {
            val activeTheme by appContainer.themeRepository.observeActive().collectAsState(ActiveTheme.Default)
            CommitTheme(active = activeTheme) {
                // System bar icons follow the theme in use (a forced Dark theme on a light system, too).
                val dark = activeTheme.isDark()
                LaunchedEffect(dark) {
                    val transparent = android.graphics.Color.TRANSPARENT
                    enableEdgeToEdge(
                        statusBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                        navigationBarStyle = if (dark) SystemBarStyle.dark(transparent) else SystemBarStyle.light(transparent, transparent),
                    )
                }
                Box(Modifier.fillMaxSize().background(Commit.colors.background)) {
                    CommitNavHost(pendingRoute = pendingRoute, onRouteOpened = { pendingRoute = null })
                }
            }
        }
    }

    /** Sync whenever the app comes to the front, so a phone that was off catches up right away. */
    override fun onStart() {
        super.onStart()
        appContainer.syncManager.requestSync()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.deepLink()?.let { pendingRoute = it }
    }

    /** Maps intent extras set by the widget and notifications to a navigation route. */
    private fun Intent.deepLink(): Any? {
        getStringExtra(EXTRA_TODO_ID)?.let { return TodoEditorRoute(todoId = it) }
        if (getBooleanExtra(EXTRA_NEW_COMMITMENT, false)) return TodayRoute(newCommitment = true)
        if (getBooleanExtra(EXTRA_OPEN_WORKOUT, false)) return LiveWorkoutRoute
        getStringExtra(EXTRA_OPEN_SESSION)?.let { return SessionDetailRoute(it) }
        getStringExtra(EXTRA_OPEN_LIST)?.let { return dev.yxuan.commit.ui.ListRoute(it) }
        getStringExtra(EXTRA_OPEN_COLLECTION)?.let { return dev.yxuan.commit.ui.CollectionRoute(it) }
        // Workouts live on Today now.
        if (getBooleanExtra(EXTRA_OPEN_WORKOUTS, false)) return TodayRoute()
        getStringExtra(EXTRA_OPEN_RECAP)?.let { kind ->
            if (RecapKind.entries.none { it.name == kind }) return null
            val at = getLongExtra(EXTRA_RECAP_AT, RecapRoute.NO_TIME)
            val sentToday = at == RecapRoute.NO_TIME ||
                Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
            // Sent today: the live recap. Sent on an earlier day: that recap, as of when it was sent.
            return if (sentToday) RecapRoute(kind) else RecapRoute(kind, at = at)
        }
        return null
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* banner reflects the result */ }

    /** Ask for POST_NOTIFICATIONS on first launch; afterwards Today and Settings show a notice. */
    private fun requestNotificationsOnce() {
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        if (Notifications.canPost(this) || prefs.getBoolean(KEY_ASKED_NOTIFICATIONS, false)) return
        prefs.edit().putBoolean(KEY_ASKED_NOTIFICATIONS, true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    companion object {
        /** Matches the widget's `todo_id` action parameter, which Glance passes as an intent extra. */
        const val EXTRA_TODO_ID = "todo_id"
        const val EXTRA_OPEN_WORKOUT = "open_workout"
        /** A workout session's sets (History), e.g. from the widget's finished-workout panel. */
        const val EXTRA_OPEN_SESSION = "open_session"
        const val EXTRA_OPEN_WORKOUTS = "open_workouts"
        const val EXTRA_OPEN_LIST = "open_list"
        const val EXTRA_OPEN_COLLECTION = "open_collection"
        const val EXTRA_OPEN_RECAP = "open_recap"
        /** Epoch millis the recap notification was posted. */
        const val EXTRA_RECAP_AT = "recap_at"
        const val EXTRA_NEW_COMMITMENT = "new_commitment"
        private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"
    }
}

@Composable
private fun CommitNavHost(pendingRoute: Any?, onRouteOpened: () -> Unit) {
    val nav = rememberNavController()

    LaunchedEffect(pendingRoute) {
        if (pendingRoute != null) {
            nav.navigate(pendingRoute) { launchSingleTop = true }
            onRouteOpened()
        }
    }

    // Today, History and Settings are pages of one pager (swipe between them, or tap the bottom
    // nav). It lives on the start destination; from a pushed tab screen (Themes, Archived, Recap)
    // a tab tap first returns to it.
    val pager = rememberPagerState { NavTab.entries.size }
    val scope = rememberCoroutineScope()
    val openLive: () -> Unit = { nav.navigate(LiveWorkoutRoute) { launchSingleTop = true } }
    val goTab: (NavTab) -> Unit = { tab ->
        nav.popBackStack(nav.graph.findStartDestination().id, inclusive = false)
        scope.launch { pager.animateScrollToPage(tab.ordinal) }
    }

    NavHost(navController = nav, startDestination = TodayRoute()) {
        composable<TodayRoute> { entry ->
            val newCommitment = entry.toRoute<TodayRoute>().newCommitment
            Column(Modifier.fillMaxSize()) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.weight(1f),
                    beyondViewportPageCount = 1,
                    key = { NavTab.entries[it].name },
                ) { page ->
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        when (NavTab.entries[page]) {
                            NavTab.Commitments -> TodayScreen(
                                onOpenCommitment = { nav.navigate(CommitmentRoute(it)) },
                                onOpenCollection = { nav.navigate(dev.yxuan.commit.ui.CollectionRoute(it)) },
                                onOpenList = { nav.navigate(dev.yxuan.commit.ui.ListRoute(it)) },
                                onOpenGoal = { nav.navigate(dev.yxuan.commit.ui.GoalRoute(it)) },
                                onOpenRoutine = { nav.navigate(RoutineEditorRoute(it)) },
                                onOpenLive = openLive,
                                startCreating = newCommitment,
                            )
                            NavTab.Agenda -> AgendaScreen(
                                onEditTodo = { nav.navigate(TodoEditorRoute(todoId = it)) },
                                onOpenGoal = { nav.navigate(dev.yxuan.commit.ui.GoalDetailRoute(it)) },
                            )
                            NavTab.History -> HistoryScreen(
                                onOpenSession = { nav.navigate(SessionDetailRoute(it)) },
                                onOpenDay = { nav.navigate(RecapRoute(RecapKind.NIGHT.name, it.toEpochDay())) },
                            )
                            NavTab.Settings -> SettingsScreen(
                                onOpenTheme = { nav.navigate(ThemeRoute) },
                                onOpenArchived = { nav.navigate(ArchivedRoute) },
                                accountSection = { AccountSection() },
                            )
                        }
                    }
                }
                LiveWorkoutBar(onOpen = openLive)
                BottomNav(selected = NavTab.entries[pager.targetPage], onSelect = goTab)
            }
        }
        composable<ThemeRoute> {
            TabShell(NavTab.Settings, goTab) { m -> ThemeScreen(onBack = { nav.popBackStack() }, modifier = m) }
        }
        composable<ArchivedRoute> {
            TabShell(NavTab.Settings, goTab) { m -> ArchivedScreen(onBack = { nav.popBackStack() }, modifier = m) }
        }
        composable<RecapRoute> { entry ->
            // A day opened from the History grid stays under History; a notification's recap under Commitments.
            val fromHistory = entry.toRoute<RecapRoute>().epochDay != RecapRoute.NO_DAY
            TabShell(if (fromHistory) NavTab.History else NavTab.Commitments, goTab) { m -> RecapScreen(onBack = { nav.popBackStack() }, modifier = m) }
        }
        // Pushed screens, without the bottom nav.
        composable<CommitmentRoute> {
            CommitmentDetailScreen(
                onBack = { nav.popBackStack() },
                onEditTodo = { nav.navigate(TodoEditorRoute(todoId = it)) },
                onOpenWorkouts = { nav.popBackStack() },
            )
        }
        composable<RoutineEditorRoute> {
            RoutineEditorScreen(onBack = { nav.popBackStack() }, onOpenSession = { nav.navigate(SessionDetailRoute(it)) })
        }
        composable<LiveWorkoutRoute> {
            LiveWorkoutScreen(onBack = { nav.popBackStack() })
        }
        composable<TodoEditorRoute> {
            TodoEditorScreen(onDone = { nav.popBackStack() })
        }
        composable<dev.yxuan.commit.ui.CollectionRoute> {
            dev.yxuan.commit.ui.collection.CollectionScreen(onBack = { nav.popBackStack() })
        }
        composable<dev.yxuan.commit.ui.ListRoute> {
            dev.yxuan.commit.ui.lists.ListScreen(onBack = { nav.popBackStack() })
        }
        composable<dev.yxuan.commit.ui.GoalRoute> {
            dev.yxuan.commit.ui.goals.GoalsScreen(
                onBack = { nav.popBackStack() },
                onOpenGoal = { nav.navigate(dev.yxuan.commit.ui.GoalDetailRoute(it)) },
            )
        }
        composable<dev.yxuan.commit.ui.GoalDetailRoute> {
            dev.yxuan.commit.ui.goals.GoalDetailScreen(onBack = { nav.popBackStack() })
        }
        composable<SessionDetailRoute> {
            SessionDetailScreen(onBack = { nav.popBackStack() })
        }
    }
}

/** A screen pushed from a tab (Themes, Archived, Recap) that keeps the bottom nav; content gets the status-bar inset. */
@Composable
private fun TabShell(tab: NavTab, onTab: (NavTab) -> Unit, content: @Composable (Modifier) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).statusBarsPadding()) { content(Modifier) }
        BottomNav(selected = tab, onSelect = onTab)
    }
}
