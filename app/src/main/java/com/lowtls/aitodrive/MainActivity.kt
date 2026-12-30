package com.lowtls.aitodrive

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        setContentView(DrivingView(this))
    }
}

private data class Brain(val weights: DoubleArray) {
    fun steer(sensors: DoubleArray): Double {
        var sum = weights[5]
        for (i in sensors.indices) sum += sensors[i] * weights[i]
        return kotlin.math.tanh(sum)
    }

    fun mutated(random: Random): Brain = Brain(
        DoubleArray(weights.size) { i ->
            if (random.nextDouble() < 0.12) random.nextDouble(-1.8, 1.8)
            else (weights[i] + random.nextDouble(-0.38, 0.38)).coerceIn(-3.0, 3.0)
        }
    )

    companion object {
        fun seed(random: Random): Brain = Brain(
            doubleArrayOf(-1.0, -0.7, 0.0, 0.7, 1.0, random.nextDouble(-0.12, 0.12))
        )
    }
}

private data class Car(
    val brain: Brain,
    var x: Double = 0.0,
    var y: Double = 0.0,
    var heading: Double = 0.0,
    var previousAngle: Double = 0.0,
    var progress: Double = 0.0,
    var score: Double = 0.0,
    var alive: Boolean = true,
    var ticks: Int = 0,
    val color: Int
)

