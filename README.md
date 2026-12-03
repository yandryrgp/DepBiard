# DeptBoard

Aplicación Android nativa (**Kotlin + Jetpack Compose + Material 3 + Hilt + Room + Supabase Autohospedado**) para la comunicación interna de un departamento con **Muro Oficial**, **Chats estilo WhatsApp**, **Estados / Historias (24h)**, **Comunidades**, registro cerrado por invitación QR y autenticación por **nombre de usuario**.

---

## 1. Despliegue de Supabase Autohospedado

La arquitectura remota sustituye Firebase por una instancia de **Supabase Autohospedado** (PostgreSQL + GoTrue + PostgREST + Realtime + Storage + Kong), accesible en redes locales, VPS o intranet sin depender de servicios bloqueados regionalmente.

### 1.1 Configuración requerida en el servidor Supabase

1. **Despliega Supabase vía Docker Compose / Coolify / VPS** (Kong escuchando en HTTPS o en HTTP de red local/intranet).
2. **Configura GoTrue (Auth) sin confirmación por correo**, ya que los usuarios utilizan correos sintéticos internos (`{username}@deptboard.local`):
   ```env
   GOTRUE_MAILER_AUTOCONFIRM=true
   GOTRUE_DISABLE_SIGNUP=false
   ```
3. **Ejecuta el script SQL del proyecto** en el **SQL Editor** de Supabase Studio o mediante `psql`:
   ```bash
   psql "$DATABASE_URL" -f supabase/schema.sql
   ```
   El archivo [`supabase/schema.sql`](supabase/schema.sql) crea de forma idempotente:
   - Tablas `usuarios`, `perfiles_publicos`, `invitaciones`, `publicaciones`, `comentarios`, `chats`, `mensajes_chat`, `historias` y `comunidades`.
   - Triggers automáticos (`trg_sync_perfil_publico` y `trg_actualizar_ultimo_mensaje_chat`).
   - Funciones RPC atómicas `SECURITY DEFINER`: `reclamar_invitacion`, `bootstrap_admin_inicial`, `registrar_vista_historia` y `agregar_grupo_comunidad`.
   - Políticas **Row Level Security (RLS)** para todas las tablas.
   - Publicación en `supabase_realtime` para todas las tablas sincronizadas.
   - Bucket público de Storage `deptboard` (límite 20 MB) con políticas RLS de escritura/borrado.

---

## 2. Configuración de credenciales en AI Studio Secrets

La app lee `SUPABASE_URL` y `SUPABASE_ANON_KEY` en tiempo de compilación mediante **Secrets Gradle Plugin → `BuildConfig`** (plantilla en `.env.example`).

1. Abre el panel **Secrets** de Google AI Studio (o define `.env` local basado en `.env.example`, sin subir `.env` al repositorio).
2. Define las dos variables:
   - `SUPABASE_URL`: URL base de tu servidor Kong/Supabase (ejemplo: `https://supabase.mi-empresa.cu` o `http://192.168.1.50:8000`).
   - `SUPABASE_ANON_KEY`: clave pública `anon` JWT generada para tu instancia Supabase.
3. **Uso en red local / HTTP sin TLS**: `app/src/main/res/xml/network_security_config.xml` autoriza tráfico HTTP en claro para el desarrollo y despliegue en intranet LAN (`usesCleartextTraffic` controlado por configuración de seguridad de red). Para producción abierta se recomienda HTTPS con certificado válido.
4. **Advertencia de seguridad**: `SUPABASE_ANON_KEY` se compila dentro del APK y puede extraerse mediante descompilación. Toda la protección de roles, usuarios activos, invitaciones y escritura recae obligatoriamente en las políticas **RLS** de PostgreSQL definidas en `supabase/schema.sql`.

---

## 3. Primer usuario ADMIN (`Yandry`) y arquitectura Offline-First

La aplicación funciona de manera íntegra **sin conexión** mediante **Room (`deptboard.db`)** y almacenamiento local privado (`filesDir/deptboard_media/`):

- **Primer administrador preconfigurado en local**:
  - **Usuario**: `yandry` *(el login normaliza mayúsculas y espacios, aceptando `Yandry` o `yandry`)*
  - **Rol**: `ADMIN` (`nombreVisible`: `"Yandry"`)
  - **Seguridad**: la contraseña inicial se almacena únicamente como hash **PBKDF2-HMAC-SHA256** con salt aleatorio (`PasswordHasher`) y puede cambiarse en **Perfil → Cambiar contraseña**.
- **Cola Outbox + WorkManager (`SyncManager` / `SyncWorker`)**:
  - Cada creación, edición o borrado se guarda primero en SQLite dentro de una transacción atómica junto con `sync_operations` y `pending_uploads`.
  - Cuando vuelve la conexión y existe sesión Supabase activa, `SyncWorker` (`NetworkType.CONNECTED`, backoff exponencial) sube primero los archivos al bucket `deptboard` y después envía las operaciones en orden de dependencia.
- **Vinculación inicial con Supabase Autohospedado**:
  1. Inicia sesión con la cuenta local `yandry`.
  2. Abre **Perfil → Sincronización y nube → Vincular cuenta con Supabase** (o pulsa **Vincular** en el banner superior) e introduce tu contraseña actual.
  3. La app autentica o crea el usuario en GoTrue, ejecuta la RPC `bootstrap_admin_inicial` (crea el registro en `usuarios`, el chat `general` y la comunidad `deptboard_general`), pasa las operaciones en estado `ESPERANDO_AUTH` a `PENDIENTE` y sincroniza todo hacia PostgreSQL/Storage.
  4. En **Diagnóstico Supabase** puedes comprobar la URL configurada, estado de credenciales, UID remoto, estado Realtime/WebSocket y reintentar errores de sincronización.

---

## 4. Invitaciones QR sin expiración y gestión de cuentas

1. Inicia sesión con la cuenta **ADMIN**.
2. Abre **Perfil → Panel de Administración** (o el icono de escudo en la barra superior).
3. En la pestaña **Invitaciones**:
   - Elige el rol (`MIEMBRO`, `EDITOR` o `ADMIN`).
   - Pulsa **Generar código**. Las invitaciones (`DEPT-XXXXXX`) **no caducan** y permanecen válidas hasta que se utilizan una vez.
   - Pulsa **Ver QR** para mostrar el código QR en pantalla o compártelo para escanearlo desde otro teléfono.
4. **Registro cerrado**: En la pantalla de registro, el usuario introduce `username`, contraseña y código (manual o leído desde QR), y la RPC `reclamar_invitacion` valida y consume la invitación atómicamente asignando su rol en PostgreSQL.
5. **Recuperación de contraseña**: al usar correos sintéticos `@deptboard.local`, GoTrue no envía correos de recuperación. Si un usuario olvida su contraseña, el administrador desactiva su cuenta en el Panel Admin y genera una nueva invitación (o restablece su contraseña desde Supabase Studio → Authentication).

---

## 5. Compilación y tests

```bash
# Compilar la aplicación Android
gradle :app:assembleDebug

# Ejecutar tests unitarios y Robolectric (JUnit + MockK + Room Migrations + SupabaseClient)
gradle :app:testDebugUnitTest --console=plain
```
