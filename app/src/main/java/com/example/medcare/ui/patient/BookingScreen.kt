package com.example.medcare.ui.patient

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Domain
import androidx.compose.material.icons.filled.EventAvailable
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Doctor
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BookingData(
    val patient: Patient,
    val doctors: List<Doctor>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookingScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onProfileClick: () -> Unit = {},
    onBookingCompleted: () -> Unit = {}
    patientName: String,
    onProfileClick: () -> Unit = {}
) {
    var selectedExamType by remember(accountId) { mutableIntStateOf(0) }
    var selectedSpecialty by remember(accountId) { mutableIntStateOf(0) }
    var selectedDoctorIndex by remember(accountId) { mutableIntStateOf(0) }
    var selectedDate by remember(accountId) { mutableIntStateOf(0) }
    var selectedTimeSlot by remember(accountId) { mutableIntStateOf(0) }
    var symptoms by remember(accountId) { mutableStateOf("") }
    var uiState by remember(accountId) { mutableStateOf<UiState<BookingData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var bookingMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var bookingError by remember(accountId) { mutableStateOf<String?>(null) }
    var isSubmitting by remember(accountId) { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    val dateOptions = listOf(
        "T5" to "2026-12-10",
        "T6" to "2026-12-11",
        "T7" to "2026-12-12",
        "T2" to "2026-12-14"
    )
    val timeOptions = listOf(
        "08:00:00" to "08:00 - 08:30",
        "09:30:00" to "09:30 - 10:00",
        "14:00:00" to "14:00 - 14:30",
        "15:30:00" to "15:30 - 16:00"
    )
    val specialties = listOf("Nội tổng quát", "Nội Hô hấp", "Tim mạch", "Tai Mũi Họng", "Nhi khoa")

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                BookingData(
                    patient = Patient(1L, 1L, "MR-DEMO-001", "Nguyễn Minh An", "1995-04-18", "Nữ", "0900000001", null),
                    doctors = listOf(Doctor(1L, 3L, "LIC-DEMO-001", "BS. Lê Thu Hà", "Nội tổng quát"))
                )
            )
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientByAccountId(accountId)
                val doctors = repository.getDoctorsList()
                when {
                    patient == null -> UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Không thể đặt lịch khi chưa có hồ sơ bệnh nhân."
                    )
                    doctors.isEmpty() -> UiState.Empty(
                        title = "Chưa có bác sĩ sẵn sàng",
                        message = "Hiện chưa có bác sĩ trong danh sách trực.",
                        actionLabel = "Tải lại"
                    )
                    else -> UiState.Success(BookingData(patient, doctors))
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải dữ liệu đặt khám",
                    message = "Vui lòng thử lại sau."
                )
            }
        }
    }

    val scrollState = rememberScrollState()
    val patientInitials = patientName.trim().split(Regex("\\s+"))
        .filter(String::isNotBlank)
        .let { words ->
            if (words.isEmpty()) {
                ""
            } else {
                "${words.first().first()}${words.last().first()}"
            }
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "ĐẶT LỊCH KHÁM BỆNH",
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải danh sách bác sĩ và khung giờ...",
                onRetry = { reloadKey++ }
            ) { data ->
                val activeDoctor = data.doctors.getOrElse(selectedDoctorIndex) { data.doctors.first() }

                // Header
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MedCareStatusBadge(
                            text = "5 bước nhanh",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = if (isOnline) "Đồng bộ trực tuyến" else "Lưu cục bộ (Offline)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOnline) MaterialTheme.medCareColors.success else MaterialTheme.medCareColors.warning
                        )
                    }
                    Text(
                        text = "Đặt lịch khám bệnh",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Chủ động hẹn giờ, tiết kiệm thời gian chờ và ưu tiên khám đúng hẹn.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Step 1
                StepHeader(number = 1, title = "Hình thức khám")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 3
                ) {
                    ExamTypeButton(
                        title = "Theo Bác sĩ",
                        icon = Icons.Default.MedicalServices,
                        selected = selectedExamType == 0,
                        onClick = { selectedExamType = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    ExamTypeButton(
                        title = "Chuyên khoa",
                        icon = Icons.Default.Domain,
                        selected = selectedExamType == 1,
                        onClick = { selectedExamType = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    ExamTypeButton(
                        title = "BHYT / Tái khám",
                        icon = Icons.Default.HealthAndSafety,
                        selected = selectedExamType == 2,
                        onClick = { selectedExamType = 2 },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Step 2
                StepHeader(number = 2, title = "Chọn chuyên khoa")
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    specialties.forEachIndexed { idx, name ->
                        MedCareFilterChip(
                            title = name,
                            selected = selectedSpecialty == idx,
                            onClick = { selectedSpecialty = idx }
                        )
                    }
                }

                // Step 3
                StepHeader(number = 3, title = "Bác sĩ phụ trách")
                data.doctors.forEachIndexed { idx, doc ->
                    BookingDoctorCard(
                        doctor = doc,
                        selected = selectedDoctorIndex == idx,
                        onClick = { selectedDoctorIndex = idx }
                    )
                }

                // Step 4
                StepHeader(number = 4, title = "Ngày & giờ khám")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Tháng 12, 2026",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 4
                ) {
                    dateOptions.forEachIndexed { idx, (dayLabel, fullDate) ->
                        DateItem(
                            day = dayLabel,
                            date = fullDate.takeLast(2),
                            selected = selectedDate == idx,
                            onClick = { selectedDate = idx },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2
                ) {
                    timeOptions.forEachIndexed { idx, (_, rangeLabel) ->
                        TimeSlotItem(
                            time = rangeLabel,
                            selected = selectedTimeSlot == idx,
                            onClick = { selectedTimeSlot = idx },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Step 5
                StepHeader(number = 5, title = "Thông tin & Triệu chứng")
                MedCareCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEAEDFF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(patientInitials, color = Color(0xFF006194), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Column {
                                Text(patientName, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                                Text("Bản thân • Đã liên kết BHYT (DN401...)", fontSize = 11.sp, color = Color(0xFF006A61))
                            }
                        }
                        Column {
                            Text(
                                text = data.patient.fullName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Mã hồ sơ: ${data.patient.medicalRecordCode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.medCareColors.success
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = symptoms,
                    onValueChange = { symptoms = it },
                    label = { Text("Triệu chứng hoặc lý do khám") },
                    placeholder = { Text("Ví dụ: Ho kéo dài, khám định kỳ...") },
                    shape = MaterialTheme.shapes.medium,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Khám định kỳ", "Sốt nhẹ", "Ho đờm", "Khó thở nhẹ").forEach { tag ->
                        MedCareFilterChip(
                            title = "+ $tag",
                            selected = symptoms.contains(tag),
                            onClick = {
                                symptoms = if (symptoms.isBlank()) tag else "$symptoms, $tag"
                            }
                        )
                    }
                }

                // Summary
                MedCareCard(containerColor = MaterialTheme.medCareColors.surfaceSubtle) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Receipt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Tóm tắt thanh toán tạm tính",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            MedCareStatusBadge(text = "Hưởng BHYT 80%")
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Tổng chi phí tạm tính:", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "30.000đ",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                bookingError?.let { err ->
                    MedCareAlertBanner(
                        icon = Icons.Default.MedicalServices,
                        title = "Không thể đặt lịch",
                        message = err
                    )
                }

                MedCarePrimaryButton(
                    text = if (isSubmitting) "Đang lưu lịch khám..." else "Xác nhận đặt lịch & Nhận mã số khám",
                    icon = Icons.Default.EventAvailable,
                    loading = isSubmitting,
                    onClick = {
                        val datePart = dateOptions[selectedDate].second
                        val timePart = timeOptions[selectedTimeSlot].first
                        val timestamp = "${datePart}T$timePart"
                        if (repository == null || accountId < 0L) {
                            bookingMessage = "Đã đặt lịch mẫu với ${activeDoctor.fullName} vào $timestamp."
                            return@MedCarePrimaryButton
                        }
                        isSubmitting = true
                        bookingError = null
                        scope.launch {
                            val created = withContext(Dispatchers.IO) {
                                repository.createAppointment(
                                    requestingAccountId = accountId,
                                    doctorId = activeDoctor.id,
                                    appointmentTime = timestamp,
                                    reason = symptoms.ifBlank { specialties[selectedSpecialty] }
                                )
                            }
                            isSubmitting = false
                            if (created != null) {
                                bookingMessage = "Đặt lịch thành công (${created.code}) với ${activeDoctor.fullName}."
                            } else {
                                bookingError = "Không thể tạo lịch hẹn cho tài khoản hiện tại."
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    bookingMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { bookingMessage = null },
            title = { Text("Đặt lịch thành công") },
            text = { Text(msg) },
            confirmButton = {
                TextButton(
                    onClick = {
                        bookingMessage = null
                        onBookingCompleted()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Về trang chủ")
                }
            }
        )
    }
}

@Composable
private fun StepHeader(number: Int, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = CircleShape,
            modifier = Modifier.size(24.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = number.toString(),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun ExamTypeButton(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 1.dp,
        modifier = modifier
            .defaultMinSize(minHeight = 80.dp)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
                contentDescription = title
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun BookingDoctorCard(
    doctor: Doctor,
    selected: Boolean,
    onClick: () -> Unit
) {
    MedCareCard(
        containerColor = if (selected) MaterialTheme.medCareColors.surfaceSubtle else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doctor.fullName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${doctor.specialty ?: "Đa khoa"} • ${doctor.licenseCode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (selected) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Đã chọn",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateItem(
    day: String,
    date: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 1.dp,
        modifier = modifier
            .widthIn(min = 60.dp)
            .defaultMinSize(minHeight = 60.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = day,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = date,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TimeSlotItem(
    time: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.small,
        shadowElevation = 1.dp,
        modifier = modifier.defaultMinSize(minHeight = 52.dp)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = time,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Còn chỗ",
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f) else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun BookingScreenPreview() {
    MedCareTheme {
        BookingScreen()
    }
    BookingScreen(patientName = "Nguyễn Minh An")
}

@Preview(showBackground = true)
@Composable
fun DoctorCardPreview() {
    DoctorCard(
        name = "BS. CKI Nguyễn Văn Quang",
        specialty = "Khoa Nội Hô hấp • 15 năm kinh nghiệm",
        rating = "4.9 (348)",
        badge = "Ưu tiên chọn",
        insurance = "Áp dụng BHYT",
        price = "150.000đ",
        selected = true
    )
}

@Preview(showBackground = true)
@Composable
fun ExamTypeButtonPreview() {
    ExamTypeButton(
        title = "Theo Bác sĩ",
        icon = Icons.Default.MedicalServices,
        selected = true,
        onClick = {}
    )
}
