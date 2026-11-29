const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_shopkeeper_1";
const BOB_UID = "bob_shopkeeper_2";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function pastTimestamp(msAgo = 2000) {
  return new Date(Date.now() - msAgo);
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

// --- 1. UNAUTHENTICATED & DEFAULT DENY ---

test("Unauthenticated users cannot read or write any collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = pastTimestamp();

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("products").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("customers").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("sales").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("ledgerEntries").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      shopName: "Anon Shop",
      ownerName: "Anon",
      currencySymbol: "$",
      createdAt: now,
      updatedAt: now,
    })
  );
  // Unknown collection denied by global catch-all
  await assertFails(unauthDb.collection("unknown").doc("doc1").get());
});

// --- 2. SHOP PROFILE ---

test("ShopProfile: owner create/update succeeds; cross-user, ghost fields, and immutable edits fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTimestamp(10000);

  // Valid create matching ShopRepository.saveShopProfile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      shopName: "Corner Grocer",
      ownerName: "Alice",
      currencySymbol: "$",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Owner read succeeds; listing /users is forbidden
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertFails(aliceDb.collection("users").get());

  // Valid partial update
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      shopName: "Alice Artisan Market",
      ownerName: "Alice M.",
      currencySymbol: "€",
      updatedAt: pastTimestamp(1000),
    })
  );

  // Reject cross-user read & write
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      shopName: "Hacked",
      updatedAt: pastTimestamp(500),
    })
  );

  // Reject immutable createdAt modification
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: pastTimestamp(500),
      updatedAt: pastTimestamp(500),
    })
  );

  // Reject ghost field (shadow update)
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      shopName: "Corner Grocer",
      isAdmin: true,
      updatedAt: pastTimestamp(500),
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      shopName: "Future Shop",
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

// --- 3. PRODUCTS ---

