// Página de inicio: se arma en el Worker con lo que se guarda desde /admin.

import { MARCAS } from "./iconos";
import { type Contenido, type Enlace, PROGRAMAS, codigoInvitacion } from "./contenido";
import { html } from "./comun";

// ---------------------------------------------------------------- Íconos

const LUCIDE = {
  candado: '<rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>',
  flecha: '<path d="M7 7h10v10"/><path d="M7 17 17 7"/>',
  enlace:
    '<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>',
  corazon:
    '<path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/>',
  lapiz:
    '<path d="M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z"/><path d="m15 5 4 4"/>',
  ola: '<path d="M2 14c2.5 0 2.5-4 5-4s2.5 4 5 4 2.5-4 5-4 2.5 4 5 4"/>',
};

const lucide = (nombre: keyof typeof LUCIDE, clase = "icono") =>
  `<svg class="${clase}" viewBox="0 0 24 24" aria-hidden="true">${LUCIDE[nombre]}</svg>`;

const marca = (clave: string, clase = "icono") =>
  `<svg class="${clase} icono-marca" viewBox="0 0 24 24" aria-hidden="true"><path d="${MARCAS[clave].ruta}"/></svg>`;

/** Qué marca es un enlace, según su dominio. */
export function marcaDeEnlace(url: string): string | null {
  let host = "";
  try {
    host = new URL(url).hostname.replace(/^(www|m)\./, "");
  } catch {
    return null;
  }
  const dominios: Record<string, string> = {
    "discord.gg": "discord", "discord.com": "discord", "tiktok.com": "tiktok", "youtube.com": "youtube",
    "youtu.be": "youtube", "instagram.com": "instagram", "x.com": "x", "twitter.com": "x", "twitch.tv": "twitch",
    "kick.com": "kick", "github.com": "github", "facebook.com": "facebook", "fb.com": "facebook",
    "threads.net": "threads", "threads.com": "threads", "open.spotify.com": "spotify", "spotify.com": "spotify",
    "steamcommunity.com": "steam", "store.steampowered.com": "steam", "paypal.com": "paypal", "paypal.me": "paypal",
    "cash.app": "cashapp", "ko-fi.com": "kofi", "patreon.com": "patreon", "buymeacoffee.com": "buymeacoffee",
  };
  return dominios[host] ?? null;
}

function nombreDeEnlace(e: Enlace): string {
  if (e.nombre) return e.nombre;
  const clave = marcaDeEnlace(e.url);
  if (clave) return MARCAS[clave].nombre;
  try {
    return new URL(e.url).hostname.replace(/^www\./, "");
  } catch {
    return "Enlace";
  }
}

// Partes de una dirección que no son un nombre de usuario.
const NO_SON_USUARIO = new Set([
  "channel", "c", "user", "watch", "shorts", "p", "reel", "reels", "invite", "share", "profile.php", "intent",
  "home", "explore", "video", "playlist", "artist", "track", "album", "show", "episode", "id", "profiles", "app",
]);

/** El usuario que se ve en el enlace, por ejemplo @zairvekx. */
export function usuarioDeEnlace(url: string): string | null {
  const clave = marcaDeEnlace(url);
  if (!clave || clave === "discord") return null;
  try {
    const u = new URL(url);
    if (u.hostname === "youtu.be") return null;
    const primero = u.pathname.split("/").filter(Boolean)[0];
    if (!primero) return null;
    const limpio = decodeURIComponent(primero).replace(/^[@$]/, "");
    if (!/^[\p{L}\p{N}._-]{1,40}$/u.test(limpio) || NO_SON_USUARIO.has(limpio.toLowerCase())) return null;
    return clave === "cashapp" ? `$${limpio}` : `@${limpio}`;
  } catch {
    return null;
  }
}

const iconoDeEnlace = (e: Enlace, porDefecto: keyof typeof LUCIDE) => {
  const clave = marcaDeEnlace(e.url);
  return clave ? marca(clave) : lucide(porDefecto);
};

