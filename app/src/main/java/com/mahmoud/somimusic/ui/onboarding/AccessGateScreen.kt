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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.mahmoud.somimusic.ui.icons.AppIcons
import com.mahmoud.somimusic.ui.player.MeshGradientBackground
import com.mahmoud.somimusic.ui.player.WelcomeMeshPalettes
import com.mahmoud.somimusic.ui.player.cyclingMeshPalette
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource
import com.mahmoud.somimusic.ui.theme.SomiMusicTheme
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints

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

    // Night, whichever theme the app is in: this is the door, not a page.
    SomiMusicTheme(darkTheme = true) {
        BoxWithConstraints(
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                // A tap on the backdrop puts the keyboard away.
                .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } },
        ) {
            NightLight(Modifier.fillMaxWidth().height(maxHeight * 0.62f))
            if (status is AccessGateStatus.Checking && !submitted) {
                LaunchCheck(Modifier.align(Alignment.Center))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        // As tall as the screen at least, so that the form stands in its middle.
                        .heightIn(min = maxHeight - 96.dp)
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SignInForm(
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
}

/** The app's own colours, moving, and gone into the dark where the form begins. */
@Composable
private fun NightLight(modifier: Modifier) {
    Box(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(0f to Color.Black, 0.35f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        MeshGradientBackground(
            palette = cyclingMeshPalette(WelcomeMeshPalettes),
            trackKey = "access-gate",
            continuous = true,
        )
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
        BrandPortrait(96.dp)
        CircularProgressIndicator()
        Text(
            text = stringResource(R.string.access_checking),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SignInForm(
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

    Column(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BrandPortrait(128.dp)
        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(failure?.titleRes() ?: R.string.app_name),
            style = if (failure?.titleRes() == null) {
                MaterialTheme.typography.displayLarge
            } else {
                MaterialTheme.typography.headlineSmall
            },
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(failure?.messageRes() ?: R.string.access_gate_description),
            style = MaterialTheme.typography.bodyLarge,
            color = if (failure == null) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.error
            },
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 8.dp, bottom = 28.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        GateField(
            value = username,
            onValueChange = onUsernameChange,
            hint = stringResource(R.string.access_username),
            enabled = !checking,
            type = ContentType.Username,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(12.dp))
        GateField(
            value = password,
            onValueChange = onPasswordChange,
            hint = stringResource(R.string.access_password),
            enabled = !checking,
            type = ContentType.Password,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            hidden = !passwordShown,
            trailingIcon = {
                IconButton(onClick = { passwordShown = !passwordShown }) {
                    Icon(
                        if (passwordShown) AppIcons.VisibilityOff else AppIcons.Visibility,
                        contentDescription = stringResource(
                            if (passwordShown) R.string.access_hide_password else R.string.access_show_password,
                        ),
                    )
                }
            },
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onSubmit,
            enabled = !checking && username.isNotBlank() && password.isNotEmpty(),
            shape = FieldShape,
            modifier = Modifier.fillMaxWidth().height(54.dp),
        ) {
            if (checking) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    strokeWidth = 2.dp,
                )
            } else {
                Text(stringResource(R.string.access_continue), style = MaterialTheme.typography.titleMedium)
            }
        }
        if (onRetry != null && failure.isWorthRetrying()) {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.access_try_again)) }
        }
    }
}

@Composable
private fun GateField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    enabled: Boolean,
    type: ContentType,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    hidden: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().semantics { contentType = type },
        label = { Text(hint) },
        singleLine = true,
        shape = FieldShape,
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}

private val FieldShape = RoundedCornerShape(16.dp)

@Composable
private fun BrandPortrait(size: Dp) {
    Image(
        painter = painterResource(Res.drawable.ic_logo),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size).clip(CircleShape),
    )
}

/** What stands in place of the app's name when it is about more than a wrong key. */
private fun AccessFailure.titleRes(): Int? = when (this) {
    AccessFailure.SUBSCRIPTION_EXPIRED -> R.string.access_expired_title
    AccessFailure.DISABLED, AccessFailure.DEVICE_MISMATCH -> R.string.access_denied_title
    else -> null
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
