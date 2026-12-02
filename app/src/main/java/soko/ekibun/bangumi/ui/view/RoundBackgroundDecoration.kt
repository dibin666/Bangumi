package soko.ekibun.bangumi.ui.view

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Drawable
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import soko.ekibun.bangumi.R
import soko.ekibun.bangumi.util.ResourceUtil

class RoundBackgroundDecoration(val offset: Int = 0) : RecyclerView.ItemDecoration() {
    private lateinit var roundCornerDrawable: Drawable
    private val flatPaint = Paint()
    private var flatColorResolved = false
    private val dp24 = ResourceUtil.toPixels(24f)
    var useRoundCorners: Boolean = true

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (!useRoundCorners) {
            if (!flatColorResolved) {
                flatPaint.color = ResourceUtil.resolveColorAttr(parent.context, android.R.attr.colorBackground)
                flatColorResolved = true
            }
            c.drawRect(0f, 0f, c.width.toFloat(), c.height.toFloat(), flatPaint)
            super.onDraw(c, parent, state)
            return
        }
        if (!::roundCornerDrawable.isInitialized)
            roundCornerDrawable = parent.context.getDrawable(R.drawable.bg_round_dialog)!!
        val layoutManager = (parent.layoutManager as? LinearLayoutManager) ?: return
        val scrollStart = Math.min(layoutManager.findViewByPosition(0)?.let {
            -layoutManager.getDecoratedTop(it) - offset
        } ?: if (layoutManager.findFirstVisibleItemPosition() > 0) dp24 else 0, dp24)

        roundCornerDrawable.setBounds(0, -scrollStart, c.width, c.height)
        roundCornerDrawable.draw(c)
        super.onDraw(c, parent, state)
    }
}