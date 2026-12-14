package it.enricogalli.pallinocam

import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * Widget: una pagina web sopra il video, nel suo riquadro.
 * x, y, l, a = posizione e misure in frazioni del video (0..1, origine in alto a sinistra).
 * zoom = 100 → un pixel della pagina per un pixel di un video 1280×720 (come la sorgente Browser di OBS).
 * scene = in quali scene compare: 1 = Scena 1, 2 = Scena 2, 3 = tutte e due, 0 = nessuna.
 * Lo stesso indirizzo si può caricare più volte (nomi, posizioni e misure diverse): ogni widget ha il suo id.
 */
data class Widget(
    var id: String,
    var nome: String,
    var url: String,
    var x: Float = 0f, var y: Float = 0f, var l: Float = 1f, var a: Float = 1f,
    var zoom: Int = 100,
    var scene: Int = 1,
) {
    fun inScena(n: Int) = (n == 1 && scene and 1 != 0) || (n == 2 && scene and 2 != 0)

    fun json(): JSONObject = JSONObject()
        .put("id", id).put("n", nome).put("u", url)
        .put("x", x.toDouble()).put("y", y.toDouble()).put("l", l.toDouble()).put("a", a.toDouble())
        .put("z", zoom).put("s", scene)

    /** Tiene il riquadro dentro il video e non più piccolo di un minimo. */
    fun sistema() {
        l = l.coerceIn(0.05f, 1f); a = a.coerceIn(0.05f, 1f)
        x = x.coerceIn(0f, 1f - l); y = y.coerceIn(0f, 1f - a)
        zoom = zoom.coerceIn(10, 400)
    }

    companion object {
        fun da(o: JSONObject) = Widget(
            o.optString("id"), o.optString("n"), o.optString("u"),
            o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(),
            o.optDouble("l", 1.0).toFloat(), o.optDouble("a", 1.0).toFloat(),
            o.optInt("z", 100), o.optInt("s", 1),
        ).apply { sistema() }
    }
}

/**
 * Widget e scene salvati nel telefono (SharedPreferences):
 * "widget" = JSON dell'elenco, "sceneNomi" = i due nomi, "scena" = scena in onda (0 = overlay spento, 1, 2),
 * "ultimaScena" = l'ultima scena accesa (per riaccendere).
 */
object Scene {
    /** Posizioni pronte: nome → x, y, l, a. */
    val POSIZIONI: List<Pair<String, FloatArray>> = listOf(
        "Tutto schermo" to floatArrayOf(0f, 0f, 1f, 1f),
        "Fascia in basso" to floatArrayOf(0f, 0.76f, 1f, 0.24f),
        "Fascia in alto" to floatArrayOf(0f, 0f, 1f, 0.24f),
        "Alto a sinistra" to floatArrayOf(0.02f, 0.03f, 0.2f, 0.2f),
        "Alto a destra" to floatArrayOf(0.78f, 0.03f, 0.2f, 0.2f),
        "Basso a sinistra" to floatArrayOf(0.02f, 0.77f, 0.2f, 0.2f),
        "Basso a destra" to floatArrayOf(0.78f, 0.77f, 0.2f, 0.2f),
    )

    /** Pagine pronte di Pallino Live: nome → indirizzo ({gara} = gara seguita, se no la gara in diretta). */
    val PRONTI: List<Pair<String, String>> = listOf(
        "Fascia (Pallino Live)" to "https://live.pallino.org/?overlay&mini&live",
        "Riepilogo (Pallino Live)" to "https://live.pallino.org/?overlay&riepilogo&live",
        "Tabellone completo (Pallino Live)" to "https://live.pallino.org/?overlay&live",
    )

    fun nuovoId(): String = "w" + System.currentTimeMillis().toString(36) + (0..999).random().toString(36)

