package de.drvlabs.contactgrouper.groups

import de.drvlabs.contactgrouper.AppErrorDetailsFormatter
import kotlinx.coroutines.CancellationException

internal object GroupSyncDiagnostics {

    fun buildTechnicalDetails(
        operation: String,
        throwable: Throwable,
        context: Map<String, Any?> = emptyMap()
    ): String {
        return AppErrorDetailsFormatter.format(
            throwable = throwable,
            heading = "Operation: $operation",
            context = context
        )
    }

    fun reportFailure(
        operation: String,
        throwable: Throwable,
        context: Map<String, Any?> = emptyMap()
    ) {
        val contextSuffix = if (context.isEmpty()) {
            ""
        } else {
            context.entries.joinToString(prefix = " [", postfix = "]") { (key, value) ->
                "$key=$value"
            }
        }

        System.err.println(
            "Group sync failure during $operation$contextSuffix: " +
                "${throwable::class.java.simpleName}: ${throwable.message.orEmpty()}"
        )
        throwable.printStackTrace()
    }
}

internal inline fun <T> providerCall(
    operation: String,
    context: Map<String, Any?> = emptyMap(),
    block: () -> T
): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: SecurityException) {
    throw e
} catch (e: Exception) {
    GroupSyncDiagnostics.reportFailure(operation, e, context)
    Result.failure(e)
}
