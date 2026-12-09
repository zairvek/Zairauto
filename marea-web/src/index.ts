import { Container, getContainer } from "@cloudflare/containers";
import mareaHtml from "../public/marea/index.html";
import mareaCss from "../public/marea/estilo.css";
import mareaJs from "../public/marea/app.js";
import iconoSvg from "../public/marea.svg";
import sitioCss from "../public/sitio.css";
import sitioJs from "../public/sitio.js";
import casillasCss from "../public/casillas.css";
import casillasJs from "../public/casillas.js";
import adminHtml from "../public/admin/index.html";
import adminCss from "../public/admin/admin.css";
import adminJs from "../public/admin/admin.js";
import entrarHtml from "../public/entrar.html";
import entrarJs from "../public/entrar.js";
import { apiAdmin, imagen } from "./admin";
import { crearDispositivo, dispositivoActual, esAdmin, hexABytes, json, sha256 } from "./comun";
import { leerContenido } from "./contenido";
import { entrarConDiscord, irADiscord } from "./entrar";
import { infoDiscord, paginaInicio } from "./inicio";

/**
 * Página personal con programas protegidos por contraseña.
 *
 * - /         Inicio: perfil, Discord, donaciones y programas. Se edita en /admin.
 * - /marea    Marea: descargar video o audio de un enlace (contenedor con yt-dlp).
 * - /discord  Bot de Discord: /codigo entrega una contraseña que sirve una sola vez.
 *             Al usarla, el navegador queda recordado con una cookie.
 * - /entrar   Vuelta de "Entrar con Discord" (ver entrar.ts). También deja el navegador recordado.
 */

// Los tipos de Env (DB, DESCARGAS y las variables) los genera `wrangler types`
// en worker-configuration.d.ts a partir de wrangler.jsonc.

export class Descargas extends Container {
  defaultPort = 8080;
  sleepAfter = "15m";
}

const CODIGO_VIDA = 15 * 60 * 1000;
const CODIGOS_POR_DIA = 5;
const ALFABETO = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"; // sin 0/O ni 1/I/L para no confundirse

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);
    try {
      const ruta = url.pathname;
      if (ruta === "/discord" && request.method === "POST") return await discord(request, env, url);
      if (ruta.startsWith("/api/admin/")) return await apiAdmin(request, env, ctx, url);
      if (ruta.startsWith("/api/")) return await api(request, env, ctx, url);
      if (ruta.startsWith("/img/")) return await imagen(env, ruta.slice(5));
      if (ruta === "/entrar/discord" && request.method === "GET") return irADiscord(env, url);
      if (ruta === "/" || ruta === "/index.html") return await inicio(request, env, ctx, url);
      return archivoEstatico(url);
    } catch (error) {
      console.error(error);
      return json({ error: "Algo falló en el servidor" }, 500);
    }
  },
} satisfies ExportedHandler<Env>;

// ---------------------------------------------------------------- Página

// Las páginas van dentro del Worker como texto: son archivos pequeños y así no hace falta subirlos aparte.
const ESTATICOS: Record<string, [string, string]> = {
  "/sitio.css": [sitioCss, "text/css; charset=utf-8"],
  "/sitio.js": [sitioJs, "text/javascript; charset=utf-8"],
  "/casillas.css": [casillasCss, "text/css; charset=utf-8"],
  "/casillas.js": [casillasJs, "text/javascript; charset=utf-8"],
  "/marea": [mareaHtml, "text/html; charset=utf-8"],
  "/marea/estilo.css": [mareaCss, "text/css; charset=utf-8"],
  "/marea/app.js": [mareaJs, "text/javascript; charset=utf-8"],
  "/marea.svg": [iconoSvg, "image/svg+xml"],
  "/admin": [adminHtml, "text/html; charset=utf-8"],
  "/admin/admin.css": [adminCss, "text/css; charset=utf-8"],
  "/admin/admin.js": [adminJs, "text/javascript; charset=utf-8"],
  "/entrar": [entrarHtml, "text/html; charset=utf-8"],
  "/entrar.js": [entrarJs, "text/javascript; charset=utf-8"],
};

const SEGURIDAD = {
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "strict-origin-when-cross-origin",
  "X-Frame-Options": "DENY",
};