test("Products: Kotlin create, partial stock adjustment, detail edit, list & negative bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTimestamp(10000);
  const productsCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("products");

  // Empty subcollection list must succeed
  await assertSucceeds(productsCol.get());

  // Valid create matching ShopRepository.addProduct (NO @DocumentId 'id')
  await assertSucceeds(
    productsCol.doc("prod_1").set({
      userId: ALICE_UID,
      name: "Organic Whole Milk",
      sku: "MILK-001",
      category: "Groceries",
      unit: "bottle",
      sellingPrice: 4.5,
      costPrice: 2.8,
      stockQty: 24,
      lowStockThreshold: 5,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Stock adjustment partial update (matches adjustStock & POS checkout)
  await assertSucceeds(
    productsCol.doc("prod_1").update({
      stockQty: 22,
      updatedAt: pastTimestamp(1000),
    })
  );

  // Full details update (matches updateProduct)
  await assertSucceeds(
    productsCol.doc("prod_1").update({
      name: "Organic Grass-Fed Milk",
      sku: "MILK-002",
      category: "Beverages",
      unit: "bottle",
      sellingPrice: 4.95,
      costPrice: 3.1,
      stockQty: 30,
      lowStockThreshold: 6,
      updatedAt: pastTimestamp(500),
    })
  );

  // Reject @DocumentId 'id' in payload
  await assertFails(
    productsCol.doc("prod_bad_id").set({
      id: "prod_bad_id",
      userId: ALICE_UID,
      name: "Bad ID Field",
      sku: "",
      category: "Groceries",
      unit: "pcs",
      sellingPrice: 1.0,
      costPrice: 0.5,
      stockQty: 10,
      lowStockThreshold: 2,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Reject invalid category enum & negative stock
  await assertFails(
    productsCol.doc("prod_bad_cat").set({
      userId: ALICE_UID,
      name: "Unknown Cat",
      sku: "",
      category: "InvalidCategory",
      unit: "pcs",
      sellingPrice: 1.0,
      costPrice: 0.5,
      stockQty: 10,
      lowStockThreshold: 2,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    productsCol.doc("prod_1").update({
      stockQty: -1,
      updatedAt: pastTimestamp(400),
    })
  );

  // Reject cross-user list/get/update/delete
  const bobOnAlice = bobDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("products");
  await assertFails(bobOnAlice.get());
  await assertFails(bobOnAlice.doc("prod_1").get());
  await assertFails(bobOnAlice.doc("prod_1").delete());

  // Owner delete succeeds
  await assertSucceeds(productsCol.doc("prod_1").delete());
});

// --- 4. CUSTOMERS & LEDGER ENTRIES ---

test("Customers & LedgerEntries: PII isolation, optional notes omission, and atomic credit ledger", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = pastTimestamp(10000);
  const customersCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("customers");
  const ledgerCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("ledgerEntries");

  // Create customer WITHOUT optional 'notes' (matches .filterValues { it != null })
  await assertSucceeds(
    customersCol.doc("cust_1").set({
      userId: ALICE_UID,
      name: "Maya Patel",
      phone: "555-0192",
      balanceDue: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Update customer balanceDue only (matches recordCustomerLedger)
  await assertSucceeds(
    customersCol.doc("cust_1").update({
      balanceDue: 45.5,
      updatedAt: pastTimestamp(1000),
    })
  );

  // Create LedgerEntry linked to existing customer
  await assertSucceeds(
    ledgerCol.doc("entry_1").set({
      userId: ALICE_UID,
      customerId: "cust_1",
      customerName: "Maya Patel",
      entryType: "CHARGE",
      amount: 45.5,
      note: "Weekly grocery tab",
      createdAt: pastTimestamp(1000),
      updatedAt: pastTimestamp(1000),
    })
  );

  // LedgerEntry update is forbidden (immutable financial log)
  await assertFails(
    ledgerCol.doc("entry_1").update({
      amount: 1.0,
      updatedAt: pastTimestamp(500),
    })
  );

  // Orphaned LedgerEntry for non-existent customer must fail
  await assertFails(
    ledgerCol.doc("entry_orphan").set({
      userId: ALICE_UID,
      customerId: "nonexistent_customer",
      customerName: "Ghost",
      entryType: "PAYMENT",
      amount: 10.0,
      createdAt: pastTimestamp(500),
      updatedAt: pastTimestamp(500),
    })
  );

  // Cross-user PII read on customer must fail
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("customers")
      .doc("cust_1")
      .get()
  );
});

// --- 5. SALES (CASH & CREDIT ATOMIC BATCH) ---

test("Sales: valid cash & credit receipts succeed; credit without customer, discount > subtotal, and updates fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = pastTimestamp(10000);
  const salesCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("sales");
  const customersCol = aliceDb
    .collection("users")
    .doc(ALICE_UID)
    .collection("customers");

  await assertSucceeds(
    customersCol.doc("cust_credit").set({
      userId: ALICE_UID,
      name: "Daniel Brooks",
      phone: "555-0144",
      balanceDue: 10,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid CASH sale without optional customerId/customerName/note
  await assertSucceeds(
    salesCol.doc("sale_cash_1").set({
      userId: ALICE_UID,
      receiptNumber: "SK-000101",
      items: [
        {
          productId: "prod_1",
          productName: "Artisan Bread",
          unitPrice: 6.0,
          costPrice: 3.0,
          quantity: 2,
          lineTotal: 12.0,
        },
      ],
      itemCount: 2,
      subtotal: 12.0,
      discount: 1.0,
      totalAmount: 11.0,
      estimatedProfit: 5.0,
      paymentMethod: "CASH",
      createdAt: pastTimestamp(1000),
      updatedAt: pastTimestamp(1000),
    })
  );

  // Valid CREDIT sale with existing customerId
  await assertSucceeds(
    salesCol.doc("sale_credit_1").set({
      userId: ALICE_UID,
      receiptNumber: "SK-000102",
      items: [
        {
          productId: "prod_1",
          productName: "Coffee Beans",
          unitPrice: 14.0,
          costPrice: 8.0,
          quantity: 1,
          lineTotal: 14.0,
        },
      ],
      itemCount: 1,
      subtotal: 14.0,
      discount: 0.0,
      totalAmount: 14.0,
      estimatedProfit: 6.0,
      paymentMethod: "CREDIT",
      customerId: "cust_credit",
      customerName: "Daniel Brooks",
      note: "Pay Friday",
      createdAt: pastTimestamp(800),
      updatedAt: pastTimestamp(800),
    })
  );

  // CREDIT sale missing customerId must fail
  await assertFails(
    salesCol.doc("sale_credit_nocust").set({
      userId: ALICE_UID,
      receiptNumber: "SK-000103",
      items: [
        {
          productId: "prod_1",
          productName: "Coffee Beans",
          unitPrice: 14.0,
          costPrice: 8.0,
          quantity: 1,
          lineTotal: 14.0,
        },
      ],
      itemCount: 1,
      subtotal: 14.0,
      discount: 0.0,
      totalAmount: 14.0,
      estimatedProfit: 6.0,
      paymentMethod: "CREDIT",
      createdAt: pastTimestamp(800),
      updatedAt: pastTimestamp(800),
    })
  );

  // Discount greater than subtotal must fail
  await assertFails(
    salesCol.doc("sale_bad_discount").set({
      userId: ALICE_UID,
      receiptNumber: "SK-000104",
      items: [
        {
          productId: "prod_1",
          productName: "Tea",
          unitPrice: 5.0,
          costPrice: 2.0,
          quantity: 1,
          lineTotal: 5.0,
        },
      ],
      itemCount: 1,
      subtotal: 5.0,
      discount: 6.0,
      totalAmount: 0.0,
      estimatedProfit: -2.0,
      paymentMethod: "CASH",
      createdAt: pastTimestamp(800),
      updatedAt: pastTimestamp(800),
    })
  );

  // Mutating an existing sale receipt is forbidden
  await assertFails(
    salesCol.doc("sale_cash_1").update({
      totalAmount: 0.0,
      updatedAt: pastTimestamp(500),
    })
  );

  // Owner list & delete succeed
  await assertSucceeds(salesCol.get());
  await assertSucceeds(salesCol.doc("sale_cash_1").delete());
});
