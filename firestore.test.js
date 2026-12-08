const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_1";
const BOB_UID = "bob_uid_2";
const CHARLIE_UID = "charlie_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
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

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").where("discoverable", "==", true).get());
  await assertFails(unauth.collection("locations").where("allowedViewerUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("roadAlerts").where("active", "==", true).get());
  await assertFails(unauth.collection("speedSectors").where("active", "==", true).get());
  await assertFails(unauth.collection("meets").where("active", "==", true).get());
  await assertFails(unauth.collection("cars").where("ownerUid", "==", ALICE_UID).get());
  await assertFails(unauth.collection("posts").where("visibility", "==", "PUBLIC").get());
});

test("UserProfile & GarageCar (with modItems + avatarBase64): owner mutations succeed, cross-user denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = pastDate(5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Justinas",
      handle: "@gt86",
      bio: "Naktinis vairuotojas",
      avatarBase64: "dGVzdGF2YXRhcg==",
      activeCarId: "",
      activeCarName: "BMW M340i",
      activeCarPowerKw: 275,
      activeCarColorHex: "#CCFF00",
      discoverable: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("cars").doc("car_1").set({
      ownerUid: ALICE_UID,
      make: "BMW",
      model: "M340i",
      year: 2022,
      powerKw: 275,
      engineDisplacement: "3.0 L",
      bodyStyle: "SEDAN",
      colorHex: "#00E5FF",
      plate: "TRS001",
      modItems: ["Stage 1 remap", "Akrapovič išmetimas", "BC Racing coilovers"],
      modsSummary: "Tvarkingas kasdienis ir savaitgalio projektas.",
      activeCar: true,
      publicVisible: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("cars").where("ownerUid", "==", ALICE_UID).where("publicVisible", "==", true).get()
  );

  await assertFails(
    bobDb.collection("cars").doc("car_1").update({
      powerKw: 999,
      updatedAt: pastDate(1000),
    })
  );
});

