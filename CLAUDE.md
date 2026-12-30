# Posta per Android (repo pubblica dal 27/12/2026)

App nativa in Kotlin per il server Posta. **Non è una WebView**: le schermate sono scritte a mano e parlano con le API del server.

## Le repo e come sono legate

| Nostra | Repo madre (pubblica) | Che cos'è |
|---|---|---|
| `vinciraia99/posta-android`, questa | `andrea1999-wq/posta-android` | L'app |
| `vinciraia99/posta-webui` | `andrea1999-wq/posta-api` | Il server Rust: tutte le API usate qui |
| `vinciraia99/posta-webui`, cartella `webui/` | `andrea1999-wq/posta-webui` | La pagina web, modello per aspetto e comportamento |

L'app si adegua agli altri due, mai il contrario. Il `CLAUDE.md` di `vinciraia99/posta-webui` ha lo schema completo.

| Nell'app (`android/kotlin/it/posta/app/`) | Copia da `vinciraia99/posta-webui` |
|---|---|
| `Sections.kt` | `SEZIONI` in `webui/web/src/settings/components/sections.tsx` |
| `Themes.kt`, `Colors` in `Ui.kt` | `webui/web/src/appearance/themes.ts`, `[data-tema]` in `styles/themes.css` |
| `Providers.kt` | `webui/web/src/mailboxes/accountForm.ts` |
| `Logos.kt`, `res/drawable/m_*`, `res/drawable-nodpi/s_*` | `webui/web/src/mailboxes/monoLogos.ts`, `logos/` |
| `Texts….kt` | `webui/web/src/core/i18n/en.json`, `de.json` |
| `Api.kt`, `Models.kt` | `server/src/http/api/`, `webui/shared/types.ts` |

Una richiesta nuova al server deve reggere anche un server più vecchio, che risponde 404.

## Prendere le novità dalla madre

`git fetch madre && git merge madre/main`. Nei conflitti restano le nostre scelte: menu a sinistra senza barra in basso, elenco piatto, temi, domanda sul pixel a ogni invio o occhio in fondo a chi scrive (`askTracking`), icona dei pixel in arrivo. `.github/workflows/versione.yml` della madre qui non serve: c'è `app.yml`.

Dal 27/12/2026 nomi, file e commenti nuovi sono in inglese, mentre la madre li ha in italiano: nell'unione i file cambiano nome (`Lettura.kt` → `Reading.kt`, `Impostazioni.kt` → `SettingsScreen.kt`, `Dati.kt` → `Store.kt`, `Vista.kt` → `Ui.kt`, `Schermata.kt` → `Screen.kt`, `Scrivi.kt` → `Compose.kt`, `Elenco.kt` → `MessageList.kt`, `Rete.kt` → `Net.kt`, `Avvisi.kt` → `Notices.kt`) e le novità si riportano a mano. Restano in italiano, perché sono già sui telefoni, le chiavi salvate e i nomi passati fra le schermate (`"avvisi"`, `"rif"`, `"apri"`), i testi in `tr(...)` e le chiavi del formato `ultima.txt`.

Nella mail aperta il tasto indietro è flottante: sta fermo sopra il testo, l'oggetto parte sotto e scorre via con la mail.

## Cartelle, file e README (regola dell'utente, 28/12/2026)

Il codice sta in `android/kotlin/it/posta/app/`, in cartelle per componente. **Leggere questa tabella prima di cercare un file o di crearne uno.**

