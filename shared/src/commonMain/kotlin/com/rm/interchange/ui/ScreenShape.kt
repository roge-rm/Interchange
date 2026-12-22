package com.rm.interchange.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
fun isDesktop(width: Dp, height: Dp): Boolean = hasMouse() && width >= DESKTOP_WIDTH && height >= DESKTOP_HEIGHT

/** [isDesktop] for the app's window. */
@Composable
fun desktopUi(): Boolean {
    val size = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { isDesktop(size.width.toDp(), size.height.toDp()) }
}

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
