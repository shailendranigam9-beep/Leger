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

function validInventoryPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    name: "Ceramic Coffee Mug",
    sku: "MUG-001",
    category: "Drinkware",
    unitPrice: 14.5,
    costPrice: 6.25,
    quantity: 42,
    lowStockThreshold: 10,
    unit: "pcs",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validBillPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    invoiceNumber: "INV-1001",
    customerName: "Walk-in Customer",
    customerPhone: "555-0192",
    status: "PENDING",
    items: [
      { itemId: "item_1", name: "Ceramic Coffee Mug", quantity: 2, unitPrice: 14.5 },
    ],
    subtotal: 29.0,
    discountPercent: 0,
    discountAmount: 0,
    taxPercent: 8.0,
    taxAmount: 2.32,
    total: 31.32,
    notes: "Counter pickup",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validSettingsPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    businessName: "Northside Goods",
    currencySymbol: "$",
    defaultTaxRate: 8.0,
    invoicePrefix: "INV",
    nextInvoiceSeq: 1001,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("Unauthenticated user cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("inventory").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("bills").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("settings").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").set(validInventoryPayload(ALICE_UID))
  );
});

test("Inventory: owner CRUD, quick stock update, and empty list succeed", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const invCol = aliceDb.collection("users").doc(ALICE_UID).collection("inventory");

  // Empty list must succeed
  await assertSucceeds(invCol.get());

  // Create without @DocumentId id field
  await assertSucceeds(invCol.doc("item_1").set(validInventoryPayload(ALICE_UID)));

  // Quick quantity-only update
  await assertSucceeds(
    invCol.doc("item_1").update({
      quantity: 37,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Full edit preserving createdAt
  await assertSucceeds(
    invCol.doc("item_1").update({
      name: "Stoneware Coffee Mug",
      unitPrice: 16.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner delete
  await assertSucceeds(invCol.doc("item_1").delete());
});

test("Inventory: rejects cross-user access, extra id field, negative stock, and future timestamp", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").set(validInventoryPayload(ALICE_UID))
  );

  // Cross-user read / write / delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").update({ quantity: 0, updatedAt: new Date(Date.now() - 500) }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").delete());

  // Ghost / @DocumentId field rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_2").set(validInventoryPayload(ALICE_UID, { id: "item_2" }))
  );

  // Negative quantity rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_3").set(validInventoryPayload(ALICE_UID, { quantity: -1 }))
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_4").set(validInventoryPayload(ALICE_UID, { createdAt: new Date(Date.now() + 60000) }))
  );

  // Immutable createdAt mutation rejected
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("inventory").doc("item_1").update({
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Bills: lifecycle transitions, terminal PAID lock, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const billsCol = aliceDb.collection("users").doc(ALICE_UID).collection("bills");

  // Create PENDING bill (without optional fields also works)
  await assertSucceeds(billsCol.doc("bill_1").set(validBillPayload(ALICE_UID)));

  // Optional fields omitted
  const minimalBill = validBillPayload(ALICE_UID, { invoiceNumber: "INV-1002" });
  delete minimalBill.customerPhone;
  delete minimalBill.notes;
  await assertSucceeds(billsCol.doc("bill_2").set(minimalBill));

  // Cross-user read denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_1").get());

  // Mark bill PAID
  await assertSucceeds(
    billsCol.doc("bill_1").update({
      status: "PAID",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Terminal state lock: cannot modify total or revert status once PAID
  await assertFails(
    billsCol.doc("bill_1").update({
      total: 1.0,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    billsCol.doc("bill_1").update({
      status: "PENDING",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Updating notes on PAID bill is still allowed
  await assertSucceeds(
    billsCol.doc("bill_1").update({
      notes: "Paid via card",
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Invalid status rejected
  await assertFails(
    billsCol.doc("bill_3").set(validBillPayload(ALICE_UID, { status: "VOIDED" }))
  );

  // Invalid id poisoning rejected
  await assertFails(
    billsCol.doc("bad id with spaces!").set(validBillPayload(ALICE_UID))
  );
});

test("Settings: owner can create, increment sequence, and update; others denied", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const profileRef = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("profile");

  await assertSucceeds(profileRef.set(validSettingsPayload(ALICE_UID)));

  await assertSucceeds(
    profileRef.update({
      nextInvoiceSeq: 1002,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(
    profileRef.update({
      businessName: "Northside Roasters",
      currencySymbol: "€",
      defaultTaxRate: 10.0,
      invoicePrefix: "NR",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("profile").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("profile").update({ nextInvoiceSeq: 9999, updatedAt: new Date(Date.now() - 400) }));

  // Out-of-bounds tax rate rejected
  await assertFails(
    profileRef.update({
      defaultTaxRate: 150,
      updatedAt: new Date(Date.now() - 300),
    })
  );
});
