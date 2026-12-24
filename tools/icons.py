#!/usr/bin/env python3
"""Writes AppIcons.kt, the drawables that stand outside the app and the watch's
icons from Phosphor Icons (MIT, https://phosphoricons.com).

    npm pack @phosphor-icons/core@2.1.1 && tar xf phosphor-icons-core-2.1.1.tgz
    python3 tools/icons.py package/assets

An entry names the icon as the app knows it and the glyph it is: bold unless a
":fill" follows. "~" marks one that points somewhere in the text's direction and
so would be turned round in a language read from the right, "^" one that is
turned upside down.
"""
import pathlib
import re
import sys

ICONS = """
Add plus
AddToPlaylist list-plus ~
Album vinyl-record
Animation person-simple-run
Appearance palette
Apps squares-four
Archive archive
ArrowBack caret-left ~
ArrowDown arrow-down
ArrowUp arrow-up
Artist microphone-stage
AutoAwesome sparkle
AutoMix intersect
BarChart chart-bar
Bluetooth bluetooth
BluetoothConnected bluetooth-connected
BlurOff drop-slash
BlurOn drop-half-bottom
BrokenHeart heart-break
BrokenHeartFill heart-break:fill
Bug bug-beetle
Cached arrows-clockwise
Car car-simple
Cast screencast
CastConnected screencast:fill
Check check
CheckCircle check-circle:fill
ChevronDown caret-down
ChevronRight caret-right ~
Circle circle
Clock clock
Close x
Cloud cloud
CloudDone cloud-check
CloudOff cloud-slash
CloudUpload cloud-arrow-up
ContentCopy copy
DeleteSweep broom
Dns hard-drives
Download download-simple
Downloaded check-circle
DragHandle dots-six-vertical
Draw pencil-simple-line
ErrorOutline warning-circle
Explore compass
ExploreFill compass:fill
Extension puzzle-piece
File file-audio
FileDownload file-arrow-down
FileDownloadOff cloud-x
FileUpload file-arrow-up
FilterAlt funnel
Follow user-plus
Following user-check
Folder folder
Font text-aa
FrameRate timer
Fullscreen arrows-out-simple
FullscreenExit arrows-in-simple
Gradient gradient
GraphicEq waveform
GridView squares-four
Groups users
Headphones headphones
Heart heart
HeartFill heart:fill
History clock-counter-clockwise
Home house
HomeFill house:fill
Image image
Infinity infinity
Info info
Instrumental music-notes-simple
Key key
Label tag
Lan network
Code code
Language globe
LibraryMusic music-notes
Library vinyl-record
LibraryFill vinyl-record:fill
License scales
Link link
ListView list ~
LocalOffer ticket
Lock lock-simple
LockOpen lock-simple-open
Login sign-in ~
Logout sign-out ~
Lyrics quotes:fill
Memory cpu
Microphone microphone
Miscellaneous wrench
More dots-three
MoreVert dots-three-vertical
MotionPhotosOff film-slate
MusicNote music-note
MusicOff speaker-simple-slash
NorthWest arrow-up-left
Notes text-align-left ~
Open arrow-square-out ~
PhoneSpeaker device-mobile-speaker
Pause pause:fill
Pencil pencil-simple
Performance gauge
Person user
PersonCircle user-circle
Phone device-mobile
Piano piano-keys
Pin push-pin
Play play:fill
PlayCircle play-circle
PlayLast queue ~
PlayNext queue ~^
PlaylistPlay playlist ~
Queue queue ~
Radio broadcast
RadioButtonChecked radio-button
Receiver radio
ReceiverFill radio:fill
Refresh arrow-clockwise
RemoveFromPlaylist minus-circle
Reorder arrows-down-up
Repeat repeat
RepeatOne repeat-once
Revert arrow-u-up-left ~
Search magnifying-glass
Settings gear-six
Share share-network
ShowChart chart-line-up
Shuffle shuffle
SignalCellularAlt cell-signal-full
SkipBack skip-back:fill
SkipNext skip-forward:fill
SleepTimer moon-stars
SmartButton cursor-click
Sort sort-ascending ~
Speaker speaker-hifi
Star star
StarFill star:fill
Storage hard-drive
Sun sun
SwitchAccount user-switch
Translate translate
Trash trash
Tune sliders-horizontal
Tv television-simple
Undo arrow-counter-clockwise ~
Upgrade arrow-fat-lines-up
Upload upload-simple
Usb usb
Video video-camera
Visibility eye
VisibilityOff eye-slash
VolumeDown speaker-low ~
VolumeMute speaker-none ~
VolumeOff speaker-x ~
VolumeUp speaker-high ~
Warning warning
Watch watch
Waves waves
WebAssetOff app-window
Wifi wifi-high
"""

