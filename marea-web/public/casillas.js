"use strict";

// Contraseña en casillas: un solo campo de verdad (para escribir, pegar, seleccionar y lectores de pantalla)
// y ocho cajas encima que muestran cada letra y dónde está el cursor. Sirve en Marea y en el panel.

function casillas(entrada) {
  const caja = entrada.closest(".casillas");
  const celdas = [...caja.querySelectorAll(".casilla")];
  const largo = celdas.length;

  const pintar = () => {
    const valor = entrada.value;
    const enfocado = document.activeElement === entrada;
    const inicio = entrada.selectionStart ?? valor.length;
    const fin = entrada.selectionEnd ?? valor.length;
    celdas.forEach((celda, i) => {
      celda.textContent = valor[i] || "";
      const seleccionada = enfocado && inicio !== fin && i >= inicio && i < fin;
      const activa = enfocado && inicio === fin && i === Math.min(inicio, largo - 1);
      celda.classList.toggle("activa", activa || seleccionada);
      celda.classList.toggle("seleccionada", seleccionada);
    });
  };

  entrada.addEventListener("input", () => {
    // Acepta la contraseña tal como la manda el bot (con guion) o en minúsculas.
    const limpio = entrada.value.toUpperCase().replace(/[^A-Z0-9]/g, "").slice(0, largo);
    if (limpio !== entrada.value) entrada.value = limpio;
    caja.classList.remove("con-error");
    pintar();
  });

  // Al tocar una casilla el cursor va al final: el campo de verdad es invisible
  // y el punto donde cae el toque no coincide con las cajas.
  entrada.addEventListener("click", () => {
    if (entrada.selectionStart === entrada.selectionEnd) {
      const n = entrada.value.length;
      entrada.setSelectionRange(n, n);
    }
    pintar();
  });

  for (const tipo of ["focus", "blur", "keyup", "select"]) entrada.addEventListener(tipo, pintar);
  document.addEventListener("selectionchange", () => {
    if (document.activeElement === entrada) pintar();
  });
  pintar();

  return {
    vaciar() {
      entrada.value = "";
      pintar();
    },
    error() {
      caja.classList.add("con-error");
    },
  };
}
