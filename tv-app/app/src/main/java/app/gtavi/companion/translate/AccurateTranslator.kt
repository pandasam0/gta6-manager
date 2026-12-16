package app.gtavi.companion.translate

import android.content.Context
import java.io.File

/**
 * Optional higher-accuracy path (opus-mt-en-ar int8). NOT implemented in this build: no model is shipped and no runtime is linked yet.
 * The pipeline already prefers ML Kit and only upgrades a line if this returns within the latency budget.
 */
interface AccurateTranslator {
    /** Must return null if it cannot answer within [budgetMs]. */
    suspend fun translate(protectedText: String, budgetMs: Long): String?

    companion object {
        fun create(ctx: Context): AccurateTranslator? {
            val model = File(ctx.filesDir, "opus-mt-en-ar-int8")
            return if (model.exists()) null /* runtime not integrated yet */ else null
        }
    }
}
