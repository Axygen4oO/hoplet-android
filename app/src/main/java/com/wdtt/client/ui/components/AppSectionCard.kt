package com.wdtt.client.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.wdtt.client.HopletTheme
import androidx.compose.ui.unit.Dp

object AppCardDefaults {
    @Composable
    fun containerColor(): Color {
        return HopletTheme.colors.card.copy(alpha = 0.72f)
    }
}

@Composable
internal fun appSectionCardBorderColor(): Color {
    return HopletTheme.colors.border
}

@Composable
fun AppSectionCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(16.dp),
    border: BorderStroke? = null,
    color: Color? = null,
    shadowElevation: Dp? = null,
    tonalElevation: Dp? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    HopletGlassSurface(
        shape = MaterialTheme.shapes.large,
        tint = color ?: AppCardDefaults.containerColor(),
        border = border,
        shadowElevation = shadowElevation ?: 2.dp,
        tonalElevation = tonalElevation ?: 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}
