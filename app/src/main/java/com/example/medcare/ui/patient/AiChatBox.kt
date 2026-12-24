package com.example.medcare.ui.patient

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AiChatRole
import com.example.medcare.data.AiChatTurn
import com.example.medcare.data.ApiException
import com.example.medcare.data.HealthGuide
import com.example.medcare.data.MedCareRepository
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class ChatMessage(
    val id: Int,
    val text: String,
    val isUser: Boolean,
    val timestamp: String = "",
    val isError: Boolean = false
)

private val sampleMessages = listOf(
    ChatMessage(
        0,
        "Xin chào! Bạn đang khó chịu ở đâu, từ khi nào? Tôi sẽ hỏi thêm rồi gợi ý nguyên nhân có thể và cách xử lý ban đầu. Tin nhắn được gửi tới nhà cung cấp AI của MedCare; vui lòng không nhập thông tin định danh.",
        false
    )
)

private const val LOCAL_GREETING =
    "Xin chào! Bạn đang khó chịu ở đâu, từ khi nào? Mình sẽ hỏi thêm rồi gợi ý nguyên nhân có thể và cách xử lý ban đầu. Đang dùng dữ liệu mẫu nên mình trả lời theo hướng dẫn có sẵn trong ứng dụng."

private val quickReplies = listOf(
    "Tôi bị ho mấy ngày nay",
    "Tôi nên chuẩn bị gì trước khi khám?",
    "Khi nào cần đi khám?"
)

