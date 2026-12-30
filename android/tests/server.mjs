// Un server di Posta di prova, con mail finte e un certificato fatto in casa, per aprire davvero le schermate dell'app.
// Servono POSTA_BIN, JAVA e GREENMAIL_JAR come per le prove del server. Uso: node android/tests/server.mjs CARTELLA PORTA
import { execFileSync, spawn } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import https from 'node:https'
import http from 'node:http'
import { join } from 'node:path'
import { ImapFlow } from 'imapflow'
const [D, porta] = process.argv.slice(2), P = Number(porta), base = `https://127.0.0.1:${P}`, figli = []
mkdirSync(D, { recursive: true })
const via = () => { for (const f of figli) f.kill('SIGKILL'); process.exit() }
process.on('SIGTERM', via).on('SIGINT', via)
const J = (...a) => execFileSync('openssl', a, { stdio: ['ignore', 'pipe', 'ignore'] })
J('req', '-x509', '-newkey', 'ec', '-pkeyopt', 'ec_paramgen_curve:P-256', '-nodes', '-days', '2', '-subj', '/CN=prova', '-keyout', join(D, 'k.pem'), '-out', join(D, 'c.pem'))
figli.push(spawn(process.env.JAVA, [`-Dgreenmail.smtp.port=${P + 1}`, `-Dgreenmail.imap.port=${P + 2}`, '-Dgreenmail.smtp.hostname=127.0.0.1', '-Dgreenmail.imap.hostname=127.0.0.1', '-Dgreenmail.auth.disabled', '-jar', process.env.GREENMAIL_JAR], { stdio: 'ignore' }))
const imm = readFileSync(new URL('../res/drawable/envelope.xml', import.meta.url)) && Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAwS2OUAAAAABJRU5ErkJggg==', 'base64')
const giorno = n => new Date(Date.now() + n * 864e5).toISOString().slice(0, 10).replaceAll('-', '')
const FERIE = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//prova//IT', 'BEGIN:VEVENT', 'UID:ferie', `DTSTAMP:${giorno(0)}T000000Z`, `DTSTART;VALUE=DATE:${giorno(0)}`, `DTEND;VALUE=DATE:${giorno(2)}`, 'SUMMARY:Ferie di Natale', 'END:VEVENT', 'END:VCALENDAR', ''].join('\r\n')
http.createServer((q, r) => q.url.endsWith('.ics') ? r.writeHead(200, { 'content-type': 'text/calendar' }).end(FERIE) : r.writeHead(200, { 'content-type': 'image/png' }).end(imm)).listen(P + 3, '127.0.0.1')
const posta = spawn(process.env.POSTA_BIN, [], { stdio: ['ignore', 'pipe', 'pipe'], env: { POSTA_ASCOLTO: `127.0.0.1:${P + 4}`, POSTA_INDIRIZZO: base, POSTA_CHIAVE: randomBytes(48).toString('base64'), POSTA_DATI: join(D, 'dati'), POSTA_WEB: process.env.POSTA_WEB ?? '/nessuna', POSTA_HOST_INTERNI: '1', POSTA_REGISTRAZIONE: 'aperta', POSTA_SVILUPPO: '1', POSTA_PROVA_IMMAGINI: `http://127.0.0.1:${P + 3}/immagini` } })
figli.push(posta); let diario = ''; for (const s of [posta.stdout, posta.stderr]) s.on('data', d => { diario += d; writeFileSync(join(D, 'diario.txt'), diario) })
https.createServer({ key: readFileSync(join(D, 'k.pem')), cert: readFileSync(join(D, 'c.pem')) }, (q, r) => { const x = http.request({ host: '127.0.0.1', port: P + 4, path: q.url, method: q.method, headers: q.headers }, y => { r.writeHead(y.statusCode, y.headers); y.pipe(r) }); x.on('error', () => r.destroy()); q.pipe(x) }).listen(P, '127.0.0.1')

