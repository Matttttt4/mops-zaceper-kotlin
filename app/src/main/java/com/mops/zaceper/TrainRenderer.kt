package com.mops.zaceper

import android.graphics.*
import android.media.AudioManager
import android.media.ToneGenerator
import kotlin.math.*

object SoundFX {
    private val tg = try { ToneGenerator(AudioManager.STREAM_MUSIC, 85) } catch (_: Exception) { null }
    fun play(tone: Int, ms: Int = 90) {
        try { tg?.startTone(tone, ms) } catch (_: Exception) {}
    }
    fun horn() = play(ToneGenerator.TONE_DTMF_1, 320)
    fun siren() = play(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 280)
    fun policeWail(high: Boolean) = play(
        if (high) ToneGenerator.TONE_DTMF_D else ToneGenerator.TONE_DTMF_2,
        180
    )
    fun coin() = play(ToneGenerator.TONE_PROP_ACK, 110)
    fun jump() = play(ToneGenerator.TONE_PROP_BEEP, 65)
    fun hit() = play(ToneGenerator.TONE_CDMA_ABBR_ALERT, 160)
    fun dodge() = play(ToneGenerator.TONE_PROP_NACK, 200)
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

class Guard(
    var x: Float,
    var dir: Float,
    var stun: Float = 0f,
    var spotTimer: Float = 0f,
    var isPolice: Boolean = false,
    var alertedByCitizen: Boolean = false
)

class Citizen(
    var x: Float,
    var dir: Float,
    val shirtCol: Int,
    var reacted: Boolean = false,
    var actionType: String = "",
    var reactTimer: Float = 0f
)

object TrainRenderer {
    fun blend(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r, g, b)
    }

