package it.enricogalli.pallinocam

// Impostazioni (dalla 26.13.0): una schermata a parte, al posto della vecchia finestra lunga, divisa in schede
// Diretta · Video · Overlay · Regia · Schermo. Si può tenere anche in verticale, così la tastiera non copre i campi.
// Salva = scrive le preferenze e torna alla ripresa (che applica le modifiche); Annulla o Indietro = non cambia niente.

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import android.text.TextUtils
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.util.concurrent.Executors

class ImpostazioniActivity : AppCompatActivity() {

    companion object {
        /** Indirizzi predefiniti delle due pagine dell'overlay (fascia e riepilogo), usati anche dalla ripresa. */
        val CHIAVI_OVERLAY = arrayOf("overlay", "overlay2")
        val OVERLAY_PREDEFINITI = arrayOf(
            "https://pallinolive.github.io/?overlay&mini&live",
            "https://pallinolive.github.io/?overlay&riepilogo&live"
        )
        const val EXTRA_POSIZIONA = "posiziona"   // al ritorno: id del widget da sistemare nell'editor sopra l'anteprima
        const val EXTRA_SCHEDA = "scheda"   // scheda da aprire: 0 Diretta, 1 Video, 2 Overlay, 3 Regia, 4 Schermo, 5 Info
        private val SCHEDE = listOf("Diretta", "Video", "Overlay", "Regia", "Schermo", "Info")
        private const val MANUALE = "https://pallinolive.github.io/manuale-cam.html"
        private const val PRIVACY = "https://pallinolive.github.io/privacy.html"
        private const val SITO = "https://pallinolive.github.io/"
        private const val EMAIL = "e.galli76@gmail.com"
        private val QUALITA = listOf(
            "540" to "540p · 1,2 Mbit/s – rete debole",
            "720" to "720p · 2,5 Mbit/s – consigliata",
            "1080" to "1080p · 4,5 Mbit/s – testo più nitido, serve una rete buona",
        )
    }

    private lateinit var pref: SharedPreferences
    private val rete = Executors.newSingleThreadExecutor()
    private val pannelli = ArrayList<View>()

    // Campi
    private lateinit var campoToken: TextInputEditText
    private lateinit var txtToken: TextView
    private lateinit var campoServer: TextInputEditText
    private lateinit var campoChiave: TextInputEditText
    private lateinit var gruppoQualita: RadioGroup
    private lateinit var spuntaAdatta: CheckBox
    private lateinit var widgets: MutableList<Widget>
    private lateinit var boxWidget: LinearLayout
    private lateinit var campiScene: List<TextInputEditText>
    private lateinit var spuntaProva: CheckBox
    private lateinit var spuntaSeguiRegia: CheckBox
    private lateinit var spuntaRegia: CheckBox
    private lateinit var campoEmail: TextInputEditText
    private lateinit var campoPassword: TextInputEditText
    private lateinit var campoRisparmio: TextInputEditText

    private val dp get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pref = getSharedPreferences("diretta", Context.MODE_PRIVATE)

        val radice = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        radice.addView(intestazione())
        val schede = TabLayout(this).apply {
            tabMode = TabLayout.MODE_SCROLLABLE
            SCHEDE.forEach { addTab(newTab().setText(it)) }
        }
        radice.addView(schede)

