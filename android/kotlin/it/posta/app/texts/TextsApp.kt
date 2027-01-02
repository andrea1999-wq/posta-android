package it.posta.app

/**
 * The app itself: signing in, updates, the connection, notices, the main screen. Italian, English, German: see
 * Texts.kt.
 */
internal val TEXTS_APP =
    listOf(
        // SignIn.kt
        listOf("Cambia server", "Change server", "Server wechseln"),
        listOf("Crea il tuo accesso.", "Create your login.", "Erstell deinen Zugang."),
        listOf("La tua posta, sul tuo server.", "Your mail, on your server.", "Deine E-Mails, auf deinem Server."),
        listOf("Nome utente", "Username", "Benutzername"),
        listOf("Ripeti la password", "Repeat the password", "Passwort wiederholen"),
        listOf("Codice di avvio", "Setup code", "Startcode"),
        listOf(
            "Codice di verifica o di recupero",
            "Verification or recovery code",
            "Bestätigungs- oder Wiederherstellungscode",
        ),
        listOf("Almeno {0} caratteri.", "At least {0} characters.", "Mindestens {0} Zeichen."),
        listOf(
            "È scritto nel registro del server: così solo chi lo gestisce può creare il primo utente.",
            "It’s written in the server log: that way only whoever runs the server can create the first user.",
            "Er steht im Protokoll des Servers: So kann nur, wer ihn betreibt, den ersten Benutzer anlegen.",
        ),
        listOf(
            "Le due password non coincidono",
            "The two passwords don’t match",
            "Die beiden Passwörter stimmen nicht überein",
        ),
        listOf(
            "Il server non ha confermato l'accesso. Riprova.",
            "The server didn’t confirm the sign-in. Try again.",
            "Der Server hat die Anmeldung nicht bestätigt. Versuch es noch einmal.",
        ),
        listOf("Crea utente", "Create user", "Benutzer erstellen"),
        listOf("Entra", "Sign in", "Anmelden"),
        listOf(
            "Entra con impronta, volto o PIN",
            "Sign in with fingerprint, face or PIN",
            "Mit Fingerabdruck, Gesicht oder PIN anmelden",
        ),
        listOf("Ho già un utente", "I already have a user", "Ich habe schon einen Benutzer"),
        listOf("Crea un utente", "Create a user", "Benutzer anlegen"),
        // Update.kt
        listOf("Aggiornamenti", "Updates", "Updates"),
        listOf("Aggiornamento di Posta", "Posta update", "Posta-Update"),
        listOf(
            "La versione {0} è pronta: tocca per installarla.",
            "Version {0} is ready: tap to install it.",
            "Version {0} ist bereit: Tippe, um sie zu installieren.",
        ),
        listOf(
            "Questa versione non si aggiorna da sola.",
            "This version doesn’t update itself.",
            "Diese Version aktualisiert sich nicht von selbst.",
        ),
        listOf("Sto già cercando.", "Already checking.", "Ich suche schon."),
        listOf(
            "Non riesco a cercare aggiornamenti: controlla il collegamento a Internet.",
            "Can’t check for updates: check your internet connection.",
            "Die Suche nach Updates klappt nicht: Prüfe deine Internetverbindung.",
        ),
        listOf(
            "Hai già la versione più recente.",
            "You already have the latest version.",
            "Du hast schon die neueste Version.",
        ),
        listOf("Installo la versione {0}…", "Installing version {0}…", "Installiere Version {0}…"),
        listOf(
            "GitHub non accetta il token: è scaduto o sbagliato.",
            "GitHub doesn’t accept the token: it has expired or is wrong.",
            "GitHub nimmt das Token nicht an: Es ist abgelaufen oder falsch.",
        ),
        listOf(
            "Non trovo aggiornamenti in {0}. Se la repo è privata serve un token: tieni premuto “Cerca aggiornamenti”.",
            "No updates found in {0}. If the repo is private it needs a token: hold “Check for updates”.",
            "Keine Updates in {0} gefunden. Ist das Repo privat, braucht es ein Token: Halte „Nach Updates suchen“ gedrückt.",
        ),
        listOf("Da dove si aggiorna", "Where updates come from", "Woher Updates kommen"),
        listOf("Repo su GitHub", "GitHub repo", "GitHub-Repo"),
        listOf("Token di GitHub", "GitHub token", "GitHub-Token"),
        listOf("Solo se la repo è privata", "Only if the repo is private", "Nur wenn das Repo privat ist"),
        listOf(
            "Creane uno che legge soltanto quella repo (Contents: Read-only). Resta su questo telefono e va solo a GitHub.",
            "Create one that can only read that repo (Contents: Read-only). It stays on this phone and is sent only to GitHub.",
            "Erstelle eins, das nur dieses Repo lesen darf (Contents: Read-only). Es bleibt auf diesem Telefon und geht nur an GitHub.",
        ),
        listOf(
            "Da qualunque parte arrivino, si installano solo versioni firmate con la chiave di questa app.",
            "Wherever they come from, only versions signed with this app’s key are installed.",
            "Woher sie auch kommen: Installiert werden nur Versionen, die mit dem Schlüssel dieser App signiert sind.",
        ),
        listOf(
            "Questo non sembra un token di GitHub.",
            "This doesn’t look like a GitHub token.",
            "Das sieht nicht nach einem GitHub-Token aus.",
        ),
        listOf(
            "È uscita la versione {0}. Vuoi scaricarla e installarla adesso? L'app si chiude per aggiornarsi, poi la riapri.",
            "Version {0} is out. Download and install it now? The app closes to update, then you open it again.",
            "Version {0} ist da. Jetzt herunterladen und installieren? Die App schließt sich dafür, danach öffnest du sie wieder.",
        ),
        listOf("È uscita la versione {0}.", "Version {0} is out.", "Version {0} ist da."),
        listOf("Scarica e installa", "Download and install", "Laden und installieren"),
        listOf("Scarico la versione {0}…", "Downloading version {0}…", "Lade Version {0}…"),
        listOf("Non ora", "Not now", "Nicht jetzt"),
        listOf("Salvato", "Saved", "Gespeichert"),
        listOf(
            "Funziona: l'ultima versione è la {0}.",
            "It works: the latest version is {0}.",
            "Es klappt: Die neueste Version ist {0}.",
        ),
        listOf(
            "Non trovo aggiornamenti qui. Se la repo è privata serve il token.",
            "No updates found here. If the repo is private it needs the token.",
            "Hier sind keine Updates. Ist das Repo privat, braucht es das Token.",
        ),
        listOf(
            "Non trovo aggiornamenti qui: controlla la repo e che il token possa leggerla.",
            "No updates found here: check the repo and that the token can read it.",
            "Hier sind keine Updates: Prüfe das Repo und ob das Token es lesen darf.",
        ),
        listOf(
            "Gli aggiornamenti di questa repo non sono firmati con la chiave di questa app.",
            "This repo’s updates aren’t signed with this app’s key.",
            "Die Updates dieses Repos sind nicht mit dem Schlüssel dieser App signiert.",
        ),
        listOf("Questa non è una repo di GitHub.", "This isn’t a GitHub repo.", "Das ist kein GitHub-Repo."),
        // Api.kt
        listOf(
            "Il certificato del server non è quello confermato: collegamento bloccato",
            "The server’s certificate isn’t the one you confirmed: connection blocked",
            "Das Zertifikat des Servers ist nicht das bestätigte: Verbindung blockiert",
        ),
        listOf(
            "Il server ci sta mettendo troppo. Riprova.",
            "The server is taking too long. Try again.",
            "Der Server braucht zu lange. Versuch es noch einmal.",
        ),
        listOf("Il server non risponde", "The server isn’t responding", "Der Server antwortet nicht"),
        listOf(
            "Controlla la rete e, se serve, che la VPN sia accesa.",
            "Check your network and, if you need it, that the VPN is on.",
            "Prüfe das Netz und, falls nötig, ob das VPN eingeschaltet ist.",
        ),
        listOf(
            "Qualcosa non ha funzionato. Riprova.",
            "Something went wrong. Try again.",
            "Etwas hat nicht geklappt. Versuch es noch einmal.",
        ),
        // Notices.kt
        listOf("Nuova posta", "New mail", "Neue E-Mail"),
        listOf("Posta nuova", "New mail", "Neue E-Mails"),
        listOf("Avvisi attivi", "Notifications on", "Benachrichtigungen aktiv"),
        listOf("Impostazioni", "Settings", "Einstellungen"),
        listOf("Collegamento al server", "Connection to the server", "Verbindung zum Server"),
        listOf(
            "Tiene attivi gli avvisi. Si può nascondere: gli avvisi arrivano lo stesso.",
            "Keeps notifications working. You can hide it: notifications still arrive.",
            "Hält die Benachrichtigungen aktiv. Kann ausgeblendet werden: Benachrichtigungen kommen trotzdem an.",
        ),
        listOf("Mi collego…", "Connecting…", "Verbinde…"),
        // FromTheSite.kt
        listOf("Ricollega con {0}", "Reconnect with {0}", "Erneut mit {0} verbinden"),
        listOf("Continua con {0}", "Continue with {0}", "Weiter mit {0}"),
        listOf(
            "Si apre il sito di Microsoft: Posta non vede la tua password. Con una casella di lavoro può servire il via libera di chi gestisce l’azienda.",
            "This opens Microsoft’s website: Posta never sees your password. With a work mailbox you may need your administrator’s approval.",
            "Es öffnet sich die Website von Microsoft: Posta sieht dein Passwort nicht. Bei einem Firmenpostfach muss vielleicht die Administration zustimmen.",
        ),
        listOf(
            "Ti aspetto: finisci l'accesso nella pagina di {0}.",
            "Waiting for you: finish signing in on {0}’s page.",
            "Ich warte: Schließ die Anmeldung auf der Seite von {0} ab.",
        ),
        listOf("Ricomincia", "Start over", "Neu beginnen"),
        listOf("Accesso non riuscito.", "Sign-in failed.", "Anmeldung fehlgeschlagen."),
        listOf(
            "Si apre in una finestra privata: l’account non resta nel browser.",
            "It opens in a private window: the account doesn’t stay in the browser.",
            "Es öffnet sich ein privates Fenster: Das Konto bleibt nicht im Browser.",
        ),
        listOf("Usa il browser normale", "Use the normal browser", "Normalen Browser verwenden"),
        listOf(
            "Qui non si può aprire una finestra privata: ho usato il browser normale, e l’account può restare collegato lì.",
            "A private window can’t be opened here: the normal browser was used, and the account may stay signed in there.",
            "Hier lässt sich kein privates Fenster öffnen: Es wurde der normale Browser verwendet, und das Konto bleibt dort vielleicht angemeldet.",
        ),
        // Sheet.kt
        listOf("Chiudi", "Close", "Schließen"),
        // MainActivity.kt
        listOf(
            "Hai un messaggio lasciato a metà",
            "You have an unfinished message",
            "Du hast eine angefangene Nachricht",
        ),
        listOf("Riprendi", "Resume", "Fortsetzen"),
        listOf("Cartelle", "Folders", "Ordner"),
        listOf("Scrivi", "Compose", "Schreiben"),
        listOf("Cerca in questa cartella", "Search this folder", "In diesem Ordner suchen"),
        listOf("Da leggere", "Unread", "Ungelesen"),
        listOf("Segna tutto come letto", "Mark everything as read", "Alles als gelesen markieren"),
        listOf("Aggiorna", "Refresh", "Aktualisieren"),
        listOf("{0} scelto", "{0} selected", "{0} ausgewählt"),
        listOf("{0} scelti", "{0} selected", "{0} ausgewählt"),
        listOf("Segna letti", "Mark as read", "Als gelesen markieren"),
        listOf("Annulla la scelta", "Clear selection", "Auswahl aufheben"),
        listOf("Non c'era niente da leggere", "There was nothing to read", "Es gab nichts Ungelesenes"),
        listOf("Un messaggio segnato letto", "One message marked as read", "Eine Nachricht als gelesen markiert"),
        listOf("{0} messaggi segnati letti", "{0} messages marked as read", "{0} Nachrichten als gelesen markiert"),
        listOf("Posta in uscita", "Outbox", "Postausgang"),
        listOf("Posta in arrivo", "Inbox", "Posteingang"),
        listOf("{0} da leggere", "{0} unread", "{0} ungelesen"),
        listOf("Cerca in tutte le caselle", "Search all mailboxes", "In allen Postfächern suchen"),
        listOf("Attiva", "Turn on", "Aktivieren"),
        listOf("Collega la prima casella", "Connect your first mailbox", "Verbinde dein erstes Postfach"),
        listOf(
            "Aggiungi una casella di posta per cominciare.",
            "Add a mailbox to get started.",
            "Füge ein Postfach hinzu, um loszulegen.",
        ),
        listOf("Già letti", "Already read", "Schon gelesen"),
        listOf("Nessun messaggio trovato.", "No messages found.", "Keine Nachrichten gefunden."),
        listOf(
            "Le date sono invertite: il primo giorno viene dopo l’ultimo.",
            "The dates are the wrong way round: the first day comes after the last.",
            "Die Daten sind vertauscht: Der erste Tag liegt nach dem letzten.",
        ),
        listOf("Scambia le date", "Swap the dates", "Daten tauschen"),
        listOf("Hai letto tutto.", "You’re all caught up.", "Alles gelesen."),
        listOf("Qui non c’è niente.", "Nothing here.", "Hier ist nichts."),
        listOf("Segna tutti letti", "Mark all as read", "Alle als gelesen markieren"),
        listOf("Archivia tutti", "Archive all", "Alle archivieren"),
        listOf("Mostra altri {0}", "Show {0} more", "{0} weitere anzeigen"),
        // Net.kt
        listOf(
            "A questo indirizzo risponde qualcosa che non è Posta.",
            "Something other than Posta answers at this address.",
            "Unter dieser Adresse antwortet etwas, das nicht Posta ist.",
        ),
        listOf(
            "Il server non accetta il collegamento cifrato.",
            "The server doesn’t accept the encrypted connection.",
            "Der Server nimmt die verschlüsselte Verbindung nicht an.",
        ),
        listOf(
            "Il certificato è cambiato rispetto a quello che hai confermato. Riprova da capo e confronta l'impronta.",
            "The certificate is different from the one you confirmed. Start again and compare the fingerprint.",
            "Das Zertifikat ist nicht mehr das, das du bestätigt hast. Fang noch einmal an und vergleiche den Fingerabdruck.",
        ),
        listOf(
            "Il certificato del server non è leggibile.",
            "The server’s certificate can’t be read.",
            "Das Zertifikat des Servers ist nicht lesbar.",
        ),
        listOf(
            "Il server non risponde. Controlla l'indirizzo e, se serve, che la VPN sia accesa.",
            "The server isn’t responding. Check the address and, if you need it, that the VPN is on.",
            "Der Server antwortet nicht. Prüfe die Adresse und, falls nötig, ob das VPN eingeschaltet ist.",
        ),
        // Screen.kt
        listOf("Apri Posta", "Open Posta", "Posta öffnen"),
        listOf("Inviati", "Sent", "Gesendet"),
        listOf("Bozze", "Drafts", "Entwürfe"),
        listOf("Archivio", "Archive", "Archiv"),
        listOf("Spam", "Spam", "Spam"),
        listOf("Cestino", "Trash", "Papierkorb"),
        listOf("Tutti i messaggi", "All messages", "Alle Nachrichten"),
        listOf("Con la stella", "Starred", "Mit Stern"),
        listOf("Posticipati", "Snoozed", "Zurückgestellt"),
        listOf("Posta è bloccata", "Posta is locked", "Posta ist gesperrt"),
        listOf("Sblocca", "Unlock", "Entsperren"),
        listOf(
            "Nessuna app per aprire questo collegamento",
            "No app can open this link",
            "Keine App kann diesen Link öffnen",
        ),
        listOf("Copiato", "Copied", "Kopiert"),
        // From the first versions
        listOf(
            "Server non raggiungibile, riprovo da sola",
            "Server unreachable, trying again on my own",
            "Server nicht erreichbar, ich versuche es weiter",
        ),
        listOf(
            "Apri Posta ed entra per ricevere gli avvisi",
            "Open Posta and sign in to get notifications",
            "Öffne Posta und melde dich an, um Benachrichtigungen zu erhalten",
        ),
        listOf("Collegata al tuo server", "Connected to your server", "Mit deinem Server verbunden"),
        // Invitation.kt, SettingsScreen.kt
        listOf("Ho un invito", "I have an invitation", "Ich habe eine Einladung"),
        listOf(
            "Incolla il collegamento che hai ricevuto da chi gestisce il server.",
            "Paste the link you received from whoever manages the server.",
            "Füge den Link ein, den du von der Person bekommen hast, die den Server verwaltet.",
        ),
        listOf("Collegamento", "Link", "Link"),
        listOf(
            "Questo non è un invito di Posta.",
            "This isn’t a Posta invitation.",
            "Das ist keine Einladung von Posta.",
        ),
        listOf(
            "Questo invito è per un altro server: tocca «Cambia server» e incollalo lì.",
            "This invitation is for another server: tap “Change server” and paste it there.",
            "Diese Einladung ist für einen anderen Server: Tippe auf „Server wechseln“ und füge sie dort ein.",
        ),
        listOf(
            "Ciao {0}, scegli una password nuova.",
            "Hi {0}, choose a new password.",
            "Hallo {0}, wähle ein neues Passwort.",
        ),
        listOf(
            "Sei stato invitato: scegli come entrare.",
            "You’ve been invited: choose how to sign in.",
            "Du wurdest eingeladen: Wähle, wie du dich anmeldest.",
        ),
        listOf(
            "Gli altri dispositivi, gli assistenti, le passkey e la verifica in due passaggi saranno scollegati.",
            "Other devices, assistants, passkeys and two-step verification will be disconnected.",
            "Andere Geräte, Assistenten, Passkeys und die Bestätigung in zwei Schritten werden getrennt.",
        ),
        listOf(
            "Apri il menu scorrendo verso destra",
            "Open the menu by swiping right",
            "Menü durch Wischen nach rechts öffnen",
        ),
        listOf(
            "Sull'elenco dei messaggi, da sinistra verso destra. Prende il posto dell'azione «Scorri a destra», solo su questo dispositivo.",
            "On the message list, from left to right. It takes the place of the “Swipe right” action, only on this device.",
            "In der Nachrichtenliste, von links nach rechts. Ersetzt die Aktion „Nach rechts wischen“, nur auf diesem Gerät.",
        ),
        listOf("Aggiorna da sola", "Update automatically", "Automatisch aktualisieren"),
        listOf(
            "Con il Wi-Fi, quando non stai usando Posta. La prima volta Android può chiedere conferma.",
            "On Wi-Fi, while you aren’t using Posta. The first time Android may ask you to confirm.",
            "Im WLAN, wenn du Posta gerade nicht benutzt. Beim ersten Mal fragt Android vielleicht nach.",
        ),
        listOf("Scegli un messaggio da leggere", "Choose a message to read", "Wähle eine Nachricht zum Lesen"),
    )
