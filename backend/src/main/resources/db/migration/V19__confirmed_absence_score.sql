ALTER TABLE score_entry ADD COLUMN absent_zero BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_absent_zero CHECK (absent_zero=FALSE OR score=0);
