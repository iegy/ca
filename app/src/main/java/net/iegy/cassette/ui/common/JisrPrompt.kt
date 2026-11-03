package net.iegy.cassette.ui.common

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import net.iegy.cassette.R
import net.iegy.cassette.core.Share

/** Shown when the user picks "Share with Jisr" but Jisr isn't installed. */
@Composable
fun JisrPrompt(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🌉 " + stringResource(R.string.jisr_missing_t)) },
        text = { Text(stringResource(R.string.jisr_missing_b)) },
        confirmButton = { TextButton(onClick = { Share.openJisrPage(ctx); onDismiss() }) { Text(stringResource(R.string.jisr_get)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
