"use strict";

const $ = (id) => document.getElementById(id);
const vistas = ["cargando", "acceso", "sin-permiso", "editor"];

let actual = null; // contenido tal como está en el formulario
let hayCambios = false;

function mostrar(nombre) {
  for (const v of vistas) $(v).hidden = v !== nombre;
  $("barra-guardar").hidden = nombre !== "editor";
}

async function pedir(ruta, opciones = {}) {
  const respuesta = await fetch(ruta, { credentials: "same-origin", ...opciones });
  let datos = {};
  try {
    datos = await respuesta.json();
  } catch {
    // sin JSON
  }
  if (respuesta.status === 401) {
    mostrar("acceso");
    throw new Error(datos.error || "Necesitas la contraseña para entrar");
  }
  if (respuesta.status === 403 && !opciones.method) {
    mostrar("sin-permiso");
    throw new Error(datos.error || "Esta cuenta no puede editar la página");
  }
  if (!respuesta.ok) throw new Error(datos.error || "Algo falló. Prueba otra vez");
  return datos;
}

function estado(texto, esError = false) {
  $("estado").textContent = texto;
  $("estado").classList.toggle("es-error", esError);
}

function marcarCambios() {
  hayCambios = true;
  $("guardar").disabled = false;
  estado("Cambios sin guardar");
}

window.addEventListener("beforeunload", (evento) => {
  if (hayCambios) evento.preventDefault();
});

// ------------------------------------------------------------ Inicio

async function iniciar() {
  try {
    const yo = await pedir("/api/yo");
    if (!yo.dentro) return mostrar("acceso");
    if (!yo.admin) return mostrar("sin-permiso");
    const { contenido } = await pedir("/api/admin/contenido");
    llenar(contenido);
    mostrar("editor");
    estado("");
  } catch (error) {
    if (!$("acceso").hidden || !$("sin-permiso").hidden) return;
    mostrar("acceso");
    $("error-codigo").textContent = error.message;
    $("error-codigo").hidden = false;
  }
}

// ------------------------------------------------------------ Contraseña

const campoCodigo = casillas($("codigo"));

$("codigo").addEventListener("input", () => {
  $("error-codigo").hidden = true;
});

$("form-codigo").addEventListener("submit", async (evento) => {
  evento.preventDefault();
  const boton = evento.target.querySelector("button");
  if ($("codigo").value.length !== 8) {
    campoCodigo.error();
    $("error-codigo").textContent = "La contraseña tiene 8 letras y números";
    $("error-codigo").hidden = false;
    $("codigo").focus();
    return;
  }
  boton.disabled = true;
  try {
    await pedir("/api/canjear", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ codigo: $("codigo").value }),
    });
    campoCodigo.vaciar();
    await iniciar();
  } catch (error) {
    campoCodigo.error();
    $("error-codigo").textContent = error.message;
    $("error-codigo").hidden = false;
  } finally {
    boton.disabled = false;
  }
});

// ------------------------------------------------------------ Llenar el formulario

function llenar(contenido) {
  actual = structuredClone(contenido);
  $("nombre").value = contenido.nombre;
  $("sobre-mi").value = contenido.sobreMi;
  $("discord-invitacion").value = contenido.discord.invitacion;
  $("discord-texto").value = contenido.discord.texto;
  $("donaciones-texto").value = contenido.donaciones.texto;
  pintarImagen("foto", contenido.foto);
  pintarImagen("banner", contenido.banner);
  pintarLista("lista-redes", contenido.redes);
  pintarLista("lista-donaciones", contenido.donaciones.enlaces);
  pintarProgramas(contenido.programas);
  hayCambios = false;
  $("guardar").disabled = true;
}

function pintarImagen(tipo, clave) {
  const img = $(`img-${tipo}`);
  img.hidden = !clave;
  if (clave) img.src = `/img/${clave}`;
  else img.removeAttribute("src");
  $(`quitar-${tipo}`).hidden = !clave;
}

function filaEnlace(enlace = { nombre: "", url: "" }) {
  const fila = $("plantilla-red").content.firstElementChild.cloneNode(true);
  fila.querySelector('[data-campo="url"]').value = enlace.url;
  fila.querySelector('[data-campo="nombre"]').value = enlace.nombre;
  fila.querySelector(".boton-quitar").addEventListener("click", () => {
    fila.remove();
    marcarCambios();
  });
  return fila;
}

function pintarLista(id, enlaces) {
  const lista = $(id);
  lista.textContent = "";
  for (const enlace of enlaces) lista.append(filaEnlace(enlace));
}

function agregarFila(id) {
  const fila = filaEnlace();
  $(id).append(fila);
  fila.querySelector('[data-campo="url"]').focus();
  marcarCambios();
}

$("agregar-red").addEventListener("click", () => agregarFila("lista-redes"));
$("agregar-donacion").addEventListener("click", () => agregarFila("lista-donaciones"));

