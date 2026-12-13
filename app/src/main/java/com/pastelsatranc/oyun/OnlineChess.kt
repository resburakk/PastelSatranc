package com.pastelsatranc.oyun

import java.util.concurrent.Executors
import kotlin.random.Random

/**
 * Online satranç eşitlemesi. Ağ işleri yan iş parçacığında yapılır, oyun durumu
 * yalnızca 'post' ile ana iş parçacığında değiştirilir.
 */
class OnlineChess(
    val online: Online,
    private val game: ChessGame,
    private val post: (Runnable) -> Unit,
    private val listener: Listener
) {
    interface Listener {
        fun onWaiting(code: String?)
        fun onStart()
        fun onRemoteMove()
        fun onResult()
        fun onDrawOffer(offered: Boolean)
        fun onRematch(me: Boolean, them: Boolean)
        fun onConnection(ok: Boolean, opponentSilentMs: Long)
        fun onFail(message: String)
        fun onRoomGone()
    }

    companion object {
        const val OPPONENT_LOST_MS = 90_000L
    }

    @Volatile var running = false
        private set
    var started = false
        private set
    private var gameNo = 0L
    private val writer = Executors.newSingleThreadExecutor()
    private var lastBeat = 0L
    private var lastRoom: Map<String, Any?>? = null

    val code: String? get() = online.code

    // ---------------- Başlatma ----------------

    /** Testler için: odaya zaten bağlıyken yoklamayı elle yürütmek. */
    fun startManual() { running = true }

    /** Kayıtlı bir online oyuna geri dön (uygulama kapanıp açıldıysa). */
    fun resume(c: String) = join(c)

    fun host() = launch {
        val c = online.createRoom(mapOf("beyaz" to if (Random.nextBoolean()) "a" else "b", "oyun" to 1L))
        post(Runnable { listener.onWaiting(c) })
        true
    }

    fun join(c: String) = launch {
        when (online.joinRoom(c)) {
            Online.JoinResult.OK -> true
            Online.JoinResult.NOT_FOUND -> { post(Runnable { listener.onFail("Bu kodla açık oda bulunamadı") }); false }
            Online.JoinResult.FULL -> { post(Runnable { listener.onFail("Bu oda dolu") }); false }
        }
    }

    fun random() = launch {
        post(Runnable { listener.onWaiting(null) })
        val c = online.findRandom(mapOf("beyaz" to if (Random.nextBoolean()) "a" else "b", "oyun" to 1L))
        c != null
    }

    private fun launch(setup: () -> Boolean) {
        running = true
        Thread {
            val ok = try {
                setup()
            } catch (e: Exception) {
                post(Runnable { listener.onFail("Sunucuya bağlanılamadı. İnternet bağlantını kontrol et.") })
                false
            }
            if (!ok) {
                running = false
                return@Thread
            }
            while (running) {
                pollOnce()
                try { Thread.sleep(1000) } catch (_: InterruptedException) {}
            }
        }.start()
    }

    /** Odayı bir kez okur ve sonucu ana iş parçacığına iletir. */
    fun pollOnce() {
        try {
            val room = online.read()
            val now = online.db.now()
            if (room != null && room.str("b") != null && now - lastBeat > 4000) {
                lastBeat = now
                online.heartbeat()
            }
            post(Runnable { handle(room) })
        } catch (e: Exception) {
            post(Runnable { listener.onConnection(false, 0) })
        }
    }

    // ---------------- Oda durumunu işle (ana iş parçacığı) ----------------

    fun handle(room: Map<String, Any?>?) {
        if (!running) return
        if (room == null) {
            if (started) listener.onRoomGone()
            return
        }
        lastRoom = room
        if (room.str("b") == null) return // rakip bekleniyor

        val no = room.long("oyun")
        val myColor = if (room.str("beyaz") == online.me) 1 else -1
        if (!started || no != gameNo) {
            gameNo = no
            started = true
            game.start(Mode.ONLINE, Level.MEDIUM, myColor)
            val list = moveList(room)
            if (list.isNotEmpty()) game.rebuild(list)
            listener.onStart()
        }

        // Hamleleri eşitle
        val remote = moveList(room)
        val local = ArrayList(game.moves)
        if (remote.size > local.size && remote.subList(0, local.size) == local) {
            for (u in remote.subList(local.size, remote.size)) if (!game.applyUci(u)) break
            listener.onRemoteMove()
        } else if (local.size > remote.size && local.subList(0, remote.size) == remote) {
            // Hamlemiz henüz yazılmamış: tekrar gönder
            sendMoves()
        } else if (remote != local) {
            game.rebuild(remote)
            listener.onRemoteMove()
        }

        // Sonuç
        val res = room.str("sonuc").orEmpty()
        if (res.isNotEmpty() && !game.isOver) {
            game.result = try { Result.valueOf(res) } catch (e: Exception) { Result.AGREED }
            listener.onResult()
        } else if (res.isEmpty() && game.isOver) {
            write(mapOf("sonuc" to game.result.name))
        }

        // Rakip oyundan çıktı ya da uzun süredir yok
        val silence = online.opponentSilence(room)
        if (!game.isOver && (room.bool("cik_${online.them}") || silence > OPPONENT_LOST_MS)) {
            game.result = if (myColor == 1) Result.BLACK_LEFT else Result.WHITE_LEFT
            write(mapOf("sonuc" to game.result.name))
            listener.onResult()
        }
        listener.onConnection(true, silence)

        // Beraberlik teklifi
        listener.onDrawOffer(!game.isOver && room.str("beraberlik") == online.them)

        // Rövanş
        val meR = room.bool("rovans_${online.me}")
        val themR = room.bool("rovans_${online.them}")
        if (game.isOver) listener.onRematch(meR, themR)
        if (meR && themR && online.isHost) {
            write(
                mapOf(
                    "hamleler" to "", "sonuc" to "", "beraberlik" to "",
                    "rovans_a" to false, "rovans_b" to false,
                    "oyun" to no + 1,
                    "beyaz" to if (room.str("beyaz") == "a") "b" else "a"
                )
            )
        }
    }

    private fun moveList(room: Map<String, Any?>): List<String> =
        room.str("hamleler").orEmpty().split(" ").filter { it.isNotBlank() }

    // ---------------- Eylemler ----------------

    private fun write(values: Map<String, Any?>) {
        if (!running) return
        writer.execute {
            try { online.write(values) } catch (_: Exception) {}
        }
    }

    fun sendMoves() {
        val v = HashMap<String, Any?>()
        v["hamleler"] = game.moves.joinToString(" ")
        v["beraberlik"] = ""
        if (game.isOver) v["sonuc"] = game.result.name
        write(v)
    }

    fun resign() {
        if (game.isOver) return
        game.result = if (game.myColor == 1) Result.WHITE_RESIGN else Result.BLACK_RESIGN
        write(mapOf("sonuc" to game.result.name))
    }

    fun offerDraw() = write(mapOf("beraberlik" to online.me))

    fun answerDraw(accept: Boolean) {
        if (accept && !game.isOver) {
            game.result = Result.AGREED
            write(mapOf("sonuc" to Result.AGREED.name, "beraberlik" to ""))
        } else write(mapOf("beraberlik" to ""))
    }

    fun rematch() = write(mapOf("rovans_${online.me}" to true))

    /** Online oyundan çık. */
    fun leave() {
        val wasRunning = running
        running = false
        online.cancelled = true
        if (!wasRunning) return
        writer.execute {
            try { online.leave() } catch (_: Exception) {}
        }
        writer.shutdown()
    }
}
