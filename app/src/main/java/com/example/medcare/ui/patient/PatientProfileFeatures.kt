package com.example.medcare.ui.patient

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.medcare.data.HealthInsurance
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.data.RelativeProfile
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareSectionHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PatientHealthInsuranceScreen(
    patient: Patient,
    accountId: Long,
    repository: MedCareRepository?,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var insurance by remember(patient.id) { mutableStateOf<HealthInsurance?>(null) }
    var isLoading by remember(patient.id) { mutableStateOf(true) }
    var isSaving by remember(patient.id) { mutableStateOf(false) }
    var errorMessage by remember(patient.id) { mutableStateOf<String?>(null) }
    var showEditor by remember(patient.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(patient.id, accountId) {
        isLoading = true
        errorMessage = null
        try {
            insurance = withContext(Dispatchers.IO) {
                repository?.getPatientHealthInsurance(patient.id, accountId)
            }
        } catch (error: Exception) {
            errorMessage = error.message ?: "Không thể tải thông tin bảo hiểm y tế."
        } finally {
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PatientFeatureHeader(title = "Bảo hiểm y tế", onBack = onBack)
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareSectionHeader(
                title = "Thông tin thẻ",
                actionLabel = if (insurance == null) "Thêm" else "Chỉnh sửa",
                onActionClick = { showEditor = true }
            )
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                errorMessage != null -> FeatureMessage(text = errorMessage!!, isError = true)
                insurance == null -> FeatureMessage(
                    text = "Bạn chưa thêm thông tin bảo hiểm y tế."
                )
                else -> MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FeatureValue(label = "Mã thẻ BHYT", value = insurance!!.cardNumber)
                        FeatureValue(label = "Có giá trị từ", value = insurance!!.validFrom ?: "Chưa cập nhật")
                        FeatureValue(label = "Ngày hết hạn", value = insurance!!.validUntil ?: "Chưa cập nhật")
                        FeatureValue(
                            label = "Nơi đăng ký khám chữa bệnh",
                            value = insurance!!.registeredFacility ?: "Chưa cập nhật"
                        )
                    }
                }
            }
        }
    }

    if (showEditor) {
        HealthInsuranceEditor(
            initialValue = insurance,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onDismiss = { showEditor = false },
            onSave = { cardNumber, validFrom, validUntil, facility ->
                scope.launch {
                    isSaving = true
                    val saved = try {
                        withContext(Dispatchers.IO) {
                            repository?.savePatientHealthInsurance(
                                patientId = patient.id,
                                requestingAccountId = accountId,
                                cardNumber = cardNumber,
                                validFrom = validFrom,
                                validUntil = validUntil,
                                registeredFacility = facility
                            ) == true
                        }
                    } catch (error: Exception) {
                        errorMessage = error.message ?: "Không thể lưu thông tin bảo hiểm y tế."
                        false
                    } finally {
                        isSaving = false
                    }
                    if (saved) {
                        insurance = HealthInsurance(
                            cardNumber = cardNumber.trim(),
                            validFrom = validFrom.trim().ifEmpty { null },
                            validUntil = validUntil.trim().ifEmpty { null },
                            registeredFacility = facility.trim().ifEmpty { null }
                        )
                        showEditor = false
                        errorMessage = null
                    } else if (errorMessage == null) {
                        errorMessage = "Không thể lưu thông tin. Vui lòng kiểm tra dữ liệu và thử lại."
                    }
                }
            }
        )
    }
}

