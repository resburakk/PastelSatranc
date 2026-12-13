package com.pastelsatranc.oyun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gerçek Firebase sunucusuna bağlanıp online akışı dener (GitHub derleme makinesinde çalışır). */
class FirebaseOnlineTest {
    private val key = Config.GAME_KEY + "/_test"

    @Test
    fun roomCodeFlow() {
        val db = FirebaseDb(Config.FIREBASE_URL)
        val a = Online(db, key, "testA_" + Online.newId())
        val b = Online(db, key, "testB_" + Online.newId())
        val code = a.createRoom(mapOf("beyaz" to "a", "oyun" to 1L))
        assertEquals(Online.JoinResult.OK, b.joinRoom(code))
        a.write(mapOf("hamleler" to "e2e4"))
        val room = b.read()
        assertNotNull(room)
        assertEquals("e2e4", room!!.str("hamleler"))
        assertEquals(b.myId, room.str("b"))
        assertTrue("sunucu saati makul olmalı", db.now() > 1_600_000_000_000L)
        db.delete("$key/odalar/$code")
    }

    @Test
    fun randomMatch() {
        val db = FirebaseDb(Config.FIREBASE_URL)
        db.delete("$key/bekleyen")
        val results = arrayOfNulls<String>(2)
        val ts = (0..1).map { i ->
            Thread { results[i] = Online(db, key, "rnd${i}_" + Online.newId()).findRandom() }
        }
        ts[0].start(); Thread.sleep(1500); ts[1].start()
        ts.forEach { it.join(30_000) }
        assertNotNull(results[0]); assertNotNull(results[1])
        assertEquals(results[0], results[1])
        db.delete("$key/odalar/${results[0]}")
        db.delete("$key/bekleyen")
    }
}
