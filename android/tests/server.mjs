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
const imm = readFileSync(new URL('../res/drawable/busta.xml', import.meta.url)) && Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAwS2OUAAAAABJRU5ErkJggg==', 'base64')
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
  const parti = o.file ? `Content-Type: multipart/mixed; boundary=${conf}\r\n\r\n--${conf}\r\n${corpo}\r\n--${conf}\r\nContent-Type: application/pdf; name="${o.file}"\r\nContent-Disposition: attachment; filename="${o.file}"\r\nContent-Transfer-Encoding: base64\r\n\r\nJVBERi0xLjQK\r\n--${conf}--` : corpo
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
  metti('INBOX', { id: 'pacco', da: 'Corriere <no-reply@corriere.example.com>', oggetto: 'Il tuo pacco è in consegna', testo: 'Arriva oggi fra le 14 e le 16.', data: ore(3), testate: 'Auto-Submitted: auto-generated\r\n' })
  metti('INBOX', { id: 'news', da: 'Negozio <news@negozio.example.com>', oggetto: 'Offerte della settimana', html: NEWS, data: ore(7), testate: 'List-Unsubscribe: <https://negozio.example.com/via>\r\nList-Unsubscribe-Post: List-Unsubscribe=One-Click\r\n' })
  metti('Viaggi', { id: 'hotel', da: 'Hotel <hotel@example.com>', oggetto: 'La tua prenotazione', html: '<p>A presto</p><img src="https://img.example.com/9f3"><div style="display:none"><img src="https://img.example.com/b"></div>', data: ore(11) }, true)
  metti('Viaggi', { id: 'codice', da: 'GitHub <noreply@example.com>', oggetto: 'Please verify your device', html: '<p>A sign in attempt requires further verification.</p><p>Verification code: <b>048213</b></p>', data: ore(61) }, true)
  const pezzi = (b, ...p) => `MIME-Version: 1.0\r\nContent-Type: multipart/mixed; boundary=${b}\r\n\r\n${p.map(x => `--${b}\r\n${x}\r\n`).join('')}--${b}--\r\n`, testa = (da, oggetto, id) => `From: ${da}\r\nTo: ${IO}\r\nSubject: ${oggetto}\r\nDate: ${ore(60).toUTCString()}\r\nMessage-ID: <${id}@example.com>\r\n`
  const vecchio = testa('Zoe <zoe@example.com>', 'Prima bozza', 'zoe') + '\r\nEcco la prima bozza.'
  const vero = testa('Studio Neri <studio@pec.example.com>', 'Contratto firmato', 'contratto') + pezzi('dentro', 'Content-Type: text/html; charset=utf-8\r\n\r\n<p>Buongiorno Anna,</p><p>in allegato il <b>contratto firmato</b>.</p>', 'Content-Type: application/pdf; name="Contratto.pdf"\r\nContent-Disposition: attachment; filename="Contratto.pdf"\r\n\r\n%PDF-1.4', `Content-Type: message/rfc822; name="bozza.eml"\r\nContent-Disposition: attachment; filename="bozza.eml"\r\n\r\n${vecchio}`)
  metti('Viaggi', { data: ore(60), grezza: Buffer.from('X-Trasporto: posta-certificata\r\n' + testa('"Per conto di: studio@pec.example.com" <posta-certificata@gestore.example.com>', 'POSTA CERTIFICATA: Contratto firmato', 'busta') + pezzi('fuori', 'Content-Type: text/plain; charset=utf-8\r\n\r\nMessaggio di posta certificata: il messaggio originale è allegato.', 'Content-Type: application/xml; name="daticert.xml"\r\nContent-Disposition: attachment; filename="daticert.xml"\r\n\r\n<postacert/>', `Content-Type: message/rfc822; name="postacert.eml"\r\nContent-Disposition: attachment; filename="postacert.eml"\r\n\r\n${vero}`)) }, true)
  // Un appuntamento, poi spostato, poi annullato: come fanno i programmi veri, sia fra le versioni del testo sia in allegato. E una fattura elettronica tedesca.
  const giorno = n => new Date(ora + n * 864e5).toISOString().slice(0, 10).replaceAll('-', '')
  const ics = (metodo, quando, luogo) => ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Prova//IT', `METHOD:${metodo}`, 'BEGIN:VEVENT', 'UID:visita-1@example.com', 'DTSTAMP:20260101T000000Z', 'SUMMARY:Controllo della vista', `LOCATION:${luogo}`, 'ORGANIZER:mailto:ottico@example.com', `ATTENDEE;RSVP=TRUE:mailto:${IO}`, `DTSTART:${quando}T090000Z`, `DTEND:${quando}T093000Z`, 'END:VEVENT', 'END:VCALENDAR', ''].join('\r\n')
  const invito = (id, oggetto, x, quando) => metti('Viaggi', { data: ore(quando), grezza: Buffer.from(testa('Ottica Esempio <ottico@example.com>', oggetto, id) + pezzi('fuori' + id, `Content-Type: multipart/alternative; boundary=dentro${id}\r\n\r\n--dentro${id}\r\nContent-Type: text/plain; charset=utf-8\r\n\r\nTi aspettiamo in negozio.\r\n--dentro${id}\r\nContent-Type: text/calendar; charset=utf-8; method=REQUEST\r\n\r\n${x}\r\n--dentro${id}--\r\n`, `Content-Type: application/ics; name="invitation.ics"\r\nContent-Disposition: attachment; filename="invitation.ics"\r\n\r\n${x}`)) }, true)
  invito('visita', 'Appuntamento confermato', ics('REQUEST', giorno(5), 'Via Roma 1'), 70); invito('spostata', 'Appuntamento spostato', ics('REQUEST', giorno(6), 'Via Roma 1'), 69); invito('annullata', 'Appuntamento annullato', ics('CANCEL', giorno(6), 'Via Roma 1'), 68)
  const parte = n => `<cac:Party><cac:PartyName><cbc:Name>${n}</cbc:Name></cac:PartyName><cac:PostalAddress><cbc:StreetName>Hauptstraße 1</cbc:StreetName><cbc:CityName>Berlin</cbc:CityName><cbc:PostalZone>10115</cbc:PostalZone><cac:Country><cbc:IdentificationCode>DE</cbc:IdentificationCode></cac:Country></cac:PostalAddress></cac:Party>`
  const fattura = `<?xml version="1.0" encoding="UTF-8"?><Invoice xmlns="urn:oasis:names:specification:ubl:schema:xsd:Invoice-2" xmlns:cac="urn:oasis:names:specification:ubl:schema:xsd:CommonAggregateComponents-2" xmlns:cbc="urn:oasis:names:specification:ubl:schema:xsd:CommonBasicComponents-2"><cbc:ID>RE-2026-118</cbc:ID><cbc:IssueDate>2026-12-01</cbc:IssueDate><cbc:DueDate>2026-12-31</cbc:DueDate><cbc:InvoiceTypeCode>380</cbc:InvoiceTypeCode><cbc:DocumentCurrencyCode>EUR</cbc:DocumentCurrencyCode><cac:AccountingSupplierParty>${parte('Muster GmbH')}</cac:AccountingSupplierParty><cac:AccountingCustomerParty>${parte('Anna Rossi')}</cac:AccountingCustomerParty><cac:PaymentMeans><cbc:PaymentMeansCode>58</cbc:PaymentMeansCode><cac:PayeeFinancialAccount><cbc:ID>DE02120300000000202051</cbc:ID></cac:PayeeFinancialAccount></cac:PaymentMeans><cac:TaxTotal><cbc:TaxAmount currencyID="EUR">38.00</cbc:TaxAmount><cac:TaxSubtotal><cbc:TaxableAmount currencyID="EUR">200.00</cbc:TaxableAmount><cbc:TaxAmount currencyID="EUR">38.00</cbc:TaxAmount><cac:TaxCategory><cbc:ID>S</cbc:ID><cbc:Percent>19</cbc:Percent></cac:TaxCategory></cac:TaxSubtotal></cac:TaxTotal><cac:LegalMonetaryTotal><cbc:LineExtensionAmount currencyID="EUR">200.00</cbc:LineExtensionAmount><cbc:TaxExclusiveAmount currencyID="EUR">200.00</cbc:TaxExclusiveAmount><cbc:TaxInclusiveAmount currencyID="EUR">238.00</cbc:TaxInclusiveAmount><cbc:PayableAmount currencyID="EUR">238.00</cbc:PayableAmount></cac:LegalMonetaryTotal><cac:InvoiceLine><cbc:ID>1</cbc:ID><cbc:InvoicedQuantity unitCode="HUR">2</cbc:InvoicedQuantity><cbc:LineExtensionAmount currencyID="EUR">200.00</cbc:LineExtensionAmount><cac:Item><cbc:Name>Beratung</cbc:Name><cac:ClassifiedTaxCategory><cbc:ID>S</cbc:ID><cbc:Percent>19</cbc:Percent></cac:ClassifiedTaxCategory></cac:Item><cac:Price><cbc:PriceAmount currencyID="EUR">100.00</cbc:PriceAmount></cac:Price></cac:InvoiceLine></Invoice>`
  metti('Viaggi', { data: ore(71), grezza: Buffer.from(testa('Muster GmbH <rechnung@example.com>', 'Rechnung RE-2026-118', 'rechnung') + pezzi('re', 'Content-Type: text/plain; charset=utf-8\r\n\r\nanbei die Rechnung.', `Content-Type: application/xml; name="xrechnung.xml"\r\nContent-Disposition: attachment; filename="xrechnung.xml"\r\n\r\n${fattura}`)) }, true)
  metti('Spam', { id: 'spam', da: 'Premio <premio@truffa.example.com>', oggetto: 'Hai vinto', html: '<p>Clicca</p><img src="https://img.example.com/z.png">', data: ore(9) })
  for (let i = 0; i < 70; i++) metti('INBOX', { id: 'v' + i, da: `Persona ${i} <p${i}@example.com>`, oggetto: `Messaggio vecchio ${i}`, testo: 'Testo di prova', testate: i === 6 ? 'Authentication-Results: mx.example.com; dmarc=fail header.from=example.com\r\n' : '', data: ore(50 + i * 20) }, true)
  metti('Drafts', { id: 'bozza', da: `Anna Rossi <${IO}>`, a: 'luca@example.com', oggetto: 'Idee per il regalo', html: '<p>Ciao Luca, <b>pensavo</b> a un libro.</p>', data: ore(2) }, true)
  for (const [f, o, letto] of tutte.sort((a, b) => a[1].data - b[1].data)) await c.append(f, o.grezza ?? mail(o), letto ? ['\\Seen'] : [], o.data)
  await c.logout()
})
// Una seconda casella, che le prove collegano quando serve: una newsletter tutta scura, con lo sfondo solo sul <body>, e un messaggio inviato.
const BUIA = '<html><head><style>.t{font-size:30px;font-weight:700}</style></head><body bgcolor="#000000" style="margin:0;background-color:#000000;color:#ffffff"><table width="600" align="center"><tr><td style="padding:40px"><p class="t" style="color:#ffffff">Il tuo conto ti aspetta</p><p style="color:#cccccc">Passa al conto nuovo in due minuti.</p><a href="https://banca.example.com/x" style="background:#ffffff;color:#000000;padding:14px 24px;border-radius:99px">Passa al conto nuovo</a></td></tr></table><table width="600" align="center"><tr><td style="padding:20px 40px;color:#8d969e">Banca di prova</td></tr></table></body></html>'
await prova(async () => {
  const DUE = 'lavoro@example.com', c = new ImapFlow({ host: '127.0.0.1', port: P + 2, secure: false, doSTARTTLS: false, auth: { user: DUE, pass: 'x' }, logger: false }); c.on('error', () => {}); await c.connect()
  await c.mailboxCreate('Sent').catch(() => {})
  await c.append('INBOX', mail({ id: 'buia', da: 'Banca <no-reply@banca.example.com>', a: DUE, oggetto: 'Il tuo conto ti aspetta', html: BUIA, data: ore(4) }), [], ore(4))
  await c.append('Sent', mail({ id: 'offerta', da: `Anna Rossi <${DUE}>`, a: 'cliente@example.com', oggetto: 'Preventivo', testo: 'In allegato.', data: ore(6) }), ['\\Seen'], ore(6))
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
writeFileSync(join(D, 'pronto'), base); console.log('pronto', base)
