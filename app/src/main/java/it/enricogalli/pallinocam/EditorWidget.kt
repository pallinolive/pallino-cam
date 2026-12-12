package it.enricogalli.pallinocam

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.widget.PopupMenu
import androidx.core.content.ContextCompat
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton

/**
 * Editor di posizione e misure di un widget, sopra l'anteprima (che è 16:9, grande come il video).
 * Si trascina il riquadro per spostarlo, il quadratino in basso a destra per ridimensionarlo;
 * in alto le posizioni pronte, lo zoom della pagina, Annulla e Fatto.
 * A ogni movimento chiama alCambio: la ripresa sposta subito il widget vero, che si vede nell'anteprima.
 */
@SuppressLint("ViewConstructor")
class EditorWidget(
    context: Context,
    private val w: Widget,
    private val alCambio: (Widget) -> Unit,
    private val allaFine: (salva: Boolean) -> Unit,
) : FrameLayout(context) {

    private val dp = resources.displayMetrics.density
    private val riquadro = Riquadro()
    private val txtZoom = TextView(context)
    private val originale = w.copy()
    private val barra = barra()
    private var barraInAlto: Boolean? = null

    init {
        setBackgroundColor(0x33000000)
        isClickable = true
        addView(riquadro, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(barra, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        aggiornaZoom(); spostaBarra()
    }

    private fun px(v: Int) = (v * dp).toInt()

    /** Pulsante piccolo e squadrato; "pieno" = verde (Fatto). */
    private fun bottone(testo: String, pieno: Boolean = false, azione: (View) -> Unit) =
        MaterialButton(context).apply {
            text = testo; isAllCaps = false; textSize = 13f; maxLines = 1
            minWidth = 0; minimumWidth = 0; minHeight = px(36); minimumHeight = px(36)
            insetTop = 0; insetBottom = 0
            cornerRadius = px(6)
            setPadding(px(12), 0, px(12), 0)
            if (pieno) {
                backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.pallino_verde))
                setTextColor(Color.WHITE)
            } else {
                backgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
                setTextColor(Color.WHITE)
            }
            setOnClickListener { azione(it) }
        }

    private fun LinearLayout.metti(v: View, sx: Int = 3) =
        addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(px(sx), 0, px(3), 0) })

    private fun barra(): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(px(6), px(4), px(6), px(4))
        background = GradientDrawable().apply { setColor(0xE614181F.toInt()); cornerRadius = 10 * dp }
        metti(bottone("Posizione ▾") { v ->
            PopupMenu(context, v).apply {
                Scene.POSIZIONI.forEachIndexed { n, (nome, _) -> menu.add(0, n, n, nome) }
                setOnMenuItemClickListener { m ->
                    val p = Scene.POSIZIONI[m.itemId].second
                    w.x = p[0]; w.y = p[1]; w.l = p[2]; w.a = p[3]; cambiato(); true
                }
            }.show()
        }, 0)
        metti(bottone("−") { w.zoom -= 10; cambiato(); aggiornaZoom() }, 10)
        metti(txtZoom.apply { setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER; minWidth = px(44) }, 0)
        metti(bottone("+") { w.zoom += 10; cambiato(); aggiornaZoom() }, 0)
        metti(bottone("Annulla") {
            w.x = originale.x; w.y = originale.y; w.l = originale.l; w.a = originale.a; w.zoom = originale.zoom
            alCambio(w); allaFine(false)
        }, 14)
        metti(bottone("Fatto", pieno = true) { allaFine(true) })
    }

    /** La barra sta in alto, ma scende in basso quando il widget sta nella parte alta dello schermo. */
    private fun spostaBarra() {
        val inAlto = !(w.y < 0.25f && w.a < 0.6f)
        if (inAlto == barraInAlto && barra.layoutParams != null) return
        barraInAlto = inAlto
        (barra.layoutParams as? LayoutParams)?.let {
            it.gravity = (if (inAlto) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL
            it.setMargins(0, px(6), 0, px(6))
            barra.layoutParams = it
        }
    }

    private fun aggiornaZoom() { txtZoom.text = "${w.zoom}%" }

    private fun cambiato() { w.sistema(); riquadro.invalidate(); spostaBarra(); alCambio(w) }

    /** Il riquadro del widget, disegnato sopra l'anteprima, con il quadratino per ridimensionare. */
    private inner class Riquadro : View(context) {
        private val bordo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 2.5f * dp; color = 0xFFFFD54F.toInt()
            pathEffect = DashPathEffect(floatArrayOf(10 * dp, 6 * dp), 0f)
        }
        private val velo = Paint().apply { color = 0x22FFD54F }
        private val maniglia = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD54F.toInt() }
        private val testo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * dp; setShadowLayer(3f, 0f, 0f, Color.BLACK) }
        private val r = RectF()
        private val lato = 26 * dp
        private var modo = 0          // 0 niente, 1 sposta, 2 ridimensiona
        private var x0 = 0f; private var y0 = 0f
        private val inizio = FloatArray(4)

        override fun onDraw(c: Canvas) {
            r.set(w.x * width, w.y * height, (w.x + w.l) * width, (w.y + w.a) * height)
            c.drawRect(r, velo); c.drawRect(r, bordo)
            c.drawRect(r.right - lato, r.bottom - lato, r.right, r.bottom, maniglia)
            c.drawText(w.nome, r.left + 6 * dp, r.top + 18 * dp, testo)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    r.set(w.x * width, w.y * height, (w.x + w.l) * width, (w.y + w.a) * height)
                    val margine = 18 * dp
                    modo = when {
                        e.x > r.right - lato - margine && e.x < r.right + margine && e.y > r.bottom - lato - margine && e.y < r.bottom + margine -> 2
                        r.contains(e.x, e.y) -> 1
                        else -> 0
                    }
                    x0 = e.x; y0 = e.y
                    inizio[0] = w.x; inizio[1] = w.y; inizio[2] = w.l; inizio[3] = w.a
                    return modo != 0
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.x - x0) / width; val dy = (e.y - y0) / height
                    if (modo == 1) { w.x = inizio[0] + dx; w.y = inizio[1] + dy }
                    else if (modo == 2) { w.l = inizio[2] + dx; w.a = inizio[3] + dy }
                    if (modo != 0) cambiato()
                    return modo != 0
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { modo = 0; return true }
            }
            return false
        }
    }
}
