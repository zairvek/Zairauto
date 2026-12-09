// Entrar con Discord. No necesita el secreto de la app: Discord devuelve un permiso de corta
// vida a /entrar, y aquí se le pregunta a Discord de qué app es y de quién es antes de aceptarlo.

import { crearDispositivo, esAdminId, json, leerCookie, aleatorio } from "./comun";

const COOKIE_ESTADO = "marea_estado";
// Los mismos tres permisos que piden otros bots: tu nombre y foto, en qué servidores estás
// y unirte a un servidor. El último sirve para meter a la persona a tu servidor si no está.
const ALCANCES = "identify guilds guilds.join";

/** GET /entrar/discord?volver=marea|admin: manda a la pantalla de permiso de Discord. */
export function irADiscord(env: Env, url: URL): Response {
  const volver = url.searchParams.get("volver") === "admin" ? "admin" : "marea";
  // El estado viaja a Discord y de vuelta; tiene que coincidir con la cookie para aceptar la entrada.
  const estado = `${aleatorio(16)}.${volver}`;
  const destino = new URL("https://discord.com/oauth2/authorize");
  destino.search = new URLSearchParams({
    client_id: env.DISCORD_APP_ID,
    response_type: "token",
    redirect_uri: `${url.origin}/entrar`,
    scope: ALCANCES,
    state: estado,
    prompt: "none",
  }).toString();
  return new Response(null, {
    status: 302,
    headers: {
      Location: destino.toString(),
      "Set-Cookie": `${COOKIE_ESTADO}=${estado}; Path=/; Max-Age=600; HttpOnly; Secure; SameSite=Lax`,
      "Cache-Control": "no-store",
    },
  });
}

type Respuesta = { estado: number; datos: unknown };

async function preguntarADiscord(ruta: string, autorizacion: string, init: RequestInit = {}): Promise<Respuesta> {
  try {
    const respuesta = await fetch(`https://discord.com/api/v10${ruta}`, {
      ...init,
      headers: {
        Authorization: autorizacion,
        "User-Agent": "Zair-pagina (Cloudflare Worker)",
        ...(init.body ? { "Content-Type": "application/json" } : {}),
      },
    });
    const texto = await respuesta.text();
    if (!respuesta.ok) console.warn(`Discord respondió ${respuesta.status} a ${ruta}`);
    let datos: unknown = null;
    try {
      datos = respuesta.ok && texto ? JSON.parse(texto) : null;
    } catch {
      // respuesta sin JSON
    }
    return { estado: respuesta.status, datos };
  } catch (error) {
    console.warn(`No se pudo llegar a Discord: ${error}`);
    return { estado: 0, datos: null };
  }
}

const estaOcupado = (r: Respuesta) => r.estado === 429 || r.estado === 0 || r.estado >= 500;

type Union = "dentro" | "fuera" | "bloqueado" | "ocupado";

/**
 * Deja a la persona dentro del servidor. Con la clave del bot (DISCORD_BOT_TOKEN) la mete si no está;
 * sin ella, solo revisa si ya está.
 */
async function unirAlServidor(env: Env, token: string, usuarioId: string): Promise<Union> {
  const servidor = env.DISCORD_SERVIDOR;
  const claveBot = (env as { DISCORD_BOT_TOKEN?: string }).DISCORD_BOT_TOKEN;
  if (claveBot) {
    const union = await preguntarADiscord(`/guilds/${servidor}/members/${usuarioId}`, `Bot ${claveBot}`, {
      method: "PUT",
      body: JSON.stringify({ access_token: token }),
    });
    // 201: la acaba de meter. 204: ya estaba.
    if (union.estado === 201 || union.estado === 204) return "dentro";
    if (estaOcupado(union)) return "ocupado";
    // 403: está baneada o el bot no puede invitar. Cualquier otra cosa: se revisa como si no hubiera clave.
    if (union.estado === 403) return "bloqueado";
  }
  const servidores = await preguntarADiscord("/users/@me/guilds", `Bearer ${token}`);
  if (estaOcupado(servidores)) return "ocupado";
  const lista = Array.isArray(servidores.datos) ? (servidores.datos as { id?: string }[]) : [];
  return lista.some((s) => s.id === servidor) ? "dentro" : "fuera";
}

const OCUPADO = "Discord está ocupado. Espera un momento y prueba otra vez, o usa una contraseña de /codigo";

/** POST /api/entrar-discord { token, estado }: revisa el permiso y deja este navegador recordado. */
export async function entrarConDiscord(request: Request, env: Env): Promise<Response> {
  const borrarEstado = `${COOKIE_ESTADO}=; Path=/; Max-Age=0; HttpOnly; Secure; SameSite=Lax`;
  const fallo = (error: string, codigo: number) => json({ error }, codigo, { "Set-Cookie": borrarEstado });

  let token = "";
  let estado = "";
  try {
    const cuerpo = (await request.json()) as { token?: unknown; estado?: unknown };
    token = String(cuerpo.token ?? "");
    estado = String(cuerpo.estado ?? "");
  } catch {
    // cuerpo vacío o mal formado
  }

  const esperado = leerCookie(request, COOKIE_ESTADO);
  if (!esperado || estado !== esperado) return fallo("La entrada con Discord venció. Prueba otra vez", 400);
  if (!/^[A-Za-z0-9._~-]{10,200}$/.test(token)) return fallo("Discord no mandó un permiso válido", 400);

  // ¿Este permiso es de nuestra app? Sin esto, un permiso sacado en otra página serviría aquí.
  const yo = await preguntarADiscord("/oauth2/@me", `Bearer ${token}`);
  if (estaOcupado(yo)) return fallo(OCUPADO, 503);
  const datos = (yo.datos ?? {}) as { application?: { id?: string }; user?: { id?: string } };
  const app = datos.application;
  const usuario = datos.user;
  if (!app || app.id !== env.DISCORD_APP_ID || !usuario?.id || !/^\d+$/.test(usuario.id)) {
    return fallo("Discord no confirmó tu cuenta. Prueba otra vez", 401);
  }

  // Solo entra quien está en el servidor, igual que con /codigo. Si no está, el bot lo mete.
  if (env.DISCORD_SERVIDOR && !esAdminId(env, usuario.id)) {
    const union = await unirAlServidor(env, token, usuario.id);
    if (union === "ocupado") return fallo(OCUPADO, 503);
    if (union === "bloqueado") return fallo("No se pudo unirte al servidor de Discord", 403);
    if (union === "fuera") return fallo("Para entrar tienes que estar en el servidor de Discord", 403);
  }

  const respuesta = json({ dentro: true });
  respuesta.headers.append("Set-Cookie", await crearDispositivo(request, env, usuario.id));
  respuesta.headers.append("Set-Cookie", borrarEstado);
  return respuesta;
}