@Composable
private fun HealthInsuranceEditor(
    initialValue: HealthInsurance?,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var cardNumber by remember(initialValue) { mutableStateOf(initialValue?.cardNumber.orEmpty()) }
    var validFrom by remember(initialValue) { mutableStateOf(initialValue?.validFrom.orEmpty()) }
    var validUntil by remember(initialValue) { mutableStateOf(initialValue?.validUntil.orEmpty()) }
    var facility by remember(initialValue) { mutableStateOf(initialValue?.registeredFacility.orEmpty()) }
    var validationMessage by remember(initialValue) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thông tin bảo hiểm y tế") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = cardNumber,
                    onValueChange = { cardNumber = it },
                    label = { Text("Mã thẻ BHYT *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = validFrom,
                    onValueChange = { validFrom = it },
                    label = { Text("Có giá trị từ (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = validUntil,
                    onValueChange = { validUntil = it },
                    label = { Text("Ngày hết hạn (YYYY-MM-DD)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = facility,
                    onValueChange = { facility = it },
                    label = { Text("Nơi đăng ký khám chữa bệnh") },
                    modifier = Modifier.fillMaxWidth()
                )
                (validationMessage ?: errorMessage)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    if (cardNumber.isBlank()) {
                        validationMessage = "Vui lòng nhập mã thẻ BHYT."
                    } else {
                        validationMessage = null
                        onSave(cardNumber, validFrom, validUntil, facility)
                    }
                }
            ) {
                Text(if (isSaving) "Đang lưu..." else "Lưu")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
internal fun PatientRelativesScreen(
    patient: Patient,
    accountId: Long,
    repository: MedCareRepository?,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    var relatives by remember(patient.id) { mutableStateOf<List<RelativeProfile>>(emptyList()) }
    var isLoading by remember(patient.id) { mutableStateOf(true) }
    var isSaving by remember(patient.id) { mutableStateOf(false) }
    var errorMessage by remember(patient.id) { mutableStateOf<String?>(null) }
    var editingRelative by remember(patient.id) { mutableStateOf<RelativeProfile?>(null) }
    var deletingRelative by remember(patient.id) { mutableStateOf<RelativeProfile?>(null) }
    val scope = rememberCoroutineScope()

    fun reloadRelatives() {
        scope.launch {
            isLoading = true
            try {
                relatives = withContext(Dispatchers.IO) {
                    repository?.getPatientRelatives(patient.id, accountId).orEmpty()
                }
                errorMessage = null
            } catch (error: Exception) {
                errorMessage = error.message ?: "Không thể tải hồ sơ người thân."
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(patient.id, accountId) {
        reloadRelatives()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 84.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        PatientFeatureHeader(title = "Hồ sơ người thân", onBack = onBack)
        Column(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            MedCareSectionHeader(
                title = "Danh sách người thân",
                actionLabel = "Thêm",
                onActionClick = {
                    editingRelative = RelativeProfile(
                        id = 0L,
                        patientId = patient.id,
                        fullName = "",
                        relationship = "",
                        phone = null,
                        dateOfBirth = null,
                        gender = null
                    )
                }
            )
            when {
                isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
                errorMessage != null -> FeatureMessage(text = errorMessage!!, isError = true)
                relatives.isEmpty() -> FeatureMessage(text = "Bạn chưa thêm hồ sơ người thân nào.")
                else -> relatives.forEach { relative ->
                    MedCareCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FamilyRestroom,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = relative.fullName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { editingRelative = relative },
                                    enabled = !isSaving
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Chỉnh sửa ${relative.fullName}"
                                    )
                                }
                                IconButton(
                                    onClick = { deletingRelative = relative },
                                    enabled = !isSaving
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "Xóa ${relative.fullName}"
                                    )
                                }
                            }
                            FeatureValue(label = "Mối quan hệ", value = relative.relationship)
                            relative.phone?.let { FeatureValue(label = "Số điện thoại", value = it) }
                            relative.dateOfBirth?.let { FeatureValue(label = "Ngày sinh", value = it) }
                            relative.gender?.let { FeatureValue(label = "Giới tính", value = it) }
                            relative.identityCard?.let { FeatureValue(label = "CCCD", value = it) }
                        }
                    }
                }
            }
            if (isSaving) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }

    editingRelative?.let { relative ->
        RelativeEditor(
            relative = relative,
            isRemote = repository?.isRemoteApiEnabled == true,
            isSaving = isSaving,
            errorMessage = errorMessage,
            onDismiss = { if (!isSaving) editingRelative = null },
            onSave = { updated ->
                scope.launch {
                    isSaving = true
                    errorMessage = null
                    val saved = try {
                        withContext(Dispatchers.IO) {
                            val patientRepository = repository ?: return@withContext false
                            val linkedPatientId = if (patientRepository.isRemoteApiEnabled) {
                                patientRepository.resolvePatientIdByMedicalRecordCode(
                                    requestingAccountId = accountId,
                                    medicalRecordCode = updated.linkedPatientMedicalRecordCode.orEmpty()
                                )
                            } else {
                                updated.linkedPatientId
                            }
                            if (patientRepository.isRemoteApiEnabled && linkedPatientId == null) {
                                return@withContext false
                            }
                            if (updated.id == 0L) {
                                patientRepository.addRelativeProfile(
                                    requestingAccountId = accountId,
                                    patientId = patient.id,
                                    fullName = updated.fullName,
                                    relationship = updated.relationship,
                                    phone = updated.phone,
                                    dateOfBirth = updated.dateOfBirth,
                                    gender = updated.gender,
                                    identityCard = updated.identityCard,
                                    linkedPatientId = linkedPatientId
                                )
                            } else {
                                patientRepository.updateRelativeProfile(
                                    accountId,
                                    updated.copy(linkedPatientId = linkedPatientId)
                                )
                            }
                        }
                    } catch (error: Exception) {
                        errorMessage = error.message ?: "Không thể lưu hồ sơ người thân."
                        false
                    }
                    isSaving = false
                    if (saved) {
                        editingRelative = null
                        reloadRelatives()
                    } else if (errorMessage == null) {
                        errorMessage = if (repository?.isRemoteApiEnabled == true) {
                            "Không tìm thấy mã hồ sơ bệnh nhân. Hãy kiểm tra mã trên thẻ MedCare."
                        } else {
                            "Không thể lưu hồ sơ. Vui lòng thử lại."
                        }
                    }
                }
            }
        )
    }

    deletingRelative?.let { relative ->
        AlertDialog(
            onDismissRequest = { deletingRelative = null },
            title = { Text("Xóa hồ sơ người thân?") },
            text = { Text("Hồ sơ của ${relative.fullName} sẽ bị xóa khỏi danh sách của bạn.") },
            confirmButton = {
                TextButton(
                    enabled = !isSaving,
                    onClick = {
                        scope.launch {
                            isSaving = true
                            errorMessage = null
                            val deleted = try {
                                withContext(Dispatchers.IO) {
                                    repository?.deleteRelativeProfile(accountId, relative) == true
                                }
                            } catch (error: Exception) {
                                errorMessage = error.message ?: "Không thể xóa hồ sơ người thân."
                                false
                            }
                            isSaving = false
                            if (deleted) {
                                deletingRelative = null
                                reloadRelatives()
                            } else if (errorMessage == null) {
                                errorMessage = "Không thể xóa hồ sơ. Vui lòng thử lại."
                            }
                        }
                    }
                ) { Text("Xóa") }
            },
            dismissButton = {
                TextButton(enabled = !isSaving, onClick = { deletingRelative = null }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun RelativeEditor(
    relative: RelativeProfile,
    isRemote: Boolean,
    isSaving: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSave: (RelativeProfile) -> Unit
) {
    var fullName by remember(relative) { mutableStateOf(relative.fullName) }
    var relationship by remember(relative) { mutableStateOf(relative.relationship) }
    var phone by remember(relative) { mutableStateOf(relative.phone.orEmpty()) }
    var dateOfBirth by remember(relative) { mutableStateOf(relative.dateOfBirth.orEmpty()) }
    var gender by remember(relative) { mutableStateOf(relative.gender.orEmpty()) }
    var identityCard by remember(relative) { mutableStateOf(relative.identityCard.orEmpty()) }
    var linkedPatientMedicalRecordCode by remember(relative) {
        mutableStateOf(relative.linkedPatientMedicalRecordCode.orEmpty())
    }
    var validationMessage by remember(relative) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (relative.id == 0L) "Thêm người thân" else "Chỉnh sửa người thân") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRemote) {
                    OutlinedTextField(
                        value = linkedPatientMedicalRecordCode,
                        onValueChange = { linkedPatientMedicalRecordCode = it.trim() },
                        label = { Text("Mã hồ sơ bệnh nhân *") },
                        supportingText = { Text("Nhập mã hồ sơ trên thẻ MedCare của người thân.") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Họ và tên *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = relationship,
                    onValueChange = { relationship = it },
                    label = { Text("Mối quan hệ *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isRemote) {
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Số điện thoại") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dateOfBirth,
                        onValueChange = { dateOfBirth = it },
                        label = { Text("Ngày sinh (YYYY-MM-DD)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = gender,
                        onValueChange = { gender = it },
                        label = { Text("Giới tính") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = identityCard,
                        onValueChange = { identityCard = it },
                        label = { Text("Số CCCD") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                (validationMessage ?: errorMessage)?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    if (relationship.isBlank() ||
                        (isRemote && linkedPatientMedicalRecordCode.isBlank()) ||
                        (!isRemote && fullName.isBlank())
                    ) {
                        validationMessage = if (isRemote) {
                            "Vui lòng nhập mã hồ sơ và mối quan hệ."
                        } else {
                            "Vui lòng nhập họ tên và mối quan hệ."
                        }
                    } else {
                        validationMessage = null
                        onSave(
                            relative.copy(
                                fullName = if (isRemote) relative.fullName else fullName.trim(),
                                relationship = relationship.trim(),
                                phone = if (isRemote) relative.phone else phone.trim().ifEmpty { null },
                                dateOfBirth = if (isRemote) relative.dateOfBirth else dateOfBirth.trim().ifEmpty { null },
                                gender = if (isRemote) relative.gender else gender.trim().ifEmpty { null },
                                identityCard = if (isRemote) relative.identityCard else identityCard.trim().ifEmpty { null },
                                linkedPatientId = relative.linkedPatientId,
                                linkedPatientMedicalRecordCode = if (isRemote) {
                                    linkedPatientMedicalRecordCode.trim()
                                } else {
                                    relative.linkedPatientMedicalRecordCode
                                }
                            )
                        )
                    }
                }
            ) {
                Text(if (isSaving) "Đang lưu..." else "Lưu")
            }
        },
        dismissButton = {
            TextButton(enabled = !isSaving, onClick = onDismiss) { Text("Hủy") }
        }
    )
}

@Composable
private fun PatientFeatureHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Quay lại hồ sơ cá nhân"
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
    }
}

@Composable
private fun FeatureValue(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(text = value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun FeatureMessage(text: String, isError: Boolean = false) {
    MedCareCard {
        Text(
            text = text,
            modifier = Modifier.padding(16.dp),
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
