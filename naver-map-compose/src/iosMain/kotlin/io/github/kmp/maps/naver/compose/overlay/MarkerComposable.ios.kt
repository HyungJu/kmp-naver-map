@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    kotlinx.cinterop.ExperimentalForeignApi::class,
)

package io.github.kmp.maps.naver.compose.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionLocalContext
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import cocoapods.NMapsMap.NMFOverlayImage
import io.github.kmp.maps.naver.compose.internal.toUIImage
import org.jetbrains.skiko.currentNanoTime

/**
 * iOS에서 Composable 콘텐츠를 Compose 오프스크린 scene으로 렌더링해
 * 마커 아이콘용 [OverlayImage]로 변환합니다.
 */
@Composable
actual fun MarkerComposable(content: @Composable () -> Unit): OverlayImage? {
    return rememberComposableMarkerSnapshot(content)?.image ?: OverlayImage.DEFAULT
}

@Composable
internal actual fun rememberComposableMarkerSnapshot(
    content: @Composable () -> Unit,
): ComposableMarkerSnapshot? {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val compositionLocals = currentCompositionLocalContext
    val currentContent by rememberUpdatedState(content)

    return remember(
        density,
        layoutDirection,
        compositionLocals,
        content,
    ) {
        renderComposableMarkerSnapshot(
            density = density,
            layoutDirection = layoutDirection,
            compositionLocals = compositionLocals,
            content = currentContent,
        )
    }
}

private fun renderComposableMarkerSnapshot(
    density: Density,
    layoutDirection: LayoutDirection,
    compositionLocals: CompositionLocalContext,
    content: @Composable () -> Unit,
): ComposableMarkerSnapshot? {
    val size = measureComposableContent(
        density = density,
        layoutDirection = layoutDirection,
        compositionLocals = compositionLocals,
        content = content,
    ) ?: return null

    val image = runCatching {
        withScene(
            ImageComposeScene(
            width = size.width,
            height = size.height,
            density = density,
            layoutDirection = layoutDirection,
            )
        ) { scene ->
            scene.constraints = Constraints.fixed(size.width, size.height)
            scene.setContent {
                CompositionLocalProvider(compositionLocals) {
                    content()
                }
            }
            scene.renderUntilStable().toUIImage()
        }
    }.getOrNull() ?: return null

    val scale = density.density.takeIf { it > 0f } ?: 1f
    return ComposableMarkerSnapshot(
        image = OverlayImage(NMFOverlayImage.overlayImageWithImage(image)),
        width = size.width / scale,
        height = size.height / scale,
    )
}

private fun measureComposableContent(
    density: Density,
    layoutDirection: LayoutDirection,
    compositionLocals: CompositionLocalContext,
    content: @Composable () -> Unit,
): IntSize? = runCatching {
    withScene(
        ImageComposeScene(
            width = 1,
            height = 1,
            density = density,
            layoutDirection = layoutDirection,
        )
    ) { scene ->
        scene.constraints = Constraints()
        scene.setContent {
            CompositionLocalProvider(compositionLocals) {
                content()
            }
        }
        scene.renderUntilStable()
        scene.calculateContentSize().sanitized()
    }
}.getOrNull()

private inline fun <R> withScene(
    scene: ImageComposeScene,
    block: (ImageComposeScene) -> R,
): R {
    return try {
        block(scene)
    } finally {
        scene.close()
    }
}

private fun ImageComposeScene.renderUntilStable(maxFrames: Int = 4): org.jetbrains.skia.Image {
    var rendered = render(currentNanoTime())
    repeat(maxFrames - 1) {
        if (!hasInvalidations()) return rendered
        rendered = render(currentNanoTime())
    }
    return rendered
}

private fun IntSize.sanitized(): IntSize {
    return IntSize(
        width = width.coerceAtLeast(1),
        height = height.coerceAtLeast(1),
    )
}
