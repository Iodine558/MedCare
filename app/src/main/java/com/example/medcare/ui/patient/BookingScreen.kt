package com.example.medcare.ui.patient

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.BhytEstimate
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.BookingSlot
import com.example.medcare.data.DoctorBookingOption
import com.example.medcare.data.ApiException
import com.example.medcare.data.PatientBookingItem
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.state.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.text.NumberFormat
import java.util.Locale

@Composable
fun BookingScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onProfileClick: () -> Unit = {},
    onBookingCompleted: () -> Unit = {}
) {
    var patientState by remember(accountId) { mutableStateOf<UiState<Patient>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }

    LaunchedEffect(accountId, repository, reloadKey) {
        patientState = when {
            repository == null || accountId <= 0L -> UiState.Empty(
                title = "Chưa có hồ sơ bệnh nhân",
                message = "Đăng nhập bằng tài khoản bệnh nhân để đặt lịch."
            )
            else -> withContext(Dispatchers.IO) {
                runCatching { repository.getPatientByAccountId(accountId) }
                    .fold(
                        onSuccess = { patient ->
                            if (patient == null) {
                                UiState.Empty(
                                    title = "Chưa có hồ sơ bệnh nhân",
                                    message = "Không thể đặt lịch khi tài khoản chưa được liên kết hồ sơ."
                                )
                            } else {
                                UiState.Success(patient)
                            }
                        },
                        onFailure = {
                            UiState.Error(
                                title = "Không thể tải hồ sơ bệnh nhân",
                                message = "Vui lòng thử lại sau.",
                                isOffline = !isOnline
                            )
                        }
                    )
            }
        }
    }

    MedCareStateContent(
        state = patientState,
        onRetry = { reloadKey++ },
        loadingMessage = "Đang tải hồ sơ bệnh nhân..."
    ) { patient ->
        BookingFlowScreen(
            patient = patient,
            requestingAccountId = accountId,
            appointmentRepository = repository,
            onProfileClick = onProfileClick,
            onBookingConfirmed = onBookingCompleted
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookingFlowScreen(
    patient: Patient,
    requestingAccountId: Long,
    appointmentRepository: MedCareRepository?,
    onProfileClick: () -> Unit,
    onBookingConfirmed: () -> Unit
) {
    val patientName = patient.fullName
    val patientId = patient.id
    val context = LocalContext.current
    val repo = remember(context, appointmentRepository) {
        BookingCheckInRepository(context, appointmentRepository = appointmentRepository)
    }
    val scope = rememberCoroutineScope()

    val specialties = listOf("Nội Hô hấp", "Tim mạch & Huyết áp", "Tai Mũi Họng", "Tiêu hóa", "Nhi khoa")
    val today = remember { LocalDate.now() }

    var selectedExamType by remember { mutableStateOf(2) } // 0: Theo Bác sĩ, 1: Chuyên khoa, 2: BHYT / Tái khám
    var selectedSpecialty by remember { mutableStateOf(0) }
    var selectedDoctorIndex by remember { mutableStateOf(0) }
    var selectedDate by remember(today) { mutableStateOf(today) }
    var showDatePicker by remember { mutableStateOf(false) }
    var selectedSlotId by remember { mutableStateOf<String?>(null) }
    var symptoms by remember { mutableStateOf("") }

    var slots by remember { mutableStateOf<List<BookingSlot>>(emptyList()) }
    var isLoadingSlots by remember { mutableStateOf(false) }
    var slotsError by remember { mutableStateOf<String?>(null) }
    var simulateNetworkError by remember { mutableStateOf(false) }
    var slotsReloadTick by remember { mutableStateOf(0) }

    var bhytEstimate by remember { mutableStateOf<BhytEstimate?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var confirmedBooking by remember { mutableStateOf<PatientBookingItem?>(null) }

    val currentSpecialty = specialties[selectedSpecialty]
    var doctorsState by remember(currentSpecialty, repo) { mutableStateOf<List<DoctorBookingOption>?>(null) }
    var doctorsError by remember(currentSpecialty, repo) { mutableStateOf<String?>(null) }
    var doctorsReload by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentSpecialty, repo, doctorsReload) {
        doctorsState = null
        doctorsError = null
        try {
            doctorsState = withContext(Dispatchers.IO) { repo.getDoctorsForSpecialty(currentSpecialty) }
        } catch (exception: ApiException) {
            doctorsError = exception.message ?: "Không thể tải danh sách bác sĩ."
        }
    }
    val availableDoctors = doctorsState
    if (availableDoctors == null || availableDoctors.isEmpty()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(doctorsError ?: if (availableDoctors == null) "Đang tải danh sách bác sĩ..." else "Chưa có bác sĩ để đặt lịch.")
            if (doctorsError != null || availableDoctors != null) {
                TextButton(onClick = { doctorsReload++ }) { Text("Thử lại") }
            }
        }
        return
    }
    val doctors = availableDoctors
    val selectedDoctor = doctors.getOrElse(selectedDoctorIndex) { doctors.first() }
    val selectedDateIso = selectedDate.toString()

    // Tải khung giờ trống từ KAN-19 mỗi khi đổi bác sĩ hoặc ngày
    LaunchedEffect(selectedDoctor.doctorId, selectedDateIso, simulateNetworkError, slotsReloadTick) {
        isLoadingSlots = true
        slotsError = null
        slots = emptyList()
        selectedSlotId = null
        when (val res = withContext(Dispatchers.IO) {
            repo.fetchAvailableSlots(selectedDoctor.doctorId, selectedDateIso, simulateNetworkError)
        }) {
            is BookingActionResult.Success -> {
                slots = res.data
                if (slots.none { it.slotId == selectedSlotId && it.isAvailable }) {
                    selectedSlotId = slots.firstOrNull { it.isAvailable }?.slotId
                }
            }
            is BookingActionResult.Error -> {
                slots = emptyList()
                selectedSlotId = null
                slotsError = res.message
            }
        }
        isLoadingSlots = false
    }

    // Cập nhật tạm tính BHYT từ KAN-8 mỗi khi đổi hình thức khám hoặc bác sĩ
    LaunchedEffect(patientId, selectedExamType, selectedDoctor.baseFeeMinor) {
        bhytEstimate = repo.fetchBhytEstimate(
            patientId = patientId,
            examTypeIndex = selectedExamType,
            baseFeeMinor = selectedDoctor.baseFeeMinor,
            bhytVerified = false
        )
    }

    val scrollState = rememberScrollState()
    val patientInitials = patientName.trim().split(Regex("\\s+"))
        .filter(String::isNotBlank)
        .let { words ->
            if (words.isEmpty()) "BN" else "${words.first().first()}${words.last().first()}"
        }

    if (confirmedBooking != null) {
        val booking = confirmedBooking!!
        AlertDialog(
            onDismissRequest = { confirmedBooking = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF006A61)) },
            title = { Text("Đặt lịch khám thành công", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Mã đặt lịch: ${booking.appointmentCode}", fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                    Text("Bác sĩ: ${booking.doctorName}")
                    Text("Thời gian: ${booking.timeRange} • Ngày ${booking.dateLabel}")
                    Text("Phòng khám: ${booking.roomName}")
                    HorizontalDivider()
                    Text(
                        "Lưu ý mô phỏng: Thông báo nhắc hẹn qua SMS/Zalo và chỉ đường bản đồ hiện đang ở chế độ mô phỏng phục vụ kiểm thử.",
                        fontSize = 12.sp,
                        color = Color(0xFF825100)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmedBooking = null
                        onBookingConfirmed()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
                ) {
                    Text("Xem & Check-in QR")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmedBooking = null }) {
                    Text("Đóng")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFFAF8FF))
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp)
    ) {
        // Top App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF006194)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.LocalHospital, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("MedCare", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color(0xFF006194))
                    Text("BỆNH NHÂN", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF3F4850))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = simulateNetworkError,
                    onClick = { simulateNetworkError = !simulateNetworkError },
                    label = { Text(if (simulateNetworkError) "Đang giả lập mất mạng" else "Test lỗi mạng", fontSize = 11.sp) }
                )
                Surface(
                    onClick = onProfileClick,
                    shape = CircleShape,
                    color = Color(0xFF006194),
                    contentColor = Color.White,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Hồ sơ cá nhân",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Progress Header
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF006A61))
                        )
                        Text("HỆ THỐNG ĐẶT LỊCH KAN-19", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006A61))
                    }
                    Surface(
                        color = Color(0xFFE2E7FF),
                        shape = RoundedCornerShape(99.dp)
                    ) {
                        Text("5 bước nhanh", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF3F4850), modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                    }
                }
                Text("Đặt lịch khám bệnh", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF131B2E))
                Text("Chủ động hẹn giờ, kiểm tra chỗ trống trực tiếp và nhận mã QR check-in.", fontSize = 13.sp, color = Color(0xFF3F4850))
            }

            // Step 1: Exam Type
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StepSectionHeader(stepNumber = "1", title = "Hình thức khám")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExamTypeButton(title = "Theo Bác sĩ", icon = Icons.Default.MedicalServices, selected = selectedExamType == 0, onClick = { selectedExamType = 0 }, modifier = Modifier.weight(1f))
                    ExamTypeButton(title = "Chuyên khoa", icon = Icons.Default.Domain, selected = selectedExamType == 1, onClick = { selectedExamType = 1 }, modifier = Modifier.weight(1f))
                    ExamTypeButton(title = "BHYT / Tái khám", icon = Icons.Default.HealthAndSafety, selected = selectedExamType == 2, onClick = { selectedExamType = 2 }, modifier = Modifier.weight(1f))
                }
            }

            // Step 2: Specialty
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StepSectionHeader(stepNumber = "2", title = "Chọn chuyên khoa")
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpecialtyChip(title = specialties[0], selected = selectedSpecialty == 0, onClick = { selectedSpecialty = 0; selectedDoctorIndex = 0 })
                        SpecialtyChip(title = specialties[1], selected = selectedSpecialty == 1, onClick = { selectedSpecialty = 1; selectedDoctorIndex = 0 })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SpecialtyChip(title = specialties[2], selected = selectedSpecialty == 2, onClick = { selectedSpecialty = 2; selectedDoctorIndex = 0 })
                        SpecialtyChip(title = specialties[3], selected = selectedSpecialty == 3, onClick = { selectedSpecialty = 3; selectedDoctorIndex = 0 })
                        SpecialtyChip(title = specialties[4], selected = selectedSpecialty == 4, onClick = { selectedSpecialty = 4; selectedDoctorIndex = 0 })
                    }
                }
            }

            // Step 3: Doctor in charge
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepSectionHeader(stepNumber = "3", title = "Bác sĩ phụ trách")
                    Text("${doctors.size} bác sĩ sẵn sàng", fontSize = 12.sp, color = Color(0xFF3F4850))
                }
                doctors.forEachIndexed { index, doc ->
                    DoctorCard(
                        name = doc.fullName,
                        specialty = doc.specialty,
                        rating = doc.ratingText,
                        badge = doc.badge,
                        insurance = if (doc.supportsBhyt) "Hỗ trợ BHYT" else null,
                        price = formatVnd(doc.baseFeeMinor),
                        selected = selectedDoctorIndex == index,
                        onClick = { selectedDoctorIndex = index }
                    )
                }
            }

            // Step 4: Date & Time (KAN-19 Slots)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepSectionHeader(stepNumber = "4", title = "Ngày & giờ khám")
                    TextButton(onClick = { showDatePicker = true }) {
                        Icon(
                            Icons.Default.CalendarMonth,
                            contentDescription = "Mở lịch chọn ngày khám",
                            tint = Color(0xFF006194),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            "Tháng ${selectedDate.monthValue}, ${selectedDate.year}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF006194)
                        )
                    }
                }

                BookingDateRow(
                    today = today,
                    selectedDate = selectedDate,
                    onSelectDate = { selectedDate = it }
                )

                if (showDatePicker) {
                    val datePickerState = rememberDatePickerState(
                        initialSelectedDateMillis = selectedDate.toUtcMillis(),
                        yearRange = minOf(1900, today.year)..maxOf(2100, selectedDate.year),
                        selectableDates = remember(today) {
                            object : SelectableDates {
                                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                                    Instant.ofEpochMilli(utcTimeMillis)
                                        .atZone(ZoneOffset.UTC)
                                        .toLocalDate() >= today
                            }
                        }
                    )
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    datePickerState.selectedDateMillis?.let {
                                        selectedDate = it.toLocalDateUtc()
                                    }
                                    showDatePicker = false
                                },
                                enabled = datePickerState.selectedDateMillis != null
                            ) {
                                Text("Chọn")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showDatePicker = false }) {
                                Text("Hủy")
                            }
                        }
                    ) {
                        DatePicker(
                            state = datePickerState,
                            title = { Text("Chọn ngày khám") },
                            showModeToggle = false
                        )
                    }
                }

                if (isLoadingSlots) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Đang kiểm tra chỗ trống từ KAN-19...", fontSize = 12.sp, color = Color(0xFF3F4850))
                    }
                } else if (slotsError != null) {
                    Surface(
                        color = Color(0xFFFFDAD6),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(slotsError!!, fontSize = 12.sp, color = Color(0xFF93000A), fontWeight = FontWeight.Medium)
                            OutlinedButton(onClick = { slotsReloadTick++ }) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Thử tải lại khung giờ", fontSize = 12.sp)
                            }
                        }
                    }
                } else if (slots.isEmpty()) {
                    Text(
                        "Bác sĩ chưa có khung giờ khám cho ngày này. Vui lòng chọn ngày hoặc bác sĩ khác.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { slotsReloadTick++ }) {
                        Text("Tải lại giờ khám")
                    }
                } else {
                    val morningSlots = slots.filter { it.sessionLabel == "Buổi sáng" }
                    val afternoonSlots = slots.filter { it.sessionLabel == "Buổi chiều" }

                    if (morningSlots.isNotEmpty()) {
                        Text("Buổi sáng", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 3
                        ) {
                            morningSlots.forEach { slot ->
                                TimeSlotItem(
                                    time = slot.timeRange,
                                    status = slot.statusText,
                                    selected = selectedSlotId == slot.slotId,
                                    available = slot.isAvailable,
                                    onClick = { selectedSlotId = slot.slotId },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (afternoonSlots.isNotEmpty()) {
                        Text("Buổi chiều", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 3
                        ) {
                            afternoonSlots.forEach { slot ->
                                TimeSlotItem(
                                    time = slot.timeRange,
                                    status = slot.statusText,
                                    selected = selectedSlotId == slot.slotId,
                                    available = slot.isAvailable,
                                    onClick = { selectedSlotId = slot.slotId },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // Step 5: Information & Symptoms
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StepSectionHeader(stepNumber = "5", title = "Hồ sơ & Triệu chứng")
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                                Text(
                                    if (selectedExamType == 2) "Bản thân • Khai báo BHYT (Chờ xác minh tại quầy)"
                                    else "Bản thân • Khám dịch vụ theo yêu cầu",
                                    fontSize = 11.sp,
                                    color = Color(0xFF006A61)
                                )
                            }
                        }
                        Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = Color(0xFF006194))
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Mô tả triệu chứng hoặc lý do khám", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF3F4850))
                        Text("Tùy chọn", fontSize = 11.sp, color = Color(0xFF3F4850))
                    }
                    OutlinedTextField(
                        value = symptoms,
                        onValueChange = { symptoms = it },
                        placeholder = { Text("Ví dụ: Ho kéo dài 4 ngày, sốt nhẹ về chiều, cảm giác khó thở khi leo cầu thang...", fontSize = 13.sp, color = Color(0xFF3F4850).copy(alpha = 0.6f)) },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = Color.White,
                            focusedContainerColor = Color.White,
                            unfocusedBorderColor = Color.Transparent,
                            focusedBorderColor = Color(0xFF006194)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(104.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("Sốt nhẹ", "Ho đờm", "Đau ngực", "Tái khám").forEach { tag ->
                            SymptomTag(
                                title = "+ $tag",
                                onClick = {
                                    symptoms = if (symptoms.isBlank()) tag else "$symptoms, $tag"
                                }
                            )
                        }
                    }
                }
            }

            // Summary & BHYT Calculation Card (KAN-8)
            val estimate = bhytEstimate
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF2F3FF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.Receipt, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(18.dp))
                            Text("Tạm tính chi phí (KAN-8)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                        }
                        Surface(
                            color = if ((estimate?.coveragePercent ?: 0) > 0) Color(0xFF86F2E4).copy(alpha = 0.5f) else Color(0xFFE2E7FF),
                            shape = RoundedCornerShape(99.dp)
                        ) {
                            Text(
                                text = if ((estimate?.coveragePercent ?: 0) > 0) "Tạm tính BHYT ${estimate?.coveragePercent}%" else "Không áp dụng BHYT",
                                color = if ((estimate?.coveragePercent ?: 0) > 0) Color(0xFF006A61) else Color(0xFF3F4850),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Tiền khám theo chuyên khoa:", fontSize = 13.sp, color = Color(0xFF3F4850))
                            Text(formatVnd(estimate?.baseFeeMinor ?: selectedDoctor.baseFeeMinor), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFF131B2E))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFF006A61), modifier = Modifier.size(14.dp))
                                Text("Giảm trừ BHYT tạm tính:", fontSize = 13.sp, color = Color(0xFF006A61))
                            }
                            Text("- ${formatVnd(estimate?.discountMinor ?: 0)}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006A61))
                        }
                    }
                    if (estimate != null) {
                        Surface(
                            color = Color(0xFFFFF2D6),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = estimate.notice,
                                fontSize = 11.sp,
                                color = Color(0xFF5D3A00),
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = Color(0xFFE2E7FF))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Tổng chi phí tạm tính:", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatVnd(estimate?.finalFeeMinor ?: selectedDoctor.baseFeeMinor), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                            Text("Chưa khẳng định quyền lợi trước khi đối soát", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
                        }
                    }
                }
            }

            if (submitError != null) {
                Surface(
                    color = Color(0xFFFFDAD6),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = submitError!!,
                        color = Color(0xFF93000A),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Primary CTA (Chống gửi lặp khi isSubmitting = true)
            val chosenSlot = slots.firstOrNull { it.slotId == selectedSlotId && it.isAvailable }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (isSubmitting || chosenSlot == null) return@Button
                        submitError = null
                        isSubmitting = true
                        scope.launch {
                            val result = try { withContext(Dispatchers.IO) { repo.bookAppointment(
                                patientId = patientId,
                                requestingAccountId = requestingAccountId,
                                doctorId = selectedDoctor.doctorId,
                                specialty = currentSpecialty,
                                dateIso = selectedDateIso,
                                slot = chosenSlot,
                                symptoms = symptoms,
                                simulateNetworkError = simulateNetworkError,
                                selectedDoctorName = selectedDoctor.fullName
                            ) } } catch (exception: ApiException) {
                                BookingActionResult.Error(
                                    exception.message ?: "Không thể đặt lịch.",
                                    exception is ApiException.OfflineException
                                )
                            }
                            isSubmitting = false
                            when (result) {
                                is BookingActionResult.Success -> {
                                    confirmedBooking = result.data
                                    slotsReloadTick++
                                }
                                is BookingActionResult.Error -> {
                                    submitError = result.message
                                }
                            }
                        }
                    },
                    enabled = !isSubmitting && chosenSlot != null && !isLoadingSlots,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Đang xác nhận lịch...", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    } else {
                        Icon(Icons.Default.EventAvailable, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (chosenSlot != null) "Xác nhận đặt lịch (${chosenSlot.timeRange})" else "Vui lòng chọn khung giờ trống",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Color(0xFF3F4850), modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        "Nhắc hẹn SMS & Zalo là chế độ mô phỏng do chưa kết nối tổng đài thật",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF3F4850)
                    )
                }
            }
        }
    }
}

