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

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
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

test("Unauthenticated users cannot read or write any DayNote collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection(`users/${ALICE_UID}/tasks`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/priorities`).get());
  await assertFails(unauthDb.doc(`users/${ALICE_UID}/notes/daily`).get());
  await assertFails(unauthDb.doc(`users/${ALICE_UID}/aiPlans/latest`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/tasks/task_1`).set({
      title: "Sneaky task",
      timeSlot: "09:00 AM",
      priority: "HIGH",
      completed: false,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Owner can create, update, list, and delete tasks with valid Kotlin-aligned payloads", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);
  const tasksRef = aliceDb.collection(`users/${ALICE_UID}/tasks`);

  // Empty list query succeeds
  await assertSucceeds(tasksRef.get());

  // Valid create (no @DocumentId `id` field)
  await assertSucceeds(
    tasksRef.doc("task_1").set({
      title: "Finalize sprint review deck",
      timeSlot: "10:00 AM",
      priority: "HIGH",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid partial update (createdAt untouched)
  await assertSucceeds(
    tasksRef.doc("task_1").update({
      completed: true,
      updatedAt: updated,
    })
  );

  // Reject ghost field on create
  await assertFails(
    tasksRef.doc("task_ghost").set({
      id: "task_ghost",
      title: "Extra ID field",
      timeSlot: "",
      priority: "LOW",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid priority enum
  await assertFails(
    tasksRef.doc("task_bad_enum").set({
      title: "Wrong priority",
      timeSlot: "",
      priority: "URGENT",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject future timestamp
  await assertFails(
    tasksRef.doc("task_future").set({
      title: "Future timestamp",
      timeSlot: "",
      priority: "LOW",
      completed: false,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: created,
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    tasksRef.doc("task_1").update({
      createdAt: updated,
      updatedAt: updated,
    })
  );

  // Owner can delete
  await assertSucceeds(tasksRef.doc("task_1").delete());
});

test("Cross-user access to tasks, priorities, notes, and AI plans is denied", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (context) => {
    const db = context.firestore();
    await db.doc(`users/${BOB_UID}/tasks/b_task`).set({
      title: "Bob private task",
      timeSlot: "02:00 PM",
      priority: "MEDIUM",
      completed: false,
      createdAt: created,
      updatedAt: created,
    });
    await db.doc(`users/${BOB_UID}/priorities/slot_0`).set({
      slot: 0,
      text: "Bob secret goal",
      completed: false,
      createdAt: created,
      updatedAt: created,
    });
    await db.doc(`users/${BOB_UID}/notes/daily`).set({
      content: "Bob private notes",
      createdAt: created,
      updatedAt: created,
    });
    await db.doc(`users/${BOB_UID}/aiPlans/latest`).set({
      summary: "Bob plan",
      keyTakeaways: ["Private insight"],
      extractedTasks: [],
      timeBlocks: [],
      createdAt: created,
      updatedAt: created,
    });
  });

  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.doc(`users/${BOB_UID}/tasks/b_task`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/tasks/b_task`).delete());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/priorities/slot_0`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/notes/daily`).get());
  await assertFails(aliceDb.doc(`users/${BOB_UID}/aiPlans/latest`).get());
});

test("Owner can manage priorities, daily notes, and AI plan documents", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  // Priorities
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/priorities/slot_0`).set({
      slot: 0,
      text: "Ship DayNote cloud sync",
      completed: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/priorities/slot_0`).update({
      completed: true,
      updatedAt: updated,
    })
  );
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/priorities/slot_0`).update({
      slot: 1,
      updatedAt: updated,
    })
  );

  // Daily Note
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/notes/daily`).set({
      content: "## Meeting Notes\n- Finalize launch checklist",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/notes/daily`).update({
      content: "## Meeting Notes\n- Updated notes",
      updatedAt: updated,
    })
  );

  // AI Plan
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/aiPlans/latest`).set({
      summary: "Focus on deep work this morning.",
      keyTakeaways: ["Launch checklist nearly done"],
      extractedTasks: [{ title: "Review PR", priority: "HIGH", timeSlot: "09:30 AM" }],
      timeBlocks: [{ timeSlot: "09:00 AM - 10:30 AM", activity: "Deep Work", note: "Heads down" }],
      createdAt: created,
      updatedAt: created,
    })
  );
});
