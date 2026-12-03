# DECISIONES.md — Arquitectura y Suposiciones Técnicas de DeptBoard

Este documento recoge las decisiones de diseño, compensaciones arquitectónicas y suposiciones adoptadas durante el desarrollo de **DeptBoard**.

---

## 1. Estrategia de autenticación por nombre de usuario (Email sintético)

- **Problema**: Firebase Authentication requiere correo electrónico o proveedor externo y no ofrece autenticación nativa únicamente con `username`.
- **Decisión**: Se centralizó en un único punto (`com.example.core.Constantes.construirEmailSintetico(username)`) la transformación determinista `{username}@deptboard.local`.
- **Privacidad y UX**:
  - La interfaz nunca solicita ni muestra correos electrónicos reales ni sintéticos.
  - En `usuarios/{uid}` solo se persiste el `username` real validado con `^[a-z0-9_]{3,20}$`.
  - La unicidad del `username` queda garantizada de forma atómica tanto por Firebase Auth (`FirebaseAuthUserCollisionException`) como por el documento único en `usuarios/{uid}`.
  - Los errores de credenciales en Login se enmascaran con el mensaje genérico `"Usuario o contraseña incorrectos"`.

## 2. Recuperación de contraseña sin correo real

- **Decisión**: Dado que `@deptboard.local` es un dominio sintético interno que no recibe correo electrónico, la recuperación automática por email está deshabilitada intencionadamente.
- **Flujo operativo**: El administrador desactiva la cuenta afectada desde el Panel Admin y emite un nuevo código de invitación (o actualiza la contraseña directamente desde la consola de Firebase Authentication).

## 3. Privacidad mínima y separación `usuarios` vs `perfiles_publicos`

- **Requisito**: En `usuarios/{uid}` solo se almacenan datos mínimos (`username`, `rol`, `fechaAlta`, `activo`, `nombreVisible?`, `fotoUrl?`, `fcmToken?`), y únicamente el propio usuario y el `ADMIN` pueden leer `usuarios/{uid}`.
- **Decisión**: Para poder mostrar el nombre visible y avatar del autor en publicaciones, comentarios y mensajes del chat sin abrir la lectura de `usuarios/{uid}` (que contiene `fcmToken` y estado `activo`) a todos los miembros, se mantiene una proyección mínima no sensible `perfiles_publicos/{uid}` (`username`, `nombreVisible`, `fotoUrl`, `rol`) sincronizada en el registro y al editar perfil o rol.

## 4. Transacción atómica de registro cerrado e integridad de roles en servidor

- **Problema**: En `firestore.rules`, un cliente malicioso podría intentar crear su documento `usuarios/{uid}` con `rol: "ADMIN"` saltándose la app.
- **Decisión**: Durante el registro (`AuthRepositoryImpl.registrarConInvitacion`), tras validar previamente la invitación y crear la cuenta en Auth, se ejecuta una transacción atómica que escribe:
  1. `usuarios/{uid}`
  2. `perfiles_publicos/{uid}`
  3. `registros/{uid}` con `{ codigo }`
  4. Actualiza `invitaciones/{codigo}` con `{ usada: true }`
- En `firestore.rules`, `allow create` sobre `usuarios/{uid}` utiliza `getAfter()` sobre `registros/{uid}` e `invitaciones/{codigo}` para exigir que la invitación exista, no esté usada ni expirada, se marque como usada en la misma transacción y que `rol` coincida exactamente con `invitaciones/{codigo}.rolAsignado`.
- Si la transacción de Firestore falla, el repositorio ejecuta un rollback eliminando el usuario recién creado en Firebase Auth para no dejar cuentas huérfanas.

## 5. Instancia de Firestore con Database ID configurable

- **Decisión**: `FirebaseModule` resuelve `R.string.firestore_database_id` (generado en `app/src/main/res/values/firebase_applet_config.xml`) e inicializa `FirebaseFirestore.getInstance(databaseId)`, cayendo a la instancia por defecto solo si el recurso estuviese vacío. Esto garantiza compatibilidad tanto con entornos Firestore Enterprise con base nombrada como con proyectos estándar `(default)`.

## 6. Reglas de Firebase Storage y base de datos nombrada

- **Suposición**: En Firebase Storage Security Rules, la función `firestore.get(...)` solo permite consultar la base `(default)` del proyecto. Por ello, `storage.rules` valida autenticación (`request.auth != null`), propiedad en `/perfiles/{uid}`, límites de tamaño (10 MB imágenes, 20 MB documentos) y tipos MIME permitidos; si el proyecto despliega Firestore en `(default)`, se incluye comentada la línea exacta para reforzar el rol `ADMIN`/`EDITOR` en `/publicaciones/{pubId}`.

## 7. Selección multimedia respetando privacidad (Google Play)

- **Decisión**: No se solicitan permisos invasivos de almacenamiento (`READ_EXTERNAL_STORAGE`, `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`).
  - Imágenes de publicaciones, chat y foto de perfil utilizan el selector del sistema sin permisos (`ActivityResultContracts.PickVisualMedia`).
  - Documentos PDF/Word utilizan Storage Access Framework (`ActivityResultContracts.OpenDocument`).
  - Solo se declara `POST_NOTIFICATIONS` para avisos push en Android 13+ (API 33+).

## 8. Compatibilidad Hilt + Kotlin 2.4.21

- **Decisión**: En `app/build.gradle.kts`, se fuerza `org.jetbrains.kotlin:kotlin-metadata-jvm:2.4.21` mediante `configurations.configureEach { resolutionStrategy.force(...) }` para que el procesamiento de componentes Hilt (`hiltJavaCompileDebug`) lea correctamente los metadatos generados por el compilador Kotlin `2.4.21`.

## 9. Persistencia local sin conexión y semilla del primer administrador (`Yandry`)

- **Decisión**: Se incorpora una base de datos local **Room (`deptboard.db`)** con DAOs reactivos (`Flow`) para sesión (`sesion_local`), usuarios, perfiles públicos, publicaciones, comentarios, chats, mensajes e invitaciones, junto con `PersistentCacheSettings` ilimitado en Firestore.
- **Autenticación offline y seguridad**: `DeptBoardDatabaseSeeder` inicializa de forma idempotente al primer administrador `yandry` (`nombreVisible = "Yandry"`, `rol = ADMIN`) guardando exclusivamente `salt` + hash **PBKDF2-HMAC-SHA256** (100.000 iteraciones) en `PasswordHasher`, sin almacenar contraseñas en texto plano en código ni en SQLite. Las pantallas de acceso normalizan automáticamente mayúsculas/espacios (`Yandry` → `yandry`).
- **Archivos sin conexión**: `StorageRepositoryImpl` guarda copia persistente en `filesDir/deptboard_media/` antes de intentar subir a Firebase Storage, y `FileProvider` expone de forma segura los documentos PDF/Word locales a aplicaciones externas.


