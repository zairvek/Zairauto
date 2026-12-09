// Entrar con Discord. No necesita el secreto de la app: Discord devuelve un permiso de corta
// vida a /entrar, y aquí se le pregunta a Discord de qué app es y de quién es antes de aceptarlo.

import { crearDispositivo, esAdminId, json, leerCookie, aleatorio } from "./comun";

const COOKIE_ESTADO = "marea_estado";
const ALCANCES = "identify guilds.members.read";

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

type Respuesta = { estado: number; datos: Record<string, unknown> | null };

async function preguntarComo(token: string, ruta: string): Promise<Respuesta> {
  try {
    const respuesta = await fetch(`https://discord.com/api/v10${ruta}`, {
      headers: { Authorization: `Bearer ${token}`, "User-Agent": "Zair-pagina (Cloudflare Worker)" },
    });
    const datos = respuesta.ok ? ((await respuesta.json()) as Record<string, unknown>) : null;
    if (!respuesta.ok) console.warn(`Discord respondió ${respuesta.status} a ${ruta}`);
    return { estado: respuesta.status, datos };
  } catch (error) {
    console.warn(`No se pudo llegar a Discord: ${error}`);
    return { estado: 0, datos: null };
  }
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
  const yo = await preguntarComo(token, "/oauth2/@me");
  if (yo.estado === 429 || yo.estado === 0 || yo.estado >= 500) return fallo(OCUPADO, 503);
  const app = yo.datos?.application as { id?: string } | undefined;
  const usuario = yo.datos?.user as { id?: string } | undefined;
  if (!app || app.id !== env.DISCORD_APP_ID || !usuario?.id || !/^\d+$/.test(usuario.id)) {
    return fallo("Discord no confirmó tu cuenta. Prueba otra vez", 401);
  }

  // Solo entra quien está en el servidor, igual que con /codigo.
  if (env.DISCORD_SERVIDOR && !esAdminId(env, usuario.id)) {
    const miembro = await preguntarComo(token, `/users/@me/guilds/${env.DISCORD_SERVIDOR}/member`);
    if (miembro.estado === 429 || miembro.estado === 0 || miembro.estado >= 500) return fallo(OCUPADO, 503);
    if (!miembro.datos) return fallo("Para entrar tienes que estar en el servidor de Discord", 403);
  }

  const respuesta = json({ dentro: true });
  respuesta.headers.append("Set-Cookie", await crearDispositivo(request, env, usuario.id));
  respuesta.headers.append("Set-Cookie", borrarEstado);
  return respuesta;
}
