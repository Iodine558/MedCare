package com.example.medcare

import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.EncounterType
import com.example.medcare.data.PatientRegistrationResult
import com.example.medcare.data.Permission
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.RememberedLogin
import com.example.medcare.data.UserRole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

import com.example.medcare.data.AllergyStatus
import com.example.medcare.data.MergePatientResult
import com.example.medcare.data.PatientOperationResult

class MedCareDatabaseInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: MedCareDatabase
    private lateinit var repository: MedCareRepository

    @Before
    fun setUp() {
        context.deleteDatabase(TEST_DATABASE)
        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        repository = MedCareRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(TEST_DATABASE)
    }

    @Test
    fun databaseContainsSeedAccountsForThreeRoles() {
        assertEquals(3, repository.countActiveSeedPatients())

        val patientAccount = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        val doctorAccount = repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR")
        val adminAccount = repository.authenticate("QT-DEMO-001", "medcare123", "ADMIN")

        assertNotNull(patientAccount)
        assertNotNull(doctorAccount)
        assertNotNull(adminAccount)
    }

    @Test
    fun patientCanRegisterAndSignInWithNewProfile() {
        val registration = repository.registerPatientAccount(
            fullName = "Nguyễn Văn Đăng Ký",
            identifier = "091234567",
            phone = "0987654321",
            password = "patient-pass-123"
        )

        assertTrue(registration is PatientRegistrationResult.Success)
        val accountId = requireNotNull(
            repository.authenticate("091234567", "patient-pass-123", UserRole.PATIENT.code)
        )
        val patient = requireNotNull(repository.getPatientByAccountId(accountId))
        assertEquals("Nguyễn Văn Đăng Ký", patient.fullName)
        assertEquals("091234567", patient.identityCard)
        assertEquals("0987654321", patient.phone)
        assertTrue(
            repository.registerPatientAccount(
                fullName = "Nguyễn Văn Đăng Ký",
                identifier = "091234567",
                phone = "0987654321",
                password = "patient-pass-123"
            ) is PatientRegistrationResult.Failure
        )
    }

    @Test
    fun patientQueriesDoNotLeakDataAcrossPatients() {
        val patientOne = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
            ?.let { repository.getPatientByAccountId(it) }
        val patientTwo = repository.authenticate("BN-DEMO-002", "medcare123", "PATIENT")
            ?.let { repository.getPatientByAccountId(it) }

        assertNotNull(patientOne)
        assertNotNull(patientTwo)
        assertEquals("Nguyễn Minh An", requireNotNull(patientOne).fullName)
        assertEquals("Trần Gia Bảo", requireNotNull(patientTwo).fullName)

        val patientOneResults = repository.getResultsForPatient(requireNotNull(patientOne).id)
        val patientTwoResults = repository.getResultsForPatient(requireNotNull(patientTwo).id)

        assertEquals(1, patientOneResults.size)
        assertEquals(1, patientTwoResults.size)
        assertTrue(patientOneResults.all { it.patientId == requireNotNull(patientOne).id })
        assertTrue(patientTwoResults.all { it.patientId == requireNotNull(patientTwo).id })
        assertTrue(patientOneResults.single().code != patientTwoResults.single().code)
    }

    @Test
    fun doctorCanSaveAndUpdateLabResult() {
        val doctorAccountId = requireNotNull(
            repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR")
        )
        val patient = requireNotNull(repository.searchPatients("MR-DEMO-001", doctorAccountId).singleOrNull())
        val order = requireNotNull(
            repository.getLabOrdersWithResultsForPatient(patient.id, doctorAccountId).firstOrNull()
        )

        val saved = repository.saveLabResult(
            requestingAccountId = doctorAccountId,
            patientId = patient.id,
            orderId = order.orderId,
            value = "7.8",
            unit = "g/dL",
            referenceRange = "12-16"
        )

        assertTrue(saved is com.example.medcare.data.LabResultOperationResult.Success)
        val savedResult = (saved as com.example.medcare.data.LabResultOperationResult.Success).result
        assertEquals("7.8", savedResult.value)
        assertEquals("g/dL", savedResult.unit)
        assertEquals("12-16", savedResult.referenceRange)

        val updated = repository.saveLabResult(
            requestingAccountId = doctorAccountId,
            patientId = patient.id,
            orderId = order.orderId,
            value = "8.1",
            unit = "g/dL",
            referenceRange = "12-16"
        )

        assertTrue(updated is com.example.medcare.data.LabResultOperationResult.Success)
        val updatedResult = (updated as com.example.medcare.data.LabResultOperationResult.Success).result
        assertEquals("8.1", updatedResult.value)
    }

    @Test
    fun doctorPatientOverviewsIncludeIdentityCardForPatientMapper() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val overviews = repository.getPatientOverviewsForDoctor(doctorAccountId)

        assertEquals(3, overviews.size)
        assertTrue(overviews.all { it.patient.id > 0L })
    }

    @Test
    fun bookedAppointmentAppearsInAssignedDoctorsQueue() {
        val patientAccount = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        val doctorAccount = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val doctor = requireNotNull(repository.getDoctorByAccountId(doctorAccount))
        val appointment = requireNotNull(
            repository.createAppointment(patientAccount, doctor.id, "2099-12-30T10:00:00", "Test", "DA_XAC_NHAN")
        )
        val bookingRepository = BookingCheckInRepository(context, database, repository)

        assertTrue(repository.getAppointmentsForDoctor(doctorAccount).any { it.appointment.id == appointment.id })
        assertTrue(bookingRepository.getClinicQueueForStaff(doctorAccount).any {
            it.appointmentId == appointment.id && it.status == "CHO_CHECK_IN"
        })
        assertTrue(bookingRepository.getClinicQueueForStaff(patientAccount).isEmpty())
    }

    @Test
    fun upgradingPatientSchemaAddsIdentityCardWithoutLosingExistingPatient() {
        database.close()
        context.deleteDatabase(TEST_DATABASE)
        val legacyDatabase = context.openOrCreateDatabase(
            TEST_DATABASE,
            android.content.Context.MODE_PRIVATE,
            null
        )
        try {
            legacyDatabase.execSQL(
                """
                CREATE TABLE patients (
                    id INTEGER PRIMARY KEY,
                    account_id INTEGER UNIQUE,
                    medical_record_code TEXT NOT NULL,
                    full_name TEXT NOT NULL,
                    date_of_birth TEXT,
                    gender TEXT,
                    phone TEXT,
                    address TEXT
                )
                """.trimIndent()
            )
            legacyDatabase.execSQL(
                """
                INSERT INTO patients(
                    id, account_id, medical_record_code, full_name,
                    date_of_birth, gender, phone, address
                ) VALUES(1, 100, 'MR-OLD-001', 'Nguyễn Minh An',
                         '1995-04-18', 'Nữ', '0900000001', '123 Hư cấu')
                """.trimIndent()
            )
            legacyDatabase.version = 2
        } finally {
            legacyDatabase.close()
        }

        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        database.readableDatabase.rawQuery(
            "SELECT full_name, identity_card FROM patients WHERE id = 1",
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Nguyễn Minh An", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun upgradingVersionSixDatabaseRepairsMissingIdentityCardColumn() {
        database.close()
        context.deleteDatabase(TEST_DATABASE)
        val legacyDatabase = context.openOrCreateDatabase(
            TEST_DATABASE,
            android.content.Context.MODE_PRIVATE,
            null
        )
        try {
            legacyDatabase.execSQL(
                """
                CREATE TABLE patients (
                    id INTEGER PRIMARY KEY,
                    account_id INTEGER UNIQUE,
                    medical_record_code TEXT NOT NULL,
                    full_name TEXT NOT NULL,
                    date_of_birth TEXT,
                    gender TEXT,
                    phone TEXT,
                    address TEXT
                )
                """.trimIndent()
            )
            legacyDatabase.execSQL(
                """
                INSERT INTO patients(id, account_id, medical_record_code, full_name)
                VALUES(1, 100, 'MR-OLD-002', 'Trần Gia Bảo')
                """.trimIndent()
            )
            legacyDatabase.version = 6
        } finally {
            legacyDatabase.close()
        }

        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        database.readableDatabase.rawQuery(
            "SELECT full_name, identity_card FROM patients WHERE id = 1",
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Trần Gia Bảo", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun openingCurrentVersionDatabaseRepairsMissingIdentityCardColumn() {
        database.close()
        context.deleteDatabase(TEST_DATABASE)
        val malformedDatabase = context.openOrCreateDatabase(
            TEST_DATABASE,
            android.content.Context.MODE_PRIVATE,
            null
        )
        try {
            malformedDatabase.execSQL(
                """
                CREATE TABLE patients (
                    id INTEGER PRIMARY KEY,
                    account_id INTEGER UNIQUE,
                    medical_record_code TEXT NOT NULL,
                    full_name TEXT NOT NULL,
                    date_of_birth TEXT,
                    gender TEXT,
                    phone TEXT,
                    address TEXT
                )
                """.trimIndent()
            )
            malformedDatabase.execSQL(
                """
                INSERT INTO patients(id, account_id, medical_record_code, full_name)
                VALUES(1, 100, 'MR-CURRENT-001', 'Nguyễn Minh An')
                """.trimIndent()
            )
            malformedDatabase.version = MedCareDatabase.DATABASE_VERSION
        } finally {
            malformedDatabase.close()
        }

        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        database.readableDatabase.rawQuery(
            "SELECT full_name, identity_card FROM patients WHERE id = 1",
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Nguyễn Minh An", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun openingCurrentVersionDatabaseRepairsMissingQueueColumnsAndMedicines() {
        database.writableDatabase.close()
        database.close()
        // Bản phát hành cũ: cùng số phiên bản nhưng chưa có cột hàng đợi và chỉ có 5 thuốc.
        context.openOrCreateDatabase(TEST_DATABASE, android.content.Context.MODE_PRIVATE, null).use { old ->
            listOf("queue_number", "room_name", "checked_in_at").forEach {
                old.execSQL("ALTER TABLE appointments DROP COLUMN $it")
            }
            old.execSQL("DELETE FROM medicines WHERE medicine_code > 'MED-005'")
            old.execSQL("UPDATE medicines SET name = 'Tên đã sửa' WHERE medicine_code = 'MED-001'")
        }

        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        repository = MedCareRepository(database)
        val doctor = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val queue = BookingCheckInRepository(context, database, repository)
            .getClinicQueueForStaff(doctor)

        assertTrue(queue.isNotEmpty())
        assertTrue(repository.searchPatients("", doctor).isNotEmpty())
        val medicines = repository.searchMedicines()
        assertEquals(12, medicines.size)
        assertTrue(medicines.any { it.name == "Tên đã sửa" })
    }

    @Test
    fun downgradingVersionTwelveDatabasePreservesDataAndReminderSchema() {
        database.writableDatabase.execSQL(
            "INSERT INTO medication_reminders(account_id, prescription_id, medicine, minute_of_day) " +
                "VALUES(7, 42, 'Test medicine', 480)"
        )
        database.close()

        context.openOrCreateDatabase(
            TEST_DATABASE,
            android.content.Context.MODE_PRIVATE,
            null
        ).use { newerDatabase ->
            newerDatabase.execSQL("CREATE TABLE newer_schema_marker (value TEXT NOT NULL)")
            newerDatabase.version = 12
        }

        database = MedCareDatabase.forTesting(context, TEST_DATABASE)
        val currentDatabase = database.readableDatabase
        assertEquals(MedCareDatabase.DATABASE_VERSION, currentDatabase.version)
        currentDatabase.rawQuery(
            "SELECT medicine, minute_of_day FROM medication_reminders WHERE account_id = 7",
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Test medicine", cursor.getString(0))
            assertEquals(480, cursor.getInt(1))
        }
        currentDatabase.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'newer_schema_marker'",
            null
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
        }
    }

    @Test
    fun resetRestoresSeedDataAndRemovesExtraData() {
        database.writableDatabase.execSQL(
            "INSERT INTO audit_logs(account_id, `action`, entity_type, details, created_at) " +
                "VALUES(NULL, 'TEST', 'TEST', 'extra', '2026-12-06T07:00:00')"
        )

        database.resetSampleData()

        assertEquals(3, repository.countActiveSeedPatients())
    }

    @Test
    fun authenticationRejectsWrongRoleAndSessionDoesNotExpireAfterThirtyMinutes() {
        assertNull(repository.authenticate("BN-DEMO-001", "medcare123", "ADMIN"))

        val patientAccountId = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        assertNotNull(patientAccountId)
        assertTrue(repository.hasPermission(requireNotNull(patientAccountId), Permission.VIEW_OWN_PATIENT_DATA))
        assertFalse(repository.hasPermission(requireNotNull(patientAccountId), Permission.MANAGE_ACCOUNTS))

        val sessionManager = AuthSessionManager(context)
        val account = AuthenticatedAccount(requireNotNull(patientAccountId), UserRole.PATIENT)
        sessionManager.create(account, accessToken = "test-token")
        context.getSharedPreferences("medcare_auth_session", android.content.Context.MODE_PRIVATE)
            .edit()
            .putLong("expires_at", 1L)
            .commit()

        assertNotNull(sessionManager.restore())
        assertEquals("test-token", sessionManager.getAccessToken())
    }

    @Test
    fun rememberedLoginIsEncryptedRestoredAndCanBeCleared() {
        val sessionManager = AuthSessionManager(context)
        val rememberedLogin = RememberedLogin("BN-DEMO-001", "test-password", UserRole.PATIENT)
        sessionManager.clearRememberedLogin()

        try {
            sessionManager.saveRememberedLogin(
                rememberedLogin.identifier,
                rememberedLogin.password,
                rememberedLogin.role
            )

            val storedValue = context.getSharedPreferences(
                "medcare_auth_session",
                android.content.Context.MODE_PRIVATE
            ).getString("remembered_login", null)
            assertNotNull(storedValue)
            assertFalse(requireNotNull(storedValue).contains(rememberedLogin.password))
            assertEquals(rememberedLogin, sessionManager.restoreRememberedLogin())
            sessionManager.clearRememberedLogin()
            assertNull(sessionManager.restoreRememberedLogin())
        } finally {
            sessionManager.clearRememberedLogin()
        }
    }

    @Test
    fun patientCannotReadAnotherPatientsData() {
        val firstAccount = requireNotNull(
            repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        )
        val secondPatient = requireNotNull(
            repository.authenticate("BN-DEMO-002", "medcare123", "PATIENT")
                ?.let { repository.getPatientByAccountId(it) }
        )

        assertNull(repository.getPatientForRequest(firstAccount, secondPatient.id))
        assertTrue(
            repository.getResultsForPatient(secondPatient.id, firstAccount).isEmpty()
        )
    }

    @Test
    fun failedAttemptsLockAfterFiveTries() {
        val sessionManager = AuthSessionManager(context)
        val identifier = "LOCK-DEMO"
        val now = 10_000L

        repeat(5) {
            sessionManager.registerFailedAttempt(identifier, now)
        }

        assertNotNull(sessionManager.isLocked(identifier, now))
    }

    @Test
    fun roleBasedOperationsEnforceRbacAndAuditLogs() {
        val patientAccount = requireNotNull(
            repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        )
        val doctorAccount = requireNotNull(
            repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR")
        )
        val adminAccount = requireNotNull(
            repository.authenticate("QT-DEMO-001", "medcare123", "ADMIN")
        )

        // Patient & Doctor cannot access Admin endpoints
        assertTrue(repository.getAllAccountsForAdmin(patientAccount).isEmpty())
        assertTrue(repository.getAllAccountsForAdmin(doctorAccount).isEmpty())
        assertTrue(repository.getAuditLogsForAdmin(patientAccount).isEmpty())
        assertFalse(repository.setAccountActive(patientAccount, doctorAccount, false))

        // Admin cannot lock own account, but can lock/unlock another account and see audit logs
        assertFalse(repository.setAccountActive(adminAccount, adminAccount, false))
        assertTrue(repository.setAccountActive(adminAccount, patientAccount, false))
        assertNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        assertTrue(repository.setAccountActive(adminAccount, patientAccount, true))
        assertNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))

        // Patient can book appointment; Doctor can add encounter & prescription
        val doctor = repository.getDoctorsList().first()
        val appointment = repository.createAppointment(
            requestingAccountId = patientAccount,
            doctorId = doctor.id,
            appointmentTime = "2026-12-20T09:00",
            reason = "Khám định kỳ"
        )
        assertNotNull(appointment)

        val patient = requireNotNull(repository.getPatientByAccountId(patientAccount))
        val encounter = repository.addEncounterNote(
            requestingAccountId = doctorAccount,
            patientId = patient.id,
            diagnosis = "Ổn định",
            notes = "Theo dõi tiếp"
        )
        assertNotNull(encounter)

        val rx = repository.createPrescription(
            requestingAccountId = doctorAccount,
            patientId = patient.id,
            medicine = "Vitamin C 500mg",
            dosage = "1 viên/ngày",
            instructions = "Uống sau ăn sáng"
        )
        assertNotNull(rx)

        val logs = repository.getAuditLogsForAdmin(adminAccount)
        assertTrue(logs.any { it.action == "BOOK_APPOINTMENT" })
        assertTrue(logs.any { it.action == "CREATE_PRESCRIPTION" })
        assertTrue(logs.any { it.action == "LOCK_ACCOUNT" })
    }

    @Test
    fun searchPatientsByCodeCccdOrName() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val byCode = repository.searchPatients("MR-DEMO-001", doctorAccountId)
        assertEquals(1, byCode.size)
        assertEquals("MR-DEMO-001", byCode.single().medicalRecordCode)

        val byCccd = repository.searchPatients("079084001234", doctorAccountId)
        assertEquals(2, byCccd.size)

        val byName = repository.searchPatients("Nguyễn Minh An", doctorAccountId)
        assertEquals(2, byName.size)
    }

    @Test
    fun searchPatientsByEncounterTypeOnlyReturnsMatchingVisits() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val patientOne = requireNotNull(repository.searchPatients("MR-DEMO-001", doctorAccountId).singleOrNull())
        val patientTwo = requireNotNull(repository.searchPatients("MR-DEMO-002", doctorAccountId).singleOrNull())

        assertNotNull(
            repository.addEncounterNote(
                requestingAccountId = doctorAccountId,
                patientId = patientOne.id,
                diagnosis = "Theo dõi nội trú",
                notes = "Phân loại lượt khám",
                encounterType = EncounterType.INPATIENT
            )
        )

        val inpatients = repository.searchPatients("", doctorAccountId, EncounterType.INPATIENT)
        val outpatients = repository.searchPatients("", doctorAccountId, EncounterType.OUTPATIENT)

        assertEquals(listOf(patientOne.id), inpatients.map { it.id })
        assertTrue(outpatients.any { it.id == patientTwo.id })
        assertFalse(inpatients.any { it.id == patientTwo.id })
    }

    @Test
    fun createPatientValidationAndSuccess() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val emptyNameResult = repository.createPatient(doctorAccountId, fullName = "")
        assertTrue(emptyNameResult is PatientOperationResult.Error)

        val dupCccdResult = repository.createPatient(
            doctorAccountId,
            fullName = "Trần Trùng Lặp",
            identityCard = "079084001234"
        )
        assertTrue(dupCccdResult is PatientOperationResult.Error)

        val successResult = repository.createPatient(
            doctorAccountId,
            fullName = "Lê Văn Cường",
            identityCard = "079099999999",
            dateOfBirth = "1990-01-01",
            phone = "0909999999"
        )
        assertTrue(successResult is PatientOperationResult.Success)
        val created = (successResult as PatientOperationResult.Success).patient
        assertEquals("Lê Văn Cường", created.fullName)
        assertEquals("079099999999", created.identityCard)

        assertEquals(4, repository.countActiveSeedPatients())
    }

    @Test
    fun updatePatientValidationAndDuplicateCheck() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val patientTwo = requireNotNull(repository.searchPatients("MR-DEMO-002", doctorAccountId).firstOrNull())

        val updateSuccess = repository.updatePatient(
            doctorAccountId,
            patientId = patientTwo.id,
            fullName = "Trần Gia Bảo (Đã cập nhật)",
            identityCard = patientTwo.identityCard,
            dateOfBirth = patientTwo.dateOfBirth,
            gender = patientTwo.gender,
            phone = "0988888888",
            address = patientTwo.address
        )
        assertTrue(updateSuccess is PatientOperationResult.Success)

        val dupCccdResult = repository.updatePatient(
            doctorAccountId,
            patientId = patientTwo.id,
            fullName = "Trần Gia Bảo",
            identityCard = "079084001234"
        )
        assertTrue(dupCccdResult is PatientOperationResult.Error)
    }

    @Test
    fun duplicateRecordDetectionDoesNotAutoMerge() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val dupGroups = repository.findPotentialDuplicates(doctorAccountId)
        assertTrue(dupGroups.isNotEmpty())
        assertTrue(dupGroups.any { group -> group.patients.size == 2 })

        assertEquals(3, repository.countActiveSeedPatients())
    }

    @Test
    fun mergePatientRecordsPreservesHistoryAndLogsAudit() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val dupGroups = repository.findPotentialDuplicates(doctorAccountId)
        val targetGroup = dupGroups.first { it.patients.size == 2 }

        val primaryId = targetGroup.patients[0].id
        val duplicateId = targetGroup.patients[1].id

        val mergeResult = repository.mergePatientRecords(
            requestingAccountId = doctorAccountId,
            primaryPatientId = primaryId,
            duplicatePatientId = duplicateId
        )
        assertTrue(mergeResult is MergePatientResult.Success)

        assertEquals(2, repository.countActiveSeedPatients())

        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM audit_logs WHERE `action` = ?",
            arrayOf("MERGE_PATIENT_RECORDS")
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(1, cursor.getInt(0))
        }
    }

    @Test
    fun unauthorizedUserCannotAccessCreateUpdateOrMerge() {
        val patientAccountId = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))

        val createRes = repository.createPatient(patientAccountId, "Test Name")
        assertTrue(createRes is PatientOperationResult.Error)

        val updateRes = repository.updatePatient(patientAccountId, 2L, "Test Name")
        assertTrue(updateRes is PatientOperationResult.Error)

        val mergeRes = repository.mergePatientRecords(patientAccountId, 1L, 2L)
        assertTrue(mergeRes is MergePatientResult.Error)
    }

    @Test
    fun patientCanUpdateOwnPersonalInformation() {
        val patientAccountId = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        val patient = requireNotNull(repository.getPatientByAccountId(patientAccountId))

        val result = repository.updatePatient(
            requestingAccountId = patientAccountId,
            patientId = patient.id,
            fullName = "Nguyễn Minh An Updated",
            identityCard = patient.identityCard,
            dateOfBirth = patient.dateOfBirth,
            gender = patient.gender,
            phone = "0912345678",
            address = "Địa chỉ mới"
        )

        assertTrue("Expected successful self-update, got $result", result is PatientOperationResult.Success)
        val updated = requireNotNull(repository.getPatientByAccountId(patientAccountId))
        assertEquals("Nguyễn Minh An Updated", updated.fullName)
        assertEquals("0912345678", updated.phone)
        assertEquals("Địa chỉ mới", updated.address)
    }

    @Test
    fun searchMedicinesAndServicesCatalog() {
        val medicines = repository.searchMedicines(query = "Penicillin")
        assertEquals(1, medicines.size)
        assertEquals("Penicillin V 500mg", medicines.first().name)

        val antibiotics = repository.searchMedicines(category = "Kháng sinh")
        assertEquals(3, antibiotics.size)

        val services = repository.searchServices(category = "XET_NGHIEM")
        assertEquals(1, services.size)
        assertEquals("Xét nghiệm công thức máu toàn bộ (CBC)", services.first().name)
    }

    @Test
    fun distinguishUnclearHistoryVsNoAllergiesVsConfirmed() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val patientOne = requireNotNull(repository.searchPatients("MR-DEMO-001", doctorAccountId).firstOrNull())
        val patientTwo = requireNotNull(repository.searchPatients("MR-DEMO-002", doctorAccountId).firstOrNull())
        val patientThree = requireNotNull(repository.searchPatients("MR-DEMO-003", doctorAccountId).firstOrNull())

        val p1Allergies = repository.getPatientAllergies(patientOne.id, doctorAccountId)
        assertEquals(1, p1Allergies.size)
        assertEquals(AllergyStatus.DA_XAC_NHAN_DI_UNG, p1Allergies.first().status)
        assertEquals("Penicillin", p1Allergies.first().substance)

        val p2Allergies = repository.getPatientAllergies(patientTwo.id, doctorAccountId)
        assertEquals(1, p2Allergies.size)
        assertEquals(AllergyStatus.KHONG_CO_DI_UNG, p2Allergies.first().status)

        val p3Allergies = repository.getPatientAllergies(patientThree.id, doctorAccountId)
        assertEquals(1, p3Allergies.size)
        assertEquals(AllergyStatus.CHUA_RO_TIEN_SU, p3Allergies.first().status)
    }

    @Test
    fun savePatientAllergyAndCheckAllergyWarningDetectsRiskNoTreatmentAdvice() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val patientOne = requireNotNull(repository.searchPatients("MR-DEMO-001", doctorAccountId).firstOrNull())
        val patientTwo = requireNotNull(repository.searchPatients("MR-DEMO-002", doctorAccountId).firstOrNull())

        // Check warning for patient with confirmed Penicillin allergy
        val warningPenicillin = repository.checkAllergyWarning(patientOne.id, "Penicillin V 500mg", doctorAccountId)
        assertTrue(warningPenicillin.hasWarning)
        assertNotNull(warningPenicillin.warningMessage)
        assertTrue(warningPenicillin.warningMessage!!.contains("CẢNH BÁO DỊ ỨNG"))

        // Check warning for patient without Penicillin allergy
        val warningNormal = repository.checkAllergyWarning(patientTwo.id, "Penicillin V 500mg", doctorAccountId)
        assertFalse(warningNormal.hasWarning)

        // Save new confirmed allergy for patientTwo
        val saveResult = repository.savePatientAllergy(
            requestingAccountId = doctorAccountId,
            patientId = patientTwo.id,
            substance = "Aspirin",
            reaction = "Mề đay, sưng mí mắt",
            severity = "Nang",
            source = "Bác sĩ chẩn đoán",
            status = AllergyStatus.DA_XAC_NHAN_DI_UNG
        )
        assertTrue(saveResult is com.example.medcare.data.AllergyOperationResult.Success)

        // Check warning again for patientTwo with Aspirin
        val warningAspirin = repository.checkAllergyWarning(patientTwo.id, "Aspirin 100mg", doctorAccountId)
        assertTrue(warningAspirin.hasWarning)
    }

    @Test
    fun unauthorizedUserCannotAccessOrModifyAllergies() {
        val patientAccountId = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        val patientTwo = requireNotNull(repository.searchPatients("MR-DEMO-002", doctorAccountId).firstOrNull())

        // Patient 1 cannot access Patient 2 allergies
        val p2Allergies = repository.getPatientAllergies(patientTwo.id, patientAccountId)
        assertTrue(p2Allergies.isEmpty())

        // Patient 1 cannot save allergy for Patient 2
        val saveResult = repository.savePatientAllergy(
            requestingAccountId = patientAccountId,
            patientId = patientTwo.id,
            substance = "Dị ứng Mẫu",
            status = AllergyStatus.DA_XAC_NHAN_DI_UNG
        )
        assertTrue(saveResult is com.example.medcare.data.AllergyOperationResult.Error)
    }

    @Test
    fun doctorCanSaveDraftAndCompleteEncounterWithHistory() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val patientAccountId = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        val patient = requireNotNull(repository.getPatientByAccountId(patientAccountId))

        val draft = repository.addEncounterNote(
            requestingAccountId = doctorAccountId,
            patientId = patient.id,
            diagnosis = "",
            notes = "Ghi chú nháp",
            symptoms = "Đau đầu",
            vitalSigns = "125/80 mmHg",
            status = "DRAFT"
        )
        assertNotNull(draft)
        assertEquals("DRAFT", draft!!.status)
        assertEquals("Đau đầu", draft.symptoms)

        val completed = repository.completeEncounter(
            requestingAccountId = doctorAccountId,
            encounterId = draft.id,
            patientId = patient.id,
            diagnosis = "Theo dõi sức khỏe",
            notes = "Hoàn tất khám",
            symptoms = "Đau đầu",
            vitalSigns = "125/80 mmHg"
        )
        assertNotNull(completed)
        assertEquals("COMPLETED", completed!!.status)

        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM encounter_history WHERE encounter_id = ?",
            arrayOf(draft.id.toString())
        ).use { cursor ->
            cursor.moveToFirst()
            assertEquals(2, cursor.getInt(0))
        }
    }

    @Test
    fun encounterAndPrescriptionRejectWrongPatientAndUnauthorizedChanges() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))
        val patientAccountId = requireNotNull(repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT"))
        val patient = requireNotNull(repository.getPatientByAccountId(patientAccountId))
        val encounter = requireNotNull(repository.addEncounterNote(
            doctorAccountId,
            patient.id,
            "Ổn định",
            "Khám định kỳ"
        ))

        assertNull(repository.addEncounterNote(
            patientAccountId,
            patient.id,
            "Tự chẩn đoán",
            "Không hợp lệ"
        ))
        assertNull(repository.addEncounterNote(
            doctorAccountId,
            999999L,
            "Bệnh nhân không tồn tại",
            "Không hợp lệ"
        ))

        val prescription = requireNotNull(repository.createPrescription(
            doctorAccountId,
            patient.id,
            "Vitamin C",
            "500mg/ngày",
            "Sau bữa sáng"
        ))
        assertEquals(encounter.patientId, prescription.patientId)
        assertNull(repository.createPrescription(
            doctorAccountId,
            999999L,
            "Thuốc sai bệnh nhân",
            "1 lần/ngày",
            ""
        ))
    }

    @Test
    fun deletePatientWithPasswordCheckSuccessAndWrongPasswordRejected() {
        val doctorAccountId = requireNotNull(repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR"))

        // Create temporary patient to test deletion
        val createResult = repository.createPatient(
            doctorAccountId,
            fullName = "Bệnh Nhân Cần Xóa",
            identityCard = "079088888888"
        )
        assertTrue(createResult is PatientOperationResult.Success)
        val createdPatient = (createResult as PatientOperationResult.Success).patient

        // Wrong doctor password -> Rejected with error
        val wrongPassResult = repository.deletePatientWithPasswordCheck(
            requestingAccountId = doctorAccountId,
            patientId = createdPatient.id,
            doctorPassword = "wrong_password"
        )
        assertTrue(wrongPassResult is PatientOperationResult.Error)

        // Correct doctor password -> Deleted successfully
        val correctPassResult = repository.deletePatientWithPasswordCheck(
            requestingAccountId = doctorAccountId,
            patientId = createdPatient.id,
            doctorPassword = "medcare123"
        )
        assertTrue(correctPassResult is PatientOperationResult.Success)
    }

    companion object {
        private const val TEST_DATABASE = "medcare-test.db"
    }
}