/** Huella corta de un texto (FNV-1a): cambia cada vez que cambia el archivo. */
function huella(texto: string): string {
  let h = 0x811c9dc5;
  for (let i = 0; i < texto.length; i++) {
    h ^= texto.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return (h >>> 0).toString(36);
}

const VERSIONES: Record<string, string> = Object.fromEntries(
  Object.entries(ESTATICOS)
    .filter(([ruta]) => /\.(css|js|svg)$/.test(ruta))
    .map(([ruta, [texto]]) => [ruta, huella(texto)]),
);

/**
 * Pone ?v=<huella> en los enlaces a estilos y scripts propios. Así una página nueva
 * siempre pide sus estilos nuevos y el navegador no mezcla lo nuevo con lo que tenía guardado.
 */
function conVersiones(html: string): string {
  return html.replace(/(href|src)="(\/[^"?#]+\.(?:css|js|svg))"/g, (todo, atributo: string, ruta: string) =>
    VERSIONES[ruta] ? `${atributo}="${ruta}?v=${VERSIONES[ruta]}"` : todo,
  );
}

function archivoEstatico(url: URL): Response {
  const ruta = url.pathname;
  const limpia = ruta.length > 1 && ruta.endsWith("/") ? ruta.slice(0, -1) : ruta;
  const archivo = ESTATICOS[limpia];
  if (!archivo) return new Response("No existe", { status: 404 });
  const esHtml = archivo[1].startsWith("text/html");
  // Con la huella correcta en la dirección, el archivo no cambia nunca y se puede guardar un año.
  const versionado = url.searchParams.get("v") === VERSIONES[limpia];
  return new Response(esHtml ? conVersiones(archivo[0]) : archivo[0], {
    headers: {
      "Content-Type": archivo[1],
      "Cache-Control": esHtml ? "no-cache" : versionado ? "public, max-age=31536000, immutable" : "public, max-age=300",
      ...SEGURIDAD,
    },
  });
}

async function inicio(request: Request, env: Env, ctx: ExecutionContext, url: URL): Promise<Response> {
  const [contenido, dispositivo] = await Promise.all([leerContenido(env), dispositivoActual(request, env, ctx)]);
  const discordVivo = contenido.discord.invitacion ? await infoDiscord(contenido.discord.invitacion, env, ctx) : null;
  return new Response(conVersiones(paginaInicio(contenido, discordVivo, esAdmin(env, dispositivo), url.origin)), {
    headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-cache", ...SEGURIDAD },
  });
}

// ---------------------------------------------------------------- API de la página

async function api(request: Request, env: Env, ctx: ExecutionContext, url: URL): Promise<Response> {
  const ruta = url.pathname;

  if (ruta === "/api/canjear" && request.method === "POST") return canjear(request, env);
  if (ruta === "/api/entrar-discord" && request.method === "POST") return entrarConDiscord(request, env);

  if (ruta === "/api/yo" && request.method === "GET") {
    const dispositivo = await dispositivoActual(request, env, ctx);
    return json({ dentro: Boolean(dispositivo), admin: esAdmin(env, dispositivo) });
  }

  // Desde aquí todo necesita un navegador reconocido.
  const dispositivo = await dispositivoActual(request, env, ctx);
  if (!dispositivo) return json({ error: "Primero tienes que entrar" }, 401);

  const contenedor = servidorDeDescargas(env);
  if (!contenedor) return json({ error: "El servidor de descargas todavía no está activo" }, 503);

  if ((ruta === "/api/info" || ruta === "/api/preparar") && request.method === "POST") {
    const cuerpo = await request.text();
    if (cuerpo.length > 5000) return json({ error: "Petición demasiado grande" }, 413);
    return contenedor.fetch(
      new Request(`http://contenedor${ruta.slice(4)}`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: cuerpo,
      }),
    );
  }

  const archivo = ruta.match(/^\/api\/archivo\/([0-9a-f]{32})$/);
  if (archivo && request.method === "GET") {
    const respuesta = await contenedor.fetch(new Request(`http://contenedor/archivo/${archivo[1]}`));
    const encabezados = new Headers(respuesta.headers);
    encabezados.set("Cache-Control", "no-store");
    return new Response(respuesta.body, { status: respuesta.status, headers: encabezados });
  }

  return json({ error: "No existe" }, 404);
}

/** El contenedor en Cloudflare, o uno local en desarrollo (CONTENEDOR_LOCAL en .dev.vars). */
function servidorDeDescargas(env: Env): { fetch(request: Request): Promise<Response> } | null {
  const local = (env as { CONTENEDOR_LOCAL?: string }).CONTENEDOR_LOCAL;
  if (local) {
    return { fetch: (request) => fetch(new URL(new URL(request.url).pathname, local), request) };
  }
  const binding = (env as Partial<Env>).DESCARGAS;
  return binding ? getContainer(binding, "principal") : null;
}

