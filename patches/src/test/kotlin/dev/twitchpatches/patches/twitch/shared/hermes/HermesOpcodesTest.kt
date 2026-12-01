package dev.twitchpatches.patches.twitch.shared.hermes

import org.junit.Assert.*
import org.junit.Test

class HermesOpcodesTest {
    private fun schema(version: Int) = requireNotNull(javaClass.getResourceAsStream("/hermes/hbc$version.csv"))
        .bufferedReader().useLines { lines -> lines.filter { !it.startsWith('#') }.map { it.substringBefore(',') }.toList() }

    @Test fun decodesEachVersionWithItsOwnOpcodeNumbers() {
        val v98 = schema(98)
        val v99 = schema(99)
        // Hermes 99 adds NewTypedObjectWithBuffer and ToUint32 and removes CacheNewObject.
        assertEquals(v98 - "CacheNewObject", v99 - setOf("NewTypedObjectWithBuffer", "ToUint32"))
        val opcode = v99.indexOf("ToUint32")
        assertEquals(listOf(HermesInstruction("ToUint32", listOf(3, 4))),
            HermesOpcodes.of(99).decode(byteArrayOf(opcode.toByte(), 3, 4), 0, 3))
        assertNotEquals("ToUint32", v98.getOrNull(opcode))
        assertEquals(HermesOpcodes.of(98).move(1, 2).size, HermesOpcodes.of(99).move(1, 2).size)
    }

    @Test fun rejectsUninspectedVersions() {
        assertThrows(IllegalArgumentException::class.java) { HermesOpcodes.of(100) }
    }
}
