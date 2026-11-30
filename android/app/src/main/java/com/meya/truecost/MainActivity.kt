package com.meya.truecost

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.meya.truecost.domain.DayCount
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.ui.MeyaViewModel
import com.meya.truecost.ui.Routes
import com.meya.truecost.ui.components.MeyaBottomBar
import com.meya.truecost.ui.components.MeyaTab
import com.meya.truecost.ui.components.MeyaTopBar
import com.meya.truecost.ui.screens.ActivityScreen
import com.meya.truecost.ui.screens.AddExpenseScreen
import com.meya.truecost.ui.screens.AuditChoosePdfScreen
import com.meya.truecost.ui.screens.AuditResultsScreen
import com.meya.truecost.ui.screens.CloudConsentScreen
import com.meya.truecost.ui.screens.HomeScreen
import com.meya.truecost.ui.screens.InsightsScreen
import com.meya.truecost.ui.screens.SettingsScreen
import com.meya.truecost.ui.screens.SubscriptionDetailScreen
import com.meya.truecost.ui.screens.SubscriptionsScreen
import com.meya.truecost.ui.screens.TrueCostConfirmScreen
import com.meya.truecost.ui.screens.TrueCostEvidenceScreen
import com.meya.truecost.ui.screens.TrueCostFallbackScreen
import com.meya.truecost.ui.screens.TrueCostHomeScreen
import com.meya.truecost.ui.screens.TrueCostNeedsInputScreen
import com.meya.truecost.ui.screens.TrueCostReadingScreen
import com.meya.truecost.ui.screens.TrueCostRevealScreen
import com.meya.truecost.ui.screens.TrueCostScanScreen
import com.meya.truecost.ui.screens.WelcomeScreen
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.MeyaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MeyaTheme {
                MeyaApp()
            }
        }
    }
}

