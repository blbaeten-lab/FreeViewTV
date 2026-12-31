/* Private attribution validation. Deferred local-only resource loading; no app bridge or network. */
(() => {
  'use strict';
  const panel = document.getElementById('eliteAttribution377');
  if (!panel) return;
  const content = document.getElementById('eliteAttributionContent377');
  const status = document.getElementById('eliteAttributionStatus377');
  let loading = false, rendered = false;
  function node(tag, text, parent) {
    const n = document.createElement(tag);
    if (text !== undefined) n.textContent = text;
    if (parent) parent.appendChild(n);
    return n;
  }
  function details(parent, label, id) {
    const d = node('details', undefined, parent);
    if (id) d.dataset.component = id;
    node('summary', label, d);
    return d;
  }
  function render(data) {
    if (rendered || !data || !Array.isArray(data.entries) || data.entries.length !== 47) throw new Error('Invalid local attribution inventory');
    content.replaceChildren();
    node('p', data.classification, content).className = 'attributionStatus377';
    node('p', data.attribution, content);
    const provenance = details(content, 'Verified source references and distribution status');
    node('p', data.sourceNote, provenance);
    node('p', data.binary, provenance);
    node('p', 'Vendor binary package: ' + data.vendor, provenance);
    node('p', 'SHA256: ' + data.vendorSha256, provenance);
    node('p', 'Vendor patch references: ' + data.patchReferences, provenance);
    const list = node('div', undefined, content);
    data.entries.forEach(entry => {
      const row = details(list, entry.name + ' — ' + entry.archive, entry.name);
      let opened = false;
      row.addEventListener('toggle', () => {
        if (!row.open || opened) return;
        opened = true;
        node('p', 'Verified upstream source: ' + entry.source, row);
        node('p', 'SHA256: ' + entry.sha256, row);
        if (entry.sha512) node('p', 'SHA512: ' + entry.sha512, row);
        entry.notices.forEach(notice => {
          const disclosure = details(row, notice.name);
          let shown = false;
          disclosure.addEventListener('toggle', () => {
            if (!disclosure.open || shown) return;
            shown = true;
            node('p', 'Verified notice SHA256: ' + notice.sha256, disclosure);
            node('pre', notice.text, disclosure);
          });
        });
      });
    });
    rendered = true;
    status.textContent = '47 local source and notice entries available. No network connection required.';
  }
  function load() {
    if (!panel.open || rendered || loading) return;
    if (window.EliteAttributionData) {
      try { render(window.EliteAttributionData); } catch (_) { status.textContent = 'Local attribution inventory is invalid.'; }
      return;
    }
    loading = true;
    status.textContent = 'Opening bundled notices…';
    const s = document.createElement('script');
    s.src = 'ThirdParty/notices-data.js';
    s.onload = () => {
      loading = false;
      try { render(window.EliteAttributionData); } catch (_) { status.textContent = 'Local attribution inventory is invalid.'; }
    };
    s.onerror = () => { loading = false; s.remove(); status.textContent = 'Bundled notices could not be opened. Close and reopen to retry.'; };
    document.head.appendChild(s);
  }
  panel.addEventListener('toggle', load);
})();