// ---------------------------------------------------------------- Discord en vivo

export type Cara = { nombre: string; avatar: string };

export type InfoDiscord = {
  nombre: string;
  icono: string | null;
  miembros: number | null;
  enLinea: number | null;
  /** Algunos de los que están conectados. Solo si el servidor tiene activado el widget. */
  caras: Cara[];
};

/** Pide un JSON a Discord. Un widget apagado (403) cuenta como respuesta vacía; cualquier otro fallo da null. */
async function pedirAlDiscord(url: string): Promise<Record<string, unknown> | null> {
  try {
    const respuesta = await fetch(url, { headers: { "User-Agent": "Zair-pagina (Cloudflare Worker)" } });
    if (respuesta.status === 403) return {};
    if (!respuesta.ok) {
      console.warn(`Discord respondió ${respuesta.status} a ${url}`);
      return null;
    }
    return (await respuesta.json()) as Record<string, unknown>;
  } catch (error) {
    console.warn(`No se pudo llegar a Discord: ${error}`);
    return null;
  }
}

/** Pregunta a Discord. Si no contesta, se queda con las caras que ya se tenían. */
async function preguntarAlDiscord(codigo: string, anterior: InfoDiscord | null): Promise<InfoDiscord | null> {
  const datos = (await pedirAlDiscord(`https://discord.com/api/v10/invites/${codigo}?with_counts=true`)) as {
    guild?: { id: string; name: string; icon: string | null };
    approximate_member_count?: number;
    approximate_presence_count?: number;
  } | null;
  if (!datos?.guild || !/^\d+$/.test(datos.guild.id)) return null;

  const widget = (await pedirAlDiscord(`https://discord.com/api/guilds/${datos.guild.id}/widget.json`)) as {
    members?: { username?: string; avatar_url?: string }[];
  } | null;
  const caras = widget
    ? (widget.members ?? [])
        .filter((m) => m.username && m.avatar_url?.startsWith("https://cdn.discordapp.com/"))
        .slice(0, 6)
        .map((m) => ({ nombre: m.username!, avatar: m.avatar_url! }))
    : (anterior?.caras ?? []);

  return {
    nombre: datos.guild.name,
    icono: datos.guild.icon
      ? `https://cdn.discordapp.com/icons/${datos.guild.id}/${datos.guild.icon}.webp?size=128`
      : null,
    miembros: datos.approximate_member_count ?? null,
    enLinea: datos.approximate_presence_count ?? null,
    caras,
  };
}

// La última respuesta buena de Discord se guarda en la base de datos. Así la página
// nunca sale sin los números cuando Discord no contesta, que pasa seguido desde Cloudflare.
const CLAVE_DISCORD = "discord-en-vivo";
const VIGENCIA_DISCORD = 5 * 60 * 1000;

type Guardado = { codigo: string; info: InfoDiscord };

async function leerGuardado(env: Env, codigo: string): Promise<{ info: InfoDiscord; actualizado: number } | null> {
  try {
    const fila = await env.DB.prepare(`SELECT valor, actualizado FROM contenido WHERE clave = ?1`)
      .bind(CLAVE_DISCORD)
      .first<{ valor: string; actualizado: number }>();
    if (!fila) return null;
    const guardado = JSON.parse(fila.valor) as Guardado;
    // Si en /admin se cambió la invitación, lo guardado es de otro servidor.
    return guardado.codigo === codigo ? { info: guardado.info, actualizado: fila.actualizado } : null;
  } catch {
    return null;
  }
}

async function guardar(env: Env, codigo: string, info: InfoDiscord): Promise<void> {
  const guardado: Guardado = { codigo, info };
  await env.DB.prepare(
    `INSERT INTO contenido (clave, valor, actualizado) VALUES (?1, ?2, ?3)
     ON CONFLICT (clave) DO UPDATE SET valor = excluded.valor, actualizado = excluded.actualizado`,
  )
    .bind(CLAVE_DISCORD, JSON.stringify(guardado), Date.now())
    .run();
}