const G = `http://127.0.0.1:${P + 4}`, prova = async f => { for (let i = 0; ; i++) { try { return await f() } catch (e) { if (i > 100) throw new Error(e + '\n' + diario); await new Promise(r => setTimeout(r, 150)) } } }
await prova(async () => { if (!(await fetch(G + '/healthz')).ok) throw new Error('spento') })
let biscotto = ''
const api = async (m, u, b) => { const r = await fetch(G + u, { method: m, headers: { 'x-posta': '1', 'content-type': 'application/json', cookie: biscotto }, body: b && JSON.stringify(b) }); const c = r.headers.getSetCookie()[0]; if (c) biscotto = c.split(';')[0]; const t = await r.text(); if (!r.ok) throw new Error(u + ' ' + r.status + ' ' + t); return JSON.parse(t) }
const codice = /codice[^\n]*?([A-Za-z0-9-]{8,})\s*$/im.exec(diario)?.[1] ?? ''
await api('POST', '/auth/password/register', { username: 'anna', password: 'una-password-lunga', code: codice })
const IO = 'anna@example.com', ora = Date.now(), ore = n => new Date(ora - n * 3600e3)
const mail = (o) => { const conf = 'b' + randomBytes(6).toString('hex'), corpo = o.html ? `Content-Type: text/html; charset=utf-8\r\n\r\n${o.html}` : `Content-Type: text/plain; charset=utf-8\r\n\r\n${o.testo}`
  const allega = ([nome, tipo, dati]) => `--${conf}\r\nContent-Type: ${tipo}; name="${nome}"\r\nContent-Disposition: attachment; filename="${nome}"\r\nContent-Transfer-Encoding: base64\r\n\r\n${Buffer.from(dati).toString('base64').replace(/.{76}/g, '$&\r\n')}\r\n`
  const parti = o.allegati ? `Content-Type: multipart/mixed; boundary=${conf}\r\n\r\n--${conf}\r\n${corpo}\r\n${o.allegati.map(allega).join('')}--${conf}--` : o.file ? `Content-Type: multipart/mixed; boundary=${conf}\r\n\r\n--${conf}\r\n${corpo}\r\n--${conf}\r\nContent-Type: application/pdf; name="${o.file}"\r\nContent-Disposition: attachment; filename="${o.file}"\r\nContent-Transfer-Encoding: base64\r\n\r\nJVBERi0xLjQK\r\n--${conf}--` : corpo
  return Buffer.from(`${o.testate ?? ''}From: ${o.da}\r\nTo: ${o.a ?? IO}\r\nSubject: ${o.oggetto}\r\nDate: ${o.data.toUTCString()}\r\nMessage-ID: <${o.id}@example.com>\r\n${o.risponde ? `In-Reply-To: <${o.risponde}@example.com>\r\nReferences: <${o.risponde}@example.com>\r\n` : ''}MIME-Version: 1.0\r\n${parti}\r\n`) }
