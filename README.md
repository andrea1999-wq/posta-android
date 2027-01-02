<div align="center">

<img src="docs/icon.svg" width="96" alt="">

# Posta for Android

**Personal email on your own server, in a native Android app.**

[![Latest release](https://img.shields.io/github/v/release/andrea1999-wq/posta-android?label=release&color=0a64f0)](https://github.com/andrea1999-wq/posta-android/releases/latest)
[![Build](https://github.com/andrea1999-wq/posta-android/actions/workflows/release.yml/badge.svg)](https://github.com/andrea1999-wq/posta-android/actions/workflows/release.yml)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-native-7f52ff)
![English, German, Italian](https://img.shields.io/badge/languages-EN%20%C2%B7%20DE%20%C2%B7%20IT-2e7d32)
[![AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-lightgrey)](LICENSE)

**English** · [Italiano](#posta-per-android)

<img src="docs/inbox.png" width="200" alt="The inbox divided into people, notifications and newsletters"> <img src="docs/menu.png" width="200" alt="The menu with all mailboxes"> <img src="docs/search.png" width="200" alt="Search with filters and latest searches"> <img src="docs/dark.png" width="200" alt="The dark look">

<sub>The mail in the pictures is invented.</sub>

</div>

## Install

You need a Posta server: the app does nothing without one ([how to install it](https://github.com/andrea1999-wq/posta-webui#installation)).

1. **[Download the APK](https://github.com/andrea1999-wq/posta-android/releases/latest)** and allow your browser to install apps.
2. Open it and type the address of your server.

| The family | |
|---|---|
| [posta-webui](https://github.com/andrea1999-wq/posta-webui) | server and interface, with the installation guide |
| [posta-windows](https://github.com/andrea1999-wq/posta-windows) | the app for Windows and Linux · [download](https://github.com/andrea1999-wq/posta-windows/releases/latest) |
| **posta-android** | the app for Android (this one) · [download](https://github.com/andrea1999-wq/posta-android/releases/latest) |
| [posta-ios](https://github.com/andrea1999-wq/posta-ios) | the version for iPhone and iPad: from Safari to the Home Screen · [how to install it](https://github.com/andrea1999-wq/posta-ios#install) |

## What it does

| | |
|---|---|
| 📥 **All mailboxes together** | inbox, sent and starred, with conversations, gestures and a side menu |
| 🔎 **Search** | filters, contacts and the latest searches, the same on every device |
| ✈️ **Without the server** | the messages of the last 90 days, and the attachments you opened, are on the phone, encrypted |
| ✍️ **Writing** | undo and "Send now", scheduled send, signatures, suggested addresses |
| 📎 **Opens everything here** | PDFs, `.eml` and certified mail, electronic invoices, appointments |
| 📅 **Calendar and subscriptions** | events to read and edit; newsletters to leave with one tap |
| 🛡️ **Safe** | virus and fraud check, blocked tracking pixels, fingerprint or face lock |
| 👥 **Shared server** | invite others with a link; everyone has their own mail |
| 🎨 **Yours** | nine themes, size of the text and of the whole interface |

- **Private**: no address, account or key inside the app. Notifications come straight from your server, with no Google in between.
- **Private networks**: WireGuard, OpenVPN, ZeroTier or a proxy inside the app, for a server closed to the internet. Nothing else to install, it isn't Android's VPN and only Posta goes through it.
- **Careful**: a self-made certificate is accepted only after you compare its fingerprint.
- **Up to date**: it updates itself. From Android 12 it installs new versions by itself, on Wi-Fi and while you are not using it (the first time Android may ask you to confirm; it can be turned off). On older versions it asks first. Only what is signed with this project's key is installed. Holding "Check for updates" in the settings lets you choose another repo, private ones included.
- **Simple**: entirely in Kotlin, without other libraries and without Gradle. Only the private networks are a program apart, [`posta-tunnel`](https://github.com/andrea1999-wq/posta-windows/tree/main/tunnel), shared with the app for PC.

## Building your own

On Linux, with Node, `python3`, a JDK 21 (`JAVA_HOME`) and the Android SDK (`ANDROID_HOME`). The app is written in Kotlin:
the JDK is only needed on the PC, because the Kotlin compiler and the Android tools run on it.

    scripts/strumenti.sh           # finds or installs platform 36, build-tools 36 and Kotlin
    android/tests/test.sh         # tests that don't need a phone
    node scripts/android.mjs       # uscita/Posta-….apk; it wants posta-tunnel in uscita/tunnel/<abi>/

On GitHub the workflow *Versione* does the same when you push a `vX.Y.Z` tag equal to the version in `package.json`. The first job compiles
and never sees a key; only the second one signs. A fork needs its own keys, and its apps look for updates in the fork:

- variable `CHIAVE_PUBBLICA`: the public update key (how to create the pair: top of `scripts/avviso.mjs`);
- environment `pubblicazione`, limited to `v*` tags, with the secrets `CHIAVE_AGGIORNAMENTI` (the private one, PEM), `ANDROID_P12` (keystore in base64)
  and `ANDROID_PASSWORD`.

Without a key in `android/firma/`, building on your own PC creates one: keep it safe, without it updates can't be installed over the old version. Names and comments in the code are in English.

## How the code is laid out

A folder for each component, each with its own README, and no file over 800 lines.

| Folder | What is inside |
|---|---|
| [`app/`](android/kotlin/it/posta/app/app/README.md) | What opens first, and what every screen has in common. |
| [`texts/`](android/kotlin/it/posta/app/texts/README.md) | Every sentence in Italian, English and German. The Italian one is the key used in the code. |
| [`appearance/`](android/kotlin/it/posta/app/appearance/README.md) | Colours, pieces of the screen and movements used everywhere. |
| [`core/`](android/kotlin/it/posta/app/core/README.md) | Talking to the server, and what the phone keeps. |
| [`signin/`](android/kotlin/it/posta/app/signin/README.md) | Getting into Posta, and into the app. |
| [`mailboxes/`](android/kotlin/it/posta/app/mailboxes/README.md) | The connected mailboxes. |
| [`list/`](android/kotlin/it/posta/app/list/README.md) | The rows of the messages, searching, and what is done to them. |
| [`reading/`](android/kotlin/it/posta/app/reading/README.md) | An open conversation. |
| [`writing/`](android/kotlin/it/posta/app/writing/README.md) | From the empty message to the one that has left. |
| [`answers/`](android/kotlin/it/posta/app/answers/README.md) | Ready-made replies, the automatic one while away, and the messages nobody has answered yet. |
| [`signatures/`](android/kotlin/it/posta/app/signatures/README.md) | Signatures with pictures, colours and icons, for every mailbox or just one. |
| [`sorting/`](android/kotlin/it/posta/app/sorting/README.md) | Putting the mail in order. |
| [`calendar/`](android/kotlin/it/posta/app/calendar/README.md) | The calendar and the ones connected. |
| [`notices/`](android/kotlin/it/posta/app/notices/README.md) | Saying that mail has arrived, without Google’s services. |
| [`offline/`](android/kotlin/it/posta/app/offline/README.md) | A copy of the last days’ mail on the phone, encrypted, for when the server can’t be reached. |
| [`transfer/`](android/kotlin/it/posta/app/transfer/README.md) | The mail of a mailbox and the settings in a file, and back. |
| [`settings/`](android/kotlin/it/posta/app/settings/README.md) | The same sections as the web page and the PC app. |
| [`updates/`](android/kotlin/it/posta/app/updates/README.md) | New versions, from the GitHub releases. |

## License

AGPL-3.0. Part of [Posta](https://github.com/andrea1999-wq/posta-webui), derived from [Ratatoskr](https://github.com/magnuspihl/Ratatoskr).
The search filters, the recent searches, part of the fraud check, the adjustable interface size and the update notice on Android come from the work of [vinciraia99](https://github.com/vinciraia99), who maintains [a version of their own](https://github.com/vinciraia99/posta-webui).
Found a security problem? [Report it privately](https://github.com/andrea1999-wq/posta-webui/security/advisories/new).

---

<div align="center">

<img src="docs/icon.svg" width="96" alt="">

# Posta per Android

**La posta personale sul proprio server, in un’app Android nativa.**

[![Latest release](https://img.shields.io/github/v/release/andrea1999-wq/posta-android?label=release&color=0a64f0)](https://github.com/andrea1999-wq/posta-android/releases/latest)
[![Build](https://github.com/andrea1999-wq/posta-android/actions/workflows/release.yml/badge.svg)](https://github.com/andrea1999-wq/posta-android/actions/workflows/release.yml)
![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-native-7f52ff)
![English, German, Italian](https://img.shields.io/badge/languages-EN%20%C2%B7%20DE%20%C2%B7%20IT-2e7d32)
[![AGPL-3.0](https://img.shields.io/badge/license-AGPL--3.0-lightgrey)](LICENSE)

[English](#posta-for-android) · **Italiano**

<img src="docs/inbox.png" width="200" alt="La posta in arrivo divisa in persone, notifiche e newsletter"> <img src="docs/menu.png" width="200" alt="Il menu con tutte le caselle"> <img src="docs/search.png" width="200" alt="La ricerca con filtri e ultime ricerche"> <img src="docs/dark.png" width="200" alt="L’aspetto scuro">

<sub>La posta nelle immagini è inventata.</sub>

</div>

## Installazione

Serve un server di Posta: senza, l'app non fa nulla ([come si installa](https://github.com/andrea1999-wq/posta-webui#installazione)).

1. **[Scarica l'APK](https://github.com/andrea1999-wq/posta-android/releases/latest)** e permetti al browser di installare app.
2. Aprila e scrivi l'indirizzo del tuo server.

| La famiglia | |
|---|---|
| [posta-webui](https://github.com/andrea1999-wq/posta-webui) | server e interfaccia, con la guida all’installazione |
| [posta-windows](https://github.com/andrea1999-wq/posta-windows) | l’app per Windows e Linux · [scarica](https://github.com/andrea1999-wq/posta-windows/releases/latest) |
| **posta-android** | l’app per Android (questo) · [scarica](https://github.com/andrea1999-wq/posta-android/releases/latest) |
| [posta-ios](https://github.com/andrea1999-wq/posta-ios) | la versione per iPhone e iPad: da Safari alla schermata Home · [come si installa](https://github.com/andrea1999-wq/posta-ios#installazione) |

## Che cosa fa

| | |
|---|---|
| 📥 **Tutte le caselle insieme** | in arrivo, inviati e contrassegnate, con conversazioni, gesti e menu laterale |
| 🔎 **Ricerca** | filtri, contatti e ultime ricerche, uguali su ogni dispositivo |
| ✈️ **Senza server** | i messaggi degli ultimi 90 giorni, e gli allegati già aperti, sono sul telefono, cifrati |
| ✍️ **Scrivere** | annulla e «Invia ora», invio programmato, firme, indirizzi suggeriti |
| 📎 **Apre tutto da sé** | PDF, `.eml` e PEC, fatture elettroniche, appuntamenti |
| 📅 **Calendario e iscrizioni** | eventi da leggere e modificare; newsletter da lasciare con un tocco |
| 🛡️ **Sicura** | controllo di virus e truffe, pixel di tracciamento bloccati, blocco con impronta o volto |
| 👥 **Server condiviso** | si invitano gli altri con un collegamento; ognuno ha la sua posta |
| 🎨 **Come piace a te** | nove temi, dimensione del testo e di tutta l'interfaccia |

- **Privata**: dentro non ci sono indirizzi, account né chiavi. Gli avvisi arrivano direttamente dal server, senza Google in mezzo.
- **Reti private**: WireGuard, OpenVPN, ZeroTier o un proxy dentro l'app, per un server chiuso a internet. Non c'è altro da installare, non è la VPN di Android e ci passa solo Posta.
- **Attenta**: un certificato fatto in casa si accetta solo dopo averne confrontato l'impronta.
- **Aggiornata**: si aggiorna da sola. Da Android 12 installa da sola le versioni nuove, con il Wi-Fi e mentre non la usi (la prima volta Android può chiedere conferma; si può spegnere). Sulle versioni precedenti chiede prima. Si installa solo ciò che è firmato con la chiave di questo progetto. Tenendo premuto "Cerca aggiornamenti" nelle impostazioni si sceglie un'altra repo, anche privata.
- **Semplice**: tutta in Kotlin, senza altre librerie e senza Gradle. Solo le reti private sono un programma a parte, [`posta-tunnel`](https://github.com/andrea1999-wq/posta-windows/tree/main/tunnel), in comune con l'app per PC.

## Compilarla da sé

Su Linux, con Node, `python3`, un JDK 21 (`JAVA_HOME`) e l'SDK di Android (`ANDROID_HOME`). L'app è scritta in Kotlin:
il JDK serve solo sul PC, perché ci girano sopra il compilatore Kotlin e gli strumenti di Android.

    scripts/strumenti.sh           # trova o installa platform 36, build-tools 36 e Kotlin
    android/tests/test.sh         # prove che non vogliono un telefono
    node scripts/android.mjs       # uscita/Posta-….apk; vuole posta-tunnel in uscita/tunnel/<abi>/

Su GitHub lo fa il flusso *Versione* quando si spinge un'etichetta `vX.Y.Z` uguale alla versione in `package.json`. Il primo passaggio compila
e non vede mai le chiavi; solo il secondo firma. A una copia del repo servono chiavi proprie, e le sue app cercano lì gli aggiornamenti:

- variabile `CHIAVE_PUBBLICA`: la chiave pubblica degli aggiornamenti (come si crea la coppia: in cima a `scripts/avviso.mjs`);
- ambiente `pubblicazione`, limitato alle etichette `v*`, con i segreti `CHIAVE_AGGIORNAMENTI` (quella privata, PEM), `ANDROID_P12` (l'archivio in
  base64) e `ANDROID_PASSWORD`.

Senza una chiave in `android/firma/`, compilando sul proprio PC se ne crea una: va conservata, senza gli aggiornamenti non si installano sopra.

## Com'è fatto il codice

Una cartella per componente, ognuna con il suo README, e nessun file oltre 800 righe.

| Cartella | Che cosa c’è dentro |
|---|---|
| [`app/`](android/kotlin/it/posta/app/app/README.md) | Quella che si apre per prima, e ciò che tutte le schermate hanno in comune. |
| [`texts/`](android/kotlin/it/posta/app/texts/README.md) | Ogni frase in italiano, inglese e tedesco. Quella italiana è la chiave usata nel codice. |
| [`appearance/`](android/kotlin/it/posta/app/appearance/README.md) | Colori, pezzi di schermata e movimenti usati ovunque. |
| [`core/`](android/kotlin/it/posta/app/core/README.md) | Il dialogo con il server, e ciò che il telefono conserva. |
| [`signin/`](android/kotlin/it/posta/app/signin/README.md) | Entrare in Posta, e nell’app. |
| [`mailboxes/`](android/kotlin/it/posta/app/mailboxes/README.md) | Le caselle collegate. |
| [`list/`](android/kotlin/it/posta/app/list/README.md) | Le righe dei messaggi, la ricerca e ciò che se ne fa. |
| [`reading/`](android/kotlin/it/posta/app/reading/README.md) | Una conversazione aperta. |
| [`writing/`](android/kotlin/it/posta/app/writing/README.md) | Dal messaggio vuoto a quello partito. |
| [`answers/`](android/kotlin/it/posta/app/answers/README.md) | Risposte pronte, quella automatica quando si è via, e i messaggi a cui nessuno ha ancora risposto. |
| [`signatures/`](android/kotlin/it/posta/app/signatures/README.md) | Firme con foto, colori e icone, per tutte le caselle o per una. |
| [`sorting/`](android/kotlin/it/posta/app/sorting/README.md) | Mettere in ordine la posta. |
| [`calendar/`](android/kotlin/it/posta/app/calendar/README.md) | Il calendario e quelli collegati. |
| [`notices/`](android/kotlin/it/posta/app/notices/README.md) | Dire che è arrivata posta, senza i servizi di Google. |
| [`offline/`](android/kotlin/it/posta/app/offline/README.md) | Una copia della posta degli ultimi giorni sul telefono, cifrata, per quando il server non si raggiunge. |
| [`transfer/`](android/kotlin/it/posta/app/transfer/README.md) | La posta di una casella e le impostazioni in un file, e viceversa. |
| [`settings/`](android/kotlin/it/posta/app/settings/README.md) | Le stesse sezioni della pagina web e dell’app per PC. |
| [`updates/`](android/kotlin/it/posta/app/updates/README.md) | Le versioni nuove, dalle release di GitHub. |

## Licenza

AGPL-3.0. Fa parte di [Posta](https://github.com/andrea1999-wq/posta-webui), derivata da [Ratatoskr](https://github.com/magnuspihl/Ratatoskr).
I filtri e le ultime ricerche, parte del controllo antitruffa, la dimensione dell’interfaccia e l’avviso di aggiornamento su Android vengono dal lavoro di [vinciraia99](https://github.com/vinciraia99), che mantiene [una propria versione](https://github.com/vinciraia99/posta-webui).
Un problema di sicurezza? [Segnalazione privata](https://github.com/andrea1999-wq/posta-webui/security/advisories/new).
