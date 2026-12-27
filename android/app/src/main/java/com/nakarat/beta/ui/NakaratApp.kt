package com.nakarat.beta.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nakarat.beta.NakaratViewModel
import com.nakarat.beta.data.AppLanguage
import com.nakarat.beta.data.GameMode
import com.nakarat.beta.data.ScanError
import com.nakarat.beta.ui.components.CardSurfaceBox
import com.nakarat.beta.ui.components.CircleIconButton
import com.nakarat.beta.ui.components.MusicNotesHero
import com.nakarat.beta.ui.components.MutedBody
import com.nakarat.beta.ui.components.NakaratBackground
import com.nakarat.beta.ui.components.BrandIcon
import com.nakarat.beta.ui.components.NakaratLogo
import com.nakarat.beta.ui.components.PrimaryButton
import com.nakarat.beta.ui.components.QrFaceLabel
import com.nakarat.beta.ui.components.ScreenTitle
import com.nakarat.beta.ui.components.SecondaryButton
import com.nakarat.beta.ui.components.SpotifyConnectButton
import com.nakarat.beta.ui.components.TaglinePill
import com.nakarat.beta.ui.components.ViewfinderCorners
import com.nakarat.beta.ui.components.VinylRecord
import com.nakarat.beta.ui.components.WaveformStrip
import com.nakarat.beta.ui.screens.HiddenPlayerScreen
import com.nakarat.beta.ui.screens.ScannerScreen
import com.nakarat.beta.ui.theme.BosphorusTeal
import com.nakarat.beta.ui.theme.BorderSubtle
import com.nakarat.beta.ui.theme.CardSurface
import com.nakarat.beta.ui.theme.NakaratCrimson
import com.nakarat.beta.ui.theme.Poppins
import com.nakarat.beta.ui.theme.PrimaryText
import com.nakarat.beta.ui.theme.SecondarySurface
import com.nakarat.beta.ui.theme.SecondaryText
import com.nakarat.beta.ui.theme.SpotifyGreen
import com.nakarat.beta.ui.theme.WarmAmber

