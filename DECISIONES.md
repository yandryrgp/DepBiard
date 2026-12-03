# DECISIONES.md — Arquitectura y Suposiciones Técnicas de DeptBoard

Este documento recoge las decisiones de diseño, compensaciones arquitectónicas y suposiciones adoptadas durante el desarrollo de **DeptBoard** y su migración a **Supabase Autohospedado**.

---

## 1. Migración de Firebase a Supabase Autohospedado

- **Contexto**: Firebase presenta bloqueos de acceso desde Cuba, impidiendo la sincronización en tiempo real, el inicio de sesión remoto y la subida de archivos entre dispositivos.
- **Decisión**: Se reemplazó por completo el stack Firebase (Auth, Firestore, Storage, FCM, App Check y `google-services.json`) por un cliente nativo ligero sobre **OkHttp + kotlinx.serialization + DataStore Preferences** conectado a una instancia de **Supabase Autohospedado** (GoTrue + PostgREST + Realtime WebSocket + Storage + PostgreSQL RLS).
- **Motivo de cliente HTTP propio frente a SDK externo**: evita dependencias pesadas o conflictos binarios de Ktor/Kotlin y permite control exacto de cabeceras `apikey`/`Authorization`, refresco mutex ante HTTP 401 y degradación automática a polling cuando un proxy de intranet no permite WebSockets.

## 2. Estrategia de autenticación por nombre de usuario (Email sintético)

- **Problema**: GoTrue (`/auth/v1`) requiere correo electrónico o teléfono para autenticar con contraseña y no admite `username` aislado de forma nativa.
- **Decisión**: Se mantiene un único punto en `com.example.core.Constantes.construirEmailSintetico(username)` que genera `{username}@deptboard.local`.
- **Requisito en servidor**: `GOTRUE_MAILER_AUTOCONFIRM=true` para que `/auth/v1/signup` devuelva `access_token` y `refresh_token` de inmediato sin enviar correo real.
- **Privacidad y UX**:
  - La interfaz jamás solicita ni expone correos reales ni sintéticos.
  - Los errores de inicio de sesión se unifican bajo `"Usuario o contraseña incorrectos"`.
  - Si un usuario olvida su contraseña, el `ADMIN` desactiva su cuenta anterior y emite una nueva invitación (o actualiza la clave desde Supabase Studio).

## 3. Control de acceso en servidor mediante PostgreSQL RLS y RPCs `SECURITY DEFINER`

- **Registro cerrado sin escalada de privilegios (`reclamar_invitacion`)**:
  - La tabla `public.invitaciones` solo es accesible directamente por `ADMIN`.
  - Tras crear la sesión en GoTrue, el cliente llama a la RPC `public.reclamar_invitacion(p_codigo, p_username)`, que bloquea la fila de la invitación (`FOR UPDATE`), verifica `usada = false` (sin fecha de expiración), inserta `usuarios` con `rol_asignado`, marca `usada = true` e incorpora al usuario a `chats('general')` y `comunidades('deptboard_general')` en una sola transacción PostgreSQL.
- **Bootstrap del primer administrador (`bootstrap_admin_inicial`)**:
  - Permite vincular la cuenta local preconfigurada `yandry` verificando `v_username = 'yandry'`, email JWT `yandry@deptboard.local` y que no exista todavía ningún `ADMIN` remoto en `public.usuarios`.
- **Proyección automática de perfiles públicos**:
  - Un trigger `AFTER INSERT OR UPDATE ON public.usuarios` (`sync_perfil_publico`) mantiene sincronizada `public.perfiles_publicos` para que cualquier miembro activo vea nombres visibles, avatares y roles sin abrir `public.usuarios` (protegida solo para el propio usuario y `ADMIN`).
- **Advertencia de seguridad en APK**: `BuildConfig.SUPABASE_ANON_KEY` es una clave pública de cliente extraíble del APK; la seguridad efectiva depende al 100% de las políticas RLS y funciones `SECURITY DEFINER` de `supabase/schema.sql`.

## 4. Refresco automático de JWT (Mutex + Reintento 401)

- **Decisión**: `SupabaseSessionStore` persiste `accessToken`, `refreshToken`, `userId` y `expiresAtEpochSec` en **DataStore Preferences** (`deptboard_supabase_auth`).
- **Comportamiento**: Antes de cada petición autenticada, `SupabaseClient` verifica si el token está próximo a expirar y, si el servidor responde `401`, adquiere `refreshMutex` para ejecutar `/auth/v1/token?grant_type=refresh_token` una única vez entre corrutinas concurrentes y reintentar la operación con el nuevo `accessToken`.

## 5. Sincronización en tiempo real (WebSocket Phoenix + Polling de respaldo)

- **Decisión**: `SupabaseRealtimeSync` mantiene una única conexión WebSocket compartida hacia `/realtime/v1/websocket?apikey=...&vsn=1.0.0` (protocolo Phoenix `phx_join` sobre `realtime:public:{tabla}` con `access_token` del usuario) con heartbeat cada 25s y reconexión automática.
- **Respaldo offline/intranet**: Si el WebSocket no está disponible o un proxy bloquea `wss://`/`ws://`, emite un pulso de refresco de respaldo cada 25 segundos para que la UI siga recibiendo cambios de otros dispositivos.
- **Notificaciones locales**: Al perder conectividad con FCM de Google, `DeptBoardNotificationHelper` muestra notificaciones locales de Android cuando llegan publicaciones oficiales nuevas o mensajes nuevos recibidos por sincronización mientras la app o los listeners están activos.

## 6. Arquitectura Offline-First, Outbox y compatibilidad de migración Room v3

- **SQLite como fuente de verdad local**: Todas las pantallas observan `Flow` desde Room (`deptboard.db`), mientras los repositorios reconcilian snapshots remotos mediante `SyncReconciler`, protegiendo operaciones pendientes y *tombstones* (`eliminadoLocalmente = true`).
- **Cola Outbox (`sync_operations` y `pending_uploads`)**: Toda escritura local se guarda en `localDb.withTransaction` junto con su operación Outbox y se procesa mediante `SyncManager` + `SyncWorker` (`WorkManager` con `NetworkType.CONNECTED` y backoff exponencial), remapeando `localUid → remoteUid`.
- **Compatibilidad binaria Room v1 → v2 → v3**: Para no requerir una migración SQL destructiva ni `ALTER TABLE RENAME COLUMN` en dispositivos ya instalados, `UsuarioEntity` conserva los nombres de columna SQLite históricos (`fcmToken`, `esCuentaFirebase`, `firebaseUid`) mapeados mediante `@ColumnInfo` a las propiedades Kotlin `pushToken`, `esCuentaRemota` y `remoteUid`.

## 7. Red local / Intranet y selección de archivos sin permisos invasivos

- **Tráfico HTTP en intranet**: `network_security_config.xml` habilita tráfico en claro cuando un departamento hospeda Supabase en una red local sin TLS (`http://192.168.x.x:8000`); en despliegues expuestos a Internet se debe usar `https://`.
- **Privacidad Google Play**: Se mantienen `PickVisualMedia` y `OpenDocument` (zero-permission media pickers), evitando `READ_EXTERNAL_STORAGE` o `READ_MEDIA_IMAGES`.
