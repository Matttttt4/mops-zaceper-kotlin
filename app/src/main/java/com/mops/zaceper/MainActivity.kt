package com.mops.zaceper

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(GameView(this))
    }
}

enum class TrainKind(val title: String, val kmh: Int, val speed: Float, val reward: Int) {
    EP2D("ЭП2Д", 95, 250f, 25),
    IVOLGA("ИВОЛГА", 120, 330f, 40),
    LASTOCHKA("ЛАСТОЧКА", 160, 450f, 65),
    SAPSAN("САПСАН", 240, 620f, 110)
}

enum class GripSpot(val label: String, val mult: Float, val risk: Float) {
    ACCORDION("ГАРМОШКА", 0.8f, 0.03f),
    NOSE("НОС / СЦЕПКА", 1.0f, 0.08f),
    ROOF("КРЫША", 1.5f, 0.14f),
    WALL("СТЕНА ВАГОНА", 2.0f, 0.22f)
}

class Guard(var x: Float, var dir: Float, var stun: Float = 0f)

class GameView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastNs = System.nanoTime()

    private var state = "MENU"
    private var timeOfDay = 0.48f
    private var stationIdx = 0
    private val stationNames = arrayOf(
        "1. ЦЕНТРАЛЬНЫЙ ВОКЗАЛ",
        "2. РЕЧНОЙ МОСТ",
        "3. ТЦ РЫНОК",
        "4. ПРОМЗОНА / ДЕПО",
        "5. ЛЕСНАЯ"
    )

    private var jailTimer = 0f
    private var jailMax = 5f
    private var jailReport = ""
    private var bannerText = ""
    private var bannerTimer = 0f
    private var depotCoinActive = true
    private var wheelAngle = 0f

    private var px = 240f
    private var py = 0f
    private var vx = 0f
    private var vy = 0f
    private var facing = 1f
    private var onGround = true
    private var gripped: GripSpot? = null
    private var gripOffX = 0f
    private var gripOffY = 0f
    private var coins = 100
    private var wanted = 0
    private var hasGloves = false
    private var hasSneakers = false
    private var hasBat = false
    private var grabbed = false
    private var escapeProg = 0f
    private var grabTimer = 0f
    private var bushTimer = 0f
    private var scarfWave = 0f

    private var trainKind = TrainKind.SAPSAN
    private var trainDir = 1f
    private var trainX = -1300f
    private val trainLen = 1140f
    private val trainH = 88f
    private var stopTimer = 0f
    private var stopping = false
    private var emergencyStopped = false
    private var travelProg = 0f
    private var inTransit = false
    private var nextTrainTimer = 2f

    private var guards = mutableListOf(Guard(760f, -1f))

    private var joyActive = false
    private var joyPointerId = -1
    private var joyValX = 0f
    private var joyStickX = 115f
    private var joyStickY = 0f
    private val taps = mutableListOf<PointF>()
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val h = height.toFloat()
        val joyCx = 115f
        val joyCy = h - 105f
        val joyR = 58f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val tx = event.getX(idx)
                val ty = event.getY(idx)
                synchronized(taps) { taps.add(PointF(tx, ty)) }
                if (hypot(tx - joyCx, ty - joyCy) < joyR * 1.9f && !joyActive) {
                    joyActive = true
                    joyPointerId = event.getPointerId(idx)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (joyActive) {
                    val pIdx = event.findPointerIndex(joyPointerId)
                    if (pIdx >= 0) {
                        val dx = event.getX(pIdx) - joyCx
                        val dy = event.getY(pIdx) - joyCy
                        val dist = hypot(dx, dy)
                        val max = joyR * 0.75f
                        val k = if (dist > max) max / dist else 1f
                        joyStickX = joyCx + dx * k
                        joyStickY = joyCy + dy * k
                        joyValX = (dx * k) / max
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                val idx = event.actionIndex
                if (event.getPointerId(idx) == joyPointerId) {
                    joyActive = false
                    joyPointerId = -1
                    joyValX = 0f
                }
            }
        }
        return true
    }

    private fun hitRect(l: Float, t: Float, r: Float, b: Float): Boolean {
        synchronized(taps) {
            for (pt in taps) {
                if (pt.x in l..r && pt.y in t..b) return true
            }
        }
        return false
    }

    private fun blend(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r, g, b)
    }

    private fun drawSky(c: Canvas, w: Float, h: Float): Float {
        val (top, bot, dark) = when {
            timeOfDay < 0.4f -> Triple(Color.rgb(65, 145, 235), Color.rgb(175, 220, 255), 0f)
            timeOfDay < 0.65f -> {
                val t = (timeOfDay - 0.4f) / 0.25f
                Triple(blend(Color.rgb(65, 145, 235), Color.rgb(88, 36, 98), t),
                       blend(Color.rgb(175, 220, 255), Color.rgb(235, 128, 72), t), t * 0.35f)
            }
            timeOfDay < 0.9f -> {
                val t = ((timeOfDay - 0.65f) / 0.15f).coerceIn(0f, 1f)
                Triple(blend(Color.rgb(88, 36, 98), Color.rgb(16, 22, 48), t),
                       blend(Color.rgb(235, 128, 72), Color.rgb(38, 48, 86), t), 0.35f + t * 0.45f)
            }
            else -> {
                val t = (timeOfDay - 0.9f) / 0.1f
                Triple(blend(Color.rgb(16, 22, 48), Color.rgb(65, 145, 235), t),
                       blend(Color.rgb(38, 48, 86), Color.rgb(175, 220, 255), t), 0.8f * (1f - t))
            }
        }
        p.shader = LinearGradient(0f, 0f, 0f, h, top, bot, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        if (dark > 0.45f) {
            p.color = Color.argb((dark * 255).toInt(), 255, 255, 225)
            for (i in 0 until 26) {
                c.drawCircle(((i * 197) % 1000) / 1000f * w, ((i * 89) % 450) / 1000f * h, 2.5f, p)
            }
        }
        return dark
    }

    private fun drawPug(c: Canvas, x: Float, y: Float, f: Float, spd: Float) {
        val bodyCol = Color.rgb(226, 189, 138)
        val darkCol = Color.rgb(45, 32, 28)
        val scarfCol = Color.rgb(218, 42, 48)
        p.style = Paint.Style.FILL
        p.color = bodyCol
        c.drawCircle(x - f * 22f, y - 18f, 8f, p)
        p.color = Color.rgb(175, 135, 90)
        c.drawCircle(x - f * 22f, y - 18f, 3.5f, p)
        p.color = bodyCol
        c.drawCircle(x - f * 12f, y + 6f, 6f, p)
        c.drawCircle(x + f * 14f, y + 6f, 6f, p)
        c.drawOval(x - 22f, y - 20f, x + 22f, y + 8f, p)

        val nx = x + f * 11f
        val stretch = (spd / 240f).coerceIn(0.4f, 2.4f)
        val w1 = sin(scarfWave * 8f) * 6f
        val w2 = sin(scarfWave * 8f + 1.5f) * 9f
        p.color = scarfCol
        c.drawCircle(nx, y - 12f, 9f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6f
        p.strokeCap = Paint.Cap.ROUND
        val path = Path().apply {
            moveTo(nx, y - 14f)
            lineTo(nx - f * 26f * stretch, y - 18f + w1)
            lineTo(nx - f * 48f * stretch, y - 12f + w2)
        }
        c.drawPath(path, p)

        p.style = Paint.Style.FILL
        val hx = x + f * 20f
        val hy = y - 15f
        p.color = bodyCol
        c.drawCircle(hx, hy, 13f, p)
        p.color = darkCol
        c.drawCircle(hx + f * 7f, hy + 2f, 7f, p)
        c.drawOval(hx - f * 3f - 6f, hy - 8f, hx - f * 3f + 6f, hy, p)
        p.color = Color.WHITE
        c.drawCircle(hx + f * 4f, hy - 3f, 3.2f, p)
        p.color = Color.BLACK
        c.drawCircle(hx + f * 5f, hy - 3f, 1.8f, p)
        if (!grabbed) {
            p.color = Color.rgb(240, 115, 155)
            p.strokeWidth = 3.5f
            c.drawLine(hx + f * 8f, hy + 5f, hx - f * (6f + stretch * 5f), hy + 6f + w1 * 0.3f, p)
        }
    }
    private fun drawRealisticTrain(c: Canvas, railY: Float, dark: Float) {
        val topY = railY - trainH - 14f
        val lit = dark > 0.25f
        val accW = 24f
        val carW = (trainLen - accW * 2f) / 3f

        p.style = Paint.Style.FILL
        p.color = Color.rgb(65, 58, 78)
        var pxPole = floor(trainX / 360f) * 360f
        while (pxPole < trainX + trainLen + 360f) {
            c.drawRect(pxPole, topY - 95f, pxPole + 8f, railY, p)
            c.drawRect(pxPole - 28f, topY - 75f, pxPole + 36f, topY - 71f, p)
            pxPole += 360f
        }

        for (g in 0..1) {
            val gx = trainX + carW * (g + 1) + accW * g
            p.color = Color.rgb(37, 41, 50)
            c.drawRect(gx, topY + 6f, gx + accW, topY + trainH - 2f, p)
            p.color = Color.rgb(20, 22, 28)
            for (s in 0..4) {
                val lx = gx + 2f + s * 4.5f
                c.drawRect(lx, topY + 6f, lx + 2f, topY + trainH - 2f, p)
            }
        }

        for (i in 0..2) {
            val cx = trainX + i * (carW + accW)
            val isLeftHead = (i == 0)
            val isRightHead = (i == 2)
            val winGlass = if (lit) Color.rgb(255, 216, 102) else Color.rgb(50, 66, 84)

            when (trainKind) {
                TrainKind.SAPSAN -> {
                    p.color = Color.rgb(244, 247, 252); c.drawRect(cx, topY, cx + carW, topY + trainH, p)
                    p.color = Color.rgb(25, 78, 175)
                    c.drawRect(cx, topY, cx + carW, topY + 9f, p)
                    c.drawRect(cx, topY + trainH - 22f, cx + carW, topY + trainH - 13f, p)
                    p.color = Color.rgb(218, 38, 44); c.drawRect(cx, topY + trainH - 13f, cx + carW, topY + trainH, p)

                    for (dx in floatArrayOf(cx + 12f, cx + carW - 28f)) {
                        p.color = Color.rgb(220, 226, 236); c.drawRect(dx, topY + 14f, dx + 16f, topY + trainH - 13f, p)
                        p.color = winGlass; c.drawRect(dx + 4f, topY + 20f, dx + 12f, topY + 40f, p)
                    }
                    val bandX = cx + 36f; val bandW = carW - 72f
                    p.color = Color.rgb(28, 33, 43); c.drawRect(bandX, topY + 19f, bandX + bandW, topY + 44f, p)
                    val sw = (bandW - 14f) / 8f
                    p.color = winGlass
                    for (wIdx in 0..7) {
                        val wx = bandX + 5f + wIdx * sw
                        c.drawRect(wx, topY + 22f, wx + sw - 5f, topY + 41f, p)
                    }
                }
                TrainKind.LASTOCHKA -> {
                    p.color = Color.rgb(212, 218, 227); c.drawRect(cx, topY, cx + carW, topY + trainH, p)
                    p.color = Color.rgb(212, 32, 38)
                    c.drawRect(cx, topY, cx + carW, topY + 8f, p)
                    c.drawRect(cx, topY + trainH - 24f, cx + carW, topY + trainH - 11f, p)
                    p.color = Color.rgb(61, 67, 77); c.drawRect(cx, topY + trainH - 11f, cx + carW, topY + trainH, p)
                    p.color = Color.rgb(154, 163, 178); c.drawRect(cx + carW * 0.35f, topY - 7f, cx + carW * 0.65f, topY, p)

                    val d1 = cx + carW * 0.24f; val d2 = cx + carW * 0.68f
                    for (dx in floatArrayOf(d1, d2)) {
                        p.color = Color.rgb(184, 193, 207); c.drawRect(dx, topY + 13f, dx + 24f, topY + trainH - 11f, p)
                        p.color = winGlass
                        c.drawRect(dx + 3f, topY + 19f, dx + 10f, topY + 45f, p)
                        c.drawRect(dx + 14f, topY + 19f, dx + 21f, topY + 45f, p)
                    }
                    for (z in arrayOf(cx + 14f to d1 - 10f, d1 + 32f to d2 - 10f, d2 + 32f to cx + carW - 14f)) {
                        if (z.second - z.first > 20f) {
                            p.color = Color.rgb(30, 36, 48); c.drawRect(z.first, topY + 18f, z.second, topY + 48f, p)
                            p.color = winGlass; c.drawRect(z.first + 3f, topY + 21f, z.second - 3f, topY + 45f, p)
                        }
                    }
                }
                TrainKind.IVOLGA -> {
                    p.color = Color.WHITE; c.drawRect(cx, topY, cx + carW, topY + trainH, p)
                    p.color = Color.rgb(43, 48, 58); c.drawRect(cx, topY, cx + carW, topY + 10f, p)
                    p.color = Color.rgb(255, 98, 31); c.drawRect(cx, topY + trainH - 20f, cx + carW, topY + trainH - 8f, p)
                    p.color = Color.rgb(43, 48, 58); c.drawRect(cx, topY + trainH - 8f, cx + carW, topY + trainH, p)

                    val d1 = cx + carW * 0.24f; val d2 = cx + carW * 0.68f
                    for (dx in floatArrayOf(d1, d2)) {
                        p.color = Color.rgb(255, 98, 31); c.drawRect(dx, topY + 13f, dx + 24f, topY + trainH - 8f, p)
                        p.color = winGlass
                        c.drawRect(dx + 3f, topY + 19f, dx + 10f, topY + 45f, p)
                        c.drawRect(dx + 14f, topY + 19f, dx + 21f, topY + 45f, p)
                    }
                    for (z in arrayOf(cx + 14f to d1 - 10f, d1 + 32f to d2 - 10f, d2 + 32f to cx + carW - 14f)) {
                        if (z.second - z.first > 20f) {
                            p.color = Color.rgb(30, 36, 48); c.drawRect(z.first, topY + 18f, z.second, topY + 48f, p)
                            p.color = winGlass; c.drawRect(z.first + 3f, topY + 21f, z.second - 3f, topY + 45f, p)
                        }
                    }
                }
                TrainKind.EP2D -> {
                    p.color = Color.rgb(230, 235, 242); c.drawRect(cx, topY, cx + carW, topY + trainH, p)
                    p.color = Color.rgb(232, 116, 23); c.drawRect(cx, topY + trainH - 28f, cx + carW, topY + trainH - 12f, p)
                    p.color = Color.rgb(126, 135, 148); c.drawRect(cx, topY + trainH - 12f, cx + carW, topY + trainH, p)
                    p.color = Color.argb(25, 0, 0, 0)
                    var gy = topY + 48f
                    while (gy < topY + trainH - 30f) { c.drawRect(cx + 4f, gy, cx + carW - 4f, gy + 1.5f, p); gy += 4f }

                    for (dx in floatArrayOf(cx + 8f, cx + carW - 28f)) {
                        p.color = Color.rgb(207, 214, 224); c.drawRect(dx, topY + 12f, dx + 20f, topY + trainH - 12f, p)
                        p.color = winGlass; c.drawRect(dx + 4f, topY + 18f, dx + 16f, topY + 42f, p)
                    }
                    val areaX = cx + 36f; val sw = (carW - 72f) / 6f
                    for (wIdx in 0..5) {
                        val wx = areaX + wIdx * sw + 3f
                        p.color = Color.rgb(44, 51, 64); c.drawRect(wx, topY + 18f, wx + sw - 6f, topY + 46f, p)
                        p.color = winGlass; c.drawRect(wx + 2f, topY + 20f, wx + sw - 8f, topY + 44f, p)
                    }
                }
            }
            if (isLeftHead || isRightHead) {
                val s = if (isLeftHead) -1f else 1f
                val edgeX = if (isLeftHead) cx else cx + carW
                val isFront = (isLeftHead && trainDir < 0f) || (isRightHead && trainDir > 0f)

                when (trainKind) {
                    TrainKind.SAPSAN -> {
                        val nLen = 74f
                        p.color = Color.rgb(244, 247, 252)
                        val nose = Path().apply {
                            moveTo(edgeX, topY)
                            quadTo(edgeX + s * 45f, topY + 15f, edgeX + s * nLen, topY + trainH)
                            lineTo(edgeX, topY + trainH); close()
                        }
                        c.drawPath(nose, p)
                        p.color = Color.rgb(218, 38, 44)
                        c.drawRect(min(edgeX, edgeX + s * nLen), topY + trainH - 13f, max(edgeX, edgeX + s * nLen), topY + trainH, p)
                        p.color = Color.rgb(24, 29, 38)
                        val cab = Path().apply {
                            moveTo(edgeX + s * 4f, topY + 16f); lineTo(edgeX + s * 44f, topY + 46f); lineTo(edgeX + s * 4f, topY + 46f); close()
                        }
                        c.drawPath(cab, p)
                        p.color = if (isFront) Color.rgb(255, 245, 158) else Color.RED
                        c.drawCircle(edgeX + s * (nLen - 14f), topY + trainH - 18f, 6f, p)
                    }
                    TrainKind.LASTOCHKA -> {
                        val nLen = 50f
                        p.color = Color.rgb(212, 32, 38)
                        val nose = Path().apply {
                            moveTo(edgeX, topY)
                            quadTo(edgeX + s * nLen, topY + 12f, edgeX + s * nLen, topY + trainH)
                            lineTo(edgeX, topY + trainH); close()
                        }
                        c.drawPath(nose, p)
                        p.color = Color.rgb(24, 29, 38)
                        val cab = Path().apply {
                            moveTo(edgeX + s * 4f, topY + 14f); lineTo(edgeX + s * 36f, topY + 46f); lineTo(edgeX + s * 4f, topY + 46f); close()
                        }
                        c.drawPath(cab, p)
                        p.color = if (isFront) Color.rgb(255, 245, 158) else Color.RED
                        c.drawCircle(edgeX + s * (nLen - 10f), topY + trainH - 16f, 5.5f, p)
                    }
                    TrainKind.IVOLGA -> {
                        val nLen = 34f
                        p.color = Color.WHITE
                        val nose = Path().apply {
                            moveTo(edgeX, topY); lineTo(edgeX + s * 16f, topY)
                            lineTo(edgeX + s * nLen, topY + trainH); lineTo(edgeX, topY + trainH); close()
                        }
                        c.drawPath(nose, p)
                        p.color = Color.rgb(255, 98, 31)
                        c.drawRect(min(edgeX, edgeX + s * nLen), topY + trainH - 20f, max(edgeX, edgeX + s * nLen), topY + trainH, p)
                        p.color = Color.rgb(24, 29, 38)
                        val cab = Path().apply {
                            moveTo(edgeX + s * 3f, topY + 12f); lineTo(edgeX + s * 22f, topY + 46f); lineTo(edgeX + s * 3f, topY + 46f); close()
                        }
                        c.drawPath(cab, p)
                        p.color = if (isFront) Color.rgb(255, 245, 158) else Color.RED
                        c.drawCircle(edgeX + s * (nLen - 8f), topY + trainH - 18f, 5f, p)
                    }
                    TrainKind.EP2D -> {
                        val nLen = 14f
                        p.color = Color.rgb(230, 235, 242)
                        c.drawRect(min(edgeX, edgeX + s * nLen), topY, max(edgeX, edgeX + s * nLen), topY + trainH, p)
                        p.color = Color.rgb(232, 116, 23)
                        c.drawRect(min(edgeX, edgeX + s * nLen), topY + trainH - 28f, max(edgeX, edgeX + s * nLen), topY + trainH - 12f, p)
                        p.color = Color.rgb(24, 29, 38)
                        c.drawRect(min(edgeX + s * 2f, edgeX + s * 12f), topY + 14f, max(edgeX + s * 2f, edgeX + s * 12f), topY + 42f, p)
                        p.color = Color.DKGRAY
                        c.drawRect(min(edgeX + s * nLen, edgeX + s * (nLen + 10f)), topY + trainH - 12f, max(edgeX + s * nLen, edgeX + s * (nLen + 10f)), topY + trainH - 5f, p)
                        p.color = if (isFront) Color.rgb(255, 245, 158) else Color.RED
                        c.drawCircle(edgeX + s * (nLen - 3f), topY + trainH - 18f, 5f, p)
                    }
                }

                if (isFront && lit) {
                    p.color = Color.argb((dark * 90).toInt(), 255, 248, 180)
                    val beam = Path().apply {
                        moveTo(edgeX + s * 20f, topY + trainH - 18f)
                        lineTo(edgeX + s * 260f, topY + trainH - 75f)
                        lineTo(edgeX + s * 260f, topY + trainH + 25f); close()
                    }
                    c.drawPath(beam, p)
                }
            }

            if (isLeftHead || isRightHead) {
                val pr = cx + carW * 0.5f
                p.color = Color.DKGRAY; p.strokeWidth = 3f
                c.drawLine(pr - 14f, topY, pr + 8f, topY - 18f, p)
                c.drawLine(pr + 8f, topY - 18f, pr - 10f, topY - 32f, p)
                c.drawRect(pr - 24f, topY - 34f, pr + 6f, topY - 31f, p)
            }

            for (bx in floatArrayOf(cx + 38f, cx + carW - 62f)) {
                p.color = Color.rgb(38, 42, 51)
                c.drawRect(bx - 12f, railY - 16f, bx + 36f, railY - 9f, p)
                for (wx in floatArrayOf(bx, bx + 24f)) {
                    p.color = Color.rgb(58, 65, 77)
                    c.drawCircle(wx, railY - 10f, 10f, p)
                    p.color = Color.rgb(154, 163, 178); p.strokeWidth = 2f
                    c.drawLine(wx - cos(wheelAngle) * 7f, railY - 10f - sin(wheelAngle) * 7f,
                               wx + cos(wheelAngle) * 7f, railY - 10f + sin(wheelAngle) * 7f, p)
                }
            }
        }
    }
    private fun drawStation(c: Canvas, idx: Int, w: Float, platY: Float, dark: Float) {
        p.style = Paint.Style.FILL
        when (idx) {
            0 -> {
                p.color = Color.rgb(218, 198, 172); c.drawRect(w * 0.18f, platY - 220f, w * 0.82f, platY, p)
                p.color = Color.argb(190, 120, 185, 225)
                c.drawArc(w * 0.5f - 130f, platY - 350f, w * 0.5f + 130f, platY - 90f, 180f, 180f, true, p)
                p.color = Color.WHITE; c.drawCircle(w * 0.5f, platY - 180f, 26f, p)
                p.color = Color.rgb(45, 125, 185); c.drawRect(w * 0.72f, platY - 115f, w * 0.72f + 150f, platY, p)
                p.color = Color.rgb(225, 65, 55); c.drawRect(w * 0.71f, platY - 130f, w * 0.71f + 170f, platY - 110f, p)
                p.color = Color.rgb(255, 235, 140); c.drawRect(w * 0.74f, platY - 95f, w * 0.74f + 110f, platY - 50f, p)
            }
            1 -> {
                p.color = Color.rgb(38, 110, 175); c.drawRect(0f, platY + 20f, w, platY + 180f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(165, 55, 55); p.strokeWidth = 6f
                for (i in 0..7) {
                    val ax = i * (w / 7f)
                    c.drawArc(ax - 105f, platY - 125f, ax + 105f, platY + 85f, 180f, 180f, false, p)
                }
                p.style = Paint.Style.FILL
            }
            2 -> {
                p.color = Color.rgb(145, 152, 165); c.drawRect(w * 0.1f, platY - 200f, w * 0.9f, platY, p)
                p.color = Color.rgb(48, 38, 62); c.drawRect(w * 0.68f, platY - 125f, w * 0.68f + 175f, platY, p)
                p.color = Color.rgb(235, 145, 35); c.drawRect(w * 0.67f, platY - 140f, w * 0.67f + 195f, platY - 118f, p)
            }
            3 -> {
                p.color = Color.rgb(148, 72, 58); c.drawRect(w * 0.12f, platY - 190f, w * 0.12f + 260f, platY, p)
                p.color = Color.rgb(110, 115, 125); c.drawRect(w * 0.55f, platY - 230f, w * 0.55f + 65f, platY, p)
            }
            else -> {
                for (i in 0..9) {
                    val tx = 60f + i * (w / 9.5f)
                    p.color = Color.rgb(92, 62, 42); c.drawRect(tx - 6f, platY - 110f, tx + 6f, platY, p)
                    p.color = Color.rgb(38, 115, 58)
                    val tree = Path().apply {
                        moveTo(tx, platY - 210f); lineTo(tx - 42f, platY - 90f); lineTo(tx + 42f, platY - 90f); close()
                    }
                    c.drawPath(tree, p)
                }
                p.color = Color.rgb(28, 138, 62); c.drawCircle(w * 0.85f, platY - 28f, 44f, p)
            }
        }
        for (lx in floatArrayOf(w * 0.22f, w * 0.5f, w * 0.78f)) {
            p.color = Color.DKGRAY; c.drawRect(lx - 3f, platY - 150f, lx + 3f, platY, p)
            p.color = if (dark > 0.25f) Color.YELLOW else Color.LTGRAY; c.drawCircle(lx, platY - 154f, 8f, p)
            if (dark > 0.25f) {
                p.color = Color.argb((dark * 70).toInt(), 255, 245, 150)
                val cone = Path().apply { moveTo(lx, platY - 150f); lineTo(lx - 75f, platY); lineTo(lx + 75f, platY); close() }
                c.drawPath(cone, p)
            }
        }
    }

    private fun drawGuard(c: Canvas, g: Guard, platY: Float, dark: Float) {
        p.style = Paint.Style.FILL
        p.color = if (g.stun > 0f) Color.GRAY else Color.rgb(28, 46, 88)
        c.drawRect(g.x - 14f, platY - 68f, g.x + 14f, platY - 22f, p)
        p.color = Color.rgb(235, 195, 165); c.drawCircle(g.x, platY - 80f, 12f, p)
        p.color = Color.rgb(15, 27, 56); c.drawRect(g.x - 14f, platY - 94f, g.x + 14f, platY - 86f, p)
        if (g.stun <= 0f) {
            p.color = Color.argb(if (dark > 0.25f) 80 else 35, 255, 240, 130)
            val beam = Path().apply {
                moveTo(g.x + g.dir * 14f, platY - 54f)
                lineTo(g.x + g.dir * 165f, platY - 95f)
                lineTo(g.x + g.dir * 165f, platY - 5f); close()
            }
            c.drawPath(beam, p)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceAtMost(0.05f)
        lastNs = now

        val w = width.toFloat()
        val h = height.toFloat()
        val platY = h * 0.74f
        val railY = platY + 18f
        val joyCx = 115f
        val joyCy = h - 105f
        val joyR = 58f
        if (!joyActive) { joyStickX = joyCx; joyStickY = joyCy }

        timeOfDay = (timeOfDay + dt * 0.012f) % 1f
        val dark = drawSky(canvas, w, h)
        if (bannerTimer > 0f) bannerTimer -= dt

        when (state) {
            "MENU" -> {
                drawStation(canvas, 0, w, platY, dark)
                p.color = Color.rgb(68, 72, 82); canvas.drawRect(0f, platY, w, h, p)
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY, w, railY + 6f, p)

                trainX += 520f * dt
                wheelAngle += 18f * dt
                if (trainX > w + 150f) trainX = -trainLen - 150f
                drawRealisticTrain(canvas, railY, dark)

                val mg = Guard(w * 0.68f + sin(now / 1e9f) * 90f, if (cos(now / 1e9f) >= 0f) 1f else -1f)
                drawGuard(canvas, mg, platY, dark)

                p.textAlign = Paint.Align.CENTER; p.textSize = 54f
                p.color = Color.BLACK; canvas.drawText("МОПС ЗАЦЕПЕР", w * 0.5f + 3f, 75f, p)
                p.color = Color.rgb(255, 215, 65); canvas.drawText("МОПС ЗАЦЕПЕР", w * 0.5f, 72f, p)

                p.textSize = 32f
                p.color = Color.rgb(46, 178, 82); canvas.drawRect(42f, h * 0.36f, 272f, h * 0.36f + 72f, p)
                p.color = Color.WHITE; canvas.drawText("ИГРАТЬ", 157f, h * 0.36f + 47f, p)

                p.color = Color.rgb(185, 52, 58); canvas.drawRect(42f, h * 0.36f + 92f, 272f, h * 0.36f + 164f, p)
                p.color = Color.WHITE; canvas.drawText("ВЫЙТИ", 157f, h * 0.36f + 139f, p)

                if (hitRect(42f, h * 0.36f, 272f, h * 0.36f + 72f)) {
                    px = 240f; py = platY; gripped = null; trainX = -trainLen - 150f; inTransit = false
                    state = "PLAYING"
                }
                if (hitRect(42f, h * 0.36f + 92f, 272f, h * 0.36f + 164f)) {
                    (context as? Activity)?.finish()
                }
            }
            "PLAYING" -> {
                if (!inTransit) {
                    drawStation(canvas, stationIdx, w, platY, dark)
                    p.color = Color.rgb(72, 76, 86); canvas.drawRect(0f, platY, w, h, p)
                } else {
                    p.color = if (stationIdx == 1) Color.rgb(35, 105, 170) else Color.rgb(48, 88, 52)
                    canvas.drawRect(0f, platY + 18f, w, h, p)
                }
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY, w, railY + 6f, p)

                if (!inTransit && stationIdx == 3 && depotCoinActive) {
                    p.color = Color.rgb(255, 215, 0); canvas.drawCircle(520f, platY - 18f, 12f, p)
                    if (abs(px - 520f) < 35f) {
                        coins += 20; depotCoinActive = false; bannerText = "+20 МОНЕТ В ДЕПО!"; bannerTimer = 2f
                    }
                }

                if (inTransit) {
                    val spd = if (emergencyStopped) 0f else trainKind.speed
                    trainX = w * 0.5f - trainLen * 0.5f + sin(now / 3e7f) * 2f
                    travelProg += spd * dt * 0.18f
                    scarfWave += dt * (spd / 120f)
                    wheelAngle += trainDir * (spd / 25f) * dt

                    if (wanted >= 4 && !emergencyStopped && travelProg > 35f) {
                        emergencyStopped = true
                        bannerText = "4 ЗВЕЗДЫ! ЭКСТРЕННАЯ ОСТАНОВКА ПОЕЗДА!"; bannerTimer = 3.5f
                        guards = mutableListOf(Guard(w * 0.15f, 1f), Guard(w * 0.85f, -1f))
                    }

                    gripped?.let { spot ->
                        if (!emergencyStopped) {
                            var risk = spot.risk * (spd / 320f)
                            if (stationIdx == 1) risk *= 1.45f
                            if (hasGloves) risk *= 0.45f
                            if (Random.nextFloat() < risk * dt) {
                                gripped = null; inTransit = false; emergencyStopped = false
                                px = w * 0.4f; py = platY
                                bannerText = "ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 2.5f
                            }
                        }
                    }

                    if (travelProg >= 100f) {
                        inTransit = false; travelProg = 0f
                        stationIdx = if (trainDir > 0f) (stationIdx + 1) % 5 else (stationIdx + 4) % 5
                        depotCoinActive = true
                        val gCount = when (stationIdx) { 2 -> 3; 4 -> 0; else -> 1 + wanted / 2 }
                        guards = MutableList(gCount) { i -> Guard(400f + i * 170f, if (i % 2 == 0) -1f else 1f) }
                        gripped?.let { spot ->
                            val earned = (trainKind.reward * spot.mult * (if (stationIdx == 2) 1.5f else 1f)).toInt()
                            coins += earned
                            bannerText = "ПРИБЫЛИ! +$earned МОНЕТ ЗА ЗАЦЕП"; bannerTimer = 2.5f
                        }
                        trainX = w * 0.5f - trainLen * 0.5f; stopping = true
                        stopTimer = if (stationIdx == 3) 8.5f else 5f
                    }
                } else if (stopping) {
                    stopTimer -= dt
                    if (stopTimer <= 0f) stopping = false
                } else {
                    val spd = trainKind.speed * 0.65f
                    trainX += trainDir * spd * dt
                    wheelAngle += trainDir * (spd / 25f) * dt
                    val cx = w * 0.5f - trainLen * 0.5f
                    if (abs(trainX - cx) < 14f && nextTrainTimer <= 0f) {
                        trainX = cx; stopping = true; stopTimer = if (stationIdx == 3) 8.5f else 4.5f; nextTrainTimer = 7f
                    }
                    if ((trainDir > 0f && trainX > w + 150f) || (trainDir < 0f && trainX < -trainLen - 150f)) {
                        if (gripped != null) { inTransit = true; travelProg = 0f }
                        else {
                            nextTrainTimer -= dt
                            if (nextTrainTimer <= 0f) {
                                trainKind = TrainKind.values()[Random.nextInt(4)]
                                trainDir = if (Random.nextBoolean()) 1f else -1f
                                trainX = if (trainDir > 0f) -trainLen - 100f else w + 100f
                            }
                        }
                    }
                }
                drawRealisticTrain(canvas, railY, dark)

                p.color = Color.argb(46, 255, 255, 255); canvas.drawCircle(joyCx, joyCy, joyR, p)
                p.color = Color.argb(150, 255, 255, 255); canvas.drawCircle(joyStickX, joyStickY, 24f, p)

                val jumpL = w - 115f; val jumpT = h - 135f
                val gripL = w - 220f; val gripT = h - 125f
                val batL  = w - 320f; val batT  = h - 125f

                p.color = Color.argb(215, 65, 165, 235); canvas.drawCircle(jumpL + 42f, jumpT + 42f, 40f, p)
                p.color = Color.WHITE
                val arr = Path().apply {
                    moveTo(jumpL + 42f, jumpT + 20f); lineTo(jumpL + 24f, jumpT + 54f); lineTo(jumpL + 60f, jumpT + 54f); close()
                }
                canvas.drawPath(arr, p)

                val nearShop = !inTransit && ((stationIdx == 0 && px > w * 0.68f) || (stationIdx == 2 && px > w * 0.65f))
                val gLabel = when { nearShop -> "ЛАРЁК"; gripped != null -> "СЛЕЗТЬ"; else -> "ЗАЦЕП" }
                p.color = Color.argb(230, 235, 155, 42); canvas.drawRect(gripL, gripT, gripL + 86f, gripT + 74f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 20f
                canvas.drawText(gLabel, gripL + 43f, gripT + 44f, p)

                if (hasBat) {
                    p.color = Color.argb(230, 195, 58, 58); canvas.drawRect(batL, batT, batL + 82f, batT + 74f, p)
                    p.color = Color.WHITE; canvas.drawText("БИТА", batL + 41f, batT + 44f, p)
                }

                if (!grabbed) {
                    val rSpd = if (hasSneakers) 290f else 220f
                    if (gripped != null) {
                        px = trainX + gripOffX; py = railY + gripOffY; facing = trainDir
                        if (hitRect(gripL, gripT, gripL + 86f, gripT + 74f) || hitRect(jumpL, jumpT, jumpL + 84f, jumpT + 84f)) {
                            gripped = null; vy = -340f
                            if (inTransit) { inTransit = false; emergencyStopped = false; py = platY }
                        }
                    } else {
                        vx = joyValX * rSpd
                        if (abs(joyValX) > 0.1f) { facing = sign(joyValX); scarfWave += dt * 1.4f }
                        if (hitRect(jumpL, jumpT, jumpL + 84f, jumpT + 84f) && onGround) { vy = -440f; onGround = false }
                        vy += 980f * dt
                        px = (px + vx * dt).coerceIn(30f, w - 30f)
                        py += vy * dt
                        if (py >= platY) { py = platY; vy = 0f; onGround = true }

                        if (!inTransit && stationIdx == 4 && px > w * 0.8f && wanted > 0) {
                            bushTimer += dt
                            if (bushTimer >= 3.5f) { wanted--; bushTimer = 0f; bannerText = "РОЗЫСК СНИЖЕН В КУСТАХ!"; bannerTimer = 2f }
                        } else bushTimer = 0f

                        if (hitRect(gripL, gripT, gripL + 86f, gripT + 74f)) {
                            if (nearShop) state = "SHOP"
                            else if (px in (trainX - 75f)..(trainX + trainLen + 75f)) {
                                val rel = px - trainX
                                val carW = (trainLen - 48f) / 3f
                                val inAcc = abs(rel - (carW + 12f)) < 32f || abs(rel - (carW * 2f + 36f)) < 32f
                                val spot = when {
                                    py < platY - 45f -> GripSpot.ROOF
                                    inAcc -> GripSpot.ACCORDION
                                    rel < 45f || rel > trainLen - 45f -> GripSpot.NOSE
                                    else -> GripSpot.WALL
                                }
                                gripped = spot
                                gripOffX = rel.coerceIn(-55f, trainLen + 55f)
                                gripOffY = when (spot) { GripSpot.ROOF -> -trainH - 16f; GripSpot.WALL -> -46f; else -> -28f }
                                bannerText = "ЗАЦЕП: ${spot.label}"; bannerTimer = 1.8f
                            }
                        }
                    }
                }
                if (hasBat && hitRect(batL, batT, batL + 82f, batT + 74f)) {
                    for (g in guards) {
                        if (abs(g.x - px) < 85f && g.stun <= 0f) {
                            g.stun = 5f; wanted = min(4, wanted + 2); grabbed = false
                            bannerText = "УДАР БИТОЙ! +2 ЗВЕЗДЫ РОЗЫСКА!"; bannerTimer = 2.5f
                        }
                    }
                }

                for (g in guards) {
                    if (!inTransit || emergencyStopped) {
                        drawGuard(canvas, g, platY, dark)
                        if (g.stun > 0f) { g.stun -= dt; continue }
                        val sees = abs(g.x - px) < 165f && (gripped != null || wanted > 0)
                        if (sees) {
                            g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                            g.x += g.dir * 145f * dt
                            if (gripped != null && wanted == 0) wanted = 1
                        } else {
                            g.x += g.dir * 65f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                        }
                        if (abs(g.x - px) < 34f && !grabbed) {
                            grabbed = true; gripped = null; escapeProg = 0.25f; grabTimer = 3.2f
                        }
                    }
                }

                if (grabbed) {
                    grabTimer -= dt
                    val el = w * 0.5f - 140f; val et = h * 0.42f
                    p.color = Color.rgb(220, 38, 46); canvas.drawRect(el, et, el + 280f, et + 82f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 28f
                    canvas.drawText("ВЫРВАТЬСЯ!", w * 0.5f, et + 42f, p)
                    p.color = Color.rgb(255, 215, 0); canvas.drawRect(el + 20f, et + 56f, el + 20f + 240f * escapeProg, et + 68f, p)

                    if (hitRect(el, et, el + 280f, et + 82f)) escapeProg += 0.22f
                    if (escapeProg >= 1f) {
                        grabbed = false; wanted = min(4, wanted + 1)
                        px = (px - facing * 95f).coerceIn(40f, w - 40f)
                        bannerText = "ВЫРВАЛСЯ! +1 ЗВЕЗДА РОЗЫСКА!"; bannerTimer = 2f
                    } else if (grabTimer <= 0f) {
                        grabbed = false
                        val st = max(1, wanted)
                        jailMax = min(20f, st * 5f); jailTimer = jailMax
                        if (st >= 4) {
                            val lost = coins / 2; coins -= lost; hasBat = false
                            jailReport = "4 ЗВЕЗДЫ (ХАОС): ИЗЪЯТО 50% МОНЕТ (-$lost) И БИТА!"
                        } else {
                            val fine = min(coins, st * 25); coins -= fine
                            jailReport = "РОЗЫСК $st ЗВ.: ШТРАФ -$fine МОНЕТ."
                        }
                        wanted = 0; stationIdx = 0; inTransit = false; emergencyStopped = false; state = "JAIL"
                    }
                }

                drawPug(canvas, px, py - 12f, facing, if (gripped != null) trainKind.speed else abs(vx))

                p.color = Color.argb(205, 18, 22, 32); canvas.drawRect(12f, 10f, w - 12f, 52f, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 20f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText("МОНЕТЫ: $coins", 24f, 38f, p)
                for (s in 0..3) {
                    p.color = if (s < wanted) Color.rgb(255, 215, 0) else Color.DKGRAY
                    canvas.drawCircle(205f + s * 24f, 31f, 8f, p)
                }
                val curKmh = if (emergencyStopped) 0 else if (inTransit) trainKind.kmh else (trainKind.kmh * 0.65f).toInt()
                val arrTxt = if (trainDir > 0f) "->" else "<-"
                p.color = Color.rgb(125, 235, 155)
                canvas.drawText("${stationNames[stationIdx]} | ${trainKind.title} $arrTxt $curKmh КМ/Ч", 315f, 38f, p)

                if (bannerTimer > 0f) {
                    p.textAlign = Paint.Align.CENTER; p.color = Color.YELLOW; p.textSize = 24f
                    canvas.drawText(bannerText, w * 0.5f, 86f, p)
                }
            }

            "SHOP" -> {
                p.color = Color.argb(240, 14, 18, 28); canvas.drawRect(0f, 0f, w, h, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 28f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText(if (stationIdx == 2) "ПОДПОЛЬНЫЙ МАГАЗИН (СТ. 3)" else "ВОКЗАЛЬНЫЙ ЛАРЁК (СТ. 1)", 36f, 52f, p)
                p.textAlign = Paint.Align.RIGHT; p.color = Color.WHITE
                canvas.drawText("МОНЕТЫ: $coins", w - 36f, 52f, p)

                val items = if (stationIdx == 2) listOf(
                    Triple("БИТА", "Оглушает ТБ (+2 зв.)", 150 to hasBat),
                    Triple("ДЫМ. ШАШКА", "Сброс 1 звезды", 80 to false),
                    Triple("ПЕРЧАТКИ", "Меньше шанс срыва", 120 to hasGloves)
                ) else listOf(
                    Triple("ПЕРЧАТКИ", "Хват на Сапсане", 120 to hasGloves),
                    Triple("КРОССОВКИ", "Быстрее бег от ТБ", 100 to hasSneakers),
                    Triple("ОТКУП ТБ", "Снять 1 звезду", 60 to (wanted == 0))
                )
                val cw = (w - 120f) / 3f
                items.forEachIndexed { i, (name, desc, prOwn) ->
                    val (price, owned) = prOwn
                    val cx = 36f + i * (cw + 24f)
                    p.color = Color.rgb(32, 38, 54); canvas.drawRect(cx, 85f, cx + cw, h - 100f, p)
                    p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.textSize = 24f
                    canvas.drawText(name, cx + 16f, 125f, p)
                    p.color = Color.LTGRAY; p.textSize = 18f
                    canvas.drawText(desc, cx + 16f, 158f, p)

                    val bTop = h - 165f
                    p.color = if (owned) Color.DKGRAY else if (coins >= price) Color.rgb(45, 168, 82) else Color.rgb(120, 52, 52)
                    canvas.drawRect(cx + 16f, bTop, cx + cw - 16f, bTop + 50f, p)
                    p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 20f
                    canvas.drawText(if (owned) "КУПЛЕНО" else "КУПИТЬ: $price", cx + cw * 0.5f, bTop + 32f, p)

                    if (!owned && coins >= price && hitRect(cx + 16f, bTop, cx + cw - 16f, bTop + 50f)) {
                        coins -= price
                        if (stationIdx == 2) when (i) { 0 -> hasBat = true; 1 -> wanted = max(0, wanted - 1); 2 -> hasGloves = true }
                        else when (i) { 0 -> hasGloves = true; 1 -> hasSneakers = true; 2 -> wanted = max(0, wanted - 1) }
                    }
                }
                p.color = Color.rgb(217, 56, 58); canvas.drawRect(w - 210f, h - 76f, w - 36f, h - 24f, p)
                p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 22f
                canvas.drawText("ЗАКРЫТЬ", w - 123f, h - 42f, p)
                if (hitRect(w - 210f, h - 76f, w - 36f, h - 24f)) state = "PLAYING"
            }

            "JAIL" -> {
                jailTimer = max(0f, jailTimer - dt)
                p.color = Color.rgb(24, 26, 34); canvas.drawRect(0f, 0f, w, h, p)
                p.color = Color.GRAY
                for (i in 0..7) canvas.drawRect(w * 0.28f + i * 50f, 100f, w * 0.28f + i * 50f + 9f, 290f, p)
                p.textAlign = Paint.Align.CENTER; p.textSize = 26f; p.color = Color.RED
                canvas.drawText("ОТДЕЛЕНИЕ ТРАНСПОРТНОЙ БЕЗОПАСНОСТИ", w * 0.5f, 65f, p)
                p.textSize = 20f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText(jailReport, w * 0.5f, 330f, p)

                val bw = 380f
                p.color = Color.DKGRAY; canvas.drawRect(w * 0.5f - bw * 0.5f, 355f, w * 0.5f + bw * 0.5f, 375f, p)
                p.color = Color.rgb(79, 168, 232); canvas.drawRect(w * 0.5f - bw * 0.5f, 355f, w * 0.5f - bw * 0.5f + bw * (1f - jailTimer / jailMax), 375f, p)

                val ol = w * 0.5f - 150f; val ot = h - 84f
                if (jailTimer > 0f) {
                    p.color = Color.DKGRAY; canvas.drawRect(ol, ot, ol + 300f, ot + 58f, p)
                    p.color = Color.LTGRAY; p.textSize = 22f
                    canvas.drawText("ОСТАЛОСЬ: ${"%.1f".format(jailTimer)} СЕК", w * 0.5f, ot + 36f, p)
                } else {
                    p.color = Color.rgb(46, 178, 82); canvas.drawRect(ol, ot, ol + 300f, ot + 58f, p)
                    p.color = Color.WHITE; p.textSize = 22f
                    canvas.drawText("ВЫЙТИ НА ВОКЗАЛ", w * 0.5f, ot + 36f, p)
                    if (hitRect(ol, ot, ol + 300f, ot + 58f)) {
                        px = 240f; py = platY; guards = mutableListOf(Guard(760f, -1f)); state = "PLAYING"
                    }
                }
            }
        }

        synchronized(taps) { taps.clear() }
        invalidate()
    }
}