| Cartella | File |
|---|---|
| `app/` | `MainActivity.kt`, `MainMenu.kt`, `MainRows.kt`, `MainChoices.kt`, `MainPanes.kt`, `Screen.kt` |
| `texts/` | `Texts.kt`, `TextsApp.kt`, `TextsMail.kt`, `TextsWriting.kt`, `TextsCalendar.kt`, `TextsSignatures.kt`, `TextsCopies.kt`, `TextsSettings.kt`, `TextsSite.kt` |
| `appearance/` | `Ui.kt`, `Themes.kt`, `Motion.kt`, `Sheet.kt`, `PullBox.kt`, `Drawer.kt`, `SidePages.kt` |
| `core/` | `Net.kt`, `Api.kt`, `Models.kt`, `Preferences.kt`, `Store.kt`, `Vault.kt`, `Stash.kt` |
| `signin/` | `SignIn.kt`, `FromTheSite.kt`, `Lock.kt` |
| `mailboxes/` | `Mailboxes.kt`, `Providers.kt`, `Logos.kt`, `Tints.kt` |
| `list/` | `MessageList.kt`, `Search.kt`, `Filters.kt`, `Actions.kt` |
| `reading/` | `Reading.kt`, `Conversation.kt`, `Page.kt`, `Pec.kt`, `Attachments.kt`, `Downloads.kt`, `PrintOut.kt` |
| `writing/` | `Compose.kt`, `Editore.kt`, `Bar.kt`, `Looks.kt`, `Photo.kt`, `Recipients.kt`, `Weight.kt`, `BigFiles.kt`, `SendWait.kt`, `Outbox.kt`, `Openings.kt` |
| `signatures/` | `Signatures.kt`, `SignatureSettings.kt`, `SignatureEditor.kt`, `SignatureWords.kt` |
| `sorting/` | `Categories.kt`, `StarRules.kt`, `Subscriptions.kt` |
| `calendar/` | `Calendar.kt`, `WeekHours.kt`, `EventLookup.kt`, `Events.kt`, `EventSheet.kt`, `Reminders.kt`, `Places.kt`, `Invites.kt`, `Calendars.kt`, `CalendarSettings.kt` |
| `notices/` | `Notices.kt`, `Appointment.kt`, `NoticeAction.kt`, `Restart.kt` |
| `offline/` | `Kept.kt`, `Collect.kt`, `Find.kt`, `OfflineSettings.kt` |
| `transfer/` | `Transfers.kt`, `TransferSettings.kt` |
| `settings/` | `SettingsScreen.kt`, `Sections.kt`, `Security.kt`, `ServerSignIns.kt`, `Users.kt` |
| `updates/` | `Update.kt`, `UpdatePackage.kt` |

- **Nessun file di codice oltre 500 righe**, prove e script compresi: "lo deve poter leggere una persona". Quando un file ci si avvicina si divide **per argomento**, con un nome che dice che cosa c'è dentro; mai `parte1` e `parte2`, mai righe unite per stare nel limite.
- **Un file nuovo** va nella cartella del suo componente, con una riga nel README di quella cartella (in inglese e in italiano) e nella tabella qui sopra. Un componente nuovo: cartella, README bilingue, riga nel `README.md` principale in tutte e due le lingue e riga qui.
- **Niente file sciolti** fuori dalle cartelle.
- Spostato, rinominato o tolto un file, si aggiornano nello stesso commit README, questa tabella e i percorsi scritti altrove (prove, script, commenti, i `CLAUDE.md` delle altre due repo).
- Lo controlla `android/tests/folders.py` (si prova anche sul Raspberry: `python3 android/tests/folders.py`), che su GitHub ferma la build.
- **Il pacchetto resta `it.posta.app` in ogni file**, qualunque sia la cartella: i nomi delle classi sono nel manifesto e sui telefoni. Le cartelle servono solo a chi legge.
- `MainActivity` è divisa in più file: `MainMenu.kt`, `MainRows.kt` e `MainChoices.kt` sono funzioni `internal fun MainActivity.…`, e i campi che usano sono `internal`. Da lì i nomi interni di `Screen` si scrivono per intero (`Screen.THREAD`, `Screen.Entry`).
- I testi nuovi vanno nel file `Texts….kt` del loro argomento, mai in `Texts.kt`, che sceglie solo la lingua.
- Nelle unioni con la madre git non segue un file diviso: le modifiche a `Testi.kt` e `MainActivity.kt` si riportano a mano nel pezzo giusto.
- La stessa regola vale nelle tre repo: `posta-webui` (`folders.test.ts`), `posta-android` e `posta-windows` (`folders.py`).

## Compilare e provare

Niente Gradle, niente emulatori, niente compilazioni sul Raspberry: fa tutto GitHub Actions (`app.yml`).

- Push su `main`: prove, compilazione, firma; l'APK è l'artefatto `apk`.
- A mano, con `schermate`: apre le schermate vere con Robolectric contro il server di prova e le fotografa (artefatti `foto-1` e `foto-2`: due metà delle prove, insieme; una classe nuova va aggiunta a una delle due in `app.yml`). Il server è il file `posta-1.28` della release `strumenti`: quando cambiano le API si aggiunge quello nuovo (artefatto `program` di `vinciraia99/posta-webui`) e si cambia il nome in `app.yml`.
- Ogni cosa nuova esce con le sue prove: logica in `android/tests/Tests.kt`, schermate in `android/tests/ScreensTest.kt`, barra di scrittura e iscrizioni in `WritingTest.kt` (gli attrezzi comuni sono in `OnScreen.kt`).

