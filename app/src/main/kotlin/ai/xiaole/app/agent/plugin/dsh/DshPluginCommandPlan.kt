package ai.xiaole.app.agent.plugin.dsh

import ai.xiaole.app.agent.terminal.shellQuote

internal enum class DshPluginOperation {
    INSTALL,
    REMOVE,
    LIST,
    START,
}

internal data class DshPluginCommandPlan(
    val operation: DshPluginOperation,
    val profileName: String,
    val dshHomePath: String,
    val profileDirectoryPath: String,
    val command: String,
)

internal object DshPluginCommandBuilder {
    fun install(
        profileName: String,
        dshHomePath: String,
        profileDirectoryPath: String,
        source: String,
    ): DshPluginCommandPlan {
        validateProfileName(profileName)
        validateValue(source, "plugin source")
        return plan(
            DshPluginOperation.INSTALL,
            profileName,
            dshHomePath,
            profileDirectoryPath,
            "dsh plugin --profile ${shellQuote(profileName)} add ${shellQuote(source)} -w",
        )
    }

    fun remove(
        profileName: String,
        dshHomePath: String,
        profileDirectoryPath: String,
        packageName: String,
    ): DshPluginCommandPlan {
        validateProfileName(profileName)
        validateValue(packageName, "plugin name")
        return plan(
            DshPluginOperation.REMOVE,
            profileName,
            dshHomePath,
            profileDirectoryPath,
            "dsh plugin --profile ${shellQuote(profileName)} remove ${shellQuote(packageName)}",
        )
    }

    fun list(
        profileName: String,
        dshHomePath: String,
        profileDirectoryPath: String,
    ): DshPluginCommandPlan {
        validateProfileName(profileName)
        return plan(
            DshPluginOperation.LIST,
            profileName,
            dshHomePath,
            profileDirectoryPath,
            "dsh plugin --profile ${shellQuote(profileName)} list --depth 0",
        )
    }

    fun start(
        profileName: String,
        dshHomePath: String,
        profileDirectoryPath: String,
    ): DshPluginCommandPlan {
        validateProfileName(profileName)
        return plan(
            DshPluginOperation.START,
            profileName,
            dshHomePath,
            profileDirectoryPath,
            "exec ${shellQuote("dsh")} --profile ${shellQuote(profileName)}",
        )
    }

    private fun plan(
        operation: DshPluginOperation,
        profileName: String,
        dshHomePath: String,
        profileDirectoryPath: String,
        body: String,
    ): DshPluginCommandPlan {
        validateValue(dshHomePath, "DSH home path")
        validateValue(profileDirectoryPath, "DSH profile path")
        return DshPluginCommandPlan(
            operation = operation,
            profileName = profileName,
            dshHomePath = dshHomePath,
            profileDirectoryPath = profileDirectoryPath,
            command = "export DSH_HOME=${shellQuote(dshHomePath)} && " +
                "cd ${shellQuote(profileDirectoryPath)} && $body",
        )
    }

    private fun validateProfileName(value: String) {
        if (!PROFILE_NAME.matches(value)) throw IllegalArgumentException("Invalid DSH profile name")
    }

    private fun validateValue(value: String, label: String) {
        if (value.trim().isEmpty() || value.any(Char::isISOControl)) {
            throw IllegalArgumentException("$label must not be blank or contain control characters")
        }
    }

    private val PROFILE_NAME = Regex("[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}")
}
