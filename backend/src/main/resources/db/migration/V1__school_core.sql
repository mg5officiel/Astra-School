-- Astra-School — socle métier scolaire
-- PostgreSQL 16+

CREATE TABLE establishment_profile (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    name VARCHAR(180) NOT NULL,
    slogan VARCHAR(220),
    logo_path VARCHAR(500),
    address TEXT,
    phone VARCHAR(40),
    email VARCHAR(180),
    academy_name VARCHAR(180),
    cap_name VARCHAR(180),
    country VARCHAR(100) NOT NULL DEFAULT 'Mali',
    additional_information JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE academic_year (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    label VARCHAR(20) NOT NULL UNIQUE,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(20) NOT NULL DEFAULT 'PLANNED'
        CHECK (status IN ('PLANNED', 'OPEN', 'CLOSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_academic_year_dates CHECK (end_date > start_date)
);
CREATE UNIQUE INDEX uq_academic_year_single_active
    ON academic_year (is_active) WHERE is_active = TRUE;

CREATE TABLE class_level (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(20) NOT NULL UNIQUE,
    label VARCHAR(80) NOT NULL,
    display_order SMALLINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE series (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(20) NOT NULL UNIQUE,
    label VARCHAR(100) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE subject (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code VARCHAR(30) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE school_class (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id),
    class_level_id UUID NOT NULL REFERENCES class_level(id),
    series_id UUID REFERENCES series(id),
    name VARCHAR(100) NOT NULL,
    capacity SMALLINT CHECK (capacity IS NULL OR capacity > 0),
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_school_class_identity
    ON school_class (academic_year_id, class_level_id, COALESCE(series_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(name));
CREATE INDEX ix_school_class_year ON school_class (academic_year_id);

CREATE TABLE student (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_number VARCHAR(40) NOT NULL UNIQUE,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    date_of_birth DATE,
    place_of_birth VARCHAR(160),
    gender VARCHAR(20) CHECK (gender IN ('M', 'F', 'OTHER')),
    nationality VARCHAR(80) NOT NULL DEFAULT 'Malienne',
    address TEXT,
    phone VARCHAR(40),
    email VARCHAR(180),
    photo_path VARCHAR(500),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'TRANSFERRED', 'WITHDRAWN', 'ARCHIVED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_student_name ON student (lower(last_name), lower(first_name));
CREATE INDEX ix_student_status ON student (status);

CREATE TABLE legal_guardian (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    relationship VARCHAR(60) NOT NULL,
    phone VARCHAR(40) NOT NULL,
    email VARCHAR(180),
    address TEXT,
    profession VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_guardian_phone ON legal_guardian (phone);

CREATE TABLE student_guardian (
    student_id UUID NOT NULL REFERENCES student(id),
    guardian_id UUID NOT NULL REFERENCES legal_guardian(id),
    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
    receives_notifications BOOLEAN NOT NULL DEFAULT TRUE,
    PRIMARY KEY (student_id, guardian_id)
);
CREATE UNIQUE INDEX uq_student_primary_guardian
    ON student_guardian (student_id) WHERE is_primary = TRUE;

CREATE TABLE enrollment (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    student_id UUID NOT NULL REFERENCES student(id),
    academic_year_id UUID NOT NULL REFERENCES academic_year(id),
    school_class_id UUID NOT NULL REFERENCES school_class(id),
    student_status VARCHAR(20) NOT NULL
        CHECK (student_status IN ('REGULIER', 'NON_REGULIER')),
    enrollment_date DATE NOT NULL DEFAULT CURRENT_DATE,
    enrollment_number VARCHAR(50) NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'CANCELLED', 'COMPLETED', 'TRANSFERRED')),
    previous_school VARCHAR(180),
    notes TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_student_enrollment_year UNIQUE (student_id, academic_year_id)
);
CREATE INDEX ix_enrollment_class ON enrollment (school_class_id, status);
CREATE INDEX ix_enrollment_year_status ON enrollment (academic_year_id, status);

-- Vérifie que la classe choisie appartient bien à l'année scolaire de l'inscription.
CREATE OR REPLACE FUNCTION check_enrollment_class_year()
RETURNS TRIGGER AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM school_class sc
        WHERE sc.id = NEW.school_class_id
          AND sc.academic_year_id = NEW.academic_year_id
    ) THEN
        RAISE EXCEPTION 'La classe sélectionnée ne correspond pas à l''année scolaire de l''inscription'
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_enrollment_class_year
    BEFORE INSERT OR UPDATE OF academic_year_id, school_class_id
    ON enrollment
    FOR EACH ROW EXECUTE FUNCTION check_enrollment_class_year();

-- Données de départ : niveaux usuels du secondaire général.
-- Les séries proposées restent configurables selon l'offre réelle du lycée.
INSERT INTO class_level (code, label, display_order) VALUES
    ('10E', '10e année', 10),
    ('11E', '11e année', 11),
    ('12E', '12e année', 12);
