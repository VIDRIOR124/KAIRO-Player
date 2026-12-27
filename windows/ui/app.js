// ═══════════════════════════════════════════════════════════════════════
// KAIRO Player Native UI — OLED + Liquid Glass + 100% SVG + Up Next
// ═══════════════════════════════════════════════════════════════════════

const $ = (id) => document.getElementById(id);

// Registrar variables de animación como NO heredables para evitar invalidar subárboles en Blink
if (typeof CSS !== 'undefined' && typeof CSS.registerProperty === 'function') {
  ['--wp', '--wy', '--ws', '--d-op', '--d-sc', '--d-ty', '--d-gl', '--b-scale'].forEach((name) => {
    try { CSS.registerProperty({ name, syntax: '*', inherits: false }); } catch (_) {}
  });
}
const api = async (url, method = 'GET', body = null) => {
  const opts = { method, headers: {} };
  if (body !== null) {
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify(body);
  }
  const r = await fetch(url, opts);
  return r.json();
};

const SVG = {
  play: '<svg viewBox="0 0 24 24"><path fill="currentColor" stroke="none" d="M8 5v14l11-7z"/></svg>',
  heart: '<svg viewBox="0 0 24 24"><path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"/></svg>',
  queueAdd: '<svg viewBox="0 0 24 24"><line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/></svg>',
  plAdd: '<svg viewBox="0 0 24 24"><line x1="3" y1="6" x2="15" y2="6"/><line x1="3" y1="12" x2="15" y2="12"/><line x1="3" y1="18" x2="11" y2="18"/><line x1="18" y1="14" x2="18" y2="20"/><line x1="15" y1="17" x2="21" y2="17"/></svg>',
  trash: '<svg viewBox="0 0 24 24"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6M14 11v6"/></svg>',
  back: '<svg viewBox="0 0 24 24"><polyline points="15 18 9 12 15 6"/></svg>',
  folder: '<svg viewBox="0 0 24 24"><path d="M22 19a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h5l2 3h9a2 2 0 0 1 2 2z"/></svg>',
  grid: '<svg viewBox="0 0 24 24"><rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/></svg>',
  list: '<svg viewBox="0 0 24 24"><line x1="8" y1="6" x2="21" y2="6"/><line x1="8" y1="12" x2="21" y2="12"/><line x1="8" y1="18" x2="21" y2="18"/><line x1="3" y1="6" x2="3.01" y2="6"/><line x1="3" y1="12" x2="3.01" y2="12"/><line x1="3" y1="18" x2="3.01" y2="18"/></svg>',
  note: '<svg class="art-note" viewBox="0 0 24 24"><path d="M9 18V5l12-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="18" cy="16" r="3"/></svg>',
  search: '<svg viewBox="0 0 24 24"><circle cx="11" cy="11" r="7"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>',
  download: '<svg viewBox="0 0 24 24"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>',
  check: '<svg viewBox="0 0 24 24"><polyline points="20 6 9 17 4 12"/></svg>',
  close: '<svg viewBox="0 0 24 24"><line x1="18" y1="6" x2="6" y2="18"/><line x1="6" y1="6" x2="18" y2="18"/></svg>'
};

const state = {
  view: 'home',
  drilldown: null, // { title, tracks, folderFilter }
  collectionFilter: '',
  songsGridMode: true, // Vista grilla estilo Android por defecto (con toggle a lista)
  rightMode: 'lyrics',
  rightOpen: true,
  npMode: 'lyrics', // 'album' (Solo Álbum en Grande) | 'lyrics' | 'queue'
  searchQuery: '',
  queueSearch: '',
  tracks: [],
  tracksById: new Map(),
  libraryTotal: 0,
  _libLoadGen: 0,
  _vScrollCleanup: null,
  _searchReqId: 0,
  _searchTimer: 0,
  bootstrap: null,
  status: null,
  repoItems: [],
  remoteLib: [],
  remoteLibQuery: '',
  remoteLibTab: 'albums', // 'songs' | 'albums' | 'artists' | 'hires'
  remoteLibDrill: null,   // { kind: 'album'|'artist', name: string, tracks: [] }
  radioStations: [],
  radioFavorites: [],
  radioCountry: 'Mexico',
  radioTag: 'all',
  radioQuery: '',
  radioLoading: false,
  radioShowAdd: false,
  browsePeer: null,
  remoteLibQuery: '',
  remoteDownloads: {},
  remoteStreamingId: '',
  _remoteSearchTimer: 0,
  lastLibraryVersion: -1,
  lastLyricsKey: '',
  lastQueueKey: '',
  lastActiveLyricIdx: -1,
  lastArtKey: '',
  cachedBackdropKey: '',
  cachedBackdropUrl: '',
  polling: false,
  lastPillTitle: '',
  lastPillArtist: '',
  lastPillRatio: -1,
  lastVol: -1,
  waveformEnabled: localStorage.getItem('hifi_waveform') !== '0',
  waveTarget: new Float32Array(64),
  waveSmooth: new Float32Array(64),
  waveRaf: 0,
  wavePollTimer: 0,
  waveFetching: false,
  npSeeking: false,
  compactMode: false,
  fullscreenMode: false,
  dynamicAccent: localStorage.getItem('hifi_dyn_accent') === '1',
  lyricsStyle: localStorage.getItem('hifi_lyrics_style') || 'dynamic',
  obiMode: localStorage.getItem('hifi_obi_mode') || (localStorage.getItem('hifi_show_obi') === '1' ? 'all' : 'masters'),
  dacTab: localStorage.getItem('hifi_dac_tab') || 'audio',
  hideMonitorDevices: localStorage.getItem('hifi_hide_hdmi') === '1',
  eqRangeDb: Number(localStorage.getItem('hifi_eq_range') || '16'),
  eqSoloBand: -1,
  eqAutoGain: localStorage.getItem('hifi_eq_autogain') === '1',
  genreHygiene: 'all',
  genreRawMode: false,
  songsHiResOnly: false,
  studioLock: false,
  trackEnvelope: [],
  lastDynAccent: '',
  dynC1: '160, 80, 140',
  dynC2: '80, 120, 200',
  waveSettled: false,
  lyricCache: new WeakMap(),
  lyricRO: null,
  sseConnected: false,
  sseSource: null
};

function applyVisualPrefs() {
  document.body.classList.toggle('lyrics-basic', state.lyricsStyle === 'basic');
  const om = state.obiMode || 'masters';
  document.body.classList.toggle('obi-off', om === 'off');
  document.body.classList.toggle('obi-masters', om === 'masters');
  document.body.classList.remove('hide-obi');
}

// Conversión perceptual sRGB -> OKLCH con zona de exclusión semántica (evita choque con Bit-Perfect/DSD/LIVE)
function rgbToOklchHex(r, g, b, targetL = 0.76, targetC = 0.13) {
  const lin = (v) => {
    const x = v / 255;
    return x <= 0.04045 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
  };
  const lr = lin(r), lg = lin(g), lb = lin(b);
  const l = Math.cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb);
  const m = Math.cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb);
  const s = Math.cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb);
  const a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
  const okb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
  let H = (Math.atan2(okb, a) * 180) / Math.PI;
  if (H < 0) H += 360;
  // Zona de exclusión semántica: rojo LIVE (18-38°), dorado DSD (78-102°), verde Bit-Perfect (135-165°)
  if (H >= 18 && H <= 38) H = H < 28 ? 12 : 44;
  else if (H >= 78 && H <= 102) H = H < 90 ? 72 : 110;
  else if (H >= 135 && H <= 165) H = H < 150 ? 126 : 174;
  const rad = (H * Math.PI) / 180;
  const na = targetC * Math.cos(rad);
  const nb = targetC * Math.sin(rad);
  const l_ = Math.pow(targetL + 0.3963377774 * na + 0.2158037573 * nb, 3);
  const m_ = Math.pow(targetL - 0.1055613458 * na - 0.0638541728 * nb, 3);
  const s_ = Math.pow(targetL - 0.0894841775 * na - 1.2914855480 * nb, 3);
  const enc = (c) => {
    const cl = Math.max(0, Math.min(1, c));
    const v = cl <= 0.0031308 ? 12.92 * cl : 1.055 * Math.pow(cl, 1 / 2.4) - 0.055;
    return Math.round(Math.max(0, Math.min(1, v)) * 255).toString(16).padStart(2, '0');
  };
  const rr = +4.0767416621 * l_ - 3.3077115913 * m_ + 0.2309699292 * s_;
  const gg = -1.2684380046 * l_ + 2.6097574011 * m_ - 0.3413193965 * s_;
  const bb = -0.0041960863 * l_ - 0.7034186147 * m_ + 1.7076147010 * s_;
  return `#${enc(rr)}${enc(gg)}${enc(bb)}`;
}

function rgbToVibrantAccent(r, g, b) {
  return rgbToOklchHex(r, g, b, 0.76, 0.13);
}

function applyDynamicAccent(color) {
  if (color) state.lastDynAccent = color;
  if (state.dynamicAccent && state.lastDynAccent) {
    document.documentElement.style.setProperty('--crimson', state.lastDynAccent);
  } else {
    document.documentElement.style.removeProperty('--crimson');
  }
}

// Extrae los 2 colores dominantes de la carátula en tiempo real (efecto Android)
function extractCoverPalette(imgEl) {
  try {
    const c = document.createElement('canvas');
    c.width = 24; c.height = 24;
    const ctx = c.getContext('2d', { willReadFrequently: true });
    ctx.drawImage(imgEl, 0, 0, 24, 24);
    const data = ctx.getImageData(0, 0, 24, 24).data;

    let best1 = { score: -1, r: 120, g: 44, b: 96 };
    let best2 = { score: -1, r: 48, g: 30, b: 86 };
    let rSum = 0, gSum = 0, bSum = 0, cnt = 0;

    for (let i = 0; i < data.length; i += 4) {
      const r = data[i], g = data[i + 1], b = data[i + 2];
      const max = Math.max(r, g, b), min = Math.min(r, g, b);
      const lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
      const sat = max > 0 ? (max - min) / max : 0;
      if (lum > 0.08 && lum < 0.90) {
        rSum += r; gSum += g; bSum += b; cnt++;
      }
      const score = sat * 1.65 + (1 - Math.abs(lum - 0.48)) * 0.9;
      if (lum > 0.12 && lum < 0.85 && score > best1.score) {
        best1 = { score, r, g, b };
      }
    }
    // Buscar segundo color suficientemente distinto al primero
    for (let i = 0; i < data.length; i += 4) {
      const r = data[i], g = data[i + 1], b = data[i + 2];
      const max = Math.max(r, g, b), min = Math.min(r, g, b);
      const lum = (0.299 * r + 0.587 * g + 0.114 * b) / 255;
      const sat = max > 0 ? (max - min) / max : 0;
      const dist = Math.abs(r - best1.r) + Math.abs(g - best1.g) + Math.abs(b - best1.b);
      const score = sat * 1.3 + (dist / 765) * 1.4 + (1 - Math.abs(lum - 0.42)) * 0.6;
      if (lum > 0.10 && lum < 0.82 && dist > 65 && score > best2.score) {
        best2 = { score, r, g, b };
      }
    }

    const boost = (r, g, b, mult = 1.0) => {
      const rr = Math.min(235, Math.max(28, Math.round(r * mult)));
      const gg = Math.min(235, Math.max(24, Math.round(g * mult)));
      const bb = Math.min(235, Math.max(32, Math.round(b * mult)));
      return `${rr}, ${gg}, ${bb}`;
    };

    const c1 = best1.score > 0.4
      ? boost(best1.r, best1.g, best1.b, 1.05)
      : (cnt > 0 ? boost(rSum / cnt, gSum / cnt, bSum / cnt, 1.1) : '112, 42, 92');
    const c2 = best2.score > 0.4
      ? boost(best2.r, best2.g, best2.b, 0.85)
      : boost(best1.r * 0.6, best1.g * 0.55, best1.b * 0.85, 0.9);

    state.dynC1 = c1;
    state.dynC2 = c2;
    document.documentElement.style.setProperty('--dyn-c1', c1);
    document.documentElement.style.setProperty('--dyn-c2', c2);

    const [ar, ag, ab] = c1.split(',').map((v) => Number(v.trim()));
    if (!Number.isNaN(ar)) applyDynamicAccent(rgbToVibrantAccent(ar, ag, ab));
  } catch (_) { }
}

// Pre-difumina la portada una sola vez en un canvas 128×128 (en vez de blur(78px) 3200×1800 en GPU)
let _backdropCanvas = null;
function buildBlurredBackdropUrl(imgEl, cacheKey) {
  if (cacheKey && state.cachedBackdropKey === cacheKey && state.cachedBackdropUrl) {
    return state.cachedBackdropUrl;
  }
  try {
    if (!_backdropCanvas) {
      _backdropCanvas = document.createElement('canvas');
      _backdropCanvas.width = 128;
      _backdropCanvas.height = 128;
    }
    const ctx = _backdropCanvas.getContext('2d');
    if (!ctx) return '';
    ctx.clearRect(0, 0, 128, 128);
    ctx.save();
    ctx.filter = 'blur(5px) saturate(1.15)';
    // Margen exterior para evitar bordes oscuros por el kernel Gaussiano
    ctx.drawImage(imgEl, -16, -16, 160, 160);
    ctx.restore();
    const url = _backdropCanvas.toDataURL('image/jpeg', 0.82);
    state.cachedBackdropKey = cacheKey || '';
    state.cachedBackdropUrl = url;
    return url;
  } catch (_) {
    return '';
  }
}

const EQ_PRESETS = {
  'Flat (Bit-Perfect)': [0.0, [0, 0, 0, 0, 0, 0, 0, 0, 0, 0]],
  'Harman IEM Target': [-3.0, [3, 2.5, 1, -0.5, 0, 0.5, 1.5, 2.5, 1.5, 0.5]],
  'Audiophile Warm': [-2.5, [2.5, 2, 1.5, 0.5, 0, -0.5, -0.5, 0, 0.5, 1]],
  'Vocal Clarity': [-2.0, [-1, -0.5, 0, 0.5, 1.5, 2, 2, 1, 0.5, 0]],
  'Sub-Bass Boost': [-4.5, [4.5, 3.5, 1.5, 0, 0, 0, 0, 0.5, 1, 1]],
  'Studio Reference': [-1.0, [0.5, 0.5, 0, 0, 0, 0, 0.5, 1, 1, 0.5]]
};

let toastTimer = null;
function toast(msg) {
  const el = $('toast');
  el.textContent = msg;
  el.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.add('hidden'), 2400);
}

function fmtMs(ms, padMin = false) {
  if (!ms || ms <= 0) return padMin ? '00:00' : '0:00';
  const s = Math.floor(ms / 1000);
  const m = Math.floor(s / 60);
  const mStr = padMin ? String(m).padStart(2, '0') : String(m);
  return `${mStr}:${String(s % 60).padStart(2, '0')}`;
}

function esc(s) {
  return String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function artUrl(trackId, isRemote = false, fullRes = false, peerId = '') {
  if (!trackId) return '';
  if (isRemote) {
    const pq = peerId ? `&peerId=${encodeURIComponent(peerId)}` : '';
    return `/api/connect/remote-track-art?id=${encodeURIComponent(trackId)}${pq}`;
  }
  return fullRes
    ? `/api/track-art?id=${encodeURIComponent(trackId)}`
    : `/api/track-art?id=${encodeURIComponent(trackId)}&thumb=1`;
}

function badgeClassAndText(track) {
  if (track.isDsd || track.isSacdIso) return ['dsd', track.qualityBadge || 'DSD'];
  if (track.qualityTier === 'HIRES') return ['hr', 'HR'];
  if (track.qualityTier === 'LOSSLESS') return ['sq', 'SQ'];
  return ['', (track.extension || 'STD').toUpperCase()];
}

function tracksInFolder(folderPath) {
  const norm = folderPath.toLowerCase().replace(/\\+$/, '') + '\\';
  return state.tracks.filter((t) => t.filePath.toLowerCase().startsWith(norm));
}

// ── Inicialización ────────────────────────────────────────────────────

async function init() {
  bindChromeAndControls();
  await loadAllData();
  renderMain();
  await pollStatus();
  connectEventStream();
  // Fallback ligero solo si SSE no está conectado (0 req/s en operación normal)
  setInterval(() => { if (!state.sseConnected) pollStatus(); }, 500);
  // Registro local de escucha Hi-Fi (1s tick, cero telemetría externa)
  setInterval(() => {
    const eff = getEffectivePlayback();
    if (eff && window.KairoStudio) {
      window.KairoStudio.Archive.tick(eff);
      if (window.KairoStudio.isCollectorOpen()) window.KairoStudio.updateCollectorDeck(eff);
    }
  }, 1000);
}

function connectEventStream() {
  if (typeof EventSource === 'undefined' || state.sseSource) return;
  try {
    const es = new EventSource('/api/events');
    state.sseSource = es;
    es.onopen = () => {
      state.sseConnected = true;
      const overlayOpen = !$('now-playing-overlay').classList.contains('np-closed');
      const want = !!state.waveformEnabled && overlayOpen && !document.hidden;
      api('/api/events/wave', 'POST', { enabled: want }).catch(() => {});
    };
    es.onerror = () => {
      state.sseConnected = false;
    };
    es.addEventListener('status', (e) => {
      try {
        const st = JSON.parse(e.data);
        applyStatusUpdate(st);
      } catch (_) {}
    });
    es.addEventListener('wave', (e) => {
      try {
        const w = JSON.parse(e.data);
        if (w && w.active && Array.isArray(w.samples)) {
          for (let i = 0; i < 64; i++) state.waveTarget[i] = w.samples[i] || 0;
          state.waveSettled = false;
          if (w.meters && window.KairoStudio) window.KairoStudio.VuController.updateMeters(w.meters);
        } else {
          state.waveTarget.fill(0);
          if (window.KairoStudio) window.KairoStudio.VuController.updateMeters({ rmsL: 0, rmsR: 0, peakL: 0, peakR: 0, phase: 1 });
        }
      } catch (_) {}
    });
  } catch (_) {
    state.sseConnected = false;
  }
}

async function loadAllData() {
  const gen = ++state._libLoadGen;
  const [boot, page] = await Promise.all([
    api('/api/bootstrap'),
    api('/api/library?paged=1&limit=250&offset=0')
  ]);
  if (gen !== state._libLoadGen) return;
  state.bootstrap = boot;
  const firstItems = Array.isArray(page) ? page : (page?.items || []);
  const total = Array.isArray(page) ? firstItems.length : (page?.total ?? firstItems.length);
  state.libraryTotal = total;
  setTracks(firstItems);
  if (state.drilldown?.folderFilter) {
    state.drilldown.tracks = tracksInFolder(state.drilldown.folderFilter);
  }
  const hasMore = !Array.isArray(page) && !!page?.hasMore;
  if (hasMore) {
    const MAX_PRELOAD = 25000;
    const CHUNK = 1000;
    const loadRest = async (offset) => {
      if (gen !== state._libLoadGen || offset >= MAX_PRELOAD) return;
      try {
        const next = await api(`/api/library?paged=1&limit=${CHUNK}&offset=${offset}`);
        if (gen !== state._libLoadGen) return;
        const items = next?.items || [];
        if (!items.length) return;
        state.libraryTotal = next.total ?? state.libraryTotal;
        for (const t of items) {
          if (!state.tracksById.has(t.id)) {
            state.tracks.push(t);
            state.tracksById.set(t.id, t);
          }
        }
        if (state.drilldown?.folderFilter) {
          state.drilldown.tracks = tracksInFolder(state.drilldown.folderFilter);
        }
        if (next.hasMore && state.tracks.length < MAX_PRELOAD) {
          setTimeout(() => loadRest(offset + items.length), 10);
        } else if (['home', 'songs', 'albums', 'artists', 'genres', 'composers', 'quality', 'folders', 'favorites', 'recent'].includes(state.view)) {
          renderMain();
        }
      } catch (_) {}
    };
    setTimeout(() => loadRest(firstItems.length), 15);
  }
}

function setTracks(list) {
  state.tracks = Array.isArray(list) ? list : [];
  state.tracksById = new Map(state.tracks.map((t) => [t.id, t]));
}

// ── Controles de ventana, sidebar y píldora ──────────────────────────

async function toggleCompactMode(force) {
  const next = (typeof force === 'boolean') ? force : !state.compactMode;
  state.compactMode = next;
  document.body.classList.toggle('compact-mode', next);
  try {
    await api('/api/window/compact', 'POST', { compact: next });
  } catch (_) { }
}
window.toggleCompactMode = toggleCompactMode;

function applyFullscreenUi(active) {
  state.fullscreenMode = !!active;
  document.body.classList.toggle('fullscreen-mode', state.fullscreenMode);
  const enterIcon = $('icon-fs-enter');
  const exitIcon = $('icon-fs-exit');
  const btn = $('btn-fullscreen');
  if (enterIcon) enterIcon.classList.toggle('hidden', state.fullscreenMode);
  if (exitIcon) exitIcon.classList.toggle('hidden', !state.fullscreenMode);
  if (btn) btn.title = state.fullscreenMode ? 'Salir de pantalla completa (F11 / Esc)' : 'Pantalla completa (F11)';
}
window.onFullscreenChanged = applyFullscreenUi;

async function toggleFullscreen() {
  try {
    await api('/api/window/fullscreen', 'POST');
  } catch (_) { }
}
window.toggleFullscreen = toggleFullscreen;

function bindChromeAndControls() {
  $('btn-compact').onclick = () => toggleCompactMode();
  const fsBtn = $('btn-fullscreen');
  if (fsBtn) fsBtn.onclick = () => toggleFullscreen();
  $('tb-status-pill').onclick = () => openSignalPathModal();
  $('np-quality-capsule').onclick = () => openSignalPathModal();
  $('btn-sp-vu')?.addEventListener('click', (e) => {
    e.stopPropagation();
    if (window.KairoStudio) {
      const on = window.KairoStudio.VuController.toggle();
      $('btn-sp-vu').classList.toggle('active', on);
      if (on && state.sseConnected) api('/api/events/wave', 'POST', { enabled: true }).catch(() => {});
    }
  });
  $('btn-sp-archive')?.addEventListener('click', (e) => {
    e.stopPropagation();
    if (window.KairoStudio) window.KairoStudio.Archive.openModal();
  });
  $('btn-studio-lock')?.addEventListener('click', (e) => {
    e.stopPropagation();
    state.studioLock = !state.studioLock;
    document.body.classList.toggle('studio-lock', state.studioLock);
    toast(state.studioLock ? 'Studio / Bit-Perfect Lock activado' : 'Studio Lock desactivado');
  });
  $('np-btn-booklet')?.addEventListener('click', () => {
    const tr = state.tracksById.get(state.status?.trackId);
    if (tr && window.KairoStudio) window.KairoStudio.openGatefoldModal(tr);
    else toast('Reproduce una pista local para ver su libreto y DR');
  });
  window.addEventListener('keydown', (e) => {
    if (e.key === 'Escape' && window.KairoStudio && window.KairoStudio.isCollectorOpen()) {
      window.KairoStudio.toggleCollectorDeck(null, false);
    }
  });
  $('content-scroll')?.addEventListener('scroll', (e) => {
    const scrolled = (e.currentTarget?.scrollTop || 0) > 12;
    $('main-area')?.classList.toggle('is-scrolled', scrolled);
  }, { passive: true });
  $('btn-min').onclick = () => api('/api/window/minimize', 'POST');
  $('btn-max').onclick = () => api('/api/window/maximize', 'POST');
  $('btn-close').onclick = () => api('/api/window/close', 'POST');
  $('tb-drag').addEventListener('mousedown', (e) => { if (e.button === 0) api('/api/window/drag', 'POST'); });
  $('tb-drag').addEventListener('dblclick', () => {
    if (state.compactMode) toggleCompactMode(false);
    else api('/api/window/maximize', 'POST');
  });

  $('mini-expand').onclick = () => toggleCompactMode(false);
  $('mini-prev').onclick = () => api('/api/prev', 'POST');
  $('mini-play').onclick = () => { if (!toggleBrowserRadio()) api('/api/toggle', 'POST'); };
  $('mini-next').onclick = () => api('/api/next', 'POST');
  $('mini-shuffle').onclick = async () => {
    const r = await api('/api/shuffle', 'POST');
    toast(r.shuffleMode === 'SMART' ? 'Aleatorio: Smart' : (r.shuffleMode === 'NORMAL' ? 'Aleatorio: Activado' : 'Aleatorio: Desactivado'));
    await pollStatus();
  };
  $('mini-repeat').onclick = async () => {
    const r = await api('/api/repeat', 'POST');
    toast(r.repeatMode === 'ONE' ? 'Repetir: Canción actual' : (r.repeatMode === 'ALL' ? 'Repetir: Cola completa' : 'Repetir: Desactivado'));
    await pollStatus();
  };
  $('mini-fav').onclick = async () => {
    const eff = getEffectivePlayback();
    if (!eff || eff.isRemote || !eff.trackId) return;
    const r = await api('/api/favorite', 'POST', { trackId: eff.trackId });
    if (r && r.favorites) state.favorites = new Set(r.favorites);
    await pollStatus();
  };
  {
    const mSeek = $('mini-seek');
    let mScrubbing = false;
    let mFrac = 0;
    const calcMiniFrac = (clientX) => {
      const rect = mSeek.getBoundingClientRect();
      return rect.width > 0 ? Math.max(0, Math.min(1, (clientX - rect.left) / rect.width)) : 0;
    };
    const updateMiniScrub = (frac) => {
      mFrac = frac;
      $('mini-seek-fill').style.transform = `scaleX(${frac})`;
      $('mini-seek-thumb').style.left = `${(frac * 100).toFixed(2)}%`;
      const eff = getEffectivePlayback();
      if (eff && eff.durationMs > 0) {
        $('mini-time').textContent = `${fmtMs(frac * eff.durationMs)} / ${fmtMs(eff.durationMs)}`;
      }
    };
    mSeek.addEventListener('pointerdown', (e) => {
      const eff = getEffectivePlayback();
      if (!eff || eff.durationMs <= 0) return;
      mScrubbing = true;
      mSeek.classList.add('scrubbing');
      mSeek.setPointerCapture(e.pointerId);
      updateMiniScrub(calcMiniFrac(e.clientX));
    });
    mSeek.addEventListener('pointermove', (e) => {
      if (!mScrubbing) return;
      updateMiniScrub(calcMiniFrac(e.clientX));
    });
    const finishMiniScrub = () => {
      if (!mScrubbing) return;
      mScrubbing = false;
      mSeek.classList.remove('scrubbing');
      const eff = getEffectivePlayback();
      if (eff && eff.durationMs > 0) {
        api('/api/seek', 'POST', { seconds: (mFrac * eff.durationMs) / 1000 });
      }
    };
    mSeek.addEventListener('pointerup', finishMiniScrub);
    mSeek.addEventListener('pointercancel', finishMiniScrub);
  }
  window.addEventListener('keydown', (e) => {
    const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
    if (tag === 'input' || tag === 'textarea') return;
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'm') {
      e.preventDefault();
      toggleCompactMode();
    } else if (e.key === 'F11') {
      e.preventDefault();
      toggleFullscreen();
    }
  });

  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.onclick = () => {
      state.view = btn.dataset.view;
      state.drilldown = null;
      state.collectionFilter = '';
      document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b === btn));
      renderMain();
      if (state.view === 'connect' && state.status?.controllingRemote) loadRemoteLibrary();
    };
  });

  $('btn-prev').onclick = () => api('/api/prev', 'POST');
  $('btn-play').onclick = () => { if (!toggleBrowserRadio()) api('/api/toggle', 'POST'); };
  $('btn-next').onclick = () => api('/api/next', 'POST');
  $('btn-pill-connect').onclick = () => {
    state.view = 'connect'; state.drilldown = null;
    document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === 'connect'));
    renderMain();
  };
  const spStrip = $('signal-path-strip');
  if (spStrip) {
    spStrip.onclick = () => openSignalPathModal();
  }
  $('btn-pill-lyrics').onclick = () => {
    if (state.rightOpen && state.rightMode === 'lyrics') state.rightOpen = false;
    else { state.rightOpen = true; state.rightMode = 'lyrics'; }
    updateRightPanelVisibility();
    if (state.rightOpen && state.rightMode === 'lyrics') {
      state.lastActiveLyricIdx = -999;
      state.lyricsUserScrollUntil = 0;
      ensureLyricsRaf();
    }
  };
  $('btn-pill-queue').onclick = () => {
    if (state.rightOpen && state.rightMode === 'queue') state.rightOpen = false;
    else { state.rightOpen = true; state.rightMode = 'queue'; }
    updateRightPanelVisibility();
    renderQueuePanels(true);
  };
  $('btn-pill-vol').onclick = (e) => {
    e.stopPropagation();
    $('volume-popover').classList.toggle('hidden');
  };
  document.addEventListener('click', (e) => {
    const pop = $('volume-popover');
    if (!pop.classList.contains('hidden') && !pop.contains(e.target) && !e.target.closest('#btn-pill-vol') && !e.target.closest('#np-btn-vol')) {
      pop.classList.add('hidden');
    }
  });

  const volTrack = $('vol-track');
  let volDragging = false;
  const setVolFromEvent = (e) => {
    const rect = volTrack.getBoundingClientRect();
    const frac = Math.max(0, Math.min(1, 1 - (e.clientY - rect.top) / rect.height));
    const pct = Math.round(frac * 100);
    $('vol-fill').style.height = `${pct}%`;
    $('vol-pct-label').textContent = String(pct);
    if (browserRadioAudio) browserRadioAudio.volume = pct / 100;
    api('/api/volume', 'POST', { percent: pct });
  };
  volTrack.addEventListener('mousedown', (e) => { volDragging = true; setVolFromEvent(e); });
  window.addEventListener('mousemove', (e) => { if (volDragging) setVolFromEvent(e); });
  window.addEventListener('mouseup', () => { volDragging = false; });
  $('vol-mute-btn').onclick = () => api('/api/mute', 'POST');

  $('pill-seekbar').addEventListener('click', (e) => {
    e.stopPropagation();
    const eff = getEffectivePlayback();
    if (!eff || eff.durationMs <= 100) return;
    const rect = e.currentTarget.getBoundingClientRect();
    const frac = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width));
    api('/api/seek', 'POST', { seconds: (frac * eff.durationMs) / 1000 });
  });

  const openNowPlaying = () => {
    $('now-playing-overlay').classList.remove('np-closed');
    applyNpModeUi();
    syncNowPlayingOverlay();
    renderQueuePanels(true);
    state.lastActiveLyricIdx = -999;
    state.lyricsUserScrollUntil = 0;
    updateWaveformLifecycle();
    ensureLyricsRaf();
  };
  const closeNowPlaying = () => {
    $('now-playing-overlay').classList.add('np-closed');
    $('volume-popover').classList.add('hidden');
    updateWaveformLifecycle();
  };
  const setNpMode = (mode) => {
    state.npMode = mode;
    applyNpModeUi();
    if (mode === 'queue') renderQueuePanels(true);
    if (mode === 'lyrics') {
      state.lastActiveLyricIdx = -999;
      state.lyricsUserScrollUntil = 0;
      ensureLyricsRaf();
    }
  };

  $('pill-track-area').onclick = openNowPlaying;
  $('np-close').onclick = closeNowPlaying;
  $('np-wave-toggle').onclick = () => {
    state.waveformEnabled = !state.waveformEnabled;
    localStorage.setItem('hifi_waveform', state.waveformEnabled ? '1' : '0');
    updateWaveformLifecycle();
    toast(state.waveformEnabled ? 'Waveform activado' : 'Waveform desactivado');
  };
  $('np-prev').onclick = () => api('/api/prev', 'POST');
  $('np-play').onclick = () => { if (!toggleBrowserRadio()) api('/api/toggle', 'POST'); };
  $('np-next').onclick = () => api('/api/next', 'POST');
  $('np-shuffle').onclick = async () => {
    const r = await api('/api/shuffle', 'POST');
    toast(r.shuffleMode === 'SMART' ? 'Aleatorio: Smart' : (r.shuffleMode === 'NORMAL' ? 'Aleatorio: Activado' : 'Aleatorio: Desactivado'));
    await pollStatus();
    renderQueuePanels(true);
  };
  $('np-repeat').onclick = async () => {
    const r = await api('/api/repeat', 'POST');
    toast(r.repeatMode === 'ONE' ? 'Repetir: Canción actual' : (r.repeatMode === 'ALL' ? 'Repetir: Cola completa' : 'Repetir: Desactivado'));
    await pollStatus();
  };
  $('np-fav-btn').onclick = async () => {
    const eff = getEffectivePlayback();
    if (!eff || eff.isRemote || !eff.trackId) return;
    const r = await api('/api/favorite', 'POST', { trackId: eff.trackId });
    state.bootstrap.collections = r.collections;
    syncNowPlayingOverlay();
    toast(r.added ? 'Añadida a Favoritos' : 'Quitada de Favoritos');
  };

  // Scrubber estilo Android / Apple Music (pista ancha + barra vertical blanca)
  const scrubber = $('np-scrubber');
  const loupe = $('np-loupe');
  const loupeTime = $('np-loupe-time');
  const drawScrubWaveform = () => {
    const wc = $('np-scrub-wave');
    if (!wc) return;
    const env = state.trackEnvelope || [];
    const ctx = wc.getContext('2d');
    const W = wc.width, H = wc.height;
    ctx.clearRect(0, 0, W, H);
    if (!env.length) return;
    ctx.fillStyle = '#b0b4bf';
    const step = W / env.length;
    for (let i = 0; i < env.length; i++) {
      const h = Math.max(2, env[i] * H);
      ctx.fillRect(i * step, (H - h) / 2, Math.max(1, step - 1), h);
    }
  };
  state._drawScrubWaveform = drawScrubWaveform;
  const updateLoupe = (frac) => {
    if (!loupe) return;
    const eff = getEffectivePlayback();
    if (!eff || eff.durationMs <= 0) { loupe.classList.add('hidden'); return; }
    loupe.classList.remove('hidden');
    const ms = frac * eff.durationMs;
    if (loupeTime) {
      const sec = Math.floor(ms / 1000), tenth = Math.floor((ms % 1000) / 100);
      loupeTime.textContent = `${Math.floor(sec / 60)}:${String(sec % 60).padStart(2, '0')}.${tenth}`;
    }
    const lc = $('np-loupe-canvas');
    if (lc) {
      const ctx = lc.getContext('2d'), W = lc.width, H = lc.height;
      ctx.clearRect(0, 0, W, H);
      ctx.fillStyle = '#0d0e11'; ctx.fillRect(0, 0, W, H);
      const env = state.trackEnvelope || [];
      if (env.length) {
        const center = Math.floor(frac * env.length);
        const span = 18;
        const barW = W / (span * 2 + 1);
        for (let k = -span; k <= span; k++) {
          const idx = center + k;
          if (idx < 0 || idx >= env.length) continue;
          const bh = Math.max(2, env[idx] * (H - 6));
          ctx.fillStyle = k === 0 ? '#f26b3a' : '#8e93a0';
          ctx.fillRect((k + span) * barW + 1, (H - bh) / 2, Math.max(1, barW - 2), bh);
        }
      }
      ctx.fillStyle = '#f26b3a';
      ctx.fillRect(W / 2 - 1, 0, 2, H);
    }
  };
  let scrubFrac = 0;
  const applyScrubVisual = (frac) => {
    scrubFrac = Math.max(0, Math.min(1, frac));
    const pct = scrubFrac * 100;
    $('np-scrubber').style.setProperty('--pct', `${pct}%`);
    $('np-scrubber-fill').style.width = `${pct}%`;
    $('np-scrubber-thumb').style.left = `${pct}%`;
    const eff = getEffectivePlayback();
    if (eff && eff.durationMs > 0) {
      const curMs = scrubFrac * eff.durationMs;
      $('np-pos').textContent = fmtMs(curMs, true);
      $('np-rem').textContent = `-${fmtMs(Math.max(0, eff.durationMs - curMs), true)}`;
    }
    if (state.npSeeking) updateLoupe(scrubFrac);
  };
  const fracFromPointer = (e) => {
    const rect = scrubber.getBoundingClientRect();
    return rect.width > 0 ? (e.clientX - rect.left) / rect.width : 0;
  };
  scrubber.addEventListener('pointerdown', (e) => {
    state.npSeeking = true;
    scrubber.classList.add('dragging');
    scrubber.setPointerCapture(e.pointerId);
    applyScrubVisual(fracFromPointer(e));
  });
  scrubber.addEventListener('pointermove', (e) => {
    if (!state.npSeeking) return;
    applyScrubVisual(fracFromPointer(e));
  });
  const finishScrub = () => {
    if (!state.npSeeking) return;
    state.npSeeking = false;
    scrubber.classList.remove('dragging');
    if (loupe) loupe.classList.add('hidden');
    const eff = getEffectivePlayback();
    if (eff && eff.durationMs > 0) {
      api('/api/seek', 'POST', { seconds: scrubFrac * (eff.durationMs / 1000) });
    }
  };
  scrubber.addEventListener('pointerup', finishScrub);
  scrubber.addEventListener('pointercancel', finishScrub);

  // Selector superior + botones inferiores estilo Android (Solo Álbum | Letras | A continuación)
  const rpToggle = $('btn-toggle-right-panel');
  if (rpToggle) {
    rpToggle.onclick = (e) => {
      e.stopPropagation();
      state.rightOpen = !state.rightOpen;
      localStorage.setItem('hifi_right_open', state.rightOpen ? '1' : '0');
      updateRightPanelVisibility();
      if (state.rightOpen && state.rightMode === 'lyrics') {
        state.lastActiveLyricIdx = -999;
        ensureLyricsRaf();
      } else if (state.rightOpen && state.rightMode === 'queue') {
        renderQueuePanels(true);
      }
    };
  }
  $('np-mode-album')?.addEventListener('click', () => setNpMode('album'));
  $('np-mode-lyrics')?.addEventListener('click', () => setNpMode('lyrics'));
  $('np-mode-queue')?.addEventListener('click', () => setNpMode('queue'));
  $('np-btn-lyrics').onclick = () => setNpMode(state.npMode === 'lyrics' ? 'album' : 'lyrics');
  $('np-btn-queue').onclick = () => setNpMode(state.npMode === 'queue' ? 'album' : 'queue');
  $('np-btn-vol').onclick = (e) => { e.stopPropagation(); $('volume-popover').classList.toggle('hidden'); };
  $('np-btn-eq').onclick = () => {
    closeNowPlaying();
    state.view = 'dac'; state.drilldown = null;
    document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === 'dac'));
    renderMain();
  };
  $('np-output-pill').onclick = () => {
    closeNowPlaying();
    state.view = 'connect'; state.drilldown = null;
    document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === 'connect'));
    renderMain();
  };

  $('btn-lyrics-search').onclick = openLyricsSearchModal;
  const setLyricOffset = (nextMs) => {
    state.lyricOffsetMs = nextMs;
    const tid = state.status?.controllingRemote ? state.status?.remoteState?.trackId : state.status?.trackId;
    if (tid) localStorage.setItem(`hifi_lyric_off_${tid}`, String(nextMs));
    const sec = nextMs / 1000;
    if ($('np-sync-val')) $('np-sync-val').textContent = `${sec > 0 ? '+' : ''}${sec.toFixed(1)}s`;
  };
  $('np-sync-minus')?.addEventListener('click', () => setLyricOffset((state.lyricOffsetMs || 0) - 500));
  $('np-sync-plus')?.addEventListener('click', () => setLyricOffset((state.lyricOffsetMs || 0) + 500));
  $('np-sync-val')?.addEventListener('click', () => setLyricOffset(0));
  $('np-sync-search')?.addEventListener('click', openLyricsSearchModal);
  $('modal-backdrop').onclick = (e) => { if (e.target === $('modal-backdrop')) $('modal-backdrop').classList.add('hidden'); };

  document.addEventListener('keydown', (e) => {
    if (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA') return;
    if (e.code === 'Space') { e.preventDefault(); api('/api/toggle', 'POST'); }
    else if (e.code === 'ArrowRight') { const eff = getEffectivePlayback(); if (eff) api('/api/seek', 'POST', { seconds: eff.positionMs / 1000 + 5 }); }
    else if (e.code === 'ArrowLeft') { const eff = getEffectivePlayback(); if (eff) api('/api/seek', 'POST', { seconds: Math.max(0, eff.positionMs / 1000 - 5) }); }
    else if (e.key === 'Escape') {
      const modalHidden = $('modal-backdrop').classList.contains('hidden');
      const npClosed = $('now-playing-overlay').classList.contains('np-closed');
      if (!modalHidden) { $('modal-backdrop').classList.add('hidden'); }
      else if (!npClosed) { closeNowPlaying(); }
      else if (state.fullscreenMode) { toggleFullscreen(); }
    }
  });
}

