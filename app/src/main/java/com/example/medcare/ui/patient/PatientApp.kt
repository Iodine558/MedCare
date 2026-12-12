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
import androidx.compose.ui.unit.sp
import com.example.medcare.data.Patient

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
    patient: Patient?,
    onLogout: () -> Unit = {}
) {
    if (patient == null) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Không tìm thấy hồ sơ bệnh nhân cho tài khoản này.")
            Button(onClick = onLogout, modifier = Modifier.padding(top = 16.dp)) {
                Text("Đăng xuất")
            }
        }
        return
    }

    var selectedTab by remember { mutableStateOf(0) } // 0: Home, 1: Lab, 2: Booking, 3: Profile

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
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .statusBarsPadding()
        ) {
            val navigateToProfile = { selectedTab = 3 }
            when (selectedTab) {
                0 -> PatientHomeScreen(
                    patientName = patient.fullName,
                    medicalRecordCode = patient.medicalRecordCode,
                    onProfileClick = navigateToProfile
                )
                1 -> LabResultsScreen(onProfileClick = navigateToProfile)
                2 -> BookingScreen(
                    patientName = patient.fullName,
                    onProfileClick = navigateToProfile
                )
                3 -> PatientProfileScreen(
                    patientName = patient.fullName,
                    medicalRecordCode = patient.medicalRecordCode,
                    onProfileClick = navigateToProfile,
                    onLogout = onLogout
                )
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
        PatientApp(
            patient = Patient(
                id = 1,
                accountId = 1,
                medicalRecordCode = "MR-DEMO-001",
                fullName = "Nguyễn Minh An",
                dateOfBirth = "1995-04-18",
                gender = "Nữ",
                phone = "0900000001",
                address = "123 Hư cấu, Quận 1, TP.HCM"
            )
        )
    }
}
