package raf.console.quran7hours.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.session.MediaController
import raf.console.quran7hours.data.TafsirStore
import raf.console.quran7hours.data.QuranCatalog
import raf.console.quran7hours.data.UserPreferences
import raf.console.quran7hours.media.Reciter
import raf.console.quran7hours.media.AyahEndMode
import raf.console.quran7hours.media.AudioChannel
import raf.console.quran7hours.media.Q7HRangeState
import android.content.Context

/** Single mini-player bound to the CURRENT playing ayah; no per-card scrubbers. */
internal fun q7hAyahMiniTarget(verses: List<TafsirStore.Verse>, playback: PlaybackSnapshot): Pair<Int,Int>? {
    val media = playback.mediaId.split(':')
    val surah = media.getOrNull(1)?.toIntOrNull()
    val ayah = media.getOrNull(2)?.toIntOrNull()
    return if (media.firstOrNull() == "ayah" && surah != null && ayah != null &&
        QuranCatalog.isValidAyah(surah, ayah)) surah to ayah
    else verses.firstOrNull()?.let { it.surah to it.ayah }
}

private fun adjacent(verse: Pair<Int,Int>, direction: Int): Pair<Int,Int>? {
    val (s,a) = verse
    if (!QuranCatalog.isValidAyah(s,a)) return null
    return if (direction < 0) {
        if (a > 1) s to (a-1)
        else if (s > 1) (s-1) to QuranCatalog.ayahCounts[s-2]
        else null
    } else {
        if (a < QuranCatalog.ayahCounts[s-1]) s to (a+1)
        else if (s < 114) (s+1) to 1
        else null
    }
}

/** Read controller intent directly; it includes buffering and avoids a stale UI snapshot. */
internal fun q7hAyahInProgress(controller: MediaController?, playback: PlaybackSnapshot): Boolean =
    controller?.let { it.playWhenReady && (it.playbackState == Player.STATE_READY ||
        it.playbackState == Player.STATE_BUFFERING) &&
        it.currentMediaItem?.mediaId?.startsWith("ayah:") == true }
        ?: (playback.playing && playback.mediaId.startsWith("ayah:"))

/** Close only the selected audio channel, keeping unrelated audio/notes intact. */
internal fun q7hClosePanelAyahPlayer(context: Context, section: SheetSection,
    controller: MediaController?, prefs: UserPreferences) {
    val channel = if (section == SheetSection.HAFIZ && prefs.separateHafizPlayer)
        AudioChannel.HAFIZ else AudioChannel.AYAH
    Q7HRangeState.clearAyah(context, channel)
    if (!prefs.separateHafizPlayer || Q7HRangeOverlay.owner == section) {
        Q7HRangeOverlay.hidden = true
        Q7HRangeOverlay.owner = null
    }
    controller?.pause()
    controller?.stop()
    controller?.clearMediaItems()
}

/** Timing is observed only by the visible mini-player, never by the verse list. */
private data class MiniAyahProgress(
    val mediaId: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val seekable: Boolean = false
)

private fun readMiniAyahProgress(controller: MediaController?): MiniAyahProgress {
    if (controller == null) return MiniAyahProgress()
    return MiniAyahProgress(
        mediaId = controller.currentMediaItem?.mediaId.orEmpty(),
        positionMs = controller.currentPosition.coerceAtLeast(0L),
        durationMs = controller.duration.takeIf { it > 0L } ?: 0L,
        seekable = controller.isCurrentMediaItemSeekable
    )
}

/** Reject stale timing from the previous item or a different controller. */
private fun PlaybackSnapshot.withMiniProgress(progress: MiniAyahProgress): PlaybackSnapshot =
    if (progress.mediaId == mediaId) copy(
        positionMs = progress.positionMs, durationMs = progress.durationMs,
        seekable = progress.seekable
    ) else copy(positionMs = 0L, durationMs = 0L, seekable = false)

@Composable
private fun rememberMiniAyahProgress(controller: MediaController?): MiniAyahProgress {
    var progress by remember(controller) { mutableStateOf(MiniAyahProgress()) }
    // MediaController getters and listeners must stay on its application looper (Main).
    DisposableEffect(controller) {
        progress = readMiniAyahProgress(controller)
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                progress = readMiniAyahProgress(controller)
            }
        }
        controller?.addListener(listener)
        onDispose { controller?.removeListener(listener) }
    }
    LaunchedEffect(controller) {
        if (controller == null) return@LaunchedEffect
        while (isActive) {
            if (controller.isPlaying) progress = readMiniAyahProgress(controller)
            delay(if (controller.isPlaying) 150L else 500L)
        }
    }
    return progress
}

@Composable
internal fun Q7HAyahMiniPlayer(
    target: Pair<Int,Int>,
    playback: PlaybackSnapshot,
    controller: MediaController?,
    prefs: UserPreferences,
    reciters: List<Reciter>,
    reciterError: String,
    selectedReciter: String,
    onReciter: (String) -> Unit,
    endMode: AyahEndMode,
    onEndMode: (AyahEndMode) -> Unit,
    onPlayVerse: (Int, Int) -> Unit,
    onClose: (() -> Unit)? = null
) {
    val progress = rememberMiniAyahProgress(controller)
    // Do not attach an old track's duration to a new ayah during NEXT/PERSON.
    val livePlayback = playback.withMiniProgress(progress)
    val prev = adjacent(target,-1)
    val next = adjacent(target,1)
    val context = LocalContext.current
    val directions = remember(context.applicationContext) { Q7HSliderDirections.get(context.applicationContext) }
    val rtl = directions.rtl(Q7HSliderKeys.AYAH_MINI)
    fun elapsed(ms: Long): String {
        val t = (ms.coerceAtLeast(0L) / 1000L)
        return "%d:%02d".format(t / 60L, t % 60L)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text("Аят ${target.first}:${target.second}",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(start = 10.dp))
        // Existing AyahAudioControls retains the exact PERSON, N, voice switching
        // and pause/resume semantics; only its position changes.
        AyahAudioControls(
            surah=target.first, ayah=target.second, playback=livePlayback,
            controller=controller, reciters=reciters, reciterError=reciterError,
            selectedReciter=selectedReciter, onReciter=onReciter,
            prefs=prefs,endMode=endMode,onEndMode=onEndMode,
            onPlay={onPlayVerse(target.first,target.second)},
            miniMode=true,
            onPreviousVerse=prev?.let { {onPlayVerse(it.first,it.second)} },
            onNextVerse=next?.let { {onPlayVerse(it.first,it.second)} },
            onClose=onClose
        )
        Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),
            horizontalArrangement=Arrangement.SpaceBetween) {
            val now = elapsed(livePlayback.positionMs)
            val total = elapsed(livePlayback.durationMs)
            Text(if (rtl) total else now, style=MaterialTheme.typography.labelSmall)
            Text(if (rtl) now else total, style=MaterialTheme.typography.labelSmall)
        }
    }
}
