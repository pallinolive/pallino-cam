package it.enricogalli.pallinocam

// Diretta Facebook con un tocco (dalla 26.10.0): l'app crea da sola la diretta sul profilo con la Live Video API
// di Meta, invece di passare da Live Producer. Serve un token utente con il permesso publish_video, generato
// nell'app Meta del circolo (modalità sviluppo) ed esteso a ~60 giorni; si incolla in ⚙ → Facebook.
// Il token è come una password: resta solo nel telefono e non va mai mostrato.
//
// Tutte le funzioni fanno chiamate di rete: vanno usate da un thread a parte, mai dal thread principale.

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Errore restituito da Facebook, con un messaggio già comprensibile. */
class ErroreFacebook(messaggio: String, val codice: Int = 0) : Exception(messaggio)

object DirettaFacebook {

    private const val GRAPH = "https://graph.facebook.com/v26.0"

    data class Profilo(val nome: String, val scadenza: Long /* ms; 0 = non scade */, val permessi: List<String>)
    data class Diretta(val id: String, val indirizzo: String)

    /** Controlla il token: nome del profilo, scadenza e permessi. */
    fun verificaToken(token: String): Profilo {
        val me = chiama("GET", "/me", mapOf("fields" to "id,name"), token)
        // debug_token accetta come "chiave" lo stesso token, perché Enrico è amministratore dell'app Meta
        val dati = chiama("GET", "/debug_token", mapOf("input_token" to token), token).optJSONObject("data") ?: JSONObject()
        if (!dati.optBoolean("is_valid", true)) throw ErroreFacebook("Il token di Facebook non è più valido: generane uno nuovo.", 190)
        val scade = dati.optLong("expires_at", 0L) * 1000
        val permessi = dati.optJSONArray("scopes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        return Profilo(me.optString("name", "?"), scade, permessi)
    }

    /**
     * Crea la diretta e la mette subito in onda appena arriva il video (status=LIVE_NOW).
     * pubblica = false → visibile solo a sé stessi (prove).
     */
    fun creaDiretta(token: String, titolo: String, pubblica: Boolean): Diretta {
        val privacy = JSONObject().put("value", if (pubblica) "EVERYONE" else "SELF").toString()
        val r = chiama("POST", "/me/live_videos", mapOf(
            "status" to "LIVE_NOW",
            "title" to titolo,
            "description" to titolo,
            "privacy" to privacy,
        ), token)
        val id = r.optString("id")
        // secure_stream_url = RTMPS (cifrato), da preferire; stream_url come riserva
        val indirizzo = r.optString("secure_stream_url").ifEmpty { r.optString("stream_url") }
        if (id.isEmpty() || indirizzo.isEmpty()) throw ErroreFacebook("Facebook non ha restituito l'indirizzo della diretta.")
        return Diretta(id, indirizzo)
    }

    /** Chiude la diretta su Facebook: resta pubblicata come video. */
    /** "Profilo: X · scade il …" per ⚙ e per i messaggi della ripresa. */
    fun descrivi(nome: String, scade: Long): String {
        val quando = when {
            scade < 0L -> "scadenza da verificare"
            scade == 0L -> "non scade"
            else -> "scade il " + SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date(scade)) +
                    " (fra " + ((scade - System.currentTimeMillis()) / 86_400_000L) + " giorni)"
        }
        return (if (nome.isNotEmpty()) "Profilo: $nome · " else "") + quando
    }

    fun terminaDiretta(token: String, id: String) {
        chiama("POST", "/$id", mapOf("end_live_video" to "true"), token)
    }

    /**
     * Titolo proposto: la gara pubblicata in corso (come l'overlay ?live: la più aggiornata),
     * oppure, se non ce n'è, solo la data. prova = segue le gare di prova (spunta in ⚙).
     */
    fun titoloProposto(indirizzoDb: String, prova: Boolean, gara: String = ""): String {
        val oggi = SimpleDateFormat("dd/MM/yyyy", Locale.ITALY).format(Date())
        return try {
            val testo = leggi(URL("$indirizzoDb/indice.json"))
            val indice = if (testo.trim() == "null") JSONObject() else JSONObject(testo)
            var scelta: JSONObject? = if (gara.isNotBlank()) indice.optJSONObject(gara) else null   // gara aperta in regia
            if (scelta == null) for (k in indice.keys()) {
                val g = indice.optJSONObject(k) ?: continue
                if (g.optString("stato") != "live") continue
                val diProva = g.optString("vis") == "prova" || g.optBoolean("prova", false)
                if (diProva != prova) continue
                if (scelta == null || g.optLong("aggiornato") > scelta.optLong("aggiornato")) scelta = g
            }
            val g = scelta ?: return "Diretta di biliardo · $oggi"
            val pezzi = mutableListOf<String>()
            val casa = g.optString("casa"); val ospite = g.optString("ospite")
            if (casa.isNotBlank() && ospite.isNotBlank()) {
                pezzi += if (g.optBoolean("trasferta", false)) "$ospite – $casa" else "$casa – $ospite"
            }
            g.optString("titolo").takeIf { it.isNotBlank() }?.let { pezzi += it }
            g.optString("sottotitolo").takeIf { it.isNotBlank() }?.let { pezzi += it }
            pezzi += oggi
            pezzi.joinToString(" · ")
        } catch (e: Exception) {
            "Diretta di biliardo · $oggi"
        }
    }

    // ---------------- Chiamate HTTP ----------------

    private fun chiama(metodo: String, percorso: String, parametri: Map<String, String>, token: String): JSONObject {
        val tutti = parametri + ("access_token" to token)
        val corpo = tutti.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
        val c = (if (metodo == "GET") URL("$GRAPH$percorso?$corpo") else URL("$GRAPH$percorso")).openConnection() as HttpURLConnection
        c.requestMethod = metodo
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        if (metodo == "POST") {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            OutputStreamWriter(c.outputStream, Charsets.UTF_8).use { it.write(corpo) }
        }
        val codiceHttp = try { c.responseCode } catch (e: Exception) {
            throw ErroreFacebook("Facebook non risponde: controlla la connessione.")
        }
        val testo = (if (codiceHttp in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        val j = try { JSONObject(testo) } catch (e: Exception) { JSONObject() }
        val err = j.optJSONObject("error")
        if (err != null || codiceHttp !in 200..299) throw traduci(err, codiceHttp)
        return j
    }

    /** Errori più comuni in italiano; per gli altri il messaggio originale di Facebook. */
    private fun traduci(err: JSONObject?, http: Int): ErroreFacebook {
        val codice = err?.optInt("code", 0) ?: 0
        val originale = err?.optString("error_user_msg")?.ifEmpty { null } ?: err?.optString("message") ?: "errore HTTP $http"
        val testo = when (codice) {
            190 -> "Il token di Facebook è scaduto o non è valido: generane uno nuovo e incollalo in ⚙ → Facebook."
            10, 200, 3 -> "Facebook non dà il permesso di trasmettere (serve publish_video, account idoneo alle dirette).\nDettaglio: $originale"
            4, 17, 32, 613 -> "Troppe richieste a Facebook in poco tempo: riprova fra qualche minuto."
            else -> "Facebook ha risposto: $originale"
        }
        return ErroreFacebook(testo, codice)
    }

    private fun leggi(url: URL): String {
        val c = url.openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        return c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }
}
