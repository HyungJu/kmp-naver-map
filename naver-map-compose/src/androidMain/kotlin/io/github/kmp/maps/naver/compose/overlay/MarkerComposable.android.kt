package io.github.kmp.maps.naver.compose.overlay

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import kotlin.math.max
import com.naver.maps.map.overlay.OverlayImage as NativeOverlayImage
import kotlinx.coroutines.delay

private val measureSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
private data class RenderedMarkerBitmap(
    val bitmap: Bitmap,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Android에서 Composable 콘텐츠를 마커 아이콘용 [OverlayImage]로 렌더링합니다.
 */
@Composable
actual fun MarkerComposable(content: @Composable () -> Unit): OverlayImage? {
    return rememberComposableMarkerSnapshot(content)?.image ?: OverlayImage.DEFAULT
}

@Composable
internal actual fun rememberComposableMarkerSnapshot(
    content: @Composable () -> Unit,
): ComposableMarkerSnapshot? {
    val parent = LocalView.current as? ViewGroup ?: return null
    val density = LocalDensity.current
    val compositionContext = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)
    var snapshot by remember { mutableStateOf<ComposableMarkerSnapshot?>(null) }

    LaunchedEffect(currentContent, parent, compositionContext, density.density) {
        repeat(4) { attempt ->
            withFrameNanos { }
            try {
                if (!parent.isAttachedToWindow) {
                    delay(8L shl attempt)
                    return@repeat
                }
                val rendered = renderComposableToBitmap(
                    parent = parent,
                    compositionContext = compositionContext,
                    content = currentContent,
                )
                if (rendered.bitmap.hasVisiblePixel()) {
                    snapshot = rendered.toSnapshot(density)
                    return@LaunchedEffect
                }
            } catch (_: Throwable) {
                // ignore and retry
            }
            delay(8L shl attempt)
        }

        snapshot = null
    }

    return snapshot
}

private fun renderComposableToBitmap(
    parent: ViewGroup,
    compositionContext: androidx.compose.runtime.CompositionContext,
    content: @Composable () -> Unit,
): RenderedMarkerBitmap {
    val composeView = ComposeView(parent.context).apply {
        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        setParentCompositionContext(compositionContext)
        setContent(content)
    }
    parent.addView(composeView)

    return try {
        val fakeCanvas = Canvas()
        composeView.draw(fakeCanvas)

        composeView.measure(measureSpec, measureSpec)
        val measuredWidth = composeView.measuredWidth.coerceAtLeast(1)
        val measuredHeight = composeView.measuredHeight.coerceAtLeast(1)
        composeView.layout(0, 0, measuredWidth, measuredHeight)

        val bitmap = Bitmap.createBitmap(measuredWidth, measuredHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeView.draw(canvas)

        RenderedMarkerBitmap(
            bitmap = bitmap,
            widthPx = measuredWidth,
            heightPx = measuredHeight,
        )

    } finally {
        parent.removeView(composeView)
    }
}

private fun RenderedMarkerBitmap.toSnapshot(density: Density): ComposableMarkerSnapshot {
    val scale = density.density.takeIf { it > 0f } ?: 1f
    return ComposableMarkerSnapshot(
        image = OverlayImage(NativeOverlayImage.fromBitmap(bitmap)),
        width = widthPx / scale,
        height = heightPx / scale,
    )
}

private fun Bitmap.hasVisiblePixel(): Boolean {
    if (width <= 0 || height <= 0) return false
    val stepX = max(1, width / 8)
    val stepY = max(1, height / 8)
    for (y in 0 until height step stepY) {
        for (x in 0 until width step stepX) {
            if ((getPixel(x, y) ushr 24) > 0) return true
        }
    }
    return false
}
