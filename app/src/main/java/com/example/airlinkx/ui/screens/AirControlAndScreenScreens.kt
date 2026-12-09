package com.example.airlinkx.ui.screens

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.airlinkx.action.WorkspaceCommand
import com.example.airlinkx.core.domain.AirActionType
import com.example.airlinkx.core.i18n.LocalAppStrings
import com.example.airlinkx.data.db.ScreenshotRecordEntity
import com.example.airlinkx.pointer.AirPointerState
import com.example.airlinkx.screen.AnnotationStroke
import com.example.airlinkx.screen.ScreenshotEditor
import com.example.airlinkx.ui.components.AirPointerOverlay
import com.example.airlinkx.ui.components.GlassCard
import com.example.airlinkx.ui.components.SectionHeader
import com.example.airlinkx.ui.components.StatusPill
import com.example.ui.theme.Cyan400
import com.example.ui.theme.Navy850
import com.example.ui.theme.Navy950
import com.example.ui.theme.Rose400
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val ANNOTATION_PREVIEW_STROKE = Stroke(width = 6f)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AirControlScreen(
    pointerState: AirPointerState,
    mediaDeckStatus: String,
    workspaceCommands: SharedFlow<WorkspaceCommand>,
    onCalibratePointer: () -> Unit,
    onTriggerGrabshot: () -> Unit,
    onManualMediaAction: (AirActionType, String) -> Unit
) {
    val s = LocalAppStrings.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var activePage by remember { mutableIntStateOf(1) }
    var targetClickCount by remember { mutableIntStateOf(0) }
    var longPressCount by remember { mutableIntStateOf(0) }
    var pointerInteractionStatus by remember { mutableStateOf("Pinch to click • Hold to long-press / drag") }

    LaunchedEffect(workspaceCommands) {
        workspaceCommands.collect { cmd ->
            when (cmd) {
                is WorkspaceCommand.Scroll -> {
                    val current = listState.firstVisibleItemIndex
                    val target = if (cmd.deltaY > 0) (current + 2).coerceAtMost(29) else (current - 2).coerceAtLeast(0)
                    scope.launch { listState.animateScrollToItem(target) }
                }
                is WorkspaceCommand.PageMove -> {
                    activePage = if (cmd.forward) (activePage + 1).coerceAtMost(10) else (activePage - 1).coerceAtLeast(1)
                }
                is WorkspaceCommand.PointerClick -> {
                    targetClickCount++
                    pointerInteractionStatus = "Pinch click at (${(cmd.x * 100).toInt()}%, ${(cmd.y * 100).toInt()}%)"
                }
                is WorkspaceCommand.PointerLongPress -> {
                    longPressCount++
                    pointerInteractionStatus = "Long press #$longPressCount at (${(cmd.x * 100).toInt()}%, ${(cmd.y * 100).toInt()}%)"
                }
                is WorkspaceCommand.PointerDrag -> {
                    pointerInteractionStatus = "Drag update → (${(cmd.x * 100).toInt()}%, ${(cmd.y * 100).toInt()}%)"
                }
                else -> Unit
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SectionHeader(
                    title = s.airControlTitle,
                    subtitle = s.pinchToClickHint,
                    icon = Icons.Default.Gesture,
                    trailing = {
                        StatusPill(label = s.airPointerActive, active = pointerState.visible, activeColor = Cyan400)
                    }
                )

                // Interactive Pointer + Media Deck Row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    maxItemsInEachRow = 2
                ) {
                    GlassCard(modifier = Modifier.weight(1f).widthIn(min = 280.dp), accentBorder = true) {
                        SectionHeader(title = s.mediaDeckTitle, icon = Icons.Default.MusicNote)
                        Spacer(Modifier.height(8.dp))
                        Text(mediaDeckStatus, style = MaterialTheme.typography.bodyLarge, color = Cyan400)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconButton(onClick = { onManualMediaAction(AirActionType.MEDIA_PREVIOUS_TRACK, "Prev") }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous")
                            }
                            IconButton(onClick = { onManualMediaAction(AirActionType.MEDIA_TOGGLE_PLAY_PAUSE, "Play/Pause") }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Play/Pause")
                            }
                            IconButton(onClick = { onManualMediaAction(AirActionType.MEDIA_PAUSE, "Pause") }) {
                                Icon(Icons.Default.Pause, contentDescription = "Pause")
                            }
                            IconButton(onClick = { onManualMediaAction(AirActionType.MEDIA_NEXT_TRACK, "Next") }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onCalibratePointer, modifier = Modifier.testTag("calibrate_pointer_btn")) {
                                Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Calibrate Pointer")
                            }
                            OutlinedButton(onClick = onTriggerGrabshot, modifier = Modifier.testTag("air_control_grabshot_btn")) {
                                Icon(Icons.Default.Screenshot, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Grabshot")
                            }
                        }
                    }

                    GlassCard(modifier = Modifier.weight(1f).widthIn(min = 280.dp)) {
                        Text("Air Pointer Target & Page Deck", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Cursor: (${(pointerState.x * 100).toInt()}%, ${(pointerState.y * 100).toInt()}%) • Page $activePage/10 • Clicks: $targetClickCount • Holds: $longPressCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = Cyan400
                        )
                        Text(
                            text = pointerInteractionStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { targetClickCount++ },
                                colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                                modifier = Modifier.testTag("pointer_target_btn")
                            ) {
                                Text("Pinch Target ($targetClickCount)", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = { activePage = (activePage % 10) + 1 }) {
                                Text("Next Page")
                            }
                        }
                    }
                }

                // Real In-App Air Scroll Workspace Feed
                GlassCard {
                    SectionHeader(title = s.scrollTestFeedTitle, icon = Icons.Default.Gesture)
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.background)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(30) { idx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Workspace Feed Entry #${idx + 1}", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "Page $activePage",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        AirPointerOverlay(pointer = pointerState)
    }
}

@Composable
fun ScreenshotWorkspaceScreen(
    screenshots: List<ScreenshotRecordEntity>,
    isRecording: Boolean,
    onCaptureScreenshot: () -> Unit,
    onToggleRecording: () -> Unit,
    onRotate: (ScreenshotRecordEntity) -> Unit,
    onCropCenter: (ScreenshotRecordEntity) -> Unit,
    onAnnotate: (ScreenshotRecordEntity, List<AnnotationStroke>) -> Unit,
    onSaveToGallery: (ScreenshotRecordEntity) -> Unit,
    onDelete: (ScreenshotRecordEntity) -> Unit,
    onStageForTransfer: (File) -> Unit
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var selected by remember(screenshots) { mutableStateOf(screenshots.firstOrNull()) }
    var annotationMode by remember { mutableStateOf(false) }
    val strokes = remember(selected?.id) { mutableStateListOf<AnnotationStroke>() }
    var activePoints by remember(selected?.id) { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var imageVersion by remember { mutableIntStateOf(0) }
    val drawPath = remember { Path() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 980.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SectionHeader(
                title = s.screenshotWorkspaceTitle,
                icon = Icons.Default.Screenshot,
                trailing = {
                    if (isRecording) {
                        StatusPill(label = s.recordingActive, active = true, activeColor = Rose400)
                    }
                }
            )

            // Capture & Recording Action Bar
            GlassCard(accentBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onCaptureScreenshot,
                        colors = ButtonDefaults.buttonColors(containerColor = Cyan400, contentColor = Navy950),
                        modifier = Modifier.weight(1f).testTag("capture_screenshot_btn")
                    ) {
                        Icon(Icons.Default.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.captureScreenshot, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = onToggleRecording,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) Rose400 else Navy850,
                            contentColor = if (isRecording) Navy950 else Cyan400
                        ),
                        modifier = Modifier.weight(1f).testTag("toggle_recording_btn")
                    ) {
                        Icon(
                            if (isRecording) Icons.Default.Stop else Icons.Default.RadioButtonChecked,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRecording) s.stopRecording else s.startRecording)
                    }
                }
            }

            // Editor / Preview Panel
            val current = selected
            if (current != null) {
                val file = remember(current.filePath) { File(current.filePath) }
                GlassCard {
                    Text(current.fileName, style = MaterialTheme.typography.titleMedium, color = Cyan400)
                    Spacer(Modifier.height(10.dp))
                    if (!current.isVideoRecording && file.exists()) {
                        val bmp by produceState<ImageBitmap?>(initialValue = null, current.filePath, imageVersion) {
                            value = withContext(Dispatchers.IO) {
                                ScreenshotEditor.decodeSampledPreview(file, 1080)?.asImageBitmap()
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Navy950)
                                .pointerInput(annotationMode) {
                                    if (!annotationMode) return@pointerInput
                                    detectDragGestures(
                                        onDragStart = { pos ->
                                            activePoints = listOf((pos.x / size.width) to (pos.y / size.height))
                                        },
                                        onDrag = { change, _ ->
                                            activePoints = activePoints + (
                                                (change.position.x / size.width).coerceIn(0f, 1f) to
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                )
                                        },
                                        onDragEnd = {
                                            if (activePoints.size >= 2) {
                                                strokes.add(AnnotationStroke(activePoints))
                                            }
                                            activePoints = emptyList()
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val loadedBmp = bmp
                            if (loadedBmp != null) {
                                Image(
                                    bitmap = loadedBmp,
                                    contentDescription = current.fileName,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    for (st in strokes) {
                                        val pts = st.normalizedPoints
                                        if (pts.size >= 2) {
                                            drawPath.reset()
                                            drawPath.moveTo(pts[0].first * size.width, pts[0].second * size.height)
                                            for (i in 1 until pts.size) {
                                                drawPath.lineTo(pts[i].first * size.width, pts[i].second * size.height)
                                            }
                                            drawPath(drawPath, Cyan400, style = ANNOTATION_PREVIEW_STROKE)
                                        }
                                    }
                                    if (activePoints.size >= 2) {
                                        drawPath.reset()
                                        drawPath.moveTo(activePoints[0].first * size.width, activePoints[0].second * size.height)
                                        for (i in 1 until activePoints.size) {
                                            drawPath.lineTo(activePoints[i].first * size.width, activePoints[i].second * size.height)
                                        }
                                        drawPath(drawPath, Cyan400, style = ANNOTATION_PREVIEW_STROKE)
                                    }
                                }
                            } else {
                                CircularProgressIndicator(color = Cyan400)
                            }
                        }
                    } else {
                        Text(
                            text = if (current.isVideoRecording) "MP4 Recording ready: ${file.absolutePath}" else "File not found on disk",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!current.isVideoRecording && file.exists()) {
                            OutlinedButton(onClick = { onRotate(current); imageVersion++ }) {
                                Icon(Icons.Default.RotateRight, contentDescription = s.rotate, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.rotate)
                            }
                            OutlinedButton(onClick = { onCropCenter(current); imageVersion++ }) {
                                Icon(Icons.Default.Crop, contentDescription = s.crop, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.crop)
                            }
                            OutlinedButton(onClick = {
                                if (annotationMode && strokes.isNotEmpty()) {
                                    onAnnotate(current, strokes.toList())
                                    strokes.clear()
                                    imageVersion++
                                }
                                annotationMode = !annotationMode
                            }) {
                                Icon(Icons.Default.Draw, contentDescription = s.annotate, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(if (annotationMode) s.save else s.annotate)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!current.isVideoRecording && file.exists()) {
                            OutlinedButton(onClick = { onSaveToGallery(current) }) {
                                Icon(Icons.Default.Save, contentDescription = s.save, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.save)
                            }
                        }
                        if (file.exists()) {
                            OutlinedButton(onClick = {
                                val mime = if (current.isVideoRecording) "video/mp4" else "image/png"
                                context.startActivity(Intent.createChooser(ScreenshotEditor.createShareIntent(context, file, mime), s.share))
                            }) {
                                Icon(Icons.Default.Share, contentDescription = s.share, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(s.share)
                            }
                            OutlinedButton(onClick = { onStageForTransfer(file) }) {
                                Text(s.grabForTransfer)
                            }
                        }
                        IconButton(onClick = { onDelete(current); selected = null }) {
                            Icon(Icons.Default.Delete, contentDescription = s.delete, tint = Rose400)
                        }
                    }
                }
            } else {
                GlassCard {
                    Text(s.noItemsYet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // History Strip
            if (screenshots.isNotEmpty()) {
                GlassCard {
                    Text("Recent Captures (${screenshots.size})", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    screenshots.forEach { rec ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (selected?.id == rec.id) Cyan400 else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(rec.fileName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { selected = rec }) { Text("Open") }
                        }
                    }
                }
            }
        }
    }
}
