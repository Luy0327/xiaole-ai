package io.github.luy.xiaoleai.ui.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillDeletionPolicyTest {
    @Test
    fun skillsPageDeletesOnlyUserSkillsAndPluginPageDeletesOnlyPlugins() {
        assertTrue(skill(source = "user", installed = true).canDeleteUserSkill)
        assertFalse(skill(source = "plugin", installed = true).canDeleteUserSkill)
        assertFalse(skill(source = "builtin", installed = true).canDeleteUserSkill)
        assertFalse(skill(source = "user", installed = false).canDeleteUserSkill)
        assertTrue(skill(source = "plugin", installed = true).canDeletePlugin)
        assertFalse(skill(source = "user", installed = true).canDeletePlugin)
        assertFalse(skill(source = "builtin", installed = true).canDeletePlugin)
        assertFalse(skill(source = "plugin", installed = false).canDeletePlugin)
        assertFalse(skill(source = "unknown", installed = true).canDeleteUserSkill)
        assertFalse(skill(source = "unknown", installed = true).canDeletePlugin)
    }

    private fun skill(source: String, installed: Boolean) = SkillItemUi(
        id = "test-skill",
        name = "Test Skill",
        description = "Test deletion policy.",
        source = source,
        enabled = true,
        installed = installed,
        capabilities = emptyList(),
    )
}
