package com.example.medcare.ui.doctor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.medcare.data.Allergy
import com.example.medcare.data.Medicine
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.Prescription
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DoctorPrescriptionData(
    val patient: Patient,
    val allergies: List<Allergy>,
    val prescriptions: List<Prescription>
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DoctorPrescriptionScreen(
    accountId: Long = -1L,
    selectedPatientId: Long? = null,
    repository: MedCareRepository? = null,
    notificationCount: Int = 0,
    onProfileClick: () -> Unit = {},
    onNotificationClick: (() -> Unit)? = null
) {
    var drugSearch by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) }
    var uiState by remember(accountId, selectedPatientId) { mutableStateOf<UiState<DoctorPrescriptionData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showAddRxDialog by remember(accountId) { mutableStateOf(false) }
    var editingPrescription by remember(accountId) { mutableStateOf<Prescription?>(null) }
    var prescriptionToDelete by remember(accountId) { mutableStateOf<Prescription?>(null) }
    var medicineInput by remember(accountId) { mutableStateOf("") }
    var medicineSearchInput by remember(accountId) { mutableStateOf("") }
    var selectedMedicine by remember(accountId) { mutableStateOf<Medicine?>(null) }
    var medicines by remember(accountId) { mutableStateOf<List<Medicine>>(emptyList()) }
    var dosageInput by remember(accountId) { mutableStateOf("") }
    var instructionsInput by remember(accountId) { mutableStateOf("") }
    var allergyWarning by remember(accountId) { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, selectedPatientId, reloadKey) {
        if (repository == null || accountId < 0L) {
            medicines = demoMedicines()
            uiState = UiState.Success(
                DoctorPrescriptionData(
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
                    allergies = listOf(Allergy(1L, 1L, "Penicillin", "Phát ban", "Cao")),
                    prescriptions = listOf(
                        Prescription(1L, "RX-DEMO-001", 1L, 1L, 1L, "Vitamin C", "500mg/ngày", "Uống sau bữa sáng")
                    )
                )
            )
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        val medicineCatalogResult = runCatching {
            withContext(Dispatchers.IO) { repository.searchMedicines() }
        }
        if (medicineCatalogResult.isFailure) {
            uiState = UiState.Error(
                title = "Không thể tải danh mục thuốc",
                message = "Vui lòng thử lại sau."
            )
            return@LaunchedEffect
        }
        medicines = medicineCatalogResult.getOrThrow()
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val targetId = selectedPatientId
                    ?: repository.getPatientOverviewsForDoctor(accountId).firstOrNull()?.patient?.id
                val patient = targetId?.let { repository.getPatientForRequest(accountId, it) }
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa chọn bệnh nhân",
                        message = "Vui lòng chọn bệnh nhân từ Hồ sơ BN trước khi kê đơn."
                    )
                } else {
                    UiState.Success(
                        DoctorPrescriptionData(
                            patient = patient,
                            allergies = repository.getAllergiesForPatient(patient.id, accountId),
                            prescriptions = repository.getPrescriptionsForPatient(patient.id, accountId)
                        )
                    )
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải đơn thuốc",
                    message = "Vui lòng thử lại sau."
                )
            }
        }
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
            roleSubtitle = "Kê đơn thuốc",
            roleBadge = "Bác sĩ",
            notificationCount = notificationCount,
            notificationContentDescription = "Thông báo",
            onNotificationClick = { onNotificationClick?.invoke() },
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải thông tin kê đơn...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient

                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(44.dp)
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
                                Text(patient.fullName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Mã HS: ${patient.medicalRecordCode}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            MedCareStatusBadge(text = "${data.prescriptions.size} thuốc")
                        }

                        if (data.allergies.isNotEmpty()) {
                            MedCareAlertBanner(
                                icon = Icons.Default.Warning,
                                title = "LƯU Ý DỊ ỨNG",
                                message = data.allergies.joinToString(", ") { "${it.substance} (${it.severity})" }
                            )
                        }
                    }
                }

                MedCareSearchField(
                    value = drugSearch,
                    onValueChange = { drugSearch = it },
                    placeholder = "Lọc thuốc trong đơn..."
                )

                val categoryLabels = listOf("Tất cả", "Kháng sinh", "Giảm đau - Hạ sốt", "Kháng viêm NSAID", "Tiêu hóa", "Hô hấp", "Vitamin")
                val selectedCategoryLabel = categoryLabels.getOrElse(selectedFilter) { "Tất cả" }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categoryLabels.forEachIndexed { idx, label ->
                        MedCareFilterChip(
                            title = label,
                            selected = selectedFilter == idx,
                            onClick = { selectedFilter = idx }
                        )
                    }
                }

                val matchingCategoryMedicines = medicines.filter { medicine ->
                    if (selectedFilter == 0) true else when {
                        selectedCategoryLabel.contains("Kháng sinh", ignoreCase = true) -> medicine.category.contains("Kháng sinh", ignoreCase = true)
                        selectedCategoryLabel.contains("Giảm đau", ignoreCase = true) -> medicine.category.contains("Giảm đau", ignoreCase = true) || medicine.category.contains("hạ sốt", ignoreCase = true)
                        selectedCategoryLabel.contains("NSAID", ignoreCase = true) -> medicine.category.contains("NSAID", ignoreCase = true) || medicine.category.contains("Kháng viêm", ignoreCase = true)
                        selectedCategoryLabel.contains("Tiêu hóa", ignoreCase = true) -> medicine.category.contains("Tiêu hóa", ignoreCase = true)
                        selectedCategoryLabel.contains("Hô hấp", ignoreCase = true) -> medicine.category.contains("Hô hấp", ignoreCase = true) || medicine.category.contains("Dị ứng", ignoreCase = true)
                        selectedCategoryLabel.contains("Vitamin", ignoreCase = true) -> medicine.category.contains("Vitamin", ignoreCase = true) || medicine.category.contains("Bổ sung", ignoreCase = true)
                        else -> medicine.category.contains(selectedCategoryLabel, ignoreCase = true)
                    }
                }

                MedCareSectionHeader(title = "Danh mục thuốc nhóm ($selectedCategoryLabel)")

                if (matchingCategoryMedicines.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        matchingCategoryMedicines.forEach { medicine ->
                            MedCareCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(medicine.name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color(0xFF131B2E))
                                        Text("${medicine.category} • Hoạt chất: ${medicine.activeIngredient ?: "N/A"}", fontSize = 12.sp, color = Color(0xFF3F4850))
                                        Text(medicine.defaultUsage ?: "Theo chỉ định bác sĩ", fontSize = 11.sp, color = Color(0xFF006A61))
                                    }
                                    Button(
                                        onClick = {
                                            selectedMedicine = medicine
                                            medicineInput = medicine.name
                                            medicineSearchInput = ""
                                            dosageInput = medicine.unit?.let { "1 $it/ngày" } ?: "500mg/ngày"
                                            instructionsInput = medicine.defaultUsage.orEmpty()
                                            val matchedAllergy = data.allergies.firstOrNull { allergy ->
                                                medicine.name.contains(allergy.substance, ignoreCase = true) ||
                                                    medicine.activeIngredient.orEmpty().contains(allergy.substance, ignoreCase = true)
                                            }
                                            allergyWarning = matchedAllergy?.let { "CẢNH BÁO DỊ ỨNG: Bệnh nhân có tiền sử dị ứng với ${it.substance}!" }
                                            showAddRxDialog = true
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194)),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text("+ Kê đơn thuốc này", fontSize = 11.sp, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }

                MedCareSectionHeader(title = "Danh sách thuốc đã kê")

                val q = drugSearch.trim().lowercase()
                val filteredRx = data.prescriptions.filter { rx ->
                    q.isBlank() || rx.medicine.lowercase().contains(q)
                }

                if (filteredRx.isEmpty()) {
                    MedCareEmptyState(
                        title = "Chưa có thuốc phù hợp",
                        message = "Nhấn 'Thêm thuốc mới' để kê đơn cho bệnh nhân.",
                        icon = Icons.Default.LocalPharmacy
                    )
                } else {
                    filteredRx.forEachIndexed { idx, rx ->
                        MedCareCard {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${rx.medicine}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        MedCareStatusBadge(text = rx.dosage ?: "-")
                                        IconButton(
                                            onClick = {
                                                editingPrescription = rx
                                                val catalogMedicine = medicines.firstOrNull { medicine ->
                                                    medicine.name.equals(rx.medicine, ignoreCase = true) ||
                                                        medicine.name.contains(rx.medicine, ignoreCase = true) ||
                                                        rx.medicine.contains(medicine.name, ignoreCase = true)
                                                }
                                                selectedMedicine = catalogMedicine
                                                medicineInput = catalogMedicine?.name ?: rx.medicine
                                                medicineSearchInput = ""
                                                dosageInput = rx.dosage.orEmpty()
                                                instructionsInput = rx.instructions.orEmpty()
                                                allergyWarning = catalogMedicine?.let { medicine ->
                                                    data.allergies.firstOrNull { allergy ->
                                                        medicine.name.contains(allergy.substance, ignoreCase = true) ||
                                                            medicine.activeIngredient.orEmpty().contains(
                                                                allergy.substance,
                                                                ignoreCase = true
                                                            )
                                                    }?.let { allergy ->
                                                        "Cảnh báo: Bệnh nhân dị ứng với ${allergy.substance}!"
                                                    }
                                                }
                                                showAddRxDialog = true
                                            },
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Chỉnh sửa ${rx.medicine}")
                                        }
                                        IconButton(
                                            onClick = { prescriptionToDelete = rx }
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Xóa ${rx.medicine}",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    color = MaterialTheme.medCareColors.surfaceSubtle,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = rx.instructions ?: "Theo chỉ định bác sĩ",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }

                                prescriptionToDelete?.let { prescription ->
                                    AlertDialog(
                                        onDismissRequest = { prescriptionToDelete = null },
                                        title = { Text("Xóa thuốc khỏi đơn?") },
                                        text = {
                                            Text("Bạn có chắc muốn xóa ${prescription.medicine} khỏi đơn thuốc của ${patient.fullName}?")
                                        },
                                        confirmButton = {
                                            TextButton(
                                                onClick = {
                                                    if (repository != null) {
                                                        scope.launch {
                                                            val deleted = withContext(Dispatchers.IO) {
                                                                repository.deletePrescription(
                                                                    requestingAccountId = accountId,
                                                                    prescriptionId = prescription.id,
                                                                    patientId = patient.id
                                                                )
                                                            }
                                                            if (deleted) reloadKey++
                                                            prescriptionToDelete = null
                                                        }
                                                    } else {
                                                        prescriptionToDelete = null
                                                    }
                                                },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("Xóa", color = MaterialTheme.colorScheme.error)
                                            }
                                        },
                                        dismissButton = {
                                            TextButton(
                                                onClick = { prescriptionToDelete = null },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text("Hủy")
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                MedCarePrimaryButton(
                    text = "Thêm thuốc mới vào đơn",
                    icon = Icons.Default.Add,
                    onClick = {
                        allergyWarning = null
                        editingPrescription = null
                        medicineSearchInput = ""
                        selectedMedicine = null
                        medicineInput = ""
                        dosageInput = ""
                        instructionsInput = ""
                        showAddRxDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                if (showAddRxDialog) {
                    val matchingMedicines = medicines.filter { medicine ->
                        val query = medicineSearchInput.trim()
                        query.isBlank() ||
                            medicine.name.contains(query, ignoreCase = true) ||
                            medicine.activeIngredient.orEmpty().contains(query, ignoreCase = true) ||
                            medicine.category.contains(query, ignoreCase = true)
                    }
                    AlertDialog(
                        onDismissRequest = { showAddRxDialog = false },
                        title = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    if (editingPrescription == null) "Thêm thuốc vào đơn" else "Chỉnh sửa thuốc",
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = patient.fullName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Chọn thuốc từ danh mục có sẵn",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                OutlinedTextField(
                                    value = medicineSearchInput,
                                    onValueChange = { medicineSearchInput = it },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Tìm thuốc"
                                        )
                                    },
                                    placeholder = { Text("Tìm theo tên, hoạt chất...") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 220.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (matchingMedicines.isEmpty()) {
                                        Text(
                                            text = "Không tìm thấy thuốc trong danh mục.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 8.dp)
                                        )
                                    } else {
                                        matchingMedicines.forEach { medicine ->
                                            val isSelected = selectedMedicine?.id == medicine.id
                                            Surface(
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                },
                                                shape = MaterialTheme.shapes.medium,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        selectedMedicine = medicine
                                                        medicineInput = medicine.name
                                                        medicineSearchInput = ""
                                                        instructionsInput = medicine.defaultUsage.orEmpty()
                                                        val matched = data.allergies.firstOrNull { allergy ->
                                                            medicine.name.contains(allergy.substance, ignoreCase = true) ||
                                                                medicine.activeIngredient.orEmpty().contains(
                                                                    allergy.substance,
                                                                    ignoreCase = true
                                                                )
                                                        }
                                                        allergyWarning = matched?.let {
                                                            "Cảnh báo: Bệnh nhân dị ứng với ${it.substance}!"
                                                        }
                                                    }
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = medicine.name,
                                                            style = MaterialTheme.typography.titleSmall
                                                        )
                                                        Text(
                                                            text = "${medicine.category} • ${medicine.dosageForm.orEmpty()}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                    if (isSelected) {
                                                        Icon(
                                                            imageVector = Icons.Default.Check,
                                                            contentDescription = "Đã chọn",
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider()
                                selectedMedicine?.let { medicine ->
                                    Text(
                                        text = "Đã chọn: ${medicine.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                allergyWarning?.let { warn ->
                                    Text(
                                        text = warn,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                OutlinedTextField(
                                    value = dosageInput,
                                    onValueChange = { dosageInput = it },
                                    label = { Text("Liều lượng (VD: 500mg/ngày)") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = instructionsInput,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Cách dùng từ danh mục") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (repository != null && selectedMedicine != null) {
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                editingPrescription?.let { prescription ->
                                                    repository.updatePrescription(
                                                        requestingAccountId = accountId,
                                                        prescriptionId = prescription.id,
                                                        patientId = patient.id,
                                                        medicine = medicineInput,
                                                        dosage = dosageInput,
                                                        instructions = instructionsInput
                                                    )
                                                } ?: repository.createPrescription(
                                                    requestingAccountId = accountId,
                                                    patientId = patient.id,
                                                    medicine = medicineInput,
                                                    dosage = dosageInput,
                                                    instructions = instructionsInput
                                                )
                                            }
                                            medicineInput = ""
                                            medicineSearchInput = ""
                                            selectedMedicine = null
                                            dosageInput = ""
                                            instructionsInput = ""
                                            editingPrescription = null
                                            showAddRxDialog = false
                                            reloadKey++
                                        }
                                    } else {
                                        showAddRxDialog = false
                                    }
                                },
                                enabled = selectedMedicine != null,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Lưu đơn")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { showAddRxDialog = false },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Hủy")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun DoctorPrescriptionScreenPreview() {
    MedCareTheme {
        DoctorPrescriptionScreen()
    }
}

private fun demoMedicines(): List<Medicine> = listOf(
        Medicine(
            id = 1L,
            code = "MED-001",
            name = "Penicillin V 500mg",
            category = "Kháng sinh",
            activeIngredient = "Penicillin",
            unit = "Viên",
            dosageForm = "Viên nén",
            defaultUsage = "Uống 1 viên x 3 lần/ngày sau ăn"
        ),
        Medicine(
            id = 2L,
            code = "MED-002",
            name = "Amoxicillin 500mg",
            category = "Kháng sinh",
            activeIngredient = "Amoxicillin",
            unit = "Viên",
            dosageForm = "Viên nang",
            defaultUsage = "Uống 1 viên x 2 lần/ngày sau ăn"
        ),
        Medicine(
            id = 3L,
            code = "MED-003",
            name = "Paracetamol 500mg",
            category = "Giảm đau hạ sốt",
            activeIngredient = "Paracetamol",
            unit = "Viên",
            dosageForm = "Viên nén",
            defaultUsage = "Uống 1 viên khi sốt > 38.5°C"
        ),
        Medicine(
            id = 4L,
            code = "MED-005",
            name = "Vitamin C 500mg",
            category = "Bổ sung vitamin",
            activeIngredient = "Acid Ascorbic",
            unit = "Viên",
            dosageForm = "Viên sủi",
            defaultUsage = "Hòa tan 1 viên trong 200ml nước"
        )
)
