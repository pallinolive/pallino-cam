# Pallino Cam – app Android per le dirette dal telefono (ex B2P Camera)

App per trasmettere dalla fotocamera del telefono a YouTube, Facebook o RTMP, senza pubblicità né watermark, con pagine web
come overlay; da sola o comandata dalla regia di Pallino Live. Si installa a mano (APK da Releases), non passa dal Play Store.
**Manuale d'uso**: https://live.pallino.org/manuale-cam.html (file `manuale-cam.html` nel repository del sito, pallinolive/pallinolive.github.io).
Questo README è la documentazione tecnica e la storia delle versioni.

**Stato**: 09/11/2026 progetto creato in `C:\Android\B2PCamera` sul PC personale, build riuscita, provata sul telefono:
anteprima e comandi funzionano. Manca la prova di una diretta vera.
(Il primo download di Gradle era fallito con un errore 504 temporaneo: basta rifare il Sync.)

## Novità della 26.17.4 (14/12/2026) – live.pallino.org e nuovo database
- Pagine di Pallino Live (widget pronti, manuale, privacy, sito) su **https://live.pallino.org/** al posto di pallinolive.github.io;
  all'apertura i widget salvati con il vecchio indirizzo vengono aggiornati da soli. `&fisso` vale per entrambi gli indirizzi.
- Collegamento con la regia sul nuovo progetto Firebase **pallino-live** (database e chiave API nuovi): in ⚙ → Regia
  l'utente del telefono resta `telefono@pallinolive.com`, con la password scelta nel nuovo progetto.

## Novità della 26.17.3 (12/12/2026) – posizione a parole
- ⚙ → Overlay: sotto ogni widget la posizione a parole ("Alto a destra · zoom 80%"), oppure "Riquadro libero, 30% × 15% del video".

