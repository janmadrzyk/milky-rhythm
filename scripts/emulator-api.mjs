export const authUrl = "http://127.0.0.1:9199/identitytoolkit.googleapis.com/v1";
export const databasePath = "projects/demo-milky-rhythm/databases/(default)";
export const databaseUrl = `http://127.0.0.1:8180/v1/${databasePath}`;
export const journalUrl = `${databaseUrl}/documents/journals/shared`;
// These accounts exist only in the local Auth emulator.
export const demoAccounts = ["demo-parent-1", "demo-parent-2", "demo-guest"].map((name) => ({
    email: `${name}@example.test`,
    password: "milky-rhythm-demo-only",
}));

export async function request(url, { method = "GET", token, body } = {}) {
    const response = await fetch(url, {
        method,
        headers: {
            ...(token && { Authorization: `Bearer ${token}` }),
            ...(body && { "Content-Type": "application/json" }),
        },
        body: body && JSON.stringify(body),
        signal: AbortSignal.timeout(10_000),
    });
    const result = await response.json();
    return { status: response.status, result };
}

export function requireSuccess({ status, result }) {
    if (status < 200 || status >= 300) {
        throw new Error(`Emulator Firebase: HTTP ${status} (${result.error?.status ?? result.error?.message})`);
    }
    return result;
}

export function signIn(account) {
    return request(`${authUrl}/accounts:signInWithPassword?key=local-emulator`, {
        method: "POST",
        body: { ...account, returnSecureToken: true },
    });
}

export function diaperDocument({ date, time, pee, poo }) {
    return {
        fields: {
            type: { stringValue: "diaper" },
            eventDate: { stringValue: date },
            eventTime: { timestampValue: time },
            ...(pee && { pee: { stringValue: pee } }),
            ...(poo && { poo: { stringValue: poo } }),
        },
    };
}
