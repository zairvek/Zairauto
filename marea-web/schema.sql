-- Códigos que entrega el bot de Discord. Se guarda el hash, nunca el código.
CREATE TABLE IF NOT EXISTS codigos (
  codigo_hash    TEXT PRIMARY KEY,
  discord_id     TEXT NOT NULL,
  discord_nombre TEXT,
  creado         INTEGER NOT NULL,  -- milisegundos desde 1970
  expira         INTEGER NOT NULL,
  usado          INTEGER            -- cuándo se canjeó; NULL si no se ha usado
);
CREATE INDEX IF NOT EXISTS codigos_por_usuario ON codigos (discord_id, creado);

-- Navegadores que ya entraron con un código. Se guarda el hash de la cookie.
CREATE TABLE IF NOT EXISTS dispositivos (
  token_hash TEXT PRIMARY KEY,
  discord_id TEXT NOT NULL,
  creado     INTEGER NOT NULL,
  ultimo_uso INTEGER NOT NULL,
  revocado   INTEGER NOT NULL DEFAULT 0,
  agente     TEXT
);
CREATE INDEX IF NOT EXISTS dispositivos_por_usuario ON dispositivos (discord_id);

-- Un JSON por clave: "inicio" es lo que se edita en /admin y "discord-en-vivo" la última respuesta buena de Discord.
CREATE TABLE IF NOT EXISTS contenido (
  clave       TEXT PRIMARY KEY,
  valor       TEXT NOT NULL,
  actualizado INTEGER NOT NULL
);
