import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { demoAccounts, diaperDocument, journalUrl, request, requireSuccess, signIn } from "./emulator-api.mjs";

const [first, second, guest] = await Promise.all(demoAccounts.map(async (account) => requireSuccess(await signIn(account))));
assert.equal(new Set([first.localId, second.localId, guest.localId]).size, 3);

const entry = `${journalUrl}/entries/${randomUUID()}`;
const mixedDiaper = {
    date: "2026-01-12",
    time: "2026-01-12T08:15:00Z",
    pee: "small",
    poo: "unspecified",
};
const baseFields = diaperDocument(mixedDiaper).fields;
const text = (value) => ({ stringValue: value });
const integer = (value) => ({ integerValue: String(value) });
const decimal = (value) => ({ doubleValue: value });
const endTime = { timestampValue: "2026-01-12T08:45:00Z" };
const event = (type, fields = {}) => ({
    fields: { type: text(type), eventDate: baseFields.eventDate, eventTime: baseFields.eventTime, ...fields },
});

function patch(url, token, fields, mask = Object.keys(fields)) {
    const query = new URLSearchParams([["currentDocument.exists", "true"]]);
    for (const field of mask) query.append("updateMask.fieldPaths", field);
    return request(`${url}?${query}`, { method: "PATCH", token, body: { fields } });
}

const profileKeys = ["childName", "birthDate", "childSex", "birthWeightGrams"];
const originalProfile = requireSuccess(await request(journalUrl, { token: "owner" })).fields;
const testProfile = { childName: text("Dziecko testowe"), birthDate: text("2026-01-01"), birthWeightGrams: integer(3500) };
try {
    for (const childSex of ["girl", "boy"]) {
        requireSuccess(await patch(journalUrl, first.idToken, { ...testProfile, childSex: text(childSex) }));
        const shared = requireSuccess(await request(journalUrl, { token: second.idToken })).fields;
        assert.deepEqual(shared.childSex, text(childSex));
        assert.deepEqual(shared.birthWeightGrams, testProfile.birthWeightGrams);
    }
    assert.equal((await patch(journalUrl, guest.idToken, { childName: text("Gość") })).status, 403);
    assert.equal((await patch(journalUrl, first.idToken, { birthWeightGrams: integer(0) })).status, 403);
    assert.equal((await patch(journalUrl, first.idToken, { childSex: text("unknown") })).status, 403);
} finally {
    const originalFields = Object.fromEntries(profileKeys.filter((key) => key in originalProfile).map((key) => [key, originalProfile[key]]));
    requireSuccess(await patch(journalUrl, "owner", originalFields, profileKeys));
}

for (const { idToken } of [first, second]) {
    assert.equal((await request(journalUrl, { token: idToken })).status, 200);
    assert.equal((await request(`${journalUrl}/entries`, { token: idToken })).status, 200);
    assert.equal((await patch(journalUrl, idToken, { demoBirthDate: text("2026-01-01") })).status, 403);
}
for (const token of [undefined, guest.idToken]) {
    for (const url of [journalUrl, `${journalUrl}/entries`, `${journalUrl}/entries/example-01`]) {
        assert.equal((await request(url, { token })).status, 403);
    }
    assert.equal((await request(entry, { method: "PATCH", token, body: diaperDocument(mixedDiaper) })).status, 403);
}

for (const diaper of [
    { date: mixedDiaper.date, time: mixedDiaper.time },
    { ...mixedDiaper, pee: "none" },
    { ...mixedDiaper, poo: "invalid" },
]) {
    assert.equal((await request(entry, {
        method: "PATCH",
        token: first.idToken,
        body: diaperDocument(diaper),
    })).status, 403);
}

