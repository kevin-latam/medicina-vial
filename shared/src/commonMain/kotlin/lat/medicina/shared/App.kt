package lat.medicina.shared
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import lat.medicina.shared.domain.model.QuizActivity
import lat.medicina.shared.domain.service.addBrowserPopStateListener
import lat.medicina.shared.domain.service.pushBrowserHistoryState
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.CertificateEffect
import lat.medicina.shared.presentation.CertificateStep
import lat.medicina.shared.presentation.CertificateViewModel
import lat.medicina.shared.presentation.DebtQuizViewModel
import lat.medicina.shared.presentation.InvoiceReceiptViewModel
import lat.medicina.shared.presentation.QuizScreenStep
import lat.medicina.shared.presentation.navigation.AppDestination
import lat.medicina.shared.presentation.ui.AuthScreen
import lat.medicina.shared.presentation.ui.CalculatingScreen
import lat.medicina.shared.presentation.ui.CertificateFlowActions
import lat.medicina.shared.presentation.ui.CertificateFlowScreen
import lat.medicina.shared.presentation.ui.IntroScreen
import lat.medicina.shared.presentation.ui.InvoiceReceiptScreen
import lat.medicina.shared.presentation.ui.QuizStepperScreen
import lat.medicina.shared.presentation.ui.theme.AppTheme
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.medicina_logo
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.KoinContext
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun App(modifier: Modifier = Modifier) {
    KoinContext {
        AppContent(modifier = modifier)
    }
}

private const val CERTIFICATE_PILL_CORNER_PERCENT = 50

