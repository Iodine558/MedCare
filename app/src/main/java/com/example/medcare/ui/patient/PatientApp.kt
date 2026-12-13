package com.example.medcare.ui.patient

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.MedCareRoleScaffold
import com.example.medcare.ui.components.PatientDestination
import com.example.medcare.ui.theme.MedCareTheme

@Composable
fun PatientApp(
    account: AuthenticatedAccount = AuthenticatedAccount(-1L, UserRole.PATIENT),
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onRetryConnection: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var selectedDestination by remember(account.accountId) {
        mutableStateOf(PatientDestination.HOME)
    }
    var showHelpScreen by remember(account.accountId) {
        mutableStateOf(false)
    }
    var openAiChatSignal by remember(account.accountId) {
        mutableStateOf(0)
    }

    BackHandler(enabled = showHelpScreen || selectedDestination != PatientDestination.HOME) {
        if (showHelpScreen) {
            showHelpScreen = false
        } else {
            selectedDestination = PatientDestination.HOME
        }
    }

    if (showHelpScreen) {
        PatientHelpScreen(
            isOnline = isOnline,
            onRetryConnection = onRetryConnection,
            onBack = { showHelpScreen = false }
        )
        return
    }

    MedCareRoleScaffold(
        destinations = PatientDestination.entries,
        selectedDestination = selectedDestination,
        onSelectDestination = { selectedDestination = it },
        isOnline = isOnline,
        onRetryConnection = onRetryConnection,
        floatingOverlay = {
            AiChatBox(
                isOnline = isOnline,
                onRetryConnection = onRetryConnection,
                externalOpenSignal = openAiChatSignal,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 16.dp)
            )
        }
    ) {
        val navigateToProfile = { selectedDestination = PatientDestination.PROFILE }
        when (selectedDestination) {
            PatientDestination.HOME -> PatientHomeScreen(
                accountId = account.accountId,
                repository = repository,
                isOnline = isOnline,
                onProfileClick = navigateToProfile,
                onNavigateToBooking = { selectedDestination = PatientDestination.BOOKING },
                onNavigateToLabResults = { selectedDestination = PatientDestination.LAB_RESULTS },
                onOpenTelehealthChat = { openAiChatSignal++ }
            )
            PatientDestination.LAB_RESULTS -> LabResultsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            PatientDestination.BOOKING -> BookingScreen(
                accountId = account.accountId,
                repository = repository,
                isOnline = isOnline,
                onProfileClick = navigateToProfile,
                onBookingCompleted = { selectedDestination = PatientDestination.HOME }
            )
            PatientDestination.APPOINTMENTS -> PatientAppointmentsScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile
            )
            PatientDestination.PROFILE -> PatientProfileScreen(
                accountId = account.accountId,
                repository = repository,
                onProfileClick = navigateToProfile,
                onLogout = onLogout,
                onHelpClick = { showHelpScreen = true }
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PatientAppPreview() {
    MedCareTheme {
        PatientApp()
    }
}
