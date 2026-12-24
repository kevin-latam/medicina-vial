package lat.medicina.shared

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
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
import lat.medicina.shared.domain.service.openExternalUrl
import lat.medicina.shared.domain.service.pushBrowserHistoryState
import lat.medicina.shared.domain.service.readInitialVerifyToken
import lat.medicina.shared.presentation.AuthUiState
import lat.medicina.shared.presentation.AuthViewModel
import lat.medicina.shared.presentation.CertificateEffect
import lat.medicina.shared.presentation.CertificateUiState
import lat.medicina.shared.presentation.CertificateViewModel
import lat.medicina.shared.presentation.LocalGoogleSignIn
import lat.medicina.shared.presentation.VerifyCertificateUiState
import lat.medicina.shared.presentation.VerifyCertificateViewModel
import lat.medicina.shared.presentation.navigation.AppDestination
import lat.medicina.shared.presentation.ui.AccountAvatarButton
import lat.medicina.shared.presentation.ui.AppDrawerActions
import lat.medicina.shared.presentation.ui.AppDrawerSheet
import lat.medicina.shared.presentation.ui.AuthScreen
import lat.medicina.shared.presentation.ui.AuthActions
import lat.medicina.shared.presentation.ui.CertificateFlowActions
import lat.medicina.shared.presentation.ui.CertificateFlowScreen
import lat.medicina.shared.presentation.ui.IntroScreen
import lat.medicina.shared.presentation.ui.MEDICINA_VIAL_PRIVACY_DOC_URL
import lat.medicina.shared.presentation.ui.VerifyCertificateScreen
import lat.medicina.shared.presentation.ui.theme.AppTheme
import lat.medicina.shared.presentation.ui.theme.BabyBlue
import lat.medicina.shared.presentation.ui.theme.HeroCream
import lat.medicina.shared.presentation.ui.theme.HeroInk
import lat.medicina.shared.presentation.ui.theme.StampRed
import lat.medicina.shared.resources.Res
import lat.medicina.shared.resources.medicina_logo
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.viewmodel.koinViewModel

private const val MAX_CONTENT_WIDTH_DP = 1680
private const val MOBILE_BREAKPOINT_DP = 600
private const val TOP_BAR_HEIGHT_DP = 68
private const val HEADER_TOP_PADDING_DP = 12
private const val HEADER_LOGO_HEIGHT_DP = 48
private const val FOOTER_HEIGHT_DP = 40
private const val FOOTER_BG_ALPHA = 0.92f
private const val FOOTER_TEXT =
    "© 2026 CONTIGO INGENIERÍA DIGITAL 0110 C.A. · Entorno DEMO (sin validez comercial)"

