package com.mops.zaceper

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.media.AudioManager
import android.media.ToneGenerator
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

object SoundFX {
    private val tg = try { ToneGenerator(AudioManager.STREAM_MUSIC, 85) } catch (_: Exception) { null }
    fun play(tone: Int, ms: Int = 90) {
        try { tg?.startTone(tone, ms) } catch (_: Exception) {}
    }
    fun horn() = play(ToneGenerator.TONE_DTMF_1, 320)
    fun siren() = play(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 260)
    fun coin() = play(ToneGenerator.TONE_PROP_ACK, 110)
    fun jump() = play(ToneGenerator.TONE_PROP_BEEP, 65)
    fun hit() = play(ToneGenerator.TONE_CDMA_ABBR_ALERT, 160)
    fun wheel() = play(ToneGenerator.TONE_DTMF_0, 35)
}

enum class TrainKind(val title: String, val kmh: Int, val speed: Float, val reward: Int) {
    EP2D("ЭП2Д", 95, 220f, 25),
    IVOLGA("ИВОЛГА", 120, 290f, 40),
    LASTOCHKA("ЛАСТОЧКА", 160, 390f, 65),
    SAPSAN("САПСАН", 240, 540f, 110)
}

enum class GripSpot(val label: String, val mult: Float, val risk: Float) {
    ACCORDION("ГАРМОШКА", 0.8f, 0.015f),
    NOSE("НОС / СЦЕПКА", 1.0f, 0.045f),
    ROOF("КРЫША", 1.5f, 0.085f),
    WALL("СТЕНА ВАГОНА", 2.0f, 0.13f)
}

