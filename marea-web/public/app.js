"use strict";

const $ = (id) => document.getElementById(id);

const vistas = { cargando: $("cargando"), acceso: $("acceso"), descarga: $("descarga") };
let videoActual = null; // { url, info }

function mostrar(nombre) {
  for (const [clave, vista] of Object.entries(vistas)) vista.hidden = clave !== nombre;
}

async function pedir(ruta, opciones = {}) {
  const respuesta = await fetch(ruta, {
    credentials: "same-origin",
    ...opciones,
    headers: { "Content-Type": "application/json", ...(opciones.headers || {}) },
  });
  let datos = {};
  try {
    datos = await respuesta.json();
  } catch {
    // respuesta sin JSON
  }
  if (respuesta.status === 401) {
    mostrar("acceso");
    throw new Error(datos.error || "Necesitas un código para entrar");
  }
  if (!respuesta.ok) throw new Error(datos.error || "Algo falló. Prueba otra vez");
  return datos;
}

function aviso(elemento, texto, esError = false) {
  elemento.textContent = texto || "";
  elemento.hidden = !texto;
  elemento.classList.toggle("es-error", esError);
}

// ------------------------------------------------------------ Inicio

async function iniciar() {
  try {
    const yo = await pedir("/api/yo");
    if (yo.invitacion) {
      $("ir-discord").href = yo.invitacion;
      $("ir-discord").hidden = false;
    }
    mostrar(yo.dentro ? "descarga" : "acceso");
    if (yo.dentro) {
      const desdeEnlace = new URLSearchParams(location.search).get("url");
      if (desdeEnlace) {
        $("enlace").value = desdeEnlace;
        buscar();
      }
    }
  } catch {
    mostrar("acceso");
  }
}

// ------------------------------------------------------------ Código de acceso

$("codigo").addEventListener("input", (evento) => {
  const limpio = evento.target.value.toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, 8);
  evento.target.value = limpio.length > 4 ? `${limpio.slice(0, 4)}-${limpio.slice(4)}` : limpio;
  aviso($("error-codigo"), "");
});

$("form-codigo").addEventListener("submit", async (evento) => {
  evento.preventDefault();
  const boton = evento.submitter || evento.target.querySelector("button");
  const codigo = $("codigo").value;
  if (codigo.replace(/[^A-Z0-9]/gi, "").length !== 8) {
    aviso($("error-codigo"), "El código tiene 8 letras y números", true);
    return;
  }
  boton.disabled = true;
  try {
    await pedir("/api/canjear", { method: "POST", body: JSON.stringify({ codigo }) });
    $("codigo").value = "";
    mostrar("descarga");
    $("enlace").focus();
  } catch (error) {
    aviso($("error-codigo"), error.message, true);
  } finally {
    boton.disabled = false;
  }
});

// ------------------------------------------------------------ Buscar el video

if (!navigator.clipboard || !navigator.clipboard.readText) $("pegar").hidden = true;

$("pegar").addEventListener("click", async () => {
  try {
    const texto = (await navigator.clipboard.readText()).trim();
    if (texto) {
      $("enlace").value = texto;
      buscar();
    }
  } catch {
    $("enlace").focus();
  }
});

$("form-enlace").addEventListener("submit", (evento) => {
  evento.preventDefault();
  buscar();
});

async function buscar() {
  const url = $("enlace").value.trim();
  if (!/^https?:\/\/\S+$/i.test(url)) {
    aviso($("estado-busqueda"), "Pega un enlace que empiece con http:// o https://", true);
    return;
  }
  const boton = $("buscar");
  boton.disabled = true;
  $("resultado").hidden = true;
  aviso($("estado-busqueda"), "Buscando el video…");
  try {
    const info = await pedir("/api/info", { method: "POST", body: JSON.stringify({ url }) });
    videoActual = { url, info };
    pintarResultado(info);
    aviso($("estado-busqueda"), "");
  } catch (error) {
    aviso($("estado-busqueda"), error.message, true);
  } finally {
    boton.disabled = false;
  }
}

function duracionLegible(segundos) {
  if (!segundos) return "";
  const s = Math.round(segundos);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = String(s % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${r}` : `${m}:${r}`;
}

function pintarResultado(info) {
  $("res-titulo").textContent = info.titulo;
  $("res-meta").textContent = [info.autor, info.sitio].filter(Boolean).join(" · ");

  const img = $("miniatura");
  $("miniatura-caja").hidden = !info.miniatura;
  if (info.miniatura) {
    img.onerror = () => { $("miniatura-caja").hidden = true; };
    img.src = info.miniatura;
  }
  const duracion = duracionLegible(info.duracion);
  $("duracion").textContent = duracion;
  $("duracion").hidden = !duracion;

  // Opciones de tipo y calidad
  const radioVideo = document.querySelector('input[name="tipo"][value="video"]');
  const radioAudio = document.querySelector('input[name="tipo"][value="audio"]');
  radioVideo.disabled = !info.tieneVideo;
  radioVideo.closest(".segmento").hidden = !info.tieneVideo;
  (info.tieneVideo ? radioVideo : radioAudio).checked = true;

  const contenedor = $("calidades");
  contenedor.textContent = "";
  const calidades = info.calidades || [];
  calidades.forEach((altura, i) => {
    const etiqueta = document.createElement("label");
    etiqueta.className = "calidad";
    const entrada = document.createElement("input");
    entrada.type = "radio";
    entrada.name = "calidad";
    entrada.value = String(altura);
    // Por defecto 1080 si existe; si no, la más alta.
    entrada.checked = altura === 1080 || (i === 0 && !calidades.includes(1080));
    const texto = document.createElement("span");
    texto.textContent = `${altura}p`;
    etiqueta.append(entrada, texto);
    contenedor.append(etiqueta);
  });
  actualizarCalidad();

  aviso($("estado-descarga"), "");
  $("preparando").hidden = true;
  $("descargar").hidden = false;
  $("resultado").hidden = false;
}

function actualizarCalidad() {
  const esAudio = document.querySelector('input[name="tipo"]:checked')?.value === "audio";
  $("grupo-calidad").hidden = esAudio || !$("calidades").children.length;
}

document.querySelectorAll('input[name="tipo"]').forEach((radio) => radio.addEventListener("change", actualizarCalidad));

// ------------------------------------------------------------ Descargar

$("descargar").addEventListener("click", async () => {
  if (!videoActual) return;
  const tipo = document.querySelector('input[name="tipo"]:checked')?.value || "video";
  const calidad = Number(document.querySelector('input[name="calidad"]:checked')?.value) || null;

  $("descargar").hidden = true;
  $("preparando").hidden = false;
  aviso($("estado-descarga"), "");
  try {
    const listo = await pedir("/api/preparar", {
      method: "POST",
      body: JSON.stringify({ url: videoActual.url, tipo, calidad }),
    });
    const enlace = document.createElement("a");
    enlace.href = `/api/archivo/${listo.id}`;
    enlace.download = listo.nombre;
    document.body.append(enlace);
    enlace.click();
    enlace.remove();
    aviso($("estado-descarga"), `Listo: ${listo.nombre} (${tamanoLegible(listo.tamano)})`);
  } catch (error) {
    aviso($("estado-descarga"), error.message, true);
  } finally {
    $("preparando").hidden = true;
    $("descargar").hidden = false;
  }
});

function tamanoLegible(bytes) {
  if (!bytes) return "0 MB";
  const mb = bytes / (1024 * 1024);
  return mb >= 1024 ? `${(mb / 1024).toFixed(1)} GB` : `${mb.toFixed(mb < 10 ? 1 : 0)} MB`;
}

iniciar();
