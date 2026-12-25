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

object TrainRenderer {
    fun blend(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r, g, b)
    }

    fun drawSky(c: Canvas, p: Paint, timeOfDay: Float, w: Float, h: Float): Float {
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

    fun drawTrain(c: Canvas, p: Paint, kind: TrainKind, trainX: Float, trainLen: Float, trainH: Float, railY: Float, dir: Float, dark: Float, bgScroll: Float, wheelAngle: Float, vw: Float) {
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
            val noseExt = when (kind) {
                TrainKind.SAPSAN -> 92f
                TrainKind.LASTOCHKA -> 48f
                TrainKind.IVOLGA -> 36f
                TrainKind.EP2D -> 22f
            }
            val leftX = if (isLeftHead) cx - noseExt else cx
            val rightX = if (isRightHead) cx + carW + noseExt else cx + carW

            val (bodyCol, roofCol, stripeMain, skirtCol) = when (kind) {
                TrainKind.SAPSAN -> arrayOf(Color.rgb(246, 248, 252), Color.rgb(218, 38, 44), Color.rgb(25, 78, 175), Color.rgb(218, 38, 44))
                TrainKind.LASTOCHKA -> arrayOf(Color.rgb(214, 220, 228), Color.rgb(120, 128, 140), Color.rgb(214, 34, 40), Color.rgb(58, 64, 74))
                TrainKind.IVOLGA -> arrayOf(Color.rgb(248, 250, 252), Color.rgb(92, 98, 110), Color.rgb(34, 38, 46), Color.rgb(242, 96, 28))
                TrainKind.EP2D -> arrayOf(Color.rgb(232, 236, 242), Color.rgb(148, 156, 168), Color.rgb(236, 124, 24), Color.rgb(96, 104, 116))
            }

            val carPath = Path()
            if (kind == TrainKind.SAPSAN && (isLeftHead || isRightHead)) {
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
            val slotW = (winEnd - winStart) / 6
            for (wi in 0 until 6) {
                val wx1 = winStart + wi * slotW + 4f
                val wx2 = wx1 + slotW - 8f
                p.style = Paint.Style.FILL; p.color = winFill
                c.drawRoundRect(wx1, topY + 18f, wx2, topY + 48f, 7f, 7f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = winStroke
                c.drawRoundRect(wx1, topY + 18f, wx2, topY + 48f, 7f, 7f, p)
            }

            for (dx in floatArrayOf(cx + 14f, cx + carW - 36f)) {
                p.style = Paint.Style.FILL; p.color = Color.argb(40, 0, 0, 0)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 8f, 8f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f
                p.color = if (kind == TrainKind.SAPSAN) Color.rgb(218, 38, 44) else Color.rgb(75, 82, 94)
                c.drawRoundRect(dx, topY + 14f, dx + 22f, topY + trainH - 4f, 8f, 8f, p)
                c.drawLine(dx + 11f, topY + 14f, dx + 11f, topY + trainH - 4f, p)
                p.style = Paint.Style.FILL; p.color = winFill
                c.drawRoundRect(dx + 4f, topY + 19f, dx + 18f, topY + 44f, 4f, 4f, p)
            }

            if (isLeftHead) {
                val isFront = dir < 0f
                p.style = Paint.Style.FILL; p.color = Color.rgb(28, 36, 48)
                if (kind == TrainKind.SAPSAN) {
                    val cab = Path().apply { moveTo(cx - 6f, topY + 15f); lineTo(leftX + 22f, topY + 48f); lineTo(cx - 6f, topY + 48f); close() }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(leftX + 10f, topY + 16f, cx - 6f, topY + 46f, 10f, 10f, p)
                }
                p.color = if (isFront) Color.rgb(255, 232, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(leftX + 14f, topY + trainH - 22f, 6.5f, p)
            }
            if (isRightHead) {
                val isFront = dir > 0f
                p.style = Paint.Style.FILL; p.color = Color.rgb(28, 36, 48)
                if (kind == TrainKind.SAPSAN) {
                    val cab = Path().apply { moveTo(cx + carW + 6f, topY + 15f); lineTo(rightX - 22f, topY + 48f); lineTo(cx + carW + 6f, topY + 48f); close() }
                    c.drawPath(cab, p)
                } else {
                    c.drawRoundRect(cx + carW + 6f, topY + 16f, rightX - 10f, topY + 46f, 10f, 10f, p)
                }
                p.color = if (isFront) Color.rgb(255, 232, 95) else Color.rgb(220, 35, 35)
                c.drawCircle(rightX - 14f, topY + trainH - 22f, 6.5f, p)
            }
            c.restore()

            p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(42, 48, 58)
            c.drawPath(carPath, p)

            p.style = Paint.Style.FILL
            p.color = if (kind == TrainKind.SAPSAN) Color.rgb(25, 78, 175) else Color.rgb(218, 38, 44)
            c.drawRoundRect(cx + carW * 0.42f, topY - 7f, cx + carW * 0.58f, topY, 3f, 3f, p)
            if (isLeftHead || isRightHead) {
                val pr = cx + carW * 0.5f
                p.strokeWidth = 3f; p.color = Color.rgb(55, 62, 74)
                c.drawLine(pr - 14f, topY - 7f, pr + 8f, topY - 24f, p)
                c.drawLine(pr + 8f, topY - 24f, pr - 10f, topY - 38f, p)
                c.drawRect(pr - 24f, topY - 40f, pr + 6f, topY - 37f, p)
            }

            for (bx in floatArrayOf(cx + 36f, cx + carW - 64f)) {
                p.style = Paint.Style.FILL; p.color = Color.rgb(44, 50, 60)
                c.drawRect(bx - 6f, railY - 17f, bx + 34f, railY - 10f, p)
                for (wx in floatArrayOf(bx, bx + 28f)) {
                    p.style = Paint.Style.FILL; p.color = Color.rgb(66, 74, 86)
                    c.drawCircle(wx, railY - 11f, 11.5f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f; p.color = Color.rgb(30, 34, 42)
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
    fun drawScheduleBoard(c: Canvas, p: Paint, x: Float, y: Float, kind: TrainKind, dir: Float, phase: String, stopTimer: Float, nextName: String) {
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
            "STOPPED" -> "ОТПР: ${ceil(stopTimer).toInt()} СЕК"
            else -> "УХОДИТ"
        }
        p.textAlign = Paint.Align.LEFT; p.textSize = 16f; p.color = Color.rgb(255, 195, 45)
        c.drawText("1 ПУТЬ: ${kind.title} $dirArr", x + 14f, y + 26f, p)
        p.color = Color.rgb(120, 240, 150)
        c.drawText("ДО: $nextName", x + 14f, y + 47f, p)
        p.color = Color.rgb(255, 110, 110)
        c.drawText(statusStr, x + 14f, y + 67f, p)
    }

    fun drawPhoneSpeedometer(c: Canvas, p: Paint, x: Float, y: Float, kmh: Int) {
        p.style = Paint.Style.FILL; p.color = Color.rgb(24, 28, 36)
        c.drawRoundRect(x, y, x + 118f, y + 66f, 12f, 12f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(130, 145, 170)
        c.drawRoundRect(x, y, x + 118f, y + 66f, 12f, 12f, p)
        p.style = Paint.Style.FILL; p.color = Color.rgb(12, 42, 68)
        c.drawRoundRect(x + 8f, y + 6f, x + 104f, y + 60f, 6f, 6f, p)
        p.color = Color.GRAY; c.drawCircle(x + 111f, y + 33f, 3f, p)

        p.textAlign = Paint.Align.CENTER; p.textSize = 23f
        p.color = if (kmh > 180) Color.rgb(255, 95, 95) else Color.rgb(95, 245, 175)
        c.drawText("$kmh", x + 56f, y + 34f, p)
        p.textSize = 13f; p.color = Color.LTGRAY
        c.drawText("КМ/Ч", x + 56f, y + 51f, p)
    }

    fun drawStation(c: Canvas, p: Paint, idx: Int, w: Float, platY: Float, dark: Float) {
        p.style = Paint.Style.FILL
        when (idx) {
            0 -> {
                p.color = Color.rgb(232, 212, 184); c.drawRect(w * 0.10f, platY - 235f, w * 0.66f, platY, p)
                p.color = Color.argb(205, 110, 185, 235)
                c.drawArc(w * 0.38f - 140f, platY - 365f, w * 0.38f + 140f, platY - 105f, 180f, 180f, true, p)
                p.color = Color.WHITE; c.drawCircle(w * 0.38f, platY - 195f, 28f, p)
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
                    val tree = Path().apply { moveTo(tx, platY - 210f); lineTo(tx - 42f, platY - 90f); lineTo(tx + 42f, platY - 90f); close() }
                    c.drawPath(tree, p)
                }
                p.color = Color.rgb(28, 138, 62); c.drawCircle(w * 0.85f, platY - 32f, 52f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
                c.drawText("УКРЫТИЕ", w * 0.85f, platY - 26f, p)
            }
        }
    }

    fun drawGuard(c: Canvas, p: Paint, g: Guard, platY: Float, dark: Float) {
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
}
