package com.pastelsatranc.oyun

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlin.random.Random

// =====================================================================
// Küçük JSON yardımcıları (yalnızca bu oyunun ihtiyacı kadar)
// =====================================================================

object Json {
    fun encode(v: Any?): String = when (v) {
        null -> "null"
        is String -> quote(v)
        is Boolean, is Int, is Long -> v.toString()
        is Double -> if (v == Math.floor(v) && !v.isInfinite()) v.toLong().toString() else v.toString()
        is Map<*, *> -> v.entries.joinToString(",", "{", "}") { quote(it.key.toString()) + ":" + encode(it.value) }
        is List<*> -> v.joinToString(",", "[", "]") { encode(it) }
        else -> quote(v.toString())
    }

    private fun quote(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    fun decode(s: String): Any? = Parser(s).run { val v = value(); v }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (i >= s.length) return null
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { i += 4; true }
                'f' -> { i += 5; false }
                'n' -> { i += 4; null }
                else -> num()
            }
        }
        fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (s[i] == '}') { i++; return m }
            while (true) {
                ws()
                val k = str()
                ws(); i++ // :
                m[k] = value()
                ws()
                if (s[i] == ',') { i++; continue }
                i++ // }
                return m
            }
        }
        fun arr(): List<Any?> {
            val l = ArrayList<Any?>()
            i++
            ws()
            if (s[i] == ']') { i++; return l }
            while (true) {
                l.add(value())
                ws()
                if (s[i] == ',') { i++; continue }
                i++
                return l
            }
        }
        fun str(): String {
            val sb = StringBuilder()
            i++
            while (s[i] != '"') {
                var c = s[i++]
                if (c == '\\') {
                    c = s[i++]
                    when (c) {
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                        else -> sb.append(c)
                    }
                } else sb.append(c)
            }
            i++
            return sb.toString()
        }
        fun num(): Any {
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val t = s.substring(st, i)
            return t.toLongOrNull() ?: t.toDouble()
        }
    }
}

fun Map<String, Any?>.str(k: String): String? = this[k] as? String
fun Map<String, Any?>.long(k: String): Long = (this[k] as? Number)?.toLong() ?: 0L
fun Map<String, Any?>.bool(k: String): Boolean = this[k] as? Boolean ?: false

// =====================================================================
// Veritabanı erişimi
// =====================================================================

/** Firebase Realtime Database'in kullandığımız işlemleri. Tüm çağrılar bekletir; yan iş parçacığında çağrılmalı. */
interface Db {
    /** Değer ve sürüm etiketi (ETag). Değer yoksa null. */
    fun getWithTag(path: String): Pair<Any?, String>
    fun get(path: String): Any? = getWithTag(path).first
    fun put(path: String, value: Any?)
    /** Yalnızca sürüm etiketi değişmediyse yazar. Başarıysa true. */
    fun putIf(path: String, value: Any?, tag: String): Boolean
    fun patch(path: String, values: Map<String, Any?>)
    fun delete(path: String) = put(path, null)
    /** Sunucu saatine göre şimdiki zaman (ms). */
    fun now(): Long
}

/** Firebase REST arayüzü (ek kütüphane gerektirmez). */
class FirebaseDb(baseUrl: String) : Db {
    private val base = baseUrl.trimEnd('/')
    @Volatile private var offset = 0L

    private fun open(path: String, method: String): HttpURLConnection {
        val c = URI("$base/$path.json").toURL().openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        if (method == "PATCH") {
            c.requestMethod = "POST"
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        } else c.requestMethod = method
        return c
    }

    private fun readBody(c: HttpURLConnection): String {
        val code = c.responseCode
        if (c.date > 0) offset = c.date - System.currentTimeMillis()
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code == 412) throw PreconditionFailed()
        if (code !in 200..299) throw IOException("HTTP $code: $body")
        return body
    }

    class PreconditionFailed : IOException("412")

    override fun getWithTag(path: String): Pair<Any?, String> {
        val c = open(path, "GET")
        c.setRequestProperty("X-Firebase-ETag", "true")
        try {
            val body = readBody(c)
            return Pair(Json.decode(body), c.getHeaderField("ETag") ?: "")
        } finally { c.disconnect() }
    }

    private fun send(path: String, method: String, body: String, tag: String? = null) {
        val c = open(path, method)
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        if (tag != null) c.setRequestProperty("if-match", tag)
        try {
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            readBody(c)
        } finally { c.disconnect() }
    }

    override fun put(path: String, value: Any?) = send(path, "PUT", Json.encode(value))

    override fun putIf(path: String, value: Any?, tag: String): Boolean = try {
        send(path, "PUT", Json.encode(value), tag)
        true
    } catch (e: PreconditionFailed) {
        false
    }

    override fun patch(path: String, values: Map<String, Any?>) = send(path, "PATCH", Json.encode(values))

    override fun now(): Long = System.currentTimeMillis() + offset
}

