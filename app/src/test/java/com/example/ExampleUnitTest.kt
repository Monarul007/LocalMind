package com.example

import com.example.ai.ModelCatalog
import com.example.data.model.FewShotExample
import com.example.data.model.RetrievedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun gemma4E2B_is_default_multimodal_model() {
        val model = ModelCatalog.findById("gemma-4-e2b")
        assertEquals("gemma-4-E2B-it.litertlm", model?.fileName)
        assertTrue(model?.supportsVision == true)
        assertTrue(model?.supportsTools == true)
    }

    @Test
    fun retrievedSource_and_fewShot_models_construct_cleanly() {
        val source = RetrievedSource(
            docName = "notes.md",
            chunkIndex = 0,
            snippet = "LiteRT-LM runs offline on-device.",
            score = 1.8
        )
        val example = FewShotExample("What runtime?", "LiteRT-LM on-device.")
        assertEquals("notes.md", source.docName)
        assertEquals("What runtime?", example.userPrompt)
    }
}
