// A test Posta server, with made-up mail and a home-made certificate, to really open the app's screens.
// It needs POSTA_BIN, JAVA and GREENMAIL_JAR as the server's tests do. Usage: node android/tests/server.mjs FOLDER PORT
import { execFileSync, spawn } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import https from 'node:https';
import http from 'node:http';
import { join } from 'node:path';
import { ImapFlow } from 'imapflow';
const [D, port] = process.argv.slice(2),
  P = Number(port),
  base = `https://127.0.0.1:${P}`,
  children = [];
mkdirSync(D, { recursive: true });
const remove = () => {
  for (const f of children) f.kill('SIGKILL');
  process.exit();
};
process.on('SIGTERM', remove).on('SIGINT', remove);
const J = (...a) => execFileSync('openssl', a, { stdio: ['ignore', 'pipe', 'ignore'] });
J(
  'req',
  '-x509',
  '-newkey',
  'ec',
  '-pkeyopt',
  'ec_paramgen_curve:P-256',
  '-nodes',
  '-days',
  '2',
  '-subj',
  '/CN=prova',
  '-keyout',
  join(D, 'k.pem'),
  '-out',
  join(D, 'c.pem'),
);
children.push(
  spawn(
    process.env.JAVA,
    [
      `-Dgreenmail.smtp.port=${P + 1}`,
      `-Dgreenmail.imap.port=${P + 2}`,
      '-Dgreenmail.smtp.hostname=127.0.0.1',
      '-Dgreenmail.imap.hostname=127.0.0.1',
      '-Dgreenmail.auth.disabled',
      '-jar',
      process.env.GREENMAIL_JAR,
    ],
    { stdio: 'ignore' },
  ),
);
const picture =
  readFileSync(new URL('../res/drawable/envelope.xml', import.meta.url)) &&
  Buffer.from(
    'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR4nGNgYGD4DwABBAEAwS2OUAAAAABJRU5ErkJggg==',
    'base64',
  );
const day = (n) => new Date(Date.now() + n * 864e5).toISOString().slice(0, 10).replaceAll('-', '');
const HOLIDAYS = [
  'BEGIN:VCALENDAR',
  'VERSION:2.0',
  'PRODID:-//prova//IT',
  'BEGIN:VEVENT',
  'UID:ferie',
  `DTSTAMP:${day(0)}T000000Z`,
  `DTSTART;VALUE=DATE:${day(0)}`,
  `DTEND;VALUE=DATE:${day(2)}`,
  'SUMMARY:Ferie di Natale',
  'END:VEVENT',
  'END:VCALENDAR',
  '',
].join('\r\n');
http
  .createServer((q, r) =>
    q.url.endsWith('.ics')
      ? r.writeHead(200, { 'content-type': 'text/calendar' }).end(HOLIDAYS)
      : r.writeHead(200, { 'content-type': 'image/png' }).end(picture),
  )
  .listen(P + 3, '127.0.0.1');
const mailServer = spawn(process.env.POSTA_BIN, [], {
  stdio: ['ignore', 'pipe', 'pipe'],
  env: {
    POSTA_LISTEN: `127.0.0.1:${P + 4}`,
    POSTA_ADDRESS: base,
    POSTA_KEY: randomBytes(48).toString('base64'),
    POSTA_DATA: join(D, 'dati'),
    POSTA_WEB: process.env.POSTA_WEB ?? '/nessuna',
    POSTA_INTERNAL_HOSTS: '1',
    POSTA_REGISTRATION: 'open',
    POSTA_DEVELOPMENT: '1',
    POSTA_TEST_IMAGES: `http://127.0.0.1:${P + 3}/immagini`,
  },
});
children.push(mailServer);
let journal = '';
for (const s of [mailServer.stdout, mailServer.stderr])
  s.on('data', (d) => {
    journal += d;
    writeFileSync(join(D, 'diario.txt'), journal);
  });
https
  .createServer({ key: readFileSync(join(D, 'k.pem')), cert: readFileSync(join(D, 'c.pem')) }, (q, r) => {
    const x = http.request(
      { host: '127.0.0.1', port: P + 4, path: q.url, method: q.method, headers: q.headers },
      (y) => {
        r.writeHead(y.statusCode, y.headers);
        y.pipe(r);
      },
    );
    x.on('error', () => r.destroy());
    q.pipe(x);
  })
  .listen(P, '127.0.0.1');

const G = `http://127.0.0.1:${P + 4}`,
  attempt = async (f) => {
    for (let i = 0; ; i++) {
      try {
        return await f();
      } catch (e) {
        if (i > 100) throw new Error(e + '\n' + journal);
        await new Promise((r) => setTimeout(r, 150));
      }
    }
  };