@Composable
private fun StepSectionHeader(stepNumber: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(Color(0xFF006194)),
            contentAlignment = Alignment.Center
        ) {
            Text(stepNumber, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
    }
}

private fun formatVnd(amount: Int): String {
    val formatter = NumberFormat.getInstance(Locale("vi", "VN"))
    return "${formatter.format(amount)}đ"
}

@Composable
fun ExamTypeButton(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        color = if (selected) Color(0xFF006194) else Color.White,
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 1.dp,
        modifier = modifier.height(84.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (selected) Color.White else Color(0xFF006194), modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                title,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else Color(0xFF131B2E),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SpecialtyChip(title: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Color(0xFF006194) else Color.White,
        shape = RoundedCornerShape(99.dp),
        shadowElevation = 1.dp
    ) {
        Text(
            title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) Color.White else Color(0xFF131B2E),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
    }
}

@Composable
fun DoctorCard(
    name: String,
    specialty: String,
    rating: String,
    badge: String,
    insurance: String? = null,
    price: String,
    selected: Boolean,
    onClick: () -> Unit = {}
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFFF2F3FF) else Color.White),
        border = if (selected) BorderStroke(1.dp, Color(0xFF006194)) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFE2E2EC)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(32.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF131B2E))
                        Text(specialty, fontSize = 12.sp, color = Color(0xFF3F4850))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = Color(0xFFFFB300), modifier = Modifier.size(14.dp))
                                Text(rating, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF131B2E))
                            }
                            Surface(
                                color = Color(0xFF86F2E4).copy(alpha = 0.5f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(badge, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006A61), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                            }
                            if (insurance != null) {
                                Surface(
                                    color = Color(0xFFEAEDFF),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(insurance, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194), modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Color(0xFFE2E7FF))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Giá khám niêm yết", fontSize = 11.sp, color = Color(0xFF3F4850))
                    Text(price, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (selected) Color(0xFF006194) else Color(0xFFEAEDFF)),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    } else {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun BookingDateRow(
    today: LocalDate,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(today, selectedDate) {
        val selectedIndex = ChronoUnit.DAYS.between(today, selectedDate)
            .coerceIn(0L, Int.MAX_VALUE.toLong() - 1).toInt()
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == selectedIndex }) {
            listState.scrollToItem(selectedIndex)
        }
    }

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().testTag("booking-date-list"),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(count = Int.MAX_VALUE, key = { it }) { index ->
            val date = today.plusDays(index.toLong())
            DateItem(
                day = listOf("T2", "T3", "T4", "T5", "T6", "T7", "CN")[date.dayOfWeek.value - 1],
                date = date.dayOfMonth.toString(),
                selected = date == selectedDate,
                modifier = Modifier.semantics { contentDescription = "Ngày $date" },
                onClick = { onSelectDate(date) }
            )
        }
    }
}

