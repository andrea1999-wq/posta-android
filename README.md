# Posta for Android

**English** · [Italiano](#posta-per-android)

The Android app of [Posta](https://github.com/andrea1999-wq/posta-api), personal email on your own server. Android 10 or newer.

**[Download the APK](https://github.com/andrea1999-wq/posta-android/releases/latest)**, allow your browser to install apps, open it and type the address of your server.

- It contains no address, no account and no key: everything stays on your server.
- Notifications come straight from your server, with no Google in between.
- New mail is grouped by mailbox, with sender and subject on each line; mark as read, archive and delete work from the notification, and one-time codes can be copied from there.
- A self-made certificate is accepted only after you compare its fingerprint. Fingerprint or face lock.
- It updates itself from this page and installs only what is signed with this project's key.
- Native, entirely in Kotlin, without other libraries and without Gradle. In English, German and Italian.
- Swipe in from the left edge to open the menu. Attached messages (`.eml`) are read in the app; any message can be printed or saved as a PDF.
- All mailboxes together, search, scheduled send and undo, calendar, subscriptions, virus and fraud check, blocked tracking pixels.
- The whole interface can be made smaller or larger, with a preview, and the list shows from 0 to 5 preview lines. The original message can be edited when replying or forwarding. Notifications can also get through Do Not Disturb, if you allow it.

## Building your own

On Linux, with Node, `python3`, a JDK 21 (`JAVA_HOME`) and the Android SDK (`ANDROID_HOME`). The app is written in Kotlin:
the JDK is only needed on the PC, because the Kotlin compiler and the Android tools run on it.

    scripts/strumenti.sh           # finds or installs platform 36, build-tools 36 and Kotlin
    android/prove/prova.sh         # tests that don't need a phone
    node scripts/android.mjs       # uscita/Posta-….apk

On GitHub the workflow *Versione* does the same when you push a `vX.Y.Z` tag equal to the version in `package.json`. The first job compiles
and never sees a key; only the second one signs. A fork needs its own keys, and its apps look for updates in the fork:

- variable `CHIAVE_PUBBLICA`: the public update key (how to create the pair: top of `scripts/avviso.mjs`);
- environment `pubblicazione`, limited to `v*` tags, with the secrets `CHIAVE_AGGIORNAMENTI` (the private one, PEM), `ANDROID_P12` (keystore in base64)
  and `ANDROID_PASSWORD`.

Without a key in `android/firma/`, building on your own PC creates one: keep it safe, without it updates can't be installed over the old version. Code comments are in Italian.

## License

AGPL-3.0. Part of [Posta](https://github.com/andrea1999-wq/posta-api), derived from [Ratatoskr](https://github.com/magnuspihl/Ratatoskr).
Found a security problem? [Report it privately](https://github.com/andrea1999-wq/posta-api/security/advisories/new).

---

# Posta per Android

[English](#posta-for-android) · **Italiano**

L'app Android di [Posta](https://github.com/andrea1999-wq/posta-api), la posta personale sul proprio server. Android 10 o più nuovo.

**[Scarica l'APK](https://github.com/andrea1999-wq/posta-android/releases/latest)**, permetti al browser di installare app, aprila e scrivi l'indirizzo del tuo server.

- Dentro non ci sono indirizzi, account né chiavi: tutto resta sul proprio server.
- Gli avvisi arrivano direttamente dal server, senza Google in mezzo.
- La posta nuova è raggruppata per casella, con mittente e oggetto su ogni riga; segna letto, archivia ed elimina si fanno dall'avviso, da cui si copiano anche i codici monouso.
- Un certificato fatto in casa si accetta solo dopo averne confrontato l'impronta. Blocco con impronta o volto.
- Si aggiorna da sola da questa pagina e installa solo ciò che è firmato con la chiave di questo progetto.
- Nativa, tutta in Kotlin, senza altre librerie e senza Gradle. In italiano, inglese e tedesco.
- Il menu si apre scorrendo dal bordo sinistro. I messaggi allegati (`.eml`) si leggono nell'app; ogni messaggio si stampa o si salva in PDF. I file troppo grandi per una mail vanno nel tuo Google Drive o OneDrive, con un link nel messaggio.
- Tutte le caselle insieme, ricerca, invio programmato e annullabile, calendario, iscrizioni, controllo di virus e truffe, pixel di tracciamento bloccati.
- Tutta l'interfaccia si rimpicciolisce o si ingrandisce, con un'anteprima, e l'elenco mostra da 0 a 5 righe di ogni mail. Rispondendo o inoltrando si modifica anche il messaggio originale. Gli avvisi possono passare anche con "Non disturbare", se lo permetti.

## Compilarla da sé

Su Linux, con Node, `python3`, un JDK 21 (`JAVA_HOME`) e l'SDK di Android (`ANDROID_HOME`). L'app è scritta in Kotlin:
il JDK serve solo sul PC, perché ci girano sopra il compilatore Kotlin e gli strumenti di Android.

    scripts/strumenti.sh           # trova o installa platform 36, build-tools 36 e Kotlin
    android/prove/prova.sh         # prove che non vogliono un telefono
    node scripts/android.mjs       # uscita/Posta-….apk

Su GitHub lo fa il flusso *Versione* quando si spinge un'etichetta `vX.Y.Z` uguale alla versione in `package.json`. Il primo passaggio compila
e non vede mai le chiavi; solo il secondo firma. A una copia del repo servono chiavi proprie, e le sue app cercano lì gli aggiornamenti:

- variabile `CHIAVE_PUBBLICA`: la chiave pubblica degli aggiornamenti (come si crea la coppia: in cima a `scripts/avviso.mjs`);
- ambiente `pubblicazione`, limitato alle etichette `v*`, con i segreti `CHIAVE_AGGIORNAMENTI` (quella privata, PEM), `ANDROID_P12` (l'archivio in
  base64) e `ANDROID_PASSWORD`.

Senza una chiave in `android/firma/`, compilando sul proprio PC se ne crea una: va conservata, senza gli aggiornamenti non si installano sopra.

## Licenza

AGPL-3.0. Fa parte di [Posta](https://github.com/andrea1999-wq/posta-api), derivata da [Ratatoskr](https://github.com/magnuspihl/Ratatoskr).
Un problema di sicurezza? [Segnalazione privata](https://github.com/andrea1999-wq/posta-api/security/advisories/new).
