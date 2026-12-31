package it.posta.app

/** Mail without the server, certified mail, export and import. */
internal val TEXTS_COPIES =
    listOf(
        listOf("Password del file", "File password", "Passwort der Datei"),
        listOf("Ferma", "Stop", "Stoppen"),
        listOf("Collega prima una casella.", "Connect a mailbox first.", "Verbinde zuerst ein Postfach."),
        listOf("Esporta", "Export", "Exportieren"),
        listOf("Cartella", "Folder", "Ordner"),
        listOf("Tutte le cartelle", "All folders", "Alle Ordner"),
        listOf(
            "Proteggi il file con una password",
            "Protect the file with a password",
            "Datei mit einem Passwort schützen",
        ),
        listOf(
            "Scarica uno ZIP con un file MBOX per cartella: lo leggono Posta, Thunderbird, Apple Mail e molti altri. Nella casella non cambia niente.",
            "Downloads a ZIP with one MBOX file per folder: Posta, Thunderbird, Apple Mail and many others can read it. Nothing changes in the mailbox.",
            "Lädt ein ZIP mit einer MBOX-Datei pro Ordner herunter: Posta, Thunderbird, Apple Mail und viele andere können es lesen. Im Postfach ändert sich nichts.",
        ),
        listOf(
            "Senza la password non si apre, e se la perdi nessuno può recuperarla. Fuori da Posta serve un programma come 7-Zip: Windows da solo non ci riesce. I nomi delle cartelle restano leggibili.",
            "It can’t be opened without the password, and if you lose it nobody can recover it. Outside Posta you need a program such as 7-Zip: Windows can’t do it on its own. Folder names stay readable.",
            "Ohne das Passwort lässt sie sich nicht öffnen, und wenn du es verlierst, kann es niemand wiederherstellen. Außerhalb von Posta brauchst du ein Programm wie 7-Zip: Windows allein kann es nicht. Die Ordnernamen bleiben lesbar.",
        ),
        listOf(
            "Il file non è cifrato: chi lo ha può leggere tutto.",
            "The file isn’t encrypted: whoever has it can read everything.",
            "Die Datei ist nicht verschlüsselt: Wer sie hat, kann alles lesen.",
        ),
        listOf(
            "Tieni aperta Posta finché non è scaricato.",
            "Keep Posta open until it’s downloaded.",
            "Lass Posta offen, bis die Datei geladen ist.",
        ),
        listOf("Importa", "Import", "Importieren"),
        listOf("Nelle cartelle indicate dal file", "Into the folders named in the file", "In die Ordner aus der Datei"),
        listOf(
            "Carico {0}: {1}%. Tieni aperta Posta finché non è caricato.",
            "Uploading {0}: {1}%. Keep Posta open until it’s uploaded.",
            "{0} wird hochgeladen: {1} %. Lass Posta offen, bis es fertig ist.",
        ),
        listOf(
            "Password sbagliata. Riprova.",
            "Wrong password. Try again.",
            "Falsches Passwort. Versuch es noch einmal.",
        ),
        listOf(
            "{0} è protetto: scrivi la password del file.",
            "{0} is protected: type the file’s password.",
            "{0} ist geschützt: Gib das Passwort der Datei ein.",
        ),
        listOf("Scegli il file", "Choose the file", "Datei auswählen"),
        listOf(
            "Va bene uno ZIP, un MBOX o un EML, anche da Thunderbird o Google Takeout. Le cartelle che mancano vengono create e i messaggi che ci sono già non si ripetono. Una volta caricato il file, puoi chiudere Posta.",
            "A ZIP, MBOX or EML file will do, also from Thunderbird or Google Takeout. Missing folders are created and messages already there aren’t repeated. Once the file is uploaded, you can close Posta.",
            "ZIP-, MBOX- oder EML-Dateien gehen, auch aus Thunderbird oder Google Takeout. Fehlende Ordner werden angelegt und schon vorhandene Nachrichten nicht wiederholt. Ist die Datei hochgeladen, kannst du Posta schließen.",
        ),
        listOf(
            "Finché importa, il file resta sul server: si cancella appena ha finito.",
            "While importing, the file stays on the server: it’s deleted as soon as it’s done.",
            "Während des Imports bleibt die Datei auf dem Server: Sie wird gelöscht, sobald er fertig ist.",
        ),
        listOf("Salvato: {0}", "Saved: {0}", "Gespeichert: {0}"),
        listOf("Non riesco a leggere il file.", "I can’t read the file.", "Ich kann die Datei nicht lesen."),
        listOf(
            "Leggi la posta anche senza server",
            "Read your mail even without the server",
            "E-Mails auch ohne Server lesen",
        ),
        listOf(
            "Tiene su questo telefono, cifrati, gli ultimi 90 giorni di posta in arrivo e inviati, e ciò che apri nelle altre cartelle con i suoi allegati. Si aggiorna ogni ora. Si cancella quando esci.",
            "Keeps on this phone, encrypted, the last 90 days of your inbox and sent mail, and what you open in other folders with its attachments. It’s updated every hour. It’s deleted when you sign out.",
            "Behält auf diesem Handy, verschlüsselt, die letzten 90 Tage von Posteingang und Gesendetem und was du in anderen Ordnern öffnest, mit den Anhängen. Wird stündlich aktualisiert. Wird gelöscht, wenn du dich abmeldest.",
        ),
        listOf("Spazio massimo", "Most space", "Höchstens belegter Platz"),
        listOf("Scarica la copia solo con il Wi-Fi", "Download the copy only over Wi-Fi", "Kopie nur über WLAN laden"),
        listOf("Scarico i messaggi…", "Downloading messages…", "Nachrichten werden geladen…"),
        listOf("Aggiornata: {0}.", "Updated: {0}.", "Aktualisiert: {0}."),
        listOf("Occupa {0} su {1}.", "It takes {0} of {1}.", "Belegt {0} von {1}."),
        listOf(
            "Quando lo spazio finisce se ne vanno le mail più vecchie e gli allegati aperti da più tempo.",
            "When space runs out, the oldest mail and the attachments opened longest ago go first.",
            "Wenn der Platz ausgeht, werden zuerst die ältesten E-Mails und die am längsten nicht geöffneten Anhänge entfernt.",
        ),
        listOf(
            "Ad app chiusa si aggiorna se gli avvisi sono accesi.",
            "With the app closed it’s updated if notifications are on.",
            "Bei geschlossener App wird sie aktualisiert, wenn Benachrichtigungen an sind.",
        ),
        listOf(
            "Server non raggiungibile: vedi la copia di questo telefono, aggiornata {0}.",
            "Server unreachable: you’re seeing this phone’s copy, updated {0}.",
            "Server nicht erreichbar: Du siehst die Kopie dieses Handys, Stand {0}.",
        ),
        listOf(
            "Posta certificata (PEC): questo è il messaggio originale, dentro la busta del gestore.",
            "Certified mail (PEC): this is the original message, inside the provider’s envelope.",
            "Zertifizierte E-Mail (PEC): Das ist die Originalnachricht aus dem Umschlag des Anbieters.",
        ),
        listOf(
            "Busta di anomalia PEC: il messaggio non arriva da una casella certificata.",
            "PEC anomaly envelope: the message doesn’t come from a certified mailbox.",
            "PEC-Anomalie-Umschlag: Die Nachricht stammt nicht aus einem zertifizierten Postfach.",
        ),
        listOf(
            "Ricevuta PEC: il gestore ha accettato il messaggio.",
            "PEC receipt: the provider accepted the message.",
            "PEC-Quittung: Der Anbieter hat die Nachricht angenommen.",
        ),
        listOf(
            "Ricevuta PEC: il messaggio è stato consegnato.",
            "PEC receipt: the message was delivered.",
            "PEC-Quittung: Die Nachricht wurde zugestellt.",
        ),
        listOf(
            "Ricevuta PEC: il gestore del destinatario ha preso in carico il messaggio.",
            "PEC receipt: the recipient’s provider took charge of the message.",
            "PEC-Quittung: Der Anbieter des Empfängers hat die Nachricht übernommen.",
        ),
        listOf(
            "Ricevuta PEC: il gestore non ha accettato il messaggio.",
            "PEC receipt: the provider didn’t accept the message.",
            "PEC-Quittung: Der Anbieter hat die Nachricht nicht angenommen.",
        ),
        listOf(
            "Ricevuta PEC: il messaggio non risulta ancora consegnato.",
            "PEC receipt: the message hasn’t been delivered yet.",
            "PEC-Quittung: Die Nachricht ist noch nicht zugestellt.",
        ),
        listOf(
            "Ricevuta PEC: il messaggio è stato fermato per un virus.",
            "PEC receipt: the message was stopped because of a virus.",
            "PEC-Quittung: Die Nachricht wurde wegen eines Virus gestoppt.",
        ),
        listOf(
            "Ricevuta PEC: il messaggio non è stato consegnato.",
            "PEC receipt: the message wasn’t delivered.",
            "PEC-Quittung: Die Nachricht wurde nicht zugestellt.",
        ),
        listOf(
            "La firma del gestore non è verificata.",
            "The provider’s signature isn’t verified.",
            "Die Signatur des Anbieters wird nicht überprüft.",
        ),
        listOf("Crea un evento", "Create an event", "Termin erstellen"),
        listOf("Mostra la busta", "Show the envelope", "Umschlag anzeigen"),
        listOf("Nascondi la busta", "Hide the envelope", "Umschlag ausblenden"),
        listOf(
            "Questo telefono non lascia scegliere i file.",
            "This phone doesn’t let you choose files.",
            "Dieses Handy lässt keine Dateiauswahl zu.",
        ),
        listOf("Esportati: {0}", "Exported: {0}", "Exportiert: {0}"),
        listOf("Importati: {0}", "Imported: {0}", "Importiert: {0}"),
        listOf("già presenti: {0}", "already there: {0}", "schon vorhanden: {0}"),
        listOf("non riusciti: {0}", "not done: {0}", "nicht geschafft: {0}"),
        listOf("Non riuscito", "Failed", "Fehlgeschlagen"),
        listOf("Esportazione fermata.", "Export stopped.", "Export gestoppt."),
        listOf("Importazione fermata.", "Import stopped.", "Import gestoppt."),
    )
