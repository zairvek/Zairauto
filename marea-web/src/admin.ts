// API del panel de administración (/admin) y las imágenes que se suben desde ahí.

import { aleatorio, dispositivoActual, esAdmin, json } from "./comun";
import { type Contenido, guardarContenido, leerContenido, validarContenido } from "./contenido";

const TIPOS_IMAGEN: Record<string, string> = { "image/webp": "webp", "image/jpeg": "jpg", "image/png": "png" };
const IMAGEN_MAXIMA = 3 * 1024 * 1024;

export async function apiAdmin(request: Request, env: Env, ctx: ExecutionContext, url: URL): Promise<Response> {
  const dispositivo = await dispositivoActual(request, env, ctx);
  if (!dispositivo) return json({ error: "Necesitas la contraseña para entrar" }, 401);
  if (!esAdmin(env, dispositivo)) return json({ error: "Esta cuenta no puede editar la página" }, 403);

  // Los cambios solo pueden venir de esta misma página.
  if (request.method !== "GET" && request.headers.get("Origin") !== url.origin) {
    return json({ error: "Origen no permitido" }, 403);
  }

  if (url.pathname === "/api/admin/contenido") {
    if (request.method === "GET") return json({ contenido: await leerContenido(env) });
    if (request.method === "PUT") return guardar(request, env, ctx);
  }

  if (url.pathname === "/api/admin/imagen" && request.method === "POST") return subirImagen(request, env, url);

  return json({ error: "No existe" }, 404);
}

async function guardar(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const cuerpo = await request.text();
  if (cuerpo.length > 50_000) return json({ error: "Demasiado texto" }, 413);
  let entrada: unknown;
  try {
    entrada = JSON.parse(cuerpo);
  } catch {
    return json({ error: "Datos mal formados" }, 400);
  }
  const resultado = validarContenido(entrada);
  if ("error" in resultado) return json({ error: resultado.error }, 400);

  // Una imagen que se sube y se guarda queda en uso; las demás se borran después.
  for (const clave of [resultado.contenido.foto, resultado.contenido.banner]) {
    if (clave && !(await env.IMAGENES.head(clave))) {
      return json({ error: "Una de las imágenes ya no existe. Vuelve a subirla" }, 400);
    }
  }

  await guardarContenido(env, resultado.contenido);
  ctx.waitUntil(borrarImagenesSinUso(env, resultado.contenido));
  return json({ contenido: resultado.contenido });
}

async function subirImagen(request: Request, env: Env, url: URL): Promise<Response> {
  const tipo = url.searchParams.get("tipo");
  if (tipo !== "foto" && tipo !== "banner") return json({ error: "Tipo de imagen desconocido" }, 400);
  const formato = TIPOS_IMAGEN[(request.headers.get("Content-Type") || "").split(";")[0].trim()];
  if (!formato) return json({ error: "La imagen debe ser WEBP, JPG o PNG" }, 415);
  const datos = await request.arrayBuffer();
  if (datos.byteLength === 0) return json({ error: "La imagen está vacía" }, 400);
  if (datos.byteLength > IMAGEN_MAXIMA) return json({ error: "La imagen pesa más de 3 MB" }, 413);

  const clave = `${tipo}-${aleatorio(8)}.${formato}`;
  await env.IMAGENES.put(clave, datos, {
    httpMetadata: { contentType: request.headers.get("Content-Type")!.split(";")[0].trim() },
  });
  return json({ clave });
}

/** Borra fotos y banners viejos que ya no usa la página (con una hora de margen por si se está editando). */
async function borrarImagenesSinUso(env: Env, contenido: Contenido) {
  const enUso = new Set([contenido.foto, contenido.banner].filter(Boolean));
  const hace1h = Date.now() - 60 * 60 * 1000;
  const lista = await env.IMAGENES.list({ limit: 200 });
  const sobran = lista.objects
    .filter((o) => !enUso.has(o.key) && o.uploaded.getTime() < hace1h)
    .map((o) => o.key);
  if (sobran.length) await env.IMAGENES.delete(sobran);
}

/** GET /img/<clave>: las imágenes de la página, guardadas en R2. */
export async function imagen(env: Env, clave: string): Promise<Response> {
  if (!/^(foto|banner)-[0-9a-f]{16}\.(webp|jpg|png)$/.test(clave)) return new Response("No existe", { status: 404 });
  const objeto = await env.IMAGENES.get(clave);
  if (!objeto) return new Response("No existe", { status: 404 });
  return new Response(objeto.body, {
    headers: {
      "Content-Type": objeto.httpMetadata?.contentType || "application/octet-stream",
      // Cada imagen nueva tiene otro nombre, así que se puede guardar para siempre.
      "Cache-Control": "public, max-age=31536000, immutable",
      "X-Content-Type-Options": "nosniff",
    },
  });
}
