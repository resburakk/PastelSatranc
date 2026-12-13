package com.pastelsatranc.oyun

import kotlin.random.Random

/**
 * Satranç kuralları. Kare numarası: sıra*8 + sütun (a1 = 0, h8 = 63).
 * Taşlar: beyaz pozitif, siyah negatif. 1 piyon, 2 at, 3 fil, 4 kale, 5 vezir, 6 şah.
 * Hamle (Int): from | to<<6 | terfi<<12 | bayrak<<16
 */
object P {
    const val PAWN = 1
    const val KNIGHT = 2
    const val BISHOP = 3
    const val ROOK = 4
    const val QUEEN = 5
    const val KING = 6
}

object Mv {
    const val EP = 1
    const val CASTLE = 2
    const val DOUBLE = 4

    fun make(from: Int, to: Int, promo: Int = 0, flag: Int = 0) = from or (to shl 6) or (promo shl 12) or (flag shl 16)
    fun from(m: Int) = m and 63
    fun to(m: Int) = (m shr 6) and 63
    fun promo(m: Int) = (m shr 12) and 7
    fun flag(m: Int) = (m shr 16) and 7

    fun uci(m: Int): String {
        val s = sq(from(m)) + sq(to(m))
        return when (promo(m)) {
            P.KNIGHT -> s + "n"
            P.BISHOP -> s + "b"
            P.ROOK -> s + "r"
            P.QUEEN -> s + "q"
            else -> s
        }
    }

    fun sq(i: Int) = "${'a' + (i % 8)}${i / 8 + 1}"
    fun parseSq(s: String) = (s[1] - '1') * 8 + (s[0] - 'a')
}

enum class Result(val text: String) {
    NONE(""),
    WHITE_MATE("Şah mat! Beyaz kazandı"),
    BLACK_MATE("Şah mat! Siyah kazandı"),
    STALEMATE("Pat, berabere"),
    REPETITION("Üç kez tekrar, berabere"),
    FIFTY("50 hamle kuralı, berabere"),
    MATERIAL("Yetersiz taş, berabere"),
    WHITE_RESIGN("Beyaz pes etti, Siyah kazandı"),
    BLACK_RESIGN("Siyah pes etti, Beyaz kazandı"),
    WHITE_LEFT("Beyaz oyundan ayrıldı, Siyah kazandı"),
    BLACK_LEFT("Siyah oyundan ayrıldı, Beyaz kazandı"),
    AGREED("Anlaşmalı beraberlik");

    /** 1 beyaz kazandı, -1 siyah kazandı, 0 berabere */
    val winner: Int
        get() = when (this) {
            WHITE_MATE, BLACK_RESIGN, BLACK_LEFT -> 1
            BLACK_MATE, WHITE_RESIGN, WHITE_LEFT -> -1
            else -> 0
        }
}

class Board {
    val sq = IntArray(64)
    var side = 1
    /** Rok hakları: 1 beyaz kısa, 2 beyaz uzun, 4 siyah kısa, 8 siyah uzun */
    var castling = 15
    var ep = -1
    var halfmove = 0
    var fullmove = 1
    var hash = 0L
        private set

    private class Undo(val move: Int, val captured: Int, val castling: Int, val ep: Int, val halfmove: Int, val hash: Long)
    private val undos = ArrayList<Undo>(256)
    /** Oyun boyunca konum özetleri (tekrar kontrolü için) */
    val history = ArrayList<Long>(256)

    companion object {
        const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        private val Z_PIECE = Array(13) { LongArray(64) }
        private val Z_CASTLE = LongArray(16)
        private val Z_EP = LongArray(8)
        private var Z_SIDE = 0L

        init {
            val r = Random(20261213)
            for (p in 0 until 13) for (s in 0 until 64) Z_PIECE[p][s] = r.nextLong()
            for (i in 0 until 16) Z_CASTLE[i] = r.nextLong()
            for (i in 0 until 8) Z_EP[i] = r.nextLong()
            Z_SIDE = r.nextLong()
        }

        private val KNIGHT_D = intArrayOf(-17, -15, -10, -6, 6, 10, 15, 17)
        private val KING_D = intArrayOf(-9, -8, -7, -1, 1, 7, 8, 9)
        private val DIAG = intArrayOf(-9, -7, 7, 9)
        private val ORTH = intArrayOf(-8, -1, 1, 8)

        /** Rok haklarını güncelleyen maske: bir kareden/kareye taş giderse ilgili hak kaybolur */
        private val CASTLE_MASK = IntArray(64) { 15 }.also {
            it[0] = 15 and 2.inv()   // a1
            it[7] = 15 and 1.inv()   // h1
            it[4] = 15 and 3.inv()   // e1
            it[56] = 15 and 8.inv()  // a8
            it[63] = 15 and 4.inv()  // h8
            it[60] = 15 and 12.inv() // e8
        }

        fun fileOf(s: Int) = s and 7
        fun rankOf(s: Int) = s shr 3
    }