/** Testler için bellekte çalışan sahte veritabanı. */
class MemoryDb : Db {
    private val data = HashMap<String, Any?>()
    private val tags = HashMap<String, Int>()
    var clock = 1_000_000L

    @Synchronized override fun getWithTag(path: String): Pair<Any?, String> {
        val prefix = "$path/"
        val direct = data[path]
        if (direct != null) return Pair(direct, tags[path]?.toString() ?: "0")
        val children = data.filterKeys { it.startsWith(prefix) }
        if (children.isEmpty()) return Pair(null, tags[path]?.toString() ?: "0")
        val m = LinkedHashMap<String, Any?>()
        for ((k, v) in children) {
            val rest = k.removePrefix(prefix)
            if ('/' !in rest) m[rest] = v
        }
        return Pair(m, tags[path]?.toString() ?: "0")
    }

    @Synchronized override fun put(path: String, value: Any?) {
        data.keys.filter { it == path || it.startsWith("$path/") }.forEach { data.remove(it) }
        if (value is Map<*, *>) for ((k, v) in value) { if (v != null) data["$path/$k"] = v }
        else if (value != null) data[path] = value
        tags[path] = (tags[path] ?: 0) + 1
        var p = path
        while ('/' in p) { p = p.substringBeforeLast('/'); tags[p] = (tags[p] ?: 0) + 1 }
    }

    @Synchronized override fun putIf(path: String, value: Any?, tag: String): Boolean {
        if ((tags[path]?.toString() ?: "0") != tag) return false
        put(path, value)
        return true
    }

    @Synchronized override fun patch(path: String, values: Map<String, Any?>) {
        for ((k, v) in values) {
            if (v == null) data.remove("$path/$k") else data["$path/$k"] = v
        }
        tags[path] = (tags[path] ?: 0) + 1
        var p = path
        while ('/' in p) { p = p.substringBeforeLast('/'); tags[p] = (tags[p] ?: 0) + 1 }
    }

    @Synchronized override fun now(): Long = clock
}

// =====================================================================
// Online oturum: oda kurma, katılma, rastgele eşleşme, nabız
// =====================================================================

/**
 * Oda yapısı: /<oyun>/odalar/<kod>
 *   a: kurucu kimliği, b: katılan kimliği, durum: "bekliyor" | "oynaniyor",
 *   nabiz_a / nabiz_b: son görülme zamanı, cik_a / cik_b: oyundan çıktı,
 *   ve oyuna özel alanlar (hamleler, zarlar...).
 * Rastgele eşleşme: /<oyun>/bekleyen = { kod, id, zaman }
 */
class Online(val db: Db, private val game: String, val myId: String) {

    companion object {
        const val STALE_MS = 15_000L
        fun newId(): String {
            val chars = "abcdefghijkmnpqrstuvwxyz23456789"
            return (1..12).map { chars[Random.nextInt(chars.length)] }.joinToString("")
        }
    }

    var code: String? = null
        private set
    /** Bu cihaz odayı kuran mı (a) yoksa katılan mı (b)? */
    var isHost = false
        private set
    @Volatile var cancelled = false

    private fun roomPath(c: String) = "$game/odalar/$c"
    private val waitPath = "$game/bekleyen"

    val me: String get() = if (isHost) "a" else "b"
    val them: String get() = if (isHost) "b" else "a"

    /** Yeni oda kurar ve kodunu döndürür. */
    fun createRoom(extra: Map<String, Any?> = emptyMap()): String {
        repeat(20) {
            val c = (1000 + Random.nextInt(9000)).toString()
            val (existing, tag) = db.getWithTag(roomPath(c))
            val old = existing as? Map<*, *>
            // Kullanılmayan ya da 1 saatten eski oda kodu tekrar kullanılabilir
            val stale = old != null && db.now() - ((old["zaman"] as? Number)?.toLong() ?: 0L) > 3_600_000L
            if (old == null || stale) {
                val room = LinkedHashMap<String, Any?>()
                room["a"] = myId
                room["durum"] = "bekliyor"
                room["zaman"] = db.now()
                room["nabiz_a"] = db.now()
                room.putAll(extra)
                if (db.putIf(roomPath(c), room, tag)) {
                    code = c
                    isHost = true
                    return c
                }
            }
        }
        throw IOException("Oda kurulamadı")
    }

