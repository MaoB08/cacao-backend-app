// Personas usando la app a la vez: abren Casa, miran el mapa, el historial y las ventas,
// y a veces registran una venta. Entre una acción y otra pasan de 1 a 3 segundos.
import http from 'k6/http';
import crypto from 'k6/crypto';
import encoding from 'k6/encoding';
import exec from 'k6/execution';
import { check, sleep } from 'k6';

const API = __ENV.API;
const USUARIOS = Number(__ENV.USUARIOS || 100);
const DURACION = __ENV.DURACION || '30s';

const PANTALLAS = [
  'casa', 'casa-visitas', 'mapa', 'avisos', 'historial', 'ventas', 'vender',
  'agro-casa', 'agro-fincas', 'agro-visitas', 'agro-detalle', 'entrar',
];

const thresholds = { http_req_failed: ['rate<0.01'], checks: ['rate>0.99'], http_req_duration: ['p(95)<500'] };
// Con un umbral por pantalla, k6 guarda sus tiempos por separado
for (const p of PANTALLAS) thresholds[`http_req_duration{name:${p}}`] = ['p(95)<60000'];

const rampa = (n) => ({
  executor: 'ramping-vus',
  startVUs: 0,
  stages: [{ duration: '10s', target: n }, { duration: DURACION, target: n }],
  gracefulRampDown: '2s',
  gracefulStop: '5s',
});

export const options = {
  scenarios: {
    productores: { ...rampa(Math.ceil(USUARIOS * 0.9)), exec: 'productor' },
    agronomos: { ...rampa(Math.ceil(USUARIOS * 0.1)), exec: 'agronomo' },
    entradas: { executor: 'constant-arrival-rate', rate: 1, duration: DURACION, preAllocatedVUs: 5, exec: 'entrar' },
  },
  thresholds,
  summaryTrendStats: ['med', 'p(95)', 'max'],
};

// La sesión se firma aquí con la clave del backend de carga, para no medir cientos de entradas
const b64 = (o) => encoding.b64encode(JSON.stringify(o), 'rawurl');
const sesion = (correo) => {
  const ahora = Math.floor(Date.now() / 1000);
  const cuerpo = `${b64({ alg: 'HS256' })}.${b64({ sub: correo, iat: ahora, exp: ahora + 3600 })}`;
  return `${cuerpo}.${crypto.hmac('sha256', __ENV.JWT_SECRET, cuerpo, 'base64rawurl')}`;
};

let cabeceras;
const con = (name) => ({ headers: cabeceras, tags: { name } });
const ver = (...respuestas) => respuestas.forEach((r) => check(r, { 'responde bien': (x) => x.status >= 200 && x.status < 300 }));
const pausa = () => sleep(1 + Math.random() * 2);
const uuid = () => 'xxxxxxxx-xxxx-4xxx-8xxx-xxxxxxxxxxxx'.replace(/x/g, () => Math.floor(Math.random() * 16).toString(16));
const iniciar = (tipo, total) => {
  if (!cabeceras) {
    const correo = `${tipo}${1 + (exec.vu.idInTest % total)}@carga.test`;
    cabeceras = { Authorization: `Bearer ${sesion(correo)}`, 'Content-Type': 'application/json', 'Accept-Encoding': 'gzip' };
  }
};

export function productor() {
  iniciar('productor', 300);
  ver(...http.batch([
    ['GET', `${API}/agricultores/dashboard`, null, con('casa')],
    ['GET', `${API}/agricultores/visitas/resumen`, null, con('casa-visitas')],
    ['GET', `${API}/notificaciones/no-leidas/total`, null, con('avisos')],
  ]));
  pausa();
  ver(http.get(`${API}/lotes/mapa`, con('mapa')));
  pausa();
  ver(http.get(`${API}/diagnosticos?page=0`, con('historial')));
  pausa();
  ver(http.get(`${API}/ventas?page=0`, con('ventas')));
  if (Math.random() < 0.2) {
    const venta = { cantidad: 10, unidad: 'Kg', tipoGrano: 'Seco Fermentado', humedad: '7%', totalEstimado: 80000, claveCliente: uuid() };
    ver(http.post(`${API}/ventas`, JSON.stringify(venta), con('vender')));
  }
  pausa();
}

export function agronomo() {
  iniciar('agronomo', 30);
  ver(http.get(`${API}/agronomo/dashboard`, con('agro-casa')));
  pausa();
  ver(http.get(`${API}/agronomo/fincas`, con('agro-fincas')));
  pausa();
  const lista = http.get(`${API}/visitas?page=0&size=20`, con('agro-visitas'));
  ver(lista);
  const visita = lista.status === 200 && lista.json('content.0.id');
  if (visita) {
    pausa();
    ver(http.get(`${API}/visitas/${visita}`, con('agro-detalle')));
  }
  pausa();
}

export function entrar() {
  const correo = `productor${1 + (exec.scenario.iterationInTest % 300)}@carga.test`;
  ver(http.post(`${API}/auth/login`, JSON.stringify({ email: correo, password: 'Carga12345' }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'entrar' } }));
}

export function handleSummary({ metrics: m }) {
  const ms = (v) => `${Math.round(v)}`.padStart(7);
  const fila = (nombre, t) => `${nombre.padEnd(15)}${ms(t.med)}${ms(t['p(95)'])}${ms(t.max)}`;
  const filas = PANTALLAS.map((p) => [p, m[`http_req_duration{name:${p}}`]]).filter(([, x]) => x && x.values.max > 0);
  const total = m.http_req_duration.values;
  return {
    stdout: [
      `${USUARIOS} personas a la vez: ${Math.round(m.http_reqs.values.rate)} peticiones/s, ` +
        `${(m.http_req_failed.values.rate * 100).toFixed(2)} % con error`,
      'milisegundos     normal    p95 máximo',
      fila('TODO', total),
      ...filas.map(([p, x]) => fila(p, x.values)),
      '',
    ].join('\n') + '\n',
  };
}