assert.equal((await request(entry, {
    method: "PATCH", token: first.idToken, body: { fields: { ...baseFields, lastEditedBy: text(second.localId) } },
})).status, 403);
const created = requireSuccess(await request(entry, {
    method: "PATCH", token: first.idToken, body: { fields: { ...baseFields, lastEditedBy: text(first.localId) } },
}));
try {
    assert.deepEqual(requireSuccess(await request(entry, { token: second.idToken })).fields, created.fields);
    for (const token of [undefined, guest.idToken]) {
        assert.equal((await patch(entry, token, { pee: text("large") })).status, 403);
        assert.equal((await request(entry, { method: "DELETE", token })).status, 403);
    }
    assert.equal((await patch(entry, second.idToken, { pee: text("large"), lastEditedBy: text(guest.localId) })).status, 403);
    assert.equal((await patch(entry, second.idToken, {}, ["lastEditedBy"])).status, 403);
    const changed = requireSuccess(await patch(entry, second.idToken, { pee: text("large"), lastEditedBy: text(second.localId) }));
    assert.equal(changed.fields.pee.stringValue, "large");
    assert.equal(changed.fields.lastEditedBy.stringValue, second.localId);
    const removed = requireSuccess(await patch(entry, second.idToken, {}, ["pee"]));
    assert.equal(removed.fields.pee, undefined);
    assert.equal(removed.fields.poo.stringValue, "unspecified");
    assert.equal(removed.fields.lastEditedBy.stringValue, second.localId);
    assert.equal((await patch(entry, first.idToken, {}, ["poo"])).status, 403);
    const empty = requireSuccess(await patch(entry, first.idToken,
        { emptyDiaper: { booleanValue: true } }, ["poo", "emptyDiaper"]));
    assert.equal(empty.fields.poo, undefined);
    assert.equal(empty.fields.emptyDiaper.booleanValue, true);
    assert.equal((await patch(entry, second.idToken, { pee: text("small") })).status, 403);
    const refilled = requireSuccess(await patch(entry, second.idToken,
        { pee: text("small") }, ["emptyDiaper", "pee"]));
    assert.equal(refilled.fields.emptyDiaper, undefined);
    assert.equal(refilled.fields.pee.stringValue, "small");
} finally {
    requireSuccess(await request(entry, { method: "DELETE", token: second.idToken }));
}

const validEntries = [
    event("diaper", { emptyDiaper: { booleanValue: true } }),
    event("breastfeeding"),
    event("breastfeeding", { leftMinutes: integer(4), rightMinutes: integer(7), weightDifferenceGrams: integer(-15) }),
    event("supplement"),
    event("supplement", { volumeMl: decimal(0), milkType: text("formula") }),
    event("supplement", { formulaMl: decimal(24.5), expressedMl: decimal(30) }),
    event("pumping"),
    event("pumping", { breast: text("both"), volumeMl: decimal(12.5), note: text("Dane testowe") }),
    ...["medela", "canpol", "unspecified"].map(device => event("pumping", { pumpDevice: text(device) })),
    event("weight", { weightGrams: integer(3500) }),
    event("other", { note: text("Obserwacja testowa") }),
    event("other", { note: text("Drzemka testowa"), eventEndTime: endTime }),
    event("calendar", { title: text("Demo appointment") }),
    event("calendar", { title: text("Demo trip"), eventEndTime: { timestampValue: "2026-01-14T08:30:00Z" } }),
];
for (const body of validEntries) {
    const url = `${journalUrl}/entries/${randomUUID()}`;
    const result = await request(url, { method: "PATCH", token: first.idToken, body });
    try {
        const document = requireSuccess(result);
        assert.deepEqual(requireSuccess(await request(url, { token: second.idToken })).fields, document.fields);
    } finally {
        requireSuccess(await request(url, { method: "DELETE", token: second.idToken }));
    }
}

