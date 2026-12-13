package com.pastelsatranc.oyun

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

class MainActivity : Activity() {

    private lateinit var game: ChessGame
    private lateinit var profile: Profile
    private lateinit var sounds: Sounds
    private lateinit var view: ChessView
    private val prefs: SharedPreferences by lazy { getSharedPreferences("pastel_satranc", MODE_PRIVATE) }

    /** Panel ya da oyun ekranı açıkken geri tuşu uygulama içinde çalışır. */
    private val backCallback = OnBackInvokedCallback { view.onBack() }
    private var backRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        game = ChessGame()
        game.load(prefs)
        profile = Profile(prefs)
        sounds = Sounds(this)

        window.setDecorFitsSystemWindows(false)
        view = ChessView(this, game, profile, sounds, prefs)
        setContentView(view)

        view.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        view.onThemeChanged = { applyTheme() }
        view.onBackStateChanged = { enabled -> setBackHandling(enabled) }
        applyTheme()
        setBackHandling(game.active)
        view.resumeOnlineIfAny()
    }

    private fun applyTheme() {
        window.setBackgroundDrawable(ColorDrawable(Palette.background))
        val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (Palette.dark) 0 else light, light)
    }

    private fun setBackHandling(enabled: Boolean) {
        if (enabled && !backRegistered) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback
            )
            backRegistered = true
        } else if (!enabled && backRegistered) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
            backRegistered = false
        }
    }

    override fun onPause() {
        super.onPause()
        game.save(prefs)
        profile.save()
    }

    override fun onDestroy() {
        super.onDestroy()
        view.onHostDestroy()
        sounds.release()
    }
}