await attempt(async () => {
  if (!(await fetch(G + '/healthz')).ok) throw new Error('spento');
});
let cookie = '';
const api = async (m, u, b) => {
  const r = await fetch(G + u, {
    method: m,
    headers: { 'x-posta': '1', 'content-type': 'application/json', cookie: cookie },
    body: b && JSON.stringify(b),
  });
  const c = r.headers.getSetCookie()[0];
  if (c) cookie = c.split(';')[0];
  const t = await r.text();
  if (!r.ok) throw new Error(u + ' ' + r.status + ' ' + t);
  return JSON.parse(t);
};
const code = /codice[^\n]*?([A-Za-z0-9-]{8,})\s*$/im.exec(journal)?.[1] ?? '';
await api('POST', '/auth/password/register', { username: 'anna', password: 'una-password-lunga', code: code });
const ME = 'anna@example.com',
  now = Date.now(),
  hours = (n) => new Date(now - n * 3600e3);
const mail = (o) => {
  const conf = 'b' + randomBytes(6).toString('hex'),
    body = o.html
      ? `Content-Type: text/html; charset=utf-8\r\n\r\n${o.html}`
      : `Content-Type: text/plain; charset=utf-8\r\n\r\n${o.text}`;
  const attach = ([name, kind, data]) =>
    `--${conf}\r\nContent-Type: ${kind}; name="${name}"\r\nContent-Disposition: attachment; filename="${name}"\r\nContent-Transfer-Encoding: base64\r\n\r\n${Buffer.from(data).toString('base64').replace(/.{76}/g, '$&\r\n')}\r\n`;
  const parts = o.attachments
    ? `Content-Type: multipart/mixed; boundary=${conf}\r\n\r\n--${conf}\r\n${body}\r\n${o.attachments.map(attach).join('')}--${conf}--`
    : o.file
      ? `Content-Type: multipart/mixed; boundary=${conf}\r\n\r\n--${conf}\r\n${body}\r\n--${conf}\r\nContent-Type: application/pdf; name="${o.file}"\r\nContent-Disposition: attachment; filename="${o.file}"\r\nContent-Transfer-Encoding: base64\r\n\r\nJVBERi0xLjQK\r\n--${conf}--`
      : body;
  return Buffer.from(
    `${o.headers ?? ''}From: ${o.from}\r\nTo: ${o.to ?? ME}\r\nSubject: ${o.subject}\r\nDate: ${o.date.toUTCString()}\r\nMessage-ID: <${o.id}@example.com>\r\n${o.answers ? `In-Reply-To: <${o.answers}@example.com>\r\nReferences: <${o.answers}@example.com>\r\n` : ''}MIME-Version: 1.0\r\n${parts}\r\n`,
  );
};
const NEWS =
  '<table width="600" align="center" style="background:#fff;font-family:Arial"><tr><td style="background:#0a64f0;color:#fff;padding:24px;font-size:26px">Offerte della settimana</td></tr><tr><td style="padding:20px"><img src="https://img.example.com/a.png" width="560" height="120"><p>Ciao Anna, ecco le novità scelte per te.</p><a href="https://negozio.example.com/x" style="background:#e09600;color:#fff;padding:12px 20px">Scopri</a></td></tr></table><img src="https://x.awstrack.me/I0/1" width="1" height="1">';
