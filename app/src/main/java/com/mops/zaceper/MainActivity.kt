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
    private var stationIdx = prefs.getInt("stationIdx", 0)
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
    private var stationSlide = 0f
    private var prevStationIdx = 0

    private var busTripGoingToMall = true
    private var busTripProg = 0f
    private var busWheelAngle = 0f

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
    private var hasVest = prefs.getBoolean("hasVest", false)
    private var coffeeCount = prefs.getInt("coffeeCount", 1)
    private var sandwichTimer = 0f
    private var cameraTick = 0f

    // Три раздельных тумблера в меню разработчика
    private var devImmortal = false
    private var devNoTB = false
    private var devNoPolice = false


    private var devBackupState = "PLAYING"
    private var devBackupCoins = 120
    private var devBackupStation = 0
    private var devBackupWanted = 0
    private var devBackupTrain = TrainKind.SAPSAN
    private var devBackupGloves = false
    private var devBackupSneakers = false
    private var devBackupBat = false
    private var devBackupCamera = false
    private var devBackupVest = false
    private var devBackupCoffee = 1

    private fun saveProgress() {
        if (state == "DEV" || devImmortal || devNoTB || devNoPolice) return
        prefs.edit()
            .putInt("coins", coins)
            .putInt("stationIdx", stationIdx)
            .putBoolean("hasGloves", hasGloves)
            .putBoolean("hasSneakers", hasSneakers)
            .putBoolean("hasBat", hasBat)
            .putBoolean("hasCamera", hasCamera)
            .putBoolean("hasVest", hasVest)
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


    private fun spawnStationGuards(idx: Int, polOnStation: Boolean) {
        if (idx == 4) {
            guards = mutableListOf()
            return
        }
        val gCount = if (polOnStation) 2 else if (idx == 2) 2 else 1
        guards = MutableList(gCount) { i ->
            Guard(560f + i * 240f, if (i % 2 == 0) -1f else 1f, isPolice = polOnStation)
        }
    }

    private fun drawPlatformWithSafetyLine(c: Canvas, w: Float, h: Float, platY: Float) {
        p.style = Paint.Style.FILL
        p.color = Color.rgb(72, 76, 86)
        c.drawRect(-w, platY, w * 2f, h, p)
        val edgeY = platY + 34f
        p.color = Color.rgb(44, 48, 56)
        c.drawRect(-w, edgeY, w * 2f, edgeY + 6f, p)
        p.color = Color.rgb(245, 198, 36)
        c.drawRect(-w, edgeY + 7f, w * 2f, edgeY + 14f, p)
        p.color = Color.argb(145, 235, 240, 245)
        var rx = -w
        while (rx < w * 2f) {
            c.drawRect(rx, edgeY + 1f, rx + 26f, edgeY + 4f, p)
            rx += 52f
        }
    }

    private fun openDevMenu() {
        devBackupState = state
        devBackupCoins = coins
        devBackupStation = stationIdx
        devBackupWanted = wanted
        devBackupTrain = trainKind
        devBackupGloves = hasGloves
        devBackupSneakers = hasSneakers
        devBackupBat = hasBat
        devBackupCamera = hasCamera
        devBackupVest = hasVest
        devBackupCoffee = coffeeCount
        state = "DEV"
    }

    private fun resetDevItemsToBackup() {
        devImmortal = false
        devNoTB = false
        devNoPolice = false
        coins = devBackupCoins
        stationIdx = devBackupStation
        wanted = devBackupWanted
        trainKind = devBackupTrain
        hasGloves = devBackupGloves
        hasSneakers = devBackupSneakers
        hasBat = devBackupBat
        hasCamera = devBackupCamera
        hasVest = devBackupVest
        coffeeCount = devBackupCoffee
        policeAlert = false
        policeStationsLeft = 0
        gripped = null
        grabbed = false
        stationSlide = 0f
        trainPhase = "ARRIVING"
        trainX = -trainLen - 120f
        spawnStationGuards(stationIdx, false)
    }

    private fun closeDevMenuAndReset() {
        resetDevItemsToBackup()
        state = devBackupState
    }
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

        val hasPoliceHere = guards.any { it.isPolice }
        if (!hasPoliceHere && (!hasBat || wanted == 0 || policeStationsLeft <= 0)) {
            policeAlert = false
            policeStationsLeft = 0
        }
        if (wanted == 0) cityStarLock = false

        if ((policeAlert || hasPoliceHere) && hasPoliceHere && state == "PLAYING" && trainPhase != "TRANSIT" && stationIdx != 4) {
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
                drawPlatformWithSafetyLine(canvas, w, h, platY)

                p.style = Paint.Style.FILL
                p.color = Color.rgb(46, 48, 56); canvas.drawRect(0f, railY, w, railY + 14f, p)
                p.color = Color.rgb(88, 66, 48)
                var mxSleeper = 8f
                while (mxSleeper < w) {
                    canvas.drawRect(mxSleeper, railY + 2f, mxSleeper + 16f, railY + 11f, p)
                    mxSleeper += 34f
                }
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY - 2f, w, railY + 3f, p)

                val menuCenter = w * 0.5f - trainLen * 0.5f
                when (trainPhase) {
                    "ARRIVING" -> {
                        val spd = (abs(menuCenter - trainX) * 1.1f).coerceIn(95f, 380f)
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX >= menuCenter) || (trainDir < 0f && trainX <= menuCenter)) {
                            trainX = menuCenter; trainPhase = "STOPPED"; stopTimer = 4.5f
                        }
                    }
                    "STOPPED" -> {
                        stopTimer -= dt
                        if (stopTimer <= 0f) trainPhase = "DEPARTING"
                    }
                    else -> {
                        val spd = (95f + abs(trainX - menuCenter) * 0.65f).coerceAtMost(420f)
                        trainX += trainDir * spd * dt
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((trainDir > 0f && trainX > w + 160f) || (trainDir < 0f && trainX < -trainLen - 160f)) {
                            trainDir = if (Random.nextBoolean()) 1f else -1f
                            trainX = if (trainDir > 0f) -trainLen - 150f else w + 150f
                            trainPhase = "ARRIVING"
                        }
                    }
                }
                TrainRenderer.drawTrain(canvas, p, TrainKind.SAPSAN, trainX, trainLen, trainH, railY, dark, 0f, wheelAngle, trainDir)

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

                if (hitRect(0f, 0f, 120f, 120f)) openDevMenu()
                if (hitRect(btnL, b1T, btnR, b1B)) {
                    SoundFX.horn()
                    px = 220f; py = platY; gripped = null; stationSlide = 0f; trainX = -trainLen - 120f; trainPhase = "ARRIVING"
                    spawnStationGuards(stationIdx, false)
                    state = "PLAYING"
                }
                if (hitRect(btnL, b2T, btnR, b2B)) (context as? Activity)?.finish()
            }



            "PLAYING" -> {
                val onStation = (trainPhase != "TRANSIT")
                val totalSt = stationNames.size
                val nextSt = if (trainDir > 0f) (stationIdx + 1) % totalSt else (stationIdx + totalSt - 1) % totalSt
                val centerTrainX = w * 0.5f - trainLen * 0.5f

                p.style = Paint.Style.FILL
                if (onStation) {
                    if (abs(stationSlide) > 1f) {
                        TrainRenderer.drawTransitBackground(canvas, p, w, platY, dark, bgScroll, prevStationIdx, stationIdx, 100f)
                    }
                    canvas.save()
                    canvas.translate(stationSlide, 0f)
                    TrainRenderer.drawStation(canvas, p, stationIdx, w, platY, dark)
                    TrainRenderer.drawScheduleBoard(canvas, p, w * 0.42f, platY - 112f, trainKind, trainDir, trainPhase, stopTimer, stationNames[nextSt])
                    drawPlatformWithSafetyLine(canvas, w, h, platY)
                    canvas.restore()
                } else {
                    TrainRenderer.drawTransitBackground(canvas, p, w, platY, dark, bgScroll, prevStationIdx, stationIdx, travelProg)
                    if (abs(stationSlide) < w * 1.3f) {
                        canvas.save()
                        canvas.translate(stationSlide, 0f)
                        TrainRenderer.drawStation(canvas, p, prevStationIdx, w, platY, dark)
                        drawPlatformWithSafetyLine(canvas, w, h, platY)
                        canvas.restore()
                    }
                }

                p.style = Paint.Style.FILL
                p.color = Color.rgb(46, 48, 56); canvas.drawRect(0f, railY, w, railY + 14f, p)
                p.color = Color.rgb(88, 66, 48)
                val sleeperStep = 34f
                var sxRail = -((bgScroll * 1.15f) % sleeperStep) - sleeperStep
                while (sxRail < w + sleeperStep) {
                    canvas.drawRect(sxRail, railY + 2f, sxRail + 16f, railY + 11f, p)
                    sxRail += sleeperStep
                }
                p.color = Color.LTGRAY; canvas.drawRect(0f, railY - 2f, w, railY + 3f, p)

                if (onStation && stationIdx == 3 && depotCoinActive) {
                    val coinX = 520f + stationSlide
                    p.color = Color.rgb(255, 215, 0); canvas.drawCircle(coinX, platY - 18f, 14f, p)
                    if (abs(px - coinX) < 40f) {
                        SoundFX.coin()
                        coins += 20; depotCoinActive = false; saveProgress()
                        bannerText = "+20 МОНЕТ В ДЕПО!"; bannerTimer = 2f
                    }
                }

                when (trainPhase) {
                    "ARRIVING" -> {
                        if (gripped != null) {
                            val spd = (abs(stationSlide) * 1.25f).coerceIn(85f, trainKind.speed * 0.78f)
                            currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                            trainX += (centerTrainX - trainX) * (dt * 3f).coerceAtMost(1f)
                            bgScroll += trainDir * spd * dt
                            wheelAngle += trainDir * (spd / 25f) * dt
                            scarfWave += dt * (spd / 120f)
                            if (stationSlide > 0f) {
                                stationSlide = max(0f, stationSlide - spd * dt)
                            } else {
                                stationSlide = min(0f, stationSlide + spd * dt)
                            }
                            if (abs(stationSlide) <= 2f) {
                                stationSlide = 0f
                                trainX = centerTrainX
                                trainPhase = "STOPPED"
                                currentSpeedKmh = 0
                                stopTimer = if (stationIdx == 0) 9f else 7f
                            }
                        } else {
                            stationSlide = 0f
                            val spd = (abs(centerTrainX - trainX) * 1.1f).coerceIn(90f, trainKind.speed * 0.75f)
                            currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                            trainX += trainDir * spd * dt
                            wheelAngle += trainDir * (spd / 25f) * dt
                            if ((trainDir > 0f && trainX >= centerTrainX) || (trainDir < 0f && trainX <= centerTrainX)) {
                                trainX = centerTrainX; trainPhase = "STOPPED"; currentSpeedKmh = 0; stopTimer = if (stationIdx == 0) 9f else 7f
                            }
                        }
                    }
                    "STOPPED" -> {
                        stationSlide = 0f
                        currentSpeedKmh = 0; stopTimer -= dt
                        if (stopTimer <= 0f) { SoundFX.horn(); trainPhase = "DEPARTING"; bannerText = "ОСТОРОЖНО, ДВЕРИ ЗАКРЫВАЮТСЯ!"; bannerTimer = 2f }
                    }
                    "DEPARTING" -> {
                        val spd = (95f + abs(stationSlide) * 0.65f + abs(trainX - centerTrainX) * 0.55f).coerceAtMost(trainKind.speed * 0.85f)
                        currentSpeedKmh = ((spd / trainKind.speed) * trainKind.kmh).toInt()
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if (gripped != null) {
                            stationSlide -= trainDir * spd * 1.25f * dt
                            bgScroll += trainDir * spd * 1.25f * dt
                            scarfWave += dt * (spd / 120f)
                            if (abs(stationSlide) > w * 0.65f) {
                                prevStationIdx = stationIdx
                                stationIdx = nextSt
                                trainPhase = "TRANSIT"
                                travelProg = 4f
                                cameraTick = 0f
                            }
                        } else {
                            trainX += trainDir * spd * dt
                            if ((trainDir > 0f && trainX > w + 120f) || (trainDir < 0f && trainX < -trainLen - 120f)) {
                                trainKind = TrainKind.values()[Random.nextInt(TrainKind.values().size)]
                                trainDir = if (Random.nextBoolean()) 1f else -1f
                                trainX = if (trainDir > 0f) -trainLen - 140f else w + 140f
                                trainPhase = "ARRIVING"
                            }
                        }
                    }
                    "TRANSIT" -> {
                        val spd = trainKind.speed
                        currentSpeedKmh = trainKind.kmh
                        trainX += (centerTrainX - trainX) * (dt * 3.5f).coerceAtMost(1f)
                        if (abs(stationSlide) < w * 1.5f) stationSlide -= trainDir * spd * 1.4f * dt
                        val distMult = if (prevStationIdx >= 4 || stationIdx >= 4) 0.62f else 1.0f
                        travelProg += spd * dt * 0.16f * distMult
                        bgScroll += trainDir * spd * 1.4f * dt
                        scarfWave += dt * (spd / 120f)
                        wheelAngle += trainDir * (spd / 25f) * dt
                        if ((travelProg * 10f).toInt() % 6 == 0 && Random.nextFloat() < 0.22f) SoundFX.wheel()

                        if (hasCamera && gripped != null && spd > 0f) {
                            cameraTick += dt
                            if (cameraTick >= 2.0f) {
                                cameraTick -= 2.0f
                                coins += 1
                                saveProgress()
                                SoundFX.coin()
                            }
                        }

                        if (!devImmortal) {
                            gripped?.let { spot ->
                                var risk = spot.risk * 2.5f * (spd / 240f)
                                if (prevStationIdx == 1 || stationIdx == 1) risk *= 1.45f
                                if (hasGloves) risk *= 0.40f
                                if (Random.nextFloat() < risk * dt) {
                                    SoundFX.hit()
                                    gripped = null; trainPhase = "STOPPED"; stationSlide = 0f
                                    px = w * 0.4f; py = platY; bannerText = "ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 2.5f
                                }
                            }
                        }

                        if (travelProg >= 100f) {
                            SoundFX.horn(); travelProg = 0f; depotCoinActive = true; tbCalledByCitizen = false
                            val polOnStation = (policeAlert && hasBat && policeStationsLeft > 0 && stationIdx != 4)
                            if (polOnStation) {
                                policeStationsLeft--
                                if (policeStationsLeft <= 0) policeAlert = false
                            }
                            spawnStationGuards(stationIdx, polOnStation)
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
stationSlide = if (trainDir > 0f) w * 1.15f else -w * 1.15f
} ?: run {
stationSlide = 0f
trainX = if (trainDir > 0f) -trainLen * 0.45f else w - trainLen * 0.55f
}
saveProgress()
trainPhase = "ARRIVING"
}
}
                }
                TrainRenderer.drawTrain(canvas, p, trainKind, trainX, trainLen, trainH, railY, dark, bgScroll, wheelAngle, trainDir)

                if (onStation && stationIdx == 5) {
                    for (c in citizens) {
                        TrainRenderer.drawCitizen(canvas, p, c, platY)
                        if (c.reactTimer > 0f) c.reactTimer -= dt
                        if (!c.reacted && !devNoTB && !devNoPolice) {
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

                val canShop = onStation && gripped == null && abs(stationSlide) < 10f && (
                    (stationIdx == 0 && px in w * 0.68f..w * 0.92f) ||
                    (stationIdx == 2 && px in w * 0.66f..w * 0.92f)
                )
                val canBus = onStation && gripped == null && abs(stationSlide) < 10f && stationIdx == 5 && px >= w * 0.70f

                val gLabel = when {
                    canBus -> "АВТОБУС"
                    canShop -> if (stationIdx == 2) "ТЦ" else "ЛАРЕК"
                    gripped != null -> "СЛЕЗТЬ"
                    else -> "ЗАЦЕП"
                }
                p.style = Paint.Style.FILL; p.color = Color.argb(85, 235, 165, 42)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(245, 180, 50)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = if (canBus) 19f else 22f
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
                    val baseSpd = if (hasSneakers) 285f else 220f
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
                            SoundFX.jump(); gripped = null; vy = -340f; escapeInvuln = 0.8f
                            if (trainPhase == "TRANSIT") { trainPhase = "STOPPED"; stationSlide = 0f; py = platY }
                        }
                    } else {
                        vx = joyValX * rSpd
                        if (abs(joyValX) > 0.1f) { facing = sign(joyValX); scarfWave += dt * (if (isSprinting) 2.4f else 1.2f) }
                        if (hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 92f) && onGround) { SoundFX.jump(); vy = -490f; onGround = false }
                        vy += 980f * dt; px = (px + vx * dt).coerceIn(30f, w - 30f); py += vy * dt
                        if (py >= platY) { py = platY; vy = 0f; onGround = true }

                        // Куст на «Лесной» сбрасывает строго ПО ОДНОЙ звезде каждые 2.5 сек
                        if (onStation && stationIdx == 4 && px > w * 0.8f && wanted > 0) {
                            bushTimer += dt
                            if (bushTimer >= 2.5f) {
                                bushTimer = 0f
                                wanted = max(0, wanted - 1)
                                if (wanted == 0) { policeAlert = false; policeStationsLeft = 0; cityStarLock = false }
                                SoundFX.coin()
                                bannerText = if (wanted > 0) "СКРЫЛСЯ В КУСТАХ: -1 ЗВЕЗДА (ОСТАЛОСЬ $wanted)" else "РОЗЫСК ПОЛНОСТЬЮ СБРОШЕН!"
                                bannerTimer = 2.4f
                            }
                        } else bushTimer = 0f

                        if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f)) {
                            if (canBus) {
                                if (coins >= 15) {
                                    SoundFX.coin(); coins -= 15; saveProgress()
                                    busTripGoingToMall = true; busTripProg = 0f; state = "BUS_TRIP"
                                } else {
                                    bannerText = "НУЖНО 15 МОНЕТ НА АВТОБУС!"; bannerTimer = 2.2f
                                }
                            } else if (canShop) {
                                state = "SHOP"
                            } else if (px in (trainX - 75f)..(trainX + trainLen + 75f)) {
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
                                grabbed = false
                                bannerText = "ЗАЦЕП: ${spot.label}"; bannerTimer = 1.8f
                            }
                        }
                    }

                    if (hasBat && gripped == null && hitRect(batL, batT, batL + 108f, batT + 80f)) {
                        for (g in guards) {
                            val gxWorld = g.x + stationSlide
                            if (abs(gxWorld - px) < 95f && g.stun <= 0f) {
                                val roll = Random.nextFloat()
                                when {
                                    roll < 0.42f -> {
                                        SoundFX.dodge(); SoundFX.siren()
                                        wanted = 4; policeAlert = true; policeStationsLeft = 2; wantedCooldown = 6f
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
                    if (onStation) {
                        canvas.save()
                        canvas.translate(stationSlide, 0f)
                        TrainRenderer.drawGuard(canvas, p, g, platY, dark, sirenPhase)
                        canvas.restore()

                        if (g.stun > 0f) { g.stun -= dt; continue }
                        if (abs(stationSlide) > 6f) {
                            g.spotTimer = 0f; g.x += g.dir * 55f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                            continue
                        }
                        if ((g.isPolice && devNoPolice) || (!g.isPolice && devNoTB)) {
                            g.spotTimer = 0f; g.x += g.dir * 55f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                            continue
                        }

                        if (tbCalledByCitizen) g.alertedByCitizen = true
                        val sees = (abs(g.x - px) < (if (g.isPolice) 220f else 155f)) || g.alertedByCitizen
                        if (sees) {
                            g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                            val chaseSpd = if (g.isPolice) 185f else 145f
                            g.x += g.dir * chaseSpd * dt; g.spotTimer += dt

                            // Если мопс УЖЕ зацепился (gripped != null), ТБ и полиция его НЕ хватают — просто дают +1 звезду!
                            if (gripped != null) {
                                if (g.spotTimer > 0.7f && wantedCooldown <= 0f) {
                                    SoundFX.siren()
                                    wanted = min(4, wanted + 1)
                                    wantedCooldown = 6.0f
                                    bannerText = if (g.isPolice) "ПОЛИЦИЯ ЗАМЕТИЛА ЗАЦЕП! +1 ЗВЕЗДА!" else "ТБ ЗАМЕТИЛА ЗАЦЕП! +1 ЗВЕЗДА!"
                                    bannerTimer = 2.4f
                                }
                                continue
                            }

                            if (wanted == 0 && g.spotTimer > 1.1f) { SoundFX.siren(); wanted = 1; wantedCooldown = 4f }
                            if (escapeInvuln <= 0f && onGround && g.spotTimer > 0.65f && abs(g.x - px) < 22f && !grabbed) {
                                if (hasVest) {
                                    hasVest = false; escapeInvuln = 3.0f; g.stun = 3.0f; saveProgress()
                                    SoundFX.dodge(); bannerText = "БРОНЕЖИЛЕТ СПАС ОТ ЗАХВАТА!"; bannerTimer = 2.5f
                                } else {
                                    SoundFX.siren(); grabbed = true; escapeProg = 0.25f; grabTimer = 3.0f
                                }
                            }
                        } else {
                            g.spotTimer = 0f; g.x += g.dir * 55f * dt
                            if (g.x < 100f || g.x > w - 100f) g.dir *= -1f
                        }
                    }
                }

                if (grabbed && gripped == null) {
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
                            hasBat = false; policeAlert = false; policeStationsLeft = 0
                            jailReport = if (hadBat) "4 ЗВЕЗДЫ: ИЗЪЯТА БИТА И -50% МОНЕТ (-$lost)" else "4 ЗВЕЗДЫ: КОНФИСКОВАНО -50% МОНЕТ (-$lost)"
                        } else {
                            val fine = min(coins, st * 25); coins -= fine; jailReport = "РОЗЫСК $st ЗВ. ШТРАФ -$fine МОНЕТ"
                        }
                        wanted = 0; policeAlert = false; policeStationsLeft = 0; cityStarLock = false; tbCalledByCitizen = false
                        stationIdx = 0; prevStationIdx = 0; stationSlide = 0f; trainPhase = "STOPPED"
                        saveProgress()
                        state = "JAIL"
                    }
                } else {
                    grabbed = false
                }

                TrainRenderer.drawPug(canvas, p, px, py - 12f, facing, if (gripped != null) trainKind.speed else abs(vx), scarfWave, grabbed)

                p.style = Paint.Style.FILL
                p.color = Color.argb(215, 16, 20, 32); canvas.drawRoundRect(14f, 12f, w - 14f, 62f, 12f, 12f, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 24f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText("МОНЕТЫ: $coins", 28f, 45f, p)
                for (s in 0..3) {
                    p.color = if (s < wanted) (if (policeAlert || hasPoliceHere) Color.rgb(255, 70, 70) else Color.rgb(255, 215, 0)) else Color.DKGRAY
                    canvas.drawCircle(245f + s * 28f, 37f, 10f, p)
                }
                val arrTxt = if (trainDir > 0f) "->" else "<-"
                p.color = Color.rgb(125, 235, 155)
                val locLabel = if (trainPhase == "TRANSIT") "ПЕРЕГОН (${travelProg.toInt()}%)" else stationNames[stationIdx]
                canvas.drawText("$locLabel | ${trainKind.title} $arrTxt", 375f, 45f, p)
                TrainRenderer.drawPhoneSpeedometer(canvas, p, 18f, 72f, if (gripped != null) currentSpeedKmh else 0)

                if (hitRect(0f, 0f, 130f, 105f)) openDevMenu()

                if (bannerTimer > 0f) {
                    p.textAlign = Paint.Align.CENTER; p.color = Color.YELLOW; p.textSize = 26f
                    canvas.drawText(bannerText, w * 0.5f, 108f, p)
                }
            }

            "BUS_TRIP" -> {
                busTripProg += dt * 28f
                busWheelAngle += 24f * dt
                bgScroll += 340f * dt
                TrainRenderer.drawTransitBackground(canvas, p, w, platY, dark, bgScroll, 5, 5, busTripProg)
                p.style = Paint.Style.FILL; p.color = Color.rgb(54, 58, 68); canvas.drawRect(0f, platY, w, h, p)
                p.color = Color.rgb(225, 225, 210)
                var dashX = -((bgScroll * 1.2f) % 120f)
                while (dashX < w) { canvas.drawRect(dashX, platY + 34f, dashX + 58f, platY + 41f, p); dashX += 120f }

                val busX = w * 0.25f + (busTripProg / 100f) * (w * 0.35f)
                TrainRenderer.drawCityBus(canvas, p, busX, platY + 12f, busWheelAngle, dark)

                p.textAlign = Paint.Align.CENTER; p.textSize = 28f; p.color = Color.rgb(255, 215, 65)
                canvas.drawText(
                    if (busTripGoingToMall) "АВТОБУС М-6: ЕДЕМ В ГОРОДСКОЙ ТЦ (${busTripProg.toInt()}%)" else "АВТОБУС М-6: ВОЗВРАЩАЕМСЯ НА СТ. ГОРОДСКАЯ (${busTripProg.toInt()}%)",
                    w * 0.5f, 64f, p
                )

                // Дев-меню работает и в автобусе
                if (hitRect(0f, 0f, 130f, 105f)) openDevMenu()

                if (busTripProg >= 100f) {
                    SoundFX.horn()
                    if (busTripGoingToMall) {
                        px = w * 0.22f; py = platY; state = "CITY_MALL"
                    } else {
                        stationIdx = 5; px = w * 0.72f; py = platY; stationSlide = 0f; trainPhase = "STOPPED"; state = "PLAYING"
                    }
                }
            }
            "CITY_MALL" -> {
                TrainRenderer.drawCityMallScene(canvas, p, w, platY, dark)
                p.style = Paint.Style.FILL; p.color = Color.rgb(62, 66, 78); canvas.drawRect(0f, platY, w, h, p)
                TrainRenderer.drawCityBus(canvas, p, w * 0.04f, platY + 6f, 0f, dark)

                p.color = Color.argb(55, 255, 255, 255); canvas.drawCircle(joyCx, joyCy, joyR, p)
                p.color = Color.argb(175, 255, 255, 255); canvas.drawCircle(joyStickX, joyStickY, 30f, p)

                val baseSpd = if (hasSneakers) 285f else 220f
                vx = joyValX * baseSpd
                if (abs(joyValX) > 0.1f) { facing = sign(joyValX); scarfWave += dt * 1.4f }
                px = (px + vx * dt).coerceIn(50f, w - 50f)
                TrainRenderer.drawPug(canvas, p, px, platY - 12f, facing, abs(vx), scarfWave, false)

                val bMallL = w - 280f; val bMallT = h - 125f
                val bBusL = w - 140f; val bBusT = h - 125f

                p.style = Paint.Style.FILL; p.color = Color.argb(95, 45, 165, 235)
                canvas.drawRoundRect(bMallL, bMallT, bMallL + 120f, bMallT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(65, 185, 255)
                canvas.drawRoundRect(bMallL, bMallT, bMallL + 120f, bMallT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 23f
                canvas.drawText("ТЦ", bMallL + 60f, bMallT + 48f, p)

                p.style = Paint.Style.FILL; p.color = Color.argb(95, 235, 165, 42)
                canvas.drawRoundRect(bBusL, bBusT, bBusL + 120f, bBusT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(245, 180, 50)
                canvas.drawRoundRect(bBusL, bBusT, bBusL + 120f, bBusT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 19f
                canvas.drawText("АВТОБУС", bBusL + 60f, bBusT + 48f, p)

                if (hitRect(bMallL, bMallT, bMallL + 120f, bMallT + 80f)) state = "CITY_SHOP"
                if (hitRect(bBusL, bBusT, bBusL + 120f, bBusT + 80f)) {
                    if (coins >= 15) {
                        SoundFX.coin(); coins -= 15; saveProgress()
                        busTripGoingToMall = false; busTripProg = 0f; state = "BUS_TRIP"
                    } else {
                        bannerText = "НУЖНО 15 МОНЕТ НА ОБРАТНЫЙ АВТОБУС!"; bannerTimer = 2.2f
                    }
                }

                p.style = Paint.Style.FILL; p.color = Color.argb(215, 16, 20, 32); canvas.drawRoundRect(14f, 12f, w - 14f, 62f, 12f, 12f, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 24f; p.color = Color.rgb(255, 215, 0)
                canvas.drawText("МОНЕТЫ: $coins  |  ГОРОДСКОЙ ТЦ (ПРОЕЗД 15 МОНЕТ)", 28f, 45f, p)

                // Дев-меню работает и возле Городского ТЦ
                if (hitRect(0f, 0f, 130f, 105f)) openDevMenu()

                if (bannerTimer > 0f) {
                    p.textAlign = Paint.Align.CENTER; p.color = Color.YELLOW; p.textSize = 26f
                    canvas.drawText(bannerText, w * 0.5f, 108f, p)
                }
            }

            "SHOP", "CITY_SHOP" -> {
                val isCityShop = (state == "CITY_SHOP")
                p.style = Paint.Style.FILL
                p.color = Color.argb(245, 14, 18, 28); canvas.drawRect(0f, 0f, w, h, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 32f; p.color = Color.rgb(255, 215, 0)
                val shopTitle = when {
                    isCityShop -> "ГОРОДСКОЙ ТЦ (ЭКСКЛЮЗИВ)"
                    stationIdx == 2 -> "ПОДПОЛЬНЫЙ МАГАЗИН (СТ. 3)"
                    else -> "ВОКЗАЛЬНЫЙ ЛАРЕК"
                }
                canvas.drawText(shopTitle, 40f, 54f, p)
                p.textAlign = Paint.Align.RIGHT; p.color = Color.WHITE; canvas.drawText("МОНЕТЫ: $coins", w - 40f, 54f, p)

                // Дев-меню работает и в магазинах
                if (hitRect(0f, 0f, 130f, 105f)) openDevMenu()

                val items = when {
                    isCityShop -> listOf(
                        Triple("КРОССОВКИ", "+30% к скорости бега", 220 to hasSneakers),
                        Triple("БРОНЕЖИЛЕТ", "Спасет от 1 захвата ТБ", 260 to hasVest),
                        Triple("ПРОПУСК", "Снять сразу 2 звезды", 130 to (wanted == 0)),
                        Triple("ЭКШН-КАМЕРА", "+1 монета каждые 2с езды", 180 to hasCamera)
                    )
                    stationIdx == 2 -> listOf(
                        Triple("БИТА (ЭКСКЛЮЗИВ)", "Шанс побега 90% + удар", 150 to hasBat),
                        Triple("КОФЕ (x1)", "Мгновенно вернет бег", 45 to false),
                        Triple("ПЕРЧАТКИ", "Меньше шанс срыва", 120 to hasGloves),
                        Triple("ЭКШН-КАМЕРА", "+1 монета каждые 2с езды", 180 to hasCamera)
                    )
                    else -> listOf(
                        Triple("КОФЕ (x1)", "Мгновенно вернет бег", 45 to false),
                        Triple("ПЕРЧАТКИ", "Хват на Сапсане", 120 to hasGloves),
                        Triple("ОТКУП ТБ", "Снять 1 звезду", 60 to (wanted == 0)),
                        Triple("БУТЕРБРОД", "Быстрый бег на 30 сек", 55 to (sandwichTimer > 0f))
                    )
                }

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
                        when {
                            isCityShop -> when (i) {
                                0 -> hasSneakers = true
                                1 -> hasVest = true
                                2 -> { wanted = max(0, wanted - 2); if (wanted == 0) { policeAlert = false; policeStationsLeft = 0; cityStarLock = false } }
                                3 -> hasCamera = true
                            }
                            stationIdx == 2 -> when (i) {
                                0 -> hasBat = true
                                1 -> coffeeCount++
                                2 -> hasGloves = true
                                3 -> hasCamera = true
                            }
                            else -> when (i) {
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
                if (hitRect(w - 230f, h - 85f, w - 40f, h - 25f)) state = if (isCityShop) "CITY_MALL" else "PLAYING"
            }

            "DEV" -> {
                p.style = Paint.Style.FILL
                p.color = Color.argb(245, 16, 20, 32); canvas.drawRect(0f, 0f, w, h, p)
                p.textAlign = Paint.Align.LEFT; p.textSize = 28f; p.color = Color.rgb(255, 215, 65)
                canvas.drawText("ОТЛАДКА РАЗРАБОТЧИКА (МОНЕТЫ: $coins | ЗВЁЗД: $wanted)", 36f, 48f, p)

                // Прозрачная кнопка выхода со сбросом в правом верхнем углу
                p.textAlign = Paint.Align.CENTER; p.textSize = 38f; p.color = Color.argb(180, 255, 255, 255)
                canvas.drawText("←", w - 55f, 52f, p)
                if (hitRect(w - 110f, 0f, w, 90f)) closeDevMenuAndReset()

                // Ряд 1: Станции
                val sw = (w - 120f) / 6f
                for (i in 0 until 6) {
                    val bx = 36f + i * (sw + 10f)
                    p.style = Paint.Style.FILL; p.color = if (stationIdx == i) Color.rgb(45, 165, 95) else Color.rgb(36, 44, 62)
                    canvas.drawRoundRect(bx, 74f, bx + sw, 124f, 10f, 10f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 16f
                    canvas.drawText("СТ. ${i + 1}", bx + sw * 0.5f, 105f, p)
                    if (hitRect(bx, 74f, bx + sw, 124f)) {
                        stationIdx = i; prevStationIdx = i; stationSlide = 0f; gripped = null; trainPhase = "STOPPED"; px = 220f; py = platY
                        spawnStationGuards(i, false)
                    }
                }

                // Ряд 2: Поезда
                val kinds = TrainKind.values()
                val tw = (w - 112f) / kinds.size
                kinds.forEachIndexed { i, tk ->
                    val bx = 36f + i * (tw + 10f)
                    p.style = Paint.Style.FILL; p.color = if (trainKind == tk) Color.rgb(45, 135, 215) else Color.rgb(36, 44, 62)
                    canvas.drawRoundRect(bx, 140f, bx + tw, 190f, 10f, 10f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 16f
                    canvas.drawText(tk.title, bx + tw * 0.5f, 171f, p)
                    if (hitRect(bx, 140f, bx + tw, 190f)) trainKind = tk
                }

                // Ряд 3: Монеты (+/-), Розыск, Вызов полиции, День/Ночь, Выдать всё
                val actions = listOf("+500 МОНЕТ", "-500 МОНЕТ", "РОЗЫСК +1", "ВЫЗВАТЬ ПОЛИЦИЮ", "ДЕНЬ / НОЧЬ", "ВЫДАТЬ ВСЁ")
                val aw = (w - 120f) / actions.size
                actions.forEachIndexed { i, label ->
                    val bx = 36f + i * (aw + 10f)
                    p.style = Paint.Style.FILL; p.color = if (i == 3) Color.rgb(165, 42, 48) else Color.rgb(52, 58, 78)
                    canvas.drawRoundRect(bx, 208f, bx + aw, 264f, 10f, 10f, p)
                    p.color = Color.rgb(255, 215, 65); p.textAlign = Paint.Align.CENTER; p.textSize = 14f
                    canvas.drawText(label, bx + aw * 0.5f, 241f, p)
                    if (hitRect(bx, 208f, bx + aw, 264f)) {
                        SoundFX.coin()
                        when (i) {
                            0 -> coins += 500
                            1 -> coins = max(0, coins - 500)
                            2 -> wanted = min(4, wanted + 1)
                            3 -> {
                                SoundFX.siren()
                                wanted = 4; policeAlert = true; policeStationsLeft = 2
                                spawnStationGuards(stationIdx, true)
                            }
                            4 -> timeOfDay = if (timeOfDay < 0.5f) 0.78f else 0.20f
                            5 -> { hasBat = true; hasGloves = true; hasSneakers = true; hasCamera = true; hasVest = true; coffeeCount = 5 }
                        }
                    }
                }

                // Ряд 4: Три раздельных тумблера (Бессмертие | ТБ не ловит | Полиция не ловит)
                val toggles = listOf(
                    "БЕССМЕРТИЕ: ${if (devImmortal) "ВКЛ" else "ВЫКЛ"}" to devImmortal,
                    "ТБ НЕ ЛОВИТ: ${if (devNoTB) "ВКЛ" else "ВЫКЛ"}" to devNoTB,
                    "ПОЛИЦИЯ НЕ ЛОВИТ: ${if (devNoPolice) "ВКЛ" else "ВЫКЛ"}" to devNoPolice
                )
                val tgw = (w - 92f) / 3f
                toggles.forEachIndexed { i, (tLabel, active) ->
                    val bx = 36f + i * (tgw + 10f)
                    p.style = Paint.Style.FILL
                    p.color = if (active) Color.rgb(42, 168, 86) else Color.rgb(62, 42, 52)
                    canvas.drawRoundRect(bx, 284f, bx + tgw, 344f, 12f, 12f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
                    p.color = if (active) Color.rgb(120, 255, 165) else Color.rgb(180, 90, 100)
                    canvas.drawRoundRect(bx, 284f, bx + tgw, 344f, 12f, 12f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 17f
                    canvas.drawText(tLabel, bx + tgw * 0.5f, 320f, p)
                    if (hitRect(bx, 284f, bx + tgw, 344f)) {
                        SoundFX.coin()
                        when (i) {
                            0 -> devImmortal = !devImmortal
                            1 -> { devNoTB = !devNoTB; if (devNoTB) grabbed = false }
                            2 -> { devNoPolice = !devNoPolice; if (devNoPolice) grabbed = false }
                        }
                    }
                }

                // Ряд 5: Кнопка сброса всего выданного внутри меню и кнопка проверки в игре
                val rstL = 36f; val rstR = w * 0.5f - 10f
                val playL = w * 0.5f + 10f; val playR = w - 36f
                val botT = h - 85f; val botB = h - 25f

                p.style = Paint.Style.FILL; p.color = Color.rgb(198, 56, 62)
                canvas.drawRoundRect(rstL, botT, rstR, botB, 14f, 14f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 21f
                canvas.drawText("СБРОСИТЬ ВСЁ ВЫДАННОЕ", (rstL + rstR) * 0.5f, botT + 38f, p)
                if (hitRect(rstL, botT, rstR, botB)) {
                    SoundFX.hit()
                    resetDevItemsToBackup()
                }

                p.color = Color.rgb(42, 175, 85)
                canvas.drawRoundRect(playL, botT, playR, botB, 14f, 14f, p)
                p.color = Color.WHITE; p.textSize = 21f
                canvas.drawText("ПРОВЕРИТЬ В ИГРЕ", (playL + playR) * 0.5f, botT + 38f, p)
                if (hitRect(playL, botT, playR, botB)) state = "PLAYING"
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
                        stationIdx = 0; prevStationIdx = 0; stationSlide = 0f
                        px = 220f; py = platY; spawnStationGuards(0, false); state = "PLAYING"
                    }
                }
            }
        }

        canvas.restore()
        synchronized(taps) { taps.clear() }
        invalidate()
    }
}
