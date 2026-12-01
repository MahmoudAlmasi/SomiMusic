package com.music.bitchord.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.bitchord.ai.AiProvider
import com.music.bitchord.ai.AiTrackRecommendation
import com.music.bitchord.ai.SomiAiClient
import com.music.bitchord.ai.SomiAiPreferences
import com.music.bitchord.ai.SomiAiSoundTuner
import com.music.bitchord.ai.SomiTasteStore
import com.music.bitchord.audio.AudioOutputRoute
import com.music.bitchord.audio.SomiAudioBridge
import com.music.bitchord.audio.SomiAudioPresets
import com.music.bitchord.audio.SomiSoundProfile
import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.SearchFilter
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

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
    onPlaySongs: (List<Song>) -> Unit,
    onAddSongsToQueue: (List<Song>) -> Unit,
    onNotice: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { SomiAiPreferences(context.applicationContext) }
    val aiClient = remember(prefs, tasteStore) { SomiAiClient(prefs, tasteStore) }
    val soundTuner = remember(prefs) { SomiAiSoundTuner(prefs) }

    val activeProfile by SomiAudioBridge.profile.collectAsStateWithLifecycle()
    val attachedSession by SomiAudioBridge.sessionId.collectAsStateWithLifecycle()
    val outputRoute = remember(context) { SomiAudioBridge.detectOutputRoute(context) }

    var selectedTab by remember { mutableIntStateOf(if (prefs.apiKey.isBlank()) 2 else 0) }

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

    // Settings states
    var selectedProvider by remember { mutableStateOf(prefs.provider) }
    var apiKeyInput by remember { mutableStateOf(prefs.apiKey) }
    var customModelInput by remember { mutableStateOf(prefs.customModel) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun runAiDj(customPrompt: String?) {
        scope.launch {
            djLoading = true
            djError = null
            val seed = currentSong?.let { "${it.artist} - ${it.title}" }
            val result = aiClient.generateRecommendations(
                userPrompt = customPrompt?.takeIf { it.isNotBlank() },
                seedTrack = seed,
                count = 14,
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
                    if (resolved.isEmpty()) {
                        djError = "آهنگی روی یوتیوب موزیک پیدا نشد؛ دوباره امتحان کن."
                    }
                },
                onFailure = { err ->
                    djError = err.message ?: "خطا در ارتباط با هوش مصنوعی"
                },
            )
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
                        text = "SomiAI & Hi-Res Studio",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = currentSong?.let { "${it.artist} • ${it.title}" }
                            ?: "موتور هوشمند سلیقه و شفافیت صدای Hi-Res",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f))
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
                    label = "AI DJ",
                    icon = Icons.Rounded.AutoAwesome,
                    selected = selectedTab == 0,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 0 },
                )
                StudioTabPill(
                    label = "Hi-Res صدا",
                    icon = Icons.Rounded.GraphicEq,
                    selected = selectedTab == 1,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 1 },
                )
                StudioTabPill(
                    label = "کلید AI",
                    icon = Icons.Rounded.Key,
                    selected = selectedTab == 2,
                    modifier = Modifier.weight(1f),
                    onClick = { selectedTab = 2 },
                )
            }

            Spacer(Modifier.height(18.dp))

            when (selectedTab) {
                0 -> {
                    // Quick mood presets
                    val quickPrompts = listOf(
                        "ساب‌بیس سنگین، پرانرژی و مناسب Automix",
                        "کشف آهنگ‌های جدید دقیقاً هم‌سلیقه من",
                        "رانندگی شبانه با بیت مدرن و اتمسفریک",
                        "تمرکز عمیق با جزئیات صوتی تمیز",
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
                                "حس‌وحال، سبک یا بیس دلخواهت را بنویس (فارسی یا انگلیسی)...",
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
                                    if (promptText.isBlank()) "صف هوشمند (سلیقه من)" else "بساز با AI",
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
                                Text("پخش (${matchedSongs.size})", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = { onAddSongsToQueue(matchedSongs.map { it.second }) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, GlassBorder),
                            ) {
                                Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = Color.White)
                                Spacer(Modifier.width(4.dp))
                                Text("افزودن به صف", color = Color.White)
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
                                            rec.targetBpm?.let { append(" • $it BPM") }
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
                        AudioOutputRoute.USB_DAC -> "USB DAC (ایده‌آل برای Bit-Perfect / 32-bit)"
                        AudioOutputRoute.WIRED_HEADPHONES -> "هدفون سیمی (حداکثر جزئیات)"
                        AudioOutputRoute.BLUETOOTH_AUDIO -> "بلوتوث (کدک UHQ / LDAC توصیه می‌شود)"
                        AudioOutputRoute.SPEAKER -> "اسپیکر دستگاه"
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
                                val preamp = SomiAudioBridge.preampDb(activeProfile)
                                val sessionTag = if (attachedSession > 0) "Session #$attachedSession فعال" else "آماده اتصال به پخش‌کننده"
                                Text(
                                    text = String.format(
                                        Locale.ROOT,
                                        "Pre-Amp خودکار: %.1f dB • Limiter: -0.3 dB • %s",
                                        preamp,
                                        sessionTag,
                                    ),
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
                        Surface(
                            color = if (selected) AccentCyan.copy(alpha = 0.14f) else GlassCard,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (selected) AccentCyan else GlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .clickable {
                                    SomiAudioBridge.applyProfile(context, preset)
                                    onNotice("پروفایل صدا: ${preset.name}")
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        preset.name,
                                        color = if (selected) AccentCyan else Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        preset.description,
                                        color = Color.White.copy(alpha = 0.65f),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                if (selected) {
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
                                "هدف صوتی دلخواه (مثلاً: جزئیات ریز بیشتر و ساب‌بیس تمیزتر)",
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
                                tuningError = "اول یک آهنگ پخش کن تا هوش مصنوعی دقیق برای همان آهنگ تنظیم کند."
                                return@Button
                            }
                            scope.launch {
                                tuningLoading = true
                                tuningError = null
                                val goal = soundGoal.ifBlank {
                                    "Maximum micro-detail, deep clean sub-bass, wide soundstage, zero harshness"
                                }
                                soundTuner.tuneForTrack(
                                    trackTitle = song.title,
                                    artist = song.artist,
                                    outputRoute = outputRoute,
                                    userAcousticGoal = goal,
                                ).fold(
                                    onSuccess = { profile ->
                                        SomiAudioBridge.applyProfile(context, profile)
                                        onNotice("تنظیم هوشمند اعمال شد: ${profile.name}")
                                    },
                                    onFailure = { err ->
                                        tuningError = err.message ?: "خطا در تنظیم هوشمند صدا"
                                    },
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
                            Text("تنظیم هوشمند AI برای آهنگ فعلی", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    tuningError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, color = Color(0xFFF87171), style = MaterialTheme.typography.bodySmall)
                    }
                }

                else -> {
                    Text(
                        text = "ارائه‌دهنده هوش مصنوعی رایگان (کلید فقط رمزنگاری‌شده روی گوشی خودت ذخیره می‌شود):",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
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
                                    .clickable { selectedProvider = provider },
                            ) {
                                Column(Modifier.padding(12.dp)) {
                                    Text(
                                        text = if (provider == AiProvider.GEMINI) "Google Gemini" else "Groq (Llama 3.3)",
                                        color = if (isSelected) AccentCyan else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                    Text(
                                        text = if (provider == AiProvider.GEMINI) "رایگان • AI Studio" else "رایگان • فوق‌سریع",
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
                        label = { Text("API Key") },
                        visualTransformation = PasswordVisualTransformation(),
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
                        label = { Text("مدل دلخواه (اختیاری)") },
                        placeholder = {
                            Text(
                                if (selectedProvider == AiProvider.GEMINI) "gemini-2.5-flash" else "llama-3.3-70b-versatile",
                                color = Color.White.copy(alpha = 0.4f),
                            )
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
                            prefs.provider = selectedProvider
                            prefs.apiKey = apiKeyInput.trim()
                            prefs.customModel = customModelInput.trim()
                            onNotice("تنظیمات SomiAI با امنیت ذخیره شد")
                            selectedTab = 0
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
                        Text("ذخیره تنظیمات", fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StudioTabPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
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
                    text = profile.name,
                    color = AccentCyan,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = if (profile.bypassAllDsp) "DSP OFF (Raw)" else "10-Band Hi-Res EQ",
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
