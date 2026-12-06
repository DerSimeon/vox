package lol.simeon.vox.detekt

import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.RuleSet
import io.gitlab.arturbosch.detekt.api.RuleSetProvider

class VoxRuleSetProvider : RuleSetProvider {
    override val ruleSetId: String = "vox"

    override fun instance(config: Config): RuleSet = RuleSet(
        ruleSetId,
        listOf(
            OneClassPerFile(config),
        ),
    )
}
