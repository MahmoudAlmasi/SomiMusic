package com.mahmoud.somimusic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import com.mahmoud.somimusic.R
import kotlinx.coroutines.delay
import java.time.LocalTime

/** What Home opens with: the time of day, wished well. */
@Composable
fun greeting(): String {
    val hour by produceState(LocalTime.now().hour) {
        while (true) {
            delay(60_000L)
            value = LocalTime.now().hour
        }
    }
    return stringResource(
        when (hour) {
            in 5..11 -> R.string.greeting_morning
            in 12..17 -> R.string.greeting_day
            else -> R.string.greeting_evening
        },
    )
}
