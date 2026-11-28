package com.skyplus.billdesk.ui.backup

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.skyplus.billdesk.data.backup.LocalBackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

data class BackupUiState(
    val backups: List<LocalBackupManager.BackupInfo> = emptyList(),
    val lastBackupAtMillis: Long? = null,
    val busy: Boolean = false,
    val status: String = "No backup created yet",
    val error: String? = null
)

class BackupViewModel(application: Application) : AndroidViewModel(application) {
    private val manager = LocalBackupManager(application)
    private val mutable = MutableStateFlow(BackupUiState())
    val state: StateFlow<BackupUiState> = mutable.asStateFlow()

    init { refresh() }

    fun refresh() {
        val backups = manager.listBackups()
        mutable.value = mutable.value.copy(backups = backups,
            lastBackupAtMillis = backups.firstOrNull()?.createdAtMillis,
            status = if (backups.isEmpty()) "No backup created yet" else "${backups.size} encrypted backup(s) available")
    }

    fun createBackup() = runOperation("Creating encrypted local backup…") {
        val backup = manager.createBackup()
        "Backup complete: ${backup.file.name}"
    }

    fun restore(file: File) = runOperation("Validating and restoring backup…") {
        val restored = manager.restoreBackup(file)
        "Restored ${restored.file.name}; database integrity verified"
    }

    private fun runOperation(initial: String, operation: suspend () -> String) {
        viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, status = initial, error = null)
            try {
                val message = operation()
                val backups = manager.listBackups()
                mutable.value = mutable.value.copy(backups = backups,
                    lastBackupAtMillis = backups.firstOrNull()?.createdAtMillis, status = message)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutable.value = mutable.value.copy(error = failure.message ?: "Backup operation failed", status = "Failed")
            } finally {
                mutable.value = mutable.value.copy(busy = false)
            }
        }
    }
}