function applyNpModeUi() {
  const m = state.npMode;
  $('np-grid').classList.toggle('np-focus', m === 'album');
  $('np-mode-album')?.classList.toggle('active', m === 'album');
  $('np-mode-lyrics')?.classList.toggle('active', m === 'lyrics');
  $('np-mode-queue')?.classList.toggle('active', m === 'queue');
  $('np-btn-lyrics').classList.toggle('active', m === 'lyrics');
  $('np-btn-queue').classList.toggle('active', m === 'queue');
  $('np-lyrics').classList.toggle('hidden', m !== 'lyrics');
  $('np-queue').classList.toggle('hidden', m !== 'queue');
}

function updateRightPanelVisibility() {
  $('right-panel').classList.toggle('hidden', !state.rightOpen);
  $('lyrics-container').classList.toggle('hidden', state.rightMode !== 'lyrics');
  $('queue-container').classList.toggle('hidden', state.rightMode !== 'queue');
  $('btn-lyrics-search').classList.toggle('hidden', state.rightMode !== 'lyrics');
  $('btn-pill-lyrics').classList.toggle('active', state.rightOpen && state.rightMode === 'lyrics');
  $('btn-pill-queue').classList.toggle('active', state.rightOpen && state.rightMode === 'queue');
  $('btn-toggle-right-panel')?.classList.toggle('active', !!state.rightOpen);
}

// ── Polling de estado + auto-sync instantáneo de libraryVersion ──────

function updateWaveformLifecycle() {
  const btn = $('np-wave-toggle');
  const cvs = $('np-waveform-canvas');
  if (btn) btn.classList.toggle('active', !!state.waveformEnabled);
  const overlayOpen = !$('now-playing-overlay').classList.contains('np-closed');
  const shouldRun = !!state.waveformEnabled && overlayOpen && !document.hidden;

  if (state.sseConnected) {
    api('/api/events/wave', 'POST', { enabled: shouldRun }).catch(() => {});
  }

  if (!shouldRun) {
    if (cvs) cvs.classList.add('hidden');
    if (state.waveRaf) { cancelAnimationFrame(state.waveRaf); state.waveRaf = 0; }
    if (state.wavePollTimer) { clearInterval(state.wavePollTimer); state.wavePollTimer = 0; }
    return;
  }

  if (cvs) {
    cvs.classList.remove('hidden');
    if (cvs.width !== 96 || cvs.height !== 40) {
      cvs.width = 96;
      cvs.height = 40;
    }
    state.waveSettled = false;
  }

  if (!state.wavePollTimer) {
    state.wavePollTimer = setInterval(async () => {
      if (state.sseConnected || state.waveFetching) return;
      state.waveFetching = true;
      state.waveFetching = true;
      try {
        const w = await api('/api/waveform');
        if (w && w.active && Array.isArray(w.samples)) {
          for (let i = 0; i < 64; i++) state.waveTarget[i] = w.samples[i] || 0;
          state.waveSettled = false;
          if (w.meters && window.KairoStudio) window.KairoStudio.VuController.updateMeters(w.meters);
        } else {
          state.waveTarget.fill(0);
        }
      } catch (_) {
      } finally {
        state.waveFetching = false;
      }
    }, 55);
  }

  if (!state.waveRaf) {
    let lastDraw = 0;
    const drawWave = (ts) => {
      state.waveRaf = requestAnimationFrame(drawWave);
      if (ts - lastDraw < 38) return; // ~26 FPS suave (escalado bilineal GPU desde 96×40)
      lastDraw = ts;
      const canvas = $('np-waveform-canvas');
      if (!canvas || canvas.classList.contains('hidden')) return;
      const ctx = canvas.getContext('2d');
      const W = canvas.width, H = canvas.height, mid = H * 0.54;

      let maxEnergy = 0;
      for (let i = 0; i < 64; i++) {
        state.waveSmooth[i] += (state.waveTarget[i] - state.waveSmooth[i]) * 0.28;
        const a = Math.abs(state.waveSmooth[i]);
        if (a > maxEnergy) maxEnergy = a;
      }

      const playing = !!(state.status?.controllingRemote ? state.status?.remoteSnapshot?.isPlaying : state.status?.isPlaying);
      if (!playing && maxEnergy < 0.002) {
        if (!state.waveSettled) {
          ctx.clearRect(0, 0, W, H);
          state.waveSettled = true;
        }
        return;
      }
      state.waveSettled = false;

      ctx.clearRect(0, 0, W, H);
      const c1 = state.dynC1 || '160, 80, 140';
      const c2 = state.dynC2 || '80, 120, 200';
      const t = ts * 0.0014;

      // Fórmula original exacta de 2 cintas difuminadas sobre buffer 96×40 (3,840 px)
      const drawRibbon = (ampScale, phase, alphaFill, alphaStroke, blurPx, yOffset) => {
        ctx.save();
        ctx.filter = `blur(${blurPx}px)`;
        const grad = ctx.createLinearGradient(0, 0, W, 0);
        grad.addColorStop(0.0, `rgba(${c1}, 0.0)`);
        grad.addColorStop(0.18, `rgba(${c1}, ${alphaFill})`);
        grad.addColorStop(0.50, `rgba(${c2}, ${alphaFill * 1.15})`);
        grad.addColorStop(0.82, `rgba(${c1}, ${alphaFill})`);
        grad.addColorStop(1.0, `rgba(${c2}, 0.0)`);

        ctx.beginPath();
        for (let i = 0; i < 64; i++) {
          const x = (i / 63) * W;
          const env = Math.sin((i / 63) * Math.PI);
          const mag = Math.min(1, Math.abs(state.waveSmooth[i]) * 1.45 + 0.035 * Math.abs(Math.sin(t + i * 0.25 + phase)));
          const y = mid + yOffset - mag * H * ampScale * env;
          if (i === 0) ctx.moveTo(x, y);
          else {
            const px = ((i - 1) / 63) * W;
            ctx.quadraticCurveTo(px, y, (px + x) * 0.5, y);
          }
        }
        for (let i = 63; i >= 0; i--) {
          const x = (i / 63) * W;
          const env = Math.sin((i / 63) * Math.PI);
          const mag = Math.min(1, Math.abs(state.waveSmooth[i]) * 1.45 + 0.035 * Math.abs(Math.sin(t + i * 0.25 + phase)));
          const y = mid + yOffset + mag * H * ampScale * env;
          ctx.lineTo(x, y);
        }
        ctx.closePath();
        ctx.fillStyle = grad;
        ctx.fill();

        ctx.beginPath();
        for (let i = 0; i < 64; i++) {
          const x = (i / 63) * W;
          const env = Math.sin((i / 63) * Math.PI);
          const y = mid + yOffset + state.waveSmooth[i] * H * ampScale * 0.95 * env;
          if (i === 0) ctx.moveTo(x, y);
          else ctx.lineTo(x, y);
        }
        ctx.strokeStyle = `rgba(${c1}, ${alphaStroke})`;
        ctx.lineWidth = 0.7;
        ctx.stroke();
        ctx.restore();
      };

      drawRibbon(0.42, 0.0, 0.34, 0.22, 2.6, 0);
      drawRibbon(0.28, 1.4, 0.26, 0.35, 1.1, 0.6);
    };
    state.waveRaf = requestAnimationFrame(drawWave);
  }
}

let browserRadioAudio = null;

function stopBrowserRadio() {
  if (browserRadioAudio) {
    try {
      browserRadioAudio.pause();
      browserRadioAudio.src = '';
    } catch (_) {}
    browserRadioAudio = null;
  }
  state.browserRadio = null;
}

function toggleBrowserRadio() {
  if (!browserRadioAudio || !state.browserRadio) return false;
  if (browserRadioAudio.paused) {
    browserRadioAudio.play().catch(() => {});
    state.browserRadio.playing = true;
  } else {
    browserRadioAudio.pause();
    state.browserRadio.playing = false;
  }
  $('icon-play').classList.toggle('hidden', state.browserRadio.playing);
  $('icon-pause').classList.toggle('hidden', !state.browserRadio.playing);
  $('mini-icon-play')?.classList.toggle('hidden', state.browserRadio.playing);
  $('mini-icon-pause')?.classList.toggle('hidden', !state.browserRadio.playing);
  return true;
}

function getEffectivePlayback() {
  if (state.browserRadio && state.browserRadio.station) {
    const s = state.browserRadio.station;
    return {
      isRemote: false,
      isLiveRadio: true,
      isPlaying: !!state.browserRadio.playing,
      isActive: true,
      title: s.name || 'Radio en vivo',
      artist: `${s.country || 'Radio'}${s.codec ? ` · ${String(s.codec).toUpperCase()}` : ''}`,
      durationMs: 0,
      positionMs: 0,
      trackId: `radio_${s.uuid || ''}`,
      radioFaviconUrl: s.favicon || '',
      formatLabel: 'WEB LIVE'
    };
  }
  const st = state.status;
  if (!st) return null;
  if (st.controllingRemote && st.remoteSnapshot) {
    return { ...st.remoteSnapshot, isRemote: true, remoteName: st.activeRemotePeer?.deviceName || 'Remote' };
  }
  return { ...st, isRemote: false };
}

async function pollStatus() {
  if (state.polling) return;
  state.polling = true;
  try {
    const st = await api('/api/status');
    await applyStatusUpdate(st);
  } catch (_) {
  } finally {
    state.polling = false;
  }
}

async function applyStatusUpdate(st) {
  if (!st) return;
  {
    const prevTrack = state.status?.trackId;
    state.status = st;
    if (st.isPlaying && state.browserRadio) stopBrowserRadio();
    window.__kairoStageData = { status: st };

    // Auto-recarga instantánea en cuanto una carpeta nueva termina de escanear
    if (typeof st.libraryVersion === 'number' && st.libraryVersion !== state.lastLibraryVersion) {
      const firstInit = state.lastLibraryVersion === -1;
      state.lastLibraryVersion = st.libraryVersion;
      if (!firstInit) {
        await loadAllData();
        renderMain();
      }
    }

    const eff = getEffectivePlayback();
    if (!eff) return;

    const pill = $('tb-status-pill');
    if (eff.isRemote) {
      pill.textContent = `Connect · ${eff.remoteName}`;
      pill.classList.remove('hidden');
    } else if (st.transportLabel && st.isActive) {
      pill.textContent = st.transportLabel;
      pill.classList.remove('hidden');
    } else {
      pill.classList.add('hidden');
    }

    $('nav-dot-connect').classList.toggle('hidden', !(st.controllingRemote || (st.peers && st.peers.length > 0)));
    $('nav-dot-dac').classList.toggle('hidden', !st.isBitPerfect);
    $('btn-pill-connect').classList.toggle('connect-on', st.controllingRemote || (st.peers && st.peers.length > 0));

    // Actualizar Signal Path Strip (Neo-Hardware)
    if ($('sp-src')) {
      const ap = state.bootstrap?.audioPrefs || {};
      const eqOn = !!(state.bootstrap?.eq?.enabled);
      const cfOn = ap.crossfeedMode && ap.crossfeedMode !== 'OFF';
      const rsOn = ap.resampleMode && ap.resampleMode !== 'NATIVE';
      const rgOn = ap.replayGainMode && ap.replayGainMode !== 'OFF';
      const dspParts = [];
      if (eqOn) dspParts.push('EQ64');
      if (cfOn) dspParts.push(`CF:${ap.crossfeedMode}`);
      if (rsOn) dspParts.push(`SINC:${ap.resampleMode}`);
      if (rgOn) dspParts.push(`RG:${ap.replayGainMode}`);
      const isLive = !!(st.isActive || eff.isPlaying);
      $('sp-src').textContent = eff.isRemote ? `LAN · ${eff.remoteName}` : (st.formatLabel || 'IDLE');
      $('sp-dsp').textContent = (st.isNativeDsd || st.isDop) ? 'DSD DIRECT' : (dspParts.length ? dspParts.join(' + ') : 'BYPASS');
      $('sp-out').textContent = st.outputRateHz ? `${(st.outputRateHz / 1000).toFixed(st.outputRateHz % 1000 ? 1 : 0)}kHz/${st.outputBits || 24}b` : 'AUTO';
      $('sp-dac').textContent = st.deviceName || 'DEFAULT DAC';
      $('sp-led-src').className = `sp-led ${isLive ? 'on' : ''}`;
      $('sp-led-dsp').className = `sp-led ${dspParts.length && !(st.isNativeDsd || st.isDop) ? 'amber' : (isLive ? 'on' : '')}`;
      $('sp-led-out').className = `sp-led ${st.isExclusive ? 'on' : (isLive ? 'amber' : '')}`;
      $('sp-led-dac').className = `sp-led ${st.isBitPerfect ? 'on' : (isLive ? 'amber' : '')}`;
      const tag = $('sp-mode-tag');
      if (eff.isRemote) { tag.textContent = 'CONNECT'; tag.className = 'sp-status-tag green'; }
      else if (st.isNativeDsd) { tag.textContent = 'NATIVE DSD'; tag.className = 'sp-status-tag green'; }
      else if (st.isDop) { tag.textContent = 'DoP v1.1'; tag.className = 'sp-status-tag green'; }
      else if (st.isBitPerfect) { tag.textContent = 'BIT-PERFECT'; tag.className = 'sp-status-tag green'; }
      else if (isLive) { tag.textContent = 'DSP ACTIVE'; tag.className = 'sp-status-tag amber'; }
      else { tag.textContent = 'STANDBY'; tag.className = 'sp-status-tag'; }
    }

    $('icon-play').classList.toggle('hidden', eff.isPlaying);
    $('icon-pause').classList.toggle('hidden', !eff.isPlaying);
    const pt = eff.title || 'KAIRO Player';
    if (pt !== state.lastPillTitle) {
      state.lastPillTitle = pt;
      $('pill-title').textContent = pt;
    }
    const pa = eff.isRemote ? `CONNECT · ${eff.remoteName} · ${eff.artist || ''}` : (eff.artist || 'Bit-Perfect Ready');
    if (pa !== state.lastPillArtist) {
      state.lastPillArtist = pa;
      $('pill-artist').textContent = pa;
    }
    $('pill-artist').style.color = eff.isRemote ? 'var(--green)' : '';

    const badge = $('pill-badge');
    const btxt = (st.isLiveRadio || eff.isLiveRadio) ? 'EN VIVO' : (eff.isRemote ? 'CONNECT' : (st.isDop ? 'DoP' : (st.isNativeDsd ? 'DSD' : (st.isBitPerfect ? 'BP' : ''))));
    if (btxt) { badge.textContent = btxt; badge.classList.remove('hidden'); } else badge.classList.add('hidden');

    // Sincronizar Mini-Player compacto
    $('mini-icon-play').classList.toggle('hidden', eff.isPlaying);
    $('mini-icon-pause').classList.toggle('hidden', !eff.isPlaying);
    $('mini-title').textContent = pt;
    $('mini-artist').textContent = pa;
    $('mini-artist').style.color = eff.isRemote ? 'var(--green)' : '';
    const mBadge = $('mini-badge');
    if (btxt) { mBadge.textContent = btxt; mBadge.classList.remove('hidden'); } else mBadge.classList.add('hidden');
    if (!$('mini-seek').classList.contains('scrubbing')) {
      $('mini-time').textContent = eff.durationMs > 0 ? `${fmtMs(eff.positionMs)} / ${fmtMs(eff.durationMs)}` : '0:00 / 0:00';
    }
    const mSh = eff.shuffleMode || 'OFF';
    $('mini-shuffle').classList.toggle('active', mSh === 'NORMAL');
    $('mini-shuffle').classList.toggle('smart-on', mSh === 'SMART');
    const mRp = eff.repeatMode || 'OFF';
    $('mini-repeat').classList.toggle('active', mRp !== 'OFF');
    $('mini-rep1-tag').classList.toggle('hidden', mRp !== 'ONE');
    const mFav = !eff.isRemote && eff.trackId && state.favorites && state.favorites.has(eff.trackId);
    $('mini-fav').classList.toggle('active', !!mFav);

    const ratio = eff.durationMs > 0 ? Math.min(1, Math.max(0, eff.positionMs / eff.durationMs)) : 0;
    const snapped = Math.round(ratio * 400) / 400;
    if (snapped !== state.lastPillRatio) {
      state.lastPillRatio = snapped;
      $('pill-seek-fill').style.transform = `scaleX(${snapped})`;
      if (!$('mini-seek').classList.contains('scrubbing')) {
        $('mini-seek-fill').style.transform = `scaleX(${snapped})`;
        $('mini-seek-thumb').style.left = `${(snapped * 100).toFixed(2)}%`;
      }
    }
    $('pill-seek-fill').style.background = eff.isRemote ? 'var(--green)' : 'var(--crimson)';
    $('mini-seek-fill').style.background = eff.isRemote ? 'var(--green)' : 'var(--crimson)';

    const isLiveR = !!(st.isLiveRadio || eff.isLiveRadio);
    $('floating-pill')?.classList.toggle('is-live', isLiveR);
    const liveFav = st.radioFaviconUrl || eff.radioFaviconUrl || '';
    const aKey = isLiveR ? `radio_${liveFav || eff.trackId}` : (eff.isRemote ? `rem_${eff.trackId}_${eff.title}` : `loc_${eff.trackId}`);
    if (aKey !== state.lastArtKey) {
      state.lastArtKey = aKey;
      const img = $('pill-art');
      const fb = $('pill-art-fallback');
      const mImg = $('mini-art');
      const mFb = $('mini-art-fallback');
      if (isLiveR && liveFav) {
        img.onload = () => {
          img.classList.remove('hidden'); fb.classList.add('hidden');
          mImg.src = img.src; mImg.classList.remove('hidden'); mFb.classList.add('hidden');
        };
        img.onerror = () => { img.classList.add('hidden'); fb.classList.remove('hidden'); mImg.classList.add('hidden'); mFb.classList.remove('hidden'); };
        img.src = liveFav;
      } else if (eff.trackId || eff.isRemote) {
        const srcUrl = eff.isRemote ? `/api/connect/remote-art?t=${Date.now()}` : artUrl(eff.trackId, false, true);
        img.onload = () => {
          img.classList.remove('hidden');
          fb.classList.add('hidden');
          mImg.src = img.src;
          mImg.classList.remove('hidden');
          mFb.classList.add('hidden');
          extractCoverPalette(img);
        };
        img.onerror = () => {
          img.classList.add('hidden'); fb.classList.remove('hidden');
          mImg.classList.add('hidden'); mFb.classList.remove('hidden');
          state.cachedBackdropKey = ''; state.cachedBackdropUrl = '';
          const bd = $('np-backdrop');
          if (bd) bd.style.backgroundImage = 'none';
          applyDynamicAccent('');
        };
        img.src = srcUrl;
      } else {
        img.classList.add('hidden'); fb.classList.remove('hidden');
        mImg.classList.add('hidden'); mFb.classList.remove('hidden');
      }
    }

    const vol = eff.muted ? 0 : (eff.volumePercent ?? 100);
    if (vol !== state.lastVol) {
      state.lastVol = vol;
      $('vol-fill').style.height = `${vol}%`;
      $('vol-pct-label').textContent = eff.muted ? '0' : String(vol);
    }

    syncLyricsPanel(eff);
    renderQueuePanels(false);
    if (!$('now-playing-overlay').classList.contains('np-closed')) syncNowPlayingOverlay();

    if (prevTrack !== st.trackId) {
      document.querySelectorAll('.track-row').forEach((row) => {
        row.classList.toggle('playing', row.dataset.id === st.trackId);
      });
      state.trackEnvelope = [];
      state._drawScrubWaveform?.();
      if (st.trackId && !st.controllingRemote && !st.isLiveRadio) {
        api(`/api/track/analysis?id=${encodeURIComponent(st.trackId)}`).then((a) => {
          if (a && a.ok && Array.isArray(a.envelope) && state.status?.trackId === st.trackId) {
            state.trackEnvelope = a.envelope;
            state._drawScrubWaveform?.();
          }
        }).catch(() => {});
      }
    }
  }
}

// ── Letras Sincronizadas y Cola "A continuación" con carátulas ───────

const FAST_LINK_WORDS = new Set([
  'a', 'i', 'an', 'the', 'and', 'of', 'to', 'in', 'on', 'at', 'by', 'or', 'is', 'it', 'my', 'so', 'no', 'up',
  'el', 'la', 'de', 'y', 'o', 'en', 'un', 'se', 'me', 'te', 'lo', 'le', 'que', 'mi', 'tu', 'su', 'al', 'del'
]);

function countSyllables(word) {
  const clean = (word || '').toLowerCase().replace(/[^a-záéíóúüñ]/g, '');
  if (!clean) return 1;
  const groups = clean.match(/[aeiouáéíóúü]+/g);
  let syl = groups ? groups.length : 1;
  if (clean.length > 3 && clean.endsWith('e') && !/[aeiou]e$/.test(clean) && syl > 1) syl--;
  if (/(.)\1{2,}/.test(clean)) syl += 1.2;
  return Math.max(1, syl);
}

