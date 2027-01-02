package com.fatiguelab.app.domain.musclemap

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** SVG path koordinatı (viewBox uzayında). */
data class SvgPoint(val x: Float, val y: Float)

/** Eksen hizalı sınır kutusu. */
data class SvgBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float,
) {
    val width: Float get() = maxX - minX
    val height: Float get() = maxY - minY
    val area: Float get() = (width * height).coerceAtLeast(0f)
    val isValid: Boolean get() = maxX >= minX && maxY >= minY
}

/** Ayrıştırılmış SVG path komutu (yalnızca desteklenen mutlak biçimler). */
sealed interface SvgPathCommand {
    data class MoveTo(val x: Float, val y: Float) : SvgPathCommand
    data class LineTo(val x: Float, val y: Float) : SvgPathCommand
    data class CubicTo(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val x: Float,
        val y: Float,
    ) : SvgPathCommand

    data object Close : SvgPathCommand
}

/**
 * Android/Compose bağımlılığı olmayan hafif SVG path ayrıştırıcı.
 *
 * Jsplice/MuscleMap vektörleri `M`, `L`, `C`, `Z` komutlarını kullanır; parser
 * bunlara ek olarak `H`, `V`, `S`, `Q`, `T`, `A` komutlarını ve küçük harfli
 * göreli biçimlerini de destekler. `Q`/`T`/`A` eşdeğer kübik Bézier'e
 * dönüştürülür.
 *
 * [flattenedSubpaths] hit-test ve sınır hesabı için eğrileri sabit adımda
 * örnekleyerek kapalı poligonlara çevirir. Doluluk SVG varsayılanı olan
 * nonzero winding kuralını kullanır; aynı yönde örtüşen alt yollar delik
 * sayılmaz, ters sarımlı iç yollar delik olarak kalır.
 */
