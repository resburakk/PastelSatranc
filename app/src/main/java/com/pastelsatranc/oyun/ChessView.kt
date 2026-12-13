package com.pastelsatranc.oyun

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Pastel Satranç: menüler, tahta, online akışı. Her şey bu tek görünümde çizilir. */
class ChessView(
    context: Context,
    private val game: ChessGame,
    private val profile: Profile,
    private val sounds: Sounds?,
    private val prefs: SharedPreferences?
) : View(context) {

    var onThemeChanged: (() -> Unit)? = null
    var onBackStateChanged: ((Boolean) -> Unit)? = null

    // ---------- Yerleşim ----------
    private var areaLeft = 0f
    private var areaTop = 0f
    private var areaW = 0f
    private var areaH = 0f
    private var margin = 0f
    private var topBarBottom = 0f
    private val homeRect = RectF()
    private val soundRect = RectF()
    private val themeRect = RectF()
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardSize = 0f
    private var sqSize = 0f
    private val topStrip = RectF()
    private val bottomStrip = RectF()
    private val historyRect = RectF()
    private var actionTop = 0f
    private var actionH = 0f

    // ---------- Boyalar ----------
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 700, false)
    }
    private val tmp = RectF()
    private val hit = RectF()
    private val path = Path()
    private val pieces = Pieces()

    // ---------- Ekranlar ----------
    private enum class Screen { MENU, GAME }
    private var screen = Screen.MENU

    private enum class Panel { NONE, AI_SETUP, ONLINE_MENU, CODE_ENTRY, WAITING, RESULT, PROMOTION, THEMES, CONFIRM, DRAW_OFFER }
    private var panel = Panel.NONE
    private var panelT = 0f
    private var panelAnim: ValueAnimator? = null
    private val panelCard = RectF()
    private class Btn(val rect: RectF, val action: () -> Unit)
    private val buttons = mutableListOf<Btn>()
    private var panelMsg: String? = null
    private var panelMsgColor = 0
    private var panelMsgT = 1f

    // Menü seçimleri
    private var setupLevel = Level.MEDIUM
    private var setupColor = 0 // 1 beyaz, -1 siyah, 0 rastgele
    private var codeInput = ""
    private var waitingCode: String? = null
    private var waitingText = ""
    private var confirmTitle = ""
    private var confirmText = ""
    private var confirmYes = ""
    private var confirmAction: (() -> Unit)? = null

    // ---------- Oyun etkileşimi ----------
    private var selected = -1
    private var targets: List<Int> = emptyList()
    private var dragging = false
    private var dragMoved = false
    private var dragX = 0f
    private var dragY = 0f
    private var pendingPromo = -1 // terfi bekleyen hamlenin from|to<<6
    private var userFlip = false
    private var thinking = false
    private var aiToken = 0
    private val engine = Engine()

    // Hamle animasyonu
    private var animFrom = -1
    private var animTo = -1
    private var animPiece = 0
    private var animT = 1f

    // Sonuç
    private var endHandled = false
    private var earnedStars = 0

    // Bildirim
    private var bannerText: String? = null
    private var bannerT = 1f
    private var bannerAnim: ValueAnimator? = null

    // ---------- Online ----------
    private var oc: OnlineChess? = null
    private var netOk = true
    private var opponentSilent = 0L
    private var drawOffered = false
    private var rematchMe = false
    private var rematchThem = false

    init {
        isHapticFeedbackEnabled = true
        Palette.theme = profile.theme
        sounds?.enabled = profile.soundOn
        if (game.active) {
            screen = Screen.GAME
            endHandled = game.isOver
        }
    }

    /** Yarım kalan online oyuna dön (görünüm kurulduktan sonra çağrılır). */
    fun resumeOnlineIfAny() {
        val savedCode = prefs?.getString("online_code", null)
        if (savedCode.isNullOrEmpty()) return
        waitingText = "Oyuna yeniden bağlanılıyor..."
        waitingCode = null
        panel = Panel.WAITING
        panelT = 1f
        startOnline { it.resume(savedCode) }
        prefs?.edit()?.putString("online_code", savedCode)?.apply()
        updateBackState()
    }

    // =====================================================================
    // Yerleşim
    // =====================================================================

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeLayout()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        computeLayout()
    }

    private fun computeLayout() {
        areaLeft = paddingLeft.toFloat()
        areaTop = paddingTop.toFloat()
        areaW = (width - paddingLeft - paddingRight).toFloat()
        areaH = (height - paddingTop - paddingBottom).toFloat()
        if (areaW <= 0f || areaH <= 0f) return
        margin = areaW * 0.045f

        val barH = areaH * 0.07f
        topBarBottom = areaTop + barH
        val btn = min(barH * 0.8f, areaW * 0.115f)
        val bcy = areaTop + barH * 0.55f
        val gap = btn * 0.3f
        homeRect.set(areaLeft + margin, bcy - btn / 2f, areaLeft + margin + btn, bcy + btn / 2f)
        soundRect.set(homeRect.right + gap, homeRect.top, homeRect.right + gap + btn, homeRect.bottom)
        val right = areaLeft + areaW - margin
        themeRect.set(right - btn, bcy - btn / 2f, right, bcy + btn / 2f)

        boardSize = min(areaW - margin * 2f, areaH * 0.56f)
        sqSize = boardSize / 8f
        val stripH = min(areaH * 0.065f, areaW * 0.13f)
        val histH = areaH * 0.04f
        actionH = min(areaH * 0.065f, areaW * 0.13f)
        val used = barH + stripH * 2 + boardSize + histH + actionH
        val g = max(areaH * 0.006f, (areaH - used) / 5.2f)

        topStrip.set(areaLeft + margin, topBarBottom + g * 0.8f, areaLeft + areaW - margin, topBarBottom + g * 0.8f + stripH)
        boardTop = topStrip.bottom + g * 0.4f
        boardLeft = areaLeft + (areaW - boardSize) / 2f
        bottomStrip.set(topStrip.left, boardTop + boardSize + g * 0.4f, topStrip.right, boardTop + boardSize + g * 0.4f + stripH)
        historyRect.set(topStrip.left, bottomStrip.bottom + g * 0.6f, topStrip.right, bottomStrip.bottom + g * 0.6f + histH)
        actionTop = historyRect.bottom + g * 1.0f
    }

    private val flipped: Boolean
        get() = when (game.mode) {
            Mode.LOCAL -> userFlip
            else -> game.myColor == -1
        }

    private fun sqX(s: Int): Float {
        val f = s and 7
        return boardLeft + (if (flipped) 7 - f else f) * sqSize
    }

    private fun sqY(s: Int): Float {
        val r = s shr 3
        return boardTop + (if (flipped) r else 7 - r) * sqSize
    }

    private fun squareAt(x: Float, y: Float): Int {
        if (x < boardLeft || y < boardTop || x >= boardLeft + boardSize || y >= boardTop + boardSize) return -1
        val cx = ((x - boardLeft) / sqSize).toInt().coerceIn(0, 7)
        val cy = ((y - boardTop) / sqSize).toInt().coerceIn(0, 7)
        val f = if (flipped) 7 - cx else cx
        val r = if (flipped) cy else 7 - cy
        return r * 8 + f
    }

    // =====================================================================
    // Çizim
    // =====================================================================

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Palette.background)
        if (sqSize <= 0f) computeLayout()
        if (sqSize <= 0f) return
        buttons.clear()
        drawTopBar(canvas)
        if (screen == Screen.MENU) drawMenu(canvas) else drawGame(canvas)
        drawBanner(canvas)
        if (panel != Panel.NONE && panelT > 0f) drawPanel(canvas)
    }

    // ---------------- Üst çubuk ----------------

    private fun drawTopBar(canvas: Canvas) {
        if (screen == Screen.GAME) {
            drawRoundButton(canvas, homeRect)
            drawHomeIcon(canvas, homeRect)
            drawRoundButton(canvas, soundRect)
            drawSoundIcon(canvas, soundRect, profile.soundOn)
        } else {
            drawRoundButton(canvas, homeRect)
            drawSoundIcon(canvas, homeRect, profile.soundOn)
        }
        drawRoundButton(canvas, themeRect)
        drawThemeIcon(canvas, themeRect)

        val cx = areaLeft + areaW / 2f
        val cy = themeRect.centerY()
        val pillH = themeRect.height() * 0.78f
        textPaint.textSize = pillH * 0.52f
        textPaint.textAlign = Paint.Align.LEFT
        val label = profile.stars.toString()
        val tw = textPaint.measureText(label)
        val starR = pillH * 0.27f
        val inner = starR * 2f + pillH * 0.18f + tw
        val pillW = inner + pillH * 0.8f
        paint.color = Palette.emptyCell
        tmp.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
        canvas.drawRoundRect(tmp, pillH / 2f, pillH / 2f, paint)
        val startX = cx - inner / 2f
        drawStar(canvas, startX + starR, cy, starR, Palette.gold)
        textPaint.color = Palette.text
        canvas.drawText(label, startX + starR * 2f + pillH * 0.18f, cy + textPaint.textSize * 0.36f, textPaint)
        textPaint.textAlign = Paint.Align.CENTER
    }

    // ---------------- Ana menü ----------------

    private fun drawMenu(canvas: Canvas) {
        val cx = areaLeft + areaW / 2f
        // Süs: minik tahta ve taşlar
        val art = min(areaW * 0.42f, areaH * 0.2f)
        val ax = cx - art / 2f
        val bhM = min(areaH * 0.075f, areaW * 0.16f)
        val nBtn = if (game.active && !game.isOver && game.mode != Mode.ONLINE) 4 else 3
        val blockH = art + areaH * 0.07f + areaW * 0.13f + nBtn * bhM * 1.32f
        val ay = topBarBottom + max(areaH * 0.03f, (areaTop + areaH - topBarBottom - blockH) * 0.4f)
        val s = art / 4f
        for (r in 0 until 4) for (f in 0 until 4) {
            paint.color = if ((r + f) % 2 == 0) Palette.lightSquare else Palette.darkSquare
            val rr = s * 0.25f
            tmp.set(ax + f * s, ay + r * s, ax + (f + 1) * s, ay + (r + 1) * s)
            val tl = r == 0 && f == 0; val trr = r == 0 && f == 3; val bl = r == 3 && f == 0; val br = r == 3 && f == 3
            if (tl || trr || bl || br) canvas.drawRoundRect(tmp, rr, rr, paint)
            if (!(tl || trr || bl || br)) canvas.drawRect(tmp, paint)
            else {
                // köşe dışındaki kenarları düz bırakmak için iç tarafları doldur
                val hx = if (tl || bl) tmp.left + rr else tmp.left
                val hx2 = if (trr || br) tmp.right - rr else tmp.right
                canvas.drawRect(hx, tmp.top, hx2, tmp.bottom, paint)
                val vy = if (tl || trr) tmp.top + rr else tmp.top
                val vy2 = if (bl || br) tmp.bottom - rr else tmp.bottom
                canvas.drawRect(tmp.left, vy, tmp.right, vy2, paint)
            }
        }
        pieces.draw(canvas, P.KNIGHT, true, ax + s * 0.5f, ay + s * 0.7f, s * 1.5f)
        pieces.draw(canvas, P.QUEEN, false, ax + s * 2f, ay + s * 0.3f, s * 1.5f)
        pieces.draw(canvas, P.PAWN, true, ax + s * 1.4f, ay + s * 2.3f, s * 1.3f)

        textPaint.color = Palette.text
        textPaint.textSize = areaW * 0.085f
        val titleY = ay + art + areaH * 0.07f
        canvas.drawText("Pastel Satranç", cx, titleY, textPaint)
        textPaint.color = Palette.textSoft
        textPaint.textSize = areaW * 0.038f
        val o = profile.onlineStats
        val stat = "Online: ${o[0]} galibiyet · ${o[1]} beraberlik · ${o[2]} mağlubiyet"
        textPaint.textSize = fitText(stat, areaW * 0.88f, areaW * 0.038f)
        canvas.drawText(stat, cx, titleY + areaW * 0.07f, textPaint)

        val bw = areaW * 0.74f
        val bh = min(areaH * 0.075f, areaW * 0.16f)
        var y = titleY + areaW * 0.13f
        val gap = bh * 0.32f
        if (game.active && !game.isOver && game.mode != Mode.ONLINE) {
            menuButton(canvas, y, bw, bh, "Devam Et", subtitleFor(), true) { resumeGame() }
            y += bh + gap
        }
        menuButton(canvas, y, bw, bh, "Bilgisayara Karşı", "4 zorluk seviyesi", false) { showPanel(Panel.AI_SETUP) }
        y += bh + gap
        menuButton(canvas, y, bw, bh, "İki Kişi", "Aynı telefonda sırayla", false) { startLocal() }
        y += bh + gap
        menuButton(canvas, y, bw, bh, "Online Oyna", "Oda kodu ya da rastgele rakip", false) {
            panelMsg = null
            showPanel(Panel.ONLINE_MENU)
        }
    }

    private fun subtitleFor(): String = when (game.mode) {
        Mode.AI -> "Bilgisayar · ${game.level.label} · ${game.moves.size / 2 + 1}. hamle"
        Mode.LOCAL -> "İki kişi · ${game.moves.size / 2 + 1}. hamle"
        Mode.ONLINE -> "Online"
    }

    private fun menuButton(canvas: Canvas, y: Float, w: Float, h: Float, title: String, sub: String, primary: Boolean, action: () -> Unit) {
        val cx = areaLeft + areaW / 2f
        val r = RectF().apply { set(cx - w / 2f, y, cx + w / 2f, y + h) }
        val base = if (primary) Palette.button else Palette.card
        paint.color = if (primary) Palette.darker(base, 0.12f) else Palette.shadow
        tmp.set(r.left, r.top + h * 0.07f, r.right, r.bottom + h * 0.07f)
        canvas.drawRoundRect(tmp, h * 0.3f, h * 0.3f, paint)
        paint.color = base
        canvas.drawRoundRect(r, h * 0.3f, h * 0.3f, paint)
        textPaint.color = if (primary) Palette.darker(Palette.button, 0.68f) else Palette.text
        textPaint.textSize = h * 0.32f
        canvas.drawText(title, cx, r.top + h * 0.48f, textPaint)
        textPaint.textSize = h * 0.2f
        textPaint.color = if (primary) Palette.darker(Palette.button, 0.5f) else Palette.textSoft
        canvas.drawText(sub, cx, r.top + h * 0.78f, textPaint)
        buttons.add(Btn(r, action))
    }

    // ---------------- Oyun ekranı ----------------

    private fun drawGame(canvas: Canvas) {
        val topColor = if (flipped) 1 else -1
        drawStrip(canvas, topStrip, topColor)
        drawStrip(canvas, bottomStrip, -topColor)
        drawBoard(canvas)
        drawHistory(canvas)
        drawActions(canvas)
    }

    private fun playerName(color: Int): String = when (game.mode) {
        Mode.AI -> if (color == game.myColor) "Sen" else "Bilgisayar · ${game.level.label}"
        Mode.LOCAL -> if (color == 1) "Beyaz" else "Siyah"
        Mode.ONLINE -> if (color == game.myColor) "Sen" else "Rakip"
    }

    private fun drawStrip(canvas: Canvas, r: RectF, color: Int) {
        val h = r.height()
        val turn = !game.isOver && game.board.side == color
        paint.color = if (turn) Palette.card else Palette.board
        canvas.drawRoundRect(r, h * 0.3f, h * 0.3f, paint)
        if (turn) {
            strokePaint.color = Palette.accent
            strokePaint.strokeWidth = h * 0.05f
            canvas.drawRoundRect(r, h * 0.3f, h * 0.3f, strokePaint)
        }
        // Renk rozeti: küçük şah
        val icon = h * 0.78f
        pieces.draw(canvas, P.KING, color == 1, r.left + h * 0.15f, r.top + (h - icon) / 2f, icon)
        val tx = r.left + h * 0.2f + icon
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.text
        textPaint.textSize = h * 0.32f
        var name = playerName(color)
        if (turn && thinking && game.mode == Mode.AI && color != game.myColor) name += "  düşünüyor..."
        if (game.mode == Mode.ONLINE && color != game.myColor) {
            if (!netOk) name += "  · bağlantı yok"
            else if (opponentSilent > 15_000) name += "  · bağlantısı koptu (${opponentSilent / 1000} sn)"
        }
        textPaint.textSize = fitText(name, r.width() * 0.62f, h * 0.32f)
        canvas.drawText(name, tx, r.top + h * 0.44f, textPaint)

        // Alınan taşlar ve üstünlük
        val caps = game.captured(color)
        val cs = h * 0.32f
        var x = tx
        val y = r.top + h * 0.52f
        for ((i, t) in caps.withIndex()) {
            pieces.draw(canvas, t, color != 1, x, y, cs)
            x += if (i + 1 < caps.size && caps[i + 1] == t) cs * 0.45f else cs * 0.8f
        }
        val diff = game.materialDiff() * color
        if (diff > 0) {
            textPaint.color = Palette.textSoft
            textPaint.textSize = h * 0.24f
            canvas.drawText("+$diff", x + cs * 0.2f, y + cs * 0.78f, textPaint)
        }
        // Sıra göstergesi
        if (turn) {
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = h * 0.26f
            textPaint.color = Palette.accent
            val label = if (game.board.inCheck()) "ŞAH!" else "SIRA"
            canvas.drawText(label, r.right - h * 0.35f, r.centerY() + textPaint.textSize * 0.36f, textPaint)
        }
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawBoard(canvas: Canvas) {
        val rad = boardSize * 0.03f
        // Çerçeve
        paint.color = Palette.board
        tmp.set(boardLeft - sqSize * 0.08f, boardTop - sqSize * 0.08f, boardLeft + boardSize + sqSize * 0.08f, boardTop + boardSize + sqSize * 0.08f)
        canvas.drawRoundRect(tmp, rad * 1.4f, rad * 1.4f, paint)

        val b = game.board
        val last = game.lastMove
        val checkKing = if (!game.isOver || game.result == Result.WHITE_MATE || game.result == Result.BLACK_MATE) {
            if (b.inCheck()) b.kingSq(b.side) else -1
        } else -1

        for (s in 0 until 64) {
            val x = sqX(s)
            val y = sqY(s)
            val light = ((s shr 3) + (s and 7)) % 2 == 1
            var c = if (light) Palette.lightSquare else Palette.darkSquare
            if (last != 0 && (s == Mv.from(last) || s == Mv.to(last))) c = Palette.mix(c, Palette.lastMove, 0.55f)
            if (s == selected) c = Palette.mix(c, Palette.selectSq, 0.7f)
            if (s == checkKing) c = Palette.mix(c, Palette.checkSq, 0.75f)
            paint.color = c
            tmp.set(x, y, x + sqSize, y + sqSize)
            // Köşe kareleri yuvarlat
            val col = ((x - boardLeft) / sqSize + 0.5f).toInt()
            val row = ((y - boardTop) / sqSize + 0.5f).toInt()
            if ((col == 0 || col == 7) && (row == 0 || row == 7)) {
                canvas.drawRoundRect(tmp, rad, rad, paint)
                val hx = if (col == 0) tmp.left + rad else tmp.left
                val hx2 = if (col == 7) tmp.right - rad else tmp.right
                canvas.drawRect(hx, tmp.top, hx2, tmp.bottom, paint)
                val vy = if (row == 0) tmp.top + rad else tmp.top
                val vy2 = if (row == 7) tmp.bottom - rad else tmp.bottom
                canvas.drawRect(tmp.left, vy, tmp.right, vy2, paint)
            } else canvas.drawRect(tmp, paint)

            // Koordinatlar
            textPaint.textSize = sqSize * 0.2f
            textPaint.color = if (light) Palette.darkSquare.let { Palette.darker(it, 0.25f) } else Palette.lightSquare
            if (row == 7) {
                textPaint.textAlign = Paint.Align.RIGHT
                canvas.drawText("${'a' + (s and 7)}", x + sqSize * 0.93f, y + sqSize * 0.93f, textPaint)
            }
            if (col == 0) {
                textPaint.textAlign = Paint.Align.LEFT
                canvas.drawText("${(s shr 3) + 1}", x + sqSize * 0.07f, y + sqSize * 0.24f, textPaint)
            }
            textPaint.textAlign = Paint.Align.CENTER
        }

        // Taşlar
        for (s in 0 until 64) {
            val p = b.sq[s]
            if (p == 0) continue
            if (animT < 1f && s == animTo) continue
            if (dragging && dragMoved && s == selected) {
                pieces.draw(canvas, abs(p), p > 0, sqX(s), sqY(s), sqSize, 0.35f)
                continue
            }
            pieces.draw(canvas, abs(p), p > 0, sqX(s), sqY(s), sqSize)
        }

        // Olası hamleler
        for (t in targets) {
            val cx = sqX(t) + sqSize / 2f
            val cy = sqY(t) + sqSize / 2f
            paint.color = Palette.darker(Palette.selectSq, 0.35f)
            paint.alpha = 150
            if (b.sq[t] != 0) {
                strokePaint.color = paint.color
                strokePaint.alpha = 160
                strokePaint.strokeWidth = sqSize * 0.08f
                canvas.drawCircle(cx, cy, sqSize * 0.44f, strokePaint)
                strokePaint.alpha = 255
            } else canvas.drawCircle(cx, cy, sqSize * 0.15f, paint)
            paint.alpha = 255
        }

        // Kayan taş
        if (animT < 1f && animTo >= 0) {
            val x = sqX(animFrom) + (sqX(animTo) - sqX(animFrom)) * animT
            val y = sqY(animFrom) + (sqY(animTo) - sqY(animFrom)) * animT
            val p = b.sq[animTo]
            if (p != 0) pieces.draw(canvas, abs(p), p > 0, x, y, sqSize)
        }
        // Sürüklenen taş
        if (dragging && dragMoved && selected >= 0) {
            val p = b.sq[selected]
            if (p != 0) {
                val s = sqSize * 1.25f
                pieces.draw(canvas, abs(p), p > 0, dragX - s / 2f, dragY - s * 0.95f, s)
            }
        }
    }

    private fun drawHistory(canvas: Canvas) {
        val r = historyRect
        val sans = game.sans
        if (sans.isEmpty()) {
            textPaint.color = Palette.textSoft
            textPaint.textSize = r.height() * 0.55f
            val hint = when {
                game.mode == Mode.ONLINE -> if (game.myColor == 1) "Beyazsın, ilk hamle senin" else "Siyahsın, rakibin hamlesi bekleniyor"
                game.mode == Mode.AI -> if (game.myColor == 1) "Beyazsın, ilk hamle senin" else "Siyahsın"
                else -> "Beyaz başlar"
            }
            canvas.drawText(hint, r.centerX(), r.centerY() + textPaint.textSize * 0.36f, textPaint)
            return
        }
        // Son hamleleri sağa yaslı göster
        textPaint.textSize = r.height() * 0.55f
        val parts = ArrayList<Pair<String, Boolean>>()
        for (i in sans.indices) {
            if (i % 2 == 0) parts.add(Pair("${i / 2 + 1}.", false))
            parts.add(Pair(sans[i], i == sans.size - 1))
        }
        var x = r.right
        val y = r.centerY() + textPaint.textSize * 0.36f
        textPaint.textAlign = Paint.Align.RIGHT
        for (k in parts.indices.reversed()) {
            val (t, isLast) = parts[k]
            val w = textPaint.measureText(t)
            if (x - w < r.left) break
            textPaint.color = when {
                isLast -> Palette.accent
                t.endsWith(".") -> Palette.textSoft
                else -> Palette.text
            }
            canvas.drawText(t, x, y, textPaint)
            x -= w + textPaint.textSize * (if (t.endsWith(".")) 0.7f else 0.3f)
        }
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawActions(canvas: Canvas) {
        val labels = ArrayList<Pair<String, () -> Unit>>()
        val enabled = ArrayList<Boolean>()
        if (game.isOver) {
            labels.add(Pair("Menü") { goMenu() }); enabled.add(true)
            when (game.mode) {
                Mode.ONLINE -> {
                    val t = when {
                        rematchMe && !rematchThem -> "Rövanş bekleniyor"
                        rematchThem && !rematchMe -> "Rövanşı Kabul Et"
                        else -> "Rövanş"
                    }
                    labels.add(Pair(t) { requestRematch() }); enabled.add(!rematchMe)
                }
                else -> { labels.add(Pair("Tekrar Oyna") { replay() }); enabled.add(true) }
            }
            labels.add(Pair("Sonuç") { showPanel(Panel.RESULT) }); enabled.add(true)
        } else {
            when (game.mode) {
                Mode.AI -> {
                    labels.add(Pair("Geri Al") { undo() }); enabled.add(game.canUndo && !thinking)
                    labels.add(Pair("Pes Et") { confirmResign() }); enabled.add(true)
                }
                Mode.LOCAL -> {
                    labels.add(Pair("Geri Al") { undo() }); enabled.add(game.canUndo)
                    labels.add(Pair("Çevir") { userFlip = !userFlip; sounds?.play(Sounds.Fx.TAP); invalidate() }); enabled.add(true)
                    labels.add(Pair("Pes Et") { confirmResign() }); enabled.add(true)
                }
                Mode.ONLINE -> {
                    labels.add(Pair("Beraberlik Teklif Et") { offerDraw() }); enabled.add(game.moves.size >= 2)
                    labels.add(Pair("Pes Et") { confirmResign() }); enabled.add(true)
                }
            }
        }
        val n = labels.size
        val gap = areaW * 0.025f
        val w = (areaW - margin * 2f - gap * (n - 1)) / n
        for (i in 0 until n) {
            val l = areaLeft + margin + i * (w + gap)
            val r = RectF().apply { set(l, actionTop, l + w, actionTop + actionH) }
            pill(canvas, r, labels[i].first, actionH * 0.32f, i == 1 && game.isOver, enabled[i], labels[i].second)
        }
    }

    // ---------------- Bildirim ----------------

    private fun drawBanner(canvas: Canvas) {
        val text = bannerText ?: return
        if (bannerT >= 1f) return
        val t = bannerT
        val a = when {
            t < 0.1f -> t / 0.1f
            t > 0.8f -> (1f - t) / 0.2f
            else -> 1f
        }.coerceIn(0f, 1f)
        val cx = areaLeft + areaW / 2f
        val h = topStrip.height() * 0.95f
        val cy = boardTop + boardSize / 2f
        textPaint.textSize = fitText(text, areaW * 0.75f, h * 0.36f)
        val w = textPaint.measureText(text) + h * 1.2f
        val save = canvas.saveLayerAlpha(null, (a * 255f).toInt())
        paint.color = Palette.shadow
        tmp.set(cx - w / 2f, cy - h / 2f + h * 0.07f, cx + w / 2f, cy + h / 2f + h * 0.07f)
        canvas.drawRoundRect(tmp, h / 2f, h / 2f, paint)
        paint.color = Palette.card
        tmp.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        canvas.drawRoundRect(tmp, h / 2f, h / 2f, paint)
        textPaint.color = Palette.text
        canvas.drawText(text, cx, cy + textPaint.textSize * 0.36f, textPaint)
        canvas.restoreToCount(save)
    }

    private fun showBanner(text: String, ms: Long = 2200) {
        bannerText = text
        bannerT = 0f
        bannerAnim?.cancel()
        bannerAnim = animateValue(ms, LinearInterpolator()) { bannerT = it }
    }

    // ---------------- Simgeler ----------------

    private fun drawRoundButton(canvas: Canvas, r: RectF) {
        paint.color = Palette.emptyCell
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() / 2f, paint)
    }

    private fun drawHomeIcon(canvas: Canvas, rect: RectF) {
        val s = rect.width()
        val cx = rect.centerX()
        val cy = rect.centerY() + s * 0.02f
        strokePaint.color = Palette.text
        strokePaint.strokeWidth = s * 0.07f
        path.reset()
        path.moveTo(cx - s * 0.2f, cy - s * 0.02f)
        path.lineTo(cx, cy - s * 0.2f)
        path.lineTo(cx + s * 0.2f, cy - s * 0.02f)
        canvas.drawPath(path, strokePaint)
        path.reset()
        path.moveTo(cx - s * 0.14f, cy - s * 0.06f)
        path.lineTo(cx - s * 0.14f, cy + s * 0.18f)
        path.lineTo(cx + s * 0.14f, cy + s * 0.18f)
        path.lineTo(cx + s * 0.14f, cy - s * 0.06f)
        canvas.drawPath(path, strokePaint)
    }

    private fun drawSoundIcon(canvas: Canvas, rect: RectF, on: Boolean) {
        val s = rect.width()
        val cx = rect.centerX() - s * 0.08f
        val cy = rect.centerY()
        paint.color = Palette.text
        path.reset()
        path.moveTo(cx - s * 0.2f, cy - s * 0.08f)
        path.lineTo(cx - s * 0.1f, cy - s * 0.08f)
        path.lineTo(cx + s * 0.04f, cy - s * 0.2f)
        path.lineTo(cx + s * 0.04f, cy + s * 0.2f)
        path.lineTo(cx - s * 0.1f, cy + s * 0.08f)
        path.lineTo(cx - s * 0.2f, cy + s * 0.08f)
        path.close()
        canvas.drawPath(path, paint)
        strokePaint.color = Palette.text
        strokePaint.strokeWidth = s * 0.06f
        if (on) {
            for (k in 1..2) {
                val rr = s * (0.1f + 0.1f * k)
                tmp.set(cx + s * 0.04f - rr, cy - rr, cx + s * 0.04f + rr, cy + rr)
                canvas.drawArc(tmp, -40f, 80f, false, strokePaint)
            }
        } else {
            val x0 = cx + s * 0.13f
            val d = s * 0.09f
            canvas.drawLine(x0, cy - d, x0 + d * 2f, cy + d, strokePaint)
            canvas.drawLine(x0, cy + d, x0 + d * 2f, cy - d, strokePaint)
        }
    }

    private fun drawThemeIcon(canvas: Canvas, rect: RectF) {
        val s = rect.width()
        val d = s * 0.13f
        val r = s * 0.11f
        val cx = rect.centerX()
        val cy = rect.centerY()
        val pos = arrayOf(floatArrayOf(-d, -d), floatArrayOf(d, -d), floatArrayOf(-d, d), floatArrayOf(d, d))
        val idx = intArrayOf(0, 4, 2, 5)
        for (k in 0 until 4) {
            paint.color = Palette.block(idx[k])
            canvas.drawCircle(cx + pos[k][0], cy + pos[k][1], r, paint)
        }
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        path.reset()
        for (k in 0 until 10) {
            val rr = if (k % 2 == 0) r else r * 0.48f
            val a = -PI / 2 + k * PI / 5
            val x = cx + rr * cos(a).toFloat()
            val y = cy + rr * sin(a).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    // =====================================================================
    // Paneller
    // =====================================================================

    private fun drawCard(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float) {
        paint.color = Palette.shadow
        tmp.set(l, t + (b - t) * 0.015f, r, b + (b - t) * 0.015f)
        canvas.drawRoundRect(tmp, radius, radius, paint)
        paint.color = Palette.card
        tmp.set(l, t, r, b)
        canvas.drawRoundRect(tmp, radius, radius, paint)
    }

    private fun pill(canvas: Canvas, rect: RectF, label: String, size: Float, primary: Boolean, enabled: Boolean = true, action: () -> Unit) {
        val bh = rect.height()
        val base = if (primary) Palette.button else Palette.emptyCell
        val save = if (!enabled) canvas.saveLayerAlpha(null, 110) else -1
        paint.color = Palette.darker(base, 0.12f)
        tmp.set(rect.left, rect.top, rect.right, rect.bottom + bh * 0.08f)
        canvas.drawRoundRect(tmp, bh / 2f, bh / 2f, paint)
        paint.color = base
        canvas.drawRoundRect(rect, bh / 2f, bh / 2f, paint)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = if (primary) Palette.darker(Palette.button, 0.68f) else Palette.text
        textPaint.textSize = fitText(label, rect.width() * 0.86f, size)
        canvas.drawText(label, rect.centerX(), rect.centerY() + textPaint.textSize * 0.36f, textPaint)
        if (save >= 0) canvas.restoreToCount(save)
        if (enabled) buttons.add(Btn(RectF().apply { set(rect) }, action))
    }

    private fun drawPanel(canvas: Canvas) {
        // Panel düğmeleri, alttaki ekran düğmelerinin yerine geçer
        buttons.clear()
        val save = canvas.saveLayerAlpha(null, (panelT * 255f).toInt().coerceIn(0, 255))
        paint.color = Palette.background
        paint.alpha = 232
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.alpha = 255
        when (panel) {
            Panel.AI_SETUP -> drawAiSetup(canvas)
            Panel.ONLINE_MENU -> drawOnlineMenu(canvas)
            Panel.CODE_ENTRY -> drawCodeEntry(canvas)
            Panel.WAITING -> drawWaiting(canvas)
            Panel.RESULT -> drawResult(canvas)
            Panel.PROMOTION -> drawPromotion(canvas)
            Panel.THEMES -> drawThemes(canvas)
            Panel.CONFIRM -> drawConfirm(canvas)
            Panel.DRAW_OFFER -> drawDrawOffer(canvas)
            Panel.NONE -> {}
        }
        canvas.restoreToCount(save)
    }

    private fun cardTop(ch: Float) = areaTop + (areaH - ch) / 2f + (1f - panelT) * areaH * 0.04f

    private fun beginCard(canvas: Canvas, cw: Float, ch: Float): RectF {
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        panelCard.set(cx - cw / 2f, top, cx + cw / 2f, top + ch)
        drawCard(canvas, panelCard.left, panelCard.top, panelCard.right, panelCard.bottom, cw * 0.07f)
        return panelCard
    }

    private fun title(canvas: Canvas, text: String, y: Float, size: Float) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Palette.text
        textPaint.textSize = size
        canvas.drawText(text, areaLeft + areaW / 2f, y, textPaint)
    }

    private fun soft(canvas: Canvas, text: String, y: Float, size: Float, maxW: Float, color: Int = Palette.textSoft) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = color
        textPaint.textSize = fitText(text, maxW, size)
        canvas.drawText(text, areaLeft + areaW / 2f, y, textPaint)
    }

    private fun drawPanelMsg(canvas: Canvas, y: Float, maxW: Float, size: Float) {
        val msg = panelMsg ?: return
        if (panelMsgT >= 1f) return
        val a = if (panelMsgT > 0.8f) (1f - panelMsgT) / 0.2f else 1f
        textPaint.alpha = (a * 255).toInt().coerceIn(0, 255)
        soft(canvas, msg, y, size, maxW, panelMsgColor)
        textPaint.alpha = 255
    }

    private fun showPanelMsg(text: String, color: Int = Palette.accent) {
        panelMsg = text
        panelMsgColor = color
        panelMsgT = 0f
        animateValue(3500, LinearInterpolator()) { panelMsgT = it }
    }

    private fun drawAiSetup(canvas: Canvas) {
        val cw = areaW * 0.88f
        val pdg = cw * 0.06f
        val rowH = cw * 0.15f
        val gap = cw * 0.025f
        val ch = pdg + cw * 0.12f + (rowH + gap) * 4 + cw * 0.1f + cw * 0.13f + gap * 2 + cw * 0.13f + pdg
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Bilgisayara Karşı", c.top + pdg + cw * 0.075f, cw * 0.07f)
        var y = c.top + pdg + cw * 0.12f
        val colors = intArrayOf(3, 4, 1, 0)
        for ((k, lv) in Level.values().withIndex()) {
            val r = RectF().apply { set(c.left + pdg, y, c.right - pdg, y + rowH) }
            val sel = lv == setupLevel
            paint.color = if (sel) Palette.mix(Palette.board, Palette.block(colors[k]), 0.45f) else Palette.board
            canvas.drawRoundRect(r, rowH * 0.3f, rowH * 0.3f, paint)
            if (sel) {
                strokePaint.color = Palette.darker(Palette.block(colors[k]), 0.15f)
                strokePaint.strokeWidth = rowH * 0.05f
                canvas.drawRoundRect(r, rowH * 0.3f, rowH * 0.3f, strokePaint)
            }
            val mr = rowH * 0.2f
            val mx = r.left + rowH * 0.2f + mr
            paint.color = Palette.block(colors[k])
            tmp.set(mx - mr, r.centerY() - mr, mx + mr, r.centerY() + mr)
            canvas.drawRoundRect(tmp, mr * 0.45f, mr * 0.45f, paint)
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = Palette.text
            textPaint.textSize = cw * 0.048f
            val tx = mx + mr + rowH * 0.2f
            canvas.drawText(lv.label, tx, r.top + rowH * 0.46f, textPaint)
            val st = profile.aiStat(lv)
            textPaint.textSize = cw * 0.031f
            textPaint.color = Palette.textSoft
            canvas.drawText("${st[0]} G · ${st[1]} B · ${st[2]} M", tx, r.top + rowH * 0.78f, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = cw * 0.042f
            textPaint.color = Palette.gold
            val rx = r.right - rowH * 0.22f
            val sr = textPaint.textSize * 0.45f
            canvas.drawText("+${lv.stars}", rx - sr * 2.4f, r.centerY() + textPaint.textSize * 0.36f, textPaint)
            drawStar(canvas, rx - sr, r.centerY(), sr, Palette.gold)
            textPaint.textAlign = Paint.Align.CENTER
            buttons.add(Btn(r) { setupLevel = lv; sounds?.play(Sounds.Fx.TAP); invalidate() })
            y += rowH + gap
        }
        soft(canvas, "Rengin", y + cw * 0.06f, cw * 0.04f, cw)
        y += cw * 0.1f
        val opts = listOf(Pair("Beyaz", 1), Pair("Rastgele", 0), Pair("Siyah", -1))
        val bw = (cw - pdg * 2f - gap * 2f) / 3f
        for ((i, o) in opts.withIndex()) {
            val l = c.left + pdg + i * (bw + gap)
            val r = RectF().apply { set(l, y, l + bw, y + cw * 0.13f) }
            pill(canvas, r, o.first, cw * 0.042f, setupColor == o.second) {
                setupColor = o.second; sounds?.play(Sounds.Fx.TAP); invalidate()
            }
        }
        y += cw * 0.13f + gap * 2f
        val half = (cw - pdg * 2f - gap) / 2f
        pill(canvas, RectF().apply { set(c.left + pdg, y, c.left + pdg + half, y + cw * 0.13f) }, "Vazgeç", cw * 0.045f, false) { closePanel() }
        pill(canvas, RectF().apply { set(c.right - pdg - half, y, c.right - pdg, y + cw * 0.13f) }, "Başla", cw * 0.045f, true) { startAi() }
    }

    private fun drawOnlineMenu(canvas: Canvas) {
        val cw = areaW * 0.84f
        val pdg = cw * 0.07f
        val bh = cw * 0.15f
        val gap = cw * 0.04f
        val ch = pdg + cw * 0.12f + cw * 0.08f + (bh + gap) * 3 + cw * 0.06f + bh + pdg
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Online Oyna", c.top + pdg + cw * 0.075f, cw * 0.075f)
        drawPanelMsg(canvas, c.top + pdg + cw * 0.165f, cw - pdg * 2, cw * 0.04f)
        var y = c.top + pdg + cw * 0.2f
        val items = listOf(
            Triple("Oda Kur", "Kodu arkadaşına söyle") { hostRoom() },
            Triple("Koda Katıl", "Arkadaşının kodunu gir") { codeInput = ""; panelMsg = null; showPanel(Panel.CODE_ENTRY) },
            Triple("Rastgele Rakip", "Bekleyen biriyle eşleş") { randomMatch() }
        )
        for ((t, sub, act) in items) {
            val r = RectF().apply { set(c.left + pdg, y, c.right - pdg, y + bh) }
            paint.color = Palette.board
            canvas.drawRoundRect(r, bh * 0.3f, bh * 0.3f, paint)
            textPaint.color = Palette.text
            textPaint.textSize = bh * 0.3f
            canvas.drawText(t, r.centerX(), r.top + bh * 0.47f, textPaint)
            textPaint.color = Palette.textSoft
            textPaint.textSize = bh * 0.2f
            canvas.drawText(sub, r.centerX(), r.top + bh * 0.78f, textPaint)
            buttons.add(Btn(r) { sounds?.play(Sounds.Fx.TAP); act() })
            y += bh + gap
        }
        y += cw * 0.06f - gap
        pill(canvas, RectF().apply { set(c.centerX() - cw * 0.25f, y, c.centerX() + cw * 0.25f, y + bh * 0.85f) }, "Vazgeç", cw * 0.045f, false) { closePanel() }
    }

    private fun drawCodeEntry(canvas: Canvas) {
        val cw = areaW * 0.84f
        val pdg = cw * 0.07f
        val boxS = cw * 0.15f
        val keyH = cw * 0.13f
        val gap = cw * 0.03f
        val ch = pdg + cw * 0.12f + cw * 0.06f + boxS + cw * 0.08f + (keyH + gap) * 4 + keyH + pdg
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Oda Kodu", c.top + pdg + cw * 0.075f, cw * 0.075f)
        drawPanelMsg(canvas, c.top + pdg + cw * 0.15f, cw - pdg * 2, cw * 0.038f)
        var y = c.top + pdg + cw * 0.18f
        val bx = c.centerX() - (boxS * 4 + gap * 3) / 2f
        for (i in 0 until 4) {
            val l = bx + i * (boxS + gap)
            tmp.set(l, y, l + boxS, y + boxS)
            paint.color = if (i == codeInput.length) Palette.mix(Palette.board, Palette.block(4), 0.4f) else Palette.board
            canvas.drawRoundRect(tmp, boxS * 0.25f, boxS * 0.25f, paint)
            if (i < codeInput.length) {
                textPaint.color = Palette.text
                textPaint.textSize = boxS * 0.6f
                canvas.drawText(codeInput[i].toString(), tmp.centerX(), tmp.centerY() + boxS * 0.6f * 0.36f, textPaint)
            }
        }
        y += boxS + cw * 0.08f
        val kw = (cw - pdg * 2f - gap * 2f) / 3f
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
        for ((i, k) in keys.withIndex()) {
            val l = c.left + pdg + (i % 3) * (kw + gap)
            val t = y + (i / 3) * (keyH + gap)
            val r = RectF().apply { set(l, t, l + kw, t + keyH) }
            val primary = k == "✓"
            val enabled = when (k) { "✓" -> codeInput.length == 4; "⌫" -> codeInput.isNotEmpty(); else -> codeInput.length < 4 }
            val label = when (k) { "⌫" -> "Sil"; "✓" -> "Katıl"; else -> k }
            pill(canvas, r, label, keyH * 0.42f, primary, enabled) {
                sounds?.play(Sounds.Fx.TAP)
                when (k) {
                    "⌫" -> codeInput = codeInput.dropLast(1)
                    "✓" -> joinRoom(codeInput)
                    else -> codeInput += k
                }
                invalidate()
            }
        }
        y += (keyH + gap) * 4
        pill(canvas, RectF().apply { set(c.centerX() - cw * 0.25f, y, c.centerX() + cw * 0.25f, y + keyH) }, "Geri", cw * 0.045f, false) {
            sounds?.play(Sounds.Fx.TAP); showPanel(Panel.ONLINE_MENU)
        }
    }

    private fun drawWaiting(canvas: Canvas) {
        val cw = areaW * 0.84f
        val pdg = cw * 0.07f
        val code = waitingCode
        val ch = pdg + cw * 0.12f + (if (code != null) cw * 0.42f else cw * 0.12f) + cw * 0.36f + pdg
        val c = beginCard(canvas, cw, ch)
        title(canvas, if (code != null) "Oda Kuruldu" else "Bekleniyor", c.top + pdg + cw * 0.075f, cw * 0.075f)
        var y = c.top + pdg + cw * 0.14f
        if (code != null) {
            soft(canvas, "Arkadaşın bu kodla katılsın", y + cw * 0.05f, cw * 0.042f, cw - pdg * 2)
            val boxS = cw * 0.15f
            val gap = cw * 0.03f
            val bx = c.centerX() - (boxS * 4 + gap * 3) / 2f
            val by = y + cw * 0.1f
            for (i in 0 until 4) {
                val l = bx + i * (boxS + gap)
                tmp.set(l, by, l + boxS, by + boxS)
                paint.color = Palette.mix(Palette.board, Palette.block(i * 2 % 7), 0.35f)
                canvas.drawRoundRect(tmp, boxS * 0.25f, boxS * 0.25f, paint)
                textPaint.color = Palette.text
                textPaint.textSize = boxS * 0.62f
                canvas.drawText(code[i].toString(), tmp.centerX(), tmp.centerY() + boxS * 0.62f * 0.36f, textPaint)
            }
            y = by + boxS + cw * 0.04f
        }
        // Dönen noktalar
        val t = (System.currentTimeMillis() % 1200) / 1200f
        val dy = y + cw * 0.06f
        for (k in 0 until 3) {
            val ph = ((t * 3f - k) % 3f + 3f) % 3f
            val sc = if (ph < 1f) 1f + 0.4f * sin(ph * PI).toFloat() else 1f
            paint.color = Palette.block(k + 3)
            canvas.drawCircle(c.centerX() + (k - 1) * cw * 0.07f, dy, cw * 0.018f * sc, paint)
        }
        soft(canvas, waitingText, dy + cw * 0.09f, cw * 0.04f, cw - pdg * 2)
        postInvalidateOnAnimation()
        val by = c.bottom - pdg - cw * 0.12f
        pill(canvas, RectF().apply { set(c.centerX() - cw * 0.25f, by, c.centerX() + cw * 0.25f, by + cw * 0.12f) }, "İptal", cw * 0.045f, false) {
            sounds?.play(Sounds.Fx.TAP)
            stopOnline()
            panel = Panel.ONLINE_MENU
            onBackStateChanged?.invoke(true)
            invalidate()
        }
    }

    private fun outcomeFor(r: Result): Int = when (game.mode) {
        Mode.LOCAL -> 0
        else -> if (r.winner == 0) 0 else if (r.winner == game.myColor) 1 else -1
    }

    private fun drawResult(canvas: Canvas) {
        val cw = areaW * 0.84f
        val pdg = cw * 0.07f
        val ch = cw * 1.0f
        val c = beginCard(canvas, cw, ch)
        val r = game.result
        val head = when (game.mode) {
            Mode.LOCAL -> when (r.winner) { 1 -> "Beyaz Kazandı"; -1 -> "Siyah Kazandı"; else -> "Berabere" }
            else -> when (outcomeFor(r)) { 1 -> "Kazandın!"; -1 -> "Kaybettin"; else -> "Berabere" }
        }
        // Kupa / taş süsü
        val icon = cw * 0.22f
        val winner = r.winner
        pieces.draw(canvas, P.KING, winner >= 0, c.centerX() - icon / 2f, c.top + pdg * 0.8f, icon)
        title(canvas, head, c.top + pdg + icon + cw * 0.07f, cw * 0.085f)
        soft(canvas, r.text, c.top + pdg + icon + cw * 0.15f, cw * 0.042f, cw - pdg * 2)
        soft(canvas, "${(game.moves.size + 1) / 2} hamle", c.top + pdg + icon + cw * 0.22f, cw * 0.036f, cw)
        if (earnedStars > 0) {
            val label = "+$earnedStars yıldız"
            textPaint.textSize = cw * 0.055f
            textPaint.color = Palette.gold
            val sr = textPaint.textSize * 0.5f
            val tw = textPaint.measureText(label)
            val y = c.top + pdg + icon + cw * 0.32f
            val sx = c.centerX() - (tw + sr * 2.6f) / 2f
            drawStar(canvas, sx + sr, y - textPaint.textSize * 0.34f, sr, Palette.gold)
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, sx + sr * 2.6f, y, textPaint)
            textPaint.textAlign = Paint.Align.CENTER
        }
        val bh = cw * 0.13f
        val gap = cw * 0.04f
        val half = (cw - pdg * 2f - gap) / 2f
        val by = c.bottom - pdg - bh
        pill(canvas, RectF().apply { set(c.left + pdg, by, c.left + pdg + half, by + bh) }, "Tahtayı Gör", cw * 0.042f, false) { closePanel() }
        when (game.mode) {
            Mode.ONLINE -> {
                val t = when {
                    rematchMe && !rematchThem -> "Bekleniyor..."
                    rematchThem && !rematchMe -> "Rövanşı Kabul Et"
                    else -> "Rövanş"
                }
                pill(canvas, RectF().apply { set(c.right - pdg - half, by, c.right - pdg, by + bh) }, t, cw * 0.042f, true, !rematchMe) { requestRematch() }
                if (rematchThem && !rematchMe) soft(canvas, "Rakibin rövanş istiyor!", by - cw * 0.05f, cw * 0.038f, cw, Palette.accent)
            }
            else -> pill(canvas, RectF().apply { set(c.right - pdg - half, by, c.right - pdg, by + bh) }, "Tekrar Oyna", cw * 0.042f, true) { replay() }
        }
    }

    private fun drawPromotion(canvas: Canvas) {
        val cw = areaW * 0.8f
        val pdg = cw * 0.06f
        val ch = cw * 0.48f
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Terfi: taş seç", c.top + pdg + cw * 0.06f, cw * 0.06f)
        val s = (cw - pdg * 2f) / 4f
        val y = c.top + pdg + cw * 0.12f
        val white = game.board.side == 1
        for ((i, t) in intArrayOf(P.QUEEN, P.ROOK, P.BISHOP, P.KNIGHT).withIndex()) {
            val l = c.left + pdg + i * s
            val r = RectF().apply { set(l + s * 0.06f, y, l + s * 0.94f, y + s * 0.88f) }
            paint.color = Palette.board
            canvas.drawRoundRect(r, s * 0.2f, s * 0.2f, paint)
            pieces.draw(canvas, t, white, r.left + s * 0.06f, r.top + s * 0.03f, s * 0.76f)
            buttons.add(Btn(r) { finishPromotion(t) })
        }
    }

    private fun drawConfirm(canvas: Canvas) {
        val cw = areaW * 0.8f
        val pdg = cw * 0.07f
        val ch = cw * 0.55f
        val c = beginCard(canvas, cw, ch)
        title(canvas, confirmTitle, c.top + pdg + cw * 0.07f, cw * 0.07f)
        soft(canvas, confirmText, c.top + pdg + cw * 0.18f, cw * 0.042f, cw - pdg * 2)
        val bh = cw * 0.14f
        val gap = cw * 0.04f
        val half = (cw - pdg * 2f - gap) / 2f
        val by = c.bottom - pdg - bh
        pill(canvas, RectF().apply { set(c.left + pdg, by, c.left + pdg + half, by + bh) }, "Vazgeç", cw * 0.045f, false) { closePanel() }
        pill(canvas, RectF().apply { set(c.right - pdg - half, by, c.right - pdg, by + bh) }, confirmYes, cw * 0.045f, true) {
            val a = confirmAction
            closePanel()
            a?.invoke()
        }
    }

    private fun drawDrawOffer(canvas: Canvas) {
        val cw = areaW * 0.8f
        val pdg = cw * 0.07f
        val ch = cw * 0.55f
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Beraberlik Teklifi", c.top + pdg + cw * 0.07f, cw * 0.07f)
        soft(canvas, "Rakibin oyunu berabere bitirmek istiyor", c.top + pdg + cw * 0.18f, cw * 0.042f, cw - pdg * 2)
        val bh = cw * 0.14f
        val gap = cw * 0.04f
        val half = (cw - pdg * 2f - gap) / 2f
        val by = c.bottom - pdg - bh
        pill(canvas, RectF().apply { set(c.left + pdg, by, c.left + pdg + half, by + bh) }, "Reddet", cw * 0.045f, false) {
            oc?.answerDraw(false); drawOffered = false; closePanelForce()
        }
        pill(canvas, RectF().apply { set(c.right - pdg - half, by, c.right - pdg, by + bh) }, "Kabul Et", cw * 0.045f, true) {
            oc?.answerDraw(true); drawOffered = false; closePanelForce(); onGameMaybeOver()
        }
    }

    private fun drawThemes(canvas: Canvas) {
        val themes = Themes.all
        val cw = areaW * 0.9f
        val pdg = cw * 0.06f
        val gap = cw * 0.035f
        val titleH = cw * 0.11f
        val subH = cw * 0.07f
        val msgH = cw * 0.07f
        val btnH = cw * 0.13f
        val rows = (themes.size + 1) / 2
        val tileW = (cw - pdg * 2f - gap) / 2f
        val fixed = pdg + titleH + subH + msgH + btnH + pdg + gap
        val tileH = min(tileW * 0.8f, (areaH * 0.95f - fixed) / rows - gap)
        val ch = fixed + rows * (tileH + gap)
        val c = beginCard(canvas, cw, ch)
        title(canvas, "Temalar", c.top + pdg + titleH * 0.7f, cw * 0.072f)
        textPaint.textSize = cw * 0.038f
        val info = "Yıldızların: ${profile.stars}"
        val iw = textPaint.measureText(info)
        val sr = textPaint.textSize * 0.48f
        val iy = c.top + pdg + titleH + subH * 0.45f
        val startX = c.centerX() - (iw + sr * 2.6f) / 2f
        drawStar(canvas, startX + sr, iy - textPaint.textSize * 0.34f, sr, Palette.gold)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.textSoft
        canvas.drawText(info, startX + sr * 2.6f, iy, textPaint)
        textPaint.textAlign = Paint.Align.CENTER

        var tileTop = c.top + pdg + titleH + subH + gap * 0.5f
        for ((i, t) in themes.withIndex()) {
            val tl = c.left + pdg + (i % 2) * (tileW + gap)
            val tt = tileTop + (i / 2) * (tileH + gap)
            val r = RectF().apply { set(tl, tt, tl + tileW, tt + tileH) }
            drawThemeTile(canvas, t, r)
            buttons.add(Btn(r) { onThemeTile(t) })
        }
        tileTop += rows * (tileH + gap)
        drawPanelMsg(canvas, tileTop + msgH * 0.5f, cw - pdg * 2f, cw * 0.042f)
        val by = tileTop + msgH
        pill(canvas, RectF().apply { set(c.centerX() - cw * 0.25f, by, c.centerX() + cw * 0.25f, by + btnH) }, "Tamam", cw * 0.05f, true) {
            sounds?.play(Sounds.Fx.TAP); closePanel()
        }
    }

    private fun drawThemeTile(canvas: Canvas, t: Theme, r: RectF) {
        val selectedTheme = t.id == profile.theme.id
        val unlocked = profile.isUnlocked(t)
        val rad = r.width() * 0.08f
        paint.color = Palette.board
        canvas.drawRoundRect(r, rad, rad, paint)
        if (selectedTheme) {
            strokePaint.color = Palette.accent
            strokePaint.strokeWidth = r.width() * 0.022f
            canvas.drawRoundRect(r, rad, rad, strokePaint)
        }
        val inset = r.width() * 0.06f
        val pl = r.left + inset
        val pt = r.top + inset
        val pr = r.right - inset
        val pb = r.top + r.height() * 0.66f
        paint.color = t.background
        tmp.set(pl, pt, pr, pb)
        canvas.drawRoundRect(tmp, rad * 0.7f, rad * 0.7f, paint)
        // Minik tahta: geçici olarak temayı değiştirip çiz
        val saved = Palette.theme
        Palette.theme = t
        val cols = 6
        val rowsN = 3
        val s = min((pr - pl) * 0.9f / cols, (pb - pt) * 0.86f / rowsN)
        val gl = (pl + pr) / 2f - cols * s / 2f
        val gt = (pt + pb) / 2f - rowsN * s / 2f
        for (k in 0 until cols * rowsN) {
            val f = k % cols
            val rr = k / cols
            paint.color = if ((f + rr) % 2 == 0) Palette.lightSquare else Palette.darkSquare
            canvas.drawRect(gl + f * s, gt + rr * s, gl + (f + 1) * s, gt + (rr + 1) * s, paint)
        }
        pieces.draw(canvas, P.KNIGHT, true, gl + s * 1f, gt + s * 0.5f, s * 1.6f)
        pieces.draw(canvas, P.QUEEN, false, gl + s * 3.3f, gt + s * 0.5f, s * 1.6f)
        Palette.theme = saved
        if (!unlocked) {
            paint.color = Palette.board
            paint.alpha = 120
            tmp.set(pl, pt, pr, pb)
            canvas.drawRoundRect(tmp, rad * 0.7f, rad * 0.7f, paint)
            paint.alpha = 255
        }
        val nameY = r.top + r.height() * 0.81f
        val statY = r.top + r.height() * 0.94f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.text
        textPaint.textSize = r.width() * 0.085f
        canvas.drawText(t.name, pl, nameY, textPaint)
        textPaint.textSize = r.width() * 0.065f
        when {
            selectedTheme -> { textPaint.color = Palette.accent; canvas.drawText("Seçili", pl, statY, textPaint) }
            unlocked -> { textPaint.color = Palette.textSoft; canvas.drawText("Kullan", pl, statY, textPaint) }
            else -> {
                val sr = textPaint.textSize * 0.5f
                drawStar(canvas, pl + sr, statY - textPaint.textSize * 0.34f, sr, Palette.gold)
                textPaint.color = if (profile.stars >= t.cost) Palette.gold else Palette.textSoft
                canvas.drawText("${t.cost} ile aç", pl + sr * 2.6f, statY, textPaint)
            }
        }
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun fitText(text: String, maxW: Float, size: Float): Float {
        textPaint.textSize = size
        val w = textPaint.measureText(text)
        return if (w <= maxW || w <= 0f) size else size * maxW / w
    }

    // =====================================================================
    // Panel yönetimi
    // =====================================================================

    private val panelClosable: Boolean
        get() = when (panel) {
            Panel.AI_SETUP, Panel.ONLINE_MENU, Panel.CODE_ENTRY, Panel.THEMES, Panel.RESULT, Panel.CONFIRM -> true
            else -> false
        }

    private fun showPanel(p: Panel) {
        panel = p
        panelAnim?.cancel()
        val from = if (panelT > 0f && p != Panel.NONE) 0.6f else panelT
        panelAnim = animateValue(200) { panelT = from + (1f - from) * it }
        updateBackState()
        invalidate()
    }

    fun closePanel(): Boolean {
        if (panel == Panel.NONE || !panelClosable) return false
        closePanelForce()
        return true
    }

    private fun closePanelForce() {
        panelAnim?.cancel()
        val from = panelT
        panelAnim = animateValue(160, onEnd = { if (panelT <= 0f) panel = Panel.NONE; updateBackState() }) {
            panelT = from * (1f - it)
        }
    }

    private fun updateBackState() {
        onBackStateChanged?.invoke(panel != Panel.NONE || screen == Screen.GAME)
    }

    /** Geri tuşu. */
    fun onBack() {
        when {
            panel != Panel.NONE -> {
                if (panel == Panel.WAITING) {
                    stopOnline(); panel = Panel.ONLINE_MENU; invalidate()
                } else if (panel == Panel.PROMOTION) {
                    pendingPromo = -1; closePanelForce()
                } else closePanel()
            }
            screen == Screen.GAME -> requestMenu()
        }
    }

    private fun onThemeTile(t: Theme) {
        if (t.id == profile.theme.id) return
        val wasUnlocked = profile.isUnlocked(t)
        if (profile.selectTheme(t)) {
            Palette.theme = profile.theme
            if (wasUnlocked) sounds?.play(Sounds.Fx.TAP)
            else {
                sounds?.play(Sounds.Fx.WIN, 0.7f)
                showPanelMsg("${t.name} teması açıldı!")
            }
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onThemeChanged?.invoke()
        } else {
            sounds?.play(Sounds.Fx.ILLEGAL, 0.7f)
            performHapticFeedback(HapticFeedbackConstants.REJECT)
            showPanelMsg("${t.cost - profile.stars} yıldız daha gerekli. Oyun kazanarak topla!", Palette.textSoft)
        }
        invalidate()
    }

    // =====================================================================
    // Oyun akışı
    // =====================================================================

    private fun startAi() {
        sounds?.play(Sounds.Fx.TAP)
        stopOnline()
        val color = if (setupColor == 0) (if (Random.nextBoolean()) 1 else -1) else setupColor
        beginGame(Mode.AI, setupLevel, color)
    }

    private fun startLocal() {
        sounds?.play(Sounds.Fx.TAP)
        stopOnline()
        userFlip = false
        beginGame(Mode.LOCAL, Level.MEDIUM, 1)
    }

    private fun beginGame(mode: Mode, level: Level, color: Int) {
        aiToken++
        thinking = false
        game.start(mode, level, color)
        resetUi()
        screen = Screen.GAME
        panel = Panel.NONE
        panelT = 0f
        updateBackState()
        saveGame()
        maybeAiMove()
        invalidate()
    }

    private fun resetUi() {
        selected = -1
        targets = emptyList()
        dragging = false
        pendingPromo = -1
        animT = 1f
        endHandled = false
        earnedStars = 0
        drawOffered = false
        rematchMe = false
        rematchThem = false
    }

    private fun resumeGame() {
        sounds?.play(Sounds.Fx.TAP)
        screen = Screen.GAME
        updateBackState()
        maybeAiMove()
        invalidate()
    }

    private fun replay() {
        sounds?.play(Sounds.Fx.TAP)
        val color = if (game.mode == Mode.AI && setupColor == 0) -game.myColor else game.myColor
        beginGame(game.mode, game.level, color)
    }

    private fun goMenu() {
        sounds?.play(Sounds.Fx.TAP)
        if (game.mode == Mode.ONLINE) {
            stopOnline()
            game.clear()
        }
        aiToken++
        thinking = false
        screen = Screen.MENU
        panel = Panel.NONE
        panelT = 0f
        selected = -1
        targets = emptyList()
        updateBackState()
        saveGame()
        invalidate()
    }

    private fun requestMenu() {
        if (game.mode == Mode.ONLINE && !game.isOver) {
            confirm("Oyundan Çık", "Çıkarsan oyunu kaybetmiş sayılırsın", "Çık") {
                oc?.resign()
                onGameMaybeOver()
                goMenu()
            }
        } else goMenu()
    }

    private fun confirm(t: String, text: String, yes: String, action: () -> Unit) {
        confirmTitle = t
        confirmText = text
        confirmYes = yes
        confirmAction = action
        showPanel(Panel.CONFIRM)
    }

    private fun confirmResign() {
        confirm("Pes Et", "Oyunu bırakmak istediğine emin misin?", "Pes Et") {
            if (game.mode == Mode.ONLINE) oc?.resign()
            else {
                val loser = if (game.mode == Mode.LOCAL) game.board.side else game.myColor
                game.result = if (loser == 1) Result.WHITE_RESIGN else Result.BLACK_RESIGN
            }
            aiToken++
            thinking = false
            onGameMaybeOver()
        }
    }

    private fun undo() {
        if (!game.canUndo || thinking) return
        game.undo()
        selected = -1
        targets = emptyList()
        animT = 1f
        sounds?.play(Sounds.Fx.MOVE, 0.6f)
        saveGame()
        invalidate()
    }

    private fun offerDraw() {
        oc?.offerDraw()
        sounds?.play(Sounds.Fx.TAP)
        showBanner("Beraberlik teklif edildi")
    }

    private fun requestRematch() {
        sounds?.play(Sounds.Fx.TAP)
        rematchMe = true
        oc?.rematch()
        invalidate()
    }

    /** Hamle yapıldıktan sonra ses, animasyon, sonuç kontrolü. */
    private fun afterMove(m: Int, captured: Boolean, animate: Boolean) {
        val to = Mv.to(m)
        if (animate) {
            animFrom = Mv.from(m)
            animTo = to
            animT = 0f
            animateValue(170) { animT = it }
        } else animT = 1f
        when {
            game.board.inCheck() -> sounds?.play(Sounds.Fx.CHECK)
            captured -> sounds?.play(Sounds.Fx.CAPTURE)
            else -> sounds?.play(Sounds.Fx.MOVE)
        }
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        saveGame()
        onGameMaybeOver()
        maybeAiMove()
        invalidate()
    }

    private fun onGameMaybeOver() {
        if (!game.isOver || endHandled) {
            invalidate()
            return
        }
        endHandled = true
        selected = -1
        targets = emptyList()
        val outcome = outcomeFor(game.result)
        earnedStars = profile.onGameEnd(game.mode, game.level, outcome)
        saveGame()
        postDelayed({
            if (game.mode == Mode.LOCAL || outcome >= 0) sounds?.play(if (outcome == 0 && game.mode != Mode.LOCAL) Sounds.Fx.NOTIFY else Sounds.Fx.WIN)
            else sounds?.play(Sounds.Fx.LOSE)
            if (screen == Screen.GAME && game.isOver) showPanel(Panel.RESULT)
        }, 650)
        invalidate()
    }

    private fun maybeAiMove() {
        if (!game.aiTurn || thinking) return
        thinking = true
        val token = ++aiToken
        val snapshot = game.board.copy()
        val level = game.level
        Thread {
            val m = try { engine.bestMove(snapshot, level) } catch (e: Exception) { 0 }
            post {
                if (token != aiToken) return@post
                thinking = false
                if (m != 0 && game.aiTurn) {
                    val cap = game.board.sq[Mv.to(m)] != 0 || Mv.flag(m) == Mv.EP
                    if (game.apply(m)) afterMove(m, cap, true)
                }
                invalidate()
            }
        }.start()
        invalidate()
    }

    private fun trySelect(s: Int): Boolean {
        val p = game.board.sq[s]
        if (p == 0 || (p > 0) != (game.board.side > 0)) return false
        selected = s
        targets = game.board.legalMoves().filter { Mv.from(it) == s }.map { Mv.to(it) }.distinct()
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        return true
    }

    /** Seçili taşı hedef kareye oynatmayı dener. */
    private fun tryMove(to: Int, animate: Boolean): Boolean {
        val from = selected
        if (from < 0 || to !in targets) return false
        val cands = game.board.legalMoves().filter { Mv.from(it) == from && Mv.to(it) == to }
        if (cands.isEmpty()) return false
        if (cands.size > 1) {
            // Terfi seçimi
            pendingPromo = from or (to shl 6)
            showPanel(Panel.PROMOTION)
            return true
        }
        playMove(cands[0], animate)
        return true
    }

    private fun finishPromotion(type: Int) {
        val from = pendingPromo and 63
        val to = (pendingPromo shr 6) and 63
        pendingPromo = -1
        closePanelForce()
        val m = game.board.legalMoves().firstOrNull { Mv.from(it) == from && Mv.to(it) == to && Mv.promo(it) == type } ?: return
        playMove(m, false)
    }

    private fun playMove(m: Int, animate: Boolean) {
        val cap = game.board.sq[Mv.to(m)] != 0 || Mv.flag(m) == Mv.EP
        selected = -1
        targets = emptyList()
        if (!game.apply(m)) return
        if (game.mode == Mode.ONLINE) oc?.sendMoves()
        afterMove(m, cap, animate)
    }

    // =====================================================================
    // Dokunma
    // =====================================================================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (panel != Panel.NONE) {
                    if (panelT < 0.6f) return true
                    for (b in buttons.reversed()) {
                        if (b.rect.contains(x, y)) { performClick(); b.action(); invalidate(); return true }
                    }
                    if (!panelCard.contains(x, y)) {
                        if (panel == Panel.PROMOTION) { pendingPromo = -1; closePanelForce() }
                        else if (panelClosable) { sounds?.play(Sounds.Fx.TAP); closePanel() }
                    }
                    return true
                }
                // Üst çubuk
                if (screen == Screen.GAME && hits(homeRect, x, y)) { performClick(); requestMenu(); return true }
                val sRect = if (screen == Screen.GAME) soundRect else homeRect
                if (hits(sRect, x, y)) {
                    performClick()
                    profile.soundOn = !profile.soundOn
                    sounds?.enabled = profile.soundOn
                    profile.save()
                    sounds?.play(Sounds.Fx.TAP)
                    invalidate()
                    return true
                }
                if (hits(themeRect, x, y)) { performClick(); sounds?.play(Sounds.Fx.TAP); panelMsg = null; showPanel(Panel.THEMES); return true }
                for (b in buttons.reversed()) {
                    if (b.rect.contains(x, y)) { performClick(); b.action(); invalidate(); return true }
                }
                if (screen != Screen.GAME || !game.canMove || thinking) return true
                val s = squareAt(x, y)
                if (s < 0) {
                    selected = -1; targets = emptyList(); invalidate(); return true
                }
                if (selected >= 0 && s in targets) {
                    performClick()
                    tryMove(s, true)
                    return true
                }
                if (trySelect(s)) {
                    dragging = true
                    dragMoved = false
                    dragX = x
                    dragY = y
                    sounds?.play(Sounds.Fx.TAP, 0.5f)
                } else {
                    selected = -1
                    targets = emptyList()
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                if (!dragMoved && (abs(x - dragX) > sqSize * 0.2f || abs(y - dragY) > sqSize * 0.2f)) dragMoved = true
                dragX = x
                dragY = y
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                if (dragMoved && event.actionMasked == MotionEvent.ACTION_UP) {
                    val s = squareAt(x, y - sqSize * 0.45f).let { if (it < 0) squareAt(x, y) else it }
                    if (s >= 0 && s != selected) {
                        performClick()
                        if (!tryMove(s, false)) {
                            sounds?.play(Sounds.Fx.ILLEGAL, 0.6f)
                        }
                    }
                }
                dragMoved = false
                invalidate()
            }
        }
        return true
    }

    private fun hits(r: RectF, x: Float, y: Float): Boolean {
        hit.set(r)
        hit.inset(-r.width() * 0.15f, -r.height() * 0.2f)
        return hit.contains(x, y)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    // =====================================================================
    // Online
    // =====================================================================

    private val listener = object : OnlineChess.Listener {
        override fun onWaiting(code: String?) {
            waitingCode = code
            waitingText = if (code != null) "Rakip bekleniyor..." else "Rakip aranıyor..."
            if (panel != Panel.WAITING) showPanel(Panel.WAITING)
            prefs?.edit()?.putString("online_code", oc?.code ?: "")?.apply()
            invalidate()
        }

        override fun onStart() {
            prefs?.edit()?.putString("online_code", oc?.code ?: "")?.apply()
            resetUi()
            endHandled = game.isOver
            screen = Screen.GAME
            panel = Panel.NONE
            panelT = 0f
            updateBackState()
            sounds?.play(Sounds.Fx.NOTIFY)
            showBanner(if (game.myColor == 1) "Rakip geldi! Beyazsın" else "Rakip geldi! Siyahsın")
            invalidate()
        }

        override fun onRemoteMove() {
            val m = game.lastMove
            if (m != 0 && game.moves.isNotEmpty()) {
                selected = -1
                targets = emptyList()
                val capturedSomething = game.sans.lastOrNull()?.contains('x') == true
                afterMove(m, capturedSomething, true)
            }
        }

        override fun onResult() {
            onGameMaybeOver()
        }

        override fun onDrawOffer(offered: Boolean) {
            if (offered && !drawOffered) {
                drawOffered = true
                sounds?.play(Sounds.Fx.NOTIFY)
                showPanel(Panel.DRAW_OFFER)
            } else if (!offered && drawOffered) {
                drawOffered = false
                if (panel == Panel.DRAW_OFFER) closePanelForce()
            }
        }

        override fun onRematch(me: Boolean, them: Boolean) {
            if (them && !rematchThem) {
                sounds?.play(Sounds.Fx.NOTIFY)
                showBanner("Rakibin rövanş istiyor")
            }
            rematchMe = me
            rematchThem = them
            invalidate()
        }

        override fun onConnection(ok: Boolean, opponentSilentMs: Long) {
            val changed = ok != netOk || (opponentSilentMs > 15_000) != (opponentSilent > 15_000) ||
                (opponentSilentMs > 15_000 && opponentSilentMs / 1000 != opponentSilent / 1000)
            netOk = ok
            opponentSilent = if (ok) opponentSilentMs else opponentSilent
            if (changed) invalidate()
        }

        override fun onFail(message: String) {
            stopOnline()
            if (panel == Panel.WAITING || panel == Panel.NONE) {
                panel = if (screen == Screen.MENU || !game.active) Panel.ONLINE_MENU else Panel.NONE
                panelT = 1f
            }
            showPanelMsg(message, Palette.errorColor)
            updateBackState()
            invalidate()
        }

        override fun onRoomGone() {
            stopOnline()
            if (!game.isOver) showBanner("Oda kapandı")
            invalidate()
        }
    }

    private fun startOnline(start: (OnlineChess) -> Unit) {
        stopOnline()
        val o = Online(FirebaseDb(Config.FIREBASE_URL), Config.GAME_KEY, profile.playerId)
        val c = OnlineChess(o, game, { r -> post(r) }, listener)
        oc = c
        netOk = true
        opponentSilent = 0
        start(c)
    }

    private fun stopOnline() {
        oc?.leave()
        oc = null
        prefs?.edit()?.remove("online_code")?.apply()
    }

    private fun hostRoom() {
        waitingCode = null
        waitingText = "Oda kuruluyor..."
        showPanel(Panel.WAITING)
        startOnline { it.host() }
    }

    private fun joinRoom(code: String) {
        waitingCode = null
        waitingText = "Odaya bağlanılıyor..."
        showPanel(Panel.WAITING)
        startOnline { it.join(code) }
    }

    private fun randomMatch() {
        waitingCode = null
        waitingText = "Rakip aranıyor..."
        showPanel(Panel.WAITING)
        startOnline { it.random() }
    }

    fun onHostDestroy() {
        // Uygulama kapanırken online oyunu bırakma: geri dönülebilsin
        aiToken++
    }

    // =====================================================================
    // Kayıt ve yardımcılar
    // =====================================================================

    private fun saveGame() {
        prefs?.let { game.save(it) }
    }

    private fun animateValue(
        duration: Long,
        interpolator: TimeInterpolator = DecelerateInterpolator(),
        startDelay: Long = 0L,
        onEnd: (() -> Unit)? = null,
        update: (Float) -> Unit
    ): ValueAnimator {
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = duration
        anim.startDelay = startDelay
        anim.interpolator = interpolator
        anim.addUpdateListener {
            update(it.animatedValue as Float)
            invalidate()
        }
        if (onEnd != null) {
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onEnd()
                    invalidate()
                }
            })
        }
        anim.start()
        return anim
    }
}
