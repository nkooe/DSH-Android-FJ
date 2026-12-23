package io.github.jackwener.dsh.feature.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.EntryPointAccessors
import io.github.jackwener.dsh.R
import io.github.jackwener.dsh.core.designsystem.BtnSize
import io.github.jackwener.dsh.core.designsystem.DButton
import io.github.jackwener.dsh.core.designsystem.DotKind
import io.github.jackwener.dsh.core.designsystem.Dsh
import io.github.jackwener.dsh.core.designsystem.DshType
import io.github.jackwener.dsh.core.designsystem.SettingsCard
import io.github.jackwener.dsh.core.designsystem.StateDot
import io.github.jackwener.dsh.core.designsystem.Tag
import io.github.jackwener.dsh.core.designsystem.Tone
import io.github.jackwener.dsh.core.platform.RootEntryPoint
import io.github.jackwener.dsh.core.platform.RootShell
import io.github.jackwener.dsh.core.platform.RootState
import kotlinx.coroutines.launch

fun rootShellOf(context: Context): RootShell =
    EntryPointAccessors.fromApplication(context.applicationContext, RootEntryPoint::class.java).rootShell()

/**
 * Root (面具授权) on 设置 → 手机权限, under the Shizuku / 直接 ADB cards: tap 授权 root, Magisk (面具)
 * shows its superuser prompt, and once granted DSH runs its shell commands as uid 0 (system partition,
 * packet capture, /etc/hosts, setenforce… — what uid 2000 cannot). No root? Nothing else changes.
 */
@Composable
fun RootCard(modifier: Modifier = Modifier) {
    val c = Dsh.colors
    val context = LocalContext.current
    val root = remember { rootShellOf(context) }
    val st by root.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    SettingsCard(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StateDot(when (st) {
                    RootState.Ready -> DotKind.Done
                    RootState.Denied, RootState.Unavailable -> DotKind.Warn
                    else -> DotKind.Idle
                })
                Text(stringResource(R.string.root_card_title), Modifier.weight(1f), style = DshType.xs13m, color = c.labelTertiary)
                Tag(
                    stringResource(when (st) {
                        RootState.Ready -> R.string.root_state_ready
                        RootState.Denied -> R.string.root_state_denied
                        RootState.Unavailable -> R.string.root_state_unavailable
                        else -> R.string.root_state_unchecked
                    }),
                    when (st) {
                        RootState.Ready -> Tone.Success
                        RootState.Denied, RootState.Unavailable -> Tone.Warn
                        else -> Tone.Neutral
                    },
                )
            }
            Text(stringResource(R.string.root_body), style = DshType.xs13, color = c.labelSecondary)
            if (st == RootState.Denied) {
                Text(stringResource(R.string.root_hint_denied), style = DshType.xxs12, color = c.labelTertiary)
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            DButton(
                stringResource(if (st == RootState.Ready) R.string.root_btn_recheck else R.string.root_btn_authorize),
                { scope.launch { root.authorize() } },
                size = BtnSize.Sm,
            )
        }
    }
}
