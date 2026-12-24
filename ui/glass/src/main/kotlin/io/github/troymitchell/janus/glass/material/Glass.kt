// SPDX-License-Identifier: GPL-3.0-only
package io.github.troymitchell.janus.glass.material

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.troymitchell.janus.glass.theme.Janus
import io.github.troymitchell.janus.glass.theme.JanusColors
import io.github.troymitchell.janus.glass.theme.continuousPath
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pieces of glass that are drawn together and flow into each other when they come close. */
@Stable
class GlassGroup internal constructor() {
    internal val pieces = mutableListOf<PieceNode>()
    internal var node: GlassNode? = null

    /** How often the glass was drawn, for the test that nothing is drawn at rest. */
    internal var draws = 0

    internal fun changed() {
        node?.invalidateDraw()
    }
}

@Composable
fun rememberGlassGroup(): GlassGroup = remember { GlassGroup() }

/** Draw the pieces of [group] behind this content. The pieces are somewhere inside it. */
@Composable
fun Modifier.glass(group: GlassGroup, style: GlassStyle, source: GlassSource? = LocalGlassSource.current): Modifier =
    this then GlassElement(
        group,
        style,
        source,
        if (source == null) GlassQuality.SOLID else LocalGlassQuality.current,
        Janus.colors,
        LocalLight.current,
    )

/** A single piece of glass behind this content. */
@Composable
fun Modifier.glass(
    style: GlassStyle,
    radius: Dp,
    tint: Color = Color.Transparent,
    touch: GlassTouch? = null,
    source: GlassSource? = LocalGlassSource.current,
): Modifier {
    val group = rememberGlassGroup()
    return glass(group, style, source).glassPiece(group, radius, tint, touch)
}

/**
 * This content lies on a piece of glass of its own size. [tint] colors the glass; its alpha says how
 * much. With [touch] it swells and gives way under the finger, content and all.
 */
fun Modifier.glassPiece(
    group: GlassGroup,
    radius: Dp,
    tint: Color = Color.Transparent,
    touch: GlassTouch? = null,
): Modifier = this then PieceElement(group, radius, tint, touch)

private data class PieceElement(val group: GlassGroup, val radius: Dp, val tint: Color, val touch: GlassTouch?) :
    ModifierNodeElement<PieceNode>() {
    override fun create() = PieceNode(group, radius, tint, touch)

    override fun update(node: PieceNode) = node.update(group, radius, tint, touch)

    override fun InspectorInfo.inspectableProperties() {
        name = "glassPiece"
    }
}

internal class PieceNode(private var group: GlassGroup, var radius: Dp, var tint: Color, var touch: GlassTouch?) :
    Modifier.Node(), LayoutModifierNode, GlobalPositionAwareModifierNode {
    var coordinates: LayoutCoordinates? = null
        private set

    fun update(group: GlassGroup, radius: Dp, tint: Color, touch: GlassTouch?) {
        if (group !== this.group) {
            this.group.pieces -= this
            this.group.changed()
            this.group = group
            group.pieces += this
        }
        this.radius = radius
        this.tint = tint
        this.touch = touch
        group.changed()
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints)
        val swell = group.node?.style?.swell?.toPx() ?: 0f
        return layout(placeable.width, placeable.height) {
            val touch = touch
            if (touch == null) {
                placeable.place(0, 0)
            } else {
                placeable.placeWithLayer(0, 0) {
                    val scale = touch.scale(Size(placeable.width.toFloat(), placeable.height.toFloat()), swell)
                    scaleX = scale.x
                    scaleY = scale.y
                    translationX = touch.shift.x
                    translationY = touch.shift.y
                }
            }
        }
    }

    override fun onAttach() {
        group.pieces += this
        group.changed()
    }

    override fun onDetach() {
        group.pieces -= this
        coordinates = null
        group.changed()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        group.changed()
    }
}

