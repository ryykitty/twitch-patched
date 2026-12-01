package dev.twitchpatches.patches.twitch.shared.hermes

import org.junit.Assert.*
import org.junit.Test

class HermesFeedThemeTest {
    private val strings = listOf("useTheme", "darkTheme")
    private fun code(parent: Int = 47) = listOf(
        HermesInstruction("GetByIdShort", listOf(12, 12, 0, 0)),
        HermesInstruction("Call1", listOf(47, 12, 5)),
        HermesInstruction("Mov", listOf(17, parent)),
        HermesInstruction("JmpFalse", listOf(18, 57)),
        HermesInstruction("GetByIndex", listOf(27, 13, 37)),
        HermesInstruction("Call2", listOf(27, 18, 5, 27)),
        HermesInstruction("GetById", listOf(17, 27, 111, 1))
    )

    @Test fun retainsInstructionWidthAndUsesDerivedParentThemeRegister() {
        val (index, bytes) = HermesFeedTheme.replacements(code(), strings, HermesOpcodes.of(98)).single()
        assertEquals(6, index)
        assertEquals(HermesOpcodes.of(98).size(code()[index]), bytes.size)
        assertEquals(listOf(HermesInstruction("Mov", listOf(17, 47)),
            HermesInstruction("Mov", listOf(17, 17))), HermesOpcodes.of(98).decode(bytes, 0, bytes.size))
    }

    @Test fun replacesEachForcedDarkPickOfTheSplitMemoCache() {
        val pick = code().drop(2)
        val replacements = HermesFeedTheme.replacements(code() + pick, strings, HermesOpcodes.of(98))
        assertEquals(listOf(6, 11), replacements.map { it.first })
        replacements.forEach { (_, bytes) ->
            assertEquals(listOf(HermesInstruction("Mov", listOf(17, 47)), HermesInstruction("Mov", listOf(17, 17))),
                HermesOpcodes.of(98).decode(bytes, 0, bytes.size))
        }
    }

    @Test fun rejectsUnrelatedSourceRegister() {
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(code(45), strings, HermesOpcodes.of(98)) }
    }

    @Test fun rejectsAmbiguousDarkThemeReads() {
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(code() + code().last(), strings, HermesOpcodes.of(98)) }
    }

    @Test fun rejectsChangedThemeHookFlow() {
        val changed = code().toMutableList()
        changed[1] = HermesInstruction("Call1", listOf(47, 11, 5))
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(changed, strings, HermesOpcodes.of(98)) }
    }

    @Test fun supportsTheParentRegisterRetainedByTheNewCompiler() {
        val changed = code().toMutableList()
        changed[2] = HermesInstruction("StoreToEnvironment", listOf(9, 3, 57))
        changed[6] = HermesInstruction("GetById", listOf(47, 27, 111, 1))
        val (index, bytes) = HermesFeedTheme.replacements(changed, strings, HermesOpcodes.of(98)).single()
        assertEquals(6, index)
        assertEquals(listOf(HermesInstruction("Mov", listOf(47, 47)),
            HermesInstruction("Mov", listOf(47, 47))), HermesOpcodes.of(98).decode(bytes, 0, bytes.size))
        changed.add(2, HermesInstruction("LoadConstNull", listOf(47)))
        assertThrows(IllegalArgumentException::class.java) { HermesFeedTheme.replacements(changed, strings, HermesOpcodes.of(98)) }
    }
}