function parseWordTimings(rawText, lineStart, lineEnd) {
  // Soporta LRC enriquecido (<mm:ss.xx>palabra) si existe
  const tagRx = /<(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?>/g;
  if (tagRx.test(rawText)) {
    tagRx.lastIndex = 0;
    const segments = [];
    let m;
    const marks = [];
    while ((m = tagRx.exec(rawText)) !== null) {
      const min = Number(m[1]), sec = Number(m[2]);
      let ms = 0;
      if (m[3]) ms = m[3].length === 1 ? Number(m[3]) * 100 : (m[3].length === 2 ? Number(m[3]) * 10 : Number(m[3].slice(0, 3)));
      marks.push({ idx: m.index, endIdx: tagRx.lastIndex, t: min * 60000 + sec * 1000 + ms });
    }
    for (let i = 0; i < marks.length; i++) {
      const start = marks[i].endIdx;
      const end = i + 1 < marks.length ? marks[i + 1].idx : rawText.length;
      const chunk = rawText.slice(start, end).trim();
      if (!chunk) continue;
      const t0 = marks[i].t;
      const t1 = i + 1 < marks.length ? marks[i + 1].t : Math.max(t0 + 350, lineEnd);
      const subWords = chunk.split(/\s+/).filter(Boolean);
      const weights = subWords.map((w) => countSyllables(w));
      const totalW = weights.reduce((a, b) => a + b, 0) || 1;
      let acc = t0;
      subWords.forEach((w, si) => {
        const dur = Math.max(60, ((t1 - t0) * weights[si]) / totalW);
        segments.push({ text: w, t0: acc, t1: acc + dur });
        acc += dur;
      });
    }
    if (segments.length) return segments;
  }

  // Distribución fonética adaptativa: respeta el tempo real de la línea (rápida o lenta)
  const words = rawText.trim().split(/\s+/).filter(Boolean);
  if (!words.length) return [];
  const speechSpan = Math.max(320, (lineEnd || lineStart + 2600) - lineStart);
  const lastIdx = words.length - 1;
  const weights = words.map((w, i) => {
    const clean = w.toLowerCase().replace(/[^a-záéíóúüñ0-9]/g, '');
    let wt = countSyllables(w) + Math.min(4, clean.length) * 0.18;
    if (FAST_LINK_WORDS.has(clean) && i < lastIdx) wt *= 0.72;
    if (/[,;:]$/.test(w)) wt += 0.9;
    else if (/[.!?…]$/.test(w)) wt += 1.3;
    if (i === lastIdx) wt *= (words.length <= 3 ? 1.55 : 1.36); // nota final sostenida
    return Math.max(0.55, wt);
  });
  const totalW = weights.reduce((a, b) => a + b, 0) || 1;
  let curT = lineStart;
  return words.map((w, i) => {
    const dur = (speechSpan * weights[i]) / totalW;
    const seg = { text: w, t0: curT, t1: curT + dur };
    curT += dur;
    return seg;
  });
}

function buildLyricsTimeline(lines, synced, durationMs) {
  if (!synced || !lines.length) {
    return lines.map((l) => ({ t: l.t || 0, endT: (l.t || 0) + 4000, isBreak: false, text: l.text || '', words: [] }));
  }

  // Estimar el tempo vocal mediano de la canción (ms por sílaba) para distinguir partes rápidas vs lentas vs pausas
  const rates = [];
  for (let i = 0; i + 1 < lines.length; i++) {
    const txt = (lines[i].text || '').trim();
    if (!txt || /^[•.\s♪♫\-~]+$/.test(txt)) continue;
    const gap = lines[i + 1].t - lines[i].t;
    if (gap < 500 || gap > 8500) continue;
    const syls = txt.split(/\s+/).reduce((a, w) => a + countSyllables(w), 0) || 1;
    rates.push(gap / syls);
  }
  rates.sort((a, b) => a - b);
  const songMsPerSyl = rates.length
    ? Math.max(115, Math.min(440, rates[Math.floor(rates.length * 0.5)]))
    : 220;

  const out = [];
  const firstNonEmpty = lines.find((l) => (l.text || '').trim().length > 0);
  if (firstNonEmpty && firstNonEmpty.t > 3200) {
    out.push({ t: 0, endT: firstNonEmpty.t, isBreak: true, text: '•••', words: [] });
  }
  for (let i = 0; i < lines.length; i++) {
    const cur = lines[i];
    const nextT = i + 1 < lines.length ? lines[i + 1].t : Math.max(cur.t + 4500, durationMs || cur.t + 4500);
    const cleanTxt = (cur.text || '').trim();
    const isEmptyMarker = !cleanTxt || /^[•.\s♪♫\-~]+$/.test(cleanTxt) || /^\[?instrumental\]?$/i.test(cleanTxt);
    if (isEmptyMarker) {
      if (nextT - cur.t >= 2000 && (!out.length || !out[out.length - 1].isBreak)) {
        out.push({ t: cur.t, endT: nextT, isBreak: true, text: '•••', words: [] });
      }
      continue;
    }
    const gap = Math.max(350, nextT - cur.t);
    const lineSyls = cleanTxt.split(/\s+/).reduce((a, w) => a + countSyllables(w), 0) || 1;
    const expectedSingMs = Math.max(700, Math.min(7200, lineSyls * songMsPerSyl * 1.18 + 260));
    const hasBreakAfter = (i + 1 < lines.length) && (gap >= expectedSingMs + 3100);
    const lineEnd = hasBreakAfter ? (cur.t + expectedSingMs) : (cur.t + gap * 0.94);
    const words = parseWordTimings(cur.text, cur.t, lineEnd);
    out.push({ t: cur.t, endT: lineEnd, isBreak: false, text: cur.text, words });
    if (hasBreakAfter) {
      out.push({ t: cur.t + expectedSingMs, endT: nextT, isBreak: true, text: '•••', words: [] });
    }
  }
  return out;
}

function attachManualScrollGuard(box) {
  if (!box || box.dataset.scrollGuard) return;
  box.dataset.scrollGuard = '1';
  const pauseAuto = () => { state.lyricsUserScrollUntil = performance.now() + 3400; };
  box.addEventListener('wheel', pauseAuto, { passive: true });
  box.addEventListener('touchstart', pauseAuto, { passive: true });
}

function getVisibleLyricsBoxes() {
  const overlay = $('now-playing-overlay');
  if (overlay && !overlay.classList.contains('np-closed')) {
    return (state.npMode === 'lyrics' && $('np-lyrics')) ? [$('np-lyrics')] : [];
  }
  return (state.rightOpen && state.rightMode === 'lyrics' && $('lyrics-container'))
    ? [$('lyrics-container')]
    : [];
}

function refreshLyricsBoxMetrics(box) {
  const entry = state.lyricCache.get(box);
  if (!entry) return;
  entry.clientHeight = box.clientHeight || 0;
  entry.tops = entry.nodes.map((n) => n.offsetTop);
}

function ensureLyricsResizeObserver() {
  if (state.lyricRO || typeof ResizeObserver === 'undefined') return;
  state.lyricRO = new ResizeObserver((entries) => {
    for (const en of entries) {
      refreshLyricsBoxMetrics(en.target);
    }
  });
}

function ensureLyricsRaf() {
  if (state.lyricsRaf) return;
  let lastTick = 0;
  const tick = (now) => {
    const timeline = state.currentLyricTimeline || [];
    const synced = !!state.currentLyricsSynced;
    const boxes = getVisibleLyricsBoxes();
    if (document.hidden || !synced || !timeline.length || !boxes.length) {
      state.lyricsRaf = 0;
      return;
    }

    // ~60 FPS fluido para el barrido palabra a palabra y el arco de rebote
    if (now - lastTick < 15.5) {
      state.lyricsRaf = requestAnimationFrame(tick);
      return;
    }
    lastTick = now;

    const clk = state.lyricClock || { posMs: 0, stamp: now, playing: false };
    const offMs = state.lyricOffsetMs || 0;
    const livePos = clk.posMs + (clk.playing ? Math.max(0, now - clk.stamp) : 0) + 140 + offMs;

    let active = -1;
    for (let i = 0; i < timeline.length; i++) {
      if (timeline[i].t <= livePos) active = i; else break;
    }

    const lineChanged = (active !== state.lastActiveLyricIdx);
    if (lineChanged) {
      const prevActive = state.lastActiveLyricIdx;
      state.lastActiveLyricIdx = active;
      boxes.forEach((box) => {
        const entry = state.lyricCache.get(box);
        if (!entry) return;
        const nodes = entry.nodes;
        for (let idx = 0; idx < nodes.length; idx++) {
          const n = nodes[idx];
          n.classList.remove('active', 'near', 'far', 'past');
          const diff = idx - active;
          const absD = Math.abs(diff);
          if (idx === active) {
            n.classList.add('active');
            n.style.setProperty('--stagger', '0ms');
          } else if (diff < 0) {
            n.classList.add('past');
            n.style.setProperty('--stagger', `${Math.min(5, absD) * 26}ms`);
          } else if (absD === 1) {
            n.classList.add('near');
            n.style.setProperty('--stagger', '38ms');
          } else {
            n.classList.add('far');
            n.style.setProperty('--stagger', `${Math.min(7, absD) * 38}ms`);
          }
          // Limpiar estilos inline de la línea saliente (usando nodos cacheados)
          if (idx === prevActive && idx !== active) {
            const ws = entry.words[idx];
            if (ws) {
              for (let wi = 0; wi < ws.length; wi++) {
                const w = ws[wi];
                w._qWr = -1;
                w.classList.remove('singing', 'sung');
                w.style.removeProperty('--wr');
                w.style.removeProperty('--wy');
                w.style.removeProperty('--ws');
              }
            }
          }
        }
      });
    }

    // Scroll suave nativo del compositor (una sola llamada al cambiar de verso)
    if (lineChanged && active >= 0 && now > (state.lyricsUserScrollUntil || 0)) {
      boxes.forEach((box) => {
        const entry = state.lyricCache.get(box);
        if (!entry || active >= entry.tops.length) return;
        if (entry.clientHeight <= 0) refreshLyricsBoxMetrics(box);
        if (entry.clientHeight <= 0) return;
        const targetTop = Math.max(0, entry.tops[active] - entry.clientHeight * 0.34);
        box.scrollTo({ top: targetTop, behavior: 'smooth' });
      });
    }

    // Si está en pausa y no cambió de línea, omitir mutaciones de estilo por palabra
    if (!clk.playing && !lineChanged) {
      state.lyricsRaf = requestAnimationFrame(tick);
      return;
    }

    // Animación 60fps sobre nodos cacheados (cero querySelectorAll)
    if (active >= 0) {
      const item = timeline[active];
      boxes.forEach((box) => {
        const entry = state.lyricCache.get(box);
        if (!entry) return;
        const curNode = entry.nodes[active];
        if (!curNode) return;

        if (item.isBreak) {
          const span = Math.max(1000, item.endT - item.t);
          const prog = Math.max(0, Math.min(1, (livePos - item.t) / span));
          const breathe = 1.03 + 0.032 * Math.sin(now * 0.0042);
          curNode.style.setProperty('--b-scale', breathe.toFixed(3));
          const dots = entry.dots[active];
          if (dots) {
            for (let di = 0; di < dots.length; di++) {
              const segStart = di / 3;
              const segEnd = (di + 1) / 3;
              const localP = Math.max(0, Math.min(1, (prog - segStart) / (segEnd - segStart)));
              const op = 0.24 + 0.76 * localP;
              const bounce = localP > 0 && localP < 1 ? Math.sin(localP * Math.PI) : 0;
              const sc = 0.78 + 0.30 * localP + 0.22 * bounce;
              const ty = -3.2 * bounce;
              const gl = (12 * localP + 6 * bounce).toFixed(1);
              const dot = dots[di];
              dot.style.setProperty('--d-op', op.toFixed(3));
              dot.style.setProperty('--d-sc', sc.toFixed(3));
              dot.style.setProperty('--d-ty', `${ty.toFixed(1)}px`);
              dot.style.setProperty('--d-gl', `${gl}px`);
            }
          }
        } else if (item.words && item.words.length) {
          const wordEls = entry.words[active];
          if (!wordEls) return;
          for (let wi = 0; wi < wordEls.length && wi < item.words.length; wi++) {
            const seg = item.words[wi];
            const el = wordEls[wi];
            const wp = Math.max(0, Math.min(1, (livePos - seg.t0) / Math.max(60, seg.t1 - seg.t0)));
            const qWr = 100 - Math.round(wp * 100);
            if (el._qWr === qWr) continue;
            el._qWr = qWr;
            if (wp >= 1) {
              el.classList.remove('singing');
              el.classList.add('sung');
              el.style.setProperty('--wr', '0%');
              el.style.setProperty('--wy', '-0.6px');
              el.style.setProperty('--ws', '1');
            } else if (wp > 0) {
              const arc = Math.sin(wp * Math.PI);
              el.classList.remove('sung');
              el.classList.add('singing');
              el.style.setProperty('--wr', `${qWr}%`);
              el.style.setProperty('--wy', `${(-3.0 * arc - 0.6 * wp).toFixed(2)}px`);
              el.style.setProperty('--ws', (1 + 0.042 * arc).toFixed(3));
            } else {
              el.classList.remove('singing', 'sung');
              el.style.setProperty('--wr', '100%');
              el.style.setProperty('--wy', '0px');
              el.style.setProperty('--ws', '1');
            }
          }
        }
      });
    }

    state.lyricsRaf = requestAnimationFrame(tick);
  };
  state.lyricsRaf = requestAnimationFrame(tick);
}

function syncLyricsPanel(eff) {
  const lines = eff.lyrics || [];
  const synced = !!eff.lyricsSynced;
  const key = `${eff.trackId}_${lines.length}_${synced}_${eff.lyricsLoading}`;

  // Sincronizar reloj interpolado de 60fps sin saltos bruscos
  const now = performance.now();
  const posMs = eff.positionMs || 0;
  const playing = !!eff.isPlaying;
  if (!state.lyricClock) {
    state.lyricClock = { posMs, stamp: now, playing };
  } else {
    const predicted = state.lyricClock.posMs + (state.lyricClock.playing ? (now - state.lyricClock.stamp) : 0);
    const drift = posMs - predicted;
    if (!playing || !state.lyricClock.playing || Math.abs(drift) > 380) {
      state.lyricClock = { posMs, stamp: now, playing };
    } else {
      state.lyricClock = { posMs: predicted + drift * 0.35, stamp: now, playing };
    }
  }

  if (key !== state.lastLyricsKey) {
    state.lastLyricsKey = key;
    state.lastActiveLyricIdx = -999;
    state.currentLyricsSynced = synced;
    const savedOff = Number(localStorage.getItem(`hifi_lyric_off_${eff.trackId}`) || '0');
    state.lyricOffsetMs = Number.isFinite(savedOff) ? savedOff : 0;
    if ($('np-sync-val')) {
      const sec = state.lyricOffsetMs / 1000;
      $('np-sync-val').textContent = `${sec > 0 ? '+' : ''}${sec.toFixed(1)}s`;
    }
    const timeline = buildLyricsTimeline(lines, synced, eff.durationMs || 0);
    state.currentLyricTimeline = timeline;

    const renderInto = (container) => {
      if (!container) return;
      attachManualScrollGuard(container);
      if (eff.lyricsLoading) {
        container.innerHTML = `<div class="lyrics-empty">Buscando letras...</div>`;
        return;
      }
      if (!timeline.length) {
        container.innerHTML = `<div class="lyrics-empty"><span>Sin letras sincronizadas</span>${eff.trackId && !eff.isRemote ? '<button class="pill-btn" onclick="openLyricsSearchModal()">Buscar en LRCLIB</button>' : ''}</div>`;
        return;
      }
      container.innerHTML = timeline.map((l, i) => {
        if (l.isBreak) {
          return `<div class="lyric-break" data-idx="${i}" data-t="${l.t}"><span class="dot"></span><span class="dot"></span><span class="dot"></span></div>`;
        }
        const wordsHtml = l.words && l.words.length
          ? l.words.map((w, wi) => `<span class="lw" data-wi="${wi}" data-wt="${Math.round(w.t || l.t)}" data-t="${esc(w.text)}">${esc(w.text)}</span>`).join('')
          : esc(l.text);
        return `<div class="lyric-line" data-idx="${i}" data-t="${l.t}">${wordsHtml}</div>`;
      }).join('');
      const nodes = Array.from(container.querySelectorAll('.lyric-line, .lyric-break'));
      nodes.forEach((el) => {
        el.onclick = (e) => {
          if (!synced) return;
          const lw = e.target.closest('.lw[data-wt]');
          const ms = lw ? Number(lw.dataset.wt) : Number(el.dataset.t);
          if (!Number.isFinite(ms)) return;
          state.lyricsUserScrollUntil = 0;
          api('/api/seek', 'POST', { seconds: ms / 1000 });
        };
      });
      state.lyricCache.set(container, {
        nodes,
        words: nodes.map((n) => Array.from(n.querySelectorAll('.lw'))),
        dots: nodes.map((n) => Array.from(n.querySelectorAll('.dot'))),
        tops: nodes.map((n) => n.offsetTop),
        clientHeight: container.clientHeight || 0
      });
      ensureLyricsResizeObserver();
      if (state.lyricRO) state.lyricRO.observe(container);
    };

    renderInto($('lyrics-container'));
    renderInto($('np-lyrics'));
  }

  if (synced && (state.currentLyricTimeline || []).length) {
    ensureLyricsRaf();
  }
}

function renderQueuePanels(force) {
  const st = state.status;
  if (!st) return;
  const isRemote = !!st.controllingRemote;
  const q = (isRemote ? st.remoteSnapshot?.queue : st.queue) || [];
  const upNext = (!isRemote ? st.upNextQueue : (st.remoteSnapshot?.upNextQueue || [])) || [];
  const sacd = !isRemote ? st.sacdAlbum : null;
  const cue = !isRemote ? st.cueSheet : null;
  const upSig = upNext.map((x) => x.trackId).join(',');
  const qSig = q.slice(0, 6).map((x) => x.trackId).join(',');
  const qFilter = (state.queueSearch || '').trim().toLowerCase();
  const key = `${isRemote}_${st.trackId}_${st.shuffleMode}_${q.length}_${q.findIndex((x) => x.isCurrent)}_${qSig}_${upNext.length}_${upSig}_${sacd?.activeTrackIndex ?? -1}_${cue?.activeTrackIndex ?? -1}_${qFilter}`;
  if (!force && key === state.lastQueueKey) return;
  state.lastQueueKey = key;

  let html = '';
  if (cue && cue.tracks?.length) {
    html = `<div class="section-hdr" style="color:var(--green)">CUE SHEET · ${esc(cue.albumTitle)}</div>` +
      cue.tracks.map((t, i) => `
        <div class="track-row ${i === cue.activeTrackIndex ? 'playing' : ''}" onclick="selectCue(${i})">
          <span class="track-dur" style="width:22px">${t.trackNumber}.</span>
          <div class="track-main"><div class="track-title">${esc(t.title)}</div><div class="track-sub">${esc(t.performer || '')}</div></div>
          <span class="track-dur">${fmtMs((t.durationSeconds || 0) * 1000)}</span>
        </div>`).join('');
  } else if (sacd && sacd.tracks?.length) {
    html = `<div class="section-hdr" style="color:var(--gold)">SACD ISO · ${esc(sacd.albumTitle)}</div>` +
      sacd.tracks.map((t, i) => `
        <div class="track-row ${i === sacd.activeTrackIndex ? 'playing' : ''}" onclick="selectSacd(${i})">
          <span class="track-dur" style="width:22px">${t.trackNumber}.</span>
          <div class="track-main"><div class="track-title">${esc(t.title)}</div><div class="track-sub">${esc(t.performer || '')}</div></div>
          <span class="track-dur">${fmtMs(t.durationSeconds * 1000)}</span>
        </div>`).join('');
  } else if (q.length || upNext.length) {
    const curIdx = q.findIndex((x) => x.isCurrent);
    const curItem = curIdx >= 0 ? q[curIdx] : null;
    const upcomingAll = curIdx >= 0 ? q.slice(curIdx + 1) : q;
    const matchesQ = (item) => !qFilter ||
      (item.title || '').toLowerCase().includes(qFilter) ||
      (item.artist || '').toLowerCase().includes(qFilter);
    const upNextFiltered = upNext.map((item, i) => ({ item, pos: i })).filter((x) => matchesQ(x.item));
    const upcomingFiltered = upcomingAll.map((item, i) => ({ item, pos: i })).filter((x) => matchesQ(x.item));

    const renderRow = (item, section, posInSec, totalInSec, canEdit) => {
      const src = item.trackId ? artUrl(item.trackId, isRemote) : '';
      const rawIdx = section === 'upNext' ? posInSec : item.index;
      const moveUpIdx = section === 'upNext' ? posInSec - 1 : (posInSec > 0 ? upcomingAll[posInSec - 1].index : -1);
      const moveDnIdx = section === 'upNext' ? posInSec + 1 : (posInSec + 1 < totalInSec ? upcomingAll[posInSec + 1].index : -1);
      const allowDrag = canEdit && !qFilter;
      return `
        <div class="track-row ${item.isCurrent ? 'playing' : ''}"
             ${allowDrag ? `draggable="true" data-q-sec="${section}" data-q-raw="${rawIdx}"` : ''}
             onclick="jumpQueue(${rawIdx}, ${isRemote}, '${section}')">
          ${allowDrag ? `<span class="drag-handle" title="Arrastrar para reordenar" onclick="event.stopPropagation()">⋮⋮</span>` : ''}
          <div class="track-thumb">
            ${src ? `<img loading="lazy" decoding="async" src="${src}" onerror="this.style.display='none'" alt="" />` : ''}
            ${SVG.note}
          </div>
          <div class="track-main">
            <div class="track-title">${esc(item.title)}</div>
            <div class="track-sub">${esc(item.artist || '')}</div>
          </div>
          ${canEdit ? `
            <div class="track-ops" style="opacity:0.9" onclick="event.stopPropagation()">
              ${posInSec > 0 ? `<button class="tiny-btn" title="Subir" onclick="moveQueue('${section}', ${rawIdx}, ${moveUpIdx})">↑</button>` : ''}
              ${posInSec + 1 < totalInSec ? `<button class="tiny-btn" title="Bajar" onclick="moveQueue('${section}', ${rawIdx}, ${moveDnIdx})">↓</button>` : ''}
              <button class="tiny-btn" title="Quitar" onclick="removeQueue('${section}', ${rawIdx})">✕</button>
            </div>
          ` : ''}
        </div>`;
    };

    if (curItem) {
      html += `<div class="section-hdr" style="color:var(--crimson)">Reproduciendo ahora</div>` +
        renderRow(curItem, 'context', 0, 1, false);
    }
    if (upNextFiltered.length) {
      html += `
        <div class="row-between" style="margin:14px 0 8px;">
          <div class="section-hdr" style="margin:0;color:var(--green)">En la cola (${upNextFiltered.length})</div>
          ${!isRemote ? `<button class="pill-btn" style="padding:3px 10px;font-size:11px;" onclick="clearUpNext()">Limpiar</button>` : ''}
        </div>` +
        upNextFiltered.map(({ item, pos }) => renderRow(item, 'upNext', pos, upNext.length, !isRemote)).join('');
    }
    if (upcomingFiltered.length) {
      html += `<div class="section-hdr" style="margin-top:14px;">A continuación (${upcomingFiltered.length})</div>` +
        upcomingFiltered.map(({ item, pos }) => renderRow(item, 'context', pos, upcomingAll.length, !isRemote)).join('');
    }
    if (!upNextFiltered.length && !upcomingFiltered.length && qFilter) {
      html += `<div class="lyrics-empty" style="height:120px;">Sin resultados para "${esc(state.queueSearch)}"</div>`;
    }
  } else {
    html = '<div class="lyrics-empty">Cola vacía</div>';
  }

  const mountContainer = (container) => {
    if (!container) return;
    let body = container.querySelector('.queue-list-body');
    let inp = container.querySelector('.queue-search-input');
    if (!body || !inp) {
      container.innerHTML = `
        <div class="queue-search-bar">
          ${SVG.search}
          <input type="text" class="queue-search-input" placeholder="Buscar en la cola..." value="${esc(state.queueSearch || '')}" autocomplete="off" />
          <button class="queue-search-clear ${state.queueSearch ? '' : 'hidden'}" title="Limpiar">${SVG.close}</button>
        </div>
        <div class="queue-list-body"></div>`;
      inp = container.querySelector('.queue-search-input');
      const clr = container.querySelector('.queue-search-clear');
      inp.oninput = () => {
        state.queueSearch = inp.value;
        clr.classList.toggle('hidden', !inp.value);
        renderQueuePanels(true);
      };
      clr.onclick = () => {
        state.queueSearch = '';
        inp.value = '';
        clr.classList.add('hidden');
        renderQueuePanels(true);
        inp.focus();
      };
      body = container.querySelector('.queue-list-body');
    } else if (document.activeElement !== inp && inp.value !== (state.queueSearch || '')) {
      inp.value = state.queueSearch || '';
      const clr = container.querySelector('.queue-search-clear');
      if (clr) clr.classList.toggle('hidden', !inp.value);
    }
    body.innerHTML = html;

    let dragSec = null;
    let dragRaw = -1;
    body.querySelectorAll('[draggable="true"][data-q-sec]').forEach((row) => {
      row.addEventListener('dragstart', (e) => {
        dragSec = row.dataset.qSec;
        dragRaw = Number(row.dataset.qRaw);
        row.classList.add('dragging-row');
        if (e.dataTransfer) { e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', String(dragRaw)); }
      });
      row.addEventListener('dragover', (e) => {
        if (row.dataset.qSec !== dragSec || Number(row.dataset.qRaw) === dragRaw) return;
        e.preventDefault();
        row.classList.add('drag-over');
      });
      row.addEventListener('dragleave', () => row.classList.remove('drag-over'));
      row.addEventListener('drop', (e) => {
        row.classList.remove('drag-over');
        if (row.dataset.qSec !== dragSec) return;
        e.preventDefault();
        const targetRaw = Number(row.dataset.qRaw);
        if (dragRaw >= 0 && targetRaw >= 0 && dragRaw !== targetRaw) {
          moveQueue(dragSec, dragRaw, targetRaw);
        }
      });
      row.addEventListener('dragend', () => {
        row.classList.remove('dragging-row');
        body.querySelectorAll('.drag-over').forEach((el) => el.classList.remove('drag-over'));
        dragSec = null;
        dragRaw = -1;
      });
    });
  };

  mountContainer($('queue-container'));
  mountContainer($('np-queue'));
}

window.selectSacd = (idx) => api('/api/sacd-track', 'POST', { index: idx });
window.selectCue = (idx) => api('/api/cue-track', 'POST', { index: idx });
window.jumpQueue = async (idx, isRemote, section = 'context') => {
  await api(isRemote ? '/api/connect/remote-jump' : '/api/queue/jump', 'POST', { index: idx, section });
  await pollStatus();
  renderQueuePanels(true);
};
window.moveQueue = async (section, from, to) => {
  await api('/api/queue/move', 'POST', { section, from, to });
  await pollStatus();
  renderQueuePanels(true);
};
window.removeQueue = async (section, index) => {
  await api('/api/queue/remove', 'POST', { section, index });
  await pollStatus();
  renderQueuePanels(true);
};
window.clearUpNext = async () => {
  await api('/api/queue/clear-upnext', 'POST');
  toast('Cola de reproducción vaciada');
  await pollStatus();
  renderQueuePanels(true);
};

function syncNowPlayingOverlay() {
  const eff = getEffectivePlayback();
  if (!eff) return;
  $('np-title').textContent = eff.title || '—';
  $('np-artist').textContent = eff.artist || '—';

  const transLabel = eff.isRemote
    ? `HiFi Connect · ${eff.remoteName}`
    : (state.status?.transportLabel || 'WASAPI Exclusive • Bit-Perfect');
  $('np-transport-tag').textContent = transLabel;
  $('np-quality-capsule').classList.toggle('dsd', !!eff.isDsd);

  $('np-cover-box').classList.toggle('paused', !eff.isPlaying);

  if (!state.npSeeking) {
    const isLiveR = !!state.status?.isLiveRadio;
    $('now-playing-overlay')?.classList.toggle('is-live', isLiveR);
    document.querySelector('.np-seek-wrap')?.classList.toggle('is-live', isLiveR);
    $('np-live-pill')?.classList.toggle('hidden', !isLiveR);
    if (isLiveR) {
      const liveLbl = $('np-live-label');
      if (liveLbl) liveLbl.textContent = eff.isPlaying ? 'En vivo' : 'Conectando...';
      $('np-pos').textContent = 'EN VIVO';
      $('np-rem').textContent = 'STREAM';
    } else {
      const dur = eff.durationMs || 0;
      const pos = Math.min(dur, eff.positionMs || 0);
      const pct = dur > 0 ? Math.max(0, Math.min(100, (pos / dur) * 100)) : 0;
      $('np-pos').textContent = fmtMs(pos, true);
      $('np-rem').textContent = `-${fmtMs(Math.max(0, dur - pos), true)}`;
      $('np-scrubber').style.setProperty('--pct', `${pct}%`);
      $('np-scrubber-fill').style.width = `${pct}%`;
      $('np-scrubber-thumb').style.left = `${pct}%`;
    }
  }

  $('np-icon-play').classList.toggle('hidden', eff.isPlaying);
  $('np-icon-pause').classList.toggle('hidden', !eff.isPlaying);

  const sh = eff.shuffleMode || 'OFF';
  $('np-shuffle').classList.toggle('active', sh === 'NORMAL');
  $('np-shuffle').classList.toggle('smart-on', sh === 'SMART');
  $('np-smart-tag').classList.toggle('hidden', sh !== 'SMART');

  const rp = eff.repeatMode || 'OFF';
  $('np-repeat').classList.toggle('active', rp !== 'OFF');
  $('np-rep1-tag').classList.toggle('hidden', rp !== 'ONE');

  $('np-output-name').textContent = eff.isRemote
    ? eff.remoteName
    : (state.status?.dacName || 'FiiO KA13');
  $('np-btn-eq').classList.toggle('eq-on', !!state.bootstrap?.eq?.enabled);

  const src = eff.isRemote ? `/api/connect/remote-art` : (eff.trackId ? artUrl(eff.trackId, false, true) : '');
  if (src) {
    const npImg = $('np-art');
    const npFb = $('np-art-fallback');
    if ($('np-vinyl-fmt')) {
      $('np-vinyl-fmt').textContent = eff.isDsd ? 'DSD' : (state.status?.isBitPerfect ? 'HI-RES' : 'PCM');
    }
    if (npImg.dataset.srcKey !== src) {
      npImg.dataset.srcKey = src;
      npImg.onload = () => {
        npImg.classList.remove('hidden');
        if (npFb) npFb.classList.add('hidden');
        const blurred = buildBlurredBackdropUrl(npImg, src);
        $('np-backdrop').style.backgroundImage = blurred ? `url("${blurred}")` : `url("${src}")`;
      };
      npImg.onerror = () => {
        npImg.classList.add('hidden');
        if (npFb) npFb.classList.remove('hidden');
        $('np-backdrop').style.backgroundImage = 'none';
      };
      npImg.src = src;
    }
  } else {
    $('np-art').classList.add('hidden');
    if ($('np-art-fallback')) $('np-art-fallback').classList.remove('hidden');
    $('np-backdrop').style.backgroundImage = 'none';
  }
}

// ── Renderizado de vistas del área central ───────────────────────────

function renderMain() {
  if (state._vScrollCleanup) { state._vScrollCleanup(); state._vScrollCleanup = null; }
  const root = $('content-scroll');
  root.classList.remove('view-enter');
  void root.offsetWidth;
  root.classList.add('view-enter');
  if (state.drilldown) {
    renderTrackCollection(root, state.drilldown.title, state.drilldown.tracks, true);
    return;
  }
  switch (state.view) {
    case 'home': renderHome(root); break;
    case 'radio': renderRadio(root); break;
    case 'remote-lib': renderRemoteLibrary(root); break;
    case 'search': renderSearch(root); break;
    case 'recent': renderTrackCollection(root, 'Agregados recientemente', [...state.tracks].sort((a, b) => (b.addedEpochMs || 0) - (a.addedEpochMs || 0))); break;
    case 'songs': renderTrackCollection(root, 'Canciones', state.tracks); break;
    case 'albums': renderAlbums(root); break;
    case 'artists': renderGrouped(root, 'Artistas', (t) => t.artist || 'Unknown Artist'); break;
    case 'genres': {
      const baseList = state.genreHygiene === 'no_genre'
        ? state.tracks.filter((t) => !(t.genre || '').trim())
        : (state.genreHygiene === 'no_art' ? state.tracks.filter((t) => !t.hasArtwork) : state.tracks);
      const keyFn = (t) => state.genreRawMode
        ? (t.genre || 'Sin género')
        : (window.KairoStudio ? window.KairoStudio.normalizeGenre(t.genre) : (t.genre || 'Sin género'));
      const gWrap = document.createElement('div');
      const hBar = document.createElement('div');
      hBar.className = 'hygiene-bar';
      hBar.innerHTML = `
        <button class="pill-btn ${state.genreHygiene === 'all' ? 'primary' : ''}" data-hyg="all">${t('hygiene_all')}</button>
        <button class="pill-btn ${state.genreHygiene === 'no_genre' ? 'primary' : ''}" data-hyg="no_genre">${t('hygiene_no_genre')}</button>
        <button class="pill-btn ${state.genreHygiene === 'no_art' ? 'primary' : ''}" data-hyg="no_art">${t('hygiene_no_art')}</button>
        <button class="pill-btn ${state.genreRawMode ? 'primary' : ''}" id="btn-genre-raw">${t('hygiene_raw')}</button>`;
      renderGrouped(gWrap, 'Géneros', keyFn, baseList);
      root.innerHTML = '';
      root.appendChild(hBar);
      root.appendChild(gWrap);
      hBar.querySelectorAll('[data-hyg]').forEach((b) => { b.onclick = () => { state.genreHygiene = b.dataset.hyg; renderMain(); }; });
      $('btn-genre-raw').onclick = () => { state.genreRawMode = !state.genreRawMode; renderMain(); };
      break;
    }
    case 'composers': renderGrouped(root, 'Compositores & Obras', (t) => t.composer || t.work || 'Sin compositor'); break;
    case 'quality': renderGrouped(root, 'DSD / Hi-Res', (t) => ({ DSD: 'DSD / SACD', HIRES: 'Hi-Res 24-bit+', LOSSLESS: 'Lossless CD (SQ)', LOSSY: 'Standard' }[t.qualityTier] || 'Audio')); break;
    case 'folders': renderFolders(root); break;
    case 'favorites': {
      const favSet = new Set(state.bootstrap?.collections?.favorites || []);
      renderTrackCollection(root, 'Favoritos', state.tracks.filter((t) => favSet.has(t.id)));
      break;
    }
    case 'playlists': renderPlaylists(root); break;
    case 'repos': renderRepos(root); break;
    case 'dac': renderDacEq(root); break;
    case 'connect': renderConnect(root); break;
  }
}

function albumCardHtml(rep, clickAttr = 'data-album', clickVal = null) {
  const albumName = rep.album || rep.folderName || 'Álbum';
  const [bcls, btxt] = badgeClassAndText(rep);
  const val = clickVal ?? albumName;
  return `
    <div class="album-card" ${clickAttr}="${esc(val)}">
      <div class="album-art">
        <img loading="lazy" decoding="async" src="${artUrl(rep.id)}" onerror="this.style.display='none'" alt="" />
        ${SVG.note}
        ${btxt ? `<div class="obi-strip ${bcls}" data-obi-track="${esc(rep.id)}" title="Abrir libreto digital y rango dinámico (DR)"><span class="obi-cap">${bcls === 'dsd' ? 'SACD' : (bcls === 'hr' ? '24B' : 'PCM')}</span><span class="obi-rule"></span><span class="obi-jp">${bcls === 'dsd' ? '超高音質盤' : (bcls === 'hr' ? '高音質録音' : '原盤忠実')}</span><span class="obi-seal">${esc(btxt.replace('SACD ', '').replace('DSD64', 'DSD'))}</span></div>` : ''}
      </div>
      <div class="album-name">${esc(clickAttr === 'data-play-track' ? rep.title : albumName)}</div>
      <div class="album-meta-row">
        <span class="album-artist">${esc(rep.artist)}</span>
        <span class="q-badge ${bcls}">${esc(btxt)}</span>
      </div>
    </div>`;
}

function bindAlbumClicks(root) {
  root.querySelectorAll('[data-obi-track]').forEach((obi) => {
    obi.onclick = (e) => {
      e.stopPropagation();
      const tr = state.tracksById.get(obi.dataset.obiTrack);
      if (tr && window.KairoStudio) window.KairoStudio.openGatefoldModal(tr);
    };
  });
  root.querySelectorAll('[data-album]').forEach((card) => {
    card.onclick = () => {
      const alb = card.dataset.album;
      const list = state.tracks.filter((t) => (t.album || t.folderName || 'Álbum').toLowerCase() === alb.toLowerCase());
      state.drilldown = { title: alb, tracks: list };
      renderMain();
    };
  });
}

function renderHome(root) {
  const recentIds = state.bootstrap?.collections?.recent || [];
  const favIds = state.bootstrap?.collections?.favorites || [];
  const seen = new Set();
  const recentAlbums = [];
  for (const id of recentIds) {
    const t = state.tracksById.get(id);
    if (!t) continue;
    const k = (t.album || t.folderName).toLowerCase();
    if (!seen.has(k)) { seen.add(k); recentAlbums.push(t); }
  }
  const sorted = [...state.tracks].sort((a, b) => (b.addedEpochMs || 0) - (a.addedEpochMs || 0));
  for (const t of sorted) {
    if (recentAlbums.length >= 12) break;
    const k = (t.album || t.folderName).toLowerCase();
    if (!seen.has(k)) { seen.add(k); recentAlbums.push(t); }
  }

  const dsdTracks = state.tracks.filter((t) => t.isDsd || t.isSacdIso);
  const hrTracks  = state.tracks.filter((t) => !t.isDsd && !t.isSacdIso && ((t.sampleRateHz || 0) >= 88200 || (t.bitsPerSample || 0) >= 24));
  const favTracks = favIds.map((id) => state.tracksById.get(id)).filter(Boolean);

  // Masters DSD / Hi-Res únicos por álbum
  const hiResSeen = new Set();
  const hiResAlbums = [];
  for (const t of [...dsdTracks, ...hrTracks]) {
    if (hiResAlbums.length >= 8) break;
    const k = (t.album || t.folderName).toLowerCase();
    if (!hiResSeen.has(k)) { hiResSeen.add(k); hiResAlbums.push(t); }
  }

  // Géneros top con carátulas
  const gMap = new Map();
  for (const t of state.tracks) {
    const g = window.KairoStudio ? window.KairoStudio.normalizeGenre(t.genre) : (t.genre || 'Sin género');
    if (!gMap.has(g)) gMap.set(g, []);
    gMap.get(g).push(t);
  }
  const topGenres = [...gMap.entries()].sort((a, b) => b[1].length - a[1].length).slice(0, 6);

  root.innerHTML = `
    <div class="row-between" style="margin-bottom:16px;">
      <h1 class="page-title" style="margin:0;">Inicio</h1>
      <div style="display:flex;gap:8px;">
        ${state.tracks.length ? `<button class="pill-btn primary" id="btn-home-shuffle">${SVG.play}<span>Aleatorio Hi-Fi</span></button>` : ''}
        <button class="pill-btn" id="btn-home-folder">${SVG.folder}<span>Añadir carpeta</span></button>
        <button class="pill-btn" id="btn-home-file">Abrir archivo</button>
      </div>
    </div>
    ${state.tracks.length ? `
      <div class="home-stats-grid">
        <div class="home-stat-box" data-go-view="songs"><div class="home-stat-k">Biblioteca</div><div class="home-stat-v">${state.tracks.length}</div></div>
        <div class="home-stat-box" data-go-view="quality"><div class="home-stat-k">DSD / SACD</div><div class="home-stat-v" style="color:var(--gold)">${dsdTracks.length}</div></div>
        <div class="home-stat-box" data-go-view="quality"><div class="home-stat-k">Hi-Res 24-bit+</div><div class="home-stat-v" style="color:var(--green)">${hrTracks.length}</div></div>
        <div class="home-stat-box" data-go-view="favorites"><div class="home-stat-k">Favoritos</div><div class="home-stat-v" style="color:var(--crimson)">${favTracks.length}</div></div>
      </div>

      ${recentAlbums.length ? `
        <div class="section-hdr">Reproducido y agregado recientemente</div>
        <div class="album-row" style="margin-bottom:22px;">${recentAlbums.map((t) => albumCardHtml(t)).join('')}</div>
      ` : ''}

      ${hiResAlbums.length ? `
        <div class="section-hdr">Masters DSD &amp; Hi-Res</div>
        <div class="album-row" style="margin-bottom:22px;">${hiResAlbums.map((t) => albumCardHtml(t)).join('')}</div>
      ` : ''}

      ${favTracks.length ? `
        <div class="section-hdr">Favoritos rápidos</div>
        <div class="album-row" style="margin-bottom:22px;">${favTracks.slice(0, 8).map((t) => albumCardHtml(t, 'data-play-track', t.id)).join('')}</div>
      ` : ''}

      ${topGenres.length ? `
        <div class="section-hdr">Explorar por Género</div>
        <div class="visual-grid" style="margin-bottom:22px;">
          ${topGenres.map(([gName, gList], gi) => {
            const covers = [];
            const seenA = new Set();
            for (const x of gList) {
              const ak = (x.album || x.id).toLowerCase();
              if (!seenA.has(ak)) { seenA.add(ak); covers.push(x.id); if (covers.length >= 4) break; }
            }
            const single = covers.length < 4;
            return `<div class="mosaic-card" data-home-genre="${gi}">
              <div class="mosaic-art ${single ? 'single' : ''}">
                ${(single ? covers.slice(0, 1) : covers).map((cid) => `<img loading="lazy" src="${artUrl(cid)}" onerror="this.style.visibility='hidden'" alt="" />`).join('')}
                <button class="mosaic-play-fab" data-play-hg="${gi}">${SVG.play}</button>
              </div>
              <div class="album-name">${esc(gName)}</div>
              <div class="album-artist">${gList.length} pistas</div>
            </div>`;
          }).join('')}
        </div>
      ` : ''}
    ` : `
      <div class="panel-card" style="text-align:center;padding:42px;">
        <h3 style="margin-bottom:8px;">Tu biblioteca Hi-Fi está lista</h3>
        <p style="color:var(--text-2);font-size:13px;margin-bottom:18px;">Añade tus carpetas (.dsf, .dff, SACD .iso, .flac, .wav, .mp3) para escuchar en WASAPI Exclusive Bit-Perfect o ASIO.</p>
        <button class="pill-btn primary" id="btn-home-folder-empty">${SVG.folder}<span>Añadir carpeta</span></button>
      </div>
    `}`;
  bindAlbumClicks(root);
  root.querySelectorAll('[data-play-track]').forEach((el) => {
    el.onclick = () => playTrack(el.dataset.playTrack, favTracks);
  });
  root.querySelectorAll('[data-go-view]').forEach((el) => {
    el.onclick = () => {
      state.view = el.dataset.goView; state.drilldown = null;
      document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === state.view));
      renderMain();
    };
  });
  root.querySelectorAll('[data-home-genre]').forEach((el) => {
    el.onclick = () => { const [n, l] = topGenres[Number(el.dataset.homeGenre)]; state.drilldown = { title: n, tracks: l }; renderMain(); };
  });
  root.querySelectorAll('[data-play-hg]').forEach((el) => {
    el.onclick = (e) => { e.stopPropagation(); const [, l] = topGenres[Number(el.dataset.playHg)]; if (l.length) playTrack(l[0].id, l); };
  });
  $('btn-home-shuffle')?.addEventListener('click', () => {
    const shuf = [...state.tracks].sort(() => Math.random() - 0.5);
    if (shuf.length) playTrack(shuf[0].id, shuf);
  });
  $('btn-home-folder')?.addEventListener('click', pickFolderAction);
  $('btn-home-folder-empty')?.addEventListener('click', pickFolderAction);
  $('btn-home-file')?.addEventListener('click', pickFileAction);
}

