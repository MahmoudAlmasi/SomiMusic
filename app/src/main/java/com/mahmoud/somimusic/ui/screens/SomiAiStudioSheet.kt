package com.mahmoud.somimusic.ui.screens

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val OledSurface = Color(0xFF07070A)
private val GlassCard = Color(0xFF12131A)
private val GlassBorder = Color(0x1FFFFFFF)
private val AccentCyan = Color(0xFF38BDF8)
private val AccentViolet = Color(0xFFA855F7)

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
    var advancedKeysExpanded by remember { mutableStateOf(false) }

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
        containerColor = OledSurface,
        contentColor = Color.White,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(listOf(AccentCyan, AccentViolet)),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.studio_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = currentSong?.let { "${it.artist} • ${it.title}" }
                            ?: stringResource(R.string.studio_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.studio_close),
                        tint = Color.White.copy(alpha = 0.7f),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Modern Pill Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(GlassCard)
                    .border(1.dp, GlassBorder, RoundedCornerShape(16.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StudioTabPill(
                    label = stringResource(R.string.studio_tab_dj),
                    icon = Icons.Rounded.AutoAwesome,
                    selected = selectedTab == 0,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 0 },
                )
                StudioTabPill(
                    label = stringResource(R.string.studio_tab_hires),
                    icon = Icons.Rounded.GraphicEq,
                    selected = selectedTab == 1,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 1 },
                )
                StudioTabPill(
                    label = stringResource(R.string.studio_tab_settings),
                    icon = Icons.Rounded.Key,
                    selected = selectedTab == 2,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 2 },
                )
            }

            Spacer(Modifier.height(18.dp))

            when (selectedTab) {
                0 -> {
                    Surface(
                        color = GlassCard,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.studio_auto_dj),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    stringResource(R.string.studio_auto_dj_description),
                                    color = Color.White.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Switch(
                                checked = autoAiDjEnabled,
                                onCheckedChange = { onToggleAutoAiDj() },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    if (!settings.hasKey) {
                        Text(
                            localNote,
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(10.dp))
                    }

                    // Quick mood presets
                    val quickPrompts = listOf(
                        stringResource(R.string.studio_prompt_bass),
                        stringResource(R.string.studio_prompt_discover),
                        stringResource(R.string.studio_prompt_night),
                        stringResource(R.string.studio_prompt_focus),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        quickPrompts.forEach { preset ->
                            FilterChip(
                                selected = promptText == preset,
                                onClick = { promptText = preset },
                                label = { Text(preset, maxLines = 1) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = GlassCard,
                                    labelColor = Color.White.copy(alpha = 0.85f),
                                    selectedContainerColor = AccentCyan.copy(alpha = 0.22f),
                                    selectedLabelColor = AccentCyan,
                                ),
                                border = BorderStroke(1.dp, GlassBorder),
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                stringResource(R.string.studio_prompt_hint),
                                color = Color.White.copy(alpha = 0.45f),
                            )
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = GlassBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = GlassCard,
                            unfocusedContainerColor = GlassCard,
                        ),
                        maxLines = 3,
                    )

                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { runAiDj(promptText) },
                            enabled = !djLoading,
                            modifier = Modifier.weight(1f).height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color.Black,
                            ),
                        ) {
                            if (djLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.Black,
                                )
                            } else {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (promptText.isBlank()) {
                                        stringResource(R.string.studio_build_queue)
                                    } else {
                                        stringResource(R.string.studio_create_with_ai)
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    djError?.let { error ->
                        Spacer(Modifier.height(10.dp))
                        Text(error, color = Color(0xFFF87171), style = MaterialTheme.typography.bodySmall)
                    }

                    djMoodSummary?.let { summary ->
                        Spacer(Modifier.height(14.dp))
                        Surface(
                            color = AccentViolet.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, AccentViolet.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    if (matchedSongs.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { onPlaySongs(matchedSongs.map { it.second }) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black,
                                ),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    stringResource(R.string.studio_play_count, matchedSongs.size),
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            OutlinedButton(
                                onClick = { onAddSongsToQueue(matchedSongs.map { it.second }) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GlassBorder),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.studio_add_to_queue), color = Color.White)
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        matchedSongs.forEach { (rec, song) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPlaySongs(listOf(song)) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            append(song.artist)
                                            rec.targetBpm?.let { append(" • ${it.toInt()} BPM") }
                                            if (rec.reason.isNotBlank()) append(" • ${rec.reason}")
                                        },
                                        color = Color.White.copy(alpha = 0.6f),
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // Output route + DSP status badge
                    val routeIcon = when (outputRoute) {
                        AudioOutputRoute.USB_DAC -> Icons.Rounded.Usb
                        AudioOutputRoute.WIRED_HEADPHONES -> Icons.Rounded.Headphones
                        AudioOutputRoute.BLUETOOTH_AUDIO -> Icons.Rounded.BluetoothAudio
                        AudioOutputRoute.SPEAKER -> Icons.Rounded.Speaker
                    }
                    val routeLabel = when (outputRoute) {
                        AudioOutputRoute.USB_DAC -> stringResource(R.string.studio_route_usb)
                        AudioOutputRoute.WIRED_HEADPHONES -> stringResource(R.string.studio_route_wired)
                        AudioOutputRoute.BLUETOOTH_AUDIO -> stringResource(R.string.studio_route_bluetooth)
                        AudioOutputRoute.SPEAKER -> stringResource(R.string.studio_route_speaker)
                    }

                    Surface(
                        color = GlassCard,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, GlassBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(routeIcon, contentDescription = null, tint = AccentCyan)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(routeLabel, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = when (dspState) {
                                        DspState.WAITING -> stringResource(R.string.studio_dsp_waiting)
                                        DspState.ACTIVE ->
                                            stringResource(R.string.studio_dsp_active, activeProfile.preampDb)
                                        DspState.BYPASSED -> stringResource(R.string.studio_dsp_bypassed)
                                        DspState.UNSUPPORTED -> stringResource(R.string.studio_dsp_unsupported)
                                    },
                                    color = Color.White.copy(alpha = 0.6f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // Visual 10-band EQ curve
                    SoundCurveVisualizer(profile = activeProfile)

                    Spacer(Modifier.height(14.dp))

                    // Presets
                    SomiAudioPresets.ALL.forEach { preset ->
                        val selected = activeProfile.name == preset.name
                        val profileTitle = preset.title()
                        val profileDescription = preset.summary()
                        Surface(
                            color = if (selected) AccentCyan.copy(alpha = 0.14f) else GlassCard,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (selected) AccentCyan else GlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clickable {
                                    SomiAudioBridge.applyProfile(context, preset)
                                    onNotice(context.getString(R.string.studio_profile_applied, profileTitle))
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        profileTitle,
                                        color = if (selected) AccentCyan else Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        profileDescription,
                                        color = Color.White.copy(alpha = 0.65f),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (selected) {
                                    Spacer(Modifier.width(12.dp))
                                    Icon(Icons.Rounded.Check, contentDescription = null, tint = AccentCyan)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // AI Acoustic Auto-Tune
                    OutlinedTextField(
                        value = soundGoal,
                        onValueChange = { soundGoal = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                stringResource(R.string.studio_sound_goal_hint),
                                color = Color.White.copy(alpha = 0.45f),
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentViolet,
                            unfocusedBorderColor = GlassBorder,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = GlassCard,
                            unfocusedContainerColor = GlassCard,
                        ),
                        singleLine = true,
                    )

                    Spacer(Modifier.height(10.dp))

                    Button(
                        onClick = {
                            val song = currentSong
                            if (song == null) {
                                tuningError = context.getString(R.string.studio_play_track_first)
                                return@Button
                            }
                            scope.launch {
                                tuningLoading = true
                                tuningError = null
                                val goal = soundGoal.ifBlank {
                                    context.getString(R.string.studio_tune_default_goal)
                                }
                                soundTuner.tuneForTrack(
                                    settings = settings,
                                    trackTitle = song.title,
                                    artist = song.artist,
                                    outputRoute = outputRoute,
                                    goal = goal,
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
                        },
                        enabled = !tuningLoading,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentViolet,
                            contentColor = Color.White,
                        ),
                    ) {
                        if (tuningLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.studio_tune_current_track),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    tuningError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, color = Color(0xFFF87171), style = MaterialTheme.typography.bodySmall)
                    }
                }

                else -> {
                    Text(
                        text = stringResource(R.string.studio_ai_settings_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { advancedKeysExpanded = !advancedKeysExpanded }) {
                        Text(stringResource(R.string.studio_advanced_ai_keys), color = AccentCyan)
                    }

                    if (advancedKeysExpanded) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            // Both cards as tall as the one with more to say.
                            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AiProvider.entries.forEach { provider ->
                                val isSelected = selectedProvider == provider
                                Surface(
                                    color = if (isSelected) AccentCyan.copy(alpha = 0.16f) else GlassCard,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, if (isSelected) AccentCyan else GlassBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clickable { editProvider(provider) },
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text(
                                            text = provider.displayName,
                                            color = if (isSelected) AccentCyan else Color.White,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                        Text(
                                            text = stringResource(
                                                if (provider == AiProvider.GEMINI) {
                                                    R.string.studio_gemini_description
                                                } else {
                                                    R.string.studio_groq_description
                                                },
                                            ),
                                            color = Color.White.copy(alpha = 0.6f),
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.studio_api_key)) },
                            visualTransformation = PasswordVisualTransformation(),
                            // Tells the keyboard not to learn what is typed here.
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = GlassBorder,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = GlassCard,
                                unfocusedContainerColor = GlassCard,
                            ),
                        )

                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = { customModelInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.studio_custom_model)) },
                            placeholder = {
                                Text(selectedProvider.models.first(), color = Color.White.copy(alpha = 0.4f))
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = GlassBorder,
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedContainerColor = GlassCard,
                                unfocusedContainerColor = GlassCard,
                            ),
                        )

                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = {
                                settings = settings.with(selectedProvider, apiKeyInput, customModelInput)
                                scope.launch {
                                    val saved = settingsStore.save(settings)
                                    onNotice(
                                        context.getString(
                                            if (saved) R.string.studio_settings_saved else R.string.studio_settings_not_saved,
                                        ),
                                    )
                                    selectedTab = 0
                                    advancedKeysExpanded = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AccentCyan,
                                contentColor = Color.Black,
                            ),
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.studio_save_settings), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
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

@Composable
private fun StudioTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) AccentCyan else Color.White.copy(alpha = 0.6f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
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

@Composable
private fun SoundCurveVisualizer(profile: SomiSoundProfile) {
    val labels = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    Surface(
        color = GlassCard,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, GlassBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = profile.title(),
                    color = AccentCyan,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        if (profile.bypassAllDsp) R.string.studio_eq_off else R.string.studio_eq_10_band,
                    ),
                    color = Color.White.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().height(84.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                labels.forEachIndexed { idx, hz ->
                    val gain = if (profile.bypassAllDsp) 0f else profile.gainsDb.getOrElse(idx) { 0f }
                    val norm = ((gain + 6f) / 12f).coerceIn(0.08f, 1f)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .height(54.dp)
                                .width(8.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(norm)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        if (gain >= 0f) AccentCyan else AccentViolet,
                                    ),
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = hz,
                            color = Color.White.copy(alpha = 0.55f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}
