// A proxy as on a private network, to try the app on a real Android: it asks for a name and a password, and only it knows where
// "posta.rete-privata" is. Use: node proxy.mjs HTTP-PORT SOCKS-PORT SERVER-PORT
import net from 'node:net'
const [http, socks, server] = process.argv.slice(2).map(Number), NAME = `posta.rete-privata:${server}`, seen = new Set()
const join = (c, kind, target) => {
  if (target !== NAME) return c.destroy()
  if (!seen.has(kind)) { seen.add(kind); console.log(`passa da ${kind}: ${target}`) }
  const s = net.connect(server, '127.0.0.1'); s.on('error', () => c.destroy()); c.on('error', () => s.destroy()); c.pipe(s).pipe(c)
}
const listen = (port, talk) => net.createServer(c => {
  c.on('error', () => {}); let b = Buffer.alloc(0), step = talk
  const more = d => { b = Buffer.concat([b, d]); let r; while (step && (r = step(c, b))) { b = b.subarray(r[0]); step = r[1] } if (!step) { c.off('data', more); c.pause(); if (b.length) c.unshift(b) } }
  c.on('data', more)
}).listen(port, '127.0.0.1')
const RIGHT = 'basic ' + Buffer.from('anna:segreta').toString('base64').toLowerCase()
listen(http, function head(c, b) {
  const n = b.indexOf('\r\n\r\n'); if (n < 0) return
  const l = b.subarray(0, n).toString()
  if (!l.toLowerCase().includes('proxy-authorization: ' + RIGHT)) { c.write('HTTP/1.1 407 No\r\nProxy-Authenticate: Basic realm="p"\r\nContent-Length: 0\r\n\r\n'); return [n + 4, head] }
  c.write('HTTP/1.1 200 Ok\r\n\r\n'); setImmediate(() => join(c, 'HTTP', l.split(' ')[1])); return [n + 4, null]
})
const target = (c, b) => {
  if (b.length < 5 || b.length < 7 + b[4]) return
  c.write(Buffer.from([5, 0, 0, 1, 0, 0, 0, 0, 0, 0])); const n = 5 + b[4]
  const to = b[3] === 3 ? `${b.subarray(5, n)}:${b.readUInt16BE(n)}` : 'un indirizzo, non il nome'
  setImmediate(() => join(c, 'SOCKS5', to)); return [n + 2, null]
}
const word = (c, b) => {
  if (b.length < 2 || b.length < 3 + b[1] || b.length < 3 + b[1] + b[2 + b[1]]) return
  const u = b.subarray(2, 2 + b[1]), n = 3 + b[1], p = b.subarray(n, n + b[n - 1]), ok = `${u}:${p}` === 'anna:segreta'
  c.write(Buffer.from([1, ok ? 0 : 1])); return [n + b[n - 1], ok ? target : null]
}
listen(socks, (c, b) => {
  if (b.length < 2 || b.length < 2 + b[1]) return
  const ok = b.subarray(2, 2 + b[1]).includes(2); c.write(Buffer.from([5, ok ? 2 : 255])); return [2 + b[1], ok ? word : null]
})