for (const body of [
    event("diaper", { emptyDiaper: { booleanValue: false } }),
    event("diaper", { emptyDiaper: { booleanValue: true }, pee: text("small") }),
    event("breastfeeding", { leftMinutes: integer(0) }),
    event("breastfeeding", { rightMinutes: decimal(1.5) }),
    event("breastfeeding", { weightDifferenceGrams: decimal(2.5) }),
    event("supplement", { volumeMl: decimal(-1) }),
    event("supplement", { volumeMl: { doubleValue: "Infinity" } }),
    event("supplement", { milkType: text("other") }),
    event("supplement", { formulaMl: decimal(-1) }),
    event("supplement", { expressedMl: text("30") }),
    event("supplement", { formulaMl: decimal(30), volumeMl: decimal(30) }),
    event("pumping", { breast: text("other") }),
    event("pumping", { note: decimal(1) }),
    event("pumping", { leftMinutes: integer(4) }),
    event("pumping", { pumpDevice: text("other") }),
    event("pumping", { pumpDevice: integer(1) }),
    event("supplement", { pumpDevice: text("medela") }),
    event("weight"),
    event("weight", { weightGrams: integer(0) }),
    event("weight", { weightGrams: integer(-3500) }),
    event("weight", { weightGrams: decimal(3500.5) }),
    event("weight", { weightGrams: integer(3500), weightDifferenceGrams: integer(1) }),
    event("other", { eventEndTime: baseFields.eventTime }),
    event("other", { eventEndTime: { timestampValue: "2026-01-12T08:00:00Z" } }),
    event("other", { eventEndTime: text("08:45") }),
    event("other", { note: integer(1) }),
    event("other", { volumeMl: decimal(1) }),
    event("pumping", { eventEndTime: endTime }),
    event("other", { title: text("Demo appointment") }),
    event("calendar"),
    event("calendar", { title: text("   ") }),
    event("calendar", { title: text("a".repeat(121)) }),
    event("calendar", { title: text("Demo\nappointment") }),
    event("calendar", { title: text("Demo appointment"), eventEndTime: baseFields.eventTime }),
]) {
    assert.equal((await request(entry, { method: "PATCH", token: first.idToken, body })).status, 403);
}

const observation = `${journalUrl}/entries/${randomUUID()}`;
const observationBody = event("other", { note: text("Próba zmiany godziny") });
assert.equal((await request(observation, { method: "PATCH", token: guest.idToken, body: observationBody })).status, 403);
requireSuccess(await request(observation, { method: "PATCH", token: first.idToken, body: observationBody }));
try {
    assert.equal((await patch(observation, guest.idToken, { eventEndTime: endTime })).status, 403);
    assert.deepEqual(requireSuccess(await patch(observation, second.idToken, { eventEndTime: endTime })).fields.eventEndTime, endTime);
    assert.equal((await patch(observation, second.idToken, { eventTime: endTime })).status, 403);
    assert.equal(requireSuccess(await patch(observation, second.idToken, {}, ["eventEndTime"])).fields.eventEndTime, undefined);
} finally {
    requireSuccess(await request(observation, { method: "DELETE", token: first.idToken }));
}

const dateOnly = event("breastfeeding", { sourceDetail: text("Przykładowy wpis z samą datą") });
delete dateOnly.fields.eventTime;
requireSuccess(await request(entry, { method: "PATCH", token: "owner", body: dateOnly }));
try {
    const results = await Promise.all([
        patch(entry, first.idToken, { leftMinutes: integer(4) }),
        patch(entry, second.idToken, { note: text("Korekta drugiej osoby") }),
    ]);
    results.forEach(requireSuccess);
    const edited = requireSuccess(await request(entry, { token: second.idToken }));
    assert.equal(edited.fields.eventTime, undefined);
    assert.deepEqual(edited.fields.sourceDetail, dateOnly.fields.sourceDetail);
    assert.deepEqual(edited.fields.leftMinutes, integer(4));
    assert.deepEqual(edited.fields.note, text("Korekta drugiej osoby"));
    assert.equal((await patch(entry, first.idToken, { type: text("pumping") })).status, 403);
    assert.equal((await patch(entry, first.idToken, { sourceDetail: text("Zmiana") })).status, 403);
} finally {
    requireSuccess(await request(entry, { method: "DELETE", token: first.idToken }));
}
const staleUpdate = await patch(entry, second.idToken, { note: text("Spóźniona korekta") });
assert.ok([403, 404].includes(staleUpdate.status), `Spóźniona korekta zwróciła HTTP ${staleUpdate.status}`);
assert.equal((await request(entry, { token: second.idToken })).status, 404);

console.log("PASS Firebase — membership, validation of seven entry types, profile settings and edit attribution.");
