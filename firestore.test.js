const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const HOST_UID = "host_uid_1";
const GUEST_UID = "guest_uid_2";
const INTRUDER_UID = "intruder_uid_3";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastDate(offsetMs = 2000) {
  return new Date(Date.now() - offsetMs);
}

function makePlayer(uid, name, isHost, overrides = {}) {
  return {
    uid,
    name,
    avatarId: 0,
    hostFlag: isHost,
    score: 0,
    correctCount: 0,
    streak: 0,
    lastAnsweredQuestion: -1,
    lastAnswerIndex: -1,
    lastRemainingMs: 0,
    scoredQuestionIndex: -1,
    lastPointsEarned: 0,
    lastSpeedBonus: 0,
    ...overrides,
  };
}

function makeRoom(roomCode, hostUid, created = pastDate(5000)) {
  return {
    roomCode,
    hostUid,
    section: "SIRAH",
    difficulty: "EASY",
    status: "LOBBY",
    currentQuestionIndex: 0,
    totalQuestions: 5,
    questionStartedAtMs: 0,
    questionKey: "",
    questionText: "",
    questionCategoryAr: "",
    questionTopicAr: "",
    questionLevelAr: "",
    options: [],
    correctIndex: -1,
    players: {
      [hostUid]: makePlayer(hostUid, "أبو نادر", true),
    },
    createdAt: created,
    updatedAt: created,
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

// ---- 1. USERS COLLECTION ----

test("Users: unauthenticated cannot read or write profiles", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(HOST_UID).get());
  await assertFails(unauth.collection("users").get());
  await assertFails(
    unauth.collection("users").doc(HOST_UID).set({
      userId: HOST_UID,
      displayName: "ضيف",
      avatarId: 0,
      familyCode: "FAM-1234",
      createdAt: pastDate(),
      updatedAt: pastDate(),
    })
  );
});

test("Users: owner can create/update own profile; cross-user & ghost fields rejected", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const created = pastDate(10000);

  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).set({
      userId: HOST_UID,
      displayName: "أبو نادر",
      avatarId: 2,
      familyCode: "FAM-4829",
      lastRoomCode: "482913",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(hostDb.collection("users").doc(HOST_UID).get());

  // Partial update preserves immutable userId & createdAt
  await assertSucceeds(
    hostDb.collection("users").doc(HOST_UID).update({
      displayName: "عماد",
      familyCode: "FAM-9999",
      updatedAt: pastDate(1000),
    })
  );

  // Cross-user read & write rejected
  await assertFails(guestDb.collection("users").doc(HOST_UID).get());
  await assertFails(
    guestDb.collection("users").doc(HOST_UID).update({
      displayName: "مخترق",
      updatedAt: pastDate(500),
    })
  );

  // List collection rejected
  await assertFails(hostDb.collection("users").get());

  // Ghost field & future timestamp rejected
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID,
      displayName: "سارة",
      avatarId: 1,
      familyCode: "FAM-4829",
      isAdmin: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    guestDb.collection("users").doc(GUEST_UID).set({
      userId: GUEST_UID,
      displayName: "سارة",
      avatarId: 1,
      familyCode: "FAM-4829",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );
});

// ---- 2. ONLINE ROOMS COLLECTION ----

test("Rooms: unauthenticated & listing are strictly denied", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();

  await assertFails(unauth.collection("rooms").doc("482913").get());
  await assertFails(unauth.collection("rooms").doc("482913").set(makeRoom("482913", HOST_UID)));
  await assertFails(hostDb.collection("rooms").get());
});