@Composable
fun DateItem(
    day: String,
    date: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .width(52.dp)
            .clickable(onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = if (selected) Color(0xFF006194) else Color.White,
            shape = RoundedCornerShape(12.dp),
            shadowElevation = 1.dp,
            modifier = Modifier.width(48.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(day, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Color.White.copy(alpha = 0.8f) else Color(0xFF3F4850))
                Text(date, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else Color(0xFF131B2E))
            }
        }
    }
}

private fun LocalDate.toUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toLocalDateUtc(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
fun TimeSlotItem(time: String, status: String, selected: Boolean, available: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        enabled = available,
        color = if (selected) Color(0xFF006194) else if (available) Color.White else Color(0xFFF2F3FF),
        shape = RoundedCornerShape(8.dp),
        shadowElevation = if (available) 1.dp else 0.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(time, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else if (available) Color(0xFF131B2E) else Color(0xFF707881))
            Text(status, fontSize = 10.sp, color = if (selected) Color.White.copy(alpha = 0.9f) else if (available) Color(0xFF006194) else Color(0xFF707881))
        }
    }
}

@Composable
fun SymptomTag(title: String, onClick: () -> Unit = {}) {
    Surface(
        color = Color(0xFFEAEDFF),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Preview(showBackground = true)
@Composable
fun BookingScreenPreview() {
    BookingFlowScreen(
        patient = Patient(
            id = 1L,
            accountId = 1L,
            medicalRecordCode = "MR-DEMO-001",
            fullName = "Nguyễn Minh An",
            dateOfBirth = "1995-04-18",
            gender = "Nữ",
            phone = "0900000001",
            address = null
        ),
        requestingAccountId = 1L,
        appointmentRepository = null,
        onProfileClick = {},
        onBookingConfirmed = {}
    )
}