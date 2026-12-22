package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import com.example.medcare.ui.components.NotificationIconButton
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.medcare.data.DuplicatePatientGroup
import com.example.medcare.data.EncounterType
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MergePatientResult
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientAccountOption
import com.example.medcare.data.PatientOperationResult
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DoctorPatientRecordsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    recordsRefreshKey: Int = 0,
    notificationCount: Int = 0,
    onProfileClick: () -> Unit = {},
    onNotificationClick: (() -> Unit)? = null,
    onOpenPatientExam: (Long) -> Unit = {}
) {
    val requestingAccountId = accountId
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableStateOf(0) } // 0: Tất cả, 1: Nội trú, 2: Ngoại trú, 3: Cấp cứu

    var refreshTrigger by remember(accountId) { mutableIntStateOf(0) }
    var showCreateDialog by remember(accountId) { mutableStateOf(false) }
    var showPatientAccountPicker by remember(accountId) { mutableStateOf(false) }
    var patientAccounts by remember(accountId) { mutableStateOf<List<PatientAccountOption>>(emptyList()) }
    var patientAccountsLoading by remember(accountId) { mutableStateOf(false) }
    var patientAccountsError by remember(accountId) { mutableStateOf<String?>(null) }
    var accountForNewPatient by remember(accountId) { mutableStateOf<PatientAccountOption?>(null) }
    var patientToEdit by remember(accountId) { mutableStateOf<Patient?>(null) }
    var patientToDelete by remember(accountId) { mutableStateOf<Patient?>(null) }
    var mergeGroupToConfirm by remember(accountId) { mutableStateOf<DuplicatePatientGroup?>(null) }

    var statusMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var errorMessage by remember(accountId) { mutableStateOf<String?>(null) }
    var showQrScanner by remember(accountId) { mutableStateOf(false) }
    var isCheckingIn by remember(accountId) { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScanner = true
        } else {
            errorMessage = "Cần cấp quyền camera để quét mã QR check-in."
        }
    }

    val dbPatients = remember(searchQuery, refreshTrigger, recordsRefreshKey, repository) {
        repository?.searchPatients(searchQuery, requestingAccountId) ?: emptyList()
    }
    val selectedEncounterType = EncounterType.entries.getOrNull(selectedFilter - 1)
    val visibleDbPatients = remember(
        dbPatients,
        searchQuery,
        refreshTrigger,
        recordsRefreshKey,
        selectedEncounterType,
        repository
    ) {
        if (selectedEncounterType == null) {
            dbPatients
        } else {
            repository?.searchPatients(searchQuery, requestingAccountId, selectedEncounterType)
                ?: emptyList()
        }
    }

    val duplicateGroups = remember(refreshTrigger, repository) {
        repository?.findPotentialDuplicates(requestingAccountId) ?: emptyList()
    }

    val scrollState = rememberScrollState()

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
                Surface(
                    color = Color(0xFF006194),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.LocalHospital,
                            contentDescription = "MedCare",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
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
                IconButton(
                    enabled = repository != null && accountId > 0L,
                    onClick = {
                        val activeRepository = repository
                        if (activeRepository != null && accountId > 0L) {
                            showPatientAccountPicker = true
                            patientAccounts = emptyList()
                            patientAccountsError = null
                            errorMessage = null
                            patientAccountsLoading = true
                            scope.launch {
                                try {
                                    patientAccounts = withContext(Dispatchers.IO) {
                                        activeRepository.getPatientAccountOptionsForDoctor(accountId)
                                    }
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    patientAccountsError = exception.message?.takeIf { it.isNotBlank() }
                                        ?: "Không thể tải danh sách tài khoản bệnh nhân."
                                } finally {
                                    patientAccountsLoading = false
                                }
                            }
                        }
                    }
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = "Chọn tài khoản bệnh nhân", tint = Color(0xFF006194))
                }
                NotificationIconButton(
                    onClick = { onNotificationClick?.invoke() },
                    unreadCount = notificationCount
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
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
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
                    placeholder = { Text("Mã BN, CCCD, SĐT hoặc họ tên...", fontSize = 14.sp, color = Color(0xFF707881)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = Color(0xFF707881)) },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = Color.White,
                        focusedContainerColor = Color.White,
                        unfocusedBorderColor = Color.Transparent,
                        focusedBorderColor = Color(0xFF006194)
                    ),
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = {
                        if (isCheckingIn) return@Surface
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            showQrScanner = true
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    color = Color.White,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(48.dp),
                    shadowElevation = 1.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Quét mã QR", tint = Color(0xFF006194))
                    }
                }
            }

            // Quick Status Filter Pills
            val doctorFilterScrollState = rememberScrollState()
            Row(
                modifier = Modifier.horizontalScroll(doctorFilterScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val totalCount = if (repository != null) dbPatients.size else 3
                DoctorFilterChip(title = "Tất cả ($totalCount)", selected = selectedFilter == 0, onClick = { selectedFilter = 0 })
                DoctorFilterChip(title = "Nội trú", selected = selectedFilter == 1, onClick = { selectedFilter = 1 })
                DoctorFilterChip(title = "Ngoại trú", selected = selectedFilter == 2, onClick = { selectedFilter = 2 })
                DoctorFilterChip(title = "Cấp cứu", selected = selectedFilter == 3, onClick = { selectedFilter = 3 }, isAlert = true)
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
                if (visibleDbPatients.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Không tìm thấy hồ sơ bệnh nhân phù hợp", fontSize = 14.sp, color = Color(0xFF707881))
                    }
                } else {
                    visibleDbPatients.forEach { patient ->
                        DoctorPatientCard(
                            name = patient.fullName,
                            ageGender = "${patient.dateOfBirth ?: "Chưa rõ DOB"} · ${patient.gender ?: "Chưa rõ giới tính"}",
                            id = patient.medicalRecordCode,
                            status = "Đã lưu hồ sơ",
                            statusColor = Color(0xFF006194),
                            statusBg = Color(0xFFEAEDFF),
                            cccd = patient.identityCard?.let { "CCCD: $it" },
                            extraNote = patient.phone?.let { "SĐT: $it" } ?: patient.address?.let { "Đ/c: $it" },
                            actionLabel = "Xem hồ sơ bệnh án",
                            onActionClick = { onOpenPatientExam(patient.id) },
                            onEditClick = { patientToEdit = patient },
                            onDeleteClick = { patientToDelete = patient }
                        )
                    }
                }
            } else if (selectedFilter != 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Không có dữ liệu phân loại cho hồ sơ mẫu", fontSize = 14.sp, color = Color(0xFF707881))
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
                    actionLabel = "Xem hồ sơ bệnh án"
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

    if (showPatientAccountPicker) {
        PatientAccountPickerDialog(
            accounts = patientAccounts,
            isLoading = patientAccountsLoading,
            errorMessage = patientAccountsError,
            onDismiss = { showPatientAccountPicker = false },
            onSelect = { accountOption ->
                showPatientAccountPicker = false
                val existingPatient = accountOption.patient
                if (existingPatient != null) {
                    patientToEdit = existingPatient
                    statusMessage = "Tài khoản đã có hồ sơ bệnh nhân: ${existingPatient.fullName}"
                } else {
                    accountForNewPatient = accountOption
                    showCreateDialog = true
                }
            }
        )
    }

    val selectedAccount = accountForNewPatient
    if (showCreateDialog && selectedAccount != null) {
        PatientFormDialog(
            title = "Liên kết hồ sơ với tài khoản bệnh nhân",
            initialName = selectedAccount.displayName,
            initialCccd = "",
            initialDob = "",
            initialGender = "Nam",
            initialPhone = "",
            initialAddress = "",
            linkedAccountLabel = "Tài khoản hiện có: @${selectedAccount.username}",
            onDismiss = {
                showCreateDialog = false
                accountForNewPatient = null
            },
            onConfirm = { name, cccd, dob, gender, phone, address ->
                showCreateDialog = false
                accountForNewPatient = null
                val result = repository?.createPatientForAccount(
                    requestingAccountId = requestingAccountId,
                    patientAccountId = selectedAccount.accountId,
                    fullName = name,
                    identityCard = cccd,
                    dateOfBirth = dob,
                    gender = gender,
                    phone = phone,
                    address = address
                ) ?: PatientOperationResult.Error("Kho dữ liệu chưa sẵn sàng.")
                when (result) {
                    is PatientOperationResult.Success -> {
                        statusMessage = "Đã liên kết hồ sơ ${result.patient.fullName} với tài khoản @${selectedAccount.username}."
                        errorMessage = null
                        refreshTrigger++
                    }
                    is PatientOperationResult.Error -> {
                        errorMessage = result.message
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

    if (showQrScanner) {
        QrCheckInScannerDialog(
            isCheckingIn = isCheckingIn,
            onDismiss = {
                if (!isCheckingIn) showQrScanner = false
            },
            onQrPayload = { qrPayload ->
                scope.launch {
                    isCheckingIn = true
                    errorMessage = null
                    statusMessage = null
                    try {
                        val result = withContext(Dispatchers.IO) {
                            BookingCheckInRepository(context).checkInWithQr(
                                qrPayload = qrPayload,
                                requestingAccountId = requestingAccountId
                            )
                        }
                        when (result) {
                            is BookingActionResult.Success -> {
                                statusMessage = result.message
                                errorMessage = null
                            }
                            is BookingActionResult.Error -> {
                                errorMessage = result.message
                                statusMessage = null
                            }
                        }
                    } catch (exception: Exception) {
                        errorMessage = exception.message
                            ?: "Không thể hoàn tất QR check-in. Vui lòng thử lại."
                    } finally {
                        isCheckingIn = false
                        showQrScanner = false
                        refreshTrigger++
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

    patientToDelete?.let { patient ->
        DeletePatientPasswordDialog(
            patient = patient,
            onDismiss = { patientToDelete = null },
            onConfirmDelete = { doctorPassword ->
                patientToDelete = null
                if (repository != null) {
                    val result = repository.deletePatientWithPasswordCheck(
                        requestingAccountId = requestingAccountId,
                        patientId = patient.id,
                        doctorPassword = doctorPassword
                    )
                    when (result) {
                        is PatientOperationResult.Success -> {
                            statusMessage = "Đã xóa thành công hồ sơ bệnh nhân ${result.patient.fullName}"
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
    linkedAccountLabel: String? = null,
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
                linkedAccountLabel?.let {
                    Text(
                        text = it,
                        color = Color(0xFF006194),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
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
fun PatientAccountPickerDialog(
    accounts: List<PatientAccountOption>,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSelect: (PatientAccountOption) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Chọn tài khoản bệnh nhân", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        color = Color(0xFF006194)
                    )
                }
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
                if (!isLoading && errorMessage == null && accounts.isEmpty()) {
                    Text(
                        "Không tìm thấy tài khoản bệnh nhân hiện có.",
                        color = Color(0xFF707881),
                        fontSize = 14.sp
                    )
                }
                accounts.forEach { account ->
                    Button(
                        onClick = { onSelect(account) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEAEDFF))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                account.displayName,
                                color = Color(0xFF131B2E),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "@${account.username} · " +
                                    if (account.patient == null) "Chưa có hồ sơ — tạo hồ sơ liên kết"
                                    else "Đã có hồ sơ — mở hồ sơ hiện tại",
                                color = Color(0xFF44515E),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Đóng")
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
fun DeletePatientPasswordDialog(
    patient: Patient,
    onDismiss: () -> Unit,
    onConfirmDelete: (doctorPassword: String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFBA1A1A))
                Text("Xác nhận xóa hồ sơ bệnh nhân", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFFBA1A1A))
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Bạn có chắc chắn muốn xóa hồ sơ bệnh nhân ${patient.fullName} (${patient.medicalRecordCode})? Thao tác này yêu cầu nhập đúng Mật khẩu Bác sĩ.",
                    fontSize = 13.sp,
                    color = Color(0xFF3F4850)
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Mật khẩu xác nhận Bác sĩ *") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff, contentDescription = null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmDelete(password) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFBA1A1A))
            ) {
                Text("Xóa vĩnh viễn")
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
        shadowElevation = 1.dp,
        modifier = Modifier.defaultMinSize(minHeight = 40.dp)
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
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else if (isAlert) Color(0xFF93000A) else Color(0xFF3F4850),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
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
    onActionClick: (() -> Unit)? = null,
    onEditClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFE2E7FF)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = Color(0xFF006194))
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        name,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF131B2E),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "($ageGender)",
                        fontSize = 13.sp,
                        color = Color(0xFF3F4850),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                id,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF006194),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (bhytInfo != null) {
                                Text(
                                    bhytInfo,
                                    fontSize = 13.sp,
                                    color = Color(0xFF3F4850),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            color = statusBg,
                            shape = RoundedCornerShape(99.dp)
                        ) {
                            Text(
                                status,
                                color = statusColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (cccd != null) {
                Text(cccd, fontSize = 13.sp, color = Color(0xFF3F4850))
            }

            if (allergy != null) {
                Surface(
                    color = Color(0xFFFFDAD6),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFBA1A1A), modifier = Modifier.size(16.dp))
                        Text(allergy, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF93000A))
                    }
                }
            }

            if (history != null) {
                Surface(
                    color = Color(0xFFFFE0B2),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.MedicalInformation, contentDescription = null, tint = Color(0xFF825100), modifier = Modifier.size(16.dp))
                        Text(history, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2A1700))
                    }
                }
            }

            if (bhyt != null) {
                Text(bhyt, fontSize = 13.sp, color = Color(0xFF3F4850))
            }

            if (extraNote != null) {
                Text(extraNote, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF006A61))
            }

            if (clsInfo != null && doctorName != null) {
                Column {
                    Text(clsInfo, fontSize = 13.sp, color = Color(0xFF3F4850))
                    Text(doctorName, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                }
            }

            if (deptInfo != null && checkinStatus != null) {
                Surface(
                    color = Color(0xFFEAEDFF),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(deptInfo, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
                        Text(checkinStatus, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFE2E7FF))

            // Footer Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { onActionClick?.invoke() },
                    colors = ButtonDefaults.buttonColors(containerColor = if (isActionPrimary) Color(0xFF006194) else Color(0xFF006A61)),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = if (isActionPrimary) Icons.Default.EventAvailable else Icons.Default.Visibility,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(actionLabel, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = { onEditClick?.invoke() },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFFF2F3FF))
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Chỉnh sửa", tint = Color(0xFF3F4850), modifier = Modifier.size(16.dp))
                    }
                    onDeleteClick?.let { onClick ->
                        IconButton(
                            onClick = onClick,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFFFDAD6))
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Xóa hồ sơ", tint = Color(0xFFBA1A1A), modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(
                        onClick = { },
                        modifier = Modifier
                            .size(48.dp)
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

@Preview(showBackground = true)
@Composable
fun DoctorPatientRecordsScreenPreview() {
    DoctorPatientRecordsScreen()
}
