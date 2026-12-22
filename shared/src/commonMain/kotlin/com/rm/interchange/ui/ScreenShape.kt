package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ScreenShape { Tall, Wide, Square }

/** How the screen is laid out, from the window's size. */
data class ScreenLayout(val shape: ScreenShape, val large: Boolean, val short: Boolean, val narrow: Boolean) {
    /** Square phones get smaller buttons and tighter bars. */
    val compact get() = shape == ScreenShape.Square && !large

    /** The tools go down the side, on a phone on its side and on a tablet. */
    val sideTools get() = large || shape == ScreenShape.Wide
}

fun screenLayout(width: Dp, height: Dp): ScreenLayout {
    val longSide = maxOf(width, height)
    val shortSide = minOf(width, height)
    val shape = when {
        shortSide <= 0.dp -> ScreenShape.Tall
        longSide / shortSide < SQUARE_RATIO && shortSide < LARGE_SHORT -> ScreenShape.Square
        width > height -> ScreenShape.Wide
        else -> ScreenShape.Tall
    }
    return ScreenLayout(shape, large = shortSide >= LARGE_SHORT, short = height < SHORT_HEIGHT, narrow = width < NARROW_WIDTH)
}

/**
 * Whether the desktop's behaviour applies to a window this size: a mouse, and room enough. Anything smaller goes by the
 * phone's layout.
 */
fun isDesktop(width: Dp, height: Dp): Boolean = hasMouse() && desktopRoom(width, height)

/** Room for the desktop's behaviour, give or take the rounding of a scaled size. */
internal fun desktopRoom(width: Dp, height: Dp) = width >= DESKTOP_WIDTH - 0.5.dp && height >= DESKTOP_HEIGHT - 0.5.dp

/** [isDesktop] for the app's window. */
@Composable
fun desktopUi(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { isDesktop(size.width.toDp(), size.height.toDp()) }
}

/** The sizes the interface can be drawn at on desktop, in percent. */
val INTERFACE_SIZES = listOf(80, 90, 100, 110, 125, 150, 175, 200)

/**
 * How big the interface is drawn, in percent, for one asked for at [size] in a window [width] by [height] before it's
 * scaled. Never so big that the window no longer has the desktop's room, so [isDesktop] says the same of the window
 * scaled or not. A window smaller than that goes by the phone's layout, at its own size.
 */
internal fun interfacePercent(size: Int, width: Dp, height: Dp): Int =
    if (!desktopRoom(width, height)) 100 else minOf(size, largestInterface(width, height))

/** The largest size that leaves a window [width] by [height] the desktop's room, in percent. */
internal fun largestInterface(width: Dp, height: Dp): Int = (minOf(width / DESKTOP_WIDTH, height / DESKTOP_HEIGHT) * 100).toInt().coerceAtLeast(100)

/** The density before the interface's size, which the map is drawn at. */
val LocalMapDensity = staticCompositionLocalOf<Density?> { null }

/** [content] with its sizes and text scaled by the interface's [size] where the desktop's behaviour applies. */
@Composable
fun InterfaceSize(size: Int, content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val device = LocalDensity.current
    val percent = with(device) { if (hasMouse()) interfacePercent(size, window.width.toDp(), window.height.toDp()) else 100 }
    val scaled = if (percent == 100) device else Density(device.density * percent / 100f, device.fontScale)
    CompositionLocalProvider(LocalMapDensity provides device, LocalDensity provides scaled, content = content)
}

/** [content] at the map's own size, whatever the interface's is. */
@Composable
fun AtMapSize(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDensity provides (LocalMapDensity.current ?: LocalDensity.current), content = content)

private val DESKTOP_WIDTH = 1000.dp
private val DESKTOP_HEIGHT = 600.dp

/** The squarest ordinary phone is past 1.9 and the square ones are under 1.2. */
private const val SQUARE_RATIO = 1.4f

/** A phone on its side: the tool rail needs its smaller buttons to fit. */
private val SHORT_HEIGHT = 480.dp

/** An upright phone too narrow for the status strip on one line. */
private val NARROW_WIDTH = 420.dp

/** A tablet, the same line as Android's sw600dp. */
private val LARGE_SHORT = 600.dp
