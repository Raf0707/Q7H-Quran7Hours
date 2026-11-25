package raf.console.quran7hours.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import raf.console.quran7hours.data.QuranCatalog
import raf.console.quran7hours.data.UserPreferences
import raf.console.quran7hours.media.AyahEndMode
import raf.console.quran7hours.media.Reciter
import kotlin.math.roundToInt

/** A single Media3 channel with three persisted shapes; never starts a second player. */
@Composable
internal fun Q7HReaderFloatingPlayer(
    target: Pair<Int, Int>,
    hostSize: IntSize,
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
    onClose: () -> Unit,
    onBoundsChanged: (androidx.compose.ui.unit.IntRect?) -> Unit = {}
) {
    val density = LocalDensity.current
    val playerContext = androidx.compose.ui.platform.LocalContext.current
    var display by remember { mutableStateOf(prefs.readerPlayerDisplay) }
    var fullX by remember { mutableFloatStateOf(prefs.readerPlayerFullX) }
    var fullY by remember { mutableFloatStateOf(prefs.readerPlayerFullY) }
    var squareX by remember { mutableFloatStateOf(prefs.readerPlayerSquareX) }
    var squareY by remember { mutableFloatStateOf(prefs.readerPlayerSquareY) }
    // Keep a continuous, normalized Y coordinate; unlike the legacy rowTop flag,
    // this lets the compact player stop at any height while remaining on screen.
    var rowY by remember { mutableFloatStateOf(prefs.readerPlayerRowY) }
    var measured by remember(display) { mutableStateOf(IntSize.Zero) }
    var reciterMenu by remember { mutableStateOf(false) }
    var personEditor by remember { mutableStateOf(false) }
    var sliderDragging by remember { mutableStateOf(false) }
    var sliderFraction by remember { mutableFloatStateOf(0f) }
    val margin = with(density) { 14.dp.roundToPx() }
    val travelX = (hostSize.width - measured.width - margin * 2).coerceAtLeast(0)
    val travelY = (hostSize.height - measured.height - margin * 2).coerceAtLeast(0)
    val xPos = when (display) {
        "square" -> squareX
        "row" -> .5f
        else -> fullX
    }
    val yPos = when (display) {
        "square" -> squareY
        "row" -> rowY
        else -> fullY
    }
    val pixelX = (margin + (travelX * .5f).roundToInt())
        .coerceIn(0, (hostSize.width - measured.width).coerceAtLeast(0))
    val pixelY = (margin + (travelY * yPos).roundToInt())
        .coerceIn(0, (hostSize.height - measured.height).coerceAtLeast(0))
    SideEffect {
        onBoundsChanged(if (measured.width > 0 && measured.height > 0)
            androidx.compose.ui.unit.IntRect(pixelX, pixelY, pixelX + measured.width, pixelY + measured.height)
            else null)
    }
    fun resetLocation() {
        when (display) {
            "row" -> { rowY = 1f; prefs.readerPlayerRowY = 1f }
            "square" -> {
                squareX = .5f; squareY = 1f
                prefs.readerPlayerSquareX = squareX; prefs.readerPlayerSquareY = squareY
            }
            else -> {
                fullX = .5f; fullY = 1f
                prefs.readerPlayerFullX = fullX; prefs.readerPlayerFullY = fullY
            }
        }
    }

    fun mode(next: String) {
        if (next !in setOf("full", "row", "square")) return
        display = next
        prefs.readerPlayerDisplay = next
    }
    fun move(delta: Offset) {
        when (display) {
            "square" -> {
                squareX = .5f
                squareY = if (travelY > 0) (squareY + delta.y / travelY).coerceIn(0f, 1f) else .5f
                prefs.readerPlayerSquareX = squareX
                prefs.readerPlayerSquareY = squareY
            }
            "row" -> {
                // Only Y responds to the row grip: horizontal drag is ignored.
                // Normalize by available travel so both top/bottom edges stay visible.
                rowY = if (travelY > 0) (rowY + delta.y / travelY).coerceIn(0f, 1f)
                    else .5f
            }
            else -> {
                fullX = .5f
                fullY = if (travelY > 0) (fullY + delta.y / travelY).coerceIn(0f, 1f) else .5f
                prefs.readerPlayerFullX = fullX
                prefs.readerPlayerFullY = fullY
            }
        }
    }
    fun finishDrag() {
        // Save the EXACT intermediate height (not a snap to either edge).
        if (display == "row") prefs.readerPlayerRowY = rowY
    }
    val grip = Modifier.pointerInput(display, hostSize, measured) {
        detectDragGestures(onDragEnd = { finishDrag() }, onDragCancel = { finishDrag() }) { change, delta ->
            change.consume()
            move(delta)
        }
    }
    fun toggle() {
        if (playback.playing) {
            controller?.pause()
            if (endMode == AyahEndMode.STOP) controller?.seekTo(0L)
        } else {
            onPlayVerse(target.first, target.second)
        }
    }
    fun adjacent(step: Int): Pair<Int, Int>? {
        val (s, a) = target
        if (!QuranCatalog.isValidAyah(s, a)) return null
        return when {
            step < 0 && a > 1 -> s to (a - 1)
            step < 0 && s > 1 -> (s - 1) to QuranCatalog.ayahCounts[s - 2]
            step > 0 && a < QuranCatalog.ayahCounts[s - 1] -> s to (a + 1)
            step > 0 && s < 114 -> (s + 1) to 1
            else -> null
        }
    }
    val last = adjacent(-1)
    val next = adjacent(1)
    // Snapshot update during seek must not snap the thumb backwards.
    val duration = playback.durationMs.coerceAtLeast(1L)
    val actualFraction = (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val availableWidth = with(density) { hostSize.width.toDp() }
    // Never force a 210dp dialog onto a narrower host (split screen / compact phones).
    // The row already scrolls its controls; keep the drag handle within the window.
    val contentWidth = (availableWidth - 28.dp).coerceAtLeast(0.dp).coerceAtMost(395.dp)
    val contentHeight = with(density) { (hostSize.height - margin * 2).coerceAtLeast(0).toDp() }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopStart)
            .offset { IntOffset(pixelX.coerceAtLeast(0), pixelY.coerceAtLeast(0)) }
            .onSizeChanged { measured = it }) {
            Surface(shape = RoundedCornerShape(if (display == "square") 16.dp else 20.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 5.dp, shadowElevation = 8.dp) {
                when (display) {
                    "square" -> {
                        Column(Modifier.sizeIn(maxWidth=contentWidth,maxHeight=contentHeight)
                            .width(108.dp).height(88.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                IconButton(onClick=::resetLocation,modifier=Modifier.size(31.dp)) {
                                    Icon(Icons.Default.RestartAlt,"Вернуть квадрат",Modifier.size(19.dp))
                                }
                                IconButton(onClick=onClose,modifier=Modifier.size(31.dp)) {
                                    Icon(Icons.Default.Close,"Закрыть плеер",Modifier.size(19.dp))
                                }
                                Box(Modifier.size(38.dp).then(grip),contentAlignment=Alignment.Center) {
                                    Icon(Icons.Default.DragHandle,"Переместить плеер",Modifier.size(25.dp))
                                }
                            }
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                IconButton(onClick=::toggle,modifier=Modifier.size(44.dp)) {
                                    Icon(if(playback.playing)Icons.Default.Stop else Icons.Default.PlayArrow,
                                        if(playback.playing)"Остановить аят" else "Воспроизвести аят",Modifier.size(25.dp))
                                }
                                IconButton(onClick={mode("full")},modifier=Modifier.size(38.dp)) {
                                    Icon(Icons.Default.OpenInFull,"Развернуть плеер",Modifier.size(21.dp))
                                }
                            }
                        }
                    }
                    "row" -> {
                        Row(Modifier.width(contentWidth).heightIn(max=contentHeight).height(56.dp)
                            .padding(start=4.dp,end=4.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            // Actions may scroll, but the right-hand drag handle must
                            // stay visible even on a narrow phone.
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                            Text("${target.first}:${target.second}",fontSize=11.sp,
                                maxLines=1,modifier=Modifier.padding(start=2.dp,end=2.dp))
                            IconButton(onClick={last?.let { onPlayVerse(it.first,it.second) }},
                                enabled=last!=null,modifier=Modifier.size(30.dp)) {
                                Icon(Icons.Default.SkipPrevious,"Предыдущий аят",Modifier.size(21.dp))
                            }
                            IconButton(onClick=::toggle,modifier=Modifier.size(30.dp)) {
                                Icon(if(playback.playing)Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if(playback.playing)"Пауза" else "Воспроизвести",Modifier.size(21.dp))
                            }
                            Slider(value=if(sliderDragging)sliderFraction else actualFraction,
                                onValueChange={sliderFraction=it;sliderDragging=true},
                                onValueChangeFinished={
                                    controller?.seekTo((sliderFraction*duration).toLong())
                                    sliderDragging=false
                                },enabled=playback.durationMs>0,
                                modifier=Modifier.width(54.dp))
                            IconButton(onClick={next?.let {onPlayVerse(it.first,it.second)}},
                                enabled=next!=null,modifier=Modifier.size(30.dp)) {
                                Icon(Icons.Default.SkipNext,"Следующий аят",Modifier.size(21.dp))
                            }
                            val nextMode = when(endMode) {
                                AyahEndMode.STOP -> AyahEndMode.REPEAT
                                AyahEndMode.REPEAT -> AyahEndMode.NEXT
                                AyahEndMode.NEXT -> AyahEndMode.ALL_RECITERS
                                AyahEndMode.ALL_RECITERS -> AyahEndMode.REPEAT_N
                                AyahEndMode.REPEAT_N -> AyahEndMode.STOP
                            }
                            IconButton(onClick={
                                if(nextMode==AyahEndMode.ALL_RECITERS) {
                                    val preferred=reciters.firstOrNull {
                                        it.repository==prefs.manuallySelectedReciter
                                    } ?: reciters.firstOrNull { it.repository==selectedReciter }
                                    val enabled=raf.console.quran7hours.media.Q7HPersonQueue.enabled(
                                        reciters,raf.console.quran7hours.media.Q7HPersonQueue.preferences(playerContext))
                                    if (enabled.isEmpty()) personEditor=true
                                    else {
                                        if(preferred!=null) prefs.reciterBeforeAllMode=preferred.repository
                                        val reading=q7hAyahInProgress(controller, playback)
                                        prefs.personNeedsFirstPlay=!reading
                                        onEndMode(nextMode)
                                        if(!reading && enabled.first().repository!=selectedReciter)
                                            onReciter(enabled.first().repository)
                                    }
                                } else if(endMode==AyahEndMode.ALL_RECITERS) {
                                    val original=reciters.firstOrNull {
                                        it.repository==prefs.reciterBeforeAllMode
                                    }
                                    val reading = q7hAyahInProgress(controller, playback)
                                    onEndMode(nextMode)
                                    prefs.personNeedsFirstPlay=false
                                    if(original!=null && !reading) onReciter(original.repository)
                                    prefs.reciterBeforeAllMode=""
                                } else onEndMode(nextMode)
                            },modifier=Modifier.size(30.dp).then(
                                if (endMode==AyahEndMode.NEXT) Modifier.background(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    RoundedCornerShape(8.dp)) else Modifier
                            )) {
                                if(endMode==AyahEndMode.REPEAT_N) Text("N",fontSize=16.sp)
                                else Icon(when(endMode) {
                                    AyahEndMode.STOP -> Icons.Default.StopCircle
                                    AyahEndMode.REPEAT -> Icons.Default.RepeatOne
                                    AyahEndMode.NEXT -> Icons.Default.PlaylistPlay
                                    AyahEndMode.ALL_RECITERS -> Icons.Default.Person
                                    AyahEndMode.REPEAT_N -> Icons.Default.RepeatOne
                                },endMode.title,Modifier.size(21.dp),
                                    tint=if(endMode==AyahEndMode.NEXT)
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                        else MaterialTheme.colorScheme.onSurface)
                            }
                            if (endMode==AyahEndMode.ALL_RECITERS) {
                                IconButton(onClick={personEditor=true}, modifier=Modifier.size(30.dp)) {
                                    Icon(Icons.Default.Edit, "Настроить очередь PERSON",Modifier.size(20.dp),
                                        tint=MaterialTheme.colorScheme.primary)
                                }
                            }
                            Box {
                                IconButton(onClick={reciterMenu=true},modifier=Modifier.size(30.dp)) {
                                    Icon(Icons.Default.AccountCircle,"Выбрать чтеца",Modifier.size(21.dp))
                                }
                                Q7HFastReciterPicker(
                                    expanded = reciterMenu,
                                    reciters = reciters,
                                    error = reciterError,
                                    selectedRepository = selectedReciter,
                                    personMode = endMode == AyahEndMode.ALL_RECITERS,
                                    onDismiss = { reciterMenu = false },
                                    onPersonEditor = {
                                        reciterMenu = false
                                        personEditor = true
                                    },
                                    onSelect = { voice ->
                                        reciterMenu = false
                                        prefs.manuallySelectedReciter = voice.repository
                                        if (endMode == AyahEndMode.ALL_RECITERS) {
                                            prefs.reciterBeforeAllMode = voice.repository
                                            prefs.personNeedsFirstPlay = false
                                        }
                                        onReciter(voice.repository)
                                    }
                                )
                            }
                            IconButton(onClick={mode("full")},modifier=Modifier.size(30.dp)) {
                                Icon(Icons.Default.UnfoldMore,"Развернуть плеер",Modifier.size(21.dp))
                            }
                            } // scrollable row controls
                            IconButton(onClick=::resetLocation,modifier=Modifier.size(30.dp)) {
                                Icon(Icons.Default.RestartAlt,"Вернуть строку плеера на исходную позицию",
                                    Modifier.size(21.dp))
                            }
                            IconButton(onClick=onClose,modifier=Modifier.size(30.dp)) {
                                Icon(Icons.Default.Close,"Закрыть и остановить",Modifier.size(21.dp))
                            }
                            Box(Modifier.size(32.dp).then(grip),contentAlignment=Alignment.Center) {
                                Icon(Icons.Default.DragHandle,"Переместить строку вверх или вниз",Modifier.size(25.dp))
                            }
                        }
                    }
                    else -> {
                        Column(Modifier.width(contentWidth).heightIn(max=contentHeight)
                            .padding(start=5.dp,end=5.dp,top=3.dp,bottom=5.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically) {
                                Spacer(Modifier.weight(1f))
                                IconButton(onClick={mode("row")},modifier=Modifier.size(32.dp)) {
                                    Icon(Icons.Default.UnfoldLess,"Свернуть в строку",Modifier.size(20.dp))
                                }
                                IconButton(onClick={mode("square")},modifier=Modifier.size(32.dp)) {
                                    Icon(Icons.Default.CloseFullscreen,"Свернуть в квадрат",Modifier.size(20.dp))
                                }
                                IconButton(onClick=::resetLocation,modifier=Modifier.size(32.dp)) {
                                    Icon(Icons.Default.RestartAlt,"Вернуть плеер на исходную позицию",Modifier.size(20.dp))
                                }
                                IconButton(onClick=onClose,modifier=Modifier.size(32.dp)) {
                                    Icon(Icons.Default.Close,"Закрыть и остановить",Modifier.size(20.dp))
                                }
                                Box(Modifier.size(36.dp).then(grip),contentAlignment=Alignment.Center) {
                                    Icon(Icons.Default.DragHandle,"Перетащить плеер",Modifier.size(27.dp))
                                }
                            }
                            Column(Modifier.fillMaxWidth().weight(1f, fill=false)
                                .verticalScroll(rememberScrollState())) {
                                Q7HAyahMiniPlayer(target=target,playback=playback,controller=controller,
                                    prefs=prefs,reciters=reciters,reciterError=reciterError,
                                    selectedReciter=selectedReciter,onReciter=onReciter,
                                    endMode=endMode,onEndMode=onEndMode,onPlayVerse=onPlayVerse)
                                Q7HRangeBelowPlayer(SheetSection.TAFSIR,playback,controller)
                            }
                        }
                    }
                }
            }
        }
    }
    if (personEditor) Q7HPersonReciterEditor(reciters) { personEditor=false }
}
