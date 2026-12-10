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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medcare.data.DuplicatePatientGroup
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MergePatientResult
import com.example.medcare.data.Patient
import com.example.medcare.data.PatientOperationResult
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.theme.MedCareTheme

@Composable
fun DoctorPatientRecordsScreen(
    accountId: Long = -1L,
    requestingAccountId: Long = 2L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onOpenPatientExam: (Long) -> Unit = {}
) {
    val activeAccountId = if (accountId > 0L) accountId else requestingAccountId

    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableIntStateOf(0) } // 0: Tất cả, 1: Nội trú, 2: Ngoại trú, 3: Cấp cứu

    var refreshTrigger by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var patientToEdit by remember { mutableStateOf<Patient?>(null) }
    var mergeGroupToConfirm by remember { mutableStateOf<DuplicatePatientGroup?>(null) }

    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val dbPatients = remember(searchQuery, refreshTrigger, repository) {
        repository?.searchPatients(searchQuery, activeAccountId) ?: emptyList()
    }

    val duplicateGroups = remember(refreshTrigger, repository) {
        repository?.findPotentialDuplicates(activeAccountId) ?: emptyList()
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

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Feedback Banners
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

            // Search & Action Button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    MedCareSearchField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Mã BN, CCCD, SĐT hoặc họ tên..."
                    )
                }
                Surface(
                    onClick = { showCreateDialog = true },
                    color = MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PersonAdd, contentDescription = "Tạo hồ sơ mới", tint = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }

            // Filter Chips
            val doctorFilterScrollState = rememberScrollState()
            Row(
                modifier = Modifier.horizontalScroll(doctorFilterScrollState),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val totalCount = if (repository != null) dbPatients.size else 3
                MedCareFilterChip(title = "Tất cả", count = totalCount, selected = selectedFilter == 0, onClick = { selectedFilter = 0 })
                MedCareFilterChip(title = "Nội trú", count = 42, selected = selectedFilter == 1, onClick = { selectedFilter = 1 })
                MedCareFilterChip(title = "Ngoại trú", count = 118, selected = selectedFilter == 2, onClick = { selectedFilter = 2 })
                MedCareFilterChip(title = "Cấp cứu", count = 5, selected = selectedFilter == 3, isAlert = true, onClick = { selectedFilter = 3 })
            }

            // Triage Alert Banner: Duplicate Data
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
            }

            // Patients List
            if (repository != null) {
                if (dbPatients.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Không tìm thấy hồ sơ bệnh nhân phù hợp", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    dbPatients.forEach { patient ->
                        DoctorPatientOverviewCard(
                            patient = patient,
                            onOpenEmr = { onOpenPatientExam(patient.id) },
                            onEditClick = { patientToEdit = patient }
                        )
                    }
                }
            } else {
                // Static Preview Patients
                previewPatients().forEach { patient ->
                    DoctorPatientOverviewCard(
                        patient = patient,
                        onOpenEmr = { onOpenPatientExam(patient.id) },
                        onEditClick = { patientToEdit = patient }
                    )
                }
            }
        }
    }

    // Create Patient Dialog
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
                        requestingAccountId = activeAccountId,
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

    // Edit Patient Dialog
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
                        requestingAccountId = activeAccountId,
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

    // Merge Confirmation Dialog
    mergeGroupToConfirm?.let { group ->
        MergePatientDialog(
            group = group,
            onDismiss = { mergeGroupToConfirm = null },
            onConfirmMerge = { primaryId, duplicateId ->
                mergeGroupToConfirm = null
                if (repository != null) {
                    val result = repository.mergePatientRecords(
                        requestingAccountId = activeAccountId,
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
private fun DoctorPatientOverviewCard(
    patient: Patient,
    onOpenEmr: () -> Unit,
    onEditClick: (() -> Unit)? = null
) {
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
                    text = "HỒ SƠ KHÁM",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            patient.identityCard?.let { cccd ->
                Text("CCCD: $cccd", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            patient.phone?.let { phone ->
                Text("SĐT: $phone", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    MedCarePrimaryButton(
                        text = "Mở EMR & Khám bệnh",
                        icon = Icons.Default.Visibility,
                        onClick = onOpenEmr,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = { onEditClick?.invoke() },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Chỉnh sửa", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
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
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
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

private fun previewPatients() = listOf(
    Patient(1L, 1L, "MR-DEMO-001", "Nguyễn Minh An", "079084001234", "1995-04-18", "Nữ", "0900000001", "123 Hư cấu, Quận 1"),
    Patient(2L, 2L, "MR-DEMO-002", "Trần Gia Bảo", "079192005678", "1988-09-22", "Nam", "0900000002", "456 Hư cấu, Quận 3")
)

@Preview(showBackground = true)
@Composable
fun DoctorPatientRecordsScreenPreview() {
    MedCareTheme {
        DoctorPatientRecordsScreen()
    }
}
