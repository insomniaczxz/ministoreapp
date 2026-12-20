package com.example.ministoreapp.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Returns a trailing clear ("X") button when [value] is non-empty, or `null` when empty.
 */
fun clearTrailingIcon(
    value: String,
    onClear: () -> Unit
): (@Composable () -> Unit)? = if (value.isNotEmpty()) {
    {
        IconButton(onClick = onClear) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear",
                modifier = Modifier.size(18.dp)
            )
        }
    }
} else {
    null
}

/**
 * Combines a clear ("X") button (shown when [value] is non-empty) with an existing [trailingIcon].
 */
fun clearWithTrailingIcon(
    value: String,
    onClear: () -> Unit,
    trailingIcon: @Composable () -> Unit
): @Composable () -> Unit = {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (value.isNotEmpty()) {
            IconButton(onClick = onClear) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Clear",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        trailingIcon()
    }
}
