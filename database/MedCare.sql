/*
    MedCare SQL Server schema and demo data

    Source: app/src/main/java/com/example/medcare/data/MedCareDatabase.kt
    This script creates the server-side database schema. The Android app should
    access it through a backend API, never through a direct SQL Server connection.

    Run with SQL Server Management Studio or sqlcmd.
    When using sqlcmd, specify UTF-8 input/output: sqlcmd -f 65001 -i database\MedCare.sql.
*/

IF DB_ID(N'MedCare') IS NULL
BEGIN
    CREATE DATABASE [MedCare];
END
GO

USE [MedCare];
GO

SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET XACT_ABORT ON;
GO

IF OBJECT_ID(N'dbo.roles', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.roles (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_roles PRIMARY KEY,
        code NVARCHAR(50) NOT NULL
            CONSTRAINT UQ_roles_code UNIQUE,
        name NVARCHAR(100) NOT NULL
    );
END
GO

IF OBJECT_ID(N'dbo.accounts', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.accounts (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_accounts PRIMARY KEY,
        role_id BIGINT NOT NULL,
        username NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_accounts_username UNIQUE,
        identifier NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_accounts_identifier UNIQUE,
        password_hash VARCHAR(64) NOT NULL,
        active BIT NOT NULL
            CONSTRAINT DF_accounts_active DEFAULT (1),
        CONSTRAINT FK_accounts_roles
            FOREIGN KEY (role_id) REFERENCES dbo.roles(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.patients', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.patients (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_patients PRIMARY KEY,
        account_id BIGINT NULL,
        medical_record_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_patients_medical_record_code UNIQUE,
        full_name NVARCHAR(200) NOT NULL,
        identity_card NVARCHAR(50) NULL,
        date_of_birth DATE NULL,
        gender NVARCHAR(30) NULL,
        phone NVARCHAR(30) NULL,
        address NVARCHAR(500) NULL,
        CONSTRAINT FK_patients_accounts
            FOREIGN KEY (account_id) REFERENCES dbo.accounts(id)
            ON DELETE SET NULL
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_patients_account_id' AND object_id = OBJECT_ID(N'dbo.patients')
)
BEGIN
    CREATE UNIQUE INDEX UX_patients_account_id
        ON dbo.patients(account_id)
        WHERE account_id IS NOT NULL;
END
GO

IF OBJECT_ID(N'dbo.health_insurance', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.health_insurance (
        patient_id BIGINT NOT NULL PRIMARY KEY,
        card_number NVARCHAR(50) NOT NULL,
        valid_from DATE NULL,
        valid_until DATE NULL,
        registered_facility NVARCHAR(300) NULL,
        FOREIGN KEY (patient_id) REFERENCES dbo.patients(id) ON DELETE CASCADE
    );
END
GO

IF OBJECT_ID(N'dbo.relative_profiles', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.relative_profiles (
        id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        patient_id BIGINT NOT NULL,
        linked_patient_id BIGINT NOT NULL,
        relationship NVARCHAR(100) NOT NULL,
        active BIT NOT NULL DEFAULT (1),
        FOREIGN KEY (patient_id) REFERENCES dbo.patients(id) ON DELETE NO ACTION,
        FOREIGN KEY (linked_patient_id) REFERENCES dbo.patients(id) ON DELETE NO ACTION,
        CONSTRAINT UQ_relative_profiles_linked_patient UNIQUE (linked_patient_id)
    );
END
GO

IF OBJECT_ID(N'dbo.doctors', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.doctors (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_doctors PRIMARY KEY,
        account_id BIGINT NOT NULL,
        license_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_doctors_license_code UNIQUE,
        full_name NVARCHAR(200) NOT NULL,
        specialty NVARCHAR(200) NULL,
        CONSTRAINT UQ_doctors_account_id UNIQUE (account_id),
        CONSTRAINT FK_doctors_accounts
            FOREIGN KEY (account_id) REFERENCES dbo.accounts(id)
            ON DELETE CASCADE
    );
END
GO

IF OBJECT_ID(N'dbo.medicines', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.medicines (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_medicines PRIMARY KEY,
        medicine_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_medicines_code UNIQUE,
        name NVARCHAR(200) NOT NULL,
        category NVARCHAR(100) NOT NULL,
        active_ingredient NVARCHAR(200) NULL,
        unit NVARCHAR(50) NULL,
        dosage_form NVARCHAR(100) NULL,
        default_usage NVARCHAR(500) NULL
    );
END
GO

IF OBJECT_ID(N'dbo.services', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.services (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_services PRIMARY KEY,
        service_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_services_code UNIQUE,
        name NVARCHAR(300) NOT NULL,
        category NVARCHAR(100) NOT NULL,
        unit_price_minor INT NOT NULL
            CONSTRAINT CK_services_unit_price_nonnegative CHECK (unit_price_minor >= 0),
        description NVARCHAR(1000) NULL
    );
END
GO

IF OBJECT_ID(N'dbo.appointments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.appointments (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_appointments PRIMARY KEY,
        appointment_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_appointments_code UNIQUE,
        patient_id BIGINT NOT NULL,
        doctor_id BIGINT NOT NULL,
        appointment_time DATETIME2(0) NOT NULL,
        status NVARCHAR(50) NOT NULL,
        reason NVARCHAR(1000) NULL,
        queue_number INT NULL,
        room_name NVARCHAR(100) NULL
            CONSTRAINT DF_appointments_room DEFAULT (N'Phòng khám 204'),
        checked_in_at DATETIME2(0) NULL,
        checkin_qr_token NVARCHAR(500) NULL,
        checkin_qr_expires_at DATETIME2(0) NULL,
        CONSTRAINT FK_appointments_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_appointments_doctors
            FOREIGN KEY (doctor_id) REFERENCES dbo.doctors(id)
            ON DELETE NO ACTION
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_appointments_checkin_qr_token'
      AND object_id = OBJECT_ID(N'dbo.appointments')
)
BEGIN
    CREATE UNIQUE INDEX UX_appointments_checkin_qr_token
        ON dbo.appointments(checkin_qr_token)
        WHERE checkin_qr_token IS NOT NULL;
END
GO

IF OBJECT_ID(N'dbo.encounters', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.encounters (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_encounters PRIMARY KEY,
        encounter_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_encounters_code UNIQUE,
        appointment_id BIGINT NULL,
        patient_id BIGINT NOT NULL,
        doctor_id BIGINT NOT NULL,
        encounter_time DATETIME2(0) NOT NULL,
        diagnosis NVARCHAR(2000) NULL,
        notes NVARCHAR(MAX) NULL,
        encounter_type NVARCHAR(30) NOT NULL
            CONSTRAINT DF_encounters_encounter_type DEFAULT (N'OUTPATIENT'),
        status NVARCHAR(50) NOT NULL
            CONSTRAINT DF_encounters_status DEFAULT (N'DRAFT'),
        symptoms NVARCHAR(MAX) NULL,
        vital_signs NVARCHAR(MAX) NULL,
        completed_at DATETIME2(0) NULL,
        updated_at DATETIME2(0) NULL,
        CONSTRAINT FK_encounters_appointments
            FOREIGN KEY (appointment_id) REFERENCES dbo.appointments(id)
            ON DELETE NO ACTION,
        CONSTRAINT FK_encounters_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_encounters_doctors
            FOREIGN KEY (doctor_id) REFERENCES dbo.doctors(id)
            ON DELETE NO ACTION
    );
END
GO

IF COL_LENGTH(N'dbo.encounters', N'encounter_type') IS NULL
BEGIN
    ALTER TABLE dbo.encounters
        ADD encounter_type NVARCHAR(30) NOT NULL
            CONSTRAINT DF_encounters_encounter_type DEFAULT (N'OUTPATIENT') WITH VALUES;
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_encounters_appointment_id'
      AND object_id = OBJECT_ID(N'dbo.encounters')
)
BEGIN
    CREATE UNIQUE INDEX UX_encounters_appointment_id
        ON dbo.encounters(appointment_id)
        WHERE appointment_id IS NOT NULL;
END
GO

IF OBJECT_ID(N'dbo.allergies', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.allergies (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_allergies PRIMARY KEY,
        patient_id BIGINT NOT NULL,
        substance NVARCHAR(300) NOT NULL,
        reaction NVARCHAR(1000) NULL,
        severity NVARCHAR(50) NOT NULL,
        source NVARCHAR(300) NULL,
        confirmed_by_doctor_id BIGINT NULL,
        status NVARCHAR(50) NOT NULL
            CONSTRAINT DF_allergies_status DEFAULT (N'DA_XAC_NHAN_DI_UNG'),
        CONSTRAINT FK_allergies_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_allergies_doctors
            FOREIGN KEY (confirmed_by_doctor_id) REFERENCES dbo.doctors(id)
            ON DELETE SET NULL
    );
END
GO

IF OBJECT_ID(N'dbo.encounter_history', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.encounter_history (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_encounter_history PRIMARY KEY,
        encounter_id BIGINT NOT NULL,
        changed_by_account_id BIGINT NOT NULL,
        change_type NVARCHAR(100) NOT NULL,
        previous_value NVARCHAR(MAX) NULL,
        new_value NVARCHAR(MAX) NULL,
        created_at DATETIME2(0) NOT NULL,
        CONSTRAINT FK_encounter_history_encounters
            FOREIGN KEY (encounter_id) REFERENCES dbo.encounters(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_encounter_history_accounts
            FOREIGN KEY (changed_by_account_id) REFERENCES dbo.accounts(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.prescriptions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.prescriptions (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_prescriptions PRIMARY KEY,
        prescription_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_prescriptions_code UNIQUE,
        encounter_id BIGINT NOT NULL,
        patient_id BIGINT NOT NULL,
        doctor_id BIGINT NOT NULL,
        medicine NVARCHAR(300) NOT NULL,
        dosage NVARCHAR(300) NULL,
        instructions NVARCHAR(1000) NULL,
        CONSTRAINT FK_prescriptions_encounters
            FOREIGN KEY (encounter_id) REFERENCES dbo.encounters(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_prescriptions_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE NO ACTION,
        CONSTRAINT FK_prescriptions_doctors
            FOREIGN KEY (doctor_id) REFERENCES dbo.doctors(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.orders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.orders (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_orders PRIMARY KEY,
        order_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_orders_code UNIQUE,
        encounter_id BIGINT NOT NULL,
        patient_id BIGINT NOT NULL,
        doctor_id BIGINT NOT NULL,
        order_type NVARCHAR(100) NOT NULL,
        description NVARCHAR(1000) NOT NULL,
        status NVARCHAR(50) NOT NULL,
        CONSTRAINT FK_orders_encounters
            FOREIGN KEY (encounter_id) REFERENCES dbo.encounters(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_orders_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE NO ACTION,
        CONSTRAINT FK_orders_doctors
            FOREIGN KEY (doctor_id) REFERENCES dbo.doctors(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.results', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.results (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_results PRIMARY KEY,
        result_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_results_code UNIQUE,
        order_id BIGINT NOT NULL,
        encounter_id BIGINT NOT NULL,
        patient_id BIGINT NOT NULL,
        result_value NVARCHAR(MAX) NULL,
        unit NVARCHAR(100) NULL,
        reference_range NVARCHAR(200) NULL,
        status NVARCHAR(50) NOT NULL,
        result_time DATETIME2(0) NULL,
        CONSTRAINT UQ_results_order_id UNIQUE (order_id),
        CONSTRAINT FK_results_orders
            FOREIGN KEY (order_id) REFERENCES dbo.orders(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_results_encounters
            FOREIGN KEY (encounter_id) REFERENCES dbo.encounters(id)
            ON DELETE NO ACTION,
        CONSTRAINT FK_results_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.charges', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.charges (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_charges PRIMARY KEY,
        charge_code NVARCHAR(100) NOT NULL
            CONSTRAINT UQ_charges_code UNIQUE,
        encounter_id BIGINT NULL,
        patient_id BIGINT NOT NULL,
        description NVARCHAR(1000) NOT NULL,
        amount_minor INT NOT NULL
            CONSTRAINT CK_charges_amount_nonnegative CHECK (amount_minor >= 0),
        status NVARCHAR(50) NOT NULL,
        CONSTRAINT FK_charges_encounters
            FOREIGN KEY (encounter_id) REFERENCES dbo.encounters(id)
            ON DELETE SET NULL,
        CONSTRAINT FK_charges_patients
            FOREIGN KEY (patient_id) REFERENCES dbo.patients(id)
            ON DELETE NO ACTION
    );
END
GO

IF OBJECT_ID(N'dbo.audit_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.audit_logs (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_audit_logs PRIMARY KEY,
        account_id BIGINT NULL,
        [action] NVARCHAR(100) NOT NULL,
        entity_type NVARCHAR(100) NOT NULL,
        entity_id NVARCHAR(100) NULL,
        details NVARCHAR(MAX) NULL,
        created_at DATETIME2(0) NOT NULL,
        CONSTRAINT FK_audit_logs_accounts
            FOREIGN KEY (account_id) REFERENCES dbo.accounts(id)
            ON DELETE SET NULL
    );
END
GO
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_accounts_role_id' AND object_id = OBJECT_ID(N'dbo.accounts'))
    CREATE INDEX IX_accounts_role_id ON dbo.accounts(role_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_patients_account_id' AND object_id = OBJECT_ID(N'dbo.patients'))
    CREATE INDEX IX_patients_account_id ON dbo.patients(account_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_patients_identity_card' AND object_id = OBJECT_ID(N'dbo.patients'))
    CREATE INDEX IX_patients_identity_card ON dbo.patients(identity_card);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_patients_full_name' AND object_id = OBJECT_ID(N'dbo.patients'))
    CREATE INDEX IX_patients_full_name ON dbo.patients(full_name);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_allergies_patient_id' AND object_id = OBJECT_ID(N'dbo.allergies'))
    CREATE INDEX IX_allergies_patient_id ON dbo.allergies(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_medicines_category' AND object_id = OBJECT_ID(N'dbo.medicines'))
    CREATE INDEX IX_medicines_category ON dbo.medicines(category);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_services_category' AND object_id = OBJECT_ID(N'dbo.services'))
    CREATE INDEX IX_services_category ON dbo.services(category);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_appointments_patient_id' AND object_id = OBJECT_ID(N'dbo.appointments'))
    CREATE INDEX IX_appointments_patient_id ON dbo.appointments(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_appointments_doctor_id' AND object_id = OBJECT_ID(N'dbo.appointments'))
    CREATE INDEX IX_appointments_doctor_id ON dbo.appointments(doctor_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_encounters_patient_id' AND object_id = OBJECT_ID(N'dbo.encounters'))
    CREATE INDEX IX_encounters_patient_id ON dbo.encounters(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_encounters_doctor_id' AND object_id = OBJECT_ID(N'dbo.encounters'))
    CREATE INDEX IX_encounters_doctor_id ON dbo.encounters(doctor_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_prescriptions_patient_id' AND object_id = OBJECT_ID(N'dbo.prescriptions'))
    CREATE INDEX IX_prescriptions_patient_id ON dbo.prescriptions(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_orders_patient_id' AND object_id = OBJECT_ID(N'dbo.orders'))
    CREATE INDEX IX_orders_patient_id ON dbo.orders(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_results_patient_id' AND object_id = OBJECT_ID(N'dbo.results'))
    CREATE INDEX IX_results_patient_id ON dbo.results(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_charges_patient_id' AND object_id = OBJECT_ID(N'dbo.charges'))
    CREATE INDEX IX_charges_patient_id ON dbo.charges(patient_id);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_audit_logs_account_id' AND object_id = OBJECT_ID(N'dbo.audit_logs'))
    CREATE INDEX IX_audit_logs_account_id ON dbo.audit_logs(account_id);
GO

/*
    Demo seed data.
    The password for all demo accounts is: medcare123
    SHA-256(medcare123):
*/
DECLARE @PatientRoleId BIGINT;
DECLARE @DoctorRoleId BIGINT;
DECLARE @AdminRoleId BIGINT;
DECLARE @PatientOneAccountId BIGINT;
DECLARE @PatientTwoAccountId BIGINT;
DECLARE @DoctorAccountId BIGINT;
DECLARE @AdminAccountId BIGINT;
DECLARE @PatientOneId BIGINT;
DECLARE @PatientTwoId BIGINT;
DECLARE @PatientThreeId BIGINT;
DECLARE @DoctorId BIGINT;
DECLARE @AppointmentOneId BIGINT;
DECLARE @AppointmentTwoId BIGINT;
DECLARE @EncounterOneId BIGINT;
DECLARE @EncounterTwoId BIGINT;
DECLARE @OrderOneId BIGINT;
DECLARE @OrderTwoId BIGINT;

IF NOT EXISTS (SELECT 1 FROM dbo.roles WHERE code = N'PATIENT')
    INSERT dbo.roles (code, name) VALUES (N'PATIENT', N'Bệnh nhân');
IF NOT EXISTS (SELECT 1 FROM dbo.roles WHERE code = N'DOCTOR')
    INSERT dbo.roles (code, name) VALUES (N'DOCTOR', N'Bác sĩ');
IF NOT EXISTS (SELECT 1 FROM dbo.roles WHERE code = N'ADMIN')
    INSERT dbo.roles (code, name) VALUES (N'ADMIN', N'Quản trị');

SELECT @PatientRoleId = id FROM dbo.roles WHERE code = N'PATIENT';
SELECT @DoctorRoleId = id FROM dbo.roles WHERE code = N'DOCTOR';
SELECT @AdminRoleId = id FROM dbo.roles WHERE code = N'ADMIN';

IF NOT EXISTS (SELECT 1 FROM dbo.accounts WHERE identifier = N'BN-DEMO-001')
    INSERT dbo.accounts (role_id, username, identifier, password_hash, active)
    VALUES (@PatientRoleId, N'patient.demo', N'BN-DEMO-001',
            CONVERT(VARCHAR(64), HASHBYTES('SHA2_256', 'medcare123'), 2), 1);
IF NOT EXISTS (SELECT 1 FROM dbo.accounts WHERE identifier = N'BN-DEMO-002')
    INSERT dbo.accounts (role_id, username, identifier, password_hash, active)
    VALUES (@PatientRoleId, N'patient.two', N'BN-DEMO-002',
            CONVERT(VARCHAR(64), HASHBYTES('SHA2_256', 'medcare123'), 2), 1);
IF NOT EXISTS (SELECT 1 FROM dbo.accounts WHERE identifier = N'BS-DEMO-001')
    INSERT dbo.accounts (role_id, username, identifier, password_hash, active)
    VALUES (@DoctorRoleId, N'doctor.demo', N'BS-DEMO-001',
            CONVERT(VARCHAR(64), HASHBYTES('SHA2_256', 'medcare123'), 2), 1);
IF NOT EXISTS (SELECT 1 FROM dbo.accounts WHERE identifier = N'QT-DEMO-001')
    INSERT dbo.accounts (role_id, username, identifier, password_hash, active)
    VALUES (@AdminRoleId, N'admin.demo', N'QT-DEMO-001',
            CONVERT(VARCHAR(64), HASHBYTES('SHA2_256', 'medcare123'), 2), 1);

SELECT @PatientOneAccountId = id FROM dbo.accounts WHERE identifier = N'BN-DEMO-001';
SELECT @PatientTwoAccountId = id FROM dbo.accounts WHERE identifier = N'BN-DEMO-002';
SELECT @DoctorAccountId = id FROM dbo.accounts WHERE identifier = N'BS-DEMO-001';
SELECT @AdminAccountId = id FROM dbo.accounts WHERE identifier = N'QT-DEMO-001';

IF NOT EXISTS (SELECT 1 FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-001')
    INSERT dbo.patients
        (account_id, medical_record_code, full_name, identity_card, date_of_birth, gender, phone, address)
    VALUES
        (@PatientOneAccountId, N'MR-DEMO-001', N'Nguyễn Minh An', N'079084001234',
         '1995-04-18', N'Nữ', N'0900000001', N'123 Hư cấu, Quận 1, TP.HCM');
IF NOT EXISTS (SELECT 1 FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-002')
    INSERT dbo.patients
        (account_id, medical_record_code, full_name, identity_card, date_of_birth, gender, phone, address)
    VALUES
        (@PatientTwoAccountId, N'MR-DEMO-002', N'Trần Gia Bảo', N'079192005678',
         '1988-09-22', N'Nam', N'0900000002', N'456 Hư cấu, Quận 3, TP.HCM');
IF NOT EXISTS (SELECT 1 FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-003')
    INSERT dbo.patients
        (account_id, medical_record_code, full_name, identity_card, date_of_birth, gender, phone, address)
    VALUES
        (NULL, N'MR-DEMO-003', N'Nguyễn Minh An', N'079084001234',
         '1995-04-18', N'Nữ', N'0900000001', N'123 Hư cấu, Quận 1, TP.HCM');

SELECT @PatientOneId = id FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-001';
SELECT @PatientTwoId = id FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-002';
SELECT @PatientThreeId = id FROM dbo.patients WHERE medical_record_code = N'MR-DEMO-003';

IF NOT EXISTS (SELECT 1 FROM dbo.doctors WHERE license_code = N'LIC-DEMO-001')
    INSERT dbo.doctors (account_id, license_code, full_name, specialty)
    VALUES (@DoctorAccountId, N'LIC-DEMO-001', N'BS. Lê Thu Hà', N'Nội tổng quát');
SELECT @DoctorId = id FROM dbo.doctors WHERE license_code = N'LIC-DEMO-001';

INSERT dbo.medicines
    (medicine_code, name, category, active_ingredient, unit, dosage_form, default_usage)
SELECT v.code, v.name, v.category, v.active_ingredient, v.unit, v.dosage_form, v.default_usage
FROM (VALUES
    (N'MED-001', N'Penicillin V 500mg', N'Kháng sinh', N'Penicillin', N'Viên', N'Viên nén', N'Uống 1 viên x 3 lần/ngày sau ăn'),
    (N'MED-002', N'Amoxicillin 500mg', N'Kháng sinh', N'Amoxicillin', N'Viên', N'Viên nang', N'Uống 1 viên x 2 lần/ngày sau ăn'),
    (N'MED-003', N'Paracetamol 500mg', N'Giảm đau hạ sốt', N'Paracetamol', N'Viên', N'Viên nén', N'Uống 1 viên khi sốt > 38.5°C'),
    (N'MED-004', N'Ibuprofen 400mg', N'Kháng viêm NSAID', N'Ibuprofen', N'Viên', N'Viên nén', N'Uống 1 viên x 2 lần/ngày sau ăn no'),
    (N'MED-005', N'Vitamin C 500mg', N'Bổ sung vitamin', N'Acid Ascorbic', N'Viên', N'Viên sủi', N'Hòa tan 1 viên trong 200ml nước')
) v(code, name, category, active_ingredient, unit, dosage_form, default_usage)
WHERE NOT EXISTS (SELECT 1 FROM dbo.medicines m WHERE m.medicine_code = v.code);

INSERT dbo.services (service_code, name, category, unit_price_minor, description)
SELECT v.code, v.name, v.category, v.price, v.description
FROM (VALUES
    (N'SRV-001', N'Xét nghiệm công thức máu toàn bộ (CBC)', N'XET_NGHIEM', 150000, N'Kiểm tra các chỉ số hồng cầu, bạch cầu, tiểu cầu'),
    (N'SRV-002', N'Chụp X-quang ngực thẳng kỹ thuật số', N'CHAN_DOAN_HINH_ANH', 200000, N'Chụp phim X-quang lồng ngực đánh giá nhu mô phổi'),
    (N'SRV-003', N'Siêu âm ổ bụng tổng quát', N'CHAN_DOAN_HINH_ANH', 250000, N'Khảo sát hình ảnh nhu mô gan, mật, tụy, lách, thận'),
    (N'SRV-004', N'Điện tâm đồ (ECG 12 chuyển đạo)', N'THAM_DO_CHUC_NANG', 100000, N'Ghi nhận nhịp tim và hoạt động điện thế cơ tim')
) v(code, name, category, price, description)
WHERE NOT EXISTS (SELECT 1 FROM dbo.services s WHERE s.service_code = v.code);

IF NOT EXISTS (
    SELECT 1 FROM dbo.allergies a
    WHERE a.patient_id = @PatientOneId AND a.substance = N'Penicillin'
)
    INSERT dbo.allergies
        (patient_id, substance, reaction, severity, source, confirmed_by_doctor_id, status)
    VALUES
        (@PatientOneId, N'Penicillin', N'Phát ban, nổi mề đay, khó thở nhẹ',
         N'Nang', N'Khai báo bệnh nhân', @DoctorId, N'DA_XAC_NHAN_DI_UNG');
IF NOT EXISTS (
    SELECT 1 FROM dbo.allergies a
    WHERE a.patient_id = @PatientTwoId AND a.status = N'KHONG_CO_DI_UNG'
)
    INSERT dbo.allergies
        (patient_id, substance, reaction, severity, source, confirmed_by_doctor_id, status)
    VALUES
        (@PatientTwoId, N'Không có tiền sử dị ứng thuốc và thực phẩm', NULL,
         N'Khong', N'Bác sĩ xác nhận', @DoctorId, N'KHONG_CO_DI_UNG');
IF NOT EXISTS (
    SELECT 1 FROM dbo.allergies a
    WHERE a.patient_id = @PatientThreeId AND a.status = N'CHUA_RO_TIEN_SU'
)
    INSERT dbo.allergies
        (patient_id, substance, reaction, severity, source, confirmed_by_doctor_id, status)
    VALUES
        (@PatientThreeId, N'Chưa rõ tiền sử dị ứng', NULL,
         N'Khong', N'Hệ thống ghi nhận', NULL, N'CHUA_RO_TIEN_SU');

IF NOT EXISTS (SELECT 1 FROM dbo.appointments WHERE appointment_code = N'APT-DEMO-001')
    INSERT dbo.appointments
        (appointment_code, patient_id, doctor_id, appointment_time, status, reason)
    VALUES
        (N'APT-DEMO-001', @PatientOneId, @DoctorId, '2026-12-08T09:00:00',
         N'DA_XAC_NHAN', N'Khám định kỳ');
IF NOT EXISTS (SELECT 1 FROM dbo.appointments WHERE appointment_code = N'APT-DEMO-002')
    INSERT dbo.appointments
        (appointment_code, patient_id, doctor_id, appointment_time, status, reason)
    VALUES
        (N'APT-DEMO-002', @PatientTwoId, @DoctorId, '2026-12-09T10:30:00',
         N'CHO_KHAM', N'Khó thở nhẹ');

SELECT @AppointmentOneId = id FROM dbo.appointments WHERE appointment_code = N'APT-DEMO-001';
SELECT @AppointmentTwoId = id FROM dbo.appointments WHERE appointment_code = N'APT-DEMO-002';

IF NOT EXISTS (SELECT 1 FROM dbo.encounters WHERE encounter_code = N'ENC-DEMO-001')
    INSERT dbo.encounters
        (encounter_code, appointment_id, patient_id, doctor_id, encounter_time, diagnosis, notes)
    VALUES
        (N'ENC-DEMO-001', @AppointmentOneId, @PatientOneId, @DoctorId,
         '2026-12-08T09:15:00', N'Theo dõi sức khỏe',
         N'Bệnh nhân mẫu; không dùng dữ liệu thật.');
IF NOT EXISTS (SELECT 1 FROM dbo.encounters WHERE encounter_code = N'ENC-DEMO-002')
    INSERT dbo.encounters
        (encounter_code, appointment_id, patient_id, doctor_id, encounter_time, diagnosis, notes)
    VALUES
        (N'ENC-DEMO-002', @AppointmentTwoId, @PatientTwoId, @DoctorId,
         '2026-12-09T10:45:00', N'Theo dõi triệu chứng hô hấp',
         N'Kết quả khám mẫu; không dùng dữ liệu thật.');

SELECT @EncounterOneId = id FROM dbo.encounters WHERE encounter_code = N'ENC-DEMO-001';
SELECT @EncounterTwoId = id FROM dbo.encounters WHERE encounter_code = N'ENC-DEMO-002';

IF NOT EXISTS (SELECT 1 FROM dbo.prescriptions WHERE prescription_code = N'RX-DEMO-001')
    INSERT dbo.prescriptions
        (prescription_code, encounter_id, patient_id, doctor_id, medicine, dosage, instructions)
    VALUES
        (N'RX-DEMO-001', @EncounterOneId, @PatientOneId, @DoctorId,
         N'Vitamin C', N'500mg/ngày', N'Uống 1 viên sau bữa sáng trong 7 ngày');
IF NOT EXISTS (SELECT 1 FROM dbo.prescriptions WHERE prescription_code = N'RX-DEMO-002')
    INSERT dbo.prescriptions
        (prescription_code, encounter_id, patient_id, doctor_id, medicine, dosage, instructions)
    VALUES
        (N'RX-DEMO-002', @EncounterTwoId, @PatientTwoId, @DoctorId,
         N'Paracetamol', N'500mg khi cần', N'Không quá 3 viên/ngày');

IF NOT EXISTS (SELECT 1 FROM dbo.orders WHERE order_code = N'ORD-DEMO-001')
    INSERT dbo.orders
        (order_code, encounter_id, patient_id, doctor_id, order_type, description, status)
    VALUES
        (N'ORD-DEMO-001', @EncounterOneId, @PatientOneId, @DoctorId,
         N'XET_NGHIEM', N'Xét nghiệm máu tổng quát', N'DA_CO_KET_QUA');
IF NOT EXISTS (SELECT 1 FROM dbo.orders WHERE order_code = N'ORD-DEMO-002')
    INSERT dbo.orders
        (order_code, encounter_id, patient_id, doctor_id, order_type, description, status)
    VALUES
        (N'ORD-DEMO-002', @EncounterTwoId, @PatientTwoId, @DoctorId,
         N'CHAN_DOAN_HINH_ANH', N'Chụp X-quang ngực', N'DA_CO_KET_QUA');

SELECT @OrderOneId = id FROM dbo.orders WHERE order_code = N'ORD-DEMO-001';
SELECT @OrderTwoId = id FROM dbo.orders WHERE order_code = N'ORD-DEMO-002';

IF NOT EXISTS (SELECT 1 FROM dbo.results WHERE result_code = N'RES-DEMO-001')
    INSERT dbo.results
        (result_code, order_id, encounter_id, patient_id, result_value, unit, reference_range, status, result_time)
    VALUES
        (N'RES-DEMO-001', @OrderOneId, @EncounterOneId, @PatientOneId,
         N'7.2', N'g/dL', N'12-16', N'BINH_THUONG', '2026-12-08T10:00:00');
IF NOT EXISTS (SELECT 1 FROM dbo.results WHERE result_code = N'RES-DEMO-002')
    INSERT dbo.results
        (result_code, order_id, encounter_id, patient_id, result_value, unit, reference_range, status, result_time)
    VALUES
        (N'RES-DEMO-002', @OrderTwoId, @EncounterTwoId, @PatientTwoId,
         N'Không phát hiện bất thường', NULL, NULL, N'DA_KET_THUC', '2026-12-09T11:30:00');
IF NOT EXISTS (SELECT 1 FROM dbo.charges WHERE charge_code = N'CH-DEMO-001')
    INSERT dbo.charges
        (charge_code, encounter_id, patient_id, description, amount_minor, status)
    VALUES
        (N'CH-DEMO-001', @EncounterOneId, @PatientOneId,
         N'Khám và xét nghiệm mẫu', 350000, N'DA_THANH_TOAN');
IF NOT EXISTS (SELECT 1 FROM dbo.charges WHERE charge_code = N'CH-DEMO-002')
    INSERT dbo.charges
        (charge_code, encounter_id, patient_id, description, amount_minor, status)
    VALUES
        (N'CH-DEMO-002', @EncounterTwoId, @PatientTwoId,
         N'Khám và chụp X-quang mẫu', 420000, N'CHUA_THANH_TOAN');

IF NOT EXISTS (
    SELECT 1 FROM dbo.audit_logs
    WHERE [action] = N'RESET_SEED' AND entity_type = N'DATABASE'
)
    INSERT dbo.audit_logs
        (account_id, [action], entity_type, entity_id, details, created_at)
    VALUES
        (@AdminAccountId, N'RESET_SEED', N'DATABASE', NULL,
         N'Khởi tạo dữ liệu mẫu hư cấu', '2026-12-06T07:00:00');

UPDATE dbo.encounters
SET diagnosis = CASE encounter_code
                    WHEN N'ENC-DEMO-001' THEN N'Theo dõi sức khỏe'
                    WHEN N'ENC-DEMO-002' THEN N'Theo dõi triệu chứng hô hấp'
                END,
    notes = CASE encounter_code
                WHEN N'ENC-DEMO-001' THEN N'Bệnh nhân mẫu; không dùng dữ liệu thật.'
                WHEN N'ENC-DEMO-002' THEN N'Kết quả khám mẫu; không dùng dữ liệu thật.'
            END
WHERE encounter_code IN (N'ENC-DEMO-001', N'ENC-DEMO-002');

UPDATE dbo.prescriptions
SET dosage = CASE prescription_code
                 WHEN N'RX-DEMO-001' THEN N'500mg/ngày'
                 WHEN N'RX-DEMO-002' THEN N'500mg khi cần'
             END,
    instructions = CASE prescription_code
                       WHEN N'RX-DEMO-001' THEN N'Uống 1 viên sau bữa sáng trong 7 ngày'
                       WHEN N'RX-DEMO-002' THEN N'Không quá 3 viên/ngày'
                   END
WHERE prescription_code IN (N'RX-DEMO-001', N'RX-DEMO-002');

UPDATE dbo.orders
SET description = CASE order_code
                      WHEN N'ORD-DEMO-001' THEN N'Xét nghiệm máu tổng quát'
                      WHEN N'ORD-DEMO-002' THEN N'Chụp X-quang ngực'
                  END
WHERE order_code IN (N'ORD-DEMO-001', N'ORD-DEMO-002');

UPDATE dbo.charges
SET description = CASE charge_code
                      WHEN N'CH-DEMO-001' THEN N'Khám và xét nghiệm mẫu'
                      WHEN N'CH-DEMO-002' THEN N'Khám và chụp X-quang mẫu'
                  END
WHERE charge_code IN (N'CH-DEMO-001', N'CH-DEMO-002');

UPDATE dbo.results
SET result_value = N'Không phát hiện bất thường'
WHERE result_code = N'RES-DEMO-002';

UPDATE dbo.audit_logs
SET details = N'Khởi tạo dữ liệu mẫu hư cấu'
WHERE [action] = N'RESET_SEED' AND entity_type = N'DATABASE';
GO

/*
    Bổ sung để khớp với ứng dụng: sinh hiệu dạng số, thông báo hai chiều,
    danh mục thuốc đầy đủ và tìm nhanh khung giờ. Chạy lại nhiều lần không lỗi.
*/
IF COL_LENGTH(N'dbo.encounters', N'bp_systolic') IS NULL
BEGIN
    ALTER TABLE dbo.encounters ADD
        bp_systolic INT NULL,
        bp_diastolic INT NULL,
        pulse INT NULL,
        temperature DECIMAL(4,1) NULL,
        weight DECIMAL(5,1) NULL,
        height DECIMAL(5,1) NULL,
        spo2 INT NULL;
END
GO

IF OBJECT_ID(N'dbo.notifications', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.notifications (
        id BIGINT IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_notifications PRIMARY KEY,
        recipient_account_id BIGINT NOT NULL,
        sender_account_id BIGINT NULL,
        title NVARCHAR(200) NOT NULL,
        message NVARCHAR(2000) NOT NULL,
        type NVARCHAR(50) NOT NULL,
        is_read BIT NOT NULL
            CONSTRAINT DF_notifications_is_read DEFAULT (0),
        created_at DATETIME2(0) NOT NULL,
        CONSTRAINT FK_notifications_recipient
            FOREIGN KEY (recipient_account_id) REFERENCES dbo.accounts(id)
            ON DELETE CASCADE,
        CONSTRAINT FK_notifications_sender
            FOREIGN KEY (sender_account_id) REFERENCES dbo.accounts(id)
            ON DELETE NO ACTION
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_notifications_recipient')
    CREATE INDEX IX_notifications_recipient ON dbo.notifications(recipient_account_id, is_read);
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_appointments_doctor_time')
    CREATE INDEX IX_appointments_doctor_time ON dbo.appointments(doctor_id, appointment_time);
GO

INSERT INTO dbo.medicines
    (medicine_code, name, category, active_ingredient, unit, dosage_form, default_usage)
SELECT v.code, v.name, v.category, v.active_ingredient, v.unit, v.dosage_form, v.default_usage
FROM (VALUES
    (N'MED-006', N'Cefuroxime 500mg', N'Kháng sinh', N'Cefuroxime', N'Viên', N'Viên nén bao phim', N'Uống 1 viên x 2 lần/ngày sau ăn'),
    (N'MED-007', N'Omeprazole 20mg', N'Tiêu hóa', N'Omeprazole', N'Viên', N'Viên nang', N'Uống 1 viên trước bữa ăn sáng 30 phút'),
    (N'MED-008', N'Esomeprazole 40mg', N'Tiêu hóa', N'Esomeprazole', N'Viên', N'Viên nén bao tan trong ruột', N'Uống 1 viên trước ăn sáng 30 phút'),
    (N'MED-009', N'Cetirizine 10mg', N'Hô hấp', N'Cetirizine Dihydrochloride', N'Viên', N'Viên nén bao phim', N'Uống 1 viên buổi tối trước khi đi ngủ'),
    (N'MED-010', N'Salbutamol 2mg', N'Hô hấp', N'Salbutamol', N'Viên', N'Viên nén', N'Uống 1 viên x 3-4 lần/ngày'),
    (N'MED-011', N'Efferalgan 500mg', N'Giảm đau hạ sốt', N'Paracetamol', N'Viên', N'Viên sủi', N'Hòa tan 1 viên trong 150ml nước khi đau sốt'),
    (N'MED-012', N'Meloxicam 7.5mg', N'Kháng viêm NSAID', N'Meloxicam', N'Viên', N'Viên nén', N'Uống 1 viên/ngày sau bữa ăn')
) v(code, name, category, active_ingredient, unit, dosage_form, default_usage)
WHERE NOT EXISTS (SELECT 1 FROM dbo.medicines m WHERE m.medicine_code = v.code);

-- Chỉ số mẫu 7.2 g/dL nằm ngoài khoảng 12-16 nhưng lại ghi là bình thường.
UPDATE dbo.results
SET result_value = N'13.2'
WHERE result_code = N'RES-DEMO-001' AND result_value = N'7.2' AND status = N'BINH_THUONG';
GO
-- Nâng cấp: giờ kê đơn, hàng đợi vắng mặt, đánh giá có bằng chứng, ảnh phim và doanh thu BHYT.
-- Chạy lại nhiều lần không lỗi. Phải chạy trước khi đưa bản máy chủ mới lên.
IF COL_LENGTH('dbo.appointments', 'use_insurance') IS NULL
    ALTER TABLE dbo.appointments ADD use_insurance SMALLINT NOT NULL
        CONSTRAINT DF_appointments_use_insurance DEFAULT 0;
IF COL_LENGTH('dbo.appointments', 'xray_suggested') IS NULL
    ALTER TABLE dbo.appointments ADD xray_suggested SMALLINT NOT NULL
        CONSTRAINT DF_appointments_xray_suggested DEFAULT 0;
IF COL_LENGTH('dbo.appointments', 'absent_until') IS NULL
    ALTER TABLE dbo.appointments ADD absent_until BIGINT NULL;
IF COL_LENGTH('dbo.appointments', 'queue_order') IS NULL
    ALTER TABLE dbo.appointments ADD queue_order FLOAT NULL;
IF COL_LENGTH('dbo.appointments', 'skip_count') IS NULL
    ALTER TABLE dbo.appointments ADD skip_count INT NOT NULL
        CONSTRAINT DF_appointments_skip_count DEFAULT 0;
IF COL_LENGTH('dbo.prescriptions', 'prescribed_at') IS NULL
    ALTER TABLE dbo.prescriptions ADD prescribed_at DATETIME2(0) NULL;
IF COL_LENGTH('dbo.prescriptions', 'start_date') IS NULL
    ALTER TABLE dbo.prescriptions ADD start_date DATE NULL;
IF COL_LENGTH('dbo.prescriptions', 'duration_days') IS NULL
    ALTER TABLE dbo.prescriptions ADD duration_days INT NULL;
IF COL_LENGTH('dbo.results', 'image_ref') IS NULL
    ALTER TABLE dbo.results ADD image_ref NVARCHAR(100) NULL;
IF COL_LENGTH('dbo.charges', 'insurance_minor') IS NULL
    ALTER TABLE dbo.charges ADD insurance_minor INT NOT NULL
        CONSTRAINT DF_charges_insurance_minor DEFAULT 0;
IF COL_LENGTH('dbo.charges', 'created_at') IS NULL
    ALTER TABLE dbo.charges ADD created_at DATETIME2(0) NULL;
IF COL_LENGTH('dbo.charges', 'paid_at') IS NULL
    ALTER TABLE dbo.charges ADD paid_at DATETIME2(0) NULL;
GO

IF OBJECT_ID(N'dbo.media_files', N'U') IS NULL
    CREATE TABLE dbo.media_files (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        owner_account_id BIGINT NOT NULL REFERENCES dbo.accounts(id),
        mime NVARCHAR(50) NOT NULL,
        content VARBINARY(MAX) NOT NULL,
        created_at DATETIME2(0) NOT NULL,
        INDEX IX_media_files_owner (owner_account_id, created_at)
    );
IF OBJECT_ID(N'dbo.doctor_reviews', N'U') IS NULL
    CREATE TABLE dbo.doctor_reviews (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        appointment_id BIGINT NOT NULL CONSTRAINT UQ_doctor_reviews_appointment UNIQUE
            REFERENCES dbo.appointments(id) ON DELETE CASCADE,
        patient_id BIGINT NOT NULL REFERENCES dbo.patients(id),
        doctor_id BIGINT NOT NULL REFERENCES dbo.doctors(id),
        rating INT NOT NULL CHECK (rating BETWEEN 1 AND 5),
        reasons NVARCHAR(500) NULL,
        comment NVARCHAR(1000) NULL,
        is_complaint SMALLINT NOT NULL DEFAULT 0 CHECK (is_complaint IN (0, 1)),
        status NVARCHAR(20) NOT NULL CHECK (status IN (N'PENDING', N'APPROVED', N'REJECTED')),
        reject_reason NVARCHAR(500) NULL,
        created_at DATETIME2(0) NOT NULL,
        moderated_by BIGINT NULL REFERENCES dbo.accounts(id),
        moderated_at DATETIME2(0) NULL,
        INDEX IX_doctor_reviews_doctor (doctor_id, status),
        CONSTRAINT CK_doctor_reviews_low_reason CHECK (rating > 2 OR reasons IS NOT NULL),
        CONSTRAINT CK_doctor_reviews_moderation CHECK (
            status = N'PENDING' OR moderated_at IS NOT NULL OR (rating > 2 AND is_complaint = 0)),
        CONSTRAINT CK_doctor_reviews_reject CHECK (status <> N'REJECTED' OR reject_reason IS NOT NULL)
    );
IF OBJECT_ID(N'dbo.review_media', N'U') IS NULL
    CREATE TABLE dbo.review_media (
        review_id BIGINT NOT NULL REFERENCES dbo.doctor_reviews(id) ON DELETE CASCADE,
        media_id BIGINT NOT NULL PRIMARY KEY REFERENCES dbo.media_files(id),
        INDEX IX_review_media_review (review_id)
    );
GO

-- Khoản đã thu trước khi có cột ngày thu: lấy ngày khám để báo cáo doanh thu không bị trống.
UPDATE dbo.charges SET created_at = (SELECT e.encounter_time FROM dbo.encounters e WHERE e.id = dbo.charges.encounter_id)
WHERE created_at IS NULL;
UPDATE dbo.charges SET paid_at = created_at WHERE status = N'DA_THANH_TOAN' AND paid_at IS NULL;
UPDATE dbo.prescriptions
SET prescribed_at = (SELECT e.encounter_time FROM dbo.encounters e WHERE e.id = dbo.prescriptions.encounter_id)
WHERE prescribed_at IS NULL;
UPDATE dbo.prescriptions SET start_date = CAST(prescribed_at AS DATE) WHERE start_date IS NULL;
-- Phim mẫu có sẵn trong ứng dụng, chỉ gắn cho ca X-quang demo.
UPDATE dbo.results SET image_ref = N'demo:xray_chest' WHERE result_code = N'RES-DEMO-002' AND image_ref IS NULL;
GO
