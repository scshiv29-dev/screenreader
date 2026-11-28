// A file offered by the top-level website can be a browser Blob rather than an HTTP response.
// Hold that Blob when the site offers it; send at most one slice per native acknowledgement.
(() => {
  'use strict';
  const port = window.ReaderFilePort;
  if (window !== window.top || !port || window.ReaderArchive) return;
  const sliceSize = 96 * 1024;
  let held = null;
  let serial = 0;
  let acknowledge = null;

  function discard() {
    held = null;
    if (acknowledge) acknowledge(false);
  }

  function offer(url) {
    if (typeof url !== 'string' || !url.startsWith(`blob:${location.origin}/`)) return false;
    if (held && held.url === url) return true;
    if (held) return false;
    const entry = { url, ticket: String(++serial), blob: null, session: null };
    held = entry;
    // Start resolving before the website revokes its object URL after the click.
    fetch(url).then(response => response.blob()).then(blob => {
      if (held !== entry) return;
      entry.blob = blob;
      port.postMessage(`offer:${entry.ticket}:${blob.size}`);
    }).catch(() => {
      if (held === entry) { discard(); port.postMessage('unavailable'); }
    });
    return true;
  }

  const asBase64 = slice => new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result.split(',')[1]);
    reader.onerror = () => reject(new Error('Unreadable slice'));
    reader.readAsDataURL(slice);
  });

  async function send(ticket, session) {
    const entry = held;
    if (!entry || entry.ticket !== ticket || !entry.blob || entry.session) return;
    entry.session = session;
    try {
      for (let offset = 0; offset < entry.blob.size; offset += sliceSize) {
        const bytes = await asBase64(entry.blob.slice(offset, offset + sliceSize));
        if (held !== entry) return;
        await new Promise((resolve, reject) => {
          const timer = setTimeout(() => acknowledge?.(false), 30000);
          acknowledge = ok => { acknowledge = null; clearTimeout(timer); ok ? resolve() : reject(new Error('Stopped')); };
          port.postMessage(`data:${session}:${bytes}`);
        });
      }
      if (held === entry) port.postMessage(`done:${session}`);
    } catch (_) {
      if (held === entry) port.postMessage(`fail:${session}`);
    } finally { if (held === entry) discard(); }
  }

  port.onmessage = event => { if (held?.session === event.data) acknowledge?.(true); };
  window.ReaderArchive = Object.freeze({ offer, send, discard });
  document.addEventListener('click', event => {
    const link = event.target.closest?.('a[download]');
    if (link && offer(link.href)) event.preventDefault();
  }, true);
  // Programmatic clicks on detached download anchors never reach the document listener.
  const click = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    if (!this.isConnected && this.hasAttribute('download') && offer(this.href)) return;
    return click.call(this);
  };
})();