    init {
        load(START)
    }

    private fun zp(piece: Int, s: Int) = Z_PIECE[piece + 6][s]

    fun computeHash(): Long {
        var h = 0L
        for (s in 0 until 64) if (sq[s] != 0) h = h xor zp(sq[s], s)
        h = h xor Z_CASTLE[castling]
        if (ep >= 0) h = h xor Z_EP[fileOf(ep)]
        if (side == -1) h = h xor Z_SIDE
        return h
    }

    fun load(fen: String) {
        sq.fill(0)
        val parts = fen.trim().split(" ")
        var r = 7
        var f = 0
        for (ch in parts[0]) {
            when {
                ch == '/' -> { r--; f = 0 }
                ch.isDigit() -> f += ch - '0'
                else -> {
                    val t = when (ch.lowercaseChar()) {
                        'p' -> P.PAWN; 'n' -> P.KNIGHT; 'b' -> P.BISHOP
                        'r' -> P.ROOK; 'q' -> P.QUEEN; else -> P.KING
                    }
                    sq[r * 8 + f] = if (ch.isUpperCase()) t else -t
                    f++
                }
            }
        }
        side = if (parts.getOrNull(1) == "b") -1 else 1
        castling = 0
        val c = parts.getOrNull(2) ?: "-"
        if ('K' in c) castling = castling or 1
        if ('Q' in c) castling = castling or 2
        if ('k' in c) castling = castling or 4
        if ('q' in c) castling = castling or 8
        val e = parts.getOrNull(3) ?: "-"
        ep = if (e == "-") -1 else Mv.parseSq(e)
        halfmove = parts.getOrNull(4)?.toIntOrNull() ?: 0
        fullmove = parts.getOrNull(5)?.toIntOrNull() ?: 1
        undos.clear()
        hash = computeHash()
        history.clear()
        history.add(hash)
    }

    fun copy(): Board {
        val b = Board()
        System.arraycopy(sq, 0, b.sq, 0, 64)
        b.side = side; b.castling = castling; b.ep = ep
        b.halfmove = halfmove; b.fullmove = fullmove
        b.hash = hash
        b.history.clear(); b.history.addAll(history)
        return b
    }

    fun kingSq(color: Int): Int {
        val k = P.KING * color
        for (s in 0 until 64) if (sq[s] == k) return s
        return -1
    }

    /** s karesi 'by' rengi tarafından saldırı altında mı? */
    fun attacked(s: Int, by: Int): Boolean {
        val f = fileOf(s)
        // Piyon
        val pr = if (by == 1) s - 8 else s + 8
        if (pr in 0..63) {
            if (f > 0 && sq[pr - 1] == P.PAWN * by) return true
            if (f < 7 && sq[pr + 1] == P.PAWN * by) return true
        }
        // At
        for (d in KNIGHT_D) {
            val t = s + d
            if (t !in 0..63 || kotlin.math.abs(fileOf(t) - f) > 2) continue
            if (sq[t] == P.KNIGHT * by) return true
        }
        // Şah
        for (d in KING_D) {
            val t = s + d
            if (t !in 0..63 || kotlin.math.abs(fileOf(t) - f) > 1) continue
            if (sq[t] == P.KING * by) return true
        }
        // Çapraz
        for (d in DIAG) {
            var t = s
            while (true) {
                val pf = fileOf(t)
                t += d
                if (t !in 0..63 || kotlin.math.abs(fileOf(t) - pf) != 1) break
                val p = sq[t]
                if (p != 0) {
                    if (p == P.BISHOP * by || p == P.QUEEN * by) return true
                    break
                }
            }
        }
        // Düz
        for (d in ORTH) {
            var t = s
            while (true) {
                val pf = fileOf(t)
                t += d
                if (t !in 0..63) break
                if ((d == 1 || d == -1) && kotlin.math.abs(fileOf(t) - pf) != 1) break
                val p = sq[t]
                if (p != 0) {
                    if (p == P.ROOK * by || p == P.QUEEN * by) return true
                    break
                }
            }
        }
        return false
    }