private object Routes {
    const val Welcome = "welcome"
    const val HowTo = "howto"
    const val Rules = "rules"
    const val Spotify = "spotify"
    const val GameMode = "gamemode"
    const val Home = "home"
    const val Scanner = "scanner"
    const val Player = "player"
    const val Settings = "settings"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NakaratApp(
    viewModel: NakaratViewModel,
    incomingIntent: android.content.Intent?,
    onConnectSpotify: () -> Unit,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()
    val bootSettings by viewModel.bootSettings.collectAsStateWithLifecycle()
    val copy = copyFor(settings.language)
    val boot = bootSettings
    if (boot == null) {
        NakaratBackground { }
        return
    }
    val nav = rememberNavController()
    var diagnosticsOpen by remember { mutableStateOf(false) }
    val start = if (boot.onboardingComplete) Routes.Home else Routes.Welcome

    LaunchedEffect(incomingIntent?.data) {
        viewModel.handleAuthRedirect(incomingIntent?.data)
    }

    LaunchedEffect(session.authCompletedTick) {
        if (session.authCompletedTick > 0 && !settings.onboardingComplete) {
            nav.navigate(Routes.GameMode) {
                launchSingleTop = true
            }
        }
    }

    CompositionLocalProvider(LocalCopy provides copy) {
        NavHost(navController = nav, startDestination = start) {
            composable(Routes.Welcome) {
                WelcomeScreen(
                    language = settings.language,
                    onLanguage = viewModel::setLanguage,
                    onContinue = { nav.navigate(Routes.HowTo) },
                )
            }
            composable(Routes.HowTo) {
                FirstTimeScreen(
                    onRules = { nav.navigate(Routes.Rules) },
                    onContinue = { nav.navigate(Routes.Spotify) },
                )
            }
            composable(Routes.Rules) {
                RulesScreen(
                    onBack = {
                        if (settings.onboardingComplete) nav.popBackStack()
                        else nav.popBackStack()
                    },
                    onContinue = {
                        if (settings.onboardingComplete) nav.popBackStack()
                        else nav.navigate(Routes.Spotify)
                    },
                    onReadFullRules = { viewModel.openDetailedRules(it) },
                )
            }
            composable(Routes.Spotify) {
                SpotifyConnectScreen(
                    connected = settings.isSpotifyConnected,
                    authInProgress = session.authInProgress,
                    authError = session.authError,
                    authFailure = session.authFailure,
                    onConnect = onConnectSpotify,
                    onInstallSpotify = { viewModel.openSpotifyStore() },
                    onDemo = {
                        viewModel.setDemoMode(true)
                        nav.navigate(Routes.GameMode)
                    },
                    onContinueConnected = { nav.navigate(Routes.GameMode) },
                )
            }
            composable(Routes.GameMode) {
                GameModeScreen(
                    selected = settings.gameMode,
                    onSelect = viewModel::setGameMode,
                    onContinue = {
                        viewModel.completeOnboarding()
                        nav.navigate(Routes.Home) {
                            popUpTo(Routes.Welcome) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.Home) {
                HomeScreen(
                    onPlay = { nav.navigate(Routes.Scanner) },
                    onRules = { nav.navigate(Routes.Rules) },
                    onSettings = { nav.navigate(Routes.Settings) },
                    onDiagnostics = { diagnosticsOpen = true },
                    onReadFullRules = { viewModel.openDetailedRules(it) },
                )
            }
            composable(Routes.Scanner) {
                ScannerScreen(
                    viewModel = viewModel,
                    connected = settings.isSpotifyConnected,
                    demo = settings.demoMode,
                    resolving = session.resolvingScan,
                    error = session.scanError,
                    showNoDevice = session.showNoDevice,
                    onClose = { nav.popBackStack() },
                    onTrackReady = {
                        nav.navigate(Routes.Player) { launchSingleTop = true }
                    },
                )
            }
            composable(Routes.Player) {
                HiddenPlayerScreen(
                    viewModel = viewModel,
                    player = session.player,
                    error = session.playerError,
                    onClose = {
                        viewModel.leavePlayer()
                        nav.popBackStack(Routes.Home, inclusive = false)
                    },
                    onScanNext = {
                        viewModel.leavePlayer()
                        nav.navigate(Routes.Scanner) {
                            popUpTo(Routes.Home)
                            launchSingleTop = true
                        }
                    },
                    onDiagnostics = { diagnosticsOpen = true },
                    onReadFullRules = { viewModel.openDetailedRules(it) },
                )
            }
            composable(Routes.Settings) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { nav.popBackStack() },
                    onConnectSpotify = onConnectSpotify,
                    onGameMode = { nav.navigate(Routes.GameMode) },
                    onReadFullRules = { viewModel.openDetailedRules(it) },
                )
            }
        }

        if (session.scanError != null && nav.currentDestination?.route != Routes.Scanner) {
            ErrorDialog(error = session.scanError, onDismiss = viewModel::clearScanError)
        }
        if (diagnosticsOpen) {
            DiagnosticsDialog(onDismiss = { diagnosticsOpen = false })
        }
    }
}

@Composable
private fun DiagnosticsDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lines by com.nakarat.beta.spotify.PlaybackDiagnostics.lines.collectAsStateWithLifecycle()
    val text = lines.joinToString("\n").ifBlank { "No App Remote events yet." }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Diagnostics", fontFamily = Poppins) },
        text = {
            Text(
                text = text,
                fontFamily = Poppins,
                fontSize = 12.sp,
                color = SecondaryText,
                modifier = Modifier.verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Nakarat diagnostics", text))
            }) { Text("Copy") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun WelcomeScreen(
    language: AppLanguage,
    onLanguage: (AppLanguage) -> Unit,
    onContinue: () -> Unit,
) {
    val copy = LocalCopy.current
    var showPrivacy by remember { mutableStateOf(false) }
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(28.dp))
            NakaratLogo()
            Spacer(Modifier.height(14.dp))
            TaglinePill(copy.tagline)
            Spacer(Modifier.height(36.dp))
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(CardSurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp)),
            ) {
                SettingRow(copy.region, copy.turkey, copy.systemDefault) {}
                Box(Modifier.fillMaxWidth().height(1.dp).background(BorderSubtle))
                SettingRow(
                    copy.language,
                    if (language == AppLanguage.ENGLISH) copy.english else copy.turkish,
                    copy.systemDefault,
                ) {
                    onLanguage(
                        if (language == AppLanguage.TURKISH) AppLanguage.ENGLISH else AppLanguage.TURKISH,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            MutedBody(copy.checkRegionLanguage)
            Spacer(Modifier.weight(1f))
            PrimaryButton(copy.continueCta, onContinue, trailing = "→")
            Spacer(Modifier.height(16.dp))
            Text(
                text = copy.privacyPolicy,
                color = WarmAmber,
                fontFamily = Poppins,
                fontSize = 13.sp,
                modifier = Modifier.clickable { showPrivacy = true },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Text(copy.privacyPolicy, fontFamily = Poppins) },
            text = { Text(copy.privacyBody, fontFamily = Poppins, color = SecondaryText) },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text(copy.ok) } },
            containerColor = CardSurface,
        )
    }
}

