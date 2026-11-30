package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.PagetalkPrimaryButton
import com.example.ui.theme.LocalPagetalkColors

@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit
) {
    val colors = LocalPagetalkColors.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 20.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        val minContentHeight = maxHeight
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(min = minContentHeight)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.card,
                    modifier = Modifier
                        .size(92.dp)
                        .semantics { contentDescription = "Pagetalk" }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        PagetalkEmblem(
                            pageColor = colors.mainText,
                            waveColor = colors.accent,
                            modifier = Modifier.size(54.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                Text(
                    text = stringResource(R.string.welcome_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = colors.mainText,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.welcome_line),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.softText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            }

            PagetalkPrimaryButton(
                text = stringResource(R.string.main_button_get_started),
                onClick = onGetStarted,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                testTag = "welcome_get_started_button"
            )
        }
    }
}

@Composable
private fun PagetalkEmblem(
    pageColor: androidx.compose.ui.graphics.Color,
    waveColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.065f
        val left = size.width * 0.10f
        val top = size.height * 0.16f
        val pageWidth = size.width * 0.44f
        val pageHeight = size.height * 0.68f

        drawRoundRect(
            color = pageColor,
            topLeft = Offset(left, top),
            size = Size(pageWidth, pageHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(strokeWidth * 1.4f),
            style = Stroke(width = strokeWidth)
        )

        val lineStartX = left + pageWidth * 0.24f
        val lineEndX = left + pageWidth * 0.76f
        listOf(0.35f, 0.52f, 0.69f).forEach { frac ->
            val y = top + pageHeight * frac
            drawLine(
                color = pageColor.copy(alpha = 0.75f),
                start = Offset(lineStartX, y),
                end = Offset(lineEndX, y),
                strokeWidth = strokeWidth * 0.85f,
                cap = StrokeCap.Round
            )
        }

        val center = Offset(size.width * 0.56f, size.height * 0.50f)
        listOf(0.16f, 0.27f, 0.38f).forEachIndexed { idx, radiusFrac ->
            val r = size.minDimension * radiusFrac
            drawArc(
                color = waveColor.copy(alpha = 1f - idx * 0.16f),
                startAngle = -42f,
                sweepAngle = 84f,
                useCenter = false,
                topLeft = Offset(center.x - r, center.y - r),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
    }
}
