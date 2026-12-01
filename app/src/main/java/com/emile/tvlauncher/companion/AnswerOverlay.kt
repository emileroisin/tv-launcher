package com.emile.tvlauncher.companion

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.emile.tvlauncher.R

/**
 * Réponse de l'IA affichée par-dessus le film en pause (maquette H1).
 * Nécessite l'autorisation "afficher par-dessus les autres apps" (accordée une fois via ADB).
 * Ne prend jamais le focus : la télécommande continue de piloter l'app vidéo.
 */
class AnswerOverlay(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private val hideRunnable = Runnable { hide() }

    private val cream = Color.rgb(0xF4, 0xEF, 0xE6)
    private val gold = Color.rgb(0xF0, 0xC8, 0x96)

    fun show(context: String, question: String, answer: String): Boolean {
        if (!Settings.canDrawOverlays(this.context)) return false
        hide()

        val serifItalic = runCatching { ResourcesCompat.getFont(this.context, R.font.cormorant_light_italic) }.getOrNull()
        val density = this.context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val panel = LinearLayout(this.context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(80), dp(28), dp(80), dp(36))
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(215, 0, 0, 0), Color.argb(245, 0, 0, 0)),
            )
        }
        fun text(value: String, sizeSp: Float, color: Int, typeface: Typeface? = null) = TextView(this.context).apply {
            text = value
            setTextColor(color)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            if (typeface != null) this.typeface = typeface
            setLineSpacing(0f, 1.25f)
        }

        if (context.isNotBlank()) {
            panel.addView(text(context, 13f, Color.argb(170, 0xF4, 0xEF, 0xE6)))
        }
        if (question.isNotBlank()) {
            panel.addView(text("« $question »", 30f, cream, serifItalic).apply { setPadding(0, dp(10), 0, dp(14)) })
        }
        panel.addView(View(this.context).apply {
            setBackgroundColor(gold)
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(1)).apply { bottomMargin = dp(14) }
        })
        panel.addView(text(answer, 17f, Color.argb(235, 0xF4, 0xEF, 0xE6)))
        panel.addView(
            text("Lecture sur la télécommande pour reprendre", 12f, Color.argb(120, 0xF4, 0xEF, 0xE6))
                .apply { setPadding(0, dp(16), 0, 0) }
        )

        val root = FrameLayout(this.context).apply {
            addView(
                panel,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM)
            )
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )
        return runCatching {
            windowManager.addView(root, params)
            view = root
            // Disparaît tout seul au bout de 2 minutes
            root.postDelayed(hideRunnable, 120_000)
            true
        }.getOrDefault(false)
    }

    fun hide() {
        val v = view ?: return
        v.removeCallbacks(hideRunnable)
        runCatching { windowManager.removeView(v) }
        view = null
    }
}
