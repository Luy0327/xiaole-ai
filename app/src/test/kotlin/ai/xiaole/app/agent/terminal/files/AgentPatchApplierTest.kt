package ai.xiaole.app.agent.terminal.files

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentPatchApplierTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun applier(): AgentPatchApplier = AgentPatchApplier(LocalFileToolBackend(temporary.root))

    @Test fun laterConflictLeavesEarlierFilesUntouched() {
        val file = temporary.newFile("a").apply { writeText("original\n") }
        assertEquals("MATCH_NOT_FOUND", failure(patch("*** Add File: b", "+new", "*** Update File: a", "@@", "-missing", "+bad")))
        assertFalse(File(temporary.root, "b").exists())
        assertEquals("original\n", file.readText())
    }

    @Test fun preflightSeesPriorEditsAndMoves() {
        applier().apply(patch("*** Add File: a", "+one", "*** Update File: a", "*** Move to: b", "@@", "-one", "+two",
            "*** Update File: b", "@@", "-two", "+three"))
        assertEquals("three\n", File(temporary.root, "b").readText())
    }

    private fun patch(vararg body: String): String =
        (listOf("*** Begin Patch") + body + "*** End Patch").joinToString("\n")

    private fun failure(patch: String): String = try {
        applier().apply(patch)
        error("expected failure")
    } catch (error: FileToolException) {
        error.code
    }

    @Test fun addFileWritesEveryLineWithATrailingNewline() {
        val result = JSONObject(applier().apply(patch("*** Add File: src/New.kt", "+fun main() = Unit", "+")))
        assertEquals(1, result.getInt("created"))
        assertEquals("fun main() = Unit\n\n", File(temporary.root, "src/New.kt").readText())
    }

    @Test fun updateMatchesContextAndKeepsCrlfLineEndings() {
        val file = temporary.newFile("a.txt").apply { writeText("a\r\nold\r\nb\r\n") }
        applier().apply(patch("*** Update File: a.txt", "@@", " a", "-old", "+new"))
        assertEquals("a\r\nnew\r\nb\r\n", file.readText())
    }

    @Test fun laterHunksContinueAfterThePreviousMatch() {
        val file = temporary.newFile("dup.txt").apply { writeText("x\nA\nx\nA\n") }
        applier().apply(
            patch(
                "*** Update File: dup.txt",
                "@@", " x", "-A", "+A1",
                "@@", " x", "-A", "+A2",
            ),
        )
        assertEquals("x\nA1\nx\nA2\n", file.readText())
    }

    @Test fun missingContextLeavesTheFileUntouched() {
        val original = "alpha\nbeta\n"
        val file = temporary.newFile("b.txt").apply { writeText(original) }
        assertEquals(
            "MATCH_NOT_FOUND",
            failure(patch("*** Update File: b.txt", "@@", " nope", "-beta", "+gamma")),
        )
        assertEquals(original, file.readText())
    }

    @Test fun deletionRemovesTheFile() {
        val file = temporary.newFile("gone.txt").apply { writeText("x") }
        val result = JSONObject(applier().apply(patch("*** Delete File: gone.txt")))
        assertEquals(1, result.getInt("deleted"))
        assertFalse(file.exists())
    }

    @Test fun moveWritesTheDestinationAndRemovesTheSource() {
        val file = temporary.newFile("old.txt").apply { writeText("keep\nold\n") }
        val result = JSONObject(applier().apply(patch("*** Update File: old.txt", "*** Move to: moved/new.txt", "@@", "-old", "+new")))
        assertEquals(1, result.getInt("moved"))
        assertFalse(file.exists())
        assertEquals("keep\nnew\n", File(temporary.root, "moved/new.txt").readText())
    }

    @Test fun addRefusesToOverwriteAnExistingFile() {
        temporary.newFile("exists.txt").apply { writeText("x") }
        assertEquals("FILE_EXISTS", failure(patch("*** Add File: exists.txt", "+y")))
    }

    @Test fun endOfFileAnchorOnlyMatchesTheTail() {
        val once = temporary.newFile("once.txt").apply { writeText("note\nend\n") }
        applier().apply(patch("*** Update File: once.txt", "@@", " note", "-end", "+tail", "*** End of File"))
        assertEquals("note\ntail\n", once.readText())

        val twice = temporary.newFile("twice.txt").apply { writeText("end\nend\n") }
        applier().apply(patch("*** Update File: twice.txt", "@@", "-end", "+x", "*** End of File"))
        assertEquals("end\nx\n", twice.readText())
    }

    @Test fun staleRevisionBlocksTheUpdate() {
        val file = temporary.newFile("rev.txt").apply { writeText("a\n") }
        val revision = JSONObject(FileToolDispatcher.execute(LocalFileToolBackend(temporary.root), "stat_file", JSONObject().put("path", file.name)))
            .getJSONObject("file").getString("revision")
        file.writeText("changed\n")
        assertEquals("FILE_CHANGED", failureAtRevision(patch("*** Update File: rev.txt", "@@", "-a", "+b"), revision))
    }

    @Test fun multipleOperationsApplyInOneCall() {
        temporary.newFile("keep.txt").apply { writeText("a\n") }
        temporary.newFile("removed.txt").apply { writeText("x\n") }
        val result = JSONObject(
            applier().apply(
                patch(
                    "*** Add File: added.txt", "+x",
                    "*** Update File: keep.txt", "@@", "-a", "+b",
                    "*** Delete File: removed.txt",
                ),
            ),
        )
        assertEquals(3, result.getInt("operations"))
        assertEquals("x\n", File(temporary.root, "added.txt").readText())
        assertEquals("b\n", File(temporary.root, "keep.txt").readText())
    }

    @Test fun structureErrorsFailBeforeWritingAnything() {
        assertEquals("PATCH_SYNTAX", failure("*** Update File: a.txt\n@@\n-a\n+b"))
        assertEquals("PATCH_SYNTAX", failure(patch("*** Update File: a.txt", "@@", "no prefix")))
        assertEquals("PATCH_EMPTY", failure(patch(" ")))
        assertEquals("PATCH_SYNTAX", failure(patch("*** Add File: a.txt", "+x", "*** Nope")))
    }

    @Test fun emptyPatchLineIsAnEmptyContextLine() {
        val file = temporary.newFile("blank.txt").apply { writeText("a\n\nb\n") }
        applier().apply(patch("*** Update File: blank.txt", "@@", " a", "-", "+middle"))
        assertEquals("a\nmiddle\nb\n", file.readText())
    }

    private fun failureAtRevision(patch: String, revision: String): String = try {
        applier().apply(patch, revision)
        error("expected failure")
    } catch (error: FileToolException) {
        error.code
    }
}
