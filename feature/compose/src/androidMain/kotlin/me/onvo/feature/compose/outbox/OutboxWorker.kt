package me.onvo.feature.compose.outbox

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import me.onvo.domain.session.SessionState
import me.onvo.domain.session.SessionStore
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * Sends what waits as soon as there is a connection, also after the app was closed. It shares the
 * outboxes with the open app, which let only one of them send at a time.
 */
class OutboxWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters),
    KoinComponent {
    override suspend fun doWork(): Result {
        // After a cold start the login is read first.
        val session = withTimeoutOrNull(LOGIN) { get<SessionStore>().state.first { it != SessionState.Launching } }
        return when (session) {
            is SessionState.Member -> if (sendAll()) Result.success() else Result.retry()
            null -> Result.retry()
            // Without a login nothing can go out. The next login starts it again.
            else -> Result.success()
        }
    }

    private suspend fun sendAll(): Boolean {
        val posts = get<PostOutbox>().drain()
        val stories = get<StoryOutbox>().drain()
        return posts && stories
    }

    private companion object {
        val LOGIN = 20.seconds
    }
}

/** Asks the system for [OutboxWorker]. */
internal class WorkManagerRunner(
    private val context: Context,
) : OutboxRunner {
    override fun schedule() {
        val request =
            OneTimeWorkRequestBuilder<OutboxWorker>()
                .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
                // The open app sends at once. This is for the case that it does not get to the end.
                .setInitialDelay(DELAY, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF, TimeUnit.SECONDS)
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, request)
    }

    private companion object {
        const val NAME = "me.onvo.outbox"
        const val DELAY = 10L
        const val BACKOFF = 30L
    }
}
