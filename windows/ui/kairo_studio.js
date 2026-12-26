/* ════════════════════════════════════════════════════════════════════════════
 * kairo_studio.js — KAIRO Player Fase 3 Studio Engine (Zero Dependencies)
 *   - ISO/IEC 18004 QR Code Encoder (Byte-mode v1–v6, ECC-L)
 *   - Non-destructive Canonical Genre Normalizer (EN / ES / RU / JP aliases)
 *   - True VU Analog Meters (IEC 60268-17, 300ms ballistics) + Stereo Phase
 *   - Local Listening Archive + Obi Collection Card PNG
 *   - Exportable Hardware EQ Card PNG with embedded QR
 *   - Booklet / Gatefold & Liner Notes Drawer + DR / True Peak Badge
 *   - Collector Deck Screensaver (Vinyl / SACD Disc / Braun Radio Tuner)
 * ════════════════════════════════════════════════════════════════════════════ */
(function () {
  'use strict';

  // ── 1. Compact Pure-JS QR Code Encoder (Byte Mode, ECC Level L, Versions 1..6) ──
  const QR_SPEC = [
    null,
    { ver: 1, size: 21, dataCW: 19,  eccCW: 7,  align: [] },
    { ver: 2, size: 25, dataCW: 34,  eccCW: 10, align: [6, 18] },
    { ver: 3, size: 29, dataCW: 55,  eccCW: 15, align: [6, 22] },
    { ver: 4, size: 33, dataCW: 80,  eccCW: 20, align: [6, 26] },
    { ver: 5, size: 37, dataCW: 108, eccCW: 26, align: [6, 30] },
    { ver: 6, size: 41, dataCW: 136, eccCW: 18, blocks: 2, align: [6, 34] },
  ];

  const GF_EXP = new Uint8Array(512);
  const GF_LOG = new Uint8Array(256);
  (() => {
    let x = 1;
    for (let i = 0; i < 255; i++) {
      GF_EXP[i] = x;
      GF_LOG[x] = i;
      x <<= 1;
      if (x & 0x100) x ^= 0x11d;
    }
    for (let i = 255; i < 512; i++) GF_EXP[i] = GF_EXP[i - 255];
  })();
  const gfMul = (a, b) => (a === 0 || b === 0) ? 0 : GF_EXP[GF_LOG[a] + GF_LOG[b]];

  function rsGenerator(deg) {
    let poly = [1];
    for (let i = 0; i < deg; i++) {
      const next = new Array(poly.length + 1).fill(0);
      const r = GF_EXP[i];
      for (let j = 0; j < poly.length; j++) {
        next[j] ^= poly[j];
        next[j + 1] ^= gfMul(poly[j], r);
      }
      poly = next;
    }
    return poly;
  }

  function rsEncode(data, eccLen) {
    const gen = rsGenerator(eccLen);
    const res = new Uint8Array(eccLen);
    for (let i = 0; i < data.length; i++) {
      const factor = data[i] ^ res[0];
      res.copyWithin(0, 1);
      res[eccLen - 1] = 0;
      if (factor !== 0) {
        for (let j = 0; j < eccLen; j++) res[j] ^= gfMul(gen[j + 1], factor);
      }
    }
    return res;
  }

  function bchFormat(val) {
    let d = val << 10;
    const g = 0x537;
    for (let i = 4; i >= 0; i--) {
      if (d & (1 << (i + 10))) d ^= g << i;
    }
    return ((val << 10) | d) ^ 0x5412;
  }

  function encodeQrMatrix(text) {
    const bytes = new TextEncoder().encode(String(text || ''));
    let spec = null;
    for (let v = 1; v <= 6; v++) {
      const s = QR_SPEC[v];
      if (bytes.length + 2 <= s.dataCW) { spec = s; break; }
    }
    if (!spec) {
      // Truncate safely if oversized
      return encodeQrMatrix(String(text).slice(0, 132));
    }
    // Bitstream: mode 0100 + count(8) + bytes + terminator + pad
    const bits = [];
    const pushBits = (v, n) => { for (let i = n - 1; i >= 0; i--) bits.push((v >> i) & 1); };
    pushBits(0b0100, 4);
    pushBits(bytes.length, 8);
    for (const b of bytes) pushBits(b, 8);
    const maxBits = spec.dataCW * 8;
    for (let i = 0; i < 4 && bits.length < maxBits; i++) bits.push(0);
    while (bits.length % 8 !== 0) bits.push(0);
    const data = new Uint8Array(spec.dataCW);
    for (let i = 0; i < bits.length / 8; i++) {
      let b = 0;
      for (let j = 0; j < 8; j++) b = (b << 1) | bits[i * 8 + j];
      data[i] = b;
    }
    let idx = bits.length / 8;
    const pads = [0xec, 0x11];
    let p = 0;
    while (idx < spec.dataCW) { data[idx++] = pads[p++ & 1]; }

    // Interleave blocks (v1..v5: 1 block, v6: 2 equal blocks)
    const numBlocks = spec.blocks || 1;
    const bLen = spec.dataCW / numBlocks;
    const dBlocks = [];
    const eBlocks = [];
    for (let i = 0; i < numBlocks; i++) {
      const slice = data.subarray(i * bLen, (i + 1) * bLen);
      dBlocks.push(slice);
      eBlocks.push(rsEncode(slice, spec.eccCW));
    }
    const codewords = [];
    for (let i = 0; i < bLen; i++) for (let b = 0; b < numBlocks; b++) codewords.push(dBlocks[b][i]);
    for (let i = 0; i < spec.eccCW; i++) for (let b = 0; b < numBlocks; b++) codewords.push(eBlocks[b][i]);

    const N = spec.size;
    const mat = Array.from({ length: N }, () => new Int8Array(N)); // 0=empty, 1=white, 2=black
    const rsv = Array.from({ length: N }, () => new Uint8Array(N));
    const setMod = (r, c, dark, lock) => {
      if (r < 0 || c < 0 || r >= N || c >= N) return;
      mat[r][c] = dark ? 2 : 1;
      if (lock) rsv[r][c] = 1;
    };
    const drawFinder = (r0, c0) => {
      for (let dr = -1; dr <= 7; dr++) {
        for (let dc = -1; dc <= 7; dc++) {
          const inBox = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
          const dark = inBox && (dr === 0 || dr === 6 || dc === 0 || dc === 6 || (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4));
          setMod(r0 + dr, c0 + dc, dark, true);
        }
      }
    };
    drawFinder(0, 0);
    drawFinder(0, N - 7);
    drawFinder(N - 7, 0);
    // Timing
    for (let i = 8; i < N - 8; i++) {
      setMod(6, i, (i & 1) === 0, true);
      setMod(i, 6, (i & 1) === 0, true);
    }
    // Alignment patterns
    for (const ar of spec.align) {
      for (const ac of spec.align) {
        if ((ar === 6 && ac === 6) || (ar === 6 && ac === N - 7) || (ar === N - 7 && ac === 6)) continue;
        for (let dr = -2; dr <= 2; dr++) {
          for (let dc = -2; dc <= 2; dc++) {
            const dark = Math.max(Math.abs(dr), Math.abs(dc)) !== 1;
            setMod(ar + dr, ac + dc, dark, true);
          }
        }
      }
    }
    // Reserve format info + dark module
    for (let i = 0; i < 9; i++) { rsv[8][i] = 1; rsv[i][8] = 1; }
    for (let i = 0; i < 8; i++) { rsv[8][N - 1 - i] = 1; rsv[N - 1 - i][8] = 1; }
    setMod(N - 8, 8, true, true);

    // Place data bits (mask 0: (r + c) % 2 === 0)
    let cwIdx = 0;
    let bitIdx = 7;
    const nextBit = () => {
      if (cwIdx >= codewords.length) return 0;
      const b = (codewords[cwIdx] >> bitIdx) & 1;
      if (--bitIdx < 0) { bitIdx = 7; cwIdx++; }
      return b;
    };
    let dirUp = true;
    for (let c = N - 1; c > 0; c -= 2) {
      if (c === 6) c--;
      for (let i = 0; i < N; i++) {
        const r = dirUp ? (N - 1 - i) : i;
        for (let k = 0; k < 2; k++) {
          const cc = c - k;
          if (rsv[r][cc]) continue;
          const bit = nextBit() ^ (((r + cc) & 1) === 0 ? 1 : 0);
          setMod(r, cc, bit === 1, false);
        }
      }
      dirUp = !dirUp;
    }

    // Format bits for ECC-L (01) + Mask 0 (000) -> 0b01000
    const fmt = bchFormat(0b01000);
    const fmtPos1 = [[8, 0], [8, 1], [8, 2], [8, 3], [8, 4], [8, 5], [8, 7], [8, 8], [7, 8], [5, 8], [4, 8], [3, 8], [2, 8], [1, 8], [0, 8]];
    const fmtPos2 = [[N - 1, 8], [N - 2, 8], [N - 3, 8], [N - 4, 8], [N - 5, 8], [N - 6, 8], [N - 7, 8], [8, N - 8], [8, N - 7], [8, N - 6], [8, N - 5], [8, N - 4], [8, N - 3], [8, N - 2], [8, N - 1]];
    for (let i = 0; i < 15; i++) {
      const dark = ((fmt >> i) & 1) === 1;
      setMod(fmtPos1[i][0], fmtPos1[i][1], dark, true);
      setMod(fmtPos2[i][0], fmtPos2[i][1], dark, true);
    }
    return { size: N, mat };
  }

  function drawQrToCanvas(canvas, text, fg = '#0d0e11', bg = '#f1efea') {
    if (!canvas) return;
    const { size, mat } = encodeQrMatrix(text);
    const quiet = 2;
    const total = size + quiet * 2;
    const px = Math.max(2, Math.floor((canvas.width || 128) / total));
    const dim = total * px;
    if (canvas.width !== dim || canvas.height !== dim) {
      canvas.width = dim;
      canvas.height = dim;
    }
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = bg;
    ctx.fillRect(0, 0, dim, dim);
    ctx.fillStyle = fg;
    for (let r = 0; r < size; r++) {
      for (let c = 0; c < size; c++) {
        if (mat[r][c] === 2) ctx.fillRect((c + quiet) * px, (r + quiet) * px, px, px);
      }
    }
  }

  // ── 2. Canonical Genre Normalizer (non-destructive EN/ES/RU/JP aliases) ──
  const GENRE_ALIASES = [
    [/^(hip[\s\-/]*hop|rap|rap[\s\-/]*hip[\s\-/]*hop|hip[\s\-/]*hop[\s\-/]*rap|хип[\s\-]?хоп|рэп|trap)$/i, 'Hip-Hop'],
    [/^(pop|поп|j-?pop|k-?pop|synth[\s\-]?pop|electropop|indie pop|pop music)$/i, 'Pop'],
    [/^(rock|рок|alt[\s\-]?rock|alternative rock|indie rock|hard rock|classic rock|рок-н-ролл)$/i, 'Rock'],
    [/^(latin|latin music|latino|latina|латино|reggaeton|reguet[oó]n|salsa|bachata|urbano|regional mexicano|banda|cumbia|corridos?)$/i, 'Latin'],
    [/^(electronic|electr[oó]nica|electronica|edm|house|techno|trance|dubstep|drum\s*&?\s*bass|dnb|electro|электроника|dance)$/i, 'Electronic'],
    [/^(jazz|джаз|smooth jazz|nu[\s\-]?jazz|bossa nova|bebop)$/i, 'Jazz'],
    [/^(classical|cl[aá]sica|clasica|классика|orchestral|symphony|baroque|opera|chamber)$/i, 'Classical'],
    [/^(metal|метал|heavy metal|death metal|black metal|thrash|metalcore|nu[\s\-]?metal)$/i, 'Metal'],
    [/^(r\s*&?\s*b|rnb|r&b\/soul|soul|neo[\s\-]?soul|funk|арэнби)$/i, 'R&B / Soul'],
    [/^(soundtrack|ost|score|bso|film score|game|anime|саундтрек)$/i, 'Soundtrack'],
    [/^(folk|acoustic|singer[\s\-]?songwriter|фолк|акустика|indie folk)$/i, 'Folk & Acoustic'],
    [/^(blues|блюз)$/i, 'Blues'],
    [/^(country|кантри)$/i, 'Country'],
    [/^(ambient|downtempo|lo[\s\-]?fi|lofi|chillout|new age|эмбиент)$/i, 'Ambient'],
    [/^(reggae|dub|ska|регги)$/i, 'Reggae'],
    [/^(punk|post[\s\-]?punk|pop[\s\-]?punk|панк)$/i, 'Punk'],
  ];

  function normalizeGenre(raw) {
    const clean = String(raw || '').trim();
    if (!clean) return 'Sin género';
    for (const [rx, label] of GENRE_ALIASES) {
      if (rx.test(clean)) return label;
    }
    return clean.charAt(0).toUpperCase() + clean.slice(1);
  }

  // ── 3. AutoEQ Source Badge Detector ──
  function detectAutoEqSource(sourceStr, nameStr) {
    const s = `${sourceStr || ''} ${nameStr || ''}`.toLowerCase();
    if (s.includes('oratory')) return { label: 'ORATORY1990', cls: 'gold' };
    if (s.includes('crinacle') || s.includes('hangout')) return { label: 'CRINACLE', cls: 'hr' };
    if (s.includes('innerfidelity')) return { label: 'INNERFIDELITY', cls: 'sq' };
    if (s.includes('rtings')) return { label: 'RTINGS', cls: 'sq' };
    if (s.includes('squig')) return { label: 'SQUIGLINK', cls: 'green' };
    return { label: 'AUTOEQ', cls: '' };
  }

  // ── 4. Exportable KAIRO Hardware EQ Card PNG + QR ──
  function exportEqCardPng(eq, deviceName) {
    if (!eq) return;
    const W = 960, H = 540;
    const cv = document.createElement('canvas');
    cv.width = W; cv.height = H;
    const ctx = cv.getContext('2d');

    // Matte chassis bg
    ctx.fillStyle = '#0d0e11';
    ctx.fillRect(0, 0, W, H);
    ctx.strokeStyle = '#262930';
    ctx.lineWidth = 2;
    ctx.strokeRect(18, 18, W - 36, H - 36);

    // Top orange hardware bar
    ctx.fillStyle = '#f26b3a';
    ctx.fillRect(18, 18, W - 36, 4);

    // Header text
    ctx.fillStyle = '#f1efea';
    ctx.font = 'bold 26px "IBM Plex Sans", system-ui, sans-serif';
    ctx.fillText(eq.presetName || 'Custom 64-bit PEQ', 44, 68);
    ctx.fillStyle = '#8e93a0';
    ctx.font = '600 13px Consolas, "JetBrains Mono", monospace';
    ctx.fillText(`KAIRO PLAYER · 64-BIT ZDF SVF · PREAMP ${(eq.preampDb || 0).toFixed(1)} dB · ${deviceName || 'REFERENCE'}`, 44, 92);

    // Curve panel
    const gx = 44, gy = 114, gw = 640, gh = 220;
    ctx.fillStyle = '#131417';
    ctx.fillRect(gx, gy, gw, gh);
    ctx.strokeStyle = '#262930';
    ctx.lineWidth = 1;
    ctx.strokeRect(gx, gy, gw, gh);

    const dbY = (db) => gy + gh * (1 - Math.max(0, Math.min(1, (db + 16) / 32)));
    const fX = (f) => gx + (Math.log(Math.max(20, Math.min(20000, f)) / 20) / Math.log(1000)) * gw;
    [-12, -6, 0, 6, 12].forEach((db) => {
      const y = dbY(db);
      ctx.strokeStyle = db === 0 ? '#363a45' : '#1d2026';
      ctx.beginPath(); ctx.moveTo(gx, y); ctx.lineTo(gx + gw, y); ctx.stroke();
    });
    [50, 100, 250, 500, 1000, 2000, 5000, 10000].forEach((hz) => {
      const x = fX(hz);
      ctx.strokeStyle = '#1d2026';
      ctx.beginPath(); ctx.moveTo(x, gy); ctx.lineTo(x, gy + gh); ctx.stroke();
    });

    const magAt = (b, f, fs = 48000) => {
      if (!b || b.enabled === false) return 0;
      const t = b.type ?? 0, fc = Math.max(20, Math.min(20000, +b.freqHz || 1000)), q = Math.max(0.1, Math.min(18, +b.q || 1.414)), g = +b.gainDb || 0;
      if (t <= 2 && Math.abs(g) < 0.01) return 0;
      const w0 = (2 * Math.PI * fc) / fs, cw = Math.cos(w0), sw = Math.sin(w0), A = Math.pow(10, g / 40), alpha = sw / (2 * q);
      let b0 = 1, b1 = 0, b2 = 0, a0 = 1, a1 = 0, a2 = 0;
      if (t === 0) { b0 = 1 + alpha * A; b1 = -2 * cw; b2 = 1 - alpha * A; a0 = 1 + alpha / A; a1 = -2 * cw; a2 = 1 - alpha / A; }
      else if (t === 1) { const sq = 2 * Math.sqrt(A) * alpha; b0 = A * ((A + 1) - (A - 1) * cw + sq); b1 = 2 * A * ((A - 1) - (A + 1) * cw); b2 = A * ((A + 1) - (A - 1) * cw - sq); a0 = (A + 1) + (A - 1) * cw + sq; a1 = -2 * ((A - 1) + (A + 1) * cw); a2 = (A + 1) + (A - 1) * cw - sq; }
      else if (t === 2) { const sq = 2 * Math.sqrt(A) * alpha; b0 = A * ((A + 1) + (A - 1) * cw + sq); b1 = -2 * A * ((A - 1) + (A + 1) * cw); b2 = A * ((A + 1) + (A - 1) * cw - sq); a0 = (A + 1) - (A - 1) * cw + sq; a1 = 2 * ((A - 1) - (A + 1) * cw); a2 = (A + 1) - (A - 1) * cw - sq; }
      else if (t === 3) { b0 = (1 - cw) / 2; b1 = 1 - cw; b2 = (1 - cw) / 2; a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha; }
      else { b0 = (1 + cw) / 2; b1 = -(1 + cw); b2 = (1 + cw) / 2; a0 = 1 + alpha; a1 = -2 * cw; a2 = 1 - alpha; }
      const w = (2 * Math.PI * f) / fs, c1 = Math.cos(w), s1 = Math.sin(w), c2 = Math.cos(2 * w), s2 = Math.sin(2 * w);
      const nr = b0 + b1 * c1 + b2 * c2, ni = -(b1 * s1 + b2 * s2), dr = a0 + a1 * c1 + a2 * c2, di = -(a1 * s1 + a2 * s2);
      return 20 * Math.log10(Math.max(1e-6, Math.sqrt((nr * nr + ni * ni) / Math.max(1e-24, dr * dr + di * di))));
    };
    const bands = eq.bands || [];
    ctx.beginPath();
    for (let i = 0; i <= 180; i++) {
      const f = 20 * Math.pow(1000, i / 180);
      const db = bands.reduce((acc, b) => acc + magAt(b, f), 0);
      const x = gx + (i / 180) * gw, y = dbY(db);
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.strokeStyle = '#f26b3a'; ctx.lineWidth = 3; ctx.stroke();
    ctx.lineTo(gx + gw, dbY(0)); ctx.lineTo(gx, dbY(0)); ctx.closePath();
    ctx.fillStyle = 'rgba(242,107,58,0.16)'; ctx.fill();

    // QR box on the right
    const activeShort = bands
      .filter((b) => b.enabled !== false && Math.abs(b.gainDb || 0) >= 0.05)
      .slice(0, 8)
      .map((b) => `${['P', 'L', 'H', 'LP', 'HP'][b.type ?? 0]}${Math.round(b.freqHz)}:${(+b.gainDb).toFixed(1)}:${(+b.q).toFixed(1)}`)
      .join(';');
    const qrPayload = `KAIROEQ|${(eq.presetName || 'Custom').slice(0, 18)}|${(+eq.preampDb || 0).toFixed(1)}|${activeShort}`;
    const qCv = document.createElement('canvas');
    qCv.width = 200; qCv.height = 200;
    drawQrToCanvas(qCv, qrPayload, '#0d0e11', '#f1efea');
    ctx.drawImage(qCv, 712, 114, 204, 204);
    ctx.fillStyle = '#8e93a0';
    ctx.font = '600 11px Consolas, monospace';
    ctx.fillText('SCAN QR · PEQ PROFILE', 736, 336);

    // Band table
    const typeNames = ['PK', 'LSC', 'HSC', 'LP', 'HP'];
    ctx.fillStyle = '#131417';
    ctx.fillRect(44, 358, W - 88, 134);
    ctx.strokeStyle = '#262930';
    ctx.strokeRect(44, 358, W - 88, 134);
    bands.slice(0, 10).forEach((b, i) => {
      const col = i % 5, row = Math.floor(i / 5);
      const bx = 64 + col * 172, by = 392 + row * 56;
      ctx.fillStyle = b.enabled === false ? '#656973' : '#f26b3a';
      ctx.font = 'bold 12px Consolas, monospace';
      ctx.fillText(`B${i + 1} ${typeNames[b.type ?? 0]}`, bx, by);
      ctx.fillStyle = '#f1efea';
      ctx.font = '600 13px Consolas, monospace';
      const fStr = b.freqHz >= 1000 ? `${(b.freqHz / 1000).toFixed(b.freqHz % 1000 ? 1 : 0)} kHz` : `${Math.round(b.freqHz)} Hz`;
      ctx.fillText(`${fStr}`, bx, by + 18);
      ctx.fillStyle = '#b0b4bf';
      ctx.font = '12px Consolas, monospace';
      ctx.fillText(`${b.gainDb >= 0 ? '+' : ''}${(+b.gainDb).toFixed(1)} dB · Q ${(+b.q).toFixed(2)}`, bx, by + 35);
    });

    ctx.fillStyle = '#656973';
    ctx.font = '11px Consolas, monospace';
    ctx.fillText('KAIRO PLAYER · TACTILE NEO-HARDWARE V2 · EQUALIZER APO COMPATIBLE', 44, 512);

    const safe = (eq.presetName || 'Custom').replace(/[^a-zA-Z0-9_-]+/g, '_');
    const a = document.createElement('a');
    a.download = `KAIRO_EQ_Card_${safe}.png`;
    a.href = cv.toDataURL('image/png');
    a.click();
  }

  // ── 5. True VU Meter (IEC 60268-17, 300ms damped ballistics) + Phase Bar ──
  const VuController = {
    open: false,
    refDb: -18, // -18 EBU R68 or -20 SMPTE RP155
    vuL: -24, vuR: -24,
    velL: 0, velR: 0,
    phase: 1,
    meters: { rmsL: 0, rmsR: 0, peakL: 0, peakR: 0, phase: 1 },
    raf: 0,
    lastTs: 0,
    el: null,
    updateMeters(m) {
      if (!m) return;
      this.meters.rmsL = +m.rmsL || 0;
      this.meters.rmsR = +m.rmsR || 0;
      this.meters.peakL = +m.peakL || 0;
      this.meters.peakR = +m.peakR || 0;
      this.meters.phase = Number.isFinite(+m.phase) ? +m.phase : 1;
    },
    ensureDom() {
      if (this.el) return this.el;
      const d = document.createElement('div');
      d.id = 'kairo-vu-panel';
      d.className = 'kairo-vu-panel hidden';
      d.innerHTML = `
        <div class="vu-hdr">
          <span>TRUE VU · IEC 60268-17 (300 ms)</span>
          <div style="display:flex;gap:6px;align-items:center;">
            <button class="pill-btn" id="vu-ref-btn" style="padding:2px 8px;font-size:10px;">-18 dBFS</button>
            <button class="pill-btn" id="vu-close-btn" style="padding:2px 8px;font-size:10px;">×</button>
          </div>
        </div>
        <canvas id="vu-canvas" width="520" height="156"></canvas>`;
      document.body.appendChild(d);
      d.querySelector('#vu-ref-btn').onclick = () => {
        this.refDb = this.refDb === -18 ? -20 : -18;
        d.querySelector('#vu-ref-btn').textContent = `${this.refDb} dBFS`;
      };
      d.querySelector('#vu-close-btn').onclick = () => this.toggle(false);
      this.el = d;
      return d;
    },
    toggle(force) {
      const next = typeof force === 'boolean' ? force : !this.open;
      this.open = next;
      const d = this.ensureDom();
      d.classList.toggle('hidden', !next);
      if (next && !this.raf) {
        this.lastTs = performance.now();
        const step = (ts) => {
          if (!this.open) { this.raf = 0; return; }
          const dt = Math.min(0.05, Math.max(0.004, (ts - this.lastTs) / 1000));
          this.lastTs = ts;
          this.tickPhysics(dt);
          this.draw();
          this.raf = requestAnimationFrame(step);
        };
        this.raf = requestAnimationFrame(step);
      }
      return next;
    },
    tickPhysics(dt) {
      const toVu = (rms) => {
        const db = rms > 1e-5 ? 20 * Math.log10(rms) : -60;
        return Math.max(-24, Math.min(4.5, db - this.refDb));
      };
      const tL = toVu(this.meters.rmsL);
      const tR = toVu(this.meters.rmsR);
      // 2nd-order critically/slightly underdamped spring: ~300ms rise, ~1.2% overshoot
      const omega = 13.5, zeta = 0.82;
      const accL = omega * omega * (tL - this.vuL) - 2 * zeta * omega * this.velL;
      const accR = omega * omega * (tR - this.vuR) - 2 * zeta * omega * this.velR;
      this.velL += accL * dt; this.vuL += this.velL * dt;
      this.velR += accR * dt; this.vuR += this.velR * dt;
      this.phase += (this.meters.phase - this.phase) * Math.min(1, dt * 8);
    },
    draw() {
      const cv = this.el?.querySelector('#vu-canvas');
      if (!cv) return;
      const ctx = cv.getContext('2d');
      const W = cv.width, H = cv.height;
      ctx.fillStyle = '#0d0e11';
      ctx.fillRect(0, 0, W, H);

      const drawDial = (cx, label, val) => {
        const cy = 122, rad = 88;
        // Warm vintage open-window scale plate
        ctx.save();
        ctx.fillStyle = '#eae2c8';
        ctx.beginPath();
        ctx.arc(cx, cy, rad + 6, Math.PI * 1.16, Math.PI * 1.84);
        ctx.lineTo(cx, cy);
        ctx.closePath();
        ctx.fill();
        ctx.strokeStyle = '#363a45';
        ctx.lineWidth = 2;
        ctx.stroke();

        const vuToAng = (v) => {
          const norm = Math.max(0, Math.min(1, (v + 20) / 23)); // -20..+3 VU
          return Math.PI * (1.20 + norm * 0.60);
        };
        // Red overload arc (0..+3)
        ctx.strokeStyle = '#c92a2a';
        ctx.lineWidth = 5;
        ctx.beginPath();
        ctx.arc(cx, cy, rad - 8, vuToAng(0), vuToAng(3));
        ctx.stroke();

        // Scale ticks
        [-20, -10, -7, -5, -3, 0, 1, 2, 3].forEach((t) => {
          const a = vuToAng(t);
          const x1 = cx + Math.cos(a) * (rad - 18), y1 = cy + Math.sin(a) * (rad - 18);
          const x2 = cx + Math.cos(a) * (rad - 4), y2 = cy + Math.sin(a) * (rad - 4);
          ctx.strokeStyle = t >= 0 ? '#c92a2a' : '#1d1e22';
          ctx.lineWidth = (t === 0 || t === -20 || t === 3) ? 2 : 1.2;
          ctx.beginPath(); ctx.moveTo(x1, y1); ctx.lineTo(x2, y2); ctx.stroke();
          if ([-20, -10, -3, 0, 3].includes(t)) {
            ctx.fillStyle = t >= 0 ? '#c92a2a' : '#1d1e22';
            ctx.font = 'bold 10px Consolas, monospace';
            const tx = cx + Math.cos(a) * (rad - 30) - (t <= -10 ? 9 : 4);
            const ty = cy + Math.sin(a) * (rad - 30) + 4;
            ctx.fillText(t > 0 ? `+${t}` : `${t}`, tx, ty);
          }
        });
        ctx.fillStyle = '#3c3e45';
        ctx.font = 'bold 11px Consolas, monospace';
        ctx.fillText(`VU ${label}`, cx - 15, cy - 26);

        // Needle
        const na = vuToAng(val);
        ctx.strokeStyle = val > 0 ? '#c92a2a' : '#111216';
        ctx.lineWidth = 2.2;
        ctx.beginPath();
        ctx.moveTo(cx, cy);
        ctx.lineTo(cx + Math.cos(na) * (rad - 6), cy + Math.sin(na) * (rad - 6));
        ctx.stroke();
        ctx.fillStyle = '#191b1f';
        ctx.beginPath(); ctx.arc(cx, cy, 7, 0, Math.PI * 2); ctx.fill();
        ctx.restore();
      };
      drawDial(136, 'L', this.vuL);
      drawDial(384, 'R', this.vuR);

      // Stereo Phase Correlation bar
      const bx = 46, by = 136, bw = W - 92, bh = 8;
      ctx.fillStyle = '#191b1f';
      ctx.fillRect(bx, by, bw, bh);
      const mid = bx + bw / 2;
      const pVal = Math.max(-1, Math.min(1, this.phase));
      const pColor = pVal >= 0.2 ? '#38c976' : (pVal >= -0.2 ? '#e5b546' : '#c92a2a');
      ctx.fillStyle = pColor;
      const pw = Math.abs(pVal) * (bw / 2);
      ctx.fillRect(pVal >= 0 ? mid : mid - pw, by, pw, bh);
      ctx.fillStyle = '#f1efea';
      ctx.fillRect(mid - 1, by - 2, 2, bh + 4);
      ctx.fillStyle = '#8e93a0';
      ctx.font = '10px Consolas, monospace';
      ctx.fillText('-1', bx - 16, by + 8);
      ctx.fillText(`PHASE ${pVal >= 0 ? '+' : ''}${pVal.toFixed(2)}`, mid - 34, by - 4);
      ctx.fillText('+1', bx + bw + 4, by + 8);
    },
  };

  // ── 6. Local Listening Archive (100% local, zero telemetry) ──
  const ARCH_KEY = 'kairo_listening_archive_v1';
  const Archive = {
    data: null,
    load() {
      if (this.data) return this.data;
      try {
        this.data = JSON.parse(localStorage.getItem(ARCH_KEY) || 'null');
      } catch (_) {}
      if (!this.data || typeof this.data !== 'object') {
        this.data = { bitPerfectSec: 0, dspSec: 0, formats: { DSD: 0, HIRES: 0, SQ: 0, STD: 0, RADIO: 0 }, albums: {}, completed: 0, lastTrackId: '' };
      }
      return this.data;
    },
    save() {
      try { localStorage.setItem(ARCH_KEY, JSON.stringify(this.data)); } catch (_) {}
    },
    tick(eff) {
      if (!eff || !eff.isPlaying) return;
      const d = this.load();
      if (eff.isLiveRadio) d.formats.RADIO = (d.formats.RADIO || 0) + 1;
      else if (eff.isDsd) d.formats.DSD = (d.formats.DSD || 0) + 1;
      else if ((eff.sourceRateHz || 0) >= 88200 || (eff.sourceBits || 0) >= 24) d.formats.HIRES = (d.formats.HIRES || 0) + 1;
      else if ((eff.qualityLabel || '').toUpperCase().includes('FLAC') || (eff.qualityLabel || '').toUpperCase().includes('WAV')) d.formats.SQ = (d.formats.SQ || 0) + 1;
      else d.formats.STD = (d.formats.STD || 0) + 1;
      if (eff.isBitPerfect) d.bitPerfectSec = (d.bitPerfectSec || 0) + 1;
      else d.dspSec = (d.dspSec || 0) + 1;
      if (eff.album && !eff.isLiveRadio) {
        const k = String(eff.album).slice(0, 64);
        d.albums[k] = (d.albums[k] || 0) + 1;
      }
      const total = (d.bitPerfectSec || 0) + (d.dspSec || 0);
      if (total % 10 === 0) this.save();
    },
    fmtTime(sec) {
      const s = Math.max(0, Math.floor(sec || 0));
      const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60);
      return h > 0 ? `${h}h ${m}m` : `${m}m ${s % 60}s`;
    },
    openModal() {
      const d = this.load();
      const total = Math.max(1, (d.bitPerfectSec || 0) + (d.dspSec || 0));
      const bpPct = Math.round(((d.bitPerfectSec || 0) / total) * 100);
      const topAlbums = Object.entries(d.albums || {}).sort((a, b) => b[1] - a[1]).slice(0, 6);
      const card = document.getElementById('modal-card');
      const backdrop = document.getElementById('modal-backdrop');
      if (!card || !backdrop) return;
      backdrop.classList.remove('hidden');
      card.innerHTML = `
        <div class="row-between" style="margin-bottom:14px;">
          <h3>Diario de Escucha Hi-Fi (Local)</h3>
          <div style="display:flex;gap:6px;">
            <button class="pill-btn primary" id="arch-export-btn">Exportar Ficha Obi</button>
            <button class="pill-btn" onclick="document.getElementById('modal-backdrop').classList.add('hidden')">Cerrar</button>
          </div>
        </div>
        <div class="home-stats-grid" style="margin-bottom:14px;">
          <div class="home-stat-box"><div class="home-stat-k">Bit-Perfect</div><div class="home-stat-v" style="color:var(--green)">${this.fmtTime(d.bitPerfectSec)}</div></div>
          <div class="home-stat-box"><div class="home-stat-k">DSP / Shared</div><div class="home-stat-v" style="color:var(--blue)">${this.fmtTime(d.dspSec)}</div></div>
          <div class="home-stat-box"><div class="home-stat-k">Pureza</div><div class="home-stat-v" style="color:var(--crimson)">${bpPct}%</div></div>
          <div class="home-stat-box"><div class="home-stat-k">DSD / Hi-Res</div><div class="home-stat-v" style="color:var(--gold)">${this.fmtTime((d.formats.DSD || 0) + (d.formats.HIRES || 0))}</div></div>
        </div>
        <div style="font-size:11px;font-family:var(--font-mono);color:var(--text-muted);margin-bottom:6px;">DISTRIBUCIÓN POR FORMATO</div>
        <div style="display:grid;grid-template-columns:repeat(5,1fr);gap:6px;margin-bottom:14px;">
          ${['DSD', 'HIRES', 'SQ', 'STD', 'RADIO'].map((k) => `
            <div class="panel-card" style="margin:0;padding:8px;text-align:center;">
              <div style="font-size:10px;font-family:var(--font-mono);color:var(--text-muted)">${k}</div>
              <div style="font-size:13px;font-weight:700;font-family:var(--font-mono)">${this.fmtTime(d.formats[k] || 0)}</div>
            </div>`).join('')}
        </div>
        ${topAlbums.length ? `
          <div style="font-size:11px;font-family:var(--font-mono);color:var(--text-muted);margin-bottom:6px;">ÁLBUMES MÁS ESCUCHADOS</div>
          <div style="display:flex;flex-direction:column;gap:5px;">
            ${topAlbums.map(([alb, s]) => `<div class="row-between" style="padding:6px 10px;background:var(--surface-2);border:1px solid var(--border);border-radius:4px;"><span style="font-size:12.5px;">${alb.replace(/[&<>]/g, '')}</span><span style="font-family:var(--font-mono);font-size:11px;color:var(--text-2);">${this.fmtTime(s)}</span></div>`).join('')}
          </div>` : '<div style="font-size:12px;color:var(--text-muted)">Reproduce música para empezar tu archivo de escucha local.</div>'}`;
      card.querySelector('#arch-export-btn').onclick = () => this.exportCard();
    },
    exportCard() {
      const d = this.load();
      const cv = document.createElement('canvas');
      cv.width = 720; cv.height = 400;
      const ctx = cv.getContext('2d');
      ctx.fillStyle = '#0d0e11'; ctx.fillRect(0, 0, 720, 400);
      ctx.fillStyle = '#e6d8b8'; ctx.fillRect(24, 24, 58, 352);
      ctx.fillStyle = '#1d1711'; ctx.fillRect(24, 24, 58, 38);
      ctx.fillStyle = '#e6cb8e'; ctx.font = 'bold 11px Consolas, monospace'; ctx.fillText('KAIRO', 34, 47);
      ctx.fillStyle = '#1d1711'; ctx.font = 'bold 15px sans-serif';
      ['聴', '取', '記', '録'].forEach((ch, i) => ctx.fillText(ch, 45, 110 + i * 30));
      ctx.fillStyle = '#9b261d'; ctx.strokeStyle = '#9b261d'; ctx.lineWidth = 2; ctx.strokeRect(39, 315, 28, 28); ctx.font = 'bold 12px serif'; ctx.fillText('音', 47, 334);
      ctx.fillStyle = '#f1efea'; ctx.font = 'bold 28px sans-serif'; ctx.fillText('Listening Archive', 112, 76);
      ctx.fillStyle = '#8e93a0'; ctx.font = '13px Consolas, monospace';
      ctx.fillText(`BIT-PERFECT: ${this.fmtTime(d.bitPerfectSec)}   DSP: ${this.fmtTime(d.dspSec)}`, 112, 116);
      ctx.fillText(`DSD: ${this.fmtTime(d.formats.DSD)}  HI-RES: ${this.fmtTime(d.formats.HIRES)}  SQ: ${this.fmtTime(d.formats.SQ)}`, 112, 146);
      ctx.fillStyle = '#f26b3a'; ctx.fillText('TOP ALBUMS', 112, 198);
      ctx.fillStyle = '#b0b4bf'; ctx.font = '14px sans-serif';
      Object.entries(d.albums || {}).sort((a, b) => b[1] - a[1]).slice(0, 5).forEach(([a, s], i) => {
        ctx.fillText(`${i + 1}. ${a.slice(0, 38)} — ${this.fmtTime(s)}`, 112, 228 + i * 28);
      });
      const link = document.createElement('a');
      link.download = 'KAIRO_Listening_Archive.png';
      link.href = cv.toDataURL('image/png');
      link.click();
    },
  };

  // ── 7. Gatefold / Interactive Obi + PDF Booklet & DR Telemetry Drawer ──
  async function openGatefoldModal(track) {
    if (!track || !track.id) return;
    const card = document.getElementById('modal-card');
    const backdrop = document.getElementById('modal-backdrop');
    if (!card || !backdrop) return;
    backdrop.classList.remove('hidden');
    card.innerHTML = `<div class="row-between"><h3>Gatefold &amp; Libreto Digital</h3><button class="pill-btn" onclick="document.getElementById('modal-backdrop').classList.add('hidden')">Cerrar</button></div><div style="padding:20px;color:var(--text-2);font-size:12.5px;">Analizando rango dinámico y buscando libreto / escaneos...</div>`;
    const [bRes, aRes] = await Promise.all([
      fetch(`/api/album/booklet?trackId=${encodeURIComponent(track.id)}`).then((r) => r.json()).catch(() => ({ files: [] })),
      fetch(`/api/track/analysis?id=${encodeURIComponent(track.id)}`).then((r) => r.json()).catch(() => ({ ok: false })),
    ]);
    const drVal = aRes && aRes.ok ? Math.round(aRes.dr) : 0;
    const drColor = drVal >= 12 ? '#38c976' : (drVal >= 8 ? '#e5b546' : '#c92a2a');
    const files = bRes?.files || [];
    const escHtml = (s) => String(s || '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
    card.innerHTML = `
      <div class="row-between" style="margin-bottom:12px;">
        <div>
          <h3 style="margin:0;">${escHtml(track.album || track.title || 'Edición')}</h3>
          <div style="font-size:12px;color:var(--text-2)">${escHtml(track.artist || '')}${track.sampleRateHz ? ` · ${(track.sampleRateHz / 1000).toFixed(track.sampleRateHz % 1000 ? 1 : 0)} kHz` : ''}${track.bitDepth ? ` / ${track.bitDepth}-bit` : ''}</div>
        </div>
        <div style="display:flex;gap:8px;align-items:center;">
          ${aRes && aRes.ok ? `<span style="padding:4px 10px;border-radius:3px;font-family:var(--font-mono);font-size:12px;font-weight:700;background:${drColor};color:#0d0e11;">DR${drVal}</span><span style="font-family:var(--font-mono);font-size:11px;color:var(--text-2);">TP ${Number(aRes.truePeakDb).toFixed(1)} dBTP</span>` : ''}
          <button class="pill-btn" onclick="document.getElementById('modal-backdrop').classList.add('hidden')">Cerrar</button>
        </div>
      </div>
      ${files.length ? `
        <div style="display:flex;gap:6px;flex-wrap:wrap;margin-bottom:12px;" id="gf-tabs">
          ${files.map((f, i) => `<button class="pill-btn ${i === 0 ? 'primary' : ''}" data-gf-i="${i}" style="font-size:11px;">${f.kind.toUpperCase()} · ${escHtml(f.name)}</button>`).join('')}
        </div>
        <div id="gf-viewer" style="min-height:280px;max-height:60vh;overflow:auto;background:var(--bg);border:1px solid var(--border);border-radius:4px;"></div>
      ` : `<div class="panel-card" style="color:var(--text-2);font-size:12.5px;">No se encontraron archivos <code>booklet.pdf</code>, escaneos (<code>.jpg/.png</code>) ni notas (<code>.txt/.log</code>) en la carpeta de este álbum.<div style="margin-top:8px;font-family:var(--font-mono);font-size:10.5px;color:var(--text-muted);">${escHtml(bRes?.folder || '')}</div></div>`}`;
    const showFile = async (f) => {
      const viewer = card.querySelector('#gf-viewer');
      if (!viewer) return;
      const url = `/api/album/booklet-file?trackId=${encodeURIComponent(track.id)}&rel=${encodeURIComponent(f.rel)}`;
      if (f.kind === 'pdf') {
        viewer.innerHTML = `<iframe src="${url}" style="width:100%;height:56vh;border:0;background:#191b1f;"></iframe>`;
      } else if (f.kind === 'image') {
        viewer.innerHTML = `<img src="${url}" alt="${escHtml(f.name)}" style="display:block;max-width:100%;margin:0 auto;padding:8px;" />`;
      } else {
        const txt = await fetch(url).then((r) => r.text()).catch(() => 'No se pudo leer el archivo.');
        viewer.innerHTML = `<pre style="padding:12px;font-family:var(--font-mono);font-size:11.5px;color:var(--text-2);white-space:pre-wrap;margin:0;">${escHtml(txt)}</pre>`;
      }
    };
    if (files.length) {
      showFile(files[0]);
      card.querySelectorAll('[data-gf-i]').forEach((btn) => {
        btn.onclick = () => {
          card.querySelectorAll('[data-gf-i]').forEach((b) => b.classList.remove('primary'));
          btn.classList.add('primary');
          showFile(files[Number(btn.dataset.gfI)]);
        };
      });
    }
  }

  // ── 8. Collector Deck Screensaver (Vinyl / SACD / Braun Radio Dial) ──
  let collectorEl = null;
  let collectorOpen = false;
  function updateCollectorDeck(eff) {
    if (!collectorEl || !collectorOpen) return;
    const isRadio = !!eff?.isLiveRadio;
    const isDsd = !!eff?.isDsd || !!eff?.isNativeDsd || !!eff?.isDop;
    collectorEl.dataset.mode = isRadio ? 'radio' : (isDsd ? 'sacd' : 'vinyl');
    collectorEl.classList.toggle('playing', !!eff?.isPlaying);
    const tEl = collectorEl.querySelector('#cd-title');
    const aEl = collectorEl.querySelector('#cd-artist');
    const mEl = collectorEl.querySelector('#cd-mode-tag');
    if (tEl) tEl.textContent = eff?.title || 'KAIRO Player';
    if (aEl) aEl.textContent = eff?.artist || 'Bit-Perfect Ready';
    if (mEl) mEl.textContent = isRadio ? 'BRAUN TUNER · LIVE RADIO' : (isDsd ? 'SACD · DIRECT STREAM DIGITAL' : 'MASTER VINYL · PCM LOSSLESS');
  }
  function toggleCollectorDeck(eff, force) {
    const next = typeof force === 'boolean' ? force : !collectorOpen;
    collectorOpen = next;
    if (!collectorEl) {
      const d = document.createElement('div');
      d.id = 'collector-deck-overlay';
      d.className = 'collector-deck hidden';
      d.innerHTML = `
        <button class="pill-btn cd-close" id="cd-close-btn">Salir (Esc)</button>
        <div class="cd-stage">
          <div class="cd-disc-wrap">
            <div class="cd-disc">
              <div class="cd-grooves"></div>
              <div class="cd-label"><span>KAIRO</span></div>
            </div>
          </div>
          <div class="cd-radio-dial">
            <div class="cd-dial-ticks">FM · 88 · 92 · 96 · 100 · 104 · 108 MHz</div>
            <div class="cd-dial-needle"></div>
          </div>
          <div class="cd-meta">
            <div id="cd-mode-tag" class="cd-mode-tag">MASTER VINYL</div>
            <div id="cd-title" class="cd-title">KAIRO Player</div>
            <div id="cd-artist" class="cd-artist">—</div>
            <div class="cd-controls">
              <button class="pill-btn" id="cd-prev">⏮</button>
              <button class="pill-btn primary" id="cd-play">⏯</button>
              <button class="pill-btn" id="cd-next">⏭</button>
            </div>
          </div>
        </div>`;
      document.body.appendChild(d);
      d.querySelector('#cd-close-btn').onclick = () => toggleCollectorDeck(null, false);
      d.querySelector('#cd-prev').onclick = () => document.getElementById('btn-prev')?.click();
      d.querySelector('#cd-play').onclick = () => document.getElementById('btn-play')?.click();
      d.querySelector('#cd-next').onclick = () => document.getElementById('btn-next')?.click();
      collectorEl = d;
    }
    collectorEl.classList.toggle('hidden', !next);
    if (next && eff) updateCollectorDeck(eff);
    return next;
  }

  // Expose API
  window.KairoStudio = {
    drawQrToCanvas,
    normalizeGenre,
    detectAutoEqSource,
    exportEqCardPng,
    VuController,
    Archive,
    openGatefoldModal,
    toggleCollectorDeck,
    updateCollectorDeck,
    isCollectorOpen: () => collectorOpen,
  };
})();
