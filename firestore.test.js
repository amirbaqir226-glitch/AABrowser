const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validTicketPayload(uid) {
  const now = new Date(Date.now() - 1000);
  return {
    userId: uid,
    userGmail: "amirbaqir775@gmail.com",
    developerEmail: "iraqicoders723@gmail.com",
    brandRelayEmail: "relay@iraqicoders-bridge.com",
    initialMessage: "مرحباً، أحتاج إلى مساعدة في التطبيق.",
    status: "WAITING_SHORT",
    simulatedDaysOffset: 0,
    reminderCount: 1,
    developerBlocked: false,
    gmailCopyDispatched: false,
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated user cannot list, read, or create tickets", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("tickets").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_1").set(validTicketPayload(ALICE_UID))
  );
});

test("Cross-user access to tickets and messages is rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_1").set(validTicketPayload(ALICE_UID))
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tickets").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_1").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_1").update({
      status: "WAITING_YEARS",
      simulatedDaysOffset: 10,
      reminderCount: 2,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create ticket with optional attachments, progress waiting, and block developer for AI takeover", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const ticketRef = aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_1");

  await assertSucceeds(
    ticketRef.set({
      ...validTicketPayload(ALICE_UID),
      attachmentImageName: "screenshot.png",
      attachmentImageUri: "content://media/picker/1",
    })
  );

  // Action 1: Progress waiting to WAITING_YEARS
  await assertSucceeds(
    ticketRef.update({
      status: "WAITING_YEARS",
      simulatedDaysOffset: 365,
      reminderCount: 3,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Parent-gated message creation succeeds
  await assertSucceeds(
    ticketRef.collection("messages").doc("msg_1").set({
      userId: ALICE_UID,
      ticketId: "ticket_1",
      senderRole: "BRAND_RELAY",
      senderLabel: "relay@iraqicoders-bridge.com",
      body: "تم إرسال تنبيه تذكير للمطور.",
      createdAt: new Date(Date.now() - 400),
    })
  );

  // Action 3: Block developer and AI replies
  await assertSucceeds(
    ticketRef.update({
      status: "DEVELOPER_BLOCKED_AI_REPLIED",
      simulatedDaysOffset: 1095,
      reminderCount: 5,
      developerBlocked: true,
      replySource: "AI_ASSISTANT",
      replyText: "تم حظر المطور عن التذكرة وتولي المساعد الذكي الرد.",
      gmailCopyDispatched: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Terminal state lock: cannot revert or overwrite replyText once resolved
  await assertFails(
    ticketRef.update({
      status: "DEVELOPER_REPLIED",
      replySource: "DEVELOPER",
      replyText: "Tampered reply",
      gmailCopyDispatched: true,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Shadow fields, DocumentId injection, future timestamps, and orphan messages are rejected", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();

  // DocumentId `id` field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_bad_1").set({
      ...validTicketPayload(ALICE_UID),
      id: "ticket_bad_1",
    })
  );

  // Ghost field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_bad_2").set({
      ...validTicketPayload(ALICE_UID),
      isAdmin: true,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("ticket_bad_3").set({
      ...validTicketPayload(ALICE_UID),
      createdAt: new Date(Date.now() + 60000),
    })
  );

  // Orphan message without parent ticket rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("tickets").doc("missing_ticket")
      .collection("messages").doc("msg_orphan").set({
        userId: ALICE_UID,
        ticketId: "missing_ticket",
        senderRole: "USER",
        senderLabel: "amirbaqir775@gmail.com",
        body: "Orphan",
        createdAt: new Date(Date.now() - 500),
      })
  );
});