    fun inCheck(color: Int = side): Boolean {
        val k = kingSq(color)
        return k >= 0 && attacked(k, -color)
    }

    /** Sözde-yasal hamleler (şahı açıkta bırakanlar dahil). capturesOnly: yalnızca alma ve terfi. */
    fun pseudoMoves(out: IntArray, capturesOnly: Boolean = false): Int {
        var n = 0
        val us = side
        for (s in 0 until 64) {
            val p = sq[s]
            if (p == 0 || (p > 0) != (us > 0)) continue
            val t = kotlin.math.abs(p)
            val f = fileOf(s)
            when (t) {
                P.PAWN -> {
                    val dir = 8 * us
                    val startRank = if (us == 1) 1 else 6
                    val promoRank = if (us == 1) 7 else 0
                    val one = s + dir
                    if (one in 0..63 && sq[one] == 0) {
                        if (rankOf(one) == promoRank) {
                            for (pr in intArrayOf(P.QUEEN, P.KNIGHT, P.ROOK, P.BISHOP)) out[n++] = Mv.make(s, one, pr)
                        } else if (!capturesOnly) {
                            out[n++] = Mv.make(s, one)
                            val two = one + dir
                            if (rankOf(s) == startRank && sq[two] == 0) out[n++] = Mv.make(s, two, 0, Mv.DOUBLE)
                        }
                    }
                    for (df in intArrayOf(-1, 1)) {
                        if (f + df !in 0..7) continue
                        val c = s + dir + df
                        if (c !in 0..63) continue
                        val q = sq[c]
                        if (q != 0 && (q > 0) != (us > 0)) {
                            if (rankOf(c) == promoRank) {
                                for (pr in intArrayOf(P.QUEEN, P.KNIGHT, P.ROOK, P.BISHOP)) out[n++] = Mv.make(s, c, pr)
                            } else out[n++] = Mv.make(s, c)
                        } else if (c == ep) {
                            out[n++] = Mv.make(s, c, 0, Mv.EP)
                        }
                    }
                }
                P.KNIGHT, P.KING -> {
                    val ds = if (t == P.KNIGHT) KNIGHT_D else KING_D
                    val maxDf = if (t == P.KNIGHT) 2 else 1
                    for (d in ds) {
                        val to = s + d
                        if (to !in 0..63 || kotlin.math.abs(fileOf(to) - f) > maxDf) continue
                        val q = sq[to]
                        if (q == 0) { if (!capturesOnly) out[n++] = Mv.make(s, to) }
                        else if ((q > 0) != (us > 0)) out[n++] = Mv.make(s, to)
                    }
                    if (t == P.KING && !capturesOnly) n = castleMoves(s, out, n)
                }
                else -> {
                    val dirs = when (t) {
                        P.BISHOP -> DIAG
                        P.ROOK -> ORTH
                        else -> KING_D
                    }
                    for (d in dirs) {
                        var to = s
                        while (true) {
                            val pf = fileOf(to)
                            to += d
                            if (to !in 0..63 || kotlin.math.abs(fileOf(to) - pf) > 1) break
                            val q = sq[to]
                            if (q == 0) {
                                if (!capturesOnly) out[n++] = Mv.make(s, to)
                            } else {
                                if ((q > 0) != (us > 0)) out[n++] = Mv.make(s, to)
                                break
                            }
                        }
                    }
                }
            }
        }
        return n
    }

