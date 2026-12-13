package ai.xiaole.app.agent.terminal

import org.junit.Assert.*
import org.junit.Test

class BuildArtifactReportTest {
    private val json = """{"jobId":"0123456789abcdef0123456789abcdef","outcome":"succeeded","exitCode":0,
        "artifacts":[{"path":"/workspace/项目/app.apk","kind":"apk","size":3,
        "sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        "manifest":true,"dex":true,"resources":true,"alignmentVerified":true,"signatureVerified":false,"targetAbis":["arm64-v8a"]}]}"""

    @Test fun preservesUnsignedResultAndRejectsPathsOutsideTheSelectedWorkspace() {
        val apk = BuildArtifactReport.parse(json).artifacts.single()
        assertEquals("项目/app.apk", apk.path)
        assertFalse(apk.signatureVerified)
        assertEquals(listOf("arm64-v8a"), apk.targetAbis)
        for (invalid in listOf("/workspace/../a", "/workspace2", "/other", "/workspace/mounts/private")) {
            assertThrows(IllegalArgumentException::class.java) { BuildArtifactReport.parse(json.replace("/workspace", invalid)) }
        }
    }

    @Test fun unsuccessfulBuildDoesNotExposeArtifacts() {
        assertTrue(BuildArtifactReport.parse(json.replace("succeeded", "failed")).artifacts.isEmpty())
        assertTrue(BuildArtifactReport.parse(json.replace("\"exitCode\":0", "\"exitCode\":1")).artifacts.isEmpty())
        assertTrue(BuildArtifactReport.parse(json.replace("\"exitCode\":0", "\"exitCode\":0.9")).artifacts.isEmpty())
    }

    @Test fun malformedFieldsCannotBeCoercedIntoVerifiedResults() {
        val text = json.replace("\"signatureVerified\":false", "\"signatureVerified\":\"true\"")
        assertFalse(BuildArtifactReport.parse(text).artifacts.single().signatureVerified)
        assertThrows(IllegalArgumentException::class.java) { BuildArtifactReport.parse(json.replace("\"size\":3", "\"size\":3.8")) }
    }
}
