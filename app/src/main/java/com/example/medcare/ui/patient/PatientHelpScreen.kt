package com.example.medcare.ui.patient

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareModuleRegistry
import com.example.medcare.ui.components.MedCareOfflineBanner
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareSecondaryButton
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareSubScreenTopBar
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PatientHelpScreen(
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var selectedCategory by remember { mutableIntStateOf(0) } // 0: Tất cả, 1: Đặt khám, 2: Kết quả CLS, 3: Thẻ y tế, 4: Hỏi đáp
    var searchQuery by remember { mutableStateOf("") }

    val guideItems = listOf(
        Triple(
            1,
            "1. Cách đặt lịch khám bệnh",
            listOf(
                "Nhấn vào tab 'Đặt khám' ở thanh điều hướng.",
                "Chọn hình thức khám, chuyên khoa và bác sĩ phụ trách.",
                "Chọn ngày khám, khung giờ còn chỗ và nhập triệu chứng sơ bộ.",
                "Nhấn 'Xác nhận đặt lịch' để lưu lịch hẹn vào hồ sơ."
            )
        ),
        Triple(
            2,
            "2. Cách tra cứu kết quả cận lâm sàng",
            listOf(
                "Chọn tab 'Kết quả CLS' trên thanh điều hướng.",
                "Lọc theo loại 'Xét nghiệm', 'Chẩn đoán hình ảnh' hoặc 'Tất cả'.",
                "Nhấn 'Xem phiếu kết quả' để xem chỉ số chi tiết và khoảng tham chiếu."
            )
        ),
        Triple(
            3,
            "3. Sử dụng Thẻ KCB & Mã QR cá nhân",
            listOf(
                "Mở tab 'Cá nhân' và chọn 'Xem mã QR thẻ KCB'.",
                "Đưa mã hồ sơ tại quầy tiếp đón hoặc Kiosk để lấy số thứ tự."
            )
        )
    )

    val faqItems = listOf(
        "Tôi có thể hủy hoặc dời lịch khám đã đặt không?" to
            "Có. Bạn có thể liên hệ bộ phận tiếp đón hoặc hủy trước giờ hẹn ít nhất 02 tiếng.",
        "Ứng dụng có hỗ trợ thanh toán BHYT không?" to
            "Có. Hệ thống hỗ trợ hiển thị mức giảm trừ BHYT theo thông tin hồ sơ.",
        "Bao lâu sau khi xét nghiệm thì có kết quả trên app?" to
            "Kết quả xét nghiệm thường có sau 45–90 phút; chẩn đoán hình ảnh sau 1–2 giờ."
    )

    val queryLower = searchQuery.trim().lowercase()
    val filteredGuides = guideItems.filter { (cat, title, steps) ->
        (selectedCategory == 0 || selectedCategory == cat) &&
            (queryLower.isBlank() || title.lowercase().contains(queryLower) || steps.any { it.lowercase().contains(queryLower) })
    }
    val filteredFaqs = faqItems.filter { (q, a) ->
        (selectedCategory == 0 || selectedCategory == 4) &&
            (queryLower.isBlank() || q.lowercase().contains(queryLower) || a.lowercase().contains(queryLower))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        MedCareSubScreenTopBar(
            title = "Hướng dẫn sử dụng",
            subtitle = "Trung tâm trợ giúp MedCare",
            onBack = onBack,
            trailingIcon = Icons.AutoMirrored.Filled.Help,
            trailingContentDescription = "Trợ giúp"
        )

        MedCareOfflineBanner(visible = !isOnline, onRetry = onRetryConnection)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MedCareStatusBadge(
                            text = "TRỢ GIÚP 24/7",
                            containerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                        Icon(
                            imageVector = Icons.Default.HealthAndSafety,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                    Text(
                        text = "Khám chữa bệnh thông minh & tiện lợi",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        text = "MedCare giúp bạn đặt lịch khám trước, theo dõi hồ sơ sức khỏe và nhận kết quả cận lâm sàng nhanh chóng.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                    )
                }
            }

            MedCareSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Tìm kiếm câu hỏi hoặc tính năng...",
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Xóa tìm kiếm",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Tất cả", "Đặt khám", "Kết quả CLS", "Thẻ y tế", "Hỏi đáp").forEachIndexed { index, title ->
                    MedCareFilterChip(
                        title = title,
                        selected = selectedCategory == index,
                        onClick = { selectedCategory = index }
                    )
                }
            }

            if ((selectedCategory == 0 || selectedCategory == 1) && queryLower.isBlank()) {
                MedCareSectionHeader(title = "Quy trình khám bệnh tại MedCare")
                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        WorkflowStepItem(1, "Đặt lịch khám trực tuyến", "Chọn bác sĩ, chuyên khoa và khung giờ hẹn phù hợp.", Icons.Default.CalendarMonth)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        WorkflowStepItem(2, "Check-in nhanh tại bệnh viện", "Quét mã hồ sơ tại Kiosk lễ tân để lấy số thứ tự ưu tiên.", Icons.Default.QrCodeScanner)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        WorkflowStepItem(3, "Khám & Thực hiện cận lâm sàng", "Thực hiện xét nghiệm, chụp chiếu theo chỉ định bác sĩ.", Icons.Default.MedicalServices)
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        WorkflowStepItem(4, "Nhận kết quả & đơn thuốc", "Xem kết quả xét nghiệm và đơn thuốc trực tiếp trên app.", Icons.AutoMirrored.Filled.ReceiptLong)
                    }
                }
            }

            if (filteredGuides.isEmpty() && filteredFaqs.isEmpty()) {
                MedCareEmptyState(
                    title = "Không tìm thấy hướng dẫn phù hợp",
                    message = "Thử từ khóa khác hoặc xóa bộ lọc để xem toàn bộ nội dung.",
                    icon = Icons.Default.SearchOff,
                    actionLabel = "Xóa tìm kiếm",
                    onAction = {
                        searchQuery = ""
                        selectedCategory = 0
                    }
                )
            } else {
                if (filteredGuides.isNotEmpty()) {
                    MedCareSectionHeader(title = "Hướng dẫn chi tiết")
                    filteredGuides.forEach { (cat, title, steps) ->
                        val icon = when (cat) {
                            1 -> Icons.Default.CalendarToday
                            2 -> Icons.Default.Science
                            else -> Icons.Default.CreditCard
                        }
                        FeatureHelpCard(icon = icon, title = title, steps = steps)
                    }
                }

                if (filteredFaqs.isNotEmpty()) {
                    MedCareSectionHeader(title = "Câu hỏi thường gặp (FAQ)")
                    filteredFaqs.forEach { (q, a) ->
                        FaqItem(question = q, answer = a)
                    }
                }
            }

            // Roadmap & Module Tracking (KAN-23, KAN-24, KAN-25)
            MedCareSectionHeader(title = "Theo dõi mô-đun hệ thống")
            MedCareCard(containerColor = MaterialTheme.medCareColors.surfaceSubtle) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MedCareModuleRegistry.trackedModules.forEach { spec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${spec.ticket} • ${spec.role.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = spec.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            MedCareStatusBadge(
                                text = spec.status,
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            MedCareCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.SupportAgent,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Bạn vẫn cần hỗ trợ thêm?",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Đội ngũ CSKH MedCare luôn sẵn sàng hỗ trợ 24/7",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = 2
                    ) {
                        MedCarePrimaryButton(
                            text = "1900 8866",
                            icon = Icons.Default.Phone,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                        MedCareSecondaryButton(
                            text = "Gửi phản hồi",
                            icon = Icons.Default.Email,
                            onClick = {},
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Text(
                text = "MedCare • Hướng dẫn sử dụng & Trợ giúp y tế",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun WorkflowStepItem(
    stepNumber: Int,
    title: String,
    desc: String,
    icon: ImageVector
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(28.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = "$stepNumber",
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FeatureHelpCard(
    icon: ImageVector,
    title: String,
    steps: List<String>
) {
    var expanded by remember { mutableStateOf(true) }

    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = if (expanded) "Thu gọn" else "Mở rộng",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    steps.forEachIndexed { idx, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(20.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FaqItem(
    question: String,
    answer: String
) {
    var expanded by remember { mutableStateOf(false) }

    MedCareCard(onClick = { expanded = !expanded }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = question,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Thu gọn" else "Xem trả lời",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = answer,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PatientHelpScreenPreview() {
    MedCareTheme {
        PatientHelpScreen()
    }
}
