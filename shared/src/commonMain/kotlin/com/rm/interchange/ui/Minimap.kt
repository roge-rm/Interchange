package com.rm.interchange.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rm.interchange.map.View
import com.rm.interchange.map.ViewAt
import com.rm.interchange.map.companyColour
import com.rm.interchange.res.*
import com.rm.interchange.server.GameThread
import com.rm.interchange.sim.World
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/**
 * How the small map lies [width] pixels wide and half as tall: turned as the map is at [turn] and seen from the same
 * side, so what's to the right on one is to the right on the other.
 */
internal class MinimapPlace(mapWidth: Int, mapHeight: Int, turn: Int, val width: Float) {
    private val view = View(mapWidth, mapHeight).apply { turnBy(turn) }
    /** Pixels for a tile's step across; down it's half that. */
    val scale = width / (mapWidth + mapHeight)

    /** The point world point ([x], [y]) is at. */
    fun at(x: Float, y: Float): Offset {
        val vx = view.toViewX(x, y)
        val vy = view.toViewY(x, y)
        return Offset((vx - vy + view.viewHeight) * scale, (vx + vy) * scale / 2)
    }

    /** The world point under [p], or the nearest on the map. */
    fun world(p: Offset): Offset {
        val a = p.x / scale - view.viewHeight
        val b = p.y * 2 / scale
        val vx = ((a + b) / 2).coerceIn(0f, view.viewWidth.toFloat())
        val vy = ((b - a) / 2).coerceIn(0f, view.viewHeight.toFloat())
        return Offset(view.toWorldX(vx, vy), view.toWorldY(vx, vy))
    }

    /** Takes world coordinates to where [at] has them. */
    fun matrix() = Matrix().apply {
        val o = at(0f, 0f)
        val x = at(1f, 0f) - o
        val y = at(0f, 1f) - o
        values[Matrix.ScaleX] = x.x
        values[Matrix.SkewY] = x.y
        values[Matrix.SkewX] = y.x
        values[Matrix.ScaleY] = y.y
        values[Matrix.TranslateX] = o.x
        values[Matrix.TranslateY] = o.y
    }
}

/** What the small map's ground was drawn from, and the ground. */
private class MinimapGround(val key: List<Any>, val place: MinimapPlace, val picture: ImageBitmap)

/** The land, lines, stations and towns of [image] as [place] lays them. Runs off the main thread. */
private fun drawGround(image: MapImage, place: MinimapPlace, density: Density, road: Color, dot: Color, edge: Color): ImageBitmap {
    val w = place.width.toInt()
    val out = ImageBitmap(w, (w + 1) / 2)
    val data = image.data
    CanvasDrawScope().draw(density, LayoutDirection.Ltr, Canvas(out), Size(out.width.toFloat(), out.height.toFloat())) {
        withTransform({ transform(place.matrix()) }) {
            drawImage(image.terrain, dstSize = IntSize(data.terrainWidth * data.terrainStep, data.terrainHeight * data.terrainStep), filterQuality = FilterQuality.Medium)
            for ((_, path) in image.roads) drawPath(path, road, alpha = 0.6f, style = Stroke(0.7.dp.toPx() / place.scale))
            for ((id, path) in image.rail) drawPath(path, if (id >= 0) companyColour(id) else dot, style = Stroke(1.2.dp.toPx() / place.scale))
        }
        for (s in data.stations) drawCircle(companyColour(s.owner), 1.5.dp.toPx(), place.at(s.x, s.y))
        for (t in data.towns) {
            drawCircle(edge, 2.dp.toPx(), place.at(t.x, t.y))
            drawCircle(dot, 1.3.dp.toPx(), place.at(t.x, t.y))
        }
    }
    return out
}

/**
 * The small map in a corner. A click or drag moves the map there. The ground is drawn again only when the land, what's
 * built on it or the turn changes, and the frame of what's on screen on its own as the map moves. [viewport] is the
 * map's size in pixels.
 */
