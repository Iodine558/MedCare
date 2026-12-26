package com.example.medcare.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AccountSummary
import com.example.medcare.data.AccountProvisionRequest
import com.example.medcare.data.AccountProvisionResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.ProfileValidation
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareDangerButton
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareFormField
import com.example.medcare.ui.components.MedCareNotice
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSearchField
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.components.brandIcon
import com.example.medcare.ui.components.displayBadge
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAccountsScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onNotificationClick: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    var searchQuery by remember(accountId) { mutableStateOf("") }
    var selectedFilter by remember(accountId) { mutableIntStateOf(0) } // 0: Tất cả, 1: Bác sĩ, 2: Bệnh nhân, 3: Quản trị
    var uiState by remember(accountId) { mutableStateOf<UiState<List<AccountSummary>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var pendingToggleAccount by remember(accountId) { mutableStateOf<AccountSummary?>(null) }
    var showRbacDialog by remember(accountId) { mutableStateOf(false) }
    var showProvisionDialog by remember(accountId) { mutableStateOf(false) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    var provisionError by remember(accountId) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewAccounts())
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val accounts = repository.getAllAccountsForAdmin(accountId)
                if (accounts.isEmpty()) {
                    UiState.Empty(
                        title = "Chưa có tài khoản nào",
                        message = "Không tìm thấy tài khoản trong hệ thống hoặc bạn không có quyền Quản trị."
                    )
                } else {
                    UiState.Success(accounts)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải danh sách tài khoản",
                    message = "Đã xảy ra lỗi khi truy vấn cơ sở dữ liệu quản trị."
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Quản Trị / Super Admin",
            brandIcon = UserRole.ADMIN.brandIcon(),
            roleBadge = UserRole.ADMIN.displayBadge(),
            roleBadgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            roleBadgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            showNotificationDot = false,
            notificationContentDescription = "Mở nhật ký hệ thống",
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Quản trị Tài khoản & Phân quyền",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Cấp tài khoản, khóa và mở khóa theo vai trò",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MedCareNotice(notice = notice, onDismiss = { notice = null })
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MedCarePrimaryButton(
                    text = "Xem quyền từng vai trò",
                    icon = Icons.Default.GridOn,
                    onClick = { showRbacDialog = true },
                    modifier = Modifier.weight(1f, fill = false)
                )
                MedCareTonalButton(
                    text = "Cấp tài khoản",
                    icon = Icons.Default.PersonAdd,
                    onClick = {
                        provisionError = null
                        showProvisionDialog = true
                    }
                )
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải danh sách tài khoản...",
                onRetry = { reloadKey++ }
            ) { accounts ->
                val activeCount = accounts.count { it.active }
                val lockedCount = accounts.count { !it.active }
                val doctorCount = accounts.count { it.roleCode == UserRole.DOCTOR.code }
                val patientCount = accounts.count { it.roleCode == UserRole.PATIENT.code }
                val adminCount = accounts.count { it.roleCode == UserRole.ADMIN.code }

                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        MedCareSectionHeader(title = "Chỉ số an toàn tài khoản")
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AdminMetricTile(
                                value = accounts.size.toString(),
                                label = "Tổng tài khoản",
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricTile(
                                value = activeCount.toString(),
                                label = "Đang hoạt động",
                                isPositive = true,
                                modifier = Modifier.weight(1f)
                            )
                            AdminMetricTile(
                                value = lockedCount.toString(),
                                label = "Đang tạm khóa",
                                isAlert = lockedCount > 0,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (lockedCount > 0) {
                            MedCareAlertBanner(
                                icon = Icons.Default.Warning,
                                title = "Có $lockedCount tài khoản đang bị khóa",
                                message = "Tài khoản bị khóa sẽ không thể đăng nhập cho đến khi Quản trị viên mở lại."
                            )
                        }
                    }
                }

                MedCareSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Tìm theo tên, tên đăng nhập hoặc mã định danh..."
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = accounts.size,
                        selected = selectedFilter == 0,
                        onClick = { selectedFilter = 0 }
                    )
                    MedCareFilterChip(
                        title = "Bác sĩ",
                        count = doctorCount,
                        selected = selectedFilter == 1,
                        onClick = { selectedFilter = 1 }
                    )
                    MedCareFilterChip(
                        title = "Bệnh nhân",
                        count = patientCount,
                        selected = selectedFilter == 2,
                        onClick = { selectedFilter = 2 }
                    )
                    MedCareFilterChip(
                        title = "Quản trị",
                        count = adminCount,
                        selected = selectedFilter == 3,
                        onClick = { selectedFilter = 3 }
                    )
                }

                val filtered = accounts.filter { account ->
                    val matchesRole = when (selectedFilter) {
                        1 -> account.roleCode == UserRole.DOCTOR.code
                        2 -> account.roleCode == UserRole.PATIENT.code
                        3 -> account.roleCode == UserRole.ADMIN.code
                        else -> true
                    }
                    val query = searchQuery.trim()
                    val matchesQuery = query.isEmpty() ||
                        account.displayName.contains(query, ignoreCase = true) ||
                        account.identifier.contains(query, ignoreCase = true) ||
                        account.username.contains(query, ignoreCase = true) ||
                        account.roleName.contains(query, ignoreCase = true)
                    matchesRole && matchesQuery
                }

                if (filtered.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không tìm thấy tài khoản",
                        message = "Không có tài khoản nào khớp với bộ lọc hoặc từ khóa tìm kiếm.",
                        actionLabel = "Xóa bộ lọc",
                        onAction = {
                            searchQuery = ""
                            selectedFilter = 0
                        }
                    )
                } else {
                    filtered.forEach { account ->
                        AdminAccountCard(
                            account = account,
                            isCurrentSession = account.accountId == accountId,
                            onToggleActive = { pendingToggleAccount = account },
                            onInspectPermissions = { showRbacDialog = true }
                        )
                    }
                }
            }
        }
    }

    val target = pendingToggleAccount
    if (target != null) {
        val willActivate = !target.active
        AlertDialog(
            onDismissRequest = { pendingToggleAccount = null },
            title = {
                Text(
                    text = if (willActivate) "Mở khóa tài khoản" else "Khóa tạm thời tài khoản",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (willActivate) {
                        "Xác nhận kích hoạt lại quyền đăng nhập cho ${target.displayName} (${target.identifier})?"
                    } else {
                        "Tạm khóa tài khoản ${target.displayName} (${target.identifier})? Người dùng này sẽ không thể đăng nhập cho đến khi được mở khóa."
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingToggleAccount = null
                        if (repository == null || isBusy) return@TextButton
                        isBusy = true
                        scope.launch {
                            val updated = withContext(Dispatchers.IO) {
                                runCatching {
                                    repository.setAccountActive(
                                        requestingAccountId = accountId,
                                        targetAccountId = target.accountId,
                                        active = willActivate
                                    )
                                }.getOrDefault(false)
                            }
                            isBusy = false
                            if (updated) {
                                notice = ActionNotice(
                                    if (willActivate) "Đã mở khóa tài khoản ${target.identifier}."
                                    else "Đã tạm khóa tài khoản ${target.identifier}."
                                )
                                reloadKey++
                            } else {
                                notice = ActionNotice("Không đổi được trạng thái của ${target.identifier}. Hãy thử lại.", true)
                            }
                        }
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = if (willActivate) "Mở khóa" else "Xác nhận khóa",
                        color = if (willActivate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingToggleAccount = null },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showRbacDialog) {
        AlertDialog(
            onDismissRequest = { showRbacDialog = false },
            title = {
                Text(
                    text = "Quyền của từng vai trò",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Bệnh nhân: đặt lịch, check-in, xem hồ sơ, đơn thuốc và kết quả của chính mình.\n\n" +
                            "Bác sĩ: quản lý hồ sơ bệnh nhân, khám, kê đơn, chỉ định và trả kết quả cận lâm sàng.\n\n" +
                            "Quản trị: cấp, khóa và mở tài khoản, xem nhật ký, sao lưu dữ liệu.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showRbacDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Đóng")
                }
            }
        )
    }

    if (showProvisionDialog) {
        ProvisionAccountDialog(
            isBusy = isBusy,
            error = provisionError,
            onDismiss = { showProvisionDialog = false },
            onSubmit = { request ->
                if (repository != null && !isBusy) {
                    isBusy = true
                    provisionError = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            repository.provisionAccount(accountId, request)
                        }
                        isBusy = false
                        when (result) {
                            is AccountProvisionResult.Success -> {
                                showProvisionDialog = false
                                notice = ActionNotice("Đã cấp tài khoản ${result.account.identifier} cho ${result.account.displayName}.")
                                reloadKey++
                            }
                            is AccountProvisionResult.Error -> provisionError = result.message
                        }
                    }
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProvisionAccountDialog(
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (AccountProvisionRequest) -> Unit
) {
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var profileCode by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.PATIENT) }
    val nameError = ProfileValidation.nameError(displayName)
    val usernameError = ProfileValidation.usernameError(username)
    val identifierError = ProfileValidation.identifierError(identifier)
    val passwordError = ProfileValidation.passwordError(password)
    val profileCodeError = ProfileValidation.recordCodeError(
        profileCode,
        if (role == UserRole.DOCTOR) "Mã hành nghề" else "Mã hồ sơ"
    )
    val specialtyError = if (role == UserRole.DOCTOR) ProfileValidation.specialtyError(specialty) else null
    val validationError = ProfileValidation.validateAccountProvision(
        displayName = displayName,
        username = username,
        identifier = identifier,
        password = password,
        roleCode = role.code,
        profileCode = profileCode,
        specialty = specialty
    )

    MedCareFormDialog(
        title = "Cấp tài khoản mới",
        confirmText = "Cấp tài khoản",
        confirmEnabled = validationError == null,
        isBusy = isBusy,
        error = error,
        onDismiss = onDismiss,
        onConfirm = {
            onSubmit(
                AccountProvisionRequest(
                    username = username.trim(),
                    identifier = identifier.trim(),
                    password = password,
                    role = role,
                    displayName = displayName.trim(),
                    profileCode = profileCode.trim(),
                    specialty = specialty.trim()
                )
            )
        }
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            UserRole.entries.forEach { option -> MedCareFilterChip(option.label, role == option, { role = option }) }
        }
        MedCareFormField(
            label = "Họ và tên (bắt buộc)",
            value = displayName,
            onValueChange = { displayName = it },
            maxLength = 100,
            errorText = nameError
        )
        MedCareFormField(
            label = "Tên đăng nhập (bắt buộc)",
            value = username,
            onValueChange = { username = it.trim() },
            maxLength = 50,
            errorText = usernameError
        )
        MedCareFormField(
            label = "Mã định danh (bắt buộc)",
            value = identifier,
            onValueChange = { identifier = it.trim() },
            maxLength = 40,
            placeholder = "BN-001, BS-001, QT-001",
            errorText = identifierError
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Mật khẩu tạm thời (bắt buộc)") },
            supportingText = { Text(passwordError ?: "Tối thiểu 8 ký tự") },
            isError = passwordError != null,
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth()
        )
        if (role == UserRole.PATIENT) {
            MedCareFormField(
                label = "Mã hồ sơ (để trống để tự sinh)",
                value = profileCode,
                onValueChange = { profileCode = it.trim() },
                maxLength = 40,
                errorText = profileCodeError
            )
        }
        if (role == UserRole.DOCTOR) {
            MedCareFormField(
                label = "Mã hành nghề (bắt buộc)",
                value = profileCode,
                onValueChange = { profileCode = it.trim() },
                maxLength = 40,
                errorText = profileCodeError
            )
            MedCareFormField(
                label = "Chuyên khoa (bắt buộc)",
                value = specialty,
                onValueChange = { specialty = it },
                maxLength = 80,
                errorText = specialtyError
            )
        }
    }
}
@Composable
private fun AdminMetricTile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    isPositive: Boolean = false,
    isAlert: Boolean = false
) {
    Surface(
        color = MaterialTheme.medCareColors.surfaceSubtle,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "$label: $value"
        }
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = when {
                    isAlert -> MaterialTheme.colorScheme.error
                    isPositive -> MaterialTheme.medCareColors.success
                    else -> MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdminAccountCard(
    account: AccountSummary,
    isCurrentSession: Boolean,
    onToggleActive: () -> Unit,
    onInspectPermissions: () -> Unit
) {
    val permissionSummary = when (account.roleCode) {
        UserRole.DOCTOR.code -> "Quyền hạn: Xem hồ sơ bệnh án, cập nhật đợt khám và kê đơn thuốc."
        UserRole.ADMIN.code -> "Quyền hạn: Quản lý tài khoản RBAC, giám sát Audit Log và bảo mật hệ thống."
        else -> "Quyền hạn: Chỉ xem hồ sơ sức khỏe, lịch khám và kết quả CLS của chính mình."
    }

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
                    Box(modifier = Modifier.size(42.dp)) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = account.displayName.take(2).uppercase(),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(
                                    if (account.active) {
                                        MaterialTheme.medCareColors.success
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    }
                                )
                                .align(Alignment.BottomEnd)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = account.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${account.roleName} • ${account.identifier} (@${account.username})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MedCareStatusBadge(
                    text = account.roleName,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                MedCareStatusBadge(
                    text = if (account.active) "Đang hoạt động" else "Đã tạm khóa",
                    containerColor = if (account.active) {
                        MaterialTheme.medCareColors.successContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (account.active) {
                        MaterialTheme.medCareColors.onSuccessContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                )
                if (isCurrentSession) {
                    MedCareStatusBadge(
                        text = "Phiên hiện tại",
                        containerColor = MaterialTheme.medCareColors.infoContainer,
                        contentColor = MaterialTheme.medCareColors.onInfoContainer
                    )
                }
            }

            Surface(
                color = MaterialTheme.medCareColors.surfaceSubtle,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = permissionSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!isCurrentSession) {
                    if (account.active) {
                        MedCareDangerButton(
                            text = "Khóa tạm thời",
                            icon = Icons.Default.Lock,
                            onClick = onToggleActive
                        )
                    } else {
                        MedCareTonalButton(
                            text = "Mở khóa",
                            icon = Icons.Default.LockOpen,
                            onClick = onToggleActive
                        )
                    }
                }
                MedCarePrimaryButton(
                    text = "Xem quyền",
                    icon = Icons.Default.AdminPanelSettings,
                    onClick = onInspectPermissions
                )
            }
        }
    }
}

private fun previewAccounts() = listOf(
    AccountSummary(1L, "minhan", "BN-DEMO-001", "PATIENT", "Bệnh nhân", "Nguyễn Minh An", true),
    AccountSummary(2L, "giabao", "BN-DEMO-002", "PATIENT", "Bệnh nhân", "Trần Gia Bảo", true),
    AccountSummary(3L, "bs.thuha", "BS-DEMO-001", "DOCTOR", "Bác sĩ", "BS. Lê Thu Hà", true),
    AccountSummary(4L, "admin", "QT-DEMO-001", "ADMIN", "Quản trị", "Quản trị viên hệ thống", true)
)

@Preview(showBackground = true)
@Composable
fun AdminAccountsScreenPreview() {
    MedCareTheme {
        AdminAccountsScreen()
    }
}