# Android Auto, the media notification and the widgets draw resources, not Compose's
# vectors. "tile" sets the glyph on an amber tile where a cover would be, "dot"
# puts a dot under it, and "dim" draws it at the strength of something switched off.
DRAWABLES = """
ic_auto_party_start users-three
ic_auto_party_creating hourglass-medium
ic_auto_party_leave sign-out
ic_auto_party_leave_confirm check
ic_auto_row_downloads download-simple tile
ic_auto_row_explore compass tile
ic_auto_row_on_device device-mobile tile
ic_auto_row_party users-three tile
ic_auto_row_playlists playlist tile
ic_auto_shuffle_on shuffle dot
ic_auto_shuffle_tile shuffle tile
ic_auto_tab_library vinyl-record
ic_auto_tab_liked heart
ic_auto_tab_quick_picks lightning
ic_auto_tab_recent clock-counter-clockwise
ic_autoplay infinity
ic_notification_heart heart
ic_notification_heart_filled heart:fill
ic_notification_shuffle shuffle
ic_notification_shuffle_off shuffle dim
ic_widget_heart heart
ic_widget_heart_filled heart:fill
ic_widget_next @next
ic_widget_pause pause:fill lit
ic_widget_play play:fill lens
ic_widget_previous @previous
ic_widget_shuffle shuffle
"""

# The watch app is a build of its own, with Wear's Compose and none of sharedUi.
WATCH = """
ic_check check
ic_headphones headphones
ic_heart heart
ic_heart_filled heart:fill
ic_more dots-three
ic_next @next
ic_pause pause:fill lit
ic_phone device-mobile
ic_play play:fill lens
ic_previous @previous
ic_queue queue
ic_repeat repeat
ic_shuffle shuffle
ic_speaker speaker-hifi
ic_volume speaker-high
ic_watch watch
"""

HEADER = '''package com.mahmoud.somimusic.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Every icon in the app but SomiMusic's own mark, from Phosphor Icons (MIT; see
 * assets/licenses). Made by tools/icons.py: change the list there rather than this file.
 */
@Suppress("MaxLineLength")
object AppIcons {
'''

FOOTER = '''
    /** [mirrored] for one that points the way the text runs. Drawn when first asked for. */
    private fun icon(path: String, mirrored: Boolean = false, upsideDown: Boolean = false): Lazy<ImageVector> = lazy {
        ImageVector.Builder(
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = GRID,
            viewportHeight = GRID,
            autoMirror = mirrored,
        ).run {
            if (upsideDown) addGroup(scaleY = -1f, pivotY = GRID / 2)
            addPath(addPathNodes(path), fill = SolidColor(Color.Black))
            if (upsideDown) clearGroup()
            build()
        }
    }

    private const val GRID = 256f
}
'''


TILE = "M10,0h28a10,10 0,0 1,10 10v28a10,10 0,0 1,-10 10h-28a10,10 0,0 1,-10 -10v-28a10,10 0,0 1,10 -10z"


