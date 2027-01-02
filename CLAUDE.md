# Posta per Android

App nativa in Kotlin per il server Posta, unita il 29/12/2026 al lavoro di `vinciraia99/posta-android`. **Non è una WebView**: le schermate sono scritte a mano e parlano con le API del server.

## Le repo

`andrea1999-wq/posta-webui` tiene il server Rust e la pagina web, modello per aspetto e comportamento; `posta-windows` l'app per Windows e Linux. L'app si adegua al sito, mai il contrario.

| Nell'app (`android/kotlin/it/posta/app/`) | Copia da `posta-webui` |
|---|---|
| `Sections.kt` | `SECTIONS` in `webui/web/src/settings/components/sections.tsx` |
| `Themes.kt`, `Colors` in `Colors.kt` | `webui/web/src/appearance/themes.ts`, `[data-tema]` in `styles/themes.css` |
| `Providers.kt` | `webui/web/src/mailboxes/accountForm.ts` |
| `Logos.kt`, `res/drawable/m_*`, `res/drawable-nodpi/s_*` | `webui/web/src/mailboxes/monoLogos.ts`, `logos/` |
| `Texts….kt` | `webui/web/src/core/i18n/en.json`, `de.json` |
| `Api.kt`, `Models.kt` | `server/src/http/api/`, `webui/shared/types.ts` |

Una richiesta nuova al server deve reggere anche un server più vecchio, che risponde 404.

## Cartelle, file e README (regola dell'utente, 28/12/2026)

Il codice sta in `android/kotlin/it/posta/app/`, in cartelle per componente. **Leggere questa tabella prima di cercare un file o di crearne uno.**

| Cartella | File |
|---|---|
| `app/` | `MainActivity.kt`, `MainMenu.kt`, `MainRows.kt`, `MainChoices.kt`, `MainPanes.kt`, `Screen.kt`, `MainPage.kt`, `MainReading.kt`, `MainStart.kt` |
| `texts/` | `Texts.kt`, `TextsApp.kt`, `TextsMail.kt`, `TextsWriting.kt`, `TextsCalendar.kt`, `TextsSignatures.kt`, `TextsCopies.kt`, `TextsAnswers.kt`, `TextsSettings.kt`, `TextsSite.kt`, `TextsSecurity.kt` |
| `appearance/` | `Ui.kt`, `Themes.kt`, `Motion.kt`, `Sheet.kt`, `PullBox.kt`, `Drawer.kt`, `SidePages.kt`, `SwipeBack.kt`, `Avatar.kt`, `Colors.kt`, `Controls.kt`, `Pickers.kt`, `Tabs.kt` |
| `core/` | `Net.kt`, `Way.kt`, `Tunnel.kt`, `Api.kt`, `Models.kt`, `Preferences.kt`, `Store.kt`, `Vault.kt`, `Stash.kt` |
| `signin/` | `SignIn.kt`, `FromTheSite.kt`, `PrivateWindow.kt`, `Invitation.kt`, `Lock.kt` |
| `mailboxes/` | `Mailboxes.kt`, `Providers.kt`, `Logos.kt`, `Tints.kt` |
| `list/` | `MessageList.kt`, `Search.kt`, `Filters.kt`, `Actions.kt` |
| `reading/` | `Reading.kt`, `Conversation.kt`, `Summary.kt`, `Page.kt`, `Pec.kt`, `Attachments.kt`, `Downloads.kt`, `PrintOut.kt`, `PdfReader.kt`, `PdfSheets.kt`, `Darken.kt`, `MessageBody.kt`, `Browsers.kt`, `MessageCheck.kt` |
| `writing/` | `Compose.kt`, `EditorView.kt`, `Bar.kt`, `Looks.kt`, `Photo.kt`, `Recipients.kt`, `Weight.kt`, `BigFiles.kt`, `Helping.kt`, `Ready.kt`, `SendWait.kt`, `Outbox.kt`, `Openings.kt`, `ComposeFiles.kt`, `Drafts.kt`, `Quoted.kt`, `Sending.kt` |
| `answers/` | `Replies.kt`, `PlainText.kt`, `Away.kt`, `Waiting.kt` |
| `signatures/` | `Signatures.kt`, `SignatureSettings.kt`, `SignatureEditor.kt`, `SignatureWords.kt` |
| `sorting/` | `Categories.kt`, `StarRules.kt`, `Subscriptions.kt` |
| `calendar/` | `Calendar.kt`, `WeekHours.kt`, `EventLookup.kt`, `Events.kt`, `EventSheet.kt`, `EventFile.kt`, `Reminders.kt`, `Places.kt`, `Invites.kt`, `Calendars.kt`, `CalendarSettings.kt` |
| `notices/` | `Notices.kt`, `Appointment.kt`, `NoticeAction.kt`, `Sounds.kt`, `Restart.kt` |
| `offline/` | `Kept.kt`, `Collect.kt`, `Find.kt`, `OfflineSettings.kt` |
| `transfer/` | `Transfers.kt`, `TransferSettings.kt`, `SettingsFile.kt` |
| `settings/` | `SettingsScreen.kt`, `Sections.kt`, `Security.kt`, `ServerSignIns.kt`, `Users.kt`, `Assistants.kt`, `Gauges.kt`, `LookSettings.kt`, `NoticeSettings.kt`, `ReadingSettings.kt`, `ServerSettings.kt`, `WaySettings.kt`, `TrustSettings.kt` |
| `updates/` | `Update.kt`, `UpdatePackage.kt` |