function pintarProgramas(programas) {
  const lista = $("lista-programas");
  lista.textContent = "";
  for (const [id, programa] of Object.entries(programas)) {
    const bloque = $("plantilla-programa").content.firstElementChild.cloneNode(true);
    bloque.dataset.id = id;
    bloque.querySelector('[data-campo="visible"]').checked = programa.visible;
    bloque.querySelector('[data-campo="nombre"]').value = programa.nombre;
    bloque.querySelector('[data-campo="descripcion"]').value = programa.descripcion;
    lista.append(bloque);
  }
}

// Cualquier cambio en el formulario cuenta como cambio sin guardar.
$("form-editor").addEventListener("input", marcarCambios);
$("form-editor").addEventListener("change", (evento) => {
  if (evento.target.type !== "file") marcarCambios();
});

// ------------------------------------------------------------ Imágenes

async function procesarImagen(archivo, tipo) {
  const mapa = await createImageBitmap(archivo);
  let ancho, alto, sx = 0, sy = 0, sw = mapa.width, sh = mapa.height;
  if (tipo === "foto") {
    const lado = Math.min(mapa.width, mapa.height);
    sx = (mapa.width - lado) / 2;
    sy = (mapa.height - lado) / 2;
    sw = sh = lado;
    ancho = alto = Math.min(512, lado);
  } else {
    ancho = Math.min(1600, mapa.width);
    alto = Math.round((mapa.height * ancho) / mapa.width);
  }
  const lienzo = document.createElement("canvas");
  lienzo.width = ancho;
  lienzo.height = alto;
  lienzo.getContext("2d").drawImage(mapa, sx, sy, sw, sh, 0, 0, ancho, alto);
  const aBlob = (formato, calidad) => new Promise((ok) => lienzo.toBlob(ok, formato, calidad));
  let blob = await aBlob("image/webp", 0.86);
  if (!blob || blob.type !== "image/webp") blob = await aBlob("image/jpeg", 0.88);
  return blob;
}

async function subir(tipo, archivo) {
  if (!archivo) return;
  estado(tipo === "foto" ? "Subiendo foto…" : "Subiendo banner…");
  try {
    const blob = await procesarImagen(archivo, tipo);
    const { clave } = await pedir(`/api/admin/imagen?tipo=${tipo}`, {
      method: "POST",
      headers: { "Content-Type": blob.type },
      body: blob,
    });
    actual[tipo] = clave;
    pintarImagen(tipo, clave);
    marcarCambios();
  } catch (error) {
    estado(error.message === "The source image could not be decoded." ? "No se pudo leer esa imagen" : error.message, true);
  }
}

$("subir-foto").addEventListener("change", (e) => { subir("foto", e.target.files[0]); e.target.value = ""; });
$("subir-banner").addEventListener("change", (e) => { subir("banner", e.target.files[0]); e.target.value = ""; });
$("quitar-foto").addEventListener("click", () => { actual.foto = null; pintarImagen("foto", null); marcarCambios(); });
$("quitar-banner").addEventListener("click", () => { actual.banner = null; pintarImagen("banner", null); marcarCambios(); });

// ------------------------------------------------------------ Guardar

function leerLista(id) {
  return [...$(id).querySelectorAll(".fila-lista")]
    .map((fila) => ({
      url: fila.querySelector('[data-campo="url"]').value.trim(),
      nombre: fila.querySelector('[data-campo="nombre"]').value.trim(),
    }))
    .filter((e) => e.url);
}

function recoger() {
  const programas = {};
  for (const bloque of $("lista-programas").children) {
    programas[bloque.dataset.id] = {
      visible: bloque.querySelector('[data-campo="visible"]').checked,
      nombre: bloque.querySelector('[data-campo="nombre"]').value,
      descripcion: bloque.querySelector('[data-campo="descripcion"]').value,
    };
  }
  return {
    nombre: $("nombre").value,
    sobreMi: $("sobre-mi").value,
    foto: actual.foto,
    banner: actual.banner,
    redes: leerLista("lista-redes"),
    discord: { invitacion: $("discord-invitacion").value.trim(), texto: $("discord-texto").value },
    donaciones: { texto: $("donaciones-texto").value, enlaces: leerLista("lista-donaciones") },
    programas,
  };
}

$("form-editor").addEventListener("submit", async (evento) => {
  evento.preventDefault();
  if (!$("nombre").value.trim()) {
    $("nombre").focus();
    estado("Pon un nombre", true);
    return;
  }
  $("guardar").disabled = true;
  estado("Guardando…");
  const enviado = recoger();
  try {
    const { contenido } = await pedir("/api/admin/contenido", {
      method: "PUT",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(enviado),
    });
    // Enlaces que no sirvieron se descartan al guardar: avisarlo.
    const descartados =
      enviado.redes.length - contenido.redes.length + (enviado.donaciones.enlaces.length - contenido.donaciones.enlaces.length);
    llenar(contenido);
    estado(descartados > 0 ? `Guardado. ${descartados} enlace${descartados === 1 ? "" : "s"} no era válido y se quitó` : "Guardado");
  } catch (error) {
    $("guardar").disabled = false;
    estado(error.message, true);
  }
});

iniciar();