function renderSearch(root) {
  const q = state.searchQuery.trim().toLowerCase();
  const filtered = q ? state.tracks.filter((t) =>
    (t.title || '').toLowerCase().includes(q) || (t.artist || '').toLowerCase().includes(q) || (t.album || '').toLowerCase().includes(q)
  ) : state.tracks.slice(0, 120);

  root.innerHTML = `
    <h1 class="page-title">Buscar</h1>
    <div class="input-row">
      <input class="text-input" id="search-box" placeholder="Canciones, artistas, álbumes..." value="${esc(state.searchQuery)}" />
    </div>
    <div id="search-results"></div>`;
  const box = $('search-box');
  box.focus();
  const runFtsSearch = (raw) => {
    const reqId = ++state._searchReqId;
    clearTimeout(state._searchTimer);
    const trimmed = raw.trim();
    if (!trimmed) {
      renderTracksBody($('search-results'), state.tracks.slice(0, 120), false);
      return;
    }
    state._searchTimer = setTimeout(async () => {
      try {
        const page = await api(`/api/library?paged=1&q=${encodeURIComponent(trimmed)}&limit=300`);
        if (reqId !== state._searchReqId || state.view !== 'search') return;
        const items = page?.items || [];
        renderTracksBody($('search-results'), items, false);
      } catch (_) {}
    }, 120);
  };
  box.oninput = () => {
    state.searchQuery = box.value;
    const qq = state.searchQuery.trim().toLowerCase();
    const list = qq ? state.tracks.filter((t) =>
      (t.title || '').toLowerCase().includes(qq) || (t.artist || '').toLowerCase().includes(qq) || (t.album || '').toLowerCase().includes(qq)
    ) : state.tracks.slice(0, 120);
    renderTracksBody($('search-results'), list, false);
    runFtsSearch(state.searchQuery);
  };
  renderTracksBody($('search-results'), filtered, false);
  if (q) runFtsSearch(state.searchQuery);
}

function renderAlbums(root) {
  const map = new Map();
  for (const t of state.tracks) {
    const k = t.album || t.folderName || 'Álbum';
    if (!map.has(k)) map.set(k, t);
  }
  const albums = [...map.values()].sort((a, b) => (a.album || a.folderName).localeCompare(b.album || b.folderName));
  root.innerHTML = `<h1 class="page-title">Álbumes</h1><div class="album-grid">${albums.map((t) => albumCardHtml(t)).join('')}</div>`;
  bindAlbumClicks(root);
}

function renderGrouped(root, title, keyFn, sourceTracks = null) {
  const map = new Map();
  for (const t of (sourceTracks || state.tracks)) {
    const k = keyFn(t);
    if (!map.has(k)) map.set(k, []);
    map.get(k).push(t);
  }
  const entries = [...map.entries()].sort((a, b) => a[0].localeCompare(b[0]));
  root.innerHTML = `<h1 class="page-title">${esc(title)}</h1><div class="visual-grid">` +
    entries.map(([name, list], i) => {
      const covers = [];
      const seenA = new Set();
      for (const t of list) {
        const ak = (t.album || t.id).toLowerCase();
        if (!seenA.has(ak)) { seenA.add(ak); covers.push(t.id); if (covers.length >= 4) break; }
      }
      const single = covers.length < 4;
      return `
      <div class="mosaic-card" data-gidx="${i}">
        <div class="mosaic-art ${single ? 'single' : ''}">
          ${(single ? covers.slice(0, 1) : covers).map((cid) => `<img loading="lazy" src="${artUrl(cid)}" onerror="this.style.visibility='hidden'" alt="" />`).join('')}
          <button class="mosaic-play-fab" data-playg="${i}" title="Reproducir">${SVG.play}</button>
        </div>
        <div class="album-name">${esc(name)}</div>
        <div class="album-artist">${list.length} pistas</div>
      </div>`;
    }).join('') + `</div>`;
  root.querySelectorAll('[data-gidx]').forEach((el) => {
    el.onclick = () => { const [n, l] = entries[Number(el.dataset.gidx)]; state.drilldown = { title: n, tracks: l }; renderMain(); };
  });
  root.querySelectorAll('[data-playg]').forEach((el) => {
    el.onclick = (e) => { e.stopPropagation(); const [, l] = entries[Number(el.dataset.playg)]; if (l.length) playTrack(l[0].id, l); };
  });
}

function renderTrackCollection(root, title, tracks, showBack = false) {
  const qRaw = state.collectionFilter || '';
  const sortMode = state.collectionSort || 'DEFAULT';
  const tierRank = (t) => ({ DSD: 4, HIRES: 3, LOSSLESS: 2, LOSSY: 1 }[t.qualityTier] || 0);
  const filterTracks = (q, sm = state.collectionSort || 'DEFAULT') => {
    const qq = q.trim().toLowerCase();
    let list = !qq ? tracks : tracks.filter((t) =>
      (t.title || '').toLowerCase().includes(qq) ||
      (t.artist || '').toLowerCase().includes(qq) ||
      (t.album || '').toLowerCase().includes(qq) ||
      (t.composer || '').toLowerCase().includes(qq) ||
      (t.work || '').toLowerCase().includes(qq)
    );
    if (sm === 'TITLE') list = [...list].sort((a, b) => (a.title || '').localeCompare(b.title || ''));
    else if (sm === 'ARTIST') list = [...list].sort((a, b) => (a.artist || '').localeCompare(b.artist || ''));
    else if (sm === 'DURATION') list = [...list].sort((a, b) => (b.durationMs || 0) - (a.durationMs || 0));
    else if (sm === 'QUALITY') list = [...list].sort((a, b) => tierRank(b) - tierRank(a) || (b.sampleRateHz || 0) - (a.sampleRateHz || 0));
    return list;
  };
  const initialFiltered = filterTracks(qRaw, sortMode);

  root.innerHTML = `
    <div class="row-between" style="margin-bottom:14px;">
      <div style="display:flex;align-items:center;gap:10px;">
        ${showBack ? `<button class="pill-btn" id="btn-back" aria-label="Volver">${SVG.back}</button>` : ''}
        <div>
          <h1 class="page-title" style="margin-bottom:2px;">${esc(title)}</h1>
          <div id="collection-count" style="font-size:12px;color:var(--text-2)">${qRaw.trim() ? `${initialFiltered.length} de ${tracks.length} canciones` : `${tracks.length} canciones`}</div>
        </div>
      </div>
      <div style="display:flex;align-items:center;gap:8px;">
        <select id="collection-sort" class="pill-btn" aria-label="Ordenar lista" style="background:var(--surface-2);color:var(--text-1);border:1px solid var(--border);">
          <option value="DEFAULT" ${sortMode === 'DEFAULT' ? 'selected' : ''}>Orden: Original</option>
          <option value="TITLE" ${sortMode === 'TITLE' ? 'selected' : ''}>Título (A-Z)</option>
          <option value="ARTIST" ${sortMode === 'ARTIST' ? 'selected' : ''}>Artista (A-Z)</option>
          <option value="DURATION" ${sortMode === 'DURATION' ? 'selected' : ''}>Duración</option>
          <option value="QUALITY" ${sortMode === 'QUALITY' ? 'selected' : ''}>Calidad Hi-Res</option>
        </select>
        <button class="pill-btn" id="btn-view-toggle" title="Cambiar vista Grilla / Lista" aria-label="Cambiar vista Grilla o Lista">${state.songsGridMode ? SVG.list : SVG.grid}</button>
        ${tracks.length ? `<button class="pill-btn primary" id="btn-play-all" aria-label="Reproducir todo">${SVG.play}<span>Reproducir todo</span></button>` : ''}
      </div>
    </div>
    ${tracks.length > 0 ? `
      <div class="folder-search-bar">
        ${SVG.search}
        <input id="collection-filter-input" type="text" aria-label="Buscar dentro de ${esc(title)}" placeholder="Buscar dentro de ${esc(title)} (título, artista, compositor, obra)..." value="${esc(qRaw)}" autocomplete="off" />
        <button id="collection-filter-clear" class="folder-search-clear ${qRaw ? '' : 'hidden'}" title="Limpiar" aria-label="Limpiar búsqueda">${SVG.close}</button>
      </div>` : ''}
    <div id="tracks-mount"></div>`;

  $('btn-back')?.addEventListener('click', () => { state.drilldown = null; state.collectionFilter = ''; renderMain(); });
  $('btn-play-all')?.addEventListener('click', () => {
    const list = filterTracks(state.collectionFilter || '', state.collectionSort || 'DEFAULT');
    if (list.length) playTrack(list[0].id, list);
  });
  $('btn-view-toggle').onclick = () => { state.songsGridMode = !state.songsGridMode; renderMain(); };

  const inp = $('collection-filter-input');
  const clr = $('collection-filter-clear');
  const srt = $('collection-sort');
  const updateFiltered = () => {
    const q = inp ? inp.value : '';
    state.collectionFilter = q;
    if (srt) state.collectionSort = srt.value;
    if (clr) clr.classList.toggle('hidden', !q);
    const filtered = filterTracks(q, state.collectionSort || 'DEFAULT');
    const cnt = $('collection-count');
    if (cnt) cnt.textContent = q.trim() ? `${filtered.length} de ${tracks.length} canciones` : `${tracks.length} canciones`;
    renderTracksBody($('tracks-mount'), filtered, state.songsGridMode);
  };
  if (inp) inp.oninput = updateFiltered;
  if (srt) srt.onchange = updateFiltered;
  if (clr) clr.onclick = () => { inp.value = ''; updateFiltered(); inp.focus(); };

  renderTracksBody($('tracks-mount'), initialFiltered, state.songsGridMode);
}

function renderTracksBody(mount, tracks, gridMode) {
  if (state._vScrollCleanup) { state._vScrollCleanup(); state._vScrollCleanup = null; }
  if (!mount) return;
  if (!tracks.length) {
    mount.innerHTML = '<div class="lyrics-empty" style="height:160px;">Sin canciones</div>';
    return;
  }

  if (gridMode) {
    const BATCH = 120;
    let rendered = Math.min(BATCH, tracks.length);
    const grid = document.createElement('div');
    grid.className = 'album-grid';
    grid.innerHTML = tracks.slice(0, rendered).map((t) => albumCardHtml(t, 'data-play-track', t.id)).join('');
    mount.innerHTML = '';
    mount.appendChild(grid);
    grid.onclick = (e) => {
      const card = e.target.closest('[data-play-track]');
      if (card) playTrack(card.dataset.playTrack, tracks);
    };
    if (rendered < tracks.length && typeof IntersectionObserver !== 'undefined') {
      const sentinel = document.createElement('div');
      sentinel.style.height = '1px';
      mount.appendChild(sentinel);
      const io = new IntersectionObserver((entries) => {
        if (!entries.some((en) => en.isIntersecting)) return;
        const nextEnd = Math.min(tracks.length, rendered + BATCH);
        if (nextEnd <= rendered) return;
        grid.insertAdjacentHTML('beforeend', tracks.slice(rendered, nextEnd).map((t) => albumCardHtml(t, 'data-play-track', t.id)).join(''));
        rendered = nextEnd;
        if (rendered >= tracks.length) { io.disconnect(); sentinel.remove(); }
      }, { root: $('content-scroll'), rootMargin: '400px' });
      io.observe(sentinel);
      state._vScrollCleanup = () => io.disconnect();
    }
    return;
  }

  const scroller = $('content-scroll');
  const favSet = new Set(state.bootstrap?.collections?.favorites || []);
  const curId = state.status?.trackId || '';
  const ROW_H = 59;
  const OVERSCAN = 10;

  const container = document.createElement('div');
  container.className = 'track-list-virtual';
  container.style.cssText = `position:relative;height:${tracks.length * ROW_H}px;`;
  const win = document.createElement('div');
  win.className = 'track-list-window';
  win.style.cssText = 'position:absolute;left:0;right:0;top:0;display:flex;flex-direction:column;gap:3px;will-change:transform;';
  container.appendChild(win);
  const sortNow = state.collectionSort || 'DEFAULT';
  const hdr = document.createElement('div');
  hdr.className = 'songs-header-row';
  hdr.innerHTML = `
    <span>#</span>
    <button class="${sortNow === 'TITLE' ? 'active' : ''}" data-csort="TITLE">Título / Artista</button>
    <button class="${sortNow === 'ARTIST' ? 'active' : ''}" data-csort="ARTIST">Álbum / Artista</button>
    <button class="${sortNow === 'QUALITY' ? 'active' : ''}" data-csort="QUALITY">Formato</button>
    <button class="${sortNow === 'QUALITY' ? 'active' : ''}" data-csort="QUALITY">Rate / Bit</button>
    <button class="${sortNow === 'DURATION' ? 'active' : ''}" data-csort="DURATION">Duración</button>
    <span style="text-align:right">Acciones</span>`;
  mount.innerHTML = '';
  mount.appendChild(hdr);
  mount.appendChild(container);
  hdr.querySelectorAll('[data-csort]').forEach((b) => {
    b.onclick = () => {
      state.collectionSort = b.dataset.csort;
      const srtEl = $('collection-sort');
      if (srtEl) srtEl.value = b.dataset.csort;
      srtEl?.dispatchEvent(new Event('change'));
    };
  });

  const rowHtml = (t) => {
    const [bcls, btxt] = badgeClassAndText(t);
    const isFav = favSet.has(t.id);
    const srTxt = t.sampleRateHz ? (t.sampleRateHz >= 1000000 ? `${(t.sampleRateHz / 1e6).toFixed(1)} MHz` : `${(t.sampleRateHz / 1000).toFixed(t.sampleRateHz % 1000 ? 1 : 0)} kHz`) : '—';
    const techTxt = t.isDsd || t.isSacdIso ? `DSD · ${srTxt}` : `${srTxt}${t.bitDepth ? ` · ${t.bitDepth}b` : ''}`;
    return `
      <div class="track-row ${t.id === curId ? 'playing' : ''}" data-id="${esc(t.id)}">
        <div class="track-thumb"><img loading="lazy" src="${artUrl(t.id)}" onerror="this.style.display='none'" alt="" />${SVG.note}</div>
        <div class="track-main">
          <div class="track-title">${esc(t.title)}</div>
          <div class="track-sub">${esc(t.artist)}</div>
        </div>
        <div class="track-album">${esc(t.album)}</div>
        <span class="q-badge ${bcls}">${esc(btxt)}</span>
        <span class="track-tech">${esc(techTxt)}</span>
        <span class="track-dur">${fmtMs(t.durationMs)}</span>
        <div class="track-ops">
          <button class="tiny-btn ${isFav ? 'fav' : ''}" data-fav="${esc(t.id)}" title="Favorito">${SVG.heart}</button>
          <button class="tiny-btn" data-q="${esc(t.id)}" title="Añadir a cola">${SVG.queueAdd}</button>
          <button class="tiny-btn" data-pl="${esc(t.id)}" title="Añadir a playlist">${SVG.plAdd}</button>
        </div>
      </div>`;
  };

  let lastStart = -1;
  let lastEnd = -1;
  let rafId = 0;
  let rowStride = ROW_H;

  const paintWindow = () => {
    rafId = 0;
    if (!container.isConnected) return;
    const scRect = scroller ? scroller.getBoundingClientRect() : { top: 0, height: window.innerHeight };
    const ctRect = container.getBoundingClientRect();
    const viewTop = Math.max(0, scRect.top - ctRect.top);
    const viewH = Math.max(300, scRect.height || window.innerHeight);
    const startIdx = Math.max(0, Math.floor(viewTop / rowStride) - OVERSCAN);
    const endIdx = Math.min(tracks.length, Math.ceil((viewTop + viewH) / rowStride) + OVERSCAN);
    if (startIdx === lastStart && endIdx === lastEnd) return;
    lastStart = startIdx;
    lastEnd = endIdx;
    win.style.transform = `translate3d(0,${startIdx * rowStride}px,0)`;
    win.innerHTML = tracks.slice(startIdx, endIdx).map(rowHtml).join('');
    if (startIdx === 0 && win.firstElementChild && endIdx > 1) {
      const measured = win.firstElementChild.getBoundingClientRect().height + 3;
      if (measured > 30 && Math.abs(measured - rowStride) > 1.5) {
        rowStride = measured;
        container.style.height = `${tracks.length * rowStride}px`;
      }
    }
  };

  const onScroll = () => {
    if (!rafId) rafId = requestAnimationFrame(paintWindow);
  };

  const onClick = async (e) => {
    const favBtn = e.target.closest('[data-fav]');
    if (favBtn) {
      e.stopPropagation();
      const r = await api('/api/favorite', 'POST', { trackId: favBtn.dataset.fav });
      state.bootstrap.collections = r.collections;
      toast(r.added ? 'Añadida a Favoritos' : 'Quitada de Favoritos');
      renderMain();
      return;
    }
    const qBtn = e.target.closest('[data-q]');
    if (qBtn) {
      e.stopPropagation();
      await api('/api/queue/add', 'POST', { trackId: qBtn.dataset.q });
      toast('Añadida a la cola');
      renderQueuePanels(true);
      return;
    }
    const plBtn = e.target.closest('[data-pl]');
    if (plBtn) {
      e.stopPropagation();
      openPlaylistModal(plBtn.dataset.pl);
      return;
    }
    const row = e.target.closest('.track-row');
    if (row && row.dataset.id) playTrack(row.dataset.id, tracks);
  };

  mount.onclick = onClick;
  if (scroller) scroller.addEventListener('scroll', onScroll, { passive: true });
  window.addEventListener('resize', onScroll, { passive: true });
  state._vScrollCleanup = () => {
    if (rafId) { cancelAnimationFrame(rafId); rafId = 0; }
    if (scroller) scroller.removeEventListener('scroll', onScroll);
    window.removeEventListener('resize', onScroll);
    if (mount.onclick === onClick) mount.onclick = null;
  };
  paintWindow();
}

async function playTrack(trackId, list) {
  stopBrowserRadio();
  const qIds = list ? list.slice(0, 400).map((t) => t.id) : [];
  const r = await api('/api/play', 'POST', { trackId, queueIds: qIds });
  if (!r.ok) toast(`Error: ${r.status?.lastError || 'No se pudo reproducir'}`);
  else {
    state.bootstrap = await api('/api/bootstrap');
    renderQueuePanels(true);
  }
}

function renderFolders(root) {
  const folders = state.bootstrap?.collections?.folders || [];
  const fImgs = state.bootstrap?.folderImages || {};
  root.innerHTML = `
    <div class="row-between" style="margin-bottom:16px;">
      <div>
        <h1 class="page-title" style="margin-bottom:2px;">Carpetas</h1>
        <div style="font-size:12px;color:var(--text-2)">${state.status?.isScanning ? esc(state.status.scanProgress) : `${folders.length} carpetas · ${state.tracks.length} canciones`}</div>
      </div>
      <div style="display:flex;gap:8px;">
        <button class="pill-btn" id="btn-rescan">Reescanear</button>
        <button class="pill-btn primary" id="btn-add-dir">${SVG.folder}<span>Añadir carpeta</span></button>
      </div>
    </div>
    <div class="visual-grid">
    ${folders.map((f) => {
    const fTracks = tracksInFolder(f);
    const shortName = f.split('\\').filter(Boolean).pop() || f;
    const hasCustom = !!fImgs[f];
    const coverSrc = hasCustom
      ? `/api/folder-art?folder=${encodeURIComponent(f)}&t=${state.folderArtTick || 1}`
      : (fTracks.length ? artUrl(fTracks[0].id) : '');
    return `
        <div class="mosaic-card" data-open-folder="${esc(f)}">
          <div class="mosaic-art single">
            ${coverSrc ? `<img loading="lazy" src="${coverSrc}" onerror="this.style.visibility='hidden'" alt="" />` : `<div style="width:100%;height:100%;display:flex;align-items:center;justify-content:center;color:var(--text-muted);">${SVG.folder}</div>`}
            ${fTracks.length ? `<button class="mosaic-play-fab" data-play-folder="${esc(f)}" title="Reproducir">${SVG.play}</button>` : ''}
          </div>
          <div class="album-name" title="${esc(f)}">${esc(shortName)}</div>
          <div class="row-between" style="margin-top:4px;">
            <span class="album-artist">${fTracks.length} canciones</span>
            <div style="display:flex;gap:4px;">
              <button class="tiny-btn" data-img-folder="${esc(f)}" title="Cambiar imagen de carpeta" style="font-size:11px;padding:2px 6px;">IMG</button>
              <button class="tiny-btn" data-rmf="${esc(f)}" title="Quitar carpeta">${SVG.trash}</button>
            </div>
          </div>
        </div>`;
  }).join('')}</div>`;

  $('btn-add-dir').onclick = pickFolderAction;
  $('btn-rescan').onclick = async () => { await api('/api/rescan', 'POST'); toast('Reescaneando carpetas...'); };
  root.querySelectorAll('[data-open-folder]').forEach((card) => {
    card.onclick = () => {
      const f = card.dataset.openFolder;
      const shortName = f.split('\\').filter(Boolean).pop() || f;
      state.collectionFilter = '';
      state.drilldown = { title: shortName, tracks: tracksInFolder(f), folderFilter: f };
      renderMain();
    };
  });
  root.querySelectorAll('[data-img-folder]').forEach((b) => {
    b.onclick = async (e) => {
      e.stopPropagation();
      const r = await api('/api/folder-art', 'POST', { folder: b.dataset.imgFolder });
      if (r.ok) {
        state.bootstrap.folderImages = r.folderImages || {};
        state.folderArtTick = Date.now();
        toast('Imagen de carpeta actualizada');
        renderMain();
      }
    };
  });
  root.querySelectorAll('[data-play-folder]').forEach((b) => {
    b.onclick = (e) => {
      e.stopPropagation();
      const list = tracksInFolder(b.dataset.playFolder);
      if (list.length) playTrack(list[0].id, list);
    };
  });
  root.querySelectorAll('[data-rmf]').forEach((b) => {
    b.onclick = async (e) => {
      e.stopPropagation();
      const r = await api('/api/folders/remove', 'POST', { path: b.dataset.rmf });
      state.bootstrap.collections = r.collections;
      renderMain();
    };
  });
}

function renderPlaylists(root) {
  const pls = state.bootstrap?.collections?.playlists || [];
  root.innerHTML = `
    <div class="row-between" style="margin-bottom:16px;">
      <h1 class="page-title" style="margin-bottom:0;">Playlists</h1>
      <button class="pill-btn primary" id="btn-new-pl">Nueva playlist</button>
    </div>
    ${pls.length ? pls.map((p) => `
      <div class="panel-card clickable row-between" data-openpl="${esc(p.id)}">
        <div><div style="font-size:14px;font-weight:600">${esc(p.name)}</div><div style="font-size:11.5px;color:var(--text-2)">${p.trackIds.length} canciones</div></div>
        <button class="tiny-btn" data-delpl="${esc(p.id)}">${SVG.trash}</button>
      </div>`).join('') : '<div class="panel-card" style="color:var(--text-2);font-size:13px;">Aún no tienes playlists.</div>'}`;
  $('btn-new-pl').onclick = () => openPlaylistModal(null);
  root.querySelectorAll('[data-openpl]').forEach((el) => {
    el.onclick = () => {
      const pl = pls.find((p) => p.id === el.dataset.openpl);
      if (!pl) return;
      state.drilldown = { title: pl.name, tracks: pl.trackIds.map((id) => state.tracksById.get(id)).filter(Boolean) };
      renderMain();
    };
  });
  root.querySelectorAll('[data-delpl]').forEach((b) => {
    b.onclick = async (e) => {
      e.stopPropagation();
      const r = await api('/api/playlist/delete', 'POST', { playlistId: b.dataset.delpl });
      state.bootstrap.collections = r.collections;
      renderMain();
    };
  });
}

function renderRepos(root) {
  const saved = state.bootstrap?.collections?.repos || [];
  const nasUrl = localStorage.getItem('hifi_nas_url') || '';
  const nasUser = localStorage.getItem('hifi_nas_user') || '';
  const nasType = localStorage.getItem('hifi_nas_type') || 'subsonic';
  let savedNas = [];
  try { savedNas = JSON.parse(localStorage.getItem('kairo_saved_nas_v1') || '[]'); } catch (_) {}
  root.innerHTML = `
    <div class="narrow-admin-wrap">
    <h1 class="page-title">Repositorios &amp; NAS (Subsonic / WebDAV)</h1>
    <p class="page-sub">Conecta tu servidor Navidrome/Subsonic, carpeta WebDAV, Open Lossless Archive o registry.json con caché local.</p>
    ${savedNas.length ? `
      <div class="section-hdr" style="margin-top:4px;">Servidores guardados (${savedNas.length})</div>
      <div class="nas-card-grid">
        ${savedNas.map((srv, idx) => `
          <div class="nas-server-card">
            <div class="row-between">
              <div style="display:flex;align-items:center;gap:8px;min-width:0;">
                <span class="nas-led ${srv.ok === true ? 'ok' : (srv.ok === false ? 'err' : '')}"></span>
                <span style="font-size:13px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(srv.url)}</span>
              </div>
              <span class="q-badge">${esc((srv.type || 'subsonic').toUpperCase())}</span>
            </div>
            <div style="display:flex;gap:6px;">
              <button class="pill-btn primary" style="padding:3px 9px;font-size:11px;" data-nas-use="${idx}">Explorar</button>
              <button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-nas-del="${idx}">Quitar</button>
            </div>
          </div>`).join('')}
      </div>` : ''}
    <div class="panel-card" style="margin-bottom:14px;">
      <div style="font-size:12px;font-weight:700;letter-spacing:.05em;margin-bottom:8px;color:var(--accent);">SERVIDOR NAS / SELF-HOSTED (NAVIDROME · SUBSONIC · WEBDAV)</div>
      <div class="input-row" style="margin-bottom:8px;">
        <select class="pill-btn" id="nas-type" aria-label="Protocolo NAS" style="background:var(--surface-2);color:var(--text-1);border:1px solid var(--border);">
          <option value="subsonic" ${nasType === 'subsonic' ? 'selected' : ''}>Navidrome / Subsonic</option>
          <option value="webdav" ${nasType === 'webdav' ? 'selected' : ''}>WebDAV (Carpeta)</option>
        </select>
        <input class="text-input" id="nas-url" aria-label="URL del servidor NAS" placeholder="http://192.168.1.50:4533 o https://nas.local/music/" value="${esc(nasUrl)}" />
      </div>
      <div class="input-row" style="margin-bottom:8px;">
        <input class="text-input" id="nas-user" aria-label="Usuario NAS" placeholder="Usuario (opcional en WebDAV público)" value="${esc(nasUser)}" />
        <input class="text-input" id="nas-pass" type="password" aria-label="Contraseña NAS" placeholder="Contraseña" />
      </div>
      <div class="input-row" style="margin-bottom:0;">
        <input class="text-input" id="nas-q" aria-label="Buscar en NAS" placeholder="Buscar en Navidrome/Subsonic (vacío = aleatorias)..." />
        <button class="pill-btn primary" id="btn-nas-fetch">Explorar NAS</button>
      </div>
    </div>
    <div class="input-row">
      <input class="text-input" id="repo-q" aria-label="Buscar en archive.org" placeholder="Buscar en archive.org (ej. jazz, classical, 24bit flac)..." />
      <button class="pill-btn primary" id="btn-repo-search">Buscar FLAC</button>
    </div>
    <div class="input-row">
      <input class="text-input" id="repo-url" aria-label="URL de registry.json" placeholder="URL de registry.json personalizado..." />
      <button class="pill-btn" id="btn-repo-load">Cargar JSON</button>
    </div>
    ${saved.length ? `<div style="display:flex;gap:8px;margin-bottom:14px;flex-wrap:wrap">${saved.map((r) => `<button class="pill-btn" data-rurl="${esc(r.url)}">${esc(r.name)}</button>`).join('')}</div>` : ''}
    <div id="repo-list">${state.repoItems.map((it, i) => `
      <div class="panel-card row-between">
        <div><div style="font-size:13px;font-weight:600">${esc(it.title)}</div><div style="font-size:11.5px;color:var(--text-2)">${esc(it.artist)} · ${esc(it.album)}</div></div>
        <div style="display:flex;align-items:center;gap:8px;">
          <span class="q-badge hr">${esc(it.quality)}</span>
          <button class="pill-btn" data-dl="${i}" aria-label="Descargar ${esc(it.title)}">Descargar</button>
        </div>
      </div>`).join('')}</div></div>`;
  $('btn-nas-fetch').onclick = async () => {
    const type = $('nas-type').value;
    const url = $('nas-url').value.trim();
    const username = $('nas-user').value.trim();
    const password = $('nas-pass').value;
    const query = $('nas-q').value.trim();
    if (!url) { toast('Escribe la URL de tu servidor NAS'); return; }
    localStorage.setItem('hifi_nas_url', url);
    localStorage.setItem('hifi_nas_user', username);
    localStorage.setItem('hifi_nas_type', type);
    toast(type === 'subsonic' ? 'Consultando Navidrome / Subsonic...' : 'Listando carpeta WebDAV...');
    const endpoint = type === 'subsonic' ? '/api/repos/subsonic' : '/api/repos/webdav';
    state.repoItems = await api(endpoint, 'POST', { url, username, password, query });
    try {
      const list = JSON.parse(localStorage.getItem('kairo_saved_nas_v1') || '[]').filter((x) => x.url !== url);
      list.unshift({ type, url, username, ok: state.repoItems.length > 0 });
      localStorage.setItem('kairo_saved_nas_v1', JSON.stringify(list.slice(0, 8)));
    } catch (_) {}
    toast(state.repoItems.length ? `${state.repoItems.length} pistas encontradas en NAS` : 'No se encontraron pistas (revisa URL o credenciales)');
    renderMain();
  };
  root.querySelectorAll('[data-nas-use]').forEach((b) => {
    b.onclick = () => {
      const srv = savedNas[Number(b.dataset.nasUse)];
      if (!srv) return;
      $('nas-type').value = srv.type || 'subsonic';
      $('nas-url').value = srv.url || '';
      $('nas-user').value = srv.username || '';
      $('btn-nas-fetch').click();
    };
  });
  root.querySelectorAll('[data-nas-del]').forEach((b) => {
    b.onclick = () => {
      const next = savedNas.filter((_, i) => i !== Number(b.dataset.nasDel));
      localStorage.setItem('kairo_saved_nas_v1', JSON.stringify(next));
      renderMain();
    };
  });
  $('btn-repo-search').onclick = async () => {
    toast('Buscando en Open Lossless Archive...');
    state.repoItems = await api(`/api/repos/archive?q=${encodeURIComponent($('repo-q').value)}`);
    renderMain();
  };
  $('btn-repo-load').onclick = async () => {
    const u = $('repo-url').value.trim();
    if (!u) return;
    await api('/api/repos/add', 'POST', { name: new URL(u).hostname, url: u });
    state.repoItems = await api(`/api/repos/custom?url=${encodeURIComponent(u)}`);
    state.bootstrap = await api('/api/bootstrap');
    renderMain();
  };
  root.querySelectorAll('[data-dl]').forEach((b) => {
    b.onclick = async () => {
      const it = state.repoItems[Number(b.dataset.dl)];
      toast(`Descargando ${it.title}...`);
      const r = await api('/api/repos/download', 'POST', { downloadUrl: it.downloadUrl, fileName: it.fileName, authHeader: it.authHeader || '' });
      toast(r.ok ? `Descargada y añadida a biblioteca: ${it.title}` : 'Error descargando pista');
    };
  });
}

