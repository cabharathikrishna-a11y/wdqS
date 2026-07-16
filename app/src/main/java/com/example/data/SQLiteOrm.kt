package com.example.data

import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * A lightweight, high-integrity SQLite ORM layer for Composable applications.
 * Enforces validation, sanitization, and referential integrity constraints
 * prior to writing tasks, journal entries, and financial ledger records.
 */
class SQLiteOrm(private val db: AppDatabase) {

    class OrmValidationException(message: String) : IllegalArgumentException(message)

    // =========================================================================
    // 1. Task ORM Operations
    // =========================================================================

    /**
     * Inserts or updates a task with full data validation and sanitization.
     * Enforces non-blank title, priority normalization, non-negative time,
     * and referential integrity of parent-child tasks.
     */
    suspend fun saveTask(task: Task): Long {
        val sanitizedTask = validateAndSanitizeTask(task)
        return if (sanitizedTask.id == 0) {
            db.taskDao().insertTask(sanitizedTask)
        } else {
            db.taskDao().updateTask(sanitizedTask)
            sanitizedTask.id.toLong()
        }
    }

    private suspend fun validateAndSanitizeTask(task: Task): Task {
        val trimmedTitle = task.title.trim()
        if (trimmedTitle.isEmpty()) {
            throw OrmValidationException("Database Integrity Error: Task title cannot be blank.")
        }

        val validatedPriority = when (task.priority.uppercase(Locale.ROOT)) {
            "HIGH", "MEDIUM", "LOW" -> task.priority.uppercase(Locale.ROOT)
            else -> "MEDIUM"
        }

        val validatedMinutes = task.estimatedMinutes.coerceAtLeast(0)
        val validatedActual = task.actualMinutes.coerceAtLeast(0)

        // Referential Integrity Rule: Verify that the parent task exists
        task.parentTaskId?.let { parentId ->
            if (parentId != 0) {
                val parentTask = db.taskDao().getTaskById(parentId)
                if (parentTask == null) {
                    throw OrmValidationException("Referential Integrity Violated: Parent Task with ID $parentId does not exist.")
                }
            }
        }

        return task.copy(
            title = trimmedTitle,
            description = task.description.trim(),
            priority = validatedPriority,
            estimatedMinutes = validatedMinutes,
            actualMinutes = validatedActual
        )
    }

    suspend fun deleteTask(task: Task) {
        db.taskDao().deleteTask(task)
    }

    fun getAllTasks(): Flow<List<Task>> {
        return db.taskDao().getAllTasks()
    }


    // =========================================================================
    // 2. Journal Entry ORM Operations
    // =========================================================================

    /**
     * Saves a journal entry, ensuring the title and content are non-empty,
     * trimmed, and dateString is valid "YYYY-MM-DD" format.
     */
    suspend fun saveJournalEntry(entry: JournalEntry): Long {
        val sanitizedEntry = validateAndSanitizeJournalEntry(entry)
        return db.journalDao().insertJournalEntry(sanitizedEntry)
    }

    private fun validateAndSanitizeJournalEntry(entry: JournalEntry): JournalEntry {
        val trimmedTitle = entry.title.trim()
        val trimmedText = entry.text.trim()

        if (trimmedTitle.isEmpty()) {
            throw OrmValidationException("Database Integrity Error: Journal title cannot be blank.")
        }
        if (trimmedText.isEmpty()) {
            throw OrmValidationException("Database Integrity Error: Journal content text cannot be blank.")
        }

        // Standardize dateString to YYYY-MM-DD
        val datePattern = """^\d{4}-\d{2}-\d{2}$""".toRegex()
        val validatedDateString = if (datePattern.matches(entry.dateString)) {
            entry.dateString
        } else {
            try {
                val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(entry.dateString)
                if (parsed != null) {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
                } else {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                }
            } catch (e: Exception) {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
            }
        }

        return entry.copy(
            title = trimmedTitle,
            text = trimmedText,
            dateString = validatedDateString
        )
    }

    suspend fun deleteJournalEntry(entry: JournalEntry) {
        db.journalDao().deleteJournalEntry(entry)
    }

    fun getAllJournalEntries(): Flow<List<JournalEntry>> {
        return db.journalDao().getAllJournalEntries()
    }


    // =========================================================================
    // 3. Financial Record (Ledger Entry) ORM Operations
    // =========================================================================

    /**
     * Enforces validation on financial ledger records (e.g., positive amount,
     * valid transaction type, and non-empty category tags).
     */
    suspend fun saveLedgerEntry(entry: LedgerEntry) {
        val sanitizedEntry = validateAndSanitizeLedgerEntry(entry)
        db.ledgerDao().insertLedgerEntry(sanitizedEntry)
    }

    private fun validateAndSanitizeLedgerEntry(entry: LedgerEntry): LedgerEntry {
        if (entry.amount <= 0.0) {
            throw OrmValidationException("Database Integrity Error: Financial ledger amount must be positive.")
        }

        val validatedType = when (entry.type.uppercase(Locale.ROOT)) {
            "INCOME", "EXPENSE" -> entry.type.uppercase(Locale.ROOT)
            else -> throw OrmValidationException("Database Integrity Error: Invalid ledger entry type. Must be INCOME or EXPENSE.")
        }

        val trimmedCategory = entry.categoryTag.trim()
        if (trimmedCategory.isEmpty()) {
            throw OrmValidationException("Database Integrity Error: Financial category tag cannot be blank.")
        }

        return entry.copy(
            type = validatedType,
            categoryTag = trimmedCategory,
            note = entry.note.trim()
        )
    }

    suspend fun deleteLedgerEntry(entry: LedgerEntry) {
        db.ledgerDao().deleteLedgerEntry(entry)
    }

    fun getAllLedgerEntries(): Flow<List<LedgerEntry>> {
        return db.ledgerDao().getAllLedgerEntries()
    }
}
