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

  // Hold/Park bill with optional holdTag succeeds
  await assertSucceeds(
    billsCol.doc("held_1").set(
      validBillPayload(ALICE_UID, {
        invoiceNumber: "INV-1003",
        status: "DRAFT",
        holdTag: "Table 2",
      })
    )
  );

  // Updating held bill tag and items in place succeeds
  await assertSucceeds(
    billsCol.doc("held_1").update({
      holdTag: "Red Shirt",
      items: [
        { itemId: "item_1", name: "Ceramic Coffee Mug", quantity: 3, unitPrice: 14.5 },
      ],
      subtotal: 43.5,
      taxAmount: 3.48,
      total: 46.98,
      updatedAt: new Date(Date.now() - 350),
    })
  );

  // Oversized holdTag (> 40 chars) rejected
  await assertFails(
    billsCol.doc("held_bad_tag").set(
      validBillPayload(ALICE_UID, {
        invoiceNumber: "INV-1004",
        status: "DRAFT",
        holdTag: "T".repeat(41),
      })
    )
  );

  // Finalizing held DRAFT bill into PENDING with Khata fields succeeds
  await assertSucceeds(
    billsCol.doc("held_1").update({
      status: "PENDING",
      holdTag: "",
      amountPaid: 10.0,
      creditAmount: 36.98,
      khataCustomerId: "cust_1",
      updatedAt: new Date(Date.now() - 300),
    })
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
      upiId: "northside@upi",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Empty optional upiId allowed
  await assertSucceeds(
    profileRef.update({
      upiId: "",
      updatedAt: new Date(Date.now() - 450),
    })
  );

  // Oversized upiId (> 100 chars) rejected
  await assertFails(
    profileRef.update({
      upiId: "a".repeat(101),
      updatedAt: new Date(Date.now() - 420),
    })
  );

  // Valid receipt customization fields update
  await assertSucceeds(
    profileRef.update({
      receiptPhone: "+91 98765 43210",
      receiptAddress: "14 MG Road, Indiranagar, Bengaluru 560038",
      receiptGstin: "29ABCDE1234F1Z5",
      receiptHeaderNote: "Original Tax Invoice",
      receiptFooterNote: "Goods once sold will not be returned.",
      updatedAt: new Date(Date.now() - 410),
    })
  );

  // Oversized receipt fields rejected
  await assertFails(
    profileRef.update({
      receiptPhone: "9".repeat(31),
      updatedAt: new Date(Date.now() - 405),
    })
  );
  await assertFails(
    profileRef.update({
      receiptAddress: "A".repeat(161),
      updatedAt: new Date(Date.now() - 405),
    })
  );
  await assertFails(
    profileRef.update({
      receiptGstin: "G".repeat(31),
      updatedAt: new Date(Date.now() - 405),
    })
  );
  await assertFails(
    profileRef.update({
      receiptHeaderNote: "H".repeat(201),
      updatedAt: new Date(Date.now() - 405),
    })
  );
  await assertFails(
    profileRef.update({
      receiptFooterNote: "F".repeat(201),
      updatedAt: new Date(Date.now() - 405),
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

function validKhataPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    customerName: "Ramesh Kumar",
    customerPhone: "9876543210",
    normalizedKey: "9876543210",
    currentBalance: 450.0,
    totalCreditGiven: 600.0,
    totalRepaid: 150.0,
    notes: "Monthly grocery account",
    lastActivityAt: past,
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

function validKhataEntryPayload(uid, customerId, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    customerId,
    type: "CREDIT",
    amount: 450.0,
    balanceAfter: 450.0,
    billId: "bill_100",
    invoiceNumber: "INV-1005",
    note: "Partial payment bill credit",
    createdAt: past,
    ...overrides,
  };
}

test("Khata: owner CRUD, append-only entries, optional bill credit fields, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const khataCol = aliceDb.collection("users").doc(ALICE_UID).collection("khata");
  const custRef = khataCol.doc("cust_1");
  const entriesCol = custRef.collection("entries");

  // Unauthenticated access denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("khata").get());

  // Empty list succeeds for owner
  await assertSucceeds(khataCol.get());

  // Create Khata account
  await assertSucceeds(custRef.set(validKhataPayload(ALICE_UID)));

  // Optional fields omitted works
  const minimalCust = validKhataPayload(ALICE_UID, { customerName: "Asha Devi", normalizedKey: "asha devi" });
  delete minimalCust.customerPhone;
  delete minimalCust.notes;
  await assertSucceeds(khataCol.doc("cust_2").set(minimalCust));

  // Cross-user read / update / delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").update({
    currentBalance: 0,
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").delete());

  // Negative balance rejected
  await assertFails(custRef.update({
    currentBalance: -10,
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Record partial payment update on account
  await assertSucceeds(custRef.update({
    currentBalance: 250.0,
    totalRepaid: 350.0,
    lastActivityAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Append-only entry create + read succeed
  await assertSucceeds(entriesCol.doc("entry_1").set(validKhataEntryPayload(ALICE_UID, "cust_1")));
  await assertSucceeds(entriesCol.doc("entry_2").set(validKhataEntryPayload(ALICE_UID, "cust_1", {
    type: "PAYMENT",
    amount: 200.0,
    balanceAfter: 250.0,
    billId: "",
    invoiceNumber: "",
    note: "Cash repayment",
  })));
  await assertSucceeds(entriesCol.get());

  // Entry mutation (update) is strictly denied (immutable audit log)
  await assertFails(entriesCol.doc("entry_1").update({ amount: 1.0 }));

  // Cross-user entry read / create denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").collection("entries").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").collection("entries").doc("entry_3").set(
    validKhataEntryPayload(BOB_UID, "cust_1")
  ));

  // Invalid entry type & zero amount rejected
  await assertFails(entriesCol.doc("entry_bad_type").set(validKhataEntryPayload(ALICE_UID, "cust_1", { type: "REFUND" })));
  await assertFails(entriesCol.doc("entry_zero").set(validKhataEntryPayload(ALICE_UID, "cust_1", { amount: 0 })));

  // Bill with optional Khata credit fields succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("bills").doc("bill_khata_1").set(
      validBillPayload(ALICE_UID, {
        invoiceNumber: "INV-1010",
        amountPaid: 10.0,
        creditAmount: 21.32,
        khataCustomerId: "cust_1",
      })
    )
  );

  // Owner delete
  await assertSucceeds(entriesCol.doc("entry_1").delete());
  await assertSucceeds(custRef.delete());
});

function validPurchasePayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    supplierName: "Apex Distributors",
    supplierPhone: "9876501234",
    invoiceNumber: "SUP-401",
    paymentStatus: "PARTIAL",
    items: [
      { itemId: "item_1", name: "Ceramic Coffee Mug", quantity: 20, unitCost: 5.5 },
    ],
    subtotal: 110.0,
    taxPercent: 10.0,
    taxAmount: 11.0,
    total: 121.0,
    amountPaid: 50.0,
    balanceDue: 71.0,
    notes: "Delivered at counter",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("Purchases: owner CRUD, payment-only updates, line-item lock, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const purchasesCol = aliceDb.collection("users").doc(ALICE_UID).collection("purchases");
  const pRef = purchasesCol.doc("purch_1");

  // Unauth denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("purchases").get());

  // Empty list succeeds for owner
  await assertSucceeds(purchasesCol.get());

  // Create valid partial purchase
  await assertSucceeds(pRef.set(validPurchasePayload(ALICE_UID)));

  // Optional fields omitted works
  const minimalPurchase = validPurchasePayload(ALICE_UID, { paymentStatus: "UNPAID", amountPaid: 0.0, balanceDue: 121.0 });
  delete minimalPurchase.supplierPhone;
  delete minimalPurchase.invoiceNumber;
  delete minimalPurchase.notes;
  await assertSucceeds(purchasesCol.doc("purch_2").set(minimalPurchase));

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchases").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchases").doc("purch_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchases").doc("purch_1").delete());

  // Overpayment rejected
  await assertFails(purchasesCol.doc("purch_overpay").set(validPurchasePayload(ALICE_UID, { amountPaid: 200.0, balanceDue: 0.0 })));

  // Invalid status rejected
  await assertFails(purchasesCol.doc("purch_bad").set(validPurchasePayload(ALICE_UID, { paymentStatus: "DRAFT" })));

  // Follow-up payment update allowed
  await assertSucceeds(pRef.update({
    amountPaid: 121.0,
    balanceDue: 0.0,
    paymentStatus: "PAID",
    notes: "Settled via UPI",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Mutating line items / total after creation is denied
  await assertFails(pRef.update({
    total: 10.0,
    updatedAt: new Date(Date.now() - 500),
  }));

  // Owner delete allowed
  await assertSucceeds(pRef.delete());
});

function validPurchaseReturnPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    returnNumber: "DN-1001",
    linkedPurchaseId: "purch_1",
    linkedInvoiceNumber: "SUP-401",
    supplierName: "Apex Distributors",
    supplierPhone: "9876501234",
    reason: "DAMAGED",
    settlementStatus: "PENDING_CREDIT",
    items: [
      { itemId: "item_1", name: "Ceramic Coffee Mug", quantity: 3, unitCost: 5.5 },
    ],
    subtotal: 16.5,
    taxPercent: 10.0,
    taxAmount: 1.65,
    total: 18.15,
    notes: "Cracked in transit",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("PurchaseReturns: owner CRUD, settlement-only updates, total lock, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const returnsCol = aliceDb.collection("users").doc(ALICE_UID).collection("purchaseReturns");
  const rRef = returnsCol.doc("ret_1");

  // Unauth denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("purchaseReturns").get());

  // Empty list succeeds for owner
  await assertSucceeds(returnsCol.get());

  // Create linked debit note
  await assertSucceeds(rRef.set(validPurchaseReturnPayload(ALICE_UID)));

  // Standalone debit note with optional fields omitted
  const standalone = validPurchaseReturnPayload(ALICE_UID, { reason: "UNSOLD" });
  delete standalone.returnNumber;
  delete standalone.linkedPurchaseId;
  delete standalone.linkedInvoiceNumber;
  delete standalone.supplierPhone;
  delete standalone.notes;
  await assertSucceeds(returnsCol.doc("ret_2").set(standalone));

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseReturns").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseReturns").doc("ret_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseReturns").doc("ret_1").update({
    settlementStatus: "REFUNDED",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseReturns").doc("ret_1").delete());

  // Invalid reason or settlement status rejected
  await assertFails(returnsCol.doc("ret_bad_reason").set(validPurchaseReturnPayload(ALICE_UID, { reason: "LOST" })));
  await assertFails(returnsCol.doc("ret_bad_status").set(validPurchaseReturnPayload(ALICE_UID, { settlementStatus: "PAID" })));

  // Empty items list rejected
  await assertFails(returnsCol.doc("ret_empty").set(validPurchaseReturnPayload(ALICE_UID, { items: [] })));

  // Allowed update: settlement status + notes only
  await assertSucceeds(rRef.update({
    settlementStatus: "ADJUSTED",
    notes: "Adjusted against next invoice",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertSucceeds(rRef.update({
    settlementStatus: "REFUNDED",
    updatedAt: new Date(Date.now() - 500),
  }));

  // Mutating financial total or supplierName after creation is denied
  await assertFails(rRef.update({
    total: 5.0,
    updatedAt: new Date(Date.now() - 400),
  }));
  await assertFails(rRef.update({
    supplierName: "Other Supplier",
    updatedAt: new Date(Date.now() - 400),
  }));

  // Owner delete allowed
  await assertSucceeds(rRef.delete());
});

function validVoiceShortcutPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    label: "Tea Pack",
    promptText: "2 chai patti, 1 sugar",
    defaultStatus: "PAID",
    languageTag: "en-IN",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("VoiceShortcuts: owner CRUD, optional fields, validation, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const col = aliceDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts");
  const ref = col.doc("sc_1");

  // Unauth denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts").get());

  // Empty list succeeds for owner
  await assertSucceeds(col.get());

  // Create full shortcut
  await assertSucceeds(ref.set(validVoiceShortcutPayload(ALICE_UID)));

  // Minimal shortcut (optional fields omitted)
  const minimal = validVoiceShortcutPayload(ALICE_UID, { label: "Quick Cash" });
  delete minimal.promptText;
  delete minimal.languageTag;
  await assertSucceeds(col.doc("sc_2").set(minimal));

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts").doc("sc_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts").doc("sc_1").update({
    label: "Hacked",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("voiceShortcuts").doc("sc_1").delete());

  // Invalid label length / status rejected
  await assertFails(col.doc("sc_bad_label").set(validVoiceShortcutPayload(ALICE_UID, { label: "A".repeat(29) })));
  await assertFails(col.doc("sc_bad_prompt").set(validVoiceShortcutPayload(ALICE_UID, { promptText: "P".repeat(201) })));
  await assertFails(col.doc("sc_bad_status").set(validVoiceShortcutPayload(ALICE_UID, { defaultStatus: "VOID" })));
  await assertFails(col.doc("sc_extra").set(validVoiceShortcutPayload(ALICE_UID, { id: "sc_extra" })));

  // Owner update preserving createdAt
  await assertSucceeds(ref.update({
    label: "Morning Tea Pack",
    promptText: "2 chai patti, 1 sugar, 1 milk",
    defaultStatus: "PENDING",
    languageTag: "hi-IN",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Immutable createdAt mutation rejected
  await assertFails(ref.update({
    createdAt: new Date(Date.now() - 500),
    updatedAt: new Date(Date.now() - 500),
  }));

  // Owner delete succeeds
  await assertSucceeds(ref.delete());
});

function validPurchaseOrderPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    poNumber: "PO-1001",
    supplierName: "Apex Distributors",
    supplierPhone: "9876501234",
    status: "DRAFT",
    items: [
      { itemId: "item_1", name: "Ceramic Coffee Mug", quantity: 16, unitCost: 5.5 },
    ],
    subtotal: 88.0,
    taxPercent: 10.0,
    taxAmount: 8.8,
    total: 96.8,
    linkedPurchaseId: "",
    notes: "Auto-drafted for low stock",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("PurchaseOrders: owner CRUD, status lifecycle, RECEIVED terminal lock, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const col = aliceDb.collection("users").doc(ALICE_UID).collection("purchaseOrders");
  const ref = col.doc("po_1");

  // Unauth denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("purchaseOrders").get());

  // Empty list succeeds for owner
  await assertSucceeds(col.get());

  // Create DRAFT PO
  await assertSucceeds(ref.set(validPurchaseOrderPayload(ALICE_UID)));

  // Minimal PO (optional fields omitted)
  const minimal = validPurchaseOrderPayload(ALICE_UID, { supplierName: "Metro Wholesale" });
  delete minimal.poNumber;
  delete minimal.supplierPhone;
  delete minimal.linkedPurchaseId;
  delete minimal.notes;
  await assertSucceeds(col.doc("po_2").set(minimal));

  // Cross-user access denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseOrders").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseOrders").doc("po_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseOrders").doc("po_1").update({
    status: "SENT",
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("purchaseOrders").doc("po_1").delete());

  // Reject invalid status, empty items, and ghost id field
  await assertFails(col.doc("po_bad_status").set(validPurchaseOrderPayload(ALICE_UID, { status: "CANCELLED" })));
  await assertFails(col.doc("po_empty").set(validPurchaseOrderPayload(ALICE_UID, { items: [] })));
  await assertFails(col.doc("po_ghost").set(validPurchaseOrderPayload(ALICE_UID, { id: "po_ghost" })));

  // Mark SENT and edit notes
  await assertSucceeds(ref.update({
    status: "SENT",
    notes: "Sent on WhatsApp",
    updatedAt: new Date(Date.now() - 1000),
  }));

  // Receive PO & link purchaseId
  await assertSucceeds(ref.update({
    status: "RECEIVED",
    linkedPurchaseId: "purch_42",
    updatedAt: new Date(Date.now() - 800),
  }));

  // Terminal state lock: cannot revert status or mutate total once RECEIVED
  await assertFails(ref.update({
    status: "DRAFT",
    updatedAt: new Date(Date.now() - 600),
  }));
  await assertFails(ref.update({
    total: 5.0,
    updatedAt: new Date(Date.now() - 600),
  }));

  // Updating notes on RECEIVED PO still allowed
  await assertSucceeds(ref.update({
    notes: "Delivered complete carton",
    updatedAt: new Date(Date.now() - 400),
  }));

  // Owner delete succeeds
  await assertSucceeds(ref.delete());
});

function validCashEntryPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    direction: "OUT",
    category: "TEA_SNACKS",
    title: "Staff tea and biscuits",
    amount: 120.5,
    paymentMode: "CASH",
    entryDateKey: "2026-12-22",
    notes: "Evening counter shift",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("CashEntries & paymentMode/paidAt: owner CRUD, validation, cross-user isolation, and backward compatibility", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const cashCol = aliceDb.collection("users").doc(ALICE_UID).collection("cashEntries");
  const cashRef = cashCol.doc("cash_1");

  // Unauthenticated denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("cashEntries").get());

  // Empty list succeeds for owner
  await assertSucceeds(cashCol.get());

  // Valid CashEntry create (with and without optional notes)
  await assertSucceeds(cashRef.set(validCashEntryPayload(ALICE_UID)));
  const minimalCash = validCashEntryPayload(ALICE_UID, {
    direction: "IN",
    category: "OWNER_CAPITAL",
    title: "Opening drawer float",
    paymentMode: "UPI",
  });
  delete minimalCash.notes;
  await assertSucceeds(cashCol.doc("cash_2").set(minimalCash));

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cashEntries").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cashEntries").doc("cash_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cashEntries").doc("cash_1").update({
    amount: 10,
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("cashEntries").doc("cash_1").delete());

  // Validation rejections
  await assertFails(cashCol.doc("bad_dir").set(validCashEntryPayload(ALICE_UID, { direction: "TRANSFER" })));
  await assertFails(cashCol.doc("bad_mode").set(validCashEntryPayload(ALICE_UID, { paymentMode: "CRYPTO" })));
  await assertFails(cashCol.doc("bad_amt").set(validCashEntryPayload(ALICE_UID, { amount: 0 })));
  await assertFails(cashCol.doc("bad_date").set(validCashEntryPayload(ALICE_UID, { entryDateKey: "22-12-2026" })));
  await assertFails(cashCol.doc("bad_cat").set(validCashEntryPayload(ALICE_UID, { category: "UNKNOWN" })));
  await assertFails(cashCol.doc("bad_ghost").set(validCashEntryPayload(ALICE_UID, { id: "bad_ghost" })));

  // Owner update preserving createdAt
  await assertSucceeds(cashRef.update({
    direction: "OUT",
    category: "UTILITIES",
    title: "Shop electricity bill",
    amount: 850,
    paymentMode: "CARD",
    entryDateKey: "2026-12-22",
    notes: "Paid online",
    updatedAt: new Date(Date.now() - 500),
  }));

  // Bill paymentMode + paidAt transition on PENDING -> PAID
  const billsCol = aliceDb.collection("users").doc(ALICE_UID).collection("bills");
  const billRef = billsCol.doc("bill_mode_1");
  await assertSucceeds(billRef.set(validBillPayload(ALICE_UID, { paymentMode: "UPI" })));
  await assertSucceeds(billRef.update({
    status: "PAID",
    paymentMode: "CARD",
    paidAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));
  await assertFails(billsCol.doc("bill_bad_mode").set(validBillPayload(ALICE_UID, { paymentMode: "GOLD" })));

  // KhataEntry optional paymentMode
  const khataEntries = aliceDb.collection("users").doc(ALICE_UID).collection("khata").doc("cust_1").collection("entries");
  await assertSucceeds(khataEntries.doc("entry_mode_1").set({
    userId: ALICE_UID,
    customerId: "cust_1",
    type: "PAYMENT",
    amount: 200,
    balanceAfter: 100,
    paymentMode: "UPI",
    createdAt: new Date(Date.now() - 1000),
  }));
  await assertFails(khataEntries.doc("entry_bad_mode").set({
    userId: ALICE_UID,
    customerId: "cust_1",
    type: "PAYMENT",
    amount: 200,
    balanceAfter: 100,
    paymentMode: "WALLET",
    createdAt: new Date(Date.now() - 1000),
  }));

  // Owner delete succeeds
  await assertSucceeds(cashRef.delete());
});

function validItemDemandPayload(uid, overrides = {}) {
  const past = new Date(Date.now() - 5000);
  return {
    userId: uid,
    itemId: "item_1",
    itemName: "Badam 500g",
    requestedQty: 2,
    customerName: "Ramesh Verma",
    customerPhone: "9876543210",
    priority: "HIGH",
    status: "WAITING",
    notes: "Needs by weekend",
    createdAt: past,
    updatedAt: past,
    ...overrides,
  };
}

test("ItemDemands: owner CRUD, validation, optional fields, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();

  const col = aliceDb.collection("users").doc(ALICE_UID).collection("itemDemands");
  const ref = col.doc("demand_1");

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("itemDemands").get());
  await assertSucceeds(col.get());
  await assertSucceeds(ref.set(validItemDemandPayload(ALICE_UID)));

  // Optional fields omitted works
  const minimal = validItemDemandPayload(ALICE_UID, { itemName: "Organic Honey", requestedQty: 1, priority: "NORMAL" });
  delete minimal.itemId;
  delete minimal.customerName;
  delete minimal.customerPhone;
  delete minimal.notes;
  await assertSucceeds(col.doc("demand_2").set(minimal));

  // Cross-user isolation
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("itemDemands").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("itemDemands").doc("demand_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("itemDemands").doc("demand_1").delete());

  // Validation rejections
  await assertFails(col.doc("bad_qty").set(validItemDemandPayload(ALICE_UID, { requestedQty: 0 })));
  await assertFails(col.doc("bad_prio").set(validItemDemandPayload(ALICE_UID, { priority: "URGENT" })));
  await assertFails(col.doc("bad_status").set(validItemDemandPayload(ALICE_UID, { status: "CLOSED" })));
  await assertFails(col.doc("bad_name").set(validItemDemandPayload(ALICE_UID, { itemName: "" })));

  // Owner update preserving createdAt
  await assertSucceeds(ref.update({
    status: "NOTIFIED",
    notes: "Sent WhatsApp alert",
    updatedAt: new Date(Date.now() - 500),
  }));

  await assertSucceeds(ref.delete());
});


