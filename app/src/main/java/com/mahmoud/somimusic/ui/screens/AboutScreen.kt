package com.mahmoud.somimusic.ui.screens

import android.icu.text.DateFormat
import android.icu.util.ULocale
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mahmoud.somimusic.BuildConfig
import com.mahmoud.somimusic.R
import com.mahmoud.somimusic.auth.AccessGate
import com.mahmoud.somimusic.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.concurrent.TimeUnit

/** Whose access the app is open on, how long it lasts, and the way out. */
@Composable
internal fun AccessAccountCard(onSignOut: () -> Unit) {
    val account = AccessGate.account.collectAsStateWithLifecycle().value ?: return
    val daysLeft = TimeUnit.MILLISECONDS.toDays(account.expiresAt - System.currentTimeMillis()).toInt()
    SettingsGroup(topSpacing = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Portrait(Modifier.size(52.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = account.username,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.access_until, longDate(account.expiresAt)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (daysLeft in 0..DAYS_WORTH_A_WORD) {
                    Text(
                        text = pluralStringResource(R.plurals.access_days_left, daysLeft, daysLeft),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            IconButton(onClick = onSignOut) {
                Icon(
                    AppIcons.Logout,
                    contentDescription = stringResource(R.string.sign_out),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}

/** Settings → About: whose app this is, and which version of it is running. */
@Composable
internal fun AboutScreen(
    onOpenCredits: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val links = LocalUriHandler.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Portrait(Modifier.padding(top = 12.dp).size(148.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            text = stringResource(R.string.about_maker),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            text = stringResource(R.string.about_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        SettingsGroup {
            SettingsRow(
                icon = AppIcons.Language,
                title = stringResource(R.string.about_website),
                subtitle = WEBSITE.substringAfter("//").trimEnd('/'),
                onClick = { links.openUri(WEBSITE) },
            )
            RowDivider()
            SettingsRow(
                icon = AppIcons.Code,
                title = stringResource(R.string.about_source),
                subtitle = SOURCE.substringAfter("//"),
                onClick = { links.openUri(SOURCE) },
            )
            RowDivider()
            SettingsRow(
                icon = AppIcons.License,
                title = stringResource(R.string.credits),
                onClick = onOpenCredits,
            )
        }
        Text(
            text = stringResource(R.string.about_legal),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
        )
    }
}

/** What SomiMusic is built from, who made it, and on which terms. */
@Composable
internal fun CreditsScreen(
    onOpenLicense: (License) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val links = LocalUriHandler.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
    ) {
        SettingsPageTitle(stringResource(R.string.credits))
        Credits.forEach { (header, credits) ->
            SettingsGroup(header = stringResource(header)) {
                credits.forEachIndexed { index, credit ->
                    if (index > 0) RowDivider(start = 16.dp)
                    SettingsRow(
                        title = credit.name,
                        subtitle = credit.by,
                        value = credit.license.label,
                        onClick = { links.openUri(credit.url) },
                    )
                }
            }
        }
        SettingsGroup(header = stringResource(R.string.credits_license_texts)) {
            License.entries.forEachIndexed { index, license ->
                if (index > 0) RowDivider(start = 16.dp)
                SettingsRow(title = license.title, onClick = { onOpenLicense(license) })
            }
        }
    }
}

/** One licence, word for word, as it came with whatever is under it. */
@Composable
internal fun LicenseScreen(
    license: License,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val assets = LocalContext.current.assets
    val paragraphs by produceState(emptyList<String>(), license) {
        value = withContext(Dispatchers.IO) {
            assets.open("licenses/${license.label}.txt").bufferedReader().use { it.readText() }.trim().split("\n\n")
        }
    }
    LazyColumn(modifier = modifier.fillMaxWidth(), contentPadding = contentPadding) {
        item { SettingsPageTitle(license.label) }
        items(paragraphs) { paragraph ->
            Text(
                text = paragraph,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun Portrait(modifier: Modifier) {
    Image(
        painter = painterResource(R.drawable.ic_launcher_portrait),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.primary),
    )
}

/** In the calendar that the language keeps, so a Persian date is a Persian date. */
@Composable
private fun longDate(millis: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(millis, locale) {
        DateFormat.getDateInstance(DateFormat.LONG, ULocale.forLocale(locale)).format(Date(millis))
    }
}

/** From here on the end of the access is said in days as well. */
private const val DAYS_WORTH_A_WORD = 14

private const val WEBSITE = "https://mahmoudalmasi.github.io/"
private const val SOURCE = "https://github.com/MahmoudAlmasi/SomiMusic"

/** The terms that parts of the app came under. [label] is also the name of the text in assets/licenses. */
enum class License(val label: String, val title: String) {
    GPL3("GPL-3.0", "GNU General Public License 3.0"),
    AGPL3("AGPL-3.0", "GNU Affero General Public License 3.0"),
    LGPL3("LGPL-3.0", "GNU Lesser General Public License 3.0"),
    LGPL21("LGPL-2.1", "GNU Lesser General Public License 2.1"),
    MPL2("MPL-2.0", "Mozilla Public License 2.0"),
    APACHE2("Apache-2.0", "Apache License 2.0"),
    MIT("MIT", "MIT License"),
    OFL("OFL-1.1", "SIL Open Font License 1.1"),
}

private class Credit(val name: String, val by: String, val license: License, repository: String) {
    val url = "https://github.com/$repository"
}

private val Credits: List<Pair<Int, List<Credit>>> = listOf(
    credits(
        R.string.credits_origin,
        Credit("BitChord", "Kushagra Singh and contributors", License.GPL3, "kushagrasinghx/BitChord"),
    ),
    credits(
        R.string.credits_sound,
        Credit("Media3 ExoPlayer", "The Android Open Source Project", License.APACHE2, "androidx/media"),
        Credit("librempeg", "Paul B Mahol and the FFmpeg developers", License.GPL3, "librempeg/librempeg"),
        Credit("Mornye", "zarzet", License.LGPL3, "mornyeapp/Mornye"),
        Credit("DSD-Nexus", "Peter Ross and Alexander Wichers", License.LGPL21, "wichers/dsd-nexus"),
        Credit("Oboe", "Google", License.APACHE2, "google/oboe"),
        Credit("libusb", "The libusb contributors", License.LGPL21, "libusb/libusb"),
        Credit("Signalsmith Stretch", "Signalsmith Audio", License.MIT, "Signalsmith-Audio/signalsmith-stretch"),
    ),
    credits(
        R.string.credits_mixing,
        Credit("Orchard", "SFG545 and Julian-FF2000", License.AGPL3, "SFG5453/Orchard"),
        Credit("Beat This!", "Institute of Computational Perception, JKU Linz", License.MIT, "CPJKU/beat_this"),
        Credit("open-unmix", "Inria", License.MIT, "sigsep/open-unmix-pytorch"),
        Credit("SCNet", "starrytong, exported by Demixr", License.MIT, "starrytong/SCNet"),
        Credit("ONNX Runtime", "Microsoft", License.MIT, "microsoft/onnxruntime"),
    ),
    credits(
        R.string.credits_look,
        Credit("Mona Sans", "GitHub and Degarism Studio", License.OFL, "github/mona-sans"),
        Credit("Vazirmatn", "Saber Rastikerdar", License.OFL, "rastikerdar/vazirmatn"),
        Credit("Phosphor Icons", "Helena Zhang and Tobias Fried", License.MIT, "phosphor-icons/core"),
        Credit("am-lyrics", "binimum", License.MPL2, "binimum/am-lyrics"),
        Credit("Backdrop", "Kyant", License.APACHE2, "Kyant0/AndroidLiquidGlass"),
        Credit("Floating Tab Bar", "Elyes Mansour", License.APACHE2, "elyesmansour/compose-floating-tab-bar"),
        Credit("Haze", "Chris Banes", License.APACHE2, "chrisbanes/haze"),
        Credit("Coil", "The Coil contributors", License.APACHE2, "coil-kt/coil"),
        Credit("Compose Richtext", "Halil Ozercan", License.APACHE2, "halilibo/compose-richtext"),
        Credit("Compose Multiplatform", "JetBrains and Google", License.APACHE2, "JetBrains/compose-multiplatform"),
    ),
    credits(
        R.string.credits_connections,
        Credit("InnerTubeX", "Metrolist Group", License.GPL3, "MetrolistGroup/innertubex"),
        Credit("NewPipe Extractor", "Team NewPipe", License.GPL3, "TeamNewPipe/NewPipeExtractor"),
        Credit("Convx", "cosmictaserdev-creator", License.GPL3, "cosmictaserdev-creator/Convx"),
        Credit("quickjs-kt", "dokar3, on Fabrice Bellard's QuickJS", License.APACHE2, "dokar3/quickjs-kt"),
        Credit("Rhino", "Mozilla", License.MPL2, "mozilla/rhino"),
        Credit("jsoup", "Jonathan Hedley", License.MIT, "jhy/jsoup"),
        Credit("Ktor", "JetBrains", License.APACHE2, "ktorio/ktor"),
        Credit("OkHttp", "Square", License.APACHE2, "square/okhttp"),
        Credit("SMBJ", "Jeroen van Erp", License.APACHE2, "hierynomus/smbj"),
        Credit("LibADB", "Muntashir Al-Islam", License.GPL3, "MuntashirAkon/libadb-android"),
        Credit("Conscrypt", "Google", License.APACHE2, "google/conscrypt"),
        Credit("Bouncy Castle", "The Legion of the Bouncy Castle", License.MIT, "bcgit/bc-java"),
        Credit("ZXing", "The ZXing authors", License.APACHE2, "zxing/zxing"),
    ),
)

private fun credits(@StringRes header: Int, vararg credits: Credit) = header to credits.toList()
