// Servicio intermedio de ZairCut (plantilla para Cloudflare Workers).
// Guarda las claves de los proveedores como secretos del Worker, nunca en la APK.
//
// Protocolo que usa la app (RemoteAi.proxyJob):
//   POST /v1/jobs            {op, params, inputs:[{name, mime, base64}]}  -> {jobId}
//   GET  /v1/jobs/{jobId}    -> {status: queued|running|done|error, progress, error?, outputs:[{url, mime}]}
//   DELETE /v1/assets/{id}   -> borra el trabajo y sus archivos
// Autenticación: cabecera "Authorization: Bearer <ACCESS_TOKEN>" (secreto ACCESS_TOKEN).
//
// Secretos necesarios (wrangler secret put …): ACCESS_TOKEN, y los de los proveedores que uses:
//   GEMINI_KEY (Veo), ELEVENLABS_KEY, FAL_KEY.
// Almacenamiento: un bucket R2 enlazado como JOBS (trabajos y resultados).
// Esta plantilla es un punto de partida: revisa límites, costos y términos de cada proveedor.

const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { "content-type": "application/json" } });

export default {
  async fetch(req, env, ctx) {
    const url = new URL(req.url);
    if ((req.headers.get("authorization") || "") !== `Bearer ${env.ACCESS_TOKEN}`) return json({ error: "no autorizado" }, 401);

    if (req.method === "POST" && url.pathname === "/v1/jobs") {
      const body = await req.json();
      const jobId = crypto.randomUUID();
      await env.JOBS.put(`${jobId}/job.json`, JSON.stringify({ status: "queued", op: body.op, created: Date.now() }));
      ctx.waitUntil(run(env, jobId, body, url.origin));
      return json({ jobId });
    }
    const m = url.pathname.match(/^\/v1\/jobs\/([\w-]+)$/);
    if (req.method === "GET" && m) {
      const o = await env.JOBS.get(`${m[1]}/job.json`);
      return o ? new Response(o.body, { headers: { "content-type": "application/json" } }) : json({ error: "no existe" }, 404);
    }
    const f = url.pathname.match(/^\/v1\/files\/([\w-]+)\/(.+)$/);
    if (req.method === "GET" && f) {
      const o = await env.JOBS.get(`${f[1]}/${f[2]}`);
      return o ? new Response(o.body, { headers: { "content-type": o.httpMetadata?.contentType || "application/octet-stream" } }) : json({ error: "no existe" }, 404);
    }
    const d = url.pathname.match(/^\/v1\/assets\/([\w-]+)$/);
    if (req.method === "DELETE" && d) {
      const list = await env.JOBS.list({ prefix: `${d[1]}/` });
      await Promise.all(list.objects.map((o) => env.JOBS.delete(o.key)));
      return json({ deleted: list.objects.length });
    }
    return json({ error: "ruta no encontrada" }, 404);
  },
};

async function setStatus(env, id, s) { await env.JOBS.put(`${id}/job.json`, JSON.stringify(s)); }

async function run(env, id, body, origin) {
  try {
    await setStatus(env, id, { status: "running", progress: -1 });
    const p = body.params || {};
    let bytes, mime;
    switch (body.op) {
      case "SOUND_EFFECT":
      case "MUSIC":
      case "TTS_CLONED": {
        const endpoint = body.op === "SOUND_EFFECT" ? "sound-generation" : body.op === "MUSIC" ? "music" : `text-to-speech/${p.voiceId}`;
        const payload = body.op === "SOUND_EFFECT" ? { text: p.prompt, duration_seconds: p.seconds || undefined }
          : body.op === "MUSIC" ? { prompt: p.prompt, music_length_ms: p.lengthMs } : { text: p.text, model_id: "eleven_multilingual_v2" };
        const r = await fetch(`https://api.elevenlabs.io/v1/${endpoint}`, { method: "POST", headers: { "xi-api-key": env.ELEVENLABS_KEY, "content-type": "application/json", accept: "audio/mpeg" }, body: JSON.stringify(payload) });
        if (!r.ok) throw new Error(`ElevenLabs ${r.status}: ${await r.text()}`);
        bytes = await r.arrayBuffer(); mime = "audio/mpeg"; break;
      }
      case "TEXT_TO_VIDEO":
      case "IMAGE_TO_VIDEO": {
        const model = p.model || "veo-3.0-generate-001";
        const instance = { prompt: p.prompt };
        if (body.inputs?.[0]) instance.image = { bytesBase64Encoded: body.inputs[0].base64, mimeType: body.inputs[0].mime };
        const start = await fetch(`https://generativelanguage.googleapis.com/v1beta/models/${model}:predictLongRunning`, { method: "POST", headers: { "x-goog-api-key": env.GEMINI_KEY, "content-type": "application/json" }, body: JSON.stringify({ instances: [instance], parameters: { aspectRatio: p.aspect || "16:9", durationSeconds: p.duration || 8 } }) });
        if (!start.ok) throw new Error(`Veo ${start.status}: ${await start.text()}`);
        let op = await start.json();
        for (let i = 0; i < 60 && !op.done; i++) {
          await new Promise((res) => setTimeout(res, 10000));
          op = await (await fetch(`https://generativelanguage.googleapis.com/v1beta/${op.name}`, { headers: { "x-goog-api-key": env.GEMINI_KEY } })).json();
          await setStatus(env, id, { status: "running", progress: Math.min(0.95, i / 30) });
        }
        if (!op.done) throw new Error("Tiempo de espera agotado");
        if (op.error) throw new Error(op.error.message);
        const uri = op.response.generateVideoResponse.generatedSamples[0].video.uri;
        const v = await fetch(uri, { headers: { "x-goog-api-key": env.GEMINI_KEY } });
        bytes = await v.arrayBuffer(); mime = "video/mp4"; break;
      }
      default: {
        // Cualquier otra operación se envía a un modelo de fal.ai indicado en params.model.
        const input = JSON.parse(p.input || "{}");
        if (p.prompt) input.prompt = p.prompt;
        (body.inputs || []).forEach((f, i) => { input[i === 0 ? (f.mime.startsWith("video") ? "video_url" : "image_url") : `file_${i}`] = `data:${f.mime};base64,${f.base64}`; });
        const sub = await (await fetch(`https://queue.fal.run/${p.model}`, { method: "POST", headers: { authorization: `Key ${env.FAL_KEY}`, "content-type": "application/json" }, body: JSON.stringify(input) })).json();
        let st;
        do { await new Promise((res) => setTimeout(res, 5000)); st = await (await fetch(sub.status_url, { headers: { authorization: `Key ${env.FAL_KEY}` } })).json(); } while (st.status !== "COMPLETED");
        const out = await (await fetch(sub.response_url, { headers: { authorization: `Key ${env.FAL_KEY}` } })).json();
        const find = (o) => (o && typeof o === "object") ? (typeof o.url === "string" ? o.url : Object.values(o).map(find).find(Boolean)) : null;
        const r = await fetch(find(out)); bytes = await r.arrayBuffer(); mime = r.headers.get("content-type") || "application/octet-stream";
      }
    }
    const name = mime.startsWith("audio") ? "out.mp3" : mime.startsWith("image") ? "out.png" : "out.mp4";
    await env.JOBS.put(`${id}/${name}`, bytes, { httpMetadata: { contentType: mime } });
    await setStatus(env, id, { status: "done", progress: 1, outputs: [{ url: `${origin}/v1/files/${id}/${name}`, mime }] });
  } catch (e) {
    await setStatus(env, id, { status: "error", error: String(e.message || e) });
  }
}
