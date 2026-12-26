package com.omnivault.explorer.server

/**
 * Embedded responsive TV-first web dashboard served at http://<phone-ip>:<port>/
 * Features:
 * - High-contrast dark theme with large D-pad / TV-remote focus rings
 * - Live Phone <-> TV Link & Clipboard Hub (auto-syncs every 2 seconds)
 * - File browser with hidden-files toggle, breadcrumbs, quick folders
 * - Streaming HTML5 Video/Audio player (HTTP 206 Range requests)
 * - Image viewer, Text preview, File upload (when enabled on phone)
 */
object TvWebUi {

    fun buildPinPage(errorMessage: String = ""): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>OmniVault TV — Enter PIN</title>
<style>
  *{box-sizing:border-box}
  body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#070d1a;color:#f1f5f9;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;padding:24px}
  .card{width:100%;max-width:420px;background:#111c33;border:1px solid #243658;border-radius:24px;padding:32px;text-align:center;box-shadow:0 24px 60px rgba(0,0,0,.45)}
  h1{margin:0 0 8px;font-size:26px;color:#38bdf8}
  p{margin:0 0 22px;color:#94a3b8;font-size:15px}
  input{width:100%;padding:16px;font-size:26px;letter-spacing:10px;text-align:center;background:#0b1426;color:#fff;border:2px solid #334155;border-radius:14px;outline:none}
  input:focus{border-color:#38bdf8;box-shadow:0 0 0 4px rgba(56,189,248,.25)}
  button{width:100%;margin-top:16px;padding:15px;font-size:17px;font-weight:700;background:#0ea5e9;color:#fff;border:none;border-radius:14px;cursor:pointer}
  button:focus,button:hover{background:#38bdf8;outline:3px solid #fff;outline-offset:2px}
  .err{color:#fb7185;margin-top:12px;font-size:14px;min-height:20px}
</style>
</head>
<body>
  <form class="card" id="f">
    <h1>OmniVault TV</h1>
    <p>Enter the 4-digit PIN shown on your phone</p>
    <input id="pin" type="password" inputmode="numeric" maxlength="8" placeholder="••••" autofocus required>
    <button type="submit">Unlock TV Explorer</button>
    <div class="err" id="err">${errorMessage}</div>
  </form>
<script>
document.getElementById('f').addEventListener('submit', async (e) => {
  e.preventDefault();
  const pin = document.getElementById('pin').value.trim();
  const res = await fetch('/api/auth', {
    method:'POST',
    headers:{'Content-Type':'application/json'},
    body: JSON.stringify({pin})
  });
  if (res.ok) location.href = '/';
  else document.getElementById('err').textContent = 'Incorrect PIN. Check your phone screen.';
});
</script>
</body>
</html>
""".trimIndent()

    fun buildMainPage(deviceLabel: String, allowUpload: Boolean): String = """
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>OmniVault TV — $deviceLabel</title>
<style>
  :root{
    --bg:#070d1a; --panel:#111c33; --panel2:#162440; --border:#243658;
    --text:#f1f5f9; --muted:#94a3b8; --accent:#38bdf8; --accent2:#0ea5e9;
    --green:#34d399; --amber:#fbbf24; --red:#fb7185;
  }
  *{box-sizing:border-box}
  body{margin:0;background:var(--bg);color:var(--text);font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;line-height:1.4}
  .wrap{max-width:1280px;margin:0 auto;padding:20px}
  header{display:flex;flex-wrap:wrap;gap:14px;align-items:center;justify-content:space-between;background:var(--panel);border:1px solid var(--border);border-radius:20px;padding:18px 22px;margin-bottom:20px}
  .brand h1{margin:0;font-size:24px;color:var(--accent);display:flex;align-items:center;gap:10px}
  .brand small{color:var(--muted);font-size:13px}
  .tabs{display:flex;gap:10px;flex-wrap:wrap}
  button,a.btn,label.btn{
    display:inline-flex;align-items:center;justify-content:center;gap:8px;
    padding:12px 18px;border-radius:12px;border:1px solid var(--border);
    background:var(--panel2);color:var(--text);font-size:15px;font-weight:600;
    cursor:pointer;text-decoration:none;transition:transform .12s,border-color .12s,background .12s;
  }
  button:hover,button:focus,a.btn:hover,a.btn:focus,label.btn:focus-within{
    border-color:var(--accent);background:#1c3156;outline:3px solid rgba(56,189,248,.55);outline-offset:2px;transform:translateY(-1px);
  }
  .primary{background:var(--accent2);border-color:var(--accent);color:#fff}
  .primary:hover,.primary:focus{background:var(--accent);color:#061224}
  .danger{border-color:#7f1d1d;color:#fda4af}
  .pill{display:inline-flex;align-items:center;gap:6px;padding:4px 10px;border-radius:999px;font-size:12px;background:#0b1426;border:1px solid var(--border);color:var(--muted)}
  .live-dot{width:8px;height:8px;border-radius:50%;background:var(--green);box-shadow:0 0 8px var(--green)}

  section.card{background:var(--panel);border:1px solid var(--border);border-radius:20px;padding:20px;margin-bottom:20px}
  .card-head{display:flex;flex-wrap:wrap;gap:12px;align-items:center;justify-content:space-between;margin-bottom:14px}
  .card-head h2{margin:0;font-size:20px}

  /* Link Hub */
  .send-row{display:flex;gap:10px;flex-wrap:wrap;margin-bottom:16px}
  .send-row input{
    flex:1;min-width:220px;padding:14px 16px;font-size:16px;border-radius:12px;
    border:2px solid var(--border);background:#0b1426;color:var(--text);outline:none;
  }
  .send-row input:focus{border-color:var(--accent);box-shadow:0 0 0 3px rgba(56,189,248,.25)}
  .links-list{display:grid;grid-template-columns:repeat(auto-fill,minmax(320px,1fr));gap:12px}
  .link-card{
    background:#0c1629;border:1px solid var(--border);border-radius:16px;padding:16px;
    display:flex;flex-direction:column;gap:10px;
  }
  .link-meta{display:flex;justify-content:space-between;align-items:center;font-size:12px;color:var(--muted)}
  .link-text{font-size:16px;word-break:break-all;color:#e2e8f0;background:#08101f;padding:10px 12px;border-radius:10px;border:1px solid #1c2c4a}
  .link-actions{display:flex;gap:8px;flex-wrap:wrap}

  /* File Browser */
  .quick-bar{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:12px}
  .crumbs{padding:10px 14px;background:#0b1426;border:1px solid var(--border);border-radius:12px;margin-bottom:14px;font-family:monospace;font-size:14px;color:var(--accent);overflow-x:auto;white-space:nowrap}
  .file-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(230px,1fr));gap:12px}
  .file-item{
    text-align:left;display:flex;flex-direction:column;align-items:flex-start;gap:6px;
    background:#0c1629;border:1px solid var(--border);border-radius:16px;padding:14px;min-height:96px;width:100%;
  }
  .file-item .ico{font-size:26px}
  .file-item .name{font-size:15px;font-weight:600;word-break:break-word;color:var(--text)}
  .file-item .meta{font-size:12px;color:var(--muted)}
  .hidden-badge{color:var(--amber);font-size:11px;font-weight:700}

  /* Modal Player */
  .modal{position:fixed;inset:0;background:rgba(3,7,18,.92);display:none;align-items:center;justify-content:center;padding:20px;z-index:50}
  .modal.open{display:flex}
  .modal-box{width:100%;max-width:1060px;max-height:92vh;background:var(--panel);border:1px solid var(--border);border-radius:20px;overflow:hidden;display:flex;flex-direction:column}
  .modal-top{display:flex;justify-content:space-between;align-items:center;gap:12px;padding:14px 18px;border-bottom:1px solid var(--border)}
  .modal-body{padding:16px;overflow:auto;display:flex;align-items:center;justify-content:center;background:#050912;min-height:240px}
  video,audio{width:100%;max-height:70vh;border-radius:12px;background:#000}
  img.preview{max-width:100%;max-height:72vh;border-radius:12px;object-fit:contain}
  pre.txt{width:100%;max-height:68vh;overflow:auto;background:#0b1426;padding:16px;border-radius:12px;color:#e2e8f0;font-size:14px;white-space:pre-wrap;word-break:break-word;margin:0}
  .toast{position:fixed;bottom:24px;left:50%;transform:translateX(-50%);background:#0ea5e9;color:#fff;padding:12px 22px;border-radius:999px;font-weight:700;display:none;z-index:99;box-shadow:0 12px 30px rgba(0,0,0,.4)}
  .empty{color:var(--muted);padding:24px;text-align:center}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <div class="brand">
      <h1>📺 OmniVault TV</h1>
      <small>$deviceLabel &nbsp;·&nbsp; <span class="pill"><span class="live-dot"></span>Live Sync Active</span></small>
    </div>
    <div class="tabs">
      <button class="primary" onclick="scrollToId('links-sec')">🔗 Phone ↔ TV Links</button>
      <button onclick="scrollToId('files-sec')">📁 Files & Media</button>
      <button id="hiddenBtn" onclick="toggleHidden()">👁 Hidden: OFF</button>
    </div>
  </header>

  <!-- Phone <-> TV Link & Clipboard Bridge -->
  <section class="card" id="links-sec">
    <div class="card-head">
      <h2>🔗 Phone ↔ TV Link & Clipboard</h2>
      <span class="pill" id="syncInfo">Auto-syncing every 2s</span>
    </div>
    <div class="send-row">
      <input id="tvInput" type="text" placeholder="Type or paste a link / note on TV to send to your phone..." />
      <button class="primary" onclick="sendFromTv()">Send to Phone</button>
      <button onclick="loadLinks()">Refresh</button>
    </div>
    <div class="links-list" id="linksList">
      <div class="empty">Loading synced links...</div>
    </div>
  </section>

  <!-- Files Browser -->
  <section class="card" id="files-sec">
    <div class="card-head">
      <h2>📁 Phone Storage Browser</h2>
      <div style="display:flex;gap:8px;flex-wrap:wrap;align-items:center">
        ${if (allowUpload) """<label class="btn primary">⬆ Upload to Folder<input type="file" id="uploadInput" style="display:none" onchange="uploadFile(this.files[0])"></label>""" else """<span class="pill">Read-only mode</span>"""}
        <button onclick="goUp()">⬆ Parent</button>
        <button onclick="loadDir(currentPath)">↻ Reload</button>
      </div>
    </div>
    <div class="quick-bar">
      <button onclick="loadDir('')">🏠 Home</button>
      <button onclick="loadDir('Download')">⬇ Downloads</button>
      <button onclick="loadDir('Movies')">🎬 Movies</button>
      <button onclick="loadDir('DCIM')">📷 DCIM / Photos</button>
      <button onclick="loadDir('Pictures')">🖼 Pictures</button>
      <button onclick="loadDir('Music')">🎵 Music</button>
      <button onclick="loadDir('Documents')">📄 Documents</button>
      ${if (allowUpload) """<button onclick="createFolder()">➕ New Folder</button>""" else ""}
    </div>
    <div class="send-row" style="margin-bottom:10px">
      <input id="searchBox" type="text" placeholder="Filter files in this folder..." oninput="renderFiles()" />
    </div>
    <div class="crumbs" id="crumbs">/Internal Storage</div>
    <div class="file-grid" id="fileGrid">
      <div class="empty">Loading files...</div>
    </div>
  </section>
</div>

<!-- Preview / Stream Modal -->
<div class="modal" id="modal">
  <div class="modal-box">
    <div class="modal-top">
      <strong id="modalTitle" style="font-size:17px;overflow:hidden;text-overflow:ellipsis;white-space:nowrap">Preview</strong>
      <div style="display:flex;gap:8px">
        <a class="btn primary" id="modalDownload" href="#" download>⬇ Download</a>
        <button class="danger" onclick="closeModal()">✕ Close</button>
      </div>
    </div>
    <div class="modal-body" id="modalBody"></div>
  </div>
</div>

<div class="toast" id="toast"></div>

<script>
let currentPath = '';
let showHidden = false;
let lastLinksSignature = '';

function scrollToId(id){ document.getElementById(id).scrollIntoView({behavior:'smooth'}); }
function toast(msg){
  const el = document.getElementById('toast');
  el.textContent = msg; el.style.display = 'block';
  clearTimeout(window._t); window._t = setTimeout(() => el.style.display='none', 2600);
}
function fmtSize(b){
  if (b < 0) return '';
  if (b < 1024) return b + ' B';
  const u = ['KB','MB','GB','TB'];
  let i = -1; let v = b;
  do { v /= 1024; i++; } while (v >= 1024 && i < u.length-1);
  return v.toFixed(2) + ' ' + u[i];
}
function esc(s){
  return String(s).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
}
function toggleHidden(){
  showHidden = !showHidden;
  document.getElementById('hiddenBtn').textContent = showHidden ? '👁 Hidden: ON' : '👁 Hidden: OFF';
  loadDir(currentPath);
}
function goUp(){
  if (!currentPath) return;
  const parts = currentPath.split('/').filter(Boolean);
  parts.pop();
  loadDir(parts.join('/'));
}

async function loadLinks(){
  try{
    const res = await fetch('/api/links');
    if (res.status === 401) { location.reload(); return; }
    const data = await res.json();
    const sig = JSON.stringify(data.map(x => x.id));
    if (sig === lastLinksSignature) return;
    lastLinksSignature = sig;
    const list = document.getElementById('linksList');
    if (!data.length){
      list.innerHTML = '<div class="empty">No links yet. Paste or share any link on your phone in the TV Share tab and it will appear right here!</div>';
      return;
    }
    window._links = data;
    list.innerHTML = data.map((item, idx) => {
      const time = new Date(item.timestamp).toLocaleTimeString([], {hour:'2-digit', minute:'2-digit'});
      const safe = esc(item.content);
      const safeHref = /^https?:\/\//i.test(item.content) ? safe : '';
      const badge = item.sender === 'TV' ? '📺 From TV' : '📱 From Phone';
      return '<div class="link-card">'
        + '<div class="link-meta"><span>' + badge + '</span><span>' + time + '</span></div>'
        + '<div class="link-text">' + safe + '</div>'
        + '<div class="link-actions">'
        + (item.isUrl && safeHref ? '<a class="btn primary" href="' + safeHref + '" target="_blank" rel="noopener">▶ Open Link</a>' : '')
        + '<button onclick="copyLink(' + idx + ')">📋 Copy</button>'
        + '<button class="danger" onclick="deleteLinkByIdx(' + idx + ')">🗑 Remove</button>'
        + '</div></div>';
    }).join('');
  }catch(e){
    document.getElementById('syncInfo').textContent = 'Reconnecting...';
  }
}

function copyLink(idx){
  const item = (window._links || [])[idx];
  if (item) copyText(item.content);
}
function deleteLinkByIdx(idx){
  const item = (window._links || [])[idx];
  if (item) deleteLink(item.id);
}

async function sendFromTv(){
  const input = document.getElementById('tvInput');
  const content = input.value.trim();
  if (!content) return;
  const res = await fetch('/api/links', {
    method:'POST',
    headers:{'Content-Type':'application/json'},
    body: JSON.stringify({content, sender:'TV'})
  });
  if (res.ok){
    input.value = '';
    lastLinksSignature = '';
    toast('Sent to your phone!');
    loadLinks();
  }
}

async function deleteLink(id){
  await fetch('/api/links?id=' + encodeURIComponent(id), {method:'DELETE'});
  lastLinksSignature = '';
  loadLinks();
}

function copyText(text){
  if (navigator.clipboard && window.isSecureContext){
    navigator.clipboard.writeText(text).then(() => toast('Copied!')).catch(() => fallbackCopy(text));
  } else {
    fallbackCopy(text);
  }
}
function fallbackCopy(text){
  const ta = document.createElement('textarea');
  ta.value = text; document.body.appendChild(ta); ta.select();
  try { document.execCommand('copy'); toast('Copied!'); } catch(e){ toast('Select text manually to copy'); }
  document.body.removeChild(ta);
}

function iconFor(entry){
  if (entry.isDir) return '📁';
  const ext = (entry.name.split('.').pop() || '').toLowerCase();
  if (['mp4','mkv','webm','mov','avi','m4v','3gp'].includes(ext)) return '🎬';
  if (['mp3','wav','flac','m4a','ogg','aac','opus'].includes(ext)) return '🎵';
  if (['jpg','jpeg','png','webp','gif','bmp'].includes(ext)) return '🖼';
  if (['zip','tar','gz','rar','7z'].includes(ext)) return '🗜';
  if (['apk'].includes(ext)) return '📦';
  if (['pdf'].includes(ext)) return '📕';
  if (['txt','md','json','log','xml','kt','java','py','js','html','csv'].includes(ext)) return '📝';
  return '📄';
}

let currentItems = [];
let lastPushId = '';

async function loadDir(relPath){
  currentPath = relPath;
  document.getElementById('crumbs').textContent = '/Internal Storage' + (relPath ? '/' + relPath : '');
  const grid = document.getElementById('fileGrid');
  grid.innerHTML = '<div class="empty">Loading...</div>';
  try{
    const res = await fetch('/api/list?path=' + encodeURIComponent(relPath) + '&hidden=' + (showHidden ? '1' : '0'));
    if (res.status === 401) { location.reload(); return; }
    if (!res.ok){ grid.innerHTML = '<div class="empty">Folder unavailable or restricted.</div>'; return; }
    currentItems = await res.json();
    renderFiles();
  }catch(e){
    grid.innerHTML = '<div class="empty">Could not reach phone server.</div>';
  }
}

function renderFiles(){
  const q = (document.getElementById('searchBox')?.value || '').trim().toLowerCase();
  const items = q ? currentItems.filter(f => f.name.toLowerCase().includes(q)) : currentItems;
  const grid = document.getElementById('fileGrid');
  if (!items.length){ grid.innerHTML = '<div class="empty">' + (q ? 'No matching files.' : 'This folder is empty.') + '</div>'; return; }
  grid.innerHTML = '';
  for (const f of items){
    const btn = document.createElement('button');
    btn.className = 'file-item';
    const rel = f.relPath;
    btn.innerHTML = '<span class="ico">' + iconFor(f) + '</span>'
      + '<span class="name">' + esc(f.name) + '</span>'
      + '<span class="meta">' + (f.isDir ? 'Folder' : fmtSize(f.size))
      + (f.isHidden ? ' · <span class="hidden-badge">HIDDEN</span>' : '') + '</span>';
    btn.onclick = () => f.isDir ? loadDir(rel) : openFile(f);
    grid.appendChild(btn);
  }
}

async function createFolder(){
  const name = prompt('New folder name:');
  if (!name || !name.trim()) return;
  const res = await fetch('/api/mkdir', {
    method:'POST',
    headers:{'Content-Type':'application/json'},
    body: JSON.stringify({path: currentPath, name: name.trim()})
  });
  if (res.ok){ toast('Folder created!'); loadDir(currentPath); }
  else { toast('Could not create folder.'); }
}

async function pollNowPlaying(){
  try{
    const res = await fetch('/api/tv/now-playing');
    if (!res.ok) return;
    const np = await res.json();
    if (np && np.id && np.id !== lastPushId){
      lastPushId = np.id;
      toast('Playing from Phone: ' + np.title);
      openDirectUrl(np.url, np.title);
    }
  }catch(e){}
}

function openDirectUrl(url, title){
  document.getElementById('modalTitle').textContent = title;
  document.getElementById('modalDownload').href = url + (url.includes('?') ? '&' : '?') + 'download=1';
  const body = document.getElementById('modalBody');
  const ext = (title.split('.').pop() || '').toLowerCase();
  if (['mp4','mkv','webm','mov','m4v','3gp'].includes(ext)){
    body.innerHTML = '<div style="width:100%;display:flex;flex-direction:column;gap:12px;align-items:center">'
      + '<video id="ovPlayer" controls autoplay playsinline preload="metadata" src="' + url + '"></video>'
      + '<div id="vidWarn" style="display:none;background:#1e293b;border:1px solid #fbbf24;color:#fde68a;padding:12px 16px;border-radius:12px;font-size:14px;text-align:center">'
      + 'Browser could not decode this format directly (common for MKV/HEVC/AC3). Download it or play in VLC / TV Media Player.'
      + '</div></div>';
    const v = document.getElementById('ovPlayer');
    if (v) v.onerror = () => { const w = document.getElementById('vidWarn'); if (w) w.style.display = 'block'; };
  } else if (['mp3','wav','flac','m4a','ogg','aac','opus'].includes(ext)){
    body.innerHTML = '<audio controls autoplay preload="metadata" src="' + url + '"></audio>';
  } else if (['jpg','jpeg','png','webp','gif','bmp'].includes(ext)){
    body.innerHTML = '<img class="preview" src="' + url + '" alt="' + esc(title) + '">';
  } else {
    body.innerHTML = '<div class="empty"><a class="btn primary" href="' + url + '">Open / Download ' + esc(title) + '</a></div>';
  }
  document.getElementById('modal').classList.add('open');
}

async function openFile(f){
  const url = '/api/file?path=' + encodeURIComponent(f.relPath);
  const dlUrl = url + '&download=1';
  document.getElementById('modalTitle').textContent = f.name;
  document.getElementById('modalDownload').href = dlUrl;
  const body = document.getElementById('modalBody');
  const ext = (f.name.split('.').pop() || '').toLowerCase();
  if (['mp4','mkv','webm','mov','m4v','3gp'].includes(ext)){
    body.innerHTML = '<div style="width:100%;display:flex;flex-direction:column;gap:12px;align-items:center">'
      + '<video id="ovPlayer" controls autoplay playsinline preload="metadata" src="' + url + '"></video>'
      + '<div id="vidWarn" style="display:none;background:#1e293b;border:1px solid #fbbf24;color:#fde68a;padding:12px 16px;border-radius:12px;font-size:14px;text-align:center">'
      + 'This browser could not decode this video format/codec directly (common for MKV/HEVC/AC3). '
      + 'Use Download or open the direct URL in VLC / TV Media Player:<br><br>'
      + '<a class="btn primary" href="' + dlUrl + '">⬇ Download Video</a> '
      + '<button onclick="copyText(location.origin + \'' + url + '\')">📋 Copy Stream URL</button>'
      + '</div></div>';
    const v = document.getElementById('ovPlayer');
    if (v) v.onerror = () => { const w = document.getElementById('vidWarn'); if (w) w.style.display = 'block'; };
  } else if (['mp3','wav','flac','m4a','ogg','aac','opus'].includes(ext)){
    body.innerHTML = '<audio controls autoplay preload="metadata" src="' + url + '"></audio>';
  } else if (['jpg','jpeg','png','webp','gif','bmp'].includes(ext)){
    body.innerHTML = '<img class="preview" src="' + url + '" alt="' + esc(f.name) + '">';
  } else if (['txt','md','json','log','xml','kt','java','py','js','html','css','csv','ini','conf','nomedia','sh','prop'].includes(ext)){
    body.innerHTML = '<pre class="txt">Loading text...</pre>';
    const txt = await (await fetch(url)).text();
    body.innerHTML = '<pre class="txt">' + esc(txt.slice(0, 120000)) + '</pre>';
  } else if (ext === 'pdf'){
    body.innerHTML = '<iframe src="' + url + '" style="width:100%;height:70vh;border:0;border-radius:12px;background:#fff"></iframe>';
  } else {
    body.innerHTML = '<div class="empty">Preview not available for .' + esc(ext) + ' files.<br><br><a class="btn primary" href="' + dlUrl + '">⬇ Download ' + esc(f.name) + '</a></div>';
  }
  document.getElementById('modal').classList.add('open');
}

function closeModal(){
  const v = document.getElementById('ovPlayer');
  if (v) { try { v.pause(); v.removeAttribute('src'); v.load(); } catch(e){} }
  document.getElementById('modal').classList.remove('open');
  document.getElementById('modalBody').innerHTML = '';
}
document.addEventListener('keydown', e => { if (e.key === 'Escape') closeModal(); });

async function uploadFile(file){
  if (!file) return;
  toast('Uploading ' + file.name + '...');
  const res = await fetch('/api/upload?path=' + encodeURIComponent(currentPath), {
    method: 'POST',
    headers: {'X-Filename': encodeURIComponent(file.name)},
    body: file
  });
  if (res.ok){
    toast('Uploaded ' + file.name + '!');
    loadDir(currentPath);
  } else {
    toast('Upload failed.');
  }
}

loadLinks();
loadDir('');
setInterval(loadLinks, 2000);
setInterval(pollNowPlaying, 2000);
</script>
</body>
</html>
""".trimIndent()
}
