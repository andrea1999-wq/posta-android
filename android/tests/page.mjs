// The page where one writes, in a real browser: Robolectric doesn't run pages. Use: node android/tests/page.mjs [google-chrome]
// It writes a page with our scripts, a stand-in for the app and the steps below, and reads back what was wrong.
import { execFileSync } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
const W = new URL('../assets/writing/', import.meta.url),
  read = (n) => readFileSync(new URL(n, W), 'utf8');
const SCRIPTS = ['formatting', 'pictures', 'signatures', 'signature_panels', 'assistant', 'editor']
  .map((n) => read(n + '.js'))
  .join('\n');
const MARK = '<div class="posta-firma"><div>-- </div><div><b>Ada</b></div></div>';

/** They run inside the page. `said`: what the app was told, by kind. */
const STEPS = {
  message: [
    `<p>Ciao mondo</p>${MARK}`,
    async (said, ok, wait, select, picture) => {
      const b = document.body,
        p = window.posta,
        look = () => said.aspetto.at(-1);
      ok(said.pronto.length === 1 && said.pronto[0].includes('Ciao mondo'), 'it says it is ready, with the text');
      ok(said.dove.at(-1).tall >= 190, 'and how tall it is');
      select(b.querySelector('p').firstChild, 0, 4);
      p.style('bold');
      await wait(300);
      ok(/<b>Ciao<\/b>/.test(said.html.at(-1)) && look().bold, 'bold');
      await p.format('font', ['Georgia']);
      await p.format('size', [37]);
      await p.format('color', ['#1c7ed6']);
      await wait(300);
      ok(
        /Georgia/.test(b.innerHTML) && /37px/.test(b.innerHTML) && look().font === 'Georgia' && look().size === 37,
        'font and size: ' + b.innerHTML,
      );
      await p.format('size', [null]);
      ok(!/37px/.test(b.innerHTML), 'back to the plain size');
      await p.format('align', ['center']);
      ok(look().align === 'center', 'alignment');
      p.setSignature('<div class="posta-firma"><i>Casa</i></div>', false);
      ok(b.querySelector('.posta-firma').innerHTML === '<i>Casa</i>', 'another mailbox, another signature');
      b.querySelector('.posta-firma i').textContent = 'mia';
      p.setSignature('<div class="posta-firma">altra</div>', false);
      ok(/mia/.test(b.innerHTML), 'changed by hand, it stays');
      p.setSignature('<div class="posta-firma">scelta</div>', true);
      ok(/scelta/.test(b.innerHTML) && !/mia/.test(b.innerHTML), 'unless it was chosen');
      p.insert('<div data-file=""><a href="https://example.com/f">f.zip</a></div>');
      ok(
        b.querySelector('[data-file]').nextElementSibling === b.querySelector('.posta-firma'),
        'a big file goes above the signature',
      );
      ok(p.writtenSoFar() === 'Ciao mondo', 'only what one wrote: ' + p.writtenSoFar());
      ok(
        p.rewriteIf('Nuovo', 'altro') === false && p.writtenSoFar() === 'Ciao mondo',
        'an answer to something else changes nothing',
      );
      ok(
        p.rewriteIf('Testo nuovo', 'Ciao mondo') === true &&
          p.writtenSoFar() === 'Testo nuovo' &&
          b.querySelector('.posta-firma'),
        'the direct answer: ' + p.writtenSoFar(),
      );
      b.querySelector('[data-file]').insertAdjacentHTML('beforebegin', '<p>poi</p>');
      ok(p.putBack() === false && /poi/.test(p.writtenSoFar()), 'changed after: it asks first');
      ok(
        p.putBack(true) === true && p.writtenSoFar() === 'Ciao mondo' && b.querySelector('[data-file]'),
        'and back as it was: ' + p.writtenSoFar(),
      );
      p.removeLink('https://example.com/f');
      ok(!b.querySelector('[data-file]'), 'and away again');
      select(b.querySelector('p'), 0, 0);
      await p.insertImage(picture(600, 300), 400, 120);
      await wait(100);
      const i = b.querySelector('img');
      ok(
        i && i.naturalWidth === 400 && look().image === 120,
        'a picture, made smaller and shown narrow: ' + look().image,
      );
      ok(said.dove.at(-1).picture?.length === 4, 'where its frame is');
      p.placePicture('wrapRight');
      ok(i.style.float === 'right' && look().place === 'wrapRight', 'the text around it');
      p.placePicture('center');
      ok(!i.style.float && look().place === 'center', 'in the middle');
      p.describePicture('Il lago');
      ok(i.alt === 'Il lago' && look().alt === 'Il lago', 'described');
      const h = document.querySelector('.picture-corner.se').getBoundingClientRect(),
        at = (t, x) =>
          new PointerEvent(t, {
            bubbles: true,
            cancelable: true,
            pointerId: 1,
            pointerType: 'touch',
            clientX: x,
            clientY: h.top + 9,
          });
      document.querySelector('.picture-corner.se').dispatchEvent(at('pointerdown', 100));
      window.dispatchEvent(at('pointermove', 130));
      window.dispatchEvent(at('pointerup', 130));
      await wait(50);
      ok(
        Math.abs(i.getBoundingClientRect().width - 180) < 2,
        'a finger on a corner: ' + i.getBoundingClientRect().width,
      );
      ok(!/picture-|posta-pannello/.test(p.read()), 'the frame is not in the message');
      p.removePicture();
      ok(!b.querySelector('img'), 'taken away');
      select(b.querySelector('p').lastChild, 1, 1);
      await p.format('table', [2, 3]);
      ok(b.querySelectorAll('td').length === 6 && look().table, 'a table');
      await p.format('changeTable', ['row+']);
      ok(b.querySelectorAll('tr').length === 3, 'one more row');
      const tall = said.dove.at(-1).tall;
      b.insertAdjacentHTML('beforeend', '<p style="height:900px">x</p>');
      await wait(200);
      ok(said.dove.at(-1).tall > tall + 800, 'it grows');
    },
  ],
  signature: [
    '<div><br></div>',
    async (said, ok, wait, select, picture) => {
      const b = document.body,
        p = window.posta,
        inside = () => document.querySelector('posta-pannello')?.shadowRoot;
      const frame = '<div class="z"><div class="x"><button data-id="">x</button><div class="in"></div></div></div>';
      const d = {
        design: {},
        name: 'Ada',
        email: 'ada@example.com',
        templates: [{ name: 'Mio', html: '<b>mio</b>' }],
        widest: 100,
      };
      p.openDesign('layout', frame, d);
      ok(said.pannello.at(-1) === true && inside().querySelectorAll('.card').length > 5, 'the layouts');
      const add = [...inside().querySelectorAll('button')].find((x) => /Aggiungi foto/.test(x.textContent));
      add.click();
      ok(said.scegliFoto.length === 1, 'it asks for a picture');
      const face = picture(300, 300);
      p.pictureChosen(face);
      // A picture is read outside the page's clock, which runs ahead: the same one, asked for later, is ready later.
      await Object.assign(new Image(), { src: face }).decode();
      await wait(200);
      const cards = [...inside().querySelectorAll('.card')];
      ok(
        cards.some((c) => c.querySelector('img')),
        'and shows it',
      );
      cards.find((c) => c.querySelector('img')).click();
      await wait(100);
      ok(
        /Ada/.test(b.innerHTML) && b.querySelector('img') && !inside() && said.disegno.at(-1).details.name === 'Ada',
        'chosen, it is in the signature',
      );
      p.openDesign('social', frame, { ...d, design: said.disegno.at(-1) });
      const s = inside().querySelector('select');
      s.value = 'instagram';
      s.dispatchEvent(new Event('change'));
      const f = inside().querySelector('.link input');
      f.value = 'ada';
      f.dispatchEvent(new Event('input'));
      inside().querySelector('.first').click();
      await wait(50);
      ok(b.querySelector('.posta-social a[href*="instagram.com/ada"]') && said.disegno.at(-1).social, 'the icons');
      p.openDesign('layout', frame, d);
      p.closePanel();
      ok(!inside() && said.pannello.at(-1) === false, 'closed');
    },
  ],
};
async function run(steps) {
  const wrong = [],
    said = new Proxy({}, { get: (o, k) => (o[k] ??= []) });
  window.ipc = {
    postMessage: (t) => {
      const { t: k, v } = JSON.parse(t);
      said[k].push(v);
    },
  };
  const ok = (yes, what) => {
      document.documentElement.dataset.passed = what;
      if (!yes) wrong.push(what);
    },
    wait = (n) => new Promise((r) => setTimeout(r, n));
  const select = (n, a, b) => {
    document.body.focus();
    const r = document.createRange();
    r.setStart(n, a);
    r.setEnd(n, b);
    const s = getSelection();
    s.removeAllRanges();
    s.addRange(r);
    document.dispatchEvent(new Event('selectionchange'));
  };
  const picture = (w, h) => {
    const c = document.createElement('canvas');
    c.width = w;
    c.height = h;
    const x = c.getContext('2d');
    for (let i = 0; i < w; i += 3) {
      x.fillStyle = `hsl(${i * 7} 80% 50%)`;
      x.fillRect(i, 0, 3, h);
    }
    return c.toDataURL('image/png');
  };
  try {
    SCRIPTS();
    await steps(said, ok, wait, select, picture);
  } catch (e) {
    wrong.push(String(e.stack ?? e));
  }
  const o = document.createElement('script');
  o.type = 'text/plain';
  o.id = 'esito';
  o.textContent = 'ESITO' + JSON.stringify(wrong) + 'FINE';
  document.documentElement.append(o);
}
const D = mkdtempSync(join(tmpdir(), 'posta-pagina-'));
let bad = 0;
try {
  for (const [name, [html, steps]] of Object.entries(STEPS)) {
    const fills = name === 'signature',
      first = fills ? "document.body.className='fills';" : 'window.postaGrows=true;';
    writeFileSync(
      join(D, name + '.html'),
      `<!doctype html><html><head><meta charset="utf-8"><style>${read('editor.css') + read('pictures.css')}</style></head><body>${html}</body></html>
<script>document.currentScript.remove(); const SCRIPTS = () => { ${first}\n${SCRIPTS}\n }; (${run})(${steps})</script>`,
    );
    // Chrome's clock runs ahead while nothing happens, and a picture is decoded outside of it: now and then the page is read too soon.
    // Only that is tried again; what a page says is wrong stays wrong.
    let out = '',
      said;
    for (let i = 0; i < 5 && !said; i++) {
      out = execFileSync(
        process.argv[2] ?? 'google-chrome',
        [
          '--headless=new',
          '--no-sandbox',
          '--disable-gpu',
          `--user-data-dir=${join(D, 'chrome')}`,
          '--window-size=400,800',
          '--virtual-time-budget=20000',
          '--dump-dom',
          'file://' + join(D, name + '.html'),
        ],
        { stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 1 << 26, timeout: 90_000 },
      ).toString();
      said = /ESITO(.*?)FINE/s.exec(out)?.[1];
    }
    const wrong = said
      ? JSON.parse(said)
      : ['the page never finished, after: ' + /data-passed="([^"]*)/.exec(out)?.[1]];
    for (const w of wrong) console.log(`NO: ${name}: ${w}`);
    bad += wrong.length;
  }
} finally {
  rmSync(D, { recursive: true, force: true });
}
if (bad) process.exit(1);
console.log('The page where one writes: all right');
