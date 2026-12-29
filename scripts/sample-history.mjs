export const journalDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Europe/Warsaw" });
const text = (value) => ({ stringValue: value });
const integer = (value) => ({ integerValue: String(value) });

export function sampleHistory(birthDate, now = new Date()) {
    const today = journalDate.format(now);
    const earlier = (minutes) => {
        const preferred = new Date(now.getTime() - minutes * 60_000);
        return (journalDate.format(preferred) === today ? preferred : now).toISOString();
    };
    const entry = (type, date, details, time) => ({
        fields: {
            type: text(type),
            eventDate: text(date),
            ...(time && { eventTime: { timestampValue: time } }),
            ...details,
        },
    });

    const weight = [7, 14, 21].flatMap((age, index) => {
        const date = new Date(Date.parse(`${birthDate}T00:00:00Z`) + age * 86_400_000).toISOString().slice(0, 10);
        if (date > today) return [];
        return [[`sample-weight-${age}`, entry("weight", date, { weightGrams: integer([3720, 3910, 4130][index]) })]];
    });

    const appointment = new Date(now.getTime() + 45 * 60_000);
    const appointmentDate = journalDate.format(appointment);
    return [
        ...weight,
        [`sample-${appointmentDate}-calendar`, entry("calendar", appointmentDate, {
            title: text("Demo · Checkup"),
        }, appointment.toISOString())],
        [`sample-${today}-diaper`, entry("diaper", today, { pee: text("small"), poo: text("unspecified") }, earlier(60))],
        [`sample-${today}-breastfeeding`, entry("breastfeeding", today, {
            leftMinutes: integer(4),
            rightMinutes: integer(7),
            weightDifferenceGrams: integer(15),
            note: text("Demo"),
        }, earlier(50))],
        [`sample-${today}-breastfeeding-second`, entry("breastfeeding", today, {
            leftMinutes: integer(8), weightDifferenceGrams: integer(45),
        }, earlier(45))],
        [`sample-${today}-breastfeeding-third`, entry("breastfeeding", today, {
            rightMinutes: integer(5),
        }, earlier(40))],
        [`sample-${today}-breastfeeding-fourth`, entry("breastfeeding", today, {
            leftMinutes: integer(3),
        }, earlier(35))],
        [`sample-${today}-supplement`, entry("supplement", today, {
            formulaMl: { doubleValue: 60 }, expressedMl: { doubleValue: 40 },
        }, earlier(30))],
        [`sample-${today}-pumping`, entry("pumping", today, {
            breast: text("both"), volumeMl: { doubleValue: 25.5 },
        }, earlier(20))],
        [`sample-${today}-pumping-without-volume`, entry("pumping", today, { breast: text("left") }, earlier(10))],
    ];
}
