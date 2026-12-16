package com.example.control

import android.text.InputType
import kotlin.math.roundToInt

data class ScreenPoint(val x: Float, val y: Float)

object CoordinateMapper {

    fun toPixelPoint(
        normX: Int?,
        normY: Int?,
        screenWidthPx: Int,
        screenHeightPx: Int,
    ): ScreenPoint {
        val safeW = screenWidthPx.coerceAtLeast(1)
        val safeH = screenHeightPx.coerceAtLeast(1)
        val clampedX = (normX ?: 500).coerceIn(0, 1000)
        val clampedY = (normY ?: 500).coerceIn(0, 1000)
        val px = ((clampedX / 1000f) * safeW).roundToInt().toFloat().coerceIn(1f, (safeW - 1).toFloat())
        val py = ((clampedY / 1000f) * safeH).roundToInt().toFloat().coerceIn(1f, (safeH - 1).toFloat())
        return ScreenPoint(px, py)
    }

    fun isPasswordInputType(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        }
        if (cls == InputType.TYPE_CLASS_NUMBER) {
            return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        return false
    }
}