private data class GlassElement(
    val group: GlassGroup,
    val style: GlassStyle,
    val source: GlassSource?,
    val quality: GlassQuality,
    val colors: JanusColors,
    val light: State<Offset>,
) : ModifierNodeElement<GlassNode>() {
    override fun create() = GlassNode(group, style, source, quality, colors, light)

    override fun update(node: GlassNode) = node.update(group, style, source, quality, colors, light)

    override fun InspectorInfo.inspectableProperties() {
        name = "glass"
        properties["quality"] = quality
    }
}

internal class GlassNode(
    private var group: GlassGroup,
    var style: GlassStyle,
    private var source: GlassSource?,
    private var quality: GlassQuality,
    private var colors: JanusColors,
    private var light: State<Offset>,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var coordinates: LayoutCoordinates? = null

    /** A smaller copy of what is behind, which gets the blur. */
    private var copy: GraphicsLayer? = null

    /** The copy in full size, which gets the shader. */
    private var body: GraphicsLayer? = null
    private var shader: Any? = null

    fun update(
        group: GlassGroup,
        style: GlassStyle,
        source: GlassSource?,
        quality: GlassQuality,
        colors: JanusColors,
        light: State<Offset>,
    ) {
        if (group !== this.group) {
            this.group.node = null
            this.group = group
            group.node = this
        }
        if (source !== this.source) {
            this.source?.detach(this)
            this.source = source
            source?.attach(this)
        }
        this.style = style
        this.quality = quality
        this.colors = colors
        this.light = light
        invalidateDraw()
    }

    override fun onAttach() {
        group.node = this
        source?.attach(this)
    }

    override fun onDetach() {
        group.node = null
        source?.detach(this)
        coordinates = null
        copy?.let(requireGraphicsContext()::releaseGraphicsLayer)
        body?.let(requireGraphicsContext()::releaseGraphicsLayer)
        copy = null
        body = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        this.coordinates = coordinates
        invalidateDraw()
    }

    override fun ContentDrawScope.draw() {
        group.draws++
        val shapes = shapes()
        if (shapes.isNotEmpty()) {
            when {
                quality == GlassQuality.LENS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> lens(shapes)
                quality == GlassQuality.SOLID -> solid(shapes)
                else -> frost(shapes)
            }
        }
        drawContent()
    }

    /** A piece as it is in this frame, in the pixels of the group. */
    private class Shape(
        val box: Rect,
        val radius: Float,
        val tint: Color,
        val glow: Offset,
        val reach: Float,
        val pressure: Float,
    )

    private fun DrawScope.shapes(): List<Shape> {
        val own = coordinates?.takeIf { it.isAttached } ?: return emptyList()
        val swell = style.swell.toPx()
        return group.pieces.mapNotNull { piece ->
            val place = piece.coordinates?.takeIf { it.isAttached } ?: return@mapNotNull null
            val box = own.localBoundingBoxOf(place, clipBounds = false)
            if (box.width < 1f || box.height < 1f) return@mapNotNull null
            val touch = piece.touch
            val scale = touch?.scale(box.size, swell) ?: Offset(1f, 1f)
            val shift = touch?.shift ?: Offset.Zero
            val grown = Rect(
                box.center + shift - Offset(box.width * scale.x, box.height * scale.y) / 2f,
                Size(box.width * scale.x, box.height * scale.y),
            )
            val pressed = touch != null && touch.pressure > 0f
            Shape(
                grown,
                min(piece.radius.toPx(), grown.minDimension / 2),
                piece.tint,
                if (pressed) box.topLeft + shift + touch.at else Offset.Zero,
                max(grown.minDimension, 1f),
                if (pressed) touch.pressure else 0f,
            )
        }.take(MAX_PIECES)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun DrawScope.lens(shapes: List<Shape>) {
        val source = source ?: return
        val own = coordinates ?: return
        val shrink = shrink()
        val area = area(shapes, max(style.shadow.toPx() * 1.6f, style.frost.toPx() * 2))
        val copy = copy(source, own, area, shrink)
        val body = body ?: requireGraphicsContext().createGraphicsLayer().also { body = it }
        body.record(size = IntSize(area.width.roundToInt(), area.height.roundToInt())) {
            scale(shrink, Offset.Zero) { drawLayer(copy) }
        }

        val shader = shader as RuntimeShader? ?: RuntimeShader(GLASS_SHADER).also { shader = it }
        val boxes = FloatArray(MAX_PIECES * 4)
        val forms = FloatArray(MAX_PIECES * 4)
        val stains = FloatArray(MAX_PIECES * 4)
        val touches = FloatArray(MAX_PIECES * 4)
        shapes.forEachIndexed { index, shape ->
            val at = index * 4
            val center = shape.box.center - area.topLeft
            boxes[at] = center.x
            boxes[at + 1] = center.y
            boxes[at + 2] = shape.box.width / 2
            boxes[at + 3] = shape.box.height / 2
            // The corner reaches further along the side than its radius, as far as there is room, and
            // the exponent brings it through the middle of the arc it replaces
            val extent = min(shape.radius * 1.28f, shape.box.minDimension / 2)
            forms[at] = extent
            forms[at + 1] = -ln(2f) / ln(1 - .2929f * shape.radius / extent)
            stains[at] = shape.tint.red
            stains[at + 1] = shape.tint.green
            stains[at + 2] = shape.tint.blue
            stains[at + 3] = shape.tint.alpha
            touches[at] = shape.glow.x - area.left
            touches[at + 1] = shape.glow.y - area.top
            touches[at + 2] = shape.reach
            touches[at + 3] = shape.pressure * if (colors.dark) .22f else .5f
        }
        val room = shapes.minOf { it.box.minDimension } / 2
        val edge = min(style.edge.toPx(), room)
        val tone = if (colors.dark) DarkTone else LightTone
        val light = light.value
        shader.setFloatUniform("box", boxes)
        shader.setFloatUniform("form", forms)
        shader.setFloatUniform("stain", stains)
        shader.setFloatUniform("touch", touches)
        shader.setIntUniform("count", shapes.size)
        shader.setFloatUniform("merge", style.merge.toPx())
        shader.setFloatUniform("lens", edge, edge, style.depth.toPx(), style.dispersion)
        shader.setFloatUniform("zoom", style.zoom)
        shader.setFloatUniform("light", light.x, light.y)
        if (colors.dark) {
            shader.setFloatUniform("rim", 1.dp.toPx(), .62f, .06f, 0f)
            shader.setFloatUniform("shade", 4.dp.toPx(), style.shadow.toPx(), .5f)
        } else {
            shader.setFloatUniform("rim", 1.2f.dp.toPx(), .95f, .05f, .07f)
            shader.setFloatUniform("shade", 5.dp.toPx(), style.shadow.toPx(), .10f)
        }
        if (style.veiled) {
            shader.setFloatUniform("veil", tone.veil.red, tone.veil.green, tone.veil.blue, max(tone.least, style.veil))
            shader.setFloatUniform("bound", tone.bound, if (tone.darkInk) 1f else 0f)
            shader.setFloatUniform("vivid", 1.35f)
        } else {
            shader.setFloatUniform("veil", 1f, 1f, 1f, if (colors.dark) .06f else .12f)
            shader.setFloatUniform("bound", 0f, -1f)
            shader.setFloatUniform("vivid", 1f)
        }
        body.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        body.topLeft = IntOffset(area.left.roundToInt(), area.top.roundToInt())
        drawLayer(body)
    }

    private fun DrawScope.frost(shapes: List<Shape>) {
        val source = source ?: return solid(shapes)
        val own = coordinates ?: return
        val shrink = shrink()
        val area = area(shapes, style.frost.toPx() * 2)
        val copy = copy(source, own, area, shrink)
        val tone = if (colors.dark) DarkTone else LightTone
        shapes.forEach { shape ->
            val path = continuousPath(shape.box, shape.radius)
            shadow(shape)
            clipPath(path) {
                translate(area.left, area.top) { scale(shrink, Offset.Zero) { drawLayer(copy) } }
                // The light of a touch lies below the veil and the tint, which have to keep the text readable
                drawRect(Color.White, shape.box.topLeft, shape.box.size, alpha = .4f * shape.pressure.coerceIn(0f, 1f))
                if (style.veiled) drawRect(tone.veil, shape.box.topLeft, shape.box.size, alpha = tone.constant)
                drawRect(shape.tint, shape.box.topLeft, shape.box.size)
            }
            rim(shape)
        }
    }

    private fun DrawScope.solid(shapes: List<Shape>) = shapes.forEach { shape ->
        shadow(shape)
        val path = continuousPath(shape.box, shape.radius)
        if (style.veiled) drawPath(path, colors.solidGlass) else drawPath(path, colors.ink, alpha = .10f)
        drawPath(path, shape.tint)
        drawPath(path, colors.ink, alpha = .05f * shape.pressure.coerceIn(0f, 1f))
        rim(shape)
    }

    /** Around the shape only: under glass it would show through. */
    private fun DrawScope.shadow(
        shape: Shape,
    ): Unit = clipPath(continuousPath(shape.box, shape.radius), ClipOp.Difference) {
        drawIntoCanvas { canvas ->
            val paint = Paint()
            val strength = if (colors.dark) .5f else .12f
            paint.color = Color.Black.copy(alpha = strength)
            paint.nativePaint.maskFilter =
                BlurMaskFilter(this@GlassNode.style.shadow.toPx() * .6f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawPath(continuousPath(shape.box.translate(0f, 5.dp.toPx()), shape.radius), paint)
        }
    }

    private fun DrawScope.rim(shape: Shape) {
        val width = 1.dp.toPx()
        val strength = if (colors.dark) .34f else .9f
        val light = light.value * (shape.box.minDimension / 2)
        val brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = strength),
            .5f to Color.White.copy(alpha = strength * .25f),
            1f to Color.White.copy(alpha = strength * .6f),
            start = shape.box.center + light,
            end = shape.box.center - light,
        )
        drawPath(continuousPath(shape.box.deflate(width / 2), shape.radius - width / 2), brush, style = Stroke(width))
        if (!colors.dark) {
            drawPath(continuousPath(shape.box, shape.radius), colors.ink, alpha = .08f, style = Stroke(width / 2))
        }
    }

    /** By how much the copy is smaller. The blur hides it. */
    private fun DrawScope.shrink(): Float = when {
        style.frost.toPx() >= 24 -> 4f
        style.frost.toPx() >= 6 -> 2f
        else -> 1f
    }

    /**
     * What the layers cover: the pieces and [around] them. In steps, so that a piece that moves or
     * swells does not make new textures in every frame.
     */
    private fun area(shapes: List<Shape>, around: Float): Rect {
        var all = shapes.first().box
        shapes.forEach {
            all =
                Rect(
                    min(all.left, it.box.left),
                    min(all.top, it.box.top),
                    max(all.right, it.box.right),
                    max(all.bottom, it.box.bottom),
                )
        }
        all = all.inflate(around)
        val left = floor(all.left / STEP) * STEP
        val top = floor(all.top / STEP) * STEP
        return Rect(
            left,
            top,
            left + ceil((all.right - left) / STEP) * STEP,
            top + ceil((all.bottom - top) / STEP) * STEP,
        )
    }

    private fun DrawScope.copy(source: GlassSource, own: LayoutCoordinates, area: Rect, shrink: Float): GraphicsLayer {
        val copy = copy ?: requireGraphicsContext().createGraphicsLayer().also { copy = it }
        copy.record(size = IntSize(ceil(area.width / shrink).toInt(), ceil(area.height / shrink).toInt())) {
            source.drawBase(this)
            scale(1 / shrink, Offset.Zero) { translate(-area.left, -area.top) { source.drawFor(this, own) } }
        }
        val blur = style.frost.toPx() / shrink
        copy.renderEffect = if (blur > 0f) BlurEffect(blur, blur, TileMode.Clamp) else null
        copy.clip = true
        return copy
    }

    private companion object {
        const val STEP = 32f
    }
}
