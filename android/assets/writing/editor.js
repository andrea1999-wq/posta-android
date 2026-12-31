// The page where one writes. The page forbids every script (its CSP): these are added by the app, not by the message.
// As `src/writing/editor.js` of the PC program, for a finger: here the page can grow with its text, inside a screen that scrolls.
(() => {
  if (window.posta) return;
  const say = (t, v) => window.ipc.postMessage(JSON.stringify({ t, v: v ?? '' }));
  const grows = !!window.postaGrows;
  const body = document.body;
  let first = null,
    timer = 0,
    F = null,
    R = null,
    seen = '',
    picture = null,
    panel = null,
    places = '',
    given = null;
  const now = () => body.innerHTML;
  const changed = () => {
    clearTimeout(timer);
    timer = setTimeout(() => say('html', now()), 250);
  };
  const signature = () => body.querySelector('.posta-firma,[data-firma]');
  const box = (r) => [r.left + scrollX, r.top + scrollY, r.right + scrollX, r.bottom + scrollY].map(Math.round);
  // The screen scrolls, not the page: it has to know how tall this is, where the cursor is and where the picture's frame is.
  const where = () => {
    if (!grows) return;
    const s = getSelection(),
      i = F.image();
    let line = null;
    if (s.rangeCount && body.contains(s.focusNode)) {
      const r = document.createRange();
      r.setStart(s.focusNode, s.focusOffset);
      r.collapse(true);
      line =
        r.getClientRects()[0] ??
        (s.focusNode.nodeType === 1
          ? (s.focusNode.childNodes[s.focusOffset] ?? s.focusNode)
          : s.focusNode.parentElement
        ).getBoundingClientRect?.();
    }
    const v = {
        wide: document.documentElement.clientWidth,
        tall: Math.ceil(body.getBoundingClientRect().height),
        line: line && box(line),
        picture: i && box(i.getBoundingClientRect()),
      },
      t = JSON.stringify(v);
    if (t !== places) {
      places = t;
      say('dove', v);
    }
  };
  // How the text at the cursor looks, for the bar. Elsewhere, as in a sheet, the bar stays as it was.
  const look = () => {
    const l = F.look();
    if (!l) return;
    F.remember();
    const i = F.image();
    l.place = i ? Pictures.placeOf(body, i) : '';
    l.alt = i?.alt ?? '';
    const t = JSON.stringify(l);
    if (t !== seen) {
      seen = t;
      say('aspetto', l);
    }
    where();
  };
  const back = () => {
    body.focus({ preventScroll: true });
    if (F.look()) F.remember();
    F.restore();
  };
  // Above the signature, or at the end.
  const above = (x) => {
    const c = signature();
    if (c?.parentNode) c.parentNode.insertBefore(x, c);
    else body.append(x);
  };
  const piece = (h) => {
    const t = document.createElement('template');
    t.innerHTML = h;
    return t.content;
  };
  const done = () => {
    changed();
    look();
    where();
  };
  const onPicture = (f) => {
    back();
    const i = F.image();
    if (!i) return;
    f(i);
    if (i.isConnected) F.choose(i);
    R.show();
    done();
  };
  // A picture asked of the app: only it can open the files of the phone.
  const askPicture = (most) =>
    new Promise((ok) => {
      picture = ok;
      say('scegliFoto');
    })
      .then((src) => src && Pictures.lighten(src, most))
      .catch(() => {
        say('illeggibile');
        return '';
      });

  window.posta = {
    focus() {
      back();
      look();
    },
    read() {
      clearTimeout(timer);
      return now();
    },
    // One of the things `Formatting` does, by name.
    async format(what, args) {
      back();
      await F[what](...args);
      done();
    },
    style(what, v) {
      back();
      if (what === 'cita')
        document.execCommand(
          'formatBlock',
          false,
          getSelection().anchorNode?.parentElement?.closest('blockquote:not([type=cite]):not([style*="margin"])')
            ? 'div'
            : 'blockquote',
        );
      else if (what === 'link' && getSelection().isCollapsed) {
        const a = document.createElement('a');
        a.href = v;
        a.textContent = v;
        document.execCommand('insertHTML', false, a.outerHTML);
      } else document.execCommand(what === 'link' ? 'createLink' : what, false, v ?? null);
      done();
    },
    // `most`: no wider than this (0: as it is). `start`: how wide it is seen at first (0: as it comes).
    async insertImage(src, most, start) {
      try {
        src = await Pictures.lighten(src, most);
      } catch {
        return say('illeggibile');
      }
      back();
      const i = await F.insertImage(src);
      if (!i) return;
      if (start && i.naturalWidth > start) F.resize(start, i);
      F.choose(i);
      R.show();
      done();
    },
    placePicture(how) {
      onPicture((i) => Pictures.place(body, i, how));
    },
    describePicture(t) {
      onPicture((i) => {
        i.alt = t;
      });
    },
    removePicture() {
      onPicture((i) => Pictures.removePicture(body, i));
    },
    pictureChosen(src) {
      picture?.(src);
      picture = null;
    },
    // Changed by hand, it stays: unless it was chosen (`always`).
    setSignature(h, always) {
      const f = signature();
      if (!always && (f ? f.innerHTML !== first : first !== null)) return;
      if (f) f.replaceWith(piece(h));
      else if (h) above(piece(h));
      first = signature()?.innerHTML ?? null;
      clearTimeout(timer);
      say(always ? 'html' : 'firmata', now());
      where();
    },
    insert(h) {
      above(piece(h));
      done();
    },
    // The text written so far, for the assistant; and what it proposes, in its place.
    writtenSoFar() {
      return Assistant.writtenSoFar(body);
    },
    rewrite(t) {
      Assistant.putText(body, t);
      done();
    },
    // The same without asking, unless one went on writing since `was`; and one's own text back, `sure` if it was changed after.
    rewriteIf(t, was) {
      if (this.writtenSoFar() !== was) return false;
      const b = now();
      this.rewrite(t);
      given = [b, now()];
      return true;
    },
    putBack(sure) {
      if (!given) return true;
      if (!sure && now() !== given[1]) return false;
      body.innerHTML = given[0];
      given = null;
      done();
      return true;
    },
    // A ready-made reply, where one was writing.
    insertReply(h) {
      back();
      const r = getSelection(),
        l = Assistant.putHtml(body, h, r.rangeCount && body.contains(r.anchorNode) ? r.getRangeAt(0) : null);
      done();
      if (l) getSelection().collapse(l, l.childNodes.length);
    },
    removeLink(u) {
      for (const a of [...body.querySelectorAll('a')])
        if (a.getAttribute('href') === u) (a.closest('[data-file]') ?? a).remove();
      done();
    },
    // The panels of a signature, over the page and outside the body: they never end up in it. `kind` is layout or social, `h` the empty panel.
    openDesign(kind, h, d) {
      this.closePanel();
      const o = document.createElement('posta-pannello'),
        r = o.attachShadow({ mode: 'open' });
      o.style.cssText = 'all:initial;position:fixed;inset:0;z-index:2147483647';
      r.innerHTML = h;
      r.addEventListener('click', (e) => {
        if (e.target.closest('[data-id]') || !e.target.closest('.x')) this.closePanel();
      });
      document.activeElement?.blur();
      document.documentElement.append(o);
      panel = o;
      say('pannello', true);
      SignaturePanels(kind, r.querySelector('.in'), d, askPicture, (design) => {
        say('html', now());
        say('disegno', design);
        this.closePanel();
      });
    },
    closePanel() {
      if (!panel) return;
      panel.remove();
      panel = picture = null;
      say('pannello', false);
    },
  };

  body.contentEditable = 'true';
  body.spellcheck = true;
  first = signature()?.innerHTML ?? null;
  document.execCommand('defaultParagraphSeparator', false, 'p');
  F = new Formatting(body);
  R = new Pictures.PictureFrame(body, F, window.postaWords?.['Trascina per spostare l’immagine'] ?? '');
  body.addEventListener('input', () => {
    F.settle();
    changed();
    if (F.image()) look();
    where();
  });
  document.addEventListener('selectionchange', look);
  body.addEventListener('paste', (e) => {
    const f = [...(e.clipboardData?.files ?? [])].filter((x) => x.type.startsWith('image/'));
    if (!f.length || e.clipboardData.types.includes('text/html')) return;
    e.preventDefault();
    for (const x of f) {
      const r = new FileReader();
      r.onload = () => {
        document.execCommand('insertHTML', false, `<img src="${r.result}">`);
        done();
      };
      r.readAsDataURL(x);
    }
  });
  body.addEventListener('click', (e) => {
    if (e.target.closest?.('a')) e.preventDefault();
    if (e.target.tagName === 'IMG') {
      F.choose(e.target);
      R.show();
      look();
    }
  });
  addEventListener(
    'keydown',
    (e) => {
      if (e.key === 'Tab' && !panel && F.tab(e.shiftKey)) e.preventDefault();
    },
    true,
  );
  new ResizeObserver(where).observe(body);
  say('pronto', now());
  where();
})();
