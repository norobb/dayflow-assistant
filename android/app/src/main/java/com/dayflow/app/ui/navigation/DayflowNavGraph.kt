package com.dayflow.app.ui.navigation

import androidx.compose.runtime.LaunchedEffect
import com.dayflow.app.domain.model.SourceType

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.dayflow.app.DayflowApplication
import com.dayflow.app.core.designsystem.DayflowTheme
import com.dayflow.app.core.util.DayflowLocaleProvider
import com.dayflow.app.ui.components.DayflowBottomBar
import com.dayflow.app.ui.components.OmniInputSheet
import com.dayflow.app.ui.intelligence.IntelligenceScreen
import com.dayflow.app.ui.reminders.RemindersScreen
import com.dayflow.app.ui.reminders.RemindersViewModel
import com.dayflow.app.ui.settings.SettingsScreen
import com.dayflow.app.ui.settings.SettingsViewModel
import com.dayflow.app.ui.tasks.TasksScreen
import com.dayflow.app.ui.tasks.TasksViewModel
import com.dayflow.app.ui.today.TodayScreen
import com.dayflow.app.ui.today.TodayViewModel
import com.dayflow.app.ui.tutorial.TutorialScreen
import kotlinx.coroutines.launch

@Composable
fun DayflowApp(
    app: DayflowApplication,
    navController: NavHostController = rememberNavController(),
    reviewText: String? = null,
    onReviewConsumed: () -> Unit = {},
    quickAdd: Boolean = false,
    onQuickAddConsumed: () -> Unit = {}
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Today.route

    var showInputSheet by rememberSaveable { mutableStateOf(false) }
    var quickCapture by rememberSaveable { mutableStateOf(false) }

    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            app.applicationContext,
            app.repository,
            app.preferencesRepository,
            app.soundAndHaptics
        )
    )

    val appearanceMode by settingsViewModel.appearanceMode.collectAsState()
    val designSystemMode by settingsViewModel.designSystemMode.collectAsState()
    val accentColor by settingsViewModel.accentColor.collectAsState()
    val isTutorialCompleted by settingsViewModel.isTutorialCompleted.collectAsState()
    val settingsState by settingsViewModel.uiState.collectAsState()

    val tutorialDone = isTutorialCompleted ?: return // preferences still loading (a few ms)
    val startDestination = remember { if (tutorialDone) Screen.Today.route else Screen.Tutorial.route }

    val todayViewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.Factory(app)
    )

    val tasksViewModel: TasksViewModel = viewModel(
        factory = TasksViewModel.Factory(
            app.repository,
            app.soundAndHaptics
        )
    )

    val remindersViewModel: RemindersViewModel = viewModel(
        factory = RemindersViewModel.Factory(
            app.repository,
            app.notificationHelper,
            app.soundAndHaptics
        )
    )

    // "Review" from a suggestion notification: analyze that message and show the verification card.
    LaunchedEffect(reviewText) {
        if (!reviewText.isNullOrBlank()) {
            todayViewModel.startAnalysis(SourceType.MESSAGE, reviewText)
            onReviewConsumed()
        }
    }

    // Widget plus button and quick-settings tile. Ignored while the tutorial is still open.
    LaunchedEffect(quickAdd) {
        if (quickAdd) {
            if (tutorialDone) {
                quickCapture = true
                showInputSheet = true
            }
            onQuickAddConsumed()
        }
    }

    val showBottomBar = currentRoute != Screen.Settings.route && currentRoute != Screen.Tutorial.route &&
        currentRoute != Screen.Review.route

    val scope = rememberCoroutineScope()

    DayflowTheme(
        appearanceMode = appearanceMode,
        designSystemMode = designSystemMode,
        accentHex = accentColor
    ) {
        DayflowLocaleProvider(settingsState.language) {
            Scaffold(
            bottomBar = {
                if (showBottomBar) {
                    DayflowBottomBar(
                        currentRoute = currentRoute,
                        onNavigate = { screen ->
                            navController.navigate(screen.route) {
                                popUpTo(Screen.Today.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenInput = {
                            quickCapture = false
                            showInputSheet = true
                        }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Only the top inset: screens scroll under the floating bottom bar.
                    .padding(top = innerPadding.calculateTopPadding())
            ) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(Screen.Tutorial.route) {
                        TutorialScreen(
                            accentHex = accentColor,
                            onAccentChange = settingsViewModel::setAccentColor,
                            appearanceMode = appearanceMode,
                            onAppearanceChange = settingsViewModel::setAppearanceMode,
                            onFinishTutorial = {
                                scope.launch {
                                    settingsViewModel.setTutorialCompleted(true)
                                    navController.navigate(Screen.Today.route) {
                                        popUpTo(Screen.Tutorial.route) { inclusive = true }
                                    }
                                }
                            }
                        )
                    }

                    composable(Screen.Today.route) {
                        TodayScreen(
                            viewModel = todayViewModel,
                            onSettingsClick = { navController.navigate(Screen.Settings.route) },
                            onReviewClick = { navController.navigate(Screen.Review.route) },
                            onViewTasks = {
                                navController.navigate(Screen.Tasks.route) {
                                    popUpTo(Screen.Today.route) { saveState = true }
                                    launchSingleTop = true
                                }
                            }
                        )
                    }

                    composable(Screen.Tasks.route) {
                        TasksScreen(
                            viewModel = tasksViewModel,
                            onSettingsClick = { navController.navigate(Screen.Settings.route) }
                        )
                    }

                    composable(Screen.Reminders.route) {
                        RemindersScreen(
                            viewModel = remindersViewModel,
                            onSettingsClick = { navController.navigate(Screen.Settings.route) }
                        )
                    }

                    composable(Screen.Intelligence.route) {
                        val intelligenceViewModel: com.dayflow.app.ui.intelligence.IntelligenceViewModel = viewModel(
                            factory = com.dayflow.app.ui.intelligence.IntelligenceViewModel.Factory(
                                app.applicationContext,
                                app.repository,
                                app.preferencesRepository,
                                app.calendarService,
                                app.notificationHelper,
                                app.soundAndHaptics
                            )
                        )
                        IntelligenceScreen(
                            viewModel = intelligenceViewModel,
                            onSettingsClick = { navController.navigate(Screen.Settings.route) },
                            onReviewNotification = { text ->
                                navController.navigate(Screen.Today.route) { popUpTo(Screen.Today.route) }
                                todayViewModel.startAnalysis(SourceType.MESSAGE, text)
                            }
                        )
                    }

                    composable(Screen.Review.route) {
                        com.dayflow.app.ui.review.WeeklyReviewScreen(
                            viewModel = viewModel(factory = com.dayflow.app.ui.review.WeeklyReviewViewModel.Factory(app)),
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable(Screen.Settings.route) {
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                if (showInputSheet) {
                    OmniInputSheet(
                        onDismiss = { showInputSheet = false },
                        onAnalyze = { type, text, mediaBytes, mimeType ->
                            showInputSheet = false
                            navController.navigate(Screen.Today.route) {
                                popUpTo(Screen.Today.route) { inclusive = false }
                            }
                            todayViewModel.startAnalysis(type, text, mediaBytes, mimeType)
                        },
                        isAnalyzing = false,
                        quickCapture = quickCapture
                    )
                }
            }
            }
        }
    }
}
