package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Allergy
import com.example.medcare.data.Appointment
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientRecordOverview
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.sp
import com.example.medcare.data.DuplicatePatientGroup
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MergePatientResult
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientOperationResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPatientRecordsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {}
    repository: MedCareRepository? = null,
    requestingAccountId: Long = 2L, // Default Doctor account ID in sample data
    onProfileClick: () -> Unit = {}
) {
    var searchQuery by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) } // 0: Tất cả, 1: Có dị ứng, 2: Chờ khám
    var uiState by remember(accountId) { mutableStateOf<UiState<List<PatientRecordOverview>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewOverviews())
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val items = repository.getPatientOverviewsForDoctor(accountId)
                if (items.isEmpty()) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bệnh nhân",
                        message = "Chưa có bệnh nhân nào trong hệ thống."
                    )
                } else {
                    UiState.Success(items)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải danh sách hồ sơ",
                    message = "Đã xảy ra lỗi khi truy vấn dữ liệu bệnh nhân."
                )
            }
        }
    }

    var refreshTrigger by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var patientToEdit by remember { mutableStateOf<Patient?>(null) }
    var mergeGroupToConfirm by remember { mutableStateOf<DuplicatePatientGroup?>(null) }

    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val dbPatients = remember(searchQuery, refreshTrigger, repository) {
        repository?.searchPatients(searchQuery, requestingAccountId) ?: emptyList()
    }

    val duplicateGroups = remember(refreshTrigger, repository) {
        repository?.findPotentialDuplicates(requestingAccountId) ?: emptyList()
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Hồ Sơ Bệnh Nhân",
            roleBadge = "Bác sĩ",
            hasAlertNotifications = true,
            notificationContentDescription = "Thông báo khẩn cấp",
            onProfileClick = onProfileClick
        )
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
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("MedCare", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color(0xFF006194))
                        Surface(
                            color = Color(0xFF86F2E4),
                            shape = RoundedCornerShape(99.dp)
                        ) {
                            Text(
                                "Bác sĩ CKI",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF006F66),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text("Hồ Sơ Bệnh Nhân", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF3F4850))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showCreateDialog = true }) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "Tạo hồ sơ mới", tint = Color(0xFF006194))
                }
                IconButton(onClick = { }) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = "Thông báo khẩn cấp", tint = Color(0xFFBA1A1A))
                }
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ bệnh nhân...",
                onRetry = { reloadKey++ }
            ) { overviews ->
                MedCareSearchField(
            // Toast / Feedback Banners
            statusMessage?.let { msg ->
                Surface(
                    color = Color(0xFFE8F5E9),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFF2E7D32))
                        IconButton(onClick = { statusMessage = null }, modifier = Modifier.size(20.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color(0xFF2E7D32))
                        }
                    }
                }
            }

            errorMessage?.let { err ->
                Surface(
                    color = Color(0xFFFFEBEE),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(err, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Color(0xFFC62828))
                        IconButton(onClick = { errorMessage = null }, modifier = Modifier.size(20.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color(0xFFC62828))
                        }
                    }
                }
            }

            // Search & QR Scanner & Create Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Mã hồ sơ, SĐT hoặc họ tên...",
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

                val allergyCount = overviews.count { it.allergies.isNotEmpty() }
                val pendingCount = overviews.count { it.latestAppointment?.status == "CHO_KHAM" }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = overviews.size,
                        selected = selectedFilter == 0,
                        onClick = { selectedFilter = 0 }
                    )
                    MedCareFilterChip(
                        title = "Có dị ứng",
                        count = allergyCount,
                        selected = selectedFilter == 1,
                        isAlert = true,
                        onClick = { selectedFilter = 1 }
                    )
                    MedCareFilterChip(
                        title = "Chờ khám",
                        count = pendingCount,
                        selected = selectedFilter == 2,
                        onClick = { selectedFilter = 2 }
                    )
                }

                val q = searchQuery.trim().lowercase()
                val filtered = overviews.filter { item ->
                    val matchFilter = when (selectedFilter) {
                        1 -> item.allergies.isNotEmpty()
                        2 -> item.latestAppointment?.status == "CHO_KHAM"
                        else -> true
                    }
                    val matchSearch = q.isBlank() ||
                        item.patient.fullName.lowercase().contains(q) ||
                        item.patient.medicalRecordCode.lowercase().contains(q) ||
                        (item.patient.phone?.lowercase()?.contains(q) == true)
                    matchFilter && matchSearch
                }

                if (filtered.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không tìm thấy bệnh nhân",
                        message = "Không có hồ sơ nào khớp với điều kiện tìm kiếm hiện tại.",
                        icon = Icons.Default.SearchOff,
                        actionLabel = "Xóa bộ lọc",
                        onAction = {
                            searchQuery = ""
                            selectedFilter = 0
                        }
                    )
                } else {
                    filtered.forEach { overview ->
                        DoctorPatientOverviewCard(
                            overview = overview,
                            onOpenEmr = { onOpenPatientExam(overview.patient.id) }
                        )
                    }
                }
            }
            // Quick Status Filter Pills
            val doctorFilterScrollState = rememberScrollState()
            Row(
                modifier = Modifier.horizontalScroll(doctorFilterScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val totalCount = if (repository != null) dbPatients.size else 1248
                DoctorFilterChip(title = "Tất cả ($totalCount)", selected = selectedFilter == 0, onClick = { selectedFilter = 0 })
                DoctorFilterChip(title = "Nội trú (42)", selected = selectedFilter == 1, onClick = { selectedFilter = 1 })
                DoctorFilterChip(title = "Ngoại trú (118)", selected = selectedFilter == 2, onClick = { selectedFilter = 2 })
                DoctorFilterChip(title = "Cấp cứu (5)", selected = selectedFilter == 3, onClick = { selectedFilter = 3 }, isAlert = true)
            }

            // Triage Alert Banner: Duplicate Data (Dynamic from DB or static sample)
            val firstDupGroup = duplicateGroups.firstOrNull()
            if (firstDupGroup != null) {
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE0B2)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE65100)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    firstDupGroup.patients.size.toString(),
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                            Column {
                                Text("Phát hiện trùng khớp dữ liệu", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF2A1700))
                                Text(
                                    "${firstDupGroup.reason} (${firstDupGroup.patients.joinToString { it.medicalRecordCode }})",
                                    fontSize = 11.sp,
                                    color = Color(0xFF3F4850)
                                )
                            }
                        }
                        Button(
                            onClick = { mergeGroupToConfirm = firstDupGroup },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF825100)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Gộp ngay", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (repository == null) {
                // Static preview banner when repository is null
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFE0B2)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE65100)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("2", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Column {
                                Text("Phát hiện trùng khớp dữ liệu", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF2A1700))
                                Text("CCCD 079084001234 khớp với 2 hồ sơ số hiệu BN-2024-0891 và BN-2022-1102.", fontSize = 11.sp, color = Color(0xFF3F4850))
                            }
                        }
                        Button(
                            onClick = { },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF825100)),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("Gộp ngay", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Display DB Patients or Sample Patients
            if (repository != null) {
                if (dbPatients.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Không tìm thấy hồ sơ bệnh nhân phù hợp", fontSize = 14.sp, color = Color(0xFF707881))
                    }
                } else {
                    dbPatients.forEach { patient ->
                        DoctorPatientCard(
                            name = patient.fullName,
                            ageGender = "${patient.dateOfBirth ?: "Chưa rõ DOB"} · ${patient.gender ?: "Chưa rõ giới tính"}",
                            id = patient.medicalRecordCode,
                            status = "Đã lưu hồ sơ",
                            statusColor = Color(0xFF006194),
                            statusBg = Color(0xFFEAEDFF),
                            cccd = patient.identityCard?.let { "CCCD: $it" },
                            extraNote = patient.phone?.let { "SĐT: $it" } ?: patient.address?.let { "Đ/c: $it" },
                            actionLabel = "Xem EMR",
                            onEditClick = { patientToEdit = patient }
                        )
                    }
                }
            } else {
                // Static preview patient cards
                DoctorPatientCard(
                    name = "Trần Văn An",
                    ageGender = "54t · Nam",
                    id = "BN-2024-0891",
                    status = "Chờ khám · P.204",
                    statusColor = Color(0xFF006194),
                    statusBg = Color(0xFFEAEDFF),
                    cccd = "CCCD: 079084001234",
                    allergy = "DỊ ỨNG: Penicillin, Thuốc kháng viêm NSAIDs",
                    bhyt = "BHYT: GD4791029381xxx (Đúng tuyến 100%)",
                    extraNote = "Đã nạp viện phí",
                    actionLabel = "Xem EMR"
                )

                DoctorPatientCard(
                    name = "Lê Thị Mai",
                    ageGender = "32t · Nữ",
                    id = "BN-2024-0902",
                    status = "Có kết quả CLS",
                    statusColor = Color(0xFF006A61),
                    statusBg = Color(0xFF86F2E4),
                    cccd = "CCCD: 079192005678",
                    history = "TIỀN SỬ: Hen phế quản, Đái tháo đường Type 2",
                    clsInfo = "CLS: X-quang phổi thẳng & Xét nghiệm HbA1c",
                    doctorName = "Bs. Trịnh Thu Hà",
                    actionLabel = "Xem kết quả CLS"
                )

                DoctorPatientCard(
                    name = "Nguyễn Hoàng Quân",
                    ageGender = "8t · Nam",
                    id = "BN-2024-0915",
                    status = "Tái khám 14:30",
                    statusColor = Color(0xFF131B2E),
                    statusBg = Color(0xFFEAEDFF),
                    bhytInfo = "BHYT TE <6t chuyển diện",
                    deptInfo = "Khoa Nhi · Khám định kỳ Hô hấp",
                    checkinStatus = "Đã check-in",
                    actionLabel = "Chuẩn bị khám",
                    isActionPrimary = true
                )
            }
        }
    }

    // Dialog Create Patient
    if (showCreateDialog) {
        PatientFormDialog(
            title = "Tạo hồ sơ bệnh nhân mới",
            initialName = "",
            initialCccd = "",
            initialDob = "",
            initialGender = "Nam",
            initialPhone = "",
            initialAddress = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, cccd, dob, gender, phone, address ->
                showCreateDialog = false
                if (repository != null) {
                    val result = repository.createPatient(
                        requestingAccountId = requestingAccountId,
                        fullName = name,
                        identityCard = cccd,
                        dateOfBirth = dob,
                        gender = gender,
                        phone = phone,
                        address = address
                    )
                    when (result) {
                        is PatientOperationResult.Success -> {
                            statusMessage = "Đã tạo hồ sơ bệnh nhân mới: ${result.patient.fullName} (${result.patient.medicalRecordCode})"
                            errorMessage = null
                            refreshTrigger++
                        }
                        is PatientOperationResult.Error -> {
                            errorMessage = result.message
                        }
                    }
                }
            }
        )
    }

    // Dialog Edit Patient
    patientToEdit?.let { patient ->
        PatientFormDialog(
            title = "Chỉnh sửa thông tin bệnh nhân",
            initialName = patient.fullName,
            initialCccd = patient.identityCard ?: "",
            initialDob = patient.dateOfBirth ?: "",
            initialGender = patient.gender ?: "Nam",
            initialPhone = patient.phone ?: "",
            initialAddress = patient.address ?: "",
            onDismiss = { patientToEdit = null },
            onConfirm = { name, cccd, dob, gender, phone, address ->
                patientToEdit = null
                if (repository != null) {
                    val result = repository.updatePatient(
                        requestingAccountId = requestingAccountId,
                        patientId = patient.id,
                        fullName = name,
                        identityCard = cccd,
                        dateOfBirth = dob,
                        gender = gender,
                        phone = phone,
                        address = address
                    )
                    when (result) {
                        is PatientOperationResult.Success -> {
                            statusMessage = "Cập nhật thành công hồ sơ ${result.patient.fullName}"
                            errorMessage = null
                            refreshTrigger++
                        }
                        is PatientOperationResult.Error -> {
                            errorMessage = result.message
                        }
                    }
                }
            }
        )
    }

    // Dialog Merge Confirmation
    mergeGroupToConfirm?.let { group ->
        MergePatientDialog(
            group = group,
            onDismiss = { mergeGroupToConfirm = null },
            onConfirmMerge = { primaryId, duplicateId ->
                mergeGroupToConfirm = null
                if (repository != null) {
                    val result = repository.mergePatientRecords(
                        requestingAccountId = requestingAccountId,
                        primaryPatientId = primaryId,
                        duplicatePatientId = duplicateId
                    )
                    when (result) {
                        is MergePatientResult.Success -> {
                            statusMessage = "Gộp hồ sơ thành công! Dữ liệu lịch sử đã chuyển sang hồ sơ chính (ID: $primaryId)."
                            errorMessage = null
                            refreshTrigger++
                        }
                        is MergePatientResult.Error -> {
                            errorMessage = result.message
                        }
                    }
                }
            }
        )
    }
}