## Novità della 26.17.2 (12/12/2026) – scheda Info
- Nuova scheda ⚙ → Info: versione, manuale (spostato da Schermo), autore, licenza, privacy.
- Tema scuro: verde panno più pieno (#3E9E67) con testo scuro sopra; i pulsanti con bordo hanno il testo chiaro.

## Novità della 26.17.1 (12/12/2026) – grafica
- Palette di Pallino al posto del lilla standard: verde panno, inchiostro, avorio (tema chiaro e scuro).
- Pulsanti più bassi e meno tondi in tutta l'app.
- Editor del widget: barra compatta (Posizione ▾, − zoom +, Annulla, Fatto) che scende in basso quando il widget sta in alto; mentre si posiziona spariscono pulsanti, cursori e scritte della ripresa.
- Impostazioni → Overlay: indirizzo su una riga (accorciato nel mezzo), misure su una riga a parte, azioni in due righe da tre (niente più "Duplica" a capo).

## Novità della 26.17.0 (12/12/2026) – widget e scene
- Al posto delle due pagine fisse (fascia e riepilogo): **N widget** (Scene.kt) = pagina web con nome, indirizzo, riquadro
  (x, y, l, a in frazioni del video), zoom e scene di appartenenza (bit 1 = Scena 1, bit 2 = Scena 2). Lo stesso indirizzo si può
  caricare più volte. Un indirizzo d'immagine (.png, .jpg, .svg…) viene mostrato come immagine che riempie il riquadro.
- **Due scene** (nomi in ⚙), in onda una sola o nessuna (pref `scena` 0/1/2, `ultimaScena`). 🏷: tocco = alterna Scena 1/2
  (da spento riaccende l'ultima), pressione lunga = spento. Dalla regia: comando `scena` (0/1/2) nel nodo camera; il vecchio `ov` vale ancora.
- Rendering: un solo contenitore FrameLayout grande come il video con le WebView dei widget nel loro riquadro; si fotografa il contenitore
  (una foto sola). I widget dell'altra scena restano caricati ma INVISIBLE. Ordine dell'elenco = ordine di sovrapposizione (z).
- **Editor di posizione** (EditorWidget.kt) sopra l'anteprima: trascina, quadratino in basso a destra per ridimensionare, posizioni pronte,
  zoom −/+, Annulla/Fatto. Si apre aggiungendo un widget o con 📐 Posiziona in ⚙ → Overlay (EXTRA_POSIZIONA al ritorno da ⚙).
- L'anteprima ora occupa il più grande rettangolo **16:9** dello schermo (bande nere ai lati sui telefoni più lunghi): è esattamente il video.
- Indirizzi: `{gara}` = gara seguita; le pagine overlay di Pallino Live ricevono `&fisso` (restano visibili: decide la scena).
- Prima apertura: le due pagine di prima diventano i widget "Fascia" (Scena 1) e "Riepilogo" (Scena 2), a tutto schermo.
- Stato verso la regia: `scena` e `sceneNomi`.

## Novità della 26.16.2 (12/12/2026) – manuale
- ⚙ → Schermo → **Manuale**: pulsante che apre il manuale d'uso nel browser (https://pallinolive.github.io/manuale-cam.html).

## Novità della 26.16.1 (08/12/2026) – icona definitiva
- Icona "un oggetto per app" (proposta 1 del canvas): la bilia come obiettivo dentro il corpo di una fotocamera grigia,
  con il puntino rosso, su sfondo inchiostro. Le altre app: Pallino Live (bilia con le onde, verde) e Pallino Regia (bilia con i cursori, avorio).

## Novità della 26.16.0 (08/12/2026) – overlay sulla gara della regia
- Quando la regia apre il pannello 📺 Onda di una gara scrive `camera/gara` = codice della gara (stato, non comando).
  Il telefono lo legge (anche alla prima lettura, `alGara` in Telecomando.kt), lo salva (`garaRegia`) e ricarica gli overlay
  con `&gara=<codice>` al posto di `&live`: segue sempre la gara della regia, anche se non è LIVE o è di prova, e i comandi
  del pannello (V, N, F…) arrivano alla gara mostrata.
- ⚙ → Overlay → Gare seguite: spunta **Segui la gara aperta in regia** (predefinita: sì). Spenta: come prima (&live, &prova).
- Nello stato mandato alla regia c'è `gara`: il pannello Onda scrive "overlay su questa gara" o "overlay su un'altra gara".
- Titolo proposto per la diretta Facebook: la gara della regia, se c'è; titolo di riserva "Diretta di biliardo".

## Novità della 26.15.1 (08/12/2026) – icona
- Icona di Pallino Cam (direzione B "in onda"): bilia rossa dentro l'anello dell'obiettivo, con le onde, su sfondo inchiostro #14181F
  (icona adattiva: `mipmap-*/ic_launcher_foreground.webp` + colore `ic_launcher_background`; icone classiche quadrata e rotonda).

## Novità della 26.15.0 (07/12/2026) – Pallino Cam
- Repository: `pallinolive/pallino-cam` (organizzazione GitHub pallinolive). Overlay predefiniti da https://pallinolive.github.io/.
- L'app si chiama **Pallino Cam** (nome scelto per le app neutre: Pallino Live per sito e regia, Pallino Cam per il telefono).
- `applicationId` e pacchetto Kotlin: **`it.enricogalli.pallinocam`** (prima `it.biliardo2p.camera`; codice in `app/src/main/java/it/enricogalli/pallinocam`).
  Per Android è un'app nuova: si installa accanto a B2P Camera (che si può disinstallare) e le impostazioni vanno reinserite.
- Tema `Theme.PallinoCam`, progetto Gradle "Pallino Cam", APK in Releases `PallinoCam-<versione>.apk`.
- Firma: segreti `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (keystore nuovo o quello di B2P Camera, indifferente).
- Icona ancora quella vecchia: arriva con il logo definitivo (direzione B "In onda").

## Novità della 26.14.0 (07/12/2026) – EG Billiards Cam, nuovo database
- Primo passo verso l'app neutra **EG Billiards Cam** (repository `enricogalli76/eg_billiards_cam`; il vecchio `biliardo2p/b2p-camera` resta come copia).
- Collegata al nuovo progetto Firebase **EG-Biliardo-Live** (comandi dalla regia, anteprima e stato) e agli overlay della nuova regia:
  `https://enricogalli76.github.io/eg_billiards_regia/?overlay&mini&live` e `...?overlay&riepilogo&live`.
- Nome dell'app, icona e `applicationId` (`it.biliardo2p.camera`) per ora non cambiano: si aggiorna sopra la versione installata.
- Sul telefono gli indirizzi dell'overlay salvati restano i vecchi: ⚙ → Overlay → **Predefinito** su entrambi → Salva.
  L'utente del telefono (⚙ → Regia) va creato nel nuovo progetto Firebase.

## Novità della 0.7.3 (10/11/2026)
- Overlay vuoto il 10/11: non era l'app. La gara di prova (data 9/11) era "in corso" solo in regia e non era mai stata pubblicata;
  `?overlay&live` segue solo le gare **pubblicate** in corso, altrimenti quelle in programma da oggi in poi. Dopo aver messo in corso
  una gara premere sempre PUBBLICA, anche se il pulsante è verde.
- Restano le correzioni vere: ottimizzazione R8 spenta (APK che si chiudeva) e filtri rimessi quando il motore grafico riparte,
  con riavvio del "disegnatore" dell'overlay (`filtroOverlay.view = fotoOverlay`). Tolte le prove della 0.7.2 (pagine non trasparenti,
  pressione lunga su 🏷). versionCode 5.

## Novità della 0.7.1 (10/11/2026)
- **APK release che si chiudeva all'avvio**: colpa dell'ottimizzazione R8 (`optimization { enable = true }` del modello di progetto),
  che rovina le classi della libreria caricate per nome. Spenta in `app/build.gradle.kts`. versionCode 3, versionName 0.7.1.
- **Overlay acceso ma invisibile dopo essere usciti dall'app**: fuori diretta, quando l'app va in secondo piano la libreria spegne
  il motore grafico e cancella tutti i filtri (bolla e overlay). Ora `avviaAnteprima()` li rimette quando il motore riparte.
- L'overlay ricorda se era acceso (si riaccende da solo all'avvio).
- Reinstallare togliendo la versione di Android Studio cancella le impostazioni: server, chiave, email/password, spunta
  "Segui le gare di prova".

