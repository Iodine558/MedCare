package com.example.medcare.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

class MedCareDatabase private constructor(
    context: Context,
    databaseName: String
) : SQLiteOpenHelper(context.applicationContext, databaseName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE roles (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                code TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                role_id INTEGER NOT NULL,
                username TEXT NOT NULL UNIQUE,
                identifier TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY(role_id) REFERENCES roles(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE patients (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER UNIQUE,
                medical_record_code TEXT NOT NULL UNIQUE,
                full_name TEXT NOT NULL,
                date_of_birth TEXT,
                gender TEXT,
                phone TEXT,
                address TEXT,
                FOREIGN KEY(account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE allergies (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                patient_id INTEGER NOT NULL,
                substance TEXT NOT NULL,
                reaction TEXT,
                severity TEXT NOT NULL,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE doctors (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER NOT NULL UNIQUE,
                license_code TEXT NOT NULL UNIQUE,
                full_name TEXT NOT NULL,
                specialty TEXT,
                FOREIGN KEY(account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE appointments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                appointment_code TEXT NOT NULL UNIQUE,
                patient_id INTEGER NOT NULL,
                doctor_id INTEGER NOT NULL,
                appointment_time TEXT NOT NULL,
                status TEXT NOT NULL,
                reason TEXT,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE encounters (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                encounter_code TEXT NOT NULL UNIQUE,
                appointment_id INTEGER UNIQUE,
                patient_id INTEGER NOT NULL,
                doctor_id INTEGER NOT NULL,
                encounter_time TEXT NOT NULL,
                diagnosis TEXT,
                notes TEXT,
                FOREIGN KEY(appointment_id) REFERENCES appointments(id)
                    ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        createVitalSignsTable(db)
        db.execSQL(
            """
            CREATE TABLE prescriptions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                prescription_code TEXT NOT NULL UNIQUE,
                encounter_id INTEGER NOT NULL,
                patient_id INTEGER NOT NULL,
                doctor_id INTEGER NOT NULL,
                medicine TEXT NOT NULL,
                dosage TEXT,
                instructions TEXT,
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE orders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                order_code TEXT NOT NULL UNIQUE,
                encounter_id INTEGER NOT NULL,
                patient_id INTEGER NOT NULL,
                doctor_id INTEGER NOT NULL,
                order_type TEXT NOT NULL,
                description TEXT NOT NULL,
                status TEXT NOT NULL,
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE results (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                result_code TEXT NOT NULL UNIQUE,
                order_id INTEGER NOT NULL UNIQUE,
                encounter_id INTEGER NOT NULL,
                patient_id INTEGER NOT NULL,
                result_value TEXT,
                unit TEXT,
                reference_range TEXT,
                status TEXT NOT NULL,
                result_time TEXT,
                FOREIGN KEY(order_id) REFERENCES orders(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE charges (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                charge_code TEXT NOT NULL UNIQUE,
                encounter_id INTEGER,
                patient_id INTEGER NOT NULL,
                description TEXT NOT NULL,
                amount_minor INTEGER NOT NULL CHECK(amount_minor >= 0),
                status TEXT NOT NULL,
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE audit_logs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER,
                action TEXT NOT NULL,
                entity_type TEXT NOT NULL,
                entity_id TEXT,
                details TEXT,
                created_at TEXT NOT NULL,
                FOREIGN KEY(account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )
        createIndexes(db)
        db.beginTransaction()
        try {
            seedDatabase(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2 && newVersion >= 2) {
            createVitalSignsTable(db)
            db.execSQL(
                "CREATE INDEX idx_vital_signs_encounter_time " +
                    "ON vital_signs(encounter_id, measured_at DESC)"
            )
        }
    }

    private fun createVitalSignsTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE vital_signs (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                encounter_id INTEGER NOT NULL,
                measured_at TEXT NOT NULL,
                systolic_mm_hg INTEGER CHECK(systolic_mm_hg BETWEEN 0 AND 300),
                diastolic_mm_hg INTEGER CHECK(diastolic_mm_hg BETWEEN 0 AND 300),
                heart_rate_bpm INTEGER CHECK(heart_rate_bpm BETWEEN 0 AND 300),
                temperature_celsius REAL CHECK(temperature_celsius BETWEEN 20 AND 50),
                respiratory_rate_bpm INTEGER CHECK(respiratory_rate_bpm BETWEEN 0 AND 100),
                oxygen_saturation_percent REAL CHECK(oxygen_saturation_percent BETWEEN 0 AND 100),
                weight_kg REAL CHECK(weight_kg > 0),
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX idx_accounts_role ON accounts(role_id)")
        db.execSQL("CREATE INDEX idx_patients_account ON patients(account_id)")
        db.execSQL("CREATE INDEX idx_allergies_patient ON allergies(patient_id)")
        db.execSQL("CREATE INDEX idx_appointments_patient ON appointments(patient_id)")
        db.execSQL("CREATE INDEX idx_appointments_doctor ON appointments(doctor_id)")
        db.execSQL("CREATE INDEX idx_encounters_patient ON encounters(patient_id)")
        db.execSQL("CREATE INDEX idx_encounters_doctor ON encounters(doctor_id)")
        db.execSQL("CREATE INDEX idx_prescriptions_patient ON prescriptions(patient_id)")
        db.execSQL("CREATE INDEX idx_orders_patient ON orders(patient_id)")
        db.execSQL("CREATE INDEX idx_results_patient ON results(patient_id)")
        db.execSQL("CREATE INDEX idx_charges_patient ON charges(patient_id)")
        db.execSQL("CREATE INDEX idx_audit_account ON audit_logs(account_id)")
        db.execSQL(
            "CREATE INDEX idx_vital_signs_encounter_time " +
                "ON vital_signs(encounter_id, measured_at DESC)"
        )
    }

    fun resetSampleData() {
        writableDatabase.beginTransaction()
        try {
            val db = writableDatabase
            db.execSQL("DELETE FROM audit_logs")
            db.execSQL("DELETE FROM charges")
            db.execSQL("DELETE FROM results")
            db.execSQL("DELETE FROM orders")
            db.execSQL("DELETE FROM prescriptions")
            db.execSQL("DELETE FROM encounters")
            db.execSQL("DELETE FROM appointments")
            db.execSQL("DELETE FROM doctors")
            db.execSQL("DELETE FROM allergies")
            db.execSQL("DELETE FROM patients")
            db.execSQL("DELETE FROM accounts")
            db.execSQL("DELETE FROM roles")
            seedDatabase(db)
            db.setTransactionSuccessful()
        } finally {
            writableDatabase.endTransaction()
        }
    }

    private fun seedDatabase(db: SQLiteDatabase) {
            val patientRole = insertRole(db, "PATIENT", "Bệnh nhân")
            val doctorRole = insertRole(db, "DOCTOR", "Bác sĩ")
            val adminRole = insertRole(db, "ADMIN", "Quản trị")

            val patientOneAccount = insertAccount(
                db, patientRole, "patient.demo", "BN-DEMO-001", "medcare123"
            )
            val patientTwoAccount = insertAccount(
                db, patientRole, "patient.two", "BN-DEMO-002", "medcare123"
            )
            val doctorAccount = insertAccount(
                db, doctorRole, "doctor.demo", "BS-DEMO-001", "medcare123"
            )
            val adminAccount = insertAccount(
                db, adminRole, "admin.demo", "QT-DEMO-001", "medcare123"
            )

            val patientOne = insertPatient(
                db, patientOneAccount, "MR-DEMO-001", "Nguyễn Minh An",
                "1995-04-18", "Nữ", "0900000001", "123 Hư cấu, Quận 1, TP.HCM"
            )
            val patientTwo = insertPatient(
                db, patientTwoAccount, "MR-DEMO-002", "Trần Gia Bảo",
                "1988-09-22", "Nam", "0900000002", "456 Hư cấu, Quận 3, TP.HCM"
            )
            val doctor = insertDoctor(
                db, doctorAccount, "LIC-DEMO-001", "BS. Lê Thu Hà", "Nội tổng quát"
            )

            insertAllergy(db, patientOne, "Penicillin", "Phát ban", "Cao")
            insertAllergy(db, patientTwo, "Tôm", "Mề đay", "Trung bình")

            val appointmentOne = insertAppointment(
                db, "APT-DEMO-001", patientOne, doctor,
                "2026-12-08T09:00:00", "DA_XAC_NHAN", "Khám định kỳ"
            )
            val appointmentTwo = insertAppointment(
                db, "APT-DEMO-002", patientTwo, doctor,
                "2026-12-09T10:30:00", "CHO_KHAM", "Khó thở nhẹ"
            )

            val encounterOne = insertEncounter(
                db, "ENC-DEMO-001", appointmentOne, patientOne, doctor,
                "2026-12-08T09:15:00", "Theo dõi sức khỏe",
                "Bệnh nhân mẫu; không dùng dữ liệu thật."
            )
            val encounterTwo = insertEncounter(
                db, "ENC-DEMO-002", appointmentTwo, patientTwo, doctor,
                "2026-12-09T10:45:00", "Theo dõi triệu chứng hô hấp",
                "Kết quả khám mẫu; không dùng dữ liệu thật."
            )

            insertVitalSigns(
                db, encounterOne, "2026-12-08T09:15:00",
                118, 76, 72, 36.7, 16, 98.0, 64.5
            )
            insertVitalSigns(
                db, encounterTwo, "2026-12-09T10:45:00",
                122, 80, 84, 37.1, 18, 97.0, 71.2
            )

            insertPrescription(
                db, "RX-DEMO-001", encounterOne, patientOne, doctor,
                "Vitamin C", "500mg/ngày", "Uống 1 viên sau bữa sáng trong 7 ngày"
            )
            insertPrescription(
                db, "RX-DEMO-002", encounterTwo, patientTwo, doctor,
                "Paracetamol", "500mg khi cần", "Không quá 3 viên/ngày"
            )

            val orderOne = insertOrder(
                db, "ORD-DEMO-001", encounterOne, patientOne, doctor,
                "XET_NGHIEM", "Xét nghiệm máu tổng quát", "DA_CO_KET_QUA"
            )
            val orderTwo = insertOrder(
                db, "ORD-DEMO-002", encounterTwo, patientTwo, doctor,
                "CHAN_DOAN_HINH_ANH", "Chụp X-quang ngực", "DA_CO_KET_QUA"
            )

            insertResult(
                db, "RES-DEMO-001", orderOne, encounterOne, patientOne,
                "7.2", "g/dL", "12-16", "BINH_THUONG", "2026-12-08T10:00:00"
            )
            insertResult(
                db, "RES-DEMO-002", orderTwo, encounterTwo, patientTwo,
                "Không phát hiện bất thường", null, null, "DA_KET_THUC",
                "2026-12-09T11:30:00"
            )

            insertCharge(
                db, "CH-DEMO-001", encounterOne, patientOne,
                "Khám và xét nghiệm mẫu", 350000, "DA_THANH_TOAN"
            )
            insertCharge(
                db, "CH-DEMO-002", encounterTwo, patientTwo,
                "Khám và chụp X-quang mẫu", 420000, "CHUA_THANH_TOAN"
            )

            insertAudit(
                db, adminAccount, "RESET_SEED", "DATABASE", null,
                "Khởi tạo dữ liệu mẫu hư cấu", "2026-12-06T07:00:00"
            )
    }

    private fun insertRole(db: SQLiteDatabase, code: String, name: String): Long =
        db.insertOrThrow(
            "roles",
            null,
            ContentValues().apply {
                put("code", code)
                put("name", name)
            }
        )

    private fun insertAccount(
        db: SQLiteDatabase,
        roleId: Long,
        username: String,
        identifier: String,
        password: String
    ): Long = db.insertOrThrow(
        "accounts",
        null,
        ContentValues().apply {
            put("role_id", roleId)
            put("username", username)
            put("identifier", identifier)
            put("password_hash", sha256(password))
            put("active", 1)
        }
    )

    private fun insertPatient(
        db: SQLiteDatabase,
        accountId: Long,
        code: String,
        name: String,
        dob: String,
        gender: String,
        phone: String,
        address: String
    ): Long = db.insertOrThrow(
        "patients",
        null,
        ContentValues().apply {
            put("account_id", accountId)
            put("medical_record_code", code)
            put("full_name", name)
            put("date_of_birth", dob)
            put("gender", gender)
            put("phone", phone)
            put("address", address)
        }
    )

    private fun insertDoctor(
        db: SQLiteDatabase,
        accountId: Long,
        code: String,
        name: String,
        specialty: String
    ): Long = db.insertOrThrow(
        "doctors",
        null,
        ContentValues().apply {
            put("account_id", accountId)
            put("license_code", code)
            put("full_name", name)
            put("specialty", specialty)
        }
    )

    private fun insertAllergy(
        db: SQLiteDatabase,
        patientId: Long,
        substance: String,
        reaction: String,
        severity: String
    ): Long = db.insertOrThrow(
        "allergies",
        null,
        ContentValues().apply {
            put("patient_id", patientId)
            put("substance", substance)
            put("reaction", reaction)
            put("severity", severity)
        }
    )

    private fun insertAppointment(
        db: SQLiteDatabase,
        code: String,
        patientId: Long,
        doctorId: Long,
        time: String,
        status: String,
        reason: String
    ): Long = db.insertOrThrow(
        "appointments",
        null,
        ContentValues().apply {
            put("appointment_code", code)
            put("patient_id", patientId)
            put("doctor_id", doctorId)
            put("appointment_time", time)
            put("status", status)
            put("reason", reason)
        }
    )

    private fun insertEncounter(
        db: SQLiteDatabase,
        code: String,
        appointmentId: Long,
        patientId: Long,
        doctorId: Long,
        time: String,
        diagnosis: String,
        notes: String
    ): Long = db.insertOrThrow(
        "encounters",
        null,
        ContentValues().apply {
            put("encounter_code", code)
            put("appointment_id", appointmentId)
            put("patient_id", patientId)
            put("doctor_id", doctorId)
            put("encounter_time", time)
            put("diagnosis", diagnosis)
            put("notes", notes)
        }
    )

    private fun insertVitalSigns(
        db: SQLiteDatabase,
        encounterId: Long,
        measuredAt: String,
        systolicMmHg: Int,
        diastolicMmHg: Int,
        heartRateBpm: Int,
        temperatureCelsius: Double,
        respiratoryRateBpm: Int,
        oxygenSaturationPercent: Double,
        weightKg: Double
    ): Long = db.insertOrThrow(
        "vital_signs",
        null,
        ContentValues().apply {
            put("encounter_id", encounterId)
            put("measured_at", measuredAt)
            put("systolic_mm_hg", systolicMmHg)
            put("diastolic_mm_hg", diastolicMmHg)
            put("heart_rate_bpm", heartRateBpm)
            put("temperature_celsius", temperatureCelsius)
            put("respiratory_rate_bpm", respiratoryRateBpm)
            put("oxygen_saturation_percent", oxygenSaturationPercent)
            put("weight_kg", weightKg)
        }
    )

    private fun insertPrescription(
        db: SQLiteDatabase,
        code: String,
        encounterId: Long,
        patientId: Long,
        doctorId: Long,
        medicine: String,
        dosage: String,
        instructions: String
    ): Long = db.insertOrThrow(
        "prescriptions",
        null,
        ContentValues().apply {
            put("prescription_code", code)
            put("encounter_id", encounterId)
            put("patient_id", patientId)
            put("doctor_id", doctorId)
            put("medicine", medicine)
            put("dosage", dosage)
            put("instructions", instructions)
        }
    )

    private fun insertOrder(
        db: SQLiteDatabase,
        code: String,
        encounterId: Long,
        patientId: Long,
        doctorId: Long,
        type: String,
        description: String,
        status: String
    ): Long = db.insertOrThrow(
        "orders",
        null,
        ContentValues().apply {
            put("order_code", code)
            put("encounter_id", encounterId)
            put("patient_id", patientId)
            put("doctor_id", doctorId)
            put("order_type", type)
            put("description", description)
            put("status", status)
        }
    )

    private fun insertResult(
        db: SQLiteDatabase,
        code: String,
        orderId: Long,
        encounterId: Long,
        patientId: Long,
        value: String,
        unit: String?,
        referenceRange: String?,
        status: String,
        time: String
    ): Long = db.insertOrThrow(
        "results",
        null,
        ContentValues().apply {
            put("result_code", code)
            put("order_id", orderId)
            put("encounter_id", encounterId)
            put("patient_id", patientId)
            put("result_value", value)
            unit?.let { put("unit", it) }
            referenceRange?.let { put("reference_range", it) }
            put("status", status)
            put("result_time", time)
        }
    )

    private fun insertCharge(
        db: SQLiteDatabase,
        code: String,
        encounterId: Long,
        patientId: Long,
        description: String,
        amountMinor: Int,
        status: String
    ): Long = db.insertOrThrow(
        "charges",
        null,
        ContentValues().apply {
            put("charge_code", code)
            put("encounter_id", encounterId)
            put("patient_id", patientId)
            put("description", description)
            put("amount_minor", amountMinor)
            put("status", status)
        }
    )

    private fun insertAudit(
        db: SQLiteDatabase,
        accountId: Long,
        action: String,
        entityType: String,
        entityId: String?,
        details: String,
        createdAt: String
    ): Long = db.insertOrThrow(
        "audit_logs",
        null,
        ContentValues().apply {
            put("account_id", accountId)
            put("action", action)
            put("entity_type", entityType)
            entityId?.let { put("entity_id", it) }
            put("details", details)
            put("created_at", createdAt)
        }
    )

    companion object {
        const val DATABASE_NAME = "medcare.db"
        const val DATABASE_VERSION = 2

        @Volatile
        private var instance: MedCareDatabase? = null

        fun getInstance(context: Context): MedCareDatabase =
            instance ?: synchronized(this) {
                instance ?: MedCareDatabase(context, DATABASE_NAME).also { instance = it }
            }

        internal fun forTesting(context: Context, databaseName: String): MedCareDatabase =
            MedCareDatabase(context, databaseName)

        fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
