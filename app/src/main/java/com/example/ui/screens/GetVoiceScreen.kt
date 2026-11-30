package com.example.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.PagetalkPrimaryButton
import com.example.ui.components.PagetalkSecondaryButton
import com.example.ui.theme.LocalPagetalkColors

@Composable
fun GetVoiceScreen(
    onInstallVoice: () -> Unit,
    onCheckAgain: () -> Unit,
    onContinueAnyway: () -> Unit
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
                    shape = CircleShape,
                    color = colors.card,
                    modifier = Modifier.size(80.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.RecordVoiceOver,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = stringResource(R.string.get_voice_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.mainText,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.get_voice_text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.softText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                PagetalkPrimaryButton(
                    text = stringResource(R.string.get_voice_button),
                    onClick = onInstallVoice,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "install_voice_button"
                )
                Spacer(modifier = Modifier.height(12.dp))
                PagetalkSecondaryButton(
                    text = "Check again",
                    onClick = onCheckAgain,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "check_voice_again_button"
                )
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = onContinueAnyway,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("continue_without_voice_button")
                ) {
                    Text(
                        text = "Continue without voice",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.softText
                    )
                }
            }
        }
    }
}
