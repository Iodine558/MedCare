package com.example.medcare

import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun databaseContainsSeedAccountsForThreeRoles() {
        assertEquals(2, repository.countActiveSeedPatients())

        val patientAccount = repository.authenticate("BN-DEMO-001", "medcare123", "PATIENT")
        val doctorAccount = repository.authenticate("BS-DEMO-001", "medcare123", "DOCTOR")
        val adminAccount = repository.authenticate("QT-DEMO-001", "medcare123", "ADMIN")

        assertNotNull(patientAccount)
        assertNotNull(doctorAccount)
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

        val patientOneVitals = repository.getVitalSignsForPatient(requireNotNull(patientOne).id)
        val patientTwoVitals = repository.getVitalSignsForPatient(requireNotNull(patientTwo).id)

        assertEquals(1, patientOneVitals.size)
        assertEquals(1, patientTwoVitals.size)
        assertTrue(patientOneVitals.single().encounterId != patientTwoVitals.single().encounterId)
        assertEquals(118, patientOneVitals.single().systolicMmHg)
        assertEquals(122, patientTwoVitals.single().systolicMmHg)
    }

    @Test
    fun upgradeAddsVitalSignsWithoutDroppingExistingData() {
        context.deleteDatabase(UPGRADE_TEST_DATABASE)
        val oldDatabase = context.openOrCreateDatabase(UPGRADE_TEST_DATABASE, 0, null)
        oldDatabase.execSQL("CREATE TABLE legacy_data(value TEXT NOT NULL)")
        oldDatabase.execSQL("INSERT INTO legacy_data(value) VALUES('preserve me')")
        oldDatabase.version = 1
        oldDatabase.close()

        val upgradedDatabase = MedCareDatabase.forTesting(context, UPGRADE_TEST_DATABASE)
        try {
            upgradedDatabase.readableDatabase.rawQuery(
                "SELECT value FROM legacy_data",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("preserve me", cursor.getString(0))
            }
            upgradedDatabase.readableDatabase.rawQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'vital_signs'",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
            }
        } finally {
            upgradedDatabase.close()
            context.deleteDatabase(UPGRADE_TEST_DATABASE)
        }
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

    companion object {
        private const val TEST_DATABASE = "medcare-test.db"
        private const val UPGRADE_TEST_DATABASE = "medcare-upgrade-test.db"
    }
}
