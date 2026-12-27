const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_author_1";
const BOB_UID = "bob_author_2";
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

function validNovel(userId, now) {
  return {
    userId,
    title: "The Clockwork Cartographer",
    subtitle: "Book One of the Meridian Cycle",
    authorName: "Alice Vance",
    genre: "Fantasy",
    tone: "Atmospheric & Cinematic",
    premise: "A mapmaker discovers her ink rewrites the coastlines it draws.",
    plotStructure: "Three-Act",
    setting: "A tidal archipelago of brass lighthouses",
    themes: "Memory, cartography, ambition",
    targetChapterCount: 12,
    targetWordsPerChapter: 1500,
    agentConcurrency: 3,
    artStyle: "Oil Painting Editorial",
    coverPrompt: "Antique gilded compass over misty coastal lighthouse at dusk",
    coverFileName: "",
    status: "PLANNING",
    totalWords: 0,
    completedChapters: 0,
    synopsis: "",
    createdAt: now,
    updatedAt: now,
  };
}

test("Unauthenticated users cannot read or write novels, characters, or chapters", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("novels").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_1").set(validNovel(ALICE_UID, now)));
});

test("Owner can create, list, update, and delete novel, characters, and chapters", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  const novelRef = aliceDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_1");
  await assertSucceeds(novelRef.set(validNovel(ALICE_UID, created)));
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("novels").get());
  await assertSucceeds(novelRef.update({
    status: "DRAFTING",
    agentConcurrency: 4,
    totalWords: 1250,
    completedChapters: 1,
    updatedAt: updated,
  }));

  const charRef = novelRef.collection("characters").doc("char_1");
  await assertSucceeds(charRef.set({
    userId: ALICE_UID,
    novelId: "novel_1",
    name: "Mara Lind",
    role: "Protagonist",
    archetype: "Reluctant Scholar",
    age: "29",
    appearance: "Ink-stained cuffs and silver spectacles",
    personality: "Methodical yet fiercely curious",
    backstory: "Raised in the lighthouse archive",
    motivation: "Restore her missing brother's island",
    arc: "From cautious observer to world-shaper",
    voiceNotes: "Precise nautical metaphors",
    relationships: "Distrusts Admiral Hale",
    portraitFileName: "",
    createdAt: created,
    updatedAt: created,
  }));
  await assertSucceeds(novelRef.collection("characters").get());

  const chRef = novelRef.collection("chapters").doc("ch_1");
  await assertSucceeds(chRef.set({
    userId: ALICE_UID,
    novelId: "novel_1",
    chapterNumber: 1,
    title: "The Ink Tide",
    actLabel: "Act I · Setup",
    outlineBeat: "Mara notices an uncharted reef appearing in wet ink.",
    keyCharacters: ["Mara Lind"],
    sceneGoals: "Establish the magic system and inciting hook.",
    content: "The tide came in black with iron gall.",
    summary: "Mara discovers her father's quill changes the sea.",
    wordCount: 8,
    status: "COMPLETE",
    agentName: "Agent Alpha",
    errorMessage: "",
    imagePrompt: "Stormy lighthouse desk with glowing ink map",
    imageFileName: "",
    draftRevision: 1,
    createdAt: created,
    updatedAt: created,
  }));
  await assertSucceeds(novelRef.collection("chapters").orderBy("chapterNumber").get());
  await assertSucceeds(chRef.update({
    status: "POLISHING",
    draftRevision: 2,
    updatedAt: updated,
  }));
  await assertSucceeds(chRef.delete());
  await assertSucceeds(charRef.delete());
  await assertSucceeds(novelRef.delete());
});

test("Cross-user isolation blocks reads and writes", async () => {
  const created = new Date(Date.now() - 5000);
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("users").doc(BOB_UID).collection("novels").doc("bob_novel").set(validNovel(BOB_UID, created));
  });
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("novels").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("novels").doc("bob_novel").get());
  await assertFails(aliceDb.collection("users").doc(BOB_UID).collection("novels").doc("bob_novel").update({
    title: "Hijacked",
    updatedAt: new Date(Date.now() - 1000),
  }));
});

test("Rules reject shadow fields, @DocumentId id key, future timestamps, invalid status, and concurrency overflow", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);
  const novels = aliceDb.collection("users").doc(ALICE_UID).collection("novels");

  // Extra @DocumentId 'id' field
  await assertFails(novels.doc("n_id").set({ ...validNovel(ALICE_UID, created), id: "n_id" }));
  // Shadow field
  await assertFails(novels.doc("n_shadow").set({ ...validNovel(ALICE_UID, created), isAdmin: true }));
  // Future timestamp
  await assertFails(novels.doc("n_future").set(validNovel(ALICE_UID, new Date(Date.now() + 120000))));
  // Invalid status enum
  await assertFails(novels.doc("n_status").set({ ...validNovel(ALICE_UID, created), status: "INVALID" }));
  // Agent concurrency out of bounds
  await assertFails(novels.doc("n_conc").set({ ...validNovel(ALICE_UID, created), agentConcurrency: 99 }));

  // Valid create, then immutable createdAt mutation attempt
  await assertSucceeds(novels.doc("n_ok").set(validNovel(ALICE_UID, created)));
  await assertFails(novels.doc("n_ok").update({
    createdAt: new Date(Date.now() - 1000),
    updatedAt: new Date(Date.now() - 1000),
  }));
});

function validResearchItem(userId, novelId, now) {
  return {
    userId,
    novelId,
    title: "History of Marine Chronometers",
    source: "WIKIPEDIA",
    category: "History",
    summary: "John Harrison solved the longitude problem in the 18th century with precision sea clocks.",
    excerpt: "The marine chronometer is a precision timepiece carried on a ship to determine longitude.",
    sourceUrl: "https://en.wikipedia.org/wiki/Marine_chronometer",
    authorOrMeta: "Wikipedia Encyclopedia",
    tags: ["navigation", "horology", "maritime"],
    useInDrafting: true,
    createdAt: now,
    updatedAt: now,
  };
}

test("Research subcollection enforces owner isolation, schema validation, enums, and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const created = new Date(Date.now() - 5000);
  const updated = new Date(Date.now() - 1000);

  const novelRef = aliceDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_r");
  await assertSucceeds(novelRef.set(validNovel(ALICE_UID, created)));

  const resCol = novelRef.collection("research");
  const itemRef = resCol.doc("res_1");
  await assertSucceeds(itemRef.set(validResearchItem(ALICE_UID, "novel_r", created)));
  await assertSucceeds(resCol.get());
  await assertSucceeds(itemRef.update({
    useInDrafting: false,
    category: "Science & Tech",
    updatedAt: updated,
  }));

  // Unauthenticated and cross-user denied
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_r").collection("research").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_r").collection("research").doc("res_1").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("novels").doc("novel_r").collection("research").doc("res_bob").set(validResearchItem(BOB_UID, "novel_r", created)));

  // Reject invalid source enum, oversized tags, extra id key, immutable createdAt
  await assertFails(resCol.doc("res_bad_src").set({ ...validResearchItem(ALICE_UID, "novel_r", created), source: "REDDIT" }));
  await assertFails(resCol.doc("res_tags").set({ ...validResearchItem(ALICE_UID, "novel_r", created), tags: Array.from({ length: 11 }, (_, i) => `t${i}`) }));
  await assertFails(resCol.doc("res_id").set({ ...validResearchItem(ALICE_UID, "novel_r", created), id: "res_id" }));
  await assertFails(itemRef.update({ createdAt: updated, updatedAt: updated }));

  // Owner can delete
  await assertSucceeds(itemRef.delete());
});