def glyph_path(assets, glyph):
    """The one path that a glyph is, bold unless its name says otherwise.

    "@next" and "@previous" are the player's own, ic_player_next.xml and its twin."""
    if glyph.startswith("@"):
        drawn = pathlib.Path(__file__).parent.parent / "sharedUi/src/commonMain/composeResources/drawable"
        return re.search(r'pathData="([^"]+)"', (drawn / f"ic_player_{glyph[1:]}.xml").read_text())[1]
    name, _, weight = glyph.partition(":")
    weight = weight or "bold"
    paths = re.findall(r'<path d="([^"]+)"', (assets / weight / f"{name}-{weight}.svg").read_text())
    assert len(paths) == 1, glyph
    return paths[0]


# The outline of LensShape in Brand.kt, on its grid of 100.
LENS = (
    "M50,8C68,8 80,8.8 87,12.6C94,16.6 96.6,23.6 95.4,33.4C93.6,49 88.6,64.6 80,75.6C72.4,85.4 62,91 50,91"
    "C38,91 27.6,85.4 20,75.6C11.4,64.6 6.4,49 4.6,33.4C3.4,23.6 6,16.6 13,12.6C20,8.8 32,8 50,8Z"
)


LENS_PATH = f'''    <group
        android:scaleX="0.48"
        android:scaleY="0.48">
        <path
            android:fillColor="{{color}}"
            android:pathData="{LENS}" />
    </group>
'''


def drawable(path, look, grid=256):
    """The [grid] units of a glyph on the grid Android gives an icon of this kind."""
    size = 48 if look in ("tile", "lens", "lit") else 24
    # The player's own arrows leave more room around them.
    glyph = {"tile": 26, "dot": 19, "lens": 19, "lit": 19}.get(look, 24 if grid == 256 else 27)
    shift = (size - glyph) / 2
    up = {"dot": 2.5, "lens": 1.7, "lit": 1.7}.get(look, 0)
    color = {"tile": "#FF1F1003", "dim": "#4DFFFFFF", "lens": "#FF080A0E", "lit": "#FF1F1003"}.get(look, "#FFFFFFFF")
    extra = {
        "tile": f'''    <path
        android:fillColor="@color/amber_deep"
        android:pathData="{TILE}" />
''',
        "dot": '''    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="M12,21m-1.5,0a1.5,1.5 0,1 1,3 0a1.5,1.5 0,1 1,-3 0" />
''',
        "lens": LENS_PATH.format(color="#FFFFFFFF"),
        "lit": LENS_PATH.format(color="#FFFFA040"),
    }.get(look, "")
    return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Made by tools/icons.py; the glyph is {"SomiMusic's own" if grid == 960 else "from Phosphor Icons"}. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{size}dp"
    android:height="{size}dp"
    android:viewportWidth="{size}"
    android:viewportHeight="{size}">
{extra}    <group
        android:scaleX="{glyph / grid:.5g}"
        android:scaleY="{glyph / grid:.5g}"
        android:translateX="{shift:g}"
        android:translateY="{shift - up:g}">
        <path
            android:fillColor="{color}"
            android:pathData="{path}" />
    </group>
</vector>
'''


def main():
    assets = pathlib.Path(sys.argv[1])
    root = pathlib.Path(__file__).parent.parent
    lines = []
    for entry in ICONS.strip().splitlines():
        name, glyph, *marks = entry.split()
        marks = "".join(marks)
        options = ", mirrored = true" * ("~" in marks) + ", upsideDown = true" * ("^" in marks)
        lines.append(f'    val {name} by icon("{glyph_path(assets, glyph)}"{options})\n')
    icons = root / "sharedUi/src/jvmSharedMain/kotlin/com/mahmoud/somimusic/ui/icons/AppIcons.kt"
    icons.write_text(HEADER + "".join(lines) + FOOTER)
    for table, module in ((DRAWABLES, "app"), (WATCH, "wearos")):
        for entry in table.strip().splitlines():
            name, glyph, *look = entry.split()
            file = root / f"{module}/src/main/res/drawable/{name}.xml"
            grid = 960 if glyph.startswith("@") else 256
            file.write_text(drawable(glyph_path(assets, glyph), "".join(look), grid))


if __name__ == "__main__":
    main()