## Novità della 0.7 – risparmio schermo
- Lo schermo resta sempre acceso (FLAG_KEEP_SCREEN_ON, dalla 0.1): se si spegne o si esce dall'app, Android toglie la fotocamera
  e la diretta si ferma. Quindi in diretta: niente tasto di accensione, niente altre app, meglio "Non disturbare".
- **Risparmio schermo**: in diretta, dopo 30 secondi senza tocchi (⚙ → Risparmio schermo; 0 = mai) luminosità al minimo,
  pulsanti nascosti e velo quasi nero con "🔴 In diretta · Mbit/s". Il primo tocco riaccende soltanto (non diventa un comando).
  Con ⚙ aperta non scatta. Si spegne da solo quando la diretta finisce o cade.

## Numeri di versione (calendar versioning, dalla 26.10.0)
- `versionName` = **AA.major.minor**: anno a due cifre, poi numero della versione importante e della correzione (es. 26.10.0, 26.10.1, 26.11.0).
- `versionCode` = **AA×10000 + major×100 + minor** (26.10.0 = 261000; 26.10.1 = 261001). Major e minor sempre sotto 100.
- Nuovo anno: major riparte da 1 (27.1.0 = 271000), sempre più grande dei codici dell'anno prima.
- Release su GitHub `v26.10.0`, file `B2PCamera-26.10.0.apk`. Le versioni fino alla 0.9 (versionCode 1–7) restano come storia.

## Novità della 26.13.0 (15/11/2026) – impostazioni in schede

