package dev.milkyrhythm.journal

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

internal class JournalFirebase(context: Context) {
    private val app = FirebaseApp.initializeApp(
        context,
        FirebaseOptions.Builder()
            .setApplicationId("1:1234567890:android:37a1a205a1e")
            .setApiKey("local-emulator")
            .setProjectId("demo-milky-rhythm")
            .build(),
    )

    val auth: FirebaseAuth = FirebaseAuth.getInstance(app).apply { useEmulator("10.0.2.2", 9199) }
    val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(app).apply { useEmulator("10.0.2.2", 8180) }

    companion object {
        const val DEMO_PASSWORD = "milky-rhythm-demo-only"
    }
}

internal enum class DemoCaregiver(val email: String, private val labelMessage: JournalMessage) {
    First("demo-parent-1@example.test", JournalMessage.Caregiver1),
    Second("demo-parent-2@example.test", JournalMessage.Caregiver2);

    val label: String get() = labelMessage.text()
}
