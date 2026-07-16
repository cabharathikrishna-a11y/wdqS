package com.example.api

import android.content.Context
import android.util.Log
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlinx.coroutines.suspendCancellableCoroutine

object UserProfileFirestoreCacheManager {
    private const val TAG = "UserProfileCache"
    private const val COLLECTION_NAME = "user_info"

    private suspend fun <T> com.google.android.gms.tasks.Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { task ->
            if (task.isSuccessful) {
                cont.resume(task.result)
            } else {
                cont.resumeWithException(task.exception ?: Exception("Task failed"))
            }
        }
    }

    /**
     * Uploads the local user's profile info to Cloud Firestore.
     * Collection: "user_info", Document: user's email.
     */
    suspend fun uploadLocalProfile(
        context: Context,
        username: String,
        name: String,
        nickname: String,
        emoji: String,
        email: String,
        appVersion: String,
        timestamp: Long
    ) {
        try {
            if (email.isBlank()) {
                Log.w(TAG, "Cannot upload to Firestore: email is blank.")
                return
            }

            // Using the "main" Firestore database instance as defined in other modules
            val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                com.google.firebase.FirebaseApp.getInstance(),
                "main"
            )

            val docRef = firestore.collection(COLLECTION_NAME).document(email)

            val profileData = mapOf(
                "name" to name,
                "nickname" to nickname,
                "emoji" to emoji,
                "email" to email,
                "appVersion" to appVersion,
                "profileLastUpdatedTs" to timestamp
            )

            docRef.set(profileData).awaitTask()
            Log.d(TAG, "Successfully uploaded profile to Firestore under user_info/$email")

            // Also upload profile under users/$username collection for username-based lookup fallback
            try {
                val userDocRef = firestore.collection("users").document(username)
                userDocRef.set(profileData, com.google.firebase.firestore.SetOptions.merge()).awaitTask()
                Log.d(TAG, "Successfully mirrored profile to Firestore under users/$username")
            } catch (ex: Exception) {
                Log.w(TAG, "Failed to mirror profile to users/$username: ${ex.message}")
            }

            // Cache locally in SharedPreferences to prevent re-downloads and keep reads low
            val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("user_name_$username", name)
                .putString("user_nickname_$username", nickname)
                .putString("user_emoji_$username", emoji)
                .putLong("other_user_ts_$username", timestamp)
                .apply()

        } catch (e: Exception) {
            Log.e(TAG, "Failed to upload profile to Firestore", e)
        }
    }

    /**
     * Syncs a peer user's profile if their remote timestamp in Realtime Database
     * is newer than our locally cached timestamp.
     * This keeps Firestore reads extremely low since we only fetch when we see a timestamp bump!
     */
    suspend fun checkAndSyncPeerProfile(context: Context, username: String, remoteUser: UserRemote) {
        // ONLY check profileLastUpdatedTs. Do not fall back to general activity timestamps!
        val remoteTs = remoteUser.profileLastUpdatedTs ?: 0L
        if (remoteTs == 0L) {
            return
        }

        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val cachedTs = prefs.getLong("other_user_ts_$username", 0L)

        // Only sync if remote timestamp is strictly newer
        if (remoteTs > cachedTs) {
            val email = remoteUser.email
            Log.d(TAG, "Peer $username has updated profile (remote ts: $remoteTs > cached ts: $cachedTs). Downloading from Firestore...")
            try {
                val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance(
                    com.google.firebase.FirebaseApp.getInstance(),
                    "main"
                )

                var doc: com.google.firebase.firestore.DocumentSnapshot? = null
                if (!email.isNullOrBlank()) {
                    val docRef = firestore.collection(COLLECTION_NAME).document(email)
                    try {
                        val d = docRef.get().awaitTask()
                        if (d.exists()) {
                            doc = d
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "Could not fetch user_info by email: ${e.message}")
                    }
                }

                if (doc == null || !doc.exists()) {
                    // Try direct username collection as fallback
                    val docRef = firestore.collection("users").document(username)
                    try {
                        val d = docRef.get().awaitTask()
                        if (d.exists()) {
                            doc = d
                        }
                    } catch (e: Exception) {
                        Log.d(TAG, "Could not fetch users by username: ${e.message}")
                    }
                }

                if (doc != null && doc.exists()) {
                    val name = doc.getString("name")
                    val nickname = doc.getString("nickname")
                    val emoji = doc.getString("emoji")
                    val docTs = doc.getLong("profileLastUpdatedTs") ?: remoteTs
                    val finalTs = maxOf(docTs, remoteTs)

                    Log.d(TAG, "Downloaded profile for $username: name=$name, nickname=$nickname, emoji=$emoji")

                    val editor = prefs.edit()
                    if (name != null) editor.putString("user_name_$username", name)
                    if (nickname != null) editor.putString("user_nickname_$username", nickname)
                    if (emoji != null) editor.putString("user_emoji_$username", emoji)
                    editor.putLong("other_user_ts_$username", finalTs)
                    editor.apply()
                } else {
                    Log.w(TAG, "No Firestore document found for $username. Creating one using local RTDB data as fallback.")
                    val defaultName = remoteUser.name ?: username
                    val defaultNickname = remoteUser.nickname ?: defaultName
                    val defaultEmoji = remoteUser.emoji ?: "👤"
                    val appVersion = remoteUser.appVersion ?: "1.0.0"

                    val profileData = mapOf(
                        "name" to defaultName,
                        "nickname" to defaultNickname,
                        "emoji" to defaultEmoji,
                        "email" to (email ?: ""),
                        "appVersion" to appVersion,
                        "profileLastUpdatedTs" to remoteTs
                    )

                    if (!email.isNullOrBlank()) {
                        firestore.collection(COLLECTION_NAME).document(email).set(profileData)
                    }
                    firestore.collection("users").document(username).set(profileData)

                    val editor = prefs.edit()
                    editor.putString("user_name_$username", defaultName)
                    editor.putString("user_nickname_$username", defaultNickname)
                    editor.putString("user_emoji_$username", defaultEmoji)
                    editor.putLong("other_user_ts_$username", remoteTs)
                    editor.apply()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error syncing peer profile for $username", e)
            }
        }
    }
}
