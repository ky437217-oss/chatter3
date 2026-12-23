/* eslint-disable no-console */
/**
 * Local Firestore Emulator Load & VAPT Verification Script for Chatter.
 *
 * SAFETY: Strictly restricted to local emulator host (127.0.0.1 / localhost).
 * Refuses to execute against any remote or production endpoint.
 */
const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const fs = require("node:fs");
const path = require("node:path");

const rawHost = process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085";
const [host, portStr] = rawHost.split(":");
const port = parseInt(portStr, 10);

if (host !== "127.0.0.1" && host !== "localhost") {
  console.error(`Refusing to run load/VAPT check against non-local host: ${host}`);
  process.exit(1);
}

const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const past = (ms = 5000) => new Date(Date.now() - ms);

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1);
  return sorted[idx];
}

async function run() {
  const rulesPath = path.resolve(__dirname, "..", "firestore.rules");
  const rules = fs.readFileSync(rulesPath, "utf8");

  const testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: { rules, host, port },
  });

  const findings = [];
  const check = async (name, fn) => {
    try {
      await fn();
      findings.push({ name, status: "PASS" });
    } catch (err) {
      findings.push({ name, status: "FAIL", error: err.message });
    }
  };

  try {
    await testEnv.clearFirestore();

    const alice = testEnv.authenticatedContext("vapt_alice").firestore();
    const bob = testEnv.authenticatedContext("vapt_bob").firestore();
    const mallory = testEnv.authenticatedContext("vapt_mallory").firestore();
    const unauth = testEnv.unauthenticatedContext().firestore();
    const ts = past(10_000);

    // Seed baseline data
    await assertSucceeds(
      alice.collection("users").doc("vapt_alice").set({
        userId: "vapt_alice",
        displayName: "Alice",
        email: "alice@example.com",
        photoUrl: "https://example.com/alice.png",
        about: "Ready",
        online: true,
        lastSeenAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      alice.collection("conversations").doc("vapt_conv_1").set({
        type: "direct",
        title: "Bob",
        avatarColor: 1,
        createdBy: "vapt_alice",
        memberUids: ["vapt_alice", "vapt_bob"],
        memberNames: { vapt_alice: "Alice", vapt_bob: "Bob" },
        lastMessageText: "Hi",
        lastMessageSenderId: "vapt_alice",
        lastMessageSenderName: "Alice",
        lastMessageType: "text",
        lastMessageStatus: "sent",
        unreadCounts: { vapt_alice: 0, vapt_bob: 1 },
        mutedBy: [],
        pinnedBy: [],
        lastMessageAt: ts,
        createdAt: ts,
        updatedAt: ts,
      })
    );
    await assertSucceeds(
      alice.collection("statuses").doc("vapt_status_1").set({
        userId: "vapt_alice",
        userName: "Alice",
        text: "Hello Pulse",
        backgroundColorIndex: 2,
        visibility: "public",
        viewedBy: ["vapt_alice"],
        createdAt: ts,
        updatedAt: ts,
      })
    );

    // --- VAPT Security Checks ---
    await check("Unauthenticated read blocked on /users, /directory, /conversations, /statuses", async () => {
      await assertFails(unauth.collection("users").doc("vapt_alice").get());
      await assertFails(unauth.collection("directory").where("visibility", "==", "public").get());
      await assertFails(unauth.collection("conversations").doc("vapt_conv_1").get());
      await assertFails(unauth.collection("statuses").doc("vapt_status_1").get());
    });

    await check("Cross-user IDOR blocked on private profile and conversation", async () => {
      await assertFails(mallory.collection("users").doc("vapt_alice").get());
      await assertFails(mallory.collection("users").doc("vapt_alice").update({ about: "pwned", updatedAt: past(1000) }));
      await assertFails(mallory.collection("conversations").doc("vapt_conv_1").get());
      await assertFails(mallory.collection("conversations").doc("vapt_conv_1").delete());
    });

    await check("Unsafe URI schemes (javascript:, http:, file:, data:) rejected", async () => {
      const badUrls = [
        "javascript:alert(1)",
        "http://insecure.example.com/a.png",
        "file:///etc/passwd",
        "data:text/html,<script>alert(1)</script>",
      ];
      for (const bad of badUrls) {
        await assertFails(
          bob.collection("users").doc("vapt_bob").set({
            userId: "vapt_bob",
            displayName: "Bob",
            email: "bob@example.com",
            photoUrl: bad,
            about: "test",
            online: true,
            createdAt: ts,
            updatedAt: ts,
          })
        );
      }
    });

    await check("Oversized message payload (>2000 chars) rejected", async () => {
      await assertFails(
        alice.collection("conversations").doc("vapt_conv_1").collection("messages").doc("big_msg").set({
          conversationId: "vapt_conv_1",
          senderId: "vapt_alice",
          senderName: "Alice",
          memberUids: ["vapt_alice", "vapt_bob"],
          text: "A".repeat(2500),
          type: "text",
          status: "sent",
          reactions: {},
          starredBy: [],
          deleted: false,
          createdAt: past(2000),
          updatedAt: past(2000),
        })
      );
    });

    await check("Spoofed lastMessageSenderId on conversation create rejected", async () => {
      await assertFails(
        mallory.collection("conversations").doc("spoof_conv").set({
          type: "direct",
          title: "Spoof",
          avatarColor: 0,
          createdBy: "vapt_mallory",
          memberUids: ["vapt_mallory", "vapt_bob"],
          memberNames: { vapt_mallory: "Mallory", vapt_bob: "Bob" },
          lastMessageText: "Fake",
          lastMessageSenderId: "vapt_alice",
          lastMessageSenderName: "Alice",
          lastMessageType: "text",
          lastMessageStatus: "sent",
          unreadCounts: { vapt_mallory: 0, vapt_bob: 1 },
          createdAt: ts,
          updatedAt: ts,
        })
      );
    });

    await check("Status viewedBy overwrite/tampering rejected while self-append succeeds", async () => {
      await assertFails(
        bob.collection("statuses").doc("vapt_status_1").update({
          viewedBy: ["vapt_bob"],
          updatedAt: past(1000),
        })
      );
      await assertFails(
        bob.collection("statuses").doc("vapt_status_1").update({
          viewedBy: ["vapt_alice", "vapt_mallory"],
          updatedAt: past(1000),
        })
      );
      await assertSucceeds(
        bob.collection("statuses").doc("vapt_status_1").update({
          viewedBy: ["vapt_alice", "vapt_bob"],
          updatedAt: past(1000),
        })
      );
    });

    await check("Unexpected ghost field injection and future timestamp rejected", async () => {
      await assertFails(
        alice.collection("users").doc("vapt_alice").update({
          role: "superadmin",
          updatedAt: past(1000),
        })
      );
      await assertFails(
        alice.collection("users").doc("vapt_alice").update({
          about: "future",
          updatedAt: new Date(Date.now() + 120_000),
        })
      );
    });

    // --- Concurrent Burst Load Test (Emulator only) ---
    const totalWrites = 40;
    const writeStart = Date.now();
    const writeLatencies = [];
    const writePromises = Array.from({ length: totalWrites }, async (_, i) => {
      const t0 = Date.now();
      await alice
        .collection("conversations")
        .doc("vapt_conv_1")
        .collection("messages")
        .doc(`load_msg_${i}`)
        .set({
          conversationId: "vapt_conv_1",
          senderId: "vapt_alice",
          senderName: "Alice",
          memberUids: ["vapt_alice", "vapt_bob"],
          text: `Load test message #${i}`,
          type: "text",
          status: "sent",
          reactions: {},
          starredBy: [],
          deleted: false,
          createdAt: past(1000),
          updatedAt: past(1000),
        });
      writeLatencies.push(Date.now() - t0);
    });
    await Promise.all(writePromises);
    const writeDurationMs = Math.max(1, Date.now() - writeStart);
    writeLatencies.sort((a, b) => a - b);

    const totalReads = 40;
    const readStart = Date.now();
    const readLatencies = [];
    const readPromises = Array.from({ length: totalReads }, async () => {
      const t0 = Date.now();
      await bob
        .collection("conversations")
        .doc("vapt_conv_1")
        .collection("messages")
        .where("memberUids", "array-contains", "vapt_bob")
        .get();
      readLatencies.push(Date.now() - t0);
    });
    await Promise.all(readPromises);
    const readDurationMs = Math.max(1, Date.now() - readStart);
    readLatencies.sort((a, b) => a - b);

    console.log("=== Chatter Local VAPT Report ===");
    let failed = 0;
    for (const f of findings) {
      if (f.status === "FAIL") {
        failed++;
        console.error(`[FAIL] ${f.name}: ${f.error}`);
      } else {
        console.log(`[PASS] ${f.name}`);
      }
    }

    console.log("\n=== Chatter Local Emulator Burst Load Report ===");
    console.log(
      `Writes: ${totalWrites} concurrent in ${writeDurationMs}ms ` +
        `(${((totalWrites * 1000) / writeDurationMs).toFixed(1)} ops/s) | ` +
        `p50=${percentile(writeLatencies, 50)}ms p95=${percentile(writeLatencies, 95)}ms p99=${percentile(writeLatencies, 99)}ms`
    );
    console.log(
      `Reads:  ${totalReads} concurrent in ${readDurationMs}ms ` +
        `(${((totalReads * 1000) / readDurationMs).toFixed(1)} ops/s) | ` +
        `p50=${percentile(readLatencies, 50)}ms p95=${percentile(readLatencies, 95)}ms p99=${percentile(readLatencies, 99)}ms`
    );

    if (failed > 0) {
      process.exitCode = 1;
    }
  } finally {
    await testEnv.cleanup();
  }
}

run().catch((err) => {
  console.error("Load/VAPT check crashed:", err);
  process.exit(1);
});
