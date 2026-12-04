-- Ejecuta este script en MySQL Workbench si YA tenías creada la base menos_db
-- y solo deseas agregar las columnas nuevas sin borrar tus datos actuales.
USE menos_db;

ALTER TABLE usuario
  ADD COLUMN dni VARCHAR(8) NULL AFTER id_usuario,
  ADD COLUMN activo BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN token_verificacion VARCHAR(255) NULL;

-- Activar los usuarios demo para que puedan iniciar sesión
UPDATE usuario
SET activo = TRUE
WHERE email IN ('admin@menos.pe', 'cliente@menos.pe');
