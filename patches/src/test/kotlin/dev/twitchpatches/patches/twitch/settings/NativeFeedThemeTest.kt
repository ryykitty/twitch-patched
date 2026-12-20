package dev.twitchpatches.patches.twitch.settings

import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeFeedThemeTest {
    @Test fun derivesTheRestorationActivityFromTheNativeFragment() {
        for (activity in listOf("Landroidx/fragment/app/n;", "Landroidx/fragment/app/r;")) {
            val stop = ImmutableMethod("Lsynthetic/Fragment;", "onStop", emptyList(), "V", AccessFlags.PUBLIC.value,
                null, null, MutableMethodImplementation(2)).toMutable().apply {
                addInstructionsWithLabels(0, """
                    invoke-virtual {p0}, Lsynthetic/Fragment;->requireActivity()$activity
                    move-result-object v0
                    invoke-virtual {p0, v0}, Lsynthetic/ThemeHelper;->restore($activity)V
                    return-void
                """)
            }
            assertEquals(listOf(activity), nativeFeedRestoration(stop).parameterTypes.map { it.toString() })
        }
    }

    private fun provider(owner: String, override: Boolean = true) = ImmutableMethod("Lsynthetic/Provider;", "get",
        emptyList(), "Ljava/lang/Object;", AccessFlags.PUBLIC.value, null, null,
        MutableMethodImplementation(4)).toMutable().apply {
        addInstructionsWithLabels(0, """
            iget-object v0, p0, $owner->activity:Ljavax/inject/Provider;
            invoke-interface {v0}, Ljavax/inject/Provider;->get()Ljava/lang/Object;
            move-result-object v0
            check-cast v0, Landroidx/fragment/app/n;
            sget-object v1, Lsynthetic/Theme;->DARK:Lsynthetic/Theme;
            ${if (override) "invoke-virtual {v0, v2}, Landroid/view/ContextThemeWrapper;->applyOverrideConfiguration(Landroid/content/res/Configuration;)V" else "nop"}
            return-object v0
        """)
    }

    @Test fun resolvesTheFeedContextOverride() {
        assertEquals(listOf(4), feedContextThemeIndices(provider("Lsynthetic/FeedFactory;"), "Lsynthetic/FeedFactory;"))
    }

    @Test fun excludesUnrelatedVideoAndStoryContexts() {
        assertTrue(feedContextThemeIndices(provider("Lsynthetic/StoryFactory;"), "Lsynthetic/FeedFactory;").isEmpty())
    }

    @Test fun requiresTheContextConfigurationContract() {
        assertTrue(feedContextThemeIndices(provider("Lsynthetic/FeedFactory;", false), "Lsynthetic/FeedFactory;").isEmpty())
    }

    private val activity = "Ltv/twitch/android/feature/viewer/landing/ViewerLandingActivity;"

    private fun restore(
        tail: String,
        load: String = "iget-object p0, p0, Lsynthetic/ThemeHelper;->activity:Lsynthetic/Host;",
        guard: String = "if-eqz p0, :done",
    ) = ImmutableMethod("Lsynthetic/ThemeHelper;", "restore",
        listOf(ImmutableMethodParameter("Landroidx/fragment/app/s;", null, null)), "V", AccessFlags.PUBLIC.value,
        null, null, MutableMethodImplementation(4)).toMutable().apply {
        addInstructionsWithLabels(0, """
            :start
            invoke-static {p1}, Lsynthetic/Chrome;->reset(Landroid/app/Activity;)V
            $load
            $guard
            check-cast p0, $activity
            $tail
            :done
            return-void
        """)
    }

    private fun accepts(method: Method) =
        preferredThemeHolder(method, activity)?.toString() == "Lsynthetic/ThemeHelper;->activity:Lsynthetic/Host;"

    // 32.4.0: Q(false, false) followed by the inline SYSTEM_DEFAULT reset.
    private fun flagged(
        first: String = "const/4 p1, 0x0",
        beforeCall: String = "",
        theme: String = "sget-object v0, Lsynthetic/Theme;->SYSTEM_DEFAULT:Lsynthetic/Theme;",
        construct: String = "invoke-direct {p1, v0}, Lsynthetic/ThemeState;-><init>(Lsynthetic/Theme;)V",
        apply: String = "invoke-virtual {p0, p1}, Lsynthetic/Vm;->S1(Lsynthetic/State;)V",
    ) = restore("""
        $first
        $beforeCall
        invoke-virtual {p0, p1, p1}, $activity->Q(ZZ)V
        invoke-virtual {p0}, $activity->A()Lsynthetic/Vm;
        move-result-object p0
        new-instance p1, Lsynthetic/ThemeState;
        $theme
        $construct
        $apply
    """)

    @Test fun acceptsTheLegacyAndFlaggedPreferredThemeRestoration() {
        assertTrue(accepts(restore("invoke-virtual {p0}, $activity->M()V")))
        assertTrue(accepts(flagged()))
    }

    @Test fun rejectsOtherActivityCalls() {
        assertFalse(accepts(restore("invoke-virtual {p0}, $activity->A()Lsynthetic/Vm;")))
        assertFalse(accepts(restore("""
            const/4 p1, 0x0
            invoke-virtual {p0, p1}, $activity->v(Z)V
        """)))
        assertFalse(accepts(restore("""
            invoke-virtual {p0}, $activity->M()V
            invoke-virtual {p0}, $activity->N()V
        """)))
        assertFalse(accepts(restore("""
            invoke-virtual {p0}, $activity->M()V
            const/4 p1, 0x0
        """)))
    }

    @Test fun requiresClearedFlags() {
        assertFalse(accepts(flagged(first = "const/4 p1, 0x1")))
        assertFalse(accepts(flagged(first = "nop")))
        assertFalse(accepts(flagged(beforeCall = "move p1, v1")))
    }

    @Test fun requiresTheSystemDefaultThemeReset() {
        assertFalse(accepts(flagged(theme = "sget-object v0, Lsynthetic/Theme;->DARK:Lsynthetic/Theme;")))
        assertFalse(accepts(flagged(theme = """
            sget-object v1, Lsynthetic/Theme;->DARK:Lsynthetic/Theme;
            sget-object v0, Lsynthetic/Theme;->SYSTEM_DEFAULT:Lsynthetic/Theme;
        """, construct = "invoke-direct {p1, v1}, Lsynthetic/ThemeState;-><init>(Lsynthetic/Theme;)V")))
        assertFalse(accepts(flagged(
            construct = "invoke-direct {p1, v1}, Lsynthetic/ThemeState;-><init>(Lsynthetic/Theme;)V")))
        assertFalse(accepts(flagged(apply = "invoke-virtual {p0, v1}, Lsynthetic/Vm;->S1(Lsynthetic/State;)V")))
        assertFalse(accepts(flagged(apply = "invoke-virtual {v1, p1}, Lsynthetic/Vm;->S1(Lsynthetic/State;)V")))
        assertFalse(accepts(flagged(apply = "invoke-virtual {p0, p1}, Lsynthetic/Other;->S1(Lsynthetic/State;)V")))
    }

    @Test fun requiresTheGuardedActivityHolder() {
        val legacy = "invoke-virtual {p0}, $activity->M()V"
        assertFalse(accepts(restore(legacy, load = "iget-object p0, p0, Lsynthetic/Other;->activity:Lsynthetic/Host;")))
        assertFalse(accepts(restore(legacy, load = "iget-object v0, p0, Lsynthetic/ThemeHelper;->activity:Lsynthetic/Host;")))
        assertFalse(accepts(restore(legacy, load = "iget-object p0, p1, Lsynthetic/ThemeHelper;->activity:Lsynthetic/Host;")))
        assertFalse(accepts(restore(legacy, load = "move-object p0, p1")))
        assertFalse(accepts(restore(legacy, guard = "if-eqz v0, :done")))
        assertFalse(accepts(restore(legacy, guard = "if-nez p0, :done")))
        assertFalse(accepts(restore(legacy, guard = "if-eqz p0, :start")))
    }

    private fun bridge(name: String, parameters: List<String>, body: String) = ImmutableMethod(
        "Ltv/twitch/android/feature/discovery/feed/rn/bridge/TwitchRNHostNavigationModule;", name,
        parameters.map { ImmutableMethodParameter(it, null, null) }, "V", AccessFlags.PUBLIC.value or AccessFlags.FINAL.value,
        null, null, MutableMethodImplementation(parameters.size + 2)).toMutable().apply {
        addInstructionsWithLabels(0, body)
    }

    private val postsToUiThread = """
        new-instance v0, Ljava/lang/Object;
        check-cast p0, Landroidx/fragment/app/s;
        check-cast v0, Ljava/lang/Runnable;
        invoke-virtual {p0, v0}, Landroid/app/Activity;->runOnUiThread(Ljava/lang/Runnable;)V
        return-void
    """

    @Test fun resolvesTheFeedChromeBridge() {
        assertTrue(isFeedChromeBridge(bridge("setFeedChromeDark", listOf("Z"), postsToUiThread)))
        assertTrue(isFeedChromeBridge(bridge("setFeedChromeTheme", listOf("Z", "Z"), postsToUiThread)))
    }

    @Test fun skipsTheDelegatingFeedChromeBridge() {
        val module = "Ltv/twitch/android/feature/discovery/feed/rn/bridge/TwitchRNHostNavigationModule;"
        assertFalse(isFeedChromeBridge(bridge("setFeedChromeDark", listOf("Z"), """
            invoke-virtual {p0, p1, p1}, $module->setFeedChromeTheme(ZZ)V
            return-void
        """)))
        assertFalse(isFeedChromeBridge(bridge("setFeedChromeTheme", listOf("Z"), postsToUiThread)))
    }

    @Test fun clearsEveryFeedChromeFlagBeforePosting() {
        for (parameters in listOf(listOf("Z"), listOf("Z", "Z"))) {
            val method = bridge("setFeedChromeTheme", parameters, postsToUiThread).apply { clearFeedChromeFlags() }
            val implementation = method.implementation ?: error("bridge has no code")
            val registers = implementation.registerCount
            val cleared = implementation.instructions.take(parameters.size).map {
                assertEquals(Opcode.CONST_4, it.opcode)
                assertEquals(0, (it as NarrowLiteralInstruction).narrowLiteral)
                (it as OneRegisterInstruction).registerA
            }
            assertEquals(parameters.indices.map { registers - parameters.size + it }.toSet(), cleared.toSet())
        }
    }
}
