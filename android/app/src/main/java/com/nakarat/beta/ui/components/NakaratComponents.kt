package com.nakarat.beta.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nakarat.beta.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nakarat.beta.ui.theme.BosphorusTeal
import com.nakarat.beta.ui.theme.BorderSubtle
import com.nakarat.beta.ui.theme.Canvas as CanvasColor
import com.nakarat.beta.ui.theme.CardSurface
import com.nakarat.beta.ui.theme.GlowAmber
import com.nakarat.beta.ui.theme.GlowCrimson
import com.nakarat.beta.ui.theme.NakaratCrimson
import com.nakarat.beta.ui.theme.Poppins
import com.nakarat.beta.ui.theme.PrimaryText
import com.nakarat.beta.ui.theme.SecondarySurface
import com.nakarat.beta.ui.theme.SecondaryText
import com.nakarat.beta.ui.theme.SpotifyGreen
import com.nakarat.beta.ui.theme.VinylBlack
import com.nakarat.beta.ui.theme.WarmAmber

@Composable
fun NakaratBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasColor),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x88E63956), Color.Transparent),
                    center = Offset(size.width * 0.22f, size.height * 0.18f),
                    radius = size.minDimension * 0.78f,
                ),
                radius = size.minDimension * 0.78f,
                center = Offset(size.width * 0.22f, size.height * 0.18f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlowAmber, Color.Transparent),
                    center = Offset(size.width * 0.86f, size.height * 0.58f),
                    radius = size.minDimension * 0.72f,
                ),
                radius = size.minDimension * 0.72f,
                center = Offset(size.width * 0.86f, size.height * 0.58f),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(GlowCrimson.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(size.width * 0.5f, size.height * 0.92f),
                    radius = size.minDimension * 0.55f,
                ),
                radius = size.minDimension * 0.55f,
                center = Offset(size.width * 0.5f, size.height * 0.92f),
            )
        }
        content()
    }
}

@Composable
fun NakaratLogo(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Image(
        painter = painterResource(R.drawable.logo_lockup_stacked_dark),
        contentDescription = "NAKARAT",
        modifier = modifier.width(if (compact) 156.dp else 196.dp),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun BrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
) {
    Image(
        painter = painterResource(R.drawable.logo_icon_dark),
        contentDescription = "NAKARAT",
        modifier = modifier.size(size),
        contentScale = ContentScale.Fit,
    )
}

@Composable
fun TaglinePill(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, WarmAmber.copy(alpha = 0.7f), RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            color = WarmAmber,
            fontFamily = Poppins,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 1.5.sp,
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) NakaratCrimson else NakaratCrimson.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = PrimaryText,
            fontFamily = Poppins,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            letterSpacing = 1.1.sp,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = PrimaryText,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(50))
            .background(SecondarySurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = PrimaryText,
            fontFamily = Poppins,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            letterSpacing = 0.8.sp,
        )
        if (trailing != null) {
            Text(
                text = trailing,
                color = PrimaryText,
                fontSize = 20.sp,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
fun SpotifyConnectButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) SpotifyGreen else SpotifyGreen.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        SpotifyMark(Modifier.size(22.dp), dark = true)
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            color = Color(0xFF0B0B0B),
            fontFamily = Poppins,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            letterSpacing = 0.6.sp,
        )
    }
}

