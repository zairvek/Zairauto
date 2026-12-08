# Página de Zair (con Marea)

Página personal con perfil, servidor de Discord, donaciones y programas. Se edita desde `/admin`.

- `/`: inicio. Se arma en el Worker (`src/inicio.ts`) con lo guardado en D1. Lo que está vacío no se muestra.
- `/admin`: panel para editar foto, banner, nombre, texto, redes, Discord, donaciones y programas. Solo entran las cuentas de Discord de `ADMIN_DISCORD_IDS`.
- `/marea`: programa para bajar video o audio de un enlace. La entrada solo pide la contraseña.

Archivos:

- `public/`: páginas (HTML, CSS y JS). El Worker las sirve como texto.
- `src/index.ts`: rutas, contraseñas de un solo uso, bot de Discord (`/codigo`) y paso de las descargas al contenedor.
- `src/admin.ts`, `src/contenido.ts`, `src/inicio.ts`: panel, datos editables y página de inicio.
- `src/iconos.ts`: íconos de marcas, generado con `node scripts/iconos.mjs` (Simple Icons, CC0).
- `container/`: servidor de descargas con yt-dlp y ffmpeg que corre en Cloudflare Containers.
- `schema.sql`: tablas de la base de datos D1 `marea`.
- Imágenes del panel: bucket R2 `zair-imagenes`.

## Agregar un programa nuevo

1. Sumarlo en `PROGRAMAS` dentro de `src/contenido.ts` (ruta, si pide contraseña y nombre).
2. Agregar sus archivos en `public/<programa>/` y sus rutas en `ESTATICOS` de `src/index.ts`.
3. Aparece solo en el panel, en la sección Programas, para mostrarlo u ocultarlo.

## Cómo funciona el acceso

1. En el Discord, `/codigo` responde (solo a quien lo pide) con un código de 8 caracteres que vence en 15 minutos.
2. En la página, el código se canjea una vez y el navegador recibe una cookie que dura 400 días.
3. Si se borran los datos del navegador, hay que pedir otro código. Cada usuario de Discord puede pedir hasta 5 códigos al día.

Para quitarle el acceso a alguien: `UPDATE dispositivos SET revocado = 1 WHERE discord_id = '<id>'`.

## Desarrollo local

```bash
npm install
npm run tipos
npx wrangler d1 execute marea --local --file schema.sql
docker build -t marea-descargas container && docker run -p 8080:8080 marea-descargas
# .dev.vars: CONTENEDOR_LOCAL=http://127.0.0.1:8080 y DISCORD_PUBLIC_KEY=<clave>
npx wrangler dev --enable-containers=false
```

## Publicar

Necesita el plan de pago de Workers para el contenedor.

```bash
# 1. Si cambió container/: compilar y subir una versión nueva de la imagen
docker build --platform linux/amd64 -t marea-descargas:v3 container
npx wrangler containers push marea-descargas:v3
#    y poner esa versión en "image" dentro de wrangler.jsonc

# 2. Publicar el Worker
npx wrangler deploy
```

YouTube a veces rechaza las descargas que salen de servidores. El contenedor reintenta hasta 3 veces antes de mostrar el error.