function renderDacEq(root) {
  const b = state.bootstrap;
  const st = state.status || {};
  const modes = [
    { id: 0, name: 'WASAPI Exclusive', desc: 'Bit-Perfect puro + DoP v1.1 (salta mezclador Windows)' },
    { id: 1, name: 'WASAPI Shared', desc: 'Audio compartido con Windows / Bluetooth' },
    { id: 2, name: 'ASIO Native', desc: 'Driver ASIO directo (PCM Bit-Perfect + Native DSD)' }
  ];
  const eq = b.eq;
  const dt = state.dacTab || 'audio';
  const filteredDevices = (b.devices || []).filter((d) => {
    if (!state.hideMonitorDevices || d.id === b.selectedDeviceId) return true;
    return !/hdmi|display audio|nvidia|amd high definition|asus|monitor|vg2|27e/i.test(d.name || '');
  });

  root.innerHTML = `
    <h1 class="page-title">DAC Bit-Perfect &amp; EQ 64-bit</h1>

    <div class="panel-card" id="update-card" style="margin-top:6px;margin-bottom:12px;padding:10px 14px;">
      <div class="row-between" style="gap:10px;flex-wrap:wrap;">
        <div style="display:flex;align-items:center;gap:10px;min-width:0;flex:1;">
          <span style="font-family:var(--font-mono);font-size:11.5px;font-weight:700;color:var(--text);">KAIRO</span>
          <span id="upd-cur-ver" style="font-family:var(--font-mono);font-size:11px;color:var(--text-2);">v0.6.0-alpha</span>
          <span id="upd-status-txt" style="font-size:11.5px;color:var(--text-2);white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">Comprueba actualizaciones oficiales (SHA-256)</span>
        </div>
        <div style="display:flex;gap:6px;flex-shrink:0;">
          <button class="pill-btn" id="btn-upd-check">Buscar actualización</button>
          <button class="pill-btn primary" id="btn-upd-install" style="display:none">Descargar e instalar</button>
        </div>
      </div>
      <div id="upd-sha-txt" style="font-family:var(--font-mono);font-size:10.5px;color:var(--text-muted);display:none;margin-top:4px;"></div>
      <div id="upd-prog-wrap" style="height:4px;border-radius:1px;background:rgba(255,255,255,0.08);overflow:hidden;display:none;margin-top:6px;">
        <div id="upd-prog-bar" style="height:100%;width:0%;background:var(--crimson);transition:width .2s;"></div>
      </div>
    </div>

    <div class="dac-subtabs" id="dac-subtabs">
      <button class="dac-subtab ${dt === 'audio' ? 'active' : ''}" data-dactab="audio">${t('dac_tab_audio')}</button>
      <button class="dac-subtab ${dt === 'eq' ? 'active' : ''}" data-dactab="eq">${t('dac_tab_eq')}</button>
      <button class="dac-subtab ${dt === 'appearance' ? 'active' : ''}" data-dactab="appearance">${t('dac_tab_appearance')}</button>
      <button class="dac-subtab ${dt === 'system' ? 'active' : ''}" data-dactab="system">${t('dac_tab_system')}</button>
    </div>

    <div class="dac-pane ${dt === 'audio' ? '' : 'hidden'}" data-dacpane="audio">
    <div class="panel-card ${st.isBitPerfect ? 'active' : ''}">
      <div class="row-between">
        <div>
          <div style="font-family:var(--font-mono);font-size:12.5px;font-weight:700;color:${st.isBitPerfect ? 'var(--green)' : '#fff'}">${esc(st.transportLabel || 'Motor WASAPI / ASIO listo')}</div>
          <div style="font-size:12px;color:var(--text-2);margin-top:4px;">Dispositivo: ${esc(st.dacName || '—')} · Formato: ${esc(st.qualityLabel || '—')} · Salida: ${st.outputRateHz || 0} Hz / ${st.outputBits || 0}-bit</div>
          <div style="font-size:11px;color:var(--text-muted);font-family:var(--font-mono);margin-top:3px;">Volumen: ${esc(st.volumeMode || 'HW')} (${st.volumePercent ?? 100}%) · Callbacks: ${st.callbacks || 0} · Underruns: ${st.underruns || 0}</div>
        </div>
        <button class="pill-btn" id="btn-ref-dac">Actualizar</button>
      </div>
    </div>

    <div class="mode-grid">
      ${modes.map((m) => `<div class="mode-card ${m.id === 1 ? 'shared' : ''} ${b.selectedOutputMode === m.id ? 'active' : ''}" data-mode="${m.id}"><h4>${m.name}</h4><p>${m.desc}</p></div>`).join('')}
    </div>

    <div class="row-between" style="margin-bottom:8px;">
      <div class="section-hdr" style="margin:0;border:none;padding:0;">Dispositivos de salida detectados (${filteredDevices.length}/${(b.devices || []).length})</div>
      <button class="pill-btn ${state.hideMonitorDevices ? 'primary' : ''}" id="btn-hide-hdmi" style="font-size:11px;padding:4px 10px;" title="${esc(t('hide_hdmi_sub'))}">${state.hideMonitorDevices ? 'HDMI: OCULTOS' : t('hide_hdmi_title')}</button>
    </div>
    ${filteredDevices.map((d) => {
    const hasProf = !!(b.gearProfiles && b.gearProfiles[d.id]);
    return `
      <div class="panel-card clickable row-between ${b.selectedDeviceId === d.id ? 'active' : ''}" data-dev="${esc(d.id)}" data-asio="${d.supportsAsio ? 1 : 0}">
        <div>
          <div style="font-size:13px;font-weight:600">${esc(d.name)}</div>
          <div style="font-size:11.5px;color:var(--text-2)">${esc(d.backend)} · Máx ${Math.round(d.maxRateHz / 1000)} kHz ${d.supportsDsd ? '· DSD / DoP Ready' : ''} ${d.isDefault ? '· Predeterminado' : ''}</div>
        </div>
        <div style="display:flex;gap:6px;align-items:center;">
          ${hasProf ? '<span class="q-badge green">PERFIL</span>' : ''}
          ${d.supportsDsd ? '<span class="q-badge dsd">DSD READY</span>' : ''}
        </div>
      </div>`;
  }).join('')}

    <div class="panel-card" style="margin-top:10px;">
      <div class="row-between" style="margin-bottom:${Object.keys(b.gearProfiles || {}).length ? '10px' : '0'};">
        <div>
          <div style="font-size:13px;font-weight:600">Smart Gear Profiles (Auto-config por DAC)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Guarda Modo, EQ/AutoEQ, Crossfeed, Resampler y volumen seguro para el DAC seleccionado</div>
        </div>
        <button class="pill-btn primary" id="btn-save-gear-profile">Guardar perfil actual</button>
      </div>
      ${Object.values(b.gearProfiles || {}).map((gp) => `
        <div class="row-between" style="padding-top:8px;border-top:1px solid var(--border);">
          <div>
            <div style="font-size:12.5px;font-weight:600">${esc(gp.deviceName)}</div>
            <div style="font-size:11px;color:var(--text-2)">EQ: ${gp.eqEnabled ? esc(gp.eqPresetName) : 'Bypass'} · Crossfeed: ${esc(gp.crossfeedMode)} · Sinc: ${esc(gp.resampleMode)}${gp.safeVolume >= 0 ? ` · Vol: ${gp.safeVolume}%` : ''}</div>
          </div>
          <button class="pill-btn" data-del-gp="${esc(gp.deviceId)}" title="Eliminar perfil">✕</button>
        </div>
      `).join('')}
    </div>

    <div class="section-hdr" style="margin-top:22px;">Gapless &amp; ReplayGain</div>
    <div class="panel-card">
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Reproducción Gapless (0 ms)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Pre-carga la siguiente pista sin cerrar el DAC para discos en vivo y continuos</div>
        </div>
        <button class="pill-btn ${(b.audioPrefs?.gapless ?? true) ? 'primary' : ''}" id="btn-gapless-toggle">${(b.audioPrefs?.gapless ?? true) ? 'GAPLESS: ON' : 'GAPLESS: OFF'}</button>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Conversión DSD → PCM (Hardware sin DSD)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Automático detecta bocinas/Bluetooth/DAC sin DSD y convierte con filtro Butterworth 28 kHz; Forzar PCM aplica EQ en DSD</div>
        </div>
        <button class="pill-btn ${(b.audioPrefs?.dsdPcmForced ?? false) ? 'primary' : ''}" id="btn-dsdpcm-toggle">${(b.audioPrefs?.dsdPcmForced ?? false) ? 'FORZAR DSD→PCM' : 'AUTO (DSD / PCM)'}</button>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">ReplayGain (Normalización opcional)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Desactivado preserva Bit-Perfect puro; Track/Album nivela volumen desde tags</div>
        </div>
        <div style="display:flex;gap:6px;">
          ${['OFF', 'TRACK', 'ALBUM'].map((rg) => `<button class="pill-btn ${(b.audioPrefs?.replayGainMode || 'OFF') === rg ? 'primary' : ''}" data-rg="${rg}">${rg === 'OFF' ? 'Off (Bit-Perfect)' : rg}</button>`).join('')}
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Crossfeed para audífonos (Bauer / Meier)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Mezcla sutil con micro-retardo para escena sonora natural en tiempo real</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${[['OFF', 'Off'], ['SOFT', 'Suave'], ['BAUER', 'Bauer'], ['MEIER', 'Meier']].map(([k, lbl]) => `<button class="pill-btn ${(b.audioPrefs?.crossfeedMode || 'OFF') === k ? 'primary' : ''}" data-cf="${k}">${lbl}</button>`).join('')}
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Upsampling / Resampler Sinc (Blackman 16-tap)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Nativo mantiene Bit-Perfect; X2/X4 respeta múltiplos de 44.1/48 kHz (aplica al iniciar pista)</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${[['NATIVE', 'Nativo'], ['X2', '2×'], ['X4', '4×'], ['96000', '96k'], ['192000', '192k'], ['384000', '384k']].map(([k, lbl]) => `<button class="pill-btn ${(b.audioPrefs?.resampleMode || 'NATIVE') === k ? 'primary' : ''}" data-rs="${k}">${lbl}</button>`).join('')}
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Conversión PCM → DSD en tiempo real (Modulador SDM)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Solo activo si el DAC/driver soporta ASIO Native DSD o DoP (fallback automático a PCM si no)</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${[['OFF', 'Off'], ['DSD64', 'DSD64'], ['DSD128', 'DSD128'], ['DSD256', 'DSD256']].map(([k, lbl]) => `<button class="pill-btn ${(b.audioPrefs?.pcmToDsdMode || 'OFF') === k ? 'primary' : ''}" data-pcm2dsd="${k}">${lbl}</button>`).join('')}
        </div>
      </div>
    </div>
    </div>

    <div class="dac-pane ${dt === 'appearance' ? '' : 'hidden'}" data-dacpane="appearance">
    <div class="section-hdr">${t('dac_tab_appearance')}</div>
    <div class="panel-card">
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">${t('lang_title')}</div>
          <div style="font-size:11.5px;color:var(--text-2)">${t('lang_sub')}</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${(window.I18N_LANGS || []).map((l) => `<button class="pill-btn ${window.getLang() === l.code ? 'primary' : ''}" data-lang="${l.code}">${esc(l.label)}</button>`).join('')}
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">${t('dyn_accent_title')}</div>
          <div style="font-size:11.5px;color:var(--text-2)">OKLCH seguro con tinta oscura automática y exclusión semántica (Bit-Perfect / DSD / LIVE)</div>
        </div>
        <button class="pill-btn ${state.dynamicAccent ? 'primary' : ''}" id="btn-dyn-accent-toggle">${state.dynamicAccent ? 'DINÁMICO: ON' : 'SEÑAL FIJA'}</button>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">${t('lyrics_style_title')}</div>
          <div style="font-size:11.5px;color:var(--text-2)">${t('lyrics_style_sub')}</div>
        </div>
        <div style="display:flex;gap:6px;">
          <button class="pill-btn ${state.lyricsStyle !== 'basic' ? 'primary' : ''}" data-lstyle="dynamic">${t('lyrics_dynamic')}</button>
          <button class="pill-btn ${state.lyricsStyle === 'basic' ? 'primary' : ''}" data-lstyle="basic">${t('lyrics_basic')}</button>
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">${t('obi_title')}</div>
          <div style="font-size:11.5px;color:var(--text-2)">${t('obi_sub')}</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${[['masters', t('obi_mode_masters')], ['all', t('obi_mode_all')], ['off', t('obi_mode_off')]].map(([k, lbl]) =>
            `<button class="pill-btn ${(state.obiMode || 'masters') === k ? 'primary' : ''}" data-obimode="${k}">${esc(lbl)}</button>`
          ).join('')}
        </div>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Tutorial de bienvenida</div>
          <div style="font-size:11.5px;color:var(--text-2)">Repasa las funciones principales de DAC, Biblioteca, HiFi Connect y DSP</div>
        </div>
        <button class="pill-btn" id="btn-open-tutorial">Ver tutorial</button>
      </div>
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <div style="font-size:13px;font-weight:600">Rebobinado inteligente &amp; Auto-reanudar (&ge;10 min)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Retrocede 5 s al reanudar pausas largas y recuerda posición exacta en audiolibros o conciertos</div>
        </div>
        <button class="pill-btn ${(state.status?.smartRewind ?? true) ? 'primary' : ''}" id="btn-smart-rewind-toggle">${(state.status?.smartRewind ?? true) ? 'ACTIVO' : 'OFF'}</button>
      </div>
      <div class="row-between">
        <div>
          <div style="font-size:13px;font-weight:600">Temporizador de apagado (Sleep Timer)</div>
          <div style="font-size:11.5px;color:var(--text-2)">${state.status?.sleepTimerEndOfTrack ? 'Se detendrá al terminar la pista actual' : (state.status?.sleepTimerRemainingSec > 0 ? `Pausa automática en ${Math.ceil(state.status.sleepTimerRemainingSec / 60)} min` : 'Pausa la reproducción automáticamente sin cortar la pista')}</div>
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;">
          ${[[0, 'Off'], [15, '15m'], [30, '30m'], [45, '45m'], [60, '60m'], [-1, 'Fin pista']].map(([m, lbl]) => {
            const active = (m === -1 && state.status?.sleepTimerEndOfTrack) || (m === 0 && !state.status?.sleepTimerEndOfTrack && !(state.status?.sleepTimerRemainingSec > 0));
            return `<button class="pill-btn ${active ? 'primary' : ''}" data-sleep="${m}">${lbl}</button>`;
          }).join('')}
        </div>
      </div>
    </div>
    </div>

    <div class="dac-pane ${dt === 'eq' ? '' : 'hidden'}" data-dacpane="eq">
    <div class="section-hdr">${t('autoeq_hdr')}</div>
    <div class="panel-card">
      <div style="font-size:12.5px;color:var(--text-2);margin-bottom:10px;">Escribe el modelo de tus audífonos (ej. <b>Sennheiser HD 600</b>, <b>Moondrop Chu II</b>, <b>FiiO FH3</b>, <b>Sony WH-1000XM5</b>, <b>Truthear Zero:Red</b>) y busca perfiles oficiales de AutoEQ:</div>
      <div class="input-row" style="margin-bottom:10px;">
        <input class="text-input" id="autoeq-q" placeholder="¿Qué modelo de audífonos o IEMs usas?" value="${esc(state.autoeqQuery || '')}" />
        <button class="pill-btn primary" id="btn-autoeq-search">${t('autoeq_search')}</button>
        <button class="pill-btn" id="btn-autoeq-txt">${t('autoeq_import_txt')}</button>
      </div>
      <div id="autoeq-results" style="display:flex;flex-direction:column;gap:6px;max-height:240px;overflow-y:auto;"></div>
    </div>

    <div class="section-hdr" style="margin-top:22px;">${t('peq_hdr')}</div>
    <div class="panel-card">
      <div class="row-between" style="margin-bottom:10px;flex-wrap:wrap;gap:8px;">
        <span style="font-size:12px;color:var(--text-2);font-family:var(--font-mono)">${eq.enabled ? `ACTIVO · ${esc(eq.presetName)} · AUTO-BYPASS EN DSD` : t('peq_bypass')}</span>
        <div style="display:flex;gap:6px;flex-wrap:wrap;">
          <input type="file" id="eq-file-import" accept=".txt,.eq,text/plain" style="display:none" />
          <button class="pill-btn" id="btn-eq-import-file" title="Equalizer APO / Peace / AutoEQ / squig.link / REW">${t('peq_load_apo')}</button>
          <button class="pill-btn" id="btn-eq-export-apo" title="Equalizer APO (.txt)">${t('peq_export_apo')}</button>
          <button class="pill-btn" id="btn-eq-auto-headroom">${t('peq_auto_headroom')}</button>
          <button class="pill-btn" id="btn-eq-export-card" title="Exportar tarjeta PNG con código QR">${t('eq_export_card')}</button>
          <button class="pill-btn ${state.eqAutoGain ? 'primary' : ''}" id="btn-eq-autogain" title="Compensa ganancia al comparar EQ ON/OFF">${t('eq_autogain')}</button>
          <button class="pill-btn" id="btn-open-abx">Test ABX</button>
          <button class="pill-btn ${eq.enabled ? 'primary' : ''}" id="btn-eq-toggle">${eq.enabled ? 'EQ: ON' : 'EQ: OFF'}</button>
        </div>
      </div>

      <div class="peq-scale-row">
        <span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text-muted);">ESCALA:</span>
        ${[6, 12, 18].map((r) => `<button class="pill-btn ${state.eqRangeDb === r ? 'primary' : ''}" data-eqrange="${r}" style="padding:2px 8px;font-size:10.5px;">±${r} dB</button>`).join('')}
        <span style="font-family:var(--font-mono);font-size:10px;color:var(--text-muted);margin-left:auto;">Rueda: Q · Doble clic: ON/OFF banda · Arrastra: Freq/dB</span>
      </div>

      <div class="peq-canvas-wrap">
        <canvas id="eq-curve-canvas" height="190"></canvas>
        <div class="peq-freq-axis"><span>20</span><span>50</span><span>100</span><span>200</span><span>500</span><span>1k</span><span>2k</span><span>5k</span><span>10k</span><span>20k</span></div>
      </div>

      <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:12px;">
        ${Object.keys(EQ_PRESETS).map((name) => `<button class="pill-btn ${eq.presetName === name ? 'primary' : ''}" data-preset="${esc(name)}">${esc(name)}</button>`).join('')}
      </div>

      <div class="peq-param-row" style="margin-bottom:12px;">
        <label>Preamp dB</label>
        <input type="range" id="eq-pre" min="-15" max="6" step="0.1" value="${eq.preampDb}" />
        <input type="number" class="peq-num" id="eq-pre-num" min="-15" max="6" step="0.1" value="${Number(eq.preampDb).toFixed(1)}" />
      </div>

      <div class="peq-band-strip" id="peq-band-strip">
        ${eq.bands.map((band, idx) => {
          const ft = ['PK', 'LSC', 'HSC', 'LP', 'HP'][band.type ?? 0] || 'PK';
          const fStr = band.freqHz >= 1000 ? `${(band.freqHz / 1000).toFixed(band.freqHz % 1000 ? 1 : 0)}k` : `${Math.round(band.freqHz)}`;
          const sel = (state.eqSelectedBand ?? 0) === idx;
          return `<div class="peq-band-pill ${sel ? 'selected' : ''} ${band.enabled === false ? 'disabled' : ''}" data-sel-band="${idx}">
            <div class="b-idx">B${idx + 1}</div>
            <div class="b-type">${ft}</div>
            <div class="b-freq">${fStr}</div>
            <div class="b-gain">${(band.type === 3 || band.type === 4) ? 'PASS' : `${band.gainDb >= 0 ? '+' : ''}${Number(band.gainDb).toFixed(1)}`}</div>
          </div>`;
        }).join('')}
      </div>

      ${(() => {
        const bi = Math.max(0, Math.min(9, state.eqSelectedBand ?? 0));
        const sb = eq.bands[bi] || { enabled: true, type: 0, freqHz: 1000, gainDb: 0, q: 1.414 };
        const ftIdx = sb.type ?? 0;
        const isPass = ftIdx === 3 || ftIdx === 4;
        const logF = Math.log(Math.max(20, Math.min(20000, sb.freqHz)) / 20) / Math.log(1000);
        return `<div class="peq-editor" id="peq-editor">
          <div class="row-between">
            <span style="font-family:var(--font-mono);font-size:11.5px;font-weight:700;color:var(--text)">BANDA ${bi + 1} · ${['PEAKING (PK)', 'LOW SHELF (LSC)', 'HIGH SHELF (HSC)', 'LOW PASS (LP)', 'HIGH PASS (HP)'][ftIdx]}</span>
            <div style="display:flex;gap:6px;">
              <button class="pill-btn ${state.eqSoloBand === bi ? 'peq-solo-active' : ''}" id="btn-band-solo" title="Aislar esta banda en bandpass 0 dB">${t('eq_solo')}</button>
              <button class="pill-btn ${sb.enabled !== false ? 'primary' : ''}" id="btn-band-toggle">${sb.enabled !== false ? 'BANDA: ON' : 'BANDA: OFF'}</button>
            </div>
          </div>
          <div class="peq-type-row">
            ${[['PK', 0], ['LSC', 1], ['HSC', 2], ['LP', 3], ['HP', 4]].map(([lbl, tv]) =>
              `<button class="peq-type-btn ${ftIdx === tv ? 'active' : ''}" data-ftype="${tv}">${lbl}</button>`
            ).join('')}
          </div>
          <div class="peq-param-row">
            <label>Freq (Hz)</label>
            <input type="range" id="peq-freq-sl" min="0" max="1" step="0.001" value="${logF.toFixed(4)}" />
            <input type="number" class="peq-num" id="peq-freq-num" min="20" max="20000" step="1" value="${Math.round(sb.freqHz)}" />
          </div>
          <div class="peq-param-row" style="${isPass ? 'opacity:0.45' : ''}">
            <label>Gain (dB)</label>
            <input type="range" id="peq-gain-sl" min="-15" max="15" step="0.1" value="${sb.gainDb}" ${isPass ? 'disabled' : ''} />
            <input type="number" class="peq-num" id="peq-gain-num" min="-15" max="15" step="0.1" value="${Number(sb.gainDb).toFixed(1)}" ${isPass ? 'disabled' : ''} />
          </div>
          <div class="peq-param-row" style="margin-bottom:0">
            <label>Q Factor</label>
            <input type="range" id="peq-q-sl" min="0.1" max="12" step="0.05" value="${sb.q}" />
            <input type="number" class="peq-num" id="peq-q-num" min="0.1" max="12" step="0.05" value="${Number(sb.q).toFixed(2)}" />
          </div>
        </div>`;
      })()}
    </div>
    </div>

    <div class="dac-pane ${dt === 'system' ? '' : 'hidden'}" data-dacpane="system">
    <div class="section-hdr">Integraciones: Discord Rich Presence &amp; Last.fm</div>
    <div class="panel-card">
      <div class="row-between" style="margin-bottom:10px;">
        <div>
          <div style="font-size:13.5px;font-weight:600">Discord Rich Presence (IPC Nativo)</div>
          <div style="font-size:11.5px;color:var(--text-2)">Muestra tu canción y badge Hi-Fi / DSD en Discord · Estado: <b style="color:${b.discord?.connected ? 'var(--green)' : 'var(--text-2)'}">${b.discord?.connected ? 'Conectado' : (b.discord?.enabled ? 'Esperando Discord' : 'Desactivado')}</b></div>
        </div>
        <button class="pill-btn ${b.discord?.enabled ? 'primary' : ''}" id="btn-discord-toggle">${b.discord?.enabled ? 'DISCORD: ON' : 'DISCORD: OFF'}</button>
      </div>
      <div class="input-row" style="margin-bottom:14px;">
        <input class="text-input" id="discord-cid" placeholder="Discord Application Client ID (opcional)" value="${esc(b.discord?.clientId || '')}" />
        <button class="pill-btn" id="btn-discord-save">Guardar ID</button>
      </div>

      <div style="border-top:1px solid var(--border);padding-top:12px;">
        <div class="row-between" style="margin-bottom:10px;">
          <div>
            <div style="font-size:13.5px;font-weight:600">Last.fm Scrobbling</div>
            <div style="font-size:11.5px;color:var(--text-2)">${b.lastfm?.authenticated ? `Conectado como <b>${esc(b.lastfm.username)}</b> · Scrobbles: ${b.lastfm.scrobbledCount || 0} ${b.lastfm.lastStatus ? `· ${esc(b.lastfm.lastStatus)}` : ''}` : 'Inicia sesión con tu API Key de Last.fm para scrobbling automático'}</div>
          </div>
          ${b.lastfm?.authenticated ? `<button class="pill-btn ${b.lastfm?.enabled ? 'primary' : ''}" id="btn-lfm-toggle">${b.lastfm?.enabled ? 'SCROBBLE: ON' : 'SCROBBLE: OFF'}</button>` : ''}
        </div>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:8px;">
          <input class="text-input" id="lfm-key" placeholder="Last.fm API Key" value="${esc(b.lastfm?.apiKey || '')}" />
          <input class="text-input" id="lfm-sec" type="password" placeholder="Last.fm API Secret" />
          <input class="text-input" id="lfm-usr" placeholder="Usuario Last.fm" value="${esc(b.lastfm?.username || '')}" />
          <input class="text-input" id="lfm-pwd" type="password" placeholder="Contraseña Last.fm" />
        </div>
        <button class="pill-btn primary" id="btn-lfm-login">Conectar cuenta Last.fm</button>
      </div>
    </div>

    <div class="section-hdr" style="margin-top:22px;">Atajos Globales (Windows)</div>
    <div class="panel-card">
      <div style="font-size:12px;color:var(--text-2);margin-bottom:10px;">Funcionan incluso con la app minimizada o en segundo plano. Haz clic en un botón y presiona la nueva combinación (Esc para cancelar):</div>
      ${[
      ['toggle', 'Reproducir / Pausar'],
      ['next', 'Siguiente pista'],
      ['prev', 'Pista anterior'],
      ['stop', 'Detener'],
      ['vol_up', 'Subir volumen'],
      ['vol_down', 'Bajar volumen'],
      ['compact', 'Alternar Mini-Player']
    ].map(([act, lbl]) => {
      const cur = (b.hotkeys && b.hotkeys[act]) || '';
      return `<div class="row-between" style="margin-bottom:8px;">
          <span style="font-size:13px;font-weight:500">${lbl}</span>
          <div style="display:flex;gap:6px;align-items:center;">
            <button class="pill-btn ${cur ? 'primary' : ''}" data-hk-set="${act}">${cur ? esc(cur) : 'Sin asignar'}</button>
            ${cur ? `<button class="pill-btn" data-hk-clr="${act}" title="Quitar atajo">✕</button>` : ''}
          </div>
        </div>`;
    }).join('')}
    </div>
    </div>`;

  root.querySelectorAll('[data-dactab]').forEach((btn) => {
    btn.onclick = () => {
      state.dacTab = btn.dataset.dactab;
      localStorage.setItem('hifi_dac_tab', state.dacTab);
      renderMain();
    };
  });
  $('btn-hide-hdmi')?.addEventListener('click', () => {
    state.hideMonitorDevices = !state.hideMonitorDevices;
    localStorage.setItem('hifi_hide_hdmi', state.hideMonitorDevices ? '1' : '0');
    renderMain();
  });
  $('btn-ref-dac').onclick = async () => { state.bootstrap = await api('/api/bootstrap'); renderMain(); };

  const renderUpdateStatus = (u) => {
    const verEl = $('upd-cur-ver');
    const txtEl = $('upd-status-txt');
    const shaEl = $('upd-sha-txt');
    const chkBtn = $('btn-upd-check');
    const insBtn = $('btn-upd-install');
    const pWrap = $('upd-prog-wrap');
    const pBar = $('upd-prog-bar');
    if (!verEl || !u) return;
    verEl.textContent = `v${u.currentVersion || '0.6.0-alpha'}`;
    txtEl.textContent = u.error || u.statusMessage || 'Sin comprobar';
    txtEl.style.color = u.error ? '#ff6b6b' : 'var(--text-2)';
    if (u.expectedSha256) {
      shaEl.style.display = '';
      shaEl.textContent = `SHA-256: ${u.expectedSha256.slice(0, 24)}…`;
    } else {
      shaEl.style.display = 'none';
    }
    chkBtn.disabled = !!(u.checking || u.downloading);
    chkBtn.textContent = u.checking ? 'Buscando…' : 'Buscar actualización';
    if (u.hasUpdate && !u.downloadedPath) {
      insBtn.style.display = '';
      insBtn.disabled = !!u.downloading;
      insBtn.textContent = u.downloading ? 'Descargando…' : `Actualizar a v${u.latestVersion}`;
    } else {
      insBtn.style.display = 'none';
    }
    if (u.downloading) {
      pWrap.style.display = '';
      pBar.style.width = `${Math.round((u.progress || 0) * 100)}%`;
    } else {
      pWrap.style.display = 'none';
    }
  };
  let updPollTimer = null;
  const pollUpdate = async () => {
    try {
      const u = await api('/api/update/status');
      renderUpdateStatus(u);
      if (u.checking || u.downloading) {
        updPollTimer = setTimeout(pollUpdate, 450);
      } else {
        updPollTimer = null;
      }
    } catch (_) {
      updPollTimer = null;
    }
  };
  if ($('btn-upd-check')) {
    pollUpdate();
    $('btn-upd-check').onclick = async () => {
      const u = await api('/api/update/check', 'POST');
      renderUpdateStatus(u);
      if (!updPollTimer) updPollTimer = setTimeout(pollUpdate, 350);
    };
    $('btn-upd-install').onclick = async () => {
      const u = await api('/api/update/install', 'POST');
      renderUpdateStatus(u);
      if (!updPollTimer) updPollTimer = setTimeout(pollUpdate, 350);
    };
  }
  const syncAudioPrefs = (r) => {
    state.bootstrap.audioPrefs = {
      gapless: r.gapless,
      dsdPcmForced: r.dsdPcmForced,
      replayGainMode: r.replayGainMode,
      crossfeedMode: r.crossfeedMode,
      resampleMode: r.resampleMode,
      pcmToDsdMode: r.pcmToDsdMode
    };
  };
  $('btn-gapless-toggle').onclick = async () => {
    const next = !(state.bootstrap.audioPrefs?.gapless ?? true);
    const r = await api('/api/audio-prefs', 'POST', { gapless: next });
    syncAudioPrefs(r);
    toast(next ? 'Gapless activado (transición 0 ms)' : 'Gapless desactivado');
    renderMain();
  };
  $('btn-dsdpcm-toggle').onclick = async () => {
    const next = !(state.bootstrap.audioPrefs?.dsdPcmForced ?? false);
    const r = await api('/api/audio-prefs', 'POST', { dsdPcmForced: next });
    syncAudioPrefs(r);
    toast(next ? 'DSD→PCM forzado (aplica al cambiar o reabrir pista)' : 'DSD Automático (Nativo/DoP con fallback a PCM)');
    renderMain();
  };
  root.querySelectorAll('[data-rg]').forEach((btn) => {
    btn.onclick = async () => {
      const r = await api('/api/audio-prefs', 'POST', { replayGainMode: btn.dataset.rg });
      syncAudioPrefs(r);
      toast(`ReplayGain: ${r.replayGainMode}`);
      renderMain();
    };
  });
  root.querySelectorAll('[data-cf]').forEach((btn) => {
    btn.onclick = async () => {
      const r = await api('/api/audio-prefs', 'POST', { crossfeedMode: btn.dataset.cf });
      syncAudioPrefs(r);
      toast(`Crossfeed: ${r.crossfeedMode}`);
      renderMain();
    };
  });
  root.querySelectorAll('[data-rs]').forEach((btn) => {
    btn.onclick = async () => {
      const r = await api('/api/audio-prefs', 'POST', { resampleMode: btn.dataset.rs });
      syncAudioPrefs(r);
      toast(`Resampler: ${r.resampleMode} (aplica al iniciar/reabrir pista)`);
      renderMain();
    };
  });
  root.querySelectorAll('[data-pcm2dsd]').forEach((btn) => {
    btn.onclick = async () => {
      const r = await api('/api/audio-prefs', 'POST', { pcmToDsdMode: btn.dataset.pcm2dsd });
      syncAudioPrefs(r);
      toast(`PCM→DSD: ${r.pcmToDsdMode} (aplica al iniciar/reabrir pista en DAC compatible)`);
      renderMain();
    };
  });
  $('btn-dyn-accent-toggle').onclick = () => {
    state.dynamicAccent = !state.dynamicAccent;
    localStorage.setItem('hifi_dyn_accent', state.dynamicAccent ? '1' : '0');
    applyDynamicAccent();
    toast(state.dynamicAccent ? 'Acento dinámico activado' : 'Acento clásico Crimson');
    renderMain();
  };
  root.querySelectorAll('[data-lstyle]').forEach((btn) => {
    btn.onclick = () => {
      state.lyricsStyle = btn.dataset.lstyle;
      localStorage.setItem('hifi_lyrics_style', state.lyricsStyle);
      applyVisualPrefs();
      toast(state.lyricsStyle === 'basic' ? 'Letras: Estilo Básico' : 'Letras: Estilo Dinámico');
      renderMain();
    };
  });
  root.querySelectorAll('[data-obimode]').forEach((btn) => {
    btn.onclick = () => {
      state.obiMode = btn.dataset.obimode;
      localStorage.setItem('hifi_obi_mode', state.obiMode);
      applyVisualPrefs();
      toast(`Bandas Obi: ${btn.textContent}`);
      renderMain();
    };
  });
  $('btn-open-tutorial').onclick = () => openOnboardingModal(true);
  $('btn-smart-rewind-toggle').onclick = async () => {
    const next = !(state.status?.smartRewind ?? true);
    const r = await api('/api/smart_rewind', 'POST', { enabled: next });
    if (state.status) state.status.smartRewind = r.smartRewind;
    toast(next ? 'Rebobinado inteligente activado (-5 s tras pausa)' : 'Rebobinado inteligente desactivado');
    renderMain();
  };
  root.querySelectorAll('[data-sleep]').forEach((btn) => {
    btn.onclick = async () => {
      const m = Number(btn.dataset.sleep);
      const r = await api('/api/sleep_timer', 'POST', { minutes: m });
      if (r.status) state.status = r.status;
      toast(m === 0 ? 'Sleep Timer desactivado' : (m < 0 ? 'Se detendrá al terminar la pista' : `Sleep Timer: ${m} min`));
      renderMain();
    };
  });
  root.querySelectorAll('[data-hk-clr]').forEach((btn) => {
    btn.onclick = async () => {
      const hk = { ...(state.bootstrap.hotkeys || {}), [btn.dataset.hkClr]: '' };
      const r = await api('/api/hotkeys', 'POST', { hotkeys: hk });
      state.bootstrap.hotkeys = r.hotkeys;
      toast('Atajo eliminado');
      renderMain();
    };
  });
  root.querySelectorAll('[data-hk-set]').forEach((btn) => {
    btn.onclick = () => {
      const act = btn.dataset.hkSet;
      btn.textContent = 'Presiona teclas...';
      const onKey = async (ev) => {
        ev.preventDefault();
        ev.stopPropagation();
        if (['Control', 'Alt', 'Shift', 'Meta'].includes(ev.key)) return;
        window.removeEventListener('keydown', onKey, true);
        if (ev.key === 'Escape') { renderMain(); return; }
        const parts = [];
        if (ev.ctrlKey) parts.push('Ctrl');
        if (ev.altKey) parts.push('Alt');
        if (ev.shiftKey) parts.push('Shift');
        let k = ev.key;
        if (k === ' ') k = 'Space';
        else if (k === 'ArrowUp') k = 'Up';
        else if (k === 'ArrowDown') k = 'Down';
        else if (k === 'ArrowLeft') k = 'Left';
        else if (k === 'ArrowRight') k = 'Right';
        else if (k === 'MediaPlayPause') k = 'MediaPlayPause';
        else if (k === 'MediaTrackNext') k = 'MediaNext';
        else if (k === 'MediaTrackPrevious') k = 'MediaPrev';
        else if (k === 'MediaStop') k = 'MediaStop';
        else if (k.length === 1) k = k.toUpperCase();
        parts.push(k);
        const spec = parts.join('+');
        const hk = { ...(state.bootstrap.hotkeys || {}), [act]: spec };
        const r = await api('/api/hotkeys', 'POST', { hotkeys: hk });
        state.bootstrap.hotkeys = r.hotkeys;
        toast(`Atajo guardado: ${spec}`);
        renderMain();
      };
      window.addEventListener('keydown', onKey, true);
    };
  });

  const runAutoEqSearch = async (q) => {
    state.autoeqQuery = q;
    const mount = $('autoeq-results');
    if (!mount) return;
    mount.innerHTML = '<div style="font-size:12px;color:var(--text-2);padding:6px;">Buscando en base de datos AutoEQ...</div>';
    const items = await api(`/api/autoeq/search?q=${encodeURIComponent(q)}`);
    if (!items.length) {
      mount.innerHTML = '<div style="font-size:12px;color:var(--text-muted);padding:6px;">No se encontraron perfiles para ese modelo. Prueba con el fabricante (ej. Sony, Moondrop, Sennheiser) o importa un .txt de squig.link.</div>';
      return;
    }
    mount.innerHTML = items.map((p, i) => {
      const srcBadge = window.KairoStudio ? window.KairoStudio.detectAutoEqSource(p.source, p.name) : { label: 'AUTOEQ', cls: '' };
      return `
      <div class="panel-card clickable row-between" style="margin:0;padding:10px 12px;" data-aeq="${i}">
        <div style="min-width:0;">
          <div style="font-size:13px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(p.name)}</div>
          <div style="font-size:11px;color:var(--text-2)">${esc(p.source)}</div>
        </div>
        <div style="display:flex;gap:5px;align-items:center;flex-shrink:0;">
          <span class="q-badge ${srcBadge.cls}">${esc(srcBadge.label)}</span>
          <span class="q-badge ${p.isOffline ? 'green' : 'sq'}">${p.isOffline ? 'INSTANT' : 'DB'}</span>
        </div>
      </div>`;
    }).join('');
    mount.querySelectorAll('[data-aeq]').forEach((el) => {
      el.onclick = async () => {
        const p = items[Number(el.dataset.aeq)];
        toast(`Aplicando AutoEQ: ${p.name}...`);
        const res = await api('/api/autoeq/apply', 'POST', { id: p.id, name: p.name, rawUrl: p.rawUrl });
        if (res.ok) {
          state.bootstrap = res.bootstrap;
          toast(`Perfil AutoEQ aplicado: ${p.name}`);
          renderMain();
        } else {
          toast('No se pudo descargar el archivo ParametricEQ.txt');
        }
      };
    });
  };
  $('btn-autoeq-search').onclick = () => runAutoEqSearch($('autoeq-q').value);
  $('autoeq-q').addEventListener('keydown', (e) => { if (e.key === 'Enter') runAutoEqSearch($('autoeq-q').value); });
  $('btn-autoeq-txt').onclick = () => openAutoEqTxtModal();
  // Drag & drop Equalizer APO / Squiglink .txt onto AutoEQ results card
  const aeqCard = $('autoeq-results')?.closest('.panel-card');
  if (aeqCard) {
    aeqCard.ondragover = (e) => { e.preventDefault(); aeqCard.classList.add('autoeq-drop-active'); };
    aeqCard.ondragleave = () => aeqCard.classList.remove('autoeq-drop-active');
    aeqCard.ondrop = async (e) => {
      e.preventDefault();
      aeqCard.classList.remove('autoeq-drop-active');
      const file = e.dataTransfer?.files?.[0];
      if (!file) return;
      const txt = await file.text();
      const r = await api('/api/autoeq/import-txt', 'POST', { name: file.name.replace(/\.txt$/i, ''), txt });
      if (r && r.ok) { state.bootstrap = r.bootstrap; toast(`Perfil importado: ${file.name}`); renderMain(); }
      else toast('Formato .txt no reconocido (usa Equalizer APO / Squiglink)');
    };
  }
  runAutoEqSearch(state.autoeqQuery || '');

  $('btn-discord-toggle').onclick = async () => {
    const en = !state.bootstrap.discord?.enabled;
    await api('/api/integrations/discord', 'POST', { enabled: en, clientId: $('discord-cid').value.trim() });
    state.bootstrap = await api('/api/bootstrap');
    toast(en ? 'Discord Rich Presence activado' : 'Discord Rich Presence desactivado');
    renderMain();
  };
  $('btn-discord-save').onclick = async () => {
    await api('/api/integrations/discord', 'POST', { enabled: !!state.bootstrap.discord?.enabled, clientId: $('discord-cid').value.trim() });
    state.bootstrap = await api('/api/bootstrap');
    toast('Discord Client ID guardado');
    renderMain();
  };
  $('btn-lfm-toggle')?.addEventListener('click', async () => {
    const en = !state.bootstrap.lastfm?.enabled;
    const r = await api('/api/integrations/lastfm-config', 'POST', { enabled: en });
    state.bootstrap.lastfm = r.lastfm;
    toast(en ? 'Scrobbling Last.fm activado' : 'Scrobbling Last.fm pausado');
    renderMain();
  });
  $('btn-lfm-login').onclick = async () => {
    toast('Autenticando en Last.fm...');
    const r = await api('/api/integrations/lastfm-auth', 'POST', {
      apiKey: $('lfm-key').value.trim(),
      apiSecret: $('lfm-sec').value.trim(),
      username: $('lfm-usr').value.trim(),
      password: $('lfm-pwd').value
    });
    if (r.ok) {
      state.bootstrap.lastfm = r.lastfm;
      toast(`Conectado a Last.fm como ${r.lastfm.username}`);
      renderMain();
    } else {
      toast(r.error || 'Error al iniciar sesión en Last.fm');
    }
  };
  root.querySelectorAll('[data-mode]').forEach((el) => {
    el.onclick = async () => {
      const mode = Number(el.dataset.mode);
      state.bootstrap.selectedOutputMode = mode;
      await api('/api/output', 'POST', { deviceId: state.bootstrap.selectedDeviceId, mode, modeExplicit: true });
      toast(`Modo: ${modes[mode].name}`);
      renderMain();
    };
  });
  root.querySelectorAll('[data-dev]').forEach((el) => {
    el.onclick = async () => {
      const devId = el.dataset.dev;
      const mode = el.dataset.asio === '1' ? 2 : state.bootstrap.selectedOutputMode;
      const r = await api('/api/output', 'POST', { deviceId: devId, mode });
      if (r.bootstrap) state.bootstrap = r.bootstrap;
      else {
        state.bootstrap.selectedDeviceId = devId;
        state.bootstrap.selectedOutputMode = mode;
      }
      toast(r.appliedProfile ? `Perfil aplicado: ${r.appliedProfile}` : 'Dispositivo de salida actualizado');
      renderMain();
    };
  });
  $('btn-save-gear-profile').onclick = async () => {
    const dev = (state.bootstrap.devices || []).find((d) => d.id === state.bootstrap.selectedDeviceId);
    const r = await api('/api/gear-profile/save', 'POST', {
      deviceId: state.bootstrap.selectedDeviceId,
      deviceName: dev ? dev.name : state.bootstrap.selectedDeviceId,
      saveVolume: true
    });
    if (r.bootstrap) state.bootstrap = r.bootstrap;
    toast(`Perfil guardado para ${dev ? dev.name : 'DAC actual'}`);
    renderMain();
  };
  root.querySelectorAll('[data-del-gp]').forEach((btn) => {
    btn.onclick = async () => {
      const r = await api('/api/gear-profile/delete', 'POST', { deviceId: btn.dataset.delGp });
      if (r.bootstrap) state.bootstrap = r.bootstrap;
      toast('Perfil eliminado');
      renderMain();
    };
  });
  let eqPushTimer = null;
  const pushEq = (immediate = false) => {
    clearTimeout(eqPushTimer);
    if (immediate) return api('/api/eq', 'POST', state.bootstrap.eq);
    eqPushTimer = setTimeout(() => api('/api/eq', 'POST', state.bootstrap.eq), 45);
  };
  const biquadMagDb = (band, f, fs = 48000) => {
    if (!band || band.enabled === false) return 0;
    const t = band.type ?? 0;
    const fc = Math.max(20, Math.min(20000, Number(band.freqHz) || 1000));
    const q = Math.max(0.1, Math.min(18, Number(band.q) || 1.414));
    const g = Number(band.gainDb) || 0;
    if (t <= 2 && Math.abs(g) < 0.01) return 0;
    const w0 = (2 * Math.PI * fc) / fs;
    const cw = Math.cos(w0), sw = Math.sin(w0);
    const A = Math.pow(10, g / 40);
    const alpha = sw / (2 * q);
    let b0 = 1, b1 = 0, b2 = 0, a0 = 1, a1 = 0, a2 = 0;
    if (t === 0) {
      b0 = 1 + alpha * A; b1 = -2 * cw; b2 = 1 - alpha * A;
      a0 = 1 + alpha / A; a1 = -2 * cw; a2 = 1 - alpha / A;
    } else if (t === 1) {
      const sq = 2 * Math.sqrt(A) * alpha;
      b0 = A * ((A + 1) - (A - 1) * cw + sq); b1 = 2 * A * ((A - 1) - (A + 1) * cw); b2 = A * ((A + 1) - (A - 1) * cw - sq);
      a0 = (A + 1) + (A - 1) * cw + sq; a1 = -2 * ((A - 1) + (A + 1) * cw); a2 = (A + 1) + (A - 1) * cw - sq;
    } else if (t === 2) {
      const sq = 2 * Math.sqrt(A) * alpha;
      b0 = A * ((A + 1) + (A - 1) * cw + sq); b1 = -2 * A * ((A - 1) + (A + 1) * cw); b2 = A * ((A + 1) + (A - 1) * cw - sq);
      a0 = (A + 1) - (A - 1) * cw + sq; a1 = 2 * ((A - 1) - (A + 1) * cw); a2 = (A + 1) - (A - 1) * cw - sq;
    } else if (t === 3) {
      b0 = (1 - cw) / 2; b1 = 1 - cw; b2 = (1 - cw) / 2;
      a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha;
    } else {
      b0 = (1 + cw) / 2; b1 = -(1 + cw); b2 = (1 + cw) / 2;
      a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha;
    }
    const w = (2 * Math.PI * f) / fs;
    const c1 = Math.cos(w), s1 = Math.sin(w), c2 = Math.cos(2 * w), s2 = Math.sin(2 * w);
    const nr = b0 + b1 * c1 + b2 * c2, ni = -(b1 * s1 + b2 * s2);
    const dr = a0 + a1 * c1 + a2 * c2, di = -(a1 * s1 + a2 * s2);
    const mag = Math.sqrt((nr * nr + ni * ni) / Math.max(1e-24, dr * dr + di * di));
    return 20 * Math.log10(Math.max(1e-6, mag));
  };
  const combinedEqDb = (f) => eq.bands.reduce((acc, b) => acc + biquadMagDb(b, f), 0);
  const drawEqCurve = () => {
    const cv = $('eq-curve-canvas');
    if (!cv) return;
    const dpr = window.devicePixelRatio || 1;
    const w = cv.clientWidth || 600, h = 190;
    if (cv.width !== Math.round(w * dpr) || cv.height !== Math.round(h * dpr)) {
      cv.width = Math.round(w * dpr); cv.height = Math.round(h * dpr);
    }
    const ctx = cv.getContext('2d');
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, w, h);
    const rng = Math.max(6, Math.min(20, Number(state.eqRangeDb) || 16));
    const dbY = (db) => h * (1 - Math.max(0, Math.min(1, (db + rng) / (rng * 2))));
    const fX = (f) => (Math.log(Math.max(20, Math.min(20000, f)) / 20) / Math.log(1000)) * w;
    // Live subtle RTA backdrop (perceptual 4.5 dB/oct tilt from waveform samples)
    if (state.waveSmooth && state.status?.isPlaying) {
      ctx.beginPath();
      for (let i = 0; i < 32; i++) {
        const frac = i / 31;
        const bin = Math.min(63, i * 2);
        const mag = Math.abs(state.waveSmooth[bin] || 0);
        const tilt = frac * 0.16;
        const y = h - Math.min(h * 0.85, (mag + tilt * mag) * h * 0.72);
        if (i === 0) ctx.moveTo(0, h);
        ctx.lineTo(frac * w, y);
      }
      ctx.lineTo(w, h);
      ctx.closePath();
      ctx.fillStyle = 'rgba(176,180,191,0.08)';
      ctx.fill();
    }
    const ticks = rng <= 6 ? [-4, -2, 0, 2, 4] : (rng <= 12 ? [-10, -5, 0, 5, 10] : [-12, -6, 0, 6, 12]);
    ticks.forEach((db) => {
      const y = dbY(db);
      ctx.strokeStyle = db === 0 ? '#323642' : '#181b22';
      ctx.lineWidth = db === 0 ? 1.4 : 1;
      ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
    });
    [30, 50, 100, 200, 500, 1000, 2000, 5000, 10000].forEach((hz) => {
      const x = fX(hz);
      ctx.strokeStyle = '#181b22'; ctx.lineWidth = 1;
      ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
    });
    const accent = eq.enabled ? (getComputedStyle(document.documentElement).getPropertyValue('--crimson').trim() || '#e85d38') : '#38c976';
    const zeroY = dbY(0);
    ctx.beginPath();
    const steps = 180;
    for (let i = 0; i <= steps; i++) {
      const frac = i / steps;
      const freq = 20 * Math.pow(1000, frac);
      const db = eq.enabled ? combinedEqDb(freq) : 0;
      const x = frac * w, y = dbY(db);
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.strokeStyle = accent; ctx.lineWidth = 2.4; ctx.stroke();
    ctx.lineTo(w, zeroY); ctx.lineTo(0, zeroY); ctx.closePath();
    ctx.fillStyle = eq.enabled ? 'rgba(232,93,56,0.14)' : 'rgba(56,201,118,0.10)';
    ctx.fill();
    const selIdx = state.eqSelectedBand ?? 0;
    eq.bands.forEach((b, idx) => {
      const x = fX(b.freqHz);
      const y = dbY((!eq.enabled || b.enabled === false || b.type === 3 || b.type === 4) ? 0 : b.gainDb);
      const isSel = idx === selIdx;
      ctx.beginPath();
      ctx.arc(x, y, isSel ? 7 : 4.5, 0, Math.PI * 2);
      ctx.fillStyle = isSel ? '#fff' : (b.enabled === false ? '#454a56' : accent);
      ctx.fill();
      if (isSel) {
        ctx.beginPath(); ctx.arc(x, y, 4, 0, Math.PI * 2);
        ctx.fillStyle = accent; ctx.fill();
      }
    });
  };
  const updateBandPill = (idx) => {
    const pill = root.querySelector(`[data-sel-band="${idx}"]`);
    if (!pill) return;
    const b = eq.bands[idx];
    const fStr = b.freqHz >= 1000 ? `${(b.freqHz / 1000).toFixed(b.freqHz % 1000 ? 1 : 0)}k` : `${Math.round(b.freqHz)}`;
    pill.querySelector('.b-type').textContent = ['PK', 'LSC', 'HSC', 'LP', 'HP'][b.type ?? 0] || 'PK';
    pill.querySelector('.b-freq').textContent = fStr;
    pill.querySelector('.b-gain').textContent = (b.type === 3 || b.type === 4) ? 'PASS' : `${b.gainDb >= 0 ? '+' : ''}${Number(b.gainDb).toFixed(1)}`;
    pill.classList.toggle('disabled', b.enabled === false);
  };
  drawEqCurve();

  const cv = $('eq-curve-canvas');
  if (cv) {
    let dragging = false;
    const pickOrDrag = (ev, isDown) => {
      const rect = cv.getBoundingClientRect();
      const px = Math.max(0, Math.min(rect.width, ev.clientX - rect.left));
      const py = Math.max(0, Math.min(rect.height, ev.clientY - rect.top));
      if (isDown) {
        let best = state.eqSelectedBand ?? 0, bestD = 26;
        eq.bands.forEach((b, idx) => {
          const bx = (Math.log(Math.max(20, Math.min(20000, b.freqHz)) / 20) / Math.log(1000)) * rect.width;
          const by = rect.height * (1 - ((b.type === 3 || b.type === 4 ? 0 : b.gainDb) + 16) / 32);
          const d = Math.hypot(px - bx, py - by);
          if (d < bestD) { bestD = d; best = idx; }
        });
        if (best !== (state.eqSelectedBand ?? 0)) {
          state.eqSelectedBand = best;
          renderMain();
          return;
        }
        dragging = true;
      }
      if (!dragging) return;
      const bi = state.eqSelectedBand ?? 0;
      const b = eq.bands[bi];
      const freq = Math.round(20 * Math.pow(1000, px / rect.width));
      const rng = Math.max(6, Math.min(20, Number(state.eqRangeDb) || 16));
      const gain = Math.round(((1 - py / rect.height) * (rng * 2) - rng) * 10) / 10;
      b.freqHz = Math.max(20, Math.min(20000, freq));
      if (b.type !== 3 && b.type !== 4) b.gainDb = Math.max(-15, Math.min(15, gain));
      b.enabled = true; eq.enabled = true; eq.presetName = 'Custom';
      const fSl = $('peq-freq-sl'), fNum = $('peq-freq-num'), gSl = $('peq-gain-sl'), gNum = $('peq-gain-num');
      if (fSl) fSl.value = (Math.log(b.freqHz / 20) / Math.log(1000)).toFixed(4);
      if (fNum) fNum.value = Math.round(b.freqHz);
      if (gSl) gSl.value = b.gainDb;
      if (gNum) gNum.value = Number(b.gainDb).toFixed(1);
      updateBandPill(bi);
      drawEqCurve();
      pushEq();
    };
    cv.onmousedown = (e) => pickOrDrag(e, true);
    cv.ondblclick = async (e) => {
      const rect = cv.getBoundingClientRect();
      const px = e.clientX - rect.left;
      let best = state.eqSelectedBand ?? 0, bestD = 9999;
      eq.bands.forEach((b, idx) => {
        const bx = (Math.log(Math.max(20, Math.min(20000, b.freqHz)) / 20) / Math.log(1000)) * rect.width;
        const d = Math.abs(px - bx);
        if (d < bestD) { bestD = d; best = idx; }
      });
      state.eqSelectedBand = best;
      eq.bands[best].enabled = eq.bands[best].enabled === false;
      eq.presetName = 'Custom';
      await pushEq(true);
      renderMain();
    };
    cv.onwheel = (e) => {
      e.preventDefault();
      const bi = state.eqSelectedBand ?? 0;
      const b = eq.bands[bi];
      const delta = e.deltaY < 0 ? 1.15 : 0.87;
      b.q = Math.max(0.2, Math.min(16, Math.round((Number(b.q || 1.414) * delta) * 100) / 100));
      eq.enabled = true; eq.presetName = 'Custom';
      const qSl = $('peq-q-sl'), qNum = $('peq-q-num');
      if (qSl) qSl.value = b.q;
      if (qNum) qNum.value = b.q.toFixed(2);
      drawEqCurve(); pushEq();
    };
    window.addEventListener('mousemove', (e) => { if (dragging) pickOrDrag(e, false); });
    window.addEventListener('mouseup', () => { dragging = false; });
  }
  root.querySelectorAll('[data-eqrange]').forEach((btn) => {
    btn.onclick = () => {
      state.eqRangeDb = Number(btn.dataset.eqrange);
      localStorage.setItem('hifi_eq_range', String(state.eqRangeDb));
      drawEqCurve();
      root.querySelectorAll('[data-eqrange]').forEach((b) => b.classList.toggle('primary', Number(b.dataset.eqrange) === state.eqRangeDb));
    };
  });
  $('btn-eq-export-card')?.addEventListener('click', () => {
    const dev = (state.bootstrap?.devices || []).find((d) => d.id === state.bootstrap?.selectedDeviceId);
    if (window.KairoStudio) {
      window.KairoStudio.exportEqCardPng(eq, dev?.name || 'KAIRO');
      toast('Tarjeta Hardware EQ (PNG + QR) descargada');
    }
  });
  $('btn-eq-autogain')?.addEventListener('click', () => {
    state.eqAutoGain = !state.eqAutoGain;
    localStorage.setItem('hifi_eq_autogain', state.eqAutoGain ? '1' : '0');
    toast(state.eqAutoGain ? 'Auto-Gain activo al comparar bypass' : 'Auto-Gain desactivado');
    renderMain();
  });

  root.querySelectorAll('[data-lang]').forEach((btn) => {
    btn.onclick = () => {
      window.setLang(btn.dataset.lang);
      toast(`${t('lang_changed')}: ${btn.textContent}`);
      renderMain();
    };
  });
  $('btn-open-abx').onclick = () => openAbxModal();
  $('btn-eq-toggle').onclick = async () => {
    eq.enabled = !eq.enabled;
    if (state.eqAutoGain) {
      toast(eq.enabled ? `EQ ON (Preamp ${(eq.preampDb || 0).toFixed(1)} dB compensado)` : 'EQ Bypass (nivelado)');
    }
    await pushEq(true);
    renderMain();
  };
  $('btn-eq-auto-headroom').onclick = async () => {
    let peak = 0;
    for (let i = 0; i <= 160; i++) {
      const f = 20 * Math.pow(1000, i / 160);
      peak = Math.max(peak, combinedEqDb(f));
    }
    eq.preampDb = peak > 0.1 ? -Math.ceil((peak + 0.3) * 10) / 10 : 0.0;
    eq.preampDb = Math.max(-15, Math.min(0, eq.preampDb));
    await pushEq(true);
    toast(`Preamp ajustado a ${eq.preampDb.toFixed(1)} dB (0 clipping)`);
    renderMain();
  };
  $('btn-eq-import-file').onclick = () => $('eq-file-import').click();
  $('eq-file-import').onchange = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const txt = await file.text();
    const name = file.name.replace(/\.[^.]+$/, '') || 'Perfil APO';
    const r = await api('/api/autoeq/apply', 'POST', { txt, name });
    if (r.ok && r.bootstrap) {
      state.bootstrap = r.bootstrap;
      toast(`EQ importado: ${name}`);
      renderMain();
    } else toast('Formato Equalizer APO (.txt) no reconocido');
  };
  $('btn-eq-export-apo').onclick = () => {
    const typeNames = ['PK', 'LSC', 'HSC', 'LPQ', 'HPQ'];
    const lines = [
      `# KAIRO 64-bit Parametric EQ — ${eq.presetName || 'Custom'}`,
      `# Compatible with Equalizer APO, Peace GUI, AutoEQ, squig.link, REW`,
      `Preamp: ${Number(eq.preampDb).toFixed(1)} dB`
    ];
    eq.bands.forEach((b, i) => {
      const tn = typeNames[b.type ?? 0] || 'PK';
      const st = b.enabled === false ? 'OFF' : 'ON';
      if (b.type === 3 || b.type === 4) {
        lines.push(`Filter ${i + 1}: ${st} ${tn} Fc ${Math.round(b.freqHz)} Hz Q ${Number(b.q).toFixed(2)}`);
      } else {
        lines.push(`Filter ${i + 1}: ${st} ${tn} Fc ${Math.round(b.freqHz)} Hz Gain ${Number(b.gainDb).toFixed(1)} dB Q ${Number(b.q).toFixed(2)}`);
      }
    });
    const blob = new Blob([lines.join('\r\n') + '\r\n'], { type: 'text/plain;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `KAIRO_EQ_${(eq.presetName || 'Custom').replace(/[^a-z0-9_-]+/gi, '_')}.txt`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1500);
    toast('Perfil Equalizer APO (.txt) exportado');
  };
  const syncPreamp = (val) => {
    eq.preampDb = Math.max(-15, Math.min(6, Number(val) || 0));
    eq.presetName = 'Custom';
    $('eq-pre').value = eq.preampDb;
    $('eq-pre-num').value = eq.preampDb.toFixed(1);
    pushEq();
  };
  $('eq-pre').oninput = (e) => syncPreamp(e.target.value);
  $('eq-pre-num').onchange = (e) => syncPreamp(e.target.value);

  root.querySelectorAll('[data-sel-band]').forEach((el) => {
    el.onclick = () => { state.eqSelectedBand = Number(el.dataset.selBand); renderMain(); };
  });
  const bi = Math.max(0, Math.min(9, state.eqSelectedBand ?? 0));
  const sb = eq.bands[bi];
  $('btn-band-toggle').onclick = async () => { sb.enabled = sb.enabled === false; eq.presetName = 'Custom'; await pushEq(true); renderMain(); };
  $('btn-band-solo')?.addEventListener('click', async () => {
    const nextSolo = (state.eqSoloBand === bi) ? -1 : bi;
    state.eqSoloBand = nextSolo;
    await api('/api/eq/solo', 'POST', { band: nextSolo });
    toast(nextSolo >= 0 ? `Band Solo activo: B${nextSolo + 1} (${Math.round(sb.freqHz)} Hz)` : 'Band Solo desactivado');
    renderMain();
  });
  root.querySelectorAll('[data-ftype]').forEach((btn) => {
    btn.onclick = async () => { sb.type = Number(btn.dataset.ftype); eq.enabled = true; eq.presetName = 'Custom'; await pushEq(true); renderMain(); };
  });
  const setFreq = (hz) => {
    sb.freqHz = Math.max(20, Math.min(20000, Math.round(Number(hz) || 1000)));
    eq.enabled = true; eq.presetName = 'Custom';
    $('peq-freq-sl').value = (Math.log(sb.freqHz / 20) / Math.log(1000)).toFixed(4);
    $('peq-freq-num').value = sb.freqHz;
    updateBandPill(bi); drawEqCurve(); pushEq();
  };
  $('peq-freq-sl').oninput = (e) => setFreq(20 * Math.pow(1000, Number(e.target.value)));
  $('peq-freq-num').onchange = (e) => setFreq(e.target.value);
  const setGain = (db) => {
    sb.gainDb = Math.max(-15, Math.min(15, Math.round((Number(db) || 0) * 10) / 10));
    eq.enabled = true; eq.presetName = 'Custom';
    $('peq-gain-sl').value = sb.gainDb;
    $('peq-gain-num').value = sb.gainDb.toFixed(1);
    updateBandPill(bi); drawEqCurve(); pushEq();
  };
  $('peq-gain-sl').oninput = (e) => setGain(e.target.value);
  $('peq-gain-num').onchange = (e) => setGain(e.target.value);
  const setQ = (qv) => {
    sb.q = Math.max(0.1, Math.min(12, Math.round((Number(qv) || 1.414) * 100) / 100));
    eq.enabled = true; eq.presetName = 'Custom';
    $('peq-q-sl').value = sb.q;
    $('peq-q-num').value = sb.q.toFixed(2);
    drawEqCurve(); pushEq();
  };
  $('peq-q-sl').oninput = (e) => setQ(e.target.value);
  $('peq-q-num').onchange = (e) => setQ(e.target.value);

  root.querySelectorAll('[data-preset]').forEach((btn) => {
    btn.onclick = async () => {
      const name = btn.dataset.preset;
      const [pre, gains] = EQ_PRESETS[name];
      const defFreqs = [31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000];
      eq.presetName = name; eq.enabled = name !== 'Flat (Bit-Perfect)'; eq.preampDb = pre;
      gains.forEach((g, i) => {
        eq.bands[i].enabled = true;
        eq.bands[i].type = i === 0 ? 1 : (i === 9 ? 2 : 0);
        eq.bands[i].freqHz = defFreqs[i];
        eq.bands[i].gainDb = g;
        eq.bands[i].q = 1.414;
      });
      await pushEq(true);
      renderMain();
    };
  });
}

function renderConnect(root) {
  const b = state.bootstrap;
  const st = state.status || {};
  const peers = st.peers || [];
  const isLocal = !st.controllingRemote;

  const dedupedTrusted = [];
  const seenTrusted = new Set();
  for (const td of (st.trustedDevices || [])) {
    const key = `${(td.deviceName || '').toLowerCase().trim()}|${(td.platform || '').toLowerCase().trim()}`;
    if (!seenTrusted.has(key)) { seenTrusted.add(key); dedupedTrusted.push(td); }
  }
  const dedupedSaved = [];
  const seenSaved = new Set();
  for (const sp of (st.savedPeers || [])) {
    const key = `${(sp.deviceName || '').toLowerCase().trim()}|${(sp.platform || '').toLowerCase().trim()}`;
    if (!seenSaved.has(key)) { seenSaved.add(key); dedupedSaved.push(sp); }
  }

  root.innerHTML = `
    <div class="narrow-admin-wrap">
    <h1 class="page-title">Dispositivos (HiFi Connect)</h1>
    <p class="page-sub">Control bidireccional Android ↔ PC en tu Wi-Fi. Esta PC escucha en <b>${esc(b.localIp)}:47821</b></p>

    <div class="panel-card clickable row-between ${isLocal ? 'active' : ''}" id="btn-sel-local">
      <div><div style="font-size:14px;font-weight:600">${esc(b.localDeviceName)} (Esta PC)</div><div style="font-size:11.5px;color:var(--text-2)">Reproducción local WASAPI / ASIO</div></div>
      ${isLocal ? '<span class="q-badge green">ACTIVO</span>' : '<button class="pill-btn">Usar PC</button>'}
    </div>

    <div class="panel-card" style="margin-top:10px;">
      <div class="qr-pair-wrap" style="margin-bottom:${dedupedTrusted.length ? '10px' : '0'};">
        <div class="qr-canvas-box"><canvas id="connect-qr-canvas" width="112" height="112"></canvas></div>
        <div style="flex:1;min-width:200px;">
          <div style="font-size:13px;font-weight:600">PIN &amp; QR de emparejamiento LAN</div>
          <div style="font-size:11.5px;color:var(--text-2);margin-bottom:8px;">Escanea o pega el código en Android (HiFi Connect). Solo se pide la primera vez.</div>
          <div style="display:flex;align-items:center;gap:8px;flex-wrap:wrap;">
            <span style="font-family:var(--font-mono);font-size:16px;font-weight:700;letter-spacing:0.18em;padding:4px 10px;border-radius:4px;background:var(--surface-2);border:1px solid var(--border);color:var(--crimson);">${esc(st.connectPin || '------')}</span>
            <button class="pill-btn" id="btn-regen-pin" aria-label="Generar nuevo PIN">Nuevo PIN</button>
            <button class="pill-btn" id="btn-copy-pair-uri" style="font-size:11px;">Copiar código QR</button>
          </div>
        </div>
      </div>
      ${dedupedTrusted.length ? `
        <div style="font-size:11px;color:var(--text-2);margin-bottom:6px;font-family:Consolas,monospace;">DISPOSITIVOS DE CONFIANZA (${dedupedTrusted.length})</div>
        <div style="display:flex;flex-direction:column;gap:6px;">
          ${dedupedTrusted.map((td) => `
            <div class="row-between" style="padding:6px 10px;border-radius:6px;background:var(--surface-2);">
              <span style="font-size:12.5px;font-weight:600">${esc(td.deviceName)}</span>
              <button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-revoke="${esc(td.deviceId)}">Olvidar</button>
            </div>`).join('')}
        </div>` : ''}
    </div>

    ${state.pendingPairPeerId ? `
      <div class="panel-card active" style="margin-top:10px;">
        <div style="font-size:13px;font-weight:600;margin-bottom:6px;">Emparejar dispositivo (${esc(state.pendingPairPeerName || 'Android')})</div>
        <div style="font-size:11.5px;color:var(--text-2);margin-bottom:8px;">Escribe el PIN de 6 dígitos que aparece en la app del dispositivo. Solo se pedirá una vez.</div>
        <div class="input-row" style="margin-bottom:0;">
          <input class="text-input" id="pair-pin-input" type="password" inputmode="numeric" placeholder="PIN de 6 dígitos..." />
          <button class="pill-btn primary" id="btn-pair-submit">Emparejar</button>
          <button class="pill-btn" id="btn-pair-cancel">Cancelar</button>
        </div>
      </div>` : ''}

    ${(peers.length > 0 || st.controllingRemote) ? `
      <div class="panel-card" style="display:flex;gap:8px;flex-wrap:wrap;align-items:center;justify-content:space-between;">
        <div>
          <div style="font-size:13px;font-weight:600">Handoff &amp; Sincronización Wi-Fi</div>
          <div style="font-size:11.5px;color:var(--text-2)">Transfiere canción + segundo exacto o sincroniza Favoritos y Playlists</div>
        </div>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          ${st.controllingRemote ? `<button class="pill-btn primary" id="btn-handoff-pull">Continuar aquí en PC</button>` : `<button class="pill-btn primary" id="btn-handoff-push">Pasar al dispositivo</button>`}
          <button class="pill-btn" id="btn-sync-col">Sincronizar Favoritos &amp; Playlists</button>
        </div>
      </div>` : ''}

    <div class="section-hdr" style="margin-top:16px;">Dispositivos en tu Wi-Fi (${peers.length})</div>
    ${peers.length ? peers.map((p) => {
    const ctrl = st.controllingRemote && st.activeRemotePeer?.deviceId === p.deviceId;
    return `
        <div class="panel-card clickable row-between ${ctrl ? 'active' : ''}" data-peer="${esc(p.deviceId)}">
          <div>
            <div style="font-size:14px;font-weight:600">${esc(p.deviceName)}</div>
            <div style="font-size:11.5px;color:var(--text-2)">${esc(p.ip)} · ${esc(p.dacName || p.platform)} ${p.trackTitle ? `· ${esc(p.trackTitle)}` : ''}</div>
          </div>
          <div style="display:flex;align-items:center;gap:6px;">
            <button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-browse-peer="${esc(p.deviceId)}" title="Explorar biblioteca para streaming o descarga sin cambiar la reproducción">Explorar</button>
            ${p.saved
              ? `<button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-forget-peer="${esc(p.deviceId)}">Olvidar</button>`
              : `<button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-save-peer="${esc(p.deviceId)}">Guardar</button>`}
            <span class="q-badge ${ctrl ? 'green' : ''}">${ctrl ? 'CONTROLANDO' : 'CONECTAR'}</span>
          </div>
        </div>`;
  }).join('') : '<div class="panel-card" style="color:var(--text-2);font-size:12.5px;">Abre KAIRO Player en tu Android o PC en el mismo Wi-Fi o conéctalo manualmente por IP abajo.</div>'}

    ${dedupedSaved.length ? `
      <div class="section-hdr" style="margin-top:16px;">Dispositivos guardados (${dedupedSaved.length})</div>
      ${dedupedSaved.map((sp) => {
        const ctrl = st.controllingRemote && st.activeRemotePeer?.deviceId === sp.deviceId;
        return `
          <div class="panel-card clickable row-between ${ctrl ? 'active' : ''}" data-peer="${esc(sp.deviceId)}">
            <div>
              <div style="font-size:14px;font-weight:600">${esc(sp.deviceName)}</div>
              <div style="font-size:11.5px;color:var(--text-2)">${esc(sp.ip)}:${sp.port || 47821} · ${esc(sp.platform || 'ANDROID')} ${sp.online ? '· En línea' : '· Guardado'}</div>
            </div>
            <div style="display:flex;align-items:center;gap:6px;">
              <button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-browse-peer="${esc(sp.deviceId)}" title="Explorar biblioteca para streaming o descarga">Explorar</button>
              <button class="pill-btn" style="padding:3px 9px;font-size:11px;" data-forget-peer="${esc(sp.deviceId)}">Olvidar</button>
              <span class="q-badge ${ctrl ? 'green' : ''}">${ctrl ? 'CONTROLANDO' : 'CONECTAR'}</span>
            </div>
          </div>`;
      }).join('')}
    ` : ''}

    <div class="input-row" style="margin-top:14px;">
      <input class="text-input" id="manual-ip" placeholder="IP del dispositivo (ej. 192.168.0.3)" />
      <button class="pill-btn primary" id="btn-manual-ip">Conectar IP</button>
    </div>

    ${(() => {
      const libPeer = st.controllingRemote ? st.activeRemotePeer : state.browsePeer;
      if (!libPeer) return '';
      const localKeys = new Set(state.tracks.map((t) => `${(t.title || '').toLowerCase().trim()}|${(t.artist || '').toLowerCase().trim()}`));
      return `
      <div class="row-between" style="margin-top:18px;margin-bottom:8px;gap:8px;flex-wrap:wrap;">
        <div class="section-hdr" style="margin:0;">Biblioteca en ${esc(libPeer.deviceName || 'Dispositivo')} (${state.remoteLib.length})</div>
        <div style="display:flex;gap:8px;align-items:center;">
          ${!st.controllingRemote ? `<button class="pill-btn" id="btn-close-browse" style="padding:4px 10px;font-size:11px;">Cerrar</button>` : ''}
          ${state.remoteLib.length ? `<button class="pill-btn primary" id="btn-bulk-sync-pc" aria-label="Descargar canciones faltantes a PC">Descargar faltantes a PC</button>` : ''}
        </div>
      </div>
      <div class="folder-search-bar" style="margin-bottom:10px;">
        ${SVG.search}
        <input id="remote-lib-search" type="text" placeholder="Buscar en ${esc(libPeer.deviceName || 'dispositivo')} (título, artista, álbum)..." value="${esc(state.remoteLibQuery || '')}" autocomplete="off" />
        <button id="remote-lib-search-clear" class="folder-search-clear ${state.remoteLibQuery ? '' : 'hidden'}" title="Limpiar">${SVG.close}</button>
      </div>
      <div class="track-list" id="remote-lib-list">${state.remoteLib.length ? state.remoteLib.slice(0, 400).map((it, idx) => {
        const badgeTxt = it.qualityBadge || it.quality || (it.extension || '').toUpperCase();
        const badgeCls = /dsd|sacd/i.test(badgeTxt) ? 'dsd' : (/hr|hi.?res|24b/i.test(badgeTxt) ? 'hr' : (/sq|flac|wav|alac/i.test(badgeTxt) ? 'sq' : ''));
        const dlSt = state.remoteDownloads[it.id] || '';
        const alreadyLocal = localKeys.has(`${(it.title || '').toLowerCase().trim()}|${(it.artist || '').toLowerCase().trim()}`);
        const isStreaming = state.remoteStreamingId === it.id;
        return `
        <div class="track-row" data-rplay="${esc(it.id)}">
          <div class="track-thumb"><img loading="lazy" src="${artUrl(it.id, true, false, libPeer.deviceId)}" onerror="this.style.display='none'" alt="" />${SVG.note}</div>
          <div class="track-main"><div class="track-title">${esc(it.title)}</div><div class="track-sub">${esc(it.artist)}${it.album ? ` · ${esc(it.album)}` : ''}</div></div>
          ${badgeTxt ? `<span class="q-badge ${badgeCls}">${esc(badgeTxt)}</span>` : ''}
          <button class="pill-btn" style="padding:4px 10px;font-size:11px;" data-rstream="${idx}" ${isStreaming ? 'disabled' : ''} title="Escuchar en el DAC de este PC (Lossless LAN)">${isStreaming ? 'Cargando...' : 'En PC'}</button>
          <button class="tiny-btn ${dlSt === 'done' || alreadyLocal ? 'fav' : ''}" data-rdownload="${idx}" ${dlSt === 'downloading' ? 'disabled' : ''} title="${dlSt === 'done' || alreadyLocal ? 'Descargada en tu biblioteca' : 'Descargar a tu PC'}">${dlSt === 'done' || alreadyLocal ? SVG.check : (dlSt === 'downloading' ? '…' : SVG.download)}</button>
          ${st.controllingRemote ? `<button class="tiny-btn" data-rq="${esc(it.id)}" title="Añadir a cola remota">${SVG.queueAdd}</button>` : ''}
        </div>`;
      }).join('') : '<div class="panel-card" style="color:var(--text-2);font-size:12.5px;">Sin resultados en el dispositivo remoto.</div>'}</div>`;
    })()}</div>`;

  const qrCanvas = $('connect-qr-canvas');
  const pairUri = `kairo://pair?ip=${encodeURIComponent(b.localIp || '')}&port=47821&pin=${encodeURIComponent(st.connectPin || '')}&name=${encodeURIComponent(b.localDeviceName || 'PC')}`;
  if (qrCanvas && window.KairoStudio && b.localIp) {
    window.KairoStudio.drawQrToCanvas(qrCanvas, pairUri, '#0d0e11', '#f1efea');
  }
  $('btn-copy-pair-uri')?.addEventListener('click', () => {
    navigator.clipboard?.writeText(pairUri).catch(() => {});
    toast('URI de emparejamiento copiada');
  });
  $('btn-handoff-pull')?.addEventListener('click', async () => {
    toast('Transfiriendo reproducción a este PC...');
    const r = await api('/api/connect/handoff', 'POST', { direction: 'pull' });
    toast(r.message || (r.ok ? 'Continuando en PC' : 'Error en Handoff'));
    setTimeout(renderMain, 300);
  });
  $('btn-handoff-push')?.addEventListener('click', async () => {
    toast('Enviando reproducción a Android...');
    const r = await api('/api/connect/handoff', 'POST', { direction: 'push' });
    toast(r.message || (r.ok ? 'Enviado al celular' : 'Error en Handoff'));
  });
  $('btn-sync-col')?.addEventListener('click', async () => {
    toast('Sincronizando Favoritos y Playlists por Wi-Fi...');
    const r = await api('/api/connect/sync-now', 'POST');
    if (r.ok) {
      state.bootstrap.collections = r.collections;
      toast(`Sincronización completa (${r.merged || 0} elementos fusionados)`);
    } else toast('No se encontró dispositivo para sincronizar');
  });
  const activeLibPeer = st.controllingRemote ? st.activeRemotePeer : state.browsePeer;
  $('btn-close-browse')?.addEventListener('click', () => {
    state.browsePeer = null;
    state.remoteLib = [];
    state.remoteLibQuery = '';
    renderMain();
  });
  const rSearch = $('remote-lib-search');
  if (rSearch && activeLibPeer) {
    rSearch.oninput = () => {
      state.remoteLibQuery = rSearch.value;
      $('remote-lib-search-clear')?.classList.toggle('hidden', !rSearch.value);
      clearTimeout(state._remoteSearchTimer);
      state._remoteSearchTimer = setTimeout(async () => {
        await loadRemoteLibrary(activeLibPeer, state.remoteLibQuery);
        if (state.view === 'connect') {
          const caret = rSearch.selectionStart;
          renderMain();
          const ni = $('remote-lib-search');
          if (ni) { ni.focus(); try { ni.setSelectionRange(caret, caret); } catch (_) {} }
        }
      }, 220);
    };
  }
  $('remote-lib-search-clear')?.addEventListener('click', async () => {
    state.remoteLibQuery = '';
    await loadRemoteLibrary(activeLibPeer, '');
    renderMain();
  });
  $('btn-bulk-sync-pc')?.addEventListener('click', async () => {
    const peer = activeLibPeer;
    if (!peer || !state.remoteLib.length) return;
    const localKeys = new Set(state.tracks.map((t) => `${(t.title || '').toLowerCase().trim()}|${(t.artist || '').toLowerCase().trim()}`));
    const missing = state.remoteLib.filter((it) => !localKeys.has(`${(it.title || '').toLowerCase().trim()}|${(it.artist || '').toLowerCase().trim()}`));
    if (!missing.length) { toast('Tu PC ya tiene todas las pistas mostradas'); return; }
    toast(`Descargando ${missing.length} pistas desde ${peer.deviceName}...`);
    let okCount = 0;
    for (let i = 0; i < missing.length; i++) {
      const it = missing[i];
      state.remoteDownloads[it.id] = 'downloading';
      const r = await api('/api/connect/download-remote', 'POST', {
        peerId: peer.deviceId,
        trackId: it.id,
        title: it.title || '',
        artist: it.artist || '',
        album: it.album || '',
        extension: it.extension || '',
        fileName: it.fileName || ''
      });
      if (r.ok) { okCount++; state.remoteDownloads[it.id] = 'done'; }
      else state.remoteDownloads[it.id] = 'error';
    }
    toast(`Descarga LAN lista: ${okCount}/${missing.length} pistas guardadas en tu biblioteca`);
    await loadAllData();
    renderMain();
  });
  $('btn-regen-pin')?.addEventListener('click', async () => {
    const r = await api('/api/connect/pin', 'POST', {});
    if (r.ok) {
      if (state.status) state.status.connectPin = r.connectPin;
      toast(`Nuevo PIN generado: ${r.connectPin}`);
      renderMain();
    }
  });
  root.querySelectorAll('[data-revoke]').forEach((btn) => {
    btn.onclick = async () => {
      await api('/api/connect/revoke', 'POST', { deviceId: btn.dataset.revoke });
      toast('Dispositivo eliminado de confianza');
      setTimeout(renderMain, 200);
    };
  });
  $('btn-pair-cancel')?.addEventListener('click', () => {
    state.pendingPairPeerId = null;
    state.pendingPairPeerName = null;
    renderMain();
  });
  $('btn-pair-submit')?.addEventListener('click', async () => {
    const pin = ($('pair-pin-input')?.value || '').trim();
    if (!pin) return;
    const r = await api('/api/connect/pair-peer', 'POST', { deviceId: state.pendingPairPeerId, pin });
    if (r.ok) {
      state.pendingPairPeerId = null;
      state.pendingPairPeerName = null;
      await loadRemoteLibrary();
      toast('Dispositivo emparejado y guardado');
      renderQueuePanels(true);
      renderMain();
    } else {
      toast(r.error || 'PIN incorrecto');
    }
  });
  $('btn-sel-local').onclick = async () => {
    await api('/api/connect/select', 'POST', { deviceId: '' });
    toast('Control local activo en esta PC');
    setTimeout(renderMain, 250);
  };
  root.querySelectorAll('[data-save-peer]').forEach((btn) => {
    btn.onclick = async (e) => {
      e.stopPropagation();
      const r = await api('/api/connect/save-peer', 'POST', { deviceId: btn.dataset.savePeer });
      toast(r.ok ? 'Dispositivo guardado' : 'No se pudo guardar');
      setTimeout(renderMain, 200);
    };
  });
  root.querySelectorAll('[data-forget-peer]').forEach((btn) => {
    btn.onclick = async (e) => {
      e.stopPropagation();
      await api('/api/connect/forget-peer', 'POST', { deviceId: btn.dataset.forgetPeer });
      toast('Dispositivo olvidado');
      setTimeout(renderMain, 200);
    };
  });
  root.querySelectorAll('[data-browse-peer]').forEach((btn) => {
    btn.onclick = async (e) => {
      e.stopPropagation();
      const pid = btn.dataset.browsePeer;
      const peerObj = peers.find((x) => x.deviceId === pid) || (st.savedPeers || []).find((x) => x.deviceId === pid);
      if (!peerObj) return;
      state.browsePeer = peerObj;
      state.remoteLibQuery = '';
      state.remoteLibDrill = null;
      state.remoteLibTab = 'albums';
      state.view = 'remote-lib';
      renderMain();
      await loadRemoteLibrary(peerObj, '');
      if (state.view === 'remote-lib') renderMain();
    };
  });
  root.querySelectorAll('[data-peer]').forEach((el) => {
    el.onclick = async () => {
      const pid = el.dataset.peer;
      const peerObj = peers.find((x) => x.deviceId === pid) || (st.savedPeers || []).find((x) => x.deviceId === pid);
      const r = await api('/api/connect/select', 'POST', { deviceId: pid });
      if (r.requiresPairing) {
        state.pendingPairPeerId = pid;
        state.pendingPairPeerName = peerObj?.deviceName || 'Dispositivo';
        toast('Ingresa el PIN del dispositivo para emparejarlo');
        renderMain();
        return;
      }
      if (!r.ok) {
        toast(r.error || 'Dispositivo sin conexión en la red');
        return;
      }
      state.browsePeer = peerObj || null;
      state.remoteLibQuery = '';
      await loadRemoteLibrary(peerObj, '');
      toast('Conectado al dispositivo remoto');
      renderQueuePanels(true);
      renderMain();
    };
  });
  $('btn-manual-ip').onclick = async () => {
    const ip = $('manual-ip').value.trim();
    if (!ip) return;
    const r = await api('/api/connect/manual', 'POST', { ip });
    if (r.requiresPairing && r.deviceId) {
      state.pendingPairPeerId = r.deviceId;
      state.pendingPairPeerName = r.deviceName || ip;
      toast('Ingresa el PIN del dispositivo para emparejarlo');
      renderMain();
      return;
    }
    if (r.ok) { await loadRemoteLibrary(); toast(`Conectado y guardado: ${ip}`); renderQueuePanels(true); renderMain(); }
    else toast(`No se pudo conectar a ${ip}:47821`);
  };
  root.querySelectorAll('[data-rplay]').forEach((el) => {
    el.onclick = () => {
      if (!st.controllingRemote) {
        const it = state.remoteLib.find((x) => x.id === el.dataset.rplay);
        if (it && activeLibPeer) {
          toast(`Streaming Lossless en PC: ${it.title}...`);
          state.remoteStreamingId = it.id;
          renderMain();
          api('/api/connect/play-remote-locally', 'POST', {
            peerId: activeLibPeer.deviceId,
            trackId: it.id, title: it.title, artist: it.artist, album: it.album, extension: it.extension || ''
          }).then((r) => {
            state.remoteStreamingId = '';
            if (!r.ok) toast(r.error || 'No se pudo reproducir el stream');
            renderMain();
          });
        }
        return;
      }
      api('/api/connect/remote-play', 'POST', { trackId: el.dataset.rplay });
    };
  });
  root.querySelectorAll('[data-rstream]').forEach((el) => {
    el.onclick = async (e) => {
      e.stopPropagation();
      const it = state.remoteLib[Number(el.dataset.rstream)];
      if (!it || !activeLibPeer) return;
      state.browsePeer = activeLibPeer;
      state.remoteStreamingId = it.id;
      renderMain();
      toast(`Streaming Lossless en PC: ${it.title}...`);
      const r = await api('/api/connect/play-remote-locally', 'POST', {
        peerId: activeLibPeer.deviceId,
        trackId: it.id, title: it.title, artist: it.artist, album: it.album, extension: it.extension || ''
      });
      state.remoteStreamingId = '';
      if (!r.ok) toast(r.error || 'No se pudo reproducir el stream desde el dispositivo');
      renderMain();
    };
  });
  root.querySelectorAll('[data-rdownload]').forEach((el) => {
    el.onclick = async (e) => {
      e.stopPropagation();
      const it = state.remoteLib[Number(el.dataset.rdownload)];
      if (!it || !activeLibPeer || state.remoteDownloads[it.id] === 'downloading') return;
      state.remoteDownloads[it.id] = 'downloading';
      renderMain();
      toast(`Descargando: ${it.title}...`);
      const r = await api('/api/connect/download-remote', 'POST', {
        peerId: activeLibPeer.deviceId,
        trackId: it.id,
        title: it.title || '',
        artist: it.artist || '',
        album: it.album || '',
        extension: it.extension || '',
        fileName: it.fileName || ''
      });
      if (r.ok) {
        state.remoteDownloads[it.id] = 'done';
        toast(`Guardada en tu PC: ${r.fileName || it.title}`);
        await loadAllData();
      } else {
        state.remoteDownloads[it.id] = 'error';
        toast(r.error || 'Error descargando pista');
      }
      renderMain();
    };
  });
  root.querySelectorAll('[data-rq]').forEach((el) => {
    el.onclick = (e) => { e.stopPropagation(); api('/api/connect/remote-queue', 'POST', { trackId: el.dataset.rq }); toast('Añadida a cola remota'); };
  });
}

function openAutoEqTxtModal() {
  const card = $('modal-card');
  $('modal-backdrop').classList.remove('hidden');
  card.innerHTML = `
    <h3 style="margin-bottom:8px;">Importar AutoEQ / squig.link (.txt)</h3>
    <p style="font-size:12px;color:var(--text-2);margin-bottom:10px;">Pega el contenido de tu archivo ParametricEQ.txt (Preamp + Filter 1..10):</p>
    <input class="text-input" id="aeq-custom-name" placeholder="Nombre del perfil (ej. Mi IEM personalizado)" style="width:100%;margin-bottom:8px;" />
    <textarea id="aeq-custom-txt" class="text-input" rows="8" style="width:100%;font-family:Consolas,monospace;font-size:11.5px;resize:vertical;" placeholder="Preamp: -4.2 dB&#10;Filter 1: ON LSC Fc 105 Hz Gain 4.0 dB Q 0.71&#10;..."></textarea>
    <div style="display:flex;justify-content:flex-end;gap:8px;margin-top:12px;">
      <button class="pill-btn" id="aeq-cancel">Cancelar</button>
      <button class="pill-btn primary" id="aeq-apply-txt">Aplicar al EQ 64-bit</button>
    </div>`;
  $('aeq-cancel').onclick = () => $('modal-backdrop').classList.add('hidden');
  $('aeq-apply-txt').onclick = async () => {
    const txt = $('aeq-custom-txt').value;
    const name = $('aeq-custom-name').value.trim() || 'Perfil Importado';
    const r = await api('/api/autoeq/apply', 'POST', { txt, name });
    if (r.ok) {
      state.bootstrap = r.bootstrap;
      $('modal-backdrop').classList.add('hidden');
      toast(`AutoEQ aplicado: ${name}`);
      renderMain();
    } else toast('Formato ParametricEQ.txt no reconocido');
  };
}

async function loadRemoteLibrary(peer = null, query = '') {
  const p = peer || state.browsePeer || state.status?.activeRemotePeer || null;
  const params = new URLSearchParams();
  if (p?.deviceId) params.set('peerId', p.deviceId);
  if (query) params.set('q', query);
  params.set('limit', '400');
  const res = await api(`/api/connect/remote-library?${params.toString()}`);
  state.remoteLib = Array.isArray(res) ? res : [];
  if (p) state.browsePeer = p;
}

async function pickFolderAction() {
  const r = await api('/api/pick-folder', 'POST');
  if (r.folder) {
    state.bootstrap.collections = r.collections;
    toast(`Escaneando carpeta: ${r.folder.split('\\').pop()}...`);
    renderMain();
  }
}

async function pickFileAction() {
  const r = await api('/api/pick-file', 'POST');
  if (r.ok) {
    await loadAllData();
    toast(`Reproduciendo: ${r.track.title}`);
  }
}

window.openLyricsSearchModal = async function () {
  const eff = getEffectivePlayback();
  const title = eff?.title || '';
  const artist = eff?.artist || '';
  const card = $('modal-card');
  $('modal-backdrop').classList.remove('hidden');
  card.innerHTML = `
    <h3 style="margin-bottom:12px;">Buscar letra en LRCLIB</h3>
    <div class="input-row">
      <input class="text-input" id="lr-t" value="${esc(title)}" placeholder="Título" />
      <input class="text-input" id="lr-a" value="${esc(artist)}" placeholder="Artista" />
      <button class="pill-btn primary" id="lr-go">Buscar</button>
    </div>
    <div id="lr-res" style="display:flex;flex-direction:column;gap:6px;max-height:300px;overflow-y:auto;"></div>`;

  const runSearch = async () => {
    $('lr-res').innerHTML = '<div style="color:var(--text-2);font-size:12px;">Buscando...</div>';
    const arr = await api(`/api/lyrics/search?title=${encodeURIComponent($('lr-t').value)}&artist=${encodeURIComponent($('lr-a').value)}`);
    if (!arr.length) { $('lr-res').innerHTML = '<div style="color:var(--text-muted);font-size:12px;">Sin resultados</div>'; return; }
    $('lr-res').innerHTML = arr.map((c, i) => `
      <div class="panel-card clickable row-between" style="margin:0" data-lc="${i}">
        <div><div style="font-size:13px;font-weight:600">${esc(c.trackName)}</div><div style="font-size:11px;color:var(--text-2)">${esc(c.artistName)} · ${fmtMs((c.duration || 0) * 1000)}</div></div>
        <span class="q-badge ${c.syncedLyrics ? 'green' : ''}">${c.syncedLyrics ? 'SYNC' : 'PLAIN'}</span>
      </div>`).join('');
    $('lr-res').querySelectorAll('[data-lc]').forEach((el) => {
      el.onclick = async () => {
        const c = arr[Number(el.dataset.lc)];
        await api('/api/lyrics/select', 'POST', { syncedLyrics: c.syncedLyrics || '', plainLyrics: c.plainLyrics || '' });
        state.lastLyricsKey = '';
        $('modal-backdrop').classList.add('hidden');
        toast(`Letra aplicada: ${c.trackName}`);
      };
    });
  };
  $('lr-go').onclick = runSearch;
  if (title) runSearch();
};

function openSignalPathModal() {
  const st = state.status || {};
  const fmtRate = (hz) => !hz ? '—' : (hz >= 1000000 ? `${(hz / 1e6).toFixed(2)} MHz` : `${(hz / 1000).toFixed(hz % 1000 ? 1 : 0)} kHz`);
  const srcRate = st.sourceRateHz || st.outputRateHz || 0;
  const outRate = st.outputRateHz || srcRate;
  const resampled = !st.isDsd && srcRate > 0 && outRate > 0 && srcRate !== outRate;
  const rgOn = (st.replayGainMode || 'OFF') !== 'OFF' && !st.isDop && !st.isNativeDsd;
  const eqOn = !!st.eqEnabled && !st.isDop && !st.isNativeDsd;
  const cfOn = (st.crossfeedMode || 'OFF') !== 'OFF' && !st.isDop && !st.isNativeDsd;
  const isBp = !!st.isBitPerfect;

  const nodes = [
    {
      dot: st.isDsd ? 'gold' : 'green',
      title: `Fuente · ${st.qualityLabel || 'Audio'}`,
      sub: srcRate ? `${fmtRate(srcRate)} · ${st.sourceBits || 16}-bit` : 'Sin reproducción activa'
    },
    {
      dot: rgOn ? 'blue' : 'green',
      title: `ReplayGain · ${rgOn ? st.replayGainMode : 'Bypass'}`,
      sub: rgOn ? 'Normalización de ganancia aplicada' : 'Ganancia unitaria (0.0 dB)'
    },
    {
      dot: eqOn ? 'blue' : 'green',
      title: `Ecualizador Paramétrico 64-bit · ${eqOn ? 'Activo' : 'Bypass'}`,
      sub: (st.isDop || st.isNativeDsd) ? 'Auto-bypass en flujo DSD puro' : (eqOn ? 'Filtrado IIR 64-bit en tiempo real' : 'Sin alteración tonal')
    },
    {
      dot: cfOn ? 'blue' : 'green',
      title: `Crossfeed Audífonos · ${cfOn ? st.crossfeedMode : 'OFF'}`,
      sub: cfOn ? 'Mezcla espacial Bauer/Meier con micro-retardo' : 'Estéreo directo sin mezcla'
    },
    {
      dot: resampled ? 'blue' : 'green',
      title: `Resampler Sinc (16-tap) · ${resampled ? (st.resampleMode || 'Activo') : 'Nativo'}`,
      sub: resampled ? `${fmtRate(srcRate)} → ${fmtRate(outRate)}` : `Tasa nativa ${fmtRate(outRate)}`
    },
    {
      dot: (st.isExclusive || st.isDop || st.isNativeDsd) ? 'green' : 'blue',
      title: `Transporte · ${st.transportLabel || 'Inactivo'}`,
      sub: st.isNativeDsd ? 'DSD Nativo directo al DAC' : (st.isDop ? 'DSD over PCM (DoP v1.1)' : (st.isExclusive ? 'Modo Exclusivo sin mezclador de Windows' : 'Mezclador compartido de Windows'))
    },
    {
      dot: isBp ? 'green' : 'blue',
      title: `DAC · ${st.dacName || 'Windows Audio'}`,
      sub: `${fmtRate(outRate)} · ${st.outputBits || 24}-bit · Underruns: ${st.underruns || 0}`
    }
  ];

  const card = $('modal-card');
  $('modal-backdrop').classList.remove('hidden');
  const osResampWarn = resampled || (!st.isExclusive && !st.isDop && !st.isNativeDsd && st.isActive);
  card.innerHTML = `
    <div class="row-between" style="margin-bottom:14px;">
      <h3>Inspector de Ruta de Señal</h3>
      <div style="display:flex;gap:6px;">
        <button class="pill-btn" id="sp-open-dac">DAC &amp; EQ</button>
        <button class="pill-btn" id="sp-open-abx">Test ABX</button>
        <button class="pill-btn" onclick="$('modal-backdrop').classList.add('hidden')">Cerrar</button>
      </div>
    </div>
    <div class="sp-summary ${isBp ? 'bp' : 'proc'}">
      <div class="sp-dot ${isBp ? 'green' : 'blue'}" style="margin-top:0;"></div>
      <div>
        <div style="font-size:13.5px;font-weight:700;color:#fff">${isBp ? 'Bit-Perfect / Lossless Puro' : (st.isActive ? 'Señal Procesada (DSP / Shared)' : 'En espera')}</div>
        <div style="font-size:11.5px;color:var(--text-2)">${esc(st.trackId ? `${st.title || ''} — ${st.artist || ''}` : 'Reproduce una pista para inspeccionar la ruta')}</div>
      </div>
    </div>
    ${osResampWarn ? `<div class="panel-card" style="margin-top:8px;margin-bottom:10px;padding:8px 12px;border-color:#e5b546;font-size:11.5px;color:#e5b546;">Aviso: el mezclador compartido del SO o el remuestreo (${fmtRate(srcRate)} → ${fmtRate(outRate)}) está interviniendo en la señal.</div>` : ''}
    <div class="sp-chain">
      ${nodes.map((n) => `
        <div class="sp-node">
          <div class="sp-dot ${n.dot}"></div>
          <div class="sp-body">
            <div class="sp-title">${esc(n.title)}</div>
            <div class="sp-sub">${esc(n.sub)}</div>
          </div>
        </div>`).join('')}
    </div>`;
  $('sp-open-dac')?.addEventListener('click', () => {
    $('modal-backdrop').classList.add('hidden');
    state.view = 'dac'; state.drilldown = null;
    document.querySelectorAll('.nav-item').forEach((b) => b.classList.toggle('active', b.dataset.view === 'dac'));
    renderMain();
  });
  const abxBtn = $('sp-open-abx');
  if (abxBtn) abxBtn.onclick = () => openAbxModal();
}

function openAbxModal() {
  const eq = state.bootstrap?.eq || { enabled: false, preampDb: 0, presetName: 'Flat', bands: [] };
  const ap = state.bootstrap?.audioPrefs || { crossfeedMode: 'OFF', replayGainMode: 'OFF' };
  const saved = {
    eqEnabled: !!eq.enabled,
    crossfeedMode: ap.crossfeedMode || 'OFF',
    replayGainMode: ap.replayGainMode || 'OFF'
  };

  const modes = {
    eq: {
      label: 'EQ 64-bit (OFF vs ON)',
      aLabel: 'A: Bypass (Bit-Perfect)',
      bLabel: `B: EQ (${eq.presetName || 'Activo'})`,
      apply: (isB) => api('/api/eq', 'POST', { ...eq, enabled: isB })
    },
    crossfeed: {
      label: 'Crossfeed (OFF vs Bauer)',
      aLabel: 'A: Estéreo Directo (OFF)',
      bLabel: 'B: Crossfeed Bauer',
      apply: (isB) => api('/api/audio-prefs', 'POST', { crossfeedMode: isB ? 'BAUER' : 'OFF' })
    },
    rg: {
      label: 'ReplayGain (OFF vs Track)',
      aLabel: 'A: Ganancia Unitaria (OFF)',
      bLabel: 'B: ReplayGain Track',
      apply: (isB) => api('/api/audio-prefs', 'POST', { replayGainMode: isB ? 'TRACK' : 'OFF' })
    }
  };

  let testKey = 'eq';
  let activeSlot = 'A';
  let xIsB = Math.random() >= 0.5;
  let trials = 0;
  let targetTrials = 10;
  let abxAutoGain = true;
  let correct = 0;
  let lastResult = '';

  const binomP = (k, n) => {
    if (n <= 0) return 1;
    let sum = 0;
    const comb = (n2, k2) => {
      let res = 1;
      for (let i = 1; i <= k2; i++) res = (res * (n2 - i + 1)) / i;
      return res;
    };
    for (let i = k; i <= n; i++) sum += comb(n, i) * Math.pow(0.5, n);
    return sum;
  };

  const restoreOriginal = async () => {
    await api('/api/eq', 'POST', { ...eq, enabled: saved.eqEnabled });
    await api('/api/audio-prefs', 'POST', { crossfeedMode: saved.crossfeedMode, replayGainMode: saved.replayGainMode });
    $('modal-backdrop').classList.add('hidden');
  };

  const render = () => {
    const m = modes[testKey];
    const pct = trials > 0 ? Math.round((correct / trials) * 100) : 0;
    const pval = binomP(correct, trials);
    const sig = trials >= 5 ? (pval < 0.01 ? `p=${pval.toFixed(4)} (Muy significativo <0.01)` : (pval < 0.05 ? `p=${pval.toFixed(4)} (Significativo <0.05)` : `p=${pval.toFixed(4)} (No concluyente)`)) : `Objetivo: ${targetTrials} rondas`;
    const card = $('modal-card');
    $('modal-backdrop').classList.remove('hidden');
    card.innerHTML = `
      <div class="row-between" style="margin-bottom:12px;">
        <h3>Asistente Doble Ciego ABX</h3>
        <button class="pill-btn" id="abx-close">Cerrar y restaurar</button>
      </div>
      <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:10px;">
        ${Object.entries(modes).map(([k, v]) => `<button class="pill-btn ${testKey === k ? 'primary' : ''}" data-abx-m="${k}">${v.label}</button>`).join('')}
      </div>
      <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap;margin-bottom:12px;">
        <span style="font-family:var(--font-mono);font-size:10.5px;color:var(--text-muted);">ENSAYOS:</span>
        ${[8, 10, 12, 16].map((n) => `<button class="pill-btn ${targetTrials === n ? 'primary' : ''}" data-abx-n="${n}" style="padding:2px 8px;font-size:11px;">${n}</button>`).join('')}
        <button class="pill-btn ${abxAutoGain ? 'primary' : ''}" id="abx-ag-toggle" style="margin-left:auto;padding:2px 9px;font-size:11px;">Auto-Gain: ${abxAutoGain ? 'ON' : 'OFF'}</button>
      </div>
      <div style="font-size:12px;color:var(--text-2);margin-bottom:12px;">
        Reproduce una pista, alterna en vivo entre <b>A</b>, <b>B</b> y <b>X (incógnita)</b> y adivina si X corresponde a A o B:
      </div>
      <div style="display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px;margin-bottom:14px;">
        <button class="pill-btn ${activeSlot === 'A' ? 'primary' : ''}" id="abx-play-a">${m.aLabel}</button>
        <button class="pill-btn ${activeSlot === 'B' ? 'primary' : ''}" id="abx-play-b">${m.bLabel}</button>
        <button class="pill-btn ${activeSlot === 'X' ? 'primary' : ''}" id="abx-play-x">Escuchar X (?)</button>
      </div>
      <div style="display:grid;grid-template-columns:1fr 1fr;gap:8px;margin-bottom:14px;">
        <button class="pill-btn" id="abx-guess-a">Creo que X es A</button>
        <button class="pill-btn" id="abx-guess-b">Creo que X es B</button>
      </div>
      <div class="panel-card" style="margin:0;">
        <div class="row-between">
          <span style="font-size:13px;font-weight:700">Aciertos: ${correct} / ${trials} (${pct}%)</span>
          <span style="font-size:11.5px;color:${trials >= 5 && pval < 0.05 ? 'var(--green)' : 'var(--text-2)'}">${sig}</span>
        </div>
        ${lastResult ? `<div style="font-size:12px;color:var(--text-2);margin-top:6px;">${esc(lastResult)}</div>` : ''}
      </div>`;

    $('abx-close').onclick = restoreOriginal;
    $('abx-ag-toggle')?.addEventListener('click', () => { abxAutoGain = !abxAutoGain; render(); });
    card.querySelectorAll('[data-abx-n]').forEach((b) => { b.onclick = () => { targetTrials = Number(b.dataset.abxN); render(); }; });
    card.querySelectorAll('[data-abx-m]').forEach((b) => {
      b.onclick = async () => {
        testKey = b.dataset.abxM;
        trials = 0; correct = 0; lastResult = '';
        activeSlot = 'A'; xIsB = Math.random() >= 0.5;
        await modes[testKey].apply(false);
        render();
      };
    });
    $('abx-play-a').onclick = async () => { activeSlot = 'A'; await modes[testKey].apply(false); render(); };
    $('abx-play-b').onclick = async () => { activeSlot = 'B'; await modes[testKey].apply(true); render(); };
    $('abx-play-x').onclick = async () => { activeSlot = 'X'; await modes[testKey].apply(xIsB); render(); };
    const submitGuess = async (guessB) => {
      const ok = (guessB === xIsB);
      trials++;
      if (ok) correct++;
      lastResult = `Ronda ${trials}: ${ok ? '¡Correcto!' : 'Fallaste'} (X era ${xIsB ? 'B' : 'A'})`;
      xIsB = Math.random() >= 0.5;
      activeSlot = 'X';
      await modes[testKey].apply(xIsB);
      render();
    };
    $('abx-guess-a').onclick = () => submitGuess(false);
    $('abx-guess-b').onclick = () => submitGuess(true);
  };

  modes[testKey].apply(false);
  render();
}

function openPlaylistModal(trackId) {
  const pls = state.bootstrap?.collections?.playlists || [];
  const card = $('modal-card');
  $('modal-backdrop').classList.remove('hidden');
  card.innerHTML = `
    <h3 style="margin-bottom:12px;">${trackId ? 'Añadir a Playlist' : 'Nueva Playlist'}</h3>
    ${trackId ? pls.map((p) => `
      <div class="panel-card clickable row-between" style="margin-bottom:6px" data-addpl="${esc(p.id)}">
        <span>${esc(p.name)}</span><span style="color:var(--text-muted);font-size:11px">${p.trackIds.length}</span>
      </div>`).join('') : ''}
    <div class="input-row" style="margin-top:10px;">
      <input class="text-input" id="new-pl-name" placeholder="Nombre de la playlist..." />
      <button class="pill-btn primary" id="btn-create-pl">Crear</button>
    </div>`;
  card.querySelectorAll('[data-addpl]').forEach((el) => {
    el.onclick = async () => {
      const r = await api('/api/playlist/add', 'POST', { playlistId: el.dataset.addpl, trackId });
      state.bootstrap.collections = r.collections;
      $('modal-backdrop').classList.add('hidden');
      toast('Añadida a la playlist');
    };
  });
  $('btn-create-pl').onclick = async () => {
    const name = $('new-pl-name').value.trim();
    if (!name) return;
    const r = await api('/api/playlist/create', 'POST', { name, trackId: trackId || '' });
    state.bootstrap.collections = r.collections;
    $('modal-backdrop').classList.add('hidden');
    toast(`Playlist "${name}" creada`);
    if (state.view === 'playlists') renderMain();
  };
}

function openOnboardingModal(force = false) {
  if (!force && localStorage.getItem('hifi_onboarding_done') === '1') return;
  const steps = [
    {
      tag: 'PASO 1 / 4 · MOTOR DE AUDIO',
      title: 'Audio Bit-Perfect, DSD y EQ 64-bit',
      desc: 'Usa WASAPI Exclusive o ASIO Native para saltar el mezclador de Windows y enviar PCM o DSD puro a tu DAC. También tienes EQ paramétrico de 64 bits, AutoEQ por modelo de audífonos y Crossfeed.'
    },
    {
      tag: 'PASO 2 / 4 · TU BIBLIOTECA',
      title: 'Carpetas locales, NAS y Personalización',
      desc: 'Agrega tus carpetas de música o conecta tu servidor Navidrome/Subsonic/WebDAV en Repositorios. En DAC & DSP puedes activar o desactivar las bandas Obi vintage y elegir letras Dinámicas o Básicas.'
    },
    {
      tag: 'PASO 3 / 4 · HIFI CONNECT LAN',
      title: 'PC ↔ Android con PIN de confianza',
      desc: 'Controla tu música entre celular y PC, transfiere la pista en el segundo exacto (Handoff) y sincroniza tu biblioteca por Wi-Fi local. El PIN solo se pide la primera vez y queda guardado.'
    },
    {
      tag: 'PASO 4 / 4 · ESCUCHA SIN FRICCIÓN',
      title: 'Letras, Sleep Timer y Mini-Reproductor',
      desc: 'Disfruta letras sincronizadas (LRCLIB), temporizador de apagado, rebobinado inteligente y auto-reanudar en pistas largas (≥10 min), además de atajos globales y modo compacto.'
    }
  ];
  let idx = 0;
  const finish = () => {
    localStorage.setItem('hifi_onboarding_done', '1');
    $('modal-backdrop').classList.add('hidden');
  };
  const draw = () => {
    const s = steps[idx];
    const card = $('modal-card');
    $('modal-backdrop').classList.remove('hidden');
    card.innerHTML = `
      <div class="row-between" style="margin-bottom:8px;">
        <span style="font-family:Consolas,monospace;font-size:10.5px;color:var(--accent);font-weight:700;letter-spacing:.08em;">${s.tag}</span>
        <button class="pill-btn" id="ob-skip" style="padding:3px 10px;font-size:11px;">Saltar</button>
      </div>
      <h3 style="margin:4px 0 8px 0;font-size:18px;">${s.title}</h3>
      <p style="font-size:13px;line-height:1.55;color:var(--text-2);margin-bottom:18px;">${s.desc}</p>
      <div class="row-between">
        <div style="display:flex;gap:6px;">
          ${steps.map((_, i) => `<span style="width:${i === idx ? '18px' : '6px'};height:6px;border-radius:3px;background:${i === idx ? 'var(--accent)' : 'var(--border)'};transition:all .2s;"></span>`).join('')}
        </div>
        <div style="display:flex;gap:8px;">
          ${idx > 0 ? '<button class="pill-btn" id="ob-prev">Atrás</button>' : ''}
          <button class="pill-btn primary" id="ob-next">${idx === steps.length - 1 ? 'Empezar' : 'Siguiente'}</button>
        </div>
      </div>`;
    $('ob-skip').onclick = finish;
    $('ob-prev')?.addEventListener('click', () => { idx--; draw(); });
    $('ob-next').onclick = () => {
      if (idx < steps.length - 1) { idx++; draw(); }
      else finish();
    };
  };
  draw();
}

// ═══════════════════════════════════════════════════════════════════════
// Radio en vivo (Radio Browser API — solo reproducción directa)
// ═══════════════════════════════════════════════════════════════════════
const RADIO_COUNTRIES = [
  ['Mexico', 'México'],
  ['United States', 'Estados Unidos'],
  ['Spain', 'España'],
  ['Argentina', 'Argentina'],
  ['Colombia', 'Colombia'],
  ['United Kingdom', 'Reino Unido'],
  ['Japan', 'Japón'],
  ['Germany', 'Alemania'],
  ['France', 'Francia'],
  ['Brazil', 'Brasil'],
  ['ALL', 'Todo el mundo']
];

const RADIO_TAGS = [
  ['favorites', 'Tus estaciones'],
  ['all', 'Todo'],
  ['flac', 'FLAC / Hi-Res'],
  ['pop', 'Pop'],
  ['rock', 'Rock'],
  ['80s', '80s'],
  ['90s', '90s'],
  ['jazz', 'Jazz'],
  ['classical', 'Clásica'],
  ['electronic', 'Electrónica'],
  ['ambient', 'Lo-Fi / Chill'],
  ['mexican', 'Regional'],
  ['cumbia', 'Cumbia'],
  ['salsa', 'Salsa'],
  ['news', 'Noticias']
];

const RADIO_GRADIENTS = [
  'linear-gradient(155deg,#3a2449,#1b1224)',
  'linear-gradient(155deg,#1d3b4d,#0f1e28)',
  'linear-gradient(155deg,#4b2428,#221013)',
  'linear-gradient(155deg,#203d31,#102019)',
  'linear-gradient(155deg,#4a351e,#22180e)',
  'linear-gradient(155deg,#272d4e,#131629)'
];

function radioHashGrad(name) {
  let h = 0;
  for (let i = 0; i < (name || '').length; i++) h = ((h << 5) - h + name.charCodeAt(i)) | 0;
  return RADIO_GRADIENTS[Math.abs(h) % RADIO_GRADIENTS.length];
}

async function fetchRadioList() {
  state.radioLoading = true;
  const qs = `country=${encodeURIComponent(state.radioCountry)}&tag=${encodeURIComponent(state.radioTag)}&q=${encodeURIComponent(state.radioQuery || '')}&limit=90`;
  try {
    const [items, favs] = await Promise.all([api(`/api/radio/stations?${qs}`), api('/api/radio/favorites')]);
    state.radioStations = Array.isArray(items) ? items : [];
    state.radioFavorites = Array.isArray(favs) ? favs : [];
  } catch (_) {
    state.radioStations = [];
  }
  state.radioLoading = false;
  if (state.view === 'radio') {
    const active = document.activeElement;
    const keepFocus = active && active.id === 'radio-search-in';
    const caret = keepFocus ? active.selectionStart : null;
    renderRadio($('stage-content'));
    if (keepFocus) {
      const ni = $('radio-search-in');
      if (ni) {
        ni.focus();
        try { if (caret !== null) ni.setSelectionRange(caret, caret); } catch (_) {}
      }
    }
  }
}

function renderRadio(root) {
  if (!root) return;
  if (!state._radioInitialized) {
    state._radioInitialized = true;
    fetchRadioList();
  }
  const st = state.status || {};
  const activeUrl = (st.isLiveRadio || state.browserRadio) ? (st.isLiveRadio ? (st.trackId || '') : `radio_${state.browserRadio?.station?.uuid || ''}`) : '';
  const favSet = new Set((state.radioFavorites || []).map((f) => f.url));
  const RADIO_STRIPES = ['#6d5d9e', '#3e7a8c', '#8c4c57', '#4c806a', '#8c6d3e', '#56649c'];
  const radioStripe = (name) => {
    let h = 0;
    for (let i = 0; i < (name || '').length; i++) h = ((h << 5) - h + name.charCodeAt(i)) | 0;
    return RADIO_STRIPES[Math.abs(h) % RADIO_STRIPES.length];
  };

  root.innerHTML = `
    <div class="row-between" style="margin-bottom:14px;gap:12px;flex-wrap:wrap;">
      <div>
        <h1 class="page-title" style="margin:0;">Radio</h1>
        <div style="font-size:12px;color:var(--text-2);margin-top:2px;">Streams públicos en vivo (Radio Browser) · Solo reproducción directa</div>
      </div>
      <div style="display:flex;gap:8px;align-items:center;">
        <div class="folder-search-bar" style="width:240px;margin:0;">
          ${SVG.search}
          <input id="radio-search-in" type="text" placeholder="Buscar estaciones..." value="${esc(state.radioQuery || '')}" autocomplete="off" />
        </div>
        <button class="pill-btn primary" id="btn-radio-add">+ Añadir URL</button>
      </div>
    </div>

    ${state.radioShowAdd ? `
      <div class="panel-card" style="margin-bottom:16px;">
        <div style="font-size:13px;font-weight:600;margin-bottom:8px;">Añadir estación personalizada</div>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          <input class="text-input" id="radio-custom-name" placeholder="Nombre (ej. Radio Paradise FLAC)" style="flex:1;min-width:180px;" />
          <input class="text-input" id="radio-custom-url" placeholder="https://stream.ejemplo.com/live" style="flex:2;min-width:240px;" />
          <button class="pill-btn primary" id="btn-radio-custom-save">Guardar</button>
          <button class="pill-btn" id="btn-radio-custom-cancel">Cancelar</button>
        </div>
      </div>` : ''}

    <div class="radio-layout">
      <div class="radio-filters">
        <select class="radio-country-select" id="radio-country-sel">
          ${RADIO_COUNTRIES.map(([k, lbl]) => `<option value="${esc(k)}" ${state.radioCountry === k ? 'selected' : ''}>${esc(lbl)}</option>`).join('')}
        </select>
        ${RADIO_TAGS.map(([k, lbl]) => `<button class="radio-tag-btn ${k === 'flac' ? 'flac' : ''} ${state.radioTag === k ? 'active' : ''}" data-rtag="${esc(k)}">${esc(lbl)}</button>`).join('')}
      </div>
      <div>
        ${state.radioLoading && !state.radioStations.length
          ? `<div class="radio-grid">${'<div class="radio-skeleton"></div>'.repeat(12)}</div>`
          : (state.radioStations.length
            ? `<div class="radio-grid">
                ${state.radioStations.map((s, idx) => {
                  const isFav = s.isFavorite || favSet.has(s.url);
                  const isPlaying = st.isLiveRadio && (activeUrl === `radio_${s.uuid}`);
                  const isFlac = /^flac$/i.test(s.codec || '');
                  const sub = `${(s.codec || '').toUpperCase()}${s.bitrate > 0 ? ` ${s.bitrate}k` : ''}`.trim() || s.country || 'LIVE';
                  return `
                    <div class="radio-card ${isPlaying ? 'playing' : ''}" style="--radio-stripe:${radioStripe(s.name)}" data-ridx="${idx}">
                      ${isPlaying ? '<span class="radio-live-pill">LIVE</span>' : (isFlac ? '<span class="radio-flac-pill">FLAC</span>' : '')}
                      <button class="radio-fav-btn ${isFav ? 'active' : ''}" data-rfav="${idx}" title="Favorito">${SVG.heart}</button>
                      <div class="radio-card-art">
                        ${s.favicon
                          ? `<img loading="lazy" src="${esc(s.favicon)}" onerror="this.style.display='none';if(this.nextElementSibling)this.nextElementSibling.style.display='flex';" alt="" /><div class="radio-card-fallback" style="display:none">${esc(s.name)}</div>`
                          : `<div class="radio-card-fallback">${esc(s.name)}</div>`}
                      </div>
                      <div class="radio-card-meta">
                        <div class="radio-card-name">${esc(s.name)}</div>
                        <div class="radio-card-sub">${esc(sub)}</div>
                      </div>
                    </div>`;
                }).join('')}
              </div>`
            : `<div class="panel-card" style="color:var(--text-2);font-size:13px;">${state.radioTag === 'favorites' ? 'Aún no tienes estaciones en Tus estaciones.' : 'No se encontraron estaciones para este filtro.'}</div>`)}
      </div>
    </div>`;

  $('radio-country-sel').onchange = (e) => {
    state.radioCountry = e.target.value;
    if (state.radioTag === 'favorites') state.radioTag = 'all';
    fetchRadioList();
  };
  root.querySelectorAll('[data-rtag]').forEach((btn) => {
    btn.onclick = () => {
      state.radioTag = btn.dataset.rtag;
      fetchRadioList();
    };
  });
  const rin = $('radio-search-in');
  if (rin) {
    rin.oninput = () => {
      state.radioQuery = rin.value;
      clearTimeout(state._radioSearchTimer);
      state._radioSearchTimer = setTimeout(() => fetchRadioList(), 280);
    };
  }
  $('btn-radio-add').onclick = () => { state.radioShowAdd = !state.radioShowAdd; renderRadio(root); };
  $('btn-radio-custom-cancel')?.addEventListener('click', () => { state.radioShowAdd = false; renderRadio(root); });
  $('btn-radio-custom-save')?.addEventListener('click', async () => {
    const name = ($('radio-custom-name')?.value || '').trim();
    const url = ($('radio-custom-url')?.value || '').trim();
    const r = await api('/api/radio/custom', 'POST', { name, url });
    if (r.ok) {
      state.radioShowAdd = false;
      state.radioTag = 'favorites';
      toast('Estación añadida');
      fetchRadioList();
    } else toast(r.error || 'URL inválida');
  });
  root.querySelectorAll('[data-rfav]').forEach((btn) => {
    btn.onclick = async (e) => {
      e.stopPropagation();
      const s = state.radioStations[Number(btn.dataset.rfav)];
      if (!s) return;
      const r = await api('/api/radio/favorite/toggle', 'POST', s);
      if (r.ok) {
        s.isFavorite = r.isFavorite;
        state.radioFavorites = r.favorites || [];
        toast(r.isFavorite ? 'Añadida a Tus estaciones' : 'Quitada de Tus estaciones');
        if (state.radioTag === 'favorites') fetchRadioList();
        else renderRadio(root);
      }
    };
  });
  root.querySelectorAll('[data-ridx]').forEach((card) => {
    card.onclick = async () => {
      const s = state.radioStations[Number(card.dataset.ridx)];
      if (!s) return;
      stopBrowserRadio();
      toast(`Conectando radio: ${s.name}...`);
      const r = await api('/api/radio/play', 'POST', s);
      if (r.ok) {
        toast(`EN VIVO: ${s.name}`);
        pollStatus();
        renderRadio(root);
      } else if (r.streamUrl) {
        try {
          browserRadioAudio = new Audio(r.streamUrl);
          browserRadioAudio.volume = Math.max(0, Math.min(1, ((state.status?.volume ?? 100) / 100)));
          await browserRadioAudio.play();
          state.browserRadio = { station: s, playing: true };
          toast(`EN VIVO (Web): ${s.name}`);
          applyStatusUpdate(state.status || {});
          renderRadio(root);
        } catch (_) {
          stopBrowserRadio();
          toast(r.error || `No se pudo abrir ${s.name}`);
        }
      } else {
        toast(r.error || `No se pudo abrir ${s.name}`);
      }
    };
  });
}

// ═══════════════════════════════════════════════════════════════════════
// Biblioteca Remota Dedicada (PC <-> Android LAN)
// ═══════════════════════════════════════════════════════════════════════
function renderRemoteLibrary(root) {
  const st = state.status || {};
  const peer = state.browsePeer || (st.controllingRemote ? st.activeRemotePeer : null);
  if (!peer) {
    state.view = 'connect';
    renderConnect(root);
    return;
  }

  const all = state.remoteLib || [];
  const localKeys = new Set(state.tracks.map((t) => `${(t.title || '').toLowerCase().trim()}|${(t.artist || '').toLowerCase().trim()}`));
  const hiRes = all.filter((it) => /dsd|sacd|hr|hi.?res|24b/i.test(it.qualityBadge || it.quality || '') || (it.sampleRateHz || 0) >= 88200 || /^(dsf|dff|iso)$/i.test(it.extension || ''));

  const albumMap = new Map();
  const artistMap = new Map();
  all.forEach((it) => {
    const alb = it.album || 'Sin álbum';
    if (!albumMap.has(alb)) albumMap.set(alb, { name: alb, artist: it.artist || 'Varios artistas', sampleId: it.id, tracks: [] });
    albumMap.get(alb).tracks.push(it);
    const art = it.artist || 'Desconocido';
    if (!artistMap.has(art)) artistMap.set(art, { name: art, sampleId: it.id, albums: new Set(), tracks: [] });
    const ag = artistMap.get(art);
    ag.albums.add(alb);
    ag.tracks.push(it);
  });

  const drill = state.remoteLibDrill;
  const renderRows = (list) => list.length ? list.slice(0, 400).map((it, idx) => {
    const badgeTxt = it.qualityBadge || it.quality || (it.extension || '').toUpperCase();
    const badgeCls = /dsd|sacd/i.test(badgeTxt) ? 'dsd' : (/hr|hi.?res|24b/i.test(badgeTxt) ? 'hr' : (/sq|flac|wav|alac/i.test(badgeTxt) ? 'sq' : ''));
    const dlSt = state.remoteDownloads[it.id] || '';
    const alreadyLocal = localKeys.has(`${(it.title || '').toLowerCase().trim()}|${(it.artist || '').toLowerCase().trim()}`);
    const isStreaming = state.remoteStreamingId === it.id;
    return `
      <div class="track-row" data-rlib-stream="${idx}">
        <div class="track-thumb"><img loading="lazy" src="${artUrl(it.id, true, false, peer.deviceId)}" onerror="this.style.display='none'" alt="" />${SVG.note}</div>
        <div class="track-main"><div class="track-title">${esc(it.title)}</div><div class="track-sub">${esc(it.artist)}${it.album ? ` · ${esc(it.album)}` : ''}</div></div>
        ${badgeTxt ? `<span class="q-badge ${badgeCls}">${esc(badgeTxt)}</span>` : ''}
        <button class="pill-btn" style="padding:4px 10px;font-size:11px;" data-rlib-stream="${idx}" ${isStreaming ? 'disabled' : ''}>${isStreaming ? 'Cargando...' : 'En PC'}</button>
        <button class="tiny-btn ${dlSt === 'done' || alreadyLocal ? 'fav' : ''}" data-rlib-dl="${idx}" ${dlSt === 'downloading' ? 'disabled' : ''} title="Descargar a este PC">${dlSt === 'done' || alreadyLocal ? SVG.check : (dlSt === 'downloading' ? '…' : SVG.download)}</button>
      </div>`;
  }).join('') : '<div class="panel-card" style="color:var(--text-2);font-size:12.5px;">Sin canciones en este dispositivo remoto.</div>';

  const activeList = drill ? drill.tracks : (state.remoteLibTab === 'hires' ? hiRes : all);

  root.innerHTML = `
    <div class="row-between" style="margin-bottom:12px;gap:10px;flex-wrap:wrap;">
      <div style="display:flex;align-items:center;gap:10px;">
        <button class="pill-btn" id="btn-rlib-back" style="padding:5px 10px;">← ${drill ? 'Volver' : 'Dispositivos'}</button>
        <div>
          <h1 class="page-title" style="margin:0;font-size:22px;">${esc(drill ? drill.name : peer.deviceName)}</h1>
          <div style="font-size:11.5px;color:var(--green);font-family:var(--font-mono);">${esc(drill ? `${drill.tracks.length} canciones` : `${peer.ip || ''} · ${all.length} canciones`)}</div>
        </div>
      </div>
      <div style="display:flex;gap:8px;align-items:center;">
        ${activeList.length ? `<button class="pill-btn primary" id="btn-rlib-bulk">Descargar faltantes (${activeList.length})</button>` : ''}
      </div>
    </div>

    <div class="folder-search-bar" style="margin-bottom:12px;">
      ${SVG.search}
      <input id="rlib-search" type="text" placeholder="Buscar en ${esc(peer.deviceName)} (título, artista, álbum)..." value="${esc(state.remoteLibQuery || '')}" autocomplete="off" />
    </div>

    ${!drill ? `
      <div class="rlib-tabs">
        ${[['albums', `Álbumes (${albumMap.size})`], ['artists', `Artistas (${artistMap.size})`], ['songs', `Canciones (${all.length})`], ['hires', `Hi-Res / DSD (${hiRes.length})`]].map(([k, lbl]) =>
          `<button class="rlib-tab ${state.remoteLibTab === k ? 'active' : ''}" data-rlib-tab="${k}">${lbl}</button>`
        ).join('')}
      </div>` : ''}

    ${(() => {
      if (drill || state.remoteLibTab === 'songs' || state.remoteLibTab === 'hires') {
        return `<div class="track-list">${renderRows(activeList)}</div>`;
      }
      if (state.remoteLibTab === 'albums') {
        const albums = [...albumMap.values()].sort((a, b) => a.name.localeCompare(b.name));
        return `<div class="album-grid">${albums.map((alb) => `
          <div class="album-card" data-rlib-alb="${esc(alb.name)}">
            <div class="album-art"><img loading="lazy" src="${artUrl(alb.sampleId, true, false, peer.deviceId)}" onerror="this.style.display='none'" alt="" />${SVG.note}</div>
            <div class="album-name">${esc(alb.name)}</div>
            <div class="album-meta-row"><span class="album-artist">${esc(alb.artist)} · ${alb.tracks.length}</span></div>
          </div>`).join('')}</div>`;
      }
      const artists = [...artistMap.values()].sort((a, b) => a.name.localeCompare(b.name));
      return `<div class="track-list">${artists.map((ar) => `
        <div class="track-row" data-rlib-art="${esc(ar.name)}">
          <div class="track-thumb"><img loading="lazy" src="${artUrl(ar.sampleId, true, false, peer.deviceId)}" onerror="this.style.display='none'" alt="" />${SVG.note}</div>
          <div class="track-main"><div class="track-title">${esc(ar.name)}</div><div class="track-sub">${ar.albums.size} álbumes · ${ar.tracks.length} canciones</div></div>
        </div>`).join('')}</div>`;
    })()}`;

  $('btn-rlib-back').onclick = () => {
    if (state.remoteLibDrill) { state.remoteLibDrill = null; renderRemoteLibrary(root); }
    else { state.view = 'connect'; renderMain(); }
  };
  root.querySelectorAll('[data-rlib-tab]').forEach((b) => {
    b.onclick = () => { state.remoteLibTab = b.dataset.rlibTab; renderRemoteLibrary(root); };
  });
  root.querySelectorAll('[data-rlib-alb]').forEach((c) => {
    c.onclick = () => {
      const g = albumMap.get(c.dataset.rlibAlb);
      if (g) { state.remoteLibDrill = { kind: 'album', name: g.name, tracks: g.tracks }; renderRemoteLibrary(root); }
    };
  });
  root.querySelectorAll('[data-rlib-art]').forEach((c) => {
    c.onclick = () => {
      const g = artistMap.get(c.dataset.rlibArt);
      if (g) { state.remoteLibDrill = { kind: 'artist', name: g.name, tracks: g.tracks }; renderRemoteLibrary(root); }
    };
  });
  const rs = $('rlib-search');
  if (rs) {
    rs.oninput = () => {
      state.remoteLibQuery = rs.value;
      clearTimeout(state._rlibTimer);
      state._rlibTimer = setTimeout(async () => {
        await loadRemoteLibrary(peer, state.remoteLibQuery);
        if (state.view === 'remote-lib') {
          const caret = rs.selectionStart;
          renderRemoteLibrary(root);
          const ni = $('rlib-search');
          if (ni) { ni.focus(); try { ni.setSelectionRange(caret, caret); } catch (_) {} }
        }
      }, 240);
    };
  }
  root.querySelectorAll('[data-rlib-stream]').forEach((el) => {
    el.onclick = async (e) => {
      e.stopPropagation();
      const it = activeList[Number(el.dataset.rlibStream)];
      if (!it) return;
      state.remoteStreamingId = it.id;
      toast(`Streaming Lossless: ${it.title}...`);
      renderRemoteLibrary(root);
      const r = await api('/api/connect/play-remote-locally', 'POST', {
        peerId: peer.deviceId, trackId: it.id, title: it.title || '', artist: it.artist || '',
        album: it.album || '', extension: it.extension || ''
      });
      state.remoteStreamingId = null;
      toast(r.ok ? `En PC: ${it.title}` : (r.error || 'Error al transmitir'));
      pollStatus();
      if (state.view === 'remote-lib') renderRemoteLibrary(root);
    };
  });
  root.querySelectorAll('[data-rlib-dl]').forEach((btn) => {
    btn.onclick = async (e) => {
      e.stopPropagation();
      const it = activeList[Number(btn.dataset.rlibDl)];
      if (!it) return;
      state.remoteDownloads[it.id] = 'downloading';
      renderRemoteLibrary(root);
      const r = await api('/api/connect/download-remote', 'POST', {
        peerId: peer.deviceId, trackId: it.id, title: it.title || '', artist: it.artist || '',
        album: it.album || '', extension: it.extension || '', fileName: it.fileName || ''
      });
      state.remoteDownloads[it.id] = r.ok ? 'done' : 'error';
      toast(r.ok ? `Guardada: ${it.title}` : (r.error || 'Error al descargar'));
      if (r.ok) await loadAllData();
      if (state.view === 'remote-lib') renderRemoteLibrary(root);
    };
  });
  $('btn-rlib-bulk')?.addEventListener('click', async () => {
    const missing = activeList.filter((it) => !localKeys.has(`${(it.title || '').toLowerCase().trim()}|${(it.artist || '').toLowerCase().trim()}`));
    if (!missing.length) { toast('Tu PC ya tiene todas las pistas'); return; }
    toast(`Descargando ${missing.length} pistas desde ${peer.deviceName}...`);
    let okCount = 0;
    for (const it of missing) {
      state.remoteDownloads[it.id] = 'downloading';
      const r = await api('/api/connect/download-remote', 'POST', {
        peerId: peer.deviceId, trackId: it.id, title: it.title || '', artist: it.artist || '',
        album: it.album || '', extension: it.extension || '', fileName: it.fileName || ''
      });
      if (r.ok) { okCount++; state.remoteDownloads[it.id] = 'done'; }
      else state.remoteDownloads[it.id] = 'error';
    }
    toast(`Descarga LAN lista: ${okCount}/${missing.length} guardadas`);
    await loadAllData();
    if (state.view === 'remote-lib') renderRemoteLibrary(root);
  });
}

applyVisualPrefs();
window.applyStaticI18n?.();
init();
setTimeout(() => openOnboardingModal(false), 600);