- **Nessun file di codice oltre 800 righe**, prove e script compresi: "lo deve poter leggere una persona". Quando un file ci si avvicina si divide **per argomento**, con un nome che dice che cosa c'è dentro; mai `parte1` e `parte2`, mai righe unite per stare nel limite.
- **Un file nuovo** va nella cartella del suo componente, con una riga nel README di quella cartella (in inglese e in italiano) e nella tabella qui sopra. Un componente nuovo: cartella, README bilingue, riga nel `README.md` principale in tutte e due le lingue e riga qui.
- **Niente file sciolti** fuori dalle cartelle.
- Spostato, rinominato o tolto un file, si aggiornano nello stesso commit README, questa tabella e i percorsi scritti altrove (prove, script, commenti, i `CLAUDE.md` delle altre due repo).
- Lo controlla `android/tests/folders.py`, che su GitHub ferma la build.
- **Il pacchetto resta `it.posta.app` in ogni file**, qualunque sia la cartella: i nomi delle classi sono nel manifesto e sui telefoni. Le cartelle servono solo a chi legge.
- `MainActivity` è divisa in più file: `MainMenu.kt`, `MainRows.kt` e `MainChoices.kt` sono funzioni `internal fun MainActivity.…`, e i campi che usano sono `internal`. Da lì i nomi interni di `Screen` si scrivono per intero (`Screen.THREAD`, `Screen.Entry`).
- I testi nuovi vanno nel file `Texts….kt` del loro argomento, mai in `Texts.kt`, che sceglie solo la lingua.
- La stessa regola vale nelle tre repo: `posta-webui` (`folders.test.ts`), `posta-android` e `posta-windows` (`folders.py`).

## Compilare e provare

Niente Gradle: fa tutto GitHub Actions (`release.yml`).

- A mano (`workflow_dispatch`): prove, compilazione e schermate vere con Robolectric contro il server di prova, fotografate (artefatti `foto-1` e `foto-2`: due metà insieme; una classe nuova va aggiunta a una delle due). Usano la release di prova fissata di `posta-webui`; il suo numero non dipende da quello dell’APK.
- Su PR, a mano e sulle release: `emulatore` installa l’APK su Android 15 e prova l’editor con temi chiaro, seppia e scuro, zoom dell’interfaccia e tastiera. Foto e resoconto in `foto-emulatore`.
- Con un'etichetta `vX.Y.Z`: le stesse prove, poi firma e release con l'APK e `ultima.txt`.
- Ogni cosa nuova esce con le sue prove: logica in `android/tests/Tests.kt` (scrittura, elenco, calendario e aspetto nei file `Tests….kt` accanto, chiamati da `main`), schermate in `ScreensTest.kt` e `MailScreensTest.kt`, barra di scrittura e iscrizioni in `WritingTest.kt`, risposte pronte, attese e riassunti in `AnswersTest.kt` (gli attrezzi comuni sono in `OnScreen.kt`).

## Release

