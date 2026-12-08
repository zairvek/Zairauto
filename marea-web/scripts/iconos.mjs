// Genera src/iconos.ts con los íconos de marcas que usa la página (Simple Icons, licencia CC0).
// Uso: node scripts/iconos.mjs
import * as si from "simple-icons";
import { writeFileSync } from "node:fs";

const marcas = {
  discord: si.siDiscord, tiktok: si.siTiktok, youtube: si.siYoutube, instagram: si.siInstagram,
  x: si.siX, twitch: si.siTwitch, kick: si.siKick, github: si.siGithub, facebook: si.siFacebook,
  threads: si.siThreads, spotify: si.siSpotify, steam: si.siSteam,
  paypal: si.siPaypal, cashapp: si.siCashapp, kofi: si.siKofi, patreon: si.siPatreon,
  buymeacoffee: si.siBuymeacoffee,
};

const filas = Object.entries(marcas).map(([clave, icono]) =>
  `  ${clave}: { nombre: ${JSON.stringify(icono.title)}, ruta: ${JSON.stringify(icono.path)} },`);

writeFileSync("src/iconos.ts", `// Generado por scripts/iconos.mjs a partir de Simple Icons (CC0). No editar a mano.
export const MARCAS: Record<string, { nombre: string; ruta: string }> = {
${filas.join("\n")}
};
`);
console.log("src/iconos.ts listo:", Object.keys(marcas).length, "marcas");
