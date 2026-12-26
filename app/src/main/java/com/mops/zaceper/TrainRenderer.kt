package com.mops.zaceper

import android.graphics.*
import android.media.AudioManager
import android.media.ToneGenerator
import kotlin.math.*
import kotlin.random.Random

enum class TrainKind(
    val title: String,
    val kmh: Int,
    val speed: Float,
    val reward: Int,
    val bodyColor: Int,
    val stripeColor: Int
) {
    ER2("ЭР2 РЕТРО", 85, 190f, 35, Color.rgb(42, 128, 68), Color.rgb(235, 195, 45)),
    EP2D("ЭП2Д", 110, 235f, 50, Color.rgb(235, 238, 244), Color.rgb(210, 48, 52)),
    IVOLGA("ИВОЛГА", 125, 265f, 65, Color.rgb(242, 245, 250), Color.rgb(45, 145, 225)),
    LASTOCHKA("ЛАСТОЧКА", 150, 310f, 85, Color.rgb(245, 245, 248), Color.rgb(220, 42, 48)),
    SAPSAN("САПСАН", 220, 380f, 125, Color.rgb(248, 250, 255), Color.rgb(205, 38, 44))
}

data class GripSpot(
    val label: String,
    val x: Float,
    val y: Float,
    val mult: Float,
    val risk: Float
)

data class Guard(
    var x: Float,
    var dir: Float,
    var isPolice: Boolean = false,
    var stun: Float = 0f,
    var spotTimer: Float = 0f
)

data class Citizen(
    var x: Float,
    var dir: Float,
    val coatColor: Int,
    var reacted: Boolean = false,
    var actionType: String = "",
    var reactTimer: Float = 0f
)

object SoundFX {
    private val tg = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 65)
    } catch (_: Exception) {
        null
    }

    fun horn() { try { tg?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180) } catch (_: Exception) {} }
    fun coin() { try { tg?.startTone(ToneGenerator.TONE_PROP_ACK, 110) } catch (_: Exception) {} }
    fun grab() { try { tg?.startTone(ToneGenerator.TONE_PROP_BEEP, 90) } catch (_: Exception) {} }
    fun hit() { try { tg?.startTone(ToneGenerator.TONE_CDMA_ABBR_ALERT, 140) } catch (_: Exception) {} }
    fun siren() { try { tg?.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 240) } catch (_: Exception) {} }
    fun wheel() { try { tg?.startTone(ToneGenerator.TONE_PROP_NACK, 45) } catch (_: Exception) {} }
    fun policeWail(high: Boolean) {
        try {
            tg?.startTone(if (high) ToneGenerator.TONE_SUP_RINGTONE else ToneGenerator.TONE_SUP_BUSY, 160)
        } catch (_: Exception) {}
    }
}
object TrainRenderer {

    fun getGripSpots(kind: TrainKind, tx: Float, tLen: Float, tH: Float, railY: Float): List<GripSpot> {
        val roofY = railY - tH - 8f
        val midY = railY - tH * 0.52f
        return listOf(
            GripSpot("ХВОСТ / СЦЕПКА", tx + 24f, midY, 1.2f, 0.14f),
            GripSpot("ГАРМОШКА", tx + tLen * 0.48f, midY, 1.0f, 0.08f),
            GripSpot("КРЫША", tx + tLen * 0.55f, roofY, 1.5f, 0.22f),
            GripSpot("НОС КАБИНЫ", tx + tLen - 26f, midY, 1.7f, 0.28f),
            GripSpot("СТЕНКА ВАГОНА", tx + tLen * 0.74f, midY + 6f, 2.0f, 0.36f)
        )
    }