- ⚙ non apre più una finestra lunga ma una **schermata a parte**, divisa in cinque schede:
  - **Diretta**: token di Facebook (Incolla · Verifica · Cancella, profilo e scadenza) e, sotto, l'altro server (YouTube/RTMP: server e chiave)
  - **Video**: qualità 540p / 720p / 1080p e "Abbassa la qualità da sola se la rete rallenta"
  - **Overlay**: gare di prova, fascia in basso, riepilogo a tutto schermo (Predefinito · Incolla · Svuota), zoom %
  - **Regia**: accetta comandi dal pannello 📺 Onda, account del telefono per anteprima e stato
  - **Schermo**: risparmio schermo e due promemoria
- In alto **Annulla** e **Salva**; il tasto Indietro equivale ad Annulla. Salvando, la ripresa applica tutto come prima
  (cambio qualità = riavvio della ripresa se non sei in diretta).
- La schermata si può girare anche **in verticale**: la tastiera non copre più i campi. I campi segreti (token, chiave,
  password) hanno l'occhio per mostrarli.
- L'app riapre l'ultima scheda usata; se premi LIVE senza niente configurato si apre la scheda Diretta.

## Novità della 26.12.0 (15/11/2026) – comandi nascondibili
- **Occhio** in alto a sinistra (sempre visibile, semitrasparente): nasconde o mostra pulsanti, cursori e scritte, per vedere
  bene inquadratura e overlay. Stessa cosa con una **pressione lunga sull'anteprima** (il tocco breve resta la messa a fuoco).
- Il risparmio schermo copre anche l'occhio; al risveglio i comandi tornano com'erano (visibili o nascosti).

## Novità della 26.11.0 (15/11/2026) – diretta avviata dalla regia
- Dal pannello 📺 Onda della regia, sezione 📱 Telefono → **Diretta**: destinazione (Facebook automatica o server del telefono),
  **titolo** (proposto dalla gara aperta in regia, modificabile), **Solo io / Pubblica**, **● Avvia diretta** e
  **■ Ferma diretta** (con conferma; su Facebook chiude anche la diretta). Il telefono deve solo essere acceso, con l'app aperta.
- Avvia diretta imposta da solo le **gare di prova** dell'overlay: attive se la gara aperta in regia è di prova, spente se no.
  C'è anche il pulsante "Overlay: gare di prova / gare pubbliche" per cambiarle a mano.
