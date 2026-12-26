package com.mops.zaceper

import android.graphics.*
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.*
import kotlin.random.Random

enum class TrainKind(
    val title: String,
    val kmh: Int,
    val speed: Float,
    val reward: Int,
    val weight: Int,
    val rarityTag: String,
    val bodyColor: Int,
    val stripeColor: Int,
    val roofColor: Int
) {
    ER2("ЭР2 РЕТРО", 85, 190f, 25, 28, "", Color.rgb(38, 118, 62), Color.rgb(245, 202, 42), Color.rgb(165, 175, 168)),
    EP2D("ЭП2Д", 110, 235f, 40, 26, "", Color.rgb(236, 240, 246), Color.rgb(214, 42, 48), Color.rgb(185, 192, 202)),
    RA3("РА-3 ОРЛАН", 120, 255f, 50, 16, "[РЕДКИЙ]", Color.rgb(235, 238, 244), Color.rgb(216, 38, 44), Color.rgb(125, 132, 142)),
    IVOLGA("ИВОЛГА", 125, 265f, 55, 15, "[РЕДКИЙ]", Color.rgb(244, 247, 252), Color.rgb(32, 142, 224), Color.rgb(52, 62, 78)),
    LASTOCHKA("ЛАСТОЧКА", 150, 310f, 75, 10, "[ОЧ. РЕДКИЙ]", Color.rgb(242, 244, 248), Color.rgb(218, 38, 46), Color.rgb(72, 78, 88)),
    SAPSAN("САПСАН", 250, 415f, 80, 5, "[ЛЕГЕНДАРНЫЙ]", Color.rgb(248, 250, 255), Color.rgb(202, 32, 40), Color.rgb(62, 68, 78));

    companion object {
        fun pickWeighted(): TrainKind {
            val all = values()
            val totalWeight = all.sumOf { it.weight }
            var roll = Random.nextInt(totalWeight)
            for (k in all) {
                if (roll < k.weight) return k
                roll -= k.weight
            }
            return ER2
        }
    }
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
    private const val SR = 22050

    private fun playAsync(durationMs: Int, generator: (i: Int, total: Int) -> Float) {
        Thread {
            try {
                val total = (SR * durationMs) / 1000
                val buf = ShortArray(total)
                for (i in 0 until total) {
                    val v = generator(i, total).coerceIn(-1f, 1f)
                    buf[i] = (v * 26000f).toInt().toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(buf.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(buf, 0, buf.size)
                track.play()
                Thread.sleep(durationMs.toLong() + 40L)
                track.release()
            } catch (_: Exception) {
            }
        }.start()
    }

    fun horn() {
        playAsync(420) { i, total ->
            val t = i.toFloat() / SR
            val env = sin(PI.toFloat() * i / total)
            val wave = sin(2.0 * PI * 185.0 * t).toFloat() * 0.55f +
                sin(2.0 * PI * 233.0 * t).toFloat() * 0.45f
            wave * env * 0.75f
        }
    }

    fun wheel() {
        playAsync(220) { i, total ->
            val p = i.toFloat() / total
            val hit1 = if (p < 0.25f) sin(PI.toFloat() * (p / 0.25f)) else 0f
            val hit2 = if (p in 0.45f..0.75f) sin(PI.toFloat() * ((p - 0.45f) / 0.30f)) else 0f
            val env = max(hit1, hit2)
            val t = i.toFloat() / SR
            val thump = sin(2.0 * PI * 78.0 * t).toFloat() * 0.7f + (Random.nextFloat() * 2f - 1f) * 0.3f
            thump * env * 0.65f
        }
    }

    fun wind(intensity: Float) {
        val vol = intensity.coerceIn(0.1f, 1f)
        playAsync(340) { i, total ->
            val env = sin(PI.toFloat() * i / total)
            val noise = Random.nextFloat() * 2f - 1f
            noise * env * 0.28f * vol
        }
    }

    fun birdChirp() {
        playAsync(320) { i, total ->
            val t = i.toFloat() / SR
            val p = i.toFloat() / total
            val env = sin(PI.toFloat() * ((p * 3f) % 1f)) * (1f - p * 0.3f)
            val freq = 2400.0 + sin(2.0 * PI * 18.0 * t) * 650.0 + p * 500.0
            sin(2.0 * PI * freq * t).toFloat() * env * 0.35f
        }
    }

    fun tbWhistle() {
        playAsync(360) { i, total ->
            val t = i.toFloat() / SR
            val p = i.toFloat() / total
            val env = if (p < 0.42f || p > 0.54f) 1f else 0.1f
            val trill = 2850.0 + sin(2.0 * PI * 32.0 * t) * 180.0
            sin(2.0 * PI * trill * t).toFloat() * env * 0.45f
        }
    }

    fun coin() {
        playAsync(180) { i, total ->
            val t = i.toFloat() / SR
            val p = i.toFloat() / total
            val freq = if (p < 0.45f) 987.0 else 1318.0
            val env = (1f - p).pow(1.4f)
            sin(2.0 * PI * freq * t).toFloat() * env * 0.55f
        }
    }

    fun grab() {
        playAsync(110) { i, total ->
            val t = i.toFloat() / SR
            val env = 1f - (i.toFloat() / total)
            sin(2.0 * PI * 140.0 * t).toFloat() * env * 0.6f
        }
    }

    fun hit() {
        playAsync(190) { i, total ->
            val t = i.toFloat() / SR
            val env = (1f - i.toFloat() / total).pow(1.8f)
            val punch = sin(2.0 * PI * (120.0 - 70.0 * i / total) * t).toFloat() * 0.7f +
                (Random.nextFloat() * 2f - 1f) * 0.4f
            punch * env * 0.8f
        }
    }

    fun siren() {
        playAsync(480) { i, total ->
            val t = i.toFloat() / SR
            val p = i.toFloat() / total
            val freq = 620.0 + sin(2.0 * PI * 3.5 * t) * 240.0
            val env = sin(PI.toFloat() * p)
            sin(2.0 * PI * freq * t).toFloat() * env * 0.55f
        }
    }

    fun policeWail(high: Boolean) {
        playAsync(320) { i, total ->
            val t = i.toFloat() / SR
            val p = i.toFloat() / total
            val freq = if (high) 740.0 + p * 160.0 else 660.0 - p * 150.0
            val env = sin(PI.toFloat() * p)
            sin(2.0 * PI * freq * t).toFloat() * env * 0.50f
        }
    }
}
object TrainRenderer {

    fun getGripSpots(kind: TrainKind, tx: Float, tLen: Float, tH: Float, railY: Float): List<GripSpot> {
        val roofY = railY - tH - 10f
        val midY = railY - tH * 0.50f
        return listOf(
            GripSpot("ХВОСТ / СЦЕПКА", tx + 22f, midY, 1.2f, 0.14f),
            GripSpot("ГАРМОШКА", tx + tLen * 0.48f, midY, 1.0f, 0.08f),
            GripSpot("КРЫША", tx + tLen * 0.56f, roofY, 1.5f, 0.22f),
            GripSpot("НОС КАБИНЫ", tx + tLen - 26f, midY, 1.7f, 0.28f),
            GripSpot("СТЕНКА ВАГОНА", tx + tLen * 0.74f, midY + 6f, 2.0f, 0.36f)
        )
    }

    fun drawSky(c: Canvas, p: Paint, timeOfDay: Float, w: Float, h: Float): Float {
        val dayAmount = sin(timeOfDay * PI.toFloat()).coerceIn(0f, 1f)
        val dark = (1f - dayAmount).coerceIn(0f, 1f)
        val sunsetFactor = (1f - abs(dayAmount - 0.35f) * 2.8f).coerceIn(0f, 1f)

        val topCol = blendColor(Color.rgb(10, 14, 32), Color.rgb(52, 134, 224), dayAmount)
        var botCol = blendColor(Color.rgb(24, 32, 58), Color.rgb(178, 218, 252), dayAmount)
        if (sunsetFactor > 0.05f) {
            botCol = blendColor(botCol, Color.rgb(245, 132, 72), sunsetFactor * 0.65f)
        }

        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, 0f, 0f, h * 0.78f, topCol, botCol, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null

        val sunX = w * (0.12f + timeOfDay * 0.76f)
        val sunY = h * (0.50f - dayAmount * 0.36f)
        if (dayAmount > 0.22f) {
            p.color = Color.argb((dayAmount * 70).toInt(), 255, 235, 130)
            c.drawCircle(sunX, sunY, 54f, p)
            p.color = Color.argb((dayAmount * 255).toInt(), 255, 240, 120)
            c.drawCircle(sunX, sunY, 32f, p)
        } else {
            p.color = Color.argb(((1f - dayAmount) * 240).toInt(), 240, 245, 255)
            c.drawCircle(w * 0.82f, h * 0.16f, 23f, p)
            p.color = topCol
            c.drawCircle(w * 0.82f - 8f, h * 0.16f - 4f, 19f, p)

            p.color = Color.argb(((1f - dayAmount) * 215).toInt(), 255, 255, 255)
            for (i in 0 until 32) {
                val sx = ((i * 211 + 37) % w.toInt()).toFloat()
                val sy = ((i * 97 + 23) % (h * 0.44f).toInt()).toFloat()
                c.drawCircle(sx, sy, if (i % 4 == 0) 2.6f else 1.5f, p)
            }
        }
        return dark
    }

    private fun blendColor(c1: Int, c2: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * k).toInt(),
            (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * k).toInt(),
            (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * k).toInt()
        )
    }
    fun drawTransitBackground(
        c: Canvas, p: Paint, w: Float, platY: Float, dark: Float,
        bgScroll: Float, prevIdx: Int, nextIdx: Int, prog: Float
    ) {
        p.style = Paint.Style.FILL
        p.color = blendColor(Color.rgb(66, 104, 82), Color.rgb(20, 32, 28), dark)
        val hillStep = 310f
        var hx = -((bgScroll * 0.16f) % hillStep) - hillStep
        while (hx < w + hillStep) {
            c.drawCircle(hx + 155f, platY + 30f, 180f, p)
            hx += hillStep
        }

        val isRiver = (prevIdx == 1 || nextIdx == 1)
        val isForest = (prevIdx == 4 || nextIdx == 4)
        val isCity = (prevIdx == 5 || nextIdx == 5)

        if (isRiver) {
            p.color = blendColor(Color.rgb(38, 114, 178), Color.rgb(16, 40, 72), dark)
            c.drawRect(0f, platY - 14f, w, platY + 22f, p)
            p.color = Color.argb(75, 185, 230, 255)
            var waveX = -((bgScroll * 0.4f) % 120f)
            while (waveX < w) {
                c.drawRect(waveX, platY - 4f, waveX + 45f, platY - 1f, p)
                waveX += 120f
            }

            p.style = Paint.Style.STROKE; p.strokeWidth = 6f
            p.color = blendColor(Color.rgb(115, 125, 138), Color.rgb(52, 58, 68), dark)
            var archX = -((bgScroll * 0.6f) % 260f) - 260f
            while (archX < w + 260f) {
                c.drawLine(archX, platY, archX + 40f, platY - 125f, p)
                c.drawLine(archX + 40f, platY - 125f, archX + 220f, platY - 125f, p)
                c.drawLine(archX + 220f, platY - 125f, archX + 260f, platY, p)
                c.drawLine(archX + 130f, platY - 125f, archX + 130f, platY, p)
                archX += 260f
            }
            p.style = Paint.Style.FILL
        } else if (isForest) {
            val treeStep = 85f
            var tx = -((bgScroll * 0.48f) % treeStep) - treeStep
            var idx = 0
            while (tx < w + treeStep) {
                val hOff = (idx % 3) * 14f
                p.color = blendColor(Color.rgb(82, 54, 34), Color.rgb(36, 24, 16), dark)
                c.drawRect(tx + 24f, platY - 62f - hOff, tx + 36f, platY, p)
                p.color = blendColor(Color.rgb(32, 108, 46), Color.rgb(14, 46, 20), dark)
                c.drawCircle(tx + 30f, platY - 82f - hOff, 36f, p)
                p.color = blendColor(Color.rgb(46, 134, 58), Color.rgb(20, 58, 26), dark)
                c.drawCircle(tx + 20f, platY - 76f - hOff, 24f, p)
                tx += treeStep
                idx++
            }
        } else {
            val bStep = 195f
            var bx = -((bgScroll * 0.40f) % bStep) - bStep
            var idx = 0
            while (bx < w + bStep) {
                val bh = if (isCity) 160f + (idx % 3) * 38f else 115f + (idx % 2) * 32f
                p.color = blendColor(Color.rgb(74, 84, 102), Color.rgb(28, 34, 44), dark)
                c.drawRect(bx + 10f, platY - bh, bx + 162f, platY, p)
                p.color = blendColor(Color.rgb(52, 60, 74), Color.rgb(20, 24, 32), dark)
                c.drawRect(bx + 6f, platY - bh - 6f, bx + 166f, platY - bh, p)

                if (!isCity && idx % 2 == 0) {
                    c.drawRect(bx + 125f, platY - bh - 55f, bx + 142f, platY - bh, p)
                }

                if (dark > 0.42f) {
                    p.color = Color.argb(200, 255, 222, 105)
                    var wy = platY - bh + 18f
                    while (wy < platY - 24f) {
                        c.drawRect(bx + 26f, wy, bx + 48f, wy + 15f, p)
                        c.drawRect(bx + 74f, wy, bx + 96f, wy + 15f, p)
                        c.drawRect(bx + 122f, wy, bx + 144f, wy + 15f, p)
                        wy += 28f
                    }
                }
                bx += bStep
                idx++
            }
        }

        p.color = blendColor(Color.rgb(62, 68, 78), Color.rgb(32, 36, 44), dark)
        var poleX = -((bgScroll * 0.85f) % 320f) - 320f
        while (poleX < w + 320f) {
            c.drawRect(poleX, platY - 178f, poleX + 8f, platY, p)
            c.drawRect(poleX, platY - 168f, poleX + 48f, platY - 163f, p)
            c.drawLine(poleX + 8f, platY - 148f, poleX + 34f, platY - 165f, p)
            poleX += 320f
        }
        p.strokeWidth = 2f
        c.drawLine(0f, platY - 163f, w, platY - 163f, p)
    }
    fun drawStation(c: Canvas, p: Paint, idx: Int, w: Float, platY: Float, dark: Float) {
        drawTransitBackground(c, p, w, platY, dark, idx * 420f, idx, idx, 0f)
        p.style = Paint.Style.FILL

        p.color = blendColor(Color.rgb(52, 60, 74), Color.rgb(24, 28, 36), dark)
        c.drawRect(130f, platY - 138f, 770f, platY - 124f, p)
        c.drawRect(205f, platY - 124f, 218f, platY, p)
        c.drawRect(685f, platY - 124f, 698f, platY, p)
        if (dark > 0.45f) {
            p.color = Color.argb(65, 255, 240, 175)
            c.drawRect(160f, platY - 124f, 740f, platY, p)
        }

        when (idx) {
            0 -> {
                p.color = blendColor(Color.rgb(188, 162, 122), Color.rgb(82, 68, 52), dark)
                c.drawRect(70f, platY - 195f, 470f, platY, p)
                val roof = Path().apply {
                    moveTo(55f, platY - 195f)
                    lineTo(270f, platY - 255f)
                    lineTo(485f, platY - 195f)
                    close()
                }
                p.color = blendColor(Color.rgb(138, 58, 48), Color.rgb(64, 28, 24), dark)
                c.drawPath(roof, p)

                p.color = Color.WHITE; c.drawCircle(270f, platY - 185f, 24f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.BLACK
                c.drawCircle(270f, platY - 185f, 24f, p)
                c.drawLine(270f, platY - 185f, 270f, platY - 202f, p)
                c.drawLine(270f, platY - 185f, 284f, platY - 185f, p)
                p.style = Paint.Style.FILL

                p.color = Color.rgb(36, 136, 90)
                c.drawRoundRect(w * 0.69f, platY - 118f, w * 0.91f, platY, 12f, 12f, p)
                p.color = Color.rgb(245, 200, 55)
                c.drawRect(w * 0.68f, platY - 126f, w * 0.92f, platY - 112f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 21f
                c.drawText("ЛАРЁК", w * 0.80f, platY - 76f, p)
            }
            1 -> {
                p.color = blendColor(Color.rgb(38, 114, 178), Color.rgb(16, 40, 72), dark)
                c.drawRect(-w, platY + 25f, w * 2f, platY + 120f, p)
            }
            2 -> {
                p.color = Color.rgb(198, 76, 48)
                c.drawRoundRect(w * 0.67f, platY - 140f, w * 0.92f, platY, 14f, 14f, p)
                p.color = Color.rgb(255, 222, 72); p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                c.drawText("ТЦ РЫНОК", w * 0.795f, platY - 94f, p)
            }
            3 -> {
                p.color = blendColor(Color.rgb(112, 68, 56), Color.rgb(52, 32, 26), dark)
                c.drawRect(430f, platY - 170f, 790f, platY, p)
                p.color = Color.rgb(38, 42, 48)
                c.drawRect(470f, platY - 105f, 575f, platY, p)
                c.drawRect(645f, platY - 105f, 750f, platY, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                c.drawText("ДЕПО №4", 610f, platY - 130f, p)
            }
            4 -> {
                p.color = blendColor(Color.rgb(30, 122, 44), Color.rgb(14, 52, 20), dark)
                c.drawCircle(235f, platY - 26f, 44f, p)
                c.drawCircle(305f, platY - 34f, 52f, p)
                c.drawCircle(380f, platY - 25f, 42f, p)
                p.color = Color.rgb(185, 250, 185); p.textAlign = Paint.Align.CENTER; p.textSize = 18f
                c.drawText("КУСТЫ (УКРЫТИЕ)", 305f, platY - 92f, p)
            }
            5 -> {
                p.color = Color.rgb(38, 126, 198)
                c.drawRoundRect(w * 0.71f, platY - 118f, w * 0.93f, platY, 12f, 12f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                c.drawText("ОСТАНОВКА №6", w * 0.82f, platY - 76f, p)
            }
        }
    }

    fun drawScheduleBoard(
        c: Canvas, p: Paint, x: Float, y: Float,
        kind: TrainKind, dir: Float, phase: String, stopTimer: Float, nextStation: String
    ) {
        p.style = Paint.Style.FILL; p.color = Color.rgb(18, 22, 32)
        c.drawRoundRect(x - 165f, y - 44f, x + 165f, y + 44f, 10f, 10f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.color = Color.rgb(85, 165, 245)
        c.drawRoundRect(x - 165f, y - 44f, x + 165f, y + 44f, 10f, 10f, p)

        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 15f
        p.color = Color.rgb(255, 215, 65)
        val arrow = if (dir > 0f) "->" else "<-"
        val tag = if (kind.rarityTag.isNotEmpty()) " ${kind.rarityTag}" else ""
        c.drawText("${kind.title}$tag $arrow $nextStation", x, y - 13f, p)

        p.color = Color.rgb(115, 235, 145); p.textSize = 15f
        val status = when (phase) {
            "STOPPED" -> "ОТПРАВЛЕНИЕ ЧЕРЕЗ ${max(0, stopTimer.toInt())}с"
            "ARRIVING" -> "ПРИБЫТИЕ НА ПЕРРОН"
            else -> "ОТПРАВЛЯЕТСЯ"
        }
        c.drawText(status, x, y + 19f, p)
    }
    fun drawTrain(
        c: Canvas, p: Paint, kind: TrainKind, tx: Float, tLen: Float, tH: Float,
        railY: Float, dark: Float, bgScroll: Float, wheelAngle: Float, dir: Float
    ) {
        val topY = railY - tH - 12f
        val botY = railY - 12f
        val carLen = tLen * 0.475f
        val gap = tLen * 0.05f

        val isDieselOrlan = (kind == TrainKind.RA3)
        val isAero = (kind == TrainKind.SAPSAN || kind == TrainKind.LASTOCHKA || isDieselOrlan)

        if (isDieselOrlan) {
            p.style = Paint.Style.FILL; p.color = Color.rgb(88, 94, 104)
            c.drawRoundRect(tx + tLen * 0.22f, topY - 12f, tx + tLen * 0.36f, topY, 4f, 4f, p)
            c.drawRoundRect(tx + tLen * 0.64f, topY - 12f, tx + tLen * 0.78f, topY, 4f, 4f, p)
        } else {
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(185, 195, 208)
            for (pxOff in floatArrayOf(0.28f, 0.72f)) {
                val px1 = tx + tLen * pxOff
                c.drawLine(px1, topY, px1 - 18f, topY - 22f, p)
                c.drawLine(px1 - 18f, topY - 22f, px1 + 14f, topY - 40f, p)
                c.drawLine(px1 - 10f, topY - 40f, px1 + 30f, topY - 40f, p)
            }
        }

        p.style = Paint.Style.FILL; p.color = Color.rgb(38, 42, 50)
        val gx0 = tx + carLen - 4f
        val gx1 = tx + carLen + gap + 4f
        c.drawRect(gx0, topY + 6f, gx1, botY - 4f, p)
        p.color = Color.rgb(65, 70, 80)
        var ribX = gx0 + 6f
        while (ribX < gx1 - 4f) {
            c.drawRect(ribX, topY + 8f, ribX + 3f, botY - 6f, p)
            ribX += 9f
        }

        for (car in 0..1) {
            val cx0 = if (car == 0) tx else tx + carLen + gap
            val cx1 = cx0 + carLen

            p.style = Paint.Style.FILL; p.color = kind.bodyColor
            val bodyPath = Path()
            if (isAero && car == 0) {
                bodyPath.moveTo(cx0, botY)
                bodyPath.quadTo(cx0 + 8f, topY + 18f, cx0 + 68f, topY)
                bodyPath.lineTo(cx1, topY)
                bodyPath.lineTo(cx1, botY)
                bodyPath.close()
            } else if (isAero && car == 1) {
                bodyPath.moveTo(cx0, topY)
                bodyPath.lineTo(cx1 - 68f, topY)
                bodyPath.quadTo(cx1 - 8f, topY + 18f, cx1, botY)
                bodyPath.lineTo(cx0, botY)
                bodyPath.close()
            } else {
                bodyPath.addRoundRect(RectF(cx0, topY, cx1, botY), 18f, 18f, Path.Direction.CW)
            }
            c.drawPath(bodyPath, p)

            p.color = kind.roofColor
            val roofLeft = if (isAero && car == 0) cx0 + 65f else cx0 + 12f
            val roofRight = if (isAero && car == 1) cx1 - 65f else cx1 - 12f
            c.drawRect(roofLeft, topY - 3f, roofRight, topY + 7f, p)

            if (isDieselOrlan) {
                p.color = Color.rgb(28, 32, 38)
                val bandL = if (car == 0) cx0 + 48f else cx0 + 6f
                val bandR = if (car == 1) cx1 - 48f else cx1 - 6f
                c.drawRect(bandL, topY + 13f, bandR, topY + 47f, p)
            }

            p.color = kind.stripeColor
            val stLeft = if (isAero && car == 0) cx0 + 14f else cx0 + 4f
            val stRight = if (isAero && car == 1) cx1 - 14f else cx1 - 4f
            c.drawRect(stLeft, topY + tH * 0.56f, stRight, topY + tH * 0.72f, p)

            var wx = cx0 + 54f
            var winIdx = 0
            while (wx < cx1 - 74f) {
                if (winIdx == 2 || winIdx == 6) {
                    p.color = if (isDieselOrlan) Color.rgb(212, 38, 44) else Color.rgb(165, 175, 188)
                    c.drawRoundRect(wx, topY + 12f, wx + 36f, botY - 4f, 5f, 5f, p)
                    p.color = if (dark > 0.45f) Color.rgb(255, 228, 125) else Color.rgb(36, 56, 80)
                    c.drawRect(wx + 6f, topY + 18f, wx + 30f, topY + 44f, p)
                } else {
                    p.color = if (dark > 0.45f) Color.rgb(255, 228, 125) else Color.rgb(36, 56, 80)
                    c.drawRoundRect(wx, topY + 16f, wx + 36f, topY + 44f, 6f, 6f, p)
                }
                wx += 48f
                winIdx++
            }
        }

        val noseX = if (dir > 0f) tx + tLen - 28f else tx + 28f
        p.color = Color.rgb(20, 28, 42)
        if (isAero) {
            val cabPath = Path().apply {
                moveTo(noseX - dir * 18f, topY + 14f)
                lineTo(noseX + dir * 16f, topY + 36f)
                lineTo(noseX - dir * 18f, topY + 36f)
                close()
            }
            c.drawPath(cabPath, p)
        } else {
            c.drawRoundRect(noseX - 14f, topY + 14f, noseX + 14f, topY + 38f, 6f, 6f, p)
        }

        p.color = Color.rgb(255, 248, 175)
        c.drawCircle(noseX + dir * 8f, botY - 16f, 7f, p)
        if (dark > 0.35f) {
            p.color = Color.argb(65, 255, 245, 150)
            val beam = Path().apply {
                moveTo(noseX + dir * 8f, botY - 16f)
                lineTo(noseX + dir * 240f, botY - 62f)
                lineTo(noseX + dir * 240f, botY + 20f)
                close()
            }
            c.drawPath(beam, p)
        }

        val wheelOffsets = floatArrayOf(0.08f, 0.16f, 0.34f, 0.42f, 0.58f, 0.66f, 0.84f, 0.92f)
        for (off in wheelOffsets) {
            val wx = tx + tLen * off
            p.style = Paint.Style.FILL; p.color = Color.rgb(30, 32, 38)
            c.drawCircle(wx, railY - 8f, 11f, p)
            p.strokeWidth = 2f; p.color = Color.LTGRAY
            c.drawLine(
                wx + cos(wheelAngle) * 8f, railY - 8f + sin(wheelAngle) * 8f,
                wx - cos(wheelAngle) * 8f, railY - 8f - sin(wheelAngle) * 8f, p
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

        if (hasSneakers) {
            p.color = Color.rgb(38, 158, 245)
            c.drawRoundRect(-15f, -12f, -2f, -2f, 5f, 5f, p)
            c.drawRoundRect(2f, -12f, 15f, -2f, 5f, 5f, p)
            p.color = Color.WHITE
            c.drawRect(-15f, -4f, -2f, 0f, p)
            c.drawRect(2f, -4f, 15f, 0f, p)
        } else {
            p.color = Color.rgb(185, 148, 105)
            c.drawRoundRect(-14f, -10f, -2f, 0f, 4f, 4f, p)
            c.drawRoundRect(2f, -10f, 14f, 0f, 4f, 4f, p)
        }

        p.color = Color.rgb(218, 182, 134)
        c.drawRoundRect(-15f, -42f, 15f, -8f, 11f, 11f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 4f
        c.drawCircle(-facing * 17f, -24f, 5f, p)
        p.style = Paint.Style.FILL

        if (hasVest) {
            p.color = Color.rgb(44, 58, 78)
            c.drawRoundRect(-16f, -40f, 16f, -15f, 6f, 6f, p)
            p.color = Color.rgb(75, 95, 120)
            c.drawRect(-12f, -34f, 12f, -28f, p)
        }

        p.color = Color.rgb(225, 42, 50)
        c.drawRect(-15f, -45f, 15f, -38f, p)
        val waveY = sin(scarfWave * 6f) * 5f
        val tail = Path().apply {
            moveTo(-facing * 12f, -42f)
            lineTo(-facing * (36f + if (onTrain) 14f else 0f), -36f + waveY)
            lineTo(-facing * (32f + if (onTrain) 14f else 0f), -27f + waveY)
            close()
        }
        c.drawPath(tail, p)

        p.color = Color.rgb(218, 182, 134)
        c.drawCircle(0f, -56f, 16.5f, p)
        p.color = Color.rgb(44, 36, 32)
        c.drawCircle(facing * 6f, -53f, 8.5f, p)
        val earL = Path().apply { moveTo(-15f, -64f); lineTo(-21f, -52f); lineTo(-10f, -56f); close() }
        val earR = Path().apply { moveTo(15f, -64f); lineTo(21f, -52f); lineTo(10f, -56f); close() }
        c.drawPath(earL, p)
        c.drawPath(earR, p)
        p.color = Color.WHITE; c.drawCircle(facing * 7f, -59f, 4f, p)
        p.color = Color.BLACK; c.drawCircle(facing * 8f, -59f, 2.2f, p)
        p.color = Color.WHITE; c.drawCircle(facing * 8.6f, -60f, 0.9f, p)

        if (hasCamera) {
            p.color = Color.rgb(32, 36, 44)
            c.drawRoundRect(-6f, -77f, 8f, -69f, 3f, 3f, p)
            p.color = Color.RED
            c.drawCircle(6f, -73f, 2.2f, p)
        }

        if (hasGloves) {
            p.color = Color.rgb(235, 145, 35)
            c.drawCircle(facing * 15f, -26f, 5.5f, p)
        }
        if (hasBat) {
            p.color = Color.rgb(178, 124, 68)
            c.save()
            c.translate(facing * 16f, -26f)
            c.rotate(facing * -28f)
            c.drawRoundRect(-3.5f, -34f, 4.5f, 4f, 3f, 3f, p)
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
            g.isPolice -> Color.rgb(28, 64, 145)
            else -> Color.rgb(42, 106, 60)
        }

        p.color = Color.rgb(26, 30, 38)
        c.drawRect(-12f, -28f, -2f, 0f, p)
        c.drawRect(2f, -28f, 12f, 0f, p)
        p.color = uniformCol
        c.drawRoundRect(-16f, -66f, 16f, -26f, 8f, 8f, p)
        p.color = Color.rgb(255, 210, 65)
        c.drawRect(-15f, -64f, -8f, -60f, p)
        c.drawRect(8f, -64f, 15f, -60f, p)

        p.color = Color.rgb(235, 198, 168)
        c.drawCircle(0f, -80f, 13f, p)
        p.color = uniformCol
        c.drawRect(-16f, -95f, 16f, -87f, p)
        if (g.isPolice) {
            p.color = Color.RED
            c.drawRect(-16f, -89f, 16f, -87f, p)
        }
        p.color = Color.rgb(255, 215, 65)
        c.drawCircle(g.dir * 4f, -91f, 2.5f, p)

        if (!isStunned && alertLevel > 0.1f) {
            p.color = Color.argb((alertLevel * 55).toInt(), 255, 240, 140)
            val cone = Path().apply {
                moveTo(g.dir * 12f, -54f)
                lineTo(g.dir * 165f, -88f)
                lineTo(g.dir * 165f, -14f)
                close()
            }
            c.drawPath(cone, p)
        }

        if (isStunned) {
            p.color = Color.YELLOW; p.textAlign = Paint.Align.CENTER; p.textSize = 18f
            c.drawText("★ ОГЛУШЁН ★", 0f, -106f, p)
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
            p.color = Color.argb(215, 20, 24, 36)
            c.drawRoundRect(-68f, -124f, 68f, -92f, 10f, 10f, p)
            p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 15f
            val txt = if (cit.actionType == "PHONE") "СНИМАЮ!" else "АЛЛО, ТБ!"
            c.drawText(txt, 0f, -103f, p)
        }
        c.restore()
    }
    fun drawCityBus(c: Canvas, p: Paint, bx: Float, platY: Float, wheelAngle: Float, goingRight: Boolean) {
        val topY = platY - 118f
        val botY = platY - 14f
        val len = 350f

        p.style = Paint.Style.FILL
        p.color = Color.rgb(38, 144, 218)
        c.drawRoundRect(bx, topY, bx + len, botY, 18f, 18f, p)
        p.color = Color.WHITE
        c.drawRect(bx + 8f, topY + 48f, bx + len - 8f, topY + 62f, p)

        p.color = Color.rgb(32, 52, 76)
        var wx = bx + 26f
        while (wx < bx + len - 58f) {
            c.drawRoundRect(wx, topY + 14f, wx + 44f, topY + 42f, 6f, 6f, p)
            wx += 56f
        }

        p.color = Color.rgb(18, 22, 30)
        val signX = if (goingRight) bx + len - 88f else bx + 16f
        c.drawRect(signX, topY + 14f, signX + 72f, topY + 38f, p)
        p.color = Color.rgb(255, 215, 65); p.textAlign = Paint.Align.CENTER; p.textSize = 16f
        c.drawText("АВТОБУС", signX + 36f, topY + 31f, p)

        for (wxPos in floatArrayOf(bx + 70f, bx + len - 70f)) {
            p.color = Color.rgb(26, 28, 34)
            c.drawCircle(wxPos, platY - 12f, 18f, p)
            p.color = Color.LTGRAY
            c.drawCircle(wxPos, platY - 12f, 8f, p)
            p.strokeWidth = 2f
            c.drawLine(wxPos + cos(wheelAngle) * 14f, platY - 12f + sin(wheelAngle) * 14f, wxPos - cos(wheelAngle) * 14f, platY - 12f - sin(wheelAngle) * 14f, p)
        }
    }

    fun drawCityMallScene(c: Canvas, p: Paint, w: Float, platY: Float, dark: Float) {
        drawTransitBackground(c, p, w, platY, dark, 120f, 5, 5, 0f)
        p.style = Paint.Style.FILL
        p.color = blendColor(Color.rgb(50, 60, 76), Color.rgb(24, 30, 40), dark)
        c.drawRect(w - 295f, platY - 112f, w - 65f, platY - 100f, p)
        c.drawRect(w - 275f, platY - 100f, w - 265f, platY, p)
        c.drawRect(w - 95f, platY - 100f, w - 85f, platY, p)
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
