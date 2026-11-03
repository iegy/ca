package net.iegy.cassette.cast

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import net.iegy.cassette.R
import net.iegy.cassette.ui.common.P

/** Chromecast button: finds TVs on the network and picks one. */
@Composable
fun CastButton(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val devices by CastHelper.devices.collectAsState()
    val active by CastHelper.active.collectAsState()
    Box(modifier) {
        IconButton(onClick = { open = true; CastHelper.discover() }) {
            Icon(if (active != null) Icons.Default.CastConnected else Icons.Default.Cast, null, tint = if (active != null) P.accent else P.muted)
        }
        DropdownMenu(open, { open = false }) {
            if (devices.isEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.cast_searching)) }, onClick = {})
            devices.forEach { d ->
                DropdownMenuItem(text = { Text((if (d == active) "● " else "") + d.name) }, onClick = { open = false; CastHelper.select(d) })
            }
            if (active != null) DropdownMenuItem(text = { Text(stringResource(R.string.cast_stop)) }, onClick = { open = false; CastHelper.disconnect() })
        }
    }
}