    private fun castleMoves(k: Int, out: IntArray, start: Int): Int {
        var n = start
        val us = side
        if (us == 1 && k == 4) {
            if (castling and 1 != 0 && sq[5] == 0 && sq[6] == 0 && sq[7] == P.ROOK &&
                !attacked(4, -1) && !attacked(5, -1) && !attacked(6, -1)) out[n++] = Mv.make(4, 6, 0, Mv.CASTLE)
            if (castling and 2 != 0 && sq[3] == 0 && sq[2] == 0 && sq[1] == 0 && sq[0] == P.ROOK &&
                !attacked(4, -1) && !attacked(3, -1) && !attacked(2, -1)) out[n++] = Mv.make(4, 2, 0, Mv.CASTLE)
        } else if (us == -1 && k == 60) {
            if (castling and 4 != 0 && sq[61] == 0 && sq[62] == 0 && sq[63] == -P.ROOK &&
                !attacked(60, 1) && !attacked(61, 1) && !attacked(62, 1)) out[n++] = Mv.make(60, 62, 0, Mv.CASTLE)
            if (castling and 8 != 0 && sq[59] == 0 && sq[58] == 0 && sq[57] == 0 && sq[56] == -P.ROOK &&
                !attacked(60, 1) && !attacked(59, 1) && !attacked(58, 1)) out[n++] = Mv.make(60, 58, 0, Mv.CASTLE)
        }
        return n
    }

    /** Hamleyi yapar. Hamle şahı açıkta bırakıyorsa geri alır ve false döner. */
    fun make(m: Int): Boolean {
        val from = Mv.from(m)
        val to = Mv.to(m)
        val flag = Mv.flag(m)
        val piece = sq[from]
        var captured = sq[to]
        undos.add(Undo(m, captured, castling, ep, halfmove, hash))

        var h = hash
        h = h xor Z_CASTLE[castling]
        if (ep >= 0) h = h xor Z_EP[fileOf(ep)]

        h = h xor zp(piece, from)
        if (captured != 0) h = h xor zp(captured, to)
        sq[from] = 0
        var placed = piece
        if (Mv.promo(m) != 0) placed = Mv.promo(m) * side
        sq[to] = placed
        h = h xor zp(placed, to)

        if (flag == Mv.EP) {
            val cs = to - 8 * side
            captured = sq[cs]
            h = h xor zp(captured, cs)
            sq[cs] = 0
            undos[undos.size - 1] = Undo(m, captured, castling, ep, halfmove, hash)
        } else if (flag == Mv.CASTLE) {
            val (rf, rt) = when (to) {
                6 -> 7 to 5
                2 -> 0 to 3
                62 -> 63 to 61
                else -> 56 to 59
            }
            val rook = sq[rf]
            h = h xor zp(rook, rf) xor zp(rook, rt)
            sq[rt] = rook
            sq[rf] = 0
        }

        castling = castling and CASTLE_MASK[from] and CASTLE_MASK[to]
        ep = if (flag == Mv.DOUBLE) (from + to) / 2 else -1
        halfmove = if (kotlin.math.abs(piece) == P.PAWN || captured != 0) 0 else halfmove + 1
        if (side == -1) fullmove++

        h = h xor Z_CASTLE[castling]
        if (ep >= 0) h = h xor Z_EP[fileOf(ep)]
        h = h xor Z_SIDE
        hash = h
        side = -side
        history.add(hash)

        if (inCheck(-side)) {
            unmake()
            return false
        }
        return true
    }

    fun unmake() {
        val u = undos.removeAt(undos.size - 1)
        history.removeAt(history.size - 1)
        side = -side
        val m = u.move
        val from = Mv.from(m)
        val to = Mv.to(m)
        val flag = Mv.flag(m)
        var piece = sq[to]
        if (Mv.promo(m) != 0) piece = P.PAWN * side
        sq[from] = piece
        if (flag == Mv.EP) {
            sq[to] = 0
            sq[to - 8 * side] = u.captured
        } else {
            sq[to] = u.captured
        }
        if (flag == Mv.CASTLE) {
            val (rf, rt) = when (to) {
                6 -> 7 to 5
                2 -> 0 to 3
                62 -> 63 to 61
                else -> 56 to 59
            }
            sq[rf] = sq[rt]
            sq[rt] = 0
        }
        castling = u.castling
        ep = u.ep
        halfmove = u.halfmove
        if (side == -1) fullmove--
        hash = u.hash
    }

