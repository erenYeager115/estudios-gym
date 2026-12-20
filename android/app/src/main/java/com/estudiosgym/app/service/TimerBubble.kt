package com.estudiosgym.app.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Chronometer
import android.widget.LinearLayout
import android.widget.TextView
import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.domain.training.WorkoutClock
import com.estudiosgym.app.ui.components.FloatingPosition
import com.estudiosgym.app.ui.components.floatingOffset
import com.estudiosgym.app.ui.components.floatingPositionAt
import com.estudiosgym.app.ui.components.timerActionLabel
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Burbuja con el tiempo del entreno encima de las demás apps (`TYPE_APPLICATION_OVERLAY`). La dibuja el
 * servicio solo si el usuario concedió «Mostrar sobre otras aplicaciones». Usa vistas clásicas, no Compose:
 * un servicio no tiene el ciclo de vida que Compose necesita y así pesa menos.
 *
 * El tiempo lo cuenta el `Chronometer` del sistema (se para solo con la pantalla apagada), sin temporizadores propios.
 * Cualquier fallo del `WindowManager` (permiso retirado a mitad, ventana ya quitada) se traga: la burbuja
 * es un extra y nunca debe cerrar la app ni el servicio.
 */
class TimerBubble(
    private val context: Context,
    private val onPositionChanged: (FloatingPosition) -> Unit,
    private val onToggle: () -> Unit,
    private val onOpen: () -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()

    private var root: LinearLayout? = null
    private var chronometer: Chronometer? = null
    private var toggle: TextView? = null
    private var panel: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var position = FloatingPosition(1f, 0.5f)
    private var expanded = false

    val isShown: Boolean get() = root != null

    /** Pone la burbuja en pantalla. Devuelve false si el sistema no la deja (sin permiso, por ejemplo). */
    fun show(clock: ActiveClock, saved: FloatingPosition): Boolean {
        if (root != null) {
            update(clock)
            return true
        }
        position = saved
        val view = build()
        val layout = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START }
        params = layout
        placeAtPosition(layout)
        return try {
            windowManager.addView(view, layout)
            root = view
            update(clock)
            true
        } catch (e: RuntimeException) {
            // Sin permiso (o retirado justo ahora): sin burbuja, el resto sigue.
            root = null
            chronometer = null
            toggle = null
            panel = null
            params = null
            false
        }
    }

    /** Tiempo y texto del botón de pausa al día. */
    fun update(clock: ActiveClock) {
        val c = chronometer ?: return
        val paused = clock.pausedAt != null
        val elapsed = WorkoutClock.elapsedMs(clock.startedAt, clock.pausedAt, clock.pausedMs, System.currentTimeMillis())
        // En pausa se congela en segundos exactos: unos milisegundos de retraso no pueden saltar al segundo siguiente.
        c.base = SystemClock.elapsedRealtime() - if (paused) elapsed / 1000 * 1000 else elapsed
        if (paused) c.stop() else c.start()
        // El color distingue la pausa sin depender solo de él: el botón del panel también cambia de texto.
        (c.background as? GradientDrawable)?.setColor(if (paused) PAUSED_COLOR else RUNNING_COLOR)
        toggle?.text = timerActionLabel(paused)
        c.contentDescription = if (paused) "Cronómetro del entreno en pausa" else "Cronómetro del entreno"
    }

    /** Vuelve a colocarla (al girar el móvil cambian las medidas de la pantalla). */
    fun reposition() {
        val layout = params ?: return
        placeAtPosition(layout)
        applyLayout()
    }

    fun hide() {
        val view = root ?: return
        root = null
        chronometer?.stop()
        chronometer = null
        toggle = null
        panel = null
        params = null
        expanded = false
        try {
            windowManager.removeViewImmediate(view)
        } catch (e: RuntimeException) {
            // El sistema ya la había quitado (permiso retirado): no hay nada más que hacer.
        }
    }

    // ── Vistas ───────────────────────────────────────────────────────────────

    @SuppressLint("ClickableViewAccessibility")
    private fun build(): LinearLayout {
        val circle = Chronometer(context).apply {
            textSize = 15f
            setTextColor(Color.WHITE)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RUNNING_COLOR) }
            layoutParams = LinearLayout.LayoutParams(dp(BUBBLE_DP), dp(BUBBLE_DP))
            elevation = dp(4).toFloat()
            isClickable = true
        }
        val pause = panelButton("Pausar") { collapse(); onToggle() }
        val back = panelButton("Volver al entreno") { collapse(); onOpen() }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(Color.WHITE) }
            elevation = dp(6).toFloat()
            addView(pause)
            addView(back)
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(circle)
            addView(box, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6)
            })
        }
        circle.setOnTouchListener(DragListener())
        chronometer = circle
        toggle = pause
        panel = box
        return column
    }

    private fun panelButton(label: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        textSize = 15f
        setTextColor(Color.BLACK)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        minWidth = dp(150)
        isClickable = true
        setOnClickListener { onClick() }
    }

    // ── Posición y arrastre ──────────────────────────────────────────────────

    /** Zona libre: la pantalla menos barra de estado y de navegación (valores aproximados del sistema). */
    private fun bounds(): FloatArray {
        val metrics = context.resources.displayMetrics
        val top = systemDimension("status_bar_height").toFloat()
        val bottom = systemDimension("navigation_bar_height").toFloat()
        return floatArrayOf(metrics.widthPixels.toFloat(), (metrics.heightPixels - top - bottom).coerceAtLeast(0f), top)
    }

    private fun systemDimension(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    private fun placeAtPosition(layout: WindowManager.LayoutParams) {
        val (w, h, top) = bounds().let { Triple(it[0], it[1], it[2]) }
        val o = floatingOffset(position, w, h, dp(BUBBLE_DP).toFloat(), dp(MARGIN_DP).toFloat())
        layout.x = o.x.roundToInt()
        layout.y = (o.y + top).roundToInt()
    }

    private fun applyLayout() {
        val view = root ?: return
        val layout = params ?: return
        try {
            windowManager.updateViewLayout(view, layout)
        } catch (e: RuntimeException) {
            // Ventana ya quitada por el sistema: se limpia sin ruido.
            hide()
        }
    }

    private fun toggleExpanded() {
        if (expanded) collapse() else expand()
    }

    private fun expand() {
        val box = panel ?: return
        val column = root ?: return
        val circle = chronometer ?: return
        val layout = params ?: return
        expanded = true
        box.visibility = View.VISIBLE
        // El círculo no se mueve: si el panel no cabe por la derecha se alinea al borde derecho del círculo,
        // y si no cabe por abajo se pone encima.
        val metrics = context.resources.displayMetrics
        box.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val bubble = dp(BUBBLE_DP)
        val gap = dp(6)
        val limitBottom = metrics.heightPixels - systemDimension("navigation_bar_height") - dp(MARGIN_DP)
        val overflowRight = layout.x + maxOf(bubble, box.measuredWidth) > metrics.widthPixels - dp(MARGIN_DP)
        val overflowBottom = layout.y + bubble + gap + box.measuredHeight > limitBottom
        val gravity = if (overflowRight) Gravity.END else Gravity.START
        (circle.layoutParams as LinearLayout.LayoutParams).gravity = gravity
        (box.layoutParams as LinearLayout.LayoutParams).apply {
            this.gravity = gravity
            topMargin = if (overflowBottom) 0 else gap
            bottomMargin = if (overflowBottom) gap else 0
        }
        if (overflowRight && box.measuredWidth > bubble) layout.x -= box.measuredWidth - bubble
        if (overflowBottom) {
            column.removeView(box)
            column.addView(box, 0)
            layout.y -= box.measuredHeight + gap
        }
        column.requestLayout()
        applyLayout()
    }

    private fun collapse() {
        if (!expanded) return
        expanded = false
        val box = panel
        val column = root
        val circle = chronometer
        if (box != null && column != null && circle != null) {
            box.visibility = View.GONE
            (circle.layoutParams as LinearLayout.LayoutParams).gravity = Gravity.START
            (box.layoutParams as LinearLayout.LayoutParams).apply {
                gravity = Gravity.START
                topMargin = dp(6)
                bottomMargin = 0
            }
            if (column.indexOfChild(box) == 0) {
                column.removeView(box)
                column.addView(box)
            }
            column.requestLayout()
        }
        params?.let { placeAtPosition(it) }
        applyLayout()
    }

    private inner class DragListener : View.OnTouchListener {
        private var startX = 0
        private var startY = 0
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            val layout = params ?: return false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = layout.x
                    startY = layout.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) {
                        moved = true
                        if (expanded) {
                            collapse()
                            startX = layout.x
                            startY = layout.y
                        }
                    }
                    if (moved) {
                        val (w, h, top) = bounds().let { Triple(it[0], it[1], it[2]) }
                        val size = dp(BUBBLE_DP).toFloat()
                        val margin = dp(MARGIN_DP).toFloat()
                        // Se pasa por la posición relativa para que el borde la recorte.
                        position = floatingPositionAt(startX + dx, startY + dy - top, w, h, size, margin)
                        placeAtPosition(layout)
                        applyLayout()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) onPositionChanged(position) else {
                        v.performClick()
                        toggleExpanded()
                    }
                }
            }
            return true
        }
    }

    private companion object {
        const val BUBBLE_DP = 64
        const val MARGIN_DP = 8
        val RUNNING_COLOR = Color.parseColor("#1F6F6B")
        val PAUSED_COLOR = Color.parseColor("#6B6B6B")
    }
}
