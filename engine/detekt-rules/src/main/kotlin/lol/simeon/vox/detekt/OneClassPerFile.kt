package lol.simeon.vox.detekt

import io.gitlab.arturbosch.detekt.api.CodeSmell
import io.gitlab.arturbosch.detekt.api.Config
import io.gitlab.arturbosch.detekt.api.Debt
import io.gitlab.arturbosch.detekt.api.Entity
import io.gitlab.arturbosch.detekt.api.Issue
import io.gitlab.arturbosch.detekt.api.Rule
import io.gitlab.arturbosch.detekt.api.Severity
import org.jetbrains.kotlin.psi.KtClassOrObject
import org.jetbrains.kotlin.psi.KtFile

/**
 * Every Kotlin file declares at most one top-level class, interface, object or enum.
 * Nested and inner declarations are fine; top-level functions, properties and typealiases do not count.
 */
class OneClassPerFile(config: Config = Config.empty) : Rule(config) {
    override val issue = Issue(
        javaClass.simpleName,
        Severity.Style,
        "Each file must declare at most one top-level class-like declaration.",
        Debt.FIVE_MINS,
    )

    override fun visitKtFile(file: KtFile) {
        super.visitKtFile(file)
        val classes = file.declarations.filterIsInstance<KtClassOrObject>()
        if (classes.size <= 1) return
        val names = classes.joinToString { it.name ?: "<anonymous>" }
        for (extra in classes.drop(1)) {
            report(
                CodeSmell(
                    issue,
                    Entity.from(extra),
                    "File ${file.name} declares ${classes.size} top-level classes ($names); move '${extra.name}' into its own file.",
                ),
            )
        }
    }
}
