// Archivos de public/ que el Worker importa como texto (ver "rules" en wrangler.jsonc).
declare module "*.html" { const texto: string; export default texto; }
declare module "*.css" { const texto: string; export default texto; }
declare module "*.svg" { const texto: string; export default texto; }
declare module "../public/sitio.js" { const texto: string; export default texto; }
declare module "../public/casillas.js" { const texto: string; export default texto; }
declare module "../public/marea/app.js" { const texto: string; export default texto; }
declare module "../public/admin/admin.js" { const texto: string; export default texto; }
declare module "../public/entrar.js" { const texto: string; export default texto; }