class Guard(var x: Float, var dir: Float, var stun: Float = 0f, var spotTimer: Float = 0f)
class GameView(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastNs = System.nanoTime()

    private val vw = 1280f
    private var vh = 600f
    private var scaleFactor = 1f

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

    private var trainPhase = "ARRIVING"
    private var currentSpeedKmh = 60
    private var bgScroll = 0f

    private var jailTimer = 0f
    private var jailMax = 5f
    private var jailReport = ""
    private var bannerText = ""
    private var bannerTimer = 0f
    private var depotCoinActive = true
    private var wheelAngle = 0f

    // Игрок (Мопс) + Выносливость и Кофе
    private var px = 220f
    private var py = 0f
    private var vx = 0f
    private var vy = 0f
    private var facing = 1f
    private var onGround = true
    private var gripped: GripSpot? = null
    private var gripOffX = 0f
    private var gripOffY = 0f
    private var coins = 120
    private var wanted = 0
    private var wantedCooldown = 0f
    private var hasGloves = false
    private var hasSneakers = false
    private var hasBat = false
    private var coffeeCount = 1

    // Спринт (5 сек бега, 4 сек восстановление)
    private var stamina = 1.0f
    private var isSprinting = false
    private var sprintExhausted = false

    private var grabbed = false
    private var escapeProg = 0f
    private var grabTimer = 0f
    private var bushTimer = 0f
    private var scarfWave = 0f

    private var trainKind = TrainKind.SAPSAN
    private var trainDir = 1f
    private var trainX = -1050f
    private val trainLen = 960f
    private val trainH = 90f
    private var stopTimer = 0f
    private var emergencyStopped = false
    private var travelProg = 0f

    private var guards = mutableListOf(Guard(840f, -1f))

    private var joyActive = false
    private var joyPointerId = -1
    private var joyValX = 0f
    private var joyStickX = 115f
    private var joyStickY = 0f
    private val taps = mutableListOf<PointF>()
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width == 0 || height == 0) return true
        scaleFactor = width.toFloat() / vw
        vh = height.toFloat() / scaleFactor

        val joyCx = 115f
        val joyCy = vh - 95f
        val joyR = 62f

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val tx = event.getX(idx) / scaleFactor
                val ty = event.getY(idx) / scaleFactor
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
                        val dx = event.getX(pIdx) / scaleFactor - joyCx
                        val dy = event.getY(pIdx) / scaleFactor - joyCy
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
            timeOfDay < 0.4f -> Triple(Color.rgb(66, 152, 238), Color.rgb(186, 226, 255), 0f)
            timeOfDay < 0.65f -> {
                val t = (timeOfDay - 0.4f) / 0.25f
                Triple(blend(Color.rgb(66, 152, 238), Color.rgb(88, 36, 98), t),
                       blend(Color.rgb(186, 226, 255), Color.rgb(235, 128, 72), t), t * 0.35f)
            }
            timeOfDay < 0.9f -> {
                val t = ((timeOfDay - 0.65f) / 0.15f).coerceIn(0f, 1f)
                Triple(blend(Color.rgb(88, 36, 98), Color.rgb(15, 21, 44), t),
                       blend(Color.rgb(235, 128, 72), Color.rgb(34, 44, 78), t), 0.35f + t * 0.45f)
            }
            else -> {
                val t = (timeOfDay - 0.9f) / 0.1f
                Triple(blend(Color.rgb(15, 21, 44), Color.rgb(66, 152, 238), t),
                       blend(Color.rgb(34, 44, 78), Color.rgb(186, 226, 255), t), 0.8f * (1f - t))
            }
        }
        p.shader = LinearGradient(0f, 0f, 0f, h, top, bot, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        if (dark > 0.45f) {
            p.color = Color.argb((dark * 255).toInt(), 255, 255, 225)
            for (i in 0 until 28) {
                c.drawCircle(((i * 197) % 1000) / 1000f * w, ((i * 89) % 450) / 1000f * h, 2.5f, p)
            }
        }
        return dark
    }

    private fun drawPug(c: Canvas, x: Float, y: Float, f: Float, spd: Float) {
        val bodyCol = Color.rgb(228, 188, 134)
        val shadeCol = Color.rgb(192, 150, 96)
        val darkCol = Color.rgb(42, 30, 26)
        val scarfCol = Color.rgb(220, 38, 44)

        p.style = Paint.Style.FILL
        p.color = bodyCol
        c.drawCircle(x - f * 24f, y - 19f, 9f, p)
        p.color = shadeCol
        c.drawCircle(x - f * 24f, y - 19f, 4f, p)

        p.color = shadeCol
        c.drawCircle(x - f * 13f, y + 7f, 6.5f, p)
        c.drawCircle(x + f * 14f, y + 7f, 6.5f, p)

        p.color = bodyCol
        c.drawOval(x - 24f, y - 22f, x + 24f, y + 9f, p)

        val nx = x + f * 11f
        val stretch = (spd / 220f).coerceIn(0.45f, 2.5f)
        val w1 = sin(scarfWave * 8f) * 6f
        val w2 = sin(scarfWave * 8f + 1.5f) * 9f
        p.color = scarfCol
        c.drawCircle(nx, y - 13f, 9.5f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6.5f
        p.strokeCap = Paint.Cap.ROUND
        val path = Path().apply {
            moveTo(nx, y - 15f)
            lineTo(nx - f * 26f * stretch, y - 19f + w1)
            lineTo(nx - f * 48f * stretch, y - 12f + w2)
        }
        c.drawPath(path, p)

        p.style = Paint.Style.FILL
        val hx = x + f * 21f
        val hy = y - 17f
        p.color = bodyCol
        c.drawCircle(hx, hy, 14.5f, p)
        p.color = darkCol
        c.drawCircle(hx + f * 7.5f, hy + 2f, 7.5f, p)
        c.drawOval(hx - f * 3.5f - 6.5f, hy - 8.5f, hx - f * 3.5f + 6.5f, hy + 1f, p)
        p.color = Color.WHITE
        c.drawCircle(hx + f * 4.5f, hy - 3.5f, 3.6f, p)
        p.color = Color.BLACK
        c.drawCircle(hx + f * 5.5f, hy - 3.5f, 1.9f, p)

        if (!grabbed) {
            p.color = Color.rgb(245, 118, 158)
            p.strokeWidth = 3.8f
            c.drawLine(hx + f * 8.5f, hy + 5f, hx - f * (6f + stretch * 5f), hy + 6.5f + w1 * 0.3f, p)
        }
    }
    private fun drawRealisticTrain(c: Canvas, railY: Float, dark: Float) {
        val topY = railY - trainH - 16f
        val lit = dark > 0.25f
        val accW = 28f
        val carW = (trainLen - accW * 2f) / 3f

        p.style = Paint.Style.FILL
        p.color = Color.rgb(88, 94, 108)
        var pxPole = floor((trainX + bgScroll * 0.5f) / 420f) * 420f - bgScroll * 0.5f
        while (pxPole < trainX + trainLen + 420f) {
            c.drawRect(pxPole, topY - 110f, pxPole + 8f, railY, p)
            c.drawRect(pxPole - 30f, topY - 88f, pxPole + 38f, topY - 84f, p)
            pxPole += 420f
        }
        p.color = Color.argb(140, 60, 66, 78)
        c.drawRect(0f, topY - 82f, vw, topY - 80f, p)

        for (g in 0..1) {
            val gx = trainX + carW * (g + 1) + accW * g
            p.style = Paint.Style.FILL
            p.color = Color.rgb(46, 50, 58)
            c.drawRoundRect(gx - 2f, topY + 6f, gx + accW + 2f, topY + trainH - 2f, 6f, 6f, p)
            p.color = Color.rgb(24, 26, 32)
            for (s in 0..4) {
                val lx = gx + 3f + s * 5f
                c.drawRect(lx, topY + 7f, lx + 2.2f, topY + trainH - 3f, p)
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.5f
            p.color = Color.rgb(20, 22, 28)
            c.drawRoundRect(gx - 2f, topY + 6f, gx + accW + 2f, topY + trainH - 2f, 6f, 6f, p)
        }

        for (i in 0..2) {
            val cx = trainX + i * (carW + accW)
            val isLeftHead = (i == 0)
            val isRightHead = (i == 2)
            val noseExt = when (trainKind) {
                TrainKind.SAPSAN -> 92f
                TrainKind.LASTOCHKA -> 48f
                TrainKind.IVOLGA -> 36f
                TrainKind.EP2D -> 22f
            }
            val leftX = if (isLeftHead) cx - noseExt else cx
            val rightX = if (isRightHead) cx + carW + noseExt else cx + carW

            val (bodyCol, roofCol, stripeMain, skirtCol) = when (trainKind) {
                TrainKind.SAPSAN -> arrayOf(Color.rgb(246, 248, 252), Color.rgb(218, 38, 44), Color.rgb(25, 78, 175), Color.rgb(218, 38, 44))
                TrainKind.LASTOCHKA -> arrayOf(Color.rgb(214, 220, 228), Color.rgb(120, 128, 140), Color.rgb(214, 34, 40), Color.rgb(58, 64, 74))
                TrainKind.IVOLGA -> arrayOf(Color.rgb(248, 250, 252), Color.rgb(92, 98, 110), Color.rgb(34, 38, 46), Color.rgb(242, 96, 28))
                TrainKind.EP2D -> arrayOf(Color.rgb(232, 236, 242), Color.rgb(148, 156, 168), Color.rgb(236, 124, 24), Color.rgb(96, 104, 116))
            }

            // Фирменный аэродинамический силуэт вагона и носа (для Сапсана — острый клюв!)
            val carPath = Path()
            if (trainKind == TrainKind.SAPSAN && (isLeftHead || isRightHead)) {
                if (isLeftHead) {
                    carPath.moveTo(rightX, topY)
                    carPath.lineTo(cx + 12f, topY)
                    carPath.quadTo(cx - 28f, topY + 6f, leftX, topY + trainH - 18f)
                    carPath.quadTo(leftX - 2f, topY + trainH, leftX + 18f, topY + trainH)
                    carPath.lineTo(rightX, topY + trainH)
                    carPath.close()
                } else {
                    carPath.moveTo(leftX, topY)
                    carPath.lineTo(cx + carW - 12f, topY)
                    carPath.quadTo(cx + carW + 28f, topY + 6f, rightX, topY + trainH - 18f)
                    carPath.quadTo(rightX + 2f, topY + trainH, rightX - 18f, topY + trainH)
                    carPath.lineTo(leftX, topY + trainH)
                    carPath.close()
                }
            } else {
                carPath.addRoundRect(leftX, topY, rightX, topY + trainH, 24f, 24f, Path.Direction.CW)
            }

            p.style = Paint.Style.FILL
            p.color = bodyCol
            c.drawPath(carPath, p)

            c.save()
            c.clipPath(carPath)

            p.color = roofCol
            c.drawRect(leftX - 10f, topY, rightX + 10f, topY + 8f, p)
            p.color = stripeMain
            c.drawRect(leftX - 10f, topY + trainH - 30f, rightX + 10f, topY + trainH - 16f, p)
            p.color = skirtCol
            c.drawRect(leftX - 10f, topY + trainH - 16f, rightX + 10f, topY + trainH + 5f, p)

            val winFill = if (lit) Color.rgb(255, 212, 82) else Color.rgb(52, 68, 86)
            val winStroke = if (lit) Color.rgb(225, 140, 35) else Color.rgb(34, 44, 58)

            val winStart = cx + 44f
            val winEnd = cx + carW - 44f
            val winCount = 6
            val slotW = (winEnd - winStart) / winCount
            for (wi in 0 until winCount) {
                val wx1 = winStart + wi * slotW + 4f
                val wx2 = wx1 + slotW - 8f
                val wy1 = topY + 18f
                val wy2 = topY + 48f
                p.style = Paint.Style.FILL
                p.color = winFill
                c.drawRoundRect(wx1, wy1, wx2, wy2, 7f, 7f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.5f
                p.color = winStroke
                c.drawRoundRect(wx1, wy1, wx2, wy2, 7f, 7f, p)
            }
            for (dx in floatArrayOf(cx + 14f, cx + carW - 36f)) {
                p.style = Paint.Style.FILL
                p.color = Color.argb(40, 0, 0, 0)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 8f, 8f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.2f
                p.color = if (trainKind == TrainKind.SAPSAN) Color.rgb(218, 38, 44) else Color.rgb(75, 82, 94)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 8f, 8f, p)
                c.drawLine(dx + 11f, topY + 14f, dx + 11f, topY + trainH - 4f, p)
                p.style = Paint.Style.FILL
                p.color = winFill
                c.drawRoundRect(dx + 4f, topY + 19f, dx + 18f, topY + 44f, 4f, 4f, p)
            }

            // Фирменные кабины (у Сапсана — вытянутое треугольно-обтекаемое стекло)
            if (isLeftHead) {
                val isFront = trainDir < 0f
                p.style = Paint.Style.FILL
                p.color = Color.rgb(28, 36, 48)
                if (trainKind == TrainKind.SAPSAN) {
                    val cab = Path().apply {
                        moveTo(cx - 6f, topY + 15f)
                        lineTo(leftX + 22f, topY + 48f)
                        lineTo(cx - 6f, topY + 48f); close()
                    }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(leftX + 10f, topY + 16f, cx - 6f, topY + 46f, 10f, 10f, p)
                }
                p.style = Paint.Style.FILL
                p.color = if (isFront) Color.rgb(255, 232, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(leftX + 14f, topY + trainH - 22f, 6.5f, p)
            }
            if (isRightHead) {
                val isFront = trainDir > 0f
                p.style = Paint.Style.FILL
                p.color = Color.rgb(28, 36, 48)
                if (trainKind == TrainKind.SAPSAN) {
                    val cab = Path().apply {
                        moveTo(cx + carW + 6f, topY + 15f)
                        lineTo(rightX - 22f, topY + 48f)
                        lineTo(cx + carW + 6f, topY + 48f); close()
                    }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(cx + carW + 6f, topY + 16f, rightX - 10f, topY + 46f, 10f, 10f, p)
                }
                p.style = Paint.Style.FILL
                p.color = if (isFront) Color.rgb(255, 232, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(rightX - 14f, topY + trainH - 22f, 6.5f, p)
            }
            c.restore()

            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.5f
            p.color = Color.rgb(42, 48, 58)
            c.drawPath(carPath, p)

            if ((isLeftHead && trainDir < 0f) || (isRightHead && trainDir > 0f)) {
                val s = if (isLeftHead) -1f else 1f
                val fx = if (isLeftHead) leftX + 10f else rightX - 10f
                p.style = Paint.Style.FILL
                p.color = Color.argb(if (lit) 95 else 35, 255, 245, 165)
                val beam = Path().apply {
                    moveTo(fx, topY + trainH - 22f)
                    lineTo(fx + s * 240f, topY + trainH - 68f)
                    lineTo(fx + s * 240f, topY + trainH + 22f); close()
                }
                c.drawPath(beam, p)
            }

            p.style = Paint.Style.FILL
            p.color = if (trainKind == TrainKind.SAPSAN) Color.rgb(25, 78, 175) else Color.rgb(218, 38, 44)
            c.drawRoundRect(cx + carW * 0.42f, topY - 7f, cx + carW * 0.58f, topY, 3f, 3f, p)
            if (isLeftHead || isRightHead) {
                val pr = cx + carW * 0.5f
                p.strokeWidth = 3f; p.color = Color.rgb(55, 62, 74)
                c.drawLine(pr - 14f, topY - 7f, pr + 8f, topY - 24f, p)
                c.drawLine(pr + 8f, topY - 24f, pr - 10f, topY - 38f, p)
                c.drawRect(pr - 24f, topY - 40f, pr + 6f, topY - 37f, p)
            }

            for (bx in floatArrayOf(cx + 36f, cx + carW - 64f)) {
                p.style = Paint.Style.FILL
                p.color = Color.rgb(44, 50, 60)
                c.drawRect(bx - 6f, railY - 17f, bx + 34f, railY - 10f, p)
                for (wx in floatArrayOf(bx, bx + 28f)) {
                    p.style = Paint.Style.FILL
                    p.color = Color.rgb(66, 74, 86)
                    c.drawCircle(wx, railY - 11f, 11.5f, p)
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = 2.2f
                    p.color = Color.rgb(30, 34, 42)
                    c.drawCircle(wx, railY - 11f, 11.5f, p)
                    p.color = Color.rgb(175, 184, 198)
                    c.drawLine(wx - cos(wheelAngle) * 8f, railY - 11f - sin(wheelAngle) * 8f,
                               wx + cos(wheelAngle) * 8f, railY - 11f + sin(wheelAngle) * 8f, p)
                    c.drawLine(wx - cos(wheelAngle + 1.57f) * 8f, railY - 11f - sin(wheelAngle + 1.57f) * 8f,
                               wx + cos(wheelAngle + 1.57f) * 8f, railY - 11f + sin(wheelAngle + 1.57f) * 8f, p)
                }
            }
        }
    }
    private fun drawScheduleBoard(c: Canvas, x: Float, y: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.rgb(26, 30, 40)
        c.drawRoundRect(x, y, x + 310f, y + 76f, 10f, 10f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(95, 105, 125)
        c.drawRoundRect(x, y, x + 310f, y + 76f, 10f, 10f, p)
        p.style = Paint.Style.FILL; p.color = Color.DKGRAY
        c.drawRect(x + 28f, y + 76f, x + 36f, y + 112f, p)
        c.drawRect(x + 274f, y + 76f, x + 282f, y + 112f, p)

        val nextSt = if (trainDir > 0f) (stationIdx + 1) % 5 else (stationIdx + 4) % 5
        val dirArr = if (trainDir > 0f) "->" else "<-"
        val statusStr = when (trainPhase) {
            "ARRIVING" -> "ПРИБЫВАЕТ"
            "STOPPED" -> "ОТПР: ${ceil(stopTimer).toInt()} СЕК"
            else -> "УХОДИТ"
        }
        p.textAlign = Paint.Align.LEFT; p.textSize = 16f; p.color = Color.rgb(255, 195, 45)
        c.drawText("1 ПУТЬ: ${trainKind.title} $dirArr", x + 14f, y + 26f, p)
        p.color = Color.rgb(120, 240, 150)
        c.drawText("ДО: ${stationNames[nextSt].substring(3)}", x + 14f, y + 47f, p)
        p.color = Color.rgb(255, 110, 110)
        c.drawText(statusStr, x + 14f, y + 67f, p)
    }

    private fun drawPhoneSpeedometer(c: Canvas, x: Float, y: Float, kmh: Int) {
        p.style = Paint.Style.FILL
        p.color = Color.rgb(24, 28, 36)
        c.drawRoundRect(x, y, x + 118f, y + 66f, 12f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(130, 145, 170)
        c.drawRoundRect(x, y, x + 118f, y + 66f, 12f, 12f, p)
        p.style = Paint.Style.FILL
        p.color = Color.rgb(12, 42, 68)
        c.drawRoundRect(x + 8f, y + 6f, x + 104f, y + 60f, 6f, 6f, p)
        p.color = Color.GRAY
        c.drawCircle(x + 111f, y + 33f, 3f, p)

        p.textAlign = Paint.Align.CENTER
        p.textSize = 23f
        p.color = if (kmh > 180) Color.rgb(255, 95, 95) else Color.rgb(95, 245, 175)
        c.drawText("$kmh", x + 56f, y + 34f, p)
        p.textSize = 13f
        p.color = Color.LTGRAY
        c.drawText("КМ/Ч", x + 56f, y + 51f, p)
    }

    private fun drawStation(c: Canvas, idx: Int, w: Float, platY: Float, dark: Float) {
        p.style = Paint.Style.FILL
        when (idx) {
            0 -> {
                p.color = Color.rgb(232, 212, 184); c.drawRect(w * 0.10f, platY - 235f, w * 0.66f, platY, p)
                p.color = Color.argb(205, 110, 185, 235)
                c.drawArc(w * 0.38f - 140f, platY - 365f, w * 0.38f + 140f, platY - 105f, 180f, 180f, true, p)
                p.color = if (dark > 0.25f) Color.rgb(255, 218, 110) else Color.rgb(75, 110, 145)
                for (ai in 0..4) {
                    val ax = w * 0.14f + ai * 118f
                    c.drawRect(ax, platY - 115f, ax + 54f, platY - 22f, p)
                    c.drawArc(ax, platY - 142f, ax + 54f, platY - 88f, 180f, 180f, true, p)
                }
                p.color = Color.WHITE; c.drawCircle(w * 0.38f, platY - 195f, 28f, p)
                p.color = Color.BLACK; p.strokeWidth = 3f
                c.drawLine(w * 0.38f, platY - 195f, w * 0.38f, platY - 214f, p)
                c.drawLine(w * 0.38f, platY - 195f, w * 0.38f + 14f, platY - 195f, p)

                val sx = w * 0.72f
                p.color = Color.rgb(34, 115, 185); c.drawRoundRect(sx, platY - 150f, sx + 225f, platY, 10f, 10f, p)
                p.color = Color.rgb(225, 52, 48); c.drawRoundRect(sx - 12f, platY - 182f, sx + 237f, platY - 148f, 8f, 8f, p)
                p.color = Color.rgb(255, 235, 130); c.drawRoundRect(sx + 18f, platY - 130f, sx + 207f, platY - 64f, 6f, 6f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                c.drawText("ЛАРЁК", sx + 112f, platY - 158f, p)
            }
            1 -> {
                p.color = Color.rgb(34, 112, 182); c.drawRect(0f, platY + 20f, w, platY + 220f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(185, 55, 55); p.strokeWidth = 8f
                for (i in 0..7) {
                    val ax = i * (w / 7f)
                    c.drawArc(ax - 110f, platY - 135f, ax + 110f, platY + 85f, 180f, 180f, false, p)
                }
                p.style = Paint.Style.FILL
            }
            2 -> {
                p.color = Color.rgb(130, 142, 162); c.drawRect(w * 0.08f, platY - 220f, w * 0.64f, platY, p)
                p.color = Color.rgb(42, 165, 225); c.drawRect(w * 0.12f, platY - 165f, w * 0.60f, platY - 40f, p)
                p.color = Color.rgb(235, 135, 28); c.drawRoundRect(w * 0.18f, platY - 208f, w * 0.54f, platY - 174f, 8f, 8f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 24f
                c.drawText("ТЦ ПЕРЕКРЁСТОК", w * 0.36f, platY - 183f, p)

                val mx = w * 0.70f
                p.color = Color.rgb(46, 36, 64); c.drawRoundRect(mx, platY - 150f, mx + 240f, platY, 10f, 10f, p)
                p.color = Color.rgb(235, 140, 30); c.drawRoundRect(mx - 10f, platY - 182f, mx + 250f, platY - 148f, 8f, 8f, p)
                p.color = Color.rgb(255, 210, 90); c.drawRoundRect(mx + 20f, platY - 125f, mx + 220f, platY - 60f, 6f, 6f, p)
                p.color = Color.BLACK; p.textSize = 20f
                c.drawText("МАГАЗИН (БИТА)", mx + 120f, platY - 158f, p)
            }
            3 -> {
                p.color = Color.rgb(148, 72, 58); c.drawRect(w * 0.12f, platY - 190f, w * 0.12f + 280f, platY, p)
                p.color = Color.rgb(110, 115, 125); c.drawRect(w * 0.55f, platY - 240f, w * 0.55f + 70f, platY, p)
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
                p.color = Color.rgb(28, 138, 62); c.drawCircle(w * 0.85f, platY - 32f, 52f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
                c.drawText("УКРЫТИЕ", w * 0.85f, platY - 26f, p)
            }
        }

        drawScheduleBoard(c, w * 0.42f, platY - 112f)

        for (lx in floatArrayOf(w * 0.22f, w * 0.70f)) {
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
        c.drawRect(g.x - 15f, platY - 72f, g.x + 15f, platY - 22f, p)
        p.color = Color.rgb(235, 195, 165); c.drawCircle(g.x, platY - 84f, 13f, p)
        p.color = Color.rgb(15, 27, 56); c.drawRect(g.x - 15f, platY - 99f, g.x + 15f, platY - 90f, p)
        if (g.stun <= 0f) {
            p.color = Color.argb(if (dark > 0.25f) 85 else 35, 255, 240, 130)
            val beam = Path().apply {
                moveTo(g.x + g.dir * 15f, platY - 56f)
                lineTo(g.x + g.dir * 165f, platY - 95f)
                lineTo(g.x + g.dir * 165f, platY - 5f); close()
            }
            c.drawPath(beam, p)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        scaleFactor = width.toFloat() / vw
        vh = height.toFloat() / scaleFactor

        canvas.save()
        canvas.scale(scaleFactor, scaleFactor)

        val now = System.nanoTime()
        val dt = ((now - lastNs) / 1_000_000_000f).coerceAtMost(0.05f)
        lastNs = now

        val w = vw
        val h = vh
        val platY = h * 0.74f
        val railY = platY + 18f
        val joyCx = 115f
        val joyCy = h - 95f
        val joyR = 62f
        if (!joyActive) { joyStickX = joyCx; joyStickY = joyCy }

        timeOfDay = (timeOfDay + dt * 0.012f) % 1f
        val dark = drawSky(canvas, w, h)
        if (bannerTimer > 0f) bannerTimer -= dt
        if (wantedCooldown > 0f) wantedCooldown -= dt

        when (state) {
            "MENU" -> {
                drawStation(canvas, 0, w, platY, dark)
                p.color = Color.rgb(68, 72, 82); canvas.drawRect(0f, platY, w, h, p)
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY, w, railY + 6f, p)

                trainX += 460f * dt
                wheelAngle += 18f * dt
                if (trainX > w + 150f) trainX = -trainLen - 150f
                drawRealisticTrain(canvas, railY, dark)

                val mg = Guard(w * 0.68f + sin(now / 1e9f) * 90f, if (cos(now / 1e9f) >= 0f) 1f else -1f)
                drawGuard(canvas, mg, platY, dark)

                p.color = Color.argb(185, 16, 20, 34)
                canvas.drawRoundRect(w * 0.5f - 290f, 22f, w * 0.5f + 290f, 102f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(255, 215, 65); p.strokeWidth = 4f
                canvas.drawRoundRect(w * 0.5f - 290f, 22f, w * 0.5f + 290f, 102f, 18f, 18f, p)

                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 54f
                p.color = Color.rgb(255, 215, 65)
                canvas.drawText("МОПС ЗАЦЕПЕР", w * 0.5f, 80f, p)

                p.textSize = 34f
                p.color = Color.rgb(42, 182, 84)
                canvas.drawRoundRect(46f, h * 0.34f, 300f, h * 0.34f + 78f, 16f, 16f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(46f, h * 0.34f, 300f, h * 0.34f + 78f, 16f, 16f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                canvas.drawText("ИГРАТЬ", 173f, h * 0.34f + 51f, p)

                p.color = Color.rgb(196, 52, 58)
                canvas.drawRoundRect(46f, h * 0.34f + 98f, 300f, h * 0.34f + 176f, 16f, 16f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(46f, h * 0.34f + 98f, 300f, h * 0.34f + 176f, 16f, 16f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                canvas.drawText("ВЫЙТИ", 173f, h * 0.34f + 149f, p)

                if (hitRect(46f, h * 0.34f, 300f, h * 0.34f + 78f)) {
                    SoundFX.horn()
                    px = 220f; py = platY; gripped = null; trainX = -trainLen - 120f; trainPhase = "ARRIVING"
                    state = "PLAYING"
                }
                if (hitRect(46f, h * 0.34f + 98f, 300f, h * 0.34f + 176f)) {
                    (context as? Activity)?.finish()
                }
            }
            "PLAYING" -> {
                val onStation = (trainPhase != "TRANSIT")
                if (onStation) {
                    drawStation(canvas, stationIdx, w, platY, dark)
                    p.color = Color.rgb(72, 76, 86); canvas.drawRect(0f, platY, w, h, p)
                } else {
                    p.color = if (stationIdx == 1) Color.rgb(34, 112, 182) else Color.rgb(64, 118, 68)
                    canvas.drawRect(0f, platY - 40f, w, platY + 18f, p)
                    p.color = if (stationIdx == 1) Color.rgb(24, 88, 152) else Color.rgb(44, 82, 48)
                    canvas.drawRect(0f, platY + 18f, w, h, p)
                }
                p.color = Color.rgb(42, 46, 56); canvas.drawRect(0f, railY, w, railY + 14f, p)
                p.color = Color.rgb(22, 24, 30)
                val sleeperStep = 36f
                val sOff = ((bgScroll % sleeperStep) + sleeperStep) % sleeperStep
                var sxRail = -sleeperStep + sOff
                while (sxRail < w + sleeperStep) {
                    canvas.drawRect(sxRail, railY + 3f, sxRail + 18f, railY + 10f, p)
                    sxRail += sleeperStep
                }
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY - 2f, w, railY + 3f, p)

                if (onStation && stationIdx == 3 && depotCoinActive) {
                    p.color = Color.rgb(255, 215, 0); canvas.drawCircle(520f, platY - 18f, 14f, p)
                    if (abs(px - 520f) < 40f) {
                        SoundFX.coin()
                        coins += 20; depotCoinActive = false; bannerText = "+20 МОНЕТ В ДЕПО!"; bannerTimer = 2f
                    }
                }

                val centerTrainX = w * 0.5f - trainLen * 0.5f
                when (trainPhase) {
                    "ARRIVING" -> {
                        val distToCenter = abs(centerTrainX - trainX)
                        val spd = (distToCenter * 1.1f).coerceIn(90f, trainKind.speed * 0.7f)
                        currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX >= centerTrainX) || (trainDir < 0f && trainX <= centerTrainX)) {
                            trainX = centerTrainX
                            trainPhase = "STOPPED"
                            currentSpeedKmh = 0
                            stopTimer = if (stationIdx == 3) 9f else 6f
                        }
                    }
                    "STOPPED" -> {
                        currentSpeedKmh = 0
                        stopTimer -= dt
                        if (stopTimer <= 0f) {
                            SoundFX.horn()
                            trainPhase = "DEPARTING"
                            bannerText = "ОСТОРОЖНО, ДВЕРИ ЗАКРЫВАЮТСЯ!"; bannerTimer = 2f
                        }
                    }
                    "DEPARTING" -> {
                        val distFromCenter = abs(trainX - centerTrainX)
                        val spd = (80f + distFromCenter * 0.65f).coerceAtMost(trainKind.speed * 0.85f)
                        currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX > w + 120f) || (trainDir < 0f && trainX < -trainLen - 120f)) {
                            if (gripped != null) {
                                trainPhase = "TRANSIT"
                                travelProg = 0f
                            } else {
                                trainKind = TrainKind.values()[Random.nextInt(4)]
                                trainDir = if (Random.nextBoolean()) 1f else -1f
                                trainX = if (trainDir > 0f) -trainLen - 140f else w + 140f
                                trainPhase = "ARRIVING"
                            }
                        }
                    }
                    "TRANSIT" -> {
                        val spd = if (emergencyStopped) 0f else trainKind.speed
                        currentSpeedKmh = if (emergencyStopped) 0 else trainKind.kmh
                        trainX = centerTrainX + sin(now / 3e7f) * 2f
                        travelProg += spd * dt * 0.16f
                        bgScroll -= trainDir * spd * 1.4f * dt
                        scarfWave += dt * (spd / 120f)
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if (spd > 0f && (travelProg * 10f).toInt() % 6 == 0 && Random.nextFloat() < 0.22f) SoundFX.wheel()

                        if (wanted >= 4 && !emergencyStopped && travelProg > 35f) {
                            SoundFX.siren()
                            emergencyStopped = true
                            bannerText = "4 ЗВЕЗДЫ! ЭКСТРЕННАЯ ОСТАНОВКА ПОЕЗДА!"; bannerTimer = 3.5f
                            guards = mutableListOf(Guard(w * 0.15f, 1f), Guard(w * 0.85f, -1f))
                        }

                        gripped?.let { spot ->
                            if (!emergencyStopped) {
                                var risk = spot.risk * (spd / 360f)
                                if (stationIdx == 1) risk *= 1.35f
                                if (hasGloves) risk *= 0.40f
                                if (Random.nextFloat() < risk * dt) {
                                    gripped = null; trainPhase = "STOPPED"; emergencyStopped = false
                                    px = w * 0.4f; py = platY
                                    bannerText = "ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 2.5f
                                }
                            }
                        }

                        if (travelProg >= 100f) {
                            SoundFX.horn()
                            travelProg = 0f
                            stationIdx = if (trainDir > 0f) (stationIdx + 1) % 5 else (stationIdx + 4) % 5
                            depotCoinActive = true
                            val gCount = when (stationIdx) { 2 -> 3; 4 -> 0; else -> 1 + wanted / 2 }
                            guards = MutableList(gCount) { i -> Guard(420f + i * 190f, if (i % 2 == 0) -1f else 1f) }
                            gripped?.let { spot ->
                                SoundFX.coin()
                                val earned = (trainKind.reward * spot.mult * (if (stationIdx == 2) 1.5f else 1f)).toInt()
                                coins += earned
                                bannerText = "ПРИБЫЛИ НА ${stationNames[stationIdx]}! +$earned МОНЕТ"; bannerTimer = 3f
                            }
                            trainX = if (trainDir > 0f) -trainLen * 0.45f else w - trainLen * 0.55f
                            trainPhase = "ARRIVING"
                        }
                    }
                }
                drawRealisticTrain(canvas, railY, dark)
                // Джойстик
                p.color = Color.argb(55, 255, 255, 255); canvas.drawCircle(joyCx, joyCy, joyR, p)
                p.color = Color.argb(175, 255, 255, 255); canvas.drawCircle(joyStickX, joyStickY, 26f, p)

                // Кнопки справа: Прыжок, Зацеп/Ларёк, Бег (Спринт) / Крыша, Кофе / Бита
                val jumpL = w - 120f; val jumpT = h - 135f
                val gripL = w - 248f; val gripT = h - 125f
                val runL  = w - 378f; val runT  = h - 125f
                val cofL  = w - 498f; val cofT  = h - 125f
                val batL  = w - 610f; val batT  = h - 125f

                p.color = Color.argb(225, 65, 165, 235); canvas.drawCircle(jumpL + 46f, jumpT + 46f, 44f, p)
                p.color = Color.WHITE
                val arr = Path().apply {
                    moveTo(jumpL + 46f, jumpT + 22f); lineTo(jumpL + 26f, jumpT + 58f); lineTo(jumpL + 66f, jumpT + 58f); close()
                }
                canvas.drawPath(arr, p)

                val nearShop = onStation && ((stationIdx == 0 && px > w * 0.68f) || (stationIdx == 2 && px > w * 0.66f))
                val gLabel = when { nearShop -> "ЛАРЁК"; gripped != null -> "СЛЕЗТЬ"; else -> "ЗАЦЕП" }
                p.color = Color.argb(235, 235, 155, 42); canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 12f, 12f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                canvas.drawText(gLabel, gripL + 56f, gripT + 48f, p)

                if (gripped != null) {
                    val altLabel = if (gripped == GripSpot.ROOF) "ГАРМОШКА" else "КРЫША"
                    p.color = Color.argb(235, 58, 130, 215); canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 12f, 12f, p)
                    p.color = Color.WHITE; p.textSize = 19f
                    canvas.drawText(altLabel, runL + 59f, runT + 48f, p)
                } else {
                    // Кнопка БЕГ со шкалой дыхания
                    val runCol = when {
                        sprintExhausted -> Color.argb(210, 110, 115, 125)
                        isSprinting -> Color.argb(245, 255, 125, 35)
                        else -> Color.argb(235, 46, 178, 82)
                    }
                    p.color = runCol; canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 12f, 12f, p)
                    p.color = Color.WHITE; p.textSize = 21f
                    canvas.drawText(if (sprintExhausted) "ОТДЫХ" else "БЕГ", runL + 59f, runT + 42f, p)
                    // Полоска выносливости внутри кнопки
                    p.color = Color.argb(120, 0, 0, 0); canvas.drawRect(runL + 12f, runT + 56f, runL + 106f, runT + 68f, p)
                    p.color = if (sprintExhausted) Color.rgb(255, 95, 95) else Color.rgb(255, 235, 90)
                    canvas.drawRect(runL + 12f, runT + 56f, runL + 12f + 94f * stamina, runT + 68f, p)
                }

                // Кнопка КОФЕ в инвентаре (мгновенно восстанавливает дыхание!)
                if (coffeeCount > 0) {
                    p.color = Color.argb(235, 128, 78, 46); canvas.drawRoundRect(cofL, cofT, cofL + 108f, cofT + 80f, 12f, 12f, p)
                    p.color = Color.WHITE; p.textSize = 19f
                    canvas.drawText("КОФЕ ($coffeeCount)", cofL + 54f, cofT + 48f, p)
                    if (hitRect(cofL, cofT, cofL + 108f, cofT + 80f)) {
                        SoundFX.coin()
                        coffeeCount--; stamina = 1f; sprintExhausted = false
                        bannerText = "КОФЕ ВЫПИТО! ДЫХАНИЕ ВОССТАНОВЛЕНО!"; bannerTimer = 2f
                    }
                }

                if (hasBat) {
                    p.color = Color.argb(235, 195, 58, 58); canvas.drawRoundRect(batL, batT, batL + 100f, batT + 80f, 12f, 12f, p)
                    p.color = Color.WHITE; p.textSize = 21f
                    canvas.drawText("БИТА", batL + 50f, batT + 48f, p)
                }

                // Логика выносливости (5 сек бега, 4 сек восстановление)
                if (gripped == null && hitRect(runL, runT, runL + 118f, runT + 80f) && !sprintExhausted) {
                    isSprinting = !isSprinting
                }
                if (isSprinting && abs(joyValX) > 0.1f && gripped == null) {
                    stamina -= dt / 5.0f
                    if (stamina <= 0f) {
                        stamina = 0f; isSprinting = false; sprintExhausted = true
                        bannerText = "МОПС УСТАЛ! ВОССТАНОВЛЕНИЕ ДЫХАНИЯ..."; bannerTimer = 2f
                    }
                } else {
                    stamina = (stamina + dt / 4.0f).coerceAtMost(1f)
                    if (sprintExhausted && stamina >= 1f) sprintExhausted = false
                }

                if (!grabbed) {
                    val baseSpd = if (hasSneakers) 280f else 220f
                    val rSpd = if (isSprinting && !sprintExhausted) baseSpd * 1.55f else baseSpd
                    if (gripped != null) {
                        isSprinting = false
                        px = trainX + gripOffX; py = railY + gripOffY; facing = trainDir
                        if (hitRect(runL, runT, runL + 118f, runT + 80f)) {
                            SoundFX.jump()
                            if (gripped == GripSpot.ROOF) {
                                gripped = GripSpot.ACCORDION; gripOffX = trainLen * 0.33f; gripOffY = -28f
                            } else {
                                gripped = GripSpot.ROOF; gripOffY = -trainH - 18f
                            }
                            bannerText = "ТОЧКА: ${gripped?.label}"; bannerTimer = 1.5f
                        }
                        if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f) || hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 92f)) {
                            SoundFX.jump()
                            gripped = null; vy = -340f
                            if (trainPhase == "TRANSIT") { trainPhase = "STOPPED"; emergencyStopped = false; py = platY }
                        }
                    } else {
                        vx = joyValX * rSpd
                        if (abs(joyValX) > 0.1f) { facing = sign(joyValX); scarfWave += dt * (if (isSprinting) 2.4f else 1.4f) }
                        if (hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 92f) && onGround) {
                            SoundFX.jump(); vy = -440f; onGround = false
                        }
                        vy += 980f * dt
                        px = (px + vx * dt).coerceIn(30f, w - 30f)
                        py += vy * dt
                        if (py >= platY) { py = platY; vy = 0f; onGround = true }

                        if (onStation && stationIdx == 4 && px > w * 0.8f && wanted > 0) {
                            bushTimer += dt
                            if (bushTimer >= 3.5f) { wanted--; bushTimer = 0f; bannerText = "РОЗЫСК СНИЖЕН В КУСТАХ!"; bannerTimer = 2f }
                        } else bushTimer = 0f

                        if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f)) {
                            if (nearShop) state = "SHOP"
                            else if (px in (trainX - 75f)..(trainX + trainLen + 75f)) {
                                SoundFX.coin()
                                val rel = px - trainX
                                val carW = (trainLen - 56f) / 3f
                                val inAcc = abs(rel - (carW + 14f)) < 36f || abs(rel - (carW * 2f + 42f)) < 36f
                                val spot = when {
                                    py < platY - 45f -> GripSpot.ROOF
                                    inAcc -> GripSpot.ACCORDION
                                    rel < 55f || rel > trainLen - 55f -> GripSpot.NOSE
                                    else -> GripSpot.WALL
                                }
                                gripped = spot
                                gripOffX = rel.coerceIn(-55f, trainLen + 55f)
                                gripOffY = when (spot) { GripSpot.ROOF -> -trainH - 18f; GripSpot.WALL -> -46f; else -> -28f }
                                bannerText = "ЗАЦЕП: ${spot.label}"; bannerTimer = 1.8f
                            }
                        }
                    }                // Удар битой (даёт +1 звезду с откатом, чтобы 4 звезды не набивались мгновенно)
                if (hasBat && hitRect(batL, batT, batL + 100f, batT + 80f)) {
                    for (g in guards) {
                        if (abs(g.x - px) < 95f && g.stun <= 0f) {
                            SoundFX.hit()
                            g.stun = 5f; grabbed = false
                            if (wantedCooldown <= 0f) {
                                wanted = min(4, wanted + 1)
                                wantedCooldown = 4.5f
                                bannerText = "УДАР БИТОЙ! +1 ЗВЕЗДА РОЗЫСКА!"; bannerTimer = 2.5f
                            } else {
                                bannerText = "ОХРАННИК ТБ ОГЛУШЁН!"; bannerTimer = 2f
                            }
                        }
                    }
                }

                // ТБ: не трогает при 0 звёзд на платформе; замечает с задержкой 0.8 сек
                for (g in guards) {
                    if (onStation || emergencyStopped) {
                        drawGuard(canvas, g, platY, dark)
                        if (g.stun > 0f) { g.stun -= dt; continue }
                        val sees = abs(g.x - px) < 175f && (gripped != null || wanted > 0)
                        if (sees) {
                            g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                            g.x += g.dir * 145f * dt
                            g.spotTimer += dt
                            if (gripped != null && wanted == 0 && g.spotTimer > 0.8f) {
                                SoundFX.siren()
                                wanted = 1; wantedCooldown = 5f
                            }
                            if (abs(g.x - px) < 36f && !grabbed) {
                                SoundFX.siren()
                                grabbed = true; gripped = null; escapeProg = 0.20f; grabTimer = 2.8f
                            }
                        } else {
                            g.spotTimer = 0f
                            g.x += g.dir * 65f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                        }
                    }
                }

                // Шансовый побег от ТБ (не 100% даже при быстром тапе!)
                if (grabbed) {
                    grabTimer -= dt
                    val el = w * 0.5f - 160f; val et = h * 0.40f
                    p.color = Color.rgb(220, 38, 46); canvas.drawRoundRect(el, et, el + 320f, et + 92f, 16f, 16f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 32f
                    canvas.drawText("ВЫРВАТЬСЯ!", w * 0.5f, et + 48f, p)
                    p.color = Color.rgb(255, 215, 0); canvas.drawRect(el + 24f, et + 64f, el + 24f + 272f * escapeProg, et + 78f, p)

                    if (hitRect(el, et, el + 320f, et + 92f)) escapeProg += 0.16f
                    if (escapeProg >= 1f) {
                        grabbed = false
                        val escapeChance = if (hasBat) 0.85f else 0.65f
                        if (Random.nextFloat() < escapeChance) {
                            SoundFX.jump()
                            if (wantedCooldown <= 0f) { wanted = min(4, wanted + 1); wantedCooldown = 5f }
                            px = (px - facing * 115f).coerceIn(40f, w - 40f)
                            bannerText = "ПОВЕЗЛО! ВЫРВАЛСЯ ОТ ТБ!"; bannerTimer = 2.2f
                        } else {
                            grabTimer = 0f
                            bannerText = "НЕ УДАЛОСЬ ВЫРВАТЬСЯ!"; bannerTimer = 2f
                        }
                    }
                    if (grabbed && grabTimer <= 0f) {
                        SoundFX.hit()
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
                        wanted = 0; stationIdx = 0; trainPhase = "STOPPED"; emergencyStopped = false; state = "JAIL"
                    }
                }

                drawPug(canvas, px, py - 12f, facing, if (gripped != null) trainKind.speed else abs(vx))

                // Верхняя панель статуса
                p.color = Color.argb(215, 16, 20, 32); canvas.drawRect(14f, 12f, w - 14f, 62f, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 24f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText("МОНЕТЫ: $coins", 28f, 45f, p)
                for (s in 0..3) {
                    p.color = if (s < wanted) Color.rgb(255, 215, 0) else Color.DKGRAY
                    canvas.drawCircle(245f + s * 28f, 37f, 10f, p)
                }
                val arrTxt = if (trainDir > 0f) "->" else "<-"
                p.color = Color.rgb(125, 235, 155)
                val locLabel = if (trainPhase == "TRANSIT") "ПЕРЕГОН (${travelProg.toInt()}%)" else stationNames[stationIdx]
                canvas.drawText("$locLabel  |  ${trainKind.title} $arrTxt", 375f, 45f, p)

                val playerRideKmh = if (gripped != null) currentSpeedKmh else 0
                drawPhoneSpeedometer(canvas, 18f, 72f, playerRideKmh)

                if (bannerTimer > 0f) {
                    p.textAlign = Paint.Align.CENTER; p.color = Color.YELLOW; p.textSize = 28f
                    canvas.drawText(bannerText, w * 0.5f, 110f, p)
                }
            }

            "SHOP" -> {
                p.color = Color.argb(245, 14, 18, 28); canvas.drawRect(0f, 0f, w, h, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 32f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText(if (stationIdx == 2) "ПОДПОЛЬНЫЙ МАГАЗИН (СТ. 3)" else "ВОКЗАЛЬНЫЙ ЛАРЁК (СТ. 1)", 40f, 58f, p)
                p.textAlign = Paint.Align.RIGHT; p.color = Color.WHITE
                canvas.drawText("МОНЕТЫ: $coins", w - 40f, 58f, p)

                val items = if (stationIdx == 2) listOf(
                    Triple("БИТА", "Шанс побега 85% + удар", 150 to hasBat),
                    Triple("КОФЕ (x1)", "Мгновенно вернёт бег", 45 to false),
                    Triple("ПЕРЧАТКИ", "Меньше шанс срыва", 120 to hasGloves)
                ) else listOf(
                    Triple("КОФЕ (x1)", "Мгновенно вернёт бег", 45 to false),
                    Triple("ПЕРЧАТКИ", "Хват на Сапсане", 120 to hasGloves),
                    Triple("ОТКУП ТБ", "Снять 1 звезду", 60 to (wanted == 0))
                )
                val cw = (w - 140f) / 3f
                items.forEachIndexed { i, (name, desc, prOwn) ->
                    val (price, owned) = prOwn
                    val cx = 40f + i * (cw + 30f)
                    p.color = Color.rgb(32, 38, 56); canvas.drawRoundRect(cx, 95f, cx + cw, h - 110f, 16f, 16f, p)
                    p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.textSize = 28f
                    canvas.drawText(name, cx + 22f, 145f, p)
                    p.color = Color.LTGRAY; p.textSize = 21f
                    canvas.drawText(desc, cx + 22f, 185f, p)

                    val bTop = h - 185f
                    p.color = if (owned) Color.DKGRAY else if (coins >= price) Color.rgb(45, 168, 82) else Color.rgb(120, 52, 52)
                    canvas.drawRoundRect(cx + 22f, bTop, cx + cw - 22f, bTop + 58f, 12f, 12f, p)
                    p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 23f
                    canvas.drawText(if (owned) "КУПЛЕНО" else "КУПИТЬ: $price", cx + cw * 0.5f, bTop + 37f, p)

                    if (!owned && coins >= price && hitRect(cx + 22f, bTop, cx + cw - 22f, bTop + 58f)) {
                        SoundFX.coin()
                        coins -= price
                        if (stationIdx == 2) when (i) { 0 -> hasBat = true; 1 -> coffeeCount++; 2 -> hasGloves = true }
                        else when (i) { 0 -> coffeeCount++; 1 -> hasGloves = true; 2 -> wanted = max(0, wanted - 1) }
                    }
                }
                p.color = Color.rgb(217, 56, 58); canvas.drawRoundRect(w - 230f, h - 85f, w - 40f, h - 25f, 12f, 12f, p)
                p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 25f
                canvas.drawText("ЗАКРЫТЬ", w - 135f, h - 46f, p)
                if (hitRect(w - 230f, h - 85f, w - 40f, h - 25f)) state = "PLAYING"
            }

            "JAIL" -> {
                jailTimer = max(0f, jailTimer - dt)
                p.color = Color.rgb(42, 46, 56)
                canvas.drawRect(0f, 0f, w, h, p)
                p.color = Color.rgb(28, 32, 40)
                canvas.drawRect(0f, h * 0.62f, w, h, p)

                val cellL = w * 0.5f - 220f
                val cellT = 105f
                val cellR = w * 0.5f + 220f
                val cellB = 345f
                p.color = Color.rgb(20, 24, 32)
                canvas.drawRect(cellL, cellT, cellR, cellB, p)
                p.color = Color.rgb(110, 75, 45)
                canvas.drawRect(cellL + 30f, cellB - 35f, cellR - 30f, cellB - 20f, p)
                drawPug(canvas, w * 0.5f, cellB - 48f, 1f, 0f)

                p.color = Color.rgb(150, 160, 175)
                var bx = cellL + 20f
                while (bx < cellR - 10f) {
                    canvas.drawRect(bx, cellT, bx + 10f, cellB, p)
                    bx += 42f
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = 8f
                p.color = Color.LTGRAY
                canvas.drawRect(cellL, cellT, cellR, cellB, p)
                p.style = Paint.Style.FILL

                p.textAlign = Paint.Align.CENTER
                p.textSize = 30f
                p.color = Color.rgb(255, 75, 75)
                canvas.drawText("ОТДЕЛЕНИЕ ТРАНСПОРТНОЙ БЕЗОПАСНОСТИ", w * 0.5f, 70f, p)
                p.textSize = 23f
                p.color = Color.rgb(255, 215, 0)
                canvas.drawText(jailReport, w * 0.5f, 390f, p)

                val bw = 440f
                p.color = Color.DKGRAY
                canvas.drawRoundRect(w * 0.5f - bw * 0.5f, 415f, w * 0.5f + bw * 0.5f, 438f, 10f, 10f, p)
                p.color = Color.rgb(79, 168, 232)
                canvas.drawRoundRect(w * 0.5f - bw * 0.5f, 415f, w * 0.5f - bw * 0.5f + bw * (1f - jailTimer / jailMax), 438f, 10f, 10f, p)

                val ol = w * 0.5f - 170f
                val ot = h - 95f
                if (jailTimer > 0f) {
                    p.color = Color.DKGRAY
                    canvas.drawRoundRect(ol, ot, ol + 340f, ot + 66f, 14f, 14f, p)
                    p.color = Color.LTGRAY
                    p.textSize = 24f
                    canvas.drawText("ОСТАЛОСЬ: ${"%.1f".format(jailTimer)} СЕК", w * 0.5f, ot + 42f, p)
                } else {
                    p.color = Color.rgb(46, 178, 82)
                    canvas.drawRoundRect(ol, ot, ol + 340f, ot + 66f, 14f, 14f, p)
                    p.color = Color.WHITE
                    p.textSize = 24f
                    canvas.drawText("ВЫЙТИ НА ВОКЗАЛ", w * 0.5f, ot + 42f, p)
                    if (hitRect(ol, ot, ol + 340f, ot + 66f)) {
                        px = 220f
                        py = platY
                        guards = mutableListOf(Guard(840f, -1f))
                        state = "PLAYING"
                    }
                }
            }
        }

        canvas.restore()
        synchronized(taps) {
            taps.clear()
        }
        invalidate()
    }
}
