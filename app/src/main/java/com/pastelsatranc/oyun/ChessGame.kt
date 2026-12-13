package com.pastelsatranc.oyun

import android.content.SharedPreferences

enum class Mode { AI, LOCAL, ONLINE }

/** Bir oyunun durumu: tahta, hamle geçmişi, mod ve sonuç. */
class ChessGame {
    var mode = Mode.LOCAL
        private set
    var level = Level.MEDIUM
        private set
    /** Oyuncunun rengi (1 beyaz, -1 siyah). İki kişilik modda 1. */
    var myColor = 1
        private set
    val board = Board()
    val moves = ArrayList<String>()
    val sans = ArrayList<String>()
    var result = Result.NONE
    var lastMove = 0
        private set
    var active = false
        private set

    fun start(mode: Mode, level: Level, myColor: Int) {
        this.mode = mode
        this.level = level
        this.myColor = myColor
        board.load(Board.START)
        moves.clear()
        sans.clear()
        result = Result.NONE
        lastMove = 0
        active = true
    }

    fun clear() {
        active = false
    }

    val isOver: Boolean get() = result != Result.NONE
    val aiTurn: Boolean get() = active && !isOver && mode == Mode.AI && board.side != myColor
    val canMove: Boolean
        get() = active && !isOver && (mode == Mode.LOCAL || board.side == myColor)

    /** Yasal hamleyi uygular, SAN kaydeder, sonucu günceller. */
    fun apply(m: Int): Boolean {
        if (isOver) return false
        val san = board.san(m)
        if (!board.make(m)) return false
        moves.add(Mv.uci(m))
        sans.add(san)
        lastMove = m
        result = board.result()
        return true
    }

    fun applyUci(u: String): Boolean {
        val m = board.findMove(u) ?: return false
        return apply(m)
    }

    /** Hamle listesini baştan uygular (online eşitleme ve geri alma için). */
    fun rebuild(list: List<String>) {
        board.load(Board.START)
        moves.clear()
        sans.clear()
        result = Result.NONE
        lastMove = 0
        for (u in list) if (!applyUci(u)) break
    }

    val canUndo: Boolean
        get() = active && mode != Mode.ONLINE && moves.isNotEmpty() &&
            (mode == Mode.LOCAL || moves.size >= (if (myColor == 1) 1 else 2))

    /** Bilgisayara karşı: oyuncunun son hamlesine kadar geri alır. İki kişilik: tek hamle. */
    fun undo() {
        if (!canUndo) return
        val list = ArrayList(moves)
        if (mode == Mode.AI) {
            list.removeAt(list.size - 1)
            // Sıra tekrar oyuncuya gelene kadar geri al
            if (list.size % 2 != (if (myColor == 1) 0 else 1) && list.isNotEmpty()) list.removeAt(list.size - 1)
        } else list.removeAt(list.size - 1)
        rebuild(list)
    }

    /** Alınan taşlar: color rengindeki oyuncunun aldığı rakip taşları (tür listesi). */
    fun captured(color: Int): List<Int> {
        val start = intArrayOf(0, 8, 2, 2, 2, 1, 1)
        val count = IntArray(7)
        for (p in board.sq) if (p != 0 && (p > 0) == (color < 0)) count[kotlin.math.abs(p)]++
        val res = ArrayList<Int>()
        for (t in intArrayOf(P.QUEEN, P.ROOK, P.BISHOP, P.KNIGHT, P.PAWN)) {
            // Terfi edilen taşlar fazla görünebilir; negatifse 0 say
            repeat(maxOf(0, start[t] - count[t])) { res.add(t) }
        }
        return res
    }

    /** Taş üstünlüğü (beyaz açısından). */
    fun materialDiff(): Int {
        val v = intArrayOf(0, 1, 3, 3, 5, 9, 0)
        var s = 0
        for (p in board.sq) if (p != 0) s += if (p > 0) v[p] else -v[-p]
        return s
    }

    // ---------------- Kayıt (online oyunlar ayrı tutulur) ----------------

    fun save(p: SharedPreferences) {
        p.edit()
            .putBoolean("c_active", active && mode != Mode.ONLINE)
            .putString("c_mode", mode.name)
            .putString("c_level", level.name)
            .putInt("c_color", myColor)
            .putString("c_moves", moves.joinToString(" "))
            .putString("c_result", result.name)
            .apply()
    }

    fun load(p: SharedPreferences): Boolean {
        if (!p.getBoolean("c_active", false)) return false
        return try {
            mode = Mode.valueOf(p.getString("c_mode", "LOCAL")!!)
            level = Level.valueOf(p.getString("c_level", "MEDIUM")!!)
            myColor = p.getInt("c_color", 1)
            val list = p.getString("c_moves", "")!!.split(" ").filter { it.isNotBlank() }
            rebuild(list)
            val r = Result.valueOf(p.getString("c_result", "NONE")!!)
            if (result == Result.NONE) result = r
            active = true
            true
        } catch (e: Exception) {
            false
        }
    }
}
