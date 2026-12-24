package com.mahmoud.somimusic

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icons to choose from: Somi's portrait, in colour and without,
 * and SomiMusic's mark in four lights. Each is an `<activity-alias>` in the
 * manifest carrying the launcher intent filter; exactly one is enabled at a time.
 */
enum class AppIcon(val alias: String, val iconRes: Int, val labelRes: Int) {
    Default("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_default),
    Gray("LauncherGray", R.mipmap.ic_launcher_gray, R.string.app_icon_gray),
    Amber("LauncherAmber", R.mipmap.ic_launcher_amber, R.string.app_icon_amber),
    Ink("LauncherInk", R.mipmap.ic_launcher_ink, R.string.app_icon_ink),
    Paper("LauncherPaper", R.mipmap.ic_launcher_paper, R.string.app_icon_paper),
    Night("LauncherNight", R.mipmap.ic_launcher_night, R.string.app_icon_night);

    private fun component(context: Context) =
        ComponentName(context.packageName, "com.mahmoud.somimusic.$alias")

    companion object {
        fun current(context: Context): AppIcon {
            val pm = context.packageManager
            return entries.firstOrNull {
                pm.getComponentEnabledSetting(it.component(context)) ==
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Default
        }

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
    }
}