@Composable
internal fun Minimap(runner: GameThread, world: World, view: View, viewport: Size, options: OverviewOptions, onMap: () -> Unit, onHide: () -> Unit, modifier: Modifier = Modifier) {
    val c = LocalColors.current
    val density = LocalDensity.current
    LaunchedEffect(runner, world) {
        while (true) {
            // Counts up with each tile changed.
            if (options.image.value != null && world.touches != options.imageTouches) options.refresh(runner)
            delay(REFRESH_MILLIS)
        }
    }
    // Where the map's looking, a frame at a time and only when it moves.
    var at by remember(view) { mutableStateOf(view.at()) }
    LaunchedEffect(view) { while (true) withFrameNanos { view.at().let { if (it != at) at = it } } }
    val width = with(density) { MINIMAP_WIDTH.roundToPx() }
    var ground by remember { mutableStateOf<MinimapGround?>(null) }
    val image = options.image.value
    val turn = at.turn
    val key = image?.let { listOf(it, turn, width, c.textDim, c.text, c.page, Palette.safe) }
    LaunchedEffect(key) {
        if (key == null || ground?.key == key) return@LaunchedEffect
        ground = withContext(overviewDispatcher) {
            val place = MinimapPlace(view.mapWidth, view.mapHeight, turn, width.toFloat())
            MinimapGround(key, place, drawGround(image, place, density, c.textDim, c.text, c.page))
        }
    }
    val label = stringResource(Res.string.minimap)
    ChromeBox(modifier) {
        Box(Modifier.padding(6.dp).size(MINIMAP_WIDTH, MINIMAP_WIDTH / 2)) {
            Canvas(Modifier.fillMaxSize().graphicsLayer {}.semantics { contentDescription = label }.pointerInput(view) {
                awaitEachGesture {
                    fun go(p: Offset) {
                        val to = MinimapPlace(view.mapWidth, view.mapHeight, view.turn, size.width.toFloat()).world(p)
                        view.focusX = to.x
                        view.focusY = to.y
                    }
                    val down = awaitFirstDown()
                    down.consume()
                    go(down.position)
                    while (true) {
                        val p = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!p.pressed) break
                        p.consume()
                        go(p.position)
                    }
                }
            }) { ground?.let { drawImage(it.picture) } }
            Canvas(Modifier.fillMaxSize().graphicsLayer {}) {
                val g = ground ?: return@Canvas
                val (tl, frame) = frameOn(g.place, at, viewport)
                clipRect {
                    drawRect(c.page, tl, frame, style = Stroke(3.dp.toPx()))
                    drawRect(c.accent, tl, frame, style = Stroke(1.5.dp.toPx()))
                }
            }
            SquareButton(Glyph.Map, stringResource(Res.string.overview_map), CORNER_BUTTON, keys = arrayOf(KeyAction.Map), onClick = onMap)
            Box(Modifier.align(Alignment.TopEnd)) {
                SquareButton(Glyph.Remove, stringResource(Res.string.hide_minimap), CORNER_BUTTON, keys = arrayOf(KeyAction.Minimap), onClick = onHide)
            }
        }
    }
}

/** The top left and size, on the small map, of what a [viewport] shows at [at]. */
internal fun frameOn(place: MinimapPlace, at: ViewAt, viewport: Size): Pair<Offset, Size> {
    val size = Size(viewport.width / at.halfWidth * place.scale, viewport.height / at.halfWidth * place.scale)
    return place.at(at.focusX, at.focusY) - Offset(size.width / 2, size.height / 2) to size
}

/** Whether the small map shows on a window [width] wide: as set, or if never set, where there's room. */
internal fun Settings.showsMinimap(width: Dp) = minimap ?: (width >= MINIMAP_FROM - 0.5.dp)

private val MINIMAP_WIDTH = 256.dp
private val MINIMAP_FROM = 1280.dp
private val CORNER_BUTTON = 26.dp

/** How often the land is looked at for changes. */
private const val REFRESH_MILLIS = 5_000L