test("ChatRoom first-message get(non-existent) + create + message send works cleanly", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(4000);
  const pairId = `${ALICE_UID}_${BOB_UID}`;

  // First-time check on non-existent chatRoom MUST succeed
  const missingSnap = await assertSucceeds(aliceDb.collection("chatRooms").doc(pairId).get());
  if (missingSnap.exists) {
    throw new Error("Expected room not to exist yet");
  }

  await assertSucceeds(
    aliceDb.collection("chatRooms").doc(pairId).set({
      memberUids: [ALICE_UID, BOB_UID],
      lastMessageText: "Labas, kur važiuojam?",
      lastSenderUid: ALICE_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    aliceDb.collection("chatRooms").doc(pairId).collection("messages").doc("msg_1").set({
      memberUids: [ALICE_UID, BOB_UID],
      senderUid: ALICE_UID,
      senderName: "Justinas",
      text: "Labas, kur važiuojam?",
      hasPhoto: false,
      createdAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("chatRooms").doc(pairId).collection("messages").where("memberUids", "array-contains", BOB_UID).get()
  );

  await assertFails(charlieDb.collection("chatRooms").doc(pairId).get());
  await assertFails(charlieDb.collection("chatRooms").doc(pairId).collection("messages").doc("msg_1").get());
});

test("CarPost + Comments: PUBLIC visible & commentable; FRIENDS strictly limited to allowedViewerUids", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(4000);

  await assertSucceeds(
    aliceDb.collection("posts").doc("post_public").set({
      authorUid: ALICE_UID,
      authorName: "Justinas",
      authorHandle: "@gt86",
      photoBase64: "dGVzdHBob3RvMTIzNDU2",
      caption: "Naktinis Vilnius",
      carId: "car_1",
      carLabel: "BMW M340i • 275 kW",
      taggedDriverUids: [BOB_UID],
      taggedDriverLabels: [`${BOB_UID}|Tomas (@tomas)`],
      taggedCarLabels: ["Porsche 911 GT3 • Tomas"],
      visibility: "PUBLIC",
      allowedViewerUids: [ALICE_UID, BOB_UID],
      likedUids: [],
      commentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob comments on Alice's public post & updates commentCount
  await assertSucceeds(
    bobDb.collection("posts").doc("post_public").collection("comments").doc("c_1").set({
      postId: "post_public",
      authorUid: BOB_UID,
      authorName: "Tomas",
      authorHandle: "@tomas",
      text: "Puikiai atrodo!",
      postVisibility: "PUBLIC",
      allowedViewerUids: [ALICE_UID],
      createdAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("posts").doc("post_public").update({
      commentCount: 1,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    charlieDb.collection("posts").doc("post_public").collection("comments").where("postVisibility", "==", "PUBLIC").get()
  );

  // Friends-only post (Alice + Bob)
  await assertSucceeds(
    aliceDb.collection("posts").doc("post_friends").set({
      authorUid: ALICE_UID,
      authorName: "Justinas",
      authorHandle: "@gt86",
      photoBase64: "dGVzdHBob3RvNzg5MDEy",
      caption: "Slaptas spotas draugams",
      carId: "",
      carLabel: "Porsche 911 GT3",
      visibility: "FRIENDS",
      allowedViewerUids: [ALICE_UID, BOB_UID],
      likedUids: [],
      commentCount: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    bobDb.collection("posts").doc("post_friends").collection("comments").doc("c_2").set({
      postId: "post_friends",
      authorUid: BOB_UID,
      authorName: "Tomas",
      authorHandle: "@tomas",
      text: "Atvažiuoju!",
      postVisibility: "FRIENDS",
      allowedViewerUids: [ALICE_UID, BOB_UID],
      createdAt: ts,
    })
  );

  // Charlie cannot read friends-only post or its comments, nor delete Bob's comment
  await assertFails(charlieDb.collection("posts").doc("post_friends").get());
  await assertFails(charlieDb.collection("posts").doc("post_friends").collection("comments").doc("c_2").get());
  await assertFails(charlieDb.collection("posts").doc("post_public").collection("comments").doc("c_1").delete());

  // Bob can delete his own comment; Alice can delete her own post
  await assertSucceeds(bobDb.collection("posts").doc("post_public").collection("comments").doc("c_1").delete());
  await assertSucceeds(aliceDb.collection("posts").doc("post_public").delete());
});

test("DriverLocation, RoadAlerts, Curved SpeedSectors & Meets enforce privacy & ownership", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const ts = pastDate(3000);

  await assertSucceeds(
    aliceDb.collection("locations").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Justinas",
      handle: "@gt86",
      carName: "BMW M340i",
      carPowerKw: 275,
      carColorHex: "#CCFF00",
      latitude: 54.6872,
      longitude: 25.2797,
      speedKmh: 74,
      heading: 120.0,
      presenceStatus: "AT_SPOT",
      spotName: "Vingio aikštelė",
      sharingActive: true,
      allowedViewerUids: [ALICE_UID, BOB_UID],
      updatedAt: ts,
    })
  );

  await assertSucceeds(bobDb.collection("locations").doc(ALICE_UID).get());
  await assertFails(charlieDb.collection("locations").doc(ALICE_UID).get());

  await assertSucceeds(
    aliceDb.collection("speedSectors").doc("sec_1").set({
      creatorUid: ALICE_UID,
      creatorName: "Justinas",
      name: "A1 Vilnius-Vievis",
      startLat: 54.687,
      startLng: 25.25,
      endLat: 54.71,
      endLng: 25.18,
      routePoints: ["54.68700,25.25000", "54.69500,25.22000", "54.70200,25.20000", "54.71000,25.18000"],
      distanceMeters: 4200,
      speedLimitKmh: 90,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("speedSectors").where("active", "==", true).get());
});

test("Admin security rules: ktvisOverrides, adminSettings, and cross-user roadAlerts moderation", async () => {
  const adminDb = testEnv.authenticatedContext("admin_uid_1", {
    email: "justinas2003@gmail.com",
    email_verified: true,
  }).firestore();
  const unverifiedAdminDb = testEnv.authenticatedContext("admin_uid_2", {
    email: "justinas2003@gmail.com",
    email_verified: false,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const ts = pastDate(3000);

  // Non-admin and unverified admin cannot access or write adminSettings
  await assertFails(bobDb.collection("adminSettings").doc("config").get());
  await assertFails(unverifiedAdminDb.collection("adminSettings").doc("config").get());
  await assertFails(
    bobDb.collection("adminSettings").doc("config").set({
      pinSalt: "0123456789abcdef0123456789abcdef",
      pinHash: "a".repeat(64),
      updatedByUid: BOB_UID,
      updatedAt: ts,
    })
  );

  // Verified admin can read (even before creation) and configure salted PIN hash
  await assertSucceeds(adminDb.collection("adminSettings").doc("config").get());
  await assertSucceeds(
    adminDb.collection("adminSettings").doc("config").set({
      pinSalt: "0123456789abcdef0123456789abcdef",
      pinHash: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      updatedByUid: "admin_uid_1",
      updatedAt: ts,
    })
  );

  // KTVIS overrides: non-admin denied write, admin succeeds, signed-in drivers can read
  await assertFails(
    bobDb.collection("ktvisOverrides").doc("ktvis_sec_1").set({
      sectorId: "ktvis_sec_1",
      sectorName: "A1 Vilnius-Kaunas",
      speedLimitKmh: 110,
      updatedByUid: BOB_UID,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("ktvisOverrides").doc("ktvis_sec_1").set({
      sectorId: "ktvis_sec_1",
      sectorName: "A1 Vilnius-Kaunas",
      speedLimitKmh: 110,
      hidden: false,
      overrideType: "SECTOR",
      updatedByUid: "admin_uid_1",
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    adminDb.collection("ktvisOverrides").doc("road_limit_1").set({
      sectorId: "road_limit_1",
      sectorName: "Geležinio Vilko g.",
      speedLimitKmh: 80,
      overrideType: "ROAD_LIMIT",
      latitude: 54.6982,
      longitude: 25.2615,
      radiusMeters: 250,
      updatedByUid: "admin_uid_1",
      updatedAt: ts,
    })
  );
  await assertSucceeds(adminDb.collection("ktvisOverrides").doc("road_limit_1").delete());
  await assertSucceeds(bobDb.collection("ktvisOverrides").get());

  // Road alerts: Bob creates alert, Charlie cannot edit/delete, Admin can edit type/note/active and delete
  await assertSucceeds(
    bobDb.collection("roadAlerts").doc("alert_1").set({
      reporterUid: BOB_UID,
      reporterName: "Tomas",
      reporterCar: "Audi S4",
      type: "POLICE",
      note: "Prie viaduko",
      latitude: 54.6872,
      longitude: 25.2797,
      confirmCount: 1,
      dismissCount: 0,
      votedUids: [BOB_UID],
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    testEnv.authenticatedContext(CHARLIE_UID).firestore().collection("roadAlerts").doc("alert_1").delete()
  );
  await assertSucceeds(
    adminDb.collection("roadAlerts").doc("alert_1").update({
      type: "SPEED_CAMERA",
      note: "Atnaujinta admino",
      active: false,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(adminDb.collection("roadAlerts").get());
  await assertSucceeds(adminDb.collection("roadAlerts").doc("alert_1").delete());
  await assertSucceeds(adminDb.collection("ktvisOverrides").doc("ktvis_sec_1").delete());

  // User-created speedSectors: Bob creates sector, Charlie cannot edit/delete, Bob can edit, Admin can edit and delete
  await assertSucceeds(
    bobDb.collection("speedSectors").doc("sec_bob_1").set({
      creatorUid: BOB_UID,
      creatorName: "Tomas",
      name: "Sektorius 90 km/h",
      startLat: 54.687,
      startLng: 25.25,
      endLat: 54.71,
      endLng: 25.18,
      routePoints: ["54.68700,25.25000", "54.71000,25.18000"],
      distanceMeters: 3100,
      speedLimitKmh: 90,
      active: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    testEnv.authenticatedContext(CHARLIE_UID).firestore().collection("speedSectors").doc("sec_bob_1").update({
      speedLimitKmh: 70,
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    testEnv.authenticatedContext(CHARLIE_UID).firestore().collection("speedSectors").doc("sec_bob_1").delete()
  );
  await assertSucceeds(
    bobDb.collection("speedSectors").doc("sec_bob_1").update({
      name: "A1 Sektorius 100 km/h",
      speedLimitKmh: 100,
      active: true,
      updatedAt: pastDate(1000),
    })
  );
  await assertSucceeds(
    adminDb.collection("speedSectors").doc("sec_bob_1").update({
      name: "A1 Sektorius 90 km/h (Admin)",
      speedLimitKmh: 90,
      active: false,
      updatedAt: pastDate(500),
    })
  );
  await assertSucceeds(adminDb.collection("speedSectors").get());
  await assertSucceeds(adminDb.collection("speedSectors").doc("sec_bob_1").delete());
});


