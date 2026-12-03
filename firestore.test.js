const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_UID = "admin_01";
const EDITOR_UID = "editor_01";
const MIEMBRO_UID = "miembro_01";
const INACTIVO_UID = "inactivo_01";
const NUEVO_UID = "nuevo_01";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      const db = ctx.firestore();
      const ahora = new Date(Date.now() - 5000);
      await db.collection("usuarios").doc(ADMIN_UID).set({
        username: "admin_dept",
        rol: "ADMIN",
        fechaAlta: ahora,
        activo: true,
      });
      await db.collection("usuarios").doc(EDITOR_UID).set({
        username: "editor_dept",
        rol: "EDITOR",
        fechaAlta: ahora,
        activo: true,
      });
      await db.collection("usuarios").doc(MIEMBRO_UID).set({
        username: "miembro_dept",
        rol: "MIEMBRO",
        fechaAlta: ahora,
        activo: true,
      });
      await db.collection("usuarios").doc(INACTIVO_UID).set({
        username: "baja_dept",
        rol: "MIEMBRO",
        fechaAlta: ahora,
        activo: false,
      });
      await db.collection("chats").doc("general").set({
        nombre: "General del Departamento",
        tipo: "GENERAL",
        miembros: [ADMIN_UID],
      });
    });
  }
});

test("Usuario no autenticado: no puede leer publicaciones ni listar usuarios", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("publicaciones").get());
  await assertFails(unauthDb.collection("usuarios").get());
  await assertFails(unauthDb.collection("invitaciones").get());
});

test("Usuario desactivado: no puede leer muro ni escribir en chat", async () => {
  const db = testEnv.authenticatedContext(INACTIVO_UID).firestore();
  await assertFails(db.collection("publicaciones").get());
  await assertFails(
    db.collection("chats").doc("general").collection("mensajes").add({
      autorId: INACTIVO_UID,
      texto: "Hola",
      tipo: "TEXTO",
      fecha: new Date(Date.now() - 1000),
    })
  );
  // Sí puede leer su propia ficha para detectar activo == false y cerrar sesión
  await assertSucceeds(db.collection("usuarios").doc(INACTIVO_UID).get());
});

test("Registro cerrado: usuario sin invitacion no puede autoasignarse rol ADMIN", async () => {
  const nuevoDb = testEnv.authenticatedContext(NUEVO_UID).firestore();
  await assertFails(
    nuevoDb.collection("usuarios").doc(NUEVO_UID).set({
      username: "intruso",
      rol: "ADMIN",
      fechaAlta: new Date(Date.now() - 1000),
      activo: true,
    })
  );
});

test("Registro cerrado: transaccion atomica con invitacion valida funciona y quema el codigo", async () => {
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const futuro = new Date(Date.now() + 86400000);
  await assertSucceeds(
    adminDb.collection("invitaciones").doc("DEPT-ABC123").set({
      creadaPor: ADMIN_UID,
      usada: false,
      fechaExpiracion: futuro,
      rolAsignado: "EDITOR",
    })
  );

  const nuevoDb = testEnv.authenticatedContext(NUEVO_UID).firestore();
  const batch = nuevoDb.batch();
  batch.set(nuevoDb.collection("usuarios").doc(NUEVO_UID), {
    username: "elena_01",
    rol: "EDITOR",
    fechaAlta: new Date(Date.now() - 1000),
    activo: true,
  });
  batch.set(nuevoDb.collection("perfiles_publicos").doc(NUEVO_UID), {
    username: "elena_01",
    rol: "EDITOR",
  });
  batch.set(nuevoDb.collection("registros").doc(NUEVO_UID), {
    codigo: "DEPT-ABC123",
  });
  batch.update(nuevoDb.collection("invitaciones").doc("DEPT-ABC123"), {
    usada: true,
  });
  await assertSucceeds(batch.commit());
});

test("Muro: MIEMBRO no puede publicar ni destacar; EDITOR publica; ADMIN destaca y borra", async () => {
  const miembroDb = testEnv.authenticatedContext(MIEMBRO_UID).firestore();
  const editorDb = testEnv.authenticatedContext(EDITOR_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();
  const ahora = new Date(Date.now() - 1000);

  await assertFails(
    miembroDb.collection("publicaciones").doc("pub_1").set({
      autorId: MIEMBRO_UID,
      titulo: "No permitido",
      texto: "Texto",
      tipo: "TEXTO",
      categoria: "AVISO",
      fecha: ahora,
      destacada: false,
    })
  );

  await assertSucceeds(
    editorDb.collection("publicaciones").doc("pub_1").set({
      autorId: EDITOR_UID,
      titulo: "Comunicado oficial",
      texto: "Contenido validado",
      tipo: "TEXTO",
      categoria: "OFICIAL",
      fecha: ahora,
      destacada: false,
    })
  );

  // Editor no puede destacar; Admin sí puede
  await assertFails(editorDb.collection("publicaciones").doc("pub_1").update({ destacada: true }));
  await assertSucceeds(adminDb.collection("publicaciones").doc("pub_1").update({ destacada: true }));

  // Miembro puede comentar pero no borrar publicación ajena
  await assertSucceeds(
    miembroDb.collection("comentarios").doc("com_1").set({
      publicacionId: "pub_1",
      autorId: MIEMBRO_UID,
      texto: "Recibido, gracias",
      fecha: ahora,
    })
  );
  await assertFails(miembroDb.collection("publicaciones").doc("pub_1").delete());
  await assertSucceeds(adminDb.collection("publicaciones").doc("pub_1").delete());
});

test("Chat general: cualquier usuario activo puede enviar mensajes; solo autor o ADMIN borra", async () => {
  const miembroDb = testEnv.authenticatedContext(MIEMBRO_UID).firestore();
  const editorDb = testEnv.authenticatedContext(EDITOR_UID).firestore();
  const adminDb = testEnv.authenticatedContext(ADMIN_UID).firestore();

  await assertSucceeds(
    miembroDb.collection("chats").doc("general").collection("mensajes").doc("msg_1").set({
      autorId: MIEMBRO_UID,
      texto: "¡Feliz cumpleaños!",
      tipo: "TEXTO",
      fecha: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    editorDb.collection("chats").doc("general").collection("mensajes").doc("msg_1").delete()
  );
  await assertSucceeds(
    adminDb.collection("chats").doc("general").collection("mensajes").doc("msg_1").delete()
  );
});
