package com.pocketforge.app.data.git

import com.pocketforge.app.core.common.AppError
import com.pocketforge.app.core.common.AppResult
import com.pocketforge.app.core.common.toAppError
import com.pocketforge.app.data.fs.WorkspaceManager
import com.pocketforge.app.domain.model.GitCommitInfo
import com.pocketforge.app.domain.model.GitDiffResult
import com.pocketforge.app.domain.model.GitStatusEntry
import com.pocketforge.app.domain.model.Project
import com.pocketforge.app.domain.repo.GitRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ListBranchCommand
import org.eclipse.jgit.diff.DiffFormatter
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import java.io.ByteArrayOutputStream
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real Git implementation on top of JGit (spec §31).
 * HTTPS-only: SSH transport is unavailable on un-rooted Android (documented in README §Limitations).
 */
@Singleton
class GitManager @Inject constructor(
    private val workspace: WorkspaceManager,
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) : GitRepository {

    private fun gitFor(project: Project): Git =
        Git.open(workspace.projectDir(project))

    private fun credentials(token: String?): UsernamePasswordCredentialsProvider? =
        token?.takeIf { it.isNotBlank() }?.let { UsernamePasswordCredentialsProvider(it, "") }

    override suspend fun isRepository(project: Project): Boolean = withContext(io) {
        File(workspace.projectDir(project), ".git").exists()
    }

    override suspend fun init(project: Project): AppResult<Unit> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                if (git.repository.repositoryState == org.eclipse.jgit.lib.RepositoryState.BARE) {
                    error("bare")
                }
            }
            if (!isRepository(project)) Git.init().setDirectory(workspace.projectDir(project)).call()
        }.fold({ AppResult.success(Unit) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun status(project: Project): AppResult<List<GitStatusEntry>> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                val st = git.status().call()
                val out = mutableListOf<GitStatusEntry>()
                st.added.forEach { out += GitStatusEntry(it, GitStatusEntry.State.ADDED) }
                st.changed.forEach { out += GitStatusEntry(it, GitStatusEntry.State.MODIFIED) }
                st.removed.forEach { out += GitStatusEntry(it, GitStatusEntry.State.DELETED) }
                st.missing.forEach { out += GitStatusEntry(it, GitStatusEntry.State.DELETED) }
                st.modified.forEach { out += GitStatusEntry(it, GitStatusEntry.State.MODIFIED) }
                st.untracked.forEach { out += GitStatusEntry(it, GitStatusEntry.State.UNTRACKED) }
                st.conflicting.forEach { out += GitStatusEntry(it, GitStatusEntry.State.CONFLICT) }
                out.distinctBy { it.path }
            }
        }.fold({ AppResult.success(it) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun stage(project: Project, paths: List<String>): AppResult<Unit> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                paths.forEach { path ->
                    git.add().addFilepattern(path).call()
                }
            }
        }.fold({ AppResult.success(Unit) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun stageAll(project: Project): AppResult<Unit> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                git.add().addFilepattern(".").call()
                // Stage deletions too
                git.status().call().missing.forEach { git.rm().addFilepattern(it).call() }
            }
        }.fold({ AppResult.success(Unit) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun commit(
        project: Project,
        message: String,
        authorName: String,
        authorEmail: String,
    ): AppResult<String> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                val commit = git.commit()
                    .setMessage(message)
                    .setAuthor(PersonIdent(authorName, authorEmail))
                    .setCommitter(PersonIdent(authorName, authorEmail))
                    .setAllowEmpty(false)
                    .call()
                commit.name()
            }
        }.fold({ AppResult.success(it) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun diff(project: Project): AppResult<GitDiffResult> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                val repo: Repository = git.repository
                val headId: ObjectId? = repo.resolve(Constants.HEAD)
                val outFiles = mutableListOf<GitDiffResult.FileDiff>()
                val list = git.diff().setCached(false).call()
                for (entry in list) {
                    val baos = ByteArrayOutputStream()
                    val df = DiffFormatter(baos)
                    df.setRepository(repo)
                    df.format(entry)
                    val patch = baos.toString("UTF-8")
                    outFiles += GitDiffResult.FileDiff(entry.newPath, entry.changeType.name, patch.take(16000))
                    df.close()
                }
                GitDiffResult(outFiles)
            }
        }.fold({ AppResult.success(it) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun cloneRepository(url: String, intoProjectName: String, token: String?): AppResult<Project> =
        withContext(io) {
            runCatching {
                val dir = workspace.newProjectDirectory(intoProjectName)
                val cmd = Git.cloneRepository()
                    .setURI(url)
                    .setDirectory(dir)
                if (token != null && token.isNotBlank()) cmd.setCredentialsProvider(credentials(token))
                cmd.call().use { }
                "Cloned" to dir
            }.fold(
                { pair ->
                    val dir = pair.second
                    AppResult.success(
                        Project(
                            id = 0, // caller registers the project row
                            name = intoProjectName,
                            path = dir.absolutePath,
                            language = "Git",
                            createdAt = System.currentTimeMillis(),
                            updatedAt = System.currentTimeMillis(),
                            gitInitialized = true,
                        )
                    )
                },
                { e -> AppResult.failure(e.toAppError()) },
            )
        }

    override suspend fun pull(project: Project, token: String?): AppResult<Unit> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                val cmd = git.pull()
                token?.let { cmd.setCredentialsProvider(credentials(it)) }
                cmd.call()
            }
        }.fold({ AppResult.success(Unit) }, { AppResult.failure(it.toAppError()) })
    }

    override suspend fun push(project: Project, token: String?): AppResult<Unit> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                val cmd = git.push().setPushAll().setPushTags()
                token?.let { cmd.setCredentialsProvider(credentials(it)) }
                val results = cmd.call()
                for (r in results) {
                    for (rr in r.remoteUpdates) {
                        if (rr.status != org.eclipse.jgit.transport.RemoteRefUpdate.Status.OK &&
                            rr.status != org.eclipse.jgit.transport.RemoteRefUpdate.Status.UP_TO_DATE
                        ) {
                            throw java.io.IOException("Push rejected: " + rr.status.name)
                        }
                    }
                }
            }
        }.fold(
            { AppResult.success(Unit) },
            { e -> AppResult.failure(e.toAppError()) },
        )
    }

    override suspend fun branches(project: Project): List<String> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                git.branchList().setListMode(ListBranchCommand.ListMode.ALL).call()
                    .map { Repository.shortenRefName(it.name) }
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun checkout(project: Project, branch: String, create: Boolean): AppResult<Unit> =
        withContext(io) {
            runCatching {
                gitFor(project).use { git ->
                    val cmd = git.checkout().setName(branch).setCreateBranch(create)
                    cmd.call()
                }
            }.fold({ AppResult.success(Unit) }, { AppResult.failure(it.toAppError()) })
        }

    override suspend fun log(project: Project, maxCount: Int): List<GitCommitInfo> = withContext(io) {
        runCatching {
            gitFor(project).use { git ->
                git.log().setMaxCount(maxCount).call().map { c: RevCommit ->
                    GitCommitInfo(
                        id = c.name,
                        shortId = c.abbreviate(8).name(),
                        author = c.authorIdent.name,
                        message = c.shortMessage,
                        time = c.commitTime * 1000L,
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        fun isSafeHttpsUrl(url: String): Boolean =
            url.startsWith("https://") || url.startsWith("http://") || url.endsWith(".git")
    }
}
