package com.archipelago.plugins.git

import org.junit.After
import org.junit.Before
import org.junit.Test

import static org.junit.Assert.assertEquals
import static org.junit.Assert.assertNotNull
import static org.junit.Assert.assertNull

/**
 * Unit tests for {@link GitSupport#getWorkingBranch(File)}.
 *
 * The new implementation reads .git/HEAD directly, so these tests
 * construct a fake .git directory under a temp dir and assert the
 * behaviour for each shape. The tests do NOT shell out to git, so
 * they run in any environment without a `git` binary on PATH.
 */
class GitSupportTest {

    private File tempDir

    @Before
    void setUp() {
        tempDir = File.createTempFile('gitsupport-test', '')
        // createTempFile leaves a file, not a dir; clean it and mkdir.
        tempDir.delete()
        tempDir.mkdirs()
    }

    @After
    void tearDown() {
        if (tempDir != null && tempDir.exists()) {
            tempDir.deleteDir()
        }
    }

    // ── Real repo (this very repo) ─────────────────────────────────

    @Test
    void realRepo_returnsCurrentBranch() {
        // The current working directory is the project root, which has
        // a .git dir. The branch should be the one currently checked out.
        // We don't pin a specific branch name (the test should work on
        // any branch) — just assert non-null and non-empty.
        def branch = GitSupport.getWorkingBranch(new File('.'))
        assertNotNull(
            "Expected a branch from the real repo at ${new File('.').absolutePath} but got null",
            branch
        )
        assert branch.length() > 0
    }

    // ── Synthetic repo: branch ─────────────────────────────────────

    @Test
    void syntheticRepo_onBranch_returnsBranchName() {
        def gitDir = new File(tempDir, '.git')
        gitDir.mkdirs()
        new File(gitDir, 'HEAD').text = 'ref: refs/heads/main\n'
        assertEquals('main', GitSupport.getWorkingBranch(tempDir))
    }

    @Test
    void syntheticRepo_onFeatureBranch_returnsBranchName() {
        def gitDir = new File(tempDir, '.git')
        gitDir.mkdirs()
        new File(gitDir, 'HEAD').text = 'ref: refs/heads/feature/auth\n'
        assertEquals('feature/auth', GitSupport.getWorkingBranch(tempDir))
    }

    // ── Synthetic repo: detached HEAD ─────────────────────────────

    @Test
    void syntheticRepo_detachedHead_returnsNull() {
        // Detached HEAD = HEAD is a raw SHA, not a ref.
        def gitDir = new File(tempDir, '.git')
        gitDir.mkdirs()
        new File(gitDir, 'HEAD').text = 'a1b2c3d4e5f6789012345678901234567890abcd\n'
        assertNull(
            "Detached HEAD (raw SHA) should resolve to null, not 'HEAD'",
            GitSupport.getWorkingBranch(tempDir)
        )
    }

    // ── Synthetic repo: submodule pointer ─────────────────────────

    @Test
    void syntheticSubmodule_resolvesViaGitdirFile() {
        // Real .git is at <tempDir>/parent-repo/.git/.
        def parentRepo = new File(tempDir, 'parent-repo')
        parentRepo.mkdirs()
        def realGitDir = new File(parentRepo, '.git')
        realGitDir.mkdirs()
        new File(realGitDir, 'HEAD').text = 'ref: refs/heads/parent-branch\n'

        // The submodule is at <tempDir>/parent-repo/sub/. The .git *file*
        // points to <tempDir>/parent-repo/.git/modules/sub (the real gitdir
        // for this submodule, where the submodule's HEAD lives).
        def sub = new File(parentRepo, 'sub')
        sub.mkdirs()
        def moduleGitDir = new File(realGitDir, 'modules/sub')
        moduleGitDir.mkdirs()
        new File(sub, '.git').text = "gitdir: ${moduleGitDir.absolutePath}\n"
        new File(moduleGitDir, 'HEAD').text = 'ref: refs/heads/sub-branch\n'

        assertEquals('sub-branch', GitSupport.getWorkingBranch(sub))
    }

    // ── Non-repo dir ──────────────────────────────────────────────

    @Test
    void nonRepoDir_returnsNull() {
        // tempDir has no .git (and no .git file). Walking up to /
        // will eventually exhaust — the test relies on no .git at any
        // parent. To avoid hitting the real repo's .git during the
        // walk, we use a fresh /tmp-style path. File.createTempFile
        // gives us a path under java.io.tmpdir; if that's inside a
        // git repo (it usually isn't, but on CI it could be), the
        // test would falsely succeed. The safer approach: build a
        // path under a fresh, deep, non-repo directory.
        def isolated = new File(tempDir, 'isolated/very/deep/path')
        isolated.mkdirs()
        assertNull(
            "Non-repo path should resolve to null but got a branch",
            GitSupport.getWorkingBranch(isolated)
        )
    }

    // ── No .git/HEAD file ─────────────────────────────────────────

    @Test
    void gitDirWithoutHeadFile_returnsNull() {
        def gitDir = new File(tempDir, '.git')
        gitDir.mkdirs()
        // No HEAD file written.
        assertNull(
            "Repo with no HEAD file should resolve to null",
            GitSupport.getWorkingBranch(tempDir)
        )
    }
}
