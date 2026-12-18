package com.estudiosgym.app.data.technique

import androidx.test.platform.app.InstrumentationRegistry
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import org.junit.Test

class PoseModelTest {
    @Test
    fun poseLandmarkerLoadsTheHeavyModel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val options = PoseLandmarker.PoseLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(POSE_MODEL_ASSET).build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumPoses(2)
            .build()
        // Si el modelo o las bibliotecas nativas no cargan, lanza una excepción.
        PoseLandmarker.createFromOptions(context, options).close()
    }
}