@Composable
fun MeyaApp(vm: MeyaViewModel = viewModel()) {
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        vm.stopLiveVoice()
    }
    val persistedState by vm.persisted.collectAsStateWithLifecycle()
    val persisted = persistedState
    if (persisted == null) {
        Box(modifier = Modifier.fillMaxSize().background(MeyaColors.Bg))
        return
    }

    val navController = rememberNavController()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val isSpeaking by vm.isSpeaking.collectAsStateWithLifecycle()
    val speechSourceLabel by vm.speechSourceLabel.collectAsStateWithLifecycle()
    val liveVoiceState by vm.liveVoiceState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(ui.statusBanner) {
        val msg = ui.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearBanner()
        }
    }

    // Observe rotation-safe navigation events emitted by ViewModel coroutines.
    LaunchedEffect(ui.pendingNavEvent) {
        val ev = ui.pendingNavEvent ?: return@LaunchedEffect
        vm.consumeNavEvent(ev.id)
        when {
            ev.popReadingOnly -> {
                if (navController.currentDestination?.route == Routes.TRUECOST_READING) {
                    navController.popBackStack()
                }
            }
            ev.route != null -> navController.navigate(ev.route) {
                if (ev.popReading) popUpTo(Routes.TRUECOST_READING) { inclusive = true }
                if (ev.popConsent) popUpTo(Routes.CLOUD_CONSENT) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: Routes.WELCOME

    val showBottomBar = currentRoute != Routes.WELCOME && currentRoute != Routes.CLOUD_CONSENT
    val showMeyaTopBar = currentRoute in setOf(
        Routes.HOME,
        Routes.ACTIVITY,
        Routes.ADD_EXPENSE,
        Routes.INSIGHTS,
        Routes.SETTINGS
    )

    val activeTab = when {
        currentRoute.startsWith("activity") -> MeyaTab.ACTIVITY
        currentRoute.startsWith("subscriptions") -> MeyaTab.SUBSCRIPTIONS
        currentRoute == Routes.SETTINGS -> MeyaTab.SETTINGS
        else -> MeyaTab.HOME
    }

    val hasUpcomingReminder = remember(persisted.commitments) {
        persisted.commitments.any { c ->
            val cb = c.effectiveCancelBy ?: return@any false
            DayCount.days(cb) in 0..14
        }
    }

    // Lock startDestination once after initial DataStore snapshot so toggling onboardingComplete never resets NavGraph.
    val startDestination = remember {
        if (persisted.onboardingComplete) Routes.HOME else Routes.WELCOME
    }

    fun navigateToTab(target: String) {
        if (currentRoute == Routes.TRUECOST_READING) vm.cancelActiveWork()
        vm.stopSpeaking()
        vm.stopLiveVoice()
        if (target == Routes.HOME) {
            val popped = navController.popBackStack(Routes.HOME, inclusive = false)
            if (!popped) {
                navController.navigate(Routes.HOME) {
                    popUpTo(navController.graph.startDestinationId) { inclusive = true }
                    launchSingleTop = true
                }
            }
            return
        }
        navController.navigate(target) {
            popUpTo(Routes.HOME) { saveState = false }
            launchSingleTop = true
            restoreState = false
        }
    }

    fun navigateFromScan(route: String, popReading: Boolean) {
        navController.navigate(route) {
            if (popReading) {
                popUpTo(Routes.TRUECOST_READING) { inclusive = true }
            }
            launchSingleTop = true
        }
    }

    Scaffold(
        containerColor = MeyaColors.Black,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (showMeyaTopBar) {
                MeyaTopBar(
                    hasUpcomingReminder = hasUpcomingReminder,
                    onBellClick = { navigateToTab(Routes.SUBSCRIPTIONS) }
                )
            }
        },
        bottomBar = {
            if (showBottomBar) {
                MeyaBottomBar(
                    activeTab = activeTab,
                    onSelect = { tab ->
                        val target = when (tab) {
                            MeyaTab.HOME -> Routes.HOME
                            MeyaTab.ACTIVITY -> Routes.ACTIVITY
                            MeyaTab.SUBSCRIPTIONS -> Routes.SUBSCRIPTIONS
                            MeyaTab.SETTINGS -> Routes.SETTINGS
                        }
                        navigateToTab(target)
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination
            ) {
                // 01 · Welcome
                composable(Routes.WELCOME) {
                    WelcomeScreen(
                        onGetStarted = {
                            vm.completeOnboarding()
                            navController.navigate(Routes.HOME) {
                                popUpTo(Routes.WELCOME) { inclusive = true }
                            }
                        },
                        onSkip = {
                            vm.completeOnboarding()
                            navController.navigate(Routes.HOME) {
                                popUpTo(Routes.WELCOME) { inclusive = true }
                            }
                        }
                    )
                }

                // 02 · Home
                composable(Routes.HOME) {
                    HomeScreen(
                        expenses = persisted.expenses,
                        askAnswer = ui.askMeyaAnswer,
                        isSpeaking = isSpeaking,
                        speechSourceLabel = speechSourceLabel,
                        liveVoiceState = liveVoiceState,
                        allowCloudAi = persisted.allowCloudAi,
                        allowLiveTalk = persisted.allowLiveTalk,
                        onOpenTrueCost = { navController.navigate(Routes.TRUECOST_HOME) },
                        onOpenAddExpense = { navController.navigate(Routes.ADD_EXPENSE) },
                        onOpenSubscriptions = { navigateToTab(Routes.SUBSCRIPTIONS) },
                        onOpenInsights = { navController.navigate(Routes.INSIGHTS) },
                        onAskMeya = vm::askMeya,
                        onToggleSpeakAskMeya = vm::toggleSpeakAskMeya,
                        onDismissAskMeya = vm::dismissAskMeya,
                        onStartLiveVoice = vm::startLiveVoice,
                        onEnableCloudVoiceAndStartLive = vm::enableCloudVoiceAndStartLive,
                        onStopLiveVoice = vm::stopLiveVoice,
                        onDismissLiveVoiceError = vm::dismissLiveVoiceError,
                        onConfirmSaveLiveOffer = vm::confirmSavePendingLiveOffer,
                        onConfirmSaveLiveExpense = vm::confirmSavePendingLiveExpense,
                        onOpenLiveOfferReveal = {
                            val route = vm.openPendingLiveOfferInReveal()
                            if (route != null) {
                                navController.navigate(route)
                            }
                        },
                        onMicPermissionDenied = {
                            vm.showBanner("Microphone permission is needed for Talk to Meya (Live).")
                        }
                    )
                }

                // 03 · TrueCost Home
                composable(Routes.TRUECOST_HOME) {
                    TrueCostHomeScreen(
                        scans = persisted.scans,
                        onScanOffer = { navController.navigate(Routes.TRUECOST_SCAN) },
                        onAuditPdf = {
                            vm.prepareDeepAudit(null)
                            navController.navigate(Routes.AUDIT_CHOOSE_PDF)
                        },
                        onOpenScan = { record ->
                            val route = vm.openExistingScan(record)
                            navController.navigate(route)
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                // 04 · TrueCost Scan
                composable(Routes.TRUECOST_SCAN) {
                    DisposableEffect(Unit) {
                        onDispose { vm.cancelIntakeImport() }
                    }
                    TrueCostScanScreen(
                        defaultMode = persisted.defaultScanMode,
                        onBack = {
                            vm.cancelIntakeImport()
                            navController.popBackStack()
                        },
                        onSubmitText = { text, mode, name ->
                            vm.startOfferScan(
                                text = text,
                                mode = mode,
                                offerName = name,
                                onNavigate = ::navigateFromScan,
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onImageSelected = { uri, mode ->
                            vm.scanFromImageUri(
                                uri = uri,
                                mode = mode,
                                onNavigate = ::navigateFromScan,
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onCameraBitmap = { bmp, mode ->
                            vm.scanFromCameraBitmap(
                                bitmap = bmp,
                                mode = mode,
                                onNavigate = ::navigateFromScan,
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onCameraError = vm::showBanner,
                        onTextFileSelected = { uri, mode ->
                            vm.scanFromTextUri(
                                uri = uri,
                                mode = mode,
                                onNavigate = ::navigateFromScan,
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onOpenAuditPdf = {
                            vm.prepareDeepAudit(null)
                            navController.navigate(Routes.AUDIT_CHOOSE_PDF)
                        }
                    )
                }

                // 05 · TrueCost Reading (use BackHandler so rotation never cancels an active scan; recover if restored after process death)
                composable(Routes.TRUECOST_READING) {
                    LaunchedEffect(Unit) {
                        if (ui.readingPreview == null && ui.pendingNavEvent == null &&
                            navController.currentDestination?.route == Routes.TRUECOST_READING
                        ) {
                            vm.showBanner("Previous scan was interrupted. Please start again.")
                            navController.popBackStack()
                        }
                    }
                    BackHandler {
                        vm.cancelActiveWork()
                        navController.popBackStack()
                    }
                    TrueCostReadingScreen(
                        session = ui.readingPreview ?: ui.activeScan,
                        onClose = {
                            vm.cancelActiveWork()
                            navController.popBackStack()
                        }
                    )
                }

                // 06 · TrueCost Confirm details (bound to scanId on back stack)
                composable(
                    route = Routes.TRUECOST_CONFIRM,
                    arguments = listOf(navArgument("scanId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) { entry ->
                    val scanId = entry.arguments?.getString("scanId")
                    val session = vm.resolveSession(scanId)
                    TrueCostConfirmScreen(
                        session = session,
                        onUpdateTerms = { updated -> vm.updateActiveTerms(updated, session.id) },
                        onContinue = { navController.navigate(vm.routeAfterConfirm(session.id)) }
                    )
                }

                // 07 · TrueCost Reveal (bound to scanId on back stack)
                composable(
                    route = Routes.TRUECOST_REVEAL,
                    arguments = listOf(navArgument("scanId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) { entry ->
                    val scanId = entry.arguments?.getString("scanId")
                    val session = vm.resolveSession(scanId)
                    TrueCostRevealScreen(
                        session = session,
                        isSpeaking = isSpeaking,
                        speechSourceLabel = speechSourceLabel,
                        onToggleSpeakReveal = { vm.toggleSpeakReveal(session.id) },
                        onOpenEvidence = {
                            vm.stopSpeaking()
                            navController.navigate(Routes.truecostEvidence(session.id))
                        },
                        onOpenAuditPdf = {
                            vm.stopSpeaking()
                            val linked = persisted.scans.firstOrNull { it.id == session.id } ?: ui.linkedAuditOffer
                            vm.prepareDeepAudit(linked)
                            navController.navigate(Routes.AUDIT_CHOOSE_PDF)
                        },
                        onSaveCommitment = { name, date, cat ->
                            vm.stopSpeaking()
                            vm.saveActiveScanAsCommitment(name, date, cat, session.id)
                            navigateToTab(Routes.SUBSCRIPTIONS)
                        }
                    )
                }

                // 08 · TrueCost Needs your input (bound to scanId on back stack)
                composable(
                    route = Routes.TRUECOST_NEEDS_INPUT,
                    arguments = listOf(navArgument("scanId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) { entry ->
                    val scanId = entry.arguments?.getString("scanId")
                    val session = vm.resolveSession(scanId)
                    TrueCostNeedsInputScreen(
                        session = session,
                        onUpdateTerms = { updated -> vm.updateActiveTerms(updated, session.id) },
                        onRevealReady = { navController.navigate(Routes.truecostReveal(session.id)) },
                        onEditAll = { navController.navigate(Routes.truecostConfirm(session.id)) }
                    )
                }

                // 09 · TrueCost Evidence (bound to scanId / commitmentId on back stack)
                composable(
                    route = Routes.TRUECOST_EVIDENCE,
                    arguments = listOf(navArgument("scanId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) { entry ->
                    val scanId = entry.arguments?.getString("scanId")
                    val session = vm.resolveSession(scanId)
                    TrueCostEvidenceScreen(
                        session = session,
                        onBack = { navController.popBackStack() }
                    )
                }

                // 10 · TrueCost No on-device AI fallback (recover if process was killed and no retryable scan exists)
                composable(Routes.TRUECOST_FALLBACK) {
                    LaunchedEffect(Unit) {
                        if (!ui.hasRetryableFailedScan && ui.pendingNavEvent == null &&
                            navController.currentDestination?.route == Routes.TRUECOST_FALLBACK
                        ) {
                            vm.showBanner("Previous scan was interrupted. Please start again.")
                            navController.popBackStack(Routes.TRUECOST_SCAN, false)
                        }
                    }
                    TrueCostFallbackScreen(
                        errorDetail = ui.activeScan.errorMessage,
                        onContinueSmart = {
                            if (!ui.hasRetryableFailedScan) {
                                navController.popBackStack(Routes.TRUECOST_SCAN, false)
                                return@TrueCostFallbackScreen
                            }
                            val retryText = ui.activeScan.rawText
                            val retryName = ui.activeScan.offerName
                            val retryFromScreenshot = ui.activeScan.fromScreenshot
                            navController.popBackStack()
                            vm.startOfferScan(
                                text = retryText,
                                mode = ScanMode.SMART,
                                offerName = retryName,
                                fromScreenshot = retryFromScreenshot,
                                onNavigate = ::navigateFromScan,
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onStayPrivate = { navController.popBackStack(Routes.TRUECOST_SCAN, false) }
                    )
                }

                // 11 · Deep audit · Choose PDF
                composable(Routes.AUDIT_CHOOSE_PDF) {
                    AuditChoosePdfScreen(
                        selectedPdf = ui.selectedPdf,
                        isPdfLoading = ui.isPdfLoading,
                        linkedOffer = ui.linkedAuditOffer,
                        savedPdfs = persisted.savedPdfs,
                        onBack = { navController.popBackStack() },
                        onPickPdf = vm::loadPdfFromUri,
                        onSelectSavedPdf = vm::selectSavedPdf,
                        onOpenSavedPdf = vm::openSavedPdf,
                        onDeleteSavedPdf = vm::deleteSavedPdf,
                        onUseSamplePdf = vm::selectSamplePdf,
                        onContinue = {
                            vm.requestAuditConsent { route -> navController.navigate(route) }
                        }
                    )
                }

                // 12 · Cloud Consent
                composable(Routes.CLOUD_CONSENT) {
                    CloudConsentScreen(
                        consent = ui.pendingConsent,
                        onEditText = vm::updateConsentEditedText,
                        onAllowAndSend = {
                            vm.approveCloudConsent(
                                onNavigate = { route, popReading ->
                                    navController.navigate(route) {
                                        if (popReading) {
                                            popUpTo(Routes.TRUECOST_READING) { inclusive = true }
                                        } else {
                                            popUpTo(Routes.CLOUD_CONSENT) { inclusive = true }
                                        }
                                        launchSingleTop = true
                                    }
                                },
                                onErrorPop = { navController.popBackStack() }
                            )
                        },
                        onCancel = {
                            vm.cancelCloudConsent()
                            navController.popBackStack()
                        }
                    )
                }

                // 13 · Cloud Deep Audit Results
                composable(Routes.AUDIT_RESULTS) {
                    val effectiveTerms = vm.effectiveAuditTerms(ui.auditResult)
                    AuditResultsScreen(
                        result = ui.auditResult,
                        canSave = effectiveTerms != null && com.meya.truecost.domain.Finance.commitmentCost(effectiveTerms).total != null,
                        defaultSaveName = vm.defaultAuditSaveName(ui.auditResult),
                        isSpeaking = isSpeaking,
                        speechSourceLabel = speechSourceLabel,
                        onToggleSpeakAudit = vm::toggleSpeakAuditResults,
                        onOpenSavedPdf = vm::openSavedPdf,
                        onSaveCommitment = { name, date, cat ->
                            vm.stopSpeaking()
                            vm.saveAuditResultAsCommitment(name, date, cat)
                            navigateToTab(Routes.SUBSCRIPTIONS)
                        },
                        onBack = {
                            vm.stopSpeaking()
                            if (!navController.popBackStack(Routes.TRUECOST_HOME, false)) {
                                navController.popBackStack()
                            }
                        }
                    )
                }

                // 14 · Subscriptions
                composable(Routes.SUBSCRIPTIONS) {
                    SubscriptionsScreen(
                        commitments = persisted.commitments,
                        onScanOffer = { navController.navigate(Routes.TRUECOST_SCAN) },
                        onOpenDetail = { id -> navController.navigate(Routes.subscriptionDetail(id)) }
                    )
                }

                // 15 · Subscription detail
                composable(
                    route = Routes.SUBSCRIPTION_DETAIL,
                    arguments = listOf(navArgument("id") { type = NavType.StringType })
                ) { entry ->
                    val id = entry.arguments?.getString("id")
                    val commitment = persisted.commitments.firstOrNull { it.id == id }
                    SubscriptionDetailScreen(
                        commitment = commitment,
                        globalRemindersEnabled = persisted.remindersEnabled,
                        onBack = { navController.popBackStack() },
                        onToggleReminder = vm::toggleCommitmentReminder,
                        onOpenContractPdf = vm::openSavedPdf,
                        onSeeOriginalTerms = { c ->
                            vm.openExistingScan(
                                ScanRecord(
                                    id = c.id,
                                    name = c.name,
                                    category = c.category,
                                    text = c.text,
                                    terms = c.terms,
                                    source = c.source
                                )
                            )
                            navController.navigate(Routes.truecostEvidence(c.id))
                        }
                    )
                }

                // 16 · Add Expense
                composable(Routes.ADD_EXPENSE) {
                    AddExpenseScreen(
                        draft = ui.expenseDraft,
                        onParseSentence = vm::parseExpenseSentence,
                        onInvalidateParse = vm::invalidateExpenseParse,
                        onConfirmSave = { paise, cat, note ->
                            vm.confirmAndSaveExpense(paise, cat, note)
                            navController.navigate(Routes.ACTIVITY) {
                                popUpTo(Routes.ADD_EXPENSE) { inclusive = true }
                            }
                        }
                    )
                }

                // 17 · Activity
                composable(Routes.ACTIVITY) {
                    ActivityScreen(
                        expenses = persisted.expenses,
                        onAddExpense = { navController.navigate(Routes.ADD_EXPENSE) },
                        onOpenInsights = { navController.navigate(Routes.INSIGHTS) },
                        onDeleteExpense = vm::deleteExpense
                    )
                }

                // 18 · Insights
                composable(Routes.INSIGHTS) {
                    InsightsScreen(expenses = persisted.expenses)
                }

                // 19 · Settings
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        allowCloudAi = persisted.allowCloudAi,
                        allowCloudVoice = persisted.allowCloudVoice,
                        defaultScanMode = persisted.defaultScanMode,
                        remindersEnabled = persisted.remindersEnabled,
                        selectedVoice = persisted.selectedVoice,
                        selectedLanguage = persisted.selectedLanguage,
                        isCloudConfigured = vm.isCloudConfigured,
                        onToggleCloudAi = vm::setAllowCloudAi,
                        onToggleCloudVoice = vm::setAllowCloudVoice,
                        onSelectDefaultMode = vm::setDefaultScanMode,
                        onSelectVoice = vm::setSelectedVoice,
                        onSelectLanguage = vm::setSelectedLanguage,
                        onToggleReminders = vm::setRemindersEnabled
                    )
                }
            }
        }
    }
}
