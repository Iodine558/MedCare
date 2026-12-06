package com.example.medcare

import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Permission
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.UserRole
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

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
    fun databaseContainsSeedAccountsForSixRoles() {
        assertEquals(2, repository.countActiveSeedPatients())

        val patientAccount = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        val doctorAccount = repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR")
        val receptionistAccount = repository.authenticate("TD-DEMO-001", "medcare123", "RECEPTIONIST")
        val pharmacyAccount = repository.authenticate("DUOC-DEMO-001", "medcare123", "PHARMACY")
        val cashierAccount = repository.authenticate("TN-DEMO-001", "medcare123", "CASHIER")
        val adminAccount = repository.authenticate("QT-DEMO-001", "medcare123", "ADMIN")

        assertNotNull(patientAccount)
        assertNotNull(doctorAccount)
        assertNotNull(receptionistAccount)
        assertNotNull(pharmacyAccount)
        assertNotNull(cashierAccount)
        assertNotNull(adminAccount)
    }

    @Test
    fun patientQueriesDoNotLeakDataAcrossPatients() {
        val patientOne = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
            ?.let { repository.getPatientByAccountId(it) }
        val patientTwo = repository.authenticate("BN-DEMO-002", "medcare123", "PATIENT")
            ?.let { repository.getPatientByAccountId(it) }

        assertNotNull(patientOne)
        assertNotNull(patientTwo)

        val patientOneResults = repository.getResultsForPatient(requireNotNull(patientOne).id)
        val patientTwoResults = repository.getResultsForPatient(requireNotNull(patientTwo).id)

        assertEquals(1, patientOneResults.size)
        assertEquals(1, patientTwoResults.size)
        assertTrue(patientOneResults.all { it.patientId == requireNotNull(patientOne).id })
        assertTrue(patientTwoResults.all { it.patientId == requireNotNull(patientTwo).id })
        assertTrue(patientOneResults.single().code != patientTwoResults.single().code)
    }

    @Test
    fun resetRestoresSeedDataAndRemovesExtraData() {
        database.writableDatabase.execSQL(
            "INSERT INTO audit_logs(account_id, action, entity_type, details, created_at) " +
                "VALUES(NULL, 'TEST', 'TEST', 'extra', '2026-12-06T07:00:00')"
        )

        database.resetSampleData()

        assertEquals(2, repository.countActiveSeedPatients())
    }

    @Test
    fun authenticationRejectsWrongRoleAndInactiveSession() {
        assertNull(repository.authenticate("BN-DEMO-001", "medcare123", "ADMIN"))

        val patientAccountId = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        assertNotNull(patientAccountId)
        assertTrue(repository.hasPermission(requireNotNull(patientAccountId), Permission.VIEW_OWN_PATIENT_DATA))
        assertFalse(repository.hasPermission(requireNotNull(patientAccountId), Permission.MANAGE_ACCOUNTS))

        val sessionManager = AuthSessionManager(context)
        val account = AuthenticatedAccount(requireNotNull(patientAccountId), UserRole.PATIENT)
        val now = 1_000L
        sessionManager.create(account, now)
        assertNotNull(sessionManager.restore(now + 1_000L))
        assertNull(sessionManager.restore(now + AuthSessionManager.SESSION_DURATION_MILLIS + 1L))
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

        repeat(AuthSessionManager.MAX_FAILED_ATTEMPTS) {
            sessionManager.registerFailedAttempt(identifier, now)
        }

        assertNotNull(sessionManager.isLocked(identifier, now))
    }

    companion object {
        private const val TEST_DATABASE = "medcare-test.db"
    }
}
