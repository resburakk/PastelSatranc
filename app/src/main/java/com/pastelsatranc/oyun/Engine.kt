package com.pastelsatranc.oyun

import kotlin.math.abs
import kotlin.random.Random

/** Bilgisayar rakip seviyeleri. */
enum class Level(val label: String, val depth: Int, val timeMs: Long, val noise: Int, val stars: Int) {
    EASY("Kolay", 1, 300, 120, 1),
    MEDIUM("Orta", 2, 700, 35, 2),
    HARD("Zor", 4, 1500, 8, 3),
    EXPERT("Uzman", 6, 3000, 0, 5);
}

/** Alfa-beta arama ile hamle seçen basit satranç motoru. */
class Engine(private val rnd: Random = Random.Default) {

    companion object {
        private val VALUE = intArrayOf(0, 100, 320, 330, 500, 900, 0)
        private const val MATE = 100000
        private const val INF = 1000000

        // Konum tabloları (beyaz açısından, a8..h8 ilk satır olacak şekilde yazılmıştır)
        private val PST_PAWN = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            50, 50, 50, 50, 50, 50, 50, 50,
            10, 10, 20, 30, 30, 20, 10, 10,
            5, 5, 10, 25, 25, 10, 5, 5,
            0, 0, 0, 20, 20, 0, 0, 0,
            5, -5, -10, 0, 0, -10, -5, 5,
            5, 10, 10, -20, -20, 10, 10, 5,
            0, 0, 0, 0, 0, 0, 0, 0
        )
        private val PST_KNIGHT = intArrayOf(
            -50, -40, -30, -30, -30, -30, -40, -50,
            -40, -20, 0, 0, 0, 0, -20, -40,
            -30, 0, 10, 15, 15, 10, 0, -30,
            -30, 5, 15, 20, 20, 15, 5, -30,
            -30, 0, 15, 20, 20, 15, 0, -30,
            -30, 5, 10, 15, 15, 10, 5, -30,
            -40, -20, 0, 5, 5, 0, -20, -40,
            -50, -40, -30, -30, -30, -30, -40, -50
        )
        private val PST_BISHOP = intArrayOf(
            -20, -10, -10, -10, -10, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 10, 10, 5, 0, -10,
            -10, 5, 5, 10, 10, 5, 5, -10,
            -10, 0, 10, 10, 10, 10, 0, -10,
            -10, 10, 10, 10, 10, 10, 10, -10,
            -10, 5, 0, 0, 0, 0, 5, -10,
            -20, -10, -10, -10, -10, -10, -10, -20
        )
        private val PST_ROOK = intArrayOf(
            0, 0, 0, 0, 0, 0, 0, 0,
            5, 10, 10, 10, 10, 10, 10, 5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            -5, 0, 0, 0, 0, 0, 0, -5,
            0, 0, 0, 5, 5, 0, 0, 0
        )
        private val PST_QUEEN = intArrayOf(
            -20, -10, -10, -5, -5, -10, -10, -20,
            -10, 0, 0, 0, 0, 0, 0, -10,
            -10, 0, 5, 5, 5, 5, 0, -10,
            -5, 0, 5, 5, 5, 5, 0, -5,
            0, 0, 5, 5, 5, 5, 0, -5,
            -10, 5, 5, 5, 5, 5, 0, -10,
            -10, 0, 5, 0, 0, 0, 0, -10,
            -20, -10, -10, -5, -5, -10, -10, -20
        )
        private val PST_KING_MID = intArrayOf(
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -30, -40, -40, -50, -50, -40, -40, -30,
            -20, -30, -30, -40, -40, -30, -30, -20,
            -10, -20, -20, -20, -20, -20, -20, -10,
            20, 20, 0, 0, 0, 0, 20, 20,
            20, 30, 10, 0, 0, 10, 30, 20
        )
        private val PST_KING_END = intArrayOf(
            -50, -40, -30, -20, -20, -30, -40, -50,
            -30, -20, -10, 0, 0, -10, -20, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 30, 40, 40, 30, -10, -30,
            -30, -10, 20, 30, 30, 20, -10, -30,
            -30, -30, 0, 0, 0, 0, -30, -30,
            -50, -30, -30, -30, -30, -30, -30, -50
        )
        private val PST = arrayOf(IntArray(64), PST_PAWN, PST_KNIGHT, PST_BISHOP, PST_ROOK, PST_QUEEN, PST_KING_MID)

