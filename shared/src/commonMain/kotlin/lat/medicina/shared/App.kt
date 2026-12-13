package lat.medicina.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import kotlinx.coroutines.launch
import lat.medicina.shared.domain.service.addBrowserPopStateListener
import lat.medicina.shared.domain.service.pushBrowserHistoryState
import lat.medicina.shared.domain.service.readInitialVerifyToken
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.CertificateEffect
import lat.medicina.shared.presentation.CertificateViewModel
import lat.medicina.shared.presentation.VerifyCertificateUiState
import lat.medicina.shared.presentation.VerifyCertificateViewModel
import lat.medicina.shared.presentation.navigation.AppDestination
import lat.medicina.shared.presentation.ui.AppDrawerActions
import lat.medicina.shared.presentation.ui.AppDrawerSheet
import lat.medicina.shared.presentation.ui.AuthScreen
import lat.medicina.shared.presentation.ui.CertificateFlowActions
import lat.medicina.shared.presentation.ui.CertificateFlowScreen
import lat.medicina.shared.presentation.ui.IntroScreen
import lat.medicina.shared.presentation.ui.AccountAvatarButton
import lat.medicina.shared.presentation.ui.VerifyCertificateScreen
import lat.medicina.shared.presentation.ui.theme.AppTheme
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.medicina_logo
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.KoinContext
import org.koin.compose.viewmodel.koinViewModel

private const val MAX_CONTENT_WIDTH_DP = 1680
private const val MOBILE_BREAKPOINT_DP = 600
private const val TOP_BAR_HEIGHT_DP = 68
private const val HEADER_TOP_PADDING_DP = 12
private const val HEADER_LOGO_HEIGHT_DP = 48
private const val FOOTER_HEIGHT_DP = 40
private const val FOOTER_BG_ALPHA = 0.92f
private const val FOOTER_TEXT =
    "© 2026 CONTIGO INGENIERÍA DIGITAL 0110 C.A. · Todos los derechos reservados"

@Suppress("FunctionNaming")
@Composable
fun App(modifier: Modifier = Modifier) {
    KoinContext {
        AppContent(modifier = modifier)
    }
}

