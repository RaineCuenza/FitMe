package com.fitme.app.data.firebase

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class FirebaseServices(context: Context) {
    val app: FirebaseApp? = FirebaseApp.getApps(context).firstOrNull { it.name == FirebaseApp.DEFAULT_APP_NAME }
        ?: FirebaseApp.initializeApp(context)
    init { app?.let(AppAttestation::install) }
    val auth: FirebaseAuth? = app?.let(FirebaseAuth::getInstance)
    val firestore: FirebaseFirestore? = app?.let(FirebaseFirestore::getInstance)
}
