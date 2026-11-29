CREATE TABLE IF NOT EXISTS flowforge_app_user (
    username VARCHAR(100) PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'VIEWER')),
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT flowforge_app_user_username_not_blank CHECK (LENGTH(TRIM(username)) > 0)
);

CREATE TABLE IF NOT EXISTS flowforge_source_registry (
    source_code VARCHAR(30) PRIMARY KEY,
    display_name VARCHAR(120) NOT NULL,
    country_code CHAR(2) NOT NULL,
    functional_area VARCHAR(30) NOT NULL,
    format_code VARCHAR(40) NOT NULL,
    file_extension VARCHAR(10) NOT NULL,
    delimiter CHAR(1) NOT NULL,
    has_header BOOLEAN NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT flowforge_source_registry_code_not_blank CHECK (LENGTH(TRIM(source_code)) > 0),
    CONSTRAINT flowforge_source_registry_name_not_blank CHECK (LENGTH(TRIM(display_name)) > 0),
    CONSTRAINT flowforge_source_registry_country_format CHECK (country_code ~ '^[A-Z]{2}$'),
    CONSTRAINT flowforge_source_registry_area CHECK (functional_area = 'CASH'),
    CONSTRAINT flowforge_source_registry_extension CHECK (file_extension = '.csv')
);
