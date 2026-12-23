package com.example.medcare.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Kết quả một thao tác, hiển thị ngay tại chỗ bấm. */
data class ActionNotice(val message: String, val isError: Boolean = false)

/** Thu nhỏ nhẹ khi nhấn để người dùng biết nút đã nhận thao tác. */
fun Modifier.pressScale(interactionSource: InteractionSource, pressedScale: Float = 0.97f): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "pressScale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Tự làm mới khi màn hình đang hiển thị; dừng hẳn khi ứng dụng xuống nền để đỡ tốn pin. */
@Composable
fun AutoRefreshEffect(key: Any?, intervalMillis: Long = 5_000, enabled: Boolean = true, onTick: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentOnTick by rememberUpdatedState(onTick)
    LaunchedEffect(lifecycle, key, enabled) {
        if (!enabled) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(intervalMillis)
                currentOnTick()
            }
        }
    }
}

@Composable
fun MedCareNotice(notice: ActionNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    // Giữ nội dung cũ trong lúc thu lại để chữ không biến mất trước khung.
    var lastNotice by remember { mutableStateOf(notice) }
    if (notice != null) lastNotice = notice
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        val shown = lastNotice ?: return@AnimatedVisibility
        val content = if (shown.isError) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.medCareColors.onSuccessContainer
        }
        Surface(
            color = if (shown.isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.medCareColors.successContainer,
            contentColor = content,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Row(
                modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (shown.isError) Icons.Default.Error else Icons.Default.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Text(shown.message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Đóng thông báo", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/** Chuyển tab: mờ dần và trượt nhẹ. */
@Composable
fun <T> MedCareTabTransition(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    AnimatedContent(
        targetState = target,
        transitionSpec = {
            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120))
        },
        modifier = modifier.fillMaxSize(),
        label = "tabTransition"
    ) { content(it) }
}
