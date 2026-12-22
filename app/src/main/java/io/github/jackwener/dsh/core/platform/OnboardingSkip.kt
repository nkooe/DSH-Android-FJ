package io.github.jackwener.dsh.core.platform

import android.content.Context
import androidx.core.content.edit

/**
 * First-run onboarding: the user tapped 跳过登录, so a later cold start no longer pushes the
 * credential choice and goes straight to the conversation (the key / account can still be added
 * later in 设置 → 模型服务).
 */
object OnboardingSkip {
    private const val PREFS = "onboarding"
    private const val KEY_SKIPPED = "skipped"

    fun skipped(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SKIPPED, false)

    fun markSkipped(context: Context) {
        // apply: read on the next launch, nothing waits for it in this process.
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putBoolean(KEY_SKIPPED, true) }
    }
}