await attempt(async () => {
  const c = new ImapFlow({
    host: '127.0.0.1',
    port: P + 2,
    secure: false,
    doSTARTTLS: false,
    auth: { user: ME, pass: 'x' },
    logger: false,
  });
  c.on('error', () => {});
  await c.connect();
  for (const f of ['Sent', 'Drafts', 'Trash', 'Archive', 'Spam', 'Viaggi']) await c.mailboxCreate(f).catch(() => {});
  // The server sorts by arrival: they are delivered from the oldest to the newest.
  const allOfThem = [],
    put = (f, o, seen) => allOfThem.push([f, o, seen]);
  put(
    'INBOX',
    {
      id: 'cena',
      from: 'Marco Bianchi <marco@example.com>',
      subject: 'Cena di sabato',
      text: 'Ciao Anna, ci sei sabato sera?',
      date: hours(30),
    },
    true,
  );
  put(
    'Sent',
    {
      id: 'cena2',
      from: `Anna Rossi <${ME}>`,
      to: 'marco@example.com',
      subject: 'Re: Cena di sabato',
      text: 'Certo! Porto il dolce.',
      date: hours(28),
      answers: 'cena',
    },
    true,
  );
  put('INBOX', {
    id: 'cena3',
    from: 'Marco Bianchi <marco@example.com>',
    subject: 'Re: Cena di sabato',
    html: '<p>Perfetto, allora <b>alle 20</b> da noi. La strada è <a href="https://mappe.example.com/x">qui</a>.</p>',
    date: hours(1),
    answers: 'cena2',
  });
  put('INBOX', {
    id: 'fattura',
    from: 'Studio Verdi <studio@example.com>',
    subject: 'Fattura di dicembre',
    text: 'Buongiorno, in allegato la fattura.\nCordiali saluti',
    file: 'Fattura 2026-12.pdf',
    date: hours(5),
  });
  put('INBOX', {
    id: 'elettronica',
    from: 'Studio Verdi <studio@example.com>',
    subject: 'Documenti: 12/2026',
    text: 'Ecco la fattura elettronica e la copia.',
    attachments: [
      ['IT01234567890_00001.xml', 'application/xml', readFileSync(new URL('invoice.xml', import.meta.url))],
      ['copia.pdf', 'application/pdf', '%PDF-1.4\n'],
    ],
    date: hours(4),
  });
  put('INBOX', {
    id: 'pacco',
    from: 'Corriere <no-reply@corriere.example.com>',
    subject: 'Il tuo pacco è in consegna',
    text: 'Arriva oggi fra le 14 e le 16.',
    date: hours(3),
    headers: 'Auto-Submitted: auto-generated\r\n',
  });
  put('INBOX', {
    id: 'news',
    from: 'Negozio <news@negozio.example.com>',
    subject: 'Offerte della settimana',
    html: NEWS,
    date: hours(7),
    headers:
      'List-Unsubscribe: <https://negozio.example.com/via>\r\nList-Unsubscribe-Post: List-Unsubscribe=One-Click\r\n',
  });
  const tomorrow = day(1),
    invite = [
      'BEGIN:VCALENDAR',
      'VERSION:2.0',
      'PRODID:-//prova//IT',
      'METHOD:REQUEST',
      'BEGIN:VEVENT',
      'UID:pranzo@example.com',
      `DTSTAMP:${day(0)}T080000Z`,
      `DTSTART:${tomorrow}T120000Z`,
      `DTEND:${tomorrow}T140000Z`,
      'SUMMARY:Pranzo di fine anno',
      'LOCATION:Via Roma 1\\, Torino',
      'ORGANIZER;CN=Marco Bianchi:mailto:marco@example.com',
      `ATTENDEE;PARTSTAT=NEEDS-ACTION;RSVP=TRUE:mailto:${ME}`,
      'END:VEVENT',
      'END:VCALENDAR',
      '',
    ].join('\r\n');
  put(
    'INBOX',
    {
      id: 'invito',
      from: 'Marco Bianchi <marco@example.com>',
      subject: 'Invito: Pranzo di fine anno',
      text: 'Vieni?',
      attachments: [['invito.ics', 'text/calendar', invite]],
      date: hours(4),
    },
    true,
  );
  const real = `From: Studio <studio@pec.example.com>\r\nTo: ${ME}\r\nSubject: Convocazione\r\nDate: ${hours(6).toUTCString()}\r\nMIME-Version: 1.0\r\nContent-Type: text/plain; charset=utf-8\r\n\r\nSi convoca la riunione di gennaio.`;
  put(
    'INBOX',
    {
      id: 'pec',
      from: '"Per conto di: studio@pec.example.com" <posta-certificata@gestore.example.com>',
      subject: 'POSTA CERTIFICATA: Convocazione',
      text: 'Il messaggio originale è incluso in allegato.',
      attachments: [['postacert.eml', 'message/rfc822', real]],
      headers: 'X-Trasporto: posta-certificata\r\n',
      date: hours(6),
    },
    true,
  );
  put(
    'Viaggi',
    {
      id: 'hotel',
      from: 'Hotel <hotel@example.com>',
      subject: 'La tua prenotazione',
      html: '<p>A presto</p><img src="https://img.example.com/9f3"><div style="display:none"><img src="https://img.example.com/b"></div>',
      date: hours(11),
    },
    true,
  );
  put('Spam', {
    id: 'spam',
    from: 'Premio <premio@truffa.example.com>',
    subject: 'Hai vinto',
    html: '<p>Clicca</p><img src="https://img.example.com/z.png">',
    date: hours(9),
  });
  for (let i = 0; i < 70; i++)
    put(
      'INBOX',
      {
        id: 'v' + i,
        from: `Persona ${i} <p${i}@example.com>`,
        subject: `Messaggio vecchio ${i}`,
        text: i === 7 ? undefined : 'Testo di prova',
        // A link that isn't what it says: the check warns.
        html:
          i === 7 ? '<p><a href="https://altrove.example.net/x">https://www.negozio.example.com</a></p>' : undefined,
        headers: i === 6 ? 'Authentication-Results: mx.example.com; dmarc=fail header.from=example.com\r\n' : '',
        date: hours(50 + i * 20),
      },
      true,
    );
  put(
    'Drafts',
    {
      id: 'bozza',
      from: `Anna Rossi <${ME}>`,
      to: 'luca@example.com',
      subject: 'Idee per il regalo',
      html: '<p>Ciao Luca, <b>pensavo</b> a un libro.</p>',
      date: hours(2),
    },
    true,
  );
  for (const [f, o, seen] of allOfThem.sort((a, b) => a[1].date - b[1].date))
    await c.append(f, mail(o), seen ? ['\\Seen'] : [], o.date);
  await c.logout();
});
const s = (p) => ({ host: '127.0.0.1', port: p, tls: 'none', user: ME, password: 'x' });
await api('POST', '/api/accounts', {
  name: 'Casa',
  displayName: 'Anna Rossi',
  email: ME,
  color: '#3b82f6',
  imap: s(P + 2),
  smtp: s(P + 1),
  appendSent: true,
});
await api('POST', '/api/calendar-sources', { kind: 'ics', name: 'Feste', url: `http://127.0.0.1:${P + 3}/feste.ics` });
if (process.env.RADICALE) {
  const R = `http://127.0.0.1:${P + 5}`;
  writeFileSync(join(D, 'utenti'), 'anna:x\n');
  children.push(
    spawn(
      'python3',
      [
        '-m',
        'radicale',
        '--server-hosts',
        `127.0.0.1:${P + 5}`,
        '--auth-type',
        'htpasswd',
        '--auth-htpasswd-filename',
        join(D, 'utenti'),
        '--auth-htpasswd-encryption',
        'plain',
        '--auth-delay',
        '0',
        '--storage-filesystem-folder',
        join(D, 'calendari'),
      ],
      { cwd: D, env: { ...process.env, PYTHONPATH: process.env.RADICALE }, stdio: 'ignore' },
    ),
  );
  await attempt(async () => fetch(R));
  const m = await fetch(R + '/anna/lavoro/', {
    method: 'MKCALENDAR',
    headers: { authorization: 'Basic ' + btoa('anna:x') },
    body: '<?xml version="1.0"?><C:mkcalendar xmlns:D="DAV:" xmlns:C="urn:ietf:params:xml:ns:caldav" xmlns:A="http://apple.com/ns/ical/"><D:set><D:prop><D:displayname>Lavoro</D:displayname><A:calendar-color>#ff8800ff</A:calendar-color><C:supported-calendar-component-set><C:comp name="VEVENT"/></C:supported-calendar-component-set></D:prop></D:set></C:mkcalendar>',
  });
  if (m.status !== 201) throw new Error('calendario ' + m.status);
  await api('POST', '/api/calendar-sources', { kind: 'caldav', name: 'Ufficio', url: R, user: 'anna', password: 'x' });
}
await api('POST', '/api/replies', { name: 'Conferma CI', html: '<div>Ciao {{destinatario}}, confermo.</div>' });
// Someone's assistant, connected as anybody would: it looks for a request and hands back a text. No model runs here.
if (process.env.POSTA_ASSISTANT) {
  const { token } = await api('POST', '/api/assistants', {
    name: 'Assistente CI',
    scopes: ['mail:read', 'mail:draft'],
    password: 'una-password-lunga',
  });
  const useOf = async (name, args) => {
    const r = await fetch(G + '/mcp', {
      method: 'POST',
      headers: {
        authorization: `Bearer ${token}`,
        'content-type': 'application/json',
        accept: 'application/json, text/event-stream',
        'mcp-protocol-version': '2025-06-18',
      },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method: 'tools/call', params: { name, arguments: args } }),
    });
    const j = await r.json();
    return j.result && !j.result.isError ? JSON.parse(j.result.content[0].text) : null;
  };
  setInterval(async () => {
    try {
      const q = await useOf('get_writing_request', {});
      if (q) await useOf('answer_writing_request', { id: q.id, text: 'Testo migliorato\n\nA presto' });
    } catch (e) {
      console.log('assistente', e);
    }
  }, 1500);
}
writeFileSync(join(D, 'pronto'), base);
console.log('pronto', base);
