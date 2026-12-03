DO
$$
    BEGIN
        IF NOT EXISTS(SELECT FROM pg_type WHERE typname = 'timetable_import_status') THEN
            CREATE TYPE "timetable_import_status" AS ENUM ('INVALID', 'BLOCKED', 'EMPTY', 'READY', 'PUBLISHED');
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