@Composable
fun VinylRecord(
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
    spinning: Boolean = false,
    goldRings: Boolean = false,
    label: @Composable BoxScope.() -> Unit,
) {
    var heldAngle by remember { mutableFloatStateOf(0f) }
    var rotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (!spinning) {
            heldAngle = rotation
            return@LaunchedEffect
        }
        val started = android.os.SystemClock.elapsedRealtime()
        val base = heldAngle
        while (true) {
            withFrameNanos { }
            rotation = com.nakarat.beta.player.VinylSpin.angle(
                base = base,
                spinning = true,
                elapsedMs = android.os.SystemClock.elapsedRealtime() - started,
            )
        }
    }
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .rotate(rotation),
        ) {
            val radius = this.size.minDimension / 2f
            drawCircle(VinylBlack, radius)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF2A2438), Color(0xFF100E16), Color(0xFF1A1624)),
                ),
                radius = radius,
            )
            val grooveCount = 42
            for (i in 1..grooveCount) {
                val r = radius * (0.34f + i * 0.0152f)
                drawCircle(
                    color = Color.White.copy(alpha = if (i % 3 == 0) 0.045f else 0.08f),
                    radius = r,
                    style = Stroke(width = 1.15f),
                )
            }
            if (goldRings) {
                drawCircle(
                    color = WarmAmber.copy(alpha = 0.55f),
                    radius = radius * 0.98f,
                    style = Stroke(width = 3.2f),
                )
                drawCircle(
                    color = WarmAmber.copy(alpha = 0.35f),
                    radius = radius * 0.46f,
                    style = Stroke(width = 2.4f),
                )
            }
            drawRoundRect(
                color = WarmAmber.copy(alpha = 0.92f),
                topLeft = Offset(this.size.width / 2f - 4f, radius * 0.08f),
                size = Size(8f, 20f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
            )
        }
        Box(
            modifier = Modifier
                .size(size * 0.36f)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(NakaratCrimson, Color(0xFFFF6A4A), WarmAmber),
                    ),
                ),
            contentAlignment = Alignment.Center,
            content = label,
        )
    }
}

@Composable
fun QrFaceLabel() {
    Canvas(Modifier.fillMaxSize().padding(18.dp)) {
        val eyeR = size.minDimension * 0.13f
        val left = Offset(size.width * 0.32f, size.height * 0.34f)
        val right = Offset(size.width * 0.68f, size.height * 0.34f)
        drawCircle(WarmAmber, eyeR, left, style = Stroke(width = 4.5f))
        drawCircle(WarmAmber, eyeR * 0.38f, left)
        drawCircle(WarmAmber, eyeR, right, style = Stroke(width = 4.5f))
        drawCircle(WarmAmber, eyeR * 0.38f, right)
        val y = size.height * 0.62f
        drawLine(PrimaryText, Offset(size.width * 0.22f, y), Offset(size.width * 0.40f, y), 5f, StrokeCap.Round)
        drawLine(PrimaryText, Offset(size.width * 0.46f, y), Offset(size.width * 0.58f, y), 5f, StrokeCap.Round)
        drawLine(PrimaryText, Offset(size.width * 0.64f, y), Offset(size.width * 0.80f, y), 5f, StrokeCap.Round)
        drawLine(PrimaryText.copy(alpha = 0.8f), Offset(size.width * 0.30f, y + 12f), Offset(size.width * 0.70f, y + 12f), 4f, StrokeCap.Round)
    }
}

@Composable
fun ViewfinderCorners(
    modifier: Modifier = Modifier,
    size: Dp = 250.dp,
) {
    Canvas(modifier.size(size)) {
        val stroke = 7.dp.toPx()
        val arm = 38.dp.toPx()
        fun corner(x: Float, y: Float, dx: Float, dy: Float, color: Color) {
            drawLine(color, Offset(x, y), Offset(x + dx * arm, y), stroke, StrokeCap.Round)
            drawLine(color, Offset(x, y), Offset(x, y + dy * arm), stroke, StrokeCap.Round)
        }
        corner(0f, 0f, 1f, 1f, NakaratCrimson)
        corner(this.size.width, 0f, -1f, 1f, Color(0xFFFF7A45))
        corner(0f, this.size.height, 1f, -1f, Color(0xFFFF7A45))
        corner(this.size.width, this.size.height, -1f, -1f, WarmAmber)
    }
}

@Composable
fun StatusPill(
    text: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(SecondarySurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) BosphorusTeal else SecondaryText),
        )
        Text(
            text = text,
            color = PrimaryText,
            fontFamily = Poppins,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
        )
    }
}

