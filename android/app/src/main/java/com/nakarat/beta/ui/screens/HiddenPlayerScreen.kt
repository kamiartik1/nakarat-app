package com.nakarat.beta.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nakarat.beta.NakaratViewModel
import com.nakarat.beta.PlayerUiState
import com.nakarat.beta.data.ScanError
import com.nakarat.beta.ui.LocalCopy
import com.nakarat.beta.ui.components.CircleIconButton
import com.nakarat.beta.ui.components.EqualizerBars
import com.nakarat.beta.ui.components.NakaratBackground
import com.nakarat.beta.ui.components.StatusPill
import com.nakarat.beta.ui.components.VinylRecord
import com.nakarat.beta.ui.theme.BorderSubtle
import com.nakarat.beta.ui.theme.NakaratCrimson
import com.nakarat.beta.ui.theme.Poppins
import com.nakarat.beta.ui.theme.PrimaryText
import com.nakarat.beta.ui.theme.SecondarySurface
import com.nakarat.beta.ui.theme.SecondaryText
import com.nakarat.beta.ui.theme.WarmAmber

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HiddenPlayerScreen(
    viewModel: NakaratViewModel,
    player: PlayerUiState,
    error: ScanError?,
    onClose: () -> Unit,
    onScanNext: () -> Unit,
    onDiagnostics: () -> Unit = {},
    onReadFullRules: (android.content.Context) -> Unit = {},
) {
    val copy = LocalCopy.current
    val context = LocalContext.current
    NakaratBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CircleIconButton(onClose) {
                    Icon(Icons.Filled.Close, contentDescription = copy.close, tint = PrimaryText)
                }
                Spacer(Modifier.width(10.dp))
                StatusPill(
                    text = if (player.isPlaying) copy.hiddenModePlaying else copy.hiddenModePaused,
                    active = player.isPlaying,
                )
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .border(1.dp, SecondaryText.copy(alpha = 0.55f), CircleShape)
                        .combinedClickable(
                            onClick = { onReadFullRules(context) },
                            onLongClick = onDiagnostics,
                        )
                        .testTag("player-rules"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("?", color = SecondaryText, fontFamily = Poppins, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.weight(1f))
            VinylRecord(
                modifier = Modifier.semantics {
                    contentDescription = if (player.isPlaying) "spinning" else "held"
                },
                size = 292.dp,
                spinning = player.isPlaying,
                goldRings = true,
            ) {
                Box(
                    Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(NakaratCrimson)
                        .clickable { viewModel.togglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (player.isPlaying) copy.hiddenModePaused else copy.hiddenModePlaying,
                        tint = PrimaryText,
                        modifier = Modifier.size(42.dp),
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            EqualizerBars(playing = player.isPlaying)
            Spacer(Modifier.height(12.dp))
            Text(copy.songHidden, color = SecondaryText, fontFamily = Poppins, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            val duration = player.durationMs.coerceAtLeast(1L)
            Slider(
                value = (player.progressMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f),
                onValueChange = {},
                enabled = false,
                colors = SliderDefaults.colors(
                    disabledThumbColor = WarmAmber,
                    disabledActiveTrackColor = NakaratCrimson,
                    disabledInactiveTrackColor = SecondaryText.copy(alpha = 0.25f),
                ),
            )
            Row(Modifier.fillMaxWidth()) {
                Text(formatMs(player.progressMs), color = SecondaryText, fontFamily = Poppins, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    if (player.durationMs > 0) formatMs(player.durationMs) else "--:--",
                    color = SecondaryText,
                    fontFamily = Poppins,
                    fontSize = 12.sp,
                )
            }
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    when (error) {
                        ScanError.UNREADABLE -> copy.unreadableQr
                        ScanError.SHORT_URL_FAILED -> copy.shortUrlFailed
                        ScanError.NO_DEVICE -> copy.noDeviceMessage
                        ScanError.SPOTIFY_PREMIUM -> copy.premiumRequired
                        ScanError.SPOTIFY_AUTH -> copy.authFailed
                        ScanError.PLAYBACK_FAILED -> copy.playbackFailed
                        ScanError.NEED_SPOTIFY -> copy.needSpotify
                        ScanError.OFFLINE -> copy.offline
                        ScanError.SPOTIFY_MISSING -> copy.spotifyMissing
                    },
                    color = PrimaryText,
                    fontFamily = Poppins,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(NakaratCrimson.copy(alpha = 0.12f))
                        .border(1.dp, NakaratCrimson.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(12.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(50))
                    .background(SecondarySurface)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(50))
                    .clickable(onClick = onScanNext),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(22.dp))
                Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, tint = PrimaryText)
                Spacer(Modifier.weight(1f))
                Text(
                    copy.scanNextCard,
                    color = PrimaryText,
                    fontFamily = Poppins,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(28.dp))
            }
        }
    }
}

private fun formatMs(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}
