package dev.milkyrhythm.journal

import android.app.Application
import android.content.res.Configuration
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MilkyRhythmApplication : Application() {
    lateinit var auth: FirebaseAuth
        private set
    lateinit var firestore: FirebaseFirestore
        private set

    override fun onCreate() {
        super.onCreate()
        JournalLanguage.followPhoneLocale(resources.configuration.locales[0])
        val firebase = JournalFirebase(this)
        auth = firebase.auth
        firestore = firebase.firestore
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        JournalLanguage.followPhoneLocale(newConfig.locales[0])
    }
}
