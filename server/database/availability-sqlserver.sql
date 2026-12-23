IF OBJECT_ID('dbo.doctor_availability_slots', 'U') IS NULL
BEGIN
    CREATE TABLE dbo.doctor_availability_slots (
        id BIGINT IDENTITY(1,1) PRIMARY KEY,
        doctor_id BIGINT NOT NULL REFERENCES dbo.doctors(id),
        starts_at DATETIME2 NOT NULL,
        ends_at DATETIME2 NOT NULL,
        capacity INT NOT NULL CHECK (capacity > 0),
        CHECK (ends_at > starts_at),
        UNIQUE (doctor_id, starts_at)
    );
END;
