// Motor de ajedrez: reglas completas, notación y búsqueda. Sin dependencias.
// Casillas en formato 0x88: (fila << 4) | columna, con a1 = 0.
// Piezas: 1 peón, 2 caballo, 3 alfil, 4 torre, 5 dama, 6 rey. Las negras son negativas.
const Motor = (() => {
  const L = ' PNBRQK', INICIO = 'rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1';
  const N = [31, 33, 14, 18, -31, -33, -14, -18], D = [15, 17, -15, -17], O = [1, -1, 16, -16], K = [...D, ...O];
  const VALOR = [0, 100, 320, 330, 500, 900, 0];
  const nombre = s => 'abcdefgh'[s & 7] + ((s >> 4) + 1);
  const casilla = n => 'abcdefgh'.indexOf(n[0]) + (n[1] - 1) * 16;

  function leer(fen = INICIO) {
    const [p, t, c, e, h, n] = fen.split(' '), b = new Array(128).fill(0);
    p.split('/').forEach((fila, i) => { let x = 0; for (const ch of fila) if (ch > '0' && ch < '9') x += +ch; else b[(7 - i) * 16 + x++] = L.indexOf(ch.toUpperCase()) * (ch < 'a' ? 1 : -1); });
    let m = 0; [...'KQkq'].forEach((x, i) => { if ((c || '-').includes(x)) m |= 1 << i; });
    return { b, t: t === 'b' ? -1 : 1, c: m, e: e && e !== '-' ? casilla(e) : -1, h: +h || 0, n: +n || 1 };
  }
  function fen(p, corto) {
    const f = []; for (let r = 7; r >= 0; r--) { let s = '', v = 0; for (let x = 0; x < 8; x++) { const q = p.b[r * 16 + x]; if (!q) v++; else { if (v) s += v; v = 0; s += q > 0 ? L[q] : L[-q].toLowerCase(); } } f.push(s + (v || '')); }
    let c = ''; [...'KQkq'].forEach((x, i) => { if (p.c & 1 << i) c += x; });
    // En la clave corta (triple repetición) la captura al paso solo cuenta si de verdad se puede hacer.
    const e = p.e >= 0 && (!corto || legales(p).some(m => m.ep)) ? nombre(p.e) : '-';
    return f.join('/') + ' ' + (p.t > 0 ? 'w' : 'b') + ' ' + (c || '-') + ' ' + e + (corto ? '' : ` ${p.h} ${p.n}`);
  }
  const copia = p => ({ ...p, b: p.b.slice() });
  function atacada(b, s, por) {
    for (const d of [15, 17]) { const f = s - d * por; if (!(f & 0x88) && b[f] === por) return true; }
    for (const d of N) if (!(s + d & 0x88) && b[s + d] === 2 * por) return true;
    for (const d of K) {
      let f = s + d, recta = d === 1 || d === -1 || d === 16 || d === -16;
      if (!(f & 0x88) && b[f] === 6 * por) return true;
      while (!(f & 0x88)) { const q = b[f] * por; if (q) { if (q === 5 || q === (recta ? 4 : 3)) return true; } if (b[f]) break; f += d; }
    }
    return false;
  }
  const jaque = (p, t = p.t) => { const k = p.b.indexOf(6 * t); return k >= 0 && atacada(p.b, k, -t); };
  function generar(p, capturas) {
    const { b, t } = p, r = [], add = (f, a, x, m) => r.push({ f, t: a, p: b[f], x, ...m });
    for (let s = 0; s < 120; s++) {
      if (s & 0x88) { s += 7; continue; }
      const q = b[s] * t; if (q <= 0) continue;
      if (q === 1) {
        const u = s + 16 * t, fin = t > 0 ? 7 : 0, pon = (a, x, m) => { if (a >> 4 === fin) for (const pr of [5, 4, 3, 2]) add(s, a, x, { pr }); else add(s, a, x, m); };
        if (!(u & 0x88) && !b[u]) { if (!capturas || u >> 4 === fin) pon(u, 0); if (!capturas && s >> 4 === (t > 0 ? 1 : 6) && !b[u + 16 * t]) add(s, u + 16 * t, 0, { dos: 1 }); }
        for (const d of [15, 17]) { const a = s + d * t; if (a & 0x88) continue; if (b[a] * t < 0) pon(a, b[a]); else if (a === p.e && b[a - 16 * t] === -t) add(s, a, -t, { ep: 1 }); }
      } else {
        for (const d of q === 2 ? N : q === 3 ? D : q === 4 ? O : K) for (let a = s + d; !(a & 0x88); a += d) { const x = b[a]; if (x * t > 0) break; if (x || !capturas) add(s, a, x); if (x || q === 2 || q === 6) break; }
        if (q === 6 && !capturas && s === (t > 0 ? 4 : 116)) {
          const c = t > 0 ? p.c : p.c >> 2;
          if (c & 1 && b[s + 3] === 4 * t && !b[s + 1] && !b[s + 2] && !atacada(b, s, -t) && !atacada(b, s + 1, -t)) add(s, s + 2, 0, { en: 1 });
          if (c & 2 && b[s - 4] === 4 * t && !b[s - 1] && !b[s - 2] && !b[s - 3] && !atacada(b, s, -t) && !atacada(b, s - 1, -t)) add(s, s - 2, 0, { en: 2 });
        }
      }
    }
    return r;
  }
  const DER = { 0: 2, 7: 1, 4: 3, 112: 8, 119: 4, 116: 12 };
  function mover(p, m) {
    const { b, t } = p, u = [p.c, p.e, p.h]; b[m.t] = m.pr ? m.pr * t : m.p; b[m.f] = 0;
    if (m.ep) b[m.t - 16 * t] = 0;
    if (m.en) { const [a, c] = m.en === 1 ? [m.t + 1, m.t - 1] : [m.t - 2, m.t + 1]; b[c] = b[a]; b[a] = 0; }
    p.c &= ~((DER[m.f] || 0) | (DER[m.t] || 0)); p.e = m.dos ? m.f + 16 * t : -1; p.h = m.x || m.p === t ? 0 : p.h + 1; if (t < 0) p.n++; p.t = -t; return u;
  }
  function deshacer(p, m, u) {
    const t = p.t = -p.t, b = p.b; [p.c, p.e, p.h] = u; if (t < 0) p.n--; b[m.f] = m.p; b[m.t] = m.ep ? 0 : m.x;
    if (m.ep) b[m.t - 16 * t] = -t;
    if (m.en) { const [a, c] = m.en === 1 ? [m.t + 1, m.t - 1] : [m.t - 2, m.t + 1]; b[a] = b[c]; b[c] = 0; }
  }
  const legales = p => generar(p).filter(m => { const u = mover(p, m), ok = !jaque(p, -p.t); deshacer(p, m, u); return ok; });
  function san(p, m) {
    const q = Math.abs(m.p), a = nombre(m.t); let s;
    if (m.en) s = m.en === 1 ? 'O-O' : 'O-O-O';
    else if (q === 1) s = (m.x ? nombre(m.f)[0] + 'x' : '') + a + (m.pr ? '=' + L[m.pr] : '');
    else { const o = legales(p).filter(z => z.p === m.p && z.t === m.t && z.f !== m.f); let d = ''; if (o.length) d = o.every(z => (z.f & 7) !== (m.f & 7)) ? nombre(m.f)[0] : o.every(z => z.f >> 4 !== m.f >> 4) ? nombre(m.f)[1] : nombre(m.f); s = L[q] + d + (m.x ? 'x' : '') + a; }
    const u = mover(p, m); if (jaque(p)) s += legales(p).length ? '+' : '#'; deshacer(p, m, u); return s;
  }
  const buscar = (p, s) => { const z = s.replace(/[+#]/g, ''); return legales(p).find(m => san(p, m).replace(/[+#]/g, '') === z); };
  function estado(p, claves = []) {
    if (!legales(p).length) return jaque(p) ? 'mate' : 'ahogado';
    const r = p.b.filter(Boolean).map(Math.abs).filter(x => x < 6); if (!r.length || r.length === 1 && (r[0] === 2 || r[0] === 3)) return 'material';
    if (p.h >= 100) return '50'; const k = claves[claves.length - 1]; return claves.filter(x => x === k).length >= 3 ? 'repeticion' : '';
  }

  // Evaluación: material + colocación (tablas vistas desde las blancas, fila 8 arriba).
  const T = [0,
    '0 0 0 0 0 0 0 0 50 50 50 50 50 50 50 50 10 10 20 30 30 20 10 10 5 5 10 25 25 10 5 5 0 0 0 20 20 0 0 0 5 -5 -10 0 0 -10 -5 5 5 10 10 -20 -20 10 10 5 0 0 0 0 0 0 0 0',
    '-50 -40 -30 -30 -30 -30 -40 -50 -40 -20 0 0 0 0 -20 -40 -30 0 10 15 15 10 0 -30 -30 5 15 20 20 15 5 -30 -30 0 15 20 20 15 0 -30 -30 5 10 15 15 10 5 -30 -40 -20 0 5 5 0 -20 -40 -50 -40 -30 -30 -30 -30 -40 -50',
    '-20 -10 -10 -10 -10 -10 -10 -20 -10 0 0 0 0 0 0 -10 -10 0 5 10 10 5 0 -10 -10 5 5 10 10 5 5 -10 -10 0 10 10 10 10 0 -10 -10 10 10 10 10 10 10 -10 -10 5 0 0 0 0 5 -10 -20 -10 -10 -10 -10 -10 -10 -20',
    '0 0 0 0 0 0 0 0 5 10 10 10 10 10 10 5 -5 0 0 0 0 0 0 -5 -5 0 0 0 0 0 0 -5 -5 0 0 0 0 0 0 -5 -5 0 0 0 0 0 0 -5 -5 0 0 0 0 0 0 -5 0 0 0 5 5 0 0 0',
    '-20 -10 -10 -5 -5 -10 -10 -20 -10 0 0 0 0 0 0 -10 -10 0 5 5 5 5 0 -10 -5 0 5 5 5 5 0 -5 0 0 5 5 5 5 0 -5 -10 5 5 5 5 5 0 -10 -10 0 5 0 0 0 0 -10 -20 -10 -10 -5 -5 -10 -10 -20',
    '-30 -40 -40 -50 -50 -40 -40 -30 -30 -40 -40 -50 -50 -40 -40 -30 -30 -40 -40 -50 -50 -40 -40 -30 -30 -40 -40 -50 -50 -40 -40 -30 -20 -30 -30 -40 -40 -30 -30 -20 -10 -20 -20 -20 -20 -20 -20 -10 20 20 0 0 0 0 20 20 20 30 10 0 0 10 30 20'
  ].map(x => x && x.split(' ').map(Number));
  const centro = s => Math.max(Math.abs((s & 7) - 3.5), Math.abs((s >> 4) - 3.5));
  function evaluar(p) {
    let v = 0, mb = 0, mn = 0, kb = 0, kn = 0; const b = p.b;
    for (let s = 0; s < 120; s++) {
      if (s & 0x88) { s += 7; continue; } const q = b[s]; if (!q) continue; const f = s >> 4, x = s & 7;
      if (q === 6) { kb = s; continue; } if (q === -6) { kn = s; continue; }
      if (q > 0) { v += VALOR[q] + T[q][(7 - f) * 8 + x]; if (q > 1) mb += VALOR[q]; else if (f > 3) v += (f - 3) * 8; }
      else { v -= VALOR[-q] + T[-q][f * 8 + x]; if (q < -1) mn += VALOR[-q]; else if (f < 4) v -= (4 - f) * 8; }
    }
    if (mb + mn > 2600) v += T[6][(7 - (kb >> 4)) * 8 + (kb & 7)] - T[6][(kn >> 4) * 8 + (kn & 7)];
    else { v += (centro(kn) - centro(kb)) * 10; const d = Math.max(Math.abs((kb & 7) - (kn & 7)), Math.abs((kb >> 4) - (kn >> 4))); if (v > 300) v += centro(kn) * 14 - d * 8; if (v < -300) v -= centro(kb) * 14 - d * 8; }
    return v * p.t;
  }
  let limite = 0, nodos = 0;
  const orden = ms => ms.sort((a, b) => peso(b) - peso(a)), peso = m => (m.x ? 10 * VALOR[Math.abs(m.x)] - VALOR[Math.abs(m.p)] + 1000 : 0) + (m.pr ? VALOR[m.pr] * 9 : 0) + (m.en ? 50 : 0);
  function quieta(p, a, b) {
    if (!(++nodos & 1023) && Date.now() > limite) throw 'tiempo';
    const e = evaluar(p); if (e >= b) return e; if (e > a) a = e;
    for (const m of orden(generar(p, true))) { const u = mover(p, m); if (jaque(p, -p.t)) { deshacer(p, m, u); continue; } const v = -quieta(p, -b, -a); deshacer(p, m, u); if (v >= b) return v; if (v > a) a = v; }
    return a;
  }
  function negamax(p, d, a, b, ply) {
    if (!(++nodos & 1023) && Date.now() > limite) throw 'tiempo';
    const j = jaque(p); if (j) d++; if (d <= 0) return quieta(p, a, b); if (p.h >= 100) return 0;
    let hay = 0; for (const m of orden(generar(p))) { const u = mover(p, m); if (jaque(p, -p.t)) { deshacer(p, m, u); continue; } hay = 1; const v = -negamax(p, d - 1, -b, -a, ply + 1); deshacer(p, m, u); if (v >= b) return v; if (v > a) a = v; }
    return hay ? a : j ? ply - 30000 : 0;
  }
  // Devuelve [{m, v}] ordenado de mejor a peor. Con `exacto` puntúa todas las jugadas, no solo la mejor.
  function pensar(p0, { prof = 3, ms = 600, exacto = false } = {}) {
    let l = orden(legales(p0)).map(m => ({ m, v: 0 })), hecha = 0; const fin = Date.now() + ms;
    for (let d = 1; d <= prof; d++) {
      const p = copia(p0), r = []; let a = -99999; limite = d === 1 ? Infinity : fin;
      try { for (const { m } of l) { const u = mover(p, m), v = -negamax(p, d - 1, -99999, exacto ? 99999 : -a, 1); deshacer(p, m, u); r.push({ m, v }); if (v > a) a = v; } } catch (e) { if (e !== 'tiempo') throw e; break; }
      l = r.map((x, i) => ({ ...x, i })).sort((x, y) => y.v - x.v || x.i - y.i); hecha = d; if (a > 29000 || l.length === 1) break;
    }
    l.prof = hecha; return l;
  }
  const NIVELES = [{ prof: 1, ruido: 220, azar: .22 }, { prof: 2, ruido: 90, azar: .05 }, { prof: 3, ruido: 25, azar: 0 }, { prof: 7, ruido: 0, azar: 0 }];
  function jugar(p, nivel) {
    const n = NIVELES[nivel], ex = n.ruido > 0, l = pensar(p, { prof: n.prof, ms: ex ? 900 : 1100, exacto: ex });
    if (Math.random() < n.azar) return l[Math.random() * l.length | 0].m;
    return l.map(x => ({ m: x.m, v: x.v + Math.random() * n.ruido })).sort((a, b) => b.v - a.v)[0].m;
  }
  return { INICIO, leer, fen, copia, nombre, casilla, legales, mover, deshacer, san, buscar, estado, jaque, pensar, jugar, VALOR };
})();