test("Rooms: full multiplayer lifecycle (create, join, active without leak, answer, reveal, podium terminal lock)", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const roomRefHost = hostDb.collection("rooms").doc("482913");
  const roomRefGuest = guestDb.collection("rooms").doc("482913");

  // 1. Host creates room
  await assertSucceeds(roomRefHost.set(makeRoom("482913", HOST_UID)));

  // 2. Guest reads by 6-digit code and joins by adding ONLY their own players[GUEST_UID] entry
  await assertSucceeds(roomRefGuest.get());
  await assertSucceeds(
    roomRefGuest.update({
      [`players.${GUEST_UID}`]: makePlayer(GUEST_UID, "سارة", false, { avatarId: 4 }),
      updatedAt: pastDate(1500),
    })
  );

  // Guest CANNOT spoof hostFlag=true or modify host's entry or change section
  await assertFails(
    roomRefGuest.update({
      [`players.${GUEST_UID}`]: makePlayer(GUEST_UID, "سارة", true),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    roomRefGuest.update({
      [`players.${HOST_UID}`]: makePlayer(HOST_UID, "مخترق", true, { score: 0 }),
      updatedAt: pastDate(1000),
    })
  );
  await assertFails(
    roomRefGuest.update({
      section: "QURAN",
      updatedAt: pastDate(1000),
    })
  );

  // 3. Host updates lobby settings
  await assertSucceeds(
    roomRefHost.update({
      section: "GENERAL",
      difficulty: "MEDIUM",
      updatedAt: pastDate(1200),
    })
  );

  // 4. Host cannot publish correctIndex != -1 during ACTIVE phase (anti-cheat)
  await assertFails(
    roomRefHost.update({
      status: "ACTIVE",
      currentQuestionIndex: 0,
      questionStartedAtMs: Date.now(),
      questionKey: "history:sirah:level1:1",
      questionText: "في أي غزوة قُتل أبو جهل؟",
      questionCategoryAr: "التاريخ",
      questionTopicAr: "العهد النبوي",
      questionLevelAr: "سهل",
      options: ["بدر الكبرى", "أحد", "الخندق"],
      correctIndex: 0,
      updatedAt: pastDate(1000),
    })
  );

  // 5. Host starts Question 1 cleanly with correctIndex = -1
  await assertSucceeds(
    roomRefHost.update({
      status: "ACTIVE",
      currentQuestionIndex: 0,
      questionStartedAtMs: Date.now(),
      questionKey: "history:sirah:level1:1",
      questionText: "في أي غزوة قُتل أبو جهل؟",
      questionCategoryAr: "التاريخ",
      questionTopicAr: "العهد النبوي",
      questionLevelAr: "سهل",
      options: ["بدر الكبرى", "أحد", "الخندق"],
      correctIndex: -1,
      sourceLink: null,
      quickFact: null,
      updatedAt: pastDate(1000),
    })
  );

  // 6. Guest locks their answer
  await assertSucceeds(
    roomRefGuest.update({
      [`players.${GUEST_UID}`]: makePlayer(GUEST_UID, "سارة", false, {
        avatarId: 4,
        lastAnsweredQuestion: 0,
        lastAnswerIndex: 0,
        lastRemainingMs: 8500,
      }),
      updatedAt: pastDate(800),
    })
  );

  // 7. Host transitions to REVEAL with correctIndex & sourceLink
  await assertSucceeds(
    roomRefHost.update({
      status: "REVEAL",
      correctIndex: 0,
      sourceLink: "https://dorar.net/history/1",
      quickFact: null,
      updatedAt: pastDate(600),
    })
  );

  // 8. Guest records own score
  await assertSucceeds(
    roomRefGuest.update({
      [`players.${GUEST_UID}`]: makePlayer(GUEST_UID, "سارة", false, {
        avatarId: 4,
        score: 854,
        correctCount: 1,
        streak: 1,
        lastAnsweredQuestion: 0,
        lastAnswerIndex: 0,
        lastRemainingMs: 8500,
        scoredQuestionIndex: 0,
        lastPointsEarned: 854,
        lastSpeedBonus: 354,
      }),
      updatedAt: pastDate(500),
    })
  );

  // 9. Host transitions to terminal PODIUM
  await assertSucceeds(
    roomRefHost.update({
      status: "PODIUM",
      updatedAt: pastDate(300),
    })
  );

  // 10. Terminal state lock: no further updates allowed after PODIUM
  await assertFails(
    roomRefHost.update({
      status: "LOBBY",
      updatedAt: pastDate(100),
    })
  );
  await assertFails(
    roomRefGuest.update({
      [`players.${GUEST_UID}`]: makePlayer(GUEST_UID, "سارة", false, { score: 9999 }),
      updatedAt: pastDate(100),
    })
  );
});

// ---- 3. FAMILY CHALLENGES (FRIDAY & RAMADAN) ----

test("FamilyChallenges: 1 attempt per user enforced, cross-user tamper & list denied", async () => {
  const hostDb = testEnv.authenticatedContext(HOST_UID).firestore();
  const guestDb = testEnv.authenticatedContext(GUEST_UID).firestore();
  const intruderDb = testEnv.authenticatedContext(INTRUDER_UID).firestore();

  const docId = "FAM-4829__FRIDAY_2026_12_18";
  const created = pastDate(8000);

  // Listing across families is forbidden
  await assertFails(hostDb.collection("family_challenges").get());

  // Host creates the period doc with their single attempt
  await assertSucceeds(
    hostDb.collection("family_challenges").doc(docId).set({
      familyCode: "FAM-4829",
      periodKey: "FRIDAY_2026_12_18",
      createdByUid: HOST_UID,
      entries: {
        [HOST_UID]: {
          uid: HOST_UID,
          playerName: "أبو نادر",
          avatarId: 0,
          score: 3800,
          correctCount: 4,
          totalQuestions: 5,
          completedAtMs: Date.now() - 5000,
        },
      },
      createdAt: created,
      updatedAt: created,
    })
  );

  // Host CANNOT submit a second attempt in the same period
  await assertFails(
    hostDb.collection("family_challenges").doc(docId).update({
      [`entries.${HOST_UID}`]: {
        uid: HOST_UID,
        playerName: "أبو نادر",
        avatarId: 0,
        score: 5000,
        correctCount: 5,
        totalQuestions: 5,
        completedAtMs: Date.now(),
      },
      updatedAt: pastDate(1000),
    })
  );

  // Guest family member submits their single attempt
  await assertSucceeds(
    guestDb.collection("family_challenges").doc(docId).update({
      [`entries.${GUEST_UID}`]: {
        uid: GUEST_UID,
        playerName: "سارة",
        avatarId: 3,
        score: 4200,
        correctCount: 5,
        totalQuestions: 5,
        completedAtMs: Date.now() - 2000,
      },
      updatedAt: pastDate(1000),
    })
  );

  // Intruder cannot overwrite host's score or delete doc
  await assertFails(
    intruderDb.collection("family_challenges").doc(docId).update({
      [`entries.${HOST_UID}`]: {
        uid: HOST_UID,
        playerName: "مخترق",
        avatarId: 0,
        score: 0,
        correctCount: 0,
        totalQuestions: 5,
        completedAtMs: Date.now(),
      },
      updatedAt: pastDate(500),
    })
  );
  await assertFails(hostDb.collection("family_challenges").doc(docId).delete());
});
