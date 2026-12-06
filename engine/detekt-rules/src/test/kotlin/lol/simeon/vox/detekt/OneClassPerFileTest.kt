package lol.simeon.vox.detekt

import io.gitlab.arturbosch.detekt.test.lint
import kotlin.test.Test
import kotlin.test.assertEquals

class OneClassPerFileTest {
    private val rule = OneClassPerFile()

    @Test
    fun `single class with nested declarations is fine`() {
        val code = """
            sealed interface Packet {
                data class A(val x: Int) : Packet
                data object B : Packet
                companion object { const val X = 1 }
            }
            fun helper() = 1
            typealias Alias = Packet
            val top = 3
        """.trimIndent()
        assertEquals(0, rule.lint(code).size)
    }

    @Test
    fun `two top-level classes are reported once per extra class`() {
        val code = """
            class A
            enum class B { X }
            object C
        """.trimIndent()
        val findings = rule.lint(code)
        assertEquals(2, findings.size)
    }
}
