"use strict";

// Detalles de la página de inicio: las cifras de Discord cuentan hasta su valor
// y las tarjetas tienen una luz que sigue al puntero.

const sinMovimiento = matchMedia("(prefers-reduced-motion: reduce)").matches;
const formato = new Intl.NumberFormat("es-US");

/** Cuenta de 0 hasta el número, rápido al principio y despacio al final. */
function contar(elemento) {
  const final = Number(elemento.dataset.contar);
  const duracion = 1400;
  let inicio = null;
  const paso = (ahora) => {
    inicio ??= ahora;
    const avance = Math.min(1, (ahora - inicio) / duracion);
    const suave = avance === 1 ? 1 : 1 - Math.pow(2, -10 * avance);
    elemento.textContent = formato.format(Math.round(final * suave));
    if (avance < 1) requestAnimationFrame(paso);
  };
  requestAnimationFrame(paso);
}

const cifras = [...document.querySelectorAll("[data-contar]")].filter((el) => Number(el.dataset.contar) > 0);

if (cifras.length && !sinMovimiento && "IntersectionObserver" in window) {
  const observador = new IntersectionObserver(
    (entradas) => {
      for (const entrada of entradas) {
        if (!entrada.isIntersecting) continue;
        observador.unobserve(entrada.target);
        contar(entrada.target);
      }
    },
    { threshold: 0.6 },
  );
  for (const cifra of cifras) {
    cifra.textContent = formato.format(0);
    observador.observe(cifra);
  }
}

// El nombre del pie ocupa todo el ancho, sea corto o largo (sin pasar de 300px de alto de letra).
const marca = document.querySelector(".pie-marca");
if (marca && "ResizeObserver" in window) {
  const ajustar = () => {
    const ancho = marca.parentElement.clientWidth;
    const texto = marca.getBoundingClientRect().width;
    if (!ancho || !texto) return;
    const actual = parseFloat(getComputedStyle(marca).fontSize);
    const nuevo = Math.min((actual * ancho) / texto, 300);
    if (Math.abs(nuevo - actual) > 0.5) marca.style.fontSize = `${nuevo}px`;
  };
  document.fonts.ready.then(ajustar);
  new ResizeObserver(ajustar).observe(marca.parentElement);
}

if (matchMedia("(hover: hover) and (pointer: fine)").matches) {
  for (const tarjeta of document.querySelectorAll(".foco")) {
    tarjeta.addEventListener("pointermove", (evento) => {
      const caja = tarjeta.getBoundingClientRect();
      tarjeta.style.setProperty("--x", `${evento.clientX - caja.left}px`);
      tarjeta.style.setProperty("--y", `${evento.clientY - caja.top}px`);
    });
  }
}
