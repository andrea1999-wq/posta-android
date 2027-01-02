# Server and data

**English** · [Italiano](#server-e-dati) · [the whole app](../../../../../../README.md)

Talking to the server, and what the phone keeps.

| File | What it does |
|---|---|
| `Way.kt` | the way to the server: straight, through a proxy or through a private network |
| `Tunnel.kt` | starts and listens to `posta-tunnel`, the private networks inside Posta |
| `Net.kt` | the connection, and the certificates accepted |
| `Api.kt` | the requests to the server |
| `Models.kt` | messages, folders, mailboxes and conversations |
| `Preferences.kt` | the preferences kept on the server |
| `Store.kt` | what the app remembers, never messages |
| `Vault.kt` | a folder of encrypted files, with a limit of its own |
| `Stash.kt` | messages and lists already opened, encrypted on the phone |

---

# Server e dati

[English](#server-and-data) · **Italiano** · [tutta l’app](../../../../../../README.md)

Il dialogo con il server, e ciò che il telefono conserva.

| File | Che cosa fa |
|---|---|
| `Way.kt` | la strada per il server: diretta, con un proxy o con una rete privata |
| `Tunnel.kt` | accende e ascolta `posta-tunnel`, le reti private dentro Posta |
| `Net.kt` | il collegamento, e i certificati accettati |
| `Api.kt` | le richieste al server |
| `Models.kt` | messaggi, cartelle, caselle e conversazioni |
| `Preferences.kt` | le preferenze che stanno sul server |
| `Store.kt` | ciò che l’app ricorda, mai i messaggi |
| `Vault.kt` | una cartella di file cifrati, con un suo limite |
| `Stash.kt` | messaggi ed elenchi già aperti, cifrati sul telefono |
