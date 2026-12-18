package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.AiPlanResult
import com.example.data.model.PriorityItem
import com.example.data.model.ScheduleBlock
import com.example.data.model.SuggestedTask
import com.example.data.model.TaskItem
import com.example.data.model.TaskPriority
import com.example.data.remote.AiPlanDoc
import com.example.data.remote.DailyNoteDoc
import com.example.data.remote.OperationType
import com.example.data.remote.PriorityDoc
import com.example.data.remote.TaskDoc
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

private const val PREFS_NAME = "daynote_prefs"
private const val KEY_DARK_MODE = "dark_mode_enabled"

class FirestoreDailyPlanRepository(
    context: Context,
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(
        context.applicationContext.getString(R.string.firestore_database_id)
    )
) {
    private val auth = Firebase.auth
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    fun getDarkModePreference(defaultDark: Boolean): Boolean =
        if (prefs.contains(KEY_DARK_MODE)) prefs.getBoolean(KEY_DARK_MODE, defaultDark) else defaultDark

    fun setDarkModePreference(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
    }

    fun observePriorities(): Flow<List<PriorityItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/priorities"
        emitAll(
            userRoot(uid).collection("priorities")
                .snapshots()
                .map { snapshot ->
                    val docs = snapshot.toObjects(
                        PriorityDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                    val bySlot = docs.associateBy { it.slot.toInt() }
                    (0..2).map { slot ->
                        val doc = bySlot[slot]
                        PriorityItem(
                            slot = slot,
                            text = doc?.text.orEmpty(),
                            isCompleted = doc?.completed ?: false
                        )
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeTasks(): Flow<List<TaskItem>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/tasks"
        emitAll(
            userRoot(uid).collection("tasks")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TaskDoc::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).map { doc ->
                        TaskItem(
                            id = doc.id,
                            title = doc.title,
                            timeSlot = doc.timeSlot,
                            priority = TaskPriority.fromString(doc.priority),
                            isCompleted = doc.completed,
                            createdAt = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    fun observeDailyNote(): Flow<String> = flow {
        val uid = requireUserId()
        val path = "users/$uid/notes/daily"
        emitAll(
            userRoot(uid).collection("notes").document("daily")
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        ""
                    } else {
                        snapshot.toObject(
                            DailyNoteDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )?.content.orEmpty()
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(uid, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    fun observeAiPlan(): Flow<AiPlanResult?> = flow {
        val uid = requireUserId()
        val path = "users/$uid/aiPlans/latest"
        emitAll(
            userRoot(uid).collection("aiPlans").document("latest")
                .snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) {
                        null
                    } else {
                        val doc = snapshot.toObject(
                            AiPlanDoc::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        ) ?: return@map null
                        val extracted = doc.extractedTasks.mapNotNull { map ->
                            val title = (map["title"] as? String)?.trim().orEmpty()
                            if (title.isEmpty()) return@mapNotNull null
                            SuggestedTask(
                                title = title,
                                priority = TaskPriority.fromString((map["priority"] as? String).orEmpty()),
                                timeSlot = (map["timeSlot"] as? String)?.trim().orEmpty()
                            )
                        }
                        val blocks = doc.timeBlocks.mapNotNull { map ->
                            val activity = (map["activity"] as? String)?.trim().orEmpty()
                            if (activity.isEmpty()) return@mapNotNull null
                            ScheduleBlock(
                                timeSlot = (map["timeSlot"] as? String)?.trim().orEmpty(),
                                activity = activity,
                                note = (map["note"] as? String)?.trim().orEmpty()
                            )
                        }
                        AiPlanResult(
                            summary = doc.summary,
                            keyTakeaways = doc.keyTakeaways,
                            extractedTasks = extracted,
                            timeBlocks = blocks,
                            generatedAt = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }
                }
                .catch { error ->
                    logListenerErrorIfActive(uid, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun savePriority(item: PriorityItem): Result<Unit> {
        val slot = item.slot.coerceIn(0, 2)
        val cleanText = item.text.take(300)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/priorities/slot_$slot"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("priorities").document("slot_$slot")
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "text" to cleanText,
                        "completed" to item.isCompleted,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "slot" to slot.toLong(),
                        "text" to cleanText,
                        "completed" to item.isCompleted,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTask(title: String, timeSlot: String, priority: TaskPriority): Result<Unit> {
        val cleanTitle = title.trim().take(300)
        val cleanTime = timeSlot.trim().take(40)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Task title cannot be empty"))
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("tasks").document()
            docPath = ref.path
            ref.set(
                mapOf(
                    "title" to cleanTitle,
                    "timeSlot" to cleanTime,
                    "priority" to priority.name,
                    "completed" to false,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addTasksBatch(tasks: List<SuggestedTask>): Result<Unit> {
        if (tasks.isEmpty()) return Result.success(Unit)
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks"
        return try {
            val uid = requireUserId()
            val batch = db.batch()
            val col = userRoot(uid).collection("tasks")
            tasks.forEach { task ->
                val cleanTitle = task.title.trim().take(300)
                if (cleanTitle.isNotEmpty()) {
                    val ref = col.document()
                    batch.set(
                        ref,
                        mapOf(
                            "title" to cleanTitle,
                            "timeSlot" to task.timeSlot.trim().take(40),
                            "priority" to task.priority.name,
                            "completed" to false,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTask(task: TaskItem): Result<Unit> {
        val cleanTitle = task.title.trim().take(300)
        val cleanTime = task.timeSlot.trim().take(40)
        if (task.id.isBlank() || cleanTitle.isEmpty()) {
            return Result.failure(IllegalArgumentException("Invalid task update parameters"))
        }
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/${task.id}"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("tasks").document(task.id)
            docPath = ref.path
            ref.update(
                mapOf(
                    "title" to cleanTitle,
                    "timeSlot" to cleanTime,
                    "priority" to task.priority.name,
                    "completed" to task.isCompleted,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteTask(taskId: String): Result<Unit> {
        if (taskId.isBlank()) return Result.failure(IllegalArgumentException("Task ID must not be blank"))
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/tasks/$taskId"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("tasks").document(taskId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveDailyNote(content: String): Result<Unit> {
        val cleanContent = content.take(50000)
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/notes/daily"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("notes").document("daily")
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "content" to cleanContent,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "content" to cleanContent,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveAiPlan(result: AiPlanResult): Result<Unit> {
        val cleanSummary = result.summary.take(1500)
        val cleanTakeaways = result.keyTakeaways.take(20).map { it.take(400) }
        val cleanTasks = result.extractedTasks.take(30).map {
            mapOf(
                "title" to it.title.trim().take(300),
                "priority" to it.priority.name,
                "timeSlot" to it.timeSlot.trim().take(40)
            )
        }
        val cleanBlocks = result.timeBlocks.take(30).map {
            mapOf(
                "timeSlot" to it.timeSlot.trim().take(60),
                "activity" to it.activity.trim().take(200),
                "note" to it.note.trim().take(300)
            )
        }
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/aiPlans/latest"
        return try {
            val uid = requireUserId()
            val ref = userRoot(uid).collection("aiPlans").document("latest")
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "summary" to cleanSummary,
                        "keyTakeaways" to cleanTakeaways,
                        "extractedTasks" to cleanTasks,
                        "timeBlocks" to cleanBlocks,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "summary" to cleanSummary,
                        "keyTakeaways" to cleanTakeaways,
                        "extractedTasks" to cleanTasks,
                        "timeBlocks" to cleanBlocks,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearDay(): Result<Unit> {
        val path = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val root = userRoot(uid)
            val batch = db.batch()

            root.collection("tasks").get().await().documents.forEach { batch.delete(it.reference) }
            root.collection("priorities").get().await().documents.forEach { batch.delete(it.reference) }
            batch.delete(root.collection("notes").document("daily"))
            batch.delete(root.collection("aiPlans").document("latest"))

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun logListenerErrorIfActive(
        uid: String,
        error: Throwable,
        op: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }
}
