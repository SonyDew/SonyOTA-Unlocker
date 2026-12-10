package de.sonydev.otaunlocker

// Adapted from MiCarrierCheck CarrierInfoScreen.kt, Copyright (c) 2026 Double-A-92 (MIT).
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CarrierLogoBadge(detection: Detection?, primaryColor: Color) {
    val status = detection?.status ?: LockStatus.Unknown
    val badgeCarrier = when (status) {
        LockStatus.Locked -> detection?.operator
        LockStatus.Unlocked -> XIAOMI_DEFAULT
        LockStatus.Unknown -> null
    }
    val context = LocalContext.current
    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(SvgDecoder.Factory()) }
            .build()
    }
    Box(
        modifier = Modifier.size(160.dp).clip(CircleShape).background(Color.White)
            .border(4.dp, primaryColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(status to badgeCarrier, label = "carrier badge") { (current, operator) ->
            val logo = operator?.logoAssetPath
            if (logo != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data("file:///android_asset/$logo").crossfade(true).build(),
                    imageLoader = imageLoader,
                    contentDescription = operator.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(110.dp).padding(8.dp)
                )
            } else if (current == LockStatus.Locked && operator != null) {
                Text(operator.displayName.first().uppercase(), color = primaryColor, fontSize = 72.sp,
                    fontWeight = FontWeight.Black, fontFamily = FontFamily.SansSerif)
            } else {
                Icon(when (current) {
                    LockStatus.Unknown -> Icons.Rounded.QuestionMark
                    LockStatus.Locked -> Icons.Rounded.Lock
                    LockStatus.Unlocked -> Icons.Rounded.LockOpen
                }, contentDescription = null, tint = primaryColor, modifier = Modifier.size(72.dp))
            }
        }
    }
}

@Composable
internal fun PropertiesPanel(
    expanded: Boolean, panelLimit: Dp, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit
) {
    val arrowAngle by animateFloatAsState(if (expanded) 180f else 0f, label = "properties arrow")
    val shape = RoundedCornerShape(24.dp)
    Card(Modifier.fillMaxWidth(), shape = shape,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onToggle).padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.system_properties), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Icon(Icons.Rounded.KeyboardArrowDown, null, Modifier.rotate(arrowAngle), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(expanded, enter = expandVertically(), exit = shrinkVertically()) {
                Column(Modifier.heightIn(max = (panelLimit - 60.dp).coerceAtLeast(72.dp))
                    .verticalScroll(rememberScrollState()).padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
            }
        }
    }
}

@Composable
internal fun PropertyRow(key: String, value: String?) {
    Column(Modifier.fillMaxWidth()) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold)
        val displayed = when {
            value == null -> stringResource(R.string.unknown)
            value.isEmpty() -> stringResource(R.string.empty_value)
            else -> value
        }
        Text(displayed, style = MaterialTheme.typography.bodyLarge,
            color = if (value.isNullOrEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            fontFamily = FontFamily.Monospace, modifier = Modifier.padding(top = 2.dp))
    }
}


