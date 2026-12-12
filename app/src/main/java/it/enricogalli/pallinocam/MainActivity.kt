package it.enricogalli.pallinocam

// Pallino Cam – versione 26.15.0
// Una sola schermata: anteprima della fotocamera, pulsanti a destra, cursori in basso (zoom, fuoco, bolla).
// La parte difficile (codifica video/audio e invio RTMP) la fa la libreria RootEncoder.
// Altri file: Telecomando.kt (comandi dalla regia), InvioRegia.kt (stato e anteprima verso la regia),
// FiltroBolla.kt (raddrizza l'immagine).

import android.net.Uri
import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Base64
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.button.MaterialButton
import com.pedro.common.ConnectChecker
import com.pedro.common.StreamingStatsReport
import com.pedro.common.onMainThreadHandler
import com.pedro.encoder.input.gl.render.filters.ViewFilterRender
import com.pedro.encoder.input.sources.audio.MicrophoneSource
import com.pedro.encoder.input.sources.video.Camera2Source
import com.pedro.library.generic.GenericStream
import com.pedro.library.util.QueueAwareBitrateAdapter
import com.pedro.library.view.TakePhotoCallback
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.atan2

class MainActivity : AppCompatActivity(), ConnectChecker {

    // --- Qualità del video (si sceglie in ⚙; per cambiarla l'app si riavvia da sola) ---
    private data class Qualita(val codice: String, val nome: String, val w: Int, val h: Int, val bitrate: Int)
    private val qualita: Qualita by lazy {
        when (pref().getString("qualita", "720")) {
            "540" -> Qualita("540", "540p", 960, 540, 1_200_000)
            "1080" -> Qualita("1080", "1080p", 1920, 1080, 4_500_000)
            else -> Qualita("720", "720p", 1280, 720, 2_500_000)
        }
    }
    private val larghezza get() = qualita.w
    private val altezza get() = qualita.h
    private val bitrateAudio = 128_000

    // --- Oggetti principali ---
    private lateinit var stream: GenericStream
    private lateinit var camera: Camera2Source
    private lateinit var microfono: MicrophoneSource
    private var pronto = false

    // Abbassa la qualità da sola quando la rete rallenta (si può spegnere in ⚙)
    private val adattatore by lazy {
        QueueAwareBitrateAdapter(maxBitrate = qualita.bitrate + bitrateAudio) {
            stream.setVideoBitrateOnFly(it - bitrateAudio)
        }
    }
    private var mbit = 0f

    // --- Elementi della schermata ---
    private lateinit var anteprima: SurfaceView
    private lateinit var txtStato: TextView
    private lateinit var txtRegia: TextView
    private lateinit var btnDiretta: MaterialButton
    private lateinit var btnMic: MaterialButton
    private lateinit var btnCam: MaterialButton
    private lateinit var btnFuoco: MaterialButton
    private lateinit var btnOverlay: MaterialButton
    private lateinit var barZoom: SeekBar
    private lateinit var barFuoco: SeekBar
    private lateinit var barBolla: SeekBar
    private lateinit var txtBolla: TextView
    private lateinit var btnEsposizione: MaterialButton
    private lateinit var barEsposizione: SeekBar
    private lateinit var txtEsposizione: TextView

    private var cameraAccesa = true
    private var fuocoManuale = false

    // --- Comandi nascosti (occhio in alto a sinistra) ---
    private var controlliNascosti = false
    private val idControlli = listOf(R.id.colonna, R.id.pannello, R.id.boxStato)

    // --- Risparmio schermo: in diretta, dopo N secondi senza tocchi, luminosità al minimo e velo nero ---
    private var risparmioAttivo = false
    private var ignoraGesto = false   // il tocco che riaccende lo schermo non deve diventare un comando
    private val risparmio = Runnable { attivaRisparmio() }

    // --- Esposizione: blocco (AE lock) e correzione in EV (più chiaro/più scuro) ---
    private var esposizioneBloccata = false
    private var indiceEv = 0          // passi di correzione della fotocamera (ognuno vale passoEv EV)

    // --- Bolla (raddrizzare l'immagine) ---
    private val filtroBolla = FiltroBolla()
    private var angoloBolla = 0f

    // --- Overlay web: due pagine una sopra l'altra (fascia e riepilogo), come i due widget di PRISM ---
    private lateinit var contenitore: FrameLayout                // i widget, nel loro riquadro; grande come il video
    private val vistaWidget = LinkedHashMap<String, WebView>()   // id del widget → pagina
    private var widgets: MutableList<Widget> = mutableListOf()
    private var scenaInOnda = 0                                  // 0 = overlay spento, 1 = Scena 1, 2 = Scena 2
    private var inModifica: String? = null                       // widget aperto nell'editor di posizione
    private var editor: EditorWidget? = null
    private lateinit var filtroOverlay: ViewFilterRender
    private lateinit var fotoOverlay: ImageView
    private val fogli = arrayOfNulls<Bitmap>(2)   // due "fogli" usati a turno
    private var foglio = 0
    private val orologio = Handler(Looper.getMainLooper())
    private var overlayAttivo = false

    // --- Collegamento con la regia (database Firebase del sito) ---
    private val indirizzoDb = "https://eg-biliardo-live-default-rtdb.europe-west1.firebasedatabase.app"
    private val apiKey = "AIzaSyA-dQjwGq_btLA0r5kWGiGyRDFP_5RghRw"   // la stessa del sito: è pubblica per natura
    private var telecomando: Telecomando? = null
    private var invio: InvioRegia? = null
    private var regiaCollegata = false
    private val lavori = Executors.newSingleThreadExecutor()   // per comprimere le anteprime

    // --- Diretta Facebook con la Live Video API (DirettaFacebook.kt) ---
    private val reteFacebook = Executors.newSingleThreadExecutor()
    private var direttaFacebook: String? = null     // id della diretta creata su Facebook, finché è in onda
    private fun tokenFacebook() = pref().getString("fbToken", "")?.trim() ?: ""
    private fun serverPronto() = !(pref().getString("server", "").isNullOrBlank() || pref().getString("chiave", "").isNullOrBlank())

    // Ultimo messaggio importante (errori della diretta), mandato anche alla regia nello stato
    private var messaggio = ""
    private var messaggioT = 0L
    private fun annota(testo: String) { messaggio = testo; messaggioT = System.currentTimeMillis(); orologio.post(statoSubito) }

    private fun pref() = getSharedPreferences("diretta", Context.MODE_PRIVATE)

