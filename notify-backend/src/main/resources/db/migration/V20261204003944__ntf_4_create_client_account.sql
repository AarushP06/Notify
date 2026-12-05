-- NTF-4: client accounts created through registration.
-- Credentials and email verification are owned by Auth0; Notify stores the client profile
-- and links it to the Auth0 user through the token subject ("sub" claim).
CREATE TABLE client_account (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    auth_subject VARCHAR(255)             NOT NULL,
    first_name   VARCHAR(100)             NOT NULL,
    last_name    VARCHAR(100)             NOT NULL,
    phone_number VARCHAR(30),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_client_account_auth_subject UNIQUE (auth_subject)
);
