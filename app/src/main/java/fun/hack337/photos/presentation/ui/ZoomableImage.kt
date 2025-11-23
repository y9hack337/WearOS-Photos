package `fun`.hack337.photos.presentation.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import coil.size.Size
import java.io.File

@Composable
fun ZoomableImage(
    previewPath: String,
    fullPath: String,
    isVisible: Boolean,
    scale: Float,
    onScaleChange: (Float) -> Unit,
    focusRequester: FocusRequester? = null
) {
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    val currentScaleState = rememberUpdatedState(scale)
    val localFocusRequester = focusRequester ?: remember { FocusRequester() }

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            offsetX = 0f
            offsetY = 0f
        } else {
            localFocusRequester.requestFocus()
        }
    }
    LaunchedEffect(scale) {
        if (scale > 0.99f && scale < 1.01f) {
            offsetX = 0f
            offsetY = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { containerSize = it }
            .onRotaryScrollEvent {
                val delta = it.verticalScrollPixels / 60f
                val oldScale = currentScaleState.value
                val newScale = (oldScale + delta).coerceIn(0.99f, 10f)

                if (oldScale != newScale) {
                    val ratio = newScale / oldScale
                    offsetX *= ratio
                    offsetY *= ratio
                    onScaleChange(newScale)
                }
                true
            }
            .focusRequester(localFocusRequester)
            .focusable()
            .let { modifier ->
                if (scale > 1.01f || scale < 0.99f) {
                    modifier.pointerInput(Unit) {
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            val oldScale = currentScaleState.value
                            val newScale = (oldScale * zoom).coerceIn(0.1f, 10f)

                            val xRatio = (centroid.x - containerSize.width / 2) - offsetX
                            val yRatio = (centroid.y - containerSize.height / 2) - offsetY
                            val pinchOffsetX = xRatio * (1 - newScale / oldScale)
                            val pinchOffsetY = yRatio * (1 - newScale / oldScale)

                            onScaleChange(newScale)

                            if (newScale > 1.01f || newScale < 0.99f) {
                                val maxX = (newScale - 1) * containerSize.width / 2
                                val maxY = (newScale - 1) * containerSize.height / 2
                                offsetX = (offsetX + pan.x + pinchOffsetX).coerceIn(minOf(-maxX, maxX), maxOf(-maxX, maxX))
                                offsetY = (offsetY + pan.y + pinchOffsetY).coerceIn(minOf(-maxY, maxY), maxOf(-maxY, maxY))
                            }
                        }
                    }
                } else {
                    modifier
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val commonModifier = Modifier
            .fillMaxSize()
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = offsetX,
                translationY = offsetY
            )

        AsyncImage(
            model = File(previewPath),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = commonModifier
        )

        val fullRequest = ImageRequest.Builder(LocalContext.current)
            .data(File(fullPath))
            .size(Size.ORIGINAL)
            .precision(Precision.EXACT)
            .crossfade(false)
            .build()
        if (scale > 1.5f) {
            AsyncImage(
                model = fullRequest,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = commonModifier
            )
        }
    }
}