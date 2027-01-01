package com.ahcrazy.nexusai

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ahcrazy.nexusai.chat.LocalChat
import com.ahcrazy.nexusai.model.verifiedCatalog
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run explicitly only on a device with the selected verified model already downloaded. */
@RunWith(AndroidJUnit4::class)
class LocalModelSmokeTest {
    @Test fun generatesArabicResponseFromActualLocalWeights() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        val id = arguments.getString("modelId")
        assumeTrue("Supply -e modelId after download", id != null)
        val spec = verifiedCatalog.first { it.id == id }
        var output = ""
        withTimeout(240_000L) {
            LocalChat.generate(instrumentation.targetContext, spec, emptyList(),
                "أجب بالعربية بإجابة قصيرة: ما عاصمة مصر؟", false, {}, { output += it })
        }
        assertTrue("No response generated", output.isNotBlank())
        assertTrue("Arabic answer did not mention Cairo", output.contains("القاهرة"))
    }
}