        pannelli += pannelloDiretta()
        pannelli += pannelloVideo()
        pannelli += pannelloOverlay()
        pannelli += pannelloRegia()
        pannelli += pannelloSchermo()
        pannelli += pannelloInfo()
        val contenitore = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pannelli.forEach { contenitore.addView(it) }
        radice.addView(ScrollView(this).apply { addView(contenitore) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(radice)

        // Margini per barra di stato e tastiera (edge-to-edge)
        ViewCompat.setOnApplyWindowInsetsListener(radice) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }

        schede.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(t: TabLayout.Tab) { mostra(t.position) }
            override fun onTabUnselected(t: TabLayout.Tab) {}
            override fun onTabReselected(t: TabLayout.Tab) {}
        })
        val iniziale = intent.getIntExtra(EXTRA_SCHEDA, pref.getInt("schedaImpostazioni", 0)).coerceIn(0, SCHEDE.size - 1)
        schede.getTabAt(iniziale)?.select()
        mostra(iniziale)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { setResult(Activity.RESULT_CANCELED); finish() }
        })
    }

    private fun mostra(n: Int) {
        pannelli.forEachIndexed { i, v -> v.visibility = if (i == n) View.VISIBLE else View.GONE }
        pref.edit().putInt("schedaImpostazioni", n).apply()
    }

    override fun onDestroy() {
        super.onDestroy()
        rete.shutdownNow()
    }

    // ---------------- Intestazione: titolo, versione, Annulla / Salva ----------------

    private fun intestazione(): View {
        val versione = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(16), px(8), px(8), px(4))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply { text = "Impostazioni"; textSize = 22f; setTypeface(typeface, Typeface.BOLD) })
                addView(TextView(context).apply { text = "Pallino Cam $versione"; textSize = 12f; alpha = 0.7f })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(MaterialButton(context, null, com.google.android.material.R.attr.borderlessButtonStyle).apply {
                text = "Annulla"; setOnClickListener { setResult(Activity.RESULT_CANCELED); finish() }
            })
            addView(MaterialButton(context).apply { text = "Salva"; setOnClickListener { salva() } })
        }
    }

    // ---------------- Schede ----------------

    private fun pannelloDiretta(): View {
        campoToken = TextInputEditText(this)
        txtToken = nota(descriviToken())
        campoServer = TextInputEditText(this)
        campoChiave = TextInputEditText(this)
        return pannello(
            scheda("Facebook – diretta con un tocco",
                nota("Con il token, LIVE (o “Avvia diretta” dalla regia) crea da sola la diretta sul tuo profilo. " +
                        "Il token è come una password: non mostrarlo e non mandarlo in chat."),
                campo(campoToken, "Token di Facebook (publish_video)", pref.getString("fbToken", ""), segreto = true),
                riga(
                    bottone("📋 Incolla") { incolla(campoToken); verificaToken() },
                    bottone("Verifica") { verificaToken() },
                    bottone("🗑 Cancella") { campoToken.setText(""); txtToken.text = descriviToken("") },
                ),
                txtToken,
            ),
            scheda("Altro server – YouTube o RTMP",
                nota("Usato da LIVE quando scegli “Server” (YouTube) o se non c'è il token di Facebook."),
                riga(
                    bottone("YouTube") { campoServer.setText("rtmp://a.rtmp.youtube.com/live2") },
                    bottone("Facebook (chiave)") { campoServer.setText("rtmps://live-api-s.facebook.com:443/rtmp") },
                ),
                campo(campoServer, "Server RTMP", pref.getString("server", ""), tipo = InputType.TYPE_TEXT_VARIATION_URI),
                riga(bottone("📋 Incolla server") { incolla(campoServer) }),
                campo(campoChiave, "Chiave di streaming", pref.getString("chiave", ""), segreto = true),
                riga(
                    bottone("📋 Incolla chiave") { incolla(campoChiave) },
                    bottone("🗑 Cancella") { campoChiave.setText("") },
                ),
            ),
        )
    }

    private fun pannelloVideo(): View {
        val attuale = pref.getString("qualita", "720") ?: "720"
        gruppoQualita = RadioGroup(this).apply {
            QUALITA.forEachIndexed { n, (codice, etichetta) ->
                addView(RadioButton(context).apply { id = 1000 + n; text = etichetta; isChecked = codice == attuale })
            }
        }
        spuntaAdatta = CheckBox(this).apply {
            text = "Abbassa la qualità da sola se la rete rallenta"; isChecked = pref.getBoolean("adatta", true)
        }
        return pannello(
            scheda("Qualità della diretta",
                gruppoQualita,
                nota("Cambiando qualità la ripresa si riavvia (2–3 secondi). In diretta vale dalla prossima. " +
                        "Si può scegliere anche dalla regia, fuori diretta."),
            ),
            scheda("Rete", spuntaAdatta,
                nota("Consigliato acceso: con il segnale debole l'immagine peggiora un po' ma la diretta non si blocca.")),
        )
    }

    private fun pannelloOverlay(): View {
        widgets = Scene.carica(pref)
        boxWidget = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nomi = Scene.nomi(pref)
        campiScene = List(2) { i -> TextInputEditText(this).apply { setText(nomi[i]) } }
        spuntaSeguiRegia = CheckBox(this).apply {
            text = "Segui la gara aperta in regia (consigliato)"; isChecked = pref.getBoolean("seguiRegia", true)
        }
        spuntaProva = CheckBox(this).apply {
            text = "Segui le gare di prova (aggiunge &prova)"; isChecked = pref.getBoolean("prova", false)
        }
        disegnaWidget()
        return pannello(
            scheda("Scene",
                nota("Il pulsante 🏷 alterna le due scene (pressione lunga = overlay spento); dalla regia lo fa il tasto V, N spegne."),
                campo(campiScene[0], "Nome della Scena 1", nomi[0]),
                campo(campiScene[1], "Nome della Scena 2", nomi[1])),
            scheda("Widget",
                nota("Pagine web con sfondo trasparente, ognuna nel suo riquadro. Lo stesso indirizzo si può aggiungere più volte " +
                        "con nomi, posizioni e misure diverse. Le spunte dicono in quale scena compare; l'ultimo dell'elenco sta sopra."),
                boxWidget,
                bottone("+ Aggiungi widget") { finestraWidget(null) }),
            scheda("Gare seguite (pagine di Pallino Live)", spuntaSeguiRegia, nota("Acceso: i widget di Pallino Live mostrano la gara aperta nel pannello 📺 Onda della regia " +
                    "(anche se non è in diretta o è di prova). Spento, o senza regia: la gara in diretta."), spuntaProva,
                nota("Acceso per le prove con una gara segnata come prova. “Avvia diretta” dalla regia lo imposta da solo.")),
        )
    }

    /** Ridisegna l'elenco dei widget (scheda Overlay). */
    private fun disegnaWidget() {
        boxWidget.removeAllViews()
        if (widgets.isEmpty()) boxWidget.addView(nota("Nessun widget: l'overlay resta vuoto."))
        val nomi = campiScene.map { it.text.toString().trim() }.mapIndexed { i, n -> n.ifBlank { "Scena ${i + 1}" } }
        widgets.forEachIndexed { i, w ->
            if (i > 0) boxWidget.addView(View(this).apply {
                setBackgroundColor(ContextCompat.getColor(context, R.color.t_outline)); alpha = 0.5f
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(1)).apply { setMargins(0, px(4), 0, px(4)) })
            boxWidget.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, px(6), 0, px(6))
                addView(TextView(context).apply {
                    text = w.nome.ifBlank { "(senza nome)" }; textSize = 15f; setTypeface(typeface, Typeface.BOLD)
                })
                addView(nota(w.url.ifBlank { "(nessun indirizzo)" }).apply {
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE; setPadding(0, px(2), 0, 0)
                })
                addView(nota(descriviPosizione(w)).apply { setPadding(0, 0, 0, px(2)) })
                addView(riga(
                    CheckBox(context).apply { text = nomi[0]; isChecked = w.inScena(1); setOnCheckedChangeListener { _, on -> w.scene = if (on) w.scene or 1 else w.scene and 2 } },
                    CheckBox(context).apply { text = nomi[1]; isChecked = w.inScena(2); setOnCheckedChangeListener { _, on -> w.scene = if (on) w.scene or 2 else w.scene and 1 } },
                ))
                addView(riga(
                    piccolo("✎ Modifica") { finestraWidget(w) },
                    piccolo("📐 Posiziona") { salvaTutto(); setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_POSIZIONA, w.id)); finish() },
                    piccolo("⧉ Duplica") {
                        val c = w.copy(id = Scene.nuovoId(), nome = w.nome + " (copia)")
                        widgets.add(i + 1, c); disegnaWidget()
                    },
                ))
                addView(riga(
                    piccolo("▲ Su") { if (i > 0) { widgets.add(i - 1, widgets.removeAt(i)); disegnaWidget() } },
                    piccolo("▼ Giù") { if (i < widgets.size - 1) { widgets.add(i + 1, widgets.removeAt(i)); disegnaWidget() } },
                    piccolo("🗑 Elimina") {
                        androidx.appcompat.app.AlertDialog.Builder(this@ImpostazioniActivity)
                            .setMessage("Eliminare il widget “${w.nome}”?")
                            .setPositiveButton("Elimina") { _, _ -> widgets.remove(w); disegnaWidget() }
                            .setNegativeButton("Annulla", null).show()
                    },
                ))
            })
        }
    }

    /** "Alto a destra · zoom 80%" se il riquadro è una delle posizioni pronte, se no "Riquadro libero, 30% × 15% del video · zoom …". */
    private fun descriviPosizione(w: Widget): String {
        fun vicino(a: Float, b: Float) = Math.abs(a - b) < 0.005f
        val pronta = Scene.POSIZIONI.firstOrNull { (_, p) -> vicino(w.x, p[0]) && vicino(w.y, p[1]) && vicino(w.l, p[2]) && vicino(w.a, p[3]) }?.first
        val dove = pronta ?: String.format(java.util.Locale.ITALY, "Riquadro libero, %d%% × %d%% del video",
            Math.round(w.l * 100), Math.round(w.a * 100))
        return "$dove · zoom ${w.zoom}%"
    }

    /** Finestra per aggiungere (w = null) o modificare un widget: nome, indirizzo, zoom. Un widget nuovo va subito nell'editor di posizione. */
    private fun finestraWidget(w: Widget?) {
        val campoNome = TextInputEditText(this)
        val campoUrl = TextInputEditText(this)
        val campoZoom = TextInputEditText(this)
        val corpo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(8), px(20), 0)
            addView(campo(campoNome, "Nome (es. Logo sponsor)", w?.nome ?: ""))
            addView(campo(campoUrl, "Indirizzo della pagina o dell'immagine", w?.url ?: "", tipo = InputType.TYPE_TEXT_VARIATION_URI))
            addView(riga(bottone("📋 Incolla") { incolla(campoUrl) }))
            addView(nota("Pagine pronte di Pallino Live:"))
            Scene.PRONTI.forEach { (nome, url) ->
                addView(bottone(nome) { campoUrl.setText(url); if (campoNome.text.isNullOrBlank()) campoNome.setText(nome.substringBefore(" (")) })
            }
            addView(campo(campoZoom, "Zoom % (100 = come OBS 1280×720)", (w?.zoom ?: 100).toString(), numero = true))
            addView(nota("Un indirizzo che finisce con .png, .jpg, .svg… viene mostrato come immagine che riempie il riquadro."))
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(if (w == null) "Nuovo widget" else "Modifica widget")
            .setView(ScrollView(this).apply { addView(corpo) })
            .setPositiveButton(if (w == null) "Aggiungi e posiziona" else "OK") { _, _ ->
                val nome = campoNome.text.toString().trim().ifBlank { "Widget ${widgets.size + 1}" }
                val url = campoUrl.text.toString().trim()
                val zoom = campoZoom.text.toString().toIntOrNull()?.coerceIn(10, 400) ?: 100
                if (w == null) {
                    val nuovo = Widget(Scene.nuovoId(), nome, url, zoom = zoom, scene = 3)
                    widgets.add(nuovo)
                    salvaTutto()
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_POSIZIONA, nuovo.id))
                    finish()
                } else {
                    w.nome = nome; w.url = url; w.zoom = zoom
                    disegnaWidget()
                }
            }
            .setNegativeButton("Annulla", null)
            .show()
    }

    private fun pannelloRegia(): View {
        spuntaRegia = CheckBox(this).apply {
            text = "Accetta comandi dalla regia (📺 Onda)"; isChecked = pref.getBoolean("telecomando", true)
        }
        campoEmail = TextInputEditText(this)
        campoPassword = TextInputEditText(this)
        return pannello(
            scheda("Comandi", spuntaRegia,
                nota("La regia può cambiare microfono, immagine, overlay, zoom, fuoco, esposizione, qualità e avviare o fermare la diretta.")),
            scheda("Account del telefono",
                nota("Serve per mandare alla regia anteprima e stato (utente di Firebase, Authentication → Users). " +
                        "Senza, i comandi funzionano lo stesso."),
                campo(campoEmail, "Email", pref.getString("email", ""), tipo = InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
                campo(campoPassword, "Password", pref.getString("password", ""), segreto = true),
                riga(bottone("📋 Incolla email") { incolla(campoEmail) }, bottone("📋 Incolla password") { incolla(campoPassword) }),
            ),
        )
    }

    private fun pannelloSchermo(): View {
        campoRisparmio = TextInputEditText(this)
        return pannello(
            scheda("Risparmio schermo",
                campo(campoRisparmio, "Secondi senza tocchi (0 = mai)", pref.getInt("risparmio", 30).toString(), tipo = 0, numero = true),
                nota("In diretta lo schermo si scurisce e i comandi spariscono; la diretta continua. Il primo tocco lo riaccende.")),
            scheda("Da sapere",
                nota("• Lo schermo resta sempre acceso: se si spegne o si esce dall'app, Android ferma la fotocamera.\n" +
                        "• L'occhio in alto a sinistra (o una pressione lunga sull'anteprima) nasconde o mostra tutti i comandi.\n" +
                        "• In diretta conviene attivare “Non disturbare”."))
        )
    }

    // ---------------- Salvataggio ----------------

    private fun salva() {
        salvaTutto()
        setResult(Activity.RESULT_OK)
        finish()
    }

    /** Scrive tutte le impostazioni (anche prima di uscire per posizionare un widget). */
    private fun salvaTutto() {
        Scene.salva(pref, widgets)
        val qualita = QUALITA.getOrNull(gruppoQualita.checkedRadioButtonId - 1000)?.first ?: (pref.getString("qualita", "720") ?: "720")
        pref.edit()
            .putString("fbToken", campoToken.text.toString().trim())
            .putString("server", campoServer.text.toString().trim())
            .putString("chiave", campoChiave.text.toString().trim())
            .putString("qualita", qualita)
            .putBoolean("adatta", spuntaAdatta.isChecked)
            .putString("scena1", campiScene[0].text.toString().trim())
            .putString("scena2", campiScene[1].text.toString().trim())
            .putBoolean("prova", spuntaProva.isChecked)
            .putBoolean("seguiRegia", spuntaSeguiRegia.isChecked)
            .putBoolean("telecomando", spuntaRegia.isChecked)
            .putString("email", campoEmail.text.toString().trim())
            .putString("password", campoPassword.text.toString())
            .putInt("risparmio", campoRisparmio.text.toString().toIntOrNull()?.coerceIn(0, 3600) ?: 30)
            .apply()
    }

    // ---------------- Token di Facebook ----------------

    private fun descriviToken(token: String = pref.getString("fbToken", "") ?: ""): String =
        if (token.isBlank()) "Nessun token: LIVE usa il server della scheda qui sotto."
        else DirettaFacebook.descrivi(pref.getString("fbNome", "") ?: "", pref.getLong("fbScade", -1L))

    private fun verificaToken() {
        val t = campoToken.text.toString().trim()
        if (t.isEmpty()) { txtToken.text = descriviToken(""); return }
        txtToken.text = "Verifico…"
        rete.execute {
            val esito = try {
                val p = DirettaFacebook.verificaToken(t)
                pref.edit().putLong("fbScade", p.scadenza).putString("fbNome", p.nome).apply()
                DirettaFacebook.descrivi(p.nome, p.scadenza) +
                        if ("publish_video" !in p.permessi && p.permessi.isNotEmpty()) "\n⚠ Manca il permesso publish_video" else ""
            } catch (e: Exception) { "⚠ " + (e.message ?: "errore") }
            runOnUiThread { txtToken.text = esito }
        }
    }

    // ---------------- Pezzi dell'interfaccia ----------------

    private fun pannelloInfo(): View {
        val versione = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "" }
        return pannello(
            scheda("Pallino Cam",
                riga(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }),
                nota("Versione $versione\nDirette di biliardo dal telefono su YouTube, Facebook o qualsiasi server RTMP, " +
                        "con overlay web; da sola o con la regia di Pallino Live.")),
            scheda("Manuale",
                nota("Come si usa Pallino Cam, da sola o con la regia di Pallino Live."),
                bottone("📖 Apri il manuale") { apri(MANUALE) }),
            scheda("Autore",
                nota("Enrico Galli"),
                riga(bottone("✉ Scrivi") { apri("mailto:$EMAIL") }, bottone("🌐 Pallino Live") { apri(SITO) })),
            scheda("Licenza",
                nota("© 2026 Enrico Galli. Tutti i diritti riservati."),
                nota("Usa RootEncoder (Pedro Sánchez), AndroidX e Material Components for Android, distribuiti con licenza Apache 2.0.")),
            scheda("Privacy",
                nota("L'app non raccoglie dati per sé: video e audio vanno solo al server di diretta scelto e le impostazioni " +
                        "restano sul telefono. Anteprima e stato vanno alla regia solo se colleghi l'account in ⚙ → Regia."),
                bottone("🔒 Informativa sulla privacy") { apri(PRIVACY) }),
        )
    }

    private fun apri(indirizzo: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(indirizzo))) }
        catch (e: Exception) { Toast.makeText(this, indirizzo, Toast.LENGTH_LONG).show() }
    }

    private fun pannello(vararg schede: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(12), px(8), px(12), px(24))
        schede.forEach { addView(it) }
    }

    /** Riquadro con titolo e contenuto. */
    private fun scheda(titolo: String, vararg viste: View) = MaterialCardView(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, px(6), 0, px(6)) }
        radius = 10 * dp
        setCardBackgroundColor(ContextCompat.getColor(context, R.color.t_card))
        strokeColor = ContextCompat.getColor(context, R.color.t_outline); strokeWidth = px(1)
        cardElevation = 0f
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(14), px(12), px(14), px(12))
            addView(TextView(context).apply { text = titolo; textSize = 16f; setTypeface(typeface, Typeface.BOLD) })
            viste.forEach { addView(it) }
        })
    }

    /** Campo con etichetta; segreto = nascosto, con l'occhio per mostrarlo. */
    private fun campo(campo: TextInputEditText, etichetta: String, valore: String?, tipo: Int = 0,
                      segreto: Boolean = false, numero: Boolean = false) = TextInputLayout(this).apply {
        hint = etichetta
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { setMargins(0, px(6), 0, 0) }
        if (segreto) endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        campo.setText(valore)
        campo.inputType = when {
            numero -> InputType.TYPE_CLASS_NUMBER
            segreto -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else -> InputType.TYPE_CLASS_TEXT or tipo
        }
        campo.isSingleLine = true
        addView(campo)
    }

    private fun nota(testo: String) = TextView(this).apply {
        text = testo; textSize = 13f; alpha = 0.75f
        setPadding(0, px(4), 0, px(4))
    }

    private fun riga(vararg viste: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        viste.forEach { v -> addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(px(2), px(2), px(2), px(2)) }) }
    }

    private fun bottone(testo: String, azione: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = testo; isAllCaps = false; setOnClickListener { azione() }
        }

    /** Pulsante basso e stretto, per le righe di azioni dei widget (il testo non va mai a capo). */
    private fun piccolo(testo: String, azione: () -> Unit) = bottone(testo, azione).apply {
        textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        minHeight = px(36); minimumHeight = px(36)
        insetTop = 0; insetBottom = 0
        setPadding(px(4), 0, px(4), 0)
    }

    /** Le tastiere spesso nascondono "Incolla" nei campi password: pulsante apposta. */
    private fun incolla(campo: TextInputEditText) {
        val appunti = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val t = appunti.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (t.isNullOrEmpty()) Toast.makeText(this, "Gli appunti sono vuoti", Toast.LENGTH_SHORT).show()
        else { campo.setText(t); Toast.makeText(this, "Incollato", Toast.LENGTH_SHORT).show() }
    }
}
