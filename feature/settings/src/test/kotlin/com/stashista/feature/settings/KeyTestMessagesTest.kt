package com.stashista.feature.settings

import androidx.test.core.app.ApplicationProvider
import com.stashista.core.model.AiStop
import com.stashista.core.model.KeyTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What the user reads after pressing Test (PARITY J15). Every result has its own clear sentence. */
@RunWith(RobolectricTestRunner::class)
class KeyTestMessagesTest {
    private val r = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private fun msg(result: KeyTest) = keyTestMessage(r, result, time = { "TIME:$it" })

    @Test fun aWorkingKeyNamesTheModelThatReplied() =
        assertEquals("Connected. Model llama-3 replied: OK", msg(KeyTest.Works("llama-3", "OK")))

    @Test fun aRejectedKeyIsToldApartFromOtherProblems() {
        assertEquals("The key was not accepted. Check that the whole key was pasted and that the company is right.", msg(KeyTest.Failed(null)))
    }

    @Test fun eachStopHasItsOwnSentence() {
        assertEquals("Enter or save an API key first.", msg(KeyTest.Failed(AiStop.NoKey)))
        assertEquals("The test could not run. Try again.", msg(KeyTest.Failed(AiStop.SwitchedOff))) // a key test ignores the AI switch
        assertEquals("The daily limit is reached. Try again tomorrow.", msg(KeyTest.Failed(AiStop.DailyLimit)))
        assertEquals("No internet connection.", msg(KeyTest.Failed(AiStop.Offline)))
        assertEquals("The provider had a problem. Try again later.", msg(KeyTest.Failed(AiStop.ProviderProblem)))
        assertEquals("The provider asked to wait. Try again after TIME:42.", msg(KeyTest.Failed(AiStop.Resting(42))))
    }

    @Test fun noMessageIsEmptyOrRepeated() {
        val all = listOf(
            KeyTest.Works("m", ""), KeyTest.Failed(null), KeyTest.Failed(AiStop.NoKey), KeyTest.Failed(AiStop.SwitchedOff),
            KeyTest.Failed(AiStop.DailyLimit), KeyTest.Failed(AiStop.Offline), KeyTest.Failed(AiStop.ProviderProblem), KeyTest.Failed(AiStop.Resting(1)),
        ).map(::msg)
        assertTrue(all.all { it.isNotBlank() })
        assertEquals(all.size, all.toSet().size)
    }

    @Test fun theReplyIsPlainTextCutTo40AndNeverLooksLikeAKey() {
        assertEquals("Connected. Model m replied: OK", msg(KeyTest.Works("m", "OK")))
        assertEquals("Connected. Model m replied: ${"x".repeat(40)}", msg(KeyTest.Works("m", "x".repeat(100))))
        assertEquals("Connected. Model m replied: a b", msg(KeyTest.Works("m", "a\n\n  b")))
        assertFalse(msg(KeyTest.Works("m", "my key gsk_SECRET123")).contains("gsk_SECRET"))
    }

    @Test fun theModelCountIsAddedWhenKnown() {
        assertEquals("Connected. Model m replied: OK \u00b7 Model x is not available to your key, using m", keyTestMessage(r, KeyTest.Works("m", "OK", "x"), { "" }))
        assertEquals("Connected. Model m replied: OK \u00b7 3 models available", keyTestMessage(r, KeyTest.Works("m", "OK"), { "" }, 3))
        assertEquals("Connected. Model m replied: OK \u00b7 1 model available", keyTestMessage(r, KeyTest.Works("m", "OK"), { "" }, 1))
    }

    @Test fun statusTextsNameEveryState() {
        assertEquals("Working", keyStatusText(r, KeyStatus.Working))
        assertTrue(keyStatusText(r, KeyStatus.Resting(7)).startsWith("Resting until "))
        assertEquals(5, setOf(KeyStatus.Working, KeyStatus.NotWorking, KeyStatus.Unreadable, KeyStatus.Off, KeyStatus.Resting(1)).map { keyStatusText(r, it) }.toSet().size)
    }
}
