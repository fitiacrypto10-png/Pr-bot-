package com.example.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.example.MainActivity
import com.example.browser.AutoTaskEngine
import com.example.browser.RunnerPhase
import com.example.domain.BubbleSlotSummary
import com.example.domain.SiteTarget
import com.example.ui.components.BubbleCapabilities
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Shape mode automatically applied as the user drags the floating bubble across the screen:
 * - ORB: compact circular glass sphere floating freely
 * - EDGE_LEFT / EDGE_RIGHT: sleek docked side pill hugging the screen border
 * - CORNER_*: asymmetric squircle badge nestled cleanly into any screen corner
 */
enum class BubbleDockShape {
    ORB,
    EDGE_LEFT,
    EDGE_RIGHT,
    CORNER_TL,
    CORNER_TR,
    CORNER_BL,
    CORNER_BR;

    companion object {
        fun resolve(
            x: Int,
            y: Int,
            screenWidth: Int,
            screenHeight: Int,
            viewSizePx: Int,
            edgeThresholdPx: Int,
            cornerThresholdPx: Int,
        ): BubbleDockShape {
            val nearLeft = x <= edgeThresholdPx
            val nearRight = x + viewSizePx >= screenWidth - edgeThresholdPx
            val nearTop = y <= cornerThresholdPx
            val nearBottom = y + viewSizePx >= screenHeight - cornerThresholdPx
            return when {
                nearLeft && nearTop -> CORNER_TL
                nearRight && nearTop -> CORNER_TR
                nearLeft && nearBottom -> CORNER_BL
                nearRight && nearBottom -> CORNER_BR
                nearLeft -> EDGE_LEFT
                nearRight -> EDGE_RIGHT
                else -> ORB
            }
        }
    }
}

/**
 * Outside-the-app Android WindowManager overlay bubble (SYSTEM_ALERT_WINDOW) styled after
 * Apple iOS Liquid Glass:
 * - Android 12+ (API 31+): Live localized WindowManager cross-window backdrop blur clipped to
 *   the bubble's morphing outline (`setBackgroundBlurRadius`) + prismatic dispersion rim.
 * - Android 11 & older (API < 31, including MIUI): Luminous translucent frosted-glass lens,
 *   Fresnel specular streak, moving internal caustic bounce & touch-tracking highlight.
 * - Physics: AndroidX `SpringAnimation` jelly swell on touch, velocity squash-and-stretch on drag,
 *   animated corner-radii morphing into edge/corner squircles, and damped spring rebound on release.
 */