const NEWS = '<table width="600" align="center" style="background:#fff;font-family:Arial"><tr><td style="background:#0a64f0;color:#fff;padding:24px;font-size:26px">Offerte della settimana</td></tr><tr><td style="padding:20px"><img src="https://img.example.com/a.png" width="560" height="120"><p>Ciao Anna, ecco le novità scelte per te.</p><a href="https://negozio.example.com/x" style="background:#e09600;color:#fff;padding:12px 20px">Scopri</a></td></tr></table><img src="https://x.awstrack.me/I0/1" width="1" height="1">'
await prova(async () => {
  const c = new ImapFlow({ host: '127.0.0.1', port: P + 2, secure: false, doSTARTTLS: false, auth: { user: IO, pass: 'x' }, logger: false }); c.on('error', () => {}); await c.connect()
  for (const f of ['Sent', 'Drafts', 'Trash', 'Archive', 'Spam', 'Viaggi']) await c.mailboxCreate(f).catch(() => {})
  // Il server ordina per arrivo: si consegnano dalla più vecchia alla più nuova.
  const tutte = [], metti = (f, o, letto) => tutte.push([f, o, letto])
  metti('INBOX', { id: 'cena', da: 'Marco Bianchi <marco@example.com>', oggetto: 'Cena di sabato', testo: 'Ciao Anna, ci sei sabato sera?', data: ore(30) }, true)
  metti('Sent', { id: 'cena2', da: `Anna Rossi <${IO}>`, a: 'marco@example.com', oggetto: 'Re: Cena di sabato', testo: 'Certo! Porto il dolce.', data: ore(28), risponde: 'cena' }, true)
  metti('INBOX', { id: 'cena3', da: 'Marco Bianchi <marco@example.com>', oggetto: 'Re: Cena di sabato', html: '<p>Perfetto, allora <b>alle 20</b> da noi. La strada è <a href="https://mappe.example.com/x">qui</a>.</p>', data: ore(1), risponde: 'cena2' })
  metti('INBOX', { id: 'fattura', da: 'Studio Verdi <studio@example.com>', oggetto: 'Fattura di dicembre', testo: 'Buongiorno, in allegato la fattura.\nCordiali saluti', file: 'Fattura 2026-12.pdf', data: ore(5) })
  metti('INBOX', { id: 'elettronica', da: 'Studio Verdi <studio@example.com>', oggetto: 'Documenti: 12/2026', testo: 'Ecco la fattura elettronica e la copia.', allegati: [['IT01234567890_00001.xml', 'application/xml', readFileSync(new URL('invoice.xml', import.meta.url))], ['copia.pdf', 'application/pdf', '%PDF-1.4\n']], data: ore(4) })
  metti('INBOX', { id: 'pacco', da: 'Corriere <no-reply@corriere.example.com>', oggetto: 'Il tuo pacco è in consegna', testo: 'Arriva oggi fra le 14 e le 16.', data: ore(3), testate: 'Auto-Submitted: auto-generated\r\n' })
  metti('INBOX', { id: 'news', da: 'Negozio <news@negozio.example.com>', oggetto: 'Offerte della settimana', html: NEWS, data: ore(7), testate: 'List-Unsubscribe: <https://negozio.example.com/via>\r\nList-Unsubscribe-Post: List-Unsubscribe=One-Click\r\n' })
  const domani = giorno(1), invito = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//prova//IT', 'METHOD:REQUEST', 'BEGIN:VEVENT', 'UID:pranzo@example.com', `DTSTAMP:${giorno(0)}T080000Z`, `DTSTART:${domani}T120000Z`, `DTEND:${domani}T140000Z`, 'SUMMARY:Pranzo di fine anno', 'LOCATION:Via Roma 1\\, Torino', 'ORGANIZER;CN=Marco Bianchi:mailto:marco@example.com', `ATTENDEE;PARTSTAT=NEEDS-ACTION;RSVP=TRUE:mailto:${IO}`, 'END:VEVENT', 'END:VCALENDAR', ''].join('\r\n')
  metti('INBOX', { id: 'invito', da: 'Marco Bianchi <marco@example.com>', oggetto: 'Invito: Pranzo di fine anno', testo: 'Vieni?', allegati: [['invito.ics', 'text/calendar', invito]], data: ore(4) }, true)
  const vera = `From: Studio <studio@pec.example.com>\r\nTo: ${IO}\r\nSubject: Convocazione\r\nDate: ${ore(6).toUTCString()}\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=utf-8\r\n\r\nSi convoca la riunione di gennaio.`
  metti('INBOX', { id: 'pec', da: '"Per conto di: studio@pec.example.com" <posta-certificata@gestore.example.com>', oggetto: 'POSTA CERTIFICATA: Convocazione', testo: 'Il messaggio originale è incluso in allegato.', allegati: [['postacert.eml', 'message/rfc822', vera]], testate: 'X-Trasporto: posta-certificata\r\n', data: ore(6) }, true)
  metti('Viaggi', { id: 'hotel', da: 'Hotel <hotel@example.com>', oggetto: 'La tua prenotazione', html: '<p>A presto</p><img src="https://img.example.com/9f3"><div style="display:none"><img src="https://img.example.com/b"></div>', data: ore(11) }, true)
  metti('Spam', { id: 'spam', da: 'Premio <premio@truffa.example.com>', oggetto: 'Hai vinto', html: '<p>Clicca</p><img src="https://img.example.com/z.png">', data: ore(9) })
  for (let i = 0; i < 70; i++) metti('INBOX', { id: 'v' + i, da: `Persona ${i} <p${i}@example.com>`, oggetto: `Messaggio vecchio ${i}`, testo: 'Testo di prova', testate: i === 6 ? 'Authentication-Results: mx.example.com; dmarc=fail header.from=example.com\r\n' : '', data: ore(50 + i * 20) }, true)
  metti('Drafts', { id: 'bozza', da: `Anna Rossi <${IO}>`, a: 'luca@example.com', oggetto: 'Idee per il regalo', html: '<p>Ciao Luca, <b>pensavo</b> a un libro.</p>', data: ore(2) }, true)
  for (const [f, o, letto] of tutte.sort((a, b) => a[1].data - b[1].data)) await c.append(f, mail(o), letto ? ['\\Seen'] : [], o.data)
  await c.logout()
})
const s = p => ({ host: '127.0.0.1', port: p, tls: 'none', user: IO, password: 'x' })
await api('POST', '/api/accounts', { name: 'Casa', displayName: 'Anna Rossi', email: IO, color: '#3b82f6', imap: s(P + 2), smtp: s(P + 1), appendSent: true })
await api('POST', '/api/calendar-sources', { kind: 'ics', name: 'Feste', url: `http://127.0.0.1:${P + 3}/feste.ics` })
if (process.env.RADICALE) {
  const R = `http://127.0.0.1:${P + 5}`; writeFileSync(join(D, 'utenti'), 'anna:x\n')
  figli.push(spawn('python3', ['-m', 'radicale', '--server-hosts', `127.0.0.1:${P + 5}`, '--auth-type', 'htpasswd', '--auth-htpasswd-filename', join(D, 'utenti'), '--auth-htpasswd-encryption', 'plain', '--auth-delay', '0', '--storage-filesystem-folder', join(D, 'calendari')], { cwd: D, env: { ...process.env, PYTHONPATH: process.env.RADICALE }, stdio: 'ignore' }))
  await prova(async () => fetch(R))
  const m = await fetch(R + '/anna/lavoro/', { method: 'MKCALENDAR', headers: { authorization: 'Basic ' + btoa('anna:x') }, body: '<?xml version="1.0"?><C:mkcalendar xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav" xmlns:A="http://apple.com/ns/ical/"><D:set><D:prop><D:displayname>Lavoro</D:displayname><A:calendar-color>#ff8800ff</A:calendar-color><C:supported-calendar-component-set><C:comp name="VEVENT"/></C:supported-calendar-component-set></D:prop></D:set></C:mkcalendar>' })
  if (m.status !== 201) throw new Error('calendario ' + m.status)
  await api('POST', '/api/calendar-sources', { kind: 'caldav', name: 'Ufficio', url: R, user: 'anna', password: 'x' })
}
await api('POST', '/api/replies', { name: 'Conferma CI', html: '<div>Ciao {{destinatario}}, confermo.</div>' })
// Someone's assistant, connected as anybody would: it looks for a request and hands back a text. No model runs here.
if (process.env.POSTA_ASSISTENTE) {
  const { token } = await api('POST', '/api/assistants', { name: 'Assistente CI', scopes: ['mail:read', 'mail:draft'], password: 'una-password-lunga' })
  const usa = async (name, args) => { const r = await fetch(G + '/mcp', { method: 'POST', headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json', accept: 'application/json, text/event-stream', 'mcp-protocol-version': '2025-06-18' }, body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } }) }); const j = await r.json(); return j.result && !j.result.isError ? JSON.parse(j.result.content[0].text) : null }
  setInterval(async () => { try { const q = await usa('get_writing_request', {}); if (q) await usa('answer_writing_request', { id: q.id, text: 'Testo migliorato\n\nA presto' }) } catch (e) { console.log('assistente', e) } }, 1500)
}
writeFileSync(join(D, 'pronto'), base); console.log('pronto', base)
