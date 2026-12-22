'use strict';
// Reads https://sharvinkgit.github.io/l#<payload> in this browser only: "1" + base64url(zlib(JSON)) + "z".
// The rules are those of the app's DefaultLinkPayloadCodec; website/test checks both against the same payload-golden.json.
// Everything in the payload is a stranger's text: it is shown with textContent and never as HTML.

const MESSAGES = {
  DAMAGED: 'This link is damaged or was cut off. Ask the sender to share it again.',
  NEWER_VERSION: 'This link was made by a newer version of Link Nest. Update the app to open it.',
  BAD_ADDRESS: 'This link points to an address Link Nest does not open.',
  OLD_BROWSER: 'This browser is too old to show the link. Open it in Link Nest, or use a newer browser.',
};
const MAX_JSON_BYTES = 8192;

/** { url, host, local, title, description, category } or { error }. Never throws. */
async function decode(payload) {
  if (payload.length < 3 || payload.length > 1500) return { error: 'DAMAGED' };
  if (payload[0] !== '1') return { error: /^[0-9A-Za-z]/.test(payload) ? 'NEWER_VERSION' : 'DAMAGED' };
  if (!isWhole(payload)) return { error: 'DAMAGED' };
  if (!('DecompressionStream' in window)) return { error: 'OLD_BROWSER' };
  try {
    return read(await unpack(payload.slice(1, -1)));
  } catch {
    return { error: 'DAMAGED' }; // broken base64, zlib, UTF-8 or JSON
  }
}

function isWhole(payload) {
  return /^1[A-Za-z0-9_-]{1,1498}z$/.test(payload);
}

/** Stops as soon as more than 8,192 bytes came out, so a small link cannot fill the memory. */
async function unpack(base64url) {
  const zlib = Uint8Array.from(atob(base64url.replace(/-/g, '+').replace(/_/g, '/')), (c) => c.charCodeAt(0));
  const reader = new Blob([zlib]).stream().pipeThrough(new DecompressionStream('deflate')).getReader();
  const out = new Uint8Array(MAX_JSON_BYTES);
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read(); // throws for a wrong checksum, a missing end or bytes after the end
    if (done) break;
    if (size + value.length > MAX_JSON_BYTES) {
      reader.cancel().catch(() => {});
      throw new Error();
    }
    out.set(value, size);
    size += value.length;
  }
  return new TextDecoder('utf-8', { fatal: true, ignoreBOM: true }).decode(out.subarray(0, size));
}

function read(json) {
  const o = JSON.parse(json);
  checkShape(json);
  const texts = [o.u, o.k, o.t, o.d, o.s, o.c].filter((v) => v !== undefined).concat(o.f === undefined ? [] : o.f);
  if (texts.some((v) => typeof v !== 'string') || !(o.f === undefined || Array.isArray(o.f))) throw new Error();
  const category = new Map([['p', 'PRODUCT'], ['w', 'WEBSITE'], ['s', 'SOCIAL']]).get(o.k);
  if (!category || o.u === undefined) return { error: 'DAMAGED' };
  const url = webAddress(o.u);
  if (!url) return { error: 'BAD_ADDRESS' };
  return {
    url: url.href, host: url.hostname, local: isLocal(url.hostname), category,
    title: clean(o.t, 200), description: clean(o.d, 300),
  };
}

/** What JSON.parse lets through and the app does not: a repeated key, and more than 3 levels. [json] is valid JSON. */
function checkShape(json) {
  const open = []; // the keys seen in each open object; a list has none
  for (const [, token, colon] of json.matchAll(/("(?:[^"\\]|\\.)*"|[{}[\]])\s*(:?)/g)) {
    if (token === '{' || token === '[') open.push(new Set());
    else if (token === '}' || token === ']') open.pop();
    else if (colon) {
      const keys = open.at(-1);
      const key = JSON.parse(token);
      if (keys.has(key)) throw new Error();
      keys.add(key);
    }
    if (open.length > 3) throw new Error();
  }
}

/** The one gate for addresses, like the app's UrlSafety: http or https, a real host, no user name, plain ASCII. */
function webAddress(text) {
  if (text.length > 2048 || !/^[!-~]+$/.test(text) || text.includes('\\')) return null;
  if (!/^https?:\/\/(localhost|\[[^\]/?#@]+\]|[^/?#@:[\]]+\.[^/?#@:[\]]+)(:\d*)?([/?#]|$)/i.test(text)) return null;
  let url;
  try {
    url = new URL(text);
  } catch {
    return null;
  }
  const host = url.hostname; // look-alike letters are already in their xn-- form here
  const real = host === 'localhost' || host[0] === '[' || /^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$/.test(host);
  const web = url.protocol === 'https:' || url.protocol === 'http:';
  return real && web && !url.username && !url.password && url.href.length <= 2048 ? url : null;
}

/** Same ranges as the app's LocalAddresses. The browser has already turned forms like 0x7f.1 into 127.0.0.1. */
function isLocal(host) {
  if (host[0] === '[') return !/^\[[23]/.test(host) || !/^\[[0-9a-f]{4}:/.test(host) || /^\[(2001:(1?[0-9a-f]{0,2}|db8):|2002:|3fff:[0-9a-f]{0,3}:)/.test(host);
  if (/(^|\.)localhost$|\.(local|internal|arpa|lan|localdomain|home)$/.test(host)) return true;
  if (!/^\d+(\.\d+){3}$/.test(host)) return false;
  return /^(0|10|127|22[4-9]|2[3-5]\d)\.|^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.|^169\.254\.|^172\.(1[6-9]|2\d|3[01])\.|^192\.(168\.|0\.[02]\.|88\.99\.)|^198\.(1[89]\.|51\.100\.)|^203\.0\.113\./.test(host);
}

/** Like the app's TextSafety: no control or direction-changing characters, NFC, cut by code point. */
function clean(text = '', max) {
  const shown = text
    .replace(/[\t-\r\x85\u2028\u2029]/g, ' ')
    .replace(/[\p{Cc}\p{Cs}\u202a-\u202e\u2066-\u2069\u200e\u200f\u061c\ufeff]/gu, '');
  const kept = [...shown].slice(0, max + 64).join('').normalize('NFC').trim();
  return [...kept].slice(0, max).join('').replace(/[\s\u200c\u200d]+$/, '');
}

async function show() {
  const $ = (id) => document.getElementById(id);
  const payload = location.hash.slice(1);
  const link = await decode(payload);
  $('message').textContent = link.error ? MESSAGES[link.error] : '';
  if (!link.error) {
    if (link.title) $('title').textContent = link.title;
    $('description').textContent = link.description;
    $('host').textContent = link.host;
    $('address').textContent = link.url;
    $('local').hidden = !link.local;
    $('open').href = link.url;
    $('link').hidden = false;
  }
  if (isWhole(payload) && (!link.error || link.error === 'OLD_BROWSER')) {
    // Opens stashista://l/<payload>. Naming the package stops another app from taking the link; the safe alphabet
    // has no ";" or "#", so the payload cannot add anything. The address without the app is fixed.
    $('open-app').href = `intent://l/${payload}#Intent;scheme=stashista;package=com.stashista.app;S.browser_fallback_url=https%3A%2F%2Fsharvinkgit.github.io%2F;end`;
    $('app').hidden = false;
  }
  document.documentElement.dataset.ready = ''; // for the test
}

addEventListener('hashchange', () => location.reload());
show();
