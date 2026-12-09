const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_store_owner";
const BOB_UID = "bob_other_owner";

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
  if (testEnv) await testEnv.cleanup();
});

beforeEach(async () => {
  if (testEnv) await testEnv.clearFirestore();
});

test("Unauthenticated users cannot read or write any tenant store data", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("products").get());
  await assertFails(unauthDb.collection("platform_subscriptions").get());
});

test("Store owner can create & update own user profile, business, and product sync doc", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      fullName: "أحمد محمود",
      email: "alice@example.com",
      activeBusinessId: "biz_main",
      languageCode: "ar",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("businesses").doc("biz_main").set({
      userId: ALICE_UID,
      businessId: "biz_main",
      name: "سوبر ماركت النور",
      storeType: "GROCERY",
      phone: "01012345678",
      currencyCode: "EGP",
      taxEnabled: true,
      taxRatePercent: 14.0,
      updatedAtEpoch: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("products").doc("prod_1").set({
      userId: ALICE_UID,
      businessId: "biz_main",
      entityId: "prod_1",
      entityType: "PRODUCT",
      title: "زيت عباد الشمس 1 لتر",
      amount: 85.0,
      quantity: 24.0,
      deleted: false,
      payload: { sku: "OIL-001", barcode: "6221001001" },
      updatedAtEpoch: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Cross-tenant isolation blocks Bob from reading or modifying Alice's store", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, {
    email: "bob@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("sales").doc("sale_1").set({
      userId: ALICE_UID,
      businessId: "biz_main",
      entityId: "sale_1",
      entityType: "SALE",
      amount: 450.0,
      payload: { invoiceNumber: "INV-1001" },
      updatedAtEpoch: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sales").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sales").doc("sale_1").get());
});

test("Immutable audit logs & stock movements reject updates and deletes", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("audit_logs").doc("log_1").set({
      userId: ALICE_UID,
      businessId: "biz_main",
      entityId: "log_1",
      entityType: "AUDIT_LOG",
      title: "إتمام فاتورة بيع",
      payload: { actor: "كاشير 1" },
      updatedAtEpoch: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("audit_logs").doc("log_1").update({
      title: "تم التعديل",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("audit_logs").doc("log_1").delete()
  );
});

test("Super Admin can list platform_subscriptions while regular owners cannot", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, {
    email: "alice@example.com",
    email_verified: true,
  }).firestore();
  const adminDb = testEnv.authenticatedContext("admin_uid", {
    email: "khaledgodaacc@gmail.com",
    email_verified: true,
  }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("platform_subscriptions").doc(ALICE_UID).set({
      userId: ALICE_UID,
      ownerEmail: "alice@example.com",
      businessName: "متجر النور",
      planTier: "TRIAL",
      status: "TRIALING",
      maxBranches: 2,
      maxEmployees: 5,
      monthlyPriceEgp: 0,
      trialEndsAtMillis: Date.now() + 14 * 86400000,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(aliceDb.collection("platform_subscriptions").get());
  await assertSucceeds(adminDb.collection("platform_subscriptions").get());
});