async function canjear(request: Request, env: Env): Promise<Response> {
  let codigo = "";
  try {
    const cuerpo = (await request.json()) as { codigo?: unknown };
    codigo = normalizarCodigo(String(cuerpo.codigo ?? ""));
  } catch {
    // cuerpo vacío o mal formado: se trata como código inválido
  }
  if (codigo.length !== 8) return json({ error: "La contraseña tiene 8 letras y números" }, 400);

  const ahora = Date.now();
  // Marca el código como usado en la misma operación que lo valida, así no se puede usar dos veces.
  const fila = await env.DB.prepare(
    `UPDATE codigos SET usado = ?1
       WHERE codigo_hash = ?2 AND usado IS NULL AND expira > ?1
       RETURNING discord_id`,
  )
    .bind(ahora, await sha256(codigo))
    .first<{ discord_id: string }>();

  if (!fila) return json({ error: "Esa contraseña no sirve" }, 400);

  return json({ dentro: true }, 200, { "Set-Cookie": await crearDispositivo(request, env, fila.discord_id) });
}

// ---------------------------------------------------------------- Bot de Discord

const INTERACCION_PING = 1;
const INTERACCION_COMANDO = 2;
const RESPUESTA_PONG = 1;
const RESPUESTA_MENSAJE = 4;
const SOLO_TU_LO_VES = 64;

async function discord(request: Request, env: Env, url: URL): Promise<Response> {
  const firma = request.headers.get("X-Signature-Ed25519");
  const momento = request.headers.get("X-Signature-Timestamp");
  const cuerpo = await request.text();
  if (!firma || !momento || !(await firmaValida(env.DISCORD_PUBLIC_KEY, firma, momento, cuerpo))) {
    return new Response("Firma inválida", { status: 401 });
  }

  const interaccion = JSON.parse(cuerpo) as {
    type: number;
    guild_id?: string;
    data?: { name?: string };
    member?: { user?: { id: string; username?: string } };
    user?: { id: string; username?: string };
  };

  if (interaccion.type === INTERACCION_PING) return json({ type: RESPUESTA_PONG });

  if (interaccion.type !== INTERACCION_COMANDO || interaccion.data?.name !== "codigo") {
    return mensajeDiscord("No conozco ese comando");
  }

  if (env.DISCORD_SERVIDOR && interaccion.guild_id !== env.DISCORD_SERVIDOR) {
    return mensajeDiscord("Este comando solo funciona en el servidor de Zair");
  }

  const usuario = interaccion.member?.user ?? interaccion.user;
  if (!usuario) return mensajeDiscord("No pude saber quién eres");

  const ahora = Date.now();
  const recientes = await env.DB.prepare(
    `SELECT COUNT(*) AS n FROM codigos WHERE discord_id = ?1 AND creado > ?2`,
  )
    .bind(usuario.id, ahora - 24 * 60 * 60 * 1000)
    .first<{ n: number }>();
  if ((recientes?.n ?? 0) >= CODIGOS_POR_DIA) {
    return mensajeDiscord(`Ya pediste ${CODIGOS_POR_DIA} contraseñas en las últimas 24 horas. Prueba mañana`);
  }

  const codigo = nuevoCodigo();
  await env.DB.batch([
    // Un código nuevo anula los anteriores que no se usaron.
    env.DB.prepare(`UPDATE codigos SET expira = ?2 WHERE discord_id = ?1 AND usado IS NULL AND expira > ?2`).bind(
      usuario.id,
      ahora,
    ),
    env.DB.prepare(
      `INSERT INTO codigos (codigo_hash, discord_id, discord_nombre, creado, expira) VALUES (?1, ?2, ?3, ?4, ?5)`,
    ).bind(await sha256(codigo), usuario.id, usuario.username ?? null, ahora, ahora + CODIGO_VIDA),
  ]);

  const legible = `${codigo.slice(0, 4)}-${codigo.slice(4)}`;
  return mensajeDiscord(
    `Tu contraseña de Marea: **${legible}**\n` +
      `Ponla en ${url.origin}/marea en los próximos 15 minutos. Sirve una sola vez y deja recordado ese navegador.`,
  );
}

function mensajeDiscord(texto: string): Response {
  return json({ type: RESPUESTA_MENSAJE, data: { content: texto, flags: SOLO_TU_LO_VES } });
}

async function firmaValida(clavePublica: string, firma: string, momento: string, cuerpo: string) {
  try {
    const clave = await crypto.subtle.importKey("raw", hexABytes(clavePublica), { name: "Ed25519" }, false, [
      "verify",
    ]);
    return await crypto.subtle.verify("Ed25519", clave, hexABytes(firma), new TextEncoder().encode(momento + cuerpo));
  } catch {
    return false;
  }
}

// ---------------------------------------------------------------- Utilidades

function nuevoCodigo(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  // 248 es el mayor múltiplo de 31 bajo 256; descartar lo demás evita sesgo.
  let codigo = "";
  for (const b of bytes) {
    if (b < 248) codigo += ALFABETO[b % ALFABETO.length];
  }
  return codigo.length === 8 ? codigo : nuevoCodigo();
}

function normalizarCodigo(texto: string): string {
  // Acepta minúsculas, espacios y el guion del medio.
  return texto.toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
}
