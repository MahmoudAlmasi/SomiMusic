package com.music.bitchord.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.music.bitchord.R
import com.music.bitchord.auth.AccessFailure
import com.music.bitchord.auth.AccessGateStatus
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.ic_logo
import com.music.bitchord.ui.player.MeshGradientBackground
import com.music.bitchord.ui.player.WelcomeMeshPalettes
import com.music.bitchord.ui.player.cyclingMeshPalette
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun AccessGateScreen(
    status: AccessGateStatus,
    onSubmit: (String, String) -> Unit,
) {
    BackHandler(enabled = true) {}

    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val isChecking = status is AccessGateStatus.Checking

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        MeshGradientBackground(
            palette = cyclingMeshPalette(WelcomeMeshPalettes),
            trackKey = "access-gate",
            continuous = true,
        )
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .padding(horizontal = 24.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(58.dp).clip(CircleShape),
                )
                Text(
                    text = stringResource(R.string.access_gate_brand),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )

                val title = when (val current = status) {
                    is AccessGateStatus.Denied -> when (current.failure) {
                        AccessFailure.SUBSCRIPTION_EXPIRED -> R.string.access_expired_title
                        AccessFailure.DISABLED,
                        AccessFailure.DEVICE_MISMATCH -> R.string.access_denied_title
                        else -> R.string.access_gate_title
                    }
                    else -> R.string.access_gate_title
                }
                Text(
                    text = stringResource(title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = when (val current = status) {
                        AccessGateStatus.Checking -> stringResource(R.string.access_checking)
                        AccessGateStatus.Locked -> stringResource(R.string.access_gate_description)
                        AccessGateStatus.Authorized -> stringResource(R.string.access_gate_description)
                        is AccessGateStatus.Denied -> stringResource(
                            when (current.failure) {
                                AccessFailure.INVALID_CREDENTIALS -> R.string.access_invalid_credentials
                                AccessFailure.SUBSCRIPTION_EXPIRED -> R.string.access_expired_message
                                AccessFailure.DISABLED -> R.string.access_disabled_message
                                AccessFailure.DEVICE_MISMATCH -> R.string.access_device_mismatch
                                AccessFailure.OFFLINE -> R.string.access_offline_message
                                AccessFailure.SERVICE -> R.string.access_service_error
                            },
                        )
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (isChecking) {
                    CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                } else {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.take(48) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.access_username)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it.take(256) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.access_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { if (username.isNotBlank() && password.isNotEmpty()) onSubmit(username, password) },
                        ),
                    )
                    Spacer(Modifier.size(2.dp))
                    Button(
                        onClick = { onSubmit(username, password) },
                        enabled = username.isNotBlank() && password.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.access_continue))
                    }
                }
            }
        }
    }
}