    fun drawSky(c: Canvas, p: Paint, timeOfDay: Float, w: Float, h: Float): Float {
        p.style = Paint.Style.FILL
        val (top, bot, dark) = when {
            timeOfDay < 0.38f -> Triple(Color.rgb(66, 152, 238), Color.rgb(186, 226, 255), 0f)
            timeOfDay < 0.56f -> {
                val t = (timeOfDay - 0.38f) / 0.18f
                Triple(
                    blend(Color.rgb(66, 152, 238), Color.rgb(92, 42, 108), t),
                    blend(Color.rgb(186, 226, 255), Color.rgb(242, 134, 72), t),
                    t * 0.65f
                )
            }
            timeOfDay < 0.72f -> {
                val t = (timeOfDay - 0.56f) / 0.16f
                Triple(
                    blend(Color.rgb(92, 42, 108), Color.rgb(14, 20, 44), t),
                    blend(Color.rgb(242, 134, 72), Color.rgb(30, 42, 76), t),
                    0.65f + t * 0.35f
                )
            }
            timeOfDay < 0.88f -> Triple(Color.rgb(14, 20, 44), Color.rgb(30, 42, 76), 1f)
            else -> {
                val t = (timeOfDay - 0.88f) / 0.12f
                Triple(
                    blend(Color.rgb(14, 20, 44), Color.rgb(66, 152, 238), t),
                    blend(Color.rgb(30, 42, 76), Color.rgb(186, 226, 255), t),
                    1f - t
                )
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

    fun drawPoliceFlashingOverlay(c: Canvas, p: Paint, w: Float, h: Float, sirenPhase: Float) {
        val isRed = sin(sirenPhase * 14f) > 0f
        p.style = Paint.Style.FILL
        p.color = if (isRed) Color.argb(40, 255, 25, 25) else Color.argb(40, 25, 110, 255)
        c.drawRect(0f, 0f, w, h * 0.24f, p)
        p.color = if (isRed) Color.argb(175, 255, 30, 30) else Color.argb(50, 255, 30, 30)
        c.drawCircle(42f, 42f, 20f, p)
        p.color = if (!isRed) Color.argb(175, 30, 120, 255) else Color.argb(50, 30, 120, 255)
        c.drawCircle(w - 42f, 42f, 20f, p)
    }

    fun drawPug(c: Canvas, p: Paint, x: Float, y: Float, f: Float, spd: Float, scarfWave: Float, grabbed: Boolean) {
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
        c.drawCircle(x - f * 13f, y - 7f, 6.5f, p)
        c.drawCircle(x + f * 14f, y - 7f, 6.5f, p)

        p.color = bodyCol
        c.drawOval(x - 24f, y - 32f, x + 24f, y - 9f, p)

        val nx = x + f * 11f
        val stretch = (spd / 220f).coerceIn(0.45f, 2.5f)
        val w1 = sin(scarfWave) * 4f
        val w2 = sin(scarfWave * 1.5f) * 9f
        p.color = scarfCol
        c.drawCircle(nx, y - 19f, 9.5f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 6.5f
        p.strokeCap = Paint.Cap.ROUND
        val path = Path().apply {
            moveTo(nx, y - 19f)
            lineTo(nx - f * 26f * stretch, y - 19f + w1)
            lineTo(nx - f * 48f * stretch, y - 12f + w2)
        }
        c.drawPath(path, p)

        p.style = Paint.Style.FILL
        val hx = x + f * 21f
        val hy = y - 27f
        p.color = bodyCol
        c.drawCircle(hx, hy, 14.5f, p)
        p.color = darkCol
        c.drawCircle(hx + f * 7.5f, hy + 2f, 7.5f, p)
        c.drawOval(hx - f * 3.5f - 6.5f, hy - 8.5f, hx - f * 3.5f + 6.5f, hy + 1f, p)
        p.color = Color.WHITE
        c.drawCircle(hx + f * 4.5f, hy - 3.5f, 3.8f, p)
        p.color = Color.BLACK
        c.drawCircle(hx + f * 5.5f, hy - 3.5f, 1.9f, p)

        if (grabbed) {
            p.color = Color.rgb(245, 110, 150)
            p.strokeWidth = 3.8f
            c.drawLine(hx + f * 8.5f, hy + 5f, hx + f * (6f + stretch * 3f), hy + 6.5f + w1 * 0.3f, p)
        }
    }

    private fun drawRoofPantograph(c: Canvas, p: Paint, baseX: Float, roofY: Float, wireY: Float, dir: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.rgb(45, 50, 60)
        c.drawRect(baseX - 24f, roofY - 4f, baseX + 24f, roofY, p)
        p.color = Color.rgb(175, 70, 55)
        for (ox in floatArrayOf(-18f, 0f, 18f)) {
            c.drawRect(baseX + ox - 3f, roofY - 10f, baseX + ox + 3f, roofY - 4f, p)
        }

        val hingeX = baseX - dir * 12f
        val hingeY = roofY - 10f
        val midY = (hingeY + wireY) * 0.5f + 2f
        val kneeX = baseX + dir * 20f
        val headX = baseX - dir * 4f

        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = 4.2f
        p.color = Color.rgb(215, 55, 48)
        c.drawLine(hingeX, hingeY, kneeX, midY, p)
        p.strokeWidth = 3.2f
        c.drawLine(kneeX, midY, headX, wireY + 3f, p)
        p.strokeWidth = 1.8f
        p.color = Color.rgb(80, 88, 100)
        c.drawLine(baseX + dir * 10f, hingeY, kneeX - dir * 4f, midY, p)

        p.style = Paint.Style.FILL
        p.color = Color.rgb(36, 40, 48)
        c.drawCircle(kneeX, midY, 3.6f, p)

        p.style = Paint.Style.STROKE
        p.strokeWidth = 3.2f
        p.color = Color.rgb(32, 36, 44)
        c.drawLine(headX - 22f, wireY + 2f, headX + 22f, wireY + 2f, p)
        p.strokeWidth = 2f
        c.drawLine(headX - 27f, wireY + 5f, headX - 22f, wireY + 2f, p)
        c.drawLine(headX + 22f, wireY + 2f, headX + 27f, wireY + 5f, p)
    }

    fun drawTrain(
        c: Canvas, p: Paint, kind: TrainKind, trainX: Float, trainLen: Float,
        trainH: Float, railY: Float, dark: Float, bgScroll: Float, wheelAngle: Float, dir: Float
    ) {
        val topY = railY - trainH - 16f
        val wireY = topY - 46f
        val lit = dark > 0.25f
        val accW = 28f
        val carW = (trainLen - accW * 2f) / 3f

        p.style = Paint.Style.FILL
        p.color = Color.rgb(78, 86, 100)
        val step = 420f
        var pxPole = -((bgScroll * 0.5f) % step) - step
        while (pxPole < 1700f) {
            c.drawRect(pxPole, wireY - 16f, pxPole + 8f, railY, p)
            c.drawRect(pxPole - 8f, wireY - 8f, pxPole + 42f, wireY - 4f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = Color.rgb(90, 98, 112)
            c.drawLine(pxPole + 8f, wireY + 12f, pxPole + 34f, wireY - 4f, p)
            p.style = Paint.Style.FILL; p.color = Color.rgb(78, 86, 100)
            pxPole += step
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.2f
        p.color = Color.rgb(46, 52, 64)
        c.drawLine(-200f, wireY, 1600f, wireY, p)
        p.strokeWidth = 1.4f
        p.color = Color.argb(150, 60, 68, 82)
        c.drawLine(-200f, wireY - 8f, 1600f, wireY - 8f, p)

        drawRoofPantograph(c, p, trainX + carW * 0.65f, topY, wireY, dir)
        drawRoofPantograph(c, p, trainX + (carW + accW) * 2f + carW * 0.35f, topY, wireY, dir)

        for (g in 0..1) {
            val gx = trainX + carW * (g + 1) + accW * g
            p.style = Paint.Style.FILL
            p.color = Color.rgb(46, 50, 58)
            c.drawRoundRect(gx - 2f, topY + 6f, gx + accW + 2f, topY + trainH - 2f, 6f, 6f, p)
            p.color = Color.rgb(24, 26, 32)
            for (k in 0..4) {
                val lx = gx + 3f + k * 5f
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
            val noseExt = when (kind) {
                TrainKind.SAPSAN -> 92f
                TrainKind.LASTOCHKA -> 48f
                TrainKind.IVOLGA -> 38f
                TrainKind.EP2D -> 22f
            }

            val leftX = if (isLeftHead) cx - noseExt else cx
            val rightX = if (isRightHead) cx + carW + noseExt else cx + carW

            val (bodyCol, roofCol, stripeMain, skirtCol) = when (kind) {
                TrainKind.SAPSAN -> arrayOf(Color.rgb(240, 244, 252), Color.rgb(210, 38, 44), Color.rgb(28, 78, 175), Color.rgb(55, 62, 75))
                TrainKind.LASTOCHKA -> arrayOf(Color.rgb(214, 220, 228), Color.rgb(120, 128, 140), Color.rgb(214, 34, 42), Color.rgb(55, 62, 75))
                TrainKind.IVOLGA -> arrayOf(Color.rgb(248, 250, 252), Color.rgb(92, 98, 110), Color.rgb(220, 38, 65), Color.rgb(55, 62, 75))
                TrainKind.EP2D -> arrayOf(Color.rgb(232, 236, 242), Color.rgb(148, 156, 168), Color.rgb(236, 124, 24), Color.rgb(55, 62, 75))
            }

            val carPath = Path()
            if (kind == TrainKind.SAPSAN && (isLeftHead || isRightHead)) {
                if (isLeftHead) {
                    carPath.moveTo(rightX, topY)
                    carPath.lineTo(cx + 12f, topY)
                    carPath.quadTo(cx - 10f, topY + 6f, leftX, topY + trainH - 18f)
                    carPath.quadTo(leftX - 2f, topY + trainH, leftX + 18f, topY + trainH)
                    carPath.lineTo(rightX, topY + trainH)
                    carPath.close()
                } else {
                    carPath.moveTo(leftX, topY)
                    carPath.lineTo(cx + carW - 12f, topY)
                    carPath.quadTo(cx + carW + 10f, topY + 6f, rightX, topY + trainH - 18f)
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

            val winFill = if (lit) Color.rgb(255, 212, 82) else Color.rgb(52, 68, 88)
            val winStroke = if (lit) Color.rgb(225, 148, 35) else Color.rgb(34, 44, 58)

            val winStart = cx + 44f
            val winEnd = cx + carW - 44f
            val slotW = (winEnd - winStart) / 6
            for (wi in 0 until 6) {
                val wx1 = winStart + wi * slotW + 4f
                val wx2 = wx1 + slotW - 8f
                p.style = Paint.Style.FILL; p.color = winFill
                c.drawRoundRect(wx1, topY + 18f, wx2, topY + 40f, 7f, 7f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = winStroke
                c.drawRoundRect(wx1, topY + 18f, wx2, topY + 40f, 7f, 7f, p)
            }

            for (dx in floatArrayOf(cx + 14f, cx + carW - 36f)) {
                p.style = Paint.Style.FILL; p.color = Color.argb(40, 0, 0, 0)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 4f, 4f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f
                p.color = if (kind == TrainKind.SAPSAN) Color.rgb(210, 38, 44) else Color.rgb(75, 82, 94)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 4f, 4f, p)
                c.drawLine(dx + 11f, topY + 14f, dx + 11f, topY + trainH - 4f, p)
                p.style = Paint.Style.FILL; p.color = winFill
                c.drawRoundRect(dx + 4f, topY + 18f, dx + 18f, topY + 44f, 4f, 4f, p)
            }

            if (isLeftHead) {
                val isFront = dir < 0f
                p.style = Paint.Style.FILL; p.color = Color.rgb(28, 36, 48)
                if (kind == TrainKind.SAPSAN) {
                    val cab = Path().apply { moveTo(cx + 6f, topY + 15f); lineTo(leftX + 22f, topY + 48f); lineTo(cx + 6f, topY + 48f); close() }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(leftX + 10f, topY + 16f, cx + 6f, topY + 48f, 10f, 10f, p)
                }
                p.color = if (isFront) Color.rgb(255, 252, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(leftX + 14f, topY + trainH - 22f, 6.5f, p)
            }

            if (isRightHead) {
                val isFront = dir > 0f
                p.style = Paint.Style.FILL; p.color = Color.rgb(28, 36, 48)
                if (kind == TrainKind.SAPSAN) {
                    val cab = Path().apply { moveTo(cx + carW - 6f, topY + 15f); lineTo(rightX - 22f, topY + 48f); lineTo(cx + carW - 6f, topY + 48f); close() }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(cx + carW - 6f, topY + 16f, rightX - 10f, topY + 48f, 10f, 10f, p)
                }
                p.color = if (isFront) Color.rgb(255, 252, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(rightX - 14f, topY + trainH - 22f, 6.5f, p)
            }

            c.restore()
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f
            p.color = Color.rgb(34, 40, 52)
            c.drawPath(carPath, p)

            for (bx in floatArrayOf(cx + 42f, cx + carW - 42f)) {
                p.style = Paint.Style.FILL
                p.color = Color.rgb(34, 38, 48)
                c.drawRect(bx - 6f, railY - 17f, bx + 34f, railY - 10f, p)
                for (wx in floatArrayOf(bx, bx + 28f)) {
                    p.style = Paint.Style.FILL; p.color = Color.rgb(66, 74, 86)
                    c.drawCircle(wx, railY - 11f, 11.5f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = Color.rgb(30, 34, 42)
                    c.drawCircle(wx, railY - 11f, 11.5f, p)
                    p.color = Color.rgb(175, 184, 196)
                    c.drawLine(wx - cos(wheelAngle) * 8f, railY - 11f - sin(wheelAngle) * 8f,
                        wx + cos(wheelAngle) * 8f, railY - 11f + sin(wheelAngle) * 8f, p)
                    c.drawLine(wx - cos(wheelAngle + 1.57f) * 8f, railY - 11f - sin(wheelAngle + 1.57f) * 8f,
                        wx + cos(wheelAngle + 1.57f) * 8f, railY - 11f + sin(wheelAngle + 1.57f) * 8f, p)
                }
            }
        }
    }

    fun drawScheduleBoard(
        c: Canvas, p: Paint, x: Float, y: Float, kind: TrainKind, dir: Float,
        phase: String, stopTimer: Float, nextName: String
    ) {
        p.style = Paint.Style.FILL; p.color = Color.rgb(26, 30, 40)
        c.drawRoundRect(x, y, x + 310f, y + 76f, 10f, 10f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(95, 105, 125)
        c.drawRoundRect(x, y, x + 310f, y + 76f, 10f, 10f, p)
        p.style = Paint.Style.FILL; p.color = Color.DKGRAY
        c.drawRect(x + 28f, y + 76f, x + 36f, y + 112f, p)
        c.drawRect(x + 274f, y + 76f, x + 282f, y + 112f, p)

        val dirArr = if (dir > 0f) "->" else "<-"
        val statusStr = when (phase) {
            "ARRIVING" -> "ПРИБЫВАЕТ"
            "STOPPED" -> "СТОИТ: ${ceil(stopTimer).toInt()} СЕК"
            else -> "УХОДИТ"
        }

        p.textAlign = Paint.Align.LEFT; p.textSize = 18f; p.color = Color.rgb(255, 195, 45)
        c.drawText("1 ПУТЬ: ${kind.title} $dirArr", x + 14f, y + 26f, p)
        p.color = Color.rgb(120, 240, 190)
        c.drawText("ДО: $nextName", x + 14f, y + 47f, p)
        p.color = Color.rgb(255, 110, 110)
        c.drawText(statusStr, x + 14f, y + 67f, p)
    }

    fun drawPhoneSpeedometer(c: Canvas, p: Paint, x: Float, y: Float, kmh: Int) {
        p.style = Paint.Style.FILL; p.color = Color.rgb(24, 28, 36)
        c.drawRoundRect(x, y, x + 118f, y + 86f, 12f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(130, 145, 170)
        c.drawRoundRect(x, y, x + 118f, y + 86f, 12f, 12f, p)
        p.style = Paint.Style.FILL; p.color = Color.rgb(32, 42, 60)
        c.drawRect(x + 8f, y + 8f, x + 104f, y + 68f, p)
        p.color = Color.GRAY; c.drawCircle(x + 111f, y + 38f, 3f, p)

        p.textAlign = Paint.Align.CENTER; p.textSize = 23f
        p.color = if (kmh > 180) Color.rgb(255, 95, 85) else Color.rgb(95, 245, 175)
        c.drawText("$kmh", x + 56f, y + 34f, p)
        p.textSize = 13f; p.color = Color.LTGRAY
        c.drawText("КМ/Ч", x + 56f, y + 51f, p)
    }

    // Аккуратный киоск с полосатым козырьком, витриной и прилавком (без лишней вывески)
    private fun drawBeautifulKiosk(c: Canvas, p: Paint, sx: Float, platY: Float, dark: Float) {
        val kw = 232f
        p.style = Paint.Style.FILL
        p.color = Color.rgb(44, 62, 92)
        c.drawRoundRect(sx, platY - 150f, sx + kw, platY, 12f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(26, 36, 56)
        c.drawRoundRect(sx, platY - 150f, sx + kw, platY, 12f, 12f, p)

        // Светящаяся витрина
        p.style = Paint.Style.FILL
        p.color = if (dark > 0.25f) Color.rgb(255, 232, 148) else Color.rgb(185, 228, 250)
        c.drawRoundRect(sx + 16f, platY - 114f, sx + kw - 16f, platY - 46f, 8f, 8f, p)

        // Полка и напитки в витрине
        p.color = Color.rgb(92, 64, 42)
        c.drawRect(sx + 18f, platY - 80f, sx + kw - 18f, platY - 75f, p)
        p.color = Color.rgb(148, 86, 48)
        c.drawRect(sx + 34f, platY - 100f, sx + 50f, platY - 80f, p)
        c.drawRect(sx + 58f, platY - 100f, sx + 74f, platY - 80f, p)
        p.color = Color.rgb(52, 178, 96)
        c.drawRoundRect(sx + 94f, platY - 104f, sx + 108f, platY - 80f, 4f, 4f, p)
        p.color = Color.rgb(232, 152, 52)
        c.drawOval(sx + 126f, platY - 96f, sx + 164f, platY - 80f, p)
        p.color = Color.rgb(220, 62, 68)
        c.drawRoundRect(sx + 178f, platY - 102f, sx + 196f, platY - 80f, 4f, 4f, p)

        // Прилавок
        p.color = Color.rgb(218, 152, 68)
        c.drawRect(sx + 8f, platY - 48f, sx + kw - 8f, platY - 38f, p)
        p.color = Color.rgb(30, 38, 56)
        c.drawRect(sx + 14f, platY - 38f, sx + kw - 14f, platY, p)

        // Полосатый козырёк
        val stripes = 8
        val sw = (kw + 16f) / stripes
        for (i in 0 until stripes) {
            p.color = if (i % 2 == 0) Color.rgb(232, 68, 62) else Color.rgb(250, 245, 232)
            c.drawRect(sx - 8f + i * sw, platY - 142f, sx - 8f + (i + 1) * sw, platY - 120f, p)
        }
    }

    fun drawStation(c: Canvas, p: Paint, idx: Int, w: Float, platY: Float, dark: Float) {
        p.style = Paint.Style.FILL
        when (idx) {
            0 -> {
                p.color = Color.rgb(232, 212, 184); c.drawRect(w * 0.18f, platY - 235f, w * 0.66f, platY, p)
                p.color = Color.argb(235, 205, 110, 105)
                c.drawArc(w * 0.30f - 140f, platY - 365f, w * 0.30f + 140f, platY - 105f, 180f, 180f, true, p)
                p.color = Color.WHITE; c.drawCircle(w * 0.30f, platY - 195f, 28f, p)
                drawBeautifulKiosk(c, p, w * 0.72f, platY, dark)
            }
            1 -> {
                p.color = Color.rgb(54, 112, 182); c.drawRect(0f, platY + 20f, w, platY + 220f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(185, 55, 55); p.strokeWidth = 8f
                for (i in 0..7) {
                    val ax = i * (w / 7f)
                    c.drawArc(ax - 110f, platY - 195f, ax + 110f, platY + 85f, 180f, 180f, false, p)
                }
                p.style = Paint.Style.FILL
            }
            2 -> {
                p.color = Color.rgb(130, 142, 162); c.drawRect(w * 0.08f, platY - 220f, w * 0.64f, platY, p)
                p.color = Color.rgb(42, 165, 225); c.drawRect(w * 0.12f, platY - 165f, w * 0.60f, platY - 40f, p)
                p.color = Color.rgb(235, 135, 28); c.drawRoundRect(w * 0.18f, platY - 208f, w * 0.54f, platY - 174f, 8f, 8f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 24f
                c.drawText("ТЦ ПЕРЕКРЕСТОК", w * 0.36f, platY - 183f, p)
                val mx = w * 0.70f
                p.color = Color.rgb(46, 30, 44); c.drawRoundRect(mx, platY - 150f, mx + 240f, platY, 10f, 10f, p)
                p.color = Color.rgb(235, 140, 30); c.drawRoundRect(mx + 10f, platY - 182f, mx + 230f, platY - 140f, 8f, 8f, p)
                p.color = Color.rgb(255, 210, 90); c.drawRoundRect(mx + 20f, platY - 125f, mx + 220f, platY - 60f, 6f, 6f, p)
                p.color = Color.BLACK; p.textSize = 20f
                c.drawText("МАГАЗИН (БИТА)", mx + 120f, platY - 155f, p)
            }
            3 -> {
                p.color = Color.rgb(148, 72, 58); c.drawRect(w * 0.12f, platY - 190f, w * 0.52f, platY, p)
                p.color = Color.rgb(110, 115, 125); c.drawRect(w * 0.55f, platY - 240f, w * 0.58f, platY, p)
            }
            4 -> {
                for (i in 0..9) {
                    val tx = 80f + i * (w / 9.5f)
                    p.color = Color.rgb(92, 62, 42); c.drawRect(tx - 6f, platY - 110f, tx + 6f, platY, p)
                    p.color = Color.rgb(38, 115, 58)
                    val tree = Path().apply { moveTo(tx, platY - 210f); lineTo(tx - 42f, platY - 90f); lineTo(tx + 42f, platY - 90f); close() }
                    c.drawPath(tree, p)
                }
                p.color = Color.rgb(28, 136, 62); c.drawCircle(w * 0.85f, platY - 32f, 52f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
                c.drawText("УКРЫТИЕ", w * 0.85f, platY - 28f, p)
            }

            else -> {
                val buildings = listOf(
                    floatArrayOf(w * 0.04f, platY - 295f, w * 0.21f, Color.rgb(168, 152, 136).toFloat()),
                    floatArrayOf(w * 0.19f, platY - 335f, w * 0.37f, Color.rgb(118, 132, 152).toFloat()),
                    floatArrayOf(w * 0.36f, platY - 260f, w * 0.55f, Color.rgb(186, 138, 114).toFloat()),
                    floatArrayOf(w * 0.54f, platY - 315f, w * 0.74f, Color.rgb(104, 118, 138).toFloat()),
                    floatArrayOf(w * 0.73f, platY - 245f, w * 0.93f, Color.rgb(154, 148, 142).toFloat())
                )
                for ((bi, b) in buildings.withIndex()) {
                    val bx1 = b[0]; val by1 = b[1]; val bx2 = b[2]; val bCol = b[3].toInt()
                    p.style = Paint.Style.FILL
                    p.color = bCol
                    c.drawRect(bx1, by1, bx2, platY, p)
                    p.color = Color.rgb(54, 60, 72)
                    c.drawRect(bx1 - 4f, by1 - 8f, bx2 + 4f, by1, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.rgb(42, 48, 58)
                    c.drawRect(bx1, by1, bx2, platY, p)

                    p.style = Paint.Style.FILL
                    val cols = 3
                    val rows = ((platY - by1 - 24f) / 42f).toInt().coerceAtLeast(3)
                    val cellW = (bx2 - bx1 - 20f) / cols
                    for (r in 0 until rows) {
                        for (col in 0 until cols) {
                            val wx = bx1 + 12f + col * cellW
                            val wy = by1 + 16f + r * 40f
                            val litWin = dark > 0.25f && ((bi + r + col) % 2 == 0)
                            p.color = if (litWin) Color.rgb(255, 224, 115) else Color.rgb(58, 76, 98)
                            c.drawRect(wx, wy, wx + cellW - 10f, wy + 22f, p)
                            if (col == 1 && r > 0) {
                                p.color = Color.rgb(72, 78, 90)
                                c.drawRect(wx - 4f, wy + 14f, wx + cellW - 6f, wy + 25f, p)
                            }
                        }
                    }
                }
                for (lx in floatArrayOf(w * 0.14f, w * 0.48f, w * 0.84f)) {
                    p.style = Paint.Style.FILL
                    p.color = Color.rgb(45, 50, 60)
                    c.drawRect(lx - 3f, platY - 125f, lx + 3f, platY, p)
                    c.drawRect(lx - 14f, platY - 128f, lx + 14f, platY - 123f, p)
                    p.color = if (dark > 0.25f) Color.rgb(255, 240, 150) else Color.rgb(210, 220, 230)
                    c.drawCircle(lx - 12f, platY - 121f, 4.5f, p)
                    c.drawCircle(lx + 12f, platY - 121f, 4.5f, p)
                }
            }
        }
    }

    fun drawCitizen(c: Canvas, p: Paint, cit: Citizen, platY: Float) {
        p.style = Paint.Style.FILL
        p.color = cit.shirtCol
        c.drawRect(cit.x - 13f, platY - 66f, cit.x + 13f, platY - 20f, p)
        p.color = Color.rgb(45, 58, 82)
        c.drawRect(cit.x - 12f, platY - 24f, cit.x + 12f, platY, p)
        p.color = Color.rgb(240, 200, 170)
        c.drawCircle(cit.x, platY - 78f, 11.5f, p)

        if (cit.reactTimer > 0f) {
            p.color = Color.rgb(25, 30, 42)
            c.drawRect(cit.x + cit.dir * 14f, platY - 68f, cit.x + cit.dir * 22f, platY - 52f, p)
            p.color = if (cit.actionType == "PHONE") Color.rgb(95, 225, 255) else Color.rgb(255, 85, 85)
            c.drawCircle(cit.x + cit.dir * 18f, platY - 60f, 4f, p)
            p.textAlign = Paint.Align.CENTER; p.textSize = 18f
            c.drawText(if (cit.actionType == "PHONE") "СНИМАЕТ!" else "ЗВОНОК ТБ!", cit.x, platY - 98f, p)
        }
    }

    // Полицейский в форме с фуражкой (без мигалки на голове!)
    fun drawGuard(c: Canvas, p: Paint, g: Guard, platY: Float, dark: Float, sirenPhase: Float = 0f) {
        p.style = Paint.Style.FILL
        if (g.isPolice) {
            // Тёмно-синий китель и брюки с красным кантом
            p.color = if (g.stun > 0f) Color.GRAY else Color.rgb(22, 42, 118)
            c.drawRect(g.x - 16f, platY - 74f, g.x + 16f, platY - 22f, p)
            p.color = Color.rgb(215, 45, 45)
            c.drawRect(g.x - 16f, platY - 46f, g.x + 16f, platY - 43f, p)
            // Белая рубашка и погоны
            p.color = Color.WHITE
            c.drawRect(g.x - 5f, platY - 74f, g.x + 5f, platY - 64f, p)
            p.color = Color.rgb(235, 195, 165); c.drawCircle(g.x, platY - 86f, 13f, p)
            // Полицейская фуражка с кокардой и козырьком (без мигалки)
            p.color = Color.rgb(18, 34, 96)
            c.drawRect(g.x - 18f, platY - 101f, g.x + 18f, platY - 94f, p)
            p.color = Color.rgb(215, 45, 45)
            c.drawRect(g.x - 16f, platY - 94f, g.x + 16f, platY - 91f, p)
            p.color = Color.rgb(255, 215, 65)
            c.drawCircle(g.x, platY - 97f, 2.5f, p)
            p.color = Color.rgb(20, 24, 32)
            c.drawRect(g.x + g.dir * 8f, platY - 92f, g.x + g.dir * 21f, platY - 89f, p)
        } else {
            p.color = if (g.stun > 0f) Color.GRAY else Color.rgb(28, 46, 88)
            c.drawRect(g.x - 15f, platY - 72f, g.x + 15f, platY - 22f, p)
            p.color = Color.rgb(235, 195, 165); c.drawCircle(g.x, platY - 84f, 13f, p)
            p.color = Color.rgb(15, 32, 66); c.drawRect(g.x - 15f, platY - 99f, g.x + 15f, platY - 90f, p)
        }

        if (g.stun <= 0f) {
            p.color = if (g.isPolice) {
                Color.argb(if (dark > 0.25f) 90 else 45, 120, 195, 255)
            } else {
                Color.argb(if (dark > 0.25f) 85 else 35, 255, 240, 130)
            }
            val beam = Path().apply {
                moveTo(g.x + g.dir * 15f, platY - 58f)
                lineTo(g.x + g.dir * 165f, platY - 95f)
                lineTo(g.x + g.dir * 165f, platY - 5f)
                close()
            }
            c.drawPath(beam, p)
        }
    }
}

