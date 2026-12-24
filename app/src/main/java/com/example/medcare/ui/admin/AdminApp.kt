package com.example.medcare.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.AdminDestination
import com.example.medcare.ui.components.MedCareRoleScaffold
import com.example.medcare.ui.components.MedCareTabTransition
import com.example.medcare.ui.theme.MedCareTheme

@Composable
fun AdminApp(
    account: AuthenticatedAccount = AuthenticatedAccount(-1L, UserRole.ADMIN),
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var selectedDestination by rememberSaveable(account.accountId) {
        mutableStateOf(AdminDestination.ACCOUNTS)
    }

    BackHandler(enabled = selectedDestination != AdminDestination.ACCOUNTS) {
        selectedDestination = AdminDestination.ACCOUNTS
    }

    MedCareRoleScaffold(
        // Bảo mật mở từ trang Cá nhân để thanh dưới còn đủ chỗ cho năm mục chính.
        destinations = AdminDestination.entries - AdminDestination.SECURITY,
        selectedDestination = selectedDestination,
        onSelectDestination = { selectedDestination = it },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection
    ) {
        val navigateToProfile = { selectedDestination = AdminDestination.PROFILE }
        val openAuditLog = { selectedDestination = AdminDestination.AUDIT_LOG }
        MedCareTabTransition(selectedDestination) { destination -> when (destination) {
            AdminDestination.ACCOUNTS -> AdminAccountsScreen(
                onNotificationClick = openAuditLog,
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            AdminDestination.REVENUE -> AdminRevenueScreen(
                accountId = account.accountId,
                repository = repository,
                onNotificationClick = openAuditLog,
                onProfileClick = navigateToProfile
            )
            AdminDestination.REVIEWS -> AdminReviewsScreen(
                accountId = account.accountId,
                repository = repository,
                onNotificationClick = openAuditLog,
                onProfileClick = navigateToProfile
            )
            AdminDestination.AUDIT_LOG -> AdminAuditLogScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            AdminDestination.SECURITY -> AdminSecurityScreen(
                onNotificationClick = openAuditLog,
                accountId = account.accountId,
                repository = repository,
                isOnline = isOnline,
                onProfileClick = navigateToProfile
            )
            AdminDestination.PROFILE -> AdminProfileScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onNavigateToAccounts = { selectedDestination = AdminDestination.ACCOUNTS },
                onNavigateToAuditLog = { selectedDestination = AdminDestination.AUDIT_LOG },
                onNavigateToSecurity = { selectedDestination = AdminDestination.SECURITY },
                onLogout = onLogout
            )
        } }
    }
}

@Preview(showBackground = true)
@Composable
fun AdminAppPreview() {
    MedCareTheme {
        AdminApp()
    }
}