@SuppressLint("SetTextI18n", "ClickableViewAccessibility")
class SystemOverlayBubbleController(
    private val context: Context,
    private val onHideRequested: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density

    private var bubbleView: MorphingBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null

    private var cardView: LinearLayout? = null
    private var cardParams: WindowManager.LayoutParams? = null

    private var isExpanded = false
    private var lastSnapshot = BubbleOverlaySnapshot()
    private var useLiquidGlass: Boolean = BubbleCapabilities.effectiveLiquidGlass(false)
    private var showCreatorSupportInCard: Boolean = false
    private var snapSpring: SpringAnimation? = null
    private var scaleXSpring: SpringAnimation? = null
    private var scaleYSpring: SpringAnimation? = null

    // Card view references updated live without re-adding windows
    private var cardDot: View? = null
    private var cardTitleText: TextView? = null
    private var cardTitleCycle: TextView? = null
    private var cardSlotButtons: List<TextView> = emptyList()
    private var cardPrSiteBtn: TextView? = null
    private var cardIgSiteBtn: TextView? = null
    private var kpiPaidValue: TextView? = null
    private var kpiTasksValue: TextView? = null
    private var kpiVerifValue: TextView? = null
    private var kpiRejValue: TextView? = null
    private var cardStatusText: TextView? = null
    private var cardAccountText: TextView? = null
    private var cardPauseButton: TextView? = null
    private var cardActionButton: TextView? = null
    private var creatorSupportRow: LinearLayout? = null

    private fun dp(value: Float): Int = (value * density + 0.5f).toInt()
    private fun dpF(value: Float): Float = value * density

    private val overlayWindowType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    fun canDraw(): Boolean = Settings.canDrawOverlays(context)

    fun isShowing(): Boolean = bubbleView != null || cardView != null

    fun show() {
        if (!canDraw()) return
        if (bubbleView == null && cardView == null) {
            attachBubble()
        }
        render(lastSnapshot)
    }

    fun update(snapshot: BubbleOverlaySnapshot) {
        lastSnapshot = snapshot
        if (bubbleView != null || cardView != null) {
            render(snapshot)
        }
    }

    fun hide() {
        cancelBubbleAnimations()
        detachView(bubbleView)
        detachView(cardView)
        bubbleView = null
        bubbleParams = null
        cardView = null
        cardParams = null
        isExpanded = false
    }

    private fun cancelBubbleAnimations() {
        snapSpring?.cancel()
        snapSpring = null
        scaleXSpring?.cancel()
        scaleXSpring = null
        scaleYSpring?.cancel()
        scaleYSpring = null
    }

    private fun detachView(view: View?) {
        if (view != null) {
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
                // Safe cleanup if window was already removed by system
            }
        }
    }

    private fun screenWidth(): Int = context.resources.displayMetrics.widthPixels
    private fun screenHeight(): Int = context.resources.displayMetrics.heightPixels

    private fun attachBubble() {
        // 64dp outer window around a 50dp glass orb so jelly swell & outer glow never clip at edges
        val windowSizePx = dp(64f)
        val params = WindowManager.LayoutParams(
            windowSizePx,
            windowSizePx,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth() - windowSizePx
            y = (screenHeight() * 0.36f).toInt()
        }

        val view = MorphingBubbleView(context, density).apply {
            setLiquidGlassEnabled(useLiquidGlass)
            setShape(BubbleDockShape.EDGE_RIGHT, animate = false)

            var downRawX = 0f
            var downRawY = 0f
            var startX = 0
            var startY = 0
            var moved = false
            var velocityTracker: VelocityTracker? = null

            setOnTouchListener { v, event ->
                val p = bubbleParams ?: return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        snapSpring?.cancel()
                        velocityTracker?.recycle()
                        velocityTracker = if (useLiquidGlass) {
                            VelocityTracker.obtain().apply { addMovement(event) }
                        } else null
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = p.x
                        startY = p.y
                        moved = false

                        if (useLiquidGlass) {
                            setTouchHighlight(event.x, event.y, true)
                            springScaleTo(this, 1.15f, 1.15f, damping = 0.46f, stiffness = 420f)
                        }
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        velocityTracker?.addMovement(event)
                        velocityTracker?.computeCurrentVelocity(1000, 3200f)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        val vy = velocityTracker?.yVelocity ?: 0f

                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (abs(dx) > dp(6f) || abs(dy) > dp(6f)) {
                            moved = true
                        }
                        val sw = screenWidth()
                        val sh = screenHeight()
                        p.x = (startX + dx).coerceIn(0, (sw - p.width).coerceAtLeast(0))
                        p.y = (startY + dy).coerceIn(dp(24f), (sh - p.height - dp(24f)).coerceAtLeast(dp(24f)))

                        if (useLiquidGlass) {
                            // iPhone jelly deformation reactive to drag velocity
                            val stretchX = (1.11f + (abs(vx) / 4800f).coerceAtMost(0.11f) - (abs(vy) / 7600f).coerceAtMost(0.08f))
                                .coerceIn(0.95f, 1.22f)
                            val stretchY = (1.11f + (abs(vy) / 4800f).coerceAtMost(0.11f) - (abs(vx) / 7600f).coerceAtMost(0.08f))
                                .coerceIn(0.95f, 1.22f)
                            v.scaleX = stretchX
                            v.scaleY = stretchY
                            setDragSpecular(vx, vy)
                            setTouchHighlight(event.x, event.y, true)
                        }

                        val nextShape = BubbleDockShape.resolve(
                            x = p.x,
                            y = p.y,
                            screenWidth = sw,
                            screenHeight = sh,
                            viewSizePx = p.width,
                            edgeThresholdPx = dp(30f),
                            cornerThresholdPx = dp(96f),
                        )
                        setShape(nextShape, animate = useLiquidGlass)
                        safeUpdateLayout(this, p)
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val vt = velocityTracker
                        vt?.computeCurrentVelocity(1000, 3200f)
                        val releaseVx = vt?.xVelocity ?: 0f
                        vt?.recycle()
                        velocityTracker = null

                        if (useLiquidGlass) {
                            setTouchHighlight(event.x, event.y, false)
                            setDragSpecular(0f, 0f)
                            springScaleTo(this, 1.0f, 1.0f, damping = 0.40f, stiffness = 320f)
                        } else {
                            v.scaleX = 1f
                            v.scaleY = 1f
                        }

                        if (!moved && event.actionMasked == MotionEvent.ACTION_UP) {
                            expandToCard()
                        } else {
                            snapBubbleToEdgeOrCorner(this, p, releaseVx)
                        }
                        true
                    }
                    else -> false
                }
            }
        }

        try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
            render(lastSnapshot)
        } catch (_: Exception) {
            bubbleView = null
            bubbleParams = null
        }
    }

    private fun springScaleTo(
        target: View,
        targetX: Float,
        targetY: Float,
        damping: Float,
        stiffness: Float,
    ) {
        scaleXSpring?.cancel()
        scaleYSpring?.cancel()
        scaleXSpring = SpringAnimation(target, DynamicAnimation.SCALE_X, targetX).apply {
            spring = SpringForce(targetX).apply {
                dampingRatio = damping
                this.stiffness = stiffness
            }
            start()
        }
        scaleYSpring = SpringAnimation(target, DynamicAnimation.SCALE_Y, targetY).apply {
            spring = SpringForce(targetY).apply {
                dampingRatio = damping
                this.stiffness = stiffness
            }
            start()
        }
    }

    private fun snapBubbleToEdgeOrCorner(
        view: MorphingBubbleView,
        params: WindowManager.LayoutParams,
        releaseVelocityX: Float,
    ) {
        val sw = screenWidth()
        val sh = screenHeight()
        val targetX = if (params.x + params.width / 2 < sw / 2) 0 else (sw - params.width).coerceAtLeast(0)
        val clampedY = params.y.coerceIn(dp(34f), (sh - params.height - dp(44f)).coerceAtLeast(dp(34f)))

        val finalShape = BubbleDockShape.resolve(
            x = targetX,
            y = clampedY,
            screenWidth = sw,
            screenHeight = sh,
            viewSizePx = params.width,
            edgeThresholdPx = dp(12f),
            cornerThresholdPx = dp(96f),
        )
        view.setShape(finalShape, animate = useLiquidGlass)

        snapSpring?.cancel()
        if (!useLiquidGlass) {
            params.x = targetX
            params.y = clampedY
            safeUpdateLayout(view, params)
            return
        }

        val holder = FloatValueHolder(params.x.toFloat())
        snapSpring = SpringAnimation(holder, targetX.toFloat()).apply {
            spring = SpringForce(targetX.toFloat()).apply {
                dampingRatio = 0.58f
                stiffness = 240f
            }
            setStartVelocity(releaseVelocityX.coerceIn(-2400f, 2400f))
            addUpdateListener { _, value, _ ->
                params.x = value.toInt()
                params.y = clampedY
                safeUpdateLayout(view, params)
            }
            start()
        }
    }

    private fun expandToCard() {
        if (isExpanded) return
        cancelBubbleAnimations()
        val savedBubbleY = bubbleParams?.y ?: (screenHeight() * 0.25f).toInt()
        val savedBubbleX = bubbleParams?.x ?: 0
        detachView(bubbleView)
        bubbleView = null

        val cardWidth = dp(268f)
        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useLiquidGlass) {
                    WindowManager.LayoutParams.FLAG_BLUR_BEHIND
                } else 0,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val sw = screenWidth()
            val sh = screenHeight()
            x = if (savedBubbleX + dp(32f) < sw / 2) dp(12f) else (sw - cardWidth - dp(12f)).coerceAtLeast(dp(12f))
            y = savedBubbleY.coerceIn(dp(44f), (sh - dp(296f)).coerceAtLeast(dp(44f)))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useLiquidGlass) {
                try {
                    blurBehindRadius = dp(18f)
                } catch (_: Exception) {
                    // Safe fallback if blur-behind is restricted
                }
            }
        }

        val card = buildExpandedCard()
        try {
            if (useLiquidGlass) {
                card.alpha = 0f
                card.scaleX = 0.80f
                card.scaleY = 0.80f
            }
            windowManager.addView(card, params)
            cardView = card
            cardParams = params
            isExpanded = true
            render(lastSnapshot)
            if (useLiquidGlass) {
                card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(OvershootInterpolator(0.95f))
                    .start()
            }
        } catch (_: Exception) {
            cardView = null
            cardParams = null
            isExpanded = false
            attachBubble()
        }
    }

    private fun collapseToBubble() {
        if (!isExpanded) return
        val lastY = cardParams?.y ?: (screenHeight() * 0.36f).toInt()
        val lastX = cardParams?.x ?: 0
        val onLeft = lastX + dp(125f) < screenWidth() / 2
        detachView(cardView)
        cardView = null
        cardSlotButtons = emptyList()
        cardPrSiteBtn = null
        cardIgSiteBtn = null
        creatorSupportRow = null
        isExpanded = false
        attachBubble()
        bubbleView?.let { bv ->
            bubbleParams?.let { bp ->
                bp.x = if (onLeft) 0 else (screenWidth() - bp.width).coerceAtLeast(0)
                bp.y = lastY.coerceIn(dp(44f), (screenHeight() - bp.height - dp(48f)).coerceAtLeast(dp(44f)))
                bv.setShape(
                    BubbleDockShape.resolve(
                        x = bp.x,
                        y = bp.y,
                        screenWidth = screenWidth(),
                        screenHeight = screenHeight(),
                        viewSizePx = bp.width,
                        edgeThresholdPx = dp(12f),
                        cornerThresholdPx = dp(96f),
                    ),
                    animate = false,
                )
                safeUpdateLayout(bv, bp)
                if (useLiquidGlass) {
                    bv.scaleX = 0.72f
                    bv.scaleY = 0.72f
                    springScaleTo(bv, 1f, 1f, damping = 0.48f, stiffness = 360f)
                }
            }
        }
    }

    private fun safeUpdateLayout(view: View, params: WindowManager.LayoutParams) {
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: Exception) {
            // View might have been removed concurrently
        }
    }

    private fun buildCardBackground(): GradientDrawable =
        if (useLiquidGlass) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#E0223554"),
                    Color.parseColor("#D4162236"),
                    Color.parseColor("#E40D1422"),
                ),
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(20f)
                setStroke(dp(1.4f), Color.parseColor("#98D8F0FF"))
            }
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpF(16f)
                setColor(Color.parseColor("#F5111827"))
                setStroke(dp(1.2f), Color.parseColor("#FF334155"))
            }
        }

    private fun buildExpandedCard(): LinearLayout {
        val radius = dpF(20f)
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = buildCardBackground()
            elevation = dpF(14f)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            setPadding(dp(12f), dp(10f), dp(12f), dp(12f))
        }

        // Draggable Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2f), 0, 0, dp(8f))
            var downRawX = 0f
            var downRawY = 0f
            var startX = 0
            var startY = 0
            setOnTouchListener { _, ev ->
                val p = cardParams ?: return@setOnTouchListener false
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        startX = p.x
                        startY = p.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val sw = screenWidth()
                        val sh = screenHeight()
                        p.x = (startX + (ev.rawX - downRawX).toInt()).coerceIn(dp(6f), (sw - p.width - dp(6f)).coerceAtLeast(dp(6f)))
                        p.y = (startY + (ev.rawY - downRawY).toInt()).coerceIn(dp(28f), (sh - dp(120f)).coerceAtLeast(dp(28f)))
                        safeUpdateLayout(root, p)
                        true
                    }
                    else -> false
                }
            }
        }

        val dot = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8f), dp(8f)).apply { marginEnd = dp(6f) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#10E89F"))
            }
        }
        cardDot = dot

        val title = TextView(context).apply {
            text = "PR SRY"
            setTextColor(Color.parseColor("#F8FAFC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setOnClickListener { openApp() }
        }
        cardTitleText = title

        val cyclePill = TextView(context).apply {
            text = "Libre"
            setTextColor(Color.parseColor("#A7F3D0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(6f), dp(2f), dp(6f), dp(2f))
            background = GradientDrawable().apply {
                cornerRadius = dpF(8f)
                setColor(Color.parseColor("#3810E89F"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(6f) }
        }
        cardTitleCycle = cyclePill

        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }

        val homeBtn = createHeaderIconButton("⌂") {
            BubbleOverlayStateHub.send(BubbleOverlayCommand.OpenHome)
            openApp()
        }
        val minBtn = createHeaderIconButton("—") { collapseToBubble() }
        val closeBtn = createHeaderIconButton("✕") {
            BubbleOverlayStateHub.send(BubbleOverlayCommand.HideOverlay)
            onHideRequested()
        }

        header.addView(dot)
        header.addView(title)
        header.addView(cyclePill)
        header.addView(spacer)
        header.addView(homeBtn)
        header.addView(minBtn)
        header.addView(closeBtn)
        root.addView(header)

        // Professional 4-Browser Multi-Account Switcher Bar
        val slotsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8f) }
        }
        val slotBtns = (1..com.example.domain.MULTI_SLOT_COUNT).map { slotId ->
            TextView(context).apply {
                text = "N$slotId"
                gravity = Gravity.CENTER
                maxLines = 2
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                setPadding(dp(3f), dp(6f), dp(3f), dp(6f))
                layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f).apply {
                    if (slotId < com.example.domain.MULTI_SLOT_COUNT) marginEnd = dp(4f)
                }
                tag = slotId
                setOnClickListener { btn ->
                    if (useLiquidGlass) {
                        btn.animate().scaleX(0.93f).scaleY(0.93f).setDuration(65L).withEndAction {
                            btn.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                        }.start()
                    }
                    val targetSlotId = (btn.tag as? Int) ?: slotId
                    BubbleOverlayStateHub.send(BubbleOverlayCommand.SelectSlot(targetSlotId))
                }
            }
        }
        slotBtns.forEach { slotsRow.addView(it) }
        cardSlotButtons = slotBtns
        root.addView(slotsRow)

        // Compact 2x2 Frosted KPI Grid
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6f) }
        }
        val (paidBox, paidVal) = createKpiTile("Gagné / Payé", "#10E89F", "#4510E89F")
        val (tasksBox, tasksVal) = createKpiTile("Validées", "#60A5FA", "#4560A5FA")
        kpiPaidValue = paidVal
        kpiTasksValue = tasksVal
        (paidBox.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        row1.addView(paidBox)
        row1.addView(tasksBox)
        root.addView(row1)

        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(8f) }
        }
        val (verifBox, verifVal) = createKpiTile("En vérif.", "#FBBF24", "#45FBBF24")
        val (rejBox, rejVal) = createKpiTile("Rejetées", "#FB7185", "#45FB7185")
        kpiVerifValue = verifVal
        kpiRejValue = rejVal
        (verifBox.layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6f)
        row2.addView(verifBox)
        row2.addView(rejBox)
        root.addView(row2)

        val statusTv = TextView(context).apply {
            text = "En veille · Prêt"
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2f), 0, dp(2f), dp(4f))
        }
        cardStatusText = statusTv
        root.addView(statusTv)

        val accountTv = TextView(context).apply {
            text = "Instagram · Cycle #1"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = Typeface.MONOSPACE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(2f), 0, dp(2f), dp(10f))
        }
        cardAccountText = accountTv
        root.addView(accountTv)

        val buttonsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val pauseBtn = TextView(context).apply {
            text = "⏸ Pause"
            gravity = Gravity.CENTER
            visibility = View.GONE
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(6f), dp(9f), dp(6f), dp(9f))
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f).apply {
                marginEnd = dp(6f)
            }
            setOnClickListener { btn ->
                if (useLiquidGlass) {
                    btn.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75L).withEndAction {
                        btn.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                    }.start()
                }
                BubbleOverlayStateHub.send(BubbleOverlayCommand.TogglePauseRunner)
            }
        }
        cardPauseButton = pauseBtn
        buttonsRow.addView(pauseBtn)

        val actionBtn = TextView(context).apply {
            text = "Lancer PR SRY"
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(6f), dp(9f), dp(6f), dp(9f))
            layoutParams = LinearLayout.LayoutParams(0, dp(42f), 1f)
            setOnClickListener { btn ->
                if (useLiquidGlass) {
                    btn.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75L).withEndAction {
                        btn.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                    }.start()
                }
                if (lastSnapshot.runner.isRunning) {
                    showCreatorSupportInCard = true
                    creatorSupportRow?.visibility = View.VISIBLE
                    BubbleOverlayStateHub.send(BubbleOverlayCommand.StopRunner)
                } else {
                    showCreatorSupportInCard = false
                    creatorSupportRow?.visibility = View.GONE
                    BubbleOverlayStateHub.send(BubbleOverlayCommand.StartRunner)
                }
            }
        }
        cardActionButton = actionBtn
        buttonsRow.addView(actionBtn)
        root.addView(buttonsRow)

        // Quick PR.SOCIAL / Instagram Tab Switcher
        val siteRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6f) }
        }
        val prBtn = TextView(context).apply {
            text = "PR.SOCIAL"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1f).apply { marginEnd = dp(5f) }
            setOnClickListener {
                BubbleOverlayStateHub.send(BubbleOverlayCommand.SwitchSite(SiteTarget.PR_SOCIAL))
                openApp()
            }
        }
        val igBtn = TextView(context).apply {
            text = "Instagram"
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setPadding(dp(6f), dp(7f), dp(6f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(0, dp(34f), 1f)
            setOnClickListener {
                BubbleOverlayStateHub.send(BubbleOverlayCommand.SwitchSite(SiteTarget.INSTAGRAM))
                openApp()
            }
        }
        cardPrSiteBtn = prBtn
        cardIgSiteBtn = igBtn
        siteRow.addView(prBtn)
        siteRow.addView(igBtn)
        root.addView(siteRow)

        val supportRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (showCreatorSupportInCard && !lastSnapshot.runner.isRunning) View.VISIBLE else View.GONE
            setPadding(dp(8f), dp(7f), dp(6f), dp(7f))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8f) }
            background = GradientDrawable().apply {
                cornerRadius = dpF(12f)
                setColor(Color.parseColor("#DC13233C"))
                setStroke(dp(1f), Color.parseColor("#991877F2"))
            }

            val avatarView = ImageView(context).apply {
                val bmp = try {
                    BitmapFactory.decodeResource(context.resources, com.example.R.drawable.creator_profile_avatar)
                } catch (_: Exception) {
                    null
                }
                if (bmp != null) setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(34f), dp(34f)).apply {
                    marginEnd = dp(8f)
                }
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setOval(0, 0, view.width, view.height)
                    }
                }
                clipToOutline = true
                foreground = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setStroke(dp(1.5f), Color.parseColor("#FF1877F2"))
                }
            }

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val supportLabel = TextView(context).apply {
                text = CreatorLinks.CREATOR_PAGE_NAME
                setTextColor(Color.parseColor("#F8FAFC"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val supportSub = TextView(context).apply {
                text = "Suivre sur Facebook"
                setTextColor(Color.parseColor("#93C5FD"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            textCol.addView(supportLabel)
            textCol.addView(supportSub)

            val followBtn = TextView(context).apply {
                text = "Suivre"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                background = GradientDrawable().apply {
                    cornerRadius = dpF(9f)
                    setColor(Color.parseColor("#1877F2"))
                }
                setOnClickListener {
                    openCreatorFacebook()
                    showCreatorSupportInCard = false
                    creatorSupportRow?.visibility = View.GONE
                }
            }

            val dismissBtn = TextView(context).apply {
                text = "✕"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#94A3B8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                layoutParams = LinearLayout.LayoutParams(dp(26f), dp(26f)).apply { marginStart = dp(4f) }
                setOnClickListener {
                    showCreatorSupportInCard = false
                    creatorSupportRow?.visibility = View.GONE
                }
            }

            addView(avatarView)
            addView(textCol)
            addView(followBtn)
            addView(dismissBtn)
        }
        creatorSupportRow = supportRow
        root.addView(supportRow)

        return root
    }

    private fun createHeaderIconButton(label: String, onClick: () -> Unit): TextView =
        TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(dp(32f), dp(32f))
            setOnClickListener { onClick() }
        }

    private fun createKpiTile(
        label: String,
        accentHex: String,
        borderHex: String,
    ): Pair<LinearLayout, TextView> {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
            background = GradientDrawable().apply {
                cornerRadius = dpF(11f)
                setColor(Color.parseColor("#4A141E30"))
                setStroke(dp(1f), Color.parseColor(borderHex))
            }
        }
        val valueTv = TextView(context).apply {
            text = "—"
            setTextColor(Color.parseColor(accentHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            maxLines = 1
        }
        val labelTv = TextView(context).apply {
            text = label
            setTextColor(Color.parseColor("#CBD5E1"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            maxLines = 1
        }
        box.addView(valueTv)
        box.addView(labelTv)
        return box to valueTv
    }

    private fun render(snapshot: BubbleOverlaySnapshot) {
        val nextLiquid = BubbleCapabilities.effectiveLiquidGlass(snapshot.forceClassic)
        if (nextLiquid != useLiquidGlass) {
            useLiquidGlass = nextLiquid
            bubbleView?.setLiquidGlassEnabled(nextLiquid)
            cardView?.background = buildCardBackground()
        }

        val runner = snapshot.runner
        if (runner.isRunning) {
            showCreatorSupportInCard = false
        }
        val isResting = (runner.phase == RunnerPhase.BATCH_COOLDOWN || runner.phase == RunnerPhase.RATE_LIMITED) &&
            runner.batchRestRemainingSeconds > 0
        val isAlert = (runner.phase == RunnerPhase.RATE_LIMITED && runner.batchRestRemainingSeconds <= 0) ||
            runner.phase == RunnerPhase.NEEDS_LOGIN ||
            snapshot.hasBlockedAlert

        val accentColor = when {
            runner.isPaused -> Color.parseColor("#F59E0B")
            isResting -> Color.parseColor("#F59E0B")
            isAlert -> Color.parseColor("#F43F5E")
            runner.isRunning -> Color.parseColor("#10E89F")
            else -> Color.parseColor("#60A5FA")
        }

        val (badgeText, subBadgeText) = when {
            runner.isPaused && runner.batchRestRemainingSeconds > 0 ->
                AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds) to "figé"
            runner.isPaused -> "⏸" to "pause"
            isResting -> AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds) to "pause"
            runner.isRunning && !runner.cycleArmed ->
                "${runner.completedInSession}" to "libre"
            runner.isRunning && (runner.waitingForPrPauseAfter50 || runner.completedInSession > AutoTaskEngine.CYCLE_TOTAL_TASKS) ->
                "${runner.completedInSession}" to "/${AutoTaskEngine.CYCLE_TOTAL_TASKS}+"
            runner.isRunning || runner.completedInSession > 0 ->
                "${runner.completedInSession}" to "/${AutoTaskEngine.CYCLE_TOTAL_TASKS}"
            runner.stats.todayCount != null -> "${runner.stats.todayCount}" to "auj."
            else -> "${runner.completedTotal}" to "/${AutoTaskEngine.CYCLE_TOTAL_TASKS}"
        }

        bubbleView?.let { bv ->
            bv.setLiquidGlassEnabled(nextLiquid)
            bv.accentColor = accentColor
            bv.slotCodeText = snapshot.activeSlotShortCode
            bv.badgeText = badgeText
            bv.subBadgeText = subBadgeText
            bv.isRunning = runner.isRunning
            bv.invalidate()
        }

        if (isExpanded) {
            (cardDot?.background as? GradientDrawable)?.setColor(accentColor)
            cardTitleText?.text = "PR SRY · ${snapshot.activeSlotShortCode}"
            cardTitleCycle?.text = AutoTaskEngine.formatCycleBadge(runner)

            // Update dynamic switcher buttons: show only activated/ready/active slots (2, 3, or 4)
            val visibleSlots = snapshot.slots
                .filter { it.isActivated || it.isReady || it.isActive }
                .sortedBy { it.id }
                .ifEmpty { snapshot.slots.sortedBy { it.id }.take(1) }
            cardSlotButtons.forEachIndexed { idx, tv ->
                val s: BubbleSlotSummary? = visibleSlots.getOrNull(idx)
                if (s == null) {
                    tv.visibility = View.GONE
                    return@forEachIndexed
                }
                tv.visibility = View.VISIBLE
                tv.tag = s.id
                (tv.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.marginEnd = if (idx < visibleSlots.lastIndex) dp(4f) else 0
                    tv.layoutParams = lp
                }
                val isActive = s.id == snapshot.activeSlotId
                val slotAccent = try {
                    Color.parseColor(s.accentHex)
                } catch (_: Exception) {
                    Color.parseColor("#10E89F")
                }
                val statusLine = when {
                    s.isRunning -> "● ${s.completedInSession}"
                    s.isPaused -> "⏸"
                    s.cooldownRemainingSec >= 60 -> "${s.cooldownRemainingSec / 60}m"
                    s.cooldownRemainingSec > 0 -> "${s.cooldownRemainingSec}s"
                    s.isActivated -> if (snapshot.relayModeEnabled && snapshot.activatedCount >= 2) "PRÊT" else "ACTIF"
                    s.isReady -> "2/2"
                    else -> "${(if (s.prConnected) 1 else 0) + (if (s.igConnected) 1 else 0)}/2"
                }
                tv.text = "${s.shortCode}\n$statusLine"
                tv.setTextColor(
                    when {
                        s.isRunning -> Color.parseColor("#A7F3D0")
                        isActive -> Color.WHITE
                        s.isActivated || s.isReady -> Color.parseColor("#CBD5E1")
                        else -> Color.parseColor("#94A3B8")
                    }
                )
                tv.background = GradientDrawable().apply {
                    cornerRadius = dpF(10f)
                    setColor(
                        when {
                            isActive -> Color.argb(66, Color.red(slotAccent), Color.green(slotAccent), Color.blue(slotAccent))
                            s.isActivated -> Color.argb(34, Color.red(slotAccent), Color.green(slotAccent), Color.blue(slotAccent))
                            else -> Color.parseColor("#520F172A")
                        }
                    )
                    setStroke(
                        dp(if (isActive) 1.5f else 0.9f),
                        when {
                            s.isRunning -> Color.parseColor("#FF10E89F")
                            isActive -> slotAccent
                            s.isActivated -> slotAccent
                            else -> Color.parseColor("#44FFFFFF")
                        },
                    )
                }
            }

            // Update PR / IG quick tab pills
            val onPr = snapshot.activeSite == SiteTarget.PR_SOCIAL
            cardPrSiteBtn?.apply {
                setTextColor(if (onPr) Color.WHITE else Color.parseColor("#94A3B8"))
                background = GradientDrawable().apply {
                    cornerRadius = dpF(9f)
                    setColor(if (onPr) Color.parseColor("#4460A5FA") else Color.parseColor("#400F172A"))
                    setStroke(dp(1f), if (onPr) Color.parseColor("#FF60A5FA") else Color.parseColor("#30FFFFFF"))
                }
            }
            cardIgSiteBtn?.apply {
                setTextColor(if (!onPr) Color.WHITE else Color.parseColor("#94A3B8"))
                background = GradientDrawable().apply {
                    cornerRadius = dpF(9f)
                    setColor(if (!onPr) Color.parseColor("#44E1306C") else Color.parseColor("#400F172A"))
                    setStroke(dp(1f), if (!onPr) Color.parseColor("#FFE1306C") else Color.parseColor("#30FFFFFF"))
                }
            }

            val paid = runner.stats.balance ?: runner.stats.paidTotal ?: runner.stats.todayGain
            kpiPaidValue?.text = when {
                runner.stats.sessionEarned >= 0.0005 ->
                    String.format(Locale.US, "+$%.3f", runner.stats.sessionEarned)
                paid != null -> String.format(Locale.US, "$%.2f", paid)
                else -> "—"
            }
            kpiTasksValue?.text = if (runner.stats.baselineValidated != null) {
                "+${runner.stats.sessionValidated} (${runner.stats.validated ?: runner.stats.baselineValidated})"
            } else {
                "${runner.stats.validated ?: "—"}"
            }
            kpiVerifValue?.text = when {
                runner.stats.verifying == null -> "—"
                runner.stats.sessionVerifyingDelta > 0 ->
                    "+${runner.stats.sessionVerifyingDelta} (${runner.stats.verifying})"
                runner.stats.sessionVerifyingDelta < 0 ->
                    "${runner.stats.sessionVerifyingDelta} (${runner.stats.verifying})"
                else -> runner.stats.verifying.toString()
            }
            kpiRejValue?.text = if (runner.stats.baselineRejected != null) {
                "+${runner.stats.sessionRejected} (${runner.stats.rejected ?: runner.stats.baselineRejected})"
            } else {
                runner.stats.rejected?.toString() ?: "—"
            }

            cardStatusText?.text = when {
                runner.isPaused && runner.batchRestRemainingSeconds > 0 ->
                    "En pause · chrono figé à ${AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds)}"
                runner.isPaused ->
                    "En pause · appuyez sur Reprendre"
                isResting && runner.pauseReason.isNotBlank() ->
                    "${AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds)} · ${runner.pauseReason}"
                isResting && runner.phase == RunnerPhase.BATCH_COOLDOWN ->
                    "Pause 25 min · reprise dans ${AutoTaskEngine.formatCountdownMmSs(runner.batchRestRemainingSeconds)}"
                else -> "${runner.phase.label} · ${runner.lastDetail}"
            }
            val userLabel = runner.igUsername?.let { "@$it" } ?: "Instagram"
            val cycleLabel = if (!runner.cycleArmed && runner.isRunning) {
                "Mode libre"
            } else {
                "Cycle #${runner.cycleNumber.coerceAtLeast(1)} (${AutoTaskEngine.CYCLE_TOTAL_TASKS})"
            }
            val fleetSuffix = if (snapshot.activatedCount >= 2) {
                if (snapshot.relayModeEnabled) " · Relais (${snapshot.activatedCount})" else " · ${snapshot.activatedCount} actifs"
            } else ""
            val balSuffix = paid?.let { String.format(Locale.US, " · $%.2f", it) } ?: ""
            cardAccountText?.text = "${snapshot.activeSlotLabel} · $userLabel$fleetSuffix · $cycleLabel$balSuffix"

            cardPauseButton?.apply {
                visibility = if (runner.isRunning) View.VISIBLE else View.GONE
                text = if (runner.isPaused) "▶ Reprendre" else "⏸ Pause"
                setTextColor(if (runner.isPaused) Color.parseColor("#052E20") else Color.parseColor("#1F1300"))
                background = GradientDrawable().apply {
                    cornerRadius = dpF(11f)
                    setColor(if (runner.isPaused) Color.parseColor("#10E89F") else Color.parseColor("#F59E0B"))
                    setStroke(dp(1f), Color.parseColor("#55FFFFFF"))
                }
            }

            cardActionButton?.apply {
                text = if (runner.isRunning) "⏹ Arrêter" else "Lancer PR SRY"
                setTextColor(if (runner.isRunning) Color.parseColor("#FFF1F2") else Color.parseColor("#052E20"))
                background = GradientDrawable().apply {
                    cornerRadius = dpF(11f)
                    setColor(if (runner.isRunning) Color.parseColor("#E11D48") else Color.parseColor("#10E89F"))
                    setStroke(dp(1f), Color.parseColor("#55FFFFFF"))
                }
            }

            creatorSupportRow?.visibility =
                if (showCreatorSupportInCard && !runner.isRunning) View.VISIBLE else View.GONE
        }
    }

    private fun openApp() {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Safe no-op
        }
    }

    private fun openCreatorFacebook() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(CreatorLinks.FACEBOOK_URL)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            // Safe no-op
        }
    }

    /**
     * Crystalline Apple Liquid Glass morphing bubble:
     * - Smoothly interpolates corner radii on corner/edge transitions
     * - Translucent luminous refraction interior (blur-friendly on Android 12+, frosted optical glass on Android 11)
     * - Chromatic prism bevel dispersion + directional Fresnel specular glare + opposite caustic bounce
     * - Interactive touch-tracking radial spotlight on press & velocity-reactive glare tilt on drag
     */
    private class MorphingBubbleView(
        context: Context,
        private val density: Float,
    ) : FrameLayout(context) {
        private var currentShape: BubbleDockShape = BubbleDockShape.ORB
        private var liquidGlassEnabled: Boolean = true
        var accentColor: Int = Color.parseColor("#10E89F")
        var slotCodeText: String = "N1"
        var badgeText: String = "0"
        var subBadgeText: String = "/50"
        var isRunning: Boolean = false
        var hasLiveWindowBlur: Boolean = false

        private val glassInset = dp(7f)
        private val currentRadii = FloatArray(8)
        private val startRadii = FloatArray(8)
        private val targetRadii = FloatArray(8)
        private var morphAnimator: ValueAnimator? = null
        private var shimmerAnimator: ValueAnimator? = null
        private var touchAnimator: ValueAnimator? = null

        private var shimmerPhase = 0f
        private var touchFactor = 0f
        private var touchX = 0f
        private var touchY = 0f
        private var specularTiltX = -0.32f
        private var specularTiltY = -0.38f

        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val frostPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val causticPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val touchSpotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val prismPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val hairlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val specArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setShadowLayer(dp(5f), 0f, dp(1.2f), 0xCC000000.toInt())
        }
        private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 241, 245, 249)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            setShadowLayer(dp(3.5f), 0f, dp(0.8f), 0xB8000000.toInt())
        }

        private val glassPath = Path()
        private val innerBevelPath = Path()
        private val outlinePath = Path()
        private val rect = RectF()
        private val innerRect = RectF()

        init {
            setWillNotDraw(false)
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val w = view.width.toFloat()
                    val h = view.height.toFloat()
                    if (w <= 0f || h <= 0f) return
                    rect.set(glassInset, glassInset, w - glassInset, h - glassInset)
                    outlinePath.reset()
                    outlinePath.addRoundRect(rect, currentRadii, Path.Direction.CW)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        outline.setPath(outlinePath)
                    } else {
                        val avgR = currentRadii.average().toFloat()
                        outline.setRoundRect(
                            rect.left.toInt(),
                            rect.top.toInt(),
                            rect.right.toInt(),
                            rect.bottom.toInt(),
                            avgR,
                        )
                    }
                }
            }
        }

        private fun dp(v: Float): Float = v * density

        fun setLiquidGlassEnabled(enabled: Boolean) {
            if (liquidGlassEnabled == enabled) return
            liquidGlassEnabled = enabled
            if (!enabled) {
                shimmerAnimator?.cancel()
                shimmerAnimator = null
                morphAnimator?.cancel()
                morphAnimator = null
                touchAnimator?.cancel()
                touchAnimator = null
                touchFactor = 0f
                scaleX = 1f
                scaleY = 1f
            } else if (isAttachedToWindow) {
                startShimmerLoop()
            }
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (liquidGlassEnabled) {
                startShimmerLoop()
            }
        }

        override fun onDetachedFromWindow() {
            shimmerAnimator?.cancel()
            shimmerAnimator = null
            morphAnimator?.cancel()
            morphAnimator = null
            touchAnimator?.cancel()
            touchAnimator = null
            super.onDetachedFromWindow()
        }

        private var lastShimmerFrameMs = 0L

        private fun startShimmerLoop() {
            if (!liquidGlassEnabled) return
            shimmerAnimator?.cancel()
            shimmerAnimator = ValueAnimator.ofFloat(0f, (Math.PI * 2.0).toFloat()).apply {
                duration = 5600L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener { anim ->
                    val activeMotion = isRunning || touchFactor > 0.02f || morphAnimator?.isRunning == true
                    if (!activeMotion) return@addUpdateListener
                    val now = android.os.SystemClock.uptimeMillis()
                    if (now - lastShimmerFrameMs >= 42L) {
                        lastShimmerFrameMs = now
                        shimmerPhase = anim.animatedValue as Float
                        invalidate()
                    }
                }
                start()
            }
        }

        fun setTouchHighlight(x: Float, y: Float, pressed: Boolean) {
            if (!liquidGlassEnabled) return
            touchX = x
            touchY = y
            val target = if (pressed) 1f else 0f
            touchAnimator?.cancel()
            touchAnimator = ValueAnimator.ofFloat(touchFactor, target).apply {
                duration = if (pressed) 110L else 220L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    touchFactor = anim.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun setDragSpecular(vx: Float, vy: Float) {
            if (!liquidGlassEnabled) return
            val speed = hypot(vx, vy).coerceAtLeast(1f)
            specularTiltX = if (speed > 20f) (-0.32f - (vx / 2600f).coerceIn(-0.35f, 0.35f)) else -0.32f
            specularTiltY = if (speed > 20f) (-0.38f - (vy / 2600f).coerceIn(-0.30f, 0.30f)) else -0.38f
        }

        fun setShape(shape: BubbleDockShape, animate: Boolean) {
            if (currentShape == shape && currentRadii.any { it > 0f }) return
            currentShape = shape
            val innerSize = if (width > 0) (width - glassInset * 2f) else dp(50f)
            computeRadiiFor(shape, innerSize, targetRadii)

            if (!animate || !liquidGlassEnabled || width <= 0) {
                targetRadii.copyInto(currentRadii)
                invalidateOutline()
                invalidate()
                return
            }

            currentRadii.copyInto(startRadii)
            morphAnimator?.cancel()
            morphAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 230L
                interpolator = OvershootInterpolator(0.8f)
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    for (i in 0 until 8) {
                        currentRadii[i] = (startRadii[i] + (targetRadii[i] - startRadii[i]) * t).coerceAtLeast(0f)
                    }
                    invalidateOutline()
                    invalidate()
                }
                start()
            }
        }

        private fun computeRadiiFor(shape: BubbleDockShape, innerHeight: Float, out: FloatArray) {
            val radii = when (shape) {
                BubbleDockShape.ORB -> {
                    val r = innerHeight / 2f
                    floatArrayOf(r, r, r, r, r, r, r, r)
                }
                BubbleDockShape.EDGE_LEFT -> {
                    val inner = dp(22f)
                    val outer = dp(6f)
                    floatArrayOf(outer, outer, inner, inner, inner, inner, outer, outer)
                }
                BubbleDockShape.EDGE_RIGHT -> {
                    val inner = dp(22f)
                    val outer = dp(6f)
                    floatArrayOf(inner, inner, outer, outer, outer, outer, inner, inner)
                }
                BubbleDockShape.CORNER_TL -> {
                    val inner = dp(23f)
                    val outer = dp(7f)
                    floatArrayOf(outer, outer, dp(13f), dp(13f), inner, inner, dp(13f), dp(13f))
                }
                BubbleDockShape.CORNER_TR -> {
                    val inner = dp(23f)
                    val outer = dp(7f)
                    floatArrayOf(dp(13f), dp(13f), outer, outer, dp(13f), dp(13f), inner, inner)
                }
                BubbleDockShape.CORNER_BL -> {
                    val inner = dp(23f)
                    val outer = dp(7f)
                    floatArrayOf(dp(13f), dp(13f), inner, inner, dp(13f), dp(13f), outer, outer)
                }
                BubbleDockShape.CORNER_BR -> {
                    val inner = dp(23f)
                    val outer = dp(7f)
                    floatArrayOf(inner, inner, dp(13f), dp(13f), outer, outer, dp(13f), dp(13f))
                }
            }
            radii.copyInto(out)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (currentRadii.all { it == 0f }) {
                computeRadiiFor(currentShape, (h - glassInset * 2f).coerceAtLeast(dp(40f)), currentRadii)
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            rect.set(glassInset, glassInset, w - glassInset, h - glassInset)
            val innerW = rect.width()
            val innerH = rect.height()
            val cx = w * 0.5f
            val cy = h * 0.5f

            glassPath.reset()
            glassPath.addRoundRect(rect, currentRadii, Path.Direction.CW)

            if (!liquidGlassEnabled) {
                // Lightweight solid classic bubble for Android < 10 or manual classic mode (zero shaders / zero lag)
                bodyPaint.shader = null
                bodyPaint.color = Color.parseColor("#FF151E2E")
                canvas.drawPath(glassPath, bodyPaint)

                hairlinePaint.shader = null
                hairlinePaint.strokeWidth = dp(1.8f)
                hairlinePaint.color = accentColor
                canvas.drawPath(glassPath, hairlinePaint)

                val dotRadius = dp(2.7f)
                dotPaint.color = accentColor
                canvas.drawCircle(cx, rect.top + dp(9.5f), dotRadius, dotPaint)

                drawCounterBadge(canvas, cx, cy, innerW)
                return
            }

            // 1. Soft elevation ambient glow + shadow halo outside glass
            shadowPaint.shader = RadialGradient(
                cx,
                cy + dp(2f),
                innerW * 0.64f,
                intArrayOf(
                    Color.argb(if (isRunning) 92 else 68, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(56, 4, 8, 16),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0.55f, 0.80f, 1.0f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(cx, cy + dp(1.5f), innerW * 0.64f, shadowPaint)

            // 2. Crystalline Liquid Glass interior (luminous frosted top fading into clear refractive lens depth)
            val topAlpha = 128
            val midAlpha = 68
            val botAlpha = 138
            bodyPaint.shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.argb(topAlpha, 232, 244, 255),
                    Color.argb(midAlpha, 54, 84, 132),
                    Color.argb(botAlpha, 12, 20, 36),
                ),
                floatArrayOf(0f, 0.46f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(glassPath, bodyPaint)

            // 3. Frosted luminous sheen + opposite caustic light bounce (simulates convex lens depth)
            val causticAngle = shimmerPhase * 0.5f
            val causticX = cx + innerW * (0.24f * cos(causticAngle) - specularTiltX * 0.45f)
            val causticY = cy + innerH * (0.24f * sin(causticAngle) - specularTiltY * 0.45f)
            causticPaint.shader = RadialGradient(
                causticX,
                causticY,
                innerW * 0.60f,
                intArrayOf(
                    Color.argb(if (isRunning) 118 else 86, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(26, 110, 210, 255),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(glassPath, causticPaint)

            val lightX = cx + innerW * specularTiltX
            val lightY = cy + innerH * specularTiltY
            frostPaint.shader = RadialGradient(
                lightX,
                lightY,
                innerW * 0.72f,
                intArrayOf(
                    Color.argb(138, 255, 255, 255),
                    Color.argb(42, 220, 242, 255),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(glassPath, frostPaint)

            // 4. Interactive touch-tracking glass light bloom (Kyant0 InteractiveHighlight physics)
            if (touchFactor > 0.01f) {
                touchSpotPaint.shader = RadialGradient(
                    touchX,
                    touchY,
                    innerW * 0.70f,
                    intArrayOf(
                        Color.argb((175 * touchFactor).toInt().coerceIn(0, 255), 255, 255, 255),
                        Color.argb((68 * touchFactor).toInt().coerceIn(0, 255), 140, 225, 255),
                        Color.TRANSPARENT,
                    ),
                    null,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawPath(glassPath, touchSpotPaint)
            }

            // 5. Inner curved chromatic RGB dispersion ring (Liquid Glass signature prism bevel)
            val bevelInset = dp(2.0f)
            innerRect.set(
                rect.left + bevelInset,
                rect.top + bevelInset,
                rect.right - bevelInset,
                rect.bottom - bevelInset,
            )
            val innerRadii = FloatArray(8) { idx -> (currentRadii[idx] - bevelInset).coerceAtLeast(0f) }
            innerBevelPath.reset()
            innerBevelPath.addRoundRect(innerRect, innerRadii, Path.Direction.CW)

            val prismShift = shimmerPhase
            prismPaint.strokeWidth = dp(2.6f)
            prismPaint.shader = SweepGradient(
                cx + dp(3f) * cos(prismShift),
                cy + dp(3f) * sin(prismShift),
                intArrayOf(
                    Color.argb(175, 110, 231, 255),
                    Color.argb(230, 255, 255, 255),
                    Color.argb(195, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(165, 255, 115, 200),
                    Color.argb(95, 255, 255, 255),
                    Color.argb(175, 110, 231, 255),
                ),
                null,
            )
            canvas.drawPath(innerBevelPath, prismPaint)

            // 6. Crisp directional specular hairline border around outer rim
            hairlinePaint.strokeWidth = dp(1.1f)
            hairlinePaint.shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(
                    Color.argb(235, 255, 255, 255),
                    Color.argb(110, 195, 235, 255),
                    Color.argb(165, 255, 255, 255),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(glassPath, hairlinePaint)

            // Subtle crisp top-left glass specular crescent
            specArcPaint.strokeWidth = dp(1.4f)
            specArcPaint.strokeCap = Paint.Cap.ROUND
            specArcPaint.color = Color.argb(205, 255, 255, 255)
            val arcMargin = dp(4.5f)
            canvas.drawArc(
                rect.left + arcMargin,
                rect.top + arcMargin,
                rect.right - arcMargin,
                rect.bottom - arcMargin,
                205f,
                68f,
                false,
                specArcPaint,
            )

            // 7. Delicate luminous status dot & floating dual-line crystal counter
            val dotY = rect.top + dp(8.2f)
            if (isRunning) {
                dotPaint.color = Color.argb(95, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                canvas.drawCircle(cx, dotY, dp(4.2f), dotPaint)
            }
            dotPaint.color = accentColor
            canvas.drawCircle(cx, dotY, dp(2.0f), dotPaint)

            drawCounterBadge(canvas, cx, cy, innerW)
        }

        private fun drawCounterBadge(canvas: Canvas, cx: Float, cy: Float, innerW: Float) {
            if (slotCodeText.isNotBlank()) {
                subTextPaint.textSize = dp(6.8f)
                subTextPaint.color = Color.argb(245, 226, 232, 240)
                val topY = cy - dp(12.2f)
                canvas.drawText(slotCodeText, cx, topY, subTextPaint)
            }
            textPaint.textSize = if (badgeText.length >= 4) dp(9.5f) else dp(13.2f)
            val fm = textPaint.fontMetrics
            val mainY = cy + dp(0.6f) - (fm.ascent + fm.descent) / 2f
            canvas.drawText(badgeText, cx, mainY, textPaint)

            if (subBadgeText.isNotEmpty()) {
                subTextPaint.textSize = dp(7.4f)
                subTextPaint.color = Color.argb(235, 241, 245, 249)
                val sfm = subTextPaint.fontMetrics
                val subY = cy + dp(11.0f) - (sfm.ascent + sfm.descent) / 2f
                canvas.drawText(subBadgeText, cx, subY, subTextPaint)
            }
        }
    }
}