    enum class JoinResult { OK, NOT_FOUND, FULL }

    fun joinRoom(c: String): JoinResult {
        val (v, tag) = db.getWithTag(roomPath(c))
        @Suppress("UNCHECKED_CAST")
        val room = v as? Map<String, Any?> ?: return JoinResult.NOT_FOUND
        if (room.str("a") == myId) { code = c; isHost = true; return JoinResult.OK }
        if (room.str("b") == myId) { code = c; isHost = false; return JoinResult.OK }
        if (room.str("b") != null) return JoinResult.FULL
        if (db.now() - room.long("nabiz_a") > STALE_MS * 4) return JoinResult.NOT_FOUND
        val updated = LinkedHashMap(room)
        updated["b"] = myId
        updated["durum"] = "oynaniyor"
        updated["nabiz_b"] = db.now()
        if (!db.putIf(roomPath(c), updated, tag)) return JoinResult.FULL
        code = c
        isHost = false
        return JoinResult.OK
    }

    /**
     * Rastgele rakip bulur. Bekleyen biri varsa onun odasına katılır; yoksa oda kurup bekler.
     * Eşleşince oda kodunu döndürür; iptal edilirse null.
     */
    fun findRandom(extra: Map<String, Any?> = emptyMap(), sleep: (Long) -> Unit = { Thread.sleep(it) }): String? {
        while (!cancelled) {
            val (v, tag) = db.getWithTag(waitPath)
            val w = v as? Map<*, *>
            val wCode = w?.get("kod") as? String
            val wId = w?.get("id") as? String
            val wTime = (w?.get("zaman") as? Number)?.toLong() ?: 0L
            if (wCode != null && wId != myId && db.now() - wTime < STALE_MS) {
                // Bekleyen odayı sahiplen
                if (db.putIf(waitPath, null, tag)) {
                    if (joinRoom(wCode) == JoinResult.OK) return wCode
                }
                continue
            }
            // Kimse yok: oda kur ve bekleme listesine yaz
            val c = createRoom(extra + mapOf("rastgele" to true))
            val entry = mapOf("kod" to c, "id" to myId, "zaman" to db.now())
            if (!db.putIf(waitPath, entry, tag)) {
                db.delete(roomPath(c))
                code = null
                continue
            }
            var lastRefresh = db.now()
            while (!cancelled) {
                sleep(1000)
                @Suppress("UNCHECKED_CAST")
                val room = db.get(roomPath(c)) as? Map<String, Any?>
                if (room?.str("b") != null) return c
                if (db.now() - lastRefresh > 4000) {
                    lastRefresh = db.now()
                    db.patch(roomPath(c), mapOf("nabiz_a" to db.now()))
                    val (cur, t2) = db.getWithTag(waitPath)
                    if ((cur as? Map<*, *>)?.get("id") == myId) {
                        db.putIf(waitPath, mapOf("kod" to c, "id" to myId, "zaman" to db.now()), t2)
                    } else {
                        // Biri bekleme kaydını aldı; katılmasını bekle
                    }
                }
            }
            cancelWait()
            return null
        }
        return null
    }

    /** Bekleme durumundan çıkar: kurduğun ve kimsenin katılmadığı odayı siler. */
    fun cancelWait() {
        val c = code ?: return
        try {
            val (cur, tag) = db.getWithTag(waitPath)
            if ((cur as? Map<*, *>)?.get("id") == myId) db.putIf(waitPath, null, tag)
            @Suppress("UNCHECKED_CAST")
            val room = db.get(roomPath(c)) as? Map<String, Any?>
            if (room != null && room.str("b") == null && room.str("a") == myId) db.delete(roomPath(c))
        } catch (_: Exception) {
        }
        code = null
    }

    @Suppress("UNCHECKED_CAST")
    fun read(): Map<String, Any?>? = code?.let { db.get(roomPath(it)) as? Map<String, Any?> }

    fun write(values: Map<String, Any?>) {
        val c = code ?: return
        db.patch(roomPath(c), values)
    }

    fun heartbeat() = write(mapOf("nabiz_$me" to db.now()))

    /** Rakip son kaç ms önce görüldü. */
    fun opponentSilence(room: Map<String, Any?>): Long {
        val t = room.long("nabiz_$them")
        return if (t == 0L) 0L else db.now() - t
    }

    fun leave() {
        val c = code ?: return
        try {
            val room = read()
            if (room != null && room.str("b") == null) cancelWait()
            else write(mapOf("cik_$me" to true))
        } catch (_: Exception) {
        }
        code = null
    }
}