/** Pide a Discord los datos nuevos y los guarda. Si Discord no contesta, no toca lo guardado. */
async function renovar(env: Env, codigo: string, anterior: InfoDiscord | null): Promise<InfoDiscord | null> {
  const info = await preguntarAlDiscord(codigo, anterior);
  if (info) await guardar(env, codigo, info).catch(() => {});
  return info;
}

/**
 * Nombre, ícono, cuántos miembros tiene el servidor y quiénes están conectados.
 * Si lo guardado tiene más de 5 minutos, se muestra igual y se renueva por detrás
 * para la siguiente visita.
 */
export async function infoDiscord(invitacion: string, env: Env, ctx: ExecutionContext): Promise<InfoDiscord | null> {
  const codigo = codigoInvitacion(invitacion);
  if (!codigo) return null;
  const guardado = await leerGuardado(env, codigo);
  if (!guardado) return renovar(env, codigo, null);
  if (Date.now() - guardado.actualizado > VIGENCIA_DISCORD) ctx.waitUntil(renovar(env, codigo, guardado.info));
  return guardado.info;
}

// ---------------------------------------------------------------- Página

const numero = (n: number) => new Intl.NumberFormat("es-US").format(n);

/** Número que cuenta hasta su valor al aparecer (lo anima sitio.js). El lector de pantalla lee el valor final. */
const cifra = (n: number) =>
  `<span class="visualmente-oculto">${numero(n)}</span><span aria-hidden="true" data-contar="${n}">${numero(n)}</span>`;

/** Botón de una red: solo el ícono. Al pasar el mouse sale un globo con el nombre y el usuario. */
function botonRed(e: Enlace): string {
  const nombre = nombreDeEnlace(e);
  const usuario = usuarioDeEnlace(e.url);
  return `<li>
      <a class="red" href="${html(e.url)}" target="_blank" rel="noopener" aria-label="${html(usuario ? `${nombre} ${usuario}` : nombre)}">
        ${iconoDeEnlace(e, "enlace")}
        <span class="globo" aria-hidden="true">${html(nombre)}${usuario ? ` <span class="globo-usuario">${html(usuario)}</span>` : ""}</span>
      </a>
    </li>`;
}

/** Si todas las redes usan el mismo usuario (por ejemplo @zairvekx), se muestra debajo del nombre. */
function usuarioComun(redes: Enlace[]): string | null {
  const usuarios = redes.map((e) => usuarioDeEnlace(e.url)).filter((u): u is string => !!u && u.startsWith("@"));
  if (!usuarios.length) return null;
  return usuarios.every((u) => u.toLowerCase() === usuarios[0].toLowerCase()) ? usuarios[0] : null;
}

/** El nombre aparece letra por letra, de borroso a nítido. Cada palabra queda junta para que no se corte. */
function nombreAnimado(nombre: string): string {
  let i = 0;
  const palabras = nombre
    .trim()
    .split(/\s+/)
    .map(
      (palabra) =>
        `<span class="palabra">${Array.from(palabra)
          .map((letra) => `<span style="--i:${i++}">${html(letra)}</span>`)
          .join("")}</span>`,
    );
  return `<span class="visualmente-oculto">${html(nombre)}</span><span class="letras" aria-hidden="true">${palabras.join(" ")}</span>`;
}

/** Fotos de algunos de los que están conectados, encimadas. Al pasar el mouse sale el nombre. */
function carasEnLinea(discord: InfoDiscord): string {
  if (!discord.caras.length) return "";
  const resto = (discord.enLinea ?? 0) - discord.caras.length;
  return `<div class="caras">
      <ul aria-label="Conectados ahora">
        ${discord.caras
          .map(
            (cara) => `<li class="cara">
              <img src="${html(cara.avatar)}" alt="${html(cara.nombre)}" width="32" height="32" loading="lazy" referrerpolicy="no-referrer">
              <span class="globo" aria-hidden="true">${html(cara.nombre)}</span>
            </li>`,
          )
          .join("")}
      </ul>
      ${resto > 0 ? `<span class="caras-mas">+${numero(resto)}</span>` : ""}
    </div>`;
}

