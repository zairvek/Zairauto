// Piezas que usan varias partes del Worker: cookies, navegadores recordados, respuestas JSON.

export const COOKIE = "marea_dispositivo";
export const COOKIE_VIDA = 400 * 24 * 60 * 60; // el máximo que aceptan los navegadores

export type Dispositivo = { discord_id: string; ultimo_uso: number };

/** El navegador que hace la petición, si ya entró alguna vez con una contraseña. */
export async function dispositivoActual(
  request: Request,
  env: Env,
  ctx: ExecutionContext,
): Promise<Dispositivo | null> {
  const token = leerCookie(request, COOKIE);
  if (!token || !/^[0-9a-f]{64}$/.test(token)) return null;
  const hash = await sha256(token);
  const fila = await env.DB.prepare(
    `SELECT discord_id, ultimo_uso FROM dispositivos WHERE token_hash = ?1 AND revocado = 0`,
  )
    .bind(hash)
    .first<Dispositivo>();
  if (!fila) return null;
  const ahora = Date.now();
  if (ahora - fila.ultimo_uso > 60 * 60 * 1000) {
    ctx.waitUntil(
      env.DB.prepare(`UPDATE dispositivos SET ultimo_uso = ?1 WHERE token_hash = ?2`).bind(ahora, hash).run(),
    );
  }
  return fila;
}

/** Solo las cuentas de Discord en ADMIN_DISCORD_IDS pueden editar la página. */
export function esAdminId(env: Env, discordId: string): boolean {
  const admins = String(env.ADMIN_DISCORD_IDS || "")
    .split(",")
    .map((id) => id.trim())
    .filter(Boolean);
  return admins.includes(discordId);
}

export function esAdmin(env: Env, dispositivo: Dispositivo | null): boolean {
  return dispositivo ? esAdminId(env, dispositivo.discord_id) : false;
}

/** Recuerda este navegador para la cuenta de Discord. Devuelve la cookie que hay que mandar. */
export async function crearDispositivo(request: Request, env: Env, discordId: string): Promise<string> {
  const token = aleatorio(32);
  const ahora = Date.now();
  await env.DB.prepare(
    `INSERT INTO dispositivos (token_hash, discord_id, creado, ultimo_uso, agente)
     VALUES (?1, ?2, ?3, ?3, ?4)`,
  )
    .bind(await sha256(token), discordId, ahora, (request.headers.get("User-Agent") || "").slice(0, 300))
    .run();
  return `${COOKIE}=${token}; Path=/; Max-Age=${COOKIE_VIDA}; HttpOnly; Secure; SameSite=Lax`;
}

export function json(cuerpo: unknown, estado = 200, extra: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(cuerpo), {
    status: estado,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", ...extra },
  });
}

export function leerCookie(request: Request, nombre: string): string | null {
  const cabecera = request.headers.get("Cookie");
  if (!cabecera) return null;
  for (const parte of cabecera.split(";")) {
    const [clave, ...valor] = parte.trim().split("=");
    if (clave === nombre) return valor.join("=");
  }
  return null;
}

export function aleatorio(bytes: number): string {
  return [...crypto.getRandomValues(new Uint8Array(bytes))].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export async function sha256(texto: string): Promise<string> {
  const resumen = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(texto));
  return [...new Uint8Array(resumen)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function hexABytes(hex: string): Uint8Array {
  const limpio = hex.trim();
  const bytes = new Uint8Array(limpio.length / 2);
  for (let i = 0; i < bytes.length; i++) bytes[i] = parseInt(limpio.slice(i * 2, i * 2 + 2), 16);
  return bytes;
}

/** Escapa texto para meterlo en HTML (contenido o atributos). */
export function html(texto: unknown): string {
  return String(texto ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}
