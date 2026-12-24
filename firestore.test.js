const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_001";
const BOB_UID = "bob_uid_002";
const CAROL_UID = "carol_uid_003";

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

const past = (ms = 5000) => new Date(Date.now() - ms);

test("Unauthenticated users are denied across all collections", async () => {
  const unauth = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauth.collection("users").doc(ALICE_UID).get());
  await assertFails(unauth.collection("directory").where("visibility", "==", "public").get());
  await assertFails(unauth.collection("conversations").where("memberUids", "array-contains", ALICE_UID).get());
  await assertFails(unauth.collection("statuses").where("visibility", "==", "public").get());
});

test("Private user profiles enforce owner-only access and block PII leaks", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past();

  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      email: "alice@example.com",
      about: "Hey there! I am using Chatter.",
      online: true,
      lastSeenAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Owner update
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).update({
      about: "Coffee first.",
      updatedAt: past(1000),
    })
  );

  // Bob cannot read or modify Alice's private profile
  await assertFails(bob.collection("users").doc(ALICE_UID).get());
  await assertFails(bob.collection("users").doc(ALICE_UID).update({ about: "Hacked", updatedAt: past(1000) }));

  // Listing /users is denied
  await assertFails(alice.collection("users").get());

  // Shadow ghost field is rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: past(1000),
    })
  );

  // Future timestamp rejected
  await assertFails(
    alice.collection("users").doc(ALICE_UID).update({
      about: "Time traveler",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Public directory allows filtered public list without PII", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past();

  await assertSucceeds(
    alice.collection("directory").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Alice",
      about: "Available",
      online: true,
      visibility: "public",
      lastSeenAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject email PII inside directory
  await assertFails(
    bob.collection("directory").doc(BOB_UID).set({
      userId: BOB_UID,
      displayName: "Bob",
      email: "bob@example.com",
      about: "Available",
      online: true,
      visibility: "public",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Filtered query succeeds, unfiltered fails
  await assertSucceeds(bob.collection("directory").where("visibility", "==", "public").get());
  await assertFails(bob.collection("directory").get());
});

test("Conversations and messages enforce member isolation and immutable fields", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();
  const convId = "group_team_001";
  const ts = past(10000);

  await assertSucceeds(
    alice.collection("conversations").doc(convId).set({
      type: "group",
      title: "Design Team",
      description: "Daily standup notes",
      avatarColor: 0,
      createdBy: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID],
      memberNames: { [ALICE_UID]: "Alice", [BOB_UID]: "Bob" },
      lastMessageText: "",
      lastMessageSenderId: ALICE_UID,
      lastMessageSenderName: "Alice",
      lastMessageType: "system",
      lastMessageStatus: "sent",
      unreadCounts: { [ALICE_UID]: 0, [BOB_UID]: 0 },
      mutedBy: [],
      pinnedBy: [],
      lastMessageAt: ts,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Carol (non-member) denied get & list
  await assertFails(carol.collection("conversations").doc(convId).get());
  await assertSucceeds(bob.collection("conversations").where("memberUids", "array-contains", BOB_UID).get());
  await assertFails(bob.collection("conversations").get());

  // Alice creates a message
  await assertSucceeds(
    alice.collection("conversations").doc(convId).collection("messages").doc("msg_001").set({
      conversationId: convId,
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Hello team!",
      type: "text",
      status: "sent",
      reactions: {},
      starredBy: [],
      deleted: false,
      createdAt: past(5000),
      updatedAt: past(5000),
    })
  );

  // Reject message with extra `id` field
  await assertFails(
    alice.collection("conversations").doc(convId).collection("messages").doc("msg_002").set({
      id: "msg_002",
      conversationId: convId,
      senderId: ALICE_UID,
      senderName: "Alice",
      memberUids: [ALICE_UID, BOB_UID],
      text: "Should fail",
      type: "text",
      status: "sent",
      reactions: {},
      starredBy: [],
      deleted: false,
      createdAt: past(5000),
      updatedAt: past(5000),
    })
  );

  // Bob can query messages and react/mark read
  await assertSucceeds(
    bob.collection("conversations").doc(convId).collection("messages")
      .where("memberUids", "array-contains", BOB_UID)
      .get()
  );
  await assertSucceeds(
    bob.collection("conversations").doc(convId).collection("messages").doc("msg_001").update({
      reactions: { [BOB_UID]: "👍" },
      status: "read",
      updatedAt: past(1000),
    })
  );

  // Bob cannot edit Alice's message text
  await assertFails(
    bob.collection("conversations").doc(convId).collection("messages").doc("msg_001").update({
      text: "Tampered!",
      deleted: false,
      updatedAt: past(1000),
    })
  );

  // Carol cannot read or create messages in Alice & Bob's chat
  await assertFails(carol.collection("conversations").doc(convId).collection("messages").doc("msg_001").get());
  await assertFails(
    carol.collection("conversations").doc(convId).collection("messages").doc("msg_003").set({
      conversationId: convId,
      senderId: CAROL_UID,
      senderName: "Carol",
      memberUids: [ALICE_UID, BOB_UID, CAROL_UID],
      text: "Intruder!",
      type: "text",
      status: "sent",
      reactions: {},
      starredBy: [],
      deleted: false,
      createdAt: past(1000),
      updatedAt: past(1000),
    })
  );
});

test("Statuses and user call logs obey security invariants", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const ts = past(5000);

  await assertSucceeds(
    alice.collection("statuses").doc("status_1").set({
      userId: ALICE_UID,
      userName: "Alice",
      text: "Shipping Chatter today!",
      backgroundColorIndex: 2,
      visibility: "public",
      viewedBy: [ALICE_UID],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(bob.collection("statuses").where("visibility", "==", "public").get());
  await assertSucceeds(
    bob.collection("statuses").doc("status_1").update({
      viewedBy: [ALICE_UID, BOB_UID],
      updatedAt: past(1000),
    })
  );
  await assertFails(
    bob.collection("statuses").doc("status_1").update({
      text: "Hijacked status",
      updatedAt: past(1000),
    })
  );

  // Call logs under /users/{uid}/calls
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("calls").doc("call_1").set({
      peerId: BOB_UID,
      peerName: "Bob",
      callType: "voice",
      direction: "outgoing",
      durationSec: 120,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("calls").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("calls").get());
});

test("Saved contacts, phoneIndex lookup, and callRooms enforce zero-trust rules", async () => {
  const alice = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bob = testEnv.authenticatedContext(BOB_UID).firestore();
  const carol = testEnv.authenticatedContext(CAROL_UID).firestore();
  const ts = past(5000);

  // Saved contacts are strictly owner-only
  await assertSucceeds(
    alice.collection("users").doc(ALICE_UID).collection("savedContacts").doc("num_919876543210").set({
      name: "Bob Mobile",
      phoneDisplay: "+91 98765 43210",
      phoneNormalized: "919876543210",
      linkedUserId: BOB_UID,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(alice.collection("users").doc(ALICE_UID).collection("savedContacts").get());
  await assertFails(bob.collection("users").doc(ALICE_UID).collection("savedContacts").get());

  // Phone index allows exact get, denies list scraping
  await assertSucceeds(
    bob.collection("phoneIndex").doc("919876543210").set({
      userId: BOB_UID,
      displayName: "Bob",
      about: "On Chatter",
      online: true,
      updatedAt: ts,
    })
  );
  await assertSucceeds(alice.collection("phoneIndex").doc("919876543210").get());
  await assertFails(alice.collection("phoneIndex").get());
  await assertFails(carol.collection("phoneIndex").doc("919876543210").delete());

  // Call rooms enforce member-only signaling
  await assertSucceeds(
    alice.collection("callRooms").doc("room_001").set({
      callerId: ALICE_UID,
      callerName: "Alice",
      calleeId: BOB_UID,
      calleeName: "Bob",
      memberUids: [ALICE_UID, BOB_UID],
      callType: "video",
      status: "ringing",
      callerMuted: false,
      calleeMuted: false,
      callerVideoOn: true,
      calleeVideoOn: true,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bob.collection("callRooms").doc("room_001").update({ status: "active", updatedAt: past(1000) }));
  await assertFails(carol.collection("callRooms").doc("room_001").get());
  await assertFails(carol.collection("callRooms").doc("room_001").update({ status: "ended", updatedAt: past(1000) }));
});