@Composable
fun PatientFormDialog(
    title: String,
    initialName: String,
    initialCccd: String,
    initialDob: String,
    initialGender: String,
    initialPhone: String,
    initialAddress: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, cccd: String, dob: String, gender: String, phone: String, address: String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var cccd by remember { mutableStateOf(initialCccd) }
    var dob by remember { mutableStateOf(initialDob) }
    var gender by remember { mutableStateOf(initialGender) }
    var phone by remember { mutableStateOf(initialPhone) }
    var address by remember { mutableStateOf(initialAddress) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Họ và tên *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = cccd,
                    onValueChange = { cccd = it },
                    label = { Text("Số CCCD / Định danh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dob,
                        onValueChange = { dob = it },
                        label = { Text("Ngày sinh (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = gender,
                        onValueChange = { gender = it },
                        label = { Text("Giới tính") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Số điện thoại") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Địa chỉ liên hệ") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, cccd, dob, gender, phone, address) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
            ) {
                Text("Lưu hồ sơ")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
fun MergePatientDialog(
    group: DuplicatePatientGroup,
    onDismiss: () -> Unit,
    onConfirmMerge: (primaryId: Long, duplicateId: Long) -> Unit
) {
    if (group.patients.size < 2) return

    var primaryIndex by remember { mutableIntStateOf(0) }
    var duplicateIndex by remember { mutableIntStateOf(1) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Xác nhận gộp hồ sơ trùng", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF825100))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = Color(0xFFFFE0B2),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Lý do phát hiện: ${group.reason}\nChọn hồ sơ chính (giữ lại) và hồ sơ trùng (sẽ bị gộp). Tất cả lịch sử khám, đơn thuốc, CLS sẽ chuyển sang hồ sơ chính.",
                        fontSize = 12.sp,
                        color = Color(0xFF2A1700),
                        modifier = Modifier.padding(8.dp)
                    )
                }

                Text("1. Chọn Hồ Sơ Chính (Giữ lại):", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                group.patients.forEachIndexed { idx, p ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        RadioButton(
                            selected = (primaryIndex == idx),
                            onClick = {
                                primaryIndex = idx
                                if (duplicateIndex == idx) {
                                    duplicateIndex = (idx + 1) % group.patients.size
                                }
                            }
                        )
                        Column {
                            Text("${p.fullName} (${p.medicalRecordCode})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("CCCD: ${p.identityCard ?: "Chưa có"} | Ngày sinh: ${p.dateOfBirth ?: "N/A"}", fontSize = 11.sp, color = Color(0xFF707881))
                        }
                    }
                }

                HorizontalDivider()

                Text("2. Chọn Hồ Sơ Trùng (Gộp & Xóa):", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                group.patients.forEachIndexed { idx, p ->
                    if (idx != primaryIndex) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            RadioButton(
                                selected = (duplicateIndex == idx),
                                onClick = { duplicateIndex = idx }
                            )
                            Column {
                                Text("${p.fullName} (${p.medicalRecordCode})", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                Text("CCCD: ${p.identityCard ?: "Chưa có"} | Ngày sinh: ${p.dateOfBirth ?: "N/A"}", fontSize = 11.sp, color = Color(0xFF707881))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val primaryId = group.patients[primaryIndex].id
                    val duplicateId = group.patients[duplicateIndex].id
                    onConfirmMerge(primaryId, duplicateId)
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF825100))
            ) {
                Text("Xác nhận gộp")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Hủy")
            }
        }
    )
}

@Composable
fun DoctorFilterChip(title: String, selected: Boolean, onClick: () -> Unit, isAlert: Boolean = false) {
    Surface(
        onClick = onClick,
        color = if (selected) Color(0xFF006194) else if (isAlert) Color(0xFFFFDAD6) else Color(0xFFF2F3FF),
        shape = RoundedCornerShape(99.dp),
        shadowElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isAlert) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFBA1A1A))
                )
            }
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color.White else if (isAlert) Color(0xFF93000A) else Color(0xFF3F4850),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DoctorPatientOverviewCard(
    overview: PatientRecordOverview,
    onOpenEmr: () -> Unit
fun DoctorPatientCard(
    name: String,
    ageGender: String,
    id: String,
    status: String,
    statusColor: Color,
    statusBg: Color,
    cccd: String? = null,
    allergy: String? = null,
    bhyt: String? = null,
    extraNote: String? = null,
    history: String? = null,
    clsInfo: String? = null,
    doctorName: String? = null,
    bhytInfo: String? = null,
    deptInfo: String? = null,
    checkinStatus: String? = null,
    actionLabel: String,
    isActionPrimary: Boolean = false,
    onEditClick: (() -> Unit)? = null
) {
    val patient = overview.patient
    val statusText = overview.latestAppointment?.status ?: "ĐANG THEO DÕI"

    MedCareCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = CircleShape,
                        modifier = Modifier.size(46.dp)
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
                            text = patient.fullName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${patient.medicalRecordCode} • ${patient.gender ?: "-"} • ${patient.dateOfBirth ?: "-"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                MedCareStatusBadge(
                    text = statusText,
                    containerColor = MaterialTheme.medCareColors.infoContainer,
                    contentColor = MaterialTheme.medCareColors.onInfoContainer
                )
            }

            if (overview.allergies.isNotEmpty()) {
                val allergySummary = overview.allergies.joinToString(", ") {
                    "${it.substance} (${it.severity})"
                }
                MedCareAlertBanner(
                    icon = Icons.Default.Warning,
                    title = "CẢNH BÁO DỊ ỨNG",
                    message = allergySummary
                )
            }

            if (overview.latestAppointment != null) {
                Text(
                    text = "Lịch hẹn: ${overview.latestAppointment.time.replace("T", " ")} • ${overview.latestAppointment.reason ?: ""}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val latestDiagnosis = overview.latestEncounter?.diagnosis
            if (!latestDiagnosis.isNullOrBlank()) {
                Text(
                    text = "Chẩn đoán gần nhất: $latestDiagnosis",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            MedCarePrimaryButton(
                text = "Mở EMR & Khám bệnh",
                icon = Icons.Default.Visibility,
                onClick = onOpenEmr,
                modifier = Modifier.fillMaxWidth()
            )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { onEditClick?.invoke() },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF2F3FF))
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Chỉnh sửa", tint = Color(0xFF3F4850), modifier = Modifier.size(16.dp))
                    }
                    IconButton(
                        onClick = { },
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF2F3FF))
                    ) {
                        Icon(Icons.Default.Archive, contentDescription = "Lưu trữ", tint = Color(0xFF3F4850), modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

private fun previewOverviews() = listOf(
    PatientRecordOverview(
        patient = Patient(1L, 1L, "MR-DEMO-001", "Nguyễn Minh An", "1995-04-18", "Nữ", "0900000001", null),
        allergies = listOf(Allergy(1L, 1L, "Penicillin", "Phát ban", "Cao")),
        latestAppointment = Appointment(1L, "APT-DEMO-001", 1L, 1L, "2026-12-08T09:00:00", "DA_XAC_NHAN", "Khám định kỳ"),
        latestEncounter = null
    )
)

@Preview(showBackground = true)
@Composable
fun DoctorPatientRecordsScreenPreview() {
    MedCareTheme {
        DoctorPatientRecordsScreen()
    }
}