@Suppress("LongMethod", "CyclomaticComplexMethod", "FunctionNaming")
@Composable
private fun AppContent(
    modifier: Modifier = Modifier,
    viewModel: DebtQuizViewModel = koinViewModel(),
    authViewModel: AuthViewModel = koinViewModel(),
    invoiceViewModel: InvoiceReceiptViewModel = koinViewModel(),
    certificateViewModel: CertificateViewModel = koinViewModel(),
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val accountStore by authViewModel.accountStore.collectAsStateWithLifecycle()
    val certificateState by certificateViewModel.uiState.collectAsStateWithLifecycle()
    val clipboardManager = LocalClipboardManager.current
    val hasPersistedAccount = accountStore.activeUserId != null
    var showAuth by remember { mutableStateOf(!hasPersistedAccount) }
    var accountMenuExpanded by remember { mutableStateOf(false) }
    val navController = rememberNavController()
    LaunchedEffect(certificateViewModel) {
        certificateViewModel.effects.collect { effect ->
            if (effect is CertificateEffect.CopyPickupCode) {
                clipboardManager.setText(AnnotatedString(effect.code))
            }
        }
    }
    LaunchedEffect(authState) {
        when (authState) {
            is AuthUiState.SignedIn -> {
                showAuth = false
                val token = authViewModel.activeAccessToken()
                invoiceViewModel.loadLatestInvoice(token)
                certificateViewModel.onLoadEntitlement(
                    userId = accountStore.activeUserId ?: (authState as? AuthUiState.SignedIn)?.session?.user?.id,
                    accessToken = token,
                )
            }
            is AuthUiState.SignedOut -> {
                showAuth = accountStore.activeUserId == null
                invoiceViewModel.clearLatestInvoice()
                certificateViewModel.onClearSession()
            }
            is AuthUiState.Error -> {
                showAuth = accountStore.activeUserId == null
                invoiceViewModel.clearLatestInvoice()
                certificateViewModel.onClearSession()
            }
            is AuthUiState.Loading -> Unit
        }
    }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestInvoice by invoiceViewModel.latestInvoice.collectAsStateWithLifecycle()
    val isLoadingLatestInvoice by invoiceViewModel.isLoadingLatestInvoice.collectAsStateWithLifecycle()
    val invoiceSaveState by invoiceViewModel.saveState.collectAsStateWithLifecycle()
    var savedInvoiceCardDismissed by remember { mutableStateOf(false) }
    LaunchedEffect(latestInvoice?.invoiceId) {
        savedInvoiceCardDismissed = false
    }
    LaunchedEffect(uiState.step) {
        val step = uiState.step
        if (step is QuizScreenStep.Result &&
            navController.currentDestination?.hasRoute<AppDestination.Quiz>() == true
        ) {
            val destination = AppDestination.Invoice(step.invoice.invoiceId)
            navController.navigate(destination) {
                popUpTo<AppDestination.Quiz> { inclusive = true }
                launchSingleTop = true
            }
            pushBrowserHistoryState(destination.browserPath())
        }
    }
    DisposableEffect(showAuth, uiState.step, navController) {
        val removeListener = addBrowserPopStateListener {
            when {
                showAuth -> showAuth = false
                navController.currentDestination?.hasRoute<AppDestination.Invoice>() == true -> {
                    viewModel.resetQuiz()
                    navController.popBackStack()
                }
                navController.currentDestination?.hasRoute<AppDestination.Quiz>() == true -> {
                    val currentStep = uiState.step
                    if (currentStep is QuizScreenStep.QuestionStep) {
                        if (currentStep.stepIndex > 0) viewModel.previousStep()
                        else {
                            viewModel.resetQuiz()
                            navController.popBackStack()
                        }
                    } else if (currentStep is QuizScreenStep.Calculating) {
                        Unit
                    } else {
                        viewModel.resetQuiz()
                        navController.popBackStack()
                    }
                }
                else -> navController.popBackStack()
            }
        }
        onDispose(removeListener)
    }
    AppTheme {
        Scaffold(
            modifier = modifier,
            containerColor = BabyBlue
        ) { paddingValues ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BabyBlue)
                ) {
                    BoxWithConstraints {
                        val logoWidth = if (maxWidth < 600.dp) 120.dp else 160.dp
                        val logoHeight = 48.dp
                        val headerTopPadding = if (maxWidth < 600.dp) 4.dp else 8.dp
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(60.dp)
                                .background(BabyBlue)
                                .padding(start = 16.dp, top = headerTopPadding, end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Image(
                                painter = painterResource(Res.drawable.medicina_logo),
                                contentDescription = "medicina.lat",
                                modifier = Modifier
                                    .width(logoWidth)
                                    .height(logoHeight)
                                    .clickable(
                                        interactionSource = null,
                                        indication = null,
                                        onClick = {
                                            val activeUserId = accountStore.activeUserId
                                                ?: (authState as? AuthUiState.SignedIn)?.session?.user?.id
                                            val isOnCert = navController.currentDestination
                                                ?.hasRoute<AppDestination.Certificate>() == true
                                            if (isOnCert) {
                                                viewModel.resetQuiz()
                                                navController.popBackStack<AppDestination.Home>(
                                                    inclusive = false
                                                )
                                            } else if (activeUserId != null) {
                                                certificateViewModel.onLoadEntitlement(
                                                    userId = activeUserId,
                                                    accessToken = authViewModel.activeAccessToken(),
                                                )
                                                navController.navigate(AppDestination.Certificate) {
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(AppDestination.Certificate.browserPath())
                                            } else {
                                                showAuth = true
                                            }
                                        }
                                    ),
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart
                            )
                            val hasActiveCertificate =
                                certificateState.step is CertificateStep.ActiveTemporary ||
                                    certificateState.step is CertificateStep.PhysicalClaimed
                            Surface(
                                onClick = {
                                    val activeUserId = accountStore.activeUserId
                                        ?: (authState as? AuthUiState.SignedIn)?.session?.user?.id
                                    if (activeUserId == null) {
                                        showAuth = true
                                    } else {
                                        certificateViewModel.onLoadEntitlement(
                                            userId = activeUserId,
                                            accessToken = authViewModel.activeAccessToken(),
                                        )
                                        navController.navigate(AppDestination.Certificate) {
                                            launchSingleTop = true
                                        }
                                        pushBrowserHistoryState(AppDestination.Certificate.browserPath())
                                    }
                                },
                                shape = RoundedCornerShape(CERTIFICATE_PILL_CORNER_PERCENT),
                                color = HeroCream,
                                border = BorderStroke(2.dp, HeroInk),
                            ) {
                                Text(
                                    text = if (hasActiveCertificate) "Mi Certificado" else "Certificado Temporal",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = HeroInk,
                                )
                            }
                            val activeAccount = accountStore.accounts.find {
                                it.userId == accountStore.activeUserId
                            }
                            val otherAccounts = accountStore.accounts.filterNot {
                                it.userId == accountStore.activeUserId
                            }
                            if (activeAccount == null) {
                                Surface(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable(
                                            interactionSource = null,
                                            indication = null
                                        ) { showAuth = true },
                                    shape = CircleShape,
                                    color = HeroCream,
                                    border = BorderStroke(2.dp, HeroInk)
                                ) {}
                            } else {
                                Box {
                                    val initial = activeAccount.email.firstOrNull()?.uppercase() ?: "U"
                                    Surface(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = null,
                                                indication = null
                                            ) { accountMenuExpanded = true },
                                        shape = CircleShape,
                                        color = Color(0xFF0284C7),
                                        border = BorderStroke(2.dp, Color(0xFFBAE6FD))
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = initial,
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = accountMenuExpanded,
                                        onDismissRequest = { accountMenuExpanded = false },
                                        containerColor = HeroCream,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.widthIn(min = 260.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(
                                                horizontal = 16.dp,
                                                vertical = 10.dp
                                            )
                                        ) {
                                            Text(
                                                text = "Sesión iniciada como",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = HeroInk.copy(alpha = 0.65f)
                                            )
                                            Text(
                                                text = activeAccount.email,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = HeroInk
                                            )
                                        }
                                        HorizontalDivider()
                                        if (otherAccounts.isNotEmpty()) {
                                            Text(
                                                text = "Cambiar de cuenta",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = HeroInk.copy(alpha = 0.65f),
                                                modifier = Modifier.padding(
                                                    start = 16.dp,
                                                    top = 8.dp,
                                                    bottom = 4.dp
                                                )
                                            )
                                            otherAccounts.forEach { account ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                        ) {
                                                            Surface(
                                                                modifier = Modifier.size(24.dp),
                                                                shape = CircleShape,
                                                                color = Color(0xFFE0F2FE)
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Text(
                                                                        text = account.email.firstOrNull()?.uppercase() ?: "U",
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        color = Color(0xFF0284C7),
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                            }
                                                            Text(
                                                                account.email,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = HeroInk
                                                            )
                                                        }
                                                    },
                                                    onClick = {
                                                        accountMenuExpanded = false
                                                        invoiceViewModel.clearLatestInvoice()
                                                        savedInvoiceCardDismissed = false
                                                        viewModel.resetQuiz()
                                                        navController.popBackStack<AppDestination.Home>(
                                                            inclusive = false
                                                        )
                                                        authViewModel.switchAccount(account.userId)
                                                    }
                                                )
                                            }
                                            HorizontalDivider()
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Añadir otra cuenta", color = HeroInk) },
                                            onClick = {
                                                accountMenuExpanded = false
                                                showAuth = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Cerrar sesión",
                                                    color = MaterialTheme.colorScheme.error,
                                                    fontWeight = FontWeight.Medium
                                                )
                                            },
                                            onClick = {
                                                accountMenuExpanded = false
                                                invoiceViewModel.clearLatestInvoice()
                                                savedInvoiceCardDismissed = false
                                                viewModel.resetQuiz()
                                                authViewModel.signOutActiveAccount()
                                                navController.popBackStack<AppDestination.Home>(
                                                    inclusive = false
                                                )
                                                showAuth = true
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) {
                        val contentWidth = minOf(maxWidth, 1680.dp)
                        val horizontalPadding = if (maxWidth < 600.dp) 16.dp else 24.dp
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .width(contentWidth)
                                .fillMaxSize()
                                .padding(horizontal = horizontalPadding)
                        ) {
                            NavHost(
                                navController = navController,
                                startDestination = AppDestination.Home,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                composable<AppDestination.Home> {
                                    IntroScreen(
                                        savedInvoice = latestInvoice,
                                        onOpenSavedInvoice = { invoice ->
                                            viewModel.openSavedInvoice(invoice)
                                            val destination = AppDestination.Invoice(invoice.invoiceId)
                                            navController.navigate(destination) {
                                                launchSingleTop = true
                                            }
                                            pushBrowserHistoryState(destination.browserPath())
                                        },
                                        onStartQuiz = {
                                            viewModel.startQuiz()
                                            navController.navigate(AppDestination.Quiz) {
                                                launchSingleTop = true
                                            }
                                            pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                        },
                                        onDisputeInvoice = {
                                            invoiceViewModel.clearLatestInvoice()
                                            savedInvoiceCardDismissed = false
                                            viewModel.resetQuiz()
                                            viewModel.startQuiz()
                                            navController.navigate(AppDestination.Quiz) {
                                                launchSingleTop = true
                                            }
                                            pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                        },
                                        onDismissSavedInvoice = { savedInvoiceCardDismissed = true },
                                        showSavedInvoiceCard = latestInvoice != null && !savedInvoiceCardDismissed,
                                        isPrimaryActionLoading = authState is AuthUiState.Loading ||
                                            isLoadingLatestInvoice
                                    )
                                }
                                composable<AppDestination.Quiz> {
                                    when (val step = uiState.step) {
                                        is QuizScreenStep.QuestionStep -> QuizStepperScreen(
                                            uiState = uiState,
                                            stepIndex = step.stepIndex,
                                            onSelectCountry = viewModel::selectCountry,
                                            onUpdateBirthYear = viewModel::updateBirthYear,
                                            onSelectChildren = viewModel::selectChildren,
                                            onSelectSector = viewModel::selectSector,
                                            onSelectStealthOption = viewModel::selectStealthOption,
                                            onNext = viewModel::nextStep,
                                            onBack = {
                                                if (step.stepIndex > 0) viewModel.previousStep()
                                                else {
                                                    viewModel.resetQuiz()
                                                    navController.popBackStack<AppDestination.Home>(
                                                        inclusive = false
                                                    )
                                                }
                                            }
                                        )
                                        is QuizScreenStep.Calculating -> CalculatingScreen(
                                            statusMessageEs = step.statusMessageEs
                                        )
                                        is QuizScreenStep.Result -> InvoiceReceiptScreen(
                                            invoice = step.invoice,
                                            accessToken = authViewModel.activeAccessToken(),
                                            saveState = invoiceSaveState,
                                            onSaveInvoice = invoiceViewModel::saveForAuthenticatedUser,
                                            onReset = {
                                                invoiceViewModel.clearLatestInvoice()
                                                savedInvoiceCardDismissed = false
                                                viewModel.resetQuiz()
                                                viewModel.startQuiz()
                                                navController.navigate(AppDestination.Quiz) {
                                                    popUpTo<AppDestination.Invoice> { inclusive = true }
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                            }
                                        )
                                        is QuizScreenStep.Intro -> Unit
                                    }
                                }
                                composable<AppDestination.Invoice> {
                                    val invoice = (uiState.step as? QuizScreenStep.Result)?.invoice
                                        ?: latestInvoice
                                    if (invoice != null) {
                                        InvoiceReceiptScreen(
                                            invoice = invoice,
                                            accessToken = authViewModel.activeAccessToken(),
                                            saveState = invoiceSaveState,
                                            onSaveInvoice = invoiceViewModel::saveForAuthenticatedUser,
                                            onReset = {
                                                invoiceViewModel.clearLatestInvoice()
                                                savedInvoiceCardDismissed = false
                                                viewModel.resetQuiz()
                                                viewModel.startQuiz()
                                                navController.navigate(AppDestination.Quiz) {
                                                    popUpTo<AppDestination.Invoice> { inclusive = true }
                                                    launchSingleTop = true
                                                }
                                                pushBrowserHistoryState(AppDestination.Quiz.browserPath())
                                            }
                                        )
                                    }
                                }
                                composable<AppDestination.Certificate> {
                                    val activeUserId = accountStore.activeUserId
                                        ?: (authState as? AuthUiState.SignedIn)?.session?.user?.id
                                    val token = authViewModel.activeAccessToken()
                                    CertificateFlowScreen(
                                        uiState = certificateState,
                                        actions = CertificateFlowActions(
                                            onDobChange = certificateViewModel::onDobChange,
                                            onSexSelect = certificateViewModel::onSexSelect,
                                            onSubmitTriage = {
                                                certificateViewModel.onSubmitTriage(
                                                    userId = activeUserId,
                                                    accessToken = token,
                                                )
                                            },
                                            onCancelPayment = {
                                                certificateViewModel.onCancelPayment(accessToken = token)
                                            },
                                            onCopyPickupCode = certificateViewModel::onCopyPickupCode,
                                            onRefresh = {
                                                certificateViewModel.onLoadEntitlement(
                                                    userId = activeUserId,
                                                    accessToken = token,
                                                )
                                            },
                                            onRetry = certificateViewModel::onRetryFromError,
                                            onBackHome = {
                                                navController.popBackStack<AppDestination.Home>(
                                                    inclusive = false
                                                )
                                            },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .background(HeroInk.copy(alpha = 0.88f))
                            .clipToBounds(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        val tickerScrollState = rememberScrollState()
                        var tickerCopyWidth by remember { mutableFloatStateOf(0f) }
                        var tickerSnapshotText by remember { mutableStateOf("") }
                        LaunchedEffect(uiState.tickerActivities) {
                            if (tickerSnapshotText.isEmpty() && uiState.tickerActivities.isNotEmpty()) {
                                tickerSnapshotText = uiState.tickerActivities.joinToString("   •   ") { activity ->
                                    "${activity.fullName}(${activity.countryCode}) · $${formatTickerAmount(activity)}"
                                }
                            }
                        }
                        LaunchedEffect(Unit) {
                            while (true) {
                                delay(90_000)
                                tickerScrollState.scrollTo(0)
                                tickerCopyWidth = 0f
                                tickerSnapshotText = uiState.tickerActivities.joinToString("   •   ") { activity ->
                                    "${activity.fullName}(${activity.countryCode}) · $${formatTickerAmount(activity)}"
                                }
                            }
                        }
                        if (uiState.tickerActivities.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(tickerScrollState)
                                    .onGloballyPositioned { coordinates ->
                                        tickerCopyWidth = coordinates.size.width / 2f
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(2) {
                                    Text(
                                        text = tickerSnapshotText,
                                        modifier = Modifier.padding(end = 48.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = HeroCream,
                                        letterSpacing = 1.sp,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        LaunchedEffect(tickerCopyWidth) {
                            while (tickerCopyWidth > 0f) {
                                if (tickerScrollState.value >= tickerCopyWidth.toInt()) {
                                    tickerScrollState.scrollTo(0)
                                } else {
                                    tickerScrollState.scrollBy(0.6f)
                                }
                                delay(16)
                            }
                        }
                    }
                }
                if (showAuth) {
                    AuthScreen(
                        authState = authState,
                        onSignIn = authViewModel::signIn,
                        onSignUp = authViewModel::signUp,
                        onLaunchOAuth = authViewModel::launchOAuth,
                        onClose = { showAuth = false }
                    )
                }
            }
        }
    }
}
private fun formatTickerAmount(activity: QuizActivity): String {
    val cents = (activity.debtAmountUsd * 100).toLong()
    val whole = cents / 100
    val fraction = (cents % 100).toString().padStart(2, '0')
    val grouped = whole.toString()
        .reversed()
        .chunked(3)
        .joinToString(".")
        .reversed()
    return "$grouped,$fraction"
}
