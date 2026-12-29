@file:OptIn(InternalComposeUiApi::class)

package com.isycat.emoshi.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.scene.SingleComposeSceneRenderingScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.DpSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.enableSavedStateHandles
import kotlin.coroutines.CoroutineContext
import kotlin.time.TimeSource
import org.jetbrains.skia.Canvas

/**
 * What one of emoshi's windows shows, drawn by the processor onto a canvas of the window's. Compose's own native window
 * draws through OpenGL, whose driver alone takes more memory than all of emoshi may, and longer to show a small window.
 * [onStale] runs each time it comes to need drawing. The main thread owns it.
 */
internal class Scene(private val onStale: () -> Unit, onPointerIcon: (PointerIcon) -> Unit, content: @Composable () -> Unit) {
    var stale = true
        private set(value) {
            val was = field
            field = value
            if (value && !was) onStale()
        }

    private val information = Information()
    private val owner = DefaultArchitectureComponentsOwner()
    private val recomposer = FrameRecomposer(mainThread) { stale = true }
    private val rendering = SingleComposeSceneRenderingScope { stale = true }
    private val context = object : PlatformContext by PlatformContext.Empty() {
        override val windowInfo get() = information
        override val architectureComponentsOwner get() = owner
        override fun setPointerIcon(pointerIcon: PointerIcon) = onPointerIcon(pointerIcon)
    }
    private val scene: ComposeScene
    private val start = TimeSource.Monotonic.markNow()

    init {
        registerSkikoComposeImplementation()
        scene = CanvasLayersComposeScene(
            frameRecomposer = recomposer, platformContext = context,
            invalidateLayout = rendering::onSceneInvalidation, invalidateDraw = rendering::onSceneInvalidation,
        )
        scene.setContent { content() }
        owner.enableSavedStateHandles()
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    /** Draws all of it on [canvas], [size] large with [scale] pixels per dp. */
    fun draw(canvas: Canvas, size: IntSize, scale: Float) {
        if (scene.size != size) scene.size = size
        if (scene.density.density != scale) scene.density = Density(scale)
        information.containerSize = size
        information.containerDpSize = with(scene.density) { DpSize(size.width.toDp(), size.height.toDp()) }
        stale = false
        canvas.clear(0)
        with(rendering) { scene.render(recomposer, canvas.asComposeCanvas(), start.elapsedNow().inWholeNanoseconds) }
    }

    fun focused(on: Boolean) {
        information.isWindowFocused = on
    }

    fun pointer(
        type: PointerEventType, at: Offset, modifiers: PointerKeyboardModifiers, buttons: PointerButtons, button: PointerButton? = null,
        scroll: Offset = Offset.Zero, nativeEvent: Any? = null,
    ) {
        scene.sendPointerEvent(
            eventType = type, position = at, scrollDelta = scroll, buttons = buttons, keyboardModifiers = modifiers, button = button,
            nativeEvent = nativeEvent,
        )
    }

    fun key(event: KeyEvent): Boolean = scene.sendKeyEvent(event)

    fun close() {
        owner.lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        owner.viewModelStore.clear()
        scene.close()
        recomposer.close()
    }
}

/** Runs coroutines on the main thread, from its loop of messages. */
internal expect val mainThread: CoroutineContext

private class Information : WindowInfo {
    override var isWindowFocused by mutableStateOf(true)
    override var containerSize by mutableStateOf(IntSize.Zero)
    override var containerDpSize by mutableStateOf(DpSize.Zero)
}