@Suppress("LongMethod", "FunctionNaming")
@Composable
private fun AppContent(
    modifier: Modifier = Modifier,
    authViewModel: AuthViewModel = koinViewModel(),
    certificateViewModel: CertificateViewModel = koinViewModel(),
    verifyViewModel: VerifyCertificateViewModel = koinViewModel(),
) {
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val accountStore by authViewModel.accountStore.collectAsStateWithLifecycle()
    val certificateState by certificateViewModel.uiState.collectAsStateWithLifecycle()
    val verifyState by verifyViewModel.uiState.collectAsStateWithLifecycle()
    val initialVerifyToken = remember { readInitialVerifyToken() }
    val startDestination: AppDestination = remember(initialVerifyToken) {
        if (!initialVerifyToken.isNullOrBlank()) AppDestination.Verify(initialVerifyToken)
        else AppDestination.Home
    }
    val clipboardManager = LocalClipboardManager.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isHomeSelected = backStackEntry?.destination?.hasRoute<AppDestination.Certificate>() != true
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showAuth by remember { mutableStateOf(false) }

    val activeUserId = accountStore.activeUserId
        ?: (authState as? AuthUiState.SignedIn)?.session?.user?.id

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
                certificateViewModel.onLoadEntitlement(
                    userId = activeUserId,
                    accessToken = authViewModel.activeAccessToken(),
                )
            }
            is AuthUiState.SignedOut, is AuthUiState.Error -> certificateViewModel.onClearSession()
            is AuthUiState.Loading -> Unit
        }
    }
    DisposableEffect(showAuth, navController) {
        val removeListener = addBrowserPopStateListener {
            if (showAuth) showAuth = false else navController.popBackStack()
        }
        onDispose(removeListener)
    }

    val openNewCertificateFlow: () -> Unit = {
        if (activeUserId == null) {
            showAuth = true
        } else {
            certificateViewModel.onStartNewCertificate(activeUserId)
            navController.navigate(AppDestination.Certificate) { launchSingleTop = true }
            pushBrowserHistoryState(AppDestination.Certificate.browserPath())
        }
    }

    val openCertificateList: () -> Unit = {
        if (activeUserId == null) {
            showAuth = true
        } else {
            certificateViewModel.onOpenCertificateList(
                userId = activeUserId,
                accessToken = authViewModel.activeAccessToken(),
            )
            navController.navigate(AppDestination.Certificate) { launchSingleTop = true }
            pushBrowserHistoryState(AppDestination.Certificate.browserPath())
        }
    }

    AppTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        AppDrawerSheet(
                            accountStore = accountStore,
                            isHomeSelected = isHomeSelected,
                            actions = AppDrawerActions(
                                onGoHome = {
                                    scope.launch { drawerState.close() }
                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                },
                                onOpenCertificate = {
                                    scope.launch { drawerState.close() }
                                    openCertificateList()
                                },
                                onOpenSignIn = {
                                    scope.launch { drawerState.close() }
                                    showAuth = true
                                },
                                onSwitchAccount = { userId ->
                                    scope.launch { drawerState.close() }
                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                    authViewModel.switchAccount(userId)
                                },
                                onSignOut = {
                                    scope.launch { drawerState.close() }
                                    authViewModel.signOutActiveAccount()
                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                },
                            ),
                        )
                    }
                },
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Scaffold(modifier = modifier, containerColor = BabyBlue) { paddingValues ->
                        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                            Column(modifier = Modifier.fillMaxSize().background(BabyBlue)) {
                                val activeAccountEmail = accountStore.accounts
                                    .find { it.userId == accountStore.activeUserId }
                                    ?.email
                                AppTopBar(
                                    accountEmail = activeAccountEmail,
                                    onLogoClick = {
                                        navController.popBackStack<AppDestination.Home>(inclusive = false)
                                    },
                                    onOpenDrawer = { scope.launch { drawerState.open() } },
                                )
                                val token = authViewModel.activeAccessToken()
                                AppMainNavHost(
                                    navController = navController,
                                    startDestination = startDestination,
                                    isAuthLoading = authState is AuthUiState.Loading,
                                    certificateState = certificateState,
                                    verifyState = verifyState,
                                    onVerifyToken = verifyViewModel::verify,
                                    certificateActions = CertificateFlowActions(
                                        onTriageEvent = certificateViewModel::onTriageEvent,
                                        onTriageNext = {
                                            certificateViewModel.onTriageNext(
                                                userId = activeUserId,
                                                accessToken = token,
                                            )
                                        },
                                        onTriageBack = {
                                            certificateViewModel.onTriageBack(
                                                onExit = {
                                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                                },
                                            )
                                        },
                                        onHomeExamEvent = { event ->
                                            certificateViewModel.onHomeExamEvent(event, token)
                                        },
                                        onSelectCertificate = { cert ->
                                            certificateViewModel.onSelectCertificate(cert, token)
                                        },
                                        onNewCertificate = { certificateViewModel.onStartNewCertificate(activeUserId) },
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
                                            navController.popBackStack<AppDestination.Home>(inclusive = false)
                                        },
                                    ),
                                    onOpenCertificateFlow = openNewCertificateFlow,
                                    modifier = Modifier.fillMaxWidth().weight(1f),
                                )
                                if (shouldShowAppFooter()) AppFooter()
                            }
                            if (showAuth) {
                                AuthScreen(
                                    authState = authState,
                                    onSignIn = authViewModel::signIn,
                                    onSignUp = authViewModel::signUp,
                                    onLaunchOAuth = authViewModel::launchOAuth,
                                    onClose = { showAuth = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun AppTopBar(
    accountEmail: String?,
    onLogoClick: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(TOP_BAR_HEIGHT_DP.dp)
                .background(BabyBlue)
                .padding(start = 16.dp, top = HEADER_TOP_PADDING_DP.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val logoPainter = painterResource(Res.drawable.medicina_logo)
            val logoIntrinsic = logoPainter.intrinsicSize
            val logoAspect = if (logoIntrinsic.height > 0f) {
                logoIntrinsic.width / logoIntrinsic.height
            } else {
                1f
            }
            Image(
                painter = logoPainter,
                contentDescription = "medicina.lat",
                modifier = Modifier
                    .height(HEADER_LOGO_HEIGHT_DP.dp)
                    .width((HEADER_LOGO_HEIGHT_DP * logoAspect).dp)
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        onClick = onLogoClick,
                    ),
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
            )
            AccountAvatarButton(
                accountEmail = accountEmail,
                onClick = onOpenDrawer,
            )
        }
    }
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun AppMainNavHost(
    navController: NavHostController,
    startDestination: AppDestination,
    isAuthLoading: Boolean,
    certificateState: lat.medicina.shared.presentation.CertificateUiState,
    verifyState: VerifyCertificateUiState,
    onVerifyToken: (String) -> Unit,
    certificateActions: CertificateFlowActions,
    onOpenCertificateFlow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier) {
        val contentWidth = minOf(maxWidth, MAX_CONTENT_WIDTH_DP.dp)
        val horizontalPadding = if (maxWidth < MOBILE_BREAKPOINT_DP.dp) 16.dp else 24.dp
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .width(contentWidth)
                .fillMaxSize()
                .padding(horizontal = horizontalPadding),
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize(),
            ) {
                composable<AppDestination.Home> {
                    IntroScreen(
                        onOpenCertificateFlow = onOpenCertificateFlow,
                        isPrimaryActionLoading = isAuthLoading,
                    )
                }
                composable<AppDestination.Certificate> {
                    CertificateFlowScreen(
                        uiState = certificateState,
                        actions = certificateActions,
                    )
                }
                composable<AppDestination.Verify> { backStackEntry ->
                    val route = backStackEntry.toRoute<AppDestination.Verify>()
                    val currentOnVerify by rememberUpdatedState(onVerifyToken)
                    LaunchedEffect(route.token) {
                        currentOnVerify(route.token)
                    }
                    VerifyCertificateScreen(
                        uiState = verifyState,
                        onRetry = { currentOnVerify(route.token) },
                        onGoHome = {
                            navController.navigate(AppDestination.Home) {
                                popUpTo(navController.graph.startDestinationId) { inclusive = true }
                                launchSingleTop = true
                            }
                            pushBrowserHistoryState(AppDestination.Home.browserPath())
                        },
                    )
                }
            }
        }
    }
}

/** Android renders its own dark system-bar strips and hides the in-app footer. */
internal expect fun shouldShowAppFooter(): Boolean

@Suppress("FunctionNaming")
@Composable
private fun AppFooter() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(FOOTER_HEIGHT_DP.dp)
            .background(HeroInk.copy(alpha = FOOTER_BG_ALPHA))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = FOOTER_TEXT,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = HeroCream,
            letterSpacing = 0.5.sp,
            textAlign = TextAlign.Center,
        )
    }
}
