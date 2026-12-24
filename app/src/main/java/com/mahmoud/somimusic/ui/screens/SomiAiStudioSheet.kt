package com.mahmoud.somimusic.ui.screens

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mahmoud.somimusic.ai.AiException
import com.mahmoud.somimusic.ai.AiFailure
import com.mahmoud.somimusic.ai.AiProvider
import com.mahmoud.somimusic.ai.AiTrackRecommendation
import com.mahmoud.somimusic.ai.SomiAiClient
import com.mahmoud.somimusic.ai.SomiAiSettings
import com.mahmoud.somimusic.ai.SomiAiSettingsStore
import com.mahmoud.somimusic.ai.SomiAiSoundTuner
import com.mahmoud.somimusic.ai.SomiTasteStore
import com.mahmoud.somimusic.R
import com.mahmoud.somimusic.audio.AudioOutputRoute
import com.mahmoud.somimusic.audio.DspState
import com.mahmoud.somimusic.audio.SomiAudioBridge
import com.mahmoud.somimusic.audio.SomiAudioPresets
import com.mahmoud.somimusic.audio.SomiSoundProfile
import com.mahmoud.somimusic.data.YtMusicRepository
import com.mahmoud.somimusic.data.model.SearchFilter
import com.mahmoud.somimusic.data.model.SearchResult
import com.mahmoud.somimusic.data.model.Song
import com.mahmoud.somimusic.playback.loadAutoplayTracks
import com.mahmoud.somimusic.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.mahmoud.somimusic.ui.icons.SomiMark
import com.mahmoud.somimusic.ui.components.SomiSwitch
import com.mahmoud.somimusic.data.model.ROW_ART_PX
import com.mahmoud.somimusic.ui.components.PlayLensButton
import com.mahmoud.somimusic.ui.components.PillSegmentedControl
import com.mahmoud.somimusic.ui.theme.SheetBarIcons
import com.mahmoud.somimusic.data.model.artworkAt
import coil3.compose.AsyncImage
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SomiAiStudioSheet(
    currentSong: Song?,
    tasteStore: SomiTasteStore,
    autoAiDjEnabled: Boolean,
    onToggleAutoAiDj: () -> Unit,
    onPlaySongs: (List<Song>) -> Unit,
    onAddSongsToQueue: (List<Song>) -> Unit,
    onNotice: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember(context) { SomiAiSettingsStore(context) }
    val aiClient = remember(tasteStore) { SomiAiClient(tasteStore) }
    val soundTuner = remember { SomiAiSoundTuner() }
    val languageCode = context.resources.configuration.locales[0]?.language
        ?.takeIf { it == "de" } ?: "en"

    LaunchedEffect(context) { withContext(Dispatchers.IO) { SomiAudioBridge.init(context) } }
    val activeProfile by SomiAudioBridge.profile.collectAsStateWithLifecycle()
    val dspState by SomiAudioBridge.state.collectAsStateWithLifecycle()
    val outputRoute = rememberOutputRoute()

    var selectedTab by remember { mutableIntStateOf(0) }

    // AI DJ states
    var promptText by remember { mutableStateOf("") }
    var djLoading by remember { mutableStateOf(false) }
    var djError by remember { mutableStateOf<String?>(null) }
    var djMoodSummary by remember { mutableStateOf<String?>(null) }
    var matchedSongs by remember { mutableStateOf<List<Pair<AiTrackRecommendation, Song>>>(emptyList()) }

    // Sound Tuner states
    var soundGoal by remember { mutableStateOf("") }
    var tuningLoading by remember { mutableStateOf(false) }
    var tuningError by remember { mutableStateOf<String?>(null) }

    // Settings: what is saved, and what the form holds until Save is pressed.
    // Only the saved half decides whether the cloud is used.
    var settings by remember { mutableStateOf(SomiAiSettings()) }
    var selectedProvider by remember { mutableStateOf(settings.provider) }
    var apiKeyInput by remember { mutableStateOf("") }
    var customModelInput by remember { mutableStateOf("") }
    val editProvider: (AiProvider) -> Unit = { provider ->
        selectedProvider = provider
        apiKeyInput = settings.keyFor(provider)
        customModelInput = settings.modelFor(provider)
    }
    LaunchedEffect(settingsStore) {
        settings = settingsStore.load()
        editProvider(settings.provider)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val localNote = stringResource(R.string.studio_local_note)
    val promptNeedsKey = stringResource(R.string.studio_prompt_needs_key)
    val startPlaybackMessage = stringResource(R.string.studio_start_playback)
    val noMatchesMessage = stringResource(R.string.studio_no_matches)
    val loadErrorMessage = stringResource(R.string.couldnt_load_tracks)

    fun runAiDj(customPrompt: String?) {
        scope.launch {
            // The radio grows out of a track; the cloud can start from a wish alone.
            if (currentSong == null && (!settings.hasKey || customPrompt.isNullOrBlank())) {
                djError = startPlaybackMessage
                return@launch
            }
            djLoading = true
            djError = null
            if (currentSong != null && !settings.hasKey) {
                val localQueue = loadAutoplayTracks(
                    existing = listOf(currentSong),
                    seedSong = currentSong,
                    limit = 14,
                    tasteStore = tasteStore,
                )
                localQueue.fold(
                    onSuccess = { songs ->
                        matchedSongs = songs.map { song ->
                            AiTrackRecommendation(
                                title = song.title,
                                artist = song.artist,
                                reason = "",
                            ) to song
                        }
                        djMoodSummary = null
                        if (songs.isEmpty()) djError = noMatchesMessage
                        if (!customPrompt.isNullOrBlank()) djError = promptNeedsKey
                    },
                    onFailure = { djError = loadErrorMessage },
                )
            } else {
                val result = aiClient.generateRecommendations(
                    settings = settings,
                    userPrompt = customPrompt?.takeIf { it.isNotBlank() },
                    seedTrack = currentSong?.let { "${it.artist} - ${it.title}" },
                    count = 14,
                    languageCode = languageCode,
                )
                result.fold(
                    onSuccess = { response ->
                        djMoodSummary = response.moodSummary
                        val resolved = withContext(Dispatchers.IO) {
                            coroutineScope {
                                response.tracks.map { rec ->
                                    async {
                                        val query = "${rec.artist} ${rec.title}"
                                        val hit = YtMusicRepository.search(query, SearchFilter.SONGS)
                                            .getOrNull()
                                            ?.filterIsInstance<SearchResult.Track>()
                                            ?.firstOrNull()
                                            ?.song
                                        hit?.let { rec to it }
                                    }
                                }.awaitAll().filterNotNull().distinctBy { it.second.videoId }
                            }
                        }
                        matchedSongs = resolved
                        if (resolved.isEmpty()) djError = noMatchesMessage
                    },
                    onFailure = { djError = context.getString(it.aiMessageRes()) },
                )
            }
            djLoading = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        SheetBarIcons()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    SomiMark,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.studio_title), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = currentSong?.let { "${it.title}, ${it.artist}" }
                            ?: stringResource(R.string.studio_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (currentSong == null) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        AppIcons.Close,
                        contentDescription = stringResource(R.string.studio_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PillSegmentedControl(
                options = listOf(
                    stringResource(R.string.studio_tab_dj),
                    stringResource(R.string.studio_tab_hires),
                    stringResource(R.string.studio_tab_settings),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(horizontal = GROUP_INSET),
            )
            when (selectedTab) {
                0 -> DjTab(
                    autoDj = autoAiDjEnabled,
                    onToggleAutoDj = onToggleAutoAiDj,
                    prompt = promptText,
                    onPromptChange = { promptText = it },
                    note = localNote.takeUnless { settings.hasKey },
                    loading = djLoading,
                    onBuild = { runAiDj(promptText) },
                    error = djError,
                    summary = djMoodSummary,
                    found = matchedSongs,
                    onPlay = onPlaySongs,
                    onQueue = onAddSongsToQueue,
                )
                1 -> SoundTab(
                    route = outputRoute,
                    dsp = dspState,
                    active = activeProfile,
                    onProfile = { preset, title ->
                        SomiAudioBridge.applyProfile(context, preset)
                        onNotice(context.getString(R.string.studio_profile_applied, title))
                    },
                    goal = soundGoal,
                    onGoalChange = { soundGoal = it },
                    loading = tuningLoading,
                    error = tuningError,
                    onTune = {
                        val song = currentSong
                        if (song == null) {
                            tuningError = context.getString(R.string.studio_play_track_first)
                        } else {
                            scope.launch {
                                tuningLoading = true
                                tuningError = null
                                soundTuner.tuneForTrack(
                                    settings = settings,
                                    trackTitle = song.title,
                                    artist = song.artist,
                                    outputRoute = outputRoute,
                                    goal = soundGoal.ifBlank { context.getString(R.string.studio_tune_default_goal) },
                                    languageCode = languageCode,
                                ).fold(
                                    onSuccess = { profile ->
                                        SomiAudioBridge.applyProfile(context, profile)
                                        onNotice(context.getString(R.string.studio_tuning_applied, profile.name))
                                    },
                                    onFailure = { tuningError = context.getString(it.aiMessageRes()) },
                                )
                                tuningLoading = false
                            }
                        }
                    },
                )
                else -> CloudTab(
                    provider = selectedProvider,
                    onProvider = editProvider,
                    key = apiKeyInput,
                    onKeyChange = { apiKeyInput = it },
                    model = customModelInput,
                    onModelChange = { customModelInput = it },
                    onSave = {
                        settings = settings.with(selectedProvider, apiKeyInput, customModelInput)
                        scope.launch {
                            val saved = settingsStore.save(settings)
                            onNotice(
                                context.getString(
                                    if (saved) R.string.studio_settings_saved else R.string.studio_settings_not_saved,
                                ),
                            )
                            selectedTab = 0
                        }
                    },
                )
            }
        }
    }
}

/** A queue from the listener's taste, or from a wish in their own words. */
@Composable
private fun DjTab(
    autoDj: Boolean,
    onToggleAutoDj: () -> Unit,
    prompt: String,
    onPromptChange: (String) -> Unit,
    /** Where the queue comes from as long as no cloud is asked. */
    note: String?,
    loading: Boolean,
    onBuild: () -> Unit,
    error: String?,
    summary: String?,
    found: List<Pair<AiTrackRecommendation, Song>>,
    onPlay: (List<Song>) -> Unit,
    onQueue: (List<Song>) -> Unit,
) {
    SettingsGroup(topSpacing = 16.dp) {
        SettingsRow(
            icon = AppIcons.Infinity,
            title = stringResource(R.string.studio_auto_dj),
            subtitle = stringResource(R.string.studio_auto_dj_description),
            onClick = onToggleAutoDj,
            trailing = { SomiSwitch(checked = autoDj, onCheckedChange = null) },
        )
    }
    Spacer(Modifier.height(16.dp))
    StudioField(
        value = prompt,
        onValueChange = onPromptChange,
        hint = stringResource(R.string.studio_prompt_hint),
        minLines = 2,
    )
    val wishes = listOf(
        stringResource(R.string.studio_prompt_bass),
        stringResource(R.string.studio_prompt_discover),
        stringResource(R.string.studio_prompt_night),
        stringResource(R.string.studio_prompt_focus),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = GROUP_INSET, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        wishes.forEach { wish ->
            FilterChip(
                selected = prompt == wish,
                onClick = { onPromptChange(if (prompt == wish) "" else wish) },
                label = { Text(wish, maxLines = 1) },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                border = null,
            )
        }
    }
    StudioButton(
        label = stringResource(if (prompt.isBlank()) R.string.studio_build_queue else R.string.studio_create_with_ai),
        icon = SomiMark,
        loading = loading,
        onClick = onBuild,
    )
    note?.let { StudioNote(it) }
    error?.let { StudioNote(it, MaterialTheme.colorScheme.error) }

    if (found.isEmpty()) return
    val songs = found.map { it.second }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = GROUP_INSET, top = 22.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = summary?.takeIf { it.isNotBlank() }
                    ?: pluralStringResource(R.plurals.studio_found, songs.size, songs.size),
                style = MaterialTheme.typography.bodyLarge,
            )
            TextButton(onClick = { onQueue(songs) }, contentPadding = PaddingValues(vertical = 8.dp)) {
                Text(stringResource(R.string.studio_add_to_queue))
            }
        }
        PlayLensButton(onClick = { onPlay(songs) }, size = 64.dp)
    }
    found.forEach { (pick, song) ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onPlay(listOf(song)) }
                .padding(horizontal = 20.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = song.thumbnailUrl.artworkAt(ROW_ART_PX),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (pick.reason.isBlank()) song.artist else "${song.artist}. ${pick.reason}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** What the sound goes through, and what it is made to sound like on the way. */
@Composable
private fun SoundTab(
    route: AudioOutputRoute,
    dsp: DspState,
    active: SomiSoundProfile,
    onProfile: (SomiSoundProfile, String) -> Unit,
    goal: String,
    onGoalChange: (String) -> Unit,
    loading: Boolean,
    error: String?,
    onTune: () -> Unit,
) {
    SettingsGroup(topSpacing = 16.dp) {
        SettingsRow(
            icon = when (route) {
                AudioOutputRoute.USB_DAC -> AppIcons.Usb
                AudioOutputRoute.WIRED_HEADPHONES -> AppIcons.Headphones
                AudioOutputRoute.BLUETOOTH_AUDIO -> AppIcons.BluetoothConnected
                AudioOutputRoute.SPEAKER -> AppIcons.Speaker
            },
            title = stringResource(
                when (route) {
                    AudioOutputRoute.USB_DAC -> R.string.studio_route_usb
                    AudioOutputRoute.WIRED_HEADPHONES -> R.string.studio_route_wired
                    AudioOutputRoute.BLUETOOTH_AUDIO -> R.string.studio_route_bluetooth
                    AudioOutputRoute.SPEAKER -> R.string.studio_route_speaker
                },
            ),
            subtitle = when (dsp) {
                DspState.WAITING -> stringResource(R.string.studio_dsp_waiting)
                DspState.ACTIVE -> stringResource(R.string.studio_dsp_active, active.preampDb)
                DspState.BYPASSED -> stringResource(R.string.studio_dsp_bypassed)
                DspState.UNSUPPORTED -> stringResource(R.string.studio_dsp_unsupported)
            },
        )
        SoundCurve(active)
    }
    SettingsGroup(topSpacing = 16.dp) {
        SomiAudioPresets.ALL.forEachIndexed { index, preset ->
            val title = preset.title()
            if (index > 0) RowDivider(start = ROW_INSET)
            SettingsRow(
                title = title,
                subtitle = preset.summary(),
                onClick = { onProfile(preset, title) },
                trailing = {
                    if (active.name == preset.name) {
                        Icon(AppIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    StudioField(
        value = goal,
        onValueChange = onGoalChange,
        hint = stringResource(R.string.studio_sound_goal_hint),
        minLines = 2,
    )
    Spacer(Modifier.height(10.dp))
    StudioButton(
        label = stringResource(R.string.studio_tune_current_track),
        icon = AppIcons.Tune,
        loading = loading,
        onClick = onTune,
    )
    error?.let { StudioNote(it, MaterialTheme.colorScheme.error) }
}

/** The key of whoever would rather ask a cloud AI. */
@Composable
private fun CloudTab(
    provider: AiProvider,
    onProvider: (AiProvider) -> Unit,
    key: String,
    onKeyChange: (String) -> Unit,
    model: String,
    onModelChange: (String) -> Unit,
    onSave: () -> Unit,
) {
    StudioNote(stringResource(R.string.studio_ai_settings_description))
    SettingsGroup(topSpacing = 12.dp) {
        AiProvider.entries.forEachIndexed { index, entry ->
            if (index > 0) RowDivider(start = ROW_INSET)
            SettingsRow(
                title = entry.displayName,
                subtitle = stringResource(
                    if (entry == AiProvider.GEMINI) R.string.studio_gemini_description else R.string.studio_groq_description,
                ),
                onClick = { onProvider(entry) },
                trailing = {
                    if (entry == provider) {
                        Icon(AppIcons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    StudioField(
        value = key,
        onValueChange = onKeyChange,
        hint = stringResource(R.string.studio_api_key),
        secret = true,
    )
    Spacer(Modifier.height(10.dp))
    StudioField(
        value = model,
        onValueChange = onModelChange,
        hint = stringResource(R.string.studio_custom_model, provider.models.first()),
    )
    Spacer(Modifier.height(14.dp))
    StudioButton(
        label = stringResource(R.string.studio_save_settings),
        icon = AppIcons.Check,
        onClick = onSave,
    )
}

@Composable
private fun StudioField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    minLines: Int = 1,
    /** Not shown, and the keyboard is told not to learn it. */
    secret: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = GROUP_INSET),
        placeholder = { Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        singleLine = minLines == 1,
        minLines = minLines,
        maxLines = if (minLines == 1) 1 else 4,
        shape = GroupShape,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (secret) KeyboardOptions(keyboardType = KeyboardType.Password) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    )
}

@Composable
private fun StudioButton(label: String, icon: ImageVector, onClick: () -> Unit, loading: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = !loading,
        modifier = Modifier.fillMaxWidth().padding(horizontal = GROUP_INSET).height(50.dp),
        shape = GroupShape,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(9.dp))
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun StudioNote(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
    )
}

/** Follows the output as headphones come and go while the studio is open. */
@Composable
private fun rememberOutputRoute(): AudioOutputRoute {
    val context = LocalContext.current
    var route by remember(context) { mutableStateOf(SomiAudioBridge.outputRoute(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(AudioManager::class.java)
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                route = SomiAudioBridge.outputRoute(context)
            }

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                route = SomiAudioBridge.outputRoute(context)
            }
        }
        manager?.registerAudioDeviceCallback(callback, null)
        onDispose { manager?.unregisterAudioDeviceCallback(callback) }
    }
    return route
}

/** What to tell the listener about a cloud request that failed. */
@StringRes
private fun Throwable.aiMessageRes(): Int = when ((this as? AiException)?.failure) {
    AiFailure.MISSING_KEY -> R.string.studio_error_missing_key
    AiFailure.INVALID_KEY -> R.string.studio_error_invalid_key
    AiFailure.RATE_LIMITED -> R.string.studio_error_rate_limited
    AiFailure.OFFLINE -> R.string.studio_error_offline
    AiFailure.SERVICE, null -> R.string.studio_ai_error
}

/** What a profile is called on screen: translated for the built-in ones, the AI's own words for the rest. */
@Composable
private fun SomiSoundProfile.title(): String = when (name) {
    SomiAudioPresets.PURE_BIT_PERFECT.name -> stringResource(R.string.studio_profile_pure)
    SomiAudioPresets.MICRO_DETAIL_REFERENCE.name -> stringResource(R.string.studio_profile_detail)
    SomiAudioPresets.SUB_BASS_AND_AIR.name -> stringResource(R.string.studio_profile_bass)
    else -> name
}

@Composable
private fun SomiSoundProfile.summary(): String = when (name) {
    SomiAudioPresets.PURE_BIT_PERFECT.name -> stringResource(R.string.studio_profile_pure_description)
    SomiAudioPresets.MICRO_DETAIL_REFERENCE.name -> stringResource(R.string.studio_profile_detail_description)
    SomiAudioPresets.SUB_BASS_AND_AIR.name -> stringResource(R.string.studio_profile_bass_description)
    else -> description
}

/** The ten bands: up from the middle in amber where the profile lifts one, down from it where it holds one back. */
@Composable
private fun SoundCurve(profile: SomiSoundProfile) {
    val lift = MaterialTheme.colorScheme.primary
    val cut = MaterialTheme.colorScheme.secondary
    val line = MaterialTheme.colorScheme.outline
    // Low to high from left to right, like every equalizer.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth().padding(start = ROW_INSET, end = ROW_INSET, bottom = 14.dp)) {
            BANDS.forEachIndexed { index, band ->
                val gain = if (profile.bypassAllDsp) 0f else profile.gainsDb.getOrElse(index) { 0f }
                val shown by animateFloatAsState(gain.coerceIn(-6f, 6f) / 6f, label = "band")
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.width(9.dp).height(64.dp)) {
                        val middle = size.height / 2f
                        val radius = size.width / 2f
                        drawLine(line, Offset(radius, radius), Offset(radius, size.height - radius), 2.dp.toPx(), StrokeCap.Round)
                        val reach = shown * (middle - radius)
                        drawLine(
                            color = if (shown >= 0f) lift else cut,
                            start = Offset(radius, middle),
                            end = Offset(radius, middle - reach),
                            strokeWidth = size.width,
                            cap = StrokeCap.Round,
                        )
                    }
                    Text(
                        text = band,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private val BANDS = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
