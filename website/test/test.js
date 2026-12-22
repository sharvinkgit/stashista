// Runs in the browser that run.py starts. Every check happens inside the real l.html, with its real security policy.
const failures = [];
let checks = 0;
const check = (name, ok, detail = '') => { checks++; if (!ok) failures.push(`${name} ${detail}`); };

async function open(payload, width = 412) {
  const frame = document.createElement('iframe');
  frame.style.cssText = `width:${width}px;height:900px`;
  frame.src = `/l#${payload}`;
  document.body.append(frame);
  await new Promise((done) => { frame.onload = done; });
  await until(() => frame.contentDocument.documentElement.dataset.ready !== undefined);
  return frame;
}

async function until(condition) {
  for (let i = 0; i < 200; i++) {
    if (condition()) return;
    await new Promise((done) => setTimeout(done, 25));
  }
  throw new Error(`Timed out: ${condition}`);
}

const shown = (frame, id) => frame.contentDocument.getElementById(id).getClientRects().length > 0;
const text = (frame, id) => frame.contentDocument.getElementById(id).textContent;

async function run() {
  const { golden, cases } = await (await fetch('/cases.json')).json();

  const page = await open('');
  const w = page.contentWindow;
  for (const { name, payload, expect } of golden) {
    const got = await w.decode(payload);
    const want = expect.error ? { error: expect.error } : { url: expect.url, title: expect.title, description: expect.description, category: expect.category };
    const seen = got.error ? { error: got.error } : { url: got.url, title: got.title, description: got.description, category: got.category };
    check(`golden: ${name}`, JSON.stringify(seen) === JSON.stringify(want), `\n  expected ${JSON.stringify(want).slice(0, 300)}\n  but was  ${JSON.stringify(seen).slice(0, 300)}`);
  }

  // The bomb is stopped while it is unpacked, not after: only the piece that passes the limit may still come out.
  const proto = w.ReadableStreamDefaultReader.prototype;
  const { read } = proto;
  let bytes = 0;
  proto.read = async function () {
    const piece = await read.call(this);
    bytes += piece.value?.length ?? 0;
    return piece;
  };
  await w.decode(cases.find((c) => c.name === 'bomb, 1 MB').payload);
  proto.read = read;
  check('bomb stopped early', bytes > 8192 && bytes <= 8192 + 65536, bytes);

  for (const c of cases) {
    const frame = await open(c.payload);
    const doc = frame.contentDocument;
    if (c.error) {
      check(c.name, text(frame, 'message').startsWith(c.error), text(frame, 'message'));
      check(`${c.name}: no buttons`, !shown(frame, 'open') && !shown(frame, 'open-app') && !doc.querySelector('a[href]'));
    } else {
      check(`${c.name}: host`, text(frame, 'host') === c.host, text(frame, 'host'));
      check(`${c.name}: address`, /^https?:\/\//.test(doc.getElementById('open').href) && shown(frame, 'open'));
      check(`${c.name}: warning`, shown(frame, 'local') === c.local);
      if (c.title) check(`${c.name}: title as text`, text(frame, 'title') === c.title, text(frame, 'title'));
      check(`${c.name}: app button`, doc.getElementById('open-app').getAttribute('href') ===
        `intent://l/${c.payload}#Intent;scheme=stashista;package=com.stashista.app;S.browser_fallback_url=https%3A%2F%2Fsharvinkgit.github.io%2F;end`);
    }
    check(`${c.name}: nothing injected`, doc.querySelectorAll('script, img, iframe, svg').length === 2 && !frame.contentWindow.attacked);
    check(`${c.name}: stays on the page`, frame.contentWindow.location.pathname === '/l');
    // 412 px is a phone, 206 px the same phone at 200% zoom.
    for (const width of [412, 206]) {
      frame.style.width = `${width}px`;
      check(`${c.name}: fits ${width} px`, doc.documentElement.scrollWidth <= width, doc.documentElement.scrollWidth);
      for (const el of doc.querySelectorAll('a[href], summary')) if (el.getClientRects().length) check(`${c.name}: touch size`, el.getBoundingClientRect().height >= 48, el.id);
    }
    frame.remove();
  }

  // A second link in the same tab changes only the part after "#".
  const good = cases.find((c) => c.host);
  w.location.hash = good.payload;
  await until(() => page.contentDocument?.getElementById('host')?.textContent === good.host);
  check('a second link in the same tab', shown(page, 'open'));

  // The policy itself: even a mistake in l.js could not send anything or add HTML.
  check('no request can leave', await page.contentWindow.fetch('/leak').then(() => false, () => true));
  check('no HTML from text', (() => { try { page.contentDocument.body.innerHTML = '<b>x</b>'; return false; } catch { return true; } })());
  const script = page.contentDocument.createElement('script');
  try { script.textContent = 'window.attacked = 1'; page.contentDocument.body.append(script); } catch { /* refused earlier: also fine */ }
  check('no inline script', !page.contentWindow.attacked);
  check('nothing stored', !document.cookie && !localStorage.length && !sessionStorage.length);

  // An old browser still offers the app.
  delete page.contentWindow.DecompressionStream;
  await page.contentWindow.show();
  check('old browser', text(page, 'message').startsWith('This browser is too old') && shown(page, 'open-app'));
}

run().catch((e) => failures.push(String(e.stack))).then(() => fetch('/result', { method: 'POST', body: JSON.stringify({ checks, failures }) }));
