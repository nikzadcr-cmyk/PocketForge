package com.pocketforge.app.data.repo

import com.pocketforge.app.data.db.AppDatabase
import com.pocketforge.app.data.db.AgentActionEntity
import com.pocketforge.app.data.db.AgentPatchEntity
import com.pocketforge.app.data.db.AgentSessionEntity
import com.pocketforge.app.domain.model.AgentActivityItem
import com.pocketforge.app.domain.model.AgentPatch
import com.pocketforge.app.domain.model.AgentSessionInfo
import com.pocketforge.app.domain.repo.AgentRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private fun AgentSessionEntity.toModel() = AgentSessionInfo(
    id = id, projectId = projectId, goal = goal, startedAt = startedAt, finishedAt = finishedAt,
    state = runCatching { AgentSessionInfo.State.valueOf(state) }.getOrDefault(AgentSessionInfo.State.FAILED),
)

private fun AgentActionEntity.toModel() = AgentActivityItem(
    id = id, sessionId = sessionId, toolName = toolName, title = title, detail = detail,
    state = runCatching { AgentActivityItem.State.valueOf(state) }.getOrDefault(AgentActivityItem.State.DONE), at = at,
)

@Singleton
class AgentRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
) : AgentRepository {

    private val sDao get() = db.agentSessionDao()
    private val aDao get() = db.agentActionDao()
    private val pDao get() = db.agentPatchDao()

    override fun observeSessions(): Flow<List<AgentSessionInfo>> =
        sDao.observeAll().map { list -> list.map { it.toModel() } }

    override fun observeActivity(sessionId: Long): Flow<List<AgentActivityItem>> =
        aDao.observeForSession(sessionId).map { list -> list.map { it.toModel() } }

    override suspend fun startSession(projectId: Long?, goal: String): AgentSessionInfo {
        val id = sDao.insert(
            AgentSessionEntity(projectId = projectId, goal = goal, startedAt = System.currentTimeMillis(), finishedAt = null, state = AgentSessionInfo.State.RUNNING.name)
        )
        return sDao.byId(id)!!.toModel()
    }

    override suspend fun finishSession(id: Long, state: AgentSessionInfo.State) =
        sDao.finish(id, state.name, System.currentTimeMillis())

    override suspend fun logActivity(
        sessionId: Long,
        toolName: String?,
        title: String,
        detail: String,
        state: AgentActivityItem.State,
    ): AgentActivityItem {
        val id = aDao.insert(
            AgentActionEntity(sessionId = sessionId, toolName = toolName, title = title, detail = detail, state = state.name, at = System.currentTimeMillis())
        )
        return aDao.forSession(sessionId).last().toModel().let { it.copy(id = id) }
    }

    override suspend fun updateActivity(id: Long, state: AgentActivityItem.State, detail: String) =
        aDao.update(id, state.name, detail)

    override suspend fun pendingPatches(sessionId: Long): List<AgentPatch> =
        pDao.pending(sessionId).map { AgentPatch(it.filePath, it.before, it.after, it.summary) }

    override suspend fun storePatch(sessionId: Long, patch: AgentPatch) {
        pDao.insert(
            AgentPatchEntity(sessionId = sessionId, filePath = patch.filePath, before = patch.before, after = patch.after, summary = patch.summary)
        )
    }

    override suspend fun resolvePatch(sessionId: Long, filePath: String, accepted: Boolean) =
        pDao.resolve(sessionId, filePath, accepted)
}
