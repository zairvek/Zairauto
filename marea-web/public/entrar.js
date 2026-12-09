"use strict";

// Discord vuelve aquí con un permiso en la parte de la dirección que va después de "#".
// Esa parte nunca sale del navegador; se manda al Worker para que la revise y se borra de la barra.

(async () => {
  const $ = (id) => document.getElementById(id);
  const fragmento = new URLSearchParams(location.hash.slice(1));
  const consulta = new URLSearchParams(location.search);
  const token = fragmento.get("access_token");
  const estado = fragmento.get("state") || consulta.get("state") || "";
  const error = fragmento.get("error") || consulta.get("error");
  const volver = estado.endsWith(".admin") ? "/admin" : "/marea";
  history.replaceState(null, "", "/entrar");

  $("volver").href = volver;
  $("otra-vez").href = `/entrar/discord?volver=${volver.slice(1)}`;

  const fallo = (texto) => {
    $("mensaje").textContent = texto;
    $("mensaje").classList.add("es-error");
    $("botones").hidden = false;
  };

  // La persona tocó "Cancelar" en Discord: de vuelta a donde estaba.
  if (error === "access_denied") return location.replace(volver);
  if (!token) return fallo("Discord no mandó el permiso. Prueba otra vez");

  try {
    const respuesta = await fetch("/api/entrar-discord", {
      method: "POST",
      credentials: "same-origin",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token, estado }),
    });
    const datos = await respuesta.json().catch(() => ({}));
    if (!respuesta.ok) return fallo(datos.error || "Algo falló. Prueba otra vez");
    location.replace(volver);
  } catch {
    fallo("No se pudo conectar. Revisa tu internet y prueba otra vez");
  }
})();
