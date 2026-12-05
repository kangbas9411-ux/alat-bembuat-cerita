const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_user_01";
const BOB_UID = "bob_user_02";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validVideoPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    title: "Legenda Malin Kundang",
    prompt: "Malin Kundang anak durhaka di Pantai Air Manis",
    eraLabel: "Cerita Rakyat Minangkabau",
    templateId: "sinematik",
    narrationScript: "Dahulu kala di pesisir Sumatera Barat, hiduplah seorang pemuda bernama Malin Kundang.",
    subtitles: [
      { startMs: 0, endMs: 4000, text: "Dahulu kala di pesisir Sumatera Barat," },
      { startMs: 4000, endMs: 8000, text: "hiduplah seorang pemuda bernama Malin Kundang." },
    ],
    captionFont: "Cinzel",
    captionPosition: "BOTTOM",
    captionSizeSp: 18,
    captionColorHex: "#FFF7E6",
    captionBoxStyle: "PILL_DARK",
    durationMs: 8000,
    localFileName: "malin_kundang_01.mp4",
    generationSource: "gemini_ai",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validPrefsPayload(uid, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    economyMode: true,
    defaultTemplateId: "sinematik",
    ttsProvider: "ANDROID_NATIVE",
    videoProvider: "FALLBACK_CANVAS",
    captionFont: "Cinzel",
    captionPosition: "BOTTOM",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: denied all reads and writes", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("videos").get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("vid_1")
      .set(validVideoPayload(ALICE_UID))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
});