- **Changelog in due lingue** (regola dell'utente, 02/01/2027): ogni release ha le sue note in `NOTE.md`, prima in inglese, poi `---`, poi le stesse in italiano. Mai una lingua sola, mai note vecchie lasciate lì.
- **L'installer di Windows si chiama `setup`**, mai `installa`: `Posta-<versione>-setup.exe` (repo `posta-windows`).
- **"Cerca aggiornamenti" non installa da sola** se "Aggiorna da sola" è spenta: dice che c'è la versione nuova e mostra "Scarica e installa" (`Update.installsFound`).
- **Uscendo da una mail con il dito si vede l'elenco sotto** (chiesto dall'utente): `Reading` ha la finestra trasparente (`Theme.Reading`) e si sposta tutta (`pushAside` in `Screen.kt`). `MainActivity` quindi resta avviata anche a mail aperta: non contare sul suo `onStop`. Lo controlla `swipedAway` sull'emulatore.
- **La strada per il server** (`core/Way.kt`, chiesto dall'utente: il server non deve stare aperto su internet): ogni collegamento con il server passa da `Net.openUp` con `Store.way`, mai da un `openConnection` proprio; gli aggiornamenti da GitHub vanno diretti. Di base, se il proxy non va ci si ferma. Seguiranno WireGuard, ZeroTier e OpenVPN dentro l'app, come un SOCKS5 locale con password.
- **Ogni durata passa da `Motion.ms`**, così l'interruttore "Animazioni" le spegne tutte.
- **I rami si cancellano appena finiti**: quando le modifiche sono su `main` e le prove sono verdi si elimina il ramo, su GitHub e in locale. Prima si controlla che non contenga lavoro che su `main` manca.

Le tre app seguono le versioni dei rispettivi repository di vinciraia99. Android usa il numero breve (es. 1.29), ma per il codice APK si calcola sempre come se ci fossero tre numeri. Il canale e la firma restano quelli di Posta.

## Che cosa segue la pagina web dal 26/12/2026

Testata con viste, ricerca e stella; cartelle di tutte le caselle (inviati, bozze, spam, cestino, contrassegnate); regole che contrassegnano (`StarRules.kt`); categorie (`Categories.kt`, `/api/topics`, elenco con `folder=\Topic:<id>`); pixel inviati (`Openings.kt`); A, Cc e Ccn divisi, con un riquadro per indirizzo (`Recipients.kt`); peso degli allegati controllato (`Weight.kt`); file grandi su Google Drive e OneDrive (`BigFiles.kt`); in alto a destra il calendario, che fuori dalla posta in arrivo unificata diventa il tasto per tornarci (`allInboxes` in `MainPage.kt`); accessi di Google e Microsoft (`ServerSignIns.kt`); 24 colori con suggerimento (`Tints.kt`); controllo automatico dei messaggi con lo scudo colorato (`Reading.kt`); allegati e lettore degli `.eml` (`Attachments.kt`, i PDF si scaricano come prima); stampa e PDF (`PrintOut.kt`); "Invia ora" con conto alla rovescia (`SendWait.kt`); menu che si apre dal bordo sinistro (`Drawer.kt`, solo nell'app); dimensione del testo (`Store.sizeOf`); dimensione di tutta l'interfaccia (`Store.zoom`, vale anche per il testo delle mail in `Page.kt`); righe di anteprima (`Store.rows`); avvisi con "Non disturbare" (`Notices.passes`); un suono per ogni casella (`Sounds.kt`: un canale di Android per suono, creato quando serve); risposta diretta dell'assistente nel messaggio, con "Annulla" (`Helping.kt`); browser scelto per i link delle mail, come in Telegram (`Browsers.kt`, `Store.browser`: solo i link delle mail, non "Partecipa" né le mappe, che restano alle loro app); indirizzo per gli assistenti che si collegano da soli, senza chiave (`keyless` in `Assistants.kt`, dal server 1.41.0); memoria lasciata quando l'app non si vede (`Mail.lighter`); messaggio originale modificabile (`changeOriginal` in `Compose.kt`); HTML e Testo affiancati in cima ad "Altro" (`versions` in `Ui.kt`); barra di scorrimento a destra (`sideBar`): ogni vista nuova che scorre deve averla. Con un server più vecchio le voci che non conosce restano nascoste. `POSTA_SITE=<posta-webui>/webui/web/src` fa confrontare a `Tests.kt` servizi e colori con il sito. Animazioni in `Motion.kt`: mentre il menu scorre elenco e cartelle non si ridisegnano (`inMotion` in `MainActivity.kt`), altrimenti lo scorrimento si perde; prima si disegna, poi si chiude.

## Elenco e foto

- La rotella in alto (`turn`, `showRound` in `MainPage.kt`) scende da sotto la testata con il dito e quando si aggiorna, poi risale; quella in fondo (`others`) sta fra le righe, senza sfondo, finché ci sono mail più vecchie.
- La ricerca chiede `fast=1`: finché il server dice `pending` si chiede subito la pagina dopo, e i risultati si rimettono in ordine di data.
- Schermata di ricerca (`Search.kt`): recenti da `/api/searches` (sul server, uguali ovunque), scrivendo anche i contatti, sempre sotto. I filtri (`Filters.kt`) hanno le stesse parole di `query.rs` e `filters.ts`: si cambiano insieme, nelle tre lingue.
- Mail su disco (`Stash.kt`): messaggi aperti e prima pagina degli elenchi e delle ricerche, cifrati in `cacheDir/scorta` (80 MB, 7 giorni), per non richiederli al server. Fuori ciò che cambia da solo (`keepable`). Chi cambia il modo in cui si vedono i messaggi chiama `Mail.forget`, non `readOnes.clear()`; uscendo si svuota.
- Dall'elenco dei pixel di lettura si apre la mail esatta (`showSent` in `MainActivity.kt`, `/api/tracked/open`, dal server 1.19.2); l'oggetto si cerca solo se il server non risponde o non la trova.
- Rispondere e inoltrare tengono le foto (1.25): quelle esterne già viste le mette il server 1.20 nella risposta a `remote=0`, senza scaricare niente; quelle interne di una mail grande le prende `Compose.kt` (`Page.fetched`, `Page.toQuote`). 
- Sezione Utenti (1.25, `Users.kt`), uguale a `UserSettings.tsx`: si vede solo a chi gestisce un server che dice `role` in `/api/me` (dalla 1.20). Le regole senza Android stanno in `UserRules` (prove in `Tests.kt`) e sono quelle del server; toccando una persona le azioni salgono in un foglio, quelle delicate chiedono la password. La prova vera è `zf_users` in `ScreensTest.kt`.
- Foto dei mittenti (`SenderPhotos` in `Avatar.kt`): la versione è in `photo` di `from` e `to` (assente con i server prima dell'1.12), il file sta un mese in `cacheDir/foto` e si cancella uscendo.
- Allegati (`Attachments.kt`): dove finiscono e quali si aprono da soli sta in `Downloads.kt` (cartella scelta con il permesso del sistema, altrimenti Download; dallo spam niente si apre da solo). La fattura elettronica la legge il server (`/api/attachment/invoice`, campo `invoice` dell'allegato): qui si disegnano solo sezioni e righe.
- Allegati con un virus (`blocked` nell'esito di `/api/message/check`, dal server 1.17): `safely` in `Attachments.kt` chiede conferma prima di aprirli.
- Freccia delle caselle nel menu (1.27, chiesta dall'utente): piccola e tenue come sul sito, senza pillola, ma la zona che si tocca resta larga 104 e alta 56 dp. Non rimpicciolirla: la controlla `zz_two_mailboxes`.
- Scrivere (1.29, `EditorView.kt`): il testo è una pagina isolata (la stessa `Page` della lettura, CSP senza script) in cui l'app fa girare solo i suoi programmi, in `android/assets/writing/`. `formatting.js`, `pictures.js`, `signatures.js`, `signature_panels.js`, `assistant.js` e `pictures.css` sono **copie di `src/writing/` di posta-windows**, a loro volta fatte dal sito: si cambiano nel sito, poi `packaging/from_site.py` là e `cp ../posta-windows/src/writing/{formatting,pictures,signatures,signature_panels,assistant}.js ../posta-windows/src/writing/pictures.css android/assets/writing/` qui. Nostri sono solo `editor.js`, `editor.css` e `panel.css`. Prima della 1.29 era un `EditText`: tolto perché non può far girare il testo intorno a una foto né tenere una firma impaginata.
- La pagina cresce con il testo e scorre la schermata: `editor.js` dice quanto è alta, dov'è il cursore e dov'è la foto scelta (`dove`), e un dito sulla cornice della foto non fa scorrere (`dispatchTouchEvent`). Nelle firme invece (`fills`) scorre da sé, su foglio sempre chiaro.
- `EditorView.html` è ciò che la pagina ha detto per ultimo: prima di spedire, salvare o uscire si passa da `read`. Robolectric non esegue le pagine: gli script si provano in un browser vero con `android/tests/page.mjs`.
- Firme (1.29, server 1.27): `Signatures.kt` sceglie come `signatures/choose.ts` del sito; cambiata a mano, una firma non si sostituisce cambiando casella.
- Calendario (1.29): i promemoria hanno il loro canale e il loro interruttore (`Store.appointments`, server 1.28), separati da quelli della posta come ha chiesto l'utente.
- Posta senza server (1.29, server 1.25): dalla 1.35 sempre accesa, 90 giorni, un giro ogni ora; in Lettura si sceglie solo lo spazio (1 GB di serie) e se scaricarla solo con il Wi-Fi. `Kept.kt` tiene la copia in un `Vault` suo, `Collect.kt` la aggiorna.
- Disiscritti (1.28, chiesto dall'utente): in Iscrizioni il riquadro sparisce (`Subscriptions.stays`) e **nessuna mail si cancella né si sposta**; torna solo se scrivono ancora dopo 3 giorni, come sul server. Nella mail resta la sola scritta "ti sei già disiscritto", senza tasti (`unsubscribedAt`, dal server 1.23).
- Tasti negli avvisi (`note`): sempre affiancati (`SideBySide`), anche con l'interfaccia al 130%.
- Per saltare le prove, solo se lo chiede l'utente: push con `[skip ci]`, poi `gh workflow run app.yml -f prove=false`.

## Impostazioni

Dieci sezioni (`Sections.kt`), con ordine, nomi e colori identici a sito e PC: si cambiano nelle tre repo insieme, e `Tests.kt` le confronta con il sito se c'è `POSTA_SITE`. Una scelta nuova va nella sezione che dice dove se ne vede l'effetto. L'extra `"scheda"` è il posto nell'elenco: usare `FILTERS` e `SIGN_INS`. "Accessi e aggiornamenti" la vedono tutti (dalla 1.26): in cima versione e "Cerca aggiornamenti", sotto Google e Microsoft solo per chi gestisce. Le pagine si cambiano anche trascinando di lato (`SidePages.kt`, solo su Android per scelta dell'utente; regole in `Turning`): dietro la pagina si vede quale arriva, agli estremi resiste, e barre e campi di testo in uso tengono il loro gesto. Cambiando sezione la pagina scorre di lato (`go` in `SettingsScreen.kt`), ferma se le animazioni di Android sono spente.

## Regole

- **Scudo arancione o rosso: aprendo la mail l'avviso con i motivi compare da solo**, senza toccare niente. Vale per sito, Android e PC, e per ogni esito diverso da `ok`; con il verde resta chiuso dietro lo scudo. Chi legge lo può chiudere, ma riaprendo la mail ricompare. È stato chiesto più volte: non tornare a mostrarlo solo per il rosso. Qui lo decide `inspect` in `Reading.kt`, prova `t_subscriptions_and_virus`.
- **I loghi accanto alle mail non si tolgono**: in «Tutte le caselle» ogni riga dell'elenco ha, in fondo alla riga dell'oggetto, il logo del servizio della casella nel suo colore (sito: `LogoMono` in `MessageList.tsx`; PC: `r.logo` in `ui/mail.slint`; Android: `Logos.mono` in `MessageList.kt`), e a sinistra la foto o il logo del mittente. Vale per sito, Android e PC, uguali. Sul PC mancava (c'era solo una riga colorata) e l'utente l'ha chiesto il 29/12/2026: chi tocca l'elenco confronta le foto delle schermate con il sito prima di pubblicare.
- Il pacchetto resta `it.posta.app`: lo usa l'accesso dal browser. La firma è nostra, nei segreti `ANDROID_P12` e `ANDROID_PASSWORD`: se si perde, l'app installata non si aggiorna più.
- L'app dell'autore ha un'altra firma: va disinstallata prima di mettere questa. Dalla 1.9 prende gli aggiornamenti dalle release (`Update.kt`) e dalla 1.10 li propone all'avvio, al massimo una volta l'ora; niente si scarica senza un sì: la chiave privata degli aggiornamenti è nel segreto `CHIAVE_AGGIORNAMENTI`, la pubblica nella variabile `CHIAVE_PUBBLICA`. Se si perde o si cambia, le app installate rifiutano gli aggiornamenti. Tenendo premuto "Cerca aggiornamenti" si sceglie un'altra repo, con token se è privata: il token va solo a `api.github.com`.
- L'indirizzo del server si scrive a mano: non mostrare né suggerire quello in uso.
- **Reti private** (WireGuard, OpenVPN, ZeroTier): il motore sta in `posta-windows/tunnel/`, lo accende `Tunnel.kt` e il punto esatto è `TUNNEL_COMMIT` in `release.yml`. Se la rete non va non si va mai diretti, se non con l'interruttore.
- La repo è pubblica: commit, registri e artefatti li vede chiunque, e l'app trova gli aggiornamenti senza token. Niente segreti, indirizzi veri o dati personali nel codice e nei commit, e nei commit nessun riferimento a strumenti di scrittura automatica.
