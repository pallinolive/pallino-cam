package it.enricogalli.pallinocam

// Invio verso la regia: lo stato del telefono (in diretta, Mbit/s, batteria, microfono…) e una piccola
// anteprima JPEG dell'immagine, nel nodo "telefono" del database del sito.
// Scrivere nel database richiede un utente di Firebase (lo stesso tipo di accesso della regia):
// ci si collega con email e password tramite le API REST di Firebase e si usa il "gettone" (idToken)
// che dura un'ora e si rinnova da solo. Tutto su un thread a parte, uno scritto alla volta.

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

class InvioRegia(
    private val apiKey: String,
    private val indirizzoDb: String,
    private val email: String,
    private val password: String,
    private val alProblema: (String) -> Unit,
) {
    private val coda = Executors.newSingleThreadExecutor()
    private var gettone: String? = null
    private var rinnovo: String? = null
    private var scadenza = 0L
    @Volatile private var fotoInCorso = false
    @Volatile var ultimoErrore: String? = null
        private set

    fun inviaStato(stato: JSONObject) = coda.execute { scrivi("telefono/stato", stato.toString()) }

    /** Una foto alla volta: se la precedente non è ancora partita (rete lenta) questa si salta. */
    fun inviaFoto(dataUrl: String) {
        if (fotoInCorso) return
        fotoInCorso = true
        coda.execute {
            try { scrivi("telefono/foto", JSONObject.quote(dataUrl)) } finally { fotoInCorso = false }
        }
    }

    fun chiudi() = coda.shutdownNow()

    private fun scrivi(percorso: String, json: String) {
        try {
            val t = gettoneValido() ?: return
            val c = URL("$indirizzoDb/$percorso.json?auth=" + URLEncoder.encode(t, "UTF-8")).openConnection() as HttpURLConnection
            c.requestMethod = "PUT"
            c.doOutput = true
            c.connectTimeout = 10_000
            c.readTimeout = 15_000
            c.setRequestProperty("Content-Type", "application/json")
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(json) }
            val codice = c.responseCode
            c.disconnect()
            when (codice) {
                200 -> ultimoErrore = null
                401, 403 -> { gettone = null; segnala("la regia rifiuta i dati: controlla le regole del database (nodo telefono)") }
                else -> segnala("errore $codice")
            }
        } catch (e: Exception) {
            segnala("rete assente")
        }
    }

    private fun segnala(testo: String) {
        if (ultimoErrore != testo) { ultimoErrore = testo; alProblema(testo) }
    }

    /** Accesso con email e password, poi rinnovo del gettone 2 minuti prima che scada. */
    private fun gettoneValido(): String? {
        if (gettone != null && System.currentTimeMillis() < scadenza) return gettone
        val r = rinnovo
        val risposta = if (r != null) {
            posta("https://securetoken.googleapis.com/v1/token?key=$apiKey",
                "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(r, "UTF-8"),
                "application/x-www-form-urlencoded")
        } else {
            posta("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=$apiKey",
                JSONObject().put("email", email).put("password", password).put("returnSecureToken", true).toString(),
                "application/json")
        }
        if (risposta == null) {
            rinnovo = null
            segnala("accesso non riuscito: controlla email e password in ⚙")
            return null
        }
        gettone = risposta.optString("idToken").ifEmpty { risposta.optString("id_token") }
        rinnovo = risposta.optString("refreshToken").ifEmpty { risposta.optString("refresh_token") }
        val secondi = risposta.optString("expiresIn").ifEmpty { risposta.optString("expires_in") }.toLongOrNull() ?: 3600
        scadenza = System.currentTimeMillis() + (secondi - 120) * 1000
        return gettone
    }

    private fun posta(url: String, corpo: String, tipo: String): JSONObject? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("Content-Type", tipo)
        OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(corpo) }
        val ok = c.responseCode == 200
        val testo = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        return if (ok) JSONObject(testo) else null
    }
}
