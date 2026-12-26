package uz.smartalarm.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.imageembedder.ImageEmbedder

// Ikki rasmda bir xil narsa borligini oflayn solishtiradi
object PhotoMatcher {
    const val THRESHOLD = 0.55

    fun similarity(context: Context, referencePath: String, photo: Bitmap): Double {
        val reference = requireNotNull(BitmapFactory.decodeFile(referencePath))
        val options = ImageEmbedder.ImageEmbedderOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("embedder.tflite").build())
            .setL2Normalize(true)
            .build()
        ImageEmbedder.createFromOptions(context, options).use { embedder ->
            fun embed(b: Bitmap) = embedder
                .embed(BitmapImageBuilder(b.copy(Bitmap.Config.ARGB_8888, false)).build())
                .embeddingResult().embeddings()[0]
            return ImageEmbedder.cosineSimilarity(embed(reference), embed(photo))
        }
    }
}
