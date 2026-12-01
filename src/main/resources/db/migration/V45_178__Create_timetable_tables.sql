DO
$$
    BEGIN
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_import_status') THEN
            CREATE TYPE "timetable_import_status" AS ENUM ('INVALID', 'BLOCKED', 'EMPTY', 'READY', 'PUBLISHED');
        END IF;
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_version_type') THEN
            CREATE TYPE "timetable_version_type" AS ENUM ('IMPORT', 'MANUAL', 'CORRECTION', 'ROLLBACK');
        END IF;
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_version_status') THEN
            CREATE TYPE "timetable_version_status" AS ENUM ('PENDING', 'PUBLISHED', 'FAILED');
        END IF;
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_change_operation') THEN
            CREATE TYPE "timetable_change_operation" AS ENUM ('CREATE', 'UPDATE', 'DELETE', 'RESURRECT');
        END IF;
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_skip_reason') THEN
            CREATE TYPE "timetable_skip_reason" AS ENUM ('STARTED', 'STARTED_BEFORE_PUBLICATION', 'TARGET_IN_PAST');
        END IF;
    END
$$;

CREATE TABLE IF NOT EXISTS timetable_import
(
    id             VARCHAR CONSTRAINT timetable_import_pk PRIMARY KEY DEFAULT uuid_generate_v4(),
    status         timetable_import_status        NOT NULL,
    file_name      VARCHAR                        NOT NULL,
    file_key       VARCHAR                        NOT NULL,
    all_promotions BOOLEAN                        NOT NULL,
    promotion_ids  JSONB                          NOT NULL DEFAULT '[]',
    period_start   DATE,
    period_end     DATE,
    slots          JSONB                          NOT NULL DEFAULT '[]',
    changes        JSONB                          NOT NULL DEFAULT '[]',
    issues         JSONB                          NOT NULL DEFAULT '[]',
    diff_hash      VARCHAR,
    previewed_at   TIMESTAMP WITH TIME ZONE       NOT NULL,
    created_by     VARCHAR REFERENCES "user" (id) NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE       NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS timetable_version
(
    id              VARCHAR CONSTRAINT timetable_version_pk PRIMARY KEY DEFAULT uuid_generate_v4(),
    number          INTEGER CONSTRAINT timetable_version_number_unique UNIQUE,
    type            timetable_version_type         NOT NULL,
    status          timetable_version_status       NOT NULL,
    import_id       VARCHAR REFERENCES timetable_import (id),
    rollback_target INTEGER,
    period_start    DATE,
    period_end      DATE,
    diff_hash       VARCHAR,
    previewed_at    TIMESTAMP WITH TIME ZONE,
    issues          JSONB                          NOT NULL DEFAULT '[]',
    author_id       VARCHAR REFERENCES "user" (id) NOT NULL,
    created_at      TIMESTAMP WITH TIME ZONE       NOT NULL DEFAULT now(),
    published_at    TIMESTAMP WITH TIME ZONE
);

-- One publication or rollback at a time.
CREATE UNIQUE INDEX IF NOT EXISTS timetable_version_single_pending
    ON timetable_version ((status)) WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS timetable_version_change
(
    id          VARCHAR CONSTRAINT timetable_version_change_pk PRIMARY KEY DEFAULT uuid_generate_v4(),
    version_id  VARCHAR REFERENCES timetable_version (id) NOT NULL,
    position    INTEGER                                   NOT NULL,
    event_id    VARCHAR REFERENCES "event" (id),
    operation   timetable_change_operation                NOT NULL,
    before      JSONB,
    after       JSONB,
    applied     BOOLEAN                                   NOT NULL,
    skip_reason timetable_skip_reason
);

CREATE INDEX IF NOT EXISTS timetable_version_change_version_idx ON timetable_version_change (version_id, position);
CREATE INDEX IF NOT EXISTS timetable_version_change_event_idx ON timetable_version_change (event_id);
