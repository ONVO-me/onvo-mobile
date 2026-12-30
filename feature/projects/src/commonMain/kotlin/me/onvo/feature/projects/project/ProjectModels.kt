package me.onvo.feature.projects.project

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import me.onvo.domain.session.SessionScopedCache

/**
 * Hands out the model of a project. Leaving the page does not stop a release: the model lives on
 * until its work is done, and whoever comes back in the meantime gets the same one.
 */
class ProjectModels(
    private val services: ProjectServices,
    /** Lives as long as the app, on the main thread. */
    private val scope: CoroutineScope,
) : SessionScopedCache {
    private class Lease(
        val model: ProjectModel,
    ) {
        var pages = 0
        var ending: Job? = null
    }

    private val leases = mutableMapOf<String, Lease>()

    fun open(id: String): ProjectModel {
        val lease = leases.getOrPut(id) { Lease(ProjectModel(id, services, scope + SupervisorJob(scope.coroutineContext[Job]))) }
        lease.ending?.cancel()
        lease.ending = null
        lease.pages += 1
        return lease.model
    }

    fun close(model: ProjectModel) {
        val lease = leases[model.id]?.takeIf { it.model === model } ?: return
        lease.pages -= 1
        if (lease.pages > 0) return
        model.isInterrupted = false
        lease.ending =
            scope.launch {
                model.state.first { it.work == null }
                model.keep()
                if (leases[model.id] === lease) leases.remove(model.id)
                model.scope.cancel()
            }
    }

    override fun clearSession() {
        leases.values.forEach {
            it.ending?.cancel()
            it.ending = null
            it.model.scope.coroutineContext.job
                .cancel()
        }
        leases.clear()
    }
}
