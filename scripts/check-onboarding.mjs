import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { authUrl, databasePath, databaseUrl, diaperDocument, request, requireSuccess } from "./emulator-api.mjs";

const testId = randomUUID();
const text = (value) => ({ stringValue: value });
const list = (...values) => ({ arrayValue: { values: values.map(text) } });
const document = (path) => `${databasePath}/documents/${path}`;
const url = (path) => `${databaseUrl}/documents/${path}`;
const uid = (user) => user.localId;
const enrollment = (user) => `journalMembership/${uid(user)}`;
const journal = (user) => `journals/${uid(user)}`;
const commit = (user, writes) => request(`${databaseUrl}/documents:commit`, {
    method: "POST", token: user.idToken, body: { writes },
});

async function createAccount(role) {
    return requireSuccess(await request(`${authUrl}/accounts:signUp?key=local-emulator`, {
        method: "POST",
        body: { email: `${role}-${testId}@example.test`, password: "local-demo-password", returnSecureToken: true },
    }));
}

function create(path, fields) {
    return { update: { name: document(path), fields }, currentDocument: { exists: false } };
}

function newJournal(user) {
    return create(journal(user), {
        members: list(uid(user)),
        zoneId: text("Europe/Warsaw"),
        childName: text("Profil testowy"),
        birthDate: text("2026-01-01"),
        childSex: text("boy"),
        birthWeightGrams: { integerValue: "3560" },
    });
}

const [first, second, unrelated] = await Promise.all(["first", "second", "unrelated"].map(createAccount));
const createdEnrolment = create(enrollment(first), { journalId: text(uid(first)) });
assert.equal((await commit(first, [newJournal(first)])).status, 403);
assert.equal((await commit(first, [createdEnrolment])).status, 403);
requireSuccess(await commit(first, [newJournal(first), createdEnrolment]));

assert.equal((await request(url(journal(first)), { token: second.idToken })).status, 403);
assert.equal((await request(url(enrollment(first)), { token: second.idToken })).status, 403);

const code = randomUUID().replaceAll("-", "");
const invite = `journalInvites/${code}`;
const issue = {
    ...create(invite, { journalId: text(uid(first)) }),
    updateTransforms: [{ fieldPath: "createdAt", setToServerValue: "REQUEST_TIME" }],
};
assert.equal((await commit(unrelated, [issue])).status, 403);
requireSuccess(await commit(first, [issue]));
assert.equal((await request(url("journalInvites"), { token: unrelated.idToken })).status, 403);
requireSuccess(await request(url(invite), { token: second.idToken }));

function accept(user) {
    return [
        {
            transform: {
                document: document(journal(first)),
                fieldTransforms: [{ fieldPath: "members", appendMissingElements: { values: [text(uid(user))] } }],
            },
            currentDocument: { exists: true },
        },
        create(enrollment(user), { journalId: text(uid(first)), inviteCode: text(code) }),
        { delete: document(invite), currentDocument: { exists: true } },
    ];
}

assert.equal((await commit(second, accept(second).slice(0, 2))).status, 403);
requireSuccess(await commit(second, accept(second)));
assert.equal((await commit(unrelated, accept(unrelated))).status, 403);
requireSuccess(await commit(unrelated, [
    newJournal(unrelated),
    create(enrollment(unrelated), { journalId: text(uid(unrelated)) }),
]));
assert.equal((await request(url(journal(unrelated)), { token: first.idToken })).status, 403);
assert.equal((await request(url(journal(first)), { token: unrelated.idToken })).status, 403);

const joined = requireSuccess(await request(url(journal(first)), { token: second.idToken }));
assert.deepEqual(joined.fields.members, list(uid(first), uid(second)));
assert.deepEqual(joined.fields.birthWeightGrams, { integerValue: "3560" });

const entryPath = `${journal(first)}/entries/check`;
const fields = diaperDocument({ date: "2026-01-02", time: "2026-01-02T09:00:00Z", pee: "small" }).fields;
requireSuccess(await commit(first, [create(entryPath, { ...fields, lastEditedBy: text(uid(first)) })]));
requireSuccess(await request(url(entryPath), { token: second.idToken }));
const query = new URLSearchParams([["updateMask.fieldPaths", "pee"], ["updateMask.fieldPaths", "lastEditedBy"]]);
requireSuccess(await request(`${url(entryPath)}?${query}`, {
    token: second.idToken, method: "PATCH", body: { fields: { pee: text("large"), lastEditedBy: text(uid(second)) } },
}));
const edited = requireSuccess(await request(url(entryPath), { token: first.idToken }));
assert.deepEqual(edited.fields.pee, text("large"));
assert.deepEqual(edited.fields.lastEditedBy, text(uid(second)));
assert.equal((await request(url(entryPath), { token: unrelated.idToken })).status, 403);
console.log("PASS onboarding — account creation, isolated journals, one-time invitation and edits by both caregivers.");
