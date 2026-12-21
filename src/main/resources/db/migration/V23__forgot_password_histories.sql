CREATE TABLE IF NOT EXISTS forgot_password_histories (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(150) NOT NULL,
    token VARCHAR(255) NOT NULL UNIQUE,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    expires_at TIMESTAMP NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_forgot_password_email ON forgot_password_histories(email);
CREATE INDEX IF NOT EXISTS idx_forgot_password_token ON forgot_password_histories(token);