private class DrivingView(activity: Activity) : View(activity) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val random = Random(42)
    private val populationSize = 28
    private val sensorOffsets = doubleArrayOf(-1.05, -0.52, 0.0, 0.52, 1.05)
    private val cars = mutableListOf<Car>()
    private val palette = intArrayOf(
        Color.rgb(255, 95, 86), Color.rgb(255, 190, 80),
        Color.rgb(102, 220, 173), Color.rgb(110, 180, 255),
        Color.rgb(204, 140, 255), Color.rgb(255, 130, 190)
    )
    private var generation = 1
    private var paused = false
    private var lastFrameNanos = 0L
    private var centerX = 0.0
    private var centerY = 0.0
    private var outerRadius = 0.0
    private var innerRadius = 0.0
    private var roadRadius = 0.0
    private var carLength = 0.0
    private var carWidth = 0.0
    private var sensorRange = 0.0
    private var bestLap = 0
    private val buttonBounds = RectF()

    init {
        isFocusable = true
        newGeneration(emptyList())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val size = min(w, h).toDouble()
        centerX = w / 2.0
        centerY = h / 2.0
        outerRadius = size * 0.405
        innerRadius = outerRadius * 0.57
        roadRadius = (outerRadius + innerRadius) / 2.0
        carLength = size * 0.047
        carWidth = size * 0.025
        sensorRange = size * 0.22
        buttonBounds.set(
            w - size.toFloat() * 0.24f,
            size.toFloat() * 0.035f,
            w - size.toFloat() * 0.035f,
            size.toFloat() * 0.105f
        )
        newGeneration(emptyList())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 1.0 / 60.0
        else ((now - lastFrameNanos) / 1_000_000_000.0).coerceIn(0.0, 0.04)
        lastFrameNanos = now
        if (!paused && width > 0 && height > 0) update(dt)

        canvas.drawColor(Color.rgb(15, 22, 27))
        drawTrack(canvas)
        drawCars(canvas)
        drawHud(canvas)
        postInvalidateOnAnimation()
    }

    private fun update(dt: Double) {
        val trackCenterRadius = (outerRadius + innerRadius) / 2.0
        val speed = min(width, height) * 0.29
        val turnRate = 2.05
        for (car in cars) {
            if (!car.alive) continue
            val sensors = sense(car)
            val steering = car.brain.steer(sensors)
            car.heading += steering * turnRate * dt
            car.x += cos(car.heading) * speed * dt
            car.y += sin(car.heading) * speed * dt
            val radial = distance(car.x, car.y, centerX, centerY)
            val angle = kotlin.math.atan2(car.y - centerY, car.x - centerX)
            var delta = angle - car.previousAngle
            while (delta > PI) delta -= 2.0 * PI
            while (delta < -PI) delta += 2.0 * PI
            car.progress += delta
            car.previousAngle = angle
            car.ticks++
            car.score = maxOf(car.score, car.progress * trackCenterRadius)
            val margin = carWidth * 0.5
            if (radial < innerRadius + margin || radial > outerRadius - margin ||
                car.ticks >= 60 * 18 || car.progress < -0.9
            ) {
                car.alive = false
                bestLap = maxOf(bestLap, (car.progress / (2.0 * PI)).toInt())
            }
        }
        if (cars.none { it.alive }) newGeneration(cars)
    }

    private fun sense(car: Car): DoubleArray = DoubleArray(sensorOffsets.size) { i ->
        val angle = car.heading + sensorOffsets[i]
        val dx = cos(angle)
        val dy = sin(angle)
        val outerHit = rayCircle(car.x, car.y, dx, dy, outerRadius)
        val innerHit = rayCircle(car.x, car.y, dx, dy, innerRadius)
        val hit = min(outerHit, innerHit)
        (hit / sensorRange).coerceIn(0.0, 1.0)
    }

    private fun rayCircle(x: Double, y: Double, dx: Double, dy: Double, radius: Double): Double {
        val ox = x - centerX
        val oy = y - centerY
        val b = 2.0 * (ox * dx + oy * dy)
        val c = ox * ox + oy * oy - radius * radius
        val discriminant = b * b - 4.0 * c
        if (discriminant < 0.0) return Double.POSITIVE_INFINITY
        val root = sqrt(discriminant)
        val first = (-b - root) / 2.0
        val second = (-b + root) / 2.0
        return when {
            first > 0.01 -> first
            second > 0.01 -> second
            else -> Double.POSITIVE_INFINITY
        }
    }

    private fun newGeneration(previous: List<Car>) {
        val parents = previous.sortedByDescending { it.score }.take(4)
        generation = if (previous.isEmpty()) 1 else generation + 1
        cars.clear()
        repeat(populationSize) { index ->
            val brain = if (parents.isEmpty() || index == 0) {
                Brain.seed(random)
            } else {
                parents[(index - 1) % parents.size].brain.mutated(random)
            }
            val startAngle = -PI / 2.0 + (index % 7 - 3) * 0.002
            val x = centerX + cos(startAngle) * roadRadius
            val y = centerY + sin(startAngle) * roadRadius
            cars += Car(
                brain = brain,
                x = x,
                y = y,
                heading = startAngle + PI / 2.0,
                previousAngle = startAngle,
                color = palette[index % palette.size]
            )
        }
    }

    private fun drawTrack(canvas: Canvas) {
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(37, 49, 55)
        canvas.drawCircle(centerX.toFloat(), centerY.toFloat(), outerRadius.toFloat(), paint)
        paint.color = Color.rgb(15, 22, 27)
        canvas.drawCircle(centerX.toFloat(), centerY.toFloat(), innerRadius.toFloat(), paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = min(width, height) * 0.003f
        paint.color = Color.rgb(211, 218, 214)
        paint.pathEffect = android.graphics.DashPathEffect(
            floatArrayOf(min(width, height) * 0.018f, min(width, height) * 0.016f), 0f
        )
        canvas.drawCircle(centerX.toFloat(), centerY.toFloat(), roadRadius.toFloat(), paint)
        paint.pathEffect = null
        paint.strokeWidth = min(width, height) * 0.004f
        paint.color = Color.rgb(241, 189, 74)
        canvas.drawCircle(centerX.toFloat(), centerY.toFloat(), outerRadius.toFloat(), paint)
        canvas.drawCircle(centerX.toFloat(), centerY.toFloat(), innerRadius.toFloat(), paint)

        val finishAngle = -PI / 2.0
        val fx = centerX + cos(finishAngle) * roadRadius
        val fy = centerY + sin(finishAngle) * roadRadius
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = min(width, height) * 0.009f
        paint.color = Color.WHITE
        canvas.drawLine(
            (fx - carWidth).toFloat(), (fy - carLength).toFloat(),
            (fx + carWidth).toFloat(), (fy + carLength).toFloat(), paint
        )
        paint.style = Paint.Style.FILL
    }

    private fun drawCars(canvas: Canvas) {
        val visible = cars.filter { it.alive }.take(12)
        for (car in visible) {
            if (visible.size <= 5) {
                val sensors = sense(car)
                for (i in sensors.indices) {
                    val angle = car.heading + sensorOffsets[i]
                    val length = min(sensorRange, sensors[i] * sensorRange)
                    paint.color = Color.argb(54, 103, 231, 177)
                    paint.strokeWidth = min(width, height) * 0.002f
                    canvas.drawLine(
                        car.x.toFloat(), car.y.toFloat(),
                        (car.x + cos(angle) * length).toFloat(),
                        (car.y + sin(angle) * length).toFloat(), paint
                    )
                }
            }
            canvas.save()
            canvas.rotate(Math.toDegrees(car.heading).toFloat(), car.x.toFloat(), car.y.toFloat())
            paint.color = car.color
            canvas.drawRoundRect(
                (car.x - carLength / 2).toFloat(), (car.y - carWidth / 2).toFloat(),
                (car.x + carLength / 2).toFloat(), (car.y + carWidth / 2).toFloat(),
                carWidth.toFloat() * 0.25f, carWidth.toFloat() * 0.25f, paint
            )
            paint.color = Color.WHITE
            canvas.drawCircle(
                (car.x + carLength * 0.19).toFloat(), car.y.toFloat(),
                (carWidth * 0.13).toFloat(), paint
            )
            canvas.restore()
        }
    }

    private fun drawHud(canvas: Canvas) {
        val scale = min(width, height).toFloat()
        paint.style = Paint.Style.FILL
        paint.color = Color.rgb(232, 240, 239)
        paint.textSize = scale * 0.055f
        paint.typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL)
        canvas.drawText("AI APRENDE A CONDUCIR", scale * 0.045f, scale * 0.09f, paint)
        paint.textSize = scale * 0.027f
        paint.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        paint.color = Color.rgb(151, 170, 175)
        canvas.drawText("GENERACIÓN  $generation", scale * 0.05f, scale * 0.14f, paint)
        canvas.drawText("MEJOR VUELTA  $bestLap", scale * 0.05f, scale * 0.18f, paint)
        paint.color = Color.rgb(103, 231, 177)
        canvas.drawCircle(scale * 0.061f, scale * 0.226f, scale * 0.008f, paint)
        paint.color = Color.rgb(205, 218, 216)
        canvas.drawText(if (paused) "PAUSADO" else "${cars.count { it.alive }} AUTOS APRENDIENDO", scale * 0.08f, scale * 0.235f, paint)

        paint.color = Color.rgb(38, 53, 59)
        canvas.drawRoundRect(buttonBounds, scale * 0.018f, scale * 0.018f, paint)
        paint.color = Color.rgb(103, 231, 177)
        paint.textSize = scale * 0.024f
        paint.typeface = android.graphics.Typeface.create("sans-serif-bold", android.graphics.Typeface.NORMAL)
        val label = if (paused) "CONTINUAR" else "PAUSA"
        val textWidth = paint.measureText(label)
        canvas.drawText(label, buttonBounds.centerX() - textWidth / 2f, buttonBounds.centerY() + scale * 0.008f, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            if (buttonBounds.contains(event.x, event.y)) {
                paused = !paused
                invalidate()
                return true
            }
            if (paused) {
                paused = false
                invalidate()
                return true
            }
        }
        return true
    }

    private fun distance(x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val dx = x1 - x2
        val dy = y1 - y2
        return sqrt(dx * dx + dy * dy)
    }
}
