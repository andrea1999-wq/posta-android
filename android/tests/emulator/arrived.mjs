// Whether the message sent from the emulator really arrived, once and only once. Use: node arrived.mjs IMAP-PORT
import { ImapFlow } from 'imapflow'
const port = Number(process.argv[2])
for (let i = 0; ; i++) {
  const c = new ImapFlow({ host: '127.0.0.1', port, secure: false, doSTARTTLS: false, auth: { user: 'studio@example.com', pass: 'x' }, logger: false })
  c.on('error', () => {}); await c.connect(); await c.mailboxOpen('INBOX')
  const l = (await c.fetchAll('1:*', { source: true }).catch(() => [])).map(m => m.source.toString()).filter(t => t.includes('Risposta CI')); await c.logout()
  if (l.length === 1) { console.log('arrivato una volta sola'); break }
  if (l.length > 1 || i > 30) throw new Error(`messaggi arrivati: ${l.length}`)
  await new Promise(r => setTimeout(r, 1000))
}