class SvgPath private constructor(
    val data: String,
    val commands: List<SvgPathCommand>,
    val flattenedSubpaths: List<List<SvgPoint>>,
    val bounds: SvgBounds,
) {
    /** Nokta path'in dolu bölgesinin içinde mi? (nonzero winding kuralı) */
    fun contains(x: Float, y: Float): Boolean {
        if (!bounds.isValid) return false
        if (x < bounds.minX || x > bounds.maxX || y < bounds.minY || y > bounds.maxY) return false
        var winding = 0
        for (polygon in flattenedSubpaths) {
            if (polygon.size < 2) continue
            winding += windingNumber(polygon, x, y)
        }
        return winding != 0
    }

    /** Noktadan path kenarlarına en kısa Öklid uzaklığı; içerideyse 0. */
    fun distanceTo(x: Float, y: Float): Float {
        if (contains(x, y)) return 0f
        var best = Float.POSITIVE_INFINITY
        for (polygon in flattenedSubpaths) {
            if (polygon.size < 2) continue
            var previous = polygon.last()
            for (point in polygon) {
                val distance = distanceToSegment(x, y, previous, point)
                if (distance < best) best = distance
                previous = point
            }
        }
        return best
    }

    private fun windingNumber(polygon: List<SvgPoint>, x: Float, y: Float): Int {
        var winding = 0
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[j]
            val b = polygon[i]
            if (a.y <= y) {
                if (b.y > y && isLeft(a, b, x, y) > 0f) winding++
            } else if (b.y <= y && isLeft(a, b, x, y) < 0f) {
                winding--
            }
            j = i
        }
        return winding
    }

    private fun isLeft(a: SvgPoint, b: SvgPoint, x: Float, y: Float): Float =
        (b.x - a.x) * (y - a.y) - (x - a.x) * (b.y - a.y)

    private fun distanceToSegment(px: Float, py: Float, a: SvgPoint, b: SvgPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared <= 1e-9f) return hypot(px - a.x, py - a.y)
        val t = (((px - a.x) * dx + (py - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
        val projX = a.x + t * dx
        val projY = a.y + t * dy
        return hypot(px - projX, py - projY)
    }

    companion object {
        private const val DEFAULT_CURVE_STEPS = 8

        /**
         * SVG path metnini ayrıştırır. Boş veya geçersiz veride
         * [IllegalArgumentException] fırlatır.
         */
        fun parse(data: String, curveSteps: Int = DEFAULT_CURVE_STEPS): SvgPath {
            val trimmed = data.trim()
            require(trimmed.isNotEmpty()) { "SVG path verisi boş" }
            val steps = curveSteps.coerceIn(1, 32)
            val tokens = tokenize(trimmed)
            require(tokens.isNotEmpty()) { "SVG path verisi komut içermiyor" }

            val commands = ArrayList<SvgPathCommand>()
            var index = 0
            var current = SvgPoint(0f, 0f)
            var subpathStart = SvgPoint(0f, 0f)
            var lastCubicControl: SvgPoint? = null
            var lastQuadControl: SvgPoint? = null
            var previousCommand = ' '

            fun nextNumber(): Float {
                require(index < tokens.size) { "SVG komutu eksik parametre: $previousCommand" }
                val token = tokens[index++]
                return token.toFloatOrNull() ?: throw IllegalArgumentException("Sayı bekleniyordu: $token")
            }

            fun nextFlag(): Boolean {
                val value = nextNumber()
                require(value == 0f || value == 1f) { "SVG yay bayrağı 0 veya 1 olmalı: $value" }
                return value == 1f
            }

            fun readPointPair(): SvgPoint {
                val x = nextNumber()
                val y = nextNumber()
                return SvgPoint(x, y)
            }

            while (index < tokens.size) {
                val token = tokens[index]
                val command: Char
                if (token.length == 1 && token[0].isLetter()) {
                    command = token[0]
                    index++
                } else {
                    // M/m sonrası yinelenen koordinatlar L/l, diğerlerinde aynı komut.
                    check(previousCommand != ' ') { "SVG path komutla başlamalı" }
                    command = when (previousCommand) {
                        'M' -> 'L'
                        'm' -> 'l'
                        'Z', 'z' -> throw IllegalArgumentException("Z komutundan sonra koordinat geçersiz")
                        else -> previousCommand
                    }
                }
                val relative = command.isLowerCase()
                val upper = command.uppercaseChar()
                when (upper) {
                    'M' -> {
                        val point = readPointPair()
                        val target = if (relative) {
                            SvgPoint(current.x + point.x, current.y + point.y)
                        } else {
                            point
                        }
                        commands.add(SvgPathCommand.MoveTo(target.x, target.y))
                        current = target
                        subpathStart = target
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    'L' -> {
                        val point = readPointPair()
                        val target = if (relative) {
                            SvgPoint(current.x + point.x, current.y + point.y)
                        } else {
                            point
                        }
                        commands.add(SvgPathCommand.LineTo(target.x, target.y))
                        current = target
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    'H' -> {
                        val value = nextNumber()
                        val target = SvgPoint(if (relative) current.x + value else value, current.y)
                        commands.add(SvgPathCommand.LineTo(target.x, target.y))
                        current = target
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    'V' -> {
                        val value = nextNumber()
                        val target = SvgPoint(current.x, if (relative) current.y + value else value)
                        commands.add(SvgPathCommand.LineTo(target.x, target.y))
                        current = target
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    'C' -> {
                        val c1 = readPointPair()
                        val c2 = readPointPair()
                        val end = readPointPair()
                        val absC1 = if (relative) SvgPoint(current.x + c1.x, current.y + c1.y) else c1
                        val absC2 = if (relative) SvgPoint(current.x + c2.x, current.y + c2.y) else c2
                        val absEnd = if (relative) SvgPoint(current.x + end.x, current.y + end.y) else end
                        commands.add(
                            SvgPathCommand.CubicTo(
                                absC1.x, absC1.y, absC2.x, absC2.y, absEnd.x, absEnd.y,
                            ),
                        )
                        current = absEnd
                        lastCubicControl = absC2
                        lastQuadControl = null
                    }

                    'S' -> {
                        val c2 = readPointPair()
                        val end = readPointPair()
                        val c1 = if (previousCommand.uppercaseChar() == 'C' || previousCommand.uppercaseChar() == 'S') {
                            lastCubicControl?.let { SvgPoint(2f * current.x - it.x, 2f * current.y - it.y) } ?: current
                        } else {
                            current
                        }
                        val absC2 = if (relative) SvgPoint(current.x + c2.x, current.y + c2.y) else c2
                        val absEnd = if (relative) SvgPoint(current.x + end.x, current.y + end.y) else end
                        commands.add(
                            SvgPathCommand.CubicTo(
                                c1.x, c1.y, absC2.x, absC2.y, absEnd.x, absEnd.y,
                            ),
                        )
                        current = absEnd
                        lastCubicControl = absC2
                        lastQuadControl = null
                    }

                    'Q' -> {
                        val control = readPointPair()
                        val end = readPointPair()
                        val absControl = if (relative) SvgPoint(current.x + control.x, current.y + control.y) else control
                        val absEnd = if (relative) SvgPoint(current.x + end.x, current.y + end.y) else end
                        addQuadraticAsCubic(commands, current, absControl, absEnd)
                        current = absEnd
                        lastQuadControl = absControl
                        lastCubicControl = null
                    }

                    'T' -> {
                        val end = readPointPair()
                        val control = if (previousCommand.uppercaseChar() == 'Q' || previousCommand.uppercaseChar() == 'T') {
                            lastQuadControl?.let { SvgPoint(2f * current.x - it.x, 2f * current.y - it.y) } ?: current
                        } else {
                            current
                        }
                        val absEnd = if (relative) SvgPoint(current.x + end.x, current.y + end.y) else end
                        addQuadraticAsCubic(commands, current, control, absEnd)
                        current = absEnd
                        lastQuadControl = control
                        lastCubicControl = null
                    }

                    'A' -> {
                        val rx = nextNumber()
                        val ry = nextNumber()
                        val rotation = nextNumber()
                        val largeArc = nextFlag()
                        val sweep = nextFlag()
                        val end = readPointPair()
                        val absEnd = if (relative) {
                            SvgPoint(current.x + end.x, current.y + end.y)
                        } else {
                            end
                        }
                        addArcAsCubics(
                            commands = commands,
                            start = current,
                            rx = rx,
                            ry = ry,
                            rotationDegrees = rotation,
                            largeArc = largeArc,
                            sweep = sweep,
                            end = absEnd,
                        )
                        current = absEnd
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    'Z' -> {
                        commands.add(SvgPathCommand.Close)
                        current = subpathStart
                        lastCubicControl = null
                        lastQuadControl = null
                    }

                    else -> throw IllegalArgumentException("Desteklenmeyen SVG komutu: $command")
                }
                previousCommand = command
            }

            require(commands.isNotEmpty()) { "SVG path geçerli komut içermiyor" }
            val subpaths = flatten(commands, steps)
            val bounds = boundsOf(subpaths)
            return SvgPath(trimmed, commands, subpaths, bounds)
        }

        private fun addQuadraticAsCubic(
            commands: MutableList<SvgPathCommand>,
            start: SvgPoint,
            control: SvgPoint,
            end: SvgPoint,
        ) {
            val c1 = SvgPoint(
                start.x + 2f / 3f * (control.x - start.x),
                start.y + 2f / 3f * (control.y - start.y),
            )
            val c2 = SvgPoint(
                end.x + 2f / 3f * (control.x - end.x),
                end.y + 2f / 3f * (control.y - end.y),
            )
            commands.add(SvgPathCommand.CubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y))
        }

        private fun addArcAsCubics(
            commands: MutableList<SvgPathCommand>,
            start: SvgPoint,
            rx: Float,
            ry: Float,
            rotationDegrees: Float,
            largeArc: Boolean,
            sweep: Boolean,
            end: SvgPoint,
        ) {
            var radiusX = abs(rx.toDouble())
            var radiusY = abs(ry.toDouble())
            if (radiusX == 0.0 || radiusY == 0.0 || (start.x == end.x && start.y == end.y)) {
                commands.add(SvgPathCommand.LineTo(end.x, end.y))
                return
            }

            val phi = rotationDegrees.toDouble() * PI / 180.0
            val cosPhi = cos(phi)
            val sinPhi = sin(phi)
            val dx = (start.x - end.x) / 2.0
            val dy = (start.y - end.y) / 2.0
            val x1p = cosPhi * dx + sinPhi * dy
            val y1p = -sinPhi * dx + cosPhi * dy

            val lambda = (x1p * x1p) / (radiusX * radiusX) + (y1p * y1p) / (radiusY * radiusY)
            if (lambda > 1.0) {
                val scale = sqrt(lambda)
                radiusX *= scale
                radiusY *= scale
            }

            val rxSq = radiusX * radiusX
            val rySq = radiusY * radiusY
            val x1pSq = x1p * x1p
            val y1pSq = y1p * y1p
            val numerator = rxSq * rySq - rxSq * y1pSq - rySq * x1pSq
            val denominator = rxSq * y1pSq + rySq * x1pSq
            val sign = if (largeArc == sweep) -1.0 else 1.0
            val coef = if (denominator == 0.0) {
                0.0
            } else {
                sign * sqrt(max(0.0, numerator / denominator))
            }
            val cxp = coef * (radiusX * y1p / radiusY)
            val cyp = coef * -(radiusY * x1p / radiusX)
            val cx = cosPhi * cxp - sinPhi * cyp + (start.x + end.x) / 2.0
            val cy = sinPhi * cxp + cosPhi * cyp + (start.y + end.y) / 2.0

            val theta1 = vectorAngle(1.0, 0.0, (x1p - cxp) / radiusX, (y1p - cyp) / radiusY)
            var delta = vectorAngle(
                (x1p - cxp) / radiusX,
                (y1p - cyp) / radiusY,
                (-x1p - cxp) / radiusX,
                (-y1p - cyp) / radiusY,
            )
            if (!sweep && delta > 0.0) delta -= 2.0 * PI
            if (sweep && delta < 0.0) delta += 2.0 * PI

            val segments = max(1, ceil(abs(delta) / (PI / 2.0)).toInt())
            val deltaSeg = delta / segments
            val handle = 4.0 / 3.0 * tan(deltaSeg / 4.0)
            var theta = theta1
            for (segment in 0 until segments) {
                val nextTheta = theta + deltaSeg
                val cosTheta = cos(theta)
                val sinTheta = sin(theta)
                val cosNext = cos(nextTheta)
                val sinNext = sin(nextTheta)
                val p0 = ellipsePoint(cx, cy, radiusX, radiusY, cosPhi, sinPhi, cosTheta, sinTheta)
                val p3 = ellipsePoint(cx, cy, radiusX, radiusY, cosPhi, sinPhi, cosNext, sinNext)
                val d0 = ellipseDerivative(radiusX, radiusY, cosPhi, sinPhi, cosTheta, sinTheta)
                val d3 = ellipseDerivative(radiusX, radiusY, cosPhi, sinPhi, cosNext, sinNext)
                val c1x = (p0.first + handle * d0.first).toFloat()
                val c1y = (p0.second + handle * d0.second).toFloat()
                val c2x = (p3.first - handle * d3.first).toFloat()
                val c2y = (p3.second - handle * d3.second).toFloat()
                val endX = if (segment == segments - 1) end.x else p3.first.toFloat()
                val endY = if (segment == segments - 1) end.y else p3.second.toFloat()
                commands.add(SvgPathCommand.CubicTo(c1x, c1y, c2x, c2y, endX, endY))
                theta = nextTheta
            }
        }

        private fun ellipsePoint(
            cx: Double,
            cy: Double,
            rx: Double,
            ry: Double,
            cosPhi: Double,
            sinPhi: Double,
            cosTheta: Double,
            sinTheta: Double,
        ): Pair<Double, Double> {
            val x = rx * cosTheta
            val y = ry * sinTheta
            return (cosPhi * x - sinPhi * y + cx) to (sinPhi * x + cosPhi * y + cy)
        }

        private fun ellipseDerivative(
            rx: Double,
            ry: Double,
            cosPhi: Double,
            sinPhi: Double,
            cosTheta: Double,
            sinTheta: Double,
        ): Pair<Double, Double> {
            val dx = -rx * sinTheta
            val dy = ry * cosTheta
            return (cosPhi * dx - sinPhi * dy) to (sinPhi * dx + cosPhi * dy)
        }

        private fun vectorAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
            val dot = ux * vx + uy * vy
            val len = sqrt(ux * ux + uy * uy) * sqrt(vx * vx + vy * vy)
            if (len == 0.0) return 0.0
            val angle = acos((dot / len).coerceIn(-1.0, 1.0))
            return if (ux * vy - uy * vx < 0.0) -angle else angle
        }

        private fun tokenize(data: String): List<String> {
            val tokens = ArrayList<String>()
            var i = 0
            while (i < data.length) {
                val c = data[i]
                when {
                    c.isWhitespace() || c == ',' -> i++
                    c.isLetter() -> {
                        tokens.add(c.toString())
                        i++
                    }

                    c.isDigit() || c == '-' || c == '+' || c == '.' -> {
                        val start = i
                        var seenDot = c == '.'
                        var seenExp = false
                        i++
                        while (i < data.length) {
                            val next = data[i]
                            if (next.isDigit()) {
                                i++
                            } else if (next == '.' && !seenDot && !seenExp) {
                                seenDot = true
                                i++
                            } else if ((next == 'e' || next == 'E') && !seenExp && i + 1 < data.length) {
                                seenExp = true
                                i++
                                if (i < data.length && (data[i] == '+' || data[i] == '-')) i++
                            } else {
                                break
                            }
                        }
                        tokens.add(data.substring(start, i))
                    }

                    else -> throw IllegalArgumentException("SVG path içinde geçersiz karakter: $c")
                }
            }
            return tokens
        }

        private fun flatten(commands: List<SvgPathCommand>, steps: Int): List<List<SvgPoint>> {
            val subpaths = ArrayList<MutableList<SvgPoint>>()
            var currentSubpath: MutableList<SvgPoint>? = null
            var current = SvgPoint(0f, 0f)
            var subpathStart = SvgPoint(0f, 0f)
            for (command in commands) {
                when (command) {
                    is SvgPathCommand.MoveTo -> {
                        currentSubpath = ArrayList<SvgPoint>().also { it.add(SvgPoint(command.x, command.y)) }
                        subpaths.add(currentSubpath)
                        current = SvgPoint(command.x, command.y)
                        subpathStart = current
                    }

                    is SvgPathCommand.LineTo -> {
                        val target = SvgPoint(command.x, command.y)
                        val path = currentSubpath ?: ArrayList<SvgPoint>().also {
                            it.add(current)
                            subpaths.add(it)
                            currentSubpath = it
                        }
                        path.add(target)
                        current = target
                    }

                    is SvgPathCommand.CubicTo -> {
                        val path = currentSubpath ?: ArrayList<SvgPoint>().also {
                            it.add(current)
                            subpaths.add(it)
                            currentSubpath = it
                        }
                        val start = current
                        for (step in 1..steps) {
                            val t = step.toFloat() / steps
                            val oneMinusT = 1f - t
                            val x = oneMinusT * oneMinusT * oneMinusT * start.x +
                                3f * oneMinusT * oneMinusT * t * command.x1 +
                                3f * oneMinusT * t * t * command.x2 +
                                t * t * t * command.x
                            val y = oneMinusT * oneMinusT * oneMinusT * start.y +
                                3f * oneMinusT * oneMinusT * t * command.y1 +
                                3f * oneMinusT * t * t * command.y2 +
                                t * t * t * command.y
                            path.add(SvgPoint(x, y))
                        }
                        current = SvgPoint(command.x, command.y)
                    }

                    SvgPathCommand.Close -> {
                        // Poligonlar zaten kapalı kabul edilir; kapanış mevcut
                        // alt yolu sonlandırır ve kalem başlangıç noktasına döner.
                        current = subpathStart
                        currentSubpath = null
                    }
                }
            }
            return subpaths.filter { it.size >= 2 }
        }

        private fun boundsOf(subpaths: List<List<SvgPoint>>): SvgBounds {
            if (subpaths.isEmpty()) return SvgBounds(0f, 0f, 0f, 0f)
            var minX = Float.POSITIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            for (subpath in subpaths) {
                for (point in subpath) {
                    minX = min(minX, point.x)
                    minY = min(minY, point.y)
                    maxX = max(maxX, point.x)
                    maxY = max(maxY, point.y)
                }
            }
            return SvgBounds(minX, minY, maxX, maxY)
        }
    }
}
