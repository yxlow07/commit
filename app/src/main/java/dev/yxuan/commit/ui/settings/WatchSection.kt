package dev.yxuan.commit.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import dev.yxuan.commit.appContainer
import dev.yxuan.commit.sync.SyncConfig
import dev.yxuan.commit.sync.WatchLink
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.SecondaryButton
import dev.yxuan.commit.ui.components.SectionHeading
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * Settings → Watch: links the Zepp OS watch app. The phone makes a code, you paste it into the watch
 * app's settings in the Zepp app. The server keeps only a hash of the code, so it is shown once, right
 * after it is made (the copied text also carries the project address and public key, so the watch needs nothing else); a new code replaces the old one, and unlinking stops the watch at once.
 */
@Composable
fun WatchSection() {
    val context = LocalContext.current
    val sync = context.appContainer.syncManager
    val scope = rememberCoroutineScope()
    val c = Commit.colors

    var link by remember { mutableStateOf<WatchLink?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { sync.watchLink().onSuccess { link = it } }

    fun make() {
        busy = true
        message = null
        copied = false
        scope.launch {
            sync.createWatchCode()
                // What the watch needs in one paste: where to connect, the public key, and the code itself.
                .onSuccess { code = "${SyncConfig.supabaseUrl}\n${SyncConfig.supabaseAnonKey}\n$it"; link = WatchLink(linked = true) }
                .onFailure { message = "Couldn't make a code: ${it.message ?: "no connection"}" }
            busy = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        SectionHeading("Watch")
        val linked = link?.linked == true
        if (!linked && code == null) {
            Text("Use Commit on your Amazfit watch: agenda, lists and workouts.", style = Commit.type.meta, color = c.textStrong)
            PrimaryButton("Link watch", enabled = !busy && link != null, modifier = Modifier.padding(top = Space.xs), onClick = ::make)
        } else {
            Column(Modifier.heightIn(min = Space.rowApp), verticalArrangement = Arrangement.Center) {
                Text("Watch linked", style = Commit.type.body, color = c.ink)
                Text(lastUsedLine(link), style = Commit.type.meta, color = c.muted)
            }
            code?.let { shown ->
                Text(
                    "Code ready. Copy it, then paste it into the Commit watch app's settings in the Zepp app. It is only shown now.",
                    style = Commit.type.meta,
                    color = c.muted,
                )
                SecondaryButton(if (copied) "Copied" else "Copy code", onClick = { copyCode(context, shown); copied = true })
            }
            SecondaryButton(if (code == null) "New code" else "Make another code", enabled = !busy, onClick = ::make)
            SecondaryButton("Unlink watch", enabled = !busy, onClick = {
                busy = true
                message = null
                scope.launch {
                    sync.revokeWatchCode()
                        .onSuccess { link = WatchLink(linked = false); code = null }
                        .onFailure { message = "Couldn't unlink: ${it.message ?: "no connection"}" }
                    busy = false
                }
            })
        }
        message?.let { Text(it, style = Commit.type.meta, color = c.danger) }
    }
}

private fun lastUsedLine(link: WatchLink?): String {
    val at = link?.lastUsedAt ?: return "Waiting for the watch to connect"
    val now = System.currentTimeMillis()
    val ago = if (now - at < DateUtils.MINUTE_IN_MILLIS) "just now"
    else DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString()
    return "Last used $ago"
}

/** Copies the code and marks it sensitive, so Android 13+ keeps it out of the clipboard preview. */
private fun copyCode(context: Context, code: String) {
    val clip = ClipData.newPlainText("Watch code", code)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}
