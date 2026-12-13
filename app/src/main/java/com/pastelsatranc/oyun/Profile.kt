package com.pastelsatranc.oyun

import android.content.SharedPreferences

/** Oyuncu profili: yıldızlar, temalar, ses ayarı, istatistikler ve online kimlik. */
class Profile(private val prefs: SharedPreferences?) {

    var stars = 0
        private set
    val unlocked = linkedSetOf("pastel", "gece")
    var themeId = "pastel"
        private set
    var soundOn = true

    /** Seviye başına galibiyet / beraberlik / mağlubiyet */
    private val aiStats = Array(Level.values().size) { IntArray(3) }
    val onlineStats = IntArray(3)
    /** Online oyunlarda kullanılan kalıcı kimlik */
    var playerId = ""
        private set

    init {
        load()
        if (playerId.isEmpty()) {
            playerId = Online.newId()
            save()
        }
    }

    val theme: Theme get() = Themes.byId(themeId)

    fun isUnlocked(t: Theme) = t.cost == 0 || t.id in unlocked

    /** Temayı seçer; kilitliyse ve yıldız yeterliyse açar. Başarıysa true. */
    fun selectTheme(t: Theme): Boolean {
        if (!isUnlocked(t)) {
            if (stars < t.cost) return false
            stars -= t.cost
            unlocked.add(t.id)
        }
        themeId = t.id
        save()
        return true
    }

    fun aiStat(l: Level) = aiStats[l.ordinal]

    /** Oyun bitince çağrılır. outcome: 1 galibiyet, 0 beraberlik, -1 mağlubiyet. Kazanılan yıldızı döndürür. */
    fun onGameEnd(mode: Mode, level: Level, outcome: Int): Int {
        val k = when (outcome) { 1 -> 0; 0 -> 1; else -> 2 }
        var earned = 0
        when (mode) {
            Mode.AI -> {
                aiStats[level.ordinal][k]++
                if (outcome == 1) earned = level.stars
                else if (outcome == 0 && level.ordinal >= Level.HARD.ordinal) earned = 1
            }
            Mode.ONLINE -> {
                onlineStats[k]++
                if (outcome == 1) earned = 3 else if (outcome == 0) earned = 1
            }
            Mode.LOCAL -> {}
        }
        stars += earned
        save()
        return earned
    }

    fun save() {
        val p = prefs ?: return
        p.edit()
            .putInt("pr_stars", stars)
            .putString("pr_unlocked", unlocked.joinToString(","))
            .putString("pr_theme", themeId)
            .putBoolean("pr_sound", soundOn)
            .putString("pr_ai", aiStats.joinToString(";") { it.joinToString(",") })
            .putString("pr_online", onlineStats.joinToString(","))
            .putString("pr_id", playerId)
            .apply()
    }

    private fun load() {
        val p = prefs ?: return
        stars = p.getInt("pr_stars", 0)
        p.getString("pr_unlocked", null)?.split(",")?.filter { it.isNotBlank() }?.let { unlocked.addAll(it) }
        themeId = Themes.byId(p.getString("pr_theme", "pastel")).id
        if (!isUnlocked(Themes.byId(themeId))) themeId = "pastel"
        soundOn = p.getBoolean("pr_sound", true)
        playerId = p.getString("pr_id", "") ?: ""
        try {
            p.getString("pr_ai", null)?.split(";")?.forEachIndexed { i, row ->
                if (i < aiStats.size) row.split(",").forEachIndexed { j, v -> if (j < 3) aiStats[i][j] = v.toInt() }
            }
            p.getString("pr_online", null)?.split(",")?.forEachIndexed { i, v -> if (i < 3) onlineStats[i] = v.toInt() }
        } catch (e: Exception) {
            for (r in aiStats) r.fill(0)
            onlineStats.fill(0)
        }
    }
}

