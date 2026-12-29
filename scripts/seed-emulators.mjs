import { demoAccounts, authUrl, databaseUrl, journalUrl, request, requireSuccess, signIn } from "./emulator-api.mjs";
import { journalDate, sampleHistory } from "./sample-history.mjs";

async function ensureAccount(account) {
    const login = await signIn(account);
    if (login.status === 200) return login.result.localId;

    const created = await request(`${authUrl}/accounts:signUp?key=local-emulator`, {
        method: "POST",
        body: { ...account, returnSecureToken: true },
    });
    if (created.result.error?.message === "EMAIL_EXISTS") {
        return requireSuccess(await signIn(account)).localId;
    }
    return requireSuccess(created).localId;
}

const [first, second] = await Promise.all(demoAccounts.map(ensureAccount));
for (const uid of [first, second]) {
    requireSuccess(await request(`${databaseUrl}/documents/journalMembership/${uid}`, {
        method: "PATCH", token: "owner", body: { fields: { journalId: { stringValue: "shared" } } },
    }));
}
const profile = await request(journalUrl, { token: "owner" });
if (profile.status !== 404) requireSuccess(profile);

const syntheticBirth = profile.result.fields?.demoBirthDate?.stringValue ??
    journalDate.format(new Date(Date.now() - 21 * 86_400_000));
const fields = {
    zoneId: { stringValue: "Europe/Warsaw" },
    demoBirthDate: { stringValue: syntheticBirth },
    members: { arrayValue: { values: [first, second].map((uid) => ({ stringValue: uid })) } },
};
const query = new URLSearchParams(Object.keys(fields).map((field) => ["updateMask.fieldPaths", field]));
requireSuccess(await request(`${journalUrl}?${query}`, { method: "PATCH", token: "owner", body: { fields } }));

for (const [id, body] of sampleHistory(syntheticBirth)) {
    const response = await request(`${journalUrl}/entries?documentId=${id}`, { method: "POST", token: "owner", body });
    if (response.status !== 409) requireSuccess(response);
}
console.log("Demo ready. Open the app and choose a caregiver account.");