@Composable
fun CircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(SecondarySurface)
            .border(1.dp, BorderSubtle, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun CardSurfaceBox(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .background(CardSurface)
            .border(1.dp, BorderSubtle, RoundedCornerShape(22.dp))
            .padding(18.dp),
    ) {
        content()
    }
}

@Composable
fun EqualizerBars(
    playing: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 11,
) {
    val transition = rememberInfiniteTransition(label = "eq")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
        label = "eqPhase",
    )
    Row(
        modifier = modifier.height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(barCount) { index ->
            val base = 10f + ((index * 7) % 18)
            val height = if (playing) base + phase * (10 + index % 5) else 8f + (index % 3) * 2
            Box(
                Modifier
                    .width(5.dp)
                    .height(height.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.verticalGradient(listOf(NakaratCrimson, WarmAmber)),
                    ),
            )
        }
    }
}

@Composable
fun WaveformStrip(
    colorfulLead: Boolean,
    highlightWindow: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxWidth().height(42.dp)) {
        val bars = 42
        val gap = 3.2f
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceAtLeast(2f)
        for (i in 0 until bars) {
            val h = size.height * (0.28f + ((i * 17) % 13) / 18f)
            val x = i * (barWidth + gap)
            val y = (size.height - h) / 2f
            val color = when {
                colorfulLead && i < 12 -> if (i < 6) NakaratCrimson else WarmAmber
                else -> Color(0xFF3A3548)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(barWidth, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth, barWidth),
            )
        }
        if (highlightWindow) {
            val left = size.width * 0.34f
            val width = size.width * 0.32f
            drawRoundRect(
                color = WarmAmber,
                topLeft = Offset(left, 2f),
                size = Size(width, size.height - 4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                style = Stroke(width = 3f),
            )
        }
    }
}

@Composable
fun SpotifyMark(modifier: Modifier = Modifier, dark: Boolean = false) {
    Canvas(modifier) {
        val color = if (dark) Color(0xFF0B0B0B) else SpotifyGreen
        drawCircle(if (dark) Color.Transparent else Color(0xFF102018), radius = size.minDimension / 2f)
        if (!dark) {
            drawCircle(Color(0xFF0E1A14), radius = size.minDimension / 2f)
            drawCircle(SpotifyGreen, radius = size.minDimension / 2f, style = Stroke(width = 5f))
        }
        val stroke = if (dark) 2.4f else 5.5f
        val cx = size.width / 2f
        val cy = size.height / 2f
        for (i in 0..2) {
            val r = size.minDimension * (0.18f + i * 0.12f)
            drawArc(
                color = if (dark) color else BosphorusTeal,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(cx - r, cy - r + i * 1.5f),
                size = Size(r * 2, r * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}

@Composable
fun MusicNotesHero(modifier: Modifier = Modifier) {
    Box(modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Text("♫", color = NakaratCrimson, fontSize = 54.sp, modifier = Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 8.dp))
        Text("♪", color = WarmAmber, fontSize = 42.sp, modifier = Modifier.align(Alignment.TopEnd).padding(end = 28.dp, top = 18.dp))
        Text("♪", color = WarmAmber, fontSize = 28.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp, top = 28.dp))
        Box(
            Modifier
                .size(92.dp)
                .align(Alignment.Center)
                .padding(top = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            SpotifyMark(Modifier.size(92.dp), dark = false)
        }
        Box(
            Modifier
                .size(78.dp)
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp, top = 36.dp)
                .clip(RoundedCornerShape(18.dp))
                .border(2.dp, NakaratCrimson, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("♪", color = WarmAmber, fontSize = 30.sp)
        }
    }
}

@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        color = PrimaryText,
        fontFamily = Poppins,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        textAlign = TextAlign.Center,
    )
}

@Composable
fun MutedBody(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.fillMaxWidth(),
        color = SecondaryText,
        fontFamily = Poppins,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        textAlign = TextAlign.Center,
    )
}
