{
const $ = s => document.querySelector(s), main = $('#main');
const esc = s => String(s).replace(/[&<>"']/g, c => '&#' + c.charCodeAt(0) + ';');
const dia = (d = new Date()) => d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
const atras = n => { const d = new Date(); d.setHours(12); d.setDate(d.getDate() - n); return d; };
const pesos = n => '$' + Math.round(n).toLocaleString('es-CO');
const num = s => parseFloat(String(s).replace(/\./g, '').replace(',', '.')) || 0;
const LLAVE = 'mundo-al-dia';

// Estado: hechas {"dinero-0": fecha}, dias {fecha: {t: hora del cambio, h: [hábitos]}}, campos {id: texto}
let E = {hechas: {}, dias: {}, campos: {}}, nube = null, listo = false;
const limpio = o => ({hechas: {...(o && o.hechas)}, dias: {...(o && o.dias)}, campos: {...(o && o.campos)}});
try { E = limpio(JSON.parse(localStorage.getItem(LLAVE))); } catch (e) {}
function unir(o) { // junta lo guardado en otro dispositivo sin perder nada
  E.hechas = {...E.hechas, ...o.hechas};
  for (const f in o.dias || {}) if (!E.dias[f] || o.dias[f].t > E.dias[f].t) E.dias[f] = o.dias[f];
}
let reloj, cola = Promise.resolve();
function guardar(subir = true) {
  try { localStorage.setItem(LLAVE, JSON.stringify(E)); } catch (e) {}
  if (!subir || !nube || !listo) return;
  clearTimeout(reloj);
  reloj = setTimeout(() => { cola = cola.then(() => nube.set(JSON.parse(JSON.stringify({hechas: E.hechas, dias: E.dias})))).catch(() => aviso('No se pudo guardar en tu cuenta. Tu avance sigue en este dispositivo.')); }, 600);
}
const aviso = t => $('#guardado').textContent = t;

const hechas = id => ISLAS.find(i => i.id === id).l.filter((_, k) => E.hechas[id + '-' + k]).length;
const total = () => ISLAS.reduce((s, i) => s + hechas(i.id), 0);
const TOTAL = ISLAS.reduce((s, i) => s + i.l.length, 0);
// La siguiente lección rota entre islas: primero las que van más atrasadas
function siguiente() {
  const i = ISLAS.filter(i => hechas(i.id) < i.l.length).sort((a, b) => hechas(a.id) - hechas(b.id))[0];
  return i && {i, k: i.l.findIndex((_, k) => !E.hechas[i.id + '-' + k])};
}
const habitos = f => (E.dias[f] && E.dias[f].h) || [];
function racha() { let n = 0, k = habitos(dia()).length ? 0 : 1; while (habitos(dia(atras(k))).length) { n++; k++; } return n; }
function marcar(h, si) {
  const f = dia(), s = new Set(habitos(f)); si ? s.add(h) : s.delete(h);
  E.dias[f] = {t: Date.now(), h: [...s]}; guardar();
}

// ---------- Mundo
function verMundo() {
  const s = siguiente(), n = total(), r = racha();
  main.innerHTML = `<div id="hoy"><div><h2>${n ? (s ? 'Tu siguiente parada' : 'Recorriste todo el mundo') : 'Ocho islas para vivir al día'}</h2>
  <p class="sua">${s ? `${n ? '' : 'Una lección corta, una pregunta y una acción al día. '}Hoy: <b>${s.i.l[s.k][0]}</b>.` : 'Ahora viene lo importante: repasar y practicar en la rutina.'} ${n ? `Llevas ${n} de ${TOTAL} lecciones${r ? ` y ${r} ${r === 1 ? 'día' : 'días'} de racha` : ''}.` : ''}</p></div>
  ${s ? '<button id="seguir">Empezar la lección</button>' : '<button id="seguir">Ir a la rutina</button>'}</div>
  <div id="mapa">${ISLAS.map(i => `<a class="isla${s && s.i === i ? ' sig' : ''}" href="#${i.id}">${dibujo(i.id, hechas(i.id))}<b>${i.n}</b><span>${hechas(i.id)} de ${i.l.length} faroles encendidos</span></a>`).join('')}</div>`;
  $('#seguir').onclick = () => { if (s) { abrir = s.k; location.hash = s.i.id; } else location.hash = 'rutina'; };
}

// ---------- Isla
let abrir = null;
const mezclar = a => { for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };
function verIsla(i) {
  const k0 = abrir ?? i.l.findIndex((_, k) => !E.hechas[i.id + '-' + k]); abrir = null;
  main.innerHTML = `<div class="portada"><div><a class="volver" href="#mundo">← Volver al mapa</a><h2>${i.n}</h2><p>${i.lema}</p></div><div id="dib">${dibujo(i.id, hechas(i.id))}</div></div>` +
  i.l.map((l, k) => `<details data-k="${k}" class="${E.hechas[i.id + '-' + k] ? 'ok' : ''}"${k === k0 ? ' open' : ''}><summary><i></i>${l[0]}</summary><div class="cuerpo">
   <div><p>${l[1]}</p><h3>Ejemplo</h3><p>${l[2]}</p></div>
   <div><div class="accion"><h3>Para hacer hoy</h3><p>${l[3]}</p></div><h3>${l[4]}</h3><div class="ops">${mezclar(l[5].map((o, j) => `<button data-j="${j}">${o}</button>`)).join('')}</div><p class="porque" aria-live="polite"></p></div></div></details>`).join('');
  main.querySelectorAll('.ops button').forEach(b => b.onclick = () => {
    const d = b.closest('details'), k = +d.dataset.k, l = i.l[k], por = d.querySelector('.porque');
    if (+b.dataset.j !== l[6]) { b.className = 'no'; b.disabled = true; por.textContent = 'Por ahí no es. Vuelve al ejemplo e intenta otra vez.'; return; }
    b.className = 'si'; d.querySelectorAll('.ops button').forEach(x => x.disabled = true);
    por.innerHTML = `<b>Eso es.</b> ${l[7]}`;
    const c = i.id + '-' + k; if (!E.hechas[c]) E.hechas[c] = dia();
    d.classList.add('ok'); $('#dib').innerHTML = dibujo(i.id, hechas(i.id));
    marcar('leccion', true);
    const sig = d.nextElementSibling, bt = document.createElement('button');
    bt.textContent = sig ? 'Siguiente lección' : 'Volver al mapa';
    bt.onclick = () => { if (!sig) return location.hash = 'mundo'; d.open = false; sig.open = true; sig.scrollIntoView({block: 'start'}); sig.querySelector('summary').focus({preventScroll: true}); };
    por.after(bt);
  });
}

// ---------- Radar
let pedir = null, busca = false, ultima = null, ocupado = null;
const fechaLarga = f => { const [a, m, d] = f.split('-'); return new Date(a, m - 1, d).toLocaleDateString('es-CO', {day: 'numeric', month: 'long', year: 'numeric'}); };
function verRadar() {
  const [a, m, d] = RADAR_FECHA.split('-'), viejo = Date.now() - new Date(a, m - 1, d) > 30 * 864e5;
  main.innerHTML = `<h2>Radar de Colombia</h2><p class="sua">Cifras revisadas el ${fechaLarga(RADAR_FECHA)}. ${viejo ? '<b>Ya pasó más de un mes: confirma cada dato en su fuente antes de usarlo.</b>' : 'La tasa de usura cambia cada mes y la inflación también.'}</p>
  <div class="papel cifras">${RADAR.map(r => `<div><h3>${r[0]}</h3><p class="cifra">${r[1]}</p><p>${r[2]}</p><a class="chico" href="${r[4]}" target="_blank" rel="noopener">${r[3]}</a></div>`).join('')}</div>
  <div class="dos"><section class="hondo"><h3>Ponte al día con un tema</h3><div id="ia" hidden><p class="sua" id="iatxt"></p>
  <div class="temas">${['Economía de Colombia', 'Inteligencia artificial', 'Salud y ciencia', 'Empleo y negocios', 'Estafas nuevas'].map(t => `<button>${t}</button>`).join('')}</div>
  <label for="duda">O pregunta algo que quieras entender</label><textarea id="duda" maxlength="500" placeholder="¿Por qué subió el dólar?"></textarea><button id="preg">Preguntar</button> <button id="parar" hidden>Detener</button>
  <div id="resp" aria-live="polite"></div><div id="citas" class="chico"></div></div>
  <p class="sua" id="sinia">Esta función usa Claude y solo aparece al abrir la app desde claude.ai con tu sesión iniciada. Mientras tanto, usa las fuentes oficiales.</p></section>
  <section class="hondo"><h3>Fuentes para consultar directamente</h3><ul class="fuentes">${FUENTES.map(f => `<li><a href="${f[2]}" target="_blank" rel="noopener">${f[0]}</a> <span class="sua">· ${f[1]}</span></li>`).join('')}</ul></section></div>`;
  $('#duda').value = E.campos.duda || '';
  $('#duda').oninput = e => { E.campos.duda = e.target.value; guardar(false); };
  main.querySelectorAll('.temas button').forEach(b => b.onclick = () => preguntar(`Dame las 4 novedades más importantes y recientes sobre: ${b.textContent}. Para cada una: qué pasó con su fecha, y por qué le importa a una persona común en Colombia.`));
  $('#preg').onclick = () => { const q = $('#duda').value.trim(); q ? preguntar(q) : $('#duda').focus(); };
  $('#parar').onclick = () => ocupado && ocupado.abort();
  pintarIA();
}
function pintarIA() {
  if (!$('#ia')) return;
  $('#ia').hidden = !pedir; $('#sinia').hidden = !!pedir;
  $('#iatxt').textContent = (busca ? 'Claude busca en internet y muestra sus fuentes.' : 'Claude responde con lo que sabe, sin buscar en internet: confirma lo reciente.') + ' Cada consulta usa el cupo de tu cuenta. No escribas datos privados.';
  main.querySelectorAll('.temas button,#preg').forEach(b => b.disabled = !!ocupado); $('#parar').hidden = !ocupado;
  if (!ultima) return;
  $('#resp').textContent = ultima.texto;
  $('#citas').replaceChildren(...(ultima.citas || []).filter(c => /^https?:\/\//.test(c.url)).map(c => { const a = document.createElement('a'); a.href = c.url; a.target = '_blank'; a.rel = 'noopener'; a.textContent = c.title || c.url; return a; }));
}
async function preguntar(q) {
  if (ocupado || !pedir) return;
  ocupado = new AbortController(); ultima = {texto: busca ? 'Buscando…' : 'Pensando…'}; pintarIA();
  try {
    const r = await pedir(`Hoy es ${dia()}. Responde en español de Colombia, claro y cercano, para alguien que apenas empieza en el tema. Texto plano, sin markdown ni asteriscos, máximo 260 palabras. Separa hechos de opiniones, di la fecha de cada dato y reconoce lo que no sepas o no puedas confirmar. No recomiendes comprar inversiones concretas. Termina con una línea que empiece por "Qué puedes hacer:".\n\nPregunta: ${q}`,
      {signal: ocupado.signal, ...(busca && {webSearch: true}), onText: ({text}) => { ultima = {texto: text}; if ($('#resp')) $('#resp').textContent = text; }});
    ultima = {texto: r.text + (r.truncated ? '\n\n(La respuesta quedó cortada.)' : ''), citas: r.sources};
  } catch (e) {
    if (e && e.code === 'not_granted') pedir = null;
    ultima = {texto: ocupado.signal.aborted ? 'Consulta detenida.' : e && e.code === 'rate_limited' ? 'Llegaste al límite de consultas por ahora. Intenta más tarde.' : 'No se pudo completar la consulta. Revisa tu conexión e intenta otra vez.'};
  }
  ocupado = null; pintarIA();
}

// ---------- Rutina
function verRutina() {
  const f = dia(), hoy = habitos(f), r = racha(), lun = (new Date().getDay() + 6) % 7;
  const cel = Array.from({length: 28}, (_, j) => { const k = 21 + lun - j; if (k < 0) return '<span style="visibility:hidden"></span>'; const d = atras(k), c = habitos(dia(d)).length; return `<span class="${c > 4 ? 'c3' : c > 2 ? 'c2' : c ? 'c1' : ''}${k ? '' : ' h'}" aria-label="${d.getDate()}: ${c} hábitos">${d.getDate()}</span>`; }).join('');
  main.innerHTML = `<h2>Tu rutina de hoy</h2><p class="sua">Seis cosas pequeñas. No tienen que ser todas: aparecer es lo que cuenta.</p>
  <div class="dos"><section class="papel">${HABITOS.map(([h, t]) => `<label class="marca"><input type="checkbox" id="h-${h}"${hoy.includes(h) ? ' checked' : ''}>${t}</label>`).join('')}</section>
  <section class="hondo"><h3 id="rtit"></h3><p class="sua">Últimas cuatro semanas, de lunes a domingo. Más amarillo, más hábitos.</p><div class="semanas">${cel}</div>
  <h3>Tu recorrido</h3><div class="progreso">${ISLAS.map(i => `<a href="#${i.id}"><span>${i.n}</span><span class="barra"><i style="width:${hechas(i.id) / i.l.length * 100}%"></i></span><span>${hechas(i.id)}/${i.l.length}</span></a>`).join('')}</div></section></div>`;
  $('#rtit').textContent = r ? `${r} ${r === 1 ? 'día' : 'días'} de racha` : 'Hoy puede ser el primer día';
  main.querySelectorAll('.marca input').forEach(c => c.onchange = () => { marcar(c.id.slice(2), c.checked); const id = c.id; verRutina(); $('#' + id).focus(); });
}

// ---------- Cuentas
const CAMPOS = {
  deuda: {t: 'Salir de una deuda', p: 'Cuánto tardas y cuánto te cuesta de verdad.', c: [['saldo', 'Saldo', '3.000.000'], ['tasa', 'Tasa efectiva anual %', '28,4'], ['cuota', 'Cuota al mes', '150.000'], ['extra', 'Abono extra al mes', '50.000']]},
  ahorro: {t: 'Ahorrar y ganarle a la inflación', p: 'Lo que tendrás y lo que eso compra a precios de hoy.', c: [['aporte', 'Ahorro al mes', '200.000'], ['anos', 'Años', '10'], ['rinde', 'Rinde al año %', '10'], ['infla', 'Inflación anual %', '6,6']]},
  colchon: {t: 'Tu colchón de emergencia', p: 'Una meta común es de tres a seis meses de gastos necesarios.', c: [['entra', 'Entra al mes', '2.222.000'], ['gasta', 'Gastos necesarios', '1.800.000'], ['tengo', 'Ya tengo', '0'], ['meses', 'Meses a cubrir', '3']]},
  horas: {t: '¿Cuántas horas de tu vida cuesta?', p: 'Antes de comprar, pásalo a horas de trabajo.', c: [['neto', 'Recibes al mes', '2.222.000'], ['sem', 'Horas por semana', '42'], ['precio', 'Precio de lo que quieres', '350.000']]}
};
function pagar(saldo, i, cuota) { let m = 0, int = 0; while (saldo > 0.5 && m < 1200) { const x = saldo * i; if (cuota <= x) return null; int += x; saldo += x - cuota; m++; } return m < 1200 ? {m, int} : null; }
const tiempo = m => { const a = Math.floor(m / 12), r = m % 12; return [a && `${a} ${a === 1 ? 'año' : 'años'}`, r && `${r} ${r === 1 ? 'mes' : 'meses'}`].filter(Boolean).join(' y ') || 'ya'; };
const barras = (a, b, ta, tb) => { const x = Math.max(a, b) || 1; return `<div class="cmp"><div style="width:${a / x * 100}%">${ta}</div><div style="width:${b / x * 100}%">${tb}</div></div>`; };
const CUENTAS = {
  deuda(v) {
    if (!(v.saldo > 0 && v.cuota + v.extra > 0)) return 'Escribe el saldo y la cuota.';
    const i = Math.pow(1 + v.tasa / 100, 1 / 12) - 1, a = pagar(v.saldo, i, v.cuota), b = pagar(v.saldo, i, v.cuota + v.extra);
    if (!b) return `<p class="cifra">Así no se acaba nunca</p><p>Solo de intereses son ${pesos(v.saldo * i)} al mes, y pagas ${pesos(v.cuota + v.extra)}. Hay que subir la cuota o negociar la tasa.</p>`;
    return `<p class="cifra">${tiempo(b.m)}</p><p>Pagas ${pesos(b.int)} en intereses. ${!v.extra ? '' : a ? `Con el abono extra te ahorras ${pesos(a.int - b.int)} y terminas ${tiempo(a.m - b.m) === 'ya' ? 'en el mismo mes' : tiempo(a.m - b.m) + ' antes'}.` : 'Sin el abono extra, la deuda no se acabaría nunca.'} No incluye seguros ni cuota de manejo.</p>` + (a && v.extra ? barras(a.int, b.int, 'Intereses sin extra ' + pesos(a.int), 'Con extra ' + pesos(b.int)) : '');
  },
  ahorro(v) {
    const n = Math.round(Math.min(v.anos, 60) * 12); if (!(v.aporte > 0 && n > 0)) return 'Escribe cuánto ahorras y por cuántos años.';
    const i = Math.pow(1 + v.rinde / 100, 1 / 12) - 1, f = i ? v.aporte * (Math.pow(1 + i, n) - 1) / i : v.aporte * n, real = f / Math.pow(1 + v.infla / 100, n / 12), g = (1 + v.rinde / 100) / (1 + v.infla / 100) - 1;
    return `<p class="cifra">${pesos(f)}</p><p>Pusiste ${pesos(v.aporte * n)} de tu bolsillo. Tu ganancia real es de ${(g * 100).toLocaleString('es-CO', {maximumFractionDigits: 1})} % al año, antes de impuestos y comisiones.</p>` + barras(f, real, 'Lo que verás ' + pesos(f), 'A precios de hoy ' + pesos(real));
  },
  colchon(v) {
    const meta = v.gasta * v.meses, falta = Math.max(0, meta - v.tengo), libre = v.entra - v.gasta;
    if (!(meta > 0)) return 'Escribe tus gastos necesarios y los meses a cubrir.';
    return `<p class="cifra">${pesos(meta)}</p><p>${!falta ? 'Ya lo tienes. Ahora puedes pensar en deudas caras e inversión.' : libre <= 0 ? `Te faltan ${pesos(falta)}, pero hoy no te queda margen al mes. Primero toca bajar un gasto o subir un ingreso.` : `Te faltan ${pesos(falta)}. Guardando la mitad de lo que te queda libre (${pesos(libre / 2)} al mes), llegas en ${tiempo(Math.ceil(falta / (libre / 2)))}.`}</p>`;
  },
  horas(v) {
    const h = v.neto / (v.sem * 52 / 12); if (!(h > 0 && isFinite(h))) return 'Escribe lo que recibes y tus horas.';
    return `<p class="cifra">${(v.precio / h).toLocaleString('es-CO', {maximumFractionDigits: 1})} horas</p><p>Tu hora vale cerca de ${pesos(h)}. ¿Vale esas horas de trabajo? Si la respuesta es sí, cómpralo tranquilo.</p>`;
  }
};
function verCuentas() {
  main.innerHTML = `<h2>Cuentas claras</h2><p class="sua">Los números que ves son de ejemplo: cámbialos por los tuyos. Se guardan solo en este dispositivo.</p><div class="dos" style="margin-top:0">${Object.entries(CAMPOS).map(([k, o]) => `<section class="papel" data-c="${k}"><h3>${o.t}</h3><p class="sua">${o.p}</p><div class="campos">${o.c.map(([id, t, d]) => `<label for="${id}">${t}<input id="${id}" inputmode="decimal" autocomplete="off" value="${esc(E.campos[id] ?? d)}"></label>`).join('')}</div><div class="sal" aria-live="polite"></div></section>`).join('')}
  <section class="papel ancha"><h3>¿Será estafa?</h3><p class="sua">Marca lo que esté pasando en ese mensaje, llamada o negocio.</p>${ALARMAS.map((a, k) => `<label class="marca"><input type="checkbox" id="al${k}">${a}</label>`).join('')}<div class="sal" id="ver" style="margin-top:16px" aria-live="polite"></div></section></div>`;
  main.querySelectorAll('[data-c]').forEach(s => {
    const calc = () => { const v = {}; s.querySelectorAll('input').forEach(i => v[i.id] = Math.max(0, num(i.value))); s.querySelector('.sal').innerHTML = CUENTAS[s.dataset.c](v); };
    s.querySelectorAll('input').forEach(i => i.oninput = () => {
      const partes = i.value.replace(/[^\d,]/g, '').split(','); const ent = partes[0].replace(/^0+(?=\d)/, '').slice(0, 13).replace(/\B(?=(\d{3})+$)/g, '.');
      const fin = i.value.length - i.selectionStart; i.value = ent + (partes.length > 1 ? ',' + partes[1].slice(0, 2) : ''); const p = Math.max(0, i.value.length - fin); i.setSelectionRange(p, p);
      E.campos[i.id] = i.value; guardar(false); calc();
    }); calc();
  });
  const ver = () => { const n = main.querySelectorAll('[id^=al]:checked').length; $('#ver').innerHTML = n === 0 ? '<p>Sin marcar nada todavía. Que no haya señales tampoco es garantía: verifica siempre por otro canal.</p>' : n === 1 ? '<p class="cifra">Frena y verifica</p><p>Una sola señal basta para parar. Busca tú mismo el número oficial y llama.</p>' : `<p class="cifra">Trátalo como estafa</p><p>Van ${n} señales. No pagues, no abras enlaces y no des datos. Si ya pagaste, llama a tu banco de inmediato y denuncia ante la Policía o la Fiscalía.</p>`; };
  main.querySelectorAll('[id^=al]').forEach(c => c.onchange = ver); ver();
}

// ---------- Navegación
const VISTAS = {mundo: verMundo, radar: verRadar, rutina: verRutina, cuentas: verCuentas};
let antes = null;
function ir() {
  const h = location.hash.slice(1), i = ISLAS.find(x => x.id === h), v = i ? h : VISTAS[h] ? h : 'mundo';
  document.querySelectorAll('nav a').forEach(a => a.getAttribute('href') === '#' + (i ? 'mundo' : v) ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current'));
  i ? verIsla(i) : VISTAS[v]();
  if (antes !== null && antes !== v) { scrollTo(0, 0); main.focus({preventScroll: true}); }
  antes = v;
}
addEventListener('hashchange', ir); ir();

// ---------- Claude: avance en la cuenta y consultas (si no está disponible, la app funciona igual)
if (window.claude && claude.use) {
  (async () => {
    const [db, user] = await Promise.all([claude.use('db'), claude.use('user')]);
    const id = user && await user.id(); if (!db || !id) return;
    nube = db.doc('data/users/' + id + '/progreso');
    nube.onSnapshot(s => {
      if (s.metadata && s.metadata.fromCache) return;
      const d = s.exists ? s.data() : {hechas: {}, dias: {}}, previo = JSON.stringify([E.hechas, E.dias]);
      unir(d); const primera = !listo; listo = true;
      const cambio = JSON.stringify([E.hechas, E.dias]) !== previo;
      if (primera && Object.keys(E.hechas).length + Object.keys(E.dias).length) guardar(); else if (cambio) guardar(false);
      if (cambio && ['mundo', 'rutina'].includes(antes)) ir();
      aviso('Tu avance se guarda en tu cuenta de Claude y es privado.');
    }, () => aviso('No se pudo conectar con tu cuenta. Tu avance sigue en este dispositivo.'));
  })().catch(() => {});
  (async () => { const s = await claude.use('sample'); if (!s) return; try { busca = !!(await s.limits()).webSearch; } catch (e) {} pedir = s; pintarIA(); })().catch(() => {});
}
}
