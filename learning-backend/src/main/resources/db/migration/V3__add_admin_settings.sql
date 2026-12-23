CREATE TABLE IF NOT EXISTS admin_settings (
    id BIGINT PRIMARY KEY,
    platform_name VARCHAR(255) NOT NULL,
    description TEXT,
    contact_email VARCHAR(255),
    allow_registration BOOLEAN NOT NULL DEFAULT TRUE,
    enable_ai BOOLEAN NOT NULL DEFAULT TRUE,
    maintenance_mode BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by BIGINT REFERENCES users(id)
);

INSERT INTO admin_settings (
    id,
    platform_name,
    description,
    contact_email,
    allow_registration,
    enable_ai,
    maintenance_mode,
    updated_at
) VALUES (
    1,
    '个性化学习平台',
    'AI驱动的在线学习平台',
    '',
    TRUE,
    TRUE,
    FALSE,
    CURRENT_TIMESTAMP
)
ON CONFLICT (id) DO NOTHING;
