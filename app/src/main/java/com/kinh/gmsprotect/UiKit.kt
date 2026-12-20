package com.kinh.gmsprotect

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.TextView
import kotlin.math.max

object UiKit {
    const val PRIMARY = 0xFF50647F.toInt()
    const val PRIMARY_DARK = 0xFF35465E.toInt()
    const val PRIMARY_SOFT = 0xFFEEEFF7.toInt()
    const val BG = 0xFFF7F5FA.toInt()
    const val SURFACE = 0xFFF7F5FA.toInt()
    const val TEXT = 0xFF262832.toInt()
    const val MUTED = 0xFF686A76.toInt()
    const val BORDER = 0xFFE1DFE7.toInt()
    const val SUCCESS = 0xFF16875E.toInt()
    const val ERROR = 0xFFCA4A59.toInt()

    private data class BasePadding(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density + 0.5f).toInt()
    }

    private fun basePaddingOf(view: View): BasePadding {
        val existing = view.tag as? BasePadding
        if (existing != null) return existing
        val created = BasePadding(
            view.paddingLeft,
            view.paddingTop,
            view.paddingRight,
            view.paddingBottom
        )
        view.tag = created
        return created
    }

    fun applyTopSystemInset(view: View) {
        val base = basePaddingOf(view)
        view.setOnApplyWindowInsetsListener { v, insets ->
            val insetTop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.statusBars()).top
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetTop
            }
            val current = basePaddingOf(v)
            v.setPadding(current.left, base.top + insetTop, current.right, current.bottom)
            insets
        }
        view.requestApplyInsets()
    }

    fun applyBottomSystemInset(view: View) {
        val base = basePaddingOf(view)
        view.setOnApplyWindowInsetsListener { v, insets ->
            val insetBottom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else {
                @Suppress("DEPRECATION")
                insets.systemWindowInsetBottom
            }
            val current = basePaddingOf(v)
            v.setPadding(current.left, current.top, current.right, base.bottom + insetBottom)
            insets
        }
        view.requestApplyInsets()
    }

    fun rounded(color: Int, radiusDp: Int, context: Context): GradientDrawable {
        return rounded(color, radiusDp, context, null, 1)
    }

    fun rounded(
        color: Int,
        radiusDp: Int,
        context: Context,
        strokeColor: Int?,
        strokeDp: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
            if (strokeColor != null) {
                setStroke(dp(context, strokeDp), strokeColor)
            }
        }
    }

    fun muted(context: Context, text: String, size: Float): TextView {
        return TextView(context).apply {
            setText(text)
            textSize = max(size, 12.5f)
            setTextColor(MUTED)
        }
    }

    fun primaryButton(context: Context, text: String, action: View.OnClickListener?): Button {
        return Button(context).apply {
            setText(text)
            isAllCaps = false
            textSize = 15f
            setTextColor(Color.WHITE)
            background = rounded(PRIMARY, 14, context)
            minHeight = dp(context, 48)
            minimumHeight = dp(context, 48)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener(action)
        }
    }

    fun secondaryButton(context: Context, text: String, action: View.OnClickListener?): Button {
        return Button(context).apply {
            setText(text)
            isAllCaps = false
            textSize = 14f
            setTextColor(PRIMARY)
            background = rounded(PRIMARY_SOFT, 12, context, 0xFFD8D5F2.toInt(), 1)
            minHeight = dp(context, 48)
            minimumHeight = dp(context, 48)
            stateListAnimator = null
            elevation = 0f
            setOnClickListener(action)
        }
    }
}
