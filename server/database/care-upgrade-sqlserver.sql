-- Nâng cấp: giờ kê đơn, hàng đợi vắng mặt, đánh giá có bằng chứng, ảnh phim và doanh thu BHYT.
-- Chạy lại nhiều lần không lỗi. Phải chạy trước khi đưa bản máy chủ mới lên.
IF COL_LENGTH('dbo.appointments', 'use_insurance') IS NULL
    ALTER TABLE dbo.appointments ADD
        use_insurance SMALLINT NOT NULL CONSTRAINT DF_appointments_use_insurance DEFAULT 0,
        xray_suggested SMALLINT NOT NULL CONSTRAINT DF_appointments_xray_suggested DEFAULT 0,
        absent_until BIGINT NULL,
        queue_order FLOAT NULL,
        skip_count INT NOT NULL CONSTRAINT DF_appointments_skip_count DEFAULT 0;
IF COL_LENGTH('dbo.prescriptions', 'prescribed_at') IS NULL
    ALTER TABLE dbo.prescriptions ADD prescribed_at DATETIME2(0) NULL, start_date DATE NULL, duration_days INT NULL;
IF COL_LENGTH('dbo.results', 'image_ref') IS NULL
    ALTER TABLE dbo.results ADD image_ref NVARCHAR(100) NULL;
IF COL_LENGTH('dbo.charges', 'insurance_minor') IS NULL
    ALTER TABLE dbo.charges ADD
        insurance_minor INT NOT NULL CONSTRAINT DF_charges_insurance_minor DEFAULT 0,
        created_at DATETIME2(0) NULL,
        paid_at DATETIME2(0) NULL;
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