- Comandi nuovi nel nodo `camera`: `prova` (bool), `avvia` (contatore, con `lv` = {dest: "fb"|"srv", titolo, pub, prova}), `ferma`.
- Nello stato mandato alla regia: `prova`, `fb` (c'è il token), `srv` (server impostato), `dest` (dove sta trasmettendo),
  `fbPub`, `msg`/`msgT` (ultimo errore: token mancante, diretta non creata…, mostrato nel pannello).

## Novità della 26.10.0 (15/11/2026) – diretta Facebook con un tocco
- Niente più Live Producer: con il **token di Facebook** in ⚙ → Facebook, **LIVE** chiede "Dove trasmettere?":
  **Diretta Facebook (automatica)** o il server di ⚙ (YouTube o altro, come prima).
- Diretta Facebook: titolo proposto dalla gara pubblicata in corso (indice del sito, come `?overlay&live`; con la spunta
  "Segui le gare di prova" le gare di prova) + data, modificabile; pubblico **Solo io (prova)** / **Pubblica** (si ricorda l'ultima scelta).
  L'app chiama `POST /v26.0/me/live_videos` con `status=LIVE_NOW`, prende `secure_stream_url` (RTMPS) e parte;
  la diretta va in onda sul profilo appena arriva il video.
- **STOP**: prima `POST /<id>?end_live_video=true` (la diretta resta come video), poi ferma l'invio. Se la connessione cade
  del tutto, la diretta su Facebook viene chiusa da sola.
- Errori di Facebook in chiaro (token scaduto, permesso mancante, troppe richieste…).
- ⚙ → Facebook: token nascosto come la chiave, **📋 Incolla token**, **🗑 Cancella**, **Verifica** (profilo, scadenza, permesso
  publish_video con `GET /me` e `GET /debug_token`). All'avvio avviso se il token scade fra meno di 7 giorni o è scaduto.
- Codice in `DirettaFacebook.kt`. Il token è come una password: resta nel telefono, mai in chat né in screenshot.
- Restano a mano: **condividere nel gruppo** (Condividi dal post; l'API dei gruppi non esiste più). YouTube invariato.
- App Meta: solo il caso d'uso "Access the Live Video API", modalità sviluppo, Enrico amministratore. Token utente con
  `publish_video` da Graph API Explorer, esteso a ~60 giorni con il Debugger dei token. Le regole Meta prevedono la Live Video API
  per sorgenti diverse dalle fotocamere dei telefoni: per uso personale in modalità sviluppo funziona, ma l'app non sarebbe
  pubblicabile né approvabile.
- In futuro, quando la Pagina del circolo potrà trasmettere: `POST /<PAGE_ID>/live_videos` con il token della Pagina (non scade).

## Novità della 0.9 (13/11/2026) – esposizione
- In basso una quarta riga: **lucchetto** = blocca l'esposizione com'è in quel momento (la luminosità non cambia più
  quando qualcuno passa davanti); **cursore** = più scuro / più chiaro da −2 a +2 EV, nei passi della fotocamera;
  pressione lunga sul lucchetto = correzione a 0. Anche dalla regia (comandi `ael` ed `ev`).
- Sempre attivo l'**anti-sfarfallio a 50 Hz** (luci al neon e LED in Italia).
- Cambiando fotocamera esposizione e fuoco tornano automatici; quando la fotocamera riparte (app tornata in primo piano)
  anti-sfarfallio, blocco e correzione vengono rimessi.

## Novità della 0.8 (11/11/2026)
- **Qualità dalla regia**: nel pannello 📺 Onda, sezione 📱 Telefono, pulsanti 540p / 720p / 1080p (comando `q` nel nodo camera).
  L'app salva la scelta e si riavvia (2–3 s); in diretta i pulsanti sono disattivati (se il comando arriva comunque, vale dalla prossima diretta).
- Sito (versione 2026111101): logo del circolo già ridotto per l'overlay (`img/logo-56.png` nel chip della fascia,
  `img/logo-96.png` nell'intestazione), più nitido nella WebView del telefono.

## Repository e APK automatico (dall'11/11/2026)
- Codice su GitHub: `biliardo2p/b2p-camera` (privato). Sul PC: File → New → Project from Version Control; prima di lavorare
  **Pull**, dopo **Commit e Push**. Il keystore (`chiavi/`) non va mai nel repository (escluso da `.gitignore`).
- **APK automatico**: a ogni modifica su `main` GitHub Actions (`.github/workflows/apk.yml`) compila l'APK firmato e lo mette
  in **Releases** (`v<versionName>`, file `B2PCamera-<versione>.apk`), da scaricare anche dal telefono (con l'accesso a GitHub,
  il repository è privato). Si può avviare a mano: Actions → APK → Run workflow.
- Firma: 4 segreti in Settings → Secrets and variables → Actions: `KEYSTORE_BASE64` (il .jks in base64),
  `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. `app/build.gradle.kts` usa la firma solo se trova
  la variabile `KEYSTORE_FILE` (cioè su GitHub); sul PC si firma come prima con la procedura guidata.
- Per una versione nuova aumentare `versionCode` e `versionName`: con lo stesso versionName l'APK in Releases viene sostituito.

## Come fare l'APK (installabile senza cavo)
- **Veloce (di prova)**: Build → Build App Bundle(s) / APK(s) → Build APK(s) → "locate" → `app\build\outputs\apk\debug\app-debug.apk`.
  È firmato con la chiave di debug di questo PC.
- **Definitivo (consigliato)**: Build → Generate Signed App Bundle or APK… → APK → *Create new…* keystore
  (es. `C:\Android\chiavi\b2pcamera.jks`, alias `b2pcamera`, password da conservare) → variante **release** →
  `app\release\app-release.apk`. **Il keystore e le password vanno conservati** (copia di sicurezza fuori dal PC, mai su GitHub):
  servono per tutti gli aggiornamenti futuri; con un'altra chiave Android rifiuta l'aggiornamento.
- Prima installazione della versione release: disinstallare la versione installata da Android Studio (firma diversa);
  si perdono le impostazioni (server, chiave, email): reinserirle.
- Sul telefono: copiare l'APK (cavo, Drive, WhatsApp a sé stessi), aprirlo da "File", consentire "Installa app sconosciute"
  per quell'app, Installa. Per aggiornare: nuovo APK con lo stesso keystore e versionCode più alto
  (`app/build.gradle.kts`, `versionCode` e `versionName`), si installa sopra mantenendo le impostazioni.

## Novità della 0.6
- **Icone Material** (file `res/drawable/ic_*.xml`, stile `PulsanteIcona` in `res/values/pulsanti.xml`) che cambiano con lo stato:
  microfono/microfono barrato e videocamera/videocamera barrata (sfondo rosso quando spenti), overlay (blu se acceso),
  fuoco pieno = AUTO / vuoto = MAN (blu), LIVE ● / STOP ■. Il fuoco e la bolla stanno in basso accanto ai loro cursori.
- **Bolla** (`FiltroBolla.kt`, primo filtro, prima dell'overlay): ruota l'immagine fino a ±10° e la ingrandisce quanto basta
  (cos θ + 16/9·sin θ, ~9% a 3°). Pulsante righello = legge il sensore di gravità e si raddrizza da solo; pressione lunga = 0°;
  cursore = a mano a passi di 0,1°. Dalla regia: cursore e "📐 In bolla". *Da verificare il verso*: se raddrizza al contrario,
  basta cambiare il segno in `bollaAutomatica()`.
- **Qualità** in ⚙: 540p 1,2 Mbit/s · 720p 2,5 · 1080p 4,5 (l'app si riavvia; se il telefono non accetta la risoluzione torna a 720p).
  A 1080p le pagine dell'overlay sono 1920×1080 con zoom 150%: stessa impaginazione, testo più nitido. Spunta
  "Abbassa la qualità da sola se la rete rallenta".
- **Anteprima e stato verso la regia** (`InvioRegia.kt`): con un utente di Firebase (email e password in ⚙ → Regia) il telefono scrive
  `telefono/stato` ogni 3 s e `telefono/foto` (480×270, JPEG) ogni 2 s solo mentre la regia ha il pannello Onda aperto.
  Errori nella riga sotto lo stato ("📡 Anteprima: …").

## Novità della 0.5 – telecomando dalla regia
- Nel pannello **📺 Onda** della regia del sito c'è la sezione **📷 Telefono con B2P Camera**: microfono, immagine/nero,
  overlay, zoom, fuoco AUTO/MAN con cursore, cambio fotocamera. Il telefono esegue in 1–2 secondi, da qualunque rete.
- Funziona tramite il nodo `camera` del database Firebase del sito (regole aggiornate: vanno pubblicate nella console).
  Nuovo file `Telecomando.kt`: ascolta `camera.json` con lo streaming REST di Firebase (una connessione HTTP che resta
  aperta), senza librerie Firebase. La prima lettura fa solo da punto di partenza; poi a ogni comando nuovo (t)
  l'app applica solo la voce cambiata (k). I pulsanti premuti sul telefono restano validi finché la regia non cambia la stessa voce.
- Sullo schermo, sotto lo stato: "📡 Regia collegata / non collegata" e l'ultimo comando ricevuto.
- In ⚙: spunta **Accetta comandi dalla regia** (predefinito: sì).

## Novità della 0.4 – due overlay
- Due pagine una sopra l'altra, come i due widget di PRISM: **1 = fascia** (`?overlay&mini&live`) e
  **2 = riepilogo** a tutto schermo (`?overlay&riepilogo&live`). Dal pannello 📺 Onda della regia il tasto **V** alterna
  fascia e riepilogo, **N** nasconde tutto: ogni pagina si mostra o si nasconde da sola.
- In ⚙: due indirizzi (pulsanti "1: Fascia", "2: Riepilogo", 📋 Incolla, ✖ svuota) e la spunta
  **Segui le gare di prova** (aggiunge `&prova` a entrambi). Il pulsante 🏷 Overlay accende/spegne tutti e due.
- Le due pagine finiscono nella stessa "foto" (una sola copia nel video).
- Provata la 0.3 il 09/11: overlay visibile su YouTube. Note: testo un po' morbido (720p a 2,5 Mbit/s compresso da YouTube)
  e logo piccolo del titolo poco definito (vedi "Cosa manca").

## Novità della 0.3 – overlay web
- Pulsante **🏷 Overlay ON/OFF**: mette sopra il video una pagina web con sfondo trasparente,
  di base il mini-overlay del sito `https://biliardo2p.github.io/?overlay&mini&live`. Si vede nell'anteprima e va in diretta.
- In ⚙ (sezione Overlay): indirizzo della pagina (pulsanti "Mini-overlay sito" e "📋 Incolla overlay"; vuoto = nessuno)
  e **Zoom %** (100 = 1 pixel della pagina per pixel del video, come la sorgente Browser 1280×720 di OBS).
  Salvando, la pagina si ricarica (sostituisce il trucco `&r=N` di PRISM).
- Come funziona: WebView invisibile 1280×720 dietro la schermata → 10 "foto" al secondo dal thread principale su due
  Bitmap usate a turno → ImageView → filtro `ViewFilterRender` della libreria, che la stampa sopra la fotocamera.
- Con 📷 OFF in diretta sparisce anche l'overlay (va tutto nero).

## Novità della 0.2
- 📷 OFF: ora in diretta va davvero un'immagine nera (prima YouTube restava fermo sull'ultimo fotogramma con la rotellina,
  perché non riceveva più fotogrammi). La fotocamera resta accesa: l'anteprima si vede ancora, zoom e fuoco funzionano;
  la scritta in alto ricorda che in onda c'è il nero.
- ⚙ Server: pulsanti **📋 Incolla server**, **📋 Incolla chiave** e **🗑 Cancella chiave**; tastiera giusta per l'indirizzo;
  la finestra si restringe quando esce la tastiera e si può scorrere.

## Cosa fa la 0.1
- Anteprima a tutto schermo, orizzontale, 1280×720 a 30 fps, 2,5 Mbit/s (scende da sola se la rete rallenta).
- 🎤 microfono acceso/spento · 📷 fotocamera accesa/spenta (da spenta va in onda un'immagine nera, l'audio continua; corretto nella 0.2).
- Fuoco AUTO (tocca l'immagine per mettere a fuoco un punto) oppure MAN con il cursore (0 = lontano, 100 = vicinissimo).
- Cursore dello zoom · 🔄 fotocamera anteriore/posteriore.
- ⚙ Server: server RTMP (pulsanti già pronti per YouTube e Facebook) + chiave di streaming, salvati nel telefono.
  La chiave resta nascosta (è come una password: niente screenshot).
- Se cade la rete riprova da solo fino a 10 volte.

## Cosa manca (prossime versioni)
1. (fatto nella 0.3) Mini-overlay del sito sopra il video.
2. (fatto nella 0.5) Comando da remoto dalla regia tramite Firebase. Possibile seguito: il telefono che manda alla regia il suo stato (in diretta, Mbit/s, batteria).
3. Diretta in verticale, registrazione locale. (Scelta della qualità: fatta nella 0.6.)
4. Logo piccolo nel titolo dell'overlay: nella WebView del telefono (disegno software) un'immagine grande ridotta a 28 px
   viene seghettata; soluzione lato sito: una versione piccola del logo (es. 56 px di altezza) solo per overlay/mini.
5. (fatto nella 26.13.0) Schermata ⚙ separata, anche in verticale, divisa in schede.
6. Telecronaca: oggi basta un microfono a filo o un radiomicrofono USB-C collegato al telefono (Android lo usa da solo);
   possibile seguito: scelta del microfono in ⚙ (MicrophoneSource.setPreferredDevice).

## Come è fatta
- Linguaggio **Kotlin**, una sola schermata: `MainActivity.kt` (logica) + `res/layout/activity_main.xml` (aspetto) + `Telecomando.kt` (comandi dalla regia).
- Libreria **RootEncoder** di pedroSG94 (open source, Apache 2.0) per codifica e invio RTMP/RTMPS:
  `com.github.pedroSG94.RootEncoder:library:2.8.1`, scaricata da JitPack.
- Fuoco manuale: `disableAutoFocus()` + `LENS_FOCUS_DISTANCE` di Camera2 (in diottrie; il massimo dipende dalla lente).
  Su alcuni telefoni non c'è: l'app lo dice con un messaggio.

## Prima installazione (sul PC di casa)
1. Scaricare e installare **Android Studio** da https://developer.android.com/studio (lasciare tutte le opzioni predefinite;
   al primo avvio scarica l'Android SDK, qualche GB).
2. **New Project → Empty Views Activity** (attenzione: *Views*, non "Empty Activity" che usa Compose):
   - Name: `B2P Camera`
   - Package name: `it.biliardo2p.camera`
   - Save location: **fuori da OneDrive**, es. `C:\Android\B2PCamera` (la cartella build cambia di continuo e OneDrive impazzisce)
   - Language: Kotlin · Minimum SDK: API 24 · Build configuration language: Kotlin DSL
3. Aspettare la fine del primo "Gradle sync" (barra in basso).
4. File `settings.gradle.kts`: nel blocco `dependencyResolutionManagement { repositories { ... } }` aggiungere
   ```kotlin
   maven { url = uri("https://jitpack.io") }
   ```
5. File `app/build.gradle.kts`: nel blocco `dependencies { ... }` aggiungere
   ```kotlin
   implementation("com.github.pedroSG94.RootEncoder:library:2.8.1")
   ```
   e poi in alto **Sync Now**.
6. File `app/src/main/AndroidManifest.xml`:
   - subito dopo la riga `<manifest ...>` aggiungere
     ```xml
     <uses-permission android:name="android.permission.INTERNET" />
     <uses-permission android:name="android.permission.CAMERA" />
     <uses-permission android:name="android.permission.RECORD_AUDIO" />
     <uses-feature android:name="android.hardware.camera" android:required="true" />
     ```
   - nel tag `<activity android:name=".MainActivity" ...` aggiungere l'attributo
     `android:screenOrientation="sensorLandscape"`
7. Sostituire per intero `MainActivity.kt` e `res/layout/activity_main.xml` con quelli di questa cartella.
8. Telefono: Impostazioni → Info sul telefono → toccare 7 volte "Numero build" → compaiono le **Opzioni sviluppatore** →
   attivare **Debug USB**. Collegare il telefono al PC con il cavo e accettare sul telefono.
9. In Android Studio il telefono compare in alto: premere ▶ **Run**. L'app si installa e si apre.

## Problemi già previsti
- *"Module was compiled with an incompatible version of Kotlin"*: la 2.8.1 è compilata con Kotlin 2.4.
  Soluzione rapida: usare `library:2.7.5` al punto 5; oppure aggiornare Android Studio.
- *Failed to resolve com.github.pedroSG94...*: manca la riga di JitPack del punto 4 (o è nel blocco `pluginManagement` sbagliato).
- *"Questo telefono non accetta 1280×720"*: dirlo a Claude, si abbassa la risoluzione.
- Per avere un file APK da passare ad altri telefoni: Build → Build App Bundle(s) / APK(s) → Build APK(s).

## Server
- YouTube: `rtmp://a.rtmp.youtube.com/live2` + chiave dalla Cabina di regia (canale B2P).
- Facebook: `rtmps://live-api-s.facebook.com:443/rtmp` + chiave da Live Producer
  (oggi la Pagina non può ancora trasmettere: chiave della diretta dal profilo di Enrico).