        /** Beyaz için tablo indeksi: tablo a8'den başlar. */
        private fun idxWhite(s: Int) = (7 - (s shr 3)) * 8 + (s and 7)
        private fun idxBlack(s: Int) = s
    }

    @Volatile var stop = false
    private var deadline = 0L
    private var nodes = 0
    private val killers = Array(64) { IntArray(2) }

    /** Taraf (b.side) açısından değerlendirme. */
    fun evaluate(b: Board): Int {
        var score = 0
        var material = 0
        for (s in 0 until 64) {
            val p = b.sq[s]
            if (p == 0) continue
            val t = abs(p)
            if (t != P.KING && t != P.PAWN) material += VALUE[t]
        }
        val endgame = material <= 2600
        for (s in 0 until 64) {
            val p = b.sq[s]
            if (p == 0) continue
            val t = abs(p)
            val idx = if (p > 0) idxWhite(s) else idxBlack(s)
            val table = if (t == P.KING && endgame) PST_KING_END else PST[t]
            val v = VALUE[t] + table[idx]
            score += if (p > 0) v else -v
        }
        return score * b.side
    }

    private fun moveScore(b: Board, m: Int, ply: Int): Int {
        val victim = b.sq[Mv.to(m)]
        if (victim != 0) return 10000 + VALUE[abs(victim)] * 10 - VALUE[abs(b.sq[Mv.from(m)])]
        if (Mv.promo(m) != 0) return 9000 + VALUE[Mv.promo(m)]
        if (ply < 64 && (killers[ply][0] == m || killers[ply][1] == m)) return 8000
        return 0
    }

    private fun sortMoves(b: Board, moves: IntArray, n: Int, ply: Int, first: Int = 0) {
        val scores = IntArray(n) { if (moves[it] == first) 1_000_000 else moveScore(b, moves[it], ply) }
        // Basit eklemeli sıralama (n küçük)
        for (i in 1 until n) {
            val m = moves[i]
            val s = scores[i]
            var j = i - 1
            while (j >= 0 && scores[j] < s) {
                moves[j + 1] = moves[j]; scores[j + 1] = scores[j]; j--
            }
            moves[j + 1] = m; scores[j + 1] = s
        }
    }

    private fun timeUp(): Boolean {
        if (stop) return true
        if ((nodes and 1023) == 0 && System.currentTimeMillis() > deadline) stop = true
        return stop
    }

    private fun quiesce(b: Board, alphaIn: Int, beta: Int, ply: Int): Int {
        nodes++
        var alpha = alphaIn
        val stand = evaluate(b)
        if (stand >= beta) return beta
        if (stand > alpha) alpha = stand
        if (ply > 40 || timeUp()) return alpha
        val moves = IntArray(128)
        val n = b.pseudoMoves(moves, capturesOnly = true)
        sortMoves(b, moves, n, 63)
        for (i in 0 until n) {
            if (!b.make(moves[i])) continue
            val sc = -quiesce(b, -beta, -alpha, ply + 1)
            b.unmake()
            if (sc >= beta) return beta
            if (sc > alpha) alpha = sc
        }
        return alpha
    }

    private fun search(b: Board, depth: Int, alphaIn: Int, beta: Int, ply: Int): Int {
        if (depth <= 0) return quiesce(b, alphaIn, beta, ply)
        nodes++
        if (ply > 0 && (b.repetitions() >= 2 || b.halfmove >= 100)) return 0
        if (timeUp()) return 0
        var alpha = alphaIn
        val moves = IntArray(256)
        val n = b.pseudoMoves(moves)
        sortMoves(b, moves, n, ply)
        var legal = 0
        val inCheck = b.inCheck()
        for (i in 0 until n) {
            val m = moves[i]
            if (!b.make(m)) continue
            legal++
            val ext = if (inCheck) 1 else 0
            val sc = -search(b, depth - 1 + ext, -beta, -alpha, ply + 1)
            b.unmake()
            if (stop) return 0
            if (sc >= beta) {
                if (b.sq[Mv.to(m)] == 0 && ply < 64) {
                    killers[ply][1] = killers[ply][0]
                    killers[ply][0] = m
                }
                return beta
            }
            if (sc > alpha) alpha = sc
        }
        if (legal == 0) return if (inCheck) -MATE + ply else 0
        return alpha
    }

    /** En iyi hamleyi bulur (yan iş parçacığında çağrılmalı). */
    fun bestMove(board: Board, level: Level): Int {
        val b = board.copy()
        stop = false
        nodes = 0
        for (k in killers) k.fill(0)
        deadline = System.currentTimeMillis() + level.timeMs
        val root = b.legalMoves().toIntArray()
        if (root.isEmpty()) return 0
        if (root.size == 1) return root[0]

        var best = root[0]
        val scores = IntArray(root.size)
        for (depth in 1..level.depth) {
            sortMoves(b, root, root.size, 0, best)
            var alpha = -INF
            var depthBest = root[0]
            var complete = true
            for ((i, m) in root.withIndex()) {
                b.make(m)
                // Rastgelelik olan seviyelerde her hamlenin gerçek puanı gerekir
                val bound = if (level.noise > 0) -INF else alpha
                val sc = -search(b, depth - 1, -INF, -bound, 1)
                b.unmake()
                if (stop) { complete = false; break }
                scores[i] = sc
                if (sc > alpha) { alpha = sc; depthBest = m }
            }
            if (complete) {
                best = depthBest
                if (level.noise > 0 && depth == level.depth) {
                    // Kolay seviyelerde rastgelelik: yakın puanlı hamlelerden birini seç
                    val bestScore = alpha
                    val pool = root.indices.filter { scores[it] >= bestScore - level.noise }
                    best = root[pool[rnd.nextInt(pool.size)]]
                }
                if (alpha >= MATE - 100) break
            } else break
        }
        return best
    }
}
