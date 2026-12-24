package com.example.medcare.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.LocalTime

class MedCareDatabase private constructor(
    context: Context,
    databaseName: String
) : SQLiteOpenHelper(context.applicationContext, databaseName, null, DATABASE_VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        if (hasTable(db, "patients") && !hasColumn(db, "patients", "identity_card")) {
            db.execSQL("ALTER TABLE patients ADD COLUMN identity_card TEXT")
        }
        if (db.isReadOnly) return
        if (hasTable(db, "accounts")) createNotificationTables(db)
        ensureQueueColumns(db)
        ensureEncounterType(db)
        ensureCareTables(db)
        if (listOf("roles", "accounts", "doctors", "appointments", "encounters", "results").all { hasTable(db, it) }) {
            db.beginTransaction()
            try {
                repairLegacySeed(db)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    /** Có bản phát hành cũ mang số phiên bản mới nhất nhưng thiếu các cột này, nên `onUpgrade` không chạy. */
    private fun ensureQueueColumns(db: SQLiteDatabase) {
        if (!hasTable(db, "appointments")) return
        listOf(
            "queue_number INTEGER",
            "room_name TEXT DEFAULT 'Phòng khám 204'",
            "checked_in_at TEXT",
            "checkin_qr_token TEXT",
            "checkin_qr_expires_at TEXT"
        ).forEach { definition ->
            if (!hasColumn(db, "appointments", definition.substringBefore(' '))) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN $definition")
            }
        }
    }

    /** Bản 13: ngày kê đơn, BHYT theo lịch, vắng mặt trong hàng đợi, ảnh kết quả, tách viện phí và đánh giá bác sĩ. */
    private fun ensureCareTables(db: SQLiteDatabase) {
        val required = listOf("patients", "doctors", "appointments", "encounters", "prescriptions", "results", "charges")
        if (!required.all { hasTable(db, it) }) return
        listOf(
            "appointments" to "use_insurance INTEGER NOT NULL DEFAULT 0",
            "appointments" to "xray_suggested INTEGER NOT NULL DEFAULT 0",
            "appointments" to "queue_order REAL",
            "appointments" to "absent_until INTEGER",
            "appointments" to "skip_count INTEGER NOT NULL DEFAULT 0",
            "prescriptions" to "prescribed_at TEXT",
            "prescriptions" to "start_date TEXT",
            "prescriptions" to "duration_days INTEGER",
            "results" to "image_ref TEXT",
            "charges" to "insurance_minor INTEGER NOT NULL DEFAULT 0",
            "charges" to "created_at TEXT",
            "charges" to "paid_at TEXT"
        ).forEach { (table, definition) ->
            if (!hasColumn(db, table, definition.substringBefore(' '))) {
                db.execSQL("ALTER TABLE $table ADD COLUMN $definition")
            }
        }
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS doctor_reviews (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                appointment_id INTEGER NOT NULL UNIQUE,
                patient_id INTEGER NOT NULL,
                doctor_id INTEGER NOT NULL,
                rating INTEGER NOT NULL CHECK(rating BETWEEN 1 AND 5),
                reasons TEXT,
                comment TEXT,
                is_complaint INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL CHECK(status IN ('PENDING', 'APPROVED', 'REJECTED')),
                reject_reason TEXT,
                created_at TEXT NOT NULL,
                moderated_at TEXT,
                CHECK(status != 'REJECTED' OR LENGTH(TRIM(COALESCE(reject_reason, ''))) > 0),
                CHECK(rating > 2 OR LENGTH(TRIM(COALESCE(reasons, ''))) > 0),
                FOREIGN KEY(appointment_id) REFERENCES appointments(id) ON DELETE CASCADE,
                FOREIGN KEY(patient_id) REFERENCES patients(id) ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS review_media (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                review_id INTEGER NOT NULL,
                media_ref TEXT NOT NULL,
                mime TEXT NOT NULL,
                FOREIGN KEY(review_id) REFERENCES doctor_reviews(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reviews_doctor ON doctor_reviews(doctor_id, status)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_reviews_status ON doctor_reviews(status)")
        backfillCareData(db)
    }

    /** Điền ngày cho dữ liệu cũ theo thời điểm khám; dòng đã có ngày thì giữ nguyên. */
    private fun backfillCareData(db: SQLiteDatabase) {
        data class OldPrescription(val id: Long, val dosage: String?, val instructions: String?, val time: String)
        val old = mutableListOf<OldPrescription>()
        db.rawQuery(
            """
            SELECT p.id, p.dosage, p.instructions, e.encounter_time FROM prescriptions p
            JOIN encounters e ON e.id = p.encounter_id WHERE p.prescribed_at IS NULL
            """.trimIndent(), null
        ).use { while (it.moveToNext()) old += OldPrescription(it.getLong(0), it.getString(1), it.getString(2), it.getString(3)) }
        old.forEach {
            db.update(
                "prescriptions",
                ContentValues().apply {
                    put("prescribed_at", it.time)
                    put("start_date", it.time.take(10))
                    PrescriptionSchedule.parseDays(it.dosage, it.instructions)?.let { days -> put("duration_days", days) }
                },
                "id = ?", arrayOf(it.id.toString())
            )
        }
        db.execSQL(
            """
            UPDATE charges SET created_at = (SELECT encounter_time FROM encounters WHERE encounters.id = charges.encounter_id)
            WHERE created_at IS NULL AND encounter_id IS NOT NULL
            """.trimIndent()
        )
        db.execSQL("UPDATE charges SET paid_at = created_at WHERE paid_at IS NULL AND status = 'DA_THANH_TOAN'")
        db.execSQL(
            """
            UPDATE appointments SET checked_in_at = SUBSTR(appointment_time, 12, 5)
            WHERE appointment_code IN ('APT-DEMO-001', 'APT-DEMO-002') AND status = 'HOAN_THANH' AND checked_in_at IS NULL
            """.trimIndent()
        )
        db.execSQL("UPDATE results SET image_ref = 'demo:xray_chest' WHERE result_code = 'RES-DEMO-002' AND image_ref IS NULL")
        seedDemoRevenue(db)
    }

    /** Viện phí mẫu 11 tháng trước để báo cáo có số liệu so sánh; gắn hồ sơ mẫu không có tài khoản. */
    private fun seedDemoRevenue(db: SQLiteDatabase) {
        val patientId = db.rawQuery(
            """
            SELECT id FROM patients WHERE medical_record_code = 'MR-DEMO-003'
              AND EXISTS (SELECT 1 FROM charges WHERE charge_code = 'CH-DEMO-001')
              AND NOT EXISTS (SELECT 1 FROM charges WHERE charge_code = 'CH-DEMO-101')
            """.trimIndent(), null
        ).use { if (it.moveToFirst()) it.getLong(0) else null } ?: return
        val today = LocalDateTime.now().toLocalDate()
        val amounts = listOf(350_000, 600_000, 450_000, 800_000, 300_000, 550_000)
        repeat(22) { index ->
            val day = today.minusMonths(1L + index / 2).withDayOfMonth(if (index % 2 == 0) 6 else 20)
            val total = amounts[index % amounts.size]
            val split = BillingRules.split(total, if (index % 2 == 0) 80 else 0)
            db.insertOrThrow(
                "charges", null,
                ContentValues().apply {
                    put("charge_code", "CH-DEMO-${101 + index}")
                    put("patient_id", patientId)
                    put("description", "Khám bệnh (dữ liệu mẫu)")
                    put("amount_minor", split.total)
                    put("insurance_minor", split.insurance)
                    put("status", BillingRules.PAID)
                    put("created_at", "${day}T09:00:00")
                    put("paid_at", "${day}T10:00:00")
                }
            )
        }
    }

    private fun ensureEncounterType(db: SQLiteDatabase) {
        if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "encounter_type")) {
            db.execSQL("ALTER TABLE encounters ADD COLUMN encounter_type TEXT NOT NULL DEFAULT 'OUTPATIENT'")
        }
    }

    /** Các bản cài cũ không có bảng thông báo vì `onUpgrade` chưa từng tạo. */
    private fun createNotificationTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS notifications (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                recipient_account_id INTEGER NOT NULL,
                sender_account_id INTEGER,
                title TEXT NOT NULL,
                message TEXT NOT NULL,
                type TEXT NOT NULL,
                is_read INTEGER NOT NULL DEFAULT 0,
                created_at TEXT NOT NULL,
                FOREIGN KEY(recipient_account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_notifications_recipient ON notifications(recipient_account_id, is_read)")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS patient_notifications (
                source TEXT NOT NULL,
                account_id INTEGER NOT NULL,
                event_id INTEGER NOT NULL,
                received_at INTEGER NOT NULL,
                is_read INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY(source, account_id, event_id)
            )
            """.trimIndent()
        )
    }

    /** Chỉ chạm vào bản ghi mẫu mang mã DEMO của các phiên bản trước. */
    private fun repairLegacySeed(db: SQLiteDatabase) {
        db.execSQL(
            """
            UPDATE encounters
            SET status = 'COMPLETED', completed_at = COALESCE(completed_at, encounter_time)
            WHERE encounter_code IN ('ENC-DEMO-001', 'ENC-DEMO-002')
              AND status = 'DRAFT' AND updated_at IS NULL AND TRIM(COALESCE(diagnosis, '')) != ''
            """.trimIndent()
        )
        db.execSQL(
            """
            UPDATE appointments SET status = 'HOAN_THANH'
            WHERE appointment_code IN ('APT-DEMO-001', 'APT-DEMO-002')
              AND status IN ('DA_XAC_NHAN', 'CHO_KHAM', 'DANG_KHAM')
              AND id IN (SELECT appointment_id FROM encounters WHERE status = 'COMPLETED')
            """.trimIndent()
        )
        db.execSQL(
            """
            UPDATE results SET result_value = '13.2'
            WHERE result_code = 'RES-DEMO-001' AND result_value = '7.2' AND status = 'BINH_THUONG'
            """.trimIndent()
        )
        val hasDemoDoctor = db.rawQuery("SELECT 1 FROM accounts WHERE identifier = 'BS-DEMO-001'", null)
            .use { it.moveToFirst() }
        if (hasDemoDoctor) {
            ensureExtraDemoDoctors(db)
            if (hasTable(db, "medicines")) seedMedicines(db)
        }
    }

    private fun ensureExtraDemoDoctors(db: SQLiteDatabase) {
        val doctorRole = db.rawQuery("SELECT id FROM roles WHERE code = 'DOCTOR'", null)
            .use { if (it.moveToFirst()) it.getLong(0) else null } ?: return
        EXTRA_DEMO_DOCTORS.forEach { demo ->
            val exists = db.rawQuery(
                """
                SELECT 1 FROM accounts WHERE identifier = ? OR username = ?
                UNION SELECT 1 FROM doctors WHERE license_code = ?
                """.trimIndent(),
                arrayOf(demo.identifier, demo.username, demo.licenseCode)
            ).use { it.moveToFirst() }
            if (!exists) {
                val account = insertAccount(db, doctorRole, demo.username, demo.identifier, DEMO_PASSWORD)
                insertDoctor(db, account, demo.licenseCode, demo.fullName, demo.specialty)
            }
        }
    }

    private data class DemoDoctor(
        val username: String,
        val identifier: String,
        val licenseCode: String,
        val fullName: String,
        val specialty: String
    )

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
                password_salt TEXT NOT NULL DEFAULT 'medcare_salt',
                password_hash TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY(role_id) REFERENCES roles(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE facilities (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                facility_code TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                address TEXT NOT NULL,
                phone TEXT NOT NULL,
                active INTEGER NOT NULL DEFAULT 1
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE departments (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                facility_id INTEGER NOT NULL,
                dept_code TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                description TEXT,
                FOREIGN KEY(facility_id) REFERENCES facilities(id)
                    ON UPDATE CASCADE ON DELETE CASCADE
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
                identity_card TEXT,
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
                source TEXT,
                confirmed_by_doctor_id INTEGER,
                status TEXT NOT NULL DEFAULT 'DA_XAC_NHAN_DI_UNG',
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(confirmed_by_doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE SET NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE medicines (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                medicine_code TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                active_ingredient TEXT,
                unit TEXT,
                dosage_form TEXT,
                default_usage TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE services (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                service_code TEXT NOT NULL UNIQUE,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                unit_price_minor INTEGER NOT NULL CHECK(unit_price_minor >= 0),
                description TEXT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE doctors (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                account_id INTEGER NOT NULL UNIQUE,
                facility_id INTEGER,
                department_id INTEGER,
                license_code TEXT NOT NULL UNIQUE,
                full_name TEXT NOT NULL,
                specialty TEXT,
                FOREIGN KEY(account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(facility_id) REFERENCES facilities(id)
                    ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY(department_id) REFERENCES departments(id)
                    ON UPDATE CASCADE ON DELETE SET NULL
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
                queue_number INTEGER,
                room_name TEXT DEFAULT 'Phòng khám 204',
                checked_in_at TEXT,
                checkin_qr_token TEXT UNIQUE,
                checkin_qr_expires_at TEXT,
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
                encounter_type TEXT NOT NULL DEFAULT 'OUTPATIENT',
                bp_systolic INTEGER,
                bp_diastolic INTEGER,
                pulse INTEGER,
                temperature REAL,
                weight REAL,
                height REAL,
                spo2 INTEGER,
                status TEXT NOT NULL DEFAULT 'DRAFT',
                symptoms TEXT,
                vital_signs TEXT,
                completed_at TEXT,
                updated_at TEXT,
                FOREIGN KEY(appointment_id) REFERENCES appointments(id)
                    ON UPDATE CASCADE ON DELETE SET NULL,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(doctor_id) REFERENCES doctors(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE relative_profiles (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                patient_id INTEGER NOT NULL,
                full_name TEXT NOT NULL,
                relationship TEXT NOT NULL,
                phone TEXT,
                date_of_birth TEXT,
                gender TEXT,
                identity_card TEXT,
                linked_patient_id INTEGER,
                active INTEGER NOT NULL DEFAULT 1,
                FOREIGN KEY(patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(linked_patient_id) REFERENCES patients(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE health_insurance (
                patient_id INTEGER PRIMARY KEY,
                card_number TEXT NOT NULL,
                valid_from TEXT,
                valid_until TEXT,
                registered_facility TEXT,
                FOREIGN KEY(patient_id) REFERENCES patients(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE health_articles (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                title TEXT NOT NULL,
                category TEXT NOT NULL,
                summary TEXT NOT NULL,
                content TEXT NOT NULL,
                author TEXT NOT NULL,
                published_date TEXT NOT NULL
            )
            """.trimIndent()
        )
        createNotificationTables(db)
        db.execSQL(
            """
            CREATE TABLE encounter_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                encounter_id INTEGER NOT NULL,
                changed_by_account_id INTEGER NOT NULL,
                change_type TEXT NOT NULL,
                previous_value TEXT,
                new_value TEXT,
                created_at TEXT NOT NULL,
                FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                    ON UPDATE CASCADE ON DELETE CASCADE,
                FOREIGN KEY(changed_by_account_id) REFERENCES accounts(id)
                    ON UPDATE CASCADE ON DELETE RESTRICT
            )
            """.trimIndent()
        )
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
        createMedicationRemindersTable(db)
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
                `action` TEXT NOT NULL,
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
        if (oldVersion < 12) ensureEncounterType(db)
        if (oldVersion < 10) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS health_insurance (
                    patient_id INTEGER PRIMARY KEY,
                    card_number TEXT NOT NULL,
                    valid_from TEXT,
                    valid_until TEXT,
                    registered_facility TEXT,
                    FOREIGN KEY(patient_id) REFERENCES patients(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 3) {
            if (hasTable(db, "patients") && !hasColumn(db, "patients", "identity_card")) {
                db.execSQL("ALTER TABLE patients ADD COLUMN identity_card TEXT")
            }
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_patients_identity_card ON patients(identity_card)"
            )
        }
        if (oldVersion < 4) {
            if (hasTable(db, "appointments") && !hasColumn(db, "appointments", "queue_number")) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN queue_number INTEGER")
            }
            if (hasTable(db, "appointments") && !hasColumn(db, "appointments", "room_name")) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN room_name TEXT DEFAULT 'Phòng khám 204'")
            }
            if (hasTable(db, "appointments") && !hasColumn(db, "appointments", "checked_in_at")) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN checked_in_at TEXT")
            }
        }
        if (oldVersion < 5) {
            if (hasTable(db, "appointments") && !hasColumn(db, "appointments", "checkin_qr_token")) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN checkin_qr_token TEXT")
            }
            if (hasTable(db, "appointments") && !hasColumn(db, "appointments", "checkin_qr_expires_at")) {
                db.execSQL("ALTER TABLE appointments ADD COLUMN checkin_qr_expires_at TEXT")
            }
            if (hasTable(db, "appointments")) db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_appointments_checkin_qr_token ON appointments(checkin_qr_token)")
        }
        if (oldVersion < 9) {
            if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "status")) {
                db.execSQL("ALTER TABLE encounters ADD COLUMN status TEXT NOT NULL DEFAULT 'DRAFT'")
            }
            if (oldVersion < 9) {
                if (hasTable(db, "accounts") && !hasColumn(db, "accounts", "password_salt")) {
                    db.execSQL("ALTER TABLE accounts ADD COLUMN password_salt TEXT NOT NULL DEFAULT 'medcare_salt'")
                }
                if (!hasTable(db, "facilities")) {
                    db.execSQL("CREATE TABLE facilities (id INTEGER PRIMARY KEY AUTOINCREMENT, facility_code TEXT NOT NULL UNIQUE, name TEXT NOT NULL, address TEXT NOT NULL, phone TEXT NOT NULL, active INTEGER NOT NULL DEFAULT 1)")
                }
                if (!hasTable(db, "departments")) {
                    db.execSQL("CREATE TABLE departments (id INTEGER PRIMARY KEY AUTOINCREMENT, facility_id INTEGER NOT NULL, dept_code TEXT NOT NULL UNIQUE, name TEXT NOT NULL, description TEXT, FOREIGN KEY(facility_id) REFERENCES facilities(id) ON UPDATE CASCADE ON DELETE CASCADE)")
                }
                if (hasTable(db, "doctors") && !hasColumn(db, "doctors", "facility_id")) {
                    db.execSQL("ALTER TABLE doctors ADD COLUMN facility_id INTEGER")
                }
                if (hasTable(db, "doctors") && !hasColumn(db, "doctors", "department_id")) {
                    db.execSQL("ALTER TABLE doctors ADD COLUMN department_id INTEGER")
                }
                listOf(
                    "bp_systolic INTEGER",
                    "bp_diastolic INTEGER",
                    "pulse INTEGER",
                    "temperature REAL",
                    "weight REAL",
                    "height REAL",
                    "spo2 INTEGER"
                ).forEach { definition ->
                    val column = definition.substringBefore(' ')
                    if (hasTable(db, "encounters") && !hasColumn(db, "encounters", column)) {
                        db.execSQL("ALTER TABLE encounters ADD COLUMN $definition")
                    }
                }
                if (!hasTable(db, "relative_profiles")) {
                    db.execSQL("CREATE TABLE relative_profiles (id INTEGER PRIMARY KEY AUTOINCREMENT, patient_id INTEGER NOT NULL, full_name TEXT NOT NULL, relationship TEXT NOT NULL, phone TEXT, date_of_birth TEXT, gender TEXT, identity_card TEXT, FOREIGN KEY(patient_id) REFERENCES patients(id) ON UPDATE CASCADE ON DELETE CASCADE)")
                }
                if (!hasTable(db, "health_articles")) {
                    db.execSQL("CREATE TABLE health_articles (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, category TEXT NOT NULL, summary TEXT NOT NULL, content TEXT NOT NULL, author TEXT NOT NULL, published_date TEXT NOT NULL)")
                }
            }
            if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "symptoms")) {
                db.execSQL("ALTER TABLE encounters ADD COLUMN symptoms TEXT")
            }
            if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "vital_signs")) {
                db.execSQL("ALTER TABLE encounters ADD COLUMN vital_signs TEXT")
            }
            if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "completed_at")) {
                db.execSQL("ALTER TABLE encounters ADD COLUMN completed_at TEXT")
            }
            if (hasTable(db, "encounters") && !hasColumn(db, "encounters", "updated_at")) {
                db.execSQL("ALTER TABLE encounters ADD COLUMN updated_at TEXT")
            }
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS encounter_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    encounter_id INTEGER NOT NULL,
                    changed_by_account_id INTEGER NOT NULL,
                    change_type TEXT NOT NULL,
                    previous_value TEXT,
                    new_value TEXT,
                    created_at TEXT NOT NULL,
                    FOREIGN KEY(encounter_id) REFERENCES encounters(id)
                        ON UPDATE CASCADE ON DELETE CASCADE,
                    FOREIGN KEY(changed_by_account_id) REFERENCES accounts(id)
                        ON UPDATE CASCADE ON DELETE RESTRICT
                )
                """.trimIndent()
            )
        }
        if (oldVersion < 7) {
            if (hasTable(db, "patients") && !hasColumn(db, "patients", "identity_card")) {
                db.execSQL("ALTER TABLE patients ADD COLUMN identity_card TEXT")
            }
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_patients_identity_card ON patients(identity_card)"
            )
        }
        if (oldVersion < 10) {
            if (hasTable(db, "relative_profiles") && !hasColumn(db, "relative_profiles", "linked_patient_id")) {
                db.execSQL("ALTER TABLE relative_profiles ADD COLUMN linked_patient_id INTEGER REFERENCES patients(id)")
            }
            if (hasTable(db, "relative_profiles") && !hasColumn(db, "relative_profiles", "active")) {
                db.execSQL("ALTER TABLE relative_profiles ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
            }
        }
        if (oldVersion < 11) {
            createMedicationRemindersTable(db)
        }
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (newVersion != DATABASE_VERSION) {
            super.onDowngrade(db, oldVersion, newVersion)
            return
        }
        if (!hasTable(db, "medication_reminders")) {
            createMedicationRemindersTable(db)
        }
    }

    private fun createMedicationRemindersTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS medication_reminders (
                account_id INTEGER NOT NULL,
                prescription_id INTEGER NOT NULL,
                medicine TEXT NOT NULL,
                minute_of_day INTEGER NOT NULL CHECK(minute_of_day BETWEEN 0 AND 1439),
                PRIMARY KEY(account_id, prescription_id, minute_of_day)
            )
            """.trimIndent()
        )
    }

    private fun hasColumn(db: SQLiteDatabase, tableName: String, columnName: String): Boolean {
        db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
            val nameIndex = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) {
                if (cursor.getString(nameIndex) == columnName) return true
            }
        }
        return false
    }

    private fun hasTable(db: SQLiteDatabase, tableName: String): Boolean {
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(tableName)
        ).use { cursor ->
            return cursor.moveToFirst()
        }
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX idx_accounts_role ON accounts(role_id)")
        db.execSQL("CREATE INDEX idx_patients_account ON patients(account_id)")
        db.execSQL("CREATE INDEX idx_patients_identity_card ON patients(identity_card)")
        db.execSQL("CREATE INDEX idx_patients_name ON patients(full_name)")
        db.execSQL("CREATE INDEX idx_allergies_patient ON allergies(patient_id)")
        db.execSQL("CREATE INDEX idx_medicines_category ON medicines(category)")
        db.execSQL("CREATE INDEX idx_services_category ON services(category)")
        db.execSQL("CREATE INDEX idx_appointments_patient ON appointments(patient_id)")
        db.execSQL("CREATE INDEX idx_appointments_doctor ON appointments(doctor_id)")
        db.execSQL("CREATE INDEX idx_encounters_patient ON encounters(patient_id)")
        db.execSQL("CREATE INDEX idx_encounters_doctor ON encounters(doctor_id)")
        db.execSQL("CREATE INDEX idx_prescriptions_patient ON prescriptions(patient_id)")
        db.execSQL("CREATE INDEX idx_orders_patient ON orders(patient_id)")
        db.execSQL("CREATE INDEX idx_results_patient ON results(patient_id)")
        db.execSQL("CREATE INDEX idx_charges_patient ON charges(patient_id)")
        db.execSQL("CREATE INDEX idx_audit_account ON audit_logs(account_id)")
    }

    fun resetSampleData() {
        writableDatabase.beginTransaction()
        try {
            val db = writableDatabase
            db.execSQL("DELETE FROM audit_logs")
            db.execSQL("DELETE FROM notifications")
            db.execSQL("DELETE FROM patient_notifications")
            db.execSQL("DELETE FROM relative_profiles")
            db.execSQL("DELETE FROM health_insurance")
            db.execSQL("DELETE FROM encounter_history")
            db.execSQL("DELETE FROM review_media")
            db.execSQL("DELETE FROM doctor_reviews")
            db.execSQL("DELETE FROM charges")
            db.execSQL("DELETE FROM results")
            db.execSQL("DELETE FROM orders")
            db.execSQL("DELETE FROM medication_reminders")
            db.execSQL("DELETE FROM prescriptions")
            db.execSQL("DELETE FROM encounters")
            db.execSQL("DELETE FROM appointments")
            db.execSQL("DELETE FROM doctors")
            db.execSQL("DELETE FROM allergies")
            db.execSQL("DELETE FROM services")
            db.execSQL("DELETE FROM medicines")
            db.execSQL("DELETE FROM patients")
            db.execSQL("DELETE FROM accounts")
            db.execSQL("DELETE FROM roles")
            db.execSQL("DELETE FROM sqlite_sequence")
            seedDatabase(db)
            backfillCareData(db)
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
                db, patientRole, "patient.demo", "BN-DEMO-001", DEMO_PASSWORD
            )
            val patientTwoAccount = insertAccount(
                db, patientRole, "patient.two", "BN-DEMO-002", DEMO_PASSWORD
            )
            val doctorAccount = insertAccount(
                db, doctorRole, "doctor.demo", "BS-DEMO-001", DEMO_PASSWORD
            )
            val adminAccount = insertAccount(
                db, adminRole, "admin.demo", "QT-DEMO-001", DEMO_PASSWORD
            )

            val patientOne = insertPatient(
                db, patientOneAccount, "MR-DEMO-001", "Nguyễn Minh An",
                "079084001234", "1995-04-18", "Nữ", "0900000001", "123 Hư cấu, Quận 1, TP.HCM"
            )
            val patientTwo = insertPatient(
                db, patientTwoAccount, "MR-DEMO-002", "Trần Gia Bảo",
                "079192005678", "1988-09-22", "Nam", "0900000002", "456 Hư cấu, Quận 3, TP.HCM"
            )
            val patientThree = insertPatient(
                db, null, "MR-DEMO-003", "Nguyễn Minh An",
                "079084001234", "1995-04-18", "Nữ", "0900000001", "123 Hư cấu, Quận 1, TP.HCM"
            )
            val doctor = insertDoctor(
                db, doctorAccount, "LIC-DEMO-001", "BS. Lê Thu Hà", "Nội tổng quát"
            )
            ensureExtraDemoDoctors(db)

            // Seed medicines
            seedMedicines(db)

            // Seed medical services
            insertService(
                db, "SRV-001", "Xét nghiệm công thức máu toàn bộ (CBC)", "XET_NGHIEM",
                150000, "Kiểm tra các chỉ số hồng cầu, bạch cầu, tiểu cầu"
            )
            insertService(
                db, "SRV-002", "Chụp X-quang ngực thẳng kỹ thuật số", "CHAN_DOAN_HINH_ANH",
                200000, "Chụp phim X-quang lồng ngực đánh giá nhu mô phổi"
            )
            insertService(
                db, "SRV-003", "Siêu âm ổ bụng tổng quát", "CHAN_DOAN_HINH_ANH",
                250000, "Khảo sát hình ảnh nhu mô gan, mật, tụy, lách, thận"
            )
            insertService(
                db, "SRV-004", "Điện tâm đồ (ECG 12 chuyển đạo)", "THAM_DO_CHUC_NANG",
                100000, "Ghi nhận nhịp tim và hoạt động điện thế cơ tim"
            )

            // Seed allergies distinguishing 3 statuses
            insertAllergy(
                db, patientOne, "Penicillin", "Phát ban, nổi mề đay, khó thở nhẹ",
                "Nang", "Khai báo bệnh nhân", doctor, "DA_XAC_NHAN_DI_UNG"
            )
            insertAllergy(
                db, patientTwo, "Không có tiền sử dị ứng thuốc và thực phẩm", null,
                "Khong", "Bác sĩ xác nhận", doctor, "KHONG_CO_DI_UNG"
            )
            insertAllergy(
                db, patientThree, "Chưa rõ tiền sử dị ứng", null,
                "Khong", "Hệ thống ghi nhận", null, "CHUA_RO_TIEN_SU"
            )

            // Mốc thời gian tính theo ngày cài đặt để luồng đặt lịch, check-in, khám luôn thử được.
            val now = LocalDateTime.now()
            val visitOne = now.toLocalDate().minusDays(14)
            val visitTwo = now.toLocalDate().minusDays(13)

            val appointmentOne = insertAppointment(
                db, "APT-DEMO-001", patientOne, doctor,
                "${visitOne}T09:00:00", AppointmentStatus.COMPLETED, "Khám định kỳ"
            )
            val appointmentTwo = insertAppointment(
                db, "APT-DEMO-002", patientTwo, doctor,
                "${visitTwo}T10:30:00", AppointmentStatus.COMPLETED, "Khó thở nhẹ"
            )
            insertAppointment(
                db, "APT-DEMO-003", patientOne, doctor,
                demoSlotToday(now, 0), AppointmentStatus.CONFIRMED, "Tái khám, kiểm tra huyết áp"
            )
            insertAppointment(
                db, "APT-DEMO-004", patientTwo, doctor,
                demoSlotToday(now, 1), AppointmentStatus.CHECKED_IN, "Ho và khó thở nhẹ",
                queueNumber = 101,
                checkedInAt = now.format(ClinicSchedule.HOUR_MINUTE)
            )

            val encounterOne = insertEncounter(
                db, "ENC-DEMO-001", appointmentOne, patientOne, doctor,
                "${visitOne}T09:15:00", "Theo dõi sức khỏe",
                "Bệnh nhân mẫu; không dùng dữ liệu thật.",
                Vitals(118, 76, 74, 36.7, 5.2, 54.0, 160.0, 98)
            )
            val encounterTwo = insertEncounter(
                db, "ENC-DEMO-002", appointmentTwo, patientTwo, doctor,
                "${visitTwo}T10:45:00", "Theo dõi triệu chứng hô hấp",
                "Kết quả khám mẫu; không dùng dữ liệu thật.",
                Vitals(134, 86, 88, 37.2, null, 72.0, 170.0, 96)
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
                "13.2", "g/dL", "12-16", "BINH_THUONG", "${visitOne}T10:00:00"
            )
            insertResult(
                db, "RES-DEMO-002", orderTwo, encounterTwo, patientTwo,
                "Không phát hiện bất thường", null, null, "DA_KET_THUC",
                "${visitTwo}T11:30:00"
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
                "Khởi tạo dữ liệu mẫu hư cấu", now.format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss"))
            )
    }

    private fun demoSlotToday(now: LocalDateTime, offset: Int): String {
        val open = ClinicSchedule.openSlots(now.toLocalDate(), now)
        val start = open.getOrNull(offset)?.start ?: open.lastOrNull()?.start ?: LocalTime.of(21, 0)
        return "${now.toLocalDate()}T${start.format(ClinicSchedule.HOUR_MINUTE)}:00"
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
        password: String,
        salt: String = "salt_$username"
    ): Long = db.insertOrThrow(
        "accounts",
        null,
        ContentValues().apply {
            put("role_id", roleId)
            put("username", username)
            put("identifier", identifier)
            put("password_salt", salt)
            put("password_hash", sha256WithSalt(password, salt))
            put("active", 1)
        }
    )

    private fun insertPatient(
        db: SQLiteDatabase,
        accountId: Long?,
        code: String,
        name: String,
        identityCard: String? = null,
        dob: String? = null,
        gender: String? = null,
        phone: String? = null,
        address: String? = null
    ): Long = db.insertOrThrow(
        "patients",
        null,
        ContentValues().apply {
            put("account_id", accountId)
            put("medical_record_code", code)
            put("full_name", name)
            identityCard?.let { put("identity_card", it) }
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

    /** Chỉ thêm thuốc mẫu còn thiếu, không ghi đè thuốc đã có. */
    private fun seedMedicines(db: SQLiteDatabase) {
        insertMedicine(
            db, "MED-001", "Penicillin V 500mg", "Kháng sinh",
            "Penicillin", "Viên", "Viên nén", "Uống 1 viên x 3 lần/ngày sau ăn"
        )
        insertMedicine(
            db, "MED-002", "Amoxicillin 500mg", "Kháng sinh",
            "Amoxicillin", "Viên", "Viên nang", "Uống 1 viên x 2 lần/ngày sau ăn"
        )
        insertMedicine(
            db, "MED-003", "Paracetamol 500mg", "Giảm đau hạ sốt",
            "Paracetamol", "Viên", "Viên nén", "Uống 1 viên khi sốt > 38.5°C"
        )
        insertMedicine(
            db, "MED-004", "Ibuprofen 400mg", "Kháng viêm NSAID",
            "Ibuprofen", "Viên", "Viên nén", "Uống 1 viên x 2 lần/ngày sau ăn no"
        )
        insertMedicine(
            db, "MED-005", "Vitamin C 500mg", "Bổ sung vitamin",
            "Acid Ascorbic", "Viên", "Viên sủi", "Hòa tan 1 viên trong 200ml nước"
        )
        insertMedicine(
            db, "MED-006", "Cefuroxime 500mg", "Kháng sinh",
            "Cefuroxime", "Viên", "Viên nén bao phim", "Uống 1 viên x 2 lần/ngày sau ăn"
        )
        insertMedicine(
            db, "MED-007", "Omeprazole 20mg", "Tiêu hóa",
            "Omeprazole", "Viên", "Viên nang", "Uống 1 viên trước bữa ăn sáng 30 phút"
        )
        insertMedicine(
            db, "MED-008", "Esomeprazole 40mg", "Tiêu hóa",
            "Esomeprazole", "Viên", "Viên nén bao tan trong ruột", "Uống 1 viên trước ăn sáng 30 phút"
        )
        insertMedicine(
            db, "MED-009", "Cetirizine 10mg", "Hô hấp",
            "Cetirizine Dihydrochloride", "Viên", "Viên nén bao phim", "Uống 1 viên buổi tối trước khi đi ngủ"
        )
        insertMedicine(
            db, "MED-010", "Salbutamol 2mg", "Hô hấp",
            "Salbutamol", "Viên", "Viên nén", "Uống 1 viên x 3-4 lần/ngày"
        )
        insertMedicine(
            db, "MED-011", "Efferalgan 500mg", "Giảm đau hạ sốt",
            "Paracetamol", "Viên", "Viên sủi", "Hòa tan 1 viên trong 150ml nước khi đau sốt"
        )
        insertMedicine(
            db, "MED-012", "Meloxicam 7.5mg", "Kháng viêm NSAID",
            "Meloxicam", "Viên", "Viên nén", "Uống 1 viên/ngày sau bữa ăn"
        )
    }

    private fun insertMedicine(
        db: SQLiteDatabase,
        code: String,
        name: String,
        category: String,
        activeIngredient: String?,
        unit: String?,
        dosageForm: String?,
        defaultUsage: String?
    ): Long = db.insertWithOnConflict(
        "medicines",
        null,
        ContentValues().apply {
            put("medicine_code", code)
            put("name", name)
            put("category", category)
            put("active_ingredient", activeIngredient)
            put("unit", unit)
            put("dosage_form", dosageForm)
            put("default_usage", defaultUsage)
        },
        SQLiteDatabase.CONFLICT_IGNORE
    )

    private fun insertService(
        db: SQLiteDatabase,
        code: String,
        name: String,
        category: String,
        priceMinor: Int,
        description: String?
    ): Long = db.insertOrThrow(
        "services",
        null,
        ContentValues().apply {
            put("service_code", code)
            put("name", name)
            put("category", category)
            put("unit_price_minor", priceMinor)
            put("description", description)
        }
    )

    private fun insertAllergy(
        db: SQLiteDatabase,
        patientId: Long,
        substance: String,
        reaction: String?,
        severity: String,
        source: String? = null,
        confirmedByDoctorId: Long? = null,
        status: String = "DA_XAC_NHAN_DI_UNG"
    ): Long = db.insertOrThrow(
        "allergies",
        null,
        ContentValues().apply {
            put("patient_id", patientId)
            put("substance", substance)
            put("reaction", reaction)
            put("severity", severity)
            put("source", source)
            confirmedByDoctorId?.let { put("confirmed_by_doctor_id", it) }
            put("status", status)
        }
    )

    private fun insertAppointment(
        db: SQLiteDatabase,
        code: String,
        patientId: Long,
        doctorId: Long,
        time: String,
        status: String,
        reason: String,
        queueNumber: Int? = null,
        checkedInAt: String? = null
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
            put("room_name", ClinicSchedule.roomFor(doctorId))
            queueNumber?.let { put("queue_number", it) }
            checkedInAt?.let { put("checked_in_at", it) }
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
        notes: String,
        vitals: Vitals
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
            put("status", "COMPLETED")
            put("completed_at", time)
            put("updated_at", time)
            putVitals(vitals)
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
        const val DATABASE_VERSION = 13

        @Volatile
        private var instance: MedCareDatabase? = null

        fun getInstance(context: Context): MedCareDatabase =
            instance ?: synchronized(this) {
                instance ?: MedCareDatabase(context, DATABASE_NAME).also { instance = it }
            }

        internal fun forTesting(context: Context, databaseName: String): MedCareDatabase =
            MedCareDatabase(context, databaseName)

        private const val DEMO_PASSWORD = "medcare123"

        private val EXTRA_DEMO_DOCTORS = listOf(
            DemoDoctor("doctor.cardio", "BS-DEMO-002", "LIC-DEMO-002", "BS. Phạm Quốc Huy", "Tim mạch"),
            DemoDoctor("doctor.pedia", "BS-DEMO-003", "LIC-DEMO-003", "BS. Trần Ngọc Lan", "Nhi khoa")
        )

        /** Giá trị mặc định của cột salt; tài khoản cấp từ bản cũ dùng SHA-256 không salt. */
        const val LEGACY_SALT = "medcare_salt"

        fun newSalt(): String =
            ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

        fun sha256(value: String): String =
            MessageDigest.getInstance("SHA-256")
                .digest(value.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }

        fun sha256WithSalt(password: String, salt: String): String =
            sha256("$password:$salt")
    }
}
