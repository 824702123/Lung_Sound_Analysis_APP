package com.lungsound.research.ml

import com.google.common.truth.Truth.assertThat
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TfliteInspectorTest {
    @Test
    fun demoModelsMatchAppContract() {
        val models = listOf(
            "src/main/assets/models/resnet18_demo.tflite",
            "src/main/assets/models/vit_t_demo.tflite",
        )
        for (path in models) {
            val file = File(path)
            assumeTrue("demo model not generated yet: $path", file.isFile)
            val signature = TfliteInspector.inspect(file)
            assertThat(signature.meetsContract()).isTrue()
            assertThat(signature.describe()).contains("1×224×224×3")
            assertThat(signature.describe()).contains("1×3")
        }
    }
}
