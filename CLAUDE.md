# Posta per Android (repo privata; pubblica per qualche ora il 27/12/2026)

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
| `Temi.kt`, `Colori` in `Vista.kt` | `webui/web/src/themes.ts`, `[data-tema]` in `styles.css` |
| `Fornitori.kt` | `webui/web/src/accountForm.ts` |
| `Loghi.kt`, `res/drawable/m_*`, `res/drawable-nodpi/s_*` | `webui/web/src/monoLogos.ts`, `logos/` |
| `Testi.kt` | `webui/web/src/i18n/en.json`, `de.json` |
| `Api.kt`, `Modelli.kt` | `server/src/api.rs`, `webui/shared/types.ts` |

Una richiesta nuova al server deve reggere anche un server più vecchio, che risponde 404.

## Prendere le novità dalla madre

`git fetch madre && git merge madre/main`. Nei conflitti restano le nostre scelte: menu a sinistra senza barra in basso, elenco piatto, temi, domanda sul pixel a ogni invio o occhio in fondo a chi scrive (`askTracking`), icona dei pixel in arrivo. `.github/workflows/versione.yml` della madre qui non serve: c'è `app.yml`.

## Compilare e provare

Niente Gradle, niente emulatori, niente compilazioni sul Raspberry: fa tutto GitHub Actions (`app.yml`).

- Push su `main`: prove, compilazione, firma; l'APK è l'artefatto `apk`.
- A mano, con `schermate`: apre le schermate vere con Robolectric contro il server di prova e le fotografa (artefatto `foto`). Il server è il file `posta` della release `strumenti`: si aggiorna con l'artefatto `program` di `vinciraia99/posta-webui` quando cambiano le API.
- Ogni cosa nuova esce con le sue prove: logica in `android/prove/Prove.kt`, schermate in `android/prove/SchermateTest.kt`.

## Release

A ogni APK consegnato si crea la release `v<versione>` in questa repo, con dentro i due file dell'artefatto `apk`: l'APK firmato e `ultima.txt`, l'avviso che le app leggono per aggiornarsi (`gh release create … --latest`). Senza `ultima.txt` nell'ultima release nessuno si aggiorna. La release `strumenti` è un'altra cosa e resta.

Le versioni sono nella forma X.Y dalla 1.0; il codice interno di Android si calcola su tre numeri (1.0 → 10000), altrimenti il telefono rifiuta l'aggiornamento.

## Che cosa segue la pagina web dal 26/12/2026

Testata con viste, ricerca e stella; cartelle di tutte le caselle (inviati, bozze, spam, cestino, contrassegnate); regole che contrassegnano (`Contrassegni.kt`); categorie (`Categorie.kt`, `/api/topics`, elenco con `folder=\Topic:<id>`); pixel inviati (`Tracciate.kt`); A, Cc e Ccn divisi, con un riquadro per indirizzo (`Destinatari.kt`); peso degli allegati controllato (`Peso.kt`); file grandi su Google Drive e OneDrive (`Grandi.kt`); in alto a destra il calendario, che fuori dalla posta in arrivo unificata diventa il tasto per tornarci (`angolo` in `MainActivity.kt`); accessi di Google e Microsoft (`Accessi.kt`); 24 colori con suggerimento (`Tinte.kt`); controllo automatico dei messaggi con lo scudo colorato (`Lettura.kt`); allegati e lettore degli `.eml` (`Allegati.kt`, i PDF si scaricano come prima); stampa e PDF (`Stampa.kt`); "Invia ora" con conto alla rovescia (`Attesa.kt`); menu che si apre dal bordo sinistro (`Cassetto.kt`, solo nell'app); dimensione del testo (`Dati.dimensione`); dimensione di tutta l'interfaccia (`Dati.scala`, vale anche per il testo delle mail in `Pagina.kt`); righe di anteprima (`Dati.righe`); avvisi con "Non disturbare" (`Avvisi.passa`); messaggio originale modificabile (`cambiaOriginale` in `Scrivi.kt`); HTML e Testo affiancati in cima ad "Altro" (`versioni` in `Vista.kt`); barra di scorrimento a destra (`barraLaterale`): ogni vista nuova che scorre deve averla. Con un server più vecchio le voci che non conosce restano nascoste. `POSTA_SITO=<posta-webui>/webui/web/src` fa confrontare a `Prove.kt` servizi e colori con il sito. Animazioni in `Moto.kt`: mentre il menu scorre elenco e cartelle non si ridisegnano (`inMoto` in `MainActivity.kt`), altrimenti lo scorrimento si perde; prima si disegna, poi si chiude.

## Elenco e foto

- La rotella in alto (`giro`, `mostraGiro` in `MainActivity.kt`) scende da sotto la testata con il dito e quando si aggiorna, poi risale; quella in fondo (`altre`) sta fra le righe, senza sfondo, finché ci sono mail più vecchie.
- La ricerca chiede `fast=1`: finché il server dice `pending` si chiede subito la pagina dopo, e i risultati si rimettono in ordine di data.
- Schermata di ricerca (`Ricerca.kt`): recenti da `/api/searches` (sul server, uguali ovunque), scrivendo anche i contatti, sempre sotto. I filtri (`Filtri.kt`) hanno le stesse parole di `query.rs` e `filters.ts`: si cambiano insieme, nelle tre lingue.
- Mail su disco (`Scorta.kt`): messaggi aperti e prima pagina degli elenchi e delle ricerche, cifrati in `cacheDir/scorta` (80 MB, 7 giorni), per non richiederli al server. Fuori ciò che cambia da solo (`tenibile`). Chi cambia il modo in cui si vedono i messaggi chiama `Posta.scorda`, non `letti.clear()`; uscendo si svuota.
- Foto dei mittenti (`Foto` in `Vista.kt`): la versione è in `photo` di `from` e `to` (assente con i server prima dell'1.12), il file sta un mese in `cacheDir/foto` e si cancella uscendo.
- In Impostazioni la scheda Accessi c'è solo se qualcosa va sistemato (`guardaAccessi`): accesso non configurato, calendario o Drive mancante.
- Tasti negli avvisi (`nota`): sempre affiancati (`Affiancati`), anche con l'interfaccia al 130%.
- Per saltare le prove, solo se lo chiede l'utente: push con `[skip ci]`, poi `gh workflow run app.yml -f prove=false`.

## Regole

- Il pacchetto resta `it.posta.app`: lo usa l'accesso dal browser. La firma è nostra, nei segreti `ANDROID_P12` e `ANDROID_PASSWORD`: se si perde, l'app installata non si aggiorna più.
- L'app dell'autore ha un'altra firma: va disinstallata prima di mettere questa. Dalla 1.9 prende gli aggiornamenti dalle release (`Aggiorna.kt`) e dalla 1.10 li propone all'avvio, al massimo una volta l'ora; niente si scarica senza un sì: la chiave privata degli aggiornamenti è nel segreto `CHIAVE_AGGIORNAMENTI`, la pubblica nella variabile `CHIAVE_PUBBLICA`. Se si perde o si cambia, le app installate rifiutano gli aggiornamenti. Tenendo premuto "Cerca aggiornamenti" si sceglie un'altra repo, con token se è privata: il token va solo a `api.github.com`.
- L'indirizzo del server si scrive a mano: non mostrare né suggerire quello in uso.
- La repo può tornare pubblica: finché è privata l'app trova gli aggiornamenti solo con un token. Niente segreti, indirizzi veri o dati personali nel codice e nei commit, e nei commit nessun riferimento a strumenti di scrittura automatica.