internal fun isAiBubbleInDismissTarget(
    bubbleCenter: Offset,
    targetCenter: Offset,
    targetRadius: Float
): Boolean = (bubbleCenter - targetCenter).getDistance() <= targetRadius

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiChatBox(
    modifier: Modifier = Modifier,
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    externalOpenSignal: Int = 0,
    repository: MedCareRepository? = null,
    isBubbleVisible: Boolean = true,
    onDismissBubble: () -> Unit = {},
    onFindFacility: (String) -> Unit = {},
    onBook: () -> Unit = {}
) {
    var isExpanded by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("") }
    val usesServer = repository?.isRemoteApiEnabled == true
    val showOffline = !isOnline && usesServer
    val messages = remember(usesServer) {
        mutableStateListOf(if (usesServer) sampleMessages[0] else sampleMessages[0].copy(text = LOCAL_GREETING))
    }
    var nextId by remember { mutableIntStateOf(sampleMessages.size) }
    var isSending by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var overlaySize by remember { mutableStateOf(IntSize.Zero) }
    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
    var isDragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val marginPx = with(density) { 16.dp.toPx() }
    val targetSizePx = with(density) { 56.dp.toPx() }
    val targetRadiusPx = with(density) { 40.dp.toPx() }
    val targetCenter = Offset(
        overlaySize.width / 2f,
        overlaySize.height - marginPx - targetSizePx / 2f
    )
    val bubbleCenter = Offset(
        overlaySize.width - marginPx - bubbleSize.width / 2f + offsetX,
        overlaySize.height - marginPx - bubbleSize.height / 2f + offsetY
    )
    val isOverDismissTarget = isAiBubbleInDismissTarget(bubbleCenter, targetCenter, targetRadiusPx)

    val moveBubble: (Offset) -> Unit = { amount ->
        val maxLeft = (overlaySize.width - 2 * marginPx - bubbleSize.width).coerceAtLeast(0f)
        val maxUp = (overlaySize.height - 2 * marginPx - bubbleSize.height).coerceAtLeast(0f)
        offsetX = (offsetX + amount.x).coerceIn(-maxLeft, 0f)
        offsetY = (offsetY + amount.y).coerceIn(-maxUp, 0f)
    }
    val dismissBubble = {
        isExpanded = false
        isDragging = false
        offsetX = 0f
        offsetY = 0f
        onDismissBubble()
    }

    LaunchedEffect(overlaySize, bubbleSize) {
        moveBubble(Offset.Zero)
    }

    LaunchedEffect(externalOpenSignal) {
        if (externalOpenSignal > 0) {
            offsetX = 0f
            offsetY = 0f
            isExpanded = true
        }
    }

    LaunchedEffect(messages.size, isSending) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(if (isSending) messages.size else messages.size - 1)
        }
    }

    val sendMessage: (String) -> Unit = send@{ rawText ->
        val text = rawText.trim()
        if (text.isEmpty() || isSending) return@send

        messages.add(ChatMessage(nextId++, text, true))
        inputText = ""
        if (showOffline) {
            onRetryConnection()
            messages.add(
                ChatMessage(
                    nextId++,
                    "Thiết bị đang ngoại tuyến. Hãy bật mạng rồi gửi lại câu hỏi.",
                    false,
                    isError = true
                )
            )
            return@send
        }

        val conversation = messages
            .drop(sampleMessages.size)
            .filterNot { it.isError }
            .takeLast(20)
            .map { message ->
                AiChatTurn(
                    role = if (message.isUser) AiChatRole.USER else AiChatRole.ASSISTANT,
                    content = message.text
                )
            }
        isSending = true
        coroutineScope.launch {
            try {
                val reply = repository?.chatWithAssistant(conversation)
                    ?: throw ApiException.OfflineException(
                        "Trợ lý AI chưa được kết nối với máy chủ MedCare."
                    )
                messages.add(ChatMessage(nextId++, reply, false))
            } catch (e: ApiException) {
                messages.add(
                    ChatMessage(
                        nextId++,
                        "Không thể nhận phản hồi: ${e.message ?: "Vui lòng thử lại sau."}",
                        false,
                        isError = true
                    )
                )
            } finally {
                isSending = false
            }
        }
    }

    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val panelWidth = (screenWidthDp - 32).coerceIn(260, 340).dp

    Box(
        modifier = modifier.onSizeChanged { overlaySize = it },
        contentAlignment = Alignment.BottomEnd
    ) {
        if (isBubbleVisible && isDragging) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
                    .size(56.dp),
                shape = CircleShape,
                color = if (isOverDismissTarget) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shadowElevation = 6.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Kéo bong bóng vào đây để ẩn",
                        tint = if (isOverDismissTarget) {
                            MaterialTheme.colorScheme.onError
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        if (isBubbleVisible) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 16.dp)
                    .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) },
                contentAlignment = Alignment.BottomEnd
            ) {
                AnimatedVisibility(
                    visible = isExpanded && !isDragging,
                    enter = expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                    ) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
                ) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
                        modifier = Modifier
                            .width(panelWidth)
                            .height(560.dp)
                            .padding(bottom = 72.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            // Header (Draggable)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                MaterialTheme.colorScheme.secondary
                                            )
                                        )
                                    )
                                    .pointerInput(Unit) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            moveBubble(dragAmount)
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(36.dp)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.4f))
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Surface(
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                                            shape = CircleShape,
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = Icons.Default.AutoAwesome,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "MedCare AI",
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                fontWeight = FontWeight.Bold,
                                                style = MaterialTheme.typography.titleSmall
                                            )
                                            Text(
                                                text = if (!showOffline) "Bác sĩ tư vấn ảo" else "Mất kết nối mạng",
                                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        IconButton(onClick = { isExpanded = false }) {
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowDown,
                                                contentDescription = "Thu gọn trợ lý AI",
                                                tint = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                        IconButton(onClick = dismissBubble) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Ẩn bong bóng trợ lý AI",
                                                tint = MaterialTheme.colorScheme.onPrimary
                                            )
                                        }
                                    }
                                }
                            }

                            if (showOffline) {
                                Box(modifier = Modifier.padding(8.dp)) {
                                    MedCareAlertBanner(
                                        icon = Icons.Default.WifiOff,
                                        title = "Không có kết nối mạng",
                                        message = "Trợ lý AI cần mạng để trả lời trực tiếp. Nhấn kiểm tra lại sau khi bật mạng.",
                                        containerColor = MaterialTheme.medCareColors.warningContainer,
                                        contentColor = MaterialTheme.medCareColors.onWarningContainer,
                                        accentColor = MaterialTheme.medCareColors.warning
                                    )
                                }
                            }

                            Text(
                                text = "Chỉ để tham khảo, không thay chẩn đoán. Hãy đến bệnh viện để được khám trực tiếp.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.medCareColors.onWarningContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.medCareColors.warningContainer)
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(messages) { msg ->
                                    ChatBubble(message = msg)
                                }
                                item {
                                    if (isSending) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.padding(start = 34.dp, top = 4.dp, bottom = 4.dp)
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Text(
                                                text = "Đang chờ trợ lý trả lời...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            if (messages.size <= 2) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    quickReplies.forEach { reply ->
                                        SuggestionChip(
                                            onClick = {
                                                sendMessage(reply)
                                            },
                                            enabled = !isSending,
                                            label = {
                                                Text(reply, style = MaterialTheme.typography.labelSmall)
                                            },
                                            colors = SuggestionChipDefaults.suggestionChipColors(
                                                containerColor = MaterialTheme.colorScheme.primaryContainer
                                            )
                                        )
                                    }
                                }
                            }

                            if (messages.size > 2) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SuggestionChip(
                                        onClick = {
                                            isExpanded = false
                                            onFindFacility(HealthGuide.specialtyFor(messages.filter { it.isUser }.map { it.text }))
                                        },
                                        label = { Text("Bệnh viện gần tôi", style = MaterialTheme.typography.labelSmall) }
                                    )
                                    SuggestionChip(
                                        onClick = {
                                            isExpanded = false
                                            onBook()
                                        },
                                        label = { Text("Đặt lịch khám", style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = inputText,
                                    onValueChange = { inputText = it.take(4000) },
                                    placeholder = {
                                        Text(
                                            text = if (!showOffline) "Hỏi về sức khỏe, lịch khám..." else "Đang ngoại tuyến...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                        unfocusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 3
                                )

                                val canSend = inputText.isNotBlank() && !isSending
                                FilledIconButton(
                                    onClick = { sendMessage(inputText) },
                                    enabled = canSend,
                                    colors = IconButtonDefaults.filledIconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Gửi tin nhắn",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                val fabSize by animateDpAsState(
                    targetValue = if (isExpanded) 48.dp else 56.dp,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "fabSize"
                )

                Box(
                    modifier = Modifier
                        .size(fabSize)
                        .onSizeChanged { bubbleSize = it }
                        .shadow(elevation = 8.dp, shape = CircleShape)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    MaterialTheme.colorScheme.secondary,
                                    MaterialTheme.colorScheme.primary
                                )
                            )
                        )
                        .pointerInput(overlaySize, bubbleSize) {
                            detectDragGestures(
                                onDragStart = { isDragging = true },
                                onDragCancel = { isDragging = false },
                                onDragEnd = {
                                    val center = Offset(
                                        overlaySize.width - marginPx - bubbleSize.width / 2f + offsetX,
                                        overlaySize.height - marginPx - bubbleSize.height / 2f + offsetY
                                    )
                                    if (isAiBubbleInDismissTarget(center, targetCenter, targetRadiusPx)) {
                                        dismissBubble()
                                    } else {
                                        isDragging = false
                                    }
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    moveBubble(dragAmount)
                                }
                            )
                        }
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction("Ẩn bong bóng trợ lý AI") {
                                    dismissBubble()
                                    true
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    FloatingActionButton(
                        onClick = { isExpanded = !isExpanded },
                        containerColor = Color.Transparent,
                        elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.Close else Icons.Default.AutoAwesome,
                            contentDescription = if (isExpanded) "Đóng trợ lý AI" else "Mở trợ lý AI",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubble(message: ChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!message.isUser) {
            Surface(
                color = MaterialTheme.colorScheme.primary,
                shape = CircleShape,
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        Column(
            horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                color = if (message.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(
                    topStart = 16.dp,
                    topEnd = 16.dp,
                    bottomStart = if (message.isUser) 16.dp else 4.dp,
                    bottomEnd = if (message.isUser) 4.dp else 16.dp
                ),
                shadowElevation = 1.dp,
                modifier = Modifier.widthIn(max = 220.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message.isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            if (message.timestamp.isNotEmpty()) {
                Text(
                    text = message.timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = if (message.isUser) TextAlign.End else TextAlign.Start
                )
            }
        }

        if (message.isUser) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier.size(28.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun AiChatBoxPreview() {
    MedCareTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.BottomEnd
        ) {
            AiChatBox()
        }
    }
}