@Composable
private fun SettingRow(label: String, value: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text(value, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
            Text(hint, color = SecondaryText, fontFamily = Poppins, fontSize = 12.sp)
        }
        Text("  ›", color = SecondaryText, fontSize = 20.sp)
    }
}

@Composable
private fun FirstTimeScreen(onRules: () -> Unit, onContinue: () -> Unit) {
    val copy = LocalCopy.current
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(18.dp))
            ScreenTitle(copy.firstTimeTitle)
            Spacer(Modifier.height(12.dp))
            MutedBody(copy.firstTimeBody)
            Spacer(Modifier.weight(1f))
            Box(contentAlignment = Alignment.Center) {
                ViewfinderCorners(size = 250.dp)
                VinylRecord(size = 168.dp) { QrFaceLabel() }
            }
            Spacer(Modifier.weight(1f))
            PrimaryButton(copy.readRules, onRules)
            Spacer(Modifier.height(12.dp))
            SecondaryButton(copy.continueCta, onContinue, trailing = "→")
        }
    }
}

@Composable
private fun RulesScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onReadFullRules: (android.content.Context) -> Unit,
) {
    val copy = LocalCopy.current
    val context = LocalContext.current
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(onBack) {
                    Text("‹", color = PrimaryText, fontSize = 28.sp)
                }
                ScreenTitle(copy.rulesTitle, Modifier.weight(1f))
                Spacer(Modifier.width(46.dp))
            }
            Spacer(Modifier.height(18.dp))
            MutedBody(copy.howtoLead)
            Spacer(Modifier.height(24.dp))
            RuleCard("1", copy.stepScanTitle, copy.stepScanBody)
            Spacer(Modifier.height(12.dp))
            RuleCard("2", copy.stepListenTitle, copy.stepListenBody)
            Spacer(Modifier.height(12.dp))
            RuleCard("3", copy.stepPlaceTitle, copy.stepPlaceBody)
            Spacer(Modifier.height(28.dp))
            SecondaryButton(
                copy.readFullRules,
                { onReadFullRules(context) },
                Modifier.testTag("rules-full"),
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(copy.continueCta, onContinue, trailing = "→")
        }
    }
}

