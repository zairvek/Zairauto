// Lo que se edita desde /admin y se muestra en la página de inicio.

export type Enlace = { nombre: string; url: string };

export type Programa = {
  visible: boolean;
  nombre: string;
  descripcion: string;
};

export type Contenido = {
  nombre: string;
  sobreMi: string;
  foto: string | null; // clave de la imagen en R2
  banner: string | null;
  redes: Enlace[];
  discord: { invitacion: string; texto: string };
  donaciones: { texto: string; enlaces: Enlace[] };
  programas: Record<string, Programa>;
};

/** Programas que existen en el sitio. Para agregar uno nuevo, se suma aquí y su ruta en index.ts. */
export const PROGRAMAS: Record<string, { ruta: string; conContrasena: boolean; porDefecto: Programa }> = {
  marea: {
    ruta: "/marea",
    conContrasena: true,
    porDefecto: { visible: true, nombre: "Marea", descripcion: "" },
  },
};

export const CONTENIDO_INICIAL: Contenido = {
  nombre: "Zair",
  sobreMi: "",
  foto: null,
  banner: null,
  redes: [],
  discord: { invitacion: "", texto: "" },
  donaciones: { texto: "", enlaces: [] },
  programas: Object.fromEntries(Object.entries(PROGRAMAS).map(([id, p]) => [id, { ...p.porDefecto }])),
};

const CLAVE = "inicio";

export async function leerContenido(env: Env): Promise<Contenido> {
  const fila = await env.DB.prepare(`SELECT valor FROM contenido WHERE clave = ?1`).bind(CLAVE).first<{ valor: string }>();
  if (!fila) return structuredClone(CONTENIDO_INICIAL);
  try {
    // Se vuelve a validar para que lo guardado siempre tenga la forma actual (por ejemplo, programas nuevos).
    const resultado = validarContenido(JSON.parse(fila.valor));
    return "contenido" in resultado ? resultado.contenido : structuredClone(CONTENIDO_INICIAL);
  } catch {
    return structuredClone(CONTENIDO_INICIAL);
  }
}

export async function guardarContenido(env: Env, contenido: Contenido): Promise<void> {
  await env.DB.prepare(
    `INSERT INTO contenido (clave, valor, actualizado) VALUES (?1, ?2, ?3)
     ON CONFLICT (clave) DO UPDATE SET valor = excluded.valor, actualizado = excluded.actualizado`,
  )
    .bind(CLAVE, JSON.stringify(contenido), Date.now())
    .run();
}

// ---------------------------------------------------------------- Validación

const texto = (valor: unknown, maximo: number) =>
  typeof valor === "string" ? valor.replace(/\r\n/g, "\n").trim().slice(0, maximo) : "";

/** Acepta solo enlaces http(s) completos. Devuelve el enlace limpio o "" si no sirve. */
export function enlaceValido(valor: unknown): string {
  const crudo = texto(valor, 500);
  if (!crudo) return "";
  const conEsquema = /^[a-z][a-z0-9+.-]*:/i.test(crudo) ? crudo : `https://${crudo}`;
  try {
    const url = new URL(conEsquema);
    if (url.protocol !== "https:" && url.protocol !== "http:") return "";
    if (!url.hostname.includes(".")) return "";
    return url.toString();
  } catch {
    return "";
  }
}

/** Código de una invitación de Discord (discord.gg/abc o discord.com/invite/abc). */
export function codigoInvitacion(enlace: string): string | null {
  try {
    const url = new URL(enlace);
    const host = url.hostname.replace(/^www\./, "");
    const partes = url.pathname.split("/").filter(Boolean);
    let codigo: string | undefined;
    if (host === "discord.gg") codigo = partes[0];
    else if ((host === "discord.com" || host === "discordapp.com") && partes[0] === "invite") codigo = partes[1];
    return codigo && /^[A-Za-z0-9-]{2,32}$/.test(codigo) ? codigo : null;
  } catch {
    return null;
  }
}

const claveImagen = (valor: unknown) =>
  typeof valor === "string" && /^(foto|banner)-[0-9a-f]{16}\.(webp|jpg|png)$/.test(valor) ? valor : null;

function enlaces(valor: unknown, maximo: number): Enlace[] {
  if (!Array.isArray(valor)) return [];
  return valor
    .slice(0, maximo)
    .map((e) => ({ nombre: texto((e as Enlace)?.nombre, 40), url: enlaceValido((e as Enlace)?.url) }))
    .filter((e) => e.url);
}

export function validarContenido(entrada: unknown): { contenido: Contenido } | { error: string } {
  if (!entrada || typeof entrada !== "object") return { error: "Datos vacíos" };
  const e = entrada as Partial<Contenido> & Record<string, unknown>;

  const invitacion = enlaceValido(e.discord?.invitacion);
  if (invitacion && !codigoInvitacion(invitacion)) {
    return { error: "El enlace de Discord debe ser una invitación, por ejemplo https://discord.gg/abc123" };
  }

  const programas: Record<string, Programa> = {};
  for (const [id, definicion] of Object.entries(PROGRAMAS)) {
    const p = (e.programas as Record<string, Partial<Programa>> | undefined)?.[id] ?? {};
    programas[id] = {
      visible: typeof p.visible === "boolean" ? p.visible : definicion.porDefecto.visible,
      nombre: texto(p.nombre, 40) || definicion.porDefecto.nombre,
      descripcion: texto(p.descripcion, 160),
    };
  }

  return {
    contenido: {
      nombre: texto(e.nombre, 60) || CONTENIDO_INICIAL.nombre,
      sobreMi: texto(e.sobreMi, 600),
      foto: claveImagen(e.foto),
      banner: claveImagen(e.banner),
      redes: enlaces(e.redes, 12),
      discord: { invitacion, texto: texto(e.discord?.texto, 200) },
      donaciones: { texto: texto(e.donaciones?.texto, 400), enlaces: enlaces(e.donaciones?.enlaces, 6) },
      programas,
    },
  };
}