    // Chiede i permessi di fotocamera e microfono al primo avvio
    private val richiestaPermessi =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { esito ->
            if (esito.values.all { it }) avvia()
            else {
                Toast.makeText(this, "Servono i permessi di fotocamera e microfono", Toast.LENGTH_LONG).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Schermo sempre acceso e a tutto schermo (niente barre di sistema)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        anteprima = findViewById(R.id.anteprima)
        txtStato = findViewById(R.id.txtStato)
        txtRegia = findViewById(R.id.txtRegia)
        btnDiretta = findViewById(R.id.btnDiretta)
        btnMic = findViewById(R.id.btnMic)
        btnCam = findViewById(R.id.btnCam)
        btnFuoco = findViewById(R.id.btnFuoco)
        btnOverlay = findViewById(R.id.btnOverlay)
        barZoom = findViewById(R.id.barZoom)
        barFuoco = findViewById(R.id.barFuoco)
        barBolla = findViewById(R.id.barBolla)
        txtBolla = findViewById(R.id.txtBolla)
        btnEsposizione = findViewById(R.id.btnEsposizione)
        barEsposizione = findViewById(R.id.barEsposizione)
        txtEsposizione = findViewById(R.id.txtEsposizione)

        val permessi = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
        if (permessi.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }) {
            avvia()
        } else {
            richiestaPermessi.launch(permessi)
        }
    }

