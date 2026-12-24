package com.example.medcare.ui.patient

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.medcare.data.*
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

@Composable
fun BookingScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    hasUnreadNotifications: Boolean = false,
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
            onNotificationClick = onNotificationClick,
            hasUnreadNotifications = hasUnreadNotifications,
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
    onNotificationClick: () -> Unit,
    hasUnreadNotifications: Boolean,
    onBookingConfirmed: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context, appointmentRepository) {
        BookingCheckInRepository(context, appointmentRepository = appointmentRepository)
    }
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    var doctors by remember { mutableStateOf<List<DoctorBookingOption>>(emptyList()) }
    var doctorsLoaded by remember { mutableStateOf(false) }
    var doctorsError by remember { mutableStateOf<String?>(null) }
    var doctorsReload by remember { mutableIntStateOf(0) }

    var bySpecialty by rememberSaveable { mutableStateOf(false) }
    var useInsurance by rememberSaveable { mutableStateOf(false) }
    var selectedSpecialty by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedDoctorId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedDateIso by rememberSaveable { mutableStateOf(ClinicSchedule.bookableDays(LocalDateTime.now(), 1).first().toString()) }
    var selectedSlotId by rememberSaveable { mutableStateOf<String?>(null) }
    var symptoms by rememberSaveable { mutableStateOf("") }
    var wantsXray by rememberSaveable { mutableStateOf(true) }
    val xraySigns = XrayAdvisor.matchedSigns(symptoms)
    var ratings by remember { mutableStateOf<Map<Long, RatingSummary>>(emptyMap()) }

    var slots by remember { mutableStateOf<List<BookingSlot>>(emptyList()) }
    var isLoadingSlots by remember { mutableStateOf(false) }
    var slotsError by remember { mutableStateOf<String?>(null) }
    var slotsReloadTick by remember { mutableIntStateOf(0) }

    var bhytEstimate by remember { mutableStateOf<BhytEstimate?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var confirmedBooking by remember { mutableStateOf<PatientBookingItem?>(null) }

    LaunchedEffect(repo, doctorsReload) {
        doctorsError = null
        try {
            doctors = withContext(Dispatchers.IO) { repo.getBookableDoctors() }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            doctorsError = "Không tải được danh sách bác sĩ. Kiểm tra kết nối rồi thử lại."
        }
        doctorsLoaded = true
        appointmentRepository?.let { source ->
            // Điểm đánh giá chỉ là thông tin thêm; lỗi tải không được chặn việc đặt lịch.
            withContext(Dispatchers.IO) { runCatching { ReviewRepository(context, source).ratings() } }.onSuccess { ratings = it }
        }
    }

    val specialties = doctors.map { it.specialty }.distinct()
    val visibleDoctors = if (bySpecialty) {
        doctors.filter { it.specialty == (selectedSpecialty ?: specialties.firstOrNull()) }
    } else {
        doctors
    }
    val selectedDoctor = visibleDoctors.firstOrNull { it.doctorId == selectedDoctorId } ?: visibleDoctors.firstOrNull()

    LaunchedEffect(selectedDoctor?.doctorId, selectedDateIso, slotsReloadTick) {
        val doctor = selectedDoctor ?: return@LaunchedEffect
        isLoadingSlots = true
        slotsError = null
        when (val result = withContext(Dispatchers.IO) { repo.fetchAvailableSlots(doctor.doctorId, selectedDateIso) }) {
            is BookingActionResult.Success -> {
                slots = result.data
                if (slots.none { it.slotId == selectedSlotId && it.isAvailable }) selectedSlotId = null
            }
            is BookingActionResult.Error -> {
                slots = emptyList()
                selectedSlotId = null
                slotsError = result.message
            }
        }
        isLoadingSlots = false
    }

    LaunchedEffect(patient.id, useInsurance, selectedDoctor?.baseFeeMinor) {
        val fee = selectedDoctor?.baseFeeMinor ?: return@LaunchedEffect
        bhytEstimate = withContext(Dispatchers.IO) {
            repo.fetchBhytEstimate(patient.id, requestingAccountId, useInsurance, fee)
        }
    }

    confirmedBooking?.let { booking ->
        AlertDialog(
            onDismissRequest = { confirmedBooking = null },
            icon = {
                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.medCareColors.success)
            },
            title = { Text("Đặt lịch khám thành công") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Mã đặt lịch: ${booking.appointmentCode}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Bác sĩ: ${booking.doctorName}")
                    Text("Thời gian: ${booking.timeRange}, ngày ${booking.dateLabel}")
                    Text("Nơi khám: ${booking.roomName}")
                    HorizontalDivider()
                    Text(
                        "Bác sĩ đã nhận được lịch này. Tới ngày khám, mở mã QR ở Trang chủ để check-in và lấy số thứ tự.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmedBooking = null
                    onBookingConfirmed()
                }) { Text("Về Trang chủ") }
            },
            dismissButton = { TextButton(onClick = { confirmedBooking = null }) { Text("Đóng") } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 96.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "ĐẶT LỊCH KHÁM",
            showNotificationDot = hasUnreadNotifications,
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Đặt lịch khám bệnh", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Lịch đặt ở đây hiện ngay trong hàng đợi của bác sĩ.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StepSectionHeader("1", "Hình thức khám")
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExamTypeButton("Theo bác sĩ", Icons.Default.MedicalServices, !bySpecialty, { bySpecialty = false }, Modifier.weight(1f))
                    ExamTypeButton("Theo chuyên khoa", Icons.Default.Domain, bySpecialty, { bySpecialty = true }, Modifier.weight(1f))
                }
                MedCareCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = useInsurance, role = Role.Switch, onValueChange = { useInsurance = it })
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Dùng thẻ BHYT", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tạm tính theo thẻ đã lưu trong mục Cá nhân",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = useInsurance, onCheckedChange = null)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StepSectionHeader("2", "Bạn thấy trong người thế nào?")
                OutlinedTextField(
                    value = symptoms,
                    onValueChange = { symptoms = it.take(500) },
                    placeholder = { Text("Ví dụ: ho 4 ngày, sốt nhẹ về chiều, khó thở khi leo cầu thang") },
                    supportingText = { Text("${symptoms.length}/500, bác sĩ sẽ đọc trước khi khám") },
                    shape = MaterialTheme.shapes.medium,
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Triệu chứng hoặc lý do khám" }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Sốt nhẹ", "Ho có đờm", "Đau đầu", "Đau ngực", "Tái khám").forEach { tag ->
                        val picked = symptoms.split(",").any { it.trim() == tag }
                        MedCareFilterChip(
                            title = tag,
                            selected = picked,
                            onClick = {
                                val parts = symptoms.split(",").map(String::trim).filter(String::isNotEmpty)
                                symptoms = (if (picked) parts - tag else parts + tag).joinToString(", ").take(500)
                            }
                        )
                    }
                }
                AnimatedVisibility(visible = SymptomGuide.emergencySign(symptoms) != null) {
                    MedCareAlertBanner(
                        icon = Icons.Default.Warning,
                        title = "Có thể là dấu hiệu nguy hiểm",
                        message = "Nếu triệu chứng xuất hiện đột ngột, dữ dội hoặc tăng nhanh, hãy gọi 115 hoặc tới cơ sở cấp cứu gần nhất, đừng chờ lịch hẹn.",
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        accentColor = MaterialTheme.colorScheme.error
                    )
                }
                AnimatedVisibility(visible = xraySigns.isNotEmpty()) {
                    MedCareCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(value = wantsXray, role = Role.Switch, onValueChange = { wantsXray = it })
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Gợi ý chụp X-quang ngực", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Vì bạn có ${xraySigns.joinToString(", ")}. Bác sĩ sẽ xác nhận chỉ định khi khám. " +
                                        "Báo ngay cho bác sĩ nếu bạn đang hoặc có thể đang mang thai.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Switch(checked = wantsXray, onCheckedChange = null)
                        }
                    }
                }
                val suggestion = SymptomGuide.suggestSpecialty(symptoms, specialties)
                    ?.takeIf { it != selectedDoctor?.specialty }
                AnimatedVisibility(visible = suggestion != null) {
                    MedCareTonalButton(
                        text = "Gợi ý chuyên khoa: ${suggestion.orEmpty()}",
                        icon = Icons.Default.Lightbulb,
                        onClick = {
                            bySpecialty = true
                            selectedSpecialty = suggestion
                            selectedDoctorId = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Column(
                modifier = Modifier.animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StepSectionHeader("3", if (bySpecialty) "Chuyên khoa và bác sĩ" else "Chọn bác sĩ")
                if (bySpecialty) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        specialties.forEach { specialty ->
                            MedCareFilterChip(
                                title = specialty,
                                selected = specialty == (selectedSpecialty ?: specialties.first()),
                                onClick = {
                                    selectedSpecialty = specialty
                                    selectedDoctorId = null
                                }
                            )
                        }
                    }
                }
                when {
                    doctorsError != null -> MedCareErrorState(
                        title = "Chưa tải được bác sĩ",
                        message = doctorsError.orEmpty(),
                        onRetry = { doctorsReload++ }
                    )
                    !doctorsLoaded -> MedCareLoadingState("Đang tải danh sách bác sĩ...")
                    visibleDoctors.isEmpty() -> MedCareEmptyState(
                        title = "Chưa có bác sĩ nhận lịch",
                        message = "Hiện chưa có tài khoản bác sĩ nào hoạt động."
                    )
                    else -> visibleDoctors.forEach { doctor ->
                        DoctorCard(
                            doctor = doctor,
                            rating = ratings[doctor.doctorId],
                            selected = doctor.doctorId == selectedDoctor?.doctorId,
                            onClick = { selectedDoctorId = doctor.doctorId }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.animateContentSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StepSectionHeader("4", "Ngày và giờ khám")
                val selectedDate = LocalDate.parse(selectedDateIso)
                BookingDateRow(today, selectedDate) { selectedDateIso = it.toString() }
                TextButton(onClick = { showDatePicker = true }) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Chọn ngày trên lịch")
                }
                if (showDatePicker) {
                    BookingDatePicker(
                        today = today,
                        selectedDate = selectedDate,
                        onSelectDate = { selectedDateIso = it.toString() },
                        onDismiss = { showDatePicker = false }
                    )
                }
                if (isLoadingSlots) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                when {
                    slotsError != null -> MedCareErrorState(
                        title = "Chưa tải được giờ khám",
                        message = slotsError.orEmpty(),
                        onRetry = { slotsReloadTick++ }
                    )
                    slots.isEmpty() && !isLoadingSlots && selectedDoctor != null -> Text(
                        "Ngày này không còn giờ khám. Hãy chọn ngày khác.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    else -> slots.groupBy { it.sessionLabel }.forEach { (session, sessionSlots) ->
                        Text(
                            session,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        sessionSlots.chunked(3).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { slot ->
                                    TimeSlotItem(
                                        slot = slot,
                                        selected = selectedSlotId == slot.slotId,
                                        onClick = { selectedSlotId = slot.slotId },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }

            FeeSummaryCard(
                patientName = patient.fullName,
                estimate = bhytEstimate,
                baseFee = selectedDoctor?.baseFeeMinor ?: ClinicSchedule.EXAM_FEE_VND
            )

            val chosenSlot = slots.firstOrNull { it.slotId == selectedSlotId && it.isAvailable }
            MedCareNotice(
                notice = submitError?.let { ActionNotice(it, isError = true) },
                onDismiss = { submitError = null }
            )
            MedCarePrimaryButton(
                text = chosenSlot?.let { "Đặt lịch ${it.timeRange}, ${ClinicSchedule.formatDate(selectedDateIso)}" }
                    ?: "Chọn khung giờ để đặt lịch",
                icon = Icons.Default.EventAvailable,
                enabled = !isSubmitting && chosenSlot != null && !isLoadingSlots && selectedDoctor != null,
                loading = isSubmitting,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val doctor = selectedDoctor
                    if (!isSubmitting && chosenSlot != null && doctor != null) {
                        submitError = null
                        isSubmitting = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                repo.bookAppointment(
                                    patientId = patient.id,
                                    requestingAccountId = requestingAccountId,
                                    doctorId = doctor.doctorId,
                                    dateIso = selectedDateIso,
                                    timeRange = chosenSlot.timeRange,
                                    symptoms = symptoms,
                                    useInsurance = useInsurance,
                                    xraySuggested = wantsXray && xraySigns.isNotEmpty()
                                )
                            }
                            isSubmitting = false
                            slotsReloadTick++
                            when (result) {
                                is BookingActionResult.Success -> {
                                    confirmedBooking = result.data
                                    symptoms = ""
                                    selectedSlotId = null
                                }
                                is BookingActionResult.Error -> submitError = result.message
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun FeeSummaryCard(patientName: String, estimate: BhytEstimate?, baseFee: Int) {
    MedCareCard(containerColor = MaterialTheme.medCareColors.surfaceSubtle) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp).animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Receipt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Chi phí khám tạm tính", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            FeeRow("Người khám", patientName)
            FeeRow("Giá khám", ClinicLabels.money(baseFee))
            if (estimate != null && estimate.discountMinor > 0) {
                FeeRow("BHYT chi trả ${estimate.coveragePercent}%", "- ${ClinicLabels.money(estimate.discountMinor)}")
            }
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Bạn trả", style = MaterialTheme.typography.titleMedium)
                Text(
                    ClinicLabels.money(estimate?.finalFeeMinor ?: baseFee),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            estimate?.let {
                Text(it.notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FeeRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StepSectionHeader(stepNumber: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(color = MaterialTheme.colorScheme.primary, shape = CircleShape, modifier = Modifier.size(24.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(stepNumber, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
}

/** Nền và chữ chuyển màu mượt khi được chọn. */
@Composable
private fun selectionColors(selected: Boolean): Pair<Color, Color> {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        label = "selectionContainer"
    )
    val content by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        label = "selectionContent"
    )
    return container to content
}

@Composable
private fun ExamTypeButton(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (container, content) = selectionColors(selected)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        selected = selected,
        onClick = onClick,
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 1.dp,
        interactionSource = interactionSource,
        modifier = modifier.pressScale(interactionSource)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun DoctorCard(doctor: DoctorBookingOption, rating: RatingSummary?, selected: Boolean, onClick: () -> Unit) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        label = "doctorContainer"
    )
    MedCareCard(
        onClick = onClick,
        containerColor = container,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.semantics { this.selected = selected }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.medCareColors.surfaceSubtle,
                contentColor = MaterialTheme.colorScheme.primary,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Person, contentDescription = null) }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(doctor.fullName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${doctor.specialty}, ${doctor.roomName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Default.Star, contentDescription = null,
                        tint = MaterialTheme.medCareColors.warning, modifier = Modifier.size(16.dp)
                    )
                    Text(rating.label(), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    ClinicLabels.money(doctor.baseFeeMinor),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Icon(
                if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** Đặt trước tối đa khoảng ba tháng. */
private const val BOOKING_WINDOW_DAYS = 90

@Composable
internal fun BookingDateRow(today: LocalDate, selectedDate: LocalDate, onSelectDate: (LocalDate) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(today, selectedDate) {
        val index = ChronoUnit.DAYS.between(today, selectedDate).toInt().coerceIn(0, BOOKING_WINDOW_DAYS - 1)
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
    }
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().testTag("booking-date-list"),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(count = BOOKING_WINDOW_DAYS, key = { it }) { index ->
            val date = today.plusDays(index.toLong())
            DateItem(
                date = date,
                selected = date == selectedDate,
                onClick = { onSelectDate(date) },
                modifier = Modifier.semantics { contentDescription = "Ngày $date" }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookingDatePicker(
    today: LocalDate,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val first = today.utcMillis()
    val last = today.plusDays(BOOKING_WINDOW_DAYS - 1L).utcMillis()
    val state = rememberDatePickerState(
        initialSelectedDateMillis = selectedDate.utcMillis(),
        yearRange = today.year..today.plusDays(BOOKING_WINDOW_DAYS - 1L).year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in first..last
        }
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedDateMillis != null,
                onClick = {
                    state.selectedDateMillis?.let { onSelectDate(LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L))) }
                    onDismiss()
                }
            ) { Text("Chọn") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } }
    ) { DatePicker(state = state) }
}

@Composable
private fun DateItem(date: LocalDate, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (container, content) = selectionColors(selected)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        selected = selected,
        onClick = onClick,
        color = container,
        contentColor = content,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 1.dp,
        interactionSource = interactionSource,
        modifier = modifier.pressScale(interactionSource, 0.94f)
    ) {
        Column(
            modifier = Modifier.widthIn(min = 60.dp).padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                if (date == LocalDate.now()) "Hôm nay" else ClinicSchedule.weekdayLabel(date),
                style = MaterialTheme.typography.labelSmall
            )
            Text("${date.dayOfMonth}/${date.monthValue}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TimeSlotItem(slot: BookingSlot, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val (container, content) = selectionColors(selected)
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = slot.isAvailable,
        color = if (slot.isAvailable) container else MaterialTheme.medCareColors.surfaceSubtle,
        contentColor = if (slot.isAvailable) content else MaterialTheme.colorScheme.outline,
        shape = MaterialTheme.shapes.small,
        shadowElevation = if (slot.isAvailable) 1.dp else 0.dp,
        interactionSource = interactionSource,
        modifier = modifier.pressScale(interactionSource, 0.95f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(slot.timeRange.substringBefore(" - "), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(slot.statusText, style = MaterialTheme.typography.labelSmall)
        }
    }
}
