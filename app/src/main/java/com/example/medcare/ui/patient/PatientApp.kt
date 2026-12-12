
package com.example.medcare.ui.patient

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medcare.data.Patient
import com.example.medcare.ui.theme.MedCareTheme

@Composable
fun PatientApp(
    patient: Patient?,
    onLogout: () -> Unit = {}
) {
    if (patient == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Không tìm thấy hồ sơ bệnh nhân cho tài khoản này.")

            Button(
                onClick = onLogout,
                modifier = Modifier.padding(top = 16.dp)
            ) {
                Text("Đăng xuất")
            }
        }
        return
    }

    var selectedTab by remember {
        mutableStateOf(0)
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFFFAFAFF),
                tonalElevation = 8.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = {
                        Icon(
                            Icons.Default.Home,
                            contentDescription = "Trang chủ"
                        )
                    },
                    label = {
                        Text(
                            text = "Trang chủ",
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )

                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = {
                        Icon(
                            Icons.Default.Science,
                            contentDescription = "Kết quả CLS"
                        )
                    },
                    label = {
                        Text(
                            text = "Kết quả CLS",
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )

                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = {
                        Icon(
                            Icons.Default.CalendarToday,
                            contentDescription = "Đặt khám"
                        )
                    },
                    label = {
                        Text(
                            text = "Đặt khám",
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )

                NavigationBarItem(
                    selected = selectedTab == 3,
                    onClick = { selectedTab = 3 },
                    icon = {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = "Cá nhân"
                        )
                    },
                    label = {
                        Text(
                            text = "Cá nhân",
                            textAlign = TextAlign.Center,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    ) { innerPadding ->

        Box(
            modifier = Modifier
                .padding(innerPadding)
                .statusBarsPadding()
        ) {

            val navigateToProfile = {
                selectedTab = 3
            }

            when (selectedTab) {

                // Trang chủ
                0 -> PatientHomeScreen(
                    patientName = patient.fullName,
                    medicalRecordCode = patient.medicalRecordCode,
                    patientId = patient.id,
                    requestingAccountId = patient.accountId,
                    onProfileClick = navigateToProfile,
                    onNavigateToBooking = { selectedTab = 2 }
                )

                // Kết quả cận lâm sàng
                1 -> LabResultsScreen(
                    onProfileClick = navigateToProfile
                )

                // Đặt khám
                2 -> BookingScreen(
                    patientName = patient.fullName,
                    patientId = patient.id,
                    requestingAccountId = patient.accountId,
                    onProfileClick = navigateToProfile,
                    onBookingConfirmed = { selectedTab = 0 }
                )

                // Hồ sơ cá nhân
                3 -> PatientProfileScreen(
                    patientName = patient.fullName,
                    medicalRecordCode = patient.medicalRecordCode,
                    onProfileClick = navigateToProfile,
                    onLogout = onLogout
                )
            }

            // Floating AI Chatbox - luôn hiển thị trên tất cả các tab
            AiChatBox(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 16.dp,
                        bottom = 16.dp
                    )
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