    /** Yasal hamlelerin listesi. */
    fun legalMoves(): List<Int> {
        val buf = IntArray(256)
        val n = pseudoMoves(buf)
        val res = ArrayList<Int>(n)
        for (i in 0 until n) {
            if (make(buf[i])) {
                unmake()
                res.add(buf[i])
            }
        }
        return res
    }

    fun hasLegalMove(): Boolean {
        val buf = IntArray(256)
        val n = pseudoMoves(buf)
        for (i in 0 until n) {
            if (make(buf[i])) {
                unmake()
                return true
            }
        }
        return false
    }

    fun repetitions(): Int {
        var c = 0
        val h = hash
        // Yalnızca geri dönüşsüz hamleden sonraki konumlar tekrarlanabilir
        val start = maxOf(0, history.size - 1 - halfmove)
        for (i in start until history.size) if (history[i] == h) c++
        return c
    }

    fun insufficientMaterial(): Boolean {
        var minors = 0
        val bishopColors = mutableListOf<Int>()
        for (s in 0 until 64) {
            val t = kotlin.math.abs(sq[s])
            when (t) {
                0, P.KING -> {}
                P.KNIGHT -> minors++
                P.BISHOP -> { minors++; bishopColors.add((fileOf(s) + rankOf(s)) % 2) }
                else -> return false
            }
        }
        if (minors <= 1) return true
        // Yalnızca aynı renk karelerde filler
        return minors == bishopColors.size && bishopColors.distinct().size == 1
    }

    /** Oyunun durumu (hamle sırasındaki taraf için). */
    fun result(): Result {
        if (!hasLegalMove()) {
            return if (inCheck()) (if (side == 1) Result.BLACK_MATE else Result.WHITE_MATE) else Result.STALEMATE
        }
        if (halfmove >= 100) return Result.FIFTY
        if (repetitions() >= 3) return Result.REPETITION
        if (insufficientMaterial()) return Result.MATERIAL
        return Result.NONE
    }

    /** UCI metninden yasal hamleyi bulur. */
    fun findMove(uci: String): Int? {
        if (uci.length < 4) return null
        val from = Mv.parseSq(uci.substring(0, 2))
        val to = Mv.parseSq(uci.substring(2, 4))
        val promo = when (uci.getOrNull(4)) {
            'q' -> P.QUEEN; 'r' -> P.ROOK; 'b' -> P.BISHOP; 'n' -> P.KNIGHT; else -> 0
        }
        return legalMoves().firstOrNull { Mv.from(it) == from && Mv.to(it) == to && Mv.promo(it) == promo }
    }

    /** Hamlenin kısa yazımı (ör. Nf3, exd5, O-O, e8=Q+). */
    fun san(m: Int): String {
        val from = Mv.from(m)
        val to = Mv.to(m)
        val piece = kotlin.math.abs(sq[from])
        val sb = StringBuilder()
        if (Mv.flag(m) == Mv.CASTLE) {
            sb.append(if (Board.fileOf(to) == 6) "O-O" else "O-O-O")
        } else {
            val capture = sq[to] != 0 || Mv.flag(m) == Mv.EP
            if (piece == P.PAWN) {
                if (capture) sb.append('a' + fileOf(from)).append('x')
                sb.append(Mv.sq(to))
                if (Mv.promo(m) != 0) sb.append('=').append("PNBRQK"[Mv.promo(m) - 1])
            } else {
                sb.append("PNBRQK"[piece - 1])
                val others = legalMoves().filter {
                    it != m && Mv.to(it) == to && kotlin.math.abs(sq[Mv.from(it)]) == piece
                }
                if (others.isNotEmpty()) {
                    val sameFile = others.any { fileOf(Mv.from(it)) == fileOf(from) }
                    val sameRank = others.any { rankOf(Mv.from(it)) == rankOf(from) }
                    if (!sameFile) sb.append('a' + fileOf(from))
                    else if (!sameRank) sb.append('1' + rankOf(from))
                    else sb.append(Mv.sq(from))
                }
                if (capture) sb.append('x')
                sb.append(Mv.sq(to))
            }
        }
        if (make(m)) {
            if (inCheck()) sb.append(if (hasLegalMove()) "+" else "#")
            unmake()
        }
        return sb.toString()
    }
}