    fun drawSky(c: Canvas, p: Paint, timeOfDay: Float, w: Float, h: Float): Float {
        // 0.0 - ночь, 0.25 - рассвет, 0.5 - день, 0.75 - закат, 1.0 - ночь
        val dayAmount = sin(timeOfDay * PI.toFloat()).coerceIn(0f, 1f)
        val dark = (1f - dayAmount).coerceIn(0f, 1f)

        val topCol = blendColor(Color.rgb(12, 18, 38), Color.rgb(68, 148, 232), dayAmount)
        val botCol = blendColor(Color.rgb(28, 36, 64), Color.rgb(175, 218, 250), dayAmount)

        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.78f, topCol, botCol, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null

        // Солнце или Луна
        val sunX = w * (0.15f + timeOfDay * 0.7f)
        val sunY = h * (0.48f - dayAmount * 0.34f)
        if (dayAmount > 0.25f) {
            p.color = Color.argb((dayAmount * 255).toInt(), 255, 232, 110)
            c.drawCircle(sunX, sunY, 34f, p)
        } else {
            p.color = Color.argb(((1f - dayAmount) * 230).toInt(), 235, 240, 255)
            c.drawCircle(w * 0.82f, h * 0.16f, 24f, p)
            p.color = Color.argb(((1f - dayAmount) * 200).toInt(), 255, 255, 255)
            for (i in 0 until 24) {
                val sx = ((i * 197 + 43) % w.toInt()).toFloat()
                val sy = ((i * 89 + 19) % (h * 0.42f).toInt()).toFloat()
                c.drawCircle(sx, sy, if (i % 3 == 0) 2.5f else 1.5f, p)
            }
        }
        return dark
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt()
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt()
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        return Color.rgb(r, g, b)
    }
    fun drawTransitBackground(
        c: Canvas, p: Paint, w: Float, platY: Float, dark: Float,
        bgScroll: Float, prevIdx: Int, nextIdx: Int, prog: Float
    ) {
        p.style = Paint.Style.FILL
        // Дальние холмы
        p.color = blendColor(Color.rgb(58, 92, 68), Color.rgb(22, 34, 28), dark)
        val hillStep = 280f
        var hx = -((bgScroll * 0.18f) % hillStep) - hillStep
        while (hx < w + hillStep) {
            c.drawCircle(hx + 140f, platY + 25f, 165f, p)
            hx += hillStep
        }

        // Декорации в зависимости от перегона (мост, лес, промзона или город)
        val isRiver = (prevIdx == 1 || nextIdx == 1)
        val isForest = (prevIdx == 4 || nextIdx == 4)
        val isCity = (prevIdx == 5 || nextIdx == 5)

        if (isRiver) {
            p.color = blendColor(Color.rgb(42, 118, 178), Color.rgb(18, 44, 76), dark)
            c.drawRect(0f, platY - 12f, w, platY + 18f, p)
            p.color = blendColor(Color.rgb(110, 118, 130), Color.rgb(52, 58, 68), dark)
            var archX = -((bgScroll * 0.55f) % 240f) - 240f
            while (archX < w + 240f) {
                c.drawRect(archX, platY - 115f, archX + 18f, platY, p)
                c.drawRect(archX, platY - 115f, archX + 240f, platY - 102f, p)
                archX += 240f
            }
        } else if (isForest) {
            val treeStep = 95f
            var tx = -((bgScroll * 0.5f) % treeStep) - treeStep
            while (tx < w + treeStep) {
                p.color = blendColor(Color.rgb(86, 58, 38), Color.rgb(38, 26, 18), dark)
                c.drawRect(tx + 24f, platY - 55f, tx + 36f, platY, p)
                p.color = blendColor(Color.rgb(36, 112, 48), Color.rgb(16, 48, 22), dark)
                c.drawCircle(tx + 30f, platY - 75f, 34f, p)
                tx += treeStep
            }
        } else {
            // Городские многоэтажки или заводские корпуса
            val bStep = 190f
            var bx = -((bgScroll * 0.42f) % bStep) - bStep
            var idx = 0
            while (bx < w + bStep) {
                val bh = if (isCity) 155f + (idx % 3) * 35f else 110f + (idx % 2) * 30f
                p.color = blendColor(Color.rgb(78, 86, 102), Color.rgb(32, 36, 46), dark)
                c.drawRect(bx + 12f, platY - bh, bx + 158f, platY, p)
                if (dark > 0.45f) {
                    p.color = Color.argb(195, 255, 218, 95)
                    var wy = platY - bh + 18f
                    while (wy < platY - 24f) {
                        c.drawRect(bx + 28f, wy, bx + 48f, wy + 14f, p)
                        c.drawRect(bx + 74f, wy, bx + 94f, wy + 14f, p)
                        c.drawRect(bx + 120f, wy, bx + 140f, wy + 14f, p)
                        wy += 28f
                    }
                }
                bx += bStep
                idx++
            }
        }

        // Опоры контактной сети и провод
        p.color = blendColor(Color.rgb(65, 70, 80), Color.rgb(34, 38, 45), dark)
        var poleX = -((bgScroll * 0.85f) % 320f) - 320f
        while (poleX < w + 320f) {
            c.drawRect(poleX, platY - 175f, poleX + 8f, platY, p)
            c.drawRect(poleX, platY - 165f, poleX + 46f, platY - 160f, p)
            poleX += 320f
        }
        p.strokeWidth = 2f
        c.drawLine(0f, platY - 160f, w, platY - 160f, p)
    }
    fun drawStation(c: Canvas, p: Paint, idx: Int, w: Float, platY: Float, dark: Float) {
        drawTransitBackground(c, p, w, platY, dark, idx * 420f, idx, idx, 0f)
        p.style = Paint.Style.FILL

        // Навес перрона
        p.color = blendColor(Color.rgb(54, 62, 76), Color.rgb(26, 30, 38), dark)
        c.drawRect(140f, platY - 135f, 760f, platY - 122f, p)
        c.drawRect(210f, platY - 122f, 222f, platY, p)
        c.drawRect(680f, platY - 122f, 692f, platY, p)

        when (idx) {
            0 -> {
                // 1. Центральный вокзал: здание и ларёк справа
                p.color = blendColor(Color.rgb(178, 154, 118), Color.rgb(78, 66, 52), dark)
                c.drawRect(80f, platY - 195f, 460f, platY, p)
                p.color = Color.WHITE; c.drawCircle(270f, platY - 155f, 22f, p)
                p.color = Color.BLACK; c.drawLine(270f, platY - 155f, 270f, platY - 170f, p)
                c.drawLine(270f, platY - 155f, 282f, platY - 155f, p)

                // Ларёк
                p.color = Color.rgb(38, 138, 92)
                c.drawRoundRect(w * 0.70f, platY - 115f, w * 0.90f, platY, 12f, 12f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 20f
                c.drawText("ЛАРЁК", w * 0.80f, platY - 78f, p)
            }
            1 -> {
                // 2. Речной мост
                p.color = blendColor(Color.rgb(42, 118, 178), Color.rgb(18, 44, 76), dark)
                c.drawRect(-w, platY + 25f, w * 2f, platY + 120f, p)
            }
            2 -> {
                // 3. ТЦ Рынок справа
                p.color = Color.rgb(195, 78, 52)
                c.drawRoundRect(w * 0.68f, platY - 135f, w * 0.91f, platY, 14f, 14f, p)
                p.color = Color.rgb(255, 220, 75); p.textAlign = Paint.Align.CENTER; p.textSize = 21f
                c.drawText("ТЦ РЫНОК", w * 0.795f, platY - 92f, p)
            }
            3 -> {
                // 4. Промзона / Депо
                p.color = blendColor(Color.rgb(98, 72, 62), Color.rgb(46, 34, 30), dark)
                c.drawRect(440f, platY - 165f, 780f, platY, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                c.drawText("ДЕПО №4", 610f, platY - 125f, p)
            }
            4 -> {
                // 5. Лесная: кусты для укрытия слева
                p.color = blendColor(Color.rgb(34, 125, 48), Color.rgb(16, 56, 24), dark)
                c.drawCircle(240f, platY - 26f, 42f, p)
                c.drawCircle(305f, platY - 32f, 48f, p)
                c.drawCircle(375f, platY - 24f, 40f, p)
                p.color = Color.rgb(175, 245, 175); p.textAlign = Paint.Align.CENTER; p.textSize = 18f
                c.drawText("КУСТЫ (УКРЫТИЕ)", 305f, platY - 82f, p)
            }
            5 -> {
                // 6. Городская: остановка автобуса №6 справа
                p.color = Color.rgb(42, 128, 198)
                c.drawRoundRect(w * 0.72f, platY - 115f, w * 0.92f, platY, 12f, 12f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                c.drawText("АВТОБУС №6", w * 0.82f, platY - 76f, p)
            }
        }
    }

    fun drawScheduleBoard(
        c: Canvas, p: Paint, x: Float, y: Float,
        kind: TrainKind, dir: Float, phase: String, stopTimer: Float, nextStation: String
    ) {
        p.style = Paint.Style.FILL; p.color = Color.rgb(20, 24, 34)
        c.drawRoundRect(x - 145f, y - 42f, x + 145f, y + 42f, 10f, 10f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(95, 165, 245)
        c.drawRoundRect(x - 145f, y - 42f, x + 145f, y + 42f, 10f, 10f, p)

        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 16f
        p.color = Color.rgb(255, 215, 65)
        val arrow = if (dir > 0f) "->" else "<-"
        c.drawText("${kind.title} $arrow $nextStation", x, y - 12f, p)

        p.color = Color.rgb(115, 235, 145); p.textSize = 15f
        val status = when (phase) {
            "STOPPED" -> "ОТПРАВЛЕНИЕ ЧЕРЕЗ ${max(0, stopTimer.toInt())}с"
            "ARRIVING" -> "ПРИБЫТИЕ НА ПЕРРОН"
            else -> "ОТПРАВЛЯЕТСЯ"
        }
        c.drawText(status, x, y + 18f, p)
    }
    fun drawTrain(
        c: Canvas, p: Paint, kind: TrainKind, tx: Float, tLen: Float, tH: Float,
        railY: Float, dark: Float, bgScroll: Float, wheelAngle: Float, dir: Float
    ) {
        val topY = railY - tH - 10f
        val botY = railY - 10f

        // Пантограф на крыше
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(185, 192, 204)
        val px1 = tx + tLen * 0.35f
        c.drawLine(px1, topY, px1 - 18f, topY - 22f, p)
        c.drawLine(px1 - 18f, topY - 22f, px1 + 12f, topY - 40f, p)
        c.drawLine(px1 - 8f, topY - 40f, px1 + 28f, topY - 40f, p)

        // Основной кузов состава (2 сцепленных вагона с гармошкой посередине)
        val carLen = tLen * 0.47f
        val gap = tLen * 0.06f

        // Гармошка между вагонами
        p.style = Paint.Style.FILL; p.color = Color.rgb(44, 48, 56)
        c.drawRect(tx + carLen - 4f, topY + 8f, tx + carLen + gap + 4f, botY - 4f, p)

        for (car in 0..1) {
            val cx0 = if (car == 0) tx else tx + carLen + gap
            val cx1 = cx0 + carLen

            p.style = Paint.Style.FILL; p.color = kind.bodyColor
            c.drawRoundRect(cx0, topY, cx1, botY, 16f, 16f, p)

            // Фирменная полоса
            p.color = kind.stripeColor
            c.drawRect(cx0 + 6f, topY + tH * 0.56f, cx1 - 6f, topY + tH * 0.72f, p)

            // Окна вагона
            p.color = if (dark > 0.45f) Color.rgb(255, 228, 125) else Color.rgb(42, 64, 88)
            var wx = cx0 + 36f
            while (wx < cx1 - 54f) {
                c.drawRoundRect(wx, topY + 16f, wx + 34f, topY + 42f, 6f, 6f, p)
                wx += 48f
            }
        }

        // Лобовое стекло и фара со стороны движения
        val noseX = if (dir > 0f) tx + tLen - 22f else tx + 22f
        p.color = Color.rgb(24, 32, 46)
        c.drawCircle(noseX, topY + 30f, 14f, p)

        // Фара
        p.color = Color.rgb(255, 245, 165)
        c.drawCircle(noseX, botY - 18f, 7f, p)
        if (dark > 0.35f) {
            p.color = Color.argb(65, 255, 245, 150)
            val beam = Path().apply {
                moveTo(noseX, botY - 18f)
                lineTo(noseX + dir * 220f, botY - 55f)
                lineTo(noseX + dir * 220f, botY + 18f)
                close()
            }
            c.drawPath(beam, p)
        }

        // Колёсные пары
        val wheelOffsets = floatArrayOf(0.08f, 0.22f, 0.38f, 0.62f, 0.78f, 0.92f)
        for (off in wheelOffsets) {
            val wx = tx + tLen * off
            p.style = Paint.Style.FILL; p.color = Color.rgb(34, 36, 42)
            c.drawCircle(wx, railY - 7f, 11f, p)
            p.strokeWidth = 2f; p.color = Color.LTGRAY
            c.drawLine(
                wx + cos(wheelAngle) * 8f, railY - 7f + sin(wheelAngle) * 8f,
                wx - cos(wheelAngle) * 8f, railY - 7f - sin(wheelAngle) * 8f, p
            )
        }
    }
    fun drawPug(
        c: Canvas, p: Paint, px: Float, py: Float, facing: Float,
        onTrain: Boolean, scarfWave: Float,
        hasGloves: Boolean, hasSneakers: Boolean, hasBat: Boolean,
        hasCamera: Boolean, hasVest: Boolean, grabbed: Boolean
    ) {
        c.save()
        c.translate(px, py)
        p.style = Paint.Style.FILL

        // Кроссовки или лапки
        p.color = if (hasSneakers) Color.rgb(45, 165, 245) else Color.rgb(185, 148, 105)
        c.drawRoundRect(-14f, -10f, -2f, 0f, 4f, 4f, p)
        c.drawRoundRect(2f, -10f, 14f, 0f, 4f, 4f, p)

        // Тело мопса
        p.color = Color.rgb(218, 182, 134)
        c.drawRoundRect(-15f, -42f, 15f, -8f, 10f, 10f, p)

        // Бронежилет
        if (hasVest) {
            p.color = Color.rgb(48, 62, 82)
            c.drawRoundRect(-16f, -40f, 16f, -16f, 6f, 6f, p)
        }

        // Красный шарф зацепера
        p.color = Color.rgb(225, 45, 52)
        c.drawRect(-15f, -45f, 15f, -38f, p)
        val waveY = sin(scarfWave * 6f) * 5f
        val tail = Path().apply {
            moveTo(-facing * 12f, -42f)
            lineTo(-facing * (34f + if (onTrain) 12f else 0f), -36f + waveY)
            lineTo(-facing * (30f + if (onTrain) 12f else 0f), -28f + waveY)
            close()
        }
        c.drawPath(tail, p)

        // Голова мопса и тёмная мордочка
        p.color = Color.rgb(218, 182, 134)
        c.drawCircle(0f, -56f, 16f, p)
        p.color = Color.rgb(46, 38, 34)
        c.drawCircle(facing * 6f, -53f, 8f, p)
        // Ушки
        c.drawCircle(-13f, -66f, 6f, p)
        c.drawCircle(13f, -66f, 6f, p)
        // Глаз
        p.color = Color.WHITE; c.drawCircle(facing * 7f, -59f, 3.5f, p)
        p.color = Color.BLACK; c.drawCircle(facing * 8f, -59f, 1.8f, p)

        // Экшн-камера на голове
        if (hasCamera) {
            p.color = Color.rgb(35, 38, 45)
            c.drawRect(-5f, -76f, 7f, -69f, p)
            p.color = Color.RED
            c.drawCircle(5f, -72f, 2f, p)
        }

        // Перчатки
        if (hasGloves) {
            p.color = Color.rgb(235, 145, 35)
            c.drawCircle(facing * 15f, -26f, 5.5f, p)
        }

        // Бита в руке
        if (hasBat) {
            p.color = Color.rgb(175, 122, 68)
            c.save()
            c.translate(facing * 16f, -26f)
            c.rotate(facing * -28f)
            c.drawRoundRect(-3f, -32f, 4f, 4f, 3f, 3f, p)
            c.restore()
        }

        c.restore()
    }
    fun drawGuard(c: Canvas, p: Paint, g: Guard, platY: Float, dark: Float, alertLevel: Float) {
        c.save()
        c.translate(g.x, platY)
        p.style = Paint.Style.FILL

        val isStunned = g.stun > 0f
        val uniformCol = when {
            isStunned -> Color.GRAY
            g.isPolice -> Color.rgb(32, 68, 148)
            else -> Color.rgb(44, 108, 62)
        }

        // Ноги и туловище
        p.color = Color.rgb(28, 32, 40)
        c.drawRect(-12f, -28f, -2f, 0f, p)
        c.drawRect(2f, -28f, 12f, 0f, p)
        p.color = uniformCol
        c.drawRoundRect(-16f, -66f, 16f, -26f, 8f, 8f, p)

        // Голова и фуражка
        p.color = Color.rgb(235, 198, 168)
        c.drawCircle(0f, -80f, 13f, p)
        p.color = uniformCol
        c.drawRect(-15f, -95f, 15f, -87f, p)
        if (g.isPolice) {
            p.color = Color.RED
            c.drawRect(-15f, -89f, 15f, -87f, p)
        }

        // Луч фонаря / обзора
        if (!isStunned && alertLevel > 0.1f) {
            p.color = Color.argb((alertLevel * 55).toInt(), 255, 240, 140)
            val cone = Path().apply {
                moveTo(g.dir * 12f, -54f)
                lineTo(g.dir * 155f, -85f)
                lineTo(g.dir * 155f, -15f)
                close()
            }
            c.drawPath(cone, p)
        }

        if (isStunned) {
            p.color = Color.YELLOW; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
            c.drawText("★ ОГЛУШЁН ★", 0f, -104f, p)
        }
        c.restore()
    }

    fun drawCitizen(c: Canvas, p: Paint, cit: Citizen, platY: Float) {
        c.save()
        c.translate(cit.x, platY)
        p.style = Paint.Style.FILL
        p.color = Color.rgb(42, 46, 56)
        c.drawRect(-10f, -26f, 10f, 0f, p)
        p.color = cit.coatColor
        c.drawRoundRect(-14f, -62f, 14f, -24f, 8f, 8f, p)
        p.color = Color.rgb(238, 202, 174)
        c.drawCircle(0f, -75f, 12f, p)

        if (cit.reactTimer > 0f && cit.actionType.isNotEmpty()) {
            p.color = Color.argb(210, 20, 24, 36)
            c.drawRoundRect(-65f, -122f, 65f, -92f, 10f, 10f, p)
            p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 15f
            val txt = if (cit.actionType == "PHONE") "СНИМАЮ!" else "АЛЛО, ТБ!"
            c.drawText(txt, 0f, -102f, p)
        }
        c.restore()
    }
    fun drawCityBus(c: Canvas, p: Paint, bx: Float, platY: Float, wheelAngle: Float, goingRight: Boolean) {
        val topY = platY - 115f
        val botY = platY - 14f
        val len = 340f

        p.style = Paint.Style.FILL
        // Кузов городского автобуса
        p.color = Color.rgb(42, 148, 218)
        c.drawRoundRect(bx, topY, bx + len, botY, 18f, 18f, p)
        p.color = Color.WHITE
        c.drawRect(bx + 8f, topY + 46f, bx + len - 8f, topY + 60f, p)

        // Окна автобуса
        p.color = Color.rgb(34, 54, 78)
        var wx = bx + 26f
        while (wx < bx + len - 56f) {
            c.drawRoundRect(wx, topY + 14f, wx + 42f, topY + 42f, 6f, 6f, p)
            wx += 54f
        }

        // Маршрутный указатель
        p.color = Color.rgb(20, 24, 32)
        val signX = if (goingRight) bx + len - 86f else bx + 16f
        c.drawRect(signX, topY + 14f, signX + 70f, topY + 38f, p)
        p.color = Color.rgb(255, 215, 65); p.textAlign = Paint.Align.CENTER; p.textSize = 16f
        c.drawText("МАРШРУТ", signX + 35f, topY + 31f, p)

        // Колёса
        val w1 = bx + 68f
        val w2 = bx + len - 68f
        for (wxPos in floatArrayOf(w1, w2)) {
            p.color = Color.rgb(28, 30, 36)
            c.drawCircle(wxPos, platY - 12f, 18f, p)
            p.color = Color.LTGRAY
            c.drawCircle(wxPos, platY - 12f, 8f, p)
        }
    }

    fun drawCityMallScene(c: Canvas, p: Paint, w: Float, platY: Float, dark: Float) {
        drawTransitBackground(c, p, w, platY, dark, 120f, 5, 5, 0f)
        p.style = Paint.Style.FILL
        // Автобусная остановка справа
        p.color = blendColor(Color.rgb(52, 62, 78), Color.rgb(26, 32, 42), dark)
        c.drawRect(w - 290f, platY - 110f, w - 70f, platY - 98f, p)
        c.drawRect(w - 270f, platY - 98f, w - 260f, platY, p)
        c.drawRect(w - 100f, platY - 98f, w - 90f, platY, p)
        p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
        c.drawText("ОСТАНОВКА", w - 180f, platY - 72f, p)
    }
    fun drawSpeedometer(c: Canvas, p: Paint, cx: Float, cy: Float, kmh: Int, maxKmh: Int) {
        val r = 56f
        p.style = Paint.Style.FILL; p.color = Color.argb(190, 16, 20, 30)
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3.5f; p.color = Color.rgb(85, 175, 245)
        c.drawCircle(cx, cy, r, p)

        val ratio = (kmh.toFloat() / max(1, maxKmh).toFloat()).coerceIn(0f, 1f)
        val angle = (-215f + ratio * 250f) * (PI.toFloat() / 180f)
        p.strokeWidth = 3.5f; p.color = Color.rgb(255, 75, 75)
        c.drawLine(cx, cy, cx + cos(angle) * (r - 12f), cy + sin(angle) * (r - 12f), p)

        p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 20f
        c.drawText("$kmh", cx, cy + 26f, p)
        p.textSize = 12f; p.color = Color.LTGRAY
        c.drawText("КМ/Ч", cx, cy + 40f, p)
    }
    fun drawPoliceFlashingOverlay(c: Canvas, p: Paint, w: Float, h: Float, phase: Float) {
        val pulse = sin(phase * 9f)
        p.style = Paint.Style.FILL
        if (pulse > 0f) {
            p.color = Color.argb((pulse * 55).toInt(), 255, 35, 45)
            c.drawRect(0f, 0f, w * 0.25f, h, p)
        } else {
            p.color = Color.argb((-pulse * 55).toInt(), 35, 105, 255)
            c.drawRect(w * 0.75f, 0f, w, h, p)
        }
    }
}