## Release

A ogni APK consegnato si crea la release `v<versione>` in questa repo, con dentro i due file dell'artefatto `apk`: l'APK firmato e `ultima.txt`, l'avviso che le app leggono per aggiornarsi (`gh release create … --latest`). Senza `ultima.txt` nell'ultima release nessuno si aggiorna. La release `strumenti` è un'altra cosa e resta.

Le versioni sono nella forma X.Y dalla 1.0; il codice interno di Android si calcola su tre numeri (1.0 → 10000), altrimenti il telefono rifiuta l'aggiornamento.

## Che cosa segue la pagina web dal 26/12/2026

Testata con viste, ricerca e stella; cartelle di tutte le caselle (inviati, bozze, spam, cestino, contrassegnate); regole che contrassegnano (`StarRules.kt`); categorie (`Categories.kt`, `/api/topics`, elenco con `folder=\Topic:<id>`); pixel inviati (`Openings.kt`); A, Cc e Ccn divisi, con un riquadro per indirizzo (`Recipients.kt`); peso degli allegati controllato (`Weight.kt`); file grandi su Google Drive e OneDrive (`BigFiles.kt`); in alto a destra il calendario, che fuori dalla posta in arrivo unificata diventa il tasto per tornarci (`cornerOf` in `MainActivity.kt`); accessi di Google e Microsoft (`ServerSignIns.kt`); 24 colori con suggerimento (`Tints.kt`); controllo automatico dei messaggi con lo scudo colorato (`Conversation.kt`); allegati e lettore degli `.eml` (`Attachments.kt`, i PDF si scaricano come prima); stampa e PDF (`PrintOut.kt`); "Invia ora" con conto alla rovescia (`SendWait.kt`); menu che si apre dal bordo sinistro (`Drawer.kt`, solo nell'app); dimensione del testo (`Store.sizeOf`); dimensione di tutta l'interfaccia (`Store.zoom`, vale anche per il testo delle mail in `Page.kt`); righe di anteprima (`Store.rows`); avvisi con "Non disturbare" (`Notices.passes`); messaggio originale modificabile (`changeOriginal` in `Compose.kt`); HTML e Testo affiancati in cima ad "Altro" (`versions` in `Ui.kt`); barra di scorrimento a destra (`sideBar`): ogni vista nuova che scorre deve averla. Con un server più vecchio le voci che non conosce restano nascoste. `POSTA_SITO=<posta-webui>/webui/web/src` fa confrontare a `Tests.kt` servizi e colori con il sito. Animazioni in `Motion.kt`: mentre il menu scorre elenco e cartelle non si ridisegnano (`inMotion` in `MainActivity.kt`), altrimenti lo scorrimento si perde; prima si disegna, poi si chiude.

## Elenco e foto

- La rotella in alto (`turn`, `showRound` in `MainActivity.kt`) scende da sotto la testata con il dito e quando si aggiorna, poi risale; quella in fondo (`others`) sta fra le righe, senza sfondo, finché ci sono mail più vecchie.
- La ricerca chiede `fast=1`: finché il server dice `pending` si chiede subito la pagina dopo, e i risultati si rimettono in ordine di data.
- Schermata di ricerca (`Search.kt`): recenti da `/api/searches` (sul server, uguali ovunque), scrivendo anche i contatti, sempre sotto. I filtri (`Filters.kt`) hanno le stesse parole di `query.rs` e `filters.ts`: si cambiano insieme, nelle tre lingue.
- Mail su disco (`Stash.kt`): messaggi aperti e prima pagina degli elenchi e delle ricerche, cifrati in `cacheDir/scorta` (80 MB, 7 giorni), per non richiederli al server. Fuori ciò che cambia da solo (`keepable`). Chi cambia il modo in cui si vedono i messaggi chiama `Mail.forget`, non `readOnes.clear()`; uscendo si svuota.
- Dall'elenco dei pixel di lettura si apre la mail esatta (`showSent` in `MainActivity.kt`, `/api/tracked/open`, dal server 1.19.2); l'oggetto si cerca solo se il server non risponde o non la trova.
- Rispondere e inoltrare tengono le foto (1.25): quelle esterne già viste le mette il server 1.20 nella risposta a `remote=0`, senza scaricare niente; quelle interne di una mail grande le prende `Compose.kt` (`Page.fetched`, `Page.toQuote`). 
- Sezione Utenti (1.25, `Users.kt`), uguale a `UserSettings.tsx`: si vede solo a chi gestisce un server che dice `role` in `/api/me` (dalla 1.20). Le regole senza Android stanno in `UserRules` (prove in `Tests.kt`) e sono quelle del server; toccando una persona le azioni salgono in un foglio, quelle delicate chiedono la password. La prova vera è `zf_users` in `ScreensTest.kt`.
- Foto dei mittenti (`Foto` in `Ui.kt`): la versione è in `photo` di `from` e `to` (assente con i server prima dell'1.12), il file sta un mese in `cacheDir/foto` e si cancella uscendo.
- Allegati (`Attachments.kt`): dove finiscono e quali si aprono da soli sta in `Downloads.kt` (cartella scelta con il permesso del sistema, altrimenti Download; dallo spam niente si apre da solo). La fattura elettronica la legge il server (`/api/attachment/invoice`, campo `invoice` dell'allegato): qui si disegnano solo sezioni e righe.
- Allegati con un virus (`blocked` nell'esito di `/api/message/check`, dal server 1.17): `safely` in `Attachments.kt` chiede conferma prima di aprirli.
- Freccia delle caselle nel menu (1.27, chiesta dall'utente): piccola e tenue come sul sito, senza pillola, ma la zona che si tocca resta larga 104 e alta 56 dp. Non rimpicciolirla: la controlla `zz_two_mailboxes`.
- Scrivere (1.29, `Editore.kt`): il testo è una pagina isolata (la stessa `Page` della lettura, CSP senza script) in cui l'app fa girare solo i suoi programmi, in `android/assets/writing/`. `formatting.js`, `pictures.js`, `signatures.js`, `signature_panels.js` e `pictures.css` sono **copie di `src/writing/` di posta-windows**, a loro volta fatte dal sito: si cambiano nel sito, poi `packaging/from_site.py` là e `cp ../posta-windows/src/writing/{formatting,pictures,signatures,signature_panels}.js ../posta-windows/src/writing/pictures.css android/assets/writing/` qui. Nostri sono solo `editor.js`, `editor.css` e `panel.css`. Prima della 1.29 era un `EditText`: tolto perché non può far girare il testo intorno a una foto né tenere una firma impaginata.
- La pagina cresce con il testo e scorre la schermata: `editor.js` dice quanto è alta, dov'è il cursore e dov'è la foto scelta (`dove`), e un dito sulla cornice della foto non fa scorrere (`dispatchTouchEvent`). Nelle firme invece (`fills`) scorre da sé, su foglio sempre chiaro.
- `Editore.html` è ciò che la pagina ha detto per ultimo: prima di spedire, salvare o uscire si passa da `read`. Robolectric non esegue le pagine: gli script si provano in un browser vero con `android/tests/page.mjs`.
- Firme (1.29, server 1.27): `Signatures.kt` sceglie come `signatures/choose.ts` del sito; cambiata a mano, una firma non si sostituisce cambiando casella.
- Calendario (1.29): i promemoria hanno il loro canale e il loro interruttore (`Store.appointments`, server 1.28), separati da quelli della posta come ha chiesto l'utente.
- Posta senza server (1.29, server 1.25): spenta all'inizio, 90 giorni e 500 MB quando si accende, tutto impostabile in Lettura. `Kept.kt` tiene la copia in un `Vault` suo, `Collect.kt` la aggiorna.
- Disiscritti (1.28, chiesto dall'utente): in Iscrizioni il riquadro sparisce (`Subscriptions.stays`) e **nessuna mail si cancella né si sposta**; torna solo se scrivono ancora dopo 3 giorni, come sul server. Nella mail resta la sola scritta "ti sei già disiscritto", senza tasti (`unsubscribedAt`, dal server 1.23).
- Tasti negli avvisi (`note`): sempre affiancati (`SideBySide`), anche con l'interfaccia al 130%.
- Per saltare le prove, solo se lo chiede l'utente: push con `[skip ci]`, poi `gh workflow run app.yml -f prove=false`.

## Tablet (1.30, chiesto dall'utente il 30/12/2026)

- `Panes` in `MainPanes.kt` decide dalla misura della finestra, non dal tipo di apparecchio: da 700 × 480 dp elenco e mail affiancati, da 1100 anche il menu sempre in vista. Un telefono, anche di traverso, resta com'era. Vale con lo schermo diviso e con i pieghevoli: se la finestra cambia forma (`newShape`) la mail aperta resta aperta.
- La mail è una `Conversation`, senza schermata: la contengono `Reading` sul telefono e `MainActivity` sul tablet. Per aprirne una si passa sempre da `readHere`, mai da `startActivity(Reading)`.
- Con il menu fisso `menu` resta vuoto e nascosto, `menuIsOpen` è falso e `drawer.still` ferma il trascinamento: chi cambia elenco lo ridisegna (`drawFolders`).
- Fogli e avvisi in basso al massimo 600 e 560 dp, in mezzo; le schermate a parte dicono in `widest` quanto si allargano.

## Impostazioni

Dieci sezioni (`Sections.kt`), con ordine, nomi e colori identici a sito e PC: si cambiano nelle tre repo insieme, e `Tests.kt` le confronta con il sito se c'è `POSTA_SITO`. Una scelta nuova va nella sezione che dice dove se ne vede l'effetto. L'extra `"scheda"` è il posto nell'elenco: usare `FILTERS` e `SIGN_INS`. "Accessi e aggiornamenti" la vedono tutti (dalla 1.26): in cima versione e "Cerca aggiornamenti", sotto Google e Microsoft solo per chi gestisce. Le pagine si cambiano anche trascinando di lato (`SidePages.kt`, solo su Android per scelta dell'utente; regole in `Turning`): dietro la pagina si vede quale arriva, agli estremi resiste, e barre e campi di testo in uso tengono il loro gesto. Cambiando sezione la pagina scorre di lato (`go` in `SettingsScreen.kt`), ferma se le animazioni di Android sono spente.

## Regole

- **Scudo arancione o rosso: aprendo la mail l'avviso con i motivi compare da solo**, senza toccare niente. Vale per sito, Android e PC, e per ogni esito diverso da `ok`; con il verde resta chiuso dietro lo scudo. Chi legge lo può chiudere, ma riaprendo la mail ricompare. È stato chiesto più volte: non tornare a mostrarlo solo per il rosso. Qui lo decide `inspect` in `Conversation.kt`, prova `t_subscriptions_e_virus`.
- **I loghi accanto alle mail non si tolgono**: in «Tutte le caselle» ogni riga dell'elenco ha, in fondo alla riga dell'oggetto, il logo del servizio della casella nel suo colore (sito: `LogoMono` in `MessageList.tsx`; PC: `r.logo` in `ui/mail.slint`; Android: `Logos.mono` in `MessageList.kt`), e a sinistra la foto o il logo del mittente. Vale per sito, Android e PC, uguali. Sul PC mancava (c'era solo una riga colorata) e l'utente l'ha chiesto il 29/12/2026: chi tocca l'elenco confronta le foto delle schermate con il sito prima di pubblicare.
- Il pacchetto resta `it.posta.app`: lo usa l'accesso dal browser. La firma è nostra, nei segreti `ANDROID_P12` e `ANDROID_PASSWORD`: se si perde, l'app installata non si aggiorna più.
- L'app dell'autore ha un'altra firma: va disinstallata prima di mettere questa. Dalla 1.9 prende gli aggiornamenti dalle release (`Update.kt`) e dalla 1.10 li propone all'avvio, al massimo una volta l'ora; niente si scarica senza un sì: la chiave privata degli aggiornamenti è nel segreto `CHIAVE_AGGIORNAMENTI`, la pubblica nella variabile `CHIAVE_PUBBLICA`. Se si perde o si cambia, le app installate rifiutano gli aggiornamenti. Tenendo premuto "Cerca aggiornamenti" si sceglie un'altra repo, con token se è privata: il token va solo a `api.github.com`.
- L'indirizzo del server si scrive a mano: non mostrare né suggerire quello in uso.
- La repo è pubblica: commit, registri e artefatti li vede chiunque, e l'app trova gli aggiornamenti senza token. Niente segreti, indirizzi veri o dati personali nel codice e nei commit, e nei commit nessun riferimento a strumenti di scrittura automatica.
