package app.pantrytracker.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.pantrytracker.DateReading
import app.pantrytracker.DateVote
import app.pantrytracker.TextPiece
import app.pantrytracker.expiryText
import app.pantrytracker.readExpiryDate
import app.pantrytracker.textRows
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text as ReadText
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Reads a printed expiry date with the camera. Pictures are read on the phone and never kept. */
@Composable
fun DateCameraScreen(onClose: () -> Unit, onUse: (Long) -> Unit) {
    val context = LocalContext.current
    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(hasPermission()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    // It may have been allowed in Android's settings.
    LifecycleResumeEffect(Unit) {
        allowed = hasPermission()
        onPauseOrDispose { }
    }

    if (allowed) DateCamera(onClose, onUse) else BigTitleScreen("Read a date", onBack = onClose) {
        item {
            Panel {
                Text("The camera is off for this app. Allow it to read expiry dates from packaging.")
                Text(
                    "Dates are read on your phone. No pictures are saved or sent anywhere.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = { ask.launch(Manifest.permission.CAMERA) }, Modifier.fillMaxWidth()) { Text("Allow camera") }
                TextButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Open Android settings") }
            }
        }
    }
}

/** The part of the picture's height that is read, matching the frame on screen. */
private val readArea = 0.3f..0.7f

@Composable
private fun DateCamera(onClose: () -> Unit, onUse: (Long) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    var found by remember { mutableStateOf<DateReading?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var light by remember { mutableStateOf(false) }
    val vote = remember { DateVote() }
    val camera = remember { LifecycleCameraController(context) }

    DisposableEffect(owner) {
        val recogniser = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        camera.cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
        camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
        // Printed dates are small, so the usual 640 × 480 isn't enough.
        camera.imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(
            ResolutionStrategy(Size(1920, 1440), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
        ).build()
        camera.imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
        camera.setImageAnalysisAnalyzer(ContextCompat.getMainExecutor(context)) { picture ->
            if (found != null) picture.close() else read(
                picture, recogniser::process,
                onText = { rows ->
                    problem = null
                    val reading = readExpiryDate(rows, LocalDate.now())
                    if (found == null && vote.add(reading)) {
                        found = reading
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                },
                onError = {
                    problem = if (it is MlKitException && it.errorCode == MlKitException.UNAVAILABLE)
                        "Getting the text reader ready. This needs internet the first time."
                    else "The text couldn't be read. Try again, or pick the date yourself."
                },
            )
        }
        camera.initializationFuture.addListener({
            // A little zoom lets the phone stay far enough away to focus.
            try { camera.setZoomRatio(1.5f) } catch (_: IllegalStateException) { }
        }, ContextCompat.getMainExecutor(context))
        try {
            camera.bindToLifecycle(owner)
        } catch (_: IllegalStateException) {
            problem = "The camera couldn't be opened."
        }
        onDispose {
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
            recogniser.close()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            { PreviewView(it).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; controller = camera } },
            Modifier.fillMaxSize(),
        )
        Box(
            Modifier.align(Alignment.Center).fillMaxWidth().fillMaxHeight(readArea.endInclusive - readArea.start)
                .padding(horizontal = 24.dp).border(3.dp, Color.White, RoundedCornerShape(26.dp)),
        )
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val buttons = IconButtonDefaults.iconButtonColors(Color.Black.copy(alpha = 0.6f), Color.White)
            IconButton(onClose, colors = buttons) { Icon(Icons.Filled.Close, contentDescription = "Close camera") }
            Surface(
                onClick = { light = !light; camera.enableTorch(light) }, shape = CircleShape,
                color = if (light) Color.White else Color.Black.copy(alpha = 0.6f), contentColor = if (light) Color.Black else Color.White,
            ) {
                Text(
                    if (light) "Light on" else "Light off", Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)) {
            val reading = found
            if (reading == null) Text(
                problem ?: "Hold the printed date inside the frame. Tap the screen to focus, or pinch to zoom.",
                Modifier.background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(26.dp)).padding(20.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = Color.White, textAlign = TextAlign.Center,
            ) else DateFound(
                reading, LocalDate.now().toEpochDay(), onUse = { onUse(reading.day) },
                onRetry = { vote.clear(); found = null },
            )
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
private fun read(
    picture: ImageProxy, process: (InputImage) -> com.google.android.gms.tasks.Task<ReadText>,
    onText: (List<String>) -> Unit, onError: (Exception) -> Unit,
) {
    val image = picture.image ?: return picture.close()
    val input = InputImage.fromMediaImage(image, picture.imageInfo.rotationDegrees)
    // Only what is visible on screen: the preview cuts off the picture's edges, equally on both sides.
    val upright = input.rotationDegrees % 180 == 0
    val seen = picture.cropRect
    val across = if (upright) seen.left..seen.right else seen.top..seen.bottom
    val down = if (upright) seen.top..seen.bottom else seen.left..seen.right
    process(input)
        .addOnSuccessListener { result ->
            onText(
                textRows(
                    result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        val box = line.boundingBox ?: return@mapNotNull null
                        val height = (box.exactCenterY() - down.first) / (down.last - down.first)
                        if (height !in readArea || box.centerX() !in across) null
                        else TextPiece(line.text, box.left, box.top, box.bottom)
                    },
                ),
            )
        }
        .addOnFailureListener(onError)
        .addOnCompleteListener { picture.close() }
}

private val fullDate = DateTimeFormatter.ofPattern("EEE d MMM yyyy")

/** Shows the date that was read. Nothing is filled in until it is accepted. */
@Composable
fun DateFound(reading: DateReading, today: Long, onUse: () -> Unit, onRetry: () -> Unit) {
    Surface(
        shape = cardShape(first = true, last = true), color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(LocalDate.ofEpochDay(reading.day).format(fullDate), style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Text(
                "${expiryText(reading.day, today)}. Read from “${reading.source}”.", textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (reading.doubt != null) Text(reading.doubt, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onRetry, Modifier.weight(1f), colors = quietButton()) { Text("Try again") }
                Button(onUse, Modifier.weight(1f)) { Text("Use this date") }
            }
        }
    }
}
