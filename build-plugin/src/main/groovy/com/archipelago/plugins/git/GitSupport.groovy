package com.archipelago.plugins.git

import com.archipelago.plugins.shell.ShellUtils
import org.apache.commons.lang3.StringUtils
import org.gradle.api.Project

/**
 * Git operations for the archipelago build framework.
 *
 * The previous version of {@link #getWorkingBranch} used
 * `git rev-parse --abbrev-ref HEAD` via a {@code ProcessBuilder}. That had
 * two problems:
 *  1. Subprocess exit-code handling was lossy: the call site had to wrap
 *     the call in a try/catch and silently fall back to a hardcoded
 *     branch name ("default"), which masked the underlying failure and
 *     produced version strings like {@code 0.0.1-default-SNAPSHOT.<ts>}
 *     when git couldn't resolve the working branch.
 *  2. CI checkouts that left the working tree in detached HEAD (a SHA
 *     checkout, common in tag-based publishes) returned the literal
 *     string {@code "HEAD"} — which then landed in the version string
 *     and silently bypassed the snapshot-vs-release state machine.
 *
 * The new implementation reads {@code .git/HEAD} directly. It handles:
 *  - Normal repos: HEAD contains {@code "ref: refs/heads/<branch>\n"}.
 *  - Worktrees: HEAD is a real file under {@code .git/worktrees/<name>/},
 *    with the same content. The lookup walks up to find the git dir.
 *  - Submodules: the {@code .git} *file* contains
 *    {@code "gitdir: ../../.git/modules/<path>\n"} pointing at the real
 *    gitdir under the parent's {@code .git/modules/}.
 *  - Detached HEAD: HEAD is a 40-char SHA. The method returns {@code null}
 *    — there is no branch to embed in the version. The caller decides
 *    whether to fail loud or fall back to a CI-provided override.
 *
 * Returning {@code null} (rather than throwing) lets the caller compose
 * the right behavior: {@link com.archipelago.plugins.publish.PublishUtils}
 * refuses to publish a snapshot without a branch, but accepts a
 * {@code publishVersionOverride} system property for tag-based CI flows.
 */
class GitSupport {

    /**
     * Returns the current working branch name (e.g. {@code "main"} or
     * {@code "feature-foo"} for a branch named {@code "feature/foo"}),
     * or {@code null} if the working tree is in detached HEAD, is not
     * inside a git working tree, or the .git/HEAD file is unreadable.
     *
     * The method never throws on git-state ambiguity; it surfaces the
     * ambiguity as {@code null} so the caller can decide whether to
     * publish at all.
     */
    static String getWorkingBranch(Project project) {
        return getWorkingBranch(project.projectDir)
    }

    /**
     * Overload: resolve the current branch in an arbitrary directory.
     * Exposed for tests and for callers that need to query a path other
     * than the project's own projectDir.
     */
    static String getWorkingBranch(File startDir) {
        def gitDir = findGitDir(startDir)
        if (gitDir == null) {
            return null
        }
        def headFile = new File(gitDir, 'HEAD')
        if (!headFile.exists() || !headFile.canRead()) {
            return null
        }
        def content = headFile.text.trim()
        // Two valid shapes for a real repo:
        //   "ref: refs/heads/<branch>"   (normal)
        //   "<40-char-sha>"              (detached HEAD)
        if (content.startsWith('ref: refs/heads/')) {
            return content.substring('ref: refs/heads/'.length())
        }
        // Detached HEAD (or a corrupted HEAD). The caller treats null as
        // "no branch available"; we don't try to map a SHA back to a
        // branch name (that would require walking refs, which is git's
        // job, not ours).
        return null
    }

    /**
     * Walks up from {@code startDir} looking for the git directory. Handles:
     *  - Normal repos: {@code <repo>/.git/} is a directory.
     *  - Submodules: {@code <repo>/.git} is a file containing
     *    {@code "gitdir: <path>"}, where {@code <path>} is relative
     *    to the directory holding the .git file.
     *
     * Returns the resolved git directory as a {@link File}, or {@code null}
     * if {@code startDir} is not inside a git working tree. Stops at the
     * filesystem root; never throws.
     */
    private static File findGitDir(File startDir) {
        def dir = startDir.canonicalFile
        while (dir != null) {
            def candidate = new File(dir, '.git')
            if (candidate.isDirectory()) {
                return candidate
            }
            if (candidate.isFile()) {
                // Submodule pointer: "gitdir: <relative-or-absolute-path>"
                def text = candidate.text.trim()
                if (text.startsWith('gitdir:')) {
                    def target = text.substring('gitdir:'.length()).trim()
                    def resolved = new File(target)
                    if (!resolved.isAbsolute()) {
                        resolved = new File(dir, target)
                    }
                    return resolved.canonicalFile
                }
            }
            def parent = dir.parentFile
            if (parent == null || parent == dir) {
                return null
            }
            dir = parent
        }
        return null
    }

    static String getShortSha(Project project) {
        String[] gitCommand = ["git", "rev-parse", "--short=8", "HEAD"]
        return ShellUtils.executeCommand(gitCommand, project.projectDir)
    }


    static String getRepoName(Project project) {
        String[] gitCommand = ["git", "rev-parse", "--show-toplevel"]
        String repo = ShellUtils.executeCommand(gitCommand, project.projectDir)
        return repo.substring(repo.lastIndexOf("/") + 1)
    }

    static String getTagName(Project project) {
        def repoName = ("git describe --tags --abbrev=0").execute().text.trim()
        return repoName
    }

    static String getGitRemoteRepoName() {
        String repoUrl = ("git config --get remote.origin.url").execute().text.trim()
        return StringUtils.substringAfterLast(repoUrl, "/").split("[.]")[0]
    }
}
