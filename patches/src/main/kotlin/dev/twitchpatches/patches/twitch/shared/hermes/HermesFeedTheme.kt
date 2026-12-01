package dev.twitchpatches.patches.twitch.shared.hermes

import java.security.MessageDigest

internal object HermesFeedTheme {
    fun apply(bundle: HermesBundle): HermesBundle {
        val function = bundle.functions.single { bundle.strings[it.name] == "DiscoveryFeedContent" && it.params == 2 }
        val code = bundle.instructions(function)
        val replacements = replacements(code, bundle.strings, bundle.opcodes)
        val bytes = bundle.bytes.copyOf()
        replacements.forEach { (index, replacement) ->
            replacement.copyInto(bytes, function.offset + code.take(index).sumOf(bundle.opcodes::size))
        }
        MessageDigest.getInstance("SHA-1").digest(bytes.copyOfRange(0, bytes.size - 20))
            .copyInto(bytes, bytes.size - 20)
        val updated = HermesBundle(bytes)
        require(updated.instructions(function).size == code.size + replacements.size) {
            "Feed theme: replacement validation failed."
        }
        return updated
    }

    /** Replaces every forced-dark pick with the parent theme. Twitch 32.3.0 makes five such picks. */
    internal fun replacements(code: List<HermesInstruction>, strings: List<String>, opcodes: HermesOpcodes):
        List<Pair<Int, ByteArray>> {
        fun HermesInstruction.reads(symbol: String) = name.startsWith("GetById") && strings[args.last()] == symbol
        val theme = code.withIndex().single { it.value.reads("useTheme") }
        val call = code.getOrNull(theme.index + 1)
        require(call?.name == "Call1" && call.args[1] == theme.value.args[0]) {
            "Feed theme: parent theme hook changed."
        }
        val reads = code.withIndex().filter { it.value.reads("darkTheme") }
        require(reads.isNotEmpty()) { "Feed theme: forced-dark selection changed." }
        return reads.map { dark -> replacement(code, dark, theme.index, call, reads.size == 1, opcodes) }
    }

    private fun replacement(code: List<HermesInstruction>, dark: IndexedValue<HermesInstruction>, themeIndex: Int,
        call: HermesInstruction, only: Boolean, opcodes: HermesOpcodes): Pair<Int, ByteArray> {
        val parent = code.getOrNull(dark.index - 4)
        val copiedParent = parent?.name == "Mov" && parent.args == listOf(dark.value.args[0], call.args[0])
        val retainedParent = only && dark.value.args[0] == call.args[0] && parent?.name == "StoreToEnvironment" &&
            code.subList(themeIndex + 2, dark.index).none { instruction ->
                instruction.args.firstOrNull() == call.args[0] && !instruction.name.startsWith("J") &&
                    !instruction.name.startsWith("Store") && !instruction.name.startsWith("Put")
            }
        require(dark.value.name == "GetById" && (copiedParent || retainedParent) &&
            code[dark.index - 3].name == "JmpFalse" && code[dark.index - 2].name == "GetByIndex" &&
            code[dark.index - 1].name == "Call2") { "Feed theme: forced-dark selection changed." }
        val destination = dark.value.args[0]
        // Equal-length moves preserve function, branch and exception offsets.
        val replacement = opcodes.move(destination, call.args[0]) + opcodes.move(destination, destination)
        require(replacement.size == opcodes.size(dark.value)) { "Feed theme: instruction width changed." }
        return dark.index to replacement
    }
}
