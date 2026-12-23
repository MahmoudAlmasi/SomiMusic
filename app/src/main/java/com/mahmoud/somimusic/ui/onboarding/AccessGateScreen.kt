package com.mahmoud.somimusic.ui.onboarding

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mahmoud.somimusic.R
import com.mahmoud.somimusic.auth.AccessFailure
import com.mahmoud.somimusic.auth.AccessGateStatus
import com.mahmoud.somimusic.sharedui.resources.Res
import com.mahmoud.somimusic.sharedui.resources.ic_logo
import com.mahmoud.somimusic.ui.player.MeshGradientBackground
import com.mahmoud.somimusic.ui.player.WelcomeMeshPalettes
import com.mahmoud.somimusic.ui.player.cyclingMeshPalette
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/**
 * The sign-in SomiMusic opens with, and the only thing drawn until it is passed.
 *
 * The caller shows this *instead of* the app, not over it: nothing behind it can
 * be tapped or read out by a screen reader, because nothing is there.
 */
@Composable
internal fun AccessGateScreen(
    status: AccessGateStatus,
    onSubmit: (username: String, password: String) -> Unit,
    /** Asks about the saved account again, for somebody whose network failed at launch. */
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Until something is sent from here, Checking is a launch looking up the
    // saved account, and there is no form to keep on screen behind it.
    var submitted by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val submit = {
        if (username.isNotBlank() && password.isNotEmpty()) {
            focusManager.clearFocus()
            submitted = true
            onSubmit(username, password)
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color.Black)
            // A tap on the backdrop puts the keyboard away.
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
    ) {
        MeshGradientBackground(
            palette = cyclingMeshPalette(WelcomeMeshPalettes),
            trackKey = "access-gate",
            continuous = true,
        )
        if (status is AccessGateStatus.Checking && !submitted) {
            LaunchCheck(Modifier.align(Alignment.Center))
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SignInCard(
                    status = status,
                    username = username,
                    onUsernameChange = { username = it.take(USERNAME_LIMIT) },
                    password = password,
                    onPasswordChange = { password = it.take(PASSWORD_LIMIT) },
                    onSubmit = submit,
                    onRetry = onRetry.takeUnless { submitted },
                )
            }
        }
    }
}

/** A launch still looking up the saved account. Mostly over before the wheel would show. */
@Composable
private fun LaunchCheck(modifier: Modifier = Modifier) {
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(500)
        slow = true
    }
    if (!slow) return
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        BrandPortrait(72.dp)
        CircularProgressIndicator(color = Color.White)
        Text(
            text = stringResource(R.string.access_checking),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

@Composable
private fun SignInCard(
    status: AccessGateStatus,
    username: String,
    onUsernameChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onRetry: (() -> Unit)?,
) {
    var passwordShown by remember { mutableStateOf(false) }
    val checking = status is AccessGateStatus.Checking
    val failure = (status as? AccessGateStatus.Denied)?.failure

    Surface(
        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        // Said outright: Material only knows the text colour for a surface that
        // is exactly the theme's, and leaves the title black on this one.
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 8.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BrandPortrait(58.dp)
            Text(
                text = stringResource(failure?.titleRes() ?: R.string.access_gate_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(failure?.messageRes() ?: R.string.access_gate_description),
                style = MaterialTheme.typography.bodyMedium,
                color = if (failure == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.error
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )

            OutlinedTextField(
                value = username,
                onValueChange = onUsernameChange,
                enabled = !checking,
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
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
                onValueChange = onPasswordChange,
                enabled = !checking,
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
                label = { Text(stringResource(R.string.access_password)) },
                singleLine = true,
                visualTransformation = if (passwordShown) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(onClick = { passwordShown = !passwordShown }) {
                        Icon(
                            if (passwordShown) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(
                                if (passwordShown) R.string.access_hide_password else R.string.access_show_password,
                            ),
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            )
            Button(
                onClick = onSubmit,
                enabled = !checking && username.isNotBlank() && password.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (checking) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.access_continue))
                }
            }
            if (onRetry != null && failure.isWorthRetrying()) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.access_try_again)) }
            }
        }
    }
}

@Composable
private fun BrandPortrait(size: Dp) {
    Image(
        painter = painterResource(Res.drawable.ic_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape),
    )
}

@StringRes
private fun AccessFailure.titleRes(): Int = when (this) {
    AccessFailure.SUBSCRIPTION_EXPIRED -> R.string.access_expired_title
    AccessFailure.DISABLED, AccessFailure.DEVICE_MISMATCH -> R.string.access_denied_title
    else -> R.string.access_gate_title
}

@StringRes
private fun AccessFailure.messageRes(): Int = when (this) {
    AccessFailure.INVALID_CREDENTIALS -> R.string.access_invalid_credentials
    AccessFailure.SUBSCRIPTION_EXPIRED -> R.string.access_expired_message
    AccessFailure.DISABLED -> R.string.access_disabled_message
    AccessFailure.DEVICE_MISMATCH -> R.string.access_device_mismatch
    AccessFailure.RATE_LIMITED -> R.string.access_rate_limited
    AccessFailure.OFFLINE -> R.string.access_offline_message
    AccessFailure.SERVICE -> R.string.access_service_error
}

/** Whether asking again could end differently, with the account being what it is. */
private fun AccessFailure?.isWorthRetrying(): Boolean =
    this == AccessFailure.OFFLINE || this == AccessFailure.SERVICE || this == AccessFailure.RATE_LIMITED

/** The longest name and password the access service accepts. */
private const val USERNAME_LIMIT = 48
private const val PASSWORD_LIMIT = 256
