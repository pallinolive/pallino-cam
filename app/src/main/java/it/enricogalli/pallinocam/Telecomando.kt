package it.enricogalli.pallinocam

// Telecomando: ascolta il nodo "camera" del database Firebase del sito (scritto dal pannello 📺 Onda della regia).
// Usa lo "streaming REST" di Firebase: una connessione HTTP che resta aperta e riceve una riga
// ogni volta che il nodo cambia (formato text/event-stream). Niente librerie Firebase da installare.
//
// Il nodo è camera = {mic, cam, ov, af, zoom, fuoco, gira, rot, bolla, k, t, guarda}: k è la voce appena cambiata, t l'ora del comando.
// La prima lettura serve solo come punto di partenza (non si riapplicano comandi vecchi);
// poi a ogni t nuovo si avvisa l'app, che applica solo la voce k.

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class Telecomando(
    private val indirizzo: String,
    private val alComando: (JSONObject) -> Unit,   // chiamata dal thread del telecomando
    private val alCollegamento: (Boolean) -> Unit,
    /** camera/gara: la gara aperta in regia con il pannello Onda (stato, non comando): chiamata alla prima lettura e a ogni cambio. */
    private val alGara: (String) -> Unit = {},
) {
    @Volatile private var attivo = false

    /** Ora (del telefono) dell'ultimo "sto guardando" della regia: camera/guarda cambia ogni 15 s
     *  finché il pannello 📺 Onda è aperto. Serve per mandare l'anteprima solo quando qualcuno la guarda. */
    @Volatile var ultimaGuarda = 0L
        private set
    @Volatile private var connessione: HttpURLConnection? = null
    private var filo: Thread? = null

    fun avvia() {
        if (attivo) return
        attivo = true
        filo = Thread { ciclo() }.apply { isDaemon = true; start() }
    }

    fun ferma() {
        attivo = false
        filo?.interrupt()
        runCatching { connessione?.disconnect() }
    }

    private fun ciclo() {
        var stato = JSONObject()
        var ultimoT = 0L
        var primaLettura = true
        var guarda = 0L
        var garaVista: String? = null
        while (attivo) {
            try {
                val c = URL(indirizzo).openConnection() as HttpURLConnection
                connessione = c
                c.setRequestProperty("Accept", "text/event-stream")
                c.connectTimeout = 10_000
                c.readTimeout = 70_000          // Firebase manda un "keep-alive" ogni 30 secondi
                if (c.responseCode != 200) throw Exception("HTTP ${c.responseCode}")
                alCollegamento(true)
                val lettore = BufferedReader(InputStreamReader(c.inputStream, Charsets.UTF_8))
                var evento = ""
                while (attivo) {
                    val riga = lettore.readLine() ?: break
                    when {
                        riga.startsWith("event:") -> {
                            evento = riga.substring(6).trim()
                            if (evento == "cancel" || evento == "auth_revoked") break   // permesso tolto: si riconnette
                        }
                        riga.startsWith("data:") && (evento == "put" || evento == "patch") -> {
                            val msg = JSONObject(riga.substring(5).trim())
                            val percorso = msg.optString("path", "/")
                            val dati = msg.opt("data")
                            if (percorso == "/") {
                                if (evento == "put") stato = (dati as? JSONObject) ?: JSONObject()
                                else (dati as? JSONObject)?.let { p -> p.keys().forEach { stato.put(it, p.get(it)) } }
                            } else {
                                stato.put(percorso.trim('/'), dati)
                            }
                            val g = stato.optLong("guarda", 0)
                            if (g != guarda) { if (!primaLettura) ultimaGuarda = System.currentTimeMillis(); guarda = g }
                            val gg = stato.optString("gara", "")
                            if (gg != garaVista) { garaVista = gg; alGara(gg) }
                            val t = stato.optLong("t", 0)
                            if (primaLettura) {
                                primaLettura = false; ultimoT = t
                            } else if (t != ultimoT) {
                                ultimoT = t
                                alComando(JSONObject(stato.toString()))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // rete assente o caduta: si riprova
            }
            runCatching { connessione?.disconnect() }
            if (attivo) {
                alCollegamento(false)
                try { Thread.sleep(3_000) } catch (_: InterruptedException) { }
            }
        }
    }
}