export function paginaInicio(c: Contenido, discord: InfoDiscord | null, admin: boolean, origen: string): string {
  const iniciales = c.nombre.trim().slice(0, 1).toUpperCase() || "Z";
  const anio = new Date().getUTCFullYear();

  // Cada bloque entra un poco después del anterior.
  let orden = 0;
  const aparecer = () => `style="--orden:${orden++}"`;

  // ------------------------------------------------------------ Portada
  const usuario = usuarioComun(c.redes);
  // Con pocas redes van al lado de la foto; con muchas, debajo del texto.
  const muchasRedes = c.redes.length > 4;
  const portada = `
    <header class="portada">
      <div class="banner aparecer${c.banner ? "" : " banner-vacio"}" ${aparecer()}>
        ${c.banner ? `<img src="/img/${html(c.banner)}" alt="" decoding="async" fetchpriority="high">` : ""}
      </div>
      ${admin ? `<a class="editar" href="/admin">${lucide("lapiz")}<span>Editar</span></a>` : ""}
      <div class="perfil${muchasRedes ? " muchas-redes" : ""}">
        ${
          c.foto
            ? `<img class="foto aparecer" ${aparecer()} src="/img/${html(c.foto)}" alt="${html(c.nombre)}" width="144" height="144">`
            : `<div class="foto foto-inicial aparecer" ${aparecer()} aria-hidden="true">${html(iniciales)}</div>`
        }
        <div class="perfil-texto">
          <h1>${nombreAnimado(c.nombre)}</h1>
          ${usuario ? `<p class="usuario aparecer" ${aparecer()}>${html(usuario)}</p>` : ""}
          ${c.sobreMi ? `<p class="sobre-mi aparecer" ${aparecer()}>${html(c.sobreMi)}</p>` : ""}
        </div>
        ${c.redes.length ? `<ul class="redes aparecer" ${aparecer()} aria-label="Redes">${c.redes.map(botonRed).join("")}</ul>` : ""}
      </div>
    </header>`;

  // ------------------------------------------------------------ Discord
  const cifras =
    discord?.miembros != null
      ? `<dl class="cifras">
          <div class="cifra">
            <dt>${discord.miembros === 1 ? "Miembro" : "Miembros"}</dt>
            <dd>${cifra(discord.miembros)}</dd>
          </div>
          ${
            discord.enLinea != null
              ? `<div class="cifra">
                  <dt><span class="punto" aria-hidden="true"></span>En línea</dt>
                  <dd>${cifra(discord.enLinea)}</dd>
                </div>`
              : ""
          }
          ${carasEnLinea(discord)}
        </dl>`
      : "";

  const seccionDiscord = c.discord.invitacion
    ? `<section class="tarjeta discord foco aparecer" ${aparecer()} aria-labelledby="discord-titulo">
        <div class="discord-cabeza">
          ${
            discord?.icono
              ? `<img class="discord-icono" src="${html(discord.icono)}" alt="" width="64" height="64" referrerpolicy="no-referrer">`
              : `<div class="discord-icono discord-icono-vacio">${marca("discord")}</div>`
          }
          <div class="discord-datos">
            <p class="etiqueta">Servidor de Discord</p>
            <h2 id="discord-titulo">${html(discord?.nombre || c.nombre)}</h2>
          </div>
        </div>
        ${cifras}
        ${c.discord.texto ? `<p class="texto-panel">${html(c.discord.texto)}</p>` : ""}
        <a class="boton boton-principal" href="${html(c.discord.invitacion)}" target="_blank" rel="noopener">
          ${marca("discord")}<span>Unirme al servidor</span>
        </a>
      </section>`
    : "";

  // ------------------------------------------------------------ Programas
  const visibles = Object.entries(c.programas).filter(([id, p]) => p.visible && PROGRAMAS[id]);
  const seccionProgramas = visibles.length
    ? `<section class="tarjeta panel aparecer" ${aparecer()} aria-labelledby="programas-titulo">
        <h2 id="programas-titulo" class="titulo-panel">Programas</h2>
        <div class="programas">
          ${visibles
            .map(([id, p]) => {
              const def = PROGRAMAS[id];
              return `<a class="programa foco" href="${def.ruta}">
                <span class="programa-icono">${id === "marea" ? lucide("ola") : html(p.nombre.slice(0, 1))}</span>
                <span class="programa-texto">
                  <span class="programa-nombre">${html(p.nombre)}</span>
                  ${p.descripcion ? `<span class="programa-descripcion">${html(p.descripcion)}</span>` : ""}
                </span>
                ${def.conContrasena ? `<span class="programa-candado" title="Con contraseña">${lucide("candado")}<span class="visualmente-oculto">Con contraseña</span></span>` : ""}
                ${lucide("flecha", "icono programa-flecha")}
              </a>`;
            })
            .join("")}
        </div>
      </section>`
    : "";

  // ------------------------------------------------------------ Donaciones
  const seccionDonaciones = c.donaciones.enlaces.length
    ? `<section class="tarjeta panel aparecer" ${aparecer()} aria-labelledby="donaciones-titulo">
        <h2 id="donaciones-titulo" class="titulo-panel">Donaciones</h2>
        ${c.donaciones.texto ? `<p class="texto-panel">${html(c.donaciones.texto)}</p>` : ""}
        <div class="donaciones">
          ${c.donaciones.enlaces
            .map(
              (e) => `<a class="boton boton-secundario" href="${html(e.url)}" target="_blank" rel="noopener">${iconoDeEnlace(e, "corazon")}<span>${html(nombreDeEnlace(e))}</span></a>`,
            )
            .join("")}
        </div>
      </section>`
    : "";

  // En PC: Discord a la izquierda; Programas y Donaciones en una columna a la derecha.
  const lateral = seccionProgramas + seccionDonaciones;
  const contenido = seccionDiscord && lateral
    ? `<main class="contenido con-lateral">${seccionDiscord}<div class="lateral">${lateral}</div></main>`
    : `<main class="contenido">${seccionDiscord}${lateral}</main>`;

  // El nombre en grande al final de la página. Un nombre largo no cabe, así que entonces no se pone.
  const nombreCorto = c.nombre.trim();
  const letras = Array.from(nombreCorto).length;
  const pie = `<footer class="pie">
      <p class="pie-texto">© ${anio} ${html(c.nombre)}</p>
      ${letras <= 14 ? `<p class="pie-marca" aria-hidden="true" style="--letras:${Math.max(letras, 3)}">${html(nombreCorto)}</p>` : ""}
    </footer>`;

  const descripcion = c.sobreMi ? c.sobreMi.slice(0, 160) : c.nombre;

  return `<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${html(c.nombre)}</title>
  <meta name="description" content="${html(descripcion)}">
  <meta property="og:title" content="${html(c.nombre)}">
  <meta property="og:description" content="${html(descripcion)}">
  ${c.banner ? `<meta property="og:image" content="${html(origen)}/img/${html(c.banner)}">` : ""}
  <meta name="theme-color" content="#0b0d14" media="(prefers-color-scheme: dark)">
  <meta name="theme-color" content="#f5f7fa" media="(prefers-color-scheme: light)">
  <link rel="icon" href="${c.foto ? `/img/${html(c.foto)}` : "/marea.svg"}">
  <link rel="preconnect" href="https://fonts.googleapis.com">
  <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
  <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Instrument+Sans:wght@400;500;600&family=JetBrains+Mono:wght@400;500&display=swap">
  <link rel="stylesheet" href="/sitio.css">
  <script src="/sitio.js" defer></script>
</head>
<body>
  <div class="pagina">
    ${portada}
    ${contenido}
    ${pie}
  </div>
</body>
</html>`;
}
