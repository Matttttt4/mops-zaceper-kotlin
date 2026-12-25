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

class GameView(context: Context) : View(context) {
    private val prefs = context.getSharedPreferences("mops_zaceper_save", Context.MODE_PRIVATE)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastNs = System.nanoTime()

    private var vw = 1280f
    private var vh = 680f
    private var scaleFactor = 1f

    private var state = "MENU"
    private var timeOfDay = 0.48f
    private var stationIdx = 0
    private val stationNames = arrayOf(
        "1. ЦЕНТРАЛЬНЫЙ ВОКЗАЛ",
        "2. РЕЧНОЙ МОСТ",
        "3. ТЦ РЫНОК",
        "4. ПРОМЗОНА / ДЕПО",
        "5. ЛЕСНАЯ",
        "6. ГОРОДСКАЯ"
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
    private var sirenPhase = 0f
    private var sirenTick = 0f

    private var px = 220f
    private var py = 0f
    private var vx = 0f
    private var vy = 0f
    private var facing = 1f
    private var onGround = true
    private var gripped: GripSpot? = null
    private var gripOffX = 0f
    private var gripOffY = 0f

    private var coins = prefs.getInt("coins", 120)
    private var wanted = 0
    private var wantedCooldown = 0f
    private var policeAlert = false
    private var policeStationsLeft = 0
    private var cityStarLock = false

    private var hasGloves = prefs.getBoolean("hasGloves", false)
    private var hasSneakers = prefs.getBoolean("hasSneakers", false)
    private var hasBat = prefs.getBoolean("hasBat", false)
    private var hasCamera = prefs.getBoolean("hasCamera", false)
    private var coffeeCount = prefs.getInt("coffeeCount", 1)
    private var sandwichTimer = 0f
    private var cameraTick = 0f

    private fun saveProgress() {
        prefs.edit()
            .putInt("coins", coins)
            .putBoolean("hasGloves", hasGloves)
            .putBoolean("hasSneakers", hasSneakers)
            .putBoolean("hasBat", hasBat)
            .putBoolean("hasCamera", hasCamera)
            .putInt("coffeeCount", coffeeCount)
            .apply()
    }
    private var stamina = 1.0f
    private var isSprinting = false
    private var sprintExhausted = false

    private var grabbed = false
    private var escapeProg = 0f
    private var grabTimer = 0f
    private var escapeInvuln = 0f
    private var bushTimer = 0f
    private var scarfWave = 0f

    private var trainKind = TrainKind.SAPSAN
    private var trainDir = 1f
    private var trainX = -1050f
    private var trainLen = 960f
    private var trainH = 90f
    private var stopTimer = 0f
    private var emergencyStopped = false
    private var travelProg = 0f

    private var guards = mutableListOf(Guard(840f, -1f))
    private var citizens = mutableListOf<Citizen>()
    private var tbCalledByCitizen = false

    private var joyActive = false
    private var joyPointerId = -1
    private var joyValX = 0f
    private var joyStickX = 115f
    private var joyStickY = 0f
    private var taps = mutableListOf<PointF>()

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
                    val pidx = event.findPointerIndex(joyPointerId)
                    if (pidx >= 0) {
                        val dx = event.getX(pidx) / scaleFactor - joyCx
                        val dy = event.getY(pidx) / scaleFactor - joyCy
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

        timeOfDay = (timeOfDay + dt * 0.014f) % 1f
        val dark = TrainRenderer.drawSky(canvas, p, timeOfDay, w, h)
        if (bannerTimer > 0f) bannerTimer -= dt
        if (wantedCooldown > 0f) wantedCooldown -= dt
        if (escapeInvuln > 0f) escapeInvuln -= dt
        if (sandwichTimer > 0f) sandwichTimer -= dt

        if (!hasBat || wanted == 0 || policeStationsLeft <= 0) {
            policeAlert = false
            policeStationsLeft = 0
        }
        if (wanted == 0) cityStarLock = false

        val hasPoliceHere = guards.any { it.isPolice }
        if (policeAlert && hasBat && hasPoliceHere && state == "PLAYING" && trainPhase != "TRANSIT" && stationIdx != 4) {
            sirenPhase += dt
            sirenTick += dt
            if (sirenTick >= 0.42f) {
                sirenTick = 0f
                SoundFX.policeWail(sin(sirenPhase * 7f) > 0f)
            }
            TrainRenderer.drawPoliceFlashingOverlay(canvas, p, w, h, sirenPhase)
        } else {
            sirenPhase = 0f
            sirenTick = 0f
        }

        when (state) {
            "MENU" -> {
                TrainRenderer.drawStation(canvas, p, 0, w, platY, dark)
                p.style = Paint.Style.FILL
                p.color = Color.rgb(60, 72, 82); canvas.drawRect(0f, platY, w, h, p)
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY, w, railY + 6f, p)

                trainX = 460f + dt
                wheelAngle += 18f * dt
                if (trainX > w + 150f) trainX = -trainLen - 150f
                TrainRenderer.drawTrain(canvas, p, trainKind, trainX, trainLen, trainH, railY, dark, bgScroll, wheelAngle, 1f)

                val ng = Guard(w * 0.48f + sin(now / 1e9f) * 90f, if (cos(now / 1e9f) >= 0f) 1f else -1f)
                TrainRenderer.drawGuard(canvas, p, ng, platY, dark, 0f)

                p.style = Paint.Style.FILL; p.color = Color.argb(185, 16, 20, 34)
                canvas.drawRoundRect(w * 0.5f - 290f, 22f, w * 0.5f + 290f, 102f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(255, 215, 65); p.strokeWidth = 4f
                canvas.drawRoundRect(w * 0.5f - 290f, 22f, w * 0.5f + 290f, 102f, 18f, 18f, p)

                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 54f
                p.color = Color.rgb(255, 215, 65)
                canvas.drawText("МОПС ЗАЦЕПЕР", w * 0.5f, 80f, p)

                val btnL = 46f; val btnR = 380f; val btnCx = (btnL + btnR) * 0.5f
                val b1T = h * 0.34f; val b1B = b1T + 70f
                val b2T = b1T + 86f; val b2B = b2T + 70f

                p.textSize = 32f
                p.style = Paint.Style.FILL; p.color = Color.rgb(42, 182, 84)
                canvas.drawRoundRect(btnL, b1T, btnR, b1B, 16f, 16f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(btnL, b1T, btnR, b1B, 16f, 16f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                canvas.drawText("ИГРАТЬ", btnCx, b1T + 46f, p)

                p.style = Paint.Style.FILL; p.color = Color.rgb(198, 52, 56)
                canvas.drawRoundRect(btnL, b2T, btnR, b2B, 16f, 16f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(btnL, b2T, btnR, b2B, 16f, 16f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE
                canvas.drawText("ВЫЙТИ", btnCx, b2T + 46f, p)

                if (hitRect(btnL, b1T, btnR, b1B)) {
                    SoundFX.horn()
                    px = 220f; py = platY; gripped = null; trainX = -trainLen - 120f; trainPhase = "ARRIVING"
                    state = "PLAYING"
                }
                if (hitRect(btnL, b2T, btnR, b2B)) {
                    (context as? Activity)?.finish()
                }
            }
            "PLAYING" -> {
                val onStation = (trainPhase != "TRANSIT")
                val totalSt = stationNames.size
                val nextSt = if (trainDir > 0f) (stationIdx + 1) % totalSt else (stationIdx + totalSt - 1) % totalSt
                p.style = Paint.Style.FILL
                if (onStation) {
                    TrainRenderer.drawStation(canvas, p, stationIdx, w, platY, dark)
                    TrainRenderer.drawScheduleBoard(canvas, p, w * 0.42f, platY - 112f, trainKind, trainDir, trainPhase, stopTimer, stationNames[nextSt])
                    p.style = Paint.Style.FILL; p.color = Color.rgb(72, 76, 86); canvas.drawRect(0f, platY, w, h, p)
                } else {
                    val (bgTop, bgBot) = when {
                        stationIdx == 1 || nextSt == 1 -> Color.rgb(34, 112, 182) to Color.rgb(24, 78, 142)
                        stationIdx == 5 || nextSt == 5 -> Color.rgb(78, 84, 96) to Color.rgb(52, 56, 66)
                        else -> Color.rgb(64, 118, 68) to Color.rgb(44, 82, 48)
                    }
                    p.color = bgTop; canvas.drawRect(0f, platY + 18f, w, platY + 42f, p)
                    p.color = bgBot; canvas.drawRect(0f, platY + 42f, w, h, p)
                }

                p.style = Paint.Style.FILL
                p.color = Color.rgb(42, 46, 56); canvas.drawRect(0f, railY, w, railY + 14f, p)
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY - 2f, w, railY + 3f, p)

                if (onStation && stationIdx == 3 && depotCoinActive) {
                    p.color = Color.rgb(255, 215, 0); canvas.drawCircle(520f, platY - 18f, 14f, p)
                    if (abs(px - 520f) < 40f) {
                        SoundFX.coin()
                        coins += 20; depotCoinActive = false; saveProgress()
                        bannerText = "+20 МОНЕТ В ДЕПО!"; bannerTimer = 2f
                    }
                }

                val centerTrainX = w * 0.5f - trainLen * 0.5f
                when (trainPhase) {
                    "ARRIVING" -> {
                        val spd = (abs(centerTrainX - trainX) * 1.1f).coerceIn(90f, trainKind.speed * 0.75f)
                        currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX >= centerTrainX) || (trainDir < 0f && trainX <= centerTrainX)) {
                            trainX = centerTrainX; trainPhase = "STOPPED"; currentSpeedKmh = 0; stopTimer = if (stationIdx == 0) 9f else 7f
                        }
                    }
                    "STOPPED" -> {
                        currentSpeedKmh = 0; stopTimer -= dt
                        if (stopTimer <= 0f) { SoundFX.horn(); trainPhase = "DEPARTING"; bannerText = "ОСТОРОЖНО, ДВЕРИ ЗАКРЫВАЮТСЯ!"; bannerTimer = 2f }
                    }
                    "DEPARTING" -> {
                        val spd = (80f + abs(trainX - centerTrainX) * 0.55f).coerceAtMost(trainKind.speed * 0.85f)
                        currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX > w + 120f) || (trainDir < 0f && trainX < -trainLen - 120f)) {
                            if (gripped != null) { trainPhase = "TRANSIT"; travelProg = 0f; cameraTick = 0f }
                            else {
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
                        val distMult = if (stationIdx >= 4 || nextSt >= 4) 0.58f else 1.0f
                        travelProg += spd * dt * 0.16f * distMult
                        bgScroll += trainDir * spd * 1.4f * dt
                        scarfWave += dt * (spd / 120f)
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if (spd > 0f && (travelProg * 10f).toInt() % 6 == 0 && Random.nextFloat() < 0.22f) SoundFX.wheel()

                        if (hasCamera && gripped != null && spd > 0f) {
                            cameraTick += dt
                            if (cameraTick >= 5.0f) {
                                cameraTick -= 5.0f
                                coins += 1
                                saveProgress()
                                SoundFX.coin()
                            }
                        }

                        if (wanted >= 4 && !policeAlert && !emergencyStopped && travelProg > 35f) {
                            SoundFX.siren(); emergencyStopped = true
                            bannerText = "4 ЗВЕЗДЫ! ЭКСТРЕННАЯ ОСТАНОВКА ПОЕЗДА!"
                            bannerTimer = 3.5f
                            guards = mutableListOf(
                                Guard(w * 0.15f, 1f, isPolice = false),
                                Guard(w * 0.85f, -1f, isPolice = false)
                            )
                        }

                        gripped?.let { spot ->
                            if (!emergencyStopped) {
                                var risk = spot.risk * (spd / 300f)
                                if (stationIdx == 1) risk *= 1.35f
                                if (hasGloves) risk *= 0.40f
                                if (Random.nextFloat() < risk * dt) {
                                    gripped = null; trainPhase = "STOPPED"; emergencyStopped = false
                                    px = w * 0.4f; py = platY; bannerText = "ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 2.5f
                                }
                            }
                        }

                        if (travelProg >= 100f) {
                            SoundFX.horn(); travelProg = 0f; stationIdx = nextSt; depotCoinActive = true; tbCalledByCitizen = false
                            val polOnStation = (policeAlert && hasBat && policeStationsLeft > 0 && stationIdx != 4)
                            if (polOnStation) {
                                policeStationsLeft--
                                if (policeStationsLeft <= 0) policeAlert = false
                            }
                            val gCount = if (polOnStation) 2 else when (stationIdx) { 2, 3, 4 -> 2; 0, 5 -> 1; else -> 1 + wanted / 2 }
                            guards = MutableList(gCount) { i ->
                                Guard(420f + i * 190f, if (i % 2 == 0) -1f else 1f, isPolice = polOnStation)
                            }
                            citizens = if (stationIdx == 5) {
                                mutableListOf(
                                    Citizen(310f, 1f, Color.rgb(225, 95, 115)),
                                    Citizen(680f, -1f, Color.rgb(75, 175, 225)),
                                    Citizen(960f, -1f, Color.rgb(115, 205, 110))
                                )
                            } else {
                                mutableListOf()
                            }
                            gripped?.let { spot ->
                                SoundFX.coin()
                                val earned = (trainKind.reward * spot.mult * (if (stationIdx == 2) 1.5f else 1f)).toInt()
                                coins += earned
                                saveProgress()
                                bannerText = if (polOnStation) {
                                    "НАРЯД ПОЛИЦИИ ЖДЕТ НА ${stationNames[stationIdx]}! +$earned МОНЕТ"
                                } else {
                                    "ПРИБЫЛИ НА ${stationNames[stationIdx]}! +$earned МОНЕТ"
                                }
                                bannerTimer = 3.2f
                            }
                            trainX = if (trainDir > 0f) -trainLen * 0.45f else w - trainLen * 0.55f
                            trainPhase = "ARRIVING"
                        }
                    }
                }
                TrainRenderer.drawTrain(canvas, p, trainKind, trainX, trainLen, trainH, railY, dark, bgScroll, wheelAngle, trainDir)

                if (onStation && stationIdx == 5) {
                    for (c in citizens) {
                        TrainRenderer.drawCitizen(canvas, p, c, platY)
                        if (c.reactTimer > 0f) c.reactTimer -= dt
                        if (!c.reacted) {
                            c.x += c.dir * 42f * dt
                            if (c.x < 140f || c.x > w - 140f) c.dir *= -1f
                            if (gripped != null && abs(c.x - px) < 165f) {
                                c.reacted = true
                                c.dir = sign(px - c.x).let { if (it == 0f) 1f else it }
                                if (Random.nextFloat() < 0.65f) {
                                    c.actionType = "PHONE"
                                    c.reactTimer = 3.5f
                                    if (Random.nextFloat() < 0.78f) {
                                        wanted = min(4, wanted + 1)
                                        cityStarLock = true
                                        SoundFX.siren()
                                        bannerText = "ЛЮДИ ВЫЛОЖИЛИ В СЕТЬ! +1 ЗВЕЗДА (СКРЫТЬСЯ НА ЛЕСНОЙ)!"
                                        bannerTimer = 3.4f
                                    } else {
                                        bannerText = "ЛЮДИ СНЯЛИ НА ТЕЛЕФОН, НО ОБОШЛОСЬ БЕЗ РОЗЫСКА!"
                                        bannerTimer = 2.6f
                                    }
                                } else {
                                    c.actionType = "CALL_TB"
                                    c.reactTimer = 3.5f
                                    if (!tbCalledByCitizen) {
                                        tbCalledByCitizen = true
                                        SoundFX.siren()
                                        guards.add(Guard(if (px > w * 0.5f) 50f else w - 50f, if (px > w * 0.5f) 1f else -1f, isPolice = false))
                                        bannerText = "ПРОХОЖИЙ ВЫЗВАЛ ТБ! НЕ СПРЫГИВАЙ НА ПЕРРОН!"
                                        bannerTimer = 3.2f
                                    }
                                }
                            }
                        }
                    }
                }

                p.style = Paint.Style.FILL
                p.color = Color.argb(55, 255, 255, 255); canvas.drawCircle(joyCx, joyCy, joyR, p)
                p.color = Color.argb(175, 255, 255, 255); canvas.drawCircle(joyStickX, joyStickY, 30f, p)
                val jumpL = w - 120f; val jumpT = h - 135f
                val gripL = w - 248f; val gripT = h - 125f
                val runL = w - 378f; val runT = h - 125f
                val cofL = w - 498f; val cofT = h - 125f
                val batL = w - 618f; val batT = h - 125f

                p.style = Paint.Style.FILL; p.color = Color.argb(85, 45, 165, 235)
                canvas.drawCircle(jumpL + 46f, jumpT + 44f, 44f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(65, 185, 255)
                canvas.drawCircle(jumpL + 46f, jumpT + 44f, 44f, p)
                val arr = Path().apply { moveTo(jumpL + 46f, jumpT + 22f); lineTo(jumpL + 26f, jumpT + 50f); lineTo(jumpL + 66f, jumpT + 50f); close() }
                canvas.drawPath(arr, p)

                val canShop = onStation && (
                    (stationIdx == 0 && px in w * 0.68f..w * 0.92f) ||
                    (stationIdx == 2 && px in w * 0.66f..w * 0.92f)
                )
                val gLabel = when { canShop -> if (stationIdx == 2) "ТЦ" else "ЛАРЕК"; gripped != null -> "СЛЕЗТЬ"; else -> "ЗАЦЕП" }
                p.style = Paint.Style.FILL; p.color = Color.argb(85, 235, 165, 42)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(245, 180, 50)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                canvas.drawText(gLabel, gripL + 56f, gripT + 48f, p)

                if (gripped != null) {
                    val altLabel = if (gripped == GripSpot.ROOF) "ГАРМОШКА" else "КРЫША"
                    p.style = Paint.Style.FILL; p.color = Color.argb(85, 58, 130, 215)
                    canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(80, 155, 240)
                    canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 18f
                    canvas.drawText(altLabel, runL + 59f, runT + 48f, p)
                } else {
                    val runCol = when {
                        sprintExhausted -> Color.rgb(140, 145, 155)
                        isSprinting -> Color.rgb(255, 175, 45)
                        else -> Color.rgb(55, 215, 115)
                    }
                    p.style = Paint.Style.FILL; p.color = Color.argb(85, Color.red(runCol), Color.green(runCol), Color.blue(runCol))
                    canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = runCol
                    canvas.drawRoundRect(runL, runT, runL + 118f, runT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 21f
                    canvas.drawText(if (sprintExhausted) "УСТАЛ" else "БЕГ", runL + 59f, runT + 42f, p)
                    p.color = Color.argb(120, 0, 0, 0); canvas.drawRect(runL + 12f, runT + 50f, runL + 106f, runT + 60f, p)
                    p.color = if (sprintExhausted) Color.rgb(255, 95, 95) else Color.rgb(255, 235, 90)
                    canvas.drawRect(runL + 12f, runT + 50f, runL + 12f + 94f * stamina, runT + 60f, p)
                }

                if (coffeeCount > 0) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(85, 145, 92, 56)
                    canvas.drawRoundRect(cofL, cofT, cofL + 108f, cofT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(185, 120, 75)
                    canvas.drawRoundRect(cofL, cofT, cofL + 108f, cofT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 19f
                    canvas.drawText("КОФЕ ($coffeeCount)", cofL + 54f, cofT + 48f, p)
                    if (hitRect(cofL, cofT, cofL + 108f, cofT + 80f)) {
                        SoundFX.coin(); coffeeCount--; stamina = 1f; sprintExhausted = false; saveProgress()
                        bannerText = "КОФЕ ВЫПИТО! ДЫХАНИЕ ВОССТАНОВЛЕНО!"; bannerTimer = 2f
                    }
                }

                if (hasBat) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(85, 215, 65, 65)
                    canvas.drawRoundRect(batL, batT, batL + 108f, batT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(235, 75, 75)
                    canvas.drawRoundRect(batL, batT, batL + 108f, batT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 21f
                    canvas.drawText("БИТА", batL + 54f, batT + 48f, p)
                }
                if (gripped == null && hitRect(runL, runT, runL + 118f, runT + 80f) && !sprintExhausted) isSprinting = true
                if (isSprinting && abs(joyValX) > 0.1f && gripped == null) {
                    stamina -= dt / 5.0f
                    if (stamina <= 0f) { stamina = 0f; isSprinting = false; sprintExhausted = true; bannerText = "МОПС ВЫДОХСЯ!"; bannerTimer = 1.8f }
                } else {
                    val recRate = if (sandwichTimer > 0f) 2.0f else 4.0f
                    stamina = (stamina + dt / recRate).coerceAtMost(1f)
                    if (sprintExhausted && stamina >= 1f) sprintExhausted = false
                }

                if (!grabbed) {
                    val baseSpd = if (hasSneakers) 280f else 220f
                    val rSpd = if (isSprinting && !sprintExhausted) baseSpd * 1.55f else baseSpd
                    if (gripped != null) {
                        isSprinting = false; px = trainX + gripOffX; py = railY + gripOffY; facing = trainDir
                        if (hitRect(runL, runT, runL + 118f, runT + 80f)) {
                            SoundFX.jump()
                            if (gripped == GripSpot.ROOF) { gripped = GripSpot.ACCORDION; gripOffX = trainLen * 0.33f; gripOffY = -18f }
                            else { gripped = GripSpot.ROOF; gripOffY = -trainH - 18f }
                            bannerText = "ТОЧКА: ${gripped?.label}"; bannerTimer = 1.5f
                        }
                        if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f) || hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 92f)) {
                            SoundFX.jump(); gripped = null; vy = -340f
                            if (trainPhase == "TRANSIT") { trainPhase = "STOPPED"; emergencyStopped = false; py = platY }
                        }
                    } else {
                        vx = joyValX * rSpd
                        if (abs(joyValX) > 0.1f) { facing = sign(joyValX); scarfWave += dt * (if (isSprinting) 2.4f else 1.2f) }
                        if (hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 92f) && onGround) { SoundFX.jump(); vy = -490f; onGround = false }
                        vy += 980f * dt; px = (px + vx * dt).coerceIn(30f, w - 30f); py += vy * dt

                        if (!onGround && vy > 0f && (onStation || emergencyStopped)) {
                            for (g in guards) {
                                if (g.stun <= 0f && abs(g.x - px) < 38f && py in (platY - 115f)..(platY - 25f)) {
                                    SoundFX.jump()
                                    vy = -420f
                                    g.stun = 2.0f
                                    escapeInvuln = 0.7f
                                    break
                                }
                            }
                        }

                        if (py >= platY) { py = platY; vy = 0f; onGround = true }

                        if (onStation && stationIdx == 4 && px > w * 0.8f && wanted < 5) {
                            bushTimer += dt
                            if (bushTimer > 3.5f) {
                                wanted = 0; policeAlert = false; policeStationsLeft = 0; cityStarLock = false; bushTimer = 0f
                                bannerText = "РОЗЫСК СБРОШЕН В КУСТАХ НА ЛЕСНОЙ!"; bannerTimer = 2.5f
                            }
                        } else bushTimer = 0f

                        if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f)) {
                            if (canShop) state = "SHOP"
                            else if (px in (trainX - 75f)..(trainX + trainLen + 75f)) {
                                SoundFX.coin()
                                val rel = px - trainX
                                val carW = (trainLen - 56f) / 3f
                                val inAcc = abs(rel - (carW + 14f)) < 30f || abs(rel - (carW * 2f + 42f)) < 30f
                                val spot = when {
                                    py < platY - 45f -> GripSpot.ROOF
                                    inAcc -> GripSpot.ACCORDION
                                    rel < 55f || rel > trainLen - 55f -> GripSpot.NOSE
                                    else -> GripSpot.WALL
                                }
                                gripped = spot; gripOffX = rel.coerceIn(-55f, trainLen + 55f)
                                gripOffY = when (spot) { GripSpot.ROOF -> -trainH - 18f; GripSpot.WALL -> -46f; else -> -18f }
                                bannerText = "ЗАЦЕП: ${spot.label}"; bannerTimer = 1.8f
                            }
                        }
                    }

                    if (hasBat && gripped == null && hitRect(batL, batT, batL + 108f, batT + 80f)) {
                        for (g in guards) {
                            if (abs(g.x - px) < 95f && g.stun <= 0f) {
                                val roll = Random.nextFloat()
                                when {
                                    roll < 0.42f -> {
                                        SoundFX.dodge()
                                        SoundFX.siren()
                                        wanted = 4
                                        policeAlert = true
                                        policeStationsLeft = 2
                                        wantedCooldown = 6f
                                        guards.add(Guard(if (px > w * 0.5f) 40f else w - 40f, if (px > w * 0.5f) 1f else -1f, isPolice = true))
                                        bannerText = "ОХРАННИК УВЕРНУЛСЯ! ВЫЗВАНА ПОЛИЦИЯ (4 ЗВЕЗДЫ)!"; bannerTimer = 3.2f
                                    }
                                    roll < 0.50f -> {
                                        SoundFX.dodge()
                                        if (wantedCooldown <= 0f) { wanted = min(4, wanted + 1); wantedCooldown = 4f }
                                        bannerText = "ОХРАННИК УВЕРНУЛСЯ, НО РАЦИЯ НЕ СРАБОТАЛА!"; bannerTimer = 2.6f
                                    }
                                    else -> {
                                        SoundFX.hit(); g.stun = 5f; grabbed = false
                                        if (wantedCooldown <= 0f) { wanted = min(4, wanted + 1); wantedCooldown = 4.5f; bannerText = "ОХРАННИК ОГЛУШЕН! +1 ЗВЕЗДА"; bannerTimer = 2f }
                                        else { bannerText = "ОХРАННИК ОГЛУШЕН!"; bannerTimer = 2f }
                                    }
                                }
                                break
                            }
                        }
                    }
                }

                for (g in guards) {
                    if (onStation || emergencyStopped) {
                        TrainRenderer.drawGuard(canvas, p, g, platY, dark, sirenPhase)
                        if (g.stun > 0f) { g.stun -= dt; continue }
                        if (gripped != null) {
                            g.spotTimer = 0f
                            g.x += g.dir * 55f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                            continue
                        }
                        if (tbCalledByCitizen) g.alertedByCitizen = true
                        val sees = (abs(g.x - px) < (if (g.isPolice) 240f else 175f)) || g.alertedByCitizen
                        if (sees) {
                            g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                            val chaseSpd = if (g.isPolice) 195f else 155f
                            g.x += g.dir * chaseSpd * dt; g.spotTimer += dt
                            if (wanted == 0 && g.spotTimer > 1.0f) { SoundFX.siren(); wanted = 1; wantedCooldown = 4f }
                            if (escapeInvuln <= 0f && onGround && abs(g.x - px) < 28f && !grabbed) {
                                SoundFX.siren(); grabbed = true; escapeProg = 0.25f; grabTimer = 3.0f
                            }
                        } else {
                            g.spotTimer = 0f; g.x += g.dir * 55f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                        }
                    }
                }
                if (grabbed) {
                    grabTimer -= dt
                    val el = w * 0.5f - 160f; val et = h * 0.40f
                    p.style = Paint.Style.FILL
                    p.color = Color.rgb(220, 38, 46); canvas.drawRoundRect(el, et, el + 320f, et + 92f, 16f, 16f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 32f
                    canvas.drawText("ВЫРВАТЬСЯ!", w * 0.5f, et + 48f, p)
                    p.color = Color.rgb(255, 215, 0); canvas.drawRect(el + 24f, et + 64f, el + 24f + 272f * escapeProg, et + 76f, p)

                    if (hitRect(el, et, el + 320f, et + 92f)) escapeProg += 0.22f
                    if (escapeProg >= 1f) {
                        grabbed = false
                        if (Random.nextFloat() < (if (hasBat) 0.90f else 0.75f)) {
                            SoundFX.jump()
                            escapeInvuln = 2.5f
                            for (g in guards) { if (abs(g.x - px) < 85f) { g.stun = 2.5f; g.x += sign(g.x - px) * 55f } }
                            if (wantedCooldown <= 0f) { wanted = min(4, wanted + 1); wantedCooldown = 3f }
                            px = (px - facing * 90f).coerceIn(40f, w - 40f); bannerText = "ВЫРВАЛСЯ! ОХРАННИК ОГЛУШЕН НА 2.5 СЕК!"; bannerTimer = 2f
                        } else {
                            grabTimer = 0f; bannerText = "НЕ УДАЛОСЬ ВЫРВАТЬСЯ!"; bannerTimer = 2f
                        }
                    }

                    if (grabbed && grabTimer <= 0f) {
                        SoundFX.hit(); grabbed = false
                        val st = max(1, wanted); jailMax = min(20f, st * 5f); jailTimer = jailMax
                        if (st >= 4) {
                            val lost = coins / 2; coins -= lost
                            val hadBat = hasBat
                            hasBat = false
                            policeAlert = false
                            policeStationsLeft = 0
                            jailReport = if (hadBat) {
                                "4 ЗВЕЗДЫ: ИЗЪЯТА БИТА И -50% МОНЕТ (-$lost)"
                            } else {
                                "4 ЗВЕЗДЫ: КОНФИСКОВАНО -50% МОНЕТ (-$lost)"
                            }
                        } else {
                            val fine = min(coins, st * 25); coins -= fine; jailReport = "РОЗЫСК $st ЗВ. ШТРАФ -$fine МОНЕТ"
                        }
                        saveProgress()
                        wanted = 0; policeAlert = false; policeStationsLeft = 0; cityStarLock = false; tbCalledByCitizen = false
                        stationIdx = 0; trainPhase = "STOPPED"; emergencyStopped = false; state = "JAIL"
                    }
                }

                TrainRenderer.drawPug(canvas, p, px, py - 12f, facing, if (gripped != null) trainKind.speed else abs(vx), scarfWave, grabbed)

                p.style = Paint.Style.FILL
                p.color = Color.argb(215, 16, 20, 32); canvas.drawRoundRect(14f, 12f, w - 14f, 62f, 12f, 12f, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 24f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText("МОНЕТЫ: $coins", 28f, 45f, p)
                for (s in 0..3) {
                    p.color = if (s < wanted) (if (policeAlert) Color.rgb(255, 70, 70) else Color.rgb(255, 215, 0)) else Color.DKGRAY
                    canvas.drawCircle(245f + s * 28f, 37f, 10f, p)
                }
                val arrTxt = if (trainDir > 0f) "->" else "<-"
                p.color = Color.rgb(125, 235, 155)
                val locLabel = if (trainPhase == "TRANSIT") "ПЕРЕГОН (${travelProg.toInt()}%)" else stationNames[stationIdx]
                canvas.drawText("$locLabel | ${trainKind.title} $arrTxt", 375f, 45f, p)
                TrainRenderer.drawPhoneSpeedometer(canvas, p, 18f, 72f, if (gripped != null) currentSpeedKmh else 0)

                if (bannerTimer > 0f) {
                    p.textAlign = Paint.Align.CENTER; p.color = Color.YELLOW; p.textSize = 26f
                    canvas.drawText(bannerText, w * 0.5f, 108f, p)
                }
            }

            "SHOP" -> {
                p.style = Paint.Style.FILL
                p.color = Color.argb(245, 14, 18, 28); canvas.drawRect(0f, 0f, w, h, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 32f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText(if (stationIdx == 2) "ПОДПОЛЬНЫЙ МАГАЗИН (СТ. 3)" else "ВОКЗАЛЬНЫЙ ЛАРЕК", 40f, 54f, p)
                p.textAlign = Paint.Align.RIGHT; p.color = Color.WHITE; canvas.drawText("МОНЕТЫ: $coins", w - 40f, 54f, p)

                val items = if (stationIdx == 2) listOf(
                    Triple("БИТА (ЭКСКЛЮЗИВ)", "Шанс побега 90% + удар", 150 to hasBat),
                    Triple("КОФЕ (x1)", "Мгновенно вернет бег", 45 to false),
                    Triple("ПЕРЧАТКИ", "Меньше шанс срыва", 120 to hasGloves),
                    Triple("ЭКШН-КАМЕРА", "+1 монета каждые 5с езды", 180 to hasCamera)
                ) else listOf(
                    Triple("КОФЕ (x1)", "Мгновенно вернет бег", 45 to false),
                    Triple("ПЕРЧАТКИ", "Хват на Сапсане", 120 to hasGloves),
                    Triple("ОТКУП ТБ", "Снять 1 звезду", 60 to (wanted == 0)),
                    Triple("БУТЕРБРОД", "Быстрый бег на 30 сек", 55 to (sandwichTimer > 0f))
                )

                val cw = (w - 140f) / 4f
                items.forEachIndexed { i, (name, desc, prOwn) ->
                    val (price, owned) = prOwn
                    val cx = 35f + i * (cw + 23f)
                    p.color = Color.rgb(32, 38, 56); canvas.drawRoundRect(cx, 95f, cx + cw, h - 110f, 16f, 16f, p)
                    p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.textSize = 23f; canvas.drawText(name, cx + 16f, 140f, p)
                    p.color = Color.LTGRAY; p.textSize = 18f; canvas.drawText(desc, cx + 16f, 178f, p)

                    val bTop = h - 185f
                    p.color = if (owned) Color.DKGRAY else if (coins >= price) Color.rgb(45, 180, 82) else Color.rgb(120, 45, 45)
                    canvas.drawRoundRect(cx + 16f, bTop, cx + cw - 16f, bTop + 58f, 12f, 12f, p)
                    p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 21f
                    canvas.drawText(if (owned) "КУПЛЕНО" else "КУПИТЬ: $price", cx + cw * 0.5f, bTop + 37f, p)

                    if (!owned && coins >= price && hitRect(cx + 16f, bTop, cx + cw - 16f, bTop + 58f)) {
                        SoundFX.coin(); coins -= price
                        if (stationIdx == 2) {
                            when (i) {
                                0 -> hasBat = true
                                1 -> coffeeCount++
                                2 -> hasGloves = true
                                3 -> hasCamera = true
                            }
                        } else {
                            when (i) {
                                0 -> coffeeCount++
                                1 -> hasGloves = true
                                2 -> { wanted = max(0, wanted - 1); if (wanted == 0) { policeAlert = false; policeStationsLeft = 0; cityStarLock = false } }
                                3 -> { stamina = 1f; sprintExhausted = false; sandwichTimer = 30f }
                            }
                        }
                        saveProgress()
                    }
                }

                p.color = Color.rgb(217, 56, 58); canvas.drawRoundRect(w - 230f, h - 85f, w - 40f, h - 25f, 12f, 12f, p)
                p.textAlign = Paint.Align.CENTER; p.color = Color.WHITE; p.textSize = 25f; canvas.drawText("ЗАКРЫТЬ", w - 135f, h - 47f, p)
                if (hitRect(w - 230f, h - 85f, w - 40f, h - 25f)) state = "PLAYING"
            }

            "JAIL" -> {
                jailTimer = max(0f, jailTimer - dt)
                p.style = Paint.Style.FILL
                p.color = Color.rgb(42, 46, 56); canvas.drawRect(0f, 0f, w, h, p)
                p.color = Color.rgb(28, 32, 40); canvas.drawRect(0f, h * 0.62f, w, h, p)

                val cellL = w * 0.5f - 220f; val cellT = 105f; val cellR = w * 0.5f + 220f; val cellB = 345f
                p.color = Color.rgb(20, 24, 32); canvas.drawRect(cellL, cellT, cellR, cellB, p)
                p.color = Color.rgb(110, 75, 45); canvas.drawRect(cellL + 30f, cellB - 35f, cellR - 30f, cellB - 20f, p)
                TrainRenderer.drawPug(canvas, p, w * 0.5f, cellB - 48f, 1f, 0f, 0f, false)

                p.color = Color.rgb(150, 160, 175)
                var bx = cellL + 20f
                while (bx < cellR - 10f) { canvas.drawRect(bx, cellT, bx + 10f, cellB, p); bx += 42f }
                p.style = Paint.Style.STROKE; p.strokeWidth = 8f; p.color = Color.LTGRAY; canvas.drawRect(cellL, cellT, cellR, cellB, p)
                p.style = Paint.Style.FILL

                p.textAlign = Paint.Align.CENTER; p.textSize = 36f; p.color = Color.rgb(255, 75, 75)
                canvas.drawText("ОТДЕЛЕНИЕ ТРАНСПОРТНОЙ БЕЗОПАСНОСТИ", w * 0.5f, 70f, p)
                p.textSize = 23f; p.color = Color.rgb(255, 215, 0); canvas.drawText(jailReport, w * 0.5f, 390f, p)

                val bw = 440f
                p.color = Color.DKGRAY; canvas.drawRoundRect(w * 0.5f - bw * 0.5f, 415f, w * 0.5f + bw * 0.5f, 438f, 10f, 10f, p)
                p.color = Color.rgb(78, 168, 232); canvas.drawRoundRect(w * 0.5f - bw * 0.5f, 415f, w * 0.5f - bw * 0.5f + bw * (1f - jailTimer / jailMax), 438f, 10f, 10f, p)

                val ol = w * 0.5f - 170f; val ot = h - 95f
                if (jailTimer > 0f) {
                    p.color = Color.DKGRAY; canvas.drawRoundRect(ol, ot, ol + 340f, ot + 64f, 14f, 14f, p)
                    p.color = Color.LTGRAY; p.textSize = 24f; canvas.drawText("ОСТАЛОСЬ: ${"%.1f".format(jailTimer)} СЕК", w * 0.5f, ot + 42f, p)
} else {
p.color = Color.rgb(46, 178, 82); canvas.drawRoundRect(ol, ot, ol + 340f, ot + 64f, 14f, 14f, p)
p.color = Color.WHITE; p.textSize = 24f; canvas.drawText("ВЫЙТИ НА ВОКЗАЛ", w * 0.5f, ot + 42f, p)
if (hitRect(ol, ot, ol + 340f, ot + 64f)) {
px = 220f; py = platY; guards = mutableListOf(Guard(840f, -1f)); state = "PLAYING"
}
}
}
}
canvas.restore()
synchronized(taps) { taps.clear() }
invalidate()
} 
} 