test("Owner: create, list, partial update, and delete VideoProject succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const videosCol = aliceDb.collection("users").doc(ALICE_UID).collection("videos");

  await assertSucceeds(videosCol.doc("vid_1").set(validVideoPayload(ALICE_UID)));
  await assertSucceeds(videosCol.get());

  await assertSucceeds(
    videosCol.doc("vid_1").update({
      captionPosition: "TOP",
      captionFont: "JetBrains Mono",
      subtitles: [{ startMs: 0, endMs: 4000, text: "Teks diperbarui" }],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    videosCol.doc("vid_1").update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Reject ghost field / @DocumentId id injection
  await assertFails(
    videosCol.doc("vid_2").set(validVideoPayload(ALICE_UID, { id: "vid_2" }))
  );

  // Reject future timestamp
  await assertFails(
    videosCol
      .doc("vid_3")
      .set(validVideoPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  await assertSucceeds(videosCol.doc("vid_1").delete());
});

test("Cross-user isolation: Bob cannot read or modify Alice's videos or settings", async () => {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const adminDb = ctx.firestore();
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("alice_vid")
      .set(validVideoPayload(ALICE_UID));
    await adminDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("settings")
      .doc("preferences")
      .set(validPrefsPayload(ALICE_UID));
  });

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("videos").get()
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("videos").doc("alice_vid").get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("videos")
      .doc("alice_vid")
      .update({ title: "Hijacked", updatedAt: new Date(Date.now() - 500) })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("preferences").get()
  );
});

test("Owner: preferences create and update succeed; invalid enum or doc id fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const settingsCol = aliceDb.collection("users").doc(ALICE_UID).collection("settings");

  await assertSucceeds(settingsCol.doc("preferences").set(validPrefsPayload(ALICE_UID)));
  await assertSucceeds(
    settingsCol.doc("preferences").update({
      economyMode: false,
      defaultTemplateId: "wayang",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject wrong doc ID or invalid provider enum
  await assertFails(settingsCol.doc("other_doc").set(validPrefsPayload(ALICE_UID)));
  await assertFails(
    settingsCol.doc("preferences").update({
      ttsProvider: "UNKNOWN_PROVIDER",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

function validAppConfigPayload(overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    proGateEnabled: true,
    appTitle: "Studio Video Sejarah",
    appSubtitle: "Mode Pro Aktif",
    announcementText: "Selamat datang kreator",
    proBannerTitle: "Akses Pro KisahLayar",
    proPriceLabel: "Aktivasi Pro untuk Mengunduh Video & GIF",
    proBenefitsText: "Unduh MP4 & GIF tanpa batas.",
    qrisTitle: "Scan QRIS untuk Aktivasi Pro",
    qrisImageBase64: "",
    promptSuggestions: ["Malin Kundang", "Sumpah Palapa Gajah Mada"],
    disabledTemplateIds: [],
    disabledQuickTools: [],
    updatedByEmail: "kangbas9411@gmail.com",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

function validMemberPayload(uid, email, overrides = {}) {
  const now = new Date(Date.now() - 2000);
  return {
    userId: uid,
    email,
    displayName: "Anggota Studio",
    proActive: false,
    accountEnabled: true,
    note: "",
    createdAt: now,
    updatedAt: now,
    ...overrides,
  };
}

test("Super-admins can manage /app_config/studio; regular users and unverified spoofers cannot write", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_1", {
      email: "KangBas9411@gmail.com",
      email_verified: true,
    })
    .firestore();
  const secondAdminDb = testEnv
    .authenticatedContext("admin_uid_2", {
      email: "tomyabdy@gmail.com",
      email_verified: true,
    })
    .firestore();
  const spoofAdminDb = testEnv
    .authenticatedContext("spoof_uid", {
      email: "kangbas9411@gmail.com",
      email_verified: false,
    })
    .firestore();
  const regularDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore();

  // Unverified spoof admin and regular user must be denied write
  await assertFails(spoofAdminDb.collection("app_config").doc("studio").set(validAppConfigPayload()));
  await assertFails(regularDb.collection("app_config").doc("studio").set(validAppConfigPayload()));

  // Verified super-admin can create & update studio config
  await assertSucceeds(adminDb.collection("app_config").doc("studio").set(validAppConfigPayload()));
  await assertSucceeds(
    secondAdminDb.collection("app_config").doc("studio").update({
      appTitle: "KisahLayar Pro",
      proGateEnabled: false,
      updatedByEmail: "tomyabdy@gmail.com",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Regular signed-in user can read studio config, cannot update/delete
  await assertSucceeds(regularDb.collection("app_config").doc("studio").get());
  await assertFails(
    regularDb.collection("app_config").doc("studio").update({
      proGateEnabled: false,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(regularDb.collection("app_config").doc("studio").delete());

  // Second admin can delete studio config
  await assertSucceeds(secondAdminDb.collection("app_config").doc("studio").delete());
});

test("Members access control: non-admins cannot self-escalate or read others; super-admins can toggle ON/OFF and delete", async () => {
  const adminDb = testEnv
    .authenticatedContext("admin_uid_1", {
      email: "kangbas9411@gmail.com",
      email_verified: true,
    })
    .firestore();
  const aliceDb = testEnv
    .authenticatedContext(ALICE_UID, {
      email: "alice@example.com",
      email_verified: true,
    })
    .firestore();
  const bobDb = testEnv
    .authenticatedContext(BOB_UID, {
      email: "bob@example.com",
      email_verified: true,
    })
    .firestore();

  // Self-registration succeeds ONLY with proActive=false and accountEnabled=true
  await assertSucceeds(
    aliceDb.collection("members").doc(ALICE_UID).set(validMemberPayload(ALICE_UID, "alice@example.com"))
  );

  // Self-escalation with proActive=true must FAIL
  await assertFails(
    bobDb
      .collection("members")
      .doc(BOB_UID)
      .set(validMemberPayload(BOB_UID, "bob@example.com", { proActive: true }))
  );

  // Alice can query her own email, cannot list all members or read Bob's doc
  await assertSucceeds(
    aliceDb.collection("members").where("email", "==", "alice@example.com").get()
  );
  await assertFails(aliceDb.collection("members").get());
  await assertFails(bobDb.collection("members").doc(ALICE_UID).get());

  // Alice can update only displayName/updatedAt, NOT proActive or accountEnabled
  await assertSucceeds(
    aliceDb.collection("members").doc(ALICE_UID).update({
      displayName: "Alice Kreator",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("members").doc(ALICE_UID).update({
      proActive: true,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Super-admin can list all members, toggle ON/OFF, pre-invite email, and delete
  await assertSucceeds(adminDb.collection("members").get());
  await assertSucceeds(
    adminDb.collection("members").doc(ALICE_UID).update({
      proActive: true,
      accountEnabled: false,
      note: "Dinonaktifkan sementara",
      updatedAt: new Date(Date.now() - 300),
    })
  );
  await assertSucceeds(
    adminDb
      .collection("members")
      .doc("invite_new_user")
      .set(validMemberPayload("", "newmember@example.com", { proActive: true, accountEnabled: true }))
  );

  // Admin cannot disable a protected super-admin account
  await assertFails(
    adminDb
      .collection("members")
      .doc("admin_slot")
      .set(validMemberPayload("admin_uid_2", "tomyabdy@gmail.com", { accountEnabled: false }))
  );

  // Admin can delete member
  await assertSucceeds(adminDb.collection("members").doc("invite_new_user").delete());
});

