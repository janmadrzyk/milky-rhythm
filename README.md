# Milky Rhythm

Milky Rhythm is a shared Android journal for families navigating breastfeeding and milk supply difficulties. Log nursing, pumping and top-ups, then use simple charts to see feeding patterns, track changes over time and bring a clearer record to conversations with a lactation consultant.

## What you can do

- Record breastfeeding duration, pumping, expressed milk and formula. Add before-and-after feed weights when available, and see measured and estimated amounts separately.
- Follow weight measurements on WHO growth charts, plan appointments in a shared calendar and export a PDF for a chosen date range.
- Share a journal with a second caregiver by invitation code. Changes made offline sync when the connection returns. The app and PDF follow the phone's language in English and Polish.

## Run the demo locally

The portfolio build uses the Firebase Authentication and Firestore emulators. You need Android Studio or Android SDK command-line tools, Android SDK Platform 37.0, Build Tools 36.0.0, an API 37 x86-64 emulator image, JDK 25 and Node.js 24. Set `JAVA_HOME` to the JDK and `ANDROID_HOME` to the Android SDK before running the commands.

In PowerShell, from the repository root, start Firebase and leave this window open after **All emulators ready** appears.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\start-firebase.ps1
```

In a second PowerShell window, from the same directory, run the Android launcher. It imports the WHO reference tables, builds the debug app and opens two emulators. When prompted, grant the app local network access.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\scripts\run-portfolio-android.ps1
```

1. On emulator A, create an account with a fictional address such as `parent-a@example.test`. Choose **Create a journal → Open demo journal** to load Oliver's two months of fictional history. You can also create your own blank journal from the profile form.
2. Open **Statistics → Charts** for feeding trends or **Statistics → Weight** for the growth chart.
3. To try sharing, select **Invite a second caregiver → Generate code**. On emulator B, create a second fictional account and choose **Join with a code**. Add a feed on emulator A and look for it under **Statistics → History** on emulator B.

The app connects to local Firebase ports `9199` and `8180`. No cloud configuration or Firebase account is required. Stop Firebase with **Ctrl+C** to save emulator data under the ignored `.local` directory.

## How it was built

The project started as a feeding log for two caregivers. Shared entries and offline sync came first, followed by a timeline, day and week charts, a calendar and PDF export. It uses Kotlin, Jetpack Compose, Firebase Authentication and Cloud Firestore.

Firestore rules scope journals to their members. Invitation acceptance updates membership and consumes the code in one transaction. The synthetic journal is generated in date order and saved in batches with a checkpoint so an interrupted load can resume. Feeding charts distinguish recorded measurements from estimates and flag missing values.

The fictional data and chart references draw on [WHO weight-for-age tables](https://www.who.int/tools/child-growth-standards/standards/weight-for-age), [CDC newborn breastfeeding information](https://www.cdc.gov/infant-toddler-nutrition/breastfeeding/newborn-basics.html) and [NHS information on combination feeding](https://www.nhs.uk/baby/breastfeeding-and-bottle-feeding/bottle-feeding/combine-breast-and-bottle/).

## Checks

After importing the WHO tables with `scripts/import-who-weight-for-age.ps1`, run the Android unit tests with `.\gradlew.bat :app:testDebugUnitTest`. With Firebase running, use `node scripts/seed-emulators.mjs` then `node scripts/check-firebase.mjs` to verify journal rules, and `node scripts/check-onboarding.mjs` to verify signup and invitations.
