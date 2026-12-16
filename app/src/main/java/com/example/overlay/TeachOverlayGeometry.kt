package com.example.overlay

import com.example.model.AssistantToolType
import com.example.model.PlannedToolStep

data class TeachHighlightSpec(
    val title: String,
    val hint: String,
    val centerX: Float,
    val centerY: Float,
    val endX: Float? = null,
    val endY: Float? = null,
    val placeLabelAbove: Boolean,
)

object TeachOverlayGeometry {

    fun computeHighlight(
        step: PlannedToolStep,
        overlayWidthPx: Int,
        overlayHeightPx: Int,
    ): TeachHighlightSpec? {
        if (step.tool != AssistantToolType.HIGHLIGHT_TEACH && step.normX == null && step.normY == null) {
            return null
        }
        val safeW = overlayWidthPx.coerceAtLeast(1)
        val safeH = overlayHeightPx.coerceAtLeast(1)

        val nx = (step.normX ?: 500).coerceIn(0, 1000)
        val ny = (step.normY ?: 500).coerceIn(0, 1000)
        val cx = (nx / 1000f) * safeW
        val cy = (ny / 1000f) * safeH

        val ex = step.endNormX?.let { (it.coerceIn(0, 1000) / 1000f) * safeW }
        val ey = step.endNormY?.let { (it.coerceIn(0, 1000) / 1000f) * safeH }

        return TeachHighlightSpec(
            title = step.teachTitle ?: "Look here: ${step.targetLabel}",
            hint = step.teachHint ?: step.summary,
            centerX = cx,
            centerY = cy,
            endX = ex,
            endY = ey,
            placeLabelAbove = ny > 620,
        )
    }
}