    fun carica(pref: SharedPreferences): MutableList<Widget> {
        val testo = pref.getString("widget", null)
        if (testo == null) {
            // Prima apertura dopo la 26.17: le due pagine di prima diventano i widget "Fascia" (Scena 1) e "Riepilogo" (Scena 2)
            val zoom = pref.getInt("zoomOverlay", 100)
            val elenco = mutableListOf<Widget>()
            val f = pref.getString(ImpostazioniActivity.CHIAVI_OVERLAY[0], ImpostazioniActivity.OVERLAY_PREDEFINITI[0]) ?: ""
            val r = pref.getString(ImpostazioniActivity.CHIAVI_OVERLAY[1], ImpostazioniActivity.OVERLAY_PREDEFINITI[1]) ?: ""
            if (f.isNotBlank()) elenco.add(Widget("fascia", "Fascia", f, zoom = zoom, scene = 1))
            if (r.isNotBlank()) elenco.add(Widget("riepilogo", "Riepilogo", r, zoom = zoom, scene = 2))
            val e = pref.edit().putString("widget", JSONArray(elenco.map { it.json() }).toString())
            if (!pref.contains("scena")) e.putInt("scena", if (pref.getBoolean("overlayAcceso", false)) 1 else 0)
            e.apply()
            return elenco
        }
        return try {
            // 26.17.4: le pagine di Pallino Live passano da pallinolive.github.io a live.pallino.org
            val a = JSONArray(testo.replace("https://pallinolive.github.io/", "https://live.pallino.org/"))
            MutableList(a.length()) { Widget.da(a.getJSONObject(it)) }.filter { it.id.isNotBlank() }.toMutableList()
        } catch (e: Exception) { mutableListOf() }
    }

    fun salva(pref: SharedPreferences, elenco: List<Widget>) {
        pref.edit().putString("widget", JSONArray(elenco.map { it.json() }).toString()).apply()
    }

    fun nomi(pref: SharedPreferences): Array<String> = arrayOf(
        pref.getString("scena1", null)?.takeIf { it.isNotBlank() } ?: "Scena 1",
        pref.getString("scena2", null)?.takeIf { it.isNotBlank() } ?: "Scena 2",
    )

    private val LIVE = Regex("([?&])live(?=&|$)")
    private val IMMAGINE = Regex("\\.(png|jpe?g|gif|webp|svg|bmp)(\\?.*)?$", RegexOption.IGNORE_CASE)

    fun eImmagine(url: String) = IMMAGINE.containsMatchIn(url.trim())

    /**
     * Indirizzo da caricare per un widget:
     * - {gara} = gara seguita (aperta in regia); senza gara "gara={gara}" diventa "live";
     * - con la gara della regia, &live diventa &gara=<codice>; senza, con "Segui le gare di prova" si aggiunge &prova;
     * - le pagine overlay di Pallino Live ricevono &fisso: restano visibili, cosa mostrare lo decide la scena.
     */
    fun indirizzo(url: String, gara: String, prova: Boolean): String {
        var u = url.trim()
        if (u.isBlank()) return "about:blank"
        u = if (gara.isNotBlank()) u.replace("{gara}", Uri.encode(gara)) else u.replace("gara={gara}", "live").replace("{gara}", "")
        if (gara.isNotBlank() && LIVE.containsMatchIn(u)) u = u.replace(LIVE, "$1gara=" + Uri.encode(gara))
        else if (prova && LIVE.containsMatchIn(u) && !u.contains("prova")) u += "&prova"
        if ((u.contains("live.pallino.org") || u.contains("pallinolive.github.io")) && Regex("[?&]overlay(?=&|$)").containsMatchIn(u) && !u.contains("fisso")) u += "&fisso"
        return u
    }

    /** Pagina per un'immagine (logo, sponsor): riempie il riquadro senza deformarla, sfondo trasparente. */
    fun paginaImmagine(url: String): String =
        "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width\"><style>" +
        "html,body{margin:0;width:100%;height:100%;background:transparent;overflow:hidden}" +
        "img{width:100%;height:100%;object-fit:contain;display:block}</style></head>" +
        "<body><img src=\"" + url.trim().replace("\"", "%22") + "\" alt=\"\"></body></html>"
}
