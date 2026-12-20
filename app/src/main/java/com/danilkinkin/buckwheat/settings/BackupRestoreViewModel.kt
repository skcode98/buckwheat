package com.danilkinkin.buckwheat.settings

import androidx.lifecycle.ViewModel
import com.danilkinkin.buckwheat.backup.BackupMode
import com.danilkinkin.buckwheat.backup.BackupParseResult
import com.danilkinkin.buckwheat.backup.BackupTable
import com.danilkinkin.buckwheat.backup.RestoreMode
import com.danilkinkin.buckwheat.backup.RestoreResult
import com.danilkinkin.buckwheat.di.BackupRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class BackupRestoreViewModel @Inject constructor(
    private val backupRepository: BackupRepository,
) : ViewModel() {
    suspend fun exportBackup(mode: BackupMode = BackupMode.FULL): String =
        backupRepository.exportBackup(mode)

    // Parse + validate only: the restore dialog shows this summary before anything
    // is written.
    fun previewBackup(json: String): BackupParseResult = backupRepository.previewBackup(json)

    suspend fun restoreBackup(
        json: String,
        mode: RestoreMode,
        tables: Set<BackupTable>,
        dateRange: LongRange? = null,
    ): RestoreResult = backupRepository.restoreBackup(json, mode, tables, dateRange)
}
