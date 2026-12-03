# DeptBoard

Aplicación Android nativa (**Kotlin + Jetpack Compose + Material 3 + Hilt + Firebase**) para la comunicación interna de un departamento con dos espacios separados: **Muro Oficial** y **Chat departamental**, registro cerrado por invitación y autenticación por **nombre de usuario**.

---

## 1. Requisitos previos y configuración en Firebase

1. **Crear proyecto en Firebase Console**:
   - Accede a [Firebase Console](https://console.firebase.google.com/) y crea un proyecto (o utiliza el proyecto ya provisionado en `app/google-services.json`).
   - Registra la app Android con el `applicationId` definido en `app/build.gradle.kts` (`com.aistudio.deptboard.kxmzpq`) y añade las huellas SHA-1 / SHA-256 del keystore de depuración y producción.
   - Descarga `google-services.json` y colócalo en `app/google-services.json` (nunca lo subas a repositorios públicos si contiene claves privadas).

2. **Habilitar productos necesarios en Firebase Console**:
   - **Authentication → Sign-in method**: habilita **Correo electrónico/contraseña (Email/Password)** manualmente desde la consola de Firebase. *(El proveedor Google Sign-In no se utiliza en el flujo por username).*
   - **Cloud Firestore**: crea la base de datos y verifica que el ID coincida con `app/src/main/res/values/firebase_applet_config.xml` (`firestore_database_id`). Si usas la base estándar `(default)`, deja `firestore_database_id` vacío o con `(default)` según tu entorno.
   - **Firebase Storage**: habilita Storage en Firebase Console para almacenar fotos/documentos del muro, imágenes del chat y avatares opcionales.
   - **Firebase Cloud Messaging (FCM)**: activado automáticamente con `google-services.json`. La app suscribe a los usuarios activos a los tópicos:
     - `publicaciones_oficiales`
     - `chat_general`

---

## 2. Índices de Firestore (`firestore.indexes.json`)

Despliega o crea estos índices compuestos en Firestore:
- Colección `publicaciones`: `categoria` (`ASCENDING`) + `fecha` (`DESCENDING`)
- Colección `publicaciones`: `destacada` (`DESCENDING`) + `fecha` (`DESCENDING`)
- Colección `comentarios`: `publicacionId` (`ASCENDING`) + `fecha` (`ASCENDING`)

Con Firebase CLI:
```bash
firebase deploy --only firestore:indexes
```

---

## 3. Reglas de seguridad (`firestore.rules` y `storage.rules`)

Despliega las reglas incluidas en la raíz del proyecto:
```bash
firebase deploy --only firestore:rules
firebase deploy --only storage
```

---

## 4. Primer usuario ADMIN (`Yandry`) y persistencia local sin conexión

La aplicación incluye persistencia local completa mediante **Room (`deptboard.db`)**, almacenamiento interno privado de archivos (`filesDir/deptboard_media/`) y caché persistente en disco de Firestore:

- **Primer administrador preconfigurado en local**:
  - **Usuario**: `yandry` *(la pantalla de acceso acepta `Yandry` o `yandry`)*
  - **Rol**: `ADMIN` (`nombreVisible`: `"Yandry"`)
  - **Seguridad**: la contraseña inicial configurada se almacena únicamente como hash **PBKDF2-HMAC-SHA256** con salt aleatorio (sin texto plano en el código ni en SQLite) y puede cambiarse desde **Perfil → Cambiar contraseña**.
- **Uso sin conexión**: publicaciones, comentarios, chats, mensajes, perfil e invitaciones cerradas se guardan en SQLite local y se conservan entre reinicios sin red.
- **Sincronización opcional con Firebase Console**: si deseas sincronizar la cuenta inicial con Firebase Cloud, crea también `yandry@deptboard.local` en **Authentication → Users** junto con `usuarios/{UID}` y `perfiles_publicos/{UID}` con `rol: "ADMIN"` y `activo: true`.

---

## 5. Cómo generar invitaciones y gestionar cuentas (Códigos QR sin caducidad)

1. Inicia sesión en la app con la cuenta **ADMIN**.
2. Abre **Perfil → Abrir Panel de Administración** (o el icono de escudo en la barra superior).
3. En la pestaña **Invitaciones**:
   - Selecciona el rol asignado (`MIEMBRO`, `EDITOR` o `ADMIN`).
   - Pulsa **Generar código**. Las invitaciones **no tienen fecha de expiración** y permanecen válidas hasta ser utilizadas.
   - Cada invitación muestra un botón para **Ver QR** (ideal para escanear en pantalla) o copiar el código (`DEPT-XXXXXX`).
4. **Registro con QR**: En la pantalla de registro, el usuario puede introducir el código manualmente o pulsar el botón de escaneo/carga de QR para leer la invitación de forma instantánea.
5. **Recuperación de contraseña**: al usar correos sintéticos `@deptboard.local`, Firebase no envía correos de recuperación. Si un usuario olvida su contraseña, el administrador desactiva la cuenta anterior en el Panel Admin y genera una nueva invitación.

---

## 6. Notificaciones push automáticas (Cloud Functions recomendadas)

La app registra `usuarios/{uid}.fcmToken` y suscribe al dispositivo a `publicaciones_oficiales` y `chat_general`. Para emitir las notificaciones push sin exponer credenciales en el APK, despliega un trigger en Cloud Functions for Firebase:
- `onDocumentCreated("publicaciones/{id}")`: si `categoria == "OFICIAL"`, enviar notificación al tópico `publicaciones_oficiales`.
- `onDocumentCreated("chats/general/mensajes/{msgId}")`: enviar notificación al tópico `chat_general`.

---

## 7. Compilación y tests

```bash
# Compilar la aplicación Android
gradle :app:assembleDebug

# Ejecutar tests unitarios y Robolectric (JUnit + Turbine + MockK)
gradle :app:testDebugUnitTest

# Ejecutar tests de reglas de Firestore con el emulador local
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```
