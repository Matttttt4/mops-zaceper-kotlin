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

    private var consecutiveStations = 0
    private var circleSlipChecked = false

    private var menuStarting = false
    private var menuFadeAlpha = 0f
    private var stationFadeInAlpha = 0f
    private var ambientSoundTick = 0f

    private var devScrollY = 0f
    private var devTouchLastY = 0f
    private var devDragging = false
    private var devTouchDownY = 0f

    private var cityLocation = "MALL"
    private var busRouteNum = 6
    private var busGoingRight = true
    private var busTargetLoc = "MALL"
    private var busTripProg = 0f
    private var busWheelAngle = 0f

    private data class PoliceCar(var x: Float, var dir: Float, val speed: Float)
    private var cityPatrolCars = mutableListOf<PoliceCar>()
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
    private var policeOriginStation = -1
    private var disguiseBlinkTimer = 0f
    private var disguisedSavedStars = 0
    private var cityStarLock = false

    private var hasGloves = prefs.getBoolean("hasGloves", false)
    private var hasSneakers = prefs.getBoolean("hasSneakers", false)
    private var hasBat = prefs.getBoolean("hasBat", false)
    private var hasCamera = prefs.getBoolean("hasCamera", false)
    private var hasVest = prefs.getBoolean("hasVest", false)
    private var coffeeCount = prefs.getInt("coffeeCount", 1)
    private var sandwichTimer = 0f
    private var cameraTick = 0f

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

    private fun pickRandomTrainByRarity(): TrainKind {
        val totalWeight = TrainKind.values().sumOf { it.spawnWeight }
        var r = Random.nextInt(totalWeight)
        for (k in TrainKind.values()) {
            r -= k.spawnWeight
            if (r < 0) return k
        }
        return TrainKind.ER2
    }

    private fun hasActiveWanted(): Boolean = wanted > 0 && disguiseBlinkTimer <= 0f

    private fun applyCrimeStars(newMinStars: Int, bannerMsg: String) {
        if (devNoTB && devNoPolice) return
        if (disguiseBlinkTimer > 0f) {
            disguiseBlinkTimer = 0f
            wanted = max(disguisedSavedStars, newMinStars).coerceAtMost(4)
            disguisedSavedStars = 0
            bannerText = "ВАС УЗНАЛИ! РОЗЫСК ВЕРНУЛСЯ ($wanted ★)!"
            bannerTimer = 3.2f
        } else {
            if (newMinStars > wanted) wanted = newMinStars.coerceAtMost(4)
            if (bannerMsg.isNotEmpty()) {
                bannerText = bannerMsg
                bannerTimer = 3.0f
            }
        }
    }

    private fun isStationNearPoliceCall(idx: Int): Boolean {
        if (!policeAlert || policeOriginStation < 0 || idx == 4 || !hasActiveWanted()) return false
        val total = stationNames.size
        val prev = (policeOriginStation + total - 1) % total
        val next = (policeOriginStation + 1) % total
        return idx == policeOriginStation || idx == prev || idx == next
    }
    private fun spawnCityPatrols() {
        val count = if (Random.nextBoolean()) 2 else 1
        cityPatrolCars = MutableList(count) { i ->
            val dir = if (i % 2 == 0) 1f else -1f
            val startX = if (dir > 0f) -260f - i * 480f else vw + 260f + i * 480f
            PoliceCar(startX, dir, 175f + i * 35f)
        }
    }

    private fun sendToJail(reason: String) {
        grabbed = false
        gripped = null
        consecutiveStations = 0
        val starsAtCatch = max(1, wanted)
        jailMax = (4f + starsAtCatch * 2.5f).coerceAtMost(15f)
        jailTimer = jailMax
        if (starsAtCatch >= 4) {
            val lost = coins / 2
            coins -= lost
            val lostBat = hasBat
            hasBat = false
            jailReport = "$reason | 4★: ШТРАФ -$lost МОНЕТ" + if (lostBat) " И ИЗЪЯТА БИТА!" else "!"
        } else {
            val fine = (starsAtCatch * 25).coerceAtMost(coins)
            coins -= fine
            jailReport = "$reason | ${starsAtCatch}★: ШТРАФ -$fine МОНЕТ"
        }
        wanted = 0
        disguiseBlinkTimer = 0f
        disguisedSavedStars = 0
        policeAlert = false
        policeOriginStation = -1
        cityStarLock = false
        saveProgress()
        SoundFX.siren()
        state = "JAIL"
    }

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
        devScrollY = 0f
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
        policeOriginStation = -1
        disguiseBlinkTimer = 0f
        disguisedSavedStars = 0
        gripped = null
        grabbed = false
        consecutiveStations = 0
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
                if (state == "DEV") {
                    devTouchDownY = ty
                    devTouchLastY = ty
                    devDragging = false
                } else {
                    synchronized(taps) { taps.add(PointF(tx, ty)) }
                    if (hypot(tx - joyCx, ty - joyCy) < joyR * 1.9f && !joyActive) {
                        joyActive = true
                        joyPointerId = event.getPointerId(idx)
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (state == "DEV") {
                    val ty = event.getY(0) / scaleFactor
                    val dy = ty - devTouchLastY
                    if (abs(ty - devTouchDownY) > 12f) devDragging = true
                    devScrollY = (devScrollY - dy).coerceIn(0f, 520f)
                    devTouchLastY = ty
                } else if (joyActive) {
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
                if (state == "DEV") {
                    if (!devDragging) {
                        val idx = event.actionIndex
                        val tx = event.getX(idx) / scaleFactor
                        val ty = event.getY(idx) / scaleFactor
                        synchronized(taps) { taps.add(PointF(tx, ty)) }
                    }
                    devDragging = false
                } else {
                    val idx = event.actionIndex
                    if (event.getPointerId(idx) == joyPointerId) {
                        joyActive = false
                        joyPointerId = -1
                        joyValX = 0f
                    }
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

        ambientSoundTick += dt
        if (state == "PLAYING" && stationIdx == 4 && ambientSoundTick >= 3.4f) {
            ambientSoundTick = 0f
            SoundFX.birdChirp()
        }

        if (disguiseBlinkTimer > 0f) {
            disguiseBlinkTimer -= dt
            if (disguiseBlinkTimer <= 0f) {
                disguiseBlinkTimer = 0f
                wanted = 0
                disguisedSavedStars = 0
                policeAlert = false
                policeOriginStation = -1
                cityStarLock = false
                bannerText = "ТЫ СКРЫЛСЯ В НОВОЙ ОДЕЖДЕ! РОЗЫСК СБРОШЕН!"
                bannerTimer = 3.0f
            }
        }

        val hasPoliceHere = guards.any { it.isPolice }
        if (!hasActiveWanted()) {
            policeAlert = false
            policeOriginStation = -1
            cityStarLock = false
        }

        if ((policeAlert || hasPoliceHere) && hasPoliceHere && hasActiveWanted() && state == "PLAYING" && trainPhase != "TRANSIT" && stationIdx != 4) {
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

                val menuCenter = w * 0.52f - trainLen * 0.5f
                if (menuStarting) {
                    trainPhase = "DEPARTING"
                    val spd = 480f
                    trainX += trainDir * spd * dt
                    wheelAngle += trainDir * (spd / 25f) * dt
                    menuFadeAlpha = (menuFadeAlpha + dt * 0.85f).coerceAtMost(1f)
                    if (menuFadeAlpha >= 1f) {
                        menuStarting = false
                        menuFadeAlpha = 0f
                        stationFadeInAlpha = 1f
                        px = 220f; py = platY; gripped = null; consecutiveStations = 0; stationSlide = 0f
                        trainX = -trainLen - 120f; trainPhase = "ARRIVING"
                        spawnStationGuards(stationIdx, false)
                        state = "PLAYING"
                    }
                } else {
                    when (trainPhase) {
                        "ARRIVING" -> {
                            val spd = (abs(menuCenter - trainX) * 1.1f).coerceIn(95f, 380f)
                            trainX += trainDir * spd * dt
                            wheelAngle += trainDir * (spd / 25f) * dt
                            if ((trainDir > 0f && trainX >= menuCenter) || (trainDir < 0f && trainX <= menuCenter)) {
                                trainX = menuCenter; trainPhase = "STOPPED"; stopTimer = 3.5f
                            }
                        }
                        "STOPPED" -> {
                            stopTimer -= dt
                            if (stopTimer <= 0f) { SoundFX.horn(); trainPhase = "DEPARTING" }
                        }
                        else -> {
                            val spd = (110f + abs(trainX - menuCenter) * 0.7f).coerceAtMost(440f)
                            trainX += trainDir * spd * dt
                            wheelAngle += trainDir * (spd / 25f) * dt
                            if ((trainDir > 0f && trainX > w + 160f) || (trainDir < 0f && trainX < -trainLen - 160f)) {
                                trainDir = if (Random.nextBoolean()) 1f else -1f
                                trainX = if (trainDir > 0f) -trainLen - 150f else w + 150f
                                trainPhase = "ARRIVING"
                            }
                        }
                    }
                }
                TrainRenderer.drawTrain(canvas, p, TrainKind.SAPSAN, trainX, trainLen, trainH, railY, dark, 0f, wheelAngle, trainDir)

                val ng = Guard(w * 0.65f + sin(now / 1e9f) * 80f, if (cos(now / 1e9f) >= 0f) 1f else -1f)
                TrainRenderer.drawGuard(canvas, p, ng, platY, dark, 0f)

                val panelL = 42f; val panelR = 450f; val panelT = 36f; val panelB = h - 42f
                p.style = Paint.Style.FILL; p.color = Color.argb(195, 14, 18, 30)
                canvas.drawRoundRect(panelL, panelT, panelR, panelB, 24f, 24f, p)
                p.style = Paint.Style.STROKE; p.color = Color.rgb(255, 215, 65); p.strokeWidth = 3.5f
                canvas.drawRoundRect(panelL, panelT, panelR, panelB, 24f, 24f, p)

                val cxPanel = (panelL + panelR) * 0.5f
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 44f
                p.color = Color.rgb(255, 215, 65)
                canvas.drawText("МОПС ЗАЦЕПЕР", cxPanel, panelT + 74f, p)

                p.textSize = 18f; p.color = Color.rgb(185, 200, 225)
                canvas.drawText("ПОКОРИ ВСЕ ЭЛЕКТРИЧКИ И УЙДИ ОТ ТБ", cxPanel, panelT + 108f, p)

                TrainRenderer.drawPug(canvas, p, cxPanel, panelT + 225f, 1f, true, now / 1e9f, true, true, false, true, false, false)

                val btnL = panelL + 34f; val btnR = panelR - 34f
                val b1T = panelB - 185f; val b1B = b1T + 72f
                val b2T = b1B + 18f; val b2B = b2T + 72f

                p.style = Paint.Style.FILL; p.color = Color.rgb(38, 186, 82)
                canvas.drawRoundRect(btnL, b1T, btnR, b1B, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(btnL, b1T, btnR, b1B, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 30f
                canvas.drawText("▶  ИГРАТЬ", cxPanel, b1T + 46f, p)

                p.style = Paint.Style.FILL; p.color = Color.rgb(202, 52, 56)
                canvas.drawRoundRect(btnL, b2T, btnR, b2B, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f
                canvas.drawRoundRect(btnL, b2T, btnR, b2B, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 28f
                canvas.drawText("✕  ВЫЙТИ", cxPanel, b2T + 45f, p)

                if (!menuStarting) {
                    if (hitRect(0f, 0f, 110f, 110f)) openDevMenu()
                    if (hitRect(btnL, b1T, btnR, b1B)) {
                        SoundFX.horn()
                        SoundFX.wheel()
                        menuStarting = true
                        menuFadeAlpha = 0f
                    }
                    if (hitRect(btnL, b2T, btnR, b2B)) (context as? Activity)?.finish()
                }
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
                            stationSlide = if (stationSlide > 0f) max(0f, stationSlide - spd * dt) else min(0f, stationSlide + spd * dt)
                            if (abs(stationSlide) <= 2f) {
                                stationSlide = 0f; trainX = centerTrainX; trainPhase = "STOPPED"; currentSpeedKmh = 0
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
                        stationSlide = 0f; currentSpeedKmh = 0; stopTimer -= dt
                        if (stopTimer <= 0f) {
                            SoundFX.horn(); trainPhase = "DEPARTING"
                            bannerText = "ОСТОРОЖНО, ДВЕРИ ЗАКРЫВАЮТСЯ!"; bannerTimer = 2f
                        }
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
                                prevStationIdx = stationIdx; stationIdx = nextSt; trainPhase = "TRANSIT"; travelProg = 4f; cameraTick = 0f
                                circleSlipChecked = false
                            }
                        } else {
                            trainX += trainDir * spd * dt
                            if ((trainDir > 0f && trainX > w + 120f) || (trainDir < 0f && trainX < -trainLen - 120f)) {
                                trainKind = pickRandomTrainByRarity()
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

                        if ((travelProg * 10f).toInt() % 6 == 0 && Random.nextFloat() < 0.28f) {
                            SoundFX.wheel()
                            if (gripped != null) SoundFX.wind(spd / 380f)
                        }

                        if (hasCamera && gripped != null && spd > 0f) {
                            cameraTick += dt
                            if (cameraTick >= 2.0f) { cameraTick -= 2.0f; coins += 1; saveProgress(); SoundFX.coin() }
                        }

                        // Проверка срыва: если проехал полный круг >= 6 станций без схода -> шанс срыва 80%!
                        if (!devImmortal && gripped != null) {
                            if (consecutiveStations >= 6 && !circleSlipChecked && travelProg >= 45f) {
                                circleSlipChecked = true
                                if (Random.nextFloat() < 0.80f) {
                                    SoundFX.hit(); gripped = null; consecutiveStations = 0; trainPhase = "STOPPED"; stationSlide = 0f
                                    px = w * 0.4f; py = platY
                                    bannerText = "УСТАЛОСТЬ ПОСЛЕ КРУГА (80% РИСК)! ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 3.2f
                                }
                            } else {
                                gripped?.let { spot ->
                                    var risk = spot.risk * 2.5f * (spd / 240f)
                                    if (prevStationIdx == 1 || stationIdx == 1) risk *= 1.45f
                                    if (hasGloves) risk *= 0.40f
                                    if (Random.nextFloat() < risk * dt) {
                                        SoundFX.hit(); gripped = null; consecutiveStations = 0; trainPhase = "STOPPED"; stationSlide = 0f
                                        px = w * 0.4f; py = platY; bannerText = "ТЫ СОРВАЛСЯ С ПОЕЗДА!"; bannerTimer = 2.5f
                                    }
                                }
                            }
                        }

                        if (travelProg >= 100f) {
                            SoundFX.horn(); travelProg = 0f; depotCoinActive = true; tbCalledByCitizen = false
                            val polOnStation = isStationNearPoliceCall(stationIdx)
                            spawnStationGuards(stationIdx, polOnStation)
                            citizens = if (stationIdx == 5) {
                                mutableListOf(
                                    Citizen(310f, 1f, Color.rgb(225, 95, 115)),
                                    Citizen(680f, -1f, Color.rgb(75, 175, 225)),
                                    Citizen(960f, -1f, Color.rgb(115, 205, 110))
                                )
                            } else mutableListOf()
                            gripped?.let { spot ->
                                consecutiveStations++
                                SoundFX.coin()
                                val earned = (trainKind.reward * spot.mult * (if (stationIdx == 2) 1.5f else 1f)).toInt()
                                coins += earned; saveProgress()
                                val circleWarn = if (consecutiveStations >= 6) " [КРУГ: 80% РИСК СРЫВА!]" else ""
                                bannerText = if (polOnStation) "ПОЛИЦИЯ НА ${stationNames[stationIdx]}! +$earned МОНЕТ$circleWarn"
                                else "ПРИБЫЛИ НА ${stationNames[stationIdx]}! +$earned МОНЕТ$circleWarn"
                                bannerTimer = 3.2f
                                stationSlide = if (trainDir > 0f) w * 1.15f else -w * 1.15f
                            } ?: run {
                                consecutiveStations = 0
                                stationSlide = 0f
                                trainX = if (trainDir > 0f) -trainLen * 0.45f else w - trainLen * 0.55f
                            }
                            saveProgress(); trainPhase = "ARRIVING"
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
                                        if (wanted < 1 || disguiseBlinkTimer > 0f) {
                                            applyCrimeStars(1, "ЛЮДИ СНЯЛИ НА ТЕЛЕФОН! 1 ЗВЕЗДА (СКРЫТЬСЯ НА ЛЕСНОЙ)!")
                                            cityStarLock = true
                                            SoundFX.siren()
                                        } else {
                                            bannerText = "ЛЮДИ СНЯЛИ НА ТЕЛЕФОН (МАКС. 1★ ЗА ЗАЦЕП)"
                                            bannerTimer = 2.4f
                                        }
                                    } else {
                                        bannerText = "ЛЮДИ СНЯЛИ НА ТЕЛЕФОН, НО ОБОШЛОСЬ БЕЗ РОЗЫСКА!"
                                        bannerTimer = 2.6f
                                    }
                                } else {
                                    c.actionType = "CALL_TB"
                                    c.reactTimer = 3.5f
                                    if (!tbCalledByCitizen) {
                                        tbCalledByCitizen = true
                                        applyCrimeStars(1, "ПРОХОЖИЙ ВЫЗВАЛ ТБ! 1 ЗВЕЗДА РОЗЫСКА!")
                                        SoundFX.tbWhistle()
                                        guards.add(Guard(if (px > w * 0.5f) 50f else w - 50f, if (px > w * 0.5f) 1f else -1f, isPolice = false))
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
                    canBus -> "АВТОБУС №6"
                    canShop -> if (stationIdx == 2) "ТЦ" else "ЛАРЕК"
                    gripped != null -> "СЛЕЗТЬ"
                    else -> "ЗАЦЕП"
                }
                p.style = Paint.Style.FILL; p.color = Color.argb(85, 235, 165, 42)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(245, 185, 65)
                canvas.drawRoundRect(gripL, gripT, gripL + 112f, gripT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 21f
                canvas.drawText(gLabel, gripL + 56f, gripT + 48f, p)

                val runPressed = hitRect(runL, runT, runL + 112f, runT + 80f)
                if (runPressed && !sprintExhausted && stamina > 0.05f) {
                    isSprinting = true
                    stamina = max(0f, stamina - dt * 0.42f)
                    if (stamina <= 0.02f) { sprintExhausted = true; isSprinting = false }
                } else {
                    isSprinting = false
                    val regen = if (sandwichTimer > 0f) 0.45f else 0.24f
                    stamina = min(1f, stamina + dt * regen)
                    if (stamina >= 0.35f) sprintExhausted = false
                }
                p.style = Paint.Style.FILL
                p.color = if (isSprinting) Color.argb(155, 255, 140, 30) else Color.argb(80, 95, 210, 120)
                canvas.drawRoundRect(runL, runT, runL + 112f, runT + 80f, 18f, 18f, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.WHITE
                canvas.drawRoundRect(runL, runT, runL + 112f, runT + 80f, 18f, 18f, p)
                p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 22f
                canvas.drawText("БЕГ", runL + 56f, runT + 48f, p)

                if (coffeeCount > 0) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(110, 140, 88, 45)
                    canvas.drawRoundRect(cofL, cofT, cofL + 104f, cofT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(220, 175, 110)
                    canvas.drawRoundRect(cofL, cofT, cofL + 104f, cofT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 20f
                    canvas.drawText("КОФЕ($coffeeCount)", cofL + 52f, cofT + 48f, p)
                    if (hitRect(cofL, cofT, cofL + 104f, cofT + 80f)) {
                        coffeeCount--; stamina = 1f; sprintExhausted = false; saveProgress()
                        bannerText = "КОФЕ ВЫПИТ! ВЫНОСЛИВОСТЬ 100%!"; bannerTimer = 2f
                    }
                }
                if (hasBat && gripped == null) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(115, 210, 65, 65)
                    canvas.drawRoundRect(batL, batT, batL + 104f, batT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = Color.rgb(255, 110, 110)
                    canvas.drawRoundRect(batL, batT, batL + 104f, batT + 80f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.WHITE; p.textSize = 22f
                    canvas.drawText("БИТА", batL + 52f, batT + 48f, p)

                    if (hitRect(batL, batT, batL + 104f, batT + 80f)) {
                        val nearPolice = guards.firstOrNull { it.isPolice && abs(it.x - px) < 95f }
                        val target = guards.firstOrNull { !it.isPolice && it.stun <= 0f && abs(it.x - px) < 95f }
                        if (nearPolice != null) {
                            sendToJail("ПОПЫТКА НАПАДЕНИЯ НА ПОЛИЦИЮ!")
                        } else if (target != null) {
                            val roll = Random.nextFloat()
                            when {
                                roll < 0.50f -> {
                                    SoundFX.siren()
                                    applyCrimeStars(4, "ПРОМАХ БИТОЙ! ТБ ВЫЗВАЛ ПОЛИЦИЮ (4★)!")
                                    policeAlert = true
                                    policeOriginStation = stationIdx
                                }
                                roll < 0.85f -> {
                                    SoundFX.hit(); SoundFX.siren()
                                    target.stun = 6.5f
                                    applyCrimeStars(4, "УДАР БИТОЙ! ОХРАННИК ОГЛУШЁН, НО ВЫЗВАЛ ПОЛИЦИЮ (4★)!")
                                    policeAlert = true
                                    policeOriginStation = stationIdx
                                }
                                else -> {
                                    SoundFX.hit()
                                    target.stun = 7.5f
                                    applyCrimeStars(max(wanted, 3), "ЧИСТЫЙ УДАР БИТОЙ! ОХРАННИК ОГЛУШЁН БЕЗ РАЦИИ!")
                                }
                            }
                        } else {
                            bannerText = "РЯДОМ НЕТ ОХРАННИКА ТБ ДЛЯ УДАРА!"
                            bannerTimer = 1.6f
                        }
                    }
                }

                if (!grabbed) {
                    if (gripped == null) {
                        val moveSpd = (if (hasSneakers) 265f else 210f) * (if (isSprinting) 1.55f else 1f)
                        vx = joyValX * moveSpd
                        if (abs(joyValX) > 0.1f) facing = sign(joyValX)
                        if (hitRect(jumpL, jumpT, jumpL + 92f, jumpT + 88f) && onGround) {
                            vy = -540f; onGround = false
                        }
                        vy += 1380f * dt
                        px = (px + vx * dt).coerceIn(45f, w - 45f)
                        py += vy * dt
                        if (py >= platY) { py = platY; vy = 0f; onGround = true }
                    } else {
                        px = trainX + gripOffX
                        py = railY + gripOffY
                    }
                }

                if (hitRect(gripL, gripT, gripL + 112f, gripT + 80f) && !grabbed) {
                    when {
                        canBus -> {
                            if (coins >= 15) {
                                coins -= 15; saveProgress()
                                busRouteNum = 6; busGoingRight = true; busTargetLoc = "MALL"; busTripProg = 0f
                                state = "BUS_TRIP"
                            } else {
                                bannerText = "НУЖНО 15 МОНЕТ НА АВТОБУС №6!"; bannerTimer = 2.2f
                            }
                        }
                        canShop -> state = if (stationIdx == 2) "SHOP_MALL" else "SHOP_KIOSK"
                        gripped != null -> {
                            if (onStation && abs(stationSlide) < 12f) {
                                gripped = null
                                consecutiveStations = 0
                                px = px.coerceIn(70f, w - 70f)
                                py = platY
                                onGround = true
                                vy = 0f
                            } else {
                                bannerText = "НЕЛЬЗЯ СЛЕЗАТЬ НА ПОЛНОМ ХОДУ!"; bannerTimer = 2f
                            }
                        }
                        onStation -> {
                            val spots = TrainRenderer.getGripSpots(trainKind, trainX, trainLen, trainH, railY)
                            val near = spots.minByOrNull { hypot(it.x - px, it.y - py) }
                            if (near != null && hypot(near.x - px, near.y - py) < 115f) {
                                gripped = near; gripOffX = near.x - trainX; gripOffY = near.y - railY; SoundFX.grab()
                                bannerText = "ЗАЦЕП: ${near.label} (x${near.mult})"; bannerTimer = 2f
                            } else {
                                bannerText = "ПОДОЙДИ БЛИЖЕ К ПОЕЗДУ ДЛЯ ЗАЦЕПА!"; bannerTimer = 1.8f
                            }
                        }
                    }
                }
                if (onStation && stationIdx == 4 && gripped == null && hasActiveWanted() && px in 180f..440f) {
                    bushTimer += dt
                    if (bushTimer >= 2.5f) {
                        bushTimer = 0f; wanted = 0; disguiseBlinkTimer = 0f; disguisedSavedStars = 0
                        policeAlert = false; policeOriginStation = -1; cityStarLock = false
                        bannerText = "ТЫ СПРЯТАЛСЯ В КУСТАХ! РОЗЫСК СБРОШЕН!"; bannerTimer = 2.8f
                    }
                } else bushTimer = 0f

                for (g in guards) {
                    if (g.stun > 0f) {
                        g.stun -= dt
                        TrainRenderer.drawGuard(canvas, p, g, platY, dark, 0f)
                        continue
                    }

                    val seesPlayerOnTrain = onStation && gripped != null && abs(g.x - px) < 230f && !devNoTB && !devNoPolice
                    if (seesPlayerOnTrain) {
                        g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                        if (!g.isPolice && (wanted < 1 || disguiseBlinkTimer > 0f)) {
                            applyCrimeStars(1, "ТБ ЗАМЕТИЛА НА ЗАЦЕПЕ! 1 ЗВЕЗДА РОЗЫСКА!")
                            SoundFX.tbWhistle()
                        }
                    }

                    val canChase = onStation && gripped == null && hasActiveWanted() &&
                        ((!g.isPolice && !devNoTB) || (g.isPolice && !devNoPolice))

                    if (canChase) {
                        g.dir = sign(px - g.x).let { if (it == 0f) 1f else it }
                        val chaseSpd = when {
                            g.isPolice -> 235f
                            wanted >= 3 -> 215f
                            else -> 185f
                        }
                        g.x += g.dir * chaseSpd * dt

                        if (!grabbed && escapeInvuln <= 0f && !devImmortal && abs(g.x - px) < 42f && abs(py - platY) < 45f) {
                            if (g.isPolice) {
                                sendToJail("ЗАДЕРЖАН НАРЯДОМ ПОЛИЦИИ!")
                            } else {
                                grabbed = true; grabTimer = 0f; escapeProg = 0f; SoundFX.grab()
                            }
                        }
                    } else if (!seesPlayerOnTrain) {
                        g.x += g.dir * 75f * dt
                        if (g.x < 120f) { g.x = 120f; g.dir = 1f }
                        if (g.x > w - 120f) { g.x = w - 120f; g.dir = -1f }
                    }

                    TrainRenderer.drawGuard(canvas, p, g, platY, dark, if (canChase) 1f else 0.4f)
                }

                TrainRenderer.drawPug(canvas, p, px, py, facing, gripped != null, scarfWave, hasGloves, hasSneakers, hasBat, hasCamera, hasVest, grabbed)

                if (grabbed && gripped == null) {
                    grabTimer += dt
                    p.style = Paint.Style.FILL; p.color = Color.argb(195, 20, 20, 30)
                    canvas.drawRoundRect(w * 0.5f - 220f, h * 0.25f, w * 0.5f + 220f, h * 0.25f + 130f, 18f, 18f, p)
                    p.style = Paint.Style.FILL; p.color = Color.rgb(255, 85, 85); p.textAlign = Paint.Align.CENTER; p.textSize = 25f
                    canvas.drawText("ТЕБЯ СХВАТИЛ ТБ! ЖМИ БЫСТРЕЕ ЧТОБЫ ВЫРВАТЬСЯ!", w * 0.5f, h * 0.25f + 42f, p)

                    p.color = Color.DKGRAY
                    canvas.drawRect(w * 0.5f - 170f, h * 0.25f + 65f, w * 0.5f + 170f, h * 0.25f + 95f, p)
                    p.color = Color.rgb(65, 215, 95)
                    canvas.drawRect(w * 0.5f - 170f, h * 0.25f + 65f, w * 0.5f - 170f + 340f * escapeProg, h * 0.25f + 95f, p)

                    if (synchronized(taps) { taps.isNotEmpty() }) escapeProg += 0.09f
                    if (escapeProg >= 1f) {
                        grabbed = false; escapeInvuln = 2.0f
                        guards.minByOrNull { abs(it.x - px) }?.stun = 3.5f
                        SoundFX.hit()
                        if (wanted < 2) applyCrimeStars(2, "ВЫРВАЛСЯ ОТ ТБ! 2 ЗВЕЗДЫ ЗА СОПРОТИВЛЕНИЕ!")
                        else applyCrimeStars(3, "ПОВТОРНЫЙ ПОБЕГ ОТ ТБ! 3 ЗВЕЗДЫ РОЗЫСКА!")
                    } else if (grabTimer >= 3.4f) {
                        sendToJail("ПОЙМАН ОХРАНОЙ ТБ!")
                    }
                }

                p.style = Paint.Style.FILL; p.color = Color.argb(175, 18, 22, 34)
                canvas.drawRoundRect(16f, 14f, 440f, 108f, 14f, 14f, p)
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.LEFT; p.textSize = 22f; p.color = Color.WHITE
                canvas.drawText(stationNames[stationIdx], 30f, 44f, p)
                p.color = Color.rgb(255, 215, 65)
                canvas.drawText("МОНЕТЫ: $coins", 30f, 74f, p)

                val showStarsNow = if (disguiseBlinkTimer > 0f) ((now / 180_000_000L) % 2L == 0L) else true
                for (i in 0 until 4) {
                    val sx = 235f + i * 36f
                    val activeStar = (i < wanted)
                    p.color = when {
                        activeStar && disguiseBlinkTimer > 0f && showStarsNow -> Color.rgb(255, 195, 45)
                        activeStar && disguiseBlinkTimer > 0f && !showStarsNow -> Color.argb(65, 255, 195, 45)
                        activeStar -> Color.rgb(255, 65, 65)
                        else -> Color.argb(70, 180, 180, 190)
                    }
                    p.textSize = 28f
                    canvas.drawText("★", sx, 76f, p)
                }
                if (disguiseBlinkTimer > 0f) {
                    p.textSize = 16f; p.color = Color.rgb(120, 235, 145)
                    canvas.drawText("СБРОС: ${String.format("%.1f", disguiseBlinkTimer)}с", 235f, 99f, p)
                } else if (gripped != null) {
                    p.textSize = 15f
                    p.color = if (consecutiveStations >= 6) Color.rgb(255, 95, 95) else Color.rgb(175, 200, 230)
                    canvas.drawText("КРУГ: $consecutiveStations/6 ст.", 235f, 99f, p)
                }

                p.color = Color.DKGRAY; canvas.drawRect(30f, 88f, 210f, 98f, p)
                p.color = if (sprintExhausted) Color.RED else Color.rgb(75, 220, 115)
                canvas.drawRect(30f, 88f, 30f + 180f * stamina, 98f, p)

                TrainRenderer.drawSpeedometer(canvas, p, w - 95f, 78f, currentSpeedKmh, trainKind.kmh)

                if (bannerTimer > 0f && bannerText.isNotEmpty()) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(200, 15, 18, 28)
                    canvas.drawRoundRect(w * 0.5f - 360f, 118f, w * 0.5f + 360f, 162f, 14f, 14f, p)
                    p.color = Color.rgb(255, 225, 85); p.textAlign = Paint.Align.CENTER; p.textSize = 20f
                    canvas.drawText(bannerText, w * 0.5f, 147f, p)
                }

                if (hitRect(0f, 0f, 110f, 110f)) openDevMenu()
            }
            "BUS_TRIP" -> {
                busTripProg += dt * 42f
                busWheelAngle += dt * 11f
                bgScroll += (if (busGoingRight) 1f else -1f) * 260f * dt
                TrainRenderer.drawTransitBackground(canvas, p, w, platY, dark, bgScroll, 5, 5, busTripProg)
                p.style = Paint.Style.FILL; p.color = Color.rgb(55, 58, 66)
                canvas.drawRect(0f, platY, w, h, p)
                TrainRenderer.drawCityBus(canvas, p, w * 0.5f - 170f, platY, busWheelAngle, busGoingRight)

                p.style = Paint.Style.FILL; p.color = Color.argb(190, 18, 22, 34)
                canvas.drawRoundRect(w * 0.5f - 310f, 28f, w * 0.5f + 310f, 94f, 16f, 16f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 24f
                val destName = when (busTargetLoc) {
                    "STATION_6" -> "СТ. 6 «ГОРОДСКАЯ»"
                    "MALL" -> "ГОРОДСКОЙ ТЦ"
                    "DEPOT_BUS" -> "АВТОБУСНЫЙ ПАРК"
                    else -> "МАГАЗИН ОДЕЖДЫ"
                }
                val dirArrow = if (busGoingRight) "ВПРАВО ->" else "<- ВЛЕВО"
                canvas.drawText("АВТОБУС №$busRouteNum ($dirArrow): $destName", w * 0.5f, 68f, p)

                if (busTripProg >= 100f) {
                    busTripProg = 0f
                    if (busTargetLoc == "STATION_6") {
                        stationIdx = 5; px = w * 0.72f; py = platY; trainPhase = "ARRIVING"; trainX = -trainLen - 120f
                        spawnStationGuards(5, isStationNearPoliceCall(5))
                        state = "PLAYING"
                    } else {
                        cityLocation = busTargetLoc; px = w * 0.5f; py = platY
                        spawnCityPatrols()
                        state = "CITY_ZONE"
                    }
                }
            }

            "CITY_ZONE" -> {
                TrainRenderer.drawCityMallScene(canvas, p, w, platY, dark)
                p.style = Paint.Style.FILL; p.color = Color.rgb(62, 66, 74)
                canvas.drawRect(0f, platY, w, h, p)
                p.color = Color.rgb(42, 45, 52)
                canvas.drawRect(0f, platY + 26f, w, h, p)
                p.color = Color.WHITE
                var dashX = 20f
                while (dashX < w) {
                    canvas.drawRect(dashX, platY + 62f, dashX + 48f, platY + 68f, p)
                    dashX += 110f
                }

                val locTitle = when (cityLocation) {
                    "MALL" -> "ГОРОДСКОЙ ТЦ (ОСТАНОВКА АВТОБУСА №6)"
                    "DEPOT_BUS" -> "АВТОБУСНЫЙ ПАРК (ПЕРЕСАДКА №6 / №3)"
                    else -> "МАГАЗИН ОДЕЖДЫ (ОСТАНОВКА АВТОБУСА №3)"
                }
                p.style = Paint.Style.FILL; p.color = Color.argb(185, 18, 22, 34)
                canvas.drawRoundRect(18f, 16f, 620f, 102f, 14f, 14f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.LEFT; p.textSize = 21f
                canvas.drawText(locTitle, 32f, 46f, p)
                p.color = Color.rgb(255, 215, 65)
                canvas.drawText("МОНЕТЫ: $coins", 32f, 78f, p)

                val showStarsCity = if (disguiseBlinkTimer > 0f) ((now / 180_000_000L) % 2L == 0L) else true
                for (i in 0 until 4) {
                    val sx = 240f + i * 36f
                    val activeStar = (i < wanted)
                    p.color = when {
                        activeStar && disguiseBlinkTimer > 0f && showStarsCity -> Color.rgb(255, 195, 45)
                        activeStar && disguiseBlinkTimer > 0f && !showStarsCity -> Color.argb(65, 255, 195, 45)
                        activeStar -> Color.rgb(255, 65, 65)
                        else -> Color.argb(70, 180, 180, 190)
                    }
                    p.textSize = 28f
                    canvas.drawText("★", sx, 80f, p)
                }

                if (cityLocation == "MALL" || cityLocation == "CLOTHES") {
                    p.style = Paint.Style.FILL
                    p.color = if (cityLocation == "CLOTHES") Color.rgb(88, 62, 138) else Color.rgb(52, 112, 168)
                    canvas.drawRoundRect(70f, platY - 175f, 340f, platY, 14f, 14f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 22f
                    val shopSign = if (cityLocation == "CLOTHES") "ОДЕЖДА (150 МОН.)" else "ГОРОДСКОЙ ТЦ"
                    canvas.drawText(shopSign, 205f, platY - 135f, p)
                }

                for (car in cityPatrolCars) {
                    car.x += car.dir * car.speed * dt
                    if (car.dir > 0f && car.x > w + 240f) car.x = -240f
                    if (car.dir < 0f && car.x < -240f) car.x = w + 240f

                    p.style = Paint.Style.FILL; p.color = Color.WHITE
                    canvas.drawRoundRect(car.x - 75f, platY - 18f, car.x + 75f, platY + 26f, 12f, 12f, p)
                    p.color = Color.rgb(28, 72, 168)
                    canvas.drawRect(car.x - 72f, platY + 2f, car.x + 72f, platY + 14f, p)
                    val flashRed = ((now / 160_000_000L) % 2L == 0L)
                    p.color = if (flashRed) Color.RED else Color.BLUE
                    canvas.drawRect(car.x - 16f, platY - 26f, car.x + 16f, platY - 18f, p)
                    p.color = Color.BLACK
                    canvas.drawCircle(car.x - 45f, platY + 28f, 13f, p)
                    canvas.drawCircle(car.x + 45f, platY + 28f, 13f, p)

                    if (hasActiveWanted() && !devImmortal && !devNoPolice && abs(car.x - px) < 95f) {
                        sendToJail("ЗАДЕРЖАН ПАТРУЛЕМ ДПС В ГОРОДЕ!")
                        break
                    }
                }

                val moveSpd = if (hasSneakers) 265f else 210f
                vx = joyValX * moveSpd
                if (abs(joyValX) > 0.1f) facing = sign(joyValX)
                px = (px + vx * dt).coerceIn(55f, w - 55f)
                py = platY
                TrainRenderer.drawPug(canvas, p, px, py, facing, false, 0f, hasGloves, hasSneakers, hasBat, hasCamera, hasVest, false)

                p.style = Paint.Style.FILL
                p.color = Color.argb(55, 255, 255, 255); canvas.drawCircle(joyCx, joyCy, joyR, p)
                p.color = Color.argb(175, 255, 255, 255); canvas.drawCircle(joyStickX, joyStickY, 30f, p)

                val bLeftL = w - 490f; val bRightL = w - 250f; val bActL = w - 730f
                val bTop = h - 115f; val bBot = h - 35f

                val leftBusLabel = when (cityLocation) {
                    "MALL" -> "<- АВТ. №6 (СТ.6)"
                    "DEPOT_BUS" -> "<- АВТ. №6 (ТЦ)"
                    else -> ""
                }
                if (leftBusLabel.isNotEmpty()) {
                    p.style = Paint.Style.FILL; p.color = Color.rgb(42, 132, 205)
                    canvas.drawRoundRect(bLeftL, bTop, bLeftL + 225f, bBot, 16f, 16f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                    canvas.drawText("$leftBusLabel 15м", bLeftL + 112f, bTop + 48f, p)
                    if (hitRect(bLeftL, bTop, bLeftL + 225f, bBot)) {
                        if (coins >= 15) {
                            coins -= 15; saveProgress()
                            busRouteNum = 6; busGoingRight = false; busTripProg = 0f
                            busTargetLoc = if (cityLocation == "MALL") "STATION_6" else "MALL"
                            state = "BUS_TRIP"
                        } else { bannerText = "НУЖНО 15 МОНЕТ НА АВТОБУС!"; bannerTimer = 2f }
                    }
                }

                val rightBusLabel = when (cityLocation) {
                    "MALL" -> "АВТ. №6 (ПАРК) ->"
                    "DEPOT_BUS" -> "АВТ. №3 (ОДЕЖДА) ->"
                    else -> "АВТ. №3 (ПАРК) ->"
                }
                p.style = Paint.Style.FILL; p.color = Color.rgb(215, 138, 38)
                canvas.drawRoundRect(bRightL, bTop, bRightL + 230f, bBot, 16f, 16f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                canvas.drawText("$rightBusLabel 15м", bRightL + 115f, bTop + 48f, p)
                if (hitRect(bRightL, bTop, bRightL + 230f, bBot)) {
                    if (coins >= 15) {
                        coins -= 15; saveProgress(); busTripProg = 0f
                        when (cityLocation) {
                            "MALL" -> { busRouteNum = 6; busGoingRight = true; busTargetLoc = "DEPOT_BUS" }
                            "DEPOT_BUS" -> { busRouteNum = 3; busGoingRight = false; busTargetLoc = "CLOTHES" }
                            else -> { busRouteNum = 3; busGoingRight = true; busTargetLoc = "DEPOT_BUS" }
                        }
                        state = "BUS_TRIP"
                    } else { bannerText = "НУЖНО 15 МОНЕТ НА АВТОБУС!"; bannerTimer = 2f }
                }

                if (cityLocation == "MALL" || cityLocation == "CLOTHES") {
                    val actLabel = if (cityLocation == "CLOTHES") "ПЕРЕОДЕТЬСЯ (150м)" else "ВОЙТИ В ТЦ"
                    p.style = Paint.Style.FILL; p.color = Color.rgb(46, 175, 88)
                    canvas.drawRoundRect(bActL, bTop, bActL + 225f, bBot, 16f, 16f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                    canvas.drawText(actLabel, bActL + 112f, bTop + 48f, p)
                    if (hitRect(bActL, bTop, bActL + 225f, bBot)) {
                        if (cityLocation == "MALL") {
                            state = "SHOP_CITY_MALL"
                        } else {
                            if (wanted <= 0 && disguiseBlinkTimer <= 0f) {
                                bannerText = "У ТЕБЯ СЕЙЧАС НЕТ РОЗЫСКА!"; bannerTimer = 2f
                            } else if (coins >= 150) {
                                coins -= 150
                                disguisedSavedStars = max(wanted, disguisedSavedStars)
                                disguiseBlinkTimer = 7.5f
                                saveProgress(); SoundFX.coin()
                                bannerText = "ПЕРЕОДЕЛСЯ! ЗВЁЗДЫ МОРГАЮТ 7.5 СЕК — НЕ НАРУШАЙ!"; bannerTimer = 3.2f
                            } else { bannerText = "НУЖНО 150 МОНЕТ ЧТОБЫ ПЕРЕОДЕТЬСЯ!"; bannerTimer = 2.2f }
                        }
                    }
                }

                if (bannerTimer > 0f && bannerText.isNotEmpty()) {
                    p.style = Paint.Style.FILL; p.color = Color.argb(200, 15, 18, 28)
                    canvas.drawRoundRect(w * 0.5f - 340f, 114f, w * 0.5f + 340f, 158f, 14f, 14f, p)
                    p.color = Color.rgb(255, 225, 85); p.textAlign = Paint.Align.CENTER; p.textSize = 20f
                    canvas.drawText(bannerText, w * 0.5f, 143f, p)
                }
            }

            "SHOP_KIOSK", "SHOP_MALL", "SHOP_CITY_MALL" -> {
                p.style = Paint.Style.FILL; p.color = Color.argb(225, 16, 20, 32)
                canvas.drawRect(0f, 0f, w, h, p)
                p.color = Color.rgb(255, 215, 65); p.textAlign = Paint.Align.CENTER; p.textSize = 36f
                val shopTitle = when (state) {
                    "SHOP_KIOSK" -> "ЛАРЁК НА ВОКЗАЛЕ"
                    "SHOP_MALL" -> "ПОДПОЛЬНЫЙ РЫНОК (СТ. 3)"
                    else -> "ГОРОДСКОЙ ТЦ"
                }
                canvas.drawText("$shopTitle — МОНЕТЫ: $coins", w * 0.5f, 68f, p)

                data class ShopItem(val name: String, val price: Int, val owned: Boolean, val onBuy: () -> Unit)
                val items = when (state) {
                    "SHOP_KIOSK" -> listOf(
                        ShopItem("КОФЕ (+100% ВЫНОСЛИВОСТЬ)", 25, false) { coffeeCount++ },
                        ShopItem("БУТЕРБРОД (БЫСТРЫЙ РЕГЕН)", 35, sandwichTimer > 0f) { sandwichTimer = 45f },
                        ShopItem("ПЕРЧАТКИ ЗАЦЕПЕРА (-60% РИСК)", 90, hasGloves) { hasGloves = true }
                    )
                    "SHOP_MALL" -> listOf(
                        ShopItem("БИТА ПРОТИВ ТБ", 140, hasBat) { hasBat = true },
                        ShopItem("КРОССОВКИ (+СКОРОСТЬ БЕГА)", 120, hasSneakers) { hasSneakers = true },
                        ShopItem("ЭКШН-КАМЕРА (+1 МОН / 2 СЕК)", 180, hasCamera) { hasCamera = true }
                    )
                    else -> listOf(
                        ShopItem("БРОНЕЖИЛЕТ", 220, hasVest) { hasVest = true },
                        ShopItem("ЭКШН-КАМЕРА (+1 МОН / 2 СЕК)", 180, hasCamera) { hasCamera = true },
                        ShopItem("КОФЕ (+100% ВЫНОСЛИВОСТЬ)", 25, false) { coffeeCount++ }
                    )
                }

                items.forEachIndexed { idx, item ->
                    val top = 120f + idx * 115f
                    val bot = top + 90f
                    p.style = Paint.Style.FILL
                    p.color = if (item.owned) Color.rgb(55, 75, 65) else Color.rgb(38, 46, 68)
                    canvas.drawRoundRect(w * 0.2f, top, w * 0.8f, bot, 16f, 16f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.LEFT; p.textSize = 24f
                    canvas.drawText(item.name, w * 0.23f, top + 54f, p)
                    p.textAlign = Paint.Align.RIGHT; p.color = Color.rgb(255, 215, 65)
                    canvas.drawText(if (item.owned) "КУПЛЕНО" else "${item.price} МОН.", w * 0.77f, top + 54f, p)

                    if (!item.owned && hitRect(w * 0.2f, top, w * 0.8f, bot)) {
                        if (coins >= item.price) {
                            coins -= item.price; item.onBuy(); saveProgress(); SoundFX.coin()
                        }
                    }
                }
                val backT = h - 105f; val backB = h - 30f
                p.style = Paint.Style.FILL; p.color = Color.rgb(198, 52, 56)
                canvas.drawRoundRect(w * 0.35f, backT, w * 0.65f, backB, 16f, 16f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 26f
                canvas.drawText("ВЫЙТИ ИЗ МАГАЗИНА", w * 0.5f, backT + 48f, p)
                if (hitRect(w * 0.35f, backT, w * 0.65f, backB)) {
                    state = if (state == "SHOP_CITY_MALL") "CITY_ZONE" else "PLAYING"
                }
            }

            "JAIL" -> {
                jailTimer -= dt
                p.style = Paint.Style.FILL; p.color = Color.rgb(18, 20, 28)
                canvas.drawRect(0f, 0f, w, h, p)
                p.color = Color.rgb(255, 75, 75); p.textAlign = Paint.Align.CENTER; p.textSize = 44f
                canvas.drawText("ОТДЕЛЕНИЕ ПОЛИЦИИ", w * 0.5f, h * 0.28f, p)
                p.color = Color.WHITE; p.textSize = 24f
                canvas.drawText(jailReport, w * 0.5f, h * 0.40f, p)
                p.color = Color.rgb(255, 215, 65); p.textSize = 30f
                canvas.drawText("ДО ОСВОБОЖДЕНИЯ: ${String.format("%.1f", max(0f, jailTimer))} СЕК", w * 0.5f, h * 0.54f, p)

                if (jailTimer <= 0f) {
                    stationIdx = 0; px = 220f; py = platY; trainPhase = "ARRIVING"; trainX = -trainLen - 120f
                    spawnStationGuards(0, false)
                    state = "PLAYING"
                }
            }

            "DEV" -> {
                p.style = Paint.Style.FILL; p.color = Color.rgb(14, 18, 26)
                canvas.drawRect(0f, 0f, w, h, p)

                val cols = listOf(
                    Pair("БЕССМЕРТИЕ: ${if (devImmortal) "ВКЛ" else "ВЫКЛ"}") { devImmortal = !devImmortal },
                    Pair("БЕЗ ТБ: ${if (devNoTB) "ВКЛ" else "ВЫКЛ"}") { devNoTB = !devNoTB },
                    Pair("БЕЗ ПОЛИЦИИ: ${if (devNoPolice) "ВКЛ" else "ВЫКЛ"}") { devNoPolice = !devNoPolice },
                    Pair("+500 МОНЕТ (ТЕСТ)") { coins += 500 },
                    Pair("+1 ЗВЕЗДА РОЗЫСКА") { wanted = (wanted + 1).coerceAtMost(4); disguiseBlinkTimer = 0f },
                    Pair("СБРОСИТЬ ЗВЁЗДЫ") { wanted = 0; disguiseBlinkTimer = 0f; policeAlert = false; policeOriginStation = -1 },
                    Pair("ВЫДАТЬ ВСЁ СНАРЯЖЕНИЕ") { hasGloves = true; hasSneakers = true; hasBat = true; hasCamera = true; hasVest = true; coffeeCount = 5 },
                    Pair("ПОЕЗД: РА-3 ОРЛАН") { trainKind = TrainKind.RA3; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; state = "PLAYING" },
                    Pair("ПОЕЗД: САПСАН (250 КМ/Ч)") { trainKind = TrainKind.SAPSAN; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; state = "PLAYING" },
                    Pair("ПОЕЗД: ЛАСТОЧКА") { trainKind = TrainKind.LASTOCHKA; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; state = "PLAYING" },
                    Pair("ПОЕЗД: ИВОЛГА / ЭП2Д") { trainKind = if (trainKind == TrainKind.IVOLGA) TrainKind.EP2D else TrainKind.IVOLGA; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; state = "PLAYING" },
                    Pair("СТАНЦИЯ 1: ВОКЗАЛ") { stationIdx = 0; gripped = null; consecutiveStations = 0; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; spawnStationGuards(0, false); state = "PLAYING" },
                    Pair("СТАНЦИЯ 3: ТЦ РЫНОК") { stationIdx = 2; gripped = null; consecutiveStations = 0; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; spawnStationGuards(2, false); state = "PLAYING" },
                    Pair("СТАНЦИЯ 5: ЛЕСНАЯ") { stationIdx = 4; gripped = null; consecutiveStations = 0; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; spawnStationGuards(4, false); state = "PLAYING" },
                    Pair("СТАНЦИЯ 6: ГОРОДСКАЯ") { stationIdx = 5; gripped = null; consecutiveStations = 0; trainPhase = "ARRIVING"; trainX = -trainLen - 120f; spawnStationGuards(5, false); state = "PLAYING" },
                    Pair("ТЕЛЕПОРТ: ГОРОДСКОЙ ТЦ") { cityLocation = "MALL"; px = w * 0.5f; py = platY; spawnCityPatrols(); state = "CITY_ZONE" },
                    Pair("ТЕЛЕПОРТ: АВТОБУСНЫЙ ПАРК") { cityLocation = "DEPOT_BUS"; px = w * 0.5f; py = platY; spawnCityPatrols(); state = "CITY_ZONE" },
                    Pair("ТЕЛЕПОРТ: МАГАЗИН ОДЕЖДЫ") { cityLocation = "CLOTHES"; px = w * 0.5f; py = platY; spawnCityPatrols(); state = "CITY_ZONE" }
                )
                canvas.save()
                canvas.clipRect(0f, 74f, w, h - 105f)
                cols.forEachIndexed { i, (label, action) ->
                    val col = i % 2
                    val row = i / 2
                    val l = if (col == 0) 60f else w * 0.5f + 20f
                    val r = if (col == 0) w * 0.5f - 20f else w - 60f
                    val t = 86f + row * 78f - devScrollY
                    val b = t + 64f
                    p.style = Paint.Style.FILL; p.color = Color.rgb(36, 46, 68)
                    canvas.drawRoundRect(l, t, r, b, 14f, 14f, p)
                    p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 19f
                    canvas.drawText(label, (l + r) * 0.5f, t + 40f, p)
                    if (t > 40f && b < h - 85f && hitRect(l, t, r, b)) action()
                }
                canvas.restore()

                p.style = Paint.Style.FILL; p.color = Color.rgb(14, 18, 26)
                canvas.drawRect(0f, 0f, w, 74f, p)
                p.color = Color.rgb(85, 235, 145); p.textAlign = Paint.Align.CENTER; p.textSize = 30f
                canvas.drawText("МЕНЮ РАЗРАБОТЧИКА (ЛИСТАЙ ВВЕРХ / ВНИЗ)", w * 0.5f, 48f, p)

                canvas.drawRect(0f, h - 105f, w, h, p)
                val exitT = h - 88f; val exitB = h - 18f
                p.color = Color.rgb(198, 52, 56)
                canvas.drawRoundRect(w * 0.3f, exitT, w * 0.7f, exitB, 16f, 16f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = 24f
                canvas.drawText("ЗАКРЫТЬ И СБРОСИТЬ ТЕСТ", w * 0.5f, exitT + 44f, p)
                if (hitRect(w * 0.3f, exitT, w * 0.7f, exitB)) closeDevMenuAndReset()
            }
        }

        if (menuFadeAlpha > 0f) {
            p.style = Paint.Style.FILL
            p.color = Color.argb((menuFadeAlpha * 255).toInt(), 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, p)
        }
        if (stationFadeInAlpha > 0f) {
            stationFadeInAlpha = max(0f, stationFadeInAlpha - dt * 1.1f)
            p.style = Paint.Style.FILL
            p.color = Color.argb((stationFadeInAlpha * 255).toInt(), 0, 0, 0)
            canvas.drawRect(0f, 0f, w, h, p)
        }

        synchronized(taps) { taps.clear() }
        canvas.restore()
        invalidate()
    }
}
