package de.drvlabs.contactgrouper.groups

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import de.drvlabs.contactgrouper.AppError
import de.drvlabs.contactgrouper.AppErrorKind
import de.drvlabs.contactgrouper.AppErrorOrigin
import de.drvlabs.contactgrouper.AppErrorReporter
import de.drvlabs.contactgrouper.R
import de.drvlabs.contactgrouper.settings.AppSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceGroupSyncManager(
    private val contentResolver: ContentResolver,
    private val source: DeviceGroupSource,
    private val repository: GroupsRepository,
    private val settingsRepository: AppSettingsRepository,
    private val appErrorReporter: AppErrorReporter = AppErrorReporter(),
    private val getString: (Int) -> String = { "" },
    private val contentObserverFactory: (() -> Unit) -> ContentObserver = { onChange ->
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                onChange()
            }
        }
    },
    private val registerObservers: (ContentObserver) -> Unit = { observer ->
        contentResolver.registerContentObserver(
            ContactsContract.Groups.CONTENT_URI,
            true,
            observer
        )
        contentResolver.registerContentObserver(
            ContactsContract.Data.CONTENT_URI,
            true,
            observer
        )
    },
    private val unregisterObserver: (ContentObserver) -> Unit = { observer ->
        contentResolver.unregisterContentObserver(observer)
    }
) {
    private var scope: CoroutineScope? = null
    private var observer: ContentObserver? = null

    @OptIn(FlowPreview::class)
    fun start(onRingtoneSyncFailure: () -> Unit = {}) {
        if (scope != null) return
        val activeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = activeScope
        // Ringtone writes can trigger our observer. Queue a refresh without cancelling
        // the sync between updating Android and saving the original ringtone in Room.
        val changes = Channel<Unit>(Channel.CONFLATED)
        val contentObserver = contentObserverFactory { changes.trySend(Unit) }
        observer = contentObserver
        try {
            registerObservers(contentObserver)
            activeScope.launch {
                suspend fun sync(kind: AppErrorKind, operation: String) {
                    val result = performSync(kind, operation)
                    if (result is GroupMutationResult.ProviderWriteFailed &&
                        result.action == GroupMutationAction.SYNC_RINGTONES
                    ) {
                        onRingtoneSyncFailure()
                    }
                }

                sync(AppErrorKind.StartupFatal, "startupSync")
                changes.receiveAsFlow().debounce(400).collect {
                    sync(AppErrorKind.RuntimeUnexpected, "observerSync")
                }
            }
        } catch (throwable: Throwable) {
            reportSyncFailure(
                throwable = throwable,
                errorKind = AppErrorKind.StartupFatal,
                operation = "registerObservers"
            )
        }
    }

    fun stop() {
        observer?.let {
            try {
                unregisterObserver(it)
            } catch (e: RuntimeException) {
                GroupSyncDiagnostics.reportFailure("unregisterObserver", e)
            }
        }
        observer = null
        scope?.cancel()
        scope = null
    }

    suspend fun syncNow(): GroupMutationResult {
        return withContext(Dispatchers.IO) {
            performSync(
                errorKind = AppErrorKind.RuntimeUnexpected,
                operation = "manualSync"
            )
        }
    }

    private suspend fun performSync(
        errorKind: AppErrorKind,
        operation: String
    ): GroupMutationResult {
        return try {
            repository.syncDeviceGroups(source) {
                if (settingsRepository.settings.value.autoSyncDeviceGroupChanges) {
                    DeviceSyncRingtoneMode.ApplyImmediately
                } else {
                    DeviceSyncRingtoneMode.RequireConfirmation
                }
            }
        } catch (throwable: Throwable) {
            when (throwable) {
                is CancellationException -> throw throwable
                is SecurityException -> {
                    reportSyncFailure(throwable, errorKind, operation)
                    GroupMutationResult.PermissionDenied
                }
                is Exception -> {
                    GroupSyncDiagnostics.reportFailure(
                        operation = operation,
                        throwable = throwable
                    )
                    reportSyncFailure(throwable, errorKind, operation)
                    GroupMutationResult.ProviderWriteFailed(
                        GroupMutationAction.SYNC_DEVICE_GROUPS
                    )
                }

                else -> throw throwable
            }
        }
    }

    private fun reportSyncFailure(
        throwable: Throwable,
        errorKind: AppErrorKind,
        operation: String
    ) {
        val error = when (errorKind) {
            AppErrorKind.StartupFatal -> AppError.startupFatal(
                origin = AppErrorOrigin.DeviceGroupSync,
                title = getString(R.string.app_error_start_failed_title),
                userMessage = getString(R.string.app_error_groups_startup_message),
                throwable = throwable,
                heading = getString(R.string.app_error_groups_startup_heading),
                context = mapOf("operation" to operation)
            )

            AppErrorKind.RuntimeUnexpected -> AppError.runtimeUnexpected(
                origin = AppErrorOrigin.DeviceGroupSync,
                title = getString(R.string.app_error_group_sync_failed_title),
                userMessage = getString(R.string.app_error_groups_refresh_message),
                throwable = throwable,
                heading = getString(R.string.app_error_groups_refresh_heading),
                context = mapOf("operation" to operation)
            )
        }

        appErrorReporter.report(error)
    }
}