@Composable
private fun RuleCard(step: String, title: String, body: String) {
    CardSurfaceBox(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(CircleShape).background(NakaratCrimson),
                contentAlignment = Alignment.Center,
            ) {
                Text(step, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text(body, color = SecondaryText, fontFamily = Poppins, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SpotifyConnectScreen(
    connected: Boolean,
    authInProgress: Boolean,
    authError: Boolean,
    authFailure: com.nakarat.beta.spotify.SpotifyAuthFailure,
    onConnect: () -> Unit,
    onInstallSpotify: () -> Unit,
    onDemo: () -> Unit,
    onContinueConnected: () -> Unit,
) {
    val copy = LocalCopy.current

    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            ScreenTitle(copy.chooseServiceTitle)
            Spacer(Modifier.height(12.dp))
            MutedBody(copy.chooseServiceBody)
            Spacer(Modifier.weight(1f))
            MusicNotesHero()
            Spacer(Modifier.weight(1f))
            SpotifyConnectButton(
                text = if (connected) copy.continueCta else copy.connectSpotify,
                enabled = !authInProgress,
                onClick = {
                    if (connected) {
                        onContinueConnected()
                    } else {
                        onConnect()
                    }
                },
            )
            Spacer(Modifier.height(12.dp))
            SecondaryButton(copy.noSubscription, onDemo)
            if (authError) {
                Spacer(Modifier.height(12.dp))
                Text(authMessage(copy, authFailure), color = NakaratCrimson, fontFamily = Poppins)
                if (authFailure == com.nakarat.beta.spotify.SpotifyAuthFailure.SPOTIFY_MISSING) {
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(copy.installSpotify, onInstallSpotify)
                }
            }
        }
    }
}

@Composable
private fun GameModeScreen(
    selected: GameMode,
    onSelect: (GameMode) -> Unit,
    onContinue: () -> Unit,
) {
    val copy = LocalCopy.current
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            ScreenTitle(copy.gameModeTitle)
            Spacer(Modifier.height(28.dp))
            ModeCard(
                title = copy.fullSongs,
                body = copy.fullSongsBody,
                extra = copy.fullSongsNeed,
                selected = selected == GameMode.FULL_SONGS,
                colorfulLead = true,
                highlightWindow = false,
                onClick = { onSelect(GameMode.FULL_SONGS) },
            )
            Spacer(Modifier.height(14.dp))
            ModeCard(
                title = copy.shortPreviews,
                body = copy.shortPreviewsBody,
                extra = null,
                selected = selected == GameMode.SHORT_PREVIEWS,
                colorfulLead = false,
                highlightWindow = true,
                onClick = { onSelect(GameMode.SHORT_PREVIEWS) },
            )
            Spacer(Modifier.weight(1f))
            PrimaryButton(copy.continueCta, onContinue)
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    body: String,
    extra: String?,
    selected: Boolean,
    colorfulLead: Boolean,
    highlightWindow: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(CardSurface)
            .then(
                if (selected) {
                    Modifier.border(
                        width = 1.6.dp,
                        brush = Brush.linearGradient(listOf(NakaratCrimson, WarmAmber)),
                        shape = shape,
                    )
                } else {
                    Modifier.border(1.dp, BorderSubtle, shape)
                },
            )
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(title, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                Spacer(Modifier.height(4.dp))
                Text(body, color = SecondaryText, fontFamily = Poppins, fontSize = 14.sp)
                if (extra != null) {
                    Text(extra, color = SpotifyGreen, fontFamily = Poppins, fontSize = 13.sp)
                }
            }
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .border(1.6.dp, if (selected) BosphorusTeal else SecondaryText.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Text("✓", color = BosphorusTeal, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        WaveformStrip(colorfulLead = colorfulLead, highlightWindow = highlightWindow)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeScreen(
    onPlay: () -> Unit,
    onRules: () -> Unit,
    onSettings: () -> Unit,
    onDiagnostics: () -> Unit,
    onReadFullRules: (android.content.Context) -> Unit,
) {
    val copy = LocalCopy.current
    val context = LocalContext.current
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(18.dp))
            NakaratLogo(compact = true)
            Spacer(Modifier.height(12.dp))
            TaglinePill(copy.tagline)
            Spacer(Modifier.weight(1f))
            BrandIcon(size = 240.dp)
            Spacer(Modifier.weight(1f))
            PrimaryButton(copy.playNow, onPlay)
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.dp, SecondaryText.copy(alpha = 0.7f), CircleShape)
                    .clickable { onReadFullRules(context) }
                    .testTag("home-rules-link"),
                contentAlignment = Alignment.Center,
            ) {
                Text("?", color = SecondaryText, fontFamily = Poppins, fontSize = 15.sp)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SecondaryButton(copy.rulesAndMore, onRules, Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                CircleIconButton(onSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = copy.settingsTitle, tint = PrimaryText)
                }
            }
            Text(
                text = "v${com.nakarat.beta.BuildConfig.VERSION_NAME} (build ${com.nakarat.beta.BuildConfig.VERSION_CODE})",
                color = SecondaryText,
                fontFamily = Poppins,
                fontSize = 11.sp,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 8.dp)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onDiagnostics,
                    ),
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    viewModel: NakaratViewModel,
    onBack: () -> Unit,
    onConnectSpotify: () -> Unit,
    onGameMode: () -> Unit,
    onReadFullRules: (android.content.Context) -> Unit,
) {
    val copy = LocalCopy.current
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val session by viewModel.session.collectAsStateWithLifecycle()

    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹",
                    color = PrimaryText,
                    fontSize = 28.sp,
                    modifier = Modifier.clickable(onClick = onBack).padding(end = 12.dp),
                )
                ScreenTitle(copy.settingsTitle, Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))
            CardSurfaceBox(Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        copy.spotifyStatus,
                        color = PrimaryText,
                        fontFamily = Poppins,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        if (settings.isSpotifyConnected) copy.connected else copy.disconnected,
                        color = SecondaryText,
                        fontFamily = Poppins,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (settings.isSpotifyConnected) {
                        SecondaryButton(copy.disconnect, onClick = { viewModel.disconnectSpotify() })
                    } else {
                        SpotifyConnectButton(
                            text = copy.connectSpotify,
                            onClick = onConnectSpotify,
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            CardSurfaceBox(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onGameMode),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        copy.gameModeTitle.replace("\n", " "),
                        color = PrimaryText,
                        fontFamily = Poppins,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text("›", color = SecondaryText, fontSize = 20.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            CardSurfaceBox(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        viewModel.setLanguage(
                            if (settings.language == AppLanguage.TURKISH) {
                                AppLanguage.ENGLISH
                            } else {
                                AppLanguage.TURKISH
                            },
                        )
                    },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(copy.language, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        if (settings.language == AppLanguage.TURKISH) copy.turkish else copy.english,
                        color = PrimaryText,
                        fontFamily = Poppins,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            CardSurfaceBox(
                Modifier
                    .fillMaxWidth()
                    .clickable { onReadFullRules(context) }
                    .testTag("settings-full-rules"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        copy.fullRules,
                        color = PrimaryText,
                        fontFamily = Poppins,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text("↗", color = SecondaryText, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            CardSurfaceBox(Modifier.fillMaxWidth()) {
                Column {
                    Text(copy.deviceTipTitle, color = PrimaryText, fontFamily = Poppins, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(copy.deviceTipBody, color = SecondaryText, fontFamily = Poppins, fontSize = 13.sp)
                }
            }
            if (session.authError) {
                Spacer(Modifier.height(12.dp))
                Text(authMessage(copy, session.authFailure), color = NakaratCrimson, fontFamily = Poppins)
                if (session.authFailure == com.nakarat.beta.spotify.SpotifyAuthFailure.SPOTIFY_MISSING) {
                    Spacer(Modifier.height(12.dp))
                    SecondaryButton(copy.installSpotify, onClick = { viewModel.openSpotifyStore() })
                }
            }
        }
    }
}

@Composable
fun ErrorDialog(error: ScanError?, onDismiss: () -> Unit) {
    if (error == null) return
    val copy = LocalCopy.current
    val message = when (error) {
        ScanError.UNREADABLE -> copy.unreadableQr
        ScanError.SHORT_URL_FAILED -> copy.shortUrlFailed
        ScanError.NO_DEVICE -> copy.noDeviceMessage
        ScanError.SPOTIFY_PREMIUM -> copy.premiumRequired
        ScanError.SPOTIFY_AUTH -> copy.authFailed
        ScanError.PLAYBACK_FAILED -> copy.playbackFailed
        ScanError.NEED_SPOTIFY -> copy.needSpotify
        ScanError.OFFLINE -> copy.offline
        ScanError.SPOTIFY_MISSING -> copy.spotifyMissing
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message, fontFamily = Poppins, color = PrimaryText) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(copy.ok) } },
        containerColor = CardSurface,
    )
}

private fun authMessage(
    copy: NakaratCopy,
    failure: com.nakarat.beta.spotify.SpotifyAuthFailure,
): String = when (failure) {
    com.nakarat.beta.spotify.SpotifyAuthFailure.NOT_ALLOWLISTED -> copy.notAllowlisted
    com.nakarat.beta.spotify.SpotifyAuthFailure.PREMIUM_REQUIRED -> copy.premiumRequired
    com.nakarat.beta.spotify.SpotifyAuthFailure.SPOTIFY_MISSING -> copy.spotifyMissing
    com.nakarat.beta.spotify.SpotifyAuthFailure.GENERIC -> copy.authFailed
}