    /** Prepara la libreria e collega i pulsanti. Si chiama solo con i permessi concessi. */
    @SuppressLint("ClickableViewAccessibility")
    private fun avvia() {
        camera = Camera2Source(this)
        microfono = MicrophoneSource()
        stream = GenericStream(this, this, camera, microfono)
        stream.getStreamClient().setReTries(10)

        pronto = stream.prepareVideo(larghezza, altezza, qualita.bitrate) &&
                stream.prepareAudio(44100, true, bitrateAudio)
        if (!pronto) {
            if (qualita.codice != "720") {
                // Il telefono non accetta questa risoluzione: si torna a 720p
                Toast.makeText(this, "Questo telefono non accetta ${qualita.nome}: torno a 720p", Toast.LENGTH_LONG).show()
                pref().edit().putString("qualita", "720").apply()
                recreate()
            } else {
                Toast.makeText(this, "Questo telefono non accetta 1280×720", Toast.LENGTH_LONG).show()
            }
            return
        }

        // Overlay pronto PRIMA dell'anteprima, così avviaAnteprima() lo rimette se era acceso
        preparaOverlay()
        // L'overlay riparte com'era all'ultima chiusura dell'app (scena in onda o spento)
        impostaScena(pref().getInt("scena", 0), annuncia = false)
        anteprima16x9()

        // L'anteprima parte quando la superficie di disegno è pronta
        anteprima.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                if (!stream.isOnPreview) avviaAnteprima()
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
                stream.getGlInterface().setPreviewResolution(w, h)
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                if (stream.isOnPreview) stream.stopPreview()
            }
        })
        // Se la superficie esisteva già (permessi concessi dopo l'apertura), parte subito
        if (anteprima.holder.surface?.isValid == true && !stream.isOnPreview) avviaAnteprima()

        // Tocco sull'immagine = metti a fuoco lì (solo con autofocus attivo)
        // Pressione lunga sull'anteprima = mostra/nascondi i comandi (come l'occhio)
        val pressioneLunga = android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onLongPress(e: MotionEvent) { impostaControlli(!controlliNascosti) }
        })
        anteprima.setOnTouchListener { v, evento ->
            pressioneLunga.onTouchEvent(evento)
            if (!fuocoManuale) camera.tapToFocus(v, evento)
            true
        }

        btnDiretta.setOnClickListener { if (stream.isStreaming) fermaDiretta() else avviaDiretta() }
        btnMic.setOnClickListener { impostaMicrofono(microfono.isMuted()) }
        btnCam.setOnClickListener { impostaCamera(!cameraAccesa) }
        btnFuoco.setOnClickListener { impostaFuocoManuale(!fuocoManuale) }
        // 🏷: tocco = alterna Scena 1 / Scena 2 (da spento riaccende l'ultima), pressione lunga = overlay spento
        btnOverlay.setOnClickListener { alternaScena() }
        btnOverlay.setOnLongClickListener { impostaScena(0); true }
        findViewById<Button>(R.id.btnGira).setOnClickListener { giraCamera() }
        btnEsposizione.setOnClickListener { impostaBloccoEsposizione(!esposizioneBloccata) }
        btnEsposizione.setOnLongClickListener { impostaEv(0f); true }
        findViewById<Button>(R.id.btnImpostazioni).setOnClickListener { mostraImpostazioni() }
        findViewById<Button>(R.id.btnBolla).setOnClickListener { bollaAutomatica() }
        findViewById<Button>(R.id.btnControlli).setOnClickListener { impostaControlli(!controlliNascosti) }
        findViewById<Button>(R.id.btnBolla).setOnLongClickListener { impostaBolla(0f); true }

        barZoom.setOnSeekBarChangeListener(cursore { valore -> impostaZoom(valore) })
        barFuoco.setOnSeekBarChangeListener(cursore { valore -> impostaFuoco(valore) })
        barBolla.setOnSeekBarChangeListener(cursore { valore -> impostaBolla((valore - 100) / 10f) })
        barEsposizione.setOnSeekBarChangeListener(cursore { valore -> impostaEv((valore - 20) / 10f) })

        avviaCollegamenti()
        orologio.post(battito)
        aggiornaPulsanti()
        controllaScadenzaToken()
    }

    /**
     * Avvia l'anteprima. Attenzione: fuori diretta, quando l'app va in secondo piano (altra app, schermo spento)
     * la libreria spegne il motore grafico e butta via TUTTI i filtri (bolla e overlay). Se il motore era spento,
     * dopo l'avvio si rimettono i filtri: prima la bolla (così l'overlay resta dritto), poi l'overlay se acceso.
     * (Errore della 0.7: tornando nell'app l'overlay risultava acceso ma non si vedeva più.)
     */
    private fun avviaAnteprima() {
        val gl = stream.getGlInterface()
        val eraFermo = !gl.isRunning()
        stream.startPreview(anteprima)
        if (eraFermo) {
            // anche la fotocamera è ripartita da zero: si rimettono anti-sfarfallio ed esposizione
            orologio.postDelayed({ riapplicaEsposizione() }, 1500)
            gl.addFilter(filtroBolla)
            if (overlayAttivo) {
                // Spegnendo il motore la libreria ha fermato anche il "disegnatore" del filtro:
                // riassegnare la vista lo fa ripartire (errore della 0.7.1)
                filtroOverlay.view = fotoOverlay
                gl.addFilter(filtroOverlay)
            }
        }
    }

    // ---------------- Comandi nascosti ----------------

    /** Nasconde o mostra pulsanti, cursori e scritte; resta solo l'occhio. Il velo del risparmio schermo è a parte. */
    private fun impostaControlli(nascosti: Boolean) {
        controlliNascosti = nascosti
        if (!risparmioAttivo && editor == null) idControlli.forEach { findViewById<View>(it).visibility = if (nascosti) View.INVISIBLE else View.VISIBLE }
        findViewById<MaterialButton>(R.id.btnControlli).setIconResource(if (nascosti) R.drawable.ic_visibility else R.drawable.ic_visibility_off)
    }

    // ---------------- Risparmio schermo ----------------
    //
    // Lo schermo deve restare acceso (spento, Android toglie la fotocamera all'app e la diretta si ferma),
    // ma può stare quasi al buio: meno batteria e meno calore. Ogni tocco rimanda il risparmio;
    // a schermo scuro il primo tocco lo riaccende soltanto.

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (risparmioAttivo && ev.actionMasked == MotionEvent.ACTION_DOWN) {
            disattivaRisparmio()
            ignoraGesto = true
        }
        if (ignoraGesto) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) ignoraGesto = false
            return true
        }
        rimandaRisparmio()
        return super.dispatchTouchEvent(ev)
    }

    private fun rimandaRisparmio() {
        orologio.removeCallbacks(risparmio)
        val secondi = pref().getInt("risparmio", 30)
        if (pronto && secondi > 0 && stream.isStreaming) orologio.postDelayed(risparmio, secondi * 1000L)
    }

    private fun attivaRisparmio() {
        if (!pronto || !stream.isStreaming || risparmioAttivo) return
        risparmioAttivo = true
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        (idControlli + R.id.btnControlli).forEach { findViewById<View>(it).visibility = View.INVISIBLE }
        findViewById<View>(R.id.velo).visibility = View.VISIBLE
        aggiornaVelo()
    }

    private fun disattivaRisparmio() {
        orologio.removeCallbacks(risparmio)
        if (!risparmioAttivo) return
        risparmioAttivo = false
        window.attributes = window.attributes.apply {
            screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        findViewById<View>(R.id.btnControlli).visibility = View.VISIBLE
        impostaControlli(controlliNascosti)   // si torna com'era: comandi visibili o nascosti
        findViewById<View>(R.id.velo).visibility = View.GONE
    }

    private fun aggiornaVelo() {
        if (!risparmioAttivo) return
        findViewById<TextView>(R.id.txtVelo).text = String.format(Locale.ITALY,
            "🔴 In diretta · %.1f Mbit/s%s\nRisparmio schermo · tocca per riattivare",
            mbit, if (cameraAccesa) "" else " · immagine nera")
    }

    // ---------------- Diretta ----------------

    /** LIVE: con il token di Facebook in ⚙ si sceglie dove trasmettere, altrimenti si usa il server di ⚙. */
    private fun avviaDiretta() {
        val server = pref().getString("server", "") ?: ""
        val chiave = pref().getString("chiave", "") ?: ""
        val serverPronto = server.isNotBlank() && chiave.isNotBlank()
        if (tokenFacebook().isEmpty()) {
            if (serverPronto) avviaSuServer() else {
                Toast.makeText(this, "Prima imposta server e chiave, oppure il token di Facebook (⚙)", Toast.LENGTH_LONG).show()
                mostraImpostazioni(0)   // scheda Diretta
            }
            return
        }
        val voci = mutableListOf("Diretta Facebook (automatica)")
        if (serverPronto) voci += "Server di ⚙: " + server.removePrefix("rtmps://").removePrefix("rtmp://").substringBefore('/')
        AlertDialog.Builder(this)
            .setTitle("Dove trasmettere?")
            .setItems(voci.toTypedArray()) { _, n -> if (n == 0) mostraDirettaFacebook() else avviaSuServer() }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun avviaSuServer() {
        val server = pref().getString("server", "") ?: ""
        val chiave = pref().getString("chiave", "") ?: ""
        direttaFacebook = null
        txtStato.text = "Connessione…"
        stream.startStream(server.trimEnd('/') + "/" + chiave)
        aggiornaPulsanti()
    }

    /** Finestra della diretta Facebook: titolo (proposto dalla gara in corso) e pubblico, poi "Vai in diretta". */
    private fun mostraDirettaFacebook() {
        val campoTitolo = EditText(this).apply {
            hint = "Titolo della diretta"
            setText("…")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        }
        val pubblica = pref().getBoolean("fbPubblica", false)
        val gruppo = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            addView(RadioButton(context).apply { id = 2001; text = "Solo io (prova)"; isChecked = !pubblica })
            addView(RadioButton(context).apply { id = 2002; text = "Pubblica"; isChecked = pubblica })
        }
        val contenitore = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(campoTitolo)
            addView(gruppo)
            addView(TextView(context).apply {
                text = "Va sul tuo profilo e parte appena arriva il video. Per il gruppo: Condividi dal post, come sempre."
            })
        }
        // Titolo proposto dalla gara pubblicata in corso (in sottofondo: legge il database del sito)
        val prova = pref().getBoolean("prova", false)
        reteFacebook.execute {
            val t = DirettaFacebook.titoloProposto(indirizzoDb, prova, garaSeguita())
            runOnUiThread { if (campoTitolo.text.toString() == "…") campoTitolo.setText(t) }
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle("Diretta Facebook")
            .setView(ScrollView(this).apply { addView(contenitore) })
            .setPositiveButton("Vai in diretta") { _, _ ->
                val titolo = campoTitolo.text.toString().trim().ifEmpty { "Diretta di biliardo" }
                val tuttiPossonoVedere = gruppo.checkedRadioButtonId == 2002
                pref().edit().putBoolean("fbPubblica", tuttiPossonoVedere).apply()
                creaDirettaFacebook(titolo, tuttiPossonoVedere)
            }
            .setNegativeButton("Annulla", null)
            .create()
        dialogo.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialogo.show()
    }

    private fun creaDirettaFacebook(titolo: String, pubblica: Boolean) {
        val token = tokenFacebook()
        txtStato.text = "Creo la diretta su Facebook…"
        reteFacebook.execute {
            try {
                val d = DirettaFacebook.creaDiretta(token, titolo, pubblica)
                runOnUiThread {
                    annota("")
                    direttaFacebook = d.id
                    txtStato.text = "Connessione a Facebook…"
                    stream.startStream(d.indirizzo)
                    aggiornaPulsanti()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    txtStato.text = "Diretta Facebook non creata"
                    annota("Diretta Facebook non creata: " + (e.message ?: "errore sconosciuto"))
                    mostraErrore("Diretta Facebook non creata", e.message ?: "errore sconosciuto")
                }
            }
        }
    }

    /** STOP: prima si chiude la diretta su Facebook (resta come video), poi si ferma l'invio. */
    private fun fermaDiretta() {
        disattivaRisparmio()
        val id = direttaFacebook
        direttaFacebook = null
        if (id != null) {
            val token = tokenFacebook()
            txtStato.text = "Chiudo la diretta su Facebook…"
            reteFacebook.execute {
                val errore = try { DirettaFacebook.terminaDiretta(token, id); null } catch (e: Exception) { e.message }
                runOnUiThread {
                    stream.stopStream()
                    mbit = 0f
                    if (errore == null) {
                        txtStato.text = "Diretta chiusa su Facebook"
                    } else {
                        txtStato.text = "Diretta fermata"
                        annota("Facebook non ha chiuso la diretta: $errore")
                        mostraErrore("Facebook non ha chiuso la diretta",
                            "$errore\n\nL'invio è fermo: Facebook la chiuderà da solo fra qualche minuto, oppure chiudila da Facebook.")
                    }
                    aggiornaPulsanti()
                }
            }
            return
        }
        stream.stopStream()
        mbit = 0f
        txtStato.text = "Diretta fermata"
        aggiornaPulsanti()
    }

    private fun descriviToken(): String {
        if (tokenFacebook().isEmpty()) return "Nessun token: LIVE usa il server qui sopra."
        return descriviToken(pref().getString("fbNome", "") ?: "", pref().getLong("fbScade", -1L))
    }

    private fun descriviToken(nome: String, scade: Long) = DirettaFacebook.descrivi(nome, scade)

    /** Diretta caduta del tutto: si chiude anche su Facebook, senza messaggi (se non riesce, la chiude Facebook). */
    private fun chiudiFacebookInSilenzio() {
        val id = direttaFacebook ?: return
        direttaFacebook = null
        val token = tokenFacebook()
        reteFacebook.execute { runCatching { DirettaFacebook.terminaDiretta(token, id) } }
    }

    private fun mostraErrore(titolo: String, testo: String) {
        AlertDialog.Builder(this).setTitle(titolo).setMessage(testo).setPositiveButton("OK", null).show()
    }

    /** All'avvio: avviso se il token di Facebook scade fra meno di 7 giorni (scadenza letta con "Verifica" in ⚙). */
    private fun controllaScadenzaToken() {
        if (tokenFacebook().isEmpty()) return
        val scade = pref().getLong("fbScade", 0L)
        if (scade <= 0L) return
        val giorni = ((scade - System.currentTimeMillis()) / 86_400_000L).toInt()
        val testo = when {
            giorni < 0 -> "Il token di Facebook è scaduto: generane uno nuovo e incollalo in ⚙ → Facebook."
            giorni < 7 -> "Il token di Facebook scade fra $giorni giorni: rinnovalo (⚙ → Facebook)."
            else -> return
        }
        mostraErrore("Token di Facebook", testo)
    }

    // ---------------- Microfono e immagine ----------------

    private fun impostaMicrofono(acceso: Boolean) {
        if (acceso) microfono.unMute() else microfono.mute()
        aggiornaPulsanti()
    }

    private fun impostaCamera(accesa: Boolean) {
        if (accesa == cameraAccesa) return
        // La fotocamera resta accesa (anteprima, zoom e fuoco funzionano ancora):
        // si spegne solo l'immagine che va in diretta, che diventa nera. L'audio continua.
        val gl = stream.getGlInterface()
        if (accesa) gl.unMuteVideo() else gl.muteVideo()
        cameraAccesa = accesa
        txtStato.text = when {
            !cameraAccesa -> "Immagine spenta: in diretta va il nero"
            stream.isStreaming -> "🔴 IN DIRETTA"
            else -> "Pronto"
        }
        aggiornaPulsanti()
    }

    // ---------------- Overlay web: widget e scene ----------------
    //
    // 1) Ogni widget è una pagina web (WebView) con sfondo trasparente, nel suo riquadro dentro un contenitore
    //    grande come il video. Il contenitore è attaccato alla finestra (altrimenti le pagine non girano) ma invisibile.
    // 2) Dieci volte al secondo si "fotografa" il contenitore su un foglio trasparente (Bitmap), dal thread principale:
    //    è l'unico da cui una WebView si lascia disegnare. Si disegnano solo i widget visibili (quelli della scena in onda).
    // 3) Il filtro ViewFilterRender della libreria stampa quel foglio sopra la fotocamera.
    // I widget dell'altra scena restano caricati ma nascosti: il passaggio da una scena all'altra è immediato.
    // A 1080p il contenitore è 1920×1080 e lo zoom è ×1,5: stessa impaginazione di un video 1280×720, testo più nitido.

    private fun preparaOverlay() {
        contenitore = FrameLayout(this).apply {
            alpha = 0f            // sullo schermo non si vede: si vede solo dentro il video
            isFocusable = false
            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        }
        findViewById<ViewGroup>(android.R.id.content)
            .addView(contenitore, 0, FrameLayout.LayoutParams(larghezza, altezza))
        caricaOverlay()

        for (i in fogli.indices) fogli[i] = Bitmap.createBitmap(larghezza, altezza, Bitmap.Config.ARGB_8888)
        fotoOverlay = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            measure(
                View.MeasureSpec.makeMeasureSpec(larghezza, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(altezza, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, larghezza, altezza)
        }
        filtroOverlay = ViewFilterRender().apply { targetFps = 10 }
    }

    private val fotografa = object : Runnable {
        override fun run() {
            if (!overlayAttivo) return
            foglio = 1 - foglio
            val bmp = fogli[foglio] ?: return
            val tela = Canvas(bmp)
            tela.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            contenitore.draw(tela)   // i widget nell'ordine dell'elenco: l'ultimo sta sopra
            fotoOverlay.setImageBitmap(bmp)
            orologio.postDelayed(this, 100)
        }
    }

    /** Gara da seguire negli overlay: quella aperta in regia (camera/gara), se la spunta "Segui la gara della regia" è accesa. */
    private fun garaSeguita(): String =
        if (pref().getBoolean("seguiRegia", true)) pref().getString("garaRegia", "") ?: "" else ""

    @SuppressLint("SetJavaScriptEnabled")
    private fun nuovaPagina() = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        setBackgroundColor(Color.TRANSPARENT)
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)   // serve per poterla copiare nel video
        webViewClient = WebViewClient()
        isFocusable = false
    }

    /** Rilegge widget e impostazioni: crea, sposta, ricarica o toglie le pagine. Le pagine già caricate con lo stesso indirizzo non si ricaricano. */
    private fun caricaOverlay() {
        widgets = Scene.carica(pref())
        val prova = pref().getBoolean("prova", false)
        val gara = garaSeguita()
        // pagine di widget eliminati
        val ids = widgets.map { it.id }.toSet()
        vistaWidget.keys.filter { it !in ids }.forEach { id ->
            vistaWidget.remove(id)?.let { contenitore.removeView(it); it.destroy() }
        }
        widgets.forEachIndexed { ordine, w ->
            val pagina = vistaWidget.getOrPut(w.id) { nuovaPagina() }
            if (pagina.parent == null) contenitore.addView(pagina)
            pagina.z = ordine.toFloat()   // ordine dell'elenco: l'ultimo sta sopra
            posiziona(w, pagina)
            val indirizzo = Scene.indirizzo(w.url, gara, prova)
            val chiave = indirizzo + "|" + w.zoom
            if (pagina.tag != chiave) {
                pagina.tag = chiave
                // Zoom 100 = come la sorgente Browser 1280×720 di OBS, qualunque sia la qualità
                pagina.setInitialScale(w.zoom * larghezza / 1280)
                if (Scene.eImmagine(w.url)) pagina.loadDataWithBaseURL(null, Scene.paginaImmagine(w.url), "text/html", "utf-8", null)
                else pagina.loadUrl(indirizzo)
            }
        }
        applicaScena()
    }

    /** Riquadro del widget in pixel del video. */
    private fun posiziona(w: Widget, pagina: WebView) {
        pagina.layoutParams = FrameLayout.LayoutParams((w.l * larghezza).toInt().coerceAtLeast(1), (w.a * altezza).toInt().coerceAtLeast(1)).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = (w.x * larghezza).toInt(); topMargin = (w.y * altezza).toInt()
        }
    }

    /** Mostra i widget della scena in onda (e quello nell'editor); accende o spegne il filtro dell'overlay. */
    private fun applicaScena() {
        widgets.forEach { w ->
            vistaWidget[w.id]?.visibility = if (w.id == inModifica || w.inScena(scenaInOnda)) View.VISIBLE else View.INVISIBLE
        }
        attivaFiltro(scenaInOnda != 0 || inModifica != null)
    }

    private fun attivaFiltro(acceso: Boolean) {
        if (acceso == overlayAttivo) return
        val gl = stream.getGlInterface()
        overlayAttivo = acceso
        // Con il motore grafico spento i filtri non ci sono: li rimette avviaAnteprima()
        if (!acceso) {
            orologio.removeCallbacks(fotografa)
            if (gl.isRunning()) gl.removeFilter(filtroOverlay)
        } else {
            fotografa.run()
            filtroOverlay.view = fotoOverlay
            if (gl.isRunning()) gl.addFilter(filtroOverlay)
        }
        aggiornaPulsanti()
    }

    /** Scena in onda: 0 = overlay spento, 1 o 2. */
    private fun impostaScena(n: Int, annuncia: Boolean = true) {
        val nuova = n.coerceIn(0, 2)
        scenaInOnda = nuova
        val e = pref().edit().putInt("scena", nuova)
        if (nuova != 0) e.putInt("ultimaScena", nuova)
        e.apply()
        applicaScena()
        if (annuncia) annota(if (nuova == 0) "overlay spento" else "in onda: " + Scene.nomi(pref())[nuova - 1])
        if (pronto) orologio.post(statoSubito)
    }

    /** 🏷 e comando V della regia: Scena 1 ↔ Scena 2; da spento riaccende l'ultima. */
    private fun alternaScena() =
        impostaScena(if (scenaInOnda == 0) pref().getInt("ultimaScena", 1) else 3 - scenaInOnda)

    /** Vecchio comando "ov" (overlay acceso/spento): acceso = l'ultima scena. */
    private fun impostaOverlay(acceso: Boolean) =
        impostaScena(if (acceso) (if (scenaInOnda != 0) scenaInOnda else pref().getInt("ultimaScena", 1)) else 0)

    /**
     * L'anteprima occupa il più grande rettangolo 16:9 dello schermo (bande nere ai lati sui telefoni più lunghi):
     * così quello che si vede è esattamente il video, e l'editor dei widget sa dove disegnare.
     */
    private fun anteprima16x9() {
        val radice = anteprima.parent as View
        radice.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val W = r - l; val H = b - t
            if (W <= 0 || H <= 0) return@addOnLayoutChangeListener
            val (w, h) = if (W * 9 > H * 16) Pair(H * 16 / 9, H) else Pair(W, W * 9 / 16)
            val lp = anteprima.layoutParams as FrameLayout.LayoutParams
            if (lp.width != w || lp.height != h || lp.gravity != Gravity.CENTER) {
                anteprima.post { anteprima.layoutParams = FrameLayout.LayoutParams(w, h, Gravity.CENTER) }
            }
        }
    }

    /** Apre l'editor di posizione e misure del widget sopra l'anteprima. */
    private fun apriEditor(id: String) {
        val w = widgets.firstOrNull { it.id == id } ?: return
        chiudiEditor()
        inModifica = id
        applicaScena()
        val radice = anteprima.parent as ViewGroup
        val ed = EditorWidget(this, w,
            alCambio = { cambiato -> vistaWidget[cambiato.id]?.let { pag ->
                posiziona(cambiato, pag)
                val chiave = Scene.indirizzo(cambiato.url, garaSeguita(), pref().getBoolean("prova", false)) + "|" + cambiato.zoom
                if (pag.tag != chiave) { pag.tag = chiave; pag.setInitialScale(cambiato.zoom * larghezza / 1280); pag.reload() }
            } },
            allaFine = { salva ->
                if (salva) Scene.salva(pref(), widgets)
                chiudiEditor()
                if (!salva) caricaOverlay()
                annota(if (salva) "widget “${w.nome}” sistemato" else "posizione annullata")
            })
        editor = ed
        // Mentre si posiziona, via pulsanti, cursori e scritte: restano solo l'anteprima e l'editor
        (idControlli + R.id.btnControlli).forEach { findViewById<View>(it).visibility = View.INVISIBLE }
        // Grande e nella stessa posizione dell'anteprima (16:9)
        val lpA = anteprima.layoutParams as FrameLayout.LayoutParams
        radice.addView(ed, FrameLayout.LayoutParams(lpA.width, lpA.height, Gravity.CENTER))
    }

    private fun chiudiEditor() {
        editor?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val eraAperto = editor != null
        editor = null
        if (eraAperto) {
            findViewById<View>(R.id.btnControlli).visibility = View.VISIBLE
            impostaControlli(controlliNascosti)
        }
        if (inModifica != null) { inModifica = null; applicaScena() }
    }

    // ---------------- Zoom e messa a fuoco ----------------

    private fun impostaZoom(percento: Int) {
        val r = camera.getZoomRange()
        camera.setZoom(r.lower + (r.upper - r.lower) * percento / 100f)
        aggiornaPulsanti()
    }

    private fun impostaFuocoManuale(manuale: Boolean) {
        if (manuale == fuocoManuale) return
        if (!manuale) {
            camera.enableAutoFocus()
            fuocoManuale = false
        } else {
            if (distanzaMinimaFuoco() <= 0f || !camera.disableAutoFocus()) {
                Toast.makeText(this, "Questa fotocamera non permette il fuoco manuale", Toast.LENGTH_LONG).show()
                return
            }
            fuocoManuale = true
            impostaFuoco(barFuoco.progress)
        }
        aggiornaPulsanti()
    }

    /** 0 = lontano (infinito), 100 = il più vicino possibile. */
    private fun impostaFuoco(percento: Int) {
        if (!fuocoManuale) return
        val diottrie = distanzaMinimaFuoco() * percento / 100f
        camera.setCustomRequest { it.set(CaptureRequest.LENS_FOCUS_DISTANCE, diottrie) }
        aggiornaPulsanti()
    }

    /** Valore massimo di messa a fuoco della lente attiva (0 = fuoco fisso, niente manuale). */
    private fun distanzaMinimaFuoco(): Float {
        return try {
            val gestore = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            gestore.getCameraCharacteristics(camera.getCurrentCameraId())
                .get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        } catch (e: Exception) {
            0f
        }
    }

    // ---------------- Esposizione ----------------
    //
    // L'esposizione automatica cambia la luminosità quando qualcuno passa davanti o le luci cambiano.
    // - Lucchetto: blocca l'esposizione com'è in quel momento (CONTROL_AE_LOCK).
    // - Cursore: correzione da −2 a +2 EV (CONTROL_AE_EXPOSURE_COMPENSATION), nei passi che la fotocamera permette.
    // - Sempre: anti-sfarfallio a 50 Hz, la frequenza della corrente in Italia (luci al neon e LED).
    // Pressione lunga sul lucchetto = correzione a 0. Tutto passa da setCustomRequest come il fuoco manuale.

    private fun caratteristiche(): CameraCharacteristics? = try {
        (getSystemService(Context.CAMERA_SERVICE) as CameraManager).getCameraCharacteristics(camera.getCurrentCameraId())
    } catch (e: Exception) { null }

    private fun passoEv(): Float = caratteristiche()?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_STEP)?.toFloat() ?: 0f

    private fun impostaEv(valore: Float) {
        val car = caratteristiche()
        val intervallo = car?.get(CameraCharacteristics.CONTROL_AE_COMPENSATION_RANGE)
        val passo = passoEv()
        if (intervallo == null || passo <= 0f || intervallo.lower == intervallo.upper) {
            Toast.makeText(this, "Questa fotocamera non permette di correggere l'esposizione", Toast.LENGTH_LONG).show()
            return
        }
        indiceEv = Math.round(valore.coerceIn(-2f, 2f) / passo).coerceIn(intervallo.lower, intervallo.upper)
        camera.setCustomRequest { it.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, indiceEv) }
        aggiornaEsposizione()
    }

    private fun impostaBloccoEsposizione(blocca: Boolean) {
        if (blocca && caratteristiche()?.get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) == false) {
            Toast.makeText(this, "Questa fotocamera non permette di bloccare l'esposizione", Toast.LENGTH_LONG).show()
            return
        }
        esposizioneBloccata = blocca
        camera.setCustomRequest { it.set(CaptureRequest.CONTROL_AE_LOCK, blocca) }
        aggiornaEsposizione()
    }

    private fun aggiornaEsposizione() {
        val ev = indiceEv * passoEv()
        barEsposizione.progress = Math.round(ev * 10) + 20
        txtEsposizione.text = if (indiceEv == 0) "0 EV" else String.format(Locale.ITALY, "%+.1f EV", ev)
        aggiornaPulsanti()
    }

    /** Anti-sfarfallio, correzione e blocco: da rimettere quando la fotocamera riparte (avvio, cambio fotocamera). */
    private fun riapplicaEsposizione() {
        camera.setCustomRequest {
            it.set(CaptureRequest.CONTROL_AE_ANTIBANDING_MODE, CaptureRequest.CONTROL_AE_ANTIBANDING_MODE_50HZ)
            it.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, indiceEv)
            it.set(CaptureRequest.CONTROL_AE_LOCK, esposizioneBloccata)
        }
    }

    private fun giraCamera() {
        camera.switchCamera()
        // L'altra fotocamera ha passi diversi: si riparte da esposizione automatica e correzione 0
        indiceEv = 0
        esposizioneBloccata = false
        fuocoManuale = false
        orologio.postDelayed({ riapplicaEsposizione(); aggiornaEsposizione() }, 1500)
    }

    // ---------------- Bolla ----------------

    /** Ruota l'immagine di pochi gradi (positivi = senso antiorario), al massimo ±10°. */
    private fun impostaBolla(gradi: Float) {
        angoloBolla = (Math.round(gradi.coerceIn(-10f, 10f) * 10) / 10f)
        filtroBolla.angolo = angoloBolla
        barBolla.progress = Math.round(angoloBolla * 10) + 100
        txtBolla.text = String.format(Locale.ITALY, "%.1f°", angoloBolla)
        aggiornaPulsanti()
    }

    /**
     * Legge il sensore di gravità e raddrizza da solo. Il telefono è in orizzontale: si portano i valori
     * del sensore (pensati per il telefono in verticale) nelle coordinate dello schermo, scegliendo il verso
     * in cui "in alto" è positivo, poi l'inclinazione è l'angolo tra "in alto" e la verticale dello schermo.
     */
    private fun bollaAutomatica() {
        val sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensore = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensore == null) {
            Toast.makeText(this, "Questo telefono non ha il sensore di gravità", Toast.LENGTH_LONG).show(); return
        }
        val letture = ArrayList<FloatArray>()
        sm.registerListener(object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                letture.add(e.values.copyOf())
                if (letture.size < 15) return
                sm.unregisterListener(this)
                val x = letture.map { it[0] }.average()
                val y = letture.map { it[1] }.average()
                var sx = -y
                var sy = x
                if (sy < 0) { sx = -sx; sy = -sy }
                val gradi = Math.toDegrees(atan2(sx, sy)).toFloat()
                if (abs(gradi) > 10f) {
                    Toast.makeText(this@MainActivity,
                        String.format(Locale.ITALY, "Telefono storto di %.0f°: raddrizzalo un po' a mano", gradi), Toast.LENGTH_LONG).show()
                } else {
                    impostaBolla(gradi)
                    Toast.makeText(this@MainActivity, String.format(Locale.ITALY, "In bolla (%.1f°)", gradi), Toast.LENGTH_SHORT).show()
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }, sensore, SensorManager.SENSOR_DELAY_GAME)
    }

    // ---------------- Collegamento con la regia ----------------

    private fun avviaCollegamenti() {
        telecomando?.ferma(); telecomando = null
        invio?.chiudi(); invio = null
        regiaCollegata = false
        if (!pref().getBoolean("telecomando", true)) { txtRegia.text = "Regia: spenta"; return }
        txtRegia.text = "Regia: collegamento…"
        telecomando = Telecomando("$indirizzoDb/camera.json",
            alComando = { c -> runOnUiThread { eseguiComando(c) } },
            alGara = { g -> runOnUiThread {
                if (g == (pref().getString("garaRegia", "") ?: "")) return@runOnUiThread
                pref().edit().putString("garaRegia", g).apply()
                if (pref().getBoolean("seguiRegia", true)) { caricaOverlay(); orologio.post(statoSubito) }
            } },
            alCollegamento = { ok -> runOnUiThread {
                regiaCollegata = ok
                txtRegia.text = if (ok) "📡 Regia collegata" + (if (invio == null) " (senza anteprima)" else "") else "📡 Regia: non collegata"
            } }).also { it.avvia() }
        // Stato e anteprima verso la regia: solo con un account (email e password) in ⚙
        val email = pref().getString("email", "") ?: ""
        val password = pref().getString("password", "") ?: ""
        if (email.isNotBlank() && password.isNotBlank()) {
            invio = InvioRegia(apiKey, indirizzoDb, email, password,
                alProblema = { testo -> runOnUiThread { txtRegia.text = "📡 Anteprima: $testo" } })
        }
    }

    /** Gare di prova per l'overlay (spunta di ⚙): se cambia, le pagine si ricaricano. */
    private fun impostaProva(prova: Boolean) {
        if (pref().getBoolean("prova", false) == prova) return
        pref().edit().putBoolean("prova", prova).apply()
        caricaOverlay()
        orologio.post(statoSubito)
    }

    /** Applica la sola voce k appena cambiata dal pannello 📺 Onda della regia. */
    private fun eseguiComando(c: JSONObject) {
        if (!pronto) return
        val testo = when (c.optString("k")) {
            "mic" -> { impostaMicrofono(c.optBoolean("mic", true)); if (c.optBoolean("mic", true)) "microfono acceso" else "microfono spento" }
            "cam" -> { impostaCamera(c.optBoolean("cam", true)); if (c.optBoolean("cam", true)) "immagine accesa" else "immagine nera" }
            "ov" -> { impostaOverlay(c.optBoolean("ov", false)); if (c.optBoolean("ov", false)) "overlay acceso" else "overlay spento" }
            "scena" -> {
                val n = c.optInt("scena", 0)
                impostaScena(n, annuncia = false)
                if (n == 0) "overlay spento" else "in onda: " + Scene.nomi(pref())[n.coerceIn(1, 2) - 1]
            }
            "af" -> { impostaFuocoManuale(!c.optBoolean("af", true)); if (fuocoManuale) "fuoco manuale" else "fuoco automatico" }
            "fuoco" -> {
                barFuoco.progress = c.optInt("fuoco", 0).coerceIn(0, 100)
                impostaFuocoManuale(true)
                impostaFuoco(barFuoco.progress)
                "fuoco ${barFuoco.progress}%"
            }
            "zoom" -> {
                barZoom.progress = c.optInt("zoom", 0).coerceIn(0, 100)
                impostaZoom(barZoom.progress)
                "zoom ${barZoom.progress}%"
            }
            "gira" -> { giraCamera(); "cambio fotocamera" }
            "ael" -> { impostaBloccoEsposizione(c.optBoolean("ael", false)); if (esposizioneBloccata) "esposizione bloccata" else "esposizione automatica" }
            "ev" -> { impostaEv(c.optDouble("ev", 0.0).toFloat()); "esposizione " + txtEsposizione.text }
            "rot" -> { impostaBolla(c.optDouble("rot", 0.0).toFloat()); String.format(Locale.ITALY, "bolla %.1f°", angoloBolla) }
            "bolla" -> { bollaAutomatica(); "metti in bolla" }
            "prova" -> {
                impostaProva(c.optBoolean("prova", false))
                if (pref().getBoolean("prova", false)) "overlay: gare di prova" else "overlay: gare pubbliche"
            }
            "avvia" -> {
                // Diretta avviata dalla regia: lv = {dest: "fb"|"srv", titolo, pub, prova}
                if (stream.isStreaming) return
                val lv = c.optJSONObject("lv") ?: JSONObject()
                impostaProva(lv.optBoolean("prova", false))
                if (lv.optString("dest", "fb") == "fb") {
                    if (tokenFacebook().isEmpty()) { annota("Manca il token di Facebook sul telefono (⚙ → Facebook)"); "diretta non avviata: manca il token" }
                    else {
                        val pub = lv.optBoolean("pub", false)
                        pref().edit().putBoolean("fbPubblica", pub).apply()
                        creaDirettaFacebook(lv.optString("titolo").ifBlank { "Diretta di biliardo" }, pub)
                        "avvio diretta Facebook" + if (pub) " (pubblica)" else " (solo io)"
                    }
                } else {
                    if (!serverPronto()) { annota("Server o chiave non impostati sul telefono (⚙)"); "diretta non avviata: server mancante" }
                    else { avviaSuServer(); "avvio diretta sul server" }
                }
            }
            "ferma" -> { if (!stream.isStreaming) return; fermaDiretta(); "diretta fermata" }
            "q" -> {
                // Qualità dalla regia: l'app si riavvia con la nuova risoluzione (solo fuori diretta)
                val q = c.optString("q")
                if (q !in listOf("540", "720", "1080") || q == qualita.codice) return
                pref().edit().putString("qualita", q).apply()
                if (stream.isStreaming) "qualità ${q}p dalla prossima diretta"
                else { recreate(); return }
            }
            else -> return
        }
        txtRegia.text = "📡 Regia: $testo"
    }

    // Ogni secondo: ogni 3 secondi lo stato, ogni 2 secondi l'anteprima (solo se la regia guarda)
    private var battiti = 0
    private val battito = object : Runnable {
        override fun run() {
            battiti++
            if (battiti == 2) riapplicaEsposizione()   // la fotocamera ormai è partita: anti-sfarfallio 50 Hz
            if (battiti % 3 == 0) inviaStato()
            val guarda = telecomando?.ultimaGuarda ?: 0L
            if (battiti % 2 == 0 && System.currentTimeMillis() - guarda < 40_000) inviaAnteprima()
            orologio.postDelayed(this, 1000)
        }
    }

    // Dopo un cambiamento lo stato parte subito (con mezzo secondo di attesa per raggruppare)
    private val statoSubito = Runnable { inviaStato() }

    private fun inviaStato() {
        val i = invio ?: return
        if (!pronto) return
        val batteria = (getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        i.inviaStato(JSONObject()
            .put("live", stream.isStreaming)
            .put("mbit", Math.round(mbit * 10) / 10.0)
            .put("batt", batteria)
            .put("mic", !microfono.isMuted())
            .put("cam", cameraAccesa)
            .put("ov", overlayAttivo)
            .put("scena", scenaInOnda)
            .put("sceneNomi", org.json.JSONArray(Scene.nomi(pref()).toList()))
            .put("af", !fuocoManuale)
            .put("zoom", barZoom.progress)
            .put("fuoco", barFuoco.progress)
            .put("rot", angoloBolla.toDouble())
            .put("ael", esposizioneBloccata)
            .put("prova", pref().getBoolean("prova", false))
            .put("gara", garaSeguita())
            .put("fb", tokenFacebook().isNotEmpty())
            .put("srv", serverPronto())
            .put("dest", if (!stream.isStreaming) "" else if (direttaFacebook != null) "fb" else "srv")
            .put("fbPub", pref().getBoolean("fbPubblica", false))
            .put("msg", messaggio)
            .put("msgT", messaggioT)
            .put("ev", Math.round(indiceEv * passoEv() * 10) / 10.0)
            .put("q", qualita.nome)
            .put("t", System.currentTimeMillis()))
    }

    /** Una foto dell'immagine (con overlay e bolla), piccola e compressa: circa 20–30 KB. */
    private fun inviaAnteprima() {
        val i = invio ?: return
        if (!pronto || !stream.isOnPreview) return
        stream.getGlInterface().takePhoto(TakePhotoCallback { foto ->
            lavori.execute {
                val piccola = Bitmap.createScaledBitmap(foto, 480, 270, true)
                val dati = ByteArrayOutputStream()
                piccola.compress(Bitmap.CompressFormat.JPEG, 60, dati)
                i.inviaFoto("data:image/jpeg;base64," + Base64.encodeToString(dati.toByteArray(), Base64.NO_WRAP))
            }
        })
    }

    // ---------------- Impostazioni ----------------

    /** ⚙: apre la schermata delle impostazioni (ImpostazioniActivity); al ritorno con Salva applica le modifiche. */
    private fun mostraImpostazioni(scheda: Int? = null) {
        orologio.removeCallbacks(risparmio)   // finché ⚙ è aperta niente risparmio
        qualitaPrimaDiImpostazioni = qualita.codice
        apriImpostazioni.launch(android.content.Intent(this, ImpostazioniActivity::class.java).apply {
            if (scheda != null) putExtra(ImpostazioniActivity.EXTRA_SCHEDA, scheda)
        })
    }

    private var qualitaPrimaDiImpostazioni = ""
    private val apriImpostazioni = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { esito ->
        rimandaRisparmio()
        if (esito.resultCode != RESULT_OK) return@registerForActivityResult
        val nuovaQualita = pref().getString("qualita", "720") ?: "720"
        if (nuovaQualita != qualitaPrimaDiImpostazioni) {
            if (stream.isStreaming) {
                Toast.makeText(this, "La nuova qualità vale dal prossimo avvio dell'app", Toast.LENGTH_LONG).show()
            } else {
                recreate()   // l'app si riavvia con la nuova risoluzione
                return@registerForActivityResult
            }
        }
        if (!pref().getBoolean("adatta", true) && stream.isStreaming) stream.setVideoBitrateOnFly(qualita.bitrate)
        caricaOverlay()
        avviaCollegamenti()
        // "Posiziona" o un widget nuovo in ⚙ → Overlay: si apre l'editor sopra l'anteprima
        esito.data?.getStringExtra(ImpostazioniActivity.EXTRA_POSIZIONA)?.let { id -> orologio.postDelayed({ apriEditor(id) }, 300) }
    }

    // ---------------- Aspetto dei pulsanti ----------------

    private val coloreNormale = ColorStateList.valueOf(0x99000000.toInt())
    private val coloreAcceso = ColorStateList.valueOf(0xCC1565C0.toInt())   // blu: funzione attiva
    private val coloreSpento = ColorStateList.valueOf(0xCCB00020.toInt())   // rosso: microfono o immagine spenti

    private fun aggiornaPulsanti() {
        val live = stream.isStreaming
        btnDiretta.text = if (live) "STOP" else "LIVE"
        btnDiretta.setIconResource(if (live) R.drawable.ic_stop else R.drawable.ic_fiber_manual_record)
        btnDiretta.backgroundTintList = ColorStateList.valueOf(if (live) 0xFF7A0000.toInt() else 0xFFCC0000.toInt())

        val micSpento = microfono.isMuted()
        btnMic.setIconResource(if (micSpento) R.drawable.ic_mic_off else R.drawable.ic_mic)
        btnMic.backgroundTintList = if (micSpento) coloreSpento else coloreNormale

        btnCam.setIconResource(if (cameraAccesa) R.drawable.ic_videocam else R.drawable.ic_videocam_off)
        btnCam.backgroundTintList = if (cameraAccesa) coloreNormale else coloreSpento

        btnOverlay.setIconResource(if (overlayAttivo) R.drawable.ic_layers else R.drawable.ic_layers_clear)
        btnOverlay.backgroundTintList = if (overlayAttivo) coloreAcceso else coloreNormale

        btnFuoco.setIconResource(if (fuocoManuale) R.drawable.ic_filter_center_focus else R.drawable.ic_center_focus_strong)
        btnFuoco.backgroundTintList = if (fuocoManuale) coloreAcceso else coloreNormale

        btnEsposizione.setIconResource(if (esposizioneBloccata) R.drawable.ic_lock else R.drawable.ic_lock_open)
        btnEsposizione.backgroundTintList = if (esposizioneBloccata) coloreAcceso else coloreNormale
        barFuoco.isEnabled = fuocoManuale

        orologio.removeCallbacks(statoSubito)
        orologio.postDelayed(statoSubito, 500)
    }

    private fun cursore(azione: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar, valore: Int, dallUtente: Boolean) {
            if (dallUtente) azione(valore)
        }
        override fun onStartTrackingTouch(s: SeekBar) {}
        override fun onStopTrackingTouch(s: SeekBar) {}
    }

    // ---------------- Notizie dalla libreria (arrivano da un altro thread) ----------------

    override fun onConnectionStarted(url: String) {
        adattatore.reset()
    }

    override fun onConnectionSuccess() = onMainThreadHandler {
        txtStato.text = "🔴 IN DIRETTA · ${qualita.nome}" + if (direttaFacebook != null) " · Facebook" else ""
        aggiornaPulsanti()
        rimandaRisparmio()
    }

    override fun onConnectionFailed(reason: String) {
        if (stream.getStreamClient().reTry(5000, reason, null)) {
            onMainThreadHandler { txtStato.text = "Rete persa, riprovo…" }
        } else {
            stream.stopStream()
            onMainThreadHandler {
                disattivaRisparmio()
                chiudiFacebookInSilenzio()
                txtStato.text = "Errore: $reason"
                aggiornaPulsanti()
            }
        }
    }

    override fun onStreamingStats(report: StreamingStatsReport) = onMainThreadHandler {
        if (pref().getBoolean("adatta", true)) adattatore.onStreamingStats(report)
        mbit = report.smoothedBitrate / 1_000_000f
        if (stream.isStreaming) {
            txtStato.text = String.format(Locale.ITALY, "🔴 IN DIRETTA · %s · %.1f Mbit/s", qualita.nome, mbit) +
                    (if (cameraAccesa) "" else " · immagine nera")
            aggiornaVelo()
        }
    }

    override fun onDisconnect() = onMainThreadHandler {
        disattivaRisparmio()
        txtStato.text = "Disconnesso"
        aggiornaPulsanti()
    }

    override fun onAuthError() {
        stream.stopStream()
        onMainThreadHandler {
            disattivaRisparmio()
            chiudiFacebookInSilenzio()
            txtStato.text = "Chiave rifiutata dal server"
            aggiornaPulsanti()
        }
    }

    override fun onAuthSuccess() {}

    override fun onDestroy() {
        super.onDestroy()
        orologio.removeCallbacksAndMessages(null)
        telecomando?.ferma()
        invio?.chiudi()
        lavori.shutdownNow()
        reteFacebook.shutdownNow()
        if (pronto) {
            if (stream.isStreaming) stream.stopStream()
            stream.release()
        }
        vistaWidget.values.forEach { it.destroy() }
    }
}
