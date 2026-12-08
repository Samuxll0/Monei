ALTER TABLE user_settings
    ADD COLUMN tutorial_completed BOOLEAN NOT NULL DEFAULT FALSE AFTER onboarding_completed;
