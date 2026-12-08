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

const iconoDeEnlace = (e: Enlace, porDefecto: keyof typeof LUCIDE) => {
  const clave = marcaDeEnlace(e.url);
  return clave ? marca(clave) : lucide(porDefecto);
};

// ---------------------------------------------------------------- Discord en vivo

export type InfoDiscord = {
  nombre: string;
  icono: string | null;
  miembros: number | null;
  enLinea: number | null;
};

/** Nombre, ícono y cuántos miembros tiene el servidor. Se guarda 10 minutos para no preguntarle a Discord cada vez. */
export async function infoDiscord(invitacion: string, ctx: ExecutionContext): Promise<InfoDiscord | null> {
  const codigo = codigoInvitacion(invitacion);
  if (!codigo) return null;
  const url = `https://discord.com/api/v10/invites/${codigo}?with_counts=true`;
  const cache = caches.default;
  let respuesta = await cache.match(url);
  if (!respuesta) {
    try {
      const directa = await fetch(url, { headers: { "User-Agent": "Zair-pagina (Cloudflare Worker)" } });
      if (!directa.ok) return null;
      respuesta = new Response(await directa.text(), {
        headers: { "Content-Type": "application/json", "Cache-Control": "max-age=600" },
      });
      ctx.waitUntil(cache.put(url, respuesta.clone()));
    } catch {
      return null;
    }
  }
  const datos = (await respuesta.json()) as {
    guild?: { id: string; name: string; icon: string | null };
    approximate_member_count?: number;
    approximate_presence_count?: number;
  };
  if (!datos.guild) return null;
  return {
    nombre: datos.guild.name,
    icono: datos.guild.icon
      ? `https://cdn.discordapp.com/icons/${datos.guild.id}/${datos.guild.icon}.webp?size=128`
      : null,
    miembros: datos.approximate_member_count ?? null,
    enLinea: datos.approximate_presence_count ?? null,
  };
}

// ---------------------------------------------------------------- Página

const numero = (n: number) => new Intl.NumberFormat("es-US").format(n);

export function paginaInicio(c: Contenido, discord: InfoDiscord | null, admin: boolean, origen: string): string {
  const iniciales = c.nombre.trim().slice(0, 1).toUpperCase() || "Z";
  const anio = new Date().getUTCFullYear();

  const redes = c.redes.length
    ? `<ul class="redes" aria-label="Redes">
        ${c.redes
          .map(
            (e) => `<li><a class="red" href="${html(e.url)}" target="_blank" rel="noopener">${iconoDeEnlace(e, "enlace")}<span>${html(nombreDeEnlace(e))}</span></a></li>`,
          )
          .join("")}
      </ul>`
    : "";

  const portada = `
    <header class="portada">
      <div class="banner${c.banner ? "" : " banner-vacio"}">
        ${c.banner ? `<img src="/img/${html(c.banner)}" alt="" decoding="async" fetchpriority="high">` : ""}
      </div>
      <div class="perfil">
        ${
          c.foto
            ? `<img class="foto" src="/img/${html(c.foto)}" alt="${html(c.nombre)}" width="112" height="112">`
            : `<div class="foto foto-inicial" aria-hidden="true">${html(iniciales)}</div>`
        }
        <h1>${html(c.nombre)}</h1>
        ${c.sobreMi ? `<p class="sobre-mi">${html(c.sobreMi)}</p>` : ""}
        ${redes}
      </div>
    </header>`;

  const seccionDiscord = c.discord.invitacion
    ? `<section class="tarjeta discord" aria-labelledby="discord-titulo">
        <div class="discord-cabeza">
          ${
            discord?.icono
              ? `<img class="discord-icono" src="${html(discord.icono)}" alt="" width="56" height="56" referrerpolicy="no-referrer">`
              : `<div class="discord-icono discord-icono-vacio">${marca("discord")}</div>`
          }
          <div class="discord-datos">
            <p class="etiqueta-seccion">Servidor de Discord</p>
            <h2 id="discord-titulo">${html(discord?.nombre || c.nombre)}</h2>
            ${
              discord?.miembros != null
                ? `<p class="discord-cuentas">
                    <span>${numero(discord.miembros)} ${discord.miembros === 1 ? "miembro" : "miembros"}</span>
                    ${discord.enLinea != null ? `<span class="en-linea"><span class="punto" aria-hidden="true"></span>${numero(discord.enLinea)} en línea</span>` : ""}
                  </p>`
                : ""
            }
          </div>
        </div>
        ${c.discord.texto ? `<p class="texto-seccion">${html(c.discord.texto)}</p>` : ""}
        <a class="boton boton-principal" href="${html(c.discord.invitacion)}" target="_blank" rel="noopener">
          ${marca("discord")}<span>Unirme al servidor</span>
        </a>
      </section>`
    : "";

  const seccionDonaciones = c.donaciones.enlaces.length
    ? `<section class="seccion" aria-labelledby="donaciones-titulo">
        <h2 id="donaciones-titulo" class="titulo-seccion">Donaciones</h2>
        ${c.donaciones.texto ? `<p class="texto-seccion">${html(c.donaciones.texto)}</p>` : ""}
        <div class="donaciones">
          ${c.donaciones.enlaces
            .map(
              (e) => `<a class="boton boton-secundario" href="${html(e.url)}" target="_blank" rel="noopener">${iconoDeEnlace(e, "corazon")}<span>${html(nombreDeEnlace(e))}</span></a>`,
            )
            .join("")}
        </div>
      </section>`
    : "";

  const visibles = Object.entries(c.programas).filter(([id, p]) => p.visible && PROGRAMAS[id]);
  const seccionProgramas = visibles.length
    ? `<section class="seccion" aria-labelledby="programas-titulo">
        <h2 id="programas-titulo" class="titulo-seccion">Programas</h2>
        <div class="programas">
          ${visibles
            .map(([id, p]) => {
              const def = PROGRAMAS[id];
              return `<a class="tarjeta programa" href="${def.ruta}">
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
</head>
<body${admin ? ' class="con-editar"' : ""}>
  <div class="pagina">
    ${portada}
    <main class="contenido">
      ${seccionDiscord}
      ${seccionDonaciones}
      ${seccionProgramas}
    </main>
    <footer class="pie">© ${anio} ${html(c.nombre)}</footer>
  </div>
  ${admin ? `<a class="editar" href="/admin">${lucide("lapiz")}<span>Editar página</span></a>` : ""}
</body>
</html>`;
}