@Suppress("FunctionNaming")
@Composable
fun App(modifier: Modifier = Modifier) {
    AppContent(modifier = modifier)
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
    val session by authViewModel.session.collectAsStateWithLifecycle()
    val accountStore by authViewModel.accountStore.collectAsStateWithLifecycle()
    val certificateState by certificateViewModel.uiState.collectAsStateWithLifecycle()
    val verifyState by verifyViewModel.uiState.collectAsStateWithLifecycle()
    val initialVerifyToken = remember { readInitialVerifyToken() }
    val startDestination: AppDestination = remember(initialVerifyToken) {
        if (!initialVerifyToken.isNullOrBlank()) AppDestination.Verify(initialVerifyToken)
        else AppDestination.Home
    }
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val isHomeSelected = backStackEntry?.destination?.hasRoute<AppDestination.Certificate>() != true
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showAuth by remember { mutableStateOf(false) }
    val activeUserId = session?.user?.id
    val token = session?.accessToken
    var showDeleteAllConfirmation by remember(activeUserId) { mutableStateOf(false) }
    val closeAuth: () -> Unit = {
        showAuth = false
        if (authState !is AuthUiState.AwaitingEmailConfirmation) authViewModel.returnToForm()
    }

    LaunchedEffect(certificateViewModel) {
        certificateViewModel.effects.collect { effect ->
            when (effect) {
                is CertificateEffect.CopyPickupCode ->
                    clipboardManager.setText(AnnotatedString(effect.code))
                is CertificateEffect.ShowSnackbar ->
                    snackbarHostState.showSnackbar(effect.message)
            }
        }
    }
    LaunchedEffect(activeUserId) {
        certificateViewModel.onClearSession()
        if (activeUserId != null) certificateViewModel.onLoadEntitlement(activeUserId, token)
    }
    LaunchedEffect(authState) { showAuth = authState.dialogVisible(showAuth) }
    DisposableEffect(showAuth, authState, navController) {
        val removeListener = addBrowserPopStateListener {
            if (showAuth) closeAuth() else navController.popBackStack()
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
                accessToken = token,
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
                            isDeletingData = certificateState.isDeletingData,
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
                                    authViewModel.signOut()
                                    navController.popBackStack<AppDestination.Home>(inclusive = false)
                                },
                                onDeleteAllData = {
                                    scope.launch { drawerState.close() }
                                    showDeleteAllConfirmation = true
                                },
                            ),
                        )
                    }
                },
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Scaffold(
                        modifier = modifier,
                        containerColor = BabyBlue,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    ) { paddingValues ->
                        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                            Column(modifier = Modifier.fillMaxSize().background(BabyBlue)) {
                                AppTopBar(
                                    accountEmail = session?.user?.email,
                                    onLogoClick = {
                                        navController.popBackStack<AppDestination.Home>(inclusive = false)
                                    },
                                    onOpenDrawer = { scope.launch { drawerState.open() } },
                                )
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
                                        onDeleteCertificate = { certId ->
                                            certificateViewModel.onDeleteUserCertificate(
                                                userId = activeUserId,
                                                accessToken = token,
                                                certId = certId,
                                            )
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
                                val googleSignIn = LocalGoogleSignIn.current
                                AuthScreen(
                                    authState = authState,
                                    actions = AuthActions(
                                        onSignIn = authViewModel::signIn,
                                        onSignUp = authViewModel::signUp,
                                        onLaunchOAuth = { authViewModel.launchOAuth(it, googleSignIn) },
                                        onResend = authViewModel::resendConfirmationEmail,
                                        onReturn = authViewModel::returnToForm,
                                    ),
                                    onClose = closeAuth,
                                )
                            }
                            if (showDeleteAllConfirmation) {
                                val deletingUserId = activeUserId
                                DeleteConfirmationDialog(
                                    email = session?.user?.email.orEmpty(),
                                    busy = certificateState.isDeletingData,
                                    onConfirm = {
                                        certificateViewModel.onDeleteAllUserData(
                                            userId = deletingUserId,
                                            accessToken = token,
                                            onFailure = {
                                                showDeleteAllConfirmation = false
                                            },
                                            onComplete = {
                                                showDeleteAllConfirmation = false
                                                // Sign out only if the deleted account is still
                                                // the active session; a different account signed
                                                // in meanwhile must not be signed out.
                                                if (authViewModel.session.value?.user?.id ==
                                                    deletingUserId
                                                ) {
                                                    authViewModel.signOut()
                                                    navController
                                                        .popBackStack<AppDestination.Home>(
                                                            inclusive = false,
                                                        )
                                                }
                                            },
                                        )
                                    },
                                    onDismiss = { showDeleteAllConfirmation = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun AuthUiState.dialogVisible(current: Boolean) = when (this) {
    AuthUiState.SignedIn -> false
    is AuthUiState.Error, is AuthUiState.AwaitingEmailConfirmation -> true
    else -> current
}

@Suppress("FunctionNaming")
@Composable
private fun AppTopBar(
    accountEmail: String?,
    onLogoClick: () -> Unit,
    onOpenDrawer: () -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val isCompact = maxWidth < MOBILE_BREAKPOINT_DP.dp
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                DemoModeBadge(isCompact = isCompact)
                PrivacyBadge(
                    isCompact = isCompact,
                    onClick = { openExternalUrl(MEDICINA_VIAL_PRIVACY_DOC_URL) },
                )
            }
            AccountAvatarButton(accountEmail = accountEmail, onClick = onOpenDrawer)
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DemoModeBadge(isCompact: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = HeroCream,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Text(
            text = if (isCompact) "DEMO" else "DEMO · NO COMERCIAL",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun PrivacyBadge(
    isCompact: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clickable(
            interactionSource = null,
            indication = null,
            onClick = onClick,
        ),
        shape = RoundedCornerShape(6.dp),
        color = HeroCream,
        border = BorderStroke(1.5.dp, HeroInk),
    ) {
        Text(
            text = if (isCompact) "PRIVACIDAD" else "PRIVACIDAD VE",
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.ExtraBold,
            color = HeroInk,
        )
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DeleteConfirmationDialog(
    email: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = HeroCream,
        titleContentColor = HeroInk,
        textContentColor = HeroInk,
        title = {
            Text(
                text = "¿Eliminar tu cuenta y tus datos?",
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = "Se eliminarán definitivamente tu cuenta de Medicina Vial ($email), " +
                    "certificados, evaluaciones, entregas y borradores de este dispositivo. " +
                    "No se eliminará tu cuenta de Google. Esta acción no se puede deshacer.",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = !busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StampRed,
                    contentColor = HeroCream,
                ),
            ) {
                Text(
                    text = if (busy) "Eliminando…" else "Eliminar cuenta y datos",
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !busy,
                border = BorderStroke(1.dp, HeroInk),
            ) {
                Text("Cancelar", color = HeroInk)
            }
        },
    )
}

@Suppress("FunctionNaming", "LongParameterList")
@Composable
private fun AppMainNavHost(
    navController: NavHostController,
    startDestination: AppDestination,
    isAuthLoading: Boolean,
    certificateState: CertificateUiState,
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
            .defaultMinSize(minHeight = FOOTER_HEIGHT_DP.dp)
            .background(HeroInk.copy(alpha = FOOTER_BG_ALPHA))
            .padding(horizontal = 16.dp, vertical = 8.dp),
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
