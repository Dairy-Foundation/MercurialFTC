package dev.frozenmilk.dairy.mercurial.ftc.log

import java.util.function.Consumer
import kotlin.math.cos
import kotlin.math.sin

/**
 * The coordinates drawings use. Both are in inches.
 */
enum class FieldFrame {
    /**
     * Pedro Pathing's: the origin in a corner of the field, from 0 to 144 on each axis.
     */
    PEDRO,

    /**
     * The FTC standard: the origin in the centre of the field, from -72 to 72 on each axis.
     */
    FTC,
}

/**
 * Draws on the field: pass one to a drawing function, and call its methods in order.
 * Coordinates are in inches, in the dashboard log's [DashboardLog.fieldFrame]; angles are in radians.
 *
 * Colours are CSS colours (`"#3F51B5"`, `"red"`). Each method returns the field, so calls chain.
 *
 * A field only records what is drawn: it is turned into an immutable [Drawing] once the drawing
 * function returns, and the dashboard draws that.
 */
class Field internal constructor() {
    private val ops = ArrayList<FieldOp>()

    @IgnorableReturnValue
    fun stroke(color: String) = add(FieldOp.Stroke(color))

    @IgnorableReturnValue
    fun fill(color: String) = add(FieldOp.Fill(color))

    /**
     * The width of lines, in pixels.
     */
    @IgnorableReturnValue
    fun strokeWidth(width: Int) = add(FieldOp.StrokeWidth(width))

    /**
     * The opacity of what is drawn next, from 0 to 1.
     */
    @IgnorableReturnValue
    fun alpha(alpha: Double) = add(FieldOp.Alpha(alpha))

    @IgnorableReturnValue
    fun circle(x: Double, y: Double, radius: Double) = add(FieldOp.Circle(x, y, radius, false))

    @IgnorableReturnValue
    fun fillCircle(x: Double, y: Double, radius: Double) = add(FieldOp.Circle(x, y, radius, true))

    @IgnorableReturnValue
    fun line(x1: Double, y1: Double, x2: Double, y2: Double) = add(FieldOp.Line(x1, y1, x2, y2))

    @IgnorableReturnValue
    fun polyline(xs: DoubleArray, ys: DoubleArray) = add(FieldOp.Points(xs.copyOf(), ys.copyOf(), FieldOp.Shape.POLYLINE))

    @IgnorableReturnValue
    fun polygon(xs: DoubleArray, ys: DoubleArray) = add(FieldOp.Points(xs.copyOf(), ys.copyOf(), FieldOp.Shape.POLYGON))

    @IgnorableReturnValue
    fun fillPolygon(xs: DoubleArray, ys: DoubleArray) =
        add(FieldOp.Points(xs.copyOf(), ys.copyOf(), FieldOp.Shape.FILLED_POLYGON))

    /**
     * A rectangle with its corner at [x], [y].
     */
    @IgnorableReturnValue
    fun rect(x: Double, y: Double, width: Double, height: Double) = add(FieldOp.Rect(x, y, width, height, false))

    @IgnorableReturnValue
    fun fillRect(x: Double, y: Double, width: Double, height: Double) = add(FieldOp.Rect(x, y, width, height, true))

    @IgnorableReturnValue
    @JvmOverloads
    fun text(text: String, x: Double, y: Double, font: String = "16px sans-serif", theta: Double = 0.0) =
        add(FieldOp.Text(text, x, y, font, theta))

    /**
     * A robot at [x], [y] facing [heading]: a circle of [radius], with a line from its centre
     * to its front.
     */
    @IgnorableReturnValue
    @JvmOverloads
    fun robot(x: Double, y: Double, heading: Double, radius: Double = 9.0): Field {
        circle(x, y, radius)
        return line(x, y, x + radius * cos(heading), y + radius * sin(heading))
    }

    /**
     * Everything another drawing draws.
     */
    @IgnorableReturnValue
    fun draw(drawing: Drawing): Field {
        ops.addAll(drawing.ops)
        return this
    }

    private fun add(op: FieldOp): Field {
        ops.add(op)
        return this
    }

    @JvmSynthetic
    internal fun finish() = Drawing(ops.toList())
}

/**
 * Something drawn on the field: immutable, so any process can make one and hand it on.
 */
class Drawing internal constructor(@get:JvmSynthetic internal val ops: List<FieldOp>) {
    companion object {
        /**
         * Draws nothing.
         */
        @JvmField
        val EMPTY = Drawing(emptyList())

        /**
         * Records what [draw] draws.
         */
        @JvmStatic
        fun of(draw: Consumer<Field>): Drawing = Field().also { draw.accept(it) }.finish()
    }
}

/**
 * One recorded drawing call.
 */
internal sealed class FieldOp {
    class Stroke(val color: String) : FieldOp()
    class Fill(val color: String) : FieldOp()
    class StrokeWidth(val width: Int) : FieldOp()
    class Alpha(val alpha: Double) : FieldOp()
    class Circle(val x: Double, val y: Double, val radius: Double, val filled: Boolean) : FieldOp()
    class Line(val x1: Double, val y1: Double, val x2: Double, val y2: Double) : FieldOp()
    class Points(val xs: DoubleArray, val ys: DoubleArray, val shape: Shape) : FieldOp()
    class Rect(val x: Double, val y: Double, val width: Double, val height: Double, val filled: Boolean) : FieldOp()
    class Text(val text: String, val x: Double, val y: Double, val font: String, val theta: Double) : FieldOp()

    enum class Shape { POLYLINE, POLYGON, FILLED_POLYGON }
}
